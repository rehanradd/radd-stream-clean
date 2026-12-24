package com.raddstream.app.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.PanelBroadcast
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.HomeUiState
import com.raddstream.app.viewmodel.ResumeTile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * UI/UX audit fixes (Nov 2026), Home screen — the behaviours the audit
 * ranked #1–#13, pinned where a test can say something real. Pixels are
 * the Paparazzi goldens' job, not this file's: these tests pin the
 * decisions (which titles the hero shows, which actions the empty and
 * error states offer, that the loading skeletons render) and the touch
 * targets.
 */
@RunWith(RobolectricTestRunner::class)
class HomeAuditFixesTest {

    @get:Rule
    val compose = createComposeRule()

    private fun post(id: Int, title: String, year: Int, workRef: String? = null) = Post(
        id = id,
        title = title,
        cleanTitle = title,
        year = year,
        contentType = "movie",
        // 3487: hero selection requires real art - a no-art row no
        // longer headlines, so the fixture carries a poster.
        posterUrl = "https://image.tmdb.org/t/p/w500/poster$id.jpg",
        backdropUrls = "https://image.tmdb.org/t/p/original/back$id.jpg",
        imdbRating = "7.0",
        genres = "Action",
        industry = "bollywood",
        language = "Hindi",
        workRef = workRef,
    )

    private fun resumeTile(titlePost: Post) = ResumeTile(
        post = titlePost,
        season = 1,
        episode = 3,
        positionMs = 1_500_000L,
        durationMs = 2_700_000L,
        workRef = "work:${titlePost.title.lowercase()}",
    )

    // ── Audit #1: the hero never repeats a Continue Watching title ──────

