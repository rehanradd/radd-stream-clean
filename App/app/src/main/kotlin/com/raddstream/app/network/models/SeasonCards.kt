package com.raddstream.app.network.models

/**
 * Season-search identity (24 Dec 2026, owner order): seasons stay
 * separate, never merged into one title. Search shows one card per
 * season (Season 1, Season 2, … — own card, own label), tapping
 * Season 2 opens Detail as Season 2, and the seasons stay linked
 * there so switching never means going back to Search.
 *
 * The server contract (parallel API lane): a family row carries
 * `result_kind="title"`, `seasons_count` and `season_options`
 * (one entry per season); a season query may also return real
 * `result_kind="season"` rows first. An old server sends none of
 * it — only the legacy free-text `seasons` ("5", "S01–S03") — and
 * everything here must still work from that alone. Pure functions
 * over [Post], so the rules are pinned without a screen.
 */

/** True when this row is one season's own card, not the family row. */
val Post.isSeasonResult: Boolean
    get() = when (resultKind?.trim()?.lowercase()) {
        "season" -> true
        "title" -> false
        // Old/partial server: a season number with no kind word is
        // still a season card — the family row never carries one.
        else -> (seasonNumber ?: 0) > 0
    }

/** The season this card opens Detail on, or null for a family row. */
val Post.openSeasonEffective: Int?
    get() = if (!isSeasonResult) {
        null
    } else {
        (openSeason ?: seasonNumber)?.takeIf { it > 0 }
    }

/** Series-like rows are the only ones that can own seasons. */
val Post.isSeriesLikeRow: Boolean
    get() = contentType?.trim()?.lowercase() in
        setOf("series", "complete_season", "ongoing_season", "miniseries") ||
        (isAnimated == true && contentType?.trim()?.lowercase() != "movie")

/**
 * Season numbers the legacy free-text `seasons` field proves:
 * "5" and "5 seasons" mean seasons 1–5, "S01–S03" / "Season 1-3"
 * mean 1–3. A lone "S02" proves nothing about season 1 existing,
 * so it answers empty rather than inventing a Season 1 card.
 */
internal fun legacySeasonNumbers(seasons: String?): List<Int> {
    val text = seasons?.trim()?.lowercase().orEmpty()
    if (text.isEmpty()) return emptyList()
    val range = Regex("""(?:season|s)?\s*0*(\d{1,2})\s*[-–—]\s*(?:season|s)?\s*0*(\d{1,2})""")
        .find(text)
    if (range != null) {
        val start = range.groupValues[1].toInt()
        val end = range.groupValues[2].toInt()
        if (start in 1..end && end - start < 60) return (start..end).toList()
        return emptyList()
    }
    val count = Regex("""^0*(\d{1,2})(?:\s*seasons?)?$""").find(text)
        ?.groupValues?.get(1)?.toIntOrNull()
    if (count != null && count in 1..60) return (1..count).toList()
    return emptyList()
}

/** The server's season options, cleaned: real numbers only, one per season, in order. */
val Post.seasonOptionsEffective: List<SeasonOption>
    get() = seasonOptions.orEmpty()
        .filter { (it.seasonNumber ?: 0) > 0 }
        .distinctBy { it.seasonNumber }
        .sortedBy { it.seasonNumber }

/**
 * How many seasons this family has, best proof first: the new
 * `seasons_count`, then the options list, then the legacy text.
 * Null when nothing proves a count — never a guessed number.
 */
val Post.seasonsCountEffective: Int?
    get() = seasonsCount?.takeIf { it > 0 }
        ?: seasonOptionsEffective.size.takeIf { it > 0 }
        ?: legacySeasonNumbers(seasons).size.takeIf { it > 0 }

/**
 * The one-card label for a family row: "5 Seasons". Home keeps ONE
 * card per family (five season cards per show would flood the
 * rails) and this label is the honest promise that the seasons are
 * inside; the tap opens Detail's season rail. A latest-season label
 * ("Season 5") was rejected: it reads as if only season 5 exists,
 * the exact confusion this work removes. Null under two seasons —
 * a one-season show needs no count.
 */
val Post.seasonsCountLabel: String?
    get() {
        val ready = seasonsCountEffective?.takeIf { it >= 2 } ?: return null
        // Count truth (APK4625): seasons_count is READY seasons (15)
        // while the legacy source text names every season (23) and
        // Detail's rail lists them all. "15 Seasons" beside a
        // 23-season rail read as a lie; name both numbers.
        val source = legacySeasonNumbers(seasons).size
        return if (source > ready) "$ready of $source seasons ready" else "$ready Seasons"
    }

/** Simple words for a season card: the server's label when it names the season, else "Season N". */
val Post.seasonCardLabel: String?
    get() {
        val number = openSeasonEffective ?: return null
        val label = seasonLabel?.trim().orEmpty()
        return if (label.startsWith("season", ignoreCase = true)) label else "Season $number"
    }

