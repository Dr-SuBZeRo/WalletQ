package com.walletq.core.model

import kotlinx.serialization.Serializable

/**
 * Domain entity representing an income or expense classification.
 *
 * Supports system defaults as well as profile-scoped user-defined categories.
 */
@Serializable
data class Category(
    val id: String,
    val name: String,
    val transactionType: TransactionType,
    val iconIdentifier: String,
    val colorIdentifier: String,
    val parentCategoryId: String? = null,
    val profileId: String? = null,
    val isSystemCategory: Boolean = false,
    val isArchived: Boolean = false,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
) {
    companion object {
        // Predefined System Categories
        val DEFAULT_CATEGORIES = listOf(
            // Expense Categories
            Category("cat-food", "Food & Dining", TransactionType.EXPENSE, "restaurant", "#FF5722", isSystemCategory = true),
            Category("cat-groceries", "Groceries", TransactionType.EXPENSE, "shopping_cart", "#4CAF50", isSystemCategory = true),
            Category("cat-transport", "Transportation", TransactionType.EXPENSE, "directions_car", "#2196F3", isSystemCategory = true),
            Category("cat-housing", "Housing & Rent", TransactionType.EXPENSE, "home", "#795548", isSystemCategory = true),
            Category("cat-utilities", "Utilities & Bills", TransactionType.EXPENSE, "bolt", "#FF9800", isSystemCategory = true),
            Category("cat-health", "Health & Medical", TransactionType.EXPENSE, "medical_services", "#E91E63", isSystemCategory = true),
            Category("cat-entertainment", "Entertainment", TransactionType.EXPENSE, "movie", "#9C27B0", isSystemCategory = true),
            Category("cat-shopping", "Shopping", TransactionType.EXPENSE, "shopping_bag", "#00BCD4", isSystemCategory = true),
            Category("cat-personal", "Personal Care", TransactionType.EXPENSE, "spa", "#009688", isSystemCategory = true),
            Category("cat-education", "Education", TransactionType.EXPENSE, "school", "#3F51B5", isSystemCategory = true),
            Category("cat-clothing", "Clothing", TransactionType.EXPENSE, "checkroom", "#673AB7", isSystemCategory = true),
            Category("cat-travel", "Travel", TransactionType.EXPENSE, "flight", "#03A9F4", isSystemCategory = true),
            Category("cat-vehicle", "Vehicle & Fuel", TransactionType.EXPENSE, "local_gas_station", "#455A64", isSystemCategory = true),
            Category("cat-insurance", "Insurance", TransactionType.EXPENSE, "security", "#5C6BC0", isSystemCategory = true),
            Category("cat-subscriptions", "Subscriptions", TransactionType.EXPENSE, "subscriptions", "#8E24AA", isSystemCategory = true),
            Category("cat-home", "Home Maintenance", TransactionType.EXPENSE, "construction", "#8D6E63", isSystemCategory = true),
            Category("cat-family", "Family & Childcare", TransactionType.EXPENSE, "family_restroom", "#EC407A", isSystemCategory = true),
            Category("cat-pets", "Pets", TransactionType.EXPENSE, "pets", "#7CB342", isSystemCategory = true),
            Category("cat-taxes", "Taxes", TransactionType.EXPENSE, "receipt_long", "#546E7A", isSystemCategory = true),
            Category("cat-giving", "Gifts & Donations", TransactionType.EXPENSE, "volunteer_activism", "#D81B60", isSystemCategory = true),
            Category("cat-debt", "Debt Payments", TransactionType.EXPENSE, "credit_card", "#6D4C41", isSystemCategory = true),
            Category("cat-fees", "Financial & Bank Fees", TransactionType.EXPENSE, "account_balance", "#607D8B", isSystemCategory = true),
            Category("cat-misc-expense", "Other Expense", TransactionType.EXPENSE, "more_horiz", "#9E9E9E", isSystemCategory = true),

            // Income Categories
            Category("cat-salary", "Salary", TransactionType.INCOME, "work", "#4CAF50", isSystemCategory = true),
            Category("cat-business", "Business & Freelance", TransactionType.INCOME, "business_center", "#2196F3", isSystemCategory = true),
            Category("cat-investments", "Investments & Dividends", TransactionType.INCOME, "trending_up", "#009688", isSystemCategory = true),
            Category("cat-interest", "Interest", TransactionType.INCOME, "savings", "#00897B", isSystemCategory = true),
            Category("cat-rental", "Rental Income", TransactionType.INCOME, "home", "#7E57C2", isSystemCategory = true),
            Category("cat-refunds", "Refunds", TransactionType.INCOME, "currency_exchange", "#26A69A", isSystemCategory = true),
            Category("cat-benefits", "Pension & Benefits", TransactionType.INCOME, "elderly", "#5C6BC0", isSystemCategory = true),
            Category("cat-gifts", "Gifts & Grants", TransactionType.INCOME, "card_giftcard", "#E91E63", isSystemCategory = true),
            Category("cat-misc-income", "Other Income", TransactionType.INCOME, "savings", "#FF9800", isSystemCategory = true)
        )
    }
}
