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
            synopsis = "x".repeat(300),
        ).sanitized()!!
        assertEquals(listOf("Hindi", "English"), snap.audioLanguages)
        assertEquals(3, snap.castNames.size)
        assertEquals(240, snap.synopsis!!.length)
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
    fun backfillNeverBorrowsAudio() {
        val base = DownloadMetadataSnapshot(year = 2024, audioLanguages = listOf("Urdu"))
        val merged = base.backfilledWith(
            DownloadMetadataSnapshot(genre = "Drama", audioLanguages = listOf("Hindi")))
        assertEquals(listOf("Urdu"), merged!!.audioLanguages)
        assertEquals("Drama", merged.genre)
        assertEquals(2024, merged.year)
    }
}
