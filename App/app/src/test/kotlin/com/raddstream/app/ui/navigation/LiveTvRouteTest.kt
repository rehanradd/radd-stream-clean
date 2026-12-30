package com.raddstream.app.ui.navigation

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The Live TV route carries the tapped channel's stream id as a query
 * argument. The encoder percent-encodes it; Navigation
 * percent-decodes the query value once before the destination reads
 * it. The destination must NOT decode again: the second (form) decode
 * turned a literal '+' into a space and a literal "%20"/"%25" into a
 * space/'%', so Live TV preselected a channel id that never existed.
 * Same rule Player/Embed/PlayerLocal already had.
 */
class LiveTvRouteTest {

    /**
     * Navigation's one decode. For this encoder's output (space as
     * %20, plus as %2B) URLDecoder is the same one decode; the
     * destination must not decode a second time.
     */
    private fun navigationDecoded(routePart: String): String =
        URLDecoder.decode(routePart, StandardCharsets.UTF_8.name())

    private fun roundTrip(streamId: String) {
        val route = Screen.LiveTv.createRoute(streamId)
        val value = route.removePrefix("live_tv?channel=")
        // The encoded value can never split into extra query
        // parameters or a second path segment.
        assertFalse(value.contains('&'))
        assertFalse(value.contains('?'))
        assertFalse(value.contains('/'))
        assertEquals(streamId, Screen.LiveTv.decodeChannel(navigationDecoded(value)))
    }

    @Test
    fun `blank channel is the plain tab`() {
        assertEquals("live_tv", Screen.LiveTv.createRoute())
        assertEquals("live_tv", Screen.LiveTv.createRoute("  "))
    }

    @Test
    fun `plus in channel id stays a plus`() {
        roundTrip("ch+7")
        // What Navigation hands over is already the original text.
        assertEquals("ch+7", Screen.LiveTv.decodeChannel("ch+7"))
    }

    @Test
    fun `literal percent escapes in channel id stay literal`() {
        roundTrip("ch%20x")
        roundTrip("ch%25x")
        assertEquals("ch%20x", Screen.LiveTv.decodeChannel("ch%20x"))
        assertEquals("ch%25x", Screen.LiveTv.decodeChannel("ch%25x"))
    }

    @Test
    fun `spaces percent unicode and query text round trip exactly`() {
        roundTrip("stream/8?x")
        roundTrip("ch?a=b&c=d")
        roundTrip("Amélie ☃ 100% Hindi")
        roundTrip("नमस्ते + Café")
    }
}
