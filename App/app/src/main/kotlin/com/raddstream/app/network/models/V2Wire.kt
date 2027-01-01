package com.raddstream.app.network.models

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import com.raddstream.app.network.streamRedirectUrl

// Conditional proof truth, one predicate for every wire copy:
// conditional/unproven serving, unproven link/host, proof D, an
// unproven download verdict, or the server naming this the sole
// conditional copy. Conditional is NOT fatal -- the copy may
// serve and may download as a flagged last resort -- so canServe
// below excludes only fatal truth (conflict, disabled, dead).
internal fun conditionalProof(
    servingStatus: String?,
    linkProven: Boolean?,
    hostProven: Boolean?,
    proofLevel: String?,
    canDownloadProven: Boolean?,
    soleConditional: Boolean?,
): Boolean =
    servingStatus?.trim()?.lowercase() in setOf("conditional", "unproven") ||
        linkProven == false || hostProven == false ||
        proofLevel?.trim()?.uppercase() == "D" ||
        canDownloadProven == false || soleConditional == true

internal fun fatalServing(
    servingConflict: Boolean?,
    hostsEnabled: Boolean?,
    registryEnabled: Boolean?,
    linkStatus: String?,
    hostStatus: String?,
    servingStatus: String?,
): Boolean =
    servingConflict == true || hostsEnabled == false ||
        registryEnabled == false ||
        linkStatus?.trim()?.lowercase() in
            setOf("dead", "blocked", "disabled", "unavailable") ||
        hostStatus?.trim()?.lowercase() in
            setOf("dead", "blocked", "disabled", "unavailable") ||
        servingStatus?.trim()?.lowercase() in
            setOf("blocked", "dead", "disabled", "unavailable")

// Signed premium permission: shape is server-owned (token string
// today, object tomorrow), so it rides as JsonElement and only a
// plain string / named token field is ever extracted. Unknown
// shape stays unknown, never a parse crash on the whole answer.
fun JsonElement?.premiumPermissionToken(): String? {
    val el = this ?: return null
    if (el.isJsonPrimitive && el.asJsonPrimitive.isString) {
        return el.asString.trim().takeIf { it.isNotEmpty() }
    }
    if (el.isJsonObject) {
        for (key in listOf("token", "permission", "value")) {
            val v = el.asJsonObject.get(key)
            if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                return v.asString.trim().takeIf { it.isNotEmpty() }
            }
        }
    }
    return null
}

/*
 * v2 WIRE DTOs — the JSON the v2 contract said the server WOULD send (API_V2.md §14, §8.1,
 * §16.4), written down so the mapping layer is real code and not a wish.
 *
 * Phase 7 (D2): the premise this header was written under is gone — v2 IS served now
 * (rev-7 projection live since 2026-11-10; `POST /api/v2/play`, `GET /api/v2/suggest`,
 * `POST /api/v2/links/`, `POST /api/v2/episodes/`, `/api/v2/account` all allow-listed
 * in live nginx, and the GET catalog routes `browse`/`search`/`works/{id}` are served
 * by `catalog_api.py`). What is NOT true is that the server sends THESE shapes: the
 * real wire carries a structured `poster` object, `images:{poster,backdrops}`, prints
 * under `prints[]` with nested `audio`/`subtitles`/`coverage`, and links keyed by
 * `link_id` with no `play_url`. The guessed catalog DTOs that once sat here
 * (`WireWork`/`WireSeason`/`WireEpisode`/`WirePrint`/`WireLink`, zero callers)
 * were deleted 2026-12-13; the live catalog shapes are `V2CatalogWire.kt`.
 * What remains in this file is only DTOs with real callers (play, download
 * prepare, link report, episode offset, entitlements).
 *
 * Two decode-safety rules that are load-bearing here and nowhere else:
 *  1. NO field is typed as an enum. Gson would throw on a value added later; every enum is
 *     a String plus `fromWire(...)` in `toDomain()` (§16.6, pinned by EnumToleranceTest).
 *  2. NO collection has a non-empty default and no scalar is non-null unless the server
 *     guarantees it, because a partially-implemented v2 route is expected to answer with
 *     missing keys rather than crash.
 */

/** A `cat_entitlements` row (§11). */
data class WireEntitlement(
    val model: String? = null,
    val ownership: String? = null,
    @SerializedName("price_minor")
    val priceMinor: Int? = null,
    val currency: String? = null,
    val offers: List<String?> = emptyList(),
    val note: String? = null,
) {
    fun toDomain(): Entitlement = Entitlement(
        model = EntitlementModel.fromWire(model),
        ownership = Ownership.fromWire(ownership),
        priceMinor = priceMinor,
        currency = currency,
        offers = offers.filterNotNull(),
        note = note,
    )
}

/**
 * POST /api/v2/play (§8.1): one of release_id / episode_id / work_id. `prefer` orders
 * the ladder (`quality` | `speed` | `data_saver`); null means the server's default.
 * `device` is a caller-chosen label, truncated to 64 chars server-side.
 *
 * Salaar (2026-11-12): `legacyReleaseId` names the id's universe. A v1 detail
 * hands out legacy `releases.id` (true, the server default — null sends nothing,
 * so an older server reads it as true); a v2 detail hands out cat ids and must
 * send false, or the server translates the cat id through the legacy map to a
 * different title (live: Salaar 4K cat 1318138 became 1353016, The Strangers
 * Chapter 2). The two universes share numbers, so only the caller can say.
 */
