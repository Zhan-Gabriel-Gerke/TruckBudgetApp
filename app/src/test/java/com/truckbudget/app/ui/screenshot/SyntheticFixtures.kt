package com.truckbudget.app.ui.screenshot

import com.truckbudget.app.data.backup.BackupCounts
import com.truckbudget.app.data.backup.BackupProblem
import com.truckbudget.app.data.backup.BackupTable
import com.truckbudget.app.data.backup.ImportResult
import com.truckbudget.app.data.db.DefaultCategories
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.AccountWithBalance
import com.truckbudget.app.data.db.entity.BudgetWithSpent
import com.truckbudget.app.data.db.entity.CategoryExpense
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.RecurringRuleWithDetails
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.data.repo.toDomain
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.DailyCategorySpend
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.service.SpendingReportCalculator
import com.truckbudget.app.domain.service.SpendingTrendCalculator
import com.truckbudget.app.ui.spending.CategoryTransactionsPage
import com.truckbudget.app.ui.spending.CategoryTransactionsUiState
import com.truckbudget.app.ui.spending.SpendingPage
import com.truckbudget.app.ui.spending.SpendingUiState
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.ui.accounts.AccountsUiState
import com.truckbudget.app.ui.accounts.ActiveAccountRow
import com.truckbudget.app.ui.accounts.ArchivedAccountRow
import com.truckbudget.app.ui.budgets.BudgetEditorState
import com.truckbudget.app.ui.budgets.BudgetsPage
import com.truckbudget.app.ui.budgets.BudgetsUiState
import com.truckbudget.app.ui.budgets.BudgetsViewModel
import com.truckbudget.app.ui.ledger.LedgerSearchForm
import com.truckbudget.app.ui.ledger.LedgerUiState
import com.truckbudget.app.ui.ledger.LedgerViewModel
import com.truckbudget.app.ui.settings.BiometricAvailability
import com.truckbudget.app.ui.settings.SettingsNotice
import com.truckbudget.app.ui.settings.SettingsOperation
import com.truckbudget.app.ui.settings.SettingsUiState
import com.truckbudget.app.ui.transaction.AccountOption
import com.truckbudget.app.ui.transaction.CategoryOption
import com.truckbudget.app.ui.transaction.EntryMode
import com.truckbudget.app.ui.transaction.TransactionSheetUiState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * SYNTHETIC screenshot fixtures. Every account, amount and note here is invented for design
 * review and appears nowhere in the shipped app. The ledger state is built by the real
 * [LedgerViewModel.buildState], so day nets and transfer rows are computed, not drawn by hand.
 */
object SyntheticFixtures {

    val TODAY: LocalDate = LocalDate.of(2026, 12, 12)
    private val today = TODAY.toEpochDay()

    private val accounts = listOf(
        AccountEntity(1, "Daily card", AccountType.CARD, "EUR", 1_240_00, false, 1),
        AccountEntity(2, "Travel cash", AccountType.CASH, "USD", 80_00, false, 2),
        AccountEntity(3, "Yen savings", AccountType.SAVINGS, "JPY", 152_000, false, 3),
        AccountEntity(4, "Holiday fund", AccountType.SAVINGS, "EUR", 600_00, false, 4),
        AccountEntity(5, "Shared card", AccountType.CARD, "EUR", 0, false, 5),
    )

    private val balances = mapOf(1L to 3_331_80L, 2L to 289_25L, 3L to 147_200L, 4L to 750_00L, 5L to -86_15L)

    private fun row(
        id: Long,
        type: TransactionType,
        amount: Long,
        account: Long,
        day: Long,
        categoryId: Long? = null,
        target: Long? = null,
        targetAmount: Long? = null,
        note: String? = null,
    ): TransactionWithDetails {
        val category = DefaultCategories.all.firstOrNull { it.id == categoryId }
        return TransactionWithDetails(
            transaction = TransactionEntity(
                id = id,
                type = type,
                amountMinor = amount,
                accountId = account,
                targetAccountId = target,
                targetAmountMinor = targetAmount,
                categoryId = categoryId,
                dateEpochDay = day,
                note = note,
                createdAtUtc = id,
            ),
            accountName = accounts.first { it.id == account }.name,
            targetAccountName = target?.let { t -> accounts.first { it.id == t }.name },
            categoryName = category?.name,
            categoryIconKey = category?.iconKey,
            categoryColorHex = category?.colorHex,
        )
    }

