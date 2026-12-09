# WalletQ Development Roadmap

**Project:** WalletQ  
**Developer:** SuBZeRo  
**Methodology:** Incremental Clean Architecture  
**Current Checkpoint:** Phase 5C Automated Verification Complete (`isMinifyEnabled = true`, `isShrinkResources = true`; physical-device testing pending)  
**Next Milestone:** Physical-device validation of R8-optimized release APK (`Phase 5C`)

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
- [x] Phase 5A: Backup, WAL snapshot, bounded-memory decryption, recoverable full-restore journal, and conflict-resolution architecture (`docs/PHASE_5A_BACKUP_ARCHITECTURE.md`).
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
- [x] Phase 5C: ProGuard / R8 optimization (`isMinifyEnabled = true`, `isShrinkResources = true`) and APK shrinking (automated checks PASS; physical-device testing pending):
  - **R8 & Resource Shrinking Configuration:** Enabled `isMinifyEnabled = true` and `isShrinkResources = true` in `app/build.gradle.kts` (`release` buildType) using `proguard-android-optimize.txt` + `app/proguard-rules.pro`; debug builds remain untouched.
  - **Custom ProGuard Rules (`app/proguard-rules.pro`):** Minimal targeted rules preserving `SourceFile,LineNumberTable` (renamed to `SourceFile`) for crash retracing, `RoomDatabase` subclass no-arg `<init>()` for `WalletQDatabase_Impl` instantiation, and `*Annotation*,InnerClasses` for `kotlinx.serialization` models; relies on Room, Hilt, and `kotlinx.serialization` consumer rules.
  - **Release APK Size:** Baseline `13,497,921` bytes (~12.87 MiB) -> Optimized `2,790,097` bytes (~2.66 MiB) (**79.33% reduction**, saving `10,707,824` bytes).
  - **Automated Verification:** `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `assembleRelease`, and `lintDebug` all **PASS** (sequential `--no-daemon --max-workers=1`).
  - **Remaining Limitations & Status:** Manual physical-device verification of the R8-optimized release APK is **pending**; `connectedDebugAndroidTest` / emulator tests were not run.
- [x] Release signing and open-source distribution (`v1.0.0`, `v1.0.1`, `v1.0.2`, `v1.0.3`).
