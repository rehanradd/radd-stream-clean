package com.raddstream.app.diagnostics

import android.content.Context
import androidx.navigation.NavGraphBuilder
import com.raddstream.app.data.CrashRecorder
import com.raddstream.app.network.ApiOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The release diagnostics recorder (31 Dec 2026): a bounded,
 * in-memory ring of PROBLEM events only (WARNING/ERROR).
 *
 * Why this exists: the debug diagnostics screen/script runner was
 * removed on owner order (28 Dec 2026) and [DiagnosticsBus] kept
 * [NoOpDiagnostics] in every build, so `snapshot()` was always
 * empty and the internal Host Debug report's
 * `diagnosticsProblems` read 0 on the published APK even when
 * playback/download/API/recipe failures had just happened. The
 * crash + breadcrumb half of that report was real; the problem
 * half could never be. This recorder is the missing half —
 * capture only, no screen, no destination, no export UI, so the
 * 28 Dec removal stands.
 *
 * Shape, deliberately small:
 * - INFO is dropped at the door. The ~190 record call sites are
 *   mostly taps/state/successes; storing them in release would
 *   cost memory and caller-thread time for rows nobody reads.
 *   Problems are the rows Host Debug uploads (last 100) and the
 *   rows a crash replay needs.
 * - Bounded at [DEFAULT_CAPACITY] events; oldest evicted first,
 *   evictions counted in [droppedCount]. In-memory only —
 *   [persist]/[loadPersisted] stay no-ops because the durable
 *   half already exists (CrashRecorder's crash/breadcrumb
 *   files, which the same report includes).
 * - Sanitized inside [record] (contract B-1): every text field
 *   passes [CrashRecorder.sanitizeBreadcrumb], the same scrub
 *   breadcrumbs get in every build (URL path/query, emails,
 *   bearer/key=value secrets, long tokens, file paths, IPs
 *   never stored; counts, screen/action/host names survive).
 *   [recordApi] never stores its URL at all.
 * - [isEnabled] stays false: that flag is the debug
 *   screen/timeline gate, and release has neither. It must not
 *   be read as "capture is off" — problem capture is always on.
 * - No aggregation: [counters]/[apiStats]/[postHealth] stay
 *   empty (Telemetry owns counters; nothing in release reads
 *   the aggregates). [recordPostHealth] still lands as a
 *   problem event, so a dead end is visible in the report.
 */
