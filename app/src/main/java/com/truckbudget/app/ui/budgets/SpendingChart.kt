package com.truckbudget.app.ui.budgets

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisGuidelineComponent
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLabelComponent
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLineComponent
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.component.LineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.theme.Ledger
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** The most columns the chart draws; past it, the smallest categories share the last column. */
internal const val MAX_CHART_COLUMNS = 6

/** One column of the chart: a category, or the remaining [restCount] categories together. */
internal data class ChartColumn(
    val label: String?,
    val totalMinor: Long,
    val isOverBudget: Boolean,
    /** For the shared last column: how many categories it holds; 0 otherwise. */
    val restCount: Int = 0,
)

/**
 * [spending] (largest first) as at most [MAX_CHART_COLUMNS] columns: the largest categories as
 * they are, and the rest summed into one column. All amounts are one currency, so the sum is
 * plain `Long` arithmetic.
 */
internal fun chartColumns(spending: List<CategorySpend>): List<ChartColumn> {
    if (spending.size <= MAX_CHART_COLUMNS) {
        return spending.map { ChartColumn(it.categoryName, it.totalMinor, it.isOverBudget) }
    }
    val shown = spending.take(MAX_CHART_COLUMNS - 1)
    val rest = spending.drop(MAX_CHART_COLUMNS - 1)
    return shown.map { ChartColumn(it.categoryName, it.totalMinor, it.isOverBudget) } +
        ChartColumn(label = null, totalMinor = rest.sumOf { it.totalMinor }, isOverBudget = false, restCount = rest.size)
}

/** The most guideline steps above the baseline. */
private const val AXIS_STEPS = 4

/**
 * A round step for the money axis, in minor units: 1, 2 or 5 times a power of ten, and never
 * less than one major unit, so that [AXIS_STEPS] steps cover [maxMinor]. Pure `Long` arithmetic.
 */
internal fun axisStepMinor(maxMinor: Long, currencyCode: String): Long {
    var unit = 1L
    repeat(com.truckbudget.app.domain.service.CurrencyScale.scaleOf(currencyCode)) { unit *= 10 }
    val rough = (maxMinor + AXIS_STEPS - 1) / AXIS_STEPS
    var magnitude = unit
    while (true) {
        for (factor in longArrayOf(1, 2, 5)) {
            val step = magnitude * factor
            if (step >= rough) return step
        }
        if (magnitude > Long.MAX_VALUE / 100) return magnitude * 10
        magnitude *= 10
    }
}

/**
 * The month's spending per category as a ruled column chart, drawn with Vico in the cash book's
 * inks: faded-ink columns, a ledger-red column for a category over its budget, hairline
 * guidelines in the rule colour and a rule-green baseline. No gradients, no palette.
 *
 * **Money at the chart boundary.** Vico takes `Number` and works in `Double`. The `Long` minor
 * units are handed over unchanged (a `Long` is a `Number`; nothing is divided by the currency
 * scale), and Vico widens them to `Double`, which is exact up to 2^53 minor units. The axis
 * formatter turns a tick back into minor units with `roundToLong()` and formats it with
 * [MoneyFormat.axis], so labels use the app's own scale and grouping. No money is computed
 * from these doubles anywhere else; the bar heights are only drawing.
 *
 * TalkBack cannot read a chart, so the chart is one node whose description lists every
 * category with its amount, and says which are over budget.
 */
