package com.walletq.core.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.ProfileBackupDao
import com.walletq.core.database.dao.ProfileCleanupDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.model.AccountReconciliationEngine
import com.walletq.core.model.ReconciliationStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class ProfileImportStrategy {
    MERGE,
    OVERRIDE,
    RENAME
}

data class PreparedProfileImport(
    val validatedPayload: ValidatedProfilePayload,
    val sourceProfile: PortableProfileDto,
    val exportedAtEpochMs: Long,
    val currencyCodes: List<String>,
    val dependencyProblems: List<String>
) {
    val accountCount: Int get() = validatedPayload.accounts.size
    val transactionCount: Int get() = validatedPayload.transactionsOrdered.size
    val ledgerEntryCount: Int get() = validatedPayload.ledgerEntries.size
    val budgetCount: Int get() = validatedPayload.budgets.size
    val customCategoryCount: Int get() = validatedPayload.customCategoriesOrdered.size
    val exchangeRateCount: Int get() = validatedPayload.exchangeRates.size
}

enum class DiagnosticCategory(val label: String) {
    SOURCE_PROFILE_COLLISION("Source-profile identity collisions"),
    OWNERSHIP_CONFLICT("Cross-profile record ownership conflicts"),
    RECORD_CONFLICT("Conflicting financial or metadata records"),
    MISSING_DEPENDENCY("Missing device currencies or system categories"),
    FINANCIAL_VALIDATION("Financial or configuration validation issues")
}

data class DiagnosticCategorySummary(
    val category: DiagnosticCategory,
    val count: Int,
    val sampleDetails: List<String>
) {
    val omittedCount: Int get() = (count - sampleDetails.size).coerceAtLeast(0)
}

data class StrategyPlanSummary(
    val strategy: ProfileImportStrategy,
    val canConfirm: Boolean,
    val recordsToInsert: Int,
    val recordsToSkip: Int,
    val recordsToReplace: Int,
    val newIdsToGenerate: Int,
    val conflicts: List<String>,
    val metadataDifferences: List<String>,
    val blockingCategories: List<DiagnosticCategorySummary> = emptyList()
) {
    val totalBlockingIssues: Int get() = blockingCategories.sumOf { it.count }
}

data class ProfileImportResult(
    val strategy: ProfileImportStrategy,
    val targetProfileId: String,
    val targetProfileName: String,
    val insertedCount: Int,
    val skippedCount: Int,
    val replacedCount: Int
)

