package com.raddstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.navigation.ScoreMatch
import com.raddstream.app.ui.navigation.ShortDramaItem
import com.raddstream.app.ui.theme.RaddTokens

/**
 * Future-section screens (owner order 24 Dec 2026): live Score and Short
 * Drama structure, ready before content. Both reuse the one EmptyState
 * family and render only real rows handed to them — no invented fixture,
 * score or episode ever fills the screen. The panel flags
 * (`feature_show_score` / `feature_show_short_drama`, default OFF) plus
 * real data decide whether a door to these screens exists at all
 * (see FutureSections); the bottom bar and landscape player are untouched.
 */

@Composable
fun ScoreScreen(
    matches: List<ScoreMatch> = emptyList(),
    modifier: Modifier = Modifier,
) {
    if (matches.isEmpty()) {
        EmptyState(
            title = "No live matches",
            message = "Live scores will appear here when matches are on.",
            modifier = modifier.fillMaxSize(),
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = com.raddstream.app.ui.layout.ResponsiveLayout.readableSidePaddingDp(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp).dp,
            end = com.raddstream.app.ui.layout.ResponsiveLayout.readableSidePaddingDp(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp).dp,
            top = RaddTokens.Space.Sm,
            bottom = RaddTokens.Space.BottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        items(matches.distinctBy { it.id }, key = { it.id }) { match -> ScoreMatchRow(match) }
    }
}

@Composable
private fun ScoreMatchRow(match: ScoreMatch) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RaddTokens.Shape.Group)
            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        if (match.league.isNotBlank() || match.statusLine.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = match.league,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (match.statusLine.isNotEmpty()) {
                    Text(
                        text = match.statusLine,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = match.homeTeam,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = match.scoreLine,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = RaddTokens.Space.Sm),
            )
            Text(
                text = match.awayTeam,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun ShortDramaScreen(
    items: List<ShortDramaItem> = emptyList(),
    onOpen: (ShortDramaItem) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        EmptyState(
            title = "No short dramas right now",
            message = "New short dramas will appear here when they are available.",
            modifier = modifier.fillMaxSize(),
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = com.raddstream.app.ui.layout.ResponsiveLayout.readableSidePaddingDp(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp).dp,
            end = com.raddstream.app.ui.layout.ResponsiveLayout.readableSidePaddingDp(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp).dp,
            top = RaddTokens.Space.Sm,
            bottom = RaddTokens.Space.BottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        items(items.distinctBy { it.postId }, key = { it.postId }) { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, RaddTokens.Shape.Group)
                    .clickable { onOpen(item) }
                    .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    item.languageBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (item.metaLine.isNotEmpty()) {
                    Text(
                        text = item.metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
