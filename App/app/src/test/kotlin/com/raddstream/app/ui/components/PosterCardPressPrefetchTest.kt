package com.raddstream.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Instant gaps (13 Dec 2026): finger-down poster prefetch. The press
 * hook rides the tile's existing interaction source
 * (PressInteraction.Press on finger-down), so it must fire BEFORE the
 * click it precedes, and it must not break the two gestures it
 * observes: a tap still clicks, and a scroll starting on a tile
 * still scrolls without clicking.
 */
@RunWith(RobolectricTestRunner::class)
class PosterCardPressPrefetchTest {

    @get:Rule
    val compose = createComposeRule()

    private fun post(id: Int) = Post(
        id = id,
        title = "Inception $id",
        cleanTitle = "Inception $id",
        year = 2010,
        contentType = "movie",
    )

    @Test
    fun `press fires before click on a real touch tap`() {
        val events = mutableListOf<String>()
        compose.setContent {
            RaddStreamTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalPosterPressPrefetch provides { events += "press:${it.id}" },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                        PosterCard(
                            post = post(1),
                            modifier = Modifier.width(100.dp),
                            onClick = { events += "click" },
                        )
                    }
                }
            }
        }
        compose.onNode(hasContentDescription("Inception 1, 2010 · Movie, Original audio", substring = false))
            .performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(listOf("press:1", "click"), events)
    }

    @Test
    fun `a scroll starting on a tile scrolls and does not click`() {
        var presses = 0
        var clicks = 0
        var listState: LazyListState? = null
        compose.setContent {
            RaddStreamTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalPosterPressPrefetch provides { presses++ },
                ) {
                    val state = rememberLazyListState()
                    listState = state
                    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                        items((1..20).toList()) { id ->
                            PosterCard(
                                post = post(id),
                                modifier = Modifier.width(100.dp),
                                onClick = { clicks++ },
                            )
                        }
                    }
                }
            }
        }
        compose.onNode(hasContentDescription("Inception 1, 2010 · Movie, Original audio", substring = false)).performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("scroll did not move the list", (listState?.firstVisibleItemIndex ?: 0) > 0)
        assertEquals("a scroll must not click a tile", 0, clicks)
        assertTrue("finger-down should still have prefetched", presses >= 1)
    }
}
