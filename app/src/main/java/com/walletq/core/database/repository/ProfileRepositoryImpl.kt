package com.walletq.core.database.repository

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.HouseholdDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.entity.HouseholdEntity
import com.walletq.core.database.entity.HouseholdMemberEntity
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.mapper.toEntity
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.HouseholdRole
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
    private val householdDao: HouseholdDao,
    private val currencyDao: CurrencyDao,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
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

            // Household profiles establish a compatible Household + OWNER membership record
            if (profileType == ProfileType.HOUSEHOLD) {
                val householdId = "hh-$profileId"
                householdDao.insert(
                    HouseholdEntity(
                        id = householdId,
                        name = trimmedName,
                        description = profile.description ?: "Household unit for $trimmedName",
                        createdAtEpochMs = now
                    )
                )
                householdDao.insertMember(
                    HouseholdMemberEntity(
                        householdId = householdId,
                        profileId = profileId,
                        role = HouseholdRole.OWNER,
                        joinedAtEpochMs = now
                    )
                )
            }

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
        transactionRunner {
            val existing = profileDao.getById(profileId)
                ?: throw IllegalArgumentException("Profile '$profileId' does not exist.")
            require(profileDao.getCount() > 1) {
                "Cannot delete the only remaining profile."
            }
            val hasAccounts = accountDao.getAccountsByProfileFlow(profileId).first().isNotEmpty()
            val hasTransactions = transactionDao.observeByProfile(profileId).first().isNotEmpty()
            if (hasAccounts || hasTransactions) {
                throw IllegalStateException(
                    "Cannot delete profile '${existing.name}' because it still owns financial records."
                )
            }
            profileDao.delete(existing)
        }
    }
}
