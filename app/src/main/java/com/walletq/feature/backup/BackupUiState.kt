package com.walletq.feature.backup

import com.walletq.core.backup.BackupType
import com.walletq.core.backup.DetectedBackupType
import com.walletq.core.backup.PreparedProfileImport
import com.walletq.core.backup.PreparedRestoreSummary
import com.walletq.core.backup.ProfileImportStrategy
import com.walletq.core.backup.RestoreStartupOutcome
import com.walletq.core.backup.StrategyPlanSummary
import com.walletq.core.model.Profile
import com.walletq.core.model.TransactionType

data class CategoryMappingOption(
    val id: String,
    val name: String,
    val transactionType: TransactionType
)

data class SelectedBackupFile(
    val displayName: String
)

enum class BackupVerificationState {
    IDLE,
    VERIFYING,
    VERIFIED,
    FAILED
}

data class BackupUiState(
    // Unified Backup Card
    val availableProfiles: List<Profile> = emptyList(),
    val selectedBackupType: BackupType = BackupType.CompleteApplication,
    val password: String = "",
    val confirmPassword: String = "",
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportStatusMessage: String? = null,
    val exportValidationError: String? = null,
    val exportSuccessMessage: String? = null,
    val exportErrorMessage: String? = null,

    // Unified Restore Card
    val selectedBackupFile: SelectedBackupFile? = null,
    val restorePassword: String = "",
    val verificationState: BackupVerificationState = BackupVerificationState.IDLE,
    val detectedBackupType: DetectedBackupType? = null,
    val completeRestorePreview: PreparedRestoreSummary? = null,
    val profileRestorePreview: PreparedProfileImport? = null,
    val selectedProfileImportStrategy: ProfileImportStrategy? = null,
    val selectedTargetProfileId: String? = null,
    val renameNewProfileName: String = "",
    val explicitCategoryMappings: Map<String, String> = emptyMap(),
    val targetCategoryOptions: List<CategoryMappingOption> = emptyList(),
    val strategyPlanSummary: StrategyPlanSummary? = null,
    val showConfirmDialog: Boolean = false,
    val isRestoring: Boolean = false,
    val restoreProgress: Float = 0f,
    val restoreStatusMessage: String? = null,
    val restoreError: String? = null,
    val restoreSuccess: String? = null,
    val requiresAppRestart: Boolean = false,
    val startupOutcome: RestoreStartupOutcome = RestoreStartupOutcome.Normal
) {
    val hasSelectedRestoreFile: Boolean
        get() = selectedBackupFile != null

    val isBusy: Boolean
        get() = isExporting ||
            verificationState == BackupVerificationState.VERIFYING ||
            isRestoring

    val canStartExport: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            password.length >= 8 &&
            password.any { !it.isWhitespace() } &&
            password == confirmPassword

    val canVerifyBackup: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            selectedBackupFile != null &&
            restorePassword.isNotEmpty() &&
            verificationState != BackupVerificationState.VERIFIED

    val canPrepareRestore: Boolean
        get() = canVerifyBackup

    val canConfirmProfileImport: Boolean
        get() = !isBusy &&
            !requiresAppRestart &&
            detectedBackupType == DetectedBackupType.SINGLE_PROFILE &&
            profileRestorePreview != null &&
            selectedProfileImportStrategy != null &&
            strategyPlanSummary?.canConfirm == true
}
