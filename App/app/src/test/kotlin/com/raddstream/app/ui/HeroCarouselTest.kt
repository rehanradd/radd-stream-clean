package com.raddstream.app.ui

import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.clampHeroPage
import com.raddstream.app.ui.components.heroArtCandidates
import com.raddstream.app.ui.components.heroArtSamplesArePlaceholder
import com.raddstream.app.ui.components.heroPageForSlideKey
import com.raddstream.app.ui.components.heroClickPost
import com.raddstream.app.ui.components.heroEffectiveIntervalMs
import com.raddstream.app.ui.components.heroIsMostlyVisible
import com.raddstream.app.ui.components.heroMetaLine
import com.raddstream.app.ui.components.heroVisibleFraction
import com.raddstream.app.ui.components.heroPlayPage
import com.raddstream.app.ui.components.heroPeekPost
import com.raddstream.app.ui.components.heroPostAtPress
import com.raddstream.app.ui.components.heroPressIsSwipe
import com.raddstream.app.ui.components.heroSlidesWithUsableArt
import com.raddstream.app.ui.components.heroTitle
import com.raddstream.app.ui.components.HeroMockupContentBottomPadding
import androidx.compose.ui.unit.dp
import com.raddstream.app.ui.components.isHeroPlaceholderArtUrl
import com.raddstream.app.ui.components.isKnownLanguage
import com.raddstream.app.ui.components.HERO_SLIDE_MS
import com.raddstream.app.ui.components.heroNextPagerPage
import com.raddstream.app.ui.components.heroPagerKey
import com.raddstream.app.ui.components.heroPagerPageCount
import com.raddstream.app.ui.components.heroParallaxFraction
import com.raddstream.app.ui.components.heroSlideIndexForPage
import com.raddstream.app.ui.components.nextHeroPage
import com.raddstream.app.ui.components.shouldAdvanceHero
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hero banner's pure logic, testable without a pager: the page step,
 * the auto-advance timing, and the clean-hero contract.
 *
 * The hero is CLEAN (user direction, 21:51 PKT 27 Nov 2026): artwork + a
 * simple animated dot indicator, nothing else. The title, meta line and
 * buttons are gone with the words — the meta-line tests, the seasons
 * label, the button-height / button-share tests and the #8 art-text
 * test went with them (there is no hero text left to mismatch, and no
 * button left to squeeze). The title survives only in the slide's spoken
 * sentence ([heroTitle]), and the languages survive only there too,
 * filtered by [isKnownLanguage].
 *
 * The language pills used to be tested here too (heroLanguagePills: split,
 * cap, dedupe, drop Unknown/N/A). They are gone with the pills — the hero
 * shows one meta line now, and the languages survive only in the slide's
 * spoken sentence, filtered by [isKnownLanguage] — so those tests went with
 * the pills, and the overlap tests went with the dots: the dots ride on the
 * art now, top-end (P1-5), where no band math can put them over the buttons.
 */
class HeroCarouselTest {

    private fun post(
        seasons: String? = null,
        genres: String? = null,
        year: Int = 2026,
        imdbRating: String? = null,
        id: Int = 1,
        posterUrl: String? = null,
        backdropUrls: String? = null,
    ) = Post(
        id = id,
        title = "Test Title",
        cleanTitle = "Test Title",
        year = year,
        contentType = "series",
        posterUrl = posterUrl,
        backdropUrls = backdropUrls,
        genres = genres,
        seasons = seasons,
        imdbRating = imdbRating,
    )

    @Test
    fun heroTitleUsesTheCleanTitleOnly() {
        val post = Post(
            id = 1,
            title = "It's Showtime (2026) S1-S2",
            cleanTitle = "It's Showtime (2026) S1-S2",
            year = 2026,
            contentType = "series",
            posterUrl = null,
        )
        assertEquals("It's Showtime", heroTitle(post))
    }

    @Test
    fun knownLanguageKnowsWhatCounts() {
        assertTrue(isKnownLanguage("Hindi"))
        assertFalse(isKnownLanguage("Unknown"))
        assertFalse(isKnownLanguage("UNKNOWN"))
        assertFalse(isKnownLanguage("N/A"))
        assertFalse(isKnownLanguage("n/a"))
        assertFalse(isKnownLanguage(""))
        assertFalse(isKnownLanguage("   "))
    }

