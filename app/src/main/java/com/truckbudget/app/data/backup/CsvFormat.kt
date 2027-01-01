package com.truckbudget.app.data.backup

import com.truckbudget.app.data.db.entity.LedgerExportRow
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.CurrencyScale
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

/**
 * The spreadsheet form of the ledger: RFC 4180 rows, one heading row, one row per entry.
 * Amounts are always positive, as stored; the Type column gives the direction. This is for
 * reading only; the JSON backup is the one the app can restore.
 *
 * Where the locale writes a decimal comma, spreadsheets expect `;` between cells and would read
 * `12.50` as a date, so both follow the locale. Switzerland and Liechtenstein write a decimal
 * point but still separate cells with `;`. Digits are plain and never grouped.
 */
internal class CsvFormat(locale: Locale) {

    private val decimalComma = DecimalFormatSymbols.getInstance(locale).decimalSeparator == ','
    private val delimiter = if (decimalComma || locale.country in SEMICOLON_COUNTRIES) ';' else ','

    /** [rows] as the whole file, led by a byte order mark so that spreadsheets read it as UTF-8. */
    fun write(rows: List<LedgerExportRow>, out: Appendable) {
        out.append(BYTE_ORDER_MARK)
        writeRow(HEADINGS, out)
        rows.forEach { writeRow(cells(it), out) }
    }

    private fun cells(row: LedgerExportRow): List<String> {
        val entry = row.entry.transaction
        val targetCurrency = row.targetCurrency
        return listOf(
            LocalDate.ofEpochDay(entry.dateEpochDay).toString(),
            when (entry.type) {
                TransactionType.INCOME -> "Income"
                TransactionType.EXPENSE -> "Expense"
                TransactionType.TRANSFER -> "Transfer"
            },
            text(row.entry.categoryName),
            text(row.entry.accountName),
            amount(entry.amountMinor, row.accountCurrency),
            row.accountCurrency,
            text(row.entry.targetAccountName),
            targetCurrency?.let { amount(entry.targetAmountMinor ?: entry.amountMinor, it) }.orEmpty(),
            targetCurrency.orEmpty(),
            text(entry.note),
        )
    }

    private fun amount(minor: Long, currencyCode: String): String {
        val plain = BigDecimal.valueOf(minor, CurrencyScale.scaleOf(currencyCode)).toPlainString()
        return if (decimalComma) plain.replace('.', ',') else plain
    }

    /**
     * What a person wrote, made safe to open: a spreadsheet would run a cell that starts like a
     * formula, so such text gets a leading apostrophe, which marks it as text.
     */
    private fun text(value: String?): String {
        val text = value.orEmpty()
        return if (text.isNotEmpty() && text.first() in FORMULA_STARTS) "'$text" else text
    }

    private fun writeRow(cells: List<String>, out: Appendable) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) out.append(delimiter)
            if (cell.any { it == delimiter || it == '"' || it == '\n' || it == '\r' }) {
                out.append('"').append(cell.replace("\"", "\"\"")).append('"')
            } else {
                out.append(cell)
            }
        }
        out.append("\r\n")
    }

    companion object {
        const val BYTE_ORDER_MARK = '\uFEFF'

        val HEADINGS = listOf(
            "Date", "Type", "Category", "Account", "Amount", "Currency",
            "To account", "Amount received", "Currency received", "Note",
        )

        private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r', '\n')

        private val SEMICOLON_COUNTRIES = setOf("CH", "LI")
    }
}
