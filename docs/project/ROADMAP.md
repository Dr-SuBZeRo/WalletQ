# WalletQ Development Roadmap

**Project:** WalletQ  
**Developer:** SuBZeRo  
**Methodology:** Incremental Clean Architecture  
**Current Checkpoint:** WalletQ `v1.1.0` (`versionCode = 5`) — Backup/Restore Reliability, Safe Deletion & Navigation Release
**Release Schedule:** Public release postponed for 3 months until **9 March 2027** (prioritizing stability, issue resolution, code quality, and documentation)  
**Next Milestone:** Stability/issue maintenance through 9 March 2027, followed by public store & GitHub release publication

---

## Phase 1: Project Initialization & Architecture Baseline — Complete
- [x] Environment inspection (JDK 17, Android SDK 36, Gradle 8.13 wrapper).
- [x] Memory-optimized Gradle build toolchain (`-Xmx1536m`, SerialGC, in-process compiler).
- [x] Centralized dependencies in `gradle/libs.versions.toml`.
- [x] Material 3 Design System, Room Database foundation, SQLite foreign keys (`PRAGMA foreign_keys = ON;`), DataStore preferences, `Money` & `Currency` models, zero `INTERNET` permission.

---

## Phase 2 (2A–2D): Transaction & Double-Entry Ledger Engine — Complete
- [x] Pure Kotlin `LedgerEngine` (Income, Expense, Same-Currency & Cross-Currency Transfers, Reversals, Replacements, Ownership Isolation).
- [x] Room schema v3 (`transactions`, `ledger_entries`, `categories`), atomic `TransactionRunner`, and repositories.
- [x] `ActivityScreen` transaction creation, search, filtering, and reversal/replacement workflows.
- [x] Focused financial-integrity audit (checked arithmetic, `HALF_EVEN` rounding, missing rate guards).

---

## Phase 3 (3A–3B): Multi-Account Management & Reconciliation — Complete
- [x] Room schema v4 (`accounts` opening balance date, icon, color, description).
- [x] Account CRUD (`Cash`, `Bank Account`, `Savings Account`, `Credit Card`, `Other`), archiving, and balance adjustment workflows.
- [x] Credit card signed-balance accounting audit and read-only `AccountReconciliationEngine`.

---

## Phase 4A: Budget Management Foundation — Complete
- [x] Room schema v5 (`budgets`, `budget_category_allocations`).
- [x] `BudgetCalculationEngine` (`POSTED EXPENSE` scoping, currency/ownership isolation, `Math.addExact` / `BigDecimal`).
- [x] `BudgetRepository`, `BudgetViewModel`, and `BudgetsScreen` creation/editing/archiving foundation.

---

## UI/UX Redesign (Phases A, B1, B2, B3, B4A) — Complete
- [x] Phase A: Midnight Luxe Light/Dark design tokens, tabular `WalletQMonetaryTypography`, reusable components, `WalletQMotion`.
- [x] Phase B1: Vibrant `HomeScreen` dashboard (Net Worth, Income/Expense cards, Quick Actions, Account & Budget overviews, Recent Activity).
- [x] Phase B2: `ActivityScreen` timeline, monthly summary card, quick filter chips, and filter sheet.
- [x] Phase B3: Room schema v6 (`ProfileType`, `MIGRATION_5_6`), 5-step first-launch `OnboardingScreen`, `ModalNavigationDrawer`, `ProfilesScreen`, and active-profile isolation (refined in Room v7 / `MIGRATION_6_7` to independent profiles only; shared household management and cross-profile financial sharing are outside the current product scope).
- [x] Phase B4A: `AccountsScreen` redesign (profile context bar, sorting, collapsible sections, staggered animations, credit card liability badges) + Home bottom-bar navigation fix + Compose UI test stabilisation.

---

## Phase B5: Financial Reports, Analytics & Debug-Only Demo Data — Complete
- [x] `FinancialReportEngine` & `ReportModels` (date-range presets & custom range validation, cash flow, monthly trends, category breakdowns, account distribution, preceding-period comparisons, budget comparison, multi-currency & missing-rate rules).
- [x] `ReportsScreen`, `ReportsViewModel`, `ReportsFilterStateHolder`, and native Compose `Canvas` `CashFlowTrendChart`.
- [x] Debug-only Demo Data Mode (`src/debug` vs `src/release` source-set separation, isolated `WalletQ Demo` profile with positive Cash Wallet balance, `ProfileCleanupDao`, and release-build protection tests).

