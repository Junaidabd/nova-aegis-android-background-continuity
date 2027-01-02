NOVA AEGIS QUANT INTELLIGENCE — ANDROID EDITION 2.0

This is a complete Android Gradle project source ZIP. It is not a prebuilt APK.

BASELINE / INSTALL ID
- New application ID: com.nova.aegis.quant.dualmode.v3
- Display name: NOVA Aegis Quant
- Version: 2.0-quant-paper (versionCode 3)
- The distinct application ID allows this revision to be installed alongside the previous NOVA Aegis builds.

BUILD
- Preferred phone-friendly route: upload the complete project to a GitHub repository and run the included Actions workflow (Build NOVA Aegis Quant Android APK).
- The workflow installs Java 17, Gradle 8.11.1 and Android SDK 35, uses the included self-bootstrapping Gradle launcher, builds the debug APK, and publishes it as an Actions artifact.
- Android Studio can import the project root. The included `gradlew` is a self-bootstrapping launcher and does not require a separate wrapper JAR.

SAFETY
- Paper trading only. No live order placement, cancellation, transfers, or withdrawals are implemented.
- Binance integration is public market data plus existing read-only private account verification.
- Never enable trading or withdrawal permissions on API keys used by this paper build.

IMPORTANT TESTING
- The new Strategy #05 and BTC trend filter are experimental. Run paper tests and inspect out-of-sample research results before considering any later deployment.
- Background monitoring depends on Android allowing the foreground service to run; OEM battery management may still stop it.
