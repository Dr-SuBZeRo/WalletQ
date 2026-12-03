# WalletQ — Phase 5A: Encrypted Local Backup, Restore & Import Conflict Resolution Architecture

**Status:** Final Architecture Specification (No application code, Room entities, DAOs, migrations, schema, dependencies, permissions, Gradle files, or signing files modified in Phase 5A)  
**Target Implementation Phase:** Phase 5B  
**Inspected Codebase Baseline:** WalletQ `v1.0.2` (Room Schema v7, `MIGRATION_6_7`, `minSdk = 26`, `targetSdk = 36`)  
**Product Scope:** Independent multi-profile workspaces (`PERSONAL`, `BUSINESS`, `CUSTOM`). Shared household management and cross-profile financial sharing are outside scope.

---

## 1. Backup & Restore Modes

WalletQ strictly separates **Complete Application Backup & Restore** from **Profile Backup & Import**.

| Dimension | Complete Application Backup & Restore | Profile Backup & Import |
|---|---|---|
| **Purpose** | Full device migration or disaster recovery of the entire local WalletQ vault. | Portable export/import of one independent financial profile (`PERSONAL`, `BUSINESS`, `CUSTOM`). |
| **Scope** | All 9 Room tables (`walletq.db`) + portable DataStore `UserPreferences`. | One `ProfileEntity` + its owned `AccountEntity`, custom `CategoryEntity`, `TransactionEntity`, `LedgerEntryEntity`, `BudgetEntity`, `BudgetCategoryAllocationEntity` rows, plus referenced `CurrencyEntity` codes and relevant `ExchangeRateEntity` rows. |
| **Global Data** | Includes all `profiles`, `currencies`, `exchange_rates`, and system `categories`. | Preserves target device's existing profiles, `currencies`, and system `categories`; merges missing `exchange_rates` non-destructively. |
| **Restore Mechanism** | **Recoverable multi-step physical database replacement + DataStore update** via a durable restore journal and controlled process restart (Sections 5 & 8). **Never** an ordinary Room transaction. | **Transactional domain import** (`RoomTransactionRunner`) with explicit user-selected conflict resolution: `Merge`, `Override`, or `Rename` (Section 6). |

### 1.1. Complete Application Backup Coverage
1. **All 9 Room Entities (`WalletQDatabase` v7):** `profiles`, `currencies`, `exchange_rates`, `categories` (system + custom), `accounts`, `transactions`, `ledger_entries`, `budgets`, `budget_category_allocations`.
2. **DataStore Preferences (`UserPreferences` in `walletq_preferences`):**
   - **Financial & Workspace Preferences:** `defaultCurrencyCode`, `activeProfileId` (validated against restored `profiles`, falling back to `isDefault = true` or first restored profile), and `budgetAlertConfig` (`infoThresholdPercent`, `warningThresholdPercent`, `highWarningThresholdPercent`, `exhaustedThresholdPercent`).
   - **Device-Specific UI Preferences:** `themeMode`, `dynamicColor`, and `onboardingCompleted`. On complete restore, `onboardingCompleted` is set to `true` when `profiles` is non-empty; `themeMode` and `dynamicColor` handling is tracked in Section 9 (Unresolved Decisions).

---

## 2. WAL-Safe Database Snapshot Creation (Complete Backup Export)

