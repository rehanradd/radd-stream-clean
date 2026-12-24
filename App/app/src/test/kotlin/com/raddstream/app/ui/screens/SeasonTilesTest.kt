package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.EpisodeProgress
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.SeasonGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detail redesign (Nov 2026): a season's episodes are plain numbered
 * tiles. The tile model is pure — no screen, no ViewModel — so these
 * tests pin it directly: only actual episode rows become tiles;
 * watched is a tick; next is the first playable,
 * unwatched number; a whole-season file has no tiles at all.
 */
class SeasonTilesTest {

    private fun link(
        handle: String,
        playability: Playability = Playability.BOTH,
        kind: String = "direct",
    ) = RankedLink(
        streamId = handle,
        linkId = null,
        health = LinkState.ACTIVE,
        ephemeral = false,
        resumable = true,
        playUrl = "http://127.0.0.1:8080/api/v1/stream?id=$handle",
        label = "Standard",
        kind = kind,
        playability = playability,
        score = 100,
    )

    private fun print(
        releaseId: Int,
        playability: Playability = Playability.BOTH,
        kind: String = "direct",
    ) = RankedPrint(
        releaseId = releaseId,
        rawTitle = "copy",
        descriptor = ReleaseLabelParsing.describe(releaseTitle = "A Show", quality = "1080p"),
        languages = emptyList(),
        sizeBytes = null,
        coverage = CoverageType.SINGLE_EPISODE,
        season = null,
        episodeFrom = null,
        episodeTo = null,
        links = listOf(link("h-$releaseId", playability, kind)),
    )

    private fun episode(number: Int, prints: List<RankedPrint> = listOf(print(number))) =
        EpisodeGroup(
            season = 1,
            numberWithinSeason = number,
            absoluteNumber = number,
            title = "Episode $number",
            prints = prints,
        )

    private fun season(
        episodes: List<EpisodeGroup>,
        totalEpisodes: Int? = null,
        packedPrints: List<RankedPrint> = emptyList(),
        packOnly: Boolean = false,
    ) = SeasonGroup(
        number = 1,
        episodes = episodes,
        packedPrints = packedPrints,
        totalEpisodes = totalEpisodes,
        packOnly = packOnly,
    )

    private fun watched() =
        EpisodeProgress(fraction = 1.0f, watched = true, remainingLabel = null)

    @Test
    fun guideTotalNeverInventsTiles() {
        // 24 Dec 2026: guide total 1163 over a proven slice painted
        // fake tiles 1..1163. Only actual rows are tiles.
        val tiles = seasonTiles(
            season(
                listOf(episode(1089), episode(1090), episode(1100)),
                totalEpisodes = 1163,
            ),
            emptyMap(),
        )
        assertEquals(listOf(1089, 1090, 1100), tiles.map { it.number })
        assertTrue(tiles.all { it.playable })
        // Guide-unit row with no prints yet is playable, not dimmed.
        val guide = seasonTiles(
            season(
                listOf(
                    EpisodeGroup(
                        season = 1, numberWithinSeason = 4, absoluteNumber = 4,
                        title = null, prints = emptyList(), guideUnitId = 44,
                    ),
                ),
                totalEpisodes = 5,
            ),
            emptyMap(),
        )
        assertEquals(listOf(4), guide.map { it.number })
        assertTrue(guide[0].playable)
    }

    @Test
    fun seasonPageClampNeverLeavesExistingPages() {
        assertEquals(0, seasonPageClamp(0, 0))
        assertEquals(0, seasonPageClamp(9, 1))
        assertEquals(2, seasonPageClamp(9, 3))
        assertEquals(0, seasonPageClamp(-2, 3))
        assertEquals(1, seasonPageClamp(1, 3))
    }

    @Test
    fun watchedIsFlaggedAndNextIsFirstPlayableUnwatched() {
        val tiles = seasonTiles(
            season(listOf(episode(1), episode(2), episode(3))),
            mapOf(1 to 1 to watched()),
        )
        assertTrue(tiles[0].watched)
        assertFalse(tiles[0].isNext)
        assertTrue(tiles[1].isNext)
        assertFalse(tiles[2].isNext)
    }

    @Test
    fun noNextWhenAllWatched() {
        val tiles = seasonTiles(
            season(listOf(episode(1), episode(2))),
            mapOf(1 to 1 to watched(), 1 to 2 to watched()),
        )
        assertTrue(tiles.all { !it.isNext })
    }

    @Test
    fun unplayableFirstEpisodeIsNotNext() {
        // Episode 1 has no playable file — the next one to watch is 2,
        // not a dimmed tile that does nothing.
        val tiles = seasonTiles(
            season(
                listOf(
                    episode(1, prints = emptyList()),
                    episode(2),
                ),
            ),
            emptyMap(),
        )
        assertFalse(tiles[0].playable)
        assertFalse(tiles[0].isNext)
        assertTrue(tiles[1].isNext)
    }

    @Test
    fun providerPagePrintCountsAsPlayable() {
        // A print that is only a provider page still opens something —
        // the tile plays it through the provider's own player.
        val pagePrint = print(1, playability = Playability.WEBVIEW, kind = "external")
        val tiles = seasonTiles(season(listOf(episode(1, listOf(pagePrint)))), emptyMap())
        assertTrue(tiles[0].playable)
        assertTrue(tiles[0].isNext)
    }

    @Test
    fun gapInRowsShowsActualNumbersOnly() {
        // A missing number has no row here: no fake tile for it.
        val tiles = seasonTiles(
            season(
                listOf(
                    episode(3),
                    episode(1),
                    episode(2, prints = emptyList()),
                    episode(3),
                ),
            ),
            emptyMap(),
        )
        assertEquals(listOf(1, 2, 3), tiles.map { it.number })
        assertFalse(tiles[1].playable)
    }

    @Test
    fun emptySeasonPredicateNeedsNoTilesAndNoPack() {
        // Lane C2: a present season with no tiles and no pack is the
        // empty state ("No episodes here yet. Try another season.").
        assertTrue(seasonHasNoEpisodes(tileCount = 0, hasPack = false))
        // Pack-only season: no tiles, but the pack row plays it.
        assertFalse(seasonHasNoEpisodes(tileCount = 0, hasPack = true))
        // Normal / mixed season: tiles exist.
        assertFalse(seasonHasNoEpisodes(tileCount = 3, hasPack = false))
        assertFalse(seasonHasNoEpisodes(tileCount = 3, hasPack = true))
    }

    @Test
    fun packOnlySeasonHasNoTiles() {
        // A whole-season file has no numbered episodes — the screen
        // shows its one pack row instead, never fake numbers.
        val tiles = seasonTiles(
            season(
                episodes = emptyList(),
                totalEpisodes = 12,
                packedPrints = listOf(print(1, kind = "direct").copy(coverage = CoverageType.SEASON_PACK)),
                packOnly = true,
            ),
            emptyMap(),
        )
        assertTrue(tiles.isEmpty())
    }
}
