package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3797 mega-fix pins: Auto arm, director lock, chrome, subtitle pill. */
class B3797PlayerTest {

    private fun resolve(
        stagedBand: String?,
        stagedAuto: Boolean,
        explicit: Boolean,
        rungs: List<String>,
        defaultBand: String = "auto",
        defaultSet: Boolean = false,
    ) = resolveStagedStart(
        stagedStartBand = stagedBand,
        stagedAuto = stagedAuto,
        stagedExplicit = explicit,
        defaultBand = defaultBand,
        defaultBandSet = defaultSet,
        autoDefaultBand = AutoDefaultQuality.clampToLadder("720p", rungs),
        rungBands = rungs,
        dataSaver = false,
        onWifi = true,
    )

    @Test
    fun `play no hand-pick arms auto - movie and episode ladder`() {
        // Queen/One Piece: winner band is not the auto pointer and the
        // staging said auto=false, but explicit=false (Play, no pick)
        // must still resolve Auto. Ramparts already did.
        val movie = resolve("1080p", stagedAuto = false, explicit = false, rungs = listOf("1080p", "720p", "480p"))
        assertTrue(movie.auto)
        assertEquals("720p", movie.band)
        val episode = resolve("480p", stagedAuto = false, explicit = false, rungs = listOf("720p", "480p"))
        assertTrue(episode.auto)
        assertEquals(
            "Auto · 720P",
            PlayerUiState(qualityAuto = episode.auto, qualityBand = episode.band).qualityChoiceLabel,
        )
    }

    @Test
    fun `single rung play arms auto dot band`() {
        val single = resolve("720p", stagedAuto = false, explicit = false, rungs = listOf("720p"))
        assertTrue(single.auto)
        assertEquals("720p", single.band)
        assertEquals(
            "Auto · 720P",
            PlayerUiState(qualityAuto = true, qualityBand = "720p").qualityChoiceLabel,
        )
    }

    @Test
    fun `explicit rung and settings default stay bare`() {
        val picked = resolve("480p", stagedAuto = false, explicit = true, rungs = listOf("720p", "480p"))
        assertFalse(picked.auto)
        assertEquals("480p", picked.band)
        assertEquals(
            "480P",
            PlayerUiState(qualityAuto = false, qualityBand = "480p").qualityChoiceLabel,
        )
        val settings = resolve(
            "1080p", stagedAuto = false, explicit = false,
            rungs = listOf("1080p", "720p", "480p"),
            defaultBand = "480p", defaultSet = true,
        )
        assertFalse(settings.auto)
        assertEquals("480p", settings.band)
    }

    @Test
    fun `downloaded is never auto labelled`() {
        // Local arm sets qualityAuto=true internally; the label layer
        // reads Downloaded for a local rendition, bare band otherwise.
        val streaming = PlayerUiState(qualityAuto = true, qualityBand = "downloaded")
        assertTrue(streaming.qualityChoiceLabel != "Downloaded")
        assertEquals("720p", PlayerAuditPolicy.localQualityBand("720p", isLocal = true))
    }

    @Test
    fun `auto director locks once - no print switch on network drop`() {
        val director = AutoQualityDirector()
        val rungs = listOf(
            LadderRung(band = "1080p", streamId = "a", isHls = false),
            LadderRung(band = "720p", streamId = "b", isHls = false),
            LadderRung(band = "480p", streamId = "c", isHls = false),
        )
        director.configure(rungs, startBand = "720p", auto = true)
        director.lock()
        assertTrue(director.isAuto())
        assertTrue(director.isLocked)
        assertFalse(director.isEnabled())
        // Terrible throughput samples + stalls: still the locked rung.
        repeat(20) { director.push(1_000L, 10_000L, it * 1_000L) }
        repeat(5) { director.noteBufferingStarted(it * 1_000L); director.noteBufferingEnded(it * 1_000L + 500L) }
        assertEquals("720p", director.targetBand())
        assertNull(director.stallStepDownTarget())
        assertEquals("720p", director.currentBand)
    }

    @Test
    fun `plain native cues always pill - embedded styles included`() {
        assertTrue(PlayerAuditPolicy.nativeCuePillEligible(true, false, false))
        assertFalse(PlayerAuditPolicy.nativeCuePillEligible(true, true, false))
        assertFalse(PlayerAuditPolicy.nativeCuePillEligible(true, false, true))
        assertFalse(PlayerAuditPolicy.nativeCuePillEligible(false, false, false))
    }

    @Test
    fun `bottom dialogue is plain, signs are positioned`() {
        val unset = Float.MIN_VALUE
        // SRT/VTT bottom dialogue: line -1 (number, from bottom), centred.
        assertFalse(PlayerAuditPolicy.nativeCuePositioned(-1f, 1, 0.5f))
        assertFalse(PlayerAuditPolicy.nativeCuePositioned(-2f, 1, unset))
        // Fractional bottom seat.
        assertFalse(PlayerAuditPolicy.nativeCuePositioned(0.9f, 0, 0.5f))
        // No placement at all.
        assertFalse(PlayerAuditPolicy.nativeCuePositioned(unset, -1, unset))
        // Top sign / middle line / off-centre position: Media3 keeps it.
        assertTrue(PlayerAuditPolicy.nativeCuePositioned(0.05f, 0, 0.5f))
        assertTrue(PlayerAuditPolicy.nativeCuePositioned(0.5f, 0, 0.5f))
        assertTrue(PlayerAuditPolicy.nativeCuePositioned(0f, 1, 0.5f))
        assertTrue(PlayerAuditPolicy.nativeCuePositioned(-1f, 1, 0.1f))
    }

    @Test
    fun `bottom chrome suppressed under blocking card`() {
        assertFalse(
            playerBottomChromeVisible(
                controlsVisible = true,
                startPhase = StartPhase.NONE,
                blockingCardVisible = true,
                resumeOfferVisible = false,
            ),
        )
        assertTrue(
            playerBottomChromeVisible(
                controlsVisible = true,
                startPhase = StartPhase.NONE,
                blockingCardVisible = false,
                resumeOfferVisible = false,
            ),
        )
    }
}
