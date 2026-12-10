package com.walletq.feature.budgets

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.BudgetDao
import com.walletq.core.database.dao.BudgetWithAllocations
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.repository.BudgetRepositoryImpl
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Budget
import com.walletq.core.model.BudgetCalculationEngine
import com.walletq.core.model.BudgetCategoryAllocation
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEntry
import com.walletq.core.model.Money
import com.walletq.core.model.ProfileType
import com.walletq.core.model.ReplacementResult
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.TransferDetails
import com.walletq.core.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class BudgetProfileIsolationTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private val alexProfile = ProfileEntity("alex-personal", "Alex Personal", ProfileType.PERSONAL, true, 1000L)
    private val sarahProfile = ProfileEntity("sarah-personal", "Sarah Personal", ProfileType.PERSONAL, false, 1000L)
    private val ssMedicalProfile = ProfileEntity("ss-medical", "SS Medical", ProfileType.BUSINESS, false, 1000L)

    private class InMemoryBudgetDao : BudgetDao {
        val budgets = MutableStateFlow<Map<String, BudgetEntity>>(emptyMap())
        val allocations = MutableStateFlow<Map<String, List<BudgetCategoryAllocationEntity>>>(emptyMap())

        override suspend fun insertBudget(budget: BudgetEntity) {
            budgets.value = budgets.value + (budget.id to budget)
        }

        override suspend fun updateBudget(budget: BudgetEntity) {
            budgets.value = budgets.value + (budget.id to budget)
        }

        override suspend fun insertAllocations(allocations: List<BudgetCategoryAllocationEntity>) {
            val current = this.allocations.value.toMutableMap()
            allocations.groupBy { it.budgetId }.forEach { (budgetId, list) ->
                current[budgetId] = current[budgetId].orEmpty() + list
            }
            this.allocations.value = current
        }

        override suspend fun deleteAllocationsForBudget(budgetId: String) {
            allocations.value = allocations.value - budgetId
        }

        override suspend fun deleteBudget(budgetId: String) {
            allocations.value = allocations.value - budgetId
            budgets.value = budgets.value - budgetId
        }

        override fun observeAllBudgetsWithAllocations(): Flow<List<BudgetWithAllocations>> =
            budgets.map { map ->
                map.values.map { b -> BudgetWithAllocations(b, allocations.value[b.id].orEmpty()) }
            }

        override suspend fun getBudgetWithAllocationsById(id: String): BudgetWithAllocations? =
            budgets.value[id]?.let { BudgetWithAllocations(it, allocations.value[id].orEmpty()) }

        override fun observeBudgetWithAllocationsById(id: String): Flow<BudgetWithAllocations?> =
            budgets.map { map -> map[id]?.let { BudgetWithAllocations(it, allocations.value[id].orEmpty()) } }

        override suspend fun setArchived(id: String, isArchived: Boolean, updatedAtEpochMs: Long) {
            budgets.value[id]?.let { existing ->
                budgets.value = budgets.value + (id to existing.copy(isArchived = isArchived, updatedAtEpochMs = updatedAtEpochMs))
            }
        }

        override suspend fun getCount(): Int = budgets.value.size
    }

    private class InMemoryCategoryDao(initial: List<CategoryEntity>) : CategoryDao {
        val categoriesFlow = MutableStateFlow(initial.associateBy { it.id })

        override suspend fun insert(category: CategoryEntity): Long {
            categoriesFlow.value = categoriesFlow.value + (category.id to category)
            return 1L
        }

        override suspend fun insertAll(categories: List<CategoryEntity>) {
            categoriesFlow.value = categoriesFlow.value + categories.associateBy { it.id }
        }

        override suspend fun update(category: CategoryEntity) {
            categoriesFlow.value = categoriesFlow.value + (category.id to category)
        }

        override suspend fun delete(category: CategoryEntity) {
            categoriesFlow.value = categoriesFlow.value - category.id
        }

        override suspend fun getById(id: String): CategoryEntity? = categoriesFlow.value[id]
        override fun observeAll(): Flow<List<CategoryEntity>> = categoriesFlow.map { it.values.toList() }
        override fun observeActive(): Flow<List<CategoryEntity>> = categoriesFlow.map { it.values.filter { c -> !c.isArchived } }
        override fun observeByType(type: TransactionType): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override fun observeSystemCategories(): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override fun observeByProfile(profileId: String): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override suspend fun setArchived(id: String, isArchived: Boolean) {
            categoriesFlow.value[id]?.let { c ->
                categoriesFlow.value = categoriesFlow.value + (id to c.copy(isArchived = isArchived))
            }
        }

        override suspend fun getCount(): Int = categoriesFlow.value.size
    }

    private class FakeCurrencyDao : CurrencyDao {
        override suspend fun insertAll(currencies: List<CurrencyEntity>) {}
        override suspend fun insert(currency: CurrencyEntity) {}
        override fun getAllCurrenciesFlow(): Flow<List<CurrencyEntity>> = flowOf(emptyList())
        override suspend fun getByCode(code: String): CurrencyEntity? =
            Currency.SUPPORTED_CURRENCIES.find { it.code == code }?.let {
                CurrencyEntity(it.code, it.displayName, it.symbol, it.decimalPlaces, it.code == "INR")
            }
        override fun getDefaultReportingCurrencyFlow(): Flow<CurrencyEntity?> = flowOf(null)
    }

    private class InMemoryProfileDao(initial: List<ProfileEntity>) : ProfileDao {
        val profilesFlow = MutableStateFlow(initial)
        override suspend fun insert(profile: ProfileEntity) {
            profilesFlow.value = profilesFlow.value + profile
        }
        override suspend fun update(profile: ProfileEntity) {}
        override suspend fun delete(profile: ProfileEntity) {
            profilesFlow.value = profilesFlow.value.filterNot { it.id == profile.id }
        }
        override suspend fun getById(id: String): ProfileEntity? = profilesFlow.value.find { it.id == id }
        override fun getAllProfilesFlow(): Flow<List<ProfileEntity>> = profilesFlow
        override fun getDefaultProfileFlow(): Flow<ProfileEntity?> = profilesFlow.map { list -> list.find { it.isDefault } }
        override fun observeByIdFlow(id: String): Flow<ProfileEntity?> = profilesFlow.map { list -> list.find { it.id == id } }
        override suspend fun clearDefaultFlags() {}
        override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {}
        override suspend fun getCount(): Int = profilesFlow.value.size
    }

    private class MutablePreferencesRepository(initialActiveId: String?) : PreferencesRepository {
        val prefs = MutableStateFlow(UserPreferences(activeProfileId = initialActiveId))
        override val userPreferencesFlow: Flow<UserPreferences> = prefs
        override suspend fun setThemeMode(themeMode: ThemeMode) {}
        override suspend fun setDynamicColor(enabled: Boolean) {}
        override suspend fun setDefaultCurrency(currencyCode: String) {}
        override suspend fun setActiveProfileId(profileId: String?) {
            prefs.value = prefs.value.copy(activeProfileId = profileId)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
    }

    private class FakeCategoryRepo(private val dao: InMemoryCategoryDao) : CategoryRepository {
        private fun CategoryEntity.toModel() = Category(
            id = id,
            name = name,
            transactionType = transactionType,
            iconIdentifier = iconIdentifier,
            colorIdentifier = colorIdentifier,
            profileId = profileId,
            isSystemCategory = isSystemCategory,
            isArchived = isArchived
        )
        override fun getCategories(): Flow<List<Category>> = dao.observeAll().map { it.map { e -> e.toModel() } }
        override fun getActiveCategories(): Flow<List<Category>> = dao.observeActive().map { it.map { e -> e.toModel() } }
        override fun getCategoriesByType(type: TransactionType): Flow<List<Category>> = flowOf(emptyList())
        override fun getCategoriesByProfile(profileId: String): Flow<List<Category>> = flowOf(emptyList())
        override suspend fun getCategoryById(id: String): Category? = dao.getById(id)?.toModel()
        override suspend fun createCategory(category: Category): Result<Unit> = Result.success(Unit)
        override suspend fun updateCategory(category: Category): Result<Unit> = Result.success(Unit)
        override suspend fun archiveCategory(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun unarchiveCategory(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteCategory(id: String): Result<Unit> = Result.success(Unit)
    }

    private class FakeTxRepo : TransactionRepository {
        val txsFlow = MutableStateFlow<List<Transaction>>(emptyList())
        override suspend fun recordTransaction(transaction: Transaction): Result<Transaction> = Result.success(transaction)
        override suspend fun reverseTransaction(transactionId: String, reason: String?): Result<Transaction> = Result.failure(UnsupportedOperationException())
        override suspend fun replaceTransaction(originalTransactionId: String, replacement: Transaction, reason: String?): Result<ReplacementResult> = Result.failure(UnsupportedOperationException())
        override suspend fun getTransactionById(id: String): Transaction? = null
        override fun getTransactionFlow(id: String): Flow<Transaction?> = flowOf(null)
        override fun getTransactions(): Flow<List<Transaction>> = txsFlow
        override fun getTransactionsByAccount(accountId: String): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getTransactionsByProfile(profileId: String): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getTransactionsByDateRange(startDateEpochMs: Long, endDateEpochMs: Long): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getTransactionsByType(type: TransactionType): Flow<List<Transaction>> = flowOf(emptyList())
        override fun searchTransactions(query: String): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getLedgerEntriesForAccount(accountId: String): Flow<List<LedgerEntry>> = flowOf(emptyList())
        override fun getLedgerEntriesForTransaction(transactionId: String): Flow<List<LedgerEntry>> = flowOf(emptyList())
        override suspend fun calculateAccountBalance(accountId: String): Long = 0L
        override suspend fun calculateBalanceAtTimestamp(accountId: String, timestampEpochMs: Long): Long = 0L
    }

    private lateinit var budgetDao: InMemoryBudgetDao
    private lateinit var categoryDao: InMemoryCategoryDao
    private lateinit var profileDao: InMemoryProfileDao
    private lateinit var preferencesRepo: MutablePreferencesRepository
    private lateinit var txRepo: FakeTxRepo
    private lateinit var budgetRepo: BudgetRepositoryImpl
    private lateinit var viewModel: BudgetViewModel

    private val currentMonth = YearMonth.now()
    private val boundaries = BudgetCalculationEngine.monthBoundaries(currentMonth)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        budgetDao = InMemoryBudgetDao()
        categoryDao = InMemoryCategoryDao(
            listOf(
                CategoryEntity("sys-groceries", "Groceries", TransactionType.EXPENSE, "cart", "#4CAF50", parentCategoryId = null, profileId = null, isSystemCategory = true, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("alex-groceries", "Groceries", TransactionType.EXPENSE, "cart", "#4CAF50", parentCategoryId = null, profileId = "alex-personal", isSystemCategory = false, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("sarah-groceries", "Groceries", TransactionType.EXPENSE, "cart", "#4CAF50", parentCategoryId = null, profileId = "sarah-personal", isSystemCategory = false, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("ss-groceries", "Groceries", TransactionType.EXPENSE, "cart", "#4CAF50", parentCategoryId = null, profileId = "ss-medical", isSystemCategory = false, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("sys-income", "Salary", TransactionType.INCOME, "cash", "#2196F3", parentCategoryId = null, profileId = null, isSystemCategory = true, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("alex-gym", "Alex Gym", TransactionType.EXPENSE, "fitness", "#FF9800", parentCategoryId = null, profileId = "alex-personal", isSystemCategory = false, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("alex-archived", "Alex Old Hobby", TransactionType.EXPENSE, "star", "#9E9E9E", parentCategoryId = null, profileId = "alex-personal", isSystemCategory = false, isArchived = true, createdAtEpochMs = 1000L),
                CategoryEntity("sarah-salon", "Sarah Salon", TransactionType.EXPENSE, "spa", "#E91E63", parentCategoryId = null, profileId = "sarah-personal", isSystemCategory = false, isArchived = false, createdAtEpochMs = 1000L),
                CategoryEntity("ss-pharma", "Medical Supplies", TransactionType.EXPENSE, "medical", "#009688", parentCategoryId = null, profileId = "ss-medical", isSystemCategory = false, isArchived = false, createdAtEpochMs = 1000L)
            )
        )
        profileDao = InMemoryProfileDao(listOf(alexProfile, sarahProfile, ssMedicalProfile))
        preferencesRepo = MutablePreferencesRepository("alex-personal")
        txRepo = FakeTxRepo()
        val runner = object : TransactionRunner {
            override suspend fun <T> invoke(block: suspend () -> T): T = block()
        }
        budgetRepo = BudgetRepositoryImpl(
            transactionRunner = runner,
            budgetDao = budgetDao,
            categoryDao = categoryDao,
            currencyDao = FakeCurrencyDao(),
            profileDao = profileDao
        )
        viewModel = BudgetViewModel(
            budgetRepository = budgetRepo,
            transactionRepository = txRepo,
            categoryRepository = FakeCategoryRepo(categoryDao),
            profileDao = profileDao,
            preferencesRepository = preferencesRepo
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun categoryPickerAndMap_strictlyIsolateThreeProfiles() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        // Alex Personal: sees profile-owned expense + alex-gym; never system template, sarah-salon, ss-pharma, or alex-archived
        assertEquals(listOf("alex-groceries", "alex-gym"), viewModel.uiState.value.expenseCategories.map { it.id })
        assertTrue(viewModel.uiState.value.categoriesById.containsKey("alex-archived"))
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("sys-groceries"))
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("sarah-salon"))
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("ss-pharma"))

        // Switch to Sarah Personal
        preferencesRepo.setActiveProfileId("sarah-personal")
        assertEquals("sarah-personal", viewModel.uiState.value.activeProfileId)
        assertEquals(listOf("sarah-groceries", "sarah-salon"), viewModel.uiState.value.expenseCategories.map { it.id })
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("alex-gym"))
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("ss-pharma"))

        // Switch to SS Medical
        preferencesRepo.setActiveProfileId("ss-medical")
        assertEquals("ss-medical", viewModel.uiState.value.activeProfileId)
        assertEquals(listOf("ss-groceries", "ss-pharma"), viewModel.uiState.value.expenseCategories.map { it.id })
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("alex-gym"))
        assertFalse(viewModel.uiState.value.categoriesById.containsKey("sarah-salon"))

        job.cancel()
    }

    @Test
    fun staleActiveProfileId_recoversSafelyToDefaultProfile() = runTest {
        preferencesRepo.setActiveProfileId("deleted-profile-id")
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertEquals("alex-personal", viewModel.uiState.value.activeProfileId)
        assertEquals(listOf("alex-groceries", "alex-gym"), viewModel.uiState.value.expenseCategories.map { it.id })

        job.cancel()
    }

    @Test
    fun profileSwitching_dismissesOpenBudgetFormAndRejectsCrossProfileOperations() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        // Create budget in Alex Personal
        viewModel.openCreateBudgetSheet()
        assertTrue(viewModel.uiState.value.isFormSheetOpen)
        viewModel.onNameChanged("Alex Monthly")
        viewModel.onAllocatedAmountChanged("5000")
        viewModel.addCategoryAllocation("alex-gym")
        // Attempting to add Sarah's category directly is rejected
        viewModel.addCategoryAllocation("sarah-salon")
        assertNotNull(viewModel.formState.value.validationError)

        val gymAllocId = viewModel.formState.value.categoryAllocations.first().id
        viewModel.updateCategoryAllocationAmount(gymAllocId, "1500")
        viewModel.submitBudgetForm()
        assertFalse(viewModel.uiState.value.isFormSheetOpen)
        assertEquals(1, viewModel.uiState.value.budgetSummaries.size)
        val alexBudget = viewModel.uiState.value.budgetSummaries.first().budget

        // Open edit sheet in Alex Personal, then switch to Sarah Personal -> sheet must auto-dismiss
        viewModel.openEditBudgetSheet(alexBudget)
        assertTrue(viewModel.uiState.value.isFormSheetOpen)
        preferencesRepo.setActiveProfileId("sarah-personal")
        assertFalse(viewModel.uiState.value.isFormSheetOpen)
        assertNull(viewModel.formState.value.editingBudgetId)
        assertEquals(0, viewModel.uiState.value.budgetSummaries.size)

        // Sarah cannot open edit sheet for Alex's budget or archive it
        viewModel.openEditBudgetSheet(alexBudget)
        assertFalse(viewModel.uiState.value.isFormSheetOpen)
        viewModel.archiveBudget(alexBudget.id)
        assertFalse(budgetRepo.getBudgetById(alexBudget.id, "alex-personal").getOrThrow().isArchived)

        // Repository rejects cross-profile mutations and cross-profile categories
        assertTrue(budgetRepo.getBudgetById(alexBudget.id, "sarah-personal").isFailure)
        assertTrue(budgetRepo.updateBudget(alexBudget.copy(name = "Hijacked"), "ss-medical").isFailure)
        assertTrue(
            budgetRepo.createBudget(
                Budget(
                    id = "b-sarah-bad",
                    name = "Bad Cross Category",
                    period = BudgetPeriod.MONTHLY,
                    startDateEpochMs = boundaries.first,
                    endDateEpochMs = boundaries.second,
                    currency = Currency.INR,
                    allocatedAmountMinorUnits = 10000L,
                    profileId = "sarah-personal",
                    createdAtEpochMs = 1000L,
                    updatedAtEpochMs = 1000L,
                    categoryAllocations = listOf(BudgetCategoryAllocation("a-bad", "b-sarah-bad", "ss-pharma", 5000L))
                ),
                requesterProfileId = "sarah-personal"
            ).isFailure
        )

        job.cancel()
    }

    @Test
    fun budgetCalculations_excludeIncomeTransfersReversalsAndOtherProfiles() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        val midMonth = boundaries.first + 86_400_000L
        budgetRepo.createBudget(
            Budget(
                id = "b-ss",
                name = "SS Medical Ops",
                period = BudgetPeriod.MONTHLY,
                startDateEpochMs = boundaries.first,
                endDateEpochMs = boundaries.second,
                currency = Currency.INR,
                allocatedAmountMinorUnits = 100_000L, // ₹ 1,000.00
                profileId = "ss-medical",
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth,
                categoryAllocations = listOf(BudgetCategoryAllocation("a-ss", "b-ss", "ss-pharma", 60_000L))
            ),
            requesterProfileId = "ss-medical"
        ).getOrThrow()

        txRepo.txsFlow.value = listOf(
            // Eligible SS Medical expense
            Transaction(
                id = "tx-ss-1",
                type = TransactionType.EXPENSE,
                amount = Money(25_000L, Currency.INR),
                accountId = "acc-ss",
                categoryId = "ss-pharma",
                transactionDateEpochMs = midMonth,
                description = "Syringes",
                ownerProfileId = "ss-medical",
                status = TransactionStatus.POSTED,
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth
            ),
            // SS Medical Income (excluded)
            Transaction(
                id = "tx-ss-inc",
                type = TransactionType.INCOME,
                amount = Money(90_000L, Currency.INR),
                accountId = "acc-ss",
                categoryId = "sys-income",
                transactionDateEpochMs = midMonth,
                description = "Clinic revenue",
                ownerProfileId = "ss-medical",
                status = TransactionStatus.POSTED,
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth
            ),
            // SS Medical Transfer (excluded)
            Transaction(
                id = "tx-ss-trf",
                type = TransactionType.TRANSFER,
                amount = Money(40_000L, Currency.INR),
                accountId = "acc-ss",
                categoryId = null,
                transactionDateEpochMs = midMonth,
                description = "Bank transfer",
                ownerProfileId = "ss-medical",
                status = TransactionStatus.POSTED,
                transferDetails = TransferDetails("acc-ss-2", Money(40_000L, Currency.INR)),
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth
            ),
            // Reversed original + compensating reversal (both excluded)
            Transaction(
                id = "tx-ss-rev-orig",
                type = TransactionType.EXPENSE,
                amount = Money(15_000L, Currency.INR),
                accountId = "acc-ss",
                categoryId = "ss-pharma",
                transactionDateEpochMs = midMonth,
                description = "Wrong entry",
                ownerProfileId = "ss-medical",
                status = TransactionStatus.REVERSED,
                reversalTransactionId = "tx-ss-rev-comp",
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth
            ),
            Transaction(
                id = "tx-ss-rev-comp",
                type = TransactionType.EXPENSE,
                amount = Money(15_000L, Currency.INR),
                accountId = "acc-ss",
                categoryId = "ss-pharma",
                transactionDateEpochMs = midMonth + 1000L,
                description = "Reversal",
                ownerProfileId = "ss-medical",
                status = TransactionStatus.POSTED,
                originalTransactionId = "tx-ss-rev-orig",
                createdAtEpochMs = midMonth + 1000L,
                updatedAtEpochMs = midMonth + 1000L
            ),
            // Alex Personal & Sarah Personal expenses (excluded from SS Medical)
            Transaction(
                id = "tx-alex-1",
                type = TransactionType.EXPENSE,
                amount = Money(50_000L, Currency.INR),
                accountId = "acc-alex",
                categoryId = "alex-gym",
                transactionDateEpochMs = midMonth,
                description = "Alex Gym",
                ownerProfileId = "alex-personal",
                status = TransactionStatus.POSTED,
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth
            ),
            Transaction(
                id = "tx-sarah-1",
                type = TransactionType.EXPENSE,
                amount = Money(30_000L, Currency.INR),
                accountId = "acc-sarah",
                categoryId = "sarah-salon",
                transactionDateEpochMs = midMonth,
                description = "Sarah Salon",
                ownerProfileId = "sarah-personal",
                status = TransactionStatus.POSTED,
                createdAtEpochMs = midMonth,
                updatedAtEpochMs = midMonth
            )
        )

        preferencesRepo.setActiveProfileId("ss-medical")
        val summaries = viewModel.uiState.value.budgetSummaries
        assertEquals(1, summaries.size)
        val ssSummary = summaries.first()
        assertEquals(25_000L, ssSummary.actualSpendingMinorUnits)
        assertEquals(75_000L, ssSummary.remainingMinorUnits)
        assertEquals(25_000L, ssSummary.categorySummaries.first().actualSpendingMinorUnits)

        job.cancel()
    }

    @Test
    fun historicalBudgetWithArchivedCategory_preservesUpdateWhileBlockingNewArchivedAllocation() = runTest {
        val historical = Budget(
            id = "b-hist",
            name = "Historical Alex",
            period = BudgetPeriod.MONTHLY,
            startDateEpochMs = boundaries.first,
            endDateEpochMs = boundaries.second,
            currency = Currency.INR,
            allocatedAmountMinorUnits = 50_000L,
            profileId = "alex-personal",
            createdAtEpochMs = 1000L,
            updatedAtEpochMs = 1000L,
            categoryAllocations = listOf(BudgetCategoryAllocation("a-hist", "b-hist", "alex-archived", 20_000L))
        )
        // Simulate existing historical record already in DB before category was archived
        budgetDao.insertBudget(
            BudgetEntity("b-hist", "Historical Alex", BudgetPeriod.MONTHLY, boundaries.first, boundaries.second, "INR", 50_000L, "alex-personal", false, 1000L, 1000L)
        )
        budgetDao.insertAllocations(listOf(BudgetCategoryAllocationEntity("a-hist", "b-hist", "alex-archived", 20_000L)))

        // Updating existing historical budget preserves its existing archived allocation
        assertTrue(budgetRepo.updateBudget(historical.copy(name = "Historical Alex Renamed"), "alex-personal").isSuccess)

        // Creating a brand-new budget with an archived category is rejected
        val newWithArchived = historical.copy(
            id = "b-new-arch",
            categoryAllocations = listOf(BudgetCategoryAllocation("a-new", "b-new-arch", "alex-archived", 10_000L))
        )
        assertTrue(budgetRepo.createBudget(newWithArchived, "alex-personal").isFailure)
    }
}
