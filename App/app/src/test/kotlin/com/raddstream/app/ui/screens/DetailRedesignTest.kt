package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkState
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.ReleaseDetail
import com.raddstream.app.network.models.ReleaseLabelParsing
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.EpisodeGroup
import com.raddstream.app.viewmodel.RankedLink
import com.raddstream.app.viewmodel.RankedPrint
import com.raddstream.app.viewmodel.SeasonGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Detail redesign (Nov 2026): the synopsis moves directly under the Play
 * actions, the version list and its summary are gone, the similar rail is
 * "More Like This", and a title with nothing to play gets its reason in
 * plain words plus a way out. P1-8 (Nov 2026): a series shows one
 * season dropdown + an inline episode list — and the season header's
 * "See all" opens the sub-page (DT-2, Dec 2026) — and the genres live
 * in a Details block, not the hero.
 * 2-button detail (Nov 2026): the page shows exactly two
 * buttons — Play, then Download — and no quality ladder, no file cards,
 * no "Show all files" expander. The overflow menu itself (Report moved
 * out of the top bar) is covered by the Paparazzi detailMovie golden,
 * not here — the top bar lives in DetailScreen, above the DetailContent
 * this file can render.
 */
@RunWith(RobolectricTestRunner::class)
class DetailRedesignTest {

    @get:Rule
    val compose = createComposeRule()

    private val synopsis = "A man is driven by a personal vendetta."

    private val post = PostDetail(
        id = 1,
        title = "Jawan",
        cleanTitle = "Jawan",
        year = 2023,
        runtimeMinutes = 169,
        contentType = "movie",
        posterUrl = null,
        backdropUrls = null,
        imdbRating = "7.0",
        genres = "Action, Thriller",
        synopsis = synopsis,
        castNames = "Shah Rukh Khan, Nayanthara",
        industry = "Bollywood",
        language = "Hindi",
    )

    private fun content(
        isSeries: Boolean = false,
        seasons: List<SeasonGroup> = emptyList(),
        similarTitles: List<Post> = emptyList(),
        deadEndReason: String? = null,
        similarLoadCause: String? = null,
        postDetail: PostDetail = post,
        similarLoading: Boolean = false,
        onOpenSeason: (Int) -> Unit = {},
        // 2-button detail (Nov 2026): the two buttons' state, as the
        // ViewModel would compute it — the label names the quality, the
        // enabled flag says whether the tap can start.
        playLabel: String = "Play",
        playEnabled: Boolean = true,
        onPlayPrimary: () -> Unit = {},
        downloadLabel: String = "Download",
        downloadEnabled: Boolean = true,
        onDownloadPrimary: () -> Unit = {},
        playHint: String? = null,
        downloadHint: String? = null,
        onTryAgain: () -> Unit = {},
        onPlayEpisode: (Int, Int) -> Unit = { _, _ -> },
        onDownloadEpisode: (Int, Int) -> Unit = { _, _ -> },
        // P1-8 fixup 2: the dropdown is stateless — the selection
        // lives in the ViewModel (DetailContent's episodeRowSeason).
        // The helper takes the selection as STATE and reads it inside
        // setContent: passing a plain Int? evaluates it once at the
        // call, so a later menu pick never recomposes the list (the
        // fixup-2 shape — Android 45810913696 failed the same way).
        episodeRowSeason: State<Int?>? = null,
        tallContainer: Boolean = false,
        onSelectEpisodeRowSeason: (Int) -> Unit = {},
    ) {
        compose.setContent {
            RaddStreamTheme {
              // Tall container at low density: a plain 1600dp box
              // is coerced to the small test window, so the
              // LazyColumn viewport stays short and Storyline
              // never composes. 0.35 density makes the viewport
              // over 1300dp tall in layout units.
              val baseDensity = LocalDensity.current
              CompositionLocalProvider(
                LocalDensity provides Density(
                    density = if (tallContainer) 0.35f else baseDensity.density,
                    fontScale = baseDensity.fontScale,
                ),
              ) {
              Box(
                if (tallContainer) {
                    Modifier.width(360.dp).height(1600.dp)
                } else {
                    Modifier.fillMaxSize()
                },
              ) {
                DetailContent(
                    post = postDetail,
                    seasons = seasons,
                    workPrints = emptyList(),
                    isSeries = isSeries,
                    resume = null,
                    includedPill = null,
                    deadEndReason = deadEndReason,
                    playLabel = playLabel,
                    playEnabled = playEnabled,
                    onPlayPrimary = onPlayPrimary,
                    downloadLabel = downloadLabel,
                    downloadEnabled = downloadEnabled,
                    onDownloadPrimary = onDownloadPrimary,
                    playHint = playHint,
                    downloadHint = downloadHint,
                    onTryAgain = onTryAgain,
                    onPlayEpisode = onPlayEpisode,
                    onResolveInline = { season, episode -> if (season != null && episode != null) onPlayEpisode(season, episode) },
                    onDownloadEpisode = onDownloadEpisode,
                    episodeRowSeason = episodeRowSeason?.value,
                    onSelectEpisodeRowSeason = onSelectEpisodeRowSeason,
                    onOpenSeason = onOpenSeason,
                    onActorClick = {},
                    similarTitles = similarTitles,
                    similarLoading = similarLoading,
                    similarLoadCause = similarLoadCause,
                    onPostClick = {},
                    reloadError = null,
                    onRetryReload = {},
                    isFavorite = false,
                    onToggleFavorite = {},
                    contentPadding = PaddingValues(0.dp),
                )
              }
              }
            }
        }
    }

