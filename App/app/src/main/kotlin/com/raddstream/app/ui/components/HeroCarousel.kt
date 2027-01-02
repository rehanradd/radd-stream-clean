package com.raddstream.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.isUsableArtUrl
import com.raddstream.app.ui.theme.HeroWaterPalette
import com.raddstream.app.ui.theme.RaddHeroPlaceholderHigh
import com.raddstream.app.ui.theme.RaddGlassHairline
import com.raddstream.app.ui.theme.RaddHeroPlaceholderLow
import com.raddstream.app.ui.theme.RaddMockupMuted
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddStreamMark
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.sampleHeroWaterPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Approved mockup hero title/meta/play block distance from the
 *  hero foot. 16dp sat lower than the mockup (golden flaw,
 *  25 Dec 2026); 66dp raises the whole block to the mockup line
 * (APK4757 Limrun: 36dp still sat ~30dp low),
 *  clear of the bottom melt. Skeleton mirrors the same value. */
internal val HeroMockupContentBottomPadding: Dp = 12.dp // token-exempt: approved mockup hero geometry

/**
 * The banner rail on Home: [heroHeight] tall, a full-bleed banner
 * edge-to-edge (P1-5, Nov 2026 — the inset card is gone), one work at a
 * time, advancing on its own. The ambient glow still tints the canvas the
 * banner blends into at the bottom.
 *
 * Layout of one slide, back to front:
 *  - the ambient glow ([HeroAmbientGlow]): two low-alpha radial blooms tinted from the
 *    theme, drifting to a new hue as the active page changes — light spilling into the
 *    canvas around the banner, which is what gives it depth instead of a pasted-on
 *    rectangle;
 *  - the widest artwork the row carries, cropped to fill — and nothing else.
 *    The hero is CLEAN (user direction, 21:51 PKT 27 Nov 2026): no title
 *    text, no meta line, no Watch Now / My List buttons, no scrim, no
 *    pause control. The poster attracts, not text covering the screen —
 *    everybody already knows tapping a poster opens it, so the whole
 *    slide is the tap target (it opens the title's details page). The
 *    title, rating, year, genres and languages survive only in the
 *    slide's spoken sentence ([heroTitle] + the a11y line), so TalkBack
 *    still names the work.
 *  - page dots, which double as the manual affordance — tapping a dot jumps to that slide.
 *    They ride ON the art, top-end in a contrast pill (P1-5): they used to sit
 *    below the card, centred and bare — and before that the bottom strip, where their 48dp
 *    hit boxes (declared after the pager, so on top in z-order) covered the Watch Now
 *    button's centre on a 6-dot hero — a centred tap hit a dot, which just re-selected
 *    the slide, so Watch Now looked dead while the banner tap (above the strip) worked.
 *    The top end is free art now that nothing else sits on it, so on-art dots can cover
 *    no control — the band math is gone with them. The dots are the hero's only
 *    visible chrome: a simple animated indicator (the active dot stretches
 *    into a bar), which is all the carousel needs.
 *
 * WHAT THE HERO PAINTS (App/AGENTS.md §5): `GET /api/v1/posts` projects a
 * `backdrop_urls` column alongside `poster_url` (`Fast_Fetch/viewer.py` `_art_pair()`),
 * and that is the wide TMDB artwork this banner is built for — so the default image is the
 * first backdrop, and the poster is only the fallback for a row that has no backdrop, or a
 * server whose list projection predates the column. The hero never invents a URL from
 * `tmdb_id`: a TMDB image path is not derivable from the id, and guessing one would be a
 * 404 on every tile. [backdropFor] is the seam if that policy ever changes.
 *
 * Auto-advance is motion, so it respects the same system switch as the skeletons
 * ([rememberReduceMotion]): with animations off the banner still paginates by hand, it just
 * never moves on its own, and the glow cuts instead of cross-fading. A drag also gets the
 * pager back immediately — the loop waits for `isScrollInProgress` to clear before it takes
 * the page away again.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HeroCarousel(
    posts: List<Post>,
    onPostClick: (Post) -> Unit,
    /**
     * Launch fix (13 Dec 2026): direct Play on the big card. The slide
     * tap still opens Detail; this icon-only disc (bottom-end, opposite
     * the top-end dots so the two never overlap) starts the title at
     * once through the same autoplay door the rail tiles use. Null
     * keeps the clean art-only hero for previews/tests that do not
     * wire playback.
     */
    onPlayClick: ((Post) -> Unit)? = null,
    modifier: Modifier = Modifier,
    backdropFor: (Post) -> String? = { it.heroArtUrl },
    /** M5 (home review, Nov 2026): the hero is manual-swipe unless the
     *  operator opts into rotation — a rotating banner yanked the slide
     *  away under the viewer's finger and pushed the first content row out
     *  of reach. False pauses the auto-advance; the interval is in ms. */
    autoplay: Boolean = true,
    /** Home-level touch/scroll pause: any finger on the feed (not
     *  just on the hero) holds rotation, and release restarts the
     *  full interval instead of advancing on a stale clock. */
    autoplayPaused: Boolean = false,
    intervalMs: Long = AUTO_ADVANCE_MS,
    /**
     * Round 6 (motion): the shared-element scopes, passed down from the
     * NavHost's SharedTransitionLayout by the infra branch. Both null by
     * default — dormant until infra wires them.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onWaterPaletteChange: ((HeroWaterPalette) -> Unit)? = null,
) {
    // 3496: exclude no-art / placeholder / logo-only slides here too,
    // not only in Home's selection - any caller (a re-dealt section, a
    // preview, a future rail) must never rotate a blank dark-green
    // logo slide between sharp banners. Bundled-seed-only slides still
    // survive when nothing remote exists (heroSlidesWithUsableArt).
    val usablePosts = heroSlidesWithUsableArt(posts)
    if (usablePosts.isEmpty()) return
    // 3487 (Blue Box): a slide whose every art candidate definitively
    // failed is dropped for this Home visit instead of sitting as a
    // blank dark placeholder while the other slides are sharp. The set
    // is unkeyed on purpose: a re-dealt hero must not resurrect a slide
    // already proven blank on this visit. The last surviving slide is
    // never dropped: if every candidate fails (a network outage, not
    // bad art) one titled placeholder + Play beats the hero vanishing
    // for the whole visit.
    // Context: a failed slide is dropped for THIS deal only. A refresh /
    // re-deal (new id list) retries art that failed in an outage instead
    // of stranding the hero on one slide for the whole visit.
    // Identity, not row id: v2 rows share id 0 / negative sentinels,
    // so id-keyed failure/pager state dropped or bound the wrong
    // slide. The work key (ref, else title+year) is the identity.
    val usableIds = usablePosts.map { heroSlideKey(it) }
    var failedSlideIds by remember(usableIds) { mutableStateOf<Set<String>>(emptySet()) }
    // b3729 silent poster retry: a slide dropped for failed art is
    // re-admitted quietly after a pause (bounded cycles) — a transient
    // network blip must not strand the hero short for the whole visit,
    // and no reload icon ever paints (owner order). The re-admitted
    // slide recomposes fresh, so its art fetch retries from scratch.
    var artReadmitCycles by remember(usableIds) { mutableStateOf(0) }
    LaunchedEffect(failedSlideIds, artReadmitCycles) {
        if (!heroShouldReadmitFailed(failedSlideIds.size, artReadmitCycles)) return@LaunchedEffect
        delay(HERO_ART_READMIT_DELAY_MS)
        artReadmitCycles += 1
        failedSlideIds = emptySet()
    }
    val slides = usablePosts.filterNot { heroSlideKey(it) in failedSlideIds }
    if (slides.isEmpty()) return
    val reduceMotion = rememberReduceMotion()
    // Hero fix (2026-11-28): the hero used to gate its own size on a
    // `heroVisible` state that started false and was flipped true only by a
    // `LaunchedEffect(Unit)`. On a real device the flip evidently never took
    // effect, so the AnimatedVisibility stayed collapsed and the hero
    // occupied no space — the chips sat directly under the header while the
    // hero had already taken its 6 items (the "Recently added" rail started
    // at v2 newest position 7). A hero must occupy its space from the first
    // frame; never gate it on an effect firing. The fade+slide entrance is
    // gone with the gate — the slide still fades in via its own content.
    // Page bound to identity: a re-dealt list gets a fresh pager at
    // page 0 in the SAME frame — the old remembered pager painted
    // the new list at the old page for a frame (art/title mismatch)
    // until an effect scrolled it home.
    val pagerState = androidx.compose.runtime.key(usableIds) {
        rememberPagerState(pageCount = { heroPagerPageCount(slides.size) })
    }
    // Video-audit #1 (Nov 2026): the hero list can shrink under a restored
    // pager — return from Live TV with a refreshed, shorter catalog — and
    // leave currentPage past the last page. A stale page means the pager
    // reads a slide that no longer exists when the auto-advance tick fires,
    // so clamp back to the last valid page the moment the list changes.
    // b3718 wrong-title: dropping a failed slide shifts every later
    // slide one index left, but the pager keeps its numeric page — so
    // the viewer who was reading slide N suddenly faced slide N+1 and
    // Play opened that title. Track the shown slide by identity and
    // re-anchor the pager to its new index whenever the slide set
    // changes; only a dropped shown slide falls back to the clamp.
    val slideKeys = slides.map { heroSlideKey(it) }
    val waterSurface = MaterialTheme.colorScheme.background
    val waterFallbackAccent = MaterialTheme.colorScheme.primary
    val waterPaletteBySlide = remember(usableIds) { mutableStateMapOf<String, HeroWaterPalette>() }
    var shownSlideKey by remember(usableIds) { mutableStateOf<String?>(null) }
    var anchoredKeys by remember(usableIds) { mutableStateOf<List<String>?>(null) }
    // Re-anchor BEFORE recording the shown key for a new slide set:
    // after a drop the numeric settled page names the next slide, and
    // recording it first would overwrite the identity being preserved.
    LaunchedEffect(slideKeys) {
        val target = heroPageForSlideKey(slideKeys, shownSlideKey, pagerState.currentPage)
        if (target != pagerState.currentPage && pagerState.currentPage < slides.size && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(target)
        }
        anchoredKeys = slideKeys
    }
    LaunchedEffect(pagerState.settledPage, slideKeys, anchoredKeys) {
        if (slideKeys == anchoredKeys) {
            slideKeys.getOrNull(pagerState.settledPage)?.let { shownSlideKey = it }
        }
    }
    // MovieBox motion (24 Dec 2026): the pager carries one duplicate of
    // the first slide after the last, so auto-advance and a manual swipe
    // past the end keep travelling FORWARD onto slide 1 instead of
    // rewinding backwards through every slide. Once that duplicate
    // settles, snap (no animation) to the real page 0 — same art, same
    // title, invisible. Dots/overlay map the duplicate to slide 0.
    LaunchedEffect(pagerState.settledPage, slides.size) {
        if (slides.size > 1 && pagerState.settledPage == slides.size) {
            pagerState.scrollToPage(0)
        }
    }
    val scrollScope = rememberCoroutineScope()
    // Samsung RTL (v1.1.2, Issue 3): the banner rotated every 5 s and a
    // manual swipe or dot tap did not restart the clock, so the slide a
    // viewer had just chosen could be yanked away a beat later. The
    // advance loop below reads this timestamp per tick: any page change
    // (auto or manual), any drag, and any dot tap restarts the full
    // interval, so a viewer always gets the whole interval on the slide
    // they are looking at.
    var lastChangeMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    // 2027 Home fix: a press-and-hold pauses the advance too — a drag
    // already holds it (isScrollInProgress), but a finger resting on the
    // hero without moving is not a scroll, so the slide could still be
    // yanked away under a held touch. The observer on the hero Box only
    // watches (it never consumes), so the pager still gets every drag.
    var isPressed by remember { mutableStateOf(false) }
    // 3797 Lane D: rotation pauses while the hero is mostly scrolled
    // off-screen — returning to Home must not land mid-rotation on a
    // title the viewer never saw settle. Measured on the hero Box.
    var heroOnScreenFraction by remember { mutableStateOf(1f) }
    val effectiveIntervalMs = heroEffectiveIntervalMs(intervalMs)
    // P0-7 (b3718 regression): the overlay Play/Info pills live OUTSIDE
    // the pager, so a rotation already in flight (auto-advance tick
    // that passed its isPressed check before touch-down, a dot-tap
    // animation, fling momentum) or a failed slide dropping mid-press
    // recomposed the pills onto the NEXT post between press-down and
    // release — the click then opened a title the viewer never pressed
    // on. Capture the shown post at press-down (observer below) and
    // freeze the overlay on it until release; the click consumes the
    // capture. The observer is on the parent Box in the Main pass, so
    // it sees the up event AFTER the pill's clickable has fired —
    // clearing the capture there can never beat the click. An
    // accessibility click has no press, so no capture, and acts on
    // the currently shown post.
    // Stable holder + updated-state reads: the pointer observer below
    // is keyed Unit (restarting it mid-press would lose the up event),
    // so it must never close over a pager/slide set a re-deal replaced.
    val pressedHeroPostState = remember { mutableStateOf<Post?>(null) }
    var pressedHeroPost by pressedHeroPostState
    val latestSlides by rememberUpdatedState(slides)
    val latestPagerState by rememberUpdatedState(pagerState)
    // A release restarts the full interval, like a drag or a dot tap:
    // without it the tick after the release would advance at once on the
    // stale clock, and the viewer would get no dwell on the slide they
    // were holding.
    LaunchedEffect(isPressed) {
        if (!isPressed) lastChangeMs = SystemClock.uptimeMillis()
    }
    LaunchedEffect(autoplayPaused) {
        if (!autoplayPaused) lastChangeMs = SystemClock.uptimeMillis()
    }
    // A drag that snaps back to the same page changes no page, so the
    // page effect below would not see it — the scroll flag is the record
    // that the viewer is handling the banner right now.
    LaunchedEffect(pagerState.isScrollInProgress) {
        if (pagerState.isScrollInProgress) lastChangeMs = SystemClock.uptimeMillis()
    }
    LaunchedEffect(pagerState.currentPage) {
        lastChangeMs = SystemClock.uptimeMillis()
    }
    // Video-audit #8 (Nov 2026): the pager index must not outlive the list
    // it was paging. The hero list is re-dealt when the hero section
    // changes (a stale panel hero loses the slot to "Recently added", a
    // refresh re-picks the rails), and the remembered pager kept its page —
    // so the slide in view sat at the old list's position, not the new
    // list's item. That is the shape the video's Ranma slide takes: art
    // and text that do not belong to the same item. A new list identity
    // restarts the carousel at its first item, so the slide in view is
    // always the new list's own item; the clock restarts too, so the new
    // first slide gets its full interval. The key is the ids, not the list
    // instance: a recomposition that hands the same titles back does not
    // restart the carousel.
    // Frame-audit H3 (29 Nov 2026): the last slide art that actually
    // loaded — it stays behind the pager, so a rotation whose art is
    // still in flight shows the previous slide's picture, never a blank
    // gradient. Reset with the list: art from a re-dealt hero must not
    // linger under the new list's slides.
    // Keyed on the dealt list, not the surviving slides: dropping a
    // failed slide (3487) must not restart the carousel at page 0.
    val heroIds = usableIds
    LaunchedEffect(heroIds) {
        if (pagerState.currentPage != 0) pagerState.scrollToPage(0)
        lastChangeMs = SystemClock.uptimeMillis()
    }

    // Frame-audit H3: warm the next two slides' art on every page
    // change, so a rotation lands on painted art — the landing-time
    // prefetch alone goes stale when the hero list is re-dealt, and a
    // slide's art takes seconds to arrive.
    val prefetchContext = LocalContext.current
    LaunchedEffect(pagerState.currentPage, slides.size) {
        if (slides.size < 2) return@LaunchedEffect
        val next = (1..1).mapNotNull { offset -> // RAM: one hero ahead
            slides.getOrNull((pagerState.currentPage + offset) % slides.size)
        }
        if (next.isNotEmpty()) prefetchHeroArt(prefetchContext, next)
    }

    LaunchedEffect(slides.size, reduceMotion, autoplay, autoplayPaused, effectiveIntervalMs) {
        if (!autoplay || slides.size < 2 || reduceMotion) return@LaunchedEffect
        while (true) {
            // Tick, don't sleep the whole interval: a drag, or a manual
            // page change part-way through the wait must hold the advance,
            // and a single long delay could not notice any of them until it
            // had already fired. The tick is the only cost; the decision —
            // and its test — lives in [shouldAdvanceHero].
            delay(HERO_ADVANCE_TICK_MS)
            // 2027 Home fix: a held press pauses the advance, like a drag.
            // A touch anywhere on Home pauses too, and keeps resetting
            // the clock so release gets a full dwell.
            if (isPressed || autoplayPaused) {
                lastChangeMs = SystemClock.uptimeMillis()
                continue
            }
            if (!heroIsMostlyVisible(heroOnScreenFraction)) continue
            if (!shouldAdvanceHero(
                    nowMs = SystemClock.uptimeMillis(),
                    lastChangeMs = lastChangeMs,
                    intervalMs = effectiveIntervalMs,
                    isScrolling = pagerState.isScrollInProgress,
                )
            ) continue
            lastChangeMs = SystemClock.uptimeMillis()
            // Video-audit #1: re-check the page is still in range at this
            // instant — the list can shrink between the tick and the
            // advance (a refresh landing while the loop was waiting), and a
            // stale currentPage would advance from a slide that no longer
            // exists. Skip the tick instead of advancing.
            if (pagerState.currentPage > slides.size) continue
            pagerState.animateScrollToPage(
                heroNextPagerPage(pagerState.currentPage, slides.size),
                animationSpec = heroSlideSpec(),
            )
        }
    }

    // P1-5 (Nov 2026): full-bleed — the dots ride ON the art, top-end in
    // the contrast pill. The top end is free art: nothing else sits on it
    // (the hero is clean — no title, no buttons, no pause control), so
    // on-art dots can cover no control — the overlap that once ate Watch
    // Now taps is structural now, not a band calculation
    // ([heroIndicatorOverlapsActionRow] is gone with it).
    // Lane A: clip every hero layer to the hero box — parallax
    // scale/translation painted the next slide's edge outside the
    // pager bounds (peek). Hero is 100% width, nothing leaks.
    Column(modifier.fillMaxWidth().clipToBounds()) {
    // Hero fix (2026-11-28): the AnimatedVisibility gate that used to wrap
    // this Box is gone — it started invisible and was flipped only by a
    // LaunchedEffect that evidently never fired on a real device, so the
    // hero occupied no space. The Box below is the hero itself, always laid
    // out at full height from the first frame.
    Box(
        Modifier
            .fillMaxWidth()
            .height(heroHeight())
            .clipToBounds()
            .onGloballyPositioned { coords ->
                val top = coords.positionInWindow().y
                var root: androidx.compose.ui.layout.LayoutCoordinates = coords
                while (root.parentLayoutCoordinates != null) {
                    root = root.parentLayoutCoordinates ?: break
                }
                val winHeight = root.size.height.toFloat()
                heroOnScreenFraction = heroVisibleFraction(
                    topPx = top,
                    heightPx = coords.size.height.toFloat(),
                    windowHeightPx = if (winHeight > 0f) winHeight else (top + coords.size.height),
                )
            }
            // 2027 Home fix: the press-hold observer — it watches the
            // hero's pointer events and records whether a finger is down,
            // without consuming anything, so the pager's own drag handling
            // is untouched. See [isPressed] above.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var downX = 0f
                    var downY = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        val pressed = event.changes.any { it.pressed }
                        if (pressed && !isPressed && change != null) {
                            downX = change.position.x
                            downY = change.position.y
                            // Capture at press-down, from the LIVE pager
                            // page and the latest slide set — not the
                            // composition this observer was created in.
                            pressedHeroPostState.value = heroPostAtPress(
                                slides = latestSlides,
                                currentPage = latestPagerState.currentPage,
                                targetPage = latestPagerState.targetPage,
                                isScrolling = latestPagerState.isScrollInProgress,
                            )
                        } else if (pressed && change != null &&
                            heroPressIsSwipe(
                                downX, downY,
                                change.position.x, change.position.y,
                                viewConfiguration.touchSlop,
                            )
                        ) {
                            // It became a swipe, not a tap: unfreeze so
                            // the overlay follows the art being dragged.
                            pressedHeroPostState.value = null
                        }
                        if (!pressed) pressedHeroPostState.value = null
                        if (pressed != isPressed) isPressed = pressed
                    }
                }
            },
    ) {
        val dominantIndex = heroPlayPage(
            currentPage = pagerState.currentPage,
            targetPage = pagerState.targetPage,
            isScrolling = pagerState.isScrollInProgress,
            count = slides.size,
        )
        val dominantPost = slides.getOrNull(dominantIndex)
        val heroPost = heroClickPost(pressedHeroPost, dominantPost)
        val activeSlideKey = heroPost?.let { heroSlideKey(it) }
        val activeWaterPalette = (activeSlideKey?.let { waterPaletteBySlide[it] })
            ?: HeroWaterPalette(
                topPrimary = waterFallbackAccent,
                topSecondary = waterFallbackAccent.copy(alpha = 0.72f),
                deepBackdrop = waterSurface,
                ambientGlow = waterFallbackAccent,
            )
        LaunchedEffect(activeWaterPalette, onWaterPaletteChange) {
            onWaterPaletteChange?.invoke(activeWaterPalette)
        }
        val waterColorSpec = if (reduceMotion) snap<Color>() else tween<Color>(620, easing = FastOutSlowInEasing)
        val animWaterPrimary by animateColorAsState(activeWaterPalette.topPrimary, waterColorSpec, label = "heroWaterPrimary")
        val animWaterSecondary by animateColorAsState(activeWaterPalette.topSecondary, waterColorSpec, label = "heroWaterSecondary")
        val animWaterDeep by animateColorAsState(activeWaterPalette.deepBackdrop, waterColorSpec, label = "heroWaterDeep")

        HeroAmbientGlow(
            primary = animWaterPrimary,
            secondary = animWaterSecondary,
            modifier = Modifier.fillMaxSize(),
        )

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))

        HorizontalPager(
            state = pagerState,
            // Perf: 2 composed 5 hero slides; 1 matches art prefetch.
            beyondViewportPageCount = 1,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            pageSpacing = 0.dp,
            key = { page -> heroPagerKey(slideKeys, page) },
            modifier = Modifier.fillMaxSize().blockParentTabSwipe().align(Alignment.TopStart).clipToBounds(),
        ) { page ->
            val post = slides.getOrNull(heroSlideIndexForPage(page, slides.size)) ?: return@HorizontalPager
            val pageOffset = pagerState.getOffsetDistanceInPages(page)
            val isLoopDuplicate = slides.size > 1 && page == slides.size
            val slideIdentityKey = heroSlideKey(post)
            Box(
                Modifier.fillMaxSize().clipToBounds().then(
                    if (isLoopDuplicate) Modifier.clearAndSetSemantics { } else Modifier,
                ),
            ) {
            HeroSlide(
                modifier = Modifier.graphicsLayer {
                    if (!reduceMotion) {
                        val drift = heroParallaxFraction(pageOffset)
                        scaleX = HERO_PARALLAX_SCALE
                        scaleY = HERO_PARALLAX_SCALE
                        translationX = -drift * size.width
                    }
                },
                post = post,
                artCandidates = (listOfNotNull(backdropFor(post)) + heroArtCandidates(post))
                    .map { it.trim() }
                    .filter { isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it) }
                    .distinct(),
                onArtFailed = {
                    val bundledOnly = heroArtCandidates(post)
                        .all { isBundledHeroArtUrl(it) }
                    val key = heroSlideKey(post)
                    if (!bundledOnly &&
                        (failedSlideIds + key).size < usablePosts.size
                    ) {
                        failedSlideIds = failedSlideIds + key
                    }
                },
                onArtBitmap = { bitmap ->
                    if (bitmap != null && !isPlaceholderHeroArt(bitmap)) {
                        waterPaletteBySlide[slideIdentityKey] = sampleHeroWaterPalette(
                            bitmap = bitmap,
                            fallbackSurface = waterSurface,
                            fallbackAccent = waterFallbackAccent,
                        )
                    }
                },
                onClick = { onPostClick(heroClickPost(pressedHeroPost, post) ?: post) },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
            )
            }
        }

        val pageBackground = MaterialTheme.colorScheme.background
        // 2027 water-tinted atmospheric vignette: light adaptive wash at top so
        // header & tabs read cleanly over artwork without a heavy black block,
        // and silky horizon melt into the page canvas at the foot.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to animWaterDeep.copy(alpha = 0.32f),
                        0.14f to animWaterPrimary.copy(alpha = 0.12f),
                        0.28f to Color.Transparent,
                        0.50f to Color.Transparent,
                        0.72f to animWaterDeep.copy(alpha = 0.56f),
                        0.90f to pageBackground.copy(alpha = 0.90f),
                        1f to pageBackground,
                    ),
                ),
        )
        if (heroPost != null) {
            val heroName = heroTitle(heroPost)
            val nextPost = heroPeekPost(slides, dominantIndex, pressedHeroPost)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .widthIn(max = com.raddstream.app.ui.layout.ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 92.dp), // token-exempt: approved hero title above info card; width cap keeps tablet title off the full bleed
            ) {
                if (heroName.isNotBlank()) {
                    Text(
                        text = heroName,
                        color = Color.White,
                        fontSize = brandSp(26),
                        lineHeight = brandSp(30),
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = androidx.compose.ui.text.TextStyle(
                            shadow = RaddTokens.Elevation.TextShadow.HeroTitle,
                        ),
                        modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Open details for $heroName") { onPostClick(heroPost) },
                    )
                }
            }
            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(bottom = HeroMockupContentBottomPadding),
            ) {
                val cardWidth = minOf(maxWidth * 0.65f, com.raddstream.app.ui.layout.ResponsiveLayout.heroInfoCardMaxWidthDp().dp)
                if (nextPost != null && nextPost !== heroPost) {
                    val peekPalette = waterPaletteBySlide[heroSlideKey(nextPost)] ?: activeWaterPalette
                    HeroInfoCard(
                        post = nextPost,
                        title = heroTitle(nextPost),
                        onOpen = { onPostClick(nextPost) },
                        onPlay = null,
                        waterAccent = peekPalette.ambientGlow,
                        deepBackdrop = peekPalette.deepBackdrop,
                        modifier = Modifier
                            .offset(x = 12.dp + cardWidth + 34.dp) // token-exempt: peek gap
                            .width(cardWidth),
                    )
                }
                HeroInfoCard(
                    post = heroPost,
                    title = heroName,
                    showTitle = false,
                    onOpen = { onPostClick(heroPost) },
                    onPlay = { (onPlayClick ?: onPostClick)(heroPost) },
                    waterAccent = activeWaterPalette.ambientGlow,
                    deepBackdrop = animWaterDeep,
                    modifier = Modifier
                        .padding(start = 12.dp) // token-exempt: best-target margin
                        .width(cardWidth),
                )
            }
        }
    }
    }
}


/** Best-target hero info card: 64dp light glass, poster overlap. */
@Composable
private fun HeroInfoCard(
    post: Post,
    title: String,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
    waterAccent: Color = MaterialTheme.colorScheme.primary,
    deepBackdrop: Color = MaterialTheme.colorScheme.surface,
) {
    val preference = LocalCardAudioPreference.current
    // 2027 refined hero info card: year • language • honest rating.
    val rating = post.displayRatingOrNull
    val meta1 = listOfNotNull(
        post.yearLabel,
        TileAudioBadges.labelOrNull(post, preference),
        rating?.let { "★ $it" },
    ).joinToString(" · ")
    val activeEyebrow = post.genres
        ?.trim()
        ?.removePrefix("[")
        ?.removeSuffix("]")
        ?.split(",")
        ?.firstOrNull { it.isNotBlank() }
        ?.trim()
        ?.trim('"', '\'')
        ?.takeIf { it.isNotBlank() }
        ?: post.contentType
            ?.replace('_', ' ')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.replaceFirstChar { it.uppercase() }
    val cardShape = RoundedCornerShape(12.dp) // token-exempt: modern glass hero card radius
    Box(modifier = modifier.height(66.dp)) { // token-exempt: card 58 + poster overlap 8
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .heightIn(min = 58.dp) // token-exempt: info card, 6dp smaller; grows when title wraps
                .clip(cardShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            deepBackdrop.copy(alpha = 0.58f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                    ),
                )
                .border(
                    RaddTokens.Border.Hairline,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.16f),
                            waterAccent.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                    ),
                    cardShape,
                )
                .clickable(onClick = onOpen)
                .semantics {
                    contentDescription = listOf(title, meta1)
                        .filter { it.isNotBlank() }.joinToString(", ")
                    role = Role.Button
                }
                .padding(start = 48.dp, end = 6.dp), // token-exempt: poster 34 + inset 8 + gap 6
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (showTitle) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = brandSp(12),
                        lineHeight = brandSp(14),
                        fontWeight = FontWeight.Bold,
                        // Critical title wraps to two lines in the card.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meta1.isNotBlank()) {
                        Text(
                            text = meta1,
                            color = RaddMockupMuted,
                            fontSize = brandSp(9),
                            lineHeight = brandSp(11),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    if (meta1.isNotBlank()) {
                        Text(
                            text = meta1,
                            color = Color.White,
                            fontSize = brandSp(12),
                            lineHeight = brandSp(15),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!activeEyebrow.isNullOrBlank()) {
                        Text(
                            text = activeEyebrow,
                            color = RaddMockupMuted,
                            fontSize = brandSp(10),
                            lineHeight = brandSp(13),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (onPlay != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp) // token-exempt: play touch
                        .semantics {
                            contentDescription =
                                if (title.isBlank()) "Watch now" else "Watch $title now"
                            role = Role.Button
                        }
                        .testTag("heroPlayButton")
                        .clickable(onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp) // token-exempt: jade play circle
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                                    ),
                                ),
                            )
                            .border(RaddTokens.Border.Hairline, RaddGlassHairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_player_play_filled),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp), // token-exempt: play glyph
                        )
                    }
                }
            }
        }
        // Specular top sheen hairline tinted with the slide's water accent.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, end = 12.dp, bottom = 57.dp) // token-exempt: shine inset
                .fillMaxWidth()
                .height(1.dp) // token-exempt: shine hairline
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.20f),
                            waterAccent.copy(alpha = 0.28f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        CatalogImage(
            url = post.posterUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 8.dp) // token-exempt: poster book sheet inset
                .width(34.dp) // token-exempt: info poster book sheet
                .height(48.dp) // token-exempt: info poster book sheet
                .clip(RoundedCornerShape(4.dp)) // token-exempt: info poster radius
                .clickable(onClick = onOpen),
            surface = ImageSurface.Thumb, // Team5: 34x48dp info poster
            fallbackLabel = null,
        )
    }
}

