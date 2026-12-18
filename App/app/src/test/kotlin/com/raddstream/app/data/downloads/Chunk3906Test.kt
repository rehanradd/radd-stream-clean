package com.raddstream.app.data.downloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
class Chunk3906Test {
 @Test fun chunksTileAndBitmapResume() {
  val c = planChunks(130_759_647L)
  assertTrue(c.size > 8); assertEquals(0L, c.first().start)
  assertEquals(130_759_647L, c.last().endExclusive)
  val j = SegmentJournal.fresh(130_759_647L, c)
  assertEquals(j, SegmentJournal.decode(j.encode()))
 }
 @Test fun adaptiveWorkersBounds() {
  assertEquals(6, adaptiveWorkers(4, 3_000_000))
  assertEquals(8, adaptiveWorkers(7, 3_000_000))
  assertEquals(2, adaptiveWorkers(4, 0, rateLimited = true))
  // 3956 Nine 31 KB/s: slow aggregate = per-connection throttle,
  // add a worker; only 429 halves.
  assertEquals(5, adaptiveWorkers(4, 100_000))
  assertEquals(8, adaptiveWorkers(8, 100_000))
 }
}
// watch40 -> download remaining60 proof (pure planner)
class Reuse3906Test {
 @org.junit.Test fun watch40Download60() {
  val total = 100_000_000L
  val j = reuseJournal("32", "32", total, total, listOf(CachedRange(0, 40_000_000L)))!!
  org.junit.Assert.assertTrue(j.bytesDownloaded() >= 39_000_000L)
  org.junit.Assert.assertTrue(j.missingIndices().isNotEmpty())
  org.junit.Assert.assertEquals(null, reuseJournal("31", "32", total, total, listOf(CachedRange(0, 40_000_000L))))
 }
}
