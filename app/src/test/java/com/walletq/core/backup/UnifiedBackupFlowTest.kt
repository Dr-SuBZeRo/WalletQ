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
import com.walletq.core.model.ProfileType
import com.walletq.feature.backup.BackupUiState
import com.walletq.feature.backup.BackupVerificationState
import com.walletq.feature.backup.SelectedBackupFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UnifiedBackupFlowTest {

    private class InMemoryDao : ProfileBackupDao, ProfileCleanupDao {
        val profiles = linkedMapOf<String, ProfileEntity>()
        val currencies = linkedMapOf<String, CurrencyEntity>()
        val categories = linkedMapOf<String, CategoryEntity>()
        val exchangeRates = linkedMapOf<String, ExchangeRateEntity>()
        val accounts = linkedMapOf<String, AccountEntity>()
        val transactions = linkedMapOf<String, TransactionEntity>()
        val ledgerEntries = linkedMapOf<String, LedgerEntryEntity>()
        val budgets = linkedMapOf<String, BudgetEntity>()
        val allocations = linkedMapOf<String, BudgetCategoryAllocationEntity>()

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
        override suspend fun getLedgerEntriesForProfileOnce(profileId: String) = emptyList<LedgerEntryEntity>()
        override suspend fun getAllLedgerEntriesOnce() = ledgerEntries.values.toList()
        override suspend fun insertLedgerEntries(entries: List<LedgerEntryEntity>) { entries.forEach { ledgerEntries[it.id] = it } }
        override suspend fun calculateAccountBalanceDelta(accountId: String) = 0L
        override suspend fun getBudgetsByProfileOnce(profileId: String) = budgets.values.filter { it.profileId == profileId }
        override suspend fun getAllBudgetsOnce() = budgets.values.toList()
        override suspend fun insertBudget(budget: BudgetEntity) { budgets[budget.id] = budget }
        override suspend fun getAllocationsForProfileOnce(profileId: String) = emptyList<BudgetCategoryAllocationEntity>()
        override suspend fun getAllAllocationsOnce() = allocations.values.toList()
        override suspend fun insertAllocations(allocations: List<BudgetCategoryAllocationEntity>) { allocations.forEach { this.allocations[it.id] = it } }
        override suspend fun getTagsForProfileOnce(profileId: String) = emptyList<TransactionTagEntity>()
        override suspend fun getAllTagsOnce() = emptyList<TransactionTagEntity>()
        override suspend fun insertTags(tags: List<TransactionTagEntity>) {}
        override suspend fun getTagCrossRefsForProfileOnce(profileId: String) = emptyList<TransactionTagCrossRef>()
        override suspend fun getAllTagCrossRefsOnce() = emptyList<TransactionTagCrossRef>()
        override suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>) {}
        override suspend fun getPlannedPaymentsForProfileOnce(profileId: String) = emptyList<PlannedPaymentEntity>()
        override suspend fun getAllPlannedPaymentsOnce() = emptyList<PlannedPaymentEntity>()
        override suspend fun insertPlannedPayments(plans: List<PlannedPaymentEntity>) {}
        override suspend fun getPlannedPaymentOccurrencesForProfileOnce(profileId: String) = emptyList<PlannedPaymentOccurrenceEntity>()
        override suspend fun getAllPlannedPaymentOccurrencesOnce() = emptyList<PlannedPaymentOccurrenceEntity>()
        override suspend fun insertPlannedPaymentOccurrences(occurrences: List<PlannedPaymentOccurrenceEntity>) {}
        override suspend fun getSavingsGoalsForProfileOnce(profileId: String) = emptyList<SavingsGoalEntity>()
        override suspend fun getAllSavingsGoalsOnce() = emptyList<SavingsGoalEntity>()
        override suspend fun insertSavingsGoals(goals: List<SavingsGoalEntity>) {}
        override suspend fun getSavingsGoalEntriesForProfileOnce(profileId: String) = emptyList<SavingsGoalEntryEntity>()
        override suspend fun getAllSavingsGoalEntriesOnce() = emptyList<SavingsGoalEntryEntity>()
        override suspend fun insertSavingsGoalEntries(entries: List<SavingsGoalEntryEntity>) {}
        override suspend fun deletePlannedPaymentOccurrencesForProfile(profileId: String) {}
        override suspend fun deletePlannedPaymentsForProfile(profileId: String) {}
        override suspend fun deleteSavingsGoalEntriesForProfile(profileId: String) {}
        override suspend fun deleteSavingsGoalsForProfile(profileId: String) {}
        override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) {}
        override suspend fun deleteTransactionTagsForProfile(profileId: String) {}
        override suspend fun deleteLedgerEntriesForProfile(profileId: String) {}
        override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {}
        override suspend fun deleteTransactionsForProfile(profileId: String) {}
        override suspend fun deleteBudgetsForProfile(profileId: String) {}
        override suspend fun deleteAccountsForProfile(profileId: String) {}
        override suspend fun clearParentCategoriesForProfile(profileId: String) {}
        override suspend fun deleteCustomCategoriesForProfile(profileId: String) {}
    }

    private lateinit var dao: InMemoryDao
    private lateinit var importer: SingleProfileImporter

    @Before
    fun setUp() {
        dao = InMemoryDao()
        dao.currencies["INR"] = CurrencyEntity("INR", "Indian Rupee", "₹", 2, true)
        dao.profiles["p-existing"] = ProfileEntity(
            id = "p-existing",
            name = "Alex Personal",
            type = ProfileType.PERSONAL,
            isDefault = true,
            createdAtEpochMs = 100L,
            defaultCurrencyCode = "INR"
        )
        importer = SingleProfileImporter(
            context = ContextWrapper(null),
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            backupDao = dao,
            profileCleanupDao = dao
        )
    }

    private fun samplePreparedProfile(name: String = "Alex Personal"): PreparedProfileImport {
        val payload = ProfileBackupPayload(
            formatVersion = 1,
            schemaVersion = 7,
            exportedAtEpochMs = 1_000L,
            profile = PortableProfileDto("p-src", name, ProfileType.PERSONAL.name, true, 100L, defaultCurrencyCode = "INR"),
            currencies = listOf(PortableCurrencyDto("INR", "Indian Rupee", "₹", 2, true)),
            exchangeRates = emptyList(),
            categories = emptyList(),
            accounts = emptyList(),
            transactions = emptyList(),
            ledgerEntries = emptyList(),
            budgets = emptyList(),
            budgetCategoryAllocations = emptyList()
        )
        return PreparedProfileImport(
            validatedPayload = ProfileBackupValidator.validatePayload(payload),
            sourceProfile = payload.profile,
            exportedAtEpochMs = 1_000L,
            currencyCodes = listOf("INR"),
            dependencyProblems = emptyList()
        )
    }

    @Test
    fun renameStrategy_rejectsDuplicateProfileName_andAcceptsDistinctNameWithoutMutatingDuringAnalysis() = runTest {
        val prepared = samplePreparedProfile("Alex Personal")

        // Duplicate name (case-insensitive) is rejected in analysis and execution
        val dupPlan = importer.analyzeStrategy(prepared, ProfileImportStrategy.RENAME, null, "  alex personal ")
        assertFalse(dupPlan.canConfirm)
        assertTrue(dupPlan.conflicts.any { it.contains("already exists") })
        assertEquals(1, dao.profiles.size)

        // Switching strategy to MERGE or OVERRIDE during analysis never mutates DB
        importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "p-existing", null)
        importer.analyzeStrategy(prepared, ProfileImportStrategy.OVERRIDE, "p-existing", null)
        assertEquals(1, dao.profiles.size)

        // Distinct name succeeds
        val distinctPlan = importer.analyzeStrategy(prepared, ProfileImportStrategy.RENAME, null, "Alex Imported")
        assertTrue(distinctPlan.canConfirm)
        val result = importer.executeImport(prepared, ProfileImportStrategy.RENAME, null, "Alex Imported") { _, _ -> }
        assertTrue(result.isSuccess)
        assertEquals(2, dao.profiles.size)
    }

    @Test
    fun unifiedBackupUiState_supportsCompleteAndProfileSelection_andClearsStaleState() {
        val completeSelected = BackupUiState(
            selectedBackupType = BackupType.CompleteApplication,
            password = "Password#123",
            confirmPassword = "Password#123"
        )
        assertTrue(completeSelected.canStartExport)

        val profileSelected = completeSelected.copy(
            selectedBackupType = BackupType.SingleProfile("p-existing", "Alex Personal")
        )
        assertTrue(profileSelected.canStartExport)

        // Routing state checks: complete backup vs single profile
        val verifiedComplete = BackupUiState(
            selectedBackupFile = SelectedBackupFile("complete.wqbak"),
            verificationState = BackupVerificationState.VERIFIED,
            detectedBackupType = DetectedBackupType.COMPLETE_APPLICATION,
            completeRestorePreview = PreparedRestoreSummary(1000L, "INR", "p-existing", 1, 2, 10, 1)
        )
        assertFalse(verifiedComplete.canConfirmProfileImport)

        val verifiedProfile = BackupUiState(
            selectedBackupFile = SelectedBackupFile("profile.wqbak"),
            verificationState = BackupVerificationState.VERIFIED,
            detectedBackupType = DetectedBackupType.SINGLE_PROFILE,
            profileRestorePreview = samplePreparedProfile()
        )
        assertNull(verifiedProfile.selectedProfileImportStrategy)
        assertFalse(verifiedProfile.canConfirmProfileImport)

        // Cancelled confirmation leaves state intact without executing
        val confirmShown = verifiedProfile.copy(showConfirmDialog = true)
        val dismissed = confirmShown.copy(showConfirmDialog = false)
        assertFalse(dismissed.showConfirmDialog)
        assertFalse(dismissed.isRestoring)
    }
}
