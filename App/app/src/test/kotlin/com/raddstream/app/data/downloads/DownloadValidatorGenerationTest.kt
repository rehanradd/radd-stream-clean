package com.raddstream.app.data.downloads

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

// Validator identity, generation guard and FGS timeout pause set:
// the download must continue the exact copy that was minted, and
// a stale drive must never write over a resumed one.
class DownloadValidatorGenerationTest {

    private val bytes = ByteArray(4 * 256 * 1024 + 4) { (it % 251).toByte() }

    @Test
    fun `journal v3 round trips validator and copy identity`() {
        val validator = HttpValidator(
            etag = "\"abc:123|def\"",
            lastModified = "Wed, 21 Oct 2015 07:28:00 GMT",
        )
        val journal = SegmentJournal.fresh(
            1_000, planSegments(1_000, 4), copyId = 42L, validator = validator,
        )
        assertTrue(journal.encode().startsWith("v3:"))
        assertEquals(journal, SegmentJournal.decode(journal.encode()))
    }

    @Test
    fun `journal without validator keeps v2 spelling and v1 still decodes`() {
        val journal = SegmentJournal.fresh(1_000, planSegments(1_000, 4), copyId = 7L)
        assertTrue(journal.encode().startsWith("v2:"))
        assertEquals(journal, SegmentJournal.decode(journal.encode()))
        val legacy = SegmentJournal.decode("1000|0:0-1000:250")
        assertEquals(250L, legacy?.bytesDownloaded())
        assertNull(legacy?.validator)
    }

    @Test
    fun `validator conflict needs both sides and weak etag never sends if-range`() {
        val stored = HttpValidator(etag = "\"one\"")
        assertTrue(httpValidatorsConflict(stored, HttpValidator(etag = "\"two\"")))
        assertFalse(httpValidatorsConflict(stored, HttpValidator(etag = "\"one\"")))
        assertFalse(httpValidatorsConflict(stored, null))
        assertFalse(httpValidatorsConflict(null, HttpValidator(etag = "\"two\"")))
        assertFalse(
            httpValidatorsConflict(
                HttpValidator(lastModified = "Wed, 21 Oct 2015 07:28:00 GMT"),
                HttpValidator(etag = "\"two\""),
            ),
        )
        assertEquals("\"one\"", stored.ifRangeValue())
        assertNull(HttpValidator(etag = "W/\"one\"").ifRangeValue())
        assertEquals(
            "Wed, 21 Oct 2015 07:28:00 GMT",
            HttpValidator(
                etag = "W/\"one\"",
                lastModified = "Wed, 21 Oct 2015 07:28:00 GMT",
            ).ifRangeValue(),
        )
    }

    @Test
    fun `validator adoption never launders existing bytes`() {
        val fresh = HttpValidator(etag = "\"new\"")
        assertEquals(fresh, mergedHttpValidator(null, fresh, bytesOnDisk = 0L))
        assertNull(mergedHttpValidator(null, fresh, bytesOnDisk = 10L))
        val stored = HttpValidator(etag = "\"same\"")
        val complemented = mergedHttpValidator(
            stored,
            HttpValidator(
                etag = "\"same\"",
                lastModified = "Wed, 21 Oct 2015 07:28:00 GMT",
            ),
            bytesOnDisk = 10L,
        )
        assertEquals("\"same\"", complemented?.etag)
        assertEquals("Wed, 21 Oct 2015 07:28:00 GMT", complemented?.lastModified)
        assertEquals(
            stored,
            mergedHttpValidator(stored, HttpValidator(etag = "\"other\""), 10L),
        )
    }

    @Test
    fun `generation guard refuses stale drive writes only`() {
        assertTrue(generationAllowsWrite(current = 3L, captured = 3L))
        assertTrue(generationAllowsWrite(current = 3L, captured = null))
        assertFalse(generationAllowsWrite(current = 3L, captured = 2L))
    }

    @Test
    fun `fgs timeout pauses active and queued once`() {
        assertEquals(
            listOf("a", "b", "c"),
            fgsTimeoutPauseIds(listOf("a", "b"), listOf("b", "c", "")),
        )
    }

    private class ValidatorFetcher(
        private val bytes: ByteArray,
        private val probeValidator: HttpValidator?,
        private val ifRangeRejected: Boolean = false,
    ) : SegmentFetcher {
        var seenValidator: HttpValidator? = null
        override suspend fun probe(url: String): RangeProbe =
            RangeProbe(true, bytes.size.toLong(), "video/mp4", probeValidator)

        override suspend fun probe(url: String, validator: HttpValidator?): RangeProbe {
            seenValidator = validator
            return RangeProbe(
                true, bytes.size.toLong(), "video/mp4", probeValidator,
                ifRangeRejected = ifRangeRejected,
            )
        }

        override suspend fun fetch(
            url: String,
            range: SegmentRange,
            alreadyDone: Long,
            write: (ByteArray, Int, Int) -> Unit,
        ): Long {
            val start = (range.start + alreadyDone).toInt()
            val chunk = bytes.copyOfRange(start, range.endExclusive.toInt())
            write(chunk, 0, chunk.size)
            return chunk.size.toLong()
        }
    }

    private fun partialJournal(validator: HttpValidator?): SegmentJournal {
        val ranges = planSegments(bytes.size.toLong(), 4)
        return SegmentJournal(
            bytes.size.toLong(),
            ranges.mapIndexed { i, range ->
                if (i == 0) SegmentState(range, range.length, true)
                else SegmentState(range, 0L, false)
            },
            copyId = 42L,
            validator = validator,
        )
    }

