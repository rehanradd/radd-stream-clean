package com.raddstream.app.ui.navigation

import com.raddstream.app.viewmodel.actorNameFromNavArg
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 3496: tapping Noriaki Sugiyama opened "Noriaki+Sugiyama" — the route
 * codec used URLEncoder (form encoding: space → '+'), but a path
 * segment is not a query string and Navigation leaves '+' literal, so
 * the person lookup, the bio and the works search all missed. The
 * route must carry %20.
 *
 * The destination must NOT decode a second time either: Navigation
 * percent-decodes the path argument once, so what the ViewModel
 * reads IS the original name. The old "legacy rescue" decoded again
 * and rewrote a bare '+', turning a literal "%20"/"%25" into a
 * space/'%' and "A+B" into "A B" — the same single-decode rule
 * Player/Network/LiveTv already follow.
 */
class ActorRouteTest {

    /**
     * Navigation's one decode. For this encoder's output (space as
     * %20, plus as %2B) URLDecoder is the same decode Uri.decode
     * performs; neither sees a literal '+' from the encoder.
     */
    private fun navigationDecoded(routePart: String): String =
        URLDecoder.decode(routePart, StandardCharsets.UTF_8.name())

    private fun roundTrip(name: String) {
        val route = Screen.Actor.createRoute(name)
        assertEquals(1, route.count { it == '/' })
        val navArg = navigationDecoded(route.removePrefix("actor/"))
        assertEquals(name, Screen.Actor.decode(navArg))
        assertEquals(name, actorNameFromNavArg(navArg))
    }

    @Test
    fun `a spaced name routes with percent-20, never plus`() {
        val route = Screen.Actor.createRoute("Noriaki Sugiyama")
        assertEquals("actor/Noriaki%20Sugiyama", route)
        assertFalse(route.contains('+'))
        roundTrip("Noriaki Sugiyama")
    }

    @Test
    fun `a literal plus survives the round trip`() {
        assertEquals("actor/A%2BB", Screen.Actor.createRoute("A+B"))
        roundTrip("A+B")
        roundTrip("A+B C")
        // What Navigation hands over is already the original text:
        // a bare plus is a plus, never a rescued space.
        assertEquals("A+B", actorNameFromNavArg("A+B"))
    }

    @Test
    fun `literal percent escapes in a name stay literal`() {
        roundTrip("50%20off")
        roundTrip("100%25 Fun")
        assertEquals("50%20off", actorNameFromNavArg("50%20off"))
        assertEquals("100%25 Fun", actorNameFromNavArg("100%25 Fun"))
        assertEquals("100% Fun", actorNameFromNavArg("100% Fun"))
    }

    @Test
    fun `unicode and query-like names round trip exactly`() {
        roundTrip("Amélie ☃")
        roundTrip("नमस्ते दुनिया + Café")
        roundTrip("Who?x=1&y=2")
        roundTrip("A/B#C")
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
