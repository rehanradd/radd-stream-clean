package com.raddstream.app.network.models

import com.google.gson.annotations.SerializedName

/**
 * Hybrid recipe engine — wire models (spec `hybrid-recipe-wire-spec-20261210.md` v1).
 *
 * A recipe is DATA, not code: the server sends ranked steps, the app's
 * generic engine executes them and mints the fresh file URL at play time.
 * The app knows no host names, no per-site logic, no secrets — and no
 * file URL ever arrives in a /play response; a recipe that embeds one is
 * a server bug the app rejects ([WireRecipe.validate]).
 *
 * All fields are nullable/defaulted so a partial server payload never
 * crashes the player — an unknown wire value decodes to a safe default,
 * exactly like the rest of V2Wire.kt.
 */

/**
 * One generic step of a recipe. 3864 extended allowlist: get / post
 * (form or JSON) / extract / decode / delay — nothing else executes,
 * however the server spells it.
 */
data class WireRecipeStep(
    val step: Int = 0,
    // Universal frame aliases (24 Dec census): the same op may ride
    // as type/op/kind/action; one reader, every spelling.
    @SerializedName(value = "type", alternate = ["op", "kind", "action"])
    val type: String? = null,
    @SerializedName(value = "url", alternate = ["href", "target"])
    val url: String? = null,
    val method: String? = null,
    @SerializedName("follow_redirects")
    val followRedirects: Boolean? = null,
    @SerializedName(value = "fields", alternate = ["form", "params"])
    val fields: Map<String, String>? = null,
    @SerializedName(value = "from", alternate = ["source", "input"])
    val from: String? = null,
    @SerializedName(value = "pattern", alternate = ["regex"])
    val pattern: String? = null,
    /**
     * Extract match index (31 Dec 2026 candidate chains): a page
     * can carry several candidate links and the template's
     * optional groups each bind a different one (match_index
     * 0,1,2...) so a dead/expired first candidate falls through
     * to the next instead of killing the copy. Null = first
     * match, exactly as before. Capped in validate/engine.
     */
    @SerializedName(
        value = "match_index",
        alternate = ["matchIndex", "index"],
    )
    val matchIndex: Int? = null,
    @SerializedName(value = "out", alternate = ["output", "as"])
    val out: String? = null,
    @SerializedName(value = "ms", alternate = ["delay_ms", "wait_ms"])
    val ms: Long? = null,
    @SerializedName("expect_status")
    val expectStatus: List<Int>? = null,
    /**
     * 3864: POST body kind, allowlisted: null/"form" = [fields]
     * form-encoded (v1), "json" = [body] template sent as
     * application/json (Filepress 2-POST chain). Any other value is
     * invalid — the engine never guesses a content type.
     */
    @SerializedName(value = "content_type", alternate = ["contentType"])
    val contentType: String? = null,
    /**
     * 3864: JSON body template for a json POST, `${var}`-substituted
     * then parsed + re-serialised by the engine before it is sent, so
     * a substituted value can never break out of its JSON string.
     * Capped ([WireRecipe.MAX_JSON_BODY_CHARS]); secret keys
     * (cookie/authorization/api-key/password/secret) are rejected.
     */
    @SerializedName(value = "body", alternate = ["data", "payload"])
    val body: String? = null,
    /**
     * 3864: decode-step encoding, allowlisted: "base64", "base64url",
     * "url" (percent-decoding; `+` stays `+`, it is a base64 char in
     * the V-Cloud `link=` shape, not a space). 18 Dec packer lane:
     * "packer" = Dean-Edwards p/a/c/k/e/d unpack of an embed page
     * (StreamHG/EarnVids + old packer families) — pure word
     * substitution, never JS eval. Input/output capped.
     */
    @SerializedName(value = "encoding", alternate = ["codec"])
    val encoding: String? = null,
    /** Step-scoped headers: sent only on this step, never final media. */
    @SerializedName(value = "headers", alternate = ["http_headers"])
    val headers: Map<String, String> = emptyMap(),
    /**
     * 24 Dec census shapes the reader had no field for, so Gson
     * dropped them and the copy died as an unknown op:
     * dispatch (platform+code, optional url template or nested
     * child steps), nonce (random bytes, encoding names the
     * spelling), aes-gcm decode key material, and the checker
     * optional flag (a probe step whose miss is not a failure).
     */
    val platform: String? = null,
    val code: String? = null,
    @SerializedName(value = "child_steps", alternate = ["childSteps", "then"])
    val childSteps: List<WireRecipeStep>? = null,
    val bytes: Int? = null,
    val keymat: String? = null,
    @SerializedName("key_hex")
    val keyHex: String? = null,
    val optional: Boolean? = null,
    /**
     * Lane5 23 Dec: server step retry hint (streamhg sends retries=2;
     * app ignored it, one transient 429/5xx/network fail killed the
     * copy). Engine retries only transient failures, clamped 0..3.
     */
    val retries: Int? = null,
    /**
     * Set-step template (31 Dec 2026, todayfiles): the backend
     * template/checker spelling for a set step value is the
     * JSON key value, but the reader had no such field, so
     * Gson dropped it and every mint died step=5
     * invalid_recipe set_step_without_a_value while the
     * checker (which reads value) marked the host proven.
     * Generic: any host template may bind via value; the
     * engine reads value first, then body/url/fields.
     */
    val value: String? = null,
    /** json_renditions spec (31 Dec 2026): nested allowlisted dict
     *  the backend frame packs from flat template fields. */
    @SerializedName("json_renditions")
    val jsonRenditions: JsonRenditionsSpec? = null,
)

/** Generic JSON rendition picking spec: every field name, extension,
 *  rank and pattern is backend template data; the app hardcodes no
 *  host, domain, Referer or decoder. Exact height comes only from
 *  [heightField]; label/token heights stay claimed/category. */
data class JsonRenditionsSpec(
    @SerializedName("items_paths") val itemsPaths: List<String?>? = null,
    @SerializedName("url_field") val urlField: String? = null,
    @SerializedName("url_template") val urlTemplate: String? = null,
    @SerializedName("name_field") val nameField: String? = null,
    @SerializedName("height_field") val heightField: List<String?>? = null,
    @SerializedName("width_field") val widthField: List<String?>? = null,
    @SerializedName("size_field") val sizeField: List<String?>? = null,
    @SerializedName("format_field") val formatField: String? = null,
    @SerializedName("label_field") val labelField: String? = null,
    val extensions: List<String?>? = null,
    @SerializedName("format_rank") val formatRank: Map<String, Int>? = null,
    @SerializedName("token_pattern") val tokenPattern: String? = null,
    @SerializedName("token_rank") val tokenRank: List<String?>? = null,
    @SerializedName("exclude_patterns")
    val excludePatterns: List<String?>? = null,
    @SerializedName("deprioritize_patterns")
    val deprioritizePatterns: List<String?>? = null,
    @SerializedName("exclude_tokens") val excludeTokens: List<String?>? = null,
    @SerializedName("height_pattern") val heightPattern: String? = null,
    @SerializedName("prefer_band") val preferBand: String? = null,
    @SerializedName("band_token_cap")
    val bandTokenCap: Map<String, String>? = null,
    @SerializedName("subtitle_extensions")
    val subtitleExtensions: List<String?>? = null,
    @SerializedName("encode_url") val encodeUrl: Boolean? = null,
    @SerializedName("allowed_hosts") val allowedHosts: List<String?>? = null,
    @SerializedName("max_renditions") val maxRenditions: Int? = null,
    @SerializedName("out_renditions") val outRenditions: String? = null,
    @SerializedName("out_subtitles") val outSubtitles: String? = null,
)

