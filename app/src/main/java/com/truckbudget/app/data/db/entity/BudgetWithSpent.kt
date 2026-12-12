package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded

/**
 * A monthly budget together with the amount already spent against it: the sum of `EXPENSE`
 * transactions in the budget's category, on accounts in the budget's currency, within the month.
 */
data class BudgetWithSpent(
    @Embedded
    val budget: MonthlyBudgetEntity,
    @ColumnInfo(name = "spent_minor")
    val spentMinor: Long,
)
