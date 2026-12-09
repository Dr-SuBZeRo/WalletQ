> **ARCHIVED DOCUMENT:** Historical audit from 1 December 2026 (`8e5d7c4`). All identified fixes are integrated in `v1.0.0+`; durable isolation invariants are maintained in [ARCHITECTURE.md](../../architecture/ARCHITECTURE.md) and [DECISIONS.md](../../project/DECISIONS.md).

# WalletQ — Profile Isolation Audit

**Audit Date:** 2026-12-01  
**Baseline Commit:** `8e5d7c4`  
**Database Schema:** Room v7 (`MIGRATION_6_7`)  
**Product Architecture:** Independent multi-profile workspaces (`PERSONAL`, `BUSINESS`, `CUSTOM`). Shared household management and cross-profile financial sharing are outside the current product scope.

---

## Executive Summary

A full-stack audit of WalletQ's screens, ViewModels, repositories, DAOs, Room schema/migrations, profile switching, and profile deletion confirmed **zero unresolved blocking isolation defects**. Four isolation gaps were identified and **FIXED** during the audit, and additional automated tests were added to verify multi-profile workspace switching, custom category isolation, cross-profile rejection, and safe profile deletion.

| Area | Status | Notes |
|---|---|---|
| Domain Models & `LedgerEngine` | **PASS** | `Household`, `HouseholdMember`, `HouseholdRole`, `OwnershipType`, and `ProfileType.HOUSEHOLD` are completely removed. Cross-profile transactions and cross-profile transfers are rejected by `LedgerEngine.validateTransaction`. |
| Room Schema v7 & `MIGRATION_6_7` | **PASS** | `accounts`, `categories`, `transactions`, and `budgets` carry strict `profileId` foreign keys (`ON DELETE CASCADE` / `RESTRICT`). `MIGRATION_6_7` preserves all user records and drops `households` / `household_members` safely under `PRAGMA foreign_keys = ON`. |
| `TransactionViewModel` Active Profile & Category Scoping | **FIXED** | `TransactionViewModel` previously read only `profileDao.getDefaultProfileFlow()` without observing `PreferencesRepository.userPreferencesFlow`, and exposed all custom categories without filtering by `profileId`. Now injects `PreferencesRepository`, resolves the active profile identically to `ProfileRepositoryImpl`, and filters `categories` to `isSystemCategory || profileId == activeProfileId`. |
| Stale `activeProfileId` Fallback Across All Feature ViewModels | **FIXED** | `HomeViewModel`, `AccountViewModel`, `TransactionViewModel`, `BudgetViewModel`, and `ReportsViewModel` previously used `prefs.activeProfileId ?: defaultProfile?.id` without verifying that `prefs.activeProfileId` still exists in `profiles`. All five ViewModels now resolve `profiles.find { it.id == prefs.activeProfileId } ?: profiles.find { it.isDefault } ?: profiles.firstOrNull()`. |
| `ReportsViewModel` Custom Category Scoping | **FIXED** | `ReportsViewModel` now filters `categories` to `isSystemCategory || profileId == activeProfileId` before passing them to `ReportsUiState` and `FinancialReportEngine`. |
| `ProfileRepositoryImpl.deleteProfile` Guard & Active Fallback | **FIXED** | `deleteProfile` previously checked `accountDao.getAccountsByProfileFlow(profileId)` (`isArchived = 0` only), which missed archived accounts, and did not switch `activeProfileId`/`isDefault` when deleting an empty active profile. Now checks `accountDao.observeAllAccountsFlow()` (active + archived) and `transactionDao.observeByProfile()`, and automatically switches `activeProfileId` and `isDefault` to a remaining profile when an empty active profile is deleted. |
| Repository Authorization (`Account`, `Transaction`, `Budget`, `Category`) | **PASS** | `AccountRepositoryImpl` enforces `profileDao.getById(account.profileId)` and per-profile name uniqueness. `TransactionRepositoryImpl` enforces `ownerProfileId == sourceAccount.profileId`, same-profile transfers, and category ownership (`isSystemCategory || category.profileId == sourceAccount.profileId`). `BudgetRepositoryImpl` enforces `requesterProfileId == budget.profileId` on read, create, update, archive, and unarchive. |
| Navigation & UI Screens (`Home`, `Activity`, `Accounts`, `Budgets`, `Reports`, `Profiles`, `Drawer`) | **PASS** | Every screen renders only the active profile's scoped state. No household selectors, ownership filters, or cross-profile aggregations remain. |
| Cross-Profile Filter/Selection Persistence on Switch | **WARNING** | UI filter selections (`TransactionFilterState.selectedAccountId`, `ReportsFilterStateHolder.selectedCurrencyCode`) persist in ViewModel/singleton state across profile switches. Selected accounts/transactions from a prior profile do not leak data (queries return empty for unowned IDs), though clearing or resetting account/category filter chips on profile switch is a low-priority UX polish item. |