/**
 * The branded frame the hero paints while its artwork is still in flight
 * ([CatalogImage]'s loading slot): the [R.drawable.hero_fallback] vector —
 * dark surface, jade mark — full-bleed under the slide's own scrim, so the
 * wait reads as a designed brand surface, never a black void. No title text
 * here on purpose: the slide's headline already prints the title in big type
 * (displaySmall) through the whole load, and printing it on the frame too
 * duplicates it (M1, Appetize-proven). The no-URL branch is different — there
 * the headline is dropped, so the fallback card carries the title instead.
 */
@Composable
internal fun HeroFallbackFrame(modifier: Modifier = Modifier) {
    Image(
        imageVector = ImageVector.vectorResource(R.drawable.hero_fallback),
        contentDescription = null,
        contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter, // b3753 focal upper-third, head visible
        modifier = modifier.fillMaxSize().testTag("heroFallbackFrame"),
    )
}

/**
 * The hero's art URLs, in slide order: the widest artwork each row carries
 * (first backdrop, else poster), blanks dropped, duplicates dropped. Pure,
 * so the selection is testable without Coil.
 */
internal fun heroArtUrls(posts: List<Post>): List<String> =
    posts.mapNotNull { heroArtCandidates(it).firstOrNull() }.distinct()

/** Bundled seed art: in the APK, so it always decodes - but it is the
 *  first-open stand-in, never a headline slide when real art exists. */
