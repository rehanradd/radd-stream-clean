package com.raddstream.app.ui.screens

import android.app.Activity
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.ui.theme.RaddTokens
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.raddstream.app.R
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.network.models.Post
import com.raddstream.app.player.AspectMode
import com.raddstream.app.player.AudioBoostUi
import com.raddstream.app.player.CacheAffordance
import com.raddstream.app.player.BrightnessWindowSession
import com.raddstream.app.player.initialBrightnessBase
import com.raddstream.app.player.nextBrightnessValue
import com.raddstream.app.player.GestureMapper
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.player.PlayerCenterFeedback
import com.raddstream.app.player.PlayerOrientation
import com.raddstream.app.player.PlayerOrientationPolicy
import com.raddstream.app.player.PipModeState
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.posterPlayingAdvanceMs
import com.raddstream.app.player.posterSeedVisible
import com.raddstream.app.player.playerBottomChromeVisible
import com.raddstream.app.player.playerDisplayTitle
import com.raddstream.app.player.showInPlaybackNext
import com.raddstream.app.player.ScrubThumbnails
import com.raddstream.app.player.SpriteThumbnailCache
import com.raddstream.app.player.requestSpriteCapture
import com.raddstream.app.player.StartDeadline
import com.raddstream.app.player.StartDeadlineStage
import com.raddstream.app.player.StartPhase
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.surfaceRebindNeeded
import com.raddstream.app.player.SubtitleColor
import com.raddstream.app.player.SubtitleEdge
import com.raddstream.app.player.SubtitleFont
import com.raddstream.app.player.SubtitleUiSettings
import com.raddstream.app.player.subtitles.SyncOffsetSheet
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.KidsForgotPinDialog
import com.raddstream.app.ui.components.PinPadDialog
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.theme.MxBlue
import com.raddstream.app.ui.theme.RaddCaptionPlateArgb
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.PlayerChromeTheme
import com.raddstream.app.ui.theme.RaddNarrationCheck
import com.raddstream.app.ui.theme.RaddNarrationPlate
import com.raddstream.app.ui.theme.RaddPlayerSnackbarPlate
import com.raddstream.app.ui.theme.RaddPlayerStage
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.KidsLockViewModel
import com.raddstream.app.viewmodel.KidsPinOutcome
import com.raddstream.app.viewmodel.PlayerViewModel
import com.raddstream.app.viewmodel.formatTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The MX-style player screen (PLAYER_SPEC.md §2). Decomposed into small composables so every
 * zone is readable in isolation:
 *
 *  - [PlayerSurface] — Media3 `PlayerView` with `useController=false`; aspect + subtitle
 *    styling only (all chrome is Compose).
 *  - [GestureOverlay] — the researched gesture table (PLAYER_SPEC §2.1), decisions delegated
 *    to the pure `GestureMapper`; tap / boost-release / drag / pinch live in independent
 *    `pointerInput` lanes so they never fight over events.
 *  - [TopBar] / [CenterSpinner] / [BottomControls] — three-zone fading chrome with the MX
 *    bottom button row (subtitles, audio, speed, lock, ±10s, frame-step, next episode,
 *    sleep, aspect, rotate, audio-only, stereo-select, cinema, PiP).
 *  - [EdgeHud] — what the same three zones collapse to in Ghost mode
 *    ([com.raddstream.app.player.ViewMode.PURE_CINEMA]): no pause scrim, no centre button,
 *    only edge chips and a 2dp progress line.
 *  - Sheets/dialogs — speed, sleep timer (fade-out), subtitle settings (sync applies to
 *    both render paths), tracks, prints + failover log, resume prompt, pack calibration,
 *    play-from, give-up card with the four §5 handoff reasons.
 *  - [SubtitleOverlay] — custom-rendered external SRT/VTT (delay read straight from the
 *    settings); embedded and Media3-parsed tracks get the same delay from the service's
 *    decoder wrapper.
 *  - Keep status — the signature "watching → keeping" affordance, fed by
 *    `ProgressiveCacheEngine` snapshots through [CacheAffordance], lives in
 *    the Downloads tab (removal candidate 14, player polish): the player
 *    time row's copy duplicated it, so the row is the time row again, and
 *    the keep action itself is More → "Keep for offline".
 *
 * Entry points: the `streamId`/`title` route the NavGraph uses (an opaque handle of ours,
 * never an upstream address), plus a title-only overload for bundle-driven navigation.
 */
/**
 * Controls auto-hide after 8 s of uninterrupted playback (3487 field
 * report: 5 s faded before the viewer finished reading the title /
 * reaching the seekbar; 3 s before that hid them before the title
 * could be read at all). Any interaction resets the clock.
 */
internal const val PLAYER_CONTROLS_AUTO_HIDE_MS: Long = 8_000L

/**
 * The one window-brightness session for the (single-activity) app:
 * refcounted so a movable expand/collapse dispose can never restore
 * system brightness over the surviving instance's level. See
 * [BrightnessWindowSession].
 */
private val brightnessWindowSession = BrightnessWindowSession()

@Composable
fun PlayerScreen(
    streamId: String,
    title: String,
    /** Detail dropdown audio pick: switch to this track in the same copy. */
    detailAudioLanguage: String? = null,
    onBackClick: () -> Unit,
    onPlayNextEpisode: (workKey: String?, postId: Int?, season: Int, episode: Int) -> Unit = { _, _, _, _ -> },
    /** REA #1: a post-play preview tile was tapped — open that title's Detail. */
    onOpenPost: (Int) -> Unit = {},
    localUri: String? = null,
    /** Reverse reuse (8 Dec 2026): the position a Play tap must resume a local file from. */
    startMs: Long = 0L,
    // SC §3 (Session 126): tapping an actor on the pause strip searches them, the
    // same route the detail screen's cast chips take. NAV-4: the expired-link
    // card's Home button.
    onActorClick: (String) -> Unit = {},
    onHomeClick: (() -> Unit)? = null,
    /**
     * REA #4 (Netflix, Nov 2026): the give-up card's "Play Something" —
     * a weighted random pick from the "For you" pool, opened and started
     * at once. The screen picks through the ViewModel at tap time; a null
     * pick (no row yet) means the card never offers the button.
     */
    onPlaySomethingClick: (Post) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(detailAudioLanguage) {
        viewModel.applyDetailAudioPick(detailAudioLanguage)
    }
    LaunchedEffect(streamId, localUri, startMs) {
        if (!localUri.isNullOrBlank()) {
            viewModel.startLocalUri(localUri, title, startMs)
        } else if (streamId.isNotBlank()) {
            viewModel.startStreamHandle(streamId, title)
        }
    }
    PlayerScreenContent(state, viewModel, onBackClick, onPlayNextEpisode, onActorClick, onHomeClick, onOpenPost = onOpenPost, onPlaySomethingClick = onPlaySomethingClick, startHorizontal = !localUri.isNullOrBlank())
}

/** Bundle-driven entry (PlayBundle already installed into the session store by the caller). */
@Composable
fun PlayerScreen(
    title: String,
    onBackClick: () -> Unit,
    onPlayNextEpisode: (workKey: String?, postId: Int?, season: Int, episode: Int) -> Unit = { _, _, _, _ -> },
    /** REA #1: a post-play preview tile was tapped — open that title's Detail. */
    onOpenPost: (Int) -> Unit = {},
    onActorClick: (String) -> Unit = {},
    onHomeClick: (() -> Unit)? = null,
    /** REA #4: the give-up card's "Play Something" — see the other overload. */
    onPlaySomethingClick: (Post) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    PlayerScreenContent(state, viewModel, onBackClick, onPlayNextEpisode, onActorClick, onHomeClick, onOpenPost = onOpenPost, onPlaySomethingClick = onPlaySomethingClick)
}

// ── Root ───────────────────────────────────────────────────────────────────────

