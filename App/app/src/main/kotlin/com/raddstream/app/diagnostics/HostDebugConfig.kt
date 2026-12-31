package com.raddstream.app.diagnostics

/**
 * Host Debug internal gate + backend-driven debug config.
 * INTERNAL ONLY: flip [ENABLED] false (or backend host_debug.enabled=false)
 * to remove/disable the page without touching player logic. Keep file for
 * future testing. NO remote code execution: backend may only tune the
 * bounded knobs below (counts, host filter, header variant, timeout,
 * probe depth); every value is clamped/allowlisted in [sanitized].
 */
object HostDebugGate {
    const val ENABLED: Boolean = true
}

/** Backend host->title seed: proven work/release for one host. */
data class HostDebugTitleSeed(
    val host: String,
    val workId: Long,
    val releaseId: Long,
    val title: String = "",
)

data class HostDebugConfig(
    val enabled: Boolean = true,
    val titleCount: Int = 100,
    val hostFilter: List<String> = emptyList(),
    /** corrected | exact | bare | referer-only */
    val headerVariant: String = "corrected",
    val timeoutMs: Long = 20_000,
    /** mint | legs | deep (legs + download bytes + extractor play probe) */
    val probeDepth: String = "deep",
    val playProbe: Boolean = true,
    val downloadBytes: Int = 65_536,
    val uploadEnabled: Boolean = true,
    val autoUploadDefault: Boolean = false,
    /** Backend host universe (every enabled registry host). */
    val expectedHosts: List<String> = emptyList(),
    /** Backend host-title index seeds; empty = deep-scan fallback. */
    val hostTitles: List<HostDebugTitleSeed> = emptyList(),
) {
    fun sanitized(): HostDebugConfig = copy(
        titleCount = titleCount.coerceIn(1, 200),
        hostFilter = hostFilter.map { it.trim().lowercase() }
            .filter { it.matches(Regex("[a-z0-9_.-]{1,40}")) }.distinct().take(32),
        headerVariant = headerVariant.lowercase().takeIf {
            it in setOf("corrected", "exact", "bare", "referer-only")
        } ?: "corrected",
        timeoutMs = timeoutMs.coerceIn(3_000, 60_000),
        probeDepth = probeDepth.lowercase().takeIf {
            it in setOf("mint", "legs", "deep")
        } ?: "deep",
        downloadBytes = downloadBytes.coerceIn(0, 262_144),
        expectedHosts = expectedHosts.map { it.trim().lowercase() }
            .filter { it.matches(Regex("[a-z0-9_.-]{1,40}")) }
            .distinct().sorted().take(128),
        hostTitles = hostTitles.map {
            it.copy(
                host = it.host.trim().lowercase(),
                title = it.title.take(80),
            )
        }.filter {
            it.host.matches(Regex("[a-z0-9_.-]{1,40}")) &&
                (it.workId > 0 || it.releaseId > 0)
        }.distinctBy { Triple(it.host, it.workId, it.releaseId) }.take(256),
    )

    fun summary(): String =
        "enabled=$enabled titles=$titleCount hostFilter=$hostFilter " +
            "headerVariant=$headerVariant timeoutMs=$timeoutMs " +
            "probeDepth=$probeDepth playProbe=$playProbe downloadBytes=$downloadBytes " +
            "uploadEnabled=$uploadEnabled autoUploadDefault=$autoUploadDefault " +
            "expectedHosts=${expectedHosts.size} hostTitles=${hostTitles.size}"
}

/** Header variant transform for debug A/B. Names/values stay in-app;
 *  report logs names only. Exact = pinned headers untouched. */
fun applyHeaderVariant(
    variant: String,
    headers: Map<String, String>,
    corrected: Map<String, String>,
): Map<String, String> = when (variant) {
    "exact" -> headers
    "bare" -> corrected.filterKeys {
        !it.equals("Origin", true) && !it.startsWith("Sec-Fetch", true)
    }
    "referer-only" -> corrected.filterKeys {
        it.equals("Referer", true) || it.equals("User-Agent", true) ||
            it.equals("Cookie", true) || it.equals("Accept", true)
    }
    else -> corrected
}
