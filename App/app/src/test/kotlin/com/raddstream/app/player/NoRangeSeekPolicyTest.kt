package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoRangeSeekPolicyTest {

    @Test fun skipBytesScalesWithTargetFraction() {
        // 700 MB file, resume at half of a 2 h title: ~350 MB prefix.
        val bytes = NoRangeSeekPolicy.skipBytes(
            sizeBytes = 700L * 1024 * 1024,
            targetMs = 3_600_000L,
            durationMs = 7_200_000L,
        )
        assertEquals(350L * 1024 * 1024, bytes)
    }

    @Test fun skipBytesUnknownStaysUnknown() {
        assertNull(NoRangeSeekPolicy.skipBytes(0L, 60_000L, 7_200_000L))
        assertNull(NoRangeSeekPolicy.skipBytes(700L, 60_000L, 0L))
        assertNull(NoRangeSeekPolicy.skipBytes(700L, 0L, 7_200_000L))
    }

    @Test fun deadlineScalesWithSkipBytesOverThroughput() {
        // 350 MB skip at a measured 5 MB/s (capped to 4 MiB/s):
        // ~87 s raw, 1.5x headroom + 5 s, inside the ceiling.
        val deadline = NoRangeSeekPolicy.skipDeadlineMs(
            sizeBytes = 700L * 1024 * 1024,
            targetMs = 3_600_000L,
            durationMs = 7_200_000L,
            measuredBytesPerSec = 5L * 1024 * 1024,
        )
        assertTrue(deadline > 120_000L)
        assertTrue(deadline <= NoRangeSeekPolicy.MAX_DEADLINE_MS)
        // Same skip on a slow link hits the ceiling, never past it.
        assertEquals(
            NoRangeSeekPolicy.MAX_DEADLINE_MS,
            NoRangeSeekPolicy.skipDeadlineMs(
                700L * 1024 * 1024, 3_600_000L, 7_200_000L, 100_000L,
            ),
        )
    }

    @Test fun deadlineNeverShortensExistingBudget() {
        // Tiny skip, fast link: floor keeps today's ~60 s allowance.
        assertEquals(
            NoRangeSeekPolicy.MIN_DEADLINE_MS,
            NoRangeSeekPolicy.skipDeadlineMs(
                10L * 1024 * 1024, 60_000L, 7_200_000L, 50L * 1024 * 1024,
            ),
        )
        // Unknown size/duration: ceiling, spent only while bytes flow.
        assertEquals(
            NoRangeSeekPolicy.MAX_DEADLINE_MS,
            NoRangeSeekPolicy.skipDeadlineMs(0L, 3_600_000L, 0L, 0L),
        )
    }

    @Test fun progressingNeedsDeadlineAndByteAdvance() {
        assertTrue(NoRangeSeekPolicy.skipStillProgressing(120_000L, 90_000L, 1_000L))
        // Byte-stall ends protection even inside the deadline.
        assertFalse(NoRangeSeekPolicy.skipStillProgressing(120_000L, 90_000L, 6_000L))
        // Deadline expiry ends protection even while bytes flow.
        assertFalse(NoRangeSeekPolicy.skipStillProgressing(120_000L, 120_000L, 0L))
        assertFalse(NoRangeSeekPolicy.skipStillProgressing(0L, 0L, 0L))
    }

    @Test fun honestNoSeekOnlyForProvenUnseekableSoleCopy() {
        assertTrue(
            NoRangeSeekPolicy.honestNoSeekRoute(
                rangeSupported = false,
                extractorSeekable = false,
                firstFrameRendered = true,
                directProgressive = true,
                hasNextPrint = false,
            ),
        )
        // Seekable SeekMap (MP4): reopen-at-offset can land — keep it.
        assertFalse(
            NoRangeSeekPolicy.honestNoSeekRoute(false, true, true, true, false),
        )
        // A next print may be Range-capable: hop first, as today.
        assertFalse(
            NoRangeSeekPolicy.honestNoSeekRoute(false, false, true, true, true),
        )
        // Unknown Range truth proves nothing.
        assertFalse(
            NoRangeSeekPolicy.honestNoSeekRoute(null, false, true, true, false),
        )
        // Before a frame, unseekable may just be unprepared.
        assertFalse(
            NoRangeSeekPolicy.honestNoSeekRoute(false, false, false, true, false),
        )
    }
}
