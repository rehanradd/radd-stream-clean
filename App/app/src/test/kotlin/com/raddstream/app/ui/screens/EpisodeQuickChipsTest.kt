package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.SeasonGroup
import org.junit.Test

/** Mockup Detail: episode boxes read 1, 2, ... 12 under Season. */
class EpisodeQuickChipsTest {
    @Test fun chipLabelsPlainNumber() {
        assertEquals("01", episodeChipLabel(1))
        assertEquals("09", episodeChipLabel(9))
        assertEquals("12", episodeChipLabel(12))
        assertEquals("100", episodeChipLabel(100))
    }

    @Test fun chipNumbersUniqueSortedPositive() {
        // A duplicated / out-of-order guide row paints one box per
        // episode, in order, never a duplicate LazyRow key.
        assertEquals(
            listOf(1, 2, 3, 8, 9),
            episodeChipNumbers(listOf(3, 1, 2, 2, 9, 8, 0, -1)),
        )
        assertEquals(emptyList<Int>(), episodeChipNumbers(emptyList()))
    }

    @Test fun chipSelectedOnlyNextEpisodeOfShownSeason() {
        assertTrue(episodeChipSelected(8, 8))
        assertFalse(episodeChipSelected(1, 8))
        // No next episode in this season: episode 1 is not guessed
        // as selected in every season.
        assertFalse(episodeChipSelected(1, null))
    }

    @Test fun selectedEpisodeExplicitThenNextThenFirst() {
        assertEquals(3, detailSelectedEpisode(3, listOf(1, 2, 3), 2))
        assertEquals(2, detailSelectedEpisode(null, listOf(1, 2, 3), 2))
        assertEquals(1, detailSelectedEpisode(9, listOf(1, 2, 3), null))
        assertEquals(null, detailSelectedEpisode(null, emptyList(), null))
    }

    @Test fun metaAndStarringLines() {
        assertEquals("2025 \u00b7 Drama \u00b7 \u2605 8.7", detailV6MetaLine("2025", "Drama", "8.7"))
        assertEquals("Starring A, B", detailStarringLine(listOf("A", "B", "C")))
        assertEquals("Play Now", detailPlayDisplayLabel("Play"))
    }

    @Test fun nextEpisodeCrossesSeasonAndSkipsNoCopy() {
        fun ep(season: Int, n: Int, playable: Boolean = true) = EpisodeGroup(
            season = season, numberWithinSeason = n, absoluteNumber = n,
            title = null, prints = emptyList(),
            guideBands = if (playable) listOf("720p") else emptyList(),
        )
        val seasons = listOf(
            SeasonGroup(1, listOf(ep(1, 1), ep(1, 2)), emptyList()),
            SeasonGroup(2, listOf(ep(2, 1, playable = false), ep(2, 2)), emptyList()),
        )
        assertEquals(1 to 2, nextDetailEpisodeTarget(seasons, 1, 1))
        // Last of S1 crosses to first playable of S2 (skips no-copy E1).
        assertEquals(2 to 2, nextDetailEpisodeTarget(seasons, 1, 2))
        assertEquals(null, nextDetailEpisodeTarget(seasons, 2, 2))
    }

