package com.walletq.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.preferencesDataStoreFile
import com.walletq.core.database.WalletQDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

sealed interface RestoreStartupOutcome {
    data object Normal : RestoreStartupOutcome
    data object CommittedAfterRestart : RestoreStartupOutcome
    data object RolledBack : RestoreStartupOutcome
    data class RollbackFailed(val message: String) : RestoreStartupOutcome
}

/**
 * Runs synchronously before Hilt initializes WalletQDatabase or DataStore,
 * ensuring any interrupted full restore is cleanly committed or rolled back.
 */
object RestoreRecoveryCoordinator {

    const val RESTORE_STAGING_DIR = "restore_staging"
    const val CANDIDATE_DB_NAME = "candidate.db"
    const val DB_BACKUP_NAME = "walletq.db.bak"
    const val PREFS_BACKUP_NAME = "walletq_preferences.preferences_pb.bak"
    const val DATASTORE_NAME = "walletq_preferences"

    @Volatile
    var lastStartupOutcome: RestoreStartupOutcome = RestoreStartupOutcome.Normal
        private set

    fun recoverIfNeeded(context: Context): RestoreStartupOutcome {
        val stagingDir = File(context.noBackupFilesDir, RESTORE_STAGING_DIR)
        val journalFile = File(stagingDir, RestoreJournalStore.JOURNAL_FILE_NAME)
        val dbFile = context.getDatabasePath(WalletQDatabase.DATABASE_NAME)
        val prefsFile = context.preferencesDataStoreFile(DATASTORE_NAME)

        val outcome = recoverWithFiles(
            stagingDir = stagingDir,
            journalFile = journalFile,
            liveDbFile = dbFile,
            livePrefsFile = prefsFile,
            dbValidator = { file -> SqliteBackupValidator.validateCandidateDatabase(file) }
        )
        lastStartupOutcome = outcome
        return outcome
    }

    /**
     * Pure file-level recovery entry point testable on JVM without Android Context.
     */
    internal fun recoverWithFiles(
        stagingDir: File,
        journalFile: File,
        liveDbFile: File,
        livePrefsFile: File,
        dbValidator: (File) -> ValidatedDatabaseSummary
    ): RestoreStartupOutcome {
        val journal = runCatching { RestoreJournalStore.read(journalFile) }.getOrNull()
        if (journal == null) {
            return RestoreStartupOutcome.Normal
        }

        val dbBackupFile = File(stagingDir, DB_BACKUP_NAME)
        val prefsBackupFile = File(stagingDir, PREFS_BACKUP_NAME)
        val candidateDbFile = File(stagingDir, CANDIDATE_DB_NAME)

        return when (journal.state) {
            RestoreJournalState.PREPARED -> {
                cleanupStagingFiles(stagingDir, journalFile, candidateDbFile, dbBackupFile, prefsBackupFile)
                RestoreStartupOutcome.Normal
            }

            RestoreJournalState.OLD_STATE_PRESERVED,
            RestoreJournalState.DATABASE_INSTALLED,
            RestoreJournalState.PREFERENCES_INSTALLED -> {
                performRollback(
                    stagingDir = stagingDir,
                    journalFile = journalFile,
                    journal = journal,
                    liveDbFile = liveDbFile,
                    livePrefsFile = livePrefsFile,
                    dbBackupFile = dbBackupFile,
                    prefsBackupFile = prefsBackupFile,
                    candidateDbFile = candidateDbFile,
                    dbValidator = dbValidator
                )
            }

            RestoreJournalState.NEW_STATE_VERIFIED -> {
                val revalidated = runCatching {
                    val summary = dbValidator(liveDbFile)
                    require(journal.expectedActiveProfileId in summary.profileIds) {
                        "Restored active profile '${journal.expectedActiveProfileId}' missing in database."
                    }
                    require(livePrefsFile.exists() && livePrefsFile.length() > 0L) {
                        "Restored preferences file is missing or empty."
                    }
                }
                if (revalidated.isSuccess) {
                    RestoreJournalStore.write(
                        journalFile,
                        journal.copy(
                            state = RestoreJournalState.COMMITTED,
                            updatedAtEpochMs = System.currentTimeMillis()
                        )
                    )
                    cleanupStagingFiles(stagingDir, journalFile, candidateDbFile, dbBackupFile, prefsBackupFile)
                    RestoreStartupOutcome.CommittedAfterRestart
                } else {
                    performRollback(
                        stagingDir = stagingDir,
                        journalFile = journalFile,
                        journal = journal,
                        liveDbFile = liveDbFile,
                        livePrefsFile = livePrefsFile,
                        dbBackupFile = dbBackupFile,
                        prefsBackupFile = prefsBackupFile,
                        candidateDbFile = candidateDbFile,
                        dbValidator = dbValidator
                    )
                }
            }

            RestoreJournalState.COMMITTED -> {
                cleanupStagingFiles(stagingDir, journalFile, candidateDbFile, dbBackupFile, prefsBackupFile)
                RestoreStartupOutcome.Normal
            }

            RestoreJournalState.ROLLBACK_FAILED -> {
                RestoreStartupOutcome.RollbackFailed(
                    journal.errorMessage ?: "Previous restore rollback failed. Backup files preserved in restore_staging."
                )
            }
        }
    }

