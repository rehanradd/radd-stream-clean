package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SpacingPaddingRatchetTest — artist lane (23 Dec 2026)
 * spacing/padding family ratchet, stacked on the alpha
 * other-6 fix (0ea6c32, itself on theme 0ee1592).
 *
 * Audit on 0ea6c32, spacing literals only — a `.dp`
 * literal inside `.padding(...)`, `PaddingValues(...)`,
 * `Arrangement.spacedBy(...)` or a `Spacer(...)` size,
 * 0.dp exempt, comments/strings stripped, nested calls
 * counted once: 899 in main sources. SearchScreen was
 * the largest coherent non-player screen at 116
 * (padding 39, Spacer 36, spacedBy 23, PaddingValues
 * 18; 8dp x39, 12dp x20, 16dp x19, 4dp x19, 6dp x7,
 * 24dp x5, 20/28dp x2, 2/10/14dp x1), ahead of Detail
 * 105, mockup-locked PlayerSheets 98 and CommonUi 69.
 * Sizes/geometry (`.size`, `.height` outside a Spacer,
 * widths, offsets) are not spacing and are not counted
 * here; TokenDriftRatchetTest still pins those.
 *
 * Bounded fix: all 116 Search literals moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — Gutter/RailGap/SectionGap job tokens are
 * never borrowed for a different job. The scale gained
 * the three half-steps Search shipped unnamed: Step10,
 * Step14, Step28 (Step20/Step48 precedent).
 *
 * This ratchet scans every main source: SearchScreen
 * must stay at zero raw spacing literals; everywhere
 * else the remaining count is pinned exactly at the
 * inventoried ceiling (783 = other screens 401, player
 * 242 incl. SubtitleOffsetSheet 16, components 122,
 * other 17, theme 1 — RaddMark's 9dp brand-row gap) so it can only move down — a lane that
 * fixes another screen lowers the pin in the same
 * commit, and any new spacing literal anywhere fails.
 * Player chrome is mockup-locked and moves only with
 * its mockup proof. Search token-ref floors only go up.
 *
 * Plain JUnit4, no Robolectric: reads sources from disk
 * like AlphaOpacityRatchetTest, runs anywhere a JDK +
 * junit4 exist.
 */
class SpacingPaddingRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val spacingCall = Regex(
        """(\.padding|PaddingValues|Arrangement\.spacedBy|Spacer)\s*\("""
    )
    private val dpLiteral = Regex("""\b[0-9]+(?:\.[0-9]+)?\.dp\b""")

    /** Blank comments and strings, keeping offsets and newlines. */
    private fun stripped(text: String): String {
        val out = text.toCharArray()
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("//", i) -> {
                    while (i < text.length && text[i] != '\n') {
                        out[i] = ' '
                        i++
                    }
                }
                text.startsWith("/*", i) -> {
                    out[i] = ' '
                    out[i + 1] = ' '
                    i += 2
                    while (i < text.length && !text.startsWith("*/", i)) {
                        if (text[i] != '\n') out[i] = ' '
                        i++
                    }
                    if (i < text.length) {
                        out[i] = ' '
                        out[i + 1] = ' '
                        i += 2
                    }
                }
                text.startsWith("\"\"\"", i) -> {
                    i += 3
                    while (i < text.length && !text.startsWith("\"\"\"", i)) {
                        if (text[i] != '\n') out[i] = ' '
                        i++
                    }
                    i = minOf(i + 3, text.length)
                }
                text[i] == '"' -> {
                    i++
                    while (i < text.length && text[i] != '"' && text[i] != '\n') {
                        if (text[i] == '\\') {
                            out[i] = ' '
                            i++
                        }
                        if (i < text.length && text[i] != '\n') out[i] = ' '
                        i++
                    }
                    i++
                }
                text[i] == '\'' -> {
                    // Char literal: skip to its closing quote so a
                    // '"' inside it cannot open a string state.
                    var j = i + 1
                    if (j < text.length && text[j] == '\\') j++
                    j++
                    if (j < text.length && text[j] == '\'') {
                        for (k in i..j) out[k] = ' '
                        i = j + 1
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return String(out)
    }

    /** Offsets of raw spacing literals in one source file. */
    private fun spacingLiteralOffsets(text: String): Set<Int> {
        val clean = stripped(text)
        val offsets = mutableSetOf<Int>()
        for (call in spacingCall.findAll(clean)) {
            val open = clean.indexOf('(', call.range.first)
            var depth = 0
            var i = open
            while (i < clean.length) {
                when (clean[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                i++
            }
            val args = clean.substring(open + 1, minOf(i, clean.length))
            for (literal in dpLiteral.findAll(args)) {
                if (literal.value == "0.dp") continue
                val offset = open + 1 + literal.range.first
                val lineStart = text.lastIndexOf('\n', offset) + 1
                val lineEnd = text.indexOf('\n', offset)
                    .let { if (it == -1) text.length else it }
                if (text.substring(lineStart, lineEnd)
                        .contains("token-exempt:")
                ) {
                    continue
                }
                offsets += offset
            }
        }
        return offsets
    }

    @Test
    fun searchSpacingStaysOnTokensAndRestOnlyShrinks() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var remaining = 0
        var searchText = ""
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.relativeTo(repoRoot).path
                // The token file itself holds the literals by design.
                if (rel.endsWith("ui/theme/RaddTokens.kt")) return@forEach
                val text = file.readText()
                val hits = spacingLiteralOffsets(text).size
                if (rel.endsWith("/ui/screens/SearchScreen.kt")) {
                    searchText = text
                    if (hits != 0) {
                        problems += "$rel: $hits raw spacing " +
                            "literals in a tokenised screen — " +
                            "use RaddTokens.Space"
                    }
                } else {
                    remaining += hits
                }
            }
        // Inventoried remainder after the Search fix (Search
        // zero, locked above): other screens 401, player 242,
        // components 122, other 17, theme 1.
        // Exact pin: new literal fails; a fixing lane lowers
        // this number in the same commit to lock the gain in.
        if (remaining != 783) {
            problems += "raw spacing literals outside " +
                "SearchScreen moved to $remaining (pinned 783) — " +
                "new literals use RaddTokens.Space; fixed " +
                "literals lower the pin"
        }
        // Floors measured at the fix: the 116 moved sites plus
        // the Space refs Search already carried (Xs 5, Sm 1,
        // Md 4, Xl 2, Gutter 3).
        val floors = mapOf(
            "Micro" to 1,
            "Xs" to 24,
            "Xxs" to 7,
            "Sm" to 40,
            "Step10" to 1,
            "Md" to 24,
            "Step14" to 1,
            "Lg" to 19,
            "Step20" to 2,
            "Xl" to 7,
            "Step28" to 2,
            "Gutter" to 3,
        )
        for ((token, floor) in floors) {
            val refs = searchText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "SearchScreen dropped to $refs (floor $floor)"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
