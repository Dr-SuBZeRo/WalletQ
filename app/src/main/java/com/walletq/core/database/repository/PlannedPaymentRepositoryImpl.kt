package com.walletq.core.database.repository

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.PlannedPaymentDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.PlannedPaymentEntity
import com.walletq.core.database.entity.PlannedPaymentOccurrenceEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.mapper.toEntity
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEngine
import com.walletq.core.model.Money
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedPayment
import com.walletq.core.model.PlannedPaymentOccurrence
import com.walletq.core.model.PlannedScheduleStatus
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.RecurrenceScheduleEngine
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.TransferDetails
import com.walletq.core.reminder.PlannedPaymentReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlannedPaymentRepositoryImpl @Inject constructor(
    private val plannedPaymentDao: PlannedPaymentDao,
    private val profileDao: ProfileDao,
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
    private val transactionDao: TransactionDao,
    private val ledgerDao: LedgerDao,
    private val transactionRunner: TransactionRunner,
    private val reminderScheduler: PlannedPaymentReminderScheduler
) : PlannedPaymentRepository {

    override fun observePlannedPaymentsForProfile(profileId: String): Flow<List<PlannedPayment>> =
        plannedPaymentDao.observePlannedPaymentsForProfile(profileId).map { list -> list.map { it.toDomain() } }

    override fun observeOccurrencesForProfile(profileId: String): Flow<List<PlannedPaymentOccurrence>> =
        plannedPaymentDao.observeOccurrencesForProfile(profileId).map { list -> list.map { it.toDomain() } }

    override suspend fun createPlannedPayment(
        profileId: String,
        transactionType: TransactionType,
        amountMinorUnits: Long,
        currencyCode: String,
        sourceAccountId: String,
        destinationAccountId: String?,
        categoryId: String?,
        destinationAmountMinorUnits: Long?,
        exchangeRate: String?,
        description: String,
        notes: String?,
        isRecurring: Boolean,
        startLocalDate: LocalDate,
        endLocalDate: LocalDate?,
        recurrenceFrequency: RecurrenceFrequency?,
        recurrenceInterval: Int,
        reminderEnabled: Boolean,
        reminderDaysBefore: Int,
        remindWhenOverdue: Boolean
    ): Result<PlannedPayment> = runCatching {
        val (savedPlan, firstOccurrence) = transactionRunner {
            profileDao.getById(profileId)
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")
            require(amountMinorUnits > 0L) { "Planned payment amount must be positive." }
            val cleanDesc = description.trim()
            require(cleanDesc.isNotEmpty()) { "Description cannot be blank." }
            if (endLocalDate != null) {
                require(!endLocalDate.isBefore(startLocalDate)) { "End date cannot be before start date." }
            }
            if (isRecurring) {
                require(recurrenceFrequency != null) { "Recurring schedule requires a frequency." }
                require(recurrenceInterval >= 1) { "Recurrence interval must be at least 1." }
            }

            val sourceAccount = accountDao.getById(sourceAccountId)?.toDomain()
                ?: throw IllegalArgumentException("Source account '$sourceAccountId' does not exist.")
            require(sourceAccount.profileId == profileId) { "Source account belongs to another profile." }
            require(!sourceAccount.isArchived) { "Cannot create planned payment on archived account '${sourceAccount.name}'." }
            require(sourceAccount.currency.code == currencyCode) {
                "Planned currency '$currencyCode' must match account currency '${sourceAccount.currency.code}'."
            }

            val destCurrencyCode = validateTransferAndCategory(
                profileId = profileId,
                transactionType = transactionType,
                sourceAccountId = sourceAccountId,
                sourceCurrencyCode = sourceAccount.currency.code,
                destinationAccountId = destinationAccountId,
                destinationAmountMinorUnits = destinationAmountMinorUnits,
                exchangeRate = exchangeRate,
                categoryId = categoryId
            )

            val now = System.currentTimeMillis()
            val planId = UUID.randomUUID().toString()
            val planEntity = PlannedPaymentEntity(
                id = planId,
                profileId = profileId,
                transactionType = transactionType,
                amountMinorUnits = amountMinorUnits,
                currencyCode = currencyCode,
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
                categoryId = if (transactionType == TransactionType.TRANSFER) null else categoryId,
                destinationAmountMinorUnits = destinationAmountMinorUnits,
                destinationCurrencyCode = destCurrencyCode,
                exchangeRate = exchangeRate,
                description = cleanDesc,
                notes = notes?.trim()?.ifEmpty { null },
                isRecurring = isRecurring,
                startLocalDate = startLocalDate.toString(),
                endLocalDate = endLocalDate?.toString(),
                recurrenceFrequency = if (isRecurring) recurrenceFrequency else null,
                recurrenceInterval = if (isRecurring) recurrenceInterval else 1,
                anchorDayOfMonth = if (isRecurring) startLocalDate.dayOfMonth else null,
                nextDueLocalDate = startLocalDate.toString(),
                reminderEnabled = reminderEnabled,
                reminderDaysBefore = reminderDaysBefore.coerceAtLeast(0),
                remindWhenOverdue = remindWhenOverdue,
                scheduleStatus = PlannedScheduleStatus.ACTIVE,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            plannedPaymentDao.insertPlannedPayment(planEntity)

            val occurrenceEntity = PlannedPaymentOccurrenceEntity(
                id = UUID.randomUUID().toString(),
                plannedPaymentId = planId,
                profileId = profileId,
                sequenceNumber = 0,
                dueLocalDate = startLocalDate.toString(),
                amountMinorUnits = amountMinorUnits,
                currencyCode = currencyCode,
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
                categoryId = if (transactionType == TransactionType.TRANSFER) null else categoryId,
                destinationAmountMinorUnits = destinationAmountMinorUnits,
                destinationCurrencyCode = destCurrencyCode,
                exchangeRate = exchangeRate,
                description = cleanDesc,
                notes = notes?.trim()?.ifEmpty { null },
                status = PlannedOccurrenceStatus.PENDING,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            plannedPaymentDao.insertOccurrence(occurrenceEntity)
            planEntity.toDomain() to occurrenceEntity.toDomain()
        }

        if (savedPlan.reminderEnabled) {
            reminderScheduler.scheduleReminderForOccurrence(savedPlan, firstOccurrence)
            reminderScheduler.ensureDailySyncScheduled()
        }
        savedPlan
    }

    override suspend fun updatePlannedPayment(
        plannedPaymentId: String,
        profileId: String,
        amountMinorUnits: Long,
        sourceAccountId: String,
        destinationAccountId: String?,
        categoryId: String?,
        destinationAmountMinorUnits: Long?,
        exchangeRate: String?,
        description: String,
        notes: String?,
        startLocalDate: LocalDate,
        endLocalDate: LocalDate?,
        recurrenceFrequency: RecurrenceFrequency?,
        recurrenceInterval: Int,
        reminderEnabled: Boolean,
        reminderDaysBefore: Int,
        remindWhenOverdue: Boolean
    ): Result<PlannedPayment> = runCatching {
        val (updatedPlan, cancelledIds, pendingOccurrences) = transactionRunner {
            val existing = plannedPaymentDao.getPlannedPaymentById(plannedPaymentId)
                ?: throw IllegalArgumentException("Planned payment '$plannedPaymentId' does not exist.")
            require(existing.profileId == profileId) { "Cannot edit planned payment belonging to another profile." }
            require(existing.scheduleStatus != PlannedScheduleStatus.CANCELLED) {
                "Cannot edit a cancelled planned payment."
            }
            require(amountMinorUnits > 0L) { "Planned payment amount must be positive." }
            val cleanDesc = description.trim()
            require(cleanDesc.isNotEmpty()) { "Description cannot be blank." }
            if (endLocalDate != null) {
                require(!endLocalDate.isBefore(startLocalDate)) { "End date cannot be before start date." }
            }
            if (existing.isRecurring) {
                require(recurrenceFrequency != null) { "Recurring schedule requires a frequency." }
                require(recurrenceInterval >= 1) { "Recurrence interval must be at least 1." }
            }

            val sourceAccount = accountDao.getById(sourceAccountId)?.toDomain()
                ?: throw IllegalArgumentException("Source account '$sourceAccountId' does not exist.")
            require(sourceAccount.profileId == profileId) { "Source account belongs to another profile." }
            require(!sourceAccount.isArchived) { "Account '${sourceAccount.name}' is archived." }

            val destCurrencyCode = validateTransferAndCategory(
                profileId = profileId,
                transactionType = existing.transactionType,
                sourceAccountId = sourceAccountId,
                sourceCurrencyCode = sourceAccount.currency.code,
                destinationAccountId = destinationAccountId,
                destinationAmountMinorUnits = destinationAmountMinorUnits,
                exchangeRate = exchangeRate,
                categoryId = categoryId
            )

            val allOccurrences = plannedPaymentDao.getOccurrencesForPlanOnce(plannedPaymentId)
            val existingPending = allOccurrences.filter { it.status == PlannedOccurrenceStatus.PENDING }
            val cancelledPendingIds = existingPending.map { it.id }

            // Preserve historical PAID and SKIPPED occurrences; replace only PENDING future occurrences
            plannedPaymentDao.deletePendingOccurrencesForPlan(plannedPaymentId)

            val now = System.currentTimeMillis()
            val nextSeq = (allOccurrences.filter { it.status != PlannedOccurrenceStatus.PENDING }.maxOfOrNull { it.sequenceNumber } ?: -1) + 1
            val nextDueDate = if (!existing.isRecurring) {
                if (allOccurrences.any { it.status == PlannedOccurrenceStatus.PAID || it.status == PlannedOccurrenceStatus.SKIPPED }) {
                    null
                } else {
                    startLocalDate
                }
            } else {
                val freq = requireNotNull(recurrenceFrequency)
                val anchor = startLocalDate.dayOfMonth
                val candidate = RecurrenceScheduleEngine.computeOccurrenceDate(
                    startDate = startLocalDate,
                    frequency = freq,
                    interval = recurrenceInterval,
                    sequenceNumber = nextSeq,
                    anchorDayOfMonth = anchor
                )
                if (endLocalDate != null && candidate.isAfter(endLocalDate)) null else candidate
            }

            val updatedEntity = existing.copy(
                amountMinorUnits = amountMinorUnits,
                currencyCode = sourceAccount.currency.code,
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
                categoryId = if (existing.transactionType == TransactionType.TRANSFER) null else categoryId,
                destinationAmountMinorUnits = destinationAmountMinorUnits,
                destinationCurrencyCode = destCurrencyCode,
                exchangeRate = exchangeRate,
                description = cleanDesc,
                notes = notes?.trim()?.ifEmpty { null },
                startLocalDate = startLocalDate.toString(),
                endLocalDate = endLocalDate?.toString(),
                recurrenceFrequency = if (existing.isRecurring) recurrenceFrequency else null,
                recurrenceInterval = if (existing.isRecurring) recurrenceInterval else 1,
                anchorDayOfMonth = if (existing.isRecurring) startLocalDate.dayOfMonth else null,
                nextDueLocalDate = nextDueDate?.toString(),
                reminderEnabled = reminderEnabled,
                reminderDaysBefore = reminderDaysBefore.coerceAtLeast(0),
                remindWhenOverdue = remindWhenOverdue,
                scheduleStatus = if (nextDueDate == null && existing.scheduleStatus == PlannedScheduleStatus.ACTIVE) {
                    PlannedScheduleStatus.COMPLETED
                } else {
                    existing.scheduleStatus
                },
                updatedAtEpochMs = now
            )
            plannedPaymentDao.updatePlannedPayment(updatedEntity)

            val newPending = if (nextDueDate != null && updatedEntity.scheduleStatus == PlannedScheduleStatus.ACTIVE) {
                val occ = PlannedPaymentOccurrenceEntity(
                    id = UUID.randomUUID().toString(),
                    plannedPaymentId = plannedPaymentId,
                    profileId = profileId,
                    sequenceNumber = nextSeq,
                    dueLocalDate = nextDueDate.toString(),
                    amountMinorUnits = amountMinorUnits,
                    currencyCode = sourceAccount.currency.code,
                    sourceAccountId = sourceAccountId,
                    destinationAccountId = destinationAccountId,
                    categoryId = if (existing.transactionType == TransactionType.TRANSFER) null else categoryId,
                    destinationAmountMinorUnits = destinationAmountMinorUnits,
                    destinationCurrencyCode = destCurrencyCode,
                    exchangeRate = exchangeRate,
                    description = cleanDesc,
                    notes = notes?.trim()?.ifEmpty { null },
                    status = PlannedOccurrenceStatus.PENDING,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
                plannedPaymentDao.insertOccurrence(occ)
                listOf(occ.toDomain())
            } else {
                emptyList()
            }

            Triple(updatedEntity.toDomain(), cancelledPendingIds, newPending)
        }

        cancelledIds.forEach { reminderScheduler.cancelReminderForOccurrence(it) }
        if (updatedPlan.reminderEnabled) {
            pendingOccurrences.forEach { reminderScheduler.scheduleReminderForOccurrence(updatedPlan, it) }
        }
        updatedPlan
    }

    override suspend fun pauseSchedule(plannedPaymentId: String, profileId: String): Result<Unit> = runCatching {
        val cancelledIds = transactionRunner {
            val plan = plannedPaymentDao.getPlannedPaymentById(plannedPaymentId)
                ?: throw IllegalArgumentException("Planned payment '$plannedPaymentId' does not exist.")
            require(plan.profileId == profileId) { "Cannot modify planned payment belonging to another profile." }
            plannedPaymentDao.updatePlannedPayment(
                plan.copy(scheduleStatus = PlannedScheduleStatus.PAUSED, updatedAtEpochMs = System.currentTimeMillis())
            )
            plannedPaymentDao.getOccurrencesForPlanOnce(plannedPaymentId)
                .filter { it.status == PlannedOccurrenceStatus.PENDING }
                .map { it.id }
        }
        cancelledIds.forEach { reminderScheduler.cancelReminderForOccurrence(it) }
    }

    override suspend fun resumeSchedule(plannedPaymentId: String, profileId: String): Result<Unit> = runCatching {
        val (plan, pending) = transactionRunner {
            val existing = plannedPaymentDao.getPlannedPaymentById(plannedPaymentId)
                ?: throw IllegalArgumentException("Planned payment '$plannedPaymentId' does not exist.")
            require(existing.profileId == profileId) { "Cannot modify planned payment belonging to another profile." }
            require(existing.scheduleStatus == PlannedScheduleStatus.PAUSED) { "Only paused schedules can be resumed." }
            val updated = existing.copy(
                scheduleStatus = PlannedScheduleStatus.ACTIVE,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            plannedPaymentDao.updatePlannedPayment(updated)
            val pending = plannedPaymentDao.getOccurrencesForPlanOnce(plannedPaymentId)
                .filter { it.status == PlannedOccurrenceStatus.PENDING }
                .map { it.toDomain() }
            updated.toDomain() to pending
        }
        if (plan.reminderEnabled) {
            pending.forEach { reminderScheduler.scheduleReminderForOccurrence(plan, it) }
        }
    }

    override suspend fun cancelSchedule(plannedPaymentId: String, profileId: String): Result<Unit> = runCatching {
        val cancelledIds = transactionRunner {
            val existing = plannedPaymentDao.getPlannedPaymentById(plannedPaymentId)
                ?: throw IllegalArgumentException("Planned payment '$plannedPaymentId' does not exist.")
            require(existing.profileId == profileId) { "Cannot cancel planned payment belonging to another profile." }

            val now = System.currentTimeMillis()
            val pending = plannedPaymentDao.getOccurrencesForPlanOnce(plannedPaymentId)
                .filter { it.status == PlannedOccurrenceStatus.PENDING }
            for (occ in pending) {
                plannedPaymentDao.updateOccurrence(
                    occ.copy(
                        status = PlannedOccurrenceStatus.CANCELLED,
                        cancelledAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
            }
            plannedPaymentDao.updatePlannedPayment(
                existing.copy(
                    scheduleStatus = PlannedScheduleStatus.CANCELLED,
                    nextDueLocalDate = null,
                    updatedAtEpochMs = now
                )
            )
            pending.map { it.id }
        }
        cancelledIds.forEach { reminderScheduler.cancelReminderForOccurrence(it) }
    }

    override suspend fun generatePendingOccurrences(
        today: LocalDate,
        horizonDays: Long
    ): Result<Int> = runCatching {
        val horizonDate = today.plusDays(horizonDays.coerceAtLeast(0L))
        val createdPairs = mutableListOf<Pair<PlannedPayment, PlannedPaymentOccurrence>>()

        transactionRunner {
            val activePlans = plannedPaymentDao.getPlannedPaymentsByStatusOnce(PlannedScheduleStatus.ACTIVE)
            val now = System.currentTimeMillis()

            for (plan in activePlans) {
                if (!plan.isRecurring) continue
                val freq = plan.recurrenceFrequency ?: continue
                val startDate = LocalDate.parse(plan.startLocalDate)
                val endDate = plan.endLocalDate?.let { LocalDate.parse(it) }
                val anchorDay = plan.anchorDayOfMonth ?: startDate.dayOfMonth

                val maxSeq = plannedPaymentDao.getMaxSequenceForPlan(plan.id)
                val nextSeq = maxSeq + 1
                val dueDates = RecurrenceScheduleEngine.generateDueDates(
                    startDate = startDate,
                    endDate = endDate,
                    frequency = freq,
                    interval = plan.recurrenceInterval,
                    nextSequence = nextSeq,
                    horizonDate = horizonDate,
                    anchorDayOfMonth = anchorDay
                )

                val existingOccurrences = plannedPaymentDao.getOccurrencesForPlanOnce(plan.id)
                val existingSeqs = existingOccurrences.mapTo(mutableSetOf()) { it.sequenceNumber }

                for ((seq, dueDate) in dueDates) {
                    if (seq in existingSeqs) continue
                    val occEntity = PlannedPaymentOccurrenceEntity(
                        id = UUID.randomUUID().toString(),
                        plannedPaymentId = plan.id,
                        profileId = plan.profileId,
                        sequenceNumber = seq,
                        dueLocalDate = dueDate.toString(),
                        amountMinorUnits = plan.amountMinorUnits,
                        currencyCode = plan.currencyCode,
                        sourceAccountId = plan.sourceAccountId,
                        destinationAccountId = plan.destinationAccountId,
                        categoryId = plan.categoryId,
                        destinationAmountMinorUnits = plan.destinationAmountMinorUnits,
                        destinationCurrencyCode = plan.destinationCurrencyCode,
                        exchangeRate = plan.exchangeRate,
                        description = plan.description,
                        notes = plan.notes,
                        status = PlannedOccurrenceStatus.PENDING,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                    val insertedRowId = plannedPaymentDao.insertOccurrence(occEntity)
                    if (insertedRowId != -1L) {
                        createdPairs.add(plan.toDomain() to occEntity.toDomain())
                    }
                }

                // Always keep nextDueLocalDate pointing to earliest PENDING or next scheduled date
                val updatedOccurrences = plannedPaymentDao.getOccurrencesForPlanOnce(plan.id)
                val earliestPending = updatedOccurrences
                    .filter { it.status == PlannedOccurrenceStatus.PENDING }
                    .minByOrNull { it.dueLocalDate }
                val nextDue = earliestPending?.dueLocalDate ?: run {
                    val afterMaxSeq = (updatedOccurrences.maxOfOrNull { it.sequenceNumber } ?: -1) + 1
                    val candidate = RecurrenceScheduleEngine.computeOccurrenceDate(
                        startDate = startDate,
                        frequency = freq,
                        interval = plan.recurrenceInterval,
                        sequenceNumber = afterMaxSeq,
                        anchorDayOfMonth = anchorDay
                    )
                    if (endDate != null && candidate.isAfter(endDate)) null else candidate.toString()
                }

                val newStatus = if (nextDue == null && earliestPending == null) {
                    PlannedScheduleStatus.COMPLETED
                } else {
                    plan.scheduleStatus
                }
                if (nextDue != plan.nextDueLocalDate || newStatus != plan.scheduleStatus) {
                    plannedPaymentDao.updatePlannedPayment(
                        plan.copy(nextDueLocalDate = nextDue, scheduleStatus = newStatus, updatedAtEpochMs = now)
                    )
                }
            }
        }

        createdPairs.forEach { (plan, occ) ->
            if (plan.reminderEnabled) {
                reminderScheduler.scheduleReminderForOccurrence(plan, occ)
            }
        }
        createdPairs.size
    }

    override suspend fun skipOccurrence(occurrenceId: String, profileId: String): Result<Unit> = runCatching {
        val nextPair = transactionRunner {
            val occ = plannedPaymentDao.getOccurrenceById(occurrenceId)
                ?: throw IllegalArgumentException("Occurrence '$occurrenceId' does not exist.")
            require(occ.profileId == profileId) { "Cannot skip occurrence belonging to another profile." }
            require(occ.status == PlannedOccurrenceStatus.PENDING) {
                "Only pending occurrences can be skipped."
            }
            val now = System.currentTimeMillis()
            plannedPaymentDao.updateOccurrence(
                occ.copy(
                    status = PlannedOccurrenceStatus.SKIPPED,
                    skippedAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            ensureNextOccurrenceAfterSettlement(occ.plannedPaymentId, now)
        }
        reminderScheduler.cancelReminderForOccurrence(occurrenceId)
        nextPair?.let { (plan, nextOcc) ->
            if (plan.reminderEnabled) {
                reminderScheduler.scheduleReminderForOccurrence(plan, nextOcc)
            }
        }
    }

    override suspend fun markOccurrencePaidByCreatingTransaction(
        occurrenceId: String,
        profileId: String,
        amountMinorUnits: Long,
        sourceAccountId: String,
        destinationAccountId: String?,
        categoryId: String?,
        destinationAmountMinorUnits: Long?,
        exchangeRate: String?,
        description: String,
        notes: String?,
        transactionDateEpochMs: Long
    ): Result<Transaction> = runCatching {
        val (savedTx, nextPair) = transactionRunner {
            val occ = plannedPaymentDao.getOccurrenceById(occurrenceId)
                ?: throw IllegalArgumentException("Occurrence '$occurrenceId' does not exist.")
            require(occ.profileId == profileId) { "Cannot pay occurrence belonging to another profile." }
            require(occ.status == PlannedOccurrenceStatus.PENDING) {
                "Occurrence is already ${occ.status.name.lowercase()}."
            }
            require(occ.linkedTransactionId == null) {
                "Occurrence is already linked to transaction '${occ.linkedTransactionId}'."
            }

            val plan = plannedPaymentDao.getPlannedPaymentById(occ.plannedPaymentId)
                ?: throw IllegalArgumentException("Parent planned payment '${occ.plannedPaymentId}' is missing.")
            require(plan.scheduleStatus != PlannedScheduleStatus.CANCELLED) {
                "Cannot pay an occurrence of a cancelled schedule."
            }

            val sourceEntity = accountDao.getById(sourceAccountId)
                ?: throw IllegalArgumentException("Source account '$sourceAccountId' does not exist.")
            val sourceAccount = sourceEntity.toDomain()
            require(sourceAccount.profileId == profileId) { "Source account belongs to another profile." }
            require(!sourceAccount.isArchived) { "Cannot record transaction on archived account '${sourceAccount.name}'." }

            val accountsMap = mutableMapOf(sourceAccount.id to sourceAccount)
            var transferDetails: TransferDetails? = null
            if (plan.transactionType == TransactionType.TRANSFER) {
                val destId = requireNotNull(destinationAccountId) { "Transfer requires a destination account." }
                val destAccount = accountDao.getById(destId)?.toDomain()
                    ?: throw IllegalArgumentException("Destination account '$destId' does not exist.")
                require(destAccount.profileId == profileId) { "Destination account belongs to another profile." }
                require(!destAccount.isArchived) { "Destination account '${destAccount.name}' is archived." }
                require(destAccount.id != sourceAccount.id) { "Source and destination accounts must differ." }
                accountsMap[destAccount.id] = destAccount

                val destMinor = if (sourceAccount.currency.code == destAccount.currency.code) {
                    amountMinorUnits
                } else {
                    requireNotNull(destinationAmountMinorUnits) { "Cross-currency transfer requires destination amount." }
                }
                val rateBd = exchangeRate?.takeIf { it.isNotBlank() }?.let { BigDecimal(it) }
                    ?: if (sourceAccount.currency.code == destAccount.currency.code) BigDecimal.ONE else null
                transferDetails = TransferDetails(
                    destinationAccountId = destAccount.id,
                    destinationAmount = Money(destMinor, destAccount.currency),
                    appliedExchangeRate = rateBd
                )
            } else if (categoryId != null) {
                val category = categoryDao.getById(categoryId)
                    ?: throw IllegalArgumentException("Category '$categoryId' does not exist.")
                require(!category.isArchived) { "Category '${category.name}' is archived." }
                require(category.transactionType == plan.transactionType) {
                    "Category '${category.name}' does not match ${plan.transactionType}."
                }
                if (!category.isSystemCategory) {
                    require(category.profileId == profileId) { "Category belongs to another profile." }
                }
            }

            val now = System.currentTimeMillis()
            val tx = Transaction(
                id = UUID.randomUUID().toString(),
                type = plan.transactionType,
                amount = Money(amountMinorUnits, sourceAccount.currency),
                accountId = sourceAccount.id,
                categoryId = if (plan.transactionType == TransactionType.TRANSFER) null else categoryId,
                transactionDateEpochMs = transactionDateEpochMs,
                description = description.trim().ifEmpty { occ.description },
                notes = notes?.trim()?.ifEmpty { null },
                ownerProfileId = profileId,
                transferDetails = transferDetails,
                status = TransactionStatus.POSTED,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )

            LedgerEngine.validateTransaction(tx, accountsMap)
            val ledgerEntries = LedgerEngine.generateLedgerEntries(tx)
            transactionDao.insert(tx.toEntity())
            ledgerDao.insertAll(ledgerEntries.map { it.toEntity() })

            val sourceDelta = ledgerDao.calculateAccountBalanceDelta(sourceAccount.id)
            accountDao.updateCurrentBalance(sourceAccount.id, Math.addExact(sourceAccount.initialBalanceMinorUnits, sourceDelta))
            transferDetails?.let { details ->
                val destAcc = accountsMap.getValue(details.destinationAccountId)
                val destDelta = ledgerDao.calculateAccountBalanceDelta(destAcc.id)
                accountDao.updateCurrentBalance(destAcc.id, Math.addExact(destAcc.initialBalanceMinorUnits, destDelta))
            }

            plannedPaymentDao.updateOccurrence(
                occ.copy(
                    status = PlannedOccurrenceStatus.PAID,
                    linkedTransactionId = tx.id,
                    paidAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            val generatedNext = ensureNextOccurrenceAfterSettlement(occ.plannedPaymentId, now)
            tx to generatedNext
        }

        reminderScheduler.cancelReminderForOccurrence(occurrenceId)
        nextPair?.let { (plan, nextOcc) ->
            if (plan.reminderEnabled) {
                reminderScheduler.scheduleReminderForOccurrence(plan, nextOcc)
            }
        }
        savedTx
    }

    override suspend fun markOccurrencePaidByLinkingTransaction(
        occurrenceId: String,
        profileId: String,
        transactionId: String
    ): Result<Unit> = runCatching {
        val nextPair = transactionRunner {
            val occ = plannedPaymentDao.getOccurrenceById(occurrenceId)
                ?: throw IllegalArgumentException("Occurrence '$occurrenceId' does not exist.")
            require(occ.profileId == profileId) { "Cannot pay occurrence belonging to another profile." }
            require(occ.status == PlannedOccurrenceStatus.PENDING) {
                "Occurrence is already ${occ.status.name.lowercase()}."
            }
            require(occ.linkedTransactionId == null) {
                "Occurrence is already linked to a transaction."
            }

            val plan = plannedPaymentDao.getPlannedPaymentById(occ.plannedPaymentId)
                ?: throw IllegalArgumentException("Parent planned payment is missing.")
            val tx = transactionDao.getById(transactionId)?.toDomain()
                ?: throw IllegalArgumentException("Transaction '$transactionId' does not exist.")
            require(tx.ownerProfileId == profileId) { "Cannot link a transaction from another profile." }
            require(tx.status == TransactionStatus.POSTED) { "Only posted transactions can settle a planned payment." }
            require(tx.type == plan.transactionType) {
                "Transaction type (${tx.type}) does not match planned payment type (${plan.transactionType})."
            }
            require(plannedPaymentDao.getOccurrenceByLinkedTransactionId(transactionId) == null) {
                "Transaction '$transactionId' is already linked to another planned payment occurrence."
            }

            val now = System.currentTimeMillis()
            plannedPaymentDao.updateOccurrence(
                occ.copy(
                    status = PlannedOccurrenceStatus.PAID,
                    linkedTransactionId = transactionId,
                    paidAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            ensureNextOccurrenceAfterSettlement(occ.plannedPaymentId, now)
        }
        reminderScheduler.cancelReminderForOccurrence(occurrenceId)
        nextPair?.let { (plan, nextOcc) ->
            if (plan.reminderEnabled) {
                reminderScheduler.scheduleReminderForOccurrence(plan, nextOcc)
            }
        }
    }

    override suspend fun rescheduleAllActiveReminders() {
        val activePlans = plannedPaymentDao.getPlannedPaymentsByStatusOnce(PlannedScheduleStatus.ACTIVE)
            .associateBy { it.id }
        val pending = plannedPaymentDao.getOccurrencesByStatusOnce(PlannedOccurrenceStatus.PENDING)
        for (occ in pending) {
            val plan = activePlans[occ.plannedPaymentId] ?: continue
            if (plan.reminderEnabled) {
                reminderScheduler.scheduleReminderForOccurrence(plan.toDomain(), occ.toDomain())
            } else {
                reminderScheduler.cancelReminderForOccurrence(occ.id)
            }
        }
    }

    private suspend fun ensureNextOccurrenceAfterSettlement(
        plannedPaymentId: String,
        nowEpochMs: Long
    ): Pair<PlannedPayment, PlannedPaymentOccurrence>? {
        val plan = plannedPaymentDao.getPlannedPaymentById(plannedPaymentId) ?: return null
        if (!plan.isRecurring) {
            plannedPaymentDao.updatePlannedPayment(
                plan.copy(
                    scheduleStatus = PlannedScheduleStatus.COMPLETED,
                    nextDueLocalDate = null,
                    updatedAtEpochMs = nowEpochMs
                )
            )
            return null
        }

        val freq = plan.recurrenceFrequency ?: return null
        val startDate = LocalDate.parse(plan.startLocalDate)
        val endDate = plan.endLocalDate?.let { LocalDate.parse(it) }
        val anchorDay = plan.anchorDayOfMonth ?: startDate.dayOfMonth

        val existing = plannedPaymentDao.getOccurrencesForPlanOnce(plannedPaymentId)
        val existingPending = existing.filter { it.status == PlannedOccurrenceStatus.PENDING }
            .minByOrNull { it.dueLocalDate }
        if (existingPending != null) {
            plannedPaymentDao.updatePlannedPayment(
                plan.copy(nextDueLocalDate = existingPending.dueLocalDate, updatedAtEpochMs = nowEpochMs)
            )
            return plan.toDomain() to existingPending.toDomain()
        }

        val nextSeq = (existing.maxOfOrNull { it.sequenceNumber } ?: -1) + 1
        val nextDue = RecurrenceScheduleEngine.computeOccurrenceDate(
            startDate = startDate,
            frequency = freq,
            interval = plan.recurrenceInterval,
            sequenceNumber = nextSeq,
            anchorDayOfMonth = anchorDay
        )
        if (endDate != null && nextDue.isAfter(endDate)) {
            plannedPaymentDao.updatePlannedPayment(
                plan.copy(
                    scheduleStatus = PlannedScheduleStatus.COMPLETED,
                    nextDueLocalDate = null,
                    updatedAtEpochMs = nowEpochMs
                )
            )
            return null
        }

        val nextOcc = PlannedPaymentOccurrenceEntity(
            id = UUID.randomUUID().toString(),
            plannedPaymentId = plan.id,
            profileId = plan.profileId,
            sequenceNumber = nextSeq,
            dueLocalDate = nextDue.toString(),
            amountMinorUnits = plan.amountMinorUnits,
            currencyCode = plan.currencyCode,
            sourceAccountId = plan.sourceAccountId,
            destinationAccountId = plan.destinationAccountId,
            categoryId = plan.categoryId,
            destinationAmountMinorUnits = plan.destinationAmountMinorUnits,
            destinationCurrencyCode = plan.destinationCurrencyCode,
            exchangeRate = plan.exchangeRate,
            description = plan.description,
            notes = plan.notes,
            status = PlannedOccurrenceStatus.PENDING,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs
        )
        val rowId = plannedPaymentDao.insertOccurrence(nextOcc)
        val updatedPlan = plan.copy(nextDueLocalDate = nextDue.toString(), updatedAtEpochMs = nowEpochMs)
        plannedPaymentDao.updatePlannedPayment(updatedPlan)
        return if (rowId != -1L) updatedPlan.toDomain() to nextOcc.toDomain() else null
    }

    private suspend fun validateTransferAndCategory(
        profileId: String,
        transactionType: TransactionType,
        sourceAccountId: String,
        sourceCurrencyCode: String,
        destinationAccountId: String?,
        destinationAmountMinorUnits: Long?,
        exchangeRate: String?,
        categoryId: String?
    ): String? {
        if (transactionType == TransactionType.TRANSFER) {
            val destId = requireNotNull(destinationAccountId) { "Transfer requires a destination account." }
            require(destId != sourceAccountId) { "Source and destination accounts must differ." }
            val dest = accountDao.getById(destId)?.toDomain()
                ?: throw IllegalArgumentException("Destination account '$destId' does not exist.")
            require(dest.profileId == profileId) { "Destination account belongs to another profile." }
            require(!dest.isArchived) { "Destination account '${dest.name}' is archived." }
            if (dest.currency.code != sourceCurrencyCode) {
                require(destinationAmountMinorUnits != null && destinationAmountMinorUnits > 0L) {
                    "Cross-currency planned transfer requires a positive destination amount."
                }
                if (!exchangeRate.isNullOrBlank()) {
                    require(BigDecimal(exchangeRate) > BigDecimal.ZERO) {
                        "Exchange rate must be positive."
                    }
                }
            }
            return dest.currency.code
        } else {
            if (categoryId != null) {
                val category = categoryDao.getById(categoryId)
                    ?: throw IllegalArgumentException("Category '$categoryId' does not exist.")
                require(!category.isArchived) { "Category '${category.name}' is archived." }
                require(category.transactionType == transactionType) {
                    "Category '${category.name}' does not match $transactionType."
                }
                if (!category.isSystemCategory) {
                    require(category.profileId == profileId) { "Category belongs to another profile." }
                }
            }
            return null
        }
    }
}
