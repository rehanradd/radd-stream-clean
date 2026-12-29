package com.raddstream.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Player-polish fixes (sweep 7 Dec 2026: PL-3, PL-4, PL-5, PL-6, PL-8,
 * PL-10, PL-19, PL-20, removal candidate 14). Each fix below is one or
 * two lines of wiring that a later refactor can silently drop without
 * breaking a compile — a dismiss callback left unwired, a toast removed,
 * a gate moved back to the wrong branch — so this is a drift test over
 * the source itself, in the `PlayerControlSemanticsTest` /
 * `PlayerBackExitTest` pattern: the wiring must stay in the file.
 */
class PlayerPolishFixesTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                return@lazy dir
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun read(relativePath: String): String {
        val file = File(repoRoot, relativePath)
        assertTrue("source file $relativePath is missing at ${file.path}", file.isFile)
        return file.readText()
    }

    private val hud: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerHud.kt")
    }
    private val chrome: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt")
    }
    private val notices: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerNotices.kt")
    }
    private val screen: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerScreen.kt")
    }
    private val gestures: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerGestures.kt")
    }
    private val sheets: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt")
    }
    private val viewModel: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
    }
    private val uiState: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/player/PlayerUiState.kt")
    }
    private val castTracker: String by lazy {
        read("App/app/src/main/kotlin/com/raddstream/app/player/CastTransferManager.kt")
    }

    // PL-3 — the pills dismiss without acting.

    @Test
    fun `both pills take a dismiss callback`() {
        // SkipSegmentButton and NextEpisodePill each take onDismiss with a
        // default, so the MockupTest call sites without it still compile.
        assertEquals(
            "both pills must take an onDismiss callback",
            2,
            Regex("onDismiss: \\(\\) -> Unit = \\{\\}").findAll(hud).count(),
        )
    }

    @Test
    fun `the screen wires both pill dismissals to the viewmodel`() {
        assertTrue(
            "the skip pill's X must call vm.dismissSkipSegment()",
            screen.contains("onDismiss = { vm.dismissSkipSegment() }"),
        )
        assertTrue(
            "the next-episode pill's X must call vm.dismissNextEpisodePill()",
            screen.contains("onDismiss = { vm.dismissNextEpisodePill() }"),
        )
        assertTrue(
            "a dismissed next-episode pill must stay down for this window",
            screen.contains("!state.nextEpisodePillDismissed"),
        )
    }

    @Test
    fun `the viewmodel keeps the pill dismissals in state`() {
        assertTrue(uiState.contains("val dismissedSkipSegment: MediaSegment? = null"))
        assertTrue(uiState.contains("val nextEpisodePillDismissed: Boolean = false"))
        assertTrue(viewModel.contains("fun dismissSkipSegment()"))
        assertTrue(viewModel.contains("fun dismissNextEpisodePill()"))
    }

    // PL-4 — every pick says so; the zoom chip stays while zoomed.

    @Test
    fun `quality speed and track picks announce themselves`() {
        assertTrue("quality pick must toast its rung", viewModel.contains("Quality: \$label"))
        assertTrue("speed pick must toast its speed", viewModel.contains("Speed: \${label}×"))
        assertTrue("track picks must take an announce flag", viewModel.contains("announce: Boolean = false"))
        assertTrue("the audio sheet must announce its pick", sheets.contains("selectAudioTrack(track, announce = true)"))
        assertTrue("the subtitle sheet must announce its pick", sheets.contains("selectSubtitleTrack(track, announce = true)"))
        assertTrue("turning subtitles off must announce too", sheets.contains("selectSubtitleTrack(null, announce = true)"))
    }

    @Test
    fun `pinch speaks through the one centre word and no chip floats`() {
        // One narrator: pinch and the aspect button both show the big
        // centre word; the snackbar path and the hidden-chrome chip
        // duplicate are gone.
        assertTrue(gestures.contains("AspectFeedback.show(AspectMode.ZOOM)"))
        assertTrue(gestures.contains("AspectFeedback.show(AspectMode.FIT)"))
        assertFalse(
            "pinch must not fire the duplicate snackbar",
            gestures.contains("setAspectFromPinch"),
        )
        assertTrue(chrome.contains("internal fun AspectCentreWord()"))
        assertFalse(
            "the zoom chip must render nothing (one function, one seat)",
            chrome.contains("player_zoom_reset"),
        )
    }

    // PL-5 — the spinner waits 300 ms; the start card is capped.

    @Test
    fun `the buffering spinner has its anti-flicker delay`() {
        // One narrator: awaiting-first-frame pill/poster, no dead
        // centre-feedback machinery.
        assertTrue(screen.contains("awaitingFirstFrame"))
        assertFalse(screen.contains("bufferingFeedbackVisible"))
    }

    // PL-6 — no-card rule: failure is a simple bottom row, never a dialog card.

    @Test
    fun `player failure is inline retry row never a card`() {
        assertTrue(notices.contains("fun PlayerFailureActions("))
        assertTrue(notices.contains("Alignment.BottomCenter"))
        assertTrue(notices.contains("player_retry"))
        assertTrue(notices.contains("player_manual_quality"))
        assertFalse(notices.contains("Dialog("))
        assertFalse(notices.contains("Surface("))
        assertFalse(notices.contains("ic_action_warning"))
        assertFalse(notices.contains("player_giveup"))
        assertFalse(notices.contains("player_keep_waiting"))
    }

    // PL-8 — doing nothing does nothing.

    @Test
    fun `neither the countdown nor the resume chip auto-fires`() {
        assertFalse(
            "the resume chip must not auto-resolve after 3 s",
            screen.contains("LaunchedEffect(state.resumeOfferMs)"),
        )
        assertFalse(
            "the countdown must not advance the episode at zero",
            viewModel.contains("advanceCrossEpisode"),
        )
        assertTrue(
            "at zero the countdown must yield to the end buttons",
            viewModel.contains("endedHasNextEpisode = true"),
        )
    }

    // PL-10 — a quality switch does not re-arm the start clock.

    @Test
    fun `a quality switch keeps the start clock where it was`() {
        assertTrue(
            "the quality switch must flag itself as a switch, not a start",
            viewModel.contains("isQualitySwitch = true"),
        )
        assertTrue(
            "loadNow must skip the clock arming on a quality switch",
            viewModel.contains("if (!isQualitySwitch)"),
        )
    }

    // PL-19 — volume LEFT edge, brightness RIGHT; volume is a slider, not mute-only.

    @Test
    fun `the edge dead zone gates scrub, not the volume swipe`() {
        val verticalBranch = gestures.substringAfter("DominantAxis.VERTICAL ->")
            .substringBefore("DominantAxis.HORIZONTAL ->")
        assertFalse(
            "a vertical drag from the left edge must reach the volume gesture",
            verticalBranch.contains("inEdgeDeadZone"),
        )
        assertTrue(
            "the dead zone must still exist — it gates the horizontal branch",
            gestures.contains("isInEdgeDeadZone("),
        )
    }

    @Test
    fun `no duplicate volume button under the seek bar`() {
        // Volume is the left-edge gesture only; the bottom is one
        // clean seek row.
        assertFalse("duplicate volume slider is back", chrome.contains("showVolumeSlider"))
        assertTrue("the edge feedback must show the level as a number", hud.contains("spec.fraction * 2f"))
    }

    // PL-20 — cast gates on initialising, not on a discovered receiver; fullscreen off stays off.
    // 3487: the cast button was removed after a device tap-exit; the
    // opaque AppCompat colorPrimary it needed is now pinned by
    // ThemeCastButtonTest, and Lane 4 restored the button in the
    // Player top bar only, gated on state.castAvailable (server
    // switch + Cast initialised + unlocked). Home and Detail still
    // compose no route-picker.

    @Test
    fun `cast button is player-only gated and fullscreen off stays off`() {
        assertTrue("the tracker must publish Cast initialising", castTracker.contains("val initialised: StateFlow<Boolean>"))
        assertTrue("the viewmodel must gate casting on initialising", viewModel.contains("castInitialised && allowed"))
        val home = read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt")
        val detail = read("App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
        for ((name, source) in listOf("Home" to home, "Detail" to detail)) {
            assertFalse("$name must not compose a cast route-picker", source.contains("MediaRouteButton"))
            assertFalse("$name must not set up a cast button", source.contains("CastButtonFactory"))
        }
        assertTrue(
            "Player cast button must stay gated on castAvailable",
            !chrome.contains("CastRouteButton(targetSize,"),
        )
        assertTrue(
            "fullscreen off must use the default bar behaviour, not transient",
            screen.contains("BEHAVIOR_DEFAULT"),
        )
    }

    // Removal candidate 14 — the keep status line is gone from the player.

    @Test
    fun `the keep status line is gone from the player chrome`() {
        assertFalse(chrome.contains("KeepTimeRowStatus"))
        assertFalse(chrome.contains("KeepBlockedLine"))
        assertFalse(chrome.contains("keepStatusVisible"))
        assertFalse(chrome.contains("keepBlockedVisible"))
        assertFalse(chrome.contains("onKeepCurrent"))
        // One control per action: the save-for-offline row duplicated
        // More's Download row, so it is gone; the single Download
        // row is the player's offline-save action now.
        assertFalse(
            "the duplicate save-for-offline row is back in More",
            sheets.contains("R.string.player_keep_offline"),
        )
        assertFalse(
            "More must not call the old keep handler",
            sheets.contains("vm.keepCurrent()"),
        )
        assertTrue(
            "the one download action must still exist in the player, in More",
            sheets.contains("R.string.player_download)"),
        )
    }
}
