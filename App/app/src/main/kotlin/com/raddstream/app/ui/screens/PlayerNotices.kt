package com.raddstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.raddstream.app.R
import com.raddstream.app.player.HandoffWhy
import com.raddstream.app.player.StartDeadline
import com.raddstream.app.player.StartPhase
import com.raddstream.app.ui.components.RaddDialogTitle
import com.raddstream.app.ui.theme.RaddCoral400
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddHudPillIdle
import com.raddstream.app.ui.theme.RaddPlayerDialog
import com.raddstream.app.ui.theme.RaddPlayerStage
import com.raddstream.app.ui.theme.brandSp


@Composable
internal fun StartNoticeCard(
    phase: StartPhase,
    title: String?,
    slowHint: Boolean = false,
    rungLabel: String? = null,
    attemptLabel: String? = null,
    // P-3: milliseconds since the load was requested (Play press) — the
    // elapsed line counts from here, so the resolve wait is counted too.
    waitElapsedMs: Long = 0,
    // 26: the three-step progress story — the viewer always knows what the wait
    // is for: finding the best version, then finding the video, then buffering. When the
    // caller passes a step label it replaces the phase's generic label.
    stepLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    onTryAnother: (() -> Unit)? = null,
    onChangeQuality: (() -> Unit)? = null,
    // App-design audit #2: the wait is never a trap — Cancel returns to
    // the detail screen at any point, even before the 8-second actions.
    onCancel: (() -> Unit)? = null,
) {
    val label = stepLabel ?: phase.label
    val spoken = if (title.isNullOrBlank()) label else stringResource(R.string.player_notice_spaced, label, title)
    // PL-5 (player polish): the card grows while the viewer waits — the hint
    // arrives ~2 s, the actions ~8 s, the elapsed line ~10 s — so on a short
    // landscape screen it can outgrow the frame. The cap keeps it inside the
    // screen (32 dp of air top and bottom, never below 200 dp or above
    // 320 dp); the Column already scrolls, so a capped card scrolls
    // instead of growing.
    if (onRetry == null && onTryAnother == null) {
        // Cinema rule: before actions are earned (8s) no big card.
        // Artwork/poster behind + tiny ring + one line only.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PlayerLoadingIndicator()
                Spacer(Modifier.height(10.dp))
                Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            }
        }
        return
    }
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    // 3669: bottom chrome now stays up during the wait, so the
    // card cap reserves its band too (was screen-32, overlapping it).
    val cardMaxHeight = (screenHeightDp.dp - 128.dp).coerceIn(200.dp, 320.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // LC-1: the notice floats over the live video frame, so it gets its own
        // solid plate — bare white over a bright frame was ~1:1. Robo run 7
        // flagged the notice's title at 1.06:1: the old plate was RaddHudCard,
        // black at 60% — over a bright frame it composites to mid-grey, and
        // the 65%-white title on that mid-grey is ~3.5:1, under the 4.5:1
        // floor (the old ">= 7:1 over any frame" only holds for full white).
        // The plate is now the solid stage colour and the title is full
        // white, so the reading no longer depends on the frame behind it.
        // The plate never animates with the chrome fade: it is either up, or
        // it is gone.
        Surface(
            color = RaddPlayerStage,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .widthIn(max = 420.dp)
                .heightIn(max = cardMaxHeight),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .semantics(mergeDescendants = true) { contentDescription = spoken },
            ) {
            PlayerLoadingIndicator()
            Spacer(Modifier.height(14.dp))
            Text(
                label,
                color = Color.White,
                // The mockup's "Preparing…" is the card's bold
                // headline, not body text.
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            // The finding card's reassurance (Stitch popups mockup): while
            // the wait is still finding — the best version, then the video —
            // say what it is doing. Buffering is past finding, so the line
            // does not follow it there.
            if (label == stringResource(R.string.player_step_finding) ||
                label == stringResource(R.string.player_step_warming)
            ) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.player_finding_note),
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
            if (!title.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    title,
                    // Robo run 7: the 65%-white title on the old translucent
                    // plate read 1.06:1. Full white on the solid plate.
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Session 121 (P-36): which copy is being tried, out of how many — the
            // wait reads as progress through the failover ladder, not a freeze.
            if (!attemptLabel.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    attemptLabel,
                    // Robo run 7: 60% white on the old plate was under the
                    // floor over a bright frame. 85% is the floor the audit
                    // allows for these sub-lines.
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
            // The soft hint (§5 P5, past two seconds): the wait is normal, and here is
            // which rung is being found — so a long start reads as work, not a freeze.
            if (slowHint) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.player_start_slow),
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                if (!rungLabel.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.player_quality_label, rungLabel),
                        // Robo run 7: same as the attempt line above — 60%
                        // white was under the floor over a bright frame.
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            // P-3: the 20 s wait is narrated but showed no elapsed time. The
            // line counts from the request (Play press), so the resolve wait
            // is counted too — and it stands on its own threshold (past ten
            // seconds), not inside the slow-hint block, because the stage
            // clock starts at the URL and the resolve runs before it.
            val elapsedLine = StartDeadline.formatWaitElapsed(rungLabel, waitElapsedMs)
            if (elapsedLine != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    elapsedLine,
                    // Robo run 7: same as the attempt line above — 60%
                    // white was under the floor over a bright frame.
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
            // The actions (§5 P5, past eight seconds): retry the same attempt, or jump to
            // the next version now instead of waiting for the silent failover to get there.
            // D-40: real buttons, not plain green text links — a press target the
            // viewer can see is a press target the viewer will find.
            if (onRetry != null || onTryAnother != null || onCancel != null) {
                Spacer(Modifier.height(12.dp))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    onRetry?.let {
                        OutlinedButton(onClick = it, modifier = Modifier.heightIn(min = MinControlTarget)) {
                            Text(stringResource(R.string.player_retry_same_copy), color = Color.White)
                        }
                    }
                    onTryAnother?.let {
                        // The mockup's dark pill, not an outline: this is
                        // the card's one action, and the pill is the shape
                        // the viewer is meant to find.
                        Button(
                            onClick = it,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RaddHudPillIdle,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(28.dp),
                            modifier = Modifier.heightIn(min = MinControlTarget),
                        ) {
                            Text(stringResource(R.string.player_next_print), color = Color.White)
                        }
                    }
                    onCancel?.let {
                        TextButton(onClick = it, modifier = Modifier.heightIn(min = MinControlTarget)) {
                            Text(stringResource(R.string.player_cancel), color = Color.White)
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * 3797 compact give-up card: a plain Dialog + Surface, NOT AlertDialog.
 * AlertDialog stacked icon + title + message + a scroll-capped confirm
 * column ((screen-180).coerceIn(140,320)); on a ~360dp landscape screen
 * the header reserve ate the cap and Change quality / Back clipped
 * below the fold behind a scroll nobody finds. This card budgets the
 * whole height once: header row (icon + title), one message (max 2
 * lines), three full-width 40dp primaries (Retry same copy / Change
 * quality / Back to details — always visible, never ellipsised, no
 * scroll), then compact 32dp secondaries in a wrapping row. Total
 * ~282dp, inside heightIn(max = screenHeight - 32) on landscape.
 * Bottom chrome is suppressed by the caller while this card shows
 * (playerBottomChromeVisible: blockingCardVisible), so nothing sits
 * under the card. Outside tap does nothing (3718: it ate taps aimed
 * at top-bar controls); Back exits to details; Keep waiting stays.
 */
@Composable
internal fun GiveUpCard(
    message: String,
    why: HandoffWhy,
    hostName: String? = null,
    onRetry: () -> Unit,
    onExternal: () -> Unit,
    onDismiss: () -> Unit,
    onBackToDetails: () -> Unit,
    onTryAnother: (() -> Unit)? = null,
    onChangeQuality: (() -> Unit)? = null,
    onPlaySomething: (() -> Unit)? = null,
    onHomeClick: (() -> Unit)? = null,
) {
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    Dialog(
        onDismissRequest = onBackToDetails,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            color = RaddPlayerDialog.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(max = (screenHeightDp - 32).coerceAtLeast(200).dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp)
                            .background(RaddCurrent500.copy(alpha = 0.16f), CircleShape)
                            .border(1.dp, RaddCurrent500.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_action_warning),
                            contentDescription = null,
                            tint = RaddCurrent500,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                    RaddDialogTitle(
                        text = when (why) {
                            HandoffWhy.DOWNLOAD_ONLY -> stringResource(R.string.player_giveup_download_only)
                            HandoffWhy.NO_CANDIDATE_LEFT -> stringResource(R.string.player_giveup_no_candidate)
                            HandoffWhy.START_TIMEOUT -> stringResource(R.string.player_giveup_timeout)
                            HandoffWhy.EXPIRED_LINK -> stringResource(R.string.player_giveup_expired)
                            HandoffWhy.GATE_REFUSED -> stringResource(R.string.player_giveup_gate_refused)
                            HandoffWhy.RATE_LIMITED -> stringResource(R.string.player_giveup_rate_limited)
                            HandoffWhy.STALLED -> stringResource(R.string.player_giveup_stalled)
                        },
                        color = Color.White,
                    )
                    }
                }
                Text(
                    message,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = brandSp(12),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!hostName.isNullOrBlank()) {
                    Text(
                        stringResource(R.string.player_host, hostName),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = brandSp(12),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = RaddCurrent500, contentColor = Color.Black),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                ) {
                    Text(stringResource(R.string.player_retry_same_copy), fontWeight = FontWeight.SemiBold, fontSize = brandSp(14), maxLines = 1, textAlign = TextAlign.Center)
                }
                onChangeQuality?.let {
                    OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(999.dp)) {
                        Text(stringResource(R.string.player_manual_quality), color = RaddCurrent500, fontSize = brandSp(14), fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
                OutlinedButton(onClick = onBackToDetails, modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.player_back_to_details), color = Color.White, fontSize = brandSp(14), maxLines = 1, textAlign = TextAlign.Center)
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    onTryAnother?.let {
                        TextButton(onClick = it, modifier = Modifier.height(32.dp)) {
                            Text(stringResource(R.string.player_next_print), color = Color.White.copy(alpha = 0.85f), fontSize = brandSp(12), maxLines = 1)
                        }
                    }
                    onPlaySomething?.let {
                        TextButton(onClick = it, modifier = Modifier.height(32.dp)) {
                            Text(stringResource(R.string.player_play_something), color = Color.White.copy(alpha = 0.85f), fontSize = brandSp(12), maxLines = 1)
                        }
                    }
                    TextButton(onClick = onExternal, modifier = Modifier.height(32.dp)) {
                        Text(stringResource(R.string.player_open_external), color = Color.White.copy(alpha = 0.85f), fontSize = brandSp(12), maxLines = 1)
                    }
                    if (why == HandoffWhy.EXPIRED_LINK) {
                        onHomeClick?.let { goHome ->
                            TextButton(onClick = goHome, modifier = Modifier.height(32.dp)) {
                                Text(stringResource(R.string.player_home), color = RaddCurrent500, fontSize = brandSp(12), maxLines = 1)
                            }
                        }
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.height(32.dp)) {
                        Text(stringResource(R.string.player_keep_waiting), color = Color.White.copy(alpha = 0.7f), fontSize = brandSp(12), maxLines = 1)
                    }
                }
            }
        }
    }
}
