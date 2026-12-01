# WalletQ Release Signing & Verification Guide

WalletQ release builds (`assembleRelease` and `bundleRelease`) require a valid Android release keystore. Release builds **never** fall back to debug signing, and private keys or passwords must **never** be committed to Git.

---

## 1. Keystore Location & Security Rules

- **Recommended Keystore Path (outside Git repo):**
  - Windows: `C:\Users\<username>\.android\keystores\walletq-release.jks` (or `G:\Keystores\walletq-release.jks`)
  - macOS / Linux: `~/keystores/walletq-release.jks`
- **Recommended Alias:** `walletq-release`
- **Backup Requirements:**
  - Store at least two encrypted offline backups of the `.jks` file and passwords (e.g., encrypted USB drive + password manager).
  - Losing the upload/release keystore permanently prevents publishing updates under `com.walletq`.
- **Never:**
  - Commit `.jks`, `.keystore`, `.p12`, `signing.properties`, or `keystore.properties` to Git.
  - Print passwords in terminal logs, CI logs, or documentation.
  - Upload the keystore as a GitHub Release asset.

---

## 2. Generating a Keystore Locally

Run `keytool` (bundled with JDK 17) outside the repository:

```powershell
New-Item -ItemType Directory -Force -Path "$env:USERPROFILE\.android\keystores"
keytool -genkeypair -v `
  -keystore "$env:USERPROFILE\.android\keystores\walletq-release.jks" `
  -alias walletq-release `
  -keyalg RSA -keysize 4096 -validity 10000
```

You will be prompted for:
1. Keystore password (strong, unique passphrase)
2. Key password (strong passphrase; for PKCS12 keystores this matches the keystore password)
3. Distinguished Name fields (e.g., `CN=SuBZeRo, O=WalletQ`)

---

## 3. Configuring Gradle Signing Credentials

`app/build.gradle.kts` reads release signing credentials in this order:

1. **Environment variables** (recommended for CI and local shells):
   - `WALLETQ_KEYSTORE_PATH`
   - `WALLETQ_KEYSTORE_PASSWORD`
   - `WALLETQ_KEY_ALIAS`
   - `WALLETQ_KEY_PASSWORD`

Artifacts published per release tag:
- `WalletQ-<tag>.apk` (release-signed APK)
- `WalletQ-<tag>.aab` (release-signed App Bundle)
- `WalletQ-<tag>-debug.apk` (debug-signed APK for testing only)
- `SHA256SUMS.txt` (SHA-256 checksums for all three artifacts)
2. **Untracked local properties file** (`G:\WalletQ\signing.properties` or `G:\WalletQ\keystore.properties`):
   ```properties
   storeFile=C:/Users/<username>/.android/keystores/walletq-release.jks
   storePassword=<your-keystore-password>
   keyAlias=walletq-release
   keyPassword=<your-key-password>
   ```

If `assembleRelease` or `bundleRelease` is invoked without valid credentials, the build fails explicitly.

---

## 4. Building & Verifying Signed Artifacts

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
.\gradlew.bat testReleaseUnitTest --no-daemon
.\gradlew.bat lintDebug --no-daemon
.\gradlew.bat assembleRelease --no-daemon
.\gradlew.bat bundleRelease --no-daemon
```

### Verify APK Signature (`apksigner`)
```powershell
& "$env:ANDROID_HOME\build-tools\<version>\apksigner.bat" verify --verbose --print-certs app\build\outputs\apk\release\app-release.apk
```

### Verify AAB Signature (`jarsigner`)
```powershell
jarsigner -verify -verbose -certs app\build\outputs\bundle\release\app-release.aab
```

### Generate SHA-256 Checksums
```powershell
Get-FileHash app\build\outputs\apk\release\app-release.apk -Algorithm SHA256
Get-FileHash app\build\outputs\bundle\release\app-release.aab -Algorithm SHA256
```

---

## 5. GitHub Actions Release Workflow

`.github/workflows/release.yml` automates signed releases on `v*` tags using GitHub Actions Secrets:
- `WALLETQ_KEYSTORE_BASE64` (base64-encoded `.jks` file)
- `WALLETQ_KEYSTORE_PASSWORD`
- `WALLETQ_KEY_ALIAS`
- `WALLETQ_KEY_PASSWORD`

Artifacts published per release tag:
- `WalletQ-<tag>.apk` (release-signed APK)
- `WalletQ-<tag>.aab` (release-signed App Bundle)
- `WalletQ-<tag>-debug.apk` (debug-signed APK for testing only)
- `SHA256SUMS.txt` (SHA-256 checksums for all three artifacts)
