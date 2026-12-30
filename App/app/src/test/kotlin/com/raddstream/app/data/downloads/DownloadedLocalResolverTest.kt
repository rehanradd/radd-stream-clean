package com.raddstream.app.data.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadedLocalResolverTest {

    private fun row(
        id: String = "1",
        title: String = "Show",
        label: String = "720p",
        handle: String = "",
        uri: String? = "content://downloads/$id",
        band: String? = "720p",
        scope: DownloadScope = DownloadScope(season = 1, episode = 1, postId = 42),
        audio: List<String> = listOf("Hindi"),
        state: DeviceDownloadState = DeviceDownloadState.READY,
    ) = DeviceDownload(
        id = id, title = title, printLabel = label, state = state,
        bytesDownloaded = 100, bytesTotal = 100, localUri = uri,
        handle = handle, mimeType = "video/mp4", fileName = "$id.mp4",
        band = band, scope = scope,
        metadata = DownloadMetadataSnapshot(audioLanguages = audio, qualityBand = band),
    )

    private fun query(
        season: Int? = 1, episode: Int? = 1, postId: Int = 42,
        band: String? = null, audio: String? = null,
        handles: List<String> = emptyList(), title: String? = "Show",
    ) = DownloadedLocalQuery(
        postId = postId, title = title, season = season, episode = episode,
        band = band, audio = audio, handles = handles,
    )

    @Test
    fun exactScopeMatches() {
        assertEquals("1", DownloadedLocalResolver.resolve(listOf(row()), query())?.id)
    }

    @Test
    fun e1NeverMatchesE10() {
        val e10 = row(scope = DownloadScope(season = 1, episode = 10, postId = 42))
        assertNull(DownloadedLocalResolver.resolve(listOf(e10), query(episode = 1)))
        val labelOnly = row(
            label = "S1 E10 720p",
            scope = DownloadScope(),
        )
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(labelOnly), query(episode = 1, postId = 0),
            ),
        )
        assertEquals(
            "1",
            DownloadedLocalResolver.resolve(
                listOf(labelOnly), query(episode = 10, postId = 0),
            )?.id,
        )
    }

    @Test
    fun wrongWorkNeverMatches() {
        val other = row(scope = DownloadScope(season = 1, episode = 1, postId = 99))
        assertNull(DownloadedLocalResolver.resolve(listOf(other), query()))
    }

    @Test
    fun titleOnlySingleCandidateOnly() {
        val unknown = row(scope = DownloadScope(season = 1, episode = 1))
        assertEquals(
            "1",
            DownloadedLocalResolver.resolve(listOf(unknown), query(postId = 0))?.id,
        )
        val second = unknown.copy(id = "2", localUri = "content://downloads/2")
        assertNull(
            DownloadedLocalResolver.resolve(listOf(unknown, second), query(postId = 0)),
        )
    }

    @Test
    fun knownIdentityTwoCopiesAutoPicksHighestBandBandNarrows() {
        val a = row(id = "a", band = "720p")
        val b = row(id = "b", band = "1080p", uri = "content://downloads/b")
        // Auto (no band): both copies are the same proven work/
        // episode, so Play resolves offline to the highest band
        // instead of going online and failing — either row order.
        assertEquals(
            "b",
            DownloadedLocalResolver.resolve(listOf(a, b), query())?.id,
        )
        assertEquals(
            "b",
            DownloadedLocalResolver.resolve(listOf(b, a), query())?.id,
        )
        assertEquals(
            "b",
            DownloadedLocalResolver.resolve(
                listOf(a, b), query(band = "auto"),
            )?.id,
        )
        // An explicit band still narrows to that copy.
        assertEquals(
            "b",
            DownloadedLocalResolver.resolve(listOf(a, b), query(band = "1080p"))?.id,
        )
        assertEquals(
            "a",
            DownloadedLocalResolver.resolve(listOf(a, b), query(band = "720p"))?.id,
        )
    }

    @Test
    fun knownIdentityAudioAmbiguityPicksDeterministically() {
        // Same band, different audio, no audio asked: the copy
        // carrying more languages wins, either row order; equal
        // copies fall to the smallest URI, never list position.
        val hindi = row(id = "h", audio = listOf("Hindi"))
        val dual = row(
            id = "d", uri = "content://downloads/d",
            audio = listOf("Hindi", "English"),
        )
        assertEquals(
            "d",
            DownloadedLocalResolver.resolve(listOf(hindi, dual), query())?.id,
        )
        assertEquals(
            "d",
            DownloadedLocalResolver.resolve(listOf(dual, hindi), query())?.id,
        )
        // Asked audio beats an unknown-audio row of the same band.
        val unknown = row(id = "u", uri = "content://downloads/aaa", audio = emptyList())
        assertEquals(
            "h",
            DownloadedLocalResolver.resolve(
                listOf(unknown, hindi), query(audio = "Hindi"),
            )?.id,
        )
        val twin = row(id = "t", uri = "content://downloads/zzz")
        assertEquals(
            "h",
            DownloadedLocalResolver.resolve(listOf(twin, hindi), query())?.id,
        )
        assertEquals(
            "h",
            DownloadedLocalResolver.resolve(listOf(hindi, twin), query())?.id,
        )
    }

    @Test
    fun handleAmbiguityKnownIdentityPicksTitleOnlyMisses() {
        // Detail passes every print handle: two downloaded copies
        // both handle-match. Known identity picks the highest
        // band; without work identity the same pair stays a miss.
        val a = row(id = "a", band = "720p", handle = "h1")
        val b = row(
            id = "b", band = "1080p",
            uri = "content://downloads/b", handle = "h2",
        )
        assertEquals(
            "b",
            DownloadedLocalResolver.resolve(
                listOf(a, b), query(handles = listOf("h1", "h2")),
            )?.id,
        )
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(a, b),
                query(postId = 0, handles = listOf("h1", "h2")),
            ),
        )
    }

    @Test
    fun audioMismatchRejected() {
        assertNull(
            DownloadedLocalResolver.resolve(listOf(row()), query(audio = "English")),
        )
        assertEquals(
            "1",
            DownloadedLocalResolver.resolve(listOf(row()), query(audio = "hindi"))?.id,
        )
    }

    @Test
    fun handleNarrowsButScopeMismatchRejects() {
        val a = row(id = "a", handle = "h1")
        val b = row(id = "b", handle = "h2", uri = "content://downloads/b")
        assertEquals(
            "b",
            DownloadedLocalResolver.resolve(
                listOf(a, b), query(handles = listOf("h2")),
            )?.id,
        )
        val wrongEp = row(
            handle = "h1",
            scope = DownloadScope(season = 1, episode = 2, postId = 42),
        )
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(wrongEp), query(handles = listOf("h1")),
            ),
        )
    }

    @Test
    fun movieQueryRejectsEpisodeRowNextExact() {
        val ep = row()
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(ep), query(season = null, episode = null),
            ),
        )
        // Next-episode consult: exact S1E2 ready wins, S1E1 does not.
        val e2 = row(
            id = "e2", uri = "content://downloads/e2",
            scope = DownloadScope(season = 1, episode = 2, postId = 42),
        )
        assertEquals(
            "e2",
            DownloadedLocalResolver.resolve(listOf(ep, e2), query(episode = 2))?.id,
        )
    }

    @Test
    fun nonReadyNeverMatches() {
        assertNull(
            DownloadedLocalResolver.resolve(
                listOf(row(state = DeviceDownloadState.DOWNLOADING)), query(),
            ),
        )
    }

    @Test
    fun localPolicyNoWaveNoWatchdog() {
        assertFalse(DownloadedLocalPolicy.autoWaveAllowed(true))
        assertFalse(DownloadedLocalPolicy.watchdogEligible(true))
        assertTrue(DownloadedLocalPolicy.autoWaveAllowed(false))
        assertTrue(DownloadedLocalPolicy.watchdogEligible(false))
    }
}