@androidx.annotation.OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerScreenContent(
    state: PlayerUiState,
    vm: PlayerViewModel,
    onBackClick: () -> Unit,
    onPlayNextEpisode: (workKey: String?, postId: Int?, season: Int, episode: Int) -> Unit,
    onActorClick: (String) -> Unit = {},
    onHomeClick: (() -> Unit)? = null,
    /** REA #1: a post-play preview tile was tapped — open that title's Detail. */
    onOpenPost: (Int) -> Unit = {},
    /** REA #4: the give-up card's "Play Something" — see [PlayerScreen]. */
    onPlaySomethingClick: (Post) -> Unit = {},
    /** MX #7 — Kids Lock: the PIN's owner for the unlock pad below. */
    kidsLockViewModel: KidsLockViewModel = hiltViewModel(),
    startHorizontal: Boolean = false,
    onCollapseHorizontal: (() -> Unit)? = null,
    /**
     * One-player Detail host (27 Dec 2026): the caller owns the
     * horizontal/landscape shape so the SAME PlayerScreenContent
     * (same PlayerView surface, same controller, same clock) can
     * move between the Detail hero slot and the landscape overlay
     * via movableContentOf. Shape change only — never a reload,
     * seek, pause or second player.
     */
    externalHorizontal: Boolean? = null,
    /** Horizontal shape sits inside the Detail hero slot (no below-video sheet, no status padding). */
    embeddedHorizontal: Boolean = false,
    onHorizontalChange: ((Boolean) -> Unit)? = null,
) {
    // This player surface is on screen: its ViewModel owns the
    // shared player (a stacked Detail's ViewModel is a bystander).
    LaunchedEffect(vm) { vm.claimPlayerOwnership() }
    var horizontalState by remember(startHorizontal) { mutableStateOf(startHorizontal) }
    val horizontal = externalHorizontal ?: horizontalState
    val latestHorizontal by rememberUpdatedState(horizontal)
    val latestExternalHorizontal by rememberUpdatedState(externalHorizontal)
    fun setHorizontal(value: Boolean) {
        // Align VM synchronously so orientationManual clears before
        // desiredOrientation recomposes — avoids a first-frame stale
        // PORTRAIT write when expanding from manual rotate.
        vm.setOrientation(PlayerOrientationPolicy.forShape(value))
        horizontalState = value
        onHorizontalChange?.invoke(value)
    }
    // Single orientation source of truth (28 Dec 2026): shape wins
    // unless the rotate control flipped manually. A stale/default
    // state.orientation can no longer flip a horizontal player to
    // landscape on Play and back. The one writer effect below is
    // the only requestedOrientation write while the player lives
    // (exit dispose excepted); PiP expand bumps the re-assert
    // counter instead of writing orientation itself.
    val desiredOrientation = PlayerOrientationPolicy.resolve(
        horizontal = horizontal,
        stateOrientation = state.orientation,
        manual = state.orientationManual,
    )
    var orientationReassert by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    // Library bump 2026-11-23 (Compose 1.9 lint LocalContextGetResourceValueCall):
    // these two strings are read inside the PIN-pad callback below, where
    // stringResource() cannot run — resolve them here, at composition time.
    val kidsPinWrong = stringResource(R.string.kids_pin_wrong)
    val kidsPinIncomplete = stringResource(R.string.kids_pin_incomplete)
    val activity = remember(context) { context.findActivity() }
    // MX #7 — Kids Lock: the unlock pad, raised when the VM answers an
    // unlock tap in kids mode with RequestKidsPin. The error and lockout
    // lines ride the dialog's own params, as the Settings gate does.
    var kidsPinRequested by remember { mutableStateOf(false) }
    var kidsForgotPin by remember { mutableStateOf(false) }
    var kidsPinError by remember { mutableStateOf<String?>(null) }
    val kidsScope = rememberCoroutineScope()
    // The one player chrome (P2-4, audit B-22): resolved once here and handed
    // to the transient overlays that take no state of their own.
    val chrome = PlayerChromeTheme.Default

    // BM rule 9: low-end devices get solid chrome, not frosted glass — the
    // blur is a cost they pay for nothing, and a solid plate reads the same.
    val lowRam = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }

    // System Back always leaves the player (Session 117): the give-up card's
    // AlertDialog now accepts Back too (PL-6: Back is exit to details, the
    // same place this handler goes), and the top-left arrow always worked, but
    // nothing handled Back during playback — the 114 device retest pressed it
    // three times on a stuck player and once while the card was up, and the
    // player never exited. This handler is the fallback underneath the dialog's
    // own: it is registered first, so a dialog or sheet that is showing wins
    // the press (its handler was added later and both end in the same place —
    // back to details), and with
    // nothing showing, Back pops the player instead of doing nothing. The
    // lock does not gate it: a locked player must still let its viewer out.
    // APK4915: landscape entered from horizontal collapses back to
    // horizontal (same player/position); only horizontal Back exits.
    val collapseBack: () -> Unit = {
        if ((startHorizontal || externalHorizontal != null) && !horizontal) {
            setHorizontal(true)
            onCollapseHorizontal?.invoke()
            // Shape effect re-aligns orientation (portrait) +
            // fullscreen; no direct orientation write here.
        } else onBackClick()
    }
    BackHandler { collapseBack() }
    // Revyl 30 Dec 2026 (59234d7, sound-only landscape): the More
    // sheet's "Exit fullscreen" row only flipped the system bars
    // (vm.toggleFullscreen) and stayed landscape — a dead exit.
    // Exiting fullscreen in the landscape shape collapses to the
    // portrait/horizontal shape at the same position (same player,
    // same clock), exactly where the top-left arrow lands; the
    // bars-only toggle remains for entering fullscreen and for the
    // horizontal shape. System Back above already collapses the
    // same way; a sheet that is up still wins its own press first.
    val exitFullscreen: () -> Unit = {
        when (moreFullscreenRowAction(state.fullscreen, horizontal)) {
            MoreFullscreenRowAction.COLLAPSE_TO_PORTRAIT -> {
                setHorizontal(true)
                onCollapseHorizontal?.invoke()
            }
            MoreFullscreenRowAction.TOGGLE_BARS -> vm.toggleFullscreen()
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    // Hidden back/pill wait for chrome exit fade: one seat only.
    var chromeExitDone by remember { mutableStateOf(false) }
    var interactTick by remember { mutableStateOf(0L) }
    // B3634: unlock always lands on visible chrome, never a frozen
    // hidden-controls picture the viewer must tap blindly to recover.
    LaunchedEffect(state.locked) {
        if (!state.locked) { controlsVisible = true; interactTick = System.nanoTime() }
    }
    // Batch4 PiP freeze: isInPictureInPictureMode is not snapshot state,
    // so chromeVisible stayed false forever after expanding PiP.
    // Poll it; on exit restore controls so taps work again.
    val inPipState by PipModeState.inPip.collectAsState()
    // 3729 PiP close vs expand: remembered across the mode callback,
    // decided by lifecycle (ON_STOP = closed, ON_RESUME = expanded).
    val wasInPipState = remember { mutableStateOf(false) }
    // Real PiP exit = this effect's own true->false edge. The
    // ON_RESUME observer below can clear wasInPipState before this
    // effect runs, which used to swallow the expand re-assert.
    val prevInPipState = remember { mutableStateOf(false) }
    LaunchedEffect(inPipState) {
        val exitedPip = prevInPipState.value && !inPipState
        prevInPipState.value = inPipState
        if (inPipState) {
            wasInPipState.value = true
            // 3714: auto-enter with a sheet up left its flag set; the
            // sheet resurrected on expand and ate the back tap.
            vm.hideAllSheets()
        }
        if (!inPipState) {
            val wasInPip = wasInPipState.value
            controlsVisible = true; interactTick = System.nanoTime()
            // Expand already resumed: close-watch ends here. If not
            // resumed yet, ON_RESUME/ON_STOP below decides.
            if ((activity as? LifecycleOwner)?.lifecycle?.currentState
                    ?.isAtLeast(Lifecycle.State.RESUMED) == true
            ) {
                wasInPipState.value = false
            }
            // 3677 expand restore: PiP resize can leave orientation
            // sensor/portrait; re-assert the desired orientation
            // through the single writer effect. Never the raw
            // state.orientation: on first composition (not in PiP)
            // that stale/default value flipped horizontal players
            // to landscape on Play. Only a real PiP exit
            // re-asserts; first composition needs no second write.
            if (wasInPip || exitedPip) {
                orientationReassert++
                // PiP expand (30 Dec 2026 device finding: expand did
                // not restore fullscreen landscape): the first
                // re-assert can land mid-transition, while the
                // activity still reports PiP, and be spent without
                // writing. A second, settled re-assert after the
                // exit transition guarantees the landscape write
                // lands before MainActivity's portrait config write
                // can cement portrait over the player.
                delay(450L)
                orientationReassert++
            }
        }
    }
    // 3677: PiP play/pause-only RemoteAction lands here.
    // P1-8 Kids Lock: the PiP toggle is not a lock bypass — a
    // locked player ignores it (latest value: the receiver is
    // registered once and must not read a stale lock state).
    val latestLocked by rememberUpdatedState(state.locked)
    DisposableEffect(context, vm) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == PIP_TOGGLE_ACTION &&
                    PlayerAuditPolicy.pipToggleAllowed(latestLocked)
                ) vm.togglePlayPause()
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PIP_TOGGLE_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    // 3677 expand restore: if the PiP callback was missed while paused,
    // resume re-syncs mode from the activity itself (not stale state).
    DisposableEffect(context, activity, vm) {
        val owner = (activity as? LifecycleOwner) ?: (context as? LifecycleOwner)
            ?: return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && activity != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ) {
                PipModeState.onModeChanged(activity.isInPictureInPictureMode)
                // Expanded (or never in PiP): playback/position untouched.
                if (!activity.isInPictureInPictureMode) wasInPipState.value = false
            }
            // 3729 PiP close-pause: closed PiP stops without resume.
            // Pause + bank position; expand never reaches ON_STOP.
            if (event == Lifecycle.Event.ON_STOP &&
                PlayerAuditPolicy.pipExitAction(
                    wasInPip = wasInPipState.value, resumed = false, stopped = true,
                ) == PlayerAuditPolicy.PipExitAction.PAUSE_FOR_CLOSE
            ) {
                wasInPipState.value = false
                // Closed PiP = closed video: bank + clear the
                // session so no ready/running media notification
                // outlives it (31 Dec 2026). Expand never lands
                // here (ON_STOP only).
                vm.closePlaybackForExit()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // The held brightness level lives in the VM beside userVolume
    // (state.brightness, -1 = follow system) so it survives the
    // movable expand/collapse remount; only the first-drag seed —
    // where the screen already is — is composition-local, read once.
    val brightnessSeedHolder = remember { floatArrayOf(-1f) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    // Every HUD event bumps the tick: at a clamp (0%/200%/floor) or
    // inside one rounded percent, consecutive Hud values are EQUAL,
    // so LaunchedEffect(hud) alone never restarted and the readout
    // faded mid-drag. hudHeld covers the still finger: no events at
    // all while held, so the fade waits for release, then runs.
    var hudTick by remember { mutableLongStateOf(0L) }
    var hudHeld by remember { mutableStateOf(false) }
    var snackbar by remember { mutableStateOf<PlayerSnackbar?>(null) }
    var scrubPreviewMs by remember { mutableStateOf<Long?>(null) }
    // Seekbar-drag target only (the gesture scrub sets scrubPreviewMs
    // for the toast but its thumb never moves, so the chrome time
    // labels follow this one and stay with the thumb they flank).
    var seekbarPreviewMs by remember { mutableStateOf<Long?>(null) }

    // Scrub thumbnails (P2-5, B-23): a sprite sheet built from the frames
    // the main player already decoded — no second ExoPlayer. The sheet
    // fills one bucket per capture while the title plays; the toast shows
    // the target bucket's cell, or time only when it was never captured.
    // Released when this screen leaves; reset when the rendition changes
    // (see the LaunchedEffect below).
    val spriteCache = remember { SpriteThumbnailCache() }
    DisposableEffect(spriteCache) {
        onDispose { spriteCache.release() }
    }
    // The PlayerView behind the surface the captures copy from. Set by
    // PlayerSurface's factory; null until the view exists (audio-only
    // never sets it, so nothing is ever captured there).
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    // Chor frozen frame ladder step 1: service watchdog proved
    // READY+playing+clock advancing+no rendered frame 4 s and asks
    // this screen (surface owner) for one bounded rebind, same
    // player/position, never a pause or media rebuild.
    val surfaceRebindNonce by PlayerSessionStore.Instance
        .surfaceRebindNonce.collectAsState()
    var handledRebindNonce by remember { mutableLongStateOf(surfaceRebindNonce) }
    LaunchedEffect(surfaceRebindNonce) {
        if (surfaceRebindNonce == handledRebindNonce) return@LaunchedEffect
        handledRebindNonce = surfaceRebindNonce
        val view = playerView ?: return@LaunchedEffect
        val bound = view.player ?: return@LaunchedEffect
        if (!bound.playWhenReady ||
            bound.playbackState != androidx.media3.common.Player.STATE_READY
        ) return@LaunchedEffect
        view.player = null
        view.player = bound
        view.requestLayout()
    }
    // Poster seed stand-down anchor: first playing position with no
    // rendered frame; 4 s of proven clock advance hides the poster.
    var posterClockAnchorMs by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(state.isPlaying, state.firstFrameRendered) {
        posterClockAnchorMs = if (state.isPlaying && !state.firstFrameRendered) {
            state.positionMs
        } else {
            -1L
        }
    }
    var spriteCaptureInFlight by remember { mutableStateOf(false) }
    var spriteLastCaptureMs by remember { mutableLongStateOf(0L) }
    // APK4625 lane D: black picture after the Sound/Subtitles panel
    // closed at 0:35. The landscape panel is a full-size overlay over
    // the SurfaceView; on dismiss nothing nudged the surface, so the
    // hole stayed black while audio/position ran. One bounded
    // surface rebind after the slide-out, only when playback intent
    // is play and the player is READY — position/player untouched,
    // never a pause, never a media rebuild. Landscape design/logic
    // otherwise unchanged.
    var sheetWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.anySheetVisible) {
        val wasVisible = sheetWasVisible
        sheetWasVisible = state.anySheetVisible
        if (wasVisible && !state.anySheetVisible) {
            delay(SHEET_SURFACE_RESUME_DELAY_MS)
            val view = playerView ?: return@LaunchedEffect
            val bound = view.player ?: return@LaunchedEffect
            val surfaceValid = (view.videoSurfaceView as? SurfaceView)
                ?.holder?.surface?.isValid == true
            when (sheetCloseSurfaceAction(
                sheetWasVisible = wasVisible,
                sheetNowVisible = state.anySheetVisible,
                playWhenReady = bound.playWhenReady,
                playbackReady = bound.playbackState ==
                    androidx.media3.common.Player.STATE_READY,
                surfaceValid = surfaceValid,
                firstFrameRendered = state.firstFrameRendered,
            )) {
                SheetCloseSurfaceAction.NONE -> Unit
                SheetCloseSurfaceAction.LAYOUT_ONLY -> {
                    // Tearing fix kept for the healthy case: a
                    // rendered frame on a valid surface is never
                    // nulled/rebound (that tore/blacked every
                    // sheet close incl. quality switch).
                    view.requestLayout()
                    view.invalidate()
                }
                SheetCloseSurfaceAction.REBIND -> {
                    // P1-6 black-hole case (APK4625): the surface
                    // is invalid or no frame ever landed, so
                    // there is no frame to tear — one bounded
                    // rebind re-attaches the surface instead of
                    // leaving audio over a black hole.
                    view.player = null
                    view.player = bound
                    view.requestLayout()
                }
            }
        }
    }
    // The sprite frame for the scrub target, if its bucket was captured.
    // Keyed on the cache version so a toast already showing time-only
    // gains its picture the moment the cell lands.
    val spriteFrame = remember(scrubPreviewMs, spriteCache.version) {
        scrubPreviewMs?.let { spriteCache.frameFor(it, state.durationMs) }
    }

    // PL-10: the PiP window follows the video's own shape, and the source rect is
    // the surface's own bounds — the window grows out of the picture, not the corner.
    var pipSourceRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val rawLaunchPip = rememberPipLauncher(
        aspectRatio = state.videoAspectRatio, sourceRect = pipSourceRect,
        isPlaying = state.isPlaying,
        // Manual entry carries the CURRENT auto-enter eligibility:
        // a refused manual entry must not disarm auto-PiP (the old
        // autoEnter=false params stuck, and nothing re-armed them).
        autoEnter = PlayerAuditPolicy.pipAutoEnterEnabled(state.autoPip, state.playWhenReady, state.isLive, inPipState, locked = state.locked, audioOnly = state.audioOnly),
    )
    val pipScope = rememberCoroutineScope()
    // 3714: entering PiP with a sheet's dialog window still up (More ->
    // PiP hid the flag but the sheet was mid slide-down) rode the shrink
    // and could leave a black window expand taps could not restore.
    // Clear every sheet first; if one was up, let it finish leaving.
    val pipRefusedText = stringResource(R.string.player_pip_refused)
    val launchPip: () -> Unit = {
        // Sound-only has no picture to shrink: refuse with a word
        // instead of a placeholder window (auto-enter is gated in
        // pipAutoEnterEnabled; this is the manual seat).
        if (state.audioOnly && !state.locked) {
            snackbar = PlayerSnackbar(pipRefusedText)
        }
        // P1-8: no PiP door at all while locked (Kids Lock).
        if (!state.locked && !state.audioOnly) {
            val sheetWasUp = state.anySheetVisible
            vm.hideAllSheets()
            // Auto-enter (pre-S ON_PAUSE) must enter now, not after a delay.
            val resumed = (activity as? LifecycleOwner)?.lifecycle?.currentState
                ?.isAtLeast(Lifecycle.State.RESUMED) == true
            if (sheetWasUp && resumed) {
                pipScope.launch {
                    delay(300)
                    // 3718: entering PiP from a paused activity is refused
                    // (and toasted on return) — if the viewer backgrounded
                    // during the settle, auto-enter owns that exit instead.
                    val stillResumed = (activity as? LifecycleOwner)?.lifecycle?.currentState
                        ?.isAtLeast(Lifecycle.State.RESUMED) == true
                    if (stillResumed) rawLaunchPip()
                }
            } else {
                rawLaunchPip()
            }
        }
    }
    PlayerEventWatcher(
        vm, context, onPlayNextEpisode,
        onMessage = { snackbar = PlayerSnackbar(it) },
        onMessageWithUndo = { snackbar = PlayerSnackbar(it, showUndo = true) },
        onOpenPost = onOpenPost,
        // MX #7 — Kids Lock: the VM's answer to an unlock tap in kids mode.
        onRequestKidsPin = { kidsPinRequested = true },
    )

    // P2-5 (B-23): auto-enter PiP is ON by default for VOD — when the
    // switch is on and the title is playing, leaving the player (home,
    // recents, another app) keeps it playing in a window. The viewer can
    // turn it off in Settings → Player, and the system setting still wins:
    // if PiP is off for this app in the system settings, the auto-enter
    // silently skips — no toast on the way out the door (the manual PiP
    // button still attempts and toasts on refusal). Live never auto-enters:
    // a live window is not a title the viewer is mid-way through. Already
    // in a window: entering PiP pauses the activity, which would re-fire
    // this observer — skip when already in PiP.
    // The screen is always hosted by the Activity, so its context is the owner;
    // lifecycle-runtime-compose is not a dependency, so no LocalLifecycleOwner.
    val lifecycleOwner = (activity as? LifecycleOwner) ?: (context as? LifecycleOwner)
    // Fresh params on every eligibility/aspect/rect change (Android 12+
    // auto-enter reads params at gesture start, not onUserLeaveHint).
    LaunchedEffect(activity, state.autoPip, state.playWhenReady, state.isPlaying, state.isLive, state.videoAspectRatio, pipSourceRect, inPipState, state.locked, state.audioOnly) {
        val act = activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // 3677: pipParams adds play/pause-only action (no movie
            // Prev/Next); source-rect only from fullscreen surface
            // (3669: PiP bounds as hint broke expand); auto-enter OFF
            // while in PiP (3647 close re-pin), re-arms on expand.
            val params = pipParams(
                context = context,
                aspectRatio = state.videoAspectRatio,
                // 3714: keep the fullscreen hint while in PiP — Android
                // reuses it for the exit transition; nulling it here
                // left expand with no destination rect. Only PiP-window
                // bounds are poison (onBounds filters those out).
                sourceRect = pipSourceRect?.let {
                    pipSourceRectHint(it, state.videoAspectRatio)
                },
                autoEnter = PlayerAuditPolicy.pipAutoEnterEnabled(state.autoPip, state.playWhenReady, state.isLive, inPipState, locked = state.locked, audioOnly = state.audioOnly),
                isPlaying = state.isPlaying,
            )
            runCatching { act.setPictureInPictureParams(params) }
        }
    }
    DisposableEffect(activity) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    activity?.setPictureInPictureParams(
                        android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(false).build(),
                    )
                }
            }
        }
    }
    val latestLaunchPip by rememberUpdatedState(launchPip)
    DisposableEffect(lifecycleOwner, state.autoPip, state.playWhenReady, state.isLive, state.locked, state.audioOnly) {
        val owner = lifecycleOwner ?: return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && state.autoPip && state.playWhenReady && !state.isLive && !state.locked && !state.audioOnly &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
                isPipAllowedBySystem(context) && activity?.isInPictureInPictureMode != true
            ) {
                latestLaunchPip()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    // Immersive fullscreen + keep-screen-on while the player exists (MX behaviour).
    //
    // Frame-audit P1 (29 Nov 2026): the bars used to hide the instant the
    // player opened — while the first frame was still ~20 s away — so the
    // Android immersive hint ("Viewing full screen / swipe down to exit")
    // sat on top of the start notice and then the video for ~23 s. The
    // hint is a one-time system overlay; it must never cover the start
    // notice or a dialog. The hide now waits for the first frame
    // (startPhase == NONE) in the fullscreen effect below — the bars stay
    // visible through the whole start window, and immersive entry (and its
    // one-time hint) only happens over playing video, dismissible by tap.
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insets = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        insets?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Refcounted: a movable remount's dispose must not restore
        // system brightness over the surviving instance (see
        // BrightnessWindowSession); only the last holder restores.
        brightnessWindowSession.acquire(window?.attributes?.screenBrightness)
        // Orientation on entry is NOT written here any more
        // (28 Dec 2026): the shape-driven single writer below asks
        // for landscape for the full player (Video-audit #18: Play
        // opens landscape, VOD and Live TV alike) and portrait for
        // the horizontal shape, from first composition — no second
        // writer racing it with a stale orientation value. The
        // dispose step below still snaps back to portrait on exit.
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.systemBars())
            brightnessWindowSession.release()?.let { restore ->
                window?.let {
                    val attrs = it.attributes
                    attrs.screenBrightness =
                        restore.value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    it.attributes = attrs
                }
            }
            // Session 158 (S5): UNSPECIFIED alone does not snap the app
            // back on a device whose rotation is locked (a cloud device,
            // or a phone with auto-rotate off) — after exiting the Salaar
            // player the detail stayed landscape while the device frame
            // was portrait, until the tester rotated the device. Ask for
            // portrait outright, so the app follows the exit the viewer
            // expects, then release back to neutral a second later so the
            // rest of the app is not forced portrait forever. The delayed
            // post survives the composition (it is tied to the decor view,
            // not the composable) and is a no-op on a finishing activity.
            // Portrait app, landscape player only: exit stays portrait.
            // Movable Detail host remount (horizontal->landscape)
            // disposes this instance while landscape is wanted:
            // portrait here fought the landscape writer. Only a
            // true exit writes portrait.
            if (!(latestExternalHorizontal != null && !latestHorizontal)) {
                activity?.requestedOrientation = if (PlayerOrientationPolicy.freeRotationAllowed(activity?.resources?.configuration?.screenWidthDp ?: 0, activity?.resources?.configuration?.screenHeightDp ?: 0)) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    // Fullscreen toggle: immersive (bars hidden) ↔ normal (bars shown).
    // Frame-audit P1 (29 Nov 2026): the hide waits for the first frame —
    // while startPhase != NONE the picture has not arrived yet, so the
    // bars stay visible and the one-time system hint cannot cover the
    // start notice or a give-up dialog. The key includes startPhase so
    // the hide fires the moment the first frame lands. A later flip of
    // the toggle still applies immediately; the gate only delays the
    // first entry into immersive.
    // PL-20 (player polish): the entry effect sets TRANSIENT behaviour
    // once, and with transient behaviour show() auto-hides the bars
    // after ~2 s — so toggling fullscreen off looked like nothing
    // happened in landscape. The behaviour is per state now: transient
    // while immersive, default while normal, so off stays off.
    // Revyl 3395 (f9): the first frame DID land, so immersive fired —
    // and then the video stalled, and the give-up card appeared UNDER
    // the still-visible system hint ("Viewing full screen"), which
    // covered Retry — "Got it" taps did not dismiss it. The app cannot
    // dismiss the system hint or draw above it, so a blocking card
    // exits immersive first: showing the system bars clears the hint
    // and the card is tappable. Immersive re-engages when the card
    // leaves (retry resumes, or keep-waiting dismisses it) and the
    // first frame is in.
    val blockingCardVisible = !state.autoWavePending && !state.isPlaying && !state.isBuffering && (state.giveUp!=null || state.deadlineGiveUp ||
        state.connectionError!=null || state.isOffline)
    // 3718: a sheet open when the give-up card lands sits UNDER its
    // dialog window — invisible, flag still set — then resurrects on
    // Keep waiting and eats the next CC/PiP tap (right-side panel over
    // the top-bar icons). The card owns the screen; sheets clear.
    LaunchedEffect(blockingCardVisible) {
        // Lane C2: narrow clear — explicit-tap sheets (More/audio/CC)
        // render above the card and must not be killed here.
        if (blockingCardVisible) {
            vm.hideSheetsForBlockingCard()
            // Crash/error capture: a give-up/deadline/offline card
            // is a player issue endpoint — breadcrumb it with the
            // shape/orientation it landed in (facts only).
            DiagnosticsBus.recordPlayerTransition(
                shape = if (horizontal) "horizontal" else "landscape",
                orientation = desiredOrientation.name.lowercase(),
                fullscreen = state.fullscreen,
                inPip = inPipState,
                manual = state.orientationManual,
                startPhase = state.startPhase.name.lowercase(),
                detail = "blocking-card;giveUp=${state.giveUp!=null};" +
                    "deadline=${state.deadlineGiveUp};" +
                    "connectionError=${state.connectionError!=null};" +
                    "offline=${state.isOffline}",
            )
        }
    }
    // inPipState is a key so PiP expand re-runs immersive: bars
    // shown for the PiP window otherwise stayed shown over the
    // restored landscape player (landscape, but not fullscreen).
    LaunchedEffect(state.fullscreen, state.startPhase, blockingCardVisible, inPipState) {
        val window = activity?.window ?: return@LaunchedEffect
        val insets = WindowInsetsControllerCompat(window, window.decorView)
        if (state.fullscreen && !inPipState) { // b3753 immersive from entry, incl. error card (mockup: no status bar)
            insets.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    // Immersive shade recovery: pulling the notification shade (or a
    // system dialog) shows the bars and drops window focus; on some
    // OEM builds they then stay shown over the video after the shade
    // closes, because nothing re-asserts immersive. Focus returning
    // is the shade-closed signal — re-hide then, only while still
    // fullscreen and no blocking card needs the bars/hint cleared.
    val latestFullscreen by rememberUpdatedState(state.fullscreen)
    val latestBlockingCard by rememberUpdatedState(blockingCardVisible)
    DisposableEffect(activity) {
        val decor = activity?.window?.decorView
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && immersiveShadeRecoveryNeeded(latestFullscreen, latestBlockingCard)) {
                val window = activity?.window ?: return@OnWindowFocusChangeListener
                val insets = WindowInsetsControllerCompat(window, window.decorView)
                insets.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insets.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        decor?.viewTreeObserver?.addOnWindowFocusChangeListener(listener)
        onDispose {
            decor?.viewTreeObserver?.removeOnWindowFocusChangeListener(listener)
        }
    }

    // Brightness override from the right-half vertical gesture.
    // -1 (never dragged) applies NOTHING: writing -1 on first
    // composition clobbered whatever window level was already in
    // force, and follow-system is the window's untouched state.
    // A held level re-applies on every (re)mount, so a movable
    // expand/collapse keeps the viewer's brightness either dispose
    // order (the session restore above is refcounted to match).
    LaunchedEffect(state.brightness) {
        if (state.brightness < 0f) return@LaunchedEffect
        activity?.let { a ->
            val attrs = a.window.attributes
            attrs.screenBrightness = state.brightness.coerceIn(0f, 1f)
            a.window.attributes = attrs
        }
    }

    // Shape change re-aligns the ViewModel (clears any manual
    // rotate flip) and asserts fullscreen both ways (checker 5085:
    // the movable player changes shape WITHOUT recomposing, so
    // this effect is what follows horizontal<->landscape). It does
    // not write requestedOrientation itself.
    LaunchedEffect(horizontal) {
        vm.setOrientation(PlayerOrientationPolicy.forShape(horizontal))
        vm.setFullscreen(PlayerOrientationPolicy.fullscreenForShape(horizontal))
        controlsVisible = true
        interactTick = System.nanoTime()
        // Fullscreen unreliable (30 Dec 2026): manual-rotate flag
        // clears async in VM, so first orientation write could use
        // stale manual portrait for a landscape shape. Re-assert
        // after the VM state lands; shape is still the truth.
        delay(350L)
        // P1-5: a re-assert queued before PiP entry must not
        // land inside the PiP window; expand re-asserts itself.
        if (!PipModeState.inPip.value) orientationReassert++
    }

    // THE orientation writer (28 Dec 2026). desiredOrientation is
    // shape-driven unless the rotate control flipped manually, so
    // Play opens straight in the shape's orientation — landscape
    // for the full player, portrait for horizontal — with no
    // competing stale-value write flipping it back. PiP expand
    // re-asserts via orientationReassert. Every assertion is a
    // diagnostics breadcrumb, so an orientation flip or a crash
    // right after one is replayable in the Script runner.
    // P1-5: gated in PiP (both truths); keyed on inPipState so
    // expand re-runs the writer and restores the shape's
    // orientation instead of whatever PiP left behind.
    LaunchedEffect(desiredOrientation, orientationReassert, inPipState) {
        // Expand transition: PipModeState can flip before the
        // activity flag clears. Returning here spent the key change
        // with no write and no retry, leaving expand in portrait.
        // While only the activity flag still reads PiP, wait for it
        // to clear (bounded) instead of abandoning the write. A
        // real PiP stay (inPipState true) still writes nothing.
        var activityInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            activity?.isInPictureInPictureMode == true
        var waits = 0
        while (!inPipState && activityInPip && waits < 10) {
            delay(200L)
            waits++
            activityInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                activity?.isInPictureInPictureMode == true
        }
        if (!PlayerAuditPolicy.pipOrientationWriteAllowed(inPipState, activityInPip)) {
            return@LaunchedEffect
        }
        activity?.requestedOrientation = when (desiredOrientation) {
            PlayerOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            PlayerOrientation.PORTRAIT ->
                if (PlayerOrientationPolicy.freeRotationAllowed(activity?.resources?.configuration?.screenWidthDp ?: 0, activity?.resources?.configuration?.screenHeightDp ?: 0)) {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
        }
        DiagnosticsBus.recordPlayerTransition(
            shape = if (horizontal) "horizontal" else "landscape",
            orientation = desiredOrientation.name.lowercase(),
            fullscreen = state.fullscreen,
            inPip = inPipState,
            manual = state.orientationManual,
            startPhase = state.startPhase.name.lowercase(),
            detail = "reassert=$orientationReassert",
        )
    }

    // Shape/fullscreen/PiP/start-phase transitions that do not
    // change orientation still breadcrumb, so the trail before a
    // player crash shows every turn the player took.
    LaunchedEffect(horizontal, state.fullscreen, inPipState, state.startPhase) {
        DiagnosticsBus.recordPlayerTransition(
            shape = if (horizontal) "horizontal" else "landscape",
            orientation = desiredOrientation.name.lowercase(),
            fullscreen = state.fullscreen,
            inPip = inPipState,
            manual = state.orientationManual,
            startPhase = state.startPhase.name.lowercase(),
        )
    }

    // Auto-hide the chrome into uninterrupted playback. 8 s (3487):
    // 5 s still faded mid-reach for the seekbar.
    LaunchedEffect(state.isPlaying) {
        if (!state.isPlaying) controlsVisible = true
    }
    // 3669: never auto-hide while buffering / starting — that wait is
    // exactly when pause, seekbar and Back must stay reachable, and a
    // tap aimed at them must not land on a bar that just faded.
    // 3843: buffering pulses must not restart the hide timer forever,
    // and scrub/boost hold chrome. Buffering is read at fire time.
    // 3889: showing controls / resuming play restarts hide timer;
    // stale tick hid them almost at once after pause->play.
    LaunchedEffect(controlsVisible, state.isPlaying) {
        if (controlsVisible && state.isPlaying) interactTick = System.nanoTime()
    }
    // Controls hide only in fullscreen landscape: the portrait
    // (horizontal) bottom row/back always show, so this timer must
    // never flip controlsVisible there — it also fed the subtitle
    // clearance, dropping cues onto the always-visible row after
    // 8s of portrait play. isBuffering is a key, not just a read:
    // buffering that starts after the timer arms cancels it (the
    // captured state never saw it, and the fire check only read
    // isPlaying, so chrome faded mid-buffering — 3669's exact case).
    // Buffering pulses extend the wait only while actually
    // buffering, which is when the seats must stay reachable.
    LaunchedEffect(horizontal, controlsVisible, state.isPlaying, state.isBuffering, state.startPhase, interactTick, state.dialogBlocking, scrubPreviewMs != null, state.boosting, state.firstFrameRendered) {
        if (!horizontal && scrubPreviewMs == null && !state.boosting && PlayerAuditPolicy.controlsAutoHideAllowed(
                controlsVisible, state.isPlaying, state.isBuffering,
                state.startPhase == StartPhase.NONE, state.dialogBlocking,
                firstFrameRendered = state.firstFrameRendered || state.audioOnly,
            )
        ) {
            delay(PLAYER_CONTROLS_AUTO_HIDE_MS)
            if (state.isPlaying && !state.isBuffering) controlsVisible = false
        }
    }

    // Double-tap ripple lifetime (nonce-keyed).
    LaunchedEffect(state.ripple?.nonce) {
        if (state.ripple != null) {
            delay(900)
            vm.clearRipple()
        }
    }

    // HUD + settled banner fades.
    LaunchedEffect(hud, hudTick, hudHeld) {
        if (hud != null && !hudHeld) {
            delay(CinemaChrome.HUD_LIFETIME_MS)
            hud = null
        }
    }
    // Resume chip (redesign): PL-16 / PL-8 (7 Dec 2026) — the offer WAITS
    // for the viewer. The old 3 s auto-resolve answered "Resume" for a viewer
    // who had not decided (or was not looking), which is exactly how a
    // quality switch's position reset turned into a restart at 0:00 the
    // viewer never asked for. The old LaunchedEffect is gone; the card stays
    // up until the viewer picks Resume or Start over, and playback waits on
    // the answer either way. resolveResume stays idempotent, so a tap
    // can never double-fire.
    LaunchedEffect(snackbar, inPipState) {
        // 3714: the clock pauses in PiP, where the bar cannot show.
        if (snackbar != null && !inPipState) {
            // An Undoable notice stays up longer — three seconds is not
            // enough to read it, find Undo, and decide.
            delay(if (snackbar?.showUndo == true) 8000 else 3000)
            snackbar = null
        }
    }
    LaunchedEffect(state.settledBanner) {
        if (state.settledBanner != null) {
            delay(5000)
            vm.dismissSettledBanner()
        }
    }

    // Scrub thumbnails (P2-5, B-23): the sheet fills while the title plays.
    // Every position tick that lands in an unfilled bucket copies the main
    // surface's current frame into that bucket — one capture per bucket, at
    // most one in flight, only while playing a VOD title with a known
    // duration. The Scrubber (bottom bar) does not come through here — it
    // seeks the main player directly, so the picture itself is already the
    // preview and no thumbnail is owed. A rendition change (quality switch,
    // next episode) drops the sheet: the frames belong to the old picture.
    LaunchedEffect(state.activeRendition) {
        spriteCache.reset()
    }
    LaunchedEffect(state.positionMs, state.isPlaying, state.isLive, state.durationMs, playerView) {
        if (!state.isPlaying || state.isLive || state.durationMs <= 0L) return@LaunchedEffect
        if (!ScrubThumbnails.isSupported()) return@LaunchedEffect
        val bucket = ScrubThumbnails.bucketIndex(state.positionMs, state.durationMs)
        if (bucket < 0 || spriteCache.isFilled(bucket) || spriteCaptureInFlight) return@LaunchedEffect
        // FPS/tearing: PixelCopy of the video surface is a GPU copy;
        // doing it on bucket ticks during playback janked frames.
        // At most one capture per 5s, never while buffering.
        if (state.isBuffering || lowRam) return@LaunchedEffect
        val nowMs = System.currentTimeMillis()
        if (nowMs - spriteLastCaptureMs < 5_000L) return@LaunchedEffect
        spriteLastCaptureMs = nowMs
        // getVideoSurfaceView() returns a plain View in current Media3 —
        // the surface view is a SurfaceView by default, so cast; any other
        // surface type silently skips the capture.
        val surface = (playerView?.videoSurfaceView as? SurfaceView)?.holder?.surface?.takeIf { it.isValid }
            ?: return@LaunchedEffect
        spriteCaptureInFlight = true
        requestSpriteCapture(surface) { frame ->
            if (frame != null) spriteCache.store(bucket, frame)
            spriteCaptureInFlight = false
        }
    }

    // 3714: subtitle seat clears the bottom chrome while it is up
    // (112dp), low seat when hidden (72dp) — both subtitle paths.
    val subtitleClearanceDp = when { horizontal && !state.locked -> 110f // portrait: above 54dp bottom + 48dp tool row
        controlsVisible && !state.locked -> 56f else -> 40f }
    Box(
        modifier = Modifier.pointerInput(Unit) {
            // Controls hide too fast: ANY touch (button, sheet row,
            // seekbar) is activity and resets the hide timer, not
            // only gesture-lane taps. Initial pass, never consumes.
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(
                        androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                    )
                    if (event.changes.any { it.changedToDown() }) {
                        interactTick = System.nanoTime()
                        if (!horizontal) controlsVisible = true
                    }
                }
            }
        }.then(if (horizontal && embeddedHorizontal) {
            // Detail hero slot already owns the 16:9 box; fill it
            // exactly so horizontal look/layout does not move.
            Modifier.fillMaxSize().background(Color.Black)
        } else {
            Modifier
                .fillMaxSize()
                .background(if (horizontal) MaterialTheme.colorScheme.background else chrome.background)
        }),
    ) {
      Column(Modifier.fillMaxSize()) {
       Box(
        modifier = when {
            horizontal && embeddedHorizontal -> Modifier.fillMaxSize().background(Color.Black)
            horizontal -> Modifier.fillMaxWidth().statusBarsPadding().aspectRatio(com.raddstream.app.ui.layout.CardGeometry.DETAIL_PLAYER_ASPECT).background(Color.Black)
            else -> Modifier.fillMaxSize()
        }.testTag("same-player-box"),
       ) {
        // 1 — video surface or audio-only placeholder
        if (state.audioOnly) {
            AudioOnlySurface(
                // Screenshot pass 2 (30 Nov 2026): same rule as the top bar —
                // displayLabel() is quality language ("Standard quality"), never
                // a title, so a missing title falls back to the audio label,
                // not to a quality rung.
                title = playerDisplayTitle(state.pendingTitle, state.currentSeason, state.currentEpisode) ?: stringResource(R.string.player_audio_title),
                isPlaying = state.isPlaying,
            )
        } else {
            // 3710/3714: keep fullscreen rect only; PiP-window bounds
            // broke expand, but the fullscreen layout Android makes
            // before the exit animation must refresh the hint.
            PlayerSurface(vm, state, inPip = inPipState, portraitSurface = horizontal, subtitleClearanceDp = subtitleClearanceDp, onBounds = { bounds ->
                val metrics = context.resources.displayMetrics
                if (!inPipState || PlayerAuditPolicy.pipBoundsAreFullscreen(
                        bounds.width, bounds.height, metrics.widthPixels, metrics.heightPixels,
                    )
                ) {
                    pipSourceRect = bounds
                }
            }, onPlayerView = { playerView = it })
        }

        // D-35: the poster's blurred shadow behind the loading state. The window before
        // the first frame is the one a viewer cannot tell apart from a crash, and a black
        // void is the worst thing to show in it — so the staged poster sits dimmed and
        // blurred behind the notice card, with the real progress ring on top. (Blur is a
        // no-op below API 31; the scrim carries the dimming there.) It stands down the
        // moment the picture starts, and a deep link with no staged poster shows none.
        // Team B: poster seed from Play tap through buffering and
        // silent wave fetch, not only startPhase — black centre
        // while minting read as dead (APK4430). Centre stays clear;
        // buffering words live beside the title in the top bar.
        if (!inPipState && posterSeedVisible(
                posterUrl = state.posterUrl,
                startPhase = state.startPhase,
                isPlaying = state.isPlaying,
                isBuffering = state.isBuffering || state.isBufferingPaused,
                autoWavePending = state.autoWavePending,
                firstFrameRendered = state.firstFrameRendered,
                playWhenReady = state.playWhenReady,
                playingAdvanceMs = posterPlayingAdvanceMs(
                    posterClockAnchorMs, state.positionMs,
                ),
            )
        ) {
            Box(Modifier.fillMaxSize()) {
                CatalogImage(
                    url = state.posterUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(24.dp),
                    contentScale = ContentScale.Crop,
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            }
        }

        // 2 — our own subtitle overlay (external SRT/VTT/ASS with delay)
        // 3694 PiP clip: overlay pill (72dp seat) fills/clips the
        // small window; PiP shows picture + system play/pause only.
        if (!inPipState && !state.nativeCuesPresent) SubtitleOverlay(state, vm, subtitleClearanceDp)
        // 3729: native plain cues in the frosted pill (Media3 view
        // stands down in styleNativeSubtitles; PiP keeps native).
        if (!inPipState) NativeSubtitlePill(state, subtitleClearanceDp)


        // Skin change crossfades: horizontal fades out on the same
        // alpha-only timing the landscape chrome fades in with.
        // Same surface/controller/clock underneath — no reload,
        // seek or pause; landscape seats and look are untouched.
        val skinReduceMotion = rememberReduceMotion()
        androidx.compose.animation.AnimatedVisibility(
            visible = horizontal,
            enter = if (skinReduceMotion) fadeIn(tween(30)) else fadeIn(RaddMotion.fastEffects()),
            exit = if (skinReduceMotion) fadeOut(tween(30)) else fadeOut(RaddMotion.defaultEffects()),
            // Horizontal controls own fullscreen/seek taps: above
            // the gesture plane composed after this skin, whose
            // drag lane ate bottom-row taps on device (30 Dec).
            // Only the live horizontal skin sizes/z-orders above the
            // gesture plane. AnimatedVisibility's modifier box stays
            // composed after exit: fillMaxSize+zIndex+consume-all here
            // ate every landscape tap (double-tap seek/feedback dead,
            // 30 Dec 2026). Exiting skin keeps semantics cleared only.
            modifier = if (horizontal) {
                Modifier.fillMaxSize().zIndex(2f)
            } else {
                Modifier.clearAndSetSemantics { }
            },
        ) {
            HorizontalPlayerControls(
                state = state,
                interactTick = interactTick,
                scrubPreviewMs = seekbarPreviewMs,
                onBack = onBackClick,
                showBack = !embeddedHorizontal,
                onTogglePlayPause = { if (state.isEnded) vm.playFrom(0) else vm.togglePlayPause() },
                onSeekTo = { vm.seekTo(it, immediate = true) },
                onScrubPreview = { scrubPreviewMs = it; seekbarPreviewMs = it; interactTick = System.nanoTime() },
                onScrubCommit = {
                    vm.seekTo(it, immediate = true)
                    scrubPreviewMs = null
                    seekbarPreviewMs = null
                    interactTick = System.nanoTime()
                },
                onScrubCancel = { scrubPreviewMs = null; seekbarPreviewMs = null },
                onDoubleTapSideSeek = { deltaMs, zone ->
                    // Seek first, same-frame paint: showRipple(0)
                    // after +10 accumulated to +10 (refused lied).
                    if (deltaMs == 0L) vm.showRipple(zone, 0L)
                    else if (vm.seekBy(deltaMs)) vm.showRipple(zone, deltaMs)
                    interactTick = System.nanoTime()
                },
                onBoostStart = { vm.beginBoost(); interactTick = System.nanoTime() },
                onBoostEnd = vm::endBoost,
                onFullscreen = {
                    // Same player, shape only: no guard seek, no
                    // reload, no pause — position/time continue.
                    // Shape effect asserts landscape + fullscreen.
                    setHorizontal(false)
                },
            )
        }

        // 3 — gesture plane. In PiP only surface+subs render; system tap expands.
        if (!inPipState) GestureOverlay(
            horizontal = horizontal,
            state = state,
            vm = vm,
            // 3487: while the bottom chrome is up, its band (seekbar +
            // control row) is excluded from the gesture plane so a
            // scrubber drag seeks instead of re-timing subtitles.
            bottomChromeVisible = horizontal || (controlsVisible && !state.locked && playerBottomChromeVisible(
                controlsVisible = controlsVisible,
                startPhase = state.startPhase,
                blockingCardVisible = blockingCardVisible,
                resumeOfferVisible = state.resumeOfferMs != null,
            )),
            controlsVisible = controlsVisible,
            onToggleControls = {
                // 3685: paused controls stay — tap only re-shows/resets.
                controlsVisible = PlayerAuditPolicy.controlsAfterTap(controlsVisible, state.isPlaying)
                interactTick = System.nanoTime()
            },
            onBrightness = { frac ->
                if (brightnessSeedHolder[0] < 0f) {
                    // PL-9: the drag starts where the screen already is — the window's
                    // own brightness first, then the system brightness — never an
                    // assumed 0.5 that jumps a dim screen to half brightness on touch.
                    val windowBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                    val system01 = runCatching {
                        Settings.System.getInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            -1,
                        ).takeIf { it >= 0 }?.div(255f)
                    }.getOrNull()
                    brightnessSeedHolder[0] = initialBrightnessBase(windowBrightness, system01)
                }
                // Accumulated on the VM's live level like volume
                // (B3634); the seed only starts the first drag.
                // Floor above black is nextBrightnessValue's rule:
                // a full swipe down must not shade the picture
                // black, nor jump a dimmer screen UP to the floor.
                val level = vm.adjustBrightness(frac, brightnessSeedHolder[0])
                hud = Hud.Brightness(level, System.nanoTime()); hudTick++
                // Player review D6: a brightness drag is activity — the chrome
                // must not hide mid-gesture, exactly like a scrub or a tap does.
                interactTick = System.nanoTime()
            },
            onVolume = { frac ->
                val v = vm.adjustUserVolume(frac)
                // The readout names the gain actually applied:
                // Settings boost multiplies the gesture level and
                // the total caps at 200%, so the raw gesture level
                // alone under-read (boost 150% + gesture 100%
                // showed 100% while 150% played) and kept climbing
                // past the cap where the sound no longer changed.
                hud = Hud.Volume(volumeHudValue(state.audioBoostLevel, v), System.nanoTime()); hudTick++
                // Player review D6: same as brightness — a volume drag is
                // activity, so it resets the auto-hide timer.
                interactTick = System.nanoTime()
            },
            onScrubPreview = { scrubPreviewMs = it; interactTick = System.nanoTime() },
            onScrubCommit = {
                vm.seekTo(it, immediate = true)
                scrubPreviewMs = null
                interactTick = System.nanoTime()
            },
            onScrubCancel = { scrubPreviewMs = null },
            onBoostStart = {
                // One badge: state.boosting BoostBadge only, and
                // only when boost actually started.
                vm.beginBoost()
                interactTick = System.nanoTime()
            },
            onBoostEnd = vm::endBoost,
            onVerticalHudHold = { hudHeld = it },
            onSubtitleHud = {
                hud = Hud.Subtitle(it); hudTick++
                interactTick = System.nanoTime()
            },
        )

        // 4 — transient feedback layers (never in PiP)
        if (!inPipState) DoubleTapRipple(state)
        if (!inPipState) hud?.let { EdgeFeedbackLine(it) }
        if (!inPipState) (hud as? Hud.Subtitle)?.let { SubtitleToast(it.value) }
        if (!inPipState) scrubPreviewMs?.let { target ->
            ScrubToast(
                target = target,
                durationMs = state.durationMs,
                // The sprite frame for the target's bucket, or null when
                // that stretch was never watched — then the toast is time-only.
                thumbnail = spriteFrame,
            )
        }

        // MX #4 — the Skip button. It lives with the transient layers, not
        // in the chrome: the chrome auto-hides mid-intro, and a button that
        // hides with it would take two taps (one to reveal chrome, one to
        // skip). It sits bottom-right above the controls, clear of the
        // subtitle zone (120 dp seat), and only while a segment is active —
        // the ViewModel only ever sets one when a jump target is known.
        // PL-3 (player polish): the pill's X dismisses it without seeking.
        // Locked or ended: no transport jumps from either state.
        if (!inPipState) state.activeSkipSegment?.let { segment ->
            if (!state.locked && !state.isEnded) {
                SkipSegmentButton(
                    segment = segment,
                    onSkip = { vm.skipActiveSegment() },
                    onDismiss = { vm.dismissSkipSegment() },
                )
            }
        }

        // REA #1: the in-playback Next Episode pill — the last 30 s of an
        // episode whose successor is already prepared. It takes the same
        // bottom-right seat as the Skip button (120 dp), sitting above it
        // when both show (156 dp = 120 + ~28 pill + 8 gap), so the two
        // never overlap and neither hides with the chrome. PL-3 (player
        // polish): the pill's X dismisses it without advancing; the
        // dismissal clears when the window closes, so seeking back into
        // the window offers it again.
        if (!inPipState && state.isSeriesScope && !state.isLive && showInPlaybackNext(state.positionMs, state.displayDurationMs, state.nextEpisodeTitle != null && state.hasNextEpisode != false, state.isEnded, state.locked) &&
            !state.nextEpisodePillDismissed
        ) {
            NextEpisodePill(
                bottomPadding = if (state.activeSkipSegment != null) 132.dp else 84.dp,
                onClick = { vm.requestNextEpisode() },
                onDismiss = { vm.dismissNextEpisodePill() },
            )
        }

        // 5 — chrome. Ghost mode paints only the edge strip; everything else keeps the
        // three-zone MX bars, with no centre button and no scrim on the picture.
        // Session 121 (P-17): while the player is still starting there is no picture
        // to protect and no back button anywhere — the top bar (or the edge strip
        // in Ghost mode) stays up until the start phase ends, even if the viewer
        // tapped the chrome away. The bottom bar still obeys the tap; only the
        // way out is forced visible.
        // Player review D1: the chrome fades, never cuts. The AnimatedVisibility
        // below IS the gate now — a plain `if` would remove the bars in one
        // frame before the exit fade could play. Same fade the double-tap
        // ripple uses (RaddMotion effects springs; 30 ms crossfade under reduced
        // motion). The lock still cuts: locking is a mode change, not an
        // auto-hide, and the UnlockFab replaces the chrome at once.
        // P5 (player fixes): the chrome fades ride the M3 Expressive effects
        // springs via RaddMotion — fastEffects in, defaultEffects out — and
        // Ghost mode's edge strip fades with them instead of cutting in/out
        // on a plain `if`. (MaterialTheme.motionScheme itself is internal in
        // the pinned material3 1.4.0; wiring it is the BOM-bump follow-up.)
        val inPip = inPipState
        val chromeVisible = !horizontal && !inPip && (controlsVisible || state.startPhase != StartPhase.NONE || state.awaitingFirstFrame)
        LaunchedEffect(chromeVisible) {
            if (chromeVisible) chromeExitDone = false else {
                delay(400L)
                chromeExitDone = true
            }
        }
        // Launch fix (13 Dec 2026): ONE centre narrator at a time, and
        // the bottom group stands down while a card owns the screen —
        // see playerCenterFeedback / playerBottomChromeVisible. The top
        // bar above still forces visible during a start (Back must
        // always be reachable); only the bottom stack yields.
        // One narrator: top label/pill + poster seed (awaitingFirstFrame).
        val bottomChromeVisible = !horizontal && playerBottomChromeVisible(
            controlsVisible = controlsVisible,
            startPhase = state.startPhase,
            blockingCardVisible = blockingCardVisible,
            resumeOfferVisible = state.resumeOfferMs != null,
        )
        val reduceMotion = rememberReduceMotion()
        // Locked seats: chrome fades only, never scales. A scale
        // settle moved every icon/button while the bars appeared
        // or hid, so a tap aimed at a settled seat could land
        // beside it. Settled design is unchanged (alpha only);
        // positions are identical in every frame of the fade.
        val chromeEnter = if (reduceMotion) fadeIn(tween(REDUCED_MOTION_FADE_MS)) else fadeIn(RaddMotion.fastEffects())
        val chromeExit = if (reduceMotion) fadeOut(tween(REDUCED_MOTION_FADE_MS)) else fadeOut(RaddMotion.defaultEffects())
        val chipEnter = chromeEnter
        val chipExit = chromeExit
        if (!state.locked) {
            if (state.pureCinema) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = chromeVisible,
                    enter = chromeEnter,
                    exit = chromeExit,
                ) {
                    EdgeHud(state = state, onBack = collapseBack, onPlayFromStart = { vm.playFrom(0) }, onTogglePlayPause = { vm.togglePlayPause() }, onToggleViewMode = { vm.toggleViewMode() }, onLock = { vm.setLocked(true) })
                }
            } else {
                androidx.compose.animation.AnimatedVisibility(
                    visible = chromeVisible,
                    enter = chromeEnter,
                    exit = chromeExit,
                ) {
                    // Chrome owns its taps: above gesture/ripple planes,
                    // so the close chevron tap is never clipped/eaten.
                    Box(Modifier.zIndex(3f)) {
                    TopBar(state = state, onBack = collapseBack, onShowSleepSheet = { vm.showSleepSheet() }, onShowQualitySheet = { vm.showQualitySheet() }, onShowSubtitleSheet = { vm.showSubtitleSheet() }, onShowAudioSheet = { vm.showTracksSheet() }, onShowMoreSheet = { vm.showMoreSheet() }, onEnterPip = launchPip, onShowQueueSheet = { vm.showQueueSheet() }, onActivity = { interactTick = System.nanoTime() })
                    }
                }
                // P10 (round 2): the zoom-reset chip — a visible way back
                // to Fit while zoomed. PL-4 (player polish): it stays
                // visible while zoomed, NOT riding the chrome visibility —
                // the old chip hid with the bars after 3 s, which is
                // exactly when an accidental pinch leaves the viewer
                // cropped with no hint how to undo it. It never shows at
                // FIT, locked, or in Ghost mode (that branch has no chip
                // at all). The 80dp top clearance sits it just below the
                // top bar.
                androidx.compose.animation.AnimatedVisibility(
                    visible = com.raddstream.app.player.PlayerAuditPolicy
                        .aspectResetChipVisible(
                            state.aspect, state.locked, inPip, state.pureCinema,
                            horizontal = horizontal,
                            bottomChromeVisible = bottomChromeVisible,
                        ),
                    enter = chipEnter,
                    exit = chipExit,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                        ZoomResetChip(
                            onReset = { vm.setAspect(AspectMode.FIT) },
                            modifier = Modifier.padding(top = 80.dp, end = 16.dp),
                        )
                    }
                }
                // Gemini landscape mockup: centre clear, transport is bottom row only.
                androidx.compose.animation.AnimatedVisibility(
                    visible = bottomChromeVisible && !inPip && !state.dialogBlocking,
                    enter = chromeEnter,
                    exit = chromeExit,
                ) {
                    BottomControls(
                        state = state,
                        scrubPreviewMs = seekbarPreviewMs,
                        onCycleAspect = { vm.cycleAspect() },
                        onEnterPip = launchPip,
                        onShowQueueSheet = { vm.showQueueSheet() },
                        onSeekTo = { vm.seekTo(it, immediate = true) },
                        onActivity = { interactTick = System.nanoTime() },
                        onScrubPreview = { scrubPreviewMs = it; seekbarPreviewMs = it; interactTick = System.nanoTime() },
                        onScrubCommit = {
                            vm.seekTo(it, immediate = true)
                            scrubPreviewMs = null
                            seekbarPreviewMs = null
                            interactTick = System.nanoTime()
                        },
                        onScrubCancel = { scrubPreviewMs = null; seekbarPreviewMs = null },
                        onTogglePlayPause = { interactTick = System.nanoTime(); if (state.isEnded) vm.playFrom(0) else vm.togglePlayPause() },
                        onPreviousEpisode = { vm.requestPreviousEpisode() },
                        onNextEpisode = { vm.requestNextEpisode() },
                    )
                }
            }
        }
        // The bare spinner only when it is the one centre narrator: the
        // silent first seconds of a start. A mid-play stall belongs to
        // the buffering plate below (its own ring + percent), a slow
        // start to the start card — never two rings stacked.
        // Mockup: centre stays empty; buffering is top-bar dot + text.
        // 3892: back always one tap — chrome hidden used to eat
        // first tap just revealing controls (all titles). Small
        // persistent back top-left while chrome is hidden.
        if (!horizontal && chromeExitDone && hiddenBackSeatVisible(state.locked, inPip, chromeVisible)) {
            Surface(
                onClick = collapseBack,
                shape = androidx.compose.foundation.shape.CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier
                    .zIndex(3f)
                    .align(Alignment.TopStart)
                    // APK4625 lane D: the hidden-controls back seat is
                    // the SAME seat as the TopBar back (safeDrawing
                    // insets + 16/8 padding, 48dp). The old 12/12
                    // no-inset seat missed taps aimed at where back
                    // had just been — first tap only showed controls,
                    // second tap exited.
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Start,
                        ),
                    )
                    .padding(start = 16.dp, top = 8.dp)
                    .size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_player_back),
                        contentDescription = stringResource(R.string.player_back),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        if (state.locked) {
            UnlockFab(onUnlock = { vm.setLocked(false) })
        }

        // MX #7 — Kids Lock: the unlock pad. A right PIN unlocks through
        // the VM's grant (this title only — the next episode re-locks); a
        // wrong one leaves the pad open with its message. The pad sits
        // above the chrome, so it opens even with the controls hidden.
        if (kidsPinRequested && kidsForgotPin) {
            // Forgot PIN: account-code recovery. Cancel and a finished
            // reset both return to the locked pad below — recovery
            // never unlocks the player by itself.
            KidsForgotPinDialog(
                viewModel = kidsLockViewModel,
                onPinReset = { kidsForgotPin = false; kidsPinError = null },
                onDismiss = { kidsForgotPin = false },
            )
        } else if (kidsPinRequested) {
            PinPadDialog(
                title = stringResource(R.string.kids_pin_title),
                subtitle = stringResource(R.string.kids_pin_player_subtitle),
                error = kidsPinError,
                lockedOutSeconds = (kidsLockViewModel.lockoutRemainingMs() / 1_000).toInt(),
                onPinComplete = { pin ->
                    kidsScope.launch {
                        when (kidsLockViewModel.verifyPin(pin)) {
                            KidsPinOutcome.Success -> {
                                vm.unlockWithKidsPin()
                                kidsPinRequested = false
                            }
                            KidsPinOutcome.WrongPin -> kidsPinError = kidsPinWrong
                            KidsPinOutcome.WrongRecoveryCode -> kidsPinError = kidsPinWrong
                            KidsPinOutcome.InvalidFormat -> kidsPinError = kidsPinIncomplete
                            KidsPinOutcome.Mismatch -> kidsPinError = kidsPinWrong
                            // LockedOut clears the error — the dialog's own
                            // countdown line says it.
                            KidsPinOutcome.LockedOut -> kidsPinError = null
                        }
                    }
                },
                onDismiss = { kidsPinRequested = false },
                onForgotPin = { kidsForgotPin = true; kidsPinError = null },
            )
        }

        // 6 — narration cards. The settled banner is a footnote, not a
        // headline: while a start, a resume offer or a blocking card
        // owns the screen it stands down (its 5 s timer still runs, so
        // it never reappears stale over the first frames either).
        state.settledBanner?.takeIf {
            !inPipState && state.startPhase == StartPhase.NONE && !blockingCardVisible &&
                state.resumeOfferMs == null
        }?.let { banner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Surface(
                    color = RaddNarrationPlate,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(top = 60.dp)
                        .clickableNoRipple { vm.dismissSettledBanner() },
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, tint = RaddNarrationCheck, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(banner, color = Color.White, fontSize = brandSp(14), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // No-card rule: silent race/fallback while copies try; only
        // after all copies truly fail (give-up) or the start deadline
        // passes with no frame, a simple bottom Retry + Change quality
        // row. No Dialog/Surface card, no icon/title/message. Back
        // (system or top arrow) still leaves the player as before.
        if (state.showGiveUpActions) {
            PlayerFailureActions(
                bottomClearanceDp = if (horizontal) 110 else 64,
                onRetry = { vm.retryCurrentCandidates() },
                // Team B+C: Change quality always — sheet shows Auto +
                // manual 480/720/1080 honest rows even with no rung;
                // series Next stays reachable on all-fail rows.
                onChangeQuality = { vm.changeQualityFromError() },
                onNextEpisode = if (com.raddstream.app.player.PlayerAuditPolicy.canShowNext(state.isLive, state.isSeriesScope, state.hasNextEpisode, state.currentSeason, state.currentEpisode)) {
                    { vm.requestNextEpisode() }
                } else {
                    null
                },
            )
        }

        // No-card rule: connection/offline failure gets the same
        // simple bottom Retry + Change quality row, never a card.
        if (state.showConnectionActions) {
            PlayerFailureActions(
                bottomClearanceDp = if (horizontal) 110 else 64,
                onRetry = { vm.retryCurrentCandidates() },
                // Team B+C: Change quality always — sheet shows Auto +
                // manual 480/720/1080 honest rows even with no rung;
                // series Next stays reachable on all-fail rows.
                onChangeQuality = { vm.changeQualityFromError() },
                onNextEpisode = if (com.raddstream.app.player.PlayerAuditPolicy.canShowNext(state.isLive, state.isSeriesScope, state.hasNextEpisode, state.currentSeason, state.currentEpisode)) {
                    { vm.requestNextEpisode() }
                } else {
                    null
                },
            )
        }
        if (state.showOfflineActions) {
            PlayerFailureActions(
                bottomClearanceDp = if (horizontal) 110 else 64,
                onRetry = { vm.retryCurrentCandidates() },
                // Team B+C: Change quality always — sheet shows Auto +
                // manual 480/720/1080 honest rows even with no rung;
                // series Next stays reachable on all-fail rows.
                onChangeQuality = { vm.changeQualityFromError() },
                onNextEpisode = if (com.raddstream.app.player.PlayerAuditPolicy.canShowNext(state.isLive, state.isSeriesScope, state.hasNextEpisode, state.currentSeason, state.currentEpisode)) {
                    { vm.requestNextEpisode() }
                } else {
                    null
                },
            )
        }

        // PL-4: a locked player keeps a small time chip visible — position and
        // remaining, without unlocking. A locked screen that says nothing about
        // where you are is a screen that says nothing at all. A duration the
        // player has not learned yet is not a time to show. F29 (Batch B): a
        // live stream has no remaining to show, so the chip stays down.
        if (state.locked && !state.isLive && state.durationMs > 0) {
            LockedTimeChip(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                lowRam = lowRam,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
            )
        }

        // 3685: no big Preparing/buffering card over the centre. The
        // small top dot is the only narrator (TopBar carries it while
        // chrome is up; this standalone dot covers hidden chrome /
        // Ghost / locked). It dies on first frame: startPhase clears
        // and buffering ends. Deadline/give-up cards above still own
        // a truly failed start.
        // Horizontal already narrates loading in its one centre
        // seat; this top pill is landscape-only, never a second
        // loader over the minimal horizontal skin.
        if (!horizontal && !inPipState && !blockingCardVisible &&
            (state.startPhase != StartPhase.NONE || state.isBuffering || state.isBufferingPaused || state.awaitingFirstFrame) &&
            !(chromeVisible && !state.pureCinema && !state.locked) &&
            (chromeExitDone || state.pureCinema || state.locked)
        ) {
            // APK4634: a lone 9dp static dot read as no loading
            // at all on black (Stranger S3E1). APK4740: small pill
            // at the title seat (top-start, beside where the title
            // sits in the top bar), never top-centre; centre of
            // picture stays clear.
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = com.raddstream.app.player.PlayerAuditPolicy
                            .bufferingPillStartDp(
                                hiddenBackSeatVisible(
                                    state.locked, inPip, chromeVisible,
                                ),
                            ).dp,
                        top = 14.dp,
                    )
                    .background(
                        Color.Black.copy(alpha = 0.55f),
                        androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(9.dp)
                        .background(MxBlue, androidx.compose.foundation.shape.CircleShape),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    com.raddstream.app.player.loadingLabel(
                        stringResource(R.string.player_buffering),
                        state.startElapsedMs,
                    ),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = brandSp(12),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        if (endedOverlayVisible(horizontal, state.isEnded, state.locked, state.pureCinema)) {
            // Session 123 (PL-1): while the countdown runs the ended overlay is
            // the countdown, not the buttons — one clear action, Cancel.
            val countdown = state.autoplayCountdownSeconds
            if (countdown == null) {
                EndedButtons(
                    chrome,
                    showNextEpisode = state.endedHasNextEpisode,
                    onPlayAgain = { vm.playFrom(0) },
                    onNextEpisode = { vm.requestNextEpisode() },
                    nextEpisodeTitle = state.nextEpisodeTitle,
                    currentSeason = state.currentSeason,
                    nextEpisodeSeason = state.nextEpisodeSeason,
                    nextEpisodeEpisode = state.nextEpisodeEpisode,
                    nextEpisodePosterUrl = state.nextEpisodePosterUrl,
                    previews = state.postPlayPreviews,
                    onPreviewClick = { preview -> vm.openPost(preview.postId) },
                )
            }
        }

        // 7 — dialogs & sheets (VM-flag driven so every entry point is centralized)
        if (!inPipState) state.resumeOfferMs?.let { offer ->
            ResumeChip(
                offerMs = offer,
                onResume = { vm.resolveResume(true) },
                onStartOver = { vm.resolveResume(false) },
            )
        }
        if (!inPipState) state.calibration?.let { cal ->
            CalibrationDialog(
                state = cal,
                onConfirm = { episode -> vm.calibrateEpisodeStart(episode) },
                onDismiss = { vm.dismissCalibration() },
            )
        }
        if (!inPipState && state.playFromDialogVisible) {
            PlayFromDialog(
                // 3902: opens at the current position; unchanged /
                // invalid Go is a no-op, never a restart from 0.
                initialMs = state.positionMs,
                durationMs = state.displayDurationMs,
                onSubmit = { ms ->
                    vm.playFrom(ms)
                    vm.hidePlayFromDialog()
                },
                onDismiss = { vm.hidePlayFromDialog() },
            )
        }
        if (!inPipState && !blockingCardVisible && state.speedSheetVisible) SpeedSheet(state, vm)
        if (!inPipState && !blockingCardVisible && state.sleepSheetVisible) SleepSheet(state, vm)
        // 3872: audio/CC panels are explicit icon taps — a blocking
        // start/error card must not swallow them (dead icons). The
        // modal sheet/panel renders above the card.
        if (!inPipState && state.subtitleSheetVisible) SubtitleSettingsSheet(state, vm)
        if (!inPipState && state.subtitleOffsetSheetVisible) {
            SyncOffsetSheet(
                audioOffsetMs = state.audioDelayMs,
                onAudioOffsetChange = { vm.setAudioDelay(it) },
                offsetMs = state.subtitle.delayMs,
                hasCustomOverlay = state.customSubtitleLoaded != null,
                hasSubtitles = state.hasSubtitles,
                onOffsetChange = { vm.setSubtitleOffset(it) },
                onDismiss = { vm.hideSubtitleOffsetSheet() },
            )
        }
        if (!inPipState && state.tracksSheetVisible) TracksSheet(state, vm)
        if (!inPipState && !blockingCardVisible && state.printSheetVisible) PrintLogSheet(state, vm)
        if (!inPipState && state.qualitySheetVisible) QualitySheet(state, vm)
        // Lane C2: More (three-dots) is an explicit tap like audio/CC
        // (3872) — a blocking card must not swallow it.
        if (PlayerAuditPolicy.canShowMoreSheet(inPipState, blockingCardVisible, state.moreSheetVisible)) MoreSheet(state, vm, onExitFullscreen = exitFullscreen)
        if (!inPipState && !blockingCardVisible && state.eqSheetVisible) EqSheet(state, vm)
        if (!inPipState && !blockingCardVisible && state.decoderSheetVisible) DecoderSheet(state, vm)
        if (!inPipState && state.queueSheetVisible) QueueSheet(state, vm)

        // 8 — lightweight snackbar. Lane C2: a small notice shows
        // during start too (missing episode skipped, no next
        // episode) at the top seat below the top bar — the old
        // startPhase==NONE gate hid it while its timer ran, so the
        // message was lost, not deferred. 3714: never in PiP.
        if (PlayerAuditPolicy.canShowPlayerNotice(inPipState, state.startPhase == StartPhase.NONE)) {
            snackbar?.let { bar ->
                // 3714: top seat under the top bar — the old 104dp
                // bottom seat landed exactly on the subtitle pill
                // ("Audio: English" over the cue). Top centre is clear
                // of subtitles, seekbar and the mockup's centre.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Surface(
                        color = RaddPlayerSnackbarPlate,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .padding(top = 64.dp)
                            // TalkBack hears the notice without hunting.
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                bar.text,
                                color = Color.White,
                                fontSize = brandSp(14),
                                // Full notice wraps; never truncated.
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (bar.showUndo) {
                                TextButton(
                                    onClick = {
                                        vm.undoAutoDeletedEpisode()
                                        snackbar = null
                                    },
                                ) {
                                    Text("Undo", color = Color.White, fontSize = brandSp(14))
                                }
                            }
                        }
                    }
                }
            }
        }

       }
       if (horizontal && !embeddedHorizontal) {
           // Below-video info panel: crisp native Android surface with
           // offline badge, metadata row, and Back action (never a void).
           Column(
               modifier = Modifier
                   .fillMaxWidth()
                   .weight(1f)
                   .background(MaterialTheme.colorScheme.background)
                   .padding(RaddTokens.Space.Gutter),
               verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
           ) {
               Surface(
                   shape = RaddTokens.Shape.Card,
                   color = MaterialTheme.colorScheme.surfaceContainer,
                   modifier = Modifier.fillMaxWidth(),
               ) {
                   Column(
                       modifier = Modifier.padding(RaddTokens.Space.Md),
                       verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                   ) {
                       Row(
                           verticalAlignment = Alignment.CenterVertically,
                           horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                       ) {
                           Text(
                               text = playerDisplayTitle(state.pendingTitle, state.currentSeason, state.currentEpisode) ?: "",
                               color = MaterialTheme.colorScheme.onSurface,
                               style = MaterialTheme.typography.titleLarge,
                               fontWeight = FontWeight.Bold,
                               maxLines = 2,
                               overflow = TextOverflow.Ellipsis,
                               modifier = Modifier.weight(1f),
                           )
                       }
                       Row(
                           verticalAlignment = Alignment.CenterVertically,
                           horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                       ) {
                           Surface(
                               shape = RaddTokens.Shape.Pill,
                               color = MaterialTheme.colorScheme.primaryContainer,
                           ) {
                               Row(
                                   modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                   verticalAlignment = Alignment.CenterVertically,
                                   horizontalArrangement = Arrangement.spacedBy(4.dp),
                               ) {
                                   Icon(
                                       painter = painterResource(R.drawable.ic_action_check),
                                       contentDescription = null,
                                       tint = MaterialTheme.colorScheme.primary,
                                       modifier = Modifier.size(14.dp),
                                   )
                                   Text(
                                       text = stringResource(R.string.player_saved_on_phone),
                                       style = MaterialTheme.typography.labelSmall,
                                       fontWeight = FontWeight.Bold,
                                       color = MaterialTheme.colorScheme.onPrimaryContainer,
                                   )
                               }
                           }
                           state.displayDurationMs.takeIf { it > 0L }?.let { dur ->
                               Text(
                                   text = dur.formatTime(),
                                   style = MaterialTheme.typography.labelMedium,
                                   color = MaterialTheme.colorScheme.onSurfaceVariant,
                               )
                           }
                       }
                       Text(
                           text = stringResource(R.string.player_double_tap_fullscreen),
                           color = MaterialTheme.colorScheme.onSurfaceVariant,
                           style = MaterialTheme.typography.bodySmall,
                       )
                   }
               }
               OutlinedButton(
                   onClick = collapseBack,
                   shape = RaddTokens.Shape.Pill,
                   modifier = Modifier.heightIn(min = 48.dp),
               ) {
                   Icon(
                       painter = painterResource(R.drawable.ic_player_back),
                       contentDescription = null,
                       modifier = Modifier.size(RaddTokens.Icon.Sm),
                   )
                   Spacer(Modifier.width(RaddTokens.Space.Xs))
                   Text("Back")
               }
           }
       }
      }

    }
}

