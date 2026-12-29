package com.raddstream.app.network.models

import com.google.gson.Gson
import com.raddstream.app.data.QualityCategory
import com.raddstream.app.repository.copyPrepareTopLevelTruth
import com.raddstream.app.repository.parsePrepareErrorEnvelope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Contract proof fields: backend truth the app used to drop.
// Unknown/absent stays unknown; explicit negative proof gates.
class ContractProofFields20261229Test {

    private val gson = Gson()

    @Test fun downloadTopLevelProofCopiesOnlyToSameCopy() {
        val response = gson.fromJson(
            """
            {"ok":true,"success":true,"reason":"ready","code":"ok_code",
             "premium_permission":"tok123","retry_after":30,"request_id":"req-1",
             "copy_id":7,"host":"host-a","serving_status":"conditional",
             "link_proven":false,"host_proven":true,"proof_level":"D",
             "link_status":"active","host_status":"active",
             "registry_enabled":true,"hosts_enabled":true,
             "serving_conflict":false,"downloadable":true,"band":"540p",
             "qualities":[
               {"quality":"480p","stream_id":"h1","copy_id":7},
               {"quality":"720p","stream_id":"h2","copy_id":8}]}
            """.trimIndent(),
            DownloadPrepareResponse::class.java,
        )
        assertEquals("tok123", response.premiumPermission.premiumPermissionToken())
        assertEquals(30L, response.retryAfter)
        assertEquals("req-1", response.requestId)
        val same = copyPrepareTopLevelTruth(response.qualities[0], response)
        assertEquals(false, same.linkProven)
        assertEquals("D", same.proofLevel)
        assertEquals("host-a", same.host)
        assertEquals("ready", same.reason)
        // Conditional proof is not fatal: it serves and may
        // download, flagged conditionalDownload (Unverified).
        assertTrue(same.canServe)
        assertTrue(same.canDownload)
        assertTrue(same.conditionalDownload)
        val sibling = copyPrepareTopLevelTruth(response.qualities[1], response)
        assertNull(sibling.linkProven)
        assertNull(sibling.host)
        assertTrue(sibling.canServe)
        // Legacy payload with no proof at all still serves.
        assertTrue(VerifiedDownloadQuality(quality = "720p", streamId = "x").canServe)
    }

    @Test fun playTierAndDownloadOptionTruthParse() {
        val response = gson.fromJson(
            """
            {"ok":true,"success":true,"reason":"premium_required","code":"gate",
             "premium_permission":{"token":"ptok"},"retry_after_seconds":45,
             "request_id":"req-2","playable":true,
             "tiers":[{"band":"540p","quality":"480p","mode":"play","playable":true,
               "quality_category":"480p","exact_height":540,"mint_band":"540p",
               "can_download":false,"downloadable":false,"can_download_proven":false,
               "size_estimate_bytes":100,"size_estimate_low_bytes":80,
               "size_estimate_high_bytes":120,"audio_languages":["Hindi"],
               "subtitle_truth":"manifest_proven","subtitle_count":2,
               "host":"host-a","copy_id":7,"serving_status":"proven",
               "link_proven":true,"host_proven":true,"proof_level":"B"}],
             "download_options":[{"band":"540p","quality":"480p","mode":"download",
               "download_mode":"progressive","can_download":true,"downloadable":true,
               "filename":"a.mkv","exact_height":540,"mint_band":"540p",
               "size_estimate_low_bytes":80,"size_estimate_high_bytes":120,
               "audio_truth":"manifest_proven","subtitle_count":1,
               "link_proven":true,"host_proven":false,"proof_level":"C"}]}
            """.trimIndent(),
            WirePlayResponse::class.java,
        )
        assertEquals(true, response.ok)
        assertEquals("premium_required", response.reason)
        assertEquals("ptok", response.premiumPermission.premiumPermissionToken())
        assertEquals(45L, response.retryAfter)
        val tier = response.tiers.single()
        assertEquals("540p", tier.band)
        assertEquals(540, tier.exactHeight)
        assertEquals(false, tier.canDownloadWire)
        assertFalse(tier.canDownload)
        assertEquals(80L, tier.sizeEstimateLowBytes)
        assertEquals(2, tier.subtitleCount)
        val option = response.downloadOptions.single()
        assertEquals("540p", option.band)
        assertEquals(true, option.canDownloadWire)
        // Host unproven flags conditional, never fatal.
        assertTrue(option.canServe)
        assertTrue(option.canDownload)
        assertTrue(option.conditionalDownload)
    }

    @Test fun playTierCanDownloadAgreesWithOtherReaders() {
        // canServe is not-fatal only at every door: conditional
        // proof serves flagged; fatal truth never serves.
        val tier = WirePlayTier(band = "720p", canDownloadWire = true)
        assertTrue(tier.canServe)
        assertTrue(tier.canDownload)
        assertFalse(tier.conditionalDownload)
        for (cond in listOf(
            tier.copy(servingStatus = "conditional"),
            tier.copy(servingStatus = "unproven"),
            tier.copy(linkProven = false),
            tier.copy(hostProven = false),
            tier.copy(proofLevel = "D"),
            tier.copy(canDownloadProven = false),
            tier.copy(soleConditional = true),
        )) {
            assertTrue(cond.canServe)
            assertTrue(cond.canDownload)
            assertTrue(cond.conditionalDownload)
        }
        for (bad in listOf(
            tier.copy(servingStatus = "dead"),
            tier.copy(linkStatus = "blocked"),
            tier.copy(hostStatus = "unavailable"),
            tier.copy(servingConflict = true),
            tier.copy(hostsEnabled = false),
            tier.copy(registryEnabled = false),
        )) {
            assertFalse(bad.canServe)
            assertFalse(bad.canDownload)
        }
        assertFalse(tier.copy(canDownloadWire = false).canDownload)
        assertFalse(tier.copy(downloadableWire = false).canDownload)
        // sole_conditional parses on all three wire classes.
        val parsed = gson.fromJson(
            "{\"sole_conditional\":true}",
            VerifiedDownloadQuality::class.java,
        )
        assertEquals(true, parsed.soleConditional)
        assertTrue(parsed.conditionalDownload)
    }

