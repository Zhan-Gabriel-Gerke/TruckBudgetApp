package com.truckbudget.app.ui.screenshot

import com.truckbudget.app.data.db.DefaultCategories
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.AccountWithBalance
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.data.repo.toDomain
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.ui.accounts.AccountsUiState
import com.truckbudget.app.ui.accounts.ActiveAccountRow
import com.truckbudget.app.ui.accounts.ArchivedAccountRow
import com.truckbudget.app.ui.ledger.LedgerUiState
import com.truckbudget.app.ui.ledger.LedgerViewModel
import com.truckbudget.app.ui.transaction.AccountOption
import com.truckbudget.app.ui.transaction.CategoryOption
import com.truckbudget.app.ui.transaction.EntryMode
import com.truckbudget.app.ui.transaction.TransactionSheetUiState
import java.time.LocalDate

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
}
