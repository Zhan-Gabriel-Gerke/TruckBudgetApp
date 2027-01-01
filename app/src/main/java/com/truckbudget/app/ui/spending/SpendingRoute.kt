package com.truckbudget.app.ui.spending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.domain.model.DatePeriod

/**
 * The spending destination: wires [SpendingViewModel] to the stateless page. [onOpenCategory]
 * opens the entries behind one category line, with the page's currency and period.
 */
@Composable
fun SpendingRoute(
    onOpenCategory: (categoryId: Long, currencyCode: String, period: DatePeriod) -> Unit,
    onOpenFirstAccount: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SpendingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val page = state.page
    SpendingScreen(
        state = state,
        actions = remember(viewModel, onOpenFirstAccount, onOpenCategory, page?.currencyCode, page?.period) {
            SpendingActions(
                onSelectKind = viewModel::selectKind,
                onSelectCustomRange = viewModel::selectCustomRange,
                onPrevious = viewModel::previous,
                onNext = viewModel::next,
                onCurrent = viewModel::showCurrent,
                onCurrencyChange = viewModel::selectCurrency,
                onOpenCategory = { categoryId ->
                    val currency = page?.currencyCode
                    if (currency != null) onOpenCategory(categoryId, currency, page.period)
                },
                onOpenFirstAccount = onOpenFirstAccount,
            )
        },
        modifier = modifier,
    )
}
