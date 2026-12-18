package com.raddstream.app.player

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3849: host name shown in detail/player/download/error when known. */
class B3849HostNameTest {

    private fun recipe(id: String, host: String?, rank: Int = 1) =
        WireRecipe(recipeId = id, host = host, rank = rank)

    @Test fun mintedRecipeHostWins() {
        val plan = RecipePlan(
            recipes = listOf(recipe("a", "StreamWish"), recipe("b", "FileMoon", 2)),
            recommendedRecipeId = "a",
            mintedRecipeId = "b",
        )
        assertEquals("FileMoon", plan.hostName())
    }

    @Test fun recommendedHostBeforeMint() {
        val plan = RecipePlan(recipes = listOf(recipe("a", " streamwish.to ")), recommendedRecipeId = "a")
        assertEquals("streamwish.to", plan.hostName())
    }

    @Test fun noHostIsNullNeverGuessed() {
        assertNull(RecipePlan(recipes = listOf(recipe("a", null))).hostName())
        assertNull(RecipePlan.cleanHostName("https://cdn.example.com/file.mkv?x=1"))
        assertNull(RecipePlan.cleanHostName("  "))
    }

    @Test fun qualityOptionDetailLineNamesHost() {
        val option = QualityOption(
            band = "1080p", title = "1080p", streamId = "h", playUrl = null,
            sizeBytes = 2_000_000_000L, backupHandles = emptyList(),
            playsHere = true, resumable = true, copies = 1, isProviderPage = false,
            recipePlan = RecipePlan(recipes = listOf(recipe("a", "StreamWish"))),
        )
        assertEquals("StreamWish", option.effectiveHostName)
        assertTrue(!option.detailLine.contains("StreamWish"))
    }

    @Test fun serverServedHostWithoutRecipe() {
        val option = QualityOption(
            band = "720P", title = "720P", streamId = "h", playUrl = null,
            sizeBytes = null, backupHandles = emptyList(),
            playsHere = true, resumable = true, copies = 1, isProviderPage = false,
            hostLabel = "vidout",
        )
        assertEquals("vidout", option.effectiveHostName)
        assertTrue(!option.detailLine.contains("vidout"))
    }

    @Test fun renditionLabelNamesHost() {
        val rendition = PlaybackRendition(
            print = PrintInfo(resolution = "1080p"),
            playback = PlaybackInfo(label = "Fast direct", host = "FileMoon"),
        )
        assertTrue(rendition.displayLabel().contains("FileMoon"))
    }
}
