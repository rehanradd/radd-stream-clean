package com.raddstream.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.player.MediaSegment
import com.raddstream.app.player.MediaSegmentType
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.showInPlaybackNext
import com.raddstream.app.player.ScreenZone
import com.raddstream.app.player.formatSpeedLabel
import com.raddstream.app.player.ScrubThumbnails
import com.raddstream.app.player.subtitles.SubtitleOffset
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.theme.MxBlue
import com.raddstream.app.ui.theme.MxVolumeHot
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddHudPillIdle
import com.raddstream.app.ui.theme.RaddHudToast
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.paint
import com.raddstream.app.viewmodel.formatTime
import com.raddstream.app.ui.theme.RaddTokens
import kotlinx.coroutines.delay
import kotlin.math.roundToInt


// ── 4. Transient feedback ──────────────────────────────────────────────────────

/**
 * The accumulated double-tap total as words: sign from the SIDE tapped
 * (a boundary-clamped 0 still knows its direction), seconds honest to
 * a tenth when the file edge cut the jump short ("+3.5s", never a
 * rounded-up "+4s" or a stale "+10s"). Pure.
 */
internal fun rippleLabel(zone: ScreenZone, deltaMs: Long): String {
    val sign = if (zone == ScreenZone.LEFT) "-" else "+"
    val absMs = kotlin.math.abs(deltaMs)
    val seconds = if (absMs % 1000L == 0L || absMs < 100L) {
        (absMs / 1000L).toString()
    } else {
        (absMs / 1000L).toString() + "." + ((absMs % 1000L) / 100L).toString()
    }
    return sign + seconds + "s"
}

/** Accumulated ripple total: a boundary-clamped 0 keeps the prior
 *  total (left at 0:05: -5s then -0 must stay -5s, never "-0s");
 *  opposite-sign only resets. Pure. */
internal fun accumulateRippleDelta(previousDeltaMs: Long?, deltaMs: Long): Long = when {
    previousDeltaMs == null -> deltaMs
    deltaMs == 0L -> previousDeltaMs
    previousDeltaMs == 0L -> deltaMs
    (previousDeltaMs >= 0) == (deltaMs >= 0) -> previousDeltaMs + deltaMs
    else -> deltaMs
}

@Composable
internal fun DoubleTapRipple(state: PlayerUiState) {
    // A held copy, not the live state: the 900 ms lifetime ends by setting the ripple to null,
    // and the semicircle that is fading out still has to name the side and the total it showed.
    // Reading the live value first means the frame a tap lands on is never the previous one's.
    var held by remember { mutableStateOf(state.ripple) }
    LaunchedEffect(state.ripple) { state.ripple?.let { held = it } }
    val ripple = state.ripple ?: held ?: return
    val forward = ripple.zone != ScreenZone.LEFT
    val label = rippleLabel(ripple.zone, ripple.deltaMs)
    val alignment = when (ripple.zone) {
        ScreenZone.LEFT -> Alignment.CenterStart
        ScreenZone.RIGHT -> Alignment.CenterEnd
        ScreenZone.CENTER -> Alignment.Center
    }
    // MX side semicircle: flat against the tapped edge, round toward the
    // picture, one accumulated total (+10, +20, +40 as taps stack). The
    // old pill floated inset with a fixed "10" icon that lied at every
    // total past the first tap; the fast-forward glyph carries no number.
    val shape = when (ripple.zone) {
        ScreenZone.LEFT -> RoundedCornerShape(topEnd = 72.dp, bottomEnd = 72.dp)
        ScreenZone.RIGHT -> RoundedCornerShape(topStart = 72.dp, bottomStart = 72.dp)
        ScreenZone.CENTER -> RoundedCornerShape(999.dp)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = alignment) {
        val reduceMotion = rememberReduceMotion()
        AnimatedVisibility(
            visible = state.ripple != null,
            enter = fadeIn(if (reduceMotion) tween(REDUCED_MOTION_FADE_MS) else RaddMotion.fastEffects()),
            exit = fadeOut(if (reduceMotion) tween(REDUCED_MOTION_FADE_MS) else RaddMotion.defaultEffects()),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.45f),
                shape = shape,
                modifier = Modifier
                    .size(width = 84.dp, height = 144.dp)
                    .semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = label
                    },
            ) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_player_fast_forward),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(28.dp)
                            .graphicsLayer { if (!forward) scaleX = -1f },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        label,
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}

