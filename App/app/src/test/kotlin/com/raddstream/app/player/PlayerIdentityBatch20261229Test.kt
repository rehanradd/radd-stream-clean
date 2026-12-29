package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.MintedRecipe
import com.raddstream.app.viewmodel.EpisodeLookupKind
import com.raddstream.app.viewmodel.episodeProbeMayContinue
import com.raddstream.app.viewmodel.mintedPlaybackInfo
import com.raddstream.app.viewmodel.subtitleLoadIsCurrent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Player identity batch (29 Dec 2026): one copy, one truth
// across mint, subtitle fetch, episode probe and ENDED.
// Synthetic fixtures only.
class PlayerIdentityBatch20261229Test {

    private fun previousCopy() = PlaybackInfo(
        playUrl = "https://old.example/movie.mkv",
        streamId = "handle-1",
        label = "Fast direct",
        requiresHttps = true,
        protocol = "progressive",
        container = "mkv",
        mimeType = "video/x-matroska",
        httpHeaders = mapOf("Referer" to "https://old.example/"),
        seekable = true,
        acceptsRanges = true,
        resumable = true,
        corsOpen = true,
        expiresAt = 1_000L,
        ephemeral = false,
        score = 90,
        kind = "direct",
        playabilityWire = "stream",
        drm = mapOf("scheme" to "widevine"),
        backupStreamIds = listOf("backup-a", "backup-b"),
        host = "oldhost",
    )

    private fun minted(
        rangeSupported: Boolean?,
        mintTtlSeconds: Long? = 3_600L,
    ) = MintedRecipe(
        recipe = WireRecipe(
            recipeId = "r2",
            host = "newhost",
            protocol = "hls",
            container = "m3u8",
            mintTtlSeconds = mintTtlSeconds,
        ),
        fileUrl = "https://new.example/master.m3u8",
        headers = mapOf("Referer" to "https://new.example/"),
        mintedAtMs = 1_700_000_000_000L,
        band = "720p",
        rangeSupported = rangeSupported,
    )

    @Test
    fun `minted copy inherits no expiry container seekable drm or backups`() {
        val fresh = mintedPlaybackInfo(previousCopy(), minted(rangeSupported = false), "hls")
        // Staging identity and viewer label survive; nothing else does.
        assertEquals("handle-1", fresh.streamId)
        assertEquals("Fast direct", fresh.label)
        assertEquals("https://new.example/master.m3u8", fresh.playUrl)
        assertEquals("newhost", fresh.host)
        assertEquals(mapOf("Referer" to "https://new.example/"), fresh.httpHeaders)
        assertEquals("hls", fresh.protocol)
        assertEquals("m3u8", fresh.container)
        // Probe said no Range: old seekable claim must not ride along.
        assertEquals(false, fresh.seekable)
        assertEquals(false, fresh.acceptsRanges)
        assertFalse(fresh.resumable)
        assertFalse(fresh.corsOpen)
        assertFalse(fresh.requiresHttps)
        // Expiry is this mint's own TTL, not the old copy's epoch.
        assertEquals(1_700_000_000L + 3_600L, fresh.expiresAt)
        assertTrue(fresh.ephemeral)
        assertEquals(0, fresh.score)
        assertNull(fresh.kind)
        assertNull(fresh.playabilityWire)
        assertNull(fresh.drm)
        assertTrue(fresh.backupStreamIds.isEmpty())
    }

    @Test
    fun `minted seekable follows the probe and unknown stays unknown`() {
        val ranged = mintedPlaybackInfo(previousCopy(), minted(rangeSupported = true), "hls")
        assertEquals(true, ranged.seekable)
        assertEquals(true, ranged.acceptsRanges)
        assertTrue(ranged.resumable)
        val unknown = mintedPlaybackInfo(
            previousCopy(), minted(rangeSupported = null, mintTtlSeconds = null), "hls",
        )
        assertNull(unknown.seekable)
        assertNull(unknown.acceptsRanges)
        assertFalse(unknown.resumable)
        // No TTL named: bounded default stamp, never null
        // (null reads as durable forever for a minted URL).
        assertEquals(1_700_000_000L + 300L, unknown.expiresAt)
        assertTrue(unknown.ephemeral)
    }

