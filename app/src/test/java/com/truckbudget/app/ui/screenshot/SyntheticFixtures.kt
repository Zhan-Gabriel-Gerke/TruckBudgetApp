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
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.data.repo.toDomain
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.ui.accounts.AccountsUiState
import com.truckbudget.app.ui.accounts.ActiveAccountRow
import com.truckbudget.app.ui.accounts.ArchivedAccountRow
import com.truckbudget.app.ui.budgets.BudgetEditorState
import com.truckbudget.app.ui.budgets.BudgetsPage
import com.truckbudget.app.ui.budgets.BudgetsUiState
import com.truckbudget.app.ui.budgets.BudgetsViewModel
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

    // region settings

    val settings = SettingsUiState(
        isLoading = false,
        themeMode = ThemeMode.SYSTEM,
        defaultCurrencyCode = "EUR",
        biometricLockEnabled = false,
    )

    val settingsImportSuccess = settings.copy(
        biometricLockEnabled = true,
        notice = SettingsNotice.ImportSucceeded(BackupCounts(5, 20, 142, 5)),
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
