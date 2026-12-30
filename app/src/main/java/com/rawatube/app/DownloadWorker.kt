package com.rawatube.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Keeps unfinished downloads moving after the app itself is gone.
 *
 * The queue only lived in the process: the foreground service was started with START_NOT_STICKY,
 * there was no boot receiver and nothing ran on task removal, so a swipe from recents, a low-memory
 * kill or a reboot left every unfinished download paused until the user opened the app again. The
 * transfers are resumable, which is exactly what makes this cheap to fix.
 *
 * The worker does not re-implement downloading. It brings [Downloads] up, resumes the tasks the
 * user did not pause, and stays alive - as a dataSync foreground worker - until the queue drains
 * or its own time budget runs out, at which point WorkManager retries with backoff.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        // Idempotent: in a cold start this is the same init the Application already ran.
        runCatching { Downloads.init(context) }

        // The saved queue is published a moment after init (restore() runs off the main thread),
        // so an empty list on the first frame means "not yet", not "nothing to do".
        val hadSavedWork = DownloadScheduler.hasSavedWork(context)
        var waited = 0L
        while (Downloads.tasks.isEmpty() && waited < RESTORE_WAIT_MS) {
            if (!hadSavedWork) break
            delay(250)
            waited += 250
        }

        // Resume only what the user did not pause on purpose.
        Downloads.tasks.toList()
            .filter { (it.status == DownloadStatus.Paused && !it.userPaused) || it.status == DownloadStatus.Queued }
            .forEach { runCatching { Downloads.resume(it) } }

        val deadline = System.currentTimeMillis() + MAX_RUN_MS
        var foreground = false
        while (System.currentTimeMillis() < deadline) {
            if (!Downloads.busy) return Result.success()
            if (!foreground) {
                // From here the transfer is a dataSync foreground worker: the system knows why the
                // process must stay alive, and shows the same ongoing notification as the service.
                runCatching { setForeground(foregroundInfo()) }
                foreground = true
            }
            delay(1_000)
        }
        return if (Downloads.busy) Result.retry() else Result.success()
    }

    private fun foregroundInfo(): ForegroundInfo {
        val context = applicationContext
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        I18n.t("download_channel", "Downloads"),
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
        }
        val active = Downloads.tasks.filter {
            it.status == DownloadStatus.Downloading || it.status == DownloadStatus.Processing
        }
        val text = active.firstOrNull()?.title ?: I18n.t("download_preparing", "Preparing download…")
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_rawatube)
            .setContentTitle(I18n.t("download_downloading", "Downloading…"))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, (Downloads.progress * 100).toInt().coerceIn(0, 100), Downloads.progress <= 0f)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 4203
        const val RESTORE_WAIT_MS = 10_000L

        /** One run is bounded; anything left is handed back to WorkManager to retry. */
        const val MAX_RUN_MS = 30 * 60 * 1000L
    }
}

/**
 * Schedules and cancels the download worker. Called from [DownloadService.sync], which already runs
 * on every queue change, so nothing else has to remember to call it.
 */
object DownloadScheduler {

    private const val WORK_NAME = "rawatube-downloads"
    private const val PREFS = "downloads"
    private const val PERSIST_KEY = "tasks"

    /** Enqueues the worker when there is something to finish; cancels it when the queue is idle. */
    fun keepAlive(context: Context?) {
        val ctx = context?.applicationContext ?: return
        runCatching {
            if (!Downloads.busy && !hasSavedWork(ctx)) {
                cancel(ctx)
                return
            }
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                // A failed run (no network, or the system stopping it) retries with backoff
                // instead of dropping the queue on the floor.
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            // KEEP: a worker already running or queued owns the queue; a second one would resume
            // the same tasks twice.
            WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }

    fun cancel(context: Context?) {
        val ctx = context?.applicationContext ?: return
        runCatching { WorkManager.getInstance(ctx).cancelUniqueWork(WORK_NAME) }
    }

    /**
     * True when the saved queue holds a task that was not finished. Read from the store rather
     * than from [Downloads], because at boot the in-memory list has not been restored yet.
     */
    fun hasSavedWork(context: Context): Boolean {
        val raw = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PERSIST_KEY, null)
        }.getOrNull() ?: return false
        if (raw.isBlank() || raw == "[]") return false
        return UNFINISHED.any { raw.contains("\"status\":\"$it\"") }
    }

    private val UNFINISHED = listOf("Queued", "Downloading", "Processing", "Paused")
}

/**
 * Reschedules the queue after a reboot or an app update. Without it a download interrupted by a
 * restart waited for the user to open the app, which is the one thing they are not doing.
 */
class DownloadBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching {
            if (DownloadScheduler.hasSavedWork(context)) DownloadScheduler.keepAlive(context)
        }
    }
}
