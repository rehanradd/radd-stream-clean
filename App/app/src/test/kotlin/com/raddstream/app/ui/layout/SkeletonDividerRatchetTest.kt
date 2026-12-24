package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SkeletonDividerRatchetTest — artist lane (23 Dec 2026)
 * skeleton/divider family ratchet, stacked on the linear-bar lane
 * (6b1f759, itself on spinner 16b72f0, icon 7ad7241, radius
 * b1716c8). The radius ratchet deliberately left skeleton bars
 * literal ("small geometry with no token"); this is that family,
 * plus the divider rule lines no lane had named.
 *
 * Audit on 6b1f759: the 10 HorizontalDivider sites split two
 * ways — Settings wrote thickness = 1.dp twice, the other eight
 * (Search filters x5, Help, Languages, Downloads) took the
 * implicit Material default, the same 1dp by luck not by name.
 * Skeleton text bars wrote their type-line heights (16/20/24/36)
 * and the 8dp bar corner as raw literals everywhere (34 bar
 * corners in CommonUi alone), the bigger skeleton shapes
 * (poster 16, rung/logo 12, Play/season 24) were literal radii,
 * and the Live TV channel skeleton had drifted off the type
 * scale (18/14dp bars for a titleSmall/bodySmall pair). The fix
 * added RaddTokens.Divider (Hairline 1) and RaddTokens.Skeleton
 * (LineSmall 16 / LineMedium 20 / LineLarge 24 / LineHeadline
 * 36 / BarShape 8), made every divider's thickness explicit
 * (same pixels), moved exact-value bars and shapes onto the
 * tokens (same pixels), and snapped the channel bars to
 * LineMedium/LineSmall inside their fixed-height row.
 *
 * Scope is divider thickness and skeleton text bars only:
 * divider colour and inset stay per surface, mirror geometry
 * (rung/hero/avatar blocks, chip widths, 4dp utility-icon and
 * search-field corners, the hero skeleton's exact-copy bars,
 * the player chrome's mockup-locked vertical rule) stays
 * literal at its site.
 *
 * This ratchet scans every main source: each HorizontalDivider
 * call must carry thickness = RaddTokens.Divider.Hairline
 * within its call window, with no literal thickness. No main
 * source may keep a "skeleton bar corner" or "divider thickness"
 * token-exempt literal, and CommonUi/Season may not regrow a
 * literal 8dp bar corner. The site floor and the per-token
 * usage floors only go up. TokenDrift baseline dropped with
 * the same commit (Search 163 -> 159, the four filter-divider
 * top paddings onto Space.Xs).
 *
 * Plain JUnit4, no Robolectric: reads sources from disk like
 * LinearBarThicknessRatchetTest, runs anywhere a JDK + junit4
 * exist.
 */
class SkeletonDividerRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val literalThickness = Regex(
        """thickness\s*=\s*[0-9]+(?:\.[0-9]+)?\.dp"""
    )

    @Test
    fun dividersAndSkeletonBarsStayOnTokens() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var sites = 0
        val tokenRefs = mutableMapOf<String, Int>()
        val tokens = listOf(
            "Divider.Hairline",
            "Skeleton.LineSmall", "Skeleton.LineMedium",
            "Skeleton.LineLarge", "Skeleton.LineHeadline",
            "Skeleton.BarShape",
        )
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.relativeTo(repoRoot).path
                val text = file.readText()
                for (token in tokens) {
                    val refs = text.split("RaddTokens.$token").size - 1
                    tokenRefs[token] = (tokenRefs[token] ?: 0) + refs
                }
                val lines = text.lines()
                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.contains("token-exempt:") &&
                        (line.contains("skeleton bar corner") ||
                            line.contains("divider thickness"))
                    ) {
                        problems += "$rel:${i + 1} skeleton/divider " +
                            "still token-exempt — use a RaddTokens value"
                    }
                    if ((rel.endsWith("components/CommonUi.kt") ||
                            rel.endsWith("screens/SeasonScreen.kt")) &&
                        line.contains("shape = RoundedCornerShape(8.dp)")
                    ) {
                        problems += "$rel:${i + 1} literal 8dp skeleton " +
                            "bar corner — use RaddTokens.Skeleton.BarShape"
                    }
                    if (line.startsWith("import ") || line.startsWith("//") ||
                        line.startsWith("*") || line.startsWith("/*")
                    ) {
                        continue
                    }
                    if (!line.contains("HorizontalDivider(")) continue
                    sites++
                    // The call itself, paren-balanced from the opener:
                    // neighbouring row geometry after the call is not
                    // divider geometry and must not trip this.
                    val window = callText(lines, i)
                    if (!window.contains(
                            "thickness = RaddTokens.Divider.Hairline"
                        )
                    ) {
                        problems += "$rel:${i + 1} divider thickness is " +
                            "not RaddTokens.Divider.Hairline (a missing " +
                            "thickness is the implicit Material default, " +
                            "not a family value)"
                    }
                    for (match in literalThickness.findAll(window)) {
                        problems += "$rel:${i + 1} literal divider " +
                            "thickness '${match.value}' — use " +
                            "RaddTokens.Divider.Hairline"
                    }
                }
            }
        if (sites < 10) {
            problems += "divider sites dropped to $sites (floor 10) — " +
                "a divider was deleted or renamed out of the ratchet's sight"
        }
        // Hairline: Settings x2, Search x5, Help, Languages,
        // Downloads. LineSmall: CommonUi x8 + Actor bio x2.
        // LineMedium: CommonUi x5 (search skeleton is a poster grid now).
        // LineLarge: CommonUi x6. LineHeadline: detail hero x2.
        // BarShape: CommonUi x32 (search skeleton poster grid;
        // Detail skeleton utility row removed 24 Dec mockup pass).
        val floors = mapOf(
            "Divider.Hairline" to 10,
            "Skeleton.LineSmall" to 10,
            "Skeleton.LineMedium" to 5,
            "Skeleton.LineLarge" to 6,
            "Skeleton.LineHeadline" to 2,
            "Skeleton.BarShape" to 32,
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
    private fun callText(lines: List<String>, startLine: Int): String {
        val text = StringBuilder()
        var depth = 0
        var started = false
        var inString = false
        for (i in startLine until lines.size) {
            val line = lines[i]
            val from = if (i == startLine) {
                line.indexOf("HorizontalDivider(")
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
