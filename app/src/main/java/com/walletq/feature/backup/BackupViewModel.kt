package com.walletq.feature.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.backup.BackupCryptoEngine
import com.walletq.core.backup.BackupExportException
import com.walletq.core.backup.CompleteBackupExporter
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
    private val exporter: CompleteBackupExporter
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var activeExportJob: Job? = null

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
        if (_uiState.value.isExporting) return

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

    private fun formatByteSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
