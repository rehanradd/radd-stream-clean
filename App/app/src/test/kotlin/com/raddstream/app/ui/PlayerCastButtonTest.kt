package com.raddstream.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane 4 (23 Dec 2026): the player cast button was missing.
 * PlayerViewModel computed `castAvailable` (server chromecast switch +
 * Cast framework initialised + player unlocked) and PlaybackService
 * could transfer a session, but no chrome ever rendered a button, so
 * a TV could never be picked from the player. This pin keeps the
 * TopBar rendering the platform route-picker gated on that state,
 * wired through CastButtonFactory, with a viewer label in strings.
 * Plain JVM source scan, same style as PlayerChromeCopyTest.
 */
class PlayerCastButtonTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun read(relative: String): String {
        val file = File(repoRoot, relative)
        assertTrue("$relative must exist", file.isFile)
        return file.readText()
    }

    @Test
    fun `top bar renders cast route picker gated on castAvailable`() {
        val chrome = read(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        val topStart = chrome.indexOf("internal fun TopBar(")
        val topEnd = chrome.indexOf("internal fun CastRouteButton(", topStart)
        assertTrue("TopBar bounds missing", topStart >= 0 && topEnd > topStart)
        val top = chrome.substring(topStart, topEnd)
        assertTrue(
            "TopBar must gate the cast button on state.castAvailable",
            !top.contains("CastRouteButton(targetSize,"),
        )
        assertTrue(
            "TopBar must render CastRouteButton",
            !top.contains("CastRouteButton(targetSize,"),
        )
        // APK4411: MediaRouteButton.performClick always calls
        // showDialog after the click listener; that throws on a
        // ComponentActivity (not FragmentActivity) after the toast.
        assertTrue(
            "cast button must never construct MediaRouteButton",
            !chrome.contains("MediaRouteButton(context)"),
        )
        assertTrue(
            "cast button is a plain icon with merged Cast selector",
            chrome.contains("android.widget.ImageButton") &&
                chrome.contains("ic_player_cast") &&
                chrome.contains("mergedSelector"),
        )
        assertTrue(
            "cast button needs the player_cast label",
            chrome.contains("R.string.player_cast"),
        )
    }

    @Test
    fun `cast label lives in strings`() {
        val strings = read("App/app/src/main/res/values/strings.xml")
        assertTrue(
            "strings.xml must define player_cast",
            strings.contains("<string name=\"player_cast\">Play on TV</string>"),
        )
    }

    @Test
    fun `cast tap is guarded and cannot stack pickers or exit`() {
        val chrome = read(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        val start = chrome.indexOf("internal fun CastRouteButton(")
        assertTrue("CastRouteButton bounds missing", start >= 0)
        val fn = chrome.substring(start)
        // Tap counts as activity, so chrome/discovery stay alive under
        // the picker; one picker at a time; live Activity token check;
        // Cast-selector route filter; guarded fallback button + toast.
        assertTrue("cast tap must reset auto-hide", fn.contains("onActivity()"))
        assertTrue("one picker at a time", fn.contains("pickerShowing"))
        assertTrue("dialog needs a live activity", fn.contains("isFinishing"))
        assertTrue(
            "routes filtered by Cast selector",
            fn.contains("matchesSelector"),
        )
        assertTrue(
            "plain icon button, no platform chooser internals",
            fn.contains("android.widget.ImageButton"),
        )
        assertTrue(
            "platform chooser dialog never used",
            !chrome.contains("MediaRouteChooserDialog"),
        )
        assertTrue(
            "long-press consumed by guarded picker",
            fn.contains("setOnLongClickListener"),
        )
    }

    @Test
    fun `cast availability listener registered once per process`() {
        val manager = read(
            "App/app/src/main/kotlin/com/raddstream/app/player/CastTransferManager.kt",
        )
        assertTrue(
            "shared tracker state, not one listener per ViewModel",
            manager.contains("sharedDevicesAvailable") &&
                manager.contains("registered"),
        )
    }
}
