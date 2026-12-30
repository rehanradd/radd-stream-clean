package com.raddstream.app.ui.navigation

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The network route carries a free-text network name as a path
 * argument. The encoder percent-encodes it; Navigation
 * percent-decodes it once before the destination reads it. The
 * destination must NOT decode again: the second (form) decode turned
 * a literal '+' into a space and a literal "%20"/"%25" into a
 * space/'%', so the network page looked up a name nobody tapped.
 * Same rule Player/Embed/PlayerLocal already had.
 */
class NetworkRouteTest {

    /**
     * Navigation's one decode. For this encoder's output (space as
     * %20, plus as %2B) URLDecoder is the same decode Uri.decode
     * performs; neither sees a literal '+' from the encoder.
     */
    private fun navigationDecoded(routePart: String): String =
        URLDecoder.decode(routePart, StandardCharsets.UTF_8.name())

    private fun roundTrip(name: String) {
        val route = Screen.Network.createRoute(name)
        assertEquals(1, route.count { it == '/' })
        val part = route.removePrefix("network/")
        assertEquals(name, Screen.Network.decode(navigationDecoded(part)))
    }

    @Test
    fun `plus in network name stays a plus`() {
        roundTrip("A+B")
        roundTrip("HBO+ Max")
        // What Navigation hands over is already the original text.
        assertEquals("A+B", Screen.Network.decode("A+B"))
    }

    @Test
    fun `literal percent escapes in network name stay literal`() {
        roundTrip("50%20off")
        roundTrip("100%25 Fun")
        assertEquals("50%20off", Screen.Network.decode("50%20off"))
        assertEquals("100%25 Fun", Screen.Network.decode("100%25 Fun"))
    }

    @Test
    fun `spaces percent unicode and query text round trip exactly`() {
        roundTrip("HBO Max 100% Hindi")
        roundTrip("Amélie ☃ नमस्ते")
        // Query-shaped text is data in a path segment, never a query.
        roundTrip("Net?a=b&c=d")
        roundTrip("A/B?x=1%2F2")
    }
}
