package com.truckbudget.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CsvExporterTest {

    private lateinit var db: AppDatabase
    private lateinit var transactions: TransactionRepository
    private lateinit var exporter: CsvExporter
    private var eur = 0L
    private var usd = 0L
    private var jpy = 0L

    private val december = DatePeriod.Month(YearMonth.of(2026, 12))

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        val accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        exporter = CsvExporter(transactions, Dispatchers.IO)
        eur = accounts.insert(account("Card", "EUR"))
        usd = accounts.insert(account("Dollars", "USD"))
        jpy = accounts.insert(account("Yen", "JPY"))
    }

    @After
    fun tearDown() = db.close()

    private suspend fun add(
        type: TransactionType,
        amount: Long,
        account: Long,
        date: Long,
        category: Long? = null,
        target: Long? = null,
        received: Long? = null,
        note: String? = null,
    ) = transactions.insert(
        Transaction(
            type = type,
            amountMinor = amount,
            accountId = account,
            categoryId = category,
            targetAccountId = target,
            targetAmountMinor = received,
            dateEpochDay = date,
            note = note,
        ),
    )

    private suspend fun export(period: DatePeriod, currency: String, locale: Locale = Locale.UK): List<String> {
        val out = ByteArrayOutputStream()
        val count = exporter.export(period, currency, locale, out)
        val text = out.toByteArray().decodeToString()
        assertTrue("byte order mark", text.startsWith("\uFEFF"))
        assertTrue("last row ends", text.endsWith("\r\n"))
        val rows = text.removePrefix("\uFEFF").removeSuffix("\r\n").split("\r\n")
        assertEquals(count, rows.size - 1)
        return rows
    }

    @Test
    fun writesEveryKindOfEntry_inTheCurrencyAndPeriod_oldestFirst() = runTest {
        add(TransactionType.EXPENSE, 12_50, eur, day(2026, 12, 31), category = 1, note = "Market")
        add(TransactionType.INCOME, 2_450_00, eur, day(2026, 12, 1), category = 15)
        // A transfer counts for both of its currencies.
        add(TransactionType.TRANSFER, 10_00, usd, day(2026, 12, 5), target = eur, received = 9_20)
        // Outside: another month, another currency.
        add(TransactionType.EXPENSE, 1_00, eur, day(2026, 11, 30), category = 1)
        add(TransactionType.EXPENSE, 1_00, usd, day(2026, 12, 2), category = 1)

        assertEquals(
            listOf(
                "Date,Type,Category,Account,Amount,Currency,To account,Amount received,Currency received,Note",
                "2026-12-01,Income,Salary,Card,2450.00,EUR,,,,",
                "2026-12-05,Transfer,,Dollars,10.00,USD,Card,9.20,EUR,",
                "2026-12-31,Expense,Groceries,Card,12.50,EUR,,,,Market",
            ),
            export(december, "EUR"),
        )
    }

    @Test
    fun amountsFollowTheCurrencysDecimals_andAllTimeIsOpen() = runTest {
        add(TransactionType.EXPENSE, 4_800, jpy, day(1995, 5, 5), category = 1)
        add(TransactionType.EXPENSE, Long.MAX_VALUE, jpy, day(2080, 1, 1), category = 1)

        val rows = export(DatePeriod.AllTime, "JPY")

        assertEquals("1995-05-05,Expense,Groceries,Yen,4800,JPY,,,,", rows[1])
        assertEquals("2080-01-01,Expense,Groceries,Yen,9223372036854775807,JPY,,,,", rows[2])
    }

    @Test
    fun aDecimalCommaLocale_getsSemicolonsAndCommas() = runTest {
        add(TransactionType.EXPENSE, 12_50, eur, day(2026, 12, 1), category = 1, note = "a, b; c")

        assertEquals(
            "2026-12-01;Expense;Groceries;Card;12,50;EUR;;;;\"a, b; c\"",
            export(december, "EUR", Locale.forLanguageTag("et-EE"))[1],
        )
    }

    @Test
    fun switzerland_hasADecimalPoint_butSemicolonsBetweenCells() = runTest {
        add(TransactionType.EXPENSE, 12_50, eur, day(2026, 12, 1), category = 1)

        assertEquals(
            "2026-12-01;Expense;Groceries;Card;12.50;EUR;;;;",
            export(december, "EUR", Locale.forLanguageTag("de-CH"))[1],
        )
    }

    @Test
    fun aFailedRead_leavesTheChosenDocumentAsItWas() = runTest {
        val file = File.createTempFile("export", ".csv").apply { writeText("last month") }
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        db.close()

        val result = runCatching { exporter.export(december, "EUR", Locale.UK, resolver, Uri.fromFile(file)) }

        assertTrue(result.isFailure)
        assertEquals("last month", file.readText())
        file.delete()
    }

    @Test
    fun textIsQuoted_andNeverRunsAsAFormula() = runTest {
        add(TransactionType.EXPENSE, 1_00, eur, day(2026, 12, 1), category = 1, note = "say \"hi\", twice")
        add(TransactionType.EXPENSE, 1_00, eur, day(2026, 12, 2), category = 1, note = "=HYPERLINK(A1)")
        add(TransactionType.EXPENSE, 1_00, eur, day(2026, 12, 3), category = 1, note = "two\nlines ✓")
        add(TransactionType.EXPENSE, 1_00, eur, day(2026, 12, 4), category = 1, note = "\n=A1")

        val rows = export(december, "EUR")

        assertEquals("2026-12-01,Expense,Groceries,Card,1.00,EUR,,,,\"say \"\"hi\"\", twice\"", rows[1])
        assertEquals("2026-12-02,Expense,Groceries,Card,1.00,EUR,,,,'=HYPERLINK(A1)", rows[2])
        assertEquals("2026-12-03,Expense,Groceries,Card,1.00,EUR,,,,\"two\nlines ✓\"", rows[3])
        assertEquals("2026-12-04,Expense,Groceries,Card,1.00,EUR,,,,\"'\n=A1\"", rows[4])
    }

    @Test
    fun anEmptyPeriod_isOnlyTheHeadings() = runTest {
        assertEquals(1, export(december, "EUR").size)
    }

    @Test
    fun fileNames_sayThePeriodAndCurrency() {
        val first = LocalDate.of(2026, 12, 7)
        assertEquals("truckbudget-2026-12-EUR.csv", exporter.suggestedFileName(december, "EUR"))
        assertEquals("truckbudget-2026-USD.csv", exporter.suggestedFileName(DatePeriod.Year(2026), "USD"))
        assertEquals("truckbudget-all-EUR.csv", exporter.suggestedFileName(DatePeriod.AllTime, "EUR"))
        assertEquals("truckbudget-2026-12-07-EUR.csv", exporter.suggestedFileName(DatePeriod.Day(first), "EUR"))
        assertEquals(
            "truckbudget-2026-12-07_2026-12-13-EUR.csv",
            exporter.suggestedFileName(DatePeriod.Week(first), "EUR"),
        )
    }
}
