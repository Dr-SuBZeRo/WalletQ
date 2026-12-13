# WalletQ Phase Implementation Checklist

## Phase 1: Foundation & Baseline Architecture
- [x] Environment inspection and Gradle 8.13 configuration.
- [x] Material 3 Design System (Fintech Blue, Teal, Neutral).
- [x] Room Database schema V2 with foreign keys and migrations.
- [x] Independent multi-profile relational model (`profiles`, profile-scoped accounts, transactions, categories, and budgets; household tables removed in Room v7).
- [x] Multi-currency metadata (INR, USD, EUR, GBP, AED, JPY).
- [x] DataStore preferences repository.
- [x] Network permission audit (`android.permission.INTERNET` scoped strictly to manual GitHub update check in v1.0.1).
- [x] Navigation Compose with 5 top-level destinations.

## Phase 2A: Financial Ledger Domain Engine
- [x] Define `TransactionType` (INCOME, EXPENSE, TRANSFER).
- [x] Define `TransactionStatus` (POSTED, REVERSED).
- [x] Define `LedgerEntryType` (CREDIT, DEBIT).
- [x] Define `TransferDetails` with optional `BigDecimalSerializer`.
- [x] Define `Transaction` domain model with ownership and audit fields.
- [x] Define `LedgerEntry` domain model with signed minor units.
- [x] Implement `LedgerEngine.validateTransaction` (positive amounts, currency match, ownership isolation).
- [x] Implement `LedgerEngine.generateLedgerEntries` (single entry for Income/Expense, paired entries for Transfer).
- [x] Implement same-currency transfer value conservation ($\Delta B_1 + \Delta B_2 = 0$).
- [x] Implement cross-currency transfer calculations with Banker's rounding (`HALF_EVEN`).
- [x] Implement `LedgerEngine.calculateAccountBalance` with checked arithmetic (`Math.addExact`).
- [x] Implement `LedgerEngine.calculateRunningBalances` chronological progression.
- [x] Implement `LedgerEngine.createReversal` preserving audit trail.
- [x] Implement `LedgerEngine.createReplacement` (reversal + replacement pairing).
- [x] Implement profile isolation validation: strict same-profile transaction & transfer boundaries, cross-profile blocking.
- [x] Write comprehensive unit tests in `LedgerEngineTest.kt` (21 tests covering income, expense, transfers, overflow, reversals, replacements, edge cases for JPY & INR).
- [x] Update documentation (`docs/FINANCIAL_RULES.md`, `docs/ARCHITECTURE.md`, `docs/IMPLEMENTATION_CHECKLIST.md`).

## Phase 2B: Room Database Integration & Repository Layer
- [x] Create `Category` domain model with system category defaults.
- [x] Create `TransactionEntity` with minor units, transfer details, and audit fields.
- [x] Create `LedgerEntryEntity` with signed minor units and composite indices.
- [x] Create `CategoryEntity` with hierarchy and ownership references.
- [x] Implement TypeConverters for `TransactionType`, `TransactionStatus`, `LedgerEntryType`, and `BigDecimal`.
- [x] Implement `TransactionDao`, `LedgerDao`, and `CategoryDao`.
- [x] Update `AccountDao` with `updateCurrentBalance` and profile-scoped queries.
- [x] Create bidirectional entity/domain mappers (`DatabaseMappers.kt`).
- [x] Implement `MIGRATION_2_3` in `WalletQDatabase` with non-destructive preservation and idempotent category seeding.
- [x] Export Room schema version 3 JSON (`app/schemas/com.walletq.core.database.WalletQDatabase/3.json`).
- [x] Implement `TransactionRunner` and `RoomTransactionRunner` for atomic database transactions.
- [x] Implement `TransactionRepository` and `TransactionRepositoryImpl` (validation via LedgerEngine, atomic writes, balance projections, reversals, replacements).
- [x] Implement `CategoryRepository` and `CategoryRepositoryImpl` (ownership guards, archival, delete restrictions).
- [x] Provide Hilt dependency injection bindings in `DatabaseModule` and `RepositoryModule`.
- [x] Write schema migration unit tests in `MigrationTest.kt` (table creation, indices, preservation, default category seeding).
- [x] Write repository unit tests in `TransactionRepositoryTest.kt` (income, expense, same-currency transfer, cross-currency transfer, reversal, replacement, rollback, ownership boundaries, historical balances).
- [x] Write category repository unit tests in `CategoryRepositoryTest.kt` (ownership boundaries, archival, deletion guards).
- [x] Comprehensive verification: `testDebugUnitTest`, `assembleDebug`, `lintDebug`.
- [x] Update documentation (`docs/DATABASE_SCHEMA.md`, `docs/ARCHITECTURE.md`, `docs/FINANCIAL_RULES.md`, `docs/IMPLEMENTATION_CHECKLIST.md`).