class ProblemRingDiagnostics(
    private val capacity: Int = DEFAULT_CAPACITY,
) : Diagnostics {

    private val lock = Any()
    private val ring = ArrayDeque<DiagnosticsEvent>()
    private var nextId = 1L
    private var dropped = 0L

    private val mutableEvents =
        MutableStateFlow<List<DiagnosticsEvent>>(emptyList())
    private val mutableDroppedCount = MutableStateFlow(0L)

    override fun isEnabled(): Boolean = false

    override val events: StateFlow<List<DiagnosticsEvent>> =
        mutableEvents.asStateFlow()

    /** No session identifier is minted in release. */
    override val sessionId: String = ""

    override val sessionStartedMs: Long = System.currentTimeMillis()

    override val clockOffsetMs: Long = 0L

    override val counters: StateFlow<Map<String, Long>> =
        MutableStateFlow(emptyMap<String, Long>()).asStateFlow()

    override val apiStats: StateFlow<Map<String, ApiEndpointStats>> =
        MutableStateFlow(emptyMap<String, ApiEndpointStats>()).asStateFlow()

    override val postHealth: StateFlow<Map<String, PostHealthStats>> =
        MutableStateFlow(emptyMap<String, PostHealthStats>()).asStateFlow()

    override val droppedCount: StateFlow<Long> =
        mutableDroppedCount.asStateFlow()

    override fun record(event: DiagnosticsEvent) {
        if (!event.isProblem) return
        val clean = event.copy(
            summary = cleanText(event.summary) ?: return,
            detail = cleanText(event.detail),
            screen = cleanText(event.screen),
            title = cleanText(event.title),
            quality = cleanText(event.quality),
            host = cleanText(event.host),
            error = cleanText(event.error),
            outcome = cleanText(event.outcome),
            sessionId = "",
        )
        synchronized(lock) {
            ring.addLast(clean.copy(id = nextId++))
            while (ring.size > capacity) {
                ring.removeFirst()
                dropped++
            }
            mutableEvents.value = ring.toList()
            mutableDroppedCount.value = dropped
        }
    }

    override fun recordApi(
        method: String,
        url: String,
        status: Int?,
        durationMs: Long,
        failure: String?,
        dateHeader: String?,
        outcome: ApiOutcome?,
        cause: String?,
        emptyBody: Boolean,
        detail: String?,
        door: String,
        recipeHost: String?,
    ) {
        val severity = when (outcome) {
            ApiOutcome.TIMEOUT, ApiOutcome.NETWORK_ERROR,
            ApiOutcome.SERVER_ERROR -> DiagnosticsSeverity.ERROR
            ApiOutcome.SLOW, ApiOutcome.NO_DATA ->
                DiagnosticsSeverity.WARNING
            ApiOutcome.OK -> DiagnosticsSeverity.INFO
            null -> when {
                failure != null || status == null || status >= 500 ->
                    DiagnosticsSeverity.ERROR
                status >= 400 || emptyBody ||
                    durationMs > SLOW_API_MS ->
                    DiagnosticsSeverity.WARNING
                else -> DiagnosticsSeverity.INFO
            }
        }
        if (severity == DiagnosticsSeverity.INFO) return
        // The URL is never stored — door/method/status/outcome
        // name the failure; the host field is only the caller's
        // recipe host name, never parsed out of a URL here.
        record(
            DiagnosticsEvent(
                id = 0,
                timestampMs = System.currentTimeMillis(),
                type = DiagnosticsType.API,
                severity = severity,
                summary = "api $method door=$door " +
                    "status=${status ?: "none"} " +
                    "outcome=${outcome?.name ?: "none"}",
                detail = listOfNotNull(
                    detail,
                    cause?.let { "cause=$it" },
                    failure?.let { "failure=$it" },
                    if (emptyBody) "emptyBody=yes" else null,
                ).joinToString(" ").ifBlank { null },
                host = recipeHost,
                error = cause ?: failure,
                durationMs = durationMs,
                outcome = outcome?.name,
                timestampNs = System.nanoTime(),
            ),
        )
    }

    /** Navigation is INFO; the breadcrumb half lives in the bus. */
    override fun recordNavigation(route: String?) = Unit

    override fun recordPlayback(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String?,
        quality: String?,
        detail: String?,
        error: String?,
        durationMs: Long?,
        host: String?,
    ) = record(
        DiagnosticsEvent(
            id = 0,
            timestampMs = System.currentTimeMillis(),
            type = DiagnosticsType.PLAYBACK,
            severity = severity,
            summary = summary,
            detail = detail,
            title = title,
            quality = quality,
            host = host,
            error = error,
            durationMs = durationMs,
            timestampNs = System.nanoTime(),
        ),
    )

    override fun recordDownload(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String?,
        quality: String?,
        detail: String?,
        error: String?,
        host: String?,
    ) = record(
        DiagnosticsEvent(
            id = 0,
            timestampMs = System.currentTimeMillis(),
            type = DiagnosticsType.DOWNLOAD,
            severity = severity,
            summary = summary,
            detail = detail,
            title = title,
            quality = quality,
            host = host,
            error = error,
            timestampNs = System.nanoTime(),
        ),
    )

    override fun recordPostHealth(
        postId: String,
        title: String?,
        outcome: PostHealthOutcome,
        cause: String?,
    ) = record(
        DiagnosticsEvent(
            id = 0,
            timestampMs = System.currentTimeMillis(),
            type = DiagnosticsType.APP,
            // WARNING, not ERROR: a playback failure already
            // lands its own ERROR row beside this one, and the
            // ring must not spend two slots on one failure. A
            // dead end's only row is this one, still captured.
            severity = DiagnosticsSeverity.WARNING,
            summary = "post-health ${outcome.name} post=$postId",
            title = title,
            error = cause,
            outcome = outcome.name,
            timestampNs = System.nanoTime(),
        ),
    )

    override fun recordCrash(trace: String?) {
        val firstLine = trace?.lineSequence()
            ?.firstOrNull { it.isNotBlank() } ?: return
        val summary = "crash " + firstLine.trim()
        // The same trace re-read on a later screen open is a
        // repeat, not a new crash (contract on the interface).
        // The full trace stays in CrashRecorder's file; the
        // ring keeps only the sanitized first line.
        val already = synchronized(lock) {
            ring.any {
                it.type == DiagnosticsType.APP &&
                    it.summary == cleanText(summary)
            }
        }
        if (already) return
        record(
            DiagnosticsEvent(
                id = 0,
                timestampMs = System.currentTimeMillis(),
                type = DiagnosticsType.APP,
                severity = DiagnosticsSeverity.ERROR,
                summary = summary,
                error = firstLine.trim(),
                timestampNs = System.nanoTime(),
            ),
        )
    }

    /** Counters are Telemetry's; an increment is INFO here. */
    override fun recordCounter(name: String, value: Long) = Unit

    /** No diagnostics screen in release — nothing to register. */
    override fun addDestination(
        builder: NavGraphBuilder,
        onBackClick: () -> Unit,
    ) = Unit

    override fun clear() {
        synchronized(lock) {
            ring.clear()
            dropped = 0L
            mutableEvents.value = emptyList()
            mutableDroppedCount.value = 0L
        }
    }

    override fun snapshot(): List<DiagnosticsEvent> =
        synchronized(lock) { ring.toList() }

    /** In-memory only; see the class doc. */
    override fun persist(context: Context) = Unit

    override fun loadPersisted(context: Context) = Unit

    private fun cleanText(value: String?): String? =
        value?.let { CrashRecorder.sanitizeBreadcrumb(it) }
            ?.takeIf { it.isNotBlank() }

    companion object {
        /** Host Debug uploads the last 100 problems; 200 gives
         *  headroom while staying a bounded, tiny footprint. */
        const val DEFAULT_CAPACITY = 200
    }
}
