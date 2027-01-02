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
    // Professional release: OFF. The Settings row, route and search
    // keywords all key off this flag, so normal users never see the
    // internal Diagnostics page. Flip to true only for an internal
    // proving build; the implementation below stays for that use.
    const val ENABLED: Boolean = false
}

/** Backend host->title seed: proven work/release for one host. */
data class HostDebugTitleSeed(
    val host: String,
    val workId: Long,
    val releaseId: Long,
    val title: String = "",
)

/**
 * Backend per-host seed truth (31 Dec 2026): seeded hosts carry
 * exact-host seed titles; not_applicable hosts (alias with no own
 * links/recipes, or no template variants) can never serve a seed
 * and must report NOT_APPLICABLE with reason, never MISSED.
 * debugOnly = conditional/demoted host whose seeds only render
 * on the backend debug door, never the normal user pool.
 */
data class HostDebugSeedStatus(
    val host: String,
    /** seeded | not_applicable */
    val status: String,
    val reason: String = "",
    val seedCount: Int = 0,
    val debugOnly: Boolean = false,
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
    /** Backend debug/blocked hosts (host_debug.debug_hosts /
     *  blocked_hosts): database hosts NOT in the enabled
     *  registry list (blocked/conditional/demoted) that
     *  Diagnostics must still capture with the same root-cause
     *  logic as proven hosts. Backend-driven names only; the
     *  app never hardcodes a host. Absent = none served, and
     *  such hosts are invisible to Diagnostics (backend gap,
     *  never silently claimed covered). */
    val debugHosts: List<String> = emptyList(),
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
     *  and call it all-host. Seed cap is per-host round-robin
     *  (see [hostDebugRoundRobinSeeds]): the old flat take(256)
     *  already truncated at 87 hosts x 3 seeds = 261 and dropped
     *  tail hosts entirely by backend list order. */
    val expectedHostsTruncated: Boolean = false,
    val hostTitlesTruncated: Boolean = false,
    /** Backend host_seed_status[23+]; empty on old backend. */
    val seedStatus: List<HostDebugSeedStatus> = emptyList(),
    /** Backend seed_recipe_path (debug door), sanitized shape. */
    val seedRecipePath: String? = null,
    /** Operator seed-door knob state from backend config. */
    val seedDoorEnabled: Boolean = false,
    /**
     * Signed short-lived exact-seed token from host_debug config
     * (only present while the operator seed-door knob is on).
     * NEVER logged, never in summary(), never uploaded: the
     * report carries seedTokenPresent only. No operator secret
     * is ever shipped in the APK.
     */
    val seedToken: String? = null,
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
            debugHosts = debugHosts.map { it.trim().lowercase() }
                .filter { it.matches(Regex("[a-z0-9_.-]{1,40}")) }
                .distinct().sorted().take(128),
            hostTitles = hostDebugRoundRobinSeeds(
                cleanTitles, HOST_DEBUG_MAX_HOST_TITLE_SEEDS,
            ),
            expectedHostsTruncated = cleanHosts.size > 128,
            hostTitlesTruncated =
                cleanTitles.size > HOST_DEBUG_MAX_HOST_TITLE_SEEDS,
            seedPlanBudget = seedPlanBudget.coerceIn(100, 3000),
            coveragePlanBudget = coveragePlanBudget.coerceIn(500, 20_000),
            phase2PlanBudget = phase2PlanBudget.coerceIn(100, 3000),
            scanTitleCap = scanTitleCap.coerceIn(100, 5000),
            maxRuntimeMs = maxRuntimeMs.coerceIn(300_000, 7_200_000),
            seedStatus = seedStatus.map {
                it.copy(
                    host = it.host.trim().lowercase(),
                    status = it.status.trim().lowercase(),
                    reason = it.reason.trim().lowercase()
                        .takeIf { r -> r.matches(Regex("[a-z0-9_]{1,60}")) }
                        ?: "unknown",
                    seedCount = it.seedCount.coerceIn(0, 32),
                )
            }.filter {
                it.host.matches(Regex("[a-z0-9_.-]{1,40}")) &&
                    it.status in setOf("seeded", "not_applicable")
            }.distinctBy { it.host }.take(128),
            seedRecipePath = hostDebugSanitizeSeedPath(seedRecipePath),
            seedToken = seedToken?.trim()?.takeIf {
                it.length in 16..4096 &&
                    it.matches(Regex("[A-Za-z0-9_.-]+"))
            },
        )
    }

    fun summary(): String =
        "enabled=$enabled titles=$titleCount hostFilter=$hostFilter " +
            "headerVariant=$headerVariant timeoutMs=$timeoutMs " +
            "probeDepth=$probeDepth playProbe=$playProbe downloadBytes=$downloadBytes " +
            "uploadEnabled=$uploadEnabled autoUploadDefault=$autoUploadDefault " +
            "expectedHosts=${expectedHosts.size} " +
            "debugHosts=$debugHosts " +
            "expectedHostsTruncated=$expectedHostsTruncated " +
            "hostTitles=${hostTitles.size} " +
            "hostTitlesTruncated=$hostTitlesTruncated " +
            "seedPlanBudget=$seedPlanBudget coveragePlanBudget=$coveragePlanBudget " +
            "phase2PlanBudget=$phase2PlanBudget scanTitleCap=$scanTitleCap " +
            "maxRuntimeMs=$maxRuntimeMs " +
            "seedStatus=${seedStatus.size} " +
            "notApplicable=${notApplicableReasons().keys.sorted()} " +
            "debugOnlyHosts=${debugOnlyHosts().sorted()} " +
            "seedDoorEnabled=$seedDoorEnabled " +
            "seedRecipePath=$seedRecipePath " +
            "seedTokenPresent=${seedToken != null}"

    /** Token-safe: data-class toString would print seedToken. */
    override fun toString(): String =
        "HostDebugConfig(" + summary() + ")"
}

