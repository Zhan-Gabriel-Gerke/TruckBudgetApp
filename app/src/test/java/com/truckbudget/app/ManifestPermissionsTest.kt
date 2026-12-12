package com.truckbudget.app

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The app is offline-only, so the permissions it requests are an allowlist, not a list of bans. */
@RunWith(RobolectricTestRunner::class)
class ManifestPermissionsTest {

    @Test
    fun requestedPermissions_areExactlyTheAllowedOnes() {
        val packageManager = ApplicationProvider.getApplicationContext<Context>().packageManager

        val packageInfo = packageManager.getPackageInfo(PACKAGE_NAME, PackageManager.GET_PERMISSIONS)
        val requestedPermissions = packageInfo.requestedPermissions.orEmpty().toSet()

        assertEquals(
            setOf(
                "android.permission.USE_BIOMETRIC",
                "android.permission.USE_FINGERPRINT",
                "com.truckbudget.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            ),
            requestedPermissions,
        )
    }

    private companion object {
        const val PACKAGE_NAME = "com.truckbudget.app"
    }
}
