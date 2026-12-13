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
import com.walletq.core.model.ProfileType
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleProfileTagBackupTest {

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
        override suspend fun getTagCrossRefsForProfileOnce(profileId: String): List<TransactionTagCrossRef> {
            val tIds = tags.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            return tagCrossRefs.filter { it.tagId in tIds }
        }
        override suspend fun getAllTagCrossRefsOnce() = tagCrossRefs.toList()
        override suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>) { tagCrossRefs.addAll(crossRefs) }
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

        override suspend fun deleteTransactionTagCrossRefsForProfile(profileId: String) {
            val tIds = tags.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            val txIds = transactions.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            tagCrossRefs.removeIf { it.tagId in tIds || it.transactionId in txIds }
        }
        override suspend fun deleteTransactionTagsForProfile(profileId: String) {
            tags.entries.removeIf { it.value.profileId == profileId }
        }
        override suspend fun deleteLedgerEntriesForProfile(profileId: String) {
            val accIds = accounts.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            ledgerEntries.entries.removeIf { it.value.accountId in accIds }
        }
        override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {}
        override suspend fun deleteTransactionsForProfile(profileId: String) {
            transactions.entries.removeIf { it.value.profileId == profileId }
        }
        override suspend fun deleteBudgetsForProfile(profileId: String) {}
        override suspend fun deleteAccountsForProfile(profileId: String) {
            accounts.entries.removeIf { it.value.profileId == profileId }
        }
        override suspend fun clearParentCategoriesForProfile(profileId: String) {}
        override suspend fun deleteCustomCategoriesForProfile(profileId: String) {
            categories.entries.removeIf { it.value.profileId == profileId && !it.value.isSystemCategory }
        }
    }

    private fun preparedWithTags(schemaVersion: Int = 10, includeTags: Boolean = true): PreparedProfileImport {
        val payload = ProfileBackupPayload(
            formatVersion = 1,
            schemaVersion = schemaVersion,
            exportedAtEpochMs = 2_000L,
            profile = PortableProfileDto("p-src", "Source", ProfileType.PERSONAL.name, true, 100L, defaultCurrencyCode = "INR"),
            currencies = listOf(PortableCurrencyDto("INR", "Indian Rupee", "₹", 2, true)),
            exchangeRates = emptyList(),
            categories = listOf(
                PortableCategoryDto("cat-1", "Food", TransactionType.EXPENSE.name, "restaurant", "coral", null, "p-src", false, false, 100L)
            ),
            accounts = listOf(
                PortableAccountDto("acc-1", "p-src", "Wallet", AccountType.CASH.name, "INR", 10_000L, 9_000L, false, 100L)
            ),
            transactions = listOf(
                PortableTransactionDto(
                    id = "tx-1",
                    transactionType = TransactionType.EXPENSE.name,
                    transactionStatus = TransactionStatus.POSTED.name,
                    amountMinorUnits = 1_000L,
                    currencyCode = "INR",
                    sourceAccountId = "acc-1",
                    categoryId = "cat-1",
                    profileId = "p-src",
                    description = "Lunch",
                    transactionDateEpochMs = 500L,
                    createdAtEpochMs = 500L,
                    updatedAtEpochMs = 500L
                )
            ),
            ledgerEntries = listOf(
                PortableLedgerEntryDto("le-1", "tx-1", "acc-1", -1_000L, "INR", LedgerEntryType.DEBIT.name, 500L)
            ),
            budgets = emptyList(),
            budgetCategoryAllocations = emptyList(),
            tags = if (includeTags) listOf(
                PortableTransactionTagDto("tag-1", "p-src", "Medical", "medical", 100L, 100L, archivedAtEpochMs = 150L)
            ) else emptyList(),
            transactionTagCrossRefs = if (includeTags) listOf(
                PortableTransactionTagCrossRefDto("tx-1", "tag-1")
            ) else emptyList()
        )
        val validated = ProfileBackupValidator.validatePayload(payload)
        return PreparedProfileImport(
            validatedPayload = validated,
            sourceProfile = payload.profile,
            exportedAtEpochMs = payload.exportedAtEpochMs,
            currencyCodes = listOf("INR"),
            dependencyProblems = emptyList()
        )
    }

    @Test
    fun merge_isIdempotentForTags_andRemapsCollidingTagIds() = runTest {
        val store = Store()
        store.currencies["INR"] = CurrencyEntity("INR", "Indian Rupee", "₹", 2, true)
        store.profiles["p-target"] = ProfileEntity("p-target", "Target", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "INR")
        store.profiles["p-other"] = ProfileEntity("p-other", "Other", ProfileType.BUSINESS, false, 100L, defaultCurrencyCode = "INR")
        store.tags["tag-1"] = TransactionTagEntity("tag-1", "p-other", "OtherTag", "othertag", 100L, 100L)

        val importer = SingleProfileImporter(
            context = ContextWrapper(null),
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            backupDao = store,
            profileCleanupDao = store
        )

        val prepared = preparedWithTags()
        importer.executeImport(prepared, ProfileImportStrategy.MERGE, "p-target", null, onProgress = { _, _ -> }).getOrThrow()

        val targetTags = store.tags.values.filter { it.profileId == "p-target" }
        assertEquals(1, targetTags.size)
        assertNotEquals("tag-1", targetTags.single().id)
        assertEquals(150L, targetTags.single().archivedAtEpochMs)
        assertEquals(1, store.tagCrossRefs.count { it.tagId == targetTags.single().id })
        // Other profile tag untouched
        assertEquals("p-other", store.tags["tag-1"]?.profileId)

        // Repeated merge is idempotent: no duplicate tag or cross-ref created
        importer.executeImport(prepared, ProfileImportStrategy.MERGE, "p-target", null, onProgress = { _, _ -> }).getOrThrow()
        assertEquals(1, store.tags.values.count { it.profileId == "p-target" })
        assertEquals(1, store.tagCrossRefs.size)
    }

    @Test
    fun overrideAndRename_andV9BackwardCompatibility() = runTest {
        val store = Store()
        store.currencies["INR"] = CurrencyEntity("INR", "Indian Rupee", "₹", 2, true)
        store.profiles["p-target"] = ProfileEntity("p-target", "Target", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "INR")
        store.profiles["p-other"] = ProfileEntity("p-other", "Other", ProfileType.BUSINESS, false, 100L, defaultCurrencyCode = "INR")
        store.tags["old-target-tag"] = TransactionTagEntity("old-target-tag", "p-target", "Old", "old", 100L, 100L)
        store.tags["other-tag"] = TransactionTagEntity("other-tag", "p-other", "KeepMe", "keepme", 100L, 100L)

        val importer = SingleProfileImporter(
            context = ContextWrapper(null),
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            },
            backupDao = store,
            profileCleanupDao = store
        )

        // Override replaces target tags but preserves other profile tags
        importer.executeImport(preparedWithTags(), ProfileImportStrategy.OVERRIDE, "p-target", null, onProgress = { _, _ -> }).getOrThrow()
        assertTrue(store.tags.values.none { it.id == "old-target-tag" })
        assertTrue(store.tags.containsKey("other-tag"))
        assertEquals(1, store.tags.values.count { it.profileId == "p-target" })

        // Rename creates fresh UUIDs for tags & cross-refs
        val renamed = importer.executeImport(preparedWithTags(), ProfileImportStrategy.RENAME, null, "Cloned", onProgress = { _, _ -> }).getOrThrow()
        assertEquals(1, store.tags.values.count { it.profileId == renamed.targetProfileId })

        // v1.1.0 (schema v9) backup without tags deserializes & imports cleanly
        val v9Json = """
            {"formatVersion":1,"schemaVersion":9,"exportedAtEpochMs":2000,"profile":{"id":"p9","name":"Legacy","type":"PERSONAL","isDefault":true,"createdAtEpochMs":100},"currencies":[{"code":"INR","displayName":"Indian Rupee","symbol":"₹","decimalPlaces":2,"isDefaultReporting":true}],"exchangeRates":[],"categories":[],"accounts":[],"transactions":[],"ledgerEntries":[],"budgets":[],"budgetCategoryAllocations":[]}
        """.trimIndent().toByteArray()
        val parsedV9 = ProfileBackupPayload.fromJsonBytes(v9Json)
        val validatedV9 = ProfileBackupValidator.validatePayload(parsedV9)
        assertTrue(validatedV9.tags.isEmpty())
        assertTrue(validatedV9.tagCrossRefs.isEmpty())
    }
}
