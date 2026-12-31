package com.raddstream.app.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipePlanCacheTest {

    @Test
    fun keySeparatesEveryAnswerChangingInput() {
        val base = recipePlanCacheKey(
            server = "https://a", releaseId = 7, prefer = "quality",
            legacyReleaseId = false, copyId = null, quality = "480p",
            excludeRecipeIds = listOf("r2", "r1"), batchLimit = null,
            authHash = 11,
        )
        // Exclude order does not change the answer.
        assertEquals(base, recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            listOf("r1", "r2", "r1"), null, 11,
        ))
        assertNotEquals(base, recipePlanCacheKey(
            "https://b", 7, "quality", false, null, "480p",
            listOf("r1", "r2"), null, 11,
        ))
        assertNotEquals(base, recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "720p",
            listOf("r1", "r2"), null, 11,
        ))
        assertNotEquals(base, recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            listOf("r1", "r2"), null, 12,
        ))
        assertNotEquals(base, recipePlanCacheKey(
            "https://a", 7, "quality", true, null, "480p",
            listOf("r1", "r2"), null, 11,
        ))
        // Equivalent wire spellings are one question: null prefer
        // is sent as quality, 480p_or_lower/540p are the 480p tier.
        assertEquals(base, recipePlanCacheKey(
            "https://a", 7, null, false, null, "480p_or_lower",
            listOf("r1", "r2"), null, 11,
        ))
        assertEquals(base, recipePlanCacheKey(
            "https://a", 7, " QUALITY ", false, null, "540p",
            listOf("r1", "r2"), null, 11,
        ))
    }

    @Test
    fun keySeparatesExcludeHosts() {
        // Host Debug hunt: excluding streamhg is a different /play
        // question; replaying the cached streamhg plan hid hosts.
        val plain = recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            emptyList(), 6, 11,
        )
        val hunt = recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            emptyList(), 6, 11, excludeHosts = listOf("StreamHG"),
        )
        assertNotEquals(plain, hunt)
        assertEquals(hunt, recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            emptyList(), 6, 11, excludeHosts = listOf("streamhg", "streamhg"),
        ))
    }

    @Test
    fun ttlIsShortAndBackwardsClockIsStale() {
        assertEquals(45_000L, RECIPE_PLAN_CACHE_TTL_MS)
        assertTrue(recipePlanCacheFresh(1_000L, 1_000L + 45_000L))
        assertFalse(recipePlanCacheFresh(1_000L, 1_000L + 45_001L))
        assertFalse(recipePlanCacheFresh(2_000L, 1_000L))
    }

    @Test
    fun keySeparatesGenerationAndRefetchIsBoundedOnce() {
        val a = recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            listOf("r1"), null, 11, generation = "gen-a",
        )
        val b = recipePlanCacheKey(
            "https://a", 7, "quality", false, null, "480p",
            listOf("r1"), null, 11, generation = "gen-b",
        )
        assertNotEquals(a, b)
        // In-flight flip: discard + exactly one refetch.
        assertTrue(recipePlanRefetchNeeded("gen-a", "gen-b", attempt = 0))
        assertFalse(recipePlanRefetchNeeded("gen-a", "gen-b", attempt = 1))
        assertFalse(recipePlanRefetchNeeded("gen-a", "gen-a", attempt = 0))
        assertTrue(recipePlanRefetchNeeded(null, "gen-a", attempt = 0))
    }
}
