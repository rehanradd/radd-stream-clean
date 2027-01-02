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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import com.raddstream.app.ui.components.PremiumLockSheet
import com.raddstream.app.ui.components.RaddChip
import com.raddstream.app.ui.components.premiumRules
import com.raddstream.app.ui.components.premiumViewerIsVip
import com.raddstream.app.ui.components.shouldAskNotificationPermission
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.ShimmerBox
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.viewmodel.BatchEpisodeTarget
import com.raddstream.app.viewmodel.DetailNavigationEvent
import com.raddstream.app.viewmodel.DetailViewModel
import com.raddstream.app.viewmodel.EpisodeDownloadRow
import com.raddstream.app.viewmodel.EpisodeProgress
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.PremiumLockSheetState
import com.raddstream.app.viewmodel.SeasonGroup
import com.raddstream.app.viewmodel.detailWarmAudio
import com.raddstream.app.ui.theme.LocalAppDesign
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
 * tiles, KissKH-style — 1 2 3 4 5 6, nothing else on the tile. Only
 * actual episode rows become tiles (guide total never invents
 * numbers); a row with no playable file shows DIMMED.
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
    // Actual episode rows only (24 Dec 2026): guide total 1163 with a
    // proven slice (e.g. E1089-E1100) painted fake tiles 1..1163.
    // A number with no row/guide unit here is not a tile; a guide
    // unit row is playable even before prints materialise.
    var nextFound = false
    return season.episodes
        .filter { it.numberWithinSeason > 0 }
        .distinctBy { it.numberWithinSeason }
        .sortedBy { it.numberWithinSeason }
        .map { episode ->
            val number = episode.numberWithinSeason
            val playable = episode.guideUnitId != null ||
                episode.prints.any { it.playableHere || it.opensProviderPage }
            val watched = progress[season.number to number]?.watched == true
            val isNext = playable && !watched && !nextFound
            if (isNext) nextFound = true
            SeasonTile(number = number, playable = playable, watched = watched, isNext = isNext)
        }
}

/**
 * Lane C2: a present season with no episode tiles and no pack file
 * has nothing to play or download here. The screen says so in
 * simple words and keeps the switch-season chips / back path,
 * instead of dead Play/Download buttons over a blank page.
 * Pack-only (no tiles, pack present) is NOT empty.
 */
internal fun seasonHasNoEpisodes(tileCount: Int, hasPack: Boolean): Boolean =
    tileCount == 0 && !hasPack

/**
 * Season total truth: actual distinct episode rows only, never a
 * guide total. Pack-only / empty seasons paint no total. Pure.
 */
internal fun seasonEpisodeTotalLabel(season: SeasonGroup?): String? {
    if (season == null || season.isPackOnly) return null
    val total = season.episodes
        .filter { it.numberWithinSeason > 0 }
        .distinctBy { it.numberWithinSeason }
        .size
    return when {
        total <= 0 -> null
        total == 1 -> "1 episode"
        else -> "$total episodes"
    }
}

