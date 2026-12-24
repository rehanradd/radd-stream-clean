package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.AutoRacePolicy
import com.raddstream.app.player.recipe.UNKNOWN_TRACK_HEDGE_MS
import com.raddstream.app.player.recipe.raceStaggerMs
import com.raddstream.app.viewmodel.QualitySheetMode
import com.raddstream.app.viewmodel.sheetRowsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4643 Limrun subtitle truth: John Wick Detail/Languages Urdu
 * vs player Checking>30s; Stranger S1E1 claimed 52/Eng Sub vs
 * player No subtitles; Dhurandhar stored 8 vs player 7 (Hindi
 * missing) — unknown copy could crown over the Detail proven copy.
 */
class SubtitleTruth4643Test {

    private fun recipe(
        id: String,
        subtitleTruth: String?,
        subtitleLanguages: List<String> = emptyList(),
    ) = WireRecipe(
        recipeId = id,
        recipeVersion = 1,
        rank = 1,
        host = "host-$id",
        band = "720p",
        protocol = "hls",
        provenAt = 1_000_000L,
        subtitleTruth = subtitleTruth,
        subtitleLanguages = subtitleLanguages,
        durationVerdict = "correct",
    )

    @Test
    fun trackTierProvenBeforeProvenNoneBeforeUnknown() {
        assertEquals(0, recipe("a", "manifest_proven", listOf("en", "hi")).trackTier())
        assertEquals(1, recipe("b", "manifest_proven_none").trackTier())
        assertEquals(2, recipe("c", "unknown").trackTier())
        assertEquals(2, recipe("d", null).trackTier())
    }

    @Test
    fun unknownTrackCopyWaitsBehindProvenTrackCopy() {
        val proven = recipe("proven", "manifest_proven", listOf("en", "hi"))
        val unknown = recipe("unknown", "unknown")
        val wave = listOf(proven, unknown)
        assertEquals(0L, raceStaggerMs(proven, wave, 0, 0L))
        assertTrue(raceStaggerMs(unknown, wave, 1, 0L) >= UNKNOWN_TRACK_HEDGE_MS)
        // No proven copy in wave: unknown is not punished.
        assertTrue(raceStaggerMs(unknown, listOf(unknown), 0, 0L) == 0L)
    }

    @Test
    fun autoCrownProvenTrackBeatsUnknownAtSameBand() {
        val proven = AutoRacePolicy.Candidate(
            recipe("p", "manifest_proven", listOf("en")), "720p", 720, 1,
            proofTier = 0, durationTier = 0, trackTier = 0,
        )
        val unknown = AutoRacePolicy.Candidate(
            recipe("u", "unknown"), "720p", 720, 0,
            proofTier = 0, durationTier = 0, trackTier = 2,
        )
        val crowned = AutoRacePolicy.crown(listOf(unknown to "u", proven to "p"))
        assertEquals("p", crowned?.second)
        assertTrue(AutoRacePolicy.pendingCanBeat(listOf(unknown), listOf(proven)))
    }

    @Test
    fun checkingResolvesWhenTracksKnownOrBudgetExpires() {
        // Stranger: claimed proven, Media3 report has no text group.
        val settled = CcSheetPolicy.plan(
            tracksKnown = true, subtitleTrackCount = 0,
            subtitleTruth = "manifest_proven",
        )
        assertTrue(CcSheetPolicy.Row.NO_SUBTITLES in settled.rows)
        assertFalse(CcSheetPolicy.Row.CHECKING in settled.rows)
        assertFalse(settled.provenNone)
        assertTrue(settled.offSelected)
        // John Wick: no report inside budget = Checking; expired
        // budget resolves unavailable, never Checking forever.
        val checking = CcSheetPolicy.plan(tracksKnown = false, subtitleTrackCount = 0)
        assertTrue(CcSheetPolicy.Row.CHECKING in checking.rows)
        val expired = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0, checkingExpired = true,
        )
        assertTrue(CcSheetPolicy.Row.NO_SUBTITLES in expired.rows)
        assertTrue(expired.checkingExpired)
        // Proven-none is known before any report.
        val none = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0,
            subtitleTruth = "manifest_proven_none",
        )
        assertTrue(none.provenNone)
        assertTrue(CcSheetPolicy.Row.NO_SUBTITLES in none.rows)
    }

    @Test
    fun englishSelectsForEnglishAndUrduPreference() {
        val rows = listOf(
            AudioTrackRow("g0-t0", language = "ar", label = "Arabic"),
            AudioTrackRow("g0-t1", language = "en", label = "English"),
            AudioTrackRow("g0-t2", language = "de", label = "German"),
        )
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(rows, "English"),
        )
        // Urdu preference, no Urdu/Hindi track: English is the chain end.
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(rows, "Urdu"),
        )
    }

    @Test
    fun autoQualityRowCarriesSameCopyAudioClaim() {
        val option = QualityOption(
            band = "720p", title = "720p", streamId = "copy-1",
            playUrl = null, sizeBytes = null, backupHandles = emptyList(),
            playsHere = true, resumable = true, copies = 1,
            audioLanguages = listOf("hi"),
            subtitleLanguages = listOf("en", "hi"),
            subtitleTruth = "manifest_proven",
            isProviderPage = false,
        )
        val ladder = LadderForScope(
            options = listOf(option), autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        val rows = sheetRowsFor(
            ladder, QualitySheetMode.PLAY,
            premiumAccess = true, freeQualityCap = "1080p",
        )
        val auto = rows.first { it.isAuto }
        // Same copy whole: its subtitle truth reaches player CC
        // through this option, never a different copy's claim.
        assertEquals(option, auto.option)
        assertEquals("manifest_proven", auto.option?.subtitleTruth)
        assertEquals(listOf("en", "hi"), auto.option?.subtitleLanguages)
        // Owner 25 Dec: the quality row names actual audio only;
        // subtitles live in player CC, not on Detail/quality rows.
        assertEquals("Audio: Hindi", auto.detailLine)
        assertFalse(auto.detailLine.contains("Subtitles"))
    }
}
