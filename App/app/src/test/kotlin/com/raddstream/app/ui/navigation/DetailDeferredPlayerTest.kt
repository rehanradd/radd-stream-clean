package com.raddstream.app.ui.navigation

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stacked-Detail player fight: every Detail entry used to create a
 * live PlayerViewModel on entry (controller bind, 200 ms ticker,
 * sleep timer, collectors), and stacked entries kept driving the one
 * shared player under the top screen.
 *
 * The fix has two halves, pinned here because composing the graph
 * needs Hilt: (1) NavGraph creates Detail's PlayerViewModel only
 * after a Play event asks for it, and Detail holds that event until
 * the ViewModel lands; (2) PlayerViewModel side effects on the
 * shared player are gated on PlayerOwnership, so a stacked bystander
 * cannot tick, sleep-pause, auto-advance or write tracks.
 */
class DetailDeferredPlayerTest {

    private fun repoFile(relativePath: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return File(dir, relativePath)
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun source(relativePath: String): String =
        repoFile("App/app/src/main/kotlin/com/raddstream/app/$relativePath").readText()

    @Test
    fun `detail player viewmodel is created only after play asks`() {
        val nav = source("ui/navigation/NavGraph.kt")
        assertFalse(
            "Detail must not create a PlayerViewModel unconditionally on entry",
            nav.contains("playerViewModel = hiltViewModel(backStackEntry)"),
        )
        assertTrue(nav.contains("var playerRequested by rememberSaveable"))
        assertTrue(nav.contains("if (playerRequested)"))
        assertTrue(nav.contains("hiltViewModel<PlayerViewModel>(backStackEntry)"))
        assertTrue(nav.contains("onPlayerViewModelNeeded = { playerRequested = true }"))
    }

    @Test
    fun `detail holds the play event until the deferred viewmodel lands`() {
        val detail = source("ui/screens/DetailScreen.kt")
        assertTrue(detail.contains("pendingPlayerEvent = event"))
        assertTrue(detail.contains("LaunchedEffect(playerViewModel, pendingPlayerEvent)"))
        // Earnvids 31 Dec 2026: the held crowned event and the
        // surface-heal flag must not reset with detailPostKey —
        // that identity flip dropped the winner silently.
        assertFalse(detail.contains("var pendingPlayerEvent by remember(detailPostKey)"))
        assertFalse(detail.contains("var playRequestedHere by rememberSaveable(detailPostKey)"))
        assertTrue(detail.contains("var pendingPlayerEvent by rememberSaveable("))
        assertTrue(detail.contains("executePlayerEvent(event, vm)"))
        // Hero centre Play must keep the playPrimary path before the
        // ViewModel exists, not fall into the inline-preview path.
        assertTrue(detail.contains("if (playerAvailable)"))
    }

    @Test
    fun `bystander viewmodel cannot drive the shared player`() {
        val vm = source("viewmodel/PlayerViewModel.kt")
        // Ticker (clock, sleep, stall, autoplay, resume) is owner-only.
        assertTrue(vm.contains("if (!isActiveOwner()) {\n                    lastSleepTick"))
        // Shared-player helper writes are owner-only.
        for (helper in listOf(
            "private fun publishTrackIntent() {\n        if (!isActiveOwner()) return",
            "private fun applyPreferredAudioTrack() {\n        if (!isActiveOwner()) return",
            "private fun applyPreferredSubtitleTrack() {\n        if (!isActiveOwner()) return",
            "private fun prepareBingePrefetch(bundle: PlaybackBundle) {\n        if (!isActiveOwner()) return",
        )) {
            assertTrue("missing owner guard: $helper", vm.contains(helper))
        }
        // A cleared bystander must not stop the owner's playback.
        assertTrue(vm.contains("PlayerOwnership.release(ownerId)"))
        // Returning to a screen re-claims ownership.
        val detail = source("ui/screens/DetailScreen.kt")
        assertTrue(detail.contains("playerViewModel?.claimPlayerOwnership()"))
        // But the surface binds only while this Detail's ViewModel
        // loaded the shared media: returning after the stacked
        // entry above played showed that other title's video under
        // this title's chrome until Play. Poster + Play instead.
        assertTrue(detail.contains("playerViewModel?.ownsSharedMedia?.collectAsState()"))
        // be1440b (31 Dec 2026): composition flags in the gate
        // reset on identity flip / deferred-VM slot shift while
        // media loaded behind the poster (playerStarted=false
        // ownsMedia=true show=false, decoder running, no frame).
        // Ownership alone is truth: claimMedia only fires from a
        // load through this entry's ViewModel (asserted below).
        assertTrue(detail.contains("val showPlayerSurface = ownsSharedMediaHolder?.value == true"))
        assertFalse(detail.contains("val showPlayerSurface = playerStarted &&"))
        assertFalse(detail.contains("val showPlayerSurface = playRequestedHere &&"))
        // Held event + heal flag survive the deferred-VM slot
        // shift via explicit saveable keys, and Detail's slot
        // identity is pinned in NavGraph.
        assertTrue(detail.contains("key = \"detailPendingPlayerEvent\""))
        assertTrue(detail.contains("key = \"detailPlayRequestedHere\""))
        assertTrue(detail.contains(
            "LaunchedEffect(ownsSharedMediaHolder?.value, playRequestedHere, playerStarted)"))
        val nav = source("ui/navigation/NavGraph.kt")
        assertTrue(nav.contains("androidx.compose.runtime.key(backStackEntry.id)"))
        // Both root hero call sites pass the gated flag (the
        // DetailContent pass-through below them already carries it).
        assertEquals(2, detail.split("playerStarted = showPlayerSurface,").size - 1)
        assertTrue(detail.contains("if (playerExpanded && showPlayerSurface"))
        // Only a load starting through a ViewModel claims the media.
        assertEquals(2, vm.split("PlayerOwnership.claimMedia(ownerId)").size - 1)
        val player = source("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("LaunchedEffect(vm) { vm.claimPlayerOwnership() }"))
    }
}