/** One audio/subtitle track the server proved for a copy (18 Dec file truth).
 * Full object, never languages-only: label/default/forced/external ride along.
 * Null language = track exists, language unproven — never guessed. */
data class WireTrack(
    val language: String? = null,
    val name: String? = null,
    val label: String? = null,
    val group: String? = null,
    val default: Boolean? = null,
    val forced: Boolean? = null,
    val codec: String? = null,
    val channels: Int? = null,
    @SerializedName("external_url") val externalUrl: String? = null,
    @SerializedName("external_format") val externalFormat: String? = null,
    val source: String? = null,
)

/** One band a recipe copy carries (3884 quality_options; 18 Dec: full file
 * truth — quality/size/protocol/container/codec + FULL track objects). */
data class WireQualityOption(
    val band: String? = null,
    val height: Int? = null,
    val quality: String? = null,
    @SerializedName("quality_category") val qualityCategory: String? = null,
    @SerializedName("exact_height") val exactHeight: Int? = null,
    val width: Int? = null,
    @SerializedName("bitrate_bps") val bitrateBps: Long? = null,
    @SerializedName("video_codec") val videoCodec: String? = null,
    val container: String? = null,
    val protocol: String? = null,
    @SerializedName("duration_s") val durationS: Long? = null,
    val seekable: Boolean? = null,
    val resumable: Boolean? = null,
    @SerializedName("size_bytes") val sizeBytes: Long? = null,
    @SerializedName("size_estimate_bytes") val sizeEstimateBytes: Long? = null,
    @SerializedName("size_estimate_low_bytes") val sizeEstimateLowBytes: Long? = null,
    @SerializedName("size_estimate_high_bytes") val sizeEstimateHighBytes: Long? = null,
    @SerializedName("audio_tracks") val audioTracks: List<WireTrack> = emptyList(),
    @SerializedName("subtitle_tracks") val subtitleTracks: List<WireTrack> = emptyList(),
    @SerializedName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerializedName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    /** manifest_proven | manifest_proven_none | unknown — empty tracks with
     * proven_none is a fact; unknown means not probed, never "no tracks". */
    @SerializedName("audio_truth") val audioTruth: String? = null,
    @SerializedName("subtitle_truth") val subtitleTruth: String? = null,
    @SerializedName("tracks_known") val tracksKnown: Boolean? = null,
    /** Server mint truth: exact tier label to substitute for
     * `${band}` (480p category -> "540p" file tier). */
    @SerializedName("mint_band") val mintBand: String? = null,
    @SerializedName("exact_band") val exactBand: String? = null,
    /**
     * Lane10 stream-only truth: server sends ONE seed option for a
     * no-rendition copy (seed_only=true, quality_truth=
     * "seed_unproven", exact_height=null). It is a mint seed so
     * `${band}` steps can run, NEVER proven quality — the engine
     * must still retry other band seeds when this tier is absent.
     */
    @SerializedName("seed_only") val seedOnly: Boolean? = null,
    @SerializedName("quality_truth") val qualityTruth: String? = null,
    @SerializedName("tracks_unknown") val tracksUnknown: Boolean? = null,
    /** Universal frame option truth + census format/peak. */
    val format: String? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    @SerializedName("size_is_estimate") val sizeIsEstimate: Boolean? = null,
    @SerializedName("audio_count") val audioCount: Int? = null,
    @SerializedName("subtitle_count") val subtitleCount: Int? = null,
    @SerializedName("peak_bw") val peakBw: Long? = null,
)

/**
 * Expiry/refresh hint object on every live recipe (census:
 * mint/recipe TTL + refresh points). Typed as the object it is —
 * a String field here threw on the whole play response.
 */
data class WireExpiryRefreshHint(
    @SerializedName("mint_ttl_seconds") val mintTtlSeconds: Long? = null,
    @SerializedName("recipe_ttl_seconds") val recipeTtlSeconds: Long? = null,
    @SerializedName("refresh_after_seconds")
    val refreshAfterSeconds: Long? = null,
    @SerializedName("refresh_before_expiry_seconds")
    val refreshBeforeExpirySeconds: Long? = null,
)

/**
 * One ranked recipe for one band. `host` is a human label for logs/UI
 * only — the engine never branches on it.
 */