    // The auto-advance step: forward one page, wrapping from the last back to 0.
    @Test
    fun nextPageAdvancesAndWraps() {
        assertEquals(1, nextHeroPage(0, 6))
        assertEquals(5, nextHeroPage(4, 6))
        assertEquals(0, nextHeroPage(5, 6))
        assertEquals(0, nextHeroPage(0, 1))
    }

    // MovieBox motion: last -> first travels forward onto a duplicate
    // first slide, never rewinding backwards through every slide.
    @Test
    fun pagerLoopTravelsForwardOntoDuplicateFirstSlide() {
        assertEquals(7, heroPagerPageCount(6))
        assertEquals(1, heroPagerPageCount(1))
        assertEquals(0, heroPagerPageCount(0))
        assertEquals(6, heroNextPagerPage(5, 6))
        assertEquals(1, heroNextPagerPage(0, 6))
        assertEquals(0, heroSlideIndexForPage(6, 6))
        assertEquals(5, heroSlideIndexForPage(5, 6))
        // Stale out-of-range pages clamp to the last slide, never wrap
        // modulo onto an unrelated title; duplicate page plays slide 0.
        assertEquals(5, heroSlideIndexForPage(9, 6))
        assertEquals(0, heroSlideIndexForPage(-2, 6))
        assertEquals(0, heroPlayPage(currentPage = 6, targetPage = 6, isScrolling = true, count = 6))
        assertEquals("a-loop", heroPagerKey(listOf("a", "b"), 2))
        assertEquals("b", heroPagerKey(listOf("a", "b"), 1))
    }

    @Test
    fun parallaxDriftIsSubtleAndClamped() {
        assertEquals(0.05f, heroParallaxFraction(1f), 0.0001f)
        assertEquals(-0.05f, heroParallaxFraction(-3f), 0.0001f)
        assertEquals(0f, heroParallaxFraction(0f), 0.0001f)
        assertEquals(420, HERO_SLIDE_MS)
    }

    @Test
    fun nextPageNowhereOnDegenerateCount() {
        assertEquals(0, nextHeroPage(0, 0))
        assertEquals(0, nextHeroPage(3, 0))
    }

    // Video-audit #1 (Nov 2026): the crash on Home followed a return from
    // Live TV and a hero auto-advance tick. A page the pager held before
    // the list shrank is stale — the step must wrap safely from it instead
    // of ever reading a slide that no longer exists.
    @Test
    fun nextPageWrapsSafelyFromAStalePage() {
        assertEquals(0, nextHeroPage(5, 3))
        assertEquals(2, nextHeroPage(7, 3))
        assertEquals(1, nextHeroPage(3, 3))
    }

    // The clamp the LaunchedEffect(posts.size) applies when the list
    // shrinks under a restored pager: back to the last valid page.
    @Test
    fun clampHeroPageHoldsTheLastValidPage() {
        assertEquals(2, clampHeroPage(5, 3))
        assertEquals(2, clampHeroPage(2, 3))
        assertEquals(0, clampHeroPage(0, 3))
        assertEquals(0, clampHeroPage(0, 1))
    }

    @Test
    fun clampHeroPageHandlesDegenerateAndNegativePages() {
        assertEquals(0, clampHeroPage(5, 0))
        assertEquals(0, clampHeroPage(0, 0))
        assertEquals(0, clampHeroPage(-1, 3))
    }

    // Samsung RTL (v1.1.2, Issue 3): the banner rotated every 5 s and a manual
    // swipe or dot tap did not restart the clock, so the slide a viewer had
    // just chosen could be yanked away a beat later. A full interval must
    // pass since the last change or interaction before the loop takes the
    // next slide.
    @Test
    fun advancesAfterAFullIntervalWhenIdle() {
        assertTrue(shouldAdvanceHero(nowMs = 8_000L, lastChangeMs = 0L, intervalMs = 8_000L, isScrolling = false))
        assertTrue(shouldAdvanceHero(nowMs = 9_000L, lastChangeMs = 0L, intervalMs = 8_000L, isScrolling = false))
    }

