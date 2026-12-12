package com.truckbudget.app.ui.settings

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.R

/** Wires SAF, ContentResolver, and the strong-biometric activity bridge to the stateless page. */
@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val authenticator = remember(context) {
        StrongBiometricAuthenticator(context.applicationContext)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) {
            viewModel.onDocumentPickerCancelled(SettingsOperation.EXPORT)
        } else {
            viewModel.exportTo(context.contentResolver, uri)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) {
            viewModel.onDocumentPickerCancelled(SettingsOperation.IMPORT)
        } else {
            viewModel.importFrom(context.contentResolver, uri)
        }
    }

    val enablePromptTitle = stringResource(R.string.settings_biometric_enable_prompt_title)
    val disablePromptTitle = stringResource(R.string.settings_biometric_disable_prompt_title)
    val promptSubtitle = stringResource(R.string.settings_biometric_prompt_subtitle)
    val cancel = stringResource(R.string.action_cancel)

    SettingsScreen(
        state = state,
        actions = SettingsActions(
            onThemeChange = viewModel::setThemeMode,
            onCurrencyChange = viewModel::setDefaultCurrency,
            onBiometricChange = biometricChange@{ enabled ->
                if (!viewModel.beginBiometricChange(enabled)) return@biometricChange
                val activity = context.findFragmentActivity()
                if (activity == null) {
                    viewModel.onBiometricUnavailable(BiometricAvailability.UNSUPPORTED)
                    return@biometricChange
                }
                val availability = authenticator.availability()
                if (availability != BiometricAvailability.AVAILABLE) {
                    viewModel.onBiometricUnavailable(availability)
                    return@biometricChange
                }
                runCatching {
                    authenticator.authenticate(
                        activity = activity,
                        title = if (enabled) enablePromptTitle else disablePromptTitle,
                        subtitle = promptSubtitle,
                        negativeButtonText = cancel,
                    ) { result ->
                        when (result) {
                            BiometricPromptResult.Success ->
                                viewModel.onBiometricAuthenticationSucceeded(enabled)
                            BiometricPromptResult.Cancelled ->
                                viewModel.onBiometricAuthenticationCancelled()
                            BiometricPromptResult.Failed ->
                                viewModel.onBiometricAuthenticationFailed()
                        }
                    }
                }.onFailure { viewModel.onBiometricAuthenticationFailed() }
            },
            onExport = {
                if (viewModel.requestExport()) {
                    runCatching { exportLauncher.launch(viewModel.suggestedBackupFileName()) }
                        .onFailure { viewModel.onDocumentLaunchFailed(SettingsOperation.EXPORT) }
                }
            },
            onImport = viewModel::requestImport,
            onImportConfirmed = {
                if (viewModel.confirmImport()) {
                    runCatching { importLauncher.launch(arrayOf("application/json")) }
                        .onFailure { viewModel.onDocumentLaunchFailed(SettingsOperation.IMPORT) }
                }
            },
            onImportDismissed = viewModel::dismissImportConfirmation,
            onOpenBiometricSettings = {
                val enroll = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Intent(android.provider.Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                        android.provider.Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                        BiometricManager.Authenticators.BIOMETRIC_STRONG,
                    )
                } else {
                    Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                }
                runCatching { context.startActivity(enroll) }.onFailure {
                    runCatching {
                        context.startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS))
                    }
                }
            },
        ),
        modifier = modifier,
    )
}
