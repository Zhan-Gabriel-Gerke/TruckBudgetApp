package com.truckbudget.app.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.backup.BackupCounts
import com.truckbudget.app.data.backup.BackupService
import com.truckbudget.app.data.backup.ImportResult
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.data.settings.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The one operation Settings is waiting for. Document-picker time is included for backups. */
enum class SettingsOperation {
    EXPORT,
    IMPORT,
    BIOMETRIC,
}

/** A persistent, readable result on the relevant part of the page. */
sealed interface SettingsNotice {
    data class ExportSucceeded(val counts: BackupCounts) : SettingsNotice
    data class ImportSucceeded(val counts: BackupCounts) : SettingsNotice
    data object ExportCancelled : SettingsNotice
    data object ImportCancelled : SettingsNotice
    data object ExportFailed : SettingsNotice
    data class ImportFailed(val failure: ImportResult.Failure) : SettingsNotice
    data object PreferenceSaveFailed : SettingsNotice
    data object BiometricSaveFailed : SettingsNotice
    data object BiometricAuthenticationFailed : SettingsNotice
    data class BiometricUnavailable(val availability: BiometricAvailability) : SettingsNotice
    data class BiometricLockChanged(val enabled: Boolean) : SettingsNotice
}

data class SettingsUiState(
    val isLoading: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultCurrencyCode: String = "USD",
    val biometricLockEnabled: Boolean = false,
    val operation: SettingsOperation? = null,
    val showImportConfirmation: Boolean = false,
    val notice: SettingsNotice? = null,
) {
    val isBusy: Boolean get() = operation != null
}

private data class LocalSettingsState(
    val operation: SettingsOperation? = null,
    val showImportConfirmation: Boolean = false,
    val notice: SettingsNotice? = null,
)

