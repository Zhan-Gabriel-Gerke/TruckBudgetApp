package com.truckbudget.app.ui.theme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.data.settings.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ThemeUiState(
    /** `null` until the stored setting has been read; the system setting is used meanwhile. */
    val themeMode: ThemeMode?,
)

@HiltViewModel
class ThemeViewModel @Inject constructor(
    userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    val uiState: StateFlow<ThemeUiState> = userPreferencesRepository.userPreferences
        .map { preferences -> ThemeUiState(themeMode = preferences.themeMode) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ThemeUiState(themeMode = null),
        )
}
