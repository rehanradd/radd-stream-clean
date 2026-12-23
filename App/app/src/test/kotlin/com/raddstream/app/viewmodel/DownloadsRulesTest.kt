package com.raddstream.app.viewmodel

import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.normalizeSavedQualityLabel
import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.ui.screens.deviceAttemptLine
import com.raddstream.app.ui.screens.downloadRowTagLine
import com.raddstream.app.ui.screens.keepActionLabel
import com.raddstream.app.ui.screens.keepAttemptLine
import com.raddstream.app.ui.screens.metaRestForFontScale
import com.raddstream.app.ui.screens.qualityBadgeParts
import com.raddstream.app.ui.screens.shortenQualityRest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Downloads rules: one list with files first, a keep-confirm size that
 * never guesses, and watched auto-delete that only ever names a finished
 * movie — never a half-watched film, never a series keep.
 */
class DownloadsRulesTest {

    private fun movieRow(
        title: String = "Example Film",
        positionMs: Long = 3_590_000L,
        durationMs: Long = 3_600_000L,
    ) = WatchHistoryEntity(
        workRef = "imdb:tt9999999",
        postId = 101,
        title = title,
        posterUrl = null,
        seasonNumber = 0,
        episodeNumber = 0,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = 1_000L,
    )

    @Test
    fun `watched ids match by post id, never by title`() {
        // My List review (Nov 2026): the same end-guard as the rail, but
        // the identity is the post id — two works sharing a clean
        // title must never cross-mark each other.
        val finished = movieRow(title = "Dune", positionMs = 3_600_000L)
        val half = WatchHistoryEntity(
            workRef = "work-2",
            postId = 102,
            title = "Dune",
            posterUrl = null,
            seasonNumber = 0,
            episodeNumber = 0,
            positionMs = 1_800_000L,
            durationMs = 3_600_000L,
            updatedAt = 1_000L,
        )
        assertEquals(setOf(101), watchedPostIds(listOf(finished, half)))
    }

    @Test
    fun `a finished episode marks its series watched by post id`() {
        val episode = WatchHistoryEntity(
            workRef = "work-9",
            postId = 9,
            title = "Gen V",
            posterUrl = null,
            seasonNumber = 2,
            episodeNumber = 5,
            positionMs = 3_600_000L,
            durationMs = 3_600_000L,
            updatedAt = 1_000L,
        )
        assertEquals(setOf(9), watchedPostIds(listOf(episode)))
    }

    @Test
    fun `an unroutable row is not a finished work`() {
        val row = movieRow(positionMs = 3_600_000L).copy(postId = 0)
        assertTrue(watchedPostIds(listOf(row)).isEmpty())
    }

    @Test
    fun `the keep-confirm size is a real size or an honest unknown`() {
        assertEquals("", keepSizeLabel(null))
        assertEquals("", keepSizeLabel(0L))
        assertEquals("3 MB", keepSizeLabel(2_500_000L))
        assertEquals("1.5 GB", keepSizeLabel(1_500_000_000L))
    }

    @Test
    fun `one list puts files first, then keeps`() {
        val state = DownloadsUiState(
            deviceDownloads = listOf(
                DeviceDownload(
                    id = "d1",
                    title = "A File",
                    printLabel = "720p",
                    state = DeviceDownloadState.READY,
                    bytesDownloaded = 10L,
                    bytesTotal = 10L,
                    localUri = null,
                    mimeType = "video/mp4",
                    fileName = "a.mp4",
                ),
            ),
            items = listOf(
                KeptItem(
                    id = "7",
                    title = "A Keep",
                    printLabel = "1080p",
                    bytesDownloaded = 10L,
                    bytesTotal = 10L,
                    state = KeepState.READY,
                    expiresAtMillis = null,
                ),
            ),
        )
        val rows = state.allDownloads
        assertEquals(2, rows.size)
        assertTrue(rows[0] is DownloadRow.Device)
        assertTrue(rows[1] is DownloadRow.Keep)
    }

