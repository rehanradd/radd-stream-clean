package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Plan pill spoken line (23 Dec 2026): the quality sheet lock glyph
 * was silent and rung-card tier pills spoke jargon ("VIP tier, …" /
 * "Standard tier, …") with the painted word still in the spoken
 * tree. The hero included pill already spoke plain plan words.
 *
 * One shared helper now: "VIP plan" / "Standard plan" / "Free plan,
 * up to 720p picture quality", unknown text as painted, no
 * "included"/"locked" claim, painting unchanged, heard once.
 * A Standard rung is never called free (gate off / VIP viewer /
 * unknown cap would make that a guess), and an unlocked sheet row
 * gets no plan word for the same reason.
 *
 * Source pins plus the pure helper. JVM only, no Android runtime.
 */
class PlanPillSpokenTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun source(path: String): String {
        val file = File(repoRoot, path)
        assertTrue("$path must exist", file.isFile)
        return file.readText()
    }

    private val detailScreen by lazy {
        source("App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
    }
    private val rungCard by lazy {
        source("App/app/src/main/kotlin/com/raddstream/app/ui/components/QualityRungCard.kt")
    }

    @Test
    fun knownPillsSpeakPlainPlanWithoutOverclaim() {
        assertEquals("VIP plan", planPillSpokenLine("VIP"))
        assertEquals("Standard plan", planPillSpokenLine("Standard"))
        assertEquals(
            "Free plan, up to 720p picture quality",
            planPillSpokenLine("Free · up to 720p"),
        )
        assertEquals(
            "Free plan, up to 480p picture quality",
            planPillSpokenLine("Free · up to 480p"),
        )
        for (painted in listOf("VIP", "Standard", "Free · up to 720p")) {
            val spoken = planPillSpokenLine(painted).lowercase()
            assertFalse(spoken.contains("included"))
            assertFalse(spoken.contains("locked"))
            assertFalse(spoken.contains("tier"))
            assertFalse(spoken.contains("·"))
        }
        // Standard is never dressed up as a free-plan fact.
        assertFalse(planPillSpokenLine("Standard").lowercase().contains("free"))
    }

    @Test
    fun unknownTextIsSpokenAsPainted() {
        assertEquals("Family", planPillSpokenLine("Family"))
        assertEquals("Auto", planPillSpokenLine("Auto"))
        assertEquals("Premium only", planPillSpokenLine("Premium only"))
        // A cap-less free pill keeps its painted words; no cap invented.
        assertEquals("Free · up to ", planPillSpokenLine("Free · up to "))
    }

    @Test
    fun heroPillUsesTheSharedHelper() {
        assertTrue(
            detailScreen.contains(
                "internal fun detailIncludedPillSpokenLine(pill: String): String =\n" +
                    "    planPillSpokenLine(pill)",
            ),
        )
        assertEquals(
            1,
            Regex("""contentDescription = detailIncludedPillSpokenLine\(pill\)""")
                .findAll(detailScreen).count(),
        )
    }

    @Test
    fun rungPillPaintingUnchangedSpokenOnceInPlainWords() {
        // Painting unchanged: same painted tier word, same highlight rule.
        assertTrue(rungCard.contains("text = tier,"))
        assertTrue(rungCard.contains("highlighted = tier == \"VIP\","))
        // Plain plan words carrying the rung, wired once; no "tier" jargon.
        assertEquals(
            1,
            Regex(
                """contentDescription = "\$\{planPillSpokenLine\(tier\)\}, \$\{option\.title\}"""",
            ).findAll(rungCard).count(),
        )
        assertFalse(rungCard.contains("\$tier tier"))
        // Heard once: label on the pill surface, painted text cleared,
        // the same pattern Pill uses. The Auto pill has no label and
        // speaks as painted.
        assertTrue(rungCard.contains("Modifier.semantics { this.contentDescription = a11yLabel }"))
        assertTrue(
            rungCard.contains(
                "if (a11yLabel != null) Modifier.clearAndSetSemantics { } else Modifier",
            ),
        )
        assertTrue(rungCard.contains("RungPill(text = \"Auto\", highlighted = false)"))
    }

    @Test
    fun qualitySheetLockedRowSpeaksVipPlanPaintingUnchanged() {
        val start = detailScreen.indexOf("private fun DetailQualityRowView(")
        assertTrue("DetailQualityRowView must exist", start >= 0)
        val end = detailScreen.indexOf("private fun DetailQualitySeriesRow(", start)
        assertTrue("series row must follow quality row", end > start)
        val row = detailScreen.substring(start, end)
        // Painting unchanged: same title text, same lock glyph/size/tint.
        assertTrue(row.contains("text = row.title,"))
        assertTrue(row.contains("painterResource(R.drawable.ic_action_lock)"))
        assertTrue(row.contains("modifier = Modifier.size(16.dp),"))
        // The lock glyph now speaks the plain plan, once, only when locked.
        assertTrue(row.contains("if (row.isLocked) {"))
        assertEquals(
            1,
            Regex("""contentDescription = planPillSpokenLine\("VIP"\)""")
                .findAll(row).count(),
        )
        // No plan word is invented for unlocked rows.
        assertFalse(row.contains("planPillSpokenLine(\"Free"))
        assertFalse(row.contains("planPillSpokenLine(\"Standard\")"))
    }
}
