package com.walletq.core.backup

import com.walletq.feature.backup.BackupUiState
import com.walletq.feature.backup.BackupVerificationState
import com.walletq.feature.backup.SelectedBackupFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.NoSuchAlgorithmException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException

class CompleteBackupRestoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleJournal(
        state: RestoreJournalState,
        errorMessage: String? = null
    ) = RestoreJournal(
        state = state,
        expectedDefaultCurrencyCode = "USD",
        expectedActiveProfileId = "profile-restored",
        expectedAlertInfoPercent = 50,
        expectedAlertWarningPercent = 75,
        expectedAlertHighWarningPercent = 90,
        expectedAlertExhaustedPercent = 100,
        expectedOnboardingCompleted = true,
        createdAtEpochMs = 1_700_000_000L,
        updatedAtEpochMs = 1_700_000_100L,
        errorMessage = errorMessage
    )

    private fun validSummary(
        profileIds: Set<String> = setOf("profile-restored", "profile-secondary"),
        defaultProfileId: String? = "profile-restored"
    ) = ValidatedDatabaseSummary(
        profileIds = profileIds,
        defaultProfileId = defaultProfileId,
        profileCount = profileIds.size,
        accountCount = 3,
        transactionCount = 42,
        budgetCount = 2
    )

    @Test
    fun journalStore_writeAndReadRoundTrip_andMissingReturnsNull() {
        val staging = tempFolder.newFolder("staging")
        val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)

        assertNull(RestoreJournalStore.read(journalFile))

        val expected = sampleJournal(RestoreJournalState.PREPARED)
        RestoreJournalStore.write(journalFile, expected)

        val actual = RestoreJournalStore.read(journalFile)
        assertEquals(expected, actual)
    }

    @Test
    fun recoverWithFiles_noJournal_returnsNormal() {
        val staging = tempFolder.newFolder("staging")
        val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)
        val liveDb = tempFolder.newFile("walletq.db").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val livePrefs = tempFolder.newFile("walletq_preferences.preferences_pb").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        val outcome = RestoreRecoveryCoordinator.recoverWithFiles(
            stagingDir = staging,
            journalFile = journalFile,
            liveDbFile = liveDb,
            livePrefsFile = livePrefs,
            dbValidator = { validSummary() }
        )

        assertEquals(RestoreStartupOutcome.Normal, outcome)
    }

    @Test
    fun recoverWithFiles_prepared_cleansStagingAndPreservesLiveFiles() {
        val staging = tempFolder.newFolder("staging")
        val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)
        val candidateDb = File(staging, RestoreRecoveryCoordinator.CANDIDATE_DB_NAME).apply { writeBytes(byteArrayOf(9, 9)) }
        val liveDb = tempFolder.newFile("walletq.db").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val livePrefs = tempFolder.newFile("walletq_preferences.preferences_pb").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        RestoreJournalStore.write(journalFile, sampleJournal(RestoreJournalState.PREPARED))

        val outcome = RestoreRecoveryCoordinator.recoverWithFiles(
            stagingDir = staging,
            journalFile = journalFile,
            liveDbFile = liveDb,
            livePrefsFile = livePrefs,
            dbValidator = { validSummary() }
        )

        assertEquals(RestoreStartupOutcome.Normal, outcome)
        assertFalse(journalFile.exists())
        assertFalse(candidateDb.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3), liveDb.readBytes())
        assertArrayEquals(byteArrayOf(4, 5, 6), livePrefs.readBytes())
    }

    @Test
    fun recoverWithFiles_interruptedStates_rollBackBothDbAndPreferences() {
        val interruptedStates = listOf(
            RestoreJournalState.OLD_STATE_PRESERVED,
            RestoreJournalState.DATABASE_INSTALLED,
            RestoreJournalState.PREFERENCES_INSTALLED
        )

        interruptedStates.forEach { state ->
            val root = tempFolder.newFolder("case_${state.name}")
            val staging = File(root, "staging").apply { mkdirs() }
            val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)
            val dbBackup = File(staging, RestoreRecoveryCoordinator.DB_BACKUP_NAME).apply { writeBytes(byteArrayOf(10, 20, 30)) }
            val prefsBackup = File(staging, RestoreRecoveryCoordinator.PREFS_BACKUP_NAME).apply { writeBytes(byteArrayOf(40, 50, 60)) }
            val liveDb = File(root, "walletq.db").apply { writeBytes(byteArrayOf(99, 99)) }
            val liveWal = File("${liveDb.absolutePath}-wal").apply { writeBytes(byteArrayOf(1)) }
            val liveShm = File("${liveDb.absolutePath}-shm").apply { writeBytes(byteArrayOf(2)) }
            val livePrefs = File(root, "walletq_preferences.preferences_pb").apply { writeBytes(byteArrayOf(88, 88)) }

            RestoreJournalStore.write(journalFile, sampleJournal(state))

            val outcome = RestoreRecoveryCoordinator.recoverWithFiles(
                stagingDir = staging,
                journalFile = journalFile,
                liveDbFile = liveDb,
                livePrefsFile = livePrefs,
                dbValidator = { validSummary() }
            )

            assertEquals("Expected RolledBack for state $state", RestoreStartupOutcome.RolledBack, outcome)
            assertArrayEquals(byteArrayOf(10, 20, 30), liveDb.readBytes())
            assertArrayEquals(byteArrayOf(40, 50, 60), livePrefs.readBytes())
            assertFalse(liveWal.exists())
            assertFalse(liveShm.exists())
            assertFalse(journalFile.exists())
            assertFalse(dbBackup.exists())
            assertFalse(prefsBackup.exists())
        }
    }

    @Test
    fun recoverWithFiles_newStateVerified_passesRevalidation_commitsAndCleansBackups() {
        val root = tempFolder.newFolder("commit_pass")
        val staging = File(root, "staging").apply { mkdirs() }
        val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)
        val dbBackup = File(staging, RestoreRecoveryCoordinator.DB_BACKUP_NAME).apply { writeBytes(byteArrayOf(1, 1)) }
        val prefsBackup = File(staging, RestoreRecoveryCoordinator.PREFS_BACKUP_NAME).apply { writeBytes(byteArrayOf(2, 2)) }
        val candidateDb = File(staging, RestoreRecoveryCoordinator.CANDIDATE_DB_NAME).apply { writeBytes(byteArrayOf(7, 7)) }
        val liveDb = File(root, "walletq.db").apply { writeBytes(byteArrayOf(7, 7, 7)) }
        val livePrefs = File(root, "walletq_preferences.preferences_pb").apply { writeBytes(byteArrayOf(8, 8, 8)) }

        RestoreJournalStore.write(journalFile, sampleJournal(RestoreJournalState.NEW_STATE_VERIFIED))

        val outcome = RestoreRecoveryCoordinator.recoverWithFiles(
            stagingDir = staging,
            journalFile = journalFile,
            liveDbFile = liveDb,
            livePrefsFile = livePrefs,
            dbValidator = { validSummary() }
        )

        assertEquals(RestoreStartupOutcome.CommittedAfterRestart, outcome)
        assertArrayEquals(byteArrayOf(7, 7, 7), liveDb.readBytes())
        assertArrayEquals(byteArrayOf(8, 8, 8), livePrefs.readBytes())
        assertFalse(journalFile.exists())
        assertFalse(dbBackup.exists())
        assertFalse(prefsBackup.exists())
        assertFalse(candidateDb.exists())
    }

    @Test
    fun recoverWithFiles_newStateVerified_missingProfile_rollsBackBothDbAndPrefs() {
        val root = tempFolder.newFolder("commit_fail_profile")
        val staging = File(root, "staging").apply { mkdirs() }
        val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)
        File(staging, RestoreRecoveryCoordinator.DB_BACKUP_NAME).apply { writeBytes(byteArrayOf(11, 22)) }
        File(staging, RestoreRecoveryCoordinator.PREFS_BACKUP_NAME).apply { writeBytes(byteArrayOf(33, 44)) }
        val liveDb = File(root, "walletq.db").apply { writeBytes(byteArrayOf(99)) }
        val livePrefs = File(root, "walletq_preferences.preferences_pb").apply { writeBytes(byteArrayOf(77)) }

        RestoreJournalStore.write(journalFile, sampleJournal(RestoreJournalState.NEW_STATE_VERIFIED))

        val outcome = RestoreRecoveryCoordinator.recoverWithFiles(
            stagingDir = staging,
            journalFile = journalFile,
            liveDbFile = liveDb,
            livePrefsFile = livePrefs,
            dbValidator = { file ->
                // First call checks liveDb (missing expected profile), second call verifies rolled-back DB
                if (file.readBytes().contentEquals(byteArrayOf(99))) {
                    validSummary(profileIds = setOf("other-profile"))
                } else {
                    validSummary()
                }
            }
        )

        assertEquals(RestoreStartupOutcome.RolledBack, outcome)
        assertArrayEquals(byteArrayOf(11, 22), liveDb.readBytes())
        assertArrayEquals(byteArrayOf(33, 44), livePrefs.readBytes())
    }

    @Test
    fun recoverWithFiles_missingBackupDuringRollback_marksRollbackFailed() {
        val root = tempFolder.newFolder("rollback_fail")
        val staging = File(root, "staging").apply { mkdirs() }
        val journalFile = File(staging, RestoreJournalStore.JOURNAL_FILE_NAME)
        val liveDb = File(root, "walletq.db").apply { writeBytes(byteArrayOf(1)) }
        val livePrefs = File(root, "walletq_preferences.preferences_pb").apply { writeBytes(byteArrayOf(2)) }

        RestoreJournalStore.write(journalFile, sampleJournal(RestoreJournalState.DATABASE_INSTALLED))

        val outcome = RestoreRecoveryCoordinator.recoverWithFiles(
            stagingDir = staging,
            journalFile = journalFile,
            liveDbFile = liveDb,
            livePrefsFile = livePrefs,
            dbValidator = { validSummary() }
        )

        assertTrue(outcome is RestoreStartupOutcome.RollbackFailed)
        val persisted = RestoreJournalStore.read(journalFile)
        assertEquals(RestoreJournalState.ROLLBACK_FAILED, persisted?.state)
    }

    @Test
    fun resolveAndValidateActiveProfile_resolvesExpectedAndFallsBackSafely() {
        val summary = validSummary(
            profileIds = setOf("p1", "p2"),
            defaultProfileId = "p2"
        )
        val directMatch = PortablePreferencesDto(
            exportedAtEpochMs = 1000L,
            defaultCurrencyCode = "usd",
            activeProfileId = "p1"
        )
        assertEquals("p1", SqliteBackupValidator.resolveAndValidateActiveProfile(directMatch, summary))

        val nullActive = PortablePreferencesDto(
            exportedAtEpochMs = 1000L,
            defaultCurrencyCode = "EUR",
            activeProfileId = null
        )
        assertEquals("p2", SqliteBackupValidator.resolveAndValidateActiveProfile(nullActive, summary))

        val noDefault = validSummary(profileIds = setOf("p1", "p2"), defaultProfileId = null)
        assertEquals("p1", SqliteBackupValidator.resolveAndValidateActiveProfile(nullActive, noDefault))
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolveAndValidateActiveProfile_rejectsUnknownActiveProfileId() {
        val prefs = PortablePreferencesDto(
            exportedAtEpochMs = 1000L,
            defaultCurrencyCode = "USD",
            activeProfileId = "deleted-profile"
        )
        SqliteBackupValidator.resolveAndValidateActiveProfile(prefs, validSummary())
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolveAndValidateActiveProfile_rejectsUnsupportedCurrency() {
        val prefs = PortablePreferencesDto(
            exportedAtEpochMs = 1000L,
            defaultCurrencyCode = "ZZZ_INVALID",
            activeProfileId = "p1"
        )
        SqliteBackupValidator.resolveAndValidateActiveProfile(prefs, validSummary())
    }

    @Test
    fun decryptToStagingFile_rejectsOversizedKnownFileBeforeKdf() {
        val outFile = File(tempFolder.root, "should_not_exist.tmp")
        var caught: Throwable? = null
        try {
            BackupCryptoEngine.decryptToStagingFile(
                inputStream = ByteArrayInputStream(ByteArray(128)),
                knownFileSize = BackupCryptoEngine.MAX_CIPHERTEXT_SIZE + 1L,
                outputStagingFile = outFile,
                passphrase = "Password123".toCharArray(),
                onProgress = {}
            )
        } catch (t: Throwable) {
            caught = t
        }
        assertTrue(caught is IllegalArgumentException)
        assertFalse(outFile.exists())
    }

    @Test
    fun decryptToStagingFile_wrongPasswordDeletesProvisionalOutput() {
        val source = tempFolder.newFile("plain.bin").apply { writeBytes(ByteArray(4096) { 7 }) }
        val encryptedOut = ByteArrayOutputStream()
        BackupCryptoEngine.encryptFile(
            inputFile = source,
            outputStream = encryptedOut,
            passphrase = "CorrectPassword123".toCharArray(),
            iterations = BackupCryptoEngine.MIN_KDF_ITERATIONS
        )

        val stagingOut = File(tempFolder.root, "provisional.tmp")
        var caught: Throwable? = null
        try {
            BackupCryptoEngine.decryptToStagingFile(
                inputStream = ByteArrayInputStream(encryptedOut.toByteArray()),
                knownFileSize = encryptedOut.size().toLong(),
                outputStagingFile = stagingOut,
                passphrase = "WrongPassword123".toCharArray(),
                onProgress = {}
            )
        } catch (t: Throwable) {
            caught = t
        }
        assertTrue(caught is AEADBadTagException)
        assertFalse(stagingOut.exists())
    }

    @Test
    fun backupUiState_restoreGuards_enforceSelectionPasswordAndBusyLock() {
        val initial = BackupUiState()
        assertFalse(initial.canPrepareRestore)

        val selected = initial.copy(
            selectedBackupFile = SelectedBackupFile("backup.wqbak"),
            restorePassword = "secret"
        )
        assertTrue(selected.canPrepareRestore)

        val busy = selected.copy(verificationState = BackupVerificationState.VERIFYING)
        assertFalse(busy.canPrepareRestore)
        assertFalse(busy.canStartExport)

        val prepared = selected.copy(
            verificationState = BackupVerificationState.VERIFIED,
            completeRestorePreview = PreparedRestoreSummary(1L, "USD", "p1", 1, 1, 1, 0)
        )
        assertFalse(prepared.canPrepareRestore)

        val restartRequired = selected.copy(requiresAppRestart = true)
        assertFalse(restartRequired.canPrepareRestore)
        assertFalse(restartRequired.canStartExport)
    }

    @Test
    fun mapPrepareFailure_wrongPasswordAndCorruptedCiphertext_produceFriendlyMessage() {
        val rawOpenSsl = AEADBadTagException("error:1e000065:Cipher functions:OPENSSL_internal:BAD_DECRYPT")
        val mapped = CompleteBackupRestorer.mapPrepareFailure(rawOpenSsl)
        assertTrue(mapped is BackupAuthenticationException)
        assertEquals(BackupAuthenticationException.FRIENDLY_AUTH_ERROR_MESSAGE, mapped.message)
        assertFalse(mapped.message!!.contains("OPENSSL_internal"))
        assertFalse(mapped.message!!.contains("AEADBadTagException"))

        // Wrapped GeneralSecurityException around AEADBadTagException
        val wrappedAuth = GeneralSecurityException("Provider decrypt failure", rawOpenSsl)
        val mappedWrapped = CompleteBackupRestorer.mapPrepareFailure(wrappedAuth)
        assertTrue(mappedWrapped is BackupAuthenticationException)
        assertEquals(BackupAuthenticationException.FRIENDLY_AUTH_ERROR_MESSAGE, mappedWrapped.message)

        // BadPaddingException or GeneralSecurityException with BAD_DECRYPT message
        val badPadding = BadPaddingException("BAD_DECRYPT")
        assertTrue(CompleteBackupRestorer.mapPrepareFailure(badPadding) is BackupAuthenticationException)
        val openSslGeneral = GeneralSecurityException("error:1e000065:Cipher functions:OPENSSL_internal:BAD_DECRYPT")
        assertTrue(CompleteBackupRestorer.mapPrepareFailure(openSslGeneral) is BackupAuthenticationException)
    }

    @Test
    fun mapPrepareFailure_unsupportedFormatAndIoRemainDistinguishableFromWrongPassword() {
        val formatError = IllegalArgumentException("Unsupported Room schema version: 5 (expected 7).")
        val mappedFormat = CompleteBackupRestorer.mapPrepareFailure(formatError)
        assertTrue(mappedFormat is IllegalArgumentException)
        assertEquals("Unsupported Room schema version: 5 (expected 7).", mappedFormat.message)

        val eofError = CompleteBackupRestorer.mapPrepareFailure(EOFException())
        assertTrue(eofError is IllegalArgumentException)
        assertTrue(eofError.message!!.contains("incomplete or truncated"))

        val ioError = CompleteBackupRestorer.mapPrepareFailure(IOException("Permission denied"))
        assertTrue(ioError is IOException)
        assertFalse(ioError is BackupAuthenticationException)
        assertTrue(ioError.message!!.contains("file access"))

        // Unrelated GeneralSecurityException must NOT be misclassified as wrong password
        val algoError = CompleteBackupRestorer.mapPrepareFailure(NoSuchAlgorithmException("PBKDF2 missing"))
        assertFalse(algoError is BackupAuthenticationException)
        assertTrue(algoError is IllegalStateException)
    }

    @Test
    fun corruptedCiphertext_isRejectedWithFriendlyAuthFailure_andDeletesStagingFile() {
        val source = tempFolder.newFile("plain_corrupt.bin").apply { writeBytes(ByteArray(2048) { 42 }) }
        val encryptedOut = ByteArrayOutputStream()
        BackupCryptoEngine.encryptFile(
            inputFile = source,
            outputStream = encryptedOut,
            passphrase = "CorrectPassword123".toCharArray(),
            iterations = BackupCryptoEngine.MIN_KDF_ITERATIONS
        )
        val corrupted = encryptedOut.toByteArray()
        corrupted[BackupCryptoEngine.HEADER_SIZE + 5] =
            (corrupted[BackupCryptoEngine.HEADER_SIZE + 5].toInt() xor 0x5A).toByte()

        val stagingOut = File(tempFolder.root, "corrupt_provisional.tmp")
        var caught: Throwable? = null
        try {
            BackupCryptoEngine.decryptToStagingFile(
                inputStream = ByteArrayInputStream(corrupted),
                knownFileSize = corrupted.size.toLong(),
                outputStagingFile = stagingOut,
                passphrase = "CorrectPassword123".toCharArray(),
                onProgress = {}
            )
        } catch (t: Throwable) {
            caught = CompleteBackupRestorer.mapPrepareFailure(t)
        }
        assertTrue(caught is BackupAuthenticationException)
        assertEquals(BackupAuthenticationException.FRIENDLY_AUTH_ERROR_MESSAGE, caught?.message)
        assertFalse(stagingOut.exists())
    }
}
