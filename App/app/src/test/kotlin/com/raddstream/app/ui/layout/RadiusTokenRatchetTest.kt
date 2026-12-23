package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * RadiusTokenRatchetTest — artist lane (23 Dec 2026) radius-family ratchet.
 *
 * Audit on main d896521: Home and Downloads already draw every corner from
 * [com.raddstream.app.ui.theme.RaddTokens.Shape] (zero literal shapes),
 * while Search carried 17 literal `RoundedCornerShape(...)` sites and
 * Detail 17 with no Shape token at all — so a radius change meant hunting
 * literals screen by screen, and three thumbs had drifted off the family
 * value (Search result thumb 6dp, Search Continue thumb Shape.Input 12dp,
 * live-channel logo tile 10dp; the thumb family is Shape.Thumb 8dp in
 * Detail/Downloads/Home's Continue row). The fix moved every card / poster /
 * input / chip / pill site onto its semantic Shape token (same pixels) and
 * the three drifted thumbs onto Shape.Thumb.
 *
 * What stays literal is small geometry with no token: skeleton text bars
 * (2/4dp, one 8dp refreshing bar), the sheet drag handle (2dp = half its
 * 4dp height), the pinned "All" chip (4dp, documented sharp like Home),
 * and Detail's "Next" badge (4dp). This ratchet pins that remainder per
 * screen and only lets it move DOWN, and bans any new literal radius
 * above 8dp (or percent form) in these four screens: poster/card/input/
 * group/pill corners are tokens, never literals. A genuine geometry
 * exception marks its line `// token-exempt:` with the reason, the same
 * escape hatch [TokenDriftRatchetTest] uses.
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * TokenDriftRatchetTest, runs anywhere a JDK + junit4 exist.
 */
class RadiusTokenRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    /** Screen file -> max non-exempt literal RoundedCornerShape sites. Only goes down. */
    private val baselines = mapOf(
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt" to 0,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt" to 9,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt" to 1,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt" to 0,
    )

    /** Literal shape with its value: group 1 = number, group 2 = ".dp" or empty (percent). */
    private val literalShape = Regex("""RoundedCornerShape\(\s*([0-9]+(?:\.[0-9]+)?)(\.dp)?\s*\)""")

    /** Code lines only (comments stripped), token-exempt lines skipped. */
    private fun literalShapes(source: String): List<Pair<Double, Boolean>> {
        val found = mutableListOf<Pair<Double, Boolean>>()
        var inBlock = false
        for (raw in source.lines()) {
            val code = StringBuilder()
            var i = 0
            while (i < raw.length) {
                if (inBlock) {
                    val end = raw.indexOf("*/", i)
                    if (end == -1) {
                        i = raw.length
                    } else {
                        inBlock = false
                        i = end + 2
                    }
                } else if (raw.startsWith("/*", i)) {
                    inBlock = true
                    i += 2
                } else if (raw.startsWith("//", i)) {
                    break
                } else {
                    code.append(raw[i])
                    i++
                }
            }
            if (raw.contains("token-exempt:")) continue
            for (match in literalShape.findAll(code.toString())) {
                found += match.groupValues[1].toDouble() to (match.groupValues[2] == ".dp")
            }
        }
        return found
    }

    @Test
    fun radiusLiteralsOnlyMoveDown() {
        val problems = mutableListOf<String>()
        for ((path, baseline) in baselines) {
            val file = File(repoRoot, path)
            assertTrue("ratchet scope file missing: $path", file.isFile)
            val shapes = literalShapes(file.readText())
            when {
                shapes.size > baseline -> problems +=
                    "$path: ${shapes.size} literal RoundedCornerShape sites, baseline $baseline — " +
                        "use a RaddTokens.Shape value or mark token-exempt with a reason"
                shapes.size < baseline -> problems +=
                    "$path: literal shapes dropped to ${shapes.size} (baseline $baseline) — " +
                        "lower the baseline in RadiusTokenRatchetTest to lock the gain in"
            }
            for ((value, isDp) in shapes) {
                if (!isDp || value > 8.0) {
                    problems +=
                        "$path: literal radius ${value}${if (isDp) ".dp" else "%"} — " +
                            "poster/card/input/group/pill corners are RaddTokens.Shape tokens"
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun posterAndThumbCornersStayOnTheirTokens() {
        val detail = File(
            repoRoot,
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        ).readText()
        val search = File(
            repoRoot,
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        // Detail header poster: clip + border both Shape.Poster (16dp).
        assertTrue(
            "Detail poster clip/border must stay on Shape.Poster",
            detail.split("RaddTokens.Shape.Poster").size - 1 >= 2,
        )
        // Search thumbs: result row, discovery skeleton, live-channel
        // logo tile — Shape.Thumb (8dp). Continue row is a 72dp poster
        // under the lane9 tier rule on main (155cd1b), so Shape.Poster;
        // integrator kept lane9 over the older radius-branch Thumb there.
        assertTrue(
            "Search thumbs must stay on Shape.Thumb",
            search.split("RaddTokens.Shape.Thumb").size - 1 >= 3,
        )
        assertTrue(
            "Search Continue 72dp poster must stay on Shape.Poster (lane9)",
            search.split("RaddTokens.Shape.Poster").size - 1 >= 1,
        )
    }
}
