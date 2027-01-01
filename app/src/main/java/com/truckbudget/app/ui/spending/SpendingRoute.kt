package com.truckbudget.app.ui.spending

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.R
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
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) viewModel.exportTo(context.contentResolver, uri)
    }
    // A second tap before the picker covers the page opens no second picker.
    var isPickerOpening by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        isPickerOpening = false
        onPauseOrDispose {}
    }
    val exportResult = state.exportResult
    LaunchedEffect(exportResult) {
        if (exportResult == null) return@LaunchedEffect
        snackbarHostState.showSnackbar(
            when (exportResult) {
                is SpendingExportResult.Written -> resources.getQuantityString(
                    R.plurals.spending_export_written,
                    exportResult.entryCount,
                    exportResult.entryCount,
                )
                SpendingExportResult.Failed -> resources.getString(R.string.spending_export_failed)
            },
        )
        viewModel.consumeExportResult()
    }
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
                onExport = {
                    val fileName = if (isPickerOpening) null else viewModel.requestExport()
                    if (fileName != null) {
                        try {
                            exportLauncher.launch(fileName)
                            isPickerOpening = true
                        } catch (_: ActivityNotFoundException) {
                            viewModel.onExportPickerMissing()
                        }
                    }
                },
            )
        },
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}
