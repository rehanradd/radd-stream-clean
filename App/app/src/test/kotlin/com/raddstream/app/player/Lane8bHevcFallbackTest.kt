package com.raddstream.app.player

import androidx.media3.common.PlaybackException
import com.raddstream.app.network.models.Playability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane8b HEVC fallback proof checklist (code level; device/Limrun
 * proof still owed on a non-HEVC device with an HEVC-only copy):
 *
 *  1. Every Media3 decoder code counts as a decoder failure --
 *     especially DECODING_FORMAT_UNSUPPORTED / DECODER_INIT_FAILED /
 *     DECODING_FORMAT_EXCEEDS_CAPABILITIES, which is what a cheap
 *     SoC without HEVC (or past its 4K/10-bit capability) raises.
 *     The old check knew only DECODING_FAILED, so those copies got
 *     no decoder retry at all.
 *  2. The bounded sequence per rendition: software-decoder retry
 *     once, other-decoder-mode retry once, then hop to the next
 *     copy (which may be AVC) -- never an unbounded same-copy loop.
 *  3. IO/host errors are NOT decoder failures (host hop owns them).
 */
class Lane8bHevcFallbackTest {

    @Test
    fun everyDecoderCodeIsADecoderFailure() {
        val codes = listOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        )
        for (code in codes) {
            assertTrue("error code $code must be a decoder failure",
                isDecoderFailure(code))
            assertFalse("decoder code $code must not host-hop",
                shouldTryNextRecipeHost(code, ourRateLimit = false,
                    isLocalCopy = false))
        }
    }

    @Test
    fun ioErrorsAreNotDecoderFailures() {
        val codes = listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_TIMEOUT,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        )
        for (code in codes) {
            assertFalse("IO code $code is not a decoder failure",
                isDecoderFailure(code))
        }
    }

    @Test
    fun hevcUnsupportedSequenceIsBoundedThenHops() {
        // Two ranked copies: HEVC-only best, AVC fallback.
        fun rung(rank: Int, handle: String) = PlaybackRendition(
            rank = rank,
            releaseId = 7,
            print = PrintInfo(label = "Title"),
            playback = PlaybackInfo(
                playUrl = "http://127.0.0.1:8080/api/v1/stream?id=$handle",
                streamId = handle,
                label = "Fast direct",
                kind = "direct",
                playabilityWire = Playability.STREAM.wire,
                resumable = true,
            ),
        )
        val machine = FailoverStateMachine(
            listOf(rung(1, "h-hevc"), rung(2, "h-avc")),
            PlaybackFailurePolicy(retrySame = 1, maxRanks = 2, backoffMs = 500),
        )
        assertEquals(0, machine.selectInitial())
        fun hevcFailure() = machine.onFailure(
            "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED",
            beforeFirstFrame = true,
            isDecodingFailed = isDecoderFailure(
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED),
            isSoftwareDecoderAvailable = true,
            currentDecoderMode = DecoderMode.HARDWARE,
        )
        // 1: same copy, software decoder. 2: same copy, other mode.
        // 3: bounded -- hops to the next copy instead of looping.
        assertTrue(hevcFailure() is FailoverDecision.RetryWithSoftwareDecoder)
        val second = hevcFailure()
        assertTrue(second is FailoverDecision.RetryWithOtherDecoderMode)
        assertEquals(DecoderMode.SOFTWARE,
            (second as FailoverDecision.RetryWithOtherDecoderMode).targetMode)
        val third = hevcFailure()
        assertTrue(
            "third HEVC failure must hop, was $third",
            third is FailoverDecision.Advance ||
                third is FailoverDecision.AdvanceBackup ||
                third is FailoverDecision.Handoff,
        )
    }
}
