package com.walletq.feature.activity

import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.AccountType
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEntry
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.Money
import com.walletq.core.model.ReplacementResult
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.UserPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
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
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeTransactionRepository : TransactionRepository {
        val transactionsFlow = MutableStateFlow<List<Transaction>>(emptyList())
        val ledgerEntriesFlow = MutableStateFlow<List<LedgerEntry>>(emptyList())
        val recordedTransactions = mutableListOf<Transaction>()
        val reversedIds = mutableListOf<Pair<String, String?>>()
        var pendingRecordGate: CompletableDeferred<Unit>? = null
        var nextRecordError: Throwable? = null

        override suspend fun recordTransaction(transaction: Transaction): Result<Transaction> {
            pendingRecordGate?.await()
            nextRecordError?.let { return Result.failure(it) }
            recordedTransactions.add(transaction)
            transactionsFlow.value = listOf(transaction) + transactionsFlow.value
            return Result.success(transaction)
        }

        override suspend fun reverseTransaction(transactionId: String, reason: String?): Result<Transaction> {
            reversedIds.add(transactionId to reason)
            val original = transactionsFlow.value.find { it.id == transactionId }
                ?: return Result.failure(IllegalArgumentException("Not found"))
            val updatedOriginal = original.copy(
                status = TransactionStatus.REVERSED,
                reversalTransactionId = "rev-$transactionId"
            )
            val reversalTx = original.copy(
                id = "rev-$transactionId",
                originalTransactionId = transactionId,
                description = "Reversal: ${original.description}"
            )
            transactionsFlow.value = transactionsFlow.value.map {
                if (it.id == transactionId) updatedOriginal else it
            } + reversalTx
            return Result.success(reversalTx)
        }

        override suspend fun replaceTransaction(
            originalTransactionId: String,
            replacement: Transaction,
            reason: String?
        ): Result<ReplacementResult> = Result.failure(UnsupportedOperationException())

        override suspend fun getTransactionById(id: String): Transaction? =
            transactionsFlow.value.find { it.id == id }

        override fun getTransactionFlow(id: String): Flow<Transaction?> =
            transactionsFlow.map { list -> list.find { it.id == id } }

        override fun getTransactions(): Flow<List<Transaction>> = transactionsFlow
        override fun getTransactionsByAccount(accountId: String): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getTransactionsByProfile(profileId: String): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getTransactionsByDateRange(startDateEpochMs: Long, endDateEpochMs: Long): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getTransactionsByType(type: TransactionType): Flow<List<Transaction>> = flowOf(emptyList())
        override fun searchTransactions(query: String): Flow<List<Transaction>> = flowOf(emptyList())
        override fun getLedgerEntriesForAccount(accountId: String): Flow<List<LedgerEntry>> = flowOf(emptyList())
        override fun getLedgerEntriesForTransaction(transactionId: String): Flow<List<LedgerEntry>> =
            ledgerEntriesFlow.map { list -> list.filter { it.transactionId == transactionId } }
        override suspend fun calculateAccountBalance(accountId: String): Long = 0L
        override suspend fun calculateBalanceAtTimestamp(accountId: String, timestampEpochMs: Long): Long = 0L
    }

    private class FakeCategoryRepository : CategoryRepository {
        val categoriesFlow = MutableStateFlow<List<Category>>(emptyList())
        override fun getCategories(): Flow<List<Category>> = categoriesFlow
        override fun getActiveCategories(): Flow<List<Category>> = categoriesFlow.map { it.filter { c -> !c.isArchived } }
        override fun getCategoriesByType(type: TransactionType): Flow<List<Category>> = flowOf(emptyList())
        override fun getCategoriesByProfile(profileId: String): Flow<List<Category>> = flowOf(emptyList())
        override suspend fun getCategoryById(id: String): Category? = categoriesFlow.value.find { it.id == id }
        override suspend fun createCategory(category: Category): Result<Unit> = Result.success(Unit)
        override suspend fun updateCategory(category: Category): Result<Unit> = Result.success(Unit)
        override suspend fun archiveCategory(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun unarchiveCategory(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteCategory(id: String): Result<Unit> = Result.success(Unit)
    }

    private class FakeAccountDao : AccountDao {
        val accountsFlow = MutableStateFlow<List<AccountEntity>>(emptyList())
        override suspend fun insert(account: AccountEntity) {}
        override suspend fun update(account: AccountEntity) {}
        override suspend fun delete(account: AccountEntity) {}
        override suspend fun getById(id: String): AccountEntity? = accountsFlow.value.find { it.id == id }
        override fun getAccountsByProfileFlow(profileId: String): Flow<List<AccountEntity>> = flowOf(emptyList())
        override fun getAllActiveAccountsFlow(): Flow<List<AccountEntity>> = accountsFlow.map { it.filter { a -> !a.isArchived } }
        override fun observeAllAccountsFlow(): Flow<List<AccountEntity>> = accountsFlow
        override fun observeAccountByIdFlow(id: String): Flow<AccountEntity?> = accountsFlow.map { list -> list.find { it.id == id } }
        override suspend fun findByNameInProfile(profileId: String, name: String): AccountEntity? = null
        override suspend fun getCount(): Int = accountsFlow.value.size
        override suspend fun getMaxSortOrder(profileId: String): Int =
            accountsFlow.value.filter { it.profileId == profileId && !it.isArchived }.maxOfOrNull { it.sortOrder } ?: -1
        override suspend fun setSortOrder(id: String, sortOrder: Int) {}
        override suspend fun updateCurrentBalance(id: String, balance: Long) {}
        override suspend fun setArchived(id: String, isArchived: Boolean) {}
    }

    private class FakeProfileDao : ProfileDao {
        val defaultProfile = ProfileEntity("default-personal", "Personal", com.walletq.core.model.ProfileType.PERSONAL, true, 1000L)
        val otherProfile = ProfileEntity("other-profile", "Business", com.walletq.core.model.ProfileType.BUSINESS, false, 1000L)
        val profilesFlow = MutableStateFlow(listOf(defaultProfile, otherProfile))
        override suspend fun insert(profile: ProfileEntity) {}
        override suspend fun update(profile: ProfileEntity) {}
        override suspend fun delete(profile: ProfileEntity) {}
        override suspend fun getById(id: String): ProfileEntity? = profilesFlow.value.find { it.id == id }
        override fun getAllProfilesFlow(): Flow<List<ProfileEntity>> = profilesFlow
        override fun getDefaultProfileFlow(): Flow<ProfileEntity?> = flowOf(defaultProfile)
        override fun observeByIdFlow(id: String): Flow<ProfileEntity?> = flowOf(defaultProfile)
        override suspend fun clearDefaultFlags() {}
        override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {}
        override suspend fun getCount(): Int = profilesFlow.value.size
    }

    private class FakePreferencesRepository : PreferencesRepository {
        val prefs = MutableStateFlow(UserPreferences(activeProfileId = "default-personal"))
        override val userPreferencesFlow: Flow<UserPreferences> = prefs
        override suspend fun setThemeMode(themeMode: ThemeMode) {}
        override suspend fun setDynamicColor(enabled: Boolean) {}
        override suspend fun setDefaultCurrency(currencyCode: String) {
            prefs.value = prefs.value.copy(defaultCurrencyCode = currencyCode)
        }
        override suspend fun setActiveProfileId(profileId: String?) {
            prefs.value = prefs.value.copy(activeProfileId = profileId)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
    }

    private class FakeExchangeRateDao : ExchangeRateDao {
        val rates = mutableMapOf<Pair<String, String>, ExchangeRateEntity>()
        override suspend fun insert(rate: ExchangeRateEntity) {
            rates[rate.baseCurrencyCode to rate.targetCurrencyCode] = rate
        }
        override suspend fun insertAll(rates: List<ExchangeRateEntity>) {}
        override suspend fun getLatestRate(baseCode: String, targetCode: String): ExchangeRateEntity? =
            rates[baseCode to targetCode]
        override suspend fun getById(id: String): ExchangeRateEntity? =
            rates.values.find { it.id == id }
        override suspend fun getEffectiveRate(baseCode: String, targetCode: String, asOfEpochMs: Long): ExchangeRateEntity? =
            rates[baseCode to targetCode]?.takeIf { it.timestampEpochMs <= asOfEpochMs }
        override suspend fun deleteById(id: String) {}
        override fun getRateHistoryFlow(baseCode: String, targetCode: String): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
        override fun getAllRatesFlow(): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
    }

    private lateinit var txRepo: FakeTransactionRepository
    private lateinit var catRepo: FakeCategoryRepository
    private lateinit var accountDao: FakeAccountDao
    private lateinit var profileDao: FakeProfileDao
    private lateinit var exchangeRateDao: FakeExchangeRateDao
    private lateinit var preferencesRepository: FakePreferencesRepository
    private lateinit var viewModel: TransactionViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        txRepo = FakeTransactionRepository()
        catRepo = FakeCategoryRepository()
        accountDao = FakeAccountDao()
        profileDao = FakeProfileDao()
        exchangeRateDao = FakeExchangeRateDao()
        preferencesRepository = FakePreferencesRepository()

        accountDao.accountsFlow.value = listOf(
            AccountEntity(
                id = "acc-inr",
                profileId = "default-personal",
                name = "Main INR",
                type = AccountType.BANK,
                currencyCode = "INR",
                initialBalanceMinorUnits = 100000L,
                currentBalanceMinorUnits = 100000L,
                isArchived = false,
                createdAtEpochMs = 1000L
            ),
            AccountEntity(
                id = "acc-jpy",
                profileId = "default-personal",
                name = "Travel JPY",
                type = AccountType.CASH,
                currencyCode = "JPY",
                initialBalanceMinorUnits = 50000L,
                currentBalanceMinorUnits = 50000L,
                isArchived = false,
                createdAtEpochMs = 1000L
            ),
            AccountEntity(
                id = "acc-savings-inr",
                profileId = "default-personal",
                name = "Savings INR",
                type = AccountType.SAVINGS,
                currencyCode = "INR",
                initialBalanceMinorUnits = 500000L,
                currentBalanceMinorUnits = 500000L,
                isArchived = false,
                createdAtEpochMs = 1000L
            )
        )

        catRepo.categoriesFlow.value = listOf(
            Category("cat-food", "Food", TransactionType.EXPENSE, "restaurant", "#FF5722", isSystemCategory = true),
            Category("cat-salary", "Salary", TransactionType.INCOME, "work", "#4CAF50", isSystemCategory = true),
            Category("cat-personal-hobby", "Hobby", TransactionType.EXPENSE, "spa", "#009688", profileId = "default-personal", isSystemCategory = false),
            Category("cat-other-profile", "Other Profile Rent", TransactionType.EXPENSE, "home", "#795548", profileId = "other-profile", isSystemCategory = false)
        )

        val fakeTagRepo = object : com.walletq.core.database.repository.TagRepository {
            override fun observeTagsForProfile(profileId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.walletq.core.model.TransactionTag>())
            override fun observeActiveTagsForProfile(profileId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.walletq.core.model.TransactionTag>())
            override fun observeTagsWithCountsForProfile(profileId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.walletq.core.model.TransactionTagWithCount>())
            override fun observeTagsByTransactionForProfile(profileId: String) = kotlinx.coroutines.flow.flowOf(emptyMap<String, List<com.walletq.core.model.TransactionTag>>())
            override suspend fun getTagsForTransaction(transactionId: String) = emptyList<com.walletq.core.model.TransactionTag>()
            override suspend fun createTag(profileId: String, name: String) = Result.failure<com.walletq.core.model.TransactionTag>(UnsupportedOperationException())
            override suspend fun renameTag(tagId: String, profileId: String, newName: String) = Result.failure<com.walletq.core.model.TransactionTag>(UnsupportedOperationException())
            override suspend fun archiveTag(tagId: String, profileId: String) = Result.failure<com.walletq.core.model.TransactionTag>(UnsupportedOperationException())
            override suspend fun restoreTag(tagId: String, profileId: String) = Result.failure<com.walletq.core.model.TransactionTag>(UnsupportedOperationException())
            override suspend fun deleteTag(tagId: String, profileId: String, forceDeleteAssociations: Boolean) = Result.success(Unit)
            override suspend fun setTransactionTags(transactionId: String, tagIds: List<String>, activeProfileId: String) = Result.success(Unit)
        }

        viewModel = TransactionViewModel(
            transactionRepository = txRepo,
            categoryRepository = catRepo,
            tagRepository = fakeTagRepo,
            accountDao = accountDao,
            profileDao = profileDao,
            exchangeRateDao = exchangeRateDao,
            preferencesRepository = preferencesRepository
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun incomeAndExpenseFormValidation_rejectsZeroNegativeDecimalMismatchAndBlankDescription() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        viewModel.openAddTransactionSheet(TransactionType.EXPENSE)
        viewModel.onFormAccountSelected("acc-jpy")
        viewModel.onFormDescriptionChanged("Sushi")

        // JPY cannot have decimals
        viewModel.onFormAmountChanged("500.5")
        viewModel.submitIncomeOrExpense()
        assertEquals("JPY does not support decimal places.", viewModel.transactionFormState.value.validationError)
        assertTrue(txRepo.recordedTransactions.isEmpty())

        // Zero amount rejected
        viewModel.onFormAmountChanged("0")
        viewModel.submitIncomeOrExpense()
        assertEquals("Amount must be greater than zero.", viewModel.transactionFormState.value.validationError)

        // Blank description rejected
        viewModel.onFormAmountChanged("1500")
        viewModel.onFormDescriptionChanged("   ")
        viewModel.submitIncomeOrExpense()
        assertEquals("Please enter a description.", viewModel.transactionFormState.value.validationError)

        // Valid submission succeeds
        viewModel.onFormDescriptionChanged("Tokyo Lunch")
        viewModel.submitIncomeOrExpense()
        assertEquals(1, txRepo.recordedTransactions.size)
        assertEquals(1500L, txRepo.recordedTransactions[0].amount.minorUnits)
        assertEquals(Currency.JPY, txRepo.recordedTransactions[0].amount.currency)
        assertEquals(ActiveActivitySheet.NONE, viewModel.uiState.value.activeSheet)

    }

    @Test
    fun profileCategoryValidation_allowsOwnAndSystemCategoriesAndRejectsOtherProfileCategories() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        viewModel.openAddTransactionSheet(TransactionType.EXPENSE)
        viewModel.onFormAccountSelected("acc-savings-inr")

        val savingsAccount = viewModel.uiState.value.accountsById["acc-savings-inr"]!!
        val personalCat = viewModel.uiState.value.categoriesById["cat-personal-hobby"]!!
        assertNull(viewModel.uiState.value.categoriesById["cat-other-profile"])
        val otherProfileCat = Category("cat-other-profile", "Other Profile Rent", TransactionType.EXPENSE, "home", "#795548", profileId = "other-profile", isSystemCategory = false)
        assertTrue(viewModel.isCategoryValidForAccount(personalCat, savingsAccount))
        assertFalse(viewModel.isCategoryValidForAccount(otherProfileCat, savingsAccount))

        viewModel.onFormCategorySelected("cat-personal-hobby")
        viewModel.onFormAmountChanged("12000.00")
        viewModel.onFormDescriptionChanged("Monthly Hobby")
        viewModel.submitIncomeOrExpense()

        assertEquals(1, txRepo.recordedTransactions.size)
        val recorded = txRepo.recordedTransactions[0]
        assertEquals("default-personal", recorded.ownerProfileId)
        assertEquals("cat-personal-hobby", recorded.categoryId)
    }

    @Test
    fun transferValidation_preventsSameAccountAndMissingExchangeRate() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        viewModel.openTransferSheet()
        viewModel.onTransferSourceAccountSelected("acc-inr")
        viewModel.onTransferDestinationAccountSelected("acc-inr")
        viewModel.onTransferAmountChanged("100.00")
        viewModel.submitTransfer()

        assertEquals("Source and destination accounts must be different.", viewModel.transferFormState.value.validationError)
        assertTrue(txRepo.recordedTransactions.isEmpty())

        // Cross-currency without rate fails
        viewModel.onTransferDestinationAccountSelected("acc-jpy")
        assertTrue(viewModel.transferFormState.value.isCrossCurrency)
        viewModel.submitTransfer()

        assertEquals("Exchange rate is required for cross-currency transfers.", viewModel.transferFormState.value.validationError)
        assertTrue(txRepo.recordedTransactions.isEmpty())

        // Enter manual rate: 1 INR = 1.85 JPY => 100.00 INR = 185 JPY
        viewModel.onTransferExchangeRateChanged("1.85")
        assertEquals(185L, viewModel.transferFormState.value.destinationPreview?.minorUnits)

        viewModel.submitTransfer()
        assertEquals(1, txRepo.recordedTransactions.size)
        val transfer = txRepo.recordedTransactions[0]
        assertEquals(TransactionType.TRANSFER, transfer.type)
        assertEquals(10000L, transfer.amount.minorUnits)
        assertEquals(185L, transfer.transferDetails?.destinationAmount?.minorUnits)
        assertEquals(0, BigDecimal("1.85").compareTo(transfer.transferDetails?.appliedExchangeRate))

    }

    @Test
    fun duplicateSubmissionPrevention_blocksConcurrentSubmitCalls() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        val gate = CompletableDeferred<Unit>()
        txRepo.pendingRecordGate = gate

        viewModel.openAddTransactionSheet(TransactionType.INCOME)
        viewModel.onFormAccountSelected("acc-inr")
        viewModel.onFormAmountChanged("5000.00")
        viewModel.onFormDescriptionChanged("Salary")

        // First submit starts and suspends on gate
        viewModel.submitIncomeOrExpense()
        assertTrue(viewModel.transactionFormState.value.isSubmitting)

        // Second rapid tap while submitting must be ignored
        viewModel.submitIncomeOrExpense()

        gate.complete(Unit)
        assertFalse(viewModel.transactionFormState.value.isSubmitting)
        assertEquals(1, txRepo.recordedTransactions.size)

    }

    @Test
    fun reversalWorkflow_reversesPostedTransaction() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        val tx = Transaction(
            id = "tx-1",
            type = TransactionType.EXPENSE,
            amount = Money(25000L, Currency.INR),
            accountId = "acc-inr",
            categoryId = "cat-food",
            transactionDateEpochMs = System.currentTimeMillis(),
            description = "Dinner",
            ownerProfileId = "default-personal",
            createdAtEpochMs = 1000L,
            updatedAtEpochMs = 1000L
        )
        txRepo.transactionsFlow.value = listOf(tx)
        txRepo.ledgerEntriesFlow.value = listOf(
            LedgerEntry("le-1", "tx-1", "acc-inr", -25000L, Currency.INR, LedgerEntryType.DEBIT, 1000L)
        )

        viewModel.openTransactionDetails("tx-1")
        assertNotNull(viewModel.uiState.value.selectedTransaction)
        assertEquals(1, viewModel.uiState.value.selectedTransactionLedgerEntries.size)

        viewModel.reverseSelectedTransaction("Duplicate charge")
        assertEquals(1, txRepo.reversedIds.size)
        assertEquals("tx-1" to "Duplicate charge", txRepo.reversedIds[0])
        assertEquals(TransactionStatus.REVERSED, viewModel.uiState.value.selectedTransaction?.status)

        // Calling reversal again on REVERSED transaction is a no-op
        viewModel.reverseSelectedTransaction("Again")
        assertEquals(1, txRepo.reversedIds.size)

    }

    @Test
    fun transactionHistoryFilters_filterBySearchTypeAccountAndDate() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

        val now = System.currentTimeMillis()
        val tenDaysAgo = now - (10L * 24 * 60 * 60 * 1000)

        val t1 = Transaction(
            id = "t1",
            type = TransactionType.EXPENSE,
            amount = Money(5000L, Currency.INR),
            accountId = "acc-inr",
            categoryId = "cat-food",
            transactionDateEpochMs = now,
            description = "Coffee Shop",
            ownerProfileId = "default-personal",
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        val t2 = Transaction(
            id = "t2",
            type = TransactionType.INCOME,
            amount = Money(100000L, Currency.INR),
            accountId = "acc-savings-inr",
            categoryId = "cat-salary",
            transactionDateEpochMs = tenDaysAgo,
            description = "Monthly Bonus",
            ownerProfileId = "default-personal",
            createdAtEpochMs = tenDaysAgo,
            updatedAtEpochMs = tenDaysAgo
        )
        txRepo.transactionsFlow.value = listOf(t1, t2)

        assertEquals(2, viewModel.uiState.value.transactions.size)

        // Search filter
        viewModel.onSearchQueryChanged("Coffee")
        assertEquals(listOf("t1"), viewModel.uiState.value.transactions.map { it.id })
        viewModel.clearFilters()

        // Type filter
        viewModel.onTypeFilterChanged(TransactionType.INCOME)
        assertEquals(listOf("t2"), viewModel.uiState.value.transactions.map { it.id })
        viewModel.clearFilters()

        // Account filter
        viewModel.onAccountFilterChanged("acc-inr")
        assertEquals(listOf("t1"), viewModel.uiState.value.transactions.map { it.id })
        viewModel.clearFilters()

        // Date filter (TODAY excludes tenDaysAgo and future-dated transactions)
        val twoDaysFuture = now + (2L * 24 * 60 * 60 * 1000)
        val tFuture = t1.copy(id = "t3", transactionDateEpochMs = twoDaysFuture, description = "Future Tx")
        txRepo.transactionsFlow.value = listOf(t1, t2, tFuture)

        viewModel.onDateRangeFilterChanged(DateRangeFilter.TODAY)
        assertEquals(listOf("t1"), viewModel.uiState.value.transactions.map { it.id })
    }

    @Test
    fun archivedAccounts_excludedFromSelectorsButPreservedInAccountsById() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
        accountDao.accountsFlow.value = listOf(
            AccountEntity(
                id = "acc-active",
                profileId = "default-personal",
                    name = "Active Bank",
                type = AccountType.BANK,
                currencyCode = "INR",
                initialBalanceMinorUnits = 10000L,
                currentBalanceMinorUnits = 10000L,
                isArchived = false,
                createdAtEpochMs = 1000L
            ),
            AccountEntity(
                id = "acc-archived",
                profileId = "default-personal",
                    name = "Archived Wallet",
                type = AccountType.CASH,
                currencyCode = "INR",
                initialBalanceMinorUnits = 5000L,
                currentBalanceMinorUnits = 5000L,
                isArchived = true,
                createdAtEpochMs = 1000L
            )
        )

        val state = viewModel.uiState.value
        assertEquals(listOf("acc-active"), state.accounts.map { it.id })
        assertNotNull(state.accountsById["acc-archived"])
        assertEquals("Archived Wallet", state.accountsById["acc-archived"]?.name)

        job.cancel()
    }

    @Test
    fun categoryFilterAndMonthlySummary_computeAccuratelyAndTrackActiveCount() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        val now = System.currentTimeMillis()
        val incTx = Transaction(
            id = "tx-inc",
            type = TransactionType.INCOME,
            amount = Money(50000L, Currency.INR),
            accountId = "acc-inr",
            categoryId = "cat-salary",
            transactionDateEpochMs = now,
            description = "Payday",
            ownerProfileId = "default-personal",
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        val expTx = Transaction(
            id = "tx-exp",
            type = TransactionType.EXPENSE,
            amount = Money(12000L, Currency.INR),
            accountId = "acc-inr",
            categoryId = "cat-food",
            transactionDateEpochMs = now,
            description = "Lunch",
            ownerProfileId = "default-personal",
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        val trfTx = Transaction(
            id = "tx-trf",
            type = TransactionType.TRANSFER,
            amount = Money(10000L, Currency.INR),
            accountId = "acc-inr",
            categoryId = null,
            transactionDateEpochMs = now,
            description = "Transfer",
            ownerProfileId = "default-personal",
            transferDetails = com.walletq.core.model.TransferDetails("acc-savings-inr", Money(10000L, Currency.INR)),
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        txRepo.transactionsFlow.value = listOf(incTx, expTx, trfTx)

        val summary = viewModel.uiState.value.monthlySummary
        assertNotNull(summary)
        assertEquals(50000L, summary?.incomeMinorUnits)
        assertEquals(12000L, summary?.expenseMinorUnits)
        assertEquals(38000L, summary?.netCashFlowMinorUnits)

        viewModel.onCategoryFilterChanged("cat-food")
        assertEquals(1, viewModel.uiState.value.filterState.activeFilterCount)
        assertEquals(listOf("tx-exp"), viewModel.uiState.value.transactions.map { it.id })

        viewModel.clearFilters()
        assertEquals(0, viewModel.uiState.value.filterState.activeFilterCount)
        assertEquals(3, viewModel.uiState.value.transactions.size)

        job.cancel()
    }

    @Test
    fun profileSwitching_isolatesTransactionsAccountsAndCustomCategories() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        val otherAccount = AccountEntity(
            id = "acc-other",
            profileId = "other-profile",
            name = "Business Bank",
            type = AccountType.BANK,
            currencyCode = "INR",
            initialBalanceMinorUnits = 200000L,
            currentBalanceMinorUnits = 200000L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )
        accountDao.accountsFlow.value = accountDao.accountsFlow.value + otherAccount

        val now = System.currentTimeMillis()
        val p1Tx = Transaction(
            id = "tx-p1",
            type = TransactionType.EXPENSE,
            amount = Money(1000L, Currency.INR),
            accountId = "acc-inr",
            categoryId = "cat-personal-hobby",
            transactionDateEpochMs = now,
            description = "Personal Hobby",
            ownerProfileId = "default-personal",
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        val p2Tx = Transaction(
            id = "tx-p2",
            type = TransactionType.EXPENSE,
            amount = Money(5000L, Currency.INR),
            accountId = "acc-other",
            categoryId = "cat-other-profile",
            transactionDateEpochMs = now,
            description = "Clinic Rent",
            ownerProfileId = "other-profile",
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        txRepo.transactionsFlow.value = listOf(p1Tx, p2Tx)

        // Default profile sees only its own tx, accounts, and custom category
        assertEquals(listOf("tx-p1"), viewModel.uiState.value.transactions.map { it.id })
        assertTrue(viewModel.uiState.value.categories.any { it.id == "cat-personal-hobby" })
        assertFalse(viewModel.uiState.value.categories.any { it.id == "cat-other-profile" })

        // Switching active profile switches isolated workspace immediately
        preferencesRepository.setActiveProfileId("other-profile")
        assertEquals("other-profile", viewModel.uiState.value.activeProfileId)
        assertEquals(listOf("tx-p2"), viewModel.uiState.value.transactions.map { it.id })
        assertEquals(listOf("acc-other"), viewModel.uiState.value.accounts.map { it.id })
        assertTrue(viewModel.uiState.value.categories.any { it.id == "cat-other-profile" })
        assertFalse(viewModel.uiState.value.categories.any { it.id == "cat-personal-hobby" })

        job.cancel()
    }
}
