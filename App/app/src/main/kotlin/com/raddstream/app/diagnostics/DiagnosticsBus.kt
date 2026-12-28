package com.raddstream.app.diagnostics

import android.content.Context
import androidx.navigation.NavGraphBuilder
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
 * written in exactly one place: `RaddStreamApplication.onCreate`, which
 * installs the debug implementation reflectively in debug builds; in
 * release the bus keeps [NoOpDiagnostics].
 *
 * Before install — and in any build without the debug source set — the
 * instance is [NoOpDiagnostics], so every record call is a no-op and
 * nothing is ever stored. The review's call shape is literal:
 * `DiagnosticsBus.record(...)`.
 */
object DiagnosticsBus {

    /** Set once by the Application; tests swap it and swap it back. */
    @Volatile
    var instance: Diagnostics = NoOpDiagnostics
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
    ) = record(
        DiagnosticsEvent(
            id = 0,
            timestampMs = System.currentTimeMillis(),
            type = type,
            severity = severity,
            summary = summary,
            detail = detail,
            title = title,
            quality = quality,
            timestampNs = System.nanoTime(),
        ),
    )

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
    ) = instance.recordApi(
        method, url, status, durationMs, failure, dateHeader, outcome, cause,
        emptyBody, detail, door,
    )

    fun recordNavigation(route: String?) = instance.recordNavigation(route)

    fun recordPlayback(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String? = null,
        quality: String? = null,
        detail: String? = null,
        error: String? = null,
        durationMs: Long? = null,
    ) = instance.recordPlayback(severity, summary, title, quality, detail, error, durationMs)

    fun recordDownload(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String? = null,
        quality: String? = null,
        detail: String? = null,
        error: String? = null,
    ) = instance.recordDownload(severity, summary, title, quality, detail, error)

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
