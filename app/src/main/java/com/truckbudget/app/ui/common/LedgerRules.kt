package com.truckbudget.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.max
import com.truckbudget.app.ui.theme.Ledger
import kotlin.math.roundToInt

/** A single hairline rule across the page. */
@Composable
fun HairlineRule(modifier: Modifier = Modifier, color: Color = Ledger.colors.rule) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
    }
}

/**
 * The double rule under a ledger's head: a heavier line and a hairline 2dp apart, the way a
 * printed cash book closes its column heads.
 */
@Composable
fun DoubleRule(modifier: Modifier = Modifier, color: Color = Ledger.colors.ruleStrong) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.fillMaxWidth().height(1.5.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height)
        }
        Canvas(Modifier.fillMaxWidth().height(1.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height)
        }
    }
}

/**
 * A small-caps column head, as printed at the top of a ledger column. With [shrinks] a word that
 * does not fit its column at a large font gets smaller instead of being cut.
 */
@Composable
fun ColumnHead(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Ledger.colors.ruleStrong,
    maxLines: Int = 1,
    shrinks: Boolean = false,
) {
    val style = Ledger.type.columnHead
    Text(
        text = text.uppercase(currentLocale()),
        // A smaller word keeps the line's height, so the figures under the heads stay level.
        modifier = modifier.heightIn(min = with(LocalDensity.current) { style.lineHeight.toDp() }),
        style = style,
        color = color,
        maxLines = maxLines,
        autoSize = if (shrinks) {
            TextAutoSize.StepBased(
                minFontSize = with(LocalDensity.current) { 9.dp.toSp() },
                maxFontSize = style.fontSize,
                stepSize = 0.25.sp,
            )
        } else {
            null
        },
        overflow = TextOverflow.Ellipsis,
    )
}

/** The hairline at the start of a head column that follows another one. */
fun Modifier.columnStartRule(color: Color): Modifier = drawBehind {
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width else 0f
    drawLine(color, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
}

/** Vertical breathing room in the page rhythm. */
@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(max(height, 0.dp)))

/**
 * Lays its single child out at its natural width and, if that is wider than the space given,
 * scales it down to fit, keeping the end edge fixed. Long balances at large font scales then
 * shrink instead of clipping or wrapping, and the figure column never moves.
 */
@Composable
fun FitWidth(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeable = measurables.first().measure(
            constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity),
        )
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        val scale = if (placeable.width > maxWidth && placeable.width > 0) {
            maxWidth.toFloat() / placeable.width
        } else {
            1f
        }
        val width = if (constraints.hasBoundedWidth && constraints.minWidth == constraints.maxWidth) {
            maxWidth
        } else {
            minOf(placeable.width, maxWidth).coerceAtLeast(constraints.minWidth)
        }
        val height = (placeable.height * scale).roundToInt()
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            val isRtl = layoutDirection == LayoutDirection.Rtl
            placeable.placeWithLayer(x = if (isRtl) 0 else width - placeable.width, y = 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(if (isRtl) 0f else 1f, 0f)
            }
        }
    }
}
