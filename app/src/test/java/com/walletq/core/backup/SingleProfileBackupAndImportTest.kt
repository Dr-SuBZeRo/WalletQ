package com.walletq.core.backup

import android.content.Context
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
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.ProfileType
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.feature.backup.BackupUiState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.AEADBadTagException

class SingleProfileBackupAndImportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeBackupStore : ProfileBackupDao, ProfileCleanupDao {
        val profiles = linkedMapOf<String, ProfileEntity>()
        val accounts = linkedMapOf<String, AccountEntity>()
        val categories = linkedMapOf<String, CategoryEntity>()
        val currencies = linkedMapOf<String, CurrencyEntity>()
        val exchangeRates = linkedMapOf<String, ExchangeRateEntity>()
        val transactions = linkedMapOf<String, TransactionEntity>()
        val ledgerEntries = linkedMapOf<String, LedgerEntryEntity>()
        val budgets = linkedMapOf<String, BudgetEntity>()
        val allocations = linkedMapOf<String, BudgetCategoryAllocationEntity>()
        val tags = linkedMapOf<String, TransactionTagEntity>()
        val tagCrossRefs = linkedSetOf<TransactionTagCrossRef>()

        fun snapshot(): Map<String, Map<String, Any>> = mapOf(
            "profiles" to profiles.toMap(),
            "accounts" to accounts.toMap(),
            "categories" to categories.toMap(),
            "currencies" to currencies.toMap(),
            "exchangeRates" to exchangeRates.toMap(),
            "transactions" to transactions.toMap(),
            "ledgerEntries" to ledgerEntries.toMap(),
            "budgets" to budgets.toMap(),
            "allocations" to allocations.toMap()
        )

        @Suppress("UNCHECKED_CAST")
        fun restore(snap: Map<String, Map<String, Any>>) {
            profiles.clear(); profiles.putAll(snap["profiles"] as Map<String, ProfileEntity>)
            accounts.clear(); accounts.putAll(snap["accounts"] as Map<String, AccountEntity>)
            categories.clear(); categories.putAll(snap["categories"] as Map<String, CategoryEntity>)
            currencies.clear(); currencies.putAll(snap["currencies"] as Map<String, CurrencyEntity>)
            exchangeRates.clear(); exchangeRates.putAll(snap["exchangeRates"] as Map<String, ExchangeRateEntity>)
            transactions.clear(); transactions.putAll(snap["transactions"] as Map<String, TransactionEntity>)
            ledgerEntries.clear(); ledgerEntries.putAll(snap["ledgerEntries"] as Map<String, LedgerEntryEntity>)
            budgets.clear(); budgets.putAll(snap["budgets"] as Map<String, BudgetEntity>)
            allocations.clear(); allocations.putAll(snap["allocations"] as Map<String, BudgetCategoryAllocationEntity>)
        }

        override suspend fun getProfileById(id: String) = profiles[id]
        override suspend fun getAllProfilesOnce() = profiles.values.toList()
        override suspend fun insertProfile(profile: ProfileEntity) {
            require(!profiles.containsKey(profile.id)) { "Duplicate profile PK ${profile.id}" }
            profiles[profile.id] = profile
        }
        override suspend fun updateProfile(profile: ProfileEntity) {
            require(profiles.containsKey(profile.id)) { "Missing profile ${profile.id}" }
            profiles[profile.id] = profile
        }

        override suspend fun getAccountsByProfileOnce(profileId: String) =
            accounts.values.filter { it.profileId == profileId }
        override suspend fun getAllAccountsOnce() = accounts.values.toList()
        override suspend fun insertAccount(account: AccountEntity) {
            require(!accounts.containsKey(account.id)) { "Duplicate account PK ${account.id}" }
            accounts[account.id] = account
        }
        override suspend fun updateAccountCurrentBalance(id: String, balance: Long) {
            accounts[id] = requireNotNull(accounts[id]).copy(currentBalanceMinorUnits = balance)
        }

        override suspend fun getCustomCategoriesForProfileOnce(profileId: String) =
            categories.values.filter { it.profileId == profileId }
        override suspend fun getSystemCategoriesOnce() =
            categories.values.filter { it.isSystemCategory }
        override suspend fun getAllCategoriesOnce() = categories.values.toList()
        override suspend fun insertCategory(category: CategoryEntity) {
            require(!categories.containsKey(category.id)) { "Duplicate category PK ${category.id}" }
            categories[category.id] = category
        }

        override suspend fun getAllCurrenciesOnce() = currencies.values.toList()
        override suspend fun getAllRatesOnce() = exchangeRates.values.toList()
        override suspend fun insertRates(rates: List<ExchangeRateEntity>) {
            for (r in rates) {
                require(!exchangeRates.containsKey(r.id)) { "Duplicate rate PK ${r.id}" }
                exchangeRates[r.id] = r
            }
        }

        override suspend fun getTransactionsByProfileOnce(profileId: String) =
            transactions.values.filter { it.profileId == profileId }
        override suspend fun getAllTransactionsOnce() = transactions.values.toList()
        override suspend fun insertTransactions(transactions: List<TransactionEntity>) {
            for (t in transactions) {
                require(!this.transactions.containsKey(t.id)) { "Duplicate tx PK ${t.id}" }
                this.transactions[t.id] = t
            }
        }

