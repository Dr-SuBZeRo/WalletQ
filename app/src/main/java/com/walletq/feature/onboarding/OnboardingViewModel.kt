package com.walletq.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.repository.AccountRepository
import com.walletq.core.database.repository.ProfileRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.OwnershipType
import com.walletq.core.model.ProfileType
import com.walletq.feature.activity.MoneyInputParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val accountRepository: AccountRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun onGetStarted() {
        _uiState.update {
            it.copy(
                currentStep = OnboardingStep.CHOOSE_PROFILE_TYPE,
                validationError = null
            )
        }
    }

    fun onProfileTypeSelected(type: ProfileType) {
        _uiState.update {
            it.copy(
                selectedProfileType = type,
                validationError = null
            )
        }
    }

    fun onProceedFromProfileType() {
        _uiState.update {
            it.copy(
                currentStep = OnboardingStep.PROFILE_DETAILS,
                validationError = null
            )
        }
    }

    fun onBackStep() {
        _uiState.update { current ->
            val prev = when (current.currentStep) {
                OnboardingStep.WELCOME -> OnboardingStep.WELCOME
                OnboardingStep.CHOOSE_PROFILE_TYPE -> OnboardingStep.WELCOME
                OnboardingStep.PROFILE_DETAILS -> OnboardingStep.CHOOSE_PROFILE_TYPE
                OnboardingStep.OPTIONAL_ACCOUNT -> OnboardingStep.PROFILE_DETAILS
                OnboardingStep.COMPLETION -> OnboardingStep.COMPLETION
            }
            current.copy(currentStep = prev, validationError = null)
        }
    }

    fun onProfileNameChanged(name: String) {
        _uiState.update { it.copy(profileName = name, validationError = null) }
    }

    fun onCustomTypeLabelChanged(label: String) {
        _uiState.update { it.copy(customTypeLabel = label, validationError = null) }
    }

    fun onProfileDescriptionChanged(desc: String) {
        _uiState.update { it.copy(profileDescription = desc, validationError = null) }
    }

    fun onCurrencySelected(code: String) {
        _uiState.update { it.copy(selectedCurrencyCode = code, validationError = null) }
    }

    fun submitProfileDetails() {
        val state = _uiState.value
        if (state.isSubmitting) return

        val trimmedName = state.profileName.trim()
        if (trimmedName.isEmpty()) {
            _uiState.update { it.copy(validationError = "Profile name is required.") }
            return
        }

        if (state.selectedProfileType == ProfileType.CUSTOM && state.customTypeLabel.trim().isEmpty()) {
            _uiState.update { it.copy(validationError = "Custom profile type requires a label.") }
            return
        }

        val existing = state.createdProfile
        if (existing != null) {
            _uiState.update { it.copy(isSubmitting = true, validationError = null) }
            viewModelScope.launch {
                profileRepository.updateProfile(
                    profileId = existing.id,
                    name = trimmedName,
                    customTypeLabel = state.customTypeLabel.trim().ifEmpty { null },
                    description = state.profileDescription.trim().ifEmpty { null },
                    defaultCurrencyCode = state.selectedCurrencyCode
                ).onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            createdProfile = updated,
                            currentStep = OnboardingStep.OPTIONAL_ACCOUNT
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            validationError = err.message ?: "Failed to update profile."
                        )
                    }
                }
            }
            return
        }

        _uiState.update { it.copy(isSubmitting = true, validationError = null) }
        viewModelScope.launch {
            profileRepository.createProfile(
                name = trimmedName,
                profileType = state.selectedProfileType,
                customTypeLabel = state.customTypeLabel.trim().ifEmpty { null },
                description = state.profileDescription.trim().ifEmpty { null },
                defaultCurrencyCode = state.selectedCurrencyCode,
                setAsActive = true
            ).onSuccess { profile ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        createdProfile = profile,
                        currentStep = OnboardingStep.OPTIONAL_ACCOUNT
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        validationError = err.message ?: "Failed to create profile."
                    )
                }
            }
        }
    }

    fun onAccountNameChanged(name: String) {
        _uiState.update { it.copy(accountName = name, validationError = null) }
    }

    fun onAccountTypeChanged(type: AccountType) {
        _uiState.update { it.copy(accountType = type, validationError = null) }
    }

    fun onOpeningBalanceChanged(input: String) {
        _uiState.update { it.copy(openingBalanceInput = input, validationError = null) }
    }

    fun skipAccountSetup() {
        _uiState.update {
            it.copy(
                currentStep = OnboardingStep.COMPLETION,
                validationError = null
            )
        }
    }

    fun submitOptionalAccount() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val profile = state.createdProfile ?: return

        val trimmedAccountName = state.accountName.trim()
        if (trimmedAccountName.isEmpty()) {
            _uiState.update { it.copy(validationError = "Enter an account name or tap Skip.") }
            return
        }

        val currency = Currency.findByCode(profile.defaultCurrencyCode)
        val allowNegative = state.accountType == AccountType.CREDIT_CARD
        val parsed = MoneyInputParser.parseBalanceInput(
            input = state.openingBalanceInput,
            currency = currency,
            allowNegative = allowNegative
        )
        val money = when (parsed) {
            is MoneyInputParser.ParseResult.Success -> parsed.value
            is MoneyInputParser.ParseResult.Error -> {
                _uiState.update { it.copy(validationError = parsed.message) }
                return
            }
        }

        val ownership = profile.profileType.toOwnershipType()
        val householdId = if (ownership == OwnershipType.HOUSEHOLD) "hh-${profile.id}" else null
        val now = System.currentTimeMillis()
        val account = Account(
            id = UUID.randomUUID().toString(),
            profileId = profile.id,
            householdId = householdId,
            ownershipType = ownership,
            name = trimmedAccountName,
            type = state.accountType,
            currency = currency,
            initialBalanceMinorUnits = money.minorUnits,
            currentBalanceMinorUnits = money.minorUnits,
            isArchived = false,
            createdAtEpochMs = now,
            openingBalanceDateEpochMs = now
        )

        _uiState.update { it.copy(isSubmitting = true, validationError = null) }
        viewModelScope.launch {
            accountRepository.createAccount(account)
                .onSuccess { created ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            createdAccountName = created.name,
                            currentStep = OnboardingStep.COMPLETION
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            validationError = err.message ?: "Failed to create account."
                        )
                    }
                }
        }
    }

    fun completeOnboarding(onCompleted: () -> Unit) {
        val profile = _uiState.value.createdProfile ?: return
        viewModelScope.launch {
            preferencesRepository.setActiveProfileId(profile.id)
            preferencesRepository.setDefaultCurrency(profile.defaultCurrencyCode)
            preferencesRepository.setOnboardingCompleted(true)
            onCompleted()
        }
    }
}
