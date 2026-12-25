package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchDedupTest {

    private fun post(
        id: Int,
        title: String,
        cleanTitle: String? = null,
        year: Int? = 2024,
        workRef: String? = null,
        contentType: String = "movie",
        releaseCount: Int = 1,
        sourceCount: Int = 2,
        language: String? = null,
    ) = Post(
        id = id,
        title = title,
        cleanTitle = cleanTitle,
        year = year,
        contentType = contentType,
        workRef = workRef,
        releaseCount = releaseCount,
        sourceCount = sourceCount,
        language = language,
    )

    @Test
    fun `postTitleDedupKey uses workRef when present`() {
        val p1 = post(1, "Inception", workRef = "imdb:tt1375666")
        val p2 = post(2, "Inception 1080p", workRef = "IMDB:TT1375666")
        assertEquals("work:imdb:tt1375666", postTitleDedupKey(p1))
        assertEquals("work:imdb:tt1375666", postTitleDedupKey(p2))
        assertEquals(postTitleDedupKey(p1), postTitleDedupKey(p2))
    }

    @Test
    fun `postTitleDedupKey normalizes cleanTitle and year when workRef missing`() {
        val p1 = post(1, "Spider-Man: No Way Home", cleanTitle = "Spider-Man: No Way Home", year = 2021)
        val p2 = post(2, "Spider-Man No Way Home (2021)", cleanTitle = "Spider-Man No Way Home", year = 2021)
        assertEquals("title:spider man no way home:2021", postTitleDedupKey(p1))
        assertEquals("title:spider man no way home:2021", postTitleDedupKey(p2))
        assertEquals(postTitleDedupKey(p1), postTitleDedupKey(p2))
    }

    @Test
    fun `deduplication preserves the highest sources entry when sorted`() {
        val p1 = post(1, "Dune: Part Two", cleanTitle = "Dune: Part Two", year = 2024, releaseCount = 1, sourceCount = 1)
        val p2 = post(2, "Dune Part Two", cleanTitle = "Dune Part Two", year = 2024, releaseCount = 3, sourceCount = 5)

        val list = listOf(p1, p2)
        val sorted = list.sortedWith(
            compareByDescending<Post> { (it.releaseCount ?: 0) + (it.sourceCount ?: 0) }
                .thenByDescending { it.id },
        )
        val deduped = sorted.distinctBy { postTitleDedupKey(it) }

        assertEquals(1, deduped.size)
        assertEquals(2, deduped.first().id)
        assertEquals(8, (deduped.first().releaseCount ?: 0) + (deduped.first().sourceCount ?: 0))
    }

    @Test
    fun `dedupeDiscoveryRails drops twin rows in For you and titles already in Trending`() {
        // Revyl 3395 (f6): the newest feed files one film under several
        // row ids ("Bodycam" 2026 twice, "Mcoca" 3x, "Speed Demon" 4x),
        // so "For you" showed the same poster twice in a row — and a
        // title can sit in both sections. Trending wins its slots
        // first; "For you" drops anything Trending already shows.
        val trending = listOf(
            post(1, "Dune", year = 2024),
            post(2, "Inception", year = 2010),
        )
        val recommended = listOf(
            post(3, "Bodycam", year = 2026),
            post(4, "Bodycam", year = 2026),
            post(5, "Inception", year = 2010),
            post(6, "Oppenheimer", year = 2023),
        )

        val (keptTrending, keptRecommended) = dedupeDiscoveryRails(trending, recommended)

        assertEquals(listOf(1, 2), keptTrending.map { it.id })
        assertEquals(listOf(3, 6), keptRecommended.map { it.id })
    }

    @Test
    fun `dedupeDiscoveryRails drops twins filed under different workRefs`() {
        // Revyl 3407 (11 Dec 2026): the live twins carry DIFFERENT work
        // refs ("Bodycam" 2026 twice), so the work-ref key never matched
        // and "For you" showed the same poster twice in a row. The
        // title + year key is the second lock: same title + year
        // collapses whatever the refs say.
        val trending = listOf(post(1, "Dune", year = 2024))
        val recommended = listOf(
            post(2, "Bodycam", year = 2026, workRef = "ref-aa11"),
            post(3, "Bodycam", year = 2026, workRef = "ref-bb22"),
            post(4, "Oppenheimer", year = 2023, workRef = "ref-cc33"),
        )

        val (keptTrending, keptRecommended) = dedupeDiscoveryRails(trending, recommended)

        assertEquals(listOf(1), keptTrending.map { it.id })
        assertEquals(listOf(2, 4), keptRecommended.map { it.id })
    }

    @Test
    fun `dedupeDiscoveryRails drops a For you title already in Trending under another workRef`() {
        // Same twin-blindness across rails: Trending's Bodycam and "For
        // you"'s Bodycam are one film under two refs — "For you" must
        // drop its copy, not show the poster twice on one screen.
        val trending = listOf(
            post(1, "Bodycam", year = 2026, workRef = "ref-aa11"),
            post(2, "Dune", year = 2024),
        )
        val recommended = listOf(
            post(3, "Bodycam", year = 2026, workRef = "ref-bb22"),
            post(4, "Oppenheimer", year = 2023),
        )

        val (keptTrending, keptRecommended) = dedupeDiscoveryRails(trending, recommended)

        assertEquals(listOf(1, 2), keptTrending.map { it.id })
        assertEquals(listOf(4), keptRecommended.map { it.id })
    }

    @Test
    fun `visibleRecommended reads the deduped For you list`() {
        val state = SearchUiState(
            trending = listOf(post(1, "Dune", year = 2024)),
            recommended = listOf(
                post(2, "Bodycam", year = 2026),
                post(3, "Bodycam", year = 2026),
            ),
        )

        assertEquals(listOf(2), state.visibleRecommended.map { it.id })
        assertEquals(listOf(1), state.visibleTrending.map { it.id })
    }

    @Test
    fun `grouped results collapse twins under different workRefs`() {
        // Launch fix (13 Dec 2026): grouped search kept the twin-blind
        // single key discovery fixed in Revyl 3407 — same title+year
        // under two refs showed twice in one rail.
        val rows = listOf(
            post(1, "Bodycam", year = 2026, workRef = "ref-aa11", releaseCount = 3, sourceCount = 5),
            post(2, "Bodycam (2026) English", year = 2026, workRef = "ref-bb22", language = "English"),
            post(3, "Oppenheimer", year = 2023, workRef = "ref-cc33"),
        )
        val groups = groupSearchResults(rows, SearchSort.MOST_SOURCES)
        assertEquals(listOf(1, 3), groups.single().items.map { it.id })
    }

    @Test
    fun `one workRef never shows in two type rails`() {
        val rows = listOf(
            post(1, "Dune", year = 2024, workRef = "ref-dune", contentType = "movie"),
            post(2, "Dune", year = 2024, workRef = "ref-dune", contentType = "series"),
        )
        val groups = groupSearchResults(rows, SearchSort.MOST_SOURCES)
        assertEquals(1, groups.sumOf { it.items.size })
        assertEquals("Movies", groups.single().label)
    }

    @Test
    fun `same episodic work never shows in Series and Anime rails`() {
        // APK4766 duplicate Naruto: one work filed as series and
        // anime under different refs showed twice.
        val rows = listOf(
            post(1, "Naruto", year = 2002, workRef = "ref-series", contentType = "series", releaseCount = 3, sourceCount = 5),
            post(2, "Naruto", year = 2002, workRef = "ref-anime", contentType = "anime"),
            post(3, "Naruto", year = 2002, workRef = "ref-film", contentType = "movie"),
        )
        val groups = groupSearchResults(rows, SearchSort.MOST_SOURCES)
        val ids = groups.flatMap { it.items }.map { it.id }
        // Episodic twin collapsed; the same-name film stays.
        assertEquals(2, ids.size)
        assertEquals(true, 3 in ids)
    }

    @Test
    fun `unicode titles do not collapse into one dedupe key`() {
        // Launch fix (13 Dec 2026): [^a-z0-9] erased non-Latin titles.
        val rows = listOf(
            post(1, "\u0926\u0947\u0935\u0926\u093e\u0938", year = 2002),
            post(2, "\u0932\u0917\u093e\u0928", year = 2002),
        )
        val groups = groupSearchResults(rows, SearchSort.MOST_SOURCES)
        assertEquals(2, groups.single().items.size)
    }

    @Test
    fun `grouped results collapse same title filed with a near year`() {
        // Limrun 3472: "Road to Ninja" 2012 and 2014 are one film with
        // a wrong year on one print — both rows showed.
        val rows = listOf(
            post(1, "Naruto the Movie: Road to Ninja", year = 2012, releaseCount = 3, sourceCount = 5),
            post(2, "Naruto the Movie: Road to Ninja", year = 2014, releaseCount = 1, sourceCount = 1),
        )
        val groups = groupSearchResults(rows, SearchSort.MOST_SOURCES)
        assertEquals(listOf(1), groups.single().items.map { it.id })
    }

    @Test
    fun `grouped results keep same title decades apart`() {
        // A remake is a different work: Dune 1984 and Dune 2021 both show.
        val rows = listOf(
            post(1, "Dune", year = 2021, releaseCount = 3, sourceCount = 5),
            post(2, "Dune", year = 1984, releaseCount = 1, sourceCount = 1),
        )
        val groups = groupSearchResults(rows, SearchSort.MOST_SOURCES)
        assertEquals(listOf(1, 2), groups.single().items.map { it.id })
    }

    @Test
    fun `instant local results collapse conflicting years and keep the poster`() {
        // Limrun 3472: the FTS index keys title+year+type, so "Naruto"
        // 2023 and 2002 were two instant rows, one with a blank poster.
        val results = dedupeLocalSearchResults(
            listOf(
                LocalSearchResult("Naruto", 2002, "series", null, popularity = 50),
                LocalSearchResult("Naruto", 2023, "series", "https://img.example/naruto.jpg", popularity = 2),
                LocalSearchResult("Naruto Shippuden", 2007, "series", "https://img.example/s.jpg", popularity = 40),
                LocalSearchResult("Naruto", 2002, "movie", "https://img.example/m.jpg", popularity = 1),
            ),
        )
        assertEquals(3, results.size)
        // Same title+type collapsed; the kept row carries a poster.
        assertEquals("https://img.example/naruto.jpg", results[0].posterUrl)
        assertEquals("Naruto Shippuden", results[1].title)
        // A movie of the same name is a different row.
        assertEquals("movie", results[2].type)
    }

    @Test
    fun `inverted year range swaps instead of matching nothing`() {
        assertEquals(2020 to 2025, normalizeYearRange(2025, 2020))
        assertEquals(2020 to 2025, normalizeYearRange(2020, 2025))
        assertEquals(null to 2025, normalizeYearRange(null, 2025))
    }

}
