package com.raddstream.app.network.models

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.raddstream.app.data.QualityCategory
import java.lang.reflect.Type
import java.util.Calendar
import java.util.Locale
class FlexibleStringDeserializer : JsonDeserializer<String> { override fun deserialize(json: JsonElement?, typeOfT: Type?, context: JsonDeserializationContext?): String? = when { json == null || json.isJsonNull -> null; json.isJsonArray -> json.asJsonArray.mapNotNull { if (it.isJsonNull) null else it.asString }.joinToString(", ").ifBlank { null }; json.isJsonPrimitive -> json.asString; else -> null } }


/**
 * M3 (home review, Nov 2026): the year a tile or header prints. Measured
 * on the live catalog: year >= 2027 is 53 rows, year < 1900 is 17, one
 * 5-digit year (20215) — a site mis-parse, e.g. "The Gentlemen (Season
 * 1-2)" filed as 2027. An impossible year is hidden (null) instead of
 * printed, so a bad parse can never show "2027" for a 2024 work. Next
 * year's films are allowed (announced releases); anything earlier than
 * 1900 or later than next year is not a release year. Pure, so the bound
 * is assertable without a clock.
 */
internal fun displayYearLabel(year: Int?, currentYear: Int): String? =
    displayYearLabel(year, currentYear, null)

/**
 * 3856: "2026 shown everywhere" — scrape-year defaults filed old
 * titles under the current year. A full release date is more
 * specific proof than the bare year field: when both exist and
 * disagree, the date's year paints.
 *
 * Lane A (25 Dec 2026): a FUTURE full date hides the year entirely —
 * a season dated later this year (or next year) painted its future
 * year on cards as if already released. The bare year field must
 * not resurrect it: the date is the more specific proof, and it
 * says "not yet". No date: bare year rules as before (future
 * hidden, current year shown — a real new release). Pure: today
 * is a parameter, defaulting to the real calendar day.
 */
internal fun displayYearLabel(
    year: Int?,
    currentYear: Int,
    releaseDate: String?,
    todayMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    todayDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH),
): String? {
    val date = releaseDate?.trim().orEmpty()
    val parts = date.split("-")
    val dateYear = parts.getOrNull(0)?.toIntOrNull()
        ?.takeIf { date.length >= 10 && date.getOrNull(4) == '-' }
    if (dateYear != null) {
        val month = parts.getOrNull(1)?.toIntOrNull()
        val day = parts.getOrNull(2)?.take(2)?.toIntOrNull()
        val future = dateYear > currentYear ||
            (dateYear == currentYear && month != null && day != null &&
                (month > todayMonth || (month == todayMonth && day > todayDay)))
        if (future) return null
        if (dateYear in 1900..currentYear) return dateYear.toString()
    }
    val y = year ?: return null
    if (y < 1900 || y > currentYear) return null
    return y.toString()
}

/**
 * M11 (home review, Nov 2026): a title is a new release when its year is
 * plausible and within the last two calendar years. The upper bound is
 * stricter than [displayYearLabel]'s: display allows next year's films
 * (announced releases), but NEW means released — a 2027 film in 2026 has
 * not come out yet, so it never earns the badge. A mis-parsed 2027 or
 * 20215 can never earn it either.
 */
internal fun isNewReleaseYear(year: Int?, currentYear: Int): Boolean {
    val y = year ?: return false
    if (y < 1900 || y > currentYear) return false
    return y >= currentYear - 1
}

/**
 * APK4761 future metadata: has this title actually released yet?
 * The year label already hides a future year/date, but the title
 * still headlined the hero and sat in "New releases" as if out.
 * One truth for every surface that claims "new / featured":
 * a full OWN release date decides (future date = not released,
 * past date = released even when the bare year field disagrees);
 * with no own date the own year decides (next year = not yet).
 * A season card's family date is season 1's, never this season's:
 * when [seasonYear] is known and the date's year differs, the date
 * is not this season's proof and [seasonYear] decides alone.
 * Unknown year and date = not proven future, so the title keeps
 * its ordinary rails (never hidden on missing metadata).
 * Pure: today is a parameter.
 */
internal fun isFutureRelease(
    year: Int?,
    seasonYear: Int?,
    releaseDate: String?,
    currentYear: Int,
    todayMonth: Int,
    todayDay: Int,
): Boolean {
    val ownYear = seasonYear ?: year
    val date = releaseDate?.trim().orEmpty()
    val parts = date.split("-")
    val dateYear = parts.getOrNull(0)?.toIntOrNull()
        ?.takeIf { date.length >= 10 && date.getOrNull(4) == '-' }
    val month = parts.getOrNull(1)?.toIntOrNull()
    val day = parts.getOrNull(2)?.take(2)?.toIntOrNull()
    val ownDate = dateYear != null && month != null && day != null &&
        (seasonYear == null || dateYear == seasonYear)
    if (ownDate) {
        return dateYear!! > currentYear ||
            (dateYear == currentYear &&
                (month!! > todayMonth || (month == todayMonth && day!! > todayDay)))
    }
    // Null-date current-year is unproven released: Coming soon, no Play.
    return ownYear != null && ownYear >= currentYear
}

/** The current calendar year, the bound [displayYearLabel] measures against. */
internal fun currentCalendarYear(): Int = Calendar.getInstance().get(Calendar.YEAR)

/**
 * APK4776 rating truth: a rating paints only when votes prove it was
 * measured. The catalog carried a filled 5.9 placeholder (votes null)
 * that painted as a real star. Rules: any votes > 0 = measured, paint
 * (even a real 5.9); votes sent but none > 0 = placeholder, hide;
 * votes absent entirely (old server, pre-votes wire) = legacy guard,
 * paint anything except the known 5.9 placeholder (59 on the old
 * 0-100 scale counts as 5.9). Pure.
 */
internal fun displayRatingOrNull(
    raw: String?,
    ratingImdbVotes: Long?,
    ratingTmdbVotes: Long?,
): String? {
    val value = raw?.trim()?.toDoubleOrNull() ?: return null
    val onTen = when {
        value <= 0.0 -> return null
        value <= 10.0 -> value
        value <= 100.0 -> value / 10.0
        else -> return null
    }
    // If vote counts were explicitly sent and both are 0, it's unrated/placeholder.
    val hasVoteData = ratingImdbVotes != null || ratingTmdbVotes != null
    val totalVotes = maxOf(ratingImdbVotes ?: 0L, ratingTmdbVotes ?: 0L)
    if (hasVoteData && totalVotes <= 0L) return null
    // Discard the known scraper 5.9 placeholder when votes were not verified.
    if (!hasVoteData && onTen in 5.85..5.95) return null
    return String.format(Locale.US, "%.1f", onTen)
}

/** [displayRatingOrNull] for a catalog row. */
val Post.displayRatingOrNull: String?
    get() = displayRatingOrNull(imdbRating, ratingImdbVotes, ratingTmdbVotes)

/** [displayRatingOrNull] for a detail row. */
val PostDetail.displayRatingOrNull: String?
    get() = displayRatingOrNull(imdbRating, ratingImdbVotes, ratingTmdbVotes)