internal sealed class Hud {
    // The nonce is load-bearing, not decoration: at the cap/floor a
    // continued drag produces the SAME value, and an equal Hud neither
    // recomposes nor restarts the caller's LaunchedEffect(hud) lifetime
    // — the readout vanished mid-drag while the finger was still moving.
    // A fresh nonce per drag event keeps it up until the finger stops,
    // the same trick the double-tap ripple already uses.
    data class Brightness(val value: Float, val nonce: Long = 0L) : Hud()
    data class Volume(val value: Float, val nonce: Long = 0L) : Hud()
    /** A subtitle-gesture readout, shown as a pill. The value travels; the label is
     *  formatted where it is drawn, because the gesture lanes cannot call stringResource. */
    data class Subtitle(val value: SubtitleHudValue) : Hud()
}

/**
 * Cinema player (Nov 2026): the chrome budget, in one place, so the 95/5 rule is
 * a number, not a feeling. TopBar 56dp + BottomControls 56dp = 112dp of chrome
 * on a 411dp-tall landscape phone — 63% of the picture stays video while the
 * chrome is up, 100% once the 5s auto-hide fires. The 48dp press target never
 * shrinks; only the visible glyphs do.
 */
internal object CinemaChrome {
    const val TOP_BAR_MIN_DP = 56
    /** P4 (player fixes): the top bar for a two-line title — 2×20sp title + 12sp subtitle + padding. */
    const val TOP_BAR_TWO_LINE_DP = 72 // legacy: bar height is fixed now, title lines never grow it
    /** Visual overhaul (13 Dec 2026): one seek row only — 48dp scrubber
     * touch height + 8dp bottom padding. Transport is centre-only and
     * tools are in the top bar, so no second row is budgeted. */
    const val BOTTOM_BAR_MIN_DP = 56
    const val HUD_LIFETIME_MS = 1500L // batch4b MX visible
    const val MIN_TOUCH_TARGET_DP = 48

    /** Share of the picture that stays video while the chrome is up, on a screen
     *  [screenHeightDp] tall in landscape. */
    fun videoSharePercent(screenHeightDp: Int): Float {
        if (screenHeightDp <= 0) return 0f
        val chrome = TOP_BAR_MIN_DP + BOTTOM_BAR_MIN_DP
        return (screenHeightDp - chrome).coerceAtLeast(0) / screenHeightDp.toFloat()
    }
}

/** Which screen edge a gesture readout rides. Volume is the LEFT half's
 *  gesture, brightness the RIGHT half's — the indicator sits on the opposite
 *  side from the finger, so the hand never hides it (owner rule).
 *  Boost has no edge readout: its one seat is the top slider (BoostBadge). */
internal enum class EdgeSide { LEFT, RIGHT }

internal enum class EdgeKind { BRIGHTNESS, VOLUME }

/** The paint-only shape of the edge indicator: side, level, kind. The subtitle
 *  readout is a centred pill, never an edge line, so it maps to null. */
internal data class EdgeIndicatorSpec(
    val side: EdgeSide,
    val fraction: Float,
    val kind: EdgeKind,
)

// Locked seat width: widest readout ("200%") fits, so 5% -> 100% ->
// 200% never widens the column and walks the track/icon inward
// mid-drag (landscape seats-locked rule applied to the HUD itself).
internal const val EDGE_SEAT_WIDTH_DP = 40

internal fun edgeIndicatorSpec(hud: Hud): EdgeIndicatorSpec? = when (hud) {
    // NaN-safe: coerceIn passes NaN through, and a NaN fraction reaches
    // fillMaxHeight / roundToInt, which throw. A non-finite level reads
    // as an empty track, never a crash in transient paint.
    is Hud.Brightness -> EdgeIndicatorSpec(
        EdgeSide.LEFT,
        if (hud.value.isFinite()) hud.value.coerceIn(0f, 1f) else 0f,
        EdgeKind.BRIGHTNESS,
    )
    is Hud.Volume -> EdgeIndicatorSpec(
        EdgeSide.RIGHT,
        if (hud.value.isFinite()) (hud.value / 2f).coerceIn(0f, 1f) else 0f,
        EdgeKind.VOLUME,
    )
    is Hud.Subtitle -> null
}

/** The one percent both the visible number and the spoken label use,
 *  derived from the clamped spec — never the raw value, which could
 *  announce 250% over a track already pinned at its 200% end. Pure. */
