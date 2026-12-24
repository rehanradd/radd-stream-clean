package com.raddstream.app.ui.screens

import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.Post
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.HomeFilter
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.detailSelectedBandAfterPlay
import com.raddstream.app.viewmodel.detailSelectedBandAfterPlayerReturn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4634 Limrun flaws: series Detail title under like/share icons,
 * episode chips 01-07 with no cue (S2 9 eps, S3 8 eps), Home Browse
 * empty/black, Urdu hero stayed Dual/EN-Sub with "No active shows"
 * above the Urdu row, Quality Auto became bare 480p on return.
 */
class Apk4634DetailHomeTest {

    @Test
    fun heroTitleClearsFloatingTopBar() {
        // D1 floor restored + explicit title clearance: a two-line
        // series title with wrapped meta chips cannot rise into the
        // status bar + 64dp floating bar zone.
        assertTrue(RaddTokens.Component.DetailBackdropHeroMinHeight >= 272.dp)
        assertTrue(RaddTokens.Component.DetailTrailerHeroMinHeight >= 272.dp)
        assertTrue(RaddTokens.Component.DetailHeroTitleTopClearance >= 88.dp)
    }

    @Test
    fun episodeChipsCueAndNextEpisodeInView() {
        val season2 = (1..9).toList()
        val season3 = (1..8).toList()
        assertTrue(episodeChipsScrollCueVisible(season2.size, canScrollForward = true))
        assertTrue(episodeChipsScrollCueVisible(season3.size, canScrollForward = true))
        assertFalse(episodeChipsScrollCueVisible(season2.size, canScrollForward = false))
        assertFalse(episodeChipsScrollCueVisible(1, canScrollForward = true))
        // Next episode 8/9 starts in view with one chip of context.
        assertEquals(6, episodeChipInitialIndex(season2, nextEpisode = 8))
        assertEquals(7, episodeChipInitialIndex(season2, nextEpisode = 9))
        assertEquals(0, episodeChipInitialIndex(season3, nextEpisode = 1))
        assertEquals(0, episodeChipInitialIndex(season3, nextEpisode = null))
        assertEquals("08", episodeChipLabel(8)) // mockup 01/02 boxes
        assertEquals("09", episodeChipLabel(9))
    }

    @Test
    fun browseSectionHidesWithNoChipsAndBrowseStatesAreNamed() {
        assertFalse(browseSectionVisible(0))
        assertTrue(browseSectionVisible(3))
        assertEquals(BrowseScreenState.Loading, browseScreenState(true, false, 0))
        assertEquals(BrowseScreenState.Error, browseScreenState(false, true, 0))
        assertEquals(BrowseScreenState.Empty, browseScreenState(false, false, 0))
        assertEquals(BrowseScreenState.Grid, browseScreenState(false, false, 12))
        // Loaded rows win over a refresh spinner/error: grid stays.
        assertEquals(BrowseScreenState.Grid, browseScreenState(true, true, 12))
    }

    private val dual = Post(
        id = 1, title = "Dual Film", contentType = "movie",
        language = "English, Hindi", englishSubtitled = true,
    )
    private val urdu = Post(
        id = 2, title = "Urdu Drama", contentType = "series",
        originalLanguage = "Urdu",
    )
    private val hero = HomeSection(
        key = "trending", title = "Trending", type = null, items = listOf(dual),
    )
    private val urduPool = HomeSection(
        key = "language:urdu", title = "Urdu", type = null, items = listOf(urdu),
    )

    @Test
    fun urduHeroComesFromUrduPoolNeverGenericDual() {
        val pool = heroSectionForFilter(
            filter = HomeFilter.Urdu,
            heroSection = hero,
            shownRows = listOf(urduPool, hero),
            languagePoolSection = urduPool,
        )
        assertEquals(listOf(2), pool?.items?.map { it.id })
        // Pool not landed yet: no hero, never the stale Dual hero.
        assertNull(
            heroSectionForFilter(HomeFilter.Urdu, hero, listOf(hero), languagePoolSection = null),
        )
        // All keeps the dealt hero untouched.
        assertEquals(hero, heroSectionForFilter(HomeFilter.All, hero, listOf(hero), null))
    }

    @Test
    fun noActiveShowsNeverPaintsOverFilteredRow() {
        assertTrue(
            startWatchingPlaceholderVisible(
                HomeFilter.All, isFatal = false, continueWatchingEmpty = true,
                anyVisible = true, hasWatchHistory = true, kidsMode = false,
            ),
        )
        assertFalse(
            startWatchingPlaceholderVisible(
                HomeFilter.Urdu, isFatal = false, continueWatchingEmpty = true,
                anyVisible = true, hasWatchHistory = true, kidsMode = false,
            ),
        )
        assertFalse(
            startWatchingPlaceholderVisible(
                HomeFilter.All, isFatal = false, continueWatchingEmpty = false,
                anyVisible = true, hasWatchHistory = true, kidsMode = false,
            ),
        )
    }

    @Test
    fun autoQualityStaysAutoAfterLocked480Play() {
        // Auto race locked 480p: pick stays Auto, Resume is not a
        // manual 480p lock.
        assertEquals(
            LadderForScope.AUTO,
            detailSelectedBandAfterPlay(LadderForScope.AUTO, "480p", explicitPick = false),
        )
        assertEquals(
            LadderForScope.AUTO,
            detailSelectedBandAfterPlay(null, "480p", explicitPick = false),
        )
        // A real hand-pick still writes its band.
        assertEquals(
            "720p",
            detailSelectedBandAfterPlay(LadderForScope.AUTO, "720p", explicitPick = true),
        )
        // Player switch back to Auto wins over a Detail explicit band.
        assertEquals(
            LadderForScope.AUTO,
            detailSelectedBandAfterPlayerReturn("720p", picked = "auto"),
        )
        assertEquals("480p", detailSelectedBandAfterPlayerReturn("720p", picked = "480p"))
        assertEquals("720p", detailSelectedBandAfterPlayerReturn("720p", picked = null))
    }
}
