package com.rawatube.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Keeps downloads alive when the user leaves the app. Without a foreground
 * service Android freezes/kills the process in the background and the
 * download "stops" the moment the user presses Back or Home; with it, the
 * transfer keeps running behind a small ongoing notification.
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    I18n.t("download_channel", "Downloads"),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE) {
            runCatching {
                Downloads.tasks.filter { it.status == DownloadStatus.Downloading }
                    .forEach { Downloads.pause(it) }
            }
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        instance = this
        if (!Downloads.busy) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /**
     * The user swiped the app away. This service is not sticky, so the queue used to stop here
     * until the app was opened again; the worker picks it up instead.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        runCatching { DownloadScheduler.keepAlive(this) }
        super.onTaskRemoved(rootIntent)
    }

    /** Rebuilds the ongoing notification from the current queue state. */
    private fun buildNotification(): android.app.Notification {
        val active = Downloads.tasks.filter {
            it.status == DownloadStatus.Downloading || it.status == DownloadStatus.Processing
        }
        val first = active.firstOrNull()
        val text = when {
            first == null -> I18n.t("download_preparing", "Preparing download…")
            active.size > 1 -> "${first.title} + ${active.size - 1}"
            else -> first.title
        }
        val percent = (Downloads.progress * 100).toInt().coerceIn(0, 100)
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pause = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_rawatube)
            .setContentTitle(I18n.t("download_downloading", "Downloading…"))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, Downloads.progress <= 0f)
            .addAction(0, I18n.t("download_pause", "Pause"), pause)
            .build()
    }

    /** Rebuilds the notification in place; never starts the service again. */
    private fun refreshNow() {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    /**
     * Android 14 caps dataSync foreground services at 6 hours a day. When the system
     * calls this, pause the queue instead of letting it look like a stalled download:
     * the transfers are resumable and the user is told why they stopped.
     */
    override fun onTimeout(startId: Int) {
        runCatching {
            Downloads.tasks.filter {
                it.status == DownloadStatus.Downloading || it.status == DownloadStatus.Processing
            }.forEach { Downloads.pause(it) }
        }
        stopSelf(startId)
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val CHANNEL_ALERTS = "download_alerts"
        private const val NOTIFICATION_ID = 4201
        private const val STOPPED_ID = 4202
        private const val ACTION_PAUSE = "com.rawatube.app.PAUSE_DOWNLOADS"

        /**
         * Tells the user a download stopped. It used to just turn into a "Paused" row in a
         * tab he was not looking at, so a failed download was silent. This is a normal
         * (dismissible) notification, not the ongoing one.
         */
        fun notifyStopped(context: Context?, task: DownloadTask) {
            val ctx = context ?: return
            runCatching {
                val manager = ctx.getSystemService(NotificationManager::class.java) ?: return@runCatching
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ALERTS,
                            I18n.t("download_channel_alerts", "Download alerts"),
                            NotificationManager.IMPORTANCE_DEFAULT,
                        ),
                    )
                }
                if (!androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return@runCatching
                val openApp = PendingIntent.getActivity(
                    ctx,
                    2,
                    Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val notification = NotificationCompat.Builder(ctx, CHANNEL_ALERTS)
                    .setSmallIcon(R.drawable.ic_stat_rawatube)
                    .setContentTitle(I18n.t("download_stopped", "Download stopped"))
                    .setContentText(task.title)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(task.title))
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .build()
                manager.notify(STOPPED_ID, notification)
            }
        }

        /** Set while the service is in the foreground, so the progress path can notify. */
        @Volatile
        private var instance: DownloadService? = null

        /**
         * Called from the download progress path (throttled there). A static hook keeps
         * the notification in step with the transfer without starting the service again.
         */
        fun refreshProgress() {
            instance?.refreshNow()
        }

        /** Start the service while downloads are active; stop it when idle. */
        fun sync(context: Context?) {
            val ctx = context ?: return
            runCatching {
                if (Downloads.busy) {
                    ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
                } else {
                    ctx.stopService(Intent(ctx, DownloadService::class.java))
                }
            }
            // This is the one place that already runs on every queue change, so it is where the
            // WorkManager job that survives a kill or a reboot is kept in step with the queue.
            DownloadScheduler.keepAlive(ctx)
        }
    }
}
