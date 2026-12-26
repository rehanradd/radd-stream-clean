package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Hero (Nov 2026): which rail the banner rides. The panel's hero list is
 * curation, and curation goes stale — the panel once published McLintock!
 * (1963) as the six-slide hero while the newest feed walked 2027s. A stale
 * panel hero loses the slot to "Recently added"; a fresh one is used as-is.
 * These pin the decision, not the network: the year is passed in, so no
 * clock is read.
 */
class HeroSelectionTest {

    private val currentYear = 2026

    private fun post(id: Int, year: Int?) = Post(
        id = id, title = "Title $id", cleanTitle = "Title $id", year = year,
        // Released titles carry a past date; future years stay
        // dateless so the future gate reads them as unreleased.
        releaseDate = year?.takeIf { it <= currentYear }?.let { "$it-01-10" },
    )

    private fun panelHero(vararg years: Int?) = HomeSection(
        key = "panel:hero",
        title = "Hero",
        type = null,
        items = years.mapIndexed { index, year -> post(index + 1, year) },
        panelManaged = true,
    )

    private fun recent(vararg years: Int?, loading: Boolean = false, error: String? = null) = HomeSection(
        key = "recent",
        title = "Recently added",
        type = null,
        items = years.mapIndexed { index, year -> post(100 + index, year) },
        loading = loading,
        error = error,
    )

    private fun newReleases(vararg years: Int?, loading: Boolean = false, error: String? = null) = HomeSection(
        key = "new_releases",
        title = "New releases",
        type = null,
        items = years.mapIndexed { index, year -> post(200 + index, year) },
        loading = loading,
        error = error,
    )

    @Test
    fun `a stale panel hero falls back to New releases when it is visible`() {
        val hero = selectHeroSection(
            listOf(panelHero(1963, 1954, 1946), newReleases(2026), recent(2027, 2026)),
            currentYear,
        )

        assertEquals("new_releases", hero?.key)
    }

    @Test
    fun `a stale hero holds the skeleton while New releases is still loading`() {
        val hero = selectHeroSection(
            listOf(panelHero(1963), newReleases(loading = true), recent(2027)),
            currentYear,
        )

        assertNull(hero)
    }

    @Test
    fun `a stale panel hero falls back to Recently added when New releases failed`() {
        val hero = selectHeroSection(
            listOf(panelHero(1963), newReleases(error = "Couldn't reach the catalog."), recent(2027)),
            currentYear,
        )

        assertEquals("recent", hero?.key)
    }

    @Test
    fun `stale 1963 panel hero falls back to Recently added`() {
        val hero = selectHeroSection(
            listOf(panelHero(1963, 1954, 1946), recent(2027, 2026)),
            currentYear,
        )

        assertEquals("recent", hero?.key)
    }

    @Test
    fun `fresh 2026 panel hero is used as-is`() {
        val hero = selectHeroSection(
            listOf(panelHero(2026, 1963), recent(2027, 2026)),
            currentYear,
        )

        assertEquals("panel:hero", hero?.key)
        // Future rows never ride the returned hero section.
        assertEquals(listOf(2026, 1963), hero?.items?.map { it.year })
    }

    @Test
    fun `a 2027 title does not make the panel hero fresh`() {
        // APK4761: announced is not released — a future-only panel
        // hero is stale and loses the slot (hero slides also drop
        // future rows, so it can never headline).
        val hero = selectHeroSection(
            listOf(panelHero(2027), recent(2026)),
            currentYear,
        )

        assertEquals("recent", hero?.key)
    }

    @Test
    fun `a 2025 title is still fresh in 2026`() {
        val hero = selectHeroSection(
            listOf(panelHero(2025), recent(2027)),
            currentYear,
        )

        assertEquals("panel:hero", hero?.key)
    }

    @Test
    fun `a 2024 list is stale in 2026`() {
        val hero = selectHeroSection(
            listOf(panelHero(2024), recent(2027)),
            currentYear,
        )

        assertEquals("recent", hero?.key)
    }

    @Test
    fun `all-null years are stale`() {
        val hero = selectHeroSection(
            listOf(panelHero(null, null), recent(2027)),
            currentYear,
        )

        assertEquals("recent", hero?.key)
    }

    @Test
    fun `an impossible year cannot make the list fresh`() {
        val hero = selectHeroSection(
            listOf(panelHero(20215), recent(2027)),
            currentYear,
        )

        assertEquals("recent", hero?.key)
    }

    @Test
    fun `a stale hero holds the skeleton while Recently added is still loading`() {
        val hero = selectHeroSection(
            listOf(panelHero(1963), recent(loading = true)),
            currentYear,
        )

        assertNull(hero)
    }

    @Test
    fun `a stale hero shows when Recently added failed - stale beats nothing`() {
        val hero = selectHeroSection(
            listOf(panelHero(1963), recent(error = "Couldn't reach the catalog.")),
            currentYear,
        )

        assertEquals("panel:hero", hero?.key)
    }

    @Test
    fun `a built-in first rail is never stale-checked`() {
        val hero = selectHeroSection(
            listOf(
                HomeSection(key = "most_sources", title = "Most copies", type = null, items = listOf(post(1, 1963))),
                recent(2027),
            ),
            currentYear,
        )

        assertEquals("most_sources", hero?.key)
    }

    @Test
    fun `no visible section means no hero`() {
        assertNull(selectHeroSection(listOf(recent(loading = true)), currentYear))
    }

    @Test
    fun `all-future hero and recent fall through to a released rail`() {
        // 4944 live shape: panel hero + recent rows all future or
        // null-date current-year, Trending holds released titles.
        val trending = HomeSection(
            key = "panel:trending", title = "Trending", type = null,
            items = listOf(post(300, 2025), post(301, 2024)),
            panelManaged = true,
        )
        val hero = selectHeroSection(
            listOf(panelHero(2027, 2027), recent(2027), trending),
            currentYear,
        )
        assertEquals("panel:trending", hero?.key)
        assertEquals(listOf(2025, 2024), hero?.items?.map { it.year })
    }

    @Test
    fun `a panel-owned Recently added rail is the fallback`() {
        val hero = selectHeroSection(
            listOf(
                panelHero(1963),
                HomeSection(key = "panel:recent", title = "Recently added", type = null, items = listOf(post(9, 2027)), panelManaged = true),
            ),
            currentYear,
        )

        assertEquals("panel:recent", hero?.key)
    }
}
