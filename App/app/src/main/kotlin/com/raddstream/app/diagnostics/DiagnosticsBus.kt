package com.raddstream.app.diagnostics

import android.content.Context
import androidx.navigation.NavGraphBuilder
import com.raddstream.app.data.CrashRecorder
import com.raddstream.app.network.ApiOutcome
import kotlinx.coroutines.flow.StateFlow

/**
 * The process-wide diagnostics holder (APP-13, review B-2).
 *
 * Why a holder and not constructor injection everywhere: the record sites
 * are places Hilt cannot reach — `PlaybackService` is a plain
 * `MediaSessionService`, the OkHttp interceptor is a lambda built once per
 * client, and `Telemetry` is a static object. `Telemetry`'s own KDoc says
 * exactly this about its counters. One volatile instance, read everywhere,
 * written in exactly one place: [install] (tests swap it and swap
 * it back). The default instance is [ProblemRingDiagnostics] in
 * every build — problem capture with no screen — because the
 * debug diagnostics screen/script runner was removed on owner
 * order (28 Dec 2026) and a NoOp default left the Host Debug
 * report's `diagnosticsProblems` at 0 on the published APK.
 *
 * [NoOpDiagnostics] remains for tests that want capture off.
 * `isEnabled()` is the debug screen/timeline gate (false in
 * release), NOT a capture gate — never gate a problem record
 * on it. The review's call shape is literal:
 * `DiagnosticsBus.record(...)`.
 */
object DiagnosticsBus {

    /** Set once by the Application; tests swap it and swap it back. */
    @Volatile
    var instance: Diagnostics = ProblemRingDiagnostics()
        private set

    /** The Application's install step. Not for call sites. */
    fun install(diagnostics: Diagnostics) {
        instance = diagnostics
    }

    fun isEnabled(): Boolean = instance.isEnabled()

    val events: StateFlow<List<DiagnosticsEvent>> get() = instance.events

    val sessionId: String get() = instance.sessionId

    val sessionStartedMs: Long get() = instance.sessionStartedMs

    val clockOffsetMs: Long get() = instance.clockOffsetMs

    val counters: StateFlow<Map<String, Long>> get() = instance.counters

    val apiStats: StateFlow<Map<String, ApiEndpointStats>> get() = instance.apiStats

    val postHealth: StateFlow<Map<String, PostHealthStats>> get() = instance.postHealth

    val droppedCount: StateFlow<Long> get() = instance.droppedCount

    fun record(event: DiagnosticsEvent) = instance.record(event)

    /**
     * Every-action debug capture (27 Dec 2026): one door for tap/state
     * actions so Timeline shows what the viewer/app did, not only
     * start/fail/complete. Debug impl sanitizes inside record();
     * release NoOp drops it. Callers pass no URL/token/handle.
     */
    fun recordAction(
        type: DiagnosticsType,
        summary: String,
        detail: String? = null,
        title: String? = null,
        quality: String? = null,
        severity: DiagnosticsSeverity = DiagnosticsSeverity.INFO,
        /** Copy host name when known (28 Dec 2026); null = never guessed. */
        host: String? = null,
    ) {
        // Breadcrumb every action in EVERY build (29 Dec 2026):
        // diagnostics is NoOp in release, so gating on isEnabled()
        // left real users with an empty crash trail. CrashRecorder
        // sanitizes (no URL path, email, token, handle) and dedupes.
        runCatching {
            CrashRecorder.breadcrumb(type.name.lowercase() + " " + summary + " " + (detail ?: ""))
        }
        record(
            DiagnosticsEvent(
                id = 0,
                timestampMs = System.currentTimeMillis(),
                type = type,
                severity = severity,
                summary = summary,
                detail = detail,
                title = title,
                quality = quality,
                host = host,
                timestampNs = System.nanoTime(),
            ),
        )
    }

    /** Screen tap/state row: safe facts only (counts/lengths, never query text). */
    fun recordScreenAction(screen: String, action: String, detail: String? = null) =
        recordAction(DiagnosticsType.APP, "action $screen-$action", detail)

