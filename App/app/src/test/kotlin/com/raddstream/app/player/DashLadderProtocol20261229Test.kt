package com.raddstream.app.player

import com.raddstream.app.network.models.LadderLink
import com.raddstream.app.network.models.LadderTier
import com.raddstream.app.network.models.OptionGroup
import com.raddstream.app.network.models.PlayProtocol
import com.raddstream.app.network.models.WirePlayCandidate
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DASH ladder truth (29 Dec 2026): protocol=dash + its MIME
 * survive ladder → rung → bundle, never collapsed to HLS or
 * progressive on the way. Play stays possible; the download
 * doors read the same preserved shape and refuse (no saver).
 */
class DashLadderProtocol20261229Test {

    private fun tier(
        protocol: String? = null,
        tierMime: String? = null,
        linkMime: String? = null,
        linkKind: String? = "direct",
        linkProtocol: String? = null,
        container: String? = null,
        recipes: List<WireRecipe> = emptyList(),
    ) = LadderTier(
        band = "720p",
        quality = "720p",
        label = "720p",
        mode = "play",
        playable = true,
        copies = 1,
        link = LadderLink(
            streamId = "h-dash",
            playUrl = "https://catalog.example/api/v1/stream?id=h-dash",
            kind = linkKind,
            playable = true,
            status = "active",
            fileSizeBytes = 700_000_000,
            mimeType = linkMime,
            protocol = linkProtocol,
        ),
        protocol = protocol,
        container = container,
        recipes = recipes,
        mimeType = tierMime,
    )

    private fun optionOf(tier: LadderTier): QualityOption =
        QualityLadder.from(OptionGroup(tiers = listOf(tier))).options.single()

    @Test
    fun `dash protocol word preserves dash and canonical mime`() {
        val option = optionOf(tier(protocol = "dash"))
        assertEquals("dash", option.protocol)
        assertEquals("application/dash+xml", option.mimeType)
        assertEquals("DASH", option.streamCategory?.container)
        assertTrue(option.hasPlayableCopy)
    }

    @Test
    fun `dash proven only by mime outranks progressive word`() {
        val option = optionOf(
            tier(protocol = "progressive", linkMime = "application/dash+xml"),
        )
        assertEquals("dash", option.protocol)
        assertEquals("application/dash+xml", option.mimeType)
        assertEquals("DASH", option.streamCategory?.container)
    }

    @Test
    fun `dash proven by tier mime link protocol kind and container`() {
        assertEquals(
            "dash",
            optionOf(tier(tierMime = "application/dash+xml; charset=utf-8")).protocol,
        )
        assertEquals("dash", optionOf(tier(linkProtocol = "mpd")).protocol)
        assertEquals("dash", optionOf(tier(linkKind = "dash_manifest")).protocol)
        assertEquals("dash", optionOf(tier(container = "mpd")).protocol)
        // Served agreeing MIME is preserved verbatim.
        assertEquals(
            "application/mpd",
            optionOf(tier(protocol = "dash", linkMime = "application/mpd")).mimeType,
        )
        // Contradicting file MIME never rides beside dash.
        assertEquals(
            "application/dash+xml",
            optionOf(tier(protocol = "dash", linkMime = "video/mp4")).mimeType,
        )
    }

    @Test
    fun `hls and progressive and unknown keep their own truth`() {
        val hls = optionOf(tier(protocol = "manifest"))
        assertEquals("hls", hls.protocol)
        assertEquals("application/vnd.apple.mpegurl", hls.mimeType)
        assertEquals("M3U8", hls.streamCategory?.container)

        val file = optionOf(tier(protocol = "progressive", linkMime = "video/x-matroska"))
        assertEquals("progressive", file.protocol)
        assertEquals("video/x-matroska", file.mimeType)

        val unknown = optionOf(tier())
        assertNull(unknown.protocol)
        assertNull(unknown.mimeType)
        // Kind vocabulary alone is not shape proof.
        assertNull(ladderProtocolFor(null, null, kind = "direct"))
        assertNull(ladderProtocolFor("direct", null))
        assertNull(ladderProtocolFor(null, null, kind = "resolve"))
    }

    @Test
    fun `recipe plan protocol is the resolved dash verdict`() {
        val option = optionOf(
            tier(
                linkMime = "application/dash+xml",
                recipes = listOf(
                    WireRecipe(recipeId = "r1", protocol = "dash"),
                ),
            ),
        )
        assertEquals("dash", option.protocol)
        assertEquals("dash", option.recipePlan?.protocol)
    }

