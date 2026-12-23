package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * BorderStrokeRatchetTest — artist lane (23 Dec 2026)
 * border/stroke width family ratchet, stacked on the
 * skeleton/divider lane (52b81c5, itself on linear-bar 6b1f759,
 * spinner 16b72f0, icon 7ad7241, radius b1716c8).
 *
 * Audit on 52b81c5: the 32 `.border(...)` / `BorderStroke` sites
 * and the 2 `filterChipBorder` sites each wrote a raw width
 * literal — 1dp default, 1.5dp selected (Search pill/ring,
 * Settings chip), 2dp emphasis (poster focus, actor avatar,
 * selected VIP/region, player radio) — five of them behind
 * token-exempt comments ("hairline border", "focus-border
 * width", "hairline ring/rim"), and the two dp canvas strokes
 * wrote their own 0.75dp (hero indicator) and 2dp (welcome
 * arcs). The fix added RaddTokens.Border (Fine 0.75 / Hairline
 * 1 / Selected 1.5 / Emphasis 2) and moved every site onto it
 * at the same pixels — the family had not drifted, it was just
 * unnamed, so no snap.
 *
 * Scope is border/stroke WIDTH only: colour, alpha and shape
 * stay per surface (a literal corner radius inside a border
 * call is the radius family's business, not this ratchet's).
 * Px canvas art stays literal: aurora rings (1.5f px), subtitle
 * text outline (3f px), brand-mark proportional strokes.
 * Spinner strokes stay on RaddTokens.Spinner, divider
 * thickness on RaddTokens.Divider.Hairline.
 *
 * This ratchet scans every main source: each `.border(`,
 * `BorderStroke(` and `filterChipBorder(` call must carry a
 * RaddTokens.Border width inside its paren-balanced call window
 * and no literal dp width; no dp canvas `Stroke(width = N.dp)`
 * or `val stroke = N.dp` may regrow; no border/stroke
 * token-exempt literal may return. The site floor and the
 * per-token usage floors only go up. TokenDrift baselines
 * dropped with the same commit (Search 159 -> 154, Detail
 * 125 -> 122).
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * SkeletonDividerRatchetTest, runs anywhere a JDK + junit4
 * exist.
 */
class BorderStrokeRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val literalWidth = Regex(
        """(?:\.border\(|BorderStroke\(|width\s*=|borderWidth\s*=|""" +
            """selectedBorderWidth\s*=|if\s*\(selected\)\s*|else\s+)""" +
            """[0-9]+(?:\.[0-9]+)?\.dp"""
    )
    private val literalCanvasStroke = Regex(
        """(?:Stroke\(width\s*=|val stroke\s*=)\s*[0-9]+(?:\.[0-9]+)?\.dp"""
    )

    @Test
    fun bordersAndStrokesStayOnTokens() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var sites = 0
        val tokenRefs = mutableMapOf<String, Int>()
        val tokens = listOf(
            "Border.Fine", "Border.Hairline",
            "Border.Selected", "Border.Emphasis",
        )
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.relativeTo(repoRoot).path
                // The token file itself holds the literals by design.
                if (rel.endsWith("ui/theme/RaddTokens.kt")) return@forEach
                val text = file.readText()
                for (token in tokens) {
                    val refs = text.split("RaddTokens.$token").size - 1
                    tokenRefs[token] = (tokenRefs[token] ?: 0) + refs
                }
                val lines = text.lines()
                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.contains("token-exempt:") &&
                        (line.contains("hairline border") ||
                            line.contains("hairline stroke") ||
                            line.contains("hairline ring") ||
                            line.contains("hairline rim") ||
                            line.contains("focus-border"))
                    ) {
                        problems += "$rel:${i + 1} border/stroke " +
                            "still token-exempt — use a RaddTokens.Border value"
                    }
                    for (match in literalCanvasStroke.findAll(line)) {
                        problems += "$rel:${i + 1} literal canvas " +
                            "stroke '${match.value}' — use RaddTokens.Border"
                    }
                    if (line.startsWith("import ") || line.startsWith("//") ||
                        line.startsWith("*") || line.startsWith("/*")
                    ) {
                        continue
                    }
                    val opener = listOf(".border(", "BorderStroke(", "filterChipBorder(")
                        .firstOrNull { line.contains(it) } ?: continue
                    sites++
                    val window = callText(lines, i, opener)
                    if (!window.contains("RaddTokens.Border.")) {
                        problems += "$rel:${i + 1} $opener width is " +
                            "not a RaddTokens.Border value"
                    }
                    for (match in literalWidth.findAll(window)) {
                        problems += "$rel:${i + 1} literal border " +
                            "width '${match.value}' — use RaddTokens.Border"
                    }
                }
            }
        if (sites < 34) {
            problems += "border sites dropped to $sites (floor 34) — " +
                "a border was deleted or renamed out of the ratchet's sight"
        }
        // Hairline: 29 refs (incl. the unselected arm of the 3
        // selected conditionals). Selected: Search x2 + Settings
        // chip. Emphasis: poster focus, actor x2, player radio,
        // welcome arcs, selected arm x3. Fine: hero indicator.
        val floors = mapOf(
            "Border.Fine" to 1,
            "Border.Hairline" to 29,
            "Border.Selected" to 3,
            "Border.Emphasis" to 8,
        )
        for ((token, floor) in floors) {
            val refs = tokenRefs[token] ?: 0
            if (refs < floor) {
                problems += "RaddTokens.$token usage dropped " +
                    "to $refs (floor $floor)"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** Source text of the call opening on [startLine], paren-balanced. */
    private fun callText(lines: List<String>, startLine: Int, opener: String): String {
        val text = StringBuilder()
        var depth = 0
        var started = false
        var inString = false
        for (i in startLine until lines.size) {
            val line = lines[i]
            val from = if (i == startLine) line.indexOf(opener) else 0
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