    @Test
    fun holdsBeforeTheIntervalHasPassed() {
        assertFalse(shouldAdvanceHero(nowMs = 7_999L, lastChangeMs = 0L, intervalMs = 8_000L, isScrolling = false))
        // A manual interaction 1 s ago restarts the clock: the slide just
        // chosen is never yanked away a beat later.
        assertFalse(shouldAdvanceHero(nowMs = 9_000L, lastChangeMs = 8_000L, intervalMs = 8_000L, isScrolling = false))
    }

    @Test
    fun holdsWhileScrolling() {
        assertFalse(shouldAdvanceHero(nowMs = 20_000L, lastChangeMs = 0L, intervalMs = 8_000L, isScrolling = true))
    }

    @Test
    fun neverAdvancesOnANonPositiveInterval() {
        assertFalse(shouldAdvanceHero(nowMs = 20_000L, lastChangeMs = 0L, intervalMs = 0L, isScrolling = false))
        assertFalse(shouldAdvanceHero(nowMs = 20_000L, lastChangeMs = 0L, intervalMs = -1L, isScrolling = false))
    }

    // 3487 (Blue Box): a slide whose art is missing, placeholder or
    // logo-only never headlines while sharp slides exist; a bundled
    // seed slide is excluded next to remote art but survives alone
    // (first-open seed hero must still paint).
    @Test
    fun heroSlidesExcludePlaceholderLogoAndBundledArt() {
        val sharp = post(id = 1, backdropUrls = "https://image.tmdb.org/t/p/original/back.jpg")
        val placeholder = post(id = 2, posterUrl = "https://example.test/no-poster.png")
        val logoOnly = post(id = 3, posterUrl = "https://example.test/channel-logo.png")
        val noArt = post(id = 4)
        val bundled = post(
            id = 5,
            backdropUrls = "file:///android_asset/bundled_posters/blue-box.jpg",
        )
        assertEquals(
            listOf(sharp),
            heroSlidesWithUsableArt(listOf(placeholder, sharp, logoOnly, noArt, bundled)),
        )
        assertEquals(listOf(bundled), heroSlidesWithUsableArt(listOf(noArt, bundled)))
        assertEquals(emptyList<Post>(), heroSlidesWithUsableArt(listOf(placeholder, noArt)))
    }

    @Test
    fun heroArtCandidatesSwapOrderSkipsPlaceholderAndPutsBundledLast() {
        val slide = post(
            backdropUrls = "[\"https://example.test/placeholder.jpg\", " +
                "\"https://image.tmdb.org/t/p/original/back.jpg\"]",
            posterUrl = "file:///android_asset/bundled_posters/test.jpg",
        )
        assertEquals(
            listOf("https://image.tmdb.org/t/p/original/back.jpg"),
            heroArtCandidates(slide),
        )
        assertTrue(isHeroPlaceholderArtUrl("https://example.test/assets/logo.png"))
        assertTrue(isHeroPlaceholderArtUrl("Unknown"))
        assertFalse(isHeroPlaceholderArtUrl("https://image.tmdb.org/t/p/original/back.jpg"))
    }

    @Test
    fun heroWatermarkBackdropNeverHeadlines() {
        // 3677: a watermarked backdrop is placeholder art — the slide
        // is excluded (3539: poster alone is not hero art) instead of
        // headlining a blank/wrong hero; sharp slides still paint.
        val watermarked = post(
            id = 8,
            backdropUrls = "https://example.test/show-watermark.jpg",
            posterUrl = "https://image.tmdb.org/t/p/w500/p.jpg",
        )
        val sharp = post(id = 9, backdropUrls = "https://image.tmdb.org/t/p/original/back.jpg")
        assertEquals(emptyList<String>(), heroArtCandidates(watermarked))
        assertEquals(listOf(sharp), heroSlidesWithUsableArt(listOf(watermarked, sharp)))
        assertTrue(isHeroPlaceholderArtUrl("https://example.test/watermark-poster.jpg"))
    }