/** Re-hide bars after shade/system UI returns focus. Pure. */
internal fun immersiveShadeRecoveryNeeded(
    fullscreen: Boolean,
    blockingCardVisible: Boolean,
): Boolean = fullscreen && !blockingCardVisible

/** Ended overlay gate: horizontal centre play is play-again;
 *  the landscape EndedButtons pill must never overlap it. */
internal fun endedOverlayVisible(
    horizontal: Boolean,
    isEnded: Boolean,
    locked: Boolean,
    pureCinema: Boolean,
): Boolean = isEnded && !horizontal && !locked && !pureCinema

/**
 * True when a sheet the viewer opened is up — pauses the controls auto-hide.
 *
 * Session 126 (audit bug a): the More sheet was missing from this list, so the
 * chrome auto-hid three seconds into a More-sheet browse and the viewer had to
 * tap back in to read the rows they had just opened. Every sheet that can hold
 * the viewer's attention belongs here — including More, which is a sheet like
 * any other. (The old paragraph about the sponsor slot is gone with the slot
 * itself: PL-2 removed the placeholder ad entirely, and there is no ad state
 * left in this file to exclude.)
 */
private val PlayerUiState.dialogBlocking: Boolean
    get() = resumeOfferMs != null || calibration != null || giveUp != null ||
        speedSheetVisible || tracksSheetVisible || subtitleSheetVisible ||
        subtitleOffsetSheetVisible || printSheetVisible || sleepSheetVisible ||
        playFromDialogVisible || qualitySheetVisible || moreSheetVisible || eqSheetVisible ||
        decoderSheetVisible || queueSheetVisible

