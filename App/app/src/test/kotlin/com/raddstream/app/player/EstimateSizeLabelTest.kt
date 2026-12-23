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

    @Test fun playBundlePrintEstimateParsesAndSwitchSizeUsesSameRule() {
        val bundle = Gson().fromJson(
            """{"renditions":[
              {"rank":1,"print":{"resolution":"720p","size_bytes":0,"size_estimate_bytes":700000000,"size_is_estimate":true,"size_estimate_source":"peak_bandwidth_x_duration","size_truth":"estimate_peak_bandwidth_x_duration"},"playback":{"stream_id":"h-720"}},
              {"rank":2,"print":{"resolution":"1080p","size_bytes":1400000000,"size_estimate_bytes":900000000,"size_is_estimate":true,"size_truth":"exact"},"playback":{"stream_id":"h-1080"}},
              {"rank":3,"print":{"resolution":"480p","size_bytes":513},"playback":{"stream_id":"h-480"}},
              {"rank":4,"print":{"resolution":"360p","size_bytes":400000000,"size_truth":"estimate_peak_bandwidth_x_duration"},"playback":{"stream_id":"h-360"}}
            ]}""",
            PlaybackBundle::class.java,
        )
        val prints = bundle.renditions.map { it.print }
        assertEquals(700_000_000L, prints[0].sizeEstimateBytes)
        assertEquals("peak_bandwidth_x_duration", prints[0].sizeEstimateSource)
        // Switch-source rows read print.sizeLine: ~estimate, exact
        // plain (exact wins beside an estimate), unknown simple, and
        // an estimate merged into size_bytes still renders ~size.
        assertEquals(
            listOf("~700 MB", "1.4 GB", "Size not known", "~400 MB"),
            prints.map { it.sizeLine },
        )
        // The bundle's own ladder keeps the same truth per rung.
        val rungs = bundleLadderRungs(bundle)
        assertEquals(prints.map { it.sizeLine }, rungs.map { it.sizeLine })
        assertEquals(700_000_000L, rungs[0].sizeEstimateBytes)
        assertEquals(true, rungs[3].sizeIsEstimate)
    }

    @Test fun autoLadderPrintKeepsRungEstimateForSwitchSource() {
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(
                    band = "720p", streamId = "h-720",
                    sizeEstimateBytes = 700_000_000, sizeIsEstimate = true,
                ),
                LadderRung(band = "480p", streamId = "h-480"),
            ),
        ) { "https://catalog.example/api/v1/stream?id=$it" }
        assertEquals(
            listOf("~700 MB", "Size not known"),
            bundle.renditions.map { it.print.sizeLine },
        )
        assertEquals(
            listOf("~700 MB", "Size not known"),
            bundleLadderRungs(bundle).map { it.sizeLine },
        )
    }

    @Test fun downloadTotalTildeOnlyWhenApprox() {
        assertTrue(totalSizeLabel(900_000_000, true).startsWith("~"))
        assertTrue(!totalSizeLabel(900_000_000, false).startsWith("~"))
    }
}
