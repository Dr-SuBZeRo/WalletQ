# Changelog

All notable changes to **WalletQ** are documented in this file.

## [1.1.0] — 2026-12-11

Stability, backup/restore reliability, safe deletion, and navigation release (`versionCode = 5`, `versionName = "1.1.0"`).

### Added
- **Interactive Category Mapping & Restore Reliability (Phase 5B.6, Issues #2 & #5):**
  - Added deterministic per-import ID remapping and interactive category dependency resolution in `ProfileImportPlanner`, `SingleProfileImporter`, `BackupViewModel`, and `BackupScreen` for `Merge` and `Replace` profile imports.
  - Enforced cross-profile ownership isolation, category transaction-type compatibility, parent-before-child resolution, and post-import `AccountReconciliationEngine` verification.
- **Full-Screen Account & Transaction Details Navigation:**
  - Replaced modal detail sheets with dedicated `AccountDetailsScreen` (`account_details/{accountId}`) and `TransactionDetailsScreen` (`transaction_details/{transactionId}`) routes in `WalletQNavHost`, preserving caller back-stack and scroll state with single-Back pop behavior.
- **Category Management & Room v8–v9 (Issue #9):**
  - Added `sortOrder` on categories and accounts (`MIGRATION_7_8`, `MIGRATION_8_9`), profile-owned editable starter categories, `CategoriesScreen` hierarchy/reordering/archival/guarded deletion, and `v7`/`v8` -> `v9` backup starter-category materialization.

### Changed
- **Safe Transaction Deletion (Issue #13):**
  - Added independent-void guards for reversal/non-posted entries, detailed permanent-deletion confirmation showing affected accounts and balance impact, and atomic permanent deletion of correction chains with ledger balance recalculation.
- **Safe Profile Deletion With Financial Records (Issue #26):**
  - Enabled deletion of profiles containing accounts, transactions, ledger entries, budgets, and nested categories in foreign-key-safe order with record-count confirmation preview and atomic active-profile fallback.
- **Keyboard & Form Accessibility (Issue #8):**
  - Improved `imePadding`, window insets handling, and scrollable form layouts across bottom sheets and screens.

### Fixed
- **Regression Coverage:**
  - Added regression tests in `SingleProfileBackupAndImportTest`, `ProfileRepositoryTest`, and `SelfImplementationRegressionTest` covering category mapping, ownership isolation, safe profile/transaction deletion, and account reconciliation.

## [1.0.3] — 2026-12-06

Encrypted complete application backup & restore release (`versionCode = 4`, `versionName = "1.0.3"`).

### Added
- **Encrypted Complete Application Backup Export (Phase 5B.1):**
  - Added `BackupScreen`, `BackupViewModel`, and `BackupUiState` accessible from Settings (`MoreScreen` -> **Backup & Restore**), using Android Storage Access Framework (`ACTION_CREATE_DOCUMENT`) and password/confirmation validation.
  - Added `BackupCryptoEngine` (`AES/GCM/NoPadding` 256-bit + `PBKDF2WithHmacSHA256`, 52-byte `WALLETQ\x01` AAD header, chunked `Cipher.update()` + `Cipher.doFinal()`), `WqPkgContainer` (`WQPKG\x01` binary framing for `walletq_v7.db` + `preferences_v1.json`), `BackupRestoreCoordinator`, and `CompleteBackupExporter`.
- **Encrypted Complete Application Restore & Startup Recovery (Phase 5B.2):**
  - Added `CompleteBackupRestorer`, `SqliteBackupValidator`, `RestoreJournal` / `RestoreJournalStore`, and `RestoreRecoveryCoordinator` executed in `WalletQApplication.onCreate()` before Hilt initialization.
  - Added two-step SAF `OpenDocument` verification, friendly `BackupAuthenticationException` handling for wrong passwords/corrupted ciphertext, destructive confirmation dialog, and recoverable rollback of both SQLite database and DataStore preferences.

### Changed
- **Backup & Restore Settings & About Cleanup:**
  - Updated the Settings & About backup card to **Backup & Restore** with a vertical full-width button layout, and removed the redundant Privacy Guarantees card from the UI while keeping all privacy protections intact.
- **Maintenance & Dependency Optimization:**
  - Removed unused `androidx.work:work-runtime-ktx`, `androidx.room:room-testing`, and `androidx.test.espresso:espresso-core` dependencies from the Gradle build.

## [1.0.2] — 2026-12-02

Phase 4B completion release (`versionCode = 3`, `versionName = "1.0.2"`): budget correctness & profile isolation hardening, interactive budget dashboard insights, and offline manual exchange-rate management.

### What's New
- **Budget Correctness & Profile Isolation (Phase 4B.1):** Scoped `categoriesById` and `expenseCategories` strictly to system + active-profile categories, added authoritative `activeProfileIdFlow.first()` resolution on budget mutations, auto-dismissed open budget forms on profile switch, and preserved historical archived-category allocations on update while blocking new archived allocations.
- **Interactive Budget Dashboard & Insights (Phase 4B.2):** Added `BudgetInsightsEngine`, a 6-month single-currency comparison card with a native Compose `Canvas` chart (`Current`, `Completed`, and `No budget` months), category-level spending drill-down (`CategoryDrillDownSheet`), and deduplicated in-app budget alerts with DataStore-persisted configurable thresholds (`50%`, `75%`, `90%`, `100%`, and `>100%` Exceeded).
- **Offline Manual Exchange-Rate Management (Phase 4B.3):** Added `ExchangeRateRepository`, `ExchangeRatesScreen`, and `AddEditExchangeRateSheet` (accessible from Settings and Reports) supporting directional `1 BASE = RATE TARGET` entries (`INR`, `USD`, `EUR`, `GBP`, `AED`, `JPY`), effective-date selection, `Current` / `Historical` / `Scheduled` badges, edit/delete confirmation, and consolidated multi-currency report display (`AppliedExchangeRateInfo` & missing-rate warnings).

### Privacy & Reliability
- Financial data remains stored locally in Room (`walletq.db`, schema v7); no ads, subscriptions, or mandatory accounts.
- No automatic exchange-rate downloads or background network activity.
- Historical transactions and account balances are never rewritten when exchange rates change.

## [1.0.1] — 2026-12-01

UI polish, app identity, settings reorganization, and release improvements (`versionCode = 2`, `versionName = "1.0.1"`).

### Added
- **Adaptive Launcher Icon & Android Splash Screen:** Added `mipmap-anydpi-v26` adaptive icon layers (`ic_launcher_background`, `ic_launcher_foreground`) with proper safe-zone padding, updated legacy launcher PNGs without corner artifacts, and configured `Theme.WalletQ.Splash` with `installSplashScreen()` in `MainActivity`.
- **Manual GitHub Release Update Check:** Added user-initiated update check in Settings (`MoreScreen` / `MoreViewModel` / `GitHubUpdateChecker`) querying `https://api.github.com/repos/Dr-SuBZeRo/WalletQ/releases/latest` only when tapped, with semantic version comparison and graceful offline/rate-limit handling.
- **Debug Testing APK in Release Workflow:** Updated `.github/workflows/release.yml` to also build, verify, checksum, and attach `WalletQ-<tag>-debug.apk` (clearly labeled as debug-signed for testing only).

### Changed
- **Onboarding Welcome Branding:** Updated `OnboardingScreen` to prominently display the actual WalletQ icon artwork while preserving the Midnight Luxe dark fintech style and 5-step onboarding flow.
- **Account Card Visual Polish:** Removed the duplicate inner elevation/frame artifact on account cards in `AccountsScreen` and `HomeScreen` so each card renders as a single clean rounded gradient surface.
- **Settings & About Reorganization:** Moved app settings (Monthly Budgets, Appearance, Default Currency, Privacy Guarantees, Debug Demo Data) to the top of Settings, and placed App Updates and About WalletQ / Developer links (`https://github.com/Dr-SuBZeRo/WalletQ`, `https://github.com/Dr-SuBZeRo`, `https://dr-subzero.github.io/`) at the bottom.
- **Scoped Internet Permission:** Added `android.permission.INTERNET` strictly for user-initiated manual GitHub Release update checks; financial data remains 100% offline-first on device with zero background network calls or telemetry.

## [1.0.0] — 2026-12-01

Initial public release (`versionCode = 1`, `versionName = "1.0.0"`).

### Added
- **Independent Multi-Profile Architecture:** Support for independent `Personal`, `Business`, and `Custom` financial profiles, each with isolated accounts, transactions, ledger entries, categories, budgets, and financial reports.
- **5-Step Offline First-Launch Onboarding:** Welcome, Profile Type, Profile Details, Optional Initial Account, and Completion flow.
- **Double-Entry Financial Ledger:** Pure Kotlin `LedgerEngine` with integer minor-unit `Money` arithmetic, `BigDecimal` FX conversions, explicit transaction reversals/replacements, and `AccountReconciliationEngine`.
- **Accounts & Wallets:** Cash, Bank, Savings, Credit Card, Investment, and Other accounts with currency-grouped totals, liability presentation, and monthly summaries.
- **Activity & Transfers:** Date-grouped transaction timeline, search, multi-filter sheet, same-currency and cross-currency transfers, and ledger audit sheet.
- **Monthly Budgets & Financial Reports:** Monthly budget tracking with category allocations, `CashFlowTrendChart`, category breakdowns, period comparisons, and strict currency separation.
- **Debug-Only Multi-Profile Demo Data:** `Alex Personal`, `Sarah Personal`, and `SS Medical` 6-month INR datasets (excluded from release builds).
- **Release Signing & Verification:** Dedicated release signing configuration reading credentials from environment variables or untracked `signing.properties` / `keystore.properties`, plus GitHub Actions release workflow.

### Changed
- **Room Schema v7 (`MIGRATION_6_7`):** Non-destructive migration converting legacy household-scoped records to independent profiles and removing `households` and `household_members`.
- **Profile Isolation Audit:** Hardened active-profile resolution, custom category scoping, and archived-account deletion guards across all ViewModels and repositories (see `docs/PROFILE_ISOLATION_AUDIT.md`).
