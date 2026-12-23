package com.raddstream.app.player

import com.google.gson.Gson
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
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

    @Test
    fun `single handle bundle print carries same copy truth only`() {
        val exact = PlaybackBundle.forStreamHandle(
            streamId = "h-720", playUrl = playUrlFor("h-720"), title = "Title",
            sizeBytes = 294_036_824L,
            copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        ).renditions[0].print
        assertEquals(294_036_824L, exact.sizeBytes)
        assertEquals(294_036_824L, exact.copySizeBytes)
        assertEquals("copy_exact_not_per_band", exact.sizeTruth)

        // No truth named for this handle stays unknown.
        val bare = PlaybackBundle.forStreamHandle(
            streamId = "h-720", playUrl = playUrlFor("h-720"), title = "Title",
        ).renditions[0].print
        assertEquals(0L, bare.sizeBytes)
        assertNull(bare.copySizeBytes)
        assertNull(bare.sizeTruth)
    }

    @Test
    fun `same handle rung guard lends nothing from a twin`() {
        val rungs = listOf(
            LadderRung(
                band = "720p", streamId = "direct-1",
                sizeBytes = 294_036_824L,
                copySizeBytes = 294_036_824L,
                sizeTruth = "copy_exact_not_per_band",
            ),
            LadderRung(
                band = "480p", streamId = "h-480",
                sizeBytes = 700_000_000L,
                sizeTruth = "unknown_or_estimate",
            ),
        )
        assertEquals(
            294_036_824L,
            sameHandleRung(rungs, "direct-1", "720p")?.copySizeBytes,
        )
        // A twin handle lends nothing; a band miss lends nothing.
        assertNull(sameHandleRung(rungs, "direct-2", "720p"))
        assertNull(sameHandleRung(rungs, "direct-1", "1080p"))
        // Expanded in-manifest rungs share one handle: the playing
        // band picks its own rung, no band picks none.
        val expanded = listOf(
            LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
            LadderRung(band = "480p", streamId = "h-x", sizeBytes = 150_000_000L),
        )
        assertEquals(150_000_000L, sameHandleRung(expanded, "h-x", "480p")?.sizeBytes)
        assertNull(sameHandleRung(expanded, "h-x", null))
        // One exact-handle rung with no band named is still this copy.
        val unknownBand = listOf(
            LadderRung(band = "unknown", streamId = "h-u", sizeBytes = 200_000_000L),
        )
        assertEquals(200_000_000L, sameHandleRung(unknownBand, "h-u", "720p")?.sizeBytes)
    }

    @Test
    fun `next preload truth stays tied to its handle`() {
        val store = PlayerSessionStore()
        store.stageNextPreload(
            "next-1", "Title",
            copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertEquals("next-1", store.nextPreloadHandle)
        assertEquals(294_036_824L, store.nextPreloadCopySizeBytes)
        assertEquals("copy_exact_not_per_band", store.nextPreloadSizeTruth)

        // Re-stage with no truth named: unknown, not the old copy's.
        store.stageNextPreload("next-2", "Title")
        assertEquals("next-2", store.nextPreloadHandle)
        assertNull(store.nextPreloadCopySizeBytes)
        assertNull(store.nextPreloadSizeTruth)

        store.stageNextPreload(null)
        assertNull(store.nextPreloadHandle)
        assertNull(store.nextPreloadCopySizeBytes)
        assertNull(store.nextPreloadSizeTruth)
    }

    @Test
    fun `saved print carries its own exact total plain`() {
        val print = savedPrintInfo(294_036_824L)
        assertEquals("Saved", print.label)
        assertEquals(294_036_824L, print.sizeBytes)
        assertEquals(294_036_824L, print.copySizeBytes)
        assertEquals("copy_exact_not_per_band", print.sizeTruth)

        // Preview/Keep read the print, so the same exact truth
        // rides them with no estimate mark invented on the way.
        val preview = PreviewRequest(
            key = CacheSessionKey(renditionKey = "h-saved", url = playUrlFor("h-saved")),
            url = playUrlFor("h-saved"),
            expectedTotalBytes = print.sizeBytes.takeIf { it > 0L },
            resumable = true,
            printLabel = "Saved",
            copySizeBytes = print.copySizeBytes,
            sizeTruth = print.sizeTruth,
        )
        assertEquals(294_036_824L, preview.copySizeBytes)
        assertEquals("copy_exact_not_per_band", preview.sizeTruth)
    }

    @Test
    fun `saved truth lends nothing to a twin copy or band`() {
        val store = PlayerSessionStore()
        store.stageSavedExactTotal("content://saved/720", 294_036_824L)
        assertEquals(294_036_824L, store.peekSavedExactTotal("content://saved/720"))
        // Twin file, twin band handle, blank identity: no truth.
        assertNull(store.peekSavedExactTotal("content://saved/480"))
        assertNull(store.peekSavedExactTotal("h-480"))
        assertNull(store.peekSavedExactTotal(""))
        assertNull(store.peekSavedExactTotal(null))
        val twinPrint = savedPrintInfo(store.peekSavedExactTotal("content://saved/480"))
        assertEquals(0L, twinPrint.sizeBytes)
        assertNull(twinPrint.copySizeBytes)
        assertNull(twinPrint.sizeTruth)
    }

    @Test
    fun `saved unknown total stays unknown honestly`() {
        for (unknown in listOf<Long?>(null, 0L, -1L)) {
            val print = savedPrintInfo(unknown)
            assertEquals("Saved", print.label)
            assertEquals(0L, print.sizeBytes)
            assertNull(print.copySizeBytes)
            assertNull(print.sizeTruth)
        }
    }

    @Test
    fun `saved truth clear and re-stage wipe the old copy`() {
        val store = PlayerSessionStore()
        store.stageSavedExactTotal("content://saved/a", 294_036_824L)
        // Re-stage with no known exact total: unknown, not stale.
        store.stageSavedExactTotal("content://saved/a", null)
        assertNull(store.peekSavedExactTotal("content://saved/a"))

        store.stageSavedExactTotal("content://saved/a", 294_036_824L)
        store.stageSavedExactTotal("content://saved/a", 0L)
        assertNull(store.peekSavedExactTotal("content://saved/a"))

        // A fresh exact proof replaces; clear wipes only its key.
        store.stageSavedExactTotal("content://saved/a", 100_000_000L)
        store.stageSavedExactTotal("content://saved/b", 200_000_000L)
        store.stageSavedExactTotal("content://saved/a", 294_036_824L)
        assertEquals(294_036_824L, store.peekSavedExactTotal("content://saved/a"))
        store.clearSavedExactTotal("content://saved/a")
        assertNull(store.peekSavedExactTotal("content://saved/a"))
        assertEquals(200_000_000L, store.peekSavedExactTotal("content://saved/b"))
    }

    @Test
    fun `reopen with nothing staged reads persisted exact plain`() {
        // Process death / history: no staging, the persisted rows
        // are the only truth. Exact URI, exact handle and exact
        // keep source key each find their own copy, exact plain.
        val rows = listOf(
            PersistedSavedCopy(
                localUri = "content://saved/720", handle = "h-720",
                exactTotalBytes = 294_036_824L,
            ),
            PersistedSavedCopy(
                sourceKey = "0123456789abcdef", handle = "h-keep",
                completedSizeBytes = 500_000_000L,
            ),
        )
        val byUri = persistedSavedExactTotal(rows, localUri = "content://saved/720")
        assertEquals(294_036_824L, byUri)
        val print = savedPrintInfo(byUri)
        assertEquals(294_036_824L, print.sizeBytes)
        assertEquals(294_036_824L, print.copySizeBytes)
        assertEquals("copy_exact_not_per_band", print.sizeTruth)

        assertEquals(
            294_036_824L,
            persistedSavedExactTotal(rows, handle = "h-720"),
        )
        // READY/COMPLETED size only when no exact total is stored.
        assertEquals(
            500_000_000L,
            persistedSavedExactTotal(rows, sourceKey = "0123456789abcdef"),
        )
        // Transport-proven exact outranks a completed size.
        assertEquals(
            294_036_824L,
            persistedSavedExactTotal(
                listOf(
                    PersistedSavedCopy(
                        localUri = "content://saved/720",
                        exactTotalBytes = 294_036_824L,
                        completedSizeBytes = 294_000_000L,
                    ),
                ),
                localUri = "content://saved/720",
            ),
        )
        // The loopback address names its keep row exactly.
        assertEquals(
            "0123456789abcdef",
            keepSourceKeyFromLocalUri("http://127.0.0.1:43123/0123456789abcdef.part"),
        )
        // Stamping an unknown/estimate print paints exact plain,
        // label untouched; an already-exact print never moves.
        val stamped = PrintInfo(label = "Saved", sizeBytes = 300_000_000L)
            .withPersistedSavedExact(294_036_824L)
        assertEquals("Saved", stamped.label)
        assertEquals(294_036_824L, stamped.sizeBytes)
        assertEquals(294_036_824L, stamped.copySizeBytes)
        assertEquals("copy_exact_not_per_band", stamped.sizeTruth)
        assertEquals(stamped, stamped.withPersistedSavedExact(111L))
        assertEquals(stamped, stamped.withPersistedSavedExact(null))
    }

    @Test
    fun `persisted twin copy or band lends nothing`() {
        val rows = listOf(
            PersistedSavedCopy(
                localUri = "content://saved/720", handle = "h-720",
                sourceKey = "0123456789abcdef",
                exactTotalBytes = 294_036_824L,
            ),
        )
        assertNull(persistedSavedExactTotal(rows, localUri = "content://saved/480"))
        assertNull(persistedSavedExactTotal(rows, handle = "h-480"))
        assertNull(persistedSavedExactTotal(rows, sourceKey = "fedcba9876543210"))
        assertNull(persistedSavedExactTotal(rows))
        assertNull(persistedSavedExactTotal(rows, localUri = "  "))
        // A twin loopback name is not this keep; a remote or
        // device address names no keep at all.
        assertNull(keepSourceKeyFromLocalUri("http://127.0.0.1:43123/movie.mp4"))
        assertNull(keepSourceKeyFromLocalUri("https://cdn.example/0123456789abcdef.part"))
        assertNull(keepSourceKeyFromLocalUri("content://saved/720"))
        assertNull(keepSourceKeyFromLocalUri(null))
        // Matched rows disagreeing on the exact total: unknown,
        // never one copy's size painted for another.
        assertNull(
            persistedSavedExactTotal(
                listOf(
                    PersistedSavedCopy(localUri = "content://saved/x", exactTotalBytes = 100L),
                    PersistedSavedCopy(handle = "h-x", exactTotalBytes = 200L),
                ),
                localUri = "content://saved/x",
                handle = "h-x",
            ),
        )
    }

    @Test
    fun `persisted missing row stays unknown honestly`() {
        assertNull(persistedSavedExactTotal(emptyList(), localUri = "content://saved/720"))
        // A matched row with no proven size (still moving, legacy)
        // lends no estimate: unknown, and the print stays unknown.
        val moving = listOf(
            PersistedSavedCopy(localUri = "content://saved/720"),
            PersistedSavedCopy(
                handle = "h-720", exactTotalBytes = 0L, completedSizeBytes = -1L,
            ),
        )
        assertNull(persistedSavedExactTotal(moving, localUri = "content://saved/720"))
        assertNull(persistedSavedExactTotal(moving, handle = "h-720"))
        val print = savedPrintInfo(
            persistedSavedExactTotal(moving, localUri = "content://saved/720"),
        )
        assertEquals(0L, print.sizeBytes)
        assertNull(print.copySizeBytes)
        assertNull(print.sizeTruth)
    }

    @Test
    fun `persisted lookup failure stays unknown not crash`() =
        kotlinx.coroutines.runBlocking {
            assertNull(
                persistedSavedExactTotalOrNull {
                    throw IllegalStateException("store read failed")
                },
            )
            assertNull(persistedSavedExactTotalOrNull { null })
            assertNull(persistedSavedExactTotalOrNull { 0L })
            assertEquals(
                294_036_824L,
                persistedSavedExactTotalOrNull { 294_036_824L },
            )
        }

    @Test
    fun `auto ladder saved exact stamps its one rung plain`() {
        // Saved exact names the fallback rung, not the start rung:
        // its estimate print becomes exact plain inside the ladder.
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(
                    band = "1080p", streamId = "h-1080",
                    sizeBytes = 900_000_000L,
                    sizeTruth = "unknown_or_estimate",
                ),
                LadderRung(
                    band = "720p", streamId = "h-720",
                    sizeBytes = 300_000_000L,
                    sizeTruth = "unknown_or_estimate",
                ),
            ),
            savedExactTotalsByHandle = mapOf("h-720" to 294_036_824L),
            playUrlFor = ::playUrlFor,
        )
        val exact = bundle.renditions[1].print
        assertEquals("720p", exact.resolution)
        assertEquals(294_036_824L, exact.sizeBytes)
        assertEquals(294_036_824L, exact.copySizeBytes)
        assertEquals("copy_exact_not_per_band", exact.sizeTruth)
    }

    @Test
    fun `auto ladder twin handle stays per rung unknown`() {
        // One handle expanded across two bands: the saved total
        // names no single band, so neither twin borrows it.
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
                LadderRung(band = "480p", streamId = "h-x", sizeBytes = 150_000_000L),
                LadderRung(band = "1080p", streamId = "h-1080", sizeBytes = 900_000_000L),
            ),
            savedExactTotalsByHandle = mapOf("h-x" to 294_036_824L),
            playUrlFor = ::playUrlFor,
        )
        for (twin in bundle.renditions.take(2)) {
            assertNull(twin.print.copySizeBytes)
            assertNull(twin.print.sizeTruth)
        }
        assertEquals(300_000_000L, bundle.renditions[0].print.sizeBytes)
        assertEquals(150_000_000L, bundle.renditions[1].print.sizeBytes)
        // Duplicate same handle AND same band is ambiguous too.
        val duplicate = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
                LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
            ),
            savedExactTotalsByHandle = mapOf("h-x" to 294_036_824L),
            playUrlFor = ::playUrlFor,
        )
        assertTrue(duplicate.renditions.all { it.print.copySizeBytes == null })
    }

    @Test
    fun `auto ladder other rung unchanged by saved exact`() {
        val rungs = listOf(
            LadderRung(
                band = "1080p", streamId = "h-1080",
                sizeBytes = 900_000_000L,
                sizeTruth = "unknown_or_estimate",
            ),
            LadderRung(band = "480p", streamId = "h-480"),
        )
        val bundle = PlaybackBundle.forAutoLadder(
            "Title", rungs,
            savedExactTotalsByHandle = mapOf("h-480" to 140_000_000L),
            playUrlFor = ::playUrlFor,
        )
        // The other rung keeps its own estimate, byte for byte;
        // the unknown rung gains only its own exact plain.
        val other = bundle.renditions[0].print
        assertEquals(900_000_000L, other.sizeBytes)
        assertNull(other.copySizeBytes)
        assertEquals("unknown_or_estimate", other.sizeTruth)
        assertEquals(140_000_000L, bundle.renditions[1].print.copySizeBytes)
        assertEquals(
            "copy_exact_not_per_band",
            bundle.renditions[1].print.sizeTruth,
        )
        // A saved handle naming no rung in this ladder lends nothing.
        val stranger = PlaybackBundle.forAutoLadder(
            "Title", rungs,
            savedExactTotalsByHandle = mapOf("h-stranger" to 294_036_824L),
            playUrlFor = ::playUrlFor,
        )
        assertTrue(stranger.renditions.all { it.print.copySizeBytes == null })
    }

    @Test
    fun `auto ladder no saved exact is unchanged`() {
        val rungs = listOf(
            LadderRung(
                band = "720p", streamId = "h-720",
                sizeBytes = 300_000_000L,
                sizeTruth = "unknown_or_estimate",
            ),
            LadderRung(band = "480p", streamId = "h-480"),
        )
        val plain = PlaybackBundle.forAutoLadder("Title", rungs, ::playUrlFor)
        for (saved in listOf<Map<String, Long?>>(
            emptyMap(),
            mapOf("h-720" to null),
            mapOf("h-720" to 0L),
        )) {
            val bundle = PlaybackBundle.forAutoLadder(
                "Title", rungs,
                savedExactTotalsByHandle = saved,
                playUrlFor = ::playUrlFor,
            )
            assertEquals(
                plain.renditions.map { it.print },
                bundle.renditions.map { it.print },
            )
        }
        // Unknown stays unknown honestly: Size not known, no mark.
        assertEquals(0L, plain.renditions[1].print.sizeBytes)
        assertNull(plain.renditions[1].print.copySizeBytes)
        assertNull(plain.renditions[1].print.sizeTruth)
    }

    @Test
    fun `auto ladder already exact rung never downgraded`() {
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(
                    band = "720p", streamId = "h-720",
                    sizeBytes = 294_036_824L,
                    copySizeBytes = 294_036_824L,
                    sizeTruth = "copy_exact_not_per_band",
                ),
                LadderRung(band = "480p", streamId = "h-480", sizeBytes = 150_000_000L),
            ),
            savedExactTotalsByHandle = mapOf("h-720" to 111_000_000L),
            playUrlFor = ::playUrlFor,
        )
        val exact = bundle.renditions[0].print
        assertEquals(294_036_824L, exact.sizeBytes)
        assertEquals(294_036_824L, exact.copySizeBytes)
        assertEquals("copy_exact_not_per_band", exact.sizeTruth)
    }

    @Test
    fun `async keep fallback selector exactly one bounded start excluded`() {
        val rungs = listOf(
            LadderRung(band = "1080p", streamId = "h-start", sizeBytes = 900_000_000L),
            LadderRung(band = "720p", streamId = "h-720", sizeBytes = 300_000_000L),
            // Twin handle across bands and a duplicate pair: the
            // keep row names no single band, so no lookup is earned.
            LadderRung(band = "480p", streamId = "h-x", sizeBytes = 150_000_000L),
            LadderRung(band = "360p", streamId = "h-x", sizeBytes = 90_000_000L),
            LadderRung(band = "240p", streamId = "h-dup", sizeBytes = 50_000_000L),
            LadderRung(band = "240p", streamId = "h-dup", sizeBytes = 50_000_000L),
            // Already copy-exact needs no read, never downgraded.
            LadderRung(
                band = "2160p", streamId = "h-exact",
                sizeBytes = 294_036_824L, copySizeBytes = 294_036_824L,
                sizeTruth = "copy_exact_not_per_band",
            ),
            LadderRung(band = "144p", streamId = "  ", sizeBytes = 10_000_000L),
        )
        assertEquals(
            listOf("h-720"),
            asyncKeepFallbackRungs(rungs, "h-start").map { it.streamId },
        )
        // No start handle named: no rung earns a read.
        assertTrue(asyncKeepFallbackRungs(rungs, "  ").isEmpty())
        // Bounded distinct handles, start never among them.
        val many = listOf(
            LadderRung(band = "1080p", streamId = "h-start"),
        ) + (1..30).map { i ->
            LadderRung(band = "${100 + i}p", streamId = "h-$i")
        }
        val bounded = asyncKeepFallbackRungs(many, "h-start")
        assertEquals(MAX_ASYNC_KEEP_FALLBACK_LOOKUPS, bounded.size)
        assertEquals(bounded.size, bounded.map { it.streamId }.distinct().size)
        assertTrue(bounded.none { it.streamId == "h-start" })
    }

    @Test
    fun `async keep fallback exact stamps only fallback start unchanged`() {
        val start = LadderRung(
            band = "1080p", streamId = "h-start",
            sizeBytes = 900_000_000L, sizeTruth = "unknown_or_estimate",
        )
        val fallback = LadderRung(
            band = "720p", streamId = "h-720",
            sizeBytes = 300_000_000L, sizeTruth = "unknown_or_estimate",
        )
        val bundle = PlaybackBundle.forAutoLadder(
            "Title", listOf(start, fallback), ::playUrlFor,
        )
        // The keep answer lands after the bundle installed: it
        // patches the one fallback rung, exact plain, and the
        // start rendition is byte-for-byte unchanged.
        val patch = persistedKeepExactPatch(
            bundle.renditions, 294_036_824L, exactHandle = "h-720",
        ) { asyncKeepFallbackMatches(it, fallback) }
        assertEquals(1, patch?.first)
        val patched = bundle.renditions.toMutableList()
            .also { it[patch!!.first] = patch.second }
        assertEquals(bundle.renditions[0], patched[0])
        assertEquals("720p", patched[1].print.resolution)
        assertEquals(294_036_824L, patched[1].print.sizeBytes)
        assertEquals(294_036_824L, patched[1].print.copySizeBytes)
        assertEquals("copy_exact_not_per_band", patched[1].print.sizeTruth)
        // A band miss on the same handle stamps nothing.
        assertNull(
            persistedKeepExactPatch(
                bundle.renditions, 294_036_824L, exactHandle = "h-720",
            ) { asyncKeepFallbackMatches(it, fallback.copy(band = "480p")) },
        )
    }

    @Test
    fun `async keep twin duplicate ambiguous stays unknown`() {
        // Twin bands share one handle: even a band-named match
        // may not claim the keep total for either twin.
        val twin = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(band = "1080p", streamId = "h-start", sizeBytes = 900_000_000L),
                LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
                LadderRung(band = "480p", streamId = "h-x", sizeBytes = 150_000_000L),
            ),
            ::playUrlFor,
        )
        assertNull(
            persistedKeepExactPatch(
                twin.renditions, 294_036_824L, exactHandle = "h-x",
            ) {
                asyncKeepFallbackMatches(
                    it, LadderRung(band = "720p", streamId = "h-x"),
                )
            },
        )
        assertTrue(twin.renditions.all { it.print.copySizeBytes == null })
        // Duplicate same handle and same band is ambiguous too.
        val duplicate = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
                LadderRung(band = "720p", streamId = "h-x", sizeBytes = 300_000_000L),
            ),
            ::playUrlFor,
        )
        assertNull(
            persistedKeepExactPatch(
                duplicate.renditions, 294_036_824L, exactHandle = "h-x",
            ) {
                asyncKeepFallbackMatches(
                    it, LadderRung(band = "720p", streamId = "h-x"),
                )
            },
        )
        assertTrue(duplicate.renditions.all { it.print.copySizeBytes == null })
    }

    @Test
    fun `async keep failure unknown and already exact never downgraded`() =
        kotlinx.coroutines.runBlocking {
            val fallback = LadderRung(
                band = "720p", streamId = "h-720",
                sizeBytes = 300_000_000L, sizeTruth = "unknown_or_estimate",
            )
            val bundle = PlaybackBundle.forAutoLadder(
                "Title",
                listOf(
                    LadderRung(band = "1080p", streamId = "h-start", sizeBytes = 900_000_000L),
                    fallback,
                ),
                ::playUrlFor,
            )
            // A keep read that fails folds to unknown: no patch,
            // no crash, the fallback stays an honest estimate.
            val failed = persistedSavedExactTotalOrNull {
                throw IllegalStateException("keep read failed")
            }
            assertNull(failed)
            assertNull(
                persistedKeepExactPatch(
                    bundle.renditions, failed, exactHandle = "h-720",
                ) { asyncKeepFallbackMatches(it, fallback) },
            )
            assertEquals(300_000_000L, bundle.renditions[1].print.sizeBytes)
            assertNull(bundle.renditions[1].print.copySizeBytes)
            // An already-exact fallback print never moves, even
            // when a different keep total lands late.
            val exactBundle = PlaybackBundle.forAutoLadder(
                "Title",
                listOf(
                    LadderRung(band = "1080p", streamId = "h-start", sizeBytes = 900_000_000L),
                    fallback.copy(
                        sizeBytes = 294_036_824L,
                        copySizeBytes = 294_036_824L,
                        sizeTruth = "copy_exact_not_per_band",
                    ),
                ),
                ::playUrlFor,
            )
            assertNull(
                persistedKeepExactPatch(
                    exactBundle.renditions, 111_000_000L, exactHandle = "h-720",
                ) { asyncKeepFallbackMatches(it, fallback) },
            )
            assertEquals(294_036_824L, exactBundle.renditions[1].print.copySizeBytes)
        }

    // WireRecipe truth (23 Dec 2026): recipe play with no staged
    // rung painted unknown even when the server knew the exact
    // copy size — WireRecipe had size fields but no
    // copySizeBytes/sizeTruth word. The word now decodes
    // (snake or camel) and stamps the same-copy print.
    @Test
    fun `wire recipe decodes copy size truth snake and camel`() {
        val snake = Gson().fromJson(
            "{\"recipe_id\":\"r1\",\"band\":\"720p\"," +
                "\"copy_size_bytes\":294036824," +
                "\"size_truth\":\"copy_exact_not_per_band\"}",
            WireRecipe::class.java,
        )
        assertEquals(294_036_824L, snake.copySizeBytes)
        assertEquals("copy_exact_not_per_band", snake.sizeTruth)

        val camel = Gson().fromJson(
            "{\"recipe_id\":\"r1\",\"copySizeBytes\":294036824," +
                "\"sizeTruth\":\"copy_exact_not_per_band\"}",
            WireRecipe::class.java,
        )
        assertEquals(294_036_824L, camel.copySizeBytes)
        assertEquals("copy_exact_not_per_band", camel.sizeTruth)

        // Old server answer: fields absent, decode unchanged.
        val old = Gson().fromJson(
            "{\"recipe_id\":\"r1\",\"size_bytes\":294036824}",
            WireRecipe::class.java,
        )
        assertNull(old.copySizeBytes)
        assertNull(old.sizeTruth)
    }

    @Test
    fun `recipe exact truth stamps print exact plain with no staged rung`() {
        val print = PrintInfo(label = "Video", resolution = "720p")
            .withRecipeSizeTruth(
                WireRecipe(
                    recipeId = "r1", band = "720p",
                    copySizeBytes = 294_036_824L,
                    sizeTruth = "copy_exact_not_per_band",
                ),
                band = "720p",
            )
        // Denominator IS the copy size: exact plain, no approx.
        assertEquals(294_036_824L, print.sizeBytes)
        assertEquals(294_036_824L, print.copySizeBytes)
        assertEquals("copy_exact_not_per_band", print.sizeTruth)
    }

    @Test
    fun `recipe estimate stamps approx and never downgrades exact`() {
        val estimate = PrintInfo(label = "Video")
            .withRecipeSizeTruth(
                WireRecipe(
                    recipeId = "r1",
                    copySizeBytes = 300_000_000L,
                    sizeTruth = "unknown_or_estimate",
                ),
            )
        assertEquals(300_000_000L, estimate.sizeBytes)
        assertNull(estimate.copySizeBytes)
        assertEquals("unknown_or_estimate", estimate.sizeTruth)

        val exactPrint = PrintInfo(
            sizeBytes = 294_036_824L, copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        )
        assertEquals(
            exactPrint,
            exactPrint.withRecipeSizeTruth(
                WireRecipe(
                    recipeId = "r1", copySizeBytes = 300_000_000L,
                    sizeTruth = "unknown_or_estimate",
                ),
            ),
        )
    }

    @Test
    fun `recipe absent or bogus truth lends nothing`() {
        val bare = PrintInfo(label = "Video", resolution = "720p")
        // Absent (old server): unchanged honest unknown, even
        // with legacy size fields present.
        assertEquals(
            bare,
            bare.withRecipeSizeTruth(
                WireRecipe(recipeId = "r1", sizeBytes = 294_036_824L),
            ),
        )
        // Bogus: exact word with negative / tiny / missing size,
        // or a size with no truth word, lends nothing.
        for (recipe in listOf(
            WireRecipe(
                recipeId = "r1", copySizeBytes = -5L,
                sizeTruth = "copy_exact_not_per_band",
            ),
            WireRecipe(
                recipeId = "r1", copySizeBytes = 512L,
                sizeTruth = "copy_exact_not_per_band",
            ),
            WireRecipe(
                recipeId = "r1",
                sizeTruth = "copy_exact_not_per_band",
            ),
            WireRecipe(recipeId = "r1", copySizeBytes = 294_036_824L),
            WireRecipe(
                recipeId = "r1", copySizeBytes = -1L,
                sizeTruth = "unknown_or_estimate",
            ),
        )) {
            val stamped = bare.withRecipeSizeTruth(recipe, band = "720p")
            assertEquals(0L, stamped.sizeBytes)
            assertNull(stamped.copySizeBytes)
            assertNull(stamped.sizeTruth)
        }
        assertEquals(bare, bare.withRecipeSizeTruth(null))
    }

    @Test
    fun `recipe twin band option lends nothing own band stamps`() {
        val recipe = WireRecipe(
            recipeId = "r1", band = "1080p",
            qualityOptions = listOf(
                WireQualityOption(
                    band = "1080p", copySizeBytes = 900_000_000L,
                    sizeTruth = "copy_exact_not_per_band",
                ),
                WireQualityOption(
                    band = "720p", copySizeBytes = 294_036_824L,
                    sizeTruth = "copy_exact_not_per_band",
                ),
            ),
        )
        val bare = PrintInfo(label = "Video")
        // Playing band picks its own option only.
        assertEquals(
            294_036_824L,
            bare.withRecipeSizeTruth(recipe, band = "720p").copySizeBytes,
        )
        // A band no option names, or no band named: twin lends
        // nothing, stays unknown.
        assertNull(bare.withRecipeSizeTruth(recipe, band = "480p").copySizeBytes)
        assertNull(bare.withRecipeSizeTruth(recipe).copySizeBytes)
    }

    @Test
    fun `minted fallback twin clears size new exact stamps`() {
        val previousPrint = PrintInfo(
            label = "Video", resolution = "720p",
            sizeBytes = 294_036_824L, copySizeBytes = 294_036_824L,
            sizeTruth = "copy_exact_not_per_band",
        )
        // Different copy, no valid truth: previous size cleared
        // to honest unknown, never borrowed.
        val cleared = previousPrint.withRecipeSizeTruth(
            WireRecipe(recipeId = "r2", band = "720p"),
            band = "720p", replacingCopy = true,
        )
        assertEquals(0L, cleared.sizeBytes)
        assertNull(cleared.copySizeBytes)
        assertNull(cleared.sizeTruth)
        // Different copy with its own exact: stamps its own.
        val stamped = previousPrint.withRecipeSizeTruth(
            WireRecipe(
                recipeId = "r2", band = "720p",
                copySizeBytes = 410_000_000L,
                sizeTruth = "copy_exact_not_per_band",
            ),
            band = "720p", replacingCopy = true,
        )
        assertEquals(410_000_000L, stamped.sizeBytes)
        assertEquals(410_000_000L, stamped.copySizeBytes)
        // Same copy re-mint, absent truth (old server): print
        // unchanged.
        assertEquals(
            previousPrint,
            previousPrint.withRecipeSizeTruth(
                WireRecipe(recipeId = "r1", band = "720p"),
                band = "720p", replacingCopy = false,
            ),
        )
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
        // Single-handle and direct bundle prints: truth only from
        // the staged rung naming that exact handle/key.
        assertTrue(playerVm.contains("sameHandleRung("))
        assertTrue(playerVm.contains("copySizeBytes = sameCopy?.copySizeBytes"))
        assertTrue(playerVm.contains("sizeTruth = sameCopy?.sizeTruth"))
        // Recipe bundle: minted recipe's own truth stamps the
        // print (exact id only); minted fallback swap stamps or
        // clears, never borrows the previous copy's size.
        assertTrue(playerVm.contains("val mintedRecipe = plan?.mintedRecipeId?.let { plan.recipeById(it) }"))
        assertTrue(playerVm.contains(".withRecipeSizeTruth("))
        assertTrue(playerVm.contains("replacingCopy = run {"))
        // Service next seed staging: truth only from the prepared
        // rung whose handle IS the seed handle.
        assertTrue(playerVm.contains(".firstOrNull { it.streamId == prepared.handle }"))
        assertTrue(playerVm.contains("copySizeBytes = nextCopy?.copySizeBytes"))
        // Auto ladder: each rung handle reads its own staged/
        // persisted saved exact back and hands it to the ladder
        // builder keyed by that handle only.
        assertTrue(playerVm.contains("stagePersistedSavedExactFromLedger(handle, handle = handle)"))
        assertTrue(playerVm.contains("savedExactTotalsByHandle = orderedRungs.associate {"))
        assertTrue(playerVm.contains("it.streamId to store.peekSavedExactTotal(it.streamId)"))
        // Async keep fallback: each exactly-one fallback rung of
        // the staged ladder gets its own fire-and-forget keep
        // lookup beside the start lookup (never awaited, first
        // frame never delayed), keyed and stamped by its own
        // handle/band only. The start lookup is unchanged.
        assertTrue(playerVm.contains("lookupAsyncKeepFallbackRungs("))
        assertTrue(playerVm.contains("streamId, store.peekAutoLadder(streamId)?.rungs.orEmpty(),"))
        assertTrue(playerVm.contains("asyncKeepFallbackRungs(rungs, startHandle).forEach { rung ->"))
        assertTrue(playerVm.contains("sourceKey = KeepIdentity.sourceKeyFor(rung.streamId),"))
        assertTrue(playerVm.contains("exactHandle = rung.streamId,"))
        assertTrue(playerVm.contains("{ asyncKeepFallbackMatches(it, rung) }"))
        assertTrue(playerVm.contains("exactHandle = streamId,"))
        assertTrue(playerVm.contains("persistedKeepExactPatch("))
        val playBundle = source("$base/player/PlayBundle.kt")
        assertTrue(playBundle.contains("MAX_ASYNC_KEEP_FALLBACK_LOOKUPS"))
        assertTrue(playBundle.contains("handleCounts[handle] == 1"))

        // Player preview seed: truth from the seeded rendition.
        val service = source("$base/player/PlaybackService.kt")
        assertTrue(service.contains("copySizeBytes = rendition.print.copySizeBytes"))
        // Next-episode service seed: staged same-handle truth only,
        // guarded on the staged handle still matching the seed.
        val nextSeed = service.substringAfter("printLabel = \"Next episode\"").take(700)
        assertTrue(nextSeed.contains("copySizeBytes = store.nextPreloadCopySizeBytes"))
        assertTrue(nextSeed.contains("sizeTruth = store.nextPreloadSizeTruth"))
        assertTrue(nextSeed.contains("store.nextPreloadHandle == handle"))
        assertFalse(nextSeed.contains("rendition.print"))

        // Detail staging + first seed: option truth rides its rung,
        // first-seed truth only on an exact handle match.
        val detailVm = source("$base/viewmodel/DetailViewModel.kt")
        assertTrue(detailVm.contains("copySizeBytes = it.copySizeBytes"))
        assertTrue(detailVm.contains(".firstOrNull { it.streamId == handle }"))
        assertTrue(detailVm.contains("copySizeBytes = sameCopy?.copySizeBytes"))

        // Saved/local print: truth staged under the exact URI or
        // handle about to play, read back for that identity only.
        assertTrue(playerVm.contains("savedPrintInfo(store.peekSavedExactTotal(clean))"))
        assertTrue(playerVm.contains("store.peekSavedExactTotal(streamId)"))
        assertFalse(playerVm.contains("PrintInfo(label = \"Saved\")"))
        val downloadsScreen = source("$base/ui/screens/DownloadsScreen.kt")
        assertTrue(downloadsScreen.contains("stageSavedExactTotal(route.uri, row.item.exactTotalBytes)"))
        assertTrue(downloadsScreen.contains("stageSavedExactTotal(route.handle, row.item.exactTotalBytes)"))
        assertTrue(downloadsScreen.contains("row.download.exactTotalBytes"))
        assertTrue(downloadsScreen.contains("row.download.state == DeviceDownloadState.READY"))
        // Detail local play: only the ready row whose URI IS the
        // file lends truth; Local Files: the file's own size.
        assertTrue(detailVm.contains("it.localUri == uri"))
        assertTrue(detailVm.contains("stageSavedExactTotal("))
        val localFiles = source("$base/ui/screens/LocalFilesScreen.kt")
        assertTrue(localFiles.contains("stageSavedExactTotal("))
        assertTrue(localFiles.contains("file.sizeBytes.takeIf { it > 0L }"))

        // Persisted reopen: nothing staged reads the exact saved
        // copy back — ledger by exact URI/handle, keep row async
        // by exact source key, READY/COMPLETED size only, failure
        // unknown. No schema change: DB stays v19.
        assertTrue(playerVm.contains("stagePersistedSavedExactFromLedger(clean, localUri = clean)"))
        assertTrue(playerVm.contains("stagePersistedSavedExactFromLedger(streamId, handle = streamId)"))
        assertTrue(playerVm.contains("lookupPersistedKeepExactAsync("))
        assertTrue(playerVm.contains("keepSourceKeyFromLocalUri(clean)"))
        assertTrue(playerVm.contains("KeepIdentity.sourceKeyFor(streamId)"))
        assertTrue(playerVm.contains("row.state == DeviceDownloadState.READY"))
        assertTrue(playerVm.contains("task.stateEnum == CacheTaskState.COMPLETED"))
        assertTrue(playerVm.contains("persistedSavedExactTotalOrNull {"))
        assertTrue(playerVm.contains("cacheRepository.taskBySourceKey(cleanKey)"))
        val cacheRepository = source("$base/repository/CacheRepository.kt")
        assertTrue(cacheRepository.contains("suspend fun taskBySourceKey(sourceKey: String)"))
        assertTrue(cacheRepository.contains("taskDao.getBySourceKey(it)"))
        val appDatabase = source("$base/data/local/AppDatabase.kt")
        assertTrue(appDatabase.contains("version = 19,"))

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
