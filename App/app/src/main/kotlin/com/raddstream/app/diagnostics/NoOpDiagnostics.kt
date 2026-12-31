package com.raddstream.app.diagnostics

import android.content.Context
import androidx.navigation.NavGraphBuilder
import com.raddstream.app.network.ApiOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Capture-off [Diagnostics] (review B-2): every call is a no-op,
 * `isEnabled()` is false, no destination is ever registered,
 * nothing is stored. This was the release default until
 * 31 Dec 2026; it is kept for tests that want capture off. The
 * [DiagnosticsBus] default is now [ProblemRingDiagnostics], so
 * problem events are captured in release with no screen.
 */
object NoOpDiagnostics : Diagnostics {

    override fun isEnabled(): Boolean = false

    override val events: StateFlow<List<DiagnosticsEvent>> =
        MutableStateFlow(emptyList<DiagnosticsEvent>()).asStateFlow()

    override val sessionId: String = ""

    override val sessionStartedMs: Long = 0L

    override val clockOffsetMs: Long = 0L

    override val counters: StateFlow<Map<String, Long>> =
        MutableStateFlow(emptyMap<String, Long>()).asStateFlow()

    override val apiStats: StateFlow<Map<String, ApiEndpointStats>> =
        MutableStateFlow(emptyMap<String, ApiEndpointStats>()).asStateFlow()

    override val postHealth: StateFlow<Map<String, PostHealthStats>> =
        MutableStateFlow(emptyMap<String, PostHealthStats>()).asStateFlow()

    override val droppedCount: StateFlow<Long> =
        MutableStateFlow(0L).asStateFlow()

    override fun record(event: DiagnosticsEvent) = Unit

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
    ) = Unit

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
    ) = Unit

    override fun recordDownload(
        severity: DiagnosticsSeverity,
        summary: String,
        title: String?,
        quality: String?,
        detail: String?,
        error: String?,
        host: String?,
    ) = Unit

    override fun recordPostHealth(
        postId: String,
        title: String?,
        outcome: PostHealthOutcome,
        cause: String?,
    ) = Unit

    override fun recordCrash(trace: String?) = Unit

    override fun recordCounter(name: String, value: Long) = Unit

    override fun addDestination(builder: NavGraphBuilder, onBackClick: () -> Unit) = Unit

    override fun clear() = Unit

    override fun snapshot(): List<DiagnosticsEvent> = emptyList()

    override fun persist(context: Context) = Unit

    override fun loadPersisted(context: Context) = Unit
}
