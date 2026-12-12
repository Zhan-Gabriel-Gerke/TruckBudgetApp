package com.truckbudget.app.domain.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the persisted-data contract: these scales must never change for an existing code. */
class CurrencyScaleTest {

    private val scaleZero = listOf(
        "JPY", "KRW", "VND", "CLP", "ISK", "PYG", "UGX", "XAF",
        "XOF", "KMF", "GNF", "RWF", "DJF", "VUV", "XPF", "BIF",
    )
    private val scaleThree = listOf("BHD", "KWD", "OMR", "JOD", "TND", "LYD", "IQD")

    @Test
    fun scaleZeroCurrencies() {
        scaleZero.forEach { assertEquals(it, 0, CurrencyScale.scaleOf(it)) }
    }

    @Test
    fun scaleThreeCurrencies_includingIqd() {
        scaleThree.forEach { assertEquals(it, 3, CurrencyScale.scaleOf(it)) }
        assertEquals(3, CurrencyScale.scaleOf("IQD"))
    }

    @Test
    fun everyOtherSupportedCode_hasScaleTwo() {
        // Including codes where the JDK and ICU disagree.
        listOf("EUR", "USD", "GBP", "RUB", "CHF", "RSD", "LBP").forEach {
            assertEquals(it, 2, CurrencyScale.scaleOf(it))
        }
        val listed = (scaleZero + scaleThree).toSet()
        CurrencyScale.supportedCodes
            .filterNot { it in listed }
            .forEach { assertEquals(it, 2, CurrencyScale.scaleOf(it)) }
    }

    @Test
    fun supportedCodesAreThreeUppercaseLettersAndPinnedInSize() {
        CurrencyScale.supportedCodes.forEach { assertTrue(it, Regex("^[A-Z]{3}$").matches(it)) }
        // Growing this number is fine; shrinking it would orphan stored accounts.
        assertEquals(158, CurrencyScale.supportedCodes.size)
    }

    @Test
    fun unsupportedCodes_areRejected() {
        // Scale-4, funds, metals, test/no-currency and withdrawn codes.
        listOf("CLF", "UYW", "UYI", "XAU", "XXX", "XTS", "HRK", "CUC", "SLL", "ITL", "BYR").forEach { code ->
            assertFalse(code, CurrencyScale.isValid(code))
            assertThrows(IllegalArgumentException::class.java) { CurrencyScale.scaleOf(code) }
        }
    }

    @Test
    fun invalidCodes_areRejected() {
        listOf("eur", "EURO", "", "ABC").forEach { code ->
            assertFalse(code, CurrencyScale.isValid(code))
            assertThrows(IllegalArgumentException::class.java) { CurrencyScale.scaleOf(code) }
        }
        assertTrue(CurrencyScale.isValid("IQD"))
    }
}
