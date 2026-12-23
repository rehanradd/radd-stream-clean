package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Included pill spoken line (23 Dec 2026): the hero pill painted
 * "VIP" or "Free · up to 720p" and a screen reader heard that bare
 * text — no word saying it is the plan, and the free cap never said
 * what it caps.
 *
 * The fix is spoken-only: the painted pill (text and both colours)
 * is unchanged, and Pill's own spoken label now carries plain words
 * — "VIP plan" / "Free plan, up to 720p picture quality". "VIP"
 * covers a VIP viewer and a title whose better copies need VIP, so
 * the spoken line must claim neither "included" nor "locked".
 *
 * Source pins, same style as the backdrop spoken-meta test, plus
 * the pure spoken line itself. Runs on the JVM with no Android
 * runtime.
 */
class DetailIncludedPillSpokenTest {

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

    /** DetailTitleBlock's body, up to the PosterHeader below it. */
    private fun titleBlock(): String {
        val start = detailScreen.indexOf("private fun DetailTitleBlock(")
        assertTrue("DetailTitleBlock must exist", start >= 0)
        val end = detailScreen.indexOf("private fun PosterHeader(", start)
        assertTrue("PosterHeader must follow DetailTitleBlock", end > start)
        return detailScreen.substring(start, end)
    }

    @Test
    fun vipPillSpeaksPlainPlanWithoutClaimingIncludedOrLocked() {
        assertEquals("VIP plan", detailIncludedPillSpokenLine("VIP"))
        val spoken = detailIncludedPillSpokenLine("VIP").lowercase()
        assertFalse(spoken.contains("included"))
        assertFalse(spoken.contains("locked"))
        assertFalse(spoken.contains("only"))
    }

    @Test
    fun freePillSpeaksPlainPlanAndNamesTheCap() {
        assertEquals(
            "Free plan, up to 720p picture quality",
            detailIncludedPillSpokenLine("Free · up to 720p"),
        )
        assertEquals(
            "Free plan, up to 480p picture quality",
            detailIncludedPillSpokenLine("Free · up to 480p"),
        )
        // No middle dot is read raw.
        assertFalse(detailIncludedPillSpokenLine("Free · up to 720p").contains("·"))
    }

    @Test
    fun unknownPillTextIsSpokenAsPainted() {
        // A future producer word is never lost or mislabelled, and a
        // cap-less free pill keeps its painted words.
        assertEquals("Family", detailIncludedPillSpokenLine("Family"))
        assertEquals("Free · up to ", detailIncludedPillSpokenLine("Free · up to "))
    }

    @Test
    fun pillPaintingUnchangedSpokenLabelWired() {
        val block = titleBlock()
        val pill = block.indexOf("includedPill?.let { pill ->")
        assertTrue("included pill must render in the title block", pill >= 0)
        val pillBranch = block.substring(pill)
        // Painting unchanged: same painted text, same two colour pairs.
        assertTrue(pillBranch.contains("text = pill,"))
        assertTrue(pillBranch.contains("MaterialTheme.colorScheme.primaryContainer"))
        assertTrue(pillBranch.contains("MaterialTheme.colorScheme.onPrimaryContainer"))
        assertTrue(pillBranch.contains("MaterialTheme.colorScheme.surfaceVariant"))
        assertTrue(pillBranch.contains("MaterialTheme.colorScheme.onSurfaceVariant"))
        // …and the spoken label is the plain-words line, wired once.
        assertEquals(
            1,
            Regex("""contentDescription = detailIncludedPillSpokenLine\(pill\)""")
                .findAll(pillBranch).count(),
        )
    }

    @Test
    fun pillIsHeardOnceNotPaintedTextPlusLabel() {
        // Pill clears the painted text from the spoken tree when it
        // carries a label, so "VIP" and "VIP plan" are never heard
        // back to back.
        val badges = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/components/MediaBadges.kt",
        )
        assertTrue(badges.contains("contentDescription: String? = null,"))
        assertTrue(
            badges.contains(
                "modifier = if (a11yLabel != null) Modifier.clearAndSetSemantics { } else Modifier,",
            ),
        )
    }
}
