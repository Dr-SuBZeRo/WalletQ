package com.walletq.core.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

@Serializable
enum class RestoreJournalState {
    PREPARED,
    OLD_STATE_PRESERVED,
    DATABASE_INSTALLED,
    PREFERENCES_INSTALLED,
    NEW_STATE_VERIFIED,
    COMMITTED,
    ROLLBACK_FAILED
}

@Serializable
data class RestoreJournal(
    val state: RestoreJournalState,
    val expectedDefaultCurrencyCode: String,
    val expectedActiveProfileId: String,
    val expectedAlertInfoPercent: Int,
    val expectedAlertWarningPercent: Int,
    val expectedAlertHighWarningPercent: Int,
    val expectedAlertExhaustedPercent: Int,
    val expectedOnboardingCompleted: Boolean = true,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val errorMessage: String? = null
)

object RestoreJournalStore {

    const val JOURNAL_FILE_NAME = "restore_journal.json"
    private val JSON = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        prettyPrint = true
    }

    fun write(journalFile: File, journal: RestoreJournal) {
        journalFile.parentFile?.mkdirs()
        val tempFile = File(journalFile.parentFile, "$JOURNAL_FILE_NAME.tmp")
        val bytes = JSON.encodeToString(journal).toByteArray(StandardCharsets.UTF_8)
        FileOutputStream(tempFile).use { fos ->
            fos.write(bytes)
            fos.fd.sync()
        }
        if (journalFile.exists() && !journalFile.delete()) {
            throw IllegalStateException("Unable to replace existing restore journal.")
        }
        if (!tempFile.renameTo(journalFile)) {
            throw IllegalStateException("Unable to commit restore journal transition.")
        }
        syncDirectory(journalFile.parentFile)
    }

    fun read(journalFile: File): RestoreJournal? {
        if (!journalFile.exists() || !journalFile.isFile) return null
        val text = journalFile.readText(StandardCharsets.UTF_8)
        return JSON.decodeFromString(text)
    }

    fun syncDirectory(dir: File?) {
        if (dir == null || !dir.exists()) return
        runCatching {
            val osClass = Class.forName("android.system.Os")
            val osConstants = Class.forName("android.system.OsConstants")
            val oRdOnly = osConstants.getField("O_RDONLY").getInt(null)
            val openMethod = osClass.getMethod("open", String::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            val fsyncMethod = osClass.getMethod("fsync", java.io.FileDescriptor::class.java)
            val closeMethod = osClass.getMethod("close", java.io.FileDescriptor::class.java)
            val fd = openMethod.invoke(null, dir.absolutePath, oRdOnly, 0) as java.io.FileDescriptor
            try {
                fsyncMethod.invoke(null, fd)
            } finally {
                closeMethod.invoke(null, fd)
            }
        }
    }
}
