package com.raddstream.app.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 27 Dec 2026: player error / fallback / retry / quality classification
 * truth. Owned fixtures only (example.invalid shapes, no catalog link).
 */
class PlayerErrorFallbackQuality20261227Test {

    @Test fun errorClassCoversTimeoutPermissionAudioTrack() {
        assertEquals(
            "timeout",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_TIMEOUT, 0),
        )
        assertEquals(
            "http_status",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, 403),
        )
        assertEquals(
            "decode",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, 0),
        )
    }

    @Test fun humanWordsCoverDecoderParseDrmTimeoutRange() {
        val phone = "This phone could not play this video."
        assertEquals(phone, humanizeErrorSummary("ERROR_CODE_DECODING_FORMAT_UNSUPPORTED x"))
        assertEquals(phone, humanizeErrorSummary("ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES x"))
        assertEquals(phone, humanizeErrorSummary("ERROR_CODE_AUDIO_TRACK_INIT_FAILED x"))
        assertEquals(
            "This couldn't be played. Try another quality.",
            humanizeErrorSummary("ERROR_CODE_PARSING_MANIFEST_MALFORMED x"),
        )
        assertEquals(
            "This couldn't be played. Try another quality.",
            humanizeErrorSummary("ERROR_CODE_DRM_LICENSE_EXPIRED x"),
        )
        assertEquals(
            "Internet is slow. Check your internet and try again.",
            humanizeErrorSummary("ERROR_CODE_TIMEOUT x"),
        )
        // Range refusal is the copy refusing, never viewer-internet words.
        assertEquals(
            "This couldn't be played. Please try again.",
            humanizeErrorSummary("ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE x"),
        )
        assertEquals(
            "This couldn't be played. Please try again.",
            humanizeErrorSummary("ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED x"),
        )
    }

    @Test fun bandHeightAndRefusalTruth() {
        assertEquals(1440, BandFallbackPolicy.heightOf("2k"))
        assertEquals(1440, BandFallbackPolicy.heightOf("qhd"))
        assertEquals(1440, BandFallbackPolicy.heightOf("1440p"))
        assertEquals(
            "1080p",
            BandFallbackPolicy.nextLowerBand(
                "2k", listOf("2160p", "1440p", "1080p", "720p"), setOf("2k"),
            ),
        )
        assertTrue(BandFallbackPolicy.isRefusedStatus(401))
        assertFalse(BandFallbackPolicy.isRefusedStatus(429))
        assertFalse(BandFallbackPolicy.isRefusedStatus(503))
    }

    @Test fun stepDownNeverStepsUpOrSkips() {
        val director = AutoQualityDirector()
        director.configure(
            listOf(
                LadderRung("2160p", "h-4k"),
                LadderRung("1440p", "h-1440"),
                LadderRung("1080p", "h-1080"),
                LadderRung("720p", "h-720"),
                LadderRung("480p", "h-480"),
                LadderRung("sd", "h-sd"),
            ),
            "2160p", auto = true,
        )
        // 1440p steps to 1080p, never past it as unknown=720p.
        assertEquals("1080p", director.lowerRungThan("1440p")?.band)
        assertEquals("1080p", director.lowerRungThan("2k")?.band)
        // 360p is a real height: no rung below it here, never up to 480p.
        assertNull(director.lowerRungThan("360p"))
        // A truly unknown word keeps the 720p nominal contract.
        assertEquals("480p", director.lowerRungThan("unspecified")?.band)
        // Ladder order preserved: 480p still steps to sd, sd is bottom.
        assertEquals("sd", director.lowerRungThan("480p")?.band)
        assertNull(director.lowerRungThan("sd"))
    }
}
