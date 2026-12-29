package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.components.downloadTimeText
import com.raddstream.app.viewmodel.DownloadsUiState
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.QualitySheetRow
import com.raddstream.app.viewmodel.KeptItem
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lane C3 (24 Dec 2026): honest extras — size/time/free-space/totals, never invented. */
class QualityCardsHonestExtrasTest {

    @Test fun timeOnlyFromMeasuredSpeed() {
        assertEquals("~9 min at your speed", downloadTimeText(540_000_000L, 1_000_000L))
        assertEquals("~1 min at your speed", downloadTimeText(30_000_000L, 1_000_000L))
        assertNull(downloadTimeText(540_000_000L, 0L))
        assertNull(downloadTimeText(null, 1_000_000L))
        assertNull(downloadTimeText(513L, 1_000_000L))
    }

    @Test fun freeSpaceStripRealOrChecking() {
        assertEquals("Phone space checking…", freeSpaceStripText(null, 1_000_000_000L))
        assertEquals("8.0 GB free on phone", freeSpaceStripText(8_000_000_000L, 1_200_000_000L))
        assertEquals(
            "500 MB free on phone · not enough for ≈ 1.2 GB",
            freeSpaceStripText(500_000_000L, 1_200_000_000L),
        )
        assertEquals("8.0 GB free on phone", freeSpaceStripText(8_000_000_000L, null))
    }

    @Test fun seasonButtonLiveTotalOrChecking() {
        assertEquals("Select episodes to continue", seasonSelectButtonText(0, emptyList()))
        assertEquals(
            "Download 2 episodes · ≈ 1.1 GB",
            seasonSelectButtonText(2, listOf(500_000_000L, 600_000_000L)),
        )
        // Lane B: partial named as partial, never eternal checking.
        assertEquals(
            "Download 2 episodes · ≈ 500 MB known · size for 1 of 2 episodes",
            seasonSelectButtonText(2, listOf(500_000_000L, null)),
        )
        assertEquals(
            "Download 2 episodes · Size shown while saving",
            seasonSelectButtonText(2, listOf(null, null)),
        )
        assertEquals("≈ 600 MB", seasonEpisodeSizeText(600_000_000L))
        assertEquals("Size shown while saving", seasonEpisodeSizeText(null))
    }

    @Test fun wholeSeasonChipDetailRepricesHonestly() {
        // Chip band + repriced total on the card; Wi-Fi note kept.
        assertEquals(
            "10 of 12 episodes · 720p · ≈ 1.8 GB · Wi-Fi only",
            wholeSeasonChipDetail(10, 12, "720p", 1_800_000_000L, wifiOnly = true),
        )
        // No known size: honest words, no invented number.
        assertEquals(
            "12 episodes · 480p · Size shown while saving",
            wholeSeasonChipDetail(12, 12, "480p", null, wifiOnly = false),
        )
        // Lane B partial: known bytes + size for N of M episodes.
        assertEquals(
            "12 episodes · 720p · ≈ 1.8 GB known · size for 3 of 12 episodes",
            wholeSeasonChipDetail(
                12, 12, "720p", null, wifiOnly = false,
                knownSizeBytes = 1_800_000_000L, knownSizeCount = 3,
            ),
        )
        assertEquals(
            "1 episode · 1080p · ≈ 2.0 GB",
            wholeSeasonChipDetail(1, 1, "1080p", 2_000_000_000L, wifiOnly = false),
        )
    }

    private fun print(
        id: Int,
        sizeBytes: Long?,
        coverage: CoverageType = CoverageType.SINGLE_EPISODE,
        from: Int? = null,
        to: Int? = null,
    ) = RankedPrint(
        releaseId = id,
        rawTitle = "720p copy",
        descriptor = ReleaseLabelParsing.describe(releaseTitle = "A Show", quality = "720p"),
        languages = emptyList(),
        sizeBytes = sizeBytes,
        coverage = coverage,
        season = 1,
        episodeFrom = from,
        episodeTo = to,
        links = listOf(
            RankedLink(
                streamId = "h-$id", linkId = null, health = LinkState.ACTIVE,
                ephemeral = false, resumable = true, playUrl = "http://127.0.0.1/x",
                label = "Standard", kind = "direct", playability = Playability.BOTH, score = 100,
            ),
        ),
    )

    @Test fun episodeSizeNeverBorrowsSeasonPack() {
        val episode = EpisodeGroup(
            season = 1, numberWithinSeason = 1, absoluteNumber = 1, title = "E1",
            prints = listOf(
                print(1, 18_000_000_000L, CoverageType.SEASON_PACK),
                print(2, 600_000_000L),
            ),
        )
        assertEquals(600_000_000L, episodeSelectSizeBytes(episode))
        val packOnly = episode.copy(prints = listOf(print(3, 18_000_000_000L, CoverageType.SEASON_PACK)))
        assertNull(episodeSelectSizeBytes(packOnly))
        val rangeOnly = episode.copy(prints = listOf(print(4, 2_000_000_000L, CoverageType.EPISODE_RANGE, 1, 4)))
        assertNull(episodeSelectSizeBytes(rangeOnly))
    }

