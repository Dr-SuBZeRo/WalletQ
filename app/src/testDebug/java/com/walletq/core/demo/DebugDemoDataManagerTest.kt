package com.walletq.core.demo

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.BudgetDao
import com.walletq.core.database.dao.BudgetWithAllocations
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.ProfileCleanupDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.repository.AccountRepositoryImpl
import com.walletq.core.database.repository.BudgetRepositoryImpl
import com.walletq.core.database.repository.CategoryRepositoryImpl
import com.walletq.core.database.repository.TransactionRepositoryImpl
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.AccountReconciliationEngine
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEngine
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.ProfileType
import com.walletq.core.model.ReconciliationStatus
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.UserPreferences
import com.walletq.core.model.report.FinancialReportEngine
import com.walletq.core.model.report.ReportingDateRange
import com.walletq.core.model.report.ReportingPeriodPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DebugDemoDataManagerTest {

    private class FakeRunner : TransactionRunner {
        override suspend fun <T> invoke(block: suspend () -> T): T = block()
    }

    private class InMemoryProfileDao : ProfileDao {
        val profiles = MutableStateFlow<Map<String, ProfileEntity>>(emptyMap())
        override suspend fun insert(profile: ProfileEntity) { profiles.value = profiles.value + (profile.id to profile) }
        override suspend fun update(profile: ProfileEntity) { profiles.value = profiles.value + (profile.id to profile) }
        override suspend fun delete(profile: ProfileEntity) { profiles.value = profiles.value - profile.id }
        override suspend fun getById(id: String): ProfileEntity? = profiles.value[id]
        override fun getAllProfilesFlow(): Flow<List<ProfileEntity>> = profiles.map { it.values.toList() }
        override fun getDefaultProfileFlow(): Flow<ProfileEntity?> = profiles.map { m -> m.values.find { it.isDefault } }
        override fun observeByIdFlow(id: String): Flow<ProfileEntity?> = profiles.map { it[id] }
        override suspend fun clearDefaultFlags() {
            profiles.value = profiles.value.mapValues { (_, p) -> p.copy(isDefault = false) }
        }
        override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {
            profiles.value = profiles.value.mapValues { (k, p) -> p.copy(isDefault = k == id) }
        }
        override suspend fun getCount(): Int = profiles.value.size
    }

    private class InMemoryCurrencyDao : CurrencyDao {
        private val map = Currency.SUPPORTED_CURRENCIES.associate {
            it.code to CurrencyEntity(it.code, it.symbol, it.displayName, it.decimalPlaces, it.code == Currency.DEFAULT_REPORTING_CURRENCY.code)
        }
        override suspend fun insert(currency: CurrencyEntity) {}
        override suspend fun insertAll(currencies: List<CurrencyEntity>) {}
        override suspend fun getByCode(code: String): CurrencyEntity? = map[code]
        override fun getAllCurrenciesFlow(): Flow<List<CurrencyEntity>> = flowOf(map.values.toList())
        override fun getDefaultReportingCurrencyFlow(): Flow<CurrencyEntity?> = flowOf(map[Currency.DEFAULT_REPORTING_CURRENCY.code])
    }

    private class InMemoryAccountDao : AccountDao {
        val accounts = MutableStateFlow<Map<String, AccountEntity>>(emptyMap())
        override suspend fun insert(account: AccountEntity) { accounts.value = accounts.value + (account.id to account) }
        override suspend fun update(account: AccountEntity) { accounts.value = accounts.value + (account.id to account) }
        override suspend fun delete(account: AccountEntity) { accounts.value = accounts.value - account.id }
        override suspend fun getById(id: String): AccountEntity? = accounts.value[id]
        override fun getAccountsByProfileFlow(profileId: String): Flow<List<AccountEntity>> = accounts.map { m -> m.values.filter { it.profileId == profileId && !it.isArchived } }
        override fun getAllActiveAccountsFlow(): Flow<List<AccountEntity>> = accounts.map { m -> m.values.filter { !it.isArchived } }
        override fun observeAllAccountsFlow(): Flow<List<AccountEntity>> = accounts.map { it.values.toList() }
        override fun observeAccountByIdFlow(id: String): Flow<AccountEntity?> = accounts.map { it[id] }
        override suspend fun findByNameInProfile(profileId: String, name: String): AccountEntity? =
            accounts.value.values.find { it.profileId == profileId && it.name.equals(name.trim(), ignoreCase = true) }
        override suspend fun getCount(): Int = accounts.value.size
        override suspend fun getMaxSortOrder(profileId: String): Int =
            accounts.value.values.filter { it.profileId == profileId && !it.isArchived }.maxOfOrNull { it.sortOrder } ?: -1
        override suspend fun setSortOrder(id: String, sortOrder: Int) {}
        override suspend fun updateCurrentBalance(id: String, balance: Long) {
            accounts.value[id]?.let { accounts.value = accounts.value + (id to it.copy(currentBalanceMinorUnits = balance)) }
        }
        override suspend fun setArchived(id: String, isArchived: Boolean) {
            accounts.value[id]?.let { accounts.value = accounts.value + (id to it.copy(isArchived = isArchived)) }
        }
    }

    private class InMemoryCategoryDao : CategoryDao {
        val categories = MutableStateFlow<Map<String, CategoryEntity>>(emptyMap())
        override suspend fun insert(category: CategoryEntity): Long {
            categories.value = categories.value + (category.id to category)
            return 1L
        }
        override suspend fun insertAll(categories: List<CategoryEntity>) {
            this.categories.value = this.categories.value + categories.associateBy { it.id }
        }
        override suspend fun update(category: CategoryEntity) { categories.value = categories.value + (category.id to category) }
        override suspend fun delete(category: CategoryEntity) { categories.value = categories.value - category.id }
        override suspend fun getById(id: String): CategoryEntity? = categories.value[id]
        override fun observeAll(): Flow<List<CategoryEntity>> = categories.map { it.values.toList() }
        override fun observeActive(): Flow<List<CategoryEntity>> = categories.map { m -> m.values.filter { !it.isArchived } }
        override fun observeByType(type: TransactionType): Flow<List<CategoryEntity>> = categories.map { m -> m.values.filter { it.transactionType == type } }
        override fun observeSystemCategories(): Flow<List<CategoryEntity>> = categories.map { m -> m.values.filter { it.isSystemCategory } }
        override fun observeByProfile(profileId: String): Flow<List<CategoryEntity>> = categories.map { m -> m.values.filter { it.profileId == profileId } }
        override suspend fun setArchived(id: String, isArchived: Boolean) {}
        override suspend fun getCount(): Int = categories.value.size
    }

    private class InMemoryTransactionDao : TransactionDao {
        val txs = MutableStateFlow<Map<String, TransactionEntity>>(emptyMap())
        override suspend fun insert(transaction: TransactionEntity) { txs.value = txs.value + (transaction.id to transaction) }
        override suspend fun insertAll(transactions: List<TransactionEntity>) { txs.value = txs.value + transactions.associateBy { it.id } }
        override suspend fun update(transaction: TransactionEntity) { txs.value = txs.value + (transaction.id to transaction) }
        override suspend fun getById(id: String): TransactionEntity? = txs.value[id]
        override suspend fun getChildrenOf(originalId: String): List<TransactionEntity> =
            txs.value.values.filter { it.originalTransactionId == originalId }
        override suspend fun delete(transaction: TransactionEntity) { txs.value = txs.value - transaction.id }
        override fun getTransactionFlow(id: String): Flow<TransactionEntity?> = txs.map { it[id] }
        override fun observeAll(): Flow<List<TransactionEntity>> = txs.map { it.values.toList() }
        override fun observeByAccount(accountId: String): Flow<List<TransactionEntity>> = txs.map { m -> m.values.filter { it.sourceAccountId == accountId || it.destinationAccountId == accountId } }
        override fun observeByProfile(profileId: String): Flow<List<TransactionEntity>> = txs.map { m -> m.values.filter { it.profileId == profileId } }
        override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long): Flow<List<TransactionEntity>> =
            txs.map { m -> m.values.filter { it.transactionDateEpochMs in startDateEpochMs..endDateEpochMs } }
        override fun observeByType(type: TransactionType): Flow<List<TransactionEntity>> = txs.map { m -> m.values.filter { it.transactionType == type } }
        override fun search(query: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {
            txs.value[id]?.let { txs.value = txs.value + (id to it.copy(transactionStatus = status, reversalTransactionId = reversalTransactionId, updatedAtEpochMs = updatedAtEpochMs)) }
        }
        override suspend fun countTransactionsUsingCategory(categoryId: String): Int = txs.value.values.count { it.categoryId == categoryId }
        override suspend fun countTransactionsForAccount(accountId: String): Int = txs.value.values.count { it.sourceAccountId == accountId || it.destinationAccountId == accountId }
        override suspend fun getCount(): Int = txs.value.size
    }

    private class InMemoryLedgerDao : LedgerDao {
        val entries = MutableStateFlow<List<LedgerEntryEntity>>(emptyList())
        override suspend fun insert(entry: LedgerEntryEntity) { entries.value = entries.value + entry }
        override suspend fun insertAll(entries: List<LedgerEntryEntity>) { this.entries.value = this.entries.value + entries }
        override fun observeAccountLedger(accountId: String): Flow<List<LedgerEntryEntity>> = entries.map { list -> list.filter { it.accountId == accountId } }
        override suspend fun getEntriesForAccount(accountId: String): List<LedgerEntryEntity> = entries.value.filter { it.accountId == accountId }
        override suspend fun getEntriesForTransaction(transactionId: String): List<LedgerEntryEntity> = entries.value.filter { it.transactionId == transactionId }
        override suspend fun deleteEntriesForTransaction(transactionId: String) {
            entries.value = entries.value.filterNot { it.transactionId == transactionId }
        }
        override fun observeEntriesForTransaction(transactionId: String): Flow<List<LedgerEntryEntity>> = entries.map { list -> list.filter { it.transactionId == transactionId } }
        override suspend fun calculateAccountBalanceDelta(accountId: String): Long = entries.value.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }
        override suspend fun calculateBalanceDeltaAtTimestamp(accountId: String, timestampEpochMs: Long): Long =
            entries.value.filter { it.accountId == accountId && it.timestampEpochMs <= timestampEpochMs }.sumOf { it.signedMinorUnits }
        override fun observeAccountBalanceDelta(accountId: String): Flow<Long> = entries.map { list -> list.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits } }
        override suspend fun getCount(): Int = entries.value.size
    }

    private class InMemoryBudgetDao : BudgetDao {
        val budgets = MutableStateFlow<Map<String, BudgetEntity>>(emptyMap())
        val allocations = MutableStateFlow<List<BudgetCategoryAllocationEntity>>(emptyList())
        override suspend fun insertBudget(budget: BudgetEntity) { budgets.value = budgets.value + (budget.id to budget) }
        override suspend fun updateBudget(budget: BudgetEntity) { budgets.value = budgets.value + (budget.id to budget) }
        override suspend fun insertAllocations(allocations: List<BudgetCategoryAllocationEntity>) {
            this.allocations.value = this.allocations.value + allocations
        }
        override suspend fun deleteAllocationsForBudget(budgetId: String) {
            allocations.value = allocations.value.filterNot { it.budgetId == budgetId }
        }
        override suspend fun deleteBudget(budgetId: String) {
            allocations.value = allocations.value.filterNot { it.budgetId == budgetId }
            budgets.value = budgets.value - budgetId
        }
        override fun observeAllBudgetsWithAllocations(): Flow<List<BudgetWithAllocations>> = budgets.map { map ->
            map.values.map { b -> BudgetWithAllocations(b, allocations.value.filter { it.budgetId == b.id }) }
        }
        override suspend fun getBudgetWithAllocationsById(id: String): BudgetWithAllocations? =
            budgets.value[id]?.let { b -> BudgetWithAllocations(b, allocations.value.filter { it.budgetId == b.id }) }
        override fun observeBudgetWithAllocationsById(id: String): Flow<BudgetWithAllocations?> =
            budgets.map { map -> map[id]?.let { b -> BudgetWithAllocations(b, allocations.value.filter { it.budgetId == b.id }) } }
        override suspend fun setArchived(id: String, isArchived: Boolean, updatedAtEpochMs: Long) {}
        override suspend fun getCount(): Int = budgets.value.size
    }

    private class InMemoryProfileCleanupDao(
        private val accountDao: InMemoryAccountDao,
        private val transactionDao: InMemoryTransactionDao,
        private val ledgerDao: InMemoryLedgerDao,
        private val budgetDao: InMemoryBudgetDao
    ) : ProfileCleanupDao {
        override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) {}
        override suspend fun deleteTransactionTagsForProfile(profileId: String) {}
        override suspend fun deletePlannedPaymentOccurrencesForProfile(profileId: String) {}
        override suspend fun deletePlannedPaymentsForProfile(profileId: String) {}
        override suspend fun deleteSavingsGoalEntriesForProfile(profileId: String) {}
        override suspend fun deleteSavingsGoalsForProfile(profileId: String) {}
        override suspend fun deleteLedgerEntriesForProfile(profileId: String) {
            val profileAccountIds = accountDao.accounts.value.values.filter { it.profileId == profileId }.map { it.id }.toSet()
            ledgerDao.entries.value = ledgerDao.entries.value.filterNot { it.accountId in profileAccountIds }
        }
        override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {
            transactionDao.txs.value = transactionDao.txs.value.mapValues { (_, t) ->
                if (t.profileId == profileId) t.copy(originalTransactionId = null, reversalTransactionId = null) else t
            }
        }
        override suspend fun deleteTransactionsForProfile(profileId: String) {
            transactionDao.txs.value = transactionDao.txs.value.filterValues { it.profileId != profileId }
        }
        override suspend fun deleteBudgetsForProfile(profileId: String) {
            val ids = budgetDao.budgets.value.values.filter { it.profileId == profileId }.map { it.id }.toSet()
            budgetDao.budgets.value = budgetDao.budgets.value.filterValues { it.profileId != profileId }
            budgetDao.allocations.value = budgetDao.allocations.value.filterNot { it.budgetId in ids }
        }
        override suspend fun deleteAccountsForProfile(profileId: String) {
            accountDao.accounts.value = accountDao.accounts.value.filterValues { it.profileId != profileId }
        }
        override suspend fun clearParentCategoriesForProfile(profileId: String) {}
        override suspend fun deleteCustomCategoriesForProfile(profileId: String) {}
    }

    private class InMemoryExchangeRateDao : ExchangeRateDao {
        override suspend fun insert(rate: ExchangeRateEntity) {}
        override suspend fun insertAll(rates: List<ExchangeRateEntity>) {}
        override suspend fun getLatestRate(baseCode: String, targetCode: String): ExchangeRateEntity? = null
        override suspend fun getById(id: String): ExchangeRateEntity? = null
        override suspend fun getEffectiveRate(baseCode: String, targetCode: String, asOfEpochMs: Long): ExchangeRateEntity? = null
        override suspend fun deleteById(id: String) {}
        override fun getRateHistoryFlow(baseCode: String, targetCode: String): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
        override fun getAllRatesFlow(): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
    }

    private class InMemoryPrefs : PreferencesRepository {
        val prefs = MutableStateFlow(UserPreferences(ThemeMode.SYSTEM, false, "INR", "user-profile", true))
        override val userPreferencesFlow: Flow<UserPreferences> = prefs
        override suspend fun setThemeMode(themeMode: ThemeMode) {}
        override suspend fun setDynamicColor(useDynamicColor: Boolean) {}
        override suspend fun setDefaultCurrency(currencyCode: String) {}
        override suspend fun setActiveProfileId(profileId: String?) {
            prefs.value = prefs.value.copy(activeProfileId = profileId)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
    }

    private lateinit var profileDao: InMemoryProfileDao
    private lateinit var accountDao: InMemoryAccountDao
    private lateinit var transactionDao: InMemoryTransactionDao
    private lateinit var ledgerDao: InMemoryLedgerDao
    private lateinit var budgetDao: InMemoryBudgetDao
    private lateinit var prefs: InMemoryPrefs
    private lateinit var manager: DebugDemoDataManager

    @Before
    fun setup() = runTest {
        val runner = FakeRunner()
        profileDao = InMemoryProfileDao()
        val currencyDao = InMemoryCurrencyDao()
        accountDao = InMemoryAccountDao()
        val categoryDao = InMemoryCategoryDao()
        transactionDao = InMemoryTransactionDao()
        ledgerDao = InMemoryLedgerDao()
        budgetDao = InMemoryBudgetDao()
        val cleanupDao = InMemoryProfileCleanupDao(accountDao, transactionDao, ledgerDao, budgetDao)
        prefs = InMemoryPrefs()

        // Seed existing user profile & personal account to verify strict isolation
        profileDao.insert(ProfileEntity("user-profile", "SuBZeRo", ProfileType.PERSONAL, isDefault = true, createdAtEpochMs = 100L))
        accountDao.insert(
            AccountEntity(
                id = "user-acc-1",
                profileId = "user-profile",
                name = "User Main Bank",
                type = AccountType.BANK,
                currencyCode = "INR",
                initialBalanceMinorUnits = 250_000L,
                currentBalanceMinorUnits = 250_000L,
                openingBalanceDateEpochMs = 100L,
                isArchived = false,
                createdAtEpochMs = 100L
            )
        )

        val accountRepo = AccountRepositoryImpl(runner, accountDao, profileDao, currencyDao, transactionDao, ledgerDao)
        val categoryRepo = CategoryRepositoryImpl(categoryDao, transactionDao)
        val txRepo = TransactionRepositoryImpl(runner, transactionDao, ledgerDao, accountDao, categoryDao)
        val budgetRepo = BudgetRepositoryImpl(runner, budgetDao, categoryDao, currencyDao, profileDao)

        manager = DebugDemoDataManager(
            transactionRunner = runner,
            profileDao = profileDao,
            profileCleanupDao = cleanupDao,
            accountRepository = accountRepo,
            categoryRepository = categoryRepo,
            transactionRepository = txRepo,
            budgetRepository = budgetRepo,
            preferencesRepository = prefs
        )
    }

    @Test
    fun loadDemoData_createsThreeIndependentProfiles_isIdempotent_andReconcilesAllAccounts() = runTest {
        assertTrue(manager.isDemoModeAvailable)

        val firstLoad = manager.loadDemoData().getOrThrow()
        assertTrue(firstLoad.status.isLoaded)
        assertTrue(firstLoad.status.allLoaded)
        assertEquals(3, firstLoad.status.loadedProfileCount)
        assertEquals(11, firstLoad.status.accountCount) // 4 Alex + 4 Sarah + 3 SS Medical
        assertEquals(6, firstLoad.status.budgetCount)   // 2 per profile
        assertTrue(firstLoad.status.transactionCount > 180)
        // Does NOT unexpectedly switch away from user's real active profile
        assertEquals("user-profile", prefs.prefs.value.activeProfileId)
        assertFalse(firstLoad.status.isDemoProfileActive)

        // Repeated load is idempotent
        val secondLoad = manager.loadDemoData().getOrThrow()
        assertEquals(firstLoad.status.accountCount, secondLoad.status.accountCount)
        assertEquals(firstLoad.status.transactionCount, secondLoad.status.transactionCount)
        assertEquals(firstLoad.status.budgetCount, secondLoad.status.budgetCount)

        // Verify each demo profile is strictly isolated and reconciles
        for (profileId in DebugDemoDataManager.DEMO_PROFILE_IDS) {
            val profileAccounts = accountDao.accounts.value.values.filter { it.profileId == profileId }.map { it.toDomain() }
            val profileTxs = transactionDao.txs.value.values.filter { it.profileId == profileId }.map { it.toDomain() }
            assertTrue("Profile $profileId should have accounts", profileAccounts.isNotEmpty())
            assertTrue("Profile $profileId should have transactions", profileTxs.isNotEmpty())

            // No cross-profile account references in transactions
            val accountIds = profileAccounts.map { it.id }.toSet()
            assertTrue(profileTxs.all { it.accountId in accountIds })
            assertTrue(profileTxs.mapNotNull { it.transferDetails?.destinationAccountId }.all { it in accountIds })

            // Every account reconciles with LedgerEngine
            for (acc in profileAccounts) {
                val accTxs = profileTxs.filter { it.accountId == acc.id || it.transferDetails?.destinationAccountId == acc.id }
                val accLedger = ledgerDao.entries.value.filter { it.accountId == acc.id }.map { it.toDomain() }
                val report = AccountReconciliationEngine.reconcile(acc, accTxs, accLedger)
                assertEquals("Account ${acc.name} must reconcile", ReconciliationStatus.BALANCED, report.status)
            }

            // Cash account running balance must never become negative
            val cashAccount = profileAccounts.first { it.type == AccountType.CASH }
            assertTrue("${cashAccount.name} balance must be positive", cashAccount.currentBalanceMinorUnits > 0L)
            val cashLedger = ledgerDao.entries.value
                .filter { it.accountId == cashAccount.id }
                .map { it.toDomain() }
                .sortedBy { it.timestampEpochMs }
            val runningBalances = LedgerEngine.calculateRunningBalances(cashAccount, cashLedger)
            assertTrue(
                "${cashAccount.name} running balance must never become negative",
                runningBalances.all { it.second.minorUnits >= 0L }
            )

            // FinancialReportEngine produces valid cash flow
            val range = ReportingDateRange.forPreset(ReportingPeriodPreset.LAST_6_MONTHS)
            val report = FinancialReportEngine.buildReport(
                preset = ReportingPeriodPreset.LAST_6_MONTHS,
                dateRange = range,
                transactions = profileTxs,
                accounts = profileAccounts,
                categories = emptyList()
            )
            assertTrue(report.monthlyTrends.isNotEmpty())
        }

        // User's existing profile and account are completely untouched
        assertNotNull(profileDao.getById("user-profile"))
        assertEquals(250_000L, accountDao.getById("user-acc-1")?.currentBalanceMinorUnits)
    }

    @Test
    fun individualLoadResetRemove_onlyAffectsDemoRecords_andSwitchesActiveProfileSafely() = runTest {
        // Load a single profile (SS Medical)
        val ssLoaded = manager.loadDemoProfile(DebugDemoDataManager.SS_MEDICAL_PROFILE_ID).getOrThrow()
        assertEquals(1, ssLoaded.status.loadedProfileCount)
        assertEquals(3, ssLoaded.status.accountCount)

        // Switch to SS Medical
        manager.switchToDemoProfile(DebugDemoDataManager.SS_MEDICAL_PROFILE_ID).getOrThrow()
        assertEquals(DebugDemoDataManager.SS_MEDICAL_PROFILE_ID, prefs.prefs.value.activeProfileId)

        // Remove all demo profiles -> switches safely back to real user profile
        val removed = manager.removeDemoData().getOrThrow()
        assertFalse(removed.status.isLoaded)
        assertEquals(0, removed.status.loadedProfileCount)
        assertEquals(0, removed.status.accountCount)
        assertEquals(0, removed.status.transactionCount)
        for (id in DebugDemoDataManager.DEMO_PROFILE_IDS) {
            assertNull(profileDao.getById(id))
        }

        assertEquals("user-profile", prefs.prefs.value.activeProfileId)
        assertEquals(250_000L, accountDao.getById("user-acc-1")?.currentBalanceMinorUnits)

        // Reset All reloads all 3 profiles cleanly
        val resetAll = manager.resetDemoData().getOrThrow()
        assertTrue(resetAll.status.allLoaded)
        assertEquals(3, resetAll.status.loadedProfileCount)
        assertEquals(11, resetAll.status.accountCount)

        // Reset single profile preserves others
        val resetSarah = manager.resetDemoProfile(DebugDemoDataManager.SARAH_PROFILE_ID).getOrThrow()
        assertEquals(3, resetSarah.status.loadedProfileCount)
    }
}
