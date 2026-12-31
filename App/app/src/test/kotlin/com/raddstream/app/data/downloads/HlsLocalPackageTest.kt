package com.raddstream.app.data.downloads

import com.raddstream.app.player.localPlaybackProtocolMime
import java.io.File
import java.io.IOException
import java.nio.file.Files
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local HLS package download/play, pinned with a generic open
 * sample (example.invalid, fake fetcher, no network): master
 * with separate audio/subtitle renditions, AES-128 key rotation,
 * a discontinuity, an init-segment change, package resume, and
 * legacy merged-file wrap repair. The package must be
 * self-contained: local playlists naming local segment/init/key
 * files only, so offline play needs no network at all.
 */
class HlsLocalPackageTest {

    private class FakeFetcher(
        private val texts: Map<String, String>,
        private val bytes: Map<String, ByteArray>,
        private val failBytesOn: Set<String> = emptySet(),
    ) : HlsFileFetcher {
        val byteRequests = mutableListOf<String>()
        override suspend fun fetchText(
            url: String,
            headers: Map<String, String>,
        ): HlsFileTextFetch =
            texts[url]?.let { HlsFileTextFetch(it, url, 200) }
                ?: HlsFileTextFetch("", url, 404)

        override suspend fun fetchBytes(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
        ): HlsFileBytesFetch {
            byteRequests += url
            if (url in failBytesOn) throw IOException("boom")
            val body = bytes[url] ?: return HlsFileBytesFetch(ByteArray(0), 404)
            if (range == null) return HlsFileBytesFetch(body, 200)
            val start = range.first.toInt()
            val end = minOf(range.last.toInt(), body.size - 1)
            if (start > end) return HlsFileBytesFetch(ByteArray(0), 416)
            return HlsFileBytesFetch(body.copyOfRange(start, end + 1), 206)
        }
    }

    private class MemoryPackageSink : HlsPackageSink {
        val files = LinkedHashMap<String, ByteArray>()
        override fun writeFile(name: String, bytes: ByteArray) {
            files[name] = bytes.copyOf()
        }

        override fun fileLength(name: String): Long =
            files[name]?.size?.toLong() ?: -1L

        override fun readText(name: String): String? =
            files[name]?.toString(Charsets.UTF_8)

        override fun deleteFile(name: String) {
            files.remove(name)
        }

        fun validate(): List<String> {
            val master = readText(HLS_PACKAGE_MASTER)
            val mediaNames = if (master == null) {
                emptyList()
            } else {
                HlsFilePlaylist.parseMasterVariants(master).map { it.uri } +
                    HlsFilePlaylist.parseMediaRenditions(master).mapNotNull { it.uri }
            }
            val texts = mediaNames.mapNotNull { name ->
                readText(name)?.let { name to it }
            }.toMap()
            return validateLocalHlsPackage(master, texts) { fileLength(it) }
        }
    }

    private class MemorySink : HlsFileSink {
        var length = 0L
        override fun length(): Long = length
        override fun append(bytes: ByteArray) {
            length += bytes.size
        }
    }

    private fun tsSegment(marker: Byte): ByteArray {
        val out = ByteArray(188 * 2) { marker }
        out[0] = 0x47
        out[188] = 0x47
        return out
    }

