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
 * Artist lane 23 Dec 2026: Search 184 -> 177 and Detail 169 -> 153 after
 * the radius-family fix moved literal shapes onto RaddTokens.Shape
 * (see RadiusTokenRatchetTest). Integrator mega-batch 23 Dec: measured
 * on merged main ff7e6dc + radius b1716c8: Search 176, Detail 149,
 * Downloads 20, Profile 31 (lane9 Poster/Group kept over Thumb/Input);
 * after icon 7ad7241 measured Search 165, Detail 130, Downloads 13.
 * (see RadiusTokenRatchetTest); the spinner-family fix then moved
 * Search 166 -> 164, Detail 134 -> 126 and Downloads 14 -> 10 onto
 * RaddTokens.Spinner (see SpinnerSizeRatchetTest); the linear-bar
 * fix then moved Search 164 -> 163, Detail 126 -> 125 and
 * Downloads 10 -> 8 onto RaddTokens.ProgressBar (see
 * LinearBarThicknessRatchetTest); the skeleton/divider fix then
 * moved Search 163 -> 159 (filter-divider top paddings onto
 * Space.Xs, see SkeletonDividerRatchetTest); the border/stroke
 * fix then moved Search 159 -> 154 and Detail 125 -> 122 onto
 * RaddTokens.Border (see BorderStrokeRatchetTest); the
 * elevation/shadow fix then moved Detail 122 -> 121 and
 * Downloads 8 -> 6 onto RaddTokens.Elevation (see
 * ElevationRatchetTest). Integrator assemble2 23 Dec recomputed on
 * merged fb4c8c7+lane9+artist+PR32: Search 144, Detail 117,
 * Downloads 4 after icon token (incl. fb4 pinned height(8.dp) percent x2), Profile 31.
 * Designer Downloads drift slice 23 Dec (on main 0070e386, Downloads
 * already 4, not the older 20): Downloads 4 -> 0 — percent line x2
 * onto ProgressBar.Download (8dp exact), pull disc 40dp and simple
 * icon action 52dp onto role-named Component tokens. Poster 64x96
 * and title-in-semantics unchanged; Downloads is now a hard 0 gate.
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
 * Search reached 0 on 23 Dec 2026: its last 65 literals moved to
 * exact-value RaddTokens Radius/Shape/Icon/Stroke/Component/Skeleton
 * tokens (token-union remap: branch Icon/Stroke/Skeleton families
 * folded into main Icon/Border/Spinner/Skeleton, main snaps win) (no visual change, no new token-exempt lines, poster radius
 * and poster geometry unchanged), so Search is now a hard zero gate
 * like Home, not a ratchet that can creep back up.
 * Detail dropped 163 -> 122 on 23 Dec 2026: its 41 radius/icon/stroke
 * literals moved to exact-value RaddTokens Shape/Icon/Stroke tokens (token-union
 * remap: branch Icon/Stroke folded into main Icon/Border/Spinner,
 * Action22 snapped to Standard24, main snaps win)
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
        // Integrator merge main 8ed8be6 into mega 05ac994: Lane2c
        // Search tokens stack on mega token families, so Search
        // drops below both parents; Detail/Downloads keep mega counts.
        // Token union 23 Dec: baselines are measured after each join,
        // never a branch's older higher count (Profile branch carried
        // Search 65 / Detail 163 / Downloads 20 from its old base).
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt" to 0,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt" to 0,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt" to 0,
        // Profile reached 0 (23 Dec geometry slice): avatar/glyph/hub/
        // floor sizes read semantic Component tokens - hard gate now,
        // same as Home. Only sanctioned 48.dp touch floors remain.
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt" to 0,
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HelpScreen.kt" to 0,
        // LiveTv branch locked 8 on its old base; token-union measured
        // 6 after stacking main Elevation.Glow + branch Shape.Input
        // on the same shadow (both token, exact 18/12dp).
        "App/app/src/main/kotlin/com/raddstream/app/ui/screens/LiveTvScreen.kt" to 5,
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
