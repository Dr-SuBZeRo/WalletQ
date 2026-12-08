package com.walletq.core.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.preferencesDataStoreFile
import com.walletq.core.database.WalletQDatabase
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class PreparedRestoreSummary(
    val exportedAtEpochMs: Long,
    val defaultCurrencyCode: String,
    val resolvedActiveProfileId: String,
    val profileCount: Int,
    val accountCount: Int,
    val transactionCount: Int,
    val budgetCount: Int
)

data class RestoreInstallResult(
    val requiresAppRestart: Boolean,
    val profileCount: Int,
    val transactionCount: Int
)

@Singleton
class CompleteBackupRestorer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: WalletQDatabase,
    private val preferencesRepository: PreferencesRepository,
    private val coordinator: BackupRestoreCoordinator
) {

    private fun stagingDir(): File = File(context.noBackupFilesDir, RestoreRecoveryCoordinator.RESTORE_STAGING_DIR)

    suspend fun prepareRestore(
        sourceUri: Uri,
        passphrase: CharArray,
        onProgress: (Float, String) -> Unit
    ): Result<PreparedRestoreSummary> = withContext(Dispatchers.IO) {
        val stagingDir = stagingDir()
        val decryptedContainerFile = File(stagingDir, "decrypted_${UUID.randomUUID()}.tmp")
        val candidateDbFile = File(stagingDir, RestoreRecoveryCoordinator.CANDIDATE_DB_NAME)
        val journalFile = File(stagingDir, RestoreJournalStore.JOURNAL_FILE_NAME)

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
            onProgress(0.10f, "Verifying header and decrypting backup…")

            val header = context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                BackupCryptoEngine.decryptToStagingFile(
                    inputStream = inputStream,
                    knownFileSize = knownFileSize,
                    outputStagingFile = decryptedContainerFile,
                    passphrase = passphrase,
                    onProgress = { fraction ->
                        onProgress(0.10f + (fraction * 0.45f), "Decrypting backup…")
                    }
                )
            } ?: throw IllegalStateException("Unable to open the selected backup file.")

            require(header.backupMode == BackupCryptoEngine.BACKUP_MODE_COMPLETE_APP) {
                "The selected file is not a Complete Application Backup."
            }

            onProgress(1f, "Backup verified and ready to restore.")
            Result.success(prepareFromAuthenticatedContainer(decryptedContainerFile, onProgress))
        } catch (ce: CancellationException) {
            stagingDir.deleteRecursively()
            throw ce
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            Result.failure(mapPrepareFailure(t))
        } finally {
            decryptedContainerFile.delete()
        }
    }

    internal suspend fun prepareFromAuthenticatedContainer(
        decryptedContainerFile: File,
        onProgress: (Float, String) -> Unit
    ): PreparedRestoreSummary {
        val stagingDir = stagingDir()
        if (stagingDir.exists()) {
            stagingDir.deleteRecursively()
        }
        stagingDir.mkdirs()
        val candidateDbFile = File(stagingDir, RestoreRecoveryCoordinator.CANDIDATE_DB_NAME)
        val journalFile = File(stagingDir, RestoreJournalStore.JOURNAL_FILE_NAME)

        currentCoroutineContext().ensureActive()
        onProgress(0.65f, "Extracting and verifying backup container…")
        val prefsDto = WqPkgContainer.readAndValidateCompleteContainer(
            containerFile = decryptedContainerFile,
            outDbFile = candidateDbFile
        )

        currentCoroutineContext().ensureActive()
        onProgress(0.82f, "Validating SQLite schema and foreign keys…")
        val dbSummary = SqliteBackupValidator.validateCandidateDatabase(candidateDbFile)
        val resolvedActiveProfileId = SqliteBackupValidator.resolveAndValidateActiveProfile(
            prefs = prefsDto,
            dbSummary = dbSummary
        )

        val now = System.currentTimeMillis()
        val alertConfig = prefsDto.toBudgetAlertConfig()
        val journal = RestoreJournal(
            state = RestoreJournalState.PREPARED,
            expectedDefaultCurrencyCode = prefsDto.defaultCurrencyCode.uppercase(),
            expectedActiveProfileId = resolvedActiveProfileId,
            expectedAlertInfoPercent = alertConfig.infoThresholdPercent,
            expectedAlertWarningPercent = alertConfig.warningThresholdPercent,
            expectedAlertHighWarningPercent = alertConfig.highWarningThresholdPercent,
            expectedAlertExhaustedPercent = alertConfig.exhaustedThresholdPercent,
            expectedOnboardingCompleted = prefsDto.onboardingCompleted,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        RestoreJournalStore.write(journalFile, journal)

        onProgress(1f, "Backup verified and ready to restore.")
        return PreparedRestoreSummary(
            exportedAtEpochMs = prefsDto.exportedAtEpochMs,
            defaultCurrencyCode = prefsDto.defaultCurrencyCode.uppercase(),
            resolvedActiveProfileId = resolvedActiveProfileId,
            profileCount = dbSummary.profileCount,
            accountCount = dbSummary.accountCount,
            transactionCount = dbSummary.transactionCount,
            budgetCount = dbSummary.budgetCount
        )
    }

    suspend fun installPreparedRestore(
        onProgress: (Float, String) -> Unit
    ): Result<RestoreInstallResult> = withContext(Dispatchers.IO) {
        val stagingDir = stagingDir()
        val journalFile = File(stagingDir, RestoreJournalStore.JOURNAL_FILE_NAME)
        val candidateDbFile = File(stagingDir, RestoreRecoveryCoordinator.CANDIDATE_DB_NAME)
        val dbBackupFile = File(stagingDir, RestoreRecoveryCoordinator.DB_BACKUP_NAME)
        val prefsBackupFile = File(stagingDir, RestoreRecoveryCoordinator.PREFS_BACKUP_NAME)
        val liveDbFile = context.getDatabasePath(WalletQDatabase.DATABASE_NAME)
        val livePrefsFile = context.preferencesDataStoreFile(RestoreRecoveryCoordinator.DATASTORE_NAME)

        coordinator.withBackupLock {
            var preservationStarted = false
            try {
                val preparedJournal = RestoreJournalStore.read(journalFile)
                    ?: throw IllegalStateException("No verified restore staging session is ready.")
                require(preparedJournal.state == RestoreJournalState.PREPARED) {
                    "Prepared restore state is invalid (${preparedJournal.state})."
                }
                require(candidateDbFile.exists() && candidateDbFile.length() > 0L) {
                    "Staged candidate database is missing."
                }

                onProgress(0.15f, "Preserving existing database and preferences…")
                coordinator.markDatabaseClosed()
                database.close()

                preservationStarted = true
                if (liveDbFile.exists()) {
                    RestoreRecoveryCoordinator.copyFileSynced(liveDbFile, dbBackupFile)
                }
                if (livePrefsFile.exists()) {
                    RestoreRecoveryCoordinator.copyFileSynced(livePrefsFile, prefsBackupFile)
                }
                RestoreRecoveryCoordinator.deleteWalAndShm(liveDbFile)

                var currentJournal = preparedJournal.copy(
                    state = RestoreJournalState.OLD_STATE_PRESERVED,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                RestoreJournalStore.write(journalFile, currentJournal)

                onProgress(0.45f, "Installing restored database…")
                RestoreRecoveryCoordinator.copyFileSynced(candidateDbFile, liveDbFile)
                RestoreRecoveryCoordinator.deleteWalAndShm(liveDbFile)
                currentJournal = currentJournal.copy(
                    state = RestoreJournalState.DATABASE_INSTALLED,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                RestoreJournalStore.write(journalFile, currentJournal)

                onProgress(0.70f, "Installing restored preferences…")
                val restoredPrefs = UserPreferences(
                    defaultCurrencyCode = preparedJournal.expectedDefaultCurrencyCode,
                    activeProfileId = preparedJournal.expectedActiveProfileId,
                    onboardingCompleted = preparedJournal.expectedOnboardingCompleted,
                    budgetAlertConfig = BudgetAlertConfig(
                        infoThresholdPercent = preparedJournal.expectedAlertInfoPercent,
                        warningThresholdPercent = preparedJournal.expectedAlertWarningPercent,
                        highWarningThresholdPercent = preparedJournal.expectedAlertHighWarningPercent,
                        exhaustedThresholdPercent = preparedJournal.expectedAlertExhaustedPercent
                    ).let { if (it.isValid()) it else BudgetAlertConfig() }
                )
                preferencesRepository.applyRestoredPreferences(restoredPrefs)
                currentJournal = currentJournal.copy(
                    state = RestoreJournalState.PREFERENCES_INSTALLED,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                RestoreJournalStore.write(journalFile, currentJournal)

                onProgress(0.90f, "Verifying restored database and preferences…")
                val verifiedDb = SqliteBackupValidator.validateCandidateDatabase(liveDbFile)
                require(verifiedDb.profileIds.contains(preparedJournal.expectedActiveProfileId)) {
                    "Restored database does not contain the expected active profile."
                }
                val livePrefsAfter = preferencesRepository.userPreferencesFlow.first()
                require(
                    livePrefsAfter.defaultCurrencyCode.equals(
                        preparedJournal.expectedDefaultCurrencyCode,
                        ignoreCase = true
                    )
                ) {
                    "Restored default currency preference verification failed."
                }
                require(livePrefsAfter.activeProfileId == preparedJournal.expectedActiveProfileId) {
                    "Restored active profile preference verification failed."
                }

                currentJournal = currentJournal.copy(
                    state = RestoreJournalState.NEW_STATE_VERIFIED,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
                RestoreJournalStore.write(journalFile, currentJournal)

                onProgress(1f, "Restore verified. Restart WalletQ to finish.")
                Result.success(
                    RestoreInstallResult(
                        requiresAppRestart = true,
                        profileCount = verifiedDb.profileCount,
                        transactionCount = verifiedDb.transactionCount
                    )
                )
            } catch (t: Throwable) {
                if (preservationStarted) {
                    runCatching { RestoreRecoveryCoordinator.recoverIfNeeded(context) }
                }
                Result.failure(
                    IllegalStateException(
                        "Restore failed and previous data was rolled back: ${t.message ?: "Unknown error"}",
                        t
                    )
                )
            }
        }
    }

    suspend fun cancelPreparedRestore() = withContext(Dispatchers.IO) {
        val stagingDir = stagingDir()
        val journalFile = File(stagingDir, RestoreJournalStore.JOURNAL_FILE_NAME)
        val journal = runCatching { RestoreJournalStore.read(journalFile) }.getOrNull()
        if (journal == null || journal.state == RestoreJournalState.PREPARED) {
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

    companion object {
        private const val MIN_FREE_SPACE_BUFFER_BYTES = 16L * 1024L * 1024L

        internal fun mapPrepareFailure(t: Throwable): Throwable {
            if (t is BackupAuthenticationException) return t
            if (BackupCryptoEngine.isAuthenticationFailure(t)) {
                return BackupAuthenticationException(
                    message = BackupAuthenticationException.FRIENDLY_AUTH_ERROR_MESSAGE,
                    cause = t
                )
            }
            return when (t) {
                is IllegalArgumentException -> t
                is EOFException -> IllegalArgumentException(
                    "The selected backup file is incomplete or truncated.",
                    t
                )
                is IOException -> IOException(
                    "Unable to read the selected backup file. Please check file access and available storage.",
                    t
                )
                else -> IllegalStateException(
                    "Unable to verify the selected backup file. Please try again.",
                    t
                )
            }
        }
    }
}