internal fun isBundledHeroArtUrl(url: String): Boolean =
    url.trim().startsWith("file:///android_asset/bundled_posters/")

/**
 * 3487 (Blue Box blank hero): art that is not a picture of the title -
 * blank, unusable, a placeholder / no-poster stand-in, or a logo-only
 * file. Such a URL used to win the hero slot (it is a well-formed HTTP
 * URL) and paint the dark fallback frame on every rotation while the
 * other slides were sharp. Pure, so the exclusion is testable.
 */
internal fun isHeroPlaceholderArtUrl(url: String?): Boolean {
    val value = url?.trim()?.lowercase().orEmpty()
    if (value.isEmpty() || !isUsableArtUrl(value)) return true
    if (HERO_PLACEHOLDER_ART_MARKERS.any { it in value }) return true
    // 3496: a logo file by segment name (".../logo.png",
    // ".../logos/studio.jpg", ".../brand-logo-wide.png") whatever the
    // separators around it - the marker list alone missed those and
    // the white logo half headlined the hero.
    val path = value.substringBefore('?').substringBefore('#')
    return path.split('/').any { segment ->
        segment == "logos" || segment.startsWith("logo.") ||
            segment.startsWith("logo-") || segment.startsWith("logo_") ||
            segment.contains("-logo.") || segment.contains("_logo.")
    }
}

