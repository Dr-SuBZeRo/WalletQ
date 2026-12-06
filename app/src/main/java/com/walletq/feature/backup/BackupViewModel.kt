package com.walletq.feature.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.backup.BackupAuthenticationException
import com.walletq.core.backup.BackupCryptoEngine
import com.walletq.core.backup.BackupExportException
import com.walletq.core.backup.CompleteBackupExporter
import com.walletq.core.backup.CompleteBackupRestorer
import com.walletq.core.backup.RestoreRecoveryCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val exporter: CompleteBackupExporter,
    private val restorer: CompleteBackupRestorer
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BackupUiState(startupOutcome = RestoreRecoveryCoordinator.lastStartupOutcome)
    )
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var activeExportJob: Job? = null
    private var activeRestoreJob: Job? = null
    private var selectedRestoreUri: Uri? = null

    fun onPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                password = value,
                validationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }
    }

    fun onConfirmPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                confirmPassword = value,
                validationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }
    }

    fun validateBeforeLaunch(): Boolean {
        val state = _uiState.value
        if (state.password.length < BackupCryptoEngine.MIN_PASSPHRASE_LENGTH) {
            _uiState.update {
                it.copy(validationError = "Password must be at least ${BackupCryptoEngine.MIN_PASSPHRASE_LENGTH} characters.")
            }
            return false
        }
        if (state.password.none { !it.isWhitespace() }) {
            _uiState.update { it.copy(validationError = "Password cannot be blank.") }
            return false
        }
        if (state.password != state.confirmPassword) {
            _uiState.update { it.copy(validationError = "Passwords do not match.") }
            return false
        }
        return true
    }

    fun startExport(destinationUri: Uri) {
        if (!validateBeforeLaunch()) return
        if (_uiState.value.isBusy) return

        val passphraseChars = _uiState.value.password.toCharArray()
        _uiState.update {
            it.copy(
                isExporting = true,
                progress = 0f,
                statusMessage = "Preparing backup…",
                validationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }

        activeExportJob = viewModelScope.launch {
            try {
                val result = exporter.exportEncryptedBackup(
                    destinationUri = destinationUri,
                    passphrase = passphraseChars,
                    onProgress = { progress, message ->
                        _uiState.update {
                            it.copy(progress = progress, statusMessage = message)
                        }
                    }
                )
                result.onSuccess { exportResult ->
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            progress = 1f,
                            statusMessage = null,
                            password = "",
                            confirmPassword = "",
                            exportSuccessMessage = "Encrypted backup saved (${formatByteSize(exportResult.bytesWritten)}).",
                            requiresAppRestart = exportResult.requiresAppRestart
                        )
                    }
                }.onFailure { error ->
                    val needsRestart = (error as? BackupExportException)?.requiresAppRestart == true
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            progress = 0f,
                            statusMessage = null,
                            exportErrorMessage = error.message ?: "Backup export failed.",
                            requiresAppRestart = it.requiresAppRestart || needsRestart
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        progress = 0f,
                        statusMessage = null,
                        exportErrorMessage = "Backup export cancelled."
                    )
                }
            } finally {
                passphraseChars.fill('\u0000')
            }
        }
    }

    fun cancelExport() {
        activeExportJob?.cancel()
        activeExportJob = null
    }

    fun selectRestoreFile(uri: Uri, displayName: String?) {
        if (_uiState.value.isBusy || _uiState.value.requiresAppRestart) return
        selectedRestoreUri = uri
        _uiState.update {
            it.copy(
                hasSelectedRestoreFile = true,
                selectedRestoreFileName = displayName?.takeIf { name -> name.isNotBlank() } ?: "Selected .wqbak file",
                preparedRestoreSummary = null,
                restoreErrorMessage = null,
                restoreSuccessMessage = null,
                showRestoreConfirmDialog = false
            )
        }
    }

    fun onRestorePasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                restorePassword = value,
                restoreErrorMessage = null
            )
        }
    }

    fun prepareRestore() {
        val uri = selectedRestoreUri
        if (uri == null) {
            _uiState.update { it.copy(restoreErrorMessage = "Please select a .wqbak backup file first.") }
            return
        }
        val state = _uiState.value
        if (state.isBusy || state.requiresAppRestart) return
        if (state.restorePassword.isEmpty()) {
            _uiState.update { it.copy(restoreErrorMessage = "Please enter the backup password.") }
            return
        }

        val passphraseChars = state.restorePassword.toCharArray()
        _uiState.update {
            it.copy(
                isPreparingRestore = true,
                restoreProgress = 0f,
                restoreStatusMessage = "Preparing restore…",
                restoreErrorMessage = null,
                restoreSuccessMessage = null,
                preparedRestoreSummary = null
            )
        }

        activeRestoreJob = viewModelScope.launch {
            try {
                val result = restorer.prepareRestore(
                    sourceUri = uri,
                    passphrase = passphraseChars,
                    onProgress = { progress, message ->
                        _uiState.update {
                            it.copy(restoreProgress = progress, restoreStatusMessage = message)
                        }
                    }
                )
                result.onSuccess { summary ->
                    _uiState.update {
                        it.copy(
                            isPreparingRestore = false,
                            restoreProgress = 1f,
                            restoreStatusMessage = null,
                            restorePassword = "",
                            preparedRestoreSummary = summary
                        )
                    }
                }.onFailure { error ->
                    val isAuthFailure = error is BackupAuthenticationException ||
                        BackupCryptoEngine.isAuthenticationFailure(error)
                    val friendlyMessage = if (isAuthFailure) {
                        BackupAuthenticationException.FRIENDLY_AUTH_ERROR_MESSAGE
                    } else {
                        error.message ?: "Unable to verify backup file."
                    }
                    _uiState.update {
                        it.copy(
                            isPreparingRestore = false,
                            restoreProgress = 0f,
                            restoreStatusMessage = null,
                            restorePassword = if (isAuthFailure) "" else it.restorePassword,
                            restoreErrorMessage = friendlyMessage
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isPreparingRestore = false,
                        restoreProgress = 0f,
                        restoreStatusMessage = null,
                        restoreErrorMessage = "Backup verification cancelled."
                    )
                }
            } finally {
                passphraseChars.fill('\u0000')
            }
        }
    }

    fun requestInstallConfirmation() {
        val state = _uiState.value
        if (state.preparedRestoreSummary != null && !state.isBusy && !state.requiresAppRestart) {
            _uiState.update { it.copy(showRestoreConfirmDialog = true) }
        }
    }

    fun dismissInstallConfirmation() {
        _uiState.update { it.copy(showRestoreConfirmDialog = false) }
    }

    fun confirmAndInstallRestore() {
        val state = _uiState.value
        if (state.preparedRestoreSummary == null || state.isBusy || state.requiresAppRestart) return

        _uiState.update {
            it.copy(
                showRestoreConfirmDialog = false,
                isInstallingRestore = true,
                restoreProgress = 0.1f,
                restoreStatusMessage = "Installing verified backup…",
                restoreErrorMessage = null
            )
        }

        viewModelScope.launch {
            val result = restorer.installPreparedRestore { progress, message ->
                _uiState.update {
                    it.copy(restoreProgress = progress, restoreStatusMessage = message)
                }
            }
            result.onSuccess { installResult ->
                _uiState.update {
                    it.copy(
                        isInstallingRestore = false,
                        restoreProgress = 1f,
                        restoreStatusMessage = null,
                        preparedRestoreSummary = null,
                        requiresAppRestart = installResult.requiresAppRestart,
                        restoreSuccessMessage = "Restore verified (${installResult.profileCount} profiles, ${installResult.transactionCount} transactions). Restart WalletQ to finish."
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isInstallingRestore = false,
                        restoreProgress = 0f,
                        restoreStatusMessage = null,
                        preparedRestoreSummary = null,
                        requiresAppRestart = true,
                        restoreErrorMessage = error.message ?: "Restore failed and was rolled back."
                    )
                }
            }
        }
    }

    fun cancelRestore() {
        activeRestoreJob?.cancel()
        activeRestoreJob = null
        viewModelScope.launch {
            restorer.cancelPreparedRestore()
            _uiState.update {
                it.copy(
                    isPreparingRestore = false,
                    restoreProgress = 0f,
                    restoreStatusMessage = null,
                    preparedRestoreSummary = null,
                    showRestoreConfirmDialog = false
                )
            }
        }
    }

    private fun formatByteSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
