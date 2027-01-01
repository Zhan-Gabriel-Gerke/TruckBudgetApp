package com.truckbudget.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.truckbudget.app.R
import com.truckbudget.app.data.backup.BackupCounts
import com.truckbudget.app.data.backup.BackupProblem
import com.truckbudget.app.data.backup.BackupTable
import com.truckbudget.app.data.backup.ImportResult
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.HairlineRule
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.common.messageRes
import com.truckbudget.app.ui.theme.Ledger
import java.util.Locale

private val PageMaxWidth = 840.dp

@Immutable
data class SettingsActions(
    val onThemeChange: (ThemeMode) -> Unit = {},
    val onCurrencyChange: (String) -> Unit = {},
    val onBiometricChange: (Boolean) -> Unit = {},
    val onExport: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onImportConfirmed: () -> Unit = {},
    val onImportDismissed: () -> Unit = {},
    val onOpenBiometricSettings: () -> Unit = {},
)

/** The complete stateless Settings page, in the same ruled page and rail insets as Budgets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                TopAppBar(
                    modifier = Modifier.widthIn(max = PageMaxWidth),
                    title = { Text(stringResource(R.string.settings_title)) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (!state.isLoading) {
                SettingsPage(state, actions)
            }
        }
    }
    if (state.showImportConfirmation) {
        ImportConfirmationDialog(
            onConfirm = actions.onImportConfirmed,
            onDismiss = actions.onImportDismissed,
        )
    }
}

@Composable
private fun SettingsPage(state: SettingsUiState, actions: SettingsActions) {
    val controlsEnabled = !state.isBusy
    LazyColumn(
        modifier = Modifier.widthIn(max = PageMaxWidth).fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "appearance-head") { SectionHead(stringResource(R.string.settings_section_appearance)) }
        item(key = "theme") {
            ThemeRow(state.themeMode, controlsEnabled, actions.onThemeChange)
        }
        item(key = "currency") {
            CurrencyRow(state.defaultCurrencyCode, controlsEnabled, actions.onCurrencyChange)
        }
        if (state.notice == SettingsNotice.PreferenceSaveFailed) {
            item(key = "preference-notice") { SettingsNoticeView(state.notice, actions) }
        }

        item(key = "security-head") { SectionHead(stringResource(R.string.settings_section_security)) }
        item(key = "biometric") {
            BiometricRow(state, controlsEnabled, actions.onBiometricChange)
        }
        if (state.notice != null && state.notice.isSecurityNotice()) {
            item(key = "security-notice") { SettingsNoticeView(state.notice, actions) }
        }

        item(key = "backup-head") { SectionHead(stringResource(R.string.settings_section_backup)) }
        item(key = "backup") {
            BackupRows(state, controlsEnabled, actions)
        }
        if (state.notice != null && state.notice.isBackupNotice()) {
            item(key = "backup-notice") { SettingsNoticeView(state.notice, actions) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeRow(
    selected: ThemeMode,
    enabled: Boolean,
    onSelect: (ThemeMode) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp),
    ) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = stringResource(R.string.settings_theme_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                RuledTab(
                    selected = selected == mode,
                    onClick = { onSelect(mode) },
                    label = stringResource(
                        when (mode) {
                            ThemeMode.SYSTEM -> R.string.settings_theme_system
                            ThemeMode.LIGHT -> R.string.settings_theme_light
                            ThemeMode.DARK -> R.string.settings_theme_dark
                        },
                    ),
                    enabled = enabled,
                )
            }
        }
    }
    HairlineRule()
}

@Composable
private fun CurrencyRow(selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val locale = currentLocale()
    val name = remember(selected, locale) { currencyDisplayName(selected, locale) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.settings_default_currency), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.settings_default_currency_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        val description = stringResource(R.string.settings_currency_choose, selected)
        OutlinedButton(
            onClick = { picking = true },
            enabled = enabled,
            shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
        ) {
            Column(horizontalAlignment = Alignment.End) {
                Text(selected, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (name != selected) {
                    Text(
                        name,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
        }
    }
    HairlineRule()
    if (picking) {
        SettingsCurrencyPickerDialog(
            selected = selected,
            onPick = {
                onSelect(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun BiometricRow(
    state: SettingsUiState,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val authenticating = state.operation == SettingsOperation.BIOMETRIC
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.settings_biometric_lock), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(
                    if (state.biometricLockEnabled) {
                        R.string.settings_biometric_status_on
                    } else {
                        R.string.settings_biometric_status_off
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        OutlinedButton(
            onClick = { onChange(!state.biometricLockEnabled) },
            enabled = enabled,
            shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            if (authenticating) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                stringResource(
                    if (state.biometricLockEnabled) {
                        R.string.settings_biometric_turn_off
                    } else {
                        R.string.settings_biometric_turn_on
                    },
                ),
            )
        }
    }
    HairlineRule()
}

@Composable
private fun BackupRows(state: SettingsUiState, enabled: Boolean, actions: SettingsActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.settings_backup_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = actions.onExport,
                enabled = enabled,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                if (state.operation == SettingsOperation.EXPORT) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.settings_export), maxLines = 2)
            }
            OutlinedButton(
                onClick = actions.onImport,
                enabled = enabled,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                if (state.operation == SettingsOperation.IMPORT) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.settings_import), maxLines = 2)
            }
        }
        Text(
            text = stringResource(R.string.settings_import_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    HairlineRule()
}

@Composable
private fun SectionHead(title: String) {
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = PageMargin).padding(top = 24.dp, bottom = 6.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        HairlineRule(color = Ledger.colors.ruleStrong)
    }
}

@Composable
private fun SettingsNoticeView(notice: SettingsNotice, actions: SettingsActions) {
    val isError = notice.isError()
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        }.padding(horizontal = PageMargin, vertical = 10.dp),
    ) {
        Text(
            text = settingsNoticeText(notice),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) Ledger.colors.moneyOut else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (notice is SettingsNotice.BiometricUnavailable) {
            TextButton(
                onClick = actions.onOpenBiometricSettings,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.settings_open_security_settings)) }
        }
    }
    HairlineRule()
}

private fun SettingsNotice.isSecurityNotice(): Boolean = when (this) {
    SettingsNotice.BiometricSaveFailed,
    SettingsNotice.BiometricAuthenticationFailed,
    is SettingsNotice.BiometricUnavailable,
    is SettingsNotice.BiometricLockChanged,
    -> true
    else -> false
}

private fun SettingsNotice.isBackupNotice(): Boolean = when (this) {
    is SettingsNotice.ExportSucceeded,
    is SettingsNotice.ImportSucceeded,
    SettingsNotice.ExportCancelled,
    SettingsNotice.ImportCancelled,
    SettingsNotice.ExportFailed,
    is SettingsNotice.ImportFailed,
    -> true
    else -> false
}

private fun SettingsNotice.isError(): Boolean = when (this) {
    SettingsNotice.ExportFailed,
    is SettingsNotice.ImportFailed,
    SettingsNotice.PreferenceSaveFailed,
    SettingsNotice.BiometricSaveFailed,
    SettingsNotice.BiometricAuthenticationFailed,
    is SettingsNotice.BiometricUnavailable,
    -> true
    else -> false
}

@Composable
private fun settingsNoticeText(notice: SettingsNotice): String = when (notice) {
    is SettingsNotice.ExportSucceeded -> stringResource(
        R.string.settings_export_success,
        backupCountsText(notice.counts),
    )
    is SettingsNotice.ImportSucceeded -> stringResource(
        R.string.settings_import_success,
        backupCountsText(notice.counts),
    )
    SettingsNotice.ExportCancelled -> stringResource(R.string.settings_export_cancelled)
    SettingsNotice.ImportCancelled -> stringResource(R.string.settings_import_cancelled)
    SettingsNotice.ExportFailed -> stringResource(R.string.settings_export_failed)
    is SettingsNotice.ImportFailed -> importFailureText(notice.failure)
    SettingsNotice.PreferenceSaveFailed -> stringResource(R.string.settings_preference_failed)
    SettingsNotice.BiometricSaveFailed -> stringResource(R.string.settings_biometric_save_failed)
    SettingsNotice.BiometricAuthenticationFailed ->
        stringResource(R.string.settings_biometric_authentication_failed)
    is SettingsNotice.BiometricUnavailable -> stringResource(
        when (notice.availability) {
            BiometricAvailability.NO_HARDWARE -> R.string.settings_biometric_no_hardware
            BiometricAvailability.NONE_ENROLLED -> R.string.settings_biometric_none_enrolled
            BiometricAvailability.HARDWARE_UNAVAILABLE -> R.string.settings_biometric_hw_unavailable
            BiometricAvailability.SECURITY_UPDATE_REQUIRED ->
                R.string.settings_biometric_security_update
            BiometricAvailability.AVAILABLE,
            BiometricAvailability.UNSUPPORTED,
            -> R.string.settings_biometric_unsupported
        },
    )
    is SettingsNotice.BiometricLockChanged -> stringResource(
        if (notice.enabled) R.string.settings_biometric_enabled else R.string.settings_biometric_disabled,
    )
}

@Composable
private fun backupCountsText(counts: BackupCounts): String {
    val accounts = pluralStringResource(R.plurals.backup_accounts_count, counts.accounts, counts.accounts)
    val categories = pluralStringResource(R.plurals.backup_categories_count, counts.categories, counts.categories)
    val entries = pluralStringResource(R.plurals.backup_entries_count, counts.transactions, counts.transactions)
    val budgets = pluralStringResource(R.plurals.backup_budgets_count, counts.monthlyBudgets, counts.monthlyBudgets)
    val repeating = pluralStringResource(R.plurals.backup_recurring_count, counts.recurringRules, counts.recurringRules)
    return stringResource(R.string.backup_counts_format, accounts, categories, entries, budgets, repeating)
}

@Composable
private fun importFailureText(failure: ImportResult.Failure): String = when (failure) {
    is ImportResult.UnsupportedVersion -> stringResource(
        R.string.settings_import_unsupported_version,
        failure.schemaVersion,
    )
    is ImportResult.Malformed -> stringResource(R.string.settings_import_malformed)
    is ImportResult.TooLarge -> stringResource(
        R.string.settings_import_too_large,
        failure.limitBytes / (1024L * 1024L),
    )
    is ImportResult.ReadFailed -> stringResource(R.string.settings_import_read_failed)
    is ImportResult.WriteFailed -> stringResource(R.string.settings_import_write_failed)
    is ImportResult.Invalid -> backupProblemText(failure.problem)
}

@Composable
private fun backupProblemText(problem: BackupProblem): String = when (problem) {
    is BackupProblem.NonPositiveId -> stringResource(
        R.string.settings_import_nonpositive_id,
        stringResource(problem.table.labelRes),
        problem.id,
    )
    is BackupProblem.DuplicateId -> stringResource(
        R.string.settings_import_duplicate_id,
        stringResource(problem.table.labelRes),
        problem.id,
    )
    is BackupProblem.BlankName -> stringResource(
        R.string.settings_import_blank_name,
        stringResource(problem.table.labelRes),
        problem.id,
    )
    is BackupProblem.UnsupportedCurrency -> stringResource(
        R.string.settings_import_unsupported_currency,
        stringResource(problem.table.labelRes),
        problem.id,
        problem.currencyCode,
    )
    is BackupProblem.InvalidTransaction -> stringResource(
        R.string.settings_import_invalid_transaction,
        problem.id,
        stringResource(problem.reason.messageRes),
    )
    is BackupProblem.DateOutOfRange -> stringResource(R.string.settings_import_bad_date, problem.id)
    is BackupProblem.InvalidRecurringRule -> stringResource(
        R.string.settings_import_invalid_recurring,
        problem.id,
        stringResource(problem.reason.messageRes),
    )
    is BackupProblem.InvalidRecurringDate ->
        stringResource(R.string.settings_import_bad_recurring_date, problem.id)
    is BackupProblem.BudgetLimitNotPositive ->
        stringResource(R.string.settings_import_bad_budget_limit, problem.id)
    is BackupProblem.InvalidYearMonth -> stringResource(
        R.string.settings_import_bad_budget_month,
        problem.id,
        problem.yearMonth,
    )
    is BackupProblem.InvalidBudgetCategory -> stringResource(
        R.string.settings_import_bad_budget_category,
        problem.id,
        problem.categoryId,
    )
    is BackupProblem.DuplicateBudgetKey -> stringResource(
        R.string.settings_import_duplicate_budget,
        problem.id,
        problem.categoryId,
        problem.yearMonth,
        problem.currencyCode,
    )
}

private val BackupTable.labelRes: Int
    get() = when (this) {
        BackupTable.ACCOUNTS -> R.string.backup_table_account
        BackupTable.CATEGORIES -> R.string.backup_table_category
        BackupTable.TRANSACTIONS -> R.string.backup_table_transaction
        BackupTable.MONTHLY_BUDGETS -> R.string.backup_table_budget
        BackupTable.RECURRING_RULES -> R.string.backup_table_recurring
    }

/** Destructive replacement is explicit before the SAF import picker can open. */
@Composable
fun ImportConfirmationDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = Ledger.colors.slip,
        title = { Text(stringResource(R.string.settings_import_dialog_title)) },
        text = { Text(stringResource(R.string.settings_import_dialog_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
            ) { Text(stringResource(R.string.settings_import_choose_file)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A searchable picker over only [CurrencyScale.supportedCodes], never arbitrary Locale codes. */
@Composable
private fun SettingsCurrencyPickerDialog(
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = currentLocale()
    val all = remember(locale) {
        CurrencyScale.supportedCodes.sorted().map { code -> code to currencyDisplayName(code, locale) }
    }
    val matches = remember(query, all) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            all
        } else {
            all.filter { (code, name) ->
                code.contains(trimmed, ignoreCase = true) || name.contains(trimmed, ignoreCase = true)
            }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Ledger.colors.slip,
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        ) {
            Column(Modifier.padding(top = 16.dp)) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.currency_search)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
                if (matches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.currency_none, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(PageMargin),
                    )
                }
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(matches, key = { it.first }) { (code, name) ->
                        CurrencyChoice(code, name, code == selected) { onPick(code) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencyChoice(code: String, name: String, selected: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.settings_currency_option, code, name)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = PageMargin, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColumnHead(
            text = code,
            color = if (selected) Ledger.colors.ruleStrong else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun currencyDisplayName(code: String, locale: Locale): String =
    runCatching { java.util.Currency.getInstance(code).getDisplayName(locale) }
        .getOrDefault(code)
