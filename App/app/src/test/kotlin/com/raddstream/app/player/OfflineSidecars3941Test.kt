package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3941 flaw 1: downloaded separate audio/subtitle sidecars are
 * classified (kind + language) from the names the HLS downloader
 * wrote, staged under the local URI, and subtitle sidecars become
 * native player externals — so offline play is not silent / CC-less.
 */
class OfflineSidecars3941Test {

    @Test
    fun `audio and subtitle sidecars classify with language`() {
        val sidecars = classifyOfflineSidecars(
            fileNames = listOf(
                "Colombiana.audio.hi.m4a",
                "Colombiana.en.vtt",
                "Colombiana.subtitles.vtt",
            ),
            uris = listOf(
                "file:///data/Colombiana.audio.hi.m4a",
                "file:///data/Colombiana.en.vtt",
                "file:///data/Colombiana.subtitles.vtt",
            ),
        )
        assertEquals(3, sidecars.size)
        assertEquals(OfflineSidecarKind.AUDIO, sidecars[0].kind)
        assertEquals("hin", sidecars[0].language)
        assertEquals("Hindi", sidecars[0].label)
        assertEquals(OfflineSidecarKind.SUBTITLE, sidecars[1].kind)
        assertEquals("eng", sidecars[1].language)
        assertEquals(OfflineSidecarKind.SUBTITLE, sidecars[2].kind)
        assertNull(sidecars[2].language)
    }

    @Test
    fun `audio marker wins over container extension`() {
        // Audio segments can land as .ts — extension alone looks video.
        val sidecar = classifyOfflineSidecar(
            "Movie.2024.audio.ur.ts", "file:///data/Movie.2024.audio.ur.ts",
        )
        assertEquals(OfflineSidecarKind.AUDIO, sidecar?.kind)
        assertEquals("urd", sidecar?.language)
    }

    @Test
    fun `unknown files dropped and title words are not languages`() {
        val sidecars = classifyOfflineSidecars(
            fileNames = listOf("Movie.poster.jpg", "Movie.Part2.vtt", "Movie.audio.m4a"),
            uris = listOf("file:///a.jpg", "file:///b.vtt", "file:///c.m4a"),
        )
        assertEquals(2, sidecars.size)
        assertEquals(OfflineSidecarKind.SUBTITLE, sidecars[0].kind)
        assertNull(sidecars[0].language)
        assertEquals(OfflineSidecarKind.AUDIO, sidecars[1].kind)
        assertNull(sidecars[1].language)
    }

    @Test
    fun `subtitle sidecars become native externals`() {
        val externals = offlineSubtitleExternals(
            classifyOfflineSidecars(
                listOf("Movie.audio.hi.m4a", "Movie.en.srt"),
                listOf("file:///a.m4a", "file:///b.srt"),
            ),
        )
        assertEquals(1, externals.size)
        assertEquals("file:///b.srt", externals[0].url)
        assertEquals("eng", externals[0].language)
        assertFalse(externals[0].customRendered)
    }

    @Test
    fun `unpaired uris past the last stored name are dropped, never guessed`() {
        // A dropped subtitle once left its published URI in the
        // ledger after the kept names: pairing by index only, the
        // extra URI must not become a track of this copy.
        val sidecars = classifyOfflineSidecars(
            fileNames = listOf("Movie.audio.hi.m4a", "Movie.en.vtt"),
            uris = listOf(
                "file:///data/Movie.audio.hi.m4a",
                "file:///data/Movie.en.vtt",
                "file:///data/Movie.hi.vtt",
            ),
        )
        assertEquals(
            listOf("Movie.audio.hi.m4a", "Movie.en.vtt"),
            sidecars.map { it.fileName },
        )
        // Legacy rows with no names at all still classify by URI.
        assertEquals(
            1,
            classifyOfflineSidecars(
                emptyList(), listOf("file:///data/Movie.en.vtt"),
            ).size,
        )
    }

    @Test
    fun `selected languages sort first within their kind for offline play`() {
        val sidecars = classifyOfflineSidecars(
            fileNames = listOf(
                "Movie.audio.en.m4a",
                "Movie.audio.hi.m4a",
                "Movie.en.vtt",
                "Movie.hi.vtt",
            ),
            uris = listOf(
                "file:///a-en.m4a", "file:///a-hi.m4a",
                "file:///s-en.vtt", "file:///s-hi.vtt",
            ),
        )
        val ordered = orderOfflineSidecarsForSelection(sidecars, "hi", "hin")
        assertEquals("hin", ordered.first { it.kind == OfflineSidecarKind.AUDIO }.language)
        assertEquals("hin", ordered.first { it.kind == OfflineSidecarKind.SUBTITLE }.language)
        // No selection keeps the stored order.
        assertEquals(sidecars, orderOfflineSidecarsForSelection(sidecars, null, null))
    }

    @Test
    fun `staging is keyed by local uri and survives re-reads`() {
        val store = PlayerSessionStore()
        val sidecars = classifyOfflineSidecars(
            listOf("Movie.audio.hi.m4a"), listOf("file:///a.m4a"),
        )
        store.stageOfflineSidecars("content://media/1", sidecars)
        assertEquals(sidecars, store.peekOfflineSidecars("content://media/1"))
        assertEquals(sidecars, store.peekOfflineSidecars("content://media/1"))
        assertTrue(store.peekOfflineSidecars("content://media/2").isEmpty())
        assertTrue(store.peekOfflineSidecars(null).isEmpty())
        // Re-staging empty clears: a re-download without sidecars
        // must not inherit the old copy's audio.
        store.stageOfflineSidecars("content://media/1", emptyList())
        assertTrue(store.peekOfflineSidecars("content://media/1").isEmpty())
    }
}
