package com.walletq.core.database.repository

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.ProfileCleanupDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.mapper.toEntity
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val profileDao: ProfileDao,
    private val categoryDao: CategoryDao,
    private val currencyDao: CurrencyDao,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
    private val profileCleanupDao: ProfileCleanupDao,
    private val preferencesRepository: PreferencesRepository
) : ProfileRepository {

    override fun observeAllProfiles(): Flow<List<Profile>> {
        return profileDao.getAllProfilesFlow().map { list -> list.map { it.toDomain() } }
    }

    override fun observeActiveProfile(): Flow<Profile?> {
        return combine(
            profileDao.getAllProfilesFlow(),
            preferencesRepository.userPreferencesFlow
        ) { profiles, prefs ->
            val domainProfiles = profiles.map { it.toDomain() }
            val activeId = prefs.activeProfileId
            domainProfiles.find { it.id == activeId }
                ?: domainProfiles.find { it.isDefault }
                ?: domainProfiles.firstOrNull()
        }
    }

    override suspend fun getProfileById(id: String): Profile? {
        return profileDao.getById(id)?.toDomain()
    }

    override suspend fun createProfile(
        name: String,
        profileType: ProfileType,
        customTypeLabel: String?,
        description: String?,
        defaultCurrencyCode: String,
        setAsActive: Boolean
    ): Result<Profile> = runCatching {
        val created = transactionRunner {
            val trimmedName = name.trim()
            require(trimmedName.isNotEmpty()) { "Profile name cannot be blank." }

            val normalizedCustomLabel = if (profileType == ProfileType.CUSTOM) {
                val label = customTypeLabel?.trim().orEmpty()
                require(label.isNotEmpty()) { "Custom profile type requires a label." }
                label
            } else {
                null
            }

            val normalizedCurrency = defaultCurrencyCode.trim().uppercase()
            currencyDao.getByCode(normalizedCurrency)
                ?: throw IllegalArgumentException("Currency '$normalizedCurrency' is not supported.")

            val now = System.currentTimeMillis()
            val profileId = UUID.randomUUID().toString()
            val existingCount = profileDao.getCount()
            val makeDefault = setAsActive || existingCount == 0

            if (makeDefault) {
                profileDao.clearDefaultFlags()
            }

            val profile = Profile(
                id = profileId,
                name = trimmedName,
                profileType = profileType,
                customTypeLabel = normalizedCustomLabel,
                description = description?.trim()?.ifEmpty { null },
                defaultCurrencyCode = normalizedCurrency,
                isDefault = makeDefault,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            profileDao.insert(profile.toEntity())
            val starterCategories = categoryDao.observeAll().first().filter { it.isSystemCategory }
            val categoryIds = starterCategories.associate { it.id to UUID.randomUUID().toString() }
            categoryDao.insertAll(starterCategories.map { category ->
                category.copy(
                    id = categoryIds.getValue(category.id),
                    parentCategoryId = category.parentCategoryId?.let { categoryIds[it] ?: it },
                    profileId = profileId,
                    isSystemCategory = false
                )
            })
            profile
        }

        if (created.isDefault) {
            preferencesRepository.setActiveProfileId(created.id)
            preferencesRepository.setDefaultCurrency(created.defaultCurrencyCode)
        }
        created
    }

    override suspend fun updateProfile(
        profileId: String,
        name: String,
        customTypeLabel: String?,
        description: String?,
        defaultCurrencyCode: String
    ): Result<Profile> = runCatching {
        val updated = transactionRunner {
            val existing = profileDao.getById(profileId)?.toDomain()
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")

            val trimmedName = name.trim()
            require(trimmedName.isNotEmpty()) { "Profile name cannot be blank." }

            val normalizedCustomLabel = if (existing.profileType == ProfileType.CUSTOM) {
                val label = customTypeLabel?.trim().orEmpty()
                require(label.isNotEmpty()) { "Custom profile type requires a label." }
                label
            } else {
                null
            }

            val normalizedCurrency = defaultCurrencyCode.trim().uppercase()
            currencyDao.getByCode(normalizedCurrency)
                ?: throw IllegalArgumentException("Currency '$normalizedCurrency' is not supported.")

            val updatedProfile = existing.copy(
                name = trimmedName,
                customTypeLabel = normalizedCustomLabel,
                description = description?.trim()?.ifEmpty { null },
                defaultCurrencyCode = normalizedCurrency,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            profileDao.update(updatedProfile.toEntity())
            updatedProfile
        }

        if (updated.isDefault) {
            preferencesRepository.setDefaultCurrency(updated.defaultCurrencyCode)
        }
        updated
    }

    override suspend fun switchActiveProfile(profileId: String): Result<Profile> = runCatching {
        val profile = transactionRunner {
            val target = profileDao.getById(profileId)?.toDomain()
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")
            val now = System.currentTimeMillis()
            profileDao.clearDefaultFlags()
            profileDao.setDefaultProfile(profileId, now)
            target.copy(isDefault = true, updatedAtEpochMs = now)
        }
        preferencesRepository.setActiveProfileId(profile.id)
        preferencesRepository.setDefaultCurrency(profile.defaultCurrencyCode)
        profile
    }

    override suspend fun deleteProfile(profileId: String): Result<Unit> = runCatching {
        val nextActive = transactionRunner {
            val existing = profileDao.getById(profileId)
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")
            require(profileDao.getCount() > 1) {
                "Cannot delete the only remaining profile."
            }

            // Delete all profile-owned financial records in foreign-key-safe order
            // without affecting system categories or unrelated profiles.
            profileCleanupDao.deleteTransactionTagCrossRefsForProfile(profileId)
            profileCleanupDao.deletePlannedPaymentOccurrencesForProfile(profileId)
            profileCleanupDao.deletePlannedPaymentsForProfile(profileId)
            profileCleanupDao.deleteSavingsGoalEntriesForProfile(profileId)
            profileCleanupDao.deleteSavingsGoalsForProfile(profileId)
            profileCleanupDao.deleteLedgerEntriesForProfile(profileId)
            profileCleanupDao.clearTransactionAuditLinksForProfile(profileId)
            profileCleanupDao.deleteTransactionsForProfile(profileId)
            profileCleanupDao.deleteTransactionTagsForProfile(profileId)
            profileCleanupDao.deleteBudgetsForProfile(profileId)
            profileCleanupDao.deleteAccountsForProfile(profileId)
            profileCleanupDao.clearParentCategoriesForProfile(profileId)
            profileCleanupDao.deleteCustomCategoriesForProfile(profileId)
            profileDao.delete(existing)

            val activePrefId = preferencesRepository.userPreferencesFlow.first().activeProfileId
            if (existing.isDefault || activePrefId == profileId) {
                val fallback = profileDao.getAllProfilesFlow().first().firstOrNull()
                if (fallback != null) {
                    val now = System.currentTimeMillis()
                    profileDao.clearDefaultFlags()
                    profileDao.setDefaultProfile(fallback.id, now)
                    fallback.toDomain()
                } else {
                    null
                }
            } else {
                null
            }
        }
        if (nextActive != null) {
            preferencesRepository.setActiveProfileId(nextActive.id)
            preferencesRepository.setDefaultCurrency(nextActive.defaultCurrencyCode)
        }
    }
}
