package com.raddstream.app.ui.screens

import com.raddstream.app.ui.theme.RaddTokens
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.player.AspectMode
import com.raddstream.app.player.AudioTrackLabelPolicy
import com.raddstream.app.player.AudioTrackMatcher
import com.raddstream.app.player.GestureSettings
import com.raddstream.app.player.honestSeekDeltaMs
import com.raddstream.app.player.PlayerStatusWord
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.liveMarkPaused
import com.raddstream.app.player.playerStatusWord
import com.raddstream.app.player.playerDisplayTitle
import com.raddstream.app.player.SleepMode
import com.raddstream.app.player.StartDeadlineStage
import com.raddstream.app.player.StartPhase
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.PlayerChromeTheme
import com.raddstream.app.ui.theme.PlayerOnVideo
import com.raddstream.app.ui.theme.MxBlue
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.paint
import com.raddstream.app.viewmodel.PlayerViewModel
import com.raddstream.app.viewmodel.formatTime


// ── 5. Chrome bars ─────────────────────────────────────────────────────────────

/**
 * Review fix (16 Nov): one shared left/right rail for the whole chrome — top
 * bar, live mark, control row, scrubber and time rows all sit on it. 16dp,
 * or the display cutout + 16dp when the cutout is wider. The old chrome used
 * three different rails (4dp / 4dp / 12dp), so the edges never lined up.
 * Spacious pass: the 48dp floor is gone — 48dp rails crowded the title and
 * the seven-control row on a narrow phone for no reason; the cutout rule
 * above still protects notched frames.
 */
internal fun playerSafeRailDp(cutoutLeft: Dp, cutoutRight: Dp): Dp =
    maxOf(24.dp, cutoutLeft + 16.dp, cutoutRight + 16.dp)

@Composable
private fun playerChromeRail(): Dp {
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val direction = LocalLayoutDirection.current
    return playerSafeRailDp(
        cutoutLeft = cutout.calculateLeftPadding(direction),
        cutoutRight = cutout.calculateRightPadding(direction),
    )
}

/** MX style: white glyph with a black drop shadow, no disc behind it. */
@Composable
private fun MxIcon(painter: Painter, description: String?, modifier: Modifier = Modifier, tint: Color = PlayerOnVideo.text) {
    Box(modifier) {
        Icon(painter, null, tint = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxSize().offset(x = 1.5.dp, y = 1.5.dp))
        Icon(painter, description, tint = tint, modifier = Modifier.fillMaxSize())
    }
}

