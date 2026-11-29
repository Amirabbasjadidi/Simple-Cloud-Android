# Phase 1 report: skeleton, API client, pairing (2026-11-29)

For the project owner and for the server repo's agent. Sections marked **Server** need a change in
`Amirabbasjadidi/Simple-Cloud`; everything else is app-side.

## Where Phase 1 stands

| PR | Content | State |
|---|---|---|
| #1 | Skeleton: Gradle, theme from `app.css`, fonts, icons, navigation | merged |
| #2 | API client + MockWebServer tests | merged |
| #3 | Pairing: QR + manual entry, Keystore token, revoked / disabled handling | this PR |
| 4 | File browser: folders, search, sort, open, download | next |
| 5 | Uploads: WorkManager, Room, resume (uses the finished-upload answer of server PR #29) | |
| 6 | Share target ("Share → Simple Cloud") | |

## What pairing does now (tested on a moto g73 5G, Android 14, against the real server)

- Scan the website's QR code (Settings → Devices → Add device), or type the server address + code.
  The app checks `GET /api/version`, pairs with `POST /api/devices/pair` (`name` = phone model,
  `platform` = `android`, `app_version`), and stores the token encrypted with an Android Keystore key.
- Both ways paired successfully on the phone, repeatedly.
- Server error messages are shown in Persian through `GET /api/i18n/fa`.
- Signed out on the website → the app returns to the pairing screen with
  «این دستگاه از حساب خارج شده است…» (only after a restart today, see B1).
- `403 account_disabled` → a notice on every tab, token kept (unit-tested, not seen on a device).

### The QR scanner problem and its fix
The first scanner (zxing-android-embedded, ZXing's Java decoder) never read the website's code from a
monitor, while the phone's camera app and Google Lens did. Tested on the PC with the scanner's own
sharp frames: ZXing Java finds the code but misreads its grid (`ChecksumException`); it decodes only
after shrinking the image to 30 %. Cause: the website's QR image (5 px per module) is scaled by the
browser to 220 px (and by Windows display scaling) with pixelated rendering, so modules are 6 or 7 px
wide unevenly. **zxing-cpp** (the maintained C++ successor) decodes the same frames. The app now has its
own scanner screen: CameraX preview, every frame decoded by zxing-cpp 3.2.0. Confirmed working on the
phone repeatedly. See S1 for an optional server-side improvement.

## Known bugs (found by the owner)

### B1. Signing a device out on the website is noticed only when the app restarts
- **Today:** the app checks the token (`GET /api/me`) once when it starts. While it stays open it keeps
  showing the main screens after the device was signed out.
- **Risk:** UI only. The server already rejects every request with the revoked token
  (`401 device_revoked`), so a signed-out phone **cannot** upload anything, now or once uploads exist.
- **Fix (app, next PR):** re-check on every return to the foreground, and route every API failure
  through `Account.handle()` (already written for this) so the first `401 device_revoked` from any call,
  uploads included, clears the token and shows the pairing screen. No server change.

### B2. «قطع اتصال» (Disconnect) in the app does not sign the device out on the server
- **Today:** Disconnect only makes the phone forget the server; the device stays listed on the
  website with a valid token. The dialog tells the user to sign it out on the website too.
- **Why the app can't fix it alone:** a device token gets `403 "Not available to apps."` on device
  management (`/api/devices/...`), so a device cannot revoke itself.
- **Server:** see S3. The app will call it on Disconnect once it exists.

## Requested app changes (no server change)

1. **Theme setting** with three options: follow the system (default, as now), dark, light. In
   Settings, persisted on the phone; the system bars and the window background follow it.
2. **Language picker on the pairing screen** (فارسی / English), not only in Settings after pairing.

Both go in a small app PR together with the B1 fix, before the file browser.

## Server change requests

### S3 (needed for B2). Let a device sign itself out
- `DELETE /api/devices/me` with the device's own `Authorization: Bearer <token>`.
- Deletes the calling device (same effect as the website's sign-out); `200 {"success": true}`.
- Allowed for device tokens (add the endpoint to `TOKEN_ENDPOINTS`); not reachable with a session
  cookie, or harmless if it is (no current device).
- After it, the same token gets `401 device_revoked` like today.
- Log it in the activity log like `device_revoke` (e.g. `device_unpair`, by the device).
- Document in `docs/api.md` §1 and add a test next to `test_token_scope_and_revoke`.
- The app treats it as best effort: if the phone is offline it still forgets the server locally and
  tells the user to sign the device out on the website.

### S1 (optional, robustness). Draw the pairing QR at an integer scale
The app now copes, but other scanners (and future clients) read more reliably when modules are
uniform: render the QR so each module is a whole number of CSS pixels at its displayed size (e.g.
`qr.createSvgTag(...)`, or a data URL whose pixel size equals the displayed size), keep
`image-rendering: pixelated`, and give it a quiet zone of 4 modules (today: 8 px image margin ≈ 1.6
modules, plus 8 px CSS padding).

### S2 (to discuss). The address inside the QR code
The QR carries `request.url_root`, the name the browser used (e.g. `http://cloud.lan`). A phone whose
DNS doesn't know that name can't use the QR and must type the IP. During testing the phone first could
not resolve `cloud.lan` (Wi-Fi DNS was 1.1.1.1 / 8.8.8.8, no local names) and later could. Options:
show the server's LAN IP next to the name in Add device, or let the admin set the address used for
pairing. Not blocking.

## Not tested yet
- TalkBack walk-through (the owner is checking on the phone).
- Disabled-account notice on a device (needs an admin to disable the account; covered by unit tests).
- Android 8–13, tablets, other phone brands; the scanner on phones without continuous autofocus.
