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
import androidx.core.app.NotificationCompat
import com.creuzerm.thermalbanner.MainActivity

object PrintExecutionHost {
    @Volatile
    var onCancelRequested: (() -> Unit)? = null
}

/**
 * Foreground service + partial wake lock so long 10-32 ft banner prints over Bluetooth/USB
 * continue uninterrupted when the user locks the screen or switches apps.
 */
class PrintForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ThermalBanner:PrintWakeLock")?.apply {
            setReferenceCounted(false)
            runCatching { acquire(25 * 60 * 1000L) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            PrintExecutionHost.onCancelRequested?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Printing to Thermal Printer"
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
        val detail = intent?.getStringExtra(EXTRA_DETAIL)
        val notification = buildNotification(title, progress, detail)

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
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        super.onDestroy()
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

    private fun buildNotification(title: String, progressPercent: Int, detailText: String? = null): Notification {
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
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PROGRESS = "progress"
        private const val EXTRA_DETAIL = "detail"

        fun startOrUpdate(
            context: Context,
            title: String,
            progressFraction: Float,
            detailText: String? = null
        ) {
            val intent = Intent(context, PrintForegroundService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_PROGRESS, (progressFraction * 100f).toInt().coerceIn(0, 100))
                if (detailText != null) {
                    putExtra(EXTRA_DETAIL, detailText)
                }
            }
            runCatching {
                context.startForegroundService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, PrintForegroundService::class.java))
            }
        }
    }
}
