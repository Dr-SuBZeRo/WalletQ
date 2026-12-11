package com.walletq.feature.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.BudgetDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.repository.ProfileRepository
import com.walletq.core.model.Currency
import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileFormState(
    val editingProfileId: String? = null,
    val name: String = "",
    val profileType: ProfileType = ProfileType.PERSONAL,
    val customTypeLabel: String = "",
    val description: String = "",
    val defaultCurrencyCode: String = Currency.DEFAULT_REPORTING_CURRENCY.code,
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingProfileId != null
}

data class ProfileDeletionPreview(
    val profile: Profile,
    val accountCount: Int,
    val transactionCount: Int,
    val categoryCount: Int,
    val budgetCount: Int
)

data class ProfilesUiState(
    val isLoading: Boolean = true,
    val profiles: List<Profile> = emptyList(),
    val activeProfileId: String? = null,
    val isFormSheetOpen: Boolean = false,
    val deletionPreview: ProfileDeletionPreview? = null,
    val snackbarMessage: String? = null
)

@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val budgetDao: BudgetDao
) : ViewModel() {

    private val _isFormSheetOpen = MutableStateFlow(false)
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    private val _deletionPreview = MutableStateFlow<ProfileDeletionPreview?>(null)
    private val _formState = MutableStateFlow(ProfileFormState())
    val formState: StateFlow<ProfileFormState> = _formState.asStateFlow()

    val uiState: StateFlow<ProfilesUiState> = combine(
        profileRepository.observeAllProfiles(),
        profileRepository.observeActiveProfile(),
        _isFormSheetOpen,
        _deletionPreview,
        _snackbarMessage
    ) { profiles, active, isOpen, deletionPreview, snackbar ->
        ProfilesUiState(
            isLoading = false,
            profiles = profiles,
            activeProfileId = active?.id,
            isFormSheetOpen = isOpen,
            deletionPreview = deletionPreview,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProfilesUiState(isLoading = true)
    )

    fun openCreateSheet() {
        _formState.value = ProfileFormState()
        _isFormSheetOpen.value = true
    }

    fun openEditSheet(profile: Profile) {
        _formState.value = ProfileFormState(
            editingProfileId = profile.id,
            name = profile.name,
            profileType = profile.profileType,
            customTypeLabel = profile.customTypeLabel.orEmpty(),
            description = profile.description.orEmpty(),
            defaultCurrencyCode = profile.defaultCurrencyCode
        )
        _isFormSheetOpen.value = true
    }

    fun dismissSheet() {
        _isFormSheetOpen.value = false
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun onNameChanged(name: String) {
        _formState.update { it.copy(name = name, validationError = null) }
    }

    fun onProfileTypeSelected(type: ProfileType) {
        _formState.update { it.copy(profileType = type, validationError = null) }
    }

    fun onCustomTypeLabelChanged(label: String) {
        _formState.update { it.copy(customTypeLabel = label, validationError = null) }
    }

    fun onDescriptionChanged(desc: String) {
        _formState.update { it.copy(description = desc, validationError = null) }
    }

    fun onCurrencySelected(code: String) {
        _formState.update { it.copy(defaultCurrencyCode = code, validationError = null) }
    }

    fun submitForm() {
        val form = _formState.value
        if (form.isSubmitting) return

        val trimmedName = form.name.trim()
        if (trimmedName.isEmpty()) {
            _formState.update { it.copy(validationError = "Profile name is required.") }
            return
        }
        if (form.profileType == ProfileType.CUSTOM && form.customTypeLabel.trim().isEmpty()) {
            _formState.update { it.copy(validationError = "Custom profile type requires a label.") }
            return
        }

        _formState.update { it.copy(isSubmitting = true, validationError = null) }
        viewModelScope.launch {
            val result = if (form.isEditing) {
                profileRepository.updateProfile(
                    profileId = form.editingProfileId!!,
                    name = trimmedName,
                    customTypeLabel = form.customTypeLabel.trim().ifEmpty { null },
                    description = form.description.trim().ifEmpty { null },
                    defaultCurrencyCode = form.defaultCurrencyCode
                )
            } else {
                profileRepository.createProfile(
                    name = trimmedName,
                    profileType = form.profileType,
                    customTypeLabel = form.customTypeLabel.trim().ifEmpty { null },
                    description = form.description.trim().ifEmpty { null },
                    defaultCurrencyCode = form.defaultCurrencyCode,
                    setAsActive = true
                )
            }

            result.onSuccess {
                _formState.update { it.copy(isSubmitting = false) }
                _isFormSheetOpen.value = false
                _snackbarMessage.value = if (form.isEditing) "Profile updated." else "Profile created and activated."
            }.onFailure { err ->
                _formState.update {
                    it.copy(
                        isSubmitting = false,
                        validationError = err.message ?: "Failed to save profile."
                    )
                }
            }
        }
    }

    fun switchProfile(profileId: String) {
        viewModelScope.launch {
            profileRepository.switchActiveProfile(profileId)
                .onSuccess { _snackbarMessage.value = "Switched to '${it.name}'." }
                .onFailure { _snackbarMessage.value = it.message ?: "Failed to switch profile." }
        }
    }

    fun requestDeleteProfile(profile: Profile) {
        viewModelScope.launch {
            val accounts = accountDao.observeAllAccountsFlow().first().filter { it.profileId == profile.id }
            val accountIds = accounts.mapTo(mutableSetOf()) { it.id }
            val txCount = transactionDao.observeAll().first().count {
                it.profileId == profile.id || it.sourceAccountId in accountIds || it.destinationAccountId in accountIds
            }
            val catCount = categoryDao.observeByProfile(profile.id).first().count { !it.isSystemCategory }
            val budgetCount = budgetDao.observeAllBudgetsWithAllocations().first().count { it.budget.profileId == profile.id }
            _deletionPreview.value = ProfileDeletionPreview(
                profile = profile,
                accountCount = accounts.size,
                transactionCount = txCount,
                categoryCount = catCount,
                budgetCount = budgetCount
            )
        }
    }

    fun dismissDeleteProfile() {
        _deletionPreview.value = null
    }

    fun deleteProfile(profileId: String) {
        _deletionPreview.value = null
        viewModelScope.launch {
            profileRepository.deleteProfile(profileId)
                .onSuccess { _snackbarMessage.value = "Profile and its owned data permanently deleted." }
                .onFailure { _snackbarMessage.value = it.message ?: "Cannot delete profile." }
        }
    }
}
