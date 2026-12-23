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
 * Second step (stacked on d7fce12): Settings (14),
 * Detail (13) and VipUpgrade (8) — 35 sites — moved
 * onto RaddTokens.Alpha at the same pixels, tint ladder
 * 0.10-0.16 named by strength, no snap. Those three
 * screens now also stay at zero like the component
 * layer, and the remainder pin drops 145 -> 110
 * (screens 94 incl. PlayerSheets 35, theme 10,
 * other 6).
 *
 * Third step (stacked on 2d4c769): the small non-player
 * screens — LiveTv (5), Disclaimer (4), Search (3),
 * Actor/Profile/Region/Setup (2 each), Home/MyList/
 * Season (1 each) — 23 sites at the same pixels, ten
 * job strengths named (halo 0.07, live glow 0.20,
 * dialog rim 0.28, drag handle / mark ring 0.4,
 * half-dim 0.5, portrait ring 0.55, dead dim 0.6,
 * logo plate 0.92, dialog surface 0.96), the tint
 * ladder and Soft reused where the job already matched,
 * no snap. Those ten screens now also stay at zero,
 * and the remainder pin drops 110 -> 87: every
 * non-player screen is tokenised, what is left is
 * player screens 71 (PlayerSheets 35, PlayerChrome 9,
 * Controls/Dialogs/Hud 5 each, Cards 4, PlayerScreen/
 * Subtitles 3 each, PlayerSheet 2), theme 10,
 * other 6.
 *
 * Fourth step (stacked on 04c1d9a): theme paint-vs-token
 * decided for token — Color.kt's 9 named paints and
 * RaddMark's outer ring (10 sites, 8 job strengths:
 * on-video muted 0.85 / faint 0.6 / chip 0.55 / pill
 * 0.35, narration plate 0.8, snackbar plate 0.9, keep
 * chip 0.4 x3, mark outer ring 0.62) read RaddTokens.
 * Alpha at the same pixels, no snap, no wrong-job reuse
 * (muted text is not Plate, keep chip is not NoticeSoft).
 * Paints stay named in Color.kt; only strength moved,
 * and const-val inlining adds no runtime cycle. The
 * whole theme layer now also stays at zero, and the
 * remainder pin drops 87 -> 77: player screens 71 +
 * other 6.
 *
 * Fifth step (stacked on 0ee1592): the inventoried
 * other 6 — PlayerGlass 4 (glass tint 0.55 / border
 * 0.18 named, solid arms reusing Opaque/Transparent)
 * and NavGraph 2 (floating-bar rim 0.10, active-
 * indicator fill 0.16) — read RaddTokens.Alpha at
 * the same pixels, no snap, no wrong-job reuse.
 * Both files now also stay at zero, and the
 * remainder pin drops 77 -> 71: the mockup-locked
 * player screens alone, untouched by this step.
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
            "GlassFill", "HaloFaint", "TintFaint", "TintSoft", "TintTile",
            "TintMedium", "AuroraGlowFaint", "PillStroke",
            "Glow", "TintStrong", "Tint",
            "AuroraGlow", "LiveGlow", "HeroGlow", "Track", "Shimmer", "DialogRim",
            "ShimmerHero", "Soft", "Disabled", "NoticeSoft", "DragHandle", "MarkRing",
            "GlassPlate", "Veil", "Paused",
            "SkeletonBase", "NoticeStrong", "HalfDim", "Scrim",
            "FallbackMark", "TileSurface", "Dimmed", "PortraitRing",
            "HeroPillScrim", "KeyFill", "DividerSoft",
            "AccentBorder", "DeadDim", "DisabledContent", "GroupSurface",
            "Plate", "InactiveDot", "HeroFadeEnd", "MetaText", "LogoPlate",
            "FadeNearSolid", "DialogSurface", "Opaque",
            "OnVideoPillFill", "KeepChip", "OnVideoChipFill",
            "OnVideoFaintText", "MarkOuterRing", "NarrationPlate",
            "OnVideoMutedText", "PlayerSnackbarPlate",
            "NavBarRim", "NavIndicatorFill",
            "PlayerGlassBorder", "PlayerGlassTint",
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
                // Theme layer zero since the fourth step
                // (RaddTokens.kt itself is skipped above).
                val inTheme = rel.contains("/ui/theme/")
                // Other-6 files zero since the fifth step.
                val inOtherBounded =
                    rel.endsWith("/player/PlayerGlass.kt") ||
                        rel.endsWith("/ui/navigation/NavGraph.kt")
                val inBoundedScreens = listOf(
                    "SettingsScreen.kt", "DetailScreen.kt",
                    "VipUpgradeScreen.kt", "LiveTvScreen.kt",
                    "DisclaimerDialog.kt", "SearchScreen.kt",
                    "ActorScreen.kt", "ProfileScreen.kt",
                    "RegionSelectionScreen.kt", "SetupScreen.kt",
                    "HomeScreen.kt", "MyListScreen.kt",
                    "SeasonScreen.kt",
                ).any { rel.endsWith("/ui/screens/$it") }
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
                    if (inComponents || inBoundedScreens || inTheme ||
                        inOtherBounded
                    ) {
                        problems += "$rel:${i + 1} raw alpha literal " +
                            "in a tokenised layer — use RaddTokens.Alpha"
                    } else {
                        remaining += hits
                    }
                }
            }
        // Inventoried remainder after the other-6 fix
        // (every non-player screen, theme, PlayerGlass and
        // NavGraph zero, locked above): mockup-locked
        // player screens 71 alone.
        // Exact pin: new literal fails; a fixing lane lowers
        // this number in the same commit to lock the gain in.
        if (remaining != 71) {
            problems += "raw alpha literals outside tokenised " +
                "layers moved to $remaining (pinned 71) — new " +
                "literals use RaddTokens.Alpha; fixed literals " +
                "lower the pin"
        }
        // Floors measured at the fixes: Transparent is the five
        // glow gradient ends, Soft the five 0.35 fills/rings
        // plus the VIP gold border, Tint badge + accent alias
        // + glass edge, Scrim poster pair + trailer chips +
        // Detail hero stop, GlassPlate hero glass + artwork
        // dim + offline border, TintStrong the five selected/
        // disc/border 0.16 sites, Opaque the conditional arms,
        // the rest as named.
        val floors = mapOf(
            "Transparent" to 7,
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
            "GlassFill" to 1,
            "TintFaint" to 1,
            "TintSoft" to 7,
            "TintTile" to 1,
            "TintMedium" to 6,
            "TintStrong" to 6,
            "Soft" to 8,
            "Disabled" to 2,
            "NoticeSoft" to 1,
            "GlassPlate" to 3,
            "Veil" to 2,
            "Paused" to 2,
            "SkeletonBase" to 1,
            "NoticeStrong" to 1,
            "Scrim" to 5,
            "FallbackMark" to 1,
            "TileSurface" to 1,
            "Dimmed" to 1,
            "HeroPillScrim" to 1,
            "KeyFill" to 1,
            "DividerSoft" to 2,
            "AccentBorder" to 1,
            "DisabledContent" to 1,
            "GroupSurface" to 1,
            "Plate" to 1,
            "InactiveDot" to 1,
            "HeroFadeEnd" to 1,
            "MetaText" to 1,
            "FadeNearSolid" to 1,
            "HaloFaint" to 1,
            "LiveGlow" to 1,
            "DialogRim" to 1,
            "DragHandle" to 1,
            "MarkRing" to 1,
            "HalfDim" to 1,
            "PortraitRing" to 2,
            "DeadDim" to 1,
            "LogoPlate" to 2,
            "DialogSurface" to 1,
            "Opaque" to 10,
            "OnVideoPillFill" to 1,
            "KeepChip" to 3,
            "OnVideoChipFill" to 1,
            "OnVideoFaintText" to 1,
            "MarkOuterRing" to 1,
            "NarrationPlate" to 1,
            "OnVideoMutedText" to 1,
            "PlayerSnackbarPlate" to 1,
            "NavBarRim" to 1,
            "NavIndicatorFill" to 1,
            "PlayerGlassBorder" to 1,
            "PlayerGlassTint" to 1,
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
