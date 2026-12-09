# WalletQ Privacy & Data Ownership Policy

**Application:** WalletQ  
**Developer:** SuBZeRo  
**Package:** `com.walletq`  
**License:** Apache License 2.0

WalletQ is a free, open-source Android personal finance application designed around local data ownership and offline-first financial workflows.

## 1. Local-first financial data

- Accounts, transactions, ledger entries, budgets, categories, reports and profile data are stored in the app's private local database.
- Core financial workflows do not require an internet connection.
- WalletQ does not require registration, login, email address, phone number or bank-account linking.
- WalletQ does not provide mandatory cloud synchronisation or a remote financial-data service.

## 2. Network access

The Android manifest declares `android.permission.INTERNET` for the optional, user-initiated update checker.

- The update checker contacts the public GitHub Releases API only when the user taps **Check for updates**.
- WalletQ does not perform periodic background update polling.
- Financial records, balances, budgets and profile data are not sent to the update service.
- The encrypted backup and restore workflow is local and user-initiated; it does not upload backups to WalletQ servers.

## 3. No advertising or tracking SDKs

The project is designed without:
- Advertising SDKs.
- Analytics SDKs.
- Third-party tracking or attribution SDKs.
- Remote crash-reporting services.
- Telemetry services.

## 4. Data storage and profiles

- WalletQ stores application data in its private Android application storage.
- Financial profiles are independent workspaces. Profile data is not shared between profiles.
- Android application data may be removed if the user clears app storage or uninstalls the application. Users should maintain their own backups if they need to preserve data across device changes or reinstallations.

## 5. Encrypted backup and restore

WalletQ supports user-initiated complete application backup and restore.

- The user chooses the destination through Android's Storage Access Framework.
- Backup contents are protected using AES-256-GCM authenticated encryption and a password-derived key.
- The backup password is not recoverable by the developer.
- The user is responsible for keeping the password and backup file safe.
- Restore verifies and validates the backup before replacing local application data.
- A restore operation is destructive to the existing local WalletQ workspace and requires explicit user confirmation.
- WalletQ does not receive a copy of exported backup files.

Single-profile encrypted backup and import (`Create New Profile`, `Merge`, and `Replace`) is also performed locally and user-initiated; see [BACKUP_AND_RESTORE.md](BACKUP_AND_RESTORE.md) and the [roadmap](../project/ROADMAP.md).

## 6. Android permissions

The application requests only permissions required by its implemented functionality. The current internet permission supports the manually triggered GitHub release update check. Backup file access is performed through Android's document picker rather than broad shared-storage access.

## 7. Open-source implementation

WalletQ's source code is available at:

https://github.com/Dr-SuBZeRo/WalletQ

The project is licensed under Apache License 2.0. Users and reviewers can inspect the implementation and report privacy or security concerns through the repository's issue tracker.

## 8. Contact and security reports

For security-sensitive reports, follow [SECURITY.md](../../SECURITY.md). For general questions and feature requests, use the repository issue tracker.

---

**Last updated:** 2026-12-06
