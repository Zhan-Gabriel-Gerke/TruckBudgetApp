package com.truckbudget.app.ui.ledger

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.common.rememberRuleInProgress
import com.truckbudget.app.ui.theme.Ledger
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// The ruled day heads and entry lines of the ledger. Shared with the spending drill-down, which
// shows one category's entries in the same grammar.

/** Draws the money column's left rule down a row, so the rows together make one column. */
internal fun Modifier.moneyColumnRule(color: Color, moneyWidth: Dp, layoutDirection: LayoutDirection) = drawBehind {
    // Midway between the entry text's end padding and the money column.
    val x = size.width - PageMargin.toPx() - moneyWidth.toPx() - PageMargin.toPx() / 2
    val atX = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x
    drawLine(color, Offset(atX, 0f), Offset(atX, size.height), 1.dp.toPx())
}

@Composable
internal fun DayHead(day: DaySection, currentYear: Int, moneyWidth: Dp) {
    val locale = currentLocale()
    val date = remember(day.epochDay, currentYear, locale) { dayLabel(day.epochDay, currentYear, locale) }
    val label = when (day.relativeDay) {
        RelativeDay.TODAY -> stringResource(R.string.day_head_relative, stringResource(R.string.day_today), date)
        RelativeDay.YESTERDAY ->
            stringResource(R.string.day_head_relative, stringResource(R.string.day_yesterday), date)
        RelativeDay.OTHER -> date
    }
    val resources = LocalResources.current
    val spokenNets = day.nets.joinToString { MoneyFormat.spokenSigned(resources, it.minor, it.currencyCode) }
    val spoken = if (day.nets.isEmpty()) label else stringResource(R.string.a11y_day_net, label, spokenNets)
    LedgerSectionHead(label, spoken, moneyWidth) {
        day.nets.forEach { net ->
            AmountLine(
                figure = MoneyFormat.signed(net.minor, net.currencyCode),
                currencyCode = net.currencyCode,
                color = if (net.minor < 0) Ledger.colors.moneyOut else MaterialTheme.colorScheme.onSurfaceVariant,
                small = true,
            )
        }
    }
}

/** A head in the ledger's columns: [label] over the entries, [figures] over their amounts. */
@Composable
internal fun LedgerSectionHead(
    label: String,
    spoken: String,
    moneyWidth: Dp,
    figures: @Composable () -> Unit = {},
) {
    val rule = Ledger.colors.ruleStrong
    val columnRule = Ledger.colors.rule
    val layoutDirection = LocalLayoutDirection.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .moneyColumnRule(columnRule, moneyWidth, layoutDirection)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .clearAndSetSemantics {
                heading()
                contentDescription = spoken
            }
            .padding(horizontal = PageMargin)
            .padding(top = 20.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f).padding(end = PageMargin),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Column(
            modifier = Modifier.width(moneyWidth),
            horizontalAlignment = Alignment.End,
        ) { figures() }
    }
}