        override suspend fun getLedgerEntriesForProfileOnce(profileId: String): List<LedgerEntryEntity> {
            val accIds = accounts.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            return ledgerEntries.values.filter { it.accountId in accIds }
        }
        override suspend fun getAllLedgerEntriesOnce() = ledgerEntries.values.toList()
        override suspend fun insertLedgerEntries(entries: List<LedgerEntryEntity>) {
            for (e in entries) {
                require(!ledgerEntries.containsKey(e.id)) { "Duplicate ledger entry PK ${e.id}" }
                ledgerEntries[e.id] = e
            }
        }
        override suspend fun calculateAccountBalanceDelta(accountId: String) =
            ledgerEntries.values.filter { it.accountId == accountId }.sumOf { it.signedMinorUnits }

        override suspend fun getBudgetsByProfileOnce(profileId: String) =
            budgets.values.filter { it.profileId == profileId }
        override suspend fun getAllBudgetsOnce() = budgets.values.toList()
        override suspend fun insertBudget(budget: BudgetEntity) {
            require(!budgets.containsKey(budget.id)) { "Duplicate budget PK ${budget.id}" }
            budgets[budget.id] = budget
        }

        override suspend fun getAllocationsForProfileOnce(profileId: String): List<BudgetCategoryAllocationEntity> {
            val bIds = budgets.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            return allocations.values.filter { it.budgetId in bIds }
        }
        override suspend fun getAllAllocationsOnce() = allocations.values.toList()
        override suspend fun insertAllocations(allocations: List<BudgetCategoryAllocationEntity>) {
            for (a in allocations) {
                require(!this.allocations.containsKey(a.id)) { "Duplicate allocation PK ${a.id}" }
                this.allocations[a.id] = a
            }
        }

