package com.truckbudget.app.ui.spending

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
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
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.service.BucketSize
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.domain.service.SpendingTrend
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.ledger.dayLabel
import com.truckbudget.app.ui.theme.Ledger
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** The most guideline steps above the baseline. */
private const val AXIS_STEPS = 3

/** Room left of the columns for the money axis labels. */
private val AXIS_LABEL_ROOM = 44.dp

/**
 * A round step for the money axis, in minor units: 1, 2 or 5 times a power of ten, and never
 * less than one major unit, so that [steps] steps cover [maxMinor]. Pure `Long` arithmetic.
 */
internal fun axisStepMinor(maxMinor: Long, currencyCode: String, steps: Int = AXIS_STEPS): Long {
    var unit = 1L
    repeat(CurrencyScale.scaleOf(currencyCode)) { unit *= 10 }
    val rough = maxMinor / steps + if (maxMinor % steps == 0L) 0 else 1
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
 * The first multiple of [stepMinor] at or above [maxMinor] (at least one step), or
 * `Long.MAX_VALUE` when that multiple does not fit in a `Long`.
 */
internal fun topOfAxisMinor(maxMinor: Long, stepMinor: Long): Long {
    val steps = (maxMinor / stepMinor + if (maxMinor % stepMinor == 0L) 0 else 1).coerceAtLeast(1)
    return if (steps > Long.MAX_VALUE / stepMinor) Long.MAX_VALUE else steps * stepMinor
}

/** How many columns apart the axis labels stand, so at most [maxLabels] are written. */
internal fun labelSpacing(columns: Int, maxLabels: Int): Int =
    if (columns <= maxLabels) 1 else ceil(columns / maxLabels.toDouble()).toInt()

private fun maxLabels(size: BucketSize, period: DatePeriod): Int = when (size) {
    BucketSize.DAY -> if (period is DatePeriod.Week) 7 else 8
    BucketSize.WEEK -> 4
    BucketSize.MONTH -> 6
    BucketSize.YEAR -> 5
}

/**
 * The period's spending over time as a strip of square faded-ink columns, drawn with Vico:
 * hairline guidelines in the rule colour and a rule-green baseline, like the ledger's rules.
 * Every bucket of the period is a column, empty ones included, so gaps read as days (weeks,
 * months) without spending. It is a reading of *when*; the category lines below say *where*.
 *
 * **Money at the chart boundary.** Vico takes `Number` and works in `Double`. The `Long` minor
 * units are handed over unchanged; the axis step, the top of the scale and the labels are
 * worked out from `Long` values and formatted with [MoneyFormat.axis]. No money is computed
 * from the doubles; the column heights are only drawing.
 *
 * The line under the columns names the highest one and its amount. TalkBack cannot read a chart,
 * so the strip is one node that says the same, and how many buckets up to [today] had no
 * spending: days still to come are not days without spending.
 */
@Composable
internal fun TrendStrip(
    trend: SpendingTrend,
    period: DatePeriod,
    periodLabel: String,
    currencyCode: String,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    val locale = currentLocale()
    val buckets = trend.buckets
    val labels = remember(trend, period, locale) {
        buckets.map { SpendingFormat.bucketLabel(it, trend.size, period, locale) }
    }
    val model = remember(trend) {
        // The minor units as they are: see the documentation above.
        CartesianChartModel(ColumnCartesianLayerModel.build { series(buckets.map { it.totalMinor }) })
    }
    val maxMinor = trend.maxMinor
    val stepMinor = remember(maxMinor, currencyCode) { axisStepMinor(maxMinor, currencyCode) }
    // The first round step at or above the tallest column, without overflowing near Long.MAX_VALUE.
    val topMinor = topOfAxisMinor(maxMinor, stepMinor)

    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = ink)
    val axisLabel = rememberAxisLabelComponent(style = labelStyle, padding = Insets(horizontal = 4.dp, vertical = 2.dp))
    val bucketLabel = rememberAxisLabelComponent(
        style = labelStyle,
        lineCount = 1,
        overflow = TextOverflow.Clip,
        padding = Insets(horizontal = 1.dp, vertical = 4.dp),
    )
    val moneyFormatter = remember(currencyCode, locale) {
        CartesianValueFormatter { _, value, _ -> MoneyFormat.axis(value.roundToLong(), currencyCode, locale) }
    }
    val bucketFormatter = remember(labels) {
        CartesianValueFormatter { _, value, _ -> labels.getOrNull(value.roundToInt()).orEmpty() }
    }
    val spacing = labelSpacing(buckets.size, maxLabels(trend.size, period))
    val description = trendDescription(trend, periodLabel, currencyCode, today)

    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = PageMargin - 4.dp, end = PageMargin, top = 12.dp)) {
            // Columns share the plot width: thin for a month of days, wider for a week or a year.
            val slot: Dp = (maxWidth - AXIS_LABEL_ROOM) / buckets.size
            val thickness = (slot * 0.6f).coerceIn(2.dp, 20.dp)
            val column = rememberLineComponent(fill = Fill(ink), thickness = thickness, shape = RectangleShape)
            val chart = rememberCartesianChart(
                rememberColumnCartesianLayer(
                    columnProvider = remember(column) { ColumnCartesianLayer.ColumnProvider.series(column) },
                    groupSpacing = (slot - thickness).coerceAtLeast(1.dp),
                    rangeProvider = remember(topMinor) {
                        // Vico's range is a Double; the round top comes from Long arithmetic above.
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
                    label = bucketLabel,
                    valueFormatter = bucketFormatter,
                    tick = null,
                    guideline = null,
                    itemPlacer = remember(spacing) { HorizontalAxis.ItemPlacer.aligned(spacing = { spacing }) },
                ),
            )
            CartesianChartHost(
                chart = chart,
                model = model,
                scrollState = rememberVicoScrollState(scrollEnabled = false),
                // Every column on the page at once: the strip never scrolls.
                zoomState = rememberVicoZoomState(
                    zoomEnabled = false,
                    initialZoom = Zoom.Content,
                    minZoom = Zoom.Content,
                    maxZoom = Zoom.Content,
                ),
                modifier = Modifier.fillMaxWidth().height(128.dp),
            )
        }
        val highest = trend.highest
        val name = if (trend.size == BucketSize.DAY) {
            dayLabel(highest.start.toEpochDay(), today.year, locale)
        } else {
            SpendingFormat.bucketSpoken(highest, trend.size, locale)
        }
        Text(
            text = stringResource(
                R.string.spending_trend_highest,
                name,
                MoneyFormat.unsigned(highest.totalMinor, currencyCode),
                currencyCode,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = ink,
            modifier = Modifier.padding(horizontal = PageMargin).padding(top = 4.dp),
        )
    }
}

