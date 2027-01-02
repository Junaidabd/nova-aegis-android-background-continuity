Gradle launcher note:
The included `gradlew` is a small self-bootstrapping shell launcher pinned to Gradle 8.11.1. It uses a Gradle executable supplied by the host, or downloads and unpacks the pinned Gradle distribution into the user's Gradle cache when necessary. It does not require gradle-wrapper.jar.
On Windows, use Android Studio or install Gradle 8.11.1 and run `gradle :app:assembleDebug`.
