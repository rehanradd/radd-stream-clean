package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireExpiryRefreshHint
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MintedRecipeRefreshTest {

    private fun minted(
        mintTtlSeconds: Long? = 600L,
        refreshAfterSeconds: Long? = null,
        topLevelRefreshAfterSeconds: Long? = null,
        refreshBeforeExpirySeconds: Long? = null,
    ) = MintedRecipe(
        recipe = WireRecipe(
            mintTtlSeconds = mintTtlSeconds,
            refreshAfterSeconds = topLevelRefreshAfterSeconds,
            expiryRefreshHint = WireExpiryRefreshHint(
                refreshAfterSeconds = refreshAfterSeconds,
                refreshBeforeExpirySeconds = refreshBeforeExpirySeconds,
            ),
        ),
        fileUrl = "https://cdn.invalid/media",
        headers = emptyMap(),
        mintedAtMs = 1_000L,
    )

    @Test
    fun `explicit server refresh point wins over later mint expiry`() {
        val subject = minted(refreshAfterSeconds = 480L)

        assertFalse(subject.requiresRefresh(480_999L))
        assertTrue(subject.requiresRefresh(481_000L))
    }

    @Test
    fun `top-level refresh point is honored when hint object omits it`() {
        val subject = minted(topLevelRefreshAfterSeconds = 480L)

        assertFalse(subject.requiresRefresh(480_999L))
        assertTrue(subject.requiresRefresh(481_000L))
    }

    @Test
    fun `refresh-before-expiry derives a bounded refresh point`() {
        val subject = minted(refreshBeforeExpirySeconds = 120L)

        assertFalse(subject.requiresRefresh(480_999L))
        assertTrue(subject.requiresRefresh(481_000L))
    }

    @Test
    fun `missing refresh hint falls back to mint ttl`() {
        val subject = minted()

        assertFalse(subject.requiresRefresh(600_999L))
        assertTrue(subject.requiresRefresh(601_000L))
    }
}
