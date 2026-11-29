package com.walletq.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.walletq.core.model.ProfileType

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val type: ProfileType,
    val isDefault: Boolean,
    val createdAtEpochMs: Long,
    val customTypeLabel: String? = null,
    val description: String? = null,
    val defaultCurrencyCode: String = "INR",
    val updatedAtEpochMs: Long = createdAtEpochMs
)
