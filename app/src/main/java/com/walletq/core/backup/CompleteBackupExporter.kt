package com.walletq.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import com.walletq.core.database.WalletQDatabase
import com.walletq.core.datastore.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class BackupExportResult(
    val bytesWritten: Long,
    val requiresAppRestart: Boolean
)

@Singleton
class CompleteBackupExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: WalletQDatabase,
    private val preferencesRepository: PreferencesRepository,
    private val coordinator: BackupRestoreCoordinator
) {

    suspend fun exportEncryptedBackup(
        destinationUri: android.net.Uri,
        passphrase: CharArray,
        onProgress: (Float, String) -> Unit
    ): Result<BackupExportResult> = withContext(Dispatchers.IO) {
        var closedDatabase = false
        val stagingDir = File(context.noBackupFilesDir, "backup_staging").apply { mkdirs() }
        val runId = UUID.randomUUID().toString()
        val snapshotFile = File(stagingDir, "snapshot_$runId.db")
        val containerFile = File(stagingDir, "container_$runId.wqpkg")

        try {
            BackupCryptoEngine.validatePassphrase(passphrase)
            onProgress(0.05f, "Acquiring backup lock…")

            coordinator.withBackupLock {
                currentCoroutineContext().ensureActive()
                onProgress(0.15f, "Reading preferences…")
                val prefs = preferencesRepository.userPreferencesFlow.first()
                val prefsDto = PortablePreferencesDto.fromUserPreferences(
                    prefs = prefs,
                    exportedAtEpochMs = System.currentTimeMillis()
                )
                val prefsBytes = PortablePreferencesDto.toJsonBytes(prefsDto)

                onProgress(0.25f, "Creating consistent database snapshot…")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val escapedPath = snapshotFile.absolutePath.replace("'", "''")
                    database.openHelper.writableDatabase.execSQL("VACUUM INTO '$escapedPath'")
                } else {
                    coordinator.markDatabaseClosed()
                    val writableDb = database.openHelper.writableDatabase
                    writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                        require(cursor.moveToFirst()) { "WAL checkpoint returned no result." }
                        val busy = cursor.getInt(0)
                        val logFrames = cursor.getInt(1)
                        val checkpointedFrames = cursor.getInt(2)
                        require(busy == 0 && logFrames == checkpointedFrames) {
                            "Database is busy and could not complete WAL checkpoint."
                        }
                    }
                    database.close()
                    closedDatabase = true
                    File(stagingDir, "pending_backup_restart.marker").writeText("pending")

                    val liveDbFile = context.getDatabasePath(WalletQDatabase.DATABASE_NAME)
                    require(liveDbFile.exists()) { "Live database file does not exist." }
                    FileInputStream(liveDbFile).use { fis ->
                        FileOutputStream(snapshotFile).use { fos ->
                            fis.copyTo(fos, bufferSize = 65_536)
                            fos.fd.sync()
                        }
                    }
                }

                currentCoroutineContext().ensureActive()
                onProgress(0.45f, "Verifying database integrity…")
                verifySqliteSnapshot(snapshotFile)

                currentCoroutineContext().ensureActive()
                onProgress(0.55f, "Packaging backup container…")
                WqPkgContainer.writeCompleteContainer(
                    dbFile = snapshotFile,
                    prefsJsonBytes = prefsBytes,
                    outputFile = containerFile
                )

                currentCoroutineContext().ensureActive()
                onProgress(0.65f, "Encrypting backup…")
                val outStream = context.contentResolver.openOutputStream(destinationUri, "w")
                    ?: throw IllegalStateException("Unable to open destination file for writing.")
                outStream.use { os ->
                    BackupCryptoEngine.encryptFile(
                        inputFile = containerFile,
                        outputStream = os,
                        passphrase = passphrase,
                        backupMode = BackupCryptoEngine.BACKUP_MODE_COMPLETE_APP,
                        schemaVersion = BackupCryptoEngine.SCHEMA_VERSION,
                        onProgress = { encProgress ->
                            onProgress(0.65f + (encProgress * 0.35f), "Encrypting backup…")
                        }
                    )
                }
            }

            onProgress(1f, "Backup complete.")
            Result.success(
                BackupExportResult(
                    bytesWritten = containerFile.length() + BackupCryptoEngine.HEADER_SIZE + BackupCryptoEngine.GCM_TAG_BYTES,
                    requiresAppRestart = closedDatabase
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(
                BackupExportException(
                    message = t.message ?: "Failed to export encrypted backup.",
                    requiresAppRestart = closedDatabase,
                    cause = t
                )
            )
        } finally {
            snapshotFile.delete()
            containerFile.delete()
        }
    }

    private fun verifySqliteSnapshot(snapshotFile: File) {
        SQLiteDatabase.openDatabase(
            snapshotFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.rawQuery("PRAGMA integrity_check", null).use { c ->
                require(c.moveToFirst() && c.getString(0).equals("ok", ignoreCase = true)) {
                    "Snapshot integrity check failed."
                }
            }
            db.rawQuery("PRAGMA user_version", null).use { c ->
                require(c.moveToFirst() && c.getInt(0) == BackupCryptoEngine.SCHEMA_VERSION) {
                    "Unexpected snapshot schema version."
                }
            }
            db.rawQuery("PRAGMA foreign_key_check", null).use { c ->
                require(c.count == 0) {
                    "Snapshot failed foreign key integrity verification."
                }
            }
        }
    }
}

class BackupExportException(
    override val message: String,
    val requiresAppRestart: Boolean,
    override val cause: Throwable? = null
) : Exception(message, cause)
