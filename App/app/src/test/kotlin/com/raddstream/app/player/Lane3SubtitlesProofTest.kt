package com.raddstream.app.player

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireTrack
import com.raddstream.app.player.subtitle.SubtitleFormat
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Lane3 subtitles proof (23 Dec): recipe-copy external subtitles
 * reach the player, format spellings route to the right renderer,
 * and a forced track never stands in for the full subtitle.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class Lane3SubtitlesProofTest {

    @Test
    fun recipeExternalSubtitlesAreStagedAndEmbeddedAreNot() {
        val recipe = WireRecipe(
            subtitleTracks = listOf(
                WireTrack(
                    language = "en", externalUrl = "https://x/en.srt",
                    externalFormat = "srt", default = true,
                ),
                // Embedded: Media3 reports it from the file; no URL
                // means nothing to stage/fetch.
                WireTrack(language = "hi", codec = "subrip"),
                // Language proof from a resolving label only.
                WireTrack(label = "Urdu", externalUrl = "https://x/ur.vtt", codec = "webvtt"),
                // Junk label is not a language guess.
                WireTrack(label = "Subtitles", externalUrl = "https://x/und.ass", externalFormat = "ass"),
            ),
            qualityOptions = listOf(
                WireQualityOption(
                    band = "720p",
                    subtitleTracks = listOf(
                        // Same copy, same file per band: one subtitle.
                        WireTrack(language = "eng", externalUrl = "https://x/en.srt", externalFormat = "srt"),
                        WireTrack(
                            language = "en", externalUrl = "https://x/en-forced.srt",
                            externalFormat = "srt", forced = true,
                        ),
                    ),
                ),
            ),
        )
        val tracks = recipeSubtitleTracks(recipe)
        assertEquals(
            listOf("https://x/en.srt", "https://x/ur.vtt", "https://x/und.ass", "https://x/en-forced.srt"),
            tracks.map { it.url },
        )
        assertEquals("en", tracks[0].language)
        assertTrue(tracks[0].isDefault)
        assertEquals("Urdu", tracks[1].language)
        assertEquals("webvtt", tracks[1].format)
        assertNull(tracks[2].language)
        assertTrue(tracks[3].forced)
    }

    @Test
    fun recipeMintPathsStageAndSwapSubtitleTracks() {
        // The wiring seam: Detail mint stages, in-player mint swaps
        // one-copy and re-arms the default policy. Source pins, the
        // same discipline B3849 uses for ViewModel wiring.
        val detail = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt",
        ).readText()
        assertTrue(detail.contains("stageTracks(key, recipeSubtitleTracks(minted.recipe))"))
        val player = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).readText()
        assertTrue(player.contains("tracks = TracksInfo(subtitles = mintedSubtitles)"))
        assertTrue(player.contains("store.stageTracks(handle, mintedSubtitles)"))
        assertTrue(player.contains("options.joinToString(\",\") { it.id + \"@\" + it.url }"))
    }

    @Test
    fun formatSpellingsRouteToTheRightRenderer() {
        // Bare, dotted, MIME and parameterised spellings are one format.
        for (spelling in listOf("srt", ".srt", "SRT ", "application/x-subrip", "text/x-subrip; charset=utf-8")) {
            assertEquals(spelling, "srt", PlaybackMediaItemFactory.normalizedSubtitleFormat(spelling))
            assertTrue(spelling, PlaybackMediaItemFactory.isCustomRenderable(spelling))
        }
        for (spelling in listOf("vtt", "webvtt", "text/vtt", "text/vtt; charset=utf-8")) {
            assertEquals(spelling, "vtt", PlaybackMediaItemFactory.normalizedSubtitleFormat(spelling))
            assertTrue(spelling, PlaybackMediaItemFactory.isCustomRenderable(spelling))
            assertEquals(MimeTypes.TEXT_VTT, PlaybackMediaItemFactory.mimeForFormat(spelling))
        }
        for (spelling in listOf("ass", "ssa", ".ass", "substation", "text/x-ssa")) {
            assertEquals(spelling, "ass", PlaybackMediaItemFactory.normalizedSubtitleFormat(spelling))
            assertTrue(spelling, PlaybackMediaItemFactory.isCustomRenderable(spelling))
            assertEquals(MimeTypes.TEXT_SSA, PlaybackMediaItemFactory.mimeForFormat(spelling))
        }
        for (spelling in listOf("ttml", "dfxp", "application/ttml+xml")) {
            assertEquals(spelling, "ttml", PlaybackMediaItemFactory.normalizedSubtitleFormat(spelling))
            assertFalse(spelling, PlaybackMediaItemFactory.isCustomRenderable(spelling))
            assertEquals(MimeTypes.APPLICATION_TTML, PlaybackMediaItemFactory.mimeForFormat(spelling))
        }
        assertNull(PlaybackMediaItemFactory.normalizedSubtitleFormat("pgs"))
        assertNull(PlaybackMediaItemFactory.normalizedSubtitleFormat(null))
    }

    @Test
    fun overlayParserKnowsBareAssAndSsa() {
        // Bundle formatHint is the bare name: "ass" used to fall to
        // Unknown and parse as SRT.
        assertEquals(SubtitleFormat.Ass, SubtitleFormat.fromFileNameOrMime("ass"))
        assertEquals(SubtitleFormat.Ass, SubtitleFormat.fromFileNameOrMime("ssa"))
        assertEquals(SubtitleFormat.Ass, SubtitleFormat.fromFileNameOrMime("text/x-ass"))
        assertEquals(SubtitleFormat.SubRip, SubtitleFormat.fromFileNameOrMime("srt"))
        assertEquals(SubtitleFormat.WebVtt, SubtitleFormat.fromFileNameOrMime("webvtt"))
        assertEquals(SubtitleFormat.WebVtt, SubtitleFormat.fromFileNameOrMime("text/vtt; charset=utf-8"))
    }

    @Test
    fun bundlePickerKeepsFullTrackOverForced() {
        val tracks = TracksInfo(
            subtitles = listOf(
                SubtitleTrackInfo(
                    language = "en", url = "https://x/en-forced.srt",
                    format = "srt", forced = true,
                ),
                SubtitleTrackInfo(
                    language = "eng", url = "https://x/en-full.srt", format = "srt",
                ),
                SubtitleTrackInfo(
                    language = "hi", url = "https://x/hi.srt", format = "srt",
                ),
            ),
        )
        val options = bundleSubtitleOptions(tracks)
        assertEquals(
            listOf("https://x/en-full.srt", "https://x/hi.srt"),
            options.map { it.url },
        )
    }

    @Test
    fun nativeExternalsCarryFlagsAndUniqueIds() {
        val tracks = TracksInfo(
            subtitles = listOf(
                SubtitleTrackInfo(
                    language = "en", url = "https://x/en.ttml",
                    format = "ttml", isDefault = true,
                ),
                SubtitleTrackInfo(
                    language = "en", url = "https://x/en-forced.ttml",
                    format = "application/ttml+xml", forced = true,
                ),
            ),
        )
        val item = PlaybackMediaItemFactory.build(
            rendition = PlaybackRendition(playback = PlaybackInfo(playUrl = "https://x/v.mp4")),
            target = PlayTarget(),
            title = "Test",
            externalSubtitles = PlaybackMediaItemFactory.externalsFromTracks(tracks),
        )
        val configs = item.localConfiguration?.subtitleConfigurations
            ?: error("expected subtitle configurations")
        assertEquals(2, configs.size)
        assertEquals(2, configs.map { it.id }.distinct().size)
        assertTrue(configs[0].selectionFlags and C.SELECTION_FLAG_DEFAULT != 0)
        assertTrue(configs[1].selectionFlags and C.SELECTION_FLAG_FORCED != 0)
        assertEquals(MimeTypes.APPLICATION_TTML, configs[1].mimeType)
    }
}
