package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded

/** An account together with its balance, which is computed live from its transactions. */
data class AccountWithBalance(
    @Embedded
    val account: AccountEntity,
    @ColumnInfo(name = "current_balance_minor")
    val currentBalanceMinor: Long,
)
