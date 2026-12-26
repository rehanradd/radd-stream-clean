package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detail lane (25 Dec 2026): backdrop/cast/dropdowns vs
 * design-compare items 12, 13, 20, 21 — empty hero void,
 * text-only cast, stacked/inconsistent dropdowns and
 * actions. Pure decisions plus source pins where the
 * composable geometry is the contract.
 */
class DetailBackdropCastDropdownLaneTest {

    private fun detail() = java.io.File(
        "src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
    ).readText()

    @Test fun heroArtCropAnchorsFaces() {
        // Chosen backdrop centres; poster/fallback top-anchors
        // so the 16:9 crop never cuts faces at the head.
        assertFalse(detailHeroArtTopAnchored("https://x/back.jpg", "https://x/back.jpg"))
        assertTrue(detailHeroArtTopAnchored("https://x/poster.jpg", "https://x/back.jpg"))
        assertTrue(detailHeroArtTopAnchored("https://x/poster.jpg", null))
        assertFalse(detailHeroArtTopAnchored(null, null))
    }

    @Test fun noArtFallbackNamesTitleNotVoid() {
        val source = detail()
        // No-art hero: branded gradient + title, never a bare
        // mark on a dark void (APK4753 golden).
        assertTrue(
            Regex("fallbackLabel = null,\\s+fallbackTone = FallbackTone\\.Hero").containsMatchIn(source), // mark only, title once below, Play clear
        )
        assertFalse(
            "ImageFallbackCard(label = detailDisplayTitle(post), tone = FallbackTone.Hero" in source,
        )
    }

    @Test fun playDiscIs52PlayerLook() {
        val tokens = java.io.File(
            "src/main/kotlin/com/raddstream/app/ui/theme/RaddTokens.kt",
        ).readText()
        assertTrue("val DetailInlinePlayDiscSize: Dp = 52.dp" in tokens)
    }

    @Test fun dropdownsOneRowMovieAndSeries() {
        // Every width/font: one row (item 12/21).
        for (width in listOf(296f, 336f, 369f, 430f)) {
            for (scale in listOf(1f, 1.3f, 2f)) {
                assertEquals(
                    DetailDropdownLayout.ONE_ROW,
                    detailDropdownLayout(width, pillCount = 3, fontScale = scale),
                )
                assertEquals(
                    DetailDropdownLayout.ONE_ROW,
                    detailDropdownLayout(width, pillCount = 2, fontScale = scale),
                )
            }
        }
        val source = detail()
        val row = source.substring(
            source.indexOf("item(key = \"detail-dropdowns\""),
            source.indexOf("// Episodes up, directly under the dropdowns:"),
        )
        // Language + quality always; season only when a season
        // exists (movie hides it). No stacked wrap branch.
        assertTrue("DetailLanguageDropdown(" in row)
        assertTrue("DetailQualitySelector(" in row)
        assertTrue("detailSelectedSeason?.let { season ->" in row)
        assertFalse("TWO_THEN_ONE" in row)
        assertFalse("Column(" in row)
    }

    @Test fun audioUnknownIsOriginalNeverNone() {
        val chips = detailLanguageChips(emptyList(), originalLanguage = null)
        assertEquals(listOf("Original"), chips.map { it.label })
        assertEquals(
            "Original",
            detailLanguageDropdownLabel(chips, selectedAudio = null),
        )
        // Long language names stay whole labels for the pill
        // to wrap, never truncated in the data.
        val tagalog = detailLanguageChips(
            emptyList(), originalLanguage = "tl",
            fallbackAudioLanguages = listOf("Tagalog"),
        )
        assertTrue(tagalog.any { it.label == "Tagalog" })
    }

    @Test fun castFacesTopThreeAndMoreCardGeometry() {
        assertEquals(
            listOf("A", "B", "C"),
            detailStarringFaceNames(listOf("A", "B", "C", "D")),
        )
        assertEquals(
            listOf("A", "B"),
            detailStarringFaceNames(listOf("A", "a", " ", "B")),
        )
        // More card face ~104x124, full card width, top crop.
        assertEquals(104f / 124f, DETAIL_CAST_FACE_ASPECT, 0.001f)
        val source = detail()
        val card = source.substring(
            source.indexOf("private fun DetailCastCard"),
            source.indexOf("private fun DetailCastInitials"),
        )
        assertTrue(".aspectRatio(DETAIL_CAST_FACE_ASPECT)" in card)
        assertTrue("alignment = Alignment.TopCenter" in card)
        assertFalse(".width(56.dp)" in card)
        // Main page Starring carries face circles too.
        assertTrue("detailStarringFaceNames(people).forEach" in source)
    }

    @Test fun actionLabelOnePattern() {
        // Item 20: movie and series both read Play Now in the
        // one Play Now / Download / Save row.
        assertEquals("Play Now", detailPlayDisplayLabel("Play"))
        assertEquals("Play Now", detailPlayDisplayLabel("Play · 1080p"))
        assertEquals("Play Now", detailPlayDisplayLabel("Play S1 E3 · 720p"))
        assertEquals("Play Now", detailPlayDisplayLabel("Resume S1:E3 · 23 min left"))
        assertEquals(
            "Watch on the provider's page",
            detailPlayDisplayLabel("Watch on the provider's page"),
        )
        // Spoken name keeps the full resume label, and plain Play
        // reads as the visible "Play Now" so it never duplicates
        // the hero disc's spoken "Play".
        assertTrue(
            "if (playLabel == \"Play\") \"Play Now\" else playLabel" in detail(),
        )
    }
}
