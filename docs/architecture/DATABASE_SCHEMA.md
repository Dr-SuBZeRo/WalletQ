# WalletQ Database Schema Specification

**Application:** WalletQ  
**Lead Architect:** SuBZeRo  
**Database File:** `walletq.db`  
**Current Version:** 11  
**Export Location:** `app/schemas/com.walletq.core.database.WalletQDatabase/11.json`  

---

## 1. Architectural Principles

1. **Deterministic Integer Math:** Monetary balances and amounts are stored exclusively as 64-bit signed integers (`INTEGER` / Kotlin `Long`) representing ISO-4217 minor units. `REAL`, `FLOAT`, or `DOUBLE` columns are strictly forbidden for financial calculations.
2. **Double-Entry Ledger Foundation:** Every financial transaction creates immutable debit and credit records in `ledger_entries`. Account balances are derived from opening balances and ledger history.
3. **Audit Trail & Immutability:** Financial transaction records and ledger entries are never silently overwritten or physically deleted. Corrections use linked reversals (`reversalTransactionId`) and replacement records (`originalTransactionId`).
4. **Strict Foreign Key Deletion Policies:**
   - Account deletion policy is `RESTRICT` on financial transactions and ledger entries. Accounts with transaction history can never be cascade-deleted.
   - Category deletion policy is `RESTRICT`. Categories referenced by transactions cannot be physically deleted; they must be archived.
   - Profile references for custom categories use `CASCADE` to preserve clean profile boundaries.
5. **Profile Isolation:** WalletQ currently uses independent financial profiles. Shared household management and cross-profile financial sharing are outside the current product scope. Accounts, transactions, categories, and budgets are isolated by `profileId`.

---

## 2. Entity Relational Model (Version 7)

### 2.1. `profiles`
Represents an independent financial profile workspace.

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `id` | `TEXT` | No | Primary Key (e.g. `default-personal`, UUID) |
| `name` | `TEXT` | No | Profile display name |
| `type` | `TEXT` | No | Profile type (`PERSONAL`, `BUSINESS`, `CUSTOM`) |
| `isDefault` | `INTEGER` | No | Boolean flag (`1` for default active profile) |
| `createdAtEpochMs` | `INTEGER` | No | Epoch millisecond timestamp |
| `customTypeLabel` | `TEXT` | Yes | Custom label when `type = CUSTOM` |
| `description` | `TEXT` | Yes | Optional profile description |
| `defaultCurrencyCode` | `TEXT` | No | Default ISO currency code (e.g. `INR`) |
| `updatedAtEpochMs` | `INTEGER` | No | Last update epoch millisecond timestamp |

---

### 2.4. `currencies`
ISO-4217 currency metadata catalogue.

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `code` | `TEXT` | No | Primary Key, ISO-4217 uppercase (e.g. `INR`, `USD`, `JPY`) |
| `displayName` | `TEXT` | No | Full currency name |
| `symbol` | `TEXT` | No | Display symbol (e.g. `₹`, `$`, `¥`) |
| `decimalPlaces` | `INTEGER` | No | Subunit precision (`2` for INR/USD, `0` for JPY) |
| `isDefaultReporting` | `INTEGER` | No | Default reporting currency indicator |

---

### 2.5. `exchange_rates`
Historical currency exchange rates.

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `id` | `TEXT` | No | Primary Key |
| `baseCurrencyCode` | `TEXT` | No | FK $\rightarrow$ `currencies(code)` ON DELETE CASCADE |
| `targetCurrencyCode` | `TEXT` | No | FK $\rightarrow$ `currencies(code)` ON DELETE CASCADE |
| `rate` | `TEXT` | No | Exact decimal multiplier stored as text (BigDecimal) |
| `timestampEpochMs` | `INTEGER` | No | Historical rate timestamp |

**Indices:** `index_exchange_rates_baseCurrencyCode`, `index_exchange_rates_targetCurrencyCode`

---

### 2.6. `accounts`
Financial accounts (Cash, Bank, Savings, Credit Card, etc.).

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `id` | `TEXT` | No | Primary Key |
| `profileId` | `TEXT` | No | FK $\rightarrow$ `profiles(id)` ON DELETE CASCADE |
| `name` | `TEXT` | No | Account name |
| `type` | `TEXT` | No | Account type (`CASH`, `BANK`, `SAVINGS`, etc.) |
| `currencyCode` | `TEXT` | No | FK $\rightarrow$ `currencies(code)` ON DELETE RESTRICT |
| `initialBalanceMinorUnits` | `INTEGER` | No | Signed 64-bit integer opening balance |
| `currentBalanceMinorUnits` | `INTEGER` | No | Projected balance cached from ledger |
| `isArchived` | `INTEGER` | No | `1` if archived, `0` if active |
| `createdAtEpochMs` | `INTEGER` | No | Creation timestamp |

**Indices:** `index_accounts_profileId`, `index_accounts_currencyCode`