data class WirePlayRequest(
    @SerializedName("release_id")
    val releaseId: Int? = null,
    @SerializedName("episode_id")
    val episodeId: Int? = null,
    @SerializedName("work_id")
    val workId: Int? = null,
    val prefer: String? = null,
    val device: String? = null,
    @SerializedName("legacy_release_id")
    val legacyReleaseId: Boolean? = null,
    /** Declares this client can decrypt aes-ctr copies on-device. Only an
     * explicit true counts server-side; a client that never sends it can
     * never be served such a winner. */
    @SerializedName("mega_decrypt")
    val megaDecrypt: Boolean = false,
    @SerializedName("copy_id") val copyId: Long? = null,
    val quality: String? = null,
    /** Wave fetch: recipe ids already tried (mint/first-frame failed);
     *  the server answers with the NEXT ranked batch, never these again.
     *  Null/empty on the first wave (server batch default is 3). */
    @SerializedName("exclude_recipe_ids")
    val excludeRecipeIds: List<String>? = null,
    @SerializedName("exclude_hosts")
    val excludeHosts: List<String>? = null,
    /** Recipes per batch; wave fetches ask for the same 3 as wave 1. */
    @SerializedName("batch_limit")
    val batchLimit: Int? = null,
)

/**
 * POST /api/v2/download/prepare (Dec 2026, verified-only downloads): pre-verify
 * one release's download links while the viewer is still on the detail page, so
 * the Download button only ever offers copies the server just proved playable.
 * The request names the same print [WirePlayRequest] names — the detail page's
 * best print — and `legacyReleaseId` names the id's universe exactly as play
 * does (Salaar, 2026-11-12): a v1 detail hands out legacy `releases.id` (true),
 * a v2 detail hands out a cat id (false), and the two universes share numbers,
 * so only the caller can say. The response lists ONLY the qualities that
 * verified, best-first; an empty `qualities` on HTTP 200 with `ok` true means
 * nothing verified — not an error. Each quality carries the server's own
 * sanitized filename, used verbatim for the download, and the opaque
 * `stream_id` handle the existing download path already takes.
 */
data class DownloadPrepareRequest(
    @SerializedName("release_id")
    val releaseId: Int,
    @SerializedName("legacy_release_id")
    val legacyReleaseId: Boolean,
    // Exact picked band (14 Dec 2026): without it the server hunts
    // every band on its 15 s deadline while the client abandons at
    // 9 s, so a cold 720p pick read "No download" falsely. Null =
    // Auto, all bands.
    val quality: String? = null,
    /** Phase A/C: exact copy requested; server must never substitute. */
    @SerializedName("copy_id") val copyId: Long? = null,
    @SerializedName("episode_id") val episodeId: Int? = null,
    // Prepare is browsing/preload, never download intent: the
    // server must probe (audit-only), not reserve a counted
    // slot/start. The real claim rides the claim door on tap.
    @SerializedName("claim_probe") val claimProbe: Boolean = true,
)

data class DownloadPrepareResponse(
    val ok: Boolean = false,
    @SerializedName("release_id")
    val releaseId: Int? = null,
    val qualities: List<VerifiedDownloadQuality> = emptyList(),
    /** Recipe-first download: ranked phone-mint recipes for the same copy. */
    val recipes: List<WireRecipe> = emptyList(),
    val protocol: String? = null,
    @SerializedName("mint_mode")
    val mintMode: String? = null,
    @SerializedName("server_time")
    val serverTime: Long? = null,
    @SerializedName("recommended_recipe_id")
    val recommendedRecipeId: String? = null,
    @SerializedName("report_endpoint")
    val reportEndpoint: String? = null,
    val reason: String? = null,
    val code: String? = null,
    @SerializedName("quality_unavailable") val qualityUnavailable: Boolean? = null,
    @SerializedName("copy_unavailable") val copyUnavailable: Boolean? = null,
    /** Same-copy identity/size the server names once at top level;
     * the repository copies these onto each quality so Detail's
     * Ready(qualities)-only state cannot drop them. */
    @SerializedName("copy_id") val copyId: Long? = null,
    @SerializedName("can_download") val canDownload: Boolean? = null,
    @SerializedName("can_download_proven") val canDownloadProven: Boolean? = null,
    @SerializedName("size_bytes") val sizeBytes: Long? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    // Contract proof envelope: backend pops link/host/proof off
    // each quality and names it once here; the repository copies
    // it back onto the same copy's qualities. Absent = unknown.
    val success: Boolean? = null,
    @SerializedName("premium_permission")
    val premiumPermission: JsonElement? = null,
    @SerializedName(value = "retry_after", alternate = ["retry_after_seconds"])
    val retryAfter: Long? = null,
    @SerializedName("request_id") val requestId: String? = null,
    val host: String? = null,
    @SerializedName("serving_status") val servingStatus: String? = null,
    @SerializedName("link_proven") val linkProven: Boolean? = null,
    @SerializedName("host_proven") val hostProven: Boolean? = null,
    @SerializedName("proof_level") val proofLevel: String? = null,
    @SerializedName("link_status") val linkStatus: String? = null,
    @SerializedName("host_status") val hostStatus: String? = null,
    @SerializedName("registry_enabled") val registryEnabled: Boolean? = null,
    @SerializedName("hosts_enabled") val hostsEnabled: Boolean? = null,
    @SerializedName("serving_conflict") val servingConflict: Boolean? = null,
    val downloadable: Boolean? = null,
    @SerializedName("link_id") val linkId: Long? = null,
    val band: String? = null,
    @SerializedName("sole_conditional") val soleConditional: Boolean? = null,
    // Server download counting: prepare may carry the claim block
    // (advisory at prepare time — the authoritative claim is taken
    // at the enqueue door, so browsing Detail never counts a
    // download). Shadow never blocks; an enforcing would-deny is
    // carried onto each quality so no door can drop it, and the
    // enqueue claim then denies in words + Premium sheet.
    val claim: DownloadClaimBlock? = null,
    @SerializedName("download_claim") val downloadClaim: DownloadClaimBlock? = null,
) {
    /** The prepare claim block under either spelling, if served. */
    val claimBlock: DownloadClaimBlock? get() = downloadClaim ?: claim
}

