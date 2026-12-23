package com.raddstream.app.player

import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.AutoRacePolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * APK4423 Stranger S1E1 first Auto tap: AUTO 1080P black 0:00.
 * 1f3f39f capped Detail/store/race seeds, but the service armed the
 * director on the LANDED bundle handle (server 1080 rung) before the
 * capped plan, so autoStartBundle saw director==landed and never
 * swapped down. These pin every first-tap seed/paint path.
 */
class AutoFirstTap4423Test {

    private val rungs = listOf("1080p", "720p", "480p")

    @Test fun `landed 1080 handle never outranks capped auto plan`() {
        assertEquals(
            "480p",
            autoArmStartBand(
                landedBand = "1080p", planStartBand = "480p",
                auto = true, explicitStart = false, rungBands = rungs,
            ),
        )
        // No staged plan (bundle ladder): best at/below ceiling.
        assertEquals(
            "720p",
            autoArmStartBand(
                landedBand = "1080p", planStartBand = null,
                auto = true, explicitStart = false, rungBands = rungs,
            ),
        )
        // Plan itself uncapped (legacy staging): still capped.
        assertEquals(
            "720p",
            autoArmStartBand(
                landedBand = "1080p", planStartBand = "1080p",
                auto = true, explicitStart = false, rungBands = rungs,
            ),
        )
    }

    @Test fun `failover landed band at or below ceiling stands, manual exact`() {
        assertEquals(
            "480p",
            autoArmStartBand("480p", "720p", auto = true, explicitStart = false, rungBands = rungs),
        )
        assertEquals(
            "1080p",
            autoArmStartBand("1080p", "480p", auto = false, explicitStart = true, rungBands = rungs),
        )
        // Sole above-ceiling copy still plays, honestly labelled.
        assertEquals(
            "1080p",
            autoArmStartBand(
                "1080p", null, auto = true, explicitStart = false,
                rungBands = listOf("1080p", "2160p"),
            ),
        )
    }

    @Test fun `auto default clamp never seeds 1080 beside a low rung`() {
        assertEquals(
            "360p",
            AutoDefaultQuality.clampToLadder("480p", listOf("360p", "1080p")),
        )
        // No at/below-ceiling rung at all: cheapest honest fallback.
        assertEquals(
            "1080p",
            AutoDefaultQuality.clampToLadder("480p", listOf("1440p", "1080p")),
        )
    }

    @Test fun `seed 720 crowns over seed 1080 same host`() {
        fun seedRecipe() = WireRecipe(
            recipeId = "s4423", band = "1080p", protocol = "progressive",
            bandTruth = "seed_unproven",
            qualityOptions = listOf("1080p", "720p", "480p").map {
                WireQualityOption(band = it, seedOnly = true, qualityTruth = "seed_unproven")
            },
        )
        val candidates = AutoRacePolicy.candidates(listOf(seedRecipe()), "480p", maxHeight = 720)
        val ready = candidates.map { it to it.band }
        assertEquals("720p", AutoRacePolicy.crown(ready, maxHeight = 720)?.first?.band)
    }

    @Test fun `race winner locked band is not relabelled by store cap`() {
        val ladderRungs = listOf(
            LadderRung("1080p", "w4423"), LadderRung("720p", "x4423"),
        )
        // Pointer seed: capped (existing 4414 rule).
        PlayerSessionStore.Instance.stageAutoLadder(
            "w4423", ladderRungs, "1080p", auto = true, autoBand = "1080p",
        )
        assertEquals(
            "720p",
            PlayerSessionStore.Instance.peekAutoLadder("w4423")?.startBand,
        )
        // Proven race winner after <=720 failed: label = actual band.
        PlayerSessionStore.Instance.stageAutoLadder(
            "w4423", ladderRungs, "1080p", auto = true, autoBand = "1080p",
            lockedWinner = true,
        )
        val plan = PlayerSessionStore.Instance.peekAutoLadder("w4423")
        assertEquals("1080p", plan?.startBand)
        assertEquals("1080p", plan?.autoBand)
    }
}
