package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo

/** The amount spent on one expense category, in one currency, within a date range. */
data class CategorySpent(
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    @ColumnInfo(name = "spent_minor")
    val spentMinor: Long,
)
