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
import com.walletq.core.model.BudgetCalculationEngine
import com.walletq.core.model.BudgetCategoryAllocation
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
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
        const val LEGACY_DEMO_PROFILE_ID = "walletq-demo-profile"

        const val ALEX_PROFILE_ID = "demo-alex-personal"
        const val SARAH_PROFILE_ID = "demo-sarah-personal"
        const val SS_MEDICAL_PROFILE_ID = "demo-ss-medical"

        val DEMO_PROFILE_IDS = listOf(
            ALEX_PROFILE_ID,
            SARAH_PROFILE_ID,
            SS_MEDICAL_PROFILE_ID
        )

        private val ALL_CLEANUP_DEMO_IDS = DEMO_PROFILE_IDS + LEGACY_DEMO_PROFILE_ID
    }

    private data class DemoProfileBlueprint(
        val id: String,
        val name: String,
        val profileType: ProfileType,
        val description: String,
        val typeLabel: String
    )

    private val blueprints = listOf(
        DemoProfileBlueprint(
            id = ALEX_PROFILE_ID,
            name = "Alex Personal",
            profileType = ProfileType.PERSONAL,
            description = "Demo individual personal finances (6-month INR dataset)",
            typeLabel = "Personal"
        ),
        DemoProfileBlueprint(
            id = SARAH_PROFILE_ID,
            name = "Sarah Personal",
            profileType = ProfileType.PERSONAL,
            description = "Second independent personal finances (6-month INR dataset)",
            typeLabel = "Personal"
        ),
        DemoProfileBlueprint(
            id = SS_MEDICAL_PROFILE_ID,
            name = "SS Medical",
            profileType = ProfileType.BUSINESS,
            description = "Demo clinic & medical business finances (6-month INR dataset)",
            typeLabel = "Business"
        )
    )

    override val isDemoModeAvailable: Boolean = true

    override val statusFlow: Flow<DemoDataStatus> = combine(
        profileDao.getAllProfilesFlow(),
        accountRepository.observeAllAccounts(),
        transactionRepository.getTransactions(),
        budgetRepository.observeAllBudgets(),
        preferencesRepository.userPreferencesFlow
    ) { profiles, accounts, transactions, budgets, prefs ->
        val profilesById = profiles.associateBy { it.id }
        val perProfileStatuses = blueprints.map { bp ->
            val loaded = profilesById.containsKey(bp.id)
            DemoProfileStatus(
                profileId = bp.id,
                name = bp.name,
                profileTypeLabel = bp.typeLabel,
                isLoaded = loaded,
                isActive = prefs.activeProfileId == bp.id,
                accountCount = accounts.count { it.profileId == bp.id },
                transactionCount = transactions.count { it.ownerProfileId == bp.id },
                budgetCount = budgets.count { it.profileId == bp.id }
            )
        }
        val loadedCount = perProfileStatuses.count { it.isLoaded }
        DemoDataStatus(
            isAvailable = true,
            isLoaded = loadedCount > 0,
            allLoaded = loadedCount == blueprints.size,
            isDemoProfileActive = prefs.activeProfileId in DEMO_PROFILE_IDS,
            loadedProfileCount = loadedCount,
            totalProfileCount = blueprints.size,
            accountCount = perProfileStatuses.sumOf { it.accountCount },
            transactionCount = perProfileStatuses.sumOf { it.transactionCount },
            budgetCount = perProfileStatuses.sumOf { it.budgetCount },
            profiles = perProfileStatuses
        )
    }

    override suspend fun getStatus(): DemoDataStatus = statusFlow.first()

    override suspend fun loadDemoData(): Result<DemoDataOperationResult> = runCatching {
        val loadedNames = mutableListOf<String>()
        for (bp in blueprints) {
            if (profileDao.getById(bp.id) == null) {
                seedDemoProfile(bp)
                loadedNames.add(bp.name)
            }
        }
        val status = getStatus()
        val message = if (loadedNames.isEmpty()) {
            "All ${blueprints.size} demo profiles are already loaded (${status.accountCount} accounts, ${status.transactionCount} transactions)."
        } else {
            "Loaded ${loadedNames.joinToString(", ")} (${status.accountCount} accounts, ${status.transactionCount} transactions). Switch profiles in Manage Profiles or the drawer."
        }
        DemoDataOperationResult(message = message, status = status)
    }

    override suspend fun loadDemoProfile(profileId: String): Result<DemoDataOperationResult> = runCatching {
        val bp = blueprints.find { it.id == profileId }
            ?: throw IllegalArgumentException("Unknown demo profile '$profileId'.")
        if (profileDao.getById(bp.id) != null) {
            val status = getStatus()
            return@runCatching DemoDataOperationResult(
                message = "${bp.name} is already loaded.",
                status = status
            )
        }
        seedDemoProfile(bp)
        val status = getStatus()
        DemoDataOperationResult(
            message = "Loaded ${bp.name}.",
            status = status
        )
    }

    override suspend fun resetDemoData(): Result<DemoDataOperationResult> = runCatching {
        removeDemoData().getOrThrow()
        val loaded = loadDemoData().getOrThrow()
        loaded.copy(
            message = "Reset all ${loaded.status.loadedProfileCount} demo profiles (${loaded.status.accountCount} accounts, ${loaded.status.transactionCount} transactions)."
        )
    }

    override suspend fun resetDemoProfile(profileId: String): Result<DemoDataOperationResult> = runCatching {
        val bp = blueprints.find { it.id == profileId }
            ?: throw IllegalArgumentException("Unknown demo profile '$profileId'.")
        removeProfileIds(listOf(bp.id))
        seedDemoProfile(bp)
        val status = getStatus()
        DemoDataOperationResult(
            message = "Reset ${bp.name} to its deterministic baseline.",
            status = status
        )
    }

    override suspend fun removeDemoData(): Result<DemoDataOperationResult> = runCatching {
        val existingIds = ALL_CLEANUP_DEMO_IDS.filter { profileDao.getById(it) != null }
        if (existingIds.isEmpty()) {
            val status = getStatus()
            return@runCatching DemoDataOperationResult(
                message = "No demo profiles are currently loaded.",
                status = status
            )
        }

        removeProfileIds(existingIds)
        val finalStatus = getStatus()
        DemoDataOperationResult(
            message = "Removed ${existingIds.size} demo profile(s). Real user profiles and financial data remain untouched.",
            status = finalStatus
        )
    }

    override suspend fun switchToDemoProfile(profileId: String): Result<Unit> = runCatching {
        require(profileId in DEMO_PROFILE_IDS) { "Not a demo profile: $profileId" }
        val target = profileDao.getById(profileId)
            ?: throw IllegalStateException("Demo profile '$profileId' is not loaded yet.")
        val now = System.currentTimeMillis()
        transactionRunner {
            profileDao.clearDefaultFlags()
            profileDao.setDefaultProfile(target.id, now)
        }
        preferencesRepository.setActiveProfileId(target.id)
        preferencesRepository.setDefaultCurrency(target.defaultCurrencyCode)
    }

    private suspend fun removeProfileIds(profileIds: List<String>) {
        val prefs = preferencesRepository.userPreferencesFlow.first()
        val wasActive = prefs.activeProfileId in profileIds

        transactionRunner {
            for (id in profileIds) {
                val entity = profileDao.getById(id) ?: continue
                profileCleanupDao.deleteLedgerEntriesForProfile(id)
                profileCleanupDao.clearTransactionAuditLinksForProfile(id)
                profileCleanupDao.deleteTransactionsForProfile(id)
                profileCleanupDao.deleteBudgetsForProfile(id)
                profileCleanupDao.deleteAccountsForProfile(id)
                profileDao.delete(entity)
            }
        }

        if (wasActive) {
            val remaining = profileDao.getAllProfilesFlow().first()
            val realFallback = remaining.firstOrNull { it.id !in ALL_CLEANUP_DEMO_IDS } ?: remaining.firstOrNull()
            if (realFallback != null) {
                val now = System.currentTimeMillis()
                transactionRunner {
                    profileDao.clearDefaultFlags()
                    profileDao.setDefaultProfile(realFallback.id, now)
                }
                preferencesRepository.setActiveProfileId(realFallback.id)
                preferencesRepository.setDefaultCurrency(realFallback.defaultCurrencyCode)
            } else {
                preferencesRepository.setActiveProfileId(null)
            }
        }
    }

    private suspend fun seedDemoProfile(bp: DemoProfileBlueprint) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val currentMonth = YearMonth.now(zone)

        val profile = Profile(
            id = bp.id,
            name = bp.name,
            profileType = bp.profileType,
            description = bp.description,
            defaultCurrencyCode = Currency.INR.code,
            isDefault = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        profileDao.insert(profile.toEntity())

        when (bp.id) {
            ALEX_PROFILE_ID -> seedAlexPersonal(now, currentMonth, zone)
            SARAH_PROFILE_ID -> seedSarahPersonal(now, currentMonth, zone)
            SS_MEDICAL_PROFILE_ID -> seedSsMedical(now, currentMonth, zone)
        }
    }

    private suspend fun ensureProfileCategories(
        profileId: String,
        prefix: String,
        desired: List<Triple<String, TransactionType, Pair<String, String>>>,
        now: Long
    ): Map<String, String> {
        val existing = categoryRepository.getCategories().first()
        val result = mutableMapOf<String, String>()
        for ((name, type, visuals) in desired) {
            val match = existing.find {
                (it.isSystemCategory || it.profileId == profileId) &&
                    it.name.equals(name, ignoreCase = true) &&
                    it.transactionType == type
            }
            if (match != null) {
                result[name] = match.id
            } else {
                val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                val id = "$prefix-cat-${type.name.lowercase()}-$slug"
                val category = Category(
                    id = id,
                    name = name,
                    transactionType = type,
                    iconIdentifier = visuals.first,
                    colorIdentifier = visuals.second,
                    profileId = profileId,
                    isSystemCategory = false,
                    createdAtEpochMs = now
                )
                categoryRepository.createCategory(category).getOrThrow()
                result[name] = id
            }
        }
        return result
    }

    private suspend fun seedAlexPersonal(now: Long, currentMonth: YearMonth, zone: ZoneId) {
        val pid = ALEX_PROFILE_ID
        val cashId = "demo-alex-acc-cash"
        val bankId = "demo-alex-acc-bank"
        val savId = "demo-alex-acc-savings"
        val cardId = "demo-alex-acc-card"

        val categories = ensureProfileCategories(
            profileId = pid,
            prefix = "demo-alex",
            desired = standardPersonalCategories(),
            now = now
        )

        listOf(
            Account(cashId, pid, "Alex Cash Wallet", AccountType.CASH, Currency.INR, 600_000L, 600_000L, false, now, description = "Daily petty cash", iconIdentifier = "CASH", colorIdentifier = "GREEN"),
            Account(bankId, pid, "Alex Primary Bank", AccountType.BANK, Currency.INR, 4_500_000L, 4_500_000L, false, now, description = "Salary & bill payments", iconIdentifier = "BANK", colorIdentifier = "BLUE"),
            Account(savId, pid, "Alex Savings Vault", AccountType.SAVINGS, Currency.INR, 12_000_000L, 12_000_000L, false, now, description = "Emergency reserve", iconIdentifier = "SAVINGS", colorIdentifier = "TEAL"),
            Account(cardId, pid, "Alex Credit Card", AccountType.CREDIT_CARD, Currency.INR, 0L, 0L, false, now, description = "Monthly card expenses", iconIdentifier = "CREDIT_CARD", colorIdentifier = "CORAL")
        ).forEach { accountRepository.createAccount(it).getOrThrow() }

        val txs = mutableListOf<Transaction>()
        val builder = TxBuilder(pid, zone, categories, txs)

        for (m in 5 downTo 0) {
            val ym = currentMonth.minusMonths(m.toLong())
            val tag = "demo-alex-m$m"
            builder.income("$tag-salary", ym, 1, 8_500_000L, "Salary", bankId, "Monthly Salary")
            if (m == 4 || m == 1) builder.income("$tag-freelance", ym, 14, 2_200_000L, "Business & Freelance", bankId, "UI Consulting")
            if (m == 3 || m == 0) builder.income("$tag-interest", ym, 25, 240_000L, "Interest", savId, "Quarterly Savings Interest")

            builder.expense("$tag-rent", ym, 3, 1_800_000L, "Housing", bankId, "Apartment Rent")
            builder.expense("$tag-utils", ym, 6, 340_000L + m * 15_000L, "Utilities & Bills", bankId, "Electricity & Fiber")
            builder.expense("$tag-groc1", ym, 5, 420_000L, "Groceries", cardId, "Supermarket Run")
            builder.expense("$tag-groc2", ym, 19, 240_000L, "Groceries", cashId, "Fresh Produce")
            builder.expense("$tag-food", ym, 11, 290_000L + (m % 3) * 40_000L, "Food & Dining", cardId, "Weekend Dining")
            builder.expense("$tag-trans", ym, 9, 120_000L, "Transport", cashId, "Fuel & Metro")
            builder.expense("$tag-ent", ym, 21, 145_000L, "Entertainment", cardId, "Cinema & Streaming")
            if (m == 5 || m == 2) builder.expense("$tag-health", ym, 16, 260_000L, "Healthcare", bankId, "Pharmacy & Checkup")
            if (m == 3 || m == 0) builder.expense("$tag-edu", ym, 12, 350_000L, "Education", bankId, "Online Course & Books")
            if (m == 2) {
                builder.expense("$tag-laptop", ym, 18, 6_800_000L, "Shopping", bankId, "Workstation Upgrade")
            } else {
                builder.expense("$tag-shop", ym, 15, 220_000L, "Shopping", cardId, "Apparel & Essentials")
            }
            if (m == 1) {
                builder.expense("demo-alex-m1-dup", ym, 17, 150_000L, "Other Expenses", cardId, "Duplicate Accessory Order")
            }

            builder.transfer("$tag-tr-cash", ym, 2, 400_000L, bankId, cashId, "ATM Cash Withdrawal")
            builder.transfer("$tag-tr-sav", ym, 7, 1_500_000L, bankId, savId, "Monthly Savings Transfer")
            builder.transfer("$tag-tr-card", ym, 24, 700_000L, bankId, cardId, "Credit Card Bill Payment")
        }

        txs.forEach { transactionRepository.recordTransaction(it).getOrThrow() }
        transactionRepository.reverseTransaction("demo-alex-m1-dup", "Duplicate order refunded").getOrThrow()

        createMonthlyBudgets(
            profileId = pid,
            idPrefix = "demo-alex",
            activeName = "Alex Monthly Living",
            completedName = "Alex Prior Month Living",
            currentMonth = currentMonth,
            zone = zone,
            activeAmount = 4_500_000L,
            completedAmount = 4_200_000L,
            allocations = listOfNotNull(
                categories["Food & Dining"]?.let { "Food" to (it to 800_000L) },
                categories["Groceries"]?.let { "Groceries" to (it to 900_000L) }
            ),
            now = now
        )
    }

    private suspend fun seedSarahPersonal(now: Long, currentMonth: YearMonth, zone: ZoneId) {
        val pid = SARAH_PROFILE_ID
        val cashId = "demo-sarah-acc-cash"
        val bankId = "demo-sarah-acc-bank"
        val savId = "demo-sarah-acc-savings"
        val cardId = "demo-sarah-acc-card"

        val categories = ensureProfileCategories(
            profileId = pid,
            prefix = "demo-sarah",
            desired = standardPersonalCategories(),
            now = now
        )

        listOf(
            Account(cashId, pid, "Sarah Cash Purse", AccountType.CASH, Currency.INR, 450_000L, 450_000L, false, now, description = "Local cash spending", iconIdentifier = "CASH", colorIdentifier = "GREEN"),
            Account(bankId, pid, "Sarah Checking Bank", AccountType.BANK, Currency.INR, 5_200_000L, 5_200_000L, false, now, description = "Salary & household bills", iconIdentifier = "BANK", colorIdentifier = "INDIGO"),
            Account(savId, pid, "Sarah Emergency Savings", AccountType.SAVINGS, Currency.INR, 18_000_000L, 18_000_000L, false, now, description = "Long-term emergency fund", iconIdentifier = "SAVINGS", colorIdentifier = "TEAL"),
            Account(cardId, pid, "Sarah Travel Card", AccountType.CREDIT_CARD, Currency.INR, -400_000L, -400_000L, false, now, description = "Rewards credit card", iconIdentifier = "CREDIT_CARD", colorIdentifier = "AMBER")
        ).forEach { accountRepository.createAccount(it).getOrThrow() }

        val txs = mutableListOf<Transaction>()
        val builder = TxBuilder(pid, zone, categories, txs)

        for (m in 5 downTo 0) {
            val ym = currentMonth.minusMonths(m.toLong())
            val tag = "demo-sarah-m$m"
            builder.income("$tag-salary", ym, 1, 9_200_000L, "Salary", bankId, "Product Design Salary")
            if (m == 3 || m == 0) builder.income("$tag-workshop", ym, 15, 1_800_000L, "Business & Freelance", bankId, "UX Design Workshop")
            if (m == 2) builder.income("$tag-interest", ym, 26, 360_000L, "Interest", savId, "Savings Interest Credit")

            builder.expense("$tag-rent", ym, 4, 2_200_000L, "Housing", bankId, "Studio Apartment Rent")
            builder.expense("$tag-utils", ym, 7, 280_000L + m * 10_000L, "Utilities & Bills", bankId, "Power, Gas & Broadband")
            builder.expense("$tag-groc1", ym, 6, 380_000L, "Groceries", cardId, "Organic Mart")
            builder.expense("$tag-groc2", ym, 20, 180_000L, "Groceries", cashId, "Farmers Market")
            builder.expense("$tag-dining", ym, 12, 320_000L, "Food & Dining", cardId, "Cafe & Brunch")
            builder.expense("$tag-trans", ym, 10, 140_000L, "Transport", cashId, "Metro & Cab Rides")
            builder.expense("$tag-edu", ym, 16, 210_000L, "Education", cardId, "Design Books & Membership")
            if (m == 3) {
                builder.expense("$tag-trip", ym, 18, 4_600_000L, "Entertainment", cardId, "Goa Flight & Resort")
            } else {
                builder.expense("$tag-ent", ym, 22, 160_000L, "Entertainment", cardId, "Concerts & Theatre")
            }
            if (m == 1) {
                builder.expense("demo-sarah-m1-dup", ym, 19, 195_000L, "Shopping", cardId, "Double Billed Skincare Order")
            }

            builder.transfer("$tag-tr-cash", ym, 2, 350_000L, bankId, cashId, "ATM Withdrawal")
            builder.transfer("$tag-tr-sav", ym, 8, 2_000_000L, bankId, savId, "Monthly SIP Reserve")
            builder.transfer("$tag-tr-card", ym, 25, 1_100_000L, bankId, cardId, "Card Statement Payment")
        }

        txs.forEach { transactionRepository.recordTransaction(it).getOrThrow() }
        transactionRepository.reverseTransaction("demo-sarah-m1-dup", "Merchant chargeback reversal").getOrThrow()

        createMonthlyBudgets(
            profileId = pid,
            idPrefix = "demo-sarah",
            activeName = "Sarah Monthly Essentials",
            completedName = "Sarah Prior Month Essentials",
            currentMonth = currentMonth,
            zone = zone,
            activeAmount = 5_000_000L,
            completedAmount = 4_800_000L,
            allocations = listOfNotNull(
                categories["Food & Dining"]?.let { "Dining" to (it to 700_000L) },
                categories["Groceries"]?.let { "Groceries" to (it to 850_000L) }
            ),
            now = now
        )
    }

    private suspend fun seedSsMedical(now: Long, currentMonth: YearMonth, zone: ZoneId) {
        val pid = SS_MEDICAL_PROFILE_ID
        val cashId = "demo-ss-acc-cash"
        val bankId = "demo-ss-acc-bank"
        val reserveId = "demo-ss-acc-reserve"

        val categories = ensureProfileCategories(
            profileId = pid,
            prefix = "demo-ss",
            desired = listOf(
                Triple("Consultation Income", TransactionType.INCOME, "medical_services" to "#00D39A"),
                Triple("Procedure Income", TransactionType.INCOME, "local_hospital" to "#3184F5"),
                Triple("Medical Supplies", TransactionType.EXPENSE, "medication" to "#FF786D"),
                Triple("Staff Salary", TransactionType.EXPENSE, "groups" to "#7950F2"),
                Triple("Clinic Rent", TransactionType.EXPENSE, "apartment" to "#2563EB"),
                Triple("Electricity & Utilities", TransactionType.EXPENSE, "bolt" to "#F7E879"),
                Triple("Equipment Purchase", TransactionType.EXPENSE, "biotech" to "#F04482"),
                Triple("Clinic Maintenance", TransactionType.EXPENSE, "build" to "#00CDBA")
            ),
            now = now
        )

        listOf(
            Account(cashId, pid, "Clinic Petty Cash", AccountType.CASH, Currency.INR, 1_500_000L, 1_500_000L, false, now, description = "Walk-in OPD cash & counter expenses", iconIdentifier = "CASH", colorIdentifier = "GREEN"),
            Account(bankId, pid, "SS Medical Current Bank", AccountType.BANK, Currency.INR, 25_000_000L, 25_000_000L, false, now, description = "Operating current account", iconIdentifier = "BANK", colorIdentifier = "BLUE"),
            Account(reserveId, pid, "SS Medical Equipment Reserve", AccountType.SAVINGS, Currency.INR, 40_000_000L, 40_000_000L, false, now, description = "Capital equipment & tax reserve", iconIdentifier = "SAVINGS", colorIdentifier = "TEAL")
        ).forEach { accountRepository.createAccount(it).getOrThrow() }

        val txs = mutableListOf<Transaction>()
        val builder = TxBuilder(pid, zone, categories, txs)

        for (m in 5 downTo 0) {
            val ym = currentMonth.minusMonths(m.toLong())
            val tag = "demo-ss-m$m"

            builder.income("$tag-consult-bank", ym, 5, 11_500_000L + m * 300_000L, "Consultation Income", bankId, "UPI & Card OPD Consultations")
            builder.income("$tag-consult-cash", ym, 14, 3_800_000L, "Consultation Income", cashId, "Walk-in OPD Cash Fees")
            builder.income("$tag-proc", ym, 18, 6_400_000L, "Procedure Income", bankId, "Minor Clinical Procedures & Diagnostics")

            builder.expense("$tag-rent", ym, 2, 3_500_000L, "Clinic Rent", bankId, "Monthly Clinic Premises Rent")
            builder.expense("$tag-staff", ym, 3, 6_200_000L, "Staff Salary", bankId, "Nursing & Reception Payroll")
            builder.expense("$tag-pharma-bank", ym, 8, 2_800_000L, "Medical Supplies", bankId, "Wholesale Pharmacy & Consumables")
            builder.expense("$tag-pharma-cash", ym, 19, 650_000L, "Medical Supplies", cashId, "Urgent Syringes & Dressing Stock")
            builder.expense("$tag-elec", ym, 10, 920_000L + (m % 2) * 80_000L, "Electricity & Utilities", bankId, "Clinic Power, AC & Internet")
            builder.expense("$tag-maint", ym, 22, 420_000L, "Clinic Maintenance", cashId, "Sanitization & AC Servicing")

            if (m == 2) {
                builder.expense("$tag-equip", ym, 20, 14_500_000L, "Equipment Purchase", bankId, "Digital ECG & Hematology Analyzer")
            }
            if (m == 1) {
                builder.expense("demo-ss-m1-dup", ym, 11, 850_000L, "Medical Supplies", bankId, "Duplicate Lab Reagent Invoice")
            }

            builder.transfer("$tag-tr-cash", ym, 4, 1_000_000L, bankId, cashId, "Petty Cash Float Replenishment")
            builder.transfer("$tag-tr-res", ym, 26, 2_500_000L, bankId, reserveId, "Equipment Reserve Allocation")
        }

        txs.forEach { transactionRepository.recordTransaction(it).getOrThrow() }
        transactionRepository.reverseTransaction("demo-ss-m1-dup", "Vendor credit note for duplicate invoice").getOrThrow()

        createMonthlyBudgets(
            profileId = pid,
            idPrefix = "demo-ss",
            activeName = "Clinic Monthly Operations",
            completedName = "Clinic Prior Month Ops",
            currentMonth = currentMonth,
            zone = zone,
            activeAmount = 16_000_000L,
            completedAmount = 15_500_000L,
            allocations = listOfNotNull(
                categories["Medical Supplies"]?.let { "Supplies" to (it to 4_000_000L) },
                categories["Staff Salary"]?.let { "Staff" to (it to 6_500_000L) }
            ),
            now = now
        )
    }

    private suspend fun createMonthlyBudgets(
        profileId: String,
        idPrefix: String,
        activeName: String,
        completedName: String,
        currentMonth: YearMonth,
        zone: ZoneId,
        activeAmount: Long,
        completedAmount: Long,
        allocations: List<Pair<String, Pair<String, Long>>>,
        now: Long
    ) {
        val (curStart, curEnd) = BudgetCalculationEngine.monthBoundaries(currentMonth, zone)
        val activeBudgetId = "$idPrefix-budget-current"
        val activeAllocs = allocations.map { (key, pair) ->
            BudgetCategoryAllocation(
                id = "$idPrefix-alloc-cur-${key.lowercase()}",
                budgetId = activeBudgetId,
                categoryId = pair.first,
                allocatedAmountMinorUnits = pair.second
            )
        }
        budgetRepository.createBudget(
            Budget(
                id = activeBudgetId,
                name = activeName,
                period = BudgetPeriod.MONTHLY,
                startDateEpochMs = curStart,
                endDateEpochMs = curEnd,
                currency = Currency.INR,
                allocatedAmountMinorUnits = activeAmount,
                profileId = profileId,
                isArchived = false,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                categoryAllocations = activeAllocs
            ),
            profileId
        ).getOrThrow()

        val prevMonth = currentMonth.minusMonths(1)
        val (prevStart, prevEnd) = BudgetCalculationEngine.monthBoundaries(prevMonth, zone)
        val prevBudgetId = "$idPrefix-budget-prev"
        budgetRepository.createBudget(
            Budget(
                id = prevBudgetId,
                name = completedName,
                period = BudgetPeriod.MONTHLY,
                startDateEpochMs = prevStart,
                endDateEpochMs = prevEnd,
                currency = Currency.INR,
                allocatedAmountMinorUnits = completedAmount,
                profileId = profileId,
                isArchived = true,
                createdAtEpochMs = prevStart,
                updatedAtEpochMs = prevEnd,
                categoryAllocations = emptyList()
            ),
            profileId
        ).getOrThrow()
    }

    private fun standardPersonalCategories() = listOf(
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

    private class TxBuilder(
        private val profileId: String,
        private val zone: ZoneId,
        private val categories: Map<String, String>,
        private val out: MutableList<Transaction>
    ) {
        private fun epoch(ym: YearMonth, day: Int, hour: Int): Long {
            val clampedDay = day.coerceAtMost(ym.lengthOfMonth())
            return LocalDate.of(ym.year, ym.month, clampedDay)
                .atTime(hour, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        }

        fun income(id: String, ym: YearMonth, day: Int, amountPaise: Long, catName: String, accId: String, desc: String) {
            val ts = epoch(ym, day, 9)
            out.add(
                Transaction(
                    id = id,
                    type = TransactionType.INCOME,
                    amount = Money(amountPaise, Currency.INR),
                    accountId = accId,
                    categoryId = categories[catName],
                    transactionDateEpochMs = ts,
                    description = desc,
                    ownerProfileId = profileId,
                    status = TransactionStatus.POSTED,
                    createdAtEpochMs = ts,
                    updatedAtEpochMs = ts
                )
            )
        }

        fun expense(id: String, ym: YearMonth, day: Int, amountPaise: Long, catName: String, accId: String, desc: String) {
            val ts = epoch(ym, day, 14)
            out.add(
                Transaction(
                    id = id,
                    type = TransactionType.EXPENSE,
                    amount = Money(amountPaise, Currency.INR),
                    accountId = accId,
                    categoryId = categories[catName],
                    transactionDateEpochMs = ts,
                    description = desc,
                    ownerProfileId = profileId,
                    status = TransactionStatus.POSTED,
                    createdAtEpochMs = ts,
                    updatedAtEpochMs = ts
                )
            )
        }

        fun transfer(id: String, ym: YearMonth, day: Int, amountPaise: Long, fromId: String, toId: String, desc: String) {
            val ts = epoch(ym, day, 18)
            out.add(
                Transaction(
                    id = id,
                    type = TransactionType.TRANSFER,
                    amount = Money(amountPaise, Currency.INR),
                    accountId = fromId,
                    categoryId = null,
                    transactionDateEpochMs = ts,
                    description = desc,
                    ownerProfileId = profileId,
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
    }
}
