package com.walletq.feature.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.backup.BackupAuthenticationException
import com.walletq.core.backup.BackupCryptoEngine
import com.walletq.core.backup.BackupExportException
import com.walletq.core.backup.CompleteBackupExporter
import com.walletq.core.backup.CompleteBackupRestorer
import com.walletq.core.backup.ProfileImportStrategy
import com.walletq.core.backup.RestoreRecoveryCoordinator
import com.walletq.core.backup.SingleProfileExporter
import com.walletq.core.backup.SingleProfileImporter
import com.walletq.core.database.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val exporter: CompleteBackupExporter,
    private val restorer: CompleteBackupRestorer,
    private val singleProfileExporter: SingleProfileExporter,
    private val singleProfileImporter: SingleProfileImporter,
    private val profileRepository: ProfileRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BackupUiState(startupOutcome = RestoreRecoveryCoordinator.lastStartupOutcome)
    )
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var activeExportJob: Job? = null
    private var activeRestoreJob: Job? = null
    private var activeProfileExportJob: Job? = null
    private var activeProfileImportJob: Job? = null
    private var selectedRestoreUri: Uri? = null
    private var selectedProfileImportUri: Uri? = null

    init {
        viewModelScope.launch {
            combine(
                profileRepository.observeAllProfiles(),
                profileRepository.observeActiveProfile()
            ) { profiles, active ->
                profiles to active
            }.collect { (profiles, active) ->
                _uiState.update { state ->
                    val currentExportId = state.selectedExportProfileId
                        ?.takeIf { id -> profiles.any { it.id == id } }
                        ?: active?.id
                        ?: profiles.firstOrNull()?.id
                    val currentTargetId = state.selectedTargetProfileId
                        ?.takeIf { id -> profiles.any { it.id == id } }
                    state.copy(
                        availableProfiles = profiles,
                        selectedExportProfileId = currentExportId,
                        selectedTargetProfileId = currentTargetId
                    )
                }
            }
        }
    }

    // --- Complete Application Backup Export ---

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

    // --- Complete Application Restore ---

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

    // --- Single-Profile Backup Export (Phase 5B.3) ---

    fun selectExportProfile(profileId: String) {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                selectedExportProfileId = profileId,
                profileExportValidationError = null,
                profileExportErrorMessage = null,
                profileExportSuccessMessage = null
            )
        }
    }

    fun onProfileExportPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                profileExportPassword = value,
                profileExportValidationError = null,
                profileExportErrorMessage = null,
                profileExportSuccessMessage = null
            )
        }
    }

    fun onProfileExportConfirmPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                profileExportConfirmPassword = value,
                profileExportValidationError = null,
                profileExportErrorMessage = null,
                profileExportSuccessMessage = null
            )
        }
    }

    fun validateProfileExportBeforeLaunch(): Boolean {
        val state = _uiState.value
        if (state.selectedExportProfileId.isNullOrBlank()) {
            _uiState.update { it.copy(profileExportValidationError = "Please select a profile to export.") }
            return false
        }
        if (state.profileExportPassword.length < BackupCryptoEngine.MIN_PASSPHRASE_LENGTH) {
            _uiState.update {
                it.copy(profileExportValidationError = "Password must be at least ${BackupCryptoEngine.MIN_PASSPHRASE_LENGTH} characters.")
            }
            return false
        }
        if (state.profileExportPassword.none { !it.isWhitespace() }) {
            _uiState.update { it.copy(profileExportValidationError = "Password cannot be blank.") }
            return false
        }
        if (state.profileExportPassword != state.profileExportConfirmPassword) {
            _uiState.update { it.copy(profileExportValidationError = "Passwords do not match.") }
            return false
        }
        return true
    }

    fun startProfileExport(destinationUri: Uri) {
        if (!validateProfileExportBeforeLaunch()) return
        val state = _uiState.value
        val profileId = state.selectedExportProfileId ?: return
        if (state.isBusy || state.requiresAppRestart) return

        val passphraseChars = state.profileExportPassword.toCharArray()
        _uiState.update {
            it.copy(
                isExportingProfile = true,
                profileExportProgress = 0f,
                profileExportStatusMessage = "Preparing profile backup…",
                profileExportValidationError = null,
                profileExportErrorMessage = null,
                profileExportSuccessMessage = null
            )
        }

        activeProfileExportJob = viewModelScope.launch {
            try {
                val result = singleProfileExporter.exportProfileBackup(
                    profileId = profileId,
                    destinationUri = destinationUri,
                    passphrase = passphraseChars,
                    onProgress = { progress, message ->
                        _uiState.update {
                            it.copy(profileExportProgress = progress, profileExportStatusMessage = message)
                        }
                    }
                )
                result.onSuccess { exportResult ->
                    _uiState.update {
                        it.copy(
                            isExportingProfile = false,
                            profileExportProgress = 1f,
                            profileExportStatusMessage = null,
                            profileExportPassword = "",
                            profileExportConfirmPassword = "",
                            profileExportSuccessMessage = "Profile '${exportResult.profileName}' saved (${exportResult.accountCount} accounts, ${exportResult.transactionCount} transactions, ${formatByteSize(exportResult.bytesWritten)})."
                        )
                    }
                }.onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isExportingProfile = false,
                            profileExportProgress = 0f,
                            profileExportStatusMessage = null,
                            profileExportErrorMessage = error.message ?: "Profile export failed."
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExportingProfile = false,
                        profileExportProgress = 0f,
                        profileExportStatusMessage = null,
                        profileExportErrorMessage = "Profile export cancelled."
                    )
                }
            } finally {
                passphraseChars.fill('\u0000')
            }
        }
    }

    fun cancelProfileExport() {
        activeProfileExportJob?.cancel()
        activeProfileExportJob = null
    }

    // --- Single-Profile Backup Import & Conflict Resolution (Phase 5B.3) ---

    fun selectProfileImportFile(uri: Uri, displayName: String?) {
        if (_uiState.value.isBusy || _uiState.value.requiresAppRestart) return
        selectedProfileImportUri = uri
        _uiState.update {
            it.copy(
                hasSelectedProfileImportFile = true,
                selectedProfileImportFileName = displayName?.takeIf { name -> name.isNotBlank() } ?: "Selected profile .wqbak",
                preparedProfileImport = null,
                selectedImportStrategy = null,
                strategyPlanSummary = null,
                showProfileImportConfirmDialog = false,
                profileImportErrorMessage = null,
                profileImportSuccessMessage = null
            )
        }
    }

    fun onProfileImportPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                profileImportPassword = value,
                profileImportErrorMessage = null
            )
        }
    }

    fun prepareProfileImport() {
        val uri = selectedProfileImportUri
        if (uri == null) {
            _uiState.update { it.copy(profileImportErrorMessage = "Please select a profile .wqbak file first.") }
            return
        }
        val state = _uiState.value
        if (state.isBusy || state.requiresAppRestart) return
        if (state.profileImportPassword.isEmpty()) {
            _uiState.update { it.copy(profileImportErrorMessage = "Please enter the profile backup password.") }
            return
        }

        val passphraseChars = state.profileImportPassword.toCharArray()
        _uiState.update {
            it.copy(
                isPreparingProfileImport = true,
                profileImportProgress = 0f,
                profileImportStatusMessage = "Verifying profile backup…",
                profileImportErrorMessage = null,
                profileImportSuccessMessage = null,
                preparedProfileImport = null,
                selectedImportStrategy = null,
                strategyPlanSummary = null
            )
        }

        activeProfileImportJob = viewModelScope.launch {
            try {
                val result = singleProfileImporter.prepareProfileImport(
                    sourceUri = uri,
                    passphrase = passphraseChars,
                    onProgress = { progress, message ->
                        _uiState.update {
                            it.copy(profileImportProgress = progress, profileImportStatusMessage = message)
                        }
                    }
                )
                result.onSuccess { prepared ->
                    _uiState.update {
                        it.copy(
                            isPreparingProfileImport = false,
                            profileImportProgress = 1f,
                            profileImportStatusMessage = null,
                            profileImportPassword = "",
                            preparedProfileImport = prepared,
                            selectedImportStrategy = null,
                            selectedTargetProfileId = null,
                            renameNewProfileName = "${prepared.sourceProfile.name} (Imported)",
                            strategyPlanSummary = null
                        )
                    }
                }.onFailure { error ->
                    val isAuthFailure = error is BackupAuthenticationException ||
                        BackupCryptoEngine.isAuthenticationFailure(error)
                    val friendlyMessage = if (isAuthFailure) {
                        BackupAuthenticationException.FRIENDLY_AUTH_ERROR_MESSAGE
                    } else {
                        error.message ?: "Unable to verify profile backup."
                    }
                    _uiState.update {
                        it.copy(
                            isPreparingProfileImport = false,
                            profileImportProgress = 0f,
                            profileImportStatusMessage = null,
                            profileImportPassword = if (isAuthFailure) "" else it.profileImportPassword,
                            profileImportErrorMessage = friendlyMessage
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isPreparingProfileImport = false,
                        profileImportProgress = 0f,
                        profileImportStatusMessage = null,
                        profileImportErrorMessage = "Profile verification cancelled."
                    )
                }
            } finally {
                passphraseChars.fill('\u0000')
            }
        }
    }

    fun selectImportStrategy(strategy: ProfileImportStrategy) {
        val state = _uiState.value
        if (state.isBusy || state.preparedProfileImport == null) return
        _uiState.update { it.copy(selectedImportStrategy = strategy, profileImportErrorMessage = null) }
        recomputeStrategyPlan()
    }

    fun selectTargetProfileForImport(profileId: String) {
        val state = _uiState.value
        if (state.isBusy || state.preparedProfileImport == null) return
        _uiState.update { it.copy(selectedTargetProfileId = profileId, profileImportErrorMessage = null) }
        recomputeStrategyPlan()
    }

    fun onRenameNewProfileNameChanged(name: String) {
        val state = _uiState.value
        if (state.isBusy || state.preparedProfileImport == null) return
        _uiState.update { it.copy(renameNewProfileName = name, profileImportErrorMessage = null) }
        recomputeStrategyPlan()
    }

    private fun recomputeStrategyPlan() {
        val state = _uiState.value
        val prepared = state.preparedProfileImport ?: return
        val strategy = state.selectedImportStrategy ?: return
        viewModelScope.launch {
            val summary = singleProfileImporter.analyzeStrategy(
                prepared = prepared,
                strategy = strategy,
                targetProfileId = state.selectedTargetProfileId,
                newProfileName = state.renameNewProfileName
            )
            _uiState.update { current ->
                if (current.selectedImportStrategy == strategy) {
                    current.copy(strategyPlanSummary = summary)
                } else {
                    current
                }
            }
        }
    }

    fun requestProfileImportConfirmation() {
        if (_uiState.value.canConfirmProfileImport) {
            _uiState.update { it.copy(showProfileImportConfirmDialog = true) }
        }
    }

    fun dismissProfileImportConfirmation() {
        _uiState.update { it.copy(showProfileImportConfirmDialog = false) }
    }

    fun confirmAndExecuteProfileImport() {
        val state = _uiState.value
        val prepared = state.preparedProfileImport ?: return
        val strategy = state.selectedImportStrategy ?: return
        if (!state.canConfirmProfileImport) return

        _uiState.update {
            it.copy(
                showProfileImportConfirmDialog = false,
                isExecutingProfileImport = true,
                profileImportProgress = 0.1f,
                profileImportStatusMessage = "Importing profile data…",
                profileImportErrorMessage = null
            )
        }

        viewModelScope.launch {
            val result = singleProfileImporter.executeImport(
                prepared = prepared,
                strategy = strategy,
                targetProfileId = state.selectedTargetProfileId,
                newProfileName = state.renameNewProfileName,
                onProgress = { progress, message ->
                    _uiState.update {
                        it.copy(profileImportProgress = progress, profileImportStatusMessage = message)
                    }
                }
            )
            result.onSuccess { importResult ->
                val summaryMsg = when (importResult.strategy) {
                    ProfileImportStrategy.MERGE ->
                        "Merged into '${importResult.targetProfileName}': ${importResult.insertedCount} inserted, ${importResult.skippedCount} identical skipped."
                    ProfileImportStrategy.OVERRIDE ->
                        "Replaced '${importResult.targetProfileName}': ${importResult.replacedCount} previous records replaced with ${importResult.insertedCount} imported records."
                    ProfileImportStrategy.RENAME ->
                        "Imported new independent profile '${importResult.targetProfileName}' (${importResult.insertedCount} records)."
                }
                _uiState.update {
                    it.copy(
                        isExecutingProfileImport = false,
                        profileImportProgress = 1f,
                        profileImportStatusMessage = null,
                        preparedProfileImport = null,
                        selectedImportStrategy = null,
                        strategyPlanSummary = null,
                        profileImportSuccessMessage = summaryMsg
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isExecutingProfileImport = false,
                        profileImportProgress = 0f,
                        profileImportStatusMessage = null,
                        profileImportErrorMessage = error.message ?: "Profile import failed. No changes were applied."
                    )
                }
            }
        }
    }

    fun discardPreparedProfileImport() {
        activeProfileImportJob?.cancel()
        activeProfileImportJob = null
        _uiState.update {
            it.copy(
                isPreparingProfileImport = false,
                profileImportProgress = 0f,
                profileImportStatusMessage = null,
                preparedProfileImport = null,
                selectedImportStrategy = null,
                strategyPlanSummary = null,
                showProfileImportConfirmDialog = false
            )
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
