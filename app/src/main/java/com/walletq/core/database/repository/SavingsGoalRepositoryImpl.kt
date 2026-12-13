package com.walletq.core.database.repository

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.SavingsGoalDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.SavingsGoalEntity
import com.walletq.core.database.entity.SavingsGoalEntryEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.mapper.toEntity
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEngine
import com.walletq.core.model.Money
import com.walletq.core.model.SavingsGoal
import com.walletq.core.model.SavingsGoalEngine
import com.walletq.core.model.SavingsGoalEntry
import com.walletq.core.model.SavingsGoalEntryType
import com.walletq.core.model.SavingsGoalStatus
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.TransferDetails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SavingsGoalRepositoryImpl @Inject constructor(
    private val savingsGoalDao: SavingsGoalDao,
    private val profileDao: ProfileDao,
    private val currencyDao: CurrencyDao,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
    private val ledgerDao: LedgerDao,
    private val transactionRunner: TransactionRunner
) : SavingsGoalRepository {

    override fun observeGoalsForProfile(profileId: String): Flow<List<SavingsGoal>> =
        savingsGoalDao.observeGoalsForProfile(profileId).map { list -> list.map { it.toDomain() } }

    override fun observeEntriesForGoal(goalId: String): Flow<List<SavingsGoalEntry>> =
        savingsGoalDao.observeEntriesForGoal(goalId).map { list -> list.map { it.toDomain() } }

    override fun observeEntriesForProfile(profileId: String): Flow<List<SavingsGoalEntry>> =
        savingsGoalDao.observeEntriesForProfile(profileId).map { list -> list.map { it.toDomain() } }

    override suspend fun createGoal(
        profileId: String,
        name: String,
        targetAmountMinorUnits: Long,
        currencyCode: String,
        targetLocalDate: LocalDate?,
        description: String?,
        linkedAccountId: String?
    ): Result<SavingsGoal> = runCatching {
        transactionRunner {
            profileDao.getById(profileId)
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")
            val cleanName = name.trim()
            require(cleanName.isNotEmpty()) { "Goal name cannot be blank." }
            require(targetAmountMinorUnits > 0L) { "Target amount must be positive." }
            val normalizedCurrency = currencyCode.trim().uppercase()
            currencyDao.getByCode(normalizedCurrency)
                ?: throw IllegalArgumentException("Currency '$normalizedCurrency' is not supported.")

            if (linkedAccountId != null) {
                val account = accountDao.getById(linkedAccountId)?.toDomain()
                    ?: throw IllegalArgumentException("Linked account '$linkedAccountId' does not exist.")
                require(account.profileId == profileId) { "Linked account belongs to another profile." }
                require(!account.isArchived) { "Linked account '${account.name}' is archived." }
                require(account.currency.code == normalizedCurrency) {
                    "Linked account currency (${account.currency.code}) must match goal currency ($normalizedCurrency)."
                }
            }

            val now = System.currentTimeMillis()
            val entity = SavingsGoalEntity(
                id = UUID.randomUUID().toString(),
                profileId = profileId,
                name = cleanName,
                targetAmountMinorUnits = targetAmountMinorUnits,
                currencyCode = normalizedCurrency,
                targetLocalDate = targetLocalDate?.toString(),
                description = description?.trim()?.ifEmpty { null },
                linkedAccountId = linkedAccountId,
                status = SavingsGoalStatus.ACTIVE,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            savingsGoalDao.insertGoal(entity)
            entity.toDomain()
        }
    }

    override suspend fun updateGoal(
        goalId: String,
        profileId: String,
        name: String,
        targetAmountMinorUnits: Long,
        targetLocalDate: LocalDate?,
        description: String?,
        linkedAccountId: String?
    ): Result<SavingsGoal> = runCatching {
        transactionRunner {
            val existing = savingsGoalDao.getGoalById(goalId)
                ?: throw IllegalArgumentException("Savings goal '$goalId' does not exist.")
            require(existing.profileId == profileId) { "Cannot edit goal belonging to another profile." }

            val cleanName = name.trim()
            require(cleanName.isNotEmpty()) { "Goal name cannot be blank." }
            require(targetAmountMinorUnits > 0L) { "Target amount must be positive." }

            if (linkedAccountId != null) {
                val account = accountDao.getById(linkedAccountId)?.toDomain()
                    ?: throw IllegalArgumentException("Linked account '$linkedAccountId' does not exist.")
                require(account.profileId == profileId) { "Linked account belongs to another profile." }
                require(account.currency.code == existing.currencyCode) {
                    "Linked account currency (${account.currency.code}) must match goal currency (${existing.currencyCode})."
                }
            }

            val updatedPreStatus = existing.copy(
                name = cleanName,
                targetAmountMinorUnits = targetAmountMinorUnits,
                targetLocalDate = targetLocalDate?.toString(),
                description = description?.trim()?.ifEmpty { null },
                linkedAccountId = linkedAccountId,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            val entries = savingsGoalDao.getEntriesForGoalOnce(goalId).map { it.toDomain() }
            val progress = SavingsGoalEngine.calculateProgress(updatedPreStatus.toDomain(), entries)
            val resolvedStatus = SavingsGoalEngine.resolveStatusAfterBalanceChange(
                currentStatus = updatedPreStatus.status,
                currentSavedMinorUnits = progress.currentSavedMinorUnits,
                targetMinorUnits = targetAmountMinorUnits
            )
            val finalEntity = updatedPreStatus.copy(status = resolvedStatus)
            savingsGoalDao.updateGoal(finalEntity)
            finalEntity.toDomain()
        }
    }

    override suspend fun pauseGoal(goalId: String, profileId: String): Result<Unit> = runCatching {
        transactionRunner {
            val existing = savingsGoalDao.getGoalById(goalId)
                ?: throw IllegalArgumentException("Savings goal '$goalId' does not exist.")
            require(existing.profileId == profileId) { "Cannot modify goal belonging to another profile." }
            require(existing.status != SavingsGoalStatus.ARCHIVED) { "Archived goals cannot be paused." }
            savingsGoalDao.updateGoal(
                existing.copy(status = SavingsGoalStatus.PAUSED, updatedAtEpochMs = System.currentTimeMillis())
            )
        }
    }

    override suspend fun resumeGoal(goalId: String, profileId: String): Result<Unit> = runCatching {
        transactionRunner {
            val existing = savingsGoalDao.getGoalById(goalId)
                ?: throw IllegalArgumentException("Savings goal '$goalId' does not exist.")
            require(existing.profileId == profileId) { "Cannot modify goal belonging to another profile." }
            require(existing.status == SavingsGoalStatus.PAUSED) { "Only paused goals can be resumed." }
            recomputeAndPersistStatus(existing, SavingsGoalStatus.ACTIVE)
        }
    }

    override suspend fun archiveGoal(goalId: String, profileId: String): Result<Unit> = runCatching {
        transactionRunner {
            val existing = savingsGoalDao.getGoalById(goalId)
                ?: throw IllegalArgumentException("Savings goal '$goalId' does not exist.")
            require(existing.profileId == profileId) { "Cannot modify goal belonging to another profile." }
            savingsGoalDao.updateGoal(
                existing.copy(status = SavingsGoalStatus.ARCHIVED, updatedAtEpochMs = System.currentTimeMillis())
            )
        }
    }

    override suspend fun unarchiveGoal(goalId: String, profileId: String): Result<Unit> = runCatching {
        transactionRunner {
            val existing = savingsGoalDao.getGoalById(goalId)
                ?: throw IllegalArgumentException("Savings goal '$goalId' does not exist.")
            require(existing.profileId == profileId) { "Cannot modify goal belonging to another profile." }
            require(existing.status == SavingsGoalStatus.ARCHIVED) { "Only archived goals can be restored." }
            recomputeAndPersistStatus(existing, SavingsGoalStatus.ACTIVE)
        }
    }

    override suspend fun recordEntry(
        goalId: String,
        profileId: String,
        entryType: SavingsGoalEntryType,
        amountMinorUnits: Long,
        entryDateEpochMs: Long,
        description: String?,
        notes: String?,
        linkedAccountId: String?,
        linkedTransactionId: String?,
        sourceAmountMinorUnits: Long?,
        sourceCurrencyCode: String?,
        appliedExchangeRate: BigDecimal?,
        createTransferFromAccountId: String?,
        createTransferToAccountId: String?
    ): Result<SavingsGoalEntry> = runCatching {
        transactionRunner {
            val goalEntity = savingsGoalDao.getGoalById(goalId)
                ?: throw IllegalArgumentException("Savings goal '$goalId' does not exist.")
            require(goalEntity.profileId == profileId) { "Cannot record entry for goal belonging to another profile." }
            require(goalEntity.status != SavingsGoalStatus.ARCHIVED && goalEntity.status != SavingsGoalStatus.PAUSED) {
                "Resume or restore this goal before recording contributions or withdrawals."
            }
            require(amountMinorUnits > 0L) { "Entry amount must be positive." }

            val existingEntries = savingsGoalDao.getEntriesForGoalOnce(goalId).map { it.toDomain() }
            val currentProgress = SavingsGoalEngine.calculateProgress(goalEntity.toDomain(), existingEntries)
            if (entryType == SavingsGoalEntryType.WITHDRAWAL) {
                require(amountMinorUnits <= currentProgress.currentSavedMinorUnits) {
                    "Withdrawal exceeds currently saved amount (${Money(currentProgress.currentSavedMinorUnits, Currency.findByCode(goalEntity.currencyCode)).format()})."
                }
            }

            if (linkedAccountId != null) {
                val linkedAcc = accountDao.getById(linkedAccountId)?.toDomain()
                    ?: throw IllegalArgumentException("Linked account '$linkedAccountId' does not exist.")
                require(linkedAcc.profileId == profileId) { "Linked account belongs to another profile." }
                require(linkedAcc.currency.code == goalEntity.currencyCode) {
                    "Account currency (${linkedAcc.currency.code}) must match goal currency (${goalEntity.currencyCode})."
                }
            }

            var resolvedTxId = linkedTransactionId
            var resolvedSourceMinor = sourceAmountMinorUnits
            var resolvedSourceCurrency = sourceCurrencyCode
            var resolvedRate = appliedExchangeRate

            if (linkedTransactionId != null) {
                require(createTransferFromAccountId == null && createTransferToAccountId == null) {
                    "Cannot both link an existing transaction and create a new transfer."
                }
                val existingTx = transactionDao.getById(linkedTransactionId)?.toDomain()
                    ?: throw IllegalArgumentException("Linked transaction '$linkedTransactionId' does not exist.")
                require(existingTx.ownerProfileId == profileId) { "Linked transaction belongs to another profile." }
                require(existingTx.status == TransactionStatus.POSTED) {
                    "Only posted transactions can be linked to a savings goal."
                }
                require(savingsGoalDao.getEntryByLinkedTransactionId(linkedTransactionId) == null) {
                    "Transaction '$linkedTransactionId' is already linked to a savings goal entry."
                }
                if (existingTx.amount.currency.code != goalEntity.currencyCode) {
                    val rate = resolvedRate
                        ?: throw IllegalArgumentException(
                            "Linked transaction currency (${existingTx.amount.currency.code}) differs from goal currency (${goalEntity.currencyCode}). Provide an explicit exchange rate."
                        )
                    require(rate > BigDecimal.ZERO) { "Exchange rate must be positive." }
                    resolvedSourceMinor = existingTx.amount.minorUnits
                    resolvedSourceCurrency = existingTx.amount.currency.code
                }
            } else if (createTransferFromAccountId != null || createTransferToAccountId != null) {
                val fromId = requireNotNull(createTransferFromAccountId) { "Transfer source account is required." }
                val toId = requireNotNull(createTransferToAccountId) { "Transfer destination account is required." }
                require(fromId != toId) { "Transfer source and destination accounts must differ." }

                val fromAcc = accountDao.getById(fromId)?.toDomain()
                    ?: throw IllegalArgumentException("Source account '$fromId' does not exist.")
                val toAcc = accountDao.getById(toId)?.toDomain()
                    ?: throw IllegalArgumentException("Destination account '$toId' does not exist.")
                require(fromAcc.profileId == profileId && toAcc.profileId == profileId) {
                    "Transfer accounts must belong to the active profile."
                }
                require(!fromAcc.isArchived && !toAcc.isArchived) {
                    "Transfer accounts must not be archived."
                }
                require(fromAcc.currency.code == goalEntity.currencyCode && toAcc.currency.code == goalEntity.currencyCode) {
                    "Goal transfer accounts must use ${goalEntity.currencyCode}."
                }

                val now = System.currentTimeMillis()
                val tx = Transaction(
                    id = UUID.randomUUID().toString(),
                    type = TransactionType.TRANSFER,
                    amount = Money(amountMinorUnits, fromAcc.currency),
                    accountId = fromAcc.id,
                    categoryId = null,
                    transactionDateEpochMs = entryDateEpochMs,
                    description = "${goalEntity.name}: ${entryType.displayName}",
                    notes = notes?.trim()?.ifEmpty { null },
                    ownerProfileId = profileId,
                    transferDetails = TransferDetails(
                        destinationAccountId = toAcc.id,
                        destinationAmount = Money(amountMinorUnits, toAcc.currency),
                        appliedExchangeRate = BigDecimal.ONE
                    ),
                    status = TransactionStatus.POSTED,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
                val accountsMap = mapOf(fromAcc.id to fromAcc, toAcc.id to toAcc)
                LedgerEngine.validateTransaction(tx, accountsMap)
                val ledgerEntries = LedgerEngine.generateLedgerEntries(tx)
                transactionDao.insert(tx.toEntity())
                ledgerDao.insertAll(ledgerEntries.map { it.toEntity() })

                val fromDelta = ledgerDao.calculateAccountBalanceDelta(fromAcc.id)
                accountDao.updateCurrentBalance(fromAcc.id, Math.addExact(fromAcc.initialBalanceMinorUnits, fromDelta))
                val toDelta = ledgerDao.calculateAccountBalanceDelta(toAcc.id)
                accountDao.updateCurrentBalance(toAcc.id, Math.addExact(toAcc.initialBalanceMinorUnits, toDelta))

                resolvedTxId = tx.id
            }

            val now = System.currentTimeMillis()
            val entryEntity = SavingsGoalEntryEntity(
                id = UUID.randomUUID().toString(),
                goalId = goalId,
                profileId = profileId,
                entryType = entryType,
                amountMinorUnits = amountMinorUnits,
                currencyCode = goalEntity.currencyCode,
                sourceAmountMinorUnits = resolvedSourceMinor,
                sourceCurrencyCode = resolvedSourceCurrency,
                appliedExchangeRate = resolvedRate?.toPlainString(),
                entryDateEpochMs = entryDateEpochMs,
                description = description?.trim()?.ifEmpty { null },
                notes = notes?.trim()?.ifEmpty { null },
                linkedAccountId = linkedAccountId ?: goalEntity.linkedAccountId,
                linkedTransactionId = resolvedTxId,
                isReversed = false,
                reversalOfEntryId = null,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            savingsGoalDao.insertEntry(entryEntity)
            recomputeAndPersistStatus(goalEntity, goalEntity.status)
            entryEntity.toDomain()
        }
    }

    override suspend fun reverseEntry(entryId: String, profileId: String): Result<Unit> = runCatching {
        transactionRunner {
            val entry = savingsGoalDao.getEntryById(entryId)
                ?: throw IllegalArgumentException("Savings goal entry '$entryId' does not exist.")
            require(entry.profileId == profileId) { "Cannot reverse entry belonging to another profile." }
            require(!entry.isReversed) { "Entry is already reversed." }

            val goal = savingsGoalDao.getGoalById(entry.goalId)
                ?: throw IllegalArgumentException("Parent savings goal '${entry.goalId}' is missing.")
            val now = System.currentTimeMillis()
            savingsGoalDao.updateEntry(entry.copy(isReversed = true, updatedAtEpochMs = now))
            recomputeAndPersistStatus(goal, goal.status)
        }
    }

    private suspend fun recomputeAndPersistStatus(
        goalEntity: SavingsGoalEntity,
        baseStatus: SavingsGoalStatus
    ) {
        val entries = savingsGoalDao.getEntriesForGoalOnce(goalEntity.id).map { it.toDomain() }
        val progress = SavingsGoalEngine.calculateProgress(goalEntity.toDomain(), entries)
        val newStatus = SavingsGoalEngine.resolveStatusAfterBalanceChange(
            currentStatus = baseStatus,
            currentSavedMinorUnits = progress.currentSavedMinorUnits,
            targetMinorUnits = goalEntity.targetAmountMinorUnits
        )
        savingsGoalDao.updateGoal(
            goalEntity.copy(status = newStatus, updatedAtEpochMs = System.currentTimeMillis())
        )
    }
}