/** The strip as TalkBack reads it. */
@Composable
private fun trendDescription(trend: SpendingTrend, periodLabel: String, currencyCode: String, today: LocalDate): String {
    val resources = LocalResources.current
    val locale = currentLocale()
    val unit = stringResource(
        when (trend.size) {
            BucketSize.DAY -> R.string.spending_trend_per_day
            BucketSize.WEEK -> R.string.spending_trend_per_week
            BucketSize.MONTH -> R.string.spending_trend_per_month
            BucketSize.YEAR -> R.string.spending_trend_per_year
        },
    )
    val highest = trend.highest
    val summary = stringResource(
        R.string.a11y_spending_trend,
        unit,
        periodLabel,
        SpendingFormat.bucketSpoken(highest, trend.size, locale),
        MoneyFormat.spokenSigned(resources, highest.totalMinor, currencyCode),
    )
    val empty = trend.emptyBucketsUpTo(today)
    if (empty == 0) return summary
    val without = pluralStringResource(
        when (trend.size) {
            BucketSize.DAY -> R.plurals.a11y_spending_trend_empty_days
            BucketSize.WEEK -> R.plurals.a11y_spending_trend_empty_weeks
            BucketSize.MONTH -> R.plurals.a11y_spending_trend_empty_months
            BucketSize.YEAR -> R.plurals.a11y_spending_trend_empty_years
        },
        empty,
        empty,
    )
    return stringResource(R.string.a11y_spending_trend_with_empty, summary, without)
}
