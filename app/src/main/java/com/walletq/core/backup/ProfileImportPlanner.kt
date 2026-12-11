package com.walletq.core.backup

import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.model.TransactionType
import java.util.UUID

enum class CategoryMappingStatus {
    MATCHED_EXISTING,
    CREATED_ORIGINAL_ID,
    REMAPPED_NEW_ID,
    EXPLICIT_OVERRIDE,
    CONFLICT
}

data class CategoryMappingDecision(
    val sourceCategoryId: String,
    val sourceCategoryName: String,
    val transactionType: TransactionType,
    val isSystemCategory: Boolean,
    val resolvedCategoryId: String,
    val resolvedCategoryName: String,
    val status: CategoryMappingStatus,
    val note: String? = null
)

data class TargetProfileImportPlan(
    val strategy: ProfileImportStrategy,
    val targetProfile: ProfileEntity,
    val updatedTargetProfileForOverride: ProfileEntity?,
    val summary: StrategyPlanSummary,
    val ratesToInsert: List<ExchangeRateEntity>,
    val categoriesToInsert: List<CategoryEntity>,
    val accountsToInsert: List<AccountEntity>,
    val transactionsToInsert: List<TransactionEntity>,
    val ledgerEntriesToInsert: List<LedgerEntryEntity>,
    val budgetsToInsert: List<BudgetEntity>,
    val allocationsToInsert: List<BudgetCategoryAllocationEntity>,
    val recordsToReplaceCount: Int
)

