package com.raddstream.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * TypeScaleTest — guards the M3 type scale on the JVM (A4-F7).
 *
 * Plain JUnit4, no Robolectric, no Android runtime: like
 * [com.raddstream.app.ui.layout.CardGeometryTest] it reads the sources from
 * disk and inspects them, so it runs anywhere a JDK + junit4 exist and it
 * fails in CI rather than on a phone nobody has here.
 *
 * Why a source scan and not a layout assertion: a 13sp label and a 14sp
 * label look identical in a screenshot diff at a glance, and the drift
 * re-enters one `brandSp(15)` at a time. The only honest gate is the one
 * that refuses the off-scale value at the call site.
 *
 * It fails when:
 *  1. a `brandSp(13)`, `brandSp(15)` or `brandSp(18)` call survives anywhere
 *     in `ui/` — those sizes are off the M3 scale (Type.kt: "off-scale sizes
 *     such as 13, 15, 18 are non-conformant") — except exactly one
 *     Detail v8 exact mockup sizes in DetailScreen.kt only, pinned
 *     at their exact counts (13x brandSp(13), 1x brandSp(15) Play
 *     label, 13x brandSp(18) line heights) and HomeScreen.kt's
 *     Search label line height (1x brandSp(13) under the mockup
 *     11.5sp label, 557a73a8) — visual exact wins, and any NEW
 *     off-scale call there still fails;
 *  2. the Downloads empty state goes back to a fixed-height box — Robo v7
 *     (v7-11.png) caught the 240dp box half-cutting the "Find something to
 *     download" pill, because EmptyState's fillScreen padding left 176dp of
 *     room for ~206dp of content.
 */
class TypeScaleTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val uiDir: File get() = File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/ui")

    private val downloadsPath =
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt"

    /** Every UI source, comments already stripped so prose about a number is not read as the number. */
    private fun sourcesByPath(): Map<String, String> =
        uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate {
                val prefix = repoRoot.absolutePath.replace(File.separatorChar, '/') + "/"
                val path = it.absolutePath.replace(File.separatorChar, '/')
                val rel = if (path.startsWith(prefix)) path.removePrefix(prefix) else path
                rel to it.readText().withoutComments()
            }

    // ── 1. no off-scale type size ────────────────────────────────────────────
    @Test
    fun noOffScaleBrandSpSizes() {
        // Detail v8 + Home v4 exact mockup: those screens' off-scale
        // sizes are the mockup's own, pinned at exact counts so the
        // visual stays exact and no new off-scale call sneaks in.
        // Everywhere else 13/15/18 is still an offender.
        val offenders = sourcesByPath()
            .flatMap { (path, body) ->
                val sizes = Regex("""brandSp\(\s*(13|15|18)\s*\)""").findAll(body)
                    .map { it.groupValues[1] }.toList()
                val excess = if (path.endsWith("ui/theme/Type.kt")) {
                    emptyList()
                } else if (path.endsWith("ui/screens/DetailScreen.kt")) {
                    val allowed = mapOf("13" to 14, "15" to 1, "18" to 15) // Detail dropdown row
                    allowed.flatMap { (size, max) ->
                        List(maxOf(0, sizes.count { it == size } - max)) { size }
                    }
                } else if (path.endsWith("ui/screens/ProfileScreen.kt") ||
                    path.endsWith("ui/screens/SettingsScreen.kt")
                ) {
                    // Compact Me/Settings (25 Dec): the one row-title
                    // style is label 15sp/19, pinned at exactly one
                    // call per screen; any new 13/15/18 still fails.
                    val allowed = mapOf("13" to 0, "15" to 1, "18" to 0)
                    allowed.flatMap { (size, max) ->
                        List(maxOf(0, sizes.count { it == size } - max)) { size }
                    }
                } else if (path.endsWith("ui/screens/HomeScreen.kt")) {
                    // Search label mockup: brandSp(11.5) / lineHeight 13.
                    // Family: tabs13 + category13, section15 x2.
                    val allowed = mapOf("13" to 2, "15" to 2, "18" to 0)
                    allowed.flatMap { (size, max) ->
                        List(maxOf(0, sizes.count { it == size } - max)) { size }
                    }
                } else if (path.endsWith("ui/screens/SearchScreen.kt")) {
                    val allowed = mapOf("13" to 1, "15" to 0, "18" to 0)
                    allowed.flatMap { (size, max) ->
                        List(maxOf(0, sizes.count { it == size } - max)) { size }
                    }
                } else if (path.endsWith("ui/screens/LiveTvScreen.kt")) {
                    // Family section title 15sp, pinned one call.
                    val allowed = mapOf("13" to 0, "15" to 1, "18" to 0)
                    allowed.flatMap { (size, max) ->
                        List(maxOf(0, sizes.count { it == size } - max)) { size }
                    }
                } else {
                    sizes
                }
                excess.map { path }
            }
            .sorted()
        assertEquals(
            "an off-scale type size survived — 13, 15 and 18 are not on the M3 scale " +
                "(Type.kt). Move to 12, 14 or 16 and keep one size per role " +
                "(DetailScreen.kt exact-mockup counts 13x13, 1x15, 13x18; " +
                "Profile/Settings row-title 1x15 each; " +
                "HomeScreen.kt Search lineHeight 1x13)",
            emptyList<String>(),
            offenders,
        )
        // Show the scan reads what it claims to read: brandSp call sites exist,
        // so a future refactor that drops brandSp entirely fails loudly here
        // instead of passing over nothing.
        val calls = sourcesByPath().values.sumOf { Regex("""brandSp\(""").findAll(it).count() }
        assertTrue(
            "the brandSp scan found $calls call sites; if that ever drops to 0 this test " +
                "passes over nothing",
            calls >= 50,
        )
    }

    @Test
    fun interVariableWeightsAreMapped() {
        val type = sourcesByPath().entries.first { it.key.endsWith("ui/theme/Type.kt") }.value
        listOf("Normal", "Medium", "SemiBold", "Bold", "ExtraBold").forEach {
            assertTrue("Inter weight $it is not registered", type.contains("FontWeight.$it"))
        }
        assertTrue(
            "variable Inter must set the wght axis per entry",
            type.contains("FontVariation.weight(weight.weight)"),
        )
        assertTrue(
            "variable axes need the API 26 guard",
            type.contains("Build.VERSION_CODES.O"),
        )
    }

    @Test
    fun mobileScaleStaysPhoneSized() {
        val type = sourcesByPath().entries.first { it.key.endsWith("ui/theme/Type.kt") }.value
        listOf(40, 32, 28, 24, 22, 20, 17, 15, 13).forEach {
            assertTrue("mobile size $it missing", type.contains("brandSp($it)"))
        }
        listOf(57, 45, 36).forEach {
            assertTrue("website size $it is back", !type.contains("brandSp($it)"))
        }
    }

    // ── 2. the Downloads empty state wraps its content ──────────────────────
    @Test
    fun downloadsEmptyStateWrapsItsContent() {
        val body = sourcesByPath().getValue(downloadsPath)
        assertTrue(
            "the Downloads empty state must not sit in a fixed-height box again — " +
                "the 240dp box half-cut the pill in Robo v7 (v7-11.png)",
            !Regex("""height\(\s*240\s*\.dp""").containsMatchIn(body),
        )
        assertTrue(
            "the Downloads empty state must wrap its own content (fillScreen = false, " +
                "the F5 My List pattern), or the pill clips again on a short viewport",
            Regex("""fillScreen\s*=\s*false""").containsMatchIn(body),
        )
        assertTrue(
            "the Downloads empty-state copy is gone — the pins above would pass over nothing",
            body.contains("Nothing downloaded yet"),
        )
    }

    private fun String.withoutComments(): String =
        Regex("""/\*[\s\S]*?\*/""").replace(Regex("""//[^\n]*""").replace(this, ""), "")
}