@Singleton
class SingleProfileImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transactionRunner: TransactionRunner,
    private val backupDao: ProfileBackupDao,
    private val profileCleanupDao: ProfileCleanupDao
) {

    suspend fun prepareProfileImport(
        sourceUri: Uri,
        passphrase: CharArray,
        onProgress: (Float, String) -> Unit
    ): Result<PreparedProfileImport> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.noBackupFilesDir, "profile_import_staging").apply { mkdirs() }
        val decryptedJsonFile = File(stagingDir, "decrypted_profile_${UUID.randomUUID()}.json")

        try {
            require(passphrase.isNotEmpty()) { "Backup password cannot be empty." }
            onProgress(0.05f, "Inspecting profile backup file…")

            val knownFileSize = queryOpenableSize(sourceUri)
            if (knownFileSize != null) {
                val minSize = (BackupCryptoEngine.HEADER_SIZE + BackupCryptoEngine.GCM_TAG_BYTES).toLong()
                require(knownFileSize >= minSize) {
                    "Selected file is too small to be a valid WalletQ backup."
                }
                require(knownFileSize <= BackupCryptoEngine.MAX_CIPHERTEXT_SIZE) {
                    "Selected file exceeds the maximum supported WalletQ backup size."
                }
                val requiredSpace = knownFileSize + MIN_FREE_SPACE_BUFFER_BYTES
                require(context.noBackupFilesDir.usableSpace >= requiredSpace) {
                    "Not enough free device storage to verify this profile backup."
                }
            }

            currentCoroutineContext().ensureActive()
            onProgress(0.15f, "Decrypting profile backup…")

            val header = context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                BackupCryptoEngine.decryptToStagingFile(
                    inputStream = inputStream,
                    knownFileSize = knownFileSize,
                    outputStagingFile = decryptedJsonFile,
                    passphrase = passphrase,
                    onProgress = { fraction ->
                        onProgress(0.15f + (fraction * 0.45f), "Decrypting profile backup…")
                    }
                )
            } ?: throw IllegalStateException("Unable to open the selected backup file.")

            require(header.backupMode == BackupCryptoEngine.BACKUP_MODE_SINGLE_PROFILE) {
                "The selected file is a Complete Application Backup, not a Single-Profile Backup."
            }

            Result.success(prepareFromAuthenticatedJson(decryptedJsonFile, onProgress))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(CompleteBackupRestorer.mapPrepareFailure(t))
        } finally {
            decryptedJsonFile.delete()
        }
    }

    internal suspend fun prepareFromAuthenticatedJson(
        decryptedJsonFile: File,
        onProgress: (Float, String) -> Unit
    ): PreparedProfileImport {
        currentCoroutineContext().ensureActive()
        onProgress(0.70f, "Validating profile payload and ledger integrity…")
        val payloadBytes = decryptedJsonFile.readBytes()
        val payload = ProfileBackupPayload.fromJsonBytes(payloadBytes)
        val validated = ProfileBackupValidator.validatePayload(payload)

        onProgress(0.90f, "Checking device currencies and system categories…")
        val dependencyProblems = checkDeviceDependencies(validated)

        onProgress(1f, "Profile backup verified.")
        return PreparedProfileImport(
            validatedPayload = validated,
            sourceProfile = payload.profile,
            exportedAtEpochMs = validated.exportedAtEpochMs,
            currencyCodes = validated.currencies.map { it.code }.sorted(),
            dependencyProblems = dependencyProblems
        )
    }

    internal suspend fun checkDeviceDependencies(validated: ValidatedProfilePayload): List<String> {
        val problems = mutableListOf<String>()
        val existingCurrencies = backupDao.getAllCurrenciesOnce().associateBy { it.code }
        for (currency in validated.currencies) {
            val local = existingCurrencies[currency.code]
            if (local == null) {
                problems.add("Currency '${currency.code}' is not registered in the local database.")
            } else if (local.decimalPlaces != currency.decimalPlaces) {
                problems.add("Currency '${currency.code}' precision mismatch (local=${local.decimalPlaces}, backup=${currency.decimalPlaces}).")
            }
        }

        val existingSystemCategories = backupDao.getSystemCategoriesOnce().associateBy { it.id }
        for (sysCat in validated.systemCategories) {
            val local = existingSystemCategories[sysCat.id]
            if (local == null) {
                problems.add("Referenced system category '${sysCat.name}' (${sysCat.id}) is missing on this device.")
            } else if (local.transactionType != sysCat.transactionType) {
                problems.add("System category '${sysCat.id}' type mismatch (local=${local.transactionType}, backup=${sysCat.transactionType}).")
            }
        }
        return problems
    }

    suspend fun analyzeStrategy(
        prepared: PreparedProfileImport,
        strategy: ProfileImportStrategy,
        targetProfileId: String?,
        newProfileName: String?
    ): StrategyPlanSummary = withContext(Dispatchers.IO) {
        val validated = prepared.validatedPayload
        val baseProblems = prepared.dependencyProblems

        when (strategy) {
            ProfileImportStrategy.MERGE -> analyzeMerge(validated, baseProblems, targetProfileId)
            ProfileImportStrategy.OVERRIDE -> analyzeOverride(validated, baseProblems, targetProfileId)
            ProfileImportStrategy.RENAME -> analyzeRename(validated, baseProblems, newProfileName)
        }
    }

    private class DiagnosticCollector(
        private val maxSamplesPerCategory: Int = MAX_DIAGNOSTIC_SAMPLES
    ) {
        private val counts = linkedMapOf<DiagnosticCategory, Int>()
        private val samples = linkedMapOf<DiagnosticCategory, MutableList<String>>()

        fun add(category: DiagnosticCategory, message: String) {
            counts[category] = (counts[category] ?: 0) + 1
            val list = samples.getOrPut(category) { mutableListOf() }
            if (list.size < maxSamplesPerCategory) {
                list.add(message)
            }
        }

        fun addDependencies(problems: List<String>) {
            for (p in problems) {
                add(DiagnosticCategory.MISSING_DEPENDENCY, p)
            }
        }

        fun summaries(): List<DiagnosticCategorySummary> {
            return DiagnosticCategory.entries.mapNotNull { cat ->
                val count = counts[cat] ?: 0
                if (count == 0) null
                else DiagnosticCategorySummary(
                    category = cat,
                    count = count,
                    sampleDetails = samples[cat].orEmpty().toList()
                )
            }
        }

        fun conciseMessages(): List<String> {
            return summaries().map { summary ->
                val firstSample = summary.sampleDetails.firstOrNull().orEmpty()
                if (summary.count == 1 && firstSample.isNotBlank()) {
                    firstSample
                } else {
                    "${summary.category.label}: ${summary.count} issue(s) (e.g. $firstSample)"
                }
            }
        }

        fun isEmpty(): Boolean = counts.isEmpty()
    }

    private suspend fun analyzeMerge(
        validated: ValidatedProfilePayload,
        baseProblems: List<String>,
        targetProfileId: String?
    ): StrategyPlanSummary {
        val diagnostics = DiagnosticCollector().apply { addDependencies(baseProblems) }
        val metadataDifferences = mutableListOf<String>()

        if (targetProfileId.isNullOrBlank()) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "Select an existing target profile for Merge.")
            val summaries = diagnostics.summaries()
            return StrategyPlanSummary(
                strategy = ProfileImportStrategy.MERGE,
                canConfirm = false,
                recordsToInsert = 0,
                recordsToSkip = 0,
                recordsToReplace = 0,
                newIdsToGenerate = 0,
                conflicts = diagnostics.conciseMessages(),
                metadataDifferences = emptyList(),
                blockingCategories = summaries
            )
        }

        val targetProfile = backupDao.getProfileById(targetProfileId)
        if (targetProfile == null) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "Target profile '$targetProfileId' does not exist.")
            val summaries = diagnostics.summaries()
            return StrategyPlanSummary(
                strategy = ProfileImportStrategy.MERGE,
                canConfirm = false,
                recordsToInsert = 0,
                recordsToSkip = 0,
                recordsToReplace = 0,
                newIdsToGenerate = 0,
                conflicts = diagnostics.conciseMessages(),
                metadataDifferences = emptyList(),
                blockingCategories = summaries
            )
        }

        val incomingProfile = validated.profile
        if (incomingProfile.id != targetProfileId) {
            val existingSourceOwner = backupDao.getProfileById(incomingProfile.id)
            if (existingSourceOwner != null) {
                diagnostics.add(
                    DiagnosticCategory.SOURCE_PROFILE_COLLISION,
                    "Backup source profile '${incomingProfile.name}' (${incomingProfile.id}) matches existing profile '${existingSourceOwner.name}'. Select '${existingSourceOwner.name}' as target or choose Create New Profile."
                )
            }
        }

        if (targetProfile.name != incomingProfile.name) {
            metadataDifferences.add("Name differs: target '${targetProfile.name}' vs backup '${incomingProfile.name}' (target kept).")
        }
        if (targetProfile.type != incomingProfile.type) {
            metadataDifferences.add("Type differs: target ${targetProfile.type} vs backup ${incomingProfile.type} (target kept).")
        }
        if (targetProfile.defaultCurrencyCode != incomingProfile.defaultCurrencyCode) {
            metadataDifferences.add("Default currency differs: target ${targetProfile.defaultCurrencyCode} vs backup ${incomingProfile.defaultCurrencyCode} (target kept).")
        }

        val existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id }
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        val existingCatsById = backupDao.getAllCategoriesOnce().associateBy { it.id }
        val existingAccountsById = backupDao.getAllAccountsOnce().associateBy { it.id }
        val existingTxsById = backupDao.getAllTransactionsOnce().associateBy { it.id }
        val existingEntriesById = backupDao.getAllLedgerEntriesOnce().associateBy { it.id }
        val existingBudgetsById = backupDao.getAllBudgetsOnce().associateBy { it.id }
        val existingAllocsById = backupDao.getAllAllocationsOnce().associateBy { it.id }
        val existingAllocsByPair = existingAllocsById.values.associateBy { it.budgetId to it.categoryId }

        var toInsert = 0
        var toSkip = 0

        for (rate in validated.exchangeRates) {
            val byId = existingRatesById[rate.id]
            if (byId != null) {
                if (byId == rate) {
                    toSkip++
                } else {
                    diagnostics.add(
                        DiagnosticCategory.RECORD_CONFLICT,
                        "Exchange rate '${rate.id}' (${rate.baseCurrencyCode}->${rate.targetCurrencyCode}) conflicts with existing rate '${byId.rate}'."
                    )
                }
            } else {
                val byTuple = existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)]
                if (byTuple != null && byTuple.rate != rate.rate) {
                    diagnostics.add(
                        DiagnosticCategory.RECORD_CONFLICT,
                        "Exchange rate for ${rate.baseCurrencyCode}->${rate.targetCurrencyCode} at ${rate.timestampEpochMs} conflicts with existing rate '${byTuple.rate}'."
                    )
                } else if (byTuple != null) {
                    toSkip++
                } else {
                    toInsert++
                }
            }
        }

        for (cat in validated.customCategoriesOrdered) {
            val normalized = cat.copy(profileId = targetProfileId)
            val existing = existingCatsById[cat.id]
            when {
                existing == null -> toInsert++
                existing.profileId != targetProfileId ->
                    diagnostics.add(
                        DiagnosticCategory.OWNERSHIP_CONFLICT,
                        "Category '${cat.name}' (${cat.id}) belongs to profile '${existing.profileId ?: "system"}'."
                    )
                existing == normalized -> toSkip++
                else -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Category '${cat.name}' (${cat.id}) differs from existing category '${existing.name}'."
                )
            }
        }

        for (account in validated.accounts) {
            val existing = existingAccountsById[account.id]
            when {
                existing == null -> toInsert++
                existing.profileId != targetProfileId ->
                    diagnostics.add(
                        DiagnosticCategory.OWNERSHIP_CONFLICT,
                        "Account '${account.name}' (${account.id}) belongs to profile '${existing.profileId}'."
                    )
                accountsEqualForMerge(existing, account.copy(profileId = targetProfileId)) -> toSkip++
                else -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Account '${account.name}' (${account.id}) has conflicting immutable or metadata fields."
                )
            }
        }

        for (tx in validated.transactionsOrdered) {
            val normalized = tx.copy(profileId = targetProfileId)
            val existing = existingTxsById[tx.id]
            when {
                existing == null -> toInsert++
                existing.profileId != targetProfileId ->
                    diagnostics.add(
                        DiagnosticCategory.OWNERSHIP_CONFLICT,
                        "Transaction '${tx.description}' (${tx.id}) belongs to profile '${existing.profileId}'."
                    )
                existing == normalized -> toSkip++
                else -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Transaction '${tx.description}' (${tx.id}) has conflicting financial or metadata fields."
                )
            }
        }

        for (entry in validated.ledgerEntries) {
            val existing = existingEntriesById[entry.id]
            val ownerAccountProfileId = existing?.let { existingAccountsById[it.accountId]?.profileId }
            when {
                existing == null -> toInsert++
                ownerAccountProfileId != null && ownerAccountProfileId != targetProfileId ->
                    diagnostics.add(
                        DiagnosticCategory.OWNERSHIP_CONFLICT,
                        "Ledger entry '${entry.id}' belongs to profile '$ownerAccountProfileId'."
                    )
                existing == entry -> toSkip++
                else -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Ledger entry '${entry.id}' conflicts with an existing ledger entry."
                )
            }
        }

        for (budget in validated.budgets) {
            val normalized = budget.copy(profileId = targetProfileId)
            val existing = existingBudgetsById[budget.id]
            when {
                existing == null -> toInsert++
                existing.profileId != targetProfileId ->
                    diagnostics.add(
                        DiagnosticCategory.OWNERSHIP_CONFLICT,
                        "Budget '${budget.name}' (${budget.id}) belongs to profile '${existing.profileId}'."
                    )
                existing == normalized -> toSkip++
                else -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Budget '${budget.name}' (${budget.id}) has conflicting fields."
                )
            }
        }

        for (alloc in validated.budgetCategoryAllocations) {
            val existing = existingAllocsById[alloc.id]
            val existingPair = existingAllocsByPair[alloc.budgetId to alloc.categoryId]
            val existingBudgetOwner = existing?.let { existingBudgetsById[it.budgetId]?.profileId }
            when {
                existing == null && existingPair == null -> toInsert++
                existingBudgetOwner != null && existingBudgetOwner != targetProfileId ->
                    diagnostics.add(
                        DiagnosticCategory.OWNERSHIP_CONFLICT,
                        "Budget allocation '${alloc.id}' belongs to profile '$existingBudgetOwner'."
                    )
                existing == alloc -> toSkip++
                existing != null -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Budget allocation '${alloc.id}' conflicts with existing allocation."
                )
                else -> diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Budget '${alloc.budgetId}' already has a different allocation for category '${alloc.categoryId}'."
                )
            }
        }

        val summaries = diagnostics.summaries()
        return StrategyPlanSummary(
            strategy = ProfileImportStrategy.MERGE,
            canConfirm = diagnostics.isEmpty(),
            recordsToInsert = toInsert,
            recordsToSkip = toSkip,
            recordsToReplace = 0,
            newIdsToGenerate = 0,
            conflicts = diagnostics.conciseMessages(),
            metadataDifferences = metadataDifferences,
            blockingCategories = summaries
        )
    }

    private suspend fun analyzeOverride(
        validated: ValidatedProfilePayload,
        baseProblems: List<String>,
        targetProfileId: String?
    ): StrategyPlanSummary {
        val diagnostics = DiagnosticCollector().apply { addDependencies(baseProblems) }
        if (targetProfileId.isNullOrBlank()) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "Select an existing target profile to replace.")
            val summaries = diagnostics.summaries()
            return StrategyPlanSummary(
                strategy = ProfileImportStrategy.OVERRIDE,
                canConfirm = false,
                recordsToInsert = 0,
                recordsToSkip = 0,
                recordsToReplace = 0,
                newIdsToGenerate = 0,
                conflicts = diagnostics.conciseMessages(),
                metadataDifferences = emptyList(),
                blockingCategories = summaries
            )
        }

        val targetProfile = backupDao.getProfileById(targetProfileId)
        if (targetProfile == null) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "Target profile '$targetProfileId' does not exist.")
            val summaries = diagnostics.summaries()
            return StrategyPlanSummary(
                strategy = ProfileImportStrategy.OVERRIDE,
                canConfirm = false,
                recordsToInsert = 0,
                recordsToSkip = 0,
                recordsToReplace = 0,
                newIdsToGenerate = 0,
                conflicts = diagnostics.conciseMessages(),
                metadataDifferences = emptyList(),
                blockingCategories = summaries
            )
        }

        // 1. Source-profile identity collision check
        if (validated.profile.id != targetProfileId) {
            val existingSourceOwner = backupDao.getProfileById(validated.profile.id)
            if (existingSourceOwner != null) {
                diagnostics.add(
                    DiagnosticCategory.SOURCE_PROFILE_COLLISION,
                    "Source profile '${validated.profile.name}' (${validated.profile.id}) already exists as '${existingSourceOwner.name}'. Select '${existingSourceOwner.name}' as target or choose Create New Profile."
                )
            }
        }

        // 2. Global PK collision checks against unrelated profiles
        val existingCats = backupDao.getAllCategoriesOnce().associateBy { it.id }
        val existingAccounts = backupDao.getAllAccountsOnce().associateBy { it.id }
        val existingTxs = backupDao.getAllTransactionsOnce().associateBy { it.id }
        val existingEntries = backupDao.getAllLedgerEntriesOnce().associateBy { it.id }
        val existingBudgets = backupDao.getAllBudgetsOnce().associateBy { it.id }
        val existingAllocs = backupDao.getAllAllocationsOnce().associateBy { it.id }

        val targetAccountIds = existingAccounts.values.filter { it.profileId == targetProfileId }.mapTo(mutableSetOf()) { it.id }
        val targetBudgetIds = existingBudgets.values.filter { it.profileId == targetProfileId }.mapTo(mutableSetOf()) { it.id }

        for (cat in validated.customCategoriesOrdered) {
            val ex = existingCats[cat.id]
            if (ex != null && ex.profileId != targetProfileId) {
                diagnostics.add(
                    DiagnosticCategory.OWNERSHIP_CONFLICT,
                    "Category '${cat.name}' (${cat.id}) collides with profile '${ex.profileId ?: "system"}'."
                )
            }
        }
        for (acc in validated.accounts) {
            val ex = existingAccounts[acc.id]
            if (ex != null && ex.profileId != targetProfileId) {
                diagnostics.add(
                    DiagnosticCategory.OWNERSHIP_CONFLICT,
                    "Account '${acc.name}' (${acc.id}) collides with profile '${ex.profileId}'."
                )
            }
        }
        for (tx in validated.transactionsOrdered) {
            val ex = existingTxs[tx.id]
            if (ex != null && ex.profileId != targetProfileId) {
                diagnostics.add(
                    DiagnosticCategory.OWNERSHIP_CONFLICT,
                    "Transaction '${tx.description}' (${tx.id}) collides with profile '${ex.profileId}'."
                )
            }
        }
        for (entry in validated.ledgerEntries) {
            val ex = existingEntries[entry.id]
            if (ex != null && ex.accountId !in targetAccountIds) {
                diagnostics.add(
                    DiagnosticCategory.OWNERSHIP_CONFLICT,
                    "Ledger entry '${entry.id}' collides with account '${ex.accountId}'."
                )
            }
        }
        for (budget in validated.budgets) {
            val ex = existingBudgets[budget.id]
            if (ex != null && ex.profileId != targetProfileId) {
                diagnostics.add(
                    DiagnosticCategory.OWNERSHIP_CONFLICT,
                    "Budget '${budget.name}' (${budget.id}) collides with profile '${ex.profileId}'."
                )
            }
        }
        for (alloc in validated.budgetCategoryAllocations) {
            val ex = existingAllocs[alloc.id]
            if (ex != null && ex.budgetId !in targetBudgetIds) {
                diagnostics.add(
                    DiagnosticCategory.OWNERSHIP_CONFLICT,
                    "Budget allocation '${alloc.id}' collides with budget '${ex.budgetId}'."
                )
            }
        }

        val existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id }
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        var ratesToInsert = 0
        for (rate in validated.exchangeRates) {
            val byId = existingRatesById[rate.id]
            val byTuple = existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)]
            if (byId != null && byId != rate) {
                diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Exchange rate '${rate.id}' conflicts with existing rate '${byId.rate}'."
                )
            } else if (byId == null && byTuple != null && byTuple.rate != rate.rate) {
                diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Exchange rate for ${rate.baseCurrencyCode}->${rate.targetCurrencyCode} at ${rate.timestampEpochMs} conflicts with existing rate."
                )
            } else if (byId == null && byTuple == null) {
                ratesToInsert++
            }
        }

        val replaceCount = existingCats.values.count { it.profileId == targetProfileId && !it.isSystemCategory } +
            targetAccountIds.size +
            existingTxs.values.count { it.profileId == targetProfileId } +
            existingEntries.values.count { it.accountId in targetAccountIds } +
            targetBudgetIds.size +
            existingAllocs.values.count { it.budgetId in targetBudgetIds }

        val insertCount = validated.customCategoriesOrdered.size +
            validated.accounts.size +
            validated.transactionsOrdered.size +
            validated.ledgerEntries.size +
            validated.budgets.size +
            validated.budgetCategoryAllocations.size +
            ratesToInsert

        val summaries = diagnostics.summaries()
        return StrategyPlanSummary(
            strategy = ProfileImportStrategy.OVERRIDE,
            canConfirm = diagnostics.isEmpty(),
            recordsToInsert = insertCount,
            recordsToSkip = 0,
            recordsToReplace = replaceCount,
            newIdsToGenerate = 0,
            conflicts = diagnostics.conciseMessages(),
            metadataDifferences = emptyList(),
            blockingCategories = summaries
        )
    }

    private suspend fun analyzeRename(
        validated: ValidatedProfilePayload,
        baseProblems: List<String>,
        newProfileName: String?
    ): StrategyPlanSummary {
        val diagnostics = DiagnosticCollector().apply { addDependencies(baseProblems) }
        val trimmedName = newProfileName?.trim().orEmpty()
        if (trimmedName.isBlank()) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "Enter a non-blank profile name for Rename.")
        } else if (trimmedName.length > ProfileBackupPayload.MAX_FIELD_LENGTH) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "Profile name exceeds maximum allowed length.")
        } else if (backupDao.getAllProfilesOnce().any { it.name.trim().equals(trimmedName, ignoreCase = true) }) {
            diagnostics.add(DiagnosticCategory.FINANCIAL_VALIDATION, "A profile named '$trimmedName' already exists. Enter a distinct name.")
        }

        val existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id }
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        var newRates = 0
        for (rate in validated.exchangeRates) {
            val byId = existingRatesById[rate.id]
            val byTuple = existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)]
            if (byId == null && byTuple == null) {
                newRates++
            }
        }

        val newIdCount = 1 +
            validated.customCategoriesOrdered.size +
            validated.accounts.size +
            validated.transactionsOrdered.size +
            validated.ledgerEntries.size +
            validated.budgets.size +
            validated.budgetCategoryAllocations.size

        val summaries = diagnostics.summaries()
        return StrategyPlanSummary(
            strategy = ProfileImportStrategy.RENAME,
            canConfirm = diagnostics.isEmpty(),
            recordsToInsert = newIdCount + newRates,
            recordsToSkip = 0,
            recordsToReplace = 0,
            newIdsToGenerate = newIdCount,
            conflicts = diagnostics.conciseMessages(),
            metadataDifferences = emptyList(),
            blockingCategories = summaries
        )
    }

    suspend fun executeImport(
        prepared: PreparedProfileImport,
        strategy: ProfileImportStrategy,
        targetProfileId: String?,
        newProfileName: String?,
        onProgress: (Float, String) -> Unit
    ): Result<ProfileImportResult> = withContext(Dispatchers.IO) {
        try {
            onProgress(0.15f, "Starting transactional profile import…")
            val result = transactionRunner {
                when (strategy) {
                    ProfileImportStrategy.MERGE -> executeMerge(prepared, targetProfileId, onProgress)
                    ProfileImportStrategy.OVERRIDE -> executeOverride(prepared, targetProfileId, onProgress)
                    ProfileImportStrategy.RENAME -> executeRename(prepared, newProfileName, onProgress)
                }
            }
            onProgress(1f, "Profile import complete.")
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun executeMerge(
        prepared: PreparedProfileImport,
        targetProfileId: String?,
        onProgress: (Float, String) -> Unit
    ): ProfileImportResult {
        val summary = analyzeMerge(prepared.validatedPayload, checkDeviceDependencies(prepared.validatedPayload), targetProfileId)
        require(summary.canConfirm) {
            summary.conflicts.firstOrNull() ?: "Merge validation failed."
        }
        val resolvedTargetId = requireNotNull(targetProfileId)
        val targetProfile = requireNotNull(backupDao.getProfileById(resolvedTargetId))
        val validated = prepared.validatedPayload

        onProgress(0.35f, "Merging missing records…")

        val existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id }
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        val ratesToInsert = validated.exchangeRates.filter { rate ->
            existingRatesById[rate.id] == null &&
                existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)] == null
        }
        if (ratesToInsert.isNotEmpty()) {
            backupDao.insertRates(ratesToInsert)
        }

        val existingCatIds = backupDao.getAllCategoriesOnce().mapTo(mutableSetOf()) { it.id }
        val catsToInsert = validated.customCategoriesOrdered
            .filter { it.id !in existingCatIds }
            .map { it.copy(profileId = resolvedTargetId) }
        for (cat in catsToInsert) {
            backupDao.insertCategory(cat)
        }

        val existingAccountIds = backupDao.getAllAccountsOnce().mapTo(mutableSetOf()) { it.id }
        val accountsToInsert = validated.accounts
            .filter { it.id !in existingAccountIds }
            .map { it.copy(profileId = resolvedTargetId) }
        for (account in accountsToInsert) {
            backupDao.insertAccount(account)
        }

        val existingTxIds = backupDao.getAllTransactionsOnce().mapTo(mutableSetOf()) { it.id }
        val txsToInsert = validated.transactionsOrdered
            .filter { it.id !in existingTxIds }
            .map { it.copy(profileId = resolvedTargetId) }
        if (txsToInsert.isNotEmpty()) {
            backupDao.insertTransactions(txsToInsert)
        }

        val existingEntryIds = backupDao.getAllLedgerEntriesOnce().mapTo(mutableSetOf()) { it.id }
        val entriesToInsert = validated.ledgerEntries.filter { it.id !in existingEntryIds }
        if (entriesToInsert.isNotEmpty()) {
            backupDao.insertLedgerEntries(entriesToInsert)
        }

        val existingBudgetIds = backupDao.getAllBudgetsOnce().mapTo(mutableSetOf()) { it.id }
        val budgetsToInsert = validated.budgets
            .filter { it.id !in existingBudgetIds }
            .map { it.copy(profileId = resolvedTargetId) }
        for (budget in budgetsToInsert) {
            backupDao.insertBudget(budget)
        }

        val existingAllocIds = backupDao.getAllAllocationsOnce().mapTo(mutableSetOf()) { it.id }
        val allocsToInsert = validated.budgetCategoryAllocations.filter { it.id !in existingAllocIds }
        if (allocsToInsert.isNotEmpty()) {
            backupDao.insertAllocations(allocsToInsert)
        }

        onProgress(0.80f, "Reconciling account balances…")
        recomputeAndVerifyProfileBalances(resolvedTargetId)

        return ProfileImportResult(
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = resolvedTargetId,
            targetProfileName = targetProfile.name,
            insertedCount = summary.recordsToInsert,
            skippedCount = summary.recordsToSkip,
            replacedCount = 0
        )
    }

    private suspend fun executeOverride(
        prepared: PreparedProfileImport,
        targetProfileId: String?,
        onProgress: (Float, String) -> Unit
    ): ProfileImportResult {
        val summary = analyzeOverride(prepared.validatedPayload, checkDeviceDependencies(prepared.validatedPayload), targetProfileId)
        require(summary.canConfirm) {
            summary.conflicts.firstOrNull() ?: "Override validation failed."
        }
        val resolvedTargetId = requireNotNull(targetProfileId)
        val existingTarget = requireNotNull(backupDao.getProfileById(resolvedTargetId))
        val validated = prepared.validatedPayload
        val now = System.currentTimeMillis()

        onProgress(0.35f, "Removing previous target profile data…")
        profileCleanupDao.deleteLedgerEntriesForProfile(resolvedTargetId)
        profileCleanupDao.clearTransactionAuditLinksForProfile(resolvedTargetId)
        profileCleanupDao.deleteTransactionsForProfile(resolvedTargetId)
        profileCleanupDao.deleteBudgetsForProfile(resolvedTargetId)
        profileCleanupDao.deleteAccountsForProfile(resolvedTargetId)
        profileCleanupDao.clearParentCategoriesForProfile(resolvedTargetId)
        profileCleanupDao.deleteCustomCategoriesForProfile(resolvedTargetId)

        onProgress(0.55f, "Installing imported profile data…")
        val updatedProfile = existingTarget.copy(
            name = validated.profile.name,
            type = validated.profile.type,
            customTypeLabel = validated.profile.customTypeLabel,
            description = validated.profile.description,
            defaultCurrencyCode = validated.profile.defaultCurrencyCode,
            updatedAtEpochMs = now
        )
        backupDao.updateProfile(updatedProfile)

        val existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id }
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        val ratesToInsert = validated.exchangeRates.filter { rate ->
            existingRatesById[rate.id] == null &&
                existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)] == null
        }
        if (ratesToInsert.isNotEmpty()) {
            backupDao.insertRates(ratesToInsert)
        }

        for (cat in validated.customCategoriesOrdered) {
            backupDao.insertCategory(cat.copy(profileId = resolvedTargetId))
        }
        for (account in validated.accounts) {
            backupDao.insertAccount(account.copy(profileId = resolvedTargetId))
        }
        if (validated.transactionsOrdered.isNotEmpty()) {
            backupDao.insertTransactions(validated.transactionsOrdered.map { it.copy(profileId = resolvedTargetId) })
        }
        if (validated.ledgerEntries.isNotEmpty()) {
            backupDao.insertLedgerEntries(validated.ledgerEntries)
        }
        for (budget in validated.budgets) {
            backupDao.insertBudget(budget.copy(profileId = resolvedTargetId))
        }
        if (validated.budgetCategoryAllocations.isNotEmpty()) {
            backupDao.insertAllocations(validated.budgetCategoryAllocations)
        }

        onProgress(0.85f, "Verifying ledger reconciliation…")
        recomputeAndVerifyProfileBalances(resolvedTargetId)

        return ProfileImportResult(
            strategy = ProfileImportStrategy.OVERRIDE,
            targetProfileId = resolvedTargetId,
            targetProfileName = updatedProfile.name,
            insertedCount = summary.recordsToInsert,
            skippedCount = 0,
            replacedCount = summary.recordsToReplace
        )
    }

    private suspend fun executeRename(
        prepared: PreparedProfileImport,
        newProfileName: String?,
        onProgress: (Float, String) -> Unit
    ): ProfileImportResult {
        val summary = analyzeRename(prepared.validatedPayload, checkDeviceDependencies(prepared.validatedPayload), newProfileName)
        require(summary.canConfirm) {
            summary.conflicts.firstOrNull() ?: "Rename validation failed."
        }
        val resolvedName = requireNotNull(newProfileName).trim()
        val validated = prepared.validatedPayload
        val now = System.currentTimeMillis()
        val newProfileId = UUID.randomUUID().toString()

        onProgress(0.35f, "Remapping identifiers for new profile…")

        val categoryIdMap = validated.customCategoriesOrdered.associate { it.id to UUID.randomUUID().toString() }
        val accountIdMap = validated.accounts.associate { it.id to UUID.randomUUID().toString() }
        val txIdMap = validated.transactionsOrdered.associate { it.id to UUID.randomUUID().toString() }
        val budgetIdMap = validated.budgets.associate { it.id to UUID.randomUUID().toString() }

        // Safely import non-conflicting exchange rates and track which rate IDs exist locally
        val existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id }
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        val validLocalRateIds = existingRatesById.keys.toMutableSet()
        val ratesToInsert = mutableListOf<ExchangeRateEntity>()
        for (rate in validated.exchangeRates) {
            val byId = existingRatesById[rate.id]
            val byTuple = existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)]
            if (byId == null && byTuple == null) {
                ratesToInsert.add(rate)
                validLocalRateIds.add(rate.id)
            } else if (byId != null && byId != rate) {
                // Conflicting rate ID on device -> do not retain reference to mismatched local rate
                validLocalRateIds.remove(rate.id)
            }
        }

        val newProfile = ProfileEntity(
            id = newProfileId,
            name = resolvedName,
            type = validated.profile.type,
            isDefault = false,
            createdAtEpochMs = now,
            customTypeLabel = validated.profile.customTypeLabel,
            description = validated.profile.description,
            defaultCurrencyCode = validated.profile.defaultCurrencyCode,
            updatedAtEpochMs = now
        )
        backupDao.insertProfile(newProfile)

        if (ratesToInsert.isNotEmpty()) {
            backupDao.insertRates(ratesToInsert)
        }

        onProgress(0.55f, "Inserting remapped profile records…")
        for (cat in validated.customCategoriesOrdered) {
            val newCatId = requireNotNull(categoryIdMap[cat.id])
            val remappedParentId = cat.parentCategoryId?.let { categoryIdMap[it] ?: it }
            backupDao.insertCategory(
                cat.copy(
                    id = newCatId,
                    parentCategoryId = remappedParentId,
                    profileId = newProfileId
                )
            )
        }

        for (account in validated.accounts) {
            val newAccountId = requireNotNull(accountIdMap[account.id])
            backupDao.insertAccount(
                account.copy(
                    id = newAccountId,
                    profileId = newProfileId
                )
            )
        }

        val remappedTxs = validated.transactionsOrdered.map { tx ->
            val newTxId = requireNotNull(txIdMap[tx.id])
            val newSourceAccountId = requireNotNull(accountIdMap[tx.sourceAccountId])
            val newDestAccountId = tx.destinationAccountId?.let { requireNotNull(accountIdMap[it]) }
            val newCategoryId = tx.categoryId?.let { categoryIdMap[it] ?: it }
            val newOrigTxId = tx.originalTransactionId?.let { requireNotNull(txIdMap[it]) }
            val newRevTxId = tx.reversalTransactionId?.let { requireNotNull(txIdMap[it]) }
            val safeRateRefId = tx.exchangeRateReferenceId?.takeIf { it in validLocalRateIds }

            tx.copy(
                id = newTxId,
                sourceAccountId = newSourceAccountId,
                destinationAccountId = newDestAccountId,
                categoryId = newCategoryId,
                profileId = newProfileId,
                originalTransactionId = newOrigTxId,
                reversalTransactionId = newRevTxId,
                exchangeRateReferenceId = safeRateRefId
            )
        }
        if (remappedTxs.isNotEmpty()) {
            backupDao.insertTransactions(remappedTxs)
        }

        val remappedEntries = validated.ledgerEntries.map { entry ->
            entry.copy(
                id = UUID.randomUUID().toString(),
                transactionId = requireNotNull(txIdMap[entry.transactionId]),
                accountId = requireNotNull(accountIdMap[entry.accountId])
            )
        }
        if (remappedEntries.isNotEmpty()) {
            backupDao.insertLedgerEntries(remappedEntries)
        }

        for (budget in validated.budgets) {
            backupDao.insertBudget(
                budget.copy(
                    id = requireNotNull(budgetIdMap[budget.id]),
                    profileId = newProfileId
                )
            )
        }

        val remappedAllocs = validated.budgetCategoryAllocations.map { alloc ->
            alloc.copy(
                id = UUID.randomUUID().toString(),
                budgetId = requireNotNull(budgetIdMap[alloc.budgetId]),
                categoryId = categoryIdMap[alloc.categoryId] ?: alloc.categoryId
            )
        }
        if (remappedAllocs.isNotEmpty()) {
            backupDao.insertAllocations(remappedAllocs)
        }

        onProgress(0.85f, "Verifying new profile reconciliation…")
        recomputeAndVerifyProfileBalances(newProfileId)

        return ProfileImportResult(
            strategy = ProfileImportStrategy.RENAME,
            targetProfileId = newProfileId,
            targetProfileName = resolvedName,
            insertedCount = summary.recordsToInsert,
            skippedCount = 0,
            replacedCount = 0
        )
    }

    internal suspend fun recomputeAndVerifyProfileBalances(profileId: String) {
        val accounts = backupDao.getAccountsByProfileOnce(profileId)
        val profileTxs = backupDao.getTransactionsByProfileOnce(profileId).map { it.toDomain() }
        val profileEntries = backupDao.getLedgerEntriesForProfileOnce(profileId).map { it.toDomain() }
        val entriesByAccount = profileEntries.groupBy { it.accountId }

        for (account in accounts) {
            val delta = backupDao.calculateAccountBalanceDelta(account.id)
            val recomputed = Math.addExact(account.initialBalanceMinorUnits, delta)
            if (recomputed != account.currentBalanceMinorUnits) {
                backupDao.updateAccountCurrentBalance(account.id, recomputed)
            }
            val updatedDomainAccount = account.copy(currentBalanceMinorUnits = recomputed).toDomain()
            val txsForAccount = profileTxs.filter {
                it.accountId == account.id || it.transferDetails?.destinationAccountId == account.id
            }
            val report = AccountReconciliationEngine.reconcile(
                account = updatedDomainAccount,
                transactionsForAccount = txsForAccount,
                ledgerEntriesForAccount = entriesByAccount[account.id].orEmpty()
            )
            require(report.status == ReconciliationStatus.BALANCED) {
                val msg = report.discrepancies.joinToString("; ") { it.message }
                "Post-import reconciliation failed for account '${account.name}': $msg"
            }
        }
    }

    internal fun accountsEqualForMerge(existing: AccountEntity, incoming: AccountEntity): Boolean {
        return existing.id == incoming.id &&
            existing.profileId == incoming.profileId &&
            existing.name == incoming.name &&
            existing.type == incoming.type &&
            existing.currencyCode == incoming.currencyCode &&
            existing.initialBalanceMinorUnits == incoming.initialBalanceMinorUnits &&
            existing.isArchived == incoming.isArchived &&
            existing.createdAtEpochMs == incoming.createdAtEpochMs &&
            existing.openingBalanceDateEpochMs == incoming.openingBalanceDateEpochMs &&
            existing.description == incoming.description &&
            existing.iconIdentifier == incoming.iconIdentifier &&
            existing.colorIdentifier == incoming.colorIdentifier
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

    private companion object {
        const val MIN_FREE_SPACE_BUFFER_BYTES = 16L * 1024L * 1024L
        const val MAX_DIAGNOSTIC_SAMPLES = 5
    }
}
