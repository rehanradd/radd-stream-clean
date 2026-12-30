package com.raddstream.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.SuggestItem
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.kidsPlayerEntryAllowed
import com.raddstream.app.ui.navigation.kidsRouteAllowed
import com.raddstream.app.ui.screens.isLiveTvSearchQuery
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Kids Lock — family-only, default-deny, on every surface a kid can
 * reach: Search, Live TV, Home, Detail, Downloads and cold start.
 *
 * The rule under all of them ([KidsLock]): a strong Family/Kids signal
 * passes, an adult/deny genre vetoes, and unknown (no genre, weak
 * genre only, unlisted route, unknown mode at cold start) is denied —
 * never shown while the app makes up its mind. State-level pins cover
 * what a unit test can own; source pins cover the Compose gates that
 * need a device, each paired with the behaviour it guards so a deleted
 * gate fails here instead of passing by accident.
 */
@RunWith(RobolectricTestRunner::class)
class KidsFamilyOnlySurfacesTest {

    private fun post(id: Int, genres: String?) = Post(id = id, title = "Title $id", genres = genres)

    private val family = post(1, "Animation, Family")
    private val adult = post(2, "Family, Horror")
    private val unknown = post(3, null)
    private val weakOnly = post(4, "Animation, Comedy")

    private fun tile(post: Post) = ResumeTile(
        post = post, season = 0, episode = 0,
        positionMs = 0L, durationMs = 0L, workRef = "work-${post.id}",
    )

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun mainSource(relative: String): String =
        File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/$relative")
            .also { assertTrue("nothing to read at $relative", it.isFile) }
            .readText()

    // ── Search ───────────────────────────────────────────────────────────

    @Test
    fun `search results keep family only - adult and unknown denied`() {
        val kept = KidsLock.filterPosts(
            listOf(family, adult, unknown, weakOnly),
            genresOf = { it.genreList },
        )
        assertEquals(listOf(family), kept)
        // The chips a kid may pick never offer a deny genre.
        val chips = quickGenreFilters(kidsMode = true).map { it.name }
        assertFalse(chips.any { it in listOf("HORROR", "ROMANCE", "THRILLER", "ACTION") })
        assertTrue(KidsSafeGenreFilters.none { it.name in listOf("HORROR", "ROMANCE", "THRILLER") })
    }

    @Test
    fun `search hides every unvetted surface in kids mode`() {
        val state = SearchUiState(
            kidsMode = true,
            query = "horror",
            recents = listOf("horror"),
            savedFilters = listOf(SavedSearchFilter(SearchFilters())),
            suggestions = listOf(SuggestItem(id = 2, title = "Title 2", year = null)),
            localResults = listOf(
                LocalSearchResult(title = "Title 2", year = null, type = null, posterUrl = null),
            ),
            localResultsQuery = "horror",
            trending = listOf(family, adult),
            recommended = listOf(unknown),
            continueWatching = listOf(tile(family), tile(adult), tile(unknown)),
            firstPageTotal = 45,
        )
        assertTrue(state.visibleRecents.isEmpty())
        assertTrue(state.visibleSavedFilters.isEmpty())
        assertTrue(state.visibleSuggestions.isEmpty())
        assertTrue(state.visibleLocalResults.isEmpty())
        assertTrue(state.visibleTrending.isEmpty())
        assertTrue(state.visibleRecommended.isEmpty())
        assertEquals(listOf(1), state.visibleContinueWatching.map { it.post.id })
        assertEquals(0, state.visibleFirstPageTotal)
        // Entering Kids wipes the adult query itself, not just results.
        val cleared = state.copy(kidsMode = false).kidsCleared()
        assertEquals("", cleared.query)
        assertTrue(cleared.suggestions.isEmpty())
        assertTrue(cleared.localResults.isEmpty())
    }

    // ── Live TV ──────────────────────────────────────────────────────────

