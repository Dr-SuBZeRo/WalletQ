package com.walletq.feature.backup

data class BackupUiState(
    val password: String = "",
    val confirmPassword: String = "",
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null,
    val validationError: String? = null,
    val exportSuccessMessage: String? = null,
    val exportErrorMessage: String? = null,
    val requiresAppRestart: Boolean = false
) {
    val canStartExport: Boolean
        get() = !isExporting &&
            !requiresAppRestart &&
            password.length >= 8 &&
            password.any { !it.isWhitespace() } &&
            password == confirmPassword
}