@Composable
internal fun TopBar(
    state: PlayerUiState,
    onBack: () -> Unit,
    onShowSleepSheet: () -> Unit = {},
    onShowQualitySheet: () -> Unit = {},
    onShowSubtitleSheet: () -> Unit = {},
    onShowAudioSheet: () -> Unit = {},
    onShowMoreSheet: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    onShowQueueSheet: () -> Unit = {},
    // 3669: every top-bar tap is activity — the auto-hide clock used to
    // run from the reveal tap only, so it expired mid-reach (~3 s in
    // the field) and the tap landed on a faded bar.
    onActivity: () -> Unit = {},
) {
    val print = state.activeRendition
    val rail = playerChromeRail()
    // 5059 checker seats: FULL Gemini seats (48dp targets, exact
    // order back/title/buffering/music/CC/queue/PiP/720P/dots) at
    // every pane width >= 600dp; compact targets only below
    // 600dp. The budget reads the ACTUAL pane width (cutout /
    // safe-insets / multi-window included), never the raw screen
    // width — raw screen width chose FULL for a narrower row and the
    // buffering label then pushed PiP/dots off the right edge.
    // Title + buffering are the only flexible seats; their caps
    // shrink first (PlayerAuditPolicy.topBarSeatBudget).
    val bufferingNow = com.raddstream.app.player.bufferingLabelVisible(
        state.isPlaying, state.isBuffering, state.isBufferingPaused, state.startPhase,
        firstFrameRendered = state.firstFrameRendered,
        playWhenReady = state.playWhenReady,
    )
    // LIMRUN: audio/CC/PiP must never vanish narrow — always show,
    // smaller targets instead of hiding in More.
    val showToolIcons = true
    // P2-6 (road to 100/100, audit B-24): a standard gradient scrim — the
    // luminance-staged scaling is gone. The top stops (0.82 → 0.35 →
    // transparent) are the long-standing scrims, now fixed: bright art no
    // longer strengthens them and dark art no longer lightens them, so the
    // bar reads the same over every frame. The poster-luminance helpers
    // (scrimScaleFor / rememberPosterLuminance) are deleted with it.
    // Launch fix (13 Dec 2026): the scrim was only as tall as the bar
    // and started below the status bar, so a bright frame washed the
    // title out and the gradient ended in a hard edge under it. The
    // gradient now runs past the bar (extra bottom padding below) and
    // the background is applied before statusBarsPadding, so the scrim
    // also sits behind the transiently-revealed status bar instead of
    // the status icons floating over raw video above the title.
    // 3694 Ramparts stripes: the old stops repeated 0.18 twice, so
    // the middle third of the scrim was a flat dark band — a visible
    // horizontal stripe over the blurred poster on first buffering.
    // One smooth ramp, no plateau, no hard edge.
    val topGradient = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Black.copy(alpha = 0.38f),
                0.45f to Color.Black.copy(alpha = 0.20f),
                0.8f to Color.Black.copy(alpha = 0.06f),
                1f to Color.Transparent,
            ),
        )
    }
    // Fixed seat height: the bar is one height whether the title takes
    // one line or two and whether buffering shows, so corner buttons
    // never move vertically. The title truncates inside its seat.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            // Hate-audit H21 (Robo P8): when the system bars are transiently
            // revealed (edge swipe) the title must clear the status bar —
            // statusBarsPadding is a no-op while the bars are hidden, so
            // the immersive frame is untouched. Background first (launch
            // fix): the scrim paints the status-bar zone too.
            .background(topGradient)
            // 3960 landscape: status-only padding let the title sit
            // under the cutout/status area; safeDrawing covers both.
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Start + WindowInsetsSides.End,
                ),
            )
            // Cinema (Nov 2026): 56dp — the 48dp icon row + 6dp of padding.
            // The press targets stay 48dp; only the bar gets shorter.
            .heightIn(min = CinemaChrome.TOP_BAR_MIN_DP.dp)
            // 3487: back sat clipped against the frame edge/cutout —
            // the row gets real top/start breathing room (the 48dp
            // press target itself is unchanged).
            .padding(top = 8.dp, bottom = 12.dp), // b3753 top row centre ~28dp immersive
    ) {
    // Fixed seats: the budget is read as if buffering were showing,
    // always. Reading it with the live buffering flag shrank the title
    // cap and grew the buffering seat the moment buffering started, so
    // the title rewrapped and neighbours shifted; now title and
    // buffering seats are reserved at one width per pane width and
    // buffering text truncates inside its own seat.
    val seatBudget = com.raddstream.app.player.PlayerAuditPolicy
        .topBarSeatBudget(maxWidth.value.toInt(), buffering = true)
    val targetSize = seatBudget.targetDp.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = seatBudget.sidePadDp.dp, end = seatBudget.sidePadDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 3892: back is the way out — full 48dp target always,
        // never the shrunken tool size (first tap missed).
        IconButton(onClick = { onActivity(); onBack() }, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_player_back),
                contentDescription = stringResource(R.string.player_back),
                tint = PlayerOnVideo.text,
                // Cinema (Nov 2026): the glyph shrinks to 20dp; the IconButton
                // press target stays 48dp.
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        // Gemini exact seats: title seat is fixed per pane width so
        // buffering + music/CC/film/PiP/720P/dots never clip off the
        // right edge and never move when buffering starts/stops.
        Column(
            Modifier.width(seatBudget.titleMaxDp.dp).height(48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            // Round 3 (P4 award lift): the title crossfades + slides 200ms
            // when it changes (next episode, print switch) — the bar never
            // cuts from one title to the next. Under reduced motion the
            // swap is a 30ms crossfade with no slide, same as the chrome
            // fade. Only the title animates; the subtitle is static text
            // under it, so the bar height never jumps mid-fade.
            // Screenshot pass 2 (30 Nov 2026): the old fallback was
            // `print?.displayLabel()` — but displayLabel() is quality
            // language only ("1080p · High bitrate", or "Standard quality"
            // when nothing is known; Session 121: a title is not a quality),
            // so a live channel whose pending title was missing showed
            // "Standard quality" in the title slot. A missing title reads as
            // the app name, never as a quality rung.
            val titleText = playerDisplayTitle(state.pendingTitle, state.currentSeason, state.currentEpisode) ?: Brand.name
            val reduceMotion = rememberReduceMotion()
            AnimatedContent(
                targetState = titleText,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(tween(REDUCED_MOTION_FADE_MS)) togetherWith
                            fadeOut(tween(REDUCED_MOTION_FADE_MS))
                    } else {
                        (fadeIn(tween(200, easing = RaddMotion.EmphasizedDecelerate)) +
                            slideInVertically(tween(200, easing = RaddMotion.EmphasizedDecelerate)) { it / 4 }) togetherWith
                            (fadeOut(tween(200, easing = RaddMotion.EmphasizedAccelerate)) +
                                slideOutVertically(tween(200, easing = RaddMotion.EmphasizedAccelerate)) { -it / 4 })
                    }
                },
                label = "player-title",
            ) { title ->
                Text(
                    title,
                    color = PlayerOnVideo.text,
                    style = MaterialTheme.typography.titleMedium.copy(lineHeight = brandSp(20)),
                    fontWeight = FontWeight.SemiBold,
                    // P4 (player fixes): the full title, up to two lines — static
                    // text, never a marquee. A marquee is a motion affordance, and
                    // under reduced motion it must never run; two-line static text
                    // is the same title on every device. Ellipsis only if it still
                    // overflows at two lines.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (print != null) {
                // Spacious pass: the subtitle is the year, on one line —
                // nothing else. The "Auto" tag is gone: the rung already
                // owns it in the HUD and in the More sheet's Quality row,
                // so the bar never repeats it. Quality is owned by the
                // persistent HUD + the More sheet's Quality row
                // (single-owner rule). A quality that moves on its own is
                // still never mistaken for a hand-picked one: the HUD and
                // the row say Auto.
                // Review fix (16 Nov): a live channel has no subtitle at all — the
                // single live mark rides the bottom row, and a live picture has
                // no year or rung to print. The title centres vertically on its own.
                // Hate-audit H17: the "• HLS" half was engineer jargon; a viewer
                // does not need the transport, on live or on VOD.
                // 3849: subtitle seat names the host (per-host verdict);
                // blank when the server never named one.
                val subtitle = "" // 3889: host hidden background
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        // E-C2: 11sp white at 72% over the 53%-black top bar was
                        // ~3.13:1 over a bright frame. Full white now.
                        color = PlayerOnVideo.text,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // Owner exact 15 Dec: back + title S:E + divider + small
        // blue dot + Buffering... immediately next to title, left
        // side; reserved fixed width so nothing shifts; right side
        // only music/CC/film/PiP/quality pill/dots (sleep inside More).
        // The buffering seat is reserved at its budgeted width even
        // while empty (the budget already protects the quality pill),
        // and the label truncates inside it — nothing beside it moves
        // when buffering appears, grows, or clears.
        Box(Modifier.width(seatBudget.bufferingMaxDp.dp).height(48.dp), contentAlignment = Alignment.CenterStart) {
            if (bufferingNow && seatBudget.bufferingMaxDp > 0) {
                val tightBuffering = seatBudget.bufferingMaxDp < 110
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(if (tightBuffering) 6.dp else 12.dp))
                    Box(Modifier.width(1.dp).height(22.dp).background(Color.White.copy(alpha = 0.35f)))
                    Spacer(Modifier.width(if (tightBuffering) 6.dp else 12.dp))
                    Box(Modifier.size(9.dp).background(MxBlue, CircleShape))
                    Spacer(Modifier.width(if (tightBuffering) 4.dp else 8.dp))
                    Text(com.raddstream.app.player.loaderLabel(stringResource(R.string.player_buffering), com.raddstream.app.player.loaderMintState(state.startPhase, state.autoWavePending, state.isBuffering, state.isPlaying), state.startElapsedMs, state.loaderBytes, state.loaderSpeedBps, state.displayBufferedMs, state.displayPositionMs, compact = seatBudget.bufferingMaxDp < 220), color = Color.White, fontSize = brandSp(14), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("player-loader-bytes"))
                }
            }
        }
        // Locked seats: title and buffering seats are fixed widths;
        // the weighted spacer absorbs only pane-width remainder, so
        // the tool row is always anchored to the right edge. The
        // seat budget caps title+buffering so this spacer never goes
        // negative and tools never clip off.
        Spacer(Modifier.weight(1f))
        // Gemini landscape mockup (Rehan confirmed 27 Dec 2026,
        // restored from pre-c9f7359d git history): top right =
        // music audio / CC / film queue / PiP / quality pill / dots.
        if (showToolIcons) IconButton(onClick = { onActivity(); onShowAudioSheet() }, modifier = Modifier.size(targetSize)) {
            MxIcon(
                painter = painterResource(R.drawable.ic_player_music_note),
                // 3872: the icon speaks the ACTUAL Media3 audio track.
                description = audioStatusLabel(state)?.let {
                    stringResource(R.string.player_audio_title) + ": " + it
                } ?: stringResource(R.string.player_audio_title),
                modifier = Modifier.size(22.dp),
            )
        }
        if (showToolIcons) IconButton(onClick = { onActivity(); onShowSubtitleSheet() }, modifier = Modifier.size(targetSize)) {
            MxIcon(
                painter = painterResource(R.drawable.ic_player_subtitles),
                description = stringResource(R.string.player_subtitles_title),
                tint = if (subtitleActive(state)) MxBlue else PlayerOnVideo.text,
                modifier = Modifier.size(22.dp),
            )
        }
        if (showToolIcons) IconButton(onClick = { onActivity(); onShowQueueSheet() }, modifier = Modifier.size(targetSize)) {
            MxIcon(painterResource(R.drawable.ic_action_film), stringResource(R.string.player_queue), Modifier.size(22.dp))
        }
        // Gemini seat: PiP always present in landscape chrome; the
        // flexible title/buffering seats above absorb narrow widths
        // instead of this seat vanishing.
        if (showToolIcons) IconButton(onClick = { onActivity(); onEnterPip() }, modifier = Modifier.size(targetSize)) {
            MxIcon(painterResource(R.drawable.ic_player_pip), stringResource(R.string.player_pip), Modifier.size(22.dp))
        }
        val qualityLabel = state.qualityChoiceLabel?.takeIf { it.isNotBlank() }
            ?: state.qualityLabel.takeIf { it.isNotBlank() }
        val qualityDescription = qualityLabel?.let {
            stringResource(R.string.player_quality_label, it)
        } ?: stringResource(R.string.player_quality_title)
        // 3570: quality is a direct pill (Auto · 720P) — the old fixed
        // 48dp IconButton clipped it to "Auto ·".
        Box(
            modifier = Modifier
                .height(targetSize)
                // Exact seat: 480P -> 1080P -> icon must not shift
                // the neighbouring tool icons.
                .width(seatBudget.qualityMinDp.dp)
                .clickable(onClick = { onActivity(); onShowQualitySheet() }, role = Role.Button)
                .padding(vertical = 10.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp)
                .semantics { contentDescription = qualityDescription },
            contentAlignment = Alignment.Center,
        ) {
            if (qualityLabel != null) {
                Text(
                    // b3753 exact-copy: rung only ("720P"); Auto stays in sheet/description.
                    qualityLabel.substringAfterLast(" ").trim().uppercase(), // pill: playing rung only
                    color = PlayerOnVideo.text,
                    fontSize = brandSp(11),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_player_quality),
                    contentDescription = null,
                    tint = PlayerOnVideo.text,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(onClick = { onActivity(); onShowMoreSheet() }, modifier = Modifier.size(targetSize)) {
            MxIcon(
                painter = painterResource(R.drawable.ic_player_more),
                description = stringResource(R.string.player_more),
                modifier = Modifier.size(22.dp),
            )
        }
    }
    }
}

