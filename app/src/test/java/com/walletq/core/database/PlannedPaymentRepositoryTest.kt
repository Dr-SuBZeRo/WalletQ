package com.walletq.core.database

import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.PlannedPaymentDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.PlannedPaymentEntity
import com.walletq.core.database.entity.PlannedPaymentOccurrenceEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.repository.PlannedPaymentRepositoryImpl
import com.walletq.core.model.AccountType
import com.walletq.core.model.PlannedOccurrenceDisplayState
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedPayment
import com.walletq.core.model.PlannedPaymentOccurrence
import com.walletq.core.model.PlannedScheduleStatus
import com.walletq.core.model.ProfileType
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.RecurrenceScheduleEngine
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.reminder.PlannedPaymentReminderScheduler
import com.walletq.core.reminder.ReminderTriggerCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlannedPaymentRepositoryTest {

    private class FakePlannedPaymentDao : PlannedPaymentDao {
        val plans = linkedMapOf<String, PlannedPaymentEntity>()
        val occurrences = linkedMapOf<String, PlannedPaymentOccurrenceEntity>()
        private val plansFlow = MutableStateFlow<List<PlannedPaymentEntity>>(emptyList())
        private val occsFlow = MutableStateFlow<List<PlannedPaymentOccurrenceEntity>>(emptyList())

        private fun emit() {
            plansFlow.value = plans.values.toList()
            occsFlow.value = occurrences.values.toList()
        }

        override suspend fun insertPlannedPayment(plan: PlannedPaymentEntity) {
            plans[plan.id] = plan
            emit()
        }

        override suspend fun updatePlannedPayment(plan: PlannedPaymentEntity) {
            plans[plan.id] = plan
            emit()
        }

        override suspend fun getPlannedPaymentById(id: String) = plans[id]
        override fun observePlannedPaymentsForProfile(profileId: String) =
            plansFlow.map { list -> list.filter { it.profileId == profileId } }
        override suspend fun getPlannedPaymentsByStatusOnce(status: PlannedScheduleStatus) =
            plans.values.filter { it.scheduleStatus == status }

        override suspend fun insertOccurrence(occurrence: PlannedPaymentOccurrenceEntity): Long {
            val dup = occurrences.values.any {
                it.plannedPaymentId == occurrence.plannedPaymentId && it.sequenceNumber == occurrence.sequenceNumber
            }
            if (dup) return -1L
            occurrences[occurrence.id] = occurrence
            emit()
            return 1L
        }

        override suspend fun insertOccurrences(occurrences: List<PlannedPaymentOccurrenceEntity>) {
            occurrences.forEach { insertOccurrence(it) }
        }

        override suspend fun updateOccurrence(occurrence: PlannedPaymentOccurrenceEntity) {
            occurrences[occurrence.id] = occurrence
            emit()
        }

        override suspend fun getOccurrenceById(id: String) = occurrences[id]
        override suspend fun getOccurrencesForPlanOnce(plannedPaymentId: String) =
            occurrences.values.filter { it.plannedPaymentId == plannedPaymentId }.sortedBy { it.sequenceNumber }
        override fun observeOccurrencesForProfile(profileId: String) =
            occsFlow.map { list -> list.filter { it.profileId == profileId } }
        override suspend fun getOccurrencesByStatusOnce(status: PlannedOccurrenceStatus) =
            occurrences.values.filter { it.status == status }
        override suspend fun getMaxSequenceForPlan(plannedPaymentId: String) =
            occurrences.values.filter { it.plannedPaymentId == plannedPaymentId }.maxOfOrNull { it.sequenceNumber } ?: -1
        override suspend fun getOccurrenceByLinkedTransactionId(transactionId: String) =
            occurrences.values.firstOrNull { it.linkedTransactionId == transactionId }
        override suspend fun deletePendingOccurrencesForPlan(plannedPaymentId: String) {
            occurrences.entries.removeIf { it.value.plannedPaymentId == plannedPaymentId && it.value.status == PlannedOccurrenceStatus.PENDING }
            emit()
        }
        override suspend fun deletePlannedPaymentById(id: String) {
            plans.remove(id)
            emit()
        }
    }

    private class FakeReminderScheduler : PlannedPaymentReminderScheduler {
        val scheduled = linkedMapOf<String, PlannedPaymentOccurrence>()
        val cancelled = mutableListOf<String>()

        override fun scheduleReminderForOccurrence(
            plan: PlannedPayment,
            occurrence: PlannedPaymentOccurrence,
            nowEpochMs: Long,
            zoneId: ZoneId
        ) {
            scheduled[occurrence.id] = occurrence
        }

        override fun cancelReminderForOccurrence(occurrenceId: String) {
            scheduled.remove(occurrenceId)
            cancelled.add(occurrenceId)
        }

        override fun ensureDailySyncScheduled() {}
    }

    private lateinit var dao: FakePlannedPaymentDao
    private lateinit var scheduler: FakeReminderScheduler
    private lateinit var repo: PlannedPaymentRepositoryImpl
    private val accounts = linkedMapOf<String, AccountEntity>()
    private val txs = linkedMapOf<String, TransactionEntity>()
    private val ledger = mutableListOf<LedgerEntryEntity>()
    private val profiles = linkedMapOf<String, ProfileEntity>()

    @Before
    fun setUp() {
        dao = FakePlannedPaymentDao()
        scheduler = FakeReminderScheduler()
        profiles["p1"] = ProfileEntity("p1", "Personal", ProfileType.PERSONAL, true, 100L)
        profiles["p2"] = ProfileEntity("p2", "Business", ProfileType.BUSINESS, false, 100L)
        accounts["a1"] = AccountEntity("a1", "p1", "Bank", AccountType.BANK, "INR", 10_000L, 10_000L, false, 100L)
        accounts["a2"] = AccountEntity("a2", "p1", "Savings", AccountType.SAVINGS, "INR", 0L, 0L, false, 100L)
        accounts["a-p2"] = AccountEntity("a-p2", "p2", "Biz", AccountType.BANK, "INR", 5_000L, 5_000L, false, 100L)

        val accountDao = object : AccountDao {
            override suspend fun insert(account: AccountEntity) { accounts[account.id] = account }
            override suspend fun update(account: AccountEntity) { accounts[account.id] = account }
            override suspend fun delete(account: AccountEntity) { accounts.remove(account.id) }
            override suspend fun getById(id: String) = accounts[id]
            override fun getAccountsByProfileFlow(profileId: String) = flowOf(accounts.values.filter { it.profileId == profileId })
            override fun getAllActiveAccountsFlow() = flowOf(accounts.values.toList())
            override fun observeAllAccountsFlow() = flowOf(accounts.values.toList())
            override fun observeAccountByIdFlow(id: String) = flowOf(accounts[id])
            override suspend fun findByNameInProfile(profileId: String, name: String) = null
            override suspend fun getCount() = accounts.size
            override suspend fun getMaxSortOrder(profileId: String) = 0
            override suspend fun setSortOrder(id: String, sortOrder: Int) {}
            override suspend fun updateCurrentBalance(id: String, balance: Long) {
                accounts[id] = requireNotNull(accounts[id]).copy(currentBalanceMinorUnits = balance)
            }
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
        }
        val catDao = object : CategoryDao {
            override suspend fun insert(category: CategoryEntity) = 1L
            override suspend fun insertAll(categories: List<CategoryEntity>) {}
            override suspend fun update(category: CategoryEntity) {}
            override suspend fun delete(category: CategoryEntity) {}
            override suspend fun getById(id: String): CategoryEntity? = null
            override fun observeAll() = flowOf(emptyList<CategoryEntity>())
            override fun observeActive() = flowOf(emptyList<CategoryEntity>())
            override fun observeByType(type: TransactionType) = flowOf(emptyList<CategoryEntity>())
            override fun observeSystemCategories() = flowOf(emptyList<CategoryEntity>())
            override fun observeByProfile(profileId: String) = flowOf(emptyList<CategoryEntity>())
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
            override suspend fun getCount() = 0
        }
        val txDao = object : TransactionDao {
            override suspend fun insert(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun insertAll(transactions: List<TransactionEntity>) {}
            override suspend fun update(transaction: TransactionEntity) {}
            override suspend fun delete(transaction: TransactionEntity) { txs.remove(transaction.id) }
            override suspend fun getById(id: String) = txs[id]
            override suspend fun getChildrenOf(originalId: String) = emptyList<TransactionEntity>()
            override fun getTransactionFlow(id: String) = flowOf(txs[id])
            override fun observeAll() = flowOf(txs.values.toList())
            override fun observeByAccount(accountId: String) = flowOf(emptyList<TransactionEntity>())
            override fun observeByProfile(profileId: String) = flowOf(emptyList<TransactionEntity>())
            override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long) = flowOf(emptyList<TransactionEntity>())
            override fun observeByType(type: TransactionType) = flowOf(emptyList<TransactionEntity>())
            override fun search(query: String) = flowOf(emptyList<TransactionEntity>())
            override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {}
            override suspend fun countTransactionsUsingCategory(categoryId: String) = 0
            override suspend fun countTransactionsForAccount(accountId: String) = 0
            override suspend fun getCount() = txs.size
        }
        val ledgerDao = object : LedgerDao {
            override suspend fun insert(entry: LedgerEntryEntity) { ledger.add(entry) }
            override suspend fun insertAll(entries: List<LedgerEntryEntity>) { ledger.addAll(entries) }
            override fun observeAccountLedger(accountId: String) = flowOf(emptyList<LedgerEntryEntity>())
            override suspend fun getEntriesForAccount(accountId: String) = ledger.filter { it.accountId == accountId }
            override suspend fun getEntriesForTransaction(transactionId: String) = ledger.filter { it.transactionId == transactionId }
            override suspend fun deleteEntriesForTransaction(transactionId: String) { ledger.removeIf { it.transactionId == transactionId } }
            override fun observeEntriesForTransaction(transactionId: String) = flowOf(emptyList<LedgerEntryEntity>())
            override suspend fun calculateAccountBalanceDelta(accountId: String) =
                ledger.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }
            override suspend fun calculateBalanceDeltaAtTimestamp(accountId: String, timestampEpochMs: Long) = 0L
            override fun observeAccountBalanceDelta(accountId: String) = flowOf(0L)
            override suspend fun getCount() = ledger.size
        }
        val profileDao = object : ProfileDao {
            override suspend fun insert(profile: ProfileEntity) {}
            override suspend fun update(profile: ProfileEntity) {}
            override suspend fun delete(profile: ProfileEntity) {}
            override suspend fun getById(id: String) = profiles[id]
            override fun getAllProfilesFlow() = flowOf(profiles.values.toList())
            override fun getDefaultProfileFlow() = flowOf(profiles["p1"])
            override fun observeByIdFlow(id: String) = flowOf(profiles[id])
            override suspend fun clearDefaultFlags() {}
            override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {}
            override suspend fun getCount() = profiles.size
        }

        repo = PlannedPaymentRepositoryImpl(
            plannedPaymentDao = dao,
            profileDao = profileDao,
            accountDao = accountDao,
            categoryDao = catDao,
            transactionDao = txDao,
            ledgerDao = ledgerDao,
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            reminderScheduler = scheduler
        )
    }

    @Test
    fun recurrenceEngine_handlesMonthEndClampingLeapYearsAndEndDates() {
        val jan31 = LocalDate.of(2024, 1, 31)
        // Leap year Feb 29, then Mar 31 (anchor preserved!), then Apr 30
        assertEquals(LocalDate.of(2024, 2, 29), RecurrenceScheduleEngine.computeOccurrenceDate(jan31, RecurrenceFrequency.MONTHLY, 1, 1))
        assertEquals(LocalDate.of(2024, 3, 31), RecurrenceScheduleEngine.computeOccurrenceDate(jan31, RecurrenceFrequency.MONTHLY, 1, 2))
        assertEquals(LocalDate.of(2024, 4, 30), RecurrenceScheduleEngine.computeOccurrenceDate(jan31, RecurrenceFrequency.MONTHLY, 1, 3))

        // Yearly leap-day Feb 29 -> 2025-02-28 -> 2028-02-29
        val leapDay = LocalDate.of(2024, 2, 29)
        assertEquals(LocalDate.of(2025, 2, 28), RecurrenceScheduleEngine.computeOccurrenceDate(leapDay, RecurrenceFrequency.YEARLY, 1, 1))
        assertEquals(LocalDate.of(2028, 2, 29), RecurrenceScheduleEngine.computeOccurrenceDate(leapDay, RecurrenceFrequency.YEARLY, 1, 4))

        // Daily & weekly with endDate bound
        val dueDates = RecurrenceScheduleEngine.generateDueDates(
            startDate = LocalDate.of(2026, 12, 1),
            endDate = LocalDate.of(2026, 12, 10),
            frequency = RecurrenceFrequency.DAILY,
            interval = 3,
            nextSequence = 0,
            horizonDate = LocalDate.of(2026, 12, 31)
        )
        assertEquals(
            listOf(
                0 to LocalDate.of(2026, 12, 1),
                1 to LocalDate.of(2026, 12, 4),
                2 to LocalDate.of(2026, 12, 7),
                3 to LocalDate.of(2026, 12, 10)
            ),
            dueDates
        )
    }

    @Test
    fun createAndPayByCreatingTransaction_updatesBalancesAtomicallyAndPreventsDuplicates() = runTest {
        val plan = repo.createPlannedPayment(
            profileId = "p1",
            transactionType = TransactionType.EXPENSE,
            amountMinorUnits = 2_500L,
            currencyCode = "INR",
            sourceAccountId = "a1",
            description = "Rent",
            isRecurring = false,
            startLocalDate = LocalDate.of(2026, 12, 1),
            reminderEnabled = true,
            reminderDaysBefore = 1,
            remindWhenOverdue = true
        ).getOrThrow()

        // Unpaid planned payment does not affect account balance
        assertEquals(10_000L, accounts["a1"]?.currentBalanceMinorUnits)
        val occ = dao.getOccurrencesForPlanOnce(plan.id).single().toDomain()
        assertEquals(PlannedOccurrenceDisplayState.OVERDUE, occ.displayState(LocalDate.of(2026, 12, 5)))
        assertTrue(scheduler.scheduled.containsKey(occ.id))

        // Mark paid by creating transaction
        val tx = repo.markOccurrencePaidByCreatingTransaction(
            occurrenceId = occ.id,
            profileId = "p1",
            amountMinorUnits = 2_500L,
            sourceAccountId = "a1",
            description = "Rent",
            transactionDateEpochMs = 1_000L
        ).getOrThrow()

        assertEquals(7_500L, accounts["a1"]?.currentBalanceMinorUnits)
        assertEquals(1, txs.size)
        assertEquals(tx.id, dao.getOccurrenceById(occ.id)?.linkedTransactionId)
        assertTrue(occ.id in scheduler.cancelled)

        // Duplicate payment attempt rejected
        assertTrue(
            repo.markOccurrencePaidByCreatingTransaction(
                occurrenceId = occ.id,
                profileId = "p1",
                amountMinorUnits = 2_500L,
                sourceAccountId = "a1",
                description = "Rent",
                transactionDateEpochMs = 1_000L
            ).isFailure
        )
    }

    @Test
    fun idempotentGeneration_editPreservesPaid_andLinkPreventsDoubleLink() = runTest {
        val plan = repo.createPlannedPayment(
            profileId = "p1",
            transactionType = TransactionType.TRANSFER,
            amountMinorUnits = 1_000L,
            currencyCode = "INR",
            sourceAccountId = "a1",
            destinationAccountId = "a2",
            destinationAmountMinorUnits = 1_000L,
            description = "Auto Save",
            isRecurring = true,
            startLocalDate = LocalDate.of(2026, 12, 1),
            recurrenceFrequency = RecurrenceFrequency.WEEKLY,
            recurrenceInterval = 1,
            reminderEnabled = true
        ).getOrThrow()

        // Repeated catch-up runs do not duplicate occurrences
        repo.generatePendingOccurrences(today = LocalDate.of(2026, 12, 10), horizonDays = 10).getOrThrow()
        val firstCount = dao.getOccurrencesForPlanOnce(plan.id).size
        val secondGenerated = repo.generatePendingOccurrences(today = LocalDate.of(2026, 12, 10), horizonDays = 10).getOrThrow()
        assertEquals(0, secondGenerated)
        assertEquals(firstCount, dao.getOccurrencesForPlanOnce(plan.id).size)

        // Link first occurrence to an existing posted transfer
        val existingTx = TransactionEntity(
            id = "tx-existing",
            transactionType = TransactionType.TRANSFER,
            transactionStatus = TransactionStatus.POSTED,
            amountMinorUnits = 1_000L,
            currencyCode = "INR",
            sourceAccountId = "a1",
            destinationAccountId = "a2",
            profileId = "p1",
            description = "Existing Transfer",
            transactionDateEpochMs = 500L,
            createdAtEpochMs = 500L,
            updatedAtEpochMs = 500L,
            destinationAmountMinorUnits = 1_000L,
            destinationCurrencyCode = "INR"
        )
        txs[existingTx.id] = existingTx

        val occs = dao.getOccurrencesForPlanOnce(plan.id)
        repo.markOccurrencePaidByLinkingTransaction(occs[0].id, "p1", existingTx.id).getOrThrow()
        // Linking the same transaction to another occurrence fails
        assertTrue(repo.markOccurrencePaidByLinkingTransaction(occs[1].id, "p1", existingTx.id).isFailure)

        // Editing schedule preserves PAID occurrence[0]
        repo.updatePlannedPayment(
            plannedPaymentId = plan.id,
            profileId = "p1",
            amountMinorUnits = 2_000L,
            sourceAccountId = "a1",
            destinationAccountId = "a2",
            destinationAmountMinorUnits = 2_000L,
            description = "Updated Save",
            startLocalDate = LocalDate.of(2026, 12, 1),
            recurrenceFrequency = RecurrenceFrequency.WEEKLY,
            recurrenceInterval = 1,
            reminderEnabled = true
        ).getOrThrow()

        val afterEdit = dao.getOccurrencesForPlanOnce(plan.id)
        assertEquals(PlannedOccurrenceStatus.PAID, afterEdit.first().status)
        assertEquals(1_000L, afterEdit.first().amountMinorUnits)

        // Cross-profile edit & cancel rejected
        assertTrue(repo.cancelSchedule(plan.id, "p2").isFailure)

        // Cancel stops schedule and cancels pending occurrences
        repo.cancelSchedule(plan.id, "p1").getOrThrow()
        assertEquals(PlannedScheduleStatus.CANCELLED, dao.getPlannedPaymentById(plan.id)?.scheduleStatus)
        assertTrue(dao.getOccurrencesForPlanOnce(plan.id).drop(1).all { it.status == PlannedOccurrenceStatus.CANCELLED })
    }

    @Test
    fun reminderTriggerCalculator_respectsStatusAndPermissions() {
        val zone = ZoneId.of("UTC")
        val plan = PlannedPayment(
            id = "p",
            profileId = "p1",
            transactionType = TransactionType.EXPENSE,
            amount = com.walletq.core.model.Money(100L, com.walletq.core.model.Currency.INR),
            sourceAccountId = "a1",
            description = "Test",
            isRecurring = false,
            startLocalDate = "2026-12-20",
            reminderEnabled = true,
            reminderDaysBefore = 2,
            remindWhenOverdue = true,
            scheduleStatus = PlannedScheduleStatus.ACTIVE,
            createdAtEpochMs = 100L,
            updatedAtEpochMs = 100L
        )
        val occ = PlannedPaymentOccurrence(
            id = "o",
            plannedPaymentId = "p",
            profileId = "p1",
            sequenceNumber = 0,
            dueLocalDate = "2026-12-20",
            amount = plan.amount,
            sourceAccountId = "a1",
            description = "Test",
            status = PlannedOccurrenceStatus.PENDING,
            createdAtEpochMs = 100L,
            updatedAtEpochMs = 100L
        )

        val dec15 = LocalDate.of(2026, 12, 15).atStartOfDay(zone).toInstant().toEpochMilli()
        assertNotNull(ReminderTriggerCalculator.computeTriggerEpochMs(plan, occ, dec15, zone))

        val paidOcc = occ.copy(status = PlannedOccurrenceStatus.PAID)
        assertNull(ReminderTriggerCalculator.computeTriggerEpochMs(plan, paidOcc, dec15, zone))
    }
}