### 2.1. Inspected Room, Hilt & Write-Path Audit
- `DatabaseModule.provideWalletQDatabase` provides `@Singleton WalletQDatabase` with default `JournalMode.AUTOMATIC` (WAL enabled on `minSdk = 26`, maintaining `walletq.db`, `walletq.db-wal`, `walletq.db-shm`). All 9 `@Provides` DAO methods extract concrete DAO instances from that single `WalletQDatabase` instance and inject them into `@Singleton` repositories and ViewModels; therefore, closing `WalletQDatabase` cannot be undone in-place without leaving existing `@Singleton` DAO/repository references pointing to a closed database.
- **Complete Database Write-Path Inventory (Verified Across `app/src`):**
  1. **Background Workers / Services / Receivers:** None (`WorkManager`, `CoroutineWorker`, `Service`, and `BroadcastReceiver` are absent from `app/src`).
  2. **ViewModels:** `AccountViewModel`, `TransactionViewModel`, `BudgetViewModel`, `HomeViewModel`, and `ReportsViewModel` inject DAOs (`ProfileDao`, `AccountDao`, `ExchangeRateDao`) strictly for read-only Flow/query observation; zero ViewModels perform direct DAO writes.
  3. **Production Repositories (All 6):** `AccountRepositoryImpl`, `TransactionRepositoryImpl`, `CategoryRepositoryImpl`, `BudgetRepositoryImpl`, `ProfileRepositoryImpl` (including `ProfileCleanupDao`), and `ExchangeRateRepositoryImpl`. Most mutations run through `RoomTransactionRunner`; `CategoryRepositoryImpl` writes directly to `CategoryDao`.
  4. **Room Callback:** `DatabaseCallback.onCreate` seeds `currencies` and system `categories` on initial database creation only.
  5. **Debug-Only Demo Writer (`src/debug`):** `DebugDemoDataManager` (`ProfileDao`, `ProfileCleanupDao`, and repositories).
- **Write Coordination:** Every repository write path, `RoomTransactionRunner`, `CategoryRepositoryImpl`, `PreferencesRepositoryImpl`, and `DebugDemoDataManager` participates in `BackupRestoreCoordinator` (`BackupRestoreLock` + write gate). In-flight Room transactions and `dataStore.edit` calls complete before snapshot creation, and new writes suspend/reject while `BackupRestoreLock` is held or while `database` is closed.
- Copying `walletq.db` alone while Room is open is **strictly forbidden**. All temporary snapshots are staged strictly in `context.noBackupFilesDir/backup_staging/`.

### 2.2. Coordinated Room + DataStore Consistency
All preference mutations in WalletQ (`MainViewModel`, `ProfileRepositoryImpl`, `BudgetViewModel`, `OnboardingViewModel`) go exclusively through `PreferencesRepository` (`PreferencesRepositoryImpl`). To ensure the Complete Application Backup represents **one consistent application state**, both Room and DataStore participate in `BackupRestoreLock`:
1. Acquire `BackupRestoreLock`.
2. Pause all database writes (awaiting in-flight Room transactions/DAO writes) and `PreferencesRepositoryImpl` mutations (awaiting in-flight `dataStore.edit { ... }` calls).
3. Read the `UserPreferences` snapshot via `preferencesRepository.userPreferencesFlow.first()` (exported into `preferences_v1.json`) while both Room and DataStore are quiesced.
4. Capture and verify the consistent SQLite snapshot (Section 2.3 or 2.4).
5. Release the write pause and `BackupRestoreLock` (or execute the API 26–29 controlled restart in Section 2.3).

### 2.3. Definitive API 26–29 Snapshot Sequence (`minSdk = 26`..`29`)
`VACUUM INTO` requires SQLite 3.27.0 (Android 11 / API 30) and is unavailable on API 26–29. Because Hilt injects concrete DAOs from `@Singleton WalletQDatabase` into `@Singleton` repositories, API 26–29 uses a **controlled application restart** after snapshot export:
1. Acquire `BackupRestoreLock`.
2. Pause all database and `PreferencesRepositoryImpl` writes, awaiting in-flight operations; read `UserPreferences`.
3. Set `isDatabaseClosed = true` on `BackupRestoreCoordinator` so no repository/DAO can initiate or reopen database work.
4. Execute `PRAGMA wal_checkpoint(TRUNCATE)` on the open `SupportSQLiteDatabase` and inspect `(busy, log, checkpointed)`. Require `busy == 0` and `log == checkpointed`; if `busy != 0`, abort cleanly, clear gate, and release `BackupRestoreLock`.
5. Close Room (`database.close()`).
6. Copy `walletq.db` to `backup_staging/snapshot.db`, `fsync` (`FileChannel.force(true)`), and verify via raw `SQLiteDatabase.openDatabase(..., OPEN_READONLY)` (`PRAGMA integrity_check == "ok"`, `PRAGMA user_version == 7`, `PRAGMA foreign_key_check` empty). Close staged DB.
7. Encrypt `snapshot.db` + `preferences_v1.json` into the SAF destination `OutputStream`, and delete `snapshot.db` in `finally`.
8. Persist durable `backup_staging/pending_backup_restart.marker`, release `BackupRestoreLock`, and initiate a **controlled application restart** (`Intent.makeRestartActivityTask` + process exit). On startup (`WalletQApplication.onCreate()` before `super.onCreate()`), clear `pending_backup_restart.marker` and allow Hilt to initialize a fresh `WalletQDatabase` instance cleanly.
- **Failure Handling After `database.close()`:** Delete partial `backup_staging/snapshot.db`, persist `pending_backup_restart.marker` (failure state), and require a controlled restart rather than ever allowing repositories to use closed DAO references.

