package com.raddstream.app.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.raddstream.app.BuildConfig
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.models.CrashReportWire
import java.io.File
import kotlinx.coroutines.delay

/**
 * Automatic crash report upload (29 Dec 2026).
 *
 * Queue = the crash files [CrashRecorder] already writes, plus a
 * native-exit record read on next launch via ApplicationExitInfo
 * (SIGSEGV/OOM/system kill never reach the JVM handler). A report
 * leaves the queue only on a server 2xx; offline or failed sends
 * retry with backoff this launch and again next launch.
 *
 * Privacy: no account, install id, device id, title, query, URL
 * path or token. Only app version, Android SDK, coarse device
 * class, thread name, sanitized stack and sanitized breadcrumbs.
 * Consent gate: sends only when analytics consent is accepted;
 * a declined answer deletes the queue instead of sending it.
 */
object CrashReportUploader {

    private const val SENT_FILE = "crash-sent.txt"
    private const val NATIVE_SEEN_FILE = "crash-native-seen.txt"
    private const val MAX_STACK_CHARS = 24_000
    private const val MAX_BREADCRUMB_LINES = 100

    suspend fun flush(context: Context, apiProvider: ApiProvider) {
        runCatching {
            if (!Telemetry.consentAccepted) {
                // Unanswered keeps the queue for a later yes; the
                // settings decline path clears reports itself.
                return
            }
            val reports = pendingReports(context)
            for (report in reports) {
                var landed = false
                for (attempt in 0..2) {
                    landed = runCatching {
                        apiProvider.current().reportCrash(report.wire).isSuccessful
                    }.getOrDefault(false)
                    if (landed) break
                    delay(2_000L * (attempt + 1))
                }
                if (landed) markSent(context, report.key) else return
            }
        }
    }

    internal data class Pending(val key: String, val wire: CrashReportWire)

    internal fun pendingReports(context: Context): List<Pending> {
        val sent = readLines(File(context.filesDir, SENT_FILE)).toSet()
        val out = mutableListOf<Pending>()
        for (file in CrashRecorder.listReports(context).reversed()) {
            if (file.name in sent) continue
            val text = CrashRecorder.readReport(file) ?: continue
            out += Pending(file.name, wireFromCrashFile(text))
        }
        nativeExitReport(context)?.let { (key, wire) ->
            if (key !in sent) out += Pending(key, wire)
        }
        return out.take(10)
    }

    internal fun wireFromCrashFile(text: String): CrashReportWire {
        val lines = text.lines()
        val time = lines.firstOrNull { it.startsWith("time=") }
            ?.removePrefix("time=")?.toLongOrNull() ?: 0L
        val thread = lines.firstOrNull { it.startsWith("thread=") }
            ?.removePrefix("thread=")?.take(80) ?: "unknown"
        val sep = lines.indexOf("---")
        val crumbs = if (sep > 0) {
            lines.subList(0, sep).filter { it.startsWith("  ") }
                .map { CrashRecorder.sanitizeBreadcrumb(it.trim()) }
                .takeLast(MAX_BREADCRUMB_LINES)
        } else {
            emptyList()
        }
        val stack = if (sep >= 0) {
            lines.drop(sep + 1).joinToString("\n")
        } else {
            text
        }
        return CrashReportWire(
            kind = "jvm",
            crashTimeMs = time,
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            androidSdk = Build.VERSION.SDK_INT,
            deviceClass = Telemetry.deviceClass,
            thread = thread,
            stack = sanitizeStack(stack),
            breadcrumbs = crumbs,
        )
    }

    /** Native death (SIGSEGV etc.) from the previous process, if any. */
    private fun nativeExitReport(context: Context): Pair<String, CrashReportWire>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE)
                as? ActivityManager ?: return null
            val info = manager.getHistoricalProcessExitReasons(
                context.packageName, 0, 5,
            ).firstOrNull {
                it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    it.reason == ApplicationExitInfo.REASON_CRASH ||
                    it.reason == ApplicationExitInfo.REASON_ANR ||
                    it.reason == ApplicationExitInfo.REASON_LOW_MEMORY
            } ?: return null
            val key = "native-${info.timestamp}"
            val seen = readLines(File(context.filesDir, NATIVE_SEEN_FILE))
            if (key in seen) return null
            val crumbs = CrashRecorder.readBreadcrumbs(context)
                ?.lines()?.filter { it.isNotBlank() }
                ?.map { CrashRecorder.sanitizeBreadcrumb(it) }
                ?.takeLast(MAX_BREADCRUMB_LINES)
                .orEmpty()
            key to CrashReportWire(
                kind = when (info.reason) {
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native"
                    ApplicationExitInfo.REASON_ANR -> "anr"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory"
                    else -> "crash"
                },
                crashTimeMs = info.timestamp,
                appVersion = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                androidSdk = Build.VERSION.SDK_INT,
                deviceClass = Telemetry.deviceClass,
                thread = "process-exit status=${info.status}",
                stack = sanitizeStack(info.description ?: "no description"),
                breadcrumbs = crumbs,
            )
        }.getOrNull()
    }

    internal fun sanitizeStack(raw: String): String =
        raw.lines().joinToString("\n") { CrashRecorder.sanitizeBreadcrumb(it) }
            .take(MAX_STACK_CHARS)

    private fun markSent(context: Context, key: String) {
        runCatching {
            File(context.filesDir, SENT_FILE).appendText(key + "\n")
            if (key.startsWith("native-")) {
                File(context.filesDir, NATIVE_SEEN_FILE).appendText(key + "\n")
            }
        }
    }

    private fun readLines(file: File): List<String> = runCatching {
        if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
    }.getOrDefault(emptyList())
}
