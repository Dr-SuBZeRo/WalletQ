package com.walletq.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.walletq.core.database.entity.TransactionTagCrossRef
import com.walletq.core.database.entity.TransactionTagEntity
import kotlinx.coroutines.flow.Flow

data class TagTransactionCountTuple(
    val tagId: String,
    val transactionCount: Int
)

@Dao
interface TagDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTag(tag: TransactionTagEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTags(tags: List<TransactionTagEntity>)

    @Update
    suspend fun updateTag(tag: TransactionTagEntity)

    @Delete
    suspend fun deleteTag(tag: TransactionTagEntity)

    @Query("SELECT * FROM transaction_tags WHERE id = :id")
    suspend fun getTagById(id: String): TransactionTagEntity?

    @Query("SELECT * FROM transaction_tags WHERE profileId = :profileId AND normalizedName = :normalizedName LIMIT 1")
    suspend fun getTagByNormalizedName(profileId: String, normalizedName: String): TransactionTagEntity?

    @Query("SELECT * FROM transaction_tags WHERE profileId = :profileId ORDER BY archivedAtEpochMs IS NOT NULL ASC, name COLLATE NOCASE ASC")
    fun observeTagsForProfile(profileId: String): Flow<List<TransactionTagEntity>>

    @Query("SELECT * FROM transaction_tags WHERE profileId = :profileId AND archivedAtEpochMs IS NULL ORDER BY name COLLATE NOCASE ASC")
    fun observeActiveTagsForProfile(profileId: String): Flow<List<TransactionTagEntity>>

    @Query("SELECT * FROM transaction_tags WHERE profileId = :profileId ORDER BY name COLLATE NOCASE ASC")
    suspend fun getTagsForProfileOnce(profileId: String): List<TransactionTagEntity>

    @Query("SELECT * FROM transaction_tags ORDER BY profileId ASC, name COLLATE NOCASE ASC")
    fun observeAllTags(): Flow<List<TransactionTagEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRef(crossRef: TransactionTagCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(crossRefs: List<TransactionTagCrossRef>)

    @Query("DELETE FROM transaction_tag_cross_refs WHERE transactionId = :transactionId")
    suspend fun deleteCrossRefsForTransaction(transactionId: String)

    @Query("DELETE FROM transaction_tag_cross_refs WHERE tagId = :tagId")
    suspend fun deleteCrossRefsForTag(tagId: String)

    @Query("SELECT tagId FROM transaction_tag_cross_refs WHERE transactionId = :transactionId")
    suspend fun getTagIdsForTransaction(transactionId: String): List<String>

    @Query("SELECT COUNT(*) FROM transaction_tag_cross_refs WHERE tagId = :tagId")
    suspend fun countTransactionsForTag(tagId: String): Int

    @Query(
        """
        SELECT t.id AS tagId, COUNT(c.transactionId) AS transactionCount
        FROM transaction_tags t
        LEFT JOIN transaction_tag_cross_refs c ON t.id = c.tagId
        WHERE t.profileId = :profileId
        GROUP BY t.id
        """
    )
    fun observeTagCountsForProfile(profileId: String): Flow<List<TagTransactionCountTuple>>

    @Query(
        """
        SELECT c.*
        FROM transaction_tag_cross_refs c
        INNER JOIN transaction_tags t ON c.tagId = t.id
        WHERE t.profileId = :profileId
        """
    )
    fun observeCrossRefsForProfile(profileId: String): Flow<List<TransactionTagCrossRef>>

    @Query("SELECT * FROM transaction_tag_cross_refs")
    fun observeAllCrossRefs(): Flow<List<TransactionTagCrossRef>>
}