// ── 1. Surface ─────────────────────────────────────────────────────────────────

// Fully qualified on purpose: this file also uses Kotlin's `@OptIn` for
// ExperimentalMaterial3Api, and the two annotations answer different checkers. Media3's
// `UnsafeOptInUsageError` is a *lint* check that reads `androidx.annotation.OptIn` only, so the
// Kotlin form here compiled clean and left 20 lint errors.
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerSurface(
    vm: PlayerViewModel,
    state: PlayerUiState,
    inPip: Boolean = false,
    // Horizontal shape = the portrait Detail hero seat: a
    // forced-dimension aspect must not overflow/tile that seat.
    portraitSurface: Boolean = false,
    subtitleClearanceDp: Float = 72f,
    // PL-10: the surface reports its own bounds so the PiP window can grow
    // out of the picture.
    onBounds: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    // P2-5: the sprite captures copy frames off this view's surface, so the
    // screen keeps the view itself.
    onPlayerView: ((PlayerView?) -> Unit)? = null,
) {
    val player by vm.player.collectAsState()
    // Decoder-rescue rebuild swaps the ExoPlayer under the same
    // controller; the epoch move is what rebinds this surface.
    val playerRebuildEpoch by PlayerSessionStore.Instance.playerRebuildEpoch.collectAsState()
    val boundRebuildEpoch = remember { longArrayOf(-1L) }
    val lastSubtitleStyleKey = remember { arrayOfNulls<String>(1) }
    // P1-6: title identity for keepContent (see keepContentForTitle).
    // [0]=last title key, [1]=awaiting that title's first frame.
    val keepContentState = remember { arrayOfNulls<Any>(2) }
    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            // P10 (round 2): the two-finger pan while zoomed. The pan is
            // a fraction of the surface, clamped in the ViewModel to
            // ±0.25 — the picture can be dragged, never lost off-screen.
            // Zero unless zoomed; leaving ZOOM resets it.
            .then(
                // Zero pan must not create a graphics layer over the
                // SurfaceView (extra composite = tearing/FPS cost).
                if (!inPip && (state.videoPan.x != 0f || state.videoPan.y != 0f)) {
                    Modifier.graphicsLayer {
                        translationX = state.videoPan.x * size.width
                        translationY = state.videoPan.y * size.height
                    }
                } else Modifier,
            )
            .then(
                if (onBounds != null) {
                    Modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) }
                } else {
                    Modifier
                },
            ),
        factory = { ctx ->
            // Record the epoch this view is created at so the first
            // update does not double-bind for the same rebuild.
            boundRebuildEpoch[0] = playerRebuildEpoch
            PlayerView(ctx).apply {
                onPlayerView?.invoke(this)
                useController = false // all chrome is Compose
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(false) // update{} latches same-title-only keep (P1-6)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
        },
        update = { view ->
            // APK4625 lane D (Pushpa/John Wick washed-grey pillarbox):
            // stage, shutter and PlayerView background are black in
            // code — assert on EVERY update, not only factory, so no
            // theme/surface reset can paint the pillarbox grey. Any
            // grey left is source colour/HDR or emulator surface,
            // verified on device, never a colour change here.
            // P1-6: keep the last frame across a reset only for
            // the SAME title/episode (quality switch, failover).
            // A new title/episode must never paint the previous
            // title's frame while it loads — poster seed or
            // black, never the wrong picture.
            val titleKey = listOf(
                state.pendingTitle.orEmpty(),
                state.currentSeason, state.currentEpisode,
            ).joinToString("|")
            val (keepContent, awaiting) = keepContentForTitle(
                titleChanged = keepContentState[0] != titleKey,
                firstFrameRendered = state.firstFrameRendered,
                wasAwaitingFirstFrame = keepContentState[1] == true,
            )
            keepContentState[0] = titleKey
            keepContentState[1] = awaiting
            view.setKeepContentOnPlayerReset(keepContent)
            if (surfaceRebindNeeded(view.player === player, boundRebuildEpoch[0], playerRebuildEpoch)) {
                view.setShutterBackgroundColor(android.graphics.Color.BLACK)
                view.setBackgroundColor(android.graphics.Color.BLACK)
                view.player = null
                view.player = player
                boundRebuildEpoch[0] = playerRebuildEpoch
            }
            // 3694 PiP clip: ZOOM/FILL/FIXED crop in the small
            // window; PiP always FITs the whole picture, the
            // viewer's aspect returns on expand.
            val mode = if (portraitSurface && !inPip) {
                com.raddstream.app.player.PlayerAuditPolicy
                    .portraitSurfaceAspectMode(state.aspect, state.videoAspectRatio)
                    .resizeMode
            } else {
                com.raddstream.app.player.PlayerAuditPolicy
                    .effectiveAspectMode(state.aspect, state.videoAspectRatio, inPip)
                    .resizeMode
            }
            if (view.resizeMode != mode) { view.resizeMode = mode; view.requestLayout() } // b3765 PiP expand stale surface
            // Diff-guard: styling every recompose churned the
            // SubtitleView; only restyle when inputs change.
            val styleKey = listOf(
                state.subtitle, state.nativeCuesUsePill, inPip,
                subtitleClearanceDp, view.height,
            ).joinToString("|")
            if (lastSubtitleStyleKey[0] != styleKey) {
                lastSubtitleStyleKey[0] = styleKey
                styleNativeSubtitles(view, state, inPip, subtitleClearanceDp)
            }
        },
        onRelease = { view ->
            // Native safety: detach surface before dispose so no
            // stale PlayerView/surface survives into the next player.
            view.player = null
            onPlayerView?.invoke(null)
        },
    )
}

