package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo

/**
 * One row of [com.truckbudget.app.data.db.dao.TransactionDao.observeDailyExpensesByCategory]:
 * what was spent on one category on one day, in one currency, with the category's budget for a
 * month when one was asked for.
 */
data class DailyCategoryExpense(
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    @ColumnInfo(name = "category_name")
    val categoryName: String,
    @ColumnInfo(name = "icon_key")
    val iconKey: String,
    @ColumnInfo(name = "category_archived")
    val isCategoryArchived: Boolean,
    @ColumnInfo(name = "epoch_day")
    val epochDay: Long,
    @ColumnInfo(name = "total_minor")
    val totalMinor: Long,
    @ColumnInfo(name = "entry_count")
    val entryCount: Int,
    @ColumnInfo(name = "limit_minor")
    val limitMinor: Long?,
)
