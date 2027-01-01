package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.LedgerFilter
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerMatcherTest {

    private val date = LocalDate.of(2026, 12, 12)
    private val expense = Transaction(
        id = 1,
        type = TransactionType.EXPENSE,
        amountMinor = 12_50,
        accountId = 1,
        categoryId = 3,
        dateEpochDay = date.toEpochDay(),
    )

    /** 100.00 EUR sent from account 1, 16,400 JPY received on account 2. */
    private val transfer = Transaction(
        id = 2,
        type = TransactionType.TRANSFER,
        amountMinor = 100_00,
        accountId = 1,
        targetAccountId = 2,
        targetAmountMinor = 16_400,
        dateEpochDay = date.toEpochDay(),
    )

    private fun LedgerFilter.finds(
        entry: Transaction = expense,
        texts: List<String?> = listOf("Lunch", "Dining", "Card", null),
        currency: String = "EUR",
    ) = LedgerMatcher(this).matches(entry, texts, currency, if (entry.targetAccountId == null) null else "JPY")

    @Test
    fun anEmptyFilter_findsEverything() {
        assertTrue(LedgerFilter().finds())
        assertTrue(LedgerFilter(query = "   ").finds())
        assertTrue(LedgerFilter().finds(transfer))
    }

    @Test
    fun everyWordMustAppear_inAnyOfTheTexts() {
        assertTrue(LedgerFilter(query = "card  lun").finds())
        assertFalse(LedgerFilter(query = "card taxi").finds())
    }

    @Test
    fun text_ignoresCaseAndAccents_inAnyScript() {
        assertTrue(LedgerFilter(query = "cafe").finds(texts = listOf("Café Noir")))
        assertTrue(LedgerFilter(query = "lodz").finds(texts = listOf("Łódź fuel")))
        assertTrue(LedgerFilter(query = "smorrebrod").finds(texts = listOf("SMØRREBRØD")))
        assertTrue(LedgerFilter(query = "ÕUN").finds(texts = listOf("roheline õun")))
        assertTrue(LedgerFilter(query = "ПРОДУКТЫ").finds(texts = listOf("продукты на неделю")))
    }

    @Test
    fun typeAccountAndCategory_narrowTogether() {
        assertTrue(LedgerFilter(types = setOf(TransactionType.EXPENSE, TransactionType.INCOME)).finds())
        assertFalse(LedgerFilter(types = setOf(TransactionType.INCOME)).finds())
        assertTrue(LedgerFilter(categoryIds = setOf(3, 4)).finds())
        assertFalse(LedgerFilter(categoryIds = setOf(3), accountIds = setOf(2)).finds())
        // A transfer has no category, and belongs to both of its accounts.
        assertFalse(LedgerFilter(categoryIds = setOf(3)).finds(transfer))
        assertTrue(LedgerFilter(accountIds = setOf(2)).finds(transfer))
    }

    @Test
    fun dates_includeBothEnds() {
        assertTrue(LedgerFilter(dates = DatePeriod.Custom(date, date)).finds())
        assertTrue(LedgerFilter(dates = DatePeriod.Custom(date.minusDays(3), date)).finds())
        assertFalse(LedgerFilter(dates = DatePeriod.Custom(date.plusDays(1), date.plusDays(2))).finds())
        assertFalse(LedgerFilter(dates = DatePeriod.Custom(date.minusDays(2), date.minusDays(1))).finds())
    }

    @Test
    fun amounts_compareInWholeUnitsOfTheEntrysCurrency() {
        assertTrue(LedgerFilter(minAmount = BigDecimal("12.5"), maxAmount = BigDecimal("12.50")).finds())
        assertFalse(LedgerFilter(minAmount = BigDecimal("12.51")).finds())
        assertFalse(LedgerFilter(maxAmount = BigDecimal("12.49")).finds())
        // 1250 minor units are 1,250 yen, not 12.50.
        assertTrue(LedgerFilter(minAmount = BigDecimal("1250")).finds(currency = "JPY"))
    }

    @Test
    fun aTransferBetweenCurrencies_matchesByEitherAmount() {
        assertTrue(LedgerFilter(maxAmount = BigDecimal("100")).finds(transfer))
        assertTrue(LedgerFilter(minAmount = BigDecimal("16400")).finds(transfer))
        assertFalse(LedgerFilter(minAmount = BigDecimal("101"), maxAmount = BigDecimal("16399")).finds(transfer))
    }

    @Test
    fun bounds_readPlainNumbersOnly() {
        assertEquals(BigDecimal("12.5"), MoneyParser.parseBound(" 12,5 "))
        assertEquals(0, BigDecimal(1000).compareTo(MoneyParser.parseBound("1000")))
        listOf("", "-5", "1,000", "abc", ".", "1e5").forEach { assertNull(it, MoneyParser.parseBound(it)) }
    }
}
