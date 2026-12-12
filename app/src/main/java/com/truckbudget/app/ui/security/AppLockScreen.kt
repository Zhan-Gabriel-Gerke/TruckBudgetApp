package com.truckbudget.app.ui.security

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.Gap
import com.truckbudget.app.ui.common.HairlineRule
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.theme.Ledger

/** The only page visible while the session is locked; no ledger content is composed behind it. */
@Composable
fun AppLockScreen(
    state: AppLockUiState,
    onUnlock: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unavailable = state.error == AppLockError.UNAVAILABLE
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(PageMargin),
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = Ledger.colors.ruleStrong,
                    modifier = Modifier.size(28.dp),
                )
                Gap(24.dp)
                Text(
                    text = stringResource(
                        if (unavailable) R.string.app_lock_unavailable_title else R.string.app_lock_title,
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Gap(12.dp)
                HairlineRule()
                Gap(12.dp)
                Text(
                    text = stringResource(
                        if (unavailable) R.string.app_lock_unavailable_body else R.string.app_lock_body,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.error == AppLockError.AUTHENTICATION_FAILED) {
                    Gap(12.dp)
                    Text(
                        text = stringResource(R.string.app_lock_authentication_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Gap(24.dp)
                Button(
                    onClick = onUnlock,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.heightIn(min = 52.dp),
                ) {
                    Text(stringResource(R.string.app_lock_unlock))
                }
                if (unavailable) {
                    TextButton(
                        onClick = onOpenSecuritySettings,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.settings_open_security_settings))
                    }
                }
            }
        }
    }
}
