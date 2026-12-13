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
import com.walletq.core.database.entity.TransactionTagCrossRef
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
    val blockingCategories: List<DiagnosticCategorySummary> = emptyList(),
    val matchedCount: Int = 0,
    val remappedCount: Int = 0,
    val categoryDecisions: List<CategoryMappingDecision> = emptyList(),
    val sourceProfileName: String? = null,
    val sourceProfileType: String? = null,
    val targetProfileName: String? = null,
    val targetProfileType: String? = null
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
            onProgress(0.05f, "Inspecting profile backup fileâ€¦")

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
            onProgress(0.15f, "Decrypting profile backupâ€¦")

            val header = context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                BackupCryptoEngine.decryptToStagingFile(
                    inputStream = inputStream,
                    knownFileSize = knownFileSize,
                    outputStagingFile = decryptedJsonFile,
                    passphrase = passphrase,
                    onProgress = { fraction ->
                        onProgress(0.15f + (fraction * 0.45f), "Decrypting profile backupâ€¦")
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
        onProgress(0.70f, "Validating profile payload and ledger integrityâ€¦")
        val payloadBytes = decryptedJsonFile.readBytes()
        val payload = ProfileBackupPayload.fromJsonBytes(payloadBytes)
        val validated = ProfileBackupValidator.validatePayload(payload)

        onProgress(0.90f, "Checking device currencies and system categoriesâ€¦")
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

    suspend fun getTargetCategoriesForMapping(targetProfileId: String): List<CategoryEntity> = withContext(Dispatchers.IO) {
        backupDao.getAllCategoriesOnce()
            .filter { !it.isSystemCategory && it.profileId == targetProfileId }
            .sortedWith(compareBy({ it.transactionType.name }, { it.sortOrder }, { it.name.lowercase() }))
    }

    suspend fun analyzeStrategy(
        prepared: PreparedProfileImport,
        strategy: ProfileImportStrategy,
        targetProfileId: String?,
        newProfileName: String?,
        explicitCategoryMappings: Map<String, String> = emptyMap()
    ): StrategyPlanSummary = withContext(Dispatchers.IO) {
        val validated = prepared.validatedPayload
        val baseProblems = prepared.dependencyProblems

        when (strategy) {
            ProfileImportStrategy.MERGE -> buildTargetPlan(
                strategy = ProfileImportStrategy.MERGE,
                validated = validated,
                baseProblems = baseProblems,
                targetProfileId = targetProfileId,
                explicitCategoryMappings = explicitCategoryMappings
            )?.summary ?: missingTargetSummary(ProfileImportStrategy.MERGE, validated, targetProfileId, baseProblems)

            ProfileImportStrategy.OVERRIDE -> buildTargetPlan(
                strategy = ProfileImportStrategy.OVERRIDE,
                validated = validated,
                baseProblems = baseProblems,
                targetProfileId = targetProfileId,
                explicitCategoryMappings = explicitCategoryMappings
            )?.summary ?: missingTargetSummary(ProfileImportStrategy.OVERRIDE, validated, targetProfileId, baseProblems)

            ProfileImportStrategy.RENAME -> analyzeRename(validated, baseProblems, newProfileName)
        }
    }

    private fun missingTargetSummary(
        strategy: ProfileImportStrategy,
        validated: ValidatedProfilePayload,
        targetProfileId: String?,
        baseProblems: List<String>
    ): StrategyPlanSummary {
        val diagnostics = DiagnosticCollector().apply {
            addDependencies(baseProblems)
            add(
                DiagnosticCategory.FINANCIAL_VALIDATION,
                if (targetProfileId.isNullOrBlank()) {
                    "Select an existing target profile."
                } else {
                    "Target profile '$targetProfileId' does not exist."
                }
            )
        }
        return StrategyPlanSummary(
            strategy = strategy,
            canConfirm = false,
            recordsToInsert = 0,
            recordsToSkip = 0,
            recordsToReplace = 0,
            newIdsToGenerate = 0,
            conflicts = diagnostics.conciseMessages(),
            metadataDifferences = emptyList(),
            blockingCategories = diagnostics.summaries(),
            sourceProfileName = validated.profile.name,
            sourceProfileType = validated.profile.type.name
        )
    }

    private suspend fun buildTargetPlan(
        strategy: ProfileImportStrategy,
        validated: ValidatedProfilePayload,
        baseProblems: List<String>,
        targetProfileId: String?,
        explicitCategoryMappings: Map<String, String> = emptyMap()
    ): TargetProfileImportPlan? {
        if (targetProfileId.isNullOrBlank()) return null
        val targetProfile = backupDao.getProfileById(targetProfileId) ?: return null
        return ProfileImportPlanner.buildTargetPlan(
            strategy = strategy,
            validated = validated,
            baseProblems = baseProblems,
            targetProfile = targetProfile,
            allProfilesById = backupDao.getAllProfilesOnce().associateBy { it.id },
            existingRatesById = backupDao.getAllRatesOnce().associateBy { it.id },
            existingCatsById = backupDao.getAllCategoriesOnce().associateBy { it.id },
            existingAccountsById = backupDao.getAllAccountsOnce().associateBy { it.id },
            existingTxsById = backupDao.getAllTransactionsOnce().associateBy { it.id },
            existingEntriesById = backupDao.getAllLedgerEntriesOnce().associateBy { it.id },
            existingBudgetsById = backupDao.getAllBudgetsOnce().associateBy { it.id },
            existingAllocsById = backupDao.getAllAllocationsOnce().associateBy { it.id },
            explicitCategoryMappings = explicitCategoryMappings,
            existingTagsById = backupDao.getAllTagsOnce().associateBy { it.id },
            existingTagCrossRefs = backupDao.getAllTagCrossRefsOnce().mapTo(mutableSetOf()) { it.transactionId to it.tagId },
            existingPlannedPaymentsById = backupDao.getAllPlannedPaymentsOnce().associateBy { it.id },
            existingPlannedOccurrencesById = backupDao.getAllPlannedPaymentOccurrencesOnce().associateBy { it.id },
            existingSavingsGoalsById = backupDao.getAllSavingsGoalsOnce().associateBy { it.id },
            existingSavingsEntriesById = backupDao.getAllSavingsGoalEntriesOnce().associateBy { it.id }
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
            validated.budgetCategoryAllocations.size +
            validated.tags.size +
            validated.tagCrossRefs.size +
            validated.plannedPayments.size +
            validated.plannedPaymentOccurrences.size +
            validated.savingsGoals.size +
            validated.savingsGoalEntries.size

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
        explicitCategoryMappings: Map<String, String> = emptyMap(),
        onProgress: (Float, String) -> Unit
    ): Result<ProfileImportResult> = withContext(Dispatchers.IO) {
        try {
            onProgress(0.15f, "Starting transactional profile importâ€¦")
            val result = transactionRunner {
                when (strategy) {
                    ProfileImportStrategy.MERGE -> executeMerge(prepared, targetProfileId, explicitCategoryMappings, onProgress)
                    ProfileImportStrategy.OVERRIDE -> executeOverride(prepared, targetProfileId, explicitCategoryMappings, onProgress)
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
        explicitCategoryMappings: Map<String, String>,
        onProgress: (Float, String) -> Unit
    ): ProfileImportResult {
        val plan = buildTargetPlan(
            strategy = ProfileImportStrategy.MERGE,
            validated = prepared.validatedPayload,
            baseProblems = checkDeviceDependencies(prepared.validatedPayload),
            targetProfileId = targetProfileId,
            explicitCategoryMappings = explicitCategoryMappings
        ) ?: throw IllegalArgumentException("Target profile '$targetProfileId' does not exist.")

        require(plan.summary.canConfirm) {
            plan.summary.conflicts.firstOrNull() ?: "Merge validation failed."
        }
        val resolvedTargetId = plan.targetProfile.id

        onProgress(0.35f, "Merging mapped & missing recordsâ€¦")
        insertPlannedRecords(plan)

        onProgress(0.80f, "Reconciling account balancesâ€¦")
        recomputeAndVerifyProfileBalances(resolvedTargetId)

        return ProfileImportResult(
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = resolvedTargetId,
            targetProfileName = plan.targetProfile.name,
            insertedCount = plan.summary.recordsToInsert,
            skippedCount = plan.summary.recordsToSkip,
            replacedCount = 0
        )
    }

    private suspend fun executeOverride(
        prepared: PreparedProfileImport,
        targetProfileId: String?,
        explicitCategoryMappings: Map<String, String>,
        onProgress: (Float, String) -> Unit
    ): ProfileImportResult {
        val plan = buildTargetPlan(
            strategy = ProfileImportStrategy.OVERRIDE,
            validated = prepared.validatedPayload,
            baseProblems = checkDeviceDependencies(prepared.validatedPayload),
            targetProfileId = targetProfileId,
            explicitCategoryMappings = explicitCategoryMappings
        ) ?: throw IllegalArgumentException("Target profile '$targetProfileId' does not exist.")

        require(plan.summary.canConfirm) {
            plan.summary.conflicts.firstOrNull() ?: "Override validation failed."
        }
        val resolvedTargetId = plan.targetProfile.id
        val updatedProfile = requireNotNull(plan.updatedTargetProfileForOverride)

        onProgress(0.35f, "Removing previous target profile dataâ€¦")
        profileCleanupDao.deleteTransactionTagCrossRefsForProfile(resolvedTargetId)
        profileCleanupDao.deletePlannedPaymentOccurrencesForProfile(resolvedTargetId)
        profileCleanupDao.deletePlannedPaymentsForProfile(resolvedTargetId)
        profileCleanupDao.deleteSavingsGoalEntriesForProfile(resolvedTargetId)
        profileCleanupDao.deleteSavingsGoalsForProfile(resolvedTargetId)
        profileCleanupDao.deleteLedgerEntriesForProfile(resolvedTargetId)
        profileCleanupDao.clearTransactionAuditLinksForProfile(resolvedTargetId)
        profileCleanupDao.deleteTransactionsForProfile(resolvedTargetId)
        profileCleanupDao.deleteTransactionTagsForProfile(resolvedTargetId)
        profileCleanupDao.deleteBudgetsForProfile(resolvedTargetId)
        profileCleanupDao.deleteAccountsForProfile(resolvedTargetId)
        profileCleanupDao.clearParentCategoriesForProfile(resolvedTargetId)
        profileCleanupDao.deleteCustomCategoriesForProfile(resolvedTargetId)

        onProgress(0.55f, "Installing imported profile dataâ€¦")
        backupDao.updateProfile(updatedProfile)
        insertPlannedRecords(plan)

        onProgress(0.85f, "Verifying ledger reconciliationâ€¦")
        recomputeAndVerifyProfileBalances(resolvedTargetId)

        return ProfileImportResult(
            strategy = ProfileImportStrategy.OVERRIDE,
            targetProfileId = resolvedTargetId,
            targetProfileName = updatedProfile.name,
            insertedCount = plan.summary.recordsToInsert,
            skippedCount = 0,
            replacedCount = plan.recordsToReplaceCount
        )
    }

    private suspend fun insertPlannedRecords(plan: TargetProfileImportPlan) {
        if (plan.ratesToInsert.isNotEmpty()) {
            backupDao.insertRates(plan.ratesToInsert)
        }
        for (cat in plan.categoriesToInsert) {
            backupDao.insertCategory(cat)
        }
        for (account in plan.accountsToInsert) {
            backupDao.insertAccount(account)
        }
        if (plan.transactionsToInsert.isNotEmpty()) {
            backupDao.insertTransactions(plan.transactionsToInsert)
        }
        if (plan.ledgerEntriesToInsert.isNotEmpty()) {
            backupDao.insertLedgerEntries(plan.ledgerEntriesToInsert)
        }
        for (budget in plan.budgetsToInsert) {
            backupDao.insertBudget(budget)
        }
        if (plan.allocationsToInsert.isNotEmpty()) {
            backupDao.insertAllocations(plan.allocationsToInsert)
        }
        if (plan.tagsToInsert.isNotEmpty()) {
            backupDao.insertTags(plan.tagsToInsert)
        }
        if (plan.tagCrossRefsToInsert.isNotEmpty()) {
            backupDao.insertTagCrossRefs(plan.tagCrossRefsToInsert)
        }
        if (plan.plannedPaymentsToInsert.isNotEmpty()) {
            backupDao.insertPlannedPayments(plan.plannedPaymentsToInsert)
        }
        if (plan.plannedOccurrencesToInsert.isNotEmpty()) {
            backupDao.insertPlannedPaymentOccurrences(plan.plannedOccurrencesToInsert)
        }
        if (plan.savingsGoalsToInsert.isNotEmpty()) {
            backupDao.insertSavingsGoals(plan.savingsGoalsToInsert)
        }
        if (plan.savingsGoalEntriesToInsert.isNotEmpty()) {
            backupDao.insertSavingsGoalEntries(plan.savingsGoalEntriesToInsert)
        }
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

        onProgress(0.35f, "Remapping identifiers for new profileâ€¦")

        val categoryIdMap = validated.customCategoriesOrdered.associate { it.id to UUID.randomUUID().toString() }.toMutableMap()
        val systemCategoriesToMaterialize = validated.systemCategories.filter { sysCat ->
            validated.customCategoriesOrdered.none { custom ->
                custom.transactionType == sysCat.transactionType &&
                    custom.name.trim().equals(sysCat.name.trim(), ignoreCase = true)
            }
        }
        systemCategoriesToMaterialize.forEach { sysCat ->
            categoryIdMap[sysCat.id] = UUID.randomUUID().toString()
        }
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
        for (sysCat in systemCategoriesToMaterialize) {
            val newCatId = requireNotNull(categoryIdMap[sysCat.id])
            val remappedParentId = sysCat.parentCategoryId?.let { categoryIdMap[it] ?: it }
            backupDao.insertCategory(
                sysCat.copy(
                    id = newCatId,
                    parentCategoryId = remappedParentId,
                    profileId = newProfileId,
                    isSystemCategory = false
                )
            )
        }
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

        val tagIdMap = validated.tags.associate { it.id to UUID.randomUUID().toString() }
        val remappedTags = validated.tags.map { tag ->
            tag.copy(
                id = requireNotNull(tagIdMap[tag.id]),
                profileId = newProfileId
            )
        }
        if (remappedTags.isNotEmpty()) {
            backupDao.insertTags(remappedTags)
        }

        val remappedTagCrossRefs = validated.tagCrossRefs.map { ref ->
            TransactionTagCrossRef(
                transactionId = requireNotNull(txIdMap[ref.transactionId]),
                tagId = requireNotNull(tagIdMap[ref.tagId])
            )
        }
        if (remappedTagCrossRefs.isNotEmpty()) {
            backupDao.insertTagCrossRefs(remappedTagCrossRefs)
        }

        val planIdMap = validated.plannedPayments.associate { it.id to UUID.randomUUID().toString() }
        val remappedPlans = validated.plannedPayments.map { plan ->
            plan.copy(
                id = requireNotNull(planIdMap[plan.id]),
                profileId = newProfileId,
                sourceAccountId = accountIdMap[plan.sourceAccountId] ?: plan.sourceAccountId,
                destinationAccountId = plan.destinationAccountId?.let { accountIdMap[it] ?: it },
                categoryId = plan.categoryId?.let { categoryIdMap[it] ?: it }
            )
        }
        if (remappedPlans.isNotEmpty()) {
            backupDao.insertPlannedPayments(remappedPlans)
        }

        val remappedOccurrences = validated.plannedPaymentOccurrences.map { occ ->
            occ.copy(
                id = UUID.randomUUID().toString(),
                plannedPaymentId = requireNotNull(planIdMap[occ.plannedPaymentId]),
                profileId = newProfileId,
                sourceAccountId = accountIdMap[occ.sourceAccountId] ?: occ.sourceAccountId,
                destinationAccountId = occ.destinationAccountId?.let { accountIdMap[it] ?: it },
                categoryId = occ.categoryId?.let { categoryIdMap[it] ?: it },
                linkedTransactionId = occ.linkedTransactionId?.let { txIdMap[it] ?: it }
            )
        }
        if (remappedOccurrences.isNotEmpty()) {
            backupDao.insertPlannedPaymentOccurrences(remappedOccurrences)
        }

        val goalIdMap = validated.savingsGoals.associate { it.id to UUID.randomUUID().toString() }
        val remappedGoals = validated.savingsGoals.map { goal ->
            goal.copy(
                id = requireNotNull(goalIdMap[goal.id]),
                profileId = newProfileId,
                linkedAccountId = goal.linkedAccountId?.let { accountIdMap[it] ?: it }
            )
        }
        if (remappedGoals.isNotEmpty()) {
            backupDao.insertSavingsGoals(remappedGoals)
        }

        val entryIdMap = validated.savingsGoalEntries.associate { it.id to UUID.randomUUID().toString() }
        val remappedGoalEntries = validated.savingsGoalEntries.map { entry ->
            entry.copy(
                id = requireNotNull(entryIdMap[entry.id]),
                goalId = requireNotNull(goalIdMap[entry.goalId]),
                profileId = newProfileId,
                linkedAccountId = entry.linkedAccountId?.let { accountIdMap[it] ?: it },
                linkedTransactionId = entry.linkedTransactionId?.let { txIdMap[it] ?: it },
                reversalOfEntryId = entry.reversalOfEntryId?.let { entryIdMap[it] ?: it }
            )
        }
        if (remappedGoalEntries.isNotEmpty()) {
            backupDao.insertSavingsGoalEntries(remappedGoalEntries)
        }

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

    internal companion object {
        private const val MIN_FREE_SPACE_BUFFER_BYTES = 16L * 1024L * 1024L
        const val MAX_DIAGNOSTIC_SAMPLES = 5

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
    }
}