    @Test
    fun `changed validator over saved segments discards instead of splicing`() = runBlocking {
        val dir = Files.createTempDirectory("validator-test").toFile()
        try {
            val temp = File(dir, "out.tmp")
            java.io.RandomAccessFile(temp, "rw").use { it.setLength(bytes.size.toLong()) }
            val fetcher = ValidatorFetcher(bytes, HttpValidator(etag = "\"new\""))
            val outcome = SegmentedDownloader(fetcher, backoffMs = { _, _ -> 0L })
                .download(
                    "https://host.test/file", temp,
                    partialJournal(HttpValidator(etag = "\"old\"")),
                ) { _, _ -> }
            assertTrue(outcome is SegmentedOutcome.Failed)
            val failed = outcome as SegmentedOutcome.Failed
            assertEquals(
                SegmentedFailureDisposition.DISCARD_DIFFERENT_COPY, failed.disposition,
            )
            assertFalse(failed.keepsBytes)
            assertEquals("\"old\"", fetcher.seenValidator?.etag)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `if-range rejection over saved segments discards`() = runBlocking {
        val dir = Files.createTempDirectory("validator-test").toFile()
        try {
            val temp = File(dir, "out.tmp")
            java.io.RandomAccessFile(temp, "rw").use { it.setLength(bytes.size.toLong()) }
            val fetcher = ValidatorFetcher(
                bytes, HttpValidator(etag = "\"new\""), ifRangeRejected = true,
            )
            val outcome = SegmentedDownloader(fetcher, backoffMs = { _, _ -> 0L })
                .download(
                    "https://host.test/file", temp,
                    partialJournal(HttpValidator(etag = "\"old\"")),
                ) { _, _ -> }
            assertTrue(outcome is SegmentedOutcome.Failed)
            assertFalse((outcome as SegmentedOutcome.Failed).keepsBytes)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `fresh download adopts probe validator into outcome journal`() = runBlocking {
        val dir = Files.createTempDirectory("validator-test").toFile()
        try {
            val temp = File(dir, "out.tmp")
            val validator = HttpValidator(etag = "\"same\"")
            val fetcher = ValidatorFetcher(bytes, validator)
            val journal = SegmentJournal.fresh(
                bytes.size.toLong(), planSegments(bytes.size.toLong(), 4), copyId = 42L,
            )
            val snapshots = mutableListOf<SegmentJournal>()
            val outcome = SegmentedDownloader(fetcher, backoffMs = { _, _ -> 0L })
                .download("https://host.test/file", temp, journal) { _, snapshot ->
                    snapshots += snapshot
                }
            assertTrue(outcome is SegmentedOutcome.Complete)
            assertEquals(validator, (outcome as SegmentedOutcome.Complete).journal.validator)
            assertTrue(snapshots.isNotEmpty())
            assertTrue(snapshots.all { it.validator == validator })
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun validatorClient(
        responseEtag: String,
        fullOnIfRange: Boolean = false,
        seenIfRange: MutableList<String?> = mutableListOf(),
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            seenIfRange += request.header("If-Range")
            val range = request.header("Range").orEmpty()
            if (fullOnIfRange && request.header("If-Range") != null) {
                return@addInterceptor Response.Builder()
                    .request(request).protocol(Protocol.HTTP_1_1).code(200)
                    .message("OK")
                    .header("ETag", responseEtag)
                    .header("Content-Type", "video/mp4")
                    .body(bytes.toResponseBody("video/mp4".toMediaType()))
                    .build()
            }
            val wanted = range.removePrefix("bytes=").split("-")
            val start = wanted[0].toLong()
            val end = wanted[1].toLong()
            val slice = bytes.copyOfRange(start.toInt(), (end + 1).toInt())
            Response.Builder()
                .request(request).protocol(Protocol.HTTP_1_1).code(206)
                .message("Partial Content")
                .header("Content-Range", "bytes $start-$end/${bytes.size}")
                .header("ETag", responseEtag)
                .header("Content-Type", "video/mp4")
                .body(slice.toResponseBody("video/mp4".toMediaType()))
                .build()
        }
        .build()

    @Test
    fun `real fetcher sends if-range and captures probe validator`() = runBlocking {
        val seen = mutableListOf<String?>()
        val fetcher = OkHttpSegmentFetcher(validatorClient("\"v1\"", seenIfRange = seen))
        val probe = fetcher.probe(
            "https://host.test/file", HttpValidator(etag = "\"v1\""),
        )
        assertEquals(listOf("\"v1\""), seen)
        assertEquals("\"v1\"", probe.validator?.etag)
        assertFalse(probe.ifRangeRejected)
    }

    @Test
    fun `real fetcher full answer to if-range segment is validator changed`() = runBlocking {
        val fetcher = OkHttpSegmentFetcher(
            validatorClient("\"v2\"", fullOnIfRange = true),
        )
        try {
            fetcher.fetch(
                "https://host.test/file", SegmentRange(1, 250, 500), 0L,
                bytes.size.toLong(), HttpValidator(etag = "\"v1\""),
            ) { _, _, _ -> }
            fail("expected validator changed")
        } catch (e: SegmentFetchException) {
            assertEquals(SegmentFailureKind.VALIDATOR_CHANGED, e.kind)
        }
    }

    @Test
    fun `real fetcher refuses 206 naming a different validator before writing`() = runBlocking {
        val fetcher = OkHttpSegmentFetcher(validatorClient("\"v2\""))
        var wrote = false
        try {
            fetcher.fetch(
                "https://host.test/file", SegmentRange(1, 250, 500), 0L,
                bytes.size.toLong(), HttpValidator(etag = "\"v1\""),
            ) { _, _, _ -> wrote = true }
            fail("expected validator changed")
        } catch (e: SegmentFetchException) {
            assertEquals(SegmentFailureKind.VALIDATOR_CHANGED, e.kind)
            assertFalse(wrote)
        }
    }
}
