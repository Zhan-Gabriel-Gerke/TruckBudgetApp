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
import kotlinx.coroutines.flow.map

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

    /** Budgets of [yearMonth] (`YYYY-MM`) in every currency, in category order. */
    fun observeBudgetsForMonth(yearMonth: String): Flow<List<MonthlyBudget>> {
        parseYearMonth(yearMonth)
        return budgetDao.observeForMonth(yearMonth).map { rows -> rows.map { it.toDomain() } }
    }

    /**
     * Copies the budgets of the month before [yearMonth] in [currencyCode] into [yearMonth], in
     * one database transaction. A budget is skipped when its category has been archived since,
     * or when [yearMonth] already has a budget for that category and currency, so nothing the
     * person already set is ever overwritten.
     *
     * @return How many budgets were copied.
     * @throws IllegalArgumentException If [yearMonth] is not a valid `YYYY-MM` month or the
     *   currency is not supported.
     */
    suspend fun copyFromPreviousMonth(yearMonth: String, currencyCode: String): Int {
        val month = parseYearMonth(yearMonth)
        require(CurrencyCodes.isValid(currencyCode)) { "Unsupported currency code: $currencyCode" }
        val previous = month.minusMonths(1).toString()
        return database.withTransaction {
            var copied = 0
            budgetDao.getForMonth(previous, currencyCode).forEach { source ->
                val category = categoryDao.getById(source.categoryId) ?: return@forEach
                if (category.isArchived || category.type != CategoryType.EXPENSE) return@forEach
                if (budgetDao.getByKey(source.categoryId, yearMonth, currencyCode) != null) return@forEach
                budgetDao.upsert(source.copy(id = 0, yearMonth = yearMonth))
                copied++
            }
            copied
        }
    }

    /**
     * Inserts or updates [budget].
     *
     * - Id 0: if the category, month and currency already have a budget, that row is updated
     *   (its id is kept); otherwise a new row is inserted, which requires a category that is
     *   not archived.
     * - Non-zero id: that row must exist and is updated. If another row already holds the same
     *   category, month and currency, the call is rejected instead of breaking the unique index.
     * - Updating an existing row is allowed even when its category is archived, as long as the
     *   category does not change; moving a budget onto an archived category is rejected.
     *
     * No `SQLiteConstraintException` escapes, and the returned id is always that of a saved row.
     *
     * @return The id of the stored budget.
     * @throws IllegalArgumentException If the limit is not positive, the category is missing or
     *   not an expense category, the currency is not supported, the month is not a valid
     *   `YYYY-MM` month, a non-zero id would collide with another budget's key, or a new row
     *   would be created for, or an existing row moved onto, an archived category.
     * @throws IllegalStateException If a non-zero id refers to no budget.
     */
    suspend fun upsert(budget: MonthlyBudget): Long = database.withTransaction {
        validateScalars(budget)
        val category = requireExpenseCategory(budget)
        val sameKey = budgetDao.getByKey(budget.categoryId, budget.yearMonth, budget.currencyCode)
        if (budget.id != 0L) {
            val stored = checkNotNull(budgetDao.getById(budget.id)) {
                "Budget ${budget.id} does not exist"
            }
            require(!category.isArchived || stored.categoryId == budget.categoryId) {
                "Budget category ${budget.categoryId} is archived; no budget can be moved onto it"
            }
            require(sameKey == null || sameKey.id == budget.id) {
                "Budget ${sameKey?.id} already covers this category, month and currency"
            }
            budgetDao.upsert(budget.toEntity())
            budget.id
        } else if (sameKey != null) {
            budgetDao.upsert(budget.copy(id = sameKey.id).toEntity())
            sameKey.id
        } else {
            require(!category.isArchived) {
                "Budget category ${budget.categoryId} is archived; no new budget can use it"
            }
            budgetDao.upsert(budget.toEntity())
        }
    }

    /**
     * Writes a just-deleted budget back with its original id, provided its natural key is still
     * free. Unlike an id-zero [upsert], this never overwrites a newer budget created for the same
     * category, month and currency while the undo offer was visible.
     *
     * @throws IllegalArgumentException If the row was never stored, its values are invalid, or
     *   its category has since been archived.
     * @throws IllegalStateException If its id or natural key is already occupied.
     */
    suspend fun restoreDeleted(deleted: MonthlyBudget): Long {
        require(deleted.id != 0L) { "Only a stored budget can be restored" }
        validateScalars(deleted)
        return database.withTransaction {
            check(budgetDao.getById(deleted.id) == null) { "Budget ${deleted.id} already exists" }
            check(
                budgetDao.getByKey(deleted.categoryId, deleted.yearMonth, deleted.currencyCode) == null
            ) {
                "A newer budget already covers this category, month and currency"
            }
            val category = requireExpenseCategory(deleted)
            require(!category.isArchived) {
                "Budget category ${deleted.categoryId} is archived; no budget can be restored onto it"
            }
            budgetDao.upsert(deleted.toEntity())
            deleted.id
        }
    }

    /** @return `true` if a budget was deleted. */
    suspend fun delete(id: Long): Boolean = budgetDao.deleteById(id) > 0

    private fun validateScalars(budget: MonthlyBudget) {
        require(budget.limitMinor > 0) { "Budget limit must be greater than 0" }
        parseYearMonth(budget.yearMonth)
        require(CurrencyCodes.isValid(budget.currencyCode)) {
            "Unsupported currency code: ${budget.currencyCode}"
        }
    }

    private suspend fun requireExpenseCategory(budget: MonthlyBudget) =
        categoryDao.getById(budget.categoryId).let { category ->
            require(category != null && category.type == CategoryType.EXPENSE) {
                "Budget category ${budget.categoryId} is not an existing expense category"
            }
            category
        }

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
