package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Player exact-mockup pins (23 Dec 2026): centre clear with buffering
 * beside the title, no host/trying card, Share removed, jade only
 * (never red/coral), cast entry gated on castAvailable, PiP wired from top bar only.
 */
class PlayerExactMockupTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun read(path: String): String {
        val file = File(repoRoot, path)
        assertTrue("missing $path", file.isFile)
        return file.readText()
    }

    private val screensDir =
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens"
    private val playerSources: String by lazy {
        File(repoRoot, screensDir).listFiles { f -> f.name.startsWith("Player") }
            .orEmpty().joinToString("\n") { it.readText() }
    }

    @Test
    fun `buffering is the jade dot beside the title and centre stays clear`() {
        val chrome = read("$screensDir/PlayerChrome.kt")
        assertTrue(chrome.contains("bufferingLabelVisible"))
        assertTrue(chrome.contains("background(MxBlue, CircleShape)"))
        assertTrue(chrome.contains("R.string.player_buffering"))
        val center = chrome.substringAfter("internal fun CenterSpinner")
            .substringBefore("\n/**")
        assertFalse(center.contains("CircularProgressIndicator"))
        assertFalse(center.contains("Card"))
        val color = read("App/app/src/main/kotlin/com/raddstream/app/ui/theme/Color.kt")
        assertTrue(color.contains("val MxBlue: Color = Color(0xFF2BC79A)"))
    }

    @Test
    fun `no host or trying text and no share path in the player`() {
        assertFalse(playerSources.contains("hostName"))
        assertFalse(playerSources.contains("ShareMoment"))
        assertFalse(playerSources.contains("Intent.ACTION_SEND"))
        val vm = read("App/app/src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt")
        assertFalse(vm.contains("fun shareMoment"))
        assertFalse(vm.contains("PlayerEvent.ShareMoment"))
        assertFalse(
            File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/player/ShareMoment.kt").exists(),
        )
    }

    @Test
    fun `player paints jade only never red or coral`() {
        assertFalse(playerSources.contains("Color.Red"))
        assertFalse(playerSources.contains("RaddCoral"))
        assertFalse(Regex("""Color\(0xFF[EF][0-9A-Fa-f]{5}\)""").containsMatchIn(playerSources))
    }

    @Test
    fun `cast entry gated and pip stays wired`() {
        // Cast entry check: TopBar renders the route-picker only when
        // castAvailable (server switch + Cast init + unlocked).
        assertTrue(!playerSources.contains("CastRouteButton(targetSize,"))
        assertTrue(!playerSources.contains("CastRouteButton"))
        val screen = read("$screensDir/PlayerScreen.kt")
        assertTrue(screen.contains("onEnterPip = launchPip"))
        assertTrue(screen.contains("rememberPipLauncher"))
        val chrome = read("$screensDir/PlayerChrome.kt")
        assertTrue(chrome.contains("R.string.player_pip"))
        val sheets = read("$screensDir/PlayerSheets.kt")
        assertTrue(!sheets.contains("R.string.player_pip"))
        val manifest = read("App/app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:supportsPictureInPicture=\"true\""))
    }
}