/** The hero slot's shape: 16:9 art crops to fill; anything meaningfully
 *  off that shape (a 2:3 poster, a wide logo/poster composite banner)
 *  fits whole over its own blurred fill instead of centre-cropping to
 *  a fragment (3496 badly-cropped banners). */
internal const val HERO_SLOT_ASPECT = 16f / 9f

/**
 * 3496: which slide the fixed Play overlay plays - the page the pager
 * is rotating TO while a scroll/animation is in flight, else the
 * settled page. Pure, so the rotation-tap rule is testable.
 */
/** b3718: index of [key] in the new slide set, else the clamped old page. Pure. */
internal fun heroPageForSlideKey(keys: List<String>, key: String?, fallbackPage: Int): Int {
    if (keys.isEmpty()) return 0
    val index = if (key == null) -1 else keys.indexOf(key)
    return if (index >= 0) index else fallbackPage.coerceIn(0, keys.size - 1)
}

internal fun heroPlayPage(
    currentPage: Int,
    targetPage: Int,
    isScrolling: Boolean,
    count: Int,
): Int {
    if (count <= 0) return 0
    // Batch3: title must match dominant art; target flips at scroll start
    // while art is still split previous/next, so bind settled page only.
    val page = currentPage
    // The duplicate loop page (page == count) is slide 0 again. Any
    // other out-of-range page is stale (the list shrank under a
    // restored pager): clamp to the last slide, never wrap modulo
    // onto an unrelated title.
    return if (page == count) 0 else page.coerceIn(0, count - 1)
}

/**
 * P0-7: the post a hero press belongs to — the dominant page's post at
 * press-down. Captured then, never re-read at click-up, so rotation,
 * a fling, or a failed-slide drop between down and up cannot retarget
 * Play/Info onto a title the viewer did not press on. Pure.
 */
internal fun heroPostAtPress(
    slides: List<Post>,
    currentPage: Int,
    targetPage: Int,
    isScrolling: Boolean,
): Post? = slides.getOrNull(
    heroPlayPage(currentPage, targetPage, isScrolling, slides.size),
)

/** P0-7: a captured press post wins over whatever rotated in since. Pure. */
internal fun heroClickPost(captured: Post?, dominant: Post?): Post? =
    captured ?: dominant

/**
 * Small-flaws lane: the peek (next) info card's post. Without a
 * press it is the slide after the dominant page, wrapping. While
 * a finger is down it is the slide after the CAPTURED post, found
 * by slide identity — rotation or a failed-slide drop between
 * press-down and release must not retarget the peek tap onto a
 * title the viewer did not press. A captured post no longer in
 * the slide set has no peek (null), never a guessed neighbour.
 * Pure.
 */
internal fun heroPeekPost(slides: List<Post>, dominantIndex: Int, captured: Post?): Post? {
    if (slides.size <= 1) return null
    if (captured == null) {
        return slides.getOrNull((dominantIndex + 1) % slides.size)
    }
    val capturedIndex = slides.indexOfFirst { heroSlideKey(it) == heroSlideKey(captured) }
    if (capturedIndex < 0) return null
    return slides.getOrNull((capturedIndex + 1) % slides.size)
}

/**
 * P0-7: a press that travelled past touch slop is a swipe — the frozen
 * overlay capture is released so title follows the dragged art. Pure.
 */
internal fun heroPressIsSwipe(
    downX: Float,
    downY: Float,
    x: Float,
    y: Float,
    touchSlop: Float,
): Boolean {
    val dx = x - downX
    val dy = y - downY
    return dx * dx + dy * dy > touchSlop * touchSlop
}

/**
 * 3496: placeholder art the URL cannot betray - a server placeholder
 * or logo plate served with HTTP 200 from a clean art handle. The
 * decoded bitmap is sampled on a grid; it is placeholder art when it
 * is near-uniform (a blank dark-green plate) or white-dominant (a
 * logo on a white field, incl. the half-white composite banner).
 * Pure over the samples, so the bound is testable without a bitmap.
 */
internal fun heroArtSamplesArePlaceholder(samples: List<Int>): Boolean {
    if (samples.isEmpty()) return false
    val white = samples.count { pixel ->
        AndroidColor.red(pixel) >= 242 &&
            AndroidColor.green(pixel) >= 242 &&
            AndroidColor.blue(pixel) >= 242
    }
    if (white * 100 / samples.size >= 40) return true
    // Near-uniform: quantize each channel to 4 bits so a flat plate
    // with compression noise still counts as one colour.
    val buckets = samples.groupingBy { pixel ->
        ((AndroidColor.red(pixel) shr 4) shl 8) or
            ((AndroidColor.green(pixel) shr 4) shl 4) or
            (AndroidColor.blue(pixel) shr 4)
    }.eachCount()
    val dominant = buckets.values.maxOrNull() ?: 0
    return dominant * 100 / samples.size >= 92
}

/** Bitmap wrapper for [heroArtSamplesArePlaceholder]; a hardware or
 *  recycled bitmap is never sampled (same guard as isWhiteLogoArt). */
internal fun isPlaceholderHeroArt(bitmap: Bitmap): Boolean {
    if (bitmap.width <= 0 || bitmap.height <= 0) return false
    if (bitmap.width < 32 || bitmap.height < 32) return true
    val sampled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        bitmap.config == Bitmap.Config.HARDWARE
    ) {
        runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            ?: return false
    } else bitmap
    return try {
        val samples = ArrayList<Int>(64)
        for (gy in 0 until 8) {
            for (gx in 0 until 8) {
                val x = ((gx + 0.5f) * sampled.width / 8f).toInt()
                    .coerceIn(0, sampled.width - 1)
                val y = ((gy + 0.5f) * sampled.height / 8f).toInt()
                    .coerceIn(0, sampled.height - 1)
                samples += sampled.getPixel(x, y)
            }
        }
        heroArtSamplesArePlaceholder(samples)
    } catch (_: Exception) {
        false
    } finally {
        // Lane E: the hardware-readback copy is full-size; free it
        // now instead of leaving native memory to GC finalisation.
        if (sampled !== bitmap) sampled.recycle()
    }
}

