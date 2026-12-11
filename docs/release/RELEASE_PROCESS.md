# WalletQ Release Engineering Process

This document defines the repeatable build, verification, and release procedure for WalletQ (`com.walletq`).

---

## 1. Versioning Rules

- `versionCode` (`app/build.gradle.kts`): Strictly monotonically increasing integer (`5` for `1.1.0`).
- `versionName` (`app/build.gradle.kts`): Semantic Version `MAJOR.MINOR.PATCH` (`1.1.0`).
- Never modify `versionCode` or `versionName` until a new release is explicitly approved.

---

## 2. Release Build Configuration

- **Compile / Target SDK:** `36` | **Min SDK:** `26`
- **AGP / Kotlin / Gradle:** AGP `8.8.2`, Kotlin `2.0.21`, Gradle `8.13` wrapper
- **R8 & Shrinking (`release` buildType):**
  - `isMinifyEnabled = true`
  - `isShrinkResources = true`
  - Rules: `proguard-android-optimize.txt` + `app/proguard-rules.pro`
  - `isDebuggable` defaults to `false`

---

## 3. Local Verification & Build Commands (Low-Memory Sequential)

Run sequentially using `--no-daemon --max-workers=1`:

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx768m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
.\gradlew.bat testReleaseUnitTest --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx768m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
.\gradlew.bat assembleDebug --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx768m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
.\gradlew.bat assembleRelease --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx896m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
.\gradlew.bat bundleRelease --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx896m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
.\gradlew.bat lintDebug --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx768m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
```

---

## 4. Artifact Verification & Checksums

```powershell
$bt = "$env:ANDROID_HOME\build-tools\36.0.0"

# 1. Verify APK signature & certificate SHA-256 (must match a380724b...76fb4)
& "$bt\apksigner.bat" verify --verbose --print-certs app\build\outputs\apk\release\app-release.apk

# 2. Verify package metadata & non-debuggable release flags
& "$bt\aapt2.exe" dump badging app\build\outputs\apk\release\app-release.apk

# 3. Verify AAB signature
jarsigner -verify -certs app\build\outputs\bundle\release\app-release.aab

# 4. Generate SHA-256 checksums
Get-FileHash app\build\outputs\apk\release\app-release.apk, app\build\outputs\bundle\release\app-release.aab -Algorithm SHA256
```

---

## 5. CI / GitHub Actions Architecture

- **Existing Release Workflow (`.github/workflows/release.yml`):**
  - Triggers **only** on `push.tags: "v*"` or manual `workflow_dispatch` (never on pull requests).
  - Runs `testDebugUnitTest`, `testReleaseUnitTest`, `lintDebug`, builds signed `assembleRelease`, `bundleRelease`, and `assembleDebug`, verifies signatures with `apksigner` and `jarsigner`, generates `SHA256SUMS.txt`, cleans up decoded keystore in `if: always()`, and publishes on `v*` tags.
- **Recommended Secret-Free PR/Main CI Workflow (Not Yet Added):**
  - Trigger on `pull_request` and `push` to `main`.
  - Run `testDebugUnitTest`, `testReleaseUnitTest`, `lintDebug`, and `assembleDebug` without any signing secrets.

---

## 6. Release Publication Procedure (Postponed Until 9 March 2027)

> **Status:** Public release and store submissions are postponed until **9 March 2027** to prioritize stability, issue resolution, code quality, and documentation. Keep `versionCode = 4` (`1.0.3`), signing configuration, and release setup intact until release approval.

1. Complete physical-device testing of the R8-optimized `app-release.apk`.
2. Update `versionCode` and `versionName` in `app/build.gradle.kts` and update `CHANGELOG.md`.
3. Run all 6 sequential verification checks and archive `mapping.txt`.
4. Commit, push to `main`, create and push annotated tag `v<version>`.
5. Verify GitHub Actions workflow passes and attach/verify release assets (`WalletQ-<version>-universal.apk`, `WalletQ-<version>.aab`, `SHA256SUMS.txt`).
6. Upload verified `.aab` to Google Play Console (Internal Testing -> Closed/Open -> Production).
