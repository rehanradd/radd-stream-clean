package com.raddstream.app.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.HostDebugConfig
import com.raddstream.app.diagnostics.HostDebugGate
import com.raddstream.app.diagnostics.HostDebugRunner
import com.raddstream.app.diagnostics.HostDebugSeedStatus
import com.raddstream.app.diagnostics.HostDebugTitleSeed
import com.raddstream.app.diagnostics.HostDebugUploader
import com.raddstream.app.diagnostics.hostDebugConfigOnFetchFailure
import com.raddstream.app.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class HostDebugViewModel @Inject constructor(
    private val catalog: CatalogRepository,
    private val settings: ServerSettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _log = MutableStateFlow("Host Debug ready. Tap Run.")
    val log: StateFlow<String> = _log
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private val _uploadStatus = MutableStateFlow("")
    val uploadStatus: StateFlow<String> = _uploadStatus
    // Backend auto_upload_default, loaded when the page opens so
    // the checkbox can start at the backend value (null = not
    // loaded / fetch failed; checkbox keeps its current state).
    private val _autoUploadDefault = MutableStateFlow<Boolean?>(null)
    val autoUploadDefault: StateFlow<Boolean?> = _autoUploadDefault
    // Internal page only: the exact id the operator registers
    // in panel cfg_test_device_ids so host isolation can scope
    // to this phone. Shown on screen, never put in the uploaded
    // report log (explicit registration, no auto-trust).
    private val _testDeviceLine = MutableStateFlow("Test device id: loading…")
    val testDeviceLine: StateFlow<String> = _testDeviceLine
    private var lastRunId: String = ""
    private var lastStartedAtMs: Long = 0
    private var lastConfigSummary: String = ""
    private var lastUploadEnabled: Boolean = true

    init {
        viewModelScope.launch {
            _autoUploadDefault.value = runCatching {
                catalog.getRemoteConfig().hostDebug.autoUploadDefault
            }.getOrNull()
        }
        viewModelScope.launch {
            _testDeviceLine.value = runCatching {
                val id = settings.installKey()
                val registered = settings.testDeviceRegistered()
                "Test device id: $id\n" +
                    "Register this exact id in panel " +
                    "cfg_test_device_ids, then reopen the app. " +
                    "Registered on this phone: " +
                    if (registered) "yes" else "no"
            }.getOrDefault("Test device id: unavailable")
        }
    }

    fun run(totalTitles: Int, autoUploadConsent: Boolean = false) {
        if (_running.value) return
        if (!HostDebugGate.ENABLED) {
            _log.value = "Host Debug disabled (internal gate off)."
            return
        }
        _running.value = true
        _log.value = "network=${networkType()}\n"
        viewModelScope.launch {
            // Diagnostics is internal: probing/uploading needs a
            // registered test device (or debug build). The page
            // still shows the id so registration can bootstrap.
            if (!com.raddstream.app.BuildConfig.DEBUG &&
                !runCatching { settings.testDeviceRegistered() }
                    .getOrDefault(false)
            ) {
                _log.value = "Diagnostics locked: register this " +
                    "test device id in the panel first."
                _running.value = false
                return@launch
            }
            try {
                // Backend-driven knobs only; failure = defaults,
                // but NEVER silent: the report must name the
                // config-fetch error class + http code, or an
                // UNKNOWN universe reads as a host problem.
                var configFetchError = ""
                val remote = runCatching { catalog.getRemoteConfig().hostDebug }
                    .onFailure { e ->
                        if (e is kotlinx.coroutines.CancellationException) {
                            throw e
                        }
                        configFetchError = "CONFIG_FETCH_FAIL " +
                            "error=${e.javaClass.simpleName} " +
                            "http=${(e as? retrofit2.HttpException)?.code() ?: 0} " +
                            "using=defaults"
                    }
                    .getOrNull()
                if (configFetchError.isNotEmpty()) {
                    _log.value += configFetchError + "\n"
                }
                val config = if (remote == null) hostDebugConfigOnFetchFailure() else HostDebugConfig(
                    enabled = remote.enabled,
                    titleCount = totalTitles,
                    hostFilter = remote.hostFilter ?: emptyList(),
                    headerVariant = remote.headerVariant ?: "corrected",
                    timeoutMs = remote.timeoutMs,
                    probeDepth = remote.probeDepth ?: "deep",
                    playProbe = remote.playProbe,
                    downloadBytes = remote.downloadBytes,
                    uploadEnabled = remote.uploadEnabled,
                    autoUploadDefault = remote.autoUploadDefault,
                    expectedHosts = remote.hosts ?: emptyList(),
                    hostTitles = remote.hostTitles.orEmpty().mapNotNull { seed ->
                        val host = seed.host?.trim()?.lowercase()
                            ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                        HostDebugTitleSeed(
                            host = host,
                            workId = seed.workId,
                            releaseId = seed.releaseId,
                            title = seed.title.orEmpty(),
                        )
                    },
                    // Nullable wire knobs: old backend (absent)
                    // or a non-positive value = design defaults,
                    // never a zeroed partition; sanitized()
                    // clamps whatever positive value arrives.
                    seedPlanBudget = remote.seedPlanBudget
                        ?.takeIf { it > 0 } ?: 750,
                    coveragePlanBudget = remote.coveragePlanBudget
                        ?.takeIf { it > 0 } ?: 6000,
                    phase2PlanBudget = remote.phase2PlanBudget
                        ?.takeIf { it > 0 } ?: 750,
                    scanTitleCap = remote.scanTitleCap
                        ?.takeIf { it > 0 } ?: 2000,
                    maxRuntimeMs = remote.maxRuntimeMs
                        ?.takeIf { it > 0 } ?: 3_600_000,
                    // Seed truth + debug door (31 Dec 2026):
                    // not_applicable hosts report with reason,
                    // debug-only seeds fetch via seed_recipe_path
                    // with the signed seed token (knob-gated,
                    // never logged; summary shows presence only).
                    seedStatus = remote.hostSeedStatus.orEmpty()
                        .mapNotNull { row ->
                            val host = row.host?.trim()?.lowercase()
                                ?.takeIf { it.isNotEmpty() }
                                ?: return@mapNotNull null
                            HostDebugSeedStatus(
                                host = host,
                                status = row.status.orEmpty(),
                                reason = row.reason.orEmpty(),
                                seedCount = row.seedCount,
                                debugOnly = row.debugOnly,
                            )
                        }.ifEmpty {
                            // Status rows absent but NA list sent:
                            // keep NA truth, reason unknown.
                            remote.notApplicableHosts.orEmpty().map {
                                HostDebugSeedStatus(
                                    host = it, status = "not_applicable",
                                    reason = "unknown", debugOnly = true,
                                )
                            }
                        },
                    seedRecipePath = remote.seedRecipePath,
                    seedDoorEnabled = remote.seedDoorEnabled ?: false,
                    seedToken = remote.seedToken,
                    debugHosts = (remote.debugHosts.orEmpty() +
                        remote.blockedHosts.orEmpty()).distinct(),
                ).sanitized()
                lastRunId = HostDebugUploader.newRunId()
                lastStartedAtMs = System.currentTimeMillis()
                lastConfigSummary = config.summary()
                lastUploadEnabled = config.uploadEnabled
                _uploadStatus.value = "run_id=$lastRunId"
                if (!config.enabled) {
                    _log.value += "Host Debug disabled by backend config.\n" +
                        crashAndProblemsSection()
                    if (autoUploadConsent) uploadNow()
                    return@launch
                }
                val report = HostDebugRunner(
                    catalog, config, deviceLine(),
                    egress = networkType(),
                ).run(totalTitles) { line ->
                    // Cap interim appends: _log += line is O(n^2)
                    // copying + full-log recompose per line over
                    // thousands of lines. The full report replaces
                    // _log below before upload/share, so nothing
                    // in the uploaded report is lost.
                    if (_log.value.length < MAX_INTERIM_LOG_CHARS) {
                        _log.value += line + "\n"
                    }
                }
                _log.value = "run_id=$lastRunId network=${networkType()}\n" +
                    (if (configFetchError.isNotEmpty()) {
                        configFetchError + "\n"
                    } else {
                        ""
                    }) + report + crashAndProblemsSection()
                // Auto-upload root cause (90c46dd: ticked, never
                // reached backend; manual tap worked): upload()
                // guards on _running, which is still true here
                // (finally below clears it), so auto-upload silently
                // returned. Call the shared suspend upload directly;
                // the guard belongs only to the manual button.
                if (autoUploadConsent) uploadNow()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _log.value += "RUN FAILED ${e.javaClass.simpleName} " +
                    "http=${(e as? retrofit2.HttpException)?.code() ?: 0}: " +
                    HostDebugUploader.sanitize(e.message.orEmpty())
                        .take(200) + "\n" + crashAndProblemsSection()
                // Consented auto-upload must also fire on a failed
                // run: the partial log is exactly the evidence
                // needed, and uploadNow has no _running guard.
                if (autoUploadConsent && lastRunId.isNotBlank()) {
                    uploadNow()
                }
            } finally {
                _running.value = false
            }
        }
    }

    /** User-tapped upload. Auto-upload uses [uploadNow] directly. */
    fun upload() {
        if (_running.value) {
            _uploadStatus.value = "run still running; upload after it finishes"
            return
        }
        viewModelScope.launch { uploadNow() }
    }

    /** Shared upload body; safe to call while a run is finishing. */
    private suspend fun uploadNow() {
        if (!HostDebugGate.ENABLED || !lastUploadEnabled) {
            _uploadStatus.value = "upload disabled (gate/backend)"
            return
        }
        if (!com.raddstream.app.BuildConfig.DEBUG &&
            !runCatching { settings.testDeviceRegistered() }
                .getOrDefault(false)
        ) {
            _uploadStatus.value = "upload locked: unregistered device"
            return
        }
        if (lastRunId.isBlank()) {
            _uploadStatus.value = "run first, then upload"
            return
        }
        _uploadStatus.value = "uploading run_id=$lastRunId ..."
        try {
            val pkg = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0)
            }.getOrNull()
            val code = catalog.uploadHostDebugReport(
                HostDebugUploader.wire(
                    runId = lastRunId,
                    startedAtMs = lastStartedAtMs,
                    appVersion = pkg?.versionName ?: "unknown",
                    versionCode = pkg?.let {
                        // longVersionCode is API 28+; minSdk is 24.
                        if (android.os.Build.VERSION.SDK_INT >= 28) {
                            it.longVersionCode.toInt()
                        } else {
                            @Suppress("DEPRECATION") it.versionCode
                        }
                    } ?: 0,
                    androidSdk = android.os.Build.VERSION.SDK_INT,
                    device = deviceLine(),
                    network = networkType(),
                    configSummary = lastConfigSummary,
                    report = _log.value,
                ),
            )
            _uploadStatus.value = if (code in 200..299) {
                "uploaded run_id=$lastRunId http=$code"
            } else {
                "upload failed run_id=$lastRunId http=$code " +
                    "(backend endpoint missing? use Send report)"
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _uploadStatus.value =
                "upload failed run_id=$lastRunId " +
                    "${e.javaClass.simpleName} " +
                    "http=${(e as? retrofit2.HttpException)?.code() ?: 0} " +
                    HostDebugUploader.sanitize(e.message.orEmpty())
                        .replace(Regex("\\s+"), "_").take(80)
        }
    }

    /**
     * Crash + recent app problems section: the uploaded report
     * must capture EVERY error on the user phone, not only the
     * runner's own mint legs. Latest crash report (sanitized,
     * capped), breadcrumb tail, and DiagnosticsBus problem
     * events (play/download/API errors, already redacted at
     * record time). Included only in the consented upload /
     * user-shared report.
     */
    private fun crashAndProblemsSection(): String {
        val out = StringBuilder()
        out.appendLine("CRASH_AND_PROBLEMS_BEGIN")
        runCatching {
            val reports =
                com.raddstream.app.data.CrashRecorder.listReports(context)
            out.appendLine("crashReports=${reports.size}")
            reports.firstOrNull()?.let { latest ->
                out.appendLine("latestCrash=${latest.name}")
                com.raddstream.app.data.CrashRecorder
                    .readReport(latest)?.let { text ->
                        out.appendLine(
                            HostDebugUploader.sanitize(text)
                                .take(MAX_CRASH_CHARS),
                        )
                    }
            }
            com.raddstream.app.data.CrashRecorder
                .readBreadcrumbs(context)?.let { trail ->
                    out.appendLine("breadcrumbsTail=")
                    out.appendLine(
                        HostDebugUploader.sanitize(trail)
                            .takeLast(MAX_BREADCRUMB_CHARS),
                    )
                }
        }.onFailure {
            out.appendLine(
                "crashSectionError=${it.javaClass.simpleName}",
            )
        }
        runCatching {
            val problems = DiagnosticsBus.snapshot()
                .filter { it.isProblem }
                .takeLast(MAX_PROBLEM_EVENTS)
            out.appendLine("diagnosticsProblems=${problems.size}")
            problems.forEach { e ->
                out.appendLine(
                    "PROBLEM type=${e.type} severity=${e.severity} " +
                        "host=${e.host} outcome=${e.outcome} " +
                        "error=${e.error} summary=" +
                        HostDebugUploader.sanitize(e.summary)
                            .replace(Regex("\\s+"), "_").take(160),
                )
            }
        }.onFailure {
            out.appendLine(
                "problemsSectionError=${it.javaClass.simpleName}",
            )
        }
        out.appendLine("CRASH_AND_PROBLEMS_END")
        return out.toString()
    }

    private fun deviceLine(): String =
        "device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} " +
            "sdk=${android.os.Build.VERSION.SDK_INT} " +
            "abi=${android.os.Build.SUPPORTED_ABIS.firstOrNull()} " +
            "network=${networkType()}"

    private fun networkType(): String {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return "unknown"
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
            ?: return "none"
        val base = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            else -> "other"
        }
        val metered = !caps.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
        )
        return base + " metered=" + metered +
            " downKbps=" + caps.linkDownstreamBandwidthKbps +
            " upKbps=" + caps.linkUpstreamBandwidthKbps
    }

    companion object {
        const val MAX_INTERIM_LOG_CHARS = 120_000
        const val MAX_CRASH_CHARS = 8_000
        const val MAX_BREADCRUMB_CHARS = 4_000
        const val MAX_PROBLEM_EVENTS = 100
    }
}
