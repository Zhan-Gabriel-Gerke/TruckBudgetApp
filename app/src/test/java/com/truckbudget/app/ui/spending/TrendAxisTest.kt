package com.truckbudget.app.ui.spending

import org.junit.Assert.assertEquals
import org.junit.Test

class TrendAxisTest {

    @Test
    fun axisStep_isARoundStepOfAtLeastOneMajorUnit() {
        assertEquals(100L, axisStepMinor(0L, "EUR"))
        assertEquals(1_000_00L, axisStepMinor(2_700_00L, "EUR"))
        assertEquals(50_000_000_000L, axisStepMinor(98_765_432_100L, "JPY"))
    }

    @Test
    fun topOfAxis_isTheFirstStepAtOrAboveTheTallestColumn() {
        assertEquals(100L, topOfAxisMinor(0L, 100L))
        assertEquals(300L, topOfAxisMinor(300L, 100L))
        assertEquals(300L, topOfAxisMinor(201L, 100L))
    }

    @Test
    fun topOfAxis_nearLongMax_clampsInsteadOfWrapping() {
        val step = axisStepMinor(Long.MAX_VALUE, "JPY")
        assertEquals(Long.MAX_VALUE, topOfAxisMinor(Long.MAX_VALUE, step))
        assertEquals(Long.MAX_VALUE, topOfAxisMinor(Long.MAX_VALUE - 1, 1_000_000_000_000_000_000L))
    }
}
