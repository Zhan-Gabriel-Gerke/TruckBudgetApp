package com.truckbudget.app.domain.model

/** How often a repeating entry comes due. Stored and backed up by name. */
enum class RepeatFrequency { WEEKLY, MONTHLY }

/**
 * An entry that repeats. It writes nothing by itself: on [nextEpochDay] it is due, and the
 * person writes it into the ledger or skips it. The entry fields follow [Transaction]'s rules.
 *
 * @property anchorEpochDay The date of the entry the rule was made from. Every due date is
 *   counted from it, so a rule from the 31st returns to the 31st after a shorter month.
 * @property nextEpochDay The oldest due date not yet written in or skipped.
 */
data class RecurringRule(
    val id: Long = 0,
    val type: TransactionType,
    val amountMinor: Long,
    val accountId: Long,
    val targetAccountId: Long? = null,
    val targetAmountMinor: Long? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    val frequency: RepeatFrequency,
    val anchorEpochDay: Long,
    val nextEpochDay: Long,
    val createdAtUtc: Long = 0,
) {
    /** The entry to write for the due date; not saved yet (`id == 0`). */
    fun dueEntry() = Transaction(
        type = type,
        amountMinor = amountMinor,
        accountId = accountId,
        targetAccountId = targetAccountId,
        targetAmountMinor = targetAmountMinor,
        categoryId = categoryId,
        dateEpochDay = nextEpochDay,
        note = note,
    )
}
