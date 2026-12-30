package com.rawatube.app

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Leaves a record behind when the app dies.
 *
 * RawaTube had no crash reporting at all: a crash closed the app and the next launch looked
 * exactly like a normal one, so "it closes by itself" was impossible to diagnose without a
 * PC and adb. This writes the stack trace to a small file in the app's own storage and
 * keeps the previous one, so the next start can show or share what happened.
 *
 * Nothing leaves the device: the file sits in filesDir and is only read on request.
 */
object CrashLog {

    private const val TAG = "CrashLog"
    private const val DIR = "crash"
    private const val CURRENT = "last_crash.txt"
    private const val PREVIOUS = "previous_crash.txt"
    private const val MAX_BYTES = 96 * 1024

    /** The last crash written, or null when the app has not crashed since install. */
    fun lastReport(context: Context): String? = runCatching {
        val file = File(dir(context), CURRENT)
        if (!file.isFile || file.length() == 0L) return null
        file.readText().takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(dir(context), CURRENT).delete() }
    }

    /**
     * Chains onto whatever handler is already installed (the platform's, or a debugger's),
     * so writing the file never swallows the normal crash handling.
     */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun dir(context: Context): File =
        File(context.filesDir, DIR).apply { runCatching { mkdirs() } }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val folder = dir(context)
        val current = File(folder, CURRENT)
        // Keep exactly one previous crash: two files are enough to tell "it happened once"
        // from "it keeps happening", and the folder can never grow without a bound.
        if (current.isFile && current.length() > 0L) {
            runCatching { current.copyTo(File(folder, PREVIOUS), overwrite = true) }
        }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val trace = Log.getStackTraceString(error)
        val text = buildString {
            append("RawaTube ").append(BuildConfig.VERSION_NAME).append('\n')
            append(stamp).append("  thread=").append(thread.name).append('\n')
            append("Android ").append(android.os.Build.VERSION.RELEASE)
            append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(") ")
            append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append('\n')
            append(trace.take(MAX_BYTES))
        }
        current.writeText(text)
    }
}
