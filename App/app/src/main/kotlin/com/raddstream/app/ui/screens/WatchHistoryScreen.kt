package com.raddstream.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.EmptyState
import com.raddstream.app.ui.components.rememberDelayedVisible
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.HistoryRow
import com.raddstream.app.viewmodel.WatchHistoryViewModel

/**
 * Everything this phone watched, newest first — including titles watched to the end.
 *
 * The rows come from the same merged source as the Continue watching rail (local rows
 * folded with a newer synced position), so the two surfaces can never disagree about
 * where a title stopped; the only difference is the filter, and this screen has none.
 * A row taps through to Detail exactly when the rail's rule says it can be routed
 * (`postId != 0`; negative is the v2 work sentinel); an unroutable row is shown, not hidden, and simply does not tap.
 *
 * Stitch sub-screens mockup (Nov 2026): the title is "History", a "Clear all"
 * link sits top-right, and each row is a card — poster with a thin jade
 * progress bar under it (only where a real position exists), the title, and
 * "Watched 2 days ago", with an X to forget that one row. The mockup's
 * "Watched 2 days ago" is a relative day; the old absolute date is still the
 * fallback past the first week.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchHistoryScreen(
    onBackClick: () -> Unit,
    onPostClick: (Int) -> Unit,
    viewModel: WatchHistoryViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsState()
    val removed by viewModel.removed.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(removed) {
        val entity = removed ?: return@LaunchedEffect
        // Shared toast rule (2 Jan 2027): replace, never queue, and an
        // action toast gets the capped 6 s window — Material Short
        // gave Undo only ~4 s and queued behind any current toast.
        val result = snackbarHostState.showRaddSnackbar(
            message = "Removed ${entity.title}",
            actionLabel = "Undo",
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
        else viewModel.clearRemoved()
    }

    WatchHistoryContent(
        snackbarHostState = snackbarHostState,
        rows = rows.orEmpty(),
        isLoading = rows == null,
        onBackClick = onBackClick,
        onClearAll = { viewModel.clearAll() },
        onRemove = { viewModel.removeRow(it) },
        onPostClick = onPostClick,
    )
}

/**
 * The screen without its ViewModel, so a test can drive it with plain rows:
 * the "History" bar with Clear all, and the card list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchHistoryContent(
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    rows: List<HistoryRow>,
    /** Lane 8: true until the first DB emission — never paint the empty state before it. */
    isLoading: Boolean = false,
    onBackClick: () -> Unit,
    onClearAll: () -> Unit,
    onRemove: (HistoryRow) -> Unit,
    onPostClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // ST-1 (Dec 2026): "Clear all" wipes local history AND synced
    // progress with no undo, so it asks first — the same confirm
    // shape VIP's cancel already sets.
    var showClearAllConfirm by remember { mutableStateOf(false) }
    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text("Clear all history?") },
            text = {
                Text(
                    "This removes everything you watched from this device and " +
                        "from your synced progress. This can't be undone.",
                )
            },
            confirmButton = {
                Button(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        showClearAllConfirm = false
                        onClearAll()
                    },
                ) {
                    Text("Clear all history")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearAllConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Keep history")
                }
            },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("History", style = MaterialTheme.typography.titleLarge, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
                    }
                },
                actions = {
                    if (rows.isNotEmpty()) {
                        TextButton(onClick = { showClearAllConfirm = true }) {
                            Text("Clear all")
                        }
                    }
                },
            )
        },
        modifier = modifier,
    ) { contentPadding ->
        if (isLoading) {
            // Delayed spinner, same rule as LocalFiles: a load landing
            // inside 250ms never flashes anything.
            val showSpinner = rememberDelayedVisible(true)
            Box(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                if (showSpinner) CircularProgressIndicator(
                        modifier = Modifier.size(RaddTokens.Spinner.Page),
                        strokeWidth = RaddTokens.Spinner.StrokeLarge,
                    )
            }
        } else if (rows.isEmpty()) {
            EmptyState(
                title = "Nothing watched yet",
                message = "Titles you watch on this phone will show up here, newest first — " +
                    "including ones you finished.",
                icon = {
                    Icon(
                        painterResource(R.drawable.ic_action_history),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(40.dp),
                    )
                },
                modifier = Modifier.padding(contentPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                // Phone 16 shipped; tablet centres a readable column.
                contentPadding = PaddingValues(start = maxOf(16.dp, ResponsiveLayout.readableSidePaddingDp(LocalConfiguration.current.screenWidthDp).dp), end = maxOf(16.dp, ResponsiveLayout.readableSidePaddingDp(LocalConfiguration.current.screenWidthDp).dp), top = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Keyed on the scope, not the work: two rows of the same series are two
                // different episodes, and a duplicate key would crash the list.
                // Date groups from the row's own watched label (truth only).
                val grouped = rows.groupBy { historyGroupLabel(it.watchedLabel) }
                grouped.forEach { (group, groupRows) ->
                    item(key = "historyGroup|$group") {
                        Text(
                            group,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(groupRows.distinctBy { "${it.workRef}|${it.seasonNumber}|${it.episodeNumber}" }, key = { "${it.workRef}|${it.seasonNumber}|${it.episodeNumber}" }) { row ->
                    HistoryRowItem(
                        row = row,
                        onClick = { onPostClick(row.postId) },
                        onRemove = { onRemove(row) },
                    )
                    }
                }
            }
        }
    }
}

/** One watched scope: poster with its progress bar under it, title, day, and an X. */
@Composable
internal fun HistoryRowItem(
    row: HistoryRow,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = row.tappable, onClick = onClick)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CatalogImage(
                    url = row.posterUrl,
                    contentDescription = row.title,
                    modifier = Modifier.size(width = 96.dp, height = 54.dp), // landscape thumb, MovieBox history
                    // Speed audit S-7 (Dec 2026): a 56 dp row thumb, not a rail tile.
                    surface = ImageSurface.Thumb,
                    fallbackLabel = row.title,
                )
                // The bar belongs to the poster, not the text: it is only
                // ever drawn when a real position exists — a finished title
                // and an unmeasured one both draw nothing rather than
                // inventing a fraction.
                row.progressFraction?.let { fraction ->
                    LinearProgressIndicator(
                    drawStopIndicator = {},
                        progress = { fraction },
                        modifier = Modifier
                            .width(96.dp)
                            .height(RaddTokens.ProgressBar.Poster)
                            .testTag("history_progress"),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(row.scopeLabel, row.watchedLabel)
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Resume + time left in one jade line; finished
                // says Finished. No duplicate % line.
                val resumeLine = when {
                    row.finished -> "Finished"
                    row.progressLabel != null -> "Resume \u00b7 ${row.progressLabel}"
                    row.progressFraction != null -> "Resume"
                    else -> null
                }
                resumeLine?.let { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag("history_remove"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_close),
                    contentDescription = "Remove ${row.title} from history",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Today / Yesterday / This week / Earlier, from the watched label text. */
internal fun historyGroupLabel(watchedLabel: String?): String {
    val label = watchedLabel.orEmpty().lowercase()
    return when {
        label.contains("today") || label.contains("hour") || label.contains("minute") || label.contains("just") -> "Today"
        label.contains("yesterday") || label.contains("1 day") -> "Yesterday"
        label.contains("days ago") -> "This week"
        else -> "Earlier"
    }
}