    private val feed = listOf(
        row(9, TransactionType.EXPENSE, 42_80, 1, today, categoryId = 1, note = "Market, weekly shop"),
        row(8, TransactionType.TRANSFER, 200_00, 1, today, target = 2, targetAmount = 216_40, note = "Cash for the trip"),
        row(7, TransactionType.EXPENSE, 18_50, 1, today, categoryId = 2),
        row(6, TransactionType.INCOME, 2_450_00, 1, today - 1, categoryId = 15, note = "December"),
        row(5, TransactionType.EXPENSE, 3_20, 2, today - 1, categoryId = 3),
        row(4, TransactionType.EXPENSE, 4_800, 3, today - 1, categoryId = 8, note = "Stationery"),
        row(3, TransactionType.TRANSFER, 150_00, 1, today - 3, target = 4),
        row(
            2,
            TransactionType.EXPENSE,
            27_90,
            1,
            today - 3,
            categoryId = 6,
            note = "Pharmacy: a long note to show how two lines end with an ellipsis when the entry " +
                "carries more than a row should hold",
        ),
    )

    val ledger: LedgerUiState = LedgerViewModel.buildState(
        active = accounts.map { AccountWithBalance(it, balances.getValue(it.id)) },
        all = accounts.map { it.toDomain() },
        feed = feed,
        today = TODAY,
    )

    private fun rule(
        frequency: RepeatFrequency,
        next: LocalDate,
        entry: TransactionWithDetails,
    ) = RecurringRuleWithDetails(
        rule = entry.transaction.let { t ->
            RecurringRuleEntity(
                id = t.id,
                type = t.type,
                amountMinor = t.amountMinor,
                accountId = t.accountId,
                targetAccountId = t.targetAccountId,
                targetAmountMinor = t.targetAmountMinor,
                categoryId = t.categoryId,
                note = t.note,
                frequency = frequency,
                anchorEpochDay = t.dateEpochDay,
                nextEpochDay = next.toEpochDay(),
                createdAtUtc = t.createdAtUtc,
            )
        },
        accountName = entry.accountName,
        targetAccountName = entry.targetAccountName,
        categoryName = entry.categoryName,
        categoryIconKey = entry.categoryIconKey,
    )

    /** Two repeating entries due, and one more to come next month. */
    val ledgerDue: LedgerUiState = LedgerViewModel.buildState(
        active = accounts.map { AccountWithBalance(it, balances.getValue(it.id)) },
        all = accounts.map { it.toDomain() },
        feed = feed,
        today = TODAY,
        rules = listOf(
            rule(
                RepeatFrequency.MONTHLY,
                LocalDate.of(2026, 12, 10),
                row(1, TransactionType.EXPENSE, 64_20, 1, today - 32, categoryId = 5, note = "Electricity"),
            ),
            rule(
                RepeatFrequency.WEEKLY,
                TODAY,
                row(2, TransactionType.TRANSFER, 25_00, 1, today - 7, target = 4),
            ),
            rule(
                RepeatFrequency.MONTHLY,
                LocalDate.of(2027, 1, 11),
                row(3, TransactionType.INCOME, 2_450_00, 1, today - 1, categoryId = 15),
            ),
        ),
    )

    private fun searching(form: LedgerSearchForm) = LedgerViewModel.buildState(
        active = accounts.map { AccountWithBalance(it, balances.getValue(it.id)) },
        all = accounts.map { it.toDomain() },
        feed = feed,
        today = TODAY,
        searchForm = form,
    )

    val ledgerSearch = searching(
        LedgerSearchForm(
            query = "card",
            types = setOf(TransactionType.EXPENSE, TransactionType.TRANSFER),
            startEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
            endEpochDay = today,
            minInput = "20",
        ),
    )

    val ledgerSearchEmpty = searching(LedgerSearchForm(query = "umbrella"))

    val ledgerNoAccounts = LedgerUiState(isLoading = false)

    val accountsPage = AccountsUiState(
        isLoading = false,
        active = accounts.map {
            ActiveAccountRow(it.id, it.name, it.type, it.currencyCode, balances.getValue(it.id))
        },
        archived = listOf(ArchivedAccountRow(6, "Old student account", AccountType.CARD, "EUR")),
        showArchived = true,
    )

    private val accountOptions = accounts.map { AccountOption(it.id, it.name, it.currencyCode) }