### 2.4. API 30+ Snapshot Sequence (`VACUUM INTO`)
1. Acquire `BackupRestoreLock`, pause concurrent writes and `PreferencesRepositoryImpl` updates (awaiting in-flight writes), and read `UserPreferences`.
2. Ensure `VACUUM INTO` is **never** executed inside an active SQLite transaction.
3. Escape single quotes in the app-private staging path (`val escapedPath = stagingPath.replace("'", "''")`) and execute `VACUUM INTO '$escapedPath'` on `SupportSQLiteDatabase`.
4. Verify `backup_staging/snapshot.db` via raw `SQLiteDatabase.openDatabase(..., OPEN_READONLY)`: `PRAGMA integrity_check` == `"ok"`, `PRAGMA user_version` == `7`, and `PRAGMA foreign_key_check` is empty. Close staged DB, then release write pause and `BackupRestoreLock`.

---

## 3. Cryptographic Specification & Bounded-Memory Decryption

All cryptography uses standard Android JCA (`javax.crypto`, `java.security`) with zero third-party crypto dependencies.

### 3.1. Cryptographic Parameters

| Parameter | Specification |
|---|---|
| **Cipher** | `AES/GCM/NoPadding` (256-bit key) |
| **IV / Nonce** | 12 bytes (96 bits) via `SecureRandom` per backup |
| **GCM Auth Tag** | 128 bits (`GCMParameterSpec(128, iv)`) |
| **KDF** | `PBKDF2WithHmacSHA256` |
| **Salt** | 16 bytes (128 bits) via `SecureRandom` per backup |
| **Default KDF Iterations** | `210,000` |
| **Accepted KDF Iteration Bounds** | `100,000 .. 1,000,000` (headers outside this range are rejected **before** KDF execution) |
| **Passphrase** | User-supplied, non-blank, `>= 8` characters; `CharArray` zeroed after derivation |
| **Max Plaintext Size** | `128 MiB` (`134,217,728` bytes) |
| **Max Ciphertext / File Size** | `128 MiB + 52 + 16` bytes (`134,217,796` bytes) |

### 3.2. Outer Encrypted Binary Format & Authenticated Header (AAD)

```
Offset  Size (bytes)  Field
------  ------------  -----
0       8             Magic bytes: "WALLETQ\x01" (0x57 0x41 0x4C 0x4C 0x45 0x54 0x51 0x01)
8       2             Format version (uint16 big-endian; currently 1)
10      1             Backup mode (1 = COMPLETE_APP, 2 = SINGLE_PROFILE)
11      1             Room schema version (uint8; currently 7)
12      4             PBKDF2 iteration count (uint32 big-endian)
16      16            PBKDF2 salt (128-bit random)
32      12            AES-GCM IV (96-bit random)
44      8             Plaintext payload size in bytes (uint64 big-endian, 1..MAX_PLAINTEXT_SIZE)
52      N + 16        AES-256-GCM ciphertext + 16-byte GCM authentication tag
```

- **AAD:** The entire 52-byte header (`0..51`, starting with the 8-byte `"WALLETQ\x01"` magic) is passed to `cipher.updateAAD(headerBytes)` for both encryption and decryption.
- **Pre-KDF Header Validation:** Reject files whose size is `< 69` bytes or `> 134,217,796` bytes, magic bytes != `"WALLETQ\x01"` (`0x57 0x41 0x4C 0x4C 0x45 0x54 0x51 0x01`), unsupported `formatVersion` (`!= 1`), unsupported `backupMode` (`not in 1..2`), unsupported `schemaVersion` (`!= 7`), `iterations not in 100_000..1_000_000`, or `plaintextSizeBytes not in 1..134_217_728` (and verify `ciphertextLength == plaintextSizeBytes + 16`).

