package com.truckbudget.app.data.repo

import com.truckbudget.app.domain.service.CurrencyScale

/** Supported ISO 4217 codes; delegates to the app-owned [com.truckbudget.app.domain.service.CurrencyScale] table. */
internal object CurrencyCodes {

    /** Whether [code] is exactly an available ISO 4217 code, for example `EUR` (not `eur`). */
    fun isValid(code: String): Boolean = CurrencyScale.isValid(code)
}
