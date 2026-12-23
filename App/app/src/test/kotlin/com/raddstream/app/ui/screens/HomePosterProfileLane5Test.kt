package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.UserWords
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane5 (23 Dec 2026): Home poster + Profile fixes.
 * 1. Shared wrong-poster guard covered hero+rails only — Continue
 *    Watching and the My List strip still painted the shared art.
 * 2. Landing prefetch warmed raw sections (deduped/filtered/shared
 *    posters nobody sees) instead of the display rows.
 * 3. Continue Watching thumbs tried only the first poster candidate.
 * 4. PosterCard ignored posterOnly and keyed its candidate index on
 *    the first candidate only.
 * 5. Profile painted "Created: " with a blank/future date, a false
 *    My List 0 while loading, and could strand the sign-out dialog
 *    over a guest/kids profile.
 */
class HomePosterProfileLane5Test {

    private fun post(id: Int, title: String, poster: String?) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = 2024,
        contentType = "movie",
        posterUrl = poster,
    )

    @Test
    fun sharedPosterAcrossHomeSurfacesIsDroppedEverywhere() {
        val hero = post(1, "Alpha", "https://img.example/shared.jpg")
        val rail = post(2, "Beta", "https://img.example/beta.jpg")
        val resume = post(3, "Gamma", "https://img.example/shared.jpg")
        val saved = post(4, "Delta", "https://img.example/shared.jpg")
        val shared = UserWords.sharedPosterUrls(listOf(hero, rail, resume, saved)).keys
        assertEquals(setOf("https://img.example/shared.jpg"), shared)
        // The guard Home applies per surface: shared -> null, own art kept.
        fun guarded(p: Post) =
            if (p.posterUrl?.trim() in shared) p.copy(posterUrl = null) else p
        assertEquals(null, guarded(hero).posterUrl)
        assertEquals(null, guarded(resume).posterUrl)
        assertEquals(null, guarded(saved).posterUrl)
        assertEquals("https://img.example/beta.jpg", guarded(rail).posterUrl)
    }

    @Test
    fun profileDateRejectsBlankAndFuture() {
        assertEquals("", formatAccountDay(Double.NaN))
        assertEquals("", formatAccountDay(0.0))
        val farFuture = System.currentTimeMillis() / 1_000.0 + 30.0 * 86_400.0
        assertEquals("", formatAccountDay(farFuture))
        assertTrue(formatAccountDay(1_700_000_000.0).isNotBlank())
    }

    @Test
    fun homeWiringPins() {
        val home = source("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("displayContinueWatching"))
        assertTrue(home.contains("displaySavedPosts"))
        assertTrue(home.contains("homeRailPrefetchUrls(displayRows)"))
        assertFalse(home.contains("homeRailPrefetchUrls(state.visibleSections)"))
        assertTrue(home.contains("View all Continue watching"))
    }

    @Test
    fun posterWiringPins() {
        val card = source("ui/components/PosterCard.kt")
        assertTrue(card.contains("if (!posterOnly) Row("))
        assertTrue(card.contains("remember(post.id, post.workId, posterCandidates)"))
        assertTrue(card.contains("CardGeometry.HOME_POSTER_ASPECT else CardGeometry.POSTER_ASPECT"))
        val resume = source("ui/components/ContinueWatchingRow.kt")
        assertTrue(resume.contains("ContinueThumb(tile.post, thumbModifier)"))
        assertTrue(resume.contains("onLoadFailed = { if (index < candidates.lastIndex) index++ }"))
    }

    @Test
    fun profileWiringPins() {
        val profile = source("ui/screens/ProfileScreen.kt")
        assertTrue(profile.contains("if (!state.signedIn || kidsMode) showSignOutConfirm = false"))
        assertTrue(profile.contains("count = if (state.isLoading) null else state.myList.size"))
        assertTrue(!profile.contains("Created:"))
        assertTrue(!profile.contains("Last opened:"))
        assertTrue(profile.contains("state.paywallVisible && !state.isVip"))
    }

    private fun source(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) {
                return File(
                    dir,
                    "App/app/src/main/kotlin/com/raddstream/app/$rel",
                ).readText()
            }
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }
}
