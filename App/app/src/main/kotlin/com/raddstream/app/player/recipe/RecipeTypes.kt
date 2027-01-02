package com.raddstream.app.player.recipe

import com.raddstream.app.data.QualityCategory
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.AudioTrackMatcher

/**
 * Hybrid recipe engine — domain types (spec `hybrid-recipe-wire-spec-20261210.md`).
 *
 * The engine is generic: it executes steps, binds `${var}` outputs, and
 * mints a file URL. It knows no host names, no per-site logic, no secrets.
 * A recipe is data the server sends; the engine never branches on `host`.
 */

/**
 * 3864 engine feature flags — the local half of the kill switch.
 * [extendedStepsEnabled] off refuses every recipe that needs a
 * 3864 extension (JSON POST, decode step, >6 steps) as
 * invalid_recipe while legacy ≤6 form recipes keep minting, so a
 * bad extended recipe family can be shut off without losing the
 * proven hosts. The server half is per-recipe `enabled:false`
 * on the wire ([WireRecipe.enabled]).
 */
data class RecipeFeatureFlags(
    val extendedStepsEnabled: Boolean = true,
) {
    companion object {
        val DEFAULT: RecipeFeatureFlags = RecipeFeatureFlags()
        /** Extended steps killed; legacy recipes only. */
        val LEGACY_ONLY: RecipeFeatureFlags = RecipeFeatureFlags(extendedStepsEnabled = false)
    }
}

/**
 * 3864: strip secret-bearing headers from a recipe's header map —
 * defence in depth behind wire validation, so a recipe that
 * somehow reaches the engine with Cookie/Authorization/key headers
 * never sends it and never hands it to the player/downloader.
 * Pure; allowlist names only ([WireRecipe.ALLOWED_HEADERS]).
 */
fun sanitizeRecipeHeaders(
    headers: Map<String, String>,
    stepScoped: Boolean = false,
): Map<String, String> {
    val filtered = headers.orEmpty().filter { (name, value) ->
        name != null && value != null &&
        // Name allowlist plus value side: a `${var}` template or a
        // control-char value never rides to transport/player/download,
        // even if wire validation was bypassed by a stale payload.
        // stepScoped=true is the one step's own header map only
        // (bridge token); recipe/output maps stay strict.
        WireRecipe.isAllowedHeader(name, stepScoped) &&
            // Whole-value step-token placeholder survives sanitize
            // only step-scoped (engine binds it transiently before
            // transport, or fails the step); every other template,
            // and every recipe/output template, still drops.
            ("\${" !in value ||
                (stepScoped && WireRecipe.stepTokenVar(name, value) != null)) &&
            value.length <= WireRecipe.MAX_HEADER_VALUE_CHARS &&
            value.none { it.code < 0x20 || it.code == 0x7f }
    }
    // Standard spelling only: a lone Referrer is invisible to
    // hotlink gates, beside a real Referer it is a duplicate
    // identity, and a blank Referrer is a Referer removal.
    val referrerKey = filtered.keys.firstOrNull {
        it.equals("Referrer", true)
    } ?: return filtered
    val out = LinkedHashMap(filtered)
    val referrerValue = out.remove(referrerKey)
    if (out.keys.none { it.equals("Referer", true) } &&
        referrerValue != null
    ) {
        out["Referer"] = referrerValue
    }
    return out
}

/**
 * Bind whole-value step-token placeholders (`X-VB-Token: ${'$'}{vb}`)
 * from already-bound outputs into a TRANSIENT copy of [headers].
 * The recipe/step maps are never mutated, so a live token can never
 * reach persisted plan JSON, recipe/output headers, the player or
 * the downloader. Returns null when a placeholder is unbound, blank,
 * over [WireRecipe.MAX_HEADER_VALUE_CHARS], or carries control
 * chars — the caller fails that step; a literal placeholder or a
 * silently dropped token header is never sent. Non-placeholder
 * values pass through untouched for [sanitizeRecipeHeaders].
 */
fun bindStepTokenHeaders(
    headers: Map<String, String>,
    bound: Map<String, String>,
): Map<String, String>? {
    val out = LinkedHashMap<String, String>(headers.size)
    for ((name, value) in headers.orEmpty()) {
        if (name == null || value == null) continue
        val varName = WireRecipe.stepTokenVar(name, value)
        if (varName == null) {
            // A template that is not the exact step-token shape must
            // not ride along hoping sanitize drops it silently when
            // it names a secret: fail the step instead. Ordinary
            // non-secret templates keep the old drop-in-sanitize path.
            if ("\${" in value && WireRecipe.isSecretHeaderName(name)) {
                return null
            }
            out[name] = value
            continue
        }
        val resolved = bound[varName]?.trim()
        if (resolved.isNullOrEmpty() ||
            resolved.length > WireRecipe.MAX_HEADER_VALUE_CHARS ||
            "\${" in resolved ||
            resolved.any { it.code < 0x20 || it.code == 0x7f }
        ) return null
        out[name] = resolved
    }
    return out
}

/** The error classes a failure report may carry (spec §3). */
enum class RecipeErrorClass(val wire: String) {
    NETWORK("network"),
    TIMEOUT("timeout"),
    HTTP_STATUS("http_status"),
    EXTRACT_FAILED("extract_failed"),
    INVALID_RECIPE("invalid_recipe"),
    EXPIRED("expired"),
    PLAYBACK_ERROR("playback_error"),
}

/** Where a recipe attempt failed, for the report and the log. */
data class RecipeFailure(
    val errorClass: RecipeErrorClass,
    /** 1-based step index, or 0 when the failure is not tied to a step. */
    val failedStep: Int = 0,
    /** HTTP status seen at the failed step, or 0 when no response arrived. */
    val httpStatus: Int = 0,
    /** True when a file_url was minted before the failure (bridge broke vs file broke). */
    val mintedOk: Boolean = false,
    /** Human detail for the local log only — never sent in a report. */
    val detail: String? = null,
    /**
     * Request header NAMES actually sent on the failed request
     * (timeout truth: was Referer/Origin/Cookie even present?).
     * Names only, never values; empty when not a wire failure.
     * A name appears only when that header really went out —
     * Cookie is never invented to fill this list.
     */
    val headerNames: List<String> = emptyList(),
    /** Step type name that failed (get/extract/decode/...), names only. */
    val stepType: String? = null,
    /** Output name the failed step bound (tiers/tier/file_url/...). */
    val stepOut: String? = null,
    /** Host's own Retry-After wait on a 429 leg, millis, when
     *  the leg carried one (probe file/playlist legs). The
     *  mint-storm guard honours it over its exponential guess;
     *  null = host named no wait. */
    val retryAfterMs: Long? = null,
)

/**
 * Log-safe one-line summary of a mint failure: class/step/http/
 * minted-ok only. [RecipeFailure.detail] is deliberately excluded —
 * it is free text and must never carry a URL/header into diagnostics.
 * Download prepare and Play both use this so a silent host failure
 * is classifiable (refused vs timeout vs extract) from the log.
 */
