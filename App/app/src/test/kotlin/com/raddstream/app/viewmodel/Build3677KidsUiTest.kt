package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Build 3677 UI/Kids flaws: counts truth, no adult leak, safe shown. */
class Build3677KidsUiTest {

    private fun source(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, path)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("missing $path")
    }

    @Test
    fun kidsEntryWipesAdultQueryFiltersAndTotals() {
        val adult = SearchUiState(
            query = "gundam",
            filters = SearchFilters(genre = GenreFilter.HORROR),
            sort = SearchSort.HIGHEST_IMDB,
            serverTotal = 45,
            firstPageTotal = 45,
            hasSearched = true,
            savedFilters = listOf(
                SavedSearchFilter(SearchFilters(genre = GenreFilter.THRILLER)),
            ),
        )
        val kids = adult.kidsCleared()
        assertTrue(kids.kidsMode)
        assertEquals("", kids.query)
        assertEquals(SearchFilters(), kids.filters)
        assertEquals(SearchSort.DEFAULT, kids.sort)
        assertEquals(0, kids.visibleFirstPageTotal)
        assertFalse(kids.hasSearched)
        // Saved adult filters never paint in Kids.
        assertTrue(kids.visibleSavedFilters.isEmpty())
        // Even a fresh kids search never shows the unfiltered total.
        assertEquals(0, kids.copy(firstPageTotal = 45).visibleFirstPageTotal)
        assertEquals(45, adult.copy(kidsMode = false).visibleFirstPageTotal)
    }

    @Test
    fun kidsGenreDoorsAreSafeOnlyAndFamilyExists() {
        assertEquals("family", GenreFilter.FAMILY.wireValue)
        assertTrue(GenreFilter.FAMILY in KidsSafeGenreFilters)
        for (deny in listOf(
            GenreFilter.HORROR, GenreFilter.THRILLER, GenreFilter.CRIME,
            GenreFilter.ROMANCE, GenreFilter.ACTION, GenreFilter.DRAMA,
            GenreFilter.SCI_FI,
        )) {
            assertFalse("$deny", deny in KidsSafeGenreFilters)
            assertFalse("$deny", deny in quickGenreFilters(kidsMode = true))
        }
        assertTrue(GenreFilter.HORROR in quickGenreFilters(kidsMode = false))
    }

    @Test
    fun gundamBlockedSafeTitleShown() {
        val gundam = Post(
            id = 1, title = "Mobile Suit Gundam",
            genres = "Animation, Action, Sci-Fi",
        )
        val frozen = Post(
            id = 2, title = "Frozen",
            genres = "Animation, Family, Adventure",
        )
        assertFalse(KidsLock.isKidAppropriate(gundam))
        assertTrue(KidsLock.isKidAppropriate(frozen))
    }

    @Test
    fun serverFamilyGenreAndHomeFacetHideAreWired() {
        val viewer = source("Fast_Fetch/viewer.py")
        assertTrue(viewer.contains("\"family\":"))
        assertTrue(viewer.contains("\"drama\", \"family\", \"horror\""))
        val home = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/HomeScreen.kt",
        )
        assertTrue(home.contains("if (!kidsMode) item(key = \"browse\")"))
        val common = source(
            "App/app/src/main/kotlin/com/raddstream/app/ui/components/CommonUi.kt",
        )
        assertTrue(common.contains("fun RaddSnackbarHost"))
        assertTrue(common.contains("currentSnackbarData?.dismiss()"))
        assertTrue(common.contains("withDismissAction = true"))
    }
}
