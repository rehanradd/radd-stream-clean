package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * RAM cap on the service-side Auto default (30 Dec 2026): screen +
 * network alone armed a low-RAM device at 720p and autoStartBundle
 * swapped onto it, heavy enough to freeze before the first frame.
 * The ceiling is the existing DeviceTier policy (LOW 480p, MID/HIGH
 * 720p); only Auto's own default seed is capped — a remembered or
 * manual quality, a locked winner, and a retryActive exact-copy
 * reload stand exactly as chosen.
 */
class PlaybackServiceAutoRamCapTest {

    private val full = listOf("1080p", "720p", "480p", "360p")

    // ── bundle default: screen + network, held to the RAM ceiling ──

    @Test fun `low RAM phone and tablet start at 480p on a fast link`() {
        assertEquals(
            "480p",
            bundleAutoDefaultBandFor(full, isTablet = false, isSlowNetwork = false, RamTier.LOW),
        )
        assertEquals(
            "480p",
            bundleAutoDefaultBandFor(full, isTablet = true, isSlowNetwork = false, RamTier.LOW),
        )
    }

    @Test fun `mid and high RAM keep the 720p auto default`() {
        assertEquals(
            "720p",
            bundleAutoDefaultBandFor(full, isTablet = false, isSlowNetwork = false, RamTier.MID),
        )
        assertEquals(
            "720p",
            bundleAutoDefaultBandFor(full, isTablet = true, isSlowNetwork = false, RamTier.HIGH),
        )
    }

    @Test fun `slow link still starts at 480p on every tier`() {
        for (tier in RamTier.entries) {
            assertEquals(
                "480p",
                bundleAutoDefaultBandFor(full, isTablet = false, isSlowNetwork = true, tier),
            )
        }
    }

    @Test fun `RAM ceiling is hard where the slow-network target is soft`() {
        // 3745 step-up seed: MID slow on 360+720 starts 720, never
        // pixelated 360. LOW must not inherit that step-up past its
        // ceiling — 360 is the honest light start there.
        val ladder = listOf("360p", "720p")
        assertEquals(
            "720p",
            bundleAutoDefaultBandFor(ladder, isTablet = false, isSlowNetwork = true, RamTier.MID),
        )
        assertEquals(
            "360p",
            bundleAutoDefaultBandFor(ladder, isTablet = false, isSlowNetwork = true, RamTier.LOW),
        )
        assertEquals(
            "360p",
            bundleAutoDefaultBandFor(ladder, isTablet = false, isSlowNetwork = false, RamTier.LOW),
        )
    }

    @Test fun `no rung at or below the ceiling keeps the only honest start`() {
        assertEquals(
            "720p",
            bundleAutoDefaultBandFor(
                listOf("720p", "1080p"), isTablet = false, isSlowNetwork = false, RamTier.LOW,
            ),
        )
        assertEquals(
            "1080p",
            bundleAutoDefaultBandFor(
                listOf("1080p"), isTablet = false, isSlowNetwork = false, RamTier.LOW,
            ),
        )
        assertNull(
            bundleAutoDefaultBandFor(emptyList(), isTablet = false, isSlowNetwork = false, RamTier.LOW),
        )
    }

    // ── the cap itself ──────────────────────────────────────────────

    @Test fun `cap fits an above-ceiling band to the highest rung below it`() {
        assertEquals("480p", capAutoDefaultBandForRamTier("1080p", RamTier.LOW, full))
        assertEquals("720p", capAutoDefaultBandForRamTier("1080p", RamTier.MID, full))
        assertEquals("720p", capAutoDefaultBandForRamTier("2160p", RamTier.HIGH, full))
        // Compound server bands carry their height as a token.
        assertEquals("480p", capAutoDefaultBandForRamTier("720p Hindi", RamTier.LOW, full))
    }

    @Test fun `cap never raises a band and never guesses an unknown one`() {
        assertEquals("480p", capAutoDefaultBandForRamTier("480p", RamTier.LOW, full))
        assertEquals("360p", capAutoDefaultBandForRamTier("360p", RamTier.HIGH, full))
        assertEquals("unknown", capAutoDefaultBandForRamTier("unknown", RamTier.LOW, full))
        assertNull(capAutoDefaultBandForRamTier(null, RamTier.LOW, full))
    }

    // ── arm gates: remembered quality always wins ───────────────────

    @Test fun `auto default seed is capped, remembered quality is not`() {
        // Auto's own seed on low RAM: capped.
        assertEquals(
            "480p",
            autoArmSeedBandForRamTier(
                "720p", auto = true, explicitOrLockedStart = false,
                retryActive = false, RamTier.LOW, full,
            ),
        )
        // Remembered Settings default: resolver turns Auto off, so
        // the seed stands even though it is above the ceiling.
        assertEquals(
            "1080p",
            autoArmSeedBandForRamTier(
                "1080p", auto = false, explicitOrLockedStart = false,
                retryActive = false, RamTier.LOW, full,
            ),
        )
        // Explicit tap / locked race winner: exact.
        assertEquals(
            "1080p",
            autoArmSeedBandForRamTier(
                "1080p", auto = true, explicitOrLockedStart = true,
                retryActive = false, RamTier.LOW, full,
            ),
        )
        // retryActive exact-copy reload: this copy, exact band.
        assertEquals(
            "720p",
            autoArmSeedBandForRamTier(
                "720p", auto = true, explicitOrLockedStart = false,
                retryActive = true, RamTier.LOW, full,
            ),
        )
    }

    @Test fun `landed 720 handle no longer outranks the low RAM cap`() {
        // The staged-winner shape: landed handle and plan both name
        // 720p, so capping the plan seed alone changed nothing —
        // autoArmStartBand returned the landed band. Both seeds are
        // capped before the arm truth runs.
        val landed = autoArmSeedBandForRamTier(
            "720p", auto = true, explicitOrLockedStart = false,
            retryActive = false, RamTier.LOW, full,
        )
        val planned = autoArmSeedBandForRamTier(
            "720p", auto = true, explicitOrLockedStart = false,
            retryActive = false, RamTier.LOW, full,
        )
        assertEquals(
            "480p",
            autoArmStartBand(
                landedBand = landed, planStartBand = planned,
                auto = true, explicitStart = false, rungBands = full,
            ),
        )
        // Same shape on MID: 720p stands.
        val landedMid = autoArmSeedBandForRamTier(
            "720p", auto = true, explicitOrLockedStart = false,
            retryActive = false, RamTier.MID, full,
        )
        assertEquals(
            "720p",
            autoArmStartBand(
                landedBand = landedMid, planStartBand = landedMid,
                auto = true, explicitStart = false, rungBands = full,
            ),
        )
    }
}
