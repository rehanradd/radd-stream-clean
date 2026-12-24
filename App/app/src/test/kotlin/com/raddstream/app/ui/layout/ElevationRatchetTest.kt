package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ElevationRatchetTest — artist lane (23 Dec 2026)
 * elevation/shadow family ratchet, stacked on the
 * border/stroke lane (49987d9, itself on skeleton/divider
 * 52b81c5, linear-bar 6b1f759, spinner 16b72f0, icon
 * 7ad7241, radius b1716c8).
 *
 * Audit on 49987d9: the 12 explicit elevation sites each
 * wrote a raw literal — selected tonal 2dp (quality rung,
 * region), pull disc 4dp tonal+shadow (Downloads), dialog
 * tonal 6dp x4 (PIN x2, disclaimer, contact), recommended
 * row shadow 8dp (Detail), flat 0dp arms, Live TV card
 * 0dp and its 18dp logo glow behind a token-exempt
 * comment — the floating bottom bar borrowed
 * RaddTokens.Space.Md (12dp) as its shadow, and the three
 * text shadows (poster Top-10 rank, detail hero title,
 * subtitle pill) each built their own Shadow(...).
 * RaddTokens.Elevation already existed but named an
 * aspirational scale (Card 8 / Sheet 16 / Dialog 24) no
 * screen read and no screen shipped. The fix renamed the
 * family to the shipped scale (None 0 / Selected 2 /
 * Raised 4 / Dialog 6 / Card 8 / FloatingBar 12 / Glow 18,
 * Sheet dropped unused) plus Elevation.TextShadow, and
 * moved every site onto it at the same pixels — no snap.
 * Poster tiles stay flat: no shadow on the art, the rank
 * numeral's text shadow is the one shadow a poster carries.
 *
 * Scope is explicit elevation/shadow literals only.
 * Implicit Material defaults are inventory, not literals,
 * and stay Material's until a lane verifies the shipped
 * defaults on device: AlertDialog x10, ModalBottomSheet
 * x4, DropdownMenu x3, Card x3 implicit (Live TV explicit
 * None), Snackbar via RaddSnackbarHost. Colour/alpha of
 * the glow stays per surface; subtitle ASS shadowDepth is
 * parsed file data, not a design token.
 *
 * This ratchet scans every main source: each
 * tonalElevation/shadowElevation/defaultElevation/
 * .shadow(elevation = site must read a RaddTokens.Elevation
 * value with no literal dp and no borrowed Space token; no
 * raw Shadow( construction may regrow outside the token
 * file; no logo-glow token-exempt literal may return. The
 * site floor and per-token usage floors only go up.
 * TokenDrift baselines dropped with the same commit
 * (Detail 122 -> 121, Downloads 8 -> 6).
 *
 * Plain JUnit4, no Robolectric: reads sources from disk
 * like BorderStrokeRatchetTest, runs anywhere a JDK +
 * junit4 exist.
 */
class ElevationRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val literalElevation = Regex(
        """(?:tonalElevation|shadowElevation|defaultElevation|""" +
            """pressedElevation|hoveredElevation|focusedElevation|""" +
            """draggedElevation|disabledElevation|elevation)\s*=\s*""" +
            """(?:if\s*\([^)]*\)\s*)?[0-9]+(?:\.[0-9]+)?\.dp"""
    )
    private val borrowedSpace = Regex(
        """(?:tonalElevation|shadowElevation|defaultElevation)\s*=\s*""" +
            """(?:if\s*\([^)]*\)\s*)?RaddTokens\.Space\."""
    )

    @Test
    fun elevationsAndShadowsStayOnTokens() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var sites = 0
        val tokenRefs = mutableMapOf<String, Int>()
        val tokens = listOf(
            "Elevation.None", "Elevation.Selected", "Elevation.Raised",
            "Elevation.Dialog", "Elevation.Card", "Elevation.FloatingBar",
            "Elevation.Glow", "Elevation.TextShadow.PosterRank",
            "Elevation.TextShadow.HeroTitle", "Elevation.TextShadow.Subtitle",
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
                        line.contains("logo-glow")
                    ) {
                        problems += "$rel:${i + 1} logo-glow shadow " +
                            "still token-exempt — use RaddTokens.Elevation.Glow"
                    }
                    if (line.startsWith("import ") || line.startsWith("//") ||
                        line.startsWith("*") || line.startsWith("/*")
                    ) {
                        continue
                    }
                    if (line.contains("Shadow(") &&
                        !line.contains("TextShadow")
                    ) {
                        problems += "$rel:${i + 1} raw Shadow( — " +
                            "use RaddTokens.Elevation.TextShadow"
                    }
                    for (match in literalElevation.findAll(line)) {
                        problems += "$rel:${i + 1} literal elevation " +
                            "'${match.value}' — use RaddTokens.Elevation"
                    }
                    for (match in borrowedSpace.findAll(line)) {
                        problems += "$rel:${i + 1} elevation borrows " +
                            "RaddTokens.Space — use RaddTokens.Elevation"
                    }
                    val isSite = listOf(
                        "tonalElevation =", "shadowElevation =",
                        "defaultElevation =", ".shadow(",
                    ).any { line.contains(it) }
                    if (isSite) {
                        sites++
                        val window = if (line.contains(".shadow(")) {
                            callText(lines, i, ".shadow(")
                        } else {
                            line
                        }
                        if (!window.contains("RaddTokens.Elevation.")) {
                            problems += "$rel:${i + 1} elevation site " +
                                "is not a RaddTokens.Elevation value"
                        }
                    }
                }
            }
        if (sites < 12) {
            problems += "elevation sites dropped to $sites (floor 12) — " +
                "a site was deleted or renamed out of the ratchet's sight"
        }
        // None: rung/region unselected + Detail plain + Live TV
        // card + flat bottom bar. Selected: rung + region. Raised:
        // Downloads tonal + shadow. Dialog: PIN x2 + disclaimer +
        // contact. Card/Glow/TextShadow x3: one each. FloatingBar:
        // no floor — the mockup bar is flat (557a73a8), token kept.
        val floors = mapOf(
            "Elevation.None" to 4,
            "Elevation.Selected" to 2,
            "Elevation.Raised" to 2,
            "Elevation.Dialog" to 4,
            "Elevation.Card" to 1,
            "Elevation.Glow" to 1,
            "Elevation.TextShadow.PosterRank" to 1,
            "Elevation.TextShadow.HeroTitle" to 1,
            "Elevation.TextShadow.Subtitle" to 1,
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
