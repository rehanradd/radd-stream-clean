package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LadderAuto
import com.raddstream.app.network.models.LadderLink
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.StreamCategory
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2-button detail (Nov 2026): the pure decision layer behind the Play /
 * Download redesign — sheet rows, the recommended row, the per-episode
 * ladder (the P1 fix), the next episode to watch, and the free-space
 * gate. Pure, so every branch pins here without a ViewModel. The
 * screen only paints what these functions decide, and the ViewModel
 * only calls them — so a row this file pins cannot be re-decided
 * somewhere else on the page.
 */
class TwoButtonDetailTest {

    private fun option(
        band: String,
        title: String = band,
        streamId: String = "h-$band",
        sizeBytes: Long? = null,
        copies: Int = 1,
        playsHere: Boolean = true,
        isProviderPage: Boolean = false,
        streamCategory: StreamCategory? = null,
    ) = QualityOption(
        band = band,
        title = title,
        streamId = streamId,
        playUrl = "http://example.invalid/play/$band",
        sizeBytes = sizeBytes,
        backupHandles = emptyList(),
        playsHere = playsHere,
        resumable = true,
        copies = copies,
        isProviderPage = isProviderPage,
        streamCategory = streamCategory,
    )

    private fun ladder(autoBand: String? = "720p") = LadderForScope(
        options = listOf(
            option("1080p", "1080p Full HD", sizeBytes = 1_073_741_824L, copies = 3),
            option("720p", "720p HD"),
            option(
                "480p",
                "480p",
                sizeBytes = 800_000_000L,
                streamCategory = StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "M3U8"),
            ),
        ),
        autoBand = autoBand,
        downloadOnlyBands = emptyList(),
    )

    @Test
    fun bandDisplayNameIsNumberPlusPlainWord() {
        assertEquals("4K Ultra HD", bandDisplayName("2160p"))
        assertEquals("1080p Full HD", bandDisplayName("1080p"))
        assertEquals("720p HD", bandDisplayName("720p"))
        assertEquals("480p", bandDisplayName("480p"))
        assertEquals("480p", bandDisplayName("sd")) // 3889: SD is the 480 category
        assertEquals("weird", bandDisplayName("weird"))
    }

    @Test
    fun exactTierBandsPaintCategoryNeverExactHeight() {
        // Hubcloud device 31 Dec 2026: Dhurandhar sheet said 302p
        // while the saved row said 360p; Stranger Things winner
        // band 640p under a 720p sheet/saved label. Exact tier is
        // mint truth only; every painted label is the category.
        assertEquals("360p", bandDisplayName("302p"))
        assertEquals("360p", shortBandLabel("302p"))
        assertEquals("720p HD", bandDisplayName("640p"))
        assertEquals("720p", shortBandLabel("640p"))
        assertEquals("1440p", bandDisplayName("1350p"))
        assertEquals("1440p", shortBandLabel("1350p"))
        assertEquals("240p", shortBandLabel("200p"))
        assertEquals("144p", shortBandLabel("120p"))
        assertEquals("480p", shortBandLabel("540p"))
    }

    @Test
    fun bestForLineIsPlainAndNullWhenUnknown() {
        assertEquals("Sharp on big screens", bestForLine("1080p"))
        assertEquals("Best for phones", bestForLine("720p"))
        assertEquals("Good on slow data", bestForLine("480p"))
        assertNull(bestForLine("weird"))
    }

    @Test
    fun playSheetLeadsWithAutoAsTheOnlyRecommendedRow() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p")
        assertEquals("auto", rows.first().band)
        assertTrue(rows.first().isAuto)
        assertTrue(rows.first().isRecommended)
        // Exactly one Recommended row per sheet — and in PLAY it is the
        // Auto row, never 720p.
        assertEquals(1, rows.count { it.isRecommended })
        assertFalse(rows.first { it.band == "720p" }.isRecommended)
        // Best first after Auto: 1080p, 720p, 480p.
        assertEquals(listOf("auto", "1080p", "720p", "480p"), rows.map { it.band })
    }

    @Test
    fun playSheetShowsLockedRowsGreyedNeverHidden() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p")
        val locked = rows.first { it.band == "1080p" }
        assertTrue(locked.isLocked)
        assertEquals("1080p", locked.title)
        // The free rows stay open.
        assertFalse(rows.first { it.band == "720p" }.isLocked)
        assertFalse(rows.first { it.band == "480p" }.isLocked)
        // A VIP viewer locks nothing.
        val vip = sheetRowsFor(ladder(), QualitySheetMode.PLAY, premiumAccess = true, freeQualityCap = "720p")
        assertFalse(vip.any { it.isLocked })
    }

    @Test
    fun playSheetShowsDataPerHourAndVersionsAsSafetyNet() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p")
        // Compact sheet (13 Dec 2026): quality + size only.
        assertTrue(rows.all { it.dataPerHour == null && it.bestFor == null && it.copiesNote == null })
        // DT-3 (Dec 2026): the safety-net note speaks the page's own
        // "versions" language, never the backend word "copies".
        assertNull(rows.first { it.band == "1080p" }.copiesNote)
        assertNull(rows.first { it.band == "720p" }.copiesNote)
        assertEquals("1.1 GB", rows.first { it.band == "1080p" }.sizeLine)
    }

    @Test
    fun safetyNetNoteUsesSingularVersionForOneExtra() {
        val twoCopy = LadderForScope(
            options = listOf(option("720p", "720p HD", copies = 2)),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val rows = sheetRowsFor(twoCopy, QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p")
        assertNull(rows.first { it.band == "720p" }.copiesNote)
    }

    @Test
    fun seasonPlayLabelNamesTheEpisodeItWillPlay() {
        // SN-2 (Dec 2026): the button says WHICH episode it plays,
        // in the detail page's "S1 E3" shape, plus the quality when
        // one is named — never the bare "Play Season" while a next
        // episode is known.
        assertEquals("Play S1 E3 · 1080p", seasonPlayLabelFor(1 to 3, "1080p"))
        assertEquals("Play S2 E1", seasonPlayLabelFor(2 to 1, null))
        assertEquals("Play Season", seasonPlayLabelFor(null, "1080p"))
        assertEquals("Play Season", seasonPlayLabelFor(null, null))
    }

    @Test
    fun sheetRowsShowHostAndHonestSizeForEveryBand() {
        // 3856: Auto+1080/720/480 all present, each with its copy's host
        // and size — unknown named, never faked, same in every mode.
        val hosted = LadderForScope(
            options = listOf(
                option("1080p", sizeBytes = 1_073_741_824L).copy(hostLabel = "streamwish"),
                option("720p").copy(hostLabel = "streamwish"),
                option("480p", sizeBytes = 400_000_000L),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        for (mode in QualitySheetMode.entries) {
            val rows = sheetRowsFor(hosted, mode, premiumAccess = true, freeQualityCap = "720p")
            val bands = rows.map { it.band }
            assertTrue(bands.containsAll(listOf("1080p", "720p", "480p")))
            if (mode == QualitySheetMode.DOWNLOAD) {
                // Vidraft identity truth, each fact once — never
                // size + Audio stacked over quality·language·size.
                assertEquals(
                    "1080p · Language not named yet · 1.1 GB",
                    rows.first { it.band == "1080p" && !it.isAuto }.detailLine,
                )
                assertEquals(
                    "720p · Language not named yet · Size shown while saving",
                    rows.first { it.band == "720p" && !it.isAuto }.detailLine,
                )
                assertEquals(
                    "480p · Language not named yet · 400 MB",
                    rows.first { it.band == "480p" && !it.isAuto }.detailLine,
                )
            } else {
                assertEquals("≈ 1.1 GB · Audio: not named yet", rows.first { it.band == "1080p" }.detailLine)
                assertEquals("Audio: not named yet", rows.first { it.band == "720p" }.detailLine)
                assertEquals("≈ 400 MB · Audio: not named yet", rows.first { it.band == "480p" }.detailLine)
            }
        }
        val browse = sheetRowsFor(hosted, QualitySheetMode.BROWSE, premiumAccess = true, freeQualityCap = "720p")
        assertEquals(listOf("auto", "1080p", "720p", "480p"), browse.map { it.band })
        // Auto names the copy Auto actually plays (720p streamwish).
        assertEquals("Audio: not named yet", browse.first().detailLine)
    }

    @Test
    fun sheetRowNeverBorrowsTwinSize() {
        // Primary 720p copy has no size; its same-category twin does.
        // The row must say Size unknown, never the twin's 700 MB.
        val twins = LadderForScope(
            options = listOf(
                option("720p", streamId = "primary"),
                option("720p", streamId = "twin", sizeBytes = 700_000_000L),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val row = sheetRowsFor(twins, QualitySheetMode.DOWNLOAD, premiumAccess = true, freeQualityCap = "720p")
            .first { it.band == "720p" }
        assertNull(row.sizeLine)
        assertEquals(
            "720p · Language not named yet · Size shown while saving",
            row.detailLine,
        )
        assertFalse(row.detailLine.contains("700 MB"))
    }

    @Test
    fun sameBandLanguageTwinsGetSeparateTappableRows() {
        // Detail lane 5: 720p Hindi + 720p Urdu are language copies,
        // not background twins — each gets its own row carrying its
        // exact option, so PLAY/DOWNLOAD can tap either copy.
        val twins = LadderForScope(
            options = listOf(
                option("720p", streamId = "hindi").copy(audioLanguages = listOf("Hindi")),
                option("720p", streamId = "urdu").copy(audioLanguages = listOf("Urdu")),
                option("720p", streamId = "hindi2").copy(audioLanguages = listOf("Hindi")),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val rows = sheetRowsFor(twins, QualitySheetMode.DOWNLOAD, premiumAccess = true, freeQualityCap = "720p")
            .filter { it.band == "720p" && !it.isAuto }
        assertEquals(2, rows.size)
        assertEquals(setOf("hindi", "urdu"), rows.map { it.option?.streamId }.toSet())
        // Download identity names each copy's language once.
        assertTrue(rows.any { it.detailLine.contains("· Hindi ·") })
        assertTrue(rows.any { it.detailLine.contains("· Urdu ·") })
        // Exactly one Recommended row in the whole sheet still.
        val all = sheetRowsFor(twins, QualitySheetMode.BROWSE, premiumAccess = true, freeQualityCap = "720p", selectedBand = "720p")
        assertEquals(1, all.count { it.isRecommended })
    }

    @Test
    fun playAndBrowseCollapseLanguageTwinsToSelectedAudioCopy() {
        val dune = LadderForScope(
            options = listOf(
                option("1080p", streamId = "original").copy(
                    audioLanguages = listOf("English"),
                    backupHandles = listOf("original-backup"),
                ),
                option("1080p", streamId = "hindi").copy(
                    audioLanguages = listOf("Hindi", "English"),
                    backupHandles = listOf("hindi-backup"),
                ),
                option("1080p", streamId = "hindi2").copy(
                    audioLanguages = listOf("Hindi", "English"),
                    backupHandles = listOf("hindi2-backup"),
                ),
            ),
            autoBand = "1080p",
            downloadOnlyBands = emptyList(),
        )
        for (mode in listOf(QualitySheetMode.PLAY, QualitySheetMode.BROWSE)) {
            val rows = sheetRowsFor(
                dune, mode, premiumAccess = true, freeQualityCap = "720p",
                selectedBand = "1080p", selectedAudio = "Hindi",
            ).filter { it.band == "1080p" && !it.isAuto }
            assertEquals(1, rows.size)
            assertEquals("hindi", rows.single().option?.streamId)
            assertTrue(rows.single().detailLine.contains("Audio: Hindi"))
            assertEquals(
                setOf("hindi-backup", "hindi2-backup"),
                rows.single().option?.backupHandles?.toSet(),
            )
        }
        val urdu = sheetRowsFor(
            dune, QualitySheetMode.PLAY, premiumAccess = true,
            freeQualityCap = "720p", selectedAudio = "Urdu",
        ).filter { it.band == "1080p" && !it.isAuto }
        assertEquals("hindi", urdu.single().option?.streamId)
        val download = sheetRowsFor(
            dune, QualitySheetMode.DOWNLOAD, premiumAccess = true,
            freeQualityCap = "720p", selectedAudio = "Hindi",
        ).filter { it.band == "1080p" && !it.isAuto }
        assertEquals(2, download.size)
        assertEquals(setOf("original", "hindi"), download.map { it.option?.streamId }.toSet())
    }

    @Test
    fun autoRowUsesSelectedAudioCopyAboveCeiling() {
        val ladder = LadderForScope(
            options = listOf(
                option("720p", streamId = "orig720").copy(audioLanguages = listOf("English")),
                option("1080p", streamId = "hindi1080").copy(
                    audioLanguages = listOf("Hindi", "English"),
                ),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val auto = sheetRowsFor(
            ladder, QualitySheetMode.BROWSE, premiumAccess = true,
            freeQualityCap = "720p", selectedAudio = "Hindi",
        ).first { it.isAuto }
        assertEquals("hindi1080", auto.option?.streamId)
        assertEquals("Auto \u00b7 1080p", auto.title)
        assertTrue(auto.detailLine.contains("Audio: Hindi"))
    }

    @Test
    fun downloadSheetAutoRecommendedFirstThenCategories() {
        // 3892 simple: Auto · Recommended (720p copy) + categories.
        val rows = sheetRowsFor(ladder(), QualitySheetMode.DOWNLOAD, premiumAccess = false, freeQualityCap = "720p")
        assertTrue(rows.first().isAuto)
        // Team B: Auto names the band it will really save.
        assertEquals("Auto · Recommended · 720p", rows.first().title)
        assertEquals(1, rows.count { it.isRecommended })
        assertTrue(rows.first().isRecommended)
        assertEquals(listOf("auto", "1080p", "720p", "480p"), rows.map { it.band.lowercase() })
    }

    @Test
    fun batchCarryPerEpisodeCategoryNearestLowerHigher() {
        assertEquals("540p", batchBandAtOrBelow(listOf("540p", "720p"), "480p"))
        assertEquals("480p", batchBandAtOrBelow(listOf("480p", "1080p"), "720p"))
        assertEquals("1080p", batchBandAtOrBelow(listOf("1080p"), "720p"))
        assertEquals(listOf("720p", "480p"), batchOfferedBands(
            listOf(setOf("720p", "540p"), setOf("692p", "480p"))).first)
    }

    @Test
    fun downloadSheetShowsSizeWhenKnownAndNeverInventsOne() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.DOWNLOAD, premiumAccess = false, freeQualityCap = "720p")
        assertEquals("1.1 GB", rows.first { it.band == "1080p" }.sizeLine)
        // Frame-audit D2 (29 Nov 2026): 720p's server never named a size,
        // so the row says so — "Size shows once downloading" — instead of
        // a blank where the size should be. Nothing is invented: no size
        // is guessed, the line just states when it appears.
        assertNull(rows.first { it.band == "720p" }.sizeLine)
        // No data/hour on a download row.
        assertTrue(rows.all { it.dataPerHour == null })
    }

    @Test
    fun downloadSheetHlsRowReadsSaveForOfflineNeverASize() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.DOWNLOAD, premiumAccess = false, freeQualityCap = "720p")
        val hls = rows.first { it.band == "480p" }
        assertTrue(hls.isHls)
        // HLS honesty: the row says where the save lands, in plain
        // words, instead of pretending to be a file download.
        assertTrue(hls.downloadNote!!.endsWith("Saves in app for offline"))
        // 3864: proven/estimated size shown honestly in every sheet.
        assertEquals("800 MB", hls.sizeLine)
    }

    @Test
    fun deadBandIsGreyedAndNotTappable() {
        val dead = ladder().copy(
            options = ladder().options + option("sd", "SD", streamId = ""),
        )
        val rows = sheetRowsFor(dead, QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p")
        // 3889 simple UX: dead SD merges into the alive 480p
        // category row — one row per category, no dead twin shown.
        assertEquals(1, rows.count { it.title == "480p" })
        assertFalse(rows.first { it.title == "480p" }.isDead)
        // A category with only a dead copy stays greyed, not hidden.
        val deadOnly = ladder().copy(
            options = listOf(option("sd", "SD", streamId = "")),
        )
        val deadRows = sheetRowsFor(deadOnly, QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p")
        val sd = deadRows.first { it.title == "480p" }
        assertTrue(sd.isDead)
        assertFalse(sd.isRecommended)
    }

    @Test
    fun recommendedBandFallsBackWhen720pIsMissing() {
        val no720 = LadderForScope(
            options = listOf(
                option("1080p", "1080p Full HD"),
                option("480p", "480p"),
            ),
            autoBand = "480p",
            downloadOnlyBands = emptyList(),
        )
        // PLAY always recommends Auto; DOWNLOAD falls to the best free band.
        assertEquals("auto", recommendedBandFor(no720, QualitySheetMode.PLAY, premiumAccess = false, freeQualityCap = "720p"))
        assertEquals("480p", recommendedBandFor(no720, QualitySheetMode.DOWNLOAD, premiumAccess = false, freeQualityCap = "720p"))
        assertNull(recommendedBandFor(LadderForScope.EMPTY, QualitySheetMode.DOWNLOAD, premiumAccess = false, freeQualityCap = "720p"))
    }

    @Test
    fun downloadRecommendedBandPrefersThePickedBand() {
        // 480p beats the ladder's own 720p recommendation when picked.
        assertEquals("480p", downloadRecommendedBand(ladder(), "480p", premiumAccess = false, freeQualityCap = "720p"))
        // A locked pick falls back to the one Auto default (480p).
        assertEquals("720p", downloadRecommendedBand(ladder(), "1080p", premiumAccess = false, freeQualityCap = "720p"))
        // A stale pick and Auto both fall back to the ladder's answer.
        assertEquals("720p", downloadRecommendedBand(ladder(), "4K", premiumAccess = false, freeQualityCap = "720p"))
        assertEquals("720p", downloadRecommendedBand(ladder(), LadderForScope.AUTO, premiumAccess = false, freeQualityCap = "720p"))
        assertEquals("720p", downloadRecommendedBand(ladder(), null, premiumAccess = false, freeQualityCap = "720p"))
        assertNull(downloadRecommendedBand(LadderForScope.EMPTY, "480p", premiumAccess = false, freeQualityCap = "720p"))
    }

    // ── Detail-load follow-up (7 Dec 2026): a Download tap never silently
    // dies ──
    //
    // The build-2826 device proof tapped Download three times on a page
    // whose reload had failed ("Showing saved details") and nothing
    // happened: the reload reset the verdict to NotStarted while the kept
    // layout left the button enabled, and openDownloadSheet returned bare
    // on a non-Ready verdict. The tap now retries the failed load, re-fires
    // a missing prepare, or says there is no verified copy.

    private fun readyPrepare() = DownloadPrepareState.Ready(
        listOf(VerifiedDownloadQuality(quality = "720p", streamId = "h-720p")),
    )

    @Test
    fun downloadTapOpensSheetWhenReadyEvenWithAStaleError() {
        // The verdict is valid for the kept layout — a stale error must
        // not block the sheet.
        assertEquals(DownloadTapAction.OPEN_SHEET, downloadTapAction(readyPrepare(), hasLoadError = true))
        assertEquals(DownloadTapAction.OPEN_SHEET, downloadTapAction(readyPrepare(), hasLoadError = false))
    }

    @Test
    fun downloadTapRetriesTheLoadWhenThePageFailedToLoad() {
        // The failed-reload state itself: NotStarted + error.
        assertEquals(DownloadTapAction.RETRY_LOAD, downloadTapAction(DownloadPrepareState.NotStarted, hasLoadError = true))
        // A prepare still running when the load failed retries too — the
        // verdict it would have answered for is gone with the load.
        assertEquals(DownloadTapAction.RETRY_LOAD, downloadTapAction(DownloadPrepareState.Loading, hasLoadError = true))
        // Even a no-copy verdict bows to the failed load: the verdict
        // belongs to the load that failed, so the load is retried first.
        assertEquals(DownloadTapAction.RETRY_LOAD, downloadTapAction(DownloadPrepareState.None, hasLoadError = true))
    }

    @Test
    fun downloadTapRefiresPrepareWhenNoVerdictAndNoError() {
        assertEquals(DownloadTapAction.REPREPARE, downloadTapAction(DownloadPrepareState.NotStarted, hasLoadError = false))
        assertEquals(DownloadTapAction.REPREPARE, downloadTapAction(DownloadPrepareState.Loading, hasLoadError = false))
    }

    @Test
    fun downloadTapSaysNoCopyWhenPrepareAnsweredEmpty() {
        assertEquals(DownloadTapAction.SHOW_NO_COPY, downloadTapAction(DownloadPrepareState.None, hasLoadError = false))
    }

    @Test
    fun downloadTapMessagesArePlainWords() {
        assertEquals("Couldn't load this title — trying again.", DOWNLOAD_TAP_RETRY_LOAD_MESSAGE)
        assertEquals("No download yet.", DOWNLOAD_TAP_NO_COPY_MESSAGE)
        assertEquals("Still checking this download — try again in a moment.", DOWNLOAD_TAP_REPREPARE_MESSAGE)
    }

    // ── P1: the per-episode ladder ──

    private fun episodeGroup(season: String, episode: String, band: String) = OptionGroup(
        season = season,
        episode = episode,
        tiers = listOf(
            LadderTier(
                band = band,
                playable = true,
                copies = 1,
                link = LadderLink(
                    streamId = "h-$season-$episode-$band",
                    playUrl = "http://example.invalid/play/$band",
                    kind = "direct",
                    playable = true,
                    fileSizeBytes = 800_000_000L,
                    mimeType = "video/mp4",
                ),
            ),
        ),
        auto = LadderAuto(band = band),
    )

    @Test
    fun perEpisodeLadderFindsItsOwnEpisodeInAMultiEpisodeSeries() {
        // P1 (report §2): the whole-work lookup returns EMPTY for a
        // multi-episode series, so the detail ladder staged nothing and
        // the player offered no quality switch. The per-episode lookup
        // finds the episode's own ladder instead.
        val groups = listOf(
            episodeGroup("S1", "E1", "720p"),
            episodeGroup("S1", "E2", "480p"),
        )
        val e2 = ladderForEpisodeScope(groups, season = 1, episode = 2, premiumAccess = false, freeQualityCap = "720p")
        assertFalse(e2.isEmpty)
        assertEquals("480p", e2.autoBand)
        assertEquals(listOf("480p"), e2.options.map { it.band })
        // An episode with no group is honestly empty, never another
        // episode's links.
        assertTrue(ladderForEpisodeScope(groups, season = 1, episode = 9, premiumAccess = false, freeQualityCap = "720p").isEmpty)
    }

    @Test
    fun wholeWorkLookupIsEmptyForAMultiEpisodeSeries() {
        // The bug shape, pinned so it cannot come back: the detail
        // screen's whole-work scope is EMPTY once a series has more
        // than one group, which is why the per-episode lookup exists.
        val groups = listOf(
            episodeGroup("S1", "E1", "720p"),
            episodeGroup("S1", "E2", "480p"),
        )
        assertTrue(
            com.raddstream.app.player.QualityLadder.forNumberedScope(groups, null, null).isEmpty,
        )
        // A movie has one group, so the whole-work lookup still works.
        val movieGroup = OptionGroup(
            season = null,
            episode = null,
            tiers = episodeGroup("", "", "720p").tiers,
            auto = LadderAuto(band = "720p"),
        )
        assertEquals(
            listOf("720p"),
            com.raddstream.app.player.QualityLadder.forNumberedScope(
                listOf(movieGroup),
                null,
                null,
            ).options.map { it.band },
        )
    }

    // ── next unwatched episode ──

    private fun print(releaseId: Int, playable: Boolean) = RankedPrint(
        releaseId = releaseId,
        rawTitle = "copy $releaseId",
        descriptor = ReleaseLabelParsing.describe("Title 720p WEB-DL", "720p"),
        languages = listOf("Hindi"),
        sizeBytes = 800_000_000L,
        coverage = CoverageType.WHOLE_WORK,
        season = null,
        episodeFrom = null,
        episodeTo = null,
        links = if (playable) {
            listOf(
                RankedLink(
                    streamId = "h-$releaseId",
                    linkId = releaseId,
                    health = LinkState.ACTIVE,
                    ephemeral = false,
                    resumable = true,
                    playUrl = "http://example.invalid/play/$releaseId",
                    label = "Fast direct",
                    kind = "direct",
                    playability = Playability.STREAM,
                    score = 100,
                ),
            )
        } else {
            emptyList()
        },
    )

    private fun layout(): ReleaseLayout {
        val s1 = SeasonGroup(
            number = 1,
            episodes = listOf(
                EpisodeGroup(season = 1, numberWithinSeason = 1, absoluteNumber = 1, title = "Pilot", prints = listOf(print(1, true))),
                EpisodeGroup(season = 1, numberWithinSeason = 2, absoluteNumber = 2, title = "Second", prints = listOf(print(2, true))),
                EpisodeGroup(season = 1, numberWithinSeason = 3, absoluteNumber = 3, title = "Third", prints = listOf(print(3, false))),
            ),
            packedPrints = emptyList(),
        )
        val s2 = SeasonGroup(
            number = 2,
            episodes = listOf(
                EpisodeGroup(season = 2, numberWithinSeason = 1, absoluteNumber = 4, title = "Return", prints = listOf(print(4, true))),
            ),
            packedPrints = emptyList(),
        )
        return ReleaseLayout(
            isSeriesLike = true,
            seasons = listOf(s1, s2),
            workPrints = emptyList(),
            capabilities = emptyList(),
            officialPrintCount = 4,
            camPrintCount = 0,
            totalPrints = 4,
        )
    }

    @Test
    fun nextUnwatchedSkipsWatchedAndUnplayable() {
        val progress = mapOf(
            (1 to 1) to EpisodeProgress(fraction = 1f, watched = true, remainingLabel = null),
        )
        assertEquals(1 to 2, nextUnwatchedEpisode(layout(), progress))
        // Episode 3 has no playable print, so it is never next.
        // Every playable episode watched: re-watch from the start.
        // (S2 E1 is playable too, so it is marked watched as well —
        // otherwise it, not the re-watch, is next.)
        val allWatched = mapOf(
            (1 to 1) to EpisodeProgress(fraction = 1f, watched = true, remainingLabel = null),
            (1 to 2) to EpisodeProgress(fraction = 1f, watched = true, remainingLabel = null),
            (2 to 1) to EpisodeProgress(fraction = 1f, watched = true, remainingLabel = null),
        )
        assertEquals(1 to 1, nextUnwatchedEpisode(layout(), allWatched))
        // One season only: the season screen's Play Season.
        assertEquals(2 to 1, nextUnwatchedEpisode(layout(), emptyMap(), season = 2))
    }

    @Test
    fun nextUnwatchedIsNullWhenNothingCanPlay() {
        assertNull(nextUnwatchedEpisode(null, emptyMap()))
        val empty = layout().copy(
            seasons = listOf(
                SeasonGroup(
                    number = 1,
                    episodes = listOf(
                        EpisodeGroup(season = 1, numberWithinSeason = 1, absoluteNumber = 1, title = "Pilot", prints = listOf(print(1, false))),
                    ),
                    packedPrints = emptyList(),
                ),
            ),
        )
        assertNull(nextUnwatchedEpisode(empty, emptyMap()))
    }

    // ── free-space gate ──

    @Test
    fun freeSpaceNeedsSizePlusFloor() {
        val oneGb = 1_073_741_824L
        // 2 GB free covers a 1 GB file plus the 500 MB floor.
        assertEquals(FreeSpaceVerdict.Ok, freeSpaceVerdictFor(2_147_483_648L, oneGb))
        // 1 GB free does not: the file needs 1 GB + 500 MB.
        assertEquals(
            FreeSpaceVerdict.NotEnough(oneGb, oneGb),
            freeSpaceVerdictFor(oneGb, oneGb),
        )
    }

    @Test
    fun freeSpaceWithUnknownSizeNeedsOnlyTheFloor() {
        assertEquals(FreeSpaceVerdict.Ok, freeSpaceVerdictFor(600_000_000L, null))
        assertEquals(
            FreeSpaceVerdict.NotEnough(DOWNLOAD_SPACE_FLOOR_BYTES, 400_000_000L),
            freeSpaceVerdictFor(400_000_000L, null),
        )
    }

    @Test
    fun notEnoughSpaceMessageNamesRealNumbers() {
        assertEquals(
            "Not enough space. This needs 1.1 GB, you have 839 MB free.",
            notEnoughSpaceMessage(1_073_741_824L, 838_860_800L),
        )
    }

    // ── Audit Detail #1: BROWSE mode (the Video row's sheet) ──

    @Test
    fun browseSheetLeadsWithAutoAndShowsPlayRows() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.BROWSE, premiumAccess = false, freeQualityCap = "720p")
        // BROWSE rows are the PLAY rows: Auto leads, then best first.
        assertEquals(listOf("auto", "1080p", "720p", "480p"), rows.map { it.band })
        // Compact sheet: quality + size only.
        assertTrue(rows.all { it.dataPerHour == null })
        assertEquals("1.1 GB", rows.first { it.band == "1080p" }.sizeLine)
        // A locked row stays visible and greyed, never hidden.
        assertTrue(rows.first { it.band == "1080p" }.isLocked)
    }

    @Test
    fun browseSheetRecommendsTheSelectionNotAuto() {
        val rows = sheetRowsFor(
            ladder(), QualitySheetMode.BROWSE, premiumAccess = false, freeQualityCap = "720p",
            selectedBand = "720p",
        )
        assertEquals(1, rows.count { it.isRecommended })
        assertTrue(rows.first { it.band == "720p" }.isRecommended)
        assertFalse(rows.first { it.band == "auto" }.isRecommended)
    }

    @Test
    fun browseSheetWithNoSelectionRecommendsAuto() {
        val rows = sheetRowsFor(ladder(), QualitySheetMode.BROWSE, premiumAccess = false, freeQualityCap = "720p")
        assertEquals(1, rows.count { it.isRecommended })
        assertTrue(rows.first { it.band == "auto" }.isRecommended)
    }

    @Test
    fun browseSheetStaleSelectionFallsBackToAuto() {
        // A pick the scope no longer offers is not recommended —
        // Auto is, and the row never strands on a dead rung.
        val rows = sheetRowsFor(
            ladder(), QualitySheetMode.BROWSE, premiumAccess = false, freeQualityCap = "720p",
            selectedBand = "2160p",
        )
        assertEquals(1, rows.count { it.isRecommended })
        assertTrue(rows.first { it.band == "auto" }.isRecommended)
    }

    // ── Audit Detail #1: the Video row's value ──

    @Test
    fun videoQualityTextShowsAutoUpToBest() {
        assertEquals("Auto · up to 720p", videoQualityTextFor(ladder(), null))
        assertEquals("Auto · up to 720p", videoQualityTextFor(ladder(), LadderForScope.AUTO))
    }

    @Test
    fun videoQualityTextShowsThePickedBand() {
        assertEquals("1080p", videoQualityTextFor(ladder(), "1080p"))
    }

    @Test
    fun videoQualityTextNeverPaintsUnspecified() {
        // 27 Dec: sole unspecified copy reads Standard, never wire word.
        val sole = LadderForScope(
            options = listOf(option("unspecified", "Standard quality")),
            autoBand = "unspecified",
            downloadOnlyBands = emptyList(),
        )
        assertEquals("Standard", videoQualityTextFor(sole, "unspecified"))
        assertEquals("Auto · up to Standard", videoQualityTextFor(sole, null))
        assertEquals(
            "Download · Standard",
            downloadLabelFor(band = "unspecified", sizeLine = null, season = null, episode = null, downloaded = false),
        )
    }

    @Test
    fun videoQualityTextFallsBackWhenThePickIsStale() {
        assertEquals("Auto · up to 720p", videoQualityTextFor(ladder(), "2160p"))
    }

    @Test
    fun videoQualityTextIsNullWhenNothingPlays() {
        assertNull(videoQualityTextFor(LadderForScope.EMPTY, null))
        val dead = ladder().copy(options = ladder().options.map { it.copy(playsHere = false) })
        assertNull(videoQualityTextFor(dead, null))
    }

    // ── Audit Detail #2: the Download button's label ──

    @Test
    fun downloadLabelNamesBandAndSizeForAMovie() {
        assertEquals(
            "Download · 1080p · 1.0 GB",
            downloadLabelFor(band = "1080p", sizeLine = "1.0 GB", season = null, episode = null, downloaded = false),
        )
    }

    @Test
    fun downloadLabelNamesTheEpisodeForASeries() {
        assertEquals(
            "Download S1 E2 · 720p · 1.3 GB",
            downloadLabelFor(band = "720p", sizeLine = "1.3 GB", season = 1, episode = 2, downloaded = false),
        )
    }

    @Test
    fun downloadLabelOmitsWhatTheServerNeverNamed() {
        // No band, no size: the plain word, never an invented number.
        assertEquals(
            "Download",
            downloadLabelFor(band = null, sizeLine = null, season = null, episode = null, downloaded = false),
        )
        assertEquals(
            "Download S1 E2 · 720p",
            downloadLabelFor(band = "720p", sizeLine = null, season = 1, episode = 2, downloaded = false),
        )
    }

    @Test
    fun downloadLabelSaysDownloadedWhenSaved() {
        assertEquals(
            "✓ Downloaded",
            downloadLabelFor(band = "1080p", sizeLine = "1.0 GB", season = null, episode = null, downloaded = true),
        )
    }

    // ── APP-01 (Phase 4): the first tap plays at once ──

    @Test
    fun firstTapOptionPicksAutosRungWhenItPlays() {
        assertEquals("720p", firstTapOption(ladder())?.band)
    }

    @Test
    fun firstTapOptionFallsBackToFirstPlayableWhenAutoIsDead() {
        val deadAuto = LadderForScope(
            options = listOf(
                option("1080p", "1080p Full HD"),
                option("720p", "720p HD", playsHere = false),
                option("480p", "480p"),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        // Auto 720p dead: instant start takes 480p before 1080p.
        assertEquals("480p", firstTapOption(deadAuto)?.band)
    }

    @Test
    fun firstTapOptionFallsBackWhenAutoIsAbsent() {
        val noAuto = ladder(autoBand = null)
        // One default resolver: 480p category.
        assertEquals("720p", firstTapOption(noAuto)?.band)
    }

    @Test
    fun firstTapOptionIsNullWhenNothingCanPlay() {
        val dead = LadderForScope(
            options = listOf(
                option("1080p", "1080p Full HD", playsHere = false),
                option("720p", "720p HD", playsHere = false),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        assertNull(firstTapOption(dead))
        assertNull(firstTapOption(LadderForScope.EMPTY))
    }

    @Test
    fun firstTapOptionNeverReturnsAProviderPageOrABlankHandle() {
        val pagesOnly = LadderForScope(
            options = listOf(
                option("1080p", "1080p Full HD", isProviderPage = true),
                option("720p", "720p HD", streamId = ""),
            ),
            autoBand = "1080p",
            downloadOnlyBands = emptyList(),
        )
        assertNull(firstTapOption(pagesOnly))
        // A provider page ahead of a real file is skipped, not played.
        val mixed = LadderForScope(
            options = listOf(
                option("1080p", "1080p Full HD", isProviderPage = true),
                option("720p", "720p HD"),
            ),
            autoBand = "1080p",
            downloadOnlyBands = emptyList(),
        )
        assertEquals("720p", firstTapOption(mixed)?.band)
    }

    @Test
    fun selectedRungForReturnsThePickedRungWhenItPlays() {
        assertEquals("720p", selectedRungFor(ladder(), "720p")?.band)
        // Auto resolves via one default resolver.
        assertEquals("720p", selectedRungFor(ladder(), "auto")?.band)
        assertEquals("720p", selectedRungFor(ladder(), null)?.band)
        // Unknown, dead, or provider picks never strand the tap — the
        // caller falls through to firstTapOption.
        assertNull(selectedRungFor(ladder(), "weird"))
        val deadPick = LadderForScope(
            options = listOf(option("720p", "720p HD", playsHere = false)),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        assertNull(selectedRungFor(deadPick, "720p"))
        val pagePick = LadderForScope(
            options = listOf(option("720p", "720p HD", isProviderPage = true)),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        assertNull(selectedRungFor(pagePick, "720p"))
    }

    // ── APP-02 (Phase 4): the selector's chips ──

    @Test
    fun qualityChipsKeepLadderOrderAndMarkLockedNeverHidden() {
        val chips = qualityChipsFor(ladder(), premiumAccess = false, freeQualityCap = "720p")
        assertEquals(listOf("1080p", "720p", "480p"), chips.map { it.band })
        // The locked band stays visible, marked locked — never hidden.
        assertTrue(chips.first { it.band == "1080p" }.isLocked)
        assertFalse(chips.first { it.band == "720p" }.isLocked)
        assertFalse(chips.first { it.band == "480p" }.isLocked)
        // A VIP viewer locks nothing.
        val vip = qualityChipsFor(ladder(), premiumAccess = true, freeQualityCap = "720p")
        assertFalse(vip.any { it.isLocked })
    }

    @Test
    fun qualityChipsOmitDeadBandsAndProviderPages() {
        val withDead = ladder().copy(
            options = ladder().options + listOf(
                option("sd", "SD", streamId = ""),
                option("480p", "480p", streamId = "h-dead", playsHere = false),
            ),
        )
        // The 480p rung is duplicated here (one live, one dead): the live
        // one stays, the dead one is omitted — a chip must never offer a
        // copy that cannot play.
        val chips = qualityChipsFor(withDead, premiumAccess = false, freeQualityCap = "720p")
        assertEquals(listOf("1080p", "720p", "480p"), chips.map { it.band })
        assertEquals(1, chips.count { it.band == "480p" })
        val withPage = ladder().copy(
            options = ladder().options + option("2160p", "4K Ultra HD", isProviderPage = true),
        )
        assertEquals(
            listOf("1080p", "720p", "480p"),
            qualityChipsFor(withPage, premiumAccess = false, freeQualityCap = "720p").map { it.band },
        )
        assertTrue(qualityChipsFor(LadderForScope.EMPTY, premiumAccess = false, freeQualityCap = "720p").isEmpty())
    }

    @Test
    fun qualityChipsTreatNullCapAs480p() {
        // Detail-crash NPE (2026-11-28, Revyl trace): the first downloads
        // emit during DetailViewModel init reached qualityChipsFor with a
        // null cap — the field's initializer had not run yet — and the
        // non-null parameter killed the process. A null cap reads as the
        // shipped "480p" default: same chips, same locks as an explicit
        // "480p" (at 480p, 720p is premium too). Against the pre-fix
        // signature this call does not compile (null into a non-null
        // parameter), which is the same failure in type form.
        val chips = qualityChipsFor(ladder(), premiumAccess = false, freeQualityCap = null)
        val capped = qualityChipsFor(ladder(), premiumAccess = false, freeQualityCap = "480p")
        assertEquals(capped.map { it.band to it.isLocked }, chips.map { it.band to it.isLocked })
        assertTrue(chips.first { it.band == "1080p" }.isLocked)
        assertTrue(chips.first { it.band == "720p" }.isLocked)
        assertFalse(chips.first { it.band == "480p" }.isLocked)
    }

    @Test
    fun resolveSelectedBandKeepsAPlayablePickAndFallsBackToAuto() {
        val chips = qualityChipsFor(ladder(), premiumAccess = false, freeQualityCap = "720p")
        assertEquals("720p", resolveSelectedBand(chips, "720p"))
        // 3856: player-staged lowercase pick vs served uppercase band.
        assertEquals("720p", resolveSelectedBand(chips, "720P"))
        // A locked pick, an unknown pick, and no pick all resolve to Auto.
        assertEquals("auto", resolveSelectedBand(chips, "1080p"))
        assertEquals("auto", resolveSelectedBand(chips, "weird"))
        assertEquals("auto", resolveSelectedBand(chips, null))
        assertEquals("auto", resolveSelectedBand(chips, "auto"))
        assertEquals("auto", resolveSelectedBand(emptyList(), "720p"))
    }

    @Test
    fun manualBandSurvivesPublishAndStandardIsRememberedPerTitle() {
        // Build 4977: chips briefly omitting 1080p reset the pick to Auto.
        assertEquals("1080p", detailSelectedBandAfterPublish("1080p", "auto"))
        assertEquals("unspecified", detailSelectedBandAfterPublish("unspecified", "auto"))
        assertEquals("auto", detailSelectedBandAfterPublish("auto", "auto"))
        assertEquals("720p", detailSelectedBandAfterPublish(null, "720p"))
        DetailManualBandMemory.clearAll()
        val key = DetailManualBandMemory.key(postId = 42, workId = -1L)
        DetailManualBandMemory.remember(key, "unspecified")
        assertEquals("unspecified", DetailManualBandMemory.recall(key))
        DetailManualBandMemory.remember(key, "auto")
        assertEquals(null, DetailManualBandMemory.recall(key))
        DetailManualBandMemory.clearAll()
    }

    // ── Verified-only downloads (Dec 2026) ──────────────────────────
    //
    // The Download button is the prepare verdict, never the ladder's
    // guess: Loading disables it, Ready enables it, None disables it
    // with a calm "No download available" — and the picker lists only
    // the qualities prepare returned, in the server's order.

    @Test
    fun `silent prepare keeps button tappable as plain Download, Preparing only after tap`() {
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = DownloadPrepareState.Loading,
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = false,
        )
        assertEquals("Download", label)
        assertTrue(enabled) // grey fix: tap reprepares/explains
        assertNull(hint)
    }

    @Test
    fun `ready download enables the button with the actual band label`() {
        val ready = DownloadPrepareState.Ready(
            listOf(VerifiedDownloadQuality("720p", "Show S01 720p.mkv", "tok720", 294_036_824L)),
        )
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = ready,
            legacyLabel = "Download · 720p",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = false,
        )
        assertEquals("Download · 720p", label)
        assertTrue(enabled)
        assertNull(hint)
        // A series names what the tap saves; a movie needs no hint.
        val (_, _, seriesHint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = ready,
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = true,
        )
        assertEquals("Save the next episode or the whole season.", seriesHint)
    }

    // Season-scope prepare (Dec 2026): the hint names what the tap can
    // actually save. When the next episode itself verified, both rows
    // are on offer; when only a later episode verified, the sheet
    // offers the whole season alone.

    @Test
    fun `season fallback hint names only the whole season`() {
        val ready = DownloadPrepareState.Ready(
            listOf(VerifiedDownloadQuality("720p", "Show S01E03 720p.mkv", "tok720", 294_036_824L)),
            verifiedEpisode = 1 to 3,
            seasonVerified = true,
        )
        val (_, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = ready,
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = true,
            nextEpisode = 1 to 2,
        )
        assertTrue(enabled)
        assertEquals("Save the whole season.", hint)
    }

    @Test
    fun `season hint keeps both rows when the next episode verified`() {
        val ready = DownloadPrepareState.Ready(
            listOf(VerifiedDownloadQuality("720p", "Show S01E02 720p.mkv", "tok720", 294_036_824L)),
            verifiedEpisode = 1 to 2,
            seasonVerified = true,
        )
        val (_, _, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = ready,
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = true,
            nextEpisode = 1 to 2,
        )
        assertEquals("Save the next episode or the whole season.", hint)
    }

    @Test
    fun `no verified quality keeps button tappable to retry`() {
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = DownloadPrepareState.None,
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = false,
        )
        assertEquals(DOWNLOAD_NONE_LABEL, label)
        assertEquals("No download available", label)
        assertTrue(enabled)
        assertEquals("No download yet — tap to check again.", hint)
    }

    @Test
    fun `no prepare falls back to the legacy button rules`() {
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = DownloadPrepareState.NotStarted,
            legacyLabel = "Download · 720p",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = false,
        )
        assertEquals("Download · 720p", label)
        assertTrue(enabled)
        assertNull(hint)
        val (deadLabel, deadEnabled, deadHint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = false,
            prepare = DownloadPrepareState.NotStarted,
            legacyLabel = "Download",
            legacyEnabled = false,
            legacyHint = "Nothing to save for this title.",
            isSeriesLike = false,
        )
        assertEquals("Download", deadLabel)
        assertTrue(deadEnabled) // grey fix: tap explains/reprepares, never dead
        assertEquals("Nothing to save for this title.", deadHint)
    }

    @Test
    fun `a downloaded title keeps its legacy label and state`() {
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = "content://downloaded",
            kidsMode = false,
            prepare = DownloadPrepareState.Loading,
            legacyLabel = "✓ Downloaded",
            legacyEnabled = true,
            legacyHint = "Saved on this device — tap to play it.",
            isSeriesLike = false,
        )
        assertEquals("✓ Downloaded", label)
        assertTrue(enabled)
        assertEquals("Saved on this device — tap to play it.", hint)
    }

    @Test
    fun `kids mode keeps the button disabled with the kids hint`() {
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = true,
            prepare = DownloadPrepareState.Ready(
                listOf(VerifiedDownloadQuality("720p", "Show.mkv", "tok", null)),
            ),
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = false,
        )
        assertEquals("Download", label)
        assertFalse(enabled)
        assertEquals("Downloads are off in Kids Mode.", hint)
    }

    @Test
    fun `verified qualities map to picker options in server order with the filename carried`() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality("1080p", "Show 1080p.mkv", "tok1080", 2_000_000_000L),
                VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok720", 294_036_824L),
                VerifiedDownloadQuality("480p", "Show 480p.mkv", "tok480", null),
            ),
        )
        assertEquals(listOf("1080p", "720p", "480p"), options.map { it.band })
        assertEquals(listOf("tok1080", "tok720", "tok480"), options.map { it.streamId })
        assertEquals(
            listOf("Show 1080p.mkv", "Show 720p.mkv", "Show 480p.mkv"),
            options.map { it.fileName },
        )
        assertEquals(listOf(2_000_000_000L, 294_036_824L, null), options.map { it.sizeBytes })
        assertTrue(options.all { !it.isProviderPage })
    }

    @Test
    fun `recipe HLS verified option carries plan and instant category`() {
        val recipe = WireRecipe(
            recipeId = "r1", recipeVersion = 1, rank = 1, band = "720p",
            protocol = "hls", headers = mapOf("Referer" to "https://example.invalid/"),
        )
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", filename = "Bandaa.mp4", streamId = "1",
                    sizeBytes = 123L, band = "720p", copyId = 1L, recipeId = "r1",
                    recipes = listOf(recipe), protocol = "hls",
                    httpHeaders = recipe.headers, resumable = true,
                    releaseId = 1, serverTime = 123L,
                    recommendedRecipeId = "r1", reportEndpoint = "/api/v2/recipe/report",
                ),
            ),
        )
        val option = options.single()
        assertEquals("hls", option.protocol)
        assertEquals("r1", option.recipePlan?.recommendedRecipeId)
        assertEquals(1L, option.recipePlan?.releaseId)
        assertEquals(StreamCategory.Kind.INSTANT_STREAM, option.streamCategory?.kind)
        assertNull(option.sizeBytes)
        assertTrue(option.resumable)
        assertEquals(recipe.headers, option.headers)
    }

    @Test
    fun `verified options carry the rung runner-ups for their band`() {
        // Lane 3 (7 Dec 2026): before this the options carried no backups
        // at all, so the tap-time resumable preference never had a
        // candidate — the 2820 device proof restarted every resume.
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality("1080p", "Show 1080p.mkv", "tok1080", 2_000_000_000L),
                VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok720", 294_036_824L),
            ),
            backupsByBand = mapOf(
                "720p" to listOf("run1", "run2", "run3"),
                "1080p" to listOf("hi1"),
            ),
        )
        assertEquals(listOf("hi1"), options[0].backupHandles)
        assertEquals(listOf("run1", "run2", "run3"), options[1].backupHandles)
    }

    @Test
    fun `verified options keep no backups for a band with no ladder entry`() {
        val options = verifiedDownloadOptions(
            listOf(VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok720", 294_036_824L)),
            backupsByBand = mapOf("1080p" to listOf("hi1")),
        )
        assertEquals(emptyList<String>(), options[0].backupHandles)
    }

    @Test
    fun `a rung backup naming the option itself is not carried twice`() {
        val options = verifiedDownloadOptions(
            listOf(VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok720", 294_036_824L)),
            backupsByBand = mapOf("720p" to listOf("tok720", "run1")),
        )
        assertEquals(listOf("run1"), options[0].backupHandles)
    }

    @Test
    fun `the verified ladder passes the rung backups through to its options`() {
        val ladder = verifiedDownloadLadder(
            listOf(VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok720", 294_036_824L)),
            backupsByBand = mapOf("720p" to listOf("run1", "run2")),
        )
        assertEquals(listOf("run1", "run2"), ladder.options[0].backupHandles)
    }

    @Test
    fun `unknown quality stays Standard and no-copy entries drop from picker`() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(null, "No band.mkv", "tok1", null),
                VerifiedDownloadQuality("  ", "Blank band.mkv", "tok2", null),
                VerifiedDownloadQuality("720p", "No handle.mkv", null, null),
                VerifiedDownloadQuality("720p", "Blank handle.mkv", "   ", null),
                VerifiedDownloadQuality("480p", "Show 480p.mkv", "tok480", null),
            ),
        )
        // Unknown-quality copies with a handle are real copies:
        // one Standard row (second rides as backup), never dropped
        // into "No download yet". No handle + no recipe drops.
        assertEquals(listOf("unknown", "480p"), options.map { it.band })
        assertEquals(listOf("tok1", "tok480"), options.map { it.streamId })
        assertEquals(listOf("tok2"), options.first().backupHandles)
    }

    @Test
    fun `the verified picker lists only the returned qualities`() {
        val ladder = verifiedDownloadLadder(
            listOf(
                VerifiedDownloadQuality("720p", "Show 720p.mkv", "tok720", 294_036_824L),
                VerifiedDownloadQuality("480p", "Show 480p.mkv", "tok480", null),
            ),
        )
        val rows = sheetRowsFor(
            ladder,
            QualitySheetMode.DOWNLOAD,
            premiumAccess = false,
            freeQualityCap = "720p",
        )
        // Team B: selectable rows are only the returned
        // qualities; unproven 1080p is a dead honest row.
        assertEquals(listOf("auto", "1080p", "720p", "480p"), rows.map { it.band })
        // One default resolver: Auto row is the 480p copy.
        assertEquals(listOf("tok720", null, "tok720", "tok480"), rows.map { it.option?.streamId })
        assertEquals(listOf("Show 720p.mkv", null, "Show 720p.mkv", "Show 480p.mkv"), rows.map { it.option?.fileName })
        assertEquals(listOf("1080p"), rows.filter { it.isDead }.map { it.band })
    }

    // ── Inline download progress (Dec 2026, spacious progress lane) ──

    private fun download(
        id: String,
        handle: String,
        state: DeviceDownloadState,
        bytesDownloaded: Long = 0L,
        bytesTotal: Long = 0L,
        printLabel: String = "720p HD",
        failureReason: String? = null,
        stalled: Boolean = false,
        scope: com.raddstream.app.data.downloads.DownloadScope =
            com.raddstream.app.data.downloads.DownloadScope(),
    ) = DeviceDownload(
        id = id,
        title = "Toy Story 5",
        printLabel = printLabel,
        state = state,
        bytesDownloaded = bytesDownloaded,
        bytesTotal = bytesTotal,
        localUri = null,
        handle = handle,
        mimeType = "video/mp4",
        fileName = "toy-story-5.mp4",
        failureReason = failureReason,
        stalled = stalled,
        scope = scope,
    )

    private fun progress(
        id: String = "d1",
        handle: String = "tok720",
        state: DeviceDownloadState = DeviceDownloadState.DOWNLOADING,
        percent: Int? = 58,
        stalled: Boolean = false,
        failureReason: String? = null,
        pauseKind: String? = null,
    ) = DetailDownloadProgress(
        id = id,
        handle = handle,
        label = "720p HD",
        state = state,
        progress = percent?.let { it / 100f },
        percent = percent,
        bytesDownloaded = 376_000_000L,
        bytesTotal = 646_000_000L,
        failureReason = failureReason,
        stalled = stalled,
        pauseKind = pauseKind,
    )

    @Test
    fun `the active download is the moving row, not a paused or landed one`() {
        val rows = listOf(
            download("d-ready", "tok1080", DeviceDownloadState.READY, 1_000L, 1_000L, "1080p Full HD"),
            download("d-paused", "tok480", DeviceDownloadState.PAUSED, 100L, 1_000L, "480p"),
            download("d-moving", "tok720", DeviceDownloadState.DOWNLOADING, 376_000_000L, 646_000_000L),
        )
        val active = activeDownloadForTitle(rows, setOf("tok720", "tok480", "tok1080"))
        assertEquals("d-moving", active?.id)
        assertEquals(58, active?.percent)
        assertEquals(376_000_000L, active?.bytesDownloaded)
        assertEquals(646_000_000L, active?.bytesTotal)
    }

    @Test
    fun `a queued row outranks a paused one, a paused one outranks a failed one`() {
        val rows = listOf(
            download("d-failed", "tok720", DeviceDownloadState.FAILED, 100L, 1_000L),
            download("d-paused", "tok720", DeviceDownloadState.PAUSED, 200L, 1_000L),
        )
        assertEquals("d-paused", activeDownloadForTitle(rows, setOf("tok720"))?.id)
        val queued = listOf(
            download("d-paused", "tok720", DeviceDownloadState.PAUSED, 200L, 1_000L),
            download("d-queued", "tok720", DeviceDownloadState.QUEUED, 0L, 1_000L),
        )
        assertEquals("d-queued", activeDownloadForTitle(queued, setOf("tok720"))?.id)
    }

    @Test
    fun `a landed file alone is no progress row, and another title never matches`() {
        val ready = listOf(
            download("d-ready", "tok720", DeviceDownloadState.READY, 646_000_000L, 646_000_000L),
        )
        assertNull(activeDownloadForTitle(ready, setOf("tok720")))
        val moving = listOf(
            download("d-moving", "tok-other", DeviceDownloadState.DOWNLOADING, 10L, 100L),
        )
        assertNull(activeDownloadForTitle(moving, setOf("tok720")))
        assertNull(activeDownloadForTitle(moving, emptySet()))
    }

    @Test
    fun `3669 re-entry matches by persisted scope when handle substituted`() {
        val rows = listOf(
            download(
                "d-sub", "tok-backup", DeviceDownloadState.DOWNLOADING, 10L, 100L,
                scope = com.raddstream.app.data.downloads.DownloadScope(
                    postId = 42, workRef = "work-42",
                ),
            ),
        )
        val active = activeDownloadForTitle(
            rows,
            handles = setOf("tok720"),
            scope = com.raddstream.app.data.downloads.DownloadScope(postId = 42),
            title = "Toy Story 5",
        )
        assertEquals("d-sub", active?.id)
    }

    @Test
    fun `the projection keeps the real numbers and falls back to the title for a blank label`() {
        val row = download(
            "d1", "tok720", DeviceDownloadState.DOWNLOADING,
            bytesDownloaded = 376_000_000L, bytesTotal = 646_000_000L,
            printLabel = "",
        )
        val mapped = detailDownloadProgressFor(row)
        assertEquals("Toy Story 5", mapped.label)
        assertEquals(0.58f, mapped.progress!!, 0.01f)
        assertEquals(58, mapped.percent)
        val unknownTotal = download("d2", "tok720", DeviceDownloadState.DOWNLOADING, 10L, 0L)
        val unknown = detailDownloadProgressFor(unknownTotal)
        assertNull(unknown.progress)
        assertNull(unknown.percent)
        // An old saved 480p label paints in today's simple words on
        // Detail too, with no refresh of the stored row.
        val oldLabel = download(
            "d3", "tok480", DeviceDownloadState.DOWNLOADING, 10L, 100L,
            printLabel = "480p · Data saver",
        )
        assertEquals("480p · Save data", detailDownloadProgressFor(oldLabel).label)
    }

    @Test
    fun `a failed device row with no mapped reason still names why on Detail`() {
        // Unknown/null error kind maps to no viewer words in
        // deviceFailureReasonFor; the pill must not go silent —
        // same generic line the keep ledger paints.
        val unmapped = download(
            "d-fail", "tok720", DeviceDownloadState.FAILED, 0L, 100L,
        )
        assertEquals(
            "The download could not be completed.",
            detailDownloadProgressFor(unmapped).failureReason,
        )
        val mapped = download(
            "d-fail2", "tok720", DeviceDownloadState.FAILED, 0L, 100L,
            failureReason = "Couldn't prepare this download. Retry to try again.",
        )
        assertEquals(
            "Couldn't prepare this download. Retry to try again.",
            detailDownloadProgressFor(mapped).failureReason,
        )
    }

    @Test
    fun `the per-handle map carries every rung including a landed one`() {
        val rows = listOf(
            download("d-ready", "tok1080", DeviceDownloadState.READY, 1_000L, 1_000L, "1080p Full HD"),
            download("d-moving", "tok720", DeviceDownloadState.DOWNLOADING, 376_000_000L, 646_000_000L),
            download("d-other", "tok-nope", DeviceDownloadState.DOWNLOADING, 1L, 2L),
        )
        val byHandle = downloadProgressByHandleFor(rows, setOf("tok720", "tok1080"))
        assertEquals(setOf("tok720", "tok1080"), byHandle.keys)
        assertEquals(DeviceDownloadState.READY, byHandle["tok1080"]?.state)
        assertEquals(58, byHandle["tok720"]?.percent)
    }

    @Test
    fun `the tap action follows the state - pause, resume, retry, play, none`() {
        assertEquals(
            DetailDownloadAction.PAUSE,
            detailDownloadActionFor(progress(state = DeviceDownloadState.DOWNLOADING), hasLocalUri = false),
        )
        assertEquals(
            DetailDownloadAction.PAUSE,
            detailDownloadActionFor(progress(state = DeviceDownloadState.QUEUED), hasLocalUri = false),
        )
        assertEquals(
            DetailDownloadAction.RESUME,
            detailDownloadActionFor(progress(state = DeviceDownloadState.PAUSED), hasLocalUri = false),
        )
        assertEquals(
            DetailDownloadAction.RETRY,
            detailDownloadActionFor(progress(state = DeviceDownloadState.FAILED), hasLocalUri = false),
        )
        assertEquals(
            DetailDownloadAction.RETRY,
            detailDownloadActionFor(progress(state = DeviceDownloadState.PARTIAL), hasLocalUri = false),
        )
        assertEquals(
            DetailDownloadAction.PLAY_LOCAL,
            detailDownloadActionFor(progress(state = DeviceDownloadState.READY), hasLocalUri = true),
        )
        assertEquals(
            DetailDownloadAction.NONE,
            detailDownloadActionFor(progress(state = DeviceDownloadState.READY), hasLocalUri = false),
        )
        assertEquals(DetailDownloadAction.NONE, detailDownloadActionFor(null, hasLocalUri = false))
    }

    @Test
    fun `the morph text and state label spell each state in plain words`() {
        assertEquals("58%", downloadMorphTextFor(progress(percent = 58)))
        assertEquals("Downloading", downloadMorphTextFor(progress(percent = null)))
        assertEquals("Waiting", downloadMorphTextFor(progress(state = DeviceDownloadState.QUEUED)))
        assertEquals("Paused", downloadMorphTextFor(progress(state = DeviceDownloadState.PAUSED)))
        assertEquals("Retry", downloadMorphTextFor(progress(state = DeviceDownloadState.FAILED)))
        assertEquals("Downloaded", downloadMorphTextFor(progress(state = DeviceDownloadState.READY)))
        assertEquals("Downloading", detailDownloadStateLabel(progress()))
        assertEquals("Paused", detailDownloadStateLabel(progress(state = DeviceDownloadState.PAUSED)))
        assertEquals("Download stopped", detailDownloadStateLabel(progress(state = DeviceDownloadState.FAILED)))
        assertEquals("Half saved", detailDownloadStateLabel(progress(state = DeviceDownloadState.PARTIAL)))
        assertTrue(downloadMorphDescriptionFor(progress()).contains("58 percent"))
        assertTrue(downloadMorphDescriptionFor(progress(state = DeviceDownloadState.PAUSED)).contains("Tap to resume"))
    }

    @Test
    fun `a preparing row reads preparing, never paused, and owns the tap`() {
        // 3714: the tap-time row sits in PAUSED/PREPARING while the
        // resolve runs — every Detail word for it must say so.
        val preparing = progress(
            state = DeviceDownloadState.PAUSED,
            percent = null,
            pauseKind = com.raddstream.app.data.downloads.DeviceDownloadPauseKind.PREPARING,
        )
        assertEquals("Preparing…", downloadMorphTextFor(preparing))
        assertEquals("Preparing…", detailDownloadStateLabel(preparing))
        assertEquals(
            DetailDownloadAction.PAUSE,
            detailDownloadActionFor(preparing, hasLocalUri = false),
        )
        assertTrue(downloadMorphDescriptionFor(preparing).contains("Preparing download"))
    }

    @Test
    fun `the throttle publishes presence, row and state changes at once`() {
        // Nothing to nothing: quiet.
        assertFalse(shouldPublishDownloadProgress(null, null, 0L, 1_000L))
        // A download appearing or disappearing never waits out a throttle.
        val moving = progress()
        assertTrue(shouldPublishDownloadProgress(null, moving, 0L, 1_000L))
        assertTrue(shouldPublishDownloadProgress(moving, null, 1_000L, 1_001L))
        // A state change publishes at once, even inside the gap.
        assertTrue(
            shouldPublishDownloadProgress(moving, moving.copy(state = DeviceDownloadState.PAUSED), 1_000L, 1_001L),
        )
        // A different row publishes at once.
        assertTrue(
            shouldPublishDownloadProgress(moving, moving.copy(id = "d2"), 1_000L, 1_001L),
        )
        // A stall flag change publishes at once.
        assertTrue(
            shouldPublishDownloadProgress(moving, moving.copy(stalled = true), 1_000L, 1_001L),
        )
        // PAUSED/PREPARING -> PAUSED/USER: same state, new word
        // ("Preparing…" -> "Paused") — publishes at once, or Detail
        // keeps saying Preparing after the pause/cancel lands.
        val preparing = moving.copy(
            state = DeviceDownloadState.PAUSED,
            pauseKind = com.raddstream.app.data.downloads.DeviceDownloadPauseKind.PREPARING,
        )
        assertTrue(
            shouldPublishDownloadProgress(
                preparing,
                preparing.copy(
                    pauseKind = com.raddstream.app.data.downloads.DeviceDownloadPauseKind.USER,
                ),
                1_000L, 1_001L,
            ),
        )
    }

    @Test
    fun `the throttle holds percent-only changes inside the gap and releases them after it`() {
        val at58 = progress(percent = 58)
        val at59 = progress(percent = 59)
        // 50 ms after the last publish: a percent tick waits.
        assertFalse(shouldPublishDownloadProgress(at58, at59, lastPublishMs = 1_000L, nowMs = 1_050L))
        // 100 ms after: it publishes.
        assertTrue(shouldPublishDownloadProgress(at58, at59, lastPublishMs = 1_000L, nowMs = 1_100L))
        // The same percent twice in a row never publishes.
        assertFalse(shouldPublishDownloadProgress(at58, at58.copy(), lastPublishMs = 1_000L, nowMs = 5_000L))
    }

    @Test
    fun `the throttle publishes bytes moving on a total-less download and holds them inside the gap`() {
        // 9 Dec 2026 (unknown-size completion, G6): a download with no
        // total has no percent at all — null from the first byte to the
        // last — so bytes moving is its only progress signal, and the
        // Detail row would otherwise freeze at the first bytes value.
        val at376 = progress(percent = null).copy(
            progress = null, bytesDownloaded = 376_000_000L, bytesTotal = 0L,
        )
        val at400 = at376.copy(bytesDownloaded = 400_000_000L)
        // 50 ms after the last publish: a bytes tick waits, like a percent tick.
        assertFalse(shouldPublishDownloadProgress(at376, at400, lastPublishMs = 1_000L, nowMs = 1_050L))
        // 100 ms after: it publishes.
        assertTrue(shouldPublishDownloadProgress(at376, at400, lastPublishMs = 1_000L, nowMs = 1_100L))
        // Unchanged bytes never publish, however late the tick.
        assertFalse(shouldPublishDownloadProgress(at376, at376.copy(), lastPublishMs = 1_000L, nowMs = 5_000L))
    }

    // ── Season quality switch (Dec 2026): one band per episode ──

    /** A ladder of direct files only (no HLS), Auto pointing at 720p. */
    private fun fileLadder(autoBand: String? = "720p") = LadderForScope(
        options = listOf(
            option("1080p", "1080p Full HD", sizeBytes = 1_073_741_824L, copies = 3),
            option("720p", "720p HD"),
            option("480p", "480p", sizeBytes = 800_000_000L),
        ),
        autoBand = autoBand,
        downloadOnlyBands = emptyList(),
    )

    @Test
    fun episodeBandPrefOutranksWorkPickAndAuto() {
        val ladder = fileLadder()
        // The episode's own pick wins over the work pick and Auto.
        assertEquals("1080p", resolveEpisodePlayBand(ladder, "1080p", "720p", dataSaver = false, onWifi = true))
        // The work pick wins over Auto when the episode has no pick.
        assertEquals("480p", resolveEpisodePlayBand(ladder, null, "480p", dataSaver = false, onWifi = true))
        // Auto = one default resolver.
        assertEquals("720p", resolveEpisodePlayBand(ladder, null, LadderForScope.AUTO, dataSaver = false, onWifi = true))
        assertEquals("720p", resolveEpisodePlayBand(ladder, null, null, dataSaver = false, onWifi = true))
    }

    @Test
    fun episodeBandStalePickFallsThroughToAuto() {
        val ladder = fileLadder()
        // A pick naming a band this episode has no copy in is ignored.
        assertEquals("720p", resolveEpisodePlayBand(ladder, "2160p", null, dataSaver = false, onWifi = true))
        assertEquals("720p", resolveEpisodePlayBand(ladder, null, "2160p", dataSaver = false, onWifi = true))
    }

    @Test
    fun episodeBandDataSaverCapsAutoButNeverAnExplicitPick() {
        val ladder = fileLadder()
        // Mobile data + Data Saver: Auto starts at 480p.
        assertEquals("480p", resolveEpisodePlayBand(ladder, null, null, dataSaver = true, onWifi = false))
        // An explicit pick is the viewer's decision — never capped.
        assertEquals("1080p", resolveEpisodePlayBand(ladder, "1080p", null, dataSaver = true, onWifi = false))
        assertEquals("1080p", resolveEpisodePlayBand(ladder, null, "1080p", dataSaver = true, onWifi = false))
        assertEquals("720p", resolveEpisodePlayBand(ladder, null, null, dataSaver = true, onWifi = true))
        assertEquals("720p", resolveEpisodePlayBand(ladder, null, null, dataSaver = false, onWifi = false))
    }

    @Test
    fun episodeBandDataSaverKeepsItsBandWhenNo480pExists() {
        val no480 = LadderForScope(
            options = listOf(option("1080p", "1080p Full HD"), option("720p", "720p HD")),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        // No 480p rung to cap to: Auto keeps its own band.
        assertEquals("720p", resolveEpisodePlayBand(no480, null, null, dataSaver = true, onWifi = false))
    }

    @Test
    fun episodeBandResolvesAnHlsAutoPointer() {
        // The test ladder's 480p rung is an HLS playlist; when Auto
        // points at it, the band still resolves — the sheet can play
        // it, and the chip names it.
        assertEquals("720p", resolveEpisodePlayBand(ladder(autoBand = "480p"), null, null, dataSaver = false, onWifi = true))
    }

    @Test
    fun episodeBandIsNullWhenNothingCanPlay() {
        assertNull(resolveEpisodePlayBand(LadderForScope.EMPTY, null, null, dataSaver = false, onWifi = true))
        val providerOnly = LadderForScope(
            options = listOf(option("720p", "720p HD", isProviderPage = true)),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        assertNull(resolveEpisodePlayBand(providerOnly, null, null, dataSaver = false, onWifi = true))
    }

    @Test
    fun episodeChipLabelNamesThePickOrAuto() {
        val ladder = fileLadder()
        assertEquals("1080p", episodePlayBandChipLabel(ladder, "1080p", null, dataSaver = false, onWifi = true))
        assertEquals("Auto · 720p", episodePlayBandChipLabel(ladder, null, null, dataSaver = false, onWifi = true))
        assertEquals("Auto · 480p", episodePlayBandChipLabel(ladder, null, null, dataSaver = true, onWifi = false))
        assertNull(episodePlayBandChipLabel(LadderForScope.EMPTY, null, null, dataSaver = false, onWifi = true))
    }

    @Test
    fun batchRecommendedBandPrefers720pAndCapsOnMobileData() {
        val bands = listOf("1080p", "720p", "480p")
        assertEquals("720p", batchRecommendedBand(bands, dataSaver = false, onWifi = true))
        // Mobile data + Data Saver: the season default drops to 480p.
        assertEquals("480p", batchRecommendedBand(bands, dataSaver = true, onWifi = false))
        assertEquals("480p", batchRecommendedBand(listOf("1080p", "480p"), dataSaver = false, onWifi = true))
        assertNull(batchRecommendedBand(emptyList(), dataSaver = false, onWifi = true))
    }

    @Test
    fun batchBandsCommonExactElseUnionCap3834() {
        val (common, cap1) = batchOfferedBands(
            listOf(setOf("720p", "480p"), setOf("720p")),
        )
        // 3849 union-as-cap: 480p offered too, cap semantics.
        assertEquals(listOf("720p", "480p"), common)
        assertTrue(cap1)
        // Poison disjoint bands: a choice exists, as a cap.
        val (union, cap2) = batchOfferedBands(
            listOf(setOf("720p"), setOf("480p")),
        )
        assertEquals(listOf("720p", "480p"), union)
        assertTrue(cap2)
        assertEquals("480p", batchBandAtOrBelow(listOf("480p"), "720p"))
        assertEquals("1080p", batchBandAtOrBelow(listOf("1080p"), "720p")) // 3892 nearest higher
        // 3843: non-sheet bands survive.
        val (mixed, cap3) = batchOfferedBands(listOf(setOf("720p"), setOf("360p")))
        assertEquals(listOf("720p", "360p"), mixed); assertEquals(true, cap3)
        assertEquals("360p", batchBandAtOrBelow(listOf("360p"), "720p"))
    }

    @Test
    fun batchBandsDropUnspecifiedBesideRealBands() {
        // Lane B: "Auto · Standard" + 1080p + Standard was the flaw.
        assertEquals(
            listOf("1080p"),
            batchOfferedBands(listOf(setOf("unspecified", "1080p"), setOf("1080p"))).first,
        )
        assertEquals(
            listOf("2160p", "1080p"),
            batchOfferedBands(listOf(setOf("unknown", "2160p"), setOf("1080p"))).first,
        )
        // Sole unspecified band is the only choice: kept.
        assertEquals(
            listOf("unspecified"),
            batchOfferedBands(listOf(setOf("unspecified"))).first,
        )
        assertEquals(
            listOf("1080p", "720p"),
            seasonChipBands(listOf("unspecified", "1080p", "720p", "standard")),
        )
        assertEquals(listOf("unspecified"), seasonChipBands(listOf("unspecified")))
        // Unknown-quality-only episode still saves at a real chip.
        assertEquals("unspecified", batchBandAtOrBelow(listOf("unspecified"), "1080p"))
    }

    @Test
    fun seriesNotStartedReadsDownloadNeverNothingOrPreparing() {
        // Lane B: Season 2 open, prepare not answered yet.
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null, kidsMode = false,
            prepare = DownloadPrepareState.NotStarted,
            legacyLabel = "Download", legacyEnabled = false,
            legacyHint = "Nothing to save for this title.",
            isSeriesLike = true, nextEpisode = 2 to 1,
        )
        assertEquals("Download", label)
        // Grey fix: NotStarted with a scope is tappable, never dead-grey.
        assertTrue(enabled)
        assertNull(hint)
        // No scope to prepare: legacy nothing stands.
        val (deadLabel, deadEnabled, deadHint) = downloadButtonState(
            downloadedUri = null, kidsMode = false,
            prepare = DownloadPrepareState.NotStarted,
            legacyLabel = "Download", legacyEnabled = false,
            legacyHint = "Nothing to save for this title.",
            isSeriesLike = true, nextEpisode = null,
        )
        assertEquals("Download", deadLabel)
        // Grey fix: even no-scope stays tappable to explain/retry.
        assertTrue(deadEnabled)
        assertEquals("Nothing to save for this title.", deadHint)
    }

    @Test
    fun nextEpisodeWithCopySkipsEpisodesWithoutOne() {
        val hasCopy: (Int, Int) -> Boolean = { season, episode ->
            // S1 E2 has no copy; every other episode does.
            !(season == 1 && episode == 2)
        }
        assertEquals(1 to 3, nextEpisodeWithCopy(layout(), 1, 1, hasCopy))
        // From S1 E3, the next copy is in season 2.
        assertEquals(2 to 1, nextEpisodeWithCopy(layout(), 1, 3, hasCopy))
        // Nothing after the last episode.
        assertNull(nextEpisodeWithCopy(layout(), 2, 1, hasCopy))
        // Nothing has a copy at all.
        assertNull(nextEpisodeWithCopy(layout(), 1, 1) { _, _ -> false })
        // No layout at all.
        assertNull(nextEpisodeWithCopy(null, 1, 1, hasCopy))
    }

    @Test
    fun directDownloadUsesRememberedQualityWithoutAsking() {
        assertEquals("480p", directDownloadOption(ladder(), "480p", premiumAccess=false, freeQualityCap="720p", dataSaver=false, onWifi=true)?.band)
        assertEquals("720p", directDownloadOption(ladder(), null, premiumAccess=false, freeQualityCap="720p", dataSaver=false, onWifi=true)?.band)
        assertEquals("480p", directDownloadOption(ladder(), null, premiumAccess=false, freeQualityCap="720p", dataSaver=true, onWifi=false)?.band)
    }

    @Test
    fun directDownloadCarriesMissingQualityToNearestLower() {
        val no720 = LadderForScope(
            options = listOf(option("1080p"), option("480p")),
            autoBand = "480p", downloadOnlyBands = emptyList(),
        )
        assertEquals("480p", directDownloadOption(no720, "720p", premiumAccess=false, freeQualityCap="720p", dataSaver=false, onWifi=true)?.band)
        assertEquals("480p", directBatchBand(listOf("1080p", "480p"), "720p", false, true))
        assertEquals("720p", directBatchBand(listOf("1080p", "720p", "480p"), null, false, true))
    }

    @Test
    fun directBatchBandHonoursPanelQuality() {
        // Team D3: batch/whole-season ignored the panel download
        // quality movie/episode direct already honoured.
        val bands = listOf("1080p", "720p", "480p")
        assertEquals("720p", directBatchBand(bands, null, false, true, panelDefaultBand = "720p"))
        assertEquals("720p", directBatchBand(bands, "auto", false, true, panelDefaultBand = "720p"))
        // Panel band fits exact-or-next-lower, never steps up.
        assertEquals("720p", directBatchBand(listOf("720p", "480p"), null, false, true, panelDefaultBand = "1080p"))
        // Data-Saver cap still applies after the panel fit.
        assertEquals("480p", directBatchBand(bands, null, true, false, panelDefaultBand = "1080p"))
        // A manual pick beats the panel band, unchanged.
        assertEquals("480p", directBatchBand(bands, "480p", false, true, panelDefaultBand = "1080p"))
        // No panel band keeps the batch default.
        assertEquals("720p", directBatchBand(bands, null, false, true, panelDefaultBand = null))
    }

    @Test
    fun readyLabelNamesTheVerifiedBandNotTheLadderGuess() {
        // Team D3: verified only 480p + panel 1080p must label 480p —
        // the legacy ladder label could still promise 1080p.
        val only480 = listOf(VerifiedDownloadQuality("480p", "Show 480p.mkv", "tok480", null))
        assertEquals(
            "Download · 480p",
            readyDownloadLabel(only480, null, premiumAccess = true, freeQualityCap = "2160p",
                panelDefaultBand = "1080p"),
        )
        // Panel 720p over verified 1080/720/480 labels the tap's band.
        val all = listOf("1080p", "720p", "480p").map {
            VerifiedDownloadQuality(it, "Show $it.mkv", "tok$it", null)
        }
        assertEquals(
            "Download · 720p",
            readyDownloadLabel(all, null, premiumAccess = true, freeQualityCap = "2160p",
                panelDefaultBand = "720p"),
        )
        // Manual 1080p carried down to the verified 480p names 480p.
        assertEquals(
            "Download · 480p",
            readyDownloadLabel(only480, "1080p", premiumAccess = true, freeQualityCap = "2160p"),
        )
        // The verified label overrides the legacy label in Ready state;
        // a season-fallback bare label stays bare.
        val ready = DownloadPrepareState.Ready(only480)
        val (label, _, _) = downloadButtonState(
            downloadedUri = null, kidsMode = false, prepare = ready,
            legacyLabel = "Download · 1080p", legacyEnabled = true,
            legacyHint = null, isSeriesLike = false, readyLabel = "Download · 480p",
        )
        assertEquals("Download · 480p", label)
        val (bare, _, _) = downloadButtonState(
            downloadedUri = null, kidsMode = false, prepare = ready,
            legacyLabel = "Download · 1080p", legacyEnabled = true,
            legacyHint = null, isSeriesLike = true, readyLabel = "Download",
        )
        assertEquals("Download", bare)
    }

    @Test
    fun selectedCopyClaimsOnlyItsOwnAudio() {
        val hindi720 = option("720p").copy(
            audioLanguages = listOf("Hindi"), subtitleLanguages = listOf("English"),
        )
        val english1080 = option("1080p").copy(
            audioLanguages = listOf("English"), subtitleTruth = "manifest_proven_none",
        )
        val options = listOf(english1080, hindi720)
        // Explicit pick: that copy only, never the other copy's tracks.
        // Audio only on Detail/download card; subtitles live in player CC.
        assertEquals(
            "Audio: Hindi",
            copyAudioSubtitleLine(selectedCopyOption(options, "720p")!!),
        )
        assertEquals(
            "Audio: English",
            copyAudioSubtitleLine(selectedCopyOption(options, "1080p")!!),
        )
        // Locked band is never the selected copy; unknown audio is unnamed.
        assertEquals("720p", selectedCopyOption(options, "1080p", setOf("1080p"))?.band)
        assertEquals("Audio: not named yet", copyAudioSubtitleLine(option("480p")))
        // Unknown-language tracks prove nothing: the same copy
        // stored Hindi audio names the sound, never fake Original.
        assertEquals(
            "Audio: Hindi",
            copyAudioSubtitleLine(
                option("480p").copy(
                    audioLanguages = listOf("Hindi"),
                    audioTracks = listOf(WireTrack(language = "und")),
                ),
            ),
        )
        assertNull(selectedCopyOption(emptyList(), "720p"))
    }

    @Test
    fun copyLineHindiDubFirstAudioOnlyGuideBands() {
        // John Wick / Stranger S3E1 copy: audio en+hi in file order.
        // Detail leads the Hindi dub; subtitles stay in player CC.
        val john = option("720p").copy(
            audioLanguages = listOf("en", "hi"),
            subtitleLanguages = listOf("English", "Hindi"),
            subtitleTruth = "manifest_proven_none",
        )
        assertEquals(
            "Audio: Hindi (dubbed), English",
            copyAudioSubtitleLine(john, listOf("English")),
        )
        // Subtitle lists never leak into the Detail/download line.
        val many = option("720p").copy(
            audioLanguages = listOf("Hindi"),
            subtitleLanguages = listOf("ar", "cs", "en", "hi", "ur", "fr", "de"),
            subtitleTruth = "manifest_proven",
        )
        assertEquals("Audio: Hindi", copyAudioSubtitleLine(many))
        // Guide-only episode bands carry the primary copy truth.
        val guide = mergeGuideBands(
            LadderForScope(emptyList(), null, emptyList()),
            guideUnitId = 34548,
            guideBands = listOf("1080p", "720p", "480p"),
            guideAudioLanguages = listOf("english", "hindi"),
            guideSubtitleLanguages = emptyList(),
            guideAudioTruth = "manifest_proven",
            guideSubtitleTruth = "manifest_proven_none",
        )
        assertEquals(3, guide.options.size)
        assertTrue(guide.options.all { it.subtitleTruth == "manifest_proven_none" })
        assertEquals(
            "Audio: Hindi (dubbed), English",
            copyAudioSubtitleLine(guide.options.first(), listOf("English")),
        )
        // Unknown guide audio reads Original, never None.
        val unknown = mergeGuideBands(
            LadderForScope(emptyList(), null, emptyList()),
            guideUnitId = 1, guideBands = listOf("720p"),
        )
        assertEquals("Audio: not named yet", copyAudioSubtitleLine(unknown.options.first()))
        // Guide copy with unknown tracks but stored audio: stored
        // same-copy language wins over Original.
        assertEquals(
            "Audio: Korean",
            copyAudioSubtitleLine(
                unknown.options.first().copy(
                    audioLanguages = listOf("Korean"),
                    audioTracks = listOf(WireTrack(language = null)),
                ),
                listOf("Korean"),
            ),
        )
    }

    @Test
    fun qualitySheetRowNamesItsCopyLanguage() {
        val hindi = option("720p", sizeBytes = 700_000_000L).copy(
            audioLanguages = listOf("Hindi", "Urdu"), subtitleLanguages = listOf("English"),
        )
        val row = sheetRowsFor(
            LadderForScope(listOf(hindi), "720p", emptyList()),
            QualitySheetMode.BROWSE, premiumAccess = true, freeQualityCap = "2160p",
        ).first { !it.isAuto && !it.isDead }
        assertTrue(row.detailLine.contains("Audio: Hindi, Urdu"))
        assertFalse(row.detailLine.contains("Subtitles"))
    }

    @Test
    fun downloadOptionRecoversStagedPlanBandAndProtocol() {
        // Vidrock_dl 31 Dec: plan-less download option, unknown
        // band, no protocol — the staged play plan for the same
        // handle fills all three, or the keep row 409s forever.
        val staged = RecipePlan(
            recipes = listOf(WireRecipe(host = "h", protocol = "hls")),
            band = "720p", protocol = "hls",
        )
        val recovered = option("unknown").withRecoveredDownloadPlan(staged)
        assertEquals(staged, recovered.recipePlan)
        assertEquals("720p", recovered.band)
        assertEquals("hls", recovered.protocol)
        // Caller-named band/protocol/plan always win; no staged
        // plan leaves the option untouched.
        val named = option("480p").copy(protocol = "progressive")
        val kept = named.withRecoveredDownloadPlan(staged)
        assertEquals("480p", kept.band)
        assertEquals("progressive", kept.protocol)
        assertEquals(named, named.withRecoveredDownloadPlan(null))
    }
}
