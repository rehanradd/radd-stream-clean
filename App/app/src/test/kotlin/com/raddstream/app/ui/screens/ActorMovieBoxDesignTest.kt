package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.Post
import com.raddstream.app.viewmodel.ActorUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorMovieBoxDesignTest {
    private fun src(path: String) = listOf(File(path), File("App/$path"), File("../$path")).first { it.isFile }.readText()
    @Test fun actorHeroInfoFilmography() {
        val actor = src("app/src/main/kotlin/com/raddstream/app/ui/screens/ActorScreen.kt")
        val geo = src("app/src/main/kotlin/com/raddstream/app/ui/layout/CardGeometry.kt")
        assertTrue(geo.contains("ACTOR_HERO_HEIGHT_DP: Int = 320"))
        assertTrue(actor.contains("ActorHero("))
        assertTrue(actor.contains("Text(\"Info\""))
        assertTrue(actor.contains("Filmography (${'$'}{state.visibleWorks.size})"))
        assertTrue(actor.contains("Show More"))
        // Collapsing compact header: back + avatar + name on scroll.
        assertTrue(actor.contains("showCompactHeader"))
        assertTrue(actor.contains("rememberLazyListState"))
    }
    @Test fun moreDetailsSheetStarringGrid() {
        val cast = src("app/src/main/kotlin/com/raddstream/app/ui/components/CastRow.kt")
        val detail = src("app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
        assertTrue(cast.contains("MoreDetailsCastSheet"))
        assertTrue(cast.contains("Starring (${'$'}{people.size})"))
        assertTrue(cast.contains("people.chunked(4)"))
        assertTrue(cast.contains("aspectRatio(CardGeometry.PERSON_PHOTO_ASPECT)"))
        // Detail v8 exact More sheet lives in DetailScreen itself:
        // poster/title/meta, Storyline, Details, Starring cast cards
        // in a 3-column grid on phone (compact, recommendations stay
        // reachable); wider windows add people columns via the shared
        // ResponsiveLayout rule (phone 3 pinned in ResponsiveLayoutTest).
        assertTrue(detail.contains("private fun DetailMoreSheet("))
        assertTrue(detail.contains("ResponsiveLayout.peopleColumns("))
        assertTrue(detail.contains("people.chunked(peopleColumns)"))
        assertTrue(detail.contains("DetailCastCard("))
    }
    @Test fun filmographyDedupesSameWork() {
        val state = ActorUiState(
            works = listOf(
                Post(id = 7, title = "Dracula 2000", year = 2000),
                Post(id = 7, title = "Dracula 2000 [Hindi]", year = 2000),
                Post(id = 8, title = "Skincare", year = 2024),
            ),
        )
        assertEquals(listOf(7, 8), state.visibleWorks.map { it.id })
    }

    @Test fun relatedCelebritiesAndHeartFollow() {
        val actor = src("app/src/main/kotlin/com/raddstream/app/ui/screens/ActorScreen.kt")
        val models = src("app/src/main/kotlin/com/raddstream/app/network/models/Models.kt")
        val store = src("app/src/main/kotlin/com/raddstream/app/data/FollowedPeopleStore.kt")
        assertTrue(actor.contains("Related Celebrities"))
        assertTrue(actor.contains("titles together"))
        assertTrue(actor.contains("ic_action_favorite_filled"))
        assertTrue(models.contains("related_people"))
        assertTrue(store.contains("followed_people"))
    }

    @Test fun compactHeaderWaitsForHeroInPixelsNotRawDp() {
        // 320dp hero on a 3x phone = 960px: offset 321px (~107dp,
        // hero still visible) must not show the compact bar/second
        // Back; past the hero, or on the next item, it must.
        assertFalse(actorCompactHeaderVisible(0, 321, 960f))
        assertFalse(actorCompactHeaderVisible(0, 960, 960f))
        assertTrue(actorCompactHeaderVisible(0, 961, 960f))
        assertTrue(actorCompactHeaderVisible(1, 0, 960f))
        val actor = src("app/src/main/kotlin/com/raddstream/app/ui/screens/ActorScreen.kt")
        assertFalse(actor.contains("firstVisibleItemScrollOffset > 320"))
        assertTrue(actor.contains("ACTOR_HERO_HEIGHT_DP.dp.toPx()"))
    }
}
