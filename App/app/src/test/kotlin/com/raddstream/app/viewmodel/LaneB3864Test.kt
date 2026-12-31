package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.displayYearLabel
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.screens.SearchFieldController
import com.raddstream.app.ui.screens.shouldResetDetailScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3864 Lane B: sheets/search/metadata root-cause regressions. */
class LaneB3864Test {

    private fun option(band: String, host: String? = null, size: Long? = null) = QualityOption(
        band = band, title = band, streamId = "h-$band", playUrl = null,
        sizeBytes = size, backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1, isProviderPage = false, hostLabel = host,
    )

    @Test
    fun browseAndDownloadSheetsShareProvenBandsHostSize() {
        // Browse raw ladder: only Auto/720, host/size unknown.
        val selector = LadderForScope(
            options = listOf(option("720p")), autoBand = "720p", downloadOnlyBands = emptyList(),
        )
        // Download verified ladder: 1080/720/480 vidout with sizes.
        val verified = verifiedDownloadLadder(
            listOf("1080p", "720p", "480p").map {
                VerifiedDownloadQuality(
                    quality = it, streamId = "v-$it", host = "vidout",
                    sizeBytes = 800_000_000L, protocol = "progressive",
                )
            },
        )
        val unified = unifyProvenLadder(selector, verified)
        assertEquals(listOf("1080p", "720p", "480p"), unified.options.map { it.band })
        val browse = sheetRowsFor(unified, QualitySheetMode.BROWSE, true, "2160p")
        val download = sheetRowsFor(unified, QualitySheetMode.DOWNLOAD, true, "2160p")
        // Same bands/size/copy in both sheets; each sheet names
        // the facts once in its own truth: browse = size + audio,
        // download = vidraft identity (quality · language · size).
        // No duplicated quality/language/size in either line.
        val browseRows = browse.filter { !it.isAuto }
        val downloadRows = download.filter { !it.isAuto }
        assertEquals(
            browseRows.map { it.band to it.sizeLine },
            downloadRows.map { it.band to it.sizeLine },
        )
        assertEquals(
            listOf(
                "1080p" to "≈ 800 MB · Audio: not named yet",
                "720p" to "≈ 800 MB · Audio: not named yet",
                "480p" to "≈ 800 MB · Audio: not named yet",
            ),
            browseRows.map { it.band to it.detailLine },
        )
        assertEquals(
            listOf(
                "1080p" to "1080p · Language not named yet · 800 MB",
                "720p" to "720p · Language not named yet · 800 MB",
                "480p" to "480p · Language not named yet · 800 MB",
            ),
            downloadRows.map { it.band to it.detailLine },
        )
        assertTrue(browse.all { "vidout" !in it.detailLine })
        assertTrue(download.all { "vidout" !in it.detailLine })
    }

    @Test
    fun verifiedNoSizeKeepsSelectorBandSizeForDownload() {
        // Title 1 live prepare: HLS qualities, copy_id 1, no size or
        // estimate. The selector band size Detail/Play show must
        // survive the merge, else one-tap Download loses size/ETA.
        val selector = LadderForScope(
            options = listOf(option("720p", host = "vidout", size = 700_000_000L)),
            autoBand = "720p", downloadOnlyBands = emptyList(),
        )
        val verified = verifiedDownloadLadder(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "v-720", host = "vidout",
                    protocol = "hls",
                ),
            ),
        )
        val unified = unifyProvenLadder(selector, verified)
        assertEquals(700_000_000L, unified.options.single().sizeBytes)
        assertEquals("v-720", unified.options.single().streamId)
        // Enqueue ladder itself borrows the same-band size too.
        val enqueue = verifiedDownloadLadder(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "v-720", host = "vidout",
                    protocol = "hls",
                ),
            ),
            sizeByBand = mapOf("720p" to 700_000_000L),
        )
        assertEquals(700_000_000L, enqueue.options.single().sizeBytes)
    }

    @Test
    fun hlsEstimateSizeIsShownApproxNotUnknown() {
        val verified = verifiedDownloadLadder(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "v1", host = "vidout",
                    sizeEstimateBytes = 700_000_000L, protocol = "hls",
                ),
            ),
        )
        val rows = sheetRowsFor(verified, QualitySheetMode.DOWNLOAD, true, "2160p")
        assertTrue(rows.all { !it.detailLine.contains("vidout") })
        // Identity line names the estimate size once; dead honest
        // rows carry no size.
        assertTrue(
            rows.filter { !it.isDead && !it.isAuto }
                .all { it.detailLine == "720p · Language not named yet · ≈ 700 MB · Saves in app for offline" },
        )
    }

    @Test
    fun fastTypingFieldOwnsTextAndEnterFlushesFullWord() {
        for (word in listOf("Grey", "Bandaa", "Poison", "Criminal")) {
            val c = SearchFieldController("", 0L)
            var typed = ""
            for (ch in word) {
                typed += ch
                c.onUserEdit(typed)
                // Lagging echo / results, same epoch: never reseeds.
                assertFalse(c.applyExternal(0L, typed.dropLast(1)))
            }
            assertEquals(word, c.text)
            // Debounced query may lag; Enter flush gives the full word.
            assertEquals(word, c.flush())
        }
    }

    @Test
    fun currentYearNotHiddenByFutureReleaseDate() {
        // Lane A (25 Dec 2026) supersedes 3864: a future full date
        // hides the year honestly; the bare year must not paint a
        // not-yet-released season as current.
        assertEquals(null, displayYearLabel(2026, 2026, "2027-01-15", todayMonth = 12, todayDay = 25))
        assertEquals("2026", displayYearLabel(2026, 2026, "2026-12-25", todayMonth = 12, todayDay = 25))
        // Bare future scrape-default year stays hidden.
        assertEquals(null, displayYearLabel(2027, 2026, null))
    }

    @Test
    fun desiCopyLeadsWithinSameExactRank() {
        val english = Post(id = 1, title = "Poison", cleanTitle = "Poison", contentType = "movie", language = "English")
        val hindi = Post(id = 2, title = "Poison", cleanTitle = "Poison", contentType = "movie", language = "Hindi")
        val groups = groupSearchResults(listOf(english, hindi), SearchSort.DEFAULT, query = "Poison")
        assertEquals(2, groups.single().items.first().id)
    }

    @Test
    fun detailScrollResetsOnlyOnNewRealTitle() {
        assertTrue(shouldResetDetailScroll(11, 12))
        assertTrue(shouldResetDetailScroll(0, 12))
        assertFalse(shouldResetDetailScroll(11, 11))
    }
}
