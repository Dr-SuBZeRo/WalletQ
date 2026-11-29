package com.walletq.core.database.repository

import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType
import kotlinx.coroutines.flow.Flow

interface ProfileRepository {
    fun observeAllProfiles(): Flow<List<Profile>>
    fun observeActiveProfile(): Flow<Profile?>
    suspend fun getProfileById(id: String): Profile?

    suspend fun createProfile(
        name: String,
        profileType: ProfileType,
        customTypeLabel: String? = null,
        description: String? = null,
        defaultCurrencyCode: String,
        setAsActive: Boolean = true
    ): Result<Profile>

    suspend fun updateProfile(
        profileId: String,
        name: String,
        customTypeLabel: String?,
        description: String?,
        defaultCurrencyCode: String
    ): Result<Profile>

    suspend fun switchActiveProfile(profileId: String): Result<Profile>

    suspend fun deleteProfile(profileId: String): Result<Unit>
}
