NOVA Aegis — Live Build stability revision

This project includes a Gradle bootstrap launcher (gradlew / gradlew.bat), not the official Gradle wrapper JAR. It first uses a Gradle executable supplied by the build host. If none is present, it downloads the pinned Gradle 8.11.1 distribution. The first download therefore requires outbound internet access and curl/wget plus unzip (or PowerShell on Windows).

Stability changes in this revision:
- Reduced Gradle heap from 1536 MB to 768 MB and capped metaspace at 384 MB.
- Disabled persistent Gradle daemon and parallel project execution.
- Limited Gradle workers to two to reduce peak memory use.
- Added retry and ZIP validation for the Gradle distribution download.
- Added a single-build concurrency group and a 45-minute workflow timeout.
- Build workflow reports missing SDK / Gradle launcher prerequisites rather than silently proceeding.

Build command: ./gradlew :app:assembleDebug

If the Build Studio Live Build service requires the official gradle/wrapper/gradle-wrapper.jar specifically, this bootstrap launcher may still be rejected by that service. Do not treat this archive as an APK or as a confirmed successful compilation. Android SDK 35 and Java 17 are still required.
