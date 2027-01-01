package com.truckbudget.app.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import com.truckbudget.app.ui.theme.Ledger

/** Exponential ease-out: quick to arrive, long to settle, like ink taking to paper. */
val InkEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Duration of the rule-in moment. */
const val RULE_IN_MILLIS = 560

private const val FIGURE_IN_MILLIS = 240
private const val FIGURE_OUT_MILLIS = 140

/**
 * A figure string whose characters change in place. Each character keeps its own slot, keyed
 * from the right so the units stay put when a balance gains a digit, and with tabular figures
 * every digit slot has the same width, so the column never shifts. Changed characters roll
 * vertically; unchanged ones stay still. Under "Remove animations" this is a plain [Text].
 *
 * The characters are hidden from accessibility; the caller gives the whole figure a
 * spoken description.
 */
@Composable
fun RollingFigures(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    if (Ledger.reduceMotion) {
        Text(
            text = text,
            modifier = modifier.clearAndSetSemantics { },
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
        return
    }
    // One text per character: a right-to-left page would lay them out last digit first.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clipToBounds().clearAndSetSemantics { }) {
            val length = text.length
            text.forEachIndexed { index, char ->
                key(length - index) {
                    AnimatedContent(
                        targetState = char,
                        transitionSpec = {
                            val rising = targetState > initialState
                            val enter = slideInVertically(tween(FIGURE_IN_MILLIS, easing = InkEasing)) { h ->
                                if (rising) h / 2 else -h / 2
                            } + fadeIn(tween(FIGURE_IN_MILLIS))
                            val exit = slideOutVertically(tween(FIGURE_OUT_MILLIS)) { h ->
                                if (rising) -h / 2 else h / 2
                            } + fadeOut(tween(FIGURE_OUT_MILLIS))
                            (enter togetherWith exit).using(SizeTransform(clip = true))
                        },
                        label = "figure",
                    ) { shown ->
                        Text(
                            text = shown.toString(),
                            style = style,
                            color = color,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Progress of an entry's rule-in, from 0 to 1. When [play] is true the row's hairline draws
 * left to right and its figures settle over [RULE_IN_MILLIS]; [onFinished] then fires once.
 * Rows that are not new start at 1 and never animate. Under "Remove animations" the value jumps
 * straight to 1.
 */
@Composable
fun rememberRuleInProgress(play: Boolean, onFinished: () -> Unit): State<Float> {
    val reduceMotion = Ledger.reduceMotion
    val progress = remember { Animatable(if (play && !reduceMotion) 0f else 1f) }
    val finished = rememberUpdatedState(onFinished)
    LaunchedEffect(play) {
        if (!play) {
            // Called off halfway: the row must not stay half drawn.
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (reduceMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(RULE_IN_MILLIS, easing = InkEasing))
        }
        finished.value()
    }
    return progress.asState()
}
