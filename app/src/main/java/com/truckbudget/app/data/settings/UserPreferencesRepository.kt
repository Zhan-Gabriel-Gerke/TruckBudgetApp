package com.truckbudget.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Where the app takes its light or dark appearance from. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** User-level settings. Stored in Preferences DataStore, never in SharedPreferences. */
data class UserPreferences(
    val themeMode: ThemeMode,
    /** ISO 4217 code used by default when no other currency is chosen. */
    val defaultCurrencyCode: String,
    val biometricLockEnabled: Boolean,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    /** Emits the current settings, falling back to the defaults if storage fails to be read. */
    val userPreferences: Flow<UserPreferences> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]
                    ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
                    ?: DEFAULT_THEME_MODE,
                defaultCurrencyCode = prefs[Keys.DEFAULT_CURRENCY_CODE] ?: DEFAULT_CURRENCY_CODE,
                biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK_ENABLED] ?: false,
            )
        }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setDefaultCurrencyCode(currencyCode: String) {
        dataStore.edit { prefs -> prefs[Keys.DEFAULT_CURRENCY_CODE] = currencyCode }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.BIOMETRIC_LOCK_ENABLED] = enabled }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_CURRENCY_CODE = stringPreferencesKey("default_currency_code")
        val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
    }

    private companion object {
        val DEFAULT_THEME_MODE = ThemeMode.SYSTEM
        const val DEFAULT_CURRENCY_CODE = "USD"
    }
}
