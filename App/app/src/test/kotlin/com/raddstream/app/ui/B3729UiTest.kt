package com.raddstream.app.ui

import com.raddstream.app.data.downloads.DeviceDownloadEntity
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.isStalePreparing
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.heroHasCleanTitle
import com.raddstream.app.ui.components.heroMetaLine
import com.raddstream.app.ui.components.heroRankedSlides
import com.raddstream.app.ui.components.heroShouldReadmitFailed
import com.raddstream.app.ui.components.shouldAskNotificationPermission
import com.raddstream.app.ui.screens.detailSeasonMetaLabel
import com.raddstream.app.ui.screens.downloadRemoveConfirmBody
import com.raddstream.app.ui.screens.downloadRemoveConfirmTitle
import com.raddstream.app.ui.screens.settingsStackDoors
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.SeasonGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** b3729 UI lane: hero truth, detail truth, preparing cap, remove
 *  confirm, notification ask-once, large-font doors. Pure helpers. */
class B3729UiTest {

    private fun post(
        id: Int,
        title: String,
        language: String? = null,
        releaseCount: Int? = null,
        rating: String? = null,
    ) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = 2026,
        contentType = "movie",
        language = language,
        releaseCount = releaseCount,
        imdbRating = rating,
        genres = "Action",
    )

    @Test
    fun heroRanksHindiProvenFirstAndDropsRawTitles() {
        val english = post(1, "English Hit", language = "English", releaseCount = 50, rating = "9.0")
        val hindi = post(2, "Hindi Hit", language = "Hindi", releaseCount = 2, rating = "7.0")
        val raw = post(3, "Some Film 720p WEB-DL x264", language = "Hindi", releaseCount = 99)
        val blank = post(4, "  ", language = "Hindi", releaseCount = 99)
        val ranked = heroRankedSlides(listOf(english, raw, blank, hindi))
        assertEquals(listOf(2, 1), ranked.map { it.id })
        assertFalse(heroHasCleanTitle(raw))
        assertTrue(heroHasCleanTitle(hindi))
    }

    @Test
    fun heroMetaNamesHindiOnlyWhenRowSaysSo() {
        assertTrue(heroMetaLine(post(1, "A", language = "Hindi")).contains("Hindi"))
        assertFalse(heroMetaLine(post(2, "B", language = "English")).contains("Hindi"))
    }

    @Test
    fun heroArtReadmitIsBounded() {
        assertTrue(heroShouldReadmitFailed(1, 0))
        assertTrue(heroShouldReadmitFailed(1, 1))
        assertFalse(heroShouldReadmitFailed(1, 2))
        assertFalse(heroShouldReadmitFailed(0, 0))
    }

    @Test
    fun seasonMetaLabelNeverClaimsAbsentSeasons() {
        assertEquals("Season 21", detailSeasonMetaLabel(listOf(21)))
        assertEquals("1 season", detailSeasonMetaLabel(listOf(1)))
        assertEquals("3 seasons", detailSeasonMetaLabel(listOf(1, 2, 3)))
        assertEquals("2 seasons here", detailSeasonMetaLabel(listOf(1, 3)))
        assertEquals("2 seasons here", detailSeasonMetaLabel(listOf(20, 21)))
        assertNull(detailSeasonMetaLabel(emptyList()))
    }

    private fun season(number: Int, episodes: List<Int>) = SeasonGroup(
        number = number,
        episodes = episodes.map {
            EpisodeGroup(
                season = number,
                numberWithinSeason = it,
                absoluteNumber = it,
                title = null,
                prints = emptyList(),
            )
        },
        packedPrints = emptyList(),
    )

    @Test
    fun episodeSliceNamesItsRange() {
        assertEquals(
            "12 episodes · E1089–E1100",
            season(21, (1089..1100).toList()).episodeCountLabel,
        )
        assertEquals("8 episodes", season(1, (1..8).toList()).episodeCountLabel)
        assertEquals(
            "16 episodes · E5–E20",
            season(1, (5..20).toList()).episodeCountLabel,
        )
    }

    @Test
    fun leadingGapNamedOnlyForSeasonOneSlice() {
        assertEquals(listOf(1..4), season(1, (5..20).toList()).missingEpisodeRanges)
        // Absolute numbering: S21 starting at E1089 is not a 1088 hole.
        assertEquals(emptyList<IntRange>(), season(21, (1089..1100).toList()).missingEpisodeRanges)
    }

    @Test
    fun preparingCapFailsOnlyStalePreparingRows() {
        fun entry(enqueuedAt: Long, pauseKind: String?) = DeviceDownloadEntity(
            id = "x",
            handle = "h",
            url = "",
            title = "T",
            printLabel = "720p",
            mimeType = "video/mp4",
            fileName = "t.mp4",
            state = DeviceDownloadState.PAUSED,
            enqueuedAt = enqueuedAt,
            pauseKind = pauseKind,
        )
        val now = 1_000_000L
        assertTrue(isStalePreparing(entry(now - 121_000, DeviceDownloadPauseKind.PREPARING), now))
        assertFalse(isStalePreparing(entry(now - 10_000, DeviceDownloadPauseKind.PREPARING), now))
        assertFalse(isStalePreparing(entry(0L, DeviceDownloadPauseKind.PREPARING), now))
        assertFalse(isStalePreparing(entry(now - 999_000, null), now))
    }

    @Test
    fun removeConfirmWordsMatchAction() {
        assertEquals("Delete download?", downloadRemoveConfirmTitle("Delete"))
        assertEquals("Cancel download?", downloadRemoveConfirmTitle("Cancel"))
        assertTrue(downloadRemoveConfirmBody("Delete", "One Piece").contains("One Piece"))
        assertTrue(downloadRemoveConfirmBody("Cancel", "  ").contains("This download"))
    }

    @Test
    fun notificationPermissionAskedOnceOnly() {
        assertTrue(shouldAskNotificationPermission(needsGrant = true, alreadyAsked = false))
        assertFalse(shouldAskNotificationPermission(needsGrant = true, alreadyAsked = true))
        assertFalse(shouldAskNotificationPermission(needsGrant = false, alreadyAsked = false))
    }

    @Test
    fun settingsDoorsStackAtLargeFont() {
        assertFalse(settingsStackDoors(1.0f))
        assertFalse(settingsStackDoors(1.15f))
        assertTrue(settingsStackDoors(1.3f))
        assertTrue(settingsStackDoors(2.0f))
    }
}
