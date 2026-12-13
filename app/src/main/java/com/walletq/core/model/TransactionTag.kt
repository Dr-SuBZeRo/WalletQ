package com.walletq.core.model

import kotlinx.serialization.Serializable

@Serializable
data class TransactionTag(
    val id: String,
    val profileId: String,
    val name: String,
    val normalizedName: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val archivedAtEpochMs: Long? = null
) {
    val isArchived: Boolean
        get() = archivedAtEpochMs != null

    companion object {
        fun normalizeName(rawName: String): String =
            rawName.trim().replace(Regex("\\s+"), " ").lowercase()

        fun cleanDisplayName(rawName: String): String =
            rawName.trim().replace(Regex("\\s+"), " ")
    }
}

data class TransactionTagWithCount(
    val tag: TransactionTag,
    val transactionCount: Int
)

enum class TagMatchMode(val label: String) {
    ANY("Match Any (OR)"),
    ALL("Match All (AND)")
}
