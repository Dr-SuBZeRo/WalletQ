# WalletQ Architecture Specification

**Application:** WalletQ  
**Developer:** SuBZeRo  
**Package:** `com.walletq`  
**License:** Apache License 2.0  
**Current Phase:** Release `v1.1.0` (`versionCode = 5`)
**Database Schema Version:** 11  

> **Current implementation snapshot (WalletQ v1.1.0 + Issues #10, #12 & #15):** Independent Personal, Business and Custom profiles; Room schema v11 (`transaction_tags` + `transaction_tag_cross_refs` for custom tags, `planned_payments` + `planned_payment_occurrences` for one-time & recurring payments with WorkManager local reminders, `savings_goals` + `savings_goal_entries` for contribution/withdrawal tracking alongside `sortOrder` and profile-owned starter categories); budget dashboard and offline manual exchange-rate management; complete AES-256-GCM encrypted application backup/restore and single-profile export/import (`Merge`, `Override`, `Rename`); safe transaction deletion and profile deletion; full-screen Account and Transaction Details navigation; tag-filtered reports and CSV export; and R8 minification + resource shrinking. See [ROADMAP.md](../project/ROADMAP.md) and [BACKUP_AND_RESTORE.md](../security-privacy/BACKUP_AND_RESTORE.md).

---

## 1. Architectural Philosophy & Principles

WalletQ is engineered as a privacy-first, offline-first personal and multi-profile financial management platform. WalletQ currently uses independent financial profiles. Shared household management and cross-profile financial sharing are outside the current product scope.

The software architecture is governed by five core tenets:
1. **Uncompromising Privacy:** Financial data is personal and sensitive. WalletQ requires zero accounts, zero phone numbers, and has zero analytics or tracking SDKs. Starting in v1.0.1, `android.permission.INTERNET` is declared strictly for user-initiated manual GitHub Release update checks in Settings—financial data never leaves the device and no background network calls are performed.
2. **Single Source of Truth (SSOT):** The local SQLite/Room database (`walletq.db`) is the sole authoritative state of truth on the device.
3. **Clean Architecture & Unidirectional Data Flow (UDF):**
   - **Presentation Layer (Jetpack Compose):** Consumes immutable UI state streams and dispatches user intentions as events. Contains zero financial calculation or database access logic.
   - **Domain Layer (Kotlin):** Pure business entities (`Transaction`, `LedgerEntry`, `TransferDetails`, `Category`, `Money`, `Currency`, `Account`, `Profile`, `ProfileType`, `ExchangeRate`, `LedgerEngine`) completely isolated from Android SDK dependencies.
   - **Data Layer (Room + DataStore):** Concrete implementations of persistence, schema definitions, DAOs, indices, atomic transaction runner, and preference management.
   - **Repository Layer:** Mediates between Domain and Data layers, coordinating `LedgerEngine` domain validation, double-entry ledger persistence, balance projection, and atomic transaction boundaries.
4. **Deterministic Financial Math:** Monetary amounts are stored as exact 64-bit signed integers representing minor units, entirely avoiding binary floating-point round-off errors.
5. **Immutable Event Ledger & Auditability:** Transactions generate immutable atomic ledger entries. Financial corrections use compensating reversals rather than destructive updates. Financial records use `RESTRICT` foreign keys preventing accidental cascade deletion.

---

## 2. Layer Diagram

```
+-------------------------------------------------------------+
|                     Presentation Layer                      |
|       Jetpack Compose Material 3 UI (Screens & Components)   |
|            MainViewModel (StateFlow, UI State)              |
+------------------------------+------------------------------+
                               |
                               v
+-------------------------------------------------------------+
|                      Repository Layer                       |
|   TransactionRepository (Atomic Writes, Balance Projection) |
|   CategoryRepository (Ownership, Archival & Delete Guards)  |
+------------------------------+------------------------------+
                               |
                               v
+-------------------------------------------------------------+
|                        Domain Layer                         |
|     Financial Ledger Engine (LedgerEngine, Transaction,      |
|    LedgerEntry, TransferDetails, Reversal/Replacement,      |
|              Category, Money, Currency, Profile)             |
+------------------------------+------------------------------+
                               ^
                               |
+-------------------------------------------------------------+
|                         Data Layer                          |
| Room Database (Version 7), TransactionRunner, DAOs:         |
| (TransactionDao, LedgerDao, CategoryDao, AccountDao,        |
|  ProfileDao, BudgetDao, CurrencyDao, ExchangeRateDao)       |
| DataStore Preferences                                       |
+------------------------------+------------------------------+
                               |
                               v
+-------------------------------------------------------------+
|                          Core Layer                         |
|      Design System (M3 Tokens, Theme, Colors, Typography)   |
|      Navigation (5 Top-Level Destinations, NavHost)         |
|      Dependency Injection (Hilt Singleton Component)        |
+------------------------------+------------------------------+
```

---

## 3. Financial Ledger Domain Architecture (Phase 2A)

The core domain layer encapsulates all double-entry and ledger logic in pure Kotlin:

- **`Transaction`**: Immutable business event capturing income, expenses, or transfers with positive magnitude `amount: Money`, ownership scope, and lifecycle status (`POSTED`, `REVERSED`).
- **`LedgerEntry`**: Atomic credit/debit record affecting a single account with signed minor units (`+` for CREDIT, `-` for DEBIT).
- **`TransferDetails`**: Encapsulates destination account, destination amount, applied exchange rate, and rate reference for both same-currency and cross-currency transfers.
- **`Category`**: Domain classification model for transactions, supporting predefined system categories as well as profile-scoped user-defined categories.
- **`LedgerEngine`**: Pure domain service responsible for:
  - Transaction semantic validation.
  - Generating double-entry ledger entries.
  - Deriving account balances with overflow prevention (`Math.addExact`).
  - Generating transaction reversals and replacements while preserving audit trails.
  - Enforcing strict profile boundary isolation.

---

## 4. Room Database & Repository Architecture (Phase 2B)

The persistence and repository layer connects the pure domain engine to Room:

1. **Room Entities:**
   - `TransactionEntity`: Maps `Transaction` domain model into `transactions` table with full transfer details, audit IDs, and strict foreign keys.
   - `LedgerEntryEntity`: Maps `LedgerEntry` domain model into `ledger_entries` table with signed minor units and composite indices `(accountId, timestampEpochMs)`.
   - `CategoryEntity`: Maps `Category` domain model into `categories` table with system category flags and hierarchical self-references.

2. **Atomic Transaction Runner (`TransactionRunner`):**
   - Coordinates multi-table atomic writes (`transactions`, `ledger_entries`, `accounts`) inside `database.withTransaction`.
   - Guarantees that no transaction is ever persisted without its accompanying ledger entries.
   - Guarantees immediate rollback on validation failure, constraint violation, or arithmetic overflow.

3. **Repository Implementations:**
   - `TransactionRepositoryImpl`: Validates business rules via `LedgerEngine`, persists transactions and ledger entries, updates account balances atomically, and handles reversals and replacements.
   - `CategoryRepositoryImpl`: Validates category profile boundaries (system vs profile-scoped), handles archival, and prevents physical deletion of categories referenced by posted transactions.

4. **Schema Migrations:**
   - `MIGRATION_1_2` through `MIGRATION_8_9`: Non-destructive migrations up to Room Version 9 (`MIGRATION_6_7` drops household tables; `MIGRATION_7_8` adds `categories.sortOrder`; `MIGRATION_8_9` adds `accounts.sortOrder`, materializes editable profile-owned starter categories, and remaps existing transaction/budget/parent links).

---

## 5. Transaction Management Presentation Layer (Phase 2C)

The presentation layer connects `TransactionRepository`, `CategoryRepository`, and Room DAOs to Material 3 Jetpack Compose interfaces:

1. **`TransactionViewModel` (`@HiltViewModel`):**
   - Combines reactive `Flow` streams from `TransactionRepository`, `CategoryRepository`, `AccountDao`, and `ProfileDao` into an immutable `StateFlow<ActivityUiState>`.
   - Manages `TransactionFormState` (Income/Expense) and `TransferFormState` (Same-Currency and Cross-Currency).
   - Uses `MoneyInputParser` (`BigDecimal`) to validate currency-specific decimal precision without `Float` or `Double`.
   - Enforces duplicate submission prevention (`isSubmitting`) and coordinates reversals via `TransactionRepository.reverseTransaction`.

2. **UI Screens & Sheets (`com.walletq.feature.activity`):**
   - `ActivityScreen` & `ActivityScreenContent`: Chronological date-grouped transaction list with search, ownership, type, account, and date-range filters, plus Loading, Empty, and Error states.
   - `AddTransactionSheet`: Income/Expense entry sheet with ownership context switching, account currency display, category picker, and Material 3 date picker.
   - `TransferSheet`: Dedicated transfer interface with same-account prevention, prefilled/manual exchange rate support, and live Banker-rounded conversion preview.
   - `TransactionDetailsSheet`: Full audit view showing transfer metadata, original/reversal references, double-entry ledger entries, and explicit reversal confirmation dialog.

---

## 6. Account Management Foundation (Phase 3A)

1. **Schema & Domain Extensions (`MIGRATION_3_4`, Version 4):**
   - `AccountEntity` and `Account` include `openingBalanceDateEpochMs`, optional `description`, `iconIdentifier`, and `colorIdentifier`, with non-destructive `ALTER TABLE` migration from Version 3.
   - `AccountType` exposes stable enum identifiers (`CASH`, `BANK`, `SAVINGS`, `CREDIT_CARD`, `INVESTMENT`, `OTHER`) with display labels.

2. **Repository & Ledger Integrity (`AccountRepository`, `AccountRepositoryImpl`):**
   - Enforces profile boundaries (`account.profileId`) and duplicate account name prevention within each profile.
   - Preserves `initialBalanceMinorUnits` and `openingBalanceDateEpochMs` on descriptive edits (`updateAccountDetails`).
   - Provides auditable balance corrections (`adjustBalance`) that record `"Opening balance adjustment"` transactions and ledger entries instead of mutating historical records.
   - Prevents physical deletion of accounts with financial history (`deleteAccount`), enforces ledger-projection consistency before archiving (`archiveAccount`), and excludes archived accounts from new transaction selectors while keeping them visible in historical transaction views.

3. **Presentation Layer (`com.walletq.feature.accounts`):**
   - `AccountViewModel` & `AccountsUiState`: Groups active balances strictly by currency (never summing unlike currencies), supports search, ownership, type, and archived filters.
   - `AccountsScreen`, `AddEditAccountSheet`, `AccountDetailsSheet`, `AdjustBalanceSheet`: Material 3 account management experience with account-specific transaction history and archive confirmation.

---

## 7. Account Integrity & Reconciliation (Phase 3B)

- **`AccountReconciliationEngine` (`com.walletq.core.model`):** Pure Kotlin read-only auditor that compares `InitialBalance + LedgerDelta` against stored `currentBalanceMinorUnits` and detects missing/duplicate ledger entries, currency mismatches, inconsistent counts, and incomplete reversals without silently mutating data.
- **`AccountDetailsSheet` Reconciliation Card:** Displays Expected Balance, Stored Balance, Difference, Reconciliation Status (`Balanced` / `Discrepancy Found`), and discrepancy explanations, plus Credit Card Outstanding Liability clarity.

---

## 8. Budget Management Foundation (Phase 4A)

1. **Schema & Domain (`MIGRATION_4_5`, Version 5):**
   - `BudgetEntity` (`budgets`) and `BudgetCategoryAllocationEntity` (`budget_category_allocations`) with unique composite index `(budgetId, categoryId)`.
   - `BudgetCalculationEngine`: Pure Kotlin spending engine computing allocated, actual spending, remaining, percentage consumed, and over-budget amounts across exact monthly boundaries.
   - `BudgetInsightsEngine`: Pure Kotlin insights engine computing single-currency 6-month comparisons, profile-scoped category drill-down transaction lists, and deduplicated threshold alerts (`BudgetAlertConfig` persisted in DataStore `UserPreferences`).
2. **Repository & Presentation (`com.walletq.feature.budgets`):**
   - `BudgetRepository` / `BudgetRepositoryImpl`: Validates currency, positive minor-unit limits, expense-only non-duplicate active categories (preserving existing historical archived allocations on update), and strict profile authorization (`requesterProfileId == budget.profileId`).
   - `BudgetViewModel` & `BudgetsScreen` (accessible as a secondary destination from `MoreScreen` and the navigation drawer): Resolves the authoritative active profile (`activeProfileIdFlow`), scopes both `expenseCategories` and `categoriesById` to system + active-profile categories, dismisses/resets in-progress budget forms on profile switch, and pre-filters transactions by `ownerProfileId`.

---

## 9. Midnight Luxe Design System & Motion Architecture (UI/UX Phase A)

1. **Semantic Colour System (`Color.kt`, `Theme.kt`):**
   - Midnight Luxe dark palette (`#101522` background, `#171F2E` surface, `#202B3D` elevated surface, `#A8C4FF` primary, `#8FA7D8` secondary, `#62D6A5` success, `#F28E9B` error, `#F4F6FC` primary text, `#9BA8BD` secondary text) paired with a coordinated Light palette.
   - Provided via `WalletQThemeTokens.colors` (`LocalWalletQColors` `CompositionLocal`) alongside Material 3 `ColorScheme`, preserving System/Light/Dark modes and optional dynamic colour.
2. **Typography, Spacing & Shapes (`Type.kt`, `Dimensions.kt`, `Shape.kt`):**
   - Full Material 3 type scale plus `WalletQMonetaryTypography` using tabular numerals (`fontFeatureSettings = "tnum"`) without excessive bold weights.
   - 4dp base spacing grid (`Dimensions`) with standard button heights (`48.dp`), hairline card borders (`1.dp`), and restrained corner radii (`6dp`–`20dp`).
3. **Reusable Components & Navigation (`core/designsystem/component`, `WalletQBottomBar`):**
   - Centralized components: `WalletQCard`, `WalletQTopBar`, `WalletQEmptyState`, `WalletQSummaryCard`, `WalletQSectionHeader`, `WalletQPrimaryButton`, `WalletQSecondaryButton`, `WalletQIconButton`, `WalletQTextField`, `WalletQFilterChip`, `WalletQStatusBadge`, `WalletQProgressIndicator`, `WalletQLoadingState`, `WalletQLoadingPlaceholder`, `WalletQBottomSheet`, `WalletQConfirmDialog`, `WalletQAccountRowCard`, and `WalletQTransactionRow`.
   - `WalletQBottomBar` provides smooth animated selection for the 5 primary destinations while respecting `WindowInsets.navigationBars`.
4. **Motion Architecture (`WalletQMotion.kt`):**
   - Standardized fast non-bouncy specs (`150ms`–`260ms`) for screen transitions, content entrance, card press feedback, discrete value updates, and progress indicators, honoring Android `ANIMATOR_DURATION_SCALE == 0f` reduced-motion settings.

---

## 10. Navigation Architecture, Profiles & Onboarding (Phase B3)

1. **Profile Architecture & Schemas v6 → v7 (`MIGRATION_5_6`, `MIGRATION_6_7`):**
   - `ProfileType` (`PERSONAL`, `BUSINESS`, `CUSTOM`) with `customTypeLabel`, `description`, `defaultCurrencyCode`, and `updatedAtEpochMs`.
   - `DatabaseCallback.onCreate` no longer seeds a placeholder `default-personal` profile on fresh installs; existing installations with persisted profiles automatically skip onboarding.
   - `ProfileRepository` / `ProfileRepositoryImpl` manage transactional independent profile creation, switching, editing, and history-safe deletion guards.
2. **First-Launch Onboarding (`com.walletq.feature.onboarding`):**
   - 5-step offline-first flow: Welcome → Choose Profile Type → Profile Details → Optional Initial Account → Completion (`"Your WalletQ is ready."`), persisting `onboardingCompleted` in DataStore only after profile creation succeeds.
3. **Navigation & Side Drawer (`WalletQApp.kt`, `WalletQBottomBar.kt`, `WalletQDrawerContent.kt`):**
   - 4 primary bottom-navigation tabs (`Home`, `Activity`, `Accounts`, `Reports`) with the central `+` Quick Action button.
   - Fixed `Home` navigation using `popBackStack(HOME.route, inclusive = false)` to prevent duplicate `Home` back-stack entries and guarantee reliable return from all tabs and secondary routes.
   - `ModalNavigationDrawer` hosts profile switching, `Manage Profiles` (`ROUTE_PROFILES`), `Categories` (`ROUTE_CATEGORIES`), `Monthly Budgets` (`ROUTE_BUDGETS`), `Reports`, and `Settings, Privacy & About` (`ROUTE_SETTINGS`).
   - Dedicated full-screen detail routes (`ROUTE_ACCOUNT_DETAILS` -> `AccountDetailsScreen`, `ROUTE_TRANSACTION_DETAILS` -> `TransactionDetailsScreen`) preserve the caller's back stack and scroll position across `Home`, `Activity`, and `AccountDetails`.

---

## 11. Financial Reporting & Debug-Only Demo Data (Phase B5)

1. **Reporting Engine (`core/model/report/FinancialReportEngine.kt`, `ReportModels.kt`):**
   - Pure Kotlin domain engine computing currency-separated cash flow summaries, monthly income/expense/net trends, category breakdowns (preserving archived and uncategorized records), account balance distributions (preserving asset vs. credit card liability distinction), preceding-period comparisons, and `BudgetCalculationEngine` budget comparisons.
   - `ReportsFilterStateHolder` (`@Singleton`) preserves the selected reporting period and currency across screen navigation.
   - `CashFlowTrendChart` (`feature/reports/components/ReportCharts.kt`) uses a lightweight native Compose `Canvas` implementation with accessible `contentDescription` summaries and zero third-party chart dependencies.
2. **Debug-Only Demo Data Architecture (`src/main`, `src/debug`, `src/release`):**
   - `DemoDataManager` interface lives in `src/main`.
   - `src/debug`: `DebugDemoDataManager` + Hilt `DemoDataModule` + `DemoDataDeveloperSection` in Settings, generating a deterministic 6-month INR dataset inside an isolated `WalletQ Demo` profile (`walletq-demo-profile`) through `AccountRepository`, `CategoryRepository`, `TransactionRepository` (`LedgerEngine`), and `BudgetRepository`.
   - `src/release`: `NoOpDemoDataManager` + Hilt `DemoDataModule` + empty `DemoDataDeveloperSection` stub; the sample dataset and generator are excluded from release builds.
   - `ProfileCleanupDao` (`core/database/dao/ProfileCleanupDao.kt`) performs foreign-key-safe scoped deletion strictly for `walletq-demo-profile` without modifying Room schema v7 or user-created profiles.
