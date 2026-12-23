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
 * Detail dropped 163 -> 122 on 23 Dec 2026: its 41 radius/icon/stroke
 * literals moved to exact-value RaddTokens Shape/Icon/Stroke tokens
 * (no visual change, no new token-exempt lines, poster width/radius
 * and meta cap unchanged). Detail then dropped 122 -> 29: its 93
 * spacing literals (padding/Spacer/spacedBy/PaddingValues and the
 * detailContentPadding defaults) moved to the existing exact-value
 * RaddTokens Space tokens (Micro 2, Xs 4, Xxs 6, Sm 8, Md 12, Lg and
 * Gutter 16, Step20 20, Xl 24; no visual change, no new token-exempt
 * lines, poster 140dp width/radius and meta cap unchanged). The
 * remaining 29 are component/geometry literals (sizes, hero heights,
 * non-grid 10/14/28/56/64dp padding) for later slices. Detail then
 * dropped 29 -> 21: 8 geometry literals whose exact value already
 * exists in a RaddTokens scale moved over (spinner sizes 16/18/20 to
 * Icon Xs/Sm/Md, watched-badge disc 24 to Space.Xl, live dot 8 to
 * Space.Sm, download bar height 4 to Space.Xs, recommended-row
 * shadow 8 to Elevation.Card; no visual change, no new tokens, no
 * new token-exempt lines). Detail then dropped 21 -> 12: its 9
 * component-geometry literals moved to new exact-value semantic
 * RaddTokens Component tokens (trailer/backdrop hero min heights
 * 272/224, hero bottom scrims 160/220, hero top scrim 120, top-bar
 * glass disc 36, error-row poster width 72, primary-action button
 * min-height 56 x2; no visual change, no new token-exempt lines,
 * poster 140dp width/radius and meta cap unchanged). Detail then
 * dropped 12 -> 0: its last 12 non-grid padding literals moved to
 * exact-value role-named RaddTokens Component padding tokens
 * (poster-header top clearance 64 x3 shared, sticky-actions stuck
 * top padding 56 and trailer-button top offset 56 separate,
 * Play horizontal content padding 28, quality-row horizontal
 * padding 14 x3 shared and match-row horizontal padding 14
 * separate, season-selector vertical padding 10 and
 * audio/language-row vertical padding 10 separate; no Space
 * half-steps, no visual change, no new token-exempt lines, poster
 * 140dp width/radius, meta cap and jade unchanged). Detail is now
 * a hard zero gate like Home.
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
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt" to 65,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt" to 0,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt" to 20,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt" to 31,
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