internal fun edgePercent(spec: EdgeIndicatorSpec): Int =
    ((if (spec.kind == EdgeKind.VOLUME) spec.fraction * 2f else spec.fraction) * 100f).roundToInt()

/**
 * What a subtitle gesture changed — a value, not a sentence. The lanes report these and the
 * pill formats them, the same split the brightness/volume edge lines already use.
 */
internal sealed interface SubtitleHudValue {
    data class Delay(val delayMs: Long) : SubtitleHudValue
    data class Size(val percent: Int) : SubtitleHudValue
    data class Position(val percent: Int) : SubtitleHudValue
    data class LineJump(val next: Boolean) : SubtitleHudValue
}

/**
 * Gesture feedback as a slim line on the screen edge — never a card in the middle of the
 * picture. Volume rides the RIGHT edge, brightness the LEFT — opposite the gesture hand
 * (owner rule, see [edgeIndicatorSpec]). MX order: the percentage on TOP, then the icon, then the track — the number is
 * the first thing read, not a footnote under the bar. The lifetime lives in the caller's
 * `LaunchedEffect(hud)`, so this is paint only. The number is visual only
 * (`clearAndSetSemantics`): the icon's spoken label ("Volume 80%") already carries it.
 * Horizontal minimal: a short pane (the 16:9 horizontal skin) gets a short track, so the
 * readout never towers over the small picture; landscape height is unchanged.
 */
