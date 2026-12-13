# Encrypted Backup & Restore Specification

**Purpose:** Define WalletQ's offline encrypted backup format, WAL-safe snapshot capture, bounded-memory decryption, recoverable full-application restore, and single-profile conflict resolution (`Merge`, `Override`, `Rename`).  
**Scope:** `com.walletq.core.backup` (`BackupCryptoEngine`, `WqPkgContainer`, `BackupRestoreCoordinator`, `CompleteBackupExporter`, `CompleteBackupRestorer`, `SqliteBackupValidator`, `RestoreJournal`, `RestoreRecoveryCoordinator`, `SingleProfileExporter`, `SingleProfileImporter`, `ProfileImportPlanner`) and `WalletQApplication`.

---

## 1. Backup & Restore Modes

WalletQ strictly separates **Complete Application Backup & Restore** from **Single-Profile Backup & Import**.

| Dimension | Complete Application Backup & Restore | Single-Profile Backup & Import |
|---|---|---|
| **Purpose** | Full device migration or disaster recovery of the entire local WalletQ vault. | Portable export/import of one independent profile (`PERSONAL`, `BUSINESS`, `CUSTOM`). |
| **Backup Mode** | `backupMode = 1` (`WQPKG\x01` binary container) | `backupMode = 2` (`profile_backup_v1.json` UTF-8 JSON) |
| **Scope** | All 15 Room tables (`walletq_v11.db`; legacy `v7`–`v10` accepted) + portable DataStore `UserPreferences` (`preferences_v1.json`). | One `ProfileEntity` + owned accounts (with `sortOrder`), categories (with `sortOrder`), transactions, ledger entries, budgets, allocations, custom `transaction_tags` (`archivedAtEpochMs` preserved), `transaction_tag_cross_refs`, `planned_payments`, `planned_payment_occurrences`, `savings_goals`, `savings_goal_entries`, plus referenced currency codes & exchange rates. Older `v7`–`v10` JSON backups remain importable with empty collections for newer features. |
| **Restore Mechanism** | Multi-step physical `walletq.db` replacement + DataStore update via `RestoreJournal` and controlled process restart. | Atomic `RoomTransactionRunner` import with `Rename` (Create New), `Merge`, or `Override` (Replace) strategy. |

---

## 2. WAL-Safe Database Snapshot Creation

`WalletQDatabase` uses Room v7 with SQLite WAL mode (`walletq.db`, `walletq.db-wal`, `walletq.db-shm`). Copying `walletq.db` alone while Room is open is forbidden. All temporary snapshots are staged in `context.noBackupFilesDir/backup_staging/`.

### Coordinated Lock (`BackupRestoreCoordinator`)
All 6 production repositories, `RoomTransactionRunner`, `CategoryRepositoryImpl`, `PreferencesRepositoryImpl`, and `DebugDemoDataManager` participate in `BackupRestoreLock`:
1. Acquire `BackupRestoreLock` and pause concurrent DB/DataStore writes, awaiting in-flight operations.
2. Read the consistent `UserPreferences` snapshot (`preferences_v1.json`).
3. **API 26–29 (`PRAGMA wal_checkpoint(TRUNCATE)` + Controlled Restart):** Execute `PRAGMA wal_checkpoint(TRUNCATE)` (`busy == 0`), close `WalletQDatabase`, copy & `fsync` `walletq.db` to staging, verify with `SQLiteDatabase.openDatabase(..., OPEN_READONLY)` (`integrity_check == "ok"`, `user_version == 7`, empty `foreign_key_check`), encrypt to SAF destination, persist `pending_backup_restart.marker`, and execute a controlled restart so Hilt reinitializes a fresh `WalletQDatabase` instance.
4. **API 30+ (`VACUUM INTO`):** Escape staging path single quotes, execute `VACUUM INTO '$escapedPath'` outside any active transaction, verify the staged copy (`integrity_check`, `user_version == 7`, `foreign_key_check`), then release the lock.

---

## 3. Cryptography & File Format (`.wqbak`)

All cryptography uses standard Android JCA (`javax.crypto`, `java.security`) with zero third-party crypto dependencies.

| Parameter | Specification |
|---|---|
| **Cipher** | `AES/GCM/NoPadding` (256-bit key, 128-bit GCM auth tag) |
| **IV / Nonce** | 12 bytes (96 bits) via `SecureRandom` per backup |
| **KDF** | `PBKDF2WithHmacSHA256` (16-byte random salt; default `210,000` iterations; accepted `100,000..1,000,000`) |
| **Passphrase** | User-supplied, non-blank, `>= 8` characters (`CharArray` zeroed after derivation; never stored) |
| **Size Limits** | Max plaintext `128 MiB` (`134,217,728` B); max file size `128 MiB + 52 + 16` B |

### 52-Byte Authenticated Header (AAD)
Passed in full to `cipher.updateAAD(headerBytes)` and validated **before** KDF execution:
- `0..7` (8 B): Magic `"WALLETQ\x01"` (`0x57 41 4C 4C 45 54 51 01`)
- `8..9` (2 B): `formatVersion` (`uint16 = 1`)
- `10` (1 B): `backupMode` (`1 = COMPLETE_APP`, `2 = SINGLE_PROFILE`)
- `11` (1 B): `schemaVersion` (`uint8`; currently `9`, supported `7..9`)
- `12..15` (4 B): `iterations` (`uint32` big-endian)
- `16..31` (16 B): PBKDF2 salt
- `32..43` (12 B): AES-GCM IV
- `44..51` (8 B): `plaintextSizeBytes` (`uint64` big-endian)