## Phase 2C: Transaction Management UI
- [x] Implement `MoneyInputParser` (`BigDecimal` currency precision validation, zero Float/Double).
- [x] Implement `TransactionViewModel` with `StateFlow<ActivityUiState>`, form states, filters, and duplicate submission prevention.
- [x] Implement `ActivityScreen` & `ActivityScreenContent` with chronological date grouping, search, and filters.
- [x] Implement `AddTransactionSheet` for Income and Expense entry with ownership and category validation.
- [x] Implement `TransferSheet` for same-currency and cross-currency transfers with conversion preview.
- [x] Implement `TransactionDetailsSheet` with double-entry ledger display and reversal confirmation dialog.
- [x] Add unit tests (`MoneyInputParserTest`, `TransactionViewModelTest`) and Compose UI tests (`ActivityScreenTest`).
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintDebug` and update documentation.

## Phase 3A: Account Management Foundation
- [x] Extend `Account` and `AccountEntity` with `openingBalanceDateEpochMs`, `description`, `iconIdentifier`, and `colorIdentifier` (`MIGRATION_3_4`, Room DB v4).
- [x] Implement `AccountRepository` and `AccountRepositoryImpl` with ownership validation, duplicate-name checks, auditable balance adjustments, archival consistency guards, and deletion protection.
- [x] Enforce archived-account exclusion in new transactions (`TransactionRepositoryImpl` & `TransactionViewModel`) while preserving historical display (`accountsById`).
- [x] Implement `AccountViewModel`, `AccountsUiState`, `AccountsScreen`, `AddEditAccountSheet`, `AccountDetailsSheet`, and `AdjustBalanceSheet`.
- [x] Add `AccountRepositoryTest`, `AccountViewModelTest`, `MIGRATION_3_4` tests, and archived-account regression tests in `TransactionRepositoryTest` and `TransactionViewModelTest`.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintDebug` and update documentation.

## Phase 3B: Account Integrity & Reconciliation
- [x] Audit Credit Card signed-balance accounting (purchases, payments, refunds, liability, transfers, reversals) and document model & limitations in `docs/FINANCIAL_RULES.md`.
- [x] Implement read-only `AccountReconciliationEngine` and `AccountReconciliationReport` detecting projection mismatches, missing/duplicate entries, currency mismatches, count inconsistencies, and incomplete reversals.
- [x] Integrate `reconcileAccount` and `observeAccountReconciliation` into `AccountRepository`, `AccountViewModel`, and `AccountDetailsSheet`.
- [x] Add `AccountReconciliationEngineTest` and `CreditCardAccountingTest`.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintDebug` and update documentation.

## Phase 4A: Budget Management Foundation
- [x] Create `Budget`, `BudgetPeriod`, `BudgetCategoryAllocation`, `BudgetSpendingSummary`, and `BudgetCalculationEngine`.
- [x] Add `BudgetEntity`, `BudgetCategoryAllocationEntity`, `BudgetDao`, `MIGRATION_4_5` (Room DB v5), and `5.json` schema export.
- [x] Implement `BudgetRepository` & `BudgetRepositoryImpl` with expense-only category validation, duplicate prevention, and profile authorization.
- [x] Implement `BudgetViewModel`, `BudgetsUiState`, `BudgetsScreen`, and `AddEditBudgetSheet` (secondary route from `MoreScreen`).
- [x] Add `BudgetCalculationEngineTest`, `BudgetRepositoryTest`, `BudgetViewModelTest`, and `MIGRATION_4_5` test in `MigrationTest`.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintDebug` and update documentation.