data class WireRecipe(
    @SerializedName(value = "recipe_id", alternate = ["id"])
    val recipeId: String? = null,
    @SerializedName("recipe_version")
    val recipeVersion: Int? = null,
    val rank: Int? = null,
    val host: String? = null,
    val band: String? = null,
    /** Minted-file protocol: hls | progressive | dash. Server truth wins over URL suffix. */
    val protocol: String? = null,
    @SerializedName("proven_at")
    val provenAt: Long? = null,
    @SerializedName("recipe_ttl_seconds")
    val recipeTtlSeconds: Long? = null,
    @SerializedName("mint_ttl_seconds")
    val mintTtlSeconds: Long? = null,
    @SerializedName("max_attempts")
    val maxAttempts: Int? = null,
    @SerializedName("resume_supported")
    val resumeSupported: Boolean? = null,
    @SerializedName(value = "headers", alternate = ["http_headers"])
    val headers: Map<String, String> = emptyMap(),
    /** Final media headers only; step tokens never leak here.
     *  Live census: server sends none today (identity rides
     *  [headers]); the alias spellings still parse if it does. */
    @SerializedName(
        value = "output_headers",
        alternate = ["media_headers", "final_headers"],
    )
    val outputHeaders: Map<String, String> = emptyMap(),
    @SerializedName(value = "steps", alternate = ["ops", "actions"])
    val steps: List<WireRecipeStep> = emptyList(),
    /**
     * 3864 kill switch: the server can retire a recipe in place by
     * sending `enabled:false` — the app refuses it as invalid and
     * never executes a step, no app update needed. Null/absent =
     * enabled (every pre-3864 payload).
     */
    val enabled: Boolean? = null,
    /** 3864 lane D: copy this recipe mints (adapter already sends it). */
    @SerializedName("copy_id")
    val copyId: Long? = null,
    @SerializedName("link_id")
    val linkId: Long? = null,
    /** 3864 lane D: download mirror (HubCloud/FastDL/Filepress/V-Cloud) —
     *  never a play copy; tried only after same-copy download recipes. */
    @SerializedName("download_only")
    val downloadOnly: Boolean? = null,
    @SerializedName("same_copy_play_download")
    val sameCopyPlayDownload: Boolean? = null,
    /** 3884: bands this copy actually carries (HLS master variants /
     *  progressive tiers). `band` alone is the TOP band, so a 540p
     *  rung plan must not filter out a 1080p-master recipe whose
     *  variants include 540p — that dropped every host in 3884. */
    @SerializedName("quality_options")
    val qualityOptions: List<WireQualityOption> = emptyList(),
    /** 18 Dec file truth: this copy's FULL proven tracks (top band) +
     * truth flags, so the player never guesses audio/CC from the title. */
    @SerializedName("audio_tracks")
    val audioTracks: List<WireTrack> = emptyList(),
    @SerializedName("subtitle_tracks")
    val subtitleTracks: List<WireTrack> = emptyList(),
    @SerializedName("audio_languages")
    val audioLanguages: List<String> = emptyList(),
    @SerializedName("subtitle_languages")
    val subtitleLanguages: List<String> = emptyList(),
    @SerializedName("audio_truth")
    val audioTruth: String? = null,
    @SerializedName("subtitle_truth")
    val subtitleTruth: String? = null,
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
    @SerializedName("size_estimate_bytes")
    val sizeEstimateBytes: Long? = null,
    /**
     * Server mint truth for `${band}` substitution: the exact tier
     * label this recipe must mint (user category 480p -> host tier
     * 540p; substituting the category 404s on gd). [bandMap] maps
     * category -> exact tier per rung; [mintBand]/[exactBand] are
     * this recipe's own resolved tier.
     */
    @SerializedName("mint_band")
    val mintBand: String? = null,
    @SerializedName("exact_band")
    val exactBand: String? = null,
    @SerializedName("band_map")
    val bandMap: Map<String, String>? = null,
    /** manifest_proven | seed_unproven | registry_claimed_unproven |
     * unknown. Seed/claimed band is a mint seed, not quality truth. */
    @SerializedName("band_truth")
    val bandTruth: String? = null,
    /**
     * Lane10b server proof truth (backend duration guard): verdict
     * correct|unknown|wrong vs the title runtime, proof age and
     * the >24h stale flag. Slim wire drops false proof_stale /
     * needs_recheck, so absent = fresh / no recheck, never unknown
     * quality. A wrong-duration copy must never win the race over
     * a correct one; it stays playable as the last resort.
     */
    @SerializedName("duration_verdict")
    val durationVerdict: String? = null,
    @SerializedName("duration_s")
    val durationS: Long? = null,
    @SerializedName("expected_runtime_s")
    val expectedRuntimeS: Long? = null,
    @SerializedName("proof_age_s")
    val proofAgeS: Long? = null,
    @SerializedName("proof_stale")
    val proofStale: Boolean? = null,
    @SerializedName("needs_recheck")
    val needsRecheck: Boolean? = null,
    /**
     * Census 24 Dec 2026: serving truth rides every recipe
     * (25 always keys) but the reader dropped it, so conditional
     * D copies raced proven B copies as equals (437/714
     * conditional, rank-1 conditional 20/114 titles). Absent =
     * unknown (old payload), never proven, never conditional.
     */
    @SerializedName("serving_status")
    val servingStatus: String? = null,
    @SerializedName("link_proven")
    val linkProven: Boolean? = null,
    @SerializedName("host_proven")
    val hostProven: Boolean? = null,
    @SerializedName("proof_level")
    val proofLevel: String? = null,
    /** Server mint seed band (always key; mint_band is download-only). */
    @SerializedName("band_seed")
    val bandSeed: String? = null,
    @SerializedName("template_version")
    val templateVersion: Int? = null,
    val format: String? = null,
    val container: String? = null,
    @SerializedName("tracks_known")
    val tracksKnown: Boolean? = null,
    @SerializedName("tracks_unknown")
    val tracksUnknown: Boolean? = null,
    @SerializedName("audio_count")
    val audioCount: Int? = null,
    @SerializedName("subtitle_count")
    val subtitleCount: Int? = null,
    @SerializedName("copy_size_bytes")
    val copySizeBytes: Long? = null,
    @SerializedName("size_truth")
    val sizeTruth: String? = null,
    @SerializedName("size_is_estimate")
    val sizeIsEstimate: Boolean? = null,
    @SerializedName("expiry_refresh_hint")
    val expiryRefreshHint: WireExpiryRefreshHint? = null,
    @SerializedName("refresh_after_seconds")
    val refreshAfterSeconds: Long? = null,
    // Batch B: per-recipe download verdict. Explicit false is
    // play-only; absent is unknown, never a refusal by itself.
    @SerializedName("can_download")
    val canDownloadWire: Boolean? = null,
    @SerializedName("downloadable")
    val downloadableWire: Boolean? = null,
    @SerializedName("can_download_proven")
    val canDownloadProven: Boolean? = null,
    // Serving/host gate truth + estimate range: absent is
    // unknown; explicit dead/disabled/conflict is fatal below.
    @SerializedName("link_status")
    val linkStatus: String? = null,
    @SerializedName("host_status")
    val hostStatus: String? = null,
    @SerializedName("registry_enabled")
    val registryEnabled: Boolean? = null,
    @SerializedName("hosts_enabled")
    val hostsEnabled: Boolean? = null,
    @SerializedName("serving_conflict")
    val servingConflict: Boolean? = null,
    @SerializedName("size_estimate_low_bytes")
    val sizeEstimateLowBytes: Long? = null,
    @SerializedName("size_estimate_high_bytes")
    val sizeEstimateHighBytes: Long? = null,
) {
    /**
     * Proven-first tier: 0 proven, 1 unknown (absent truth),
     * 2 conditional/unproven. Conditional is fallback only —
     * it never races ahead of a proven copy, and unknown old
     * payloads are not punished below conditional.
     */
    // Batch B download gate: can_download=false (either spelling)
    // never crowns a download; play is unchanged. Proof is a
    // separate tier below, not folded into this hard verdict.
    fun downloadEligible(): Boolean =
        canDownloadWire != false && downloadableWire != false

    // Download-only proof tier: can_download_proven=false makes
    // the copy unproven for saving even when the link itself is
    // proven for play. Tier 2 is last-resort for download, never
    // crowned ahead of a proven or unknown-truth eligible copy.
    fun downloadProofTier(): Int =
        if (canDownloadProven == false) 2 else proofTier()

    /** Conditional download flag (P2): tier-2 proof, last resort
     *  only. One spelling every download door reads. */
    val conditionalDownload: Boolean get() = downloadProofTier() >= 2

    fun proofTier(): Int {
        val status = servingStatus?.trim()?.lowercase()
        val level = proofLevel?.trim()?.uppercase()
        return when {
            // Host truth demotes like link truth: a proven link
            // on an unproven/disabled/conflicted host is not a
            // proven copy and never races ahead of one.
            status == "conditional" || status == "unproven" ||
                status in setOf("blocked", "dead", "disabled", "unavailable") ||
                linkProven == false || hostProven == false ||
                servingConflict == true || hostsEnabled == false ||
                registryEnabled == false ||
                linkStatus?.trim()?.lowercase() in
                    setOf("dead", "blocked", "disabled", "unavailable") ||
                hostStatus?.trim()?.lowercase() in
                    setOf("dead", "blocked", "disabled", "unavailable") ||
                level == "D" -> 2
            status == "proven" || linkProven == true ||
                level == "A" || level == "B" || level == "C" -> 0
            else -> 1
        }
    }

    /**
     * Gson bypasses Kotlin defaults: an absent/null collection or a
     * null element/value arrives as a real null despite the non-null
     * type (Team C audit 24 Dec 2026 — output_headers absent was the
     * common shape). Deep-normalise once; every reader then sees
     * empty collections, never a null. Unknown fields/ops are kept
     * as-is for the engine to skip/default, never dropped here.
     */
    fun normalized(): WireRecipe {
        fun cleanMap(m: Map<String, String>?): Map<String, String> =
            m.orEmpty().entries.mapNotNull { (k, v) ->
                if (k == null || v == null) null else k to v
            }.toMap()
        fun cleanTracks(t: List<WireTrack>?): List<WireTrack> =
            t.orEmpty().filterNotNull()
        return copy(
            headers = cleanMap(headers),
            outputHeaders = cleanMap(outputHeaders),
            steps = steps.orEmpty().filterNotNull().map { step ->
                step.copy(
                    headers = cleanMap(step.headers),
                    fields = step.fields?.entries?.mapNotNull { (k, v) ->
                        if (k == null || v == null) null else k to v
                    }?.toMap(),
                    expectStatus = step.expectStatus?.filterNotNull(),
                )
            },
            qualityOptions = qualityOptions.orEmpty().filterNotNull().map { option ->
                option.copy(
                    audioTracks = cleanTracks(option.audioTracks),
                    subtitleTracks = cleanTracks(option.subtitleTracks),
                    audioLanguages = option.audioLanguages.orEmpty().filterNotNull(),
                    subtitleLanguages = option.subtitleLanguages.orEmpty().filterNotNull(),
                )
            },
            audioTracks = cleanTracks(audioTracks),
            subtitleTracks = cleanTracks(subtitleTracks),
            audioLanguages = audioLanguages.orEmpty().filterNotNull(),
            subtitleLanguages = subtitleLanguages.orEmpty().filterNotNull(),
            bandMap = bandMap?.entries?.mapNotNull { (k, v) ->
                if (k == null || v == null) null else k to v
            }?.toMap(),
        )
    }

    /**
     * Fallback tier: correct 0, unknown/absent 1, wrong 2.
     * Team C (APK4480 Animal western frame): the verdict label alone
     * let a 3298s copy race a 12060s title as "unknown" when the
     * label was absent, and a wrong "correct" label promoted it.
     * Source truth wins: a measured duration grossly off the
     * expected runtime (>25% and >180s — credits/intro trims never
     * reach that) is tier 2 whatever the label says. Unknown
     * duration or unknown expected stays tier 1, never punished.
     * Naruto 1417/1440 and Wednesday 3574/3600 stay correct.
     */
    /**
     * APK4643 track-truth tier: 0 = subtitle tracks proven in this
     * copy (Detail may claim them, English must select), 1 = track
     * truth proven with no subtitles (honest none), 2 = unknown.
     * An unknown copy racing as an equal crowned over the Detail
     * proven copy (Dhurandhar stored 8, player 7; Stranger claimed
     * 52, player none) — unknown gets a head-start delay / later
     * wave, never a block: it still plays when proven copies fail.
     */
    fun trackTier(): Int {
        val sub = subtitleTruth?.trim()?.lowercase()
        val hasSubs = subtitleLanguages.orEmpty().any { it.isNotBlank() } ||
            subtitleTracks.orEmpty().isNotEmpty()
        return when {
            sub == "manifest_proven" && hasSubs -> 0
            sub == "manifest_proven_none" -> 1
            hasSubs -> 0
            else -> 2
        }
    }

    fun durationTier(): Int {
        val measured = durationS?.takeIf { it > 0 }
        val expected = expectedRuntimeS?.takeIf { it > 0 }
        if (measured != null && expected != null) {
            val diff = kotlin.math.abs(measured - expected)
            if (diff > 180 && diff * 4 > expected) return 2
        }
        return when (durationVerdict?.trim()?.lowercase()) {
            "correct" -> 0
            "wrong" -> 2
            else -> 1
        }
    }

    /**
     * Structural validation, pure so a unit test pins it without a device.
     * Returns the reason the recipe is invalid, or null when it is usable.
     * A failure here is reported as `invalid_recipe` (failed_step 0) —
     * never executed, never retried.
     */
    fun validate(): String? {
        if (enabled == false) return "recipe disabled (kill switch)"
        if (recipeId.isNullOrBlank()) return "missing recipe_id"
        if (recipeVersion != RECIPE_WIRE_VERSION) return "unsupported recipe_version $recipeVersion"
        if (steps.orEmpty().isEmpty()) return "no steps"
        if (steps.orEmpty().size > MAX_RECIPE_STEPS) return "too many steps (${steps.orEmpty().size})"
        if (provenAt == null || provenAt < 0) return "missing proven_at"
        if (recipeTtlSeconds == null || recipeTtlSeconds <= 0) return "missing recipe_ttl_seconds"
        if (mintTtlSeconds == null || mintTtlSeconds <= 0) return "missing mint_ttl_seconds"
        if ((maxAttempts ?: 1) !in 1..MAX_RECIPE_ATTEMPTS) return "max_attempts out of range"
        // 3864: headers are an ALLOWLIST, not a denylist. A recipe may
        // carry only the names a public bridge mint legitimately needs;
        // Cookie / Authorization / any *-key / token header is refused
        // by construction, including spellings a denylist would miss.
        // A recipe that needs a cookie or a key to mint is a server
        // bug, not a step the app can run.
        headerMapReason(headers.orEmpty())?.let { return it }
        headerMapReason(outputHeaders.orEmpty(), allowContentType = false)?.let { return "output $it" }
        var delayCount = 0
        var delayTotalMs = 0L
        for ((index, s) in steps.orEmpty().filterNotNull().withIndex()) {
            val n = index + 1
            headerMapReason(s.headers.orEmpty(), stepScoped = true)
                ?.let { return "step $n: $it" }
            // Strict spec diagnostic: aliases the engine tolerates
            // (fetch/template/rot13) are still not spec shapes;
            // dispatch/nonce are census ops and validate as such.
            when (s.type?.trim()?.lowercase()) {
                "get" -> {
                    if (s.url.isNullOrBlank()) return "step $n: get without url"
                    if (s.url.length > MAX_URL_CHARS) return "step $n: url too long"
                    if (!isHttpOrVarUrl(s.url)) return "step $n: url must be http(s)"
                    val method = (s.method ?: "GET").uppercase()
                    if (method != "GET" && method != "HEAD") return "step $n: bad method $method"
                    if (s.out.isNullOrBlank()) return "step $n: get without out"
                    embeddedFileUrlReason(s.url)?.let { return "step $n: $it" }
                }
                "post" -> {
                    if (s.url.isNullOrBlank()) return "step $n: post without url"
                    if (s.url.length > MAX_URL_CHARS) return "step $n: url too long"
                    if (!isHttpOrVarUrl(s.url)) return "step $n: url must be http(s)"
                    if (s.out.isNullOrBlank()) return "step $n: post without out"
                    embeddedFileUrlReason(s.url)?.let { return "step $n: $it" }
                    when (s.contentType?.trim()?.lowercase()) {
                        null, "", "form" -> {
                            if (!s.body.isNullOrEmpty()) {
                                return "step $n: form post must not carry a json body"
                            }
                            val fields = s.fields.orEmpty()
                            if (fields.size > MAX_FIELDS) return "step $n: too many fields"
                            for ((k, v) in fields) {
                                if (k.trim().lowercase() in FORBIDDEN_BODY_KEYS) {
                                    return "step $n: forbidden field $k"
                                }
                                if (v.length > MAX_FIELD_VALUE_CHARS) {
                                    return "step $n: field value too long $k"
                                }
                            }
                        }
                        "json" -> {
                            val body = s.body
                            if (body.isNullOrBlank()) return "step $n: json post without body"
                            if (body.length > MAX_JSON_BODY_CHARS) {
                                return "step $n: json body too long"
                            }
                            if (!s.fields.isNullOrEmpty()) {
                                return "step $n: json post must not carry form fields"
                            }
                            jsonBodyKeyReason(body)?.let { return "step $n: $it" }
                        }
                        else -> return "step $n: content_type not allowed ${s.contentType}"
                    }
                }
                "extract" -> {
                    if (s.from.isNullOrBlank()) return "step $n: extract without from"
                    if (s.pattern.isNullOrBlank()) return "step $n: extract without pattern"
                    if (s.pattern.length > MAX_PATTERN_CHARS) return "step $n: pattern too long"
                    if (s.out.isNullOrBlank()) return "step $n: extract without out"
                    if (s.matchIndex != null && s.matchIndex !in 0..15) {
                        return "step $n: match_index out of range"
                    }
                    if (!isExtractSource(s.from)) return "step $n: bad extract source ${s.from}"
                    try {
                        Regex(s.pattern)
                    } catch (_: Exception) {
                        return "step $n: bad regex"
                    }
                }
                "decode" -> {
                    if (s.from.isNullOrBlank()) return "step $n: decode without from"
                    if (!isExtractSource(s.from)) return "step $n: bad decode source ${s.from}"
                    if (s.out.isNullOrBlank()) return "step $n: decode without out"
                    val enc = s.encoding?.trim()?.lowercase()
                    if (enc !in ALLOWED_ENCODINGS &&
                        enc !in setOf(
                            "b64url_nopad", "aes_gcm_b64url_iv12", "fillu_v1",
                            "aes_gcm",
                            "aes_gcm_v2_sha256_keymat", "seal_v2_sha256_xor",
                        )
                    ) {
                        return "step $n: encoding not allowed ${s.encoding}"
                    }
                    if (enc == "aes_gcm_b64url_iv12") {
                        val hex = s.keyHex?.trim().orEmpty()
                        if (hex.length !in setOf(32, 48, 64) ||
                            hex.any { it.digitToIntOrNull(16) == null }
                        ) return "step $n: aes_gcm_b64url_iv12 without valid key_hex"
                    }
                    if ((enc == "aes_gcm_v2_sha256_keymat" ||
                            enc == "seal_v2_sha256_xor") &&
                        s.keymat.isNullOrBlank()
                    ) {
                        return "step $n: $enc without keymat"
                    }
                    // Plain "aes_gcm" (31 Dec videst lane): shape is
                    // resolved by the key material it carries —
                    // key_hex = b64url iv12, keymat = v2 envelope.
                    // Keyless plain aes_gcm is still invalid wire.
                    if (enc == "aes_gcm" && s.keymat.isNullOrBlank()) {
                        val hex = s.keyHex?.trim().orEmpty()
                        if (hex.length !in setOf(32, 48, 64) ||
                            hex.any { it.digitToIntOrNull(16) == null }
                        ) return "step $n: aes_gcm without keymat/key_hex"
                    }
                }
                "delay" -> {
                    delayCount++
                    val ms = s.ms ?: return "step $n: delay without ms"
                    if (ms <= 0 || ms > MAX_DELAY_MS) return "step $n: delay out of range"
                    delayTotalMs += ms
                }
                "dispatch" -> {
                    // Generic child dispatch: a url template, nested
                    // child steps, or platform+code the engine fails
                    // honestly per-copy (no host route is guessed).
                    if (s.url.isNullOrBlank() && s.childSteps.isNullOrEmpty() &&
                        (s.platform.isNullOrBlank() || s.code.isNullOrBlank())
                    ) return "step $n: dispatch without child"
                    if (!s.url.isNullOrBlank() && !isHttpOrVarUrl(s.url)) {
                        return "step $n: url must be http(s)"
                    }
                }
                "nonce" -> {
                    val count = s.bytes ?: 16
                    if (count !in 8..64) return "step $n: nonce bytes out of range"
                    if (s.out.isNullOrBlank()) return "step $n: nonce without out"
                }
                "json_renditions" -> {
                    val spec = s.jsonRenditions
                        ?: return "step $n: json_renditions without spec"
                    if (s.from.isNullOrBlank() ||
                        !isExtractSource(s.from)
                    ) return "step $n: json_renditions bad from"
                    if (s.out.isNullOrBlank()) {
                        return "step $n: json_renditions without out"
                    }
                    val paths = spec.itemsPaths.orEmpty().filterNotNull()
                    if (paths.isEmpty() || paths.size > 4) {
                        return "step $n: json_renditions items_paths"
                    }
                    if (spec.urlField.isNullOrBlank() ==
                        spec.urlTemplate.isNullOrBlank()
                    ) return "step $n: json_renditions url source"
                    if (spec.extensions.orEmpty().filterNotNull()
                            .isEmpty()
                    ) return "step $n: json_renditions extensions"
                    for (pattern in listOfNotNull(
                        spec.tokenPattern, spec.heightPattern,
                    ) + spec.excludePatterns.orEmpty().filterNotNull() +
                        spec.deprioritizePatterns.orEmpty().filterNotNull()
                    ) {
                        if (pattern.length > MAX_PATTERN_CHARS) {
                            return "step $n: json_renditions pattern"
                        }
                        try {
                            Regex(pattern)
                        } catch (_: Exception) {
                            return "step $n: json_renditions bad regex"
                        }
                    }
                }
                "set" -> {
                    if ((s.value?.length ?: 0) > MAX_URL_CHARS) {
                        return "step $n: set value too long"
                    }
                }
                "noop" -> Unit
                else -> return "step $n: unknown type ${s.type}"
            }
        }
        if (delayCount > MAX_DELAY_STEPS) return "too many delay steps"
        if (delayTotalMs > MAX_TOTAL_DELAY_MS) return "total delay too long"
        return null
    }

    /**
     * Stale check against the server's clock (`server_time` from /play —
     * the device clock is never trusted for this). A stale recipe is
     * skipped, never executed, and reported as `stale`.
     */
    fun isStale(serverTimeSeconds: Long): Boolean {
        // Play-first: missing proven_at/ttl is UNKNOWN, not stale.
        // The old rule dropped every incomplete-info copy before a
        // single fetch. Only a proven expiry is stale, and even a
        // stale copy is retried as a last wave by the runner.
        if (serverTimeSeconds <= 0) return false
        val proven = provenAt?.takeIf { it > 0 } ?: return false
        // Conditional proof ages out on its own clock: an
        // unproven copy proven over a day ago (the proof_stale
        // horizon) is stale even when no recipe TTL was served.
        // Missing proven_at stays unknown, never stale.
        val conditional = servingStatus?.trim()?.lowercase() in
            setOf("conditional", "unproven") ||
            linkProven == false || hostProven == false
        if (conditional && serverTimeSeconds - proven > 86_400L) return true
        val ttl = recipeTtlSeconds?.takeIf { it > 0 } ?: return false
        return serverTimeSeconds - proven > ttl
    }

    /**
     * Play-first fatal check used by the engine/codec. [validate]
     * stays the strict wire-spec diagnostic; minting must not die
     * on incomplete info (missing id/version/ttl/proven_at, one bad
     * header, an unknown optional step/field/format). Those are
     * dropped/defaulted/skipped per-copy in the engine, secret
     * headers/keys are never sent, and unknown ops never execute.
     * Fatal is only: kill switch, no steps at all, or a step count
     * past the hard work cap.
     */
    fun fatalReason(): String? {
        if (enabled == false) return "recipe disabled (kill switch)"
        // Serving/host gate: explicit conflict, disabled
        // registry/hosts, or a dead/blocked serving, link or
        // host status is a server verdict, not incomplete
        // info -- never mint it. Conditional/unproven is NOT
        // fatal; it stays the labelled last resort.
        if (servingConflict == true) return "serving conflict"
        if (registryEnabled == false) return "registry disabled"
        if (hostsEnabled == false) return "hosts disabled"
        val deadWords = setOf("blocked", "dead", "disabled", "unavailable")
        if (servingStatus?.trim()?.lowercase() in deadWords) {
            return "serving ${servingStatus?.trim()?.lowercase()}"
        }
        if (linkStatus?.trim()?.lowercase() in deadWords) {
            return "link ${linkStatus?.trim()?.lowercase()}"
        }
        if (hostStatus?.trim()?.lowercase() in deadWords) {
            return "host ${hostStatus?.trim()?.lowercase()}"
        }
        val safeSteps = steps.orEmpty()
        if (safeSteps.isEmpty()) return "no steps"
        if (safeSteps.size > MAX_TOLERANT_STEPS) {
            return "too many steps (${safeSteps.size})"
        }
        return null
    }

    companion object {
        /** The only wire-format version this engine understands. */
        const val RECIPE_WIRE_VERSION: Int = 1

        /**
         * 3864: max 12 steps (was 6 — the V-Cloud chain needs
         * get/extract/decode/extract/get/extract… past six), max 1
         * delay, max 10 s total delay. The step TYPE allowlist and
         * the per-step caps below are what make >6 safe; a recipe
         * past 12, or using any non-allowlisted type/encoding/
         * content-type/header, is invalid and never executes.
         */
        const val MAX_RECIPE_STEPS: Int = 12
        const val LEGACY_MAX_RECIPE_STEPS: Int = 6
        /** Census: vidrift/vidraft browser identity is 12 headers. */
        const val MAX_HEADERS: Int = 16
        const val MAX_HEADER_VALUE_CHARS: Int = 1024
        const val MAX_URL_CHARS: Int = 2048
        const val MAX_PATTERN_CHARS: Int = 512
        const val MAX_FIELDS: Int = 16
        const val MAX_FIELD_VALUE_CHARS: Int = 2048
        const val MAX_JSON_BODY_CHARS: Int = 4096
        const val MAX_DECODE_INPUT_CHARS: Int = 8192

        /**
         * AES-GCM envelope input cap (31 Dec videst parity): the
         * checker/mobile prover put no 8K cap on the {d,n,v}
         * envelope, and a multi-source plaintext legitimately
         * exceeds it. GCM tag verification bounds the risk; the
         * cap stays finite so a hostile body cannot force an
         * unbounded decrypt.
         */
        const val MAX_AES_DECODE_INPUT_CHARS: Int = 65_536
        const val MAX_DECODE_OUTPUT_CHARS: Int = 8192

        /** seal_v2_sha256_xor nonce-search bound (`m`): hard cap,
         *  never an unbounded search on a hostile envelope. */
        const val MAX_SEAL_V2_NONCE_BOUND: Int = 150_000

        /** Packer unpack caps: embed page in, config text out. Work
         * budget (count x payload) bounds substitution scanning. */
        const val MAX_PACKER_INPUT_CHARS: Int = 2 * 1024 * 1024
        const val MAX_PACKER_PAYLOAD_CHARS: Int = 256 * 1024
        const val MAX_PACKER_KEYS_CHARS: Int = 64 * 1024
        const val MAX_PACKER_COUNT: Int = 2_000
        const val MAX_PACKER_OUTPUT_CHARS: Int = 512 * 1024
        const val MAX_PACKER_WORK: Long = 64_000_000L

        /** Step types the engine will ever execute (3864 allowlist). */
        val ALLOWED_STEP_TYPES: Set<String> =
            setOf("get", "post", "extract", "decode", "delay", "json_renditions")

        /** Decode encodings the engine will ever run (3864 allowlist). */
        val ALLOWED_ENCODINGS: Set<String> = setOf("base64", "base64url", "url", "packer")

        /** POST content types the engine will ever send (3864 allowlist). */
        val ALLOWED_CONTENT_TYPES: Set<String> = setOf("form", "json")

        /** Hard work cap for tolerant minting (strict spec cap stays 12). */
        const val MAX_TOLERANT_STEPS: Int = 32

        /**
         * Generic step-type aliases -> canonical op, or null when the
         * op is truly unknown (engine skips it if unneeded, fails
         * only that copy if its output is needed; never executes it).
         * Shape inference (url=>fetch, pattern=>extract, ...) lives
         * in the engine.
         */
        fun normalizeStepType(raw: String?): String? =
            when (raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_')) {
                "get", "fetch", "request", "http", "http_get", "load", "open",
                "visit", "page", "bridge", "head" -> "get"
                "post", "http_post", "submit", "form_post", "json_post",
                "api", "api_call" -> "post"
                "extract", "regex", "match", "parse", "find", "scrape",
                "pick", "capture", "search" -> "extract"
                "decode", "unpack", "base64_decode", "decrypt_decode" -> "decode"
                "delay", "wait", "sleep", "pause", "countdown" -> "delay"
                "set", "assign", "template", "value" -> "set"
                "noop", "no_op", "log", "comment", "note" -> "noop"
                "dispatch", "child", "child_dispatch", "embed_dispatch",
                "delegate" -> "dispatch"
                "nonce", "random", "random_bytes" -> "nonce"
                "json_renditions" -> "json_renditions"
                else -> null
            }

        /** Content-type aliases -> form/json/raw, null = unknown. */
        fun normalizeContentType(raw: String?): String? =
            when (raw?.trim()?.lowercase()?.substringBefore(';')?.trim()) {
                null, "", "form", "form-urlencoded",
                "application/x-www-form-urlencoded", "multipart",
                "multipart/form-data" -> "form"
                "json", "application/json", "text/json",
                "application/vnd.api+json" -> "json"
                "text", "text/plain", "xml", "application/xml",
                "text/xml", "raw" -> "raw"
                else -> null
            }

        /** Decode-encoding aliases -> canonical, null = unknown. */
        fun normalizeEncoding(raw: String?): String? =
            when (raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_')) {
                "base64", "b64", "base_64", "b64_nopad",
                "base64_nopad" -> "base64"
                "base64url", "base64_url", "b64url", "urlsafe_base64",
                "base64_urlsafe", "b64url_nopad",
                "base64url_nopad" -> "base64url"
                "aes_gcm" -> "aes_gcm"
                "aes_gcm_b64url_iv12" -> "aes_gcm_b64url_iv12"
                "aes_gcm_v2_sha256_keymat" -> "aes_gcm_v2_sha256_keymat"
                "fillu_v1" -> "fillu_v1"
                "seal_v2_sha256_xor" -> "seal_v2_sha256_xor"
                "url", "percent", "urldecode", "url_decode", "uri",
                "uri_decode", "percent_decode" -> "url"
                "packer", "packed", "p_a_c_k_e_r" -> "packer"
                "hex", "base16" -> "hex"
                "html", "html_entities", "entities" -> "html"
                "rot13" -> "rot13"
                "reverse", "reversed" -> "reverse"
                "none", "plain", "identity", "text" -> "none"
                else -> null
            }

        /**
         * Protocol aliases -> hls/dash/progressive, null = unknown.
         * Unknown is not proven-progressive: it must never filter a
         * copy out of a band/protocol race by itself.
         */
        fun normalizeProtocol(raw: String?): String? {
            // One classification truth for every door (27 Dec 2026):
            // protocol, container and mime words arrive in many
            // spellings — parameters, leading dot, hyphen/space
            // separators, manifest MIME aliases, container MIME.
            // Exact-word doors disagreed: inline/headers said
            // progressive while fullscreen/download said HLS, so
            // the same copy froze in one place and passed another.
            // A codec word alone (h264/hevc) is NOT a protocol:
            // it can ride HLS, DASH or a file, so it stays unknown.
            val word = raw?.trim()?.lowercase()
                ?.substringBefore(';')?.trim()
                ?.removePrefix(".")
                ?.replace('-', '_')?.replace(' ', '_')
                ?.takeIf { it.isNotEmpty() } ?: return null
            return when (word) {
                "hls", "m3u8", "manifest", "hls_manifest", "apple_hls",
                "application/vnd.apple.mpegurl", "application/x_mpegurl",
                "application/vnd.mpegurl", "application/mpegurl",
                "audio/mpegurl", "audio/x_mpegurl" -> "hls"
                "dash", "mpd", "mpeg_dash", "dash_manifest",
                "application/dash+xml", "application/mpd",
                "application/vnd.mpeg.dash.mpd" -> "dash"
                "progressive", "file", "direct", "mp4", "m4v", "mkv",
                "matroska", "webm", "mov", "avi", "ts", "m2ts", "mpg",
                "mpeg", "3gp", "ogv", "flv", "wmv",
                "video/mp4", "video/x_m4v", "video/x_matroska",
                "video/matroska", "video/webm", "video/quicktime",
                "video/x_msvideo", "video/mp2t", "video/mpeg",
                "video/3gpp", "video/ogg", "video/x_flv",
                "video/x_ms_wmv" -> "progressive"
                else -> null
            }
        }

        /**
         * Header names a recipe may carry — the public-bridge set.
         * Everything else (Cookie, Authorization, X-Api-Key, any
         * token/key spelling) is refused; see [FORBIDDEN_HEADERS]
         * for the names that get the explicit secret verdict.
         */
        val ALLOWED_HEADERS: Set<String> = setOf(
            // "referrer" is the non-standard spelling some
            // templates send; rejecting it invalidated the
            // whole recipe. sanitizeRecipeHeaders renames it
            // to Referer (or a Referer removal marker).
            "user-agent", "referer", "referrer", "origin", "accept",
            "accept-language", "x-requested-with", "content-type",
            // Census 24 Dec: browser identity the checker proved
            // with — dropping these changed mint identity on
            // vidrift/vidraft (8 of 12 headers, 156 recipes) and
            // vidbolt (Sec-Fetch-Dest recipe+step).
            "sec-fetch-dest", "sec-fetch-mode", "sec-fetch-site",
            "sec-fetch-user", "sec-ch-ua", "sec-ch-ua-mobile",
            "sec-ch-ua-platform", "upgrade-insecure-requests",
        )

        /** Secret-bearing header name in any spelling: exact secret
         * names, a secret word as a whole `-` segment (x-refresh-token,
         * x-bearer, x-service-key), or a secret substring. A step token
         * must never ride a header into the player/download. */
        fun isSecretHeaderName(name: String): Boolean {
            // Normalise separators first: X_Token / X.Token spell the
            // same secret as X-Token and must not slip past by shape.
            val lower = name.trim().lowercase().replace('_', '-').replace('.', '-')
            if (lower in FORBIDDEN_HEADERS) return true
            if (lower in setOf("set-cookie", "www-authenticate")) return true
            val secretSegments = setOf(
                "token", "bearer", "key", "secret", "password",
                "cookie", "auth", "session", "credential", "private",
                "jwt", "csrf", "xsrf", "otp", "pin", "sign", "signature",
            )
            if (lower.split('-').any { it in secretSegments }) return true
            // Substring too: x-token2 / x-mytoken / x-key2 carry the
            // secret word glued to other characters, no clean segment.
            return listOf(
                "cookie", "authorization", "api-key", "apikey", "auth",
                "secret", "password", "session", "credential", "private",
                "token", "bearer", "key", "jwt", "csrf", "xsrf", "signature",
            ).any { it in lower }
        }

        fun isAllowedHeader(name: String, stepScoped: Boolean = false): Boolean {
            val lower = name.trim().lowercase()
            if (lower in ALLOWED_HEADERS) return true
            if (isSecretHeaderName(lower)) {
                // Step-scoped bridge token (census: X-VB-Token on
                // one vidbolt step): server-sent, sent only on
                // that step, never recipe/output/final media.
                // Hard secrets (cookie/auth/key/session/secret/
                // password/csrf) stay refused even step-scoped.
                if (!stepScoped) return false
                val hard = listOf(
                    "cookie", "authorization", "api-key", "apikey",
                    "auth", "secret", "password", "session",
                    "credential", "private", "bearer", "key",
                    "jwt", "csrf", "xsrf", "signature",
                )
                if (hard.any { it in lower }) return false
                return Regex("x-[a-z0-9][a-z0-9-]*token[a-z0-9-]*")
                    .matches(lower)
            }
            return Regex("x-[a-z0-9][a-z0-9-]*").matches(lower)
        }
        /**
         * Whole-value step-token placeholder, e.g. `X-VB-Token: ${'$'}{vb}`.
         * The ONLY header template the engine substitutes: step-scoped,
         * `x-*-token` name (hard secrets stay refused by
         * [isAllowedHeader]), entire trimmed value is one `${'$'}{var}`
         * with a lowercase var name (mirrors the server framing regex).
         * Partial templates (`Bearer ${'$'}{vb}`, `${'$'}{vb}-x`), recipe/output
         * maps and non-token names never qualify. Returns the var name.
         */
        val STEP_TOKEN_PLACEHOLDER: Regex =
            Regex("""\$\{([a-z][a-z0-9_]{0,31})\}""")

        fun stepTokenVar(name: String, value: String): String? {
            if (!isSecretHeaderName(name)) return null
            if (!isAllowedHeader(name, stepScoped = true)) return null
            return STEP_TOKEN_PLACEHOLDER.matchEntire(value.trim())
                ?.groupValues?.get(1)
        }

        fun headerMapReason(
            map: Map<String,String>,
            allowContentType: Boolean = true,
            stepScoped: Boolean = false,
        ): String? {
            if (map.orEmpty().size > MAX_HEADERS) return "too many headers (${map.orEmpty().size})"
            for ((name, value) in map.orEmpty()) {
                if (name == null || value == null) continue
                val lower = name.trim().lowercase()
                if (lower in FORBIDDEN_HEADERS) return "forbidden header $name"
                if (!allowContentType && lower == "content-type") return "header not allowed $name"
                if (!isAllowedHeader(lower, stepScoped)) return "header not allowed $name"
                if (value.length > MAX_HEADER_VALUE_CHARS) return "header value too long $name"
                if (value.any { it.code < 0x20 || it.code == 0x7f }) return "header value has control chars $name"
                // Header values are never ${'$'}{var}-substituted, with one
                // exact exception: a step-scoped x-*-token header whose
                // whole value is ${'$'}{var} (vidbolt X-VB-Token: ${'$'}{vb}).
                // The engine binds it from a prior extract into a
                // transient map for that step only, or fails the step;
                // recipe/output maps and partial templates stay refused,
                // so a placeholder can never ride to final media.
                if ("\${" in value &&
                    !(stepScoped && stepTokenVar(name, value) != null)
                ) return "header value must not be a template $name"
            }
            return null
        }
        /** Secret-bearing header names: refused even before the allowlist. */
        val FORBIDDEN_HEADERS: Set<String> = setOf(
            "cookie", "authorization", "proxy-authorization",
            "x-api-key", "api-key", "x-auth-token", "x-access-token",
        )

        /** Body/field keys that would smuggle a secret into a mint. */
        val FORBIDDEN_BODY_KEYS: Set<String> = setOf(
            "cookie", "authorization", "api_key", "apikey", "x-api-key",
            "password", "secret", "client_secret", "access_token",
        )

        /** True when a step uses a 3864 extension (json/decode/>6 steps). */
        fun usesExtendedSteps(recipe: WireRecipe): Boolean =
            recipe.steps.orEmpty().size > LEGACY_MAX_RECIPE_STEPS ||
                recipe.steps.orEmpty().any { step ->
                    normalizeStepType(step.type) in
                        setOf("decode", "dispatch", "nonce") ||
                        normalizeContentType(step.contentType) == "json"
                }

        /** A literal step URL must be http(s); a `${var}` URL is checked after binding. */
        fun isHttpOrVarUrl(url: String): Boolean {
            val u = url.trim()
            return u.startsWith("https://", ignoreCase = true) ||
                u.startsWith("http://", ignoreCase = true) ||
                u.startsWith("\${")
        }

        /**
         * A JSON body template naming a secret key is invalid before
         * any substitution. Key scan only (the engine parses the
         * substituted body for real); `${var}` placeholders are
         * values, never keys, in a legitimate template.
         */
        fun jsonBodyKeyReason(body: String): String? {
            val keyPattern = Regex("\"([A-Za-z0-9_-]+)\"\\s*:")
            for (match in keyPattern.findAll(body)) {
                val key = match.groupValues[1].lowercase()
                if (key in FORBIDDEN_BODY_KEYS) return "forbidden json key $key"
            }
            return null
        }
        const val MAX_DELAY_STEPS: Int = 1
        const val MAX_DELAY_MS: Long = 10_000L
        const val MAX_TOTAL_DELAY_MS: Long = 10_000L

        /** Spec §1: max 2 attempts of one recipe before the next rank. */
        const val MAX_RECIPE_ATTEMPTS: Int = 2

        /** Spec §2: max 3 recipes per /play response. */
        const val MAX_RECIPES_PER_RESPONSE: Int = 3

        /**
         * A literal (variable-free) step URL that IS a media file is a
         * pre-minted file URL smuggled into the recipe — a server bug.
         * The probe step (`GET ${file_url}`) is exempt because it carries
         * a variable, never a literal. This is a heuristic guard, not a
         * proof: a bridge page that happens to end in `.mp4` would trip
         * it, and that is the safe direction to fail in.
         */
        fun embeddedFileUrlReason(url: String): String? {
            if ("\${" in url) return null
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            val mediaSuffixes = listOf(".mp4", ".mkv", ".m3u8", ".mpd", ".ts", ".webm", ".mov", ".avi")
            return if (mediaSuffixes.any { path.endsWith(it) }) {
                "embedded file url"
            } else {
                null
            }
        }

        /** `<var>.body` or `<var>.headers.<Name>` — the only extract
         * sources. Header pick is allowed (Location etc.) but a secret
         * response header (Set-Cookie / Authorization / *-token) is
         * never pickable: that would be a cookie_pick by another name,
         * and the picked value could reach file_url or a later step. */
        fun isExtractSource(from: String): Boolean {
            val parts = from.split('.')
            if (parts.size < 2 || parts[0].isBlank()) return false
            if (parts[1] == "body") return parts.size == 2
            if (parts[1] != "headers" || parts.size < 3) return false
            val name = parts.drop(2).joinToString(".")
            return name.isNotBlank() && !isSecretHeaderName(name)
        }
    }
}

