package com.walletq.core.backup

import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.BudgetCategoryAllocationEntity
import com.walletq.core.database.entity.BudgetEntity
import com.walletq.core.database.entity.CategoryEntity
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.entity.LedgerEntryEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.model.AccountType
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.ProfileType
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets

@Serializable
data class PortableProfileDto(
    val id: String,
    val name: String,
    val type: String,
    val isDefault: Boolean,
    val createdAtEpochMs: Long,
    val customTypeLabel: String? = null,
    val description: String? = null,
    val defaultCurrencyCode: String = "INR",
    val updatedAtEpochMs: Long = createdAtEpochMs
) {
    fun toEntity(): ProfileEntity {
        val parsedType = runCatching { ProfileType.valueOf(type) }.getOrElse {
            throw IllegalArgumentException("Unsupported profile type: '$type'.")
        }
        return ProfileEntity(
            id = id,
            name = name,
            type = parsedType,
            isDefault = isDefault,
            createdAtEpochMs = createdAtEpochMs,
            customTypeLabel = customTypeLabel,
            description = description,
            defaultCurrencyCode = defaultCurrencyCode,
            updatedAtEpochMs = updatedAtEpochMs
        )
    }

    companion object {
        fun fromEntity(entity: ProfileEntity) = PortableProfileDto(
            id = entity.id,
            name = entity.name,
            type = entity.type.name,
            isDefault = entity.isDefault,
            createdAtEpochMs = entity.createdAtEpochMs,
            customTypeLabel = entity.customTypeLabel,
            description = entity.description,
            defaultCurrencyCode = entity.defaultCurrencyCode,
            updatedAtEpochMs = entity.updatedAtEpochMs
        )
    }
}

@Serializable
data class PortableCurrencyDto(
    val code: String,
    val displayName: String,
    val symbol: String,
    val decimalPlaces: Int,
    val isDefaultReporting: Boolean
) {
    fun toEntity() = CurrencyEntity(
        code = code,
        displayName = displayName,
        symbol = symbol,
        decimalPlaces = decimalPlaces,
        isDefaultReporting = isDefaultReporting
    )

    companion object {
        fun fromEntity(entity: CurrencyEntity) = PortableCurrencyDto(
            code = entity.code,
            displayName = entity.displayName,
            symbol = entity.symbol,
            decimalPlaces = entity.decimalPlaces,
            isDefaultReporting = entity.isDefaultReporting
        )
    }
}

@Serializable
data class PortableExchangeRateDto(
    val id: String,
    val baseCurrencyCode: String,
    val targetCurrencyCode: String,
    val rate: String,
    val timestampEpochMs: Long
) {
    fun toEntity() = ExchangeRateEntity(
        id = id,
        baseCurrencyCode = baseCurrencyCode,
        targetCurrencyCode = targetCurrencyCode,
        rate = rate,
        timestampEpochMs = timestampEpochMs
    )

    companion object {
        fun fromEntity(entity: ExchangeRateEntity) = PortableExchangeRateDto(
            id = entity.id,
            baseCurrencyCode = entity.baseCurrencyCode,
            targetCurrencyCode = entity.targetCurrencyCode,
            rate = entity.rate,
            timestampEpochMs = entity.timestampEpochMs
        )
    }
}

@Serializable
data class PortableCategoryDto(
    val id: String,
    val name: String,
    val transactionType: String,
    val iconIdentifier: String,
    val colorIdentifier: String,
    val parentCategoryId: String? = null,
    val profileId: String? = null,
    val isSystemCategory: Boolean = false,
    val isArchived: Boolean = false,
    val createdAtEpochMs: Long,
    val sortOrder: Int = 0
) {
    fun toEntity(): CategoryEntity {
        val parsedType = runCatching { TransactionType.valueOf(transactionType) }.getOrElse {
            throw IllegalArgumentException("Unsupported category transactionType: '$transactionType'.")
        }
        return CategoryEntity(
            id = id,
            name = name,
            transactionType = parsedType,
            iconIdentifier = iconIdentifier,
            colorIdentifier = colorIdentifier,
            parentCategoryId = parentCategoryId,
            profileId = profileId,
            isSystemCategory = isSystemCategory,
            isArchived = isArchived,
            createdAtEpochMs = createdAtEpochMs,
            sortOrder = sortOrder
        )
    }

    companion object {
        fun fromEntity(entity: CategoryEntity) = PortableCategoryDto(
            id = entity.id,
            name = entity.name,
            transactionType = entity.transactionType.name,
            iconIdentifier = entity.iconIdentifier,
            colorIdentifier = entity.colorIdentifier,
            parentCategoryId = entity.parentCategoryId,
            profileId = entity.profileId,
            isSystemCategory = entity.isSystemCategory,
            isArchived = entity.isArchived,
            createdAtEpochMs = entity.createdAtEpochMs,
            sortOrder = entity.sortOrder
        )
    }
}