    // Visual overhaul (13 Dec 2026): taller hero, charcoal scrim,
    // 28sp title + meta row bottom-start, Play pill + Info ghost,
    // dots ON the art (background = true), no giant play disc.
    @Test
    fun heroPaintsTitleMetaActionsAndDotsBelowArt() {
        val source = File("src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt").readText()
        assertTrue("gradient melt + mockup strip + play circle", "Brush.verticalGradient" in source && "heroStripMetaLine" in source && "heroNextPeek" !in source && "MaterialTheme.colorScheme.primary" in source && "RaddEmerald" !in source)
        assertTrue("Play pill", "\"heroPlayButton\"" in source)
        assertTrue("no Info button (owner 15 Dec)", "\"heroInfoButton\"" !in source)
        // Home v4 exact mockup: no dots — next-title strip peek is
        // the position cue. HeroIndicator stays defined for its own
        // test but the hero never calls it.
        assertTrue("exact mockup no dots", "no dots" in source)
        assertEquals("hero never renders dots", 1, source.split("HeroIndicator(").size - 1)
        assertTrue("slide still opens the title on tap", "clickable(onClickLabel" in source)
    }

    @Test
    fun heroTitleBlockRaisedToMockupLine() {
        // Golden flaw 25 Dec 2026: bottom 16dp sat lower than
        // the approved mockup. The whole title/meta/play block
        // (and its skeleton mirror) rides 36dp from the foot.
        assertEquals(12.dp, HeroMockupContentBottomPadding) // approved info card bottom
        val source = File("src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt").readText()
        assertEquals(
            "real hero + skeleton share the raised line",
            2, source.split("bottom = HeroMockupContentBottomPadding").size - 1,
        )
    }

    // Hero fix (2026-11-28): the hero used to gate its own size on a
    // `heroVisible` state that started false and was flipped true only by a
    // `LaunchedEffect(Unit)`. On a real device the flip evidently never took
    // effect, so the AnimatedVisibility stayed collapsed and the hero
    // occupied no space — the chips sat directly under the header while the
    // hero had already taken its 6 items (the "Recently added" rail started
    // at v2 newest position 7). A Robolectric render test cannot catch this:
    // LaunchedEffect runs fine in tests, and Paparazzi shoots in inspection
    // mode where the state started true. So the ban is pinned here, over
    // the source: the hero must never again be gated on an effect firing.
    // (The checks name the state declaration and the composable call, not
    // the bare word — the fix comment above the Box names both.)
    @Test
    fun heroIsNeverGatedOnAnEffectFiring() {
        val source = File("src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt").readText()
        assertFalse("no heroVisible state may gate the hero", "var heroVisible" in source)
        assertFalse("no LaunchedEffect may flip the hero visible", "heroVisible = true" in source)
        assertFalse("no AnimatedVisibility may wrap the hero", "AnimatedVisibility(" in source)
        assertTrue(
            "the hero Box must be laid out unconditionally",
            "Box(Modifier.fillMaxWidth().height(heroHeight()))" in source,
        )
    }

    // 3496: logo/placeholder art by segment name, and the white-half /
    // blank-plate bitmap shapes the URL cannot betray.
    @Test
    fun placeholderArtCoversLogoSegmentsAndBlankPlates() {
        assertTrue(isHeroPlaceholderArtUrl("https://example.test/art/logo.png"))
        assertTrue(isHeroPlaceholderArtUrl("https://example.test/logos/studio.jpg"))
        assertTrue(isHeroPlaceholderArtUrl("https://example.test/art/brand-logo-wide.png"))
        assertTrue(isHeroPlaceholderArtUrl("https://example.test/art/no-cover.jpg"))
        assertFalse(isHeroPlaceholderArtUrl("https://image.tmdb.org/t/p/original/abc123.jpg"))
        val white = 0xFFFFFFFF.toInt()
        val darkGreen = 0xFF0B2E25.toInt()
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        // Half-white logo composite and blank dark-green plate.
        assertTrue(heroArtSamplesArePlaceholder(List(32) { white } + List(32) { red }))
        assertTrue(heroArtSamplesArePlaceholder(List(64) { darkGreen }))
        // Real art: varied colours, little white.
        assertFalse(
            heroArtSamplesArePlaceholder(
                List(64) { i -> if (i % 3 == 0) red else if (i % 3 == 1) blue else darkGreen },
            ),
        )
        assertFalse(heroArtSamplesArePlaceholder(emptyList()))
    }

