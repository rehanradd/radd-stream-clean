package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SpinnerSizeRatchetTest — artist lane (23 Dec 2026) spinner-size family
 * ratchet, stacked on the icon lane (7ad7241, itself on radius b1716c8).
 *
 * Audit on 7ad7241: no spinner tokens existed, so the 19
 * CircularProgressIndicator sites in main wrote raw literals or nothing:
 * Detail's download pill spun 16dp while preparing and 18dp while
 * downloading (the same morph, two sizes), Setup sized its ring by
 * `.height(18.dp)` only, four page waits (MainActivity splash, Detail
 * backdrop, LocalFiles, WatchHistory) took the implicit Material
 * default, the player's finding ring borrowed RaddTokens.Touch.MinTarget
 * as a diameter, and strokes drifted 2 / 2.5 / 3dp with no named rule.
 * The fix added RaddTokens.Spinner (Inline 18 / Primary 20 / Standard
 * 24 / Pull 28 / Append 32 / Page 48, strokes 2 / 2.5 / 3), moved every
 * exact-value ring onto it (same pixels), and snapped the drifted ones
 * to the family value (16 -> Inline, height-only -> Inline square,
 * implicit default and Touch.MinTarget -> Page).
 *
 * Scope is the circular ring family only: LinearProgressIndicator bars
 * (bar thickness, not a ring), the PullToRefreshBox default indicators
 * and PlayerChrome's semantics-only CenterSpinner (no ring painted, by
 * the zero-centre mockup rule) stay out.
 *
 * This ratchet scans every main source: each CircularProgressIndicator
 * call must carry a RaddTokens.Spinner size and stroke within its call
 * window, with no literal size/height/stroke and no Touch token. The
 * site and token floors only go up. TokenDrift baselines dropped with
 * the same commit (Search 166 -> 164, Detail 134 -> 126, Downloads
 * 14 -> 10).
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * IconSizeRatchetTest, runs anywhere a JDK + junit4 exist.
 */
class SpinnerSizeRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val literalRing = Regex(
        """\.(size|height|width)\([0-9]+(?:\.[0-9]+)?\.dp\)|strokeWidth\s*=\s*[0-9]+(?:\.[0-9]+)?\.dp"""
    )

    @Test
    fun spinnerRingsStayOnTokens() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var sites = 0
        var tokenRefs = 0
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.relativeTo(repoRoot).path
                val lines = file.readLines()
                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.startsWith("import ") || line.startsWith("//") ||
                        line.startsWith("*") || line.startsWith("/*")
                    ) {
                        continue
                    }
                    if (!line.contains("CircularProgressIndicator(")) continue
                    sites++
                    // The call itself, paren-balanced from the opener:
                    // neighbouring Spacer/Icon geometry after the call
                    // is not spinner geometry and must not trip this.
                    val window = callText(lines, i)
                    tokenRefs += window.split("RaddTokens.Spinner.").size - 1
                    if (window.contains("CircularProgressIndicator()")) {
                        problems += "$rel:${i + 1} bare CircularProgressIndicator() — " +
                            "the implicit Material default is not a family size; " +
                            "use RaddTokens.Spinner.Page"
                    }
                    if (!window.contains(".size(RaddTokens.Spinner.")) {
                        problems += "$rel:${i + 1} spinner size is not a " +
                            "RaddTokens.Spinner value"
                    }
                    if (!window.contains("strokeWidth = RaddTokens.Spinner.")) {
                        problems += "$rel:${i + 1} spinner stroke is not a " +
                            "RaddTokens.Spinner value"
                    }
                    for (match in literalRing.findAll(window)) {
                        problems += "$rel:${i + 1} literal spinner geometry " +
                            "'${match.value}' — use a RaddTokens.Spinner value"
                    }
                    if (window.contains("RaddTokens.Touch.")) {
                        problems += "$rel:${i + 1} spinner sized from a Touch " +
                            "token — a touch target is not a ring diameter"
                    }
                }
            }
        if (sites < 19) {
            problems += "spinner sites dropped to $sites (floor 19) — " +
                "a ring was deleted or renamed out of the ratchet's sight"
        }
        if (tokenRefs < 38) {
            problems += "RaddTokens.Spinner usage dropped to $tokenRefs " +
                "(floor 38 = size + stroke at 19 sites)"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** Source text of the call opening on [startLine], paren-balanced. */
    private fun callText(lines: List<String>, startLine: Int): String {
        val text = StringBuilder()
        var depth = 0
        var started = false
        var inString = false
        for (i in startLine until lines.size) {
            val line = lines[i]
            val from = if (i == startLine) {
                line.indexOf("CircularProgressIndicator(")
            } else {
                0
            }
            for (j in from until line.length) {
                val c = line[j]
                text.append(c)
                when {
                    inString -> if (c == '"' && line[j - 1] != '\\') inString = false
                    c == '"' -> inString = true
                    c == '(' -> {
                        depth++
                        started = true
                    }
                    c == ')' -> depth--
                }
                if (started && depth == 0) return text.toString()
            }
            text.append('\n')
        }
        return text.toString()
    }
}