## UI/UX Redesign Phase A: Midnight Luxe Design System
- [x] Implement Midnight Luxe Dark & coordinated Light colour system + `WalletQThemeTokens` (`LocalWalletQColors`).
- [x] Refine `Typography` (with `WalletQMonetaryTypography` tabular figures), `Dimensions` (4dp grid), and `Shapes`.
- [x] Implement `WalletQMotion` with reduced-motion support (`rememberReducedMotion`).
- [x] Build reusable Midnight Luxe components (`WalletQCard`, `WalletQSummaryCard`, `WalletQSectionHeader`, `WalletQButtons`, `WalletQInputs`, `WalletQStatusIndicator`, `WalletQLoadingPlaceholder`, `WalletQOverlays`, `WalletQFinancialRows`).
- [x] Redesign 5-destination bottom navigation (`WalletQBottomBar`) with system inset handling and `WalletQNavHost` screen transitions.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintDebug` and update documentation.

## UI/UX Redesign Phase B1: IvyWallet-Inspired Home & Accounts Transformation
- [x] Extend `Color.kt` with vibrant accent palette (`VibrantEmerald`, `VibrantTurquoise`, `VibrantPurple`, `VibrantElectricBlue`, `VibrantWarmYellow`, `VibrantCoral`, `VibrantPink`) and `WalletQVibrantPalette.accountCardThemes`.
- [x] Implement `HomeViewModel` & `HomeUiState` backed by real `AccountRepository`, `TransactionRepository`, `BudgetRepository`, and `CategoryRepository` flows (zero fabricated data).
- [x] Redesign `HomeScreen` (removed developer architecture cards; added greeting, month & ownership selectors, Net Worth hero card with visibility crossfade, vibrant Income & Expense cards, Cash Flow, Quick Actions, Account Overview, Budget Overview, and Recent Activity).
- [x] Redesign `AccountsScreen` with vibrant gradient account cards, currency-grouped summaries, credit card liability presentation, and actual monthly income/expense summaries per account.
- [x] Upgrade `WalletQBottomBar` with integrated central Add action opening Quick Action sheet wired to real transaction/account workflows.
- [x] Add `HomeViewModelTest` and verify `testDebugUnitTest`, `assembleDebug`, `lintDebug`.

## UI/UX Redesign Phase B2: Activity Screen Redesign
- [x] Extend `TransactionFilterState` (`selectedCategoryId`, `activeFilterCount`) and `ActivityUiState` (`ActivityMonthlySummary`) in `TransactionViewModel`.
- [x] Redesign `ActivityScreen` with expandable search, compact monthly summary card, horizontally scrollable quick filter chips, dedicated `ActivityFilterSheet`, and removal of competing FABs.
- [x] Redesign `TransactionListItem` with vibrant semantic colours, category icon badges, time labels, tabular numerals, and subdued reversed status.
- [x] Add `TransactionViewModelTest` coverage and verify `testDebugUnitTest`, `assembleDebug`, `lintDebug`.

## Phase B3: Navigation Architecture & First-Launch Onboarding
- [x] Add `ProfileType` (`PERSONAL`, `BUSINESS`, `CUSTOM`), extend `Profile`/`ProfileEntity`, bump Room to v6 (`MIGRATION_5_6`) and v7 (`MIGRATION_6_7` removing household ownership), and remove silent `default-personal` seeding from `DatabaseCallback`.
- [x] Implement `ProfileRepository` & `ProfileRepositoryImpl` and DataStore `onboardingCompleted` state (skipping onboarding automatically for upgraded existing installations).
- [x] Implement 5-step offline-first `OnboardingScreen` & `OnboardingViewModel` (Welcome, Profile Type, Profile Details, Optional Account, Completion).
- [x] Fix `Home` bottom navigation back-stack handling (`popBackStack(HOME.route, inclusive = false)`), remove `More` from bottom navigation, and add `ModalNavigationDrawer` (`WalletQDrawerContent`) + `ProfilesScreen`.
- [x] Enforce active-profile isolation across `HomeViewModel`, `AccountViewModel`, `TransactionViewModel`, and `BudgetViewModel`.
- [x] Add `ProfileRepositoryTest`, `OnboardingViewModelTest`, `MIGRATION_5_6` test, and update `NavigationDestinationsTest` & `HomeViewModelTest`.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintDebug`.

## Phase B4A: Accounts & Wallets UI/UX Redesign
- [x] Add `AccountSortOrder`, `activeProfileName`, and type-appropriate default account card themes (`AccountVisuals.defaultColorIdForType` / `resolveThemeForAccount`).
- [x] Redesign `AccountsScreen` header with active profile context bar, sort/filter toggle, top-bar `+` action (removing competing `ExtendedFloatingActionButton`), and collapsible `Accounts` and `Archived Accounts` sections.
- [x] Upgrade `CurrencySummaryRow` and `VibrantAccountCard` with `WalletQMotion` staggered card entrance, press scale feedback, discrete balance transitions (`rememberReducedMotion()`-aware), credit card liability badges, and monthly income/expense pills.
- [x] Pass `AccountMonthlySummary` into `AccountDetailsSheet` to display monthly income and expenses alongside reconciliation and transactions.
- [x] Add `AccountViewModelTest` unit tests (132 total unit tests passing) and `AccountsScreenTest` Compose UI tests, and verify `testDebugUnitTest`, `assembleDebug`, `lintDebug`, and `connectedDebugAndroidTest` (9/9 passing on physical device).

