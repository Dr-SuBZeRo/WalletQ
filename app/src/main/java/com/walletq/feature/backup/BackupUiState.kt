package com.walletq.feature.backup

import com.walletq.core.backup.PreparedProfileImport
import com.walletq.core.backup.PreparedRestoreSummary
import com.walletq.core.backup.ProfileImportStrategy
import com.walletq.core.backup.RestoreStartupOutcome
import com.walletq.core.backup.StrategyPlanSummary
import com.walletq.core.model.Profile

data class BackupUiState(
    // Complete application backup export
    val password: String = "",
    val confirmPassword: String = "",
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null,
    val validationError: String? = null,
    val exportSuccessMessage: String? = null,
    val exportErrorMessage: String? = null,
    val requiresAppRestart: Boolean = false,

    // Complete application restore
    val hasSelectedRestoreFile: Boolean = false,
    val selectedRestoreFileName: String? = null,
    val restorePassword: String = "",
    val isPreparingRestore: Boolean = false,
    val isInstallingRestore: Boolean = false,
    val restoreProgress: Float = 0f,
    val restoreStatusMessage: String? = null,
    val preparedRestoreSummary: PreparedRestoreSummary? = null,
    val showRestoreConfirmDialog: Boolean = false,
    val restoreErrorMessage: String? = null,
    val restoreSuccessMessage: String? = null,
    val startupOutcome: RestoreStartupOutcome = RestoreStartupOutcome.Normal,

    // Single-profile export (Phase 5B.3)
    val availableProfiles: List<Profile> = emptyList(),
    val selectedExportProfileId: String? = null,
    val profileExportPassword: String = "",
    val profileExportConfirmPassword: String = "",
    val isExportingProfile: Boolean = false,
    val profileExportProgress: Float = 0f,
    val profileExportStatusMessage: String? = null,
    val profileExportValidationError: String? = null,
    val profileExportSuccessMessage: String? = null,
    val profileExportErrorMessage: String? = null,

    // Single-profile import & conflict resolution (Phase 5B.3)
    val hasSelectedProfileImportFile: Boolean = false,
    val selectedProfileImportFileName: String? = null,
    val profileImportPassword: String = "",
    val isPreparingProfileImport: Boolean = false,
    val isExecutingProfileImport: Boolean = false,
    val profileImportProgress: Float = 0f,
    val profileImportStatusMessage: String? = null,
    val preparedProfileImport: PreparedProfileImport? = null,
    val selectedImportStrategy: ProfileImportStrategy? = null,
    val selectedTargetProfileId: String? = null,
    val renameNewProfileName: String = "",
    val strategyPlanSummary: StrategyPlanSummary? = null,
    val showProfileImportConfirmDialog: Boolean = false,
    val profileImportErrorMessage: String? = null,
    val profileImportSuccessMessage: String? = null
) {
    val isBusy: Boolean
        get() = isExporting ||
            isPreparingRestore ||
            isInstallingRestore ||
            isExportingProfile ||
            isPreparingProfileImport ||
            isExecutingProfileImport

    val canStartExport: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            password.length >= 8 &&
            password.any { !it.isWhitespace() } &&
            password == confirmPassword

    val canPrepareRestore: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            hasSelectedRestoreFile &&
            restorePassword.isNotEmpty() &&
            preparedRestoreSummary == null

    val canStartProfileExport: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            !selectedExportProfileId.isNullOrBlank() &&
            profileExportPassword.length >= 8 &&
            profileExportPassword.any { !it.isWhitespace() } &&
            profileExportPassword == profileExportConfirmPassword

    val canPrepareProfileImport: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            hasSelectedProfileImportFile &&
            profileImportPassword.isNotEmpty() &&
            preparedProfileImport == null

    val canConfirmProfileImport: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            preparedProfileImport != null &&
            selectedImportStrategy != null &&
            strategyPlanSummary?.canConfirm == true
}