internal class DiagnosticCollector(
    private val maxSamplesPerCategory: Int = SingleProfileImporter.MAX_DIAGNOSTIC_SAMPLES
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

internal object ProfileImportPlanner {
    const val CREATE_NEW_CATEGORY_SENTINEL = "__CREATE_NEW__"

    fun buildTargetPlan(
        strategy: ProfileImportStrategy,
        validated: ValidatedProfilePayload,
        baseProblems: List<String>,
        targetProfile: ProfileEntity,
        allProfilesById: Map<String, ProfileEntity>,
        existingRatesById: Map<String, ExchangeRateEntity>,
        existingCatsById: Map<String, CategoryEntity>,
        existingAccountsById: Map<String, AccountEntity>,
        existingTxsById: Map<String, TransactionEntity>,
        existingEntriesById: Map<String, LedgerEntryEntity>,
        existingBudgetsById: Map<String, BudgetEntity>,
        existingAllocsById: Map<String, BudgetCategoryAllocationEntity>,
        explicitCategoryMappings: Map<String, String> = emptyMap()
    ): TargetProfileImportPlan {
        require(strategy == ProfileImportStrategy.MERGE || strategy == ProfileImportStrategy.OVERRIDE)
        val isMerge = strategy == ProfileImportStrategy.MERGE
        val targetProfileId = targetProfile.id
        val diagnostics = DiagnosticCollector().apply { addDependencies(baseProblems) }
        val metadataDifferences = mutableListOf<String>()

        val incomingProfile = validated.profile
        if (incomingProfile.id != targetProfileId) {
            val existingOwner = allProfilesById[incomingProfile.id]
            if (existingOwner != null) {
                metadataDifferences.add(
                    "Source ID '${incomingProfile.id}' is owned by '${existingOwner.name}'; colliding IDs will be safely remapped under '${targetProfile.name}'."
                )
            }
        }

        if (isMerge) {
            if (targetProfile.name != incomingProfile.name) {
                metadataDifferences.add(
                    "Target keeps name '${targetProfile.name}' (backup name: '${incomingProfile.name}')."
                )
            }
            if (targetProfile.type != incomingProfile.type) {
                metadataDifferences.add(
                    "Target keeps type ${targetProfile.type} (backup type: ${incomingProfile.type})."
                )
            }
            if (targetProfile.defaultCurrencyCode != incomingProfile.defaultCurrencyCode) {
                metadataDifferences.add(
                    "Target keeps default currency ${targetProfile.defaultCurrencyCode} (backup: ${incomingProfile.defaultCurrencyCode})."
                )
            }
        } else {
            if (targetProfile.name != incomingProfile.name || targetProfile.type != incomingProfile.type) {
                metadataDifferences.add(
                    "Replace will update '${targetProfile.name}' (${targetProfile.type}) metadata to '${incomingProfile.name}' (${incomingProfile.type}) while keeping target ID '${targetProfileId}'."
                )
            }
        }

        val now = System.currentTimeMillis()
        val updatedTargetProfileForOverride = if (!isMerge) {
            targetProfile.copy(
                name = incomingProfile.name,
                type = incomingProfile.type,
                customTypeLabel = incomingProfile.customTypeLabel,
                description = incomingProfile.description,
                defaultCurrencyCode = incomingProfile.defaultCurrencyCode,
                updatedAtEpochMs = now
            )
        } else null

        var skippedCount = 0
        var matchedCount = 0
        var remappedCount = 0

        // 1. Exchange rates resolution
        val existingRatesByTuple = existingRatesById.values.associateBy {
            Triple(it.baseCurrencyCode, it.targetCurrencyCode, it.timestampEpochMs)
        }
        val validLocalRateIds = existingRatesById.keys.toMutableSet()
        val ratesToInsert = mutableListOf<ExchangeRateEntity>()
        for (rate in validated.exchangeRates) {
            val byId = existingRatesById[rate.id]
            val byTuple = existingRatesByTuple[Triple(rate.baseCurrencyCode, rate.targetCurrencyCode, rate.timestampEpochMs)]
            when {
                byId != null && byId == rate -> {
                    skippedCount++
                    matchedCount++
                }
                byId != null -> {
                    validLocalRateIds.remove(rate.id)
                    diagnostics.add(
                        DiagnosticCategory.RECORD_CONFLICT,
                        "Exchange rate '${rate.id}' (${rate.baseCurrencyCode}->${rate.targetCurrencyCode}) conflicts with existing rate '${byId.rate}'."
                    )
                }
                byTuple != null && byTuple.rate == rate.rate -> {
                    skippedCount++
                    matchedCount++
                }
                byTuple != null -> {
                    diagnostics.add(
                        DiagnosticCategory.RECORD_CONFLICT,
                        "Exchange rate for ${rate.baseCurrencyCode}->${rate.targetCurrencyCode} at ${rate.timestampEpochMs} conflicts with existing rate '${byTuple.rate}'."
                    )
                }
                else -> {
                    ratesToInsert.add(rate)
                    validLocalRateIds.add(rate.id)
                }
            }
        }

        // 2. Category resolution & remapping
        val categoryIdMap = linkedMapOf<String, String>()
        val categoryDecisions = mutableListOf<CategoryMappingDecision>()
        val categoriesToInsert = mutableListOf<CategoryEntity>()
        val targetAccessibleCats = existingCatsById.values.filter {
            it.isSystemCategory || it.profileId == targetProfileId
        }

        for (sysCat in validated.systemCategories) {
            val localSys = existingCatsById[sysCat.id]
            if (localSys != null && localSys.isSystemCategory && localSys.transactionType == sysCat.transactionType) {
                val targetOwnedMatch = if (isMerge) {
                    val starterMatch = existingCatsById["starter-$targetProfileId-${sysCat.id}"]
                        ?.takeIf { !it.isSystemCategory && it.profileId == targetProfileId && it.transactionType == sysCat.transactionType }
                    starterMatch ?: targetAccessibleCats.filter { candidate ->
                        !candidate.isSystemCategory &&
                            candidate.profileId == targetProfileId &&
                            candidate.transactionType == sysCat.transactionType &&
                            candidate.name.trim().equals(sysCat.name.trim(), ignoreCase = true)
                    }.singleOrNull()
                } else {
                    null
                }

                if (targetOwnedMatch != null) {
                    categoryIdMap[sysCat.id] = targetOwnedMatch.id
                    matchedCount++
                    skippedCount++
                    if (targetOwnedMatch.id != sysCat.id) remappedCount++
                    categoryDecisions.add(
                        CategoryMappingDecision(
                            sourceCategoryId = sysCat.id,
                            sourceCategoryName = sysCat.name,
                            transactionType = sysCat.transactionType,
                            isSystemCategory = true,
                            resolvedCategoryId = targetOwnedMatch.id,
                            resolvedCategoryName = targetOwnedMatch.name,
                            status = CategoryMappingStatus.MATCHED_EXISTING
                        )
                    )
                } else {
                    // Materialize legacy v7/v8 system starter category as profile-owned in v9
                    val preferredId = "starter-$targetProfileId-${sysCat.id}"
                    val colliding = existingCatsById[preferredId]
                    val resolvedId = if (colliding != null && (isMerge || colliding.profileId != targetProfileId)) {
                        UUID.randomUUID().toString()
                    } else {
                        preferredId
                    }
                    categoryIdMap[sysCat.id] = resolvedId
                    remappedCount++
                    categoriesToInsert.add(
                        sysCat.copy(
                            id = resolvedId,
                            parentCategoryId = sysCat.parentCategoryId?.let { categoryIdMap[it] ?: it },
                            profileId = targetProfileId,
                            isSystemCategory = false
                        )
                    )
                    categoryDecisions.add(
                        CategoryMappingDecision(
                            sourceCategoryId = sysCat.id,
                            sourceCategoryName = sysCat.name,
                            transactionType = sysCat.transactionType,
                            isSystemCategory = true,
                            resolvedCategoryId = resolvedId,
                            resolvedCategoryName = sysCat.name,
                            status = CategoryMappingStatus.REMAPPED_NEW_ID
                        )
                    )
                }
            } else {
                categoryIdMap[sysCat.id] = sysCat.id
                categoryDecisions.add(
                    CategoryMappingDecision(
                        sourceCategoryId = sysCat.id,
                        sourceCategoryName = sysCat.name,
                        transactionType = sysCat.transactionType,
                        isSystemCategory = true,
                        resolvedCategoryId = sysCat.id,
                        resolvedCategoryName = sysCat.name,
                        status = CategoryMappingStatus.CONFLICT,
                        note = "Missing or incompatible system category on device."
                    )
                )
            }
        }

        for (cat in validated.customCategoriesOrdered) {
            val resolvedParentId = cat.parentCategoryId?.let { categoryIdMap[it] ?: it }
            val explicitTargetId = explicitCategoryMappings[cat.id]
            if (explicitTargetId != null) {
                if (isMerge && explicitTargetId == CREATE_NEW_CATEGORY_SENTINEL) {
                    val existingById = existingCatsById[cat.id]
                    val newId = if (existingById != null) {
                        remappedCount++
                        UUID.randomUUID().toString()
                    } else {
                        cat.id
                    }
                    categoryIdMap[cat.id] = newId
                    categoriesToInsert.add(
                        cat.copy(
                            id = newId,
                            parentCategoryId = resolvedParentId,
                            profileId = targetProfileId,
                            isSystemCategory = false
                        )
                    )
                    categoryDecisions.add(
                        CategoryMappingDecision(
                            sourceCategoryId = cat.id,
                            sourceCategoryName = cat.name,
                            transactionType = cat.transactionType,
                            isSystemCategory = false,
                            resolvedCategoryId = newId,
                            resolvedCategoryName = cat.name,
                            status = if (existingById != null) CategoryMappingStatus.REMAPPED_NEW_ID else CategoryMappingStatus.CREATED_ORIGINAL_ID,
                            note = "Explicitly created as new custom category"
                        )
                    )
                    continue
                }
                val targetCat = existingCatsById[explicitTargetId]
                val validOwner = targetCat != null && !targetCat.isSystemCategory && targetCat.profileId == targetProfileId
                if (targetCat != null && validOwner && targetCat.transactionType == cat.transactionType && isMerge) {
                    categoryIdMap[cat.id] = targetCat.id
                    matchedCount++
                    skippedCount++
                    if (targetCat.id != cat.id) remappedCount++
                    categoryDecisions.add(
                        CategoryMappingDecision(
                            sourceCategoryId = cat.id,
                            sourceCategoryName = cat.name,
                            transactionType = cat.transactionType,
                            isSystemCategory = false,
                            resolvedCategoryId = targetCat.id,
                            resolvedCategoryName = targetCat.name,
                            status = CategoryMappingStatus.EXPLICIT_OVERRIDE
                        )
                    )
                } else {
                    diagnostics.add(
                        DiagnosticCategory.RECORD_CONFLICT,
                        "Explicit category mapping for '${cat.name}' (${cat.transactionType}) -> '$explicitTargetId' is incompatible or invalid."
                    )
                    categoryIdMap[cat.id] = cat.id
                    categoryDecisions.add(
                        CategoryMappingDecision(
                            sourceCategoryId = cat.id,
                            sourceCategoryName = cat.name,
                            transactionType = cat.transactionType,
                            isSystemCategory = false,
                            resolvedCategoryId = explicitTargetId,
                            resolvedCategoryName = targetCat?.name ?: explicitTargetId,
                            status = CategoryMappingStatus.CONFLICT
                        )
                    )
                }
                continue
            }

            val existingById = existingCatsById[cat.id]

            if (isMerge) {
                if (existingById != null && existingById.profileId == targetProfileId) {
                    if (existingById.transactionType != cat.transactionType) {
                        diagnostics.add(
                            DiagnosticCategory.RECORD_CONFLICT,
                            "Category '${cat.name}' (${cat.id}) has incompatible type ${cat.transactionType} vs target ${existingById.transactionType}."
                        )
                        categoryIdMap[cat.id] = cat.id
                        categoryDecisions.add(
                            CategoryMappingDecision(
                                cat.id, cat.name, cat.transactionType, false,
                                existingById.id, existingById.name, CategoryMappingStatus.CONFLICT
                            )
                        )
                    } else {
                        categoryIdMap[cat.id] = existingById.id
                        matchedCount++
                        skippedCount++
                        categoryDecisions.add(
                            CategoryMappingDecision(
                                cat.id, cat.name, cat.transactionType, false,
                                existingById.id, existingById.name, CategoryMappingStatus.MATCHED_EXISTING
                            )
                        )
                    }
                } else {
                    // Check compatible same-name + same-type custom categories in target profile (narrowing by parent if needed)
                    val allNameMatches = targetAccessibleCats.filter { candidate ->
                        !candidate.isSystemCategory &&
                            candidate.profileId == targetProfileId &&
                            candidate.transactionType == cat.transactionType &&
                            candidate.name.trim().equals(cat.name.trim(), ignoreCase = true)
                    }
                    val hierarchyMatches = if (allNameMatches.size > 1 && resolvedParentId != null) {
                        allNameMatches.filter { it.parentCategoryId == resolvedParentId }
                    } else {
                        emptyList()
                    }
                    val nameMatches = if (hierarchyMatches.size == 1) hierarchyMatches else allNameMatches
                    when {
                        nameMatches.size == 1 -> {
                            val matched = nameMatches.single()
                            categoryIdMap[cat.id] = matched.id
                            matchedCount++
                            skippedCount++
                            if (matched.id != cat.id) remappedCount++
                            categoryDecisions.add(
                                CategoryMappingDecision(
                                    cat.id, cat.name, cat.transactionType, false,
                                    matched.id, matched.name, CategoryMappingStatus.MATCHED_EXISTING
                                )
                            )
                        }
                        nameMatches.size > 1 -> {
                            diagnostics.add(
                                DiagnosticCategory.RECORD_CONFLICT,
                                "Multiple existing categories in target match '${cat.name}' (${cat.transactionType}). Choose an explicit category mapping."
                            )
                            categoryIdMap[cat.id] = cat.id
                            categoryDecisions.add(
                                CategoryMappingDecision(
                                    cat.id, cat.name, cat.transactionType, false,
                                    cat.id, cat.name, CategoryMappingStatus.CONFLICT,
                                    "Ambiguous same-name category"
                                )
                            )
                        }
                        existingById != null -> {
                            // Collides with another profile or system category -> remap to new UUID
                            val newId = UUID.randomUUID().toString()
                            categoryIdMap[cat.id] = newId
                            remappedCount++
                            categoriesToInsert.add(
                                cat.copy(id = newId, parentCategoryId = resolvedParentId, profileId = targetProfileId)
                            )
                            categoryDecisions.add(
                                CategoryMappingDecision(
                                    cat.id, cat.name, cat.transactionType, false,
                                    newId, cat.name, CategoryMappingStatus.REMAPPED_NEW_ID
                                )
                            )
                        }
                        else -> {
                            categoryIdMap[cat.id] = cat.id
                            categoriesToInsert.add(
                                cat.copy(parentCategoryId = resolvedParentId, profileId = targetProfileId)
                            )
                            categoryDecisions.add(
                                CategoryMappingDecision(
                                    cat.id, cat.name, cat.transactionType, false,
                                    cat.id, cat.name, CategoryMappingStatus.CREATED_ORIGINAL_ID
                                )
                            )
                        }
                    }
                }
            } else {
                // OVERRIDE: target's old custom categories are deleted before insertion
                val collidesWithOther = existingById != null &&
                    (existingById.isSystemCategory || existingById.profileId != targetProfileId)
                val targetCatId = if (collidesWithOther) {
                    remappedCount++
                    UUID.randomUUID().toString()
                } else {
                    cat.id
                }
                categoryIdMap[cat.id] = targetCatId
                categoriesToInsert.add(
                    cat.copy(id = targetCatId, parentCategoryId = resolvedParentId, profileId = targetProfileId)
                )
                categoryDecisions.add(
                    CategoryMappingDecision(
                        cat.id, cat.name, cat.transactionType, false,
                        targetCatId, cat.name,
                        if (collidesWithOther) CategoryMappingStatus.REMAPPED_NEW_ID else CategoryMappingStatus.CREATED_ORIGINAL_ID
                    )
                )
            }
        }

        // 3. Account ID remapping
        val accountIdMap = linkedMapOf<String, String>()
        val accountsToInsert = mutableListOf<AccountEntity>()
        for (account in validated.accounts) {
            val existing = existingAccountsById[account.id]
            if (isMerge) {
                when {
                    existing == null -> {
                        accountIdMap[account.id] = account.id
                        accountsToInsert.add(account.copy(profileId = targetProfileId))
                    }
                    existing.profileId == targetProfileId -> {
                        accountIdMap[account.id] = account.id
                        if (SingleProfileImporter.accountsEqualForMerge(existing, account.copy(profileId = targetProfileId))) {
                            matchedCount++
                            skippedCount++
                        } else {
                            diagnostics.add(
                                DiagnosticCategory.RECORD_CONFLICT,
                                "Account '${account.name}' (${account.id}) has conflicting immutable or metadata fields in target profile."
                            )
                        }
                    }
                    else -> {
                        val newAccId = UUID.randomUUID().toString()
                        accountIdMap[account.id] = newAccId
                        remappedCount++
                        accountsToInsert.add(account.copy(id = newAccId, profileId = targetProfileId))
                    }
                }
            } else {
                val collidesWithOther = existing != null && existing.profileId != targetProfileId
                val resolvedId = if (collidesWithOther) {
                    remappedCount++
                    UUID.randomUUID().toString()
                } else {
                    account.id
                }
                accountIdMap[account.id] = resolvedId
                accountsToInsert.add(account.copy(id = resolvedId, profileId = targetProfileId))
            }
        }

        // 4. Transaction ID remapping (first pass: determine new vs reused IDs)
        val txIdMap = linkedMapOf<String, String>()
        val txSkipSet = mutableSetOf<String>()
        for (tx in validated.transactionsOrdered) {
            val existing = existingTxsById[tx.id]
            if (isMerge) {
                when {
                    existing == null -> txIdMap[tx.id] = tx.id
                    existing.profileId == targetProfileId -> txIdMap[tx.id] = tx.id
                    else -> {
                        txIdMap[tx.id] = UUID.randomUUID().toString()
                        remappedCount++
                    }
                }
            } else {
                val collidesWithOther = existing != null && existing.profileId != targetProfileId
                if (collidesWithOther) {
                    txIdMap[tx.id] = UUID.randomUUID().toString()
                    remappedCount++
                } else {
                    txIdMap[tx.id] = tx.id
                }
            }
        }

        val transactionsToInsert = mutableListOf<TransactionEntity>()
        for (tx in validated.transactionsOrdered) {
            val resolvedTxId = requireNotNull(txIdMap[tx.id])
            val remappedTx = tx.copy(
                id = resolvedTxId,
                sourceAccountId = requireNotNull(accountIdMap[tx.sourceAccountId]),
                destinationAccountId = tx.destinationAccountId?.let { requireNotNull(accountIdMap[it]) },
                categoryId = tx.categoryId?.let { categoryIdMap[it] ?: it },
                profileId = targetProfileId,
                originalTransactionId = tx.originalTransactionId?.let { txIdMap[it] ?: it },
                reversalTransactionId = tx.reversalTransactionId?.let { txIdMap[it] ?: it },
                exchangeRateReferenceId = tx.exchangeRateReferenceId?.takeIf { it in validLocalRateIds }
            )
            if (isMerge) {
                val existing = existingTxsById[resolvedTxId]
                when {
                    existing == null -> transactionsToInsert.add(remappedTx)
                    existing.profileId == targetProfileId && existing == remappedTx -> {
                        matchedCount++
                        skippedCount++
                        txSkipSet.add(tx.id)
                    }
                    existing.profileId == targetProfileId -> {
                        diagnostics.add(
                            DiagnosticCategory.RECORD_CONFLICT,
                            "Transaction '${tx.description}' (${tx.id}) conflicts with an existing transaction in target profile."
                        )
                    }
                    else -> transactionsToInsert.add(remappedTx)
                }
            } else {
                transactionsToInsert.add(remappedTx)
            }
        }

        // 5. LedgerEntry ID remapping (ownership inferred through accountId & transactionId)
        val ledgerEntriesToInsert = mutableListOf<LedgerEntryEntity>()
        for (entry in validated.ledgerEntries) {
            val remappedAccountId = requireNotNull(accountIdMap[entry.accountId])
            val remappedTxId = requireNotNull(txIdMap[entry.transactionId])
            val existing = existingEntriesById[entry.id]
            val existingOwnerProfileId = existing?.let { existingAccountsById[it.accountId]?.profileId }

            if (isMerge) {
                when {
                    existing == null -> {
                        ledgerEntriesToInsert.add(
                            entry.copy(transactionId = remappedTxId, accountId = remappedAccountId)
                        )
                    }
                    existingOwnerProfileId == targetProfileId -> {
                        val normalized = entry.copy(transactionId = remappedTxId, accountId = remappedAccountId)
                        if (existing == normalized) {
                            matchedCount++
                            skippedCount++
                        } else {
                            diagnostics.add(
                                DiagnosticCategory.RECORD_CONFLICT,
                                "Ledger entry '${entry.id}' conflicts with an existing entry in target profile."
                            )
                        }
                    }
                    else -> {
                        remappedCount++
                        ledgerEntriesToInsert.add(
                            entry.copy(
                                id = UUID.randomUUID().toString(),
                                transactionId = remappedTxId,
                                accountId = remappedAccountId
                            )
                        )
                    }
                }
            } else {
                val collidesWithOther = existing != null && existingOwnerProfileId != targetProfileId
                val resolvedEntryId = if (collidesWithOther) {
                    remappedCount++
                    UUID.randomUUID().toString()
                } else {
                    entry.id
                }
                ledgerEntriesToInsert.add(
                    entry.copy(
                        id = resolvedEntryId,
                        transactionId = remappedTxId,
                        accountId = remappedAccountId
                    )
                )
            }
        }

        // 6. Budget & Allocation ID remapping (respecting unique(budgetId, categoryId))
        val budgetIdMap = linkedMapOf<String, String>()
        val budgetsToInsert = mutableListOf<BudgetEntity>()
        for (budget in validated.budgets) {
            val existing = existingBudgetsById[budget.id]
            if (isMerge) {
                when {
                    existing == null -> {
                        budgetIdMap[budget.id] = budget.id
                        budgetsToInsert.add(budget.copy(profileId = targetProfileId))
                    }
                    existing.profileId == targetProfileId -> {
                        budgetIdMap[budget.id] = budget.id
                        if (existing == budget.copy(profileId = targetProfileId)) {
                            matchedCount++
                            skippedCount++
                        } else {
                            diagnostics.add(
                                DiagnosticCategory.RECORD_CONFLICT,
                                "Budget '${budget.name}' (${budget.id}) has conflicting fields in target profile."
                            )
                        }
                    }
                    else -> {
                        val newBudgetId = UUID.randomUUID().toString()
                        budgetIdMap[budget.id] = newBudgetId
                        remappedCount++
                        budgetsToInsert.add(budget.copy(id = newBudgetId, profileId = targetProfileId))
                    }
                }
            } else {
                val collidesWithOther = existing != null && existing.profileId != targetProfileId
                val resolvedId = if (collidesWithOther) {
                    remappedCount++
                    UUID.randomUUID().toString()
                } else {
                    budget.id
                }
                budgetIdMap[budget.id] = resolvedId
                budgetsToInsert.add(budget.copy(id = resolvedId, profileId = targetProfileId))
            }
        }

        val existingAllocsByPair = existingAllocsById.values.associateBy { it.budgetId to it.categoryId }
        val seenIncomingPairs = mutableSetOf<Pair<String, String>>()
        val allocationsToInsert = mutableListOf<BudgetCategoryAllocationEntity>()

        for (alloc in validated.budgetCategoryAllocations) {
            val remappedBudgetId = requireNotNull(budgetIdMap[alloc.budgetId])
            val remappedCategoryId = categoryIdMap[alloc.categoryId] ?: alloc.categoryId
            val pair = remappedBudgetId to remappedCategoryId

            if (!seenIncomingPairs.add(pair)) {
                diagnostics.add(
                    DiagnosticCategory.RECORD_CONFLICT,
                    "Duplicate budget category allocation for budget '$remappedBudgetId' and category '$remappedCategoryId' after category mapping."
                )
                continue
            }

            val existingById = existingAllocsById[alloc.id]
            val existingOwnerProfileId = existingById?.let { existingBudgetsById[it.budgetId]?.profileId }

            if (isMerge) {
                val existingByPair = existingAllocsByPair[pair]
                if (existingByPair != null) {
                    if (existingByPair.allocatedAmountMinorUnits == alloc.allocatedAmountMinorUnits) {
                        matchedCount++
                        skippedCount++
                    } else {
                        diagnostics.add(
                            DiagnosticCategory.RECORD_CONFLICT,
                            "Budget '$remappedBudgetId' already allocates ${existingByPair.allocatedAmountMinorUnits} to category '$remappedCategoryId' (incoming: ${alloc.allocatedAmountMinorUnits})."
                        )
                    }
                } else if (existingById != null && existingOwnerProfileId == targetProfileId) {
                    val normalized = alloc.copy(budgetId = remappedBudgetId, categoryId = remappedCategoryId)
                    if (existingById == normalized) {
                        matchedCount++
                        skippedCount++
                    } else {
                        diagnostics.add(
                            DiagnosticCategory.RECORD_CONFLICT,
                            "Budget allocation '${alloc.id}' conflicts with an existing allocation in target profile."
                        )
                    }
                } else {
                    val resolvedAllocId = if (existingById != null) {
                        remappedCount++
                        UUID.randomUUID().toString()
                    } else {
                        alloc.id
                    }
                    allocationsToInsert.add(
                        alloc.copy(
                            id = resolvedAllocId,
                            budgetId = remappedBudgetId,
                            categoryId = remappedCategoryId
                        )
                    )
                }
            } else {
                val collidesWithOther = existingById != null && existingOwnerProfileId != targetProfileId
                val resolvedAllocId = if (collidesWithOther) {
                    remappedCount++
                    UUID.randomUUID().toString()
                } else {
                    alloc.id
                }
                allocationsToInsert.add(
                    alloc.copy(
                        id = resolvedAllocId,
                        budgetId = remappedBudgetId,
                        categoryId = remappedCategoryId
                    )
                )
            }
        }

        val targetAccountIds = existingAccountsById.values.filter { it.profileId == targetProfileId }.mapTo(mutableSetOf()) { it.id }
        val targetBudgetIds = existingBudgetsById.values.filter { it.profileId == targetProfileId }.mapTo(mutableSetOf()) { it.id }
        val replaceCount = if (isMerge) 0 else {
            existingCatsById.values.count { it.profileId == targetProfileId && !it.isSystemCategory } +
                targetAccountIds.size +
                existingTxsById.values.count { it.profileId == targetProfileId } +
                existingEntriesById.values.count { it.accountId in targetAccountIds } +
                targetBudgetIds.size +
                existingAllocsById.values.count { it.budgetId in targetBudgetIds }
        }

        val insertCount = ratesToInsert.size +
            categoriesToInsert.size +
            accountsToInsert.size +
            transactionsToInsert.size +
            ledgerEntriesToInsert.size +
            budgetsToInsert.size +
            allocationsToInsert.size

        val summaries = diagnostics.summaries()
        val summary = StrategyPlanSummary(
            strategy = strategy,
            canConfirm = diagnostics.isEmpty(),
            recordsToInsert = insertCount,
            recordsToSkip = skippedCount,
            recordsToReplace = replaceCount,
            newIdsToGenerate = remappedCount,
            conflicts = diagnostics.conciseMessages(),
            metadataDifferences = metadataDifferences,
            blockingCategories = summaries,
            matchedCount = matchedCount,
            remappedCount = remappedCount,
            categoryDecisions = categoryDecisions,
            sourceProfileName = incomingProfile.name,
            sourceProfileType = incomingProfile.type.name,
            targetProfileName = targetProfile.name,
            targetProfileType = targetProfile.type.name
        )

        return TargetProfileImportPlan(
            strategy = strategy,
            targetProfile = targetProfile,
            updatedTargetProfileForOverride = updatedTargetProfileForOverride,
            summary = summary,
            ratesToInsert = ratesToInsert,
            categoriesToInsert = categoriesToInsert,
            accountsToInsert = accountsToInsert,
            transactionsToInsert = transactionsToInsert,
            ledgerEntriesToInsert = ledgerEntriesToInsert,
            budgetsToInsert = budgetsToInsert,
            allocationsToInsert = allocationsToInsert,
            recordsToReplaceCount = replaceCount
        )
    }
}
