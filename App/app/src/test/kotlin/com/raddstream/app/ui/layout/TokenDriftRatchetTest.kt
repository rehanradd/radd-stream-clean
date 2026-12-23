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
 * Help joined 23 Dec 2026 (designer Help shapes, base 8ed8be6): its
 * drift was 16, the three numeric shape literals became Shape tokens,
 * so the honest locked baseline was 13. The Help drift remainder then
 * moved its ten exact spacing literals onto Space tokens (Sm/Gutter/
 * Md/Lg/Step20/Xxs, same values, zero visual change), so the baseline
 * was 3 — the raw size literals left (row min height, icon tile, icon).
 * The Help size pass then gave those three true semantic owners
 * (RaddTokens.Size.RowMinHeight/IconTile/Icon, exact 56/40/24dp), so
 * the baseline is 0: the only raw literal left is the sanctioned
 * 48dp dialog touch target, which this count exempts by value.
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
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt" to 163,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt" to 20,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt" to 31,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HelpScreen.kt" to 0,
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
