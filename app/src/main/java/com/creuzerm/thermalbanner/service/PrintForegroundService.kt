package com.creuzerm.thermalbanner.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.creuzerm.thermalbanner.MainActivity

/**
 * Foreground service + partial wake lock so long 10-32 ft banner prints over Bluetooth/USB
 * continue uninterrupted when the user locks the screen, switches apps, or closes the app's screen.
 * The print itself belongs to [PrintExecutionHost].
 */
class PrintForegroundService : Service() {

    private data class Shown(val title: String, val percent: Int, val detail: String?)

    private var wakeLock: PowerManager.WakeLock? = null
    private var lastKeptAwakeAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ThermalBanner:PrintWakeLock")?.apply {
            setReferenceCounted(false)
        }
        keepAwake()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            PrintExecutionHost.get(this).cancelPrint()
            stopSelf()
            return START_NOT_STICKY
        }

        synchronized(lock) {
            val notification = buildNotification(shown ?: Shown("Printing to Thermal Printer", 0, null))
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
            starting = false
            if (shown == null) stopSelf() else running = this
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        synchronized(lock) { if (running === this) running = null }
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        super.onDestroy()
    }

    /**
     * Holds the CPU for the next [WAKE_LOCK_MS]. Every progress update renews it, so it lasts as long
     * as the print does, but a print that hangs cannot drain the battery for ever.
     */
    private fun keepAwake() {
        val now = SystemClock.elapsedRealtime()
        if (lastKeptAwakeAt != 0L && now - lastKeptAwakeAt < WAKE_LOCK_RENEW_MS) return
        lastKeptAwakeAt = now
        runCatching { wakeLock?.acquire(WAKE_LOCK_MS) }
    }

    private fun showUpdate(next: Shown) {
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                ?.notify(NOTIFICATION_ID, buildNotification(next))
        }
    }

    private fun ensureChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Thermal Print Jobs",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress for continuous banner, fan-fold, and label printing"
                }
            )
        }
    }

    private fun buildNotification(content: Shown): Notification {
        val (title, progressPercent, detailText) = content
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PrintForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val contentText = detailText?.takeIf { it.isNotBlank() }
            ?: if (progressPercent > 0) "$progressPercent% streamed" else "Streaming raster data..."

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(contentText)
            .setProgress(100, progressPercent.coerceIn(0, 100), progressPercent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "thermal_print_jobs"
        private const val NOTIFICATION_ID = 8321
        private const val ACTION_CANCEL = "com.creuzerm.thermalbanner.CANCEL_PRINT"
        private const val WAKE_LOCK_MS = 25 * 60 * 1000L
        private const val WAKE_LOCK_RENEW_MS = 60 * 1000L

        private val lock = Any()
        private var running: PrintForegroundService? = null
        private var starting = false
        private var shown: Shown? = null

        /**
         * Starts the service, or updates its notification if it is already up. Android may refuse to
         * start a service once the app's screen is closed, so updates never go through a new start.
         */
        fun startOrUpdate(
            context: Context,
            title: String,
            progressFraction: Float,
            detailText: String? = null
        ) {
            val next = Shown(title, (progressFraction * 100f).toInt().coerceIn(0, 100), detailText)
            synchronized(lock) {
                val changed = next != shown
                shown = next
                val service = running
                if (service != null) {
                    service.keepAwake()
                    if (changed) service.showUpdate(next)
                } else if (!starting) {
                    starting = runCatching {
                        context.startForegroundService(Intent(context, PrintForegroundService::class.java))
                    }.isSuccess
                }
            }
        }

        fun stop(context: Context) {
            synchronized(lock) {
                shown = null
                running = null
                // Android crashes an app that stops a foreground service before it has come up;
                // onStartCommand sees that nothing is shown any more and stops it then.
                if (!starting) {
                    runCatching { context.stopService(Intent(context, PrintForegroundService::class.java)) }
                }
            }
        }
    }
}
