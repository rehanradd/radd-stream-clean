package com.raddstream.app.ui.navigation

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The offline route must carry a finished download's own content/file URI through
 * the back stack unchanged, and it must encode the URI so its slashes cannot be
 * mistaken for path separators by Navigation.
 */
class PlayerLocalRouteTest {

    private val title = "Example Film (2024) 1080p"

    /**
     * Navigation's NavType.StringType Uri.decodes a path argument once
     * before the destination reads it. For this encoder's output (space
     * as %20, plus as %2B) URLDecoder is the same one decode; the
     * destination must not decode a second time (lane 7).
     */
    private fun navigationDecoded(routePart: String): String =
        URLDecoder.decode(routePart, StandardCharsets.UTF_8.name())

    @Test
    fun contentUriRoundTrips() {
        val uri = "content://media/external/video/media/42"
        val route = Screen.PlayerLocal.createRoute(uri, title)
        assertEquals(2, route.count { it == '/' })
        val encoded = route.removePrefix("player_local/")
        val parts = encoded.split('/')
        assertEquals(uri, Screen.PlayerLocal.decode(navigationDecoded(parts[0])))
        assertEquals(title, Screen.PlayerLocal.decode(navigationDecoded(parts[1])))
    }

    @Test
    fun fileUriRoundTrips() {
        val uri = "file:///storage/emulated/0/Movies/RaddStream/Example%20Film.mp4"
        val route = Screen.PlayerLocal.createRoute(uri, title)
        val parts = route.removePrefix("player_local/").split('/')
        // Exact %20 URI back: this string is the staged sidecar/scope/
        // resume key, so a space URI here loses audio, CC and resume.
        assertEquals(uri, Screen.PlayerLocal.decode(navigationDecoded(parts[0])))
        assertTrue(parts[0].startsWith("file%3A%2F%2F"))
    }

    @Test
    fun documentUriAndPlusPercentTitleRoundTripExactly() {
        val uri =
            "content://com.android.externalstorage.documents/document/primary%3AMovies%2FA%2BB%20100%25.mkv"
        val route = Screen.PlayerLocal.createRoute(uri, "A+B 100% Film")
        val parts = route.removePrefix("player_local/").split('/')
        assertEquals(uri, Screen.PlayerLocal.decode(navigationDecoded(parts[0])))
        assertEquals("A+B 100% Film", Screen.PlayerLocal.decode(navigationDecoded(parts[1])))
    }
}
