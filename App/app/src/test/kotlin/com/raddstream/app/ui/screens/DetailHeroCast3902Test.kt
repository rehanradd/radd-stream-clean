package com.raddstream.app.ui.screens

import com.google.gson.Gson
import com.raddstream.app.network.models.PersonResponse
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.viewmodel.personWorksToPosts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3902: Poison hero fallback + cast/person works wire. */
class DetailHeroCast3902Test {

    private fun poison() = PostDetail(
        id = 11, title = "Poison", year = 2019, contentType = "series",
        posterUrl = "https://image.tmdb.org/t/p/w342/poster.jpg",
        backdropUrls = "[\"https://image.tmdb.org/t/p/w1280/backdrop.jpg\"]",
        language = "Hindi",
    )

    @Test
    fun heroBackdropWithPosterUnderlayAndTitle() {
        val plan = detailHeroArtPlan(poison())
        assertEquals("https://image.tmdb.org/t/p/w1280/backdrop.jpg", plan.backdropUrl)
        assertEquals("https://image.tmdb.org/t/p/w342/poster.jpg", plan.posterUnderlayUrl)
        assertEquals("Poison", plan.title)
    }

    @Test
    fun failedBackdropFallsToPosterHeaderPlan() {
        val plan = detailHeroArtPlan(
            poison(),
            failedBackdrops = setOf("https://image.tmdb.org/t/p/w1280/backdrop.jpg"),
        )
        assertNull(plan.backdropUrl)
        assertEquals("https://image.tmdb.org/t/p/w342/poster.jpg", plan.posterUnderlayUrl)
        assertEquals("Poison", plan.title)
    }

    @Test
    fun noBackdropPosterStillPaints() {
        val plan = detailHeroArtPlan(poison().copy(backdropUrls = null))
        assertNull(plan.backdropUrl)
        assertEquals("https://image.tmdb.org/t/p/w342/poster.jpg", plan.posterUnderlayUrl)
    }

    @Test
    fun personWireWorksRolesYearsPosters() {
        val json = """
            {"success":true,"error":null,"data":{"id":67,"name":"Aftab Shivdasani",
             "photo_url":"https://image.tmdb.org/t/p/w185/a.jpg","biography":"",
             "works":[{"title_id":11,"title":"Poison","year":2019,
               "poster_url":"https://image.tmdb.org/t/p/w342/p.jpg",
               "type":"series","role":"actor","character":"Aditya"},
              {"title_id":11,"title":"Poison","year":2019,"type":"series",
               "role":"director"}]}}
        """.trimIndent()
        val person = Gson().fromJson(json, PersonResponse::class.java).data!!
        val (posts, roles) = personWorksToPosts(person.catalogWorks, "Actor", "Director")
        assertEquals(1, posts.size)
        assertEquals(11, posts[0].id)
        assertEquals(2019, posts[0].year)
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", posts[0].posterUrl)
        assertEquals("Actor · Aditya · Director", roles[11])
    }

    @Test
    fun detailWireCastAndDirectorPeople() {
        val json = """
            {"id":11,"title":"Poison",
             "cast_people":[{"name":"Aftab Shivdasani","character":"Aditya"}],
             "director_people":[{"name":"Vishal Pandya"}]}
        """.trimIndent()
        val detail = Gson().fromJson(json, PostDetail::class.java)
        assertEquals("Aditya", detail.castPeople!!.single().character)
        assertEquals("Vishal Pandya", detail.directorPeople!!.single().name)
    }
}
