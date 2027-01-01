package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.LedgerFilter
import com.truckbudget.app.domain.model.Transaction
import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale

/**
 * Decides which entries a [LedgerFilter] keeps. Prepared once per filter, then asked per entry.
 *
 * Text is compared without case or accents in any script ("cafe" finds "Café", "lodz"
 * finds "Łódź"), which SQLite's `LIKE` cannot do: it ignores case for ASCII letters only.
 */
class LedgerMatcher(private val filter: LedgerFilter) {

    private val words = fold(filter.query).split(WHITESPACE).filter { it.isNotEmpty() }

    /**
     * @param texts The names and note shown for [entry]; `null` and blank ones are skipped.
     * @param currencyCode The currency of the entry's own account.
     * @param targetCurrencyCode The currency of a transfer's receiving account, else `null`.
     */
    fun matches(
        entry: Transaction,
        texts: List<String?>,
        currencyCode: String,
        targetCurrencyCode: String?,
    ): Boolean {
        if (filter.types.isNotEmpty() && entry.type !in filter.types) return false
        if (filter.accountIds.isNotEmpty() &&
            entry.accountId !in filter.accountIds && entry.targetAccountId !in filter.accountIds
        ) {
            return false
        }
        if (filter.categoryIds.isNotEmpty() && entry.categoryId !in filter.categoryIds) return false
        filter.dates?.let { dates ->
            if (entry.dateEpochDay !in dates.start.toEpochDay()..dates.end.toEpochDay()) return false
        }
        return amountMatches(entry, currencyCode, targetCurrencyCode) && textMatches(texts)
    }

    private fun amountMatches(entry: Transaction, currencyCode: String, targetCurrencyCode: String?): Boolean {
        if (filter.minAmount == null && filter.maxAmount == null) return true
        if (inRange(entry.amountMinor, currencyCode)) return true
        val received = entry.targetAmountMinor ?: return false
        return targetCurrencyCode != null && inRange(received, targetCurrencyCode)
    }

    private fun inRange(minor: Long, currencyCode: String): Boolean {
        val amount = BigDecimal.valueOf(minor, CurrencyScale.scaleOf(currencyCode))
        return (filter.minAmount == null || amount >= filter.minAmount) &&
            (filter.maxAmount == null || amount <= filter.maxAmount)
    }

    private fun textMatches(texts: List<String?>): Boolean {
        if (words.isEmpty()) return true
        val folded = texts.mapNotNull { text -> text?.takeIf { it.isNotBlank() }?.let(::fold) }
        return words.all { word -> folded.any { word in it } }
    }

    private companion object {
        val WHITESPACE = Regex("""\s+""")
        val ACCENTS = Regex("""\p{Mn}+""")

        /** Letters that Unicode does not take apart into a plain letter and an accent. */
        val PLAIN_LETTERS = mapOf(
            'ł' to "l", 'ø' to "o", 'đ' to "d", 'ð' to "d", 'ħ' to "h", 'ı' to "i",
            'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'þ' to "th",
        )

        /** Lower case without accents. Plain ASCII, the usual case, skips the slow part. */
        fun fold(text: String): String {
            val lower = text.lowercase(Locale.ROOT)
            if (lower.all { it.code < 128 }) return lower
            val bare = ACCENTS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
            return buildString(bare.length) { bare.forEach { append(PLAIN_LETTERS[it] ?: it) } }
        }
    }
}
