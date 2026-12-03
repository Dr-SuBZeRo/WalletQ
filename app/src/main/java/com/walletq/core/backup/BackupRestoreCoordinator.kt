package com.walletq.core.backup

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates application-wide backup/restore exclusivity across Room writes
 * and DataStore preference mutations.
 */
@Singleton
class BackupRestoreCoordinator @Inject constructor() {

    private val lock = Mutex()
    private val databaseClosedForBackup = AtomicBoolean(false)

    val isDatabaseClosed: Boolean
        get() = databaseClosedForBackup.get()

    fun markDatabaseClosed() {
        databaseClosedForBackup.set(true)
    }

    fun clearDatabaseClosedFlag() {
        databaseClosedForBackup.set(false)
    }

    /**
     * Guards normal repository and preference write operations.
     * Rejects writes if Room was intentionally closed for an API 26-29 snapshot.
     */
    suspend fun <T> withWriteAccess(block: suspend () -> T): T {
        return lock.withLock {
            check(!databaseClosedForBackup.get()) {
                "Database is closed for backup snapshot. Please restart WalletQ."
            }
            block()
        }
    }

    /**
     * Acquires exclusive backup/restore lock, ensuring all in-flight Room transactions
     * and DataStore edits complete before snapshot or restore begins.
     */
    suspend fun <T> withBackupLock(block: suspend () -> T): T {
        return lock.withLock {
            block()
        }
    }
}