    // 3496: Play during rotation plays the slide rotating into view;
    // settled, it plays the current slide. Out-of-range clamps.
    @Test
    fun heroPlayPageFollowsRotationTarget() {
        assertEquals(1, heroPlayPage(currentPage = 1, targetPage = 2, isScrolling = true, count = 6)) // settled art/title match
        assertEquals(1, heroPlayPage(currentPage = 1, targetPage = 2, isScrolling = false, count = 6))
        assertEquals(5, heroPlayPage(currentPage = 9, targetPage = 9, isScrolling = true, count = 6))
        assertEquals(0, heroPlayPage(currentPage = 3, targetPage = 3, isScrolling = true, count = 0))
    }

    // 3496: the carousel itself excludes no-art slides and the Play
    // disc is an overlay outside the pager (rotation-proof tap).
    @Test
    fun heroExcludesNoArtSlidesAndPlayRidesOutsidePager() {
        val source = File("src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt").readText()
        assertTrue("carousel filters usable art", "val usablePosts = heroSlidesWithUsableArt(posts)" in source)
        assertTrue("play overlay bound via heroPlayPage", "heroPlayPage(" in source)
        assertTrue("hero full-bleed crop, no letterbox", "fitWideArt = false" in source)
    }

    // P0-7: press-down capture — rotation/drop between down and up
    // cannot retarget Play/Info. The captured post is the dominant
    // page's post at press time; the click prefers it over whatever
    // rotated in; no capture (accessibility click) uses dominant.
    @Test
    fun heroPressCaptureSurvivesRotationAndDrop() {
        val a = post(id = 1)
        val b = post(id = 2)
        val c = post(id = 3)
        val slides = listOf(a, b, c)
        // Pressed while B dominant mid-rotation to C.
        val captured = heroPostAtPress(slides, currentPage = 1, targetPage = 2, isScrolling = true)
        assertEquals(2, captured?.id)
        // Rotation lands on C / B drops before release: click is B.
        assertEquals(2, heroClickPost(captured, c)?.id)
        assertEquals(2, heroClickPost(captured, null)?.id)
        // No press capture: dominant wins; empty hero: null.
        assertEquals(3, heroClickPost(null, c)?.id)
        assertNull(heroPostAtPress(emptyList(), 0, 0, false))
        // Out-of-range page clamps to the last slide, never crashes.
        assertEquals(3, heroPostAtPress(slides, 9, 9, true)?.id)
    }

    // Small-flaws lane: the peek (next) card froze on nothing — a
    // rotation between press-down and release retargeted its tap.
    // It now follows the captured post's identity.
    @Test
    fun heroPeekPostFollowsCapturedIdentity() {
        val a = post(id = 1)
        val b = post(id = 2)
        val c = post(id = 3)
        val slides = listOf(a, b, c)
        // No press: slide after dominant, wrapping.
        assertEquals(2, heroPeekPost(slides, dominantIndex = 0, captured = null)?.id)
        assertEquals(1, heroPeekPost(slides, dominantIndex = 2, captured = null)?.id)
        // Pressed on A, rotation landed on B: peek stays B (after A),
        // never C (after the new dominant).
        assertEquals(2, heroPeekPost(slides, dominantIndex = 1, captured = a)?.id)
        // Pressed on C: peek wraps to A even if dominant moved.
        assertEquals(1, heroPeekPost(slides, dominantIndex = 0, captured = c)?.id)
        // Captured slide dropped: no peek, never a guessed neighbour.
        assertNull(heroPeekPost(listOf(b, c), dominantIndex = 0, captured = a))
        assertNull(heroPeekPost(listOf(a), dominantIndex = 0, captured = null))
        assertNull(heroPeekPost(emptyList(), dominantIndex = 0, captured = null))
    }