/** APK4809 2026 gate: future release = Coming soon, no Play/Download. */
val Post.isFutureDated: Boolean
    get() {
        val now = java.util.Calendar.getInstance()
        return isFutureRelease(
            year = year,
            seasonYear = seasonYear,
            releaseDate = releaseDate,
            currentYear = now.get(java.util.Calendar.YEAR),
            todayMonth = now.get(java.util.Calendar.MONTH) + 1,
            todayDay = now.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }

val PostDetail.isFutureDated: Boolean
    get() {
        val now = java.util.Calendar.getInstance()
        return isFutureRelease(
            year = year,
            seasonYear = seasonYear,
            releaseDate = releaseDate,
            currentYear = now.get(java.util.Calendar.YEAR),
            todayMonth = now.get(java.util.Calendar.MONTH) + 1,
            todayDay = now.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }

/*
 * ─────────────────────────────────────────────────────────────────────────────
 *  v1 WIRE MODELS — a field-by-field map of what the server ACTUALLY serialises.
 * ─────────────────────────────────────────────────────────────────────────────
 * Ground truth (verified 2026-10-22 against `Fast_Fetch/viewer.py` + `fast_fetch.py`
 * and against a live `Fast_Fetch/multimovies.db`):
 *
 *  GET /api/v1/posts            → [PostsResponse]            (the served list view)
 *  GET /api/v1/posts/{id}       → [PostDetailResponse]       (post view + `releases[]`,
 *                               each release with `sources[]` projected by the link view)
 *  GET /api/v1/stream           → [StreamResponse]           (our own redirector, `redirect=0`)
 *  GET /api/v1/stats            → [StatsResponse]            (scale only, no per-site rows)
 *  GET /api/v1/trending         → [PostsResponse]            (the "Most copies" order,
 *                               `sort=trending` on /api/v1/posts, as its own route)
 *  GET /api/v1/related          → [PostsResponse]            ("Because you watch", scored
 *                               on the seed post's genres, cast, industry, type and year)
 *  GET /api/v1/facets           → [FacetsResponse]           (browse jump-off chips, each
 *                               with the count its tap delivers)
 *
 * Those four are the ENTIRE served surface. There is no `/api/v1/sync`, no
 * `/api/v2` endpoint at all, and the public answers carry NO source-site, hoster or upstream
 * URL anywhere — the redaction stops at the HTTP edge, so a key that is not here cannot be
 * rendered by this app by accident. `/api/v1/rules` is operator-only (loopback) and 404s
 * publicly, so this client must never try to unwrap a bridge itself. Every v2 type in this
 * package is a target contract, not a live endpoint (see [V2Wire] and [EndpointGaps]).
 *
 * Rules these models obey:
 *  1. A field exists only if the server sends that key. Where v1 ships free TEXT
 *     (`season`, `episode`, `quality`) the structured value is a documented DERIVATION
 *     computed by [ReleaseLabelParsing] — never a phantom `@SerializedName`.
 *  2. JSON type == Kotlin type. Numeric-or-text columns use the lenient adapters in
 *     `RaddGson.kt` (see its KDoc for why `is_temporary` is 0/1 on one endpoint and a
 *     boolean on another).
 *  3. Unknown keys are ignored by Gson, so an additive server change can never crash
 *     decoding (API_V2.md §16.6).
 *  4. Adult policy (App/AGENTS.md, API_V2.md §13): `is_18_plus` is deliberately NOT
 *     modelled anywhere in this app. The server filters at the SQL level and answers
 *     404 for a flagged id; the client neither reads, stores, renders nor requests the
 *     flag. `is_animated` is unrestricted metadata and IS modelled.
 */

/** Exact response of GET /api/v1/posts. `page`/`limit`/`total`/`total_pages` are always JSON ints. */
data class PostsResponse(
    val page: Int = 1,
    val limit: Int = 20,
    val total: Int = 0,
    @SerializedName("total_pages")
    val totalPages: Int = 1,
    val results: List<Post> = emptyList(),
    /**
     * True when the server's exact search found nothing and this page is the
     * one-edit-away fallback instead. The screen says so out loud, so a
     * viewer who typed "Avngers" knows why "Avengers" is what came back.
     */
    val fuzzy: Boolean = false,
    /**
     * App-design audit #37: the server's "did you mean" spelling for the
     * query ("avtar" → "Avatar"), or null when the query needs no
     * correction. Added to the wire ahead of the backend (the backend
     * worker is adding the field server-side); a server that does not
     * send it simply shows no line.
     */
    val suggestion: String? = null,
)

/** One entry of GET /api/v1/facets — a jump-off chip with its honest count. */
data class FacetEntry(
    val key: String,
    val label: String,
    val count: Int = 0,
)

/**
 * Exact response of GET /api/v1/facets. Every group is present even when
 * empty, and a count is the number of public posts the matching filter
 * returns — a chip never promises a count its tap cannot keep.
 */
data class FacetsResponse(
    val genres: List<FacetEntry> = emptyList(),
    val languages: List<FacetEntry> = emptyList(),
    val industries: List<FacetEntry> = emptyList(),
    val types: List<FacetEntry> = emptyList(),
    /** Real origin networks (Netflix, Amazon Prime) with proven counts. */
    val networks: List<NetworkFacetEntry> = emptyList(),
)

/** One entry of facets.networks — server sends {name, count}, proven titles only. */
data class NetworkFacetEntry(
    val name: String? = null,
    val count: Int = 0,
)

/** One catalog row of GET /api/v1/posts (the served `post_brief` view: identity + title fields + counts). */
data class Post(
    val id: Int,
    val title: String,
    @SerializedName("clean_title")
    val cleanTitle: String? = null,
    /**
     * The server's own display title (`display_title`) — the cleaned
     * title it prints on its own surfaces, with year/language/type
     * suffixes already stripped ("No Hard Feelings v2 – HDCAMRip" where
     * `clean_title` still reads "No Hard Feelings (2023) v2 – HDCAMRip
     * [HINDI HQ DUBBED] Full Movie"). Null on a server whose projection
     * predates the key — callers must fall back to [cleanTitle], never
     * assume it. Read it through [UserWords.detailTitle], never raw.
     */
    @SerializedName("display_title")
    val displayTitleWire: String? = null,
    /** `posts.year` — INTEGER affinity, so JSON number or null (a text year decodes to null). */
    val year: Int? = null,
    /** ISO release/first-air date when server proved one; null = year only. */
    @SerializedName("release_date")
    val releaseDate: String? = null,
    /**
     * `posts.content_type` — the values `classify_media()` ever writes are
     * `movie | series | complete_season | ongoing_season`. Animation is NOT one of them:
     * it is the separate [isAnimated] flag, which is also what the server's own `type=anime`
     * filter answers from (see [WorkType.fromContentType]).
     */
    @SerializedName("content_type")
    val contentType: String? = null,
    /**
     * `posts.is_animated` — an INTEGER 0/1 column, so it arrives as the JSON numbers `1`/`0`
     * on both list and detail rows, and [com.raddstream.app.network.LenientBooleanAdapter]
     * reads that alongside `true`/`false`. Metadata, not a restricted flag.
     *
     * Null means the server sent no key at all — an older projection, or a `full` payload
     * that omits it — and null must read as "we do not know", never as "not animated": the
     * tile keeps its plain `content_type` label and [WorkType.fromContentType] keeps the
     * series/movie it already had.
     */
    @SerializedName("is_animated")
    val isAnimated: Boolean? = null,
    /** `posts.seasons` — free TEXT ("2", "S01–S03"), nullable. */
    val seasons: String? = null,
    @SerializedName("quality_max") val qualityMax: String? = null,
    @SerializedName("quality_max_truth") val qualityMaxTruth: String? = null,
    @SerializedName("poster_url")
    val posterUrl: String? = null,
    /**
     * `posts.backdrop_urls` on the list row — the same wide TMDB/CDN artwork the detail
     * route sends, as TEXT holding a JSON array of URLs (or one bare URL). Read it with
     * [backdropList], never as a `List<String>`: the wire type is a String. Null on a
     * server whose list projection predates the column, which is why every wide-artwork UI
     * must fall back to [posterUrl] rather than assume it.
     */
    @SerializedName("backdrop_urls")
    val backdropUrls: String? = null,
    /**
     * `posts.imdb_rating` is TEXT in the ledger ("6.9", "8"), not a JSON
     * number. 3941: the sample server also sends `rating` = IMDb-or-TMDb
     * coalesce while `imdb_rating` is IMDb-only, so a TMDb-only title
     * read as unrated. Alternate reads the fallback; when both keys
     * arrive the later `rating` (the coalesce) wins.
     */
    @SerializedName(value = "imdb_rating", alternate = ["rating"])
    val imdbRating: String? = null,
    /** Votes behind [imdbRating]; null = server sent none. Read via [displayRatingOrNull]. */
    @SerializedName("rating_imdb_votes")
    val ratingImdbVotes: Long? = null,
    /** TMDb votes behind the coalesced rating; null = server sent none. */
    @SerializedName("rating_tmdb_votes")
    val ratingTmdbVotes: Long? = null,
    @SerializedName("imdb_id")
    val imdbId: String? = null,
    @SerializedName("tmdb_id")
    val tmdbId: Int? = null,
    /** TEXT; in practice either CSV ("Action, Drama") or a JSON-array string ("[\"A, B\"]"). */
    @JsonAdapter(FlexibleStringDeserializer::class) val genres: String? = null,
    val industry: String? = null,
    /** Origin network/platform (Netflix, Amazon Prime); null = unknown, never guessed. */
    val network: String? = null,
    val country: String? = null,
    /** Audio languages actually carried, joined; never the original alone. */
    val language: String? = null,
    /**
     * Audio languages actually carried, as a list (v2 `languages`,
     * and the v1 row when the server sends it). [language] is the
     * joined twin; readers merge both, so a row carrying only one
     * shape still badges from real tracks. Null = not sent.
     */
    val languages: List<String?>? = null,
    /** Language the work was made in; null = unknown, never guessed. */
    @SerializedName(value = "original_language", alternate = ["original", "originalLanguage"])
    val originalLanguage: String? = null,
    /**
     * This card's own language when one title is filed as separate
     * language posters (Hindi / Tamil / English / Chinese cards,
     * same id). Null on an ordinary single card. The badge names
     * it only when [languages]/[language] actually carry it.
     */
    @SerializedName(value = "card_language", alternate = ["cardLanguage"])
    val cardLanguage: String? = null,
    /**
     * The audio Detail must open with for this card (the language
     * poster the viewer tapped). Null = no forced audio; Detail
     * then follows the viewer's region/explicit preference.
     */
    @SerializedName(value = "open_audio", alternate = ["openAudio", "open_audio_language"])
    val openAudio: String? = null,
    /**
     * Whether at least one print of this work claims subtitles, as the server's own
     * release-label grammar answered it (`viewer._subtitled_posts`). Subtitles are a
     * property of a print, never of the post row, so this is an existence test the ledger
     * makes on our behalf — not a per-release promise. `false` means the work's labels
     * never said so; a row from a server that predates the key decodes to null and simply
     * earns no badge rather than an assumed one.
     */
    val subtitled: Boolean? = null,
    /** English subtitles proven by server label/track grammar; null/false = never claim EN Sub. */
    @SerializedName("english_subtitled")
    val englishSubtitled: Boolean? = null,
    /** Known Hindi dub claim (catalog), badge only; not proven track. */
    @SerializedName("hindi_dubbed")
    val hindiDubbed: Boolean? = null,
    @SerializedName("release_count")
    val releaseCount: Int? = null,
    /** Proven best quality category ("1080p") from manifest bands; null = unproven, never faked. */
    @SerializedName("best_quality")
    val bestQuality: String? = null,
    @SerializedName("source_count")
    val sourceCount: Int? = null,
    /**
     * The server-minted handle for THIS work — the only name the sync account accepts.
     * The live v1 projection sends it on both the list and the detail row (measured
     * 2026-10-28), but a row may still carry none: a database that predates the column, or a
     * `full` payload that omitted it. A null therefore means "this title cannot be named to
     * the account surface", and nothing may invent a stand-in for it. It is modelled (rather
     * than read from a raw map) so [com.raddstream.app.sync] has one typed place to ask.
     */
    @SerializedName("work_ref")
    val workRef: String? = null,
    /**
     * The v2 work id (`cat_works.id`) for a row that came from a v2 list — null on
     * every v1 row. The two id spaces are different numbers for the same title, so
     * this is the ONLY field that may name a v2 work: [id] on a v2 row is the
     * negative sentinel `-workId` (never a v1 post id), and detail navigation
     * branches on this field first. A null here means "this row is a v1 post;
     * open it by [id]".
     */
    val workId: Long? = null,
    /** Server trailer link (YouTube watch/embed URL); null = no trailer, hero keeps backdrop. */
    @SerializedName("trailer_url")
    val trailerUrl: String? = null,
    /**
     * Season-search contract (24 Dec 2026, owner: seasons stay
     * separate, never merged into one title). `"title"` = the family
     * row, `"season"` = one season's own card (same id/poster/title,
     * its own season identity). Null on an old server — every reader
     * must tolerate absence and fall back to the legacy [seasons]
     * text. Read through the helpers in SeasonCards.kt, never raw.
     */
    @SerializedName("result_kind")
    val resultKind: String? = null,
    /** This card's season when [resultKind] is `"season"`; null on a family row / old server. */
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    /** Server words for this season ("Season 2"); null = the app says "Season N" itself. */
    @SerializedName("season_label")
    val seasonLabel: String? = null,
    /** The season Detail must open selected for this card; null = no forced season. */
    @SerializedName("open_season")
    val openSeason: Int? = null,
    /**
     * This season's OWN year (first stored episode air_date year),
     * sent beside [year] on a season card. The family [releaseDate]
     * is season 1's date: Stranger Things S2-S5 carried year
     * 2017/2019/2022/2025 with release_date 2016-07-15, and the
     * date-first [yearLabel] painted 2016 on every season
     * (Limrun APK4684). Null = server sent no season year.
     */
    @SerializedName("season_year")
    val seasonYear: Int? = null,
    /** Episodes in this card's season, when the server counted them; null = unknown, never guessed. */
    @SerializedName("episode_count")
    val episodeCount: Int? = null,
    /** Ready-proven episodes in this season; [episodeCount] is this same ready count on the live wire. */
    @SerializedName("ready_episode_count")
    val readyEpisodeCount: Int? = null,
    /** All episodes the season has, ready or not; null = unknown, never guessed. */
    @SerializedName("total_episode_count")
    val totalEpisodeCount: Int? = null,
    /** How many seasons the family has; null on an old server (legacy [seasons] is the fallback). */
    @SerializedName("seasons_count")
    val seasonsCount: Int? = null,
    /**
     * Every season of the family, so Search can show one card per
     * season even when the server sends only the family row.
     * Nullable raw: Gson leaves a missing key null.
     */
    @SerializedName("season_options")
    val seasonOptions: List<SeasonOption>? = null,
    /** The family these season cards belong to; string or number on the wire, read as text. */
    @SerializedName("family_id")
    @JsonAdapter(FlexibleStringDeserializer::class)
    val familyId: String? = null,
    /**
     * Top-billed cast names for Search/Browse cards ("Millie Bobby
     * Brown, Finn Wolfhard"), when the list wire carries them.
     * Null/absent = unknown; cards paint no cast line rather than
     * inventing names. Detail keeps its own full cast payload.
     */
    @SerializedName(value = "cast_names", alternate = ["castNames"])
    @JsonAdapter(FlexibleStringDeserializer::class)
    val castNames: String? = null,
    /** Admin content door truth: free | premium | premium_episodes.
     * Null on an old server = unknown, never assumed locked. */
    val access: String? = null,
    @SerializedName("is_premium") val isPremiumAccess: Boolean? = null,
    @SerializedName("free_episodes") val freeEpisodesAccess: Int? = null,
) {
    /** Whole title is Premium-only for a free viewer (admin door). */
    val isPremiumTitleAccess: Boolean
        get() = access?.trim()?.lowercase() == "premium"
    /**
     * Display helper so UI never has to know that `year` is numeric
     * on the wire. A season card paints its OWN year: [seasonYear]
     * first, then [year], and [releaseDate] only when it agrees
     * with that year — a disagreeing date on a season card is the
     * family (season 1) date, never this season's truth. Family /
     * movie rows keep the date-first rule (3856).
     */
    val yearLabel: String? get() {
        val season = (openSeason ?: seasonNumber)?.takeIf { it > 0 }
        val isSeason = resultKind?.trim()?.lowercase() == "season" ||
            (resultKind == null && season != null)
        if (!isSeason) {
            return displayYearLabel(year, currentCalendarYear(), releaseDate)
        }
        val ownYear = seasonYear ?: year
        // LaneB 25 Dec: no own year on a later season means the
        // releaseDate is the family (season 1) date — painting it
        // put 2016 on every Stranger Things season. Only season 1
        // may wear the family date; later seasons show no year
        // until the server proves their own.
        val ownDate = releaseDate?.takeIf { date ->
            (ownYear != null && date.trim().startsWith(ownYear.toString())) ||
                (ownYear == null && season == 1)
        }
        return displayYearLabel(ownYear, currentCalendarYear(), ownDate)
    }
    /**
     * True when this card's own release is still in the future
     * ([isFutureRelease]): never hero, never "New releases", and
     * [yearLabel] already hides the year. Ordinary rails keep it —
     * a proven playable copy is still playable; only the
     * "released / featured" claim is refused.
     */
    val isFutureDated: Boolean get() {
        val now = Calendar.getInstance()
        return isFutureRelease(
            year = year,
            seasonYear = seasonYear,
            releaseDate = releaseDate,
            currentYear = now.get(Calendar.YEAR),
            todayMonth = now.get(Calendar.MONTH) + 1,
            todayDay = now.get(Calendar.DAY_OF_MONTH),
        )
    }
    /** The one type word a tile or banner paints — "Anime" for an animated series. */
    val typeLabel: String? get() = WorkTypeLabel.of(contentType, isAnimated)
    val genreList: List<String> get() = WireText.listOf(genres).filter { WireText.isKnownGenre(it) }
    val backdropList: List<String> get() = WireText.listOf(backdropUrls)
    /** The widest artwork this row carries: the first backdrop, else the poster, else none. */
    // Launch fix (13 Dec 2026): a placeholder backdrop ("Unknown", a
    // bare word) is not art — it used to win over a real poster and the
    // hero painted the fallback frame. First usable backdrop, else a
    // usable poster, else none (the branded frame). Usable is HTTP, a
    // bundled seed asset, or our root-relative art handle: the HTTP-only
    // rule rejected every bundled-seed backdrop AND poster, so the
    // first-open hero was a blank teal frame with no title (3472).
    val heroArtUrl: String? get() = backdropList.firstOrNull { isUsableArtUrl(it) }
        ?: posterUrl?.trim()?.takeIf { isUsableArtUrl(it) }
    val displayTitle: String get() = cleanTitle?.takeIf { it.isNotBlank() } ?: title
}

/**
 * 3677 Home: scrape junk glued onto a stored title — "[S02 E03 Added]",
 * "Season 1 Complete Pack", "S01-S02 Complete Pack", "New Episode Added".
 * It is provenance, never the work's name, and it defeated every Home
 * dedupe key (dirty "Ramparts …" vs clean "Ramparts" painted twice).
 * One stripper at the wire-model layer so the tile painter, the
 * Continue Watching merge and the dedupe keys all clean identically;
 * the server twin is `title_clean.clean_display_title`. Remainder
 * guard: a title that IS the junk keeps it — blank is never painted.
 * Pure string work.
 */
internal fun stripScrapeTitleJunk(title: String): String {
    var current = title.trim()
    if (current.isEmpty()) return current
    // Bracketed junk anywhere: "[S02 E03 Added]", "(Complete Season Pack)".
    // A bracket group with no junk word ("[REC]") is part of the title.
    val bracketJunk = Regex(
        """[\[(][^\])]*(?:\b(?:added|pack)\b|season\s+\d|s\d{1,2}\s*e\d)[^\])]*[\])]""",
        RegexOption.IGNORE_CASE,
    )
    repeat(3) {
        val match = bracketJunk.find(current) ?: return@repeat
        val remainder = (current.substring(0, match.range.first) +
            current.substring(match.range.last + 1))
            .replace(Regex("\\s+"), " ").trim(' ', '-', '–', '—', '|', '·', ':')
        if (remainder.isNotBlank()) current = remainder
    }
    val trailingJunk = Regex(
        """\s+(?:(?:new\s+)?episodes?\s+added""" +
            """|s\d{1,2}\s*e\d{1,3}(?:\s*[-–—]\s*e?\d{1,3})?(?:\s+added)?""" +
            """|season\s+\d{1,2}(?:\s*[-–—]\s*\d{1,2})?\s+episode\s+\d{1,3}(?:\s+added)?""" +
            """|(?:ep|episode)\s*\.?\s*\d{1,3}\s+added""" +
            """|(?:complete\s+)?season(?:\s+\d{1,2}(?:\s*[-–—]\s*\d{1,2})?)?\s+(?:(?:complete|zip)\s+)?pack""" +
            """|s\d{1,2}(?:\s*[-–—]\s*s?\d{1,2})?\s+(?:(?:complete|zip)\s+)?pack""" +
            """|complete\s+pack|all\s+episodes(?:\s+added)?|season\s+\d{1,2}\s+complete)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    repeat(4) {
        val match = trailingJunk.find(current) ?: return current
        val remainder = current.substring(0, match.range.first).trim()
        if (remainder.isBlank()) return current
        current = remainder
    }
    return current
}

/** Art a tile/hero may paint: HTTP, bundled seed asset, or our art handle. */
internal fun isUsableArtUrl(raw: String?): Boolean {
    val value = raw?.trim().orEmpty()
    return WireText.isHttpUrl(value) ||
        value.startsWith("file:///android_asset/bundled_posters/") ||
        value.startsWith("/api/v1/art")
}

/**
 * One season of a family row's `season_options` (season-search
 * contract, 24 Dec 2026). Every field is optional on the wire: a
 * season the server could not count still gets its card, it just
 * paints no episode count / year rather than a guessed one.
 */
data class SeasonOption(
    @SerializedName(value = "season_number", alternate = ["season"])
    val seasonNumber: Int? = null,
    @SerializedName(value = "label", alternate = ["season_label"])
    val label: String? = null,
    @SerializedName(value = "episode_count", alternate = ["episodes"])
    val episodeCount: Int? = null,
    @SerializedName("ready_episode_count")
    val readyEpisodeCount: Int? = null,
    @SerializedName("total_episode_count")
    val totalEpisodeCount: Int? = null,
    val year: Int? = null,
    /** Season's own first air date (ISO); null = server proved none, never the family date. */
    @SerializedName(value = "air_date", alternate = ["release_date", "season_air_date"])
    val airDate: String? = null,
    /** Season's own art (first episode still today); null = family poster fallback. */
    @SerializedName(value = "poster_url", alternate = ["artwork_url", "season_poster_url"])
    val posterUrl: String? = null,
    @SerializedName("open_season")
    val openSeason: Int? = null,
)

/** Response of GET /api/v1/posts/{id}. Unknown id or an adult-flagged id → 404 + `success:false`. */
data class PostDetailResponse(
    val success: Boolean = false,
    val data: PostDetail? = null,
    val error: String? = null,
)

/**
 * Response of GET /api/v1/person — one cast member's TMDb photo + bio.
 * TMDb is the fallback for a photo and a bio only; site metadata stays
 * primary. A name TMDb knows nobody by answers 404 (the repository maps
 * it to null), never a wrong photo. [Person.name] is TMDb's canonical
 * name — the app searches works by that, not by the raw scraped string
 * (a short query is noisy: `q=Dina` matches 601 works).
 */
data class PersonResponse(
    val success: Boolean = false,
    val data: Person? = null,
    val error: String? = null,
)

/** One person from TMDb, as `/api/v1/person` returns them. */
data class Person(
    @SerializedName("tmdb_person_id")
    val tmdbPersonId: Int? = null,
    /** Catalog person id (sample/new DB); null on the TMDb-only server. */
    val id: Int? = null,
    val name: String = "",
    /** `https://image.tmdb.org/t/p/w185/…`, or null when TMDb holds no profile photo. */
    @SerializedName("photo_url")
    val photoUrl: String? = null,
    val biography: String = "",
    /** ISO date ("1965-11-02") or null. */
    val birthday: String? = null,
    @SerializedName("place_of_birth")
    val placeOfBirth: String? = null,
    val deathday: String? = null,
    @SerializedName("known_for_department")
    val knownForDepartment: String? = null,
    @SerializedName("known_for")
    val knownFor: List<PersonKnownFor> = emptyList(),
    /**
     * 3902: every catalog work this person is credited on (sample/new
     * DB person endpoint), current title included, with role/year/
     * poster/type. Empty on a server that only knows TMDb bio — the
     * Actor screen then falls back to the posts search by name.
     * Nullable raw: Gson leaves a missing key null.
     */
    val works: List<PersonWork>? = null,
    /** Real co-credits on proven works; empty on an older server. */
    @SerializedName("related_people")
    val relatedPeople: List<RelatedPerson>? = null,
) {
    val catalogWorks: List<PersonWork> get() = works.orEmpty()
    val related: List<RelatedPerson> get() = relatedPeople.orEmpty()
}

/** One related celebrity: shared proven works are the proof. */
data class RelatedPerson(
    val id: Int = 0,
    val name: String = "",
    @SerializedName("photo_url") val photoUrl: String? = null,
    val role: String? = null,
    @SerializedName("shared_works") val sharedWorks: Int = 0,
)

/** One catalog credit on [Person.works]. */
data class PersonWork(
    @SerializedName(value = "title_id", alternate = ["id"])
    val titleId: Int = 0,
    val title: String = "",
    val year: Int? = null,
    @SerializedName("poster_url")
    val posterUrl: String? = null,
    /** "actor" | "director" | … as the catalog stored it. */
    val role: String? = null,
    /** Character name for an acting credit, when stored. */
    val character: String? = null,
    /** "movie" | "series" | "anime". */
    @SerializedName(value = "type", alternate = ["content_type"])
    val type: String? = null,
    @SerializedName("work_ref")
    val workRef: String? = null,
    /** Server rating (IMDb-or-TMDb coalesce); null when unrated. */
    val rating: Double? = null,
    /**
     * Lane 9 (23 Dec 2026): the proven-only proof the person endpoint
     * already sends on every work (`quality_truth`/`best_quality_proven`,
     * measured live). The app used to drop both, so an unproven work
     * painted on the Actor grid exactly like a proven one and the tile
     * lost its quality badge. Null on a pre-proof server.
     */
    @SerializedName("best_quality_proven")
    val bestQualityProven: String? = null,
    @SerializedName("quality_truth")
    val qualityTruth: String? = null,
) {
    /** True unless the server explicitly marked this work unproven. */
    val isProvenWork: Boolean
        get() = qualityTruth == null || qualityTruth.equals("proven", ignoreCase = true)
}

/** One credited person on a detail (cast/director), sample/new DB wire. */
data class DetailPerson(
    val name: String = "",
    @SerializedName("photo_url")
    val photoUrl: String? = null,
    val character: String? = null,
)

/** One `known_for` credit: TMDb's most popular titles for the person. */
data class PersonKnownFor(
    val title: String = "",
    @SerializedName("media_type")
    val mediaType: String = "",
    val year: Int? = null,
)

/** POST /api/v2/enrich — ask the server to fill just this one title, live. Exactly one id. */
data class LiveFillRequest(
    @SerializedName("work_id") val workId: Long? = null,
    @SerializedName("post_id") val postId: Int? = null,
)

/**
 * The enrich answer. `filled` carries the work-level value for every
 * fillable field that has one after the attempt — newly filled or already
 * stored on a sibling post — keyed by the server's field names
 * (`rating`, `genres`, `synopsis`, `cast`, `director`, `poster`,
 * `backdrop`, `year`, `imdb_id`, `tmdb_id`). `poster` is already shaped
 * like the detail's own art (a public CDN URL, or one of our own
 * `/api/v1/art` handles); `backdrop` is the same JSON-array string the
 * detail carries. `ambiguous` is not modelled: the app never shows it
 * (Gson ignores the unknown key, and the test below proves it).
 */
data class LiveFillResponse(
    val ok: Boolean = false,
    val status: String? = null,
    val filled: Map<String, String> = emptyMap(),
    val sources: Map<String, String> = emptyMap(),
    @SerializedName("fields_filled") val fieldsFilled: Int = 0,
)

/** The raw `posts` row as the public may see it, plus its `releases`. */
data class PostDetail(
    val id: Int,
    val title: String,
    @SerializedName("clean_title")
    val cleanTitle: String? = null,
    /**
     * The server's own display title — see [Post.displayTitleWire].
     * The detail screen prefers it (then [cleanTitle], then [title]),
     * with [UserWords.detailTitle] stripping any suffix the server left.
     */
    @SerializedName("display_title")
    val displayTitleWire: String? = null,
    val year: Int? = null,
    /** ISO release/first-air date when the server proved one; null = year only. */
    @SerializedName("release_date")
    val releaseDate: String? = null,
    /** Minutes, from the work row the server matched this post to — null when it has none. */
    @SerializedName("runtime_minutes")
    val runtimeMinutes: Int? = null,
    @SerializedName("content_type")
    val contentType: String? = null,
    val seasons: String? = null,
    @SerializedName("quality_max") val qualityMax: String? = null,
    @SerializedName("quality_max_truth") val qualityMaxTruth: String? = null,
    @SerializedName("poster_url")
    val posterUrl: String? = null,
    /** TEXT holding a JSON array of URL strings (no width/kind metadata — API_V2.md §14). */
    @SerializedName("backdrop_urls")
    val backdropUrls: String? = null,
    // 3941 rating fallback: same alternate as Post — `rating` carries
    // the IMDb-or-TMDb coalesce on the sample server.
    @SerializedName(value = "imdb_rating", alternate = ["rating"])
    val imdbRating: String? = null,
    /** Votes behind [imdbRating]; null = server sent none. Read via [displayRatingOrNull]. */
    @SerializedName("rating_imdb_votes")
    val ratingImdbVotes: Long? = null,
    /** TMDb votes behind the coalesced rating; null = server sent none. */
    @SerializedName("rating_tmdb_votes")
    val ratingTmdbVotes: Long? = null,
    @SerializedName("imdb_id")
    val imdbId: String? = null,
    @SerializedName("tmdb_id")
    val tmdbId: Int? = null,
    @JsonAdapter(FlexibleStringDeserializer::class) val genres: String? = null,
    val synopsis: String? = null,
    /**
     * `posts.cast_names` — the scraped cast list as one raw string
     * ("Shah Rukh Khan, Kajol"), or null when the catalog has none for this
     * title. Read it with [parseCastNames], never raw: scrapers join names
     * with commas or with spaces, and some rows carry a synopsis fragment
     * instead of names. Null means "no cast data", never "no cast" — the
     * detail screen shows no cast section at all.
     */
    @SerializedName("cast_names")
    @JsonAdapter(FlexibleStringDeserializer::class) val castNames: String? = null,
    /**
     * 3902: credited cast with photo + character (sample/new DB).
     * New keys, never the legacy `cast` key whose shape drifts
     * (string on some servers, objects on others — a typed field on
     * it would crash Gson). Null/absent = fall back to [castNames].
     */
    @SerializedName("cast_people")
    val castPeople: List<DetailPerson>? = null,
    /** 3902: credited directors, same wire as [castPeople]. */
    @SerializedName("director_people")
    val directorPeople: List<DetailPerson>? = null,
    /** `posts.is_animated` INTEGER 0/1 — metadata, not a restricted flag. */
    @SerializedName("is_animated")
    val isAnimated: Boolean? = null,
    val industry: String? = null,
    val country: String? = null,
    val language: String? = null,
    /** Audio languages carried, list twin of [language]; null = not sent. */
    val languages: List<String?>? = null,
    @SerializedName(value = "original_language", alternate = ["original", "originalLanguage"])
    val originalLanguage: String? = null,
    /** Known Hindi dub claim (catalog), badge only; not proven track. */
    @SerializedName("hindi_dubbed")
    val hindiDubbed: Boolean? = null,
    /** This card's language (separate language posters); see Post.cardLanguage. */
    @SerializedName(value = "card_language", alternate = ["cardLanguage"])
    val cardLanguage: String? = null,
    /** Audio Detail opens with for this card; see Post.openAudio. */
    @SerializedName(value = "open_audio", alternate = ["openAudio", "open_audio_language"])
    val openAudio: String? = null,
    val subtitled: Boolean? = null,
    @SerializedName("english_subtitled")
    val englishSubtitled: Boolean? = null,
    val releases: List<ReleaseDetail> = emptyList(),
    /**
     * Detail review (Nov 2026, P1): the server caps the detail at 1,000
     * releases (`viewer.py`: `release_total` / `releases_truncated` on
     * the post dict) — the rendered list is not the work's whole release
     * set. Nullable because Gson does not run Kotlin default initialisers
     * for a missing key; [totalReleases] / [isTruncated] are the only
     * forms callers should read.
     */
    @SerializedName("release_total")
    val releaseTotal: Int? = null,
    @SerializedName("releases_truncated")
    val releasesTruncated: Boolean? = null,
    /**
     * The server's collapsed quality ladder, one group per season/episode scope
     * (see [OptionGroup]). The quality switch and the download card read THIS, not
     * the raw `releases[].sources[]`, so one rung means one row to the viewer.
     */
    @SerializedName("option_groups")
    val optionGroups: List<OptionGroup> = emptyList(),
    /** Same handle as [Post.workRef], null until the server sends one. See [Post.workRef]. */
    @SerializedName("work_ref")
    val workRef: String? = null,
    /**
     * Season posters and episode stills the server has mapped for this work. Empty when
     * the catalog has not run the TMDB artwork backfill; [ReleaseLayoutBuilder] then keeps
     * its honest fallback of spreading the work's own wide art. Never the root poster
     * copied once per season — the backfill refuses to write a season it has no poster for.
     *
     * The raw list is nullable because Gson does not run Kotlin default initialisers for a
     * missing key; [seasonArtwork] is the only form callers should read.
     */
    @SerializedName("season_artwork")
    val seasonArtworkRows: List<SeasonArtwork>? = null,
    /**
     * B2 (Nov 2026): the v2 `episode_guide`, one totals-only row per
     * season. The raw list is nullable because Gson does not run Kotlin
     * default initialisers for a missing key (the v1 detail never sends
     * it); [episodeGuide] is the only form callers should read.
     */
    @SerializedName("episode_guide")
    val episodeGuideRows: List<EpisodeGuideEntry>? = null,
    /** Per-title trailer link (YouTube/Vimeo); null = no trailer for
     *  this title, Detail hero keeps backdrop/poster. Panel global
     *  detail{} switches decide whether it may render. */
    @SerializedName("trailer_url")
    val trailerUrl: String? = null,
    // APK4740: season truth on Detail. The server sends
    // season_options (own year/air_date per season) on v1+v2
    // detail; dropping it painted season 1's date on Season 2.
    @SerializedName("season_options")
    val seasonOptions: List<SeasonOption>? = null,
    @SerializedName("season_year")
    val seasonYear: Int? = null,
    @SerializedName("result_kind")
    val resultKind: String? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    @SerializedName("open_season")
    val openSeason: Int? = null,
    /** Admin content door truth: free | premium | premium_episodes. */
    val access: String? = null,
    @SerializedName("is_premium") val isPremiumAccess: Boolean? = null,
    @SerializedName("free_episodes") val freeEpisodesAccess: Int? = null,
) {
    val isPremiumTitleAccess: Boolean
        get() = access?.trim()?.lowercase() == "premium"
    val yearLabel: String? get() = displayYearLabel(year, currentCalendarYear(), releaseDate)
    /** Same rule as [Post.typeLabel], so the detail header cannot disagree with its tile. */
    val typeLabel: String? get() = WorkTypeLabel.of(contentType, isAnimated)
    val genreList: List<String> get() = WireText.listOf(genres).filter { WireText.isKnownGenre(it) }
    val backdropList: List<String> get() = WireText.listOf(backdropUrls)
    val seasonArtwork: List<SeasonArtwork> get() = seasonArtworkRows.orEmpty()
    /** The per-season totals — empty when the server sent no guide (v1 detail, or an old v2). */
    val episodeGuide: List<EpisodeGuideEntry> get() = episodeGuideRows.orEmpty()
    /** True when the server cut this detail's release list at its cap. */
    val isTruncated: Boolean get() = releasesTruncated == true
    /** The work's true release count — the capped list's size when untruncated. */
    val totalReleases: Int get() = releaseTotal ?: releases.size
    val displayTitle: String get() = cleanTitle?.takeIf { it.isNotBlank() } ?: title

    /**
     * Live fill (detail open): true when a field the detail screen shows
     * is still blank, so the ViewModel may ask the server to fill just
     * this title in the background. A missing backdrop counts — the
     * server can fill one from TMDb when the title has it.
     */
    fun hasMissingDisplayFields(): Boolean =
        imdbRating.isNullOrBlank() || synopsis.isNullOrBlank() ||
            posterUrl.isNullOrBlank() || backdropUrls.isNullOrBlank() ||
            (castNames.isNullOrBlank() && castPeople.isNullOrEmpty()) ||
            genres.isNullOrBlank() ||
            year == null

    /**
     * Live fill (detail open): patch this detail's blanks from the
     * server's one-title fill answer, in place. Only blanks are filled —
     * a value already on screen is never overwritten by a fill. The
     * director the server may have filled has no field on this screen,
     * so it is ignored here (it still lands in the DB for the next
     * projection run). The keys are the server's field names
     * (`rating`, `cast`, `poster`, `backdrop`, …), not the wire's.
     * Pure: the same input always answers the same copy.
     */
    fun withLiveFill(filled: Map<String, String>): PostDetail {
        fun take(key: String, current: String?): String? {
            val value = filled[key]?.takeIf { it.isNotBlank() } ?: return current
            return if (current.isNullOrBlank()) value else current
        }
        return copy(
            imdbRating = take("rating", imdbRating),
            genres = take("genres", genres),
            synopsis = take("synopsis", synopsis),
            castNames = take("cast", castNames),
            posterUrl = take("poster", posterUrl),
            backdropUrls = take("backdrop", backdropUrls),
            year = year ?: filled["year"]?.toIntOrNull(),
            imdbId = take("imdb_id", imdbId),
            tmdbId = tmdbId ?: filled["tmdb_id"]?.toIntOrNull(),
        )
    }
}

/**
 * One row of `season_artwork` from `GET /api/v1/posts/{id}`.
 *
 * `kind` is `season_poster` (with `episode` 0) or `episode_still`. `season` uses the
 * server's TMDB numbering, which is also the numbering [ReleaseDetail.seasonNumber]
 * reads, so a poster is attached to the season the viewer is looking at.
 */
data class SeasonArtwork(
    val kind: String? = null,
    val season: Int = 0,
    val episode: Int = 0,
    val url: String? = null,
)

/**
 * One row of the v2 `episode_guide` (see [PostDetail.episodeGuide]): a
 * season's totals only — its number and its episode total from the
 * server's `cat_episodes`, never an enumeration. Built in Kotlin by
 * `WireWorkDetailResponse.toPostDetail`, never deserialised from JSON
 * directly, so its fields are plain non-null defaults.
 */
data class EpisodeGuideEntry(
    val season: Int = 0,
    @SerializedName("episode_count") val episodeCount: Int = 0,
    @SerializedName("enumerated_episode_count") val enumeratedEpisodeCount: Int = 0,
    @SerializedName("pack_only") val packOnly: Boolean = false,
    // Team A APK4480: v1 detail guide is per-episode rows, not
    // totals. These fields name the exact unit + successor the
    // server proved; without them Next guessed from option_groups
    // (S1E1 only live) and painted "No next episode" on Stranger.
    val episode: Int = 0,
    @SerializedName("episode_id") val episodeId: Int? = null,
    @SerializedName("unit_id") val unitId: Int? = null,
    val title: String? = null,
    @SerializedName("still_url") val stillUrl: String? = null,
    @SerializedName("runtime_minutes") val runtimeMinutes: Int? = null,
    @SerializedName("quality_options") val qualityOptions: List<String>? = null,
    // APK4634 subtitle truth: the primary copy this guide row plays,
    // in languages + truth only (slim). Option groups cap at the
    // first 4 units, so a guide-only episode (Stranger S3E1) had no
    // track truth on Detail while Play knew proven-none. Empty list
    // + unknown truth = unknown, never none.
    @SerializedName("audio_languages") val audioLanguages: List<String>? = null,
    @SerializedName("subtitle_languages") val subtitleLanguages: List<String>? = null,
    @SerializedName("audio_truth") val audioTruth: String? = null,
    @SerializedName("subtitle_truth") val subtitleTruth: String? = null,
    @SerializedName("next_available") val nextAvailable: EpisodeGuideNext? = null,
    // APK4740: this episode's own air date (season year truth).
    @SerializedName("air_date") val airDate: String? = null,
    // Team2: episode overview was DB/API 100% but app DTO had no
    // field, so 0% shown. Real server text only, never invented.
    val overview: String? = null,
)

/** Server-proved successor of one guide row (season/episode/unit). */
data class EpisodeGuideNext(
    val season: Int = 0,
    val episode: Int = 0,
    @SerializedName("unit_id") val unitId: Int? = null,
    @SerializedName("episode_id") val episodeId: Int? = null,
)

/**
 * One `releases` row, exactly as the public view projects it:
 * `id, post_id, release_title, season, episode, quality, codec, size, languages`
 * + the joined, already-projected `sources` (see [SourceDetail]).
 *
 * PHANTOM FIELDS REMOVED (they mapped keys the API never returns, so they were
 * permanently null and silently killed season/episode grouping — App/AGENTS.md §6):
 *   `season_number`, `episode_number`, `episode_title`, `resolution`, `audio`.
 * The first two and `resolution`/`audio` are now DERIVATIONS of columns that do exist
 * (`season`, `episode`, `quality`+`release_title`, `languages`); `episode_title` has no
 * server counterpart at all, so it is gone and [releaseTitle] is the honest label.
 *
 * PROVENANCE FIELDS ARE ABSENT ON PURPOSE: `source_site`, `origin_url`, `intermediate_url`
 * and `created_at` are not in the served view any more, so no UI can render them by
 * accident and no test can pin them back into existence.
 */
data class ReleaseDetail(
    val id: Int,
    @SerializedName("post_id")
    val postId: Int? = null,
    @SerializedName("release_title")
    val releaseTitle: String? = null,
    /** Free TEXT: "S01", "1", "Batch", null — see [seasonNumber]. */
    val season: String? = null,
    /** Free TEXT: "E01", "1", null — see [episodeNumber]. */
    val episode: String? = null,
    /** Free TEXT quality rung label ("1080p", "HDTS", "720p WEB-DL"). */
    val quality: String? = null,
    val codec: String? = null,
    /** Free TEXT size label ("2.4GB"); [sizeBytes] parses it. */
    val size: String? = null,
    /** Audio languages of the print (TEXT, e.g. "English" or "Hindi|Tamil"). */
    val languages: String? = null,
    /** Adaptive rungs inside this print (1080p print, 720/480 inside). */
    @SerializedName("quality_options")
    val qualityOptions: List<String?>? = null,
    val sources: List<SourceDetail> = emptyList(),
) {
    /**
     * The print descriptor (coverage, season, episode range, score) — the honest v1 view.
     *
     * NOT cached on purpose: Gson instantiates these models via `Unsafe` when there is no
     * no-arg constructor, and a `by lazy` delegate would then be null at first access.
     * Callers that need several fields should read this ONCE and reuse the descriptor —
     * the derived getters below each parse the label again, which is fine for one release
     * and wasteful in a list (see docs/HANDOFF_appnet.md for the UI-side adoption).
     */
    val printDescriptor: PrintDescriptor get() = ReleaseLabelParsing.describe(this)

    /** Parsed from [season] then the label. null = the server never said which season. */
    val seasonNumber: Int? get() = ReleaseLabelParsing.seasonOf(printDescriptor)

    /**
     * Parsed from [episode] then the label. null for a pack/whole-season file — which is the
     * truth, not missing data: see [printDescriptor]'s `coverageType`.
     */
    val episodeNumber: Int? get() = ReleaseLabelParsing.episodeOf(printDescriptor)

    /**
     * The print axis, as the server would name it: the resolution rung found in
     * `quality` + `release_title` ("1080p"), or null when the label names none.
     * Re-points the old phantom `resolution` key.
     */
    val resolution: String? get() = ReleaseLabelParsing.resolutionOf(printDescriptor)

    /** Re-points the old phantom `audio` key: v1's audio languages live in `languages`. */
    val audio: String? get() = languages

    /** Parsed from the `size` column, else from the label. null = no byte figure anywhere. */
    val sizeBytes: Long? get() = ReleaseLabelParsing.sizeBytesOf(printDescriptor)

    /**
     * Links of this print, best-first. When the server publishes `rank_score` on a link that
     * is used as-is; otherwise [LinkClassification.rankOf] derives the same score from our own
     * classification (`kind`/`playability`/`tier`/`state`) — never from a hoster name, which
     * is no longer on the wire.
     */
    val rankedSources: List<SourceDetail>
        get() = sources.sortedWith(
            compareByDescending<SourceDetail> { LinkClassification.rankOf(it) }
                .thenByDescending { if (it.status == "active") 1 else 0 }
                .thenBy { it.streamId },
        )
}

/**
 * One link of one print, as the public may see it — the served `link_view`.
 *
 * There is deliberately NO hoster name, NO service slug, NO source/origin/final URL and no
 * raw ledger `id` in this shape: the server projects them away before the response leaves it
 * (`Fast_Fetch/redact.py` `VIEWS["link"]`), and what it publishes instead is
 *  - [streamId] — an opaque signed handle, the only key the client has for the link, and
 *  - [playUrl] — OUR OWN `/api/v1/stream?id=<handle>` redirector, which answers a 302 to the
 *    bytes when it can and never tells anyone who hosts them.
 * Everything else here describes OUR behaviour (kind, playability, ephemerality, resumability,
 * measured http status, size, mime), which is exactly what a player needs and nothing of what
 * a provenance surface could show.
 *
 * [kind] is the server's own vocabulary — `direct | resolve | download | external` — where
 * `external` means "only a page outside this app can present it". The client maps that to an
 * honest download-only offer labelled "Not playable here"; it never opens one.
 */
data class SourceDetail(
    @SerializedName("stream_id")
    val streamId: String = "",
    @SerializedName("play_url")
    val playUrl: String? = null,
    @SerializedName("link_id")
    val linkId: Int? = null,
    @SerializedName("release_id")
    val releaseId: Int? = null,
    /** Ours: "Fast direct" when the link resumes, else "Standard". Never a hoster name. */
    val label: String? = null,
    /** Ours: `direct | resolve | download | external`. */
    val kind: String? = null,
    /** Ours: `stream | download | both | resolve_required | none` (the served classification). */
    val playability: String? = null,
    /** Ours: `hls | progressive | dash | html | unknown`. */
    val protocol: String? = null,
    /** Ours: `container` of the file we would hand over, when measured. */
    val container: String? = null,
    /** Server-written scrape status: `active | dead | expired`. */
    val status: String? = null,
    val state: String? = null,
    val playable: Boolean? = null,
    val downloadable: Boolean? = null,
    /** INTEGER 0/1 here (a JSON number) but a real boolean on /api/v1/stream — [LenientBooleanAdapter] accepts both. */
    @SerializedName("is_temporary")
    val isTemporary: Boolean? = null,
    @SerializedName("is_resumable")
    val isResumable: Boolean? = null,
    val resumable: Boolean? = null,
    val ephemeral: Boolean? = null,
    @SerializedName("http_status")
    val httpStatus: Int? = null,
    @SerializedName("file_size_bytes")
    val fileSizeBytes: Long? = null,
    @SerializedName("size_bytes")
    val sizeBytes: Long? = null,
    @SerializedName("copy_size_bytes") val copySizeBytes: Long? = null,
    @SerializedName("size_truth") val sizeTruth: String? = null,
    @SerializedName("size_is_per_band") val sizeIsPerBand: Boolean? = null,
    @SerializedName("size_scope") val sizeScope: String? = null,
    @SerializedName("mime_type")
    val mimeType: String? = null,
    @SerializedName("rank_score")
    val rankScore: Int? = null,
    @SerializedName("tier")
    val tier: Int? = null,
    @SerializedName("latency_ms")
    val latencyMs: Int? = null,
    @SerializedName("speed_mbps")
    val speedMbps: Double? = null,
    @SerializedName("last_evidence_at")
    val lastEvidenceAt: String? = null,
    @SerializedName("expires_at")
    val expiresAt: Double? = null,
) {
    /**
     * The only URL the player may be handed: OUR OWN redirector. A link with no `play_url`
     * has nothing to play — the raw upstream address is not on this model any more, so there
     * is nothing else it could fall back to.
     */
    val bestUrl: String?
        get() = playUrl?.trim()?.takeIf { WireText.isHttpUrl(it) }

    /** What this link *is* and what a client can do with it (link axis, [LinkKind]). */
    val classification: LinkAssessment
        get() = LinkClassification.classify(this)

    val isEphemeral: Boolean get() = isTemporary == true || ephemeral == true
    val isResumableLink: Boolean get() = isResumable == true || resumable == true
    val isDead: Boolean get() = status == "dead" || status == "expired" || state == "dead"
}

/**
 * GET /api/v1/stream?id=<handle>&redirect=0 → the public answer of our own redirector.
 *
 * The public view of this endpoint carries NO url at all: `redirect=1` answers a bare 302 and
 * the player follows it, so a client that wants bytes never needs to read a body, and a client
 * that reads the body gets only OUR classification. Addressing a playback is therefore
 * structural: [streamHandle] + our base URL, never a served media address.
 *
 * `redirect=0` keys (verified against the served view): `success, stream_id, kind, mime_type,
 * file_size_bytes, resumable, expires_in`, `failover, resolved_stream_id, resolved_quality`
 * when the descriptor's file is a substitution for the pressed copy, and `error` on the
 * failure paths.
 */
data class StreamResponse(
    val success: Boolean = false,
    @SerializedName("stream_id")
    val streamHandle: String? = null,
    /** Ours: `direct | resolve | download | external`. */
    val kind: String? = null,
    @SerializedName("mime_type")
    val mimeType: String? = null,
    @SerializedName("file_size_bytes")
    val fileSizeBytes: Long? = null,
    val resumable: Boolean? = null,
    /** Seconds our handle stays valid; null = durable. */
    @SerializedName("expires_in")
    val expiresIn: Long? = null,
    /** Client-side decrypt scheme: "aes-ctr" when this copy's bytes are ciphertext
     * the app must decrypt on-device. Null/absent = plain bytes. The value names
     * the scheme, never the hoster. */
    val decrypt: String? = null,
    /**
     * G1 (9 Dec 2026): the per-URL request headers the server served for
     * this link (`Referer`, `Origin`, `Cookie`, …) — the downloaders send
     * them verbatim with the file request. Absent on every response the
     * server has sent so far, so an empty map keeps the old behaviour
     * exactly; present, it is what unblocks a header-gated host.
     */
    @SerializedName("http_headers")
    val headers: Map<String, String> = emptyMap(),
    /** Opaque node id for the decrypting proxy to mint the ciphertext URL. */
    @SerializedName("decrypt_node_id")
    val decryptNodeId: String? = null,
    /** The link key, memory-only: never logged, never persisted, never banked. */
    @SerializedName("decrypt_key")
    val decryptKey: String? = null,
    val cached: Boolean? = null,
    val refreshed: Boolean? = null,
    val error: String? = null,
    /**
     * Failover identity (stream-slowness fix, 3 Dec 2026): present only when the
     * descriptor's file is a substitution for the pressed copy. [resolvedStreamId]
     * is the opaque handle of the row that actually served — a different file than
     * the one the viewer picked — and [resolvedQuality] names its quality. Absent
     * when the pressed copy served: the descriptor already names it via
     * `stream_id` + `file_size_bytes`.
     */
    val failover: Boolean? = null,
    @SerializedName("resolved_stream_id")
    val resolvedStreamId: String? = null,
    @SerializedName("resolved_quality")
    val resolvedQuality: String? = null,
) {
    /**
     * The answer is usable when the redirector handed back a handle of ours. There is no URL
     * on this payload to check: the address a client plays is the one it already has,
     * `play_url`, and the 302 behind it either yields bytes or it does not.
     */
    val streamId: String? get() = streamHandle?.takeIf { it.isNotBlank() }?.let { if (success) it else null }

    /** True when the answer is "looked successful but produced nothing usable". */
    val isFalseSuccess: Boolean get() = success && streamId == null

    /**
     * 7 Dec 2026 (flaky failed-load retry, Defect C): whether this
     * descriptor may stand despite naming a failover substitution. No
     * substitution named — or the named handle is the asked handle — is
     * not a substitution at all. A substitution to the SAME quality as
     * the picked band is the picked file under a fresh handle (the
     * server mints resolved handles per resolve and names the
     * substituted file's quality in [resolvedQuality]), so it stands.
     * A substitution to another quality, an unnamed one, or one with
     * no picked band to compare against keeps the old refusal — the
     * 3 Dec 25.59 GB 1080p-for-720p case stays refused.
     */
    fun substitutionAcceptableFor(askedHandle: String, band: String?): Boolean {
        val resolved = resolvedStreamId ?: return true
        if (resolved == askedHandle) return true
        if (band.isNullOrBlank()) return false
        // Exact-band rule (14 Dec 2026, 720p pick downloaded 4K): the
        // server names the substituted quality in its own spelling
        // ("2160p", "4K Ultra HD", "720p WEB-DL"), so compare measured
        // heights, never raw strings — a 2160 substitution for a 720
        // pick is refused however it is spelled, and a same-height
        // substitution stands however it is spelled. An unnamed or
        // unmeasurable quality is refused: unknown is not exact.
        // Category rule (29 Dec 2026): labels are categories, not
        // exact heights. A 540p file is the 480p category the user
        // picked, a 692p file is 720p; exact-height equality refused
        // both and the download failed at 0% after prepare 200.
        // Same category stands, any other category (never a step
        // up) refuses, unknown refuses.
        val wanted = QualityCategory.labelOf(band)
            ?: qualityHeightOf(band).takeIf { it > 0 }
                ?.let { QualityCategory.labelForHeight(it) }
        val got = QualityCategory.labelOf(resolvedQuality)
            ?: qualityHeightOf(resolvedQuality).takeIf { it > 0 }
                ?.let { QualityCategory.labelForHeight(it) }
        return wanted != null && got == wanted
    }

    /** Expiry of the handle in epoch millis, or null when the link is durable. */
    fun expiresAtEpochMillis(nowEpochMillis: Long): Long? =
        if (expiresIn == null) null else nowEpochMillis + expiresIn * 1000L
}

/**
 * The pixel height a quality word names, in any spelling the server
 * uses ("2160p", "4K Ultra HD", "720p WEB-DL", "HD", "SD"), or 0 when
 * it names none. Highest marker wins: "720p/1080p" is a pack naming
 * both, and the file served is the bigger one — exactness must judge
 * the bigger claim, never the smaller.
 */
internal fun qualityHeightOf(quality: String?): Int {
    val text = quality?.trim()?.lowercase().orEmpty()
    if (text.isEmpty()) return 0
    return when {
        "2160" in text || "4k" in text || "uhd" in text || "ultra hd" in text -> 2160
        "1440" in text || "2k" in text -> 1440
        "1080" in text || "full hd" in text || "fhd" in text -> 1080
        "720" in text -> 720
        "480" in text -> 480
        "360" in text -> 360
        text == "hd" -> 720
        text == "sd" -> 480
        // Any other exact tier (540p, 692p, 240p, 144p...) names
        // its own height; highest marker wins for packs.
        else -> Regex("""(\d{3,4})p""").findAll(text)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it in 100..4320 }
            .maxOrNull() ?: 0
    }
}

/** GET /api/v1/stats — snake_case exactly as viewer.py:2165-2172 emits them. */
data class StatsResponse(
    val posts: Int = 0,
    val releases: Int = 0,
    val sources: Int = 0,
    @SerializedName("active_sources")
    val activeSources: Int? = null,
    @SerializedName("resumable_sources")
    val resumableSources: Int? = null,
    @SerializedName("temporary_sources")
    val temporarySources: Int? = null,
)
