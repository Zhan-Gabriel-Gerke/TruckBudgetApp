package com.truckbudget.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.navigation.AppNavHost
import com.truckbudget.app.ui.security.AppLockError
import com.truckbudget.app.ui.security.AppLockScreen
import com.truckbudget.app.ui.security.AppLockViewModel
import com.truckbudget.app.ui.settings.BiometricAvailability
import com.truckbudget.app.ui.settings.BiometricPromptResult
import com.truckbudget.app.ui.settings.StrongBiometricAuthenticator
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import com.truckbudget.app.ui.theme.ThemeViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var biometricAuthenticator: StrongBiometricAuthenticator

    private val themeViewModel: ThemeViewModel by viewModels()
    private val appLockViewModel: AppLockViewModel by viewModels()
    private var activeBiometricPrompt: BiometricPrompt? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { themeViewModel.uiState.value.themeMode == null }
        enableEdgeToEdge()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appLockViewModel.uiState.collect { maybeShowBiometricPrompt() }
            }
        }

        setContent {
            val themeUiState by themeViewModel.uiState.collectAsStateWithLifecycle()
            val lockUiState by appLockViewModel.uiState.collectAsStateWithLifecycle()

            BudgetTrackerTheme(themeMode = themeUiState.themeMode ?: ThemeMode.SYSTEM) {
                when {
                    // Do not compose account or ledger content before the lock preference is read.
                    !lockUiState.isReady -> Surface(Modifier.fillMaxSize()) {}
                    lockUiState.isLocked -> AppLockScreen(
                        state = lockUiState,
                        onUnlock = appLockViewModel::requestAuthentication,
                        onOpenSecuritySettings = ::openSecuritySettings,
                    )
                    else -> AppNavHost()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appLockViewModel.onAppForegrounded()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            activeBiometricPrompt?.cancelAuthentication()
            activeBiometricPrompt = null
            appLockViewModel.onAppBackgrounded()
        }
        super.onStop()
    }

    private fun maybeShowBiometricPrompt() {
        if (activeBiometricPrompt != null) return
        if (!appLockViewModel.consumeAuthenticationRequest()) return
        if (biometricAuthenticator.availability() != BiometricAvailability.AVAILABLE) {
            appLockViewModel.onAuthenticationFailed(AppLockError.UNAVAILABLE)
            return
        }

        try {
            activeBiometricPrompt = biometricAuthenticator.authenticate(
                activity = this,
                title = getString(R.string.app_lock_prompt_title),
                subtitle = getString(R.string.settings_biometric_prompt_subtitle),
                negativeButtonText = getString(R.string.action_cancel),
            ) { result ->
                activeBiometricPrompt = null
                when (result) {
                    BiometricPromptResult.Success -> appLockViewModel.onAuthenticationSucceeded()
                    BiometricPromptResult.Cancelled -> appLockViewModel.onAuthenticationFailed(error = null)
                    BiometricPromptResult.Failed -> appLockViewModel.onAuthenticationFailed(
                        AppLockError.AUTHENTICATION_FAILED,
                    )
                }
            }
        } catch (_: RuntimeException) {
            activeBiometricPrompt = null
            appLockViewModel.onAuthenticationFailed(AppLockError.AUTHENTICATION_FAILED)
        }
    }

    private fun openSecuritySettings() {
        val enroll = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(android.provider.Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                android.provider.Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            )
        } else {
            Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
        }
        runCatching { startActivity(enroll) }.onFailure {
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }
        }
    }
}
