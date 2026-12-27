package com.raddstream.app.tooling

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * User-words batch 2 ratchet (23 Dec 2026 audit:
 * user-pov-technical-words-audit-20261223.md): player, downloads,
 * settings and payment painted copy in simple words. Batch 1 names
 * (VIP/Premium, account code, Trending, Dashboard) are a separate
 * ratchet and deliberately not asserted here.
 *
 * Every banned phrase is paired with a positive control, so a
 * renamed/deleted file cannot pass silently. Selective only: this
 * scans copy sources, it does not render screens.
 */
class SimpleWordsBatch2Test {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun source(path: String): File = File(repoRoot, path).also {
        assertTrue("the audit has nothing to read at $path", it.isFile)
    }

    /** Painted string literals only: quoted text, comments stripped. */
    private fun literals(file: File): List<String> {
        val out = mutableListOf<String>()
        var inBlock = false
        for (line in file.readLines()) {
            val s = line.trim()
            if (inBlock) {
                if ("*/" in line) inBlock = false
                continue
            }
            if (s.startsWith("/*")) {
                if ("*/" !in s.drop(2)) inBlock = true
                continue
            }
            if (s.startsWith("//") || s.startsWith("*")) continue
            // Diagnostics action ids (e.g. "resume-tap", pinned by the
            // diagnostics test) are never painted; the painted label
            // beside them is the simple word ("Continue").
            if ("DiagnosticsBus.record" in line) continue
            Regex(""""((?:[^"\\]|\\.)*)"""").findAll(line).forEach { out += it.groupValues[1] }
        }
        return out
    }

    private fun assertNoPainted(file: File, banned: List<String>) {
        val painted = literals(file)
        for (phrase in banned) {
            val hit = painted.firstOrNull {
                Regex("(?<![A-Za-z])" + Regex.escape(phrase) + "(?![A-Za-z])", RegexOption.IGNORE_CASE)
                    .containsMatchIn(it)
            }
            assertTrue("${file.name} still paints '$phrase': $hit", hit == null)
        }
    }

    private fun assertPaints(file: File, phrase: String) {
        assertTrue(
            "${file.name} must paint the simple words '$phrase'",
            literals(file).any { phrase.lowercase() in it.lowercase() },
        )
    }

    @Test
    fun `player words are simple`() {
        val strings = source("App/app/src/main/res/values/strings.xml")
        val xml = strings.readText()
        val playerValues = Regex("""<string name="(player_[^"]+)">(.*)</string>""")
            .findAll(xml).map { it.groupValues[2] }.toList()
        assertTrue("player strings must still exist", playerValues.size > 80)
        for (phrase in listOf(
            "Buffering", "Hardware", "Playing Queue", "Cinema mode",
            "Audio-only playback", "Stereo-only", "Subtitle sync",
            "Audio tracks", "Aspect:", "Orientation:", "Cast to TV",
            "Data Saver", "Keep for offline", "Calibrate",
            "Playback speed", "Equalizer", "Presets", "Bands", "Hz",
            "kHz", "Failover log", "external player",
            "Picture-in-picture", "Switch version", "Mini player",
            "Audio only", "Resume", "subtitle tracks", "Provider page",
        )) {
            assertTrue(
                "strings.xml still paints '$phrase'",
                playerValues.none {
                    Regex("(?<![A-Za-z])" + Regex.escape(phrase) + "(?![A-Za-z])", RegexOption.IGNORE_CASE)
                        .containsMatchIn(it)
                },
            )
        }
        assertTrue("Loading is the painted wait word", playerValues.any { it == "Loading…" })
        assertTrue("Play on TV is painted", playerValues.any { it == "Play on TV" })
        assertTrue("Sound is the painted name", playerValues.any { it == "Sound" })
        assertTrue("Continue is the painted name", playerValues.any { it == "Continue" })

        val uiState = source(
            "App/app/src/main/kotlin/com/raddstream/app/player/PlayerUiState.kt",
        )
        assertNoPainted(uiState, listOf("FIT", "Landscape", "Portrait",
            "Connecting to the player", "Starting playback"))
        // Owner resize labels (427dd7e): icon-only button, toast words.
        for (label in listOf("Whole picture", "Crop", "Stretch", "Fill width", "Fill height")) {
            assertPaints(uiState, label)
        }
        assertPaints(uiState, "Sideways")
    }

    @Test
    fun `downloads words are simple`() {
        val screen = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt",
        )
        assertNoPainted(screen, listOf(
            "Queued", "Stalled", "Smart Downloads", "Device storage",
            "separate file", "separate files", "calculating speed",
            "Partial —",
        ))
        assertPaints(screen, "Waiting")
        assertPaints(screen, "Auto next episode")
        assertPaints(screen, "Phone space")

        val viewModel = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/DownloadsViewModel.kt",
        )
        assertNoPainted(viewModel, listOf(
            "Smart Downloads", "source stopped", "network error", "re-queued",
        ))
        assertPaints(viewModel, "Auto next episode")