---

## Phase 4B: Full Budget Dashboard & Insights — Complete
### Phase 4B.1: Budget Correctness & Scope Hardening — Complete
- [x] Profile-scoped `categoriesById` and `expenseCategories` filtering in `BudgetViewModel` (system + active-profile custom categories only).
- [x] Authoritative `activeProfileIdFlow.first()` resolution on budget submit/archive/unarchive, automatic form sheet dismissal/reset on profile switch, and cross-profile `openEditBudgetSheet` / `addCategoryAllocation` guards.
- [x] Archived-category guard on new budget allocations (`BudgetRepositoryImpl`) while preserving existing historical archived allocations on update, plus safe `"Unavailable category"` / `"(Archived)"` fallback labels in `AddEditBudgetSheet` and `BudgetsScreen`.
- [x] Strict 3-profile isolation & calculation test suite (`BudgetProfileIsolationTest`: `Alex Personal`, `Sarah Personal`, `SS Medical`).

### Phase 4B.2: Interactive Budget Dashboard — Complete
- [x] `BudgetInsightsEngine` (6-month single-currency comparison, category-level drill-down, and deduplicated threshold alerts).
- [x] Configurable in-app alert thresholds (`50%` Informational, `75%` Warning, `90%` High Warning, `100%` Exhausted, `>100%` Exceeded) persisted in DataStore (`UserPreferences.budgetAlertConfig`).
- [x] Native Compose `Canvas` 6-month comparison bar chart, clickable category rows opening `CategoryDrillDownSheet`, and `BudgetThresholdSheet` in `BudgetsScreen`.

### Phase 4B.3: Offline / Manual Exchange Rate Management — Complete
- [x] `ExchangeRateRepository` & `ExchangeRateRepositoryImpl` reusing `ExchangeRateEntity` (`exchange_rates`, Room v7 unchanged) and `ExchangeRateDao` (`getById`, `getEffectiveRate`, `deleteById`).
- [x] `ExchangeRatesScreen`, `ExchangeRatesViewModel`, and `AddEditExchangeRateSheet` (add, edit, delete with confirmation, directional `1 BASE = RATE TARGET` validation, effective date picker, `Current`/`Historical`/`Scheduled` badges, accessible from Settings and Reports).
- [x] Report consolidation integration (`FinancialReportEngine.computeConsolidatedSummary`, `AppliedExchangeRateInfo`, `ConsolidatedCurrencyCard` showing applied rates & missing-rate warnings).

---

## Phase 5: Encrypted Local Backup & Release Preparation — In Progress
- [x] Phase 5A: Backup, WAL snapshot, bounded-memory decryption, recoverable full-restore journal, and conflict-resolution architecture (consolidated into [BACKUP_AND_RESTORE.md](../security-privacy/BACKUP_AND_RESTORE.md)).
- [x] Phase 5B.1: Complete Application Backup Export (`BackupCryptoEngine`, `WqPkgContainer`, `BackupRestoreCoordinator`, `CompleteBackupExporter`, `BackupScreen`, SAF `ACTION_CREATE_DOCUMENT`).
- [x] Phase 5B.2: Complete Application Restore & Startup Recovery (`CompleteBackupRestorer`, `SqliteBackupValidator`, `RestoreJournal`, `RestoreRecoveryCoordinator`, `WalletQApplication` pre-Hilt recovery, friendly authentication errors).
- [x] Phase 5B.3: Profile Export/Import with conflict resolution (`Merge`, `Override`, `Rename`) (`SingleProfileExporter`, `SingleProfileImporter`, `ProfileBackupPayload`).
- [x] Phase 5B.4–5B.5: Unified two-card Backup & Restore experience and restore refinement (`BackupScreen`, `BackupViewModel`, bounded categorized diagnostics).
- [x] Phase 5B.6: Restore Reliability — Merge & Replace Profile:
  - Deterministic profile import planning and per-import UUID remapping (`ProfileImportPlanner`, `SingleProfileImporter`) for custom categories, accounts, transactions, ledger entries, budgets, and budget allocations.
  - Category matching and hierarchy/reference remapping: matches target/system categories by ID or name + `transactionType` + parent hierarchy, rejects incompatible `transactionType` mappings, preserves system categories, and remaps `parentCategoryId`, `transaction.categoryId`, and `budgetAllocation.categoryId`.
  - Authoritative target profile identity and metadata policy: source profile ID collisions no longer block import; `MERGE` retains target profile metadata while `OVERRIDE` (Replace) adopts source metadata while preserving target `id` and `isDefault`.
  - Cross-profile ownership isolation: colliding primary keys owned by unrelated profiles are remapped to fresh UUIDs so unrelated profiles and their records remain untouched.
  - Atomic `TransactionRunner` execution with rollback on failure, derived account balance recomputation from opening balances + ledger entries, and `AccountReconciliationEngine` verification.
  - Restore preview diagnostics in `BackupScreen` showing source/target profile names & types, `Matched`/`Remapped`/`Insert`/`Skip`/`Replace` counts, and expandable `Category Mapping Decisions`.
  - Verified via automated unit/build/lint checks (`testDebugUnitTest`, `testReleaseUnitTest`, `compileDebugAndroidTestKotlin`, `assembleDebug`, `assembleRelease`, `lintDebug` — all PASS) and physical-device Merge & Replace testing by the developer.