    @Test
    fun `keep and save same copy merge into both row 3831`() {
        val scope = com.raddstream.app.data.downloads.DownloadScope(season = 1, episode = 1, postId = 42)
        val device = DeviceDownload(
            id = "d1", title = "Poison", printLabel = "720p",
            state = DeviceDownloadState.DOWNLOADING, bytesDownloaded = 10L, bytesTotal = 100L,
            localUri = null, mimeType = "video/mp4", fileName = "p.mp4",
            handle = "h1", band = "720P", scope = scope,
        )
        val keep = KeptItem(
            id = "7", title = "Poison", printLabel = "720p",
            bytesDownloaded = 10L, bytesTotal = 100L, state = KeepState.DOWNLOADING,
            expiresAtMillis = null, streamHandle = "h1", scope = scope, band = "720p",
        )
        val rows = mergeDownloadRows(listOf(device), listOf(keep))
        assertEquals(1, rows.size)
        assertTrue(rows[0] is DownloadRow.Both)
        // Different band never merges.
        val other = mergeDownloadRows(listOf(device), listOf(keep.copy(band = "480p")))
        assertEquals(2, other.size)
        // Unknown scope + blank handles never merges.
        val blank = mergeDownloadRows(
            listOf(device.copy(handle = "", scope = com.raddstream.app.data.downloads.DownloadScope())),
            listOf(keep.copy(streamHandle = null, scope = com.raddstream.app.data.downloads.DownloadScope())),
        )
        assertEquals(2, blank.size)
    }

    @Test
    fun `active season queue reads E1 E2 E3 and positions are FIFO 3834`() {
        fun ep(n: Int, enqueuedAt: Long) = DeviceDownload(
            id = "d$n", title = "Poison", printLabel = "720p",
            state = DeviceDownloadState.QUEUED, bytesDownloaded = 0L, bytesTotal = 100L,
            localUri = null, mimeType = "video/mp4", fileName = "p$n.mp4",
            enqueuedAt = enqueuedAt,
            scope = com.raddstream.app.data.downloads.DownloadScope(
                season = 1, episode = n, postId = 42,
            ),
        )
        // Ledgers paint newest first: E3, E2, E1 on screen.
        val rows = mergeDownloadRows(
            listOf(ep(3, 300L), ep(2, 200L), ep(1, 100L)), emptyList(),
        )
        assertEquals(
            listOf("d1", "d2", "d3"),
            rows.map { (it as DownloadRow.Device).download.id },
        )
        val positions = queuedDevicePositions(rows)
        assertEquals(1, positions["d1"])
        assertEquals(3, positions["d3"])
    }

    @Test
    fun `a print label identical to the title is not painted twice`() {
        // Robo run 9: a keep whose engine task has a blank title and a
        // "Rank #1" print label renders "Rank #1" twice on one card — once
        // as the title (the title-to-print-label fallback) and once as the
        // print label. The row paints the label only when it says something
        // the title does not already say.
        val keep = KeptItem(
            id = "7",
            title = "Rank #1",
            printLabel = "Rank #1",
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            state = KeepState.FAILED,
            expiresAtMillis = null,
        )
        assertEquals(null, keep.shownPrintLabel())
        val file = DeviceDownload(
            id = "d7",
            title = "Rank #1",
            printLabel = "Rank #1",
            state = DeviceDownloadState.FAILED,
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            localUri = null,
            mimeType = "video/mp4",
            fileName = "rank1.mp4",
        )
        assertEquals(null, file.shownPrintLabel())
    }

    @Test
    fun `a real quality label is still painted`() {
        val keep = KeptItem(
            id = "7",
            title = "Fall",
            printLabel = "1080p · High bitrate",
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            state = KeepState.FAILED,
            expiresAtMillis = null,
        )
        // Old saved words paint in today's simple words, no refresh.
        assertEquals("1080p · High quality", keep.shownPrintLabel())
        assertEquals("Fall — 1080p · High quality", keep.printLabelDescription())
    }

    @Test
    fun `the unknown-quality fallback label never paints or speaks`() {
        // Audit 3-16: old rows stored displayLabel's fallback ("Standard
        // quality") as their print label — the absence of a quality
        // dressed as one. The row paints nothing for it, and TalkBack
        // hears only the title. The stored label is untouched; only the
        // paint drops it.
        val keep = KeptItem(
            id = "7",
            title = "Fall",
            printLabel = "Standard quality",
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            state = KeepState.READY,
            expiresAtMillis = null,
        )
        assertEquals(null, keep.shownPrintLabel())
        assertEquals("Fall", keep.printLabelDescription())
        val file = DeviceDownload(
            id = "d7",
            title = "Fall",
            printLabel = "Standard quality",
            state = DeviceDownloadState.READY,
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            localUri = "content://media/fall.mp4",
            mimeType = "video/mp4",
            fileName = "fall.mp4",
        )
        assertEquals(null, file.shownPrintLabel())
        assertEquals("Fall", file.printLabelDescription())
    }

