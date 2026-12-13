package com.walletq.core.model.report

import com.walletq.core.model.Account
import com.walletq.core.model.Category
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionTag
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TransactionCsvExporter {

    private const val TAG_SEPARATOR = "; "

    fun exportToCsv(
        transactions: List<Transaction>,
        accountsById: Map<String, Account>,
        categoriesById: Map<String, Category>,
        tagsByTransactionId: Map<String, List<TransactionTag>>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine(
            "Transaction ID,Date,Type,Status,Account,Destination Account,Category,Amount,Currency,Destination Amount,Destination Currency,Description,Notes,Tags"
        )

        transactions
            .sortedByDescending { it.transactionDateEpochMs }
            .forEach { tx ->
                val dateText = Instant.ofEpochMilli(tx.transactionDateEpochMs)
                    .atZone(zoneId)
                    .format(dateFormatter)
                val sourceAccountName = accountsById[tx.accountId]?.name ?: tx.accountId
                val destAccountName = tx.transferDetails?.destinationAccountId?.let { destId ->
                    accountsById[destId]?.name ?: destId
                }.orEmpty()
                val categoryName = tx.categoryId?.let { catId ->
                    categoriesById[catId]?.name ?: catId
                }.orEmpty()
                val amountPlain = tx.amount.toBigDecimal().toPlainString()
                val destAmountPlain = tx.transferDetails?.destinationAmount?.toBigDecimal()?.toPlainString().orEmpty()
                val destCurrencyCode = tx.transferDetails?.destinationAmount?.currency?.code.orEmpty()
                val tagsEncoded = tagsByTransactionId[tx.id]
                    .orEmpty()
                    .map { it.name.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sortedBy { it.lowercase(Locale.US) }
                    .joinToString(TAG_SEPARATOR)

                val row = listOf(
                    tx.id,
                    dateText,
                    tx.type.name,
                    tx.status.name,
                    sourceAccountName,
                    destAccountName,
                    categoryName,
                    amountPlain,
                    tx.amount.currency.code,
                    destAmountPlain,
                    destCurrencyCode,
                    tx.description,
                    tx.notes.orEmpty(),
                    tagsEncoded
                ).joinToString(",") { escapeCsvField(it) }

                sb.appendLine(row)
            }

        return sb.toString()
    }

    internal fun escapeCsvField(value: String): String {
        val needsQuotes = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        if (!needsQuotes) return value
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