        val service = source(
            "App/app/src/main/kotlin/com/raddstream/app/data/downloads/DownloadService.kt",
        )
        assertNoPainted(service, listOf("Queued", "Partially saved"))
        assertPaints(service, "Half saved")
    }

    @Test
    fun `settings words are simple`() {
        val settings = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SettingsScreen.kt",
        )
        assertNoPainted(settings, listOf(
            "Content preference", "Image quality", "Thumbnails only",
            "Keep previews for", "Data Saver", "Audio level",
            "Relative to device volume", "distort", "Auto PiP",
            "Mini player", "Default quality", "Downloads, storage & expiry",
            "Smart Downloads", "Auto-download limit", "raise limit",
            "Anonymous plays", "anonymous totals", "Helper Mode",
            "helper pack", "Link checks", "broken links",
            "Extra video support", "standard formats", "Advanced settings",
            "Guest mode", "hero preview", "starts at 480p",
            "transaction ID",
        ))
        assertPaints(settings, "What you watch")
        assertPaints(settings, "Save data")
        assertPaints(settings, "Help fix broken videos")
        assertPaints(settings, "More settings")

        val viewModel = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/SettingsViewModel.kt",
        )
        assertNoPainted(viewModel, listOf("Syncing is paused", "first sync"))
        assertPaints(viewModel, "Saving to account is paused")
    }

    @Test
    fun `payment words are simple`() {
        val screen = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/VipUpgradeScreen.kt",
        )
        assertNoPainted(screen, listOf(
            "operator", "transaction ID", "TID", "Merchant Till",
            "Instant ID", "Prepaid", "auto-renew", "rewarded pass",
            "lapses", "Awaiting confirmation", "Not configured",
            "published payment", "verification", "reference",
        ))
        assertPaints(screen, "Payment number from SMS")
        assertPaints(screen, "Checking your payment")

        val viewModel = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/VipViewModel.kt",
        )
        assertNoPainted(viewModel, listOf(
            "operator", "transaction ID", "verification",
            "Reference filed", "expiry",
        ))
        assertPaints(viewModel, "payment number from your SMS")
    }

    @Test
    fun `no technical words left in the four areas`() {
        val cache = source(
            "App/app/src/main/kotlin/com/raddstream/app/player/CacheAffordance.kt",
        )
        assertNoPainted(cache, listOf("Cache engine", "Keep interrupted", "Storage full"))
        assertPaints(cache, "Saving stopped")

        val ladder = source(
            "App/app/src/main/kotlin/com/raddstream/app/player/QualityLadder.kt",
        )
        assertNoPainted(ladder, listOf("Instant Stream", "Direct File"))
        assertPaints(ladder, "Starts fast")

        val bundle = source(
            "App/app/src/main/kotlin/com/raddstream/app/player/PlayBundle.kt",
        )
        assertNoPainted(bundle, listOf("High bitrate", "Standard bitrate"))
        assertPaints(bundle, "High quality")

        val downloads = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt",
        )
        assertNoPainted(downloads, listOf(
            "Resume", "Expires in", "calculating", "Storage unavailable",
            "watch offline",
        ))
        assertPaints(downloads, "Continue")
        assertPaints(downloads, "Ends in")

        val settings = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SettingsScreen.kt",
        )
        // Search keywords keep old words findable; painted titles do not.
        assertTrue(
            "Settings must not paint the old group title",
            literals(settings).none { it == "Playback" || it == "Audio" },
        )
        assertPaints(settings, "Sound")

        val payment = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/VipUpgradeScreen.kt",
        )
        assertNoPainted(payment, listOf("Resume Pass", "Cancellation pending", "transfer"))
        assertPaints(payment, "Keep Premium")
    }
}
