package com.walletq.feature.backup

import com.walletq.core.backup.PreparedRestoreSummary
import com.walletq.core.backup.RestoreStartupOutcome

data class BackupUiState(
    val password: String = "",
    val confirmPassword: String = "",
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null,
    val validationError: String? = null,
    val exportSuccessMessage: String? = null,
    val exportErrorMessage: String? = null,
    val requiresAppRestart: Boolean = false,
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
    val startupOutcome: RestoreStartupOutcome = RestoreStartupOutcome.Normal
) {
    val isBusy: Boolean
        get() = isExporting || isPreparingRestore || isInstallingRestore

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
}
