package com.walletq.core.database

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.walletq.core.model.Category
import com.walletq.core.model.Currency

/**
 * Room database callback ensuring SQLite foreign keys are enforced
 * and pre-populating required default entities synchronously inside the creation transaction.
 */
class DatabaseCallback : RoomDatabase.Callback() {

    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        // Strictly enforce SQLite Foreign Key constraints
        db.execSQL("PRAGMA foreign_keys = ON;")
    }

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        // Atomic synchronous pre-population within the creation transaction
        Currency.SUPPORTED_CURRENCIES.forEach { currency ->
            val isDefault = if (currency.code == Currency.DEFAULT_REPORTING_CURRENCY.code) 1 else 0
            db.execSQL(
                "INSERT OR IGNORE INTO currencies (code, displayName, symbol, decimalPlaces, isDefaultReporting) VALUES (?, ?, ?, ?, ?)",
                arrayOf(currency.code, currency.displayName, currency.symbol, currency.decimalPlaces, isDefault)
            )
        }

        val now = System.currentTimeMillis()
        // Fresh installations intentionally start with 0 profiles so explicit
        // first-launch onboarding creates the user's chosen profile.

        // Pre-populate default system categories idempotently
        val categoryOrder = mutableMapOf<com.walletq.core.model.TransactionType, Int>()
        Category.DEFAULT_CATEGORIES.forEach { category ->
            val sortOrder = categoryOrder.getOrDefault(category.transactionType, 0)
            categoryOrder[category.transactionType] = sortOrder + 1
            db.execSQL(
                """
                INSERT OR IGNORE INTO categories (
                    id, name, transactionType, iconIdentifier, colorIdentifier,
                    parentCategoryId, profileId, isSystemCategory, isArchived, createdAtEpochMs, sortOrder
                ) VALUES (?, ?, ?, ?, ?, NULL, NULL, 1, 0, ?, ?)
                """.trimIndent(),
                arrayOf(
                    category.id,
                    category.name,
                    category.transactionType.name,
                    category.iconIdentifier,
                    category.colorIdentifier,
                    now,
                    sortOrder
                )
            )
        }
    }
}
