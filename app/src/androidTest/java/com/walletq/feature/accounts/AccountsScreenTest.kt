package com.walletq.feature.accounts

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.walletq.core.designsystem.WalletQTheme
import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AccountsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun renderAccountsScreen(
        uiState: AccountsUiState,
        onAddAccountClick: () -> Unit = {},
        onAccountClick: (String) -> Unit = {}
    ) {
        composeRule.setContent {
            WalletQTheme {
                AccountsScreenContent(
                    uiState = uiState,
                    accountFormState = AccountFormState(),
                    balanceAdjustmentState = BalanceAdjustmentFormState(),
                    onSearchQueryChanged = {},
                    onAccountTypeFilterSelected = {},
                    onShowArchivedToggled = {},
                    onClearFilters = {},
                    onAddAccountClick = onAddAccountClick,
                    onAccountClick = onAccountClick,
                    onEditAccountClick = {},
                    onAdjustBalanceClick = {},
                    onArchiveConfirm = {},
                    onUnarchiveClick = {},
                    onNameChanged = {},
                    onTypeChanged = {},
                    onCurrencyChanged = {},
                    onOpeningBalanceChanged = {},
                    onOpeningBalanceDateChanged = {},
                    onDescriptionChanged = {},
                    onColorSelected = {},
                    onIconSelected = {},
                    onSubmitAccountForm = {},
                    onTargetBalanceChanged = {},
                    onAdjustmentReasonChanged = {},
                    onSubmitBalanceAdjustment = {},
                    onDismissSheet = {},
                    onSnackbarConsumed = {}
                )
            }
        }
    }

    private fun awaitEntranceAnimations(expectedText: String) {
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText(expectedText, substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun emptyState_displaysEmptyPromptAndAddAction() {
        var addClicked = false
        renderAccountsScreen(
            uiState = AccountsUiState(isLoading = false, activeProfileName = "suriya"),
            onAddAccountClick = { addClicked = true }
        )

        composeRule.onNodeWithText("Accounts & Wallets").assertIsDisplayed()
        composeRule.onNodeWithText("suriya").assertIsDisplayed()
        composeRule.onNodeWithText("No Accounts Added").assertIsDisplayed()
        composeRule.onNodeWithText("Add Account").performClick()
        assertTrue(addClicked)
    }

    @Test
    fun populatedState_displaysCurrencySummariesSectionsCreditCardLiabilityAndMonthlyTotals() {
        var clickedAccountId: String? = null
        val cashAccount = Account(
            id = "acc-cash",
            profileId = "default-personal",
            name = "Pocket Cash",
            type = AccountType.CASH,
            currency = Currency.INR,
            initialBalanceMinorUnits = 50000L,
            currentBalanceMinorUnits = 75000L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )
        val savingsBank = Account(
            id = "acc-savings",
            profileId = "default-personal",
            name = "Global Savings",
            type = AccountType.BANK,
            currency = Currency.USD,
            initialBalanceMinorUnits = 100000L,
            currentBalanceMinorUnits = 120000L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )
        val creditCard = Account(
            id = "acc-cc",
            profileId = "default-personal",
            name = "Sapphire Card",
            type = AccountType.CREDIT_CARD,
            currency = Currency.INR,
            initialBalanceMinorUnits = 0L,
            currentBalanceMinorUnits = -25000L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )
        val archivedAccount = Account(
            id = "acc-arch",
            profileId = "default-personal",
            name = "Old Savings",
            type = AccountType.SAVINGS,
            currency = Currency.INR,
            initialBalanceMinorUnits = 0L,
            currentBalanceMinorUnits = 0L,
            isArchived = true,
            createdAtEpochMs = 1000L
        )

        val state = AccountsUiState(
            isLoading = false,
            activeProfileName = "suriya",
            accounts = listOf(cashAccount, savingsBank, creditCard, archivedAccount),
            activeAccounts = listOf(cashAccount, savingsBank, creditCard),
            archivedAccounts = listOf(archivedAccount),
            currencySummaries = listOf(
                CurrencyBalanceSummary(Currency.INR, 50000L, 2),
                CurrencyBalanceSummary(Currency.USD, 120000L, 1)
            ),
            monthlySummariesByAccountId = mapOf(
                "acc-cash" to AccountMonthlySummary(incomeMinorUnits = 30000L, expenseMinorUnits = 5000L)
            )
        )

        renderAccountsScreen(
            uiState = state,
            onAccountClick = { clickedAccountId = it }
        )
        awaitEntranceAnimations("Pocket Cash")

        composeRule.onNodeWithTag("currency_summaries_row").assertIsDisplayed()
        composeRule.onNodeWithText("INR • 2 accounts").assertIsDisplayed()
        composeRule.onNodeWithText("USD • 1 account").assertIsDisplayed()

        composeRule.onNodeWithTag("section_header_accounts").assertIsDisplayed()
        composeRule.onNodeWithTag("account_card_acc-cash").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Pocket Cash").assertIsDisplayed()
        composeRule.onNodeWithText("In +", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Out -", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("account_card_acc-cash").performClick()
        assertEquals("acc-cash", clickedAccountId)

        composeRule.onNodeWithTag("accounts_list")
            .performScrollToNode(hasTestTag("account_card_acc-cc"))
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sapphire Card").assertIsDisplayed()
        composeRule.onNodeWithText("Outstanding Liability:", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("accounts_list")
            .performScrollToNode(hasTestTag("account_card_acc-savings"))
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Global Savings").assertIsDisplayed()

        composeRule.onNodeWithTag("accounts_list")
            .performScrollToNode(hasTestTag("section_header_archived_accounts"))
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("section_header_archived_accounts").assertIsDisplayed()
        composeRule.onNodeWithTag("accounts_list")
            .performScrollToNode(hasTestTag("account_card_acc-arch"))
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Old Savings").assertIsDisplayed()
    }

    @Test
    fun accountDetailsSheet_displaysBalancesMonthlySummaryAndCreditCardLiability() {
        val creditCard = Account(
            id = "acc-cc",
            profileId = "default-personal",
            name = "Sapphire Card",
            type = AccountType.CREDIT_CARD,
            currency = Currency.INR,
            initialBalanceMinorUnits = 0L,
            currentBalanceMinorUnits = -25000L,
            isArchived = false,
            createdAtEpochMs = 1000L
        )
        val state = AccountsUiState(
            isLoading = false,
            activeProfileName = "suriya",
            accounts = listOf(creditCard),
            activeAccounts = listOf(creditCard),
            selectedAccount = creditCard,
            selectedAccountLedgerBalanceMinorUnits = -25000L,
            monthlySummariesByAccountId = mapOf(
                "acc-cc" to AccountMonthlySummary(incomeMinorUnits = 10000L, expenseMinorUnits = 35000L)
            ),
            activeSheet = ActiveAccountSheet.DETAILS
        )

        renderAccountsScreen(uiState = state)
        awaitEntranceAnimations("Current Ledger Balance")

        composeRule.onNodeWithTag("account_details_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Current Ledger Balance").assertIsDisplayed()
        composeRule.onNodeWithText("Opening Balance").assertIsDisplayed()
        composeRule.onNodeWithText("This Month Income").assertIsDisplayed()
        composeRule.onNodeWithText("This Month Expenses").assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("account_details_sheet")) and
                hasText("Outstanding Liability:", substring = true)
        ).assertIsDisplayed()
    }
}
