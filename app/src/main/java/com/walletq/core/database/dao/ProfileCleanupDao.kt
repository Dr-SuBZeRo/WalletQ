package com.walletq.core.database.dao

import androidx.room.Dao
import androidx.room.Query

/**
 * Scoped cleanup DAO for removing all records belonging to a specific profile
 * in foreign-key-safe order without affecting any other profile.
 */
@Dao
interface ProfileCleanupDao {

    @Query("DELETE FROM ledger_entries WHERE accountId IN (SELECT id FROM accounts WHERE profileId = :profileId)")
    suspend fun deleteLedgerEntriesForProfile(profileId: String)

    @Query("""
        UPDATE transactions
        SET originalTransactionId = NULL, reversalTransactionId = NULL
        WHERE profileId = :profileId
           OR sourceAccountId IN (SELECT id FROM accounts WHERE profileId = :profileId)
           OR destinationAccountId IN (SELECT id FROM accounts WHERE profileId = :profileId)
    """)
    suspend fun clearTransactionAuditLinksForProfile(profileId: String)

    @Query("""
        DELETE FROM transactions
        WHERE profileId = :profileId
           OR sourceAccountId IN (SELECT id FROM accounts WHERE profileId = :profileId)
           OR destinationAccountId IN (SELECT id FROM accounts WHERE profileId = :profileId)
    """)
    suspend fun deleteTransactionsForProfile(profileId: String)

    @Query("DELETE FROM budgets WHERE profileId = :profileId")
    suspend fun deleteBudgetsForProfile(profileId: String)

    @Query("DELETE FROM accounts WHERE profileId = :profileId")
    suspend fun deleteAccountsForProfile(profileId: String)

    @Query("""
        UPDATE categories
        SET parentCategoryId = NULL
        WHERE profileId = :profileId
           OR parentCategoryId IN (
               SELECT id FROM categories
               WHERE profileId = :profileId AND isSystemCategory = 0
           )
    """)
    suspend fun clearParentCategoriesForProfile(profileId: String)

    @Query("DELETE FROM categories WHERE profileId = :profileId AND isSystemCategory = 0")
    suspend fun deleteCustomCategoriesForProfile(profileId: String)
}
