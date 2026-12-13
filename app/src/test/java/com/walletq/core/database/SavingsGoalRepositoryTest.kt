package com.walletq.core.database

import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.SavingsGoalDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.SavingsGoalEntity
import com.walletq.core.database.entity.SavingsGoalEntryEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.repository.SavingsGoalRepositoryImpl
import com.walletq.core.model.AccountType
import com.walletq.core.model.ProfileType
import com.walletq.core.model.SavingsGoalEngine
import com.walletq.core.model.SavingsGoalEntryType
import com.walletq.core.model.SavingsGoalStatus
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class SavingsGoalRepositoryTest {

    private class FakeSavingsGoalDao : SavingsGoalDao {
        val goals = linkedMapOf<String, SavingsGoalEntity>()
        val entries = linkedMapOf<String, SavingsGoalEntryEntity>()

        override suspend fun insertGoal(goal: SavingsGoalEntity) { goals[goal.id] = goal }
        override suspend fun updateGoal(goal: SavingsGoalEntity) { goals[goal.id] = goal }
        override suspend fun deleteGoalById(goalId: String) { goals.remove(goalId) }
        override suspend fun getGoalById(id: String) = goals[id]
        override fun observeGoalsForProfile(profileId: String) = flowOf(goals.values.filter { it.profileId == profileId })
        override suspend fun insertEntry(entry: SavingsGoalEntryEntity) { entries[entry.id] = entry }
        override suspend fun updateEntry(entry: SavingsGoalEntryEntity) { entries[entry.id] = entry }
        override suspend fun getEntryById(id: String) = entries[id]
        override fun observeEntriesForGoal(goalId: String) = flowOf(entries.values.filter { it.goalId == goalId })
        override fun observeEntriesForProfile(profileId: String) = flowOf(entries.values.filter { it.profileId == profileId })
        override suspend fun getEntriesForGoalOnce(goalId: String) = entries.values.filter { it.goalId == goalId }
        override suspend fun getEntryByLinkedTransactionId(transactionId: String) =
            entries.values.firstOrNull { it.linkedTransactionId == transactionId }
    }

    private lateinit var goalDao: FakeSavingsGoalDao
    private lateinit var repo: SavingsGoalRepositoryImpl
    private val accounts = linkedMapOf<String, AccountEntity>()
    private val txs = linkedMapOf<String, TransactionEntity>()
    private val ledger = mutableListOf<LedgerEntryEntity>()
    private val profiles = linkedMapOf<String, ProfileEntity>()

    @Before
    fun setUp() {
        goalDao = FakeSavingsGoalDao()
        profiles["p1"] = ProfileEntity("p1", "Personal", ProfileType.PERSONAL, true, 100L)
        profiles["p2"] = ProfileEntity("p2", "Business", ProfileType.BUSINESS, false, 100L)
        accounts["a1"] = AccountEntity("a1", "p1", "Checking", AccountType.BANK, "INR", 10_000L, 10_000L, false, 100L)
        accounts["a2"] = AccountEntity("a2", "p1", "Savings", AccountType.SAVINGS, "INR", 5_000L, 5_000L, false, 100L)
        accounts["a-usd"] = AccountEntity("a-usd", "p1", "USD", AccountType.BANK, "USD", 1_000L, 1_000L, false, 100L)

        val currDao = object : CurrencyDao {
            override suspend fun insert(currency: CurrencyEntity) {}
            override suspend fun insertAll(currencies: List<CurrencyEntity>) {}
            override suspend fun getByCode(code: String) = CurrencyEntity(code, code, code, 2, code == "INR")
            override fun getAllCurrenciesFlow() = flowOf(emptyList<CurrencyEntity>())
            override fun getDefaultReportingCurrencyFlow() = flowOf(CurrencyEntity("INR", "INR", "₹", 2, true))
        }
        val accountDao = object : AccountDao {
            override suspend fun insert(account: AccountEntity) { accounts[account.id] = account }
            override suspend fun update(account: AccountEntity) { accounts[account.id] = account }
            override suspend fun delete(account: AccountEntity) {}
            override suspend fun getById(id: String) = accounts[id]
            override fun getAccountsByProfileFlow(profileId: String) = flowOf(emptyList<AccountEntity>())
            override fun getAllActiveAccountsFlow() = flowOf(emptyList<AccountEntity>())
            override fun observeAllAccountsFlow() = flowOf(emptyList<AccountEntity>())
            override fun observeAccountByIdFlow(id: String) = flowOf(null)
            override suspend fun findByNameInProfile(profileId: String, name: String) = null
            override suspend fun getCount() = accounts.size
            override suspend fun getMaxSortOrder(profileId: String) = 0
            override suspend fun setSortOrder(id: String, sortOrder: Int) {}
            override suspend fun updateCurrentBalance(id: String, balance: Long) {
                accounts[id] = requireNotNull(accounts[id]).copy(currentBalanceMinorUnits = balance)
            }
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
        }
        val txDao = object : TransactionDao {
            override suspend fun insert(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun insertAll(transactions: List<TransactionEntity>) {}
            override suspend fun update(transaction: TransactionEntity) {}
            override suspend fun delete(transaction: TransactionEntity) {}
            override suspend fun getById(id: String) = txs[id]
            override suspend fun getChildrenOf(originalId: String) = emptyList<TransactionEntity>()
            override fun getTransactionFlow(id: String) = flowOf(txs[id])
            override fun observeAll() = flowOf(emptyList<TransactionEntity>())
            override fun observeByAccount(accountId: String) = flowOf(emptyList<TransactionEntity>())
            override fun observeByProfile(profileId: String) = flowOf(emptyList<TransactionEntity>())
            override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long) = flowOf(emptyList<TransactionEntity>())
            override fun observeByType(type: TransactionType) = flowOf(emptyList<TransactionEntity>())
            override fun search(query: String) = flowOf(emptyList<TransactionEntity>())
            override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {}
            override suspend fun countTransactionsUsingCategory(categoryId: String) = 0
            override suspend fun countTransactionsForAccount(accountId: String) = 0
            override suspend fun getCount() = txs.size
        }
        val ledgerDao = object : LedgerDao {
            override suspend fun insert(entry: LedgerEntryEntity) { ledger.add(entry) }
            override suspend fun insertAll(entries: List<LedgerEntryEntity>) { ledger.addAll(entries) }
            override fun observeAccountLedger(accountId: String) = flowOf(emptyList<LedgerEntryEntity>())
            override suspend fun getEntriesForAccount(accountId: String) = emptyList<LedgerEntryEntity>()
            override suspend fun getEntriesForTransaction(transactionId: String) = emptyList<LedgerEntryEntity>()
            override suspend fun deleteEntriesForTransaction(transactionId: String) {}
            override fun observeEntriesForTransaction(transactionId: String) = flowOf(emptyList<LedgerEntryEntity>())
            override suspend fun calculateAccountBalanceDelta(accountId: String) =
                ledger.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }
            override suspend fun calculateBalanceDeltaAtTimestamp(accountId: String, timestampEpochMs: Long) = 0L
            override fun observeAccountBalanceDelta(accountId: String) = flowOf(0L)
            override suspend fun getCount() = ledger.size
        }
        val profileDao = object : ProfileDao {
            override suspend fun insert(profile: ProfileEntity) {}
            override suspend fun update(profile: ProfileEntity) {}
            override suspend fun delete(profile: ProfileEntity) {}
            override suspend fun getById(id: String) = profiles[id]
            override fun getAllProfilesFlow() = flowOf(profiles.values.toList())
            override fun getDefaultProfileFlow() = flowOf(profiles["p1"])
            override fun observeByIdFlow(id: String) = flowOf(profiles[id])
            override suspend fun clearDefaultFlags() {}
            override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {}
            override suspend fun getCount() = profiles.size
        }

        repo = SavingsGoalRepositoryImpl(
            savingsGoalDao = goalDao,
            profileDao = profileDao,
            currencyDao = currDao,
            accountDao = accountDao,
            transactionDao = txDao,
            ledgerDao = ledgerDao,
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            }
        )
    }

    @Test
    fun goalLifecycle_contributionsWithdrawalsTargetChangesAndPauseArchive() = runTest {
        // Currency mismatch on linked account rejected
        assertTrue(repo.createGoal("p1", "Emergency", 10_000L, "INR", linkedAccountId = "a-usd").isFailure)

        val goal = repo.createGoal("p1", "Emergency", 10_000L, "INR", linkedAccountId = "a2").getOrThrow()

        // Earmark contribution does NOT change account balance
        repo.recordEntry(goal.id, "p1", SavingsGoalEntryType.CONTRIBUTION, 6_000L, 100L).getOrThrow()
        assertEquals(5_000L, accounts["a2"]?.currentBalanceMinorUnits)

        // Second earmark reaches target -> COMPLETED
        repo.recordEntry(goal.id, "p1", SavingsGoalEntryType.CONTRIBUTION, 4_000L, 200L).getOrThrow()
        assertEquals(SavingsGoalStatus.COMPLETED, goalDao.getGoalById(goal.id)?.status)

        // Withdrawal from completed goal is allowed and reopens to ACTIVE
        repo.recordEntry(goal.id, "p1", SavingsGoalEntryType.WITHDRAWAL, 2_000L, 300L).getOrThrow()
        assertEquals(SavingsGoalStatus.ACTIVE, goalDao.getGoalById(goal.id)?.status)

        // Over-withdrawal rejected
        assertTrue(repo.recordEntry(goal.id, "p1", SavingsGoalEntryType.WITHDRAWAL, 9_000L, 400L).isFailure)

        // Target change below current saved (8,000) -> COMPLETED
        repo.updateGoal(goal.id, "p1", "Emergency", 7_500L).getOrThrow()
        assertEquals(SavingsGoalStatus.COMPLETED, goalDao.getGoalById(goal.id)?.status)

        // Pause & Archive preserve history
        repo.pauseGoal(goal.id, "p1").getOrThrow()
        assertTrue(repo.recordEntry(goal.id, "p1", SavingsGoalEntryType.CONTRIBUTION, 500L, 500L).isFailure)
        repo.archiveGoal(goal.id, "p1").getOrThrow()
        assertEquals(3, goalDao.getEntriesForGoalOnce(goal.id).size)

        // Unarchive restores derived status (COMPLETED)
        repo.unarchiveGoal(goal.id, "p1").getOrThrow()
        assertEquals(SavingsGoalStatus.COMPLETED, goalDao.getGoalById(goal.id)?.status)
    }

    @Test
    fun transferAndLinkedTransactionModes_preserveLedgerAndPreventDoubleLink() = runTest {
        val goal = repo.createGoal("p1", "Vacation", 20_000L, "INR").getOrThrow()

        // Create actual double-entry transfer
        val entry = repo.recordEntry(
            goalId = goal.id,
            profileId = "p1",
            entryType = SavingsGoalEntryType.CONTRIBUTION,
            amountMinorUnits = 3_000L,
            entryDateEpochMs = 100L,
            createTransferFromAccountId = "a1",
            createTransferToAccountId = "a2"
        ).getOrThrow()

        assertEquals(7_000L, accounts["a1"]?.currentBalanceMinorUnits)
        assertEquals(8_000L, accounts["a2"]?.currentBalanceMinorUnits)
        assertEquals(1, txs.size)

        // Linking same transaction again is blocked
        assertTrue(
            repo.recordEntry(
                goalId = goal.id,
                profileId = "p1",
                entryType = SavingsGoalEntryType.CONTRIBUTION,
                amountMinorUnits = 3_000L,
                entryDateEpochMs = 200L,
                linkedTransactionId = entry.linkedTransactionId
            ).isFailure
        )

        // Reversing entry updates progress back to 0
        repo.reverseEntry(entry.id, "p1").getOrThrow()
        val progress = SavingsGoalEngine.calculateProgress(
            goalDao.getGoalById(goal.id)!!.let {
                com.walletq.core.model.SavingsGoal(it.id, it.profileId, it.name, com.walletq.core.model.Money(it.targetAmountMinorUnits, com.walletq.core.model.Currency.INR), status = it.status, createdAtEpochMs = it.createdAtEpochMs, updatedAtEpochMs = it.updatedAtEpochMs)
            },
            goalDao.getEntriesForGoalOnce(goal.id).map {
                com.walletq.core.model.SavingsGoalEntry(it.id, it.goalId, it.profileId, it.entryType, com.walletq.core.model.Money(it.amountMinorUnits, com.walletq.core.model.Currency.INR), entryDateEpochMs = it.entryDateEpochMs, isReversed = it.isReversed, createdAtEpochMs = it.createdAtEpochMs, updatedAtEpochMs = it.updatedAtEpochMs)
            }
        )
        assertEquals(0L, progress.currentSavedMinorUnits)
        assertEquals(BigDecimal("0.00"), progress.rawPercentage)
    }
}
