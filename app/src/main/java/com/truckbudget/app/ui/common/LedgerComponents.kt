package com.truckbudget.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.truckbudget.app.ui.theme.Ledger

/** The stamp is Material's 56dp FAB, cut square. */
private val StampSize = 56.dp

/** Horizontal margin of the ledger page. */
val PageMargin = 16.dp

/**
 * The ink stamp: the screen's one primary action. A square-cut block of stamp ink with an inset
 * rule, like the border of a rubber stamp, instead of the default rounded pill.
 */
@Composable
fun InkStampFab(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.Add,
) {
    val ink = MaterialTheme.colorScheme.primary
    val paper = MaterialTheme.colorScheme.onPrimary
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.size(StampSize),
        shape = MaterialTheme.shapes.small,
        containerColor = ink,
        contentColor = paper,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = 2.dp,
            pressedElevation = 1.dp,
            focusedElevation = 2.dp,
            hoveredElevation = 3.dp,
        ),
    ) {
        Box(
            modifier = Modifier
                .size(StampSize - 10.dp)
                .border(BorderStroke(1.dp, paper.copy(alpha = 0.75f)), RectangleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(26.dp))
        }
    }
}

/**
 * A ruled tab: Material's filter chip cut square, outlined in rule-green and filled with the
 * tab colour when chosen. It is drawn 40dp tall in a 48dp slot, so wrapped tabs need no space of
 * their own between lines. [role] is what TalkBack calls it: one of several to choose from, or
 * [Role.Checkbox] where several can be on, or [Role.Button] where it opens something.
 * [compact] has narrower sides, for a line of many tabs.
 */
@Composable
fun RuledTab(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    role: Role = Role.RadioButton,
    compact: Boolean = false,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        // The outermost semantics win over the chip's own checkbox role.
        modifier = modifier
            .semantics { this.role = role }
            .minimumInteractiveComponentSize()
            .height(40.dp),
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = icon?.let {
            { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        },
        shape = MaterialTheme.shapes.extraSmall,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            labelColor = MaterialTheme.colorScheme.onSurface,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = Ledger.colors.rule,
            selectedBorderColor = Ledger.colors.ruleStrong,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
        contentPadding = if (compact) PaddingValues(horizontal = 4.dp) else FilterChipDefaults.ContentPadding,
    )
}

/**
 * Ruled tabs, wrapped over as many lines as they need. With [singleChoice] they are announced as
 * one group to pick one from.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuledTabRow(modifier: Modifier = Modifier, singleChoice: Boolean = true, content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().then(if (singleChoice) Modifier.selectableGroup() else Modifier),
    ) { content() }
}

/** The slip's grip: a short square rule instead of the rounded pill. */
@Composable
fun SlipGrip(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.width(36.dp).height(3.dp),
            color = MaterialTheme.colorScheme.outline,
            shape = RectangleShape,
        ) {}
    }
}

/** The shape of a slip: square-cut top corners with the slightest ease. */
val SlipShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)

/**
 * A Material modal bottom sheet dressed as a ledger slip: lighter paper laid over the page, a
 * square grip, square corners. The body scrolls; [footer] (the slip's primary action) stays
 * pinned to the bottom edge above the keyboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerSlipSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SlipShape,
        containerColor = Ledger.colors.slip,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        dragHandle = { SlipGrip() },
        contentWindowInsets = { WindowInsets(0) },
    ) {
        SlipBody(footer = footer, content = content)
    }
}

/** Sheet state for a slip: it opens fully expanded, with no half-open stop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSlipState(): SheetState = rememberBottomSheetState(
    SheetValue.Hidden,
    setOf(SheetValue.Hidden, SheetValue.Expanded),
)

/**
 * The body of a slip: the fields scroll, and [footer] is pinned beneath them, above the
 * navigation bar and the keyboard (`imePadding`), under a hairline. Shared with the screenshot
 * fixtures.
 */
@Composable
fun SlipBody(
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PageMargin)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.Top,
            content = content,
        )
        HairlineRule()
        Box(Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp)) {
            footer()
        }
    }
}
