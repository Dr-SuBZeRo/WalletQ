package com.walletq.core.backup

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupHeader(
    val formatVersion: Int,
    val backupMode: Int,
    val schemaVersion: Int,
    val kdfIterations: Int,
    val salt: ByteArray,
    val iv: ByteArray,
    val plaintextSizeBytes: Long
)

class BackupAuthenticationException(
    message: String = FRIENDLY_AUTH_ERROR_MESSAGE,
    cause: Throwable? = null
) : Exception(message, cause) {
    companion object {
        const val FRIENDLY_AUTH_ERROR_MESSAGE =
            "Incorrect password or damaged backup file. Please check your password and try again."
    }
}

/**
 * Standard Android JCA AES-256-GCM + PBKDF2-HMAC-SHA256 encryption engine.
 * Uses chunked Cipher.update() and Cipher.doFinal() as the mandatory authentication gate
 * without relying on CipherInputStream.
 */
object BackupCryptoEngine {

    val MAGIC: ByteArray = byteArrayOf(
        'W'.code.toByte(),
        'A'.code.toByte(),
        'L'.code.toByte(),
        'L'.code.toByte(),
        'E'.code.toByte(),
        'T'.code.toByte(),
        'Q'.code.toByte(),
        0x01
    )

    const val HEADER_SIZE = 52
    const val FORMAT_VERSION = 1
    const val BACKUP_MODE_COMPLETE_APP = 1
    const val BACKUP_MODE_SINGLE_PROFILE = 2
    const val SCHEMA_VERSION = 11
    const val MIN_SUPPORTED_SCHEMA_VERSION = 7

    fun isSupportedSchemaVersion(version: Int): Boolean =
        version in MIN_SUPPORTED_SCHEMA_VERSION..SCHEMA_VERSION

    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val GCM_TAG_BITS = 128
    const val GCM_TAG_BYTES = 16
    const val AES_KEY_BITS = 256

    const val DEFAULT_KDF_ITERATIONS = 210_000
    const val MIN_KDF_ITERATIONS = 100_000
    const val MAX_KDF_ITERATIONS = 1_000_000

    const val MIN_PASSPHRASE_LENGTH = 8
    const val MAX_PLAINTEXT_SIZE = 128L * 1024L * 1024L
    const val MAX_CIPHERTEXT_SIZE = MAX_PLAINTEXT_SIZE + HEADER_SIZE + GCM_TAG_BYTES
    const val CHUNK_SIZE = 65_536

    private val secureRandom = SecureRandom()

