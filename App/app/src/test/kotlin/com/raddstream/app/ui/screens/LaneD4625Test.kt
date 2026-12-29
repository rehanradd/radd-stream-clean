package com.raddstream.app.ui.screens

import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.player.CcSheetPolicy
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.TrackUiOption
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4625 lane D regressions (24 Dec 2026): Detail scrolled-open,
 * Season 2 black band, subtitle Off placement/truth, black after
 * panel, back seat, grey pillarbox assert.
 */
class LaneD4625Test {

    private fun source(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                val f = File(dir, "App/$path")
                assertTrue("source missing at ${f.path}", f.isFile)
                return f.readText()
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    @Test
    fun detailEntranceNeverCollapsesLayout() {
        // Root of scrolled-open: AnimatedVisibility(visible=false)
        // measured hero/actions zero-height, LazyColumn anchored on
        // overview/cast, hero expanded above the viewport.
        val detail = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        val entrance = detail.substringAfter("private fun DetailEntrance")
            .substringBefore("private fun SeasonDropdown")
            .substringBefore("internal fun SeasonDropdown")
        assertFalse(
            "DetailEntrance collapses layout again",
            entrance.contains("AnimatedVisibility("),
        )
        assertTrue(entrance.contains("graphicsLayer"))
        assertTrue(entrance.contains("entranceAlpha"))
        assertTrue(detail.contains("detailListState.scrollToItem(0, 0)"))
    }

    @Test
    fun seasonHeaderChainAdvancesPastDeadBackdropToPoster() {
        val post = PostDetail(
            id = 7,
            title = "One Piece",
            cleanTitle = "One Piece",
            year = 1999,
            contentType = "series",
            posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg",
            backdropUrls = "[\"https://image.tmdb.org/t/p/w1280/dead.jpg\"," +
                "\"https://image.tmdb.org/t/p/w1280/live.jpg\"]",
        )
        val chain = seasonHeaderArtCandidates("https://cdn.example/season2.jpg", post)
        assertEquals("https://cdn.example/season2.jpg", chain.first())
        assertTrue(chain.contains("https://image.tmdb.org/t/p/w1280/dead.jpg"))
        assertTrue(chain.contains("https://image.tmdb.org/t/p/w1280/live.jpg"))
        assertTrue(chain.contains("https://image.tmdb.org/t/p/w500/poster.jpg"))
        // Dead season art + dead first backdrop -> live backdrop.
        assertEquals(
            "https://image.tmdb.org/t/p/w1280/live.jpg",
            seasonHeaderArtPick(
                chain,
                setOf(
                    "https://cdn.example/season2.jpg",
                    "https://image.tmdb.org/t/p/w1280/dead.jpg",
                ),
            ),
        )
        // Everything failed -> null -> branded title band, never black.
        assertNull(seasonHeaderArtPick(chain, chain.toSet()))
        assertEquals(emptyList<String>(), seasonHeaderArtCandidates(null, null))
        assertNull(seasonHeaderArtPick(emptyList(), emptySet()))
    }

    @Test
    fun checkedSubtitleAndAudioReadActualOnlyOnceKnown() {
        val group = TrackGroup(Format.Builder().build())
        val subs = listOf(
            TrackUiOption("s0", group, 0, "English", "en", true, selected = false),
        )
        val audio = listOf(
            TrackUiOption("a0", group, 0, "Hindi", "hi", true, selected = false),
        )
        // Intent English/Hindi, Media3 selected NOTHING: no checkmark
        // may claim a track that is not showing/playing.
        val known = PlayerUiState(
            tracksKnown = true,
            subtitleTracks = subs,
            audioTracks = audio,
            selectedSubtitleId = "s0",
            selectedAudioId = "a0",
        )
        assertNull(checkedSubtitleId(known))
        assertNull(checkedAudioId(known))
        // Off is then honestly checked in the sheet plan.
        val plan = CcSheetPolicy.plan(
            tracksKnown = true,
            subtitleTrackCount = 1,
            selectedSubtitleId = checkedSubtitleId(known),
        )
        assertTrue(plan.offSelected)
        // Actual selection wins over a different intent.
        val actual = known.copy(
            subtitleTracks = listOf(subs.single().copy(selected = true)),
            selectedSubtitleId = "other",
        )
        assertEquals("s0", checkedSubtitleId(actual))
        // Unknown inventory: intent is all there is.
        val unknown = known.copy(tracksKnown = false)
        assertEquals("s0", checkedSubtitleId(unknown))
        assertEquals("a0", checkedAudioId(unknown))
    }

    @Test
    fun subtitleHeaderSitsBeforeOffRow() {
        val sheets = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt",
        )
        val offAt = sheets.indexOf("CcSheetPolicy.Row.OFF")
        // One heading only: SheetTitle, no duplicate section.
        assertFalse(sheets.contains(
            "SheetSection(stringResource(R.string.player_subtitles_title))"))
        val offRowAt = sheets.indexOf("R.string.player_off_label", offAt)
        assertTrue(offAt >= 0 && offRowAt > offAt)
        assertFalse(
            "wrong Sound-and-subtitles header is back on TRACKS",
            sheets.contains("SheetSection(stringResource(R.string.player_sheet_section_tracks))"),
        )
    }

    @Test
    fun surfaceRebindOnlyOnSheetCloseWhilePlayingReady() {
        assertTrue(shouldRebindSurfaceAfterSheet(true, false, true, true))
        assertFalse(shouldRebindSurfaceAfterSheet(false, false, true, true))
        assertFalse(shouldRebindSurfaceAfterSheet(true, true, true, true))
        assertFalse(shouldRebindSurfaceAfterSheet(true, false, false, true))
        assertFalse(shouldRebindSurfaceAfterSheet(true, false, true, false))
        val screen = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        assertTrue(screen.contains("SheetCloseSurfaceAction.REBIND")) // P1-6: rebind only broken surface, healthy frame layout-only
        // Grey pillarbox: black shutter/background asserted in update.
        val update = screen.substringAfter("update = { view ->")
        assertTrue(update.contains("setShutterBackgroundColor(android.graphics.Color.BLACK)"))
        assertTrue(update.contains("setBackgroundColor(android.graphics.Color.BLACK)"))
    }

    @Test
    fun hiddenBackSeatVisibilityAndSeat() {
        assertTrue(hiddenBackSeatVisible(locked = false, inPip = false, chromeVisible = false))
        assertFalse(hiddenBackSeatVisible(locked = true, inPip = false, chromeVisible = false))
        assertFalse(hiddenBackSeatVisible(locked = false, inPip = true, chromeVisible = false))
        assertFalse(hiddenBackSeatVisible(locked = false, inPip = false, chromeVisible = true))
        val screen = source(
            "app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt",
        )
        val seat = screen.substringAfter("hiddenBackSeatVisible(state.locked")
        assertTrue(seat.contains("WindowInsets.safeDrawing"))
        assertTrue(seat.contains(".padding(start = 16.dp, top = 8.dp)"))
        assertTrue(seat.contains(".size(48.dp)"))
    }
}
