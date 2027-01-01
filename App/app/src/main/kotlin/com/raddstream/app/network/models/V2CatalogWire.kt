package com.raddstream.app.network.models

import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.raddstream.app.data.QualityCategory
import com.raddstream.app.network.streamRedirectUrl

/**
 * A v2 art `src` as an address Coil can fetch: the server mints a
 * root-relative `/api/v1/art?…` handle when it has no public base, and
 * the art policy refuses relative URLs — v2 rails (Recently added,
 * Pick 3) painted blank placeholders while v1/TMDB rails loaded (3472).
 * Absolute URLs pass through; only our art handle is resolved.
 */
internal fun absolutizeArtUrl(src: String?, baseUrl: String?): String? {
    val clean = src?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (!clean.startsWith("/api/v1/art")) return clean
    val base = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return clean
    return base + clean
}

/*
 * v2 CATALOG WIRE DTOs — the JSON `Fast_Fetch/catalog_api.py` ACTUALLY sends on
 * GET /api/v2/browse, /api/v2/search and /api/v2/works/{id} (Phase 7, M1).
 *
 * These are NOT the shapes `V2Wire.kt` guessed at: that file's `WireWork` expects
 * flat `poster_url`/`backdrop_urls` strings and top-level `seasons`/`releases`
 * lists, but the server sends a structured `poster` object (`{src, kind, index}`)
 * on list items, an `images: {poster, backdrops}` object on a work detail, and
 * prints nested under `prints[]` with `audio`/`subtitles`/`coverage` objects and
 * `release_id` (not `id`) as the key. A DTO that parses the spec instead of the
 * server decodes everything to null — the exact mistake the old `WirePlayBundle`
 * made — so every field here was checked against `catalog_api.py` (`_browse_item`,
 * `work_detail`, `_print_view`, `_link_view`) before it was written.
 *
 * Two decode-safety rules, inherited from `V2Wire.kt`:
 *  1. NO field is typed as an enum. Gson would throw on a value added later; every
 *     enum is a String plus `fromWire(...)` in `toDomain()`.
 *  2. NO collection has a non-empty default and no scalar is non-null unless the
 *     server guarantees it, because a partially-implemented v2 route is expected to
 *     answer with missing keys rather than crash.
 *
 * ID SPACES: a v2 row is a WORK (`cat_works.id`); a v1 row is a POST (`posts.id`).
 * They are different numbers for the same title, and a work id must never be
 * passed where a post id is expected (Room favorites/history, `GET
 * /api/v1/posts/{id}`, the adult revalidation ledger). A mapped [Post] therefore
 * carries the work id in [Post.workId] and a NEGATIVE [Post.id] (`-workId`): a
 * negative id can never name a v1 post, `ResumeTile.of` already drops rows with
 * `postId <= 0`, and the id-keyed rails stay unique per work. Detail navigation
 * branches on `workId` first (see `Screen.Detail.createRouteForWork`); the real
 * v1 post id is resolved inside `CatalogRepository.getWorkDetailV2` through the
 * `work_ref` bridge and stored as the mapped detail's id.
 */

/** One structured artwork handle as the v2 read model serves it (`_images`). */
data class WireV2Image(
    val src: String? = null,
    val kind: String? = null,
    val index: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val locale: String? = null,
)

/** The availability block of a grid item (`_available_view`). */
data class WireAvailability(
    val stream: Boolean? = null,
    val download: Boolean? = null,
    val any: Boolean? = null,
    /** Phase A: "available" (legacy "proven" also accepted by parsers). */
    val state: String? = null,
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
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
) {
    val isAvailable: Boolean get() = any == true || stream == true || download == true ||
        state?.trim()?.lowercase() in setOf("available", "proven", "active")
}

/** The entitlement block of a grid item: only the model is ever served. */
data class WireEntitlementRef(
    val model: String? = null,
)

/**
 * One `_browse_item` row: the shape GET /api/v2/browse and GET /api/v2/search
 * both return under `items[]`. `poster` is the structured object, NOT a URL
 * string — its `src` is already our own `/api/v1/art` handle or a public-CDN
 * URL, exactly as the v1 rows serve it. `prints` is a COUNT here, not a list;
 * the prints themselves only arrive on the detail route.
 */
