package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.player.CalibrationState
import com.raddstream.app.ui.components.RaddDialogTitle
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddHudPillIdle
import com.raddstream.app.ui.theme.RaddPlayerDialog
import com.raddstream.app.ui.theme.RaddPlayerStage
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.paint
import com.raddstream.app.viewmodel.formatTime


// ── Dialogs ────────────────────────────────────────────────────────────────────

/**
 * The resume offer as a centred card (Stitch popups mockup): "Resume
 * from 01:12:44?" bold, a jade-filled Resume pill, and a dark Start over
 * pill beneath. Tapping Resume resumes from where viewing
 * stopped; "Start over" is the only way back to the beginning. PL-16 / PL-8
 * (7 Dec 2026): the offer waits for the viewer — there is no auto-dismiss
 * and no auto-resolve; the old ~3 s auto-resume timer in the caller is
 * deleted, so the card waits for an explicit tap. The old chip's X is
 * gone — its job (resume now) is the Resume pill.
 */
@Composable
internal fun ResumeChip(offerMs: Long, onResume: () -> Unit, onStartOver: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            color = RaddPlayerStage,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp),
        ) {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.player_resume_chip, offerMs.formatTime()),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                // Spacious pass: the two actions share ONE 48dp row —
                // Resume jade-filled left, Start over dark right — instead
                // of two stacked full-width buttons. Buttons only:
                // a whole-card click nested over them double-fired
                // Resume (APK4740 duplicate dialog/load).
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onResume,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RaddCurrent500,
                            contentColor = Color.Black,
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.weight(1f).heightIn(min = MinControlTarget),
                    ) {
                        Text(
                            stringResource(R.string.player_resume),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    Button(
                        onClick = onStartOver,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RaddHudPillIdle,
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.weight(1f).heightIn(min = MinControlTarget),
                    ) {
                        Text(stringResource(R.string.player_start_over), maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * PL-2: the sponsor break dialog is gone, with the placeholder ad it rendered.
 * Episode advance no longer gates on a fake ad — the countdown advances directly
 * — and the policy seam (AdSlotPolicy, AdSlot) stays in the player package
 * for the day a real ad is wired, with its pure tests as the proof.
 */
@Composable
internal fun CalibrationDialog(
    state: CalibrationState,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(state.targetEpisode.coerceAtLeast(1).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RaddPlayerDialog,
        title = { RaddDialogTitle(stringResource(R.string.player_calibration_title), color = Color.White) },
        text = {
            Column {
                Text(
                    state.warning ?: stringResource(R.string.player_calibration_body),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = brandSp(14),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text(stringResource(R.string.player_episode_number), color = Color.White.copy(alpha = 0.6f)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            text.toIntOrNull()?.let { onConfirm(it) } ?: onDismiss()
                        },
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { text.toIntOrNull()?.let { onConfirm(it) } ?: onDismiss() },
            ) { Text(stringResource(R.string.player_mark_position), color = RaddCurrent500) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_cancel), color = Color.White.copy(alpha = 0.7f)) }
        },
    )
}

@Composable
internal fun PlayFromDialog(
    onSubmit: (Long) -> Unit,
    onDismiss: () -> Unit,
    // 3902: the field opens at the CURRENT position, never 0:00 —
    // tapping Go untouched used to restart the title from zero.
    initialMs: Long = 0L,
    durationMs: Long = 0L,
) {
    // No remember key: position ticks while the dialog is open and
    // must never overwrite what the viewer is typing.
    var text by remember { mutableStateOf(initialMs.coerceAtLeast(0L).formatTime()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RaddPlayerDialog,
        title = { RaddDialogTitle(stringResource(R.string.player_play_from_title), color = Color.White) },
        text = {
            OutlinedTextField(
                value = text,
                // F-01: digits and ':' only, capped at 11 chars ("999:59:59"
                // plus slack) — a pasted 19-digit number can never reach
                // the parser. The parser itself is still overflow-safe
                // (see parseTimeToMs); the filter is UX, not the guard.
                onValueChange = { text = it.filter { c -> c.isDigit() || c == ':' }.take(11) },
                label = { Text(stringResource(R.string.player_play_from_hint), color = Color.White.copy(alpha = 0.6f)) },
                singleLine = true,
                // Ascii, not Number: the value needs ':' (12:34) and
                // number pads hide it. Go submits like the Go button.
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        playFromTargetMs(text, initialMs, durationMs)
                            ?.let(onSubmit) ?: onDismiss()
                    },
                ),
            )
        },
        confirmButton = {
            // 3902: unchanged or invalid input is a no-op dismiss —
            // it must never submit 0 and restart the title.
            TextButton(onClick = {
                playFromTargetMs(text, initialMs, durationMs)
                    ?.let(onSubmit) ?: onDismiss()
            }) { Text(stringResource(R.string.player_go), color = RaddCurrent500) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_cancel), color = Color.White.copy(alpha = 0.7f)) }
        },
    )
}

/**
 * "12:34" → 754 000 ms; "1:02:03" → ms; single number = minutes;
 * garbage → null (3902: invalid is a no-op, never a seek to 0).
 * F-01: a part that does not fit in a Long (a ~19-digit paste) used to throw
 * NumberFormatException out of toLong() inside the confirm click handler and
 * crash the player. Every part parses with toLongOrNull now, and the
 * multiply/add use the exact forms, so an overflowing time returns null
 * instead of throwing. Colon parts past the first must be < 60
 * ("12:99" is invalid, not 13:39). Internal for direct unit tests.
 */
internal fun parseTimeToMsOrNull(raw: String): Long? {
    val parts = raw.trim().split(':').map { it.trim() }
    if (parts.isEmpty() || parts.size > 3 ||
        parts.any { it.isEmpty() || !it.all { c -> c.isDigit() } }
    ) return null
    val nums = parts.map { it.toLongOrNull() ?: return null }
    if (nums.size >= 2 && nums.last() >= 60L) return null
    if (nums.size == 3 && nums[1] >= 60L) return null
    return try {
        when (nums.size) {
            1 -> Math.multiplyExact(nums[0], 60_000L)
            2 -> Math.multiplyExact(Math.addExact(Math.multiplyExact(nums[0], 60L), nums[1]), 1000L)
            else -> Math.multiplyExact(
                Math.addExact(
                    Math.addExact(Math.multiplyExact(nums[0], 3600L), Math.multiplyExact(nums[1], 60L)),
                    nums[2],
                ),
                1000L,
            )
        }
    } catch (_: ArithmeticException) {
        null
    }
}

/** Legacy wrapper: garbage → 0. New callers use [playFromTargetMs]. */
internal fun parseTimeToMs(raw: String): Long = parseTimeToMsOrNull(raw) ?: 0L

/**
 * 3902: the Play-from submit decision. Null = no-op (invalid input,
 * past the known duration, or unchanged from the position the dialog
 * opened at — compared at the displayed second, so an untouched
 * field never seeks). A real changed valid time returns its ms,
 * including an explicit 0:00 the viewer typed themselves.
 */
internal fun playFromTargetMs(
    raw: String,
    initialMs: Long,
    durationMs: Long = 0L,
): Long? {
    val parsed = parseTimeToMsOrNull(raw) ?: return null
    if (durationMs > 0L && parsed > durationMs) return null
    val initialSecondMs = initialMs.coerceAtLeast(0L) / 1000L * 1000L
    if (parsed == initialSecondMs) return null
    return parsed
}
