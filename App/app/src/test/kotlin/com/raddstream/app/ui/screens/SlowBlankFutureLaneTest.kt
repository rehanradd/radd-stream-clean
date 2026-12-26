package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.network.models.isFutureRelease
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.isNewReleasesSectionKey
import com.raddstream.app.viewmodel.isStaleHero
import com.raddstream.app.viewmodel.newReleasesOnlyReleased
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * APK4761 Limrun7 lane: slow playback, blank tiles, future
 * metadata. Today pinned at 25 Dec 2026.
 */
class SlowBlankFutureLaneTest {

    private fun source(path: String): String =
        listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
            .first { it.exists() }.readText()

    private fun post(
        id: Int,
        year: Int? = null,
        releaseDate: String? = null,
        seasonYear: Int? = null,
    ) = Post(
        id = id,
        title = "Title $id",
        cleanTitle = "Title $id",
        year = year,
        releaseDate = releaseDate,
        seasonYear = seasonYear,
        posterUrl = "https://image.tmdb.org/t/p/w500/p$id.jpg",
        // Hero slides headline on a real backdrop only; a
        // poster-only row is excluded before the future filter
        // this fixture exists to pin.
        backdropUrls = "https://image.tmdb.org/t/p/original/b$id.jpg",
    )

    @Test
    fun futureTruthYearDateAndSeason() {
        // Next year, bare year: not released, label hidden.
        assertTrue(isFutureRelease(2027, null, null, 2026, 12, 25))
        assertNull(displayYearLabel(2027, 2026, null, 12, 25))
        // Later this year by full date: not released yet.
        assertTrue(isFutureRelease(2026, null, "2026-12-30", 2026, 12, 25))
        assertNull(displayYearLabel(2026, 2026, "2026-12-30", 12, 25))
        // Released this year / today: released, label honest.
        assertFalse(isFutureRelease(2026, null, "2026-12-25", 2026, 12, 25))
        assertFalse(isFutureRelease(2026, null, "2026-01-10", 2026, 12, 25))
        assertEquals("2026", displayYearLabel(2026, 2026, "2026-01-10", 12, 25))
        // Past full date beats a disagreeing future bare year.
        assertFalse(isFutureRelease(2027, null, "2024-05-01", 2026, 12, 25))
        // Season card: family date is season 1's; own future year decides.
        assertTrue(isFutureRelease(2016, 2027, "2016-07-15", 2026, 12, 25))
        assertFalse(isFutureRelease(2016, 2025, "2016-07-15", 2026, 12, 25))
        // Unknown metadata is never proven future (keeps its rails).
        assertFalse(isFutureRelease(null, null, null, 2026, 12, 25))
        assertTrue(isFutureRelease(2026, null, null, 2026, 12, 25)) // null-date current-year unproven
    }

    @Test
    fun newReleasesRailDropsFutureKeepsReleasedOrder() {
        val rows = listOf(
            post(1, year = 2027),
            post(2, year = 2026, releaseDate = "2026-12-30"),
            post(3, year = 2026, releaseDate = "2026-12-20"),
            post(4, year = 2025),
            post(5),
        )
        val kept = newReleasesOnlyReleased(rows, 2026, 12, 25)
        assertEquals(listOf(3, 4, 5), kept.map { it.id })
        assertTrue(isNewReleasesSectionKey("new_releases", "New releases"))
        assertTrue(isNewReleasesSectionKey("panel:new_releases", "Featured"))
        assertTrue(isNewReleasesSectionKey("panel:x", "New Releases"))
        assertFalse(isNewReleasesSectionKey("trending", "Trending"))
    }

    @Test
    fun heroNeverHeadlinesFutureAndFutureIsNotFresh() {
        val section = HomeSection(
            key = "new_releases",
            title = "New releases",
            type = null,
            items = listOf(
                post(1, year = 2027),
                post(2, year = 2026, releaseDate = "2026-12-30"),
                post(3, year = 2026, releaseDate = "2026-12-20"),
            ),
        )
        val hero = heroItemsExcludingContinueWatching(
            section, emptyList(), heroMax = 5,
            currentYear = 2026, todayMonth = 12, todayDay = 25,
        )
        assertEquals(listOf(3), hero.map { it.id })
        // Future-only list is stale; one released recent title is fresh.
        assertTrue(isStaleHero(listOf(post(1, year = 2027)), 2026, 12, 25))
        assertTrue(
            isStaleHero(
                listOf(post(2, year = 2026, releaseDate = "2026-12-30")),
                2026, 12, 25,
            ),
        )
        assertFalse(
            isStaleHero(
                listOf(post(3, year = 2026, releaseDate = "2026-12-20")),
                2026, 12, 25,
            ),
        )
    }

    @Test
    fun categoryTilesUseCatalogImageNotRawFullPoster() {
        val home = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt",
        )
        val categories = home.substringAfter("fun HomeCategoriesRow")
            .substringBefore("fun MyListStrip")
        // One poster path: sized/proxied/shared-cache/retry/branded
        // fallback. Raw AsyncImage pulled full files, blank on fail.
        assertTrue(categories.contains("CatalogImage("))
        assertFalse(categories.contains("coil3.compose.AsyncImage"))
    }

    @Test
    fun probeLegsStopAtHeadBytes() {
        val runner = source(
            "app/src/main/kotlin/com/raddstream/app/player/recipe/RecipeRunner.kt",
        )
        val leg = runner.substringAfter("private suspend fun probeLeg")
            .substringBefore("private suspend fun probePlaylistLeg")
        // Range-ignored segment/init legs must not read 128 KiB
        // before the crown; playlists still read full via
        // probeReadCapBytes manifest rule.
        assertTrue(leg.contains("earlyExitBytes = PROBE_EARLY_EXIT_BYTES"))
    }
}
