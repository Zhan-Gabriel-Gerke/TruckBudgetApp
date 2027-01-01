package com.truckbudget.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** One thing the period bar can do, and how it is said: on the button, or only by TalkBack. */
internal class PeriodAction(val label: String, val onClick: () -> Unit)

/**
 * Previous and next around the name of the period a page shows, and a way back to the current
 * one. Shared by Budgets and Spending. The name is never cut: when it does not fit beside
 * [back], which large fonts make likely, [back] takes the next line. TalkBack reads the name
 * again whenever it changes.
 *
 * [previous] and [next] are `null` for a period without neighbours, [back] on the current one.
 * [pick] makes the name itself a button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PeriodBar(
    label: String,
    previous: PeriodAction?,
    next: PeriodAction?,
    back: PeriodAction?,
    modifier: Modifier = Modifier,
    pick: PeriodAction? = null,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (previous != null) {
                IconButton(onClick = previous.onClick) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = previous.label)
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = if (previous != null) TextAlign.Center else TextAlign.Start,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 132.dp)
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    }
                    .then(
                        if (pick != null) {
                            Modifier.clickable(onClickLabel = pick.label, role = Role.Button, onClick = pick.onClick)
                        } else {
                            Modifier
                        },
                    )
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = if (previous != null) 0.dp else PageMargin - 4.dp),
            )
            if (next != null) {
                IconButton(onClick = next.onClick) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = next.label)
                }
            }
        }
        if (back != null) {
            TextButton(
                onClick = back.onClick,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(back.label, maxLines = 1) }
        }
    }
}
