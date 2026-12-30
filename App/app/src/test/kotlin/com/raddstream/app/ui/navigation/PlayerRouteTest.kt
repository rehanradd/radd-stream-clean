package com.raddstream.app.ui.navigation

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The player route carries an opaque handle + free-text title. The
 * encoder percent-encodes both; Navigation percent-decodes each path
 * argument once before the destination reads it. The destination must
 * NOT decode again: the second (form) decode turned a literal '+'
 * into a space and a literal "%20"/"%25" in a title into a space/'%',
 * so the handle sent to the redirector and the title shown were not
 * the ones Detail handed over. Same rule PlayerLocal already had.
 */
class PlayerRouteTest {

    /**
     * Navigation's one decode. For this encoder's output (space as
     * %20, plus as %2B) URLDecoder is the same decode Uri.decode
     * performs; neither sees a literal '+' from the encoder.
     */
    private fun navigationDecoded(routePart: String): String =
        URLDecoder.decode(routePart, StandardCharsets.UTF_8.name())

    private fun roundTrip(handle: String, title: String) {
        val route = Screen.Player.createRoute(handle, title)
        assertEquals(2, route.count { it == '/' })
        val parts = route.removePrefix("player/").split('/')
        assertEquals(handle, Screen.Player.decodeStreamId(navigationDecoded(parts[0])))
        assertEquals(title, Screen.Player.decodeTitle(navigationDecoded(parts[1])))
    }

    @Test
    fun `plus in handle and title stays a plus`() {
        roundTrip("lh+7", "A+B")
        // What Navigation hands over is already the original text.
        assertEquals("A+B", Screen.Player.decodeTitle("A+B"))
        assertEquals("lh+7", Screen.Player.decodeStreamId("lh+7"))
    }

    @Test
    fun `literal percent escapes in title stay literal`() {
        roundTrip("h%20x", "50%20off")
        roundTrip("h%25x", "100%25 Fun")
        assertEquals("50%20off", Screen.Player.decodeTitle("50%20off"))
        assertEquals("100%25 Fun", Screen.Player.decodeTitle("100%25 Fun"))
    }

    @Test
    fun `spaces percent and unicode round trip exactly`() {
        roundTrip("lh/7?x=1%2F2", "Amélie ☃ (2024) 100% Hindi")
        roundTrip("handle", "नमस्ते दुनिया + Café")
    }
}
