package com.raddstream.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.ui.theme.RaddTokens

/**
 * Missing-screen shells (25 Dec 2026, design-first lane): Ranking,
 * Collection and Network are real places now, not dead taps. Each shell
 * only opens existing real lists (Browse/Search/My List) — no fake
 * counts, ratings or titles are invented here. Full measured design
 * (ranked rows, backdrop header) lands in its own overlay batch.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MissingShell(
    title: String,
    subtitle: String,
    testTag: String,
    onBackClick: () -> Unit,
    rows: List<Pair<String, () -> Unit>>,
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
                        Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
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
                .padding(horizontal = 12.dp, vertical = 8.dp)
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .border(
                        RaddTokens.Border.Hairline,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RoundedCornerShape(14.dp),
                    ),
            ) {
                rows.forEach { (label, onClick) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { onClick() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            painterResource(R.drawable.ic_action_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RankingScreen(
    onBackClick: () -> Unit,
    onBrowseType: (type: String?, sort: String?) -> Unit,
) = MissingShell(
    title = "Ranking",
    subtitle = "Top titles, real order only.",
    testTag = "rankingScreen",
    onBackClick = onBackClick,
    rows = listOf(
        "Trending" to { onBrowseType(null, "trending") },
        "Top Movies" to { onBrowseType("movie", "trending") },
        "Top Series" to { onBrowseType("series", "trending") },
        "Top Anime" to { onBrowseType("anime", "trending") },
        "Highest Rated" to { onBrowseType(null, "rating") },
    ),
)

@Composable
fun CollectionScreen(
    onBackClick: () -> Unit,
    onBrowseType: (type: String?, sort: String?) -> Unit,
    onMyListClick: () -> Unit,
) = MissingShell(
    title = "Collections",
    subtitle = "Complete seasons and your saved titles.",
    testTag = "collectionScreen",
    onBackClick = onBackClick,
    rows = listOf(
        "Complete Seasons" to { onBrowseType("complete_season", null) },
        "Ongoing Seasons" to { onBrowseType("ongoing_season", null) },
        "My List" to onMyListClick,
    ),
)

@Composable
fun NetworkScreen(
    networkName: String,
    onBackClick: () -> Unit,
    onOpenNetworkTitles: (network: String) -> Unit,
) = MissingShell(
    title = networkName.ifBlank { "Network" },
    subtitle = "Titles from this network.",
    testTag = "networkScreen",
    onBackClick = onBackClick,
    rows = listOf(
        "All Titles" to { onOpenNetworkTitles(networkName) },
    ),
)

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
    context.startActivity(Intent.createChooser(intent, "Share"))
}