    /**
     * Raw HttpURLConnection door (28 Dec 2026): HelperPack/CodecPack/
     * trailer-duration/CacheCoordinator/failover-probe bypass OkHttp,
     * so the interceptor never saw them. Header NAMES + presence
     * only, status/ttfb/reason — never a URL or header value.
     */
    fun recordRawHttp(
        door: String,
        method: String,
        status: Int?,
        durationMs: Long,
        requestHeaderNames: Collection<String> = emptyList(),
        responseHeaderNames: Collection<String> = emptyList(),
        failureClass: String? = null,
        rangePresent: Boolean = false,
    ) {
        // Problem-only in every build (31 Dec 2026): a raw-HTTP
        // success is INFO, the release ring drops INFO, and
        // recordAction would still breadcrumb it — building and
        // filing successes only wastes caller-thread time. But
        // failures must not gate on isEnabled(): that flag means
        // "debug screen/timeline", which release does not have,
        // and gating on it hid every raw-HTTP failure.
        if (failureClass == null && status != null && status < 400) return
        val (reason, next) = httpReasonNextFallback(status, failureClass)
        recordAction(
            DiagnosticsType.API,
            "[$door] raw-http $method status=${status ?: "none"}",
            "door=$door kind=raw method=$method status=${status ?: "none"} " +
                "ttfbMs=$durationMs durationMs=$durationMs " +
                "reqHeaders=${requestHeaderNames.map { it.lowercase() }.distinct().sorted().joinToString(",").ifBlank { "none" }} " +
                "respHeaders=${responseHeaderNames.map { it.lowercase() }.distinct().sorted().joinToString(",").ifBlank { "none" }} " +
                "range=${if (rangePresent) "yes" else "no"} " +
                "failure=${failureClass ?: "none"} reason=$reason nextFallback=$next",
            severity = if (status != null && status >= 400 || failureClass != null) {
                DiagnosticsSeverity.ERROR
            } else {
                DiagnosticsSeverity.INFO
            },
        )
    }

    /**
     * Background capture (27 Dec 2026): workers/services that swallow
     * failures for retry policy must still leave a timeline row.
     * Error class only — never a raw message (can carry a URL/token).
     */
    fun recordBackground(name: String, phase: String, error: Throwable? = null, detail: String? = null) =
        recordAction(
            DiagnosticsType.APP,
            "background $name $phase",
            listOfNotNull(
                detail,
                error?.let { "error=${it::class.java.simpleName}" },
                error?.cause?.let { "cause=${it::class.java.simpleName}" },
            ).joinToString(" ").ifBlank { null },
            severity = if (error != null) DiagnosticsSeverity.ERROR else DiagnosticsSeverity.INFO,
        )

    /**
     * Player transition breadcrumb (28 Dec 2026): shape /
     * orientation / fullscreen / PiP / start-phase changes, so a
     * player crash or orientation flip can be replayed from the
     * Script runner (`player` command) and the crash trail.
     * Facts only — shape/orientation names, booleans, phase; never
     * a URL, handle or title. recordAction already breadcrumbs.
     */
    fun recordPlayerTransition(
        shape: String,
        orientation: String,
        fullscreen: Boolean,
        inPip: Boolean,
        manual: Boolean,
        startPhase: String,
        detail: String? = null,
    ) {
        recordAction(
            DiagnosticsType.PLAYBACK,
            "player transition shape=$shape orientation=$orientation",
            listOfNotNull(
                "shape=$shape orientation=$orientation fullscreen=$fullscreen " +
                    "pip=$inPip manual=$manual startPhase=$startPhase",
                detail,
            ).joinToString(" "),
        )
    }

    fun recordApi(
        method: String,
        url: String,
        status: Int?,
        durationMs: Long,
        failure: String? = null,
        dateHeader: String? = null,
        outcome: ApiOutcome? = null,
        cause: String? = null,
        emptyBody: Boolean = false,
        detail: String? = null,
        door: String = "api",
        recipeHost: String? = null,
    ) = instance.recordApi(
        method, url, status, durationMs, failure, dateHeader, outcome, cause,
        emptyBody, detail, door, recipeHost,
    )

    // Compiled once: recordNavigation runs per navigation and used
    // to compile both patterns on the caller thread every time.
    private val routeIdRegex = Regex("/[0-9]+(?=/|$)")
    private val routeArgRegex = Regex("\\{[^}]+\\}")

