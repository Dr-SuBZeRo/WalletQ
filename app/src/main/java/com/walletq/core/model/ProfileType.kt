package com.walletq.core.model

/**
 * Stable persisted profile categories in WalletQ.
 */
enum class ProfileType(val displayName: String) {
    PERSONAL("Personal"),
    HOUSEHOLD("Household"),
    BUSINESS("Business"),
    CUSTOM("Custom");

    fun toOwnershipType(): OwnershipType = when (this) {
        HOUSEHOLD -> OwnershipType.HOUSEHOLD
        PERSONAL, BUSINESS, CUSTOM -> OwnershipType.PERSONAL
    }
}