    internal fun performRollback(
        stagingDir: File,
        journalFile: File,
        journal: RestoreJournal,
        liveDbFile: File,
        livePrefsFile: File,
        dbBackupFile: File,
        prefsBackupFile: File,
        candidateDbFile: File,
        dbValidator: (File) -> ValidatedDatabaseSummary
    ): RestoreStartupOutcome {
        return try {
            require(dbBackupFile.exists() && dbBackupFile.length() > 0L) {
                "Preserved database backup is missing."
            }
            require(prefsBackupFile.exists() && prefsBackupFile.length() > 0L) {
                "Preserved preferences backup is missing."
            }

            deleteWalAndShm(liveDbFile)
            copyFileSynced(dbBackupFile, liveDbFile)
            copyFileSynced(prefsBackupFile, livePrefsFile)

            // Verify both rolled-back artifacts before deleting backups
            dbValidator(liveDbFile)
            require(livePrefsFile.exists() && livePrefsFile.length() > 0L) {
                "Rolled-back preferences file verification failed."
            }

            cleanupStagingFiles(stagingDir, journalFile, candidateDbFile, dbBackupFile, prefsBackupFile)
            RestoreStartupOutcome.RolledBack
        } catch (t: Throwable) {
            runCatching {
                RestoreJournalStore.write(
                    journalFile,
                    journal.copy(
                        state = RestoreJournalState.ROLLBACK_FAILED,
                        updatedAtEpochMs = System.currentTimeMillis(),
                        errorMessage = t.message ?: "Rollback failed."
                    )
                )
            }
            RestoreStartupOutcome.RollbackFailed(
                t.message ?: "Rollback failed; preserved backup files were retained."
            )
        }
    }

    fun copyFileSynced(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        FileInputStream(src).use { fis ->
            FileOutputStream(dst).use { fos ->
                fis.copyTo(fos, bufferSize = 65_536)
                fos.fd.sync()
            }
        }
        RestoreJournalStore.syncDirectory(dst.parentFile)
    }

    fun deleteWalAndShm(dbFile: File) {
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun cleanupStagingFiles(
        stagingDir: File,
        journalFile: File,
        candidateDbFile: File,
        dbBackupFile: File,
        prefsBackupFile: File
    ) {
        candidateDbFile.delete()
        dbBackupFile.delete()
        prefsBackupFile.delete()
        journalFile.delete()
        stagingDir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".tmp") || file.name.endsWith(".wqpkg")) {
                file.delete()
            }
        }
    }
}
