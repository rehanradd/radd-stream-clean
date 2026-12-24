package com.raddstream.app.network.models

import com.google.gson.annotations.SerializedName

/**
 * GET /api/v2/suggest — cheap type-ahead over the works ledger.
 *
 * `id` is a WORK id (cat_works), not a post id: tapping a suggestion runs a
 * search for that title, it never opens a detail page, because there is no
 * post to open from here. The server matches normalised title prefixes
 * only, and the app shows at most five.
 */
data class SuggestItem(
    val id: Int = 0,
    val title: String = "",
    val year: Int? = null,
    @SerializedName("work_type")
    val workType: String? = null,
    @SerializedName("poster_url")
    val posterUrl: String? = null,
    @SerializedName("quality_max")
    val qualityMax: String? = null,
    // Season-search identity: a season suggestion ("One Piece",
    // Season 2) must keep its season through the chip tap — running
    // the bare title lost it and Search answered Season 1 first.
    @SerializedName("result_kind")
    val resultKind: String? = null,
    @SerializedName("season_number")
    val seasonNumber: Int? = null,
    @SerializedName("season_label")
    val seasonLabel: String? = null,
    @SerializedName("open_season")
    val openSeason: Int? = null,
) {
    /** The season this suggestion names, or null for a family/title suggestion. */
    val suggestionSeason: Int?
        get() = if (resultKind?.trim()?.lowercase() == "season") {
            (openSeason ?: seasonNumber)?.takeIf { it > 0 }
        } else {
            null
        }

    /** Chip words: "One Piece — Season 2", never the bare family title. */
    val displayLabel: String
        get() = suggestionSeason?.let { season ->
            val label = seasonLabel?.trim()?.takeIf {
                it.startsWith("season", ignoreCase = true)
            } ?: "Season $season"
            "$title — $label"
        } ?: title

    /** Query the chip tap runs: season identity survives into Search. */
    val searchQuery: String
        get() = suggestionSeason?.let { "$title Season $it" } ?: title

    /** M3 (home review, Nov 2026): same impossible-year guard as [Post.yearLabel]. */
    val yearLabel: String? get() = displayYearLabel(year, currentCalendarYear())
}

/**
 * One cast/person match from GET /api/v2/suggest `people[]`
 * (Limrun APK4684: the server sent people and the app dropped
 * them, so a cast search showed no person card at all). Only
 * people credited on a ready-proven title reach this list —
 * the server gates it; the app never invents a person.
 */
data class SuggestPerson(
    val id: Int = 0,
    @SerializedName("person_id")
    val personId: Int? = null,
    val name: String = "",
    @SerializedName("photo_url")
    val photoUrl: String? = null,
    val type: String? = null,
) {
    /** Stable identity: catalog person id, else the row id, else the name. */
    val personKey: String
        get() = (personId ?: id).takeIf { it > 0 }?.let { "person:$it" }
            ?: "person-name:${name.trim().lowercase()}"
}

/** People cards worth painting: named, deduped, capped — server order kept. */
internal fun cleanSuggestPeople(
    people: List<SuggestPerson>?,
    limit: Int = 8,
): List<SuggestPerson> = people.orEmpty()
    .filter { it.name.isNotBlank() }
    .distinctBy { it.personKey }
    .take(limit.coerceAtLeast(0))

data class SuggestResponse(
    val ok: Boolean = false,
    @SerializedName(value = "items", alternate = ["suggestions"])
    val items: List<SuggestItem> = emptyList(),
    /** Cast/person matches for the same query; absent on an old server. */
    val people: List<SuggestPerson>? = null,
)
