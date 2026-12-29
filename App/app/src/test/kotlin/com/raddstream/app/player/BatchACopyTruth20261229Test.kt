package com.raddstream.app.player

import com.raddstream.app.network.models.LadderLink
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Batch A copy truth (29 Dec 2026): retarget install-or-clear,
// dead/decrypt never playable, compatible backups only,
// recipe identity matches the copy, no synthetic relabel.
class BatchACopyTruth20261229Test {

    private fun playUrlFor(handle: String) =
        "https://catalog.example/api/v1/stream?id=$handle"

    private fun option(
        streamId: String,
        protocol: String? = null,
        audio: List<String> = emptyList(),
        recipePlan: RecipePlan? = null,
    ) = QualityOption(
        band = "720p",
        title = "720p",
        streamId = streamId,
        playUrl = playUrlFor(streamId),
        sizeBytes = 700_000_000,
        backupHandles = emptyList(),
        playsHere = true,
        resumable = true,
        copies = 1,
        audioLanguages = audio,
        isProviderPage = false,
        recipePlan = recipePlan,
        protocol = protocol,
        winnerPlayable = true,
    )

    private fun tier(
        status: String? = "active",
        decrypt: String? = null,
        playable: Boolean = true,
        recipes: List<WireRecipe> = emptyList(),
        recommendedRecipeId: String? = null,
        audio: List<String> = emptyList(),
    ) = LadderTier(
        band = "720p",
        quality = "720p",
        label = "720p",
        mode = "play",
        playable = playable,
        copies = 1,
        link = LadderLink(
            streamId = "h-720",
            playUrl = playUrlFor("h-720"),
            kind = "direct",
            playable = playable,
            status = status,
            fileSizeBytes = 700_000_000,
            decrypt = decrypt,
            httpHeaders = mapOf("Referer" to "https://old.example"),
            host = "oldhost",
            recipes = recipes,
        ),
        audioLanguages = audio,
        recipes = recipes,
        recommendedRecipeId = recommendedRecipeId,
    )

    private fun optionOf(tier: LadderTier): QualityOption =
        QualityLadder.from(OptionGroup(tiers = listOf(tier))).options.single()

