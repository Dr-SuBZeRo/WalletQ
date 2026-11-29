package com.walletq.core.database

import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.HouseholdDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.HouseholdEntity
import com.walletq.core.database.entity.HouseholdMemberEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.repository.ProfileRepositoryImpl
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.OwnershipType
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

    private class FakeHouseholdDao : HouseholdDao {
        val households = mutableMapOf<String, HouseholdEntity>()
        val members = mutableListOf<HouseholdMemberEntity>()
        override suspend fun insert(household: HouseholdEntity) { households[household.id] = household }
        override suspend fun update(household: HouseholdEntity) { households[household.id] = household }
        override suspend fun delete(household: HouseholdEntity) { households.remove(household.id) }
        override suspend fun insertMember(member: HouseholdMemberEntity) { members.add(member) }
        override suspend fun deleteMember(householdId: String, profileId: String) {}
        override suspend fun getById(id: String): HouseholdEntity? = households[id]
        override fun getAllHouseholdsFlow(): Flow<List<HouseholdEntity>> = flowOf(households.values.toList())
        override fun getMembersForHouseholdFlow(householdId: String): Flow<List<HouseholdMemberEntity>> = flowOf(members.filter { it.householdId == householdId })
        override suspend fun getMembersForHousehold(householdId: String): List<HouseholdMemberEntity> = members.filter { it.householdId == householdId }
        override fun getHouseholdsForProfileFlow(profileId: String): Flow<List<HouseholdEntity>> = flowOf(emptyList())
        override suspend fun getMemberCount(householdId: String): Int = members.count { it.householdId == householdId }
        override suspend fun getHouseholdCount(): Int = households.size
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
        override fun getAccountsByHouseholdFlow(householdId: String): Flow<List<AccountEntity>> = flowOf(emptyList())
        override fun getPersonalAccountsByProfileFlow(profileId: String): Flow<List<AccountEntity>> = flowOf(emptyList())
        override fun getAllActiveAccountsFlow(): Flow<List<AccountEntity>> = flowOf(emptyList())
        override fun observeAllAccountsFlow(): Flow<List<AccountEntity>> = flowOf(emptyList())
        override fun observeAccountByIdFlow(id: String): Flow<AccountEntity?> = flowOf(null)
        override suspend fun findByNameInPersonalScope(profileId: String, name: String): AccountEntity? = null
        override suspend fun findByNameInHouseholdScope(householdId: String, name: String): AccountEntity? = null
        override suspend fun getCount(): Int = accounts.size
        override suspend fun updateCurrentBalance(id: String, balance: Long) {}
        override suspend fun setArchived(id: String, isArchived: Boolean) {}
    }

    private class FakeTransactionDao : TransactionDao {
        override suspend fun insert(transaction: TransactionEntity) {}
        override suspend fun insertAll(transactions: List<TransactionEntity>) {}
        override suspend fun update(transaction: TransactionEntity) {}
        override suspend fun getById(id: String): TransactionEntity? = null
        override fun getTransactionFlow(id: String): Flow<TransactionEntity?> = flowOf(null)
        override fun observeAll(): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeByAccount(accountId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeByProfile(profileId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeByHousehold(householdId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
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
    private lateinit var householdDao: FakeHouseholdDao
    private lateinit var accountDao: FakeAccountDao
    private lateinit var prefsRepo: FakePreferencesRepository
    private lateinit var repository: ProfileRepositoryImpl

    @Before
    fun setup() {
        profileDao = FakeProfileDao()
        householdDao = FakeHouseholdDao()
        accountDao = FakeAccountDao()
        prefsRepo = FakePreferencesRepository()
        val runner = object : TransactionRunner {
            override suspend fun <T> invoke(block: suspend () -> T): T = block()
        }
        repository = ProfileRepositoryImpl(
            transactionRunner = runner,
            profileDao = profileDao,
            householdDao = householdDao,
            currencyDao = FakeCurrencyDao(),
            accountDao = accountDao,
            transactionDao = FakeTransactionDao(),
            preferencesRepository = prefsRepo
        )
    }

    @Test
    fun createProfile_supportsAllFourTypesAndValidatesCustomLabel() = runTest {
        // Custom without label fails
        assertTrue(
            repository.createProfile("My Custom", ProfileType.CUSTOM, null, null, "INR", true).isFailure
        )

        // Household creates HouseholdEntity + OWNER member
        val hh = repository.createProfile("Family", ProfileType.HOUSEHOLD, null, null, "USD", true).getOrThrow()
        assertEquals(1, householdDao.households.size)
        assertEquals(1, householdDao.members.count { it.profileId == hh.id })
        assertEquals(hh.id, prefsRepo.prefs.value.activeProfileId)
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
    fun deleteProfile_refusesWhenProfileOwnsFinancialRecords() = runTest {
        val p1 = repository.createProfile("Personal", ProfileType.PERSONAL, null, null, "INR", true).getOrThrow()
        repository.createProfile("Business", ProfileType.BUSINESS, null, null, "USD", false).getOrThrow()

        accountDao.insert(
            AccountEntity("acc-1", p1.id, null, OwnershipType.PERSONAL, "Cash", AccountType.CASH, "INR", 0L, 0L, false, 1000L)
        )

        assertTrue(repository.deleteProfile(p1.id).isFailure)
    }
}
