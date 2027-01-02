package com.aati.intelligence;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.net.Uri;
import android.webkit.WebView;
import android.webkit.WebSettings;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.JavascriptInterface;
import android.util.Log;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Owns the same paper-only JS engine in a headless WebView while the dashboard is backgrounded. */
public class BackgroundEngineService extends Service {
    public static volatile boolean running = false;
    public static final String ACTION_STOP = "com.nova.aegis.background.STOP";
    private static final String CHANNEL = "nova_background_engine";
    private static final int NOTIFICATION_ID = 4207;
    private WebView engineView;
    private PowerManager.WakeLock wakeLock;
    private final ExecutorService network = Executors.newFixedThreadPool(2);

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification("Starting paper monitor…"));
        running = true;
        try {
            PowerManager pm = (PowerManager)getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NOVA:AegisPaperMonitor");
            wakeLock.acquire();
        } catch (Exception e) { Log.w("NOVA-BG", "Wake lock unavailable", e); }
        engineView = new WebView(getApplicationContext());
        WebSettings s = engineView.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(true);
        s.setAllowContentAccess(false); s.setAllowFileAccessFromFileURLs(false); s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        engineView.addJavascriptInterface(new BackgroundBridge(), "AATIBridge");
        engineView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !r.getUrl().toString().startsWith("file:///android_asset/");
            }
        });
        engineView.loadUrl("file:///android_asset/index.html");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    private Notification buildNotification(String message) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent stop = new Intent(this, BackgroundEngineService.class); stop.setAction(ACTION_STOP);
        PendingIntent stopAction = PendingIntent.getService(this, 2, stop, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("NOVA Aegis · Paper monitor")
            .setContentText(message).setContentIntent(content).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop monitor", stopAction);
        return b.build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(CHANNEL, "NOVA background paper monitor", NotificationManager.IMPORTANCE_LOW);
            c.setDescription("Shows when NOVA Aegis paper monitoring is active in the background.");
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);
        }
    }

    private final class BackgroundBridge {
        @JavascriptInterface public void getJsonAsync(String urlText, String requestId) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,80}")) return;
            network.execute(() -> {
                String payload;
                try {
                    Uri u = Uri.parse(urlText); String host = u.getHost(), path = u.getPath();
                    boolean binance = host != null && (host.equals("api.binance.com") || host.matches("api[1-4]\\.binance\\.com"));
                    boolean dex = "api.dexscreener.com".equals(host);
                    boolean allowed = binance && ("/api/v3/time".equals(path) || "/api/v3/ticker/24hr".equals(path) || "/api/v3/ticker/price".equals(path) || "/api/v3/klines".equals(path));
                    allowed |= dex && ("/token-profiles/latest/v1".equals(path) || path.startsWith("/token-pairs/v1/") || path.startsWith("/latest/dex/pairs/"));
                    if (!allowed) throw new SecurityException("Market-data endpoint is not allowlisted.");
                    HttpURLConnection c = (HttpURLConnection)new URL(urlText).openConnection();
                    c.setRequestMethod("GET"); c.setConnectTimeout(6000); c.setReadTimeout(8000); c.setUseCaches(false);
                    c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("User-Agent", "NOVA-Aegis-Quant-Paper/2.0");
                    int code = c.getResponseCode(); InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (in != null) { try (InputStream input = in) { byte[] buf = new byte[4096]; int n; while ((n=input.read(buf))!=-1) out.write(buf,0,n); } }
                    JSONObject env = new JSONObject(); env.put("ok", code >= 200 && code < 300); env.put("status", code); env.put("body", out.toString("UTF-8")); payload = env.toString(); c.disconnect();
                } catch (Exception e) {
                    try { JSONObject env = new JSONObject(); env.put("ok", false); env.put("status", 0); env.put("body", ""); env.put("error", e.getMessage() == null ? "Network error" : e.getMessage()); payload = env.toString(); }
                    catch (Exception ignored) { payload = "{\"ok\":false,\"status\":0,\"body\":\"\"}"; }
                }
                final String result = payload;
                if (engineView != null) engineView.post(() -> {
                    if (engineView != null) engineView.evaluateJavascript("window.__novaNativeComplete && window.__novaNativeComplete(" + JSONObject.quote(requestId) + "," + JSONObject.quote(result) + ");", null);
                });
            });
        }
    }

    @Override public void onDestroy() {
        running = false;
        if (engineView != null) { engineView.removeJavascriptInterface("AATIBridge"); engineView.stopLoading(); engineView.destroy(); engineView = null; }
        network.shutdownNow();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
