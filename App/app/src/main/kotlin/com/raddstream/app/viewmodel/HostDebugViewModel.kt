package com.raddstream.app.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.diagnostics.HostDebugConfig
import com.raddstream.app.diagnostics.HostDebugGate
import com.raddstream.app.diagnostics.HostDebugRunner
import com.raddstream.app.diagnostics.HostDebugSeedStatus
import com.raddstream.app.diagnostics.HostDebugTitleSeed
import com.raddstream.app.diagnostics.HostDebugUploader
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
            try {
                // Backend-driven knobs only; failure = defaults.
                val remote = runCatching { catalog.getRemoteConfig().hostDebug }
                    .getOrNull()
                val config = if (remote == null) HostDebugConfig() else HostDebugConfig(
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
                ).sanitized()
                if (!config.enabled) {
                    _log.value += "Host Debug disabled by backend config.\n"
                    return@launch
                }
                lastRunId = HostDebugUploader.newRunId()
                lastStartedAtMs = System.currentTimeMillis()
                lastConfigSummary = config.summary()
                lastUploadEnabled = config.uploadEnabled
                _uploadStatus.value = "run_id=$lastRunId"
                val report = HostDebugRunner(
                    catalog, config, deviceLine(),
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
                _log.value = "run_id=$lastRunId network=${networkType()}\n" + report
                // Auto-upload root cause (90c46dd: ticked, never
                // reached backend; manual tap worked): upload()
                // guards on _running, which is still true here
                // (finally below clears it), so auto-upload silently
                // returned. Call the shared suspend upload directly;
                // the guard belongs only to the manual button.
                if (autoUploadConsent) uploadNow()
            } catch (e: Exception) {
                _log.value += "RUN FAILED ${e.javaClass.simpleName}: ${e.message}\n"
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
            _uploadStatus.value =
                "upload failed run_id=$lastRunId ${e.javaClass.simpleName}"
        }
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
    }
}