    private fun categoryOptions(type: CategoryType) = DefaultCategories.all
        .filter { it.type == type }
        .map { CategoryOption(it.id, it.name, it.iconKey) }

    val sheetExpense = TransactionSheetUiState(
        isOpen = true,
        mode = EntryMode.EXPENSE,
        accounts = accountOptions,
        targetAccounts = accountOptions.filter { it.id != 1L },
        categories = categoryOptions(CategoryType.EXPENSE),
        accountId = 1,
        categoryId = 1,
        amountInput = "42.80",
        dateEpochDay = today,
        note = "Market, weekly shop",
    )

    val sheetTransferFx = TransactionSheetUiState(
        isOpen = true,
        mode = EntryMode.TRANSFER,
        accounts = accountOptions,
        targetAccounts = accountOptions.filter { it.id != 1L },
        accountId = 1,
        targetAccountId = 2,
        amountInput = "200",
        targetAmountInput = "216.40",
        dateEpochDay = today,
        note = "Cash for the trip",
    )

    val sheetRepeat = sheetTransferFx.copy(targetAccountId = 4, targetAmountInput = "", repeat = RepeatFrequency.MONTHLY)

    val sheetDue = sheetExpense.copy(isDue = true, categoryId = 5, amountInput = "64.20", note = "Electricity")

    val sheetError = sheetExpense.copy(
        amountInput = "12.345",
        amountError = MoneyParseError.TOO_MANY_DECIMALS,
        note = "",
    )

    // region budgets

    private val december = YearMonth.of(2026, 12)
    private val categories = DefaultCategories.all.map { it.toDomain() }

    private fun spent(categoryId: Long, totalMinor: Long): CategoryExpense {
        val category = DefaultCategories.all.first { it.id == categoryId }
        return CategoryExpense(category.id, category.name, category.iconKey, category.colorHex, totalMinor)
    }

    /** Budgets with what was spent, joined by the real [BudgetsViewModel.buildPage]. */
    private fun budgetsPage(
        month: YearMonth,
        limits: Map<Long, Long>,
        expenses: List<CategoryExpense>,
        currencies: List<String> = listOf("EUR", "USD", "JPY"),
        previousLimits: Map<Long, Long> = emptyMap(),
    ): BudgetsPage {
        val spentById = expenses.associate { it.categoryId to it.totalMinor }
        return BudgetsViewModel.buildPage(
            hasAccounts = true,
            canCreateBudget = true,
            month = month,
            currentMonth = december,
            currencies = currencies,
            currencyCode = "EUR",
            budgets = limits.entries.mapIndexed { index, (categoryId, limit) ->
                BudgetWithSpent(
                    MonthlyBudgetEntity(index + 1L, categoryId, month.toString(), "EUR", limit),
                    spentById[categoryId] ?: 0L,
                )
            },
            expenses = expenses.sortedByDescending { it.totalMinor },
            categories = categories,
            previousBudgets = previousLimits.entries.mapIndexed { index, (categoryId, limit) ->
                MonthlyBudget(index + 100L, categoryId, month.minusMonths(1).toString(), "EUR", limit)
            },
        )
    }

    private val decemberSpending = listOf(
        spent(1, 342_80), spent(2, 138_50), spent(3, 23_20), spent(5, 150_00),
        spent(8, 64_90), spent(6, 27_90), spent(12, 45_00), spent(11, 3_50), spent(13, 12_99),
    )

    /** December: five budgets, one over (Dining), one exactly spent (Utility bills). */
    val budgets = BudgetsUiState(
        isLoading = false,
        page = budgetsPage(
            month = december,
            limits = mapOf(1L to 400_00L, 2L to 120_00L, 3L to 80_00L, 5L to 150_00L, 7L to 60_00L),
            expenses = decemberSpending,
        ),
    )

    /** November: over in total, so the head's last column reads Over in red. */
    val budgetsPastMonth = budgets.copy(page = budgets.page.copy(month = YearMonth.of(2026, 11)))

    val budgetsOver = BudgetsUiState(
        isLoading = false,
        page = budgetsPage(
            month = december.minusMonths(1),
            limits = mapOf(1L to 400_00L, 2L to 120_00L, 9L to 300_00L),
            expenses = listOf(spent(1, 512_40), spent(2, 161_75), spent(9, 286_00), spent(3, 41_60)),
        ),
    )

