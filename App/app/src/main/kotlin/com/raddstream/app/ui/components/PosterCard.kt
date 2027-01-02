package com.raddstream.app.ui.components

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raddstream.app.R
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.displayRatingOrNull
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.network.models.isSeasonResult
import com.raddstream.app.network.models.isFutureDated
import com.raddstream.app.network.models.isUsableArtUrl
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.network.models.seasonCardLabel
import com.raddstream.app.network.models.seasonCardMeta
import com.raddstream.app.network.models.seasonsCountEffective
import com.raddstream.app.network.models.seasonsCountLabel
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.PressHaptics
import com.raddstream.app.ui.theme.RaddGlassHairline
import com.raddstream.app.ui.theme.RaddGlassShine
import com.raddstream.app.ui.theme.RaddMockupMuted
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddSignalGold
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.ui.theme.rememberArtworkAccent

/**
 * Instant gaps (13 Dec 2026): finger-down detail prefetch, provided once
 * by NavGraph so every [PosterCard] surface (Home, Search, Browse, My
 * List, Detail's similar rail, …) starts the detail fetch on press-down
 * without each screen plumbing a callback. Null outside the graph
 * (previews, Paparazzi): the tile then behaves exactly as before.
 */
internal val LocalPosterPressPrefetch = compositionLocalOf<((Post) -> Unit)?> { null }

/**
 * b3745: finger-down prefetch for non-PosterCard entries (Home hero,
 * Continue Watching) — same Initial-pass observer, never consumes, so
 * pager scroll / row click are untouched.
 */
@Composable
internal fun Modifier.pressPrefetch(post: Post): Modifier {
    val prefetch = LocalPosterPressPrefetch.current
    val currentPost by rememberUpdatedState(post)
    val currentPrefetch by rememberUpdatedState(prefetch)
    return this.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.any { it.changedToDown() }) {
                    currentPrefetch?.invoke(currentPost)
                }
            }
        }
    }
}

/**
 * Round 6 (motion): the shared-element key for a work's artwork — the
 * "poster-<workId>" key the Detail hero uses on the other side of the
 * transition. The key identifies the WORK, not literally a poster: the
 * hero's backdrop-first art and a rail tile's poster are the same work.
 * Infra should consolidate this into Motion.kt; the mega-merge dedupes.
 */
internal fun sharedPosterKey(post: Post): String =
    // Season cards of one show share the poster but are separate
    // results; one shared-element key for all of them would collide
    // in the Search grid, so a season card keys by its season too.
    // Language posters are the same trap (APK4673 Pushpa: Hindi,
    // Telugu and Malayalam cards, one id, one key -- the shared
    // transition kept one element and the Malayalam poster painted
    // blank while its URL was live). The card language is part of
    // the key, exactly as in the grid cell key and listKey.
    "poster-${post.workId ?: post.id}" +
        (post.openSeasonEffective?.let { "-season-$it" } ?: "") +
        (post.cardLanguageEffective?.let { "-lang-$it" } ?: "")

/**
 * Round 6 (motion): the shared-element modifier for a work's artwork.
 * Returns [Modifier] unchanged when either scope is null (dormant until
 * the infra branch passes the scopes from the NavHost's
 * SharedTransitionLayout). Only the artwork morphs — the scrim, progress
 * bar and rank stay put.
 */
@Composable
internal fun sharedPosterModifier(
    post: Post,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
): Modifier {
    if (sharedTransitionScope == null || animatedVisibilityScope == null) return Modifier
    return with(sharedTransitionScope) {
        Modifier.sharedElement(
            sharedContentState = rememberSharedContentState(key = sharedPosterKey(post)),
            animatedVisibilityScope = animatedVisibilityScope,
        )
    }
}

