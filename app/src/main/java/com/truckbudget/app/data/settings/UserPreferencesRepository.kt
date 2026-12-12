package com.truckbudget.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.truckbudget.app.domain.service.CurrencyScale
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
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
    /**
     * Emits the current settings, falling back to the defaults if storage fails to be read. A
     * stored value that is no longer valid (an unknown theme name, or a currency code outside
     * [CurrencyScale]) reads as its default.
     */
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
                defaultCurrencyCode = prefs[Keys.DEFAULT_CURRENCY_CODE]
                    ?.takeIf(CurrencyScale::isValid)
                    ?: DEFAULT_CURRENCY_CODE,
                biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK_ENABLED] ?: false,
            )
        }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = themeMode.name }
    }

    /**
     * The settings as stored right now: the first value of [userPreferences]. Suspends only for
     * the first disk read, typically a few milliseconds, so the UI can wait for the real theme
     * before it draws its first frame instead of starting from [ThemeMode.SYSTEM].
     */
    suspend fun current(): UserPreferences = userPreferences.first()

    /**
     * Stores [currencyCode] as the default currency. Surrounding whitespace and letter case are
     * ignored, so `" eur "` is stored as `EUR`.
     *
     * @throws IllegalArgumentException If the code is not a supported [CurrencyScale] code. The
     *   repositories reject unsupported codes the same way.
     */
    suspend fun setDefaultCurrencyCode(currencyCode: String) {
        val normalized = currencyCode.trim().uppercase(Locale.ROOT)
        require(CurrencyScale.isValid(normalized)) { "Unsupported currency code: $currencyCode" }
        dataStore.edit { prefs -> prefs[Keys.DEFAULT_CURRENCY_CODE] = normalized }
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
