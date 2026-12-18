package com.raddstream.app.ui.navigation

import com.raddstream.app.viewmodel.actorNameFromNavArg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 3496: tapping Noriaki Sugiyama opened "Noriaki+Sugiyama" — the route
 * codec used URLEncoder (form encoding: space → '+'), but a path
 * segment is not a query string and Navigation leaves '+' literal, so
 * the person lookup, the bio and the works search all missed. The
 * route must carry %20, and the ViewModel must still rescue a legacy
 * plus-encoded name out of saved state.
 */
class ActorRouteTest {

    @Test
    fun `a spaced name routes with percent-20, never plus`() {
        val route = Screen.Actor.createRoute("Noriaki Sugiyama")
        assertEquals("actor/Noriaki%20Sugiyama", route)
        assertFalse(route.contains('+'))
        assertEquals(
            "Noriaki Sugiyama",
            Screen.Actor.decode(route.removePrefix("actor/")),
        )
    }

    @Test
    fun `a literal plus survives the round trip`() {
        val route = Screen.Actor.createRoute("A+B")
        assertEquals("actor/A%2BB", route)
        assertEquals("A+B", Screen.Actor.decode(route.removePrefix("actor/")))
    }

    @Test
    fun `nav arg shapes all read as the plain name`() {
        // Current route: Navigation already percent-decoded it.
        assertEquals("Noriaki Sugiyama", actorNameFromNavArg("Noriaki Sugiyama"))
        // An escape still visible (route never decoded).
        assertEquals("Noriaki Sugiyama", actorNameFromNavArg("Noriaki%20Sugiyama"))
        // Legacy form-encoded route in saved state (the 3496 bug).
        assertEquals("Noriaki Sugiyama", actorNameFromNavArg("Noriaki+Sugiyama"))
        // A name carrying both a space and a plus keeps its plus.
        assertEquals("A+B C", actorNameFromNavArg("A+B C"))
        assertEquals("", actorNameFromNavArg(""))
    }

    @Test
    fun `search query args also carry percent-20`() {
        // The same codec builds Search routes; a plus there read as a
        // literal plus in the query field for the same reason.
        assertEquals(
            "search?query=Junko%20Takeuchi",
            Screen.Search.createRoute("Junko Takeuchi"),
        )
    }
}
