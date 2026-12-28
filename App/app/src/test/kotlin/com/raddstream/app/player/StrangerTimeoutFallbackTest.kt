package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.DEFAULT_PER_RECIPE_TIMEOUT_MS
import com.raddstream.app.player.recipe.PROBE_MAX_BODY_BYTES
import com.raddstream.app.player.recipe.audioRenditionUri
import com.raddstream.app.player.recipe.timeoutForRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stranger Things S1E1 (APK4365): streaming Auto + manual 720p
 * black/Retry, same copy download+offline PASS. Every copy is a
 * multi-step recipe; on a slow network mint+probe outran the flat
 * 9.5 s per-recipe budget and the 9 s start watchdog killed
 * progressing loads. Budgets now scale / extend, dead loads keep
 * the old fast failover.
 */
class StrangerTimeoutFallbackTest {

    private fun recipe(fetchSteps: Int): WireRecipe = WireRecipe(
        recipeId = "r1",
        recipeVersion = 1,
        rank = 1,
        steps = (1..fetchSteps).map {
            WireRecipeStep(type = "get", url = "https://example.invalid/$it", out = "s$it")
        } + WireRecipeStep(
            type = "extract", from = "s1.body", pattern = "(https://[^ ]+)", out = "file_url",
        ),
    )

    @Test
    fun `two step recipe keeps base budget`() {
        assertEquals(DEFAULT_PER_RECIPE_TIMEOUT_MS, timeoutForRecipe(recipe(2)))
        assertEquals(DEFAULT_PER_RECIPE_TIMEOUT_MS, timeoutForRecipe(recipe(1)))
    }

    @Test
    fun `multi step recipe budget scales with fetch steps`() {
        // vstream shape: page + tiers + mint + probe = 4 fetches.
        assertEquals(DEFAULT_PER_RECIPE_TIMEOUT_MS + 10_000L, timeoutForRecipe(recipe(4)))
        assertTrue(timeoutForRecipe(recipe(6)) > timeoutForRecipe(recipe(4)))
        assertTrue(timeoutForRecipe(recipe(20)) <= 40_000L)
    }

    @Test
    fun `probe body cap is small`() {
        assertEquals(128 * 1024, PROBE_MAX_BODY_BYTES)
    }

    @Test
    fun `watchdog extends only a progressing load`() {
        assertEquals(0L, StartDeadline.watchdogExtensionMs(0L, 0))
        // Buffered media is real progress, bounded by extensions.
        assertEquals(
            StartDeadline.START_WATCHDOG_MS,
            StartDeadline.watchdogExtensionMs(1_000L, 0),
        )
        assertEquals(
            0L,
            StartDeadline.watchdogExtensionMs(
                1_000L, StartDeadline.MAX_WATCHDOG_EXTENSIONS,
            ),
        )
    }

    @Test
    fun `byte progress extends start timers while buffered is zero`() {
        // Progressive MP4 moov phase: buffered duration 0, bytes
        // flowing. Both timers must extend, bounded.
        val flowing = StartDeadline.MIN_PROGRESS_BYTES
        assertEquals(
            StartDeadline.START_WATCHDOG_MS,
            StartDeadline.watchdogExtensionMs(0L, 0, flowing),
        )
        assertEquals(
            StartDeadline.PER_RUNG_STALL_MS,
            StartDeadline.rungExtensionMs(0L, flowing, 0),
        )
        // No byte progress: old fast failover, no extension.
        assertEquals(0L, StartDeadline.watchdogExtensionMs(0L, 0, 0L))
        assertEquals(0L, StartDeadline.rungExtensionMs(0L, 0L, 0))
        assertEquals(
            0L,
            StartDeadline.rungExtensionMs(
                0L, flowing, StartDeadline.MAX_RUNG_EXTENSIONS,
            ),
        )
        // Any real byte flow is progress, even a slow trickle.
        assertEquals(
            StartDeadline.PER_RUNG_STALL_MS,
            StartDeadline.rungExtensionMs(
                0L, StartDeadline.MIN_PROGRESS_BYTES - 1, 0,
            ),
        )
    }

    @Test
    fun `byte progressing moov gets bounded multiple extensions`() {
        // One 6 s extension (12 s total) killed Stranger copies
        // mid-moov on a slow link; download had no watchdog and
        // passed. Flowing bytes now extend up to the bound, then
        // hop; silent load still hops at once (pinned above).
        val flowing = StartDeadline.MIN_PROGRESS_BYTES
        assertEquals(9, StartDeadline.MAX_RUNG_EXTENSIONS)
        assertEquals(
            StartDeadline.PER_RUNG_STALL_MS,
            StartDeadline.rungExtensionMs(0L, flowing, 1),
        )
        assertEquals(
            StartDeadline.PER_RUNG_STALL_MS,
            StartDeadline.rungExtensionMs(0L, flowing, 3),
        )
        assertEquals(
            0L,
            StartDeadline.rungExtensionMs(
                0L, flowing, StartDeadline.MAX_RUNG_EXTENSIONS,
            ),
        )
        assertEquals(6, StartDeadline.MAX_WATCHDOG_EXTENSIONS)
    }

    @Test
    fun `hls audio rendition uri is found for probe`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Hindi",DEFAULT=YES,URI="https://a.example/audio/index.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=910000,AUDIO="audio"
            index_854x480.m3u8
        """.trimIndent()
        assertEquals(
            "https://a.example/audio/index.m3u8",
            audioRenditionUri(master),
        )
        assertNull(audioRenditionUri("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nv.m3u8\n"))
    }
}