### 3.3. Bounded-Memory Decryption Without `CipherInputStream`
`CipherInputStream` must **NOT** be used as the authentication boundary. Decryption uses explicit chunked `Cipher.update()` and `Cipher.doFinal()`:
1. Check free internal storage (`context.noBackupFilesDir.usableSpace >= maxOf(fileSize * 2.5, 16 MiB)`).
2. Read and validate the 52-byte header; derive the 256-bit AES key; initialize `Cipher.getInstance("AES/GCM/NoPadding")` in `DECRYPT_MODE` with `GCMParameterSpec(128, iv)` and `cipher.updateAAD(headerBytes)`.
3. Stream ciphertext from the SAF `InputStream` in fixed `64 KiB` chunks into `cipher.update(chunk, 0, read)`, writing provisional plaintext bytes directly to a private staging file (`context.noBackupFilesDir/restore_staging/<uuid>.tmp`). Track cumulative input and output bytes against `MAX_CIPHERTEXT_SIZE` and `MAX_PLAINTEXT_SIZE`.
4. At EOF, call `cipher.doFinal()` as the **mandatory authentication gate**, writing any final authenticated bytes and verifying total decrypted bytes == header `plaintextSizeBytes`.
5. **Strict Prohibition:** No SQLite open, JSON parsing, or inspection of provisional plaintext is permitted until `cipher.doFinal()` returns normally.
6. **Failure & Cancellation Cleanup:** Explicitly catch `AEADBadTagException`, `GeneralSecurityException`, `IOException`, and `CancellationException`; in `finally`, always delete the provisional staging file if authentication did not succeed or if the operation was cancelled.

---

## 4. Exact Plaintext Payload Formats & Compatibility Policy

1. **Initial Schema Compatibility Policy:** Phase 5B initially supports **`schemaVersion == 7` only**. Backups with `schemaVersion < 7` or `> 7` are rejected cleanly until older-schema migration paths are implemented and verified.
2. **Complete Application Backup Plaintext (`backupMode = 1`) — Exact Binary Container Framing:**
   - **Compression:** None (`compression = 0`, uncompressed for deterministic bounded-memory framing without ZIP bomb risks).
   - **Container Header (12 bytes, big-endian):**
     - `0..5` (6 bytes): Magic `"WQPKG\x01"`
     - `6..7` (2 bytes): `containerVersion` (`uint16 = 1`)
     - `8..9` (2 bytes): `entryCount` (`uint16 = 2`)
     - `10` (1 byte): `compression` (`uint8 = 0`, uncompressed)
     - `11` (1 byte): `reserved` (`uint8 = 0`)
   - **Sequential Entry Records (Exact Order Required):**
     - Each entry is framed as: `nameLength` (`uint16` big-endian) + `entryName` (`UTF-8` bytes) + `payloadLength` (`uint64` big-endian) + `payloadBytes`.
     - **Entry 0 (Required First):** `entryName = "walletq_v7.db"`, max size `127 MiB` (`133,169,152` bytes).
     - **Entry 1 (Required Second):** `entryName = "preferences_v1.json"`, max size `1 MiB` (`1,048,576` bytes).
   - **Strict Framing Validation (Export & Import Use Identical Spec):**
     - Combined plaintext container size must be `<= 128 MiB` (`134,217,728` bytes).
     - Reject unknown entry names, duplicate entries, missing entries, out-of-order entries, truncated entries, oversized entries, and any trailing bytes after Entry 1 (`position != totalPlaintextLength`).
3. **Single-Profile Backup Plaintext (`backupMode = 2`):**
   - UTF-8 JSON envelope (`profile_backup_v1.json`, `<= 128 MiB`): `formatVersion = 1`, `schemaVersion = 7`, `exportedAtEpochMs`, `profile`, `currencies`, `exchangeRates`, `categories`, `accounts`, `transactions`, `ledgerEntries`, `budgets`, `budgetCategoryAllocations`.

---

