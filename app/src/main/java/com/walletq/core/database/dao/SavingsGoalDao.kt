package com.walletq.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.walletq.core.database.entity.SavingsGoalEntity
import com.walletq.core.database.entity.SavingsGoalEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavingsGoalDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGoal(goal: SavingsGoalEntity)

    @Update
    suspend fun updateGoal(goal: SavingsGoalEntity)

    @Query("DELETE FROM savings_goals WHERE id = :goalId")
    suspend fun deleteGoalById(goalId: String)

    @Query("SELECT * FROM savings_goals WHERE id = :id")
    suspend fun getGoalById(id: String): SavingsGoalEntity?

    @Query("SELECT * FROM savings_goals WHERE profileId = :profileId ORDER BY status ASC, createdAtEpochMs DESC")
    fun observeGoalsForProfile(profileId: String): Flow<List<SavingsGoalEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: SavingsGoalEntryEntity)

    @Update
    suspend fun updateEntry(entry: SavingsGoalEntryEntity)

    @Query("SELECT * FROM savings_goal_entries WHERE id = :id")
    suspend fun getEntryById(id: String): SavingsGoalEntryEntity?

    @Query("SELECT * FROM savings_goal_entries WHERE goalId = :goalId ORDER BY entryDateEpochMs DESC, createdAtEpochMs DESC")
    fun observeEntriesForGoal(goalId: String): Flow<List<SavingsGoalEntryEntity>>

    @Query("SELECT * FROM savings_goal_entries WHERE profileId = :profileId ORDER BY entryDateEpochMs DESC, createdAtEpochMs DESC")
    fun observeEntriesForProfile(profileId: String): Flow<List<SavingsGoalEntryEntity>>

    @Query("SELECT * FROM savings_goal_entries WHERE goalId = :goalId ORDER BY entryDateEpochMs ASC, createdAtEpochMs ASC")
    suspend fun getEntriesForGoalOnce(goalId: String): List<SavingsGoalEntryEntity>

    @Query("SELECT * FROM savings_goal_entries WHERE linkedTransactionId = :transactionId LIMIT 1")
    suspend fun getEntryByLinkedTransactionId(transactionId: String): SavingsGoalEntryEntity?
}
