package com.truckbudget.app.domain.model

import java.math.BigDecimal

/**
 * What a ledger search asks for. An entry must meet every part that is set; within one set
 * ([types], [accountIds], [categoryIds]) any member will do. An empty part asks for nothing.
 *
 * @property query Words that must all appear in the entry's note, category or account names.
 * @property accountIds Matches the entry's own account and a transfer's receiving account.
 * @property dates Accounting dates, both ends included.
 * @property minAmount Lowest amount in whole currency units, compared in each entry's own
 *   currency; a transfer between currencies matches by what was sent or what was received.
 * @property maxAmount Highest amount, compared the same way.
 */
data class LedgerFilter(
    val query: String = "",
    val types: Set<TransactionType> = emptySet(),
    val accountIds: Set<Long> = emptySet(),
    val categoryIds: Set<Long> = emptySet(),
    val dates: DatePeriod.Custom? = null,
    val minAmount: BigDecimal? = null,
    val maxAmount: BigDecimal? = null,
)
