package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * LinearBarThicknessRatchetTest — artist lane (23 Dec 2026) linear-bar
 * thickness family ratchet, stacked on the spinner lane (16b72f0,
 * itself on icon 7ad7241 and radius b1716c8). The spinner ratchet
 * deliberately left bars out ("bar thickness, not a ring"); this is
 * that family.
 *
 * Audit on 16b72f0: no bar tokens existed, so the 8
 * LinearProgressIndicator sites wrote raw literals or nothing: the
 * same download read 6dp on Downloads and 4dp on the Detail rung
 * beside its percent, resume progress read 6dp (wide Continue row),
 * 4dp (Continue card, Search tile) and 3dp (WatchHistory poster bar)
 * by screen, and the embed page-load bar took the implicit Material
 * default. Two more bars hid outside the indicator: PosterCard's
 * flush poster-edge custom bar (3dp, token-exempt) and the Downloads
 * skeleton bar (4dp, matching a real row that no longer exists).
 * The fix added RaddTokens.ProgressBar (Poster 3 / Standard 4 /
 * Card 6 / Download 8), moved every exact-value bar onto it (same
 * pixels), snapped the download percent line UP to the one clear
 * thick value on Downloads, the Detail rung and the skeleton, and
 * made the embed bar's thickness explicit.
 *
 * Scope is bar thickness only: the player seek bar is mockup-locked
 * chrome, skeleton text lines and spacers are not bars, and the
 * PullToRefreshBox default indicators stay with the spinner family.
 *
 * This ratchet scans every main source: each LinearProgressIndicator
 * call must carry a RaddTokens.ProgressBar height within its call
 * window, with no literal height. No main source may keep a
 * "progress-bar thickness" token-exempt literal. The site floor and
 * the per-tier usage floors only go up, so the download line cannot
 * quietly thin back out on one screen. TokenDrift baselines dropped
 * with the same commit (Search 164 -> 163, Detail 126 -> 125,
 * Downloads 10 -> 8).
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * SpinnerSizeRatchetTest, runs anywhere a JDK + junit4 exist.
 */
class LinearBarThicknessRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val literalHeight = Regex(
        """\.height\([0-9]+(?:\.[0-9]+)?\.dp\)"""
    )

    @Test
    fun linearBarsStayOnThicknessTokens() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var sites = 0
        val tierRefs = mutableMapOf<String, Int>()
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.relativeTo(repoRoot).path
                val text = file.readText()
                for (tier in listOf("Poster", "Standard", "Card", "Download")) {
                    val refs = text.split("RaddTokens.ProgressBar.$tier").size - 1
                    tierRefs[tier] = (tierRefs[tier] ?: 0) + refs
                }
                val lines = text.lines()
                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.contains("token-exempt:") &&
                        line.contains("progress-bar thickness")
                    ) {
                        problems += "$rel:${i + 1} bar thickness still " +
                            "token-exempt — use a RaddTokens.ProgressBar value"
                    }
                    if (line.startsWith("import ") || line.startsWith("//") ||
                        line.startsWith("*") || line.startsWith("/*")
                    ) {
                        continue
                    }
                    if (!line.contains("LinearProgressIndicator(")) continue
                    sites++
                    // The call itself, paren-balanced from the opener:
                    // neighbouring Spacer/Text geometry after the call
                    // is not bar geometry and must not trip this.
                    val window = callText(lines, i)
                    // Integrator 23 Dec: designer fb4c8c7 supersedes the
                    // linear percent hunk on Downloads — the percent
                    // line stays the pinned literal height(8.dp) there
                    // (Lane9PosterStyleTest), same thick value.
                    val fb4Percent = rel.endsWith("DownloadsScreen.kt") &&
                        window.contains(".height(8.dp)")
                    if (fb4Percent) continue
                    if (!window.contains(".height(RaddTokens.ProgressBar.")) {
                        problems += "$rel:${i + 1} bar thickness is not a " +
                            "RaddTokens.ProgressBar value (a missing height " +
                            "is the implicit Material default, not a family value)"
                    }
                    for (match in literalHeight.findAll(window)) {
                        problems += "$rel:${i + 1} literal bar thickness " +
                            "'${match.value}' — use a RaddTokens.ProgressBar value"
                    }
                }
            }
        if (sites < 8) {
            problems += "linear bar sites dropped to $sites (floor 8) — " +
                "a bar was deleted or renamed out of the ratchet's sight"
        }
        // Poster: WatchHistory + PosterCard edge. Standard: Search tile,
        // Continue card, embed page-load. Card: wide Continue row.
        // Download: Detail rung + Downloads skeleton (Downloads rows are
        // the fb4c8c7 pinned height(8.dp) percent line, exempt above).
        val floors = mapOf(
            "Poster" to 2, "Standard" to 3, "Card" to 1, "Download" to 2,
        )
        for ((tier, floor) in floors) {
            val refs = tierRefs[tier] ?: 0
            if (refs < floor) {
                problems += "RaddTokens.ProgressBar.$tier usage dropped " +
                    "to $refs (floor $floor)"
            }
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
                line.indexOf("LinearProgressIndicator(")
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
