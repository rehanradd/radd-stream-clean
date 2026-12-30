package com.raddstream.app.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.diagnostics.HostDebugConfig
import com.raddstream.app.diagnostics.HostDebugGate
import com.raddstream.app.diagnostics.HostDebugRunner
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

    fun run(totalTitles: Int) {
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
                ).sanitized()
                if (!config.enabled) {
                    _log.value += "Host Debug disabled by backend config.\n"
                    return@launch
                }
                val report = HostDebugRunner(
                    catalog, config, deviceLine(),
                ).run(totalTitles) { line ->
                    _log.value += line + "\n"
                }
                _log.value = "network=${networkType()}\n" + report
            } catch (e: Exception) {
                _log.value += "RUN FAILED ${e.javaClass.simpleName}: ${e.message}\n"
            } finally {
                _running.value = false
            }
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
}