## 5. Recoverable Full-Restore Journal (Database + DataStore)

Multi-step replacement of `walletq.db` and `UserPreferences` is **not** an atomic operation on Android filesystems. Complete restore uses a durable state-machine journal (`restore_staging/restore_journal.json`) persisted via write-to-temp + `FileChannel.force(true)` + `renameTo` + parent-directory `Os.fsync(dirFd)` (where supported) on every state transition.

A healthy `walletq.db` alone is **never** proof that restore succeeded if DataStore preferences may still be inconsistent.

### 5.1. Consistent Sequence (Pre-Restart Verification + Post-Restart Revalidation)
1. **`PREPARED`:** Authenticated payload extracted; `candidate.db` passes raw SQLite `integrity_check == "ok"`, `user_version == 7`, `foreign_key_check` empty, and `profiles` count `>= 1`; `preferences_v1.json` parsed and validated.
2. **`OLD_STATE_PRESERVED`:** Acquire `BackupRestoreLock`; pause all Room writes and `PreferencesRepositoryImpl` mutations, awaiting completion of all in-flight transactions and `dataStore.edit { ... }` calls (verified no-write condition before touching `.preferences_pb`); close Room (`database.close()`); copy `walletq_preferences.preferences_pb` to `restore_staging/walletq_preferences.preferences_pb.bak` and fsync (plus `old_preferences.json` audit copy); copy/move live `walletq.db` to `restore_staging/walletq.db.bak` and fsync; delete stale `walletq.db-wal` and `walletq.db-shm`; fsync parent directories.
3. **`DATABASE_INSTALLED`:** Copy `candidate.db` into live `walletq.db` path, call `FileChannel.force(true)`, and fsync the database directory.
4. **`PREFERENCES_INSTALLED`:** Write restored portable preferences (`defaultCurrencyCode`, validated `activeProfileId`, `budgetAlertConfig`, `onboardingCompleted = true`) through `PreferencesRepository` APIs so the active `DataStore<Preferences>` singleton remains synchronized without directly overwriting `.preferences_pb` while live.
5. **`NEW_STATE_VERIFIED`:** Before restarting, verify **both** the newly installed `walletq.db` (via raw `SQLiteDatabase.openDatabase(..., OPEN_READONLY)` -> `integrity_check == "ok"`, `foreign_key_check` empty, and restored `activeProfileId` exists in `profiles`) **and** the **new restored preferences** (`PreferencesRepository.userPreferencesFlow.first()` matches restored `defaultCurrencyCode`, `activeProfileId`, `budgetAlertConfig`, `onboardingCompleted == true`). Persist and fsync `NEW_STATE_VERIFIED`.
6. **Controlled Process Restart:** Only after `NEW_STATE_VERIFIED` is persisted, initiate a controlled application process restart (`Intent.makeRestartActivityTask` + process exit) so all Hilt singletons (`WalletQDatabase`, `DataStore<Preferences>`) and ViewModels start fresh without stale caches.
7. **`COMMITTED` (On Startup After Controlled Restart):** On startup (Section 8, before Hilt opens Room or DataStore), revalidate **both** `walletq.db` (`integrity_check == "ok"`, `foreign_key_check` empty, `profiles` count `>= 1`, `activeProfileId` present) **and** the **new restored preferences** in `walletq_preferences.preferences_pb`. Transition to `COMMITTED` (fsynced), and **only then** delete `walletq.db.bak`, `walletq_preferences.preferences_pb.bak`, `old_preferences.json`, `candidate.db`, and `restore_journal.json`.