private val HERO_PLACEHOLDER_ART_MARKERS = listOf(
    "placeholder",
    "no-poster", "noposter", "no_poster",
    "no-image", "noimage", "no_image",
    "default-poster", "default_poster", "default-image", "default_image",
    "poster-default", "missing-poster", "blank-poster",
    "/logo.", "/logo/", "-logo.", "_logo.", "-logo-", "_logo_",
    "logo-only", "channel-logo", "site-logo", "brand-logo",
    "no-cover", "nocover", "no_cover", "default-cover", "cover-default",
    "coming-soon", "image-not-available", "not-available", "dummy-poster",
    "sample-poster", "poster-placeholder", "blank-image", "/blank.",
    // 3677: watermarked / missing-art stand-ins a scrape filed as the
    // poster — the candidate chain must skip to the work's own backdrop.
    "watermark", "water-mark", "water_mark",
    "poster-missing", "missing-poster", "image-missing", "missing-image",
    "no-thumbnail", "default-thumb", "thumbnail-default",
    "no-artwork", "artwork-missing", "sample-image",
)

/**
 * Every hero-worthy art URL a row carries, in paint order: backdrops
 * first (widest), then the poster, placeholder/logo-only/unusable URLs
 * dropped, duplicates dropped, bundled seed art last (it is the swap
 * of last resort, not the headline). A slide paints the first and
 * swaps down this list as each candidate definitively fails.
 */
internal fun heroArtCandidates(post: Post): List<String> =
    // 3539: hero only real backdrop. Poster fallback cropped/white/
    // blank-green; no backdrop = no hero slide (the slide's poster
    // fill still covers a backdrop that fails after selection, and a
    // watermarked/placeholder backdrop is filtered above, so it can
    // never headline as a blank/wrong hero — 3677).
    post.backdropList
        .map { it.trim() }
        .filter { isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it) }
        .distinct()
        .sortedBy { isBundledHeroArtUrl(it) }

/**
 * The slides Home may headline: only rows with real art - a row whose
 * art is missing, placeholder or logo-only never takes a hero slot
 * (3487, Blue Box). Bundled-seed-only rows are excluded whenever any
 * slide carries remote art; they survive only when nothing else does,
 * so the first-open seed hero still paints instead of vanishing.
 * Order is preserved, so the caller can backfill past its cap.
 */
internal fun heroSlidesWithUsableArt(posts: List<Post>): List<Post> {
    val withArt = posts.map { it to heroArtCandidates(it) }.filter { it.second.isNotEmpty() }
    val remote = withArt.filter { (_, candidates) -> candidates.any { !isBundledHeroArtUrl(it) } }
    // APK4740: season/language twins of one work share a workRef,
    // hence one heroSlideKey — duplicate pager keys crash. One
    // slide per identity, first (best-ranked) wins.
    return remote.ifEmpty { withArt }.map { it.first }
        .distinctBy { heroSlideKey(it) }
}

/**
 * The title the hero speaks: the same clean-title treatment Detail uses
 * ([UserWords.detailTitle] — server display title, then clean title, then
 * raw title, each stripped of the year/language/type/season suffixes), so
 * the hero and Detail can never disagree about a title's name. Pure, so
 * the shape is assertable without a pager. The clean hero (user direction,
 * 21:51 PKT 27 Nov 2026) paints no visible title — this feeds the slide's
 * spoken sentence only.
 */
internal fun heroTitle(post: Post): String =
    UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = WireText.listOf(post.language),
    )

/** Real genres only, canonical spelling — junk tokens ("Hindi Dub",
 *  "NETFLIX", "COMPLETED") are not metadata and never paint/speak. */
internal fun heroGenres(post: Post): List<String> =
    post.genreList.mapNotNull { raw ->
        when (raw.trim().lowercase().replace("-", " ").replace(Regex("\\s+"), " ")) {
            "action" -> "Action"; "adventure" -> "Adventure"; "animation" -> "Animation"
            "biography" -> "Biography"; "comedy" -> "Comedy"; "crime" -> "Crime"
            "documentary" -> "Documentary"; "drama" -> "Drama"; "family" -> "Family"
            "fantasy" -> "Fantasy"; "history" -> "History"; "horror" -> "Horror"
            "music" -> "Music"; "musical" -> "Musical"; "mystery" -> "Mystery"
            "romance" -> "Romance"; "sci fi", "science fiction" -> "Sci-Fi"
            "thriller" -> "Thriller"; "war" -> "War"; "western" -> "Western"
            "sport", "sports" -> "Sports"; "k drama" -> "K-Drama"
            "short" -> "Short"; "kids", "children" -> "Kids"
            "cartoon" -> "Cartoon"; "educational" -> "Educational"
            else -> null
        }
    }.distinct()

/** Hero meta: only facts that exist — rating, plausible year, one real
 *  genre, Hindi when the row itself says Hindi. Missing/wrong/raw
 *  metadata is hidden, never guessed or junk. */
internal fun heroMetaLine(
    post: Post,
    runtimeMinutes: Int? = null,
    preference: CardAudioPreference = CardAudioPreference.DEFAULT,
): String {
    // Mockup meta: year · language · genre · duration — only proven
    // facts. Post carries no runtime, so duration paints only when a
    // caller actually knows it; never guessed, never junk tokens.
    // Owner badge truth (25 Dec): hero meta speaks the same
    // words as the card pill — dub, else original by name, else
    // Original; audio never None, Eng Sub beside audio only.
    val language = TileAudioBadges.labelOrNull(post, preference)
    val genre = heroGenres(post).firstOrNull()
    val duration = runtimeMinutes?.takeIf { it > 0 }?.let { mins ->
        if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
    }
    // 3791: EN Sub only on server proof (english_subtitled), never guessed.
    val enSub = if (post.englishSubtitled == true && language?.contains("Eng Sub") != true) "EN Sub" else null
    return listOfNotNull(post.displayRatingOrNull?.let { "\u2605 $it" }, post.yearLabel, language, enSub, genre, duration)
        .joinToString(" \u00b7 ")
}

/**
 * Home v4 exact mockup strip meta: year \u2022 language only — clean, no
 * rating and no genre clutter under the hero title. Pure.
 */
internal fun heroStripMetaLine(
    post: Post,
    preference: CardAudioPreference = CardAudioPreference.DEFAULT,
): String = listOfNotNull(
    post.yearLabel,
    TileAudioBadges.labelOrNull(post, preference),
).joinToString(" \u00b7 ")

/** The row itself says Hindi (language field or a dubbed title) — the
 *  same signal the Hindi Dubbed chip reads, never a genre guess. */
/** Desi industry/country/language proof on the row itself. Pure. */
internal fun heroIsDesi(post: Post): Boolean {
    val industry = post.industry?.lowercase().orEmpty()
    if (listOf("bollywood", "pakistani", "south indian", "punjabi", "tollywood",
            "kollywood", "mollywood", "sandalwood", "bhojpuri", "marathi",
            "bengali", "gujarati", "urdu", "hindi").any { it in industry }) return true
    val country = post.country?.trim()?.lowercase().orEmpty()
    if (country in setOf("india", "pakistan", "in", "pk")) return true
    return WireText.listOf(post.language).any {
        it.trim().lowercase() in setOf("urdu", "ur", "punjabi", "pa")
    }
}

internal fun heroIsHindi(post: Post): Boolean =
    // b3765 source truth: a title containing Hindi is a claim, not proof.
    WireText.listOf(post.language).any {
        it.trim().equals("Hindi", ignoreCase = true) ||
            it.trim().equals("hi", ignoreCase = true) ||
            it.trim().equals("hin", ignoreCase = true)
    }

/** Raw scrape tokens that must never paint as a hero title. A clean
 *  title still carrying one is raw metadata, not a name. */
private val HERO_RAW_TITLE_TOKENS = listOf(
    "480p", "720p", "1080p", "2160p", "web-dl", "webrip", "hdrip",
    "bluray", "x264", "x265", "hevc", "hdcam", "camrip", "esubs",
    "dual audio", "full movie", "download",
)

/** A slide may headline only with a real clean name: blank, the
 *  "Untitled" fallback, or a title that is still raw scrape metadata
 *  never headlines while a named slide exists. Pure. */
internal fun heroHasCleanTitle(post: Post): Boolean {
    val title = heroTitle(post).trim()
    if (title.isBlank() || title.equals("Untitled", ignoreCase = true)) return false
    val lower = title.lowercase()
    return HERO_RAW_TITLE_TOKENS.none { it in lower }
}

/**
 * b3729 hero truth: rank the dealt slides before the cap so the hero
 * leads with what a Pakistani viewer can actually play — Hindi first,
 * then proven copies (the row carries releases/sources), then rating,
 * then recency, then complete metadata. Slides with no clean title
 * drop while named slides exist (blank/raw hero); when nothing is
 * named the dealt order stands rather than an empty hero. Stable:
 * equal rows keep dealt order. Pure.
 */
internal fun heroRankedSlides(posts: List<Post>): List<Post> {
    val named = posts.filter { heroHasCleanTitle(it) }
    val pool = named.ifEmpty { posts }
    fun score(post: Post): Int {
        var s = 0
        if (heroIsHindi(post)) s += 1_000_000
        // 3856 Desi relevance: Desi-industry titles often carry
        // language=English (original), so Hindi alone missed them.
        if (heroIsDesi(post)) s += 500_000
        val copies = maxOf(post.releaseCount ?: 0, post.sourceCount ?: 0)
        if (copies > 0) s += 100_000 + copies.coerceAtMost(999) * 10
        post.displayRatingOrNull?.toDoubleOrNull()?.let {
            s += (it * 100).toInt()
        }
        if (post.yearLabel != null) s += 10
        if (heroGenres(post).isNotEmpty()) s += 5
        if (!post.posterUrl.isNullOrBlank()) s += 1
        return s
    }
    return pool.withIndex()
        .sortedWith(compareByDescending<IndexedValue<Post>> { score(it.value) }
            .thenBy { it.index })
        .map { it.value }
}

/** Silent art retry: a dropped (art-failed) slide is re-admitted after
 *  a pause, at most [HERO_ART_READMIT_CYCLES] times per dealt list —
 *  a transient outage heals without a reload icon or a tap, a truly
 *  dead slide stops cycling. Pure. */