data class WireBrowseItem(
    val id: Long? = null,
    @SerializedName("work_ref")
    val workRef: String? = null,
    val title: String? = null,
    val year: Int? = null,
    @SerializedName("work_type")
    val workType: String? = null,
    val animated: Boolean? = null,
    val poster: WireV2Image? = null,
    val backdrops: List<WireV2Image> = emptyList(),
    /** `imdb_rating` is TEXT in the ledger ("6.9"), never a JSON number. */
    val rating: String? = null,
    /** Votes behind [rating]; slim=1 serves them, rating truth needs >=100. */
    @SerializedName("rating_imdb_votes")
    val ratingImdbVotes: Long? = null,
    @SerializedName("rating_tmdb_votes")
    val ratingTmdbVotes: Long? = null,
    val genres: List<String?> = emptyList(),
    val languages: List<String?> = emptyList(),
    val country: String? = null,
    val industry: String? = null,
    @SerializedName("original_language")
    val originalLanguage: String? = null,
    val subtitled: Boolean? = null,
    @SerializedName("english_subtitled")
    val englishSubtitled: Boolean? = null,
    @SerializedName("hindi_dubbed")
    val hindiDubbed: Boolean? = null,
    /** Separate language poster: this card's language; null = single card. */
    @SerializedName(value = "card_language", alternate = ["cardLanguage"])
    val cardLanguage: String? = null,
    /** Audio Detail opens with for this card; null = viewer preference. */
    @SerializedName(value = "open_audio", alternate = ["openAudio", "open_audio_language"])
    val openAudio: String? = null,
    @SerializedName("poster_url")
    val posterUrl: String? = null,
    @SerializedName("backdrop_url")
    val backdropUrl: String? = null,
    @SerializedName("result_kind")
    val resultKind: String? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    @SerializedName("season_label")
    val seasonLabel: String? = null,
    @SerializedName("open_season")
    val openSeason: Int? = null,
    @SerializedName("season_year")
    val seasonYear: Int? = null,
    @SerializedName("episode_count")
    val episodeCount: Int? = null,
    @SerializedName("ready_episode_count")
    val readyEpisodeCount: Int? = null,
    @SerializedName("total_episode_count")
    val totalEpisodeCount: Int? = null,
    @SerializedName("seasons_count")
    val seasonsCount: Int? = null,
    @SerializedName("season_options")
    val seasonOptions: List<SeasonOption>? = null,
    @SerializedName("family_id")
    @JsonAdapter(FlexibleStringDeserializer::class)
    val familyId: String? = null,
    @SerializedName("release_date")
    val releaseDate: String? = null,
    @SerializedName("site_count")
    val siteCount: Int? = null,
    val seasons: Int? = null,
    val episodes: Int? = null,
    val prints: Int? = null,
    @SerializedName("quality_max")
    val qualityMax: String? = null,
    @SerializedName("quality_max_truth") val qualityMaxTruth: String? = null,
    @SerializedName("best_quality_score")
    val bestQualityScore: Int? = null,
    val available: WireAvailability? = null,
    val flags: List<String?> = emptyList(),
    @SerializedName("identity_suspect")
    val identitySuspect: Boolean? = null,
    val entitlement: WireEntitlementRef? = null,
    /** Top-billed cast for Search/Browse cards; null on old servers. */
    @SerializedName(value = "cast_names", alternate = ["castNames"])
    @JsonAdapter(FlexibleStringDeserializer::class)
    val castNames: String? = null,
) {
    /**
     * A list-row [Post]. `contentType` is the v1 word the tiles already render:
     * `anime` is a work_type on this wire but a flag on a v1 row, so it becomes
     * `series` + [Post.isAnimated]. `id` is the negative-work-id sentinel
     * described in the file header — never a v1 post id.
     */
    fun toPost(baseUrl: String? = null): Post = Post(
        // Long, never an IntRange: `id in 1..Int.MAX_VALUE` does not compile
        // (IntRange.contains takes Int; Kotlin converts no Long to Int).
        id = if (id != null && id >= 1 && id <= Int.MAX_VALUE) -id.toInt() else 0,
        workId = id,
        title = title.orEmpty(),
        cleanTitle = title,
        year = year,
        contentType = when (workType?.trim()?.lowercase()) {
            // 3856 Wreck-It Ralph: animated MOVIE (no seasons/episodes)
            // arrived work_type=anime and painted Anime + dead Play.
            // Anime series needs episode proof; else it is a movie.
            "anime" -> if ((seasons ?: 0) > 0 || (episodes ?: 0) > 0) "series" else "movie"
            else -> workType
        },
        // Honest absent: unknown stays null, never a guessed false.
        isAnimated = animated ?: workType?.trim()?.equals("anime", ignoreCase = true)?.takeIf { it },
        seasons = seasons?.toString(), qualityMax = qualityMax, qualityMaxTruth = qualityMaxTruth,
        posterUrl = absolutizeArtUrl(posterUrl ?: poster?.src, baseUrl),
        // slim=1 drops the backdrops array and serves flat backdrop_url;
        // reading only the array left every slim card backdrop-less.
        backdropUrls = (backdrops.mapNotNull { absolutizeArtUrl(it.src, baseUrl) }
            .ifEmpty { listOfNotNull(absolutizeArtUrl(backdropUrl, baseUrl)) })
            .takeIf { it.isNotEmpty() }
            ?.joinToString(prefix = "[\"", postfix = "\"]", separator = "\",\"") {
                it.replace("\\", "\\\\").replace("\"", "\\\"")
            },
        imdbRating = rating,
        ratingImdbVotes = ratingImdbVotes,
        ratingTmdbVotes = ratingTmdbVotes,
        imdbId = null,
        tmdbId = null,
        genres = genres.filterNotNull().joinToString(", ").takeIf { it.isNotBlank() },
        industry = industry,
        country = country,
        releaseDate = releaseDate,
        // All audio languages, not only the first: first-only made
        // Naruto read English/Japanese and hid the Hindi dub.
        language = languages.filterNotNull().joinToString(", ").takeIf { it.isNotBlank() },
        languages = languages,
        originalLanguage = originalLanguage,
        cardLanguage = cardLanguage,
        openAudio = openAudio,
        subtitled = subtitled,
        englishSubtitled = englishSubtitled,
        hindiDubbed = hindiDubbed,
        resultKind = resultKind,
        seasonNumber = seasonNumber,
        seasonLabel = seasonLabel,
        openSeason = openSeason,
        seasonYear = seasonYear,
        episodeCount = episodeCount,
        readyEpisodeCount = readyEpisodeCount,
        totalEpisodeCount = totalEpisodeCount,
        seasonsCount = seasonsCount,
        seasonOptions = seasonOptions,
        familyId = familyId,
        releaseCount = prints,
        sourceCount = null,
        workRef = workRef,
        castNames = castNames,
    )
}

