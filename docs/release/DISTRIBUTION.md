# WalletQ Distribution Readiness Guide

This document prepares WalletQ (`com.walletq`, Apache License 2.0) for **Google Play**, **F-Droid**, **GitHub Releases**, **Obtainium**, and **IzzyOnDroid** without publishing or submitting prematurely.

---

## 1. Google Play Readiness

- **App Title:** WalletQ — Offline Expense & Budget
- **Short Description (<=80 chars):** Private, offline-first personal finance, multi-profile ledger & budgets.
- **Full Description Draft:**
  WalletQ is a free, open-source, offline-first personal finance manager built for privacy and financial accuracy.
  - **Independent Profiles:** Separate Personal, Business, and Custom workspaces with strict data isolation.
  - **Double-Entry Ledger & Reconciliation:** Exact integer minor-unit arithmetic (`BigDecimal` only for currency conversion with `HALF_EVEN` rounding), same-currency & cross-currency transfers, and transaction reversals.
  - **Multi-Currency & Offline Exchange Rates:** Manage manual exchange rates with effective dates and consolidated reporting.
  - **Interactive Budgets:** Multi-month comparisons, category drill-downs, and configurable threshold alerts.
  - **Encrypted Local Backups:** Password-protected AES-256-GCM backups for complete app restore or single-profile Merge/Replace/Rename import.
  - **Privacy First:** No ads, no subscriptions, no accounts, no analytics or tracking SDKs.
- **Category:** Finance
- **Privacy Policy URL:** `https://github.com/Dr-SuBZeRo/WalletQ/blob/main/docs/PRIVACY.md`
- **Target API Compliance:** `targetSdk = 36` (`compileSdk = 36`, `minSdk = 26`), exceeding Google Play's current target API requirement.
- **Data Safety Assessment (Verified Against Source & Dependencies):**
  - **Data shared with third parties:** None.
  - **Data collected:** None. All financial data (accounts, transactions, ledger entries, budgets, exchange rates, preferences) is stored strictly locally in Room (`walletq.db`) and DataStore.
  - **Network usage:** `android.permission.INTERNET` is used solely by `GitHubUpdateChecker` when the user manually taps **Check for updates** (HTTPS GET to `https://api.github.com/repos/Dr-SuBZeRo/WalletQ/releases/latest` with `User-Agent: WalletQ-Android/<version>`; no financial or personal data is transmitted).
  - **Ads & App Access:** Contains no ads; no login or special access credentials required.
  - **Content Rating:** Everyone / IARC 3+ (non-transactional local personal finance tool; no gambling, real-money transactions, or UGC).
- **Store Listing & Track Checklist:**
  - [ ] App icon (512x512 PNG) & Feature Graphic (1024x500 PNG).
  - [ ] Phone screenshots (min 2, 16:9 or 9:16) covering Home, Activity, Budgets, Reports, and Backup & Restore.
  - [ ] Play App Signing configured (import developer RSA 4096-bit key or configure upload key).
  - [ ] Internal testing track upload & pre-launch report verification of signed `.aab`.

---

## 2. F-Droid Readiness

- **License Compliance:** Apache License 2.0 (`LICENSE` in repo root).
- **Source & Dependency Audit:** 100% open-source AndroidX, Jetpack Compose, Room, Hilt, DataStore, and Kotlinx libraries from Google Maven and Maven Central. Zero proprietary SDKs, zero Firebase/GMS dependencies, zero prebuilt native binaries.
- **Network & AntiFeatures Assessment:**
  - WalletQ declares `android.permission.INTERNET` only for manual GitHub release update checks (`GitHubUpdateChecker`).
  - F-Droid policy flags in-app self-updaters pointing to external APKs/releases (`UpdateCheck` AntiFeature or build flavor disabling the update check for F-Droid). Consider a `fdroid` product flavor or build-flag if zero-network F-Droid submission without AntiFeatures is desired.
- **Reproducible Builds:**
  - Universal APK (`app-release.apk`) with deterministic Gradle wrapper. Reproducible build verification requires matching JDK 17 / Android SDK build-tools and excluding non-deterministic timestamps if F-Droid signs/verifies against upstream APK.
- **Proposed F-Droid Metadata (`metadata/com.walletq.yml`):**
  ```yaml
  Categories:
    - Money
  License: Apache-2.0
  SourceCode: https://github.com/Dr-SuBZeRo/WalletQ
  IssueTracker: https://github.com/Dr-SuBZeRo/WalletQ/issues
  RepoType: git
  Repo: https://github.com/Dr-SuBZeRo/WalletQ.git
  Builds:
    - versionName: '1.0.3'
      versionCode: 4
      commit: v1.0.3
      subdir: app
      gradle:
        - yes
  AutoUpdateMode: Version
  UpdateCheckMode: Tags
  CurrentVersion: '1.0.3'
  CurrentVersionCode: 4
  ```

---

## 3. GitHub Releases, Obtainium & IzzyOnDroid

- **Recommended Release Asset Naming:**
  - `WalletQ-<version>-universal.apk` (signed release APK; note `.github/workflows/release.yml` currently names this `WalletQ-${GITHUB_REF_NAME}.apk` — keep consistent or update before next tag)
  - `WalletQ-<version>.aab` (signed Play App Bundle)
  - `SHA256SUMS.txt` (SHA-256 checksums)
  - Release notes + public signing certificate SHA-256 fingerprint (`a380724be60d9d2cfb2ae92ad316df460c070775dc016bb837afe30296c76fb4`)
- **Obtainium:** Compatible out of the box via GitHub Releases source (`https://github.com/Dr-SuBZeRo/WalletQ`), auto-matching the release `.apk` asset (exclude `-debug.apk` via filter or move debug APK out of primary release assets).
- **IzzyOnDroid:** Compatible via GitHub Releases APK + Fastlane/metadata structure (`fastlane/metadata/android/en-US/`) if added before submission; verifies APK against reproducible source build and checks for zero tracking SDKs.
