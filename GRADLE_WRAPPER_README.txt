BUILD NOTE
The GitHub Actions workflow provisions Gradle 8.11.1 and builds with the installed `gradle` command.
This project ZIP intentionally does not depend on a gradle-wrapper.jar.
For a local build, install Gradle 8.11.1 and Android SDK Platform 35, then run:
  gradle :app:assembleDebug
The APK is generated at app/build/outputs/apk/debug/app-debug.apk.
