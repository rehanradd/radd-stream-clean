package com.raddstream.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.components.NotificationPermissionAsk
import com.raddstream.app.ui.components.shouldAskNotificationPermission
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.ShimmerBox
import com.raddstream.app.ui.components.raddFilterChipColors
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.viewmodel.BatchEpisodeTarget
import com.raddstream.app.viewmodel.DetailNavigationEvent
import com.raddstream.app.viewmodel.DetailViewModel
import com.raddstream.app.viewmodel.EpisodeDownloadRow
import com.raddstream.app.viewmodel.EpisodeProgress
import com.raddstream.app.viewmodel.SeasonGroup
import com.raddstream.app.ui.theme.RaddTokens

/**
 * One tile of the season grid: the episode number, whether it can play
 * here, whether this device already watched it, and whether it is the
 * next one to watch. Pure so SeasonTilesTest pins it without a screen.
 */
data class SeasonTile(
    val number: Int,
    val playable: Boolean,
    val watched: Boolean,
    val isNext: Boolean,
)

/**
 * Detail redesign (Nov 2026): a season's episodes as plain numbered
 * tiles, KissKH-style — 1 2 3 4 5 6, nothing else on the tile. The count
 * is the B2 guide total when the server named one, else the highest
 * episode row on screen — a tile with no playable file shows DIMMED,
 * never hidden, or the numbers would lie (tap 10, get episode 11).
 * `watched` comes from the same progress map the Detail page reads;
 * the first playable, unwatched number is the next one to watch.
 */
internal fun seasonTiles(
    season: SeasonGroup,
    progress: Map<Pair<Int, Int>, EpisodeProgress>,
): List<SeasonTile> {
    // A whole-season file has no numbered episodes — the screen shows
    // its one pack row instead, never fake numbers.
    if (season.isPackOnly) return emptyList()
    val total = season.guideTotal
        ?: season.episodes.maxOfOrNull { it.numberWithinSeason }
        ?: 0
    val byNumber = season.episodes.associateBy { it.numberWithinSeason }
    var nextFound = false
    return (1..total).map { number ->
        val episode = byNumber[number]
        val playable = episode?.prints?.any { it.playableHere || it.opensProviderPage } == true
        val watched = progress[season.number to number]?.watched == true
        val isNext = playable && !watched && !nextFound
        if (isNext) nextFound = true
        SeasonTile(number = number, playable = playable, watched = watched, isNext = isNext)
    }
}

/**
 * Lane 9 (23 Dec 2026): the season page's header art — the season's own
 * poster/artwork first, then the work's backdrop, then its poster. The
 * builder already resolved [com.raddstream.app.viewmodel.SeasonGroup.artworkUrl]
 * from `season_artwork`, but no screen ever painted it, so every season
 * page opened as bare buttons over a blank band. Pure.
 */
internal fun seasonHeaderArt(
    artworkUrl: String?,
    backdropUrl: String?,
    posterUrl: String?,
): String? = listOf(artworkUrl, backdropUrl, posterUrl)
    .firstOrNull { !it.isNullOrBlank() }?.trim()

