package com.raddstream.app.data

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import com.raddstream.app.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * On-device crash + breadcrumb recorder (1-23 hardening, Dec 2026).
 *
 * Why this exists when Crashlytics and Telemetry already record crashes:
 * neither leaves a readable file on the device. Crashlytics needs network
 * and consent; Telemetry keeps only the LAST crash (`last-crash.txt`) and
 * no breadcrumbs — and its diagnostics bus is in-memory, so the record of
 * what the app did just before the crash dies with the process. The 1-23
 * crash (cold start after a download-only cycle) could not be diagnosed
 * from the device at all: Revyl gives no logcat, and there was no file to
 * read. This recorder writes both halves to `filesDir/crashes/`:
 *
 * - `crash-<timestamp>.txt`: one file per uncaught exception (newest 10
 *   kept), with the time, the thread, the full stack trace, and the
 *   breadcrumb trail.
 * - `breadcrumbs.txt`: the last 50 breadcrumb lines, appended as the app
 *   runs, so a later launch can read what happened even when the process
 *   died without an uncaught exception (an OOM or a system kill leaves no
 *   crash file — the breadcrumbs file is the only trace).
 *
 * Installed AFTER CrashReporting (Crashlytics) and Telemetry, so this
 * handler is outermost: it writes its file first, then chains to the
 * previous handler (Telemetry → Crashlytics → the default killer). The
 * chain is never broken and the process is never left alive in a broken
 * state: with no previous handler, the process is killed outright.
 *
 * Everything here is best-effort and never throws: a recorder that crashes
 * the app while recording a crash is worse than no recorder. Every public
 * entry point is wrapped in `runCatching`.
 */
object CrashRecorder {

    private const val DIR_NAME = "crashes"
    private const val BREADCRUMB_FILE = "breadcrumbs.txt"
    private const val CRASH_PREFIX = "crash-"
    private const val MAX_CRASH_FILES = 10
    private const val MAX_BREADCRUMBS = 100
    private const val MAX_BREADCRUMB_FILE_BYTES = 64L * 1024L

    private val breadcrumbs = ConcurrentLinkedQueue<String>()
    private val breadcrumbFileLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Volatile
    private var installed = false

    /** Last navigation route template (no ids/titles), for the crash file. */
    @Volatile
    var lastScreen: String? = null
        private set

    private var trimCallbacks: ComponentCallbacks2? = null
    @Volatile private var lastTrimBreadcrumbMs: Long = 0L
    @Volatile private var lastTrimLevel: Int = -1

    /** Navigation door (DiagnosticsBus): name the screen, never its arguments. */
    fun noteScreen(route: String?) {
        val clean = route?.let { sanitizeBreadcrumb(it) }?.takeIf { it.isNotBlank() } ?: return
        lastScreen = clean.take(80)
    }

    /**
     * Install the handler. Safe to call twice: the second call is a no-op,
     * so the handler is never wrapped around itself (which would write the
     * crash file twice and chain twice). Must be called after
     * [CrashReporting.install] and [Telemetry.installCrashHandler] — this
     * handler is outermost by design.
     */
    fun install(context: Context) {
        if (installed) return
        installed = true
        appContext = context.applicationContext
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { appContext?.let { writeCrashReport(it, thread, error) } }
            val previous = previousHandler
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
        // Durable launch marker: the first breadcrumb that reaches the
        // FILE, so next launch can cut the trail at the process boundary
        // (a native/ANR/low-memory report must carry the dead process's
        // trail, not this launch's). Build/sdk ride along for replay.
        breadcrumb(
            "launch: process-start build=${BuildConfig.VERSION_CODE} " +
                "version=${BuildConfig.VERSION_NAME} sdk=${Build.VERSION.SDK_INT}",
        )
        registerTrimCallbacks(context.applicationContext)
    }

