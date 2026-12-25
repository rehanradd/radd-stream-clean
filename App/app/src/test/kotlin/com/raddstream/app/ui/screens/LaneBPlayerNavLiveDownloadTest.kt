package com.raddstream.app.ui.screens

import com.raddstream.app.player.AspectMode
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.navigation.HomeBackAction
import com.raddstream.app.ui.navigation.homeBackAction
import com.raddstream.app.viewmodel.episodeBandSizeBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B (25 Dec 2026): pillarbox fill-width, back-seat overlap,
 * Home back over a stack, Live inline height cap, download size
 * truth. Flaws first in each test name/comment.
 */
class LaneBPlayerNavLiveDownloadTest {

    @Test
    fun `widescreen fills width narrow and pip fit whole`() {
        // 16:9 on a tall phone: Fill width, no large side bars.
        assertEquals(
            AspectMode.FIXED_WIDTH,
            PlayerAuditPolicy.effectiveAspectMode(
                AspectMode.FIXED_WIDTH, 16f / 9f, inPip = false,
            ),
        )
        // 4:3 SD and unknown size: whole picture, never huge crop.
        assertEquals(
            AspectMode.FIT,
            PlayerAuditPolicy.effectiveAspectMode(
                AspectMode.FIXED_WIDTH, 4f / 3f, inPip = false,
            ),
        )
        assertEquals(
            AspectMode.FIT,
            PlayerAuditPolicy.effectiveAspectMode(
                AspectMode.FIXED_WIDTH, null, inPip = false,
            ),
        )
        // PiP always whole; viewer Crop/Stretch honoured exactly.
        assertEquals(
            AspectMode.FIT,
            PlayerAuditPolicy.effectiveAspectMode(
                AspectMode.ZOOM, 16f / 9f, inPip = true,
            ),
        )
        assertEquals(
            AspectMode.FILL,
            PlayerAuditPolicy.effectiveAspectMode(
                AspectMode.FILL, 4f / 3f, inPip = false,
            ),
        )
        // Honest labels: whole picture / stretch, never 100%.
        assertEquals("Whole picture", AspectMode.FIT.label)
        assertEquals("Stretch", AspectMode.FILL.label)
        assertEquals("Fill width", AspectMode.FIXED_WIDTH.label)
    }

    @Test
    fun `reset chip only for crop stretch and buffering clears back seat`() {
        assertFalse(
            PlayerAuditPolicy.aspectResetChipVisible(
                AspectMode.FIXED_WIDTH, locked = false,
                inPip = false, pureCinema = false,
            ),
        )
        assertTrue(
            PlayerAuditPolicy.aspectResetChipVisible(
                AspectMode.ZOOM, locked = false,
                inPip = false, pureCinema = false,
            ),
        )
        assertFalse(
            PlayerAuditPolicy.aspectResetChipVisible(
                AspectMode.ZOOM, locked = true,
                inPip = false, pureCinema = false,
            ),
        )
        // Pill beside the 48dp back seat, not over it.
        assertEquals(72, PlayerAuditPolicy.bufferingPillStartDp(true))
        assertEquals(14, PlayerAuditPolicy.bufferingPillStartDp(false))
    }

    @Test
    fun `home back pops over stack and only root warns then exits`() {
        assertEquals(
            HomeBackAction.Pop,
            homeBackAction(nowMs = 10_000L, lastWarnMs = 9_500L, hasPrevious = true),
        )
        assertEquals(
            HomeBackAction.Warn,
            homeBackAction(nowMs = 10_000L, lastWarnMs = 0L, hasPrevious = false),
        )
        assertEquals(
            HomeBackAction.Exit,
            homeBackAction(nowMs = 11_000L, lastWarnMs = 10_000L, hasPrevious = false),
        )
        assertEquals(
            HomeBackAction.Warn,
            homeBackAction(nowMs = 13_000L, lastWarnMs = 10_000L, hasPrevious = false),
        )
    }

    @Test
    fun `live inline capped in landscape full width in portrait`() {
        // Portrait phone: full width, channels below as before.
        assertEquals(360, liveInlineVideoWidthDp(360, 740))
        // Landscape: capped so search/chips/rows stay on screen.
        val landscape = liveInlineVideoWidthDp(740, 360)
        assertTrue(landscape in 200 until 740)
        assertEquals(268, landscape)
        assertEquals(0, liveInlineVideoWidthDp(0, 360))
    }

    private fun option(sizeBytes: Long?, truth: String?) = QualityOption(
        band = "480p", title = "480p", streamId = "1", playUrl = null,
        sizeBytes = sizeBytes, copySizeBytes = sizeBytes, sizeTruth = truth,
        backupHandles = emptyList(), playsHere = true,
        resumable = true, copies = 1, isProviderPage = false,
    )

    @Test
    fun `download size is per band or omitted never copy size`() {
        // Whole-copy size must not price a 480p pick.
        val copyOnly = option(3_000_000_000L, "copy_exact_not_per_band")
        assertNull(copyOnly.honestPerBandSizeBytes)
        assertEquals("Copy size 3.0 GB", copyOnly.sizeLine)
        // Real per-band / estimate sizes still show.
        assertEquals(
            400_000_000L,
            option(400_000_000L, "exact").honestPerBandSizeBytes,
        )
        assertNull(option(null, "unknown").honestPerBandSizeBytes)
        assertNull(option(513L, "exact").honestPerBandSizeBytes)
    }

    @Test
    fun `season chip never priced by higher band size`() {
        val only1080 = mapOf<String, Long?>("1080p" to 900_000_000L)
        // 480p chip: size omitted, not the 1080p copy's 900 MB.
        assertNull(episodeBandSizeBytes(only1080, "480p"))
        assertEquals(900_000_000L, episodeBandSizeBytes(only1080, "1080p"))
        // At-or-below carry still prices the copy that saves.
        val mixed = mapOf<String, Long?>(
            "720p" to 800_000_000L, "480p" to 400_000_000L,
        )
        assertEquals(400_000_000L, episodeBandSizeBytes(mixed, "480p"))
        assertEquals(800_000_000L, episodeBandSizeBytes(mixed, "1080p"))
    }
}
