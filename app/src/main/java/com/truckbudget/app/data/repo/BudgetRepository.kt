package com.truckbudget.app.data.repo

import androidx.room.withTransaction
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.entity.BudgetWithSpent
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.MonthlyBudget
import java.time.YearMonth
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** Monthly spending limits per expense category. */
@Singleton
class BudgetRepository @Inject constructor(
    private val database: AppDatabase,
) {
    private val budgetDao = database.monthlyBudgetDao()
    private val categoryDao = database.categoryDao()

    /**
     * Budgets of [yearMonth] (`YYYY-MM`), each with the amount spent in that month: `EXPENSE`
     * transactions in the budget's category on accounts in the budget's currency.
     *
     * @throws IllegalArgumentException If [yearMonth] is not a valid `YYYY-MM` month.
     */
    fun observeForMonth(yearMonth: String): Flow<List<BudgetWithSpent>> {
        val month = parseYearMonth(yearMonth)
        return budgetDao.observeWithSpent(
            yearMonth = yearMonth,
            startEpochDay = month.atDay(1).toEpochDay(),
            endEpochDay = month.atEndOfMonth().toEpochDay(),
        )
    }

    /**
     * Inserts or updates [budget]. A budget with id 0 whose category, month and currency already
     * have a budget replaces that budget's limit instead of adding a second row.
     *
     * @return The id of the stored budget.
     * @throws IllegalArgumentException If the limit is not positive, the category is missing or
     *   not an expense category, the currency is not ISO 4217, or the month is not a valid
     *   `YYYY-MM` month.
     */
    suspend fun upsert(budget: MonthlyBudget): Long = database.withTransaction {
        require(budget.limitMinor > 0) { "Budget limit must be greater than 0" }
        parseYearMonth(budget.yearMonth)
        require(CurrencyCodes.isValid(budget.currencyCode)) {
            "Unknown ISO 4217 currency code: ${budget.currencyCode}"
        }
        val category = categoryDao.getById(budget.categoryId)
        require(category != null && category.type == CategoryType.EXPENSE) {
            "Budget category ${budget.categoryId} is not an existing expense category"
        }
        val id = if (budget.id != 0L) {
            budget.id
        } else {
            budgetDao.getByKey(budget.categoryId, budget.yearMonth, budget.currencyCode)?.id ?: 0L
        }
        val rowId = budgetDao.upsert(budget.copy(id = id).toEntity())
        if (id != 0L) id else rowId
    }

    /** @return `true` if a budget was deleted. */
    suspend fun delete(id: Long): Boolean = budgetDao.deleteById(id) > 0

    private fun parseYearMonth(yearMonth: String): YearMonth {
        require(YEAR_MONTH.matches(yearMonth)) { "Not a YYYY-MM month: $yearMonth" }
        return try {
            YearMonth.parse(yearMonth)
        } catch (error: DateTimeParseException) {
            throw IllegalArgumentException("Not a YYYY-MM month: $yearMonth", error)
        }
    }

    private companion object {
        val YEAR_MONTH = Regex("""^[0-9]{4}-[0-9]{2}$""")
    }
}