/** The envelope `send_layer2` puts around a browse/search answer. */
data class WireBrowseResponse(
    val ok: Boolean = false,
    val items: List<WireBrowseItem> = emptyList(),
    @SerializedName("next_cursor")
    val nextCursor: String? = null,
    @SerializedName("has_more")
    val hasMore: Boolean = false,
    @SerializedName("total_estimate")
    val totalEstimate: Int? = null,
    /** True when the server capped the total (see total_estimate): the real total is larger. */
    @SerializedName("total_capped")
    val totalCapped: Boolean? = null,
    val count: Int? = null,
    val query: String? = null,
    val sort: String? = null,
    @SerializedName("did_you_mean") val didYouMean: String? = null,
)

/** The `images` object of a work detail (`_images`). */
data class WireDetailImages(
    val poster: WireV2Image? = null,
    val backdrops: List<WireV2Image> = emptyList(),
)

/** The `work` object of GET /api/v2/works/{id} (`work_detail`). */
data class WireDetailWork(
    val id: Long? = null,
    @SerializedName("work_ref")
    val workRef: String? = null,
    val title: String? = null,
    @SerializedName("original_title")
    val originalTitle: String? = null,
    val year: Int? = null,
    @SerializedName("work_type")
    val workType: String? = null,
    val animated: Boolean? = null,
    @SerializedName("release_date")
    val releaseDate: String? = null,
    val synopsis: String? = null,
    val genres: List<String?> = emptyList(),
    val languages: List<String?> = emptyList(),
    val country: String? = null,
    val industry: String? = null,
    @SerializedName("original_language")
    val originalLanguage: String? = null,
    val subtitled: Boolean? = null,
    @SerializedName("english_subtitled")
    val englishSubtitled: Boolean? = null,
    @SerializedName("hindi_dubbed")
    val hindiDubbed: Boolean? = null,
    @SerializedName(value = "card_language", alternate = ["cardLanguage"])
    val cardLanguage: String? = null,
    @SerializedName(value = "open_audio", alternate = ["openAudio", "open_audio_language"])
    val openAudio: String? = null,
    val rating: String? = null,
    @SerializedName("runtime_minutes")
    val runtimeMinutes: Int? = null,
    val images: WireDetailImages? = null,
    @SerializedName("site_count")
    val siteCount: Int? = null,
    @SerializedName("print_count")
    val printCount: Int? = null,
    @SerializedName("episode_count")
    val episodeCount: Int? = null,
    @SerializedName("season_count")
    val seasonCount: Int? = null,
    @SerializedName("quality_max")
    val qualityMax: String? = null,
    @SerializedName("quality_max_truth") val qualityMaxTruth: String? = null,
    @SerializedName("best_quality_score")
    val bestQualityScore: Int? = null,
    @SerializedName("trailer_url")
    val trailerUrl: String? = null,
)

/** The `identity` object: the ids the detail resolves against, no work key. */
data class WireDetailIdentity(
    @SerializedName("imdb_id")
    val imdbId: String? = null,
    @SerializedName("tmdb_id")
    val tmdbId: Int? = null,
    @SerializedName("tvdb_id")
    val tvdbId: Int? = null,
    @SerializedName("work_type")
    val workType: String? = null,
)

/** One episode inside a detail season. */
data class WireDetailEpisode(
    val id: Long? = null,
    val number: Int? = null,
    @SerializedName("absolute_number")
    val absoluteNumber: Int? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    val title: String? = null,
    val overview: String? = null,
    @SerializedName("air_date")
    val airDate: String? = null,
    @SerializedName("runtime_minutes")
    val runtimeMinutes: Int? = null,
    @SerializedName("best_release_id")
    val bestReleaseId: Long? = null,
    @SerializedName("print_ids")
    val printIds: List<Long?> = emptyList(),
    @SerializedName("print_labels")
    val printLabels: List<String?> = emptyList(),
    @SerializedName("quality_options")
    val qualityOptions: List<String?> = emptyList(),
    @SerializedName("print_count")
    val printCount: Int? = null,
)

/** One season of a work detail. */
data class WireDetailSeason(
    val id: Long? = null,
    val number: Int? = null,
    @SerializedName("season_type")
    val seasonType: String? = null,
    val title: String? = null,
    @SerializedName("episode_count")
    val episodeCount: Int? = null,
    @SerializedName("enumerated_episode_count")
    val enumeratedEpisodeCount: Int? = null,
    val episodes: List<WireDetailEpisode> = emptyList(),
    @SerializedName("print_ids")
    val printIds: List<Long?> = emptyList(),
    @SerializedName("pack_only")
    val packOnly: Boolean? = null,
)

/**
 * One row of the v2 detail's `episode_guide`: a season's totals only —
 * its number and its episode total from `cat_episodes`, never an
 * enumeration. The guide is the light view of [WireDetailSeason] the
 * detail screen renders from when the print list is capped at 1,000:
 * a season whose prints fell past the cap still has its row here, so
 * the screen shows the true season count. `episode_count` 0 with
 * `pack_only` true is a season offered as one whole-season file (its
 * span past the 120-episode enumeration guard materialised nothing),
 * not an empty season.
 */
