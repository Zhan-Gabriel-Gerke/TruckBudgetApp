package com.truckbudget.app.data.repo

import com.truckbudget.app.domain.service.CurrencyScale

/** ISO 4217 codes known to the platform, from `Currency.getAvailableCurrencies()`. */
internal object CurrencyCodes {

    /** Whether [code] is exactly an available ISO 4217 code, for example `EUR` (not `eur`). */
    fun isValid(code: String): Boolean = CurrencyScale.isValid(code)
}
