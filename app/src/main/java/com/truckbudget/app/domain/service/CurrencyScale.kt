package com.truckbudget.app.domain.service

import java.util.Currency

/**
 * The app's own number of minor-unit digits per currency: `amount_minor` of an account in that
 * currency counts units of `10^-scale`.
 *
 * **This table is a persisted-data contract.** Stored amounts are interpreted with it, so the
 * scale of a code must never change once released; only new codes may be added. It is fixed
 * here on purpose instead of reading `Currency.defaultFractionDigits`, because the JDK and ICU
 * disagree for some currencies (for example IQD, RSD and LBP) and that data can change with OS
 * updates.
 *
 * - Scale 0: JPY, KRW, VND, CLP, ISK, PYG, UGX, XAF, XOF, KMF, GNF, RWF, DJF, VUV, XPF, BIF.
 * - Scale 3: BHD, KWD, OMR, JOD, TND, LYD, IQD.
 * - Every other valid ISO 4217 code: scale 2.
 */
object CurrencyScale {

    private val SCALE_0: Set<String> = setOf(
        "JPY", "KRW", "VND", "CLP", "ISK", "PYG", "UGX", "XAF",
        "XOF", "KMF", "GNF", "RWF", "DJF", "VUV", "XPF", "BIF",
    )

    private val SCALE_3: Set<String> = setOf("BHD", "KWD", "OMR", "JOD", "TND", "LYD", "IQD")

    private const val DEFAULT_SCALE = 2

    private val available: Set<String> by lazy {
        Currency.getAvailableCurrencies().mapTo(HashSet()) { it.currencyCode }
    }

    /** Whether [code] is exactly an available ISO 4217 code, for example `EUR` (not `eur`). */
    fun isValid(code: String): Boolean = code in available

    /**
     * The scale of [code]: 0, 2 or 3 as listed in the class documentation.
     *
     * @throws IllegalArgumentException If [code] is not a valid ISO 4217 code.
     */
    fun scaleOf(code: String): Int {
        require(isValid(code)) { "Unknown ISO 4217 currency code: $code" }
        return when (code) {
            in SCALE_0 -> 0
            in SCALE_3 -> 3
            else -> DEFAULT_SCALE
        }
    }
}
