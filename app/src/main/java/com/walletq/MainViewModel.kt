package com.walletq

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.repository.PlannedPaymentRepository
import com.walletq.core.database.repository.ProfileRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Profile
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainAppState(
    val isLoading: Boolean = true,
    val requiresOnboarding: Boolean = false,
    val userPreferences: UserPreferences = UserPreferences(),
    val profiles: List<Profile> = emptyList(),
    val activeProfile: Profile? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val profileRepository: ProfileRepository,
    private val plannedPaymentRepository: PlannedPaymentRepository
) : ViewModel() {

    init {
        viewModelScope.launch {
            runCatching {
                plannedPaymentRepository.generatePendingOccurrences()
                plannedPaymentRepository.rescheduleAllActiveReminders()
            }
        }
    }

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences()
        )

    val appState: StateFlow<MainAppState> = combine(
        preferencesRepository.userPreferencesFlow,
        profileRepository.observeAllProfiles()
    ) { prefs, profiles ->
        val activeProfile = profiles.find { it.id == prefs.activeProfileId }
            ?: profiles.find { it.isDefault }
            ?: profiles.firstOrNull()

        // Existing installations upgrading with persisted profiles skip onboarding automatically
        val needsOnboarding = !prefs.onboardingCompleted && profiles.isEmpty()
        if (!prefs.onboardingCompleted && profiles.isNotEmpty()) {
            viewModelScope.launch {
                preferencesRepository.setOnboardingCompleted(true)
                if (prefs.activeProfileId == null && activeProfile != null) {
                    preferencesRepository.setActiveProfileId(activeProfile.id)
                }
            }
        }

        MainAppState(
            isLoading = false,
            requiresOnboarding = needsOnboarding,
            userPreferences = prefs,
            profiles = profiles,
            activeProfile = activeProfile
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainAppState(isLoading = true)
    )

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(themeMode)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDynamicColor(enabled)
        }
    }

    fun setDefaultCurrency(currencyCode: String) {
        viewModelScope.launch {
            preferencesRepository.setDefaultCurrency(currencyCode)
        }
    }

    fun switchActiveProfile(profileId: String) {
        viewModelScope.launch {
            profileRepository.switchActiveProfile(profileId)
        }
    }
}