data class WireEpisodeGuideEntry(
    val season: Int? = null,
    @SerializedName("episode_count")
    val episodeCount: Int? = null,
    @SerializedName("enumerated_episode_count")
    val enumeratedEpisodeCount: Int? = null,
    @SerializedName("pack_only")
    val packOnly: Boolean? = null,
    // APK4740: the guide is per-episode rows; dropping these left
    // bare "Episode N" rows with no title/still/air date on v2.
    val episode: Int? = null,
    @SerializedName("episode_id") val episodeId: Int? = null,
    @SerializedName("unit_id") val unitId: Int? = null,
    val title: String? = null,
    @SerializedName("still_url") val stillUrl: String? = null,
    @SerializedName("air_date") val airDate: String? = null,
    @SerializedName("runtime_minutes") val runtimeMinutes: Int? = null,
    @SerializedName("quality_options") val qualityOptions: List<String>? = null,
    @SerializedName("audio_languages") val audioLanguages: List<String>? = null,
    @SerializedName("subtitle_languages") val subtitleLanguages: List<String>? = null,
    @SerializedName("audio_truth") val audioTruth: String? = null,
    @SerializedName("subtitle_truth") val subtitleTruth: String? = null,
    @SerializedName("next_available") val nextAvailable: EpisodeGuideNext? = null,
    val overview: String? = null,
)

/** A print's coverage block (`_print_view.coverage`). */
data class WireDetailCoverage(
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
    val enumerated: Boolean? = null,
)

/** A print's audio block. */
data class WireDetailAudio(
    val languages: List<String?> = emptyList(),
    val channels: String? = null,
    val codecs: List<String?> = emptyList(),
    @SerializedName("dual_audio")
    val dualAudio: Boolean? = null,
)

/** A print's subtitle block. */
data class WireDetailSubtitles(
    val mode: String? = null,
    val languages: List<String?> = emptyList(),
)

/** A print's link counts. */
data class WireDetailCounts(
    val links: Int? = null,
    val streamable: Int? = null,
    val downloadable: Int? = null,
)

/**
 * One `_link_view` row. The key is `link_id`, NOT `id` (the `WireLink` DTO's
 * `id` field never matches this shape), and there is deliberately NO `play_url`:
 * the player builds our own redirector from `stream_id` (see
 * [toSourceDetail]), exactly as the v2 play bundle does. `downloadable`,
 * `is_temporary`, `is_resumable` and `mime_type` are NOT served here — the
 * view carries `playability`, `ephemeral`, `resumable` and `content_type`
 * instead, and the mapping derives the rest from those. `playable` is the
 * server's own verdict (group <= resolve, state not unplayable, ledger id
 * present) — a link with no ledger id is not playable even though it is not
 * dead, so `dead` alone must never stand in for it.
 */
data class WireDetailLink(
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
    /** The server's own playable verdict — see the class KDoc. Null when the server did not say. */
    val playable: Boolean? = null,
    val group: Int? = null,
    val state: String? = null,
    val dead: Boolean? = null,
    val tier: Int? = null,
    val protocol: String? = null,
    @SerializedName("content_type")
    val contentType: String? = null,
    val ephemeral: Boolean? = null,
    @SerializedName("expires_at")
    val expiresAt: Double? = null,
    val resumable: Boolean? = null,
    @SerializedName("accepts_ranges")
    val acceptsRanges: Boolean? = null,
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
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
    /** Client-side decrypt scheme ("aes-ctr") when this copy's bytes are
     * ciphertext the app must decrypt on-device. Null/absent = plain bytes.
     * The value names the scheme, never the hoster. */
    val decrypt: String? = null,
    @SerializedName("copy_id") val copyId: Long? = null,
    @SerializedName("recipe_id") val recipeId: String? = null,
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
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    /** 24 Dec APK4634: this copy's labelled size estimate (top
     * band) + per-band estimates, so the download sheet prices
     * every band/season total before play/prepare. Approx only. */
    @SerializedName("size_estimate_bytes") val sizeEstimateBytes: Long? = null,
    @SerializedName("size_estimates_by_band")
    val sizeEstimatesByBand: Map<String, Long>? = null,
) {
    /**
     * A v1-shaped [SourceDetail]: the detail screen, the player and the
     * download card all read that model, so a v2 print must speak it. The
     * play URL is OUR redirector for the handle — the wire carries no URL,
     * by design, and a link with no handle has nothing to play.
     */
    fun toSourceDetail(baseUrl: String, releaseId: Long?, qualityBand: String? = null): SourceDetail = SourceDetail(
        streamId = streamId.orEmpty(),
        playUrl = streamId?.takeIf { it.isNotBlank() }?.let { streamRedirectUrl(baseUrl, it, qualityBand) },
        linkId = linkId?.toInt(),
        releaseId = releaseId?.toInt(),
        label = label,
        kind = kind,
        playability = playability,
        protocol = protocol,
        container = null,
        status = state,
        state = state,
        // The wire's own verdict: a link with no ledger id is not playable even
        // though it is not dead, so `dead` alone must never stand in for it.
        playable = playable,
        downloadable = when (playability) {
            "download", "both" -> true
            "stream", "resolve_required" -> false
            else -> null
        },
        isTemporary = ephemeral,
        isResumable = resumable,
        resumable = resumable,
        ephemeral = ephemeral,
        httpStatus = httpStatus,
        fileSizeBytes = sizeBytes,
        sizeBytes = sizeBytes,
        mimeType = contentType,
        rankScore = rankScore,
        tier = tier,
        latencyMs = latencyMs,
        speedMbps = speedMbps,
        lastEvidenceAt = lastEvidenceAt,
        expiresAt = expiresAt,
    )
}

/**
 * One `_print_view` row: a `cat_releases` row with its links. `id` is
 * `release_id` on the wire; the flat `audio_languages` / `subtitle_mode`
 * keys `WirePrint` expects do not exist — they ride under `audio` /
 * `subtitles` objects, and the coverage rides under `coverage`.
 */
