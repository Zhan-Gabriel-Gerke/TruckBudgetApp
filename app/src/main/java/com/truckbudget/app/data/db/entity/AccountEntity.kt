package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.truckbudget.app.domain.model.AccountType

/**
 * A user account. The table holds no balance column: balances are computed from transactions.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val type: AccountType,
    @ColumnInfo(name = "currency_code")
    val currencyCode: String,
    @ColumnInfo(name = "initial_balance_minor")
    val initialBalanceMinor: Long,
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
    /** Unix timestamp in milliseconds. */
    @ColumnInfo(name = "created_at_utc")
    val createdAtUtc: Long = 0,
)
