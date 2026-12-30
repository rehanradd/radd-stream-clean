package com.raddstream.app.ui.navigation

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The provider-page route carries the server's OPAQUE HANDLE, exactly like [Screen.Player]'s does,
 * and for the same reason: a route argument survives into the back stack, into saved state and into
 * a deep link, so an address put here is an address that has left the app.
 */
class EmbedRouteTest {

    /**
     * Navigation's NavType.StringType Uri.decodes a path argument once
     * before the destination reads it. For this encoder's output
     * (space as %20, plus as %2B) URLDecoder is the same one decode;
     * the destination must not decode a second time.
     */
    private fun navigationDecoded(routePart: String): String =
        URLDecoder.decode(routePart, StandardCharsets.UTF_8.name())

    private val title = "Gunday (2024) Hindi Dubbed"

    @Test
    fun `a handle carrying route separators survives the round trip`() {
        val handle = "lh/7?x=1%2F2"
        val route = Screen.Embed.createRoute(handle, title)
        assertEquals(2, route.count { it == '/' })
        val parts = route.removePrefix("embed/").split('/')
        assertEquals(handle, Screen.Embed.decodeStreamId(navigationDecoded(parts[0])))
        assertEquals(title, Screen.Embed.decodeTitle(navigationDecoded(parts[1])))
    }

    @Test
    fun `the route never carries a url`() {
        val route = Screen.Embed.createRoute("https://host.example/embed/abc", "Film")
        // Two separators, ever: the route's own, and nothing from the value put into it. A
        // scheme's `://` surviving here would mean Navigation sees a path this app never made.
        assertEquals(2, route.count { it == '/' })
        assertFalse(route.contains("://"))
        val parts = route.removePrefix("embed/").split('/')
        assertEquals(
            "https://host.example/embed/abc",
            Screen.Embed.decodeStreamId(navigationDecoded(parts[0])),
        )
    }

    @Test
    fun `plus percent and unicode titles survive exactly`() {
        // Regression: the destination decoded a second time, so a
        // literal '+' became a space and a literal "%20" became a
        // space too. Navigation already decoded once; what it hands
        // over is the original text.
        for (title in listOf("A+B", "50%20off", "100%25 Fun", "Amélie ☃", "A+B 100% Film")) {
            val parts = Screen.Embed.createRoute("h+1%20x", title)
                .removePrefix("embed/").split('/')
            assertEquals("h+1%20x", Screen.Embed.decodeStreamId(navigationDecoded(parts[0])))
            assertEquals(title, Screen.Embed.decodeTitle(navigationDecoded(parts[1])))
        }
        // The already-decoded argument itself passes through untouched.
        assertEquals("A+B", Screen.Embed.decodeTitle("A+B"))
        assertEquals("50%20off", Screen.Embed.decodeTitle("50%20off"))
    }

    @Test
    fun `the route template names the arguments the screen reads`() {
        assertEquals("embed/{streamId}/{title}", Screen.Embed.route)
        assertEquals("streamId", Screen.Embed.ARG_STREAM_ID)
        assertEquals("title", Screen.Embed.ARG_TITLE)
    }
}
