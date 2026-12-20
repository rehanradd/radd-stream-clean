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
import com.raddstream.app.ui.components.RaddDialogTitle
import com.raddstream.app.ui.theme.RaddCoral400
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddHudPillIdle
import com.raddstream.app.ui.theme.RaddPlayerDialog
import com.raddstream.app.ui.theme.RaddPlayerStage
import com.raddstream.app.ui.theme.brandSp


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
