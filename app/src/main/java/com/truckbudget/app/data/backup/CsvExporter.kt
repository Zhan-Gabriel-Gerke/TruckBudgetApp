package com.truckbudget.app.data.backup

import android.content.ContentResolver
import android.net.Uri
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.di.IoDispatcher
import com.truckbudget.app.domain.model.DatePeriod
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Writes one period of the ledger in one currency as a CSV file; see [CsvFormat]. */
@Singleton
class CsvExporter @Inject constructor(
    private val transactionRepository: TransactionRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /**
     * Writes every entry with money in [currencyCode] dated in [period], oldest first: income,
     * expenses and transfers, archived accounts and categories included. [out] is flushed but
     * not closed; the caller owns it.
     *
     * @return The number of entries written.
     * @throws IOException If writing to [out] fails.
     */
    suspend fun export(period: DatePeriod, currencyCode: String, locale: Locale, out: OutputStream): Int =
        withContext(ioDispatcher) {
            val rows = transactionRepository.entriesForExport(currencyCode, period.startEpochDay, period.endEpochDay)
            val writer = out.writer().buffered()
            CsvFormat(locale).write(rows, writer)
            writer.flush()
            rows.size
        }

    /**
     * [export] into the document at [uri], replacing what it held. The rows are read and
     * written out in memory first, so a failed read leaves the document as it was.
     *
     * @throws IOException If the document cannot be opened or written.
     */
    suspend fun export(
        period: DatePeriod,
        currencyCode: String,
        locale: Locale,
        contentResolver: ContentResolver,
        uri: Uri,
    ): Int = withContext(ioDispatcher) {
        val file = ByteArrayOutputStream()
        val count = export(period, currencyCode, locale, file)
        contentResolver.openDocumentForWriting(uri).use { file.writeTo(it) }
        count
    }

    /** A file name to suggest to `CreateDocument`, such as `truckbudget-2026-12-EUR.csv`. */
    fun suggestedFileName(period: DatePeriod, currencyCode: String): String {
        val dates = when (period) {
            is DatePeriod.Day -> period.date.toString()
            is DatePeriod.Month -> period.month.toString()
            is DatePeriod.Year -> period.year.toString()
            DatePeriod.AllTime -> "all"
            is DatePeriod.Week, is DatePeriod.Custom -> "${period.start}_${period.end}"
        }
        return "truckbudget-$dates-$currencyCode.csv"
    }
}
