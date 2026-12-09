<div align="center">

  <img src="icons/logo.png" alt="WalletQ logo" width="150">

  <h1>WalletQ — Private Personal Finance for Android</h1>

  <p><strong>Your money. Your data. Your control.</strong></p>

  <p>
    A free, open-source Android personal finance app for tracking accounts, income, expenses, transfers and budgets across independent profiles.
    <br>
    Offline-first financial workflows · Local data ownership · Multi-currency support
  </p>

  <p>
    <a href="https://github.com/Dr-SuBZeRo/WalletQ/releases/latest"><img src="https://img.shields.io/github/v/release/Dr-SuBZeRo/WalletQ?display_name=tag&style=flat-square&color=2563eb" alt="Latest release"></a>
    <a href="https://github.com/Dr-SuBZeRo/WalletQ/actions/workflows/release.yml"><img src="https://img.shields.io/github/actions/workflow/status/Dr-SuBZeRo/WalletQ/release.yml?branch=main&style=flat-square&label=build" alt="Build status"></a>
    <a href="https://github.com/Dr-SuBZeRo/WalletQ/blob/main/LICENSE"><img src="https://img.shields.io/github/license/Dr-SuBZeRo/WalletQ?style=flat-square" alt="Apache 2.0 license"></a>
    <a href="https://github.com/Dr-SuBZeRo/WalletQ/stargazers"><img src="https://img.shields.io/github/stars/Dr-SuBZeRo/WalletQ?style=flat-square" alt="GitHub stars"></a>
    <a href="https://github.com/Dr-SuBZeRo/WalletQ/issues"><img src="https://img.shields.io/github/issues/Dr-SuBZeRo/WalletQ?style=flat-square" alt="Open issues"></a>
    <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android"></a>
    <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin"></a>
    <a href="https://www.apache.org/licenses/LICENSE-2.0"><img src="https://img.shields.io/badge/license-Apache--2.0-blue?style=flat-square" alt="Apache License 2.0"></a>
  </p>


  <p>
    <img src="Image%20asset/walletq-promo-banner-dark-navy.png" alt="WalletQ personal finance app promotional banner" width="900">
  </p>

  <p>
    <a href="https://github.com/Dr-SuBZeRo/WalletQ/releases/latest">Download WalletQ</a> ·
    <a href="#features">Features</a> ·
    <a href="#privacy--data-ownership">Privacy</a> ·
    <a href="#build-from-source">Build from source</a> ·
    <a href="docs/project/ROADMAP.md">Roadmap</a> ·
    <a href="docs/README.md">Docs</a> ·
    <a href="CONTRIBUTING.md">Contribute</a>
  </p>
</div>

---

## What is WalletQ?

**WalletQ** is a free and open-source personal finance and money management app for Android. It helps you organise accounts, record income and expenses, track transfers, manage monthly budgets and review financial activity using independent financial profiles.

WalletQ is designed for people who want a practical **offline-first expense tracker and personal finance manager** without mandatory registration, bank linking, advertising or subscription tiers.

Financial records are stored locally on your device. You decide when to export an encrypted backup.

## Download

<sub>Latest stable release: <strong>v1.0.3</strong> · Android 8.0 (API 26) or newer</sub>

