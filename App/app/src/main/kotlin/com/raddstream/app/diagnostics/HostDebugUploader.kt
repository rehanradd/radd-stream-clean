package com.raddstream.app.diagnostics

import com.raddstream.app.network.models.HostDebugReportWire
import java.util.UUID

/**
 * Host Debug remote monitor upload prep. INTERNAL ONLY.
 * Consent model: user taps Run, then Upload button, or ticks
 * auto-upload consent on debug page before Run. Backend config can
 * disable upload, never force it. No SSH, no remote commands/code:
 * app sends report, backend acks, operator polls stored copy.
 */
object HostDebugUploader {
    const val MAX_REPORT_CHARS: Int = 512 * 1024

    fun newRunId(): String = "hd-" + UUID.randomUUID().toString()

    /** Defense-in-depth: strip any URL query/fragment and obvious
     *  secret assignments even if a future log line leaks one. */
    fun sanitize(report: String): String = report
        .replace(Regex("https?://[^\\s]+"), "[url]")
        .replace(
            Regex("(?i)(cookie|authorization|token|password)\\s*[:=]\\s*\\S+"),
            "$1=[redacted]",
        )

    fun wire(
        runId: String,
        startedAtMs: Long,
        appVersion: String,
        versionCode: Int,
        androidSdk: Int,
        device: String,
        network: String,
        configSummary: String,
        report: String,
    ): HostDebugReportWire {
        val clean = sanitize(report)
        val truncated = clean.length > MAX_REPORT_CHARS
        return HostDebugReportWire(
            runId = runId,
            startedAtMs = startedAtMs,
            appVersion = appVersion,
            versionCode = versionCode,
            androidSdk = androidSdk,
            device = device.take(120),
            network = network.take(200),
            configSummary = configSummary.take(500),
            report = if (truncated) clean.take(MAX_REPORT_CHARS) else clean,
            truncated = truncated,
        )
    }
}
