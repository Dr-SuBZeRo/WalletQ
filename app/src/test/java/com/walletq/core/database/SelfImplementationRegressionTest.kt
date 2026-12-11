package com.walletq.core.database

import com.walletq.core.backup.BackupRestoreCoordinator
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.ProfileCleanupDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.repository.CategoryRepositoryImpl
import com.walletq.core.database.repository.ProfileRepositoryImpl
import com.walletq.core.database.repository.TransactionRepositoryImpl
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.AccountType
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.ProfileType
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.TransferDetails
import com.walletq.core.model.UserPreferences
import com.walletq.feature.activity.MoneyInputParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfImplementationRegressionTest {

    @Test
    fun parseSignedBalance_supportsNegativeZeroPositiveAndRejectsBadScale() {
        val neg = MoneyInputParser.parseSignedBalance("-1500.50", Currency.INR)
        assertTrue(neg is MoneyInputParser.ParseResult.Success)
        assertEquals(-150050L, (neg as MoneyInputParser.ParseResult.Success).value.minorUnits)

        val zero = MoneyInputParser.parseSignedBalance("0.00", Currency.INR)
        assertTrue(zero is MoneyInputParser.ParseResult.Success)
        assertEquals(0L, (zero as MoneyInputParser.ParseResult.Success).value.minorUnits)

        val pos = MoneyInputParser.parseSignedBalance("250.75", Currency.USD)
        assertTrue(pos is MoneyInputParser.ParseResult.Success)
        assertEquals(25075L, (pos as MoneyInputParser.ParseResult.Success).value.minorUnits)

        val badJpy = MoneyInputParser.parseSignedBalance("-100.5", Currency.JPY)
        assertTrue(badJpy is MoneyInputParser.ParseResult.Error)
    }

    @Test
    fun deleteTransaction_removesCorrectionChainAndRecalculatesBalance() = runTest {
        val accounts = MutableStateFlow(
            mapOf(
                "acc-1" to AccountEntity(
                    id = "acc-1", profileId = "prof-1", name = "Main", type = AccountType.BANK,
                    currencyCode = "INR", initialBalanceMinorUnits = 10_000L, currentBalanceMinorUnits = 10_000L,
                    isArchived = false, createdAtEpochMs = 1000L
                )
            )
        )
        val txs = linkedMapOf<String, TransactionEntity>()
        val entries = mutableListOf<LedgerEntryEntity>()
        val txDao = object : TransactionDao {
            override suspend fun insert(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun insertAll(transactions: List<TransactionEntity>) { transactions.forEach { txs[it.id] = it } }
            override suspend fun update(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun getById(id: String): TransactionEntity? = txs[id]
            override suspend fun getChildrenOf(originalId: String): List<TransactionEntity> =
                txs.values.filter { it.originalTransactionId == originalId }
            override suspend fun delete(transaction: TransactionEntity) { txs.remove(transaction.id) }
            override fun getTransactionFlow(id: String): Flow<TransactionEntity?> = flowOf(txs[id])
            override fun observeAll(): Flow<List<TransactionEntity>> = flowOf(txs.values.toList())
            override fun observeByAccount(accountId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByProfile(profileId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByType(type: TransactionType): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun search(query: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {
                txs[id]?.let { txs[id] = it.copy(transactionStatus = status, reversalTransactionId = reversalTransactionId, updatedAtEpochMs = updatedAtEpochMs) }
            }
            override suspend fun countTransactionsUsingCategory(categoryId: String): Int = 0
            override suspend fun countTransactionsForAccount(accountId: String): Int = 0
            override suspend fun getCount(): Int = txs.size
        }
        val ledgerDao = object : LedgerDao {
            override suspend fun insert(entry: LedgerEntryEntity) { entries.add(entry) }
            override suspend fun insertAll(entries: List<LedgerEntryEntity>) { this@SelfImplementationRegressionTest.let { _ -> } ; entries.forEach { e -> entriesListAdd(e) } }
            private fun entriesListAdd(e: LedgerEntryEntity) { entries.add(e) }
            override fun observeAccountLedger(accountId: String): Flow<List<LedgerEntryEntity>> = flowOf(emptyList())
            override suspend fun getEntriesForAccount(accountId: String): List<LedgerEntryEntity> = entries.filter { it.accountId == accountId }
            override suspend fun getEntriesForTransaction(transactionId: String): List<LedgerEntryEntity> = entries.filter { it.transactionId == transactionId }
            override suspend fun deleteEntriesForTransaction(transactionId: String) { entries.removeAll { it.transactionId == transactionId } }
            override fun observeEntriesForTransaction(transactionId: String): Flow<List<LedgerEntryEntity>> = flowOf(emptyList())
            override suspend fun calculateAccountBalanceDelta(accountId: String): Long =
                entries.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }
            override suspend fun calculateBalanceDeltaAtTimestamp(accountId: String, timestampEpochMs: Long): Long = 0L
            override fun observeAccountBalanceDelta(accountId: String): Flow<Long> = flowOf(0L)
            override suspend fun getCount(): Int = entries.size
        }
        val accountDao = object : AccountDao {
            override suspend fun insert(account: AccountEntity) { accounts.value = accounts.value + (account.id to account) }
            override suspend fun update(account: AccountEntity) { accounts.value = accounts.value + (account.id to account) }
            override suspend fun delete(account: AccountEntity) { accounts.value = accounts.value - account.id }
            override suspend fun getById(id: String): AccountEntity? = accounts.value[id]
            override fun getAccountsByProfileFlow(profileId: String): Flow<List<AccountEntity>> = flowOf(emptyList())
            override fun getAllActiveAccountsFlow(): Flow<List<AccountEntity>> = flowOf(emptyList())
            override fun observeAllAccountsFlow(): Flow<List<AccountEntity>> = accounts.map { it.values.toList() }
            override fun observeAccountByIdFlow(id: String): Flow<AccountEntity?> = accounts.map { it[id] }
            override suspend fun findByNameInProfile(profileId: String, name: String): AccountEntity? = null
            override suspend fun getCount(): Int = accounts.value.size
            override suspend fun getMaxSortOrder(profileId: String): Int = 0
            override suspend fun setSortOrder(id: String, sortOrder: Int) {}
            override suspend fun updateCurrentBalance(id: String, balance: Long) {
                accounts.value[id]?.let { accounts.value = accounts.value + (id to it.copy(currentBalanceMinorUnits = balance)) }
            }
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
        }
        val catDao = object : CategoryDao {
            override suspend fun insert(category: CategoryEntity): Long = 1L
            override suspend fun insertAll(categories: List<CategoryEntity>) {}
            override suspend fun update(category: CategoryEntity) {}
            override suspend fun delete(category: CategoryEntity) {}
            override suspend fun getById(id: String): CategoryEntity? = null
            override fun observeAll(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeActive(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeByType(type: TransactionType): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeSystemCategories(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeByProfile(profileId: String): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
            override suspend fun getCount(): Int = 0
        }
        val repo = TransactionRepositoryImpl(
            transactionRunner = object : TransactionRunner { override suspend fun <T> invoke(block: suspend () -> T): T = block() },
            transactionDao = txDao,
            ledgerDao = ledgerDao,
            accountDao = accountDao,
            categoryDao = catDao
        )

        val orig = Transaction(
            id = "tx-1", type = TransactionType.EXPENSE, amount = Money(2500L, Currency.INR),
            accountId = "acc-1", categoryId = null, transactionDateEpochMs = 1000L,
            description = "Lunch", ownerProfileId = "prof-1",
            createdAtEpochMs = 1000L, updatedAtEpochMs = 1000L
        )
        assertTrue(repo.recordTransaction(orig).isSuccess)
        assertEquals(7500L, accounts.value["acc-1"]?.currentBalanceMinorUnits)

        val replacement = orig.copy(id = "tx-2", amount = Money(3000L, Currency.INR), description = "Dinner")
        val replaceRes = repo.replaceTransaction("tx-1", replacement, "Fix").getOrThrow()
        assertEquals(7000L, accounts.value["acc-1"]?.currentBalanceMinorUnits)

        // Cannot independently void the compensating reversal entry
        assertTrue(repo.reverseTransaction(replaceRes.reversalTransaction.id).isFailure)

        // Permanent deletion of any node in the chain removes the entire correction graph & restores balance
        assertTrue(repo.deleteTransaction("tx-2").isSuccess)
        assertTrue(txs.isEmpty())
        assertTrue(entries.isEmpty())
        assertEquals(10_000L, accounts.value["acc-1"]?.currentBalanceMinorUnits)
    }

    @Test
    fun categoryRepository_preventsCyclesAndCrossProfileParents() = runTest {
        val cats = MutableStateFlow(
            mapOf(
                "sys-1" to CategoryEntity("sys-1", "Shared", TransactionType.EXPENSE, "tag", "#000000", null, null, true, false, 1000L),
                "p1-a" to CategoryEntity("p1-a", "Parent", TransactionType.EXPENSE, "tag", "#000000", null, "p1", false, false, 1000L),
                "p1-b" to CategoryEntity("p1-b", "Child", TransactionType.EXPENSE, "tag", "#000000", "p1-a", "p1", false, false, 1000L),
                "p2-a" to CategoryEntity("p2-a", "Other", TransactionType.EXPENSE, "tag", "#000000", null, "p2", false, false, 1000L)
            )
        )
        val catDao = object : CategoryDao {
            override suspend fun insert(category: CategoryEntity): Long { cats.value = cats.value + (category.id to category); return 1L }
            override suspend fun insertAll(categories: List<CategoryEntity>) {}
            override suspend fun update(category: CategoryEntity) { cats.value = cats.value + (category.id to category) }
            override suspend fun delete(category: CategoryEntity) { cats.value = cats.value - category.id }
            override suspend fun getById(id: String): CategoryEntity? = cats.value[id]
            override fun observeAll(): Flow<List<CategoryEntity>> = cats.map { it.values.toList() }
            override fun observeActive(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeByType(type: TransactionType): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeSystemCategories(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeByProfile(profileId: String): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
            override suspend fun getCount(): Int = cats.value.size
        }
        val txDao = object : TransactionDao {
            override suspend fun insert(transaction: TransactionEntity) {}
            override suspend fun insertAll(transactions: List<TransactionEntity>) {}
            override suspend fun update(transaction: TransactionEntity) {}
            override suspend fun getById(id: String): TransactionEntity? = null
            override suspend fun getChildrenOf(originalId: String): List<TransactionEntity> = emptyList()
            override suspend fun delete(transaction: TransactionEntity) {}
            override fun getTransactionFlow(id: String): Flow<TransactionEntity?> = flowOf(null)
            override fun observeAll(): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByAccount(accountId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByProfile(profileId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByType(type: TransactionType): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun search(query: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {}
            override suspend fun countTransactionsUsingCategory(categoryId: String): Int = 0
            override suspend fun countTransactionsForAccount(accountId: String): Int = 0
            override suspend fun getCount(): Int = 0
        }
        val repo = CategoryRepositoryImpl(catDao, txDao, BackupRestoreCoordinator())

        // Circular hierarchy blocked
        assertTrue(
            repo.updateCategory(
                Category("p1-a", "Parent", TransactionType.EXPENSE, "tag", "#000000", parentCategoryId = "p1-b", profileId = "p1", isSystemCategory = false)
            ).isFailure
        )
        // Cross-profile parent blocked
        assertTrue(
            repo.createCategory(
                Category("p1-c", "Cross", TransactionType.EXPENSE, "tag", "#000000", parentCategoryId = "p2-a", profileId = "p1", isSystemCategory = false)
            ).isFailure
        )
        // Shared system template deletion blocked
        assertTrue(repo.deleteCategory("sys-1").isFailure)
        assertNull(cats.value["p1-c"])
    }

    @Test
    fun deleteTransfer_recalculatesBothAccountsAndRejectsDuplicateDelete() = runTest {
        val accounts = MutableStateFlow(
            mapOf(
                "src" to AccountEntity("src", "prof-1", "Checking", AccountType.BANK, "USD", 10_000L, 10_000L, false, 1000L),
                "dst" to AccountEntity("dst", "prof-1", "Savings", AccountType.SAVINGS, "USD", 2_000L, 2_000L, false, 1000L)
            )
        )
        val txs = linkedMapOf<String, TransactionEntity>()
        val entries = mutableListOf<LedgerEntryEntity>()
        val txDao = object : TransactionDao {
            override suspend fun insert(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun insertAll(transactions: List<TransactionEntity>) { transactions.forEach { txs[it.id] = it } }
            override suspend fun update(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun getById(id: String): TransactionEntity? = txs[id]
            override suspend fun getChildrenOf(originalId: String): List<TransactionEntity> =
                txs.values.filter { it.originalTransactionId == originalId }
            override suspend fun delete(transaction: TransactionEntity) { txs.remove(transaction.id) }
            override fun getTransactionFlow(id: String): Flow<TransactionEntity?> = flowOf(txs[id])
            override fun observeAll(): Flow<List<TransactionEntity>> = flowOf(txs.values.toList())
            override fun observeByAccount(accountId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByProfile(profileId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun observeByType(type: TransactionType): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override fun search(query: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {}
            override suspend fun countTransactionsUsingCategory(categoryId: String): Int = 0
            override suspend fun countTransactionsForAccount(accountId: String): Int = 0
            override suspend fun getCount(): Int = txs.size
        }
        val ledgerDao = object : LedgerDao {
            override suspend fun insert(entry: LedgerEntryEntity) { entries.add(entry) }
            override suspend fun insertAll(entries: List<LedgerEntryEntity>) { entries.forEach { this@SelfImplementationRegressionTest.let { _ -> }; addEntry(it) } }
            private fun addEntry(e: LedgerEntryEntity) { entries.add(e) }
            override fun observeAccountLedger(accountId: String): Flow<List<LedgerEntryEntity>> = flowOf(emptyList())
            override suspend fun getEntriesForAccount(accountId: String): List<LedgerEntryEntity> = entries.filter { it.accountId == accountId }
            override suspend fun getEntriesForTransaction(transactionId: String): List<LedgerEntryEntity> = entries.filter { it.transactionId == transactionId }
            override suspend fun deleteEntriesForTransaction(transactionId: String) { entries.removeAll { it.transactionId == transactionId } }
            override fun observeEntriesForTransaction(transactionId: String): Flow<List<LedgerEntryEntity>> = flowOf(emptyList())
            override suspend fun calculateAccountBalanceDelta(accountId: String): Long =
                entries.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }
            override suspend fun calculateBalanceDeltaAtTimestamp(accountId: String, timestampEpochMs: Long): Long = 0L
            override fun observeAccountBalanceDelta(accountId: String): Flow<Long> = flowOf(0L)
            override suspend fun getCount(): Int = entries.size
        }
        val accountDao = object : AccountDao {
            override suspend fun insert(account: AccountEntity) {}
            override suspend fun update(account: AccountEntity) {}
            override suspend fun delete(account: AccountEntity) {}
            override suspend fun getById(id: String): AccountEntity? = accounts.value[id]
            override fun getAccountsByProfileFlow(profileId: String): Flow<List<AccountEntity>> = flowOf(emptyList())
            override fun getAllActiveAccountsFlow(): Flow<List<AccountEntity>> = flowOf(emptyList())
            override fun observeAllAccountsFlow(): Flow<List<AccountEntity>> = accounts.map { it.values.toList() }
            override fun observeAccountByIdFlow(id: String): Flow<AccountEntity?> = accounts.map { it[id] }
            override suspend fun findByNameInProfile(profileId: String, name: String): AccountEntity? = null
            override suspend fun getCount(): Int = accounts.value.size
            override suspend fun getMaxSortOrder(profileId: String): Int = 0
            override suspend fun setSortOrder(id: String, sortOrder: Int) {}
            override suspend fun updateCurrentBalance(id: String, balance: Long) {
                accounts.value[id]?.let { accounts.value = accounts.value + (id to it.copy(currentBalanceMinorUnits = balance)) }
            }
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
        }
        val catDao = object : CategoryDao {
            override suspend fun insert(category: CategoryEntity): Long = 1L
            override suspend fun insertAll(categories: List<CategoryEntity>) {}
            override suspend fun update(category: CategoryEntity) {}
            override suspend fun delete(category: CategoryEntity) {}
            override suspend fun getById(id: String): CategoryEntity? = null
            override fun observeAll(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeActive(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeByType(type: TransactionType): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeSystemCategories(): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override fun observeByProfile(profileId: String): Flow<List<CategoryEntity>> = flowOf(emptyList())
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
            override suspend fun getCount(): Int = 0
        }
        val repo = TransactionRepositoryImpl(
            transactionRunner = object : TransactionRunner { override suspend fun <T> invoke(block: suspend () -> T): T = block() },
            transactionDao = txDao,
            ledgerDao = ledgerDao,
            accountDao = accountDao,
            categoryDao = catDao
        )

        val transfer = Transaction(
            id = "tr-1", type = TransactionType.TRANSFER, amount = Money(3_500L, Currency.USD),
            accountId = "src", categoryId = null, transactionDateEpochMs = 2000L,
            description = "Transfer to Savings", ownerProfileId = "prof-1",
            transferDetails = TransferDetails("dst", Money(3_500L, Currency.USD)),
            createdAtEpochMs = 2000L, updatedAtEpochMs = 2000L
        )
        assertTrue(repo.recordTransaction(transfer).isSuccess)
        assertEquals(6_500L, accounts.value["src"]?.currentBalanceMinorUnits)
        assertEquals(5_500L, accounts.value["dst"]?.currentBalanceMinorUnits)

        assertTrue(repo.deleteTransaction("tr-1").isSuccess)
        assertTrue(txs.isEmpty())
        assertTrue(entries.isEmpty())
        assertEquals(10_000L, accounts.value["src"]?.currentBalanceMinorUnits)
        assertEquals(2_000L, accounts.value["dst"]?.currentBalanceMinorUnits)

        // Duplicate deletion fails cleanly
        assertTrue(repo.deleteTransaction("tr-1").isFailure)
    }
}