| Download | Purpose |
|---|---|
| **[Release APK](https://github.com/Dr-SuBZeRo/WalletQ/releases/download/v1.0.3/WalletQ-v1.0.3.apk)** | Recommended for normal installation. Signed with the WalletQ production certificate. |
| [Debug APK](https://github.com/Dr-SuBZeRo/WalletQ/releases/download/v1.0.3/WalletQ-v1.0.3-debug.apk) | Testing only. Contains debug-only demo data tools; not for normal use. |
| [Android App Bundle](https://github.com/Dr-SuBZeRo/WalletQ/releases/download/v1.0.3/WalletQ-v1.0.3.aab) | Distribution artifact for app-store workflows. |
| [SHA-256 checksums](https://github.com/Dr-SuBZeRo/WalletQ/releases/download/v1.0.3/SHA256SUMS.txt) | Verify downloaded release artifacts. |

For release history and future versions, visit **[GitHub Releases](https://github.com/Dr-SuBZeRo/WalletQ/releases)**.

> Android may ask you to allow installation from the browser or file manager used to open the APK. Only install APKs from the official WalletQ release page and verify checksums when appropriate.

## Features

### Personal finance and expense tracking
- Record income and expenses.
- Manage cash, bank, savings, credit-card and other account types.
- Track transfers between accounts, including supported cross-currency transfers.
- Review activity with date ranges, search and filters.
- View account balances and financial summaries.

### Independent financial profiles
- Organise finances into Personal, Business or Custom profiles.
- Keep each profile's accounts, transactions, categories, budgets and reports isolated.
- Switch between profiles without mixing their financial records.
- Use separate profiles for distinct financial workspaces; WalletQ does not provide shared household accounts.

### Budgeting and financial reports
- Create monthly budgets and category allocations.
- Review budget usage, remaining amounts and overspending.
- Explore spending insights and month-to-month comparisons.
- Review cash flow, category breakdowns, account distribution and period comparisons.

### Multi-currency money management
- Supported currencies: INR, USD, EUR, GBP, AED and JPY.
- Keep each account in its own currency.
- Use manually managed exchange rates.
- Preserve historical applied conversion information.
- Use currency-aware minor units and decimal precision rather than floating-point money calculations.

### Encrypted local backup and restore
- Export a complete application backup to a location you choose.
- Protect backup files with AES-256-GCM authenticated encryption and a password-derived key.
- Verify a backup before restoring it.
- Restore profiles, accounts, transactions, ledger records, budgets, exchange rates and portable preferences.
- Keep backups under your control; WalletQ cannot recover a forgotten backup password.
- Export and import individual profiles with `Create New Profile`, `Merge`, and `Replace` conflict resolution. See [Backup & Restore](docs/security-privacy/BACKUP_AND_RESTORE.md) and the [roadmap](docs/project/ROADMAP.md).

## App screenshots & feature showcase

WalletQ brings personal and business money management into one private, offline-first workspace.

<div align="center">
  <img src="Image%20asset/walletq-app-showcase-multipanel.png" alt="WalletQ Android app screens showing onboarding, dashboard, activity, accounts and financial reports" width="900">
  <br>
  <sub>WalletQ app overview — onboarding, dashboard, transaction activity, accounts and financial reports.</sub>
</div>

### Explore WalletQ

<div align="center">
  <img src="Image%20asset/walletq-feature-collage.png" alt="WalletQ feature overview collage" width="850">
  <br>
  <sub>Feature overview</sub>
</div>

<div align="center">
  <img src="Image%20asset/walletq-feature-graphic-01.png" alt="WalletQ feature highlight: accounts and transactions" width="32%">
  <br>
  <img src="Image%20asset/walletq-feature-graphic-02.png" alt="WalletQ feature highlight: budgeting and insights" width="32%">
  <br>
  <img src="Image%20asset/walletq-feature-graphic-03.png" alt="WalletQ feature highlight: privacy and encrypted backup" width="32%">
  <br>
  <sub>WalletQ feature highlights</sub>
</div>

## Privacy & data ownership

WalletQ is built around local data ownership:

- No mandatory account, login, email or phone number.
- No advertisements, analytics SDKs or tracking SDKs.
- Core financial workflows work offline.
- Financial records are stored in the app's private local database.
- No mandatory bank connection, cloud sync or remote financial-data service.
- Complete backups are initiated by the user and exported through Android's Storage Access Framework.
- The optional update checker contacts the public GitHub Releases API only when you manually request an update check.

Read the [Privacy and Data Ownership Policy](docs/security-privacy/PRIVACY.md).

## Technology

| Component | Technology |
|---|---|
| Platform | Android |
| Language | Kotlin |
| UI | Jetpack Compose and Material 3 |
| Architecture | MVVM with Clean Architecture principles |
| Local database | Room / SQLite |
| Preferences | DataStore |
| Dependency injection | Hilt |
| Asynchronous work | Kotlin Coroutines and Flow |
| Serialization | Kotlin Serialization |
| Testing | JUnit and AndroidX testing |
| License | Apache License 2.0 |

### Financial correctness

WalletQ uses integer minor units for money storage and calculations. Currency conversion uses decimal arithmetic and explicit rounding rules. Transactions are represented in a ledger-oriented model, with transfers and reversals handled as financial events rather than simple balance edits.

## Build from source

### Requirements
- JDK 17
- Android SDK 36
- Android Gradle Plugin and Kotlin versions declared by the project
- Git

### Clone

```bash
git clone https://github.com/Dr-SuBZeRo/WalletQ.git
cd WalletQ
```

### Build a debug APK

**Windows PowerShell**

```powershell
.\gradlew.bat assembleDebug
```

**macOS / Linux**

```bash
./gradlew assembleDebug
```

### Run unit tests

**Windows PowerShell**

```powershell
.\gradlew.bat testDebugUnitTest
```

**macOS / Linux**

```bash
./gradlew testDebugUnitTest
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

For full setup details, low-memory Gradle flags, and production signing, read [Development Setup](docs/development/DEVELOPMENT_SETUP.md) and [Signing Architecture](docs/release/SIGNING.md).

## Project status

The latest published release is **v1.0.3** (`versionCode = 4`). Public release and store publication are postponed for three months until **9 March 2027** to prioritize stability, issue resolution, code quality, and documentation. See the [development roadmap](docs/project/ROADMAP.md) for details.

| Area | Status |
|---|---|
| Android app foundation and onboarding | Implemented |
| Independent multi-profile workspaces | Implemented |
| Accounts, transactions, transfers and ledger | Implemented |
| Budgets and spending insights | Implemented |
| Financial reports | Implemented |
| Offline manual exchange rates | Implemented |
| Complete encrypted application backup & restore | Implemented |
| Single-profile backup and import (`Merge`, `Override`, `Rename`) | Implemented |
| R8 / ProGuard optimization & resource shrinking | Implemented |
| Public store publication (Google Play, F-Droid) | Postponed until 9 March 2027 |

## Documentation

Browse the full [Documentation Index](docs/README.md):

- [Architecture](docs/architecture/ARCHITECTURE.md) & [Database Schema (Room v7)](docs/architecture/DATABASE_SCHEMA.md)
- [Financial Rules & Ledger](docs/finance/FINANCIAL_RULES.md)
- [Privacy Policy](docs/security-privacy/PRIVACY.md) & [Backup & Restore Specification](docs/security-privacy/BACKUP_AND_RESTORE.md)
- [Development Setup](docs/development/DEVELOPMENT_SETUP.md) & [Testing Guide](docs/development/TESTING.md)
- [Release Process](docs/release/RELEASE_PROCESS.md), [Signing](docs/release/SIGNING.md) & [Distribution Readiness](docs/release/DISTRIBUTION.md)
- [Roadmap](docs/project/ROADMAP.md) & [Decisions](docs/project/DECISIONS.md)
- [Contributing Guidelines](CONTRIBUTING.md) & [Security Policy](SECURITY.md)

## Contributing

Bug reports, feature proposals, documentation improvements and code contributions are welcome.

Before opening an issue or pull request:
1. Search existing issues to avoid duplicates.
2. Read the [contribution guidelines](CONTRIBUTING.md).
3. For financial changes, include tests for arithmetic, currency handling, ledger integrity and profile isolation.
4. Avoid dependencies that introduce advertising, tracking or unnecessary network access.
5. Never include real financial records, passwords, signing keys or personal data in issues.

Use the issue templates to report bugs or suggest features.

## License

WalletQ is licensed under the **Apache License 2.0**. See [LICENSE](LICENSE).

## Developer

**SuBZeRo** · Independent Android developer

- [GitHub profile](https://github.com/Dr-SuBZeRo)
- [Developer website](https://dr-subzero.github.io/)
- [WalletQ repository](https://github.com/Dr-SuBZeRo/WalletQ)

<div align="center">
  <strong>WalletQ — Your money. Your data. Your control.</strong>
  <br>
  <sub>Free and open-source Android personal finance management.</sub>
</div>