    private fun encrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plain)
    }

    private fun sequenceIv(sequence: Long): ByteArray {
        val out = ByteArray(16)
        var value = sequence
        for (i in 15 downTo 8) {
            out[i] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        return out
    }

    @Test
    fun `open sample downloads as a self contained local package`() = runBlocking {
        val base = "https://example.invalid/sample/"
        val key0 = ByteArray(16) { it.toByte() }
        val key1 = ByteArray(16) { (it + 32).toByte() }
        // Media sequence 5: segment IVs derive from 5,6,7 online;
        // the local playlist must carry them explicitly because
        // its own media sequence restarts at 0.
        val plain0 = tsSegment(0x11)
        val plain1 = tsSegment(0x22)
        val plain2 = tsSegment(0x33)
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="subs-en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO="audio",SUBTITLES="subs"
            video.m3u8
        """.trimIndent()
        val video = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:5
            #EXT-X-KEY:METHOD=AES-128,URI="key0.bin"
            #EXTINF:6.0,
            seg0.ts
            #EXTINF:6.0,
            seg1.ts
            #EXT-X-DISCONTINUITY
            #EXT-X-KEY:METHOD=AES-128,URI="key1.bin"
            #EXTINF:6.0,
            seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val audio = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            a0.aac
            #EXTINF:6.0,
            a1.aac
            #EXTINF:6.0,
            a2.aac
            #EXT-X-ENDLIST
        """.trimIndent()
        val subs = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            s0.vtt
            #EXTINF:6.0,
            s1.vtt
            #EXTINF:6.0,
            s2.vtt
            #EXT-X-ENDLIST
        """.trimIndent()
        val fetcher = FakeFetcher(
            texts = mapOf(
                base + "master.m3u8" to master,
                base + "video.m3u8" to video,
                base + "audio.m3u8" to audio,
                base + "subs-en.m3u8" to subs,
            ),
            bytes = mapOf(
                base + "key0.bin" to key0,
                base + "key1.bin" to key1,
                base + "seg0.ts" to encrypt(key0, sequenceIv(5), plain0),
                base + "seg1.ts" to encrypt(key0, sequenceIv(6), plain1),
                base + "seg2.ts" to encrypt(key1, sequenceIv(7), plain2),
                base + "a0.aac" to "AUDIO0".toByteArray(),
                base + "a1.aac" to "AUDIO1".toByteArray(),
                base + "a2.aac" to "AUDIO2".toByteArray(),
                base + "s0.vtt" to "WEBVTT\n\n00:00.000 --> 00:06.000\nOne\n".toByteArray(),
                base + "s1.vtt" to "WEBVTT\n\n00:06.000 --> 00:12.000\nTwo\n".toByteArray(),
                base + "s2.vtt" to "WEBVTT\n\n00:12.000 --> 00:18.000\nThree\n".toByteArray(),
            ),
        )
        val packageSink = MemoryPackageSink()
        val progress = mutableListOf<HlsFileProgress>()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(
                playlistUrl = base + "master.m3u8",
                sink = MemorySink(),
                resume = null,
                band = "360p",
                packageSink = packageSink,
            ) { progress += it }
        val complete = outcome as HlsFileOutcome.Complete
        assertEquals("m3u8", complete.containerExtension)
        assertEquals(3, complete.totalSegments)

        // Every referenced file is local and present; nothing in
        // any playlist reaches back to the network.
        assertEquals(emptyList<String>(), packageSink.validate())
        for ((name, bytes) in packageSink.files) {
            if (name.endsWith(".m3u8")) {
                val text = bytes.toString(Charsets.UTF_8)
                assertFalse("$name leaks a network address", "example.invalid" in text)
                assertFalse("$name leaks http", "http" in text)
            }
        }
        // Segments keep their original encrypted bytes; keys ride
        // beside them; the local playlist names both with the
        // explicit sequence IVs.
        assertTrue(packageSink.files.getValue("seg-00000.ts")
            .contentEquals(encrypt(key0, sequenceIv(5), plain0)))
        assertTrue(packageSink.files.getValue("key-0.bin").contentEquals(key0))
        assertTrue(packageSink.files.getValue("key-1.bin").contentEquals(key1))
        val localVideo = packageSink.readText(HLS_PACKAGE_VIDEO)!!
        assertTrue(localVideo.contains("#EXT-X-DISCONTINUITY"))
        assertTrue(localVideo.contains("URI=\"key-0.bin\""))
        assertTrue(localVideo.contains("URI=\"key-1.bin\""))
        assertTrue(localVideo.contains("IV=0x00000000000000000000000000000005"))
        assertTrue(localVideo.contains("#EXT-X-ENDLIST"))
        // Renditions are playlists in the master, not merged files.
        val localMaster = packageSink.readText(HLS_PACKAGE_MASTER)!!
        assertTrue(localMaster.contains("TYPE=AUDIO"))
        assertTrue(localMaster.contains("TYPE=SUBTITLES"))
        assertTrue(localMaster.contains("audio.m3u8"))
        assertNotNull(packageSink.files["audio-seg-00000.aac"])
        assertNotNull(packageSink.files["sub-en-seg-00000.vtt"])
        // The ledger URI shape classifies as HLS for the player.
        val (protocol, mime) = localPlaybackProtocolMime(
            "file:///data/downloads/hls-pkg-abc/master.m3u8",
            fileName = "Sample.mp4",
            rowMimeType = HLS_PACKAGE_MIME,
        )
        assertEquals("hls", protocol)
        assertEquals("application/x-mpegURL", mime)
        assertTrue(isHlsPackageUri("file:///data/downloads/hls-pkg-abc/master.m3u8"))
    }

    @Test
    fun `fmp4 init change keeps both inits in the package`() = runBlocking {
        val base = "https://example.invalid/fmp4/"
        fun box(type: String, payload: Int): ByteArray {
            val out = ByteArray(8 + payload) { 0x2A }
            val size = out.size
            out[0] = (size ushr 24).toByte()
            out[1] = (size ushr 16).toByte()
            out[2] = (size ushr 8).toByte()
            out[3] = size.toByte()
            type.toByteArray(Charsets.ISO_8859_1).copyInto(out, 4)
            return out
        }
        val init0 = box("ftyp", 8) + box("moov", 16)
        val init1 = box("ftyp", 8) + box("moov", 24)
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXT-X-MAP:URI="init0.mp4"
            #EXTINF:4.0,
            seg0.m4s
            #EXT-X-DISCONTINUITY
            #EXT-X-MAP:URI="init1.mp4"
            #EXTINF:4.0,
            seg1.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val fetcher = FakeFetcher(
            texts = mapOf(base + "video.m3u8" to playlist),
            bytes = mapOf(
                base + "init0.mp4" to init0,
                base + "init1.mp4" to init1,
                base + "seg0.m4s" to box("moof", 32),
                base + "seg1.m4s" to box("moof", 40),
            ),
        )
        val packageSink = MemoryPackageSink()
        val outcome = HlsFileDownloader(fetcher, HlsFileHeadersProvider { emptyMap() })
            .download(
                playlistUrl = base + "video.m3u8",
                sink = MemorySink(),
                resume = null,
                packageSink = packageSink,
            ) {}
        assertTrue(outcome is HlsFileOutcome.Complete)
        assertEquals(emptyList<String>(), packageSink.validate())
        assertTrue(packageSink.files.getValue("init-0.mp4").contentEquals(init0))
        assertTrue(packageSink.files.getValue("init-1.mp4").contentEquals(init1))
        val localVideo = packageSink.readText(HLS_PACKAGE_VIDEO)!!
        assertTrue(localVideo.contains("#EXT-X-MAP:URI=\"init-0.mp4\""))
        assertTrue(localVideo.contains("#EXT-X-MAP:URI=\"init-1.mp4\""))
        assertTrue(localVideo.contains("#EXT-X-DISCONTINUITY"))
    }

    @Test
    fun `package resume verifies segment files and fetches only the rest`() = runBlocking {
        val base = "https://example.invalid/resume/"
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg0.ts
            #EXTINF:6.0,
            seg1.ts
            #EXTINF:6.0,
            seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val segmentBytes = mapOf(
            base + "seg0.ts" to tsSegment(0x11),
            base + "seg1.ts" to tsSegment(0x22),
            base + "seg2.ts" to tsSegment(0x33),
        )
        val packageSink = MemoryPackageSink()
        val progress = mutableListOf<HlsFileProgress>()
        val first = HlsFileDownloader(
            FakeFetcher(
                texts = mapOf(base + "video.m3u8" to playlist),
                bytes = segmentBytes,
                failBytesOn = setOf(base + "seg2.ts"),
            ),
            HlsFileHeadersProvider { emptyMap() },
        ).download(
            playlistUrl = base + "video.m3u8",
            sink = MemorySink(),
            resume = null,
            packageSink = packageSink,
        ) { progress += it }
        assertTrue(first is HlsFileOutcome.Failed)
        assertNotNull(packageSink.files["seg-00000.ts"])
        assertNotNull(packageSink.files["seg-00001.ts"])
        assertNull(packageSink.files["seg-00002.ts"])
        val checkpoint = HlsFileCheckpoint(
            progress.last().signature,
            progress.last().nextSegmentIndex,
            progress.last().videoBytesDownloaded,
        )
        assertEquals(2, checkpoint.nextSegmentIndex)

        val secondFetcher = FakeFetcher(
            texts = mapOf(base + "video.m3u8" to playlist),
            bytes = segmentBytes,
        )
        val second = HlsFileDownloader(secondFetcher, HlsFileHeadersProvider { emptyMap() })
            .download(
                playlistUrl = base + "video.m3u8",
                sink = MemorySink(),
                resume = checkpoint,
                packageSink = packageSink,
            ) {}
        assertTrue(second is HlsFileOutcome.Complete)
        assertEquals(listOf(base + "seg2.ts"), secondFetcher.byteRequests)
        assertEquals(emptyList<String>(), packageSink.validate())

        // A missing segment file under the checkpoint is a stale
        // resume, never a splice over a hole.
        packageSink.deleteFile("seg-00001.ts")
        val third = HlsFileDownloader(
            FakeFetcher(texts = mapOf(base + "video.m3u8" to playlist), bytes = segmentBytes),
            HlsFileHeadersProvider { emptyMap() },
        ).download(
            playlistUrl = base + "video.m3u8",
            sink = MemorySink(),
            resume = checkpoint,
            packageSink = packageSink,
        ) {}
        assertTrue(third is HlsFileOutcome.StaleResume)
    }

    @Test
    fun `legacy merged ts wraps by pcr duration`() {
        fun pcrPacket(pcrBase: Long): ByteArray {
            val packet = ByteArray(188)
            packet[0] = 0x47
            packet[3] = 0x20 // adaptation field only
            packet[4] = 7 // adaptation length
            packet[5] = 0x10 // PCR flag
            packet[6] = (pcrBase ushr 25).toByte()
            packet[7] = (pcrBase ushr 17).toByte()
            packet[8] = (pcrBase ushr 9).toByte()
            packet[9] = (pcrBase ushr 1).toByte()
            packet[10] = (((pcrBase and 1L) shl 7) or 0x7EL).toByte()
            return packet
        }
        val head = pcrPacket(90_000L) + tsSegment(0x11)
        val tail = tsSegment(0x22) + pcrPacket(90_000L + 90_000L * 120)
        assertEquals(120.0, tsPcrDurationSeconds(head, tail)!!, 0.001)
        val plan = legacyMergedWrapPlan(
            mediaFileName = "media.ts",
            head = head,
            tail = tail,
            fileLength = 10_000_000L,
        )
        assertNotNull(plan)
        assertEquals(LegacyMergedKind.TS, plan!!.kind)
        assertEquals(120.0, plan.durationSeconds, 0.001)
        assertEquals("media.ts", plan.entries.single().fileName)
        assertTrue(isLegacyMergedHlsRow(true, true, "file:///d/Title.ts"))
        assertFalse(
            isLegacyMergedHlsRow(
                true, true, "file:///d/hls-pkg-abc/master.m3u8",
            ),
        )
        assertFalse(isLegacyMergedHlsRow(false, true, "file:///d/Title.ts"))
        // No PCR and no declared duration: never wrap under a guess.
        assertNull(
            legacyMergedWrapPlan(
                "media.ts", tsSegment(0x11), tsSegment(0x22), 1_000_000L,
            ),
        )
    }

    @Test
    fun `legacy merged fmp4 wraps init and media byte ranges`() {
        fun box(type: String, payload: ByteArray): ByteArray {
            val out = ByteArray(8 + payload.size)
            val size = out.size
            out[0] = (size ushr 24).toByte()
            out[1] = (size ushr 16).toByte()
            out[2] = (size ushr 8).toByte()
            out[3] = size.toByte()
            type.toByteArray(Charsets.ISO_8859_1).copyInto(out, 4)
            payload.copyInto(out, 8)
            return out
        }
        // mvhd version 0: version/flags, creation, modification,
        // timescale 1000, duration 90000 -> 90 seconds.
        val mvhdPayload = ByteArray(20)
        mvhdPayload[14] = 0x03
        mvhdPayload[15] = 0xE8.toByte() // timescale 1000 at offset 12
        mvhdPayload[17] = 0x01
        mvhdPayload[18] = 0x5F
        mvhdPayload[19] = 0x90.toByte() // duration 90000 at offset 16
        val init = box("ftyp", ByteArray(8)) +
            box("moov", box("mvhd", mvhdPayload))
        val media = box("moof", ByteArray(64)) + box("mdat", ByteArray(128))
        val merged = init + media
        assertEquals(90.0, mp4MovieDurationSeconds(init)!!, 0.001)
        val plan = legacyMergedWrapPlan(
            mediaFileName = "media.mp4",
            head = merged,
            tail = merged.copyOfRange(merged.size - 64, merged.size),
            fileLength = merged.size.toLong(),
        )
        assertNotNull(plan)
        assertEquals(LegacyMergedKind.FMP4, plan!!.kind)
        assertEquals(init.size.toLong(), plan.initByteRange!!.length)
        val entry = plan.entries.single()
        assertEquals("media.mp4", entry.initFileName)
        assertEquals(init.size.toLong(), entry.byteRange!!.offset)
        assertEquals(media.size.toLong(), entry.byteRange.length)
        val playlist = buildLocalMediaPlaylist(plan.entries, endList = true)
        assertTrue(playlist.contains("#EXT-X-MAP:URI=\"media.mp4\""))
        assertTrue(playlist.contains("#EXT-X-BYTERANGE:"))
    }

    @Test
    fun `package validation refuses network references and holes`() {
        val master = buildLocalMasterPlaylist()
        val video = buildLocalMediaPlaylist(
            listOf(LocalHlsSegmentEntry("seg-00000.ts", 6.0)),
            endList = true,
        )
        assertEquals(
            emptyList<String>(),
            validateLocalHlsPackage(master, mapOf(HLS_PACKAGE_VIDEO to video)) { 100L },
        )
        assertTrue(
            validateLocalHlsPackage(master, mapOf(HLS_PACKAGE_VIDEO to video)) { -1L }
                .isNotEmpty(),
        )
        val leaking = video.replace("seg-00000.ts", "https://example.invalid/seg.ts")
        assertTrue(
            validateLocalHlsPackage(master, mapOf(HLS_PACKAGE_VIDEO to leaking)) { 100L }
                .any { "leaves the device" in it },
        )
    }

    @Test
    fun `package validation refuses byte ranges past a truncated file`() {
        // Team5 offline: the media file exists and is non-empty
        // but truncated — declared ranges run past EOF, so the
        // package is not offline-complete.
        val master = buildLocalMasterPlaylist()
        val video = buildLocalMediaPlaylist(
            listOf(
                LocalHlsSegmentEntry(
                    "media.mp4", 6.0,
                    byteRange = HlsFileByteRange(400L, 100L),
                ),
                LocalHlsSegmentEntry(
                    "media.mp4", 6.0,
                    byteRange = HlsFileByteRange(400L, null),
                ),
            ),
            endList = true,
        )
        // Whole file (900) covers 100..500 and implicit 500..900.
        assertEquals(
            emptyList<String>(),
            validateLocalHlsPackage(master, mapOf(HLS_PACKAGE_VIDEO to video)) {
                if (it == "media.mp4") 900L else 100L
            },
        )
        // Truncated to 600: second range ends at 900, past EOF.
        assertTrue(
            validateLocalHlsPackage(master, mapOf(HLS_PACKAGE_VIDEO to video)) {
                if (it == "media.mp4") 600L else 100L
            }.any { "byte range past end of file" in it },
        )
    }

    @Test
    fun `file package sink writes atomically and validates on disk`() {
        val dir = Files.createTempDirectory("hls-pkg-test").toFile()
        try {
            val sink = FileHlsPackageSink(File(dir, "hls-pkg-abc"))
            sink.writeFile("seg-00000.ts", tsSegment(0x11))
            sink.writeFile(
                HLS_PACKAGE_VIDEO,
                buildLocalMediaPlaylist(
                    listOf(LocalHlsSegmentEntry("seg-00000.ts", 6.0)),
                    endList = true,
                ).toByteArray(Charsets.UTF_8),
            )
            sink.writeFile(
                HLS_PACKAGE_MASTER,
                buildLocalMasterPlaylist().toByteArray(Charsets.UTF_8),
            )
            assertEquals(emptyList<String>(), sink.validate())
            assertTrue(sink.totalBytes() > 376L)
            assertFalse(File(dir, "hls-pkg-abc/seg-00000.ts.part").exists())
            sink.deleteFile("seg-00000.ts")
            assertTrue(sink.validate().isNotEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
