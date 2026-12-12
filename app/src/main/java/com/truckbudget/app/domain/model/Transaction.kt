package com.truckbudget.app.domain.model

/**
 * One ledger entry.
 *
 * @property id 0 while the transaction is not saved yet; never stored.
 * @property amountMinor Strictly greater than 0; the sign comes from [type].
 * @property accountId Source account, or the credited account for [TransactionType.INCOME].
 * @property targetAccountId Required for [TransactionType.TRANSFER] only, `null` otherwise.
 * @property targetAmountMinor Credited amount of a transfer; `null` when it equals [amountMinor].
 * @property categoryId Required for income and expense, `null` for a transfer.
 * @property dateEpochDay Accounting date as `LocalDate.toEpochDay()`.
 * @property note Optional user comment.
 * @property createdAtUtc Unix timestamp in milliseconds; 0 until stamped by the repository.
 */
data class Transaction(
    val id: Long = 0,
    val type: TransactionType,
    val amountMinor: Long,
    val accountId: Long,
    val targetAccountId: Long? = null,
    val targetAmountMinor: Long? = null,
    val categoryId: Long? = null,
    val dateEpochDay: Long,
    val note: String? = null,
    val createdAtUtc: Long = 0,
)
