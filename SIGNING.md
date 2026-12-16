# Signing the release APK

From version 10.0.0 the app is signed with a **private** keystore that is never committed to this repo.
GitHub Actions builds the release APK and signs it using 4 repository secrets.

## The 4 secrets to add

Repo → Settings → Secrets and variables → Actions → New repository secret:

| Secret name | Value |
|---|---|
| `KEYSTORE_BASE64` | The keystore file encoded in base64 (see below) |
| `KEYSTORE_PASSWORD` | The keystore (store) password you chose when generating it |
| `KEY_ALIAS` | The key alias (for example `cardtracker`) |
| `KEY_PASSWORD` | The key password (can be the same as the store password) |

## Generate a keystore (once, on your own computer)

```bash
keytool -genkeypair -v -keystore release.keystore -alias cardtracker \
  -keyalg RSA -keysize 2048 -validity 10000
```

Answer the questions and remember the passwords. **Back up `release.keystore` and its passwords somewhere safe** (password manager / offline copy). If you lose them you can never publish an update that installs over the old app again.

## Encode it for the secret

Linux/macOS:

```bash
base64 -w 0 release.keystore
```

Windows (PowerShell):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore"))
```

Paste the whole output as the value of the `KEYSTORE_BASE64` secret. Do not commit `release.keystore` — it is already in `.gitignore`.

## Local builds

Without the environment variables set, `assembleRelease` **fails**: the `checkReleaseSigning` task stops the build and names the missing values, so a release APK can never be signed with the throwaway debug key by accident. Debug builds (`assembleDebug`) are unaffected. To sign locally like CI does:

```bash
KEYSTORE_FILE=/path/to/release.keystore KEYSTORE_PASSWORD=... KEY_ALIAS=cardtracker KEY_PASSWORD=... ./gradlew assembleRelease
```
