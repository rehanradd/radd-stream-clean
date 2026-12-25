package com.raddstream.app.brand

import com.raddstream.app.network.PanelKnobs
import com.raddstream.app.ui.components.cleanQualityBadge
import com.raddstream.app.ui.screens.aboutVersionLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.util.Properties

/**
 * Brand lane (23 Dec 2026): a viewer meets one company name and plain
 * words — never the machinery. Internal words (proven / catalog / server /
 * host / recipe / API / engine / GitHub) stay in code, logs and the
 * debug-only harness, not on a user screen, in brand copy, or on a badge.
 */
class BrandCopyGuardTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private val banned = Regex(
        """\b(proven|github|catalogs?|api|server|host|recipe|endpoint|scraper|engine)\b""",
        RegexOption.IGNORE_CASE,
    )

    @Test
    fun `one brand name and clean brand copy`() {
        val props = Properties().apply {
            FileInputStream(File(repoRoot, "brand.properties")).use { load(it) }
        }
        assertEquals("Radd Stream", props.getProperty("identity.name")?.trim())
        assertEquals("Radd Stream", props.getProperty("identity.name.short")?.trim())
        val offenders = props.stringPropertyNames()
            .filter { it.startsWith("identity.") || it.startsWith("copy.") }
            .filter { key ->
                val value = props.getProperty(key).orEmpty()
                // Application id / version stamp are machine values, not copy.
                !key.contains("application.id") && !key.contains("version") &&
                    (banned.containsMatchIn(value) || value.contains("RADD Stream"))
            }
        assertEquals("brand copy carries internal words: $offenders", emptyList<String>(), offenders)
    }

    @Test
    fun `user screens carry no internal words`() {
        val uiDir = File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/ui")
        // Named, honest exceptions: the legal disclaimer verb, invisible
        // Settings search keywords, an art route, and the badge scrubber's
        // own pattern. Everything else is a regression.
        val allowed = setOf(
            "DisclaimerDialog.kt" to "\${Brand.name} doesn't own, host, upload or store any content — ",
            "SettingsScreen.kt" to "catalog",
            "SettingsScreen.kt" to "server",
            "CatalogImage.kt" to "/api/v1/art",
            // Debug-only harness behind the version tap, never a
            // normal viewer's screen (showDebugHarness gate).
            "SettingsScreen.kt" to "Force fail best host",
        )
        val literal = Regex(""""([^"\\]*(?:\\.[^"\\]*)*)"""")
        val offenders = mutableListOf<String>()
        uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                if (line.trimStart().startsWith("//") || line.trimStart().startsWith("*")) return@forEachIndexed
                if (line.contains("cleanQualityBadge") || line.contains("Regex(")) return@forEachIndexed
                literal.findAll(line).forEach { match ->
                    val text = match.groupValues[1]
                    if (banned.containsMatchIn(text) && (file.name to text) !in allowed) {
                        offenders += "${file.name}:${index + 1}: $text"
                    }
                }
            }
        }
        assertTrue("internal words on user screens:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `user strings carry no internal words outside debug and legal lines`() {
        val strings = File(repoRoot, "App/app/src/main/res/values/strings.xml")
        val offenders = strings.readLines().filter { line ->
            line.contains("<string") && banned.containsMatchIn(line) &&
                !line.contains("press_test_") && !line.contains("resolve_test_") &&
                !line.contains("actor_tmdb_attribution")
        }
        assertEquals("internal words in user strings: $offenders", emptyList<String>(), offenders)
    }

    @Test
    fun `panel served text is brand cleaned at decode`() {
        assertEquals("Radd Stream", PanelKnobs.brandCleanPanelText("RADD Stream", 40))
        assertEquals(
            "Movies, shows and live TV, in one place.",
            PanelKnobs.brandCleanPanelText("Deep water. One current.", 120),
        )
        assertEquals(
            "Welcome to Radd Stream — browse the library.",
            PanelKnobs.brandCleanPanelText("Welcome to RADD Stream — browse the catalog.", 120),
        )
        assertEquals(
            "1080p version ready",
            PanelKnobs.brandCleanPanelText("1080p proven host ready", 120),
        )
        assertEquals(
            "Connection is updating",
            PanelKnobs.brandCleanPanelText("Server is updating (build 3996)", 120),
        )
        assertEquals("", PanelKnobs.brandCleanPanelText("  ", 120))
        assertEquals("", PanelKnobs.brandCleanPanelText(null, 120))
    }

    @Test
    fun `quality badge and version line stay brand clean`() {
        assertEquals("1080p", cleanQualityBadge("1080p proven"))
        assertEquals("720p", cleanQualityBadge("720p verified"))
        assertNull(cleanQualityBadge("proven"))
        assertNull(cleanQualityBadge("  "))
        assertEquals("Radd Stream \u2022 Version 0.1.0 \u2022 Build 4625", aboutVersionLine("0.1.0", 4625))
    }
}
