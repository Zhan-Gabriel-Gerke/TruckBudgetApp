package com.truckbudget.app.domain.service

/**
 * The currencies the app supports and their number of minor-unit digits: `amount_minor` of an
 * account in that currency counts units of `10^-scale`.
 *
 * **This table is a persisted-data contract.** Stored amounts are interpreted with it, so the
 * scale of a code must never change once released and a code must never be removed; only new
 * codes may be added. It is owned by the app on purpose and never reads the platform's
 * `java.util.Currency` data, because the JDK and Android's ICU disagree for some currencies (for
 * example IQD, RSD and LBP) and that data can change with OS updates.
 *
 * The supported set is the ISO 4217 national currencies with a scale of 0, 2 or 3 that were
 * active, or recently superseded (ANG, BGN, ZWL), when this table was first written. Funds
 * codes, precious metals, `XXX`/`XTS`, scale-4 codes (CLF, UYW) and codes withdrawn earlier
 * (for example HRK, CUC, SLL) are deliberately not supported. A code that ISO withdraws after
 * it was added here stays supported, because stored accounts may use it.
 *
 * - Scale 0: BIF, CLP, DJF, GNF, ISK, JPY, KMF, KRW, PYG, RWF, UGX, VND, VUV, XAF, XOF, XPF.
 * - Scale 3: BHD, IQD, JOD, KWD, LYD, OMR, TND.
 * - Every other supported code: scale 2.
 */
object CurrencyScale {

    private val SCALE_0: Set<String> = setOf(
        "BIF", "CLP", "DJF", "GNF", "ISK", "JPY", "KMF", "KRW",
        "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF", "XPF",
    )

    private val SCALE_3: Set<String> = setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")

    private val SCALE_2: Set<String> = setOf(
        "AED", "AFN", "ALL", "AMD", "ANG", "AOA", "ARS", "AUD", "AWG", "AZN",
        "BAM", "BBD", "BDT", "BGN", "BMD", "BND", "BOB", "BRL", "BSD", "BTN",
        "BWP", "BYN", "BZD", "CAD", "CDF", "CHF", "CNY", "COP", "CRC", "CUP",
        "CVE", "CZK", "DKK", "DOP", "DZD", "EGP", "ERN", "ETB", "EUR", "FJD",
        "FKP", "GBP", "GEL", "GHS", "GIP", "GMD", "GTQ", "GYD", "HKD", "HNL",
        "HTG", "HUF", "IDR", "ILS", "INR", "IRR", "JMD", "KES", "KGS", "KHR",
        "KPW", "KYD", "KZT", "LAK", "LBP", "LKR", "LRD", "LSL", "MAD", "MDL",
        "MGA", "MKD", "MMK", "MNT", "MOP", "MRU", "MUR", "MVR", "MWK", "MXN",
        "MYR", "MZN", "NAD", "NGN", "NIO", "NOK", "NPR", "NZD", "PAB", "PEN",
        "PGK", "PHP", "PKR", "PLN", "QAR", "RON", "RSD", "RUB", "SAR", "SBD",
        "SCR", "SDG", "SEK", "SGD", "SHP", "SLE", "SOS", "SRD", "SSP", "STN",
        "SVC", "SYP", "SZL", "THB", "TJS", "TMT", "TOP", "TRY", "TTD", "TWD",
        "TZS", "UAH", "USD", "UYU", "UZS", "VED", "VES", "WST", "XCD", "XCG", "YER",
        "ZAR", "ZMW", "ZWG", "ZWL",
    )

    /** Every supported code, for pickers. */
    val supportedCodes: Set<String> = SCALE_0 + SCALE_2 + SCALE_3

    /** Whether [code] is exactly a supported ISO 4217 code, for example `EUR` (not `eur`). */
    fun isValid(code: String): Boolean = code in supportedCodes

    /**
     * The scale of [code]: 0, 2 or 3 as listed in the class documentation.
     *
     * @throws IllegalArgumentException If [code] is not a supported code.
     */
    fun scaleOf(code: String): Int = when (code) {
        in SCALE_0 -> 0
        in SCALE_3 -> 3
        in SCALE_2 -> 2
        else -> throw IllegalArgumentException("Unsupported ISO 4217 currency code: $code")
    }
}
