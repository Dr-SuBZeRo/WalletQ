package com.walletq.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.walletq.core.database.entity.PlannedPaymentEntity
import com.walletq.core.database.entity.PlannedPaymentOccurrenceEntity
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedScheduleStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface PlannedPaymentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlannedPayment(plan: PlannedPaymentEntity)

    @Update
    suspend fun updatePlannedPayment(plan: PlannedPaymentEntity)

    @Query("SELECT * FROM planned_payments WHERE id = :id")
    suspend fun getPlannedPaymentById(id: String): PlannedPaymentEntity?

    @Query("SELECT * FROM planned_payments WHERE profileId = :profileId ORDER BY nextDueLocalDate ASC, createdAtEpochMs DESC")
    fun observePlannedPaymentsForProfile(profileId: String): Flow<List<PlannedPaymentEntity>>

    @Query("SELECT * FROM planned_payments WHERE scheduleStatus = :status")
    suspend fun getPlannedPaymentsByStatusOnce(status: PlannedScheduleStatus): List<PlannedPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOccurrence(occurrence: PlannedPaymentOccurrenceEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOccurrences(occurrences: List<PlannedPaymentOccurrenceEntity>)

    @Update
    suspend fun updateOccurrence(occurrence: PlannedPaymentOccurrenceEntity)

    @Query("SELECT * FROM planned_payment_occurrences WHERE id = :id")
    suspend fun getOccurrenceById(id: String): PlannedPaymentOccurrenceEntity?

    @Query("SELECT * FROM planned_payment_occurrences WHERE plannedPaymentId = :plannedPaymentId ORDER BY sequenceNumber ASC")
    suspend fun getOccurrencesForPlanOnce(plannedPaymentId: String): List<PlannedPaymentOccurrenceEntity>

    @Query("SELECT * FROM planned_payment_occurrences WHERE profileId = :profileId ORDER BY dueLocalDate ASC, sequenceNumber ASC")
    fun observeOccurrencesForProfile(profileId: String): Flow<List<PlannedPaymentOccurrenceEntity>>

    @Query("SELECT * FROM planned_payment_occurrences WHERE status = :status ORDER BY dueLocalDate ASC")
    suspend fun getOccurrencesByStatusOnce(status: PlannedOccurrenceStatus): List<PlannedPaymentOccurrenceEntity>

    @Query("SELECT COALESCE(MAX(sequenceNumber), -1) FROM planned_payment_occurrences WHERE plannedPaymentId = :plannedPaymentId")
    suspend fun getMaxSequenceForPlan(plannedPaymentId: String): Int

    @Query("SELECT * FROM planned_payment_occurrences WHERE linkedTransactionId = :transactionId LIMIT 1")
    suspend fun getOccurrenceByLinkedTransactionId(transactionId: String): PlannedPaymentOccurrenceEntity?

    @Query("DELETE FROM planned_payment_occurrences WHERE plannedPaymentId = :plannedPaymentId AND status = 'PENDING'")
    suspend fun deletePendingOccurrencesForPlan(plannedPaymentId: String)

    @Query("DELETE FROM planned_payments WHERE id = :id")
    suspend fun deletePlannedPaymentById(id: String)
}
