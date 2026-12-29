package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DialogTabletCapRatchetTest — 23 Dec 2026 dialog / dropdown-menu /
 * tablet-cap audit (dialog-dropdown-tablet-cap-audit-20261223.md).
 * Selective only: reads sources from disk, renders nothing.
 *
 * Measured on main d0e11c3, fixed on d896521 base (23 Dec 2026):
 *  - 10 `AlertDialog` sites, 3 `DropdownMenu` sites: none passes a
 *    `modifier` or `properties`, so Material3's own caps stand
 *    (AlertDialog max 560dp, DropdownMenu max 280dp) and a tablet
 *    cannot stretch them edge to edge.
 *  - 5 raw `Dialog` sites originally carried NO explicit
 *    `widthIn(max = ...)` cap; four put `fillMaxWidth()` inside, so
 *    tablet width was whatever the platform dialog window gave
 *    them — the one uncapped family. All 5 are now capped
 *    (420dp, the ResumeChip precedent; DisclaimerDialog 560dp for
 *    its long legal text, matching Material3's AlertDialog cap),
 *    so the uncapped baseline below is empty.
 *
 * This ratchet pins that state so it can only improve:
 *  - a NEW uncapped raw `Dialog`, or a second one in a baseline
 *    file, fails — cap it with `widthIn(max = ...)` (420dp is the
 *    ResumeChip precedent) instead of adding it here;
 *  - capping a baseline dialog fails until its baseline entry is
 *    removed in the same commit, locking the gain in;
 *  - `usePlatformDefaultWidth = false` anywhere fails unless the
 *    same file caps width explicitly — that flag is exactly how a
 *    dialog becomes full-tablet-width;
 *  - an `AlertDialog`/`DropdownMenu` gaining a width modifier or
 *    dialog properties fails for review, because that is how the
 *    Material3 cap gets silently removed;
 *  - the two existing good caps cannot be deleted quietly.
 *
 * Plain JUnit4, no Robolectric, like TokenDriftRatchetTest.
 * Land at App/app/src/test/kotlin/com/raddstream/app/ui/layout/.
 */
class DialogTabletCapRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val mainRoot: File
        get() = File(repoRoot, "App/app/src/main")

    /**
     * Raw-Dialog file -> uncapped sites allowed today. Only goes down.
     * Empty since 23 Dec 2026: all 5 audited sites are capped
     * (420dp; DisclaimerDialog 560dp for its long legal text, matching
     * Material3's AlertDialog cap). A new uncapped raw Dialog fails.
     */
    private val uncappedBaseline = emptyMap<String, Int>()

    /** Comments stripped, so a mentioned call site is never counted. */
    private fun code(file: File): String {
        val out = StringBuilder()
        var inBlock = false
        for (raw in file.readLines()) {
            var i = 0
            while (i < raw.length) {
                when {
                    inBlock -> {
                        val end = raw.indexOf("*/", i)
                        if (end == -1) i = raw.length else { inBlock = false; i = end + 2 }
                    }
                    raw.startsWith("/*", i) -> { inBlock = true; i += 2 }
                    raw.startsWith("//", i) -> i = raw.length
                    else -> { out.append(raw[i]); i++ }
                }
            }
            out.append('\n')
        }
        return out.toString()
    }

    private fun sources(): List<Pair<String, String>> =
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(mainRoot).path to code(it) }
            .toList()

    /** Start offsets of real call sites of [name] (not `fun name(`). */
    private fun callSites(source: String, name: String): List<Int> =
        Regex("""\b$name\s*\(""").findAll(source)
            .filter { !source.substring(maxOf(0, it.range.first - 12), it.range.first)
                .contains("fun ") }
            .map { it.range.first }
            .toList()

    @Test
    fun rawDialogsAreCappedOrInTheShrinkingBaseline() {
        val problems = mutableListOf<String>()
        var total = 0
        for ((path, source) in sources()) {
            val sites = callSites(source, "Dialog")
            total += sites.size
            val uncapped = sites.count { start ->
                !source.substring(start, minOf(source.length, start + 1200))
                    .contains("widthIn(max")
            }
            val allowed = uncappedBaseline[path] ?: 0
            when {
                uncapped > allowed -> problems +=
                    "$path: $uncapped uncapped raw Dialog site(s), baseline $allowed — " +
                        "add widthIn(max = RaddTokens.Component.DialogMaxWidth) " +
                        "instead of growing the baseline"
                uncapped < allowed -> problems +=
                    "$path: uncapped raw Dialogs dropped to $uncapped " +
                        "(baseline $allowed) — remove/lower the baseline entry " +
                        "in DialogTabletCapRatchetTest to lock the gain in"
            }
        }
        assertTrue(
            "positive control: expected the 5 known raw Dialog sites, found $total",
            total >= 5,
        )
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun noDialogDropsThePlatformWidthWithoutAnExplicitCap() {
        val problems = sources()
            .filter { (_, source) ->
                source.contains("usePlatformDefaultWidth = false") &&
                    !source.contains("widthIn(max")
            }
            .map { (path, _) ->
                "$path: usePlatformDefaultWidth = false with no widthIn(max = ...) " +
                    "cap — on a tablet this dialog stretches full width"
            }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun materialDialogAndMenuCapsAreNotOverridden() {
        val problems = mutableListOf<String>()
        var alerts = 0
        var menus = 0
        for ((path, source) in sources()) {
            for (name in listOf("AlertDialog", "DropdownMenu")) {
                for (start in callSites(source, name)) {
                    if (name == "AlertDialog") alerts++ else menus++
                    val head = source.substring(start, minOf(source.length, start + 400))
                    if (head.contains("modifier") || head.contains("properties")) {
                        problems += "$path: $name now takes a modifier/properties " +
                            "argument — confirm Material3's tablet width cap " +
                            "(560dp dialog / 280dp menu) still stands, then " +
                            "update this test with the reason"
                    }
                }
            }
        }
        assertTrue("positive control: expected 10 AlertDialog sites, found $alerts", alerts >= 10)
        // DropdownMenu count is 0 since 25 Dec: Detail language/
        // quality/season/episode pickers are ModalBottomSheets,
        // not menus. No positive floor — the loop above still
        // guards any DropdownMenu that returns (modifier/
        // properties would fail for cap review).
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun existingGoodCapsStay() {
        val playerDialogs = code(File(
            mainRoot,
            "kotlin/com/raddstream/app/ui/screens/PlayerDialogs.kt",
        ))
        assertTrue(
            "ResumeChip lost its widthIn(max = 420.dp) tablet cap",
            playerDialogs.contains("widthIn(max = 420.dp)"),
        )
        val playerSheet = code(File(
            mainRoot,
            "kotlin/com/raddstream/app/ui/screens/PlayerSheet.kt",
        ))
        assertTrue(
            "landscape player panel lost its widthIn(max = 320.dp) tablet cap",
            playerSheet.contains("minOf(maxWidth * 0.38f, 320.dp)"),
        )
    }

    @Test
    fun castFaceStaysBigOnTokens() {
        val cast = code(File(mainRoot, "kotlin/com/raddstream/app/ui/components/CastRow.kt"))
        assertTrue(cast.contains("CardGeometry.CAST_PHOTO_DIAMETER_DP"))
        assertTrue(cast.contains("CardGeometry.CAST_CARD_WIDTH_DP"))
        assertTrue(cast.contains("CardGeometry.CAST_LEAD_BONUS_DP"))
    }
}