    @Test
    fun `ladder protocol precedence is one verdict`() {
        assertEquals("dash", ladderProtocolFor("dash", "application/vnd.apple.mpegurl"))
        assertEquals("hls", ladderProtocolFor("hls", "application/dash+xml"))
        assertEquals("dash", ladderProtocolFor("progressive", "application/dash+xml"))
        assertEquals("dash", ladderProtocolFor(null, null, kind = "dash"))
        assertEquals(
            "dash",
            ladderProtocolFor(null, null, playUrl = "https://x.example/manifest.mpd?tok=1"),
        )
        // Query tokens never prove a manifest.
        assertNull(
            ladderProtocolFor(null, null, playUrl = "https://x.example/movie.mp4?f=a.mpd"),
        )
        assertEquals("application/dash+xml", ladderMimeFor("dash", null))
        assertEquals("video/mp4", ladderMimeFor("progressive", "video/mp4"))
        assertNull(ladderMimeFor(null, null))
    }

    @Test
    fun `auto ladder bundle keeps dash rung dash with mime`() {
        val rung = LadderRung(
            band = "720p",
            streamId = "h-dash",
            isHls = false,
            protocol = "dash",
            mimeType = "application/dash+xml",
        )
        val bundle = PlaybackBundle.forAutoLadder("Title", listOf(rung)) { handle ->
            "https://catalog.example/api/v1/stream?id=$handle"
        }
        val playback = bundle.renditions.single().playback
        assertEquals("dash", playback.protocol)
        assertEquals("application/dash+xml", playback.mimeType)
        assertTrue(playback.isDash())
        assertFalse(playback.isHls())
        assertEquals("dash", playback.resolvedProtocol())
        assertEquals("application/dash+xml", playback.resolvedMimeType())
    }

    @Test
    fun `bundle rungs and single handle bundle preserve dash`() {
        val bundle = PlaybackBundle(
            renditions = listOf(
                PlaybackRendition(
                    rank = 1,
                    print = PrintInfo(label = "Title", resolution = "720p"),
                    playback = PlaybackInfo(
                        playUrl = "https://catalog.example/api/v1/stream?id=h-dash",
                        streamId = "h-dash",
                        // Proven only by MIME: raw protocol absent.
                        mimeType = "application/dash+xml",
                    ),
                ),
            ),
        )
        val rung = bundleLadderRungs(bundle).single()
        assertEquals("dash", rung.protocol)
        assertEquals("application/dash+xml", rung.mimeType)
        assertEquals(false, rung.isHls)
        assertEquals("dash", rung.resolvedProtocol)
        assertEquals("application/dash+xml", rung.resolvedMimeType)

        val single = PlaybackBundle.forStreamHandle(
            streamId = "h-dash",
            playUrl = "https://catalog.example/api/v1/stream?id=h-dash",
            title = "Title",
            protocol = "dash",
        )
        val playback = single.renditions.single().playback
        assertEquals("dash", playback.protocol)
        assertEquals("application/dash+xml", playback.mimeType)
        assertTrue(playback.isDash())
    }

    @Test
    fun `kind-only dash playback resolves dash`() {
        val playback = PlaybackInfo(
            playUrl = "https://catalog.example/api/v1/stream?id=h-dash",
            streamId = "h-dash",
            kind = "dash_manifest",
        )
        assertTrue(playback.isDash())
        assertEquals("dash", playback.resolvedProtocol())
        assertEquals("application/dash+xml", playback.resolvedMimeType())
    }

    @Test
    fun `mpd direct url is dash never progressive`() {
        assertEquals(
            "dash",
            directVideoProtocol("https://cdn.example/manifest.mpd?tok=1", null),
        )
        assertEquals(
            "application/dash+xml",
            directVideoMime("https://cdn.example/manifest.mpd?tok=1"),
        )
        assertEquals(
            "progressive",
            directVideoProtocol("https://cdn.example/movie.mp4?f=a.mpd", null),
        )
    }

    @Test
    fun `wire candidate proven dash only by mime or kind stays dash`() {
        val byMime = WirePlayCandidate(
            streamId = "h-dash",
            contentType = "application/dash+xml",
        ).toDomain("https://catalog.example", "720p")
        assertEquals(PlayProtocol.DASH, byMime.protocol)
        assertEquals("application/dash+xml", byMime.mimeType)
        val byKind = WirePlayCandidate(
            streamId = "h-dash",
            protocol = "progressive",
            kind = "dash_manifest",
        ).toDomain("https://catalog.example", "720p")
        assertEquals(PlayProtocol.DASH, byKind.protocol)
        assertEquals("application/dash+xml", byKind.mimeType)
    }
}
