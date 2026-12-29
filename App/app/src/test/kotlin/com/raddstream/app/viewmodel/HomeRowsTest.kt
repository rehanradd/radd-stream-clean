package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Home row budget: Continue Watching first and pinned, then at most
 * [MAX_HOME_ROWS] rows total — so with a saved title on screen the page
 * carries the Home v4 mockup sections (14-row budget).
 */
class HomeRowsTest {

    private fun section(key: String) = HomeSection(
        key = key,
        title = key,
        type = null,
        items = listOf(Post(id = key.hashCode(), title = key)),
    )

    private fun twelve() = (1..12).map { section("row$it") }

    @Test
    fun `fourteen rows at most without continue watching`() {
        val shown = visibleHomeRows(twelve(), hasContinueWatching = false)

        assertEquals(12, shown.size)
        assertEquals((1..12).map { "row$it" }, shown.map { it.key })
    }

    @Test
    fun `thirteen content rows when continue watching takes the first slot`() {
        val shown = visibleHomeRows(twelve(), hasContinueWatching = true)

        assertEquals(12, shown.size)
        assertEquals((1..12).map { "row$it" }, shown.map { it.key })
    }

    @Test
    fun `fewer sections pass through unchanged`() {
        val shown = visibleHomeRows(twelve().take(3), hasContinueWatching = true)

        assertEquals(3, shown.size)
    }

    @Test
    fun `empty stays empty`() {
        assertTrue(visibleHomeRows(emptyList(), hasContinueWatching = false).isEmpty())
        assertTrue(visibleHomeRows(emptyList(), hasContinueWatching = true).isEmpty())
    }

    @Test
    fun `3941 loading and error rails do not eat content slots`() {
        val loading = HomeSection(key = "loading", title = "loading", type = null, loading = true)
        val error = HomeSection(key = "error", title = "error", type = null, error = "boom")
        val shown = visibleHomeRows(
            listOf(loading, error) + twelve(), hasContinueWatching = false,
        )
        assertEquals(listOf("loading", "error") + (1..12).map { "row$it" }, shown.map { it.key })
    }

    @Test
    fun `3941 post-dedupe empty rail drops, loading and error stay`() {
        val empty = HomeSection(key = "empty", title = "empty", type = null)
        val loading = HomeSection(key = "loading", title = "loading", type = null, loading = true)
        val error = HomeSection(key = "error", title = "error", type = null, error = "boom")
        val kept = dropEmptyHomeRails(listOf(empty, loading, error, section("real")))
        assertEquals(listOf("loading", "error", "real"), kept.map { it.key })
    }

    @Test
    fun `restore backfills initial rails missing from the payload`() {
        // Panel-owned last session (never cached) or added by this
        // build: a missing initial rail must exist again, at its
        // initial slot, or loadAll never loads it.
        val restored = listOf(
            section(NEW_RELEASES_SECTION_KEY).copy(restored = true),
            section("recent").copy(restored = true),
            section("panel:series").copy(panelManaged = true),
        )
        val filled = withInitialSections(restored)
        assertEquals(
            listOf(NEW_RELEASES_SECTION_KEY, "recent", "movie", "panel:series", "season", "most_sources"),
            filled.map { it.key },
        )
        // Restored rows keep items; backfilled rails load fresh.
        assertTrue(filled[0].restored)
        assertTrue(filled.first { it.key == "movie" }.loading)
        // Complete payload passes through unchanged (same list).
        val complete = withInitialSections(initialHomeSections())
        assertEquals(initialHomeSections().map { it.key }, complete.map { it.key })
    }

    @Test
    fun `seeded or restored rows do not suppress the silent retry`() {
        val live = section("movie")
        assertTrue(homeRailHasLiveItems(live))
        assertFalse(homeRailShouldRetry(attempt = 0, homeRailHasLiveItems(live)))
        val seeded = live.copy(seeded = true)
        val restored = live.copy(restored = true)
        assertFalse(homeRailHasLiveItems(seeded))
        assertFalse(homeRailHasLiveItems(restored))
        assertTrue(homeRailShouldRetry(attempt = 0, homeRailHasLiveItems(seeded)))
        assertTrue(homeRailShouldRetry(attempt = 1, homeRailHasLiveItems(restored)))
        assertFalse(homeRailShouldRetry(attempt = 2, homeRailHasLiveItems(seeded)))
        assertFalse(homeRailHasLiveItems(live.copy(items = emptyList())))
    }

    // Small-flaws lane: empty New Releases must surface the section
    // error row (header + Retry), not vanish; one silent auto-retry
    // first. Ordinary/panel/For-you empty rails keep dropping.
    @Test
    fun `empty new releases gets retry error, others stay silent`() {
        val newReleases = HomeSection(
            key = NEW_RELEASES_SECTION_KEY, title = "New releases",
            type = null, sort = "released",
        )
        assertTrue(homeNewReleasesEmptyError(newReleases, hasItems = false) != null)
        assertNull(homeNewReleasesEmptyError(newReleases, hasItems = true))
        assertTrue(homeNewReleasesShouldAutoRetryEmpty(newReleases, attempt = 0, hasItems = false))
        assertTrue(homeNewReleasesShouldAutoRetryEmpty(newReleases, attempt = 1, hasItems = false))
        assertFalse(homeNewReleasesShouldAutoRetryEmpty(newReleases, attempt = 2, hasItems = false))
        assertFalse(homeNewReleasesShouldAutoRetryEmpty(newReleases, attempt = 0, hasItems = true))

        val ordinary = HomeSection(key = "movie", title = "Movies", type = "movie")
        assertNull(homeNewReleasesEmptyError(ordinary, hasItems = false))
        assertNull(
            homeNewReleasesEmptyError(
                newReleases.copy(panelManaged = true), hasItems = false,
            ),
        )
        assertNull(
            homeNewReleasesEmptyError(
                newReleases.copy(forYou = true), hasItems = false,
            ),
        )
        // The error row is what keeps the rail through every filter.
        val errored = newReleases.copy(
            error = homeNewReleasesEmptyError(newReleases, hasItems = false),
        )
        assertEquals(
            listOf(NEW_RELEASES_SECTION_KEY),
            dropEmptyHomeRails(listOf(errored)).map { it.key },
        )
    }
}
