package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * IconSizeRatchetTest — artist lane (23 Dec 2026) icon-size family ratchet,
 * stacked on the radius lane (b1716c8).
 *
 * Audit on b1716c8: no icon-size tokens existed, so Home/Search/Detail/
 * Downloads wrote raw `.size(N.dp)` glyph literals (Home 3 token-exempt,
 * Search 11, Detail 19, Downloads 7) and the family had drifted — Detail's
 * Play and episode-download glyphs at an orphan 22dp, Search's fuzzy
 * empty-state glyph 40dp against Downloads' 32dp, and 48dp touch boxes
 * written as literals despite [com.raddstream.app.ui.theme.RaddTokens.Touch]
 * .MinTarget. The fix added RaddTokens.Icon (Micro 14 / Sm 16 / Md 18 /
 * Lg 20 / Standard 24 / Empty 32 / Hero 48), moved every exact-value glyph
 * onto it (same pixels), snapped the three drifted glyphs to the family
 * value (22 -> Standard, 40 -> Empty), and put the icon touch boxes on
 * Touch.MinTarget.
 *
 * What stays literal is deliberate art, marked `// token-exempt:` at its
 * site: Search's 64dp glyph in the 120dp no-matches ring and Downloads'
 * 40dp pause glyph in its 48dp target. Spinners, badge discs, logo caps
 * and other non-glyph geometry are not icon sizes and stay out of scope:
 * a literal `.size(N.dp)` only counts here when the nearest composable
 * opener above it (within 10 lines) is `Icon(`.
 *
 * This ratchet pins glyph literals at zero in the four screens, bans the
 * orphan 22dp outright, and floors the Icon-token usage per screen so the
 * family cannot silently slide back to literals. TokenDrift baselines
 * dropped with the same commit (Search 177 -> 166, Detail 153 -> 134,
 * Downloads 21 -> 14; Home stays 0).
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * RadiusTokenRatchetTest, runs anywhere a JDK + junit4 exist.
 */
class IconSizeRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    /** Screen file -> minimum RaddTokens.Icon usages. Only goes up. */
    private val iconTokenFloors = mapOf(
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt" to 3,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt" to 10,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt" to 20,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt" to 6,
    )

    private val literalSize = Regex("""\.size\(([0-9]+(?:\.[0-9]+)?)\.dp\)""")

    /** Openers that own a `.size(...)`: only `Icon(` makes it a glyph size. */
    private val openers = listOf(
        "Icon(", "CircularProgressIndicator(", "Box(", "Spacer(",
        "AsyncImage(", "IconButton(", "Image(",
    )

    /** Non-exempt literal glyph sizes: (line, value) per screen source. */
    private fun glyphLiterals(source: String): List<Pair<Int, String>> {
        val lines = source.lines()
        val found = mutableListOf<Pair<Int, String>>()
        for (i in lines.indices) {
            val line = lines[i]
            if (line.contains("token-exempt:")) continue
            for (match in literalSize.findAll(line)) {
                var nearest: String? = null
                for (j in i downTo maxOf(0, i - 10)) {
                    val segment =
                        if (j == i) lines[j].substring(0, match.range.first) else lines[j]
                    val hit = openers
                        .map { it to segment.lastIndexOf(it) }
                        .filter { it.second >= 0 }
                        .maxByOrNull { it.second }
                    if (hit != null) {
                        nearest = hit.first
                        break
                    }
                }
                if (nearest == "Icon(") found += (i + 1) to match.groupValues[1]
            }
        }
        return found
    }

    @Test
    fun iconGlyphsStayOnTokens() {
        val problems = mutableListOf<String>()
        for ((path, floor) in iconTokenFloors) {
            val file = File(repoRoot, path)
            assertTrue("ratchet scope file missing: $path", file.isFile)
            val source = file.readText()
            for ((line, value) in glyphLiterals(source)) {
                problems += "$path:$line literal icon size ${value}.dp — " +
                    "use a RaddTokens.Icon value or mark token-exempt with a reason"
            }
            if (source.contains(".size(22.dp)")) {
                problems += "$path: orphan 22dp size is back — the icon family " +
                    "is Micro/Sm/Md/Lg/Standard/Empty/Hero, never 22"
            }
            val tokens = source.split("RaddTokens.Icon.").size - 1
            if (tokens < floor) {
                problems += "$path: RaddTokens.Icon usage dropped to $tokens " +
                    "(floor $floor) — glyphs slid back to literals"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