/**
 * Preferences and manual backup for the settings destination. Every document operation runs
 * through [BackupService]; no database file is opened or copied here. Only a successful strong
 * biometric authentication is allowed to reach [UserPreferencesRepository.setBiometricLockEnabled].
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val backupService: BackupService,
) : ViewModel() {

    private val local = MutableStateFlow(LocalSettingsState())

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.userPreferences,
        local,
    ) { stored, local ->
        SettingsUiState(
            isLoading = false,
            themeMode = stored.themeMode,
            defaultCurrencyCode = stored.defaultCurrencyCode,
            biometricLockEnabled = stored.biometricLockEnabled,
            operation = local.operation,
            showImportConfirmation = local.showImportConfirmation,
            notice = local.notice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun suggestedBackupFileName(): String = backupService.suggestedFileName()

    fun setThemeMode(themeMode: ThemeMode) {
        if (!canChangePreference() || themeMode == uiState.value.themeMode) return
        viewModelScope.launch {
            try {
                preferences.setThemeMode(themeMode)
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                showNotice(SettingsNotice.PreferenceSaveFailed)
            }
        }
    }

    fun setDefaultCurrency(currencyCode: String) {
        if (!canChangePreference() || currencyCode == uiState.value.defaultCurrencyCode) return
        viewModelScope.launch {
            try {
                preferences.setDefaultCurrencyCode(currencyCode)
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                showNotice(SettingsNotice.PreferenceSaveFailed)
            }
        }
    }

    /** Starts a request only when the page is idle. The caller must then authenticate strongly. */
    fun beginBiometricChange(enabled: Boolean): Boolean {
        if (!canChangePreference() || enabled == uiState.value.biometricLockEnabled) return false
        local.update {
            it.copy(operation = SettingsOperation.BIOMETRIC, notice = null)
        }
        return true
    }

    /** The only path that writes the lock flag, called by the biometric success callback. */
    fun onBiometricAuthenticationSucceeded(enabled: Boolean) {
        if (local.value.operation != SettingsOperation.BIOMETRIC) return
        viewModelScope.launch {
            try {
                preferences.setBiometricLockEnabled(enabled)
                local.update {
                    it.copy(
                        operation = null,
                        notice = SettingsNotice.BiometricLockChanged(enabled),
                    )
                }
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                local.update {
                    it.copy(operation = null, notice = SettingsNotice.BiometricSaveFailed)
                }
            }
        }
    }

    /** User cancellation is an idle outcome, not an error and never changes the preference. */
    fun onBiometricAuthenticationCancelled() {
        finishBiometricWithoutChange(null)
    }

    fun onBiometricAuthenticationFailed() {
        finishBiometricWithoutChange(SettingsNotice.BiometricAuthenticationFailed)
    }

    fun onBiometricUnavailable(availability: BiometricAvailability) {
        finishBiometricWithoutChange(SettingsNotice.BiometricUnavailable(availability))
    }

    private fun finishBiometricWithoutChange(notice: SettingsNotice?) {
        if (local.value.operation != SettingsOperation.BIOMETRIC) return
        local.update { it.copy(operation = null, notice = notice) }
    }

    /** @return true when the caller should launch `CreateDocument("application/json")`. */
    fun requestExport(): Boolean {
        if (!canStartDocumentOperation()) return false
        local.update { it.copy(operation = SettingsOperation.EXPORT, notice = null) }
        return true
    }

    /** Import always confirms destructive replacement before its document picker opens. */
    fun requestImport() {
        if (!canStartDocumentOperation()) return
        local.update { it.copy(showImportConfirmation = true, notice = null) }
    }

    fun dismissImportConfirmation() {
        local.update { it.copy(showImportConfirmation = false) }
    }

    /** @return true when the caller should launch `OpenDocument` for JSON. */
    fun confirmImport(): Boolean {
        if (!local.value.showImportConfirmation || local.value.operation != null) return false
        local.update {
            it.copy(showImportConfirmation = false, operation = SettingsOperation.IMPORT)
        }
        return true
    }

    /** A null activity result clears only the matching operation; it is never a failure. */
    fun onDocumentPickerCancelled(operation: SettingsOperation) {
        if (operation !in setOf(SettingsOperation.EXPORT, SettingsOperation.IMPORT)) return
        if (local.value.operation != operation) return
        val notice = if (operation == SettingsOperation.EXPORT) {
            SettingsNotice.ExportCancelled
        } else {
            SettingsNotice.ImportCancelled
        }
        local.update { it.copy(operation = null, notice = notice) }
    }

    fun onDocumentLaunchFailed(operation: SettingsOperation) {
        if (local.value.operation != operation) return
        val notice = if (operation == SettingsOperation.EXPORT) {
            SettingsNotice.ExportFailed
        } else {
            SettingsNotice.ImportFailed(ImportResult.ReadFailed("No document picker"))
        }
        local.update { it.copy(operation = null, notice = notice) }
    }

    fun exportTo(contentResolver: ContentResolver, uri: Uri) {
        if (local.value.operation != SettingsOperation.EXPORT) return
        viewModelScope.launch {
            try {
                val counts = backupService.export(contentResolver, uri)
                local.update {
                    it.copy(operation = null, notice = SettingsNotice.ExportSucceeded(counts))
                }
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                local.update {
                    it.copy(operation = null, notice = SettingsNotice.ExportFailed)
                }
            }
        }
    }

    fun importFrom(contentResolver: ContentResolver, uri: Uri) {
        if (local.value.operation != SettingsOperation.IMPORT) return
        viewModelScope.launch {
            val result = try {
                backupService.import(contentResolver, uri)
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                ImportResult.ReadFailed(error.toString())
            }
            val notice = when (result) {
                is ImportResult.Success -> SettingsNotice.ImportSucceeded(result.counts)
                is ImportResult.Failure -> SettingsNotice.ImportFailed(result)
            }
            local.update { it.copy(operation = null, notice = notice) }
        }
    }

    private fun canChangePreference(): Boolean =
        !uiState.value.isLoading && local.value.operation == null

    private fun canStartDocumentOperation(): Boolean =
        !uiState.value.isLoading && local.value.operation == null &&
            !local.value.showImportConfirmation

    private fun showNotice(notice: SettingsNotice) {
        local.update { it.copy(notice = notice) }
    }
}