/**
 * Native embedded-subtitle rendering (size/position/colors) — every call below was verified
 * public in media3-ui 1.3.1. Sync is applied below this layer by the service's decoder
 * wrapper, so this styling and the custom overlay ([SubtitleOverlay]) agree.
 *
 * Both paths read the ONE [PlayerUiState.subtitle] snapshot, which is why the viewer's picked
 * colour and weight land on an embedded track exactly as they land on an external file: the
 * sheet never has to say which renderer a file happens to use. The one exception is
 * [SubtitleUiSettings.useEmbeddedStyles]: when the viewer turns it on, the native view hands
 * styling back to Media3's parsed ASS styles (colours, sizes, placement) instead of the
 * viewer's look — the overlay keeps the file's colours for external ASS either way.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun styleNativeSubtitles(view: PlayerView, state: PlayerUiState, inPip: Boolean = false, clearanceDp: Float = 72f) {
    val sv: SubtitleView = view.subtitleView ?: return
    val s = state.subtitle
    // 3729: plain native cues render in the frosted pill; the
    // rectangular Media3 plate stands down. PiP has no pill, so
    // the native view always shows there.
    // 3797: plain dialogue pills even with embedded styles on.
    sv.visibility = if (!inPip && state.nativeCuesUsePill) {
        android.view.View.GONE
    } else {
        android.view.View.VISIBLE
    }
    sv.setFractionalTextSize(
        SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.sizePercent / 100f,
        false,
    )
    // 3694: native cues seat above the bottom chrome like the
    // overlay (>=72dp), not at raw 0.08 on the seekbar.
    val paneHeightDp = if (view.height > 0) {
        view.height / view.resources.displayMetrics.density
    } else {
        0f
    }
    sv.setBottomPaddingFraction(
        if (inPip) {
            // Small window: 72dp seat would sit mid-picture.
            s.bottomFraction.coerceIn(0f, 0.15f)
        } else {
            com.raddstream.app.player.PlayerAuditPolicy
                .nativeSubtitleBottomFraction(s.bottomFraction, paneHeightDp, clearanceDp)
        },
    )
    val fontTypeface = when (s.font) {
        SubtitleFont.SERIF -> Typeface.SERIF
        SubtitleFont.MONOSPACE -> Typeface.MONOSPACE
        SubtitleFont.DEFAULT -> Typeface.DEFAULT
    }
    sv.setStyle(
        CaptionStyleCompat(
            s.colour.argb,
            if (s.textBackground) RaddCaptionPlateArgb else android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT,
            // 3797 slim fallback: low/transparent plate always
            // carries a shadow edge (NONE included) so text stays
            // readable without the big boxed plate. Size above is
            // the viewer's sizePercent, as before.
            when (s.edge) {
                SubtitleEdge.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                SubtitleEdge.SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                SubtitleEdge.NONE -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
            },
            android.graphics.Color.BLACK,
            // Bold was overlay-only until the sheet persisted the style; the native path has
            // always had a typeface slot, it was simply never filled.
            if (s.bold) Typeface.create(fontTypeface, Typeface.BOLD) else fontTypeface,
        ),
    )
    // Robo run 4: embedded styles were applied on top of the viewer's own
    // colour, so a track that styles its cues dark renders black text on a
    // black frame — invisible subtitles, and a 1.03:1 contrast flag. The
    // viewer's picked colour (bright by the SubtitleColor rule, white by
    // default) is the readable one, so it wins over whatever the file says.
    // Position/size still come from the viewer's snapshot below — unless the
    // viewer explicitly asks for the file's own styling in the sheet, in
    // which case both switches hand the native view back to Media3's parsed
    // styles. Font sizes only take effect while styles are on (Media3).
    sv.setApplyEmbeddedStyles(s.useEmbeddedStyles)
    sv.setApplyEmbeddedFontSizes(s.useEmbeddedStyles)
}

@Composable
private fun AudioOnlySurface(title: String, isPlaying: Boolean) {
    Box(Modifier.fillMaxSize().background(RaddPlayerStage), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painter = painterResource(R.drawable.ic_player_music_note), contentDescription = null, tint = RaddCurrent500, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (isPlaying) stringResource(R.string.player_audio_only_toggle)
                else stringResource(R.string.player_audio_only_paused),
                color = Color.White.copy(alpha = 0.6f),
                fontSize = brandSp(12),
            )
        }
    }

}

/** Panel slide-out settle before the one bounded surface rebind. */
internal const val SHEET_SURFACE_RESUME_DELAY_MS = 380L