---

## Detailed Audit Findings

### 1. Screens & Presentation Layer
- **`HomeScreen` / `HomeViewModel` (PASS / FIXED):** Scopes accounts (`it.profileId == activeProfileId`), transactions (`it.ownerProfileId == activeProfileId`), and budgets (`budgetRepository.observeAccessibleBudgets(profileId)`). Fixed stale `activeProfileId` fallback.
- **`ActivityScreen` / `TransactionViewModel` (FIXED):** Previously missed `PreferencesRepository` and exposed other profiles' custom categories in `ActivityUiState.categories`. Fixed to observe `userPreferencesFlow` + `getAllProfilesFlow()` and filter categories by `isSystemCategory || profileId == activeProfileId`.
- **`AccountsScreen` / `AccountViewModel` (PASS / FIXED):** Scopes accounts (`it.profileId == profileId`) and transactions (`it.ownerProfileId == profileId`), creates new accounts strictly under `activeProfileId`, and displays only active + archived accounts for the active profile. Fixed stale `activeProfileId` fallback.
- **`BudgetsScreen` / `BudgetViewModel` (PASS / FIXED):** Uses `budgetRepository.observeAccessibleBudgets(profileId)` and filters expense categories by `it.profileId == null || it.profileId == activeProfileId`. Fixed stale `activeProfileId` fallback.
- **`ReportsScreen` / `ReportsViewModel` (PASS / FIXED):** Scopes accounts, transactions, budgets, and categories strictly to `activeProfileId`. Fixed stale `activeProfileId` fallback and added custom category scoping.
- **`ProfilesScreen` / `ProfilesViewModel` / `OnboardingScreen` (PASS):** Supports only `PERSONAL`, `BUSINESS`, and `CUSTOM` profile types. `ModalNavigationDrawer` switches profiles via `ProfileRepository.switchActiveProfile`.

### 2. Repositories, DAOs & Database Constraints
- **`AccountDao` & `AccountRepositoryImpl` (PASS):** `findByNameInProfile(profileId, name)` scopes duplicate-name checks per profile so two profiles can independently have `"Cash Wallet"` or `"Main Bank"`.
- **`TransactionDao` & `TransactionRepositoryImpl` (PASS):** `LedgerEngine.validateTransaction` rejects mismatched `ownerProfileId` and cross-profile transfers (`sourceAccount.profileId != destinationAccount.profileId`). `validateCategoryForTransaction` rejects custom categories belonging to another profile.
- **`BudgetDao` & `BudgetRepositoryImpl` (PASS):** `BudgetEntity.profileId` is non-null with `ForeignKey.CASCADE` to `profiles(id)` and `index_budgets_profileId`. All repository reads/mutations verify `requesterProfileId == budget.profileId`.
- **`ProfileRepositoryImpl` (FIXED):** `deleteProfile` now checks both active and archived accounts (`observeAllAccountsFlow`) plus transactions (`observeByProfile`) before allowing deletion, refuses deleting the last remaining profile, and promotes a remaining profile to active/default if the deleted profile was active.
- **`WalletQDatabase` v7 (`MIGRATION_6_7`) (PASS):** Preserves all existing financial data non-destructively and drops `household_members` and `households`.

### 3. Automated Profile Isolation Test Coverage
- `LedgerEngineTest`: `profileValidation_rejectsMismatchedOwnerProfile`, `profileValidation_transferRejectsCrossProfileTransfer`.
- `AccountRepositoryTest`: `createAccount_independentProfiles_allowsSameNameAcrossDifferentProfiles`, `createAccount_duplicateNameInSameScope_isRejected`.
- `TransactionRepositoryTest`: `mismatchedProfile_onAccount_isRejected`, `crossProfileTransfer_isRejected`, `recordTransaction_categoryTypeAndOwnershipMismatch_isRejected`.
- `BudgetRepositoryTest`: `profileAuthorization_preventsCrossProfileAccessAndFiltersObservation`.
- `ProfileRepositoryTest`: `deleteProfile_refusesWhenProfileOwnsFinancialRecords` (including archived accounts), `deleteProfile_switchesActiveProfileWhenDeletingActiveEmptyProfile`.
- `HomeViewModelTest`, `AccountViewModelTest`, `TransactionViewModelTest`: `profileSwitching_isolatesTransactionsAccountsAndCustomCategories`, `groupingAndProfileIsolation_excludesOtherProfiles`.
- `MigrationTest`: `migration_6_to_7_removesHouseholdTablesAndPreservesIndependentProfileData`.
