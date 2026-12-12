package com.truckbudget.app.domain.model

/** The unified ledger entry kinds. The type, not a sign, decides the direction of the money. */
enum class TransactionType {
    INCOME,
    EXPENSE,
    TRANSFER,
}