/** Page index clamped to the pages that exist now (tiles can shrink under a remembered page). */
internal fun seasonPageClamp(page: Int, pageCount: Int): Int =
    page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))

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
 * APK4625 lane D: the season header candidate CHAIN, not one URL.
 * Season art first, then every usable backdrop (Detail's chain),
 * then poster candidates — a dead/placeholder first backdrop used
 * to strand Season 2 on a black/empty band for ~5 s while a live
 * backdrop/poster sat behind it. Pure.
 */
internal fun seasonHeaderArtCandidates(
    artworkUrl: String?,
    post: com.raddstream.app.network.models.PostDetail?,
): List<String> = (
    listOfNotNull(artworkUrl?.trim()?.takeIf { it.isNotEmpty() }) +
        (post?.let { detailBackdropCandidates(it) } ?: emptyList()) +
        (post?.let { detailPosterCandidates(it) } ?: emptyList())
    ).distinct()

/** First candidate that has not failed yet; null = branded fallback. Pure. */
internal fun seasonHeaderArtPick(
    candidates: List<String>,
    failed: Set<String>,
): String? = candidates.firstOrNull { it !in failed }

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
    onPlayStream: (streamId: String, title: String, audioLanguage: String?) -> Unit,
    /** A link the server calls a page: show the provider's own page rather than fail quietly. */
    onOpenProviderPage: (streamId: String, title: String) -> Unit = { _, _ -> },
    onOpenDownloads: () -> Unit = {},
    /** 2-button detail (Nov 2026): play a file already on this device ("✓ Downloaded"). */
    onPlayLocal: (uri: String, title: String, startMs: Long) -> Unit = { _, _, _ -> },
    /** 2-button detail (Nov 2026): jump to another season of this title, when it has more than one. */
    onOpenSeason: (Int) -> Unit = {},
    /** Premium lock sheet buy/restore door (existing VIP route), as on Detail. */
    onOpenVipUpgrade: () -> Unit = {},
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    // Premium locks: the same policy and sheet Detail guards every
    // door with. This page guarded none of them — a locked title /
    // season / episode / quality played and downloaded freely from
    // here while Detail answered with the premium sheet.
    val design = LocalAppDesign.current
    val premiumIsVip = premiumViewerIsVip()
    val premiumRules = design.premiumRules()
    val premiumTitleId = ((state.post ?: state.optimisticDetail)
        ?.let { it.id.toLong() } ?: 0L).toInt()
    // Admin content door (access=premium) locks here exactly as on
    // Detail: the season overview must not play/download a title
    // Detail answers with the premium sheet, even when the panel
    // rule list / master switch has not caught up.
    val premiumAccessLocked = !premiumIsVip && !design.premiumForAll &&
        (state.post ?: state.optimisticDetail)?.isPremiumTitleAccess == true
    val premiumTitleLocked = premiumAccessLocked ||
        PremiumLockPolicy.titleLocked(
            design.premiumEnabled, premiumIsVip, design.premiumForAll,
            premiumRules, premiumTitleId)
    val premiumLockedBands = state.qualityOptions.map { it.band }
        .filter { band ->
            PremiumLockPolicy.qualityLocked(
                design.premiumEnabled, premiumIsVip,
                design.premiumForAll, premiumRules, band)
        }.toSet()
    val premiumFreeBands = state.qualityOptions.map { it.band }
        .filter { it !in premiumLockedBands &&
            it !in state.lockedQualityBands }
        .distinct()
    val premiumFreeEpisodes = (if (design.premiumFreeEpisodeLimit > 0)
        listOf("Season 1 Episodes 1-${design.premiumFreeEpisodeLimit} free")
        else emptyList()) + premiumRules.freeEpisodes
        .filter { it.startsWith("$premiumTitleId:") }
        .map { key ->
            val parts = key.split(":")
            "Season ${parts.getOrNull(1)} Episode ${parts.getOrNull(2)} free"
        }
    fun premiumEpisodeLocked(season: Int, episode: Int): Boolean =
        premiumAccessLocked || PremiumLockPolicy.episodeLocked(
            design.premiumEnabled, premiumIsVip,
            design.premiumForAll, premiumRules,
            premiumTitleId, season, episode)
    fun premiumSeasonLocked(season: Int): Boolean =
        premiumAccessLocked || PremiumLockPolicy.seasonLocked(
            design.premiumEnabled, premiumIsVip,
            design.premiumForAll, premiumRules,
            premiumTitleId, season)
    var premiumSheet by remember {
        mutableStateOf<PremiumLockSheetState?>(null)
    }
    fun showPremiumSheet(what: String, free: List<String>) {
        premiumSheet = PremiumLockSheetState.forLock(
            masterEnabled = design.premiumEnabled || premiumAccessLocked,
            isVip = premiumIsVip,
            premiumForAll = design.premiumForAll,
            locked = true, what = what, freeOptions = free)
    }
    fun guardPremiumEpisode(season: Int, episode: Int, action: () -> Unit) {
        if (premiumEpisodeLocked(season, episode)) {
            showPremiumSheet(
                "Season $season Episode $episode",
                premiumFreeEpisodes +
                    premiumFreeBands.map { "$it quality" })
        } else {
            action()
        }
    }
    // Whole-season doors: a free episode in this season is still a
    // way in (the sheet's selection excludes locked episodes), so
    // only a season with no free episode answers with the sheet.
    // The season pack is one file for every episode — a free
    // episode never unlocks it, so its guard is strict.
    fun guardPremiumSeason(action: () -> Unit) {
        val freeInSeason = premiumRules.freeEpisodes.any {
            it.startsWith("$premiumTitleId:$seasonNumber:")
        }
        if (premiumAccessLocked ||
            (premiumSeasonLocked(seasonNumber) && !freeInSeason)) {
            showPremiumSheet(
                "Season $seasonNumber",
                premiumFreeEpisodes +
                    premiumFreeBands.map { "$it quality" })
        } else {
            action()
        }
    }
    fun guardPremiumPack(action: () -> Unit) {
        // The pack holds every episode: Season 1's free episodes
        // never unlock the whole file (seasonLocked alone leaked it).
        if (premiumAccessLocked || PremiumLockPolicy.packLocked(
                design.premiumEnabled, premiumIsVip,
                design.premiumForAll, premiumRules,
                premiumTitleId, seasonNumber)
        ) {
            showPremiumSheet(
                "Season $seasonNumber",
                premiumFreeEpisodes +
                    premiumFreeBands.map { "$it quality" })
        } else {
            action()
        }
    }
    fun premiumDownloadLimitReached(extra: Int = 1): Boolean =
        PremiumLockPolicy.limitReached(
            design.premiumEnabled, premiumIsVip, design.premiumForAll,
            state.savedDownloadCount + extra - 1,
            design.premiumFreeDownloadLimit)
    premiumSheet?.let { sheetState ->
        PremiumLockSheet(
            state = sheetState,
            onDismiss = { premiumSheet = null },
            onOpenPremium = onOpenVipUpgrade,
        )
    }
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
                    onPlayStream(event.streamId, event.title, event.audioLanguage)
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

    // Toast fix (2 Jan 2027): same message/action pairing as Detail —
    // the action shows only when set with this exact message.
    val pairedSnackbarLabel = state.snackbarActionLabel
        ?.takeIf { state.snackbarMessage == state.actionMessage }
    LaunchedEffect(state.actionMessage, pairedSnackbarLabel) {
        state.actionMessage?.let { msg ->
            // 2-button detail (Nov 2026): the snackbar carries the action
            // the ViewModel named ("See downloads" / "Free space") — a tap
            // opens Downloads, and nothing ever navigates away on its own.
            val result = snackbarHostState.showRaddSnackbar(
                message = msg,
                actionLabel = pairedSnackbarLabel,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.onSnackbarAction()
            }
            viewModel.clearActionMessage(msg)
        }
    }

    // Phone 16 / 6-across shipped; wider windows centre a readable
    // column and add tile columns instead of giant number tiles.
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val sidePadding = maxOf(
        16.dp,
        ResponsiveLayout.readableSidePaddingDp(screenWidthDp).dp,
    )
    val tileColumns = ResponsiveLayout.seasonTileColumns(screenWidthDp)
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
                        val seasonTotal = seasonEpisodeTotalLabel(season)
                        val seasonSubtitle = listOfNotNull(postTitle, seasonTotal)
                            .joinToString(" \u00b7 ")
                        if (seasonSubtitle.isNotBlank()) {
                            Text(
                                text = seasonSubtitle,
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
                    .padding(horizontal = sidePadding),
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
                contentPadding = PaddingValues(horizontal = sidePadding, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // DT-3 (round 2): the loading state mirrors the real
                // layout — two button bars + tile rows — never a bare
                // spinner or a "Loading season…" line. A shimmer that
                // looks like the page is what the home rails already do.
                // APK4625 lane D: the skeleton mirrors the real page —
                // art band first, then buttons/tiles — never bare black.
                item {
                    ShimmerBox(
                        modifier = Modifier.fillMaxWidth()
                            .aspectRatio(CardGeometry.SEASON_ART_ASPECT),
                        shape = RaddTokens.Shape.Group,
                    )
                }
                item { ShimmerBox(modifier = Modifier.fillMaxWidth().height(48.dp), shape = RaddTokens.Shape.Group) }
                item { ShimmerBox(modifier = Modifier.fillMaxWidth().height(48.dp), shape = RaddTokens.Shape.Group) }
                items(4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(tileColumns) {
                            ShimmerBox(
                                modifier = Modifier.weight(1f).aspectRatio(CardGeometry.SEASON_TILE_ASPECT),
                                shape = RaddTokens.Shape.Input,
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
                    .padding(horizontal = sidePadding),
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
                val seasonEmpty = seasonHasNoEpisodes(tiles.size, packPrint != null)
                val seasons = state.layout?.seasons ?: emptyList()
                // 2-button detail (Nov 2026): 50 tiles per page — a 1,000+
                // episode season is 20+ pages, and one long list is a
                // scroll nobody finishes. The page resets when the
                // season changes.
                val pageSize = 50
                val pageCount = (tiles.size + pageSize - 1) / pageSize
                var page by remember(seasonNumber) { mutableStateOf(0) }
                // Clamp: tiles can shrink under a remembered page
                // (season switch / proof landing) — an unclamped page
                // painted an empty grid or crashed page tabs.
                val safePage = seasonPageClamp(page, pageCount)
                val pageTiles = if (pageCount > 1) {
                    tiles.drop(safePage * pageSize).take(pageSize)
                } else {
                    tiles
                }
                val latestPlayable = tiles.lastOrNull { it.playable }?.number
                // The episode sheet's own state: whether it is open, and
                // which rows are ticked for a batch download. It lives
                // here, on this screen — the quality sheet it opens lives
                // in the shared ViewModel, like the detail page's.
                var showEpisodeSheet by remember(seasonNumber) { mutableStateOf(false) }
                var selectedEpisodes by remember(seasonNumber) { mutableStateOf<Set<Pair<Int, Int>>>(emptySet()) }
                // Detail redesign (Nov 2026): the tiles are rows in a
                // LazyColumn, not a LazyVerticalGrid — the catalog grid
                // rule owns every grid's columns (CatalogGridColumns), and
                // a season's numbers are not posters. Six per row on
                // phone (more on wider windows), a long scrollable list
                // for a 100+ episode series.
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentPadding = PaddingValues(horizontal = sidePadding, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Lane 9: the season art band (SEASON_ART_ASPECT was
                    // defined for exactly this and never painted). Kids
                    // Lock already gated the whole page above; APK4625
                    // lane D: candidate chain + branded title band when
                    // no art lands, never a black/empty band.
                    item {
                        SeasonHeaderArt(
                            seasonNumber = season.number,
                            artworkUrl = season.artworkUrl,
                            post = state.post,
                            title = postTitle,
                        )
                    }
                    // 2-button detail (Nov 2026): two buttons at the top —
                    // Play Season (the next unwatched episode, 1 tap) and
                    // Download Season (the sheet's whole-season row).
                    // Downloads are locked in Kids Mode, so there is no
                    // Download button to tap there. Lane C2: an empty
                    // season hides both — they would be dead taps.
                    if (!seasonEmpty) item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                shape = RaddTokens.Shape.Pill,
                                onClick = {
                                    // Play Season plays the next
                                    // unwatched (else first playable)
                                    // episode — guard that episode.
                                    val target = tiles.firstOrNull { it.isNext }
                                        ?: tiles.firstOrNull { it.playable }
                                    if (target != null) {
                                        guardPremiumEpisode(season.number, target.number) {
                                            viewModel.playSeason(season.number)
                                        }
                                    } else {
                                        guardPremiumSeason {
                                            viewModel.playSeason(season.number)
                                        }
                                    }
                                },
                                enabled = !state.playStarting,
                                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_player_play_filled),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(if (state.playStarting) state.playStage ?: stringResource(R.string.detail_starting) else viewModel.seasonPlayLabel(season.number))
                            }
                            if (!state.kidsMode) {
                                OutlinedButton(
                                    onClick = { guardPremiumSeason { viewModel.openDownloadSeasonSheet(season) } },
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
                                    Text("Download season")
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
                                    RaddChip(
                                        selected = other.number == season.number,
                                        onClick = { if (other.number != season.number) onOpenSeason(other.number) },
                                        label = { Text("Season ${other.number}") },
                                    )
                                }
                            }
                        }
                    }
                    // Lane C2 empty season: simple guidance, with the
                    // season chips above as the switch path and Back
                    // here when this is the only season.
                    if (seasonEmpty) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "No episodes here yet. Try another season.",
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                )
                                OutlinedButton(
                                    onClick = onBackClick,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Back to details")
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
                                        RaddChip(
                                            selected = p == safePage,
                                            onClick = { page = p },
                                            label = { Text("$first–$last") },
                                        )
                                    }
                                }
                                latestPlayable?.let { latest ->
                                    TextButton(
                                        onClick = { guardPremiumEpisode(season.number, latest) { viewModel.playEpisodeAtPreferredBand(season.number, latest) } },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.detail_latest_episode))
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
                                onPlay = { guardPremiumPack { viewModel.playPrint(packPrint) } },
                                onKeep = {
                                    guardPremiumPack {
                                        if (premiumDownloadLimitReached()) {
                                            showPremiumSheet(
                                                "Free downloads full (${design.premiumFreeDownloadLimit})",
                                                listOf("${design.premiumFreeDownloadLimit} free downloads"))
                                        } else {
                                            downloadWithStoragePermission {
                                                viewModel.keepPrint(packPrint)
                                            }
                                        }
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
                    items(pageTiles.chunked(tileColumns), key = { row -> "tile-row-${row.first().number}" }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { tile ->
                                EpisodeTile(
                                    tile = tile,
                                    locked = premiumEpisodeLocked(season.number, tile.number),
                                    onClick = {
                                        if (tile.playable) {
                                            // Season quality switch (Dec
                                            // 2026): a tile plays at the
                                            // episode's own band — its
                                            // pick, the Video-row pick,
                                            // then Auto — not always the
                                            // best print.
                                            guardPremiumEpisode(season.number, tile.number) {
                                                viewModel.playEpisodeAtPreferredBand(season.number, tile.number)
                                            }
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
                            // tiles keep the full row width instead of
                            // stretching to fill the row.
                            repeat(tileColumns - row.size) {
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
                            // A locked episode never ticks into a
                            // batch — the tap answers with the
                            // premium sheet, as on Detail.
                            if (premiumEpisodeLocked(row.season, row.episode) &&
                                (row.season to row.episode) !in selectedEpisodes
                            ) {
                                guardPremiumEpisode(row.season, row.episode) {}
                            } else {
                                val key = row.season to row.episode
                                selectedEpisodes = if (selectedEpisodes.contains(key)) {
                                    selectedEpisodes - key
                                } else {
                                    selectedEpisodes + key
                                }
                            }
                        },
                        onDownloadOne = { row ->
                            // Season quality switch (Dec 2026): one
                            // episode's download opens its quality sheet
                            // (pick the band) instead of saving the
                            // recommended band silently. The sheet's own
                            // row taps go through the storage-permission
                            // wrapper, so opening the sheet needs none.
                            guardPremiumEpisode(row.season, row.episode) {
                                showEpisodeSheet = false
                                viewModel.openEpisodeDownloadSheet(row.season, row.episode)
                            }
                        },
                        onDownloadSelected = {
                            val targets = selectedEpisodes
                                .map { (s, e) -> BatchEpisodeTarget(s, e) }
                                .sortedWith(compareBy({ it.season }, { it.episode }))
                            val lockedTarget = targets.firstOrNull {
                                premiumEpisodeLocked(it.season, it.episode)
                            }
                            if (lockedTarget != null) {
                                guardPremiumEpisode(
                                    lockedTarget.season, lockedTarget.episode,
                                ) {}
                            } else {
                                showEpisodeSheet = false
                                selectedEpisodes = emptySet()
                                viewModel.openBatchDownloadSheet(targets)
                            }
                        },
                        onDismiss = { showEpisodeSheet = false },
                    )
                }
                state.qualitySheet?.let { sheet ->
                    DetailQualitySheet(
                        sheet = sheet,
                        // Same premium guards + sheet truth Detail
                        // passes: locked bands/episodes crown and
                        // answer with the sheet, the season episode
                        // list and batch doors are wired, and the
                        // language chips start on the Detail pick.
                        onPlayOption = { option ->
                            if (option.band in premiumLockedBands ||
                                premiumTitleLocked ||
                                PremiumLockPolicy.targetLocked(
                                    design.premiumEnabled, premiumIsVip,
                                    design.premiumForAll, premiumRules,
                                    premiumTitleId, sheet.season, sheet.episode)
                            ) {
                                showPremiumSheet(
                                    "This quality",
                                    premiumFreeBands.map { "$it quality" })
                            } else {
                                viewModel.playSheetOption(option)
                            }
                        },
                        onDownloadOption = { option ->
                            if (premiumDownloadLimitReached() &&
                                option.band !in premiumLockedBands &&
                                !premiumTitleLocked &&
                                !PremiumLockPolicy.targetLocked(
                                    design.premiumEnabled, premiumIsVip,
                                    design.premiumForAll, premiumRules,
                                    premiumTitleId,
                                    sheet.wholeSeasonNumber ?: sheet.season,
                                    sheet.episode)) {
                                showPremiumSheet(
                                    "Free downloads full (${design.premiumFreeDownloadLimit})",
                                    listOf("${design.premiumFreeDownloadLimit} free downloads"))
                            } else if (option.band in premiumLockedBands ||
                                premiumTitleLocked ||
                                PremiumLockPolicy.targetLocked(
                                    design.premiumEnabled, premiumIsVip,
                                    design.premiumForAll, premiumRules,
                                    premiumTitleId,
                                    sheet.wholeSeasonNumber ?: sheet.season,
                                    sheet.episode) ||
                                (sheet.wholeSeasonNumber != null &&
                                    sheet.episode == null &&
                                    PremiumLockPolicy.packLocked(
                                        design.premiumEnabled, premiumIsVip,
                                        design.premiumForAll, premiumRules,
                                        premiumTitleId,
                                        sheet.wholeSeasonNumber)) ||
                                premiumDownloadLimitReached()
                            ) {
                                showPremiumSheet(
                                    "This quality",
                                    premiumFreeBands.map { "$it quality" })
                            } else {
                                downloadWithStoragePermission {
                                    viewModel.downloadSheetOption(option)
                                }
                            }
                        },
                        onSeriesRow = { kind ->
                            guardPremiumSeason {
                                if (kind ==
                                    com.raddstream.app.viewmodel.SeriesDownloadKind.NEXT_EPISODE &&
                                    premiumDownloadLimitReached()
                                ) {
                                    showPremiumSheet(
                                        "Free downloads full (${design.premiumFreeDownloadLimit})",
                                        listOf("${design.premiumFreeDownloadLimit} free downloads"))
                                } else {
                                    viewModel.downloadSeriesRow(kind)
                                }
                            }
                        },
                        onLockedRow = {
                            if (premiumLockedBands.isNotEmpty() ||
                                premiumTitleLocked
                            ) {
                                showPremiumSheet(
                                    "This quality",
                                    premiumFreeBands.map { "$it quality" })
                            } else {
                                viewModel.onLockedQualityRow()
                            }
                        },
                        onDismiss = viewModel::dismissQualitySheet,
                        seasonEpisodes = state.layout?.seasons
                            ?.firstOrNull {
                                it.number == (sheet.wholeSeasonNumber ?: sheet.season)
                            }?.episodes.orEmpty(),
                        seasonMissingNote = state.layout?.seasons
                            ?.firstOrNull {
                                it.number == (sheet.wholeSeasonNumber ?: sheet.season)
                            }?.missingEpisodesNote,
                        episodeDownloadable = viewModel::episodeHasDownloadCopy,
                        onSelectEpisodes = viewModel::openBatchDownloadSheet,
                        onStartBatch = { band, targets, audio ->
                            if (premiumDownloadLimitReached(targets.size) &&
                                band !in premiumLockedBands && !premiumTitleLocked &&
                                !PremiumLockPolicy.batchLocked(
                                    design.premiumEnabled, premiumIsVip,
                                    design.premiumForAll, premiumRules,
                                    premiumTitleId,
                                    targets.map { it.season to it.episode })) {
                                showPremiumSheet(
                                    "Free downloads full (${design.premiumFreeDownloadLimit})",
                                    listOf("${design.premiumFreeDownloadLimit} free downloads"))
                            } else if (band in premiumLockedBands || premiumTitleLocked ||
                                PremiumLockPolicy.batchLocked(
                                    design.premiumEnabled, premiumIsVip,
                                    design.premiumForAll, premiumRules,
                                    premiumTitleId,
                                    targets.map { it.season to it.episode }) ||
                                premiumDownloadLimitReached(targets.size)) {
                                showPremiumSheet(
                                    "This quality",
                                    premiumFreeBands.map { "$it quality" })
                            } else downloadWithStoragePermission {
                                viewModel.startBatchDownload(band, targets, audioOverride = audio)
                            }
                        },
                        posterUrl = state.post?.posterUrl,
                        posterTitle = sheet.title ?: state.post?.title,
                        originalLanguage = state.post?.originalLanguage,
                        selectedAudio = state.openAudioLanguage ?: state.post?.openAudio
                            ?: detailWarmAudio(state.region) ?: state.post?.cardLanguage,
                        premiumLockedBands = premiumLockedBands,
                        lockedEpisodeNumbers = state.layout?.seasons
                            ?.firstOrNull {
                                it.number == (sheet.wholeSeasonNumber ?: sheet.season)
                            }?.episodes.orEmpty()
                            .map { it.numberWithinSeason }
                            .filter { episode ->
                                premiumEpisodeLocked(
                                    sheet.wholeSeasonNumber ?: sheet.season ?: 0,
                                    episode,
                                )
                            }.toSet(),
                        onLockedEpisode = { episode ->
                            showPremiumSheet(
                                "Season ${sheet.wholeSeasonNumber ?: sheet.season ?: 0} Episode $episode",
                                premiumFreeEpisodes +
                                    premiumFreeBands.map { "$it quality" })
                        },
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
 */
@Composable
internal fun EpisodeTile(
    tile: SeasonTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Premium-locked for this viewer: lock mark + spoken state,
     *  same truth the tap guard answers with the sheet. */
    locked: Boolean = false,
) {
    val jade = MaterialTheme.colorScheme.primary
    val description = when {
        locked -> "Episode ${tile.number}, Premium locked"
        !tile.playable -> "Episode ${tile.number}, not available"
        tile.isNext -> "Episode ${tile.number}, next to watch"
        tile.watched -> "Episode ${tile.number}, watched"
        else -> "Episode ${tile.number}"
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(CardGeometry.SEASON_TILE_ASPECT)
            .alpha(if (tile.playable) 1f else 0.35f)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (tile.isNext) jade else MaterialTheme.colorScheme.surface,
            )
            .clickable(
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
        )
        if (locked) {
            Icon(
                painterResource(R.drawable.ic_action_lock),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (tile.watched && !tile.isNext) {
            Icon(
                painterResource(R.drawable.ic_action_check),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(14.dp),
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
        // LazyColumn, never Column+scroll over every row: a 1000+
        // episode season composed all rows at once (OOM/jank).
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.detail_download_episode),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.detail_download_episode_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            items(rows.distinctBy { it.season to it.episode }, key = { row -> "dl-${row.season}-${row.episode}" }) { row ->
                val key = row.season to row.episode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = { onDownloadOne(row) }, role = Role.Button),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = selected.contains(key),
                        onCheckedChange = { onToggle(row) },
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
                        )
                        row.sizeBytes?.takeIf { it > 0 }?.let { size ->
                            Text(
                                text = QualityOption.formatBytes(size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (row.downloaded) {
                        Icon(
                            painterResource(R.drawable.ic_action_check),
                            contentDescription = "Saved",
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (selected.isNotEmpty()) {
                item {
                Spacer(Modifier.height(8.dp))
                Button(
                    shape = RaddTokens.Shape.Pill,
                    onClick = onDownloadSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        "Download ${selected.size} episode${if (selected.size == 1) "" else "s"}",
                    )
                }
                }
            }
        }
    }
}

/**
 * A whole-season file: one row that says so plainly, with its own Play
 * and Download. The row's label is the season's own count line, so a
 * pack of 12 episodes reads "Season 1 — 12 episodes", never "1 file".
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Season ${season.number} — ${season.episodeCountLabel}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "This season is offered as one file — playing it starts the whole season.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                shape = RaddTokens.Shape.Pill,
                onClick = onPlay,
                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_player_play_filled),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text("Play season")
            }
            OutlinedButton(
                onClick = onKeep,
                // Detail review (Nov 2026, P1): the 48dp touch-target floor.
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_action_download),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text("Download")
            }
        }
    }
}

/**
 * APK4625 lane D: season header art with the Detail candidate chain.
 * A failed candidate advances to the next backdrop/poster at once
 * (small retry budget while a next candidate exists); when every
 * candidate has failed — or the title carries no art at all — the
 * band is a branded title surface, never a black/empty box. While a
 * candidate loads, the shimmer band holds the shape.
 */
@Composable
internal fun SeasonHeaderArt(
    seasonNumber: Int,
    artworkUrl: String?,
    post: com.raddstream.app.network.models.PostDetail?,
    title: String?,
) {
    val candidates = remember(artworkUrl, post?.id, post?.backdropList, post?.posterUrl) {
        seasonHeaderArtCandidates(artworkUrl, post)
    }
    var failed by remember(seasonNumber, candidates) {
        mutableStateOf<Set<String>>(emptySet())
    }
    val art = seasonHeaderArtPick(candidates, failed)
    val band = Modifier
        .fillMaxWidth()
        .aspectRatio(CardGeometry.SEASON_ART_ASPECT)
        .clip(RoundedCornerShape(16.dp))
    if (art == null) {
        Box(
            modifier = band.background(RaddTokens.Color.Ink950),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title ?: "Season $seasonNumber",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    textAlign = TextAlign.Center,
                )
                if (title != null) {
                    Text(
                        text = "Season $seasonNumber",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }
    CatalogImage(
        url = art,
        contentDescription = null,
        modifier = band,
        surface = ImageSurface.Hero,
        fallbackLabel = title,
        fallbackTone = com.raddstream.app.ui.components.FallbackTone.Hero,
        loadingDeadlineMs = 8_000L,
        loadingContent = {
            ShimmerBox(modifier = Modifier.fillMaxSize(), shape = RaddTokens.Shape.Group)
        },
        onLoadFailed = { failed = failed + art },
        // A next candidate exists: advance fast instead of burning
        // the full retry budget + deadline on a dead first backdrop.
        maxAutoRetries = if (candidates.any { it != art && it !in failed }) 1 else 4,
        delayedRetryEnabled = candidates.none { it != art && it !in failed },
    )
}