    @Test
    fun `old saved quality words read in simple words at once`() {
        // Rows saved before the wording change: no refresh needed.
        assertEquals("1080p · High quality", normalizeSavedQualityLabel("1080p · High bitrate"))
        assertEquals("720p · Normal quality", normalizeSavedQualityLabel("720p · Standard bitrate"))
        assertEquals("720p · Normal quality", normalizeSavedQualityLabel("720p · Standard quality"))
        assertEquals("High quality", normalizeSavedQualityLabel("high BITRATE"))
        // The 480p band's old saved words read as today's "Save data";
        // the Data Saver switch name is not a quality label and no
        // caller passes it through here.
        assertEquals("480p · Save data", normalizeSavedQualityLabel("480p · Data saver"))
        assertEquals("Save data", normalizeSavedQualityLabel("Data Saver"))
        assertEquals("480p · Save data", normalizeSavedQualityLabel("480p · Save data"))
        // Bare unknown fallback stays hidden, never dressed as a claim.
        assertEquals("Standard quality", normalizeSavedQualityLabel("Standard quality"))
        // Today's words and other labels pass through untouched.
        assertEquals("1080p · High quality", normalizeSavedQualityLabel("1080p · High quality"))
        assertEquals("720p · Normal quality", normalizeSavedQualityLabel("720p · Normal quality"))
        assertEquals("Rank #1", normalizeSavedQualityLabel("Rank #1"))
        assertEquals("", normalizeSavedQualityLabel(""))
        // Device rows paint and speak the same simple words as keeps.
        val file = DeviceDownload(
            id = "d8",
            title = "Fall",
            printLabel = "720p · Standard quality",
            state = DeviceDownloadState.READY,
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            localUri = "content://media/fall.mp4",
            mimeType = "video/mp4",
            fileName = "fall.mp4",
        )
        assertEquals("720p · Normal quality", file.shownPrintLabel())
        assertEquals("Fall — 720p · Normal quality", file.printLabelDescription())
        // Old words in the title slot are still not a title, whichever
        // wording the label beside them already carries.
        assertEquals(
            "Untitled download",
            displayDownloadTitle("1080p · High bitrate", "1080p · High quality"),
        )
        assertEquals("Untitled download", displayDownloadTitle("Normal quality", ""))
        assertEquals("Untitled download", displayDownloadTitle("High bitrate", ""))
        assertEquals("Fall", displayDownloadTitle("Fall", "1080p · High bitrate"))
        // Same for the 480p band, either wording on either side.
        assertEquals(
            "Untitled download",
            displayDownloadTitle("480p · Data saver", "480p · Save data"),
        )
        assertEquals("Untitled download", displayDownloadTitle("Data saver", ""))
        assertEquals("Untitled download", displayDownloadTitle("Save data", ""))
        assertEquals("Fall", displayDownloadTitle("Fall", "480p · Data saver"))
        // A keep saved at 480p paints and speaks the new words too.
        val keep = KeptItem(
            id = "9",
            title = "Fall",
            printLabel = "480p · Data saver",
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            state = KeepState.FAILED,
            expiresAtMillis = null,
        )
        assertEquals("480p · Save data", keep.shownPrintLabel())
        assertEquals("Fall — 480p · Save data", keep.printLabelDescription())
    }

    @Test
    fun `two rows sharing a rank label speak differently`() {
        val fall = KeptItem(
            id = "7",
            title = "Fall",
            printLabel = "Rank #1",
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            state = KeepState.FAILED,
            expiresAtMillis = null,
        )
        val dune = KeptItem(
            id = "8",
            title = "Dune",
            printLabel = "Rank #1",
            bytesDownloaded = 0L,
            bytesTotal = 0L,
            state = KeepState.FAILED,
            expiresAtMillis = null,
        )
        assertEquals("Fall — Rank #1", fall.printLabelDescription())
        assertEquals("Dune — Rank #1", dune.printLabelDescription())
        assertNotEquals(fall.printLabelDescription(), dune.printLabelDescription())
    }

    @Test
    fun `keep rows are labelled Delete when ready or expiring and Cancel when in-flight`() {
        assertEquals("Delete", keepActionLabel(KeepState.READY))
        assertEquals("Delete", keepActionLabel(KeepState.EXPIRING))
        assertEquals("Cancel", keepActionLabel(KeepState.DOWNLOADING))
        assertEquals("Cancel", keepActionLabel(KeepState.QUEUED))
        assertEquals("Cancel", keepActionLabel(KeepState.PAUSED))
        assertEquals("Retry", keepActionLabel(KeepState.FAILED))
        assertEquals("Retry", keepActionLabel(KeepState.NO_SPACE))
        // Phase 4 (Downloads #4): a gated row has no Retry to label — its
        // × dismisses the row.
        assertEquals("Dismiss", keepActionLabel(KeepState.GATED))
    }

