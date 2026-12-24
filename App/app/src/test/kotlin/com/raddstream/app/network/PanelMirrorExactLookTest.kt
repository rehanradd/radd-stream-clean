package com.raddstream.app.network

import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.Post
import com.raddstream.app.viewmodel.collapseLanguagePosters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Panel mirror for the exact look (24 Dec 2026, owner mockup):
 * Detail inline player, Search language posters and the poster
 * language badge default ON (missing = show); the Home Live
 * header word and Detail Like/Share default OFF (missing =
 * hide, owner removed both) and only explicit panel 1 arms
 * them. Live inline keeps its own gate, never duplicated.
 */
class PanelMirrorExactLookTest {

    private val onByDefault = listOf(
        "detail_inline", "language_cards", "language_badge",
    )
    private val offByDefault = listOf(
        "home_live_header", "detail_like_share",
    )

    @Test
    fun `missing panel values keep exact look defaults`() {
        val tokens = PanelKnobs.designTokens(PanelControl())
        onByDefault.forEach { assertTrue(it, tokens.featureShown(it)) }
        offByDefault.forEach {
            assertFalse(it, tokens.featureShown(it))
            assertFalse(it, tokens.featureArmed(it))
        }
        // Existing Live inline gate still works, not duplicated.
        assertTrue(tokens.featureShown("live_inline"))
    }

    @Test
    fun `pre-config tokens never arm owner-removed pieces`() {
        val tokens = AppDesignTokens()
        offByDefault.forEach { assertFalse(it, tokens.featureArmed(it)) }
    }

    @Test
    fun `explicit panel off turns on-by-default pieces off`() {
        val tokens = PanelKnobs.designTokens(
            PanelControl(
                featureShowDetailInline = 0,
                featureShowLanguageCards = 0,
                featureShowLanguageBadge = 0,
                featureShowLiveInline = 0,
            ),
        )
        onByDefault.forEach { assertFalse(it, tokens.featureShown(it)) }
        assertFalse(tokens.featureShown("live_inline"))
    }

    @Test
    fun `explicit panel on arms every piece`() {
        val tokens = PanelKnobs.designTokens(
            PanelControl(
                featureShowDetailInline = 1,
                featureShowLanguageCards = 1,
                featureShowLanguageBadge = 1,
                featureShowHomeLiveHeader = 1,
                featureShowDetailLikeShare = 1,
            ),
        )
        (onByDefault + offByDefault).forEach {
            assertTrue(it, tokens.featureShown(it))
        }
        offByDefault.forEach { assertTrue(it, tokens.featureArmed(it)) }
    }

    @Test
    fun `explicit panel off keeps owner-removed pieces off`() {
        val tokens = PanelKnobs.designTokens(
            PanelControl(
                featureShowHomeLiveHeader = 0,
                featureShowDetailLikeShare = 0,
            ),
        )
        offByDefault.forEach { assertFalse(it, tokens.featureArmed(it)) }
    }

    @Test
    fun `language cards off keeps region card per title and season`() {
        fun card(id: Int, lang: String?, season: Int? = null) = Post(
            id = id,
            title = "Money Heist",
            contentType = "series",
            familyId = "mh",
            cardLanguage = lang,
            resultKind = if (season == null) "title" else "season",
            seasonNumber = season,
            openSeason = season,
        )
        val collapsed = collapseLanguagePosters(
            listOf(
                card(1, "tamil"),
                card(1, "hindi"),
                card(1, "english"),
                card(1, "tamil", season = 2),
                card(1, "hindi", season = 2),
            ),
            preferredCardLanguages = listOf("hindi", "urdu", "punjabi"),
        )
        // One card per title/season, Hindi (region) kept, order kept.
        assertEquals(listOf("hindi", "hindi"), collapsed.map { it.cardLanguage })
        assertEquals(listOf(null, 2), collapsed.map { it.openSeason })
    }
}