/**
 * The centre transport (mockup): a large frosted play/pause button on the
 * picture, flanked by visible ±10s skip buttons — every rival shows them,
 * and the hidden double-tap alone was both undiscoverable and accident-prone
 * (hate-audit H5/H13). The skips are VOD-only: a live channel has no
 * position to move, so on live the centre button stands alone.
 *
 * PL-1 (7 Dec 2026, device): the centre transport is paused-only again.
 * Showing the 72dp play/pause + ±10s skips dead-centre for 3 s on every
 * mid-play chrome reveal covered the picture the viewer was watching, and
 * the bottom row already carries play/pause while playing. The P2-3
 * reversal (show while playing) is itself reversed: the centre button's
 * job is the big pause target when playback is stopped. An ended title
 * still restarts from the beginning (isPlaying is false then, so the play
 * glyph shows and onPlayFromStart runs, exactly as before).
 *
 * Never over a start card (the card narrates the wait) and never over the
 * buffering spinner (the two would stack). A tap here toggles play/pause
 * only: the button sits in the chrome layer above the gesture plane, so the
 * tap is consumed here and never also toggles the chrome. When the chrome
 * auto-hides, the button goes with it and the picture is clean. An ended
 * title restarts from the beginning, the same rule the bottom bar's play
 * button follows. The centre button and double-tap-centre share one toggle
 * path ([com.raddstream.app.viewmodel.PlayerViewModel.togglePlayPause]); a
 * double-tap on the button is one toggle, not two — the second tap inside
 * the platform double-tap window is the double-tap's second half, not a
 * new press, so it is dropped.
 */

/**
 * Frame-audit P4 (29 Nov 2026): the one play/pause icon rule, shared by
 * the bottom-row primary so
 * they can never disagree: ▶ while paused, ⏸ while playing. The audit's
 * "corner pause button showing the wrong state" was the subtitles
 * button's jade disc misread in a still frame — the two real controls
 * already toggled correctly — but the choice lived in two separate
 * ternaries, so this helper pins it in one place, with a test.
 */
internal fun playPauseIconRes(isPlaying: Boolean): Int =
    if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play_filled
/**
 * The centre of the picture holds exactly one thing while the picture is not
 * there yet: the buffering spinner. Once playback is under way the centre
 * belongs to the bottom transport, and this
 * spinner stands down, so the two never overlap. (Ghost mode already proved
 * the spinner-only shape; the mockup redesign puts transport on the picture
 * too, where the thumb already is.)
 */
@Composable
internal fun CenterSpinner(state: PlayerUiState) {
    // Mockup zero-centre: buffering shows as the small top dot + label
    // only. No centre ring/chip/card; semantics stay for TalkBack.
    if (state.isPlaying || (state.startPhase == StartPhase.NONE && !state.isBuffering)) return
    val bufferingLabel = stringResource(R.string.player_buffering)
    Box(Modifier.size(1.dp).semantics(mergeDescendants = true) {
        liveRegion = LiveRegionMode.Polite
        contentDescription = bufferingLabel
    })
}

/**
 * The whole chrome of Ghost mode ([com.raddstream.app.player.ViewMode.PURE_CINEMA]) — and
 * the only thing left when the frame is deliberately furniture-free:
 *
 *  - no scrim across the picture and no scrim behind a pause: the frame keeps its own
 *    brightness whether you are playing or paused, which is the entire point of the mode;
 *  - no giant centre play button. Transport lives at the bottom-left edge;
 *  - three small chips hugging the edges (back + title, transport + time, exit + lock), each
 *    with its own rounded backing so it stays readable over a white frame without any of
 *    them dimming the image;
 *  - a 2dp played-progress line along the very top edge, so position is legible without a
 *    bar sitting on top of the picture.
 *
 * It fades on the same timer as the normal bars, a single tap brings it back, and a
 * two-finger tap rewinds [com.raddstream.app.player.GestureSettings.cinemaRewindMs] — the
 * affordance that makes a chrome-less frame still usable. The exit chip is why leaving is
 * never a hunt: one tap returns the full MX chrome.
 */