    @Test
    fun `failure tokens map to viewer words, unknown tokens map to nothing`() {
        assertEquals("This copy stopped. Try another copy.", failureReasonFor("ephemeral_dead"))
        assertEquals("This download expired. Try again from the title page.", failureReasonFor("no_fresh_url"))
        assertEquals("Internet stopped the download.", failureReasonFor("transient"))
        assertEquals("The download could not be completed.", failureReasonFor("sequential_failed"))
        assertNull(failureReasonFor("something_new"))
        assertNull(failureReasonFor(null))
        // The park reasons are states, not failures: they never reach this mapping.
        assertNull(failureReasonFor("gated"))
        assertNull(failureReasonFor("no_space"))
    }

    @Test
    fun `quality badge splits the label, rank labels stay whole`() {
        // D21: the badge takes the quality token; the rest stays a label.
        // "Rank #1" is not a quality, so it stays whole (run-9 rule).
        assertEquals("1080p" to "High quality", qualityBadgeParts("1080p · High bitrate"))
        assertEquals("720p" to "Normal quality", qualityBadgeParts("720p · Standard bitrate"))
        assertEquals("720p" to "Normal quality", qualityBadgeParts("720p · Standard quality"))
        assertEquals(null to "Normal quality", qualityBadgeParts("Standard bitrate"))
        assertEquals("480p" to "Save data", qualityBadgeParts("480p · Data saver"))
        assertEquals(null to "Save data", qualityBadgeParts("Data saver"))
        // Bare unknown-quality fallback paints nothing, never old words.
        assertEquals(null to null, qualityBadgeParts("Standard quality"))
        assertEquals("720p" to null, qualityBadgeParts("720p"))
        assertEquals("4K" to "HDR", qualityBadgeParts("4K · HDR"))
        assertEquals(null to "Rank #1", qualityBadgeParts("Rank #1"))
        assertEquals(null to null, qualityBadgeParts(null))
        assertEquals(null to null, qualityBadgeParts(""))
        assertEquals(null to null, qualityBadgeParts("   "))
    }

    @Test
    fun `downloads row tag names the saved quality`() {
        // Team D3: episode tag + quality; movie quality alone;
        // unknown quality paints nothing extra.
        assertEquals("S1 E3 · 480p", downloadRowTagLine("S1 E3", "480p · Data saver"))
        assertEquals("1080p", downloadRowTagLine(null, "1080p · High bitrate"))
        assertEquals("720p", downloadRowTagLine(null, "720p"))
        assertEquals("S1 E3", downloadRowTagLine("S1 E3", "Standard quality"))
        assertEquals("S1 E3", downloadRowTagLine("S1 E3", null))
        assertNull(downloadRowTagLine(null, null))
        assertNull(downloadRowTagLine(null, "Rank #1"))
    }

    @Test
    fun `meta remainder shortens at large font scale, full at 1x`() {
        // Round 5: "High bitrate" fits the remainder column at 1.0x but
        // cut to "Hig…" at 1.3x — above 1.0x the painted line drops
        // " bitrate" (the badge already carries the resolution); the
        // spoken line keeps the full label. Anything else paints unchanged.
        assertEquals("High bitrate", metaRestForFontScale("High bitrate", 1.0f))
        assertEquals("High", metaRestForFontScale("High bitrate", 1.3f))
        assertEquals("Standard", metaRestForFontScale("Standard bitrate", 1.3f))
        assertEquals("HDR", metaRestForFontScale("HDR", 1.3f))
        assertEquals("Rank #1", metaRestForFontScale("Rank #1", 1.3f))
        assertEquals("High bitrate", metaRestForFontScale("High bitrate", 0.85f))
    }

    @Test
    fun `bare tier quality shortens at every font scale`() {
        // Screenshot pass 2 (30 Nov 2026): "Standard quality" is the whole
        // remainder and it ellipsized to "Standard qu…" — the word
        // "quality" adds nothing the row does not already say. Only a
        // single-word tier drops the suffix; anything longer paints
        // unchanged, and " bitrate" keeps its own (font-scale) rule.
        assertEquals("Standard", shortenQualityRest("Standard quality"))
        assertEquals("High", shortenQualityRest("High quality"))
        assertEquals("High bitrate", shortenQualityRest("High bitrate"))
        assertEquals("HDR", shortenQualityRest("HDR"))
        assertEquals("Rank #1", shortenQualityRest("Rank #1"))
        assertEquals("High bitrate quality", shortenQualityRest("High bitrate quality"))
    }

