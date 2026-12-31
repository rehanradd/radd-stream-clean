package com.raddstream.app.player

import androidx.media3.common.PlaybackException
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import com.raddstream.app.player.recipe.RecipeEngine
import com.raddstream.app.player.recipe.RecipeHttpRequest
import com.raddstream.app.player.recipe.RecipeHttpResponse
import com.raddstream.app.player.recipe.RecipeOutcome
import com.raddstream.app.player.recipe.RecipeTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B (24 Dec 2026, APK4423): streaming black at every band while the
 * same copy downloads and plays from disk and Live HLS plays. The mint
 * steps ran with the recipe identity headers (browser User-Agent after
 * the backend UA fix, Referer, Origin); the minted media request dropped
 * them (output_headers only, and the backend sends none), so the player
 * presented a different identity than the mint/probe/download paths.
 */
class LaneBStreamBlackTest {

    private class FakeTransport : RecipeTransport {
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse =
            RecipeHttpResponse(200, emptyMap(), "https://files.example.invalid/v.mp4")
    }

    private fun recipe(
        headers: Map<String, String>,
        outputHeaders: Map<String, String> = emptyMap(),
    ) = WireRecipe(
        recipeId = "r-lane-b",
        recipeVersion = 1,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        headers = headers,
        outputHeaders = outputHeaders,
        steps = listOf(
            WireRecipeStep(
                type = "get", url = "https://example.invalid/bridge", out = "page",
                headers = mapOf("X-Step-Only" to "never-media"),
            ),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\\s]+", out = "file_url",
            ),
        ),
    )

    @Test
    fun `minted media headers carry the recipe identity, output wins, step headers stay scoped`() =
        runBlocking {
            val minted = (RecipeEngine().mint(
                recipe(
                    headers = mapOf(
                        "User-Agent" to "Mozilla/5.0 Chrome/126",
                        "Referer" to "https://mint.example.invalid/",
                        "Origin" to "https://mint.example.invalid",
                        "X-Recipe-Only" to "never-media",
                    ),
                    outputHeaders = mapOf("Referer" to "https://files.example.invalid/"),
                ),
                FakeTransport(),
            ) as RecipeOutcome.Minted).minted
            // Same identity the mint steps and the downloader present.
            assertEquals("Mozilla/5.0 Chrome/126", minted.headers["User-Agent"])
            assertEquals("https://mint.example.invalid", minted.headers["Origin"])
            // An explicit output header still wins over the recipe one.
            assertEquals("https://files.example.invalid/", minted.headers["Referer"])
            // Step/recipe token-shaped extras never ride to the media request.
            assertFalse(minted.headers.keys.any { it.equals("X-Step-Only", true) })
            assertFalse(minted.headers.keys.any { it.equals("X-Recipe-Only", true) })
        }

    @Test
    fun `slow moov byte flow counts as progress and earns more than the old ceiling`() {
        // 100 KiB in a 6 s rung window (~17 KB/s trickle on a slow link):
        // bytes ARE arriving toward a multi-MB moov; the old 512 KiB floor
        // read this as hung and hopped copies until the give-up card.
        val slowWindow = 100L * 1024L
        assertTrue(StartDeadline.isProgressing(0L, slowWindow))
        assertTrue(StartDeadline.rungExtensionMs(0L, slowWindow, 0) > 0L)
        assertTrue(StartDeadline.watchdogExtensionMs(0L, 0, slowWindow) > 0L)
        // A truly silent load still earns nothing.
        assertFalse(StartDeadline.isProgressing(0L, 0L))
        assertEquals(0L, StartDeadline.rungExtensionMs(0L, 0L, 0))
        // Bounded: extensions end, inside the 90 s give-up.
        assertEquals(
            0L,
            StartDeadline.rungExtensionMs(0L, slowWindow, StartDeadline.MAX_RUNG_EXTENSIONS),
        )
        val rungCeilingMs = StartDeadline.PER_RUNG_STALL_MS *
            (1 + StartDeadline.MAX_RUNG_EXTENSIONS)
        assertTrue(rungCeilingMs <= StartDeadline.GIVE_UP_AFTER_MS)
    }

    @Test
    fun `device failure class names http status instead of unknown`() {
        assertEquals(
            "http_status",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 403),
        )
        assertEquals(
            "network",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, 0),
        )
        assertEquals(
            "timeout",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, 0),
        )
        assertEquals(
            "parse",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED, 0),
        )
        assertEquals(
            "decode",
            PlaybackErrorClass.of(PlaybackException.ERROR_CODE_DECODING_FAILED, 0),
        )
        assertEquals(
            "decode",
            PlaybackErrorClass.of(
                PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED, 0),
        )
        assertEquals("unknown", PlaybackErrorClass.of(999_999, 0))
        // The diagnostic line is class + status only: no URL, no host.
        assertEquals("http_status 403", PlaybackErrorClass.diagnosticLine("http_status", 403))
        assertEquals("network", PlaybackErrorClass.diagnosticLine("network", 0))
        // Whole-error line for inline/preload players: class + code
        // name only, never the message (it can carry a signed URL).
        val line = PlaybackErrorClass.diagnosticLine(
            PlaybackException(
                "https://secret.invalid/file.mp4",
                null,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            ),
        )
        assertEquals(
            "timeout code=ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT", line)
        assertFalse(line.contains("secret"))
    }
}
