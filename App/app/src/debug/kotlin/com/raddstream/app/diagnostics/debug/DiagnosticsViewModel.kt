package com.raddstream.app.diagnostics.debug

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.BuildConfig
import com.raddstream.app.R
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.Telemetry
import com.raddstream.app.diagnostics.Diagnostics
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsEvent
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * The diagnostics screen's ViewModel (APP-13, debug-only). Lives in
 * `src/debug`; Hilt injects the debug [Diagnostics] implementation.
 *
 * The event stream itself lives in the injected [diagnostics] and is exposed
 * here as [events] so the screen reads everything through the ViewModel
 * (App/AGENTS.md §13.6: state via StateFlow/ViewModel). Filter state lives
 * here; the actual filtering is the pure [filterEvents] function, computed
 * in the screen with `remember` so it stays testable without Compose
 * (review N-5, background filtering: a filter pass over at most 5,000 short
 * strings is sub-millisecond and cannot block a frame — the added async
 * complexity would make the filtered flows untestable deterministically
 * under `runTest`, so the screen keeps the `remember` computation and the
 * `LazyColumn` does the heavy lifting).
 *
 * Export mirrors [com.raddstream.app.resolve.ResolveTestViewModel] with one
 * deliberate difference (review N-4): the Markdown summary is shared as a
 * FILE through the debug-only FileProvider, not as pasted text — the JSONL
 * file rides in the cache dir next to it, and Copy puts the JSONL on the
 * clipboard.
 */
