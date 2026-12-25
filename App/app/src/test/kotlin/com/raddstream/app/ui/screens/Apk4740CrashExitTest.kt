package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.FacetsResponse
import com.raddstream.app.network.models.NetworkFacetEntry
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.heroSlidesWithUsableArt
import com.raddstream.app.ui.navigation.HomeBackAction
import com.raddstream.app.ui.navigation.homeBackAction
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.ResumeTile
import com.raddstream.app.viewmodel.visibleHomeRows
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4740 Limrun P0: Punjabi category crash again + Home bottom
 * exit twice. Root class: duplicate lazy-list identities the prior
 * pool-only dedupe missed, a See-all door that lost the language
 * facet, an inclusive popUpTo fallback that could empty the back
 * stack, and no double-back guard on the Home root.
 */
class Apk4740CrashExitTest {

    private fun punjabi(id: Int, workRef: String? = null) = Post(
        id = id,
        title = "Film $id",
        language = "Punjabi",
        posterUrl = "https://image.tmdb.org/t/p/w500/p$id.jpg",
        backdropUrls = "https://image.tmdb.org/t/p/original/b$id.jpg",
        workRef = workRef,
    )

    @Test
    fun `rail twins share one cell and never eat a slot`() {
        val twin = punjabi(7)
        val items = homeRailDisplayItems(listOf(twin, twin.copy(), punjabi(8)), limit = 2)
        assertEquals(listOf(7, 8), items.map { it.id })
    }

    @Test
    fun `duplicate section key keeps first rail only`() {
        val pool = HomeSection(
            key = "language:punjabi", title = "Punjabi", type = null,
            items = listOf(punjabi(1)), language = "punjabi",
        )
        val dupe = pool.copy(title = "Punjabi again")
        val shown = visibleHomeRows(listOf(pool, dupe), hasContinueWatching = false)
        assertEquals(listOf("Punjabi"), shown.map { it.title })
    }

    @Test
    fun `hero twins of one work keep one slide`() {
        val a = punjabi(1, workRef = "work-1")
        val b = punjabi(2, workRef = "work-1")
        assertEquals(listOf(a), heroSlidesWithUsableArt(listOf(a, b)))
    }

    @Test
    fun `network facet chips have distinct lazy keys`() {
        val chips = browseFacetChips(
            FacetsResponse(
                networks = listOf(
                    NetworkFacetEntry(name = "Netflix", count = 10),
                    NetworkFacetEntry(name = "Amazon Prime", count = 5),
                ),
            ),
        )
        assertEquals(2, chips.size)
        assertEquals(2, chips.map { facetChipKey(it) }.distinct().size)
    }

    @Test
    fun `continue watching key separates v2 sentinel rows`() {
        fun tile(ref: String) = ResumeTile(
            post = punjabi(0), season = 1, episode = 1,
            positionMs = 1_000L, durationMs = 10_000L, workRef = ref,
        )
        assertTrue(continueWatchingKey(tile("a")) != continueWatchingKey(tile("b")))
        assertEquals(continueWatchingKey(tile("a")), continueWatchingKey(tile("a")))
    }

    @Test
    fun `see all keeps the facet the rail was fetched by`() {
        val punjabiRail = HomeSection(
            key = "language:punjabi", title = "Punjabi", type = null,
            language = "punjabi",
        )
        val southRail = HomeSection(
            key = "south_indian", title = "South Indian", type = null,
            industry = "south_indian",
        )
        val plainRail = HomeSection(key = "movie", title = "Movies", type = "movie")
        assertEquals("punjabi", homeRailSeeAllDoor(punjabiRail).language)
        assertEquals(null, homeRailSeeAllDoor(punjabiRail).industry)
        assertEquals("south_indian", homeRailSeeAllDoor(southRail).industry)
        assertFalse(homeRailSeeAllDoor(plainRail).facet)
    }

    @Test
    fun `home back warns first and exits only on second press in window`() {
        assertEquals(HomeBackAction.Warn, homeBackAction(nowMs = 10_000L, lastWarnMs = 0L))
        assertEquals(HomeBackAction.Exit, homeBackAction(nowMs = 11_500L, lastWarnMs = 10_000L))
        assertEquals(HomeBackAction.Warn, homeBackAction(nowMs = 13_000L, lastWarnMs = 10_000L))
    }

    @Test
    fun `tab fallback never inclusive pops the home anchor`() {
        val source = File(
            "src/main/kotlin/com/raddstream/app/ui/navigation/NavGraph.kt",
        ).readText()
        assertFalse(source.contains("inclusive = routePattern == Screen.Home.route"))
        assertTrue(source.contains("BackHandler(enabled = currentRoute == Screen.Home.route)"))
        assertTrue(source.contains("Press back again to exit"))
    }
}
