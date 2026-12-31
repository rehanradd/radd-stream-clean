package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DownloadService
import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.images.ArtUrlPolicy
import com.raddstream.app.network.models.EpisodeGuideEntry
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.ui.navigation.DetailRouteIdentity
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.shouldSingleTopDetail
import com.raddstream.app.ui.navigation.shouldSingleTopDetailSeason
import com.raddstream.app.ui.screens.SaveDataFooter
import com.raddstream.app.ui.screens.playerQualityBadge
import com.raddstream.app.ui.screens.saveDataFooter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK4503 UI-flow roots, pinned pure. */
class UiFlow4503Test {

    @Test
    fun `blank poster - ottplay allowed and relative art waits for server`() {
        assertTrue(
            ArtUrlPolicy.isAllowed(
                "https://images.ottplay.com/images/Kota_Factory_2019_show_photo_4.jpg",
                serverHost = "example.com",
            ),
        )
        assertTrue(ArtUrlPolicy.isRelativeArtWaiting("/api/v1/art?id=1", null))
        assertFalse(ArtUrlPolicy.isRelativeArtWaiting("/api/v1/art?id=1", "https://example.com"))
        assertFalse(ArtUrlPolicy.isRelativeArtWaiting("https://image.tmdb.org/x.jpg", null))
    }

