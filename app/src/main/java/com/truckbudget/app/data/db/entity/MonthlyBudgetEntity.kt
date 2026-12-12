package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A monthly spending limit for one expense category. */
@Entity(
    tableName = "monthly_budgets",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["category_id", "year_month", "currency_code"],
            unique = true,
        ),
    ],
)
data class MonthlyBudgetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Must reference an `EXPENSE` category. */
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    /** Month in the form `YYYY-MM`, for example `2026-12`. */
    @ColumnInfo(name = "year_month")
    val yearMonth: String,
    @ColumnInfo(name = "currency_code")
    val currencyCode: String,
    /** Strictly greater than 0. */
    @ColumnInfo(name = "limit_minor")
    val limitMinor: Long,
)
