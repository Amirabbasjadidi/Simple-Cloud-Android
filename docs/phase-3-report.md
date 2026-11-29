# Phase 3 report: feature parity with the website (2026-11-30)

For the project owner and for the server repo's agent. Sections marked **Server** need a change in
`Amirabbasjadidi/Simple-Cloud`; everything else is app-side.

## Where Phase 3 stands

| PR | Content | Tested on emulator (local server) | Tested on the owner's phone (real server) |
|---|---|---|---|
| #10 | New folder, rename, move | ✔ | ✔ |
| #11 | Delete with Undo, folder delete, Trash | ✔ | ✔ |
| #12 | Multi-select: ZIP, move, delete; folder ZIP | ✔ | ✔ |
| #13 | Manual upload: choose the folder | ✔ | ✔ |
| #14 | Thumbnails (images, server thumbs, PDF/video drawn on the phone) | ✔ | ✔ |
| #15 | Preview: video/audio (Media3 1.11.1), PDF, text | ✔ | ✔ (video frame, not playback) |
| #16 | Share links and upload links | ✔ | pending (phone locked) |
| #17 | Fetch from URL | ✔ | pending |
| #18 | Storage usage in Settings | ✔ | pending |

#12–#18 are stacked: each is built on the one before and shows its predecessors' commits until
they are merged. Merge them in order; every PR targets `main`.

Every test on the real server used only `TEST_android_*` folders and files, and all were removed
afterwards (files, trash entries, Transfers rows, app-cache copies, Coil's image cache). Nothing
else on the account was touched. One open item: when the phone locked during #16's test, a
`TEST_android_L` folder may or may not have been created; check for it and delete it if present.

## Decisions worth knowing
- Several web dialogs became screens on the phone (share, upload link, fetch): the form plus the
  existing links don't fit a phone dialog.
- Media controls and their timeline stay left-to-right in the Persian UI (Material's bidirectional
  rule for media).
- Names inside Persian sentences are bidi-isolated (and sentences that start with a quoted name get
  a direction mark); Android otherwise picks the paragraph direction from a Latin file name.
- Multi-select can move several items at once (the web moves one at a time).
- The selection title is «n مورد»: the web's «n مورد انتخاب شده» didn't fit a 360 dp phone.

## Server change requests (none blocking)

### S4 (optional). `days` in `GET /api/trash`
The trash intro needs `TRASH_DAYS`. The app derives it from a file's `purge_at − deleted_at`, which
only works when the trash has a file. Adding `"days": 30` to the response would make it exact.

### S5 (worth doing). A small image for list thumbnails
Images have no thumbnail; the web and the app load `preview_url`, i.e. the whole photo, for a
40 dp tile (a 5 MB camera photo per row on mobile data). Suggestion: let `GET /files/<id>/thumb`
serve images too (a ~320 px JPEG made once on upload or on first request, like the audio covers),
and set `thumb: "ready"` for images. The app would switch to `thumb_url` with no other change.

## Phase 4 plan: distribution and in-app update (not built yet)

### (a) Release builds on GitHub Actions
`.github/workflows/release.yml`, on `push` of a tag `v*`:
1. `ubuntu-latest`, `actions/checkout`, `actions/setup-java` (Temurin 17), Gradle cache.
2. Install the SDK pieces the project needs (`platforms;android-37.2`, `build-tools;37.0.0`) with the
   runner's `sdkmanager`. Google's servers are reachable there, so no mirror.
3. Version from the tag: `v1.4.2` → `versionName = "1.4.2"`, `versionCode = 1*10000 + 4*100 + 2`,
   passed as Gradle properties (`-PversionName=… -PversionCode=…`). `build.gradle.kts` falls back to
   the current values for local builds.
4. Signing from repository secrets: `KEYSTORE_BASE64` (decoded to a temp file), `KEYSTORE_PASSWORD`,
   `KEY_ALIAS`, `KEY_PASSWORD`, written to `keystore.properties` in the runner only. Nothing is
   printed or committed.
5. `./gradlew testDebugUnitTest assembleRelease`, then `apksigner verify --print-certs`.
6. A GitHub Release for the tag with `simplecloud-<version>.apk` and `simplecloud-<version>.apk.sha256`.

The owner creates the secrets once (Settings → Secrets → Actions). The key must stay the same
forever, otherwise installed apps can't update.

### (b) In-app updater (needs the server endpoint)
- Settings → «به‌روزرسانی»: current version, and the latest one from the server.
- Check when the app starts (at most once a day) and on demand. If newer, a notice in Settings, plus
  a notification if the owner wants one (see Q4).
- Download the APK to the app's cache with Range resume (the existing download code), then check its
  size and SHA-256 against the server's values. Also check that the APK is signed with the **same
  certificate** as the installed app (`PackageManager.getPackageArchiveInfo` + signing info), so a
  wrong file uploaded by mistake is refused before Android is asked.
- Install with `PackageInstaller` (`REQUEST_INSTALL_PACKAGES`). The first time, Android asks the user
  to allow installs from Simple Cloud; the app explains why and opens that setting.
- The downloaded APK is deleted after installing or when it fails verification.

### Questions for the server side of (b)
1. **Endpoint and shape.** For example `GET /api/app/android` →
   `{"version_name": "1.4.2", "version_code": 10402, "size": …, "sha256": "…", "download_url": "/app/android.apk", "notes": "…"}`.
   The app needs an integer `version_code` to compare; a name alone is ambiguous.
2. **Auth.** Reachable with the device token (in `TOKEN_BLUEPRINTS`)? Without auth too (an unpaired
   app could still update)?
3. **Range** on the APK download, so a large download resumes?
4. **Prompting.** Should the app notify (notification) or only show it in Settings? Should there be a
   "minimum supported version" that the app must update to (for future API changes)?
5. **Release notes.** One text, or per language (fa / en)?
6. **Keys.** Confirm the admin will only upload APKs built by the release workflow (same key). The
   app will refuse any other signature.