@Serializable
data class PortableAccountDto(
    val id: String,
    val profileId: String,
    val name: String,
    val type: String,
    val currencyCode: String,
    val initialBalanceMinorUnits: Long,
    val currentBalanceMinorUnits: Long,
    val isArchived: Boolean,
    val createdAtEpochMs: Long,
    val openingBalanceDateEpochMs: Long = createdAtEpochMs,
    val description: String? = null,
    val iconIdentifier: String? = null,
    val colorIdentifier: String? = null,
    val sortOrder: Int = 0
) {
    fun toEntity(): AccountEntity {
        val parsedType = runCatching { AccountType.valueOf(type) }.getOrElse {
            throw IllegalArgumentException("Unsupported account type: '$type'.")
        }
        return AccountEntity(
            id = id,
            profileId = profileId,
            name = name,
            type = parsedType,
            currencyCode = currencyCode,
            initialBalanceMinorUnits = initialBalanceMinorUnits,
            currentBalanceMinorUnits = currentBalanceMinorUnits,
            isArchived = isArchived,
            createdAtEpochMs = createdAtEpochMs,
            openingBalanceDateEpochMs = openingBalanceDateEpochMs,
            description = description,
            iconIdentifier = iconIdentifier,
            colorIdentifier = colorIdentifier,
            sortOrder = sortOrder
        )
    }

    companion object {
        fun fromEntity(entity: AccountEntity) = PortableAccountDto(
            id = entity.id,
            profileId = entity.profileId,
            name = entity.name,
            type = entity.type.name,
            currencyCode = entity.currencyCode,
            initialBalanceMinorUnits = entity.initialBalanceMinorUnits,
            currentBalanceMinorUnits = entity.currentBalanceMinorUnits,
            isArchived = entity.isArchived,
            createdAtEpochMs = entity.createdAtEpochMs,
            openingBalanceDateEpochMs = entity.openingBalanceDateEpochMs,
            description = entity.description,
            iconIdentifier = entity.iconIdentifier,
            colorIdentifier = entity.colorIdentifier,
            sortOrder = entity.sortOrder
        )
    }
}

@Serializable
data class PortableTransactionDto(
    val id: String,
    val transactionType: String,
    val transactionStatus: String,
    val amountMinorUnits: Long,
    val currencyCode: String,
    val sourceAccountId: String,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val profileId: String? = null,
    val description: String,
    val notes: String? = null,
    val transactionDateEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val originalTransactionId: String? = null,
    val reversalTransactionId: String? = null,
    val exchangeRate: String? = null,
    val exchangeRateReferenceId: String? = null,
    val destinationAmountMinorUnits: Long? = null,
    val destinationCurrencyCode: String? = null
) {
    fun toEntity(): TransactionEntity {
        val parsedType = runCatching { TransactionType.valueOf(transactionType) }.getOrElse {
            throw IllegalArgumentException("Unsupported transactionType: '$transactionType'.")
        }
        val parsedStatus = runCatching { TransactionStatus.valueOf(transactionStatus) }.getOrElse {
            throw IllegalArgumentException("Unsupported transactionStatus: '$transactionStatus'.")
        }
        return TransactionEntity(
            id = id,
            transactionType = parsedType,
            transactionStatus = parsedStatus,
            amountMinorUnits = amountMinorUnits,
            currencyCode = currencyCode,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            categoryId = categoryId,
            profileId = profileId,
            description = description,
            notes = notes,
            transactionDateEpochMs = transactionDateEpochMs,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
            originalTransactionId = originalTransactionId,
            reversalTransactionId = reversalTransactionId,
            exchangeRate = exchangeRate,
            exchangeRateReferenceId = exchangeRateReferenceId,
            destinationAmountMinorUnits = destinationAmountMinorUnits,
            destinationCurrencyCode = destinationCurrencyCode
        )
    }

    companion object {
        fun fromEntity(entity: TransactionEntity) = PortableTransactionDto(
            id = entity.id,
            transactionType = entity.transactionType.name,
            transactionStatus = entity.transactionStatus.name,
            amountMinorUnits = entity.amountMinorUnits,
            currencyCode = entity.currencyCode,
            sourceAccountId = entity.sourceAccountId,
            destinationAccountId = entity.destinationAccountId,
            categoryId = entity.categoryId,
            profileId = entity.profileId,
            description = entity.description,
            notes = entity.notes,
            transactionDateEpochMs = entity.transactionDateEpochMs,
            createdAtEpochMs = entity.createdAtEpochMs,
            updatedAtEpochMs = entity.updatedAtEpochMs,
            originalTransactionId = entity.originalTransactionId,
            reversalTransactionId = entity.reversalTransactionId,
            exchangeRate = entity.exchangeRate,
            exchangeRateReferenceId = entity.exchangeRateReferenceId,
            destinationAmountMinorUnits = entity.destinationAmountMinorUnits,
            destinationCurrencyCode = entity.destinationCurrencyCode
        )
    }
}

