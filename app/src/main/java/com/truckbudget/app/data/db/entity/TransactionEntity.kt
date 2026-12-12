package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.truckbudget.app.domain.model.TransactionType

/** One entry of the unified ledger. */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["target_account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(
            value = ["date_epoch_day", "created_at_utc"],
            orders = [Index.Order.DESC, Index.Order.DESC],
        ),
        Index(value = ["account_id"]),
        Index(value = ["target_account_id"]),
        Index(value = ["category_id", "date_epoch_day"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: TransactionType,
    /** Strictly greater than 0; the sign comes from [type]. */
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    /** Source account, or the credited account for [TransactionType.INCOME]. */
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    /** Required for [TransactionType.TRANSFER] only, `null` otherwise. */
    @ColumnInfo(name = "target_account_id")
    val targetAccountId: Long?,
    /** Credited amount of a transfer; `null` when it equals [amountMinor]. */
    @ColumnInfo(name = "target_amount_minor")
    val targetAmountMinor: Long?,
    /** Required for income and expense, strictly `null` for a transfer. */
    @ColumnInfo(name = "category_id")
    val categoryId: Long?,
    /** Accounting date as `LocalDate.toEpochDay()`. */
    @ColumnInfo(name = "date_epoch_day")
    val dateEpochDay: Long,
    val note: String?,
    /** UTC timestamp in milliseconds, used only to order transactions within one day. */
    @ColumnInfo(name = "created_at_utc")
    val createdAtUtc: Long,
)