    @Test
    fun `isHls false and null never relabel unknown as progressive`() {
        assertNull(LadderRung("720p", "h", isHls = false).resolvedProtocol)
        assertNull(LadderRung("720p", "h", isHls = null).resolvedProtocol)
        assertEquals("hls", LadderRung("720p", "h", isHls = true).resolvedProtocol)
        val bundle = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(
                LadderRung("1080p", "h-unknown"),
                LadderRung(
                    "720p", "h-hls", isHls = true,
                    protocol = "hls",
                    mimeType = "application/vnd.apple.mpegurl",
                ),
                LadderRung(
                    "480p", "h-file", isHls = false,
                    protocol = "progressive", mimeType = "video/mp4",
                ),
                LadderRung(
                    "sd", "h-dash", isHls = false,
                    protocol = "dash", mimeType = "application/dash+xml",
                ),
            ),
            ::playUrlFor,
        )
        val rungs = bundleLadderRungs(bundle)
        assertEquals(listOf(null, true, false, false), rungs.map { it.isHls })
        assertEquals(
            listOf(null, "hls", "progressive", "dash"),
            rungs.map { it.protocol },
        )
        assertEquals(
            listOf(null, "hls", "progressive", "dash"),
            bundle.renditions.map { it.playback.protocol },
        )
    }

    @Test
    fun `retarget to rung installs new facts and clears old copy`() {
        val active = PlaybackRendition(
            rank = 1,
            releaseId = 7,
            print = PrintInfo(
                label = "Title", resolution = "1080p", codec = "hevc",
                sizeBytes = 1_500_000_000, audioCodecs = listOf("dts"),
            ),
            playback = PlaybackInfo(
                playUrl = playUrlFor("h-old"),
                streamId = "h-old",
                label = "Fast direct",
                protocol = "hls",
                container = "m3u8",
                mimeType = "application/vnd.apple.mpegurl",
                httpHeaders = mapOf("Cookie" to "old"),
                seekable = true,
                resumable = true,
                expiresAt = 123L,
                ephemeral = true,
                score = 90,
                kind = "hls",
                playabilityWire = "stream",
                drm = mapOf("system" to "widevine"),
                backupStreamIds = listOf("old-backup"),
                host = "oldhost",
            ),
            tracks = TracksInfo(
                subtitles = listOf(SubtitleTrackInfo(language = "ur")),
            ),
            coverage = Coverage(typeWire = "season_pack", season = 1),
        )
        val rung = LadderRung(
            band = "720p",
            streamId = "h-new",
            backupHandles = listOf("b-new", "h-new"),
            label = "720p label",
            sizeBytes = 700_000_000,
            headers = mapOf("Referer" to "https://new.example"),
            hostName = "newhost",
        )
        val moved = active.retargetedToRung(rung, playUrlFor("h-new"))
        assertEquals("720p", moved.print.resolution)
        assertEquals(700_000_000L, moved.print.sizeBytes)
        assertNull(moved.print.codec)
        assertTrue(moved.print.audioCodecs.isEmpty())
        assertEquals("h-new", moved.playback.streamId)
        assertNull(moved.playback.protocol)
        assertNull(moved.playback.mimeType)
        assertNull(moved.playback.container)
        assertEquals(rung.headers, moved.playback.httpHeaders)
        assertNull(moved.playback.expiresAt)
        assertFalse(moved.playback.ephemeral)
        assertNull(moved.playback.drm)
        assertNull(moved.playback.kind)
        assertNull(moved.playback.playabilityWire)
        assertNull(moved.playback.seekable)
        assertFalse(moved.playback.resumable)
        assertEquals(listOf("b-new"), moved.playback.backupStreamIds)
        assertEquals("newhost", moved.playback.host)
        assertTrue(moved.tracks.subtitles.isEmpty())
        assertTrue(moved.coverage.episodes.isEmpty())
        assertEquals(7, moved.releaseId)
    }

    @Test
    fun `backup hop clears copy facts and failed handles`() {
        val active = PlaybackRendition(
            rank = 1,
            print = PrintInfo(
                label = "Title", resolution = "720p",
                sizeBytes = 700_000_000, codec = "avc",
            ),
            playback = PlaybackInfo(
                playUrl = playUrlFor("h-old"),
                streamId = "h-old",
                protocol = "hls",
                mimeType = "application/vnd.apple.mpegurl",
                httpHeaders = mapOf("Cookie" to "old"),
                expiresAt = 123L,
                drm = mapOf("system" to "widevine"),
                backupStreamIds = listOf("b-1", "b-2", "b-3"),
                host = "oldhost",
            ),
            tracks = TracksInfo(
                subtitles = listOf(SubtitleTrackInfo(language = "ur")),
            ),
        )
        val hopped = active.retargetedToBackup(playUrlFor("b-2"), "b-2")
        assertEquals("b-2", hopped.playback.streamId)
        assertEquals("hls", hopped.playback.protocol)
        assertEquals(listOf("b-3"), hopped.playback.backupStreamIds)
        assertTrue(hopped.playback.httpHeaders.isEmpty())
        assertNull(hopped.playback.expiresAt)
        assertNull(hopped.playback.drm)
        assertNull(hopped.playback.host)
        assertEquals(0L, hopped.print.sizeBytes)
        assertNull(hopped.print.codec)
        assertTrue(hopped.tracks.subtitles.isEmpty())
    }

    @Test
    fun `dead and unsupported decrypt are never playable`() {
        val dead = optionOf(tier(status = "dead"))
        assertTrue(dead.winnerDead)
        assertFalse(dead.hasPlayableCopy)
        assertFalse(dead.hasDownloadCopy)
        assertFalse(dead.playsHere)

        val deadDecrypt = optionOf(
            tier(status = "dead", decrypt = "aes-ctr", playable = false),
        )
        assertFalse(deadDecrypt.hasPlayableCopy)

        val unsupported = optionOf(tier(decrypt = "aes-cbc"))
        assertFalse(unsupported.decryptSupported)
        assertFalse(unsupported.hasPlayableCopy)
        assertFalse(unsupported.hasDownloadCopy)

        val supported = optionOf(
            tier(decrypt = "aes-ctr", playable = false),
        )
        assertTrue(supported.decryptSupported)
        assertTrue(supported.hasPlayableCopy)
    }

    @Test
    fun `dead winner with live recipe promotes recipe copy`() {
        val moved = optionOf(
            tier(
                status = "expired",
                recipes = listOf(
                    WireRecipe(recipeId = "r-live", protocol = "progressive"),
                ),
                recommendedRecipeId = "r-live",
            ),
        )
        assertEquals("", moved.streamId)
        assertNull(moved.playUrl)
        assertTrue(moved.headers.isEmpty())
        assertFalse(moved.winnerDead)
        assertTrue(moved.hasPlayableCopy)
        assertEquals("r-live", moved.recipeId)
        assertEquals("r-live", moved.recipePlan?.recommendedRecipeId)
    }

    @Test
    fun `recipe identity must match plan and rung audio`() {
        val absent = optionOf(
            tier(
                recipes = listOf(WireRecipe(recipeId = "r-real")),
                recommendedRecipeId = "r-absent",
            ),
        )
        assertNull(absent.recipePlan?.recommendedRecipeId)
        assertNull(absent.recipeId)

        val wrongAudio = optionOf(
            tier(
                audio = listOf("Hindi"),
                recipes = listOf(
                    WireRecipe(
                        recipeId = "r-en",
                        audioLanguages = listOf("English"),
                    ),
                ),
            ),
        )
        assertNull(wrongAudio.recipePlan)
        assertTrue(wrongAudio.hasPlayableCopy)

        val disabled = optionOf(
            tier(
                status = "dead",
                recipes = listOf(
                    WireRecipe(recipeId = "r-off", enabled = false),
                ),
            ),
        )
        assertFalse(disabled.hasPlayableCopy)
    }

    @Test
    fun `incompatible twin is neither backup nor recipe donor`() {
        val primary = option(
            "h-hls", protocol = "hls", audio = listOf("Hindi"),
        )
        val dashTwin = option(
            "h-dash", protocol = "dash", audio = listOf("Hindi"),
            recipePlan = RecipePlan(
                recipes = listOf(WireRecipe(recipeId = "r-dash")),
            ),
        )
        val deduped = QualityLadder.dedupeBands(
            listOf(primary, dashTwin),
        ).single()
        assertEquals("h-hls", deduped.streamId)
        assertTrue(deduped.backupHandles.isEmpty())
        assertNull(deduped.recipePlan)

        val wrongAudioTwin = option(
            "h-en", protocol = "hls", audio = listOf("English"),
        )
        val dedupedAudio = QualityLadder.dedupeBands(
            listOf(primary, wrongAudioTwin),
        ).single()
        assertTrue(dedupedAudio.backupHandles.isEmpty())

        val compatibleTwin = option(
            "h-hls-2", protocol = "hls", audio = listOf("Hindi"),
        )
        val merged = QualityLadder.dedupeBands(
            listOf(primary, compatibleTwin),
        ).single()
        assertEquals(listOf("h-hls-2"), merged.backupHandles)

        assertTrue(
            backupShapeCompatible(null, "dash", emptyList(), listOf("Hindi")),
        )
        assertFalse(
            backupShapeCompatible("hls", "dash", emptyList(), emptyList()),
        )
    }
}
