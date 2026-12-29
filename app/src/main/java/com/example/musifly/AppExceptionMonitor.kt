package com.example.musifly

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide crash and error recorder.
 *
 * Uncaught exceptions are persisted synchronously to [logFile] before being delegated to the
 * previously installed handler, so the full stack trace survives process death. Handled errors
 * (network failures, player errors, equalizer failures, ...) can also be recorded with [record]
 * so they are visible from the hidden diagnostics screen.
 */
object AppExceptionMonitor {
    private const val LOG_FILE_NAME = "crash_logs.txt"
    private const val MAX_LOG_BYTES = 512 * 1024L
    private const val MAX_RECORDED_ENTRIES = 4_000

    private val lock = Any()
    private val installed = AtomicBoolean(false)
    @Volatile private var logFile: File? = null
    @Volatile private var previousHandler: Thread.UncaughtExceptionHandler? = null

    /** Installs the global uncaught exception handler. Safe to call multiple times. */
    fun init(context: Context) {
        val appContext = context.applicationContext
        if (logFile == null) {
            synchronized(lock) {
                if (logFile == null) {
                    logFile = File(appContext.filesDir, LOG_FILE_NAME)
                }
            }
        }
        if (!installed.compareAndSet(false, true)) return
        val existing = Thread.getDefaultUncaughtExceptionHandler()
        if (existing === UncaughtHandler) {
            installed.set(true)
            return
        }
        previousHandler = existing
        Thread.setDefaultUncaughtExceptionHandler(UncaughtHandler)
    }

    private object UncaughtHandler : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            // Never let logging failures mask the original crash.
            runCatching {
                writeEntry(throwable, source = "uncaught:${thread.name}", threadName = thread.name)
            }
            val previous = previousHandler
            if (previous != null && previous !== this) {
                previous.uncaughtException(thread, throwable)
            } else {
                // Preserve default platform behavior when no handler was installed before us.
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    /** Records a handled exception so it can be inspected on the hidden crash-log screen. */
    fun record(throwable: Throwable, source: String = "") {
        runCatching { writeEntry(throwable, source, threadName = Thread.currentThread().name) }
    }

    /** Returns the current log contents, newest at the bottom, or an empty string. */
    fun readLogs(): String = synchronized(lock) {
        val file = logFile ?: return ""
        if (!file.exists()) return@synchronized ""
        runCatching { file.readText() }.getOrDefault("")
    }

    /** Clears persisted logs. Returns true if the file is empty afterwards. */
    fun clearLogs(): Boolean = synchronized(lock) {
        val file = logFile ?: return true
        runCatching {
            file.writeText("")
            true
        }.getOrDefault(false)
    }

    fun logFile(context: Context): File = File(context.applicationContext.filesDir, LOG_FILE_NAME)

    private fun writeEntry(throwable: Throwable, source: String, threadName: String) {
        val context = MusiflyApplication.appContextOrNull()
        val file = logFile ?: context?.let { File(it.filesDir, LOG_FILE_NAME) } ?: return
        val timestamp = DATE_FORMAT.get()?.format(Date()) ?: Date().toString()
        val stackTrace = StringWriter().also { writer ->
            PrintWriter(writer).use { printWriter -> throwable.printStackTrace(printWriter) }
        }.toString()
        val header = buildString {
            appendLine("===== Musifly error $timestamp =====")
            if (source.isNotBlank()) appendLine("Source: $source")
            appendLine("Thread: $threadName")
            appendLine(
                "Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
            )
        }
        val entry = header + stackTrace + "\n\n"
        synchronized(lock) {
            runCatching {
                val parent = file.parentFile
                if (parent != null && !parent.exists()) parent.mkdirs()
                val currentSize = if (file.exists()) file.length() else 0L
                if (currentSize + entry.length > MAX_LOG_BYTES) {
                    // Keep the newest half of the existing log so storage stays bounded.
                    val existing = if (file.exists()) file.readText() else ""
                    val keepFrom = (existing.length - (MAX_LOG_BYTES / 2).toInt()).coerceAtLeast(0)
                    val trimmed = existing.substring(keepFrom)
                    val firstHeader = trimmed.indexOf("===== Musifly error")
                    file.writeText(if (firstHeader > 0) trimmed.substring(firstHeader) else trimmed)
                }
                file.appendText(entry)
                // Bound entry count too, in case thousands of tiny handled errors are recorded.
                if (file.length() > MAX_LOG_BYTES) {
                    val lines = file.readLines()
                    val start = (lines.size - MAX_RECORDED_ENTRIES).coerceAtLeast(0)
                    file.writeText(lines.subList(start, lines.size).joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    private val DATE_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }
}
