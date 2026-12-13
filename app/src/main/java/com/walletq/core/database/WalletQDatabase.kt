package com.walletq.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.BudgetDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.PlannedPaymentDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.SavingsGoalDao
import com.walletq.core.database.dao.TagDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.PlannedPaymentEntity
import com.walletq.core.database.entity.PlannedPaymentOccurrenceEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.SavingsGoalEntity
import com.walletq.core.database.entity.SavingsGoalEntryEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.entity.TransactionTagCrossRef
import com.walletq.core.database.entity.TransactionTagEntity
import com.walletq.core.model.Category

@Database(
    entities = [
        ProfileEntity::class,
        AccountEntity::class,
        CurrencyEntity::class,
        ExchangeRateEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        LedgerEntryEntity::class,
        BudgetEntity::class,
        BudgetCategoryAllocationEntity::class,
        TransactionTagEntity::class,
        TransactionTagCrossRef::class,
        PlannedPaymentEntity::class,
        PlannedPaymentOccurrenceEntity::class,
        SavingsGoalEntity::class,
        SavingsGoalEntryEntity::class
    ],
    version = 11,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class WalletQDatabase : RoomDatabase() {

    abstract fun profileDao(): ProfileDao
    abstract fun accountDao(): AccountDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun budgetDao(): BudgetDao
    abstract fun profileCleanupDao(): com.walletq.core.database.dao.ProfileCleanupDao
    abstract fun profileBackupDao(): com.walletq.core.database.dao.ProfileBackupDao
    abstract fun tagDao(): TagDao
    abstract fun plannedPaymentDao(): PlannedPaymentDao
    abstract fun savingsGoalDao(): SavingsGoalDao

    companion object {
        const val DATABASE_NAME = "walletq.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Create households table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `households` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                // 2. Create household_members junction table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `household_members` (
                        `householdId` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `joinedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`householdId`, `profileId`),
                        FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_household_members_profileId` ON `household_members` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_household_members_householdId` ON `household_members` (`householdId`)")

                // 3. Create exchange_rates table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exchange_rates` (
                        `id` TEXT NOT NULL,
                        `baseCurrencyCode` TEXT NOT NULL,
                        `targetCurrencyCode` TEXT NOT NULL,
                        `rate` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`baseCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`targetCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exchange_rates_baseCurrencyCode` ON `exchange_rates` (`baseCurrencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exchange_rates_targetCurrencyCode` ON `exchange_rates` (`targetCurrencyCode`)")

                // 4. Rebuild accounts table with householdId, ownershipType, and strict foreign keys
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `accounts_new` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `householdId` TEXT,
                        `ownershipType` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `initialBalanceMinorUnits` INTEGER NOT NULL,
                        `currentBalanceMinorUnits` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())

                db.execSQL("""
                    INSERT INTO `accounts_new` (
                        `id`, `profileId`, `householdId`, `ownershipType`, `name`, `type`, `currencyCode`,
                        `initialBalanceMinorUnits`, `currentBalanceMinorUnits`, `isArchived`, `createdAtEpochMs`
                    )
                    SELECT 
                        `id`, `profileId`, NULL, 'PERSONAL', `name`, `type`, `currencyCode`,
                        `initialBalanceMinorUnits`, `currentBalanceMinorUnits`, `isArchived`, `createdAtEpochMs`
                    FROM `accounts`
                """.trimIndent())

                db.execSQL("DROP TABLE `accounts`")
                db.execSQL("ALTER TABLE `accounts_new` RENAME TO `accounts`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_profileId` ON `accounts` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_householdId` ON `accounts` (`householdId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_currencyCode` ON `accounts` (`currencyCode`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Create categories table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `iconIdentifier` TEXT NOT NULL,
                        `colorIdentifier` TEXT NOT NULL,
                        `parentCategoryId` TEXT,
                        `profileId` TEXT,
                        `householdId` TEXT,
                        `isSystemCategory` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`parentCategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentCategoryId` ON `categories` (`parentCategoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_profileId` ON `categories` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_householdId` ON `categories` (`householdId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_transactionType` ON `categories` (`transactionType`)")

                // 2. Create transactions table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `transactionStatus` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `sourceAccountId` TEXT NOT NULL,
                        `destinationAccountId` TEXT,
                        `categoryId` TEXT,
                        `profileId` TEXT,
                        `householdId` TEXT,
                        `description` TEXT NOT NULL,
                        `notes` TEXT,
                        `transactionDateEpochMs` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `originalTransactionId` TEXT,
                        `reversalTransactionId` TEXT,
                        `exchangeRate` TEXT,
                        `exchangeRateReferenceId` TEXT,
                        `destinationAmountMinorUnits` INTEGER,
                        `destinationCurrencyCode` TEXT,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`sourceAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`originalTransactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_sourceAccountId` ON `transactions` (`sourceAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_destinationAccountId` ON `transactions` (`destinationAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_currencyCode` ON `transactions` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_profileId` ON `transactions` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_householdId` ON `transactions` (`householdId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_originalTransactionId` ON `transactions` (`originalTransactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_destinationCurrencyCode` ON `transactions` (`destinationCurrencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transactionDateEpochMs` ON `transactions` (`transactionDateEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transactionType` ON `transactions` (`transactionType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transactionStatus` ON `transactions` (`transactionStatus`)")

                // 3. Create ledger_entries table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `ledger_entries` (
                        `id` TEXT NOT NULL,
                        `transactionId` TEXT NOT NULL,
                        `accountId` TEXT NOT NULL,
                        `signedMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_transactionId` ON `ledger_entries` (`transactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_accountId` ON `ledger_entries` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_currencyCode` ON `ledger_entries` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_timestampEpochMs` ON `ledger_entries` (`timestampEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_accountId_timestampEpochMs` ON `ledger_entries` (`accountId`, `timestampEpochMs`)")

                // 4. Pre-populate default system categories idempotently
                val now = System.currentTimeMillis()
                Category.DEFAULT_CATEGORIES.forEach { category ->
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO `categories` (
                            `id`, `name`, `transactionType`, `iconIdentifier`, `colorIdentifier`,
                            `parentCategoryId`, `profileId`, `householdId`, `isSystemCategory`, `isArchived`, `createdAtEpochMs`
                        ) VALUES (?, ?, ?, ?, ?, NULL, NULL, NULL, 1, 0, ?)
                        """.trimIndent(),
                        arrayOf(
                            category.id,
                            category.name,
                            category.transactionType.name,
                            category.iconIdentifier,
                            category.colorIdentifier,
                            now
                        )
                    )
                }
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `openingBalanceDateEpochMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `accounts` SET `openingBalanceDateEpochMs` = `createdAtEpochMs` WHERE `openingBalanceDateEpochMs` = 0")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `description` TEXT")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `iconIdentifier` TEXT")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `colorIdentifier` TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `budgets` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `period` TEXT NOT NULL,
                        `startDateEpochMs` INTEGER NOT NULL,
                        `endDateEpochMs` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `allocatedAmountMinorUnits` INTEGER NOT NULL,
                        `ownershipType` TEXT NOT NULL,
                        `profileId` TEXT,
                        `householdId` TEXT,
                        `isArchived` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`householdId`) REFERENCES `households`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_currencyCode` ON `budgets` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_profileId` ON `budgets` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_householdId` ON `budgets` (`householdId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_startDateEpochMs` ON `budgets` (`startDateEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_endDateEpochMs` ON `budgets` (`endDateEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_isArchived` ON `budgets` (`isArchived`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `budget_category_allocations` (
                        `id` TEXT NOT NULL,
                        `budgetId` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `allocatedAmountMinorUnits` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`budgetId`) REFERENCES `budgets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_category_allocations_budgetId` ON `budget_category_allocations` (`budgetId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_category_allocations_categoryId` ON `budget_category_allocations` (`categoryId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_budget_category_allocations_budgetId_categoryId` ON `budget_category_allocations` (`budgetId`, `categoryId`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `profiles` ADD COLUMN `customTypeLabel` TEXT")
                db.execSQL("ALTER TABLE `profiles` ADD COLUMN `description` TEXT")
                db.execSQL("ALTER TABLE `profiles` ADD COLUMN `defaultCurrencyCode` TEXT NOT NULL DEFAULT 'INR'")
                db.execSQL("ALTER TABLE `profiles` ADD COLUMN `updatedAtEpochMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `profiles` SET `updatedAtEpochMs` = `createdAtEpochMs` WHERE `updatedAtEpochMs` = 0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Convert any HOUSEHOLD profile type to PERSONAL while preserving all profile metadata.
                db.execSQL("UPDATE `profiles` SET `type` = 'PERSONAL' WHERE `type` = 'HOUSEHOLD'")

                // 2. Stage child tables in leaf-to-root order so foreign_keys=ON remains satisfied.
                db.execSQL("CREATE TABLE `ledger_entries_v6_tmp` AS SELECT * FROM `ledger_entries`")
                db.execSQL("DROP TABLE `ledger_entries`")

                db.execSQL("CREATE TABLE `budget_allocations_v6_tmp` AS SELECT * FROM `budget_category_allocations`")
                db.execSQL("DROP TABLE `budget_category_allocations`")

                db.execSQL("""
                    CREATE TABLE `transactions_v6_tmp` AS
                    SELECT
                        `id`, `transactionType`, `transactionStatus`, `amountMinorUnits`, `currencyCode`,
                        `sourceAccountId`, `destinationAccountId`, `categoryId`,
                        COALESCE(
                            `profileId`,
                            (SELECT `profileId` FROM `accounts` WHERE `accounts`.`id` = `transactions`.`sourceAccountId`),
                            (SELECT `profileId` FROM `household_members` WHERE `household_members`.`householdId` = `transactions`.`householdId` ORDER BY CASE `role` WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END LIMIT 1),
                            (SELECT `id` FROM `profiles` ORDER BY `isDefault` DESC, `createdAtEpochMs` ASC LIMIT 1)
                        ) AS `profileId`,
                        `description`, `notes`, `transactionDateEpochMs`, `createdAtEpochMs`, `updatedAtEpochMs`,
                        `originalTransactionId`, `reversalTransactionId`, `exchangeRate`, `exchangeRateReferenceId`,
                        `destinationAmountMinorUnits`, `destinationCurrencyCode`
                    FROM `transactions`
                """.trimIndent())
                db.execSQL("DROP TABLE `transactions`")

                db.execSQL("""
                    CREATE TABLE `budgets_v6_tmp` AS
                    SELECT
                        `id`, `name`, `period`, `startDateEpochMs`, `endDateEpochMs`, `currencyCode`,
                        `allocatedAmountMinorUnits`,
                        COALESCE(
                            `profileId`,
                            (SELECT `profileId` FROM `household_members` WHERE `household_members`.`householdId` = `budgets`.`householdId` ORDER BY CASE `role` WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END LIMIT 1),
                            (SELECT `id` FROM `profiles` ORDER BY `isDefault` DESC, `createdAtEpochMs` ASC LIMIT 1)
                        ) AS `profileId`,
                        `isArchived`, `createdAtEpochMs`, `updatedAtEpochMs`
                    FROM `budgets`
                """.trimIndent())
                db.execSQL("DROP TABLE `budgets`")

                db.execSQL("""
                    CREATE TABLE `categories_v6_tmp` AS
                    SELECT
                        `id`, `name`, `transactionType`, `iconIdentifier`, `colorIdentifier`,
                        `parentCategoryId`,
                        CASE
                            WHEN `profileId` IS NOT NULL THEN `profileId`
                            WHEN `householdId` IS NOT NULL THEN (
                                SELECT `profileId` FROM `household_members`
                                WHERE `household_members`.`householdId` = `categories`.`householdId`
                                ORDER BY CASE `role` WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END LIMIT 1
                            )
                            ELSE NULL
                        END AS `profileId`,
                        `isSystemCategory`, `isArchived`, `createdAtEpochMs`
                    FROM `categories`
                """.trimIndent())
                db.execSQL("DROP TABLE `categories`")

                db.execSQL("""
                    CREATE TABLE `accounts_v6_tmp` AS
                    SELECT
                        `id`, `profileId`, `name`, `type`, `currencyCode`,
                        `initialBalanceMinorUnits`, `currentBalanceMinorUnits`, `isArchived`,
                        `createdAtEpochMs`, `openingBalanceDateEpochMs`, `description`, `iconIdentifier`, `colorIdentifier`
                    FROM `accounts`
                """.trimIndent())
                db.execSQL("DROP TABLE `accounts`")

                // 3. Drop household tables
                db.execSQL("DROP TABLE IF EXISTS `household_members`")
                db.execSQL("DROP TABLE IF EXISTS `households`")

                // 4. Recreate clean Room v7 tables without household columns/FKs and restore all rows
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `accounts` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `initialBalanceMinorUnits` INTEGER NOT NULL,
                        `currentBalanceMinorUnits` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `openingBalanceDateEpochMs` INTEGER NOT NULL,
                        `description` TEXT,
                        `iconIdentifier` TEXT,
                        `colorIdentifier` TEXT,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_profileId` ON `accounts` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_currencyCode` ON `accounts` (`currencyCode`)")
                db.execSQL("INSERT INTO `accounts` SELECT * FROM `accounts_v6_tmp`")
                db.execSQL("DROP TABLE `accounts_v6_tmp`")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `iconIdentifier` TEXT NOT NULL,
                        `colorIdentifier` TEXT NOT NULL,
                        `parentCategoryId` TEXT,
                        `profileId` TEXT,
                        `isSystemCategory` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`parentCategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentCategoryId` ON `categories` (`parentCategoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_profileId` ON `categories` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_transactionType` ON `categories` (`transactionType`)")
                db.execSQL("INSERT INTO `categories` SELECT * FROM `categories_v6_tmp`")
                db.execSQL("DROP TABLE `categories_v6_tmp`")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `budgets` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `period` TEXT NOT NULL,
                        `startDateEpochMs` INTEGER NOT NULL,
                        `endDateEpochMs` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `allocatedAmountMinorUnits` INTEGER NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_currencyCode` ON `budgets` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_profileId` ON `budgets` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_startDateEpochMs` ON `budgets` (`startDateEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_endDateEpochMs` ON `budgets` (`endDateEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_isArchived` ON `budgets` (`isArchived`)")
                db.execSQL("INSERT INTO `budgets` SELECT * FROM `budgets_v6_tmp`")
                db.execSQL("DROP TABLE `budgets_v6_tmp`")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `transactionStatus` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `sourceAccountId` TEXT NOT NULL,
                        `destinationAccountId` TEXT,
                        `categoryId` TEXT,
                        `profileId` TEXT,
                        `description` TEXT NOT NULL,
                        `notes` TEXT,
                        `transactionDateEpochMs` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `originalTransactionId` TEXT,
                        `reversalTransactionId` TEXT,
                        `exchangeRate` TEXT,
                        `exchangeRateReferenceId` TEXT,
                        `destinationAmountMinorUnits` INTEGER,
                        `destinationCurrencyCode` TEXT,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`sourceAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`originalTransactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_sourceAccountId` ON `transactions` (`sourceAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_destinationAccountId` ON `transactions` (`destinationAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_currencyCode` ON `transactions` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_profileId` ON `transactions` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_originalTransactionId` ON `transactions` (`originalTransactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_destinationCurrencyCode` ON `transactions` (`destinationCurrencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transactionDateEpochMs` ON `transactions` (`transactionDateEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transactionType` ON `transactions` (`transactionType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transactionStatus` ON `transactions` (`transactionStatus`)")
                db.execSQL("INSERT INTO `transactions` SELECT * FROM `transactions_v6_tmp`")
                db.execSQL("DROP TABLE `transactions_v6_tmp`")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `ledger_entries` (
                        `id` TEXT NOT NULL,
                        `transactionId` TEXT NOT NULL,
                        `accountId` TEXT NOT NULL,
                        `signedMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_transactionId` ON `ledger_entries` (`transactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_accountId` ON `ledger_entries` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_currencyCode` ON `ledger_entries` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_timestampEpochMs` ON `ledger_entries` (`timestampEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_accountId_timestampEpochMs` ON `ledger_entries` (`accountId`, `timestampEpochMs`)")
                db.execSQL("INSERT INTO `ledger_entries` SELECT * FROM `ledger_entries_v6_tmp`")
                db.execSQL("DROP TABLE `ledger_entries_v6_tmp`")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `budget_category_allocations` (
                        `id` TEXT NOT NULL,
                        `budgetId` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `allocatedAmountMinorUnits` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`budgetId`) REFERENCES `budgets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_category_allocations_budgetId` ON `budget_category_allocations` (`budgetId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_category_allocations_categoryId` ON `budget_category_allocations` (`categoryId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_budget_category_allocations_budgetId_categoryId` ON `budget_category_allocations` (`budgetId`, `categoryId`)")
                db.execSQL("INSERT INTO `budget_category_allocations` SELECT * FROM `budget_allocations_v6_tmp`")
                db.execSQL("DROP TABLE `budget_allocations_v6_tmp`")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""
                    UPDATE `categories`
                    SET `sortOrder` = (
                        SELECT COUNT(*) FROM `categories` AS sibling
                        WHERE sibling.`profileId` IS `categories`.`profileId`
                          AND sibling.`transactionType` = `categories`.`transactionType`
                          AND sibling.`parentCategoryId` IS `categories`.`parentCategoryId`
                          AND (
                              sibling.`name` COLLATE NOCASE < `categories`.`name` COLLATE NOCASE
                              OR (sibling.`name` COLLATE NOCASE = `categories`.`name` COLLATE NOCASE
                                  AND sibling.`id` < `categories`.`id`)
                          )
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""
                    UPDATE `accounts`
                    SET `sortOrder` = (
                        SELECT COUNT(*) FROM `accounts` AS sibling
                        WHERE sibling.`profileId` = `accounts`.`profileId`
                          AND sibling.`isArchived` = `accounts`.`isArchived`
                          AND (sibling.`name` COLLATE NOCASE < `accounts`.`name` COLLATE NOCASE
                              OR (sibling.`name` COLLATE NOCASE = `accounts`.`name` COLLATE NOCASE
                                  AND sibling.`id` < `accounts`.`id`))
                    )
                """.trimIndent())

                val categoryOrder = mutableMapOf<com.walletq.core.model.TransactionType, Int>()
                Category.DEFAULT_CATEGORIES.forEach { category ->
                    val sortOrder = categoryOrder.getOrDefault(category.transactionType, 0)
                    categoryOrder[category.transactionType] = sortOrder + 1
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO `categories` (
                            `id`, `name`, `transactionType`, `iconIdentifier`, `colorIdentifier`,
                            `parentCategoryId`, `profileId`, `isSystemCategory`, `isArchived`,
                            `createdAtEpochMs`, `sortOrder`
                        ) VALUES (?, ?, ?, ?, ?, NULL, NULL, 1, 0, ?, ?)
                        """.trimIndent(),
                        arrayOf(category.id, category.name, category.transactionType.name,
                            category.iconIdentifier, category.colorIdentifier, System.currentTimeMillis(), sortOrder)
                    )
                }

                // Make the existing starter categories profile-owned so every profile
                // gets an editable copy, including profiles that predate this version.
                db.execSQL("""
                    INSERT OR IGNORE INTO `categories` (
                        `id`, `name`, `transactionType`, `iconIdentifier`, `colorIdentifier`,
                        `parentCategoryId`, `profileId`, `isSystemCategory`, `isArchived`,
                        `createdAtEpochMs`, `sortOrder`
                    )
                    SELECT
                        'starter-' || profile.`id` || '-' || starter.`id`,
                        starter.`name`, starter.`transactionType`, starter.`iconIdentifier`,
                        starter.`colorIdentifier`,
                        CASE WHEN starter.`parentCategoryId` IS NULL THEN NULL
                             ELSE 'starter-' || profile.`id` || '-' || starter.`parentCategoryId` END,
                        profile.`id`, 0, starter.`isArchived`, starter.`createdAtEpochMs`, starter.`sortOrder`
                    FROM `profiles` AS profile
                    CROSS JOIN `categories` AS starter
                    WHERE starter.`isSystemCategory` = 1
                """.trimIndent())

                // Remap existing transactions, budget allocations, and custom parent links
                // from shared system starter IDs to each profile's editable starter copy.
                db.execSQL("""
                    UPDATE `transactions`
                    SET `categoryId` = 'starter-' || `profileId` || '-' || `categoryId`
                    WHERE `profileId` IS NOT NULL
                      AND `categoryId` IN (SELECT `id` FROM `categories` WHERE `isSystemCategory` = 1)
                """.trimIndent())

                db.execSQL("""
                    UPDATE `budget_category_allocations`
                    SET `categoryId` = 'starter-' || (
                        SELECT `profileId` FROM `budgets` WHERE `budgets`.`id` = `budget_category_allocations`.`budgetId`
                    ) || '-' || `categoryId`
                    WHERE `categoryId` IN (SELECT `id` FROM `categories` WHERE `isSystemCategory` = 1)
                      AND EXISTS (
                          SELECT 1 FROM `budgets` WHERE `budgets`.`id` = `budget_category_allocations`.`budgetId`
                      )
                """.trimIndent())

                db.execSQL("""
                    UPDATE `categories`
                    SET `parentCategoryId` = 'starter-' || `profileId` || '-' || `parentCategoryId`
                    WHERE `isSystemCategory` = 0
                      AND `profileId` IS NOT NULL
                      AND `parentCategoryId` IN (SELECT `id` FROM `categories` WHERE `isSystemCategory` = 1)
                """.trimIndent())
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transaction_tags` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `normalizedName` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `archivedAtEpochMs` INTEGER,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_tags_profileId` ON `transaction_tags` (`profileId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transaction_tags_profileId_normalizedName` ON `transaction_tags` (`profileId`, `normalizedName`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transaction_tag_cross_refs` (
                        `transactionId` TEXT NOT NULL,
                        `tagId` TEXT NOT NULL,
                        PRIMARY KEY(`transactionId`, `tagId`),
                        FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`tagId`) REFERENCES `transaction_tags`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_tag_cross_refs_transactionId` ON `transaction_tag_cross_refs` (`transactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_tag_cross_refs_tagId` ON `transaction_tag_cross_refs` (`tagId`)")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `planned_payments` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `sourceAccountId` TEXT NOT NULL,
                        `destinationAccountId` TEXT,
                        `categoryId` TEXT,
                        `destinationAmountMinorUnits` INTEGER,
                        `destinationCurrencyCode` TEXT,
                        `exchangeRate` TEXT,
                        `description` TEXT NOT NULL,
                        `notes` TEXT,
                        `isRecurring` INTEGER NOT NULL,
                        `startLocalDate` TEXT NOT NULL,
                        `endLocalDate` TEXT,
                        `recurrenceFrequency` TEXT,
                        `recurrenceInterval` INTEGER NOT NULL,
                        `anchorDayOfMonth` INTEGER,
                        `nextDueLocalDate` TEXT,
                        `reminderEnabled` INTEGER NOT NULL,
                        `reminderDaysBefore` INTEGER NOT NULL,
                        `remindWhenOverdue` INTEGER NOT NULL,
                        `scheduleStatus` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`sourceAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_profileId` ON `planned_payments` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_currencyCode` ON `planned_payments` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_sourceAccountId` ON `planned_payments` (`sourceAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_destinationAccountId` ON `planned_payments` (`destinationAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_categoryId` ON `planned_payments` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_destinationCurrencyCode` ON `planned_payments` (`destinationCurrencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_scheduleStatus` ON `planned_payments` (`scheduleStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payments_nextDueLocalDate` ON `planned_payments` (`nextDueLocalDate`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `planned_payment_occurrences` (
                        `id` TEXT NOT NULL,
                        `plannedPaymentId` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `sequenceNumber` INTEGER NOT NULL,
                        `dueLocalDate` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `sourceAccountId` TEXT NOT NULL,
                        `destinationAccountId` TEXT,
                        `categoryId` TEXT,
                        `destinationAmountMinorUnits` INTEGER,
                        `destinationCurrencyCode` TEXT,
                        `exchangeRate` TEXT,
                        `description` TEXT NOT NULL,
                        `notes` TEXT,
                        `status` TEXT NOT NULL,
                        `linkedTransactionId` TEXT,
                        `paidAtEpochMs` INTEGER,
                        `skippedAtEpochMs` INTEGER,
                        `cancelledAtEpochMs` INTEGER,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`plannedPaymentId`) REFERENCES `planned_payments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`sourceAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`destinationCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`linkedTransactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_planned_payment_occurrences_plannedPaymentId_sequenceNumber` ON `planned_payment_occurrences` (`plannedPaymentId`, `sequenceNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_profileId` ON `planned_payment_occurrences` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_currencyCode` ON `planned_payment_occurrences` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_sourceAccountId` ON `planned_payment_occurrences` (`sourceAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_destinationAccountId` ON `planned_payment_occurrences` (`destinationAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_categoryId` ON `planned_payment_occurrences` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_destinationCurrencyCode` ON `planned_payment_occurrences` (`destinationCurrencyCode`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_planned_payment_occurrences_linkedTransactionId` ON `planned_payment_occurrences` (`linkedTransactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_status` ON `planned_payment_occurrences` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_planned_payment_occurrences_dueLocalDate` ON `planned_payment_occurrences` (`dueLocalDate`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `savings_goals` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `targetAmountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `targetLocalDate` TEXT,
                        `description` TEXT,
                        `linkedAccountId` TEXT,
                        `status` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`linkedAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_profileId` ON `savings_goals` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_currencyCode` ON `savings_goals` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_linkedAccountId` ON `savings_goals` (`linkedAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_status` ON `savings_goals` (`status`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `savings_goal_entries` (
                        `id` TEXT NOT NULL,
                        `goalId` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `amountMinorUnits` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `sourceAmountMinorUnits` INTEGER,
                        `sourceCurrencyCode` TEXT,
                        `appliedExchangeRate` TEXT,
                        `entryDateEpochMs` INTEGER NOT NULL,
                        `description` TEXT,
                        `notes` TEXT,
                        `linkedAccountId` TEXT,
                        `linkedTransactionId` TEXT,
                        `isReversed` INTEGER NOT NULL,
                        `reversalOfEntryId` TEXT,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`goalId`) REFERENCES `savings_goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`sourceCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`linkedAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`linkedTransactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_goalId` ON `savings_goal_entries` (`goalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_profileId` ON `savings_goal_entries` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_currencyCode` ON `savings_goal_entries` (`currencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_sourceCurrencyCode` ON `savings_goal_entries` (`sourceCurrencyCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_linkedAccountId` ON `savings_goal_entries` (`linkedAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_linkedTransactionId` ON `savings_goal_entries` (`linkedTransactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goal_entries_entryDateEpochMs` ON `savings_goal_entries` (`entryDateEpochMs`)")
            }
        }
    }
}
