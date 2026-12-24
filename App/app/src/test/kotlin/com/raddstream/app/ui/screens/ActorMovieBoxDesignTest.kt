package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorMovieBoxDesignTest {
    private fun src(path: String) = listOf(File(path), File("App/$path"), File("../$path")).first { it.isFile }.readText()
    @Test fun actorHeroInfoFilmography() {
        val actor = src("app/src/main/kotlin/com/raddstream/app/ui/screens/ActorScreen.kt")
        val geo = src("app/src/main/kotlin/com/raddstream/app/ui/layout/CardGeometry.kt")
        assertTrue(geo.contains("ACTOR_HERO_HEIGHT_DP: Int = 460"))
        assertTrue(actor.contains("ActorHero("))
        assertTrue(actor.contains("Text(\"Info\""))
        assertTrue(actor.contains("Filmography (${'$'}{state.visibleWorks.size})"))
        assertTrue(actor.contains("Show More"))
    }
}
