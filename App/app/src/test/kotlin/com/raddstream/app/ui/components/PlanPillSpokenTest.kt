package com.raddstream.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * Next lane (same day): the sheet's Recommended dot and the batch
 * row's star were paint-only silent, and the selector chip spoke
 * jargon ("Upgrade to unlock 4K"). The markers now speak the one
 * plain word "Recommended" unless the painted title already says
 * it (heard once), and the chip speaks "4K picture quality, VIP
 * plan" with its painted band cleared from the spoken tree.
 * Painting unchanged everywhere.
 *
 * Upsell lane (same day): the tap answer in VipQualityGate still
 * said "Upgrade to unlock them" — now plain VIP plan words (see
 * VipQualityGateTest). The batch row star fix above has no
 * caller: direct batch removed its sheet, so that half is
 * dormant and guarded below, not user-visible.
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
    private val detailViewModel by lazy {
        source("App/app/src/main/kotlin/com/raddstream/app/viewmodel/DetailViewModel.kt")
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

    @Test
    fun recommendedMarkerSpeaksPlainWordOnce() {
        // Titles that do not say it: the marker speaks it.
        assertEquals("Recommended", recommendedMarkerSpokenLine("Auto · 720p"))
        assertEquals("Recommended", recommendedMarkerSpokenLine("720p"))
        assertEquals("Recommended", recommendedMarkerSpokenLine("Auto · 1080p"))
        // A title that already says it: the marker stays silent, so
        // the word is heard exactly once.
        assertNull(recommendedMarkerSpokenLine("Auto · Recommended"))
        assertNull(recommendedMarkerSpokenLine("recommended"))
    }

    @Test
    fun selectorChipSpeaksPlainBandAndPlanWithoutJargon() {
        assertEquals("4K picture quality, VIP plan", qualityPlanChipSpokenLine("4K"))
        assertEquals(
            "1080p picture quality, VIP plan",
            qualityPlanChipSpokenLine("1080p"),
        )
        for (band in listOf("4K", "1080p", "720p")) {
            val spoken = qualityPlanChipSpokenLine(band).lowercase()
            assertFalse(spoken.contains("upgrade"))
            assertFalse(spoken.contains("unlock"))
            assertFalse(spoken.contains("locked"))
            assertFalse(spoken.contains("included"))
            assertFalse(spoken.contains("free"))
        }
        // No band or cap is invented for a blank painted band.
        assertEquals("VIP plan", qualityPlanChipSpokenLine(""))
        assertEquals("VIP plan", qualityPlanChipSpokenLine("  "))
    }

    private fun slice(startMarker: String, endMarker: String): String {
        val start = detailScreen.indexOf(startMarker)
        assertTrue("$startMarker must exist", start >= 0)
        val end = detailScreen.indexOf(endMarker, start)
        assertTrue("$endMarker must follow $startMarker", end > start)
        return detailScreen.substring(start, end)
    }

    @Test
    fun sheetDotAndBatchStarSpeakRecommendedPaintingUnchanged() {
        val row = slice(
            "private fun DetailQualityRowView(",
            "private fun DetailQualitySeriesRow(",
        )
        // Painting unchanged: same 8dp green dot, same title text.
        assertTrue(row.contains(".size(8.dp)"))
        assertTrue(row.contains(".background(RaddSuccess, CircleShape)"))
        assertTrue(row.contains("text = row.title,"))
        // The dot speaks Recommended once, only on the marked row,
        // and stays silent when the title already says it.
        assertTrue(row.contains("if (row.isRecommended) {"))
        assertEquals(
            1,
            Regex("""recommendedMarkerSpokenLine\(row\.title\)""")
                .findAll(row).count(),
        )
        assertFalse(row.contains("already says \"Recommended\""))

        val batch = slice(
            "private fun DetailQualityBatchRow(",
            "/** Short visible Play label:",
        )
        // Painting unchanged: same star glyph, style and colour,
        // same painted label words.
        assertTrue(batch.contains("text = \"★\","))
        assertTrue(batch.contains("style = MaterialTheme.typography.labelSmall,"))
        assertTrue(batch.contains("color = MaterialTheme.colorScheme.primary,"))
        assertTrue(
            batch.contains(
                "label ?: com.raddstream.app.viewmodel.shortBandLabel(band)",
            ),
        )
        // The star speaks Recommended once, only when marked; the
        // glyph itself leaves the spoken tree.
        assertTrue(batch.contains("if (isRecommended) {"))
        assertEquals(
            1,
            Regex("""recommendedMarkerSpokenLine\(paintedLabel\)""")
                .findAll(batch).count(),
        )
        assertTrue(batch.contains("Modifier.clearAndSetSemantics {"))
    }

    @Test
    fun selectorChipPaintingUnchangedSpokenOnceInPlainWords() {
        val selector = slice(
            "internal fun DetailQualitySelector(",
            "/** P1-6: the short band name",
        )
        // Painting unchanged: same lock glyph/size/tint, same
        // painted band text/style/colour, same chip shape/colour.
        assertTrue(selector.contains("painterResource(R.drawable.ic_action_lock)"))
        assertTrue(selector.contains("text = upgradeBandShortName(band),"))
        assertTrue(selector.contains("shape = CircleShape,"))
        assertTrue(
            selector.contains(
                "color = MaterialTheme.colorScheme.primaryContainer,",
            ),
        )
        // Plain band + plan spoken line, wired once; jargon gone.
        assertEquals(
            1,
            Regex(
                """qualityPlanChipSpokenLine\(upgradeBandShortName\(band\)\)""",
            ).findAll(selector).count(),
        )
        assertFalse(detailScreen.contains("Upgrade to unlock"))
        // Heard once: the painted band is cleared from the spoken
        // tree because the chip line already carries it.
        assertTrue(selector.contains("Modifier.clearAndSetSemantics { }"))
    }

    @Test
    fun batchRowStarIsDormantWithNoCallerUntilExactPathReturns() {
        // Audited 23 Dec 2026: DetailQualityBatchRow is defined
        // once and called nowhere. Its star spoken fix is dormant,
        // not user-visible. If a caller returns, this guard fails
        // first so painting + spoken words are re-checked then.
        assertEquals(
            1,
            Regex("""DetailQualityBatchRow\(""").findAll(detailScreen).count(),
        )
        assertTrue(detailScreen.contains("Dead row, audited 23 Dec 2026"))
        // The live path is direct batch: scope pick, then start at
        // the remembered/default quality — no batch quality sheet,
        // and nothing ever sets batchBands.
        assertFalse(detailViewModel.contains("batchBands ="))
        assertTrue(detailViewModel.contains("Direct batch:"))
        assertTrue(detailViewModel.contains("startBatchDownload(band, targets)"))
        assertTrue(
            detailScreen.contains(
                "onSelectEpisodes = viewModel::openBatchDownloadSheet,",
            ),
        )
    }
}
