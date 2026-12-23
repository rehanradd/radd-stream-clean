package com.raddstream.app.tooling

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a stored total is allowed to be called.
 *
 * `GET /api/v1/stats` answers the ledger's own counts, and the live deployment proves those counts
 * are not a browsable catalog: `posts: 116922` while the projection holds `13342` works flagged
 * `is_18_plus`, every one of which `/api/v1/posts` refuses in its own SQL. `sources` counts stored
 * link rows, dead included. So a screen that labels those numbers "Titles", "Streams" or "N
 * catalog titles available" is promising content the app is forbidden to show — and no client-side
 * filter can repair it, because the rows being hidden are precisely the ones we cannot count.
 *
 * The fix is to print no stored total at all (the old wording owner was
 * deleted as dead code, Lane5b 23 Dec 2026) plus this scan. The positive
 * controls are the load-bearing part: a test that only asserts a phrase is
 * absent is green when a file is renamed, when the stats block is deleted, and when the whole
 * screen stops showing numbers at all. Every refusal below is paired with a fact that must still
 * be present.
 */
class StatsHonestyTest {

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

    private val settingsScreen = source(
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SettingsScreen.kt",
    )
    private val setupViewModel = source(
        "App/app/src/main/kotlin/com/raddstream/app/viewmodel/SetupViewModel.kt",
    )
    private val settingsViewModel = source(
        "App/app/src/main/kotlin/com/raddstream/app/viewmodel/SettingsViewModel.kt",
    )

    /**
     * The connection notice is gone: a first-run or Settings connection
     * success no longer prints the server's stored count at all. The
     * direction problem it was written to guard (2026-10-28 measured
     * `stats.posts` as the LARGER number, 2026-10-29 as the SMALLER one)
     * is solved by not printing the number — a viewer is told they are
     * connected, and nothing else.
     */
    @Test
    fun `connection success prints no stored count`() {
        assertFalse(
            "the dead stored-total wording owner must not come back",
            File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/viewmodel/CatalogScale.kt").exists(),
        )
        assertTrue(
            "setup says only that the viewer is ready",
            setupViewModel.readText().contains("\"Connected — you're ready to watch.\""),
        )
        assertTrue(
            "settings says only that it is connected, with no internal labels",
            settingsViewModel.readText().contains("\"Connected.\""),
        )
        assertFalse(
            "settings must not name the catalog on connection success",
            settingsViewModel.readText().contains("Connected to your catalog."),
        )
        for (file in listOf(setupViewModel, settingsViewModel)) {
            assertFalse(
                "${file.name} must not print a stored count on success",
                file.readText().contains("connectionNotice"),
            )
        }
    }

    // ── the surfaces, which must actually speak with that one owner ───────────

    @Test
    fun `no stats surface calls a stored total a title or a stream`() {
        val forbidden = listOf("catalog titles available", "label = \"Titles\"", "\"Streams\"")
        for (file in listOf(settingsScreen, setupViewModel, settingsViewModel)) {
            val code = file.readText()
            forbidden.forEach { phrase ->
                assertFalse("${file.name} still says $phrase", code.contains(phrase))
            }
        }
    }

    /**
     * Session 63 removed the stored totals from Settings outright, so the Settings half of this
     * test is now a negative: the screen must not paint a stored count at all, and neither
     * connection success prints one either.
     */
    @Test
    fun `no connection success prints a stored count and Settings shows no stored totals`() {
        // Positive controls: the refusal above would also pass on a file that renders nothing.
        assertFalse(
            "Session 63 removed the raw counts from Settings — they must not creep back",
            settingsScreen.readText().contains("stats.posts"),
        )
        assertFalse(settingsScreen.readText().contains("CatalogScale"))
        assertFalse(settingsScreen.readText().contains("Works stored"))
        assertFalse(settingsScreen.readText().contains("Links stored"))
        assertFalse(
            "setup must not print a stored count on success",
            setupViewModel.readText().contains("connectionNotice"),
        )
        assertFalse(
            "so must the settings connection test",
            settingsViewModel.readText().contains("connectionNotice"),
        )
    }

    @Test
    fun `the wire model still carries the counts this screen is not allowed to overclaim`() {
        // A guard against the easy wrong fix: deleting the field, or trusting `active_sources`
        // because it sounds like a live count. The projection tally is not adult-scoped on either
        // path of the endpoint (App/AGENTS.md §5), so no field here may be renamed into a promise.
        val models = source("App/app/src/main/kotlin/com/raddstream/app/network/models/Models.kt")
            .readText()

        assertTrue(models.contains("val posts: Int = 0"))
        assertTrue(models.contains("val releases: Int = 0"))
        assertTrue(models.contains("val sources: Int = 0"))
        assertFalse(
            "the wire type keeps the server's name for the number",
            models.contains("val browsableTitles"),
        )
    }
}
