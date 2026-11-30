package com.walletq.core.model

/**
 * Stable persisted profile categories in WalletQ.
 */
enum class ProfileType(val displayName: String) {
    PERSONAL("Personal"),
    BUSINESS("Business"),
    CUSTOM("Custom")
}
