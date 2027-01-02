IMPORT / BUILD
1. Extract this ZIP as a complete project folder.
2. Open the project root (the folder containing settings.gradle) in Android Studio, or push it to GitHub.
3. The included GitHub Actions workflow builds the APK on Java 17 / Gradle 8.7 / Android SDK 35.
4. Download the generated NOVA-Aegis-Quant-2.0-debug-apk artifact from the successful Actions run.
5. Install as a separate app. It uses com.nova.aegis.quant.dualmode.v3 and will not replace earlier NOVA builds.

The included `gradlew` launcher downloads Gradle 8.11.1 when the host does not already provide it; no wrapper JAR is required.