### 5.2. Crash Recovery at Every Journal State
On startup **before** Room or DataStore is opened by Hilt/ViewModels:
- **No journal:** Normal startup.
- **`PREPARED`:** Live DB and preferences were never modified. Delete `candidate.db` and `restore_journal.json`.
- **`OLD_STATE_PRESERVED`, `DATABASE_INSTALLED`, or `PREFERENCES_INSTALLED`:** Process was interrupted before `NEW_STATE_VERIFIED` completed. **Unconditionally roll back BOTH** `walletq.db` (copy/fsync `walletq.db.bak` -> `walletq.db`, delete `-wal`/`-shm`, fsync dir) **AND** DataStore (`walletq_preferences.preferences_pb.bak` -> `walletq_preferences.preferences_pb`, fsync file & dir — safe because `DataStore` singleton is not yet opened). Verify **both** rolled-back `walletq.db` (`integrity_check == "ok"`, `user_version == 7`, `foreign_key_check` empty) **and** rolled-back `walletq_preferences.preferences_pb` (readable, non-empty valid protobuf) **before** deleting `.bak` files and `restore_journal.json`.
- **`NEW_STATE_VERIFIED`:** Controlled restart landed (or crashed during finalization). Revalidate **both** `walletq.db` and the new restored preferences. If both pass, transition to `COMMITTED` and delete backups/journal; if either fails, execute and verify the full rollback of **both** `walletq.db` and `walletq_preferences.preferences_pb` from `.bak` before cleanup.
- **If Rollback Itself Fails:** Transition journal to `ROLLBACK_FAILED`, **preserve** `walletq.db.bak` and `walletq_preferences.preferences_pb.bak` untouched (never delete them), and surface an explicit fatal recovery-required state.

---

## 6. Complete Entity-Field Equality Rules (Profile Import `Merge`)

Every persisted column across all 9 inspected Room v7 entities is explicitly classified below:

| Entity | Immutable Financial Data | User-Editable Metadata | Derived / Cached | Relationship / Reference | Excluded / Normalized on Merge |
|---|---|---|---|---|---|
| **`ProfileEntity`** (9 fields) | — | `name`, `type`, `customTypeLabel`, `description`, `defaultCurrencyCode`, `createdAtEpochMs`, `updatedAtEpochMs` | — | `id` (PK), `isDefault` | Target `ProfileEntity` is intentionally preserved unchanged on `Merge`; incoming profile metadata differences (`name`, `type`, `customTypeLabel`, `description`, `defaultCurrencyCode`, `isDefault`, timestamps) are surfaced in the pre-import summary and ignored during `Merge` (never silently overwriting target profile metadata or `isDefault`). |
| **`CategoryEntity`** (10 fields) | `transactionType`, `isSystemCategory` | `name`, `iconIdentifier`, `colorIdentifier`, `isArchived`, `createdAtEpochMs` | — | `id` (PK), `parentCategoryId` (FK `RESTRICT`), `profileId` (FK `CASCADE`) | None excluded; all 10 fields must match for custom-category equality. |
| **`AccountEntity`** (13 fields) | `type`, `currencyCode`, `initialBalanceMinorUnits`, `openingBalanceDateEpochMs`, `createdAtEpochMs` | `name`, `isArchived`, `description`, `iconIdentifier`, `colorIdentifier` | `currentBalanceMinorUnits` | `id` (PK), `profileId` (FK `CASCADE`) | `currentBalanceMinorUnits` is excluded from equality and **recomputed** from `initialBalanceMinorUnits + SUM(ledger_entries.signedMinorUnits)`. |
| **`TransactionEntity`** (20 fields) | `transactionType`, `transactionStatus`, `amountMinorUnits`, `currencyCode`, `transactionDateEpochMs`, `exchangeRate`, `destinationAmountMinorUnits`, `destinationCurrencyCode`, `createdAtEpochMs` | `description`, `notes`, `updatedAtEpochMs` | — | `id` (PK), `sourceAccountId` (FK `RESTRICT`), `destinationAccountId` (FK `RESTRICT`), `categoryId` (FK `RESTRICT`), `profileId` (FK `RESTRICT`, nullable), `originalTransactionId` (FK `RESTRICT`, nullable), `reversalTransactionId` (plain nullable), `exchangeRateReferenceId` (plain nullable) | None excluded; all 20 fields must match (with `profileId == targetProfileId`). Any difference is an unresolvable conflict. |
| **`LedgerEntryEntity`** (7 fields) | `signedMinorUnits`, `currencyCode`, `entryType`, `timestampEpochMs` | — | — | `id` (PK), `transactionId` (FK `RESTRICT`), `accountId` (FK `RESTRICT`) | None excluded; all 7 fields must match. |
| **`BudgetEntity`** (11 fields) | `period`, `startDateEpochMs`, `endDateEpochMs`, `currencyCode`, `allocatedAmountMinorUnits`, `createdAtEpochMs` | `name`, `isArchived`, `updatedAtEpochMs` | — | `id` (PK), `profileId` (FK `CASCADE`) | None excluded; all 11 fields must match. |
| **`BudgetCategoryAllocationEntity`** (4 fields) | `allocatedAmountMinorUnits` | — | — | `id` (PK), `budgetId` (FK `CASCADE`), `categoryId` (FK `RESTRICT`) | None excluded; all 4 fields + `(budgetId, categoryId)` uniqueness must match. |
| **`ExchangeRateEntity`** (5 fields) | `baseCurrencyCode`, `targetCurrencyCode`, `rate`, `timestampEpochMs` | — | — | `id` (PK) | Missing rates inserted; differing `rate` for same `id` or same `(baseCode, targetCode, timestampEpochMs)` is a conflict (never silently overwritten). |
| **`CurrencyEntity`** (5 fields) | `code`, `decimalPlaces` | `displayName`, `symbol`, `isDefaultReporting` | — | `code` (PK) | Target device's seeded `currencies` table is authoritative; backup `currencies` are validated against `Currency.SUPPORTED_CURRENCIES` and `currencies` table, never overwriting target rows. |

