package com.raddstream.app.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.raddstream.app.BuildConfig
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.models.CrashReportWire
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Automatic crash report upload (29 Dec 2026, completeness pass 30 Dec).
 *
 * Queue = the crash files [CrashRecorder] already writes, plus native /
 * ANR / low-memory exit records read on next launch via
 * ApplicationExitInfo (those deaths never reach the JVM handler). A
 * report leaves the queue only on a server receipt with ok==true
 * parsed from the response body (a bare 2xx — captive portal, proxy
 * page — keeps it queued) or a permanent 4xx —
 * a poison report the server will never accept must not block every
 * later report forever); offline/transient failures retry with backoff
 * this launch and again next launch.
 *
 * Dedupe/fingerprint: every report gets a stable fingerprint (kind +
 * exception class + top frames, line numbers and message numbers
 * stripped). Identical fingerprints in the queue collapse into ONE
 * upload carrying `occurrences=N`; the same fingerprint already sent
 * for the same versionCode within [SUPPRESS_WINDOW_MS] is suppressed
 * locally (counted, and the count rides the next upload after the
 * window or a version change) — a crash loop never becomes spam, and
 * the backend groups by the `meta fingerprint=… screen=…` breadcrumb
 * that heads every upload. A JVM crash also appears as a
 * REASON_CRASH process exit; that twin is recognised by timestamp and
 * never uploaded twice.
 *
 * Privacy: no account, install id, device id, title, query, URL
 * path or token. Only app version, Android SDK, coarse device
 * class, thread name, sanitized stack and sanitized breadcrumbs —
 * stamped at crash time, not upload time. Consent gate: sends only
 * when analytics consent is accepted AND the crash happened at/after
 * the grant stamp (Telemetry.consentGrantedAtMs); declined or
 * unanswered (default-OFF) consent deletes the queue instead of
 * sending it (Telemetry.refresh). A crash recorded while the toggle
 * showed OFF therefore never uploads after a later yes — neither via
 * the queue (purged while not granted) nor via the toggle-before-
 * refresh race (expired by the stamp filter in pendingReports).
 */
object CrashReportUploader {

    private const val SENT_FILE = "crash-sent.txt"
    private const val NATIVE_SEEN_FILE = "crash-native-seen.txt"
    private const val FINGERPRINT_FILE = "crash-fingerprints.txt"
    private const val NATIVE_WATERMARK_FILE = "crash-native-watermark.txt"
    private const val MAX_STACK_CHARS = 24_000
    private const val MAX_BREADCRUMB_LINES = 100
    private const val MAX_GROUPS_PER_FLUSH = 10
    private const val SUPPRESS_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    private const val JVM_EXIT_TWIN_WINDOW_MS = 120_000L
    private const val MAX_TRACE_BYTES = 64 * 1024

    /** Serialises flushes: launch + consent-accept can race. */
    private val flushMutex = Mutex()

    suspend fun flush(context: Context, apiProvider: ApiProvider) {
        flushWith(context) { wire ->
            val response = apiProvider.current().reportCrash(wire)
            // duplicate==true still carries ok==true: the server
            // already has this exact crash, so it counts as landed.
            // An unparseable body throws out of Retrofit and lands
            // in the transient-failure path below, never as sent.
            CrashSendResult(
                code = response.code(),
                receiptOk = response.isSuccessful &&
                    response.body()?.ok == true,
            )
        }
    }

    /** One send attempt: HTTP status + whether the receipt said ok. */
    internal data class CrashSendResult(
        val code: Int,
        val receiptOk: Boolean = false,
    )

    /** Landed only on 2xx AND a parsed ok==true receipt. */
    internal fun isLanded(result: CrashSendResult): Boolean =
        result.code in 200..299 && result.receiptOk

