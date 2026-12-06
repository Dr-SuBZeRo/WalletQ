package com.walletq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.walletq.core.backup.BackupRestoreCoordinator
import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.Currency
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val coordinator: BackupRestoreCoordinator
) : PreferencesRepository {

    constructor(dataStore: DataStore<Preferences>) : this(dataStore, BackupRestoreCoordinator())

    private object PreferencesKeys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val BUDGET_ALERT_INFO = intPreferencesKey("budget_alert_info_percent")
        val BUDGET_ALERT_WARNING = intPreferencesKey("budget_alert_warning_percent")
        val BUDGET_ALERT_HIGH = intPreferencesKey("budget_alert_high_percent")
        val BUDGET_ALERT_EXHAUSTED = intPreferencesKey("budget_alert_exhausted_percent")
    }

    override val userPreferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val themeModeString = preferences[PreferencesKeys.THEME_MODE] ?: ThemeMode.SYSTEM.name
            val themeMode = try {
                ThemeMode.valueOf(themeModeString)
            } catch (e: Exception) {
                ThemeMode.SYSTEM
            }

            val dynamicColor = preferences[PreferencesKeys.DYNAMIC_COLOR] ?: true
            val defaultCurrency = preferences[PreferencesKeys.DEFAULT_CURRENCY] ?: Currency.DEFAULT_REPORTING_CURRENCY.code
            val activeProfileId = preferences[PreferencesKeys.ACTIVE_PROFILE_ID]
            val onboardingCompleted = preferences[PreferencesKeys.ONBOARDING_COMPLETED] ?: false
            val alertConfig = BudgetAlertConfig(
                infoThresholdPercent = preferences[PreferencesKeys.BUDGET_ALERT_INFO] ?: 50,
                warningThresholdPercent = preferences[PreferencesKeys.BUDGET_ALERT_WARNING] ?: 75,
                highWarningThresholdPercent = preferences[PreferencesKeys.BUDGET_ALERT_HIGH] ?: 90,
                exhaustedThresholdPercent = preferences[PreferencesKeys.BUDGET_ALERT_EXHAUSTED] ?: 100
            ).let { if (it.isValid()) it else BudgetAlertConfig() }

            UserPreferences(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                defaultCurrencyCode = defaultCurrency,
                activeProfileId = activeProfileId,
                onboardingCompleted = onboardingCompleted,
                budgetAlertConfig = alertConfig
            )
        }

    override suspend fun setThemeMode(themeMode: ThemeMode) {
        coordinator.withWriteAccess {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.THEME_MODE] = themeMode.name
            }
        }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        coordinator.withWriteAccess {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.DYNAMIC_COLOR] = enabled
            }
        }
    }

    override suspend fun setDefaultCurrency(currencyCode: String) {
        coordinator.withWriteAccess {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.DEFAULT_CURRENCY] = currencyCode.uppercase()
            }
        }
    }

    override suspend fun setActiveProfileId(profileId: String?) {
        coordinator.withWriteAccess {
            dataStore.edit { preferences ->
                if (profileId != null) {
                    preferences[PreferencesKeys.ACTIVE_PROFILE_ID] = profileId
                } else {
                    preferences.remove(PreferencesKeys.ACTIVE_PROFILE_ID)
                }
            }
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        coordinator.withWriteAccess {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.ONBOARDING_COMPLETED] = completed
            }
        }
    }

    override suspend fun setBudgetAlertConfig(config: BudgetAlertConfig) {
        if (!config.isValid()) return
        coordinator.withWriteAccess {
            dataStore.edit { preferences ->
                preferences[PreferencesKeys.BUDGET_ALERT_INFO] = config.infoThresholdPercent
                preferences[PreferencesKeys.BUDGET_ALERT_WARNING] = config.warningThresholdPercent
                preferences[PreferencesKeys.BUDGET_ALERT_HIGH] = config.highWarningThresholdPercent
                preferences[PreferencesKeys.BUDGET_ALERT_EXHAUSTED] = config.exhaustedThresholdPercent
            }
        }
    }

    override suspend fun applyRestoredPreferences(preferences: UserPreferences) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.DEFAULT_CURRENCY] = preferences.defaultCurrencyCode.uppercase()
            val profileId = preferences.activeProfileId
            if (!profileId.isNullOrBlank()) {
                prefs[PreferencesKeys.ACTIVE_PROFILE_ID] = profileId
            } else {
                prefs.remove(PreferencesKeys.ACTIVE_PROFILE_ID)
            }
            prefs[PreferencesKeys.ONBOARDING_COMPLETED] = preferences.onboardingCompleted
            val config = preferences.budgetAlertConfig
            if (config.isValid()) {
                prefs[PreferencesKeys.BUDGET_ALERT_INFO] = config.infoThresholdPercent
                prefs[PreferencesKeys.BUDGET_ALERT_WARNING] = config.warningThresholdPercent
                prefs[PreferencesKeys.BUDGET_ALERT_HIGH] = config.highWarningThresholdPercent
                prefs[PreferencesKeys.BUDGET_ALERT_EXHAUSTED] = config.exhaustedThresholdPercent
            }
        }
    }
}
