package com.truckbudget.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/** A small-caps column head, as printed at the top of a ledger column. */
@Composable
fun ColumnHead(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Ledger.colors.ruleStrong,
    maxLines: Int = 1,
) {
    Text(
        text = text.uppercase(currentLocale()),
        modifier = modifier,
        style = Ledger.type.columnHead,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Vertical breathing room in the page rhythm. */
@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(max(height, 0.dp)))

/**
 * Lays its single child out at its natural width and, if that is wider than the space given,
 * scales it down to fit, keeping the right edge fixed. Long balances at large font scales then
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
            placeable.placeWithLayer(x = width - placeable.width, y = 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(1f, 0f)
            }
        }
    }
}
