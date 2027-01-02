package com.aati.intelligence;

import android.app.Activity;
import android.os.Bundle;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.SharedPreferences;
import android.content.Intent;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.security.KeyStore;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class MainActivity extends Activity {
    private WebView webView;
    private boolean handedOffToBackground = false;
    private boolean activityVisible = false;
    // Market-data HTTPS calls must never execute on the WebView/UI thread.
    private final ExecutorService marketExecutor = Executors.newFixedThreadPool(2);
    private static final String[] BINANCE_HOSTS = {
        "api.binance.com", "api1.binance.com", "api2.binance.com", "api3.binance.com", "api4.binance.com"
    };

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        webView.addJavascriptInterface(new AatiBridge(), "AATIBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String u = request.getUrl().toString();
                return !u.startsWith("file:///android_asset/");
            }
            @SuppressWarnings("deprecation")
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !url.startsWith("file:///android_asset/");
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override protected void onStop() {
        activityVisible = false;
        super.onStop();
        if (!isChangingConfigurations() && webView != null) {
            handedOffToBackground = true;
            // Start the background owner only after the visible engine has paused and flushed storage.
            webView.evaluateJavascript("window.__novaPauseForBackground && window.__novaPauseForBackground();", null);
        }
    }


    @Override protected void onResume() {
        super.onResume();
        activityVisible = true;
        if (handedOffToBackground && webView != null) {
            // Stop the headless owner first, then restore the shared local-storage snapshot.
            stopService(new Intent(this, BackgroundEngineService.class));
            handedOffToBackground = false;
            restoreDashboardAfterBackgroundOwnerStops();
        }
    }

    private void restoreDashboardAfterBackgroundOwnerStops() {
        if (webView == null || !activityVisible) return;
        if (BackgroundEngineService.running) {
            webView.postDelayed(this::restoreDashboardAfterBackgroundOwnerStops, 150);
            return;
        }
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override protected void onDestroy() {
        if (webView != null) { webView.removeJavascriptInterface("AATIBridge"); webView.destroy(); webView = null; }
        marketExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }

    public final class AatiBridge {
        @JavascriptInterface public void backgroundReady() {
            runOnUiThread(() -> {
                if (activityVisible || !handedOffToBackground) return;
                Intent service = new Intent(MainActivity.this, BackgroundEngineService.class);
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
            });
        }

        @JavascriptInterface public void getJsonAsync(String urlText, String requestId) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,80}")) return;
            marketExecutor.execute(() -> {
                String result;
                try {
                    Uri uri = Uri.parse(urlText);
                    String host = uri.getHost();
                    String pathAndQuery = uri.getEncodedPath() + (uri.getEncodedQuery() == null ? "" : "?" + uri.getEncodedQuery());
                    if (host == null || !allowedPublicPath(host, uri.getPath())) throw new SecurityException("Request is not on the app's public-data allowlist.");
                    Response response = isBinanceHost(host)
                        ? requestBinance(pathAndQuery, null)
                        : requestSingle("https://api.dexscreener.com" + pathAndQuery, null);
                    result = envelope(response.code >= 200 && response.code < 300, response.code, response.body, null);
                } catch (Exception e) {
                    result = envelope(false, 0, "", safeMessage(e));
                }
                final String payload = result;
                runOnUiThread(() -> {
                    if (webView != null) {
                        String js = "window.__novaNativeComplete && window.__novaNativeComplete(" + JSONObject.quote(requestId) + "," + JSONObject.quote(payload) + ");";
                        webView.evaluateJavascript(js, null);
                    }
                });
            });
        }

        @JavascriptInterface public String saveCredentials(String apiKey, String apiSecret) {
            try {
                if (apiKey == null || apiKey.trim().isEmpty() || apiSecret == null || apiSecret.isEmpty()) throw new IllegalArgumentException("Both API fields are required.");
                byte[] plain = (apiKey + "\n" + apiSecret).getBytes(StandardCharsets.UTF_8);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
                byte[] encrypted = cipher.doFinal(plain);
                SharedPreferences prefs = getSharedPreferences("aati_secure_credentials", MODE_PRIVATE);
                boolean saved = prefs.edit().putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP)).putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).commit();
                java.util.Arrays.fill(plain, (byte)0);
                return envelope(saved, saved ? 200 : 0, saved ? "{\"saved\":true}" : "", saved ? null : "Encrypted credential storage failed.");
            } catch (Exception e) { return envelope(false, 0, "", safeMessage(e)); }
        }

        @JavascriptInterface public String getStoredCredentials() {
            try {
                SharedPreferences prefs = getSharedPreferences("aati_secure_credentials", MODE_PRIVATE);
                String data = prefs.getString("ciphertext", null), iv = prefs.getString("iv", null);
                if (data == null || iv == null) return envelope(true, 200, "{\"saved\":false}", null);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new javax.crypto.spec.GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
                byte[] plain = cipher.doFinal(Base64.decode(data, Base64.NO_WRAP));
                String[] parts = new String(plain, StandardCharsets.UTF_8).split("\n", 2);
                java.util.Arrays.fill(plain, (byte)0);
                if (parts.length != 2) throw new IllegalStateException("Stored credential format is invalid.");
                JSONObject result = new JSONObject(); result.put("saved", true); result.put("apiKey", parts[0]); result.put("apiSecret", parts[1]);
                return envelope(true, 200, result.toString(), null);
            } catch (Exception e) { return envelope(false, 0, "", safeMessage(e)); }
        }

        @JavascriptInterface public String clearCredentials() {
            getSharedPreferences("aati_secure_credentials", MODE_PRIVATE).edit().clear().commit();
            return envelope(true, 200, "{\"cleared\":true}", null);
        }

        @JavascriptInterface public String getOrderStatus(String apiKey, String apiSecret, String symbol, String orderId) {
            try {
                if (apiKey == null || apiKey.trim().isEmpty() || apiSecret == null || apiSecret.isEmpty()) throw new IllegalArgumentException("API credentials are required.");
                String sym = symbol == null ? "" : symbol.trim().toUpperCase(java.util.Locale.US);
                String id = orderId == null ? "" : orderId.trim();
                if (!sym.matches("[A-Z0-9]{5,20}") || !id.matches("[0-9]{1,20}")) throw new IllegalArgumentException("Enter a valid symbol and numeric Binance order ID.");
                Response time = requestBinance("/api/v3/time", null);
                if (time.code < 200 || time.code >= 300) throw new IllegalStateException("Binance time synchronisation failed (HTTP " + time.code + ").");
                long serverTime = new JSONObject(time.body).getLong("serverTime");
                String query = "symbol=" + URLEncoder.encode(sym, "UTF-8") + "&orderId=" + URLEncoder.encode(id, "UTF-8") + "&timestamp=" + serverTime + "&recvWindow=5000";
                String signedPath = "/api/v3/order?" + query + "&signature=" + hmacSha256(apiSecret, query);
                Response order = requestBinance(signedPath, apiKey);
                return envelope(order.code >= 200 && order.code < 300, order.code, order.body, null);
            } catch (Exception e) { return envelope(false, 0, "", safeMessage(e)); }
        }

        @JavascriptInterface public String getAccount(String apiKey, String apiSecret) {
            try {
                if (apiKey == null || apiKey.trim().isEmpty() || apiSecret == null || apiSecret.isEmpty()) throw new IllegalArgumentException("Both API fields are required.");
                if (apiKey.length() > 256 || apiSecret.length() > 256) throw new IllegalArgumentException("API credential length is invalid.");
                Response time = requestBinance("/api/v3/time", null);
                if (time.code < 200 || time.code >= 300) throw new IllegalStateException("Could not synchronise Binance server time (HTTP " + time.code + ").");
                long serverTime = new JSONObject(time.body).getLong("serverTime");
                long timestamp = System.currentTimeMillis() + (serverTime - System.currentTimeMillis());
                String query = "timestamp=" + timestamp + "&recvWindow=5000";
                String signature = hmacSha256(apiSecret, query);
                String signedPath = "/api/v3/account?" + query + "&signature=" + signature;
                Response account = requestBinance(signedPath, apiKey);
                if (account.code < 200 || account.code >= 300) return envelope(false, account.code, account.body, null);

                // /api/v3/account.canTrade/canWithdraw describe account-level capabilities,
                // not this API key's permission toggles. Query the dedicated API restrictions endpoint.
                String restrictionsQuery = "timestamp=" + timestamp + "&recvWindow=5000";
                String restrictionsSignature = hmacSha256(apiSecret, restrictionsQuery);
                String restrictionsPath = "/sapi/v1/account/apiRestrictions?" + restrictionsQuery + "&signature=" + restrictionsSignature;
                Response restrictions = requestBinance(restrictionsPath, apiKey);
                if (restrictions.code < 200 || restrictions.code >= 300) {
                    return envelope(false, restrictions.code, restrictions.body, "Could not verify API-key-specific permissions. Binance restrictions endpoint failed.");
                }
                JSONObject combined = new JSONObject();
                combined.put("account", new JSONObject(account.body));
                combined.put("apiRestrictions", new JSONObject(restrictions.body));
                return envelope(true, 200, combined.toString(), null);
            } catch (Exception e) {
                return envelope(false, 0, "", safeMessage(e));
            }
        }
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        String alias = "AATI_Binance_Credential_Key";
        if (ks.containsAlias(alias)) return (SecretKey) ks.getKey(alias, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    private boolean isBinanceHost(String host) {
        for (String h : BINANCE_HOSTS) if (h.equalsIgnoreCase(host)) return true;
        return false;
    }

    private boolean allowedPublicPath(String host, String path) {
        if (isBinanceHost(host)) {
            return "/api/v3/time".equals(path) || "/api/v3/ticker/24hr".equals(path) || "/api/v3/ticker/price".equals(path) || "/api/v3/klines".equals(path);
        }
        if ("api.dexscreener.com".equalsIgnoreCase(host)) {
            return "/token-profiles/latest/v1".equals(path) || path.startsWith("/token-pairs/v1/") || path.startsWith("/latest/dex/pairs/");
        }
        return false;
    }

    private Response requestBinance(String pathAndQuery, String apiKey) throws Exception {
        Exception last = null;
        for (String host : BINANCE_HOSTS) {
            try { return requestSingle("https://" + host + pathAndQuery, apiKey); }
            catch (Exception e) { last = e; }
        }
        throw new IllegalStateException("All Binance HTTPS endpoints failed: " + (last == null ? "unknown network error" : safeMessage(last)));
    }

    private Response requestSingle(String urlText, String apiKey) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlText).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setUseCaches(false);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "NOVA-Aegis-Quant-Paper/2.0");
            if (apiKey != null) c.setRequestProperty("X-MBX-APIKEY", apiKey);
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
            return new Response(code, readAll(in));
        } finally { if (c != null) c.disconnect(); }
    }

    private String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int n;
            while ((n = input.read(buffer)) != -1) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String hmacSha256(String secret, String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) result.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
        return result.toString();
    }

    private String envelope(boolean ok, int status, String body, String error) {
        JSONObject o = new JSONObject();
        try { o.put("ok", ok); o.put("status", status); o.put("body", body == null ? "" : body); if (error != null) o.put("error", error); }
        catch (Exception ignored) { return "{\"ok\":false,\"status\":0,\"body\":\"\",\"error\":\"Response encoding failed\"}"; }
        return o.toString();
    }

    private String safeMessage(Exception e) {
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) return e.getClass().getSimpleName();
        return m.length() > 240 ? m.substring(0, 240) : m;
    }

    private static final class Response {
        final int code; final String body;
        Response(int c, String b) { code = c; body = b; }
    }
}
