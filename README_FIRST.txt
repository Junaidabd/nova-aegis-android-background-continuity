NOVA Aegis Background Test — Android build

This is a separately installable test build. It does not replace NOVA Aegis 2. Version 1.1 includes a scan-completion handoff barrier.

What changed:
- Android foreground service with a persistent "NOVA Aegis · Paper monitor" notification.
- When the dashboard leaves the foreground, new entries are suppressed and any in-flight scan is allowed to finish and persist before a headless WebView takes ownership. The handoff retries rather than starting two owners at once.
- When the dashboard returns, the service is stopped and the dashboard reloads the shared local-storage state.
- Market-data requests use an allowlist and bounded timeouts.
- PAPER ONLY remains enforced. No live trading actions are added.

Build through the repository's GitHub Actions workflow. Download the artifact named NOVA-Aegis-Background-Test-debug-apk and install the APK. Android may ask to allow notifications depending on OS version/settings. Keep battery optimization behavior in mind; this first test cannot override force-stop or all OEM background restrictions.

Test sequence:
1. Install alongside the existing NOVA Aegis 2 app (package ID is different).
2. Open the Background Test app and confirm paper state is present.
3. Minimize it / turn screen off for 10–20 minutes. Confirm the persistent notification remains.
4. Reopen the app. Check open positions, balance, closed positions and Lifecycle Audit for continuity and duplicates.
5. Repeat with airplane mode briefly enabled, then restore network and verify recovery.
6. Use the notification's Stop monitor action to stop background monitoring.

Do not use this test to infer live-money readiness. Android can still terminate a foreground service under force-stop, severe resource pressure, OEM policy, or other system conditions.
