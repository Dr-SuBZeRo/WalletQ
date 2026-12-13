package com.walletq.core.backup

import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.PlannedPaymentEntity
import com.walletq.core.database.entity.PlannedPaymentOccurrenceEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.SavingsGoalEntity
import com.walletq.core.database.entity.SavingsGoalEntryEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.entity.TransactionTagCrossRef
import com.walletq.core.database.entity.TransactionTagEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.model.AccountReconciliationEngine
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEngine
import com.walletq.core.model.ReconciliationStatus
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionType
import java.math.BigDecimal

data class ValidatedProfilePayload(
    val exportedAtEpochMs: Long,
    val profile: ProfileEntity,
    val currencies: List<CurrencyEntity>,
    val exchangeRates: List<ExchangeRateEntity>,
    val systemCategories: List<CategoryEntity>,
    val customCategoriesOrdered: List<CategoryEntity>,
    val accounts: List<AccountEntity>,
    val transactionsOrdered: List<TransactionEntity>,
    val ledgerEntries: List<LedgerEntryEntity>,
    val budgets: List<BudgetEntity>,
    val budgetCategoryAllocations: List<BudgetCategoryAllocationEntity>,
    val tags: List<TransactionTagEntity> = emptyList(),
    val tagCrossRefs: List<TransactionTagCrossRef> = emptyList(),
    val plannedPayments: List<PlannedPaymentEntity> = emptyList(),
    val plannedPaymentOccurrences: List<PlannedPaymentOccurrenceEntity> = emptyList(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val savingsGoalEntries: List<SavingsGoalEntryEntity> = emptyList()
)

/**
 * Pure Kotlin validator for single-profile backup payloads (`profile_backup_v1.json`).
 * Enforces schema/format bounds, ownership isolation, topological category/transaction ordering,
 * LedgerEngine transaction rules, bidirectional reversal chains, and AccountReconciliationEngine balance invariants.
 */
object ProfileBackupValidator {

    fun validatePayload(payload: ProfileBackupPayload): ValidatedProfilePayload {
        require(payload.formatVersion == ProfileBackupPayload.FORMAT_VERSION) {
            "Unsupported profile backup format version: ${payload.formatVersion}."
        }
        require(BackupCryptoEngine.isSupportedSchemaVersion(payload.schemaVersion)) {
            "Unsupported Room schema version: ${payload.schemaVersion} (supported ${BackupCryptoEngine.MIN_SUPPORTED_SCHEMA_VERSION}..${BackupCryptoEngine.SCHEMA_VERSION})."
        }
        require(payload.exportedAtEpochMs > 0L) {
            "Invalid backup export timestamp."
        }

        validateCollectionSizes(payload)

        val profile = payload.profile.toEntity()
        require(profile.id.isNotBlank() && profile.name.isNotBlank()) {
            "Profile ID and name must not be blank."
        }
        require(profile.name.length <= ProfileBackupPayload.MAX_FIELD_LENGTH) {
            "Profile name exceeds maximum allowed length."
        }
        requireSupportedCurrency(profile.defaultCurrencyCode, "profile defaultCurrencyCode")

        val currencies = payload.currencies.map { it.toEntity() }
        val currencyByCode = linkedMapOf<String, CurrencyEntity>()
        for (currency in currencies) {
            require(currencyByCode.put(currency.code, currency) == null) {
                "Duplicate currency code '${currency.code}' in backup."
            }
            val supported = requireSupportedCurrency(currency.code, "currencies")
            require(currency.decimalPlaces == supported.decimalPlaces) {
                "Currency '${currency.code}' decimalPlaces (${currency.decimalPlaces}) does not match supported precision (${supported.decimalPlaces})."
            }
        }
        require(currencyByCode.containsKey(profile.defaultCurrencyCode)) {
            "Profile default currency '${profile.defaultCurrencyCode}' is missing from exported currencies."
        }

        val exchangeRates = payload.exchangeRates.map { it.toEntity() }
        val rateIds = mutableSetOf<String>()
        for (rate in exchangeRates) {
            require(rate.id.isNotBlank() && rateIds.add(rate.id)) {
                "Duplicate or blank exchange rate ID '${rate.id}'."
            }
            requireSupportedCurrency(rate.baseCurrencyCode, "exchangeRates.baseCurrencyCode")
            requireSupportedCurrency(rate.targetCurrencyCode, "exchangeRates.targetCurrencyCode")
            require(rate.baseCurrencyCode != rate.targetCurrencyCode) {
                "Exchange rate '${rate.id}' cannot have identical base and target currency '${rate.baseCurrencyCode}'."
            }
            val parsedRate = rate.rate.toBigDecimalOrNull()
                ?: throw IllegalArgumentException("Exchange rate '${rate.id}' has invalid decimal value '${rate.rate}'.")
            require(parsedRate > BigDecimal.ZERO) {
                "Exchange rate '${rate.id}' must be strictly positive."
            }
        }

        val allCategories = payload.categories.map { it.toEntity() }
        val categoryById = linkedMapOf<String, CategoryEntity>()
        for (cat in allCategories) {
            require(cat.id.isNotBlank() && cat.name.isNotBlank()) {
                "Category ID and name must not be blank."
            }
            require(categoryById.put(cat.id, cat) == null) {
                "Duplicate category ID '${cat.id}' in backup."
            }
            if (cat.isSystemCategory) {
                require(cat.profileId == null) {
                    "System category '${cat.id}' must not have a profileId."
                }
            } else {
                require(cat.profileId == profile.id) {
                    "Custom category '${cat.id}' belongs to profile '${cat.profileId}', expected '${profile.id}'."
                }
            }
        }
        for (cat in allCategories) {
            val parentId = cat.parentCategoryId ?: continue
            val parent = categoryById[parentId]
                ?: throw IllegalArgumentException("Category '${cat.id}' references missing parent category '$parentId'.")
            require(parent.transactionType == cat.transactionType) {
                "Category '${cat.id}' transactionType (${cat.transactionType}) does not match parent '${parent.id}' (${parent.transactionType})."
            }
        }
        val systemCategories = allCategories.filter { it.isSystemCategory }
        val customCategoriesOrdered = orderCategoriesParentsFirst(allCategories.filter { !it.isSystemCategory })

        val accounts = payload.accounts.map { it.toEntity() }
        val accountById = linkedMapOf<String, AccountEntity>()
        for (account in accounts) {
            require(account.id.isNotBlank() && account.name.isNotBlank()) {
                "Account ID and name must not be blank."
            }
            require(accountById.put(account.id, account) == null) {
                "Duplicate account ID '${account.id}' in backup."
            }
            require(account.profileId == profile.id) {
                "Account '${account.id}' belongs to profile '${account.profileId}', expected '${profile.id}'."
            }
            requireSupportedCurrency(account.currencyCode, "accounts.currencyCode")
            require(currencyByCode.containsKey(account.currencyCode)) {
                "Account '${account.id}' currency '${account.currencyCode}' is missing from exported currencies."
            }
        }

        val transactions = payload.transactions.map { it.toEntity() }
        val txById = linkedMapOf<String, TransactionEntity>()
        for (tx in transactions) {
            require(tx.id.isNotBlank()) { "Transaction ID must not be blank." }
            require(txById.put(tx.id, tx) == null) {
                "Duplicate transaction ID '${tx.id}' in backup."
            }
            require(tx.profileId == profile.id) {
                "Transaction '${tx.id}' belongs to profile '${tx.profileId}', expected '${profile.id}'."
            }
            require(accountById.containsKey(tx.sourceAccountId)) {
                "Transaction '${tx.id}' references unknown or cross-profile source account '${tx.sourceAccountId}'."
            }
            if (tx.transactionType == TransactionType.TRANSFER) {
                val destId = tx.destinationAccountId
                    ?: throw IllegalArgumentException("Transfer transaction '${tx.id}' is missing destinationAccountId.")
                require(accountById.containsKey(destId)) {
                    "Transfer transaction '${tx.id}' references unknown or cross-profile destination account '$destId'."
                }
                require(tx.destinationAmountMinorUnits != null && tx.destinationAmountMinorUnits > 0L) {
                    "Transfer transaction '${tx.id}' must have positive destinationAmountMinorUnits."
                }
                require(tx.destinationCurrencyCode != null) {
                    "Transfer transaction '${tx.id}' must have destinationCurrencyCode."
                }
                require(currencyByCode.containsKey(tx.destinationCurrencyCode)) {
                    "Transfer destination currency '${tx.destinationCurrencyCode}' is missing from exported currencies."
                }
            } else {
                require(tx.destinationAccountId == null) {
                    "Non-transfer transaction '${tx.id}' must not have destinationAccountId."
                }
                val catId = tx.categoryId
                if (catId != null) {
                    val cat = categoryById[catId]
                        ?: throw IllegalArgumentException("Transaction '${tx.id}' references missing category '$catId'.")
                    require(cat.transactionType == tx.transactionType) {
                        "Transaction '${tx.id}' type (${tx.transactionType}) does not match category '$catId' (${cat.transactionType})."
                    }
                }
            }
            require(currencyByCode.containsKey(tx.currencyCode)) {
                "Transaction '${tx.id}' currency '${tx.currencyCode}' is missing from exported currencies."
            }
        }

        // Validate domain LedgerEngine rules + bidirectional reversal chains
        val domainAccounts = accounts.associate { it.id to it.toDomain() }
        val domainTransactions = transactions.map { it.toDomain() }
        for (domainTx in domainTransactions) {
            LedgerEngine.validateTransaction(domainTx, domainAccounts)
        }
        validateReversalChains(txById)
        val transactionsOrdered = orderTransactionsOriginalsFirst(transactions)

        val ledgerEntries = payload.ledgerEntries.map { it.toEntity() }
        val entryIds = mutableSetOf<String>()
        for (entry in ledgerEntries) {
            require(entry.id.isNotBlank() && entryIds.add(entry.id)) {
                "Duplicate or blank ledger entry ID '${entry.id}'."
            }
            require(txById.containsKey(entry.transactionId)) {
                "Ledger entry '${entry.id}' references missing transaction '${entry.transactionId}'."
            }
            val account = accountById[entry.accountId]
                ?: throw IllegalArgumentException(
                    "Ledger entry '${entry.id}' references unknown or cross-profile account '${entry.accountId}'."
                )
            require(entry.currencyCode == account.currencyCode) {
                "Ledger entry '${entry.id}' currency '${entry.currencyCode}' does not match account '${account.id}' currency '${account.currencyCode}'."
            }
        }

        // Verify AccountReconciliationEngine invariants on every imported account
        val domainEntriesByAccount = ledgerEntries.map { it.toDomain() }.groupBy { it.accountId }
        for ((accountId, domainAccount) in domainAccounts) {
            val txsForAccount = domainTransactions.filter {
                it.accountId == accountId || it.transferDetails?.destinationAccountId == accountId
            }
            val entriesForAccount = domainEntriesByAccount[accountId].orEmpty()
            val report = AccountReconciliationEngine.reconcile(
                account = domainAccount,
                transactionsForAccount = txsForAccount,
                ledgerEntriesForAccount = entriesForAccount
            )
            require(report.status == ReconciliationStatus.BALANCED) {
                val reasons = report.discrepancies.joinToString("; ") { it.message }
                "Account '${domainAccount.name}' ($accountId) failed financial reconciliation: $reasons"
            }
        }

        // Validate budgets and category allocations
        val budgets = payload.budgets.map { it.toEntity() }
        val budgetById = linkedMapOf<String, BudgetEntity>()
        for (budget in budgets) {
            require(budget.id.isNotBlank() && budget.name.isNotBlank()) {
                "Budget ID and name must not be blank."
            }
            require(budgetById.put(budget.id, budget) == null) {
                "Duplicate budget ID '${budget.id}' in backup."
            }
            require(budget.profileId == profile.id) {
                "Budget '${budget.id}' belongs to profile '${budget.profileId}', expected '${profile.id}'."
            }
            require(budget.allocatedAmountMinorUnits > 0L) {
                "Budget '${budget.id}' allocatedAmountMinorUnits must be positive."
            }
            require(budget.startDateEpochMs <= budget.endDateEpochMs) {
                "Budget '${budget.id}' startDateEpochMs exceeds endDateEpochMs."
            }
            requireSupportedCurrency(budget.currencyCode, "budgets.currencyCode")
            require(currencyByCode.containsKey(budget.currencyCode)) {
                "Budget '${budget.id}' currency '${budget.currencyCode}' is missing from exported currencies."
            }
        }

        val allocations = payload.budgetCategoryAllocations.map { it.toEntity() }
        val allocationIds = mutableSetOf<String>()
        val budgetCategoryPairs = mutableSetOf<Pair<String, String>>()
        for (alloc in allocations) {
            require(alloc.id.isNotBlank() && allocationIds.add(alloc.id)) {
                "Duplicate or blank budget allocation ID '${alloc.id}'."
            }
            require(budgetById.containsKey(alloc.budgetId)) {
                "Budget allocation '${alloc.id}' references missing budget '${alloc.budgetId}'."
            }
            val category = categoryById[alloc.categoryId]
                ?: throw IllegalArgumentException("Budget allocation '${alloc.id}' references missing category '${alloc.categoryId}'.")
            require(category.isSystemCategory || category.profileId == profile.id) {
                "Budget allocation '${alloc.id}' references category '${alloc.categoryId}' not accessible to profile '${profile.id}'."
            }
            require(alloc.allocatedAmountMinorUnits > 0L) {
                "Budget allocation '${alloc.id}' allocatedAmountMinorUnits must be positive."
            }
            require(budgetCategoryPairs.add(alloc.budgetId to alloc.categoryId)) {
                "Duplicate allocation for budget '${alloc.budgetId}' and category '${alloc.categoryId}'."
            }
        }

        val tags = payload.tags.map { it.toEntity() }
        val tagById = linkedMapOf<String, TransactionTagEntity>()
        val normalizedTagNames = mutableSetOf<String>()
        for (tag in tags) {
            require(tag.id.isNotBlank() && tagById.put(tag.id, tag) == null) {
                "Duplicate or blank tag ID '${tag.id}'."
            }
            require(tag.profileId == profile.id) {
                "Tag '${tag.id}' belongs to profile '${tag.profileId}' instead of '${profile.id}'."
            }
            val cleanName = TransactionTag.cleanDisplayName(tag.name)
            require(cleanName.isNotEmpty() && cleanName.length <= ProfileBackupPayload.MAX_FIELD_LENGTH) {
                "Tag '${tag.id}' has an invalid name."
            }
            val expectedNormalized = TransactionTag.normalizeName(cleanName)
            require(tag.normalizedName == expectedNormalized) {
                "Tag '${tag.id}' normalizedName does not match '${tag.name}'."
            }
            require(normalizedTagNames.add(expectedNormalized)) {
                "Duplicate normalized tag name '${tag.normalizedName}' in profile '${profile.id}'."
            }
            require(tag.createdAtEpochMs > 0L && tag.updatedAtEpochMs >= tag.createdAtEpochMs) {
                "Tag '${tag.id}' has invalid timestamps."
            }
        }

        val tagCrossRefs = payload.transactionTagCrossRefs.map { it.toEntity() }
        val crossRefPairs = mutableSetOf<Pair<String, String>>()
        val txIdsSet = transactionsOrdered.mapTo(mutableSetOf()) { it.id }
        for (ref in tagCrossRefs) {
            require(ref.transactionId.isNotBlank() && ref.tagId.isNotBlank()) {
                "Transaction tag association contains blank IDs."
            }
            require(ref.transactionId in txIdsSet) {
                "Transaction tag association references missing transaction '${ref.transactionId}'."
            }
            require(tagById.containsKey(ref.tagId)) {
                "Transaction tag association references missing tag '${ref.tagId}'."
            }
            require(crossRefPairs.add(ref.transactionId to ref.tagId)) {
                "Duplicate transaction tag association (${ref.transactionId}, ${ref.tagId})."
            }
        }

        val plannedPayments = payload.plannedPayments.map { it.toEntity() }
        val planById = linkedMapOf<String, PlannedPaymentEntity>()
        for (plan in plannedPayments) {
            require(plan.id.isNotBlank() && planById.put(plan.id, plan) == null) {
                "Duplicate or blank planned payment ID '${plan.id}'."
            }
            require(plan.profileId == profile.id) { "Planned payment '${plan.id}' belongs to another profile." }
            require(plan.amountMinorUnits > 0L) { "Planned payment '${plan.id}' amount must be positive." }
            require(accountById.containsKey(plan.sourceAccountId)) { "Planned payment '${plan.id}' references missing source account." }
        }

        val plannedOccurrences = payload.plannedPaymentOccurrences.map { it.toEntity() }
        val occIds = mutableSetOf<String>()
        val planSeqPairs = mutableSetOf<Pair<String, Int>>()
        for (occ in plannedOccurrences) {
            require(occ.id.isNotBlank() && occIds.add(occ.id)) {
                "Duplicate or blank planned occurrence ID '${occ.id}'."
            }
            require(occ.profileId == profile.id) { "Planned occurrence '${occ.id}' belongs to another profile." }
            require(planById.containsKey(occ.plannedPaymentId)) { "Planned occurrence '${occ.id}' references missing plan." }
            require(planSeqPairs.add(occ.plannedPaymentId to occ.sequenceNumber)) {
                "Duplicate occurrence sequence (${occ.plannedPaymentId}, ${occ.sequenceNumber})."
            }
            if (occ.linkedTransactionId != null) {
                require(occ.linkedTransactionId in txIdsSet) {
                    "Planned occurrence '${occ.id}' references missing transaction '${occ.linkedTransactionId}'."
                }
            }
        }

        val savingsGoals = payload.savingsGoals.map { it.toEntity() }
        val goalById = linkedMapOf<String, SavingsGoalEntity>()
        for (goal in savingsGoals) {
            require(goal.id.isNotBlank() && goalById.put(goal.id, goal) == null) {
                "Duplicate or blank savings goal ID '${goal.id}'."
            }
            require(goal.profileId == profile.id) { "Savings goal '${goal.id}' belongs to another profile." }
            require(goal.targetAmountMinorUnits > 0L) { "Savings goal '${goal.id}' target must be positive." }
        }

        val savingsEntries = payload.savingsGoalEntries.map { it.toEntity() }
        val savingsEntryIds = mutableSetOf<String>()
        for (entry in savingsEntries) {
            require(entry.id.isNotBlank() && savingsEntryIds.add(entry.id)) {
                "Duplicate or blank savings goal entry ID '${entry.id}'."
            }
            require(entry.profileId == profile.id) { "Savings goal entry '${entry.id}' belongs to another profile." }
            require(goalById.containsKey(entry.goalId)) { "Savings goal entry '${entry.id}' references missing goal." }
            require(entry.amountMinorUnits > 0L) { "Savings goal entry '${entry.id}' amount must be positive." }
        }

        return ValidatedProfilePayload(
            exportedAtEpochMs = payload.exportedAtEpochMs,
            profile = profile,
            currencies = currencies,
            exchangeRates = exchangeRates,
            systemCategories = systemCategories,
            customCategoriesOrdered = customCategoriesOrdered,
            accounts = accounts,
            transactionsOrdered = transactionsOrdered,
            ledgerEntries = ledgerEntries,
            budgets = budgets,
            budgetCategoryAllocations = allocations,
            tags = tags,
            tagCrossRefs = tagCrossRefs,
            plannedPayments = plannedPayments,
            plannedPaymentOccurrences = plannedOccurrences,
            savingsGoals = savingsGoals,
            savingsGoalEntries = savingsEntries
        )
    }

    private fun validateCollectionSizes(payload: ProfileBackupPayload) {
        val max = ProfileBackupPayload.MAX_RECORDS_PER_COLLECTION
        require(payload.currencies.size <= max) { "Too many currency records." }
        require(payload.exchangeRates.size <= max) { "Too many exchange rate records." }
        require(payload.categories.size <= max) { "Too many category records." }
        require(payload.accounts.size <= max) { "Too many account records." }
        require(payload.transactions.size <= max) { "Too many transaction records." }
        require(payload.ledgerEntries.size <= max) { "Too many ledger entry records." }
        require(payload.budgets.size <= max) { "Too many budget records." }
        require(payload.budgetCategoryAllocations.size <= max) { "Too many budget allocation records." }
        require(payload.tags.size <= max) { "Too many tag records." }
        require(payload.transactionTagCrossRefs.size <= max) { "Too many tag association records." }
        require(payload.plannedPayments.size <= max) { "Too many planned payment records." }
        require(payload.plannedPaymentOccurrences.size <= max) { "Too many planned occurrence records." }
        require(payload.savingsGoals.size <= max) { "Too many savings goal records." }
        require(payload.savingsGoalEntries.size <= max) { "Too many savings goal entry records." }
    }

    private fun requireSupportedCurrency(code: String, context: String): Currency {
        return Currency.SUPPORTED_CURRENCIES.firstOrNull { it.code == code }
            ?: throw IllegalArgumentException("Unsupported currency code '$code' in $context.")
    }

    private fun validateReversalChains(txById: Map<String, TransactionEntity>) {
        for (tx in txById.values) {
            val origId = tx.originalTransactionId
            if (origId != null) {
                val original = txById[origId]
                    ?: throw IllegalArgumentException("Transaction '${tx.id}' references missing originalTransactionId '$origId'.")
                if (original.transactionStatus == TransactionStatus.REVERSED) {
                    require(original.reversalTransactionId == tx.id || tx.transactionStatus == TransactionStatus.POSTED) {
                        "Inconsistent reversal link between '${original.id}' and '${tx.id}'."
                    }
                }
            }
            if (tx.transactionStatus == TransactionStatus.REVERSED) {
                val revId = tx.reversalTransactionId
                    ?: throw IllegalArgumentException("Reversed transaction '${tx.id}' is missing reversalTransactionId.")
                val reversal = txById[revId]
                    ?: throw IllegalArgumentException("Reversed transaction '${tx.id}' references missing reversalTransactionId '$revId'.")
                require(reversal.originalTransactionId == tx.id) {
                    "Reversal transaction '$revId' does not point back to original transaction '${tx.id}'."
                }
                require(reversal.transactionStatus == TransactionStatus.POSTED) {
                    "Reversal transaction '$revId' must have POSTED status (found ${reversal.transactionStatus})."
                }
            }
        }
    }

    internal fun orderCategoriesParentsFirst(categories: List<CategoryEntity>): List<CategoryEntity> {
        val byId = categories.associateBy { it.id }
        val result = mutableListOf<CategoryEntity>()
        val state = mutableMapOf<String, Int>() // 0/null = unvisited, 1 = visiting, 2 = visited

        fun visit(cat: CategoryEntity) {
            when (state[cat.id]) {
                2 -> return
                1 -> throw IllegalArgumentException("Cycle detected in category hierarchy at '${cat.id}'.")
            }
            state[cat.id] = 1
            val parentId = cat.parentCategoryId
            if (parentId != null) {
                val parent = byId[parentId]
                if (parent != null) {
                    visit(parent)
                }
            }
            state[cat.id] = 2
            result.add(cat)
        }

        for (cat in categories) {
            visit(cat)
        }
        return result
    }

    internal fun orderTransactionsOriginalsFirst(transactions: List<TransactionEntity>): List<TransactionEntity> {
        val byId = transactions.associateBy { it.id }
        val result = mutableListOf<TransactionEntity>()
        val state = mutableMapOf<String, Int>()

        fun visit(tx: TransactionEntity) {
            when (state[tx.id]) {
                2 -> return
                1 -> throw IllegalArgumentException("Cycle detected in transaction originalTransactionId chain at '${tx.id}'.")
            }
            state[tx.id] = 1
            val origId = tx.originalTransactionId
            if (origId != null) {
                val orig = byId[origId]
                if (orig != null) {
                    visit(orig)
                }
            }
            state[tx.id] = 2
            result.add(tx)
        }

        for (tx in transactions) {
            visit(tx)
        }
        return result
    }
}
