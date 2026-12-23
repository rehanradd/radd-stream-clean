package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * TokenDriftRatchetTest — Lane2b (23 Dec 2026) designer ratchet.
 *
 * Home already has a hard gate ([HomeSpacingTokenTest]: zero non-exempt
 * raw `.dp` spacing literals). Search/Detail/Downloads/Profile do not:
 * hundreds of raw literals accumulated there, so a spacing change means
 * hunting literals screen by screen. Mass-rewriting them in one commit
 * would churn every golden for no visual gain, so instead this ratchet
 * pins the current count per screen and only lets it move DOWN:
 *
 *  - count above baseline: the commit added token drift — use a
 *    [com.raddstream.app.ui.theme.RaddTokens] value, or mark the line
 *    `// token-exempt:` with the geometry reason (the Home rule).
 *  - count below baseline: good — lower the baseline in the same commit
 *    so the gain is locked in and cannot silently regress.
 *
 * Counting matches HomeSpacingTokenTest: code lines only (comments
 * stripped), `.dp` literals other than the sanctioned `0.dp`/`48.dp`,
 * on lines without `token-exempt:`. Baselines measured on main
 * d538c1d after the Lane2b chip/saved-filter fixes (Home drift is 0;
 * its 29 exempt exact-copy literals stay under the Home gate).
 * Artist lane 23 Dec 2026: Search 184 -> 177 and Detail 169 -> 153 after
 * the radius-family fix moved literal shapes onto RaddTokens.Shape
 * (see RadiusTokenRatchetTest); the spinner-family fix then moved
 * Search 166 -> 164, Detail 134 -> 126 and Downloads 14 -> 10 onto
 * RaddTokens.Spinner (see SpinnerSizeRatchetTest); the linear-bar
 * fix then moved Search 164 -> 163, Detail 126 -> 125 and
 * Downloads 10 -> 8 onto RaddTokens.ProgressBar (see
 * LinearBarThicknessRatchetTest); the skeleton/divider fix then
 * moved Search 163 -> 159 (filter-divider top paddings onto
 * Space.Xs, see SkeletonDividerRatchetTest); the border/stroke
 * fix then moved Search 159 -> 154 and Detail 125 -> 122 onto
 * RaddTokens.Border (see BorderStrokeRatchetTest); the
 * elevation/shadow fix then moved Detail 122 -> 121 and
 * Downloads 8 -> 6 onto RaddTokens.Elevation (see
 * ElevationRatchetTest); the spacing/padding fix then
 * moved Search 154 -> 38, its 116 padding/spacer/spacedBy
 * literals onto RaddTokens.Space (see
 * SpacingPaddingRatchetTest) — the 38 left are sizes and
 * geometry, not spacing; the Detail spacing/padding fix
 * then moved Detail 121 -> 16, its 105 literals onto
 * RaddTokens.Space (Step56/Step64 added) — the 16 left
 * sit outside the spacing-call scope (sizes, geometry,
 * helper defaults); the Profile spacing/padding fix
 * (stacked on Season 26178ec) then moved Profile
 * 36 -> 13, its 23 literals onto RaddTokens.Space (see
 * SpacingPaddingRatchetTest) — the 13 left are sizes,
 * shapes and height floors, not spacing; the Downloads
 * spacing/padding fix (stacked on Languages 62e27ac)
 * then moved Downloads 6 -> 2, four of its six spacing
 * literals onto RaddTokens.Space (the two 48dp spacers
 * are sanctioned by value here) — the 2 left are the
 * 40dp pull-refresh disc and the 72dp poster height.
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * HomeSpacingTokenTest, runs anywhere a JDK + junit4 exist.
 */
class TokenDriftRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    /** Screen file -> max non-exempt raw .dp literals allowed. Only goes down. */
    private val baselines = mapOf(
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt" to 0,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt" to 38,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt" to 16,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt" to 2,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt" to 13,
    )

    private val dpLiteral = Regex("""[0-9]+(?:\.[0-9]+)?\.dp""")
    private val allowedByValue = setOf("0.dp", "48.dp")

    private fun driftCount(source: String): Int {
        var count = 0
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
            count += dpLiteral.findAll(code.toString())
                .count { it.value !in allowedByValue }
        }
        return count
    }

    @Test
    fun tokenDriftOnlyMovesDown() {
        val problems = mutableListOf<String>()
        for ((path, baseline) in baselines) {
            val file = File(repoRoot, path)
            assertTrue("ratchet scope file missing: $path", file.isFile)
            val count = driftCount(file.readText())
            when {
                count > baseline -> problems +=
                    "$path: $count non-exempt raw .dp literals, baseline $baseline — " +
                        "use a RaddTokens value or mark token-exempt with a reason"
                count < baseline -> problems +=
                    "$path: drift dropped to $count (baseline $baseline) — " +
                        "lower the baseline in TokenDriftRatchetTest to lock the gain in"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