fun RecipeFailure.diagnosticSummary(): String =
    "class=" + errorClass.wire + " step=" + failedStep +
        " http=" + httpStatus + " mintedOk=" + mintedOk +
        // Step type/out names + sanitised detail slug: a download
        // extract_failed at step 2 was unclassifiable (tiers?
        // Location? pattern?) from class/step alone. Names and a
        // fixed-phrase slug only — URL-shaped detail never rides.
        (stepType?.trim()?.lowercase()
            ?.takeIf { it.matches(Regex("[a-z][a-z0-9_]{0,23}")) }
            ?.let { " type=" + it } ?: "") +
        (stepOut?.trim()?.lowercase()
            ?.takeIf { it.matches(Regex("[a-z][a-z0-9_]{0,31}")) }
            ?.let { " out=" + it } ?: "") +
        (diagnosticDetailSlug(detail)?.let { " detail=" + it } ?: "") +
        // Probe leg truth (31 Dec 2026 vidrift: step=0 http=403
        // mintedOk=true hid WHICH leg refused -- master, variant,
        // audio, subtitle or segment -- so a CDN egress block and
        // a dead subtitle leg looked identical in logcat). Only a
        // fixed leg word from our own probe detail may ride; the
        // free-text detail itself still never does.
        probeLegToken(detail)?.let { " leg=" + it }.orEmpty() +
        // Header names on the failed wire request (timeout
        // first): names only, sorted, no value can ride here.
        if (headerNames.isEmpty()) "" else
            " reqHeaders=" + headerNames
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct().sorted()
                .joinToString(",").ifBlank { "none" }

/** Log-safe slug of a failure detail: fixed phrases only. Any
 *  URL/query/credential-shaped detail is dropped whole, never
 *  partially redacted into diagnostics. Pure. */
fun diagnosticDetailSlug(detail: String?): String? {
    val text = detail?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        ?: return null
    if ("://" in text || "?" in text || "@" in text || "=" in text ||
        "http" in text || text.length > 80
    ) return null
    val slug = text.replace(Regex("[^a-z0-9]+"), "_")
        .trim('_').take(48).trim('_')
    return slug.takeIf { it.isNotEmpty() }
}

/** Fixed probe-leg word from our own probe detail, or null. */
internal fun probeLegToken(detail: String?): String? {
    val m = Regex("^probe ([a-z]+)(?: |$)")
        .find(detail.orEmpty()) ?: return null
    val leg = m.groupValues[1]
    return leg.takeIf {
        it in setOf("master", "variant", "audio", "subtitle",
            "media", "file")
    }
}

/**
 * Stripped media identity for a probe-403 retry (31 Dec 2026
 * vidrift): some CDNs judge the full browser identity
 * (Referer/Origin/Sec-Fetch/sec-ch-ua) from datacenter egress
 * as a bot and answer 403, while a plain UA-only fetch of the
 * same minted URL answers 200 from every other network. The
 * template identity stays primary; this is only the second
 * probe shape, and it crowns only when it actually passes,
 * so Referer-bound hosts keep their original failure truth.
 * UA is kept (transport would send its own otherwise); every
 * other header drops. No host is named here.
 */
internal fun strippedProbeHeaders(
    headers: Map<String, String>,
): Map<String, String> = headers.filterKeys {
    it.equals("User-Agent", ignoreCase = true)
}

/**
 * Ordered identity shapes for a refused media probe (31 Dec 2026
 * host-results JSON): some CDNs 429 ANY Referer while Origin-only
 * answers 206, and HLS masters proved with Referer+Origin and no
 * Sec-Fetch at all. The corrected identity invents a Sec-Fetch
 * trio, so a 403 first retries the exact Referer+Origin shape
 * without Sec-Fetch/sec-ch-ua, then Origin-only/no-Referer, then
 * UA-only. A 429 retries Origin-only first (Referer poison is
 * deterministic, not a rate limit), but only when the refused
 * request actually carried Referer/Sec-Fetch; a bare 429 stays a
 * rate limit and is never pressed again. Every shape carries
 * empty-value removal markers, so player/download correction
 * cannot refill the header that just proved poisonous. A shape
 * crowns only on a real probe pass. No host is named here.
 */
internal fun probeHeaderShapes(
    headers: Map<String, String>,
    httpStatus: Int,
): List<Map<String, String>> {
    fun has(name: String): Boolean = headers.entries.any {
        it.key.equals(name, ignoreCase = true) && it.value.isNotBlank()
    }
    fun hasPrefix(prefix: String): Boolean = headers.entries.any {
        it.key.lowercase().startsWith(prefix) && it.value.isNotBlank()
    }
    if (httpStatus == 429 && !has("Referer") && !has("Referrer") &&
        !hasPrefix("sec-fetch-")
    ) return emptyList()
    if (httpStatus != 403 && httpStatus != 429) return emptyList()

    fun shape(
        drop: (String) -> Boolean,
        markers: Map<String, String>,
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((name, value) in headers) {
            if (!drop(name.lowercase())) out[name] = value
        }
        for ((name, value) in markers) {
            if (out.keys.none { it.equals(name, ignoreCase = true) }) {
                out[name] = value
            }
        }
        return out
    }

    val exactNoSecFetch = shape(
        drop = {
            it.startsWith("sec-fetch-") || it.startsWith("sec-ch-ua")
        },
        markers = mapOf("Sec-Fetch-Dest" to ""),
    )
    val originOnly = shape(
        drop = {
            it == "referer" || it == "referrer" ||
                it.startsWith("sec-fetch-") ||
                it.startsWith("sec-ch-ua")
        },
        markers = mapOf(
            "Referer" to "",
            "Sec-Fetch-Dest" to "",
        ),
    )
    val uaOnly = shape(
        drop = { it != "user-agent" },
        markers = mapOf(
            "Referer" to "",
            "Origin" to "",
            "Sec-Fetch-Dest" to "",
        ),
    )
    val ordered = if (httpStatus == 429) {
        listOf(originOnly, exactNoSecFetch, uaOnly)
    } else {
        listOf(exactNoSecFetch, originOnly, uaOnly)
    }
    val originalWire = com.raddstream.app.http.HttpHeaders.sanitize(headers)
    val seen = HashSet<Map<String, String>>()
    return ordered.filter { candidate ->
        val wire = com.raddstream.app.http.HttpHeaders.sanitize(candidate)
        wire != originalWire && seen.add(wire)
    }
}

/**
 * Probe-failure truth: the recipe DID mint a file URL, then the
 * probe of that URL (manifest/segment/head bytes) failed. Every
 * probe failure must carry mintedOk=true, or the report/log
 * misclassifies a dead minted file as a bridge/mint failure and
 * ranking learns the wrong lesson. Pre-mint engine failures keep
 * mintedOk=false.
 */
fun RecipeFailure.asMintedProbeFailure(): RecipeFailure =
    if (mintedOk) this else copy(mintedOk = true)

/**
 * Log-safe all-failed mint line: count + each failure summary.
 * Host, recipe id, detail and URL stay out; the per-recipe
 * DiagnosticsBus event already carries the host for the panel.
 * Play and Download log this same line so a silent all-host
 * failure is classifiable from logcat alone.
 */
fun mintFailureDiagnosticLine(failures: List<RecipeFailure>): String =
    "failures=" + failures.size +
        if (failures.isEmpty()) "" else
            " " + failures.joinToString(";") { it.diagnosticSummary() }

/**
 * Download error kind for an all-failed mint walk, from the actual
 * failure classes — never blanket host_refused. Refusal http
 * (401/403/404/410) is host-refused and wins over every other
 * class. An all-expired walk is link-expired (the copy is gone,
 * not a prepare hiccup). Any 429 with no refusal is rate-limited,
 * even mixed with timeout/network — the viewer must wait, not
 * retry at once. 5xx is transient gateway truth, so 5xx-only,
 * timeout, network, extract and invalid are prepare-failed
 * (retry re-mints / waves to an untried copy). Empty failures
 * (no recipe in plan) is prepare-failed.
 * Returns a DeviceDownloadErrorKind spelling; kept as a plain
 * string here so the recipe layer stays download-agnostic.
 */
