package com.walletq.feature.onboarding

import com.walletq.MainViewModel
import com.walletq.core.database.repository.AccountRepository
import com.walletq.core.database.repository.ProfileRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.AccountReconciliationReport
import com.walletq.core.model.AccountType
import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeProfileRepository : ProfileRepository {
        val profilesFlow = MutableStateFlow<List<Profile>>(emptyList())
        override fun observeAllProfiles(): Flow<List<Profile>> = profilesFlow
        override fun observeActiveProfile(): Flow<Profile?> = flowOf(profilesFlow.value.firstOrNull())
        override suspend fun getProfileById(id: String): Profile? = profilesFlow.value.find { it.id == id }
        override suspend fun createProfile(
            name: String,
            profileType: ProfileType,
            customTypeLabel: String?,
            description: String?,
            defaultCurrencyCode: String,
            setAsActive: Boolean
        ): Result<Profile> {
            val p = Profile(
                id = "p-${profilesFlow.value.size + 1}",
                name = name,
                profileType = profileType,
                customTypeLabel = customTypeLabel,
                description = description,
                defaultCurrencyCode = defaultCurrencyCode,
                isDefault = setAsActive,
                createdAtEpochMs = 1000L
            )
            profilesFlow.value = profilesFlow.value + p
            return Result.success(p)
        }
        override suspend fun updateProfile(profileId: String, name: String, customTypeLabel: String?, description: String?, defaultCurrencyCode: String): Result<Profile> =
            Result.failure(UnsupportedOperationException())
        override suspend fun switchActiveProfile(profileId: String): Result<Profile> =
            Result.failure(UnsupportedOperationException())
        override suspend fun deleteProfile(profileId: String): Result<Unit> = Result.success(Unit)
    }

    private class FakeAccountRepository : AccountRepository {
        val createdAccounts = mutableListOf<Account>()
        override fun observeActiveAccounts(): Flow<List<Account>> = flowOf(emptyList())
        override fun observeAllAccounts(): Flow<List<Account>> = flowOf(emptyList())
        override fun observeAccountById(id: String): Flow<Account?> = flowOf(null)
        override suspend fun getAccountById(id: String): Account? = null
        override suspend fun createAccount(account: Account): Result<Account> {
            createdAccounts.add(account)
            return Result.success(account)
        }
        override suspend fun updateAccountDetails(accountId: String, name: String, type: AccountType, description: String?, iconIdentifier: String?, colorIdentifier: String?): Result<Account> = Result.failure(UnsupportedOperationException())
        override suspend fun adjustBalance(accountId: String, targetBalanceMinorUnits: Long, reason: String?): Result<Account> = Result.failure(UnsupportedOperationException())
        override suspend fun archiveAccount(accountId: String): Result<Unit> = Result.success(Unit)
        override suspend fun unarchiveAccount(accountId: String): Result<Unit> = Result.success(Unit)
        override suspend fun deleteAccount(accountId: String): Result<Unit> = Result.success(Unit)
        override suspend fun calculateLedgerBalance(accountId: String): Long = 0L
        override suspend fun reconcileAccount(accountId: String): Result<AccountReconciliationReport> = Result.failure(UnsupportedOperationException())
        override fun observeAccountReconciliation(accountId: String): Flow<AccountReconciliationReport?> = flowOf(null)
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

    private lateinit var profileRepo: FakeProfileRepository
    private lateinit var accountRepo: FakeAccountRepository
    private lateinit var prefsRepo: FakePreferencesRepository
    private lateinit var viewModel: OnboardingViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        profileRepo = FakeProfileRepository()
        accountRepo = FakeAccountRepository()
        prefsRepo = FakePreferencesRepository()
        viewModel = OnboardingViewModel(profileRepo, accountRepo, prefsRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun onboardingFlow_createsProfileAndOptionalAccount_andPersistsCompletion() = runTest {
        assertEquals(OnboardingStep.WELCOME, viewModel.uiState.value.currentStep)
        viewModel.onGetStarted()
        assertEquals(OnboardingStep.CHOOSE_PROFILE_TYPE, viewModel.uiState.value.currentStep)

        viewModel.onProfileTypeSelected(ProfileType.CUSTOM)
        viewModel.onProceedFromProfileType()
        assertEquals(OnboardingStep.PROFILE_DETAILS, viewModel.uiState.value.currentStep)

        // Blank name & missing custom label rejected
        viewModel.submitProfileDetails()
        assertNotNull(viewModel.uiState.value.validationError)

        viewModel.onProfileNameChanged("My Studio")
        viewModel.submitProfileDetails() // Missing custom label still rejected
        assertNotNull(viewModel.uiState.value.validationError)

        viewModel.onCustomTypeLabelChanged("Design")
        viewModel.onCurrencySelected("USD")
        viewModel.submitProfileDetails()

        assertEquals(OnboardingStep.OPTIONAL_ACCOUNT, viewModel.uiState.value.currentStep)
        assertFalse(prefsRepo.prefs.value.onboardingCompleted)

        // Create initial account in USD
        viewModel.onAccountNameChanged("Studio Bank")
        viewModel.onAccountTypeChanged(AccountType.BANK)
        viewModel.onOpeningBalanceChanged("250.50")
        viewModel.submitOptionalAccount()

        assertEquals(OnboardingStep.COMPLETION, viewModel.uiState.value.currentStep)
        assertEquals(1, accountRepo.createdAccounts.size)
        assertEquals(25050L, accountRepo.createdAccounts.first().initialBalanceMinorUnits)

        var completedCallback = false
        viewModel.completeOnboarding { completedCallback = true }
        assertTrue(completedCallback)
        assertTrue(prefsRepo.prefs.value.onboardingCompleted)
    }

    @Test
    fun mainViewModel_freshInstallRequiresOnboarding_existingInstallSkipsOnboarding() = runTest {
        val fakePlannedRepo = object : com.walletq.core.database.repository.PlannedPaymentRepository {
            override fun observePlannedPaymentsForProfile(profileId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.walletq.core.model.PlannedPayment>())
            override fun observeOccurrencesForProfile(profileId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.walletq.core.model.PlannedPaymentOccurrence>())
            override suspend fun createPlannedPayment(profileId: String, transactionType: com.walletq.core.model.TransactionType, amountMinorUnits: Long, currencyCode: String, sourceAccountId: String, destinationAccountId: String?, categoryId: String?, destinationAmountMinorUnits: Long?, exchangeRate: String?, description: String, notes: String?, isRecurring: Boolean, startLocalDate: java.time.LocalDate, endLocalDate: java.time.LocalDate?, recurrenceFrequency: com.walletq.core.model.RecurrenceFrequency?, recurrenceInterval: Int, reminderEnabled: Boolean, reminderDaysBefore: Int, remindWhenOverdue: Boolean) = Result.failure<com.walletq.core.model.PlannedPayment>(UnsupportedOperationException())
            override suspend fun updatePlannedPayment(plannedPaymentId: String, profileId: String, amountMinorUnits: Long, sourceAccountId: String, destinationAccountId: String?, categoryId: String?, destinationAmountMinorUnits: Long?, exchangeRate: String?, description: String, notes: String?, startLocalDate: java.time.LocalDate, endLocalDate: java.time.LocalDate?, recurrenceFrequency: com.walletq.core.model.RecurrenceFrequency?, recurrenceInterval: Int, reminderEnabled: Boolean, reminderDaysBefore: Int, remindWhenOverdue: Boolean) = Result.failure<com.walletq.core.model.PlannedPayment>(UnsupportedOperationException())
            override suspend fun pauseSchedule(plannedPaymentId: String, profileId: String) = Result.success(Unit)
            override suspend fun resumeSchedule(plannedPaymentId: String, profileId: String) = Result.success(Unit)
            override suspend fun cancelSchedule(plannedPaymentId: String, profileId: String) = Result.success(Unit)
            override suspend fun generatePendingOccurrences(today: java.time.LocalDate, horizonDays: Long) = Result.success(0)
            override suspend fun skipOccurrence(occurrenceId: String, profileId: String) = Result.success(Unit)
            override suspend fun markOccurrencePaidByCreatingTransaction(occurrenceId: String, profileId: String, amountMinorUnits: Long, sourceAccountId: String, destinationAccountId: String?, categoryId: String?, destinationAmountMinorUnits: Long?, exchangeRate: String?, description: String, notes: String?, transactionDateEpochMs: Long) = Result.failure<com.walletq.core.model.Transaction>(UnsupportedOperationException())
            override suspend fun markOccurrencePaidByLinkingTransaction(occurrenceId: String, profileId: String, transactionId: String) = Result.success(Unit)
            override suspend fun rescheduleAllActiveReminders() {}
        }
        val mainVm = MainViewModel(prefsRepo, profileRepo, fakePlannedRepo)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            mainVm.appState.collect()
        }

        // Fresh install: 0 profiles, onboardingCompleted = false -> requiresOnboarding = true
        assertTrue(mainVm.appState.value.requiresOnboarding)

        // Existing user upgrade: profile exists in Room -> automatically skips onboarding
        profileRepo.profilesFlow.value = listOf(
            Profile("default-personal", "Personal", ProfileType.PERSONAL, null, null, "INR", true, 1000L)
        )
        assertFalse(mainVm.appState.value.requiresOnboarding)
        assertTrue(prefsRepo.prefs.value.onboardingCompleted)

        job.cancel()
    }
}