/**
 * The canonical catalog tile. Used by Home rails, the search grid, My List and
 * Downloads. Kept intentionally light (one [CatalogImage] + a couple of Texts) and
 * always rendered inside a keyed lazy container so Compose can recycle slots cheaply
 * on low-RAM phones (Compose performance guidance). Review redesign (Nov 2026):
 * frameless — the M11 artwork-accent rim and the dark footer box are gone (both
 * reviewers read the rim as a selected/promoted outline), so the poster paints
 * edge-to-edge at 16dp corners (SE-4, round 2: the brief's 16–20dp card
 * radius, via the `RaddTokens.Radius.Card` token) and the title + meta sit
 * below it on the page background; the NEW pill is gone (video audit
 * issue 30, Nov 2026: the year-only rule put it on everything, including
 * a 1997 title, so the badge meant nothing — it is removed, not repaired,
 * because the list wire carries no added date to build a true recency
 * badge from). No quality badge: the list wire carries no quality field
 * (it lives on Detail's RankedPrint), and inventing one would break the
 * honesty rule; that badge waits on a server `best_quality` field.
 *
 * Accessibility: the tile leads with one merged sentence — title, year and type, the rating out
 * of ten, and the progress line when the app has one — so the facts arrive in an order that
 * reads, instead of as bare labels off the artwork. The painted star is decorative to a screen
 * reader for exactly that reason: the sentence already says it. Every tap target fills the tile
 * width, and the image is one [CardGeometry.POSTER_ASPECT] box tall, so it clears 48dp on any
 * phone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    post: Post,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /**
     * Instant gaps (13 Dec 2026): finger-down hook — fires on
     * press-down, before the click (release), so the caller can start
     * the detail fetch while the finger is still down. Null (the
     * default) falls back to [LocalPosterPressPrefetch] with this
     * tile's post. Observation only: it rides the tile's existing
     * interaction source, consumes no pointer event, and never gates
     * scroll or click — a press that turns into a scroll simply
     * prefetched a title the viewer passed, which the repository's
     * coalescing + detail cache bound to one fetch per title.
     */
    onPress: (() -> Unit)? = null,
    /**
     * How far a title the viewer already started has run, 0f..1f, or null when the app never
     * learned a duration. Only the Continue watching rail has an honest answer for this: a bar
     * on any other tile would claim a position the viewer has no row for. It is drawn as a
     * width, not only as a colour, so it survives a colour-blind viewer and a screen reader.
     */
    progressFraction: Float? = null,
    /** The same fact in words — "S2:E5 · 23 min left". */
    progressLabel: String? = null,
    /**
     * One-tap remove, shown as a small × on the poster's corner. Only My List
     * and Continue Watching pass it: everywhere else the tile is a doorway,
     * not a list to edit, and a remove badge there would be a trap for a
     * slipping thumb.
     */
    onRemove: (() -> Unit)? = null,
    /**
     * 1-based server ranking position (1..10) when rendered inside the ranked rail.
     * Null everywhere else — no synthetic rank numbers are ever invented.
     */
    rank: Int? = null,
    /**
     * Home fix (Nov 2026): direct play — one tap starts the title, no Detail
     * stop in between. Only Home rails pass it (APP-06, Phase 4), so only
     * they grow the play button; everywhere else the tile stays a doorway
     * to Detail. P2-7 (B-36): My List's saved tiles used to pass it too —
     * the button is gone there now (tile tap opens the title, Play lives
     * on Detail). Null means no play button. The tap opens Detail with
     * autoplay, and Detail decides what "play" means for that title
     * (resume, HLS, quality sheet, or the "no working link" line) — the
     * tile never guesses playability itself.
     */
    onPlayClick: (() -> Unit)? = null,
    /**
     * L2 (round 2): the download badge — a verified copy of this title
     * sits on the device (see MyListViewModel.downloadedPostIdsFor). Only
     * My List passes it: the keep store is the only download state
     * joinable to a tile by post id. False everywhere else — a tile must
     * never claim a copy it cannot prove.
     */
    isDownloaded: Boolean = false,
    /**
     * P1-3 (B-10): reserve the 24 dp badge slot even when this tile has
     * no badges, so a surface where a badge is EXPECTED stays uniform.
     * Only My List passes true — it is the one surface whose tiles join
     * the download store, so a downloaded badge may appear on any tile
     * there and the grid must not raggedly grow a row when one lands.
     * Everywhere else the slot collapses when empty (see the badge row
     * below), so an unbadged tile is 24 dp tighter. False by default:
     * uniformity bought with permanent empty space is the bug B-10
     * names, and no other caller expects a badge on every tile.
     */
    reserveBadgeSlot: Boolean = false,
    /**
     * REA #2 (Netflix, Nov 2026): the "97% Match" for this tile, from
     * the "For you" row's ranker score. Null everywhere except that row
     * — a % with no ranker score behind it would be invented.
     */
    matchPercent: Int? = null,
    /**
     * Two lines by default (UI Lane C): a one-line default truncated
     * long titles to a stub on the surfaces that never passed this
     * (Search trending rail, Actor grid, Dashboard rail) while Home /
     * Search / Browse already passed 2. The slot stays uniform —
     * minLines + the heightIn floor below reserve both lines on every
     * tile in a rail/grid, so cards never raggedly shrink.
     */
    titleMaxLines: Int = 2,
    /**
     * Multimovies UI/UX top-10 #3 (Dec 2026): poster-only rails — the
     * poster IS the card. No title or meta line under the poster, and the
     * rating rides as the only overlay: a small gold pill, top-left, the
     * site's `★ 6.5` badge. Only home rails pass true; the search grid,
     * My List and Downloads keep their text rows. The spoken sentence is
     * unchanged (it already says the rating), so TalkBack loses nothing.
     * False by default: every existing caller and golden renders exactly
     * as before.
     */
    posterOnly: Boolean = false,
    /**
     * Multimovies layout lesson (13 Dec 2026, owner order): the BIG
     * home-rail card — rating pill top-left on the poster, bold
     * one-line title below with a +/check My List button at its
     * right, second line year - Movie/Series. Only Home rails pass
     * true; grids/search/My List keep the compact card.
     */
    homeRailStyle: Boolean = false,
    /** Saved state for the home-rail +/check button. */
    isInMyList: Boolean = false,
    /** Toggle for the home-rail +/check button; null hides it. */
    onToggleMyList: (() -> Unit)? = null,
    /**
     * Round 6 (motion): the shared-element scopes, passed down from the
     * NavHost's SharedTransitionLayout by the infra branch. Both null by
     * default — the tile compiles and renders exactly as before until the
     * scopes arrive, so this is dormant until infra wires them. When
     * wired, the poster image carries sharedElement(key =
     * "poster-<workId>"), one key per work, shared with the Detail hero.
     */
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    /**
     * Language badge (owner 25 Dec): every card names its audio
     * — dub Hindi/Urdu/Punjabi when available, else the original
     * language by name, else "Original"; never None. Eng Sub is
     * proven subtitle truth beside the audio only. One small
     * dark-glass pill on the art, same mockup geometry.
     */
    showLanguageBadge: Boolean = true,
    /**
     * MovieBox Filter/Search grid (24 Dec 2026): poster speaks first —
     * language pill in the top-start badge stack, season pill
     * bottom-start, honest rating pill bottom-end, white two-line
     * title below. Only Search/Browse
     * grids pass true; rails keep the settled card exactly.
     */
    gridStyle: Boolean = false,
    savedMeta: Boolean = false,
) {
    // Rail-title cleanup (Nov 2026): the tile paints the same clean title
    // Detail and the hero paint ([UserWords.detailTitle] — the server's
    // display title first, then the clean title, then the raw title, each
    // stripped of the year/language/type/season suffixes), so a rail card
    // can never show "(2023) English Movie" under a meta line that
    // already reads "English". The title data itself is untouched —
    // only what is painted.
    val title = UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = WireText.listOf(post.language),
    )
    val typeLabel = post.typeLabel
    // Video audit (Nov 2026), refined direction 21:51 PKT 27 Nov: the
    // meta line is the LANGUAGE only — "Hindi" — so the card shows
    // poster + title + language and nothing else. Year and rating are
    // OFF home cards (they live on Detail, and rating in Search too);
    // the type word never paints either. It stays in the spoken
    // sentence and on Detail.
    // Robo run 2: the badge pills announced their a11y labels as separate
    // nodes, so every tile with the same badge repeated the same words ("Hindi
    // dub of a work originally in another language" on dozens of tiles). The
    // tile speaks one sentence — badges included — and the painted row below
    // is paint-only, so a screen reader hears each tile once.
    // Audit 3-13: the meta line also reads the badges — a dub badge naming
    // the first language drops it from the line, so the pill says it once.
    // The badge answers for this viewer (region + explicit pick),
    // provided once by NavGraph — Home/Search/Detail-similar all
    // name the same language for the same row.
    val cardAudioPreference = LocalCardAudioPreference.current
    // Panel feature_show_language_badge OFF: no language pill (and
    // no badge words in the spoken sentence). Missing = show.
    // APK4776: empty language = no pill, no blank space, never the
    // fake "Original" — the row itself must prove a language.
    // Future truth (4944): an unreleased title promises no audio
    // yet - its pill says Coming soon, never a language.
    val futureDated = post.isFutureDated
    val languageBadgeShown = showLanguageBadge &&
        com.raddstream.app.ui.theme.LocalAppDesign.current
            .featureShown("language_badge") &&
        (futureDated || TileAudioBadges.hasLanguageTruth(post))
    val tileBadges = if (futureDated) emptyList()
        else TileAudioBadges.forPost(post, cardAudioPreference)
    // Premium lock badge (24 Dec): master OFF = never locked, no
    // badge; ON + locked title + free viewer = small lock pill.
    val premiumLocked = premiumTitleLocked(post.id) ||
        (post.isPremiumTitleAccess && !premiumViewerIsVip() &&
            !com.raddstream.app.ui.theme.LocalAppDesign.current.premiumForAll)
    // The spoken sentence keeps the old shape — "2024 · Movie" — and the
    // rating arrives once, as "rating 8.6 out of 10" below, so a screen
    // reader never hears the number twice.
    val spokenDetails = listOfNotNull(
        post.yearLabel,
        typeLabel,
    ).joinToString(" · ")
    val a11y = buildString {
        if (rank != null && rank in 1..10) append("Rank ").append(rank).append(", ")
        append(title)
        if (spokenDetails.isNotBlank()) append(", ").append(spokenDetails)
        post.displayRatingOrNull?.let { rating ->
            append(", rating ").append(rating).append(" out of 10")
        }
        if (languageBadgeShown) {
            TileAudioBadges.a11yForPost(post, cardAudioPreference)?.let { append(", ").append(it) }
        }
        // Season-search: the spoken sentence names the season, so a
        // screen reader hears five different cards, not one title
        // five times; a family card says how many seasons it holds.
        post.seasonCardLabel?.let { label ->
            append(", ").append(label)
            post.episodeCount?.takeIf { it > 0 }?.let { count ->
                append(", ").append(count).append(if (count == 1) " episode" else " episodes")
            }
        } ?: post.seasonsCountLabel?.let { label ->
            append(", ").append(label.lowercase())
        }
        if (gridStyle) {
            posterCastLine(post)?.let { append(", starring ").append(it) }
        }
        if (matchPercent != null) append(", $matchPercent percent match")
        if (premiumLocked) append(", Premium locked")
        if (isDownloaded) append(", downloaded")
        if (isInMyList) append(", in My List")
        if (progressLabel != null) append(", ").append(progressLabel)
    }

    // Review redesign (Nov 2026): the title slot is exactly one line tall,
    // taken from the style's own line height, so every card in a rail has
    // the same height — the round-2 "inconsistent card heights" complaint,
    // kept from the two-line slot (F7, Batch B). The height is
    // density-scaled, so a 200% font scale grows the slot instead of
    // clipping the line. Screen audit #7: the slot scales with
    // titleMaxLines — the search grid's two-line titles get a two-line
    // slot, so its cards stay uniform with each other. Round 5: the slot
    // is a floor, not a cap (see the title Text below) — an exact
    // height() is a hair short of the laid-out lines at 1.3x, so the
    // layout collapsed to one line.
    // Video audit (Nov 2026): the title rides labelMedium (12sp), not
    // titleSmall (14sp) — smaller text so more content fits, per the
    // owner's direction; the slot height follows the same style.
    // Poster-first (23 Dec 2026): poster identifies the title; the
    // painted title is one small secondary line under it, never bold.
    val titleStyle = when {
        gridStyle -> MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold) // MovieBox grid title 12sp
        // Home v4 exact mockup: 11sp bold title under the poster.
        homeRailStyle -> MaterialTheme.typography.labelMedium.copy(fontSize = brandSp(14), lineHeight = brandSp(17), fontWeight = FontWeight.SemiBold) // approved layout card title
        else -> MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
    }
    val titleLineHeight = titleStyle.lineHeight
    val titleSlotHeight = with(LocalDensity.current) {
        // TextUnit has no isSpecified in this Compose version — Unspecified
        // is the sentinel to compare against.
        if (titleLineHeight != TextUnit.Unspecified) titleLineHeight.value.sp.toDp() else 20.dp // token-exempt: typography fallback (a line height), not spacing
    }

    val clickable = Modifier.semantics { contentDescription = a11y }

    // P1-4 (B-11): the tile's own press source — the scale + ripple
    // track the same presses the tile's combinedClickable already owns.
    // The haptic does NOT ride this source any more: a tick on every
    // tile tap is noisy, so haptics are gated to the primary actions —
    // the play button — on its own source
    // below. The tile tap itself gets ripple + scale only.
    val pressSource = remember { MutableInteractionSource() }
    // Instant gaps: press-down prefetch. combinedClickable emits
    // PressInteraction.Press on finger-down (and Cancel when a scroll
    // takes the gesture, Release on lift) — collecting it starts the
    // fetch a tap-duration before onClick, with no extra gesture
    // detector competing with the lazy container's scroll or the
    // tile's own click/long-click. rememberUpdatedState keeps a
    // recycled slot aimed at the post it currently paints.
    val pressPrefetch = LocalPosterPressPrefetch.current
    val currentOnPress by rememberUpdatedState(onPress)
    val currentPost by rememberUpdatedState(post)
    val currentPressPrefetch by rememberUpdatedState(pressPrefetch)

    // Speed audit P0-1 (Dec 2026): tap debounce — the tile's own tap
    // drops a repeat within POSTER_TAP_DEBOUNCE_MS of the last accepted
    // one. The long-press is untouched, and the play button keeps
    // their own handlers (their routes already carry launchSingleTop).
    // Null means "never tapped": the first tap always fires, even where
    // the clock reads 0 (Robolectric freezes SystemClock at 0, so a 0L
    // start swallowed the first tap in unit tests — 6 failures, CI run
    // 48080822975).
    var lastTileTapMs by remember { mutableStateOf<Long?>(null) }
    val debouncedOnClick: (() -> Unit)? = onClick?.let { click ->
        {
            val now = SystemClock.uptimeMillis()
            val last = lastTileTapMs
            if (last == null || now - last >= POSTER_TAP_DEBOUNCE_MS) {
                lastTileTapMs = now
                click()
            }
        }
    }

    // Home fix (Nov 2026): D-pad / remote focus. The tile is focusable by
    // default (combinedClickable), but a focused tile painted nothing — a
    // remote user could not see which tile was selected. A focused tile
    // wears a primary-colour rim on its poster, the same accent the NEW
    // pill and the hero use, so focus reads as selection everywhere.
    var isFocused by remember { mutableStateOf(false) }

    // Team A: detail+recipe prewarm on focus/hover/long-press, not only
    // press-down. Debounced (focus/hover sweeping a rail must not fetch
    // every tile it crosses) and deduped per title in
    // PosterPrefetchViewModel; the warm call is the exact Detail call
    // (audio + warm=true server recipe pre-resolve), so Detail joins it.
    val prewarmNow: () -> Unit = {
        val explicit = currentOnPress
        if (explicit != null) explicit() else currentPressPrefetch?.invoke(currentPost)
    }
    LaunchedEffect(isFocused, currentPost.id, currentPost.workId) {
        if (isFocused) {
            kotlinx.coroutines.delay(150L)
            prewarmNow()
        }
    }
    val hoverSource = remember { MutableInteractionSource() }
    LaunchedEffect(hoverSource, currentPost.id, currentPost.workId) {
        hoverSource.interactions.collect { interaction ->
            if (interaction is HoverInteraction.Enter) {
                kotlinx.coroutines.delay(150L)
                prewarmNow()
            }
        }
    }

    // Review redesign (Nov 2026): frameless — no Card, no rim, no glow.
    // The poster paints edge-to-edge and the text sits below it on the
    // page background, so the tile reads as artwork, not as a boxed card.
    // L2 (round 2): the poster radius is the Card token (16dp) —
    // verify-first measured the true value at 8dp (Shape.Poster), not the
    // 10dp the Library rating read or the 12dp the Search rating read;
    // both measurements were wrong. The brief's 16–20dp range is the bar,
    // and the Card token is its 16dp end.
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Finger-down observer (Initial pass, never consumes): fires
            // before click/scroll recognition, unlike PressInteraction
            // which a scroll gesture can pre-empt.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.changedToDown() }) {
                            val explicit = currentOnPress
                            if (explicit != null) explicit() else currentPressPrefetch?.invoke(currentPost)
                        }
                    }
                }
            }
            .then(clickable)
            .pressScale(pressSource, pressedScale = TILE_PRESS_SCALE)
            .onFocusChanged { isFocused = it.isFocused }
            .hoverable(hoverSource)
            .then(
                when {
                    debouncedOnClick != null && onLongClick != null ->
                        Modifier.combinedClickable(
                            interactionSource = pressSource,
                            // P1-4 (B-11): no indication override — the
                            // default LocalIndication is the M3 ripple, so
                            // the tile gets its state layer back. The old
                            // `indication = null` (pressScale as the only
                            // feedback) is gone; scale is the secondary cue
                            // now, at 0.96, and the ripple is the primary one.
                            onClick = debouncedOnClick,
                            onLongClick = {
                                prewarmNow()
                                onLongClick()
                            },
                        )
                    debouncedOnClick != null ->
                        Modifier.combinedClickable(
                            interactionSource = pressSource,
                            onClick = debouncedOnClick,
                            // Long-press with no menu still warms Detail.
                            onLongClick = { prewarmNow() },
                        )
                    else -> Modifier
                }
            ),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        val posterAspect =
            com.raddstream.app.ui.theme.LocalAppDesign.current
                .posterAspectX100.takeIf { it in 30..150 && it != 67 }
                ?.let { it / 100f }
                ?: if (homeRailStyle) CardGeometry.HOME_POSTER_ASPECT
                   else CardGeometry.POSTER_ASPECT
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(posterAspect)
                // SE-4 (round 2): the card radius is the brief's 16dp
                // (`RaddTokens.Radius.Card`), not the 8dp poster token —
                // the tile is the card, and the 16–20dp radius is what
                // lifts Cards off the 10/12dp cap the re-rate measured.
                .clip(
                    com.raddstream.app.ui.theme.LocalAppDesign.current
                        .posterRadiusDp.takeIf { it != 16 }?.coerceIn(0, 40)
                        ?.let { androidx.compose.foundation.shape.RoundedCornerShape(it.dp) }
                        ?: if (homeRailStyle) androidx.compose.foundation.shape.RoundedCornerShape(10.dp) // token-exempt: approved mockup poster radius
                        else RaddTokens.Shape.Poster)
                // APK4625: poster slot floor is the dark branded
                // placeholder tone in every theme — a light
                // surfaceVariant read as a blank white thumbnail
                // on first load (Live/New rails).
                .background(com.raddstream.app.ui.theme.RaddPlaceholderLow)
                .then(
                    if (isFocused) {
                        Modifier.border(
                            width = RaddTokens.Border.Emphasis,
                            color = MaterialTheme.colorScheme.primary,
                            shape = RaddTokens.Shape.Poster,
                        )
                    } else Modifier // approved layout: no poster border
                ),
            contentAlignment = Alignment.BottomStart,
        ) {
            // A row whose poster is missing but whose backdrop exists
            // still has art: paint the backdrop (fitWideArt fits it)
            // instead of a blank placeholder tile.
            // Batch6: logo/placeholder URLs never paint as a poster —
            // same filter the hero uses. A logo that loads fine used
            // to win the tile and read as a blank logo card.
            val posterCandidates = posterCandidateUrls(post)
            var posterIndex by remember(post.id, post.workId, posterCandidates) { mutableStateOf(0) } // lane5: any candidate change (cache->live/MyList refresh, backdrop swap) restarts; a stale index past a shrunk list stranded the tile
            val posterUrl = posterCandidates.getOrNull(posterIndex.coerceAtMost(posterCandidates.lastIndex.coerceAtLeast(0)))
            // S5: the poster's own accent, sampled once its bitmap lands —
            // the loading slot paints in this colour at low alpha instead
            // of grey, so a rail fills in as its own palette. Before the
            // first load there is no bitmap, so the accent is the brand
            // fallback (the floor, not a guess); a tile whose poster has
            // loaded once repaints its own colour on every later load.
            // Keyed on the post, so a recycled slot never wears the
            // previous title's colour.
            var posterBitmap by remember(post.id, post.workId, posterCandidates) { mutableStateOf<Bitmap?>(null) }
            // Frame-audit H2 (29 Nov 2026): white-background logo art
            // never renders as a poster — the decoded bitmap is sampled
            // on arrival, and a white field falls back to the dark
            // branded placeholder instead of a blank white tile.
            var whiteLogoArt by remember(post.id, post.workId, posterCandidates) { mutableStateOf(false) }
            val posterAccent = rememberArtworkAccent(posterBitmap)
            // Audit #7: the big rank numeral owns the poster's bottom-left
            // — a two-line fallback title centred in the box runs into it
            // (the "2" striking through "– Ceasefire"). A ranked tile
            // clears the numeral's zone: the fallback content shifts up by
            // half the clearance, so the title never reaches the numeral.
            // The numeral is ~54dp tall (displayMedium + bottom padding);
            // 56dp clears it with room for a three-line title.
            val rankClearance = if (rank != null && rank in 1..10) 56.dp else 0.dp // token-exempt: rank-numeral clearance, a layout constant derived from the ~54dp numeral
            if (posterUrl == null || whiteLogoArt) {
                ImageFallbackCard(
                    modifier = Modifier.fillMaxSize()
                        .then(sharedPosterModifier(post, sharedTransitionScope, animatedVisibilityScope)),
                    // Video audit issue 32 (Nov 2026): no monogram here —
                    // a title with no poster gets the branded placeholder
                    // (mark only), never a two-letter box. The caption
                    // below the poster already carries the title, and a
                    // monogram ("IO", "IC") reads as content that is not
                    // there. (Audit #9's initials-only rule is superseded
                    // by this: the mark alone is the placeholder.)
                    label = null,
                    bottomClearance = rankClearance,
                )
            } else {
                CatalogImage(
                    url = posterUrl,
                    contentDescription = null, // tile-level a11y already announced the title
                    modifier = Modifier.fillMaxSize()
                        .then(sharedPosterModifier(post, sharedTransitionScope, animatedVisibilityScope)),
                    // A dead poster URL must not look like "no artwork exists" — the
                    // branded fallback says what failed, and keeps the title readable.
                    // Video audit issue 32: no monogram on the error slot
                    // either — the branded placeholder, never a monogram.
                    // Video audit issue 27 reconciled with frame-audit
                    // H1 (29 Nov 2026): a backdrop filed as a poster
                    // renders FITTED over its own blurred fill — never
                    // centre-cropped into an unreadable fragment, and
                    // never a bare fitted strip over a band. A
                    // normally-shaped poster still centre-crops to fill.
                    slotAspect = if (homeRailStyle) CardGeometry.HOME_POSTER_ASPECT else CardGeometry.POSTER_ASPECT, // lane5: home slot is 0.68, not 2:3
                    fitWideArt = false, // 3769: 2:3 poster slot crop-fills, no letterbox bars
                    fallbackLabel = null,
                    fallbackBottomClearance = rankClearance,
                    onBitmap = { bitmap ->
                        posterBitmap = bitmap
                        // JoJo chain: a 200-OK placeholder/logo plate is
                        // not poster art — advance to the next candidate
                        // (backdrop/hero) instead of stranding the tile
                        // on blank art; last candidate keeps fallback.
                        whiteLogoArt = bitmap?.let {
                            isWhiteLogoArt(it) || isPlaceholderHeroArt(it)
                        } ?: false
                        if (whiteLogoArt && posterIndex < posterCandidates.lastIndex) {
                            whiteLogoArt = false; posterIndex++
                        }
                    },
                    // Revyl 3395 (f6): the accent is sampled from a
                    // loaded bitmap — before that there is no accent,
                    // only the brand floor (RaddCurrent500), and passing
                    // the floor as the tint paints the loading slot as a
                    // bare flat tint with no mark, which reads as a blank
                    // green block whenever the fetch stalls (CID's art
                    // proxy takes ~8 s). No bitmap yet means no tint:
                    // the slot shows the branded mark instead. Once a
                    // bitmap has landed the sampled accent paints again,
                    // so reloads keep their own palette — the same
                    // no-bitmap-no-accent rule the border above follows.
                    accentTint = if (posterBitmap != null) posterAccent else null,
                    // Fast advance: with a next candidate waiting, one
                    // retry + a 4 s deadline, then swap — a dead poster
                    // must not burn 5 fetches / 8 s before the backdrop
                    // is tried. Last candidate keeps the full budget.
                    maxAutoRetries = if (posterIndex < posterCandidates.lastIndex) 1 else MAX_IMAGE_AUTO_RETRIES,
                    delayedRetryEnabled = posterIndex >= posterCandidates.lastIndex,
                    loadingDeadlineMs = if (posterIndex < posterCandidates.lastIndex) 4_000 else IMAGE_LOADING_DEADLINE_MS,
                    onLoadFailed = { if (posterIndex < posterCandidates.lastIndex) posterIndex++ },
                )
            }

            // Approved mockup shine: soft diagonal glass sweep over the
            // poster top, paint-only, under every badge.
            if (homeRailStyle) Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(
                        listOf(
                            RaddGlassShine,
                            androidx.compose.ui.graphics.Color.Transparent,
                            androidx.compose.ui.graphics.Color.Transparent,
                        ),
                    ),
                ),
            )

            // F12 (Batch B): the remove × no longer sits on the poster
            // art — it rode the image corner and covered the artwork on
            // every saved tile. It lives in the text row now, beside the
            // title, on the page background; the image corner is art-only.

            // Bottom scrim: smooth 3-stop transition for progress bar & bottom badges.
            if (progressFraction != null || (rank != null && rank in 1..10) || (homeRailStyle && post.displayRatingOrNull != null)) Box(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to androidx.compose.ui.graphics.Color.Transparent,
                            0.50f to MaterialTheme.colorScheme.background.copy(alpha = 0.24f),
                            1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f),
                        ),
                    )
                    .height(40.dp), // token-exempt: bottom-scrim height, fixed component geometry
            )

            progressFraction?.let { fraction ->
                // Round 6 (motion): the bar glides to its value on a spring
                // instead of jumping — animateFloatAsState starts at the
                // target on first composition, so a Paparazzi golden still
                // shows the settled fraction.
                val animatedFraction by animateFloatAsState(
                    targetValue = fraction.coerceIn(0f, 1f),
                    animationSpec = if (rememberReduceMotion()) snap() else RaddMotion.defaultSpatial(),
                    label = "posterProgress",
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(RaddTokens.ProgressBar.Poster)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)),
                ) {
                    // My List review (Nov 2026): the bar is jade, not grey —
                    // the same primary Home's Continue Watching rail paints,
                    // so a half-watched saved title reads as progress, not
                    // as a loading strip. Only My List passes a fraction.
                    Box(
                        Modifier
                            .fillMaxWidth(animatedFraction)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }

            // Mockup (Nov 2026): no rating badge on the poster any more —
            // the rating lives on Detail (and in Search), not on the
            // card at all, and a badge here would say the same number
            // twice. The scrim stays: the 3dp progress bar below still
            // needs contrast against bright artwork.

            // Home fix (Nov 2026): big Top 10 numerals. The small "#N" chip
            // read as a badge, not a chart position — a viewer could not tell
            // a Top 10 rail from any other rail at a glance. The numeral is
            // display-size at the poster's bottom-left, over the bottom
            // scrim, with a hard shadow so it reads over any artwork — the
            // Netflix shape, kept inside this tile (no layout change to the
            // rail). Paint-only: the tile's one spoken sentence already says
            // "Rank N".
            if (rank != null && rank in 1..10) {
                Text(
                    text = "$rank",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        shadow = RaddTokens.Elevation.TextShadow.PosterRank,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Micro)
                        .clearAndSetSemantics { },
                )
            }

            // Multimovies layout lesson (13 Dec 2026, owner order,
            // overrides the lane-A removal): the rating pill is BACK
            // on the big home-rail poster, top-left — "star 8.2" on a
            // dark plate. Only the home-rail card carries it, and
            // Poster-first: no rating pill on the art.
            // Video audit issue 30 (Nov 2026): the NEW pill is gone — the
            // year-only rule put it on everything, including a 1997
            // title, so it meant nothing. Do not re-add a recency badge
            // from the year: a true one needs a server `date_added` on
            // the list projection. The rank numeral below is the only
            // overlay a ranked tile carries.

            // Visual overhaul: NO play overlay on the art — the whole
            // tile tap opens Detail, where Play lives.
            // 3777: the +/check rides the poster's bottom-end corner.
            // Beside the title it stole 48dp of a 112dp card, truncating
            // every long Home title; the title now gets the full width.
            // One tap, not a held tile and not a confirm. The button
            // eats its own tap, so it never also opens the title.
            // Multimovies layout lesson: + to save, jade check once
            // saved, at the title row's right. 48dp touch target,
            // eats its own tap (never opens the title).
            // 3797 mockup: NO plus on Home rails, even if a caller
            // passes a toggle — saved state shows as a check badge
            // below; adding lives on Detail / non-home grids.
            if (homeRailStyle && isInMyList) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp) // token-exempt: saved-badge geometry
                        .size(22.dp) // token-exempt: saved-badge geometry
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp), // token-exempt: saved-badge icon
                    )
                }
            }
            // Poster-first: no quality chip on the art. The save/remove
            // toggle stays: it is the only way to save from a rail card
            // (the empty-state copy promises it), so it rides as one
            // small disc at the poster's bottom-end with its exact
            // spoken label, never label clutter. Remove (My List grid)
            // wins if both are passed, so no tile shows two remove taps.
            if (onRemove == null && onToggleMyList != null && !homeRailStyle) {
                IconButton(
                    onClick = onToggleMyList,
                    modifier = Modifier
                        .size(RaddTokens.Touch.MinTarget)
                        .align(Alignment.BottomEnd),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp) // token-exempt: saved-check disc, fixed component geometry
                            .background(
                                if (isInMyList) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    // Dark plate so the plus reads on bright art.
                                    MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
                                },
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isInMyList) R.drawable.ic_action_check else R.drawable.ic_action_add
                            ),
                            contentDescription = if (isInMyList) {
                                "Remove $title from My List"
                            } else {
                                "Save $title to My List"
                            },
                            tint = if (isInMyList) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                androidx.compose.ui.graphics.Color.White
                            },
                            modifier = Modifier.size(20.dp), // token-exempt: icon size, not spacing
                        )
                    }
                }
            }
            // My List remove rides the poster bottom-end disc (same
            // spot as the save toggle): beside the title it stole
            // 48dp and truncated meta/progress text (golden flaw).
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(RaddTokens.Touch.MinTarget)
                        .align(Alignment.BottomEnd),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp) // token-exempt: remove disc, fixed component geometry
                            .background(
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_close),
                            contentDescription = "Remove $title from My List",
                            tint = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.size(16.dp), // token-exempt: icon size, not spacing
                        )
                    }
                }
            }
            // Season-search: a season card wears its season ONCE,
            // on the poster — owner 24 Dec: keep it on the card,
            // remove the repeat under the title, and make it read
            // clearly (white on jade was hard to read). Dark glass
            // pill, jade border, white bold text. Paint-only; the
            // spoken sentence above already names it. The rank
            // numeral owns bottom-start on Top-10 tiles, so the
            // pill rides above it there instead of under it.
            post.seasonCardLabel?.let { label ->
                Text(
                    text = label,
                    color = androidx.compose.ui.graphics.Color.White,
                    // Same 10sp family as the language badge: season
                    // must not shout louder than the language pill on one card.
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = brandSp(11), lineHeight = brandSp(14)),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(
                            start = RaddTokens.Space.Sm,
                            bottom = if (rank != null && rank in 1..10) 64.dp else RaddTokens.Space.Sm, // token-exempt: clears the rank numeral, fixed geometry
                        )
                        .clip(RaddTokens.Shape.Pill)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                        .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), RaddTokens.Shape.Pill)
                        .padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Micro)
                        .clearAndSetSemantics { },
                )
            }
            // Top-start badge stack: language, premium, downloaded —
            // ONE Column on every surface, in that order (UI Lane C).
            // The language pill used to paint top-end on non-Home
            // grids while premium/downloaded stacked top-start, so a
            // wide Hindi/language pill and the premium pill met in
            // the middle of a narrow card and overlapped. A Column
            // cannot overlap at any font scale, and the 94% width cap
            // ellipsises a long language label inside the poster
            // instead of running over the other badges / artwork edge.
            // No NEW/recency badge joins this stack: it was removed
            // deliberately (video audit issue 30, above) — do not re-add.
            val badgeStack = posterBadgeStack(
                languageShown = languageBadgeShown,
                premiumLocked = premiumLocked,
                isDownloaded = isDownloaded,
            )
            if (badgeStack.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(0.94f)
                        .padding(
                            start = RaddTokens.Space.Micro,
                            top = 6.dp, // token-exempt: badge inset, same all surfaces
                        ),
                    verticalArrangement = Arrangement.spacedBy(6.dp), // token-exempt: badge stack gap
                ) {
                    badgeStack.forEach { badge ->
                        when (badge) {
                            PosterBadge.Language -> AudioBadgeChipRow(
                                badges = tileBadges,
                                label = if (futureDated) "Coming soon"
                                    else TileAudioBadges.labelOrNull(post, cardAudioPreference).orEmpty(),
                                // Language inset was 6dp; the stack
                                // column sits at Micro (2dp) for the
                                // premium/downloaded pills below it.
                                modifier = Modifier.padding(start = 4.dp), // token-exempt: badge inset
                            )
                            PosterBadge.Premium -> PremiumLockBadge(
                                modifier = Modifier.clearAndSetSemantics { },
                            )
                            // Micro start inset via the column, not
                            // Sm: at 1.3x font the Sm inset ate the
                            // last letter ("Downloade", record
                            // 51510578232) on a 106dp card.
                            PosterBadge.Downloaded -> DownloadedBadge()
                        }
                    }
                }
            }
            if (gridStyle || homeRailStyle) {
                post.displayRatingOrNull?.let { rating ->
                    val compactHomePill = homeRailStyle && !gridStyle
                    val bottomOffsetDp = when {
                        compactHomePill && isInMyList -> 34
                        compactHomePill -> 6
                        else -> posterRatingBottomPaddingDp(
                            hasBottomEndControl = onRemove != null ||
                                (onToggleMyList != null && !homeRailStyle) ||
                                (homeRailStyle && isInMyList),
                        )
                    }
                    Text(
                        text = "\u2605 $rating",
                        color = RaddSignalGold,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = brandSp(if (compactHomePill) 10 else 11),
                            lineHeight = brandSp(if (compactHomePill) 13 else 14),
                        ),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(
                                end = if (compactHomePill) 6.dp else RaddTokens.Space.Sm,
                                bottom = bottomOffsetDp.dp,
                            )
                            .clip(RaddTokens.Shape.Pill)
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.66f))
                            .border(
                                RaddTokens.Border.Hairline,
                                androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f),
                                RaddTokens.Shape.Pill,
                            )
                            .padding(
                                horizontal = if (compactHomePill) 6.dp else RaddTokens.Space.Sm,
                                vertical = if (compactHomePill) 2.dp else RaddTokens.Space.Micro,
                            )
                            .clearAndSetSemantics { },
                    )
                }
            }
        }

        // The text row: the title, details, badges and progress are paint
        // here, not four more nodes saying the same words the tile already
        // said — the column below is cleared for exactly that reason, so
        // the remove button sits BESIDE it in this row, not inside it:
        // a cleared subtree would swallow the button's own description
        // and tap. One spoken sentence per tile (see the a11y string
        // above).
        // MM top-10 #3: poster-only rails carry no text under the poster —
        // the poster IS the card, and the rating rides as the pill above.
        // The whole text row (title + meta + badges + progress label) is
        // skipped, so a poster-only tile is exactly one poster tall.
        if (!posterOnly) Row(
            // MovieBox benchmark: Home title/meta ride a quiet dark
            // title bar under the poster, readable on every artwork.
            // Home v4 exact mockup: title/meta on the page background,
            // no dark title bar under the poster.
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f).clearAndSetSemantics { },
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro),
            ) {
                // M2 (home review, Nov 2026): Compose's Ellipsis cuts at
                // the last fitting character, not the last word
                // ("Strange New W…"). When the one line is ellipsized
                // mid-word, back the text off to the previous word
                // boundary once — the trimmed string is strictly shorter
                // and the guard below keeps the state from ever looping.
                // Screen audit #7: with two lines the cut lands on the
                // LAST line, not line 0 — the check reads the last
                // laid-out line, so a two-line title trims the same way.
                // Screenshot pass 3 (30 Nov 2026): the trigger is the
                // visible end, not the ellipsized flag alone. Build
                // 2484 painted "My Studio / FamilyStro…" — a mid-word
                // cut on the last line — while the flag path never
                // fired for it. A last line whose visible end sits
                // before the string's end IS a cut, whatever the flag
                // says, so the trim runs on either signal.
                var displayTitle by remember(title) {
                    mutableStateOf(UserWords.breakableTitle(title))
                }
                Text(
                    text = displayTitle,
color = if (homeRailStyle || gridStyle) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = titleStyle,
                    fontWeight = if (homeRailStyle || gridStyle) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = titleMaxLines.coerceAtLeast(1),
                    // The slot is laid out, not just reserved: minLines
                    // keeps a two-line title two lines tall even when
                    // the word-boundary trim below shortens the string
                    // to one line, so rail cards never raggedly shrink.
                    minLines = titleMaxLines.coerceAtLeast(1),
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        val lastLine = result.lineCount - 1
                        if (lastLine >= 0 &&
                            (
                                result.isLineEllipsized(lastLine) ||
                                    result.getLineEnd(lastLine, visibleEnd = true) < displayTitle.length
                            )
                        ) {
                            val trimmed = UserWords.trimToWordBoundary(
                                displayTitle,
                                result.getLineEnd(lastLine, visibleEnd = true),
                            )
                            if (trimmed != displayTitle) displayTitle = trimmed
                        }
                    },
                    // Round 5: heightIn(min = …), not height(…) — the slot
                    // is the uniform floor every tile reserves, never a
                    // cap. An exact height() of two line heights is a hair
                    // short of two laid-out lines at 1.3x (font padding),
                    // so the layout collapsed to one ellipsized line and
                    // the trim below cut it to "Salaar:…" — maxLines = 2
                    // had no visible effect (round 3, record 45580590803;
                    // the Search grid's two-line titles collapse the same
                    // way at 1.3x). The min keeps rails uniform; the lines
                    // measure their natural height above it.
                    modifier = Modifier.heightIn(min = titleSlotHeight * titleMaxLines.coerceAtLeast(1)),
                )
                // DB detail, small one line: year/language or
                // match/year/type. Poster stays hero, text supports.
                // MovieBox benchmark (24 Dec 2026): Home rails are
                // poster-first — one title line, no meta text block
                // under every poster (language is the pill on the
                // art, year/rating live on Detail, season is the
                // poster pill — nothing repeats in text). The
                // For-you match % is the one meta fact a rail keeps.
                // Home v4 exact mockup meta: "2025 \u2022 Movie" /
                // "Season 5 \u2022 Series" (posterMetaLine facts only),
                // 10sp grey; match % still leads on the For-you rail.
                // Best target meta: year \u2022 Movie/Series left.
                val tileMeta = if (savedMeta) savedPosterMetaLine(post) else posterMetaLine(post, matchPercent, tileBadges)
                // Compact card (UI Lane C): a blank meta paints no
                // reserved empty line under the title — that blank
                // read as huge white empty on light cards. Saved
                // keeps its uniform two-line slot (My List grid).
                if (tileMeta.isNotBlank() || savedMeta) {
                    Text(
                        text = tileMeta.ifBlank { " " },
                        color = if (homeRailStyle) RaddMockupMuted
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        style = if (homeRailStyle) MaterialTheme.typography.labelSmall.copy(fontSize = brandSp(11), lineHeight = brandSp(14)) // approved card meta
                            else MaterialTheme.typography.labelSmall,
                        maxLines = if (savedMeta) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (savedMeta) Modifier.heightIn(min = RaddTokens.Skeleton.LineSmall * 2) else Modifier,
                    )
                }
                if (gridStyle) {
                    // Search/Browse cards name the top-billed cast
                    // (APK4684 flaw: season/movie cards showed no
                    // cast). No cast truth = no line at all (UI Lane
                    // C compact): the old reserved blank line was
                    // empty white under every cast-less card; the
                    // grid row still sizes to its tallest cell.
                    posterCastLine(post)?.let { castLine ->
                        Text(
                            text = castLine,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                progressLabel?.let { label ->
                    // Round 3 (Library): the painted line is the compact
                    // form at large font scale (see
                    // progressLabelForFontScale); the spoken sentence above
                    // keeps the full label.
                    val displayLabel = progressLabelForFontScale(
                        label,
                        LocalDensity.current.fontScale,
                    )
                    Text(
                        text = displayLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

        }
    }
}
/**
 * P1-4 (B-11): the tile's press scale — 0.96, one step deeper than the
 * shared 0.97, so the scale still reads as a secondary cue once the M3
 * ripple is the primary feedback. Other controls keep the shared token.
 */
private const val TILE_PRESS_SCALE = 0.96f

/**
 * Speed audit P0-1 (Dec 2026): tap debounce — a second tap on the same
 * tile within this window is dropped before the navigation even fires.
 * launchSingleTop in the graph is the backstop for the same route; this
 * stops the duplicate navigation work (and the duplicate Detail load)
 * from starting at all.
 */
private const val POSTER_TAP_DEBOUNCE_MS = 500L

/**
 * S2 (2027 Home fix): word-safe trim for the meta line. When the line
 * still ellipsizes, back off to the previous word boundary and strip a
 * dangling separator ("97% Match · …" → "97% Match…").
 * Mirrors the title's [UserWords.trimToWordBoundary] for the meta line —
 * except the title stub guard: a meta line's segments are not title
 * words, so "97%" is a complete segment that still trims ("97%…"),
 * never a bare stub ("The…") that keeps the layout's own cut.
 */
internal fun trimMetaLineToWordBoundary(text: String, cutIndex: Int): String {
    val trimmed = UserWords.trimToWordBoundary(text, cutIndex, stubGuard = false)
    // trimToWordBoundary appends "…" after the boundary — if the boundary
    // fell just after a separator ("97% Match · …"), drop the separator
    // first so the line never ends on a dangling "·".
    return trimmed.removeSuffix("·…").let { if (it != trimmed) "${it.trimEnd()}…" else trimmed }
}

/**
 * Round 3 (Library): the painted progress line at large font scale.
 * "S2:E5 · 23 min left" fits the tile's text column at 1.0x but
 * overflows it at 1.3x ("S2:E5 · 23 mi…"). The painted line drops the
 * lowest-priority word — "left" — so the episode scope and the minutes
 * still read in full; the spoken sentence (built from the full label)
 * still says "23 min left", so TalkBack loses nothing. A label that
 * does not end in " left" paints unchanged — the ellipsis is the
 * fallback, as before. Pure string work, like the meta helpers.
 */
internal fun progressLabelForFontScale(label: String, fontScale: Float): String =
    if (fontScale > 1.0f) label.removeSuffix(" left") else label

/**
 * The rail meta line, as one pure function so the form is assertable
 * without a layout. Video audit, refined direction (21:51 PKT 27 Nov
 * 2026): the card shows poster + title + LANGUAGE only — the line is
 * the first language the wire carries ("Hindi"), never the year, the
 * rating or the type word. Those live in the tile's spoken sentence
 * and on Detail (rating also in Search); only the painted rail line
 * loses them. A row with no language paints no meta line at all — never
 * an invented value. The wire's language column holds a list as text
 * ("Hindi + English + Japanese"), so the first item is the one glance
 * the card gets; Detail carries the full list.
 *
 * REA #2 (Netflix, Nov 2026): [matchPercent] paints first — "97% Match ·
 * Hindi" — and alone when nothing else paints ("97% Match",
 * never "97% Match · " with a dangling separator). Null means no match
 * to paint: the line is exactly as before.
 *
 * Audit 3-13 (Dec 2026): when [badges] carries a dub badge naming the
 * first language ("Hindi Dubbed" pill + "Hindi" line), the language
 * drops — the pill already says it, and the line would say it twice.
 * The match percent still paints ("97% Match"), and a dub badge naming
 * a DIFFERENT language leaves the line alone (an Urdu dub of a Hindi
 * original: the pill says Urdu, the line says Hindi — two facts, not one).
 * An Eng Sub badge names no audio language, so the line stays.
 */
/** Mockup subtitle: year · language, genre fallback, type last resort. */
internal fun homePosterMetaLine(post: Post): String {
    // A season card's meta names its season first ("Season 2 \u00b7
    // 2009 \u00b7 13 Episodes") so season cards never read as
    // duplicates of one another (APK4776, Naruto search family).
    if (post.isSeasonResult) return listOfNotNull(
        post.seasonCardLabel,
        post.seasonCardMeta.takeIf { it.isNotBlank() },
    ).joinToString(" \u00b7 ")
    // Dub/Sub truth rides the poster pill; the meta line never
    // repeats a raw language name (Japanese/Telugu/English told
    // this audience nothing). Genre, then type, is the support line.
    val second = post.genreList.firstOrNull()
        ?.trim()?.replaceFirstChar { it.uppercase() } ?: post.typeLabel
    // Home keeps ONE card per family; "5 Seasons" is the label that
    // promises the seasons inside it (a latest-season label would
    // read as if only that season exists). Tap opens Detail's
    // season rail, where every season is one tap away.
    return listOfNotNull(post.yearLabel, second, post.seasonsCountLabel)
        .joinToString(" \u00b7 ")
}

/**
 * Top two billed cast names for a Search/Browse card, or null when
 * the list wire carried no cast truth. Names arrive comma-joined;
 * duplicates and blanks are dropped, order is billing order.
 */
internal fun posterCastLine(post: Post): String? = topCastLine(post.castNames)

/**
 * Top two billed names from the wire's cast string, whatever shape the
 * scraper stored: comma, semicolon, bullet, pipe or slash separated,
 * "A and B", a bracketed/quoted list, or a "Cast:"/"Starring:" prefix.
 * The old comma-only split painted the whole glued string (or nothing
 * readable) on Search rows when the separator differed — Limrun
 * APK4761's missing cast line. Names paint as stored (lowercase
 * scraped names included; spelling is never invented), duplicates and
 * junk tokens drop, billing order holds. Pure.
 */
internal fun topCastLine(raw: String?): String? {
    val clean = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return clean
        .split(Regex("[,;\u2022|/]"))
        .flatMap { it.split(Regex("\\s+and\\s+", RegexOption.IGNORE_CASE)) }
        .map { chunk ->
            chunk.trim().trim('[', ']', '"', '\'')
                .replace(Regex("^(cast|starring|actors?)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim().trim('[', ']', '"', '\'')
        }
        .filter { name ->
            name.length in 2..40 &&
                name.split(" ").size <= 5 &&
                name.any { it.isLetter() } &&
                name.lowercase() !in setOf("unknown", "cast", "starring", "n/a", "none")
        }
        .distinctBy { it.lowercase() }
        .take(2)
        .joinToString(", ")
        .takeIf { it.isNotBlank() }
}

internal fun posterMetaLine(
    post: Post,
    matchPercent: Int? = null,
    badges: List<TileAudioBadge> = emptyList(),
): String {
    // Multimovies layout lesson (13 Dec 2026, owner order): second
    // line is year - Movie/Series ("2025 - Series"), NOT genre.
    // Match percent still leads on the For-you rail. Genre/language
    // live on Detail; the rating rides the poster pill on home rails.
    if (post.isSeasonResult) return listOfNotNull(
        post.seasonCardLabel,
        post.seasonCardMeta.takeIf { it.isNotBlank() },
    ).joinToString(" \u00b7 ")
    val match = matchPercent?.let { "$it% Match" }
    return listOfNotNull(
        match,
        post.yearLabel,
        // "5 Seasons" replaces the bare type word: it says series
        // AND how many seasons wait inside, in simple words.
        post.seasonsCountLabel ?: post.typeLabel,
    ).joinToString(" \u00b7 ")
}

/**
 * L2 (round 2): the download badge — a jade filled check in a pill, not
 * a grey icon, so a downloaded title reads as "yours, ready" at a
 * glance (the award lift). Paint-only: the tile's one spoken sentence
 * already says "downloaded".
 */
@Composable
private fun DownloadedBadge(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RaddTokens.Shape.Pill)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = RaddTokens.Space.Micro, vertical = RaddTokens.Space.Micro)
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(10.dp), // token-exempt: icon size, not spacing
        )
        Text(
            text = stringResource(R.string.poster_downloaded),
            color = MaterialTheme.colorScheme.onPrimary,
            // 9sp, no letter spacing: "Downloaded" at labelSmall
            // clipped to "Downlo", at 10sp to "Downloade", on a
            // 106dp card at 1.3x font (records 51508251463,
            // 51510578232 large-font goldens).
            style = MaterialTheme.typography.labelSmall.copy(fontSize = brandSp(11), lineHeight = brandSp(14), letterSpacing = brandSp(0)),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * F25 (Batch B): the placeholder tile as Android Studio sees it — a title
 * with no poster art, so the F6 gradient + title treatment is visible
 * without running the app. The screenshot test in ScreenSnapshotTest pins
 * the same tile in CI.
 */
@Preview(name = "Poster card placeholder", showBackground = true)
@Composable
private fun PosterCardPlaceholderPreview() {
    RaddStreamTheme {
        PosterCard(
            post = Post(
                id = 1,
                title = "Jawan",
                cleanTitle = "Jawan",
                year = 2023,
                contentType = "movie",
                posterUrl = null,
            ),
            modifier = Modifier.width(180.dp), // token-exempt: preview-only width
        )
    }
}

/** Worst-case art tries per tile: poster + up to 3 fallbacks. */
internal const val MAX_POSTER_CANDIDATES = 4

/**
 * The tile's art candidates, best first, capped: poster, backdrops,
 * hero art — usable, non-placeholder, distinct. The cap bounds the
 * retry budget (candidates x fetches) so a row filed with a dozen
 * dead backdrops cannot stall the tile through all of them. Pure.
 */
internal fun posterCandidateUrls(post: Post): List<String> =
    (listOfNotNull(post.posterUrl?.takeIf { it.isNotBlank() }) +
        post.backdropList + listOfNotNull(post.heroArtUrl)).distinct()
        .filter { isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it) }
        .take(MAX_POSTER_CANDIDATES)

/** One pill in the poster's top-start badge stack. */
internal enum class PosterBadge { Language, Premium, Downloaded }

/**
 * Top-start badge order, pure: language first on every surface,
 * then premium, then downloaded. The stack is one Column, so no
 * two pills can overlap at any font scale or card width.
 */
internal fun posterBadgeStack(
    languageShown: Boolean,
    premiumLocked: Boolean,
    isDownloaded: Boolean,
): List<PosterBadge> = listOfNotNull(
    PosterBadge.Language.takeIf { languageShown },
    PosterBadge.Premium.takeIf { premiumLocked },
    PosterBadge.Downloaded.takeIf { isDownloaded },
)

/**
 * Grid rating pill bottom inset, pure: the usual Sm (8dp), or
 * lifted above a bottom-end control (48dp remove/toggle target,
 * saved check) so the pill never paints over it.
 */
internal fun posterRatingBottomPaddingDp(hasBottomEndControl: Boolean): Int =
    if (hasBottomEndControl) 52 else 8

/** Brand view: quality badge only — internal proof words never reach Home/Search. */
internal fun cleanQualityBadge(raw: String): String? =
    raw.trim().replace(Regex("(?i)\\s*\\b(proven|verified)\\b"), "").trim().takeIf { it.isNotBlank() }

/**
 * Card pill words (owner 25 Dec): the audio name ("Hindi",
 * "Tamil", "English", "Korean Eng Sub"), or "Original" when
 * metadata is unknown — never None, never a bare Eng Sub.
 * Pure, so a test can pin it without a composition.
 */
internal fun posterLanguageBadge(
    post: Post,
    preference: CardAudioPreference = CardAudioPreference.DEFAULT,
): String = if (post.isFutureDated) "Coming soon"
    else TileAudioBadges.labelOrNull(post, preference).orEmpty()


internal fun savedPosterMetaLine(post: Post): String {
    // APK4915: two explicit lines, never a dangling separator at wrap.
    val line1 = listOfNotNull(
        post.displayRatingOrNull?.let { "★ $it" },
        post.qualityMax?.let { cleanQualityBadge(it) },
        TileAudioBadges.labelOrNull(post),
    ).joinToString(" · ")
    val line2 = listOfNotNull(
        post.yearLabel,
        post.genreList.firstOrNull(),
        post.seasonsCountEffective?.let { "S$it" },
    ).joinToString(" · ")
    return listOf(line1, line2).filter { it.isNotBlank() }.joinToString("\n")
}
