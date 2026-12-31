package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.viewmodel.mintedProvenAudioLanguages
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Video-first truth (31 Dec 2026): unknown quality reads Auto and
 * unknown audio reads Original (owner label); minted copy or actual
 * player tracks replace them with the real value. Never a guessed
 * named language. Explicit viewer pick paints at once.
 */
class DetailTrackTruth20261231Test {

    private val hindiChip = listOf(DetailLanguageChip("Hindi", "hindi"))

    @Test
    fun qualityUnknownReadsAutoUntilMintOrTracks() {
        assertEquals(
            DETAIL_UNKNOWN_QUALITY_LABEL,
            detailQualityPillLabel(LadderForScope.AUTO, mintedBand = null, playerHeight = null),
        )
        assertEquals(
            DETAIL_UNKNOWN_QUALITY_LABEL,
            detailQualityPillLabel(null, mintedBand = "auto", playerHeight = null),
        )
        assertEquals(
            DETAIL_UNKNOWN_QUALITY_LABEL,
            detailQualityPillLabel(null, mintedBand = "unspecified", playerHeight = null),
        )
    }

    @Test
    fun qualityUpdatesFromMintedBandThenActualHeight() {
        assertEquals("720p", detailQualityPillLabel(null, mintedBand = "720p", playerHeight = null))
        assertEquals("4K", detailQualityPillLabel(null, mintedBand = "2160p", playerHeight = null))
        // Actual variant wins over minted band and manual pick.
        assertEquals("480p", detailQualityPillLabel("1080p", mintedBand = "720p", playerHeight = 480))
        // Explicit manual pick paints before mint (pick feedback).
        assertEquals("1080p", detailQualityPillLabel("1080p", mintedBand = null, playerHeight = null))
    }

    @Test
    fun audioUnknownReadsOriginalUntilMintOrTracks() {
        // Region/card Hindi guess, not explicit, no minted proof.
        assertEquals(
            DETAIL_UNKNOWN_AUDIO_LABEL,
            detailAudioPillLabel(hindiChip, "hindi", explicitPick = false, emptyList(), null),
        )
        // No proven language: Original unknown label.
        assertEquals(
            DETAIL_UNKNOWN_AUDIO_LABEL,
            detailAudioPillLabel(
                listOf(DetailLanguageChip("Original", "")),
                null, explicitPick = false, emptyList(), null,
            ),
        )
    }

    @Test
    fun audioUpdatesFromMintedProofThenActualTrack() {
        assertEquals(
            "Hindi",
            detailAudioPillLabel(hindiChip, "hindi", false, listOf("hindi", "korean"), null),
        )
        // Minted copy proves Korean only: Hindi guess must not paint.
        assertEquals(
            "Korean",
            detailAudioPillLabel(hindiChip, "hindi", false, listOf("korean"), null),
        )
        // Actual selected player track wins over everything.
        assertEquals(
            "Urdu",
            detailAudioPillLabel(hindiChip, "hindi", true, listOf("hindi"), "Urdu"),
        )
        // Explicit pick paints before mint (pick feedback).
        assertEquals(
            "Hindi",
            detailAudioPillLabel(hindiChip, "hindi", true, emptyList(), null),
        )
    }

    @Test
    fun mintedAudioNeedsManifestProofOrTrackObjects() {
        // Registry claim only: not pill truth.
        assertEquals(
            emptyList<String>(),
            mintedProvenAudioLanguages(
                WireRecipe(audioTruth = "registry_claimed_unproven", audioLanguages = listOf("Hindi")),
            ),
        )
        assertEquals(
            listOf("hindi"),
            mintedProvenAudioLanguages(
                WireRecipe(audioTruth = "manifest_proven", audioLanguages = listOf("Hindi")),
            ),
        )
        assertEquals(
            listOf("korean"),
            mintedProvenAudioLanguages(
                WireRecipe(audioTracks = listOf(WireTrack(language = "Korean"))),
            ),
        )
    }
}
