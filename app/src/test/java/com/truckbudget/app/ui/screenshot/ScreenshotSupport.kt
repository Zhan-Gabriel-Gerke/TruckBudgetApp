package com.truckbudget.app.ui.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.common.SlipBody
import com.truckbudget.app.ui.common.SlipGrip
import com.truckbudget.app.ui.common.SlipShape
import com.truckbudget.app.ui.navigation.AppNavigationBar
import com.truckbudget.app.ui.navigation.TopLevelDestination
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import com.truckbudget.app.ui.theme.Ledger
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.robolectric.Shadows.shadowOf

/**
 * Registers the host activity of `createComposeRule()` with Robolectric's package manager. The
 * usual way, `ui-test-manifest`, would add that activity to the debug APK; this keeps the app's
 * manifest untouched. Must run before the compose rule (`@get:Rule(order = 0)`).
 */
class ComposeHostActivityRule : TestWatcher() {
    override fun starting(description: Description) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(context, ComponentActivity::class.java)
        val packageManager = shadowOf(context.packageManager)
        packageManager.addActivityIfNotPresent(component)
        packageManager.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }
}

/** The phone the renders use: a 411 x 891 dp portrait screen at xxhdpi. */
const val PHONE = "en-rGB-w411dp-h891dp-xxhdpi"

/** The narrowest common phone: 360 x 780 dp portrait at xxhdpi. */
const val NARROW_PHONE = "en-rGB-w360dp-h780dp-xxhdpi"

/**
 * Where design-review renders go: `<repo>/.impeccable/review/`. Unit tests run with the module
 * directory as working directory, so the repository root is found by walking up to
 * `settings.gradle.kts`.
 */
fun reviewFile(name: String): String {
    var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
    while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
    val root = checkNotNull(dir) { "Repository root not found from ${System.getProperty("user.dir")}" }
    val reviewDir = File(root, ".impeccable/review").apply { mkdirs() }
    return File(reviewDir, name).path
}

/**
 * The app frame as a phone shows it: the theme, the Material navigation bar with [selected]
 * lit, and the page above it. Animations are off so every render is a settled frame.
 */
@Composable
internal fun PhoneFrame(
    selected: TopLevelDestination,
    themeMode: ThemeMode = ThemeMode.LIGHT,
    fontScale: Float = 1f,
    overlay: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        BudgetTrackerTheme(themeMode = themeMode, reduceMotion = true) {
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0),
                    bottomBar = { AppNavigationBar(isSelected = { it == selected }, onSelect = {}) },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) { content() }
                }
                // A modal sheet's window covers the whole screen, navigation bar included.
                overlay?.invoke()
            }
        }
    }
}

/**
 * A slip laid over a dimmed page, as the modal bottom sheet shows it once open: the same shape,
 * slip paper, grip and body that [com.truckbudget.app.ui.common.LedgerSlipSheet] uses. Robolectric
 * cannot settle a real sheet window in a single frame, so the screenshot composes the open state
 * from the same parts.
 */
@Composable
fun SlipOverlay(
    footer: @Composable () -> Unit,
    slip: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(top = 72.dp),
            shape = SlipShape,
            color = Ledger.colors.slip,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column {
                SlipGrip()
                SlipBody(footer = footer, content = slip)
            }
        }
    }
}

@Composable
fun rememberSnackbarHost() = remember { SnackbarHostState() }
