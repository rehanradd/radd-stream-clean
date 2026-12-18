package com.raddstream.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.ui.components.PinPadDialog
import com.raddstream.app.ui.components.heroMetaLine
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.AccountOverviewUiState
import com.raddstream.app.viewmodel.ActorUiState
import com.raddstream.app.viewmodel.dataUsageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Lane D (3634): hero/art/metadata, share/help/report, Kids, profile/settings. */
@RunWith(RobolectricTestRunner::class)
class LaneDScreensTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun heroMetaHidesJunkGenreAndKeepsRealFacts() {
        val junk = Post(
            id = 1, title = "T", year = 2026, imdbRating = "7.4",
            genres = "Hindi Dub, NETFLIX",
        )
        assertEquals("\u2605 7.4 \u00b7 2026", heroMetaLine(junk))
        val real = junk.copy(genres = "Hindi Dub, science-fiction")
        assertEquals("\u2605 7.4 \u00b7 2026 \u00b7 Sci-Fi", heroMetaLine(real))
        assertEquals("", heroMetaLine(Post(id = 2, title = "T", genres = "Unknown")))
    }

    @Test
    fun detailBackdropSkipsPlaceholderLogoAndPoster() {
        val post = PostDetail(
            id = 9, title = "T",
            posterUrl = "https://img.test/poster.jpg",
            backdropUrls = "[\"Unknown\", \"https://img.test/logo.png\", " +
                "\"https://img.test/poster.jpg\", \"https://img.test/back.jpg\"]",
        )
        assertEquals(listOf("https://img.test/back.jpg"), detailBackdropCandidates(post))
    }

    @Test
    fun detailPosterCandidatesChainPosterThenBackdrops() {
        // Poster parity: dead/logo poster must fall through to backdrop.
        val post = PostDetail(
            id = 9, title = "T",
            posterUrl = "https://img.test/no-poster.png",
            backdropUrls = "[\"https://img.test/logo.png\", " +
                "\"https://img.test/back.jpg\", \"https://img.test/back.jpg\"]",
        )
        assertEquals(listOf("https://img.test/back.jpg"), detailPosterCandidates(post))
        val withPoster = post.copy(posterUrl = "https://img.test/poster.jpg")
        assertEquals(
            listOf("https://img.test/poster.jpg", "https://img.test/back.jpg"),
            detailPosterCandidates(withPoster),
        )
    }

    @Test
    fun shareOmitsDeadLinkForV2RowAndUsesCleanTitle() {
        val v2 = PostDetail(id = 0, title = "Film (2026) English Movie", cleanTitle = "Film (2026) English Movie", year = 2026)
        val text = shareText(v2, "Check out \"Film\" in RADD Stream.")
        assertFalse(text.contains("detail/0"))
        val v1 = shareText(v2.copy(id = 42), "")
        assertTrue(v1.contains("Film"))
        assertTrue(v1.contains("https://"))
        assertTrue(v1.contains("/detail/42"))
        assertFalse(v1.contains("radd://"))
    }

    @Test
    fun actorWorksFilterInKidsMode() {
        val state = ActorUiState(
            kidsMode = true,
            works = listOf(
                Post(id = 1, title = "Kids", genres = "Animation, Family"),
                Post(id = 2, title = "Adult", genres = "Horror"),
            ),
        )
        assertEquals(listOf(1), state.visibleWorks.map { it.id })
        assertEquals(2, state.copy(kidsMode = false).visibleWorks.size)
    }

    @Test
    fun dataUsageAllTimeNeverBelowSession() {
        val usage = dataUsageUi(
            sessionStreamedBytes = 5_000_000,
            sessionDownloadedBytes = 2_000_000,
            persistedStreamedBytes = 1_000_000,
            pendingStreamedBytes = 0,
            persistedDownloadedBytes = 10_000_000,
            pendingDownloadedBytes = 0,
        )
        assertEquals(5_000_000L, usage.totalStreamedBytes)
        assertEquals(10_000_000L, usage.totalDownloadedBytes)
        assertTrue(usage.totalBytes >= usage.sessionTotalBytes)
    }

    @Test
    fun maskedCodeKeepsShapeAndLastFourOnly() {
        // 3714: fully masked by default, last four included.
        assertEquals("••••  ••••  ••••  ••••", maskedAccountCode("ABCD1234EFGHWXYZ"))
        assertEquals("••••", maskedAccountCode("AB12"))
    }

    @Test
    fun profileKidsHidesAdultDoorsAndSignOut() {
        compose.setContent {
            RaddStreamTheme {
                ProfileContent(
                    state = AccountOverviewUiState(signedIn = true, paywallVisible = true),
                    onBackClick = {},
                    onOpenDashboard = {},
                    onSignOut = {},
                    kidsMode = true,
                )
            }
        }
        compose.onNodeWithText("Dashboard").assertDoesNotExist()
        compose.onNodeWithText("My List").assertDoesNotExist()
        compose.onNodeWithText("Watch history").assertDoesNotExist()
        compose.onNodeWithText("Downloads").assertDoesNotExist()
        compose.onNodeWithText("Premium").assertDoesNotExist()
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("Kids Lock").assertIsDisplayed()
    }

    @Test
    fun helpPremiumSectionOnlyWhenGateOn() {
        compose.setContent {
            RaddStreamTheme {
                HelpContent(
                    faqExpanded = true,
                    onFaqToggle = {},
                    onReportClick = {},
                    onContactClick = {},
                    onAboutClick = {},
                    reportMessage = "Thanks — we've sent your report.",
                    reportMessageIsError = false,
                    gateOn = false,
                )
            }
        }
        compose.onNodeWithText("Thanks — we've sent your report.").assertIsDisplayed()
        compose.onNodeWithText("Premium").assertDoesNotExist()
        compose.onNodeWithText("Watch").assertIsDisplayed()
    }

    @Test
    fun pinPadLockoutCountsDownAndReenables() {
        var pin: String? = null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            RaddStreamTheme {
                PinPadDialog(
                    title = "Enter PIN",
                    subtitle = "Kids Mode is on — enter the PIN to exit.",
                    error = null,
                    lockedOutSeconds = 2,
                    onPinComplete = { pin = it },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Too many wrong tries — try again in 2 seconds.").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_100)
        compose.onNodeWithText("Too many wrong tries — try again in 1 seconds.").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_100)
        compose.onNodeWithText("Too many wrong tries — try again in 1 seconds.").assertDoesNotExist()
        listOf("1", "2", "3", "4").forEach {
            compose.onNodeWithText(it).performClick()
        }
        assertEquals("1234", pin)
    }

    @Test
    fun reportSheetShowsSendingState() {
        compose.setContent {
            RaddStreamTheme {
                ReportBrokenStreamSheetBody(
                    isSubmitting = true,
                    onSubmit = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Sending…").assertIsDisplayed()
    }
}
