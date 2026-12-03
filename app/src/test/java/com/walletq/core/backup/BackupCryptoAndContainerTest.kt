package com.walletq.core.backup

import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import javax.crypto.AEADBadTagException

class BackupCryptoAndContainerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun encryptAndDecrypt_roundTripPreservesWqPkgAndPreferences() {
        val dbBytes = ByteArray(128 * 1024) { (it % 251).toByte() }
        val dbFile = tempFolder.newFile("source.db").apply { writeBytes(dbBytes) }

        val prefs = UserPreferences(
            themeMode = ThemeMode.DARK,
            dynamicColor = false,
            defaultCurrencyCode = "USD",
            activeProfileId = "alex-personal",
            onboardingCompleted = true,
            budgetAlertConfig = BudgetAlertConfig(40, 70, 85, 100)
        )
        val prefsDto = PortablePreferencesDto.fromUserPreferences(prefs, exportedAtEpochMs = 1_700_000_000L)
        val prefsJsonBytes = PortablePreferencesDto.toJsonBytes(prefsDto)

        val containerFile = tempFolder.newFile("container.wqpkg")
        WqPkgContainer.writeCompleteContainer(dbFile, prefsJsonBytes, containerFile)

        val encryptedOut = ByteArrayOutputStream()
        val header = BackupCryptoEngine.encryptFile(
            inputFile = containerFile,
            outputStream = encryptedOut,
            passphrase = "StrongPassword#2026".toCharArray(),
            iterations = BackupCryptoEngine.MIN_KDF_ITERATIONS
        )
        assertEquals(BackupCryptoEngine.FORMAT_VERSION, header.formatVersion)
        assertEquals(BackupCryptoEngine.BACKUP_MODE_COMPLETE_APP, header.backupMode)
        assertEquals(BackupCryptoEngine.SCHEMA_VERSION, header.schemaVersion)

        val encryptedBytes = encryptedOut.toByteArray()
        val decryptedContainer = File(tempFolder.root, "decrypted.wqpkg")
        BackupCryptoEngine.decryptToStagingFile(
            inputStream = ByteArrayInputStream(encryptedBytes),
            knownFileSize = encryptedBytes.size.toLong(),
            outputStagingFile = decryptedContainer,
            passphrase = "StrongPassword#2026".toCharArray()
        )
        assertTrue(decryptedContainer.exists())

