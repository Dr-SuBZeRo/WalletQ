# Testing Strategy & Verification

**Purpose:** Document WalletQ's automated test suites, static checks, and manual physical-device verification procedures.  
**Scope:** Unit tests, Room migration verification, Android instrumentation compilation, lint checks, and release APK testing.

---

## 1. Automated Test Coverage

| Area | Key Test Suites |
|---|---|
| **Financial Ledger & Math** | `LedgerEngineTest`, `MoneyTest`, `AccountReconciliationEngineTest` |
| **Profile Isolation & Repositories** | `ProfileRepositoryTest`, `AccountRepositoryTest`, `TransactionRepositoryTest`, `BudgetRepositoryTest` |
| **Budgets & Insights** | `BudgetCalculationEngineTest`, `BudgetProfileIsolationTest`, `BudgetInsightsTest` |
| **Exchange Rates & Reports** | `ExchangeRateRepositoryTest`, `ExchangeRatesViewModelTest`, `FinancialReportConversionTest` |
| **Encrypted Backup & Restore** | `BackupCryptoAndContainerTest`, `CompleteBackupRestoreTest`, `SingleProfileBackupAndImportTest`, `UnifiedBackupFlowTest` |
| **Database Migrations** | `MigrationTest` (`MIGRATION_1_2` through `MIGRATION_6_7` under `PRAGMA foreign_keys = ON`) |

---

## 2. Sequential Verification Suite

Run verification commands sequentially (never concurrently on low-memory hosts):

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon --max-workers=1
.\gradlew.bat testReleaseUnitTest --no-daemon --max-workers=1
.\gradlew.bat compileDebugAndroidTestKotlin --no-daemon --max-workers=1
.\gradlew.bat assembleDebug --no-daemon --max-workers=1
.\gradlew.bat assembleRelease --no-daemon --max-workers=1
.\gradlew.bat bundleRelease --no-daemon --max-workers=1
.\gradlew.bat lintDebug --no-daemon --max-workers=1
```

---

## 3. Physical-Device Verification Checklist (Release APK)

Before any public release, install the R8-optimized `app-release.apk` on a physical Android device and verify:
1. Cold launch, splash screen, onboarding, and navigation across Home, Activity, Budgets, Reports, and More.
2. Profile creation, switching, and strict data isolation (`Personal`, `Business`, `Custom`).
3. Account creation, editing, archiving, and balance reconciliation.
4. Income, Expense, Same-Currency Transfer, Cross-Currency Transfer, and Reversal flows.
5. Manual exchange-rate CRUD and consolidated multi-currency reporting.
6. Monthly budgets, category drill-down, and threshold alerts.
7. Encrypted Complete Application Backup export and recoverable restore (including wrong-password error handling).
8. Single-Profile Backup export and `Create New Profile`, `Merge`, and `Replace` imports.
9. Manual GitHub update check in Settings & About.

---

## Related Documentation
- [DEVELOPMENT_SETUP.md](DEVELOPMENT_SETUP.md)
- [RELEASE_PROCESS.md](../release/RELEASE_PROCESS.md)
- [FINANCIAL_RULES.md](../finance/FINANCIAL_RULES.md)