    @Test
    fun `subtitle fetch lands only for its generation and bundle`() {
        assertTrue(subtitleLoadIsCurrent(3L, 3L, "ep:work:1:1:5", "ep:work:1:1:5"))
        // A newer subtitle act retired it.
        assertFalse(subtitleLoadIsCurrent(3L, 4L, "ep:work:1:1:5", "ep:work:1:1:5"))
        // The next episode is installed now.
        assertFalse(subtitleLoadIsCurrent(3L, 3L, "ep:work:1:1:5", "ep:work:1:1:6"))
        // Generation 0 was never issued.
        assertFalse(subtitleLoadIsCurrent(0L, 0L, "ep:work:1:1:5", "ep:work:1:1:5"))
    }

    @Test
    fun `episode probe continues past missing only`() {
        assertTrue(episodeProbeMayContinue(EpisodeLookupKind.MISSING))
        assertFalse(episodeProbeMayContinue(EpisodeLookupKind.TRANSIENT))
        assertFalse(episodeProbeMayContinue(EpisodeLookupKind.FOUND))
    }

    private fun playerSource(): String = File(
        "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
    ).readText()

    private fun slice(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing marker: $start", from >= 0)
        val to = source.indexOf(end, from + start.length)
        assertTrue("missing end marker: $end", to > from)
        return source.substring(from, to)
    }

    @Test
    fun `sawReady resets per host attempt load and retry`() {
        val source = playerSource()
        val hostAttempt = slice(source, "private fun beginHostAttempt()", "private fun handleRecipeRemint")
        assertTrue(hostAttempt.contains("sawReadyThisLoad = false"))
        val loadNow = slice(source, "private fun loadNow(", "fun resolveResume")
        assertTrue(loadNow.contains("sawReadyThisLoad = false"))
        val retry = slice(source, "fun retryCurrentCandidates", "private suspend fun refreshMovieRecipes")
        // Local retry plus the three fallback reloads.
        assertEquals(4, retry.split("sawReadyThisLoad = false").size - 1)
    }

    @Test
    fun `subtitle async paths capture and check identity`() {
        val source = playerSource()
        val auto = slice(source, "private fun applyBundleCustomSubtitle()", "fun selectBundleSubtitle")
        assertTrue(auto.contains("if (manualSubtitleLoadGeneration != null) return"))
        assertTrue(auto.contains("subtitleLoadStillCurrent(loadGeneration, bundleKey)"))
        val manual = slice(source, "fun selectBundleSubtitle", "fun cycleAudioTrack")
        // Bundle key captured at the tap, before the launch.
        assertTrue(
            manual.indexOf("val bundleKey = bingeBundleKey") <
                manual.indexOf("viewModelScope.launch"),
        )
        assertTrue(manual.contains("manualBundleSubtitleFor = bundleKey"))
        assertFalse(manual.contains("manualBundleSubtitleFor = bingeBundleKey"))
        val external = slice(source, "fun addExternalSubtitle", "fun removeCustomSubtitle")
        assertTrue(external.contains("val pickedTitle = _ui.value.pendingTitle.orEmpty()"))
        assertTrue(external.contains("loadGeneration != subtitleLoadGeneration"))
        val nativePick = slice(source, "fun selectSubtitleTrack", "private var manualAudioLanguage")
        assertTrue(nativePick.contains("invalidateSubtitleLoads()"))
    }

    @Test
    fun `episode lookup separates missing from transient`() {
        val source = playerSource()
        val probe = slice(source, "private suspend fun lookupNextEpisode", "private suspend fun lookupEpisodeExact")
        assertTrue(probe.contains("if (!episodeProbeMayContinue(lookup.kind())) return null"))
        val exact = slice(source, "private suspend fun lookupEpisodeExact", "private suspend fun lookupEpisodeByGuideUnit")
        assertTrue(exact.contains("return EpisodeLookup.Transient"))
        assertTrue(exact.contains("return EpisodeLookup.Missing"))
        val guide = slice(source, "private suspend fun lookupEpisodeByGuideUnit", "private fun nextEpisodeIsInThisFile")
        assertTrue(guide.contains("?: return EpisodeLookup.Missing"))
        assertTrue(guide.contains("?: return EpisodeLookup.Transient"))
    }
}