@Composable
internal fun SpendingChart(
    spending: List<CategorySpend>,
    currencyCode: String,
    monthLabel: String,
    modifier: Modifier = Modifier,
) {
    val columns = remember(spending) { chartColumns(spending) }
    val restLabel = columns.lastOrNull()?.restCount?.takeIf { it > 0 }?.let {
        pluralStringResource(R.plurals.budgets_chart_rest, it, it)
    }
    val labels = remember(columns, restLabel) { columns.map { it.label ?: restLabel.orEmpty() } }
    val model = remember(columns) {
        CartesianChartModel(
            // The minor units as they are: see the class documentation.
            ColumnCartesianLayerModel.build { series(columns.map { it.totalMinor }) },
        )
    }

    // A round scale, worked out in minor units.
    val maxMinor = columns.maxOfOrNull { it.totalMinor } ?: 0L
    val stepMinor = remember(maxMinor, currencyCode) { axisStepMinor(maxMinor, currencyCode) }
    // The first round step at or above the largest column.
    val topMinor = stepMinor * ((maxMinor + stepMinor - 1) / stepMinor).coerceAtLeast(1)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val red = Ledger.colors.moneyOut
    val normalColumn = rememberLineComponent(fill = Fill(ink), thickness = 12.dp, shape = RectangleShape)
    val overColumn = rememberLineComponent(fill = Fill(red), thickness = 12.dp, shape = RectangleShape)
    val columnProvider = remember(columns, normalColumn, overColumn) {
        object : ColumnCartesianLayer.ColumnProvider {
            override fun getColumn(entry: ColumnCartesianLayerModel.Entry, extraStore: ExtraStore): LineComponent =
                if (columns.getOrNull(entry.x.roundToInt())?.isOverBudget == true) overColumn else normalColumn

            override fun getWidestSeriesColumn(seriesKey: Any, seriesIndex: Int, extraStore: ExtraStore): LineComponent =
                normalColumn
        }
    }
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = ink)
    val axisLabel = rememberAxisLabelComponent(style = labelStyle, padding = Insets(horizontal = 4.dp, vertical = 2.dp))
    val categoryLabel = rememberAxisLabelComponent(
        style = labelStyle,
        lineCount = 1,
        overflow = TextOverflow.Ellipsis,
        padding = Insets(horizontal = 2.dp, vertical = 4.dp),
    )
    val moneyFormatter = remember(currencyCode) {
        CartesianValueFormatter { _, value, _ -> MoneyFormat.axis(value.roundToLong(), currencyCode) }
    }
    val categoryFormatter = remember(labels) {
        CartesianValueFormatter { _, value, _ -> labels.getOrNull(value.roundToInt()).orEmpty() }
    }
    val chart = rememberCartesianChart(
        rememberColumnCartesianLayer(
            columnProvider = columnProvider,
            groupSpacing = 28.dp,
            // Vico's range is a Double; the round top comes from Long arithmetic above.
            rangeProvider = remember(topMinor) {
                CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = topMinor.toDouble())
            },
        ),
        startAxis = VerticalAxis.rememberStart(
            line = null,
            label = axisLabel,
            valueFormatter = moneyFormatter,
            tick = null,
            guideline = rememberAxisGuidelineComponent(
                fill = Fill(Ledger.colors.rule),
                thickness = 1.dp,
                shape = RectangleShape,
            ),
            itemPlacer = remember(stepMinor) { VerticalAxis.ItemPlacer.step({ stepMinor.toDouble() }) },
        ),
        bottomAxis = HorizontalAxis.rememberBottom(
            line = rememberAxisLineComponent(fill = Fill(Ledger.colors.ruleStrong), thickness = 1.dp),
            label = categoryLabel,
            valueFormatter = categoryFormatter,
            tick = null,
            guideline = null,
        ),
    )

    val description = chartDescription(spending, currencyCode, monthLabel)
    CartesianChartHost(
        chart = chart,
        model = model,
        scrollState = rememberVicoScrollState(scrollEnabled = false),
        modifier = modifier
            .fillMaxWidth()
            .height(208.dp)
            .padding(start = PageMargin - 4.dp, end = PageMargin, top = 12.dp)
            .clearAndSetSemantics { contentDescription = description },
    )
}

/** The chart as TalkBack reads it: every category, its amount, and whether it is over budget. */
@Composable
private fun chartDescription(spending: List<CategorySpend>, currencyCode: String, monthLabel: String): String {
    val resources = LocalResources.current
    val items = spending.map { item ->
        val amount = MoneyFormat.spokenSigned(resources, item.totalMinor, currencyCode)
        resources.getString(
            if (item.isOverBudget) R.string.a11y_chart_item_over else R.string.a11y_chart_item,
            item.categoryName,
            amount,
        )
    }
    return stringResource(R.string.a11y_chart, monthLabel, currencyCode, items.joinToString("; "))
}
