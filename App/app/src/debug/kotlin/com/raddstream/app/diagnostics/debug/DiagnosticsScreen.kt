package com.raddstream.app.diagnostics.debug

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import com.raddstream.app.diagnostics.DiagnosticsScriptStore
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.diagnostics.DiagnosticsEvent
import com.raddstream.app.diagnostics.HostDebugTesting
import com.raddstream.app.diagnostics.DiagnosticsScriptRunner
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.diagnostics.debug.DiagnosticsViewModel.UiState

/**
 * The debug-only diagnostics screen (APP-13): a live event timeline, a
 * problems view, and device + session info, with export/share from the
 * screen. It lives in `src/debug` and is registered only by
 * `DebugDiagnostics.addDestination` — no release build contains it, and no
 * release build can navigate to it (`Diagnostics.isEnabled()` is false).
 *
 * Leaving the screen persists the buffer to a private file (review R-1);
 * that is the only graceful-shutdown persist in the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    onBackClick: () -> Unit,
    viewModel: DiagnosticsViewModel = hiltViewModel(),
) {
    val events by viewModel.events.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(uiState.notice) {
        uiState.notice?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearNotice()
        }
    }
    // R-1: leaving the screen is the graceful-shutdown persist point.
    DisposableEffect(Unit) {
        onDispose { viewModel.persist() }
    }
    DiagnosticsContent(
        events = events,
        uiState = uiState,
        onBackClick = onBackClick,
        onQueryChange = viewModel::setQuery,
        onToggleType = viewModel::toggleType,
        onToggleSeverity = viewModel::toggleSeverity,
        onClearFilters = viewModel::clearFilters,
        onClearEvents = viewModel::clearEvents,
        onExport = { viewModel.exportResults(events) },
        onCopy = { viewModel.copyResultsJsonl(events) },
        onCopyTimeline = { viewModel.copyTimelineReport(events) },
        onSendReport = { viewModel.sendReportToServer(events) },
        onCopyCrashTrace = viewModel::copyCrashTrace,
    )
}

/**
 * The pure screen content: every value arrives as a parameter, so the
 * timeline, filters, ranking and session rows are all assertable from the
 * same state the unit tests build — no composition needed to verify them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsContent(
    events: List<DiagnosticsEvent>,
    uiState: UiState,
    onBackClick: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleType: (DiagnosticsType) -> Unit,
    onToggleSeverity: (DiagnosticsSeverity) -> Unit,
    onClearFilters: () -> Unit,
    onClearEvents: () -> Unit,
    onExport: () -> Unit,
    onCopy: () -> Unit,
    onCopyCrashTrace: () -> Unit,
    onCopyTimeline: () -> Unit = {},
    onSendReport: () -> Unit = {},
) {
    var tab by remember { mutableIntStateOf(0) }
    val counts = remember(events) { countEvents(events) }
    val problems = remember(events) { rankProblems(events) }
    val timelineVisible = remember(events, uiState) {
        filterEvents(
            events,
            uiState.query,
            uiState.selectedTypes,
            uiState.selectedSeverities,
        ).asReversed()
    }
    // The Problems tab keeps the ranking: errors newest-first, then
    // warnings newest-first (rankProblems returns display order by score).
    // Do NOT reverse — reversing it would put warnings first.
    val problemsVisible = remember(problems, uiState) {
        filterEvents(
            problems,
            uiState.query,
            uiState.selectedTypes,
            uiState.selectedSeverities,
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.diagnostics_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.diagnostics_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            // R-1 back-pressure flag: the buffer filled and oldest events
            // were evicted — say so, instead of silently showing a window.
            if (uiState.droppedCount > 0L) {
                Text(
                    stringResource(R.string.diagnostics_truncated),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            TextField(
                value = uiState.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.diagnostics_search_hint)) },
                singleLine = true,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = uiState.selectedTypes.isEmpty(),
                    onClick = onClearFilters,
                    label = { Text(stringResource(R.string.diagnostics_filter_all)) },
                )
                for (type in DiagnosticsType.entries) {
                    FilterChip(
                        selected = type in uiState.selectedTypes,
                        onClick = { onToggleType(type) },
                        label = { Text(type.name.lowercase()) },
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = uiState.selectedSeverities.isEmpty(),
                    onClick = onClearFilters,
                    label = { Text(stringResource(R.string.diagnostics_filter_all)) },
                )
                FilterChip(
                    selected = DiagnosticsSeverity.ERROR in uiState.selectedSeverities,
                    onClick = { onToggleSeverity(DiagnosticsSeverity.ERROR) },
                    label = { Text(stringResource(R.string.diagnostics_filter_errors)) },
                )
                FilterChip(
                    selected = DiagnosticsSeverity.WARNING in uiState.selectedSeverities,
                    onClick = { onToggleSeverity(DiagnosticsSeverity.WARNING) },
                    label = { Text(stringResource(R.string.diagnostics_filter_warnings)) },
                )
            }
            ScrollableTabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = {
                        Text(
                            stringResource(
                                R.string.diagnostics_tab_timeline,
                                counts.total,
                            ),
                        )
                    },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = {
                        Text(
                            stringResource(
                                R.string.diagnostics_tab_problems,
                                counts.errors + counts.warnings,
                            ),
                        )
                    },
                )
                Tab(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    text = { Text(stringResource(R.string.diagnostics_tab_session)) },
                )
                Tab(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    text = { Text(stringResource(R.string.diagnostics_tab_crash)) },
                )
                Tab(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    text = { Text("Script") },
                    modifier = Modifier.testTag("diagnostics-script-tab"),
                )
                Tab(
                    selected = tab == 5,
                    onClick = { tab = 5 },
                    text = { Text("Host test") },
                    modifier = Modifier.testTag("diagnostics-host-test-tab"),
                )
            }
            when (tab) {
                0 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onCopyTimeline,
                        enabled = events.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                            .testTag("diagnostics-copy-timeline"),
                    ) { Text("Copy timeline report") }
                    Button(
                        onClick = onSendReport,
                        enabled = !uiState.sendingReport,
                        modifier = Modifier.fillMaxWidth()
                            .testTag("diagnostics-send-report-server"),
                    ) {
                        Text(
                            if (uiState.sendingReport) "Sending…"
                            else "Send report to server",
                        )
                    }
                    uiState.sentReportStatus?.let { status ->
                        Text(
                            status,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth()
                                .testTag("diagnostics-send-report-status"),
                        )
                    }
                    DiagnosticsEventList(
                        events = timelineVisible,
                        emptyText = stringResource(R.string.diagnostics_empty_timeline),
                    )
                }
                1 -> DiagnosticsEventList(
                    events = problemsVisible,
                    emptyText = stringResource(R.string.diagnostics_empty_problems),
                )
                2 -> DiagnosticsSessionTab(
                    sessionInfo = uiState.sessionInfo,
                    counts = counts,
                    eventsEmpty = events.isEmpty(),
                    onExport = onExport,
                    onCopy = onCopy,
                    onClearEvents = onClearEvents,
                )
                4 -> DiagnosticsScriptTab(events = events)
                5 -> DiagnosticsHostTestTab(events = events)
                else -> DiagnosticsCrashTab(
                    lastCrashTrace = uiState.lastCrashTrace,
                    onCopy = onCopyCrashTrace,
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsEventList(events: List<DiagnosticsEvent>, emptyText: String) {
    if (events.isEmpty()) {
        Text(emptyText, style = MaterialTheme.typography.bodyMedium)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(events, key = { it.id }) { event ->
            DiagnosticsEventRow(event)
        }
    }
}

@Composable
private fun DiagnosticsEventRow(event: DiagnosticsEvent) {
    val context = listOfNotNull(
        event.screen,
        event.title,
        event.quality,
        event.host,
        event.error,
    ).joinToString(" · ")
    Column {
        Text(
            text = "[${DiagnosticsExport.eventTime(event.timestampMs)}] " +
                "${event.severity.name} ${event.type.name}: ${event.summary}",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        if (context.isNotEmpty()) {
            Text(
                text = context,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        event.detail?.takeIf { it.isNotBlank() }?.let { detail ->
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
        }
        event.durationMs?.let { duration ->
            Text(
                text = "${duration}ms",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DiagnosticsSessionTab(
    sessionInfo: DiagnosticsSessionInfo,
    counts: DiagnosticsCounts,
    eventsEmpty: Boolean,
    onExport: () -> Unit,
    onCopy: () -> Unit,
    onClearEvents: () -> Unit,
) {
    var remoteExpanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DiagnosticsSessionRow("App", "${sessionInfo.appVersion} (${sessionInfo.versionCode})")
        DiagnosticsSessionRow("Application ID", sessionInfo.applicationId)
        DiagnosticsSessionRow("Device", sessionInfo.deviceModel)
        DiagnosticsSessionRow("Android", sessionInfo.androidVersion)
        DiagnosticsSessionRow("Network", sessionInfo.networkType)
        DiagnosticsSessionRow("Server", sessionInfo.serverHost)
        if (sessionInfo.sessionId.isNotBlank()) {
            DiagnosticsSessionRow("Session ID", sessionInfo.sessionId)
        }
        DiagnosticsSessionRow(
            "Session started",
            if (sessionInfo.sessionStartedMs > 0) {
                DiagnosticsExport.sessionTime(sessionInfo.sessionStartedMs)
            } else {
                "—"
            },
        )
        if (sessionInfo.clockOffsetMs != 0L) {
            DiagnosticsSessionRow("Server clock offset", "${sessionInfo.clockOffsetMs}ms")
        }
        DiagnosticsSessionRow(
            "Events",
            "${counts.total} total · ${counts.errors} errors · " +
                "${counts.warnings} warnings",
        )
        for (type in DiagnosticsType.entries) {
            DiagnosticsSessionRow(type.name.lowercase(), "${counts.byType[type] ?: 0}")
        }
        if (sessionInfo.counters.isNotEmpty()) {
            for ((name, total) in sessionInfo.counters.entries.sortedBy { it.key }) {
                DiagnosticsSessionRow("Counter $name", "$total")
            }
        }
        // Diagnostics overhaul (2026-11-29): slow-load attribution —
        // which endpoint was slow, how slow, and how often. Slowest
        // first, so the worst endpoint is the first row, not the last.
        if (sessionInfo.apiStats.isNotEmpty()) {
            for ((endpoint, stats) in sessionInfo.apiStats.entries
                .sortedByDescending { it.value.maxDurationMs }) {
                DiagnosticsSessionRow(endpoint, stats.summaryLine())
            }
        }
        // Chunk 2 (2026-11-29, D-GAP-1): post health — which posts
        // are unhealthy this session, and why. Most failures first,
        // so the worst post is the first row, not the last. Only posts
        // with a recorded failure have a row.
        if (sessionInfo.postHealth.isNotEmpty()) {
            for ((_, stats) in sessionInfo.postHealth.entries
                .sortedByDescending { it.value.total }) {
                val label = stats.title?.takeIf { it.isNotBlank() }
                    ?: "Post ${stats.postId}"
                DiagnosticsSessionRow(label, stats.summaryLine())
            }
        }
        if (sessionInfo.remoteConfig.isNotEmpty()) {
            TextButton(onClick = { remoteExpanded = !remoteExpanded }) {
                Text(
                    if (remoteExpanded) "Remote config (hide)" else "Remote config (show)",
                )
            }
            if (remoteExpanded) {
                for ((key, value) in sessionInfo.remoteConfig.entries.sortedBy { it.key }) {
                    DiagnosticsSessionRow(key, "$value")
                }
            }
        }
        Button(
            onClick = onExport,
            enabled = !eventsEmpty,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.diagnostics_export))
        }
        OutlinedButton(
            onClick = onCopy,
            enabled = !eventsEmpty,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.diagnostics_copy_jsonl))
        }
        OutlinedButton(
            onClick = onClearEvents,
            enabled = !eventsEmpty,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.diagnostics_clear))
        }
    }
}

@Composable
private fun DiagnosticsCrashTab(
    lastCrashTrace: String?,
    onCopy: () -> Unit,
) {
    // Detail-crash diagnosis (2026-11-28): the last crash's stack trace,
    // written by Telemetry to last-crash.txt. A trace here names the exact
    // exception, file and line. No trace after a silent vanish is itself
    // the answer — the death was not an uncaught JVM exception.
    if (lastCrashTrace == null) {
        Text(
            stringResource(R.string.diagnostics_crash_empty),
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.diagnostics_crash_hint),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(
            onClick = onCopy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.diagnostics_crash_copy))
        }
        Column(
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = lastCrashTrace,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun DiagnosticsSessionRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Debug script editor: full bug report, run/stop, saved scripts. */
@Composable
private fun DiagnosticsScriptTab(events: List<DiagnosticsEvent>) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("diagnostics_scripts", 0) }
    var script by remember { mutableStateOf("report\nprobe all") }
    var name by remember { mutableStateOf("my check") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(DiagnosticsScriptStore.decode(prefs.getString("saved", "") ?: "")) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val keepGoing = remember { AtomicBoolean(true) }
    fun persist(list: List<DiagnosticsScriptStore.Saved>) {
        saved = list; prefs.edit().putString("saved", DiagnosticsScriptStore.encode(list)).apply()
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Full bug capture: report = every captured error grouped by exact fault place " +
                "(type/screen/host/outcome/error) with count and newest detail. Also: bugs, summary, " +
                "problems, timeline, slowest, hosts, host <name>, title <words>, probe owned|server|all, help. " +
                "Probe is Radd-owned fixture/server only; no catalog links, files, or personal data.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text("Script name") },
            modifier = Modifier.fillMaxWidth().testTag("diagnostics-script-name"),
        )
        TextField(
            value = script, onValueChange = { script = it },
            label = { Text("Script editor") },
            modifier = Modifier.fillMaxWidth().testTag("diagnostics-script-input"),
            minLines = 6,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !running,
                onClick = {
                    keepGoing.set(true); running = true; output = "Running..."
                    job = scope.launch {
                        val r = withContext(Dispatchers.Default) {
                            DiagnosticsScriptRunner.run(script, events) { keepGoing.get() }
                        }
                        output = when {
                            r.ran -> r.output
                            r.reason == "stopped" -> "Stopped.\n" + r.output
                            else -> "Not run: " + r.reason
                        }
                        running = false
                    }
                },
                modifier = Modifier.testTag("diagnostics-script-run"),
            ) { Text("Run") }
            OutlinedButton(
                enabled = running,
                onClick = { keepGoing.set(false) },
                modifier = Modifier.testTag("diagnostics-script-stop"),
            ) { Text("Stop") }
            OutlinedButton(
                onClick = {
                    val next = DiagnosticsScriptStore.upsert(saved, name, script)
                    if (next == null) output = "Not saved: name 1-40 letters/numbers, script not empty/too big."
                    else { persist(next); output = "Saved: " + name.trim() }
                },
                modifier = Modifier.testTag("diagnostics-script-save"),
            ) { Text("Save") }
        }
        if (saved.isNotEmpty()) {
            Text("Saved scripts", style = MaterialTheme.typography.bodyMedium)
            saved.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { name = item.name; script = item.script }) { Text(item.name) }
                    TextButton(onClick = { persist(saved.filterNot { it.name == item.name }) }) { Text("Delete") }
                }
            }
        }
        if (output.isNotEmpty()) {
            Text(
                output,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.testTag("diagnostics-script-output"),
            )
        }
    }
}

@Composable
private fun DiagnosticsHostTestTab(events: List<DiagnosticsEvent>) {
    var host by remember { mutableStateOf("") }
    // D11: recompute from the LATEST events whenever they change;
    // Run only fixes which host filter is applied.
    var runHost by remember { mutableStateOf<String?>(null) }
    val output = remember(events, runHost) {
        HostDebugTesting.report(HostDebugTesting.build(events, runHost), events)
    }
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Host test report from recorded diagnostics only. Play or Download a title first, " +
                "then Run. Missing fields say not known yet. No links or tokens shown.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextField(
            value = host, onValueChange = { host = it }, singleLine = true,
            label = { Text("One host (blank = all hosts)") },
            modifier = Modifier.fillMaxWidth().testTag("diagnostics-host-test-input"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { runHost = host.trim().ifBlank { null } },
                modifier = Modifier.testTag("diagnostics-host-test-run"),
            ) { Text("Run") }
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(output)) },
                modifier = Modifier.testTag("diagnostics-host-test-copy"),
            ) { Text("Copy report") }
        }
        Text(
            output,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag("diagnostics-host-test-output"),
        )
    }
}