fun downloadErrorKindForMintFailures(failures: List<RecipeFailure>): String {
    if (failures.isEmpty()) return "prepare_failed"
    if (failures.any {
            it.errorClass == RecipeErrorClass.HTTP_STATUS &&
                it.httpStatus in setOf(401, 403, 404, 410)
        }) return "host_refused"
    if (failures.all { it.errorClass == RecipeErrorClass.EXPIRED }) {
        return "link_expired"
    }
    if (failures.any {
            it.errorClass == RecipeErrorClass.HTTP_STATUS && it.httpStatus == 429
        }) return "rate_limited"
    return "prepare_failed"
}

/** The result of running one recipe. */
sealed class RecipeOutcome {
    /** A file URL was minted; playback/download may start with it. */
    data class Minted(val minted: MintedRecipe) : RecipeOutcome()

    /** The recipe failed; see [failure] for the class and step. */
    data class Failed(val failure: RecipeFailure) : RecipeOutcome()
}

/**
 * A minted file URL and everything the player needs to use it. The URL
 * itself is never stored anywhere — it lives in memory for this play
 * only, and dies with the session.
 */
data class MintedRecipe(
    val recipe: WireRecipe,
    /** The fresh file URL. Never logged, never persisted, never reported. */
    val fileUrl: String,
    /** Per-URL headers for the final play/download request (sanitised). */
    val headers: Map<String, String>,
    /** Epoch millis when the mint happened — the re-mint clock reads it. */
    val mintedAtMs: Long,
    /** Band this mint actually asked for (Auto race winner band,
     *  manual exact band). Null on old payloads/tests. The player
     *  locks THIS band once — never the pre-race guess. */
    val band: String? = null,
    /** Probe-measured Range truth: true 206, false Range ignored
     *  (200, no Content-Range — vstream/filesunny/gd/todayfiles
     *  shape), null unknown/HLS. No-range copies still play from
     *  start, lose races to range copies, and stage seekable=
     *  false so resume/scrub uses the Range-guaranteed proxy. */
    val rangeSupported: Boolean? = null,
    /** Exact progressive head bytes the probe already fetched
     *  (Range 0- / plain GET from byte 0). Fed to the player
     *  cache so Play does not refetch moov/head. Empty for
     *  HLS/DASH manifests and text-only fakes. */
    val probeHeadBytes: ByteArray = ByteArray(0),
    /** Head bytes may be cached under [fileUrl]: progressive,
     *  from byte 0, no cross-host redirect (a cross-host hop
     *  may rotate copies; same-host/no redirect is the same
     *  resource the player will open). */
    val probeHeadCacheSafe: Boolean = false,
    /** Total size from Content-Range when the probe proved it. */
    val probeTotalBytes: Long? = null,
    /** Monotonic mint stamp (nanoTime millis) beside the wall
     *  stamp: age survives wall-clock rollback. 0 = unstamped
     *  (old payloads and tests), wall age then decides. */
    val mintedAtElapsedMs: Long = 0L,
    /** Optional-provider group (0-based, step order) whose step
     *  bound this file_url, when the recipe carries an optional
     *  get/decode/extract chain (videst shape). Null when a
     *  non-optional step bound it or provenance is unknown
     *  (old payloads/tests). The runner excludes exactly this
     *  group on a probe 403/410 instead of re-minting the same
     *  provider and burning the fallback providers untried. */
    val boundOptionalGroup: Int? = null,
    /** How many optional file_url groups the recipe carries.
     *  0/1 = no provider fallback exists; >=2 = excluding the
     *  bound group can still reach an untried provider. */
    val optionalGroupCount: Int = 0,
    /** Split A/V: recipe extract bound a separate audio stream
     *  (audio_url alias) beside file_url. Null = muxed/none.
     *  Never logged/persisted, same lifetime as fileUrl. */
    val audioUrl: String? = null,
    /** Recipe extract bound a subtitle file (subtitle_url alias). */
    val subtitleUrl: String? = null,
) {
    /** The one mint lifetime every door reads: earliest of the
     *  server refresh points and mint TTL, capped, with a
     *  bounded default when the server named none. Unknown TTL
     *  is never unbounded reuse and never durable expiry. */
    fun effectiveTtlSeconds(): Long {
        val mintTtlSeconds = recipe.mintTtlSeconds
            ?.takeIf { it > 0 }?.coerceAtMost(MAX_MINT_TTL_SECONDS)
        val refreshBeforeExpirySeconds =
            recipe.expiryRefreshHint?.refreshBeforeExpirySeconds
                ?.takeIf { it > 0 }
        val refreshBeforeExpiryAt = mintTtlSeconds
            ?.minus(refreshBeforeExpirySeconds ?: 0L)
            ?.takeIf { it > 0L }
        return listOfNotNull(
            recipe.expiryRefreshHint?.refreshAfterSeconds
                ?.takeIf { it > 0L }?.coerceAtMost(MAX_MINT_TTL_SECONDS),
            recipe.refreshAfterSeconds
                ?.takeIf { it > 0L }?.coerceAtMost(MAX_MINT_TTL_SECONDS),
            refreshBeforeExpiryAt,
            mintTtlSeconds,
        ).minOrNull() ?: DEFAULT_MINT_TTL_SECONDS
    }

    /** Expiry stamp for the minted rendition, epoch seconds:
     *  mintedAt plus the effective TTL, always stamped. */
    fun expiresAtEpochSeconds(): Long =
        mintedAtMs / 1000L + effectiveTtlSeconds()

    /** Mint age: monotonic when both stamps exist, else wall.
     *  Negative (rollback with no monotonic proof) stays
     *  negative so callers read it as not fresh. */
    fun ageMs(nowMs: Long, nowElapsedMs: Long = 0L): Long =
        if (mintedAtElapsedMs > 0L && nowElapsedMs > 0L) {
            nowElapsedMs - mintedAtElapsedMs
        } else {
            nowMs - mintedAtMs
        }

    /** True when the server's refresh point or mint TTL has
     *  elapsed. A wall-clock rollback (now before the mint
     *  stamp, no monotonic proof) requires refresh: it must
     *  never read as a fresh mint. */
    fun requiresRefresh(nowMs: Long, nowElapsedMs: Long = 0L): Boolean {
        val age = ageMs(nowMs, nowElapsedMs)
        if (age < 0L) return true
        return age >= effectiveTtlSeconds() * 1000L
    }

    companion object {
        const val DEFAULT_MINT_TTL_SECONDS: Long = 300L
        private const val MAX_MINT_TTL_SECONDS: Long = 86_400L
    }
}

/**
 * 3902: Auto (and every play launch) races the recipe plan whenever
 * it is non-empty — the parallel mint+probe race is the automatic
 * host fallback, so a candidate handle must not short-circuit it and
 * leave cineverse/vidrift untried behind a refusing rank-1. The
 * candidate path is only for no-plan, or after the race all-fails.
 * Pure so Detail/Player launch sites and tests share one rule.
 */
fun shouldRaceRecipePlan(plan: RecipePlan?): Boolean =
    plan != null && plan.recipes.isNotEmpty()