- [x] Phase 5C: ProGuard / R8 optimization (`isMinifyEnabled = true`, `isShrinkResources = true`) and APK shrinking (automated checks PASS; physical-device validation completed by developer):
  - **R8 & Resource Shrinking Configuration:** Enabled `isMinifyEnabled = true` and `isShrinkResources = true` in `app/build.gradle.kts` (`release` buildType) using `proguard-android-optimize.txt` + `app/proguard-rules.pro`; debug builds remain untouched.
  - **Custom ProGuard Rules (`app/proguard-rules.pro`):** Minimal targeted rules preserving `SourceFile,LineNumberTable` (renamed to `SourceFile`) for crash retracing, `RoomDatabase` subclass no-arg `<init>()` for `WalletQDatabase_Impl` instantiation, and `*Annotation*,InnerClasses` for `kotlinx.serialization` models; relies on Room, Hilt, and `kotlinx.serialization` consumer rules.
  - **Release APK Size:** Baseline `13,497,921` bytes (~12.87 MiB) -> Optimized `2,790,099` bytes (~2.66 MiB) (**79.33% reduction**).
  - **Verification:** `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `assembleRelease`, and `lintDebug` all **PASS**; physical-device validation completed by developer.
- [x] Release signing and open-source distribution (`v1.0.0`, `v1.0.1`, `v1.0.2`, `v1.0.3`, `v1.1.0`).

---

## Phase 6: Release Engineering & Distribution Readiness — Readiness Complete (Publication Pending)
- [x] **Implementation & Verification Readiness:**
  - Audited release configuration (`app/build.gradle.kts`, `AndroidManifest.xml`, `data_extraction_rules.xml`, `backup_rules.xml`, `proguard-rules.pro`, `.github/workflows/release.yml`, `LICENSE`, `docs/PRIVACY.md`).
  - Verified signed release APK (`2,790,099` bytes) and AAB (`5,698,138` bytes) with `apksigner` (v2/v3, cert SHA-256 `a380724be60d9d2cfb2ae92ad316df460c070775dc016bb837afe30296c76fb4`), `aapt2`, and `jarsigner`; all 6 Gradle checks (`testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `assembleRelease`, `bundleRelease`, `lintDebug`) **PASS**.
  - Documented signing architecture ([SIGNING.md](../release/SIGNING.md)), release engineering process ([RELEASE_PROCESS.md](../release/RELEASE_PROCESS.md)), and Google Play / F-Droid / GitHub / Obtainium / IzzyOnDroid readiness ([DISTRIBUTION.md](../release/DISTRIBUTION.md)).
- [ ] **Publication (Postponed Until 9 March 2027 — Pending Developer Approval):**
  - Store graphics/screenshots, Play Console internal testing upload, F-Droid metadata submission, and tagged release publication are deferred until **9 March 2027** while prioritizing stability, issue resolution, code quality, and documentation. Release configuration and signing credentials remain intact.

