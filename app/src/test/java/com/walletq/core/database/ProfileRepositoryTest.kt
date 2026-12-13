package com.walletq.core.database

import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.ProfileCleanupDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.repository.ProfileRepositoryImpl
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.ProfileType
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProfileRepositoryTest {

    private class FakeProfileDao : ProfileDao {
        val profiles = MutableStateFlow<Map<String, ProfileEntity>>(emptyMap())
        override suspend fun insert(profile: ProfileEntity) { profiles.value = profiles.value + (profile.id to profile) }
        override suspend fun update(profile: ProfileEntity) { profiles.value = profiles.value + (profile.id to profile) }
        override suspend fun delete(profile: ProfileEntity) { profiles.value = profiles.value - profile.id }
        override suspend fun getById(id: String): ProfileEntity? = profiles.value[id]
        override fun getAllProfilesFlow(): Flow<List<ProfileEntity>> = profiles.map { it.values.toList() }
        override fun getDefaultProfileFlow(): Flow<ProfileEntity?> = profiles.map { map -> map.values.find { it.isDefault } }
        override fun observeByIdFlow(id: String): Flow<ProfileEntity?> = profiles.map { it[id] }
        override suspend fun clearDefaultFlags() {
            profiles.value = profiles.value.mapValues { (_, v) -> v.copy(isDefault = false) }
        }
        override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {
            val existing = profiles.value[id] ?: return
            profiles.value = profiles.value + (id to existing.copy(isDefault = true, updatedAtEpochMs = updatedAtEpochMs))
        }
        override suspend fun getCount(): Int = profiles.value.size
    }

    private class FakeCurrencyDao : CurrencyDao {
        override suspend fun insertAll(currencies: List<CurrencyEntity>) {}
        override suspend fun insert(currency: CurrencyEntity) {}
        override fun getAllCurrenciesFlow(): Flow<List<CurrencyEntity>> = flowOf(emptyList())
        override suspend fun getByCode(code: String): CurrencyEntity? {
            val c = Currency.SUPPORTED_CURRENCIES.find { it.code == code } ?: return null
            return CurrencyEntity(c.code, c.displayName, c.symbol, c.decimalPlaces, c.code == "INR")
        }
        override fun getDefaultReportingCurrencyFlow(): Flow<CurrencyEntity?> = flowOf(null)
    }

    private class FakeAccountDao : AccountDao {
        val accounts = mutableListOf<AccountEntity>()
        override suspend fun insert(account: AccountEntity) { accounts.add(account) }
        override suspend fun update(account: AccountEntity) {}
        override suspend fun delete(account: AccountEntity) {}
        override suspend fun getById(id: String): AccountEntity? = null
        override fun getAccountsByProfileFlow(profileId: String): Flow<List<AccountEntity>> =
            flowOf(accounts.filter { it.profileId == profileId })
        override fun getAllActiveAccountsFlow(): Flow<List<AccountEntity>> = flowOf(emptyList())
        override fun observeAllAccountsFlow(): Flow<List<AccountEntity>> = flowOf(accounts.toList())
        override fun observeAccountByIdFlow(id: String): Flow<AccountEntity?> = flowOf(null)
        override suspend fun findByNameInProfile(profileId: String, name: String): AccountEntity? = null
        override suspend fun getCount(): Int = accounts.size
        override suspend fun getMaxSortOrder(profileId: String): Int =
            accounts.filter { it.profileId == profileId && !it.isArchived }.maxOfOrNull { it.sortOrder } ?: -1
        override suspend fun setSortOrder(id: String, sortOrder: Int) {}
        override suspend fun updateCurrentBalance(id: String, balance: Long) {}
        override suspend fun setArchived(id: String, isArchived: Boolean) {}
    }

    private class FakeCategoryDao : CategoryDao {
        val categories = mutableListOf<CategoryEntity>()
        override suspend fun insert(category: CategoryEntity): Long { categories.add(category); return 1L }
        override suspend fun insertAll(categories: List<CategoryEntity>) { this.categories.addAll(categories) }
        override suspend fun update(category: CategoryEntity) {}
        override suspend fun delete(category: CategoryEntity) { categories.removeAll { it.id == category.id } }
        override suspend fun getById(id: String): CategoryEntity? = categories.find { it.id == id }
        override fun observeAll(): Flow<List<CategoryEntity>> = flowOf(categories.toList())
        override fun observeActive(): Flow<List<CategoryEntity>> = flowOf(categories.filter { !it.isArchived })
        override fun observeByType(type: TransactionType): Flow<List<CategoryEntity>> = flowOf(categories.filter { it.transactionType == type })
        override fun observeSystemCategories(): Flow<List<CategoryEntity>> = flowOf(categories.filter { it.isSystemCategory })
        override fun observeByProfile(profileId: String): Flow<List<CategoryEntity>> = flowOf(categories.filter { it.profileId == profileId })
        override suspend fun setArchived(id: String, isArchived: Boolean) {}
        override suspend fun getCount(): Int = categories.size
    }

    private class FakeTransactionDao : TransactionDao {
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

    private class FakePreferencesRepository : PreferencesRepository {
        val prefs = MutableStateFlow(UserPreferences())
        override val userPreferencesFlow: Flow<UserPreferences> = prefs
        override suspend fun setThemeMode(themeMode: ThemeMode) {}
        override suspend fun setDynamicColor(enabled: Boolean) {}
        override suspend fun setDefaultCurrency(currencyCode: String) {
            prefs.value = prefs.value.copy(defaultCurrencyCode = currencyCode)
        }
        override suspend fun setActiveProfileId(profileId: String?) {
            prefs.value = prefs.value.copy(activeProfileId = profileId)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            prefs.value = prefs.value.copy(onboardingCompleted = completed)
        }
    }

    private lateinit var profileDao: FakeProfileDao
    private lateinit var accountDao: FakeAccountDao
    private lateinit var prefsRepo: FakePreferencesRepository
    private lateinit var repository: ProfileRepositoryImpl

    @Before
    fun setup() {
        profileDao = FakeProfileDao()
        accountDao = FakeAccountDao()
        prefsRepo = FakePreferencesRepository()
        val runner = object : TransactionRunner {
            override suspend fun <T> invoke(block: suspend () -> T): T = block()
        }
        repository = ProfileRepositoryImpl(
            transactionRunner = runner,
            profileDao = profileDao,
            categoryDao = FakeCategoryDao(),
            currencyDao = FakeCurrencyDao(),
            accountDao = accountDao,
            transactionDao = FakeTransactionDao(),
            profileCleanupDao = object : ProfileCleanupDao {
                override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) {}
                override suspend fun deleteTransactionTagsForProfile(profileId: String) {}
                override suspend fun deletePlannedPaymentOccurrencesForProfile(profileId: String) {}
                override suspend fun deletePlannedPaymentsForProfile(profileId: String) {}
                override suspend fun deleteSavingsGoalEntriesForProfile(profileId: String) {}
                override suspend fun deleteSavingsGoalsForProfile(profileId: String) {}
                override suspend fun deleteLedgerEntriesForProfile(profileId: String) {}
                override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {}
                override suspend fun deleteTransactionsForProfile(profileId: String) {}
                override suspend fun deleteBudgetsForProfile(profileId: String) {}
                override suspend fun deleteAccountsForProfile(profileId: String) {}
                override suspend fun clearParentCategoriesForProfile(profileId: String) {}
                override suspend fun deleteCustomCategoriesForProfile(profileId: String) {}
            },
            preferencesRepository = prefsRepo
        )
    }

    @Test
    fun createProfile_supportsIndependentTypesAndValidatesCustomLabel() = runTest {
        // Custom without label fails
        assertTrue(
            repository.createProfile("My Custom", ProfileType.CUSTOM, null, null, "INR", true).isFailure
        )

        val personal = repository.createProfile("Personal", ProfileType.PERSONAL, null, null, "USD", true).getOrThrow()
        assertEquals(personal.id, prefsRepo.prefs.value.activeProfileId)
        assertEquals("USD", prefsRepo.prefs.value.defaultCurrencyCode)

        // Business & Custom succeed
        val biz = repository.createProfile("Studio", ProfileType.BUSINESS, null, null, "EUR", false).getOrThrow()
        val custom = repository.createProfile("Side Project", ProfileType.CUSTOM, "Freelance", null, "GBP", false).getOrThrow()
        assertEquals("Freelance", custom.typeDisplayLabel)
        assertEquals(3, profileDao.getCount())

        // Switch active profile
        repository.switchActiveProfile(biz.id).getOrThrow()
        assertEquals(biz.id, prefsRepo.prefs.value.activeProfileId)
        assertEquals("EUR", prefsRepo.prefs.value.defaultCurrencyCode)
    }

    @Test
    fun deleteProfile_removesOwnedFinancialRecordsInFkSafeOrderAndPreservesOtherProfiles() = runTest {
        val p1 = repository.createProfile("Personal", ProfileType.PERSONAL, null, null, "INR", true).getOrThrow()
        val p2 = repository.createProfile("Business", ProfileType.BUSINESS, null, null, "USD", false).getOrThrow()

        accountDao.insert(
            AccountEntity("acc-1", p1.id, "Cash", AccountType.CASH, "INR", 0L, 0L, isArchived = true, createdAtEpochMs = 1000L)
        )
        accountDao.insert(
            AccountEntity("acc-2", p2.id, "Biz Bank", AccountType.BANK, "USD", 5000L, 5000L, isArchived = false, createdAtEpochMs = 1000L)
        )

        val cleanupCalls = mutableListOf<String>()
        val trackingRepo = ProfileRepositoryImpl(
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            profileDao = profileDao,
            categoryDao = FakeCategoryDao(),
            currencyDao = FakeCurrencyDao(),
            accountDao = accountDao,
            transactionDao = FakeTransactionDao(),
            profileCleanupDao = object : ProfileCleanupDao {
                override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) { cleanupCalls += "tagRefs:$profileId" }
                override suspend fun deleteTransactionTagsForProfile(profileId: String) { cleanupCalls += "tags:$profileId" }
                override suspend fun deletePlannedPaymentOccurrencesForProfile(profileId: String) { cleanupCalls += "plannedOcc:$profileId" }
                override suspend fun deletePlannedPaymentsForProfile(profileId: String) { cleanupCalls += "planned:$profileId" }
                override suspend fun deleteSavingsGoalEntriesForProfile(profileId: String) { cleanupCalls += "goalEntries:$profileId" }
                override suspend fun deleteSavingsGoalsForProfile(profileId: String) { cleanupCalls += "goals:$profileId" }
                override suspend fun deleteLedgerEntriesForProfile(profileId: String) { cleanupCalls += "ledger:$profileId" }
                override suspend fun clearTransactionAuditLinksForProfile(profileId: String) { cleanupCalls += "txLinks:$profileId" }
                override suspend fun deleteTransactionsForProfile(profileId: String) { cleanupCalls += "tx:$profileId" }
                override suspend fun deleteBudgetsForProfile(profileId: String) { cleanupCalls += "budgets:$profileId" }
                override suspend fun deleteAccountsForProfile(profileId: String) {
                    cleanupCalls += "accounts:$profileId"
                    accountDao.accounts.removeAll { it.profileId == profileId }
                }
                override suspend fun clearParentCategoriesForProfile(profileId: String) { cleanupCalls += "catParents:$profileId" }
                override suspend fun deleteCustomCategoriesForProfile(profileId: String) { cleanupCalls += "cats:$profileId" }
            },
            preferencesRepository = prefsRepo
        )

        assertTrue(trackingRepo.deleteProfile(p1.id).isSuccess)
        assertEquals(
            listOf(
                "tagRefs:${p1.id}",
                "plannedOcc:${p1.id}",
                "planned:${p1.id}",
                "goalEntries:${p1.id}",
                "goals:${p1.id}",
                "ledger:${p1.id}",
                "txLinks:${p1.id}",
                "tx:${p1.id}",
                "tags:${p1.id}",
                "budgets:${p1.id}",
                "accounts:${p1.id}",
                "catParents:${p1.id}",
                "cats:${p1.id}"
            ),
            cleanupCalls
        )
        assertEquals(1, profileDao.getCount())
        assertEquals(p2.id, prefsRepo.prefs.value.activeProfileId)
        assertEquals("USD", prefsRepo.prefs.value.defaultCurrencyCode)
        assertEquals(1, accountDao.accounts.size)
        assertEquals(p2.id, accountDao.accounts.single().profileId)
    }

    @Test
    fun deleteProfile_rollsBackActivePreferencesOnFailure() = runTest {
        val p1 = repository.createProfile("Personal", ProfileType.PERSONAL, null, null, "INR", true).getOrThrow()
        val p2 = repository.createProfile("Business", ProfileType.BUSINESS, null, null, "USD", false).getOrThrow()

        val failingRepo = ProfileRepositoryImpl(
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            profileDao = profileDao,
            categoryDao = FakeCategoryDao(),
            currencyDao = FakeCurrencyDao(),
            accountDao = accountDao,
            transactionDao = FakeTransactionDao(),
            profileCleanupDao = object : ProfileCleanupDao {
                override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) {}
                override suspend fun deleteTransactionTagsForProfile(profileId: String) {}
                override suspend fun deletePlannedPaymentOccurrencesForProfile(profileId: String) {}
                override suspend fun deletePlannedPaymentsForProfile(profileId: String) {}
                override suspend fun deleteSavingsGoalEntriesForProfile(profileId: String) {}
                override suspend fun deleteSavingsGoalsForProfile(profileId: String) {}
                override suspend fun deleteLedgerEntriesForProfile(profileId: String) {}
                override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {}
                override suspend fun deleteTransactionsForProfile(profileId: String) {
                    throw IllegalStateException("Simulated FK failure")
                }
                override suspend fun deleteBudgetsForProfile(profileId: String) {}
                override suspend fun deleteAccountsForProfile(profileId: String) {}
                override suspend fun clearParentCategoriesForProfile(profileId: String) {}
                override suspend fun deleteCustomCategoriesForProfile(profileId: String) {}
            },
            preferencesRepository = prefsRepo
        )

        assertTrue(failingRepo.deleteProfile(p1.id).isFailure)
        assertEquals(2, profileDao.getCount())
        assertEquals(p1.id, prefsRepo.prefs.value.activeProfileId)
        assertEquals("INR", prefsRepo.prefs.value.defaultCurrencyCode)
    }

    @Test
    fun deleteProfile_switchesActiveProfileWhenDeletingActiveEmptyProfile() = runTest {
        val p1 = repository.createProfile("Personal", ProfileType.PERSONAL, null, null, "INR", true).getOrThrow()
        val p2 = repository.createProfile("Business", ProfileType.BUSINESS, null, null, "USD", false).getOrThrow()

        assertEquals(p1.id, prefsRepo.prefs.value.activeProfileId)
        repository.deleteProfile(p1.id).getOrThrow()

        assertEquals(p2.id, prefsRepo.prefs.value.activeProfileId)
        assertEquals("USD", prefsRepo.prefs.value.defaultCurrencyCode)
        assertEquals(1, profileDao.getCount())
    }
}
