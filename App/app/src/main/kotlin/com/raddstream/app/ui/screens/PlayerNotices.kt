package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.player_retry),
                    color = RaddCurrent500,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = brandSp(14),
                    maxLines = 1,
                )
            }
            onNextEpisode?.let { nextEpisode ->
                TextButton(
                    onClick = nextEpisode,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.player_next_episode),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = brandSp(14),
                        maxLines = 1,
                    )
                }
            }
            onChangeQuality?.let { changeQuality ->
                TextButton(
                    onClick = changeQuality,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.player_manual_quality),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = brandSp(14),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