@Serializable
data class PortableLedgerEntryDto(
    val id: String,
    val transactionId: String,
    val accountId: String,
    val signedMinorUnits: Long,
    val currencyCode: String,
    val entryType: String,
    val timestampEpochMs: Long
) {
    fun toEntity(): LedgerEntryEntity {
        val parsedType = runCatching { LedgerEntryType.valueOf(entryType) }.getOrElse {
            throw IllegalArgumentException("Unsupported ledger entryType: '$entryType'.")
        }
        return LedgerEntryEntity(
            id = id,
            transactionId = transactionId,
            accountId = accountId,
            signedMinorUnits = signedMinorUnits,
            currencyCode = currencyCode,
            entryType = parsedType,
            timestampEpochMs = timestampEpochMs
        )
    }

    companion object {
        fun fromEntity(entity: LedgerEntryEntity) = PortableLedgerEntryDto(
            id = entity.id,
            transactionId = entity.transactionId,
            accountId = entity.accountId,
            signedMinorUnits = entity.signedMinorUnits,
            currencyCode = entity.currencyCode,
            entryType = entity.entryType.name,
            timestampEpochMs = entity.timestampEpochMs
        )
    }
}

@Serializable
data class PortableBudgetDto(
    val id: String,
    val name: String,
    val period: String,
    val startDateEpochMs: Long,
    val endDateEpochMs: Long,
    val currencyCode: String,
    val allocatedAmountMinorUnits: Long,
    val profileId: String,
    val isArchived: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
) {
    fun toEntity(): BudgetEntity {
        val parsedPeriod = runCatching { BudgetPeriod.valueOf(period) }.getOrElse {
            throw IllegalArgumentException("Unsupported budget period: '$period'.")
        }
        return BudgetEntity(
            id = id,
            name = name,
            period = parsedPeriod,
            startDateEpochMs = startDateEpochMs,
            endDateEpochMs = endDateEpochMs,
            currencyCode = currencyCode,
            allocatedAmountMinorUnits = allocatedAmountMinorUnits,
            profileId = profileId,
            isArchived = isArchived,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs
        )
    }

    companion object {
        fun fromEntity(entity: BudgetEntity) = PortableBudgetDto(
            id = entity.id,
            name = entity.name,
            period = entity.period.name,
            startDateEpochMs = entity.startDateEpochMs,
            endDateEpochMs = entity.endDateEpochMs,
            currencyCode = entity.currencyCode,
            allocatedAmountMinorUnits = entity.allocatedAmountMinorUnits,
            profileId = entity.profileId,
            isArchived = entity.isArchived,
            createdAtEpochMs = entity.createdAtEpochMs,
            updatedAtEpochMs = entity.updatedAtEpochMs
        )
    }
}

@Serializable
data class PortableBudgetAllocationDto(
    val id: String,
    val budgetId: String,
    val categoryId: String,
    val allocatedAmountMinorUnits: Long
) {
    fun toEntity() = BudgetCategoryAllocationEntity(
        id = id,
        budgetId = budgetId,
        categoryId = categoryId,
        allocatedAmountMinorUnits = allocatedAmountMinorUnits
    )

    companion object {
        fun fromEntity(entity: BudgetCategoryAllocationEntity) = PortableBudgetAllocationDto(
            id = entity.id,
            budgetId = entity.budgetId,
            categoryId = entity.categoryId,
            allocatedAmountMinorUnits = entity.allocatedAmountMinorUnits
        )
    }
}

/**
 * Portable JSON envelope (`profile_backup_v1.json`) for single-profile backups (backupMode = 2).
 */
@Serializable
data class ProfileBackupPayload(
    val formatVersion: Int = FORMAT_VERSION,
    val schemaVersion: Int = BackupCryptoEngine.SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val profile: PortableProfileDto,
    val currencies: List<PortableCurrencyDto>,
    val exchangeRates: List<PortableExchangeRateDto>,
    val categories: List<PortableCategoryDto>,
    val accounts: List<PortableAccountDto>,
    val transactions: List<PortableTransactionDto>,
    val ledgerEntries: List<PortableLedgerEntryDto>,
    val budgets: List<PortableBudgetDto>,
    val budgetCategoryAllocations: List<PortableBudgetAllocationDto>
) {
    companion object {
        const val FORMAT_VERSION = 1
        const val MAX_RECORDS_PER_COLLECTION = 250_000
        const val MAX_FIELD_LENGTH = 2_000

        private val JSON = Json {
            ignoreUnknownKeys = false
            encodeDefaults = true
            prettyPrint = false
        }

        fun toJsonBytes(payload: ProfileBackupPayload): ByteArray {
            val bytes = JSON.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
            require(bytes.size.toLong() in 1L..BackupCryptoEngine.MAX_PLAINTEXT_SIZE) {
                "Serialized profile backup (${bytes.size} bytes) exceeds 128 MiB limit."
            }
            return bytes
        }

        fun fromJsonBytes(bytes: ByteArray): ProfileBackupPayload {
            require(bytes.size.toLong() in 1L..BackupCryptoEngine.MAX_PLAINTEXT_SIZE) {
                "Profile backup payload size (${bytes.size} bytes) exceeds 128 MiB limit."
            }
            return try {
                val text = bytes.toString(StandardCharsets.UTF_8)
                JSON.decodeFromString<ProfileBackupPayload>(text)
            } catch (t: Throwable) {
                throw IllegalArgumentException(
                    "Malformed profile backup JSON payload: ${t.message ?: "Invalid format"}",
                    t
                )
            }
        }
    }
}
