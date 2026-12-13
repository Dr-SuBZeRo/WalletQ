package com.walletq.core.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.walletq.core.database.WalletQDatabase
import com.walletq.core.database.dao.ProfileBackupDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ProfileExportResult(
    val profileId: String,
    val profileName: String,
    val bytesWritten: Long,
    val accountCount: Int,
    val transactionCount: Int
)

@Singleton
class SingleProfileExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: WalletQDatabase,
    private val coordinator: BackupRestoreCoordinator,
    private val backupDao: ProfileBackupDao
) {

    suspend fun exportProfileBackup(
        profileId: String,
        destinationUri: Uri,
        passphrase: CharArray,
        onProgress: (Float, String) -> Unit
    ): Result<ProfileExportResult> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.noBackupFilesDir, "profile_backup_staging").apply { mkdirs() }
        val stagingJsonFile = File(stagingDir, "profile_backup_${UUID.randomUUID()}.json")

        try {
            BackupCryptoEngine.validatePassphrase(passphrase)
            onProgress(0.05f, "Acquiring backup lock…")

            val payload = coordinator.withBackupLock {
                check(!coordinator.isDatabaseClosed) {
                    "Database is closed. Please restart WalletQ before exporting."
                }
                currentCoroutineContext().ensureActive()
                onProgress(0.20f, "Collecting consistent profile snapshot…")

                database.withTransaction {
                    buildProfilePayload(profileId)
                }
            }

            currentCoroutineContext().ensureActive()
            onProgress(0.45f, "Validating profile ownership and ledger integrity…")
            ProfileBackupValidator.validatePayload(payload)

            val jsonBytes = ProfileBackupPayload.toJsonBytes(payload)
            FileOutputStream(stagingJsonFile).use { fos ->
                fos.write(jsonBytes)
                fos.fd.sync()
            }

            currentCoroutineContext().ensureActive()
            onProgress(0.60f, "Encrypting profile backup…")
            var writtenCount = 0L
            context.contentResolver.openOutputStream(destinationUri)?.use { rawOut ->
                val countingOut = CountingOutputStream(rawOut)
                BackupCryptoEngine.encryptFile(
                    inputFile = stagingJsonFile,
                    outputStream = countingOut,
                    passphrase = passphrase,
                    backupMode = BackupCryptoEngine.BACKUP_MODE_SINGLE_PROFILE,
                    onProgress = { encProgress ->
                        onProgress(0.60f + (encProgress * 0.38f), "Encrypting profile backup…")
                    }
                )
                countingOut.flush()
                writtenCount = countingOut.bytesWritten
            } ?: throw IllegalStateException("Unable to open destination file for writing.")

            onProgress(1f, "Profile backup saved.")
            Result.success(
                ProfileExportResult(
                    profileId = payload.profile.id,
                    profileName = payload.profile.name,
                    bytesWritten = writtenCount,
                    accountCount = payload.accounts.size,
                    transactionCount = payload.transactions.size
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            stagingJsonFile.delete()
        }
    }

    internal suspend fun buildProfilePayload(profileId: String): ProfileBackupPayload {
        val profile = backupDao.getProfileById(profileId)
            ?: throw IllegalArgumentException("Selected profile '$profileId' no longer exists.")

        val accounts = backupDao.getAccountsByProfileOnce(profileId)
        val customCategories = backupDao.getCustomCategoriesForProfileOnce(profileId)
        val systemCategoriesById = backupDao.getSystemCategoriesOnce().associateBy { it.id }
        val transactions = backupDao.getTransactionsByProfileOnce(profileId)
        val ledgerEntries = backupDao.getLedgerEntriesForProfileOnce(profileId)
        val budgets = backupDao.getBudgetsByProfileOnce(profileId)
        val allocations = backupDao.getAllocationsForProfileOnce(profileId)
        val tags = backupDao.getTagsForProfileOnce(profileId)
        val tagCrossRefs = backupDao.getTagCrossRefsForProfileOnce(profileId)
        val plannedPayments = backupDao.getPlannedPaymentsForProfileOnce(profileId)
        val plannedOccurrences = backupDao.getPlannedPaymentOccurrencesForProfileOnce(profileId)
        val savingsGoals = backupDao.getSavingsGoalsForProfileOnce(profileId)
        val savingsEntries = backupDao.getSavingsGoalEntriesForProfileOnce(profileId)

        // Include only system categories actually referenced by this profile's records or custom category parents
        val referencedCategoryIds = buildSet {
            transactions.mapNotNullTo(this) { it.categoryId }
            allocations.mapTo(this) { it.categoryId }
            customCategories.mapNotNullTo(this) { it.parentCategoryId }
        }
        val referencedSystemCategories = linkedMapOf<String, com.walletq.core.database.entity.CategoryEntity>()
        val queue = ArrayDeque(referencedCategoryIds)
        while (queue.isNotEmpty()) {
            val catId = queue.removeFirst()
            val sysCat = systemCategoriesById[catId] ?: continue
            if (referencedSystemCategories.put(sysCat.id, sysCat) == null) {
                sysCat.parentCategoryId?.let { queue.add(it) }
            }
        }

        val allExportedCategories = (referencedSystemCategories.values + customCategories)
            .sortedWith(compareBy({ !it.isSystemCategory }, { it.createdAtEpochMs }, { it.id }))

        // Collect relevant exchange rates (explicitly referenced or matching profile currency pairs)
        val profileCurrencies = buildSet {
            add(profile.defaultCurrencyCode)
            accounts.mapTo(this) { it.currencyCode }
            transactions.mapTo(this) { it.currencyCode }
            transactions.mapNotNullTo(this) { it.destinationCurrencyCode }
            ledgerEntries.mapTo(this) { it.currencyCode }
            budgets.mapTo(this) { it.currencyCode }
        }
        val referencedRateIds = transactions.mapNotNullTo(mutableSetOf()) { it.exchangeRateReferenceId }
        val exchangeRates = backupDao.getAllRatesOnce().filter { rate ->
            rate.id in referencedRateIds ||
                (rate.baseCurrencyCode in profileCurrencies && rate.targetCurrencyCode in profileCurrencies)
        }

        val allReferencedCurrencies = buildSet {
            addAll(profileCurrencies)
            exchangeRates.forEach {
                add(it.baseCurrencyCode)
                add(it.targetCurrencyCode)
            }
        }
        val currencies = backupDao.getAllCurrenciesOnce()
            .filter { it.code in allReferencedCurrencies }
            .sortedBy { it.code }

        return ProfileBackupPayload(
            formatVersion = ProfileBackupPayload.FORMAT_VERSION,
            schemaVersion = BackupCryptoEngine.SCHEMA_VERSION,
            exportedAtEpochMs = System.currentTimeMillis(),
            profile = PortableProfileDto.fromEntity(profile),
            currencies = currencies.map { PortableCurrencyDto.fromEntity(it) },
            exchangeRates = exchangeRates.map { PortableExchangeRateDto.fromEntity(it) },
            categories = allExportedCategories.map { PortableCategoryDto.fromEntity(it) },
            accounts = accounts.map { PortableAccountDto.fromEntity(it) },
            transactions = transactions.map { PortableTransactionDto.fromEntity(it) },
            ledgerEntries = ledgerEntries.map { PortableLedgerEntryDto.fromEntity(it) },
            budgets = budgets.map { PortableBudgetDto.fromEntity(it) },
            budgetCategoryAllocations = allocations.map { PortableBudgetAllocationDto.fromEntity(it) },
            tags = tags.map { PortableTransactionTagDto.fromEntity(it) },
            transactionTagCrossRefs = tagCrossRefs.map { PortableTransactionTagCrossRefDto.fromEntity(it) },
            plannedPayments = plannedPayments.map { PortablePlannedPaymentDto.fromEntity(it) },
            plannedPaymentOccurrences = plannedOccurrences.map { PortablePlannedPaymentOccurrenceDto.fromEntity(it) },
            savingsGoals = savingsGoals.map { PortableSavingsGoalDto.fromEntity(it) },
            savingsGoalEntries = savingsEntries.map { PortableSavingsGoalEntryDto.fromEntity(it) }
        )
    }

    private class CountingOutputStream(
        private val delegate: java.io.OutputStream
    ) : java.io.OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten += 1L
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len.toLong()
        }

        override fun flush() = delegate.flush()
    }
}
