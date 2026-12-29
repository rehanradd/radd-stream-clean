package com.raddstream.app.network.models

import com.google.gson.annotations.SerializedName

/**
 * The server's quality ladder, as the wire delivers it.
 *
 * WHY THE APP READS THIS AT ALL: the ledger holds up to six copies of the same
 * print on six servers, and only the server can say which one to start. This is
 * that verdict, already collapsed — one row per quality band, each holding
 * exactly one link. The app does not re-rank them and never shows a list of
 * copies, which is both the owner's "don't confuse the user" rule and the reason
 * one detail response cannot be used to lift our whole link inventory.
 *
 * Every key here is one the public edge already publishes (see
 * `Fast_Fetch/redact.py`'s `ladder_link` view): handles, our own copy, and how
 * the copy behaves. There is no field that could hold a site name or an
 * upstream address, so nothing can be displayed by accident.
 */

/** The single winner of one ladder rung: everything a player needs to start. */
data class LadderLink(
    @SerializedName("stream_id")
    val streamId: String? = null,
    /** OUR OWN `/api/v1/stream?id=<handle>` redirector, never somebody else's URL. */
    @SerializedName("play_url")
    val playUrl: String? = null,
    /** Ours: `direct | resolve | download | external`. */
    val kind: String? = null,
    val playable: Boolean = false,
    /** Server-written scrape status: `active | dead | expired`. */
    val status: String? = null,
    @SerializedName("expires_at")
    val expiresAt: String? = null,
    @SerializedName("is_resumable")
    val isResumable: Boolean? = null,
    @SerializedName("is_temporary")
    val isTemporary: Boolean? = null,
    @SerializedName("file_size_bytes")
    val fileSizeBytes: Long? = null,
    /** The probe-measured Content-Type of the winner copy (`video/mp4`,
     * `application/vnd.apple.mpegurl`, …). Null when the copy was never probed:
     * the row then claims no stream category rather than a guessed one. */
    @SerializedName("mime_type")
    val mimeType: String? = null,
    /** Ours: "Fast direct" | "Standard". */
    val label: String? = null,
    /** Client-side decrypt scheme ("aes-ctr") when this copy's bytes are
     * ciphertext the app must decrypt on-device. Null/absent = plain bytes. */
    val decrypt: String? = null,
    /**
     * G1 (9 Dec 2026): the per-URL request headers the server served for
     * this rung's winning copy (`Referer`, `Origin`, `Cookie`, …) — the
     * player sends them verbatim. Absent on every ladder the server has
     * sent so far, so an empty map keeps the old behaviour exactly.
     */
    @SerializedName("http_headers")
    val httpHeaders: Map<String, String> = emptyMap(),
    /** 3856: host label for this copy when the server names one (display
     *  only, per-host verdicts). Null = unknown, never guessed. */
    val host: String? = null,
    /** 3864: ranked phone-mint recipes for this copy, when served. */
    val recipes: List<WireRecipe> = emptyList(),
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
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    @SerializedName("hosts_enabled") val hostsEnabled: Boolean? = null,
    @SerializedName("serving_conflict") val servingConflict: Boolean? = null,
    @SerializedName("can_download_proven") val canDownloadProven: Boolean? = null,
    @SerializedName("sole_conditional") val soleConditional: Boolean? = null,
    /** Server protocol truth for THIS winner copy (`hls` |
     * `progressive` | `dash`), when served on the link itself.
     * Unread, a DASH winner whose tier named no protocol lost
     * its shape before the ladder ever saw it. */
    val protocol: String? = null,
) {
    val bestUrl: String? get() = playUrl?.trim()?.takeIf { WireText.isHttpUrl(it) }
    val isEphemeral: Boolean get() = isTemporary == true
    val isResumableLink: Boolean get() = isResumable == true
    val isDead: Boolean get() = listOf(status, linkStatus, servingStatus)
        .any { it?.trim()?.lowercase() in setOf("dead", "expired", "unavailable", "blocked") }
}

/**
 * One rung of the ladder. [backupHandles] are the runner-ups of the *same* band,
 * as opaque handles only: the player may hop to one silently, at the exact
 * position, without another request and without ever learning who serves it.
 */
