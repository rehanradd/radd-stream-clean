package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3902: CC rows always present; audio language only on proof. */
class CcAudioLabelPolicy3902Test {

    @Test
    fun ccNoSubtitlesStillShowsOffAddOnlineSync() {
        val plan = CcSheetPolicy.plan(
            tracksKnown = true, subtitleTrackCount = 0,
        )
        assertEquals(
            listOf(
                CcSheetPolicy.Row.OFF, CcSheetPolicy.Row.NO_SUBTITLES,
                CcSheetPolicy.Row.ADD_FROM_DEVICE,
                CcSheetPolicy.Row.SEARCH_ONLINE,
                CcSheetPolicy.Row.SYNC_OFFSET,
            ),
            plan.rows,
        )
        assertTrue(plan.offSelected)
        assertTrue(plan.syncVisible)
        assertTrue(plan.onlineHonestNote)
    }

    @Test
    fun ccUnknownTracksSayCheckingNotNone() {
        val plan = CcSheetPolicy.plan(tracksKnown = false, subtitleTrackCount = 0)
        assertTrue(CcSheetPolicy.Row.CHECKING in plan.rows)
        assertTrue(CcSheetPolicy.Row.SYNC_OFFSET in plan.rows)
        assertTrue(CcSheetPolicy.Row.OFF in plan.rows)
    }

    @Test
    fun ccWithTracksOffNotSelectedAndSyncVisible() {
        val plan = CcSheetPolicy.plan(
            tracksKnown = true, subtitleTrackCount = 2,
            selectedSubtitleId = "g1-t0",
        )
        assertTrue(CcSheetPolicy.Row.TRACKS in plan.rows)
        assertFalse(plan.offSelected)
        assertTrue(plan.syncVisible)
    }

    @Test
    fun poisonUnlabeledTrackNoServerProofReadsOriginal() {
        // Poison: Hindi original, proven renditions audio_tracks=[]
        // (unknown) — no guessed Hindi, audio never None: Original.
        assertEquals(
            "Original",
            AudioTrackLabelPolicy.label(
                ordinal = 1, trackLanguage = "und", trackLabel = "Sound 1",
                serverAudioLanguages = emptyList(), audioTrackCount = 1,
            ),
        )
    }

    @Test
    fun serverProvenHindiLabelsSoleUnlabeledTrack() {
        assertEquals(
            "Hindi",
            AudioTrackLabelPolicy.label(
                ordinal = 1, trackLanguage = null, trackLabel = "Sound 1",
                serverAudioLanguages = listOf("hi"), audioTrackCount = 1,
            ),
        )
    }

    @Test
    fun trackTagProofWinsOverServer() {
        assertEquals(
            "English",
            AudioTrackLabelPolicy.label(
                ordinal = 1, trackLanguage = "eng", trackLabel = "Hindi",
                serverAudioLanguages = listOf("Hindi"), audioTrackCount = 1,
            ),
        )
    }

    @Test
    fun twoServerLanguagesTwoUnlabeledTracksStayNumbered() {
        assertEquals(
            "Sound 2",
            AudioTrackLabelPolicy.label(
                ordinal = 2, trackLanguage = null, trackLabel = null,
                serverAudioLanguages = listOf("Hindi", "English"),
                audioTrackCount = 2,
            ),
        )
    }

    @Test
    fun junkServerLanguagesAreNotProof() {
        assertEquals(
            "Original",
            AudioTrackLabelPolicy.label(
                ordinal = 1, trackLanguage = null, trackLabel = null,
                serverAudioLanguages = listOf("unknown", "und"),
                audioTrackCount = 1,
            ),
        )
    }

    @Test
    fun ccProvenNoneReadsNoSubtitlesBeforeTracksReport() {
        val plan = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0,
            subtitleTruth = "manifest_proven_none",
        )
        assertTrue(CcSheetPolicy.Row.NO_SUBTITLES in plan.rows)
        assertTrue(plan.provenNone)
    }

    @Test
    fun ccUnknownAndProvenTracksReadCheckingNeverNone() {
        val unknown = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0, subtitleTruth = "unknown",
        )
        assertTrue(CcSheetPolicy.Row.CHECKING in unknown.rows)
        assertFalse(unknown.provenNone)
        val proven = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0,
            subtitleTruth = "manifest_proven",
        )
        assertTrue(CcSheetPolicy.Row.CHECKING in proven.rows)
        assertFalse(proven.provenNone)
    }

    @Test
    fun ccProvenTracksSettleNoneAfterTrackReport() {
        // APK4643 supersedes the old Checking rule: Media3 reports
        // every group of the playing copy at once, so tracksKnown
        // with no text track is settled none for THIS copy (stale
        // stored claim vs player list), never Checking forever.
        // Before any report, proven still reads Checking.
        val before = CcSheetPolicy.plan(
            tracksKnown = false, subtitleTrackCount = 0,
            subtitleTruth = "manifest_proven",
        )
        assertTrue(CcSheetPolicy.Row.CHECKING in before.rows)
        val plan = CcSheetPolicy.plan(
            tracksKnown = true, subtitleTrackCount = 0,
            subtitleTruth = "manifest_proven",
        )
        assertTrue(CcSheetPolicy.Row.NO_SUBTITLES in plan.rows)
        assertFalse(CcSheetPolicy.Row.CHECKING in plan.rows)
        assertTrue(plan.offSelected)
        assertFalse(plan.provenNone)
    }
}