    @Test
    fun `attempt lines count tries, unrecorded counts say nothing`() {
        // D12: a retry is a counted try; a count that was never recorded
        // renders nothing rather than inventing "Try 1".
        assertEquals("Try 2 of 6", keepAttemptLine(2))
        assertEquals("Try 1 of 6", keepAttemptLine(1))
        assertNull(keepAttemptLine(0))
        // The engine caps retries at 6, and the display caps too: a row
        // written before the loop fix can carry 7+, but the screen never
        // prints above the max.
        assertEquals("Try 6 of 6", keepAttemptLine(6))
        assertEquals("Try 6 of 6", keepAttemptLine(7))
        assertEquals("Try 6 of 6", keepAttemptLine(100))
        assertEquals("Try 2", deviceAttemptLine(2))
        assertEquals("Try 1", deviceAttemptLine(1))
        assertNull(deviceAttemptLine(0))
    }

    @Test
    fun `device failure kinds map to viewer words, unknown kinds map to nothing`() {
        // Phase 4 (Downloads #5): the device side's mirror of the keep
        // mapping — no raw HTTP text ever reaches the screen.
        assertEquals(
            "This copy is no longer available. Try again from the title page.",
            deviceFailureReasonFor("link_expired"),
        )
        assertEquals(
            "This download could not start. Try another copy.",
            deviceFailureReasonFor("host_refused"),
        )
        assertEquals(
            "Too many requests at once. Wait a minute, then retry.",
            deviceFailureReasonFor("rate_limited"),
        )
        assertEquals(
            "Internet stopped. Tap Retry to continue where it stopped.",
            deviceFailureReasonFor("transfer_failed"),
        )
        assertEquals(
            "The download stopped before it finished.",
            deviceFailureReasonFor("incomplete_file"),
        )
        assertEquals(
            "Could not save on this phone. Check phone space and try again.",
            deviceFailureReasonFor("save_failed"),
        )
        assertEquals(
            "Live TV can't be saved as a download.",
            deviceFailureReasonFor("not_vod"),
        )
        assertNull(deviceFailureReasonFor("something_new"))
        assertNull(deviceFailureReasonFor(null))
        // A raw backend string is not a kind: it maps to nothing, so the
        // generic line stands alone rather than leaking it.
        assertNull(deviceFailureReasonFor("HTTP 404"))
        assertNull(deviceFailureReasonFor("Unexpected content type: text/html"))
    }

    // DL-6 (7 Dec 2026): the removal notice names the title the row
    // carried, so the viewer can tell which download went — and an
    // untitled row never announces "Removed Untitled download."

    @Test
    fun `removal notice names the removed title`() {
        assertEquals(
            "Removed Final Destination.",
            removedDownloadMessage("Final Destination", "720p HD"),
        )
    }

    @Test
    fun `removal notice never names an untitled row`() {
        assertEquals("Download removed.", removedDownloadMessage("", "720p HD"))
        assertEquals("Download removed.", removedDownloadMessage("Video", "720p HD"))
        assertEquals("Download removed.", removedDownloadMessage("720p HD", "720p HD"))
    }

    // ── 7 Dec 2026 (build 2817): a preview never renders a row ─────────
    //
    // The player seeds bytes ahead of the playhead as an AUTO_PREVIEW keep;
    // the contract says it must never produce a Downloads row. Nothing
    // enforced it, so the Auto tap's preview keep showed up as a phantom
    // "Standard" row after a force-stop and relaunch. A promoted keep is
    // USER_REQUESTED, so it still shows.

    private fun keepTask(priority: CachePriority) = CacheTaskEntity(
        sourceKey = "test",
        releaseId = 1,
        linkKind = "direct",
        currentUrl = "https://example.invalid/file",
        title = "Toy Story 5",
        printLabel = "Standard",
        priority = priority.name,
    )

    @Test
    fun `an auto-preview keep never renders a downloads row`() {
        assertFalse(shouldShowKeepRow(keepTask(CachePriority.AUTO_PREVIEW)))
    }

    @Test
    fun `a user-requested keep still renders a downloads row`() {
        assertTrue(shouldShowKeepRow(keepTask(CachePriority.USER_REQUESTED)))
    }
}
