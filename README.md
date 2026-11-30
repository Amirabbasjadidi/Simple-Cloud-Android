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
  fun org.gradle.api.artifacts.dsl.RepositoryHandler.googleMirror() = maven {
      url = uri(googleMirror)
      content { // only Google's groups: the mirror can answer 502 for others (e.g. KSP)
          includeGroupAndSubgroups("androidx")
          includeGroupAndSubgroups("com.android")
          includeGroupAndSubgroups("com.google.android")
          includeGroupAndSubgroups("com.google.testing.platform")
      }
  }
  beforeSettings {
      pluginManagement.repositories { googleMirror() }
      dependencyResolutionManagement.repositories { googleMirror() }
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

Published releases are built by GitHub Actions from a `v*` tag: see [docs/release.md](docs/release.md).

Phones update from the user's own server: the admin uploads the APK (or fetches the latest GitHub
release) on the server's admin page, and the app offers it in Settings → **Update**, with one
notification per new version. The app installs only an APK with the server's size and SHA-256,
the same package and version, and the same signing key as the installed app. Below the server's
minimum version the app asks for the update before anything else.

## Pairing with a server

No password ever reaches the app: it gets a device token.

1. On the website open **Settings → Devices → Add device**. It shows a QR code and the same server
   address and code as text, valid for 10 minutes and usable once.
2. In the app tap **Scan QR code** and point the camera at it, or type the server address (e.g.
   `cloud.lan` or `192.168.1.20`) and the code.
3. The app checks the address is a Simple Cloud server, pairs, and keeps the token encrypted with an
   Android Keystore key.

The server address in the QR code is the one the browser used to open the website. If the phone
can't resolve that name (many phones use public DNS that doesn't know local names like
`cloud.lan`), type the server's IP address instead.

To unpair: sign the device out on the website (Settings → Devices). **Disconnect** in the app's
Settings only makes the phone forget the server; the device stays listed on the website.

## Automatic backup

Settings → **Automatic backup**: switch it on, allow access to photos and videos, tick the phone
folders to back up and choose a server folder for each. New photos and videos are uploaded in the
background (Wi‑Fi only by default), even when the app is closed, and each one only once (the app
remembers what it uploaded by MediaStore id + size + date modified). Only photos and videos are
backed up; other files in Download need the manual upload or "Share → Simple Cloud".

### Real-phone test tooling

`app/src/androidTest/…/BackupTestFolder.kt` reports (`#report`) or removes (`#cleanup`) the
`TEST_backup…` files of a test folder on the server, using the phone's own pairing. It never touches
other files. See the comment at the top of the file for the `adb shell am instrument` command.

## Security notes

- **Cleartext HTTP is allowed** for every host (`res/xml/network_security_config.xml`). Simple Cloud
  runs on the local network over plain HTTP (e.g. `http://cloud.lan`) and the address is entered by
  the user, so it can't be listed in advance. Anyone on the same network can read that traffic; use
  the app on a network you trust.
- App data is excluded from Android backups and device-to-device transfer: the token is tied to this
  install, and its Keystore key can't be restored on another phone anyway.
- The camera is used only to read the pairing QR code; frames are decoded on the phone and never
  stored or sent.

## Design

The app shares the website's design system (colours, fonts, icons, wording). See
[design/android.md](design/android.md) for what comes from where and the Android-only decisions.

Icons are generated from the web's sprite: `python tools/svg_to_vectors.py <server repo>/static/icons.svg`.

## Licences

Bundled fonts: [Vazirmatn](https://github.com/rastikerdar/vazirmatn) and
[Fira Sans](https://github.com/mozilla/Fira), both under the SIL Open Font License 1.1
(`app/src/main/assets/licenses/`).