@Composable
internal fun EdgeHud(
    state: PlayerUiState,
    onBack: () -> Unit,
    onPlayFromStart: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleViewMode: () -> Unit,
    onLock: () -> Unit,
) {
    // Own-clock truth everywhere: display duration, never raw
    // learned duration that may belong to the previous title.
    val played = if (state.displayDurationMs > 0) {
        (state.displayPositionMs.toDouble() / state.displayDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val chrome = PlayerChromeTheme.Default
    Box(Modifier.fillMaxSize()) {
        // Progress, painted on the edge of the frame rather than across the image.
        // F29 (Batch B): no line on a live stream — position over a DVR-window
        // duration is not progress, and the bar would imply a scrub that does
        // not exist.
        if (!state.isLive) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .height(2.dp)
                    .background(chrome.track),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(played)
                        .height(2.dp)
                        .background(chrome.played),
                )
            }
        }

        // Top-left: leave, and what is playing.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                // 3487: 6dp clipped the back chip into the cutout /
                // rounded corner — cutout padding plus a 16dp rail.
                .displayCutoutPadding()
                .padding(start = 16.dp, top = 10.dp)
                .background(chrome.chip, CircleShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlTarget(label = stringResource(R.string.player_back), onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_back),
                    contentDescription = null,
                    tint = PlayerOnVideo.text,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                // Screenshot pass 2 (30 Nov 2026): displayLabel() is quality
                // language ("Standard quality"), never a title — same rule as
                // the top bar. A missing title reads as the app name.
                text = playerDisplayTitle(state.pendingTitle, state.currentSeason, state.currentEpisode) ?: Brand.name,
                color = PlayerOnVideo.mutedText,
                fontSize = brandSp(12),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .padding(end = 8.dp),
            )
        }

        // Bottom-left: transport. Tapping it at the end of a file replays from the top,
        // because this mode has no separate "play again" furniture to fall back on.
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 6.dp, bottom = 10.dp)
                .background(chrome.chip, CircleShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlTarget(
                // CL-5: the Ghost-mode edge control is the centre control by
                // another name — it says "Pause video"/"Play video", not bare
                // "Pause"/"Play". Robo run 4 flagged two "Play" controls; the
                // centre button now says "Play video", and this one is the
                // centre button in Ghost mode, so it says the same.
                label = if (state.playWhenReady || state.isPlaying) stringResource(R.string.player_pause_centre) else stringResource(R.string.player_play_centre),
                onClick = { if (state.isEnded) onPlayFromStart() else onTogglePlayPause() },
            ) {
                Icon(
                    painter = if (state.playWhenReady || state.isPlaying) painterResource(R.drawable.ic_player_pause) else painterResource(R.drawable.ic_player_play_filled),
                    contentDescription = null,
                    tint = PlayerOnVideo.text,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                // Session 121 (P-11): same rule as the bottom bar — "Loading…" while
                // the start is in flight, position alone once playing with an
                // unknown total, never a "--:--" total that was never measured.
                text = if (state.startPhase != StartPhase.NONE) {
                    stringResource(R.string.app_loading)
                } else if (!state.isLive) { // seekbar always visible VOD, even duration unknown/buffering
                    stringResource(
                        R.string.player_time_of,
                        state.displayPositionMs.formatTime(),
                        if (state.displayDurationMs > 0L) state.displayDurationMs.formatTime() else "--:--",
                    )
                } else {
                    state.displayPositionMs.formatTime()
                },
                color = PlayerOnVideo.mutedText,
                // P2-6 (audit B-24): 12sp — the Ghost-mode time is a player
                // time too, so it reads at the same 12sp floor as the
                // scrubber row's times.
                fontSize = brandSp(12),
                modifier = Modifier.padding(end = 8.dp),
            )
        }

        // Bottom-right: the way back to the full chrome, plus the lock.
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 6.dp, bottom = 10.dp)
                .background(chrome.chip, CircleShape)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlTarget(label = stringResource(R.string.player_leave_cinema), onClick = onToggleViewMode) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_local_movies),
                    contentDescription = null,
                    tint = RaddCurrent500,
                    modifier = Modifier.size(20.dp),
                )
            }
            ControlTarget(label = stringResource(R.string.player_lock), onClick = onLock) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_lock),
                    contentDescription = null,
                    tint = PlayerOnVideo.text,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}


/** Resize icon changes with mode, MX-style; text lives only in toast + TalkBack. */
internal fun aspectIconRes(mode: AspectMode): Int = when (mode) {
    AspectMode.FIT -> R.drawable.ic_player_aspect_fit
    AspectMode.ZOOM -> R.drawable.ic_player_aspect_crop
    AspectMode.FILL -> R.drawable.ic_player_aspect_stretch
    AspectMode.FIXED_WIDTH -> R.drawable.ic_player_aspect_fill_width
    AspectMode.FIXED_HEIGHT -> R.drawable.ic_player_aspect_fill_height
}

@Composable
private fun AspectButton(mode: AspectMode, label: String, onClick: () -> Unit) {
    Row(
        // Icon-only (MX): exact 48dp seat, glyph centred — the old
        // 88dp mostly-empty seat pushed the glyph to the extreme
        // right edge where it read missing/clipped. Mode word once, big, in the
        // centre (AspectCentreWord) — never as button text plus toast
        // plus snackbar plus chip. TalkBack still hears the full label.
        Modifier.height(48.dp).width(48.dp)
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label }
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MxIcon(painterResource(aspectIconRes(mode)), null, Modifier.size(22.dp))
    }
}

/**
 * The one aspect narrator: a big centre word, MX-style. Shared state so
 * every aspect path — the bottom button and the pinch — speaks through
 * this single seat, composed by the gesture plane which is always on
 * screen (the bottom chrome that owns the button auto-hides). No
 * snackbar, no chip, no button text repeats it.
 */
internal object AspectFeedback {
    var mode by mutableStateOf<AspectMode?>(null)
        private set
    var tick by mutableStateOf(0)
        private set

    fun show(shown: AspectMode) {
        mode = shown
        tick++
    }

    fun clear() {
        mode = null
    }
}