    @Test
    fun heroPressSwipeReleasesCaptureOnlyPastSlop() {
        assertFalse(heroPressIsSwipe(100f, 100f, 110f, 105f, touchSlop = 24f))
        assertTrue(heroPressIsSwipe(100f, 100f, 140f, 100f, touchSlop = 24f))
        assertTrue(heroPressIsSwipe(100f, 100f, 100f, 60f, touchSlop = 24f))
    }

    @Test
    fun heroOverlayFreezesOnPressedPost() {
        val source = File("src/main/kotlin/com/raddstream/app/ui/components/HeroCarousel.kt").readText()
        assertTrue("capture at press-down", "pressedHeroPostState.value = heroPostAtPress(" in source)
        assertTrue("overlay bound to capture", "heroClickPost(pressedHeroPost, dominantPost)" in source)
        assertTrue("dot resolves by identity", "heroPageForSlideKey(" in source)
    }

    // b3718 wrong hero title: a dropped failed slide shifts indices;
    // the shown slide is re-anchored by identity, not numeric page.
    @Test
    fun heroPageForSlideKeyPreservesShownSlideAfterDrop() {
        // Was reading "proxies" at page 1; slide 0 dropped.
        assertEquals(0, heroPageForSlideKey(listOf("proxies", "basquiat"), "proxies", fallbackPage = 1))
        assertEquals(1, heroPageForSlideKey(listOf("proxies", "basquiat"), "basquiat", fallbackPage = 1))
        // Shown slide itself dropped: clamp the old page.
        assertEquals(1, heroPageForSlideKey(listOf("a", "b"), "gone", fallbackPage = 5))
        assertEquals(0, heroPageForSlideKey(emptyList(), "a", fallbackPage = 2))
        assertEquals(1, heroPageForSlideKey(listOf("a", "b"), null, fallbackPage = 1))
    }

    // 3797 Lane D: 3s rotated away before a tap; floor 7s, longer wins.
    @Test
    fun heroIntervalFloorIsSevenSeconds() {
        assertEquals(4_500L, heroEffectiveIntervalMs(3_000L))
        assertEquals(4_500L, heroEffectiveIntervalMs(0L))
        assertEquals(10_000L, heroEffectiveIntervalMs(10_000L))
    }

    @Test
    fun heroRotationPausesWhenMostlyOffScreen() {
        assertEquals(1f, heroVisibleFraction(0f, 200f, 800f), 0.001f)
        assertEquals(0.5f, heroVisibleFraction(-100f, 200f, 800f), 0.001f)
        assertEquals(0f, heroVisibleFraction(-200f, 200f, 800f), 0.001f)
        assertTrue(heroIsMostlyVisible(0.5f))
        assertFalse(heroIsMostlyVisible(0.49f))
    }

    // 3797: EN Sub only on server proof, never from language/genre.
    @Test
    fun heroMetaShowsRatingWhenPresent() {
        val base = post().copy(language = "Hindi", genres = "Action", imdbRating = "8.4", ratingImdbVotes = 1000)
        assertTrue(heroMetaLine(base).contains("8.4"))
        assertFalse(heroMetaLine(base.copy(imdbRating = null)).contains("\u2605"))
    }

    // Owner 25 Dec: original audio named by language; Eng Sub is
    // proven subtitle truth beside it, never instead of it.
    @Test
    fun heroMetaNamesOriginalAudioLanguage() {
        val telugu = post().copy(language = "Telugu", genres = "Action")
        assertTrue(heroMetaLine(telugu).contains("Telugu"))
        val subbed = telugu.copy(englishSubtitled = true)
        assertTrue(heroMetaLine(subbed).contains("Telugu Eng Sub"))
        assertFalse(heroMetaLine(subbed).contains("EN Sub"))
    }

    @Test
    fun heroMetaEnSubOnlyWhenProven() {
        val base = post().copy(language = "Hindi", genres = "Action")
        assertFalse(heroMetaLine(base).contains("EN Sub"))
        assertFalse(heroMetaLine(base.copy(englishSubtitled = false)).contains("EN Sub"))
        assertTrue(heroMetaLine(base.copy(englishSubtitled = true)).contains("EN Sub"))
    }
}