- **Idempotency:** Merging the same profile backup twice skips identical existing records with zero duplicate rows and zero balance drift.

---

## 7. Override, Rename & Profile Dependency Resolution

### 7.1. `Override` Global Primary-Key & Profile ID Collision Handling
Before deleting any record in `targetProfileId`:
1. **Profile ID Collision Check:** If `incoming.profile.id != targetProfileId` AND `incoming.profile.id` already exists in `profiles` (i.e., belongs to a **different** existing profile), **reject `Override` before any deletion** (user must select that profile as target or use `Rename`).
2. **Global Record PK Collision Check:** Scan all incoming `accounts.id`, custom `categories.id`, `transactions.id`, `ledger_entries.id`, `budgets.id`, and `budget_category_allocations.id` against `walletq.db`. If **any** incoming ID exists under an unrelated profile (`profileId != targetProfileId`), **reject `Override` before any deletion** (or require `Rename` which remaps all IDs) so unrelated profiles' rows are never overwritten or deleted.
3. **FK-Safe Scoped Deletion & Replacement:** Inside a single `RoomTransactionRunner` block, delete ONLY `targetProfileId` records (`ProfileCleanupDao.deleteLedgerEntriesForProfile` -> `clearTransactionAuditLinksForProfile` -> `deleteTransactionsForProfile` -> `deleteBudgetsForProfile` -> `deleteAccountsForProfile` -> `UPDATE categories SET parentCategoryId = NULL WHERE profileId = :targetProfileId` -> `DELETE FROM categories WHERE profileId = :targetProfileId` -> update `profiles` row), then insert validated incoming records bound to `targetProfileId`.

### 7.2. `Rename` Complete Reference Remapping
Preserves all existing profiles untouched, generates `newProfileId = UUID.randomUUID().toString()`, lets the user choose a non-blank profile name, and remaps **every** primary key and reference (including plain nullable columns):
- `profiles.id` -> `newProfileId` (`isDefault = false`)
- `accounts`: new `accountId` map (`oldAccountId -> newAccountId`), `profileId = newProfileId`
- `categories`: keep `isSystemCategory = true` IDs; for `isSystemCategory = false`, new `categoryId` map (`oldCatId -> newCatId`), `profileId = newProfileId`, remap `parentCategoryId` (topological parent-before-child insert order!)
- `transactions`: new `transactionId` map (`oldTxId -> newTxId`), `profileId = newProfileId`, remap `sourceAccountId`, `destinationAccountId`, `categoryId` (if custom), `originalTransactionId`, `reversalTransactionId`; for `exchangeRateReferenceId` (plain nullable column), retain if matching `exchange_rates.id` exists locally or in merged FX rates, else set `null` while preserving `exchangeRate` snapshot string
- `ledger_entries`: new `ledgerEntryId`, remap `transactionId` and `accountId`
- `budgets`: new `budgetId` map (`oldBudgetId -> newBudgetId`), `profileId = newProfileId`
- `budget_category_allocations`: new `allocationId`, remap `budgetId` and custom `categoryId`