    /** December with spending but no budgets set yet, in a single currency. */
    val budgetsNoLimits = BudgetsUiState(
        isLoading = false,
        page = budgetsPage(december, emptyMap(), decemberSpending.take(4), currencies = listOf("EUR")),
    )

    /** December with no budgets yet, and November's four limits ready to copy. */
    val budgetsCopyOffer = BudgetsUiState(
        isLoading = false,
        page = budgetsPage(
            month = december,
            limits = emptyMap(),
            expenses = decemberSpending.take(4),
            currencies = listOf("EUR"),
            previousLimits = mapOf(1L to 400_00L, 2L to 120_00L, 3L to 80_00L, 5L to 150_00L),
        ),
    )

    /** The same retained reports with no active EUR account: readable, but no new-budget stamp. */
    val budgetsArchived = budgets.copy(page = budgets.page.copy(canCreateBudget = false))

    val budgetsNoAccounts = BudgetsUiState(
        isLoading = false,
        page = BudgetsPage(hasAccounts = false, month = december, currentMonth = december),
    )

    val budgetSheetNew = BudgetEditorState(
        month = december,
        currencyCode = "EUR",
        categories = budgets.page.openCategories,
        categoryId = 8,
        limitInput = "90",
    )

    val budgetSheetError = budgetSheetNew.copy(
        limitInput = "12.345",
        limitError = com.truckbudget.app.ui.budgets.LimitError.Unreadable(MoneyParseError.TOO_MANY_DECIMALS),
    )

    // endregion

    // region spending

    private fun daily(categoryId: Long, date: LocalDate, minor: Long, count: Int = 1, limit: Long? = null) =
        DefaultCategories.all.first { it.id == categoryId }.let { category ->
            DailyCategorySpend(
                categoryId = category.id,
                categoryName = category.name,
                categoryIconKey = category.iconKey,
                isCategoryArchived = false,
                epochDay = date.toEpochDay(),
                totalMinor = minor,
                entryCount = count,
                budgetLimitMinor = limit,
            )
        }

    /** A page built by the real calculators, as the view model builds it. */
    private fun spendingPage(
        period: DatePeriod,
        rows: List<DailyCategorySpend>,
        currencies: List<String> = listOf("EUR", "USD", "JPY"),
        currencyCode: String = "EUR",
    ): SpendingPage {
        val report = SpendingReportCalculator.build(rows)
        return SpendingPage(
            hasAccounts = true,
            currencies = currencies,
            currencyCode = currencyCode,
            period = period,
            today = TODAY,
            firstDayOfWeek = DayOfWeek.MONDAY,
            report = report,
            trend = SpendingTrendCalculator.build(period, report.days, DayOfWeek.MONDAY),
        )
    }

    private fun dec(day: Int): LocalDate = LocalDate.of(2026, 12, day)

    /** December so far, spread over the days; Dining went over its 120.00 budget. */
    private val decemberRows = listOf(
        daily(1, dec(1), 88_40, 2, limit = 400_00), daily(1, dec(5), 96_10, 2, limit = 400_00),
        daily(1, dec(9), 115_50, 3, limit = 400_00), daily(1, dec(12), 42_80, 1, limit = 400_00),
        daily(2, dec(3), 46_00, 2, limit = 120_00), daily(2, dec(7), 74_00, 2, limit = 120_00),
        daily(2, dec(12), 18_50, 1, limit = 120_00),
        daily(5, dec(2), 150_00, 1, limit = 150_00),
        daily(8, dec(6), 64_90, 2),
        daily(12, dec(10), 45_00, 1),
        daily(6, dec(9), 27_90, 1),
        daily(3, dec(4), 11_60, 2, limit = 80_00), daily(3, dec(11), 11_60, 2, limit = 80_00),
        daily(13, dec(1), 12_99, 1),
        daily(11, dec(8), 3_50, 1),
    )

    val spendingMonth = SpendingUiState(
        isLoading = false,
        page = spendingPage(DatePeriod.Month(december), decemberRows),
    )

    /** A month gone by: its bar also offers the way back to this month. */
    val spendingPastMonth = SpendingUiState(
        isLoading = false,
        page = spendingPage(
            DatePeriod.Month(YearMonth.of(2026, 11)),
            listOf(daily(5, LocalDate.of(2026, 11, 2), 149_00), daily(1, LocalDate.of(2026, 11, 18), 96_10, 3)),
        ),
    )