    @Test fun episodeTapWhilePlayingSwitchesPlayerInstantly() {
        // E1 in the player, tap E3: player changes at once.
        assertEquals(
            DetailEpisodeTapAction.SWITCH_PLAYER_NOW,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 1, playingEpisode = 1,
                tappedSeason = 1, tappedEpisode = 3,
                playStarting = false, playEnabled = true,
            ),
        )
        // Cross-season: S1 playing, season dropdown to S2, tap E1.
        assertEquals(
            DetailEpisodeTapAction.SWITCH_PLAYER_NOW,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 1, playingEpisode = 8,
                tappedSeason = 2, tappedEpisode = 1,
                playStarting = false, playEnabled = true,
            ),
        )
        // Unknown playing identity still obeys the explicit tap.
        assertEquals(
            DetailEpisodeTapAction.SWITCH_PLAYER_NOW,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 0, playingEpisode = 0,
                tappedSeason = 1, tappedEpisode = 4,
                playStarting = false, playEnabled = true,
            ),
        )
    }

    @Test fun episodeTapSelectOnlyCases() {
        // Poster state: tap plays that episode directly (locked rule).
        assertEquals(
            DetailEpisodeTapAction.SWITCH_PLAYER_NOW,
            detailEpisodeTapAction(
                playerStarted = false, playingSeason = 0, playingEpisode = 0,
                tappedSeason = 1, tappedEpisode = 3,
                playStarting = false, playEnabled = true,
            ),
        )
        // Tapping the episode already in the player: no restart.
        assertEquals(
            DetailEpisodeTapAction.SELECT_ONLY,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 1, playingEpisode = 3,
                tappedSeason = 1, tappedEpisode = 3,
                playStarting = false, playEnabled = true,
            ),
        )
        // Nothing playable: pick only, no dead resolve.
        assertEquals(
            DetailEpisodeTapAction.SELECT_ONLY,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 1, playingEpisode = 1,
                tappedSeason = 1, tappedEpisode = 3,
                playStarting = false, playEnabled = false,
            ),
        )
    }

    @Test fun episodeTapDuringResolveQueuesLatest() {
        // Rapid E3 then E4 while E3 resolves: E4 queues, not drops.
        assertEquals(
            DetailEpisodeTapAction.QUEUE_SWITCH,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 1, playingEpisode = 1,
                tappedSeason = 1, tappedEpisode = 4,
                playStarting = true, playEnabled = true,
            ),
        )
        // Play pressed from poster, then E3 tapped while loading.
        assertEquals(
            DetailEpisodeTapAction.QUEUE_SWITCH,
            detailEpisodeTapAction(
                playerStarted = false, playingSeason = 0, playingEpisode = 0,
                tappedSeason = 1, tappedEpisode = 3,
                playStarting = true, playEnabled = true,
            ),
        )
        // Same episode as playing during a resolve: no queue.
        assertEquals(
            DetailEpisodeTapAction.SELECT_ONLY,
            detailEpisodeTapAction(
                playerStarted = true, playingSeason = 1, playingEpisode = 3,
                tappedSeason = 1, tappedEpisode = 3,
                playStarting = true, playEnabled = true,
            ),
        )
    }

    @Test fun storylineSlotIsPerTitle() {
        assertEquals(
            "detail-synopsis-42-work-7",
            detailStorylineItemKey(42, "work-7"),
        )
        assertTrue(
            detailStorylineItemKey(42, "work-7") !=
                detailStorylineItemKey(43, "work-8"),
        )
    }

    @Test fun selectorSyncsOnlyWhenPlayingEpisodeChanges() {
        val guide = mapOf(1 to listOf(1, 2, 3), 2 to listOf(1, 2))
        // Auto-next inside the player: selector follows.
        assertEquals(
            1 to 3,
            detailSelectorSyncTarget(1 to 2, 1 to 3, true, guide),
        )
        // Cross-season next: season + episode both follow.
        assertEquals(
            2 to 1,
            detailSelectorSyncTarget(1 to 3, 2 to 1, true, guide),
        )
        // First sight of a playing episode (return to Detail).
        assertEquals(
            1 to 2,
            detailSelectorSyncTarget(null, 1 to 2, true, guide),
        )
        // Chip tap while old episode still plays: no revert —
        // playing did not change, so no sync target.
        assertEquals(
            null,
            detailSelectorSyncTarget(1 to 2, 1 to 2, true, guide),
        )
        // Not started / movie identity / guide-missing: never move.
        assertEquals(null, detailSelectorSyncTarget(null, 1 to 2, false, guide))
        assertEquals(null, detailSelectorSyncTarget(null, 0 to 0, true, guide))
        assertEquals(null, detailSelectorSyncTarget(1 to 2, 1 to 9, true, guide))
        assertEquals(null, detailSelectorSyncTarget(1 to 2, 3 to 1, true, guide))
        assertEquals(null, detailSelectorSyncTarget(1 to 2, null, true, guide))
    }

    @Test fun chipRowSitsInReadableColumn() {
        // Limrun tablet t05 (31 Dec 2026): Detail body centred in a
        // 760dp column at 1280dp wide (260dp sides, first body pixel
        // x=390 at 240dpi) while the episode chips started at the
        // fixed 12dp gutter (x~18px). The chip row now takes the
        // same readable-column side padding as the rest of the body.
        assertEquals(260, detailEpisodeChipsSidePaddingDp(1280))
        // Foldable/tablet portrait centres the 680dp column.
        assertEquals(60, detailEpisodeChipsSidePaddingDp(800))
        // Phone portrait unchanged: the shipped 12dp gutter.
        assertEquals(12, detailEpisodeChipsSidePaddingDp(360))
        assertEquals(12, detailEpisodeChipsSidePaddingDp(412))
        // Source pin: Detail passes its column padding in and the
        // chip LazyRow insets by it, never the fixed gutter again.
        val detail = java.io.File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        assertTrue(detail.contains("sidePadding = detailEpisodeChipsSidePaddingDp("))
        assertTrue(
            detail.contains(
                "contentPadding = PaddingValues(horizontal = sidePadding),",
            ),
        )
        assertTrue(
            !detail.contains(
                "contentPadding = PaddingValues(horizontal = RaddTokens.Space.Gutter),",
            ),
        )
    }

    @Test fun downloadFollowsExplicitEpisodePick() {
        // E2 selected: sheet target is E2, never primary S1E1.
        assertEquals(1 to 2, detailDownloadTarget(true, 1, 2))
        assertEquals(2 to 3, detailDownloadTarget(true, 2, 3))
        // No explicit pick / movie: primary door unchanged.
        assertEquals(null, detailDownloadTarget(true, 1, null))
        assertEquals(null, detailDownloadTarget(false, null, null))
        assertEquals(null, detailDownloadTarget(true, null, 2))
    }
}