    @Test
    fun `live tv is denied by route, search entry and home doors`() {
        assertFalse(kidsRouteAllowed(Screen.LiveTv.route))
        assertFalse(kidsPlayerEntryAllowed(Screen.LiveTv.route))
        // The query is recognised, but both search entries gate on mode.
        assertTrue(isLiveTvSearchQuery("live tv"))
        val search = mainSource("ui/screens/SearchScreen.kt")
        assertEquals(
            2,
            Regex("""!state\.kidsMode && isLiveTvSearchQuery""").findAll(search).count(),
        )
        // Home: no Live rail and no header pill in Kids Mode, and the
        // rail tap door itself stays shut in the nav graph.
        val home = mainSource("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("if (!kidsMode && filter == HomeFilter.All &&"))
        val nav = mainSource("ui/navigation/NavGraph.kt")
        assertTrue(nav.contains("onOpenLiveTv = { if (!kidsMode)"))
        assertTrue(nav.contains("onPlayLiveChannel"))
    }

    // ── Home ─────────────────────────────────────────────────────────────

    @Test
    fun `home rails continue and saved keep family only`() {
        val rail = HomeSection(
            key = "mixed", title = "Mixed", type = null,
            items = listOf(family, adult, unknown, weakOnly),
        )
        val state = HomeUiState(
            kidsMode = true,
            sections = listOf(rail),
            continueWatching = listOf(tile(family), tile(adult), tile(unknown)),
            savedPosts = listOf(family, adult, unknown),
        )
        assertEquals(listOf(1), state.visibleSections.single().items.map { it.id })
        assertEquals(listOf(1), state.visibleContinueWatching.map { it.post.id })
        assertEquals(listOf(1), state.visibleSavedPosts.map { it.id })
        // The hero is picked from the already-filtered rails.
        val home = mainSource("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("selectHeroSection(panelRows"))
    }

    @Test
    fun `home language pool keeps family only in kids mode`() {
        // Hindi/Urdu/Punjabi chip pools are fetched unfiltered; the
        // pool rail + hero paint from visibleLanguagePools, never raw.
        val pools = mapOf(
            "urdu" to listOf(family, adult, unknown, weakOnly),
            "hindi" to listOf(adult, unknown),
        )
        val kids = HomeUiState(kidsMode = true, languagePools = pools)
        assertEquals(listOf(1), kids.visibleLanguagePools.getValue("urdu").map { it.id })
        // Fetched but nothing kid-safe: key stays, pool reads empty.
        assertTrue(kids.visibleLanguagePools.getValue("hindi").isEmpty())
        // Normal mode paints the raw pool untouched (same instance).
        val normal = HomeUiState(kidsMode = false, languagePools = pools)
        assertTrue(normal.visibleLanguagePools === pools)
        // No Home surface reads the raw pool (rail, hero, category art).
        val home = mainSource("ui/screens/HomeScreen.kt")
        assertFalse(home.contains("state.languagePools"))
        assertTrue(home.contains("state.visibleLanguagePools[wire]"))
    }

    // ── Detail ───────────────────────────────────────────────────────────

    @Test
    fun `detail admits family only - adult and unknown blocked`() {
        assertTrue(KidsLock.isKidAppropriate(PostDetail(1, "T", genres = "Animation, Family")))
        assertFalse(KidsLock.isKidAppropriate(PostDetail(2, "T", genres = "Family, Horror")))
        assertFalse(KidsLock.isKidAppropriate(PostDetail(3, "T", genres = null)))
        assertFalse(KidsLock.isKidAppropriate(PostDetail(4, "T", genres = "Animation, Comedy")))
        // A flagged/refused row is denied even with friendly genres.
        assertFalse(KidsLock.isKidAppropriate(true, false, listOf("Family")))
        assertFalse(KidsLock.isKidAppropriate(null, true, listOf("Family")))
        // The ViewModel refuses the title itself (no poster/Play leak).
        val detailVm = mainSource("viewmodel/DetailViewModel.kt")
        assertTrue(detailVm.contains("kidsBlocked = true"))
        assertTrue(detailVm.contains("!KidsLock.isKidAppropriate(detail)"))
    }

    // ── Downloads ────────────────────────────────────────────────────────

    @Test
    fun `downloads are denied by route, tab and detail button`() {
        assertFalse(kidsRouteAllowed(Screen.Downloads.route))
        assertFalse(kidsRouteAllowed(Screen.Profile.route))
        assertFalse(kidsRouteAllowed(Screen.MyList.route))
        assertFalse(kidsRouteAllowed(Screen.PlayerLocal.route))
        assertFalse(kidsRouteAllowed("brand_new_route"))
        assertFalse(kidsRouteAllowed(null))
        // Detail's Download button is off in Kids Mode.
        val (label, enabled, hint) = downloadButtonState(
            downloadedUri = null,
            kidsMode = true,
            prepare = DownloadPrepareState.NotStarted,
            legacyLabel = "Download",
            legacyEnabled = true,
            legacyHint = null,
            isSeriesLike = false,
        )
        assertEquals("Download", label)
        assertFalse(enabled)
        assertEquals("Downloads are off in Kids Mode.", hint)
        // The bottom bar shrinks to Home only in Kids Mode
        // (Downloads/My List/Profile tabs are adult surfaces;
        // downloads stay allowed for adults, denied for kids).
        val nav = mainSource("ui/navigation/NavGraph.kt")
        assertTrue(nav.contains("""!kidsMode || it == "home""""))
    }

    // ── Cold start ───────────────────────────────────────────────────────

    @Test
    fun `cold start holds on loading until kids mode is known`() {
        val main = mainSource("MainActivity.kt")
        // Unknown (null) until DataStore answers — never seeded adult.
        assertTrue(main.contains("collectAsState(initial = null)"))
        assertTrue(main.contains("kidsModeActive == null"))
        assertTrue(main.contains("kidsMode = kidsModeActive == true"))
    }

    @Test
    fun `kids mode survives a cold start`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = ServerSettingsRepository(context)
        try {
            repo.setKidsModeActive(true)
            // A fresh repository instance: the next launch's reader.
            assertTrue(ServerSettingsRepository(context).kidsModeActive.first())
        } finally {
            repo.setKidsModeActive(false)
        }
    }

    // ── Recovery leak surfaces ───────────────────────────────────────────

    @Test
    fun `forgot pin is on every gate and leaks nothing`() {
        val dialog = mainSource("ui/components/KidsForgotPinDialog.kt")
        // Masked always, no show toggle, generic error, cancel drops auth.
        assertTrue(dialog.contains("PasswordVisualTransformation()"))
        assertFalse(dialog.contains("Show recovery code"))
        assertFalse(dialog.contains("Show account code"))
        assertTrue(dialog.contains("KidsLock.RECOVERY_GENERIC_ERROR"))
        assertTrue(dialog.contains("viewModel.cancelRecovery()"))
        assertFalse(dialog.contains("Log."))
        // Every PIN gate offers it: Settings lock + Home exit (nav
        // graph), Settings card, player unlock.
        assertTrue(mainSource("ui/navigation/NavGraph.kt").contains("KidsForgotPinDialog("))
        assertTrue(mainSource("ui/screens/SettingsScreen.kt").contains("KidsForgotPinDialog("))
        assertTrue(mainSource("ui/screens/PlayerScreen.kt").contains("KidsForgotPinDialog("))
        assertTrue(mainSource("ui/components/PinPadDialog.kt").contains("Forgot PIN?"))
        // No clear-data reset copy or path anywhere in the flow.
        for (path in listOf(
            "ui/screens/SettingsScreen.kt",
            "viewmodel/KidsLock.kt",
            "viewmodel/KidsLockViewModel.kt",
            "data/ServerSettingsRepository.kt",
            "ui/components/KidsForgotPinDialog.kt",
        )) {
            assertFalse(path, mainSource(path).contains("clearing app data"))
            assertFalse(path, mainSource(path).contains("clear app data"))
        }
        // Storage is salt + hash only — no plaintext-code key exists.
        val repo = mainSource("data/ServerSettingsRepository.kt")
        assertTrue(repo.contains("kids_recovery_salt"))
        assertTrue(repo.contains("kids_recovery_hash"))
        assertFalse(repo.contains("kids_recovery_code"))
    }
}