    @Test fun recipeHostGateFatalAndConditionalStale() {
        val base = WireRecipe(
            recipeId = "r1",
            steps = listOf(WireRecipeStep(step = 1, type = "get")),
        )
        assertEquals(1, base.proofTier())
        assertNull(base.fatalReason())
        val hostUnproven = base.copy(
            servingStatus = "proven", linkProven = true, hostProven = false,
        )
        assertEquals(2, hostUnproven.proofTier())
        assertNull(hostUnproven.fatalReason())
        assertEquals(
            "serving conflict",
            base.copy(servingConflict = true).fatalReason(),
        )
        assertEquals(
            "hosts disabled",
            base.copy(hostsEnabled = false).fatalReason(),
        )
        assertEquals(
            "host dead",
            base.copy(hostStatus = "dead").fatalReason(),
        )
        assertEquals(
            "serving blocked",
            base.copy(servingStatus = "blocked").fatalReason(),
        )
        // Conditional is labelled fallback, never fatal.
        val conditional = base.copy(
            servingStatus = "conditional", provenAt = 1_000L,
        )
        assertNull(conditional.fatalReason())
        assertFalse(conditional.isStale(1_000L + 86_400L))
        assertTrue(conditional.isStale(1_000L + 86_401L))
        // Missing proven_at stays unknown, never stale.
        assertFalse(base.copy(servingStatus = "conditional").isStale(9_999_999L))
        val estimates = gson.fromJson(
            """{"recipe_id":"r2","can_download":false,"downloadable":false,
                "size_estimate_low_bytes":10,"size_estimate_high_bytes":20,
                "link_status":"active","host_status":"active",
                "registry_enabled":true,"hosts_enabled":true,
                "serving_conflict":false}""",
            WireRecipe::class.java,
        )
        assertFalse(estimates.downloadEligible())
        assertEquals(10L, estimates.sizeEstimateLowBytes)
        assertEquals(20L, estimates.sizeEstimateHighBytes)
    }

    @Test fun prewarmExpiryCountsAndConfigVersionParse() {
        val prewarm = gson.fromJson(
            """
            {"ok":true,"success":true,"server_time":1000,"ttl_seconds":120,
             "expires_at":2000,"item_count":3,"recipe_count":9,
             "returned_count":3,"total_recipes":9,"requested":4,
             "counts":{"items":3,"recipes":9},"reason":"warm","code":"ok",
             "retry_after":5,"request_id":"req-3",
             "items":[{"title_id":1,"expires_at":1900,"recipe_count":3,
               "band":"720p","recipes":[]}]}
            """.trimIndent(),
            PrewarmBatchResponse::class.java,
        )
        assertEquals(2000L, prewarm.effectiveExpiresAt())
        assertEquals(9, prewarm.recipeCount)
        assertEquals(3, prewarm.counts["items"]?.asInt)
        assertEquals(1900L, prewarm.items.single().expiresAt)
        val ttlOnly = prewarm.copy(expiresAt = null)
        assertEquals(1120L, ttlOnly.effectiveExpiresAt())
        assertNull(prewarm.copy(expiresAt = null, serverTime = null)
            .effectiveExpiresAt())

        val config = gson.fromJson(
            """{"success":true,"config_version":42,"schema_version":"3"}""",
            VipRemoteConfig::class.java,
        )
        assertEquals(42L, config.effectiveConfigVersion())
        assertEquals(3L, config.effectiveConfigSchemaVersion())
        val legacy = gson.fromJson(
            """{"success":true,"version":7}""",
            VipRemoteConfig::class.java,
        )
        assertEquals(7L, legacy.effectiveConfigVersion())
        assertNull(VipRemoteConfig().effectiveConfigVersion())
    }

    @Test fun exactTier540DistinctFrom480Category() {
        assertEquals("480p", QualityCategory.labelOf("540p"))
        assertTrue(QualityCategory.sameCategory("540p", "480p"))
        assertEquals("540p", QualityCategory.exactTierKey("540p"))
        assertEquals("480p", QualityCategory.exactTierKey("480p"))
        assertFalse(QualityCategory.sameExactTier("540p", "480p"))
        assertTrue(QualityCategory.sameExactTier("540p", "540P"))
        assertFalse(QualityCategory.sameExactTier("480p_or_lower", "480p"))
    }

    @Test fun prepareErrorEnvelopePreservesReason() {
        val parsed = parsePrepareErrorEnvelope(
            """{"ok":false,"reason":"premium_required","code":"gate",
                "premium_permission":"tok","retry_after":60,
                "request_id":"req-9","qualities":[{"quality":"720p"}]}""",
        )
        assertEquals(false, parsed?.ok)
        assertEquals("premium_required", parsed?.reason)
        assertEquals(60L, parsed?.retryAfter)
        assertTrue(parsed?.qualities.isNullOrEmpty())
        assertNull(parsePrepareErrorEnvelope("""{"ok":false}"""))
        assertNull(parsePrepareErrorEnvelope("not json"))
        assertNull(parsePrepareErrorEnvelope(null))
    }
}