---

### 2.7. `categories` (Added in Version 3)
Income and expense classification categories.

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `id` | `TEXT` | No | Primary Key (e.g. `cat-food`, UUID) |
| `name` | `TEXT` | No | Category name |
| `transactionType` | `TEXT` | No | `INCOME` or `EXPENSE` |
| `iconIdentifier` | `TEXT` | No | Material icon name |
| `colorIdentifier` | `TEXT` | No | Hex color code |
| `parentCategoryId` | `TEXT` | Yes | FK $\rightarrow$ `categories(id)` ON DELETE RESTRICT |
| `profileId` | `TEXT` | Yes | FK $\rightarrow$ `profiles(id)` ON DELETE CASCADE |
| `isSystemCategory` | `INTEGER` | No | `1` for default system categories, `0` for custom |
| `isArchived` | `INTEGER` | No | Archival flag (`1` = archived, `0` = active) |
| `createdAtEpochMs` | `INTEGER` | No | Creation timestamp |

**Indices:**
- `index_categories_parentCategoryId`
- `index_categories_profileId`
- `index_categories_transactionType`

---

### 2.8. `transactions` (Added in Version 3)
High-level immutable financial event records.

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `id` | `TEXT` | No | Primary Key (UUID) |
| `transactionType` | `TEXT` | No | Enum (`INCOME`, `EXPENSE`, `TRANSFER`) |
| `transactionStatus` | `TEXT` | No | Enum (`POSTED`, `REVERSED`) |
| `amountMinorUnits` | `INTEGER` | No | Positive magnitude in minor units |
| `currencyCode` | `TEXT` | No | FK $\rightarrow$ `currencies(code)` ON DELETE RESTRICT |
| `sourceAccountId` | `TEXT` | No | FK $\rightarrow$ `accounts(id)` ON DELETE RESTRICT |
| `destinationAccountId` | `TEXT` | Yes | FK $\rightarrow$ `accounts(id)` ON DELETE RESTRICT |
| `categoryId` | `TEXT` | Yes | FK $\rightarrow$ `categories(id)` ON DELETE RESTRICT |
| `profileId` | `TEXT` | Yes | FK $\rightarrow$ `profiles(id)` ON DELETE RESTRICT |
| `description` | `TEXT` | No | Event summary |
| `notes` | `TEXT` | Yes | User notes |
| `transactionDateEpochMs` | `INTEGER` | No | Date when event occurred |
| `createdAtEpochMs` | `INTEGER` | No | Record creation timestamp |
| `updatedAtEpochMs` | `INTEGER` | No | Record update/reversal timestamp |
| `originalTransactionId` | `TEXT` | Yes | FK $\rightarrow$ `transactions(id)` ON DELETE RESTRICT |
| `reversalTransactionId` | `TEXT` | Yes | Reference to compensating reversal transaction |
| `exchangeRate` | `TEXT` | Yes | Applied exchange rate text (for cross-currency transfers) |
| `exchangeRateReferenceId` | `TEXT` | Yes | Reference to `exchange_rates(id)` |
| `destinationAmountMinorUnits` | `INTEGER` | Yes | Minor units credited to destination account |
| `destinationCurrencyCode` | `TEXT` | Yes | FK $\rightarrow$ `currencies(code)` ON DELETE RESTRICT |

**Indices:**
- `index_transactions_sourceAccountId`
- `index_transactions_destinationAccountId`
- `index_transactions_currencyCode`
- `index_transactions_profileId`
- `index_transactions_categoryId`
- `index_transactions_originalTransactionId`
- `index_transactions_destinationCurrencyCode`
- `index_transactions_transactionDateEpochMs`
- `index_transactions_transactionType`
- `index_transactions_transactionStatus`

---

### 2.9. `ledger_entries` (Added in Version 3)
Atomic double-entry bookkeeping records.

| Column | Affinity | Nullable | Constraints / Description |
|---|---|---|---|
| `id` | `TEXT` | No | Primary Key (UUID) |
| `transactionId` | `TEXT` | No | FK $\rightarrow$ `transactions(id)` ON DELETE RESTRICT |
| `accountId` | `TEXT` | No | FK $\rightarrow$ `accounts(id)` ON DELETE RESTRICT |
| `signedMinorUnits` | `INTEGER` | No | Signed change ($+ \text{CREDIT}, - \text{DEBIT}$) |
| `currencyCode` | `TEXT` | No | FK $\rightarrow$ `currencies(code)` ON DELETE RESTRICT |
| `entryType` | `TEXT` | No | Enum (`CREDIT`, `DEBIT`) |
| `timestampEpochMs` | `INTEGER` | No | Ledger entry timestamp |

**Indices:**
- `index_ledger_entries_transactionId`
- `index_ledger_entries_accountId`
- `index_ledger_entries_currencyCode`
- `index_ledger_entries_timestampEpochMs`
- `index_ledger_entries_accountId_timestampEpochMs` (Composite for running balance)

