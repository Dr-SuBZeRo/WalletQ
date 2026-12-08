package com.walletq.core.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface BackupType {
    data object CompleteApplication : BackupType
    data class SingleProfile(val profileId: String, val profileName: String) : BackupType
}

enum class DetectedBackupType {
    COMPLETE_APPLICATION,
    SINGLE_PROFILE
}

sealed interface VerifiedBackupPayload {
    val detectedType: DetectedBackupType

    data class CompleteApp(val summary: PreparedRestoreSummary) : VerifiedBackupPayload {
        override val detectedType: DetectedBackupType = DetectedBackupType.COMPLETE_APPLICATION
    }

    data class SingleProfile(val prepared: PreparedProfileImport) : VerifiedBackupPayload {
        override val detectedType: DetectedBackupType = DetectedBackupType.SINGLE_PROFILE
    }
}

sealed interface UnifiedExportResult {
    val bytesWritten: Long
    val requiresAppRestart: Boolean

    data class CompleteApp(val result: BackupExportResult) : UnifiedExportResult {
        override val bytesWritten: Long = result.bytesWritten
        override val requiresAppRestart: Boolean = result.requiresAppRestart
    }

    data class SingleProfile(val result: ProfileExportResult) : UnifiedExportResult {
        override val bytesWritten: Long = result.bytesWritten
        override val requiresAppRestart: Boolean = false
    }
}

/**
 * Unified routing layer for Phase 5B.4 that dispatches exports and authenticated restore
 * payloads to CompleteBackupExporter/Restorer and SingleProfileExporter/Importer without
 * duplicating cryptography, validation, or transaction logic.
 */
@Singleton
class UnifiedBackupRouter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val completeExporter: CompleteBackupExporter,
    private val completeRestorer: CompleteBackupRestorer,
    private val singleProfileExporter: SingleProfileExporter,
    private val singleProfileImporter: SingleProfileImporter
) {

    suspend fun exportBackup(
        backupType: BackupType,
        destinationUri: Uri,
        passphrase: CharArray,
        onProgress: (Float, String) -> Unit
    ): Result<UnifiedExportResult> {
        return when (backupType) {
            BackupType.CompleteApplication -> {
                completeExporter.exportEncryptedBackup(destinationUri, passphrase, onProgress)
                    .map { UnifiedExportResult.CompleteApp(it) }
            }
            is BackupType.SingleProfile -> {
                singleProfileExporter.exportProfileBackup(
                    profileId = backupType.profileId,
                    destinationUri = destinationUri,
                    passphrase = passphrase,
                    onProgress = onProgress
                ).map { UnifiedExportResult.SingleProfile(it) }
            }
        }
    }

    suspend fun verifyAndPrepareBackup(
        sourceUri: Uri,
        passphrase: CharArray,
        onProgress: (Float, String) -> Unit
    ): Result<VerifiedBackupPayload> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.noBackupFilesDir, "unified_verify_staging")
        val decryptedTempFile = File(stagingDir, "decrypted_${UUID.randomUUID()}.tmp")

        try {
            require(passphrase.isNotEmpty()) { "Backup password cannot be empty." }
            onProgress(0.05f, "Inspecting backup file…")

            val knownFileSize = queryOpenableSize(sourceUri)
            if (knownFileSize != null) {
                val minSize = (BackupCryptoEngine.HEADER_SIZE + BackupCryptoEngine.GCM_TAG_BYTES).toLong()
                require(knownFileSize >= minSize) {
                    "Selected file is too small to be a valid WalletQ backup."
                }
                require(knownFileSize <= BackupCryptoEngine.MAX_CIPHERTEXT_SIZE) {
                    "Selected file exceeds the maximum supported WalletQ backup size."
                }
                val requiredSpace = (knownFileSize * 2L) + MIN_FREE_SPACE_BUFFER_BYTES
                require(context.noBackupFilesDir.usableSpace >= requiredSpace) {
                    "Not enough free device storage to stage and verify this backup."
                }
            }

            if (stagingDir.exists()) {
                stagingDir.deleteRecursively()
            }
            stagingDir.mkdirs()

            currentCoroutineContext().ensureActive()
            onProgress(0.10f, "Authenticating and decrypting backup…")

            val header = context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                BackupCryptoEngine.decryptToStagingFile(
                    inputStream = inputStream,
                    knownFileSize = knownFileSize,
                    outputStagingFile = decryptedTempFile,
                    passphrase = passphrase,
                    onProgress = { fraction ->
                        onProgress(0.10f + (fraction * 0.45f), "Decrypting backup…")
                    }
                )
            } ?: throw IllegalStateException("Unable to open the selected backup file.")

            // Route strictly by authenticated backupMode (GCM AAD-bound) + payload validation
            val verified: VerifiedBackupPayload = when (header.backupMode) {
                BackupCryptoEngine.BACKUP_MODE_COMPLETE_APP -> {
                    val summary = completeRestorer.prepareFromAuthenticatedContainer(
                        decryptedContainerFile = decryptedTempFile,
                        onProgress = onProgress
                    )
                    VerifiedBackupPayload.CompleteApp(summary)
                }
                BackupCryptoEngine.BACKUP_MODE_SINGLE_PROFILE -> {
                    val prepared = singleProfileImporter.prepareFromAuthenticatedJson(
                        decryptedJsonFile = decryptedTempFile,
                        onProgress = onProgress
                    )
                    VerifiedBackupPayload.SingleProfile(prepared)
                }
                else -> throw IllegalArgumentException("Unsupported backup mode: ${header.backupMode}")
            }

            Result.success(verified)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(CompleteBackupRestorer.mapPrepareFailure(t))
        } finally {
            decryptedTempFile.delete()
            stagingDir.deleteRecursively()
        }
    }

    private fun queryOpenableSize(uri: Uri): Long? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        cursor.getLong(idx).takeIf { it >= 0L }
                    } else null
                } else null
            }
        }.getOrNull()
    }

    private companion object {
        const val MIN_FREE_SPACE_BUFFER_BYTES = 16L * 1024L * 1024L
    }
}
