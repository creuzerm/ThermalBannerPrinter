package com.creuzerm.thermalbanner

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.service.PrintExecutionHost
import com.creuzerm.thermalbanner.service.PrintForegroundService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The notification and wake lock that keep a print going while no screen is open. */
@RunWith(AndroidJUnit4::class)
class PrintForegroundServiceTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private var up: ServiceController<PrintForegroundService>? = null

    @Before
    fun setUp() {
        // Whatever an earlier test left half started.
        PrintForegroundService.stop(app)
        bringUp().destroy()
        while (shadowOf(app).nextStartedService != null) Unit
        while (shadowOf(app).nextStoppedService != null) Unit
    }

    @After
    fun tearDown() {
        PrintForegroundService.stop(app)
        up?.destroy()
    }

    /** What Android does some time after startForegroundService. */
    private fun bringUp() = Robolectric.buildService(PrintForegroundService::class.java, Intent()).create().startCommand(0, 1)

    private fun notificationText() =
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.last()
            .extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test
    fun progress_updatesTheNotificationWithoutStartingTheServiceAgain() {
        PrintForegroundService.startOrUpdate(app, "Printing", 0f)
        PrintForegroundService.startOrUpdate(app, "Printing", 0.01f)
        assertNotNull(shadowOf(app).nextStartedService)
        up = bringUp()
        PrintForegroundService.startOrUpdate(app, "Printing", 0.42f)
        assertNull("Android may refuse a start once the screen is closed", shadowOf(app).nextStartedService)
        assertEquals("42% streamed", notificationText())
    }

    @Test
    fun wakeLock_lastsAsLongAsThePrintKeepsMoving_andIsReleasedAtTheEnd() {
        PrintForegroundService.startOrUpdate(app, "Printing", 0f)
        up = bringUp()
        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        repeat(6) { // an hour, well past the 25 minutes that used to be the limit
            ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
            shadowOf(android.os.Looper.getMainLooper()).idle()
            PrintForegroundService.startOrUpdate(app, "Printing", 0.5f)
            assertTrue(wakeLock.isHeld)
        }
        PrintForegroundService.stop(app)
        assertNotNull(shadowOf(app).nextStoppedService)
        up!!.destroy()
        up = null
        assertFalse(wakeLock.isHeld)
    }

    @Test
    fun stoppingBeforeTheServiceIsUp_waitsForIt_becauseAndroidWouldCrashTheApp() {
        PrintForegroundService.startOrUpdate(app, "Printing", 0f)
        PrintForegroundService.stop(app)
        assertNull(shadowOf(app).nextStoppedService)
        up = bringUp()
        assertTrue("it stops itself as soon as it is up", shadowOf(up!!.get()).isStoppedBySelf)
    }

    @Test
    fun aProgressUpdateThatArrivesJustAfterCancel_doesNotLeaveTheNotificationUp() {
        val host = PrintExecutionHost.get(app)
        val cancelled = CompletableDeferred<Unit>()
        host.launchPrint("Printing") {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { cancelled.await() }
                // What an update does that had passed its "still printing" check when Cancel was tapped.
                PrintForegroundService.startOrUpdate(app, "Printing", 0.5f)
            }
        }
        host.cancelPrint()
        cancelled.complete(Unit)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        up = bringUp()
        assertTrue("nothing is printing, so it stops itself", shadowOf(up!!.get()).isStoppedBySelf)
    }
}