data class VerifiedDownloadQuality(
    /** "720p" — the quality label, the picker's row key, in the server's best-first order. */
    val quality: String? = null,
    /** The correct sanitized filename — the download uses it verbatim, never rebuilt client-side. */
    val filename: String? = null,
    /** The opaque handle for the existing download path — the same kind /api/v2/play returns. */
    @SerializedName("stream_id")
    val streamId: String? = null,
    /** Measured size in bytes, or null when the server never measured one. */
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    @SerializedName("size_is_per_band") val sizeIsPerBand: Boolean? = null,
    @SerializedName("size_scope") val sizeScope: String? = null,
    @SerializedName("size_estimate_bytes")
    val sizeEstimateBytes: Long? = null,
    /** APK4643: honest p25..p90 range beside the estimate point. */
    @SerializedName("size_estimate_low_bytes")
    val sizeEstimateLowBytes: Long? = null,
    @SerializedName("size_estimate_high_bytes")
    val sizeEstimateHighBytes: Long? = null,
    val band: String? = null,
    @SerializedName("copy_id")
    val copyId: Long? = null,
    @SerializedName("link_id")
    val linkId: Long? = null,
    @SerializedName("recipe_id")
    val recipeId: String? = null,
    /** Same-copy phone-mint recipes. Empty = legacy server-redirector download. */
    val recipes: List<WireRecipe> = emptyList(),
    /** Server protocol truth: hls | progressive | dash. Wins over URL suffix. */
    val protocol: String? = null,
    @SerializedName("download_mode")
    val downloadMode: String? = null,
    @SerializedName("download_url")
    val downloadUrl: String? = null,
    @SerializedName("http_headers")
    val httpHeaders: Map<String, String> = emptyMap(),
    val resumable: Boolean? = null,
    @SerializedName("accepts_ranges")
    val acceptsRanges: Boolean? = null,
    @SerializedName("same_copy_play_download")
    val sameCopyPlayDownload: Boolean? = null,
    @SerializedName("mint_mode")
    val mintMode: String? = null,
    // Top-level prepare metadata copied onto each quality by the repository,
    // so Detail's existing Ready(qualities) state cannot drop it.
    @SerializedName("release_id")
    val releaseId: Int? = null,
    @SerializedName("server_time")
    val serverTime: Long? = null,
    @SerializedName("recommended_recipe_id")
    val recommendedRecipeId: String? = null,
    @SerializedName("report_endpoint")
    val reportEndpoint: String? = null,
    /** 3856: host label for this download copy, when served. */
    val host: String? = null,
    @SerializedName("serving_status") val servingStatus: String? = null,
    @SerializedName("link_proven") val linkProven: Boolean? = null,
    @SerializedName("host_proven") val hostProven: Boolean? = null,
    @SerializedName("proof_level") val proofLevel: String? = null,
    @SerializedName("link_status") val linkStatus: String? = null,
    @SerializedName("host_status") val hostStatus: String? = null,
    @SerializedName("registry_enabled") val registryEnabled: Boolean? = null,
    @SerializedName("hosts_enabled") val hostsEnabled: Boolean? = null,
    @SerializedName("serving_conflict") val servingConflict: Boolean? = null,
    @SerializedName("can_download_proven") val canDownloadProven: Boolean? = null,
    @SerializedName("sole_conditional") val soleConditional: Boolean? = null,
    /** Server download verdict for THIS copy. Explicit false = the
     * copy may play but must never be offered as a download (the
     * Dhurandhar attempt-6 class: a play-only copy queued, then
     * network-failed forever offline). Null = legacy/conditional
     * payload that never named it; serving truth decides then. */
    @SerializedName("can_download") val canDownloadWire: Boolean? = null,
    @SerializedName("downloadable") val downloadableWire: Boolean? = null,
    /** Probe-measured MIME for this copy when the prepare answer
     * names it (`application/dash+xml`, …). Unread, a DASH copy
     * whose protocol word was absent reached download preflight
     * shapeless and was offered as saveable. */
    @SerializedName("mime_type") val mimeType: String? = null,
    // Envelope + track truth copied/served per quality so the
    // Ready(qualities) collapse keeps the reason for logic.
    val reason: String? = null,
    val code: String? = null,
    @SerializedName(value = "retry_after", alternate = ["retry_after_seconds"])
    val retryAfter: Long? = null,
    @SerializedName("request_id") val requestId: String? = null,
    @SerializedName("audio_tracks") val audioTracks: List<WireTrack> = emptyList(),
    @SerializedName("subtitle_tracks") val subtitleTracks: List<WireTrack> = emptyList(),
    @SerializedName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerializedName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    @SerializedName("audio_truth") val audioTruth: String? = null,
    @SerializedName("subtitle_truth") val subtitleTruth: String? = null,
    @SerializedName("exact_height") val exactHeight: Int? = null,
    val container: String? = null,
    @SerializedName("quality_category") val qualityCategory: String? = null,
    @SerializedName("mint_band") val mintBand: String? = null,
    @SerializedName("exact_band") val exactBand: String? = null,
    @SerializedName("quality_truth") val qualityTruth: String? = null,
    /** Prepare claim block copied from the answer top level. */
    val claim: DownloadClaimBlock? = null,
    @SerializedName("download_claim") val downloadClaim: DownloadClaimBlock? = null,
) {
    val claimBlock: DownloadClaimBlock? get() = downloadClaim ?: claim

    // Phase A serving truth plus contract proof: explicit
    // conflict/disabled/dead never serves, and when proof is
    // present it decides -- link/host unproven, level D, or a
    // conditional/unproven serving status is not a verified
    // download. Legacy payloads (proof all null) keep serving;
    // canDownloadProven false alone never blocks here, it only
    // demotes the download proof tier.
    // canServe is not-fatal only: conditional/unproven proof
    // still serves, flagged by conditionalDownload. Fatal truth
    // (conflict/disabled/dead/blocked) never serves.
    val canServe: Boolean get() = !fatalServing(
        servingConflict, hostsEnabled, registryEnabled,
        linkStatus, hostStatus, servingStatus,
    )
    val conditionalDownload: Boolean get() = conditionalProof(
        servingStatus, linkProven, hostProven, proofLevel,
        canDownloadProven, soleConditional,
    )
    val canDownload: Boolean get() =
        canServe && canDownloadWire != false && downloadableWire != false
}

