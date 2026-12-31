package com.raddstream.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.ui.theme.RaddTokens

/**
 * Ranking, Collections and Network (26 Dec 2026): proper pages in the
 * old structure, not one-line shells. Every row opens an existing real
 * list (Browse/Search/My List) — no fake counts, ratings or titles are
 * invented here. One alignment grid on all three: 16dp screen margin,
 * 52dp rows, 34dp icon tile, 21dp icons (Profile/Settings family),
 * one centre line per row.
 */

/** One door row: label, honest detail, icon, and where it goes. */
internal data class MissingRow(
    val label: String,
    val detail: String,
    val iconRes: Int,
    val onClick: () -> Unit,
)

/** Ranking doors: (label, browse type, browse sort). Pure, pinned by test. */
internal val rankingDoors: List<Triple<String, String?, String?>> = listOf(
    Triple("Most copies", null, "trending"),
    Triple("Most copies \u00b7 Movies", "movie", "trending"),
    Triple("Most copies \u00b7 Series", "series", "trending"),
    Triple("Most copies \u00b7 Anime", "anime", "trending"),
    Triple("Highest rating", null, "rating"),
)

/**
 * Ranking row truth: every door label has its own honest detail and
 * icon. The old maps were keyed by the retired labels (Trending /
 * Top Movies / ...), so every renamed row painted a blank detail
 * and the same fallback icon. Pure, pinned by test.
 */
internal val rankingDetails: Map<String, String> = mapOf(
    "Most copies" to "Titles with the most playable copies",
    "Most copies \u00b7 Movies" to "Movies with the most playable copies",
    "Most copies \u00b7 Series" to "Series with the most playable copies",
    "Most copies \u00b7 Anime" to "Anime with the most playable copies",
    "Highest rating" to "Highest rated titles first",
)

internal val rankingIcons: Map<String, Int> = mapOf(
    "Most copies" to R.drawable.ic_action_bar_chart,
    "Most copies \u00b7 Movies" to R.drawable.ic_action_film,
    "Most copies \u00b7 Series" to R.drawable.ic_action_tv,
    "Most copies \u00b7 Anime" to R.drawable.ic_action_star,
    "Highest rating" to R.drawable.ic_action_award,
)

/** Collection doors: (label, browse type). Pure, pinned by test. */
internal val collectionDoors: List<Pair<String, String?>> = listOf(
    "Complete Seasons" to "complete_season",
    "Ongoing Seasons" to "ongoing_season",
    "Movies" to "movie",
    "Series" to "series",
    "Anime" to "anime",
)

/** Collection row truth: every door has detail + own icon. Pure. */
internal val collectionDetails: Map<String, String> = mapOf(
    "Complete Seasons" to "Full seasons, ready to binge",
    "Ongoing Seasons" to "Seasons still releasing",
    "Movies" to "Every movie collection",
    "Series" to "Every series collection",
    "Anime" to "Every anime collection",
)

internal val collectionIcons: Map<String, Int> = mapOf(
    "Complete Seasons" to R.drawable.ic_action_folder,
    "Ongoing Seasons" to R.drawable.ic_action_timer,
    "Movies" to R.drawable.ic_action_film,
    "Series" to R.drawable.ic_action_tv,
    "Anime" to R.drawable.ic_action_star,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MissingShell(
    title: String,
    subtitle: String,
    testTag: String,
    onBackClick: () -> Unit,
    rows: List<MissingRow>,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            painterResource(R.drawable.ic_action_arrow_left),
                            contentDescription = "Back",
                            modifier = Modifier.size(24.dp),
                        )
                    }
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = com.raddstream.app.ui.layout.ResponsiveLayout.readableSidePaddingDp(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp).dp, vertical = RaddTokens.Space.Sm)
                .testTag(testTag),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .border(
                        RaddTokens.Border.Hairline,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RoundedCornerShape(16.dp),
                    ),
            ) {
                rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = RaddTokens.Divider.Hairline,
                            modifier = Modifier.padding(start = 58.dp, end = 16.dp), // 12 pad + 34 tile + 12 gap
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp) // family row
                            .clickable { row.onClick() }
                            .semantics {
                                role = Role.Button
                                contentDescription = "${row.label}. ${row.detail}"
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp) // family tile
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(row.iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(21.dp), // family icon
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp, end = 8.dp),
                        ) {
                            Text(
                                row.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                row.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painterResource(R.drawable.ic_action_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp), // family chevron
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun RankingScreen(
    onBackClick: () -> Unit,
    onBrowseType: (type: String?, sort: String?) -> Unit,
) {
    MissingShell(
        title = "Ranking",
        subtitle = "Top titles, real order only.",
        testTag = "rankingScreen",
        onBackClick = onBackClick,
        rows = rankingDoors.map { (label, type, sort) ->
            MissingRow(
                label = label,
                detail = rankingDetails[label].orEmpty(),
                iconRes = rankingIcons[label] ?: R.drawable.ic_action_bar_chart,
                onClick = { onBrowseType(type, sort) },
            )
        },
    )
}

@Composable
fun CollectionScreen(
    onBackClick: () -> Unit,
    onBrowseType: (type: String?, sort: String?) -> Unit,
    onMyListClick: () -> Unit,
) {
    MissingShell(
        title = "Collections",
        subtitle = "Complete seasons and your saved titles.",
        testTag = "collectionScreen",
        onBackClick = onBackClick,
        rows = collectionDoors.map { (label, type) ->
            MissingRow(
                label = label,
                detail = collectionDetails[label].orEmpty(),
                iconRes = collectionIcons[label] ?: R.drawable.ic_action_folder,
                onClick = { onBrowseType(type, null) },
            )
        } + MissingRow(
            label = "My List",
            detail = "Titles you saved",
            iconRes = R.drawable.ic_action_favorite_border,
            onClick = onMyListClick,
        ),
    )
}

@Composable
fun NetworkScreen(
    networkName: String,
    onBackClick: () -> Unit,
    onOpenNetworkTitles: (network: String) -> Unit,
    onRankingClick: () -> Unit = {},
    onCollectionsClick: () -> Unit = {},
) {
    val name = networkName.ifBlank { "Network" }
    MissingShell(
        title = name,
        subtitle = "Titles from this network.",
        testTag = "networkScreen",
        onBackClick = onBackClick,
        rows = listOf(
            MissingRow(
                label = "All Titles",
                detail = "Every $name title here",
                iconRes = R.drawable.ic_action_grid,
                onClick = { onOpenNetworkTitles(networkName) },
            ),
            MissingRow(
                label = "Ranking",
                detail = "Top titles, real order only",
                iconRes = R.drawable.ic_action_bar_chart,
                onClick = onRankingClick,
            ),
            MissingRow(
                label = "Collections",
                detail = "Seasons and saved titles",
                iconRes = R.drawable.ic_action_folder,
                onClick = onCollectionsClick,
            ),
        ),
    )
}

/**
 * Share one title through the system sheet. Text comes from the brand
 * share template when set; the deep link opens the same title in app.
 * No fake share count, no tracking link.
 */
fun shareTitle(context: Context, title: String, postId: Long) {
    val link = Brand.deepLinkUri("detail/$postId")
    val text = Brand.copy(
        "share_template",
        "Watch {title} on {app}: {link}",
        "title" to title,
        "app" to Brand.name,
        "link" to link,
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share")) }
}
