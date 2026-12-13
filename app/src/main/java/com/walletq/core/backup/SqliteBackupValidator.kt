package com.walletq.core.backup

import android.database.sqlite.SQLiteDatabase
import com.walletq.core.model.Currency
import java.io.File

data class ValidatedDatabaseSummary(
    val profileIds: Set<String>,
    val defaultProfileId: String?,
    val profileCount: Int,
    val accountCount: Int,
    val transactionCount: Int,
    val budgetCount: Int
)

/**
 * Validates staged candidate SQLite databases and portable preferences
 * before any live database or DataStore replacement begins.
 */
object SqliteBackupValidator {

    val BASE_REQUIRED_TABLES = setOf(
        "profiles",
        "currencies",
        "exchange_rates",
        "categories",
        "accounts",
        "transactions",
        "ledger_entries",
        "budgets",
        "budget_category_allocations"
    )

    val V10_REQUIRED_TABLES = BASE_REQUIRED_TABLES + setOf(
        "transaction_tags",
        "transaction_tag_cross_refs"
    )

    val REQUIRED_TABLES = V10_REQUIRED_TABLES + setOf(
        "planned_payments",
        "planned_payment_occurrences",
        "savings_goals",
        "savings_goal_entries"
    )

    fun validateCandidateDatabase(dbFile: File): ValidatedDatabaseSummary {
        require(dbFile.exists() && dbFile.isFile && dbFile.length() > 0L) {
            "Candidate database file is missing or empty."
        }
        SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.rawQuery("PRAGMA integrity_check", null).use { c ->
                require(c.moveToFirst() && c.getString(0).equals("ok", ignoreCase = true)) {
                    "Database integrity check failed."
                }
            }
            var userVersion = 0
            db.rawQuery("PRAGMA user_version", null).use { c ->
                require(c.moveToFirst()) {
                    "Unable to read database schema version."
                }
                userVersion = c.getInt(0)
                require(BackupCryptoEngine.isSupportedSchemaVersion(userVersion)) {
                    "Unsupported database schema version (supported ${BackupCryptoEngine.MIN_SUPPORTED_SCHEMA_VERSION}..${BackupCryptoEngine.SCHEMA_VERSION})."
                }
            }
            db.rawQuery("PRAGMA foreign_key_check", null).use { c ->
                require(c.count == 0) {
                    "Database contains foreign key integrity violations (${c.count})."
                }
            }

            val existingTables = mutableSetOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table'",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    existingTables.add(c.getString(0))
                }
            }
            val expectedTables = when {
                userVersion >= 11 -> REQUIRED_TABLES
                userVersion == 10 -> V10_REQUIRED_TABLES
                else -> BASE_REQUIRED_TABLES
            }
            val missingTables = expectedTables - existingTables
            require(missingTables.isEmpty()) {
                "Database is missing required tables: ${missingTables.joinToString()}."
            }

            val profileIds = linkedSetOf<String>()
            var defaultProfileId: String? = null
            db.rawQuery("SELECT id, isDefault FROM profiles ORDER BY createdAtEpochMs ASC", null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val isDef = c.getInt(1) != 0
                    if (id.isNotBlank()) {
                        profileIds.add(id)
                        if (isDef && defaultProfileId == null) {
                            defaultProfileId = id
                        }
                    }
                }
            }
            require(profileIds.isNotEmpty()) {
                "Backup database contains no profiles."
            }

            val accountCount = queryCount(db, "SELECT COUNT(*) FROM accounts")
            val transactionCount = queryCount(db, "SELECT COUNT(*) FROM transactions")
            val budgetCount = queryCount(db, "SELECT COUNT(*) FROM budgets")

            return ValidatedDatabaseSummary(
                profileIds = profileIds,
                defaultProfileId = defaultProfileId,
                profileCount = profileIds.size,
                accountCount = accountCount,
                transactionCount = transactionCount,
                budgetCount = budgetCount
            )
        }
    }

    fun resolveAndValidateActiveProfile(
        prefs: PortablePreferencesDto,
        dbSummary: ValidatedDatabaseSummary
    ): String {
        require(Currency.SUPPORTED_CURRENCIES.any { it.code.equals(prefs.defaultCurrencyCode, ignoreCase = true) }) {
            "Backup default currency '${prefs.defaultCurrencyCode}' is not supported."
        }
        val activeId = prefs.activeProfileId
        return if (activeId != null) {
            require(activeId in dbSummary.profileIds) {
                "Backup preferences reference unknown active profile '$activeId'."
            }
            activeId
        } else {
            dbSummary.defaultProfileId ?: dbSummary.profileIds.first()
        }
    }

    private fun queryCount(db: SQLiteDatabase, sql: String): Int {
        db.rawQuery(sql, null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }
}