internal const val HERO_ART_READMIT_CYCLES = 2
internal const val HERO_ART_READMIT_DELAY_MS = 20_000L
internal fun heroShouldReadmitFailed(failedCount: Int, cyclesUsed: Int): Boolean =
    failedCount > 0 && cyclesUsed < HERO_ART_READMIT_CYCLES

/**
 * Hero art prefetch (Nov 2026): when Home lands, warm the hero items' art so
 * first paint has art, not placeholders. Hero items only — the caller passes
 * the capped hero list (HERO_LIMIT = 6), never the whole rail. The work lives
 * in [prefetchPosterArt] now; this keeps the hero's contract (widest artwork
 * per slide, via [heroArtUrls]) and the call site untouched.
 */
/** First slide first, then following slides; poster fallbacks last so they never compete with hero art on first install. Pure. */
internal fun heroPrefetchOrder(posts: List<Post>): List<String> =
    (heroArtUrls(posts) + posts.mapNotNull { it.posterUrl }).distinct()

internal suspend fun prefetchHeroArt(context: Context, posts: List<Post>) {
    // Speed audit S-7 (Dec 2026): hero art warms at the hero's size
    // (1080x608), the size the slide itself requests — a rail-sized warm
    // would be a second, smaller copy, not a hit.
    // Perf (Scope A): fitWideArt=true is the slide's EFFECTIVE fit —
    // the slide anchors TopCenter, so CatalogImage decodes FIT under
    // a `…:fit` key even though its fitWideArt flag is false. Warming
    // `…:fill` stored the bitmap where the slide never looks.
    prefetchPosterArt(context, heroPrefetchOrder(posts), max = 12, surface = ImageSurface.Hero, fitWideArt = true)
}

/**
 * The banner's own placeholder while the first rail is still in flight. It keeps the real
 * hero's footprint ([heroHeight]) so the page does not jump when artwork lands, and the
 * shimmer + the dots stand in for the clean hero (user direction, 21:51 PKT 27 Nov
 * 2026: the hero carries no words and no buttons, so its skeleton carries no
 * bars for them).
 *
 * Samsung RTL (v1.1.2, Issue 3): the first load read as a blank grey box for ~10 s.
 * The skeleton was already here — but its shimmer band (0.16f) is near-invisible
 * over the surfaceVariant base, so on a phone it read as flat grey, not as
 * loading. The band runs stronger here ([HERO_SKELETON_SHIMMER_ALPHA]) and the
 * brand mark sits in the middle, so the wait reads as "featured titles are
 * loading" instead of an empty slot. The mark is decorative canvas, like the
 * fallback card's, and stays out of the accessibility tree with the bars.
 */
@Composable
fun HeroSkeleton(modifier: Modifier = Modifier) {
    // MovieBox benchmark: the skeleton mirrors the real hero —
    // full-bleed art footprint, display-title/meta/pill bars over
    // the bottom gradient zone, dots on the art at the top end.
    // No dots row below, so load -> loaded never shifts the feed.
    Box(
        modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Loading home"
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Box(Modifier.fillMaxWidth().height(heroHeight())) {
            ShimmerBox(Modifier.fillMaxSize(), highlightAlpha = HERO_SKELETON_SHIMMER_ALPHA)
            // Bars/dots must contrast the full-bleed shimmer behind
            // them: same base tone painted them invisible in the
            // homeLoading golden. onSurfaceVariant at bar alpha
            // reads in dark and light alike.
            val barBase = MaterialTheme.colorScheme.onSurfaceVariant
                .copy(alpha = HERO_SKELETON_BAR_ALPHA)
            // Home v4 skeleton mirrors badge + title + info strip, so
            // load -> loaded never shifts the feed and never paints a
            // bare black hero (APK4684 blank-hero flaw).
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 12.dp), // token-exempt: skeleton mirrors Home v4 hero
                verticalArrangement = Arrangement.spacedBy(3.dp), // token-exempt: skeleton mirrors Home v4 hero
            ) {
                // Skeleton mirrors the 82% info card footprint.
                ShimmerBox(
                    Modifier.fillMaxWidth(0.65f).height(58.dp) // token-exempt: skeleton info card
                        .padding(bottom = HeroMockupContentBottomPadding),
                    shape = RoundedCornerShape(12.dp), // token-exempt: skeleton info radius
                    highlightAlpha = HERO_SKELETON_SHIMMER_ALPHA,
                    baseColor = barBase,
                )
            }
        }
    }
}
/**
 * Two soft radial blooms behind the banner — the depth without a single
 * extra image. The banner is full-bleed now (P1-5), so the blooms show
 * through the scrim's bottom blend into the canvas, not around a card's
 * margins.
 *
 * 2027 Home fix: the glow is jade-only — the brand colour, low opacity,
 * behind the hero art. The old per-page accent cycle
 * (primary/secondary/tertiary) read as a colour show; the hero's job is
 * to frame the art, not to compete with it. Two radial blooms at
 * different positions and alphas keep the depth without the hue shift.
 * No animation remains, so reduced motion needs no special case here.
 */
@Composable
private fun HeroAmbientGlow(
    primary: Color = MaterialTheme.colorScheme.primary,
    secondary: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.drawBehind {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.28f), primary.copy(alpha = 0f)),
                    center = Offset(size.width * 0.26f, size.height * 0.22f),
                    radius = size.maxDimension * 0.74f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = 0.22f), secondary.copy(alpha = 0f)),
                    center = Offset(size.width * 0.82f, size.height * 0.60f),
                    radius = size.maxDimension * 0.62f,
                ),
            )
        },
    )
}

