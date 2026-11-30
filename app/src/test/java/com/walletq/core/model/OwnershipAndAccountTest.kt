package com.walletq.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class OwnershipAndAccountTest {

    @Test
    fun profileType_supportsOnlyIndependentTypes() {
        val types = ProfileType.entries.map { it.name }
        assertEquals(listOf("PERSONAL", "BUSINESS", "CUSTOM"), types)
        assertFalse(types.contains("HOUSEHOLD"))
    }

    @Test
    fun accountType_containsStandardFinancialCategories() {
        val types = AccountType.entries.map { it.name }
        val expected = listOf("CASH", "BANK", "SAVINGS", "CREDIT_CARD", "INVESTMENT", "OTHER")
        assertTrue(types.containsAll(expected))
    }

    @Test
    fun profileAccount_initialization_preservesValues() {
        val account = Account(
            id = "acc-personal-1",
            profileId = "profile-1",
            name = "My Personal Cash",
            type = AccountType.CASH,
            currency = Currency.INR,
            initialBalanceMinorUnits = 50000L,
            currentBalanceMinorUnits = 50000L,
            isArchived = false,
            createdAtEpochMs = 1700000000000L
        )
        assertEquals("acc-personal-1", account.id)
        assertEquals("profile-1", account.profileId)
        assertEquals(50000L, account.currentBalanceMinorUnits)
    }

    @Test
    fun exchangeRate_initialization_preservesValues() {
        val rate = ExchangeRate(
            id = "rate-usd-inr",
            baseCurrencyCode = "USD",
            targetCurrencyCode = "INR",
            rate = BigDecimal("84.25000000"),
            timestampEpochMs = 1700000000000L
        )
        assertEquals("rate-usd-inr", rate.id)
        assertEquals("USD", rate.baseCurrencyCode)
        assertEquals("INR", rate.targetCurrencyCode)
        assertEquals(BigDecimal("84.25000000"), rate.rate)
    }
}