/**
 * One failure/play report back to the server (spec §3). Ids and error
 * classes only — never a raw URL, header, or token value, so a report
 * can never leak a secret.
 */
data class WireRecipeReport(
    @SerializedName("device_id")
    val deviceId: String? = null,
    @SerializedName("app_version")
    val appVersion: String? = null,
    @SerializedName("recipe_id")
    val recipeId: String? = null,
    @SerializedName("release_id")
    val releaseId: Long? = null,
    val band: String? = null,
    val outcome: String? = null,
    @SerializedName("error_class")
    val errorClass: String? = null,
    @SerializedName("failed_step")
    val failedStep: Int = 0,
    @SerializedName("http_status")
    val httpStatus: Int = 0,
    @SerializedName("elapsed_ms")
    val elapsedMs: Long = 0L,
    @SerializedName("attempted_at")
    val attemptedAt: Long = 0L,
    @SerializedName("minted_ok")
    val mintedOk: Boolean = false,
    /** Random per-attempt id: server dedupe key. Without it the
     *  same phone + recipe + outcome deduped forever and repeat
     *  plays/fails never counted again. */
    @SerializedName("attempt_id")
    val attemptId: String? = null,
    @SerializedName("quality_category")
    val qualityCategory: String? = null,
    @SerializedName("network_type")
    val networkType: String? = null,
    @SerializedName("first_frame_ms")
    val firstFrameMs: Long? = null,
    @SerializedName("ttfb_ms")
    val ttfbMs: Long? = null,
    @SerializedName("played_seconds")
    val playedSeconds: Double? = null,
)
