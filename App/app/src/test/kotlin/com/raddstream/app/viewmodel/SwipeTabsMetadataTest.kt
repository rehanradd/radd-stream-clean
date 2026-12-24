package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 24 Dec swipe tabs + metadata chips (Asian/Chinese/Japanese/Netflix/Amazon). */
class SwipeTabsMetadataTest {

    private fun post(
        originalLanguage: String? = null,
        country: String? = null,
        network: String? = null,
        genres: String? = null,
    ) = Post(
        id = 1, title = "T", originalLanguage = originalLanguage,
        country = country, network = network, genres = genres,
    )

    @Test
    fun homeSwipeMovesOneTabAndClamps() {
        assertEquals(HomeFilter.Movies, nextHomeTab(HomeFilter.All, -100f))
        assertEquals(HomeFilter.Asian, nextHomeTab(HomeFilter.Anime, -100f))
        assertEquals(HomeFilter.Amazon, nextHomeTab(HomeFilter.Netflix, -100f))
        assertEquals(HomeFilter.Amazon, nextHomeTab(HomeFilter.Amazon, -100f))
        assertEquals(HomeFilter.All, nextHomeTab(HomeFilter.Movies, 100f))
        assertEquals(HomeFilter.All, nextHomeTab(HomeFilter.All, 100f))
        assertEquals(HomeFilter.Series, nextHomeTab(HomeFilter.Series, 10f))
    }

    @Test
    fun metadataPredicatesReadTruthOnly() {
        assertTrue(isAsianPost(post(originalLanguage = "ko")))
        assertTrue(isAsianPost(post(country = "Japan")))
        assertTrue(isChinesePost(post(originalLanguage = "zh")))
        assertTrue(isChinesePost(post(country = "Taiwan")))
        assertFalse(isChinesePost(post(originalLanguage = "ja", country = "Japan")))
        assertTrue(isJapanesePost(post(originalLanguage = "ja")))
        assertTrue(isNetworkPost(post(network = "Netflix"), "netflix"))
        assertTrue(isNetworkPost(post(network = "Amazon Prime"), "amazon"))
        assertFalse(isNetworkPost(post(network = null), "netflix"))
        assertTrue(homeFilterMatchesPost(post(network = "Netflix"), HomeFilter.Netflix))
        assertFalse(homeFilterMatchesPost(post(network = "Amazon Prime"), HomeFilter.Netflix))
    }

    @Test
    fun tabPresetsMapToIndustryAndNetwork() {
        assertEquals(IndustryFilter.ASIAN, tabPresetFilters("asian")?.first)
        assertEquals(IndustryFilter.CHINESE, tabPresetFilters("chinese")?.first)
        assertEquals(IndustryFilter.JAPANESE, tabPresetFilters("japanese")?.first)
        assertEquals(NetworkFilter.NETFLIX, tabPresetFilters("netflix")?.second)
        assertEquals(NetworkFilter.AMAZON, tabPresetFilters("amazon")?.second)
        assertNull(tabPresetFilters("movie"))
        assertNull(effectiveSearchType("netflix"))
        assertNull(effectiveSearchType("asian"))
        assertEquals("movie", effectiveSearchType("movie"))
    }

    @Test
    fun savedFilterRoundTripsNetworkAndOldFormatDecodes() {
        val saved = SavedSearchFilter(
            SearchFilters(type = "netflix", network = NetworkFilter.NETFLIX, genre = GenreFilter.K_DRAMA),
            SearchSort.DEFAULT,
        )
        val decoded = decodeSavedSearchFilter(saved.encoded)
        assertEquals(NetworkFilter.NETFLIX, decoded?.filters?.network)
        assertEquals(GenreFilter.K_DRAMA, decoded?.filters?.genre)
        // Old nine-field form (pre-network) still decodes, network All.
        val old = listOf("movie", "ALL", "ACTION", "ALL", "ALL", "", "", "0", "NEWEST")
            .joinToString("\u001E")
        val oldDecoded = decodeSavedSearchFilter(old)
        assertEquals(NetworkFilter.ALL, oldDecoded?.filters?.network)
        assertEquals(GenreFilter.ACTION, oldDecoded?.filters?.genre)
    }

    @Test
    fun genreChipsCoverLiveFacets() {
        assertEquals("k-drama", GenreFilter.K_DRAMA.wireValue)
        assertEquals("mystery", GenreFilter.MYSTERY.wireValue)
        assertEquals("fantasy", GenreFilter.FANTASY.wireValue)
        assertEquals("asian", IndustryFilter.ASIAN.wireValue)
        assertEquals("japanese", IndustryFilter.JAPANESE.wireValue)
    }
}
