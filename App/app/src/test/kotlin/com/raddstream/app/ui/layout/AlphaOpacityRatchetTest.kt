package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * AlphaOpacityRatchetTest — artist lane (23 Dec 2026)
 * alpha/opacity family ratchet, stacked on the elevation
 * lane (eb0af03, itself on border/stroke 49987d9,
 * skeleton/divider 52b81c5, linear-bar 6b1f759, spinner
 * 16b72f0, icon 7ad7241, radius b1716c8).
 *
 * Audit on eb0af03: 186 raw alpha literals in main
 * sources — screens 129 (PlayerSheets 35, Settings 14,
 * Detail 13, PlayerChrome 9, VipUpgrade 8, the rest
 * spread), shared components 39, theme 12 (Color.kt's 9
 * named paints, RaddTokens' 2 text shadows, RaddMark 1),
 * other 6 (PlayerGlass tint/border spec 4, NavGraph 2).
 * The same job read differently by file: poster scrim
 * 0.55 against hero-pill scrim 0.56, tint 0.18 a named
 * constant in CatalogImage and a raw literal in
 * HeroCarousel and AudioBadgeChips, shimmer strength a
 * private constant in two files at two values.
 *
 * Bounded fix, poster-first: the whole shared component
 * layer (PosterCard, HeroCarousel, CatalogImage,
 * TrailerHero, WelcomePoster, ContinueWatchingRow, then
 * CommonUi, CastRow, PinPadDialog, QualityRungCard,
 * AudioBadgeChips, AuroraBackground) moved onto
 * RaddTokens.Alpha at the same pixels — 39 literal sites,
 * 41 token refs (the CatalogImage fallback mark's
 * conditional arm and the ACCENT_TINT_ALPHA alias each
 * add a ref), no snap, the 0.56 hero pill keeps its own
 * name until a visual lane merges it into Scrim. The two
 * text-shadow alphas inside RaddTokens now read the
 * family too. Colour stays per surface; alpha strength
 * is the family.
 *
 * This ratchet scans every main source: the component
 * layer must stay at zero raw alpha literals (copy(alpha
 * = number), Modifier.alpha(number), a bare alpha = if
 * arm, a private *_ALPHA constant, a tintAlpha/
 * borderAlpha literal); everywhere else the remaining
 * count is pinned exactly at the inventoried ceiling so
 * it can only move down — a lane that fixes screens,
 * player or theme literals lowers the pin in the same
 * commit, and any new literal anywhere fails. Color.kt's
 * named paints stay counted in the pin until their lane
 * decides paint-vs-token; player chrome is mockup-locked
 * and moves only with its mockup proof. Per-token usage
 * floors only go up.
 *
 * Plain JUnit4, no Robolectric: reads sources from disk
 * like ElevationRatchetTest, runs anywhere a JDK +
 * junit4 exist.
 */
class AlphaOpacityRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val literalAlpha = Regex(
        """copy\(\s*alpha\s*=\s*(?:if\s*\([^)]*\)\s*)?[0-9]""" +
            """|\.alpha\(\s*(?:if\s*\([^)]*\)\s*)?[0-9]""" +
            """|^\s*alpha\s*=\s*if\s*\([^)]*\)\s*[0-9]""" +
            """|const val \w*(?:ALPHA|Alpha)\w*\s*(?::\s*Float)?\s*=\s*[0-9]""" +
            """|(?:tintAlpha|borderAlpha)\s*=\s*[0-9]"""
    )

    @Test
    fun componentAlphasStayOnTokensAndRestOnlyShrinks() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var remaining = 0
        val tokenRefs = mutableMapOf<String, Int>()
        val tokens = listOf(
            "Transparent", "AuroraRingFaint", "FaintArt",
            "AuroraGlowFaint", "PillStroke", "Glow", "Tint",
            "AuroraGlow", "HeroGlow", "Track", "Shimmer",
            "ShimmerHero", "Soft", "Disabled", "GlassPlate",
            "SkeletonBase", "Scrim", "FallbackMark",
            "HeroPillScrim", "KeyFill", "Plate", "InactiveDot",
            "Opaque",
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
                    val refs = text.split("RaddTokens.Alpha.$token").size - 1
                    tokenRefs[token] = (tokenRefs[token] ?: 0) + refs
                }
                val inComponents = rel.contains("/ui/components/")
                val lines = text.lines()
                for (i in lines.indices) {
                    val line = lines[i]
                    val trimmed = line.trim()
                    if (trimmed.startsWith("import ") ||
                        trimmed.startsWith("//") ||
                        trimmed.startsWith("*") ||
                        trimmed.startsWith("/*")
                    ) {
                        continue
                    }
                    val hits = literalAlpha.findAll(line).count()
                    if (hits == 0) continue
                    if (inComponents) {
                        problems += "$rel:${i + 1} raw alpha literal " +
                            "in the component layer — use RaddTokens.Alpha"
                    } else {
                        remaining += hits
                    }
                }
            }
        // Inventoried remainder on eb0af03 after the component
        // fix: screens 129 + theme 10 (Color.kt paints 9,
        // RaddMark 1) + other 6 (PlayerGlass 4, NavGraph 2).
        // Exact pin: new literal fails; a fixing lane lowers
        // this number in the same commit to lock the gain in.
        if (remaining != 145) {
            problems += "raw alpha literals outside components " +
                "moved to $remaining (pinned 145) — new literals " +
                "use RaddTokens.Alpha; fixed literals lower the pin"
        }
        // Floors measured at the fix: Transparent is the five
        // glow gradient ends, Soft the five 0.35 fills/rings,
        // Tint badge + accent alias + glass edge, Scrim the
        // poster pair + trailer chip, GlassPlate hero glass +
        // artwork dim + offline border, the rest as named.
        val floors = mapOf(
            "Transparent" to 5,
            "AuroraRingFaint" to 1,
            "FaintArt" to 2,
            "AuroraGlowFaint" to 1,
            "PillStroke" to 1,
            "Glow" to 2,
            "Tint" to 4,
            "AuroraGlow" to 1,
            "HeroGlow" to 1,
            "Track" to 2,
            "Shimmer" to 1,
            "ShimmerHero" to 1,
            "Soft" to 5,
            "Disabled" to 1,
            "GlassPlate" to 3,
            "SkeletonBase" to 1,
            "Scrim" to 3,
            "FallbackMark" to 1,
            "HeroPillScrim" to 1,
            "KeyFill" to 1,
            "Plate" to 1,
            "InactiveDot" to 1,
            "Opaque" to 1,
        )
        for ((token, floor) in floors) {
            val refs = tokenRefs[token] ?: 0
            if (refs < floor) {
                problems += "RaddTokens.Alpha.$token usage dropped " +
                    "to $refs (floor $floor)"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