/**
 * Filesunny 409 (31 Dec 2026, release 3133 device proof): a Detail
 * ladder rung built from the v2 print links carries NO recipe plan
 * (recipes live only in the /api/v2/play bundle), so gating the
 * print path on [shouldRaceRecipePlan] sent every explicit-band /
 * first-tap ladder play straight to the legacy /api/v1/stream door
 * with plan=false staged — which the backend refuses 409
 * recipe_mint_required for recipe copies. The print path is the
 * only door that fetches the bundle recipes and mints on-device,
 * so a ladder play whose handle belongs to a known print always
 * routes there (its candidate fallback still covers race-all-fail
 * and no-recipe bundles). No print (recipe-only local handle,
 * deep link) keeps the direct staged-plan path exactly as before.
 */
fun ladderPlayUsesPrintPath(hasPrint: Boolean, playsHere: Boolean): Boolean =
    hasPrint && playsHere

/**
 * Todayfiles/gd 409 (31 Dec 2026): an explicit ladder pick whose
 * handle no print carried (printMiss) fell through playLadder's
 * direct path and emitted PlayStream with plan=false staged —
 * the player then loaded the legacy /api/v1/stream door, which
 * the backend refuses 409 recipe_mint_required for recipe
 * copies. A rung is a plan-less recipe copy when it carries no
 * raceable plan but names a recipe (recipeId, a local recipe-
 * handle) or only plays via a recipe (playsHere while the
 * winner handle itself is not playable). Such a rung must
 * route playPrint (resolved print) / playBest — never emit a
 * plan-less PlayStream. Pure.
 */
fun isPlanLessRecipeCopy(
    handle: String?,
    recipeId: String?,
    winnerPlayable: Boolean?,
    playsHere: Boolean,
    plan: RecipePlan?,
): Boolean =
    !shouldRaceRecipePlan(plan) && playsHere && (
        !recipeId.isNullOrBlank() ||
            handle?.trim()?.startsWith("recipe-") == true ||
            winnerPlayable == false
        )

/**
 * Candidate-fallback guard (31 Dec 2026): after a mint race
 * all-fails, the v2 candidate winner may only load when it is
 * not itself a recipe copy left plan-less. A winner whose host
 * is in the raced plan is a recipe copy: if staging its plan
 * was dropped (generation flip), loading it is the guaranteed
 * 409 door. No plan, a staged plan (player mints first), or a
 * winner outside the plan (true direct candidate) may load.
 * Pure.
 */
fun candidateFallbackAllowed(
    hasRecipePlan: Boolean,
    stagedPlanPresent: Boolean,
    winnerHostInPlan: Boolean,
): Boolean = !hasRecipePlan || stagedPlanPresent || !winnerHostInPlan

/**
 * Player-door guard (31 Dec 2026): a handle Detail marked as a
 * recipe copy with no staged plan must fail honestly in the
 * player, never load the legacy stream door (409
 * recipe_mint_required). A staged plan mints first; a direct
 * URL / live manifest / unmarked legacy handle loads as before.
 * Pure.
 */
fun noPlanRecipeStreamDoorAllowed(
    isRecipeHandle: Boolean,
    plan: RecipePlan?,
    hasDirectUrl: Boolean,
    isLiveManifest: Boolean,
): Boolean =
    !isRecipeHandle || shouldRaceRecipePlan(plan) ||
        hasDirectUrl || isLiveManifest

/**
 * Tiers extract retry (31 Dec 2026, todayfiles/gd download):
 * extract_failed on a tiers-shaped recipe (tiers step read, or
 * the file_url extract after a tiers/mint walk) is tier-shape
 * truth, not band truth — the wanted tier's mint answered
 * without a Location / the tiers body carried no first tier,
 * while another tier may mint. That earns ONE alt-tier walk
 * even when band truth is proven (exact-band alts stay
 * at/below wanted, relabelled by the forced seed). HTTP
 * refusals on proven copies keep the old honesty. Pure.
 */
fun tiersExtractAltTierRetry(
    failure: RecipeFailure,
    hasTiersStep: Boolean,
    failedStepOut: String?,
): Boolean =
    failure.errorClass == RecipeErrorClass.EXTRACT_FAILED &&
        (hasTiersStep || failedStepOut?.trim()?.lowercase() in
            setOf("file_url", "tier", "tiers"))

/**
 * Filesunny 403 hardening (30 Dec 2026): the band a device mint
 * actually serves — the plan's stamped band, else the minted
 * recipe's own band. The print resolution (1080p) is NOT this
 * band when the race winner minted 720p; beacon/failover labels
 * reading the print minted the wrong band on refusal.
 */
fun RecipePlan.mintedBand(): String? =
    band?.trim()?.takeIf { it.isNotEmpty() }
        ?: recipeById(mintedRecipeId)?.band?.trim()?.takeIf { it.isNotEmpty() }
        ?: remintRecipe()?.band?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Player-door rule: a staged recipe plan mints on THIS device
 * before any legacy `/api/v1/stream` load — that redirector URL
 * is server-minted and IP-bound, so a host like filesunny
 * answers it 403 while the device-minted winner plays. The
 * stream URL is last resort only: no plan, a direct URL already
 * staged, or a live manifest. A plan whose every recipe was
 * already tried still mints first (31 Dec 2026): the backend
 * refuses the legacy stream door for recipe copies with
 * 409 recipe_mint_required, so candidate fallback loading it
 * is a known dead end, never a playable last resort. The mint
 * caller clears the tried set when it covers every recipe, so
 * this is one fresh on-device attempt, not a dead-set loop.
 */
fun shouldMintBeforeStream(
    plan: RecipePlan?,
    hasDirectUrl: Boolean,
    isLiveManifest: Boolean,
): Boolean =
    !hasDirectUrl && !isLiveManifest && shouldRaceRecipePlan(plan)

/**
 * Skip-409 (31 Dec 2026): after a mint-all-fail on a non-empty
 * staged plan the legacy `/api/v1/stream` door must NOT load —
 * the backend refuses it 409 recipe_mint_required for recipe
 * copies, so that load is a guaranteed-dead attempt that only
 * burns the start watchdog and a re-mint cycle before the
 * honest give-up. The stream door stays only where minting was
 * never required: no/empty plan, a direct URL already staged,
 * or a live manifest.
 */
fun shouldLoadStreamDoorAfterMintFail(
    plan: RecipePlan?,
    hasDirectUrl: Boolean,
    isLiveManifest: Boolean,
): Boolean =
    !shouldMintBeforeStream(plan, hasDirectUrl, isLiveManifest)

/**
 * One same-recipe re-mint on a pre-first-frame HTTP 403, or
 * 409 recipe_mint_required (backend now refuses a stale staged
 * stream URL that way; Revyl reproof: beacon http=409,
 * firstFrame=-1, race winner never played): the
 * loaded URL was server-minted/IP-bound (or a stale mint), so
 * re-mint the SAME recipe at the SAME (minted) band on-device
 * and load it at once, before any next-host/band walk. Once
 * only — a second 403 is a real refusal and falls through to
 * the ordinary host walk. Local copies and mid-play expiry
 * keep their own paths.
 */
fun shouldRemintSameRecipeOn403or409(
    httpStatus: Int,
    beforeFirstFrame: Boolean,
    isLocalCopy: Boolean,
    alreadyRemintedSame: Boolean,
    plan: RecipePlan?,
): Boolean =
    (httpStatus == 403 || httpStatus == 409) && beforeFirstFrame && !isLocalCopy &&
        !alreadyRemintedSame && shouldRaceRecipePlan(plan) &&
        plan!!.remintRecipe()?.recipeId != null

/** The ranked recipe set for one play, as the runner sees it. */
// Batch B: every recipe past its proof TTL. Stale is a
// revalidation trigger, never a block: callers refresh first
// and fall back to this plan when the refresh cannot land.
internal fun RecipePlan.allRecipesStale(nowSeconds: Long): Boolean {
    val ordered = ordered()
    return ordered.isNotEmpty() && ordered.all { it.isStale(nowSeconds) }
}

