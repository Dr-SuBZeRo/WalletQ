package com.walletq.core.database

import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TagDao
import com.walletq.core.database.dao.TagTransactionCountTuple
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.AccountEntity
import com.walletq.core.database.entity.ProfileEntity
import com.walletq.core.database.entity.TransactionEntity
import com.walletq.core.database.entity.TransactionTagCrossRef
import com.walletq.core.database.entity.TransactionTagEntity
import com.walletq.core.database.repository.TagRepositoryImpl
import com.walletq.core.model.AccountType
import com.walletq.core.model.ProfileType
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TagRepositoryTest {

    private class FakeTagDao : TagDao {
        val tags = linkedMapOf<String, TransactionTagEntity>()
        val crossRefs = linkedSetOf<TransactionTagCrossRef>()
        private val tagsFlow = MutableStateFlow<List<TransactionTagEntity>>(emptyList())
        private val refsFlow = MutableStateFlow<List<TransactionTagCrossRef>>(emptyList())

        private fun emitUpdates() {
            tagsFlow.value = tags.values.toList()
            refsFlow.value = crossRefs.toList()
        }

        override suspend fun insertTag(tag: TransactionTagEntity) {
            require(!tags.containsKey(tag.id))
            require(tags.values.none { it.profileId == tag.profileId && it.normalizedName == tag.normalizedName })
            tags[tag.id] = tag
            emitUpdates()
        }

        override suspend fun insertTags(tags: List<TransactionTagEntity>) {
            tags.forEach { insertTag(it) }
        }

        override suspend fun updateTag(tag: TransactionTagEntity) {
            tags[tag.id] = tag
            emitUpdates()
        }

        override suspend fun deleteTag(tag: TransactionTagEntity) {
            require(crossRefs.none { it.tagId == tag.id }) { "FK RESTRICT: tag has associations" }
            tags.remove(tag.id)
            emitUpdates()
        }

        override suspend fun getTagById(id: String) = tags[id]
        override suspend fun getTagByNormalizedName(profileId: String, normalizedName: String) =
            tags.values.firstOrNull { it.profileId == profileId && it.normalizedName == normalizedName }

        override fun observeTagsForProfile(profileId: String): Flow<List<TransactionTagEntity>> =
            tagsFlow.map { list -> list.filter { it.profileId == profileId }.sortedBy { it.name.lowercase() } }

        override fun observeActiveTagsForProfile(profileId: String): Flow<List<TransactionTagEntity>> =
            tagsFlow.map { list -> list.filter { it.profileId == profileId && it.archivedAtEpochMs == null } }

        override suspend fun getTagsForProfileOnce(profileId: String) =
            tags.values.filter { it.profileId == profileId }

        override fun observeAllTags() = tagsFlow

        override suspend fun insertCrossRef(crossRef: TransactionTagCrossRef) {
            crossRefs.add(crossRef)
            emitUpdates()
        }

        override suspend fun insertCrossRefs(crossRefs: List<TransactionTagCrossRef>) {
            this.crossRefs.addAll(crossRefs)
            emitUpdates()
        }

        override suspend fun deleteCrossRefsForTransaction(transactionId: String) {
            crossRefs.removeIf { it.transactionId == transactionId }
            emitUpdates()
        }

        override suspend fun deleteCrossRefsForTag(tagId: String) {
            crossRefs.removeIf { it.tagId == tagId }
            emitUpdates()
        }

        override suspend fun getTagIdsForTransaction(transactionId: String) =
            crossRefs.filter { it.transactionId == transactionId }.map { it.tagId }

        override suspend fun countTransactionsForTag(tagId: String) =
            crossRefs.count { it.tagId == tagId }

        override fun observeTagCountsForProfile(profileId: String): Flow<List<TagTransactionCountTuple>> =
            refsFlow.map { refs ->
                tags.values.filter { it.profileId == profileId }.map { t ->
                    TagTransactionCountTuple(t.id, refs.count { it.tagId == t.id })
                }
            }

        override fun observeCrossRefsForProfile(profileId: String): Flow<List<TransactionTagCrossRef>> =
            refsFlow.map { refs ->
                val pTagIds = tags.values.filter { it.profileId == profileId }.mapTo(mutableSetOf()) { it.id }
                refs.filter { it.tagId in pTagIds }
            }

        override fun observeAllCrossRefs() = refsFlow
    }

    private lateinit var tagDao: FakeTagDao
    private val txs = linkedMapOf<String, TransactionEntity>()
    private val accounts = linkedMapOf<String, AccountEntity>()
    private val profiles = linkedMapOf<String, ProfileEntity>()
    private lateinit var repository: TagRepositoryImpl

    @Before
    fun setUp() {
        tagDao = FakeTagDao()
        profiles["p1"] = ProfileEntity("p1", "Personal", ProfileType.PERSONAL, true, 100L)
        profiles["p2"] = ProfileEntity("p2", "Business", ProfileType.BUSINESS, false, 100L)
        accounts["a1"] = AccountEntity("a1", "p1", "Cash", AccountType.CASH, "INR", 0L, 0L, false, 100L)
        accounts["a2"] = AccountEntity("a2", "p2", "Biz", AccountType.BANK, "INR", 0L, 0L, false, 100L)
        txs["tx1"] = TransactionEntity(
            id = "tx1",
            transactionType = TransactionType.EXPENSE,
            transactionStatus = TransactionStatus.POSTED,
            amountMinorUnits = 1500L,
            currencyCode = "INR",
            sourceAccountId = "a1",
            profileId = "p1",
            description = "Clinic",
            transactionDateEpochMs = 200L,
            createdAtEpochMs = 200L,
            updatedAtEpochMs = 200L
        )
        txs["tx-transfer"] = TransactionEntity(
            id = "tx-transfer",
            transactionType = TransactionType.TRANSFER,
            transactionStatus = TransactionStatus.POSTED,
            amountMinorUnits = 5000L,
            currencyCode = "INR",
            sourceAccountId = "a1",
            destinationAccountId = "a1",
            profileId = "p1",
            description = "Transfer",
            transactionDateEpochMs = 200L,
            createdAtEpochMs = 200L,
            updatedAtEpochMs = 200L,
            destinationAmountMinorUnits = 5000L,
            destinationCurrencyCode = "INR"
        )
        txs["tx-p2"] = TransactionEntity(
            id = "tx-p2",
            transactionType = TransactionType.INCOME,
            transactionStatus = TransactionStatus.POSTED,
            amountMinorUnits = 9000L,
            currencyCode = "INR",
            sourceAccountId = "a2",
            profileId = "p2",
            description = "Invoice",
            transactionDateEpochMs = 200L,
            createdAtEpochMs = 200L,
            updatedAtEpochMs = 200L
        )

        val txDao = object : TransactionDao {
            override suspend fun insert(transaction: TransactionEntity) { txs[transaction.id] = transaction }
            override suspend fun insertAll(transactions: List<TransactionEntity>) {}
            override suspend fun update(transaction: TransactionEntity) {}
            override suspend fun delete(transaction: TransactionEntity) { txs.remove(transaction.id) }
            override suspend fun getById(id: String) = txs[id]
            override suspend fun getChildrenOf(originalId: String) = emptyList<TransactionEntity>()
            override fun getTransactionFlow(id: String) = flowOf(txs[id])
            override fun observeAll() = flowOf(txs.values.toList())
            override fun observeByAccount(accountId: String) = flowOf(emptyList<TransactionEntity>())
            override fun observeByProfile(profileId: String) = flowOf(emptyList<TransactionEntity>())
            override fun observeByDateRange(startDateEpochMs: Long, endDateEpochMs: Long) = flowOf(emptyList<TransactionEntity>())
            override fun observeByType(type: TransactionType) = flowOf(emptyList<TransactionEntity>())
            override fun search(query: String) = flowOf(emptyList<TransactionEntity>())
            override suspend fun updateReversalStatus(id: String, status: TransactionStatus, reversalTransactionId: String, updatedAtEpochMs: Long) {}
            override suspend fun countTransactionsUsingCategory(categoryId: String) = 0
            override suspend fun countTransactionsForAccount(accountId: String) = 0
            override suspend fun getCount() = txs.size
        }
        val accDao = object : AccountDao {
            override suspend fun insert(account: AccountEntity) {}
            override suspend fun update(account: AccountEntity) {}
            override suspend fun delete(account: AccountEntity) {}
            override suspend fun getById(id: String) = accounts[id]
            override fun getAccountsByProfileFlow(profileId: String) = flowOf(emptyList<AccountEntity>())
            override fun getAllActiveAccountsFlow() = flowOf(emptyList<AccountEntity>())
            override fun observeAllAccountsFlow() = flowOf(emptyList<AccountEntity>())
            override fun observeAccountByIdFlow(id: String) = flowOf(null)
            override suspend fun findByNameInProfile(profileId: String, name: String) = null
            override suspend fun getCount() = accounts.size
            override suspend fun getMaxSortOrder(profileId: String) = 0
            override suspend fun setSortOrder(id: String, sortOrder: Int) {}
            override suspend fun updateCurrentBalance(id: String, balance: Long) {}
            override suspend fun setArchived(id: String, isArchived: Boolean) {}
        }
        val profDao = object : ProfileDao {
            override suspend fun insert(profile: ProfileEntity) {}
            override suspend fun update(profile: ProfileEntity) {}
            override suspend fun delete(profile: ProfileEntity) {}
            override suspend fun getById(id: String) = profiles[id]
            override fun getAllProfilesFlow() = flowOf(profiles.values.toList())
            override fun getDefaultProfileFlow() = flowOf(profiles["p1"])
            override fun observeByIdFlow(id: String) = flowOf(profiles[id])
            override suspend fun clearDefaultFlags() {}
            override suspend fun setDefaultProfile(id: String, updatedAtEpochMs: Long) {}
            override suspend fun getCount() = profiles.size
        }

        repository = TagRepositoryImpl(
            tagDao = tagDao,
            transactionDao = txDao,
            accountDao = accDao,
            profileDao = profDao,
            transactionRunner = object : TransactionRunner {
                override suspend fun <T> invoke(block: suspend () -> T): T = block()
            }
        )
    }

    @Test
    fun createRenameArchiveRestoreDelete_andDuplicateValidation() = runTest {
        assertTrue(repository.createTag("p1", "   ").isFailure)

        val medical = repository.createTag("p1", "  Medical   Care ").getOrThrow()
        assertEquals("Medical Care", medical.name)
        assertEquals("medical care", medical.normalizedName)

        // Case-insensitive duplicate in same profile is rejected
        assertTrue(repository.createTag("p1", "MEDICAL care").isFailure)

        // Same name in different profile is allowed
        val bizMedical = repository.createTag("p2", "Medical Care").getOrThrow()
        assertEquals("p2", bizMedical.profileId)

        // Cross-profile rename/archive/delete rejected
        assertTrue(repository.renameTag(medical.id, "p2", "Renamed").isFailure)
        assertTrue(repository.archiveTag(medical.id, "p2").isFailure)
        assertTrue(repository.deleteTag(medical.id, "p2").isFailure)

        // Assign to tx1 and rename -> association remains intact
        repository.setTransactionTags("tx1", listOf(medical.id), "p1").getOrThrow()
        val renamed = repository.renameTag(medical.id, "p1", "Healthcare").getOrThrow()
        assertEquals(medical.id, renamed.id)
        assertEquals(listOf("Healthcare"), repository.getTagsForTransaction("tx1").map { it.name })

        // Accidental deletion blocked when associations exist; archive preserves history
        assertTrue(repository.deleteTag(medical.id, "p1", forceDeleteAssociations = false).isFailure)
        val archived = repository.archiveTag(medical.id, "p1").getOrThrow()
        assertNotNull(archived.archivedAtEpochMs)
        assertEquals(1, repository.getTagsForTransaction("tx1").size)

        // Restoring clears archivedAtEpochMs; force delete removes associations and tag
        val restored = repository.restoreTag(medical.id, "p1").getOrThrow()
        assertNull(restored.archivedAtEpochMs)
        repository.deleteTag(medical.id, "p1", forceDeleteAssociations = true).getOrThrow()
        assertTrue(repository.getTagsForTransaction("tx1").isEmpty())
    }

    @Test
    fun associations_enforceSameProfileAndArchivedRules() = runTest {
        val travel = repository.createTag("p1", "Travel").getOrThrow()
        val tax = repository.createTag("p1", "Tax Deductible").getOrThrow()
        val p2Tag = repository.createTag("p2", "Client").getOrThrow()

        // Multiple tags + deduplication on transfer
        repository.setTransactionTags("tx-transfer", listOf(travel.id, tax.id, travel.id), "p1").getOrThrow()
        assertEquals(2, repository.getTagsForTransaction("tx-transfer").size)

        // Cross-profile association rejected
        assertTrue(repository.setTransactionTags("tx1", listOf(p2Tag.id), "p1").isFailure)
        assertTrue(repository.setTransactionTags("tx-p2", listOf(travel.id), "p1").isFailure)

        // Archived tag: cannot newly assign to tx1, but remains valid on tx-transfer when editing other tags
        repository.archiveTag(travel.id, "p1").getOrThrow()
        assertTrue(repository.setTransactionTags("tx1", listOf(travel.id), "p1").isFailure)
        repository.setTransactionTags("tx-transfer", listOf(travel.id), "p1").getOrThrow()
        assertEquals(listOf("Travel"), repository.getTagsForTransaction("tx-transfer").map { it.name })

        val counts = repository.observeTagsWithCountsForProfile("p1").first().associate { it.tag.id to it.transactionCount }
        assertEquals(1, counts[travel.id])
        assertEquals(0, counts[tax.id])
        assertFalse(tagDao.tags.containsKey("nonexistent"))
    }
}
