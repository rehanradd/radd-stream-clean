package com.raddstream.app.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Host-isolation generation equality semantics (27 Dec 2026). */
class CacheGenerationTest {

    @Before
    fun reset() {
        CacheGeneration.current = null
        CacheGeneration.purging.set(false)
    }

    @After
    fun tearDown() = reset()

    @Test
    fun `first sight and any change purge including restore`() {
        // null -> A: first sight purges (pre-isolation copies).
        assertTrue(CacheGeneration.changedTo("gen-a"))
        CacheGeneration.current = "gen-a"
        assertFalse(CacheGeneration.changedTo("gen-a")) // A -> A none
        assertTrue(CacheGeneration.changedTo("gen-b")) // A -> B purge
        CacheGeneration.current = "gen-b"
        assertTrue(CacheGeneration.changedTo("gen-a")) // restore B -> A
    }

    @Test
    fun `absent never purges empty is real value trim compares exact`() {
        CacheGeneration.current = "gen-a"
        assertFalse(CacheGeneration.changedTo(null))
        // Backend "" = no isolation: restore to it must purge.
        assertTrue(CacheGeneration.changedTo(""))
        assertTrue(CacheGeneration.changedTo("   "))
        assertFalse(CacheGeneration.changedTo(" gen-a "))
        assertTrue(CacheGeneration.changedTo("gen-A"))
        CacheGeneration.current = ""
        assertFalse(CacheGeneration.changedTo(""))
        assertTrue(CacheGeneration.changedTo("gen-a"))
        CacheGeneration.current = null
        assertTrue(CacheGeneration.changedTo("")) // first sight
    }

    @Test
    fun `stamp is per server and round trips`() {
        val a = CacheGeneration.stamp("https://a.example/", "gen-1")
        val b = CacheGeneration.stamp("https://b.example", "gen-1")
        assertFalse(a == b)
        assertEquals("https://a.example", CacheGeneration.serverOfStamp(a))
        assertEquals("gen-1", CacheGeneration.generationOfStamp(a))
        assertNull(CacheGeneration.generationOfStamp(null))
        assertNull(CacheGeneration.generationOfStamp("no-separator"))
        // Empty generation stamp round-trips.
        val empty = CacheGeneration.stamp("https://a.example", "")
        assertEquals("", CacheGeneration.generationOfStamp(empty))
        assertEquals("https://a.example",
            CacheGeneration.serverOfStamp(empty))
    }
}