    /** The week of 7 December: daily columns named by weekday; no budget flags outside a month. */
    val spendingWeek = SpendingUiState(
        isLoading = false,
        page = spendingPage(
            DatePeriod.Week(dec(7)),
            decemberRows.filter { it.epochDay in dec(7).toEpochDay()..dec(13).toEpochDay() },
        ),
    )

    /** The year: monthly columns, one category archived, a share too small to show. */
    val spendingYear = SpendingUiState(
        isLoading = false,
        page = spendingPage(
            DatePeriod.Year(2026),
            (1..12).flatMap { month ->
                val first = LocalDate.of(2026, month, 1)
                listOf(
                    daily(1, first.plusDays(3), 280_00L + month * 11_35L, 9),
                    daily(4, first, 950_00, 1),
                    daily(2, first.plusDays(9), 95_00L + (month % 4) * 30_00L, 4),
                    daily(9, first.plusDays(14), if (month == 8) 1_240_00 else 0L, if (month == 8) 3 else 0),
                ).filter { it.totalMinor > 0 }
            } + daily(7, LocalDate.of(2026, 3, 14), 60_00, 1).copy(isCategoryArchived = true, categoryName = "Cinema club") +
                daily(11, LocalDate.of(2026, 6, 2), 1_20),
        ),
    )

    /** Very large figures in a zero-decimal currency, for FitWidth and the axis. */
    val spendingLarge = SpendingUiState(
        isLoading = false,
        page = spendingPage(
            DatePeriod.Month(december),
            listOf(
                daily(4, dec(1), 98_765_432_100, 1),
                daily(9, dec(4), 12_345_678_900, 2),
                daily(1, dec(6), 4_321_000, 14),
            ),
            currencyCode = "JPY",
        ),
    )

    val spendingEmpty = SpendingUiState(
        isLoading = false,
        page = spendingPage(DatePeriod.Day(TODAY.plusDays(1)), emptyList()),
    )

    val spendingError = SpendingUiState(
        isLoading = false,
        page = spendingPage(DatePeriod.AllTime, emptyList()).copy(isError = true),
    )

    /** Groceries in December: the entries behind the first spending line. */
    val categoryTransactions: CategoryTransactionsUiState = run {
        val feed = listOf(
            row(31, TransactionType.EXPENSE, 42_80, 1, dec(12).toEpochDay(), categoryId = 1, note = "Market, weekly shop"),
            row(30, TransactionType.EXPENSE, 61_20, 5, dec(9).toEpochDay(), categoryId = 1),
            row(29, TransactionType.EXPENSE, 31_10, 1, dec(9).toEpochDay(), categoryId = 1, note = "Bakery"),
            row(28, TransactionType.EXPENSE, 23_20, 1, dec(9).toEpochDay(), categoryId = 1),
            row(27, TransactionType.EXPENSE, 96_10, 1, dec(5).toEpochDay(), categoryId = 1, note = "Big shop"),
        )
        CategoryTransactionsUiState(
            isLoading = false,
            page = CategoryTransactionsPage(
                categoryId = 1,
                categoryName = "Groceries",
                categoryIconKey = "ic_groceries",
                isCategoryArchived = false,
                currencyCode = "EUR",
                period = DatePeriod.Month(december),
                totalMinor = feed.sumOf { it.transaction.amountMinor },
                entryCount = feed.size,
                days = LedgerViewModel.buildDays(feed, feed.associate { it.transaction.accountId to "EUR" }, TODAY),
                currentYear = TODAY.year,
            ),
        )
    }

    // endregion

    // region settings

    val settings = SettingsUiState(
        isLoading = false,
        themeMode = ThemeMode.SYSTEM,
        defaultCurrencyCode = "EUR",
        biometricLockEnabled = false,
    )

    val settingsImportSuccess = settings.copy(
        biometricLockEnabled = true,
        notice = SettingsNotice.ImportSucceeded(BackupCounts(5, 20, 142, 5, 3)),
    )

    val settingsImportBusy = settings.copy(operation = SettingsOperation.IMPORT)

    val settingsBiometricUnavailable = settings.copy(
        notice = SettingsNotice.BiometricUnavailable(BiometricAvailability.NONE_ENROLLED),
    )

    val settingsImportError = settings.copy(
        notice = SettingsNotice.ImportFailed(
            ImportResult.Invalid(BackupProblem.DuplicateId(BackupTable.ACCOUNTS, 17L)),
        ),
    )

    // endregion
}
