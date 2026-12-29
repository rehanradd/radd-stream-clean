package com.raddstream.app.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-section Home rail load tokens: a stale completion (older load
 * generation, previous server, pre-flip cache generation) must not
 * overwrite a newer load's section state, and superseding one rail
 * must never block another. Pure policy, driven directly.
 */
class HomeSectionLoadTokenTest {

    private val serverA = "https://a.example"
    private val serverB = "https://b.example"

    @Test
    fun `a newer load of the same section supersedes the older completion`() {
        val tokens = HomeSectionLoadTokens()
        val older = tokens.begin("movie", tokens.nextEpoch(), "gen", serverA)
        val newer = tokens.begin("movie", tokens.nextEpoch(), "gen", serverA)

        assertFalse(tokens.isCurrent(older, "gen", serverA))
        assertFalse(tokens.isLatest(older))
        assertTrue(tokens.isCurrent(newer, "gen", serverA))
    }

    @Test
    fun `superseding one section does not block another section`() {
        val tokens = HomeSectionLoadTokens()
        val epoch = tokens.nextLoadAllEpoch()
        val movie = tokens.begin("movie", epoch, "gen", serverA)
        val series = tokens.begin("series", epoch, "gen", serverA)
        // A retry claims only the movie rail.
        val movieRetry = tokens.begin("movie", tokens.nextEpoch(), "gen", serverA)

        assertFalse(tokens.isCurrent(movie, "gen", serverA))
        assertTrue(tokens.isCurrent(movieRetry, "gen", serverA))
        // The sibling rail from the same loadAll is untouched.
        assertTrue(tokens.isCurrent(series, "gen", serverA))
    }

    @Test
    fun `a load begun for an older epoch cannot become latest after a newer request`() {
        val tokens = HomeSectionLoadTokens()
        // loadAll requested first, retry requested second — but the
        // loadAll coroutine only reaches this rail afterwards.
        val loadAllEpoch = tokens.nextLoadAllEpoch()
        val retry = tokens.begin("movie", tokens.nextEpoch(), "gen", serverA)
        val lateLoadAllRail = tokens.begin("movie", loadAllEpoch, "gen", serverA)

        assertFalse(tokens.isCurrent(lateLoadAllRail, "gen", serverA))
        assertTrue(tokens.isCurrent(retry, "gen", serverA))
        // Its sibling rails, unclaimed by the retry, still load.
        val sibling = tokens.begin("series", loadAllEpoch, "gen", serverA)
        assertTrue(tokens.isCurrent(sibling, "gen", serverA))
    }

    @Test
    fun `a completion from the previous server or generation is stale`() {
        val tokens = HomeSectionLoadTokens()
        val token = tokens.begin("movie", tokens.nextEpoch(), "gen-a", serverA)

        assertTrue(tokens.isCurrent(token, "gen-a", serverA))
        assertFalse(tokens.isCurrent(token, "gen-a", serverB))
        assertFalse(tokens.isCurrent(token, "gen-b", serverA))
        // Still the rail's latest load: the caller clears the
        // stranded loading flag instead of applying the stale rows.
        assertTrue(tokens.isLatest(token))
    }

    @Test
    fun `an unknown server on either side is not a different server`() {
        val tokens = HomeSectionLoadTokens()
        val begunBeforeKnown = tokens.begin("movie", tokens.nextEpoch(), "gen", null)
        assertTrue(tokens.isCurrent(begunBeforeKnown, "gen", serverA))

        val known = tokens.begin("series", tokens.nextEpoch(), "gen", serverA)
        assertTrue(tokens.isCurrent(known, "gen", null))
    }

    @Test
    fun `server switch barrier drops in-flight and not-yet-begun old loads`() {
        val tokens = HomeSectionLoadTokens()
        val inFlight = tokens.begin("movie", tokens.nextEpoch(), "gen", serverA)
        val requestedBeforeSwitch = tokens.nextLoadAllEpoch()

        tokens.invalidateAll()

        assertFalse(tokens.isCurrent(inFlight, "gen", serverB))
        assertFalse(tokens.isLatest(inFlight))
        // A pre-switch loadAll reaching a rail only now is born
        // stale — even switching back to the same server (A->B->A)
        // cannot resurrect it.
        val lateRail = tokens.begin("series", requestedBeforeSwitch, "gen", serverA)
        assertFalse(tokens.isCurrent(lateRail, "gen", serverA))
        // Loads requested after the switch proceed on the new server.
        val fresh = tokens.begin("movie", tokens.nextLoadAllEpoch(), "gen", serverB)
        assertTrue(tokens.isCurrent(fresh, "gen", serverB))
    }

    @Test
    fun `only a newer loadAll supersedes a loadAll summary, not a section retry`() {
        val tokens = HomeSectionLoadTokens()
        val first = tokens.nextLoadAllEpoch()
        tokens.begin("movie", tokens.nextEpoch(), "gen", serverA)
        assertTrue(tokens.isLatestLoadAllEpoch(first))

        val second = tokens.nextLoadAllEpoch()
        assertFalse(tokens.isLatestLoadAllEpoch(first))
        assertTrue(tokens.isLatestLoadAllEpoch(second))
    }
}
