package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.data.db.entity.DailyCategoryExpense
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.DailyCategorySpend
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.model.RecurringRule
import com.truckbudget.app.domain.model.Transaction

internal fun AccountEntity.toDomain() = Account(
    id = id,
    name = name,
    type = type,
    currencyCode = currencyCode,
    initialBalanceMinor = initialBalanceMinor,
    isArchived = isArchived,
    createdAtUtc = createdAtUtc,
)

internal fun Account.toEntity() = AccountEntity(
    id = id,
    name = name,
    type = type,
    currencyCode = currencyCode,
    initialBalanceMinor = initialBalanceMinor,
    isArchived = isArchived,
    createdAtUtc = createdAtUtc,
)

internal fun CategoryEntity.toDomain() = Category(
    id = id,
    name = name,
    type = type,
    iconKey = iconKey,
    colorHex = colorHex,
    isArchived = isArchived,
)

internal fun Category.toEntity() = CategoryEntity(
    id = id,
    name = name,
    type = type,
    iconKey = iconKey,
    colorHex = colorHex,
    isArchived = isArchived,
)

internal fun TransactionEntity.toDomain() = Transaction(
    id = id,
    type = type,
    amountMinor = amountMinor,
    accountId = accountId,
    targetAccountId = targetAccountId,
    targetAmountMinor = targetAmountMinor,
    categoryId = categoryId,
    dateEpochDay = dateEpochDay,
    note = note,
    createdAtUtc = createdAtUtc,
)

internal fun Transaction.toEntity() = TransactionEntity(
    id = id,
    type = type,
    amountMinor = amountMinor,
    accountId = accountId,
    targetAccountId = targetAccountId,
    targetAmountMinor = targetAmountMinor,
    categoryId = categoryId,
    dateEpochDay = dateEpochDay,
    note = note,
    createdAtUtc = createdAtUtc,
)

internal fun RecurringRuleEntity.toDomain() = RecurringRule(
    id = id,
    type = type,
    amountMinor = amountMinor,
    accountId = accountId,
    targetAccountId = targetAccountId,
    targetAmountMinor = targetAmountMinor,
    categoryId = categoryId,
    note = note,
    frequency = frequency,
    anchorEpochDay = anchorEpochDay,
    nextEpochDay = nextEpochDay,
    createdAtUtc = createdAtUtc,
)

internal fun RecurringRule.toEntity() = RecurringRuleEntity(
    id = id,
    type = type,
    amountMinor = amountMinor,
    accountId = accountId,
    targetAccountId = targetAccountId,
    targetAmountMinor = targetAmountMinor,
    categoryId = categoryId,
    note = note,
    frequency = frequency,
    anchorEpochDay = anchorEpochDay,
    nextEpochDay = nextEpochDay,
    createdAtUtc = createdAtUtc,
)

internal fun MonthlyBudgetEntity.toDomain() = MonthlyBudget(
    id = id,
    categoryId = categoryId,
    yearMonth = yearMonth,
    currencyCode = currencyCode,
    limitMinor = limitMinor,
)

internal fun MonthlyBudget.toEntity() = MonthlyBudgetEntity(
    id = id,
    categoryId = categoryId,
    yearMonth = yearMonth,
    currencyCode = currencyCode,
    limitMinor = limitMinor,
)

internal fun DailyCategoryExpense.toDomain() = DailyCategorySpend(
    categoryId = categoryId,
    categoryName = categoryName,
    categoryIconKey = iconKey,
    isCategoryArchived = isCategoryArchived,
    epochDay = epochDay,
    totalMinor = totalMinor,
    entryCount = entryCount,
    budgetLimitMinor = limitMinor,
)