@Composable
internal fun EntryLine(
    row: EntryRow,
    moneyWidth: Dp,
    ruleIn: Boolean,
    onRuleInFinished: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress by rememberRuleInProgress(play = ruleIn, onFinished = onRuleInFinished)
    val rule = Ledger.colors.rule
    val ink = Ledger.colors.ruleStrong
    val layoutDirection = LocalLayoutDirection.current
    val spoken = entryDescription(row)
    val settle = with(LocalDensity.current) { 6.dp.toPx() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = stringResource(R.string.a11y_edit_entry), onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .moneyColumnRule(rule, moneyWidth, layoutDirection)
            .drawBehind {
                // The hairline under the entry. While ruling in it draws left to right in the
                // stronger rule ink, then rests as a hairline.
                val y = size.height - 0.5.dp.toPx()
                val width = size.width * progress
                val startX = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                val color = if (progress < 1f) ink else rule
                drawLine(color, Offset(startX, y), Offset(startX + width, y), 1.dp.toPx())
            }
            .padding(horizontal = PageMargin, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        EntryText(row, Modifier.weight(1f).padding(end = PageMargin))
        Column(
            modifier = Modifier
                .width(moneyWidth)
                .graphicsLayer {
                    alpha = 0.35f + 0.65f * progress
                    translationY = (1f - progress) * settle
                },
            horizontalAlignment = Alignment.End,
        ) {
            EntryAmount(row)
        }
    }
}

@Composable
internal fun EntryText(row: EntryRow, modifier: Modifier = Modifier) {
    val isTransfer = row.type == TransactionType.TRANSFER
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!isTransfer) {
                Icon(
                    imageVector = CategoryIcons.forKey(row.categoryIconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = if (isTransfer) {
                    stringResource(R.string.entry_transfer_title, row.targetAccountName.orEmpty())
                } else {
                    row.categoryName.orEmpty()
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (isTransfer) Ledger.colors.transfer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!row.note.isNullOrBlank()) {
            Text(
                text = row.note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            text = row.accountName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
internal fun EntryAmount(row: EntryRow) {
    when (row.type) {
        TransactionType.EXPENSE -> AmountLine(
            figure = MoneyFormat.MINUS + MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
            currencyCode = row.currencyCode,
            color = Ledger.colors.moneyOut,
        )
        TransactionType.INCOME -> AmountLine(
            figure = MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
            currencyCode = row.currencyCode,
            color = Ledger.colors.moneyIn,
        )
        TransactionType.TRANSFER -> {
            val targetMinor = row.targetAmountMinor
            val targetCode = row.targetCurrencyCode
            if (row.isCrossCurrencyTransfer && targetMinor != null && targetCode != null) {
                AmountLine(
                    figure = MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
                    currencyCode = row.currencyCode,
                    color = Ledger.colors.transfer,
                )
                AmountLine(
                    figure = MoneyFormat.ARROW + " " + MoneyFormat.unsigned(targetMinor, targetCode),
                    currencyCode = targetCode,
                    color = Ledger.colors.transfer,
                )
            } else {
                AmountLine(
                    figure = MoneyFormat.ARROW + " " + MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
                    currencyCode = row.currencyCode,
                    color = Ledger.colors.transfer,
                )
            }
        }
    }
}

/** A figure in the money column with its currency code set small after it. */
@Composable
internal fun AmountLine(figure: String, currencyCode: String, color: Color, small: Boolean = false) {
    FitWidth(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = figure,
                style = if (small) MaterialTheme.typography.bodyMedium else Ledger.type.amount,
                color = color,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = currencyCode,
                style = Ledger.type.currency,
                color = color,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

@Composable
internal fun entryDescription(row: EntryRow): String {
    val resources = LocalResources.current
    return when (row.type) {
        TransactionType.TRANSFER -> {
            val sent = MoneyFormat.spokenSigned(resources, row.amountMinor, row.currencyCode)
            val targetMinor = row.targetAmountMinor
            val targetCode = row.targetCurrencyCode
            if (row.isCrossCurrencyTransfer && targetMinor != null && targetCode != null) {
                stringResource(
                    R.string.a11y_entry_transfer_fx,
                    sent,
                    row.accountName,
                    row.targetAccountName.orEmpty(),
                    MoneyFormat.spokenSigned(resources, targetMinor, targetCode),
                )
            } else {
                stringResource(R.string.a11y_entry_transfer, sent, row.accountName, row.targetAccountName.orEmpty())
            }
        }
        else -> {
            val signed = if (row.type == TransactionType.EXPENSE) -row.amountMinor else row.amountMinor
            val amount = MoneyFormat.spokenSigned(resources, signed, row.currencyCode)
            val title = row.categoryName.orEmpty()
            if (row.note.isNullOrBlank()) {
                stringResource(R.string.a11y_entry, amount, title, row.accountName)
            } else {
                stringResource(R.string.a11y_entry_note, amount, title, row.accountName, row.note)
            }
        }
    }
}

/** "Sat 12 Dec", with the year only when it is not the current one. */
internal fun dayLabel(epochDay: Long, currentYear: Int, locale: Locale): String {
    val date = LocalDate.ofEpochDay(epochDay)
    val skeleton = if (date.year == currentYear) "EEEdMMM" else "EEEdMMMy"
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return DateTimeFormatter.ofPattern(pattern, locale).format(date)
}


/** The money column: 40% of the row inside the margins on a phone, capped at 200dp × font scale. */
internal fun moneyColumnWidth(pageWidth: Dp, fontScale: Float): Dp =
    minOf((pageWidth - PageMargin * 2) * 0.40f, 200.dp * fontScale)