    fun recordNavigation(route: String?) {
        runCatching {
            // Route template only: strip query AND argument values
            // (ids/titles) so the trail names the screen, not content.
            val clean = (route?.substringBefore('?') ?: "none")
                .replace(routeIdRegex, "/{id}")
                .replace(routeArgRegex, "{arg}")
            CrashRecorder.noteScreen(clean)
            CrashRecorder.breadcrumb("screen " + clean.take(120))
        }
        instance.recordNavigation(route)
    }

    fun recordPlayback(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String? = null,
        quality: String? = null,
        detail: String? = null,
        error: String? = null,
        durationMs: Long? = null,
        host: String? = null,
    ) {
        runCatching { CrashRecorder.breadcrumb("playback " + summary + " " + (detail ?: "")) }
        instance.recordPlayback(severity, summary, title, quality, detail, error, durationMs, host)
    }

    fun recordDownload(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String? = null,
        quality: String? = null,
        detail: String? = null,
        error: String? = null,
        host: String? = null,
    ) {
        runCatching { CrashRecorder.breadcrumb("download " + summary + " " + (detail ?: "")) }
        instance.recordDownload(severity, summary, title, quality, detail, error, host)
    }

    fun recordPostHealth(
        postId: String,
        title: String?,
        outcome: PostHealthOutcome,
        cause: String?,
    ) = instance.recordPostHealth(postId, title, outcome, cause)

    fun recordCrash(trace: String?) = instance.recordCrash(trace)

    fun recordCounter(name: String, value: Long = 1L) = instance.recordCounter(name, value)

    fun addDestination(builder: NavGraphBuilder, onBackClick: () -> Unit) =
        instance.addDestination(builder, onBackClick)

    fun clear() = instance.clear()

    fun snapshot(): List<DiagnosticsEvent> = instance.snapshot()

    fun persist(context: Context) = instance.persist(context)

    fun loadPersisted(context: Context) = instance.loadPersisted(context)
}

/**
 * Why a request ended + what the app tries next (28 Dec 2026).
 * Pure, generic words only — stamped on interceptor + raw rows so
 * Timeline never needs a second compare pass to name the fallback.
 */
fun httpReasonNextFallback(status: Int?, failureClass: String?): Pair<String, String> = when {
    failureClass != null && failureClass.contains("Timeout", ignoreCase = true) ->
        "timeout" to "retry-or-next-host"
    failureClass != null -> "network-${failureClass.lowercase()}" to "retry-or-next-host"
    status == null -> "no-response" to "retry-or-next-host"
    status in 200..299 -> "ok" to "none"
    status == 401 || status == 403 -> "refused-auth-or-geo" to "remint-or-next-host"
    status == 404 || status == 410 -> "gone" to "next-host"
    status == 416 -> "range-refused" to "restart-from-zero-or-next-host"
    status == 429 -> "rate-limited" to "wait-or-next-host"
    status in 300..399 -> "redirect" to "follow-or-next-host"
    status >= 500 -> "server-error" to "retry-or-next-host"
    else -> "http-$status" to "next-host"
}

/**
 * Player chrome facts as the viewer sees them (28 Dec 2026):
 * centre icon, seekbar fill, clock text. Pure; unknown duration
 * reads clock=--:-- seekbar=unknown, never a guessed percent.
 */
fun playerChromeFacts(
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
): String {
    fun clock(ms: Long): String {
        if (ms < 0) return "--:--"
        val totalS = ms / 1000
        return "%d:%02d".format(totalS / 60, totalS % 60)
    }
    val icon = if (isPlaying || isBuffering) "pause" else "play"
    val seekbar = if (durationMs > 0) {
        val pct = (positionMs.coerceAtLeast(0) * 100 / durationMs).coerceIn(0, 100)
        val bufPct = (bufferedMs.coerceAtLeast(0) * 100 / durationMs).coerceIn(0, 100)
        "$pct% buffered=$bufPct%"
    } else {
        "unknown"
    }
    return "icon=$icon seekbar=$seekbar clock=${clock(positionMs)}/${clock(durationMs)}"
}
