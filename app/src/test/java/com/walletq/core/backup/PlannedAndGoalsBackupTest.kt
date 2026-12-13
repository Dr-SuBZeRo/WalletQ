package com.walletq.core.backup

import android.content.ContextWrapper
import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.ProfileBackupDao
import com.walletq.core.database.dao.ProfileCleanupDao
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
import com.walletq.core.model.AccountType
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedScheduleStatus
import com.walletq.core.model.ProfileType
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.SavingsGoalEntryType
import com.walletq.core.model.SavingsGoalStatus
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannedAndGoalsBackupTest {

    private class Store : ProfileBackupDao, ProfileCleanupDao {
        val profiles = linkedMapOf<String, ProfileEntity>()
        val currencies = linkedMapOf<String, CurrencyEntity>()
        val categories = linkedMapOf<String, CategoryEntity>()
        val exchangeRates = linkedMapOf<String, ExchangeRateEntity>()
        val accounts = linkedMapOf<String, AccountEntity>()
        val transactions = linkedMapOf<String, TransactionEntity>()
        val ledgerEntries = linkedMapOf<String, LedgerEntryEntity>()
        val budgets = linkedMapOf<String, BudgetEntity>()
        val allocations = linkedMapOf<String, BudgetCategoryAllocationEntity>()
        val tags = linkedMapOf<String, TransactionTagEntity>()
        val tagCrossRefs = linkedSetOf<TransactionTagCrossRef>()
        val plannedPayments = linkedMapOf<String, PlannedPaymentEntity>()
        val plannedOccurrences = linkedMapOf<String, PlannedPaymentOccurrenceEntity>()
        val savingsGoals = linkedMapOf<String, SavingsGoalEntity>()
        val savingsEntries = linkedMapOf<String, SavingsGoalEntryEntity>()

        override suspend fun getProfileById(id: String) = profiles[id]
        override suspend fun getAllProfilesOnce() = profiles.values.toList()
        override suspend fun insertProfile(profile: ProfileEntity) { profiles[profile.id] = profile }
        override suspend fun updateProfile(profile: ProfileEntity) { profiles[profile.id] = profile }
        override suspend fun getAccountsByProfileOnce(profileId: String) = accounts.values.filter { it.profileId == profileId }
        override suspend fun getAllAccountsOnce() = accounts.values.toList()
        override suspend fun insertAccount(account: AccountEntity) { accounts[account.id] = account }
        override suspend fun updateAccountCurrentBalance(id: String, balance: Long) {
            accounts[id] = requireNotNull(accounts[id]).copy(currentBalanceMinorUnits = balance)
        }
        override suspend fun getCustomCategoriesForProfileOnce(profileId: String) = categories.values.filter { it.profileId == profileId }
        override suspend fun getSystemCategoriesOnce() = categories.values.filter { it.isSystemCategory }
        override suspend fun getAllCategoriesOnce() = categories.values.toList()
        override suspend fun insertCategory(category: CategoryEntity) { categories[category.id] = category }
        override suspend fun getAllCurrenciesOnce() = currencies.values.toList()
        override suspend fun getAllRatesOnce() = exchangeRates.values.toList()
        override suspend fun insertRates(rates: List<ExchangeRateEntity>) { rates.forEach { exchangeRates[it.id] = it } }
        override suspend fun getTransactionsByProfileOnce(profileId: String) = transactions.values.filter { it.profileId == profileId }
        override suspend fun getAllTransactionsOnce() = transactions.values.toList()
        override suspend fun insertTransactions(transactions: List<TransactionEntity>) { transactions.forEach { this.transactions[it.id] = it } }
        override suspend fun getLedgerEntriesForProfileOnce(profileId: String): List<LedgerEntryEntity> {
            val accIds = accounts.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            return ledgerEntries.values.filter { it.accountId in accIds }
        }
        override suspend fun getAllLedgerEntriesOnce() = ledgerEntries.values.toList()
        override suspend fun insertLedgerEntries(entries: List<LedgerEntryEntity>) { entries.forEach { ledgerEntries[it.id] = it } }
        override suspend fun calculateAccountBalanceDelta(accountId: String) =
            ledgerEntries.values.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }
        override suspend fun getBudgetsByProfileOnce(profileId: String) = budgets.values.filter { it.profileId == profileId }
        override suspend fun getAllBudgetsOnce() = budgets.values.toList()
        override suspend fun insertBudget(budget: BudgetEntity) { budgets[budget.id] = budget }
        override suspend fun getAllocationsForProfileOnce(profileId: String): List<BudgetCategoryAllocationEntity> {
            val bIds = budgets.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            return allocations.values.filter { it.budgetId in bIds }
        }
        override suspend fun getAllAllocationsOnce() = allocations.values.toList()
        override suspend fun insertAllocations(allocations: List<BudgetCategoryAllocationEntity>) { allocations.forEach { this.allocations[it.id] = it } }
        override suspend fun getTagsForProfileOnce(profileId: String) = tags.values.filter { it.profileId == profileId }
        override suspend fun getAllTagsOnce() = tags.values.toList()
        override suspend fun insertTags(tags: List<TransactionTagEntity>) { tags.forEach { this.tags[it.id] = it } }
        override suspend fun getTagCrossRefsForProfileOnce(profileId: String) = tagCrossRefs.toList()
        override suspend fun getAllTagCrossRefsOnce() = tagCrossRefs.toList()
        override suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>) { tagCrossRefs.addAll(crossRefs) }

        override suspend fun getPlannedPaymentsForProfileOnce(profileId: String) = plannedPayments.values.filter { it.profileId == profileId }
        override suspend fun getAllPlannedPaymentsOnce() = plannedPayments.values.toList()
        override suspend fun insertPlannedPayments(plans: List<PlannedPaymentEntity>) { plans.forEach { plannedPayments[it.id] = it } }
        override suspend fun getPlannedPaymentOccurrencesForProfileOnce(profileId: String) = plannedOccurrences.values.filter { it.profileId == profileId }
        override suspend fun getAllPlannedPaymentOccurrencesOnce() = plannedOccurrences.values.toList()
        override suspend fun insertPlannedPaymentOccurrences(occurrences: List<PlannedPaymentOccurrenceEntity>) { occurrences.forEach { plannedOccurrences[it.id] = it } }
        override suspend fun getSavingsGoalsForProfileOnce(profileId: String) = savingsGoals.values.filter { it.profileId == profileId }
        override suspend fun getAllSavingsGoalsOnce() = savingsGoals.values.toList()
        override suspend fun insertSavingsGoals(goals: List<SavingsGoalEntity>) { goals.forEach { savingsGoals[it.id] = it } }
        override suspend fun getSavingsGoalEntriesForProfileOnce(profileId: String) = savingsEntries.values.filter { it.profileId == profileId }
        override suspend fun getAllSavingsGoalEntriesOnce() = savingsEntries.values.toList()
        override suspend fun insertSavingsGoalEntries(entries: List<SavingsGoalEntryEntity>) { entries.forEach { savingsEntries[it.id] = it } }

        override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) {}
        override suspend fun deleteTransactionTagsForProfile(profileId: String) { tags.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun deletePlannedPaymentOccurrencesForProfile(profileId: String) { plannedOccurrences.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun deletePlannedPaymentsForProfile(profileId: String) { plannedPayments.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun deleteSavingsGoalEntriesForProfile(profileId: String) { savingsEntries.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun deleteSavingsGoalsForProfile(profileId: String) { savingsGoals.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun deleteLedgerEntriesForProfile(profileId: String) {
            val accIds = accounts.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            ledgerEntries.entries.removeIf { it.value.accountId in accIds }
        }
        override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {}
        override suspend fun deleteTransactionsForProfile(profileId: String) { transactions.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun deleteBudgetsForProfile(profileId: String) {}
        override suspend fun deleteAccountsForProfile(profileId: String) { accounts.entries.removeIf { it.value.profileId == profileId } }
        override suspend fun clearParentCategoriesForProfile(profileId: String) {}
        override suspend fun deleteCustomCategoriesForProfile(profileId: String) { categories.entries.removeIf { it.value.profileId == profileId && !it.value.isSystemCategory } }
    }

    private fun samplePreparedV11(): PreparedProfileImport {
        val payload = ProfileBackupPayload(
            formatVersion = 1,
            schemaVersion = 11,
            exportedAtEpochMs = 2_000L,
            profile = PortableProfileDto("p-src", "Source", ProfileType.PERSONAL.name, true, 100L, defaultCurrencyCode = "INR"),
            currencies = listOf(PortableCurrencyDto("INR", "Indian Rupee", "₹", 2, true)),
            exchangeRates = emptyList(),
            categories = listOf(PortableCategoryDto("cat-1", "Bills", TransactionType.EXPENSE.name, "receipt", "coral", null, "p-src", false, false, 100L)),
            accounts = listOf(PortableAccountDto("acc-1", "p-src", "Bank", AccountType.BANK.name, "INR", 10_000L, 9_000L, false, 100L)),
            transactions = listOf(
                PortableTransactionDto("tx-1", TransactionType.EXPENSE.name, TransactionStatus.POSTED.name, 1_000L, "INR", "acc-1", null, "cat-1", "p-src", "Internet", null, 500L, 500L, 500L)
            ),
            ledgerEntries = listOf(PortableLedgerEntryDto("le-1", "tx-1", "acc-1", -1_000L, "INR", LedgerEntryType.DEBIT.name, 500L)),
            budgets = emptyList(),
            budgetCategoryAllocations = emptyList(),
            plannedPayments = listOf(
                PortablePlannedPaymentDto("plan-1", "p-src", TransactionType.EXPENSE.name, 1_000L, "INR", "acc-1", null, "cat-1", null, null, null, "Internet", null, true, "2026-12-01", null, RecurrenceFrequency.MONTHLY.name, 1, 1, "2027-01-01", true, 1, true, PlannedScheduleStatus.ACTIVE.name, 100L, 100L)
            ),
            plannedPaymentOccurrences = listOf(
                PortablePlannedPaymentOccurrenceDto("occ-1", "plan-1", "p-src", 0, "2026-12-01", 1_000L, "INR", "acc-1", null, "cat-1", null, null, null, "Internet", null, PlannedOccurrenceStatus.PAID.name, "tx-1", 500L, null, null, 100L, 500L)
            ),
            savingsGoals = listOf(
                PortableSavingsGoalDto("goal-1", "p-src", "Emergency", 50_000L, "INR", "2027-12-31", null, "acc-1", SavingsGoalStatus.ACTIVE.name, 100L, 100L)
            ),
            savingsGoalEntries = listOf(
                PortableSavingsGoalEntryDto("ge-1", "goal-1", "p-src", SavingsGoalEntryType.CONTRIBUTION.name, 5_000L, "INR", null, null, null, 500L, "Init", null, "acc-1", null, false, null, 500L, 500L)
            )
        )
        val validated = ProfileBackupValidator.validatePayload(payload)
        return PreparedProfileImport(validated, payload.profile, payload.exportedAtEpochMs, listOf("INR"), emptyList())
    }

    @Test
    fun mergeIdempotency_overrideIsolation_andRenameRemapping() = runTest {
        val store = Store()
        store.currencies["INR"] = CurrencyEntity("INR", "Indian Rupee", "₹", 2, true)
        store.profiles["p-target"] = ProfileEntity("p-target", "Target", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "INR")
        store.profiles["p-other"] = ProfileEntity("p-other", "Other", ProfileType.BUSINESS, false, 100L, defaultCurrencyCode = "INR")
        // Colliding plan ID in other profile
        store.plannedPayments["plan-1"] = PlannedPaymentEntity("plan-1", "p-other", TransactionType.EXPENSE, 500L, "INR", "other-acc", description = "Other", isRecurring = false, startLocalDate = "2026-12-01", createdAtEpochMs = 100L, updatedAtEpochMs = 100L)

        val importer = SingleProfileImporter(
            context = ContextWrapper(null),
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            backupDao = store,
            profileCleanupDao = store
        )

        val prepared = samplePreparedV11()
        importer.executeImport(prepared, ProfileImportStrategy.MERGE, "p-target", null, onProgress = { _, _ -> }).getOrThrow()

        val targetPlans = store.plannedPayments.values.filter { it.profileId == "p-target" }
        assertEquals(1, targetPlans.size)
        assertNotEquals("plan-1", targetPlans.single().id)
        assertEquals(1, store.plannedOccurrences.values.count { it.profileId == "p-target" })
        assertEquals(1, store.savingsGoals.values.count { it.profileId == "p-target" })
        assertEquals(1, store.savingsEntries.values.count { it.profileId == "p-target" })

        // Repeated merge is idempotent
        importer.executeImport(prepared, ProfileImportStrategy.MERGE, "p-target", null, onProgress = { _, _ -> }).getOrThrow()
        assertEquals(1, store.plannedPayments.values.count { it.profileId == "p-target" })
        assertEquals(1, store.plannedOccurrences.values.count { it.profileId == "p-target" })
        assertEquals(1, store.savingsGoals.values.count { it.profileId == "p-target" })
        assertEquals(1, store.savingsEntries.values.count { it.profileId == "p-target" })

        // Override preserves p-other
        importer.executeImport(prepared, ProfileImportStrategy.OVERRIDE, "p-target", null, onProgress = { _, _ -> }).getOrThrow()
        assertTrue(store.plannedPayments.containsKey("plan-1"))
        assertEquals("p-other", store.plannedPayments["plan-1"]?.profileId)

        // Rename remaps all IDs under new profile
        val renamed = importer.executeImport(prepared, ProfileImportStrategy.RENAME, null, "Cloned V11", onProgress = { _, _ -> }).getOrThrow()
        assertEquals(1, store.plannedPayments.values.count { it.profileId == renamed.targetProfileId })
        assertEquals(1, store.savingsGoals.values.count { it.profileId == renamed.targetProfileId })
    }
}
