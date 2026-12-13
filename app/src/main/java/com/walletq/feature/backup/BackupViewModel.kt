package com.walletq.feature.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.backup.BackupAuthenticationException
import com.walletq.core.backup.BackupCryptoEngine
import com.walletq.core.backup.BackupExportException
import com.walletq.core.backup.BackupType
import com.walletq.core.backup.CompleteBackupRestorer
import com.walletq.core.backup.DetectedBackupType
import com.walletq.core.backup.ProfileImportStrategy
import com.walletq.core.backup.RestoreRecoveryCoordinator
import com.walletq.core.backup.SingleProfileImporter
import com.walletq.core.backup.UnifiedBackupRouter
import com.walletq.core.backup.UnifiedExportResult
import com.walletq.core.backup.VerifiedBackupPayload
import com.walletq.core.database.repository.PlannedPaymentRepository
import com.walletq.core.database.repository.ProfileRepository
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
    private val router: UnifiedBackupRouter,
    private val completeRestorer: CompleteBackupRestorer,
    private val singleProfileImporter: SingleProfileImporter,
    private val profileRepository: ProfileRepository,
    private val plannedPaymentRepository: PlannedPaymentRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BackupUiState(startupOutcome = RestoreRecoveryCoordinator.lastStartupOutcome)
    )
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var activeExportJob: Job? = null
    private var activeVerifyJob: Job? = null
    private var selectedBackupUri: Uri? = null

    init {
        viewModelScope.launch {
            profileRepository.observeAllProfiles().collect { profiles ->
                _uiState.update { state ->
                    val updatedBackupType = when (val current = state.selectedBackupType) {
                        BackupType.CompleteApplication -> BackupType.CompleteApplication
                        is BackupType.SingleProfile -> {
                            profiles.firstOrNull { it.id == current.profileId }
                                ?.let { BackupType.SingleProfile(it.id, it.name) }
                                ?: BackupType.CompleteApplication
                        }
                    }
                    val validTargetId = state.selectedTargetProfileId
                        ?.takeIf { id -> profiles.any { it.id == id } }
                    state.copy(
                        availableProfiles = profiles,
                        selectedBackupType = updatedBackupType,
                        selectedTargetProfileId = validTargetId
                    )
                }
            }
        }
    }

    // --- Unified Backup Card ---

    fun selectBackupType(type: BackupType) {
        if (_uiState.value.isBusy || _uiState.value.requiresAppRestart) return
        _uiState.update {
            it.copy(
                selectedBackupType = type,
                exportValidationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                password = value,
                exportValidationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }
    }

    fun onConfirmPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                confirmPassword = value,
                exportValidationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }
    }

    fun validateExportBeforeLaunch(): Boolean {
        val state = _uiState.value
        if (state.password.length < BackupCryptoEngine.MIN_PASSPHRASE_LENGTH) {
            _uiState.update {
                it.copy(exportValidationError = "Password must be at least ${BackupCryptoEngine.MIN_PASSPHRASE_LENGTH} characters.")
            }
            return false
        }
        if (state.password.none { !it.isWhitespace() }) {
            _uiState.update { it.copy(exportValidationError = "Password cannot be blank.") }
            return false
        }
        if (state.password != state.confirmPassword) {
            _uiState.update { it.copy(exportValidationError = "Passwords do not match.") }
            return false
        }
        return true
    }

    fun startExport(destinationUri: Uri) {
        if (!validateExportBeforeLaunch()) return
        val state = _uiState.value
        if (state.isBusy || state.requiresAppRestart) return

        val passphraseChars = state.password.toCharArray()
        _uiState.update {
            it.copy(
                isExporting = true,
                exportProgress = 0f,
                exportStatusMessage = "Preparing backup…",
                exportValidationError = null,
                exportErrorMessage = null,
                exportSuccessMessage = null
            )
        }

        activeExportJob = viewModelScope.launch {
            try {
                val result = router.exportBackup(
                    backupType = state.selectedBackupType,
                    destinationUri = destinationUri,
                    passphrase = passphraseChars,
                    onProgress = { progress, message ->
                        _uiState.update {
                            it.copy(exportProgress = progress, exportStatusMessage = message)
                        }
                    }
                )
                result.onSuccess { exportResult ->
                    val message = when (exportResult) {
                        is UnifiedExportResult.CompleteApp ->
                            "Complete backup saved (${formatByteSize(exportResult.bytesWritten)})."
                        is UnifiedExportResult.SingleProfile ->
                            "Profile '${exportResult.result.profileName}' saved (${exportResult.result.accountCount} accounts, ${exportResult.result.transactionCount} transactions, ${formatByteSize(exportResult.bytesWritten)})."
                    }
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            exportProgress = 1f,
                            exportStatusMessage = null,
                            password = "",
                            confirmPassword = "",
                            exportSuccessMessage = message,
                            requiresAppRestart = it.requiresAppRestart || exportResult.requiresAppRestart
                        )
                    }
                }.onFailure { error ->
                    val needsRestart = (error as? BackupExportException)?.requiresAppRestart == true
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            exportProgress = 0f,
                            exportStatusMessage = null,
                            exportErrorMessage = error.message ?: "Backup export failed.",
                            requiresAppRestart = it.requiresAppRestart || needsRestart
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportStatusMessage = null,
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

    // --- Unified Restore Card ---

    fun selectBackupFile(uri: Uri, displayName: String?) {
        if (_uiState.value.isBusy || _uiState.value.requiresAppRestart) return
        selectedBackupUri = uri
        val resolvedName = displayName?.takeIf { it.isNotBlank() } ?: "Selected .wqbak file"

        viewModelScope.launch {
            completeRestorer.cancelPreparedRestore()
            _uiState.update {
                it.copy(
                    selectedBackupFile = SelectedBackupFile(resolvedName),
                    verificationState = BackupVerificationState.IDLE,
                    detectedBackupType = null,
                    completeRestorePreview = null,
                    profileRestorePreview = null,
                    selectedProfileImportStrategy = null,
                    selectedTargetProfileId = null,
                    renameNewProfileName = "",
                    strategyPlanSummary = null,
                    showConfirmDialog = false,
                    restoreProgress = 0f,
                    restoreStatusMessage = null,
                    restoreError = null,
                    restoreSuccess = null
                )
            }
        }
    }

    fun onRestorePasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                restorePassword = value,
                restoreError = null,
                verificationState = if (it.verificationState == BackupVerificationState.FAILED) {
                    BackupVerificationState.IDLE
                } else {
                    it.verificationState
                }
            )
        }
    }

    fun verifyAndPrepareBackup() {
        val uri = selectedBackupUri
        if (uri == null) {
            _uiState.update { it.copy(restoreError = "Please select a .wqbak backup file first.") }
            return
        }
        val state = _uiState.value
        if (state.isBusy || state.requiresAppRestart) return
        if (state.restorePassword.isEmpty()) {
            _uiState.update { it.copy(restoreError = "Please enter the backup password.") }
            return
        }

        val passphraseChars = state.restorePassword.toCharArray()
        _uiState.update {
            it.copy(
                verificationState = BackupVerificationState.VERIFYING,
                restoreProgress = 0f,
                restoreStatusMessage = "Verifying backup…",
                restoreError = null,
                restoreSuccess = null,
                detectedBackupType = null,
                completeRestorePreview = null,
                profileRestorePreview = null,
                selectedProfileImportStrategy = null,
                strategyPlanSummary = null
            )
        }

        activeVerifyJob = viewModelScope.launch {
            try {
                val result = router.verifyAndPrepareBackup(
                    sourceUri = uri,
                    passphrase = passphraseChars,
                    onProgress = { progress, message ->
                        _uiState.update {
                            it.copy(restoreProgress = progress, restoreStatusMessage = message)
                        }
                    }
                )
                result.onSuccess { verified ->
                    when (verified) {
                        is VerifiedBackupPayload.CompleteApp -> {
                            _uiState.update {
                                it.copy(
                                    verificationState = BackupVerificationState.VERIFIED,
                                    detectedBackupType = DetectedBackupType.COMPLETE_APPLICATION,
                                    completeRestorePreview = verified.summary,
                                    profileRestorePreview = null,
                                    restorePassword = "",
                                    restoreProgress = 1f,
                                    restoreStatusMessage = null
                                )
                            }
                        }
                        is VerifiedBackupPayload.SingleProfile -> {
                            val defaultNewName = suggestDistinctProfileName(
                                baseName = verified.prepared.sourceProfile.name,
                                existingNames = _uiState.value.availableProfiles.map { p -> p.name }
                            )
                            _uiState.update {
                                it.copy(
                                    verificationState = BackupVerificationState.VERIFIED,
                                    detectedBackupType = DetectedBackupType.SINGLE_PROFILE,
                                    completeRestorePreview = null,
                                    profileRestorePreview = verified.prepared,
                                    selectedProfileImportStrategy = null,
                                    selectedTargetProfileId = null,
                                    renameNewProfileName = defaultNewName,
                                    strategyPlanSummary = null,
                                    restorePassword = "",
                                    restoreProgress = 1f,
                                    restoreStatusMessage = null
                                )
                            }
                        }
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
                            verificationState = BackupVerificationState.FAILED,
                            restoreProgress = 0f,
                            restoreStatusMessage = null,
                            restorePassword = if (isAuthFailure) "" else it.restorePassword,
                            restoreError = friendlyMessage
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        verificationState = BackupVerificationState.IDLE,
                        restoreProgress = 0f,
                        restoreStatusMessage = null,
                        restoreError = "Backup verification cancelled."
                    )
                }
            } finally {
                passphraseChars.fill('\u0000')
            }
        }
    }

    fun selectProfileImportStrategy(strategy: ProfileImportStrategy) {
        val state = _uiState.value
        if (state.isBusy || state.profileRestorePreview == null) return
        _uiState.update {
            it.copy(
                selectedProfileImportStrategy = strategy,
                explicitCategoryMappings = emptyMap(),
                restoreError = null
            )
        }
        refreshTargetCategoryOptions(state.selectedTargetProfileId, strategy)
        recomputeStrategyPlan()
    }

    fun selectTargetProfile(profileId: String) {
        val state = _uiState.value
        if (state.isBusy || state.profileRestorePreview == null) return
        _uiState.update {
            it.copy(
                selectedTargetProfileId = profileId,
                explicitCategoryMappings = emptyMap(),
                restoreError = null
            )
        }
        refreshTargetCategoryOptions(profileId, state.selectedProfileImportStrategy)
        recomputeStrategyPlan()
    }

    fun setExplicitCategoryMapping(sourceCategoryId: String, targetOptionId: String?) {
        val state = _uiState.value
        if (state.isBusy || state.profileRestorePreview == null) return
        val updated = state.explicitCategoryMappings.toMutableMap()
        if (targetOptionId.isNullOrBlank()) {
            updated.remove(sourceCategoryId)
        } else {
            updated[sourceCategoryId] = targetOptionId
        }
        _uiState.update {
            it.copy(
                explicitCategoryMappings = updated,
                restoreError = null
            )
        }
        recomputeStrategyPlan()
    }

    private fun refreshTargetCategoryOptions(targetProfileId: String?, strategy: ProfileImportStrategy?) {
        if (strategy != ProfileImportStrategy.MERGE || targetProfileId.isNullOrBlank()) {
            _uiState.update { it.copy(targetCategoryOptions = emptyList()) }
            return
        }
        viewModelScope.launch {
            val cats = singleProfileImporter.getTargetCategoriesForMapping(targetProfileId)
            val options = cats.map {
                CategoryMappingOption(id = it.id, name = it.name, transactionType = it.transactionType)
            }
            _uiState.update { current ->
                if (current.selectedTargetProfileId == targetProfileId &&
                    current.selectedProfileImportStrategy == ProfileImportStrategy.MERGE
                ) {
                    current.copy(targetCategoryOptions = options)
                } else {
                    current
                }
            }
        }
    }

    fun onRenameNewProfileNameChanged(name: String) {
        val state = _uiState.value
        if (state.isBusy || state.profileRestorePreview == null) return
        _uiState.update {
            it.copy(
                renameNewProfileName = name,
                restoreError = null
            )
        }
        recomputeStrategyPlan()
    }

    private fun recomputeStrategyPlan() {
        val state = _uiState.value
        val prepared = state.profileRestorePreview ?: return
        val strategy = state.selectedProfileImportStrategy ?: return
        viewModelScope.launch {
            val summary = singleProfileImporter.analyzeStrategy(
                prepared = prepared,
                strategy = strategy,
                targetProfileId = state.selectedTargetProfileId,
                newProfileName = state.renameNewProfileName,
                explicitCategoryMappings = state.explicitCategoryMappings
            )
            _uiState.update { current ->
                if (current.selectedProfileImportStrategy == strategy) {
                    current.copy(strategyPlanSummary = summary)
                } else {
                    current
                }
            }
        }
    }

    fun requestRestoreConfirmation() {
        val state = _uiState.value
        if (state.isBusy || state.requiresAppRestart) return
        val ready = when (state.detectedBackupType) {
            DetectedBackupType.COMPLETE_APPLICATION -> state.completeRestorePreview != null
            DetectedBackupType.SINGLE_PROFILE -> state.canConfirmProfileImport
            null -> false
        }
        if (ready) {
            _uiState.update { it.copy(showConfirmDialog = true) }
        }
    }

    fun dismissRestoreConfirmation() {
        _uiState.update { it.copy(showConfirmDialog = false) }
    }

    fun confirmAndExecuteRestore() {
        val state = _uiState.value
        if (state.isBusy || state.requiresAppRestart) return
        when (state.detectedBackupType) {
            DetectedBackupType.COMPLETE_APPLICATION -> executeCompleteRestore()
            DetectedBackupType.SINGLE_PROFILE -> executeProfileImport(state)
            null -> Unit
        }
    }

    private fun executeCompleteRestore() {
        _uiState.update {
            it.copy(
                showConfirmDialog = false,
                isRestoring = true,
                restoreProgress = 0.1f,
                restoreStatusMessage = "Installing verified complete backup…",
                restoreError = null
            )
        }
        viewModelScope.launch {
            val result = completeRestorer.installPreparedRestore { progress, message ->
                _uiState.update {
                    it.copy(restoreProgress = progress, restoreStatusMessage = message)
                }
            }
            result.onSuccess { installResult ->
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        restoreProgress = 1f,
                        restoreStatusMessage = null,
                        verificationState = BackupVerificationState.IDLE,
                        detectedBackupType = null,
                        completeRestorePreview = null,
                        requiresAppRestart = installResult.requiresAppRestart,
                        restoreSuccess = "Restore verified (${installResult.profileCount} profiles, ${installResult.transactionCount} transactions). Restart WalletQ to finish."
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        restoreProgress = 0f,
                        restoreStatusMessage = null,
                        verificationState = BackupVerificationState.FAILED,
                        completeRestorePreview = null,
                        requiresAppRestart = true,
                        restoreError = error.message ?: "Restore failed and was rolled back."
                    )
                }
            }
        }
    }

    private fun executeProfileImport(state: BackupUiState) {
        val prepared = state.profileRestorePreview ?: return
        val strategy = state.selectedProfileImportStrategy ?: return
        if (!state.canConfirmProfileImport) return

        _uiState.update {
            it.copy(
                showConfirmDialog = false,
                isRestoring = true,
                restoreProgress = 0.1f,
                restoreStatusMessage = "Importing profile data…",
                restoreError = null
            )
        }
        viewModelScope.launch {
            val result = singleProfileImporter.executeImport(
                prepared = prepared,
                strategy = strategy,
                targetProfileId = state.selectedTargetProfileId,
                newProfileName = state.renameNewProfileName,
                explicitCategoryMappings = state.explicitCategoryMappings,
                onProgress = { progress, message ->
                    _uiState.update {
                        it.copy(restoreProgress = progress, restoreStatusMessage = message)
                    }
                }
            )
            result.onSuccess { importResult ->
                runCatching { plannedPaymentRepository.rescheduleAllActiveReminders() }
                val summaryMsg = when (importResult.strategy) {
                    ProfileImportStrategy.MERGE ->
                        "Merged into '${importResult.targetProfileName}': ${importResult.insertedCount} inserted, ${importResult.skippedCount} identical skipped."
                    ProfileImportStrategy.OVERRIDE ->
                        "Replaced '${importResult.targetProfileName}': ${importResult.replacedCount} previous records replaced with ${importResult.insertedCount} imported records."
                    ProfileImportStrategy.RENAME ->
                        "Created new independent profile '${importResult.targetProfileName}' (${importResult.insertedCount} records)."
                }
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        restoreProgress = 1f,
                        restoreStatusMessage = null,
                        verificationState = BackupVerificationState.IDLE,
                        detectedBackupType = null,
                        profileRestorePreview = null,
                        selectedProfileImportStrategy = null,
                        selectedTargetProfileId = null,
                        explicitCategoryMappings = emptyMap(),
                        targetCategoryOptions = emptyList(),
                        strategyPlanSummary = null,
                        restoreSuccess = summaryMsg
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        restoreProgress = 0f,
                        restoreStatusMessage = null,
                        restoreError = error.message ?: "Profile import failed. No changes were applied."
                    )
                }
            }
        }
    }

    fun discardStagedRestore() {
        activeVerifyJob?.cancel()
        activeVerifyJob = null
        viewModelScope.launch {
            completeRestorer.cancelPreparedRestore()
            _uiState.update {
                it.copy(
                    verificationState = BackupVerificationState.IDLE,
                    detectedBackupType = null,
                    completeRestorePreview = null,
                    profileRestorePreview = null,
                    selectedProfileImportStrategy = null,
                    selectedTargetProfileId = null,
                    renameNewProfileName = "",
                    strategyPlanSummary = null,
                    showConfirmDialog = false,
                    restoreProgress = 0f,
                    restoreStatusMessage = null
                )
            }
        }
    }

    private fun suggestDistinctProfileName(baseName: String, existingNames: List<String>): String {
        val normalizedExisting = existingNames.map { it.trim().lowercase() }.toSet()
        if (baseName.trim().lowercase() !in normalizedExisting) return baseName
        val imported = "$baseName (Imported)"
        if (imported.trim().lowercase() !in normalizedExisting) return imported
        var suffix = 2
        while ("$baseName ($suffix)".trim().lowercase() in normalizedExisting) {
            suffix++
        }
        return "$baseName ($suffix)"
    }

    private fun formatByteSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