### v1.1.0 Stabilization, Restore Reliability, Safe Deletion & Navigation (Complete)
- **Room v8–v9 & Category Management (Issue #9):** Added `sortOrder` for categories & accounts (`MIGRATION_7_8`, `MIGRATION_8_9`), profile-owned editable starter categories, `CategoriesScreen` hierarchy/reordering/archival/guarded deletion, unified ViewModel category scoping, and `v7`/`v8` -> `v9` backup starter-category materialization.
- **Transaction Lifecycle (Issue #13):** Added independent-void guards for reversal/non-posted entries, detailed permanent-deletion confirmation (type, description, amount, date, affected accounts, balance impact), and atomic permanent deletion of correction chains with ledger balance recalculation.
- **Profile Deletion (Issue #26), Budgets & Reconciliation:** Enabled full profile deletion (including accounts, transactions, ledger entries, budgets, and nested categories) in FK-safe order with record-count confirmation preview and atomic active-profile fallback; permanent budget deletion; signed-balance reconciliation (`parseSignedBalance`).
- **Navigation & Accessibility (Issue #8 + Account/Transaction Details):** Replaced `AccountDetailsSheet` and `TransactionDetailsSheet` modal flows with dedicated full-screen `AccountDetailsScreen` (`account_details/{accountId}`) and `TransactionDetailsScreen` (`transaction_details/{transactionId}`) routes, resolving single-Back pop behavior and preserving caller back stacks/scroll state.

### Issue #15: Custom Transaction Tags (In Progress — Automated Checks & Physical-Device Verification Pending)
- **Room v10 (`MIGRATION_9_10`):** Added `transaction_tags` (profile-scoped, unique `(profileId, normalizedName)`, `archivedAtEpochMs`) and `transaction_tag_cross_refs` (`ON DELETE CASCADE` on `transactionId`, `ON DELETE RESTRICT` on `tagId`), preserving all existing v9 data.
- **Tag Management & Assignment:** Added `TagRepository`, `TagsScreen`/`TagsViewModel` (create, rename, archive/restore, guarded delete, transaction usage counts), searchable multi-tag assignment on `AddTransactionSheet`, `TransferSheet`, and `TransactionDetailsContent` (including archived tag preservation).
- **Search, Filtering, Reports & CSV Export:** Added single/multi-tag `OR`/`AND` filtering in `ActivityScreen` & `ReportsScreen` (with unique-transaction aggregation so multi-tagged transactions are never double-counted) and SAF `TransactionCsvExporter` with deterministic `"; "` tag encoding.
- **Backup & Restore Compatibility:** Integrated `tags` and `transactionTagCrossRefs` into `ProfileBackupPayload`, `ProfileBackupValidator`, `SingleProfileExporter`, `ProfileImportPlanner`, `SingleProfileImporter`, and `SqliteBackupValidator` while maintaining `v7`–`v9` backward compatibility.

### Issues #10 & #12: Planned Payments & Savings Goals (In Progress — Automated Checks & Combined Physical-Device Verification Pending)
- **Room v11 (`MIGRATION_10_11`):** Added `planned_payments`, `planned_payment_occurrences`, `savings_goals`, and `savings_goal_entries` preserving all existing v10 data and Issue #15 tags.
- **Planned One-Time & Recurring Payments (Issue #10):** Implemented `RecurrenceScheduleEngine` (`java.time.LocalDate` with month-end clamping & leap-year handling), `PlannedPaymentRepository`, `PlannedPaymentsScreen`/`PlannedPaymentsViewModel`, explicit payment confirmation (creating a double-entry transaction or linking an existing posted transaction without double-counting), and offline `WorkManager` local reminders (`POST_NOTIFICATIONS` graceful fallback).
- **Savings Goals (Issue #12):** Implemented `SavingsGoalEngine`, `SavingsGoalRepository`, `SavingsGoalsScreen`/`SavingsGoalsViewModel` supporting multiple goals per profile, earmark-only vs transfer vs linked-transaction contributions/withdrawals, exact minor-unit progress, auto-completion/reopening, pause/archive history preservation, and v11 backup/restore (`Merge`, `Override`, `Rename`, and `v7`–`v10` compatibility).
