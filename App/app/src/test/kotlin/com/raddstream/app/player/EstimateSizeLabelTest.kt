package com.raddstream.app.player

import com.google.gson.Gson
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.ui.screens.totalSizeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backend 277729a estimate truth: ~size, exact plain, unknown simple. */
class EstimateSizeLabelTest {
    @Test fun exactPlainEstimateTildeUnknownSimple() {
        assertEquals("1.4 GB", QualityOption.sizeLabel(1_400_000_000, null, false))
        assertEquals("~1.4 GB", QualityOption.sizeLabel(null, 1_400_000_000, true))
        assertEquals("Size not known", QualityOption.sizeLabel(null, null, false))
        // Exact wins when an estimate rides beside it.
        assertEquals("1.4 GB", QualityOption.sizeLabel(1_400_000_000, 900_000_000, true))
        // Implausible bytes are unknown, never a fake size.
        assertEquals("Size not known", QualityOption.sizeLabel(513, 900, true))
    }

    @Test fun tierEstimateWireReachesRungAsTilde() {
        val tier = Gson().fromJson(
            """{"band":"720p","playable":true,"size_bytes":null,"size_estimate_bytes":700000000,"size_is_estimate":true,"size_estimate_source":"peak_bandwidth_x_duration","size_truth":"estimate_peak_bandwidth_x_duration","link":{"stream_id":"h","playable":true}}""",
            LadderTier::class.java,
        )
        assertEquals(true, tier.sizeIsEstimate)
        val option = QualityLadder.from(
            com.raddstream.app.network.models.OptionGroup(tiers = listOf(tier)),
        ).options.single()
        assertEquals(null, option.sizeBytes)
        assertEquals(700_000_000L, option.sizeEstimateBytes)
        assertEquals("~700 MB", option.sizeLine)
        assertTrue(option.detailLine.startsWith("~700 MB · "))
    }

    @Test fun downloadTotalTildeOnlyWhenApprox() {
        assertTrue(totalSizeLabel(900_000_000, true).startsWith("~"))
        assertTrue(!totalSizeLabel(900_000_000, false).startsWith("~"))
    }
}
