package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded

/** A ledger entry with the currencies its amounts are in, for a readable export. */
data class LedgerExportRow(
    @Embedded
    val entry: TransactionWithDetails,
    @ColumnInfo(name = "account_currency")
    val accountCurrency: String,
    /** `null` unless the entry is a transfer. */
    @ColumnInfo(name = "target_currency")
    val targetCurrency: String?,
)
