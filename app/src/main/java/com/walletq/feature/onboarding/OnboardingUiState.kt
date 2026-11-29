package com.walletq.feature.onboarding

import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType

enum class OnboardingStep {
    WELCOME,
    CHOOSE_PROFILE_TYPE,
    PROFILE_DETAILS,
    OPTIONAL_ACCOUNT,
    COMPLETION
}

data class OnboardingUiState(
    val currentStep: OnboardingStep = OnboardingStep.WELCOME,
    val selectedProfileType: ProfileType = ProfileType.PERSONAL,
    val profileName: String = "",
    val customTypeLabel: String = "",
    val profileDescription: String = "",
    val selectedCurrencyCode: String = Currency.DEFAULT_REPORTING_CURRENCY.code,
    val createdProfile: Profile? = null,
    val accountName: String = "",
    val accountType: AccountType = AccountType.CASH,
    val openingBalanceInput: String = "0",
    val createdAccountName: String? = null,
    val validationError: String? = null,
    val isSubmitting: Boolean = false
)
