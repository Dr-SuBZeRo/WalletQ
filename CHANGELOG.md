# Changelog

All notable changes to **WalletQ** are documented in this file.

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