/**
 * APK4625 lane D: rebind the video surface once after a sheet/panel
 * closes over it — only on the visible->hidden edge, only while the
 * viewer intends play and the player is READY. A paused, buffering,
 * ended or still-covered player is never touched. Pure.
 */
internal fun shouldRebindSurfaceAfterSheet(
    sheetWasVisible: Boolean,
    sheetNowVisible: Boolean,
    playWhenReady: Boolean,
    playbackReady: Boolean,
): Boolean = sheetWasVisible && !sheetNowVisible && playWhenReady && playbackReady

/** What a sheet close may do to the video surface. Pure. */
internal enum class SheetCloseSurfaceAction { NONE, LAYOUT_ONLY, REBIND }

/**
 * P1-6 conditional rebind: layout only while a rendered frame
 * sits on a valid surface (rebinding there tears); rebind only
 * when the surface is invalid or no first frame ever landed
 * (nothing to tear, and layout alone left the APK4625 black
 * hole). Never touches a paused/buffering/still-covered player.
 */
internal fun sheetCloseSurfaceAction(
    sheetWasVisible: Boolean,
    sheetNowVisible: Boolean,
    playWhenReady: Boolean,
    playbackReady: Boolean,
    surfaceValid: Boolean,
    firstFrameRendered: Boolean,
): SheetCloseSurfaceAction = when {
    !shouldRebindSurfaceAfterSheet(
        sheetWasVisible, sheetNowVisible, playWhenReady, playbackReady,
    ) -> SheetCloseSurfaceAction.NONE
    !surfaceValid || !firstFrameRendered -> SheetCloseSurfaceAction.REBIND
    else -> SheetCloseSurfaceAction.LAYOUT_ONLY
}

