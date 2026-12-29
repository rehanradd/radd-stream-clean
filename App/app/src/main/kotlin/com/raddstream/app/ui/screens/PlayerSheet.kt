package com.raddstream.app.ui.screens

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raddstream.app.ui.theme.MxBlue
import com.raddstream.app.ui.theme.RaddInk950
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddPlayerSheet
import com.raddstream.app.ui.theme.RaddTokens
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
/**
 * One container for every player sheet. Portrait keeps the bottom sheet;
 * landscape opens a right-side panel (~40% wide, max 320dp) so the video
 * stays visible and playing on the left — a sheet over the whole picture
 * is the YouTube-landscape complaint, and a panel clipped at the right
 * edge is the MX defect. The panel scrolls inside its capped width, the
 * video side is never dimmed, and tapping it (or Back) dismisses. The
 * panel paints the same surface as the rest of the chrome (#121212) with a
 * 20dp left corner radius and a 1px white 8% border, so it reads as a
 * sheet, not a bare column of rows.
 *
 * The landscape Back lives HERE, in the sheet container — the same role
 * ModalBottomSheet's own back handling plays in portrait — while
 * PlayerScreenContent keeps the single fallback handler that exits the
 * player. A panel that is showing wins the press (registered later);
 * with nothing showing, Back pops the player instead of doing nothing.
 */
@Composable
internal fun PlayerSheet(
    onDismiss: () -> Unit,
    containerColor: Color = RaddPlayerSheet,
    content: @Composable ColumnScope.() -> Unit,
) {
    // MX blue accent for every switch/slider/checkbox in player sheets.
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = MxBlue)) {
    PlayerSheetBody(onDismiss, containerColor, content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheetBody(
    onDismiss: () -> Unit,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (!isLandscape) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            // 3710: partial expansion clipped Save rows below fold.
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = containerColor,
            dragHandle = {
                Box(Modifier.padding(top = 10.dp).width(44.dp).height(4.dp).clip(RaddTokens.Shape.Pill).background(MxBlue))
            },
        ) {
            // Overflow inset: sheet rows must clear the navigation bar —
            // the last row (lock/report) sat under 3-button nav.
            Column(Modifier.navigationBarsPadding()) { content() }
        }
    } else {
        // Round 6: the landscape panel slides in from the right on the
        // expressive spatial spring (defaultSpatial) — the portrait
        // ModalBottomSheet already slides on M3's own spring, but this
        // panel used to appear instantly. The dismiss is intercepted so
        // the panel slides back out before the caller removes it; a
        // second dismiss while one is already running is dropped.
        val panelOffset = remember { Animatable(360.dp, Dp.VectorConverter) }
        val scope = rememberCoroutineScope()
        var dismissing by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            // 3718: a cancelled slide-in must not leave the panel
            // parked off-screen with its tap-eating overlay up — the
            // sheet flag was set, CC/PiP taps landed on the invisible
            // overlay, and nothing visibly opened.
            try {
                panelOffset.animateTo(0.dp, RaddMotion.defaultSpatial())
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    panelOffset.snapTo(0.dp)
                }
                throw cancelled
            }
        }
        fun requestDismiss() {
            if (dismissing) return
            dismissing = true
            scope.launch {
                // 3718: onDismiss in finally — a cancelled slide-out
                // used to strand dismissing=true with the flag still
                // set and the overlay eating every later tap.
                try {
                    panelOffset.animateTo(360.dp, RaddMotion.defaultSpatial())
                } finally {
                    onDismiss()
                }
            }
        }
        BackHandler(onBack = ::requestDismiss)
        BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }) {
            // P1-11: dismiss area is exactly the video side —
            // everything left of the panel. The old fixed 0.6
            // fraction left a dead tap strip between it and the
            // capped panel (up to ~192dp on tablet).
            val panelWidth = minOf(maxWidth * 0.38f, 320.dp)
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(maxWidth - panelWidth)
                    .clickableNoRipple { requestDismiss() },
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = panelOffset.value)
                    .width(panelWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
                    .background(RaddInk950.copy(alpha = 0.94f))
                    .border(RaddTokens.Border.Hairline, Color.White.copy(alpha = 0.08f), RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)),
            ) {
                // Robo #10 (APK 757): this Column used to scroll itself, and
                // every sheet it wraps scrolls itself too (SubtitleSettings,
                // Tracks, More, PrintLog) — a vertical scroller inside a
                // vertical scroller, measured with infinite constraints, so
                // opening any of those sheets sideways crashed with
                // "Vertically scrollable component was measured with an
                // infinity maximum height constraints". One scroller owns
                // the column: the panel never scrolls, each sheet scrolls
                // its own content (the four plain sheets gained their own
                // scroll in the same change, so a long quality list still
                // scrolls in the landscape panel).
                Column(
                    // Overflow inset: landscape panel is full-height at
                    // the right edge — safeDrawing keeps rows off the
                    // cutout and the side navigation bar.
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    content()
                }
            }
        }
    }
}