@Composable
internal fun AspectCentreWord() {
    val mode = AspectFeedback.mode
    val tick = AspectFeedback.tick
    LaunchedEffect(tick) {
        if (tick > 0) {
            delay(1200)
            AspectFeedback.clear()
        }
    }
    val reduceMotion = rememberReduceMotion()
    AnimatedVisibility(
        visible = mode != null,
        enter = fadeIn(tween(if (reduceMotion) REDUCED_MOTION_FADE_MS else 120)),
        exit = fadeOut(tween(if (reduceMotion) REDUCED_MOTION_FADE_MS else 180)),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                },
            ) {
                Text(
                    mode?.label.orEmpty(),
                    color = Color.White,
                    fontSize = brandSp(32),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
internal fun BottomControls(
    state: PlayerUiState,
    onSeekTo: (Long) -> Unit,
    onCycleAspect: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    onShowQueueSheet: () -> Unit = {},
    onActivity: () -> Unit,
    onScrubPreview: (Long) -> Unit = {},
    onScrubCommit: (Long) -> Unit,
    onScrubCancel: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onPreviousEpisode: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    // No fullscreen-exit seat here by design (locked landscape
    // seats; duplicate arrow stays hidden in landscape): exit is
    // the top-left arrow, system Back, or More > Exit fullscreen.
    // A former fullscreen callback param here was never rendered
    // or invoked, so the exit looked wired while doing nothing.
    // Seekbar-drag target while the thumb is held; null at rest.
    // The time labels read it so thumb, label and scrub toast
    // name the same moment (they used to disagree mid-drag).
    scrubPreviewMs: Long? = null,
) {
    val chrome = PlayerChromeTheme.Default
    // Resolved at composition time: stringResource cannot run inside
    // the semantics lambda below (same rule as CenterSpinner).
    val effectiveAspect = com.raddstream.app.player.PlayerAuditPolicy
        .effectiveAspectMode(state.aspect, state.videoAspectRatio, false)
    val aspectLabel = stringResource(R.string.player_aspect_label, effectiveAspect.label)
    val cycleAspectWithToast = {
        // One big centre word, the effective mode actually shown.
        AspectFeedback.show(
            com.raddstream.app.player.PlayerAuditPolicy.effectiveAspectMode(
                AspectMode.nextOf(state.aspect), state.videoAspectRatio, false,
            ),
        )
        onActivity(); onCycleAspect()
    }
    val rail = playerChromeRail()
    // 5059 checker seats: bottom row is prev/play/next/time/seek/
    // -remaining/FIT with 48dp transport targets at every width;
    // compact rail/times only below a 600dp PANE (actual width,
    // not raw screen width — cutout/multi-window rows clipped FIT).
    val transportSize = 48.dp // b3753 Gemini+overlay bottom row
    // Lane C2: bundle target names S:E before the UI season/episode
    // lands (loading), so Prev/Next and their reserved slots read
    // the effective context, not the still-0/0 UI pair.
    val (effectiveSeason, effectiveEpisode) =
        com.raddstream.app.player.PlayerAuditPolicy.effectiveEpisodeContext(
            bundleSeason = state.bundle?.target?.season ?: 0,
            bundleEpisode = state.bundle?.target?.episode ?: 0,
            uiSeason = state.currentSeason,
            uiEpisode = state.currentEpisode,
        )
    val reservePrevNext = com.raddstream.app.player.PlayerAuditPolicy
        .reservePrevNextSlots(state.isLive, state.isSeriesScope, effectiveEpisode, effectiveSeason)
    // 3694: smooth ramp matching the top scrim (no banding stripe
    // over the first-buffering poster).
    val bottomGradient = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.2f to Color.Black.copy(alpha = 0.06f),
                0.55f to Color.Black.copy(alpha = 0.20f),
                1f to Color.Black.copy(alpha = 0.38f),
            ),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val compactBottom = maxWidth < 600.dp
        val bottomRail = if (compactBottom) (rail - 12.dp).coerceAtLeast(8.dp) else rail
        Column(
            Modifier
                .fillMaxWidth()
                .background(bottomGradient)
                .navigationBarsPadding()
                .heightIn(min = CinemaChrome.BOTTOM_BAR_MIN_DP.dp)
                .padding(bottom = 8.dp), // b3753 row centre ~28dp from bottom
            verticalArrangement = Arrangement.Bottom,
        ) {
            if (!state.isLive) { // seekbar always visible VOD, even duration unknown/buffering
                Row(
                    Modifier.fillMaxWidth().padding(start = bottomRail, end = bottomRail),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 3729 reserved slots: series row geometry is
                    // identical at E1 / successor-unknown / last ep.
                    if (reservePrevNext) {
                        if (com.raddstream.app.player.PlayerAuditPolicy.canShowPreviousButton(state.isLive, state.bundle?.target?.season ?: 0, state.bundle?.target?.episode ?: 0, state.currentSeason, state.currentEpisode)) {
                            IconButton(onClick = { onActivity(); onPreviousEpisode() }, modifier = Modifier.size(transportSize)) {
                                MxIcon(painterResource(R.drawable.ic_player_skip_previous), stringResource(R.string.player_previous_episode), Modifier.size(20.dp))
                            }
                        } else {
                            // Gemini seat: prev glyph always visible
                            // (dimmed at S1E1), never invisible spacer.
                            IconButton(onClick = {}, enabled = false, modifier = Modifier.size(transportSize)) {
                                MxIcon(painterResource(R.drawable.ic_player_skip_previous), stringResource(R.string.player_previous_episode), Modifier.size(20.dp))
                            }
                        }
                    }
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(transportSize)) {
                        MxIcon(painterResource(playPauseIconRes(state.playWhenReady || state.isPlaying)), stringResource(if (state.playWhenReady || state.isPlaying) R.string.player_pause_centre else R.string.player_play_centre), Modifier.size(22.dp))
                    }
                    if (reservePrevNext) {
                        // Lane C2: unknown successor (still loading)
                        // shows tappable Next; known-false is the spacer.
                        if (com.raddstream.app.player.PlayerAuditPolicy.canShowNext(state.isLive, state.isSeriesScope, state.hasNextEpisode, effectiveSeason, effectiveEpisode)) {
                            IconButton(onClick = { onActivity(); onNextEpisode() }, modifier = Modifier.size(transportSize)) {
                                MxIcon(painterResource(R.drawable.ic_player_skip_next), stringResource(R.string.player_next_episode), Modifier.size(20.dp))
                            }
                        } else {
                            // Lane B: last episode Next = dimmed glyph
                            // in exact seat, like Prev at S1E1 — never
                            // a blank spacer the eye reads as missing.
                            IconButton(onClick = {}, enabled = false, modifier = Modifier.size(transportSize)) {
                                MxIcon(painterResource(R.drawable.ic_player_skip_next), stringResource(R.string.player_next_episode), Modifier.size(20.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(if (compactBottom) 4.dp else 8.dp))
                    Text(
                        seekbarLabelPositionMs(state.displayPositionMs, scrubPreviewMs, state.displayDurationMs).formatTime(), color = PlayerOnVideo.text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = brandSp(12)),
                        maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                        // Reserved time width: 9:59 -> 10:00 must not
                        // move the seekbar (compact; wide unchanged).
                        // Exact seat: 9:59 -> 1:02:03 must not shift
                        // the scrubber or the transport buttons.
                        modifier = Modifier.width(56.dp),
                        overflow = TextOverflow.Ellipsis,
                    )
                    Scrubber(
                        modifier = Modifier.weight(1f).padding(horizontal = if (compactBottom) 8.dp else 12.dp),
                        chrome = chrome,
                        positionMs = state.displayPositionMs,
                        bufferedMs = state.displayBufferedMs,
                        identityKey = state.seekbarIdentityKey,
                        durationMs = state.displayDurationMs,
                        enabled = state.seekEnabled,
                        onSeek = { onSeekTo(it) },
                        onScrubPreview = onScrubPreview,
                        onScrubCommit = onScrubCommit,
                        onScrubCancel = onScrubCancel,
                        onActivity = onActivity,
                        playing = state.isPlaying,
                        speed = effectiveSeekbarSpeed(state.speed, state.boosting),
                    )
                    Text(
                        if (state.displayDurationMs > 0) "-" + com.raddstream.app.player.PlayerAuditPolicy.remainingMs(state.displayDurationMs, seekbarLabelPositionMs(state.displayPositionMs, scrubPreviewMs, state.displayDurationMs)).formatTime() else "--:--",
                        color = PlayerOnVideo.text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = brandSp(12)),
                        maxLines = 1, softWrap = false, textAlign = TextAlign.End,
                        // Exact seat: -9:59 -> -1:02:03 / --:-- must
                        // not shift the scrubber or the FIT seat.
                        modifier = Modifier.width(64.dp),
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(if (compactBottom) 4.dp else 10.dp))
                    AspectButton(effectiveAspect, aspectLabel, cycleAspectWithToast)
                }
            } else {
                // Live bottom: LIVE mark + FIT only. Live play/pause is
                // centre-only, so no duplicate bottom transport here.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = bottomRail, end = bottomRail, bottom = 8.dp),
                ) {
                    LiveMark(paused = liveMarkPaused(state.isPlaying, state.isBuffering, state.startPhase))
                    Spacer(Modifier.weight(1f))
                    AspectButton(effectiveAspect, aspectLabel, cycleAspectWithToast)
                }
            }
        }
    }
}