data class WireDetailPrint(
    @SerializedName("release_id")
    val releaseId: Long? = null,
    @SerializedName("work_id")
    val workId: Long? = null,
    @SerializedName("print_label")
    val printLabel: String? = null,
    val label: String? = null,
    val coverage: WireDetailCoverage? = null,
    val resolution: String? = null,
    @SerializedName("quality_label")
    val qualityLabel: String? = null,
    @SerializedName("source_tag")
    val sourceTag: String? = null,
    val codec: String? = null,
    @SerializedName("bit_depth")
    val bitDepth: Int? = null,
    val hdr: List<String?> = emptyList(),
    val container: String? = null,
    val edition: String? = null,
    @SerializedName("print_version")
    val printVersion: Int? = null,
    @SerializedName("release_group")
    val releaseGroup: String? = null,
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
    @SerializedName("size_per_episode_bytes")
    val sizePerEpisodeBytes: Long? = null,
    val audio: WireDetailAudio? = null,
    val subtitles: WireDetailSubtitles? = null,
    val watermarked: Boolean? = null,
    @SerializedName("official_print")
    val officialPrint: Boolean? = null,
    @SerializedName("quality_score")
    val qualityScore: Int? = null,
    val flags: List<String?> = emptyList(),
    val counts: WireDetailCounts? = null,
    @SerializedName("created_at")
    val createdAt: String? = null,
    @SerializedName("quality_options")
    val qualityOptions: List<String?>? = null,
    val links: List<WireDetailLink> = emptyList(),
) {
    /**
     * A v1-shaped [ReleaseDetail]. `season`/`episode` come from the structured
     * coverage, not from parsing the label: a pack has a season and no episode,
     * a single episode has both. `size` is the byte figure as text, because
     * [ReleaseDetail.sizeBytes] parses the text form.
     */
    fun toReleaseDetail(baseUrl: String, v1PostId: Int): ReleaseDetail = ReleaseDetail(
        id = releaseId?.toInt() ?: 0,
        postId = v1PostId.takeIf { it > 0 },
        releaseTitle = printLabel,
        season = coverage?.seasonNumber?.toString(),
        episode = when (coverage?.type) {
            "single_episode" -> coverage.episodeFirst?.toString()
            "episode_range" -> coverage.episodeRange
            else -> null
        },
        quality = qualityLabel ?: resolution,
        codec = codec,
        size = sizeBytes?.let { formatBytes(it) },
        languages = audio?.languages?.filterNotNull()?.joinToString("|"),
        qualityOptions = qualityOptions,
        sources = links.map { it.toSourceDetail(baseUrl, releaseId, band().takeIf { b -> b != "unspecified" }) },
    )

    /** The quality band this print belongs on, by the server's own rule (`tiers.band_of`). */
    fun band(): String = bandOf(resolution, qualityLabel, label)
}

/**
 * GET /api/v2/resolve/{handle} with `redirect=0`: the re-resolved link's
 * measured facts, no location. Same facts `/api/v1/stream?redirect=0` answers,
 * from the v2 universe (a cat link id, mintable back into a v1 stream handle
 * through the echoed `stream_id`).
 */
data class WireResolveResponse(
    val ok: Boolean = false,
    @SerializedName("link_ref")
    val linkRef: String? = null,
    @SerializedName("stream_id")
    val streamId: String? = null,
    val kind: String? = null,
    @SerializedName("mime_type")
    val mimeType: String? = null,
    @SerializedName("file_size_bytes")
    val fileSizeBytes: Long? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    val resumable: Boolean? = null,
    @SerializedName("expires_in")
    val expiresIn: Long? = null,
    val refreshed: Boolean? = null,
    /** Client-side decrypt scheme ("aes-ctr"), carried into [StreamResponse]. */
    val decrypt: String? = null,
    @SerializedName("decrypt_node_id")
    val decryptNodeId: String? = null,
    @SerializedName("decrypt_key")
    val decryptKey: String? = null,
)

/**
 * One embedded `season_artwork` row of GET /api/v2/works/{id} (Fix 7, Dec
 * 2026): the v1 bridge's season posters / episode stills, embedded so the
 * detail open skips the v1 calls. Same rows as the v1 detail's
 * [SeasonArtwork], except the image rides under `src` — the v2 image
 * vocabulary (`_images` serves `{src, kind, index}`) — because `url` is a
 * provenance key the server strips from v2 answers. Only CDN-hosted art
 * is ever emitted; a scraped-site image is dropped server-side.
 */
data class WireV2SeasonArtwork(
    val kind: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val src: String? = null,
) {
    fun toSeasonArtwork(): SeasonArtwork = SeasonArtwork(
        kind = kind,
        season = season ?: 0,
        episode = episode ?: 0,
        url = src,
    )
}

/**
 * GET /api/v2/works/{id}. Only the keys the mapper reads are modelled; Gson
 * ignores the rest (`parts`, `print_groups`, `review_queue`,
 * `scope_unresolved_prints`, `provenance`), so an additive server change can
 * never crash decoding.
 */
