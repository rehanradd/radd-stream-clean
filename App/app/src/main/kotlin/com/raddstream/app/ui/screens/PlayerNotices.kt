package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.brandSp

/**
 * No-card player rule (owner order): while copies race/fall back the
 * player stays silent — buffering beside the title, centre clear, no
 * trying/fallback card. Only after all copies truly fail does this
 * minimal inline row appear at the bottom: plain Retry + Change
 * quality text buttons. No Dialog, no Surface/card look, no warning
 * icon, no title, no message.
 */
@Composable
internal fun PlayerFailureActions(
    onRetry: () -> Unit,
    onChangeQuality: (() -> Unit)? = null,
    onNextEpisode: (() -> Unit)? = null,
    // Portrait chrome is 102dp (54 bottom + 48 tool row); landscape bar 56dp.
    bottomClearanceDp: Int = 64,
    modifier: Modifier = Modifier,
) {
    // 31 Dec 2026 device flaw (todayfiles/gd_mirror): the failure
    // row sat in the seekbar's own seat — Retry painted over the
    // "0:00 / 1:20:00" time seat and Change over the scrubber.
    // The portrait bottom row is 54dp tall with 6dp bottom
    // padding (landscape bar min 56dp), so this row clears it by
    // 4dp instead of sharing it. Seats inside the row are
    // unchanged; the seekbar/time seat never moves.
    Box(
        modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = bottomClearanceDp.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Locked seats: each action owns a fixed third of the row
        // whether Next exists or not, so Retry / Change quality
        // never move when the Next seat appears or clears.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onRetry,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.player_retry),
                    color = RaddCurrent500,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = brandSp(14),
                    maxLines = 1,
                )
            }
            if (onNextEpisode != null) {
                TextButton(
                    onClick = onNextEpisode,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.player_next_episode),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = brandSp(14),
                        maxLines = 1,
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (onChangeQuality != null) {
                TextButton(
                    onClick = onChangeQuality,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.player_manual_quality),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = brandSp(14),
                        maxLines = 1,
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
