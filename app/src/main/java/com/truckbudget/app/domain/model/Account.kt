package com.truckbudget.app.domain.model

/**
 * A user account. Its balance is never stored: it is computed from [initialBalanceMinor]
 * plus the account's transactions.
 *
 * @property id 0 while the account is not saved yet; never stored.
 * @property initialBalanceMinor Starting balance in minor units; may be negative.
 * @property isArchived Soft-delete flag; accounts are never hard-deleted.
 * @property createdAtUtc Unix timestamp in milliseconds; 0 until stamped by the repository.
 */
data class Account(
    val id: Long = 0,
    val name: String,
    val type: AccountType,
    /** ISO 4217 code, for example `EUR`. */
    val currencyCode: String,
    val initialBalanceMinor: Long = 0,
    val isArchived: Boolean = false,
    val createdAtUtc: Long = 0,
)