/**
 * "13 Episodes · 2009" — only the facts the server sent; empty when
 * it sent neither. Count truth (APK4625): episode_count is the
 * READY count (One Piece S3: 10 ready of 14), so a bare
 * "10 Episodes" beside Detail's 14 rows read implausible. When the
 * server names a larger total, say both: "10 of 14 episodes ready".
 */
val Post.seasonCardMeta: String
    get() {
        val ready = (readyEpisodeCount ?: episodeCount)?.takeIf { it > 0 }
        val total = totalEpisodeCount?.takeIf { it > 0 }
        val episodes = when {
            ready != null && total != null && total > ready ->
                "$ready of $total episodes ready"
            ready != null -> if (ready == 1) "1 Episode" else "$ready Episodes"
            else -> null
        }
        return listOfNotNull(yearLabel, episodes).joinToString(" · ")
    }

/**
 * Which family a card belongs to, for grouping season cards and
 * deduping them: the server's family id, else the work handle,
 * else the row's own id. Season cards of one show share this key
 * and differ only by season — that difference is their identity.
 */
val Post.seasonFamilyKey: String
    get() = familyId?.trim()?.takeIf { it.isNotEmpty() }?.let { "family:$it" }
        ?: workRef?.trim()?.takeIf { it.isNotEmpty() }?.let { "work:${it.lowercase()}" }
        ?: "post:${workId ?: id}"

/**
 * This card's language, canonical ("tamil"), or null on an
 * ordinary single card. [Post.cardLanguage] is the card word;
 * [Post.openAudio] is the tap target — either names the card
 * when the other is absent, card word first.
 */
val Post.cardLanguageEffective: String?
    get() = WireText.normalizeLanguage(cardLanguage)
        ?: WireText.normalizeLanguage(openAudio)

/** Audio Detail must open with for this card, canonical, or null. */
val Post.openAudioEffective: String?
    get() = WireText.normalizeLanguage(openAudio)
        ?: WireText.normalizeLanguage(cardLanguage)

/**
 * Lazy-list identity: work/post + season + card language.
 * Season cards share one id, and separate language posters
 * (Hindi/Tamil/English) share one id too, so id alone
 * collides/crashes — the language is part of the cell.
 */
val Post.listKey: String
    get() {
        val base = workId?.takeIf { it > 0 }?.let { "work:$it" }
            ?: id.takeIf { it != 0 }?.let { "post:$it" }
            ?: seasonFamilyKey
        return base + ":season:" + (openSeasonEffective?.toString() ?: "title") +
            ":lang:" + (cardLanguageEffective ?: "")
    }

/**
 * Dedupe identity: family + season + card language. Two
 * seasons of one show are two results, never twins; the same
 * season filed as a Hindi poster and a Tamil poster is two
 * results too (id + cardLanguage), never one collapsed card.
 */
val Post.seasonCardKey: String
    get() = seasonFamilyKey + ":season:" +
        (openSeasonEffective?.toString() ?: "title") +
        ":lang:" + (cardLanguageEffective ?: "")

private fun Post.asSeasonCard(option: SeasonOption, firstSeason: Int?): Post = copy(
    resultKind = "season",
    seasonNumber = option.seasonNumber,
    seasonLabel = option.label ?: "Season ${option.seasonNumber}",
    openSeason = option.openSeason ?: option.seasonNumber,
    episodeCount = option.episodeCount,
    readyEpisodeCount = option.readyEpisodeCount,
    totalEpisodeCount = option.totalEpisodeCount,
    // The family year is season 1's year; painting it on Season 5
    // would be a wrong fact. Only the option's own year (or the
    // first season's) may show.
    year = option.year ?: year.takeIf { option.seasonNumber == firstSeason },
    seasonYear = option.year,
    // The season's own air date, or the family date only for the
    // first season when the server proved no season year. A later
    // season never wears season 1's date (APK4684: every Stranger
    // Things season painted 2016 from the family release_date).
    releaseDate = option.airDate?.takeIf { it.isNotBlank() }
        ?: releaseDate.takeIf {
            option.year == null && option.seasonNumber == firstSeason
        },
    // Season art first: identical family posters made separate
    // season cards read as duplicates (Naruto, 24 Dec). The
    // server sends the season's first episode still; absent art
    // keeps the family poster as the honest fallback.
    posterUrl = option.posterUrl?.takeIf { it.isNotBlank() } ?: posterUrl,
    backdropUrls = option.posterUrl?.takeIf { it.isNotBlank() } ?: backdropUrls,
)

/**
 * A server season row, corrected to its own facts: the sibling
 * [Post.seasonOptions] name this season's year/air date, and a
 * family [Post.releaseDate] that disagrees with the season year
 * is dropped instead of painting season 1's year on Season 5.
 * No option for this season: the row stands as sent (its
 * [Post.yearLabel] still refuses a disagreeing family date).
 */
