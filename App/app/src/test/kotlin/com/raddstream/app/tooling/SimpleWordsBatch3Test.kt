package com.raddstream.app.tooling

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * User-words batch 3 ratchet (23 Dec 2026): onboarding, help and
 * about painted copy in simple words, on top of batch 2 (player,
 * downloads, settings, payment). Legal text (privacy, terms,
 * disclaimer) is deliberately not scanned or changed here.
 *
 * Every banned phrase is paired with a positive control, so a
 * renamed/deleted file cannot pass silently. Selective only: this
 * scans copy sources, it does not render screens.
 */
class SimpleWordsBatch3Test {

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
    fun `onboarding words are simple`() {
        val setup = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SetupScreen.kt",
        )
        assertNoPainted(setup, listOf("Continue offline", "saved titles only"))
        assertPaints(setup, "Continue without internet")

        val setupVm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/SetupViewModel.kt",
        )
        assertNoPainted(setupVm, listOf("check your connection"))
        assertPaints(setupVm, "Check your internet")

        val region = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/RegionSelectionScreen.kt",
        )
        assertNoPainted(region, listOf("shape your Home", "audio"))
        assertPaints(region, "show more like this on Home")

        val choices = source(
            "App/app/src/main/kotlin/com/raddstream/app/data/RegionChoices.kt",
        )
        assertNoPainted(
            choices,
            listOf("audio", "dubs", "world cinema", "Prefers", "file itself carries"),
        )
        assertPaints(choices, "with Hindi sound")
        assertPaints(choices, "sound first")
        assertPaints(choices, "Hollywood and world movies")

        val consent = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/AnalyticsConsentDialog.kt",
        )
        assertNoPainted(consent, listOf("anonymous", "usage data", "Nothing personal"))
        assertPaints(consent, "We count plays and problems")
    }

    @Test
    fun `help words are simple`() {
        val help = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HelpScreen.kt",
        )
        assertNoPainted(
            help,
            listOf(
                "Frequently asked questions", "Tap a title", "Free viewers",
                "available qualities", "membership", "direct files",
                "nothing extra is installed", "addressed to the team",
                "taken down", "watch it offline",
            ),
        )
        assertPaints(help, "Common questions")
        assertPaints(help, "Watch it later without internet")
        assertPaints(help, "paid every month or every year")
        assertPaints(help, "remove a movie or show")

        val helpVm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/HelpViewModel.kt",
        )
        assertNoPainted(helpVm, listOf("You are offline"))
        assertPaints(helpVm, "No internet, so your report was not sent yet")
    }

    @Test
    fun `about words are simple and one body everywhere`() {
        val help = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HelpScreen.kt",
        )
        assertNoPainted(help, listOf("brings movies"))
        assertPaints(help, "Movies, shows and live TV, all in one place.")

        val settings = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SettingsScreen.kt",
        )
        assertNoPainted(
            settings,
            listOf(
                "Help & reports", "Questions or takedown",
                "all in one place, made for watching",
            ),
        )
        assertPaints(settings, "Get help or report a problem")
        assertPaints(settings, "want a movie or show removed")
        assertPaints(settings, "Movies, shows and live TV, all in one place.")

        // The brand file carries the same one About body the two
        // fallbacks paint, so the surfaces cannot drift apart.
        val brand = source("brand.properties").readText()
        assertTrue(
            "brand.properties must carry the one About body",
            "copy.settings_about_body=Movies, shows and live TV, all in one place." in brand,
        )
    }
}
