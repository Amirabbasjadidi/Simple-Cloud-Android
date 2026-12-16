# Releases

Pushing a tag `v<major>.<minor>.<patch>` (for example `v1.0.0`) runs
[.github/workflows/release.yml](../.github/workflows/release.yml). It runs the unit tests, builds both
apps signed (each with its own key), checks the signatures (and that the keys differ), and creates
one GitHub Release with:

- `simplecloud-1.0.0.apk` + `.sha256`: the files app (flavor `user`);
- `simplecloud-admin-1.0.0.apk` + `simplecloud-admin-1.0.0.apk.sha256`: the admin app (flavor `admin`).

The server's "Get the latest from GitHub" buttons pick the right file for each app.

- `versionName` is the tag without `v`: `1.0.0`.
- `versionCode` is `major × 10000 + minor × 100 + patch`: `v1.4.2` → `10402`. Minor and patch must
  stay below 100. A new tag must be higher than every earlier one, or phones refuse the update.

## One-time setup

### 1. Make the signing key

On your own computer, in PowerShell, outside the project folder. `keytool` comes with any JDK, for
example Android Studio's `jbr\bin\keytool.exe`.

```powershell
keytool -genkeypair -v -keystore simplecloud-release.jks -alias simplecloud -keyalg RSA -keysize 4096 -validity 36500
```

- It asks for a password. Use **letters and digits only** (no `\`): the workflow writes it into a
  properties file, where a backslash is an escape character.
- Name and organisation can be anything; they appear in the certificate only.
- The file is PKCS12, so the key password is the same as the keystore password.

**Back up `simplecloud-release.jks` and the password somewhere safe outside this computer**
(a password manager, for example). The key can never change: an APK signed with another key cannot
update the installed app, and phones would have to uninstall it (losing its settings) to install a
new one. The app's updater also refuses any APK not signed with this key.

### 2. Create the four secrets

GitHub → the repository → **Settings → Secrets and variables → Actions → New repository secret**:

| Name | Value |
|---|---|
| `KEYSTORE_BASE64` | The `.jks` file as Base64 (below) |
| `KEYSTORE_PASSWORD` | The password you chose |
| `KEY_ALIAS` | `simplecloud` |
| `KEY_PASSWORD` | The same password again |

To copy the Base64 text to the clipboard:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\simplecloud-release.jks")) | Set-Clipboard
```

Or set all four with the GitHub CLI (it prompts for each value, so nothing lands in your shell
history):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\simplecloud-release.jks")) | gh secret set KEYSTORE_BASE64 -R Amirabbasjadidi/Simple-Cloud-Android
```

```powershell
gh secret set KEYSTORE_PASSWORD -R Amirabbasjadidi/Simple-Cloud-Android
```

```powershell
gh secret set KEY_ALIAS -R Amirabbasjadidi/Simple-Cloud-Android
```

```powershell
gh secret set KEY_PASSWORD -R Amirabbasjadidi/Simple-Cloud-Android
```

### 3. The admin app's key

The admin app has its own keystore and four more secrets, set the same way: `ADMIN_KEYSTORE_BASE64`,
`ADMIN_KEYSTORE_PASSWORD`, `ADMIN_KEY_ALIAS`, `ADMIN_KEY_PASSWORD`. Back it up just as carefully:
without it the admin app can never be updated in place.

## Making a release

```powershell
git fetch origin
```

```powershell
git tag v1.0.0 origin/main
```

```powershell
git push origin v1.0.0
```

Follow it under the repository's **Actions** tab. If a step fails (a missing secret, a wrong
password, a failing test), no release is created: fix it, delete the tag (`git push origin :v1.0.0`
and `git tag -d v1.0.0`) and push it again.

Then, on the server's admin page, press "Get the latest from GitHub" in the Android app card and in
the Admin app card, so phones update from the server.

Pull requests run [.github/workflows/ci.yml](../.github/workflows/ci.yml): both apps' unit tests and
(unsigned) release builds.

## What the workflow does with the key

The keys are decoded into the runner's temporary folder and written into `keystore.properties`, used
for that build only, and deleted at the end of the job. It is never printed and never committed
(`*.jks` and `keystore.properties` are git-ignored). GitHub hides secret values in the logs.
