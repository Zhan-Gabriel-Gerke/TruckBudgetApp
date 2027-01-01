package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.TransactionType

/** One repeating entry. The entry columns mean what they do in [TransactionEntity]. */
@Entity(
    tableName = "recurring_rules",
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
        Index(value = ["account_id"]),
        Index(value = ["target_account_id"]),
        Index(value = ["category_id"]),
    ],
)
data class RecurringRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: TransactionType,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "target_account_id")
    val targetAccountId: Long?,
    @ColumnInfo(name = "target_amount_minor")
    val targetAmountMinor: Long?,
    @ColumnInfo(name = "category_id")
    val categoryId: Long?,
    val note: String?,
    val frequency: RepeatFrequency,
    /** The date every due date is counted from, as `LocalDate.toEpochDay()`. */
    @ColumnInfo(name = "anchor_epoch_day")
    val anchorEpochDay: Long,
    /** The oldest due date not yet written in or skipped. */
    @ColumnInfo(name = "next_epoch_day")
    val nextEpochDay: Long,
    @ColumnInfo(name = "created_at_utc")
    val createdAtUtc: Long,
)

/** A repeating entry with the names the ledger shows. */
data class RecurringRuleWithDetails(
    @Embedded
    val rule: RecurringRuleEntity,
    @ColumnInfo(name = "account_name")
    val accountName: String,
    @ColumnInfo(name = "target_account_name")
    val targetAccountName: String?,
    @ColumnInfo(name = "category_name")
    val categoryName: String?,
    @ColumnInfo(name = "category_icon_key")
    val categoryIconKey: String?,
)
