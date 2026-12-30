package com.raddstream.app.ui

import com.raddstream.app.ui.screens.MoreFullscreenRowAction
import com.raddstream.app.ui.screens.moreFullscreenRowAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * System Back must leave the player (Session 117): the 114 device retest
 * pressed it while the give-up card was up and three times during playback,
 * and the player never exited — the only BackHandler in the app lived in
 * EmbedWebViewScreen, and the player relied on the nav stack's implicit
 * handling plus the give-up dialog's own dismiss. Nothing about that fails
 * a compile, so this is a drift test over the source itself, in the
 * `PlayerControlSemanticsTest` pattern: the wiring must stay in the file,
 * in the player content, calling the same back callback the top-left arrow
 * and the "Back to details" button already use.
 */
class PlayerBackExitTest {

    /**
     * The 11 files the PlayerScreen split (APP-10) produced, in split
     * order. The drift asserts below read them concatenated, in that
     * order, so a declaration's neighbours are the same as when the
     * screen was one file.
     */
    private val playerScreenFiles: List<String> = listOf(
        "PlayerScreen.kt", "PlayerGestures.kt", "PlayerHud.kt",
        "PlayerChrome.kt", "PlayerControls.kt", "PlayerCards.kt",
        "PlayerNotices.kt", "PlayerSubtitles.kt", "PlayerDialogs.kt",
        "PlayerSheets.kt", "PlayerScreenUtils.kt",
    )

    private val screensDir: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                return@lazy File(
                    dir,
                    "App/app/src/main/kotlin/com/raddstream/app/ui/screens",
                )
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private val source: String by lazy {
        playerScreenFiles.joinToString("\n") { name ->
            val file = File(screensDir, name)
            assertTrue("Player split file $name is missing at ${file.path}", file.isFile)
            file.readText()
        }
    }

    @Test
    fun `the player imports the activity back handler`() {
        assertTrue(
            "PlayerScreen must import androidx.activity.compose.BackHandler",
            source.contains("import androidx.activity.compose.BackHandler"),
        )
    }

    @Test
    fun `system back in the player content exits to details`() {
        val contentStart = source.indexOf("internal fun PlayerScreenContent(")
        assertTrue("PlayerScreen.kt no longer declares PlayerScreenContent", contentStart >= 0)
        val contentEnd = source.indexOf("private fun PlayerSurface(", contentStart)
        assertTrue("PlayerScreen.kt no longer declares PlayerSurface after the content", contentEnd > contentStart)
        val body = source.substring(contentStart, contentEnd)
        assertTrue(
            "PlayerScreenContent must register BackHandler { collapseBack() } (landscape collapses to horizontal, horizontal exits) — " +
                "without it, system Back during playback has no handler of its own",
            body.contains("BackHandler { collapseBack() }"),
        )
    }

    @Test
    fun `exit fullscreen in landscape collapses to portrait, never bars only`() {
        // Revyl 30 Dec 2026 (59234d7, sound-only landscape): More >
        // Exit fullscreen only flipped the system bars and stayed
        // landscape. The row decision is pure: landscape + fullscreen
        // collapses; entering fullscreen and the horizontal shape
        // keep the bars-only toggle.
        assertEquals(
            MoreFullscreenRowAction.COLLAPSE_TO_PORTRAIT,
            moreFullscreenRowAction(fullscreen = true, horizontal = false),
        )
        assertEquals(
            MoreFullscreenRowAction.TOGGLE_BARS,
            moreFullscreenRowAction(fullscreen = false, horizontal = false),
        )
        assertEquals(
            MoreFullscreenRowAction.TOGGLE_BARS,
            moreFullscreenRowAction(fullscreen = true, horizontal = true),
        )
        // Wiring: the sheet row calls the shape owner's exit, and
        // the landscape bottom row carries no dead fullscreen
        // callback that looks wired while rendering nothing.
        assertTrue(source.contains("MoreSheet(state, vm, onExitFullscreen = exitFullscreen)"))
        assertTrue(source.contains("onExitFullscreen()"))
        assertFalse(
            "BottomControls must not regain a dead onToggleFullscreen seat",
            source.contains("onToggleFullscreen"),
        )
    }

    @Test
    fun `player failure shows no dialog card`() {
        // No-card rule: no GiveUpCard Dialog to dismiss — failure is
        // the inline bottom row, and system Back (above) leaves.
        assertFalse(
            "GiveUpCard dialog must be gone, not hidden",
            source.contains("GiveUpCard"),
        )
        assertFalse(source.contains("onDismissRequest = onBackToDetails"))
        assertTrue(source.contains("fun PlayerFailureActions("))
    }

    @Test
    fun `exactly one screen-level back handler in the player`() {
        // Two would fight over the press; no failure dialog registers
        // another handler any more (no-card rule).
        val count = "BackHandler".toRegex().findAll(source).count()
        assertEquals(
            "PlayerScreen.kt should mention BackHandler exactly twice — " +
                "the import and the one call in PlayerScreenContent",
            2,
            count,
        )
    }

    private val failureRowBody: String by lazy {
        val start = source.indexOf("fun PlayerFailureActions(")
        assertTrue("PlayerNotices.kt no longer declares PlayerFailureActions", start >= 0)
        val end = source.indexOf("\npackage ", start)
        assertTrue("PlayerNotices.kt is not followed by the next split file", end > start)
        source.substring(start, end)
    }

    @Test
    fun `failure row is a simple bottom row not a card`() {
        assertTrue(failureRowBody.contains("Row("))
        assertTrue(failureRowBody.contains("Alignment.BottomCenter"))
        assertFalse("no Dialog card", failureRowBody.contains("Dialog("))
        assertFalse("no Surface card look", failureRowBody.contains("Surface("))
        assertFalse("no warning icon", failureRowBody.contains("ic_action_warning"))
        assertFalse("no give-up title/message", failureRowBody.contains("player_giveup"))
    }

    @Test
    fun `failure row offers retry and quality only`() {
        listOf(
            "player_retry", "player_manual_quality",
        ).forEach { action ->
            assertTrue("PlayerFailureActions must offer $action", failureRowBody.contains(action))
        }
        assertFalse(failureRowBody.contains("player_back_to_details"))
        assertFalse(failureRowBody.contains("player_keep_waiting"))
        assertFalse("failure row must not scroll", failureRowBody.contains(".verticalScroll("))
    }

    @Test
    fun `failure row only after give-up waves done and not while playing`() {
        // No-card while wave pending: the row is gated on
        // showGiveUpActions (give-up/deadline, not playing or
        // buffering, and no auto-wave still pending — pinned in
        // PlayerUiStateAutoWaveTest), never the raw give-up flag,
        // which is already set during the wave scheduling window.
        assertTrue(source.contains("if (state.showGiveUpActions) {"))
        assertTrue(
            "blocking card must also stay down while a wave is pending",
            source.contains("val blockingCardVisible = !state.autoWavePending &&"),
        )
        assertTrue(
            "Retry must keep its callback",
            source.contains("onRetry = { vm.retryCurrentCandidates() }"),
        )
        assertTrue(
            "Change quality must keep its callback",
            source.contains("{ vm.changeQualityFromError() }"),
        )
    }
}
