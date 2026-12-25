package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireBrowseResponse
import com.raddstream.app.ui.components.LogoPlateTone
import com.raddstream.app.ui.components.channelMonogram
import com.raddstream.app.ui.components.liveLogoUrl
import com.raddstream.app.ui.components.liveTvLogoPrefetchUrls
import com.raddstream.app.ui.components.logoPlateTone
import com.raddstream.app.ui.components.posterCastLine
import com.raddstream.app.ui.components.topCastLine
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Limrun APK4761 lane: live channel logos + Search cast.
 * Real logo paints on a plate its artwork reads on; missing/broken
 * is the consistent monogram plate. Search rows paint top-2 cast
 * from the live `cast_names` wire in every stored shape, and a
 * missing cast line is reserved so rows never jump.
 */
@RunWith(RobolectricTestRunner::class)
class LiveLogoSearchCastLaneTest {

    @get:Rule
    val compose = createComposeRule()

    private fun channel(name: String, logoUrl: String) = LiveTvChannel(
        id = 1, name = name, category = "News", country = "PK",
        language = "Urdu", logoUrl = logoUrl, streamId = "s1",
    )

    @Test
    fun `logo url upgrades http and protocol relative, blank is monogram`() {
        assertEquals("https://cdn.test/geo.png", liveLogoUrl("http://cdn.test/geo.png"))
        assertEquals("https://cdn.test/geo.png", liveLogoUrl("//cdn.test/geo.png"))
        assertEquals("https://cdn.test/geo.png", liveLogoUrl(" https://cdn.test/geo.png "))
        assertNull(liveLogoUrl(""))
        assertNull(liveLogoUrl(null))
        // Prefetch warms the exact URL the plate paints (one cache key).
        assertEquals(
            listOf("https://cdn.test/geo.png"),
            liveTvLogoPrefetchUrls(
                listOf(
                    channel("Geo News", "http://cdn.test/geo.png"),
                    channel("Geo News", "https://cdn.test/geo.png"),
                    channel("ARY News", ""),
                ),
            ),
        )
    }

    @Test
    fun `plate tone follows the artwork, never a blank white box`() {
        // No bitmap yet / missing / broken: dark monogram plate.
        assertEquals(LogoPlateTone.Dark, logoPlateTone(null, 0f))
        // White ink on transparency: dark plate, logo visible.
        assertEquals(LogoPlateTone.Dark, logoPlateTone(0.95f, 0.1f))
        // Dark or coloured ink on transparency: light plate.
        assertEquals(LogoPlateTone.Light, logoPlateTone(0.1f, 0.1f))
        assertEquals(LogoPlateTone.Light, logoPlateTone(0.45f, 0.2f))
        // Opaque logo keeps a plate matching its own background.
        assertEquals(LogoPlateTone.Light, logoPlateTone(0.9f, 1f))
        assertEquals(LogoPlateTone.Dark, logoPlateTone(0.1f, 1f))
        assertEquals("GN", channelMonogram("Geo News"))
        assertNull(channelMonogram(""))
    }

    @Test
    fun `missing logo paints the monogram plate, not a blank box`() {
        compose.setContent {
            RaddStreamTheme {
                LiveTvLogoPlate(
                    channel("Geo News", ""),
                    Modifier.size(width = 56.dp, height = 40.dp),
                )
            }
        }
        compose.onNodeWithText("GN", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `top two cast paints from every stored shape`() {
        assertEquals("Shah Rukh Khan, Nayanthara",
            topCastLine("Shah Rukh Khan, Nayanthara, Vijay Sethupathi"))
        assertEquals("Aamir Khan, Kareena Kapoor",
            topCastLine("Aamir Khan • Kareena Kapoor • R. Madhavan"))
        assertEquals("Aamir Khan, Kareena Kapoor",
            topCastLine("Cast: Aamir Khan | Kareena Kapoor"))
        assertEquals("Aamir Khan, Kareena Kapoor",
            topCastLine("['Aamir Khan', 'Kareena Kapoor', 'R. Madhavan']"))
        assertEquals("Aamir Khan, Kareena Kapoor",
            topCastLine("Aamir Khan and Kareena Kapoor"))
        // Lowercase scraped names still paint; duplicates collapse.
        assertEquals("aamir khan, Kareena Kapoor",
            topCastLine("aamir khan, Aamir Khan, Kareena Kapoor"))
        assertNull(topCastLine(null))
        assertNull(topCastLine("unknown"))
        assertNull(topCastLine("n/a"))
    }

    @Test
    fun `search wire cast_names maps string and array to the row cast line`() {
        val gson = buildRaddGson()
        val stringWire = gson.fromJson(
            """{"ok":true,"items":[{"id":7,"title":"Jawan","work_type":"movie",""" +
                """"cast_names":"Shah Rukh Khan, Nayanthara, Vijay Sethupathi"}]}""",
            WireBrowseResponse::class.java,
        )
        assertEquals(
            "Shah Rukh Khan, Nayanthara",
            posterCastLine(stringWire.items.single().toPost()),
        )
        // An array shape must not kill the whole search page.
        val arrayWire = gson.fromJson(
            """{"ok":true,"items":[{"id":7,"title":"Jawan","work_type":"movie",""" +
                """"cast_names":["Shah Rukh Khan","Nayanthara"]}]}""",
            WireBrowseResponse::class.java,
        )
        assertEquals(
            "Shah Rukh Khan, Nayanthara",
            posterCastLine(arrayWire.items.single().toPost()),
        )
        // v1 Post wire, same truth.
        val post = gson.fromJson(
            """{"id":7,"title":"Jawan","cast_names":["Shah Rukh Khan","Nayanthara"]}""",
            Post::class.java,
        )
        assertEquals("Shah Rukh Khan, Nayanthara", posterCastLine(post))
    }

    @Test
    fun `person role label paints wire type only when it says something`() {
        assertEquals("Actor", personRoleLabel("actor"))
        assertEquals("Director", personRoleLabel(" Director "))
        assertNull(personRoleLabel("person"))
        assertNull(personRoleLabel(null))
        assertNull(personRoleLabel(""))
    }

    @Test
    fun `missing cast row keeps the same geometry as a cast row`() {
        val withCast = Post(
            id = 1, title = "Jawan", cleanTitle = "Jawan", year = 2023,
            contentType = "movie", language = "Hindi",
            castNames = "Shah Rukh Khan, Nayanthara",
        )
        val withoutCast = withCast.copy(id = 2, title = "Salaar", cleanTitle = "Salaar", castNames = null)
        compose.setContent {
            RaddStreamTheme {
                Box(Modifier.size(width = 360.dp, height = 400.dp)) {
                    Column {
                        SearchResultListRow(post = withCast, onClick = {})
                        SearchResultListRow(post = withoutCast, onClick = {})
                    }
                }
            }
        }
        compose.onNodeWithText("Shah Rukh Khan, Nayanthara", useUnmergedTree = true)
            .assertIsDisplayed()
        val firstTitle = compose.onNodeWithText("Jawan", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val secondTitle = compose.onNodeWithText("Salaar", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val firstMeta = compose.onAllNodesWithText("2023 · Movie", useUnmergedTree = true)[0]
            .fetchSemanticsNode().boundsInRoot
        // Reserved cast line: title-to-meta rhythm is identical and
        // the second row starts exactly one row-height below.
        assertTrue("meta below title", firstMeta.top > firstTitle.top)
        assertTrue(
            "rows stack without a jump: ${secondTitle.top - firstTitle.top}",
            (secondTitle.top - firstTitle.top) in 70f..90f,
        )
    }
}
