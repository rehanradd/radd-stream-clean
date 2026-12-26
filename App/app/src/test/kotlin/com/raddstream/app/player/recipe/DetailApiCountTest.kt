package com.raddstream.app.player.recipe

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DetailApiCountTest {

    @Before fun setUp() = DetailApiCount.reset()
    @After fun tearDown() = DetailApiCount.reset()

    @Test
    fun `snapshot separates wire logical join cache and mint race`() {
        DetailApiCount.bundleApiCalls.incrementAndGet()
        DetailApiCount.bundleLogicalCalls.addAndGet(3)
        DetailApiCount.bundleJoins.incrementAndGet()
        DetailApiCount.bundleCacheHits.incrementAndGet()
        DetailApiCount.mintAttempts.addAndGet(5)
        DetailApiCount.mintRaceStarts.incrementAndGet()
        DetailApiCount.mintRaceJoins.addAndGet(2)

        val s = DetailApiCount.snapshot()
        assertEquals(1L, s.bundleApiCalls)
        assertEquals(3L, s.bundleLogicalCalls)
        assertEquals(1L, s.bundleJoins)
        assertEquals(1L, s.bundleCacheHits)
        assertEquals(5L, s.mintAttempts)
        assertEquals(1L, s.mintRaceStarts)
        assertEquals(2L, s.mintRaceJoins)
        assertEquals(0L, s.mintRaceReplacements)

        DetailApiCount.reset()
        assertEquals(0L, DetailApiCount.snapshot().bundleApiCalls)
        assertEquals(0L, DetailApiCount.snapshot().mintAttempts)
    }
}