## Phase B5: Financial Reports, Analytics & Debug-Only Demo Data
- [x] Implement `FinancialReportEngine` & `ReportModels` (cash flow, date-range presets & custom range validation, monthly trends, category breakdowns with archived/uncategorized preservation, account distribution, preceding-period comparisons, budget comparison, and multi-currency/missing-rate rules).
- [x] Implement `ReportsViewModel`, `ReportsFilterStateHolder`, `ReportsUiState`, native Canvas `CashFlowTrendChart`, and `ReportsScreen`.
- [x] Implement debug-only Demo Data Mode with strict `src/debug` / `src/release` source-set separation (`DemoDataManager`, `DebugDemoDataManager`, `NoOpDemoDataManager`, `ProfileCleanupDao`, and Settings `DemoDataDeveloperSection`).
- [x] Add `FinancialReportEngineTest`, `DebugDemoDataManagerTest`, and `ReleaseDemoProtectionTest` (141 debug & 141 release unit tests passing).
- [x] Verify `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `assembleRelease`, `lintDebug`, and `connectedDebugAndroidTest` (`9/9` passing on `I2217 - 16`, including positive `Demo Cash Wallet` running-balance verification at `c2a6fc2`).

## Profile Isolation Audit, Multi-Profile Demo & Release Signing
- [x] Complete full-stack Profile Isolation Audit (`docs/PROFILE_ISOLATION_AUDIT.md`), fixing `TransactionViewModel` active-profile & category scoping, stale `activeProfileId` fallback across all feature ViewModels, `ReportsViewModel` custom category scoping, and `ProfileRepositoryImpl.deleteProfile` archived-account & active-profile fallback guards.
- [x] Upgrade debug-only Demo Data Mode to 3 independent 6-month INR profiles (`Alex Personal`, `Sarah Personal`, `SS Medical`) with individual/all load, reset, remove, and switch controls, plus strengthened `DebugDemoDataManagerTest` & `ReleaseDemoProtectionTest`.
- [x] Configure release Gradle signing (`app/build.gradle.kts`, `.gitignore`, `docs/RELEASE_SIGNING.md`, `CHANGELOG.md`, `.github/workflows/release.yml`) with explicit failure when signing credentials are absent.

## Phase 4B.1: Budget Correctness & Scope Hardening
- [x] Scope `BudgetViewModel.uiState.categoriesById` to system + active-profile categories and pre-filter transactions by `ownerProfileId`.
- [x] Dismiss/reset open `AddEditBudgetSheet` form state on active-profile switch, resolve `activeProfileIdFlow.first()` on submit/archive/unarchive, and reject cross-profile `openEditBudgetSheet` / `addCategoryAllocation`.
- [x] Reject newly added archived categories in `BudgetRepositoryImpl.validateAndNormalizeBudget` while preserving existing historical archived allocations on update, and replace raw UUID category fallbacks with `"Unavailable category"` / `"(Archived)"` in `AddEditBudgetSheet` and `BudgetsScreen`.
- [x] Add `BudgetProfileIsolationTest` covering `Alex Personal`, `Sarah Personal`, and `SS Medical` (category-picker filtering, stale active-profile recovery, profile switching, cross-profile rejection, historical archived category preservation, and `POSTED EXPENSE`-only calculation eligibility).
- [x] Verify `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `lintDebug`, and `compileDebugAndroidTestKotlin` sequentially with `--no-daemon`.

