package com.creuzerm.thermalbanner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.printservice.PrintService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Catches a broken manifest in seconds instead of at the CI APK check. */
@RunWith(AndroidJUnit4::class)
class AppManifestContractTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun appNeverAsksForInternetAccess() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions.orEmpty().contains("android.permission.INTERNET"))
    }

    @Test
    fun printServiceIsRegisteredAndProtected() {
        val service = context.packageManager
            .queryIntentServices(Intent(PrintService.SERVICE_INTERFACE).setPackage(context.packageName), 0)
            .single().serviceInfo
        assertEquals("android.permission.BIND_PRINT_SERVICE", service.permission)
        assertTrue(service.exported)
    }

    @Test
    fun otherAppsCanSharePicturesPdfsAndText() {
        for (type in listOf("image/png", "application/pdf", "text/plain")) {
            val matches = context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_SEND).setType(type).setPackage(context.packageName), 0
            )
            assertTrue("Cannot share $type", matches.isNotEmpty())
        }
    }
}