@Composable
private fun HeroSlide(
    post: Post,
    artCandidates: List<String>,
    onClick: () -> Unit,
    /** 3487: every candidate failed - the carousel drops this slide. */
    onArtFailed: (() -> Unit)? = null,
    onArtBitmap: ((Bitmap?) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /**
     * Round 6 (motion): the shared-element scopes — see [HeroCarousel].
     * Both null by default; dormant until infra wires them.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val title = heroTitle(post)
    // 3487: paint the first candidate that has not definitively failed;
    // a failure swaps to the next backdrop / the poster instead of
    // stranding the slide on the dark placeholder frame. When nothing
    // is left, tell the carousel once so it drops the slide. A slide
    // with no candidates at all (preview/test rows) keeps the branded
    // frame and is never dropped.
    var failedArtUrls by remember(heroSlideKey(post), artCandidates) { mutableStateOf<Set<String>>(emptySet()) }
    val backdropUrl = artCandidates.firstOrNull { it !in failedArtUrls }
    var posterFillBadState by remember(heroSlideKey(post), post.posterUrl) { mutableStateOf(false) }
    LaunchedEffect(backdropUrl, artCandidates, posterFillBadState) {
        if (backdropUrl == null && artCandidates.isNotEmpty() &&
            (post.posterUrl.isNullOrBlank() || posterFillBadState)
        ) onArtFailed?.invoke()
    }
    // The spoken line still names the languages and the rating — the
    // visible pills and meta line are gone (clean hero, user direction
    // 21:51 PKT 27 Nov 2026), but a screen reader is not a layout: the
    // title, rating, year, genres and languages all live in this one
    // sentence, read straight from the wire text, filtered by the same
    // known-language rule, no pill cap or length cut.
    val languages = remember(post.language) {
        WireText.listOf(post.language).map { it.trim() }.filter { isKnownLanguage(it) }
    }
    val genres = remember(post.genres) { heroGenres(post).take(2) }
    val rating = remember(post.imdbRating, post.ratingImdbVotes, post.ratingTmdbVotes) {
        post.displayRatingOrNull
    }
    // The slide's only words are this spoken sentence: there is no
    // visible title, meta line or button left to announce, so the
    // sentence names the work and the tap target in one line.
    val a11y = buildString {
        append(title.ifBlank { "Featured title" })
        rating?.let { append(", rating ").append(it) }
        post.yearLabel?.let { append(", ").append(it) }
        if (genres.isNotEmpty()) append(", ").append(genres.joinToString())
        if (languages.isNotEmpty()) append(", languages ").append(languages.joinToString())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pressPrefetch(post)
            .semantics { contentDescription = a11y }
            .clickable(onClickLabel = if (title.isBlank()) "Open details" else "Open details for $title", onClick = onClick),
    ) {
        // 1 — artwork, or the branded fallback when there is nothing to paint.
        // The clean hero (user direction, 21:51 PKT 27 Nov 2026) carries no
        // words at all: the art-less slide is the gradient + the mark only —
        // no title printed in the middle, no headline below, nothing for
        // the mark to collide with.
        // 3570: poster fills the slide from the first frame and stays
        // beneath the backdrop — a slow/failed backdrop never leaves a
        // blank green frame, and the slide is kept on poster alone.
        val posterFill = post.posterUrl?.trim()
            ?.takeIf { isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it) && it != backdropUrl }
        var posterFillBad = posterFillBadState
        if (posterFill != null && !posterFillBad) {
            CatalogImage(
                url = posterFill,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter, // b3753 focal upper-third, head visible
                surface = ImageSurface.Hero,
                fallbackLabel = null,
                fallbackTone = FallbackTone.Hero,
                slotAspect = HERO_SLOT_ASPECT,
                fitWideArt = false, // Gemini Home: full-bleed crop, no letterbox centre poster
                loadingDeadlineMs = 4_000,
                loadingContent = { HeroFallbackFrame() },
                errorContent = { HeroFallbackFrame() },
                onBitmap = { bitmap ->
                    if (bitmap != null && isPlaceholderHeroArt(bitmap)) {
                        posterFillBadState = true
                    } else if (bitmap != null && backdropUrl.isNullOrBlank()) {
                        onArtBitmap?.invoke(bitmap)
                    }
                },
                maxAutoRetries = 1,
                delayedRetryEnabled = false,
                onLoadFailed = { posterFillBadState = true },
            )
        }
        if (backdropUrl.isNullOrBlank()) {
            if (posterFill == null || posterFillBad) {
                // Shared hero placeholder art, same tile as poster/search.
                ImageFallbackCard(
                    label = null,
                    tone = FallbackTone.Hero,
                    large = true,
                    modifier = Modifier.fillMaxSize()
                        .then(sharedPosterModifier(post, sharedTransitionScope, animatedVisibilityScope)),
                )
            }
        } else {
            CatalogImage(
                url = backdropUrl,
                contentDescription = null, // the merged description above already tells it
                modifier = Modifier.fillMaxSize()
                    .then(sharedPosterModifier(post, sharedTransitionScope, animatedVisibilityScope)),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter, // b3753 focal upper-third, head visible
                // Speed audit S-7 (Dec 2026): the hero slide is a
                // full-width 16:9 backdrop — 1080x608, never a square.
                surface = ImageSurface.Hero,
                // Home review (Nov 2026, M1): no fallback label here. When this
                // image fails or is gated, a printed title in the middle of
                // the slide would be the only words on a hero that carries
                // none — the fallback is mark + gradient only, like the
                // art-less slide above.
                fallbackLabel = null,
                // B1 (home review, Nov 2026): a failed backdrop paints the
                // hero-tinted gradient, so the slide reads as a designed
                // brand surface instead of a black void.
                fallbackTone = FallbackTone.Hero,
                // Frame-audit H3: while the art is in flight the slide
                // shows the branded frame on FIRST paint only — once any
                // art has loaded, the slot is transparent and the previous
                // slide's picture (behind the pager) shows through until
                // this slide's art crossfades in. Never a blank gradient
                // on rotation.
                loadingContent = { if (posterFill == null || posterFillBad) HeroFallbackFrame() },
                errorContent = { if (posterFill == null || posterFillBad) HeroFallbackFrame() },
                // 3496: off-shape art (poster, logo/poster composite)
                // fits whole over its blurred fill; 16:9 backdrops
                // still crop to fill. Never a centre-crop fragment.
                slotAspect = HERO_SLOT_ASPECT,
                fitWideArt = false, // Gemini Home: full-bleed crop, no letterbox centre poster
                onBitmap = { bitmap ->
                    if (bitmap != null && !backdropUrl.isNullOrBlank()) {
                        // 3496: a 200-OK placeholder/logo plate swaps
                        // to the next candidate (or drops the slide)
                        // instead of headlining as a blank slide, and
                        // never becomes the art behind the pager.
                        if (isPlaceholderHeroArt(bitmap)) {
                            failedArtUrls = failedArtUrls + backdropUrl
                        } else {
                            onArtBitmap?.invoke(bitmap)
                        }
                    }
                },
                // 3487: a definitive failure (retries spent, deadline,
                // refused host, missing bundled asset) swaps this slide
                // to its next candidate instead of leaving the blank
                // placeholder up for the whole visit.
                // Fast advance: one retry then next candidate/drop,
                // no delayed retry of a swapped-away backdrop.
                maxAutoRetries = 1,
                delayedRetryEnabled = false,
                onLoadFailed = { backdropUrl?.let { failedArtUrls = failedArtUrls + it } },
                // Focal art: a stalled backdrop swaps/drops in 8 s,
                // not the 30 s tile deadline.
                loadingDeadlineMs = 4_000,
            )
        }
    }
}

/**
 * Page dots that are also buttons: the active one stretches into a short bar, so the state
 * reads at a glance, and each dot jumps the pager to its slide.
 *
 * The painted dot is 6dp tall (review redesign, Nov 2026: active 16×4dp pill,
 * inactive 4dp circles) and used to be the only thing a finger could aim at. Each one now
 * sits inside the [DOT_TOUCH_WIDTH] by [DOT_TOUCH_HEIGHT] box — 48dp square, the WCAG 2.2 AA
 * minimum in both directions (the 24dp width it used to have failed Robo's 48dp touch-target
 * floor). Audit #10 (Nov 2026): the 16×4dp dash and 4dp dots at 50% were nearly invisible
 * on black — the active dash is 24×6dp in the accent now, the inactive dots 6dp at 85% (H7).
 * P1-5 (Nov 2026): the row rides ON the art, top-end, in the contrast pill — it used to
 * ride below the card, centred and bare, where its hit boxes could cover no control but
 * the row read as generic chrome; on the art the pill stays, because the dots need
 * contrast over bright artwork. The painted dots shrank twice — Batch B (active 18dp → 12dp, 7dp → 5dp
 * tall) and the review redesign (16×4dp pill, 4dp circles) — because the old capsules
 * read oversized next to the badges; audit #10 grew them back to 24×6dp because the
 * small ones were unreadable. The hit boxes stay 48dp: the review asked for a
 * ~20dp-tall dots row, but the 48dp boxes are pinned by HeroIndicatorTest and by the
 * Robo touch-target floor, so the row's footprint stays 48dp and only the paint got
 * smaller. Each dot also says what it is in words and carries a `selected` state,
 * because the visual stretch was the only thing that used to show which slide is up.
 */
@Composable
internal fun HeroIndicator(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
    // H5: the slide titles — a dot announces "Slide N of 6, <title>".
    titles: List<String> = emptyList(),
    modifier: Modifier = Modifier,
    /**
     * P1-5 (Nov 2026): on the art the dots sit over bright artwork, so the
     * contrast pill stays — true keeps the pill (the on-art position);
     * false draws bare dots (the old below-card position, where there was
     * no artwork behind them).
     */
    background: Boolean = true,
) {
    if (count <= 1) return
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = rememberReduceMotion()
    val latestOnSelect by rememberUpdatedState(onSelect)
    Row(
        modifier = modifier
            // Overlapping 48dp boxes: a centre tap on one dot lands on
            // the next dot's left edge, so per-dot clickable stole the
            // neighbour (CI 51507758848: Banner 3 tap selected 3, not
            // 2). The row owns touch and dispatches to the nearest dot
            // centre; each dot keeps its semantics onClick for
            // accessibility. Painted geometry/span unchanged.
            .pointerInput(count) {
                detectTapGestures { offset ->
                    val stepPx = DOT_TOUCH_WIDTH.toPx() / 2f
                    val firstCentrePx = DOT_TOUCH_WIDTH.toPx() / 2f
                    val index = ((offset.x - firstCentrePx) / stepPx)
                        .let { kotlin.math.round(it).toInt() }
                        .coerceIn(0, count - 1)
                    latestOnSelect(index)
                }
            }
            .then(
                if (background) {
                    Modifier.drawBehind {
                        // Visual capsule is a compact 18dp-tall pill centered over the
                        // dot strip while every dot retains its full 48x48dp touch target.
                        val pillHeight = 18.dp.toPx().coerceAtMost(size.height) // token-exempt: dot-pill height, fixed component geometry
                        val insetX = 12.dp.toPx().coerceAtMost(size.width * 0.15f) // token-exempt: dot-pill inset, fixed component geometry
                        val pillWidth = (size.width - insetX * 2f).coerceAtLeast(pillHeight)
                        val top = (size.height - pillHeight) / 2f
                        val corner = CornerRadius(pillHeight / 2f, pillHeight / 2f)
                        drawRoundRect(
                            color = scheme.scrim.copy(alpha = 0.56f),
                            topLeft = Offset(insetX, top),
                            size = Size(pillWidth, pillHeight),
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            color = scheme.onSurface.copy(alpha = 0.14f),
                            topLeft = Offset(insetX, top),
                            size = Size(pillWidth, pillHeight),
                            cornerRadius = corner,
                            style = Stroke(width = RaddTokens.Border.Fine.toPx()),
                        )
                    }
                } else Modifier
            ),
        // Hit boxes stay 48dp but overlap by half, so the painted
        // dots sit close like MovieBox instead of a long black bar
        // stretching to the art edge (golden flaw, 24 Dec).
        horizontalArrangement = Arrangement.spacedBy((-24).dp), // token-exempt: dot overlap geometry
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val active = index == current
            // Audit #10: the dots were nearly invisible — a 16×4dp dash
            // and 4dp dots at 50% on black. The active dash stretches to
            // 24×6dp in the accent, and the inactive dots are 6dp at 85%
            // (H7: 70% still read as a smudge on black), so the row reads
            // as a control, not a smudge. The 48dp hit boxes are untouched
            // (HeroIndicatorTest pins them).
            val dotWidth by animateDpAsState(
                targetValue = if (active) 14.dp else 5.dp, // token-exempt: dot geometry, not spacing
                animationSpec = if (reduceMotion) snap() else RaddMotion.fastSpatial(),
                label = "heroDotWidth",
            )
            val dotColor by animateColorAsState(
                targetValue = if (active) MaterialTheme.colorScheme.primary else scheme.onSurface.copy(alpha = 0.85f),
                animationSpec = if (reduceMotion) snap() else RaddMotion.defaultEffects(),
                label = "heroDotColor",
            )
            Box(
                modifier = Modifier
                    .size(width = DOT_TOUCH_WIDTH, height = DOT_TOUCH_HEIGHT)
                    .semantics {
                        contentDescription = titles.getOrNull(index)?.let { title ->
                            "Slide ${index + 1} of $count, $title"
                        } ?: "Banner ${index + 1} of $count"
                        selected = active
                        role = Role.Button
                        onClick(label = "Show banner ${index + 1} of $count") {
                            latestOnSelect(index); true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = dotWidth, height = 5.dp) // token-exempt: dot geometry, not spacing
                        .clip(RaddTokens.Shape.Pill)
                        .background(dotColor),
                )
            }
        }
    }
}

/**
 * A language value the server actually knows. The catalog sends the literal words
 * "Unknown" and "N/A" for titles whose language was never recorded — a missing value,
 * not a language — so every place that draws a language name drops those (F2, Batch A),
 * instead of each site re-deciding what counts as unknown. The rule lives in
 * [WireText.isKnownLanguage]; this is only the hero's short name for it.
 */
internal fun isKnownLanguage(value: String): Boolean = WireText.isKnownLanguage(value)

/**
 * The auto-advance step, pure so the wrap-around is testable: the next page, or page 0
 * again after the last one. A degenerate count advances nowhere.
 */
internal fun nextHeroPage(currentPage: Int, pageCount: Int): Int =
    if (pageCount <= 0) 0 else (currentPage + 1) % pageCount

/** Pager pages: real slides plus one duplicate of slide 0 for the
 *  seamless forward loop (single/empty heroes get no duplicate). Pure. */
internal fun heroPagerPageCount(slideCount: Int): Int =
    if (slideCount > 1) slideCount + 1 else slideCount.coerceAtLeast(0)

/** Slide index a pager page shows; the duplicate page maps to 0 and
 *  a stale out-of-range page clamps to the last slide. Pure. */
internal fun heroSlideIndexForPage(page: Int, slideCount: Int): Int = when {
    slideCount <= 0 -> 0
    page == slideCount -> 0
    else -> page.coerceIn(0, slideCount - 1)
}

/** Auto-advance target in pager pages: always one page FORWARD, onto
 *  the duplicate first slide after the last real slide. Pure. */
internal fun heroNextPagerPage(currentPage: Int, slideCount: Int): Int =
    if (slideCount < 2) 0 else (currentPage + 1).coerceIn(0, slideCount)

/** Pager composition key; the duplicate page needs its own identity so
 *  it never shares slide 0's art state. Pure. */
internal fun heroPagerKey(slideKeys: List<String>, page: Int): String =
    if (slideKeys.isNotEmpty() && page == slideKeys.size) slideKeys[0] + "-loop"
    else slideKeys.getOrNull(page) ?: "hero-$page"

/** Parallax drift as a fraction of page width, clamped to one page of
 *  travel so a fling never drags the art off its slide. Pure. */
internal fun heroParallaxFraction(pageOffset: Float): Float =
    pageOffset.coerceIn(-1f, 1f) * HERO_PARALLAX_FRACTION

internal const val HERO_PARALLAX_FRACTION = 0.05f
internal const val HERO_PARALLAX_SCALE = 1.08f

/** MovieBox slide travel: one smooth ~420ms decelerate, no spring
 *  overshoot bouncing the poster past its settle point. */
internal const val HERO_SLIDE_MS = 420

/** Hero title swap: exit fully before enter starts (no ghost overlap). */
internal const val HERO_TITLE_EXIT_MS = 90
internal const val HERO_TITLE_ENTER_MS = 160
internal fun heroSlideSpec() =
    tween<Float>(HERO_SLIDE_MS, easing = RaddMotion.EmphasizedDecelerate)

/**
 * Video-audit #1 (Nov 2026): the page a restored pager holds when the hero
 * list shrinks — clamp it to the last valid page, so the pager never reads
 * a slide that no longer exists. A degenerate count clamps to 0, and a
 * negative page (never expected, never trusted) clamps up to 0.
 */
internal fun clampHeroPage(currentPage: Int, pageCount: Int): Int =
    if (pageCount <= 0) 0 else currentPage.coerceIn(0, pageCount - 1)

/**
 * 3797 Lane D (Limrun 3797): 3 s rotated Ramparts away before the
 * tester could tap — reading glass title + meta + deciding takes
 * longer. Floor is 4.5 s whatever the panel publishes; a longer panel
 * value still wins. Pure.
 */
internal const val HERO_MIN_INTERVAL_MS = 4_500L
internal fun heroEffectiveIntervalMs(intervalMs: Long): Long =
    maxOf(intervalMs, HERO_MIN_INTERVAL_MS)

/** Fraction of the hero inside the window, 0..1. Pure. */
internal fun heroVisibleFraction(topPx: Float, heightPx: Float, windowHeightPx: Float): Float {
    if (heightPx <= 0f || windowHeightPx <= 0f) return 0f
    val visibleTop = maxOf(topPx, 0f)
    val visibleBottom = minOf(topPx + heightPx, windowHeightPx)
    return ((visibleBottom - visibleTop) / heightPx).coerceIn(0f, 1f)
}

/** Rotation only while at least half the hero is on screen. Pure. */
internal fun heroIsMostlyVisible(fraction: Float): Boolean = fraction >= 0.5f

/**
 * Whether the auto-advance loop may take the next slide, pure so the timing
 * is testable without a pager. A drag in progress holds the tick, and a
 * full [intervalMs] must have passed since the last page change or user
 * interaction ([lastChangeMs]): a manual swipe or dot tap restarts the clock,
 * so the slide just chosen is never yanked away a beat later (Samsung RTL
 * v1.1.2, Issue 3). A non-positive interval never advances on its own.
 */
internal fun shouldAdvanceHero(
    nowMs: Long,
    lastChangeMs: Long,
    intervalMs: Long,
    isScrolling: Boolean,
): Boolean {
    if (isScrolling) return false
    if (intervalMs <= 0L) return false
    return nowMs - lastChangeMs >= intervalMs
}

private const val DOT_TOUCH_HEIGHT_DP = 48f // b3753 span 59dp; swipe is primary

/**
 * MM UI/UX top-10 #8 (Dec 2026): 3 s per slide, auto-rotating, pausing on
 * hover / hidden / reduced-motion and preloading only the active + next
 * slide. The old 8 s (Samsung RTL v1.1.2, Issue 3 — 5 s yanked the slide
 * away while the viewer was still reading it) is superseded by the
 * reference site's 3 s; the operator can still retune it from the panel
 * (`hero_interval_s`); this is only the default when no theme has been
 * published. HomeScreen, PanelTheme and the theme mirror in
 * ServerSettingsRepository carry the same 3 s, so no layer silently
 * reverts it to 8. The drag-restart clock (any page change or drag
 * restarts the full interval) is what keeps a 3 s rotation from yanking a
 * slide the viewer just chose.
 */
private const val AUTO_ADVANCE_MS = HERO_MIN_INTERVAL_MS

/** The auto-advance loop's tick: short enough to notice a drag or a
 *  manual page change promptly, long enough to cost nothing. */
private const val HERO_ADVANCE_TICK_MS = 500L

/** The skeleton's shimmer band runs stronger than the shared default
 *  (ShimmerBox), so the first-load hero reads as loading, not blank grey. */
private const val HERO_SKELETON_SHIMMER_ALPHA = 0.30f

/** Skeleton title/meta/pill bars over the hero shimmer: strong
 * enough to read as loading shapes, never as solid chrome. */
private const val HERO_SKELETON_BAR_ALPHA = 0.32f

/**
 * The page dot's hit box: 48dp square, the WCAG 2.2 AA minimum in both directions.
 * The painted dot inside it is 6dp tall (24×6dp active pill, 6dp circles — audit #10).
 */
private val DOT_TOUCH_HEIGHT: Dp = DOT_TOUCH_HEIGHT_DP.dp // token-exempt: b3753 exact-copy geometry
private val DOT_TOUCH_WIDTH: Dp = 48.dp // token-exempt: b3753 exact-copy geometry

// H1 (2027 Home fix): the 16:9 floor/cap for heroHeight() below — kept
// with the other hero geometry consts, NOT above the function: the
// @Composable annotation between the two KDocs belongs to heroHeight(),
// and a const placed there steals it (CI, 24 Nov 2026).
// Clean hero (user direction, 21:51 PKT 27 Nov 2026): the floor is 220dp
// again — the 272dp floor was the bottom text column's (reason + title +
// meta + buttons) plus the dots band, and that column is gone with the
// words. The hero is 16:9 art now, 202.5dp on a 360dp phone, floored at
// 220dp so the first rail still peeks below it.
private const val HERO_HEIGHT_MIN_DP = 150f
private const val HERO_HEIGHT_MAX_DP = 260f

/**
 * The banner's height. A full-bleed hero wants ~16:9 of a phone screen; 400dp keeps the first rail's posters peeking over the fold, so the page still
 * reads as a catalog and not as a single poster. UI-fix P1-H2: on a narrow phone
 * (360dp class) 400dp is 62% of the screen for one title — the hero caps at 320dp
 * there, so the first rail still shows below it.
 */
@Composable
/**
 * H1 (2027 Home fix): 16:9-derived — the hero is a 16:9 backdrop, so its
 * height follows the screen width (220dp floor, 360dp cap). A tablet
 * (expanded width, 840dp+) caps at 360dp. [HeroSkeleton] reads this same
 * height, so the loading footprint shrinks with it.
 */
private fun heroHeight(): Dp {
    val config = LocalConfiguration.current
    return heroHeightDp(config.screenWidthDp, config.screenHeightDp).dp // token-exempt: b3753 exact-copy geometry
}

/**
 * Hero geometry, pure: 16:9 of the width, floored so the title/meta/
 * Play overlay fits, capped so the first rail peeks — and never more
 * than 55% of the screen height, so landscape / split-screen does
 * not become one banner with no rail under it. The old 0.70x-width
 * height cropped 16:9 art top/bottom on every phone.
 */
internal fun heroHeightDp(widthDp: Int, heightDp: Int): Float {
    // MovieBox benchmark 24 Dec: 288dp hero on a 360dp phone
    // (0.8x width) — art first, display title over the gradient
    // melt, first rail still peeking below. Tablets cap instead
    // of becoming a banner wall.
    val byWidth = when {
        widthDp >= 600 -> 400f
        // Approved mockup: glass header + tabs ride ON the hero art, so
        // the block is chrome (~76dp) plus tall full-bleed art with the
        // title/meta/play at its foot: 372dp on a 360dp phone. Categories
        // and the first poster rail still peek below it.
        // APK4776 overlay: hero block sat ~55dp too high (title
        // y195 vs approved y252, info card y222 vs y278 at 360dp).
        // +45dp height anchors title/info down toward approved.
        else -> (widthDp * 381f / 360f).coerceIn(345f, 430f) // approved hero block 381dp at 360
    }
    // Height cap wins in landscape: the 300dp floor must never
    // override it (800x360 gave a 300dp hero in a 360dp screen).
    val byHeight = if (heightDp > 0) heightDp * 0.55f else byWidth
    return minOf(byWidth, byHeight).coerceAtLeast(minOf(300f, byHeight))
}

/** Slide identity: work ref when present, else title+year+id. */
internal fun heroSlideKey(post: Post): String =
    post.workRef?.takeIf { it.isNotBlank() }
        ?: "post:${post.id}:${post.displayTitle.lowercase()}:${post.year ?: 0}"

// P1-5 (Nov 2026): the inset card is gone — the hero is full-bleed,
// edge-to-edge with square corners, so there is no inset or corner
// value left to own here.