    @Test
    fun `episodes 4 to 6 materialise from guide and Next moves past watched E1`() {
        val guide = (1..6).map { ep ->
            EpisodeGuideEntry(
                season = 1,
                episode = ep,
                unitId = 34000 + ep,
                title = "Episode $ep",
                stillUrl = "https://image.tmdb.org/still$ep.jpg",
                qualityOptions = listOf("1080", "720", "480"),
            )
        }
        val layout = ReleaseLayoutBuilder.build(
            contentType = "series",
            releases = emptyList(),
            episodeGuide = guide,
        )
        val season = layout.seasons.single { it.number == 1 }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), season.episodes.map { it.numberWithinSeason })
        assertEquals(6, season.guideTotal)
        assertEquals(34005, season.episodes[4].guideUnitId)
        assertEquals(listOf("1080", "720", "480"), season.episodes[4].guideBands)
        assertTrue(season.episodes[4].prints.single().playableHere)
        val progress = mapOf(
            (1 to 1) to EpisodeProgress(fraction = 1f, watched = true, remainingLabel = null),
        )
        assertEquals(1 to 2, nextUnwatchedEpisode(layout, progress))
    }

    @Test
    fun `guide bands open download quality choice before start`() {
        val ladder = mergeGuideBands(
            LadderForScope(emptyList(), null, emptyList()),
            guideUnitId = 62002,
            guideBands = listOf("1080", "720", "480", "360"),
        )
        assertTrue(downloadNeedsQualityChoice(ladder))
        assertEquals(
            listOf("1080p", "720p", "480p", "360p"),
            keepableDownloadCategories(ladder),
        )
        // One band needs no choice between bands, but the tap
        // still opens the sheet as the size confirmation
        // (31 Dec 2026 Dhurandhar).
        val single = mergeGuideBands(
            LadderForScope(emptyList(), null, emptyList()), 1, listOf("720"),
        )
        assertFalse(downloadNeedsQualityChoice(single))
        assertTrue(downloadSheetShouldOpen(single))
    }

    @Test
    fun `continue identity survives negative sentinel and local ref`() {
        assertEquals("local-work:9875", localOnlyWorkRef(-9875, 0L))
        assertEquals(-9875, resumeRoutePostId(0, "local-work:9875"))
        assertEquals(4136, resumeRoutePostId(0, "local-post:4136"))
        val tile = ResumeTile.of(
            WatchHistoryEntity(
                workRef = "local-work:9875",
                postId = 0,
                title = "Naruto",
                posterUrl = null,
                seasonNumber = 1,
                episodeNumber = 4,
                positionMs = 120_000L,
                durationMs = 1_400_000L,
                updatedAt = 1L,
            ),
        )
        assertEquals(-9875, tile?.post?.id)
        assertEquals(9875L, tile?.post?.workId)
        assertTrue(tile != null && isResumableTile(tile))
    }

    @Test
    fun `more like different detail pushes and same detail single tops`() {
        val open = DetailRouteIdentity(postId = 4136, workId = -1L)
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route, open, DetailRouteIdentity(postId = 9875, workId = -1L),
            ),
        )
        assertTrue(shouldSingleTopDetail(Screen.Detail.route, open, open))
        // Off Detail, singleTop is only the double-tap guard.
        assertTrue(
            shouldSingleTopDetail(
                Screen.Home.route, null, DetailRouteIdentity(postId = 9875, workId = -1L),
            ),
        )
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route,
                DetailRouteIdentity(postId = 0, workId = 111L),
                DetailRouteIdentity(postId = 0, workId = 222L),
            ),
        )
    }

    @Test
    fun `detail reuse needs full identity - season autoplay and audio copy`() {
        val seasonOne = DetailRouteIdentity(
            postId = 0, workId = 111L, openSeason = 1, openAudio = "hindi",
        )
        // Exact match (audio case/space canonicalised) reuses.
        assertTrue(
            shouldSingleTopDetail(
                Screen.Detail.route, seasonOne, seasonOne.copy(openAudio = " Hindi "),
            ),
        )
        // Same title, another season: push fresh, never reuse.
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route, seasonOne, seasonOne.copy(openSeason = 2),
            ),
        )
        // Same title/season, play intent added: the autoplay tap
        // must not be swallowed by the entry already open.
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route, seasonOne, seasonOne.copy(autoplay = true),
            ),
        )
        // Same title/season, another language copy: push fresh.
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route, seasonOne, seasonOne.copy(openAudio = "tamil"),
            ),
        )
        // A family card (no forced season/audio) over a season
        // card entry is a different identity too.
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route, seasonOne,
                DetailRouteIdentity(postId = 0, workId = 111L),
            ),
        )
        // Work entry vs post entry cannot be proven the same
        // title from the route, so it pushes fresh.
        assertFalse(
            shouldSingleTopDetail(
                Screen.Detail.route,
                DetailRouteIdentity(postId = 0, workId = 111L),
                DetailRouteIdentity(postId = 4136, workId = -1L),
            ),
        )
    }

    @Test
    fun `season page reuse needs same title and season`() {
        assertTrue(
            shouldSingleTopDetailSeason(
                Screen.DetailSeason.route, 0, 111L, 2, 0, 111L, 2,
            ),
        )
        assertFalse(
            shouldSingleTopDetailSeason(
                Screen.DetailSeason.route, 0, 111L, 2, 0, 111L, 3,
            ),
        )
        assertFalse(
            shouldSingleTopDetailSeason(
                Screen.DetailSeason.route, 4136, -1L, 2, 9875, -1L, 2,
            ),
        )
        // From Detail itself the destination differs: guard only.
        assertTrue(
            shouldSingleTopDetailSeason(
                Screen.Detail.route, 0, 111L, 0, 0, 111L, 3,
            ),
        )
    }

    @Test
    fun `complete paused download finishes offline probe path`() {
        assertTrue(DownloadService.completeDownloadOnDisk(100L, 100L, 100L))
        assertFalse(DownloadService.completeDownloadOnDisk(99L, 100L, 99L))
        assertFalse(DownloadService.completeDownloadOnDisk(100L, 100L, 90L))
        assertFalse(DownloadService.completeDownloadOnDisk(0L, 0L, 0L))
    }

    @Test
    fun `save data badge and footer never contradict manual or wifi`() {
        assertNull(playerQualityBadge(false, "480p", dataSaver = true, cappedStart = false, onWifi = true))
        assertNull(playerQualityBadge(false, "480p", dataSaver = false, cappedStart = true, onWifi = false))
        assertEquals(
            "DATA_SAVER",
            playerQualityBadge(false, "480p", dataSaver = true, cappedStart = true, onWifi = false),
        )
        assertEquals("RECOMMENDED", playerQualityBadge(true, "auto", true, false, true))
        assertEquals(SaveDataFooter.MANUAL, saveDataFooter(false, true, true, false))
        assertEquals(SaveDataFooter.CAPPED_AUTO, saveDataFooter(true, true, true, false))
        assertEquals(SaveDataFooter.ON_WIFI, saveDataFooter(true, true, false, true))
        assertEquals(SaveDataFooter.OFF, saveDataFooter(true, false, false, false))
    }
}