/**
 * P1-6 keepContent only same-title: returns
 * (keepContentOnPlayerReset, awaitingFirstFrame). A title/
 * episode change drops the kept frame (the previous title
 * must never paint under the new one, poster or not) until
 * the new title's first frame lands; a same-title reset
 * (quality switch, failover hop) keeps the frame as before.
 * Pure.
 */
internal fun keepContentForTitle(
    titleChanged: Boolean,
    firstFrameRendered: Boolean,
    wasAwaitingFirstFrame: Boolean,
): Pair<Boolean, Boolean> {
    val awaiting = when {
        titleChanged -> true
        firstFrameRendered -> false
        else -> wasAwaitingFirstFrame
    }
    return !awaiting to awaiting
}

/**
 * APK4625 lane D: the persistent hidden-controls back seat shows
 * exactly when chrome is hidden, the player is unlocked and not in
 * PiP — one tap exits from the TopBar back seat. Pure.
 */
internal fun hiddenBackSeatVisible(
    locked: Boolean,
    inPip: Boolean,
    chromeVisible: Boolean,
): Boolean = !locked && !inPip && !chromeVisible

/** What the More sheet's Fullscreen / Exit fullscreen row may do. Pure. */
internal enum class MoreFullscreenRowAction { COLLAPSE_TO_PORTRAIT, TOGGLE_BARS }

