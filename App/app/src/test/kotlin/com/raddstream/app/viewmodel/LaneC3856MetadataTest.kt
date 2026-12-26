package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.ReleaseDetail
import com.raddstream.app.network.models.WireBrowseItem
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.components.heroIsDesi
import com.raddstream.app.ui.components.heroRankedSlides
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane C 3856 metadata/UI: Ralph type, year truth, synopsis, Desi hero. */
class LaneC3856MetadataTest {

    @Test
    fun `animated movie is a movie not anime series`() {
        val ralph = WireBrowseItem(
            id = 26, title = "Wreck-It Ralph", year = 2012,
            workType = "anime", animated = true, seasons = 0, episodes = 0,
        ).toPost()
        assertEquals("movie", ralph.contentType)
        assertEquals("Movie", ralph.typeLabel)
        val anime = WireBrowseItem(
            id = 27, title = "Some Anime", workType = "anime",
            animated = true, seasons = 1, episodes = 12,
        ).toPost()
        assertEquals("series", anime.contentType)
        assertEquals("Anime", anime.typeLabel)
    }

    @Test
    fun `slim v2 votes and flat backdrop survive toPost`() {
        // Lane A parity: slim=1 serves rating votes + backdrop_url but
        // drops the backdrops array; dropping both hid the star
        // (>=100 votes rule) and every slim card backdrop.
        val dune = WireBrowseItem(
            id = 1063, title = "Dune", year = 2021, workType = "movie",
            rating = "8.0", ratingImdbVotes = 1_100_000, ratingTmdbVotes = 16_433,
            backdropUrl = "https://image.tmdb.org/t/p/w1280/dune.jpg",
        ).toPost()
        assertEquals(1_100_000L, dune.ratingImdbVotes)
        assertEquals(16_433L, dune.ratingTmdbVotes)
        assertEquals("8.0", dune.displayRatingOrNull)
        assertTrue(dune.backdropUrls.orEmpty().contains("dune.jpg"))
    }

    @Test
    fun `series label with no episodic prints lays out as movie`() {
        val layout = ReleaseLayoutBuilder.build(
            contentType = "series",
            releases = listOf(
                ReleaseDetail(id = 1, releaseTitle = "Film 720p", quality = "720p"),
            ),
        )
        assertFalse(layout.isSeriesLike)
        assertEquals(1, layout.workPrints.size)
    }

    @Test
    fun `release date year beats scrape year and future hides`() {
        assertEquals("2012", displayYearLabel(2026, 2026, "2012-06-15"))
        assertNull(displayYearLabel(2027, 2026, "2027-01-01"))
        assertNull(displayYearLabel(2027, 2026, null))
        assertEquals("2026", displayYearLabel(2026, 2026, "2026-11-20", todayMonth = 12, todayDay = 25))
        assertEquals("2026", displayYearLabel(2026, 2026, null))
    }

    @Test
    fun `bandaa cast stub paints cast not stale upcoming`() {
        assertEquals(
            "Starring Arshad Warsi.",
            UserWords.cleanSynopsis("An upcoming film starring Arshad Warsi."),
        )
    }

    @Test
    fun `desi industry outranks generic global in hero`() {
        val global = Post(
            id = 1, title = "Global Film", year = 2026, language = "English",
            industry = "hollywood", releaseCount = 50, imdbRating = "9.0",
        )
        val desi = Post(
            id = 2, title = "Desi Film", year = 2026, language = "English",
            industry = "bollywood", releaseCount = 1, imdbRating = "6.0",
        )
        assertTrue(heroIsDesi(desi))
        assertFalse(heroIsDesi(global))
        assertEquals(
            listOf(2, 1),
            heroRankedSlides(listOf(global, desi)).map { it.id },
        )
    }
}