/**
 * POST /api/v2/play response — the shape the server ACTUALLY sends
 * (`catalog_api.play_bundle`), not the §8.1 spec shape: there is no `renditions`,
 * no `entitlement`, no `expires_at` and no `work_key` on the wire. The server ranks
 * the candidates itself and hands back one tier per print plus the ranked lists,
 * and the chapter data rides in `coverage.enumerated_episodes`. The spec-shaped
 * `WirePlayBundle` that used to live here parsed everything to null on a real
 * answer, so it is gone; this is the shape a live call returns.
 */
data class WirePlayResponse(
    val target: WirePlayTarget? = null,
    @SerializedName("work_id")
    val workId: Int? = null,
    @SerializedName("release_id")
    val releaseId: Long? = null,
    @SerializedName("print_label")
    val printLabel: String? = null,
    val tiers: List<WirePlayTier> = emptyList(),
    val auto: WirePlayAuto? = null,
    val coverage: WirePlayCoverage? = null,
    /**
     * Skip Intro / Skip Recap windows (MX #4) for the episode (or movie)
     * being played, already in file coordinates — the server shifts them
     * by the episode's pack offset and omits them when that offset is
     * unknown. Empty when nothing is stored: no segments, no button.
     */
    val segments: List<WireMediaSegment> = emptyList(),
    @SerializedName("stream_candidates")
    val streamCandidates: List<WirePlayCandidate> = emptyList(),
    val candidates: List<WirePlayCandidate> = emptyList(),
    @SerializedName("download_options")
    val downloadOptions: List<WirePlayCandidate> = emptyList(),
    val playable: Boolean = false,
    val available: Boolean = false,
    val reason: String? = null,
    val protocol: String? = null,
    val ephemeral: Boolean = false,
    @SerializedName("candidate_count")
    val candidateCount: Int = 0,
    @SerializedName("dead_candidate_count")
    val deadCandidateCount: Int = 0,
    val prefer: String? = null,
    val device: String? = null,
    /**
     * Hybrid recipe engine (spec `hybrid-recipe-wire-spec-20261210.md` §2):
     * ranked mint recipes for the requested band, ordered rank 1 first,
     * max 3. Empty (the default) when the server has no recipe for the
     * band — the existing candidate path is then the whole answer, exactly
     * as before. A recipe carries steps, never a file URL.
     */
    val recipes: List<WireRecipe> = emptyList(),
    /** Server unix seconds — the clock the app judges recipe staleness by. */
    @SerializedName("server_time")
    val serverTime: Long? = null,
    /** Where failure/play reports go; default `/api/v2/recipe/report`. */
    @SerializedName("report_endpoint")
    val reportEndpoint: String? = null,
    /** The rank-1 recipe id, repeated for convenience. */
    @SerializedName("recommended_recipe_id")
    val recommendedRecipeId: String? = null,
    val code: String? = null,
    @SerializedName("quality_unavailable") val qualityUnavailable: Boolean? = null,
    @SerializedName("copy_unavailable") val copyUnavailable: Boolean? = null,
    /** More ranked recipes exist past this batch: on all-fail the app
     *  silently asks for the next batch excluding the tried ids.
     *  Null = older server did not say (unknown, not "none"). */
    @SerializedName("has_more_recipes")
    val hasMoreRecipes: Boolean? = null,
    /** Total ranked recipes for this copy/band, when the server says. */
    @SerializedName("total_recipes")
    val totalRecipes: Int? = null,
    // Error/premium envelope: absent stays unknown (null), never
    // a fabricated false. reason/code above ride with these.
    val ok: Boolean? = null,
    val success: Boolean? = null,
    @SerializedName("premium_permission")
    val premiumPermission: JsonElement? = null,
    @SerializedName(value = "retry_after", alternate = ["retry_after_seconds"])
    val retryAfter: Long? = null,
    @SerializedName("request_id") val requestId: String? = null,
) {
    /**
     * The server-ranked candidates become the failover order, in the order the server
     * sent them — the client does not re-rank. Each rendition's address is OUR OWN
     * redirector for its handle: the response carries no URL, by design.
     * `workKey` stays empty — the response carries `work_id`, not a work key, and the
     * player identifies the work by its own staged scope, not by this field.
     * `entitlement` stays the free default — the response carries no entitlement.
     * The print's coverage does NOT ride here: it is a [com.raddstream.app.player.Coverage],
     * which lives in the player package, so [WirePlayCoverage.toPlayerCoverage] maps it
     * from the caller's side and the repository returns both together.
     */
    fun toDomain(baseUrl: String): PlayBundle {
        val qualityLabel = tiers.firstOrNull()?.label ?: printLabel.orEmpty()
        // Initial-play truth: the redirector must name the band that
        // will actually play (&quality=), never serve its own default
        // under an Auto/480p label.
        val qualityBand = tiers.firstOrNull()?.band ?: auto?.band
        return PlayBundle(
            workKey = "",
            printId = releaseId,
            episodeAddress = target?.toDomain(),
            renditions = streamCandidates.map { it.toDomain(baseUrl, qualityLabel, qualityBand) },
            entitlement = Entitlement.freeDefault,
            expiresAt = null,
            ttlSeconds = null,
        )
    }
}

