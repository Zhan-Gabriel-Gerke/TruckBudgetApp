package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo

/** What was spent on one expense category, in one currency, within a date range. */
data class CategoryExpense(
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    @ColumnInfo(name = "category_name")
    val categoryName: String,
    @ColumnInfo(name = "icon_key")
    val iconKey: String,
    @ColumnInfo(name = "color_hex")
    val colorHex: Long,
    @ColumnInfo(name = "total_minor")
    val totalMinor: Long,
)