@Composable
internal fun EdgeFeedbackLine(hud: Hud) {
    // The subtitle readout is a centred pill (SubtitleToast), not an edge line.
    val spec = edgeIndicatorSpec(hud) ?: return
    // The spoken label and painted percent read the SAME clamped
    // fraction the track shows — never the raw value, which could
    // announce 250% over a track pinned at 200% (or throw on NaN).
    val percent = edgePercent(spec)
    val label = when (spec.kind) {
        EdgeKind.BRIGHTNESS -> stringResource(R.string.player_brightness, percent)
        EdgeKind.VOLUME -> stringResource(R.string.player_volume, percent)
    }
    val icon = when (spec.kind) {
        EdgeKind.BRIGHTNESS -> painterResource(R.drawable.ic_player_brightness_medium)
        EdgeKind.VOLUME -> painterResource(
            if (spec.kind == EdgeKind.VOLUME && spec.fraction <= 0f) {
                R.drawable.ic_player_volume_muted
            } else {
                R.drawable.ic_player_volume_up
            },
        )
    }
    BoxWithConstraints(
        Modifier.fillMaxSize(),
        // Physical edges, never CenterStart/CenterEnd: the gesture halves are
        // physical x, so in an RTL locale start/end would paint the readout
        // under the gesturing finger — the exact thing the owner rule forbids.
        contentAlignment = if (spec.side == EdgeSide.LEFT) {
            androidx.compose.ui.BiasAlignment(-1f, 0f)
        } else {
            androidx.compose.ui.BiasAlignment(1f, 0f)
        },
    ) {
        val trackHeight = if (maxHeight < 300.dp) 56.dp else 96.dp
        Column(
            // F-04: transient paint with a polite live region, merged so
            // the icon's spoken label ("Volume 80%") is the announced text.
            Modifier
                .padding(horizontal = 12.dp)
                .width(EDGE_SEAT_WIDTH_DP.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // MX: % on top.
            Text(
                text = stringResource(R.string.player_percent, percent),
                color = Color.White,
                fontSize = brandSp(12),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Spacer(Modifier.height(6.dp))
            Icon(painter = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .width(6.dp)
                    .height(trackHeight)
                    .background(Color.White.copy(alpha = 0.25f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(spec.fraction)
                        .align(Alignment.BottomCenter)
                        .background(
                            if (spec.kind == EdgeKind.VOLUME) Brush.verticalGradient(listOf(MxVolumeHot, MxBlue))
                            else Brush.verticalGradient(listOf(Color.White, Color.White)),
                        ),
                )
            }
        }
    }
}

@Composable
internal fun ScrubToast(
    target: Long,
    durationMs: Long,
    /** The sprite-sheet frame for the target's bucket, or null when that stretch was never watched. */
    thumbnail: Bitmap?,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // Horizontal minimal: in the short 16:9 pane the 160x90 thumbnail
        // would cover the picture and the 108dp seat sits mid-frame — the
        // time pill alone, just above the 54dp bottom row. Landscape
        // (tall pane) keeps the thumbnail seat unchanged.
        val compactPane = maxHeight < 300.dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = if (compactPane) 110.dp else 108.dp),
        ) {
            // The thumbnail: a captured cell of the sprite sheet, shown only
            // when the target's bucket has a frame (P2-5, B-23 — no second
            // player any more). Until then, or when the stretch was never
            // watched, only the time shows — never a frame from another scene.
            if (thumbnail != null && !compactPane) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                    modifier = Modifier
                        .size(
                            ScrubThumbnails.THUMBNAIL_WIDTH_DP.dp,
                            ScrubThumbnails.THUMBNAIL_HEIGHT_DP.dp,
                        )
                        .padding(bottom = 8.dp),
                )
            }
            Surface(
                color = RaddHudToast,
                shape = MaterialTheme.shapes.small,
                // F-04: the scrub readout is a transient toast — a polite
                // live region so TalkBack announces the target time as it
                // moves. Merged so the time text is the announced text.
                modifier = Modifier.semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                },
            ) {
                Text(
                    stringResource(R.string.player_time_of, target.formatTime(), durationMs.formatTime()),
                    color = Color.White,
                    fontSize = brandSp(12),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * The subtitle-gesture readout: the same pill shape as the scrub toast, same seat above the
 * subtitles, one value and nothing else — the delay, the size, the seat, or the line jumped
 * to. It shares the 800 ms lifetime of the other HUDs (`LaunchedEffect(hud)`).
 */
@Composable
internal fun SubtitleToast(value: SubtitleHudValue) {
    val text = when (value) {
        is SubtitleHudValue.Delay -> stringResource(
            R.string.player_subtitle_sync,
            SubtitleOffset.format(value.delayMs),
        )
        is SubtitleHudValue.Size -> stringResource(R.string.player_subtitle_size, value.percent)
        is SubtitleHudValue.Position -> stringResource(R.string.player_subtitle_position, value.percent)
        is SubtitleHudValue.LineJump -> stringResource(
            if (value.next) R.string.player_subtitle_next_line else R.string.player_subtitle_previous_line,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Surface(
            color = RaddHudToast,
            shape = MaterialTheme.shapes.small,
            // Landscape seat 116dp (above the bottom bar, clear of the
            // scrub pill's 108dp centre seat by width, not height: the
            // subtitle pill is narrow and centred, skip/next own the
            // right). Short horizontal pane: 64dp, above its bottom row.
            // F-04: polite live region, merged so the pill's own text is
            // what TalkBack announces when a subtitle gesture lands.
            modifier = Modifier
                .padding(bottom = if (maxHeight < 300.dp) 64.dp else 116.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                text,
                color = Color.White,
                fontSize = brandSp(12),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * The ONE boost feedback: a top slider + honest speed label in a single
 * pill. The old shape narrated twice — a top badge saying only "Faster"
 * plus a right-edge strip — and neither named the speed, so a 3x viewer
 * boosted to 3x read the same as a 2x boost. [speed] is the speed
 * actually running (boostSpeedFor while held, the restored own speed
 * for the brief release feedback); the slider fill is speed/4, the
 * player's own ceiling. A null [speed] renders nothing: the legacy
 * PlayerScreen call site (`if (boosting) BoostBadge()`) is the duplicate
 * this removes — the live one is composed by the gesture plane, which
 * knows the speed and the release moment. Caller cleanup is owed there.
 */
@Composable
internal fun BoostBadge(speed: Float? = null, released: Boolean = false) {
    val shown = speed ?: return
    val label = formatSpeedLabel(shown)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Surface(
            color = RaddCurrent500.copy(alpha = if (released) 0.75f else 1f),
            shape = MaterialTheme.shapes.small,
            // Seat clears the top bar (64dp, as the old badge).
            // F-04: polite live region, merged so the speed label is
            // what TalkBack announces when boost starts and releases.
            modifier = Modifier
                .padding(top = 64.dp)
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = label
                },
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_fast_forward),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    label,
                    color = Color.Black,
                    fontSize = brandSp(14),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                Spacer(Modifier.width(8.dp))
                // The slider: one track, fill = speed against the 4x ceiling.
                Box(
                    Modifier
                        .width(96.dp)
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(999.dp)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((shown / 4f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Color.Black, RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}

/**
 * MX #4 — the Skip Intro / Skip Recap pill. Bottom-right above the
 * controls, jade like the boost badge so it reads as a primary action,
 * with the segment's own label ("Skip Intro", never a generic "Skip").
 * A tap seeks to the window's end — or to the end of the file for an
 * open-ended credits window — through the ViewModel's [skipActiveSegment].
 * PL-3 (player polish): the X dismisses the pill WITHOUT seeking — the
 * old pill could only be dismissed by tapping it, which sought. The seat
 * is 120 dp, not 152: the subtitle seat slider runs to 30% of the video
 * height, which puts two lines of subtitles right where the old 152 dp
 * pill sat; the spacious pass moves the pill down to 120 dp, still clear
 * of the bottom bar. Internal (not private) so PlayerMockupTest can compose it
 * directly.
 */
@Composable
internal fun SkipSegmentButton(
    segment: MediaSegment,
    onSkip: () -> Unit,
    onDismiss: () -> Unit = {},
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        val compactPane = maxHeight < 300.dp
        Surface(
            color = RaddCurrent500,
            shape = MaterialTheme.shapes.small,
            // PL-3: 120 dp clears the subtitle zone and the slimmer bottom
            // bar (see the seat note above).
            modifier = Modifier.padding(end = 16.dp, bottom = if (compactPane) 110.dp else 120.dp),
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.heightIn(min = 48.dp).clickableNoRipple { onSkip() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painter = painterResource(R.drawable.ic_player_fast_forward), contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            when (segment.type) {
                                MediaSegmentType.INTRO -> R.string.player_skip_intro
                                MediaSegmentType.RECAP -> R.string.player_skip_recap
                                MediaSegmentType.CREDITS -> R.string.player_skip_credits
                                MediaSegmentType.PREVIEW -> R.string.player_skip_preview
                            },
                        ),
                        color = Color.Black, fontSize = brandSp(12), fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(4.dp))
                // PL-3: the dismiss X — a refusal, not a seek. The label
                // keeps its own clickable so the X never seeks by accident.
                // Spacious pass: the X is a full 48dp target now (the
                // glyph stays 14dp); the old 28dp button was under the
                // 48dp floor.
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_close),
                        contentDescription = stringResource(R.string.player_close),
                        tint = Color.Black.copy(alpha = 0.7f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

/**
 * De-collided pill seats, bottom-right stack: Skip owns 120dp; Next
 * alone takes the same 120dp seat, and above Skip it takes 180dp
 * (120 + 52 pill + 8 gap). The caller's legacy 84/132dp values put
 * Next over the bottom chrome/subtitles alone and over Skip itself
 * (132 < 120+52) when both showed. Pure.
 */
internal fun nextEpisodePillBottomDp(requested: Dp): Dp =
    if (requested > 100.dp) 180.dp else 120.dp

/**
 * REA #1: the in-playback Next Episode pill — the same bottom-right seat
 * as [SkipSegmentButton], dark instead of jade so the two never read
 * as the same action. Shown only in the last 30 s with a prepared
 * successor (see [showInPlaybackNext]); the tap is the same path as
 * the end card's Next button. The seat is de-collided by
 * [nextEpisodePillBottomDp]: 120 dp alone, 180 dp above Skip, so the
 * two pills never cover each other or the subtitle seat. PL-3 (player
 * polish): the X dismisses the pill WITHOUT advancing — the old pill
 * could only be dismissed by tapping it, which changed episode.
 */
@Composable
internal fun NextEpisodePill(
    bottomPadding: Dp,
    onClick: () -> Unit,
    onDismiss: () -> Unit = {},
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        val compactPane = maxHeight < 300.dp
        Surface(
            color = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(999.dp),
            border = androidx.compose.foundation.BorderStroke(RaddTokens.Border.Hairline, Color.White.copy(alpha = 0.18f)),
            modifier = Modifier.padding(end = 16.dp, bottom = if (compactPane) (if (bottomPadding > 100.dp) 166.dp else 110.dp) else nextEpisodePillBottomDp(bottomPadding)),
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.heightIn(min = 48.dp).clickableNoRipple { onClick() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painter = painterResource(R.drawable.ic_player_skip_next), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.player_next_episode), color = Color.White, fontSize = brandSp(12), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(4.dp))
                // PL-3: the dismiss X — a refusal, not an advance. The label
                // keeps its own clickable so the X never advances by accident.
                // Spacious pass: the X is a full 48dp target now (the
                // glyph stays 14dp); the old 28dp button was under the
                // 48dp floor.
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_close),
                        contentDescription = stringResource(R.string.player_close),
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
