<div align="center">

<img src="https://raw.githubusercontent.com/Amirabbasjadidi/Simple-Cloud/main/static/cloud.png" alt="Simple Cloud logo" width="120">

# Simple Cloud for Android

**Your own cloud in your pocket: the native Android app for a [Simple Cloud](https://github.com/Amirabbasjadidi/Simple-Cloud) server.**

[![Latest release](https://img.shields.io/github/v/release/Amirabbasjadidi/Simple-Cloud-Android?label=release)](https://github.com/Amirabbasjadidi/Simple-Cloud-Android/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)
[![License: GPL v3](https://img.shields.io/badge/license-GPLv3-blue.svg)](./LICENSE)
![Kotlin](https://img.shields.io/badge/kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Languages](https://img.shields.io/badge/UI-فارسی%20%7C%20English-4BA3E3)

[Install](#-install) · [Features](#-features) · [Pairing](#-pairing-with-a-server) · [Build from source](#-build-from-source) · [Server repo](https://github.com/Amirabbasjadidi/Simple-Cloud)

</div>

---

## 💡 What it is

Simple Cloud is a small, self-hosted file cloud that runs on your home or team network. This app
connects to it: browse and preview your files, upload from the phone, back up photos automatically,
share links, and play videos and music in your favourite player. It talks only to your own server,
usually over the local network with no internet needed, and it never stores your password.

## ✨ Features

<table>
<tr>
<td width="50%" valign="top">

### 📁 Files
- Folders, search across all folders, sorting, grid and list views
- Thumbnails for images, PDFs, videos and music covers
- Previews for images, video, audio, PDF and text
- **Play in another app:** videos (MKV included) and music stream to VLC, MX Player or any player you pick, with seeking, audio tracks and subtitles
- Rename, move, new folder, multi-select to download as ZIP, move or delete
- Open any file with another app, or save a copy to the phone

</td>
<td width="50%" valign="top">

### ⬆️ Upload & backup
- Upload many files at once, chunked and **resumable**, in the background with a progress notification
- **Share → Simple Cloud** from any app
- **Automatic backup** of photos and videos from the phone folders you pick (Wi‑Fi only by default)
- **Fetch from URL:** the server downloads a link for you
- Background downloads you can follow on the Transfers screen

</td>
</tr>
<tr>
<td valign="top">

### 🔗 Sharing
- Share links for files and folders, with optional expiry, password, download limit and required sign-in
- **Upload links:** let others drop files into one of your folders
- See and revoke every link

</td>
<td valign="top">

### 🗑️ Trash
- Deleted files go to the trash first
- Restore, delete forever, or empty the trash

</td>
</tr>
<tr>
<td valign="top">

### 🛡️ Privacy & security
- Pairs with a one-time code or QR: no password on the phone, only a revocable device token
- The token is encrypted with an Android Keystore key
- Talks only to your own server; app data is excluded from Android backups

</td>
<td valign="top">

### 🎨 Interface
- Persian (right-to-left) by default, English one tap away
- Light, dark or system theme
- Same look, icons and wording as the website; TalkBack friendly
- **Updates from your own server**, with a notification when a new version is there

</td>
</tr>
</table>

## 📦 Install

Android 8.0 (API 26) or newer.

- **From GitHub:** download `simplecloud-<version>.apk` from the [latest release](https://github.com/Amirabbasjadidi/Simple-Cloud-Android/releases/latest)
  (a `.sha256` file is next to it if you want to check it).
- **From your server:** open `http://<your-server>/app` on the phone, or scan the QR code on that page,
  and tap download. No internet needed. The admin puts the APK there from the admin page (upload it, or
  fetch the latest GitHub release with one button).

Android asks you to allow installing from your browser or file manager the first time.

After that, the app updates itself from your server: **Settings → Update**.

## 🔑 Pairing with a server

1. On the website open **Settings → Devices → Add device**. It shows a QR code, plus the server
   address and a code as text (valid for 10 minutes, usable once).
2. In the app tap **Scan QR code**, or type the server address (e.g. `cloud.lan` or `192.168.1.20`) and the code.
3. Done. The phone gets its own device token; your password never reaches it.

> [!TIP]
> If the phone can't find a name like `cloud.lan` (many phones use public DNS), type the server's IP address instead.

To unpair, sign the device out on the website (**Settings → Devices**). **Disconnect** in the app only
makes the phone forget the server.

## 🛡️ Simple Cloud Admin (separate app, admins only)

A second app, **Simple Cloud Admin**, built from this same code (a Gradle product flavor), with its own
package, signing key, name and icon. It manages the server from a phone and shows no files:
users (create, disable, admin role, quota, URL-download limit, network drive, reset password or 2FA,
delete with file transfer), server settings, the activity log, system/storage and database backups,
and the files app's APK on the server.

- **Install:** on the website's admin page press **Get the latest from GitHub** in the *Admin app* card,
  then download it from that card on the phone (or take `simplecloud-admin-<version>.apk` from the
  GitHub release).
- **Pair:** website → **Settings → Devices → Add admin app** (asks for your password again), then scan
  the `simplecloud-admin://` QR code in the admin app. A normal device code does not work in it (nor an
  admin code in the files app); the app says so and the code stays valid for the right app.
- It updates itself from the server (**Settings → Update**), like the files app.

## 🛠 Build from source

You need JDK 17+ and the Android SDK with **Platform 37.2** and **Build-Tools 37** (Android Studio
installs them, or `sdkmanager "platforms;android-37.2" "build-tools;37.0.0"`).

```bash
git clone https://github.com/Amirabbasjadidi/Simple-Cloud-Android.git
cd Simple-Cloud-Android
./gradlew assembleUserDebug     # the files app: app/build/outputs/apk/user/debug/app-user-debug.apk
./gradlew assembleAdminDebug    # the admin app: app/build/outputs/apk/admin/debug/app-admin-debug.apk
./gradlew testUserDebugUnitTest testAdminDebugUnitTest    # unit tests
```

Android Studio writes `local.properties` with your SDK path; on the command line create it yourself,
e.g. `sdk.dir=C\:/Users/you/AppData/Local/Android/Sdk` (forward slashes, colon escaped).

<details>
<summary><b>🎬 How "Play in another app" works</b></summary>

For a video or audio file the app asks the server for a temporary play link
(`POST /api/files/<id>/stream`) and hands it to Android's app chooser, so you pick VLC, MX Player or
any other player. The link works without sign-in so the player can open it, supports seeking, and
lasts as long as the server admin set (1–720 hours, 12 by default). It stops early if the file is
deleted or your password changes. The app asks for a fresh link on every tap and never keeps it.
If no player is installed, the app offers VLC or MX Player in the Play Store.

</details>

<details>
<summary><b>🌐 If Google's servers are blocked on your network</b></summary>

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

</details>

<details>
<summary><b>✍️ Release signing and publishing</b></summary>

Release APKs are signed with your own key. The key and its passwords never go into git
(`*.jks`, `*.keystore` and `keystore.properties` are git-ignored).

1. Create a key once (keep the file and passwords safe: losing them means users must uninstall to update):
   ```
   keytool -genkeypair -v -keystore simplecloud-release.jks -alias simplecloud -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Create `keystore.properties` in the project root (the `admin.` lines: the admin app's own key):
   ```
   storeFile=simplecloud-release.jks
   storePassword=…
   keyAlias=simplecloud
   keyPassword=…
   admin.storeFile=simplecloud-admin.jks
   admin.storePassword=…
   admin.keyAlias=simplecloud-admin
   admin.keyPassword=…
   ```
3. `./gradlew assembleRelease` → `app/build/outputs/apk/user/release/app-user-release.apk` and
   `app/build/outputs/apk/admin/release/app-admin-release.apk`.

Without a key in `keystore.properties` that app's release build is unsigned (and can't be installed).

Published releases are built by GitHub Actions from a `v<major>.<minor>.<patch>` tag
(`versionCode` = major × 10000 + minor × 100 + patch): see [docs/release.md](docs/release.md).

The in-app updater installs only an APK with the server's size and SHA-256, the same package and version,
and the same signing key as the installed app. Below the server's minimum version the app
asks for the update before anything else.

</details>

<details>
<summary><b>💾 Automatic backup details</b></summary>

Settings → **Automatic backup**: switch it on, allow access to photos and videos, tick the phone
folders to back up and choose a server folder for each. New photos and videos are uploaded in the
background, even when the app is closed, and each one only once (the app remembers what it uploaded
by MediaStore id + size + date modified). Only photos and videos are backed up; other files need the
manual upload or "Share → Simple Cloud".

`app/src/androidTest/…/BackupTestFolder.kt` reports (`#report`) or removes (`#cleanup`) the
`TEST_backup…` files of a test folder on the server, using the phone's own pairing. It never touches
other files. See the comment at the top of the file for the `adb shell am instrument` command.

</details>

<details>
<summary><b>🔒 Security notes</b></summary>

- **Cleartext HTTP is allowed** for every host (`res/xml/network_security_config.xml`). Simple Cloud
  runs on the local network over plain HTTP (e.g. `http://cloud.lan`) and the address is entered by
  the user, so it can't be listed in advance. Anyone on the same network can read that traffic; use
  the app on a network you trust.
- A play link for another app works without sign-in until it expires; anyone who gets it can play
  that one file. The app never stores or shows it.
- App data is excluded from Android backups and device-to-device transfer: the token is tied to this
  install, and its Keystore key can't be restored on another phone anyway.
- The camera is used only to read the pairing QR code; frames are decoded on the phone and never
  stored or sent.

</details>

<details>
<summary><b>🎨 Design and project layout</b></summary>

The app shares the website's design system (colours, fonts, icons, wording). See
[design/android.md](design/android.md) for what comes from where and the Android-only decisions.
Icons are generated from the web's sprite: `python tools/svg_to_vectors.py <server repo>/static/icons.svg`.

| Path | What's there |
|---|---|
| `app/src/main/java/…/api/` | The server's HTTP API (`docs/api.md` in the server repo) |
| `…/auth/` | Pairing, QR scanning, the device token |
| `…/files/` | Folders, previews, trash, share and upload links, fetch from URL |
| `…/upload/` | Upload queue, background uploads and downloads, Share → Simple Cloud |
| `…/backup/` | Automatic photo and video backup |
| `…/update/` | Updates from the server |
| `app/src/main/res/values/` | Persian strings (default); `values-en/` English |

</details>

## 🔗 Server

The app needs a Simple Cloud server: install it from
**[Amirabbasjadidi/Simple-Cloud](https://github.com/Amirabbasjadidi/Simple-Cloud)**, which also
documents the API the app uses (`docs/api.md`).

## 📄 License

[GNU GPL v3.0](./LICENSE).

Bundled fonts: [Vazirmatn](https://github.com/rastikerdar/vazirmatn) and
[Fira Sans](https://github.com/mozilla/Fira), both under the SIL Open Font License 1.1
(`app/src/main/assets/licenses/`).