    fun validatePassphrase(passphrase: CharArray) {
        require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }
        require(passphrase.any { !it.isWhitespace() }) {
            "Passphrase cannot be blank."
        }
    }

    fun encryptFile(
        inputFile: File,
        outputStream: OutputStream,
        passphrase: CharArray,
        backupMode: Int = BACKUP_MODE_COMPLETE_APP,
        schemaVersion: Int = SCHEMA_VERSION,
        iterations: Int = DEFAULT_KDF_ITERATIONS,
        onProgress: (Float) -> Unit = {}
    ): BackupHeader {
        validatePassphrase(passphrase)
        require(inputFile.exists() && inputFile.isFile) { "Snapshot file does not exist." }
        val plaintextSize = inputFile.length()
        require(plaintextSize in 1L..MAX_PLAINTEXT_SIZE) {
            "Backup payload size ($plaintextSize bytes) is outside allowed bounds (1..$MAX_PLAINTEXT_SIZE)."
        }
        require(iterations in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS) {
            "KDF iterations must be between $MIN_KDF_ITERATIONS and $MAX_KDF_ITERATIONS."
        }
        require(backupMode == BACKUP_MODE_COMPLETE_APP || backupMode == BACKUP_MODE_SINGLE_PROFILE) {
            "Unsupported backup mode: $backupMode"
        }

        val salt = ByteArray(SALT_BYTES).apply { secureRandom.nextBytes(this) }
        val iv = ByteArray(IV_BYTES).apply { secureRandom.nextBytes(this) }
        val header = BackupHeader(
            formatVersion = FORMAT_VERSION,
            backupMode = backupMode,
            schemaVersion = schemaVersion,
            kdfIterations = iterations,
            salt = salt,
            iv = iv,
            plaintextSizeBytes = plaintextSize
        )
        val headerBytes = encodeHeader(header)

        val keyBytes = deriveKey(passphrase, salt, iterations)
        try {
            val keySpec = SecretKeySpec(keyBytes, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(headerBytes)

            outputStream.write(headerBytes)
            val buffer = ByteArray(CHUNK_SIZE)
            var processed = 0L
            FileInputStream(inputFile).use { fis ->
                while (true) {
                    val read = fis.read(buffer)
                    if (read <= 0) break
                    val encrypted = cipher.update(buffer, 0, read)
                    if (encrypted != null && encrypted.isNotEmpty()) {
                        outputStream.write(encrypted)
                    }
                    processed += read
                    onProgress((processed.toFloat() / plaintextSize.toFloat()).coerceIn(0f, 0.98f))
                }
            }
            val finalBytes = cipher.doFinal()
            if (finalBytes != null && finalBytes.isNotEmpty()) {
                outputStream.write(finalBytes)
            }
            outputStream.flush()
            onProgress(1f)
            return header
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Bounded-memory authenticated decryption into [outputStagingFile].
     * Never returns normally unless Cipher.doFinal() verifies the GCM tag.
     * Deletes [outputStagingFile] on any failure or cancellation.
     */
    fun decryptToStagingFile(
        inputStream: InputStream,
        knownFileSize: Long? = null,
        outputStagingFile: File,
        passphrase: CharArray,
        onProgress: (Float) -> Unit = {}
    ): BackupHeader {
        if (knownFileSize != null) {
            require(knownFileSize in (HEADER_SIZE + GCM_TAG_BYTES + 1L)..MAX_CIPHERTEXT_SIZE) {
                "Backup file size ($knownFileSize bytes) is invalid or exceeds maximum allowed size."
            }
        }
        val headerBytes = ByteArray(HEADER_SIZE)
        DataInputStream(inputStream).readFully(headerBytes)
        val header = parseAndValidateHeader(headerBytes, knownFileSize)

        val keyBytes = deriveKey(passphrase, header.salt, header.kdfIterations)
        var succeeded = false
        try {
            val keySpec = SecretKeySpec(keyBytes, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, header.iv))
            cipher.updateAAD(headerBytes)

            outputStagingFile.parentFile?.mkdirs()
            val buffer = ByteArray(CHUNK_SIZE)
            var totalCipherRead = HEADER_SIZE.toLong()
            var totalPlainWritten = 0L

            FileOutputStream(outputStagingFile).use { fos ->
                while (true) {
                    val read = inputStream.read(buffer)
                    if (read <= 0) break
                    totalCipherRead += read
                    require(totalCipherRead <= MAX_CIPHERTEXT_SIZE) {
                        "Backup ciphertext exceeds maximum allowed size ($MAX_CIPHERTEXT_SIZE bytes)."
                    }
                    val plain = cipher.update(buffer, 0, read)
                    if (plain != null && plain.isNotEmpty()) {
                        totalPlainWritten += plain.size
                        require(totalPlainWritten <= header.plaintextSizeBytes && totalPlainWritten <= MAX_PLAINTEXT_SIZE) {
                            "Decrypted payload exceeds declared header size."
                        }
                        fos.write(plain)
                    }
                    onProgress((totalPlainWritten.toFloat() / header.plaintextSizeBytes.toFloat()).coerceIn(0f, 0.98f))
                }
                val finalPlain = cipher.doFinal()
                if (finalPlain != null && finalPlain.isNotEmpty()) {
                    totalPlainWritten += finalPlain.size
                    require(totalPlainWritten <= header.plaintextSizeBytes && totalPlainWritten <= MAX_PLAINTEXT_SIZE) {
                        "Decrypted payload exceeds declared header size."
                    }
                    fos.write(finalPlain)
                }
                fos.fd.sync()
            }

            require(totalPlainWritten == header.plaintextSizeBytes) {
                "Decrypted byte count ($totalPlainWritten) does not match header size (${header.plaintextSizeBytes})."
            }
            succeeded = true
            onProgress(1f)
            return header
        } finally {
            keyBytes.fill(0)
            if (!succeeded) {
                outputStagingFile.delete()
            }
        }
    }

    internal fun encodeHeader(header: BackupHeader): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE)
        buf.put(MAGIC)
        buf.putShort(header.formatVersion.toShort())
        buf.put(header.backupMode.toByte())
        buf.put(header.schemaVersion.toByte())
        buf.putInt(header.kdfIterations)
        buf.put(header.salt)
        buf.put(header.iv)
        buf.putLong(header.plaintextSizeBytes)
        return buf.array()
    }

    internal fun parseAndValidateHeader(
        headerBytes: ByteArray,
        knownFileSize: Long? = null
    ): BackupHeader {
        require(headerBytes.size == HEADER_SIZE) { "Invalid header length." }
        val buf = ByteBuffer.wrap(headerBytes)
        val magic = ByteArray(MAGIC.size)
        buf.get(magic)
        require(magic.contentEquals(MAGIC)) { "Invalid WalletQ backup header magic." }

        val formatVersion = buf.short.toInt() and 0xFFFF
        require(formatVersion == FORMAT_VERSION) { "Unsupported backup format version: $formatVersion" }

        val backupMode = buf.get().toInt() and 0xFF
        require(backupMode == BACKUP_MODE_COMPLETE_APP || backupMode == BACKUP_MODE_SINGLE_PROFILE) {
            "Unsupported backup mode: $backupMode"
        }

        val schemaVersion = buf.get().toInt() and 0xFF
        require(isSupportedSchemaVersion(schemaVersion)) {
            "Unsupported Room schema version: $schemaVersion (supported $MIN_SUPPORTED_SCHEMA_VERSION..$SCHEMA_VERSION)."
        }

        val iterations = buf.int
        require(iterations in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS) {
            "KDF iteration count ($iterations) is outside safe bounds ($MIN_KDF_ITERATIONS..$MAX_KDF_ITERATIONS)."
        }

        val salt = ByteArray(SALT_BYTES)
        buf.get(salt)
        val iv = ByteArray(IV_BYTES)
        buf.get(iv)
        val plaintextSize = buf.long
        require(plaintextSize in 1L..MAX_PLAINTEXT_SIZE) {
            "Declared plaintext size ($plaintextSize) is outside allowed bounds."
        }
        if (knownFileSize != null) {
            val expectedTotal = HEADER_SIZE.toLong() + plaintextSize + GCM_TAG_BYTES
            require(knownFileSize == expectedTotal) {
                "Backup file length ($knownFileSize) does not match header-declared size ($expectedTotal)."
            }
        }

        return BackupHeader(
            formatVersion = formatVersion,
            backupMode = backupMode,
            schemaVersion = schemaVersion,
            kdfIterations = iterations,
            salt = salt,
            iv = iv,
            plaintextSizeBytes = plaintextSize
        )
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, AES_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Returns true when [throwable] (or any cause in its chain) represents an AES-GCM
     * authentication failure, accounting for provider-specific GeneralSecurityException wrappers.
     */
    fun isAuthenticationFailure(throwable: Throwable): Boolean {
        return generateSequence(throwable) { it.cause }.any { cause ->
            when (cause) {
                is AEADBadTagException,
                is BadPaddingException -> true
                is GeneralSecurityException -> {
                    val msg = cause.message?.lowercase().orEmpty()
                    msg.contains("bad_decrypt") ||
                        msg.contains("tag mismatch") ||
                        msg.contains("mac check") ||
                        msg.contains("authentication")
                }
                else -> false
            }
        }
    }
}