data class WirePlayTarget(
    val kind: String? = null,
    @SerializedName("episode_id")
    val episodeId: Int? = null,
    @SerializedName("work_id")
    val workId: Int? = null,
    @SerializedName("release_id")
    val releaseId: Int? = null,
    @SerializedName("work_type")
    val workType: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val absolute: Int? = null,
) {
    fun toDomain(): EpisodeAddress = EpisodeAddress(season ?: 0, episode ?: 0, absolute)
}

/**
 * POST /api/v2/links/{handle}/report — one playback fact about one link, so the
 * server's link-health axis learns from real viewers instead of only its own
 * probes. The `{handle}` path segment is OUR OWN opaque handle (the same one the
 * player streams through) — never a raw row id and never a host address. `event`
 * is one of `played` | `stalled` | `failed` | `resolved`; `error` is a short
 * human sentence, scrubbed to 200 chars server-side. Best-effort by design: a
 * failed report is dropped, never shown to the viewer and never retried.
 * (Session 123: closes the gap EndpointGaps.REPORT used to list.)
 */
data class LinkReportRequest(
    val event: String,
    @SerializedName("latency_ms")
    val latencyMs: Int? = null,
    val error: String? = null,
    val device: String? = null,
    // H4 R7: the failure class for a mid-playback "failed" report — one of the server's
    // REPORT_FAILURE_CLASSES ("dead_handle", "network", "decode", "gate", "rate_limited").
    // Null on start-failure reports, which keep today's contract (fail_count strike only).
    @SerializedName("failure_class")
    val failureClass: String? = null,
)

data class LinkReportResponse(
    val ok: Boolean = false,
    val recorded: Boolean = false,
    @SerializedName("report_id")
    val reportId: Int = 0,
    val event: String = "",
    @SerializedName("link_ref")
    val linkRef: String? = null,
)

/**
 * POST /api/v2/episodes/{episode_id}/offset — a learned pack offset: where
 * episode N starts inside a season-pack file. The `{episode_id}` is the
 * catalog's own episode id (carried on `WirePlayEpisode.episode_id` through
 * `EpisodeCoverage.episodeId`); the server stores it against the work identity
 * and echoes it back to the next `/play`, so a wrong offset can be corrected
 * once by one viewer and learned by every later one. `chapter_title` is
 * scrubbed server-side (it is echoed back publicly). Best-effort like the
 * link report: a failed post leaves the local learned offset in place.
 * (Session 123: closes the gap EndpointGaps.OFFSET used to list.)
 */
data class EpisodeOffsetRequest(
    @SerializedName("offset_seconds")
    val offsetSeconds: Int,
    @SerializedName("chapter_title")
    val chapterTitle: String? = null,
    @SerializedName("release_label")
    val releaseLabel: String? = null,
)

data class EpisodeOffsetResponse(
    val ok: Boolean = false,
    val recorded: Boolean = false,
    @SerializedName("episode_id")
    val episodeId: Int = 0,
    val season: Int = 0,
    val episode: Int = 0,
    @SerializedName("offset_seconds")
    val offsetSeconds: Int = 0,
)

data class WirePlayAuto(
    val band: String? = null,
    val playable: Boolean = false,
)

/**
 * One tier of the print: the band, the single best copy, and the same-band
 * runner-ups as handles only (`backup_handles`), so a silent failover never
 * widens what one response discloses. There is one tier per print — this call
 * is per print, not per work.
 */