    @Test fun playerBadgesMatchDetailCards() {
        assertEquals("RECOMMENDED", playerQualityBadge(isAuto = true, bandLabel = "auto"))
        // APK4503: badge only when Save Data capped Auto on mobile.
        assertEquals("DATA_SAVER", playerQualityBadge(isAuto = false, bandLabel = "480P", dataSaver = true, cappedStart = true, onWifi = false))
        assertNull(playerQualityBadge(isAuto = false, bandLabel = "480P"))
        assertNull(playerQualityBadge(isAuto = false, bandLabel = "720P"))
    }

    @Test fun pausableCountOnlyMovingRows() {
        fun keep(id: String, state: KeepState) = KeptItem(
            id = id, title = "T$id", printLabel = "720p",
            bytesDownloaded = 0L, bytesTotal = 0L, state = state, expiresAtMillis = null,
        )
        val state = DownloadsUiState(
            items = listOf(
                keep("1", KeepState.DOWNLOADING),
                keep("2", KeepState.QUEUED),
                keep("3", KeepState.READY),
                keep("4", KeepState.PAUSED),
            ),
        )
        assertEquals(2, pausableDownloadCount(state))
    }

    @Test fun pausableCountMergedBothRowCountsOnce() {
        // One download saved both ways paints ONE merged row; its two
        // active halves alone must not paint Pause all (>= 2 gate).
        val scope = DownloadScope(season = 1, episode = 1, postId = 42)
        val state = DownloadsUiState(
            deviceDownloads = listOf(
                DeviceDownload(
                    id = "d1", title = "Poison", printLabel = "720p",
                    state = DeviceDownloadState.DOWNLOADING,
                    bytesDownloaded = 10L, bytesTotal = 100L, localUri = null,
                    mimeType = "video/mp4", fileName = "p.mp4",
                    handle = "h1", band = "720P", scope = scope,
                ),
            ),
            items = listOf(
                KeptItem(
                    id = "7", title = "Poison", printLabel = "720p",
                    bytesDownloaded = 10L, bytesTotal = 100L,
                    state = KeepState.DOWNLOADING, expiresAtMillis = null,
                    streamHandle = "h1", scope = scope, band = "720p",
                ),
            ),
        )
        assertEquals(1, state.allDownloads.size)
        assertEquals(1, pausableDownloadCount(state))
    }

    private fun option(
        band: String,
        audio: List<String>,
        subtitles: List<String> = emptyList(),
    ) = QualityOption(
        band = band, title = band, streamId = "h-$band-$audio",
        playUrl = null, sizeBytes = 1_800_000_000L,
        backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1,
        audioLanguages = audio, subtitleLanguages = subtitles,
        isProviderPage = false,
    )

    private fun row(
        band: String,
        audio: List<String>,
        subtitles: List<String> = emptyList(),
        recommended: Boolean = false,
        locked: Boolean = false,
    ) = QualitySheetRow(
        band = band, title = band, sizeLine = "1.8 GB",
        dataPerHour = null, bestFor = null, copiesNote = null,
        isAuto = false, isRecommended = recommended,
        isLocked = locked, isDead = false, isHls = false,
        isProviderPage = false, downloadNote = null,
        option = option(band, audio, subtitles),
    )

    @Test fun movieDownloadLanguageMustMatchSameCopy() {
        val hindi720 = row("720p", listOf("hindi"))
        val english1080 = row("1080p", listOf("english"), listOf("english"))
        val rows = listOf(english1080, hindi720)
        val hindi = DetailLanguageChip("Hindi", "hindi")
        val english = DetailLanguageChip("English", "english")
        // Picked band + audio name the same copy, never fallback:
        // a known different-language copy never downloads silently.
        assertEquals(hindi720, movieDownloadSelectedRow(rows, "720p", hindi))
        assertNull(movieDownloadSelectedRow(rows, "1080p", hindi))
        assertEquals(english1080, movieDownloadSelectedRow(rows, "1080p", english))
        assertNull(movieDownloadSelectedRow(rows, "720p", english))
        // Unknown inside audio cannot disprove the pick.
        val unknown = row("720p", emptyList())
        assertEquals(unknown, movieDownloadSelectedRow(listOf(unknown), "720p", hindi))
        // Auto takes recommended row in the picked language.
        val recommended = row("720p", listOf("hindi"), recommended = true)
        assertEquals(
            recommended,
            movieDownloadSelectedRow(listOf(english1080, recommended), null, hindi),
        )
    }

