# Simple Cloud for Android

Native Android app for [Simple Cloud](https://github.com/Amirabbasjadidi/Simple-Cloud), a self-hosted
file cloud that runs on the local network. Kotlin + Jetpack Compose, minSdk 26 (Android 8).

Work in progress. The app talks to the server's API described in the server repo's `docs/api.md`.

## Building

You need:
- JDK 17 or newer (`JAVA_HOME` pointing at it)
- Android SDK with **Platform 37.2** and Build-Tools 37 (Android Studio installs these, or
  `sdkmanager "platforms;android-37.2" "build-tools;37.0.0"`)

Create `local.properties` in the project root (it is git-ignored) with your SDK path, using forward
slashes and the colon escaped, e.g. `sdk.dir=C\:/Users/you/AppData/Local/Android/Sdk`. Android Studio writes it for you.

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # unit tests
```

### If Google's servers are blocked on your network

`dl.google.com` / `maven.google.com` answer 404 in some countries, which breaks the Android Gradle
plugin, AndroidX and `sdkmanager`. The project itself always uses the official repositories; work
around it on your own machine only:

- **Gradle:** add a mirror in front of `google()` with an init script, e.g.
  `~/.gradle/init.d/google-mirror.init.gradle.kts`:
  ```kotlin
  val googleMirror = "https://maven.aliyun.com/repository/google"
  beforeSettings {
      pluginManagement.repositories { maven { url = uri(googleMirror) } }
      dependencyResolutionManagement.repositories { maven { url = uri(googleMirror) } }
  }
  ```
- **sdkmanager:** set `SDK_TEST_BASE_URL=https://mirrors.cloud.tencent.com/AndroidSDK/` before
  running it.

## Release signing

Release APKs are signed with your own key. The key and its passwords never go into git
(`*.jks`, `*.keystore` and `keystore.properties` are git-ignored).

1. Create a key once (keep the file and passwords safe: losing them means users must uninstall to
   update):
   ```
   keytool -genkeypair -v -keystore simplecloud-release.jks -alias simplecloud -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Create `keystore.properties` in the project root:
   ```
   storeFile=simplecloud-release.jks
   storePassword=…
   keyAlias=simplecloud
   keyPassword=…
   ```
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

Without `keystore.properties` the release build is unsigned (and can't be installed).

## Pairing with a server

Coming with the pairing feature: on the website open **Settings → Devices → Add device** and scan
the QR code in the app (or type the server address and code).

## Security notes

- **Cleartext HTTP is allowed** for every host (`res/xml/network_security_config.xml`). Simple Cloud
  runs on the local network over plain HTTP (e.g. `http://cloud.lan`) and the address is entered by
  the user, so it can't be listed in advance. Anyone on the same network can read that traffic; use
  the app on a network you trust.
- App data is excluded from Android backups (`allowBackup="false"`).

## Design

The app shares the website's design system (colours, fonts, icons, wording). See
[design/android.md](design/android.md) for what comes from where and the Android-only decisions.

Icons are generated from the web's sprite: `python tools/svg_to_vectors.py <server repo>/static/icons.svg`.

## Licences

Bundled fonts: [Vazirmatn](https://github.com/rastikerdar/vazirmatn) and
[Fira Sans](https://github.com/mozilla/Fira), both under the SIL Open Font License 1.1
(`app/src/main/assets/licenses/`).