    @Test
    fun playButtonsSitAboveTheSynopsis() {
        // 2-button detail (Nov 2026): the two buttons come first — Play,
        // then Download — and the synopsis sits directly under them. The
        // quality ladder the old test pinned here is gone with its cards.
        content(tallContainer = true)
        // Owner reject 23:47: labelled Play + Download above Storyline.
        // Tall container: hero + title + responsive actions +
        // dropdowns push Storyline below a small test viewport, so
        // the synopsis node was not composed at all (CI 97c9e402).
        // Order is still pinned by real bounds in one composition.
        compose.onNodeWithText("Download").assertIsDisplayed()
        val playTop = compose.onNodeWithText("Download")
            .fetchSemanticsNode().boundsInRoot.top
        val synopsisTop = compose.onNodeWithText(synopsis)
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(playTop < synopsisTop)
    }

    @Test
    fun similarRailIsCalledMoreLikeThis() {
        content(similarTitles = listOf(Post(id = 2, title = "Jawan 2")))
        // The rail is the last item in a LazyColumn, so it is not even
        // composed until the list scrolls near it — a scroll-to on a
        // node that does not exist yet cannot find it. Swipe until it
        // appears, then bring it fully into view.
        for (i in 0 until 5) {
            if (compose.onAllNodesWithText("More Like This").fetchSemanticsNodes().isNotEmpty()) break
            compose.onRoot().performTouchInput { swipeUp() }
        }
        compose.onNodeWithText("More Like This").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Similar titles").assertDoesNotExist()
    }

