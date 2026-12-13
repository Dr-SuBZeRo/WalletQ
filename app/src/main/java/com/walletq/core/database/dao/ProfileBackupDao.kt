package com.walletq.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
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

/**
 * Dedicated DAO for single-profile backup export and transactional Merge/Override/Rename import
 * without altering Room schema v7 or existing repository DAOs.
 */
@Dao
interface ProfileBackupDao {

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun getProfileById(id: String): ProfileEntity?

    @Query("SELECT * FROM profiles ORDER BY isDefault DESC, name ASC")
    suspend fun getAllProfilesOnce(): List<ProfileEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProfile(profile: ProfileEntity)

    @Update
    suspend fun updateProfile(profile: ProfileEntity)

    @Query("SELECT * FROM accounts WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC")
    suspend fun getAccountsByProfileOnce(profileId: String): List<AccountEntity>

    @Query("SELECT * FROM accounts")
    suspend fun getAllAccountsOnce(): List<AccountEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccount(account: AccountEntity)

    @Query("UPDATE accounts SET currentBalanceMinorUnits = :balance WHERE id = :id")
    suspend fun updateAccountCurrentBalance(id: String, balance: Long)

    @Query("SELECT * FROM categories WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC")
    suspend fun getCustomCategoriesForProfileOnce(profileId: String): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE isSystemCategory = 1 ORDER BY name ASC")
    suspend fun getSystemCategoriesOnce(): List<CategoryEntity>

    @Query("SELECT * FROM categories")
    suspend fun getAllCategoriesOnce(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: CategoryEntity)

    @Query("SELECT * FROM currencies ORDER BY isDefaultReporting DESC, code ASC")
    suspend fun getAllCurrenciesOnce(): List<CurrencyEntity>

    @Query("SELECT * FROM exchange_rates ORDER BY timestampEpochMs DESC")
    suspend fun getAllRatesOnce(): List<ExchangeRateEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRates(rates: List<ExchangeRateEntity>)

    @Query("SELECT * FROM transactions WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC")
    suspend fun getTransactionsByProfileOnce(profileId: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions")
    suspend fun getAllTransactionsOnce(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Query("SELECT l.* FROM ledger_entries l INNER JOIN accounts a ON l.accountId = a.id WHERE a.profileId = :profileId ORDER BY l.timestampEpochMs ASC")
    suspend fun getLedgerEntriesForProfileOnce(profileId: String): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entries")
    suspend fun getAllLedgerEntriesOnce(): List<LedgerEntryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLedgerEntries(entries: List<LedgerEntryEntity>)

    @Query("SELECT COALESCE(SUM(signedMinorUnits), 0) FROM ledger_entries WHERE accountId = :accountId")
    suspend fun calculateAccountBalanceDelta(accountId: String): Long

    @Query("SELECT * FROM budgets WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC")
    suspend fun getBudgetsByProfileOnce(profileId: String): List<BudgetEntity>

    @Query("SELECT * FROM budgets")
    suspend fun getAllBudgetsOnce(): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBudget(budget: BudgetEntity)

    @Query("SELECT bca.* FROM budget_category_allocations bca INNER JOIN budgets b ON bca.budgetId = b.id WHERE b.profileId = :profileId")
    suspend fun getAllocationsForProfileOnce(profileId: String): List<BudgetCategoryAllocationEntity>

    @Query("SELECT * FROM budget_category_allocations")
    suspend fun getAllAllocationsOnce(): List<BudgetCategoryAllocationEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllocations(allocations: List<BudgetCategoryAllocationEntity>)

    @Query("SELECT * FROM transaction_tags WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC, name COLLATE NOCASE ASC")
    suspend fun getTagsForProfileOnce(profileId: String): List<TransactionTagEntity>

    @Query("SELECT * FROM transaction_tags")
    suspend fun getAllTagsOnce(): List<TransactionTagEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTags(tags: List<TransactionTagEntity>)

    @Query("""
        SELECT c.*
        FROM transaction_tag_cross_refs c
        INNER JOIN transaction_tags t ON c.tagId = t.id
        WHERE t.profileId = :profileId
    """)
    suspend fun getTagCrossRefsForProfileOnce(profileId: String): List<TransactionTagCrossRef>

    @Query("SELECT * FROM transaction_tag_cross_refs")
    suspend fun getAllTagCrossRefsOnce(): List<TransactionTagCrossRef>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>)

    @Query("SELECT * FROM planned_payments WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC")
    suspend fun getPlannedPaymentsForProfileOnce(profileId: String): List<PlannedPaymentEntity>

    @Query("SELECT * FROM planned_payments")
    suspend fun getAllPlannedPaymentsOnce(): List<PlannedPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlannedPayments(plans: List<PlannedPaymentEntity>)

    @Query("SELECT * FROM planned_payment_occurrences WHERE profileId = :profileId ORDER BY sequenceNumber ASC")
    suspend fun getPlannedPaymentOccurrencesForProfileOnce(profileId: String): List<PlannedPaymentOccurrenceEntity>

    @Query("SELECT * FROM planned_payment_occurrences")
    suspend fun getAllPlannedPaymentOccurrencesOnce(): List<PlannedPaymentOccurrenceEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlannedPaymentOccurrences(occurrences: List<PlannedPaymentOccurrenceEntity>)

    @Query("SELECT * FROM savings_goals WHERE profileId = :profileId ORDER BY createdAtEpochMs ASC")
    suspend fun getSavingsGoalsForProfileOnce(profileId: String): List<SavingsGoalEntity>

    @Query("SELECT * FROM savings_goals")
    suspend fun getAllSavingsGoalsOnce(): List<SavingsGoalEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSavingsGoals(goals: List<SavingsGoalEntity>)

    @Query("SELECT * FROM savings_goal_entries WHERE profileId = :profileId ORDER BY entryDateEpochMs ASC")
    suspend fun getSavingsGoalEntriesForProfileOnce(profileId: String): List<SavingsGoalEntryEntity>

    @Query("SELECT * FROM savings_goal_entries")
    suspend fun getAllSavingsGoalEntriesOnce(): List<SavingsGoalEntryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSavingsGoalEntries(entries: List<SavingsGoalEntryEntity>)
}
