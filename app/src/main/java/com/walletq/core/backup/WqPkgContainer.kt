package com.walletq.core.backup

import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

@Serializable
data class PortablePreferencesDto(
    val formatVersion: Int = 1,
    val schemaVersion: Int = BackupCryptoEngine.SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val defaultCurrencyCode: String,
    val activeProfileId: String?,
    val budgetAlertInfoPercent: Int = 50,
    val budgetAlertWarningPercent: Int = 75,
    val budgetAlertHighWarningPercent: Int = 90,
    val budgetAlertExhaustedPercent: Int = 100,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val dynamicColor: Boolean = true,
    val onboardingCompleted: Boolean = true
) {
    companion object {
        private val JSON = Json {
            ignoreUnknownKeys = false
            encodeDefaults = true
        }

        fun fromUserPreferences(prefs: UserPreferences, exportedAtEpochMs: Long): PortablePreferencesDto {
            return PortablePreferencesDto(
                exportedAtEpochMs = exportedAtEpochMs,
                defaultCurrencyCode = prefs.defaultCurrencyCode,
                activeProfileId = prefs.activeProfileId,
                budgetAlertInfoPercent = prefs.budgetAlertConfig.infoThresholdPercent,
                budgetAlertWarningPercent = prefs.budgetAlertConfig.warningThresholdPercent,
                budgetAlertHighWarningPercent = prefs.budgetAlertConfig.highWarningThresholdPercent,
                budgetAlertExhaustedPercent = prefs.budgetAlertConfig.exhaustedThresholdPercent,
                themeMode = prefs.themeMode.name,
                dynamicColor = prefs.dynamicColor,
                onboardingCompleted = prefs.onboardingCompleted
            )
        }

        fun toJsonBytes(dto: PortablePreferencesDto): ByteArray {
            return JSON.encodeToString(dto).toByteArray(StandardCharsets.UTF_8)
        }

        fun fromJsonBytes(bytes: ByteArray): PortablePreferencesDto {
            return JSON.decodeFromString(bytes.toString(StandardCharsets.UTF_8))
        }
    }

    fun toBudgetAlertConfig(): BudgetAlertConfig {
        val candidate = BudgetAlertConfig(
            infoThresholdPercent = budgetAlertInfoPercent,
            warningThresholdPercent = budgetAlertWarningPercent,
            highWarningThresholdPercent = budgetAlertHighWarningPercent,
            exhaustedThresholdPercent = budgetAlertExhaustedPercent
        )
        return if (candidate.isValid()) candidate else BudgetAlertConfig()
    }
}

/**
 * Exact WQPKG v1 uncompressed binary container framing for Complete Application Backups:
 * - 12-byte header: "WQPKG\x01" (6B) + version=1 (2B) + entryCount=2 (2B) + compression=0 (1B) + reserved=0 (1B)
 * - Entry 0: "walletq_v9.db" (legacy v7 and v8 names accepted on import; <= 127 MiB)
 * - Entry 1: "preferences_v1.json" (<= 1 MiB)
 */
object WqPkgContainer {

    val MAGIC: ByteArray = byteArrayOf(
        'W'.code.toByte(),
        'Q'.code.toByte(),
        'P'.code.toByte(),
        'K'.code.toByte(),
        'G'.code.toByte(),
        0x01
    )

    const val CONTAINER_VERSION = 1
    const val ENTRY_COUNT = 2
    const val COMPRESSION_NONE = 0
    const val ENTRY_DATABASE = "walletq_v9.db"
    const val LEGACY_ENTRY_DATABASE_V8 = "walletq_v8.db"
    const val LEGACY_ENTRY_DATABASE_V7 = "walletq_v7.db"
    const val ENTRY_PREFERENCES = "preferences_v1.json"

    const val MAX_DB_ENTRY_SIZE = 127L * 1024L * 1024L
    const val MAX_PREFS_ENTRY_SIZE = 1L * 1024L * 1024L
    const val MAX_TOTAL_CONTAINER_SIZE = BackupCryptoEngine.MAX_PLAINTEXT_SIZE
    private const val STREAM_BUFFER_SIZE = 65_536