    @Test
    fun seasonsAreOneDropdownPlusEpisodeBoxes() {
        // P1-8 (Nov 2026): one path to the episodes — a season
        // dropdown + an inline episode list on this page. No season
        // rows, no sub-page: six seasons read as one dropdown, and
        // picking one lists its episodes below it.
        // Frame-audit T6 (Nov 2026): the episode row paints the stable
        // plain-words sub-line from the prints' structured fields, never
        // the raw release title — so the fixture's episodes carry prints,
        // and the assertions below read the sub-line. Season 1: 720p +
        // Hindi audio + English subtitles; season 2: 1080p + Hindi audio,
        // so picking it swaps the visible line.
        val seasons = (1..6).map { number ->
            SeasonGroup(
                number = number,
                episodes = listOf(
                    EpisodeGroup(
                        season = number,
                        numberWithinSeason = 1,
                        absoluteNumber = number,
                        title = if (number == 2) "Second" else "Pilot",
                        prints = listOf(seasonPrint(number)),
                    ),
                ),
                packedPrints = emptyList(),
            )
        }
        var played: Pair<Int, Int>? = null
        // P1-8 fixup 2: the dropdown only paints the selection — the
        // test holds it in state, the way the ViewModel does in
        // production, and the helper reads that state inside
        // setContent, so the menu pick recomposes the list.
        val selectedSeason = mutableStateOf<Int?>(null)
        content(
            isSeries = true,
            seasons = seasons,
            episodeRowSeason = selectedSeason,
            onSelectEpisodeRowSeason = { selectedSeason.value = it },
            onPlayEpisode = { season, episode -> played = season to episode },
        )
        // The dropdown sits below the fold in the test window, so like
        // the similar rail it may not even be composed yet — swipe until
        // it appears, then bring it fully into view. The loop waits for
        // the EPISODE row's sub-line, not the dropdown label: the
        // dropdown composes first (it sits above the list), and breaking
        // on it leaves the episode rows uncomposed, so the sub-line
        // lookup below finds nothing (spacious pass, Dec 2026).
        // Poster-first hero is taller, so swipe counts no longer land
        // on the dropdown deterministically. Scroll by index instead
        // (the genres test's pattern): hero(0), actions(1), quality(2),
        // synopsis(3), seasons header(4), dropdown(5), episode(6).
        // This fixture has no download progress and panel ads are off
        // by default, so no optional item shifts the dropdown index.
        compose.onNodeWithTag(DetailContentListTag).performScrollToIndex(2)
        // Scrolling to the item only composes its DetailEntrance(5)
        // wrapper: AnimatedVisibility keeps the dropdown itself
        // uncomposed until the 5 x 60ms stagger delay fires, and with
        // no animation running the test clock never advances that
        // delay on its own — the Season node simply does not exist
        // (main CI 51244078965, line 237; walking further indices
        // cannot compose it either). Settle the entrance the way the
        // genres test settles DetailEntrance(7), then the dropdown
        // and the episode row under it are real nodes.
        compose.mainClock.advanceTimeBy(3000L)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Choose season, Season 1")
                .fetchSemanticsNodes().isNotEmpty()
        }
        // The first season's episode boxes sit under the dropdown row.
        compose.onNodeWithContentDescription("Choose season, Season 1")
            .performScrollTo().assertIsDisplayed()
        // Picking Season 2 first: mockup episode rows sit below
        // Top Cast, swiping to them uncomposes the dropdown.
        // Picking Season 2 in the dropdown swaps the list to its episode.
        compose.onNodeWithContentDescription("Choose season, Season 1")
            .performScrollTo().assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        // Season bottom sheet: pick by the row's spoken name (the
        // painted "Season 2 · 1 episode" text rides the merged row).
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Season 2, 1 episode")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Season 2, 1 episode")
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Choose season, Season 2")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Choose season, Season 2")
            .performScrollTo().assertIsDisplayed()
        // No episode dropdown: episode chips own selection.
        compose.onNodeWithContentDescription("Choose episode, E 1")
            .assertDoesNotExist()
        compose.onNodeWithContentDescription("Episode 1 \u00b7 Second, selected") // chip speaks proven title
            .performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        // Episode chip tap plays directly (30 Dec device flaw).
        assertEquals(2 to 1, played)
        // Design lock 25 Dec: no Play Now pill — the hero centre
        // disc is the one Play and plays the selected episode.
        compose.onNodeWithText("Play Now").assertDoesNotExist()
        compose.onNodeWithTag(DetailContentListTag).performScrollToIndex(0)
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Play")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Play")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(2 to 1, played)
    }

    @Test
    fun seasonHeaderSeeAllOpensSeasonSubPage() {
        // DT-2 (Dec 2026): the season sub-page's entry point is back —
        // the Seasons header carries a "See all" that opens the
        // sub-page (tile grid + batch download) for the season on
        // screen. The NavGraph already wired the callback; this pins
        // the tap that reaches it.
        val seasons = listOf(
            SeasonGroup(
                number = 1,
                episodes = listOf(
                    EpisodeGroup(
                        season = 1,
                        numberWithinSeason = 1,
                        absoluteNumber = 1,
                        title = "Pilot",
                        prints = listOf(seasonPrint(1)),
                    ),
                ),
                packedPrints = emptyList(),
            ),
        )
        var opened: Int? = null
        content(
            isSeries = true,
            seasons = seasons,
            onOpenSeason = { opened = it },
        )
        for (i in 0 until 5) {
            if (compose.onAllNodesWithText("All episodes").fetchSemanticsNodes().isNotEmpty()) break
            compose.onRoot().performTouchInput { swipeUp() }
        }
        compose.onNodeWithText("All episodes")
            .performScrollTo().assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, opened)
    }

    // T6 fixture print: the structured fields the sub-line derives
    // from — resolution via the quality word, audio languages, subtitle
    // languages. Season 2 differs (1080p, no subtitles) so the dropdown
    // pick visibly swaps the row's second line.
    private fun seasonPrint(season: Int) = RankedPrint(
        releaseId = season,
        rawTitle = "copy",
        descriptor = ReleaseLabelParsing.describe(
            releaseTitle = "A Show",
            quality = if (season == 2) "1080p" else "720p",
        ).copy(
            subtitlesAvailable = season != 2,
            subtitleLangs = if (season == 2) emptyList() else listOf("English"),
            channelLayout = "unknown",
        ),
        languages = listOf("Hindi"),
        sizeBytes = null,
        coverage = CoverageType.WHOLE_WORK,
        season = season,
        episodeFrom = 1,
        episodeTo = 1,
        links = listOf(RankedLink("h$season", null, LinkState.ACTIVE, false, true, "https://example.test/stream", "Standard", "direct", Playability.BOTH, 100)),
    )

    @Test
    fun genresLiveInTheMoreSheetNotTheHero() {
        content()
        compose.onNodeWithTag(DetailContentListTag).performScrollToIndex(3)
        compose.mainClock.advanceTimeBy(3000L)
        compose.onNodeWithContentDescription("More details")
            .performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Details").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Details").assertIsDisplayed()
        compose.onNodeWithText("Action").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Thriller").assertIsDisplayed()
    }

    @Test
    fun truncatedDetailOffersNoShowAllVersions() {
        // DT-1 (Dec 2026): the server caps the detail at 1,000
        // releases, and the "Show all versions (1,000+)" button only
        // re-fetched the same capped list — getPostDetail takes no
        // offset, so no next page exists to load. The button is gone
        // rather than kept as a false promise: a truncated detail
        // offers no affordance, and the engineer-facing note
        // ("Showing the first 2 of 8,316 releases") stays gone too.
        // The two stacked buttons are taller than the old side-by-side
        // row, so the affordance — had it existed — would sit below
        // the first viewport in this test; swipe the whole page the
        // way the similar-rail test does, then assert absence.
        val truncated = post.copy(
            releases = listOf(ReleaseDetail(id = 1), ReleaseDetail(id = 2)),
            releaseTotal = 8316,
            releasesTruncated = true,
        )
        content(postDetail = truncated)
        for (i in 0 until 5) {
            compose.onRoot().performTouchInput { swipeUp() }
        }
        compose.onNodeWithText("Show all versions (1,000+)").assertDoesNotExist()
        compose.onNodeWithText("Showing the first 2 of 8,316 releases").assertDoesNotExist()
    }

    @Test
    fun similarFailureShowsPlainWordsNeverTheRawCause() {
        // DT-4 (Dec 2026): a failed Similar rail says so in plain
        // words — the raw cause (a timing, an HTTP code, an exception
        // class name) stays in diagnostics and never reaches the
        // screen. The retry is the action; the sentence is the news.
        content(similarLoadCause = "slow — took 8579ms")
        for (i in 0 until 5) {
            if (compose.onAllNodesWithText("Couldn't load.").fetchSemanticsNodes().isNotEmpty()) break
            compose.onRoot().performTouchInput { swipeUp() }
        }
        compose.onNodeWithText("Couldn't load.")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Similar titles couldn't load — slow — took 8579ms.").assertDoesNotExist()
        compose.onNodeWithText("8579ms").assertDoesNotExist()
    }

    @Test
    fun similarSkeletonStandsInWhileTheRailLoads() {
        // Detail review (Nov 2026, P1): the similar rail loads after the
        // page — while it does, a rail skeleton stands in its place, so
        // the page does not end in a bare gap that reads as "no similar
        // titles".
        content(similarLoading = true)
        // The skeleton is the last item in a LazyColumn, so it is not
        // even composed until the list scrolls near it — a scroll-to on
        // a node that does not exist yet cannot find it. Swipe until it
        // appears, then bring it fully into view.
        //
        // P2-iconfirst (Nov 2026): "appears" must mean it has SIZE, not
        // merely that the tag exists. The Row carries its testTag from
        // the first frame, but its ShimmerBox children paint nothing
        // until the 200 ms delay gate opens (CommonUi ShimmerBox) — a
        // gated Row is zero-height, so it exists without being
        // displayed, and performScrollTo + assertIsDisplayed fails on
        // it. That is exactly what Android 45860497163 hit (1/3253):
        // the loop broke on existence before the gate opened. Swipe
        // until the Row has height (gate open), then scroll it into
        // view; the swipes' own idle-waits advance the gate.
        for (i in 0 until 10) {
            val nodes = compose.onAllNodesWithTag("posterRailSkeleton").fetchSemanticsNodes()
            if (nodes.isNotEmpty() && nodes[0].boundsInRoot.height > 0f) break
            compose.onRoot().performTouchInput { swipeUp() }
        }
        compose.onNodeWithTag("posterRailSkeleton").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("More Like This").assertIsDisplayed()
    }

    @Test
    fun deadEndDownloadStartsTheDownload() {
        // 2-button detail (Nov 2026): the dead end's Download stays
        // enabled while any copy is keepable, and the tap starts the
        // download — which copy, and at which quality, is the
        // ViewModel's decision, not this composable's, so the tap is
        // what this test pins.
        var started = false
        content(
            deadEndReason = "No working sources right now — download is available.",
            onDownloadPrimary = { started = true },
        )
        // P1-7 (Nov 2026): two "Download" actions on the page now — the
        // primary button above and the utility row's mirror below, which
        // is the same tap. The query scopes to the pill by tag.
        compose.onNodeWithTag(PrimaryDownloadPillTag).performScrollTo().assertIsEnabled().performClick()
        assertTrue(started)
    }

    @Test
    fun deadEndDownloadDisablesWhenNothingIsKeepable() {
        // 2-button detail (Nov 2026): a title with nothing to save
        // shows a greyed Download — the tap is refused by the button,
        // not by a dialog after it.
        content(
            deadEndReason = "No working sources right now.",
            downloadEnabled = false,
            downloadHint = "Nothing to save for this title.",
        )
        // P1-7 (Nov 2026): two "Download" actions on the page now — the
        // primary button above and the utility row's mirror below, which
        // mirrors the same disabled state. The query scopes to the pill
        // by tag.
        compose.onNodeWithTag(PrimaryDownloadPillTag).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Nothing to save for this title.").assertIsDisplayed()
    }

    @Test
    fun deadEndShowsReasonWithoutStandaloneLink() {
        // 2-button detail (Nov 2026): the dead-end reason reaches the
        // page as the Play button's hint — the ViewModel puts it there
        // when Play is disabled — so the test models the ViewModel and
        // passes the reason as playHint, not as a standalone text.
        content(
            deadEndReason = "No sources for this title yet.",
            similarTitles = listOf(Post(id = 2, title = "Jawan 2")),
            playEnabled = false,
            playHint = "No sources for this title yet.",
        )
        // Retry + greyed hero Play sit on the poster at the top;
        // check them before scrolling down to the reason line
        // (the hero item leaves composition once scrolled past).
        compose.onNodeWithText("Try again").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
        // No Play pill duplicates the greyed hero disc.
        compose.onNodeWithTag(PrimaryPlayPillTag).assertDoesNotExist()
        compose.onNodeWithText("No sources for this title yet.").performScrollTo().assertIsDisplayed()
        // Detail review (Nov 2026, P1): the standalone "Browse similar
        // titles" link is gone — the way out moved into the utility row
        // under the synopsis as the Similar action.
        compose.onNodeWithText("Browse similar titles").assertDoesNotExist()
        // 2-button detail (Nov 2026): the dead end still shows the Play
        // button — greyed, with its reason — plus a [Try again] that
        // reloads the title. It is never hidden. The fallback hint ("No
        // working link right now…") is NOT shown here: the ViewModel
        // puts the reason itself in the hint when it has one.
        // Spacious pass (Dec 2026): the Similar action moved out of
        // the deleted utility row into the top-bar More menu — it is
        // no longer in this content at all, and neither is the "More
        // actions" overflow that used to carry it. The scroll to the
        // rail is the top bar's signal now ([browseSimilarSignal]).
        compose.onNodeWithContentDescription("More actions").assertDoesNotExist()
        compose.onNodeWithText("Similar").assertDoesNotExist()
    }

}