---

## 3. Migration History

### Migration 1 $\rightarrow$ 2 (`MIGRATION_1_2`)
- Created `households` table.
- Created `household_members` junction table.
- Created `exchange_rates` table.
- Migrated `accounts` table non-destructively to include `householdId`, `ownershipType`, and `RESTRICT` currency foreign key.
- Pre-populated default personal profile, primary household, and junction member.

### Migration 2 $\rightarrow$ 3 (`MIGRATION_2_3`)
- Created `categories` table with system category support and hierarchy references.
- Created `transactions` table with full double-entry metadata, transfer details, and audit references.
- Created `ledger_entries` table with signed minor units and composite indices.
- Configured strict `ON DELETE RESTRICT` foreign keys on financial history to prevent accidental data loss.
- Pre-populated standard system categories (12 expense, 5 income) idempotently.
- Preserved all existing accounts, households, profiles, currencies, and exchange rates.

### Migration 3 $\rightarrow$ 4 (`MIGRATION_3_4`)
- Extended `accounts` with `openingBalanceDateEpochMs`, `description`, `iconIdentifier`, and `colorIdentifier` for richer account management.

### Migration 4 $\rightarrow$ 5 (`MIGRATION_4_5`)
- Created `budgets` and `budget_category_allocations` tables with `RESTRICT` currency foreign keys, `CASCADE` profile/household/budget foreign keys, and `UNIQUE (budgetId, categoryId)` allocation constraints.

### Migration 5 $\rightarrow$ 6 (`MIGRATION_5_6`)
- Extended `profiles` with `profileType`, `customTypeLabel`, `description`, `defaultCurrencyCode`, and `updatedAtEpochMs` to support multi-type workspaces and first-launch onboarding.

### Migration 6 $\rightarrow$ 7 (`MIGRATION_6_7`)
- Converted any legacy `HOUSEHOLD` profile types to `PERSONAL` while preserving all profile metadata.
- Resolved any household-scoped `profileId` values in `transactions`, `budgets`, and `categories` via `accounts.profileId`, `household_members`, or the default profile.
- Rebuilt `accounts`, `categories`, `transactions`, `budgets`, `budget_category_allocations`, and `ledger_entries` without `householdId` or `ownershipType` columns/foreign keys, and dropped `household_members` and `households` safely with `PRAGMA foreign_keys = ON`.
### Migration 7 $\rightarrow$ 8 (`MIGRATION_7_8`)
- Added `sortOrder INTEGER NOT NULL DEFAULT 0` to `categories` and initialized deterministic sibling ordering.

### Migration 8 $\rightarrow$ 9 (`MIGRATION_8_9`)
- Added `sortOrder INTEGER NOT NULL DEFAULT 0` to `accounts` and initialized per-profile ordering.
- Seeded any new `Category.DEFAULT_CATEGORIES` templates (`isSystemCategory = 1`), materialized editable profile-owned starter categories (`starter-<profileId>-<starterId>`, `isSystemCategory = 0`) for existing profiles, and remapped existing `transactions.categoryId`, `budget_category_allocations.categoryId`, and custom `categories.parentCategoryId` references to those profile-owned starter IDs.

### Migration 9 $\rightarrow$ 10 (`MIGRATION_9_10`)
- Created `transaction_tags` (`id`, `profileId`, `name`, `normalizedName`, `createdAtEpochMs`, `updatedAtEpochMs`, `archivedAtEpochMs`) with `FOREIGN KEY(profileId) REFERENCES profiles(id) ON DELETE RESTRICT`, `index_transaction_tags_profileId`, and `UNIQUE INDEX index_transaction_tags_profileId_normalizedName`.
- Created `transaction_tag_cross_refs` (`transactionId`, `tagId`, composite PK `(transactionId, tagId)`) with `ON DELETE CASCADE` on `transactionId` and `ON DELETE RESTRICT` on `tagId`.
- Preserved all existing transactions, accounts, profiles, categories, budgets, and ledger entries (existing transactions start with zero tags).

### Migration 10 $\rightarrow$ 11 (`MIGRATION_10_11`)
- Created `planned_payments` and `planned_payment_occurrences` (with `UNIQUE(plannedPaymentId, sequenceNumber)` for idempotent generation, `UNIQUE(linkedTransactionId)` `ON DELETE SET NULL` to prevent duplicate transaction linking, and `ON DELETE CASCADE` from `planned_payments` to `planned_payment_occurrences`).
- Created `savings_goals` and `savings_goal_entries` (with `ON DELETE CASCADE` from `savings_goals` to `savings_goal_entries`, `ON DELETE SET NULL` on `linkedAccountId` and `linkedTransactionId`).
- Preserved all existing v10 tables, including `transaction_tags` and `transaction_tag_cross_refs`.
- Exported schemas `1.json` through `11.json` are tracked under `app/schemas/com.walletq.core.database.WalletQDatabase/`.
