package com.walletq.core.database.repository

import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionTagWithCount
import kotlinx.coroutines.flow.Flow

interface TagRepository {
    fun observeTagsForProfile(profileId: String): Flow<List<TransactionTag>>
    fun observeActiveTagsForProfile(profileId: String): Flow<List<TransactionTag>>
    fun observeTagsWithCountsForProfile(profileId: String): Flow<List<TransactionTagWithCount>>
    fun observeTagsByTransactionForProfile(profileId: String): Flow<Map<String, List<TransactionTag>>>
    suspend fun getTagsForTransaction(transactionId: String): List<TransactionTag>

    suspend fun createTag(profileId: String, name: String): Result<TransactionTag>
    suspend fun renameTag(tagId: String, profileId: String, newName: String): Result<TransactionTag>
    suspend fun archiveTag(tagId: String, profileId: String): Result<TransactionTag>
    suspend fun restoreTag(tagId: String, profileId: String): Result<TransactionTag>
    suspend fun deleteTag(tagId: String, profileId: String, forceDeleteAssociations: Boolean = false): Result<Unit>

    suspend fun setTransactionTags(
        transactionId: String,
        tagIds: List<String>,
        activeProfileId: String
    ): Result<Unit>
}