data class LadderTier(
    /** `2160p | 1080p | 720p | 480p | sd | unspecified` — the row key of the switch. */
    val band: String = "",
    /** What the rung is called for a viewer who has never heard our vocabulary. */
    val quality: String? = null,
    /** Our own copy: "4K Ultra HD · HEVC". Never a site or a server name. */
    val label: String? = null,
    /** `play` when this rung can start here, `download_only` when it cannot. */
    val mode: String? = null,
    val playable: Boolean = false,
    /** How many copies collapsed into this one row — scale, not provenance. */
    val copies: Int = 0,
    val link: LadderLink? = null,
    @SerializedName("backup_handles")
    val backupHandles: List<String> = emptyList(),
    /** The winning print's stored audio languages (`["Hindi", "English"]`).
     * Empty when the print's languages column is empty: the row then shows no
     * audio line rather than a title-guessed language. */
    @SerializedName("audio_languages")
    val audioLanguages: List<String> = emptyList(),
    /**
     * The winner print's size truth (3685 backend): measured file size
     * or the print's stated/per-episode size. Null = unknown. The app
     * dropped this key entirely, so episode rungs whose winner link
     * was never probed showed no size although the server knew it.
     */
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
    /** 3856: bitrate x runtime estimate, shown with ≈, never exact. */
    @SerializedName("size_estimate_bytes")
    val sizeEstimateBytes: Long? = null,
    /** Tier-level copy size + truth (24 Dec): recipe tiers carry
     * these with link=null; unread, the row lost its size label. */
    @SerializedName("copy_size_bytes")
    val copySizeBytes: Long? = null,
    @SerializedName("size_truth")
    val sizeTruth: String? = null,
    /** The winner print's subtitle languages (`["English"]`). */
    @SerializedName("subtitle_languages")
    val subtitleLanguages: List<String> = emptyList(),
    /** 3856: tier-level host label, same contract as [LadderLink.host]. */
    val host: String? = null,
    /** 3864: ranked recipes for this band (all hosts), when served. */
    val recipes: List<WireRecipe> = emptyList(),
    @SerializedName("recommended_recipe_id")
    val recommendedRecipeId: String? = null,
    @SerializedName("server_time")
    val serverTime: Long? = null,
    @SerializedName("report_endpoint")
    val reportEndpoint: String? = null,
    val protocol: String? = null,
    /** 18 Dec file truth on the tier itself: full tracks + truth flags. */
    @SerializedName("audio_tracks")
    val audioTracks: List<WireTrack> = emptyList(),
    @SerializedName("subtitle_tracks")
    val subtitleTracks: List<WireTrack> = emptyList(),
    @SerializedName("audio_truth")
    val audioTruth: String? = null,
    @SerializedName("subtitle_truth")
    val subtitleTruth: String? = null,
    @SerializedName("exact_height")
    val exactHeight: Int? = null,
    val container: String? = null,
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
    @SerializedName("can_download_proven") val canDownloadProven: Boolean? = null,
    @SerializedName("sole_conditional") val soleConditional: Boolean? = null,
    /** Tier-level probe MIME (`application/dash+xml`, …) when
     * served on the tier itself — recipe tiers have no winner
     * link to carry it, and unread it left a DASH tier with a
     * protocol word but no MIME (or neither). */
    @SerializedName("mime_type") val mimeType: String? = null,
)

/** The ladder's own pointer: the rung `Auto` starts at, and the handle it uses. */
data class LadderAuto(
    val band: String? = null,
    /** `best` — the server's reason in its own words, never a server name. */
    val reason: String? = null,
    @SerializedName("stream_id")
    val streamId: String? = null,
)

/** One scope's ladder: a movie has a single group, a series one per episode. */
data class OptionGroup(
    /** Free TEXT from the ledger (`"1"`, `"Season 7"`, null) — not re-derived here. */
    val season: String? = null,
    val episode: String? = null,
    val tiers: List<LadderTier> = emptyList(),
    val auto: LadderAuto? = null,
    @SerializedName("download_only_bands")
    val downloadOnlyBands: List<String> = emptyList(),
)
