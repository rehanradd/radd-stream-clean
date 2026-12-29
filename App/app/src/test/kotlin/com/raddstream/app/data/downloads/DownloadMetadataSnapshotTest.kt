package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadMetadataSnapshotTest {
    @Test
    fun sanitizeCapsAndCodecRoundTrip() {
        val snap = DownloadMetadataSnapshot(
            year = 2026, runtimeMinutes = 130, genre = "Action",
            audioLanguages = listOf("Hindi", "English", "Hindi"),
            castNames = listOf("A", "B", "C", "D"),
            synopsis = "x".repeat(300), qualityBand = "1080p",
        ).sanitized()!!
        assertEquals(listOf("Hindi", "English"), snap.audioLanguages)
        assertEquals(3, snap.castNames.size)
        assertEquals(240, snap.synopsis!!.length)
        assertEquals("1080p", snap.qualityBand)
        assertEquals("2026 · Action · 2h 10m", snap.metaLine())
        assertEquals(snap, DownloadMetadataSnapshotCodec.decode(
            DownloadMetadataSnapshotCodec.encode(snap)))
    }

    @Test
    fun corruptJsonAndEmptyDecodeNull() {
        assertNull(DownloadMetadataSnapshotCodec.decode("{bad"))
        assertNull(DownloadMetadataSnapshotCodec.decode(null))
        assertNull(DownloadMetadataSnapshot().sanitized())
    }

    @Test
    fun languageLineActualTracksOnly() {
        assertEquals(
            "Audio: Hindi",
            DownloadMetadataSnapshot(audioLanguages = listOf("Hindi")).languageLine(),
        )
        assertEquals(
            "Subtitles: English",
            DownloadMetadataSnapshot(subtitleLanguages = listOf("English")).languageLine(),
        )
        assertEquals(
            "Audio: Hindi \u00b7 Subtitles: English",
            DownloadMetadataSnapshot(
                audioLanguages = listOf("Hindi"),
                subtitleLanguages = listOf("English"),
            ).languageLine(),
        )
        assertNull(DownloadMetadataSnapshot().languageLine())
        // F4 truth: original language is work truth, not this copy's
        // audio — it must never paint as "Audio:".
        assertNull(
            DownloadMetadataSnapshot(originalLanguage = "Korean").languageLine(),
        )
    }

    @Test
    fun metaLineCanExcludeYear() {
        val snap = DownloadMetadataSnapshot(year = 2026, genre = "Action")
        assertEquals("2026 \u00b7 Action", snap.metaLine())
        assertEquals("Action", snap.metaLine(includeYear = false))
        assertNull(DownloadMetadataSnapshot(year = 2026).metaLine(includeYear = false))
    }

    @Test
    fun workOnlyClearsCopyTracksAndBand() {
        val work = DownloadMetadataSnapshot(
            year = 2026, genre = "Drama", originalLanguage = "Korean",
            audioLanguages = listOf("Hindi"),
            subtitleLanguages = listOf("Urdu"),
            qualityBand = "720p",
        ).workOnly()!!
        assertEquals(2026, work.year)
        assertEquals("Drama", work.genre)
        assertEquals("Korean", work.originalLanguage)
        assertEquals(emptyList<String>(), work.audioLanguages)
        assertEquals(emptyList<String>(), work.subtitleLanguages)
        assertNull(work.qualityBand)
        // Tracks-only snapshot has no work truth left.
        assertNull(
            DownloadMetadataSnapshot(
                audioLanguages = listOf("Hindi"), qualityBand = "720p",
            ).workOnly(),
        )
    }

    @Test
    fun backfillNeverBorrowsAudio() {
        val base = DownloadMetadataSnapshot(year = 2024, audioLanguages = listOf("Urdu"))
        val merged = base.backfilledWith(
            DownloadMetadataSnapshot(genre = "Drama", audioLanguages = listOf("Hindi")))
        assertEquals(listOf("Urdu"), merged!!.audioLanguages)
        assertEquals("Drama", merged.genre)
        assertEquals(2024, merged.year)
    }
}