    @Test
    fun heroExcludesContinueWatchingTitles() {
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan")
        val salaars = post(2, "Salaar", 2023, workRef = "work:salaar")
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(jawan, salaars),
        )
        val result = heroItemsExcludingContinueWatching(section, listOf(resumeTile(jawan)), heroMax = 6)
        assertEquals(listOf(salaars), result)
    }

    @Test
    fun heroBackfillsPastHeroMaxAfterExclusion() {
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan")
        val salaars = post(2, "Salaar", 2023, workRef = "work:salaar")
        val rest = (3..8).map { post(it, "Title $it", 2024, workRef = "work:title$it") }
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(jawan, salaars) + rest,
        )
        // Six slides, two of them Continue Watching: the hero still has
        // six slides, backfilled from the rail's own later rows.
        val result = heroItemsExcludingContinueWatching(
            section,
            listOf(resumeTile(jawan), resumeTile(salaars)),
            heroMax = 6,
        )
        assertEquals(6, result.size)
        assertTrue(result.none { it.id == 1 || it.id == 2 })
    }

    @Test
    fun heroIsEmptyWhenEverySlideIsContinueWatching() {
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan")
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(jawan),
        )
        assertEquals(
            emptyList<Post>(),
            heroItemsExcludingContinueWatching(section, listOf(resumeTile(jawan)), heroMax = 6),
        )
    }

    @Test
    fun heroExclusionIgnoresNullSectionAndZeroMax() {
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan")
        assertEquals(
            emptyList<Post>(),
            heroItemsExcludingContinueWatching(null, listOf(resumeTile(jawan)), heroMax = 6),
        )
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(jawan),
        )
        assertEquals(
            emptyList<Post>(),
            heroItemsExcludingContinueWatching(section, emptyList(), heroMax = 0),
        )
    }

    @Test
    fun heroExcludesContinueWatchingTwinUnderAnotherWorkRef() {
        // Revyl 3407 (11 Dec 2026): the hero twin filed under a
        // different work ref never matched on the ref key alone, so the
        // hero repeated the Continue Watching title. Title + year is the
        // second lock — same title + year drops whatever the ref says.
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan-a")
        val jawanTwin = post(2, "Jawan", 2023, workRef = "work:jawan-b")
        val salaars = post(3, "Salaar", 2023, workRef = "work:salaar")
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(jawanTwin, salaars),
        )
        val result = heroItemsExcludingContinueWatching(section, listOf(resumeTile(jawan)), heroMax = 6)
        assertEquals(listOf(salaars), result)
    }

    @Test
    fun heroExclusionFallsBackToTitleAndYearWithoutWorkRefs() {
        // A Continue Watching row built from a local row carries no work
        // ref on its post — the match is title + year then, the same
        // identity the rail dedupe already uses.
        val jawan = post(1, "Jawan", 2023)
        val jawan2024 = post(2, "Jawan", 2024)
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(jawan, jawan2024),
        )
        assertEquals(
            listOf(jawan2024),
            heroItemsExcludingContinueWatching(section, listOf(resumeTile(jawan)), heroMax = 6),
        )
    }

    // ── Audit #4 + #5: the empty state seeks content, in plain words ───

    @Test
    fun emptyStateOffersBrowseTitlesOnly() {
        var browsed: String? = "unset"
        compose.setContent {
            RaddStreamTheme {
                HomeContent(
                    state = HomeUiState(hasLoadedHome = true),
                    heroAutoplay = false,
                    onBrowseType = { type, _ -> browsed = type },
                )
            }
        }
        compose.onNodeWithText("Browse titles").assertExists()
        compose.onNodeWithText("Change address").assertDoesNotExist()
        compose.onNodeWithText("Try a different address").assertDoesNotExist()
        // The taller H6 art pushes the Button below the fold in the test
        // viewport — scroll it into view before clicking (standard
        // lazy-list practice; without this the click never lands).
        compose.onNodeWithText("Browse titles").performScrollTo()
        compose.onNodeWithText("Browse titles").assertHasClickAction()
        compose.onNodeWithText("Browse titles").performClick()
        assertEquals(null, browsed)
    }

    // ── Audit #5 + #6: the error state retries filled, address renamed ──

    @Test
    fun errorStateOffersRetryAndRenamedAddress() {
        var settingsOpened = false
        compose.setContent {
            RaddStreamTheme {
                HomeContent(
                    state = HomeUiState(fatal = "Couldn't load right now. Try again in a moment."),
                    heroAutoplay = false,
                    onOpenSettingsClick = { settingsOpened = true },
                )
            }
        }
        compose.onNodeWithText("Retry").assertExists()
        compose.onNodeWithText("Change address").assertDoesNotExist()
        compose.onNodeWithText("Try a different address").assertDoesNotExist()
        compose.onNodeWithText("Update if the address changed.")
            .assertDoesNotExist()
        // S4(c) (2027 Home fix): the third door — the Settings screen,
        // where the server address and everything else lives.
        compose.onNodeWithText("Open Settings").assertExists()
        compose.onNodeWithText("Open Settings").performClick()
        assertTrue(settingsOpened)
    }

    // ── Audit #3: rail skeletons render in a snapshot's frozen clock ────

    @Test
    fun loadingRailSkeletonRendersImmediatelyInInspectionMode() {
        // The clock is frozen: the rails' stagger delay never elapses, so
        // without the inspection-mode entrance the skeleton would never
        // appear — the exact gap the homeLoading golden showed.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                RaddStreamTheme {
                    HomeContent(
                        state = HomeUiState(
                            sections = listOf(
                                HomeSection(key = "trending", title = "Popular", type = null, loading = true),
                                HomeSection(key = "bollywood", title = "Bollywood", type = "movie", loading = true),
                            ),
                        ),
                        heroAutoplay = false,
                    )
                }
            }
        }
        // Mockup display title: trending rail paints "Trending Now".
        compose.onNodeWithText("Trending Now").assertExists()
        // Both loading rails may compose in a tall viewport: at
        // least the Trending Now skeleton must paint immediately.
        assertTrue(
            compose.onAllNodesWithTag("posterRailSkeleton")
                .fetchSemanticsNodes().isNotEmpty(),
        )
    }

    // ── Audit #12: the three dismissals are 48dp, in the end corner ─────

    // Screens sprint (23 Dec 2026): ONE dismissible banner at a time —
    // urgent > trial > panel/Live TV. An info "Live TV is here"
    // broadcast and a trial note never stack: the trial wins, and
    // dismissing it reveals the broadcast. Both dismisses are 48dp.
    @Test
    fun dismissButtonsAre48dp() {
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan")
        var trialDays by mutableStateOf<Int?>(5)
        compose.setContent {
            RaddStreamTheme {
                HomeContent(
                    state = HomeUiState(
                        // Settled home, no sections: no hero skeleton
                        // holds the fold, so banner + Continue Watching
                        // compose in the first Robolectric viewport.
                        // (Unsettled, the 240dp skeleton pushes CW below
                        // the fold and the lazy column never composes it.)
                        hasLoadedHome = true,
                        sections = emptyList(),
                        continueWatching = listOf(resumeTile(jawan)),
                        broadcasts = listOf(
                            PanelBroadcast(
                                id = 1,
                                title = "Live TV is here",
                                body = "Watch 23 channels free.",
                                severity = "info",
                            ),
                        ),
                        trialDaysRemaining = trialDays,
                    ),
                    heroAutoplay = false,
                    onDismissTrialNote = { trialDays = null },
                )
            }
        }
        compose.onNodeWithContentDescription("Dismiss announcement")
            .assertDoesNotExist()
        compose.onNodeWithContentDescription("Remove Jawan from Continue Watching")
            .assertHeightIsEqualTo(48.dp).assertWidthIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Dismiss trial note")
            .assertHeightIsEqualTo(48.dp).assertWidthIsEqualTo(48.dp)
            .performClick()
        // Dismissed reveals the next banner in line.
        compose.onNodeWithContentDescription("Dismiss announcement")
            .assertHeightIsEqualTo(48.dp).assertWidthIsEqualTo(48.dp)
        compose.onNodeWithText("Live TV is here").assertExists()
    }

    @Test
    fun homeBannerPriorityUrgentTrialPanelLiveTvSync() {
        val info = PanelBroadcast(id = 1, title = "Live TV is here", severity = "info")
        val urgent = PanelBroadcast(id = 2, title = "Urgent", severity = "urgent")
        fun choice(
            broadcasts: List<PanelBroadcast> = listOf(info, urgent),
            trialDays: Int? = 5,
            panelText: String = "Welcome",
            panelDismissed: Boolean = false,
            syncText: String? = "Updated 1 hour ago",
            syncDismissed: Boolean = false,
        ) = homeBannerChoice(
            broadcasts, trialDays, panelText, panelDismissed, syncText, syncDismissed,
        )
        assertEquals(HomeBannerChoice.Broadcast(urgent), choice())
        assertEquals(
            HomeBannerChoice.Trial(5),
            choice(broadcasts = listOf(info)),
        )
        assertEquals(
            HomeBannerChoice.Panel("Welcome"),
            choice(broadcasts = listOf(info), trialDays = null),
        )
        assertEquals(
            HomeBannerChoice.Broadcast(info),
            choice(broadcasts = listOf(info), trialDays = null, panelDismissed = true),
        )
        assertEquals(
            HomeBannerChoice.Sync("Updated 1 hour ago"),
            choice(broadcasts = emptyList(), trialDays = null, panelDismissed = true),
        )
        assertEquals(
            null,
            choice(
                broadcasts = emptyList(), trialDays = null,
                panelDismissed = true, syncDismissed = true,
            ),
        )
    }

    @Test
    fun trialNoteDismissIs48dpWhenItWinsTheStrip() {
        val jawan = post(1, "Jawan", 2023, workRef = "work:jawan")
        compose.setContent {
            RaddStreamTheme {
                HomeContent(
                    state = HomeUiState(
                        sections = emptyList(),
                        continueWatching = listOf(resumeTile(jawan)),
                        trialDaysRemaining = 5,
                    ),
                    heroAutoplay = false,
                )
            }
        }
        compose.onNodeWithContentDescription("Dismiss trial note")
            .assertHeightIsEqualTo(48.dp).assertWidthIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Dismiss announcement").assertDoesNotExist()
    }

    // ── H10 (2027 Home fix, round 2): the trending rail's "See all" ─────

    @Test
    fun trendingRailShowsSeeAllToTheSameOrder() {
        var browsedType: String? = "untouched"
        var browsedSort: String? = "untouched"
        // Eight titles: the hero takes the first six, so the rail keeps
        // two — HO-1 dedupes the hero's titles out of its own rail, and
        // with only two titles the rail would render nothing at all (no
        // See All node to find).
        val section = HomeSection(
            key = "trending",
            title = "Popular",
            type = null,
            items = listOf(
                post(1, "Jawan", 2023),
                post(2, "Salaar", 2023),
                post(3, "Pushpa 2", 2024),
                post(4, "Animal", 2023),
                post(5, "Dunki", 2023),
                post(6, "Fighter", 2024),
                post(7, "Pathaan", 2023),
                post(8, "Tiger 3", 2023),
            ),
            sort = "trending",
        )
        compose.setContent {
            RaddStreamTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    HomeContent(
                        state = HomeUiState(sections = listOf(section)),
                        heroAutoplay = false,
                        onBrowseType = { type, sort -> browsedType = type; browsedSort = sort },
                    )
                }
            }
        }
        // The button speaks its mockup display title (Popular section
        // paints as Trending Now), distinct from every other rail's. The rail sits below the
        // fold in the test viewport — scroll it into view before clicking,
        // the same way the other tests do.
        compose.onNodeWithContentDescription("View all Trending Now").performScrollTo()
        compose.onNodeWithContentDescription("View all Trending Now").assertExists()
        compose.onNodeWithContentDescription("View all Trending Now").assertHasClickAction()
        compose.onNodeWithContentDescription("View all Trending Now").performClick()
        // The jump carries the sort, so Browse opens the same order the
        // rail showed — not a silent re-sort to freshest-first.
        assertEquals(null, browsedType)
        assertEquals("trending", browsedSort)
    }
}
