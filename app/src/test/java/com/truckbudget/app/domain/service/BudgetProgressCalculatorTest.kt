package com.truckbudget.app.domain.service

import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetProgressCalculatorTest {

    @Test
    fun nothingSpent_leavesTheWholeLimit() {
        assertEquals(
            BudgetProgress(spentMinor = 0, limitMinor = 100_00, remainingMinor = 100_00, isOverBudget = false),
            BudgetProgressCalculator.calculate(spentMinor = 0, limitMinor = 100_00),
        )
    }

    @Test
    fun underTheLimit_isNotOverBudget() {
        assertEquals(
            BudgetProgress(spentMinor = 40_01, limitMinor = 100_00, remainingMinor = 59_99, isOverBudget = false),
            BudgetProgressCalculator.calculate(spentMinor = 40_01, limitMinor = 100_00),
        )
    }

    @Test
    fun exactlyTheLimit_isNotOverBudget() {
        assertEquals(
            BudgetProgress(spentMinor = 100_00, limitMinor = 100_00, remainingMinor = 0, isOverBudget = false),
            BudgetProgressCalculator.calculate(spentMinor = 100_00, limitMinor = 100_00),
        )
    }

    @Test
    fun oneMinorUnitOver_isOverBudgetWithNegativeRemaining() {
        assertEquals(
            BudgetProgress(spentMinor = 100_01, limitMinor = 100_00, remainingMinor = -1, isOverBudget = true),
            BudgetProgressCalculator.calculate(spentMinor = 100_01, limitMinor = 100_00),
        )
    }

    @Test
    fun negativeSpent_countsAsNothingSpent() {
        assertEquals(
            BudgetProgress(spentMinor = 0, limitMinor = 50, remainingMinor = 50, isOverBudget = false),
            BudgetProgressCalculator.calculate(spentMinor = -500, limitMinor = 50),
        )
    }
}
