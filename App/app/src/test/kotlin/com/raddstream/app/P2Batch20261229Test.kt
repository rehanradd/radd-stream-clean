package com.raddstream.app

import com.raddstream.app.data.downloads.downloadProtocolVerdict
import com.raddstream.app.data.downloads.joinBudgetRemainingMs
import com.raddstream.app.network.models.LinkClassification
import com.raddstream.app.network.models.LinkKind
import com.raddstream.app.network.models.PlayProtocol
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.SourceDetail
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.advanceCandidateOrder
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.repository.PlayV2Outcome
import com.raddstream.app.repository.parsePlayErrorEnvelope
import com.raddstream.app.viewmodel.downloadPreflight
import com.raddstream.app.viewmodel.verifiedQualityCanSave
import com.raddstream.app.viewmodel.verifiedQualityDownloadVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// P2 batch: play envelope sealed, unknown not progressive,
// conditional single verdict, bounded join budget, shared saver
// verdict (no dashShape), unknown-band advance order.
class P2Batch20261229Test {

    private fun recipe(
        id: String,
        protocol: String? = "hls",
        servingStatus: String? = null,
    ) = WireRecipe(
        recipeId = id,
        protocol = protocol,
        servingStatus = servingStatus,
    )

    @Test
    fun playHttpEnvelopeKeepsRefusalTruth() {
        val refused = parsePlayErrorEnvelope(
            403,
            """{"reason":"premium","code":"vip_only","retry_after":30,""" +
                """"request_id":"r1","quality_unavailable":true}""",
        )
        assertEquals(403, refused.httpStatus)
        assertEquals("premium", refused.reason)
        assertEquals("vip_only", refused.code)
        assertEquals(30L, refused.retryAfter)
        assertEquals("r1", refused.requestId)
        assertTrue(refused.qualityUnavailable)
        // Unparseable body is still a named refusal, not transient.
        val bare = parsePlayErrorEnvelope(404, "not json")
        assertEquals(404, bare.httpStatus)
        assertEquals(null, bare.reason)
        assertTrue(bare is PlayV2Outcome.Refused)
    }

    @Test
    fun unknownLinkNeverSynthesizesProgressive() {
        assertEquals(
            PlayProtocol.UNKNOWN,
            LinkClassification.protocolOf(
                LinkKind.UNKNOWN, Playability.STREAM,
            ),
        )
        assertEquals(
            Playability.UNKNOWN,
            LinkClassification.playabilityFromWire(
                kind = "quantum", playability = null, playable = null,
                downloadable = null, resumable = false, hasHandle = true,
            ),
        )
        val assessed = LinkClassification.classify(
            SourceDetail(
                streamId = "h1",
                playUrl = "https://example.invalid/stream?id=h1",
                kind = null,
                playability = "stream",
                status = "active",
            ),
        )
        assertEquals(LinkKind.UNKNOWN, assessed.kind)
        assertEquals(PlayProtocol.UNKNOWN, assessed.protocol)
        assertTrue(assessed.playableHere)
    }

    @Test
    fun conditionalDownloadSingleVerdictFlag() {
        val conditionalPlan = RecipePlan(
            recipes = listOf(recipe("c", servingStatus = "conditional")),
            protocol = "hls",
        )
        val verdict = downloadProtocolVerdict("hls", conditionalPlan)
        assertFalse(verdict.refused)
        assertTrue(verdict.conditional)
        // Proven saver beside conditional clears the flag.
        val mixed = downloadProtocolVerdict(
            "hls",
            RecipePlan(
                recipes = listOf(
                    recipe("c", servingStatus = "conditional"),
                    recipe("p", servingStatus = "proven"),
                ),
                protocol = "hls",
            ),
        )
        assertFalse(mixed.conditional)
        // Unknown truth is not conditional.
        val unknown = downloadProtocolVerdict(
            "hls", RecipePlan(recipes = listOf(recipe("u"))),
        )
        assertFalse(unknown.conditional)
        // Unknown beside conditional does not cancel the
        // flag; only a proven saver above cleared it.
        val unknownConditional = downloadProtocolVerdict(
            "hls",
            RecipePlan(
                recipes = listOf(
                    recipe("u"),
                    recipe("c", servingStatus = "conditional"),
                ),
                protocol = "hls",
            ),
        )
        assertTrue(unknownConditional.conditional)
        // Prepare door: conditional saves flagged, dead refuses.
        val quality = VerifiedDownloadQuality(
            quality = "720p", streamId = "h", protocol = "hls",
            servingStatus = "conditional",
            recipes = conditionalPlan.recipes,
        )
        val qualityVerdict = verifiedQualityDownloadVerdict(quality)
        assertTrue(qualityVerdict.canSave)
        assertTrue(qualityVerdict.conditional)
        assertTrue(verifiedQualityCanSave(quality))
        assertFalse(
            verifiedQualityCanSave(
                quality.copy(servingStatus = "dead"),
            ),
        )
        assertFalse(
            verifiedQualityCanSave(
                quality.copy(canDownloadWire = false),
            ),
        )
    }

    @Test
    fun sharedSaverVerdictRefusesDashEveryDoor() {
        val dashPlan = RecipePlan(
            recipes = listOf(recipe("d", protocol = "dash")),
            protocol = "dash",
        )
        assertTrue(downloadProtocolVerdict("dash", dashPlan).refused)
        val option = QualityOption(
            band = "720p", title = "720p", streamId = "",
            playUrl = null, sizeBytes = null,
            backupHandles = emptyList(), playsHere = true,
            resumable = true, copies = 1, isProviderPage = false,
            protocol = "dash", recipePlan = dashPlan,
        )
        assertFalse(downloadPreflight(option).canSave)
        // Mixed dash+hls saves as hls through the same verdict.
        val mixedPlan = RecipePlan(
            recipes = listOf(
                recipe("d", protocol = "dash"), recipe("h"),
            ),
            protocol = "dash",
        )
        assertTrue(
            downloadPreflight(
                option.copy(recipePlan = mixedPlan),
            ).canSave,
        )
    }

    @Test
    fun boundedJoinBudgetNeverNegative() {
        assertEquals(3_000L, joinBudgetRemainingMs(10_000L, 7_000L))
        assertEquals(0L, joinBudgetRemainingMs(10_000L, 12_000L))
    }

    @Test
    fun unknownBandAdvancesLast() {
        // Current 720: same, lower taller-first, unknown last;
        // known higher sorts before unknown but caller filters it.
        assertEquals(
            listOf(2, 4, 1, 3, 0),
            advanceCandidateOrder(
                720,
                listOf(
                    0 to null, 1 to 480, 2 to 720, 3 to 1080, 4 to 540,
                ),
            ),
        )
        // Current unknown: known bands before unknown, taller first.
        assertEquals(
            listOf(1, 2, 0),
            advanceCandidateOrder(
                null,
                listOf(0 to null, 1 to 1080, 2 to 480),
            ),
        )
    }
}