data class WirePlayTier(
    val band: String? = null,
    val quality: String? = null,
    val label: String? = null,
    val mode: String? = null,
    val playable: Boolean = false,
    val link: WirePlayCandidate? = null,
    val copies: Int = 0,
    @SerializedName("backup_handles")
    val backupHandles: List<String> = emptyList(),
    // Tier truth the backend keeps on the tier itself (mirrors
    // LadderTier): band/mode/download verdict, size estimates,
    // track truth and proof. Every field nullable/defaulted --
    // absent is unknown, never proven and never refused.
    @SerializedName("quality_category") val qualityCategory: String? = null,
    @SerializedName("exact_height") val exactHeight: Int? = null,
    @SerializedName("mint_band") val mintBand: String? = null,
    @SerializedName("exact_band") val exactBand: String? = null,
    @SerializedName("band_seed") val bandSeed: String? = null,
    val protocol: String? = null,
    @SerializedName("download_mode") val downloadMode: String? = null,
    @SerializedName("can_download") val canDownloadWire: Boolean? = null,
    @SerializedName("downloadable") val downloadableWire: Boolean? = null,
    @SerializedName("can_download_proven") val canDownloadProven: Boolean? = null,
    @SerializedName("sole_conditional") val soleConditional: Boolean? = null,
    @SerializedName("size_bytes") val sizeBytes: Long? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_estimate_bytes") val sizeEstimateBytes: Long? = null,
    @SerializedName("size_estimate_low_bytes") val sizeEstimateLowBytes: Long? = null,
    @SerializedName("size_estimate_high_bytes") val sizeEstimateHighBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    @SerializedName("size_is_per_band") val sizeIsPerBand: Boolean? = null,
    @SerializedName("size_scope") val sizeScope: String? = null,
    @SerializedName("audio_tracks") val audioTracks: List<WireTrack> = emptyList(),
    @SerializedName("subtitle_tracks") val subtitleTracks: List<WireTrack> = emptyList(),
    @SerializedName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerializedName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    @SerializedName("audio_truth") val audioTruth: String? = null,
    @SerializedName("subtitle_truth") val subtitleTruth: String? = null,
    @SerializedName("audio_count") val audioCount: Int? = null,
    @SerializedName("subtitle_count") val subtitleCount: Int? = null,
    @SerializedName("tracks_known") val tracksKnown: Boolean? = null,
    @SerializedName("tracks_unknown") val tracksUnknown: Boolean? = null,
    val container: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
    val host: String? = null,
    @SerializedName("copy_id") val copyId: Long? = null,
    @SerializedName("link_id") val linkId: Long? = null,
    @SerializedName("recipe_id") val recipeId: String? = null,
    @SerializedName("serving_status") val servingStatus: String? = null,
    @SerializedName("link_proven") val linkProven: Boolean? = null,
    @SerializedName("host_proven") val hostProven: Boolean? = null,
    @SerializedName("proof_level") val proofLevel: String? = null,
    @SerializedName("link_status") val linkStatus: String? = null,
    @SerializedName("host_status") val hostStatus: String? = null,
    @SerializedName("registry_enabled") val registryEnabled: Boolean? = null,
    @SerializedName("hosts_enabled") val hostsEnabled: Boolean? = null,
    @SerializedName("serving_conflict") val servingConflict: Boolean? = null,
    val recipes: List<WireRecipe> = emptyList(),
    @SerializedName("recommended_recipe_id") val recommendedRecipeId: String? = null,
    @SerializedName("server_time") val serverTime: Long? = null,
    @SerializedName("report_endpoint") val reportEndpoint: String? = null,
) {
    // Same proof gate as a verified download quality / download
    // option: this reader used to ignore conditional/unproven/
    // dead serving truth and negative link/host proof, so the
    // same copy read canDownload here and refused at the other
    // doors. Absent proof stays the legacy unknown and serves;
    // canDownloadProven false alone only demotes proof tier.
    // canServe is not-fatal only: conditional/unproven proof
    // still serves, flagged by conditionalDownload. Fatal truth
    // (conflict/disabled/dead/blocked) never serves.
    val canServe: Boolean get() = !fatalServing(
        servingConflict, hostsEnabled, registryEnabled,
        linkStatus, hostStatus, servingStatus,
    )
    val conditionalDownload: Boolean get() = conditionalProof(
        servingStatus, linkProven, hostProven, proofLevel,
        canDownloadProven, soleConditional,
    )
    val canDownload: Boolean get() =
        canServe && canDownloadWire != false && downloadableWire != false
}

/**
 * One subtitle track, exactly as `catalog_api` serves it in a candidate's
 * `tracks[]` (Gap A3): the subtitle file's language and URL, harvested
 * server-side from the resolver verdict or the importer's staging notes.
 * `url` is the subtitle file itself.
 */
data class WireSubtitleTrack(
    @SerializedName("lang")
    val language: String? = null,
    val kind: String? = "subtitles",
    // Wire key is `subtitle_url`, not `url`: `url` is a PROVENANCE key on
    // the server and its public-edge scrub drops it from the bundle.
    @SerializedName("subtitle_url")
    val url: String? = null,
    val format: String? = null, // srt | vtt | ass | ssa | ttml
    @SerializedName("default")
    val isDefault: Boolean = false,
    val forced: Boolean = false,
) {
    fun toDomain(): SubtitleTrack = SubtitleTrack(
        language = language,
        kind = kind,
        url = url,
        format = format,
        isDefault = isDefault,
        forced = forced,
    )
}

/**
 * One candidate link, exactly as `catalog_api._link_view` shapes it: our opaque
 * handle, the measured facts, and no upstream address of any kind. `playable` is
 * the server's own verdict (streamable group and not dead); `dead` is the same
 * verdict the other way round, kept because the response's `tried` list names it.
 */