    /**
     * The queue drain, with the send as a seam (tests drive it with a
     * fake sender; production passes the Retrofit call). [sender]
     * returns the HTTP status plus receipt-ok; throwing means
     * transient failure. A 2xx without ok==true is retryable:
     * queue kept, no fingerprint suppression, never permanent-drop.
     */
    internal suspend fun flushWith(
        context: Context,
        sender: suspend (CrashReportWire) -> CrashSendResult,
    ) {
        flushMutex.withLock {
            try {
                if (!Telemetry.consentAccepted) return
                // Drain in rounds: one pendingReports() call caps at
                // MAX_GROUPS_PER_FLUSH, but the queue can hold more
                // (10 JVM files + native exits). Without rounds the
                // remainder waited for the next launch/consent/network
                // trigger, which may never come this session.
                var rounds = 0
                while (rounds < 4) {
                    rounds++
                    val batch = pendingReports(context)
                    if (batch.isEmpty()) break
                    for (report in batch) {
                        var landed = false
                        var permanent = false
                        for (attempt in 0..2) {
                            // Consent can be withdrawn mid-flush; the
                            // decline also deletes the queue on disk, but
                            // this in-memory copy must stop too.
                            if (!Telemetry.consentAccepted) return
                            val result = try {
                                sender(report.wire)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                CrashSendResult(code = -1)
                            }
                            when {
                                isLanded(result) -> landed = true
                                isPermanentHttp(result.code) ->
                                    permanent = true
                            }
                            if (landed || permanent) break
                            if (attempt < 2) delay(2_000L * (attempt + 1))
                        }
                        when {
                            landed -> {
                                markSent(context, report.keys)
                                recordFingerprintSent(
                                    context, report.fingerprint, report.wire.versionCode,
                                )
                            }
                            // Poison report: drop it (and suppress its
                            // fingerprint) so later reports are not
                            // blocked behind it on every launch.
                            permanent -> {
                                markSent(context, report.keys)
                                recordFingerprintSent(
                                    context, report.fingerprint, report.wire.versionCode,
                                )
                            }
                            // Transient: keep this and everything behind
                            // it queued for the next launch, in order.
                            else -> return
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                // Cancellation is not a transient send failure: the
                // old runCatching swallowed it and flush returned as
                // if it had finished, breaking structured concurrency
                // for every caller scope.
                throw cancelled
            } catch (_: Throwable) {
                // Best-effort queue drain: never crash the caller.
            }
        }
    }

    /**
     * 4xx this report will never be accepted with on retry: the payload
     * itself is refused (400/413/422...). 408/429 are transient, and
     * 401/403/404/405 say the ROUTE is missing or gated — a backend
     * deploy/config flaw, not a poison report — so those stay queued
     * for a later launch instead of being dropped and fingerprint-
     * suppressed for 7 days. (Route is POST-only, so a GET 404 is
     * expected and proves nothing; backend receipt verified live
     * 31 Dec 2026.)
     */
    internal fun isPermanentHttp(code: Int): Boolean =
        code in 400..499 && code !in setOf(401, 403, 404, 405, 408, 429)

    internal data class Pending(
        val key: String,
        val wire: CrashReportWire,
        val keys: List<String> = listOf(key),
        val fingerprint: String = fingerprintFor(wire.kind, wire.stack),
        val screen: String = "unknown",
        val occurrences: Int = 1,
    )

    /**
     * The upload queue, oldest first, grouped by fingerprint.
     * Side effect, by design: groups whose fingerprint was already
     * sent for this versionCode inside the suppress window are
     * marked sent here and counted as suppressed instead of uploaded.
     */
    internal fun pendingReports(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Pending> {
        val sent = readLines(File(context.filesDir, SENT_FILE)).toSet()
        val raw = mutableListOf<Pending>()
        val jvmCrashTimes = mutableListOf<Long>()
        for (file in CrashRecorder.listReports(context).reversed()) {
            val text = CrashRecorder.readReport(file) ?: continue
            val wire = wireFromCrashFile(text)
            if (wire.crashTimeMs > 0) jvmCrashTimes += wire.crashTimeMs
            if (file.name in sent) continue
            raw += Pending(
                key = file.name,
                wire = wire,
                screen = metaValue(text, "screen") ?: screenFromBreadcrumbs(wire.breadcrumbs),
            )
        }
        raw += nativeExitReports(context, sent, jvmCrashTimes)

        // Consent boundary: while consent is accepted, only crashes
        // at/after the grant stamp may upload. Anything older was
        // recorded while the toggle showed OFF (default-unanswered or
        // declined) and is expired here — file deleted / native exit
        // marked seen — so no later grant can resurrect it. This is
        // the race-proof half of the fix: toggling ON before the
        // launch refresh purged the queue still cannot send a
        // pre-grant crash, because the stamp was written with the
        // answer itself. Unknown crash time (0) or an absent stamp
        // fail closed. While consent is not accepted the queue is
        // returned as-is for inspection; flush() gates the send and
        // Telemetry.refresh purges it.
        val eligible = if (Telemetry.consentAccepted) {
            val grantedAtMs = Telemetry.consentGrantedAtMs
            val (keep, expire) = raw.partition {
                isConsentEligible(it.wire.crashTimeMs, grantedAtMs)
            }
            expire.forEach { report ->
                report.keys.forEach { key ->
                    if (!key.startsWith("native-")) {
                        CrashRecorder.deleteQueuedReport(context, key)
                    }
                }
                markSent(context, report.keys)
            }
            keep
        } else {
            raw
        }

        val ledger = readFingerprintLedger(context)
        val out = mutableListOf<Pending>()
        for (group in groupByFingerprint(eligible)) {
            val entry = ledger[group.fingerprint]
            val suppressedRecently = entry != null &&
                entry.versionCode == group.wire.versionCode &&
                nowMs - entry.lastSentMs in 0 until SUPPRESS_WINDOW_MS
            if (suppressedRecently) {
                markSent(context, group.keys)
                bumpSuppressed(context, group.fingerprint, group.occurrences)
            } else {
                val totalOccurrences = group.occurrences + (entry?.suppressed ?: 0)
                out += group.copy(
                    occurrences = totalOccurrences,
                    wire = group.wire.copy(
                        breadcrumbs = listOf(
                            metaBreadcrumb(group, totalOccurrences),
                        ) + group.wire.breadcrumbs.take(MAX_BREADCRUMB_LINES - 1),
                    ),
                )
            }
        }
        return out.take(MAX_GROUPS_PER_FLUSH)
    }

    /**
     * Upload eligibility against the consent grant stamp: the crash
     * must be provably at/after the moment the viewer said yes. A
     * missing stamp (0) or unknown crash time (0) is never eligible.
     */
    internal fun isConsentEligible(
        crashTimeMs: Long,
        consentGrantedAtMs: Long,
    ): Boolean = consentGrantedAtMs > 0 && crashTimeMs >= consentGrantedAtMs

    internal fun metaBreadcrumb(group: Pending, occurrences: Int): String =
        "meta fingerprint=${group.fingerprint} screen=${group.screen} " +
            "kind=${group.wire.kind} occurrences=$occurrences"

    /** Collapse identical fingerprints into one upload, oldest first. */
    internal fun groupByFingerprint(raw: List<Pending>): List<Pending> {
        val byFingerprint = LinkedHashMap<String, Pending>()
        for (pending in raw) {
            val existing = byFingerprint[pending.fingerprint]
            byFingerprint[pending.fingerprint] = if (existing == null) {
                pending
            } else {
                existing.copy(
                    keys = existing.keys + pending.keys,
                    occurrences = existing.occurrences + pending.occurrences,
                )
            }
        }
        return byFingerprint.values.toList()
    }

    /**
     * Stable issue identity: kind + exception/cause classes + top
     * frames with file/line stripped, so the same bug at a shifted
     * line, or with different numbers in its message, groups together
     * while a different bug does not. Native/ANR/low-memory stacks
     * have no frames; their first lines are digit/address-normalised.
     */
    internal fun fingerprintFor(kind: String, stack: String): String {
        val lines = stack.lines().map { it.trim() }.filter { it.isNotBlank() }
        val classes = lines
            .filter { !it.startsWith("at ") }
            .mapNotNull { line ->
                Regex("""^(?:Caused by:\s*)?([A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)+)""")
                    .find(line)?.groupValues?.get(1)
                    ?.takeIf { it.contains('.') && !it.startsWith("meta ") }
            }
            .take(3)
        val frames = lines
            .filter { it.startsWith("at ") }
            .map { line ->
                line.removePrefix("at ").substringBefore('(').trim()
            }
            .let { all ->
                val head = all.take(8)
                val firstApp = all.firstOrNull { it.startsWith("com.raddstream.") }
                if (firstApp != null && firstApp !in head) head + firstApp else head
            }
        val basis = if (classes.isNotEmpty() || frames.isNotEmpty()) {
            (listOf(kind) + classes + frames).joinToString("\n")
        } else {
            (listOf(kind) + lines.take(12).map { normalizeVolatile(it) })
                .joinToString("\n")
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(basis.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun normalizeVolatile(line: String): String = line
        .replace(Regex("""0x[0-9a-fA-F]+"""), "0x#")
        .replace(Regex("""\b\d+\b"""), "#")
        .take(160)

    internal fun wireFromCrashFile(text: String): CrashReportWire {
        val lines = text.lines()
        val time = metaValue(text, "time")?.toLongOrNull() ?: 0L
        val thread = metaValue(text, "thread")?.take(80) ?: "unknown"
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
        // Crash-time facts when the file carries them (30 Dec files);
        // older files fall back to the current build, as before.
        return CrashReportWire(
            kind = metaValue(text, "kind")?.takeIf { it.isNotBlank() } ?: "jvm",
            crashTimeMs = time,
            appVersion = metaValue(text, "version_name")
                ?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME,
            versionCode = metaValue(text, "version_code")?.toIntOrNull()
                ?: BuildConfig.VERSION_CODE,
            androidSdk = metaValue(text, "android_sdk")?.toIntOrNull()
                ?: Build.VERSION.SDK_INT,
            deviceClass = metaValue(text, "device_class")
                ?.takeIf { it.isNotBlank() } ?: Telemetry.deviceClass,
            thread = CrashRecorder.sanitizeBreadcrumb(thread),
            stack = sanitizeStack(stack),
            breadcrumbs = crumbs,
        )
    }

    private fun metaValue(text: String, name: String): String? =
        text.lines().firstOrNull { it.startsWith("$name=") }
            ?.removePrefix("$name=")?.trim()

    internal fun screenFromBreadcrumbs(crumbs: List<String>): String {
        val screenLine = crumbs.lastOrNull {
            it.contains(" screen ") || it.contains("screen-resume ")
        } ?: return "unknown"
        return screenLine.substringAfter(" screen ", "")
            .ifBlank { screenLine.substringAfter("screen-resume ", "") }
            .substringBefore(' ').take(80).ifBlank { "unknown" }
    }

    /**
     * The dead process's trail only: everything before the most
     * recent launch marker belongs to the process that died; the
     * marker and after it are this launch and would mislead replay.
     */
    internal fun trimToPreviousProcess(lines: List<String>): List<String> {
        val marker = lines.indexOfLast {
            it.contains("launch: process-start") ||
                it.contains("launch: crash handlers installed")
        }
        // Marker at 0 means the file was trimmed to this launch:
        // the dead process's trail is gone, so the answer is empty —
        // returning `lines` attached THIS launch's trail to the
        // previous death.
        return if (marker >= 0) lines.subList(0, marker) else lines
    }

    /**
     * Native/ANR/low-memory deaths (and handler-less JVM crashes)
     * from previous processes, newest history first from the system,
     * returned oldest first. Every unseen exit is queued — not just
     * the newest, which used to starve older deaths forever.
     */
    private fun nativeExitReports(
        context: Context,
        sent: Set<String>,
        jvmCrashTimes: List<Long>,
    ): List<Pending> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE)
                as? ActivityManager ?: return emptyList()
            val seen = readLines(File(context.filesDir, NATIVE_SEEN_FILE)).toSet()
            // Not-granted watermark: exits at/before the last
            // decline/unanswered purge never queue again, even after
            // a later accept
            // (clearQueue deletes the seen ledger, so without this
            // the system exit history resurrects pre-decline deaths).
            val declineWatermarkMs = readNativeWatermark(context)
            // Exits from before the last update belong to an older
            // build; stamping them with this build would lie.
            val lastUpdateMs = runCatching {
                context.packageManager
                    .getPackageInfo(context.packageName, 0).lastUpdateTime
            }.getOrDefault(0L)
            val crumbs = trimToPreviousProcess(
                CrashRecorder.readBreadcrumbs(context)
                    ?.lines()?.filter { it.isNotBlank() }.orEmpty(),
            ).map { CrashRecorder.sanitizeBreadcrumb(it) }
                .takeLast(MAX_BREADCRUMB_LINES)
            val exits = manager.getHistoricalProcessExitReasons(
                context.packageName, 0, 10,
            ).filter {
                it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    it.reason == ApplicationExitInfo.REASON_CRASH ||
                    it.reason == ApplicationExitInfo.REASON_ANR ||
                    it.reason == ApplicationExitInfo.REASON_LOW_MEMORY
            }
            val out = mutableListOf<Pending>()
            for (info in exits) {
                val key = "native-${info.timestamp}-${info.reason}"
                val legacyKey = "native-${info.timestamp}"
                if (key in seen || legacyKey in seen || key in sent) continue
                if (info.timestamp <= declineWatermarkMs) continue
                if (info.timestamp < lastUpdateMs) {
                    markNativeSeen(context, key)
                    continue
                }
                // Twin of a JVM crash file: same death, already queued
                // (or sent) with a real stack. Never upload it twice.
                if (info.reason == ApplicationExitInfo.REASON_CRASH &&
                    jvmCrashTimes.any {
                        kotlin.math.abs(it - info.timestamp) <= JVM_EXIT_TWIN_WINDOW_MS
                    }
                ) {
                    markNativeSeen(context, key)
                    continue
                }
                val description = info.description ?: "no description"
                val trace = readExitTrace(info)
                val stack = if (trace.isNullOrBlank()) {
                    description
                } else {
                    description + "\n" + trace
                }
                val wire = CrashReportWire(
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
                    thread = "process-exit status=${info.status} reason=${info.reason}",
                    stack = sanitizeStack(stack),
                    // Trail attached below, newest exit only.
                    breadcrumbs = emptyList(),
                )
                out += Pending(key = key, wire = wire)
            }
            // The durable trail belongs to ONE dead process — the
            // most recent one. Attaching it to every queued exit
            // replayed the newest death's trail under older deaths.
            val newestMs = out.maxOfOrNull { it.wire.crashTimeMs }
            out.map { pending ->
                if (pending.wire.crashTimeMs == newestMs) {
                    pending.copy(
                        wire = pending.wire.copy(breadcrumbs = crumbs),
                        screen = screenFromBreadcrumbs(crumbs),
                    )
                } else {
                    pending
                }
            }.sortedBy { it.wire.crashTimeMs }
        }.getOrDefault(emptyList())
    }

    /**
     * ANR thread dump / native tombstone text, capped. Binary
     * tombstones decode as garbage; mostly-non-printable reads are
     * dropped rather than uploaded as noise.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun readExitTrace(info: ApplicationExitInfo): String? =
        runCatching {
            val stream = info.traceInputStream ?: return null
            val bytes = stream.use { input ->
                val buffer = ByteArray(MAX_TRACE_BYTES)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            }
            if (bytes.isEmpty()) return null
            val printable = bytes.count {
                it == '\n'.code.toByte() || it == '\t'.code.toByte() ||
                    it.toInt() in 32..126
            }
            if (printable.toDouble() / bytes.size < 0.9) return null
            String(bytes, Charsets.UTF_8)
        }.getOrNull()

    internal fun sanitizeStack(raw: String): String =
        raw.lines().joinToString("\n") { CrashRecorder.sanitizeBreadcrumb(it) }
            .take(MAX_STACK_CHARS)

    /**
     * Consent not granted (explicit decline or default-OFF
     * unanswered): the whole queue and its ledgers go.
     * One tombstone stays: the decline watermark (a single timestamp,
     * no crash data). Native/ANR/low-memory exits live in the system
     * history, not in our files, so deleting the seen ledger alone
     * let every pre-decline exit re-queue and upload after a later
     * re-accept. Exits at/before the watermark never queue again.
     */
    fun clearQueue(context: Context) {
        runCatching {
            CrashRecorder.clearQueuedReports(context)
            File(context.filesDir, SENT_FILE).delete()
            File(context.filesDir, NATIVE_SEEN_FILE).delete()
            File(context.filesDir, FINGERPRINT_FILE).delete()
            writeDurable(
                File(context.filesDir, NATIVE_WATERMARK_FILE),
                System.currentTimeMillis().toString() + "\n",
            )
        }
    }

    internal fun readNativeWatermark(context: Context): Long =
        readLines(File(context.filesDir, NATIVE_WATERMARK_FILE))
            .firstOrNull()?.toLongOrNull() ?: 0L

    private data class FingerprintEntry(
        val versionCode: Int,
        val lastSentMs: Long,
        val suppressed: Int,
    )

    private fun readFingerprintLedger(
        context: Context,
    ): Map<String, FingerprintEntry> =
        readLines(File(context.filesDir, FINGERPRINT_FILE)).mapNotNull { line ->
            val parts = line.split(' ')
            if (parts.size < 4) return@mapNotNull null
            val version = parts[1].toIntOrNull() ?: return@mapNotNull null
            val sentMs = parts[2].toLongOrNull() ?: return@mapNotNull null
            val suppressed = parts[3].toIntOrNull() ?: 0
            parts[0] to FingerprintEntry(version, sentMs, suppressed)
        }.toMap()

    private fun writeFingerprintLedger(
        context: Context,
        ledger: Map<String, FingerprintEntry>,
    ) {
        runCatching {
            val lines = ledger.entries
                .sortedByDescending { it.value.lastSentMs }
                .take(100)
                .map {
                    "${it.key} ${it.value.versionCode} " +
                        "${it.value.lastSentMs} ${it.value.suppressed}"
                }
            writeDurable(
                File(context.filesDir, FINGERPRINT_FILE),
                lines.joinToString("\n") + if (lines.isEmpty()) "" else "\n",
            )
        }
    }

    internal fun recordFingerprintSent(
        context: Context,
        fingerprint: String,
        versionCode: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val ledger = readFingerprintLedger(context).toMutableMap()
        ledger[fingerprint] = FingerprintEntry(versionCode, nowMs, suppressed = 0)
        writeFingerprintLedger(context, ledger)
    }

    private fun bumpSuppressed(context: Context, fingerprint: String, count: Int) {
        val ledger = readFingerprintLedger(context).toMutableMap()
        val entry = ledger[fingerprint] ?: return
        ledger[fingerprint] = entry.copy(suppressed = entry.suppressed + count)
        writeFingerprintLedger(context, ledger)
    }

    private fun markSent(context: Context, keys: List<String>) {
        runCatching {
            val file = File(context.filesDir, SENT_FILE)
            appendDurable(file, keys.joinToString("\n") + "\n")
            keys.filter { it.startsWith("native-") }
                .forEach { markNativeSeen(context, it) }
            // Bound the ledger: crash files keep only the newest 10
            // and exit history is short, so ancient keys are dead weight.
            val lines = readLines(file)
            if (lines.size > 500) {
                writeDurable(file, lines.takeLast(200).joinToString("\n") + "\n")
            }
        }
    }

    private fun markNativeSeen(context: Context, key: String) {
        runCatching {
            appendDurable(File(context.filesDir, NATIVE_SEEN_FILE), key + "\n")
        }
    }

    /**
     * Ledger writes fsync before returning: the crash file itself is
     * fsynced, but a power loss after a successful upload used to be
     * able to roll back markSent/fingerprint state, re-uploading the
     * same report next launch as if never sent.
     */
    private fun appendDurable(file: File, text: String) {
        java.io.FileOutputStream(file, true).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
    }

    private fun writeDurable(file: File, text: String) {
        java.io.FileOutputStream(file, false).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
    }

    private fun readLines(file: File): List<String> = runCatching {
        if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
    }.getOrDefault(emptyList())
}