data class WireWorkDetailResponse(
    val ok: Boolean = false,
    val work: WireDetailWork? = null,
    /**
     * Fix 7 (Dec 2026): the embedded v1 bridge — the real v1 post id, the
     * cast list and the season artwork, served by the v2 detail itself so
     * the repository skips the `work_ref` bridge calls. Absent on old
     * servers (null/empty), which is exactly the bridge-fallback case.
     */
    @SerializedName("v1_post_id")
    val v1PostId: Int? = null,
    @SerializedName("cast_names")
    @JsonAdapter(FlexibleStringDeserializer::class)
    val castNames: String? = null,
    // APK4740: server sends full cast/directors + season options;
    // ignoring them made movie cast vanish and S2 wear S1's date.
    @SerializedName("cast_people")
    val castPeople: List<DetailPerson>? = null,
    @SerializedName("director_people")
    val directorPeople: List<DetailPerson>? = null,
    @SerializedName("season_options")
    val seasonOptions: List<SeasonOption>? = null,
    @SerializedName("result_kind")
    val resultKind: String? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    @SerializedName("open_season")
    val openSeason: Int? = null,
    @SerializedName("season_year")
    val seasonYear: Int? = null,
    @SerializedName("season_artwork")
    val seasonArtwork: List<WireV2SeasonArtwork> = emptyList(),
    val identity: WireDetailIdentity? = null,
    val seasons: List<WireDetailSeason> = emptyList(),
    /**
     * B2 (Nov 2026): the per-season totals. Old servers never send it,
     * so it decodes empty there and the screen keeps grouping the
     * releases it has — the guide only ever ADDS seasons, never removes.
     */
    @SerializedName("episode_guide")
    val episodeGuide: List<WireEpisodeGuideEntry> = emptyList(),
    val prints: List<WireDetailPrint> = emptyList(),
    val availability: WireAvailability? = null,
    val entitlements: List<WireEntitlement> = emptyList(),
    val flags: List<String?> = emptyList(),
    @SerializedName("identity_suspect")
    val identitySuspect: Boolean? = null,
    /**
     * Detail review (Nov 2026, P1): the v2 detail caps prints the same
     * way v1 caps releases (`catalog_api.py`: `print_total` /
     * `prints_truncated` on the work-detail payload) — the `prints` list
     * is not the work's whole print set. Mapped through to
     * [PostDetail.releaseTotal] / [PostDetail.releasesTruncated], the
     * one truncation signal the detail screen reads.
     */
    @SerializedName("print_total")
    val printTotal: Int? = null,
    @SerializedName("prints_truncated")
    val printsTruncated: Boolean? = null,
) {
    /**
     * A v1-shaped [PostDetail]: the detail screen, the player and the download
     * card all read that model, so a v2 work must speak it.
     *
     * `v1PostId` is the post id the `work_ref` bridge resolved — or, since
     * Fix 7 (Dec 2026), the id the v2 detail itself embedded (0 when neither
     * resolved): Room favorites/history and the adult ledger key on it, so
     * it must be a real post id or 0, never the work id. `castNames` and
     * `seasonArtwork` ride embedded the same way, with the v1 detail as
     * the fallback — and a detail that dropped the cast section would be
     * worse than the v1 page it replaces.
     *
     * `optionGroups` is built here, client-side, from the prints: the v2
     * detail serves `print_groups`, not the server-collapsed ladder, and the
     * quality card reads [OptionGroup]. The winner rule is the server's own
     * (best playable copy by `rank_score` per band); the server's `/play`
     * bundle remains the authority at play time, so this ladder can only
     * offer what the bundle would also offer.
     */
    fun toPostDetail(
        baseUrl: String,
        v1PostId: Int = 0,
        castNames: String? = null,
        seasonArtwork: List<SeasonArtwork> = emptyList(),
        castPeople: List<DetailPerson>? = null,
        directorPeople: List<DetailPerson>? = null,
        seasonOptions: List<SeasonOption>? = null,
    ): PostDetail? {
        val people = castPeople ?: this.castPeople
        val directors = directorPeople ?: this.directorPeople
        val detailWork = work ?: return null
        val releases = prints.map { it.toReleaseDetail(baseUrl, v1PostId) }
        return PostDetail(
            id = v1PostId,
            title = detailWork.title.orEmpty(),
            cleanTitle = detailWork.title,
            year = detailWork.year,
            releaseDate = detailWork.releaseDate,
            runtimeMinutes = detailWork.runtimeMinutes,
            contentType = when (detailWork.workType?.trim()?.lowercase()) {
                "anime" -> if ((detailWork.seasonCount ?: 0) > 0 ||
                    (detailWork.episodeCount ?: 0) > 0
                ) "series" else "movie"
                else -> detailWork.workType
            },
            seasons = detailWork.seasonCount?.toString(), qualityMax = detailWork.qualityMax, qualityMaxTruth = detailWork.qualityMaxTruth,
            posterUrl = absolutizeArtUrl(detailWork.images?.poster?.src, baseUrl),
            backdropUrls = detailWork.images?.backdrops
                ?.mapNotNull { absolutizeArtUrl(it.src, baseUrl)?.takeIf(String::isNotBlank) }
                ?.takeIf { it.isNotEmpty() }
                ?.let { urls -> urls.joinToString(",", "[", "]") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" } },
            imdbRating = detailWork.rating,
            imdbId = identity?.imdbId,
            tmdbId = identity?.tmdbId,
            genres = detailWork.genres.filterNotNull().joinToString(", ").takeIf { it.isNotBlank() },
            synopsis = detailWork.synopsis,
            // Full cast first; cast_names is the same people joined,
            // derived here when only cast_people rode the wire.
            castNames = castNames ?: this.castNames
                ?: people?.map { it.name }?.filter { it.isNotBlank() }
                    ?.joinToString(", ")?.takeIf { it.isNotBlank() },
            castPeople = people,
            directorPeople = directors,
            isAnimated = detailWork.animated
                ?: detailWork.workType?.trim()?.equals("anime", ignoreCase = true)?.takeIf { it },
            industry = detailWork.industry,
            country = detailWork.country,
            language = detailWork.languages.filterNotNull().joinToString(", ")
                .takeIf { it.isNotBlank() },
            languages = detailWork.languages,
            originalLanguage = detailWork.originalLanguage,
            hindiDubbed = detailWork.hindiDubbed,
            cardLanguage = detailWork.cardLanguage,
            openAudio = detailWork.openAudio,
            subtitled = detailWork.subtitled,
            englishSubtitled = detailWork.englishSubtitled,
            releases = releases,
            releaseTotal = printTotal,
            releasesTruncated = printsTruncated,
            // B2: the guide rides through to the detail screen, which
            // renders its seasons from it when the release list is
            // capped. Entries without a season number carry nothing the
            // screen can file, so they are dropped, never defaulted to 0.
            episodeGuideRows = episodeGuide.mapNotNull { entry ->
                val season = entry.season ?: return@mapNotNull null
                EpisodeGuideEntry(
                    season = season,
                    episodeCount = entry.episodeCount ?: 0,
                    enumeratedEpisodeCount = entry.enumeratedEpisodeCount
                        ?: entry.episodeCount ?: 0,
                    packOnly = entry.packOnly ?: false,
                    episode = entry.episode ?: 0,
                    episodeId = entry.episodeId,
                    unitId = entry.unitId,
                    title = entry.title,
                    stillUrl = entry.stillUrl,
                    runtimeMinutes = entry.runtimeMinutes?.takeIf { it in 3..600 },
                    qualityOptions = entry.qualityOptions?.filterNotNull()
                        ?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct(),
                    audioLanguages = entry.audioLanguages,
                    subtitleLanguages = entry.subtitleLanguages,
                    audioTruth = entry.audioTruth,
                    subtitleTruth = entry.subtitleTruth,
                    nextAvailable = entry.nextAvailable,
                    airDate = entry.airDate,
                    overview = entry.overview?.trim()
                        ?.replace(Regex("\\s+"), " ")
                        ?.takeIf { it.isNotBlank() }?.take(600),
                )
            },
            optionGroups = buildOptionGroups(prints, baseUrl),
            workRef = detailWork.workRef,
            seasonArtworkRows = seasonArtwork.ifEmpty { null },
            trailerUrl = detailWork.trailerUrl,
            seasonOptions = seasonOptions ?: this.seasonOptions,
            seasonYear = seasonYear,
            resultKind = resultKind,
            seasonNumber = seasonNumber,
            openSeason = openSeason,
        )
    }
}

/**
 * Which quality band a print's own words describe — the server's rule
 * (`Fast_Fetch/tiers.py::band_of`), copied verbatim so the client-built ladder
 * cannot disagree with the server-collapsed one about what a rung is. "HD"
 * alone is 720p, never 1080p: promising 1080p for a 720p file shows a blurry
 * picture under a label the viewer trusted.
 */
internal fun bandOf(vararg texts: String?): String {
    // Actual height first, mapped to its user category span
    // (540->480p, 692->720p, 1040->1080p); words only as fallback.
    for (text in texts) QualityCategory.labelOf(text)?.let { return it }
    val blob = texts.filterNotNull().joinToString(" ").lowercase()
    val patterns = listOf(
        "2160p" to listOf("2160", "4k", "uhd"), // HDR is a format, never a resolution (3849 truth fix)
        "1080p" to listOf("1080", "full hd", "fhd"),
        "720p" to listOf("720", "hd rip"),
        "480p" to listOf("480", "sdrip", "sd rip"),
        "sd" to listOf("360", "240", "400p", "cam", "hdts", "hd-ts"),
    )
    for ((band, needles) in patterns) {
        if (needles.any { it in blob }) return band
    }
    if ("hd" in blob || "hdtv" in blob) return "720p"
    return "unspecified"
}

/** The display name of a band, as the server names it (`tiers.py`). */
private fun bandLabel(band: String): String = when (band) {
    "2160p" -> "4K Ultra HD"
    "1080p" -> "Full HD"
    "720p" -> "HD"
    "480p" -> "480p"
    "sd" -> "SD"
    else -> band
}

/** One print's byte figure as the text [ReleaseDetail.sizeBytes] parses. */
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> "%.1f GB".format(java.util.Locale.US, bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> "%.0f MB".format(java.util.Locale.US, bytes / 1_000_000.0)
    bytes >= 1_000L -> "%.0f KB".format(java.util.Locale.US, bytes / 1_000.0)
    else -> "$bytes B"
}

/**
 * The server-collapsed ladder, built from v2 prints: one [OptionGroup] per
 * scope (a movie is a single null/null group; a series has one per season, and
 * one per episode where prints cover single episodes), one [LadderTier] per
 * band in the scope, the winner the best playable copy by `rank_score`.
 * A scope whose prints have no playable link still gets its tiers with
 * `mode = download_only`, so the card can offer the keep instead of vanishing.
 */
internal fun buildOptionGroups(prints: List<WireDetailPrint>, baseUrl: String): List<OptionGroup> {
    data class Scope(val season: Int?, val episode: Int?)
    val byScope = prints.groupBy { print ->
        when (print.coverage?.type) {
            "whole_work" -> Scope(null, null)
            "season_pack", "parts" -> Scope(print.coverage?.seasonNumber, null)
            "single_episode" -> Scope(print.coverage?.seasonNumber, print.coverage?.episodeFirst)
            "episode_range" -> Scope(print.coverage?.seasonNumber, print.coverage?.episodeFirst)
            else -> Scope(print.coverage?.seasonNumber, null)
        }
    }
    return byScope.entries.sortedWith(
        compareBy({ it.key.season ?: -1 }, { it.key.episode ?: -1 }),
    ).map { (scope, scopePrints) ->
        val byBand = scopePrints.groupBy { it.band() }
        val tiers = byBand.entries.sortedBy { bandRank(it.key) }.map { (band, bandPrints) ->
            val links = bandPrints.flatMap { print ->
                print.links.map { link -> print to link }
            }.filter { (_, link) -> !link.streamId.isNullOrBlank() }
            // A link is playable when the server says so — or when it carries a
            // client-side decrypt scheme this app can run ("aes-ctr"): the
            // server's `playable` stays false for such a copy, because an old
            // client that cannot decrypt must never be offered it.
            // Dead is dead even when decryptable, and an
            // unsupported decrypt scheme is never playable:
            // aes-ctr only rescues a live copy whose server
            // playable flag stayed false for old clients.
            fun linkPlayable(link: WireDetailLink): Boolean {
                val decrypt = link.decrypt?.trim()?.lowercase()
                val decryptSupported = decrypt.isNullOrEmpty() ||
                    decrypt == "aes-ctr"
                return link.dead != true && decryptSupported &&
                    (link.playable != false || decrypt == "aes-ctr")
            }
            val playable = links.filter { (_, link) -> linkPlayable(link) }
            val ordered = (playable.ifEmpty { links }).sortedWith(
                compareByDescending<Pair<WireDetailPrint, WireDetailLink>> { (_, link) -> link.rankScore ?: 0 }
                    .thenByDescending { (_, link) -> link.speedMbps ?: 0.0 },
            )
            val winner = ordered.firstOrNull()
            val winnerPlayable = winner != null && linkPlayable(winner.second)
            LadderTier(
                band = band,
                quality = winner?.first?.resolution,
                label = bandLabel(band),
                mode = if (winnerPlayable) "play" else "download_only",
                playable = winnerPlayable,
                copies = links.size,
                link = winner?.let { (print, link) ->
                    LadderLink(
                        streamId = link.streamId,
                        playUrl = link.streamId?.let { streamRedirectUrl(baseUrl, it, band.takeIf { b -> b != "unspecified" }) },
                        kind = link.kind,
                        playable = winnerPlayable,
                        status = link.state,
                        expiresAt = link.expiresAt?.toString(),
                        isResumable = link.resumable,
                        isTemporary = link.ephemeral,
                        fileSizeBytes = link.sizeBytes, copySizeBytes = link.copySizeBytes, sizeTruth = link.sizeTruth,
                        mimeType = link.contentType,
                        label = link.label,
                        decrypt = link.decrypt,
                    )
                },
                // Backups compatible where data exists: same
                // band by construction, plus live/decryptable,
                // proven shape match and shared proven audio.
                // Unknown shape/audio stays compatible.
                backupHandles = ordered.drop(1).filter { (print, link) ->
                    if (!linkPlayable(link)) return@filter false
                    val winnerLink = winner?.second
                    fun shape(l: WireDetailLink?): String? {
                        val words = listOf(l?.protocol, l?.contentType, l?.kind)
                            .map {
                                it?.trim()?.lowercase()
                                    ?.takeIf { w ->
                                        w !in setOf(
                                            "direct", "resolve", "download",
                                            "external", "embed", "html",
                                        )
                                    }
                            }
                            .map { WireRecipe.normalizeProtocol(it) }
                        return words.firstOrNull { it == "hls" || it == "dash" }
                            ?: words.firstOrNull { it == "progressive" }
                    }
                    val a = shape(winnerLink)
                    val b = shape(link)
                    if (a != null && b != null && a != b) return@filter false
                    val winnerAudio = winner?.first?.audio?.languages
                        ?.filterNotNull()?.map { it.trim().lowercase() }
                        ?.filter { it.isNotEmpty() }?.toSet().orEmpty()
                    val backupAudio = print.audio?.languages
                        ?.filterNotNull()?.map { it.trim().lowercase() }
                        ?.filter { it.isNotEmpty() }?.toSet().orEmpty()
                    winnerAudio.isEmpty() || backupAudio.isEmpty() ||
                        backupAudio.any { it in winnerAudio }
                }.mapNotNull { (_, link) -> link.streamId }
                    .filter { it != winner?.second?.streamId }
                    .distinct(),
                audioLanguages = winner?.first?.audio?.languages?.filterNotNull().orEmpty(),
                sizeBytes = winner?.first?.sizeBytes ?: winner?.first?.sizePerEpisodeBytes ?: winner?.second?.sizeBytes,
                // Same copy, this band's estimate (never a twin's):
                // by-band map first, top-band estimate only when
                // this tier IS the print's band.
                sizeEstimateBytes = winner?.second?.sizeEstimatesByBand
                    ?.entries?.firstOrNull { it.key.equals(band, true) }?.value
                    ?: winner?.second?.sizeEstimateBytes
                        ?.takeIf { winner.first.band().equals(band, true) },
                subtitleLanguages = winner?.first?.subtitles?.languages?.filterNotNull().orEmpty(),
            )
        }
        val best = tiers.filter { it.playable }.minByOrNull { bandRank(it.band) }
        OptionGroup(
            season = scope.season?.toString(),
            episode = scope.episode?.toString(),
            tiers = tiers,
            auto = best?.link?.streamId?.let { LadderAuto(band = best.band, reason = "best", streamId = it) },
            downloadOnlyBands = tiers.filter { it.mode == "download_only" }.map { it.band },
        )
    }
}

/** 0 for the best band, ascending; `unspecified` last (mirrors `tiers.band_rank`). */
private fun bandRank(band: String): Int {
    val bands = listOf("2160p", "1080p", "720p", "480p", "sd")
    return if (band in bands) bands.indexOf(band) else bands.size
}