## Phase 4B.2: Interactive Budget Dashboard
- [x] Implement `BudgetInsightsEngine` (`buildMultiMonthComparison`, `buildCategoryDrillDown`, `evaluateAlerts`) reusing `BudgetCalculationEngine` with checked minor-unit & `BigDecimal` arithmetic.
- [x] Persist configurable `BudgetAlertConfig` (`50%` / `75%` / `90%` / `100%`, `>100%` Exceeded) in DataStore (`UserPreferences`, `PreferencesRepositoryImpl`).
- [x] Add `BudgetAlertsSection`, `MultiMonthComparisonSection` (native `Canvas` 6-month chart + month breakdown), `CategoryDrillDownSheet`, and `BudgetThresholdSheet` in `feature/budgets/components/` and wire into `BudgetsScreen` / `BudgetViewModel`.
- [x] Add `BudgetInsightsEngineTest` covering monthly comparisons, empty months, category drill-down, threshold boundaries, `>100%` exceeded, currency separation, reversed/transfer exclusions, and cross-profile isolation.
- [x] Verify `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `lintDebug`, and `compileDebugAndroidTestKotlin` sequentially with `--no-daemon`.

## Phase 4B.3: Offline / Manual Exchange Rate Management
- [x] Extend `ExchangeRateDao` (`getById`, `getEffectiveRate`, `deleteById`) without modifying Room schema v7.
- [x] Add `ExchangeRate.parseRateInput`, `ExchangeRate.selectEffectiveRate`, and `ExchangeRate.convert` (reusing `Money.convertTo` with `BigDecimal` + `RoundingMode.HALF_EVEN` and overflow protection).
- [x] Implement `ExchangeRateRepository` & `ExchangeRateRepositoryImpl` bound in `RepositoryModule`.
- [x] Implement `ExchangeRatesViewModel`, `ExchangeRatesUiState`, `ExchangeRatesScreen`, and `AddEditExchangeRateSheet` (wired via `ROUTE_EXCHANGE_RATES` from both `MoreScreen` and `ReportsScreen`).
- [x] Enhance `ConsolidatedReportSummary` (`AppliedExchangeRateInfo`) and `ConsolidatedCurrencyCard` to display applied conversion rates and missing-rate warnings.
- [x] Add `ExchangeRateRepositoryTest`, `ExchangeRatesViewModelTest`, and `FinancialReportConversionTest`.
- [x] Verify `testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`, `lintDebug`, and `compileDebugAndroidTestKotlin` sequentially with `--no-daemon`.

## Issue #15: Custom Transaction Tags
- [x] Upgrade `WalletQDatabase` from v9 to v10 (`MIGRATION_9_10`) with `TransactionTagEntity` (`transaction_tags`) and `TransactionTagCrossRef` (`transaction_tag_cross_refs`), plus `10.json` exported schema.
- [x] Implement `TagDao`, `TagRepository`, `TagRepositoryImpl` (profile ownership, case-insensitive normalized uniqueness, archive/restore, guarded delete, atomic tag assignment).
- [x] Build `TagsScreen` / `TagsViewModel` (`ROUTE_TAGS` in drawer navigation) with active/archived sections, usage counts, create/rename sheet, and delete-with-warning dialog.
- [x] Integrate searchable multi-tag assignment into `AddTransactionSheet`, `TransferSheet`, `TransactionDetailsContent`, and `TransactionListItem`.
- [x] Add single/multi-tag `OR`/`AND` filtering to `ActivityScreen` / `ActivityFilterSheet` and `ReportsScreen` / `ReportsViewModel`, plus SAF `TransactionCsvExporter`.
- [x] Integrate tags and cross-refs into `ProfileBackupPayload`, `ProfileBackupValidator`, `SingleProfileExporter`, `ProfileImportPlanner`, `SingleProfileImporter`, and `SqliteBackupValidator` with `v7`–`v9` backward compatibility.
- [x] Add unit tests (`TagRepositoryTest`, `TagSearchReportAndCsvTest`, `SingleProfileTagBackupTest`, `MigrationTest.migration_9_to_10_createsTagTablesAndPreservesExistingData`).

## Issues #10 & #12: Planned Payments & Savings Goals
- [x] Upgrade `WalletQDatabase` from v10 to v11 (`MIGRATION_10_11`) with `planned_payments`, `planned_payment_occurrences`, `savings_goals`, and `savings_goal_entries`, plus `11.json` exported schema.
- [x] Implement `RecurrenceScheduleEngine`, `PlannedPaymentDao`, `PlannedPaymentRepositoryImpl`, `WorkManagerPlannedPaymentReminderScheduler`, `PlannedPaymentsViewModel`, and `PlannedPaymentsScreen`.
- [x] Implement `SavingsGoalEngine`, `SavingsGoalDao`, `SavingsGoalRepositoryImpl`, `SavingsGoalsViewModel`, and `SavingsGoalsScreen`.
- [x] Integrate v11 planned payments and savings goals into `ProfileBackupPayload`, `ProfileBackupValidator`, `SingleProfileExporter`, `ProfileImportPlanner`, `SingleProfileImporter`, `SqliteBackupValidator`, and `ProfileCleanupDao` (`v7`–`v10` backward compatible).
- [x] Add unit tests (`PlannedPaymentRepositoryTest`, `SavingsGoalRepositoryTest`, `PlannedAndGoalsBackupTest`, `MigrationTest.migration_10_to_11_createsPlannedPaymentsAndSavingsGoalsPreservingV10Data`).