data class RecipePlan(
    val recipes: List<WireRecipe>,
    val releaseId: Long? = null,
    val band: String? = null,
    /** Server unix seconds from /play — the staleness clock. */
    val serverTimeSeconds: Long? = null,
    /** Report endpoint from /play, or the default when absent. */
    val reportEndpoint: String? = null,
    val recommendedRecipeId: String? = null,
    /** Play-response protocol for the minted copy (hls/progressive/dash), if served. */
    val protocol: String? = null,
    /**
     * Which recipe minted the URL now playing, once a mint has happened.
     * Set by the play launcher (the staged copy), never by the server —
     * the mid-play re-mint re-runs THIS recipe, not the recommended one,
     * because the recommended one may have changed since.
     */
    val mintedRecipeId: String? = null,
    /**
     * 3941 flaw 3: the same copy's proven audio languages (the print /
     * rung the viewer picked), e.g. ["Hindi"]. The mint race filters
     * recipes by it before racing, so a same-band copy in the wrong
     * language can never win Play or Download. Empty = the caller did
     * not name them; [wantedAudioLanguages] then falls back to the
     * recommended/minted recipe's own proven languages. Gson note:
     * plans persisted before this field decode it as null — the codec
     * normalises, and every read here goes through
     * [wantedAudioLanguages] which tolerates that.
     */
    val audioLanguages: List<String> = emptyList(),
    /** Wave fetch: server said more ranked recipes exist past this
     *  batch. False = truly no more (stop, honest card/fallback);
     *  null = server did not say (unknown — one deduped probe). */
    val hasMoreRecipes: Boolean? = null,
    /** Total ranked recipes for this copy/band, when served. */
    val totalRecipes: Int? = null,
    /** Recipe ids from earlier waves that already failed mint or
     *  first frame in this play; excluded from the next wave fetch
     *  so the server never re-serves a dead copy. Gson note: plans
     *  persisted before this field decode it as null — every read
     *  goes through orEmpty(), codec normalises too. */
    val triedRecipeIds: List<String> = emptyList(),
    /**
     * APK4673 Steps: viewer's subtitle language in force (Urdu /
     * Hindi / English / Off), stamped by Detail/Player. Copy
     * selection ranks by the subtitle chain (Urdu>Hindi>English)
     * so a proven-none/English-only copy never crowns over the
     * Urdu copy Detail claimed. Null = unstamped (old plans):
     * generic track truth only, exactly as before.
     */
    val subtitleLanguage: String? = null,
) {
    /** Chain tier of [recipe] under this plan's subtitle preference. */
    fun subtitleTier(recipe: WireRecipe): Int =
        subtitleChainTier(recipe, subtitleLanguage)

    /**
     * Recipes in try order: recommended first, then by rank — except
     * 3864 lane D download mirrors ([WireRecipe.downloadOnly]) always
     * sort after same-copy recipes, whatever rank the server sent:
     * the play copy is the download copy first, a mirror is fallback.
     * A plan carrying mirrors may hold up to 6 (3 same-copy + mirrors);
     * play plans keep the spec cap of 3. FIFO queue order is untouched
     * (lane C) — this only orders tries inside one download.
     */
    fun ordered(): List<WireRecipe> {
        // Lane10b: proof truth before server rank — a rank-1
        // wrong-duration or stale-proof copy must not race ahead
        // of a correct fresh copy (server rank already encodes
        // this, but recommended/wave reordering dropped it).
        fun tier(r: WireRecipe) = listOf(
            if (r.downloadOnly == true) 1 else 0, r.proofTier(),
            r.durationTier(), subtitleTier(r),
            if (r.proofStale == true) 1 else 0,
        )
        fun tierLess(a: List<Int>, b: List<Int>): Boolean {
            for (i in a.indices) if (a[i] != b[i]) return a[i] < b[i]
            return false
        }
        val ranked = recipes.orEmpty().filterNotNull().sortedWith(
            compareBy<WireRecipe> { it.downloadOnly == true }
                .thenBy { it.proofTier() }
                .thenBy { it.durationTier() }
                .thenBy { subtitleTier(it) }
                .thenBy { it.proofStale == true }
                .thenBy { it.rank ?: Int.MAX_VALUE },
        ).distinctBy { recipeIdentityKey(it) }
            .take(MAX_PLAN_RECIPES)
        val recommended = recommendedRecipeId?.takeIf { it.isNotBlank() }
            ?.let { id -> ranked.firstOrNull { it.recipeId == id } }
            // A recommendation jumps only inside its own proof
            // tier: never a mirror over same-copy, never wrong /
            // stale over correct / fresh.
            ?.takeIf { rec -> ranked.none { tierLess(tier(it), tier(rec)) } }
            ?: return ranked
        return listOf(recommended) + ranked.filter { it !== recommended }
    }

    /** The recipe the server ranks first, or the first usable one.
     *  3872: a download mirror never becomes the recommended (play)
     *  recipe while a same-copy recipe exists. */
    fun recommendedRecipe(): WireRecipe? {
        val ordered = ordered()
        return ordered.firstOrNull { it.downloadOnly != true }
            ?: ordered.firstOrNull()
    }

    fun recipeById(id: String?): WireRecipe? =
        id?.takeIf { it.isNotBlank() }?.let { wanted ->
            recipes.orEmpty().filterNotNull().firstOrNull { it.recipeId == wanted }
        }

    /** The recipe a mid-play expiry re-runs: the one that minted, else the recommended. */
    fun remintRecipe(): WireRecipe? = recipeById(mintedRecipeId) ?: recommendedRecipe()

    /**
     * F2 same-copy pin (27 Dec 2026): the recipe identity a download
     * row must carry — the minted/playing recipe when a mint already
     * happened, else the recommended one. Pinning the recommended id
     * while a different recipe minted the playing copy made the row
     * resume/re-mint a copy the viewer never watched.
     */
    fun pinnedRecipeId(): String? =
        mintedRecipeId?.takeIf { it.isNotBlank() } ?: recommendedRecipeId

    /**
     * 3849: the host this copy comes from, for display only (detail /
     * player / download / error) so a per-host play verdict is possible.
     * The minted recipe's host wins; before a mint the recommended
     * recipe's host is the honest preview. Null when the server sent
     * none — never guessed from a URL.
     */
    /**
     * 3884: can this recipe serve [wanted] band? Recipe `band` is the
     * copy's TOP band (1080p master); quality_options lists every
     * variant/tier it carries, and an HLS master adapts inside itself.
     * Same-height-only filtering dropped ALL hosts for Auto 540/480
     * rungs (Grey/Bandaa 3884: race never ran, no fallback hop).
     * Progressive with known options must list the band exactly —
     * never silently serve a different quality file.
     */
    fun coversBand(recipe: WireRecipe, wanted: String?): Boolean {
        if (wanted == null) return true
        // APK4414 truth cover: a 720p label whose exact/mint/band_map
        // truth is 1080 does NOT cover manual/Auto 720 — minting it
        // seeded the 1080 file under a 720 label (black, every
        // quality tap re-minting the same above-band file). It
        // covers its truth category instead; tier-2 fallback in
        // the runner still tries it when nothing honest plays.
        // Vidara exact-band (31 Dec 2026): exact truth decides the
        // category, in BOTH directions. max() ignored an exact tier
        // BELOW the label (band=1080p, exact_band=720p read 1080),
        // so a manual/download 1080 promise landed on the 720 file.
        // Order: exact height, exact_band, mint/band_map seed, then
        // the band label — the first proven truth wins, never the
        // tallest word. Category collapse stays: exact 800p is the
        // 720p category, exact 1040p the 1080p category.
        fun truthCategory(
            band: String?, mint: String?, exact: String?, height: Int?,
        ): String? = QualityCategory.labelForHeight(
            height?.takeIf { it > 0 }
                ?: QualityCategory.heightOf(exact)
                ?: QualityCategory.heightOf(mint)
                ?: QualityCategory.heightOf(band) ?: 0,
        )
        val wantedCategory = QualityCategory.labelOf(wanted) ?: return true
        val options = recipe.qualityOptions.orEmpty().filterNotNull()
        if (options.any { option ->
                val mapSeed = recipe.bandMap.orEmpty().entries.firstOrNull {
                    QualityCategory.labelOf(it.key) ==
                        QualityCategory.labelOf(option.band ?: option.qualityCategory)
                }?.value
                truthCategory(
                    option.band ?: option.qualityCategory,
                    option.mintBand ?: mapSeed, option.exactBand,
                    option.exactHeight ?: option.height,
                ) == wantedCategory && wantedCategory != null
            }) return true
        if (options.isEmpty() && recipe.band != null) {
            val mapSeed = recipe.bandMap.orEmpty().entries.firstOrNull {
                QualityCategory.labelOf(it.key) == QualityCategory.labelOf(recipe.band)
            }?.value
            if (truthCategory(
                    recipe.band, recipe.mintBand ?: mapSeed,
                    recipe.exactBand, null,
                ) == wantedCategory && wantedCategory != null
            ) return true
        }
        if (recipe.band == null && options.isEmpty()) return true
        // Vidara exact-band: proven exact options are the variant
        // truth — no HLS top-band rescue past them. Options
        // [1080/exact1040, 480/exact480] carry no 720 variant, so
        // coversBand(720) is false even though the master top is
        // 1080; the tapped/downloaded variant would be 480. The
        // runner tier-2 fallback still tries the copy, so nothing
        // is skipped forever. Seed-only options are guesses, not
        // proof (mintBandFor uses the same proven filter), and
        // label-only options keep the adapt-down rescue below:
        // unknown variant truth is not proven-absent (3884).
        val exactProven = options.any { option ->
            option.seedOnly != true &&
                option.qualityTruth != "seed_unproven" &&
                ((option.exactHeight ?: option.height)?.takeIf { it > 0 } != null ||
                    QualityCategory.heightOf(option.exactBand) != null)
        }
        if (exactProven) return false
        // Unknown protocol with a proven band mismatch is not a
        // tier-1 cover (quality honesty / switch narrowing), but
        // the runner still tries it as forced tier-2 fallback when
        // quality copies fail — never skipped forever.
        val protocol = WireRecipe.normalizeProtocol(recipe.protocol)
        if (protocol == null || protocol == "progressive") return false
        // HLS/DASH master adapts DOWN inside itself, never up: a
        // 480p master cannot serve a 720p rung. Unknown heights
        // (band words we cannot read) still race. A proven recipe
        // exact_band caps the top: band=1080p with exact_band=720p
        // adapts down from 720, it never rescues a 1080 promise.
        fun height(band: String?): Int = QualityCategory.heightOf(band) ?: 0
        val top = QualityCategory.heightOf(recipe.exactBand)
            ?: height(recipe.band)
        val want = height(wanted)
        if (top <= 0 || want <= 0) return true
        return top >= want
    }

    /**
     * 3941 flaw 3: the audio languages this plan must stay on, as
     * canonical codes. The caller's named languages win; else the
     * minted recipe's (the copy actually playing), else the
     * recommended recipe's (the copy the server ranked for this
     * print). Empty = language unproven everywhere — the race then
     * filters nothing, exactly as before this fix, rather than
     * refusing every host on a guess.
     */
    fun wantedAudioLanguages(): Set<String> {
        val named = canonicalLanguages(audioLanguages)
        if (named.isNotEmpty()) return named
        val minted = recipeById(mintedRecipeId)
        if (minted != null) {
            val fromMinted = canonicalLanguages(recipeAudioLanguages(minted))
            if (fromMinted.isNotEmpty()) return fromMinted
        }
        val recommended = recommendedRecipe()
        return if (recommended == null) emptySet()
        else canonicalLanguages(recipeAudioLanguages(recommended))
    }

    /**
     * 3941 flaw 3: can this recipe serve the plan's copy language?
     * A recipe whose PROVEN audio languages are disjoint from the
     * wanted set is a different-language copy and must never race —
     * same band is not same copy. A recipe with no proven languages
     * (unknown truth) still races: unknown is not proven-wrong, and
     * filtering it would kill every host on old payloads. A
     * download-only mirror obeys the same rule — a mirror in another
     * language is not a fallback, it is a different download.
     */
    fun matchesAudioLanguage(recipe: WireRecipe): Boolean {
        val wanted = wantedAudioLanguages()
        if (wanted.isEmpty()) return true
        val proven = canonicalLanguages(recipeAudioLanguages(recipe))
        if (proven.isEmpty()) {
            // Proven no-audio is complete info, not unknown:
            // last-resort tier only, never same-language tier.
            val truth = recipe.audioTruth?.trim()?.lowercase()
            return truth != "manifest_proven_none" && truth != "proven_none"
        }
        return proven.any { it in wanted }
    }

    /** Every proven audio language a recipe copy carries (flat list,
     *  track objects, and per-band options — same server truth). */
    private fun recipeAudioLanguages(recipe: WireRecipe): List<String> =
        recipe.audioLanguages.orEmpty() +
            recipe.audioTracks.orEmpty().mapNotNull { it.language } +
            recipe.qualityOptions.orEmpty().filterNotNull().flatMap { option ->
                option.audioLanguages.orEmpty() +
                    option.audioTracks.orEmpty().mapNotNull { it.language }
            }

    private fun canonicalLanguages(raw: List<String>?): Set<String> =
        raw.orEmpty().mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }
            .filter { it.isNotBlank() && it != "und" && it != "unknown" }
            .toSet()

    /**
     * 3941 flaw 2: the other-protocol same-copy download fallback.
     * When the row's protocol mint all-fails at zero bytes, a plan
     * recipe of the OTHER downloadable protocol (hls <-> progressive)
     * at the same band and same audio language may take the row over.
     * Null when bytes already moved (a partial file is never silently
     * swapped for a different copy), when the current protocol is not
     * one of the two downloadable shapes, or when no such recipe
     * exists. Size is the fallback copy's own proven/estimated size —
     * never the dead copy's frozen total.
     */
    fun crossProtocolDownloadFallback(
        currentProtocol: String?,
        bytesDownloaded: Long,
    ): CrossProtocolFallback? {
        // Low-bytes transfer fallback: a stalled/refused drive may
        // discard a few MB and switch shape; past the ceiling the
        // moved bytes win and no swap is offered.
        if (bytesDownloaded > 16L * 1024 * 1024) return null
        val current = WireRecipe.normalizeProtocol(currentProtocol)
        val target = when (current) {
            "progressive" -> "hls"
            "hls" -> "progressive"
            else -> return null
        }
        val candidates = ordered().filter { recipe ->
            // Batch B: a play-only recipe is no download fallback.
            recipe.downloadEligible() &&
                WireRecipe.normalizeProtocol(recipe.protocol) == target &&
                coversBand(recipe, band) &&
                matchesAudioLanguage(recipe)
        }
        if (candidates.isEmpty()) return null
        // Same-copy recipes before download mirrors (ordered() already
        // sorts mirrors last); size from the first candidate that
        // proves one, exact before estimate.
        val exact = candidates.firstNotNullOfOrNull { recipe ->
            recipe.sizeBytes?.takeIf { it > 0L }
                ?: recipe.qualityOptions.orEmpty().filterNotNull()
                    .firstOrNull { sameBandHeight(it.band, band) }
                    ?.sizeBytes?.takeIf { it > 0L }
        }
        val estimate = candidates.firstNotNullOfOrNull { recipe ->
            recipe.sizeEstimateBytes?.takeIf { it > 0L }
                ?: recipe.qualityOptions.orEmpty().filterNotNull()
                    .firstOrNull { sameBandHeight(it.band, band) }
                    ?.sizeEstimateBytes?.takeIf { it > 0L }
        }
        return CrossProtocolFallback(
            protocol = target,
            sizeBytes = exact ?: estimate ?: 0L,
            // HLS totals are estimates until the manifest proves them;
            // a progressive exact size is frozen truth.
            sizeApprox = target == "hls" || exact == null,
            sizeExact = target != "hls" && exact != null,
            hostName = candidates.firstNotNullOfOrNull { cleanHostName(it.host) },
        )
    }

    /** 3941 flaw 2: see [crossProtocolDownloadFallback]. */
    data class CrossProtocolFallback(
        val protocol: String,
        val sizeBytes: Long,
        val sizeApprox: Boolean,
        val sizeExact: Boolean,
        val hostName: String? = null,
    ) {
        val toHlsFile: Boolean get() = protocol == "hls"
    }

    /**
     * 3872 + P0-3: next ranked PLAY recipe after [currentId], wrapping
     * to the earlier ranks (manual vidrift refusing must still try
     * vidout/cineverse), skipping [triedIds] and download-only mirrors.
     * Same-band (or band-covering) copies first, in rank order — a host
     * hop keeps quality/language while any such copy is untried. Only
     * when NO same-band copy is left may the highest LOWER band rescue
     * (a working 720p beats a refused 1080p error card); never a higher
     * band — that would break the quality lock, Data Saver and the
     * premium gate. Language truth filters both tiers.
     */
    fun nextRecipeAfter(
        currentId: String?,
        triedIds: Set<String> = emptySet(),
        band: String? = null,
    ): WireRecipe? {
        val wanted = band ?: this.band
        val candidates = orderedFrom(currentId, triedIds + setOfNotNull(currentId))
            .filter { it.downloadOnly != true && matchesAudioLanguage(it) }
        candidates.firstOrNull { coversBand(it, wanted) }?.let { return it }
        val wantedHeight = QualityCategory.heightOf(wanted) ?: return null
        return candidates
            .mapNotNull { recipe ->
                topBandHeight(recipe)
                    ?.takeIf { it < wantedHeight }
                    ?.let { height -> recipe to height }
            }
            // Highest lower band first; rank order breaks ties (stable).
            .sortedByDescending { it.second }
            .firstOrNull()?.first
    }

    /** Highest proven band height of [recipe] (top band or options). */
    fun topBandHeight(recipe: WireRecipe): Int? =
        (listOf(recipe.band) + recipe.qualityOptions.orEmpty().filterNotNull().map { it.band })
            .mapNotNull { QualityCategory.heightOf(it) }
            .maxOrNull()

    /**
     * P0-3: the band a hop to [recipe] must mint/label at. A covering
     * recipe keeps the wanted rung (a 1080p master serving a 720p rung
     * stays 720p); a lower-band rescue re-points the plan at the
     * rescue copy's own top band, so the mint never seeds the refused
     * 1080p into a 720p-only copy and the label never lies.
     */
    fun effectiveBandFor(recipe: WireRecipe, wanted: String?): String? {
        if (coversBand(recipe, wanted)) return wanted
        val top = QualityCategory.labelForHeight(topBandHeight(recipe) ?: 0)
            ?: return wanted
        // Watchdog/refused hop guard: a rescue copy's top band
        // above the wanted category must never re-point the
        // plan up (720p stall -> 1080p re-mint -> black again).
        // Lower rescues keep their honest top band.
        val wantedHeight = QualityCategory.heightOf(wanted) ?: return top
        val topHeight = QualityCategory.heightOf(top) ?: return wanted
        return if (topHeight > wantedHeight) wanted else top
    }

    /** 3872: this plan narrowed to [band] (manual quality switch carry). */
    fun forBand(band: String): RecipePlan? {
        val kept = ordered().filter { recipe ->
            recipe.downloadOnly != true && coversBand(recipe, band) &&
                matchesAudioLanguage(recipe)
        }
        if (kept.isEmpty()) return null
        val keptIds = kept.mapNotNull { it.recipeId }.toSet()
        return copy(
            recipes = kept,
            band = band,
            recommendedRecipeId = recommendedRecipeId?.takeIf { it in keptIds }
                ?: kept.firstOrNull()?.recipeId,
            mintedRecipeId = mintedRecipeId?.takeIf { it in keptIds },
        )
    }

    /**
     * 3902: a quality switch must never DROP the plan. [forBand] narrows
     * to recipes covering the new band; when none cover it (a 1080p
     * progressive plan switched to 480p) the full plan still carries,
     * re-pointed at the new band with no minted/recommended claim, so
     * switching back recovers its hosts and a mint attempt in the new
     * band honestly filters every non-covering recipe out instead of
     * silently serving the old quality. Null only for an empty plan.
     */
    fun carriedAcrossQualitySwitch(band: String): RecipePlan? {
        if (recipes.orEmpty().isEmpty()) return null
        return forBand(band) ?: copy(
            band = band,
            recommendedRecipeId = null,
            mintedRecipeId = null,
        )
    }

    /**
     * Same recipes, next lower proven band. A progressive recipe's
     * band is its TOP tier: when every host's 1080p file fails before
     * first frame (Stranger Things S1E1: download at 720p played,
     * streaming stayed black), the same recipes can mint their 720p
     * tier. Null when no lower quality option is proven.
     */
    fun lowerBandRescue(fromBand: String?): RecipePlan? {
        val fromHeight = QualityCategory.heightOf(fromBand ?: band) ?: return null
        val lower = recipes.orEmpty().filterNotNull()
            .filter { it.downloadOnly != true && matchesAudioLanguage(it) }
            .flatMap { it.qualityOptions.orEmpty().filterNotNull() }
            .mapNotNull { option -> option.band?.let { it to QualityCategory.heightOf(it) } }
            .filter { it.second != null && it.second!! < fromHeight }
            .maxByOrNull { it.second!! }?.first ?: return null
        return forBand(lower)
    }

    fun hostName(): String? =
        cleanHostName(remintRecipe()?.host) ?: cleanHostName(recommendedRecipe()?.host)

    /** 3864: every host this plan can mint from, rank order, distinct.
     *  The UI must name ALL of them — naming only the recommended host
     *  (vidout) hid cineverse/vidrift that the server also served. */
    /** Play hosts only by default; mirrors only for download UI. */
    fun allHostNames(forDownload: Boolean = false): List<String> =
        ordered().filter { forDownload || it.downloadOnly != true }
            .mapNotNull { cleanHostName(it.host) }.distinct()

    /** 3864: one manual host+quality choice per recipe, rank order. */
    data class HostChoice(
        val recipeId: String,
        val host: String,
        val band: String?,
        val rank: Int?,
        val downloadOnly: Boolean = false,
        val sameCopy: Boolean = false,
    )

    /** 3872: mirrors are download choices only, never Play rows. */
    fun hostChoices(forDownload: Boolean = false): List<HostChoice> =
        ordered().filter { forDownload || it.downloadOnly != true }
            .mapNotNull { recipe ->
                val id = recipe.recipeId?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                HostChoice(
                    recipeId = id,
                    host = cleanHostName(recipe.host) ?: "Host unknown",
                    band = recipe.band ?: band,
                    rank = recipe.rank,
                    downloadOnly = recipe.downloadOnly == true,
                    sameCopy = recipe.sameCopyPlayDownload == true,
                )
            }

    /**
     * 3864: try order starting at [startId] (manual pick / current copy),
     * then the following ranks, then the earlier ranks — every recipe
     * exactly once, minus [triedIds]. Rank order is the auto order;
     * a manual pick only moves the start, it never drops the rest.
     */
    fun orderedFrom(startId: String?, triedIds: Set<String> = emptySet()): List<WireRecipe> {
        val ordered = ordered()
        val start = ordered.indexOfFirst { it.recipeId == startId }
        val rotated = if (start < 0) ordered
            else ordered.drop(start) + ordered.take(start)
        return rotated.filter { it.recipeId !in triedIds }
    }

    /**
     * This plan re-pointed at a manual host pick (fallback = the rest).
     * 3872: mintedRecipeId stays null — the pick has not minted yet.
     * Marking it minted made the error walk skip the picked host
     * (candidate vidout playing, plan claiming cineverse minted, next
     * hop vidrift) — the manual pick was never tried.
     */
    fun startingAt(recipeId: String?): RecipePlan =
        if (recipeById(recipeId) == null) this
        else copy(recommendedRecipeId = recipeId, mintedRecipeId = null)

    /**
     * 3864: union of two plans for the same copy (detail tier + prepare,
     * same-band dedupe). First plan's metadata wins; recipes union by id
     * in rank order. Dropping the second plan dropped its hosts.
     */
    fun mergedWith(other: RecipePlan?): RecipePlan {
        if (other == null || other.recipes.orEmpty().isEmpty()) return this
        val byId = LinkedHashMap<String, WireRecipe>()
        for (recipe in recipes.orEmpty().filterNotNull() +
            other.recipes.orEmpty().filterNotNull()) {
            byId.putIfAbsent(recipeIdentityKey(recipe), recipe)
        }
        val mergedRecipes = byId.values.sortedWith(
            compareBy<WireRecipe> { it.downloadOnly == true }
                .thenBy { it.proofTier() }
                .thenBy { it.rank ?: Int.MAX_VALUE },
        )
        val mergedIds = mergedRecipes.mapNotNull {
            it.recipeId?.takeIf { id -> id.isNotBlank() }
        }.toSet()
        return copy(
            recipes = mergedRecipes,
            // Plan identity must name a recipe in the merged
            // plan: a recommended/minted id absent from it is
            // a different record, never this copy's pin.
            recommendedRecipeId = recommendedRecipeId
                ?.takeIf { it in mergedIds },
            mintedRecipeId = mintedRecipeId?.takeIf { it in mergedIds },
            // 3941 flaw 3: a merge must not drop the copy language —
            // first plan's named languages win, else the twin's.
            audioLanguages = audioLanguages.orEmpty()
                .ifEmpty { other.audioLanguages.orEmpty() },
            subtitleLanguage = subtitleLanguage ?: other.subtitleLanguage,
            // Wave truth must survive a merge: either side saying
            // "more exist" wins; an explicit false only stands when
            // neither side claims more. Tried ids union.
            hasMoreRecipes = when {
                hasMoreRecipes == true || other.hasMoreRecipes == true -> true
                hasMoreRecipes == false || other.hasMoreRecipes == false -> false
                else -> null
            },
            totalRecipes = totalRecipes ?: other.totalRecipes,
            triedRecipeIds = (triedRecipeIds.orEmpty() +
                other.triedRecipeIds.orEmpty()).distinct(),
        )
    }

    companion object {
        /**
         * Identity for dedupe: blank recipe_id copies are distinct
         * when link/copy/step shape differs — the old
         * host-rank-band key collapsed different fallback copies
         * into one and silently dropped hosts.
         */
        fun recipeIdentityKey(recipe: WireRecipe): String =
            recipe.recipeId?.takeIf { it.isNotBlank() }?.let { "id:$it" }
                ?: listOf(
                    recipe.host.orEmpty(), recipe.rank?.toString().orEmpty(),
                    recipe.band.orEmpty(), recipe.linkId?.toString().orEmpty(),
                    recipe.copyId?.toString().orEmpty(),
                    recipe.steps.orEmpty().filterNotNull().joinToString("|") {
                        "${it.type}:${it.url}:${it.out}"
                    }.hashCode().toString(),
                ).joinToString("-")

        /** Trim + cap a server host label; blank/URL-shaped values are not a name. */
        fun cleanHostName(raw: String?): String? {
            val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (text.contains("://") || text.contains('/') || text.contains(' ')) {
                // A bare domain ("streamwish.to") is a host name; a URL
                // or a sentence is not.
                if (!Regex("^[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$").matches(text)) return null
            }
            return text.take(40)
        }

        /** Category match: 540p=480p, 692p=720p, 1040p=1080p. */
        fun sameBandHeight(a: String?, b: String?): Boolean =
            QualityCategory.sameCategory(a, b)

        const val MAX_PLAN_RECIPES: Int = 12
        const val MAX_DOWNLOAD_RECIPES: Int = 6

        /** Default report endpoint (spec §2) when /play names none. */
        const val DEFAULT_REPORT_ENDPOINT: String = "/api/v2/recipe/report"
    }
}