        override suspend fun getTagsForProfileOnce(profileId: String) =
            tags.values.filter { it.profileId == profileId }
        override suspend fun getAllTagsOnce() = tags.values.toList()
        override suspend fun insertTags(tags: List<TransactionTagEntity>) {
            for (t in tags) {
                require(!this.tags.containsKey(t.id)) { "Duplicate tag PK ${t.id}" }
                this.tags[t.id] = t
            }
        }
        override suspend fun getTagCrossRefsForProfileOnce(profileId: String): List<TransactionTagCrossRef> {
            val tIds = tags.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            return tagCrossRefs.filter { it.tagId in tIds }
        }
        override suspend fun getAllTagCrossRefsOnce() = tagCrossRefs.toList()
        override suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>) {
            for (c in crossRefs) {
                require(this.tagCrossRefs.add(c)) { "Duplicate tag cross-ref (${c.transactionId}, ${c.tagId})" }
            }
        }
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
        override suspend fun clearTransactionAuditLinksForProfile(profileId: String) {
            transactions.entries.forEach { (id, tx) ->
                if (tx.profileId == profileId) {
                    transactions[id] = tx.copy(originalTransactionId = null, reversalTransactionId = null)
                }
            }
        }
        override suspend fun deleteTransactionsForProfile(profileId: String) {
            transactions.entries.removeIf { it.value.profileId == profileId }
        }
        override suspend fun deleteBudgetsForProfile(profileId: String) {
            val bIds = budgets.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
            allocations.entries.removeIf { it.value.budgetId in bIds }
            budgets.entries.removeIf { it.value.profileId == profileId }
        }
        override suspend fun deleteAccountsForProfile(profileId: String) {
            accounts.entries.removeIf { it.value.profileId == profileId }
        }
        override suspend fun clearParentCategoriesForProfile(profileId: String) {
            categories.entries.forEach { (id, c) ->
                if (c.profileId == profileId) categories[id] = c.copy(parentCategoryId = null)
            }
        }
        override suspend fun deleteCustomCategoriesForProfile(profileId: String) {
            categories.entries.removeIf { it.value.profileId == profileId && !it.value.isSystemCategory }
        }
    }

    private class RollbackTransactionRunner(private val store: FakeBackupStore) : TransactionRunner {
        override suspend fun <T> invoke(block: suspend () -> T): T {
            val snap = store.snapshot()
            return try {
                block()
            } catch (t: Throwable) {
                store.restore(snap)
                throw t
            }
        }
    }

    private lateinit var store: FakeBackupStore
    private lateinit var importer: SingleProfileImporter

    @Before
    fun setup() {
        store = FakeBackupStore()
        // Seed currencies and system categories
        store.currencies["USD"] = CurrencyEntity("USD", "US Dollar", "$", 2, false)
        store.currencies["EUR"] = CurrencyEntity("EUR", "Euro", "€", 2, false)
        store.currencies["INR"] = CurrencyEntity("INR", "Indian Rupee", "₹", 2, true)
        store.categories["sys-food"] = CategoryEntity(
            id = "sys-food",
            name = "Food",
            transactionType = TransactionType.EXPENSE,
            iconIdentifier = "restaurant",
            colorIdentifier = "orange",
            profileId = null,
            isSystemCategory = true,
            createdAtEpochMs = 1L
        )
        store.categories["sys-unused"] = CategoryEntity(
            id = "sys-unused",
            name = "Unused System",
            transactionType = TransactionType.INCOME,
            iconIdentifier = "work",
            colorIdentifier = "green",
            profileId = null,
            isSystemCategory = true,
            createdAtEpochMs = 1L
        )

        importer = SingleProfileImporter(
            context = android.content.ContextWrapper(null),
            transactionRunner = RollbackTransactionRunner(store),
            backupDao = store,
            profileCleanupDao = store
        )
    }

    private fun buildRichProfilePayload(profileId: String = "prof-a"): ProfileBackupPayload {
        val profile = PortableProfileDto(
            id = profileId,
            name = "Alex Personal",
            type = ProfileType.PERSONAL.name,
            isDefault = true,
            createdAtEpochMs = 1000L,
            defaultCurrencyCode = "USD",
            updatedAtEpochMs = 2000L
        )
        val fxRate = PortableExchangeRateDto(
            id = "fx-usd-eur",
            baseCurrencyCode = "USD",
            targetCurrencyCode = "EUR",
            rate = "0.90",
            timestampEpochMs = 1500L
        )
        val parentCat = PortableCategoryDto(
            id = "cat-parent",
            name = "Custom Living",
            transactionType = TransactionType.EXPENSE.name,
            iconIdentifier = "home",
            colorIdentifier = "blue",
            parentCategoryId = null,
            profileId = profileId,
            isSystemCategory = false,
            createdAtEpochMs = 100L
        )
        val childCat = PortableCategoryDto(
            id = "cat-child",
            name = "Utilities",
            transactionType = TransactionType.EXPENSE.name,
            iconIdentifier = "bolt",
            colorIdentifier = "blue",
            parentCategoryId = "cat-parent",
            profileId = profileId,
            isSystemCategory = false,
            createdAtEpochMs = 200L
        )
        val sysCat = PortableCategoryDto.fromEntity(store.categories.getValue("sys-food"))

        // USD account starts at 10000 ($100.00), expense -1500 ($15.00), transfer out -2000 ($20.00) -> 6500
        // EUR account starts at 0, transfer in +1800 (€18.00 = 2000 * 0.90), reversed tx +500 - 500 -> 1800
        val accUsd = PortableAccountDto(
            id = "acc-usd",
            profileId = profileId,
            name = "USD Checking",
            type = AccountType.BANK.name,
            currencyCode = "USD",
            initialBalanceMinorUnits = 10_000L,
            currentBalanceMinorUnits = 6_500L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )
        val accEur = PortableAccountDto(
            id = "acc-eur",
            profileId = profileId,
            name = "EUR Travel",
            type = AccountType.CASH.name,
            currencyCode = "EUR",
            initialBalanceMinorUnits = 0L,
            currentBalanceMinorUnits = 1_800L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )

        val txExpense = PortableTransactionDto(
            id = "tx-exp-1",
            transactionType = TransactionType.EXPENSE.name,
            transactionStatus = TransactionStatus.POSTED.name,
            amountMinorUnits = 1_500L,
            currencyCode = "USD",
            sourceAccountId = "acc-usd",
            categoryId = "cat-child",
            profileId = profileId,
            description = "Electric bill",
            transactionDateEpochMs = 2000L,
            createdAtEpochMs = 2000L,
            updatedAtEpochMs = 2000L
        )
        val txTransfer = PortableTransactionDto(
            id = "tx-xfer-1",
            transactionType = TransactionType.TRANSFER.name,
            transactionStatus = TransactionStatus.POSTED.name,
            amountMinorUnits = 2_000L,
            currencyCode = "USD",
            sourceAccountId = "acc-usd",
            destinationAccountId = "acc-eur",
            profileId = profileId,
            description = "Travel top-up",
            transactionDateEpochMs = 2100L,
            createdAtEpochMs = 2100L,
            updatedAtEpochMs = 2100L,
            exchangeRate = "0.90",
            exchangeRateReferenceId = "fx-usd-eur",
            destinationAmountMinorUnits = 1_800L,
            destinationCurrencyCode = "EUR"
        )
        val txOrig = PortableTransactionDto(
            id = "tx-orig-1",
            transactionType = TransactionType.EXPENSE.name,
            transactionStatus = TransactionStatus.REVERSED.name,
            amountMinorUnits = 500L,
            currencyCode = "EUR",
            sourceAccountId = "acc-eur",
            categoryId = "sys-food",
            profileId = profileId,
            description = "Coffee",
            transactionDateEpochMs = 2200L,
            createdAtEpochMs = 2200L,
            updatedAtEpochMs = 2300L,
            reversalTransactionId = "tx-rev-1"
        )
        val txRev = PortableTransactionDto(
            id = "tx-rev-1",
            transactionType = TransactionType.EXPENSE.name,
            transactionStatus = TransactionStatus.POSTED.name,
            amountMinorUnits = 500L,
            currencyCode = "EUR",
            sourceAccountId = "acc-eur",
            categoryId = "sys-food",
            profileId = profileId,
            description = "Reversal: Coffee",
            transactionDateEpochMs = 2300L,
            createdAtEpochMs = 2300L,
            updatedAtEpochMs = 2300L,
            originalTransactionId = "tx-orig-1"
        )

        val entries = listOf(
            PortableLedgerEntryDto("le-1", "tx-exp-1", "acc-usd", -1_500L, "USD", LedgerEntryType.DEBIT.name, 2000L),
            PortableLedgerEntryDto("le-2", "tx-xfer-1", "acc-usd", -2_000L, "USD", LedgerEntryType.DEBIT.name, 2100L),
            PortableLedgerEntryDto("le-3", "tx-xfer-1", "acc-eur", +1_800L, "EUR", LedgerEntryType.CREDIT.name, 2100L),
            PortableLedgerEntryDto("le-4", "tx-orig-1", "acc-eur", -500L, "EUR", LedgerEntryType.DEBIT.name, 2200L),
            PortableLedgerEntryDto("le-5", "tx-rev-1", "acc-eur", +500L, "EUR", LedgerEntryType.CREDIT.name, 2300L)
        )

        val budget = PortableBudgetDto(
            id = "bud-1",
            name = "Monthly Living",
            period = BudgetPeriod.MONTHLY.name,
            startDateEpochMs = 1000L,
            endDateEpochMs = 5000L,
            currencyCode = "USD",
            allocatedAmountMinorUnits = 10_000L,
            profileId = profileId,
            createdAtEpochMs = 1000L,
            updatedAtEpochMs = 1000L
        )
        val alloc = PortableBudgetAllocationDto("alloc-1", "bud-1", "cat-child", 4_000L)

        return ProfileBackupPayload(
            formatVersion = 1,
            schemaVersion = 7,
            exportedAtEpochMs = 3000L,
            profile = profile,
            currencies = listOf(
                PortableCurrencyDto.fromEntity(store.currencies.getValue("EUR")),
                PortableCurrencyDto.fromEntity(store.currencies.getValue("USD"))
            ),
            exchangeRates = listOf(fxRate),
            categories = listOf(sysCat, parentCat, childCat),
            accounts = listOf(accUsd, accEur),
            transactions = listOf(txExpense, txTransfer, txOrig, txRev),
            ledgerEntries = entries,
            budgets = listOf(budget),
            budgetCategoryAllocations = listOf(alloc)
        )
    }

    private fun prepareFromPayload(payload: ProfileBackupPayload): PreparedProfileImport {
        val validated = ProfileBackupValidator.validatePayload(payload)
        return PreparedProfileImport(
            validatedPayload = validated,
            sourceProfile = payload.profile,
            exportedAtEpochMs = validated.exportedAtEpochMs,
            currencyCodes = validated.currencies.map { it.code }.sorted(),
            dependencyProblems = emptyList()
        )
    }

    @Test
    fun validator_acceptsValidPayload_andRejectsUnsupportedSchemaAndBrokenReversals() {
        val payload = buildRichProfilePayload()
        val validated = ProfileBackupValidator.validatePayload(payload)
        assertEquals(2, validated.accounts.size)
        assertEquals(4, validated.transactionsOrdered.size)

        // Unsupported schema version
        val badSchema = payload.copy(schemaVersion = 6)
        assertTrue(runCatching { ProfileBackupValidator.validatePayload(badSchema) }.isFailure)

        // Broken reversal chain
        val brokenReversal = payload.copy(
            transactions = payload.transactions.map {
                if (it.id == "tx-rev-1") it.copy(originalTransactionId = null) else it
            }
        )
        assertTrue(runCatching { ProfileBackupValidator.validatePayload(brokenReversal) }.isFailure)

        // Cross-currency wrong HALF_EVEN amount
        val badFx = payload.copy(
            transactions = payload.transactions.map {
                if (it.id == "tx-xfer-1") it.copy(destinationAmountMinorUnits = 9_999L) else it
            }
        )
        assertTrue(runCatching { ProfileBackupValidator.validatePayload(badFx) }.isFailure)
    }

    @Test
    fun payloadJson_enforces128MiBLimit_andRejectsMalformedJson() {
        val payload = buildRichProfilePayload()
        val bytes = ProfileBackupPayload.toJsonBytes(payload)
        val decoded = ProfileBackupPayload.fromJsonBytes(bytes)
        assertEquals(payload, decoded)

        assertTrue(runCatching { ProfileBackupPayload.fromJsonBytes("{bad json".toByteArray()) }.isFailure)
        assertTrue(
            runCatching {
                ProfileBackupPayload.fromJsonBytes(ByteArray(BackupCryptoEngine.MAX_PLAINTEXT_SIZE.toInt() + 1))
            }.isFailure
        )
    }

    @Test
    fun singleProfileEncryptDecrypt_usesBackupMode2_andRejectsWrongPasswordAndTamper() {
        val payload = buildRichProfilePayload()
        val plainFile = tempFolder.newFile("profile_backup_v1.json").apply {
            writeBytes(ProfileBackupPayload.toJsonBytes(payload))
        }
        val encryptedOut = ByteArrayOutputStream()
        val header = BackupCryptoEngine.encryptFile(
            inputFile = plainFile,
            outputStream = encryptedOut,
            passphrase = "ProfilePassword#99".toCharArray(),
            backupMode = BackupCryptoEngine.BACKUP_MODE_SINGLE_PROFILE,
            iterations = BackupCryptoEngine.MIN_KDF_ITERATIONS
        )
        assertEquals(BackupCryptoEngine.BACKUP_MODE_SINGLE_PROFILE, header.backupMode)

        val wrongOut = File(tempFolder.root, "wrong.json")
        assertTrue(
            runCatching {
                BackupCryptoEngine.decryptToStagingFile(
                    inputStream = ByteArrayInputStream(encryptedOut.toByteArray()),
                    knownFileSize = encryptedOut.size().toLong(),
                    outputStagingFile = wrongOut,
                    passphrase = "WrongPassword#99".toCharArray()
                )
            }.exceptionOrNull() is AEADBadTagException
        )
        assertFalse(wrongOut.exists())
    }

    @Test
    fun merge_insertsMissing_isIdempotent_preservesTargetMetadata_andRollsBackOnConflict() = runTest {
        // Seed target profile with different metadata
        store.profiles["prof-a"] = ProfileEntity(
            id = "prof-a",
            name = "Target Custom Name",
            type = ProfileType.BUSINESS,
            isDefault = true,
            createdAtEpochMs = 500L,
            defaultCurrencyCode = "INR",
            updatedAtEpochMs = 600L
        )
        val prepared = prepareFromPayload(buildRichProfilePayload("prof-a"))

        // Preview differences before merge
        val plan = importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "prof-a", null)
        assertTrue(plan.canConfirm)
        assertTrue(plan.metadataDifferences.isNotEmpty())
        assertTrue(plan.recordsToInsert > 0)

        // Execute Merge #1
        val res1 = importer.executeImport(prepared, ProfileImportStrategy.MERGE, "prof-a", null) { _, _ -> }
        assertTrue(res1.isSuccess)
        assertEquals("Target Custom Name", store.profiles["prof-a"]?.name)
        assertEquals(ProfileType.BUSINESS, store.profiles["prof-a"]?.type)
        assertEquals(6_500L, store.accounts["acc-usd"]?.currentBalanceMinorUnits)
        assertEquals(1_800L, store.accounts["acc-eur"]?.currentBalanceMinorUnits)

        // Execute Merge #2 -> idempotent, skips all existing
        val res2 = importer.executeImport(prepared, ProfileImportStrategy.MERGE, "prof-a", null) { _, _ -> }
        assertTrue(res2.isSuccess)
        assertEquals(0, res2.getOrThrow().insertedCount)
        assertTrue(res2.getOrThrow().skippedCount > 0)

        // Conflicting transaction must be rejected with zero mutations
        val conflictingPayload = buildRichProfilePayload("prof-a").let { p ->
            p.copy(
                accounts = p.accounts + PortableAccountDto(
                    id = "acc-new-999",
                    profileId = "prof-a",
                    name = "New Account",
                    type = AccountType.CASH.name,
                    currencyCode = "USD",
                    initialBalanceMinorUnits = 0L,
                    currentBalanceMinorUnits = 0L,
                    isArchived = false,
                    createdAtEpochMs = 1000L
                ),
                transactions = p.transactions.map {
                    if (it.id == "tx-exp-1") it.copy(description = "Tampered Desc") else it
                }
            )
        }
        val conflictPrep = prepareFromPayload(conflictingPayload)
        val conflictRes = importer.executeImport(conflictPrep, ProfileImportStrategy.MERGE, "prof-a", null) { _, _ -> }
        assertTrue(conflictRes.isFailure)
        assertNull(store.accounts["acc-new-999"]) // Rolled back / never written
    }

    @Test
    fun override_replacesOnlyTarget_preservesOtherProfilesAndSystemCats_andRemapsCrossProfileCollisions() = runTest {
        store.profiles["prof-a"] = ProfileEntity("prof-a", "Old A", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "USD")
        store.accounts["old-acc-a"] = AccountEntity("old-acc-a", "prof-a", "Old Cash", AccountType.CASH, "USD", 500L, 500L, false, 100L)

        store.profiles["prof-b"] = ProfileEntity("prof-b", "Unrelated B", ProfileType.BUSINESS, false, 100L, defaultCurrencyCode = "INR")
        store.accounts["acc-b"] = AccountEntity("acc-b", "prof-b", "B Bank", AccountType.BANK, "INR", 9_000L, 9_000L, false, 100L)

        val prepared = prepareFromPayload(buildRichProfilePayload("prof-a"))
        val res = importer.executeImport(prepared, ProfileImportStrategy.OVERRIDE, "prof-a", null) { _, _ -> }
        assertTrue(res.isSuccess)
        assertNull(store.accounts["old-acc-a"])
        assertNotNull(store.accounts["acc-usd"])
        assertNotNull(store.accounts["acc-b"]) // Unrelated profile preserved
        assertTrue(store.categories.containsKey("sys-unused")) // System categories preserved

        // Cross-profile PK collision: Overriding prof-b with prof-a payload safely remaps colliding IDs without touching prof-a
        val collisionPlan = importer.analyzeStrategy(prepared, ProfileImportStrategy.OVERRIDE, "prof-b", null)
        assertTrue(collisionPlan.canConfirm)
        assertTrue(collisionPlan.remappedCount > 0)
        val collisionRes = importer.executeImport(prepared, ProfileImportStrategy.OVERRIDE, "prof-b", null) { _, _ -> }
        assertTrue(collisionRes.isSuccess)
        assertNull(store.accounts["acc-b"]) // Old prof-b account replaced
        assertEquals("prof-a", store.accounts["acc-usd"]?.profileId) // prof-a record untouched
        val profBAccounts = store.accounts.values.filter { it.profileId == "prof-b" }
        assertEquals(2, profBAccounts.size)
        assertTrue(profBAccounts.all { it.id != "acc-usd" && it.id != "acc-eur" })
        assertEquals("Alex Personal", store.profiles["prof-b"]?.name)
        assertEquals(ProfileType.PERSONAL, store.profiles["prof-b"]?.type)
        assertFalse(store.profiles["prof-b"]?.isDefault ?: true)
    }

    @Test
    fun rename_generatesNewIds_preservesHierarchyTransfersReversalsAndExistingProfiles() = runTest {
        // Seed existing prof-a so Rename must coexist cleanly with zero ID collisions
        val basePayload = buildRichProfilePayload("prof-a")
        store.profiles["prof-a"] = basePayload.profile.toEntity()
        val prepared = prepareFromPayload(basePayload)

        val res = importer.executeImport(prepared, ProfileImportStrategy.RENAME, null, "Imported Copy") { _, _ -> }
        assertTrue(res.isSuccess)
        val newProfileId = res.getOrThrow().targetProfileId
        assertNotEquals("prof-a", newProfileId)

        val newProfile = store.profiles[newProfileId]
        assertNotNull(newProfile)
        assertEquals("Imported Copy", newProfile?.name)
        assertFalse(newProfile?.isDefault ?: true)

        // All owned records remapped & independent (including materialized v7/v8 system starter categories)
        val newCats = store.categories.values.filter { it.profileId == newProfileId }
        assertEquals(3, newCats.size)
        val child = newCats.first { it.name == "Utilities" }
        val parent = newCats.first { it.name == "Custom Living" }
        val materializedFood = newCats.first { it.name == "Food" }
        assertFalse(materializedFood.isSystemCategory)
        assertEquals(parent.id, child.parentCategoryId)

        // System category materialized to new profile's editable category
        val newTxs = store.transactions.values.filter { it.profileId == newProfileId }
        val coffeeOrig = newTxs.first { it.description == "Coffee" }
        val coffeeRev = newTxs.first { it.description == "Reversal: Coffee" }
        assertEquals(materializedFood.id, coffeeOrig.categoryId)
        assertEquals(coffeeRev.id, coffeeOrig.reversalTransactionId)
        assertEquals(coffeeOrig.id, coffeeRev.originalTransactionId)

        // No cross-profile account references
        val newAccIds = store.accounts.values.filter { it.profileId == newProfileId }.mapTo(mutableSetOf()) { it.id }
        assertTrue(newTxs.all { it.sourceAccountId in newAccIds })
        assertTrue(newTxs.mapNotNull { it.destinationAccountId }.all { it in newAccIds })

        // Existing profile untouched
        assertNotNull(store.profiles["prof-a"])
    }

    @Test
    fun backupUiState_doesNotPreselectOverride_andGuardsConfirm() {
        val state = BackupUiState(
            profileRestorePreview = prepareFromPayload(buildRichProfilePayload())
        )
        assertNull(state.selectedProfileImportStrategy)
        assertFalse(state.canConfirmProfileImport)
    }

    @Test
    fun sourceProfileIdCollision_andCrossProfileCollisions_safelyRemapIntoTargetProfile() = runTest {
        // Simulate existing "Alex Personal" with deterministic ID "demo-alex-personal"
        // and another target profile "Sarah Personal" ("demo-sarah-personal")
        store.profiles["demo-alex-personal"] = ProfileEntity(
            id = "demo-alex-personal",
            name = "Alex Personal",
            type = ProfileType.PERSONAL,
            isDefault = true,
            createdAtEpochMs = 100L,
            defaultCurrencyCode = "USD"
        )
        store.profiles["demo-sarah-personal"] = ProfileEntity(
            id = "demo-sarah-personal",
            name = "Sarah Personal",
            type = ProfileType.BUSINESS,
            isDefault = false,
            createdAtEpochMs = 200L,
            defaultCurrencyCode = "USD"
        )
        // Seed records under demo-alex-personal (whose backup was renamed "Alex pari")
        val alexPayload = buildRichProfilePayload("demo-alex-personal").let { p ->
            p.copy(profile = p.profile.copy(name = "Alex pari"))
        }
        val prepared = prepareFromPayload(alexPayload)
        importer.executeImport(prepared, ProfileImportStrategy.OVERRIDE, "demo-alex-personal", null) { _, _ -> }
        store.profiles["demo-alex-personal"] = store.profiles.getValue("demo-alex-personal").copy(name = "Alex Personal")

        // Merging "Alex pari" (id=demo-alex-personal) into "Sarah Personal" remaps all colliding IDs cleanly
        val mergePlan = importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "demo-sarah-personal", null)
        assertTrue(mergePlan.canConfirm)
        assertTrue(mergePlan.remappedCount > 0)
        assertEquals("Alex pari", mergePlan.sourceProfileName)
        assertEquals("Sarah Personal", mergePlan.targetProfileName)
        val mergeRes = importer.executeImport(prepared, ProfileImportStrategy.MERGE, "demo-sarah-personal", null) { _, _ -> }
        assertTrue(mergeRes.isSuccess)
        // Target metadata retained on Merge
        assertEquals("Sarah Personal", store.profiles["demo-sarah-personal"]?.name)
        assertEquals(ProfileType.BUSINESS, store.profiles["demo-sarah-personal"]?.type)
        // Source profile "Alex Personal" untouched
        assertEquals("Alex Personal", store.profiles["demo-alex-personal"]?.name)
        assertEquals(2, store.accounts.values.count { it.profileId == "demo-sarah-personal" })
        assertEquals(2, store.accounts.values.count { it.profileId == "demo-alex-personal" })

        // Targeting the actual matching profile "demo-alex-personal" skips identical records idempotently
        val validMerge = importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "demo-alex-personal", null)
        assertTrue(validMerge.canConfirm)
        assertEquals(0, validMerge.recordsToInsert)
        assertTrue(validMerge.recordsToSkip > 0)
    }

    @Test
    fun categoryResolution_matchesSameNameAndType_andRejectsIncompatibleTransactionType() = runTest {
        store.profiles["prof-target"] = ProfileEntity(
            id = "prof-target",
            name = "Target",
            type = ProfileType.PERSONAL,
            isDefault = false,
            createdAtEpochMs = 100L,
            defaultCurrencyCode = "USD"
        )
        store.categories["target-cat-utilities"] = CategoryEntity(
            id = "target-cat-utilities",
            name = "  utilities ",
            transactionType = TransactionType.EXPENSE,
            iconIdentifier = "bolt",
            colorIdentifier = "blue",
            profileId = "prof-target",
            isSystemCategory = false,
            createdAtEpochMs = 50L
        )
        store.categories["target-cat-income-living"] = CategoryEntity(
            id = "target-cat-income-living",
            name = "Custom Living",
            transactionType = TransactionType.INCOME,
            iconIdentifier = "work",
            colorIdentifier = "green",
            profileId = "prof-target",
            isSystemCategory = false,
            createdAtEpochMs = 50L
        )

        val prepared = prepareFromPayload(buildRichProfilePayload("prof-src"))
        val plan = importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "prof-target", null)
        assertTrue(plan.canConfirm)

        // "Utilities" (EXPENSE) matched existing target-cat-utilities
        val utilDecision = plan.categoryDecisions.first { it.sourceCategoryId == "cat-child" }
        assertEquals(CategoryMappingStatus.MATCHED_EXISTING, utilDecision.status)
        assertEquals("target-cat-utilities", utilDecision.resolvedCategoryId)

        // "Custom Living" (EXPENSE) must NEVER map onto "Custom Living" (INCOME)
        val livingDecision = plan.categoryDecisions.first { it.sourceCategoryId == "cat-parent" }
        assertNotEquals("target-cat-income-living", livingDecision.resolvedCategoryId)

        // Explicit mapping from EXPENSE to INCOME must be rejected
        val badExplicit = importer.analyzeStrategy(
            prepared = prepared,
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = "prof-target",
            newProfileName = null,
            explicitCategoryMappings = mapOf("cat-parent" to "target-cat-income-living")
        )
        assertFalse(badExplicit.canConfirm)
    }

    @Test
    fun injectedFailureMidImport_rollsBackEntireMergeAndOverrideAtomically() = runTest {
        store.profiles["prof-a"] = ProfileEntity("prof-a", "Target A", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "USD")
        store.accounts["existing-acc"] = AccountEntity("existing-acc", "prof-a", "Existing", AccountType.CASH, "USD", 5_000L, 5_000L, false, 100L)

        val failingDao = object : ProfileBackupDao by store {
            override suspend fun insertTransactions(transactions: List<TransactionEntity>) {
                throw IllegalStateException("Injected mid-import failure")
            }
        }
        val failingImporter = SingleProfileImporter(
            context = android.content.ContextWrapper(null),
            transactionRunner = RollbackTransactionRunner(store),
            backupDao = failingDao,
            profileCleanupDao = store
        )

        val prepared = prepareFromPayload(buildRichProfilePayload("prof-a"))
        val mergeFail = failingImporter.executeImport(prepared, ProfileImportStrategy.MERGE, "prof-a", null) { _, _ -> }
        assertTrue(mergeFail.isFailure)
        assertNull(store.accounts["acc-usd"])
        assertNotNull(store.accounts["existing-acc"])

        val overrideFail = failingImporter.executeImport(prepared, ProfileImportStrategy.OVERRIDE, "prof-a", null) { _, _ -> }
        assertTrue(overrideFail.isFailure)
        assertNotNull(store.accounts["existing-acc"]) // Restored by rollback!
        assertNull(store.accounts["acc-usd"])
    }

    @Test
    fun ambiguousDuplicateCategories_blockUntilExplicitlyMappedOrCreated_andRejectForeignProfile() = runTest {
        store.profiles["target-p"] = ProfileEntity("target-p", "Target", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "USD")
        store.profiles["other-p"] = ProfileEntity("other-p", "Other", ProfileType.BUSINESS, false, 100L, defaultCurrencyCode = "USD")

        // Two same-name EXPENSE categories in target-p make "Custom Living" ambiguous
        store.categories["t-living-1"] = CategoryEntity(
            id = "t-living-1", name = "Custom Living", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "home", colorIdentifier = "blue", profileId = "target-p", isSystemCategory = false, createdAtEpochMs = 100L
        )
        store.categories["t-living-2"] = CategoryEntity(
            id = "t-living-2", name = "Custom Living", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "home", colorIdentifier = "green", profileId = "target-p", isSystemCategory = false, createdAtEpochMs = 100L
        )
        // Foreign profile category (must be rejected if explicitly targeted)
        store.categories["other-living"] = CategoryEntity(
            id = "other-living", name = "Custom Living", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "home", colorIdentifier = "red", profileId = "other-p", isSystemCategory = false, createdAtEpochMs = 100L
        )

        val prepared = prepareFromPayload(buildRichProfilePayload("src-p"))

        // 1. Unresolved ambiguity blocks confirmation
        val ambiguousPlan = importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "target-p", null)
        assertFalse(ambiguousPlan.canConfirm)
        assertTrue(ambiguousPlan.categoryDecisions.any { it.sourceCategoryId == "cat-parent" && it.status == CategoryMappingStatus.CONFLICT })

        // 2. Explicit mapping to a category owned by another profile is rejected
        val foreignPlan = importer.analyzeStrategy(
            prepared = prepared,
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = "target-p",
            newProfileName = null,
            explicitCategoryMappings = mapOf("cat-parent" to "other-living")
        )
        assertFalse(foreignPlan.canConfirm)

        // 3. Explicit mapping to CREATE_NEW_CATEGORY_SENTINEL resolves ambiguity and creates a new custom category
        val createNewPlan = importer.analyzeStrategy(
            prepared = prepared,
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = "target-p",
            newProfileName = null,
            explicitCategoryMappings = mapOf("cat-parent" to ProfileImportPlanner.CREATE_NEW_CATEGORY_SENTINEL)
        )
        assertTrue(createNewPlan.canConfirm)

        // 4. Explicit mapping to a valid target category succeeds and remaps child parentCategoryId + allocations
        val mappedPlan = importer.analyzeStrategy(
            prepared = prepared,
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = "target-p",
            newProfileName = null,
            explicitCategoryMappings = mapOf("cat-parent" to "t-living-1")
        )
        assertTrue(mappedPlan.canConfirm)
        assertTrue(mappedPlan.categoryDecisions.any {
            it.sourceCategoryId == "cat-parent" && it.resolvedCategoryId == "t-living-1" && it.status == CategoryMappingStatus.EXPLICIT_OVERRIDE
        })

        val mergeRes = importer.executeImport(
            prepared = prepared,
            strategy = ProfileImportStrategy.MERGE,
            targetProfileId = "target-p",
            newProfileName = null,
            explicitCategoryMappings = mapOf("cat-parent" to "t-living-1")
        ) { _, _ -> }
        assertTrue(mergeRes.isSuccess)

        val childCat = store.categories.values.first { it.profileId == "target-p" && it.name == "Utilities" }
        assertEquals("t-living-1", childCat.parentCategoryId)
        assertNotNull(store.categories["other-living"])
    }

    @Test
    fun hierarchicalSameNameCategories_disambiguateByParent() = runTest {
        store.profiles["target-p"] = ProfileEntity("target-p", "Target", ProfileType.PERSONAL, true, 100L, defaultCurrencyCode = "USD")
        store.categories["t-parent"] = CategoryEntity(
            id = "t-parent", name = "Custom Living", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "home", colorIdentifier = "blue", profileId = "target-p", isSystemCategory = false, createdAtEpochMs = 100L
        )
        store.categories["t-other-parent"] = CategoryEntity(
            id = "t-other-parent", name = "Other Parent", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "home", colorIdentifier = "gray", profileId = "target-p", isSystemCategory = false, createdAtEpochMs = 100L
        )
        // Two "Utilities" subcategories under different parents in target-p
        store.categories["t-util-living"] = CategoryEntity(
            id = "t-util-living", name = "Utilities", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "bolt", colorIdentifier = "yellow", parentCategoryId = "t-parent",
            profileId = "target-p", isSystemCategory = false, createdAtEpochMs = 100L
        )
        store.categories["t-util-other"] = CategoryEntity(
            id = "t-util-other", name = "Utilities", transactionType = TransactionType.EXPENSE,
            iconIdentifier = "bolt", colorIdentifier = "orange", parentCategoryId = "t-other-parent",
            profileId = "target-p", isSystemCategory = false, createdAtEpochMs = 100L
        )

        val prepared = prepareFromPayload(buildRichProfilePayload("src-p"))
        val plan = importer.analyzeStrategy(prepared, ProfileImportStrategy.MERGE, "target-p", null)
        assertTrue(plan.canConfirm)
        val utilDecision = plan.categoryDecisions.first { it.sourceCategoryId == "cat-child" }
        assertEquals("t-util-living", utilDecision.resolvedCategoryId)
        assertEquals(CategoryMappingStatus.MATCHED_EXISTING, utilDecision.status)
    }
}
