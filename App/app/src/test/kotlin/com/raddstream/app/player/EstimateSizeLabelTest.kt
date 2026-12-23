package com.raddstream.app.player

import com.google.gson.Gson
import com.raddstream.app.network.models.DownloadPrepareResponse
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.network.models.WirePlayResponse
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.ui.screens.totalSizeLabel
import com.raddstream.app.viewmodel.mergeExpandedQualityBands
import com.raddstream.app.viewmodel.unifyProvenLadder
import com.raddstream.app.viewmodel.verifiedDownloadOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun wireCandidateEstimateReachesRenditionAndBundlePrint() {
        val response = Gson().fromJson(
            """{"stream_candidates":[
              {"stream_id":"h-720","playable":true,"size_bytes":0,"copy_size_bytes":999000000,"size_estimate_bytes":700000000,"size_is_estimate":true,"size_estimate_source":"peak_bandwidth_x_duration","size_truth":"estimate_peak_bandwidth_x_duration"},
              {"stream_id":"h-1080","playable":true,"size_bytes":1400000000,"size_estimate_bytes":900000000,"size_is_estimate":true,"size_truth":"exact"},
              {"stream_id":"h-copy","playable":true,"copy_size_bytes":800000000,"size_truth":"copy_exact_not_per_band"},
              {"stream_id":"h-none","playable":true}
            ]}""",
            WirePlayResponse::class.java,
        )
        val renditions = response.toDomain("https://catalog.example").renditions
        assertEquals(700_000_000L, renditions[0].sizeEstimateBytes)
        assertEquals("peak_bandwidth_x_duration", renditions[0].sizeEstimateSource)
        // Bundle print size words: ~estimate (copy size not borrowed
        // outside its scope), exact plain, copy-exact plain, unknown.
        val prints = renditions.map { PrintInfo(label = "T").withSizeFrom(it.printSizeInfo()) }
        assertEquals(
            listOf("~700 MB", "1.4 GB", "800 MB", "Size not known"),
            prints.map { it.sizeLine },
        )
        // Staged size rides the handle into the player bundle print.
        val store = PlayerSessionStore()
        store.stagePrintSize("h-720", renditions[0].printSizeInfo())
        assertEquals("~700 MB", store.peekPrintSize("h-720")?.sizeLine)
        store.stagePrintSize("h-none", renditions[3].printSizeInfo())
        assertEquals(null, store.peekPrintSize("h-none"))
    }

    @Test fun recipeDirectPrintUsesBandEstimateNotTopBandSize() {
        val recipe = WireRecipe(
            band = "1080p",
            sizeBytes = 1_400_000_000,
            sizeTruth = "exact",
            qualityOptions = listOf(
                WireQualityOption(
                    band = "720p",
                    sizeEstimateBytes = 700_000_000,
                    sizeIsEstimate = true,
                    sizeTruth = "estimate_peak_bandwidth_x_duration",
                ),
            ),
        )
        // Direct-link print at 720p: the band estimate, ~size.
        assertEquals("~700 MB", recipe.printSizeInfo("720p")?.sizeLine)
        // At the recipe's own top band with no option: exact plain.
        val topOnly = recipe.copy(qualityOptions = emptyList())
        assertEquals("1.4 GB", topOnly.printSizeInfo("1080p")?.sizeLine)
        // A lower band with no option never borrows the top size.
        assertEquals(null, topOnly.printSizeInfo("720p"))
        // No size named anywhere: unknown, not a guess.
        assertEquals(null, WireRecipe(band = "720p").printSizeInfo("720p"))
    }

    @Test fun downloadTotalTildeOnlyWhenApprox() {
        assertTrue(totalSizeLabel(900_000_000, true).startsWith("~"))
        assertTrue(!totalSizeLabel(900_000_000, false).startsWith("~"))
    }

    @Test fun verifiedDownloadEstimateWireFlagSourceReachRowAsTilde() {
        val response = Gson().fromJson(
            """{"ok":true,"qualities":[
              {"quality":"720p","stream_id":"h-720","protocol":"hls","copy_id":7,
               "size_estimate_bytes":700000000,"size_is_estimate":true,
               "size_estimate_source":"peak_bandwidth_x_duration",
               "size_truth":"estimate_peak_bandwidth_x_duration"},
              {"quality":"1080p","stream_id":"h-1080","protocol":"progressive",
               "size_bytes":1400000000,"size_estimate_bytes":900000000,
               "size_is_estimate":true,"size_truth":"exact"},
              {"quality":"480p","stream_id":"h-480","protocol":"hls",
               "copy_size_bytes":800000000,"size_truth":"copy_exact_not_per_band",
               "size_estimate_bytes":600000000,"size_is_estimate":true,
               "size_estimate_source":"peak_bandwidth_x_duration"},
              {"quality":"360p","stream_id":"h-360","protocol":"hls"}
            ]}""",
            DownloadPrepareResponse::class.java,
        )
        val quality = response.qualities.first()
        assertEquals(true, quality.sizeIsEstimate)
        assertEquals("peak_bandwidth_x_duration", quality.sizeEstimateSource)
        val options = verifiedDownloadOptions(response.qualities)
        // Same words Detail/Play show: estimate ~size, exact plain
        // (exact wins beside an estimate), copy-exact plain in its
        // scope, unknown in simple words.
        assertEquals(
            listOf("~700 MB", "1.4 GB", "800 MB", "Size not known"),
            options.map { it.sizeLine },
        )
        // Flag+source carried to the download quality row; the
        // estimate stays the download denominator in sizeBytes.
        assertEquals(700_000_000L, options[0].sizeBytes)
        assertEquals(true, options[0].sizeIsEstimate)
        assertEquals("peak_bandwidth_x_duration", options[0].sizeEstimateSource)
        assertEquals(900_000_000L, options[1].sizeEstimateBytes)
        assertEquals(800_000_000L, options[2].copySizeBytes)
        assertNull(options[3].sizeBytes)
        assertNull(options[3].sizeEstimateSource)
    }

    @Test fun verifiedDownloadRowPrintParityAndNoBorrow() {
        val options = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h-720", protocol = "hls",
                    sizeEstimateBytes = 700_000_000, sizeIsEstimate = true,
                    sizeEstimateSource = "peak_bandwidth_x_duration",
                    sizeTruth = "estimate_peak_bandwidth_x_duration",
                ),
                // Same-band twin estimate is another copy: never borrowed.
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "h-twin", protocol = "hls",
                    sizeEstimateBytes = 999_000_000, sizeIsEstimate = true,
                    sizeEstimateSource = "twin_source",
                ),
                VerifiedDownloadQuality(
                    quality = "480p", streamId = "h-480", protocol = "hls",
                ),
            ),
        )
        assertEquals(listOf("~700 MB", "Size not known"), options.map { it.sizeLine })
        assertEquals("peak_bandwidth_x_duration", options[0].sizeEstimateSource)
        // Player print for the same copy says the same size words and
        // keeps flag+source; unknown stays unknown.
        val rungs = options.map { option ->
            LadderRung(
                band = option.band, streamId = option.streamId,
                sizeBytes = option.sizeBytes,
                copySizeBytes = option.copySizeBytes,
                sizeTruth = option.sizeTruth,
                sizeEstimateBytes = option.sizeEstimateBytes,
                sizeIsEstimate = option.sizeIsEstimate,
                sizeEstimateSource = option.sizeEstimateSource,
            )
        }
        val prints = PlaybackBundle.forAutoLadder("Title", rungs) {
            "https://catalog.example/api/v1/stream?id=$it"
        }.renditions.map { it.print }
        assertEquals(options.map { it.sizeLine }, prints.map { it.sizeLine })
        assertEquals(rungs.map { it.sizeLine }, prints.map { it.sizeLine })
        assertEquals("peak_bandwidth_x_duration", prints[0].sizeEstimateSource)
        assertEquals(true, prints[0].sizeIsEstimate)
        assertNull(prints[1].sizeEstimateSource)
        // Bundle ladder back to rungs keeps the same truth.
        val back = bundleLadderRungs(
            PlaybackBundle.forAutoLadder("Title", rungs) {
                "https://catalog.example/api/v1/stream?id=$it"
            },
        )
        assertEquals(options.map { it.sizeLine }, back.map { it.sizeLine })
        assertEquals("peak_bandwidth_x_duration", back[0].sizeEstimateSource)
    }

    @Test fun unifyVerifiedSizeSliceWinsWholeNoSelectorBorrow() {
        fun option(
            streamId: String, size: Long?, estimate: Long?,
            flag: Boolean?, source: String?,
        ) = QualityOption(
            band = "720p", title = "720p HD", streamId = streamId, playUrl = null,
            sizeBytes = size, sizeEstimateBytes = estimate,
            sizeIsEstimate = flag, sizeEstimateSource = source,
            backupHandles = emptyList(), playsHere = true, resumable = true,
            copies = 1, isProviderPage = false,
            streamCategory = StreamCategory(StreamCategory.Kind.INSTANT_STREAM, "M3U8"),
        )
        val selector = LadderForScope(
            listOf(option("sel", null, 900_000_000, true, "selector_source")),
            "720p", emptyList(),
        )
        val verified = LadderForScope(
            listOf(option("ver", 700_000_000, null, true, "verified_source")),
            "720p", emptyList(),
        )
        val unified = unifyProvenLadder(selector, verified).options.single()
        assertEquals("~700 MB", unified.sizeLine)
        assertEquals("verified_source", unified.sizeEstimateSource)
        assertNull(unified.sizeEstimateBytes)
        // Verified named no size: selector same-band slice stands whole.
        val verifiedUnknown = LadderForScope(
            listOf(option("ver", null, null, null, null)), "720p", emptyList(),
        )
        val kept = unifyProvenLadder(selector, verifiedUnknown).options.single()
        assertEquals("~900 MB", kept.sizeLine)
        assertEquals("selector_source", kept.sizeEstimateSource)
        // Expanded band never borrows the winner band size slice.
        val expanded = mergeExpandedQualityBands(selector, listOf("480p"))
        val added = expanded.options.first { it.band == "480p" }
        assertEquals("Size not known", added.sizeLine)
        assertNull(added.sizeEstimateBytes)
        assertNull(added.sizeEstimateSource)
    }
}