### Bounded-Memory Decryption
`CipherInputStream` is **not** used. `BackupCryptoEngine` streams `64 KiB` chunks into `cipher.update(...)` writing provisional plaintext to `noBackupFilesDir/restore_staging/<uuid>.tmp`, and treats `cipher.doFinal()` as the mandatory authentication gate. No SQLite open or JSON parsing occurs before `cipher.doFinal()` succeeds. Authentication failures (`AEADBadTagException` or provider-wrapped `GeneralSecurityException`) map to `BackupAuthenticationException` with a friendly message and immediate staging cleanup.

### Inner Payload Framing
- **Complete App (`backupMode = 1`, `WQPKG\x01`):** 12-byte big-endian header (`WQPKG\x01`, `containerVersion = 1`, `entryCount = 2`, `compression = 0`, `reserved = 0`), followed by `walletq_v9.db` (legacy `walletq_v8.db` / `walletq_v7.db` accepted on import; `<= 127 MiB`) and `preferences_v1.json` (`<= 1 MiB`), rejecting duplicate, unknown, out-of-order, truncated, or trailing bytes.
- **Single Profile (`backupMode = 2`, `profile_backup_v1.json`):** UTF-8 JSON with `formatVersion = 1`, `schemaVersion = 7`, `exportedAtEpochMs`, `profile`, `currencies`, `exchangeRates`, `categories`, `accounts`, `transactions`, `ledgerEntries`, `budgets`, `budgetCategoryAllocations`.

---

## 4. Recoverable Full-Application Restore (`RestoreJournal`)

Complete restore uses a durable journal (`restore_staging/restore_journal.json`, fsynced per transition) coordinated with `WalletQApplication.onCreate()` **before `super.onCreate()`** (before Hilt initializes `WalletQDatabase` or `DataStore`):

1. `PREPARED` -> Candidate DB passes `integrity_check == "ok"`, `user_version == 7`, empty `foreign_key_check`, and `profiles >= 1`; preferences validated.
2. `OLD_STATE_PRESERVED` -> Lock acquired, writes paused, Room closed, `walletq.db` and `walletq_preferences.preferences_pb` backed up to `.bak` and fsynced, `-wal`/`-shm` removed.
3. `DATABASE_INSTALLED` -> Candidate DB copied and fsynced to live `walletq.db`.
4. `PREFERENCES_INSTALLED` -> Portable preferences (`defaultCurrencyCode`, validated `activeProfileId`, `budgetAlertConfig`, `onboardingCompleted = true`) applied via `PreferencesRepository`.
5. `NEW_STATE_VERIFIED` -> Both installed `walletq.db` and new DataStore preferences verified; journal fsynced, then controlled process restart initiated.
6. `COMMITTED` -> On startup, `RestoreRecoveryCoordinator.recoverIfNeeded(this)` revalidates both DB and preferences before Hilt init, transitions to `COMMITTED`, and cleans up `.bak` and staging files.

If interrupted at `OLD_STATE_PRESERVED`, `DATABASE_INSTALLED`, or `PREFERENCES_INSTALLED` (or if `NEW_STATE_VERIFIED` revalidation fails), startup unconditionally rolls back **both** `walletq.db` and `walletq_preferences.preferences_pb` from `.bak`. If rollback fails, `.bak` files are preserved under `ROLLBACK_FAILED`.

---

## 5. Single-Profile Import (`Merge`, `Override`, `Rename`)

1. **Create New Profile (`Rename`):** Generates fresh UUIDs for the new `ProfileEntity` (`isDefault = false`, user-chosen non-blank name) and all owned accounts, custom categories, transactions, ledger entries, budgets, and allocations, remapping every foreign key and nullable link (`parentCategoryId`, `originalTransactionId`, `reversalTransactionId`) while preserving system category IDs.
2. **Merge & Replace (`Override`) — `ProfileImportPlanner` (Phase 5B.6):**
   - **Authoritative Target Identity:** The selected target profile is authoritative; a source profile ID already owned by another local profile does not block import. `Merge` retains target metadata; `Override` adopts source metadata while preserving target `id` and `isDefault`.
   - **Deterministic ID Remapping:** Builds per-import UUID mapping tables for custom categories, accounts, transactions, ledger entries, budgets, and budget allocations. Colliding IDs owned by unrelated local profiles are remapped to fresh UUIDs so unrelated profiles are never modified or deleted.
   - **Category Resolution:** Matches target/system categories by ID or name + `transactionType` + parent hierarchy, rejects incompatible `transactionType` mappings (e.g., `EXPENSE` vs `INCOME`), materializes legacy `v7`/`v8` system starter categories as editable profile-owned categories in `v9`, and propagates remapped IDs to `parentCategoryId`, `transaction.categoryId`, and `budgetAllocation.categoryId`.
   - **Idempotency & Integrity:** Identical records are skipped on `Merge` (using full persisted-field equality rules excluding derived `currentBalanceMinorUnits`). All mutations execute inside `RoomTransactionRunner`, recompute derived account balances from opening balances + ledger entries, and verify `AccountReconciliationEngine`.

---

## Related Documentation
- [PRIVACY.md](PRIVACY.md)
- [DATABASE_SCHEMA.md](../architecture/DATABASE_SCHEMA.md)
- [FINANCIAL_RULES.md](../finance/FINANCIAL_RULES.md)
