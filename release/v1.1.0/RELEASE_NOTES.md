## Highlights
- **Backup & Restore Reliability (Phase 5B.6, Issues #2 & #5):** Deterministic per-import ID remapping and interactive category dependency resolution for Merge and Replace profile imports, with cross-profile ownership isolation and post-import AccountReconciliationEngine verification.
- **Safe Transaction Deletion (Issue #13):** Independent-void guards for reversal/non-posted entries, detailed permanent-deletion confirmation showing affected accounts and balance impact, and atomic permanent deletion of correction chains with ledger balance recalculation.
- **Safe Profile Deletion With Financial Records (Issue #26):** Foreign-key-safe deletion of profiles containing accounts, transactions, ledger entries, budgets, and nested categories with record-count confirmation preview and atomic active-profile fallback.
- **Full-Screen Account & Transaction Details Navigation:** Dedicated AccountDetailsScreen and TransactionDetailsScreen routes preserving caller back-stack and scroll state with single-Back pop behavior.

## Improvements
- **Category Management & Room v8–v9 (Issue #9):** sortOrder on categories and accounts (MIGRATION_7_8, MIGRATION_8_9), profile-owned editable starter categories, CategoriesScreen hierarchy/reordering/archival/guarded deletion, and 7/8 -> 9 backup starter-category materialization.
- **Keyboard & Form Accessibility (Issue #8):** Improved imePadding, window insets handling, and scrollable form layouts across bottom sheets and screens.

## Bug Fixes
- Expanded regression test coverage across SingleProfileBackupAndImportTest, ProfileRepositoryTest, and SelfImplementationRegressionTest for category mapping, ownership isolation, safe profile/transaction deletion, and account reconciliation.

## Downloads
- **WalletQ-v1.1.0-release.apk** — Official release-signed Android APK (com.walletq, ersionCode = 5, R8-minified, recommended for normal installation).
- **WalletQ-v1.1.0-debug.apk** — Debug-signed APK for testing only (com.walletq.debug, contains debug-only demo data tools).
- **SHA256SUMS.txt** — SHA-256 checksums for verifying downloaded artifacts.

## SHA-256 Checksums
```
a1cf3fdbd0453bb81f4efe4038bbc3afc11f5b39aa43733b0aa12c94c0fcbed3  WalletQ-v1.1.0-release.apk
bcbe47960785eb246c934aa8c65b55cd72b33a6966cdec01835acce2d9e025f2  WalletQ-v1.1.0-debug.apk
```
