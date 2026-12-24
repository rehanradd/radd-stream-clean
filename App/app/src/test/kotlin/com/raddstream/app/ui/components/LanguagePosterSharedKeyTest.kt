package com.raddstream.app.ui.components

import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.posterSharedElementKey
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * APK4673 Pushpa: exact search returned Hindi/Telugu/Malayalam
 * language cards (one id, one live poster URL) and the Malayalam
 * poster painted blank. Root: every card registered the same
 * shared-element key, so the shared transition kept one element.
 * The key must carry season + card language, like the grid cell
 * key and listKey already do.
 */
class LanguagePosterSharedKeyTest {

    private fun pushpa(language: String?) = Post(
        id = 2888,
        title = "Pushpa 2 - The Rule",
        cleanTitle = "Pushpa 2 - The Rule",
        year = 2024,
        contentType = "movie",
        posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg",
        cardLanguage = language,
        openAudio = language,
        resultKind = if (language == null) "title" else "language",
    )

    @Test
    fun `language posters of one title get distinct shared keys`() {
        val keys = listOf("Hindi", "Telugu", "Malayalam").map {
            sharedPosterKey(pushpa(it))
        }
        assertEquals(
            listOf(
                "poster-2888-lang-hindi",
                "poster-2888-lang-telugu",
                "poster-2888-lang-malayalam",
            ),
            keys,
        )
        assertEquals(keys.size, keys.toSet().size)
        // Motion helper spells the same key as the card.
        assertEquals(keys[2], posterSharedElementKey(pushpa("Malayalam")))
    }

    @Test
    fun `ordinary and season keys stay as before plus language`() {
        assertEquals("poster-2888", sharedPosterKey(pushpa(null)))
        val season = pushpa("Hindi").copy(
            resultKind = "season",
            seasonNumber = 2,
            openSeason = 2,
        )
        assertEquals("poster-2888-season-2-lang-hindi", sharedPosterKey(season))
        assertEquals(
            "poster-2888-season-2",
            sharedPosterKey(season.copy(cardLanguage = null, openAudio = null)),
        )
    }
}