data class WirePlayCandidate(
    @SerializedName("link_id")
    val linkId: Long? = null,
    @SerializedName("release_id")
    val releaseId: Long? = null,
    @SerializedName("work_id")
    val workId: Long? = null,
    @SerializedName("stream_id")
    val streamId: String? = null,
    val label: String? = null,
    val kind: String? = null,
    val playability: String? = null,
    val playable: Boolean = false,
    val group: Int? = null,
    val state: String? = null,
    val dead: Boolean = false,
    val tier: Int? = null,
    val protocol: String? = null,
    @SerializedName("content_type")
    val contentType: String? = null,
    val ephemeral: Boolean? = null,
    @SerializedName("expires_at")
    val expiresAt: Long? = null,
    val resumable: Boolean? = null,
    @SerializedName("accepts_ranges")
    val acceptsRanges: Boolean? = null,
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    @SerializedName("size_is_per_band") val sizeIsPerBand: Boolean? = null,
    @SerializedName("size_scope") val sizeScope: String? = null,
    @SerializedName("rank_score")
    val rankScore: Int? = null,
    @SerializedName("http_status")
    val httpStatus: Int? = null,
    @SerializedName("latency_ms")
    val latencyMs: Int? = null,
    @SerializedName("speed_mbps")
    val speedMbps: Double? = null,
    val measured: Boolean? = null,
    @SerializedName("score_scale")
    val scoreScale: String? = null,
    @SerializedName("last_evidence_at")
    val lastEvidenceAt: String? = null,
    /** Client-side decrypt scheme ("aes-ctr"), carried into [Rendition]. */
    val decrypt: String? = null,
    /**
     * G1 (9 Dec 2026): the per-URL request headers the server served for
     * this link (`Referer`, `Origin`, `Cookie`, …) — the player, the keep
     * manager and the downloaders send them verbatim. Absent on every
     * response the server has sent so far, so an empty map keeps the old
     * behaviour exactly; present, it is what unblocks a header-gated host.
     * Never a secret the client invented: only what the server sent.
     */
    @SerializedName("http_headers")
    val httpHeaders: Map<String, String> = emptyMap(),
    /** Subtitle tracks the server harvested for this link (Gap A3); empty when none were. */
    val tracks: List<WireSubtitleTrack> = emptyList(),
    /** 3856: host label for display, when served. */
    val host: String? = null,
    @SerializedName("copy_id") val copyId: Long? = null,
    @SerializedName("recipe_id") val recipeId: String? = null,
    @SerializedName("serving_status") val servingStatus: String? = null,
    @SerializedName("link_proven") val linkProven: Boolean? = null,
    @SerializedName("host_proven") val hostProven: Boolean? = null,
    @SerializedName("proof_level") val proofLevel: String? = null,
    @SerializedName("link_status") val linkStatus: String? = null,
    @SerializedName("host_status") val hostStatus: String? = null,
    @SerializedName("registry_enabled") val registryEnabled: Boolean? = null,
    @SerializedName("hosts_enabled") val hostsEnabled: Boolean? = null,
    @SerializedName("serving_conflict") val servingConflict: Boolean? = null,
    @SerializedName("can_download_proven") val canDownloadProven: Boolean? = null,
    @SerializedName("sole_conditional") val soleConditional: Boolean? = null,
    // Download-option truth: download_options rows carry band/
    // mode/can-download/track/size truth the candidate reader
    // used to drop. Absent = unknown, legacy rows unchanged.
    val band: String? = null,
    val quality: String? = null,
    @SerializedName("quality_category") val qualityCategory: String? = null,
    val mode: String? = null,
    @SerializedName("download_mode") val downloadMode: String? = null,
    @SerializedName("can_download") val canDownloadWire: Boolean? = null,
    @SerializedName("downloadable") val downloadableWire: Boolean? = null,
    val filename: String? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
    @SerializedName("exact_height") val exactHeight: Int? = null,
    val width: Int? = null,
    @SerializedName("mint_band") val mintBand: String? = null,
    @SerializedName("exact_band") val exactBand: String? = null,
    @SerializedName("size_estimate_bytes") val sizeEstimateBytes: Long? = null,
    @SerializedName("size_estimate_low_bytes") val sizeEstimateLowBytes: Long? = null,
    @SerializedName("size_estimate_high_bytes") val sizeEstimateHighBytes: Long? = null,
    @SerializedName("audio_tracks") val audioTracks: List<WireTrack> = emptyList(),
    @SerializedName("subtitle_tracks") val subtitleTracks: List<WireTrack> = emptyList(),
    @SerializedName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerializedName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    @SerializedName("audio_truth") val audioTruth: String? = null,
    @SerializedName("subtitle_truth") val subtitleTruth: String? = null,
    @SerializedName("audio_count") val audioCount: Int? = null,
    @SerializedName("subtitle_count") val subtitleCount: Int? = null,
    @SerializedName("tracks_known") val tracksKnown: Boolean? = null,
    @SerializedName("tracks_unknown") val tracksUnknown: Boolean? = null,
    val container: String? = null,
    @SerializedName("video_codec") val videoCodec: String? = null,
    @SerializedName("duration_s") val durationS: Long? = null,
    @SerializedName("same_copy_play_download")
    val sameCopyPlayDownload: Boolean? = null,
    val reason: String? = null,
) {
    // Same proof gate as a verified download quality: proof
    // present and negative never serves; absent proof is the
    // legacy unknown and keeps serving.
    // canServe is not-fatal only: conditional/unproven proof
    // still serves, flagged by conditionalDownload. Fatal truth
    // (conflict/disabled/dead/blocked) never serves.
    val canServe: Boolean get() = !fatalServing(
        servingConflict, hostsEnabled, registryEnabled,
        linkStatus, hostStatus, servingStatus,
    )
    val conditionalDownload: Boolean get() = conditionalProof(
        servingStatus, linkProven, hostProven, proofLevel,
        canDownloadProven, soleConditional,
    )
    val canDownload: Boolean get() =
        canServe && canDownloadWire != false && downloadableWire != false

    fun toDomain(baseUrl: String, qualityLabel: String, qualityBand: String? = null): Rendition {
        // One shape verdict from protocol word, content-type
        // MIME and kind — a DASH candidate proven only by its
        // MIME/kind used to land UNKNOWN and collapse to
        // progressive at the next door. Adaptive words win;
        // a manifest MIME outranks a progressive word.
        // Kind vocabulary (direct/resolve/download) is not
        // shape proof; only protocol/content-type words and
        // adaptive kind words may name the shape. Unknown
        // stays unknown, never synthetic progressive.
        fun shapeWord(raw: String?): String? {
            val word = raw?.trim()?.lowercase()
            if (word in setOf(
                    "direct", "resolve", "download", "external",
                    "embed", "html", "page", "unknown",
                )
            ) return null
            return WireRecipe.normalizeProtocol(raw)
        }
        val words = listOf(protocol, contentType, kind)
            .map { shapeWord(it) }
        val resolved = words.firstOrNull { it == "hls" || it == "dash" }
            ?: words.firstOrNull { it == "progressive" }
        return Rendition(
        linkId = linkId,
        streamId = streamId,
        // No URL is served: the address is our own redirector for this handle.
        playUrl = streamId?.takeIf { it.isNotBlank() }?.let { streamRedirectUrl(baseUrl, it, qualityBand) },
        label = label,
        protocol = PlayProtocol.fromWire(resolved ?: protocol),
        playability = Playability.fromWire(playability),
        qualityLabel = qualityLabel,
        // The tier carries no quality score, only the band: 0 is "not served",
        // never a guess at the print's score.
        qualityScore = 0,
        linkScore = rankScore ?: 0,
        scoreScale = ScoreScale.fromWire(scoreScale),
        ephemeral = ephemeral == true,
        offsetSeconds = 0,
        resumable = resumable == true || acceptsRanges == true,
        // G1: the server's own per-URL headers, parsed — never emptyMap()
        // by construction any more. Empty when the server sent none, which
        // keeps the old behaviour exactly.
        headers = httpHeaders,
        tracks = tracks.map { it.toDomain() },
        decrypt = decrypt,
        host = host,
        mimeType = when (resolved) {
            "dash" -> if (WireRecipe.normalizeProtocol(contentType) == "dash") {
                contentType?.trim()
            } else {
                "application/dash+xml"
            }
            "hls" -> if (WireRecipe.normalizeProtocol(contentType) == "hls") {
                contentType?.trim()
            } else {
                "application/vnd.apple.mpegurl"
            }
            else -> contentType?.trim()?.takeIf { it.isNotEmpty() }
        },
        )
    }
}

