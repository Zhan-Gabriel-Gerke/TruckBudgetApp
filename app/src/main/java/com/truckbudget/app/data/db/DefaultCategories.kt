package com.truckbudget.app.data.db

import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.domain.model.CategoryType

/**
 * The categories a new database starts with. Their ids are fixed so that a backup can refer to
 * them: expense categories use ids 1 to 14 and income categories ids 15 to 20.
 *
 * The names are stored data, not text built by the app; the UI may localise them by [CategoryEntity.iconKey].
 */
object DefaultCategories {

    val all: List<CategoryEntity> = listOf(
        expense(1, "Groceries", "ic_groceries", 0xFF4CAF50),
        expense(2, "Dining", "ic_dining", 0xFFFF9800),
        expense(3, "Transport", "ic_transport", 0xFF2196F3),
        expense(4, "Housing", "ic_housing", 0xFF795548),
        expense(5, "Utility bills", "ic_utilities", 0xFF607D8B),
        expense(6, "Health", "ic_health", 0xFFF44336),
        expense(7, "Entertainment", "ic_entertainment", 0xFF9C27B0),
        expense(8, "Shopping", "ic_shopping", 0xFFE91E63),
        expense(9, "Travel", "ic_travel", 0xFF00BCD4),
        expense(10, "Education", "ic_education", 0xFF3F51B5),
        expense(11, "Fees", "ic_fees", 0xFF9E9E9E),
        expense(12, "Gifts", "ic_gifts", 0xFFFF5722),
        expense(13, "Subscriptions", "ic_subscriptions", 0xFF673AB7),
        expense(14, "Other expense", "ic_other_expense", 0xFF757575),
        income(15, "Salary", "ic_salary", 0xFF2E7D32),
        income(16, "Freelance", "ic_freelance", 0xFF009688),
        income(17, "Bonus", "ic_bonus", 0xFFFFC107),
        income(18, "Refunds", "ic_refunds", 0xFF03A9F4),
        income(19, "Investments", "ic_investments", 0xFF8BC34A),
        income(20, "Other income", "ic_other_income", 0xFF616161),
    )

    private fun expense(id: Long, name: String, iconKey: String, colorHex: Long) =
        CategoryEntity(id, name, CategoryType.EXPENSE, iconKey, colorHex, isArchived = false)

    private fun income(id: Long, name: String, iconKey: String, colorHex: Long) =
        CategoryEntity(id, name, CategoryType.INCOME, iconKey, colorHex, isArchived = false)
}
