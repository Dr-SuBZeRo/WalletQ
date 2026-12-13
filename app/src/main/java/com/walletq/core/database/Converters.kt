package com.walletq.core.database

import androidx.room.TypeConverter
import com.walletq.core.model.AccountType
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedScheduleStatus
import com.walletq.core.model.ProfileType
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.SavingsGoalEntryType
import com.walletq.core.model.SavingsGoalStatus
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import java.math.BigDecimal

class Converters {

    @TypeConverter
    fun fromAccountType(type: AccountType): String = type.name

    @TypeConverter
    fun toAccountType(value: String): AccountType = try {
        AccountType.valueOf(value)
    } catch (e: Exception) {
        AccountType.OTHER
    }

    @TypeConverter
    fun fromTransactionType(type: TransactionType): String = type.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType = try {
        TransactionType.valueOf(value)
    } catch (e: Exception) {
        TransactionType.EXPENSE
    }

    @TypeConverter
    fun fromTransactionStatus(status: TransactionStatus): String = status.name

    @TypeConverter
    fun toTransactionStatus(value: String): TransactionStatus = try {
        TransactionStatus.valueOf(value)
    } catch (e: Exception) {
        TransactionStatus.POSTED
    }

    @TypeConverter
    fun fromLedgerEntryType(type: LedgerEntryType): String = type.name

    @TypeConverter
    fun toLedgerEntryType(value: String): LedgerEntryType = try {
        LedgerEntryType.valueOf(value)
    } catch (e: Exception) {
        LedgerEntryType.DEBIT
    }

    @TypeConverter
    fun fromBigDecimal(value: BigDecimal?): String? = value?.toPlainString()

    @TypeConverter
    fun toBigDecimal(value: String?): BigDecimal? = value?.let { BigDecimal(it) }

    @TypeConverter
    fun fromBudgetPeriod(period: BudgetPeriod): String = period.name

    @TypeConverter
    fun toBudgetPeriod(value: String): BudgetPeriod = try {
        BudgetPeriod.valueOf(value)
    } catch (e: Exception) {
        BudgetPeriod.MONTHLY
    }

    @TypeConverter
    fun fromProfileType(type: ProfileType): String = type.name

    @TypeConverter
    fun toProfileType(value: String): ProfileType = try {
        ProfileType.valueOf(value)
    } catch (e: Exception) {
        ProfileType.PERSONAL
    }

    @TypeConverter
    fun fromRecurrenceFrequency(value: RecurrenceFrequency?): String? = value?.name

    @TypeConverter
    fun toRecurrenceFrequency(value: String?): RecurrenceFrequency? =
        value?.let { runCatching { RecurrenceFrequency.valueOf(it) }.getOrNull() }

    @TypeConverter
    fun fromPlannedScheduleStatus(value: PlannedScheduleStatus): String = value.name

    @TypeConverter
    fun toPlannedScheduleStatus(value: String): PlannedScheduleStatus =
        runCatching { PlannedScheduleStatus.valueOf(value) }.getOrDefault(PlannedScheduleStatus.ACTIVE)

    @TypeConverter
    fun fromPlannedOccurrenceStatus(value: PlannedOccurrenceStatus): String = value.name

    @TypeConverter
    fun toPlannedOccurrenceStatus(value: String): PlannedOccurrenceStatus =
        runCatching { PlannedOccurrenceStatus.valueOf(value) }.getOrDefault(PlannedOccurrenceStatus.PENDING)

    @TypeConverter
    fun fromSavingsGoalStatus(value: SavingsGoalStatus): String = value.name

    @TypeConverter
    fun toSavingsGoalStatus(value: String): SavingsGoalStatus =
        runCatching { SavingsGoalStatus.valueOf(value) }.getOrDefault(SavingsGoalStatus.ACTIVE)

    @TypeConverter
    fun fromSavingsGoalEntryType(value: SavingsGoalEntryType): String = value.name

    @TypeConverter
    fun toSavingsGoalEntryType(value: String): SavingsGoalEntryType =
        runCatching { SavingsGoalEntryType.valueOf(value) }.getOrDefault(SavingsGoalEntryType.CONTRIBUTION)
}
