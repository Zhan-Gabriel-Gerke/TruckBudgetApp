package com.truckbudget.app.data.repo

import java.util.Currency

/** ISO 4217 codes known to the platform, from `Currency.getAvailableCurrencies()`. */
internal object CurrencyCodes {

    private val available: Set<String> by lazy {
        Currency.getAvailableCurrencies().mapTo(HashSet()) { it.currencyCode }
    }

    /** Whether [code] is exactly an available ISO 4217 code, for example `EUR` (not `eur`). */
    fun isValid(code: String): Boolean = code in available
}