/** Seed safety cap: ~89 hosts x 3 seeds = 267 today; 768 keeps
 *  every host's seeds with headroom while bounding a hostile or
 *  broken backend list. Round-robin below means even past the
 *  cap, truncation thins every host evenly instead of deleting
 *  the tail hosts. */
const val HOST_DEBUG_MAX_HOST_TITLE_SEEDS: Int = 768

/** Per-host round-robin seed selection: seed #1 of every host,
 *  then #2, then #3, up to [cap]. Backend list order can never
 *  starve a tail host of all its seeds (the flat take(256) flaw:
 *  grouped-by-host backend order + cap below hosts x seeds-per-
 *  host = tail hosts seedless, deep-scan luck only). */
internal fun hostDebugRoundRobinSeeds(
    seeds: List<HostDebugTitleSeed>,
    cap: Int,
): List<HostDebugTitleSeed> {
    if (cap <= 0) return emptyList()
    val byHost = seeds.groupBy { it.host }
    val out = ArrayList<HostDebugTitleSeed>(minOf(cap, seeds.size))
    var index = 0
    while (out.size < cap) {
        var added = false
        for (hostSeeds in byHost.values) {
            if (index < hostSeeds.size) {
                out += hostSeeds[index]
                added = true
                if (out.size == cap) break
            }
        }
        if (!added) break
        index++
    }
    return out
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

/** Not-applicable host -> backend reason (alias/no-template). */
fun HostDebugConfig.notApplicableReasons(): Map<String, String> =
    seedStatus.filter { it.status == "not_applicable" }
        .associate { it.host to it.reason }

/** Conditional/demoted hosts whose seeds need the debug door. */
fun HostDebugConfig.debugOnlyHosts(): Set<String> =
    seedStatus.filter { it.status == "seeded" && it.debugOnly }
        .map { it.host }.toSet()

/** How one host's seeds must be fetched. */
enum class HostDebugSeedRoute {
    /** Proven host (or old backend): normal play/prepare plan. */
    NORMAL_PLAN,
    /** Debug-only host + token + path: backend debug door. */
    DEBUG_DOOR,
    /** Debug-only host but door knob off / no token: honest skip,
     *  never burn seed budget on a normal plan that cannot serve
     *  this host, never report no_recipe_for_host. */
    TOKEN_UNAVAILABLE,
    /** Alias/no-template host: NOT_APPLICABLE, never MISSED. */
    NOT_APPLICABLE,
}

fun hostDebugSeedRoute(
    host: String,
    cfg: HostDebugConfig,
): HostDebugSeedRoute {
    val h = host.lowercase()
    val status = cfg.seedStatus.firstOrNull { it.host == h }
        ?: return HostDebugSeedRoute.NORMAL_PLAN
    if (status.status == "not_applicable") {
        return HostDebugSeedRoute.NOT_APPLICABLE
    }
    if (!status.debugOnly) return HostDebugSeedRoute.NORMAL_PLAN
    return if (cfg.seedDoorEnabled && cfg.seedToken != null &&
        cfg.seedRecipePath != null
    ) {
        HostDebugSeedRoute.DEBUG_DOOR
    } else {
        HostDebugSeedRoute.TOKEN_UNAVAILABLE
    }
}

/**
 * Backend-driven debug-door path, allowlisted shape only:
 * api/v2/host-debug/<word> relative to the configured server.
 * Anything else (absolute URL, query, traversal, other route)
 * is dropped, so config can never aim the seed token at an
 * arbitrary endpoint.
 */
fun hostDebugSanitizeSeedPath(path: String?): String? =
    path?.trim()?.removePrefix("/")?.takeIf {
        it.matches(Regex("api/v2/host-debug/[a-z-]{1,40}"))
    }

/** F6: config-fetch failure fallback. The run may proceed with
 *  an UNKNOWN universe (honestly labelled in the report), but
 *  upload must stay OFF: backend upload-disable was never read,
 *  so consent given against a config that never arrived must
 *  not auto-upload (or manual-upload) the report. The manual
 *  Send-report share sheet remains available. Defaults had
 *  uploadEnabled=true, so a fetch failure silently re-enabled
 *  upload the backend may have turned off. */
fun hostDebugConfigOnFetchFailure(): HostDebugConfig =
    HostDebugConfig(uploadEnabled = false)

/**
 * Diagnostics auto-upload checkbox initial state (31 Dec 2026
 * audit): backend `auto_upload_default` was fetched into the
 * run config but the checkbox always started unticked, so the
 * backend knob did nothing and a run could finish un-uploaded
 * unless the operator remembered to tick it. Right: the
 * backend default pre-ticks the (visible) checkbox before Run;
 * once the operator touches it, their choice wins and a late
 * config load never flips it back. Consent stays visible:
 * unticking before Run still means no upload.
 */
fun hostDebugAutoUploadInitial(
    backendDefault: Boolean?,
    userTouched: Boolean,
    current: Boolean,
): Boolean = if (userTouched || backendDefault == null) current else backendDefault
