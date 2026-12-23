package com.raddstream.app.data.downloads

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane8b download zero-reuse proof, range-log level (device proof
 * still owed): kill copy A mid-download, request copy B -- B must
 * fetch every range from byte 0 and land B's bytes only, reusing
 * zero A bytes. Re-request A -- only the missing ranges are
 * fetched, each resuming at its journal offset. The range log is
 * the proof, not the final size (A and B here are the same size,
 * the splice case a size check cannot catch).
 */
class Lane8bDownloadZeroReuseTest {

    private val total = 4L * 256 * 1024
    private val bytesA = ByteArray(total.toInt()) { (it % 251).toByte() }
    private val bytesB = ByteArray(total.toInt()) { (255 - it % 251).toByte() }

    /** Records every (index, alreadyDone) range request in order. */
    private class RangeLogFetcher(private val bytes: ByteArray) : SegmentFetcher {
        val log = ArrayList<Pair<Int, Long>>()

        override suspend fun probe(url: String): RangeProbe =
            RangeProbe(true, bytes.size.toLong(), "video/mp4")

        override suspend fun fetch(
            url: String,
            range: SegmentRange,
            alreadyDone: Long,
            write: (ByteArray, Int, Int) -> Unit,
        ): Long {
            log.add(range.index to alreadyDone)
            val start = (range.start + alreadyDone).toInt()
            val chunk = bytes.copyOfRange(start, range.endExclusive.toInt())
            write(chunk, 0, chunk.size)
            return chunk.size.toLong()
        }
    }

    private fun engine(fetcher: SegmentFetcher) =
        SegmentedDownloader(fetcher, backoffMs = { _, _ -> 0L })

    /** A journal with segment 0 done and segment 1 half done. */
    private fun partialJournalA(): SegmentJournal {
        val fresh = SegmentJournal.fresh(total, planSegments(total, 4), copyId = 42L)
        return fresh.copy(segments = fresh.segments.mapIndexed { i, s ->
            when (i) {
                0 -> s.copy(downloadedBytes = s.range.length, done = true)
                1 -> s.copy(downloadedBytes = s.range.length / 2, done = false)
                else -> s
            }
        })
    }

    @Test
    fun differentCopyReusesZeroBytesAndFetchesEveryRange() = runBlocking {
        val dir = Files.createTempDirectory("lane8b-zero-reuse").toFile()
        try {
            val journalA = partialJournalA()
            assertTrue(journalA.bytesDownloaded() > 0L)
            // Same size, different copy: identity gate refuses A bytes.
            assertFalse(journalA.matchesCopy(43L, total))
            assertTrue(resumeMustRestartForCopy(42L, 43L, journalA.bytesDownloaded()))

            val journalB = SegmentJournal.fresh(total, planSegments(total, 4), copyId = 43L)
            assertEquals(0L, journalB.bytesDownloaded())
            val fetcherB = RangeLogFetcher(bytesB)
            val temp = File(dir, "b.tmp")
            val outcome = engine(fetcherB)
                .download("https://host.test/b", temp, journalB) { _, _ -> }
            assertTrue(outcome is SegmentedOutcome.Complete)
            // Every range fetched, each from offset 0: zero reuse.
            assertEquals(
                listOf(0, 1, 2, 3),
                fetcherB.log.map { it.first }.sorted(),
            )
            assertTrue(
                "B reused bytes: ${fetcherB.log}",
                fetcherB.log.all { it.second == 0L },
            )
            assertEquals(bytesB.toList(), temp.readBytes().toList())
            assertEquals(43L, (outcome as SegmentedOutcome.Complete).journal.copyId)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sameCopyResumeFetchesOnlyMissingRangesAtJournalOffsets() = runBlocking {
        val dir = Files.createTempDirectory("lane8b-resume").toFile()
        try {
            val journalA = partialJournalA()
            assertTrue(journalA.matchesCopy(42L, total))
            // Seed the temp file with A's on-disk bytes as the real
            // resume would find them.
            val temp = File(dir, "a.tmp")
            val seeded = ByteArray(total.toInt())
            System.arraycopy(bytesA, 0, seeded, 0,
                (journalA.segments[0].range.length +
                    journalA.segments[1].downloadedBytes).toInt())
            temp.writeBytes(seeded)

            val fetcherA = RangeLogFetcher(bytesA)
            val outcome = engine(fetcherA)
                .download("https://host.test/a", temp, journalA) { _, _ -> }
            assertTrue(outcome is SegmentedOutcome.Complete)
            // Segment 0 never re-fetched; 1 resumes at its half offset;
            // 2 and 3 fetch whole. Nothing else is requested.
            assertEquals(
                mapOf(
                    1 to journalA.segments[1].downloadedBytes,
                    2 to 0L,
                    3 to 0L,
                ),
                fetcherA.log.toMap(),
            )
            assertEquals(bytesA.toList(), temp.readBytes().toList())
        } finally {
            dir.deleteRecursively()
        }
    }
}
