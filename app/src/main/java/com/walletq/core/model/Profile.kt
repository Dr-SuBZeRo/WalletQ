package com.walletq.core.model

/**
 * Domain model representing an independent financial profile (Personal, Business, or Custom).
 */
data class Profile(
    val id: String,
    val name: String,
    val profileType: ProfileType = ProfileType.PERSONAL,
    val customTypeLabel: String? = null,
    val description: String? = null,
    val defaultCurrencyCode: String = Currency.DEFAULT_REPORTING_CURRENCY.code,
    val isDefault: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long = createdAtEpochMs
) {
    val typeDisplayLabel: String
        get() = if (profileType == ProfileType.CUSTOM && !customTypeLabel.isNullOrBlank()) {
            customTypeLabel
        } else {
            profileType.displayName
        }
}
