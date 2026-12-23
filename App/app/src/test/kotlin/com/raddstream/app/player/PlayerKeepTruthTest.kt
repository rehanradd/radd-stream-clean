package com.raddstream.app.player

import com.google.gson.Gson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Player Keep total truth (23 Dec 2026): Detail paints a copy-exact
 * size plain and an estimate with the approx mark, and a Detail or
 * Smart keep stores that truth on its row. A player Keep had no
 * copy-size truth in its print data, so its row painted estimate
 * until transport or completion proved the size. The print, the
 * ladder rung and the preview request now carry the same-copy
 * truth, guarded by handle: a copy never borrows another copy's.
 */
class PlayerKeepTruthTest {

    private fun playUrlFor(handle: String) =
        "https://catalog.example/api/v1/stream?id=$handle"

    @Test
    fun `rung truth rides its own print, never a twin rung`() {
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(
                    band = "720p", streamId = "h-720",
                    sizeBytes = 294_036_824L,
                    copySizeBytes = 294_036_824L,
                    sizeTruth = "copy_exact_not_per_band",
                ),
                LadderRung(
                    band = "480p", streamId = "h-480",
                    sizeBytes = 700_000_000L,
                    copySizeBytes = null,
                    sizeTruth = "unknown_or_estimate",
                ),
            ),
            ::playUrlFor,
        )
        val exact = bundle.renditions[0].print
        assertEquals(294_036_824L, exact.copySizeBytes)
        assertEquals("copy_exact_not_per_band", exact.sizeTruth)

        val estimate = bundle.renditions[1].print
        assertNull(estimate.copySizeBytes)
        assertEquals("unknown_or_estimate", estimate.sizeTruth)
    }

    @Test
    fun `bundle ladder round trips print truth per handle`() {
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(
                    band = "720p", streamId = "h-720",
                    sizeBytes = 294_036_824L,
                    copySizeBytes = 294_036_824L,
                    sizeTruth = "copy_exact_not_per_band",
                ),
                LadderRung(band = "480p", streamId = "h-480", sizeBytes = 700_000_000L),
            ),
            ::playUrlFor,
        )
        val rungs = bundleLadderRungs(bundle)
        assertEquals(294_036_824L, rungs[0].copySizeBytes)
        assertEquals("copy_exact_not_per_band", rungs[0].sizeTruth)
        // No truth named for this handle stays unknown, not borrowed.
        assertNull(rungs[1].copySizeBytes)
        assertNull(rungs[1].sizeTruth)
    }

    @Test
    fun `print wire decodes copy size truth`() {
        val print = Gson().fromJson(
            """{"resolution":"720p","size_bytes":294036824,""" +
                """"copy_size_bytes":294036824,"size_truth":"copy_exact_not_per_band"}""",
            PrintInfo::class.java,
        )
        assertEquals(294_036_824L, print.copySizeBytes)
        assertEquals("copy_exact_not_per_band", print.sizeTruth)

        val bare = Gson().fromJson("""{"resolution":"720p"}""", PrintInfo::class.java)
        assertNull(bare.copySizeBytes)
        assertNull(bare.sizeTruth)
    }

    @Test
    fun `preview and adopt requests carry the truth they are given`() {
        val preview = PreviewRequest(
            key = CacheSessionKey(renditionKey = "h-720", url = playUrlFor("h-720")),
            url = playUrlFor("h-720"),
            expectedTotalBytes = 294_036_824L,
            resumable = true,
            printLabel = "720p",
            copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertEquals(294_036_824L, preview.copySizeBytes)
        assertEquals("copy_exact_not_per_band", preview.sizeTruth)

        val adopt = CacheAffordance.buildAdoptRequest(
            key = preview.key,
            snapshot = null,
            positionMs = 0L,
            bufferedMs = 0L,
            durationMs = 0L,
            expectedTotalBytes = 294_036_824L,
            resumable = true,
            printLabel = "720p",
            copySizeBytes = preview.copySizeBytes,
            sizeTruth = preview.sizeTruth,
        )
        assertEquals(294_036_824L, adopt.copySizeBytes)
        assertEquals("copy_exact_not_per_band", adopt.sizeTruth)
    }

    // Static pins: the wiring sites that must keep passing truth,
    // each guarded to the same copy. A dropped argument here is the
    // exact flaw coming back, and no unit test above would catch it.
    @Test
    fun `player print and preview wiring stays same-copy guarded`() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        val root = dir ?: error("brand.properties not found above ${File("").absolutePath}")
        fun source(rel: String): String {
            val f = File(root, rel)
            assertTrue("missing $rel", f.isFile)
            return f.readText()
        }
        val base = "App/app/src/main/kotlin/com/raddstream/app"

        // Player Keep: truth from the active rendition's own print.
        val playerVm = source("$base/viewmodel/PlayerViewModel.kt")
        assertTrue(playerVm.contains("copySizeBytes = rendition.print.copySizeBytes"))
        assertTrue(playerVm.contains("sizeTruth = rendition.print.sizeTruth"))
        // Binge preview: truth only from the rung whose handle is
        // the seed handle.
        assertTrue(playerVm.contains("?.rungs?.firstOrNull { it.streamId == handle }"))

        // Player preview seed: truth from the seeded rendition.
        val service = source("$base/player/PlaybackService.kt")
        assertTrue(service.contains("copySizeBytes = rendition.print.copySizeBytes"))
        // Next-episode service seed knows a handle only: it must
        // not borrow the playing copy's truth.
        val nextSeed = service.substringAfter("printLabel = \"Next episode\"").take(400)
        assertFalse(nextSeed.contains("copySizeBytes"))

        // Detail staging + first seed: option truth rides its rung,
        // first-seed truth only on an exact handle match.
        val detailVm = source("$base/viewmodel/DetailViewModel.kt")
        assertTrue(detailVm.contains("copySizeBytes = it.copySizeBytes"))
        assertTrue(detailVm.contains(".firstOrNull { it.streamId == handle }"))
        assertTrue(detailVm.contains("copySizeBytes = sameCopy?.copySizeBytes"))

        // Engine + repository: preview truth reaches the stored row
        // through the same enqueue truth merge as a Keep.
        val engine = source("$base/data/cache/OfflineCacheEngine.kt")
        assertTrue(engine.contains("copySizeBytes = request.copySizeBytes"))
        val repository = source("$base/repository/CacheRepository.kt")
        val previewFn = repository.substringAfter("suspend fun preview(")
            .substringBefore("private suspend fun enqueue(")
        assertTrue(previewFn.contains("copySizeBytes = copySizeBytes"))
        assertTrue(previewFn.contains("sizeTruth = sizeTruth"))
    }
}
