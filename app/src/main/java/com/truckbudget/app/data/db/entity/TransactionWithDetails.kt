package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded

/**
 * A transaction as the feed shows it, joined with the rows it references.
 *
 * [targetAccountName] is `null` unless the transaction is a transfer. [categoryName],
 * [categoryIconKey] and [categoryColorHex] are `null` for a transfer.
 */
data class TransactionWithDetails(
    @Embedded
    val transaction: TransactionEntity,
    @ColumnInfo(name = "account_name")
    val accountName: String,
    @ColumnInfo(name = "target_account_name")
    val targetAccountName: String?,
    @ColumnInfo(name = "category_name")
    val categoryName: String?,
    @ColumnInfo(name = "category_icon_key")
    val categoryIconKey: String?,
    @ColumnInfo(name = "category_color_hex")
    val categoryColorHex: Long?,
)