@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val settings: ServerSettingsRepository,
    private val diagnostics: Diagnostics = DiagnosticsBus.instance,
) : ViewModel() {

    data class UiState(
        val query: String = "",
        val selectedTypes: Set<DiagnosticsType> = emptySet(),
        val selectedSeverities: Set<DiagnosticsSeverity> = emptySet(),
        val sessionInfo: DiagnosticsSessionInfo,
        val notice: String? = null,
        /** How many oldest events were evicted once the buffer filled (R-1). */
        val droppedCount: Long = 0L,
        /**
         * The last crash's stack trace, read once from Telemetry's
         * last-crash.txt when this screen opens. Null means no crash was
         * ever recorded — which, after a silent vanish, is itself the
         * answer: the death was not an uncaught JVM exception.
         */
        val lastCrashTrace: String? = null,
        /** CrashRecorder files (newest first) + breadcrumb trail: the
         *  death proof Telemetry's single last-crash.txt cannot give. */
        val crashReportFiles: List<String> = emptyList(),
        val breadcrumbs: String? = null,
        /** Server download path of the last sent report, when sent. */
        val sentReportPath: String? = null,
        /** True while a report send is in flight: button disabled,
         *  label "Sending…", double tap cannot double-send. */
        val sendingReport: Boolean = false,
        /** Persistent send status under the button (28 Dec 2026):
         *  a short toast alone was missed/truncated and an identical
         *  notice never re-fired, so the checker saw no feedback.
         *  This stays on screen with the report ID for a screenshot. */
        val sentReportStatus: String? = null,
    )

    /** The live event stream, newest last. */
    val events: StateFlow<List<DiagnosticsEvent>> = diagnostics.events

    private val _uiState = MutableStateFlow(
        UiState(
            sessionInfo = buildSessionInfo(
                appContext,
                null,
                diagnostics.sessionStartedMs,
                sessionId = diagnostics.sessionId,
                clockOffsetMs = diagnostics.clockOffsetMs,
            ),
        ),
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            diagnostics.loadPersisted(appContext)
            // Detail-crash diagnosis (2026-11-28): the last crash's trace
            // is written by Telemetry to last-crash.txt and read back here,
            // once, when this screen opens. The file is written by a
            // previous process, so it cannot change while this screen is
            // open — no refresh needed.
            _uiState.update {
                it.copy(
                    lastCrashTrace = Telemetry.readLastCrashTrace(appContext),
                    crashReportFiles = readCrashReportFiles(appContext),
                    breadcrumbs = readBreadcrumbs(appContext),
                )
            }
            // Chunk 2 (D-GAP-2): the crash also becomes an event — the
            // same trace, read once above, joins the timeline, the
            // Problems ranking and the export. The recorder dedupes by
            // signature, so re-opening the screen does not double-count.
            diagnostics.recordCrash(_uiState.value.lastCrashTrace)
            val serverUrl = settings.serverUrl.first()
            val remoteConfig = readRemoteConfig()
            _uiState.update { state ->
                state.copy(
                    sessionInfo = buildSessionInfo(
                        appContext,
                        serverUrl,
                        diagnostics.sessionStartedMs,
                        sessionId = diagnostics.sessionId,
                        clockOffsetMs = diagnostics.clockOffsetMs,
                        counters = diagnostics.counters.value,
                        remoteConfig = remoteConfig,
                        apiStats = diagnostics.apiStats.value,
                        postHealth = diagnostics.postHealth.value,
                    ),
                )
            }
            // The session start flips 0 → real the first time anything is
            // recorded; keep the header honest without rebuilding the
            // (ConnectivityManager-reading) info on every event.
            var lastSessionStart = diagnostics.sessionStartedMs
            diagnostics.events.collect {
                val started = diagnostics.sessionStartedMs
                if (started != lastSessionStart) {
                    lastSessionStart = started
                    _uiState.update { state ->
                        state.copy(
                            sessionInfo = state.sessionInfo.copy(
                                sessionStartedMs = started,
                            ),
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            diagnostics.counters.collect { counters ->
                _uiState.update { state ->
                    state.copy(sessionInfo = state.sessionInfo.copy(counters = counters))
                }
            }
        }
        viewModelScope.launch {
            diagnostics.droppedCount.collect { dropped ->
                _uiState.update { it.copy(droppedCount = dropped) }
            }
        }
        viewModelScope.launch {
            diagnostics.apiStats.collect { stats ->
                _uiState.update { state ->
                    state.copy(sessionInfo = state.sessionInfo.copy(apiStats = stats))
                }
            }
        }
        // Chunk 2 (D-GAP-1): same pattern as apiStats — the post-health
        // rows flow into the Session tab as they are recorded.
        viewModelScope.launch {
            diagnostics.postHealth.collect { health ->
                _uiState.update { state ->
                    state.copy(sessionInfo = state.sessionInfo.copy(postHealth = health))
                }
            }
        }
    }

    /** The active remote-config switches (review N-7), read from the repository. */
    private suspend fun readRemoteConfig(): Map<String, Boolean> {
        return mapOf(
            "maintenance" to settings.maintenanceMode.first(),
            "downloads" to settings.downloadsFeatureEnabled.first(),
            "sharing" to settings.sharingFeatureEnabled.first(),
            "search" to settings.searchFeatureEnabled.first(),
            "pure_cinema" to settings.pureCinemaFeatureEnabled.first(),
            "cast" to settings.castFeatureEnabled.first(),
            "quality_gate" to settings.qualityGateEnabled.first(),
            "ads" to settings.adsEnabled.first(),
        )
    }

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun toggleType(type: DiagnosticsType) {
        _uiState.update { state ->
            val next = state.selectedTypes.toMutableSet()
            if (!next.add(type)) next.remove(type)
            state.copy(selectedTypes = next)
        }
    }

    fun toggleSeverity(severity: DiagnosticsSeverity) {
        _uiState.update { state ->
            val next = state.selectedSeverities.toMutableSet()
            if (!next.add(severity)) next.remove(severity)
            state.copy(selectedSeverities = next)
        }
    }

    fun clearFilters() {
        _uiState.update {
            it.copy(query = "", selectedTypes = emptySet(), selectedSeverities = emptySet())
        }
    }

    /** Empty the recorder. The data is ephemeral by design; this is one tap. */
    fun clearEvents() {
        diagnostics.clear()
    }

    fun clearNotice() {
        _uiState.update { it.copy(notice = null) }
    }

    /** Persist the buffer to the private file (review R-1). */
    fun persist() {
        diagnostics.persist(appContext)
    }

    /** The shareable Markdown form for the current events. Pure. */
    fun buildExportText(events: List<DiagnosticsEvent>): String {
        return DiagnosticsExport.buildText(
            _uiState.value.sessionInfo,
            events,
            postHealth = diagnostics.postHealth.value,
            lastCrashTrace = _uiState.value.lastCrashTrace,
            crashReportFiles = _uiState.value.crashReportFiles,
            breadcrumbs = _uiState.value.breadcrumbs,
        )
    }

    /** The machine-readable JSONL form for the current events. Pure. */
    fun buildExportJsonLines(events: List<DiagnosticsEvent>): String {
        return DiagnosticsExport.buildJsonLines(
            _uiState.value.sessionInfo,
            events,
            postHealth = diagnostics.postHealth.value,
            lastCrashTrace = _uiState.value.lastCrashTrace,
        )
    }

    /**
     * Writes the Markdown summary and the JSONL file to the app cache, then
     * shares the Markdown FILE through the debug-only FileProvider (review
     * N-4) with `FLAG_GRANT_READ_URI_PERMISSION`. The Markdown text rides
     * as `EXTRA_TEXT` as well, so a target that ignores the stream still
     * gets the summary.
     */
    fun exportResults(events: List<DiagnosticsEvent>) {
        if (events.isEmpty()) return
        val text = buildExportText(events)
        val jsonLines = buildExportJsonLines(events)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            .format(Date(_uiState.value.sessionInfo.sessionStartedMs.takeIf { it > 0 }
                ?: System.currentTimeMillis()))
        val markdownFile: File
        try {
            File(appContext.cacheDir, "diagnostics_$stamp.jsonl").writeText(jsonLines)
            markdownFile = File(appContext.cacheDir, "diagnostics_${stamp}_summary.md")
            markdownFile.writeText(text)
        } catch (_: Exception) {
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_export_failed)) }
            return
        }
        val uri = try {
            FileProvider.getUriForFile(
                appContext,
                "${BuildConfig.APPLICATION_ID}.diagnostics",
                markdownFile,
            )
        } catch (_: Exception) {
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_export_failed)) }
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_SUBJECT, appContext.getString(R.string.diagnostics_share_subject))
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            val chooser = Intent.createChooser(intent, appContext.getString(R.string.diagnostics_share_title))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(chooser)
        } catch (_: Exception) {
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_export_failed)) }
        }
    }

    fun copyResultsJsonl(events: List<DiagnosticsEvent>) {
        if (events.isEmpty()) return
        val jsonLines = buildExportJsonLines(events)
        try {
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("diagnostics", jsonLines))
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_copied)) }
        } catch (_: Exception) {
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_export_failed)) }
        }
    }

    /** Copies the full human timeline report (problems + chronological). */
    fun copyTimelineReport(events: List<DiagnosticsEvent>) {
        if (events.isEmpty()) return
        try {
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(
                ClipData.newPlainText("diagnostics-timeline", buildExportText(events)),
            )
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_copied)) }
        } catch (_: Exception) {
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_export_failed)) }
        }
    }

    /** Copies the last crash's stack trace to the clipboard. */
    fun copyCrashTrace() {
        val trace = _uiState.value.lastCrashTrace ?: return
        try {
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("crash-trace", trace))
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_crash_copied)) }
        } catch (_: Exception) {
            _uiState.update { it.copy(notice = appContext.getString(R.string.diagnostics_export_failed)) }
        }
    }

    /**
     * Send the full report straight to the server (27 Dec 2026):
     * POST text to /api/v2/debug/report, server stores it under an
     * unguessable id and answers the download path. The reader
     * downloads and reads the file — no screenshot, no clipboard,
     * no share sheet. Debug build only (this whole source set);
     * the report text is already redacted by the export second pass.
     */
    /** Test seam: replaces the HTTP send. Null in the app. */
    internal var reportSenderForTest: (suspend (String) -> String)? = null

    fun sendReportToServer(events: List<DiagnosticsEvent>) {
        if (_uiState.value.sendingReport) return
        if (events.isEmpty()) {
            _uiState.update {
                it.copy(notice = "Nothing to send yet", sentReportStatus = "Nothing to send yet")
            }
            return
        }
        // In-flight state first, synchronously on the tap: the button
        // disables and the status line shows before any export work.
        _uiState.update {
            it.copy(
                sendingReport = true,
                sentReportStatus = "Sending report to server…",
                notice = "Sending report to server…",
            )
        }
        viewModelScope.launch {
            // Export build off the main thread: with hundreds of
            // events it made the tap look dead for seconds.
            val text = withContext(Dispatchers.Default) { buildExportText(events) }
            val result = runCatching {
                reportSenderForTest?.invoke(text) ?: withContext(Dispatchers.IO) {
                    val base = settings.serverUrl.first()?.trimEnd('/')
                        ?: error("no server url")
                    val conn = URL("$base/api/v2/debug/report")
                        .openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 30_000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                    conn.setRequestProperty("X-Radd-Debug-Report", "1")
                    val bytes = text.toByteArray(Charsets.UTF_8)
                    conn.setFixedLengthStreamingMode(bytes.size)
                    conn.outputStream.use { it.write(bytes) }
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()?.readText().orEmpty()
                    conn.disconnect()
                    check(code in 200..299) { "http $code" }
                    body
                }
            }
            result.onSuccess { body ->
                val path = Regex("\"download_path\"\\s*:\\s*\"([^\"]+)\"")
                    .find(body)?.groupValues?.get(1)
                val id = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"")
                    .find(body)?.groupValues?.get(1)
                val status = "Report sent. ID: ${id ?: "?"} Download: ${path ?: body.take(120)}"
                _uiState.update {
                    it.copy(
                        sendingReport = false,
                        sentReportPath = path,
                        sentReportStatus = status,
                        notice = status,
                    )
                }
                DiagnosticsBus.recordAction(
                    DiagnosticsType.APP, "action debug-report-sent",
                    "id=${id ?: "unknown"} bytes=${text.length}",
                )
            }.onFailure { error ->
                // D11: keep the HTTP code in the visible status and
                // the recorded row; the exception class alone hid
                // whether the server refused (4xx/5xx) or never answered.
                val httpCode = Regex("(?i)http[= ]+(\\d{3})")
                    .find(error.message.orEmpty())?.groupValues?.get(1)
                val status = "Send failed: " +
                    (httpCode?.let { "http $it " } ?: "") +
                    "${error::class.java.simpleName}. Copy timeline still works."
                _uiState.update {
                    it.copy(sendingReport = false, sentReportStatus = status, notice = status)
                }
                DiagnosticsBus.recordAction(
                    DiagnosticsType.APP, "action debug-report-send-failed",
                    "error=${error::class.java.simpleName}" +
                        (httpCode?.let { " http=$it" } ?: ""),
                    severity = DiagnosticsSeverity.ERROR,
                )
            }
        }
    }

    companion object {
        /** Newest 3 CrashRecorder files, capped — death proof. */
        fun readCrashReportFiles(context: Context): List<String> = runCatching {
            val dir = File(context.filesDir, "crashes")
            dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".txt") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(3)
                ?.map { it.readText().take(20_000) }
                ?: emptyList()
        }.getOrDefault(emptyList())

        /** Breadcrumb trail tail: survives OOM/system kill. */
        fun readBreadcrumbs(context: Context): String? = runCatching {
            val file = File(File(context.filesDir, "crashes"), "breadcrumbs.txt")
            if (!file.exists()) null
            else file.readLines().takeLast(50).joinToString("\n").ifBlank { null }
        }.getOrNull()
    }
}
