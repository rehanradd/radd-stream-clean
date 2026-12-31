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
    /** Partitioned plan-call budgets (31 Dec 2026): reserved
     *  seed/coverage/phase-2 partitions so no phase can starve
     *  another (shared 2500 budget zeroed phase-2 in the 1537
     *  run). Backend-configurable via host_debug, clamped in
     *  [sanitized]; see HostDebugBudget for isolation/rollover. */
    val seedPlanBudget: Int = 750,
    val coveragePlanBudget: Int = 6000,
    val phase2PlanBudget: Int = 750,
    val scanTitleCap: Int = 2000,
    val maxRuntimeMs: Long = 3_600_000,
    /** Set by [sanitized] when the backend list exceeded the
     *  safety cap and entries were dropped: the report must say
     *  coverage was truncated, never silently test a subset
     *  and call it all-host (87 hosts x 3 seeds = 261 > 256). */
    val expectedHostsTruncated: Boolean = false,
    val hostTitlesTruncated: Boolean = false,
) {
    fun sanitized(): HostDebugConfig {
        val cleanHosts = expectedHosts.map { it.trim().lowercase() }
            .filter { it.matches(Regex("[a-z0-9_.-]{1,40}")) }
            .distinct().sorted()
        val cleanTitles = hostTitles.map {
            it.copy(
                host = it.host.trim().lowercase(),
                title = it.title.take(80),
            )
        }.filter {
            it.host.matches(Regex("[a-z0-9_.-]{1,40}")) &&
                (it.workId > 0 || it.releaseId > 0)
        }.distinctBy { Triple(it.host, it.workId, it.releaseId) }
        return copy(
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
            expectedHosts = cleanHosts.take(128),
            hostTitles = cleanTitles.take(256),
            expectedHostsTruncated = cleanHosts.size > 128,
            hostTitlesTruncated = cleanTitles.size > 256,
            seedPlanBudget = seedPlanBudget.coerceIn(100, 3000),
            coveragePlanBudget = coveragePlanBudget.coerceIn(500, 20_000),
            phase2PlanBudget = phase2PlanBudget.coerceIn(100, 3000),
            scanTitleCap = scanTitleCap.coerceIn(100, 5000),
            maxRuntimeMs = maxRuntimeMs.coerceIn(300_000, 7_200_000),
        )
    }

    fun summary(): String =
        "enabled=$enabled titles=$titleCount hostFilter=$hostFilter " +
            "headerVariant=$headerVariant timeoutMs=$timeoutMs " +
            "probeDepth=$probeDepth playProbe=$playProbe downloadBytes=$downloadBytes " +
            "uploadEnabled=$uploadEnabled autoUploadDefault=$autoUploadDefault " +
            "expectedHosts=${expectedHosts.size} " +
            "expectedHostsTruncated=$expectedHostsTruncated " +
            "hostTitles=${hostTitles.size} " +
            "hostTitlesTruncated=$hostTitlesTruncated " +
            "seedPlanBudget=$seedPlanBudget coveragePlanBudget=$coveragePlanBudget " +
            "phase2PlanBudget=$phase2PlanBudget scanTitleCap=$scanTitleCap " +
            "maxRuntimeMs=$maxRuntimeMs"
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
