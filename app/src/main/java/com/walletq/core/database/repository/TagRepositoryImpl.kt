package com.walletq.core.database.repository

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TagDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.TransactionTagCrossRef
import com.walletq.core.database.entity.TransactionTagEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionTagWithCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TagRepositoryImpl @Inject constructor(
    private val tagDao: TagDao,
    private val transactionDao: TransactionDao,
    private val accountDao: AccountDao,
    private val profileDao: ProfileDao,
    private val transactionRunner: TransactionRunner
) : TagRepository {

    override fun observeTagsForProfile(profileId: String): Flow<List<TransactionTag>> =
        tagDao.observeTagsForProfile(profileId).map { list -> list.map { it.toDomain() } }

    override fun observeActiveTagsForProfile(profileId: String): Flow<List<TransactionTag>> =
        tagDao.observeActiveTagsForProfile(profileId).map { list -> list.map { it.toDomain() } }

    override fun observeTagsWithCountsForProfile(profileId: String): Flow<List<TransactionTagWithCount>> =
        combine(
            tagDao.observeTagsForProfile(profileId),
            tagDao.observeTagCountsForProfile(profileId)
        ) { tags, counts ->
            val countById = counts.associate { it.tagId to it.transactionCount }
            tags.map { entity ->
                TransactionTagWithCount(
                    tag = entity.toDomain(),
                    transactionCount = countById[entity.id] ?: 0
                )
            }
        }

    override fun observeTagsByTransactionForProfile(profileId: String): Flow<Map<String, List<TransactionTag>>> =
        combine(
            tagDao.observeTagsForProfile(profileId),
            tagDao.observeCrossRefsForProfile(profileId)
        ) { tags, crossRefs ->
            val tagsById = tags.associate { it.id to it.toDomain() }
            crossRefs.groupBy(
                keySelector = { it.transactionId },
                valueTransform = { tagsById[it.tagId] }
            ).mapValues { (_, list) ->
                list.filterNotNull().sortedBy { it.name.lowercase() }
            }
        }

    override suspend fun getTagsForTransaction(transactionId: String): List<TransactionTag> {
        val tagIds = tagDao.getTagIdsForTransaction(transactionId)
        if (tagIds.isEmpty()) return emptyList()
        return tagIds.mapNotNull { tagDao.getTagById(it)?.toDomain() }
            .sortedBy { it.name.lowercase() }
    }

    override suspend fun createTag(profileId: String, name: String): Result<TransactionTag> = runCatching {
        transactionRunner {
            profileDao.getById(profileId)
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")
            val displayName = TransactionTag.cleanDisplayName(name)
            require(displayName.isNotEmpty()) { "Tag name cannot be blank." }
            require(displayName.length <= 64) { "Tag name cannot exceed 64 characters." }

            val normalized = TransactionTag.normalizeName(displayName)
            val existing = tagDao.getTagByNormalizedName(profileId, normalized)
            require(existing == null) {
                "A tag named '${existing?.name}' already exists in this profile."
            }

            val now = System.currentTimeMillis()
            val entity = TransactionTagEntity(
                id = UUID.randomUUID().toString(),
                profileId = profileId,
                name = displayName,
                normalizedName = normalized,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                archivedAtEpochMs = null
            )
            tagDao.insertTag(entity)
            entity.toDomain()
        }
    }

    override suspend fun renameTag(
        tagId: String,
        profileId: String,
        newName: String
    ): Result<TransactionTag> = runCatching {
        transactionRunner {
            val existing = tagDao.getTagById(tagId)
                ?: throw IllegalArgumentException("Tag '$tagId' does not exist.")
            require(existing.profileId == profileId) {
                "Cannot modify a tag belonging to another profile."
            }

            val displayName = TransactionTag.cleanDisplayName(newName)
            require(displayName.isNotEmpty()) { "Tag name cannot be blank." }
            require(displayName.length <= 64) { "Tag name cannot exceed 64 characters." }

            val normalized = TransactionTag.normalizeName(displayName)
            val duplicate = tagDao.getTagByNormalizedName(profileId, normalized)
            require(duplicate == null || duplicate.id == tagId) {
                "A tag named '${duplicate?.name}' already exists in this profile."
            }

            val updated = existing.copy(
                name = displayName,
                normalizedName = normalized,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            tagDao.updateTag(updated)
            updated.toDomain()
        }
    }

    override suspend fun archiveTag(tagId: String, profileId: String): Result<TransactionTag> = runCatching {
        transactionRunner {
            val existing = tagDao.getTagById(tagId)
                ?: throw IllegalArgumentException("Tag '$tagId' does not exist.")
            require(existing.profileId == profileId) {
                "Cannot archive a tag belonging to another profile."
            }
            if (existing.archivedAtEpochMs != null) return@transactionRunner existing.toDomain()

            val now = System.currentTimeMillis()
            val updated = existing.copy(
                updatedAtEpochMs = now,
                archivedAtEpochMs = now
            )
            tagDao.updateTag(updated)
            updated.toDomain()
        }
    }

    override suspend fun restoreTag(tagId: String, profileId: String): Result<TransactionTag> = runCatching {
        transactionRunner {
            val existing = tagDao.getTagById(tagId)
                ?: throw IllegalArgumentException("Tag '$tagId' does not exist.")
            require(existing.profileId == profileId) {
                "Cannot restore a tag belonging to another profile."
            }
            if (existing.archivedAtEpochMs == null) return@transactionRunner existing.toDomain()

            val updated = existing.copy(
                updatedAtEpochMs = System.currentTimeMillis(),
                archivedAtEpochMs = null
            )
            tagDao.updateTag(updated)
            updated.toDomain()
        }
    }

    override suspend fun deleteTag(
        tagId: String,
        profileId: String,
        forceDeleteAssociations: Boolean
    ): Result<Unit> = runCatching {
        transactionRunner {
            val existing = tagDao.getTagById(tagId)
                ?: throw IllegalArgumentException("Tag '$tagId' does not exist.")
            require(existing.profileId == profileId) {
                "Cannot delete a tag belonging to another profile."
            }

            val usageCount = tagDao.countTransactionsForTag(tagId)
            if (usageCount > 0 && !forceDeleteAssociations) {
                throw IllegalStateException(
                    "Tag '${existing.name}' is associated with $usageCount transaction(s). Archive it to preserve history, or confirm permanent deletion."
                )
            }
            if (usageCount > 0) {
                tagDao.deleteCrossRefsForTag(tagId)
            }
            tagDao.deleteTag(existing)
        }
    }

    override suspend fun setTransactionTags(
        transactionId: String,
        tagIds: List<String>,
        activeProfileId: String
    ): Result<Unit> = runCatching {
        transactionRunner {
            val tx = transactionDao.getById(transactionId)
                ?: throw IllegalArgumentException("Transaction '$transactionId' does not exist.")
            val txProfileId = tx.profileId
                ?: accountDao.getById(tx.sourceAccountId)?.profileId
                ?: throw IllegalStateException("Cannot resolve profile ownership for transaction '$transactionId'.")
            require(txProfileId == activeProfileId) {
                "Cannot assign tags to a transaction belonging to another profile."
            }

            val distinctTagIds = tagIds.distinct()
            val currentlyAssigned = tagDao.getTagIdsForTransaction(transactionId).toSet()

            for (tagId in distinctTagIds) {
                val tag = tagDao.getTagById(tagId)
                    ?: throw IllegalArgumentException("Tag '$tagId' does not exist.")
                require(tag.profileId == txProfileId) {
                    "Cannot assign tag '${tag.name}' from another profile to this transaction."
                }
                if (tag.archivedAtEpochMs != null && tagId !in currentlyAssigned) {
                    throw IllegalArgumentException(
                        "Cannot newly assign archived tag '${tag.name}'. Restore it first."
                    )
                }
            }

            tagDao.deleteCrossRefsForTransaction(transactionId)
            if (distinctTagIds.isNotEmpty()) {
                tagDao.insertCrossRefs(
                    distinctTagIds.map { tagId ->
                        TransactionTagCrossRef(transactionId = transactionId, tagId = tagId)
                    }
                )
            }
        }
    }
}