/**
 * Detail redesign (Nov 2026): the season sub-page — "Season 1" and
 * rows of six plain numbered tiles. Tap a number to play that episode; the
 * player picks the picture, so there is no quality choice here. The
 * page shares the Detail page's ViewModel (same back-stack entry), so
 * it reads the same Kids Lock-filtered layout and the same progress —
 * nothing is refetched, and a title Kids Mode refuses never reaches
 * this page at all. A whole-season file gets one row, not fake numbers.
 *
 * The permission + navigation-event plumbing mirrors DetailScreen's:
 * this page is on screen while Detail is not, so the shared ViewModel's
 * Play/Download events need the same routing here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeasonScreen(
    seasonNumber: Int,
    onBackClick: () -> Unit,
    onPlayStream: (streamId: String, title: String) -> Unit,
    /** A link the server calls a page: show the provider's own page rather than fail quietly. */
    onOpenProviderPage: (streamId: String, title: String) -> Unit = { _, _ -> },
    onOpenDownloads: () -> Unit = {},
    /** 2-button detail (Nov 2026): play a file already on this device ("✓ Downloaded"). */
    onPlayLocal: (uri: String, title: String, startMs: Long) -> Unit = { _, _, _ -> },
    /** 2-button detail (Nov 2026): jump to another season of this title, when it has more than one. */
    onOpenSeason: (Int) -> Unit = {},
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        val action = pendingPermissionAction
        pendingPermissionAction = null
        // A denied notification still lets the download run; only the progress card is silent.
        action?.invoke()
    }

    fun requestNotificationsThen(action: () -> Unit) {
        val needsGrant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        // b3729: ask once ever — a denial is an answer, downloads
        // still run silently instead of re-asking on every title.
        if (shouldAskNotificationPermission(
                needsGrant,
                NotificationPermissionAsk.hasAsked(context),
            )
        ) {
            NotificationPermissionAsk.markAsked(context)
            // 3956: ask BEFORE the download starts — launching the
            // dialog after action() popped it mid-download over the
            // progress row. The launcher callback runs the action on
            // either answer (denied still downloads, silently).
            pendingPermissionAction = action
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    fun downloadWithStoragePermission(action: () -> Unit) {
        // In-app private storage needs no storage permission.
        requestNotificationsThen(action)
    }

    LaunchedEffect(viewModel.navEvents) {
        viewModel.navEvents.collect { event ->
            when (event) {
                is DetailNavigationEvent.PlayStream -> {
                    viewModel.clearPlayStarting()
                    onPlayStream(event.streamId, event.title)
                }
                is DetailNavigationEvent.OpenProviderPage -> {
                    viewModel.clearPlayStarting()
                    onOpenProviderPage(event.streamId, event.title)
                }
                is DetailNavigationEvent.OpenExternal -> openInExternalPlayer(context, event.playUrl)
                is DetailNavigationEvent.PlayLocal -> onPlayLocal(event.uri, event.title, event.startMs)
                is DetailNavigationEvent.OpenDownloads -> onOpenDownloads()
                is DetailNavigationEvent.DownloadNeedsPermission ->
                    downloadWithStoragePermission { viewModel.retryLastDownload() }
            }
        }
    }

    LaunchedEffect(state.actionMessage) {
        state.actionMessage?.let { msg ->
            // 2-button detail (Nov 2026): the snackbar carries the action
            // the ViewModel named ("See downloads" / "Free space") — a tap
            // opens Downloads, and nothing ever navigates away on its own.
            val result = snackbarHostState.showRaddSnackbar(
                message = msg,
                actionLabel = state.snackbarActionLabel,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.onSnackbarAction()
            }
            viewModel.clearActionMessage()
        }
    }

    val season = state.layout?.seasons?.firstOrNull { it.number == seasonNumber }
    // Kids Lock: a blocked title names nothing, not even in the top bar.
    val postTitle = if (state.kidsBlocked) null else state.post?.title

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Season $seasonNumber",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (postTitle != null) {
                            Text(
                                text = postTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(painterResource(R.drawable.ic_player_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { paddingValues ->
        when {
            // Kids Lock subroute gate: the season page shares Detail's
            // state, so a blocked title blocks here too — no episode
            // tiles, no play, only the way back.
            state.kidsBlocked -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Not available in Kids Mode.",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onBackClick,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Back")
                }
            }
            state.isLoading -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // DT-3 (round 2): the loading state mirrors the real
                // layout — two button bars + tile rows — never a bare
                // spinner or a "Loading season…" line. A shimmer that
                // looks like the page is what the home rails already do.
                item { ShimmerBox(modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) }
                item { ShimmerBox(modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) }
                items(4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(6) {
                            ShimmerBox(
                                modifier = Modifier.weight(1f).aspectRatio(CardGeometry.SEASON_TILE_ASPECT),
                                shape = RoundedCornerShape(12.dp),
                            )
                        }
                    }
                }
            }
            // MX #7 — Kids Lock: the filtered layout never carries a refused
            // season, and a defensive miss reads the same as a refused one —
            // no title, no numbers, only the way back.
            season == null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "This season isn't available right now.",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "It may have been removed, or it isn't available in Kids Mode.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onBackClick,
                    // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Back to details")
                }
            }
            else -> {
                val tiles = seasonTiles(season, state.episodeProgress)
                val packPrint = season.packedPrints.maxByOrNull { it.rankKey }
                val seasons = state.layout?.seasons ?: emptyList()
                // 2-button detail (Nov 2026): 50 tiles per page — a 1,000+
                // episode season is 20+ pages, and one long list is a
                // scroll nobody finishes. The page resets when the
                // season changes.
                val pageSize = 50
                val pageCount = (tiles.size + pageSize - 1) / pageSize
                var page by remember(seasonNumber) { mutableStateOf(0) }
                val pageTiles = if (pageCount > 1) tiles.drop(page * pageSize).take(pageSize) else tiles
                val latestPlayable = tiles.lastOrNull { it.playable }?.number
                // The episode sheet's own state: whether it is open, and
                // which rows are ticked for a batch download. It lives
                // here, on this screen — the quality sheet it opens lives
                // in the shared ViewModel, like the detail page's.
                var showEpisodeSheet by remember(seasonNumber) { mutableStateOf(false) }
                var selectedEpisodes by remember(seasonNumber) { mutableStateOf<Set<Pair<Int, Int>>>(emptySet()) }
                // Detail redesign (Nov 2026): the tiles are rows of six in
                // a LazyColumn, not a LazyVerticalGrid — the catalog grid
                // rule owns every grid's columns (CatalogGridColumns), and
                // a season's numbers are not posters. Six per row, a long
                // scrollable list for a 100+ episode series.
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Lane 9: the season art band (SEASON_ART_ASPECT was
                    // defined for exactly this and never painted). Kids
                    // Lock already gated the whole page above; a title
                    // with no art at all shows no band, never a fake one.
                    val headerArt = seasonHeaderArt(
                        season.artworkUrl,
                        state.post?.backdropList?.firstOrNull(),
                        state.post?.posterUrl,
                    )
                    if (headerArt != null) {
                        item {
                            CatalogImage(
                                url = headerArt,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(CardGeometry.SEASON_ART_ASPECT)
                                    .clip(RoundedCornerShape(16.dp)),
                                surface = ImageSurface.Hero,
                                fallbackLabel = postTitle,
                                loadingDeadlineMs = 8_000L,
                            )
                        }
                    }
                    // 2-button detail (Nov 2026): two buttons at the top —
                    // Play Season (the next unwatched episode, 1 tap) and
                    // Download Season (the sheet's whole-season row).
                    // Downloads are locked in Kids Mode, so there is no
                    // Download button to tap there.
                    item {
                        // Speech (23 Dec 2026): the painted Play words
                        // are read once here so the button's one stop
                        // can say the same truth plainly — season and
                        // episode in full, quality only where the
                        // paint carries it — instead of "S1 E3 · 1080p"
                        // or a bare "Play Season" naming no season.
                        // Download likewise names its season, apart
                        // from the pack row's one-file Download.
                        // Painting, taps and the 48dp floors are
                        // unchanged; the painted words are silent
                        // inside their stops.
                        val playPaintedLabel = if (state.playStarting) {
                            state.playStage
                                ?: stringResource(R.string.detail_starting)
                        } else {
                            viewModel.seasonPlayLabel(season.number)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                shape = RaddTokens.Shape.Pill,
                                onClick = { viewModel.playSeason(season.number) },
                                enabled = !state.playStarting,
                                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .semantics {
                                        contentDescription =
                                            seasonHeaderPlaySpokenLabel(
                                                playPaintedLabel,
                                                season.number,
                                            )
                                    },
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_player_play_filled),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    playPaintedLabel,
                                    modifier = Modifier.clearAndSetSemantics { },
                                )
                            }
                            if (!state.kidsMode) {
                                OutlinedButton(
                                    onClick = { viewModel.openDownloadSeasonSheet(season) },
                                    // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .semantics {
                                            contentDescription =
                                                seasonHeaderDownloadSpokenLabel(
                                                    season.number,
                                                )
                                        },
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_action_download),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.size(8.dp))
                                    Text(
                                        "Download season",
                                        modifier = Modifier.clearAndSetSemantics { },
                                    )
                                }
                            }
                        }
                    }
                    // 2-button detail (Nov 2026): jump between seasons
                    // without going back to the detail page.
                    if (seasons.size > 1) {
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                seasons.sortedBy { it.number }.forEach { other ->
                                    // Speech (23 Dec 2026): one stop
                                    // per chip naming its season; the
                                    // chip's own selected state says
                                    // selected, so that word is never
                                    // repeated in the name. The current
                                    // season's tap does nothing, so it
                                    // promises no Open action. No count
                                    // rides here: the painted chip
                                    // carries none, and the count is
                                    // already said once on the page.
                                    FilterChip(
                                        selected = other.number == season.number,
                                        onClick = { if (other.number != season.number) onOpenSeason(other.number) },
                                        label = {
                                            Text(
                                                "Season ${other.number}",
                                                modifier = Modifier.clearAndSetSemantics { },
                                            )
                                        },
                                        // Jade fill (23 Dec 2026): the
                                        // shared chip colours, not the
                                        // default M3 secondary fill.
                                        colors = raddFilterChipColors(),
                                        // 48dp floor (23 Dec 2026): the
                                        // raw chip painted ~32dp tall;
                                        // the row scrolls sideways, so
                                        // the taller chip breaks no
                                        // layout and the words and
                                        // spoken stop stay as they were.
                                        modifier = Modifier.heightIn(min = 48.dp).semantics {
                                            contentDescription =
                                                seasonChipSpokenLabel(other.number)
                                            onClick(
                                                label = if (other.number == season.number) {
                                                    null
                                                } else {
                                                    "Open"
                                                },
                                            ) {
                                                if (other.number != season.number) {
                                                    onOpenSeason(other.number)
                                                }
                                                true
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    // 2-button detail (Nov 2026): page tabs and the
                    // latest episode, for seasons too long to scroll.
                    if (pageCount > 1) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    for (p in 0 until pageCount) {
                                        val first = tiles[p * pageSize].number
                                        val last = tiles[((p + 1) * pageSize).coerceAtMost(tiles.size) - 1].number
                                        // Speech (23 Dec 2026): the
                                        // painted "1–50" named no unit
                                        // and no season; the stop says
                                        // both once, and the chip's own
                                        // selected state says selected.
                                        FilterChip(
                                            selected = p == page,
                                            onClick = { page = p },
                                            label = {
                                                Text(
                                                    "$first–$last",
                                                    modifier = Modifier.clearAndSetSemantics { },
                                                )
                                            },
                                            colors = raddFilterChipColors(),
                                            // Same 48dp floor as the
                                            // season chips above.
                                            modifier = Modifier.heightIn(min = 48.dp).semantics {
                                                contentDescription =
                                                    seasonPageChipSpokenLabel(
                                                        season.number,
                                                        first,
                                                        last,
                                                    )
                                                onClick(label = "Show") {
                                                    page = p
                                                    true
                                                }
                                            },
                                        )
                                    }
                                }
                                latestPlayable?.let { latest ->
                                    // Speech (23 Dec 2026): the
                                    // painted "Latest episode" named
                                    // neither season nor episode,
                                    // beside the header Play stop;
                                    // the stop names both once. No
                                    // quality rides here — this
                                    // button is not given a band.
                                    TextButton(
                                        onClick = { viewModel.playEpisodeAtPreferredBand(season.number, latest) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                            .semantics {
                                                contentDescription =
                                                    seasonLatestEpisodeSpokenLabel(
                                                        season.number,
                                                        latest,
                                                    )
                                            },
                                    ) {
                                        Text(
                                            stringResource(R.string.detail_latest_episode),
                                            modifier = Modifier.clearAndSetSemantics { },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // A whole-season file is one video, not episodes: one
                    // row that says so, with its own Play and Download.
                    // The numbered grid follows it for a mixed season
                    // (episodes AND a pack) — a pack-only season has no
                    // tiles at all, so the rows below are empty there.
                    if (packPrint != null) {
                        item {
                            SeasonPackRow(
                                season = season,
                                onPlay = { viewModel.playPrint(packPrint) },
                                onKeep = {
                                    downloadWithStoragePermission {
                                        viewModel.keepPrint(packPrint)
                                    }
                                },
                            )
                        }
                    }
                    // DT-3 (round 2): the tile legend — the same marks
                    // the detail page's episode row explains, so a
                    // viewer who arrives here from the row already
                    // knows what the jade tile and the tick mean.
                    if (tiles.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.detail_episode_legend),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(pageTiles.chunked(6), key = { row -> "tile-row-${row.first().number}" }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { tile ->
                                EpisodeTile(
                                    tile = tile,
                                    onClick = {
                                        if (tile.playable) {
                                            // Season quality switch (Dec
                                            // 2026): a tile plays at the
                                            // episode's own band — its
                                            // pick, the Video-row pick,
                                            // then Auto — not always the
                                            // best print.
                                            viewModel.playEpisodeAtPreferredBand(season.number, tile.number)
                                        } else {
                                            // 2-button detail (Nov 2026): a
                                            // dimmed tile says so instead of
                                            // doing nothing.
                                            viewModel.onUnplayableEpisodeTapped(tile.number, season.number)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            // A short last row pads with spacers, so its
                            // tiles keep the full six-across width instead
                            // of stretching to fill the row.
                            repeat(6 - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    // Audit Detail #10 (Nov 2026): a dimmed tile looks
                    // like a bug until the screen says why — one line,
                    // only when some tile has no playable copy.
                    if (tiles.any { !it.playable }) {
                        item {
                            UnplayableTilesNote()
                        }
                    }
                    // 2-button detail (Nov 2026): per-episode download —
                    // a button under the tiles opens the episode sheet.
                    if (!state.kidsMode && tiles.isNotEmpty()) {
                        item {
                            OutlinedButton(
                                onClick = { showEpisodeSheet = true },
                                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_action_download),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.detail_download_episode))
                            }
                        }
                    }
                }
                // The episode sheet, and the shared quality sheet it (and
                // the Download Season button) opens.
                if (showEpisodeSheet) {
                    EpisodeDownloadSheet(
                        rows = viewModel.episodeDownloadRows(season.number),
                        selected = selectedEpisodes,
                        onToggle = { row ->
                            val key = row.season to row.episode
                            selectedEpisodes = if (selectedEpisodes.contains(key)) {
                                selectedEpisodes - key
                            } else {
                                selectedEpisodes + key
                            }
                        },
                        onDownloadOne = { row ->
                            // Season quality switch (Dec 2026): one
                            // episode's download opens its quality sheet
                            // (pick the band) instead of saving the
                            // recommended band silently. The sheet's own
                            // row taps go through the storage-permission
                            // wrapper, so opening the sheet needs none.
                            showEpisodeSheet = false
                            viewModel.openEpisodeDownloadSheet(row.season, row.episode)
                        },
                        onDownloadSelected = {
                            val targets = selectedEpisodes
                                .map { (s, e) -> BatchEpisodeTarget(s, e) }
                                .sortedWith(compareBy({ it.season }, { it.episode }))
                            showEpisodeSheet = false
                            selectedEpisodes = emptySet()
                            viewModel.openBatchDownloadSheet(targets)
                        },
                        onDismiss = { showEpisodeSheet = false },
                    )
                }
                state.qualitySheet?.let { sheet ->
                    DetailQualitySheet(
                        sheet = sheet,
                        onPlayOption = { option -> viewModel.playSheetOption(option) },
                        onDownloadOption = { option ->
                            downloadWithStoragePermission { viewModel.downloadSheetOption(option) }
                        },
                        onSeriesRow = { kind ->
                            downloadWithStoragePermission { viewModel.downloadSeriesRow(kind) }
                        },
                        onLockedRow = viewModel::onLockedQualityRow,
                        onDismiss = viewModel::dismissQualitySheet,
                    )
                }
            }
        }
    }
}

/**
 * Audit Detail #10 (Nov 2026): the one line that explains dimmed
 * episode tiles — they have no playable copy yet, they are not broken
 * buttons. Extracted so the test can compose it without the full
 * season screen.
 */
@Composable
internal fun UnplayableTilesNote(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.detail_dimmed_no_copy),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * One numbered tile: the number, centred. The next episode to watch is
 * filled jade; one already watched carries a small jade tick; a number
 * with no playable file is dimmed and stays on screen so the numbers
 * stay true — and it is still tappable, so it can say so in plain words
 * ("Episode 5 has no working copy") instead of doing nothing.
 * 2-button detail (Nov 2026): the tap decision lives with the caller,
 * which is why the tile never disables itself.
 *
 * Speech (23 Dec 2026): the tile built its spoken name but never
 * attached it, so TalkBack heard only the painted number — the
 * jade next fill, the watched tick and the dimmed not-available
 * state were all silent, and the old name ladder hid watched
 * behind next and behind not-available. Now the tile is one
 * plain stop speaking the shared episode-state sentence
 * ([episodeStateSpokenLabel], the same helper Detail's episode
 * row starts from, so the two pages cannot drift), with "Play"
 * as the tap words only where the tile can play. A dimmed tile
 * stays tappable so its tap can explain, so it is never spoken
 * as disabled and never promises Play. The painted number and
 * tick are silent, so nothing is heard twice; the season header
 * art above stays silent too. No audio, subtitle, quality or
 * download words ride here — the tile paints none and invents
 * none. Painting — aspect, shape, dimming, jade fill, tick —
 * is unchanged.
 */
@Composable
internal fun EpisodeTile(
    tile: SeasonTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val jade = MaterialTheme.colorScheme.primary
    // One plain stop (23 Dec 2026): the shared episode-state
    // sentence, every true fact spoken, none hidden behind
    // another — the same words Detail's episode row starts from.
    val description = episodeStateSpokenLabel(
        episodeNumber = tile.number,
        playable = tile.playable,
        isWatched = tile.watched,
        isNext = tile.isNext,
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(CardGeometry.SEASON_TILE_ASPECT)
            .alpha(if (tile.playable) 1f else 0.35f)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (tile.isNext) jade else MaterialTheme.colorScheme.surface,
            )
            // "Play" is the tap truth only where the tile can
            // play; a dimmed tile's tap explains instead, so it
            // promises no Play and is never disabled.
            .clickable(
                onClickLabel = if (tile.playable) "Play" else null,
                onClick = onClick,
                role = Role.Button,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tile.number.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (tile.isNext) FontWeight.Bold else FontWeight.SemiBold,
            color = if (tile.isNext) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
            // Paint only (23 Dec 2026): the tile's one stop
            // already says the episode number once.
            modifier = Modifier.clearAndSetSemantics { },
        )
        if (tile.watched && !tile.isNext) {
            Icon(
                painterResource(R.drawable.ic_action_check),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(14.dp)
                    // Paint only (23 Dec 2026): "watched" is in
                    // the tile's one stop.
                    .clearAndSetSemantics { },
                tint = jade,
            )
        }
    }
}

/**
 * 2-button detail (Nov 2026): the "Download an episode" sheet — one
 * row per episode that has a file: its number, the size the server
 * named (never invented), and a tick when it is already saved. Tap a
 * row to save that episode at once (2 taps total: this button, then
 * the row); tick the checkbox to pick episodes for one batch download
 * instead — the Download button below opens the quality sheet once,
 * for all of them. No long-press, no tiny download icon on a tile.
 *
 * Speech (23 Dec 2026): the row, its painted episode/size
 * texts, the checkbox and the Saved tick were separate stops
 * — the checkbox unnamed, the row tap unnamed, saved heard
 * apart from the episode it belongs to. Now the row is one
 * plain stop ([episodeDownloadSheetRowSpokenLabel]) with
 * download tap words only where not saved, the checkbox is
 * its own named stop with its checked state, and the painted
 * texts and tick are silent inside the row stop. The batch
 * button speaks as painted unless the selection holds saved
 * episodes, which it then names. An empty sheet says no
 * episodes are available instead of the tap hint. There is
 * no painted Close button to name — dismiss stays the sheet
 * gesture and Back. Painting — row shape, surface, texts,
 * tick, button — is unchanged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeDownloadSheet(
    rows: List<EpisodeDownloadRow>,
    selected: Set<Pair<Int, Int>>,
    onToggle: (EpisodeDownloadRow) -> Unit,
    onDownloadOne: (EpisodeDownloadRow) -> Unit,
    onDownloadSelected: () -> Unit,
    onDismiss: () -> Unit,
) {
    PlayerSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.detail_download_episode),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.detail_download_episode_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Empty sheet (23 Dec 2026): no row can be
                // tapped, so the hint's tap promise is not
                // spoken — the honest empty fact is, once.
                modifier = if (rows.isEmpty()) {
                    Modifier.semantics {
                        contentDescription = "No episodes are available to download"
                    }
                } else {
                    Modifier
                },
            )
            Spacer(Modifier.height(8.dp))
            for (row in rows) {
                val key = row.season to row.episode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        // One plain stop (23 Dec 2026): episode,
                        // size and saved once; download tap
                        // words only where not already saved.
                        .clickable(
                            onClickLabel = episodeDownloadSheetRowActionLabel(
                                episodeNumber = row.episode,
                                downloaded = row.downloaded,
                            ),
                            onClick = { onDownloadOne(row) },
                            role = Role.Button,
                        )
                        .semantics {
                            contentDescription = episodeDownloadSheetRowSpokenLabel(
                                episodeNumber = row.episode,
                                sizeBytes = row.sizeBytes,
                                downloaded = row.downloaded,
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = selected.contains(key),
                        onCheckedChange = { onToggle(row) },
                        // Its own stop (23 Dec 2026): a separate
                        // tap target, named for its episode;
                        // checked state speaks from the toggle
                        // itself, never from these words.
                        modifier = Modifier.semantics {
                            contentDescription = episodeDownloadSheetSelectSpokenLabel(
                                episodeNumber = row.episode,
                                downloaded = row.downloaded,
                            )
                        },
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                    ) {
                        Text(
                            text = "Episode ${row.episode}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            // Paint only (23 Dec 2026): the row's
                            // one stop says the episode once.
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                        row.sizeBytes?.takeIf { it > 0 }?.let { size ->
                            Text(
                                text = QualityOption.formatBytes(size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                // Paint only (23 Dec 2026): the
                                // row's one stop says the size
                                // once, as painted.
                                modifier = Modifier.clearAndSetSemantics { },
                            )
                        }
                    }
                    if (row.downloaded) {
                        Icon(
                            painterResource(R.drawable.ic_action_check),
                            // Paint only (23 Dec 2026): "saved"
                            // is in the row's one stop, not a
                            // tick stop of its own.
                            contentDescription = null,
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(18.dp)
                                .clearAndSetSemantics { },
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (selected.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                // Saved truth (23 Dec 2026): null where the
                // painted words are the whole truth; where the
                // selection holds saved episodes, the button
                // names them instead of promising fresh
                // downloads for all.
                val batchSpoken = episodeDownloadSheetBatchSpokenLabel(
                    selectedCount = selected.size,
                    savedSelectedCount = rows.count {
                        it.downloaded && selected.contains(it.season to it.episode)
                    },
                )
                Button(
                    shape = RaddTokens.Shape.Pill,
                    onClick = onDownloadSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .then(
                            if (batchSpoken != null) {
                                Modifier.semantics {
                                    contentDescription = batchSpoken
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Text(
                        "Download ${selected.size} episode${if (selected.size == 1) "" else "s"}",
                        // Paint only where the spoken name above
                        // already says the count once, with the
                        // saved truth the paint cannot carry.
                        modifier = if (batchSpoken != null) {
                            Modifier.clearAndSetSemantics { }
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

/**
 * Episode download sheet row speech (23 Dec 2026), pure: one
 * plain stop per row — "Episode 3, size 700 MB", "Episode 3,
 * size not known", "Episode 3, size 700 MB, saved". The painted
 * size is a bare number with no estimate mark and the row model
 * carries no size-truth flag, so speech mirrors the painted
 * size once and upgrades it to neither exact nor about; a
 * missing size says so plainly instead of staying silent, so
 * the download choice is never made on a hidden unknown. No
 * quality, audio or subtitle words ride here — the sheet
 * paints none and invents none. Selected state is not here:
 * the checkbox owns it on its own stop.
 */
internal fun episodeDownloadSheetRowSpokenLabel(
    episodeNumber: Int,
    sizeBytes: Long?,
    downloaded: Boolean,
): String = listOfNotNull(
    "Episode $episodeNumber",
    sizeBytes?.takeIf { it > 0 }
        ?.let { "size ${QualityOption.formatBytes(it)}" }
        ?: "size not known",
    if (downloaded) "saved" else null,
).joinToString(", ")

/**
 * Episode download sheet row tap words (23 Dec 2026), pure:
 * the row tap is the one-episode download path, so it says
 * "Download Episode 3" — only where the episode is not
 * already saved. A saved row keeps its tap (another quality
 * can still be chosen) but promises no download again; its
 * stop already says "saved".
 */
internal fun episodeDownloadSheetRowActionLabel(
    episodeNumber: Int,
    downloaded: Boolean,
): String? = if (downloaded) null else "Download Episode $episodeNumber"

/**
 * Episode download sheet checkbox speech (23 Dec 2026), pure:
 * the checkbox is a separate tap target from the row, so it
 * is its own stop naming its own action and episode —
 * "Select Episode 3 for batch download". Checked state is
 * not in the words: the checkbox's own toggle state speaks
 * it, exact, so it is never heard twice or gone stale. A
 * saved episode warns on this stop too, so selecting it
 * never reads as a download it still needs.
 */
internal fun episodeDownloadSheetSelectSpokenLabel(
    episodeNumber: Int,
    downloaded: Boolean,
): String = listOfNotNull(
    "Select Episode $episodeNumber for batch download",
    if (downloaded) "already saved" else null,
).joinToString(", ")

/**
 * Episode download sheet batch button speech (23 Dec 2026),
 * pure: null where the painted words already tell the whole
 * truth ("Download 3 episodes" speaks as painted, one stop).
 * Where the selection holds episodes already saved, the
 * button says so — "Download 3 episodes, 1 already saved" —
 * instead of promising three fresh downloads.
 */
internal fun episodeDownloadSheetBatchSpokenLabel(
    selectedCount: Int,
    savedSelectedCount: Int,
): String? {
    if (selectedCount <= 0 || savedSelectedCount <= 0) return null
    val episodes = if (selectedCount == 1) "episode" else "episodes"
    return "Download $selectedCount $episodes, $savedSelectedCount already saved"
}

/**
 * A whole-season file: one row that says so plainly, with its own Play
 * and Download. The row's label is the season's own count line, so a
 * pack of 12 episodes reads "Season 1 — 12 episodes", never "1 file".
 *
 * Speech (23 Dec 2026): the card was four stops — the painted
 * season/count text, the painted one-file note, a "Play season"
 * button that named no season, and a bare "Download" that named
 * neither season nor file, beside the season page's own
 * "Download season" and "Download episode" stops. The row itself
 * has no tap, so now it is one plain stop
 * ([seasonPackRowSpokenLabel]: season, the painted count once,
 * one-file truth) with the painted texts silent inside it, and
 * Play and Download stay separate taps with their own distinct
 * stops ([seasonPackPlaySpokenLabel],
 * [seasonPackDownloadSpokenLabel]). There is no checkbox, poster,
 * select-all, batch or Close in this row, and no saved, size or
 * quality fact is carried into it — both callers pass only the
 * season and the two taps, and compose it only where a pack
 * print exists — so no checked state, saved, size, quality or
 * not-available word is spoken or invented. Painting — card
 * shape/surface/padding, texts, jade Play pill, outlined
 * Download, icons — is unchanged.
 */
@Composable
internal fun SeasonPackRow(
    season: SeasonGroup,
    onPlay: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            // One plain stop; buttons separate.
            .semantics {
                contentDescription = seasonPackRowSpokenLabel(
                    season.number, season.episodeCountLabel,
                )
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Season ${season.number} — ${season.episodeCountLabel}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            // Paint only.
            modifier = Modifier.clearAndSetSemantics { },
        )
        Text(
            text = "This season is offered as one file — playing it starts the whole season.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // Paint only.
            modifier = Modifier.clearAndSetSemantics { },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                shape = RaddTokens.Shape.Pill,
                onClick = onPlay,
                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                modifier = Modifier.heightIn(min = 48.dp)
                    // Own stop.
                    .semantics {
                        contentDescription = seasonPackPlaySpokenLabel(season.number)
                    },
            ) {
                Icon(
                    painterResource(R.drawable.ic_player_play_filled),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    "Play season",
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
            OutlinedButton(
                onClick = onKeep,
                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                modifier = Modifier.heightIn(min = 48.dp)
                    // Its own stop (23 Dec 2026): which season,
                    // and that Download keeps the one file —
                    // never the bare painted "Download".
                    .semantics {
                        contentDescription =
                            seasonPackDownloadSpokenLabel(season.number)
                    },
            ) {
                Icon(
                    painterResource(R.drawable.ic_action_download),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    "Download",
                    // Paint only (23 Dec 2026): the button's
                    // stop already says it, with the season.
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}

/**
 * Season pack row speech (23 Dec 2026), pure: one plain stop
 * for the whole card — "Season 1, Full season, offered as one
 * file, playing it starts the whole season", "Season 2, 12
 * episodes, offered as one file, …". The count mirrors the
 * painted [episodeCountLabel] once, exactly as painted (the
 * slice dot speaks as a comma, a blank label invents no
 * number, and "Full season" invents no episode total). No
 * saved, size or quality words ride here — the row carries
 * none of those facts and invents none, so no exact/about
 * size upgrade can be made.
 */
internal fun seasonPackRowSpokenLabel(
    seasonNumber: Int,
    episodeCountLabel: String,
): String {
    val count = episodeCountLabel.replace(" · ", ", ").trim()
    val season = if (count.isEmpty()) {
        "Season $seasonNumber"
    } else {
        "Season $seasonNumber, $count"
    }
    return "$season, offered as one file, " +
        "playing it starts the whole season"
}

/**
 * Season pack Play speech (23 Dec 2026), pure: Play stays its
 * own distinct stop, apart from the row's plain stop and from
 * the season page's next-episode Play — "Play Season 1, one
 * file". No quality word rides here; the row is not given the
 * pack's band and invents none.
 */
internal fun seasonPackPlaySpokenLabel(seasonNumber: Int): String =
    "Play Season $seasonNumber, one file"

/**
 * Season pack Download speech (23 Dec 2026), pure: Download
 * stays its own distinct stop, apart from the row's plain
 * stop and from "Download season" / "Download episode" —
 * "Download Season 1, one file", never the bare painted
 * "Download". No saved or size word rides here; the row is
 * not given either fact and invents neither, so it never
 * promises a fresh download or a size it does not know.
 */
internal fun seasonPackDownloadSpokenLabel(seasonNumber: Int): String =
    "Download Season $seasonNumber, one file"

/**
 * Season header Play speech (23 Dec 2026), pure: the painted
 * label's own truth, said plainly once — "Play S1 E3 · 1080p"
 * speaks "Play Season 1, Episode 3, 1080p", "Play S2 E1"
 * speaks "Play Season 2, Episode 1", and the bare painted
 * "Play Season" (nothing playable to name) still names this
 * page's season. Quality rides only where the paint carries
 * it; no band is invented and none is dropped. A starting
 * stage ("Preparing…", "Getting it ready…", "Starting
 * playback…", "Starting…") speaks its words once with the
 * season, no ellipsis, and never promises an episode the
 * stage does not name. No saved, size or count word rides
 * here — the header button carries none of those facts.
 */
internal fun seasonHeaderPlaySpokenLabel(
    paintedLabel: String,
    seasonNumber: Int,
): String {
    val painted = paintedLabel.trim()
    val episode = Regex("""^Play S(\d+) E(\d+)(?: · (.+))?$""")
        .matchEntire(painted)
    if (episode != null) {
        val base = "Play Season ${episode.groupValues[1]}, " +
            "Episode ${episode.groupValues[2]}"
        val quality = episode.groupValues[3].trim()
        return if (quality.isEmpty()) base else "$base, $quality"
    }
    if (painted == "Play Season" || painted.isEmpty()) {
        return "Play Season $seasonNumber"
    }
    val stage = painted.removeSuffix("…").removeSuffix("...")
        .replace(" · ", ", ").trim()
    return if (stage.isEmpty()) {
        "Play Season $seasonNumber"
    } else {
        "$stage, Season $seasonNumber"
    }
}

/**
 * Season header Download speech (23 Dec 2026), pure: its own
 * distinct stop naming the season — "Download Season 1" —
 * apart from the pack row's "Download Season 1, one file"
 * and the episode sheet's per-episode Download stops, never
 * the painted bare "Download season" that named no season.
 * No count, saved, size or quality word rides here: the
 * header button is given none of those facts (the sheet it
 * opens owns them), so none is invented or promised.
 */
internal fun seasonHeaderDownloadSpokenLabel(seasonNumber: Int): String =
    "Download Season $seasonNumber"

/**
 * Season chip speech (23 Dec 2026), pure: the chip names its
 * season once — "Season 2". Selected state stays on the
 * FilterChip itself and is announced from there, so the word
 * selected is never repeated in the name. No episode count
 * rides here: the painted chip carries none.
 */
internal fun seasonChipSpokenLabel(seasonNumber: Int): String =
    "Season $seasonNumber"

/**
 * Season page chip speech (23 Dec 2026), pure: the painted
 * bare range "1–50" speaks its unit and season once —
 * "Season 1, Episodes 1 to 50", a one-episode page "Season 1,
 * Episode 51". Selected state stays on the FilterChip itself.
 * The range is the tiles actually on that page, exactly as
 * painted; no total beyond the page is invented.
 */
internal fun seasonPageChipSpokenLabel(
    seasonNumber: Int,
    firstEpisode: Int,
    lastEpisode: Int,
): String {
    val first = minOf(firstEpisode, lastEpisode)
    val last = maxOf(firstEpisode, lastEpisode)
    return if (first == last) {
        "Season $seasonNumber, Episode $first"
    } else {
        "Season $seasonNumber, Episodes $first to $last"
    }
}

/**
 * Latest episode speech (23 Dec 2026), pure: the painted
 * "Latest episode" names its season and episode once —
 * "Play latest episode, Season 1, Episode 50" — apart from
 * the header Play stop even where both taps land on the same
 * episode. No quality word rides here; this button is not
 * given a band and invents none.
 */
internal fun seasonLatestEpisodeSpokenLabel(
    seasonNumber: Int,
    episodeNumber: Int,
): String =
    "Play latest episode, Season $seasonNumber, Episode $episodeNumber"