    /**
     * Low-memory early warning in the trail: a process the system later
     * kills for memory (REASON_LOW_MEMORY, no JVM crash file) still
     * shows the pressure building. Throttled — trim callbacks repeat.
     */
    private fun registerTrimCallbacks(context: Context) {
        if (trimCallbacks != null) return
        val callbacks = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return
                val now = System.currentTimeMillis()
                if (level <= lastTrimLevel && now - lastTrimBreadcrumbMs < 30_000L) return
                lastTrimLevel = level
                lastTrimBreadcrumbMs = now
                breadcrumb("memory: trim level=$level")
            }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
        trimCallbacks = callbacks
        runCatching { context.registerComponentCallbacks(callbacks) }
    }

    /**
     * Restore the previous handler and clear the recorder's state. Used by
     * tests; never called in production (a process that un-installs its
     * crash handler has no business running).
     */
    fun uninstall() {
        if (!installed) return
        installed = false
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        previousHandler = null
        trimCallbacks?.let { cb -> runCatching { appContext?.unregisterComponentCallbacks(cb) } }
        trimCallbacks = null
        lastTrimLevel = -1
        appContext = null
        lastScreen = null
        breadcrumbs.clear()
        lastBreadcrumb = ""
        lastBreadcrumbMs = 0L
    }

    /**
     * One line in the trail leading up to a crash — a launch stage, a
     * ledger load, a download start. Kept in memory (last 50) for the
     * crash file, and appended to `breadcrumbs.txt` so the trail survives
     * a death that never reaches the uncaught-exception handler. A call
     * before [install] still lands in the ring; it only misses the file.
     */
    @Volatile private var lastBreadcrumb: String = ""
    @Volatile private var lastBreadcrumbMs: Long = 0L

    /**
     * Privacy scrub for every breadcrumb, in every build (29 Dec 2026):
     * URLs keep scheme+host only, emails, bearer and key=value secrets,
     * long hex/base64 tokens and file paths never reach the trail.
     * Counts, screen names, action names and host names survive, which
     * is exactly what a crash replay needs.
     */
    internal fun sanitizeBreadcrumb(raw: String): String {
        var s = raw
        // JWT first: its dot-separated segments can each be short enough
        // to slip under the long-token rule below.
        s = s.replace(Regex("""eyJ[A-Za-z0-9_\-]+\.[A-Za-z0-9_\-]+\.[A-Za-z0-9_\-]+"""), "[token]")
        // URLs keep scheme+host only — userinfo, port, path and query
        // (signed-URL secrets live there) never reach the trail.
        s = s.replace(
            Regex("""https?://(?:[^@\s/]+@)?([A-Za-z0-9.\-]+)(?::\d+)?(?:/[^\s)]*)?"""),
            "https://$1/[redacted]",
        )
        // Scheme-less host/path (cdn.example.com/a/b?sig=...) is a URL too.
        s = s.replace(
            Regex("""\b((?:[A-Za-z0-9\-]+\.)+[A-Za-z]{2,})(?::\d+)?/[^\s)]*"""),
            "$1/[redacted]",
        )
        s = s.replace(Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}"""), "[email]")
        s = s.replace(Regex("""(?i)\bbearer\s+[^\s,;]+"""), "bearer=[redacted]")
        // key=value / "key":"value" secrets, incl. signed-URL params.
        // Lookbehind keeps version_code=3996 / screen=player readable.
        s = s.replace(
            Regex(
                """(?i)(?<![A-Za-z0-9_\-])"?(access[_\-]?token|refresh[_\-]?token|id[_\-]?token|""" +
                    """api[_\-]?key|x-amz-signature|x-amz-credential|authorization|password|passwd|""" +
                    """secret|cookie|session|token|handle|stream_id|device_id|install_id|signature|""" +
                    """sig|auth|jwt|credential|private[_\-]?key|key|code)"?\s*[:=]\s*"?[^\s",;}\]]+""",
            ),
            "$1=[redacted]",
        )
        s = s.replace(Regex("""/(?:data|storage|sdcard|home|Users)/[^\s)]+"""), "[path]")
        s = s.replace(Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b"""), "[ip]")
        s = s.replace(Regex("""\b[0-9a-fA-F]{24,}\b"""), "[token]")
        s = s.replace(Regex("""\b[A-Za-z0-9_\-]{40,}\b"""), "[token]")
        return s.replace(Regex("""\s+"""), " ").trim().take(240)
    }

    fun breadcrumb(message: String) {
        val clean = sanitizeBreadcrumb(message)
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        if (clean == lastBreadcrumb && now - lastBreadcrumbMs < 2_000L) return
        lastBreadcrumb = clean; lastBreadcrumbMs = now
        val line = "${timeStamp()} $clean"
        breadcrumbs.add(line)
        while (breadcrumbs.size > MAX_BREADCRUMBS) breadcrumbs.poll()
        val context = appContext ?: return
        runCatching {
            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val file = File(dir, BREADCRUMB_FILE)
            synchronized(breadcrumbFileLock) {
                if (file.exists() && file.length() > MAX_BREADCRUMB_FILE_BYTES) {
                    // Trim, don't grow without bound: keep the last 50 lines
                    // plus this one, so the file stays a trail, not a log.
                    val kept = file.readLines().takeLast(MAX_BREADCRUMBS)
                    file.writeText((kept + line).joinToString("\n") + "\n")
                } else {
                    file.appendText(line + "\n")
                }
            }
        }
    }

    /**
     * A non-fatal exception worth remembering — a corrupt ledger, a failed
     * init that fell back to empty. Recorded as a breadcrumb line, so it
     * rides into the next crash report instead of vanishing into a log.
     */
    /**
     * Handler for long-lived supervisor scopes: one bad background job
     * (a corrupt cache row, a dead socket mid-write) records a
     * breadcrumb instead of taking the whole app down with it.
     * Cancellation is normal lifecycle, never a crash record.
     */
    fun coroutineExceptionHandler(tag: String): CoroutineExceptionHandler =
        CoroutineExceptionHandler { _, error ->
            if (error !is CancellationException) recordCaught(tag, error)
        }

    fun recordCaught(tag: String, throwable: Throwable) {
        breadcrumb("CAUGHT $tag: ${throwable.javaClass.simpleName}: ${throwable.message}")
    }

    /**
     * Write one crash report and prune old ones. The testable seam: the
     * handler above is a one-liner around this, so tests exercise the file
     * without touching the process-wide handler.
     */
    internal fun writeCrashReport(context: Context, thread: Thread, error: Throwable): File? =
        runCatching {
            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
            var file = File(dir, "$CRASH_PREFIX$stamp.txt")
            var suffix = 2
            while (file.exists()) {
                file = File(dir, "$CRASH_PREFIX$stamp-$suffix.txt")
                suffix++
            }
            val memory = runCatching {
                val manager = context.getSystemService(Context.ACTIVITY_SERVICE)
                    as? ActivityManager
                if (manager == null) {
                    null
                } else {
                    val info = ActivityManager.MemoryInfo()
                    manager.getMemoryInfo(info)
                    info
                }
            }.getOrNull()
            file.writeText(buildString {
                appendLine("time=${System.currentTimeMillis()}")
                // Facts AT CRASH TIME, not upload time: an app update
                // between the crash and the next launch must not
                // re-stamp the report with the new build/sdk/device.
                appendLine("kind=jvm")
                appendLine("thread=${thread.name}")
                appendLine("screen=${lastScreen ?: "unknown"}")
                appendLine("version_name=${BuildConfig.VERSION_NAME}")
                appendLine("version_code=${BuildConfig.VERSION_CODE}")
                appendLine("android_sdk=${Build.VERSION.SDK_INT}")
                appendLine("device_class=${Telemetry.deviceClass}")
                appendLine("mem_avail_mb=${(memory?.availMem ?: -1L) / (1024L * 1024L)}")
                appendLine("mem_low=${memory?.lowMemory ?: false}")
                appendLine("breadcrumbs:")
                breadcrumbs.forEach { appendLine("  $it") }
                appendLine("---")
                append(error.stackTraceToString())
            })
            pruneOldReports(dir)
            file
        }.getOrNull()

    /** Crash reports, newest first. Empty when no crash was ever recorded. */
    fun listReports(context: Context): List<File> = runCatching {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.isDirectory) return emptyList()
        dir.listFiles { file -> file.isFile && file.name.startsWith(CRASH_PREFIX) }
            ?.sortedByDescending { it.name }
            .orEmpty()
    }.getOrDefault(emptyList())

    /** One report's text, or null when it cannot be read. */
    fun readReport(file: File): String? = runCatching {
        file.takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** The durable breadcrumb trail, or null when nothing was ever recorded. */
    fun readBreadcrumbs(context: Context): String? = runCatching {
        File(File(context.filesDir, DIR_NAME), BREADCRUMB_FILE)
            .takeIf { it.isFile }
            ?.readText()
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Delete every crash report and the breadcrumb trail. Best-effort. */
    fun clearReports(context: Context) {
        runCatching {
            val dir = File(context.filesDir, DIR_NAME)
            if (dir.isDirectory) dir.listFiles()?.forEach { runCatching { it.delete() } }
            breadcrumbs.clear()
            // Dedupe memory must go with the ring, or re-adding the
            // same line within 2s of a clear silently vanishes.
            lastBreadcrumb = ""
            lastBreadcrumbMs = 0L
        }
    }

    /**
     * Consent decline: delete the QUEUED reports and the durable
     * breadcrumb file, but keep this session's live ring. The ring
     * is not a queued upload — clearing it on every decline refresh
     * (startup refresh included) wiped the trail a later crash in
     * the same session needed, and raced recordCaught breadcrumbs
     * recorded moments before (CI 52625169968). Nothing uploads
     * while declined: flush gates on consent, and the decline
     * deleted every report queued up to that moment. Best-effort.
     */
    fun clearQueuedReports(context: Context) {
        runCatching {
            val dir = File(context.filesDir, DIR_NAME)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }

    private fun pruneOldReports(dir: File) {
        runCatching {
            val files = dir.listFiles { file -> file.isFile && file.name.startsWith(CRASH_PREFIX) }
                ?.sortedByDescending { it.name }
                .orEmpty()
            files.drop(MAX_CRASH_FILES).forEach { runCatching { it.delete() } }
        }
    }

    private fun timeStamp(): String =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
}