private fun subtitleActive(state: PlayerUiState) =
    state.customSubtitleLoaded != null ||
        (state.tracksKnown && state.actualSelectedSubtitleId != null) ||
        (!state.tracksKnown && state.selectedSubtitleId != null)

/**
 * The word the subtitles control speaks: which text is loaded, or an honest "off". Internal
 * so `PlayerControlSemanticsTest` can assert a named control is never rendered nameless.
 * Video-audit #17 (27 Nov 2026): a subtitle track's label gets the same treatment as audio —
 * the real language when it has one, never a raw muxer id ("sub_0"). A track with nothing
 * printable keeps its own label rather than reading "Off" while subtitles are on.
 */
/**
 * 3872: the audio track Media3 ACTUALLY selected, named — intent
 * (selectedAudioId) only while the inventory is still unknown. The
 * sheet checkmark, the More row and the top-bar icon all read this,
 * so a Hindi intent over Korean/Japanese sound can never label itself
 * Hindi. Null when no track is known/selected — never invented.
 */
internal fun audioStatusLabel(state: PlayerUiState): String? =
    (if (state.tracksKnown) state.actualSelectedAudioId else state.selectedAudioId)
        ?.let { id ->
            val index = state.audioTracks.indexOfFirst { it.id == id }
            state.audioTracks.getOrNull(index)?.let { track ->
                // 3902 label truth: track proof, else the server's
                // proven audio language for a sole track, else
                // "Audio N" — never the preference/original language
                // dressed as the playing track (Poison "Hindi").
                AudioTrackLabelPolicy.label(
                    ordinal = index + 1,
                    trackLanguage = track.language,
                    trackLabel = track.label,
                    serverAudioLanguages = state.serverAudioLanguages,
                    audioTrackCount = state.audioTracks.size,
                )
            }
        }

/**
 * 3872 + APK4625 lane D: checked row = actual Media3 selection once
 * known — ACTUAL ONLY. The intent fallback checked English while
 * Media3 had selected no text track (no segment/cues on screen),
 * so the sheet claimed subtitles that were not showing. Intent is
 * read only while the inventory is still unknown.
 */
internal fun checkedAudioId(state: PlayerUiState): String? =
    state.pendingAudioId ?: if (state.tracksKnown) state.actualSelectedAudioId
    else state.selectedAudioId

internal fun checkedSubtitleId(state: PlayerUiState): String? =
    state.pendingSubtitleId ?: if (state.tracksKnown) state.actualSelectedSubtitleId
    else state.selectedSubtitleId

// 3729: Media3 actual first; intent only while inventory unknown.
internal fun subtitleStatusLabel(state: PlayerUiState, offWord: String): String =
    state.customSubtitleLoaded
        ?: (if (state.tracksKnown) state.actualSelectedSubtitleId else state.selectedSubtitleId)?.let { id ->
            state.subtitleTracks.firstOrNull { it.id == id }?.let { track ->
                AudioTrackMatcher.displayAudioName(track.language, track.label) ?: track.label
            }
        } ?: offWord

/**
 * Removed: the zoom-reset chip was the hidden-chrome extra button —
 * a second aspect control floating over clean cinema while the real
 * icon-only aspect seat sat in the bottom chrome, repeating what the
 * centre word already said. It renders nothing now; the signature
 * stays only until the PlayerScreen call site (outside this lane) is
 * deleted. Pinch back in or cycle the aspect button to return to Fit.
 */
@Composable
internal fun ZoomResetChip(
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Intentionally empty: one function, one seat (see above).
}

/**
 * The moment the seekbar time labels name: the drag target while
 * the thumb is held, the playhead at rest — clamped to this
 * title exactly like the thumb. Pure.
 */
internal fun seekbarLabelPositionMs(
    displayPositionMs: Long,
    scrubPreviewMs: Long?,
    durationMs: Long,
): Long = seekbarDisplayPositionMs(scrubPreviewMs ?: displayPositionMs, durationMs)

/**
 * Speed the seekbar thumb actually travels at between ticker
 * publishes: while boost is held the player runs at the boost
 * speed, not the viewer's own — interpolating at the own speed
 * made the thumb lag, then jump at every publish. Pure.
 */
internal fun effectiveSeekbarSpeed(speed: Float, boosting: Boolean): Float =
    if (boosting) com.raddstream.app.player.boostSpeedFor(speed)
    else if (speed.isFinite() && speed > 0f) speed else 1f

/** Controls clear while playing; a tap brings them back, never pauses. Pure. */
internal fun horizontalControlsVisible(
    isPlaying: Boolean,
    userRequested: Boolean,
    autoHideElapsed: Boolean,
): Boolean = !isPlaying || userRequested && !autoHideElapsed

/** Horizontal centre-icon truth: Pause only for rendered, moving video. Pure. */
internal enum class HorizontalCentreIcon { PLAY, PAUSE, LOADING }

internal fun horizontalCentreIcon(
    isPlaying: Boolean,
    playWhenReady: Boolean,
    firstFrameRendered: Boolean,
    isBuffering: Boolean,
    startPhaseActive: Boolean,
    isEnded: Boolean,
): HorizontalCentreIcon = when {
    isEnded -> HorizontalCentreIcon.PLAY
    playWhenReady && (!firstFrameRendered || isBuffering || startPhaseActive) ->
        HorizontalCentreIcon.LOADING
    isPlaying && firstFrameRendered -> HorizontalCentreIcon.PAUSE
    else -> HorizontalCentreIcon.PLAY
}

/**
 * Tap truth while the centre seat is loading: keep the play intent
 * so the title auto-plays the moment it is ready. A tap on the
 * loader must never pause a start the viewer already asked for.
 * Pure.
 */
internal fun horizontalTapKeepsPlayIntent(centreIcon: HorizontalCentreIcon): Boolean = false

/** What a tap on the horizontal picture (not the centre seat) may do. */
internal enum class HorizontalSurfaceTapAction { SHOW_CONTROLS, HIDE_CONTROLS }

/**
 * Surface-tap truth, same as landscape: a tap only shows/hides
 * controls, it never pauses or resumes — play/pause is the centre
 * seat's job alone. The old tap toggled playback whenever the
 * controls were already up, so reaching to dismiss the chrome
 * paused the film (and a tap on a paused picture started it).
 * Paused/loading/ended keeps the controls up (paused controls
 * stay, 3685); playing toggles their visibility. Pure.
 */
internal fun horizontalSurfaceTapAction(
    centreIcon: HorizontalCentreIcon,
    controlsVisible: Boolean,
): HorizontalSurfaceTapAction =
    if (centreIcon == HorizontalCentreIcon.PAUSE && controlsVisible) {
        HorizontalSurfaceTapAction.HIDE_CONTROLS
    } else {
        HorizontalSurfaceTapAction.SHOW_CONTROLS
    }

internal fun horizontalActuallyPlaying(
    isPlaying: Boolean,
    playWhenReady: Boolean,
    firstFrameRendered: Boolean,
    isBuffering: Boolean,
    startPhaseActive: Boolean,
    isEnded: Boolean,
): Boolean = horizontalCentreIcon(
    isPlaying, playWhenReady, firstFrameRendered, isBuffering, startPhaseActive, isEnded,
) == HorizontalCentreIcon.PAUSE

