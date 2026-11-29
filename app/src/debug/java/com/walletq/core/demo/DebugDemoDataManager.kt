package com.walletq.core.demo

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.ProfileCleanupDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.mapper.toEntity
import com.walletq.core.database.repository.AccountRepository
import com.walletq.core.database.repository.BudgetRepository
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Budget
import com.walletq.core.model.BudgetCategoryAllocation
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.BudgetCalculationEngine
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.OwnershipType
import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.TransferDetails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DebugDemoDataManager @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val profileDao: ProfileDao,
    private val profileCleanupDao: ProfileCleanupDao,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val budgetRepository: BudgetRepository,
    private val preferencesRepository: PreferencesRepository
) : DemoDataManager {

    companion object {
        const val DEMO_PROFILE_ID = "walletq-demo-profile"
        const val DEMO_PROFILE_NAME = "WalletQ Demo"

        const val ACC_CASH_ID = "demo-acc-cash"
        const val ACC_BANK_ID = "demo-acc-bank"
        const val ACC_SAVINGS_ID = "demo-acc-savings"
        const val ACC_CARD_ID = "demo-acc-card"
        const val DEMO_BUDGET_ID = "demo-budget-monthly"
    }

    override val isDemoModeAvailable: Boolean = true

    override val statusFlow: Flow<DemoDataStatus> = combine(
        profileDao.observeByIdFlow(DEMO_PROFILE_ID),
        accountRepository.observeAllAccounts(),
        transactionRepository.getTransactions(),
        budgetRepository.observeAllBudgets(),
        preferencesRepository.userPreferencesFlow
    ) { demoProfile, accounts, transactions, budgets, prefs ->
        val demoAccounts = accounts.count { it.profileId == DEMO_PROFILE_ID }
        val demoTxs = transactions.count { it.ownerProfileId == DEMO_PROFILE_ID }
        val demoBudgets = budgets.count { it.profileId == DEMO_PROFILE_ID }
        DemoDataStatus(
            isAvailable = true,
            isLoaded = demoProfile != null,
            isDemoProfileActive = prefs.activeProfileId == DEMO_PROFILE_ID,
            accountCount = demoAccounts,
            transactionCount = demoTxs,
            budgetCount = demoBudgets
        )
    }

    override suspend fun getStatus(): DemoDataStatus = statusFlow.first()

    override suspend fun loadDemoData(): Result<DemoDataOperationResult> = runCatching {
        val existing = profileDao.getById(DEMO_PROFILE_ID)
        if (existing != null) {
            val status = getStatus()
            return@runCatching DemoDataOperationResult(
                message = "WalletQ Demo is already loaded (${status.accountCount} accounts, ${status.transactionCount} transactions).",
                status = status
            )
        }

        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val currentMonth = YearMonth.now(zone)

        // 1. Create isolated WalletQ Demo profile without modifying user's default profile
        val demoProfile = Profile(
            id = DEMO_PROFILE_ID,
            name = DEMO_PROFILE_NAME,
            profileType = ProfileType.PERSONAL,
            description = "Deterministic 6-month debug demo dataset",
            defaultCurrencyCode = Currency.INR.code,
            isDefault = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        profileDao.insert(demoProfile.toEntity())

        // 2. Ensure representative categories exist (reuse seeded system categories where present)
        val categories = ensureDemoCategories(now)

        // 3. Create representative INR accounts via AccountRepository
        val accounts = listOf(
            Account(
                id = ACC_CASH_ID,
                profileId = DEMO_PROFILE_ID,
                householdId = null,
                ownershipType = OwnershipType.PERSONAL,
                name = "Demo Cash Wallet",
                type = AccountType.CASH,
                currency = Currency.INR,
                initialBalanceMinorUnits = 600_000L, // ₹6,000.00
                currentBalanceMinorUnits = 600_000L,
                isArchived = false,
                description = "Daily petty cash",
                iconIdentifier = "CASH",
                colorIdentifier = "GREEN",
                createdAtEpochMs = now
            ),
            Account(
                id = ACC_BANK_ID,
                profileId = DEMO_PROFILE_ID,
                householdId = null,
                ownershipType = OwnershipType.PERSONAL,
                name = "Demo Primary Bank",
                type = AccountType.BANK,
                currency = Currency.INR,
                initialBalanceMinorUnits = 4_500_000L, // ₹45,000.00
                currentBalanceMinorUnits = 4_500_000L,
                isArchived = false,
                description = "Salary & bill payments",
                iconIdentifier = "BANK",
                colorIdentifier = "BLUE",
                createdAtEpochMs = now
            ),
            Account(
                id = ACC_SAVINGS_ID,
                profileId = DEMO_PROFILE_ID,
                householdId = null,
                ownershipType = OwnershipType.PERSONAL,
                name = "Demo Savings Vault",
                type = AccountType.SAVINGS,
                currency = Currency.INR,
                initialBalanceMinorUnits = 12_000_000L, // ₹1,20,000.00
                currentBalanceMinorUnits = 12_000_000L,
                isArchived = false,
                description = "Emergency reserve",
                iconIdentifier = "SAVINGS",
                colorIdentifier = "TEAL",
                createdAtEpochMs = now
            ),
            Account(
                id = ACC_CARD_ID,
                profileId = DEMO_PROFILE_ID,
                householdId = null,
                ownershipType = OwnershipType.PERSONAL,
                name = "Demo Credit Card",
                type = AccountType.CREDIT_CARD,
                currency = Currency.INR,
                initialBalanceMinorUnits = 0L,
                currentBalanceMinorUnits = 0L,
                isArchived = false,
                description = "Monthly card expenses",
                iconIdentifier = "CREDIT_CARD",
                colorIdentifier = "CORAL",
                createdAtEpochMs = now
            )
        )
        accounts.forEach { account ->
            accountRepository.createAccount(account).getOrThrow()
        }

        // 4. Record deterministic 6-month transactions through TransactionRepository + LedgerEngine
        val txSpecs = buildSixMonthDataset(currentMonth, zone, categories)
        for (tx in txSpecs) {
            transactionRepository.recordTransaction(tx).getOrThrow()
        }

        // 5. Record 1 safe reversal via TransactionRepository.reverseTransaction
        val reversibleId = "demo-tx-m1-shopping-dup"
        transactionRepository.reverseTransaction(reversibleId, "Duplicate order refunded").getOrThrow()

        // 6. Create 1 monthly budget for current month via BudgetRepository
        val (monthStart, monthEnd) = BudgetCalculationEngine.monthBoundaries(currentMonth, zone)
        val foodCatId = categories["Food & Dining"]
        val groceriesCatId = categories["Groceries"]
        val allocations = buildList {
            if (foodCatId != null) {
                add(BudgetCategoryAllocation("demo-alloc-food", DEMO_BUDGET_ID, foodCatId, 800_000L))
            }
            if (groceriesCatId != null) {
                add(BudgetCategoryAllocation("demo-alloc-groc", DEMO_BUDGET_ID, groceriesCatId, 900_000L))
            }
        }
        val demoBudget = Budget(
            id = DEMO_BUDGET_ID,
            name = "Demo Monthly Living",
            period = BudgetPeriod.MONTHLY,
            startDateEpochMs = monthStart,
            endDateEpochMs = monthEnd,
            currency = Currency.INR,
            allocatedAmountMinorUnits = 4_500_000L, // ₹45,000.00
            ownershipType = OwnershipType.PERSONAL,
            profileId = DEMO_PROFILE_ID,
            householdId = null,
            isArchived = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            categoryAllocations = allocations
        )
        budgetRepository.createBudget(demoBudget, DEMO_PROFILE_ID).getOrThrow()

        val finalStatus = getStatus()
        DemoDataOperationResult(
            message = "Loaded WalletQ Demo (${finalStatus.accountCount} accounts, ${finalStatus.transactionCount} transactions). Switch to 'WalletQ Demo' in Manage Profiles to inspect.",
            status = finalStatus
        )
    }

    override suspend fun resetDemoData(): Result<DemoDataOperationResult> = runCatching {
        removeDemoData().getOrThrow()
        val loaded = loadDemoData().getOrThrow()
        loaded.copy(message = "Reset WalletQ Demo (${loaded.status.accountCount} accounts, ${loaded.status.transactionCount} transactions).")
    }

    override suspend fun removeDemoData(): Result<DemoDataOperationResult> = runCatching {
        val demoProfile = profileDao.getById(DEMO_PROFILE_ID)
        if (demoProfile == null) {
            val status = getStatus()
            return@runCatching DemoDataOperationResult(
                message = "WalletQ Demo is not currently loaded.",
                status = status
            )
        }

        val prefs = preferencesRepository.userPreferencesFlow.first()
        val wasActive = prefs.activeProfileId == DEMO_PROFILE_ID

        transactionRunner {
            // Safe FK-respecting deletion scoped strictly to DEMO_PROFILE_ID
            profileCleanupDao.deleteLedgerEntriesForProfile(DEMO_PROFILE_ID)
            profileCleanupDao.clearTransactionAuditLinksForProfile(DEMO_PROFILE_ID)
            profileCleanupDao.deleteTransactionsForProfile(DEMO_PROFILE_ID)
            profileCleanupDao.deleteBudgetsForProfile(DEMO_PROFILE_ID)
            profileCleanupDao.deleteAccountsForProfile(DEMO_PROFILE_ID)
            profileDao.delete(demoProfile)
        }

        if (wasActive) {
            val fallbackProfile = profileDao.getAllProfilesFlow().first().firstOrNull()
            preferencesRepository.setActiveProfileId(fallbackProfile?.id)
        }

        val finalStatus = getStatus()
        DemoDataOperationResult(
            message = "Removed WalletQ Demo data. User profiles and transactions remain untouched.",
            status = finalStatus
        )
    }

    private suspend fun ensureDemoCategories(now: Long): Map<String, String> {
        val existing = categoryRepository.getCategories().first()
        val desired = listOf(
            Triple("Salary", TransactionType.INCOME, "work" to "#00D39A"),
            Triple("Business & Freelance", TransactionType.INCOME, "business" to "#3184F5"),
            Triple("Interest", TransactionType.INCOME, "trending_up" to "#00CDBA"),
            Triple("Other Income", TransactionType.INCOME, "savings" to "#7950F2"),
            Triple("Food & Dining", TransactionType.EXPENSE, "restaurant" to "#FF786D"),
            Triple("Groceries", TransactionType.EXPENSE, "shopping_cart" to "#00D39A"),
            Triple("Transport", TransactionType.EXPENSE, "directions_car" to "#3184F5"),
            Triple("Utilities & Bills", TransactionType.EXPENSE, "bolt" to "#F7E879"),
            Triple("Shopping", TransactionType.EXPENSE, "shopping_bag" to "#F04482"),
            Triple("Healthcare", TransactionType.EXPENSE, "medical_services" to "#FF786D"),
            Triple("Education", TransactionType.EXPENSE, "school" to "#7950F2"),
            Triple("Entertainment", TransactionType.EXPENSE, "movie" to "#00CDBA"),
            Triple("Housing", TransactionType.EXPENSE, "home" to "#2563EB"),
            Triple("Other Expenses", TransactionType.EXPENSE, "more_horiz" to "#64748B")
        )

        val result = mutableMapOf<String, String>()
        for ((name, type, visuals) in desired) {
            val match = existing.find {
                it.name.equals(name, ignoreCase = true) && it.transactionType == type
            }
            if (match != null) {
                result[name] = match.id
            } else {
                val id = "demo-cat-${type.name.lowercase()}-${name.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
                val category = Category(
                    id = id,
                    name = name,
                    transactionType = type,
                    iconIdentifier = visuals.first,
                    colorIdentifier = visuals.second,
                    profileId = DEMO_PROFILE_ID,
                    isSystemCategory = false,
                    createdAtEpochMs = now
                )
                categoryRepository.createCategory(category).getOrThrow()
                result[name] = id
            }
        }
        return result
    }

    private fun buildSixMonthDataset(
        currentMonth: YearMonth,
        zone: ZoneId,
        categories: Map<String, String>
    ): List<Transaction> {
        val list = mutableListOf<Transaction>()

        fun epoch(ym: YearMonth, day: Int, hour: Int = 10): Long {
            val clampedDay = day.coerceAtMost(ym.lengthOfMonth())
            return LocalDate.of(ym.year, ym.month, clampedDay)
                .atTime(hour, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        }

        fun income(id: String, ym: YearMonth, day: Int, amountPaise: Long, catName: String, accId: String, desc: String) {
            val ts = epoch(ym, day, 9)
            list.add(
                Transaction(
                    id = id,
                    type = TransactionType.INCOME,
                    amount = Money(amountPaise, Currency.INR),
                    accountId = accId,
                    categoryId = categories[catName],
                    transactionDateEpochMs = ts,
                    description = desc,
                    ownershipType = OwnershipType.PERSONAL,
                    ownerProfileId = DEMO_PROFILE_ID,
                    status = TransactionStatus.POSTED,
                    createdAtEpochMs = ts,
                    updatedAtEpochMs = ts
                )
            )
        }

        fun expense(id: String, ym: YearMonth, day: Int, amountPaise: Long, catName: String, accId: String, desc: String) {
            val ts = epoch(ym, day, 14)
            list.add(
                Transaction(
                    id = id,
                    type = TransactionType.EXPENSE,
                    amount = Money(amountPaise, Currency.INR),
                    accountId = accId,
                    categoryId = categories[catName],
                    transactionDateEpochMs = ts,
                    description = desc,
                    ownershipType = OwnershipType.PERSONAL,
                    ownerProfileId = DEMO_PROFILE_ID,
                    status = TransactionStatus.POSTED,
                    createdAtEpochMs = ts,
                    updatedAtEpochMs = ts
                )
            )
        }

        fun transfer(id: String, ym: YearMonth, day: Int, amountPaise: Long, fromId: String, toId: String, desc: String) {
            val ts = epoch(ym, day, 18)
            list.add(
                Transaction(
                    id = id,
                    type = TransactionType.TRANSFER,
                    amount = Money(amountPaise, Currency.INR),
                    accountId = fromId,
                    categoryId = null,
                    transactionDateEpochMs = ts,
                    description = desc,
                    ownershipType = OwnershipType.PERSONAL,
                    ownerProfileId = DEMO_PROFILE_ID,
                    transferDetails = TransferDetails(
                        destinationAccountId = toId,
                        destinationAmount = Money(amountPaise, Currency.INR),
                        appliedExchangeRate = BigDecimal.ONE
                    ),
                    status = TransactionStatus.POSTED,
                    createdAtEpochMs = ts,
                    updatedAtEpochMs = ts
                )
            )
        }

        // 6 months: m = 5 (oldest) down to m = 0 (current month)
        for (m in 5 downTo 0) {
            val ym = currentMonth.minusMonths(m.toLong())
            val tag = "m$m"

            // Monthly Salary
            income("demo-tx-$tag-salary", ym, 1, 8_500_000L, "Salary", ACC_BANK_ID, "Monthly Salary")

            // Occasional additional income
            if (m == 4 || m == 1) {
                income("demo-tx-$tag-freelance", ym, 14, 2_200_000L, "Business & Freelance", ACC_BANK_ID, "UI Consulting")
            }
            if (m == 3 || m == 0) {
                income("demo-tx-$tag-interest", ym, 25, 240_000L, "Interest", ACC_SAVINGS_ID, "Quarterly Savings Interest")
            }

            // Recurring & daily expenses
            expense("demo-tx-$tag-rent", ym, 3, 1_800_000L, "Housing", ACC_BANK_ID, "Apartment Rent")
            expense("demo-tx-$tag-utils", ym, 6, 340_000L + m * 15_000L, "Utilities & Bills", ACC_BANK_ID, "Electricity & Fiber")
            expense("demo-tx-$tag-groc1", ym, 5, 420_000L, "Groceries", ACC_CARD_ID, "Supermarket Run")
            expense("demo-tx-$tag-groc2", ym, 19, 240_000L, "Groceries", ACC_CASH_ID, "Fresh Produce")
            expense("demo-tx-$tag-food", ym, 11, 290_000L + (m % 3) * 40_000L, "Food & Dining", ACC_CARD_ID, "Weekend Dining")
            expense("demo-tx-$tag-trans", ym, 9, 120_000L, "Transport", ACC_CASH_ID, "Fuel & Metro")
            expense("demo-tx-$tag-ent", ym, 21, 145_000L, "Entertainment", ACC_CARD_ID, "Cinema & Streaming")

            if (m == 5 || m == 2) {
                expense("demo-tx-$tag-health", ym, 16, 260_000L, "Healthcare", ACC_BANK_ID, "Pharmacy & Checkup")
            }
            if (m == 3 || m == 0) {
                expense("demo-tx-$tag-edu", ym, 12, 350_000L, "Education", ACC_BANK_ID, "Online Course & Books")
            }

            // Month 2: large one-time purchase creating a negative cash-flow month
            if (m == 2) {
                expense("demo-tx-$tag-laptop", ym, 18, 6_800_000L, "Shopping", ACC_BANK_ID, "Workstation Upgrade")
            } else {
                expense("demo-tx-$tag-shop", ym, 15, 220_000L, "Shopping", ACC_CARD_ID, "Apparel & Essentials")
            }

            // Month 1: extra expense that will be reversed after posting
            if (m == 1) {
                expense("demo-tx-m1-shopping-dup", ym, 17, 150_000L, "Other Expenses", ACC_CARD_ID, "Duplicate Accessory Order")
            }

            // Same-currency transfers (ATM withdrawal on day 2 precedes cash expenses so Cash Wallet stays positive)
            transfer("demo-tx-$tag-tr-sav", ym, 7, 1_500_000L, ACC_BANK_ID, ACC_SAVINGS_ID, "Monthly Savings Transfer")
            transfer("demo-tx-$tag-tr-cash", ym, 2, 400_000L, ACC_BANK_ID, ACC_CASH_ID, "ATM Cash Withdrawal")
            transfer("demo-tx-$tag-tr-card", ym, 24, 700_000L, ACC_BANK_ID, ACC_CARD_ID, "Credit Card Bill Payment")
        }

        return list
    }
}