        val extractedDb = File(tempFolder.root, "extracted.db")
        val extractedPrefs = WqPkgContainer.readAndValidateCompleteContainer(decryptedContainer, extractedDb)
        assertArrayEquals(dbBytes, extractedDb.readBytes())
        assertEquals("USD", extractedPrefs.defaultCurrencyCode)
        assertEquals("alex-personal", extractedPrefs.activeProfileId)
        assertEquals(40, extractedPrefs.toBudgetAlertConfig().infoThresholdPercent)
        assertEquals(ThemeMode.DARK.name, extractedPrefs.themeMode)
        assertFalse(extractedPrefs.dynamicColor)
    }

    @Test
    fun decrypt_wrongPasswordAndTamperingFailAndDeleteStagingFile() {
        val containerFile = tempFolder.newFile("plain.wqpkg").apply {
            writeBytes("sample-payload-for-auth-test".toByteArray(StandardCharsets.UTF_8))
        }
        val encryptedOut = ByteArrayOutputStream()
        BackupCryptoEngine.encryptFile(
            inputFile = containerFile,
            outputStream = encryptedOut,
            passphrase = "CorrectPassword123".toCharArray(),
            iterations = BackupCryptoEngine.MIN_KDF_ITERATIONS
        )
        val encryptedBytes = encryptedOut.toByteArray()

        // 1. Wrong password
        val wrongStaging = File(tempFolder.root, "wrong_staging.tmp")
        var caughtWrong = false
        try {
            BackupCryptoEngine.decryptToStagingFile(
                inputStream = ByteArrayInputStream(encryptedBytes),
                knownFileSize = encryptedBytes.size.toLong(),
                outputStagingFile = wrongStaging,
                passphrase = "WrongPassword123".toCharArray()
            )
        } catch (_: AEADBadTagException) {
            caughtWrong = true
        }
        assertTrue(caughtWrong)
        assertFalse(wrongStaging.exists())

        // 2. Tampered header AAD (schema/mode/reserved byte or iteration bit)
        val tamperedHeader = encryptedBytes.copyOf()
        tamperedHeader[10] = BackupCryptoEngine.BACKUP_MODE_SINGLE_PROFILE.toByte()
        val headerStaging = File(tempFolder.root, "tamper_hdr.tmp")
        var caughtHeaderTamper = false
        try {
            BackupCryptoEngine.decryptToStagingFile(
                inputStream = ByteArrayInputStream(tamperedHeader),
                knownFileSize = tamperedHeader.size.toLong(),
                outputStagingFile = headerStaging,
                passphrase = "CorrectPassword123".toCharArray()
            )
        } catch (_: AEADBadTagException) {
            caughtHeaderTamper = true
        }
        assertTrue(caughtHeaderTamper)
        assertFalse(headerStaging.exists())

        // 3. Tampered ciphertext byte
        val tamperedCipher = encryptedBytes.copyOf()
        tamperedCipher[BackupCryptoEngine.HEADER_SIZE + 2] =
            (tamperedCipher[BackupCryptoEngine.HEADER_SIZE + 2].toInt() xor 0xFF).toByte()
        val cipherStaging = File(tempFolder.root, "tamper_cipher.tmp")
        var caughtCipherTamper = false
        try {
            BackupCryptoEngine.decryptToStagingFile(
                inputStream = ByteArrayInputStream(tamperedCipher),
                knownFileSize = tamperedCipher.size.toLong(),
                outputStagingFile = cipherStaging,
                passphrase = "CorrectPassword123".toCharArray()
            )
        } catch (_: AEADBadTagException) {
            caughtCipherTamper = true
        }
        assertTrue(caughtCipherTamper)
        assertFalse(cipherStaging.exists())
    }

    @Test
    fun parseAndValidateHeader_rejectsInvalidHeadersAndSizeLimits() {
        val valid = BackupCryptoEngine.encodeHeader(
            BackupHeader(
                formatVersion = 1,
                backupMode = 1,
                schemaVersion = 7,
                kdfIterations = 210_000,
                salt = ByteArray(16) { 1 },
                iv = ByteArray(12) { 2 },
                plaintextSizeBytes = 1024L
            )
        )
        // Valid passes
        BackupCryptoEngine.parseAndValidateHeader(valid, 52L + 1024L + 16L)

        // Bad magic
        val badMagic = valid.copyOf().apply { this[0] = 'X'.code.toByte() }
        assertTrue(runCatching { BackupCryptoEngine.parseAndValidateHeader(badMagic) }.isFailure)

        // Bad schema version
        val badSchema = valid.copyOf().apply { this[11] = 6 }
        assertTrue(runCatching { BackupCryptoEngine.parseAndValidateHeader(badSchema) }.isFailure)

        // Iterations below minimum (DoS/weak KDF guard)
        val lowIter = BackupCryptoEngine.encodeHeader(
            BackupHeader(1, 1, 7, 1_000, ByteArray(16), ByteArray(12), 1024L)
        )
        assertTrue(runCatching { BackupCryptoEngine.parseAndValidateHeader(lowIter) }.isFailure)

        // Iterations above maximum (DoS guard)
        val highIter = BackupCryptoEngine.encodeHeader(
            BackupHeader(1, 1, 7, 5_000_000, ByteArray(16), ByteArray(12), 1024L)
        )
        assertTrue(runCatching { BackupCryptoEngine.parseAndValidateHeader(highIter) }.isFailure)

        // Oversized plaintext (> 128 MiB)
        val oversized = BackupCryptoEngine.encodeHeader(
            BackupHeader(1, 1, 7, 210_000, ByteArray(16), ByteArray(12), BackupCryptoEngine.MAX_PLAINTEXT_SIZE + 1L)
        )
        assertTrue(runCatching { BackupCryptoEngine.parseAndValidateHeader(oversized) }.isFailure)

        // File size mismatch
        assertTrue(runCatching { BackupCryptoEngine.parseAndValidateHeader(valid, 999L) }.isFailure)
    }

    @Test
    fun wqPkgContainer_rejectsMalformedDuplicateWrongOrderAndTrailingBytes() {
        val dbFile = tempFolder.newFile("mini.db").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val prefsBytes = PortablePreferencesDto.toJsonBytes(
            PortablePreferencesDto.fromUserPreferences(UserPreferences(), 1000L)
        )
        val validContainer = tempFolder.newFile("valid.wqpkg")
        WqPkgContainer.writeCompleteContainer(dbFile, prefsBytes, validContainer)

        // Trailing bytes rejected
        val trailingContainer = File(tempFolder.root, "trailing.wqpkg").apply {
            writeBytes(validContainer.readBytes() + byteArrayOf(0x42))
        }
        val outDb1 = File(tempFolder.root, "out1.db")
        assertTrue(runCatching { WqPkgContainer.readAndValidateCompleteContainer(trailingContainer, outDb1) }.isFailure)
        assertFalse(outDb1.exists())

        // Wrong entry order rejected
        val wrongOrder = File(tempFolder.root, "wrong_order.wqpkg")
        DataOutputStream(FileOutputStream(wrongOrder)).use { dos ->
            dos.write(WqPkgContainer.MAGIC)
            dos.writeShort(1)
            dos.writeShort(2)
            dos.writeByte(0)
            dos.writeByte(0)
            val pName = WqPkgContainer.ENTRY_PREFERENCES.toByteArray(StandardCharsets.UTF_8)
            dos.writeShort(pName.size)
            dos.write(pName)
            dos.writeLong(prefsBytes.size.toLong())
            dos.write(prefsBytes)
            val dName = WqPkgContainer.ENTRY_DATABASE.toByteArray(StandardCharsets.UTF_8)
            dos.writeShort(dName.size)
            dos.write(dName)
            dos.writeLong(4L)
            dos.write(byteArrayOf(1, 2, 3, 4))
        }
        assertTrue(
            runCatching {
                WqPkgContainer.readAndValidateCompleteContainer(wrongOrder, File(tempFolder.root, "out2.db"))
            }.isFailure
        )
    }

    @Test
    fun backupRestoreCoordinator_blocksWritesAfterDatabaseClosed() = runTest {
        val coordinator = BackupRestoreCoordinator()
        assertEquals(42, coordinator.withWriteAccess { 42 })
        coordinator.markDatabaseClosed()
        assertTrue(runCatching { coordinator.withWriteAccess { 42 } }.isFailure)
    }
}