    fun writeCompleteContainer(
        dbFile: File,
        prefsJsonBytes: ByteArray,
        outputFile: File
    ) {
        require(dbFile.exists() && dbFile.isFile) { "Database snapshot file does not exist." }
        val dbSize = dbFile.length()
        require(dbSize in 1L..MAX_DB_ENTRY_SIZE) {
            "Database snapshot size ($dbSize bytes) exceeds limit ($MAX_DB_ENTRY_SIZE bytes)."
        }
        require(prefsJsonBytes.size in 1..MAX_PREFS_ENTRY_SIZE.toInt()) {
            "Preferences JSON size (${prefsJsonBytes.size} bytes) exceeds limit ($MAX_PREFS_ENTRY_SIZE bytes)."
        }

        outputFile.parentFile?.mkdirs()
        DataOutputStream(BufferedOutputStream(FileOutputStream(outputFile), STREAM_BUFFER_SIZE)).use { dos ->
            dos.write(MAGIC)
            dos.writeShort(CONTAINER_VERSION)
            dos.writeShort(ENTRY_COUNT)
            dos.writeByte(COMPRESSION_NONE)
            dos.writeByte(0)

            // Entry 0: current database snapshot
            val dbNameBytes = ENTRY_DATABASE.toByteArray(StandardCharsets.UTF_8)
            dos.writeShort(dbNameBytes.size)
            dos.write(dbNameBytes)
            dos.writeLong(dbSize)
            val buf = ByteArray(STREAM_BUFFER_SIZE)
            FileInputStream(dbFile).use { fis ->
                var remaining = dbSize
                while (remaining > 0L) {
                    val read = fis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                    if (read <= 0) break
                    dos.write(buf, 0, read)
                    remaining -= read
                }
                require(remaining == 0L) { "Database snapshot size changed during container write." }
            }

            // Entry 1: preferences_v1.json
            val prefsNameBytes = ENTRY_PREFERENCES.toByteArray(StandardCharsets.UTF_8)
            dos.writeShort(prefsNameBytes.size)
            dos.write(prefsNameBytes)
            dos.writeLong(prefsJsonBytes.size.toLong())
            dos.write(prefsJsonBytes)
            dos.flush()
        }

        require(outputFile.length() <= MAX_TOTAL_CONTAINER_SIZE) {
            "Combined container exceeds maximum size ($MAX_TOTAL_CONTAINER_SIZE bytes)."
        }
    }

    fun readAndValidateCompleteContainer(
        containerFile: File,
        outDbFile: File
    ): PortablePreferencesDto {
        require(containerFile.exists() && containerFile.isFile) { "Container file does not exist." }
        val totalSize = containerFile.length()
        require(totalSize in 1L..MAX_TOTAL_CONTAINER_SIZE) {
            "Container size ($totalSize bytes) exceeds maximum allowed size."
        }

        var prefsDto: PortablePreferencesDto? = null
        var dbWritten = false
        try {
            DataInputStream(BufferedInputStream(FileInputStream(containerFile), STREAM_BUFFER_SIZE)).use { dis ->
                val magic = ByteArray(MAGIC.size)
                dis.readFully(magic)
                require(magic.contentEquals(MAGIC)) { "Invalid WQPKG container magic." }

                val version = dis.readUnsignedShort()
                require(version == CONTAINER_VERSION) { "Unsupported WQPKG container version: $version" }

                val entryCount = dis.readUnsignedShort()
                require(entryCount == ENTRY_COUNT) { "Invalid WQPKG entry count: $entryCount" }

                val compression = dis.readUnsignedByte()
                require(compression == COMPRESSION_NONE) { "Unsupported WQPKG compression mode: $compression" }
                dis.readUnsignedByte() // reserved

                val seenNames = mutableSetOf<String>()
                val expectedOrder = listOf(ENTRY_DATABASE, ENTRY_PREFERENCES)

                for (index in 0 until ENTRY_COUNT) {
                    val nameLen = dis.readUnsignedShort()
                    require(nameLen in 1..256) { "Invalid entry name length: $nameLen" }
                    val nameBytes = ByteArray(nameLen)
                    dis.readFully(nameBytes)
                    val entryName = nameBytes.toString(StandardCharsets.UTF_8)
                    require(seenNames.add(entryName)) { "Duplicate entry in WQPKG container: $entryName" }
                    require(
                        if (index == 0) entryName in setOf(ENTRY_DATABASE, LEGACY_ENTRY_DATABASE_V8, LEGACY_ENTRY_DATABASE_V7)
                        else entryName == expectedOrder[index]
                    ) {
                        "Unexpected entry '$entryName' at index $index (expected '${expectedOrder[index]}')."
                    }

                    val payloadLen = dis.readLong()
                    when (entryName) {
                        ENTRY_DATABASE, LEGACY_ENTRY_DATABASE_V8, LEGACY_ENTRY_DATABASE_V7 -> {
                            require(payloadLen in 1L..MAX_DB_ENTRY_SIZE) {
                                "Database entry length ($payloadLen) is out of bounds."
                            }
                            outDbFile.parentFile?.mkdirs()
                            val buf = ByteArray(STREAM_BUFFER_SIZE)
                            FileOutputStream(outDbFile).use { fos ->
                                var remaining = payloadLen
                                while (remaining > 0L) {
                                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                    val read = dis.read(buf, 0, toRead)
                                    if (read < 0) throw EOFException("Truncated database entry in WQPKG container.")
                                    fos.write(buf, 0, read)
                                    remaining -= read
                                }
                                fos.fd.sync()
                            }
                            dbWritten = true
                        }
                        ENTRY_PREFERENCES -> {
                            require(payloadLen in 1L..MAX_PREFS_ENTRY_SIZE) {
                                "Preferences entry length ($payloadLen) is out of bounds."
                            }
                            val jsonBytes = ByteArray(payloadLen.toInt())
                            dis.readFully(jsonBytes)
                            prefsDto = PortablePreferencesDto.fromJsonBytes(jsonBytes)
                        }
                        else -> throw IllegalArgumentException("Unknown entry in WQPKG container: $entryName")
                    }
                }

                // Reject any trailing bytes after Entry 1
                val trailing = dis.read()
                require(trailing == -1) { "Unexpected trailing bytes in WQPKG container." }
            }
        } catch (t: Throwable) {
            if (dbWritten) outDbFile.delete()
            throw t
        }

        return requireNotNull(prefsDto) { "Missing preferences entry in WQPKG container." }
    }
}