/**
 * APK4673 Steps (title 29): subtitle-chain copy tier. Detail
 * claimed 14 embedded subtitles incl. Urdu on the vidrift copy;
 * the vidout fallback is proven-none and cineverse unknown, yet
 * speed crowned a no-Urdu copy. With a preference stamped, tier
 * is chain position: exact 0, Hindi/Urdu pair 1, English 2,
 * other proven language 3, unknown 4 (may carry Urdu — never
 * punished as none), proven-none 5. No preference / Off keeps
 * the generic APK4643 trackTier (proven 0, none 1, unknown 2).
 * Embedded tracks count: subtitle_languages + track objects +
 * per-band options, same server truth as audio.
 */
fun subtitleChainTier(recipe: WireRecipe, preferredSubtitle: String?): Int {
    val chain = com.raddstream.app.player.SubtitleTrackPolicy
        .chainCodes(preferredSubtitle)
    if (chain.isEmpty()) return recipe.trackTier()
    val proven = (
        recipe.subtitleLanguages.orEmpty().filterNotNull() +
            recipe.subtitleTracks.orEmpty().filterNotNull().mapNotNull { it.language } +
            recipe.qualityOptions.orEmpty().filterNotNull().flatMap { option ->
                option.subtitleLanguages.orEmpty().filterNotNull() +
                    option.subtitleTracks.orEmpty().filterNotNull().mapNotNull { it.language }
            }
        ).mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }
        .filter { it.isNotBlank() && it != "und" && it != "unknown" }
        .toSet()
    val rank = chain.indexOfFirst { it in proven }
    if (rank >= 0) return rank
    if (proven.isNotEmpty()) return 3
    val truth = recipe.subtitleTruth?.trim()?.lowercase()
    return if (truth == "manifest_proven_none" || truth == "proven_none") 5 else 4
}
