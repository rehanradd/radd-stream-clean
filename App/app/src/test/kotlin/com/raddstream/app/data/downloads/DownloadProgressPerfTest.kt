package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Progress-tick cost guards (30 Dec 2026): a ~250 ms tick used to
 * re-decode every row's plan/metadata JSON, and each moving
 * download separately rewrote the whole persisted ledger about
 * once a second. These pin the shared flush throttle and the
 * per-row decode cache that replaced that shape — including that
 * a changed decode input still repaints, so no stale band or
 * metadata can ride the cache.
 */
class DownloadProgressPerfTest {

    // ---- ProgressFlushThrottle ----

    @Test
    fun firstFlushIsDueThenIntervalGates() {
        val throttle = ProgressFlushThrottle(1_000L)
        assertTrue(throttle.tryAcquire(10_000L))
        assertFalse(throttle.tryAcquire(10_250L))
        assertFalse(throttle.tryAcquire(10_999L))
        assertTrue(throttle.tryAcquire(11_000L))
    }

    @Test
    fun manyDownloadsShareOneFlushPerInterval() {
        // Three downloads ticking every 250 ms, staggered: the old
        // per-download throttle flushed ~3x/sec; the shared one
        // flushes once, and that one write is a whole-ledger
        // snapshot carrying all three rows' progress.
        val throttle = ProgressFlushThrottle(1_000L)
        var flushes = 0
        for (tickMs in 0L..3_000L step 250L) {
            repeat(3) { if (throttle.tryAcquire(tickMs)) flushes++ }
        }
        // Due at 0, 1000, 2000, 3000 — never more than once a second
        // however many downloads are moving.
        assertEquals(4, flushes)
    }

    @Test
    fun acquiredFlushRestartsTheInterval() {
        val throttle = ProgressFlushThrottle(1_000L)
        assertTrue(throttle.tryAcquire(0L))
        assertTrue(throttle.tryAcquire(1_500L))
        // The next window runs from the flush that happened, not
        // from a fixed grid: 2_499 is still inside it.
        assertFalse(throttle.tryAcquire(2_499L))
        assertTrue(throttle.tryAcquire(2_500L))
    }

    // ---- DownloadRowDecodeCache ----

    private fun decode(
        cache: DownloadRowDecodeCache,
        id: String = "row-1",
        recipePlanJson: String? = "plan",
        recipeId: String? = "recipe-1",
        band: String? = "1080p",
        printLabel: String = "1080p",
        metadataJson: String? = "meta",
        compute: () -> Pair<String?, DownloadMetadataSnapshot?>,
    ) = cache.decode(id, recipePlanJson, recipeId, band, printLabel, metadataJson, compute)

    @Test
    fun unchangedRowDecodesOnceAcrossTicks() {
        val cache = DownloadRowDecodeCache()
        var computes = 0
        val metadata = DownloadMetadataSnapshot(year = 2026)
        repeat(20) {
            val (actualBand, decoded) = decode(cache) {
                computes++
                "480p" to metadata
            }
            assertEquals("480p", actualBand)
            assertSame(metadata, decoded)
        }
        assertEquals(1, computes)
    }

    @Test
    fun nullResultsAreCachedToo() {
        // A row with no plan/metadata must not re-run the decode
        // every tick just to learn it is still null.
        val cache = DownloadRowDecodeCache()
        var computes = 0
        repeat(5) {
            val (actualBand, metadata) = decode(
                cache, recipePlanJson = null, recipeId = null,
                band = null, metadataJson = null,
            ) {
                computes++
                null to null
            }
            assertNull(actualBand)
            assertNull(metadata)
        }
        assertEquals(1, computes)
    }

    @Test
    fun anyChangedInputRedecodes() {
        val cache = DownloadRowDecodeCache()
        var computes = 0
        fun counted(): Pair<String?, DownloadMetadataSnapshot?> {
            computes++
            return "band-$computes" to null
        }
        assertEquals("band-1", decode(cache, compute = ::counted).first)
        // Each decode input, changed alone, must repaint.
        assertEquals(
            "band-2",
            decode(cache, recipePlanJson = "plan-2", compute = ::counted).first,
        )
        assertEquals(
            "band-3",
            decode(
                cache, recipePlanJson = "plan-2", recipeId = "recipe-2",
                compute = ::counted,
            ).first,
        )
        assertEquals(
            "band-4",
            decode(
                cache, recipePlanJson = "plan-2", recipeId = "recipe-2",
                band = "720p", compute = ::counted,
            ).first,
        )
        assertEquals(
            "band-5",
            decode(
                cache, recipePlanJson = "plan-2", recipeId = "recipe-2",
                band = "720p", printLabel = "720p", compute = ::counted,
            ).first,
        )
        assertEquals(
            "band-6",
            decode(
                cache, recipePlanJson = "plan-2", recipeId = "recipe-2",
                band = "720p", printLabel = "720p", metadataJson = "meta-2",
                compute = ::counted,
            ).first,
        )
        assertEquals(6, computes)
    }

    @Test
    fun equalButNewStringsStillHitTheCache() {
        // A ledger reload rebuilds equal strings as new objects;
        // equality, not identity alone, is the hit rule.
        val cache = DownloadRowDecodeCache()
        var computes = 0
        decode(cache, recipePlanJson = String(charArrayOf('p', 'l', 'a', 'n'))) {
            computes++
            "480p" to null
        }
        decode(cache, recipePlanJson = String(charArrayOf('p', 'l', 'a', 'n'))) {
            computes++
            "720p" to null
        }
        assertEquals(1, computes)
    }

    @Test
    fun rowsAreCachedIndependentlyAndRetainPrunesRemoved() {
        val cache = DownloadRowDecodeCache()
        var computes = 0
        fun counted(): Pair<String?, DownloadMetadataSnapshot?> {
            computes++
            return "band-$computes" to null
        }
        assertEquals("band-1", decode(cache, id = "a", compute = ::counted).first)
        assertEquals("band-2", decode(cache, id = "b", compute = ::counted).first)
        assertEquals("band-1", decode(cache, id = "a", compute = ::counted).first)
        // Row b leaves the ledger: its entry is forgotten, row a's
        // survives, and a later row reusing id b decodes fresh.
        cache.retain(setOf("a"))
        assertEquals("band-1", decode(cache, id = "a", compute = ::counted).first)
        assertEquals("band-3", decode(cache, id = "b", compute = ::counted).first)
        assertEquals(3, computes)
    }
}
