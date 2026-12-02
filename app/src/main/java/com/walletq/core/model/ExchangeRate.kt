package com.walletq.core.model

import java.math.BigDecimal

/**
 * Domain model representing a manually configured exchange rate between two currencies
 * effective from [timestampEpochMs].
 *
 * Direction is strictly: 1 [baseCurrencyCode] = [rate] [targetCurrencyCode].
 */
data class ExchangeRate(
    val id: String,
    val baseCurrencyCode: String,
    val targetCurrencyCode: String,
    val rate: BigDecimal,
    val timestampEpochMs: Long
) {
    /**
     * Converts [amount] (which must be in [baseCurrencyCode]) into [targetCurrency]
     * using [Money.convertTo] (BigDecimal + RoundingMode.HALF_EVEN), catching arithmetic overflow.
     */
    fun convert(amount: Money, targetCurrency: Currency): Result<Money> = runCatching {
        require(amount.currency.code == baseCurrencyCode) {
            "Amount currency '${amount.currency.code}' does not match rate base '$baseCurrencyCode'."
        }
        require(targetCurrency.code == targetCurrencyCode) {
            "Target currency '${targetCurrency.code}' does not match rate target '$targetCurrencyCode'."
        }
        amount.convertTo(targetCurrency, rate)
    }

    companion object {
        const val MAX_DECIMAL_PLACES = 8

        /**
         * Parses and validates a manual exchange-rate decimal string.
         * Rejects blank, non-numeric, zero, negative, and > 8-decimal-place values.
         */
        fun parseRateInput(rawInput: String): Result<BigDecimal> = runCatching {
            val trimmed = rawInput.trim()
            require(trimmed.isNotEmpty()) { "Exchange rate is required." }
            require(!trimmed.contains(",") && !trimmed.contains(" ")) {
                "Enter a valid decimal rate (use '.' as decimal separator)."
            }
            val parsed = trimmed.toBigDecimalOrNull()
                ?: throw IllegalArgumentException("Enter a valid numeric exchange rate.")
            require(parsed > BigDecimal.ZERO) {
                "Exchange rate must be greater than zero."
            }
            require(parsed.scale() <= MAX_DECIMAL_PLACES) {
                "Exchange rate supports at most $MAX_DECIMAL_PLACES decimal places."
            }
            parsed
        }

        /**
         * Selects the latest effective rate for ([baseCode] -> [targetCode]) on or before [asOfEpochMs].
         * Future-dated rates (timestampEpochMs > asOfEpochMs) are never applied.
         */
        fun selectEffectiveRate(
            rates: List<ExchangeRate>,
            baseCode: String,
            targetCode: String,
            asOfEpochMs: Long
        ): ExchangeRate? {
            return rates
                .asSequence()
                .filter {
                    it.baseCurrencyCode == baseCode &&
                        it.targetCurrencyCode == targetCode &&
                        it.timestampEpochMs <= asOfEpochMs &&
                        it.rate > BigDecimal.ZERO
                }
                .maxByOrNull { it.timestampEpochMs }
        }
    }
}