    @Test fun movieDownloadFooterNamesLanguageQualitySize() {
        assertEquals(
            "\u21e9 Start Download \u00b7 Hindi \u00b7 720p \u00b7 1.8 GB",
            movieDownloadFooterText("Hindi", "720p", 1_800_000_000L),
        )
        // Unknown size never invented; footer says when it shows.
        assertEquals(
            "\u21e9 Start Download \u00b7 Original \u00b7 Auto \u00b7 Size shown while saving",
            movieDownloadFooterText("Original", "Auto", null),
        )
    }

    @Test fun seasonEpisodeSizeNeverBorrowsHigherBandPrint() {
        // Chips price the sheet: an episode with no proven 480p
        // size reads unknown, never its ~900 MB best print.
        assertNull(
            seasonEpisodeChipSizeBytes(
                bandSizes = emptyMap(), effectiveBand = "480p",
                hasSeasonBands = true, fallbackBytes = 900_000_000L,
            ),
        )
        assertEquals(
            300_000_000L,
            seasonEpisodeChipSizeBytes(
                bandSizes = mapOf("480p" to 300_000_000L),
                effectiveBand = "480p", hasSeasonBands = true,
                fallbackBytes = 900_000_000L,
            ),
        )
        // Guide-only season (no chips): fallback stands.
        assertEquals(
            900_000_000L,
            seasonEpisodeChipSizeBytes(
                bandSizes = emptyMap(), effectiveBand = null,
                hasSeasonBands = false, fallbackBytes = 900_000_000L,
            ),
        )
    }

    @Test fun seasonTotalsNamePartialAsPartial() {
        assertEquals(
            "Total \u2248 6.6 GB",
            seasonDownloadTotalText(6_600_000_000L, 8, 8),
        )
        assertEquals(
            "\u2248 4.8 GB known \u00b7 size for 6 of 8 episodes",
            seasonDownloadTotalText(4_800_000_000L, 6, 8),
        )
        assertNull(seasonDownloadTotalText(null, 0, 8))
        assertEquals(
            "\u2248 6.6 GB",
            seasonDownloadScopeTotalText(6_600_000_000L, 8, 8),
        )
        assertEquals(
            "\u2248 4.8 GB known (6/8 sizes)",
            seasonDownloadScopeTotalText(4_800_000_000L, 6, 8),
        )
    }

    @Test fun downloadSheetOpensOnFreeBandWhenRecommendedLocked() {
        assertEquals(
            "720p",
            seasonDownloadAutoBand(
                listOf("1080p", "720p", "480p"), "1080p",
                lockedBands = setOf("1080p"),
            ),
        )
        assertEquals(
            "480p",
            seasonDownloadAutoBand(
                listOf("1080p", "720p", "480p"), "480p",
                lockedBands = setOf("1080p"),
            ),
        )
        val locked1080 = row("1080p", listOf("hindi"), recommended = true)
        val free720 = row("720p", listOf("hindi"))
        val free480 = row("480p", listOf("hindi"))
        val rows = listOf(locked1080, free720, free480)
        // Movie: recommended locked by policy -> best free opens.
        assertEquals(
            "720p",
            movieDownloadInitialBand(rows, lockedBands = setOf("1080p")),
        )
        // Batch: remembered 720p cap opens, not the 1080p cap.
        assertEquals(
            "720p",
            movieDownloadInitialBand(rows, preferredBand = "720p"),
        )
        assertEquals(
            "480p",
            movieDownloadInitialBand(rows, preferredBand = "540p"),
        )
        // Auto selection also steps to the free same-language copy.
        assertEquals(
            free720,
            movieDownloadSelectedRow(
                rows, null, DetailLanguageChip("Hindi", "hindi"),
                lockedBands = setOf("1080p"),
            ),
        )
    }

    @Test fun batchFooterNamesCountQualityTotal() {
        assertEquals(
            "\u21e9 Download 8 episodes \u00b7 720p \u00b7 \u2248 6.6 GB",
            batchDownloadFooterText(8, "720p", 6_600_000_000L),
        )
        assertEquals(
            "\u21e9 Download 1 episode \u00b7 480p \u00b7 Size shown while saving",
            batchDownloadFooterText(1, "480p", null),
        )
    }

    @Test fun seasonScopeCardsFollowTickedSet() {
        assertEquals("whole", seasonScopeForSelection(setOf(1, 2, 3), 2, setOf(1, 2, 3)))
        assertEquals("this", seasonScopeForSelection(setOf(2), 2, setOf(1, 2, 3)))
        assertEquals("custom", seasonScopeForSelection(setOf(1, 3), 2, setOf(1, 2, 3)))
        assertEquals("custom", seasonScopeForSelection(emptySet(), 2, setOf(1, 2, 3)))
    }
}
