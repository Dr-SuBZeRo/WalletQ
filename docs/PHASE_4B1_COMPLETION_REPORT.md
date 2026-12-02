# WalletQ — Phase 4B.1 Completion Report: Budget Correctness & Scope Hardening

**Date:** 2026-12-02  
**Branch:** `main`  
**Baseline Release:** `v1.0.1` (`106905966cd8006d35b4c934f325d06da7b26c12`)  
**Room Schema:** Version 7 (`MIGRATION_6_7`, unchanged)

---

## 1. Baseline & Roadmap Alignment

Compared against the 29 November 2026 audit (`docs/checkpoint1.md`):
- **Schema & Household Removal:** Room schema progressed from v6 to v7 (`MIGRATION_6_7`), removing `households` and `household_members` and establishing strictly independent profiles (`PERSONAL`, `BUSINESS`, `CUSTOM`).
- **Prior Isolation Audit (`docs/PROFILE_ISOLATION_AUDIT.md`):** Already fixed `BudgetViewModel` stale `activeProfileId` fallback and `expenseCategories` filtering (`it.profileId == null || it.profileId == activeProfileId`).
- **v1.0.1 Release:** Added adaptive launcher icons, `Theme.WalletQ.Splash`, onboarding icon branding, single-surface account cards, Settings reorganization, and manual GitHub Release update checking.

---

## 2. Issues Discovered & Hardened in Phase 4B.1

| Area | Finding | Resolution |
|---|---|---|
| `BudgetViewModel.uiState.categoriesById` | Built from all profiles' categories (`data.categories.associateBy { it.id }`), leaking other profiles' custom category metadata into UI state maps. | Scoped `scopedCategories` to `it.isSystemCategory || it.profileId == data.activeProfileId` and built both `expenseCategories` and `categoriesById` from `scopedCategories`. |
| Profile switch during open form sheet | Switching profiles while `AddEditBudgetSheet` was open left the previous profile's draft (`editingBudgetId` / `categoryAllocations`) open. | Observed `activeProfileIdFlow.drop(1)` in `BudgetViewModel.init` to dismiss `_isFormSheetOpen` and reset `_formState`. |
| `activeProfileId` on mutations | `submitBudgetForm`, `archiveBudget`, and `unarchiveBudget` read `uiState.value.activeProfileId` instead of awaiting the authoritative `activeProfileIdFlow`. | Resolved `activeProfileIdFlow.first()` inside `viewModelScope.launch` for all budget mutations. |
| Cross-profile ViewModel guards | `openEditBudgetSheet` and `addCategoryAllocation` did not explicitly reject foreign-profile budgets or unavailable/foreign categories at the ViewModel boundary. | Added `budget.profileId != uiState.value.activeProfileId` guard in `openEditBudgetSheet` and `uiState.value.expenseCategories` membership check in `addCategoryAllocation`. |
| Deleted/archived category UX & validation | `AddEditBudgetSheet` and `BudgetsScreen` fell back to raw UUID strings (`draft.categoryId` / `catSum.categoryId`) for missing categories; `BudgetRepositoryImpl` allowed adding newly archived categories. | Added `"Unavailable category"` / `"${category.name} (Archived)"` UI fallbacks, and updated `BudgetRepositoryImpl.validateAndNormalizeBudget` to reject newly added archived categories while preserving existing historical archived allocations on update. |
| Transaction pre-filtering | `BudgetViewModel` passed unfiltered `data.transactions` to `BudgetCalculationEngine`. | Pre-filtered `data.transactions` by `tx.ownerProfileId == data.activeProfileId` as defense-in-depth alongside `BudgetCalculationEngine.isEligibleExpense`. |

---

## 3. Automated Test Coverage

Added `app/src/test/java/com/walletq/feature/budgets/BudgetProfileIsolationTest.kt` covering three independent profiles (**Alex Personal**, **Sarah Personal**, **SS Medical**):
- `categoryPickerAndMap_strictlyIsolateThreeProfiles`
- `staleActiveProfileId_recoversSafelyToDefaultProfile`
- `profileSwitching_dismissesOpenBudgetFormAndRejectsCrossProfileOperations`
- `budgetCalculations_excludeIncomeTransfersReversalsAndOtherProfiles`
- `historicalBudgetWithArchivedCategory_preservesUpdateWhileBlockingNewArchivedAllocation`

---

## 4. Sequential Verification Results

- `.\gradlew.bat testDebugUnitTest --no-daemon` — **PASSED** (146 tests, 0 failures)
- `.\gradlew.bat testReleaseUnitTest --no-daemon` — **PASSED**
- `.\gradlew.bat assembleDebug --no-daemon` — **PASSED**
- `.\gradlew.bat lintDebug --no-daemon` — **PASSED**
- `.\gradlew.bat compileDebugAndroidTestKotlin --no-daemon` — **PASSED**

---

## 5. Remaining Phase 4B Work

1. **Phase 4B.2 — Interactive Budget Dashboard Polish:** Multi-month budget comparison, category drill-down, and budget alert/threshold indicators.
2. **Offline / Manual Exchange-Rate Management UI:** User-managed FX rate entry and editing backed by `ExchangeRateDao`.
