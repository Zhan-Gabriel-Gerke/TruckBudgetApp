package com.truckbudget.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.navigation.AppNavHost
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import com.truckbudget.app.ui.theme.ThemeViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val themeViewModel: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { themeViewModel.uiState.value.themeMode == null }
        enableEdgeToEdge()
        setContent {
            val themeUiState by themeViewModel.uiState.collectAsStateWithLifecycle()

            BudgetTrackerTheme(themeMode = themeUiState.themeMode ?: ThemeMode.SYSTEM) {
                AppNavHost()
            }
        }
    }
}