internal fun Post.normalizedSeasonCard(): Post {
    if (!isSeasonResult) return this
    val number = openSeasonEffective ?: return this
    val option = seasonOptionsEffective.firstOrNull { it.seasonNumber == number }
        ?: return copy(
            // No sibling option proves this season: a later season
            // must not keep the family releaseDate (season 1 year
            // on every season, APK4684). Season 1 keeps it; a date
            // agreeing with the row own year keeps it too.
            releaseDate = releaseDate?.takeIf { date ->
                val own = seasonYear ?: year
                number == 1 ||
                    (own != null && date.trim().startsWith(own.toString()))
            },
        )
    val first = seasonOptionsEffective.first().seasonNumber
    val ownYear = option.year ?: seasonYear
        ?: year.takeIf { number == first }
    return copy(
        year = ownYear,
        seasonYear = option.year ?: seasonYear,
        releaseDate = option.airDate?.takeIf { it.isNotBlank() }
            ?: releaseDate?.takeIf { date ->
                ownYear != null && date.trim().startsWith(ownYear.toString())
            },
    )
}

/**
 * Search expansion: every season gets its own card. A family row
 * with season options becomes one card per option (the family card
 * itself goes — season cards are primary, no merged confusion);
 * partial options (fewer than the proven count) keep the family
 * card after its season cards so no season is hidden. An old
 * server's legacy count ("5", "S01–S03") expands the same way,
 * without episode counts or years it never sent. Real season rows
 * from the server pass through [normalizedSeasonCard]; duplicates between them
 * and an expanded family row are the dedupe's job, by
 * [seasonCardKey]. Movies and one-season rows stay single cards.
 */
internal fun expandSearchSeasonCards(posts: List<Post>): List<Post> =
    posts.flatMap { post ->
        when {
            post.isSeasonResult -> listOf(post.normalizedSeasonCard())
            !post.isSeriesLikeRow -> listOf(post)
            else -> {
                val options = post.seasonOptionsEffective
                if (options.isNotEmpty()) {
                    val first = options.first().seasonNumber
                    val cards = options.map { post.asSeasonCard(it, first) }
                    val proven = post.seasonsCount?.takeIf { it > 0 }
                    if (proven != null && options.size < proven) cards + post else cards
                } else {
                    val numbers = legacySeasonNumbers(post.seasons)
                    if (numbers.size >= 2) {
                        numbers.map { number ->
                            post.asSeasonCard(
                                SeasonOption(seasonNumber = number),
                                numbers.first(),
                            )
                        }
                    } else {
                        listOf(post)
                    }
                }
            }
        }
    }

/** The season a query names ("breaking bad season 2", "money heist s2"), or null. */
internal fun querySeasonNumber(query: String): Int? {
    val text = query.lowercase()
    Regex("""season\s*0*(\d{1,2})\b""").find(text)
        ?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
    return Regex("""(?<![a-z])s0*(\d{1,2})(?![0-9])""").find(text)
        ?.groupValues?.get(1)?.toIntOrNull()
}

/**
 * One family's season cards sit together, in season order, at the
 * place the family first appeared — sorting by coverage must not
 * scatter Season 1/2/3 between other shows. When the query names a
 * season, that card leads its family (the viewer asked for it by
 * name), the rest follow in order. A kept family card rides right
 * after its season cards. Everything else keeps its order.
 */
internal fun orderSeasonFamilies(items: List<Post>, query: String): List<Post> {
    val seasonCards = items.filter { it.isSeasonResult }
    if (seasonCards.isEmpty()) return items
    val wanted = querySeasonNumber(query)
    val families = seasonCards.groupBy { it.seasonFamilyKey }
    val familyCards = items.filter { !it.isSeasonResult && it.seasonFamilyKey in families }
        .groupBy { it.seasonFamilyKey }
    val emitted = mutableSetOf<String>()
    val out = mutableListOf<Post>()
    for (item in items) {
        val family = item.seasonFamilyKey
        if (family in families) {
            if (emitted.add(family)) {
                out += families.getValue(family).sortedWith(
                    compareBy<Post> { it.openSeasonEffective != wanted }
                        .thenBy { it.openSeasonEffective ?: Int.MAX_VALUE },
                )
                out += familyCards[family].orEmpty()
            }
        } else {
            out += item
        }
    }
    return out
}

/** Detail header identity: "Breaking Bad — Season 2". */
internal fun detailSeasonIdentityTitle(title: String, season: Int?): String =
    if (season != null && season > 0) "$title — Season $season" else title

/**
 * The small clear notice when Next crosses into a new season:
 * "Next season · Season 2 Episode 1". Null inside one season —
 * the plain Up next line already says it there.
 */
internal fun nextSeasonNotice(currentSeason: Int, nextSeason: Int?, nextEpisode: Int?): String? {
    if (nextSeason == null || nextSeason <= currentSeason || currentSeason <= 0) return null
    return if (nextEpisode != null && nextEpisode > 0) {
        "Next season · Season $nextSeason Episode $nextEpisode"
    } else {
        "Next season · Season $nextSeason"
    }
}