/**
 * The print's coverage block: the type and the episode boundaries (`enumerated_episodes`,
 * one row per episode with its offset and chapter title), plus the overlay for the
 * episode this call is about (`offset_seconds`, `chapter_title`, `ordinal`). This is
 * the chapter data step 11's ticks read — the v1 detail never serves the offsets,
 * only this call does.
 */
data class WirePlayCoverage(
    val type: String? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    @SerializedName("part_number")
    val partNumber: Int? = null,
    @SerializedName("episode_range")
    val episodeRange: String? = null,
    @SerializedName("episode_first")
    val episodeFirst: Int? = null,
    @SerializedName("episode_last")
    val episodeLast: Int? = null,
    @SerializedName("enumerated_episodes")
    val enumeratedEpisodes: List<WirePlayEpisode> = emptyList(),
    @SerializedName("offset_seconds")
    val offsetSeconds: Int? = null,
    @SerializedName("chapter_title")
    val chapterTitle: String? = null,
    val ordinal: Int? = null,
    val source: String? = null,
    @SerializedName("needs_offset_calibration")
    val needsOffsetCalibration: Boolean? = null,
    @SerializedName("pack_warning")
    val packWarning: String? = null,
)

/**
 * One Skip Intro / Skip Recap window (MX #4) as the v2 play bundle serves
 * it (`catalog_api.play_bundle` `segments[]`): the segment type plus its
 * window in the file, already shifted by the episode's pack offset
 * server-side. `end_ms` null means the window runs to the end of the file
 * (credits). The server stores these from TheIntroDB v3; the app never
 * invents one. Mapped by [com.raddstream.app.player.toMediaSegment].
 */
data class WireMediaSegment(
    val type: String? = null,
    @SerializedName("start_ms")
    val startMs: Long? = null,
    @SerializedName("end_ms")
    val endMs: Long? = null,
)

data class WirePlayEpisode(
    @SerializedName("episode_id")
    val episodeId: Int? = null,
    val number: Int? = null,
    @SerializedName("absolute_number")
    val absoluteNumber: Int? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    val ordinal: Int? = null,
    @SerializedName("offset_seconds")
    val offsetSeconds: Int? = null,
    @SerializedName("chapter_title")
    val chapterTitle: String? = null,
)

/**
 * RFC 9457 problem+json (§16.4). Decodable by Gson because every field is a String/Int/List
 * and `code` is mapped through `fromWire` in [toDomain], never typed as an enum.
 */
data class WireProblem(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val instance: String? = null,
    val code: String? = null,
    val errors: List<String?> = emptyList(),
    val ok: Boolean? = null,
    val success: Boolean? = null,
    val reason: String? = null,
    @SerializedName("premium_permission")
    val premiumPermission: JsonElement? = null,
    @SerializedName(value = "retry_after", alternate = ["retry_after_seconds"])
    val retryAfter: Long? = null,
    @SerializedName("request_id") val requestId: String? = null,
) {
    fun toDomain(): ProblemDetails = ProblemDetails(
        type = type,
        title = title,
        status = status,
        detail = detail,
        instance = instance,
        code = ProblemCode.fromWire(code),
        errors = errors.filterNotNull(),
    )
}