/**
 * "Exit fullscreen" in the landscape shape must leave landscape
 * (collapse to portrait/horizontal, same position) — flipping only
 * the system bars read as a dead exit on device (30 Dec 2026,
 * sound-only landscape). Entering fullscreen (bars shown) and the
 * horizontal shape keep the bars-only toggle. Pure.
 */
internal fun moreFullscreenRowAction(
    fullscreen: Boolean,
    horizontal: Boolean,
): MoreFullscreenRowAction =
    if (fullscreen && !horizontal) {
        MoreFullscreenRowAction.COLLAPSE_TO_PORTRAIT
    } else {
        MoreFullscreenRowAction.TOGGLE_BARS
    }

/**
 * Brightness after one drag delta. The 5% floor stops a full
 * swipe down shading the picture black, but a screen already
 * below the floor (system brightness 2%) keeps its own level as
 * the floor: the old flat coerceIn(0.05f, 1f) jumped it UP to 5%
 * on the first downward touch and the HUD then claimed 5% for a
 * drag that asked for dimmer. Pure.
 */
internal fun nextBrightness(current: Float, delta: Float): Float =
    nextBrightnessValue(current, delta)

/**
 * Volume readout value (0..2, the HUD's unit): the total gain
 * actually applied — persisted boost × gesture level, capped at
 * 200% — never the gesture level alone. Pure.
 */
internal fun volumeHudValue(audioBoostLevel: Float, userVolume: Float): Float =
    AudioBoostUi.appliedTotalPercent(audioBoostLevel, userVolume) / 100f