### 7.3. Dependency & Financial Integrity Rules (`LedgerEngine`-Aligned)
- **System Categories:** Referenced `isSystemCategory = true` categories must exist in target `categories` with matching `transactionType`; target system categories are never overwritten.
- **Currencies & Missing `Merge` Target:** All currency codes must exist in `Currency.SUPPORTED_CURRENCIES` and `currencies`; `Merge` rejects if `targetProfileId` does not exist.
- **Transfer Balance Validation (Aligned with `LedgerEngine.validateTransaction` & `LedgerEngine.generateLedgerEntries`):**
  - `sourceAccountId != destinationAccountId`, both owned by `targetProfileId` (or `newProfileId`).
  - In `TransactionEntity`, `destinationAmountMinorUnits` and `destinationCurrencyCode` are nullable in SQLite (null for `INCOME`/`EXPENSE`), but **required non-null and positive** (`> 0`) for ALL `TRANSFER` transactions (matching non-null `TransferDetails.destinationAmount` in `LedgerEngine`).
  - Same-currency `TRANSFER`: `amountMinorUnits == destinationAmountMinorUnits` and `currencyCode == destinationCurrencyCode`.
  - Cross-currency `TRANSFER`: `exchangeRate` (mapped to `TransferDetails.appliedExchangeRate`) is non-null `> 0`, and `Money(amountMinorUnits, sourceCurrency).convertTo(destCurrency, rate).minorUnits == destinationAmountMinorUnits` (`RoundingMode.HALF_EVEN`).
  - Paired `ledger_entries` must match `LedgerEngine.generateLedgerEntries`: source `DEBIT` (`signedMinorUnits = -amountMinorUnits`, `currencyCode`) and destination `CREDIT` (`signedMinorUnits = +destinationAmountMinorUnits`, `destinationCurrencyCode`).
- **Bidirectional Reversal-Chain Integrity (Aligned with `LedgerEngine.createReversal`):**
  - Every `REVERSED` transaction `A` must link `A.reversalTransactionId == B.id` and `B.originalTransactionId == A.id` within the same profile, with `B.transactionStatus == POSTED` and opposing `ledger_entries`.

---

## 8. Startup, Hilt & DataStore Lifecycle

Inspected `WalletQApplication.kt`, `DatabaseModule.kt`, `DataStoreModule.kt`, and `MainViewModel.kt`:
- `WalletQApplication` (`@HiltAndroidApp`) currently has no `@Inject` fields and no `onCreate()` override. Hilt creates `SingletonComponent` (including lazy `@Singleton` `WalletQDatabase` and `DataStore<Preferences>`) during `super.onCreate()`, and `MainActivity` -> `MainViewModel` triggers `WalletQDatabase` and `DataStore` initialization when collecting `appState`.
- **Startup Recovery Ordering:** Running `RestoreRecoveryCoordinator.recoverIfNeeded(applicationContext)` synchronously in `WalletQApplication.onCreate()` **before `super.onCreate()`** guarantees that any interrupted restore journal (`restore_journal.json`) rolls back or finalizes `walletq.db` and `walletq_preferences.preferences_pb` on disk **before** Hilt initializes `WalletQDatabase`, `DataStore`, `MainViewModel`, or any Compose screen.
- **Normal-Operation Preference Updates:** During Phase 5.1 Step 4 (`PREFERENCES_INSTALLED`), preferences are updated through `PreferencesRepository` APIs so DataStore's in-memory cache stays consistent until the controlled restart.

---

## 9. Remaining Unresolved Decisions (For Phase 5B Implementation)

1. **Device-Specific UI Preferences on Complete Restore:** Decide whether `themeMode` and `dynamicColor` in `UserPreferences` should be overwritten from `preferences_v1.json` or preserved from the target device's current UI configuration.
2. **In-App Restart UX & Timing:** Confirm the exact Android mechanism for the controlled restart after `NEW_STATE_VERIFIED` (e.g., `Intent.makeRestartActivityTask` + `Runtime.getRuntime().exit(0)`) and user confirmation message before restarting.