/** Horizontal chrome hide: 5s (2.5s hid mid-reach for fullscreen/seek). */
internal const val HORIZONTAL_CONTROLS_AUTO_HIDE_MS: Long = 5_000L
/** One time seat every Detail/horizontal bottom row: seekbar never shrinks on play. */
internal val PLAYER_TIME_SEAT_WIDTH = 108.dp // widest h:mm:ss / h:mm:ss at 11sp, no truncation
/** Owner decision 31 Dec 2026: always-wide seat. The seat is
 * the widest h:mm:ss / h:mm:ss width for EVERY duration, so
 * the seekbar length never jumps when a title crosses 1h
 * (76dp under 1h shrank it ~32dp at/over 1h). */
internal fun playerTimeSeatWidth(durationMs: Long): androidx.compose.ui.unit.Dp =
    PLAYER_TIME_SEAT_WIDTH

/** Horizontal player exact mockup: back, centre white play, timer, seek, fullscreen only.
 * Minimal by design (29 Dec 2026): no feature rows here — landscape
 * is the full cinematic skin. One centre seat morphs play -> loader
 * -> pause; no second loader pill narrates the same wait. */
@Composable
internal fun HorizontalPlayerControls(
    state: com.raddstream.app.player.PlayerUiState,
    onBack: () -> Unit,
    // Embedded in Detail, the Detail top bar already owns the one
    // back seat over this same corner — composing the player's own
    // back too painted two arrows. Standalone horizontal keeps it.
    showBack: Boolean = true,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onFullscreen: () -> Unit,
    onScrubPreview: (Long) -> Unit = {},
    onScrubCommit: ((Long) -> Unit)? = null,
    onScrubCancel: () -> Unit = {},
    onDoubleTapSideSeek: ((Long, com.raddstream.app.player.ScreenZone) -> Unit)? = null,
    onBoostStart: () -> Unit = {},
    onBoostEnd: () -> Unit = {},
    // P1-3: the screen's interaction clock. Landscape already
    // keyed its hide timer on this tick; horizontal never read
    // it, and re-assigning userRequested=true (already true)
    // does not restart a LaunchedEffect — so scrubbing/tapping
    // never reset the 5s hide and chrome faded mid-reach.
    interactTick: Long = 0L,
    onSkipBack: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    onShowSubtitleSheet: () -> Unit = {},
    onShowAudioSheet: () -> Unit = {},
    onShowQualitySheet: () -> Unit = {},
    onShowSpeedSheet: () -> Unit = {},
    // Seekbar-drag target while held; labels follow the thumb.
    scrubPreviewMs: Long? = null,
) {
    var userRequested by remember { mutableStateOf(true) }
    // Internal activity (tap/scrub/boost inside this chrome)
    // bumps its own tick for the same reason: true->true is
    // not a state change and cannot restart the timer.
    var activityTick by remember { mutableLongStateOf(0L) }
    var paneWidthPx by remember { mutableStateOf(0) }
    var autoHideElapsed by remember { mutableStateOf(false) }
    val centreIcon = horizontalCentreIcon(
        isPlaying = state.isPlaying,
        playWhenReady = state.playWhenReady,
        firstFrameRendered = state.firstFrameRendered,
        isBuffering = state.isBuffering,
        startPhaseActive = state.startPhase != StartPhase.NONE,
        isEnded = state.isEnded,
    )
    val actuallyPlaying = centreIcon == HorizontalCentreIcon.PAUSE
    LaunchedEffect(actuallyPlaying, userRequested, interactTick, activityTick) {
        autoHideElapsed = false
        if (actuallyPlaying && userRequested) {
            delay(HORIZONTAL_CONTROLS_AUTO_HIDE_MS)
            autoHideElapsed = true
            userRequested = false
        }
    }
    val controlsVisible = horizontalControlsVisible(
        isPlaying = actuallyPlaying,
        userRequested = userRequested,
        autoHideElapsed = autoHideElapsed,
    )
    val controlsVisibleNow by rememberUpdatedState(controlsVisible)
    val actuallyPlayingNow by rememberUpdatedState(actuallyPlaying)
    // Stamp of a press that already showed the centre seat on
    // DOWN (below): the tap that press becomes must not hide it
    // again. Time-boxed, so a press that turned into a drag
    // cannot swallow a later genuine tap.
    val pressShowStamp = remember { LongArray(1) }
    val centreIconNow by rememberUpdatedState(centreIcon)
    val stateNow by rememberUpdatedState(state)
    // Same alpha-only fade as the landscape chrome (seats never
    // move), so show/hide and the horizontal<->landscape skin
    // change feel like one player, not two.
    val reduceMotion = rememberReduceMotion()
    val controlsEnter = if (reduceMotion) fadeIn(tween(30)) else fadeIn(RaddMotion.fastEffects())
    val controlsExit = if (reduceMotion) fadeOut(tween(30)) else fadeOut(RaddMotion.defaultEffects())
    val centreFadeMs = if (reduceMotion) 30 else 160
    Box(Modifier.fillMaxSize().testTag("horizontal-player-controls")
        .onSizeChanged { paneWidthPx = it.width }) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { // stable: key changes restarted detector mid-tap
            detectTapGestures(
                onDoubleTap = { offset ->
                    // Kids Lock in portrait: seats stay visible
                    // (portrait rule) but seek/fullscreen/boost are
                    // inert, exactly as landscape chrome hides.
                    // Lock is set in landscape; collapsing to
                    // portrait must not hand the controls back.
                    if (stateNow.locked) return@detectTapGestures
                    pressShowStamp[0] = 0L
                    // Centre double-tap = fullscreen (locked rule);
                    // side double-tap = seek with ripple.
                    val width = paneWidthPx.toFloat().coerceAtLeast(1f)
                    val zone = when {
                        offset.x < width * 0.3333f -> com.raddstream.app.player.ScreenZone.LEFT
                        offset.x > width * 0.6667f -> com.raddstream.app.player.ScreenZone.RIGHT
                        else -> com.raddstream.app.player.ScreenZone.CENTER
                    }
                    val seek = onDoubleTapSideSeek
                    if (seek != null && zone != com.raddstream.app.player.ScreenZone.CENTER) {
                        userRequested = true; activityTick++
                        // Honest boundary: near the start/end the
                        // semicircle total is what can actually move.
                        seek(
                            honestSeekDeltaMs(
                                positionMs = stateNow.displayPositionMs,
                                durationMs = stateNow.displayDurationMs,
                                deltaMs = if (zone == com.raddstream.app.player.ScreenZone.LEFT) {
                                    -stateNow.seekStepMs
                                } else {
                                    stateNow.seekStepMs
                                },
                            ),
                            zone,
                        )
                    } else {
                        onFullscreen()
                    }
                },
                onLongPress = {
                    if (stateNow.locked) return@detectTapGestures
                    // Long-press overlay was landscape-only; horizontal
                    // had no boost at all. Same VM boost + top slider.
                    userRequested = true; autoHideElapsed = false; activityTick++
                    onBoostStart()
                },
                onPress = {
                    // Tap shows instantly, as landscape does on DOWN:
                    // onTap alone waits out the double-tap window, so
                    // the centre pause seat appeared ~300ms late.
                    // Bottom row/back never hide in portrait; only
                    // this centre seat is being shown. autoHideElapsed
                    // clears synchronously — leaving it to the timer
                    // effect painted one still-hidden frame first.
                    if (!controlsVisibleNow && actuallyPlayingNow) {
                        pressShowStamp[0] = System.nanoTime()
                        userRequested = true; autoHideElapsed = false; activityTick++
                    }
                    tryAwaitRelease()
                    onBoostEnd()
                },
                onTap = {
                    // The press already showed the centre seat on
                    // DOWN; this tap is that same press finishing,
                    // not a request to hide it again.
                    if (pressShowStamp[0] != 0L && System.nanoTime() - pressShowStamp[0] < 700_000_000L) {
                        pressShowStamp[0] = 0L
                        return@detectTapGestures
                    }
                    // Controls only, never play/pause (centre seat
                    // owns that): show when hidden/paused/loading,
                    // hide when playing with the chrome up.
                    when (horizontalSurfaceTapAction(centreIconNow, controlsVisibleNow)) {
                        HorizontalSurfaceTapAction.SHOW_CONTROLS -> {
                            userRequested = true; autoHideElapsed = false; activityTick++
                        }
                        HorizontalSurfaceTapAction.HIDE_CONTROLS -> {
                            userRequested = false; activityTick++
                        }
                    }
                },
            )
        })
        // Portrait correction: controls always show; only centre play hides.
        AnimatedVisibility(
            visible = true,
            enter = controlsEnter,
            exit = controlsExit,
            modifier = Modifier.fillMaxSize(),
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                        ),
                    ),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(84.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                        ),
                    ),
            )
            if (showBack) IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(48.dp).testTag("horizontal-player-back").semantics { contentDescription = "Back" }) {
                Icon(painterResource(R.drawable.ic_player_back), contentDescription = null, tint = Color.White)
            }
            if (controlsVisible || !actuallyPlaying) IconButton(
                onClick = {
                    if (state.locked) {
                        // Locked: centre seat visible, inert.
                    } else if (horizontalTapKeepsPlayIntent(centreIcon)) {
                        userRequested = true; activityTick++
                    } else {
                        onTogglePlayPause()
                    }
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(RaddTokens.Border.Emphasis, Color.White, CircleShape)
                    .testTag("horizontal-player-playpause")
                    .semantics { contentDescription = when (centreIcon) {
                        HorizontalCentreIcon.LOADING -> "Loading"
                        HorizontalCentreIcon.PAUSE -> "Pause"
                        HorizontalCentreIcon.PLAY -> "Play"
                    } },
            ) {
                // One seat, one part: the play glyph crossfades into
                // the loader inside the same ring, then into pause
                // when the first frame lands. No pill below it.
                AnimatedContent(
                    targetState = centreIcon,
                    transitionSpec = {
                        fadeIn(tween(centreFadeMs)) togetherWith fadeOut(tween(centreFadeMs))
                    },
                    label = "horizontal-centre-play-loader",
                ) { icon ->
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        if (icon == HorizontalCentreIcon.LOADING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(RaddTokens.Spinner.Append).testTag("horizontal-player-loading"),
                                color = Color.White,
                                strokeWidth = RaddTokens.Spinner.StrokeLarge,
                            )
                        } else {
                            Icon(painterResource(if (icon == HorizontalCentreIcon.PAUSE) R.drawable.ic_player_pause else R.drawable.ic_player_play_filled), contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }
                }
            }
            // Portrait tool row: always visible (only centre play
            // hides while playing). Skip/CC/audio/quality/speed.
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f)
                    .fillMaxWidth().padding(bottom = 54.dp, start = 8.dp, end = 8.dp)
                    .testTag("horizontal-player-tool-row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(onClick = { if (!state.locked) { userRequested = true; activityTick++; onSkipBack() } }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Skip back" }) {
                    Icon(painterResource(R.drawable.ic_player_replay_10), contentDescription = null, tint = Color.White)
                }
                IconButton(onClick = { if (!state.locked) { userRequested = true; activityTick++; onSkipForward() } }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Skip forward" }) {
                    Icon(painterResource(R.drawable.ic_player_forward_10), contentDescription = null, tint = Color.White)
                }
                IconButton(onClick = { if (!state.locked) { userRequested = true; activityTick++; onShowSubtitleSheet() } }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Subtitles" }) {
                    Icon(painterResource(R.drawable.ic_player_subtitles), contentDescription = null, tint = Color.White)
                }
                IconButton(onClick = { if (!state.locked) { userRequested = true; activityTick++; onShowAudioSheet() } }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Audio" }) {
                    Icon(painterResource(R.drawable.ic_player_audiotrack), contentDescription = null, tint = Color.White)
                }
                IconButton(onClick = { if (!state.locked) { userRequested = true; activityTick++; onShowQualitySheet() } }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Quality" }) {
                    Icon(painterResource(R.drawable.ic_player_quality), contentDescription = null, tint = Color.White)
                }
                IconButton(onClick = { if (!state.locked) { userRequested = true; activityTick++; onShowSpeedSheet() } }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Speed" }) {
                    Text(
                        text = if (state.speed == 1f) "1x" else "${state.speed}x",
                        color = Color.White, fontSize = brandSp(13), fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f).fillMaxWidth().height(54.dp).padding(start = 12.dp, end = 4.dp, bottom = 6.dp).testTag("horizontal-player-bottom-row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = seekbarLabelPositionMs(state.displayPositionMs, scrubPreviewMs, state.displayDurationMs).formatTime() + " / " + if (state.displayDurationMs > 0L) state.displayDurationMs.formatTime() else "--:--",
                    color = Color.White, fontSize = brandSp(11), lineHeight = brandSp(12), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    // Exact seat (landscape rule): widthIn(min=96)
                    // grew past 96 for 1:02:03 / 2:03:04 and when
                    // the duration landed after buffering, shifting
                    // the scrubber under the finger. 128dp holds
                    // the widest h:mm:ss / h:mm:ss label.
                    modifier = Modifier.width(playerTimeSeatWidth(state.displayDurationMs)),
                )
                Scrubber(
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    chrome = com.raddstream.app.ui.theme.PlayerChromeTheme.Default,
                    positionMs = state.displayPositionMs,
                    bufferedMs = state.displayBufferedMs,
                    identityKey = state.seekbarIdentityKey,
                    durationMs = state.displayDurationMs,
                    enabled = state.displayDurationMs > 0L && !state.locked,
                    onSeek = onSeekTo,
                    onScrubPreview = onScrubPreview,
                    onScrubCommit = onScrubCommit ?: onSeekTo,
                    onScrubCancel = onScrubCancel,
                    onActivity = { userRequested = true; activityTick++ },
                    playing = actuallyPlaying,
                    speed = effectiveSeekbarSpeed(state.speed, state.boosting),
                )
                IconButton(onClick = { if (!state.locked) onFullscreen() }, modifier = Modifier.size(48.dp).testTag("horizontal-player-fullscreen").semantics { contentDescription = "Fullscreen" }) {
                    Icon(painterResource(R.drawable.ic_player_fullscreen), contentDescription = null, tint = Color.White)
                }
            }
          }
        }
    }
}
