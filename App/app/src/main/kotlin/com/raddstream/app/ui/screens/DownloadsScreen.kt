package com.raddstream.app.ui.screens

import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.viewmodel.HomeFilter

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.raddstream.app.player.PastedText
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.classifyPastedText
import com.raddstream.app.player.classifyOfflineSidecars
import com.raddstream.app.R
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.data.cache.RetryPolicy
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadMetadataSnapshot
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DownloadSpeed
import com.raddstream.app.data.downloads.isUnknownQualityLabel
import com.raddstream.app.data.downloads.normalizeSavedQualityLabel
import com.raddstream.app.data.downloads.PREPARING_SLOW_MS
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.WireText
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.PanelAdCard
import com.raddstream.app.ui.components.DownloadsSkeleton
import com.raddstream.app.ui.components.ErrorState
import com.raddstream.app.ui.components.ImageFallbackCard
import com.raddstream.app.ui.components.shinyJadeBackground
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.theme.PressHaptics
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.ui.components.isWhiteLogoArt
import com.raddstream.app.ui.components.isPlaceholderHeroArt
import com.raddstream.app.viewmodel.DownloadRow
import com.raddstream.app.viewmodel.deviceOrNull
import com.raddstream.app.viewmodel.queuedDevicePositions
import com.raddstream.app.viewmodel.DownloadRowSection
import com.raddstream.app.viewmodel.downloadRowSection
import com.raddstream.app.viewmodel.sectionedDownloadRows
import com.raddstream.app.viewmodel.queuedKeepPositions
import com.raddstream.app.viewmodel.displayDownloadTitle
import com.raddstream.app.viewmodel.DownloadsUiState
import com.raddstream.app.viewmodel.DownloadsViewModel
import com.raddstream.app.viewmodel.KeepState
import com.raddstream.app.viewmodel.KeepRoute
import com.raddstream.app.viewmodel.KeptItem
import com.raddstream.app.data.cache.KeepsBudgetStatus
import com.raddstream.app.viewmodel.StorageInfo
import com.raddstream.app.viewmodel.downloadsSavedBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
private fun syncScopeFrom(scope: DownloadScope): PlayerSessionStore.SyncScope? {
    val normalized = scope.normalized()
    val workRef = normalized.workRef
        ?: normalized.postId.takeIf { it > 0 }?.let { "local-post:$it" }
        ?: normalized.workId.takeIf { it > 0L }?.let { "local-work:$it" }
        ?: return null
    return PlayerSessionStore.SyncScope(
        workRef = workRef,
        workType = normalized.workType,
        season = normalized.season.takeIf { it > 0 } ?: 0,
        episode = normalized.episode.takeIf { it > 0 } ?: 0,
        postId = normalized.postId,
        workId = normalized.workId.takeIf { it > 0L } ?: 0L,
        localOnly = normalized.localOnly || normalized.workRef == null,
    )
}

/**
 * 3941 flaw 1: stage a device download's separate audio/subtitle
 * sidecars under its local URI so offline play merges the audio and
 * offers the subtitles instead of playing the video-only file mute.
 */
private fun stageDownloadSidecars(uri: String, labels: List<String>, uris: List<String>) {
    PlayerSessionStore.Instance.stageOfflineSidecars(
        uri,
        classifyOfflineSidecars(labels, uris),
    )
}

private fun stageDownloadScope(
    key: String,
    scope: DownloadScope,
    posterUrl: String?,
    metadata: com.raddstream.app.data.downloads.DownloadMetadataSnapshot? = null,
) {
    syncScopeFrom(scope)?.let { PlayerSessionStore.Instance.stageWorkRef(key, it) }
    PlayerSessionStore.Instance.stageTitleMeta(
        key,
        PlayerSessionStore.TitleMeta(
            posterUrl = posterUrl,
            year = metadata?.year,
            castNames = metadata?.castNames.orEmpty(),
        ),
    )
}

@Composable
fun DownloadsScreen(
    onBackClick: () -> Unit,
    /** 3834: false at the Downloads tab root — a back arrow there only
     *  popped to Home and promised a return to Detail it cannot make. */
    showBack: Boolean = true,
    onPlay: (KeptItem) -> Unit = {},
    onPlayLocal: (uri: String, title: String) -> Unit = { _, _ -> },
    onOpenLocalFiles: () -> Unit = {},
    // Phase 4 (Downloads #4): a VIP-gated keep offers an upgrade path.
    onOpenVipUpgrade: () -> Unit = {},
    // Phase 4 (Downloads #14): the empty state's action goes to browsable
    // content (Search), not back to wherever the viewer came from.
    onBrowseClick: () -> Unit = onBackClick,
    // 27 Dec 2026: the paste-a-link door lives here too, not only in
    // Search — a checker on Downloads found Local files/storage but
    // no way to paste a direct video link to play or save.
    kidsMode: Boolean = false,
    onPlayDirectUrl: (url: String, title: String) -> Unit = { _, _ -> },
    onDownloadDirectUrl: (url: String, title: String) -> Unit = { _, _ -> },
    onHeaderSearch: () -> Unit = {},
    onHeaderTab: (HomeFilter) -> Unit = {},
    onHeaderLive: () -> Unit = {},
    onPremiumClick: () -> Unit = onOpenVipUpgrade,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    // A keep tap has to ask the engine a question before it can navigate, and navigation is a
    // side effect — so it runs on the composition's own scope and dies with the screen.
    val clicks = rememberCoroutineScope()
    // D15: a completion ticks the haptic the moment a download finishes —
    // the notice itself is announced by the status row's live region (D20).
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        viewModel.completionEvents.collect {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    // Phase 4 (Downloads #7): a queued device row names its place in line —
    // 1-based among queued device rows, in list order.
    // 3834: FIFO by enqueue time — list order is newest-first, which
    // numbered a season queue backwards (E3 "#1").
    val queuedPositions: Map<String, Int> = queuedDevicePositions(state.allDownloads)
    val queuedKeepPos: Map<String, Int> = queuedKeepPositions(state.allDownloads)
    // P2-12 (audit B-43): the rows' entered set — the My List pattern
    // (MyListScreen, round 6 §4), copied exactly: the set lives here,
    // above the LazyColumn, so a row that scrolls out and back finds its
    // key already in the set and renders settled instead of replaying its
    // stagger. Session-scoped: a new download is a new key, so it still
    // staggers in on arrival, and rows already on screen never re-animate
    // when the list shifts.
    var enteredRowKeys by remember { mutableStateOf(setOf<String>()) }
    // b3729: removing a download asks first — the x and the swipe used
    // to delete/cancel instantly, so one stray tap lost a finished
    // file. The pending row's own action runs only on confirm.
    var pendingRemoval by remember { mutableStateOf<PendingDownloadRemoval?>(null) }
    fun requestRemoval(title: String, actionLabel: String, onConfirm: () -> Unit) {
        pendingRemoval = PendingDownloadRemoval(title, actionLabel, onConfirm)
    }
    // b3729 Preparing cap: while a preparing row is on screen, tick
    // the expiry so a hung resolve fails honestly at the cap instead
    // of reading "Preparing download..." forever.
    val hasPreparing = state.allDownloads.any { row ->
        row.deviceOrNull?.pauseKind == DeviceDownloadPauseKind.PREPARING
    }
    // 3834: tick a clock too — expiry alone emits nothing until the cap,
    // so "taking longer than usual" never painted and Preparing looked
    // frozen. The tick repaints the age line every 5 s.
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(hasPreparing) {
        viewModel.expireStalePreparing()
        while (hasPreparing) {
            delay(5_000L)
            nowMs = System.currentTimeMillis()
            viewModel.expireStalePreparing()
        }
    }
    pendingRemoval?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(downloadRemoveConfirmTitle(pending.actionLabel)) },
            text = { Text(downloadRemoveConfirmBody(pending.actionLabel, pending.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        DiagnosticsBus.recordScreenAction("downloads", "delete-confirm", "action=${pending.actionLabel}")
                        pendingRemoval = null
                        pending.onConfirm()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(pending.actionLabel) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoval = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Keep it") }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .headerDotBackground(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.background)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = RaddTokens.Space.Xs, end = RaddTokens.Space.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showBack) {
                        IconButton(onClick = onBackClick, modifier = Modifier.size(48.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_arrow_left),
                                contentDescription = "Back",
                                modifier = Modifier.size(RaddTokens.Icon.Lg),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (showBack) 0.dp else RaddTokens.Space.Md),
                    ) {
                        Text(
                            text = "Downloads",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        downloadsSummaryLabel(state.allDownloads)?.let { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("downloadsSummary"),
                            )
                        }
                    }
                    IconButton(onClick = onHeaderSearch, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_search),
                            contentDescription = "Search titles",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(RaddTokens.Icon.Lg),
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                )
            }
        },
    ) { contentPadding ->
        // D19: pull-to-refresh — the same refresh the top-bar button runs.
        // Round 6: the indicator is a tonal circle whose scale and alpha
        // ride the expressive spatial/effects springs as the finger drags —
        // the M3 default snaps, this one eases in and out. Invisible at
        // rest (distanceFraction 0), so the goldens are unaffected;
        // reduced motion snaps it in instead. While refreshing the target
        // is 1f, so the spinner stays fully visible for the whole refresh
        // even after the finger lifts.
        val pullState = rememberPullToRefreshState()
        val reduceMotion = rememberReduceMotion()
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refresh,
            state = pullState,
            indicator = {
                val pullTarget = if (state.isRefreshing) 1f else pullState.distanceFraction
                val pullFraction by animateFloatAsState(
                    targetValue = pullTarget,
                    animationSpec = if (reduceMotion) snap() else RaddMotion.defaultSpatial(),
                    label = "pullScale",
                )
                val pullAlpha by animateFloatAsState(
                    targetValue = pullTarget,
                    animationSpec = if (reduceMotion) snap() else RaddMotion.defaultEffects(),
                    label = "pullAlpha",
                )
                if (pullFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                scaleX = pullFraction
                                scaleY = pullFraction
                                alpha = pullAlpha
                            },
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = RaddTokens.Elevation.Raised,
                            shadowElevation = RaddTokens.Elevation.Raised,
                        ) {
                            Box(
                                modifier = Modifier.size(
                                    RaddTokens.Component.DownloadsPullRefreshDiscSize,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(RaddTokens.Spinner.Pull),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        strokeWidth = RaddTokens.Spinner.StrokeLarge,
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        progress = { pullState.distanceFraction },
                                        modifier = Modifier.size(RaddTokens.Spinner.Pull),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        strokeWidth = RaddTokens.Spinner.StrokeLarge,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize().padding(contentPadding),
        ) {
        val adDesign = com.raddstream.app.ui.theme.LocalAppDesign.current
        val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
        LazyColumn(
            // Keyboard up: the list shrinks above it, so the paste
            // field and its Play/Download row are never covered.
            modifier = Modifier.fillMaxSize().imePadding(),
            // Phone gutter 12 (shipped); foldable/tablet centre a
            // readable column instead of stretching download rows
            // across the full width (ResponsiveLayout).
            contentPadding = PaddingValues(
                start = ResponsiveLayout.readableSidePaddingDp(
                    androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp,
                ).dp,
                end = ResponsiveLayout.readableSidePaddingDp(
                    androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp,
                ).dp,
                top = RaddTokens.Space.Gutter,
                bottom = RaddTokens.Space.Gutter,
            ),
            // Spacious pass (7 Dec 2026): the list gap tightens 16→8dp —
            // the 16dp outer gutter stays, the rows sit closer together.
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            // Paste-a-link first: always visible (empty, loading, or
            // full list), so Play/Download of a direct video link is
            // one paste away. Kids Lock hides it — a pasted address
            // is unvetted content (NavGraph also refuses both doors).
            if (!kidsMode) {
                item(key = "downloadsPasteLink") {
                    DownloadsPasteLinkEntry(
                        onPlay = { url, title -> DiagnosticsBus.recordScreenAction("downloads", "paste-play"); onPlayDirectUrl(url, title) },
                        onDownload = { url, title -> DiagnosticsBus.recordScreenAction("downloads", "paste-download"); onDownloadDirectUrl(url, title) },
                    )
                }
            }
            // Lane3 Netflix pattern: Smart Downloads first, then the
            // downloads themselves. Storage / local files / ad sit
            // below the content, not above it.
            state.statusMessage?.let { msg ->
                item {
                    // A notice the viewer can clear — and undo, when it names
                    // a sweep deletion. The old plain line persisted until it
                    // was overwritten or the screen died.
                    // D20: the notice row is the screen's polite live region
                    // — a completion or an error is announced to TalkBack
                    // the moment it lands.
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.canUndoSweep || state.canUndoRemove) {
                            // Spacious pass (7 Dec 2026): Undo stays the
                            // notice's primary action, but as a compact
                            // text button — 48dp target, no extra
                            // horizontal padding.
                            TextButton(
                                onClick = {
                                    if (state.canUndoRemove) viewModel.undoRemove()
                                    else viewModel.undoSweep()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = "Undo delete" },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("Undo")
                            }
                        }
                        IconButton(
                            onClick = viewModel::clearStatus,
                            modifier = Modifier.semantics { contentDescription = "Dismiss notice" },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_close),
                                contentDescription = "Dismiss",
                            )
                        }
                    }
                }
            }

            if (state.isLoading && !state.hasAnything) {
                item { DownloadsSkeleton() }
            }
            if (state.loadError != null && !state.hasAnything && !state.isLoading) {
                item {
                    ErrorState(
                        title = "Downloads did not load",
                        message = state.loadError ?: "Downloads did not load. Try again.",
                        onRetry = viewModel::refresh,
                        fillScreen = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (state.hasAnything) {
                // MovieBox lesson: Downloaded / Local files as two clear
                // tabs at the top, not a buried row at the list's end.
                // Lane3 simplify: the tab carries no count — the header
                // summary ("3 downloads · 2.1 GB") is the one count and
                // the one downloads size on this screen.
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                        OutlinedButton(
                            onClick = { DiagnosticsBus.recordScreenAction("downloads", "local-files-tap"); onOpenLocalFiles() },
                            shape = RaddTokens.Shape.Pill,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text("Local files", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    }
                }
                // Lane3 simplify: no available-space line here — the
                // StorageCard below the rows is the one phone-space
                // truth (free + used of total), said once.
                if (pausableDownloadCount(state) >= 2) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Pause anytime · continue safe",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { DiagnosticsBus.recordScreenAction("downloads", "pause-all"); viewModel.pauseAll() },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Pause all") }
                        }
                    }
                }
                val sectionedRows = sectionedDownloadRows(state.allDownloads).distinctBy { downloadRowKey(it) }
                itemsIndexed(
                    sectionedRows,
                    // P2-12: the row key is [downloadRowKey] — the same
                    // identity the entrance set tracks, so the key and the
                    // set can never drift apart.
                    key = { _, row -> downloadRowKey(row) },
                ) { index, row ->
                    // D16 + D19: a row glides to its new place when the list
                    // changes, and a swipe runs the row's own actions —
                    // pause/resume one way, cancel/delete the other — never
                    // gesture-only, the buttons stay.
                    // Round 6: the entrance stagger — rows fade + rise in
                    // with the expressive spring on load and when a new
                    // download is added; animateItem stays on the outer
                    // wrapper so placement still glides.
                    DownloadRowEntrance(
                        index = index,
                        // P2-12 (audit B-43): the entered-ids set — the
                        // My List pattern. A row that scrolls out and back
                        // finds its key already in the set and renders
                        // settled instead of replaying its stagger.
                        enterId = downloadRowKey(row),
                        enteredIds = enteredRowKeys,
                        onEntered = { enteredRowKeys = enteredRowKeys + it },
                        modifier = Modifier.animateItem(),
                    ) {
                    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                    // Lane B: section word is the row's real state —
                    // failed rows read "Needs attention", paused rows
                    // "Paused", never everything "Downloading".
                    val section = downloadRowSection(row)
                    val showSectionHeader = index == 0 ||
                        downloadRowSection(sectionedRows[index - 1]) != section
                    if (showSectionHeader) {
                        val failedInSection = if (section == DownloadRowSection.NEEDS_ATTENTION) {
                            sectionedRows.filterIsInstance<DownloadRow.Device>()
                                .filter { it.download.state == DeviceDownloadState.FAILED || it.download.state == DeviceDownloadState.PARTIAL }
                                .map { it.download }
                        } else emptyList()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = RaddTokens.Space.Sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = section.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = when (section) {
                                    DownloadRowSection.DOWNLOADING -> MaterialTheme.colorScheme.primary
                                    DownloadRowSection.NEEDS_ATTENTION -> MaterialTheme.colorScheme.error
                                    DownloadRowSection.DOWNLOADED -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (failedInSection.size >= 2) {
                                TextButton(
                                    onClick = { failedInSection.forEach { viewModel.resumeDownload(it) } },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Retry all", color = MaterialTheme.colorScheme.primary)
                                }
                                TextButton(
                                    onClick = {
                                        requestRemoval(
                                            "${failedInSection.size} failed downloads",
                                            "Remove",
                                        ) { failedInSection.forEach { viewModel.removeDownload(it) } }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Clear all", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                    SwipeableDownloadRow(
                        swipeActions = downloadSwipeActions(row, viewModel, ::requestRemoval),
                    ) {
                    when (row) {
                        is DownloadRow.Device -> DeviceDownloadRow(
                            item = row.download,
                            queuePosition = queuedPositions[row.download.id],
                            nowMs = nowMs,
                            onRestart = { DiagnosticsBus.recordScreenAction("downloads", "restart-tap"); viewModel.restartDownload(row.download) },
                            isDeferred = row.download.id in state.deferredDownloadIds,
                            onPlay = {
                                DiagnosticsBus.recordScreenAction("downloads", "play-tap", "state=${row.download.state}")
                                if (!viewModel.localPlayLocked(row.download)) {
                                row.download.localUri?.let { uri ->
                                    // Carry the title's scope (staged under
                                    // the download handle at Detail time)
                                    // onto the file URI, so downloaded
                                    // playback writes history / Continue
                                    // Watching like a stream does.
                                    if (syncScopeFrom(row.download.scope) != null) {
                                        stageDownloadScope(uri, row.download.scope, row.download.posterUrl, row.download.metadata)
                                    } else {
                                        PlayerSessionStore.Instance.peekWorkRef(row.download.handle)
                                            ?.let { scope ->
                                                PlayerSessionStore.Instance.stageWorkRef(uri, scope)
                                            }
                                        PlayerSessionStore.Instance.stageTitleMeta(
                                            uri,
                                            PlayerSessionStore.TitleMeta(
                                                posterUrl = row.download.posterUrl,
                                                year = null,
                                                castNames = emptyList(),
                                            ),
                                        )
                                    }
                                    stageDownloadSidecars(
                                        uri, row.download.sidecarLabels, row.download.sidecarUris,
                                    )
                                    onPlayLocal(uri, row.download.title)
                                } ?: viewModel.reportUnplayable()
                                }
                            },
                            onPause = { DiagnosticsBus.recordScreenAction("downloads", "pause-tap", "state=${row.download.state}"); viewModel.pauseDownload(row.download) },
                            onResume = { DiagnosticsBus.recordScreenAction("downloads", "continue-tap", "resumeOffset=${row.download.bytesDownloaded} state=${row.download.state}"); viewModel.resumeDownload(row.download) },
                            onDownloadNow = { DiagnosticsBus.recordScreenAction("downloads", "download-now-tap"); viewModel.downloadNow(row.download) },
                            onRemove = {
                                requestRemoval(
                                    row.download.title,
                                    deviceRemoveLabel(row.download.state),
                                ) { viewModel.removeDownload(row.download) }
                            },
                        )
                        is DownloadRow.Keep -> KeptItemRow(
                            item = row.item,
                            queuePosition = queuedKeepPos[row.item.id],
                            // Local bytes first, the redirector handle only if the engine could not
                            // name a complete file: a keep that is really on the device needs no
                            // network, no resolver round-trip, and no live upstream to play.
                            onPlay = {
                                DiagnosticsBus.recordScreenAction("downloads", "keep-play-tap")
                                clicks.launch {
                                    when (val route = viewModel.playRoute(row.item)) {
                                        is KeepRoute.Local -> {
                                            stageDownloadScope(route.uri, row.item.scope, row.item.posterUrl, row.item.metadata)
                                            onPlayLocal(route.uri, row.item.title)
                                        }
                                        is KeepRoute.Stream -> {
                                            stageDownloadScope(route.handle, row.item.scope, row.item.posterUrl, row.item.metadata)
                                            // Batch C: warm the handle in parallel
                                            // with the navigation, so the player
                                            // 302s from the banked answer.
                                            viewModel.warmStreamHandle(route.handle)
                                            onPlay(row.item)
                                        }
                                        KeepRoute.NothingPlayable -> viewModel.reportUnplayable()
                                    }
                                }
                            },
                            onCancel = {
                                requestRemoval(
                                    row.item.title,
                                    keepRemoveLabel(row.item.state),
                                ) { viewModel.cancel(row.item) }
                            },
                            onRetry = { viewModel.retry(row.item) },
                            onPause = { viewModel.pause(row.item) },
                            onUpgrade = onOpenVipUpgrade,
                        )
                        is DownloadRow.Both -> Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RaddTokens.Shape.Card)
                                .background(MaterialTheme.colorScheme.surface),
                        ) {
                            // 3834: ONE card, title once — "Saved file"
                            // half, divider, compact "In app" half; each
                            // half's x removes only its own side.
                            DeviceDownloadRow(
                            mergedBadge = null,
                            inMergedCard = true,
                            item = row.download,
                            queuePosition = queuedPositions[row.download.id],
                            nowMs = nowMs,
                            onRestart = { DiagnosticsBus.recordScreenAction("downloads", "restart-tap"); viewModel.restartDownload(row.download) },
                            isDeferred = row.download.id in state.deferredDownloadIds,
                            onPlay = {
                                DiagnosticsBus.recordScreenAction("downloads", "play-tap", "state=${row.download.state}")
                                if (!viewModel.localPlayLocked(row.download)) {
                                row.download.localUri?.let { uri ->
                                    // Carry the title's scope (staged under
                                    // the download handle at Detail time)
                                    // onto the file URI, so downloaded
                                    // playback writes history / Continue
                                    // Watching like a stream does.
                                    if (syncScopeFrom(row.download.scope) != null) {
                                        stageDownloadScope(uri, row.download.scope, row.download.posterUrl, row.download.metadata)
                                    } else {
                                        PlayerSessionStore.Instance.peekWorkRef(row.download.handle)
                                            ?.let { scope ->
                                                PlayerSessionStore.Instance.stageWorkRef(uri, scope)
                                            }
                                        PlayerSessionStore.Instance.stageTitleMeta(
                                            uri,
                                            PlayerSessionStore.TitleMeta(
                                                posterUrl = row.download.posterUrl,
                                                year = null,
                                                castNames = emptyList(),
                                            ),
                                        )
                                    }
                                    stageDownloadSidecars(
                                        uri, row.download.sidecarLabels, row.download.sidecarUris,
                                    )
                                    onPlayLocal(uri, row.download.title)
                                } ?: viewModel.reportUnplayable()
                                }
                            },
                            onPause = { DiagnosticsBus.recordScreenAction("downloads", "pause-tap", "state=${row.download.state}"); viewModel.pauseDownload(row.download) },
                            onResume = { DiagnosticsBus.recordScreenAction("downloads", "continue-tap", "resumeOffset=${row.download.bytesDownloaded} state=${row.download.state}"); viewModel.resumeDownload(row.download) },
                            onDownloadNow = { DiagnosticsBus.recordScreenAction("downloads", "download-now-tap"); viewModel.downloadNow(row.download) },
                            onRemove = {
                                requestRemoval(
                                    row.download.title,
                                    deviceRemoveLabel(row.download.state),
                                ) { viewModel.removeDownload(row.download) }
                            },
                        )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = RaddTokens.Space.Md),
                                thickness = RaddTokens.Divider.Hairline,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            )
                            KeptItemRow(
                            mergedBadge = null,
                            mergedCompact = true,
                            item = row.item,
                            queuePosition = queuedKeepPos[row.item.id],
                            // Local bytes first, the redirector handle only if the engine could not
                            // name a complete file: a keep that is really on the device needs no
                            // network, no resolver round-trip, and no live upstream to play.
                            onPlay = {
                                DiagnosticsBus.recordScreenAction("downloads", "keep-play-tap")
                                clicks.launch {
                                    when (val route = viewModel.playRoute(row.item)) {
                                        is KeepRoute.Local -> {
                                            stageDownloadScope(route.uri, row.item.scope, row.item.posterUrl, row.item.metadata)
                                            onPlayLocal(route.uri, row.item.title)
                                        }
                                        is KeepRoute.Stream -> {
                                            stageDownloadScope(route.handle, row.item.scope, row.item.posterUrl, row.item.metadata)
                                            // Batch C: warm the handle in parallel
                                            // with the navigation, so the player
                                            // 302s from the banked answer.
                                            viewModel.warmStreamHandle(route.handle)
                                            onPlay(row.item)
                                        }
                                        KeepRoute.NothingPlayable -> viewModel.reportUnplayable()
                                    }
                                }
                            },
                            onCancel = {
                                requestRemoval(
                                    row.item.title,
                                    keepRemoveLabel(row.item.state),
                                ) { viewModel.cancel(row.item) }
                            },
                            onRetry = { viewModel.retry(row.item) },
                            onPause = { viewModel.pause(row.item) },
                            onUpgrade = onOpenVipUpgrade,
                        )
                        }

                    }
                    }
                    }
                    }
                }
            }

            if (state.hasAnything) {
                // Storage demoted below poster rows (MovieBox audit).
                item { StorageCard(state.storage, keepsBudget = state.keepsBudget, onFreeUpSpace = viewModel::freeUpSpace) }
                // MovieBox exact: content first, settings card below rows.
                item {
                    SmartDownloadsCard(
                        enabled = state.smartDownloadsEnabled,
                        onEnabledChange = viewModel::setSmartDownloadsEnabled,
                    )
                }
            }
            if (!state.hasAnything && !state.isLoading && state.loadError == null) {
                item {
                    // Empty state, compact (APK4766 gap flaw): icon,
                    // one line, one button — no tall padded card and
                    // no big dead gap above storage/local rows.
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .fillParentMaxHeight(0.55f)
                            .testTag("downloadsEmpty")
                            .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm, Alignment.CenterVertically),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_download),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        Spacer(Modifier.height(RaddTokens.Space.Xs))
                        Text(
                            "Nothing downloaded yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Save movies and episodes to watch offline without using data.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        Button(
                            onClick = onBrowseClick,
                            shape = RaddTokens.Shape.Pill,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = RaddTokens.Space.Xl),
                        ) { Text("Find titles", fontWeight = FontWeight.Bold) }
                    }
                }
            }
            // Lane C: empty extras only on a truly empty, loaded
            // screen. Before, Storage/Local/Smart painted under the
            // loading skeleton and under the load error too (extra
            // cards, wrong empty state), and Smart Downloads + ad
            // cluttered a screen with nothing downloaded. Empty now
            // reads: empty state, storage truth, local-files door.
            if (showDownloadsEmptyExtras(state)) {
                item { StorageCard(state.storage, keepsBudget = state.keepsBudget, onFreeUpSpace = viewModel::freeUpSpace) }
            }
            if (showDownloadsEmptyExtras(state)) item { LocalFilesEntry(onOpenLocalFiles) }
            if (state.hasAnything &&
                adDesign.adPlacementVisible(AdPlacements.DOWNLOADS, adViewer)) {
                item(key = "downloadsAd") { PanelAdCard(AdPlacements.DOWNLOADS, adViewer) }
            }
        }
        }
    }
}

/**
 * P2-12 (audit B-43): the stable identity of a download row — the same
 * string the LazyColumn keys the row by, so the entrance set and the list
 * can never drift apart. A device row is its download id, a keep its item
 * id; the prefix keeps the two kinds distinct.
 */
/**
 * What the Downloads paste field offers for [raw] text: the same
 * classification Search uses, so both doors agree — only a direct
 * video file (.mp4/.m3u8 over http(s)) gets Play/Download.
 */
internal fun downloadsPasteDoor(raw: String): PastedText = classifyPastedText(raw)

/**
 * Paste a direct video link, then Play it now or Download it for
 * offline. The field holds the address only until a door is tapped;
 * the row never shows the address back, only the file name.
 */
@Composable
private fun DownloadsPasteLinkEntry(
    onPlay: (url: String, title: String) -> Unit,
    onDownload: (url: String, title: String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val pasted = downloadsPasteDoor(text)
    val focusManager = LocalFocusManager.current
    Column(
        modifier = Modifier.fillMaxWidth().testTag("downloadsPasteLinkEntry"),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Paste a video link") },
            placeholder = { Text("https://…/video.m3u8") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            // Done answers: keyboard drops, the Play/Download row
            // (or the why-not line) is right there under the field.
            keyboardActions = KeyboardActions(
                onDone = { focusManager.clearFocus() },
            ),
            modifier = Modifier.fillMaxWidth().testTag("downloadsPasteLinkField"),
        )
        when (pasted) {
            is PastedText.DirectVideo -> Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
                Text(
                    text = pasted.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    // Clear first: the field holds the address only
                    // until a door is tapped — a stale link left in
                    // place re-offered Play/Download on return and a
                    // second tap enqueued the same download twice.
                    onClick = { text = ""; onDownload(pasted.url, pasted.title) },
                    shape = RaddTokens.Shape.Pill,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("downloadsPasteDownload"),
                ) { Text("Download", style = MaterialTheme.typography.labelMedium) }
                Button(
                    onClick = { text = ""; onPlay(pasted.url, pasted.title) },
                    shape = RaddTokens.Shape.Pill,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("downloadsPastePlay"),
                ) { Text("Play", style = MaterialTheme.typography.labelMedium) }
            }
            PastedText.YouTube, is PastedText.PageLink -> Text(
                text = "That can't play here — paste a direct video file link instead.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PastedText.NotAUrl -> if (text.isNotBlank()) {
                Text(
                    text = "Paste a full video link, starting with https://",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Lane C: the empty screen's extra cards (storage, local files)
 * show only when the screen is truly empty and loaded -- never
 * under the skeleton or the load error, where they read as extra
 * wrong content. A downloaded item (hasAnything) uses the list
 * branch above, so it always shows instead of the empty state.
 */
internal fun showDownloadsEmptyExtras(state: DownloadsUiState): Boolean =
    !state.hasAnything && !state.isLoading && state.loadError == null

private fun downloadRowKey(row: DownloadRow): String = when (row) {
    is DownloadRow.Device -> "device-${row.download.id}"
    is DownloadRow.Keep -> "keep-${row.item.id}"
    is DownloadRow.Both -> "both-${row.download.id}-${row.item.id}"
}

/**
 * Round 6 (Downloads): row entrance stagger — the Home rail pattern.
 * Rows enter with a spring stagger (index × 60ms) on load and when a new
 * download is added (a new key gets a fresh entrance; rows already on
 * screen keep their remembered visible state, so they do not re-animate
 * when the list shifts). Fade + short rise on the expressive specs;
 * reduced motion gets a plain fade. Paparazzi renders with a frozen
 * clock, so in inspection mode the entrance is already over and the
 * golden shows what the phone shows after it settles.
 * P2-12 (audit B-43): "remembered visible state" used to mean the
 * wrapper's own local state — which died with the recycled slot, so a
 * row that scrolled out and back replayed its entrance anyway. The
 * visibility now reads the parent's entered set ([enteredIds], the My
 * List pattern), which outlives the slot: once a row's key is in the
 * set, the row renders settled.
 */
@Composable
private fun DownloadRowEntrance(
    index: Int,
    enterId: String,
    enteredIds: Set<String>,
    onEntered: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val inInspectionMode = LocalInspectionMode.current
    val reduceMotion = rememberReduceMotion()
    val isEntered = enterId in enteredIds
    LaunchedEffect(enterId) {
        if (inInspectionMode) return@LaunchedEffect
        if (enterId in enteredIds) return@LaunchedEffect
        if (!reduceMotion) delay(minOf(index, 4) * 60L)
        onEntered(enterId)
    }
    AnimatedVisibility(
        visible = isEntered || inInspectionMode,
        enter = fadeIn(
            animationSpec = if (reduceMotion) snap() else RaddMotion.defaultEffects(),
        ) + if (reduceMotion) {
            EnterTransition.None
        } else {
            slideInVertically(
                initialOffsetY = { it / 4 },
                animationSpec = RaddMotion.defaultSpatial(),
            )
        },
        modifier = modifier,
    ) {
        content()
    }
}

/**
 * Lane3 Netflix pattern: Smart Downloads lives on the Downloads page,
 * not only in Settings — one switch, honest words (Wi-Fi only, next
 * episode). Same store the Settings switch writes.
 */
@Composable
private fun SmartDownloadsCard(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surface)
            .padding(RaddTokens.Space.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_download),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(RaddTokens.Icon.Lg) // 20dp family glyph,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Auto next episode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (enabled) {
                    "Downloads the next episode automatically on Wi-Fi."
                } else {
                    "Off — turn on to download next episodes on Wi-Fi."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
            modifier = Modifier.semantics { contentDescription = "Auto next episode" },
        )
    }
}

@Composable
private fun LocalFilesEntry(onOpenLocalFiles: () -> Unit) {
    // Spacious pass (7 Dec 2026): demoted from a full card to a slim list
    // row — 12dp padding, a 24dp icon, a one-line bodySmall subtitle. The
    // chevron stays: the row still opens the local library in one tap.
    // UI2027: the shared press feedback — the row is a tap target, so a
    // tap scales + ticks like every other row in the app.
    val entrySource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(interactionSource = entrySource) { onOpenLocalFiles() }
            .pressScale(entrySource)
            .padding(RaddTokens.Space.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_folder),
            contentDescription = "Videos on this phone",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(RaddTokens.Icon.Lg) // 20dp family glyph,
        )
        Column(
            modifier = Modifier.weight(1f).padding(start = RaddTokens.Space.Md),
        ) {
            Text(
                "Videos on this phone",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.local_library_entry_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_action_chevron_right),
            contentDescription = "Open videos on this phone",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    PressHaptics(entrySource)
}

/** Rows Pause all can act on, counted per painted row: a merged
 * Both row is ONE download, so its two active halves must not
 * reach the >=2 gate alone and paint Pause all beside its own
 * pause. Pure. */
internal fun pausableDownloadCount(state: DownloadsUiState): Int =
    state.allDownloads.count { row ->
        when (row) {
            is DownloadRow.Device -> row.download.canPause
            is DownloadRow.Keep -> row.item.state == KeepState.DOWNLOADING ||
                row.item.state == KeepState.QUEUED
            is DownloadRow.Both -> row.download.canPause ||
                row.item.state == KeepState.DOWNLOADING ||
                row.item.state == KeepState.QUEUED
        }
    }

@Composable
internal fun StorageCard(
    storage: StorageInfo?,
    /** C-5: the user-keeps budget — the card warns once keeps reach 75% of it. */
    keepsBudget: KeepsBudgetStatus? = null,
    onFreeUpSpace: () -> Unit = {},
) {
    // Spacious pass (7 Dec 2026): 12dp padding, 6dp inner gaps, and the
    // wide "How to free space" text button becomes a compact info icon
    // docked at the header's top-right corner — same action, same
    // contentDescription, 48dp target.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surface)
            .padding(RaddTokens.Space.Md),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_action_folder),
                contentDescription = null, // decorative: "Phone space" text beside it
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(RaddTokens.Icon.Lg),
            )
            Text(
                text = if (storage == null) {
                    "Phone space"
                } else {
                    "${formatGib(storage.freeBytes)} free"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (storage != null) {
                IconButton(
                    // DL-2 (7 Dec 2026): the icon explains how to free
                    // space — it deletes nothing itself, so the label says
                    // what it does instead of promising an action. The old
                    // "Free up space" read as a button that frees space;
                    // tapping it only showed a message.
                    onClick = onFreeUpSpace,
                    modifier = Modifier
                        .size(RaddTokens.Touch.MinTarget)
                        .semantics { contentDescription = "How to free space" },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_info),
                        // The button semantics above carry the name once.
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (storage == null) {
            Text("Phone space not available.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        DownloadProgressBar(
            progress = { storage.usedFraction },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            "${formatGib(storage.usedBytes)} used of ${formatGib(storage.totalBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (storage.lowSpace) {
            Text(
                "Low space — free up room.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        // C-5: keeps are permanent until the viewer deletes them, and the keeps budget
        // removes the least-watched saved video first when full — say so while there is
        // still room to delete something by hand instead of after it is gone.
        if (keepsBudget?.approachingBudget == true) {
            Text(
                "Saved videos nearly full — ${formatGib(keepsBudget.usedBytes)} of " +
                    "${formatGib(keepsBudget.budgetBytes)} used. " +
                    "Least-watched removed first when full.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Robo run 9: the print label is painted only when it says something the
// title does not — and it speaks with the title, so two files sharing one
// quality label never speak identically. Internal for the run-9 label test.
//
// Stitch Downloads mockup (2026-11-15): the row is a thumb + title +
// "quality · size" + a jade progress bar with real percent/speed, and icon
// actions on the right (play when finished, pause while downloading, × to
// remove). The status pill is gone — the status line already says the state
// in words, so the pill said it twice.

/**
 * Screens sprint (23 Dec 2026): easy, not more things. A download
 * row is a 56dp poster, a one-line title, then the progress bar and
 * one small percent · speed · time-left row, with simple icons
 * (play / pause / delete). Quality, size, bytes, attempt and badge
 * text stay off the row; the title also stays in semantics so
 * TalkBack names the download the same way. Episode (S1 E3) stays
 * small: every episode of a season shares one poster, so it is
 * part of identifying the row, like the poster itself.
 */
/** READY with no local address is a ghost, never "Ready offline". Pure. */
internal fun deviceReadyOffline(item: DeviceDownload): Boolean =
    item.state == DeviceDownloadState.READY && !item.localUri.isNullOrBlank()

/** READY/EXPIRING keep with no handle or source key is a ghost. Pure. */
internal fun keepReadyOffline(item: KeptItem): Boolean =
    (item.state == KeepState.READY || item.state == KeepState.EXPIRING) &&
        (!item.streamHandle.isNullOrBlank() || item.sourceKey.isNotBlank())

internal fun simplePercentText(percent: Int?): String =
    percent?.let { "$it%" } ?: "Starting"

/**
 * APK4673: the VISIBLE simple row's percent slot. Bytes complete
 * reads Finishing… — the old Finishing label lived only in the
 * unused deviceStatusLine, so the row the viewer actually sees
 * sat at a capped 99% through sync/probe/rename. Pure.
 */
internal fun simpleDownloadPercentText(
    state: DeviceDownloadState,
    bytesDownloaded: Long,
    bytesTotal: Long,
    percent: Int?,
): String = if (
    com.raddstream.app.data.downloads.isFinishingDownload(
        state, bytesDownloaded, bytesTotal,
    )
) {
    "Finishing…"
} else {
    simplePercentText(percent)
}

internal fun simpleSpeedText(bytesPerSec: Long, stalled: Boolean): String = when {
    stalled -> "Stopped"
    bytesPerSec > 0L -> DownloadSpeed.formatSpeed(bytesPerSec)
    else -> "Waiting"
}

/**
 * Owner rule (23 Dec 2026): percent line + speed + time left, minimum
 * text. Time left paints only when the honest ETA is known and the
 * download is moving — a stopped or unknown download shows no made-up
 * time. Short words only: "4 min left", never "about".
 */
internal fun simpleEtaText(etaSeconds: Long?, stalled: Boolean): String? =
    if (stalled) null
    else DownloadSpeed.formatEta(etaSeconds)?.removePrefix("about ")

@Composable
private fun BigPercentLine(
    big: String,
    side: String? = null,
    sideColor: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        Text(
            big,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = true,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        side?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = sideColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SimpleIconAction(
    iconRes: Int,
    description: String,
    source: MutableInteractionSource,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        interactionSource = source,
        modifier = Modifier
            .size(RaddTokens.Component.DownloadsSimpleIconActionSize)
            .pressScale(source)
            .semantics { contentDescription = description },
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(RaddTokens.Icon.Lg), // 20dp family glyph, touch seat unchanged
        )
    }
}

/** MovieBox lesson (24 Dec clips): a finished download's action is a
 * small jade Play pill the eye finds at once — not a bare glyph. 48dp
 * touch height stays; the pill itself is compact. */
@Composable
internal fun DownloadPlayPill(description: String, source: MutableInteractionSource, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        interactionSource = source,
        shape = RaddTokens.Shape.Pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        contentPadding = PaddingValues(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xs),
        modifier = Modifier.heightIn(min = 48.dp).pressScale(source)
            .shinyJadeBackground(RaddTokens.Shape.Pill)
            .semantics { contentDescription = description },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_player_play_filled),
            contentDescription = null,
            modifier = Modifier.size(RaddTokens.Icon.Sm),
        )
        Spacer(Modifier.width(RaddTokens.Space.Xs))
        Text("Play", fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun EpisodeTag(label: String?) {
    label?.let {
        Text(
            it,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Screens sprint: the row title; two lines so narrow/large-font rows stay readable. */
@Composable
private fun DownloadRowTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

/**
 * Screens sprint: percent · speed · time-left on ONE small row
 * (the ETA used to stack under a big percent). Each part stays its
 * own text node; a missing ETA simply leaves the row shorter —
 * never a made-up time.
 */
@Composable
private fun DownloadMetaLine(percent: String, speed: String, eta: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
    ) {
        Text(
            percent,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            "·",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            speed,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        eta?.let {
            Text(
                "·",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/**
 * MovieBox benchmark, cleaned: ONE poster-library row system for every
 * download — device files and kept items share this shell (poster,
 * title, episode/quality/size tag, status body, right actions) so the
 * two ledgers can never drift into two visual languages. Logic stays
 * in each row; only the frame is shared. Jade progress, dark surface,
 * no ads, no uploader/source words.
 */
@Composable
private fun DownloadLibraryRowShell(
    posterUrl: String?,
    title: String,
    tagLine: String?,
    showPosterAndTitle: Boolean = true,
    cardBackground: Boolean = true,
    cardModifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
    actions: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .then(
                if (cardBackground) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier,
            )
            .then(cardModifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RaddTokens.Space.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            if (showPosterAndTitle) {
                Box(modifier = Modifier.semantics { contentDescription = title }) {
                    DownloadThumb(posterUrl = posterUrl)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                if (showPosterAndTitle) {
                    DownloadRowTitle(title)
                    EpisodeTag(tagLine)
                }
                body()
            }
            actions()
        }
    }
}

@Composable
internal fun DeviceDownloadRow(
    item: DeviceDownload,
    queuePosition: Int? = null,
    mergedBadge: String? = null,
    inMergedCard: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
    onRestart: () -> Unit = {},
    isDeferred: Boolean = false,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDownloadNow: () -> Unit = {},
    onRemove: () -> Unit,
) {
    val cleanTitle = displayDownloadTitle(cleanDownloadTitle(item.title), item.printLabel)
    val languageLabel =
        downloadLanguageLabel(item.title, item.printLabel, item.sidecarLabels, item.fileName,
            item.metadata?.audioLanguages.orEmpty())
    val reduceMotion = rememberReduceMotion()
    val animatedProgress by animateFloatAsState(
        targetValue = item.progress,
        animationSpec = RaddMotion.defaultSpatial(),
        label = "downloadProgress",
    )
    val shownProgress = if (reduceMotion) item.progress else animatedProgress
    val playSource = remember { MutableInteractionSource() }
    val pauseSource = remember { MutableInteractionSource() }
    val resumeSource = remember { MutableInteractionSource() }
    val downloadNowSource = remember { MutableInteractionSource() }
    val removeSource = remember { MutableInteractionSource() }
    DownloadLibraryRowShell(
        posterUrl = item.posterUrl,
        title = cleanTitle,
        tagLine = downloadRowTagLine(
            item.scope.episodeLabel(cleanTitle, item.printLabel, forceShow = true),
            item.printLabel,
            item.bytesTotal,
            item.band,
            languageLabel = languageLabel,
            totalApprox = item.totalApprox,
            metaSegments = downloadMetadataSegments(cleanTitle, languageLabel, item.metadata),
        ),
        cardBackground = !inMergedCard,
        // One control per action: the Play pill is the row's play
        // door, exactly as on the Keep row. The whole card used to
        // be a second Play tap target for the same onPlay. Semantics
        // still merge (title/tag/state read as one row); the action
        // pills stay their own nodes.
        cardModifier = Modifier.semantics(mergeDescendants = true) {},
        body = {
                when (item.state) {
                    DeviceDownloadState.DOWNLOADING -> {
                        DownloadProgressBar(
                            progress = if (item.bytesTotal > 0) ({ shownProgress }) else null,
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        DownloadMetaLine(
                            percent = if (item.percent != null) {
                                simpleDownloadPercentText(
                                    item.state, item.bytesDownloaded,
                                    item.bytesTotal, item.percent,
                                )
                            } else if (item.bytesDownloaded > 0L) {
                                formatMiB(item.bytesDownloaded)
                            } else {
                                "Starting"
                            },
                            speed = if (
                                com.raddstream.app.data.downloads
                                    .isFinishingDownload(
                                        item.state, item.bytesDownloaded,
                                        item.bytesTotal,
                                    )
                            ) {
                                "Saving…"
                            } else {
                                simpleSpeedText(item.bytesPerSec, item.stalled)
                            },
                            eta = simpleEtaText(item.etaSeconds, item.stalled),
                        )
                    }
                    DeviceDownloadState.QUEUED -> {
                        BigPercentLine(
                            big = downloadWaitingLabel(queuePosition, isDeferred),
                            side = item.percent?.takeIf { it > 0 }?.let { simplePercentText(it) },
                        )
                    }
                    DeviceDownloadState.PAUSED,
                    DeviceDownloadState.FAILED,
                    DeviceDownloadState.PARTIAL -> {
                        if (item.bytesTotal > 0) {
                            DownloadProgressBar(
                                progress = { shownProgress },
                                modifier = Modifier.fillMaxWidth(),
                                color = if (item.state == DeviceDownloadState.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        BigPercentLine(
                            big = when {
                                item.percent != null -> simplePercentText(item.percent)
                                item.pauseKind == DeviceDownloadPauseKind.PREPARING -> "Preparing…"
                                item.state == DeviceDownloadState.FAILED -> "Didn't start"
                                item.state == DeviceDownloadState.PARTIAL -> "Incomplete"
                                else -> "Paused"
                            },
                            side = when {
                                item.pauseKind == DeviceDownloadPauseKind.PREPARING -> "Waiting"
                                item.state == DeviceDownloadState.FAILED -> "Failed"
                                item.state == DeviceDownloadState.PARTIAL -> "Half saved"
                                else -> "Paused"
                            },
                            sideColor = when {
                                item.state == DeviceDownloadState.FAILED -> MaterialTheme.colorScheme.error
                                item.state == DeviceDownloadState.PARTIAL -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        if (item.state == DeviceDownloadState.FAILED) {
                            item.failureReason?.let { reason ->
                                Text(
                                    reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    DeviceDownloadState.READY -> {
                        if (deviceReadyOffline(item)) {
                            ReadyOfflineLine()
                        } else {
                            BigPercentLine(big = "Not on this phone")
                        }
                    }
                }
            },
            actions = {
            // Simple icons only: play / pause / delete. No word pills.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SimpleIconAction(
                    iconRes = R.drawable.ic_action_close,
                    description = "${deviceRemoveLabel(item.state)} $cleanTitle",
                    source = removeSource,
                    onClick = onRemove,
                )
                when {
                    item.playing -> DownloadPlayPill("Play $cleanTitle", playSource, onPlay)
                    item.state == DeviceDownloadState.DOWNLOADING && item.stalled ->
                        SimpleIconAction(
                            R.drawable.ic_action_refresh, "Retry $cleanTitle", resumeSource, onRestart,
                        )
                    // Wi-Fi override first: canPause also covers
                    // QUEUED, so checking it first made Download
                    // now unreachable. Pause stays on swipe/Pause all.
                    isDeferred && item.state == DeviceDownloadState.QUEUED ->
                        SimpleIconAction(
                            R.drawable.ic_action_download,
                            "Download $cleanTitle now",
                            downloadNowSource,
                            onDownloadNow,
                        )
                    item.canPause -> SimpleIconAction(
                        R.drawable.ic_player_pause, "Pause $cleanTitle", pauseSource, onPause,
                    )
                    item.canResume -> SimpleIconAction(
                        if (item.state == DeviceDownloadState.PAUSED) {
                            R.drawable.ic_player_play_filled
                        } else {
                            R.drawable.ic_action_refresh
                        },
                        "${deviceResumeActionLabel(item.state)} $cleanTitle",
                        resumeSource,
                        onResume,
                    )
                }
            }
            PressHaptics(playSource)
            PressHaptics(pauseSource)
            PressHaptics(resumeSource)
            PressHaptics(downloadNowSource)
            PressHaptics(removeSource)
            },
        )
}

/** One honest sentence per DownloadManager state. Internal so the run-9 label test can pin the pause cause. */
internal fun deviceStatusLine(item: DeviceDownload, nowMs: Long = System.currentTimeMillis()): String {
    val percent = item.percent?.let { " $it%" } ?: ""
    return when (item.state) {
        // Phase 4 (Downloads #7): a queued row says it is waiting — never
        // "Queued 0%", which reads as downloading at 0%.
        DeviceDownloadState.QUEUED -> "Waiting"
        DeviceDownloadState.DOWNLOADING ->
            // APK4643 lane C: all bytes here, proof/rename running
            // — Finishing, never a capped 99% that reads stuck.
            if (com.raddstream.app.data.downloads.isFinishingDownload(
                    item.state, item.bytesDownloaded, item.bytesTotal,
                )
            ) {
                "Finishing…"
            } else {
                "Downloading$percent"
            }
        // Screenshot pass 2 (30 Nov 2026): a paused row names its cause —
        // pass 2 caught one paused at 1% with no reason at all. A tap
        // reads as a tap; a job that died on its own says so, so the
        // viewer knows Resume is the fix, not a mystery. An old row
        // (pauseKind null) keeps the generic line — an unknown cause is
        // never invented.
        // Spacious pass (7 Dec 2026): the generic line is just "Paused" —
        // the Resume pill beside it already says what to do. The cause
        // stays only for STOPPED.
        DeviceDownloadState.PAUSED -> when (item.pauseKind) {
            // 3714: tap-time row, resolve still running — say so,
            // never "Paused" for a download nobody paused.
            DeviceDownloadPauseKind.PREPARING ->
                if (item.enqueuedAt > 0L && nowMs - item.enqueuedAt > PREPARING_SLOW_MS) {
                    "Preparing download… taking longer than usual"
                } else {
                    "Preparing download…"
                }
            DeviceDownloadPauseKind.STOPPED -> "Paused"
            else -> "Paused"
        }
        // D15: a finished row says so in words, with the jade check beside it.
        // P1-13: "saved on this device" — the old "plays here or in any
        // video player" is the same engineer-facing copy the empty state
        // dropped; the file plays offline in RaddStream.
        // P2 (Nov 2026): the full sentence wrapped to three lines in the
        // narrow text column ("Downloaded ✓ — / saved on this / device").
        // One short line now — the file's saved state is already carried
        // by the bytes line below ("1.3 GB saved") and the empty state.
        // Frame-audit D5 (29 Nov 2026): the check lives in the DoneCheck
        // icon beside this text — "Downloaded ✓" in words is a SECOND
        // checkmark. One check only: the icon draws it, the words say it.
        DeviceDownloadState.READY -> "Downloaded"
        DeviceDownloadState.FAILED -> "Stopped — tap Retry"
        // P1-13: no percent here — the saved-bytes line below already
        // carries it ("450 MB of 1.0 GB saved · 45%"), and the same
        // wording without a percent is what the notification already
        // paints (DownloadService PARTIAL).
        DeviceDownloadState.PARTIAL -> "Half saved — tap Retry to finish"
    }
}

/**
 * Phase 4 (Downloads #2): the bytes a stalled row has already saved —
 * "300 MB of 1.3 GB · 23%" — so a paused or failed row keeps its
 * progress in words as well as in the dimmed bar. Null while nothing has
 * arrived yet. Audit Q1 (1 Dec 2026): the "saved" word made the line long
 * enough to wrap in the narrow row column — the short form fits one line,
 * and the percent (the part that matters) stays visible.
 */
/** 3902: honest sidecar label from saved file names. Pure. */
internal fun sidecarLine(fileNames: List<String>): String? {
    if (fileNames.isEmpty()) return null
    val audio = fileNames.any { ".audio" in it.lowercase() }
    val subtitles = fileNames.any {
        it.lowercase().endsWith(".vtt") || it.lowercase().endsWith(".srt")
    }
    // Say it once: this read "Sound saved with this download ·
    // saved with this download in the app".
    return when {
        audio && subtitles -> "Sound and subtitles saved with this download in the app"
        audio -> "Sound saved with this download in the app"
        subtitles -> "Subtitles saved with this download in the app"
        else -> "Extra files saved separately in the app"
    }
}

/** 3902: ≈ before an approximate frozen total, plain exact total. Pure. */
internal fun totalSizeLabel(bytesTotal: Long, totalApprox: Boolean): String =
    (if (totalApprox) "≈ " else "") + formatMiB(bytesTotal)

internal fun bytesSavedLine(
    bytesDownloaded: Long,
    bytesTotal: Long,
    percent: Int?,
    totalApprox: Boolean = false,
): String? {
    if (bytesDownloaded <= 0L) return null
    val bytes = if (bytesTotal > 0) {
        "${formatMiB(bytesDownloaded)} of ${totalSizeLabel(bytesTotal, totalApprox)}"
    } else {
        formatMiB(bytesDownloaded)
    }
    return if (percent != null) "$bytes · $percent%" else bytes
}

/**
 * Smart downloader (8 Dec 2026): the row names the bytes it reused from
 * what the viewer already watched — "Reused 400 MB from what you watched".
 * Null when nothing was reused (every old row, and every download that
 * started from zero).
 */
internal fun reusedLine(reusedBytes: Long): String? =
    if (reusedBytes > 0L) "${formatMiB(reusedBytes)} already on phone" else null

/**
 * The downloading lines: real percent + real bytes on one line, real speed
 * + ETA on the next, from the same rolling rate the service reports —
 * "calculating" until the second tick, never a guessed number. Phase 4
 * (Downloads #1): mirrors [keepProgressLine] exactly — the device row was
 * the only one missing its bytes. "Starting…" while nothing has arrived and
 * the total is unknown; bytes + "size unknown" when the total is unknown
 * (9 Dec 2026, G6 — the bytes are moving, the total is what is unknown),
 * never "X / unknown size" as a fraction.
 *
 * Screenshot pass 2 (30 Nov 2026): this used to be ONE string ("2% · 66 MB
 * / 2.3 GB · 174 KB/s · 3 hr left") in one Text, and the narrow column
 * broke it mid-token — "174 KB/ s". A speed is one unbreakable token, so
 * the line is two lines now: the bytes line can wrap at its "·" joins and
 * the speed line is short enough never to wrap at all.
 */
internal fun deviceProgressBytesLine(item: DeviceDownload): String {
    if (com.raddstream.app.data.downloads.isFinishingDownload(
            item.state, item.bytesDownloaded, item.bytesTotal,
        )
    ) {
        return "Finishing… · ${formatMiB(item.bytesDownloaded)} saved"
    }
    if (item.bytesDownloaded <= 0L && item.bytesTotal <= 0L) return "Starting…"
    val percent = item.percent?.let { "$it% · " } ?: ""
    return if (item.bytesTotal > 0) {
        "$percent${formatMiB(item.bytesDownloaded)} / ${totalSizeLabel(item.bytesTotal, item.totalApprox)}"
    } else {
        // 9 Dec 2026 (unknown-size completion, G6): the bytes are moving
        // but no total was ever reported — say so in words, so the row
        // never reads as a download stuck at a share it cannot show.
        // The bar above this line is already indeterminate for this row.
        "$percent${formatMiB(item.bytesDownloaded)} · size unknown"
    }
}

/** The speed half of the downloading line, or null while starting (the bytes line already says "Starting…"). */
internal fun deviceProgressSpeedLine(item: DeviceDownload): String? {
    // 3849: Starting with no speed/ETA line read as not started.
    if (item.bytesDownloaded <= 0L && item.bytesTotal <= 0L) return "checking speed…"
    // D11: a download at 0 B/s for longer than the stall window says so —
    // "checking…" is only the first seconds, never minutes of no movement.
    return if (item.stalled) {
        "Stopped — check internet"
    } else if (item.bytesPerSec > 0) {
        DownloadSpeed.formatSpeed(item.bytesPerSec) +
            // Round 6: drop the "about " from the ETA — "12.0 MB/s · 1 min
            // left" fits the meta line in 2 lines at 1.0x, while "about 1
            // min left" wrapped to a third line with "left" orphaned.
            // formatEta itself keeps "about " (its test pins it, and the
            // notification uses it) — only the row line trims it.
            (DownloadSpeed.formatEta(item.etaSeconds)?.let { " · ${it.removePrefix("about ")}" } ?: "")
    } else {
        "checking…"
    }
}

// Robo run 9: the print label is painted only when it says something the
// title does not — and it speaks with the title, so two keeps sharing one
// rank label ("Rank #1") never speak identically. Internal for the run-9
// label test.
//
// Stitch Downloads mockup (2026-11-15): same row as a device download —
// thumb + title + "quality · size" + jade progress, icon actions on the
// right (play when finished, × to remove). A failed keep keeps its text
// "Retry" button: the mockup has no failed row, and the label test pins
// the word. The status pill is gone, same as the device row.
@Composable
internal fun KeptItemRow(
    item: KeptItem,
    queuePosition: Int? = null,
    mergedBadge: String? = null,
    mergedCompact: Boolean = false,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPause: () -> Unit = {},
    onUpgrade: () -> Unit = {},
) {
    val cleanTitle = displayDownloadTitle(cleanDownloadTitle(item.title), item.printLabel)
    val languageLabel = downloadLanguageLabel(item.title, item.printLabel,
        snapshotAudio = item.metadata?.audioLanguages.orEmpty())
    val reduceMotion = rememberReduceMotion()
    val animatedProgress by animateFloatAsState(
        targetValue = item.progress,
        animationSpec = RaddMotion.defaultSpatial(),
        label = "keepProgress",
    )
    val shownProgress = if (reduceMotion) item.progress else animatedProgress
    val playSource = remember { MutableInteractionSource() }
    val pauseSource = remember { MutableInteractionSource() }
    val retrySource = remember { MutableInteractionSource() }
    val cancelSource = remember { MutableInteractionSource() }
    val upgradeSource = remember { MutableInteractionSource() }
    DownloadLibraryRowShell(
        posterUrl = item.posterUrl,
        title = cleanTitle,
        tagLine = downloadRowTagLine(
            item.scope.episodeLabel(cleanTitle, item.printLabel, forceShow = true),
            item.printLabel,
            item.bytesTotal,
            item.band,
            languageLabel = languageLabel,
            totalApprox = item.totalApprox,
            // F4: Kept metadata rides the same one tag line; the
            // merged compact half hides it — the device half of the
            // same card already paints it, never twice.
            metaSegments = if (mergedCompact) {
                emptyList()
            } else {
                downloadMetadataSegments(cleanTitle, languageLabel, item.metadata)
            },
        ),
        showPosterAndTitle = !mergedCompact,
        cardBackground = !mergedCompact,
        body = {
                when (item.state) {
                    KeepState.DOWNLOADING, KeepState.NO_SPACE -> {
                        DownloadProgressBar(
                            progress = { shownProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        DownloadMetaLine(
                            percent = if (
                                item.state == KeepState.DOWNLOADING &&
                                item.bytesTotal > 0L &&
                                item.bytesDownloaded >= item.bytesTotal
                            ) {
                                "Finishing…"
                            } else {
                                simplePercentText(item.percent)
                            },
                            speed = if (item.state == KeepState.NO_SPACE) {
                                "No space"
                            } else {
                                simpleSpeedText(item.bytesPerSec, item.stalled)
                            },
                            eta = if (item.state == KeepState.DOWNLOADING) {
                                simpleEtaText(item.etaSeconds, item.stalled)
                            } else {
                                null
                            },
                        )
                        if (item.state == KeepState.NO_SPACE) {
                            Text(
                                "Not enough space — free room",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    KeepState.QUEUED -> {
                        BigPercentLine(
                            big = downloadWaitingLabel(queuePosition, isDeferred = false),
                            side = item.percent?.takeIf { it > 0 }?.let { simplePercentText(it) },
                        )
                    }
                    KeepState.GATED -> {
                        BigPercentLine(big = "Needs Premium")
                    }
                    KeepState.PAUSED, KeepState.FAILED -> {
                        if (item.bytesTotal > 0) {
                            DownloadProgressBar(
                                progress = { shownProgress },
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BigPercentLine(
                            big = simplePercentText(item.percent),
                            side = if (item.state == KeepState.FAILED) "Failed" else "Paused",
                        )
                        if (item.state == KeepState.FAILED) {
                            item.failureReason?.let { reason ->
                                Text(
                                    reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    KeepState.READY, KeepState.EXPIRING -> {
                        if (keepReadyOffline(item)) {
                            ReadyOfflineLine()
                        } else {
                            BigPercentLine(big = "Not on this phone")
                        }
                        if (item.state == KeepState.EXPIRING) {
                            Text(
                                "Ends in ${formatRemaining(item.remainingMillis(System.currentTimeMillis()))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    KeepState.EXPIRED -> {
                        BigPercentLine(big = "Expired")
                    }
                }
            },
            actions = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SimpleIconAction(
                    iconRes = R.drawable.ic_action_close,
                    description = "${
                        if (item.state == KeepState.FAILED || item.state == KeepState.NO_SPACE) "Cancel"
                        else keepActionLabel(item.state) ?: "Cancel"
                    } $cleanTitle",
                    source = cancelSource,
                    onClick = onCancel,
                )
                when (item.state) {
                    KeepState.READY, KeepState.EXPIRING ->
                        DownloadPlayPill("Play $cleanTitle", playSource, onPlay)
                    KeepState.DOWNLOADING, KeepState.QUEUED -> SimpleIconAction(
                        R.drawable.ic_player_pause, "Pause $cleanTitle", pauseSource, onPause,
                    )
                    KeepState.PAUSED -> SimpleIconAction(
                        R.drawable.ic_player_play_filled,
                        "${keepResumeActionLabel(item.state)} $cleanTitle", retrySource, onRetry,
                    )
                    KeepState.FAILED, KeepState.NO_SPACE -> SimpleIconAction(
                        R.drawable.ic_action_refresh,
                        "${keepResumeActionLabel(item.state)} $cleanTitle", retrySource, onRetry,
                    )
                    KeepState.GATED -> OutlinedButton(
                        onClick = onUpgrade,
                        interactionSource = upgradeSource,
                        contentPadding = PaddingValues(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Xs),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .pressScale(upgradeSource)
                            .semantics { contentDescription = "View Premium $cleanTitle" },
                    ) { Text("Premium", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    KeepState.EXPIRED -> {}
                }
            }
            PressHaptics(playSource)
            PressHaptics(pauseSource)
            PressHaptics(retrySource)
            PressHaptics(cancelSource)
            PressHaptics(upgradeSource)
            },
        )
}

/**
 * The destructive/cancellation action label for a kept item:
 * "Cancel" while in-flight or waiting, "Delete" once completed on device,
 * "Dismiss" for a VIP-gated row (Phase 4, Downloads #4 — its × dismisses
 * the row; there is no Retry to label any more).
 */
/** Device row × label: a landed file is deleted, a moving one is cancelled. */
internal fun deviceRemoveLabel(state: DeviceDownloadState): String = when (state) {
    DeviceDownloadState.READY -> "Delete"
    else -> "Cancel"
}

/** Keep row × label for the confirm dialog: Delete once landed, else Cancel. */
internal fun keepRemoveLabel(state: KeepState): String = when (state) {
    KeepState.READY, KeepState.EXPIRING, KeepState.EXPIRED -> "Delete"
    else -> "Cancel"
}

/**
 * One resume truth for every row kind: a row the viewer paused says
 * Continue; a row that stopped on its own (FAILED, PARTIAL, NO_SPACE)
 * says Retry, and Retry resumes the same copy and saved bytes. Null
 * when the state offers no resume action at all.
 */
internal fun deviceResumeActionLabel(state: DeviceDownloadState): String? = when (state) {
    DeviceDownloadState.PAUSED -> "Continue"
    DeviceDownloadState.FAILED, DeviceDownloadState.PARTIAL -> "Retry"
    DeviceDownloadState.QUEUED, DeviceDownloadState.DOWNLOADING,
    DeviceDownloadState.READY -> null
}

internal fun keepResumeActionLabel(state: KeepState): String? = when (state) {
    KeepState.PAUSED -> "Continue"
    KeepState.FAILED, KeepState.NO_SPACE -> "Retry"
    KeepState.QUEUED, KeepState.DOWNLOADING, KeepState.READY,
    KeepState.EXPIRING, KeepState.GATED, KeepState.EXPIRED -> null
}

internal fun keepActionLabel(state: KeepState): String? = when (state) {
    KeepState.READY, KeepState.EXPIRING, KeepState.EXPIRED -> "Delete"
    KeepState.DOWNLOADING, KeepState.QUEUED, KeepState.PAUSED -> "Cancel"
    KeepState.FAILED, KeepState.NO_SPACE -> "Retry"
    KeepState.GATED -> "Dismiss"
}

/** One honest sentence per state. No provenance, no invented progress. */
private fun statusLine(item: KeptItem): String {
    val percent = item.percent?.let { " $it%" } ?: ""
    return when (item.state) {
        // P1-13: no percent here — the saved-bytes line below already
        // carries it when anything has arrived, so the state stays one
        // short sentence in words.
        KeepState.QUEUED -> "Waiting"
        KeepState.DOWNLOADING -> "Downloading in app$percent"
        KeepState.PAUSED -> "Paused"
        KeepState.NO_SPACE -> "Not enough space — free room"
        KeepState.GATED -> "Premium only"
        // D15: a finished keep says so in words, with the jade check beside it.
        // P2 (Nov 2026): same three-line wrap as the device row in this
        // narrow column — one short line now; "available offline" is
        // already what the whole Downloads screen means.
        // Frame-audit D5 (29 Nov 2026): the check lives in the DoneCheck
        // icon beside this text — "Downloaded ✓" in words is a SECOND
        // checkmark. One check only: the icon draws it, the words say it.
        KeepState.READY -> "Downloaded · in app"
        KeepState.EXPIRING -> "Ends in ${formatRemaining(item.remainingMillis(System.currentTimeMillis()))}"
        KeepState.FAILED -> "Stopped — tap Retry"
        // Frame-audit D4 (29 Nov 2026): the TTL-aged keep, still on the
        // device, pending deletion — visible, not playable, Delete only.
        KeepState.EXPIRED -> "Expired"
    }
}

/**
 * The keep downloading lines: real percent + real bytes on one line, real
 * speed + ETA on the next, from the same rolling rate the device row
 * reports — "calculating" until the second tick, never a guessed number.
 * Dev-cleanup (Nov 2026): while nothing has arrived and the total is unknown there are no
 * byte counts to show — the old "0 KB / unknown size · calculating…" read as a broken
 * counter. The line is just "Starting…" until the first bytes land.
 * P1-13: speed/ETA ride only while the row is actively downloading — a
 * NO_SPACE row is stalled, not moving, so it shows percent + bytes only
 * (no "checking…" for a download that cannot move).
 * Screenshot pass 2 (30 Nov 2026): two lines, not one string — the
 * one-string form wrapped mid-unit ("174 KB/ s") in the narrow column.
 */
internal fun keepProgressBytesLine(item: KeptItem): String {
    if (item.bytesDownloaded <= 0L && item.bytesTotal <= 0L) return "Starting…"
    val percent = item.percent?.let { "$it% · " } ?: ""
    // The total is unknown: the bytes-so-far stand alone, never "X / unknown
    // size" — the lowercase "unknown size" read as a broken value (B3).
    return if (item.bytesTotal > 0) {
        "$percent${formatMiB(item.bytesDownloaded)} / ${totalSizeLabel(item.bytesTotal, item.totalApprox)}"
    } else {
        "$percent${formatMiB(item.bytesDownloaded)}"
    }
}

/**
 * The speed half of the keep downloading line, or null while starting or
 * when the row is not actively downloading (a NO_SPACE row shows percent +
 * bytes only — no "checking…" for a download that cannot move).
 * Screenshot pass 2 (30 Nov 2026): same split as the device row — one long
 * string broke mid-unit ("174 KB/ s") in the narrow column.
 */
internal fun keepProgressSpeedLine(item: KeptItem, includeSpeed: Boolean = true): String? {
    if (!includeSpeed) return null
    if (item.bytesDownloaded <= 0L && item.bytesTotal <= 0L) return null
    // D11: same stall rule as the device row — 0 B/s past the stall window
    // says so; "checking…" is only the first seconds.
    return if (item.stalled) {
        "Stopped — check internet"
    } else if (item.bytesPerSec > 0) {
        DownloadSpeed.formatSpeed(item.bytesPerSec) +
            // Round 6: same "about " trim as the device row — the ETA
            // reads "1 min left" and the meta line fits in 2 lines.
            (DownloadSpeed.formatEta(item.etaSeconds)?.let { " · ${it.removePrefix("about ")}" } ?: "")
    } else {
        "checking…"
    }
}

/** "2 h 14 m", "42 min", "less than a minute" — the countdown an EXPIRING row speaks. */
internal fun formatRemaining(remainingMillis: Long?): String {
    // Dev-cleanup (Nov 2026): an unknown countdown is "less than a minute",
    // never the bare word "soon" — "Kept — expires in soon" is a broken
    // sentence. Near-unreachable today (EXPIRING needs a non-null expiry),
    // but wrong if it ever fires.
    val millis = remainingMillis ?: return "less than a minute"
    if (millis <= 0L) return "less than a minute"
    val totalMinutes = millis / 60_000L
    if (totalMinutes < 1L) return "less than a minute"
    if (totalMinutes < 60L) return "$totalMinutes min"
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (minutes == 0L) "$hours h" else "$hours h $minutes m"
}

/**
 * The title a download row paints: the stored title with a trailing
 * "(YYYY)" stripped — the same rule Detail paints with, as far as the
 * row's data reaches. A download row carries no year, type or languages
 * (the engine task stores the title only), so only the year strips here;
 * "Scary Movie" keeps its Movie and "The English Patient" keeps its
 * English, because the rule never strips a word it cannot prove is a
 * suffix. The full year/language/type strip needs the post plumbed to
 * the row — a data-model change, not this restyle.
 */
internal fun cleanDownloadTitle(title: String): String =
    UserWords.stripTitleSuffixes(title, year = null, contentType = null, languages = emptyList())

/**
 * The row's poster slot (D10). A keep whose catalog post is already in the
 * app's cache paints its real poster; everything else paints the same
 * initials tile the poster cards use — never a fetched poster that does
 * not exist, never a fake one. A device row paints real art when its
 * enqueue site knew the poster (the Detail screen's post, or Smart
 * Downloads' fetched detail — carried on the stored row at enqueue
 * time); an older row, or one enqueued without a poster, keeps the tile.
 */
@Composable
private fun DownloadThumb(posterUrl: String?) {
    // PosterCard pattern: a null URL paints the fallback tile directly.
    // CatalogImage resolves Hilt singletons at composition (imageSizingHolder
    // via EntryPointAccessors.fromApplication), and Paparazzi's layoutlib
    // context has no Hilt application — calling it with a null URL crashes
    // the snapshot (IllegalStateException, DownloadsPaparazziLargeFontTest).
    // The tile is identical either way: CatalogImage's own null-URL path
    // renders this same ImageFallbackCard.
    // Video audit issue 32 (Nov 2026): no monogram here — the same
    // branded placeholder PosterCard paints (mark only, never a
    // two-letter box, and never the title twice — the title already sits
    // in the text column beside the thumb, and a monogram ("IO", "IC")
    // reads as content that is not there). Same fix as SearchResultRow.
    // Screens sprint (23 Dec 2026): 56dp wide, 84dp tall by poster
    // aspect, beside the one-line title. Radius tier: 12dp (Input).
    val thumbModifier = Modifier
        .width(CardGeometry.DOWNLOADS_ROW_THUMB_WIDTH_DP.dp)
        .aspectRatio(CardGeometry.POSTER_ASPECT)
        .clip(RaddTokens.Shape.Input)
    if (posterUrl.isNullOrBlank()) {
        ImageFallbackCard(
            label = null,
            modifier = thumbModifier,
        )
    } else {
        // Frame-audit H2 (29 Nov 2026): white-background logo art never
        // renders as a thumb — sampled on arrival, falls back to the dark
        // branded placeholder.
        var whiteLogoArt by remember(posterUrl) { mutableStateOf(false) }
        if (whiteLogoArt) {
            ImageFallbackCard(
                label = null,
                modifier = thumbModifier,
            )
        } else {
            CatalogImage(
                url = posterUrl,
                contentDescription = null, // decorative: title text beside the thumb
                // Speed audit S-7 (Dec 2026): a row thumb, not a rail tile.
                surface = ImageSurface.Thumb,
                // Video audit issue 32: no monogram on the error slot either —
                // a dead poster URL paints the branded placeholder, never the
                // title twice (the text column beside the thumb already
                // carries it).
                fallbackLabel = null,
                slotAspect = CardGeometry.POSTER_ASPECT,
                fitWideArt = true,
                modifier = thumbModifier,
                onBitmap = { bitmap ->
                    whiteLogoArt = bitmap?.let { isWhiteLogoArt(it) || isPlaceholderHeroArt(it) } ?: false
                },
            )
        }
    }
}

/**
 * D21: split a print label into its quality badge and the rest — "1080p ·
 * High bitrate" becomes badge "1080p" + "High bitrate"; "720p" is a badge
 * alone; "Rank #1" is not a quality at all, so it stays whole (the run-9
 * label rule still paints it once). Pure, so a unit test pins it.
 */
/**
 * Team D3: the Downloads row tag line — episode tag plus the saved
 * quality ("S1 E3 · 480p"; a movie shows the quality alone), parsed
 * from the print label by [qualityBadgeParts]. Unknown quality
 * paints nothing extra, so a 480p save and a 1080p save are finally
 * tellable apart on the Downloads screen. Pure, unit-pinned.
 */
internal fun downloadRowTagLine(
    episodeLabel: String?,
    printLabel: String?,
    sizeBytes: Long? = null,
    band: String? = null,
    languageLabel: String? = null,
    totalApprox: Boolean = false,
    metaSegments: List<String> = emptyList(),
): String? =
    // Lane3 simplify: episode · language · quality · size on one
    // small line; progress (bar + percent) sits under it. The
    // language segment is the audio name or Original, never None.
    // Team B (APK4480): the row's actual band wins/fills in when
    // the stored label names no quality (or a stale pointer), so
    // a 1080p save never reads quality-less beside its size.
    listOfNotNull(
        episodeLabel,
        languageLabel?.takeIf { it.isNotBlank() },
        qualityBadgeParts(band).first ?: qualityBadgeParts(printLabel).first,
        sizeBytes?.takeIf { it >= 1_000_000 }?.let { totalSizeLabel(it, totalApprox) },
    ).plus(metaSegments.filter { it.isNotBlank() })
        .distinct().joinToString(" · ").ifBlank { null }

/**
 * F4: metadata segments for the row's one tag line — metaLine plus
 * languageLine, real snapshot truth only, no new UI line.
 * - Year strips when the painted title already carries "(year)", so
 *   "X (2026)" never reads "2026" twice.
 * - languageLine paints only when the row's language label proved
 *   nothing ("Original"/absent): a label that already names the
 *   audio ("Hindi") must not read it twice.
 * - Null snapshot = no segments; the tag line is unchanged.
 * Pure, unit-pinned.
 */
internal fun downloadMetadataSegments(
    cleanTitle: String,
    languageLabel: String?,
    metadata: DownloadMetadataSnapshot?,
): List<String> {
    val snap = metadata ?: return emptyList()
    val yearInTitle = snap.year?.let { cleanTitle.contains("($it)") } == true
    val language = snap.languageLine()?.takeIf {
        languageLabel.isNullOrBlank() || languageLabel == "Original"
    }
    return listOfNotNull(snap.metaLine(includeYear = !yearInTitle), language)
}

/**
 * The audio a download card names (owner 25 Dec): never None,
 * never a bare Eng Sub. Best proof first: a language segment in
 * the print label ("720p · Hindi"), an audio sidecar
 * ("audio.hi"), an explicit title suffix ("(Hindi Dubbed)").
 * Snapshot copy audio (tap-time truth for this copy) next.
 * English-subtitle proof (print segment or sidecar) rides beside
 * the audio only — with no audio proof it reads
 * "Original Eng Sub"; with no proof at all, "Original". A
 * language word inside a film title ("Hindi Medium") proves
 * nothing. Pure, unit-pinned.
 */
internal fun downloadLanguageLabel(
    title: String,
    printLabel: String?,
    sidecarLabels: List<String> = emptyList(),
    fileName: String? = null,
    snapshotAudio: List<String> = emptyList(),
): String {
    var englishSubtitled = false
    fun named(raw: String?): String? {
        val text = raw?.trim()?.trim('[', ']', '(', ')')?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.equals("eng sub", ignoreCase = true) ||
            text.equals("english subtitles", ignoreCase = true) ||
            text.equals("english subtitle", ignoreCase = true)
        ) {
            englishSubtitled = true
            return null
        }
        val head = text.lowercase()
            .removeSuffix(" dubbed").removeSuffix(" dub")
            .removeSuffix(" audio").removeSuffix(" subtitles")
            .removeSuffix(" subtitle").removeSuffix(" sub").trim()
        return WireText.languageDisplayName(head)
    }
    fun finish(audio: String?): String = when {
        audio != null && englishSubtitled &&
            audio !in setOf("Hindi", "Urdu", "Punjabi", "English") ->
            "$audio Eng Sub"
        audio != null -> audio
        englishSubtitled -> "Original Eng Sub"
        else -> "Original"
    }
    // Print label segments: "1080p · Hindi", "Hindi · 720p".
    // Scan every segment so an Eng Sub segment is remembered
    // even when the audio segment comes after it.
    var printAudio: String? = null
    printLabel?.split('·', '|', ',')?.forEach { segment ->
        val found = named(segment)
        if (printAudio == null) printAudio = found
    }
    if (printAudio != null) return finish(printAudio)
    // Audio sidecars prove the saved audio track's language.
    sidecarLabels.forEach { label ->
        val lower = label.lowercase()
        if (lower.startsWith("audio")) {
            named(lower.removePrefix("audio").trim('.', '-', '_', ' '))
                ?.let { return finish(it) }
        }
    }
    // Snapshot copy audio (captured at download tap for THIS copy,
    // e.g. a vidara Hindi dub whose print label named no language):
    // proven copy truth, so it beats the "Original" fallback and
    // the row never paints Original beside "Audio: Hindi".
    snapshotAudio.forEach { raw ->
        named(raw)?.let { return finish(it) }
    }
    // Explicit title/file suffixes only: "(Hindi)", "[Tamil Dubbed]",
    // "- Hindi Dubbed", trailing "Hindi Dubbed".
    listOfNotNull(title, fileName).forEach { raw ->
        val text = raw.trim().removeSuffix(".mp4").removeSuffix(".mkv").trim()
        Regex("""[\[(]([^\])]+)[\])]\s*$""").find(text)?.groupValues?.get(1)
            ?.let { named(it) }?.let { return finish(it) }
        Regex("""(?i)[-–—]\s*([A-Za-z]+(?:\s+(?:dubbed|dub|audio|subtitles?|sub))?)\s*$""")
            .find(text)?.groupValues?.get(1)?.let { named(it) }?.let { return finish(it) }
        Regex("""(?i)\b([A-Za-z]+)\s+(?:dubbed|dub)\s*$""")
            .find(text)?.groupValues?.get(1)?.let { named(it) }?.let { return finish(it) }
    }
    // Subtitle sidecars: English proof only, beside the audio.
    sidecarLabels.forEach { label ->
        val lower = label.lowercase()
        val isSubtitle = lower.contains("subtitle") || lower.startsWith("subtitles") ||
            lower.startsWith("subs")
        if (isSubtitle && (lower.contains("english") ||
                lower.substringAfterLast('.', "") in setOf("en", "eng"))
        ) {
            englishSubtitled = true
        }
    }
    return finish(null)
}

internal fun qualityBadgeParts(printLabel: String?): Pair<String?, String?> {
    if (printLabel.isNullOrBlank()) return null to null
    // Paint path: an old saved label paints in today's simple words
    // even if it reached the row without the read-path pass, and the
    // bare unknown-quality fallback paints nothing at all.
    val label = normalizeSavedQualityLabel(printLabel)
    if (isUnknownQualityLabel(label)) return null to null
    val firstToken = label.split('·', ' ').firstOrNull()?.trim().orEmpty()
    val isQuality = firstToken.matches(Regex("""(?i)^\d{3,4}p$|^4k$|^8k$"""))
    if (!isQuality) return null to label
    val rest = label.removePrefix(firstToken).trim().trimStart('·').trim()
    // Category paint: a stored exact tier (540p) reads as its
    // user category (480p), same word Detail/Play showed.
    val badge = if (firstToken.lowercase() in setOf("4k", "8k")) {
        firstToken
    } else {
        com.raddstream.app.data.QualityCategory.labelOf(firstToken)
            ?: firstToken
    }
    return badge to rest.ifBlank { null }
}

/**
 * Round 5 (Downloads): the meta-line remainder at large font scale.
 * "High bitrate" fits the remainder column at 1.0x (11sp) but at 1.3x
 * the font is 1.3x larger while the badge + size take more room too, so
 * it cut to "Hig…" (Paparazzi downloadsDownloadingDeviceRowLargeFont).
 * The painted line drops the word " bitrate" above 1.0x — the badge
 * already carries the resolution ("1080p") and the tier ("High") is what
 * the remainder adds; the spoken sentence (the row's contentDescription,
 * built from the full label) still says "High bitrate", so TalkBack loses
 * nothing. A remainder that does not end in " bitrate" paints unchanged
 * — the ellipsis is the fallback, as before. Pure string work, like
 * qualityBadgeParts.
 * (Not a 2-line fix: the Library title 2-line attempt was proven not to
 * work and reverted — the meta line stays one line.)
 */
internal fun metaRestForFontScale(rest: String, fontScale: Float): String =
    if (fontScale > 1.0f) rest.removeSuffix(" bitrate").removeSuffix(" quality") else rest

/**
 * Screenshot pass 2 (30 Nov 2026): a bare tier word + " quality" is the
 * whole remainder ("Standard quality") and it ellipsizes to "Standard qu…"
 * in the narrow column — the word "quality" adds nothing the row does not
 * already say (the badge and the size carry the quality story). A
 * single-word tier drops the suffix at every font scale; anything longer
 * paints unchanged. Pure string work, like qualityBadgeParts. The spoken
 * line keeps the full label via the row's contentDescription.
 */
internal fun shortenQualityRest(rest: String): String {
    if (!rest.endsWith(" quality")) return rest
    val tier = rest.removeSuffix(" quality").trim()
    return if (tier.isNotBlank() && ' ' !in tier) tier else rest
}

/**
 * Spacious pass (7 Dec 2026): the attempt + saved-bytes fold — one line
 * ("Attempt 2 · 300 MB of 1.3 GB · 23%") on a paused/failed row, instead
 * of an attempt line stacked over a saved line. Either half may be
 * absent; null when there is nothing to say at all. The [deviceAttemptLine]
 * / [keepAttemptLine] wordings stay the single source of truth.
 */
internal fun attemptAndSavedLine(attempt: String?, saved: String?): String? = when {
    attempt != null && saved != null -> "$attempt · $saved"
    attempt != null -> attempt
    saved != null -> saved
    else -> null
}

/**
 * The one Downloads progress bar: the percent line is one clear
 * thick 8dp line, round cap, NO M3 stop dot and
 * NO active/track gap — every row + storage reads the same.
 */
@Composable
internal fun DownloadProgressBar(
    progress: (() -> Float)?,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    if (progress != null) {
        LinearProgressIndicator(
            progress = progress,
            modifier = modifier.height(RaddTokens.ProgressBar.Download),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    } else {
        LinearProgressIndicator(
            modifier = modifier.height(RaddTokens.ProgressBar.Download),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
        )
    }
}

/**
 * Spacious pass (7 Dec 2026): the determinate/indeterminate progress bar
 * with the pause action docked at its right end — a 40dp glyph in a 48dp
 * target, vertically centred on the thick download bar. Used by the downloading
 * branches of both row kinds; stalled rows keep the bar alone.
 */
@Composable
private fun ProgressBarWithPause(
    progress: (() -> Float)?,
    onPause: () -> Unit,
    pauseSource: MutableInteractionSource,
    pauseDescription: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
    ) {
        DownloadProgressBar(progress = progress, modifier = Modifier.weight(1f))
        IconButton(
            onClick = onPause,
            interactionSource = pauseSource,
            modifier = Modifier
                .size(RaddTokens.Touch.MinTarget)
                .pressScale(pauseSource)
                .semantics { contentDescription = pauseDescription },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_player_pause),
                contentDescription = "Pause download",
                modifier = Modifier.size(40.dp), // token-exempt: deliberate 40dp pause glyph in 48dp target
            )
        }
    }
}

/** D12: a failed keep names its attempt — "Attempt 2 of 6" (the engine caps retries at 6). Null when the count was never recorded. The display is capped at the max too: rows written before the loop fix can still carry 7+, and the screen never prints above 6. */
internal fun keepAttemptLine(attempt: Int): String? =
    if (attempt > 0) "Try ${attempt.coerceAtMost(RetryPolicy.MAX_ATTEMPTS)} of ${RetryPolicy.MAX_ATTEMPTS}" else null

/** D12: a failed device file names its attempt — "Attempt 2". No cap exists on this side, so none is printed. Null when the count was never recorded. */
internal fun deviceAttemptLine(attempts: Int): String? =
    if (attempts > 0) "Try $attempts" else null

/**
 * D15: the finished row's jade check — it draws in with the S7 spatial
 * spring the moment the row lands finished, so the completion feels
 * finished, not just stopped. Reduced motion: no pop, the check is simply
 * there.
 */
/** Ready status, one shared line for device + keep rows: smaller
 *  than titleMedium so it stops wrapping into a tall two-line block
 *  beside the Play pill (golden flaw); wraps honestly at large font. */
@Composable
private fun ReadyOfflineLine() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
    ) {
        DoneCheck()
        Text(
            "Ready offline",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DoneCheck(modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    val scale = remember { Animatable(if (reduceMotion) 1f else 0.6f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) scale.animateTo(1f, animationSpec = RaddMotion.fastSpatial())
    }
    Icon(
        painter = painterResource(R.drawable.ic_action_check),
        contentDescription = null, // decorative: "Ready offline" text beside it
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .size(RaddTokens.Icon.Standard)
            .graphicsLayer(scaleX = scale.value, scaleY = scale.value),
    )
}

/** 3834: which copy a merged row half is — "Saved file" / "In app". */
@Composable
private fun SourceBadge(label: String) {
    Box(
        modifier = Modifier
            .clip(RaddTokens.Shape.Pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = RaddTokens.Space.Xs, vertical = RaddTokens.Space.Micro),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

/** D21: quality as a badge, never truncating text — a tonal chip, with the size beside it in the meta line.
 * P2-chip2027: a badge, not a filter chip — it keeps the pill
 * ([RaddTokens.Shape.Pill]) deliberately. The 8dp [RaddTokens.Shape.Chip]
 * token is the filter-chip shape; a badge that followed it by accident
 * would read as a filter. */
@Composable
private fun QualityBadge(quality: String) {
    // Audit Q3 (1 Dec 2026): the same neutral treatment as the Detail
    // Download button — the tonal secondaryContainer is coral, which reads
    // as an error on a quality label. Neutral dark pill, jade text.
    Box(
        modifier = Modifier
            .clip(RaddTokens.Shape.Pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(
                horizontal = RaddTokens.Space.Xs,
                vertical = RaddTokens.Space.Micro,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = quality,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

/**
 * One meta line: the quality badge when the label carries one, then the
 * rest of the label + the file size — short, word-safe, never truncated
 * mid-word ("1080p…" died with the badge). The line keeps its own node
 * (and its spoken "title — label" line) so the run-9 label tests still
 * read it exactly.
 */
@Composable
private fun DownloadMetaLine(
    printLabel: String?,
    printLabelDescription: String,
    sizeText: String?,
    episodeLabel: String? = null,
    // 3864: host this copy comes from, when known — per-host verdict.
    hostName: String? = null,
    // Lane3 owner order: a downloaded row carries no quality label —
    // title, episode and size only (Netflix pattern). Downloading
    // rows keep it so the copy being fetched is verifiable.
    showQuality: Boolean = true,
) {
    val (badge, rest) = if (showQuality) qualityBadgeParts(printLabel) else null to null
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription =
                    if (showQuality) printLabelDescription else (episodeLabel ?: "Downloaded")
            },
    ) {
        episodeLabel?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        badge?.let { QualityBadge(it) }
        // The remainder flexes (weight) so the size is never the part the
        // ellipsis eats: joining them into one string truncated the size
        // to "·…" on rows with action buttons (Paparazzi, 07cae2c3). The
        // size is a separate node that always paints in full — it is the
        // only place the total shows on a gated or ready row.
        if (rest != null) {
            Text(
                // Round 5: metaRestForFontScale shortens the remainder
                // above 1.0x ("High bitrate" → "High") — at 1.3x it cut
                // to "Hig…" even at 11sp; the spoken line keeps the full
                // label via the row's contentDescription. shortenQualityRest
                // drops a bare " quality" at every scale ("Standard
                // quality" → "Standard") — screenshot pass 2 (30 Nov 2026)
                // caught it ellipsizing to "Standard qu…".
                metaRestForFontScale(shortenQualityRest(rest), LocalDensity.current.fontScale),
                // labelSmall (11sp) — the remainder is descriptive text, and
                // at bodySmall it needed ~80px against ~71px available, so
                // it cut to "High bit…". 11sp is the meta line's original
                // size; the badge and the size stay at bodySmall.
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        hostName?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        sizeText?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * D19: what a swipe does on one row. Start-to-end (swipe right) is the
 * pause/resume toggle; end-to-start (swipe left) is the destructive
 * action — cancel, delete or dismiss, the same action the row's × runs.
 * Either side may be null (a queued row has nothing to pause), and a null
 * side disables that swipe direction. The swipe is a gesture shortcut,
 * never gesture-only: every action stays on a button too.
 */
private data class SwipeActions(
    val startToEnd: (() -> Unit)?,
    val startIconRes: Int?,
    val endToStart: (() -> Unit)?,
    val endIconRes: Int?,
)

private fun downloadSwipeActions(
    row: DownloadRow,
    viewModel: DownloadsViewModel,
    requestRemoval: (String, String, () -> Unit) -> Unit,
): SwipeActions =
    when (row) {
        is DownloadRow.Device -> {
            val item = row.download
            SwipeActions(
                // 3714: a preparing row has nothing to resume yet.
                startToEnd = when {
                    item.pauseKind == DeviceDownloadPauseKind.PREPARING -> null
                    item.state == DeviceDownloadState.DOWNLOADING ||
                        item.state == DeviceDownloadState.QUEUED -> { { viewModel.pauseDownload(item) } }
                    item.state == DeviceDownloadState.PAUSED ||
                        item.state == DeviceDownloadState.FAILED ||
                        item.state == DeviceDownloadState.PARTIAL -> { { viewModel.resumeDownload(item) } }
                    else -> null
                },
                startIconRes = when {
                    item.pauseKind == DeviceDownloadPauseKind.PREPARING -> null
                    item.state == DeviceDownloadState.DOWNLOADING ||
                        item.state == DeviceDownloadState.QUEUED -> R.drawable.ic_player_pause
                    item.state == DeviceDownloadState.PAUSED -> R.drawable.ic_player_play_filled
                    item.state == DeviceDownloadState.FAILED ||
                        item.state == DeviceDownloadState.PARTIAL -> R.drawable.ic_action_refresh
                    else -> null
                },
                endToStart = { requestRemoval(item.title, deviceRemoveLabel(item.state)) { viewModel.removeDownload(item) } },
                endIconRes = R.drawable.ic_action_close,
            )
        }
        is DownloadRow.Both -> {
            // Swipe pauses/resumes the file side; destructive swipe
            // is disabled — removal is per-card, never both silently.
            val item = row.download
            SwipeActions(
                startToEnd = when {
                    item.pauseKind == DeviceDownloadPauseKind.PREPARING -> null
                    item.state == DeviceDownloadState.DOWNLOADING ||
                        item.state == DeviceDownloadState.QUEUED -> { { viewModel.pauseDownload(item) } }
                    item.state == DeviceDownloadState.PAUSED ||
                        item.state == DeviceDownloadState.FAILED ||
                        item.state == DeviceDownloadState.PARTIAL -> { { viewModel.resumeDownload(item) } }
                    else -> null
                },
                startIconRes = when {
                    item.pauseKind == DeviceDownloadPauseKind.PREPARING -> null
                    item.state == DeviceDownloadState.DOWNLOADING ||
                        item.state == DeviceDownloadState.QUEUED -> R.drawable.ic_player_pause
                    item.state == DeviceDownloadState.PAUSED -> R.drawable.ic_player_play_filled
                    item.state == DeviceDownloadState.FAILED ||
                        item.state == DeviceDownloadState.PARTIAL -> R.drawable.ic_action_refresh
                    else -> null
                },
                endToStart = null,
                endIconRes = null,
            )
        }
        is DownloadRow.Keep -> {
            val item = row.item
            SwipeActions(
                startToEnd = when (item.state) {
                    KeepState.DOWNLOADING, KeepState.QUEUED -> { { viewModel.pause(item) } }
                    KeepState.PAUSED, KeepState.FAILED, KeepState.NO_SPACE ->
                        { { viewModel.retry(item) } }
                    else -> null
                },
                startIconRes = when (item.state) {
                    KeepState.DOWNLOADING, KeepState.QUEUED -> R.drawable.ic_player_pause
                    KeepState.PAUSED -> R.drawable.ic_player_play_filled
                    KeepState.FAILED, KeepState.NO_SPACE -> R.drawable.ic_action_refresh
                    else -> null
                },
                endToStart = { requestRemoval(item.title, keepRemoveLabel(item.state)) { viewModel.cancel(item) } },
                endIconRes = R.drawable.ic_action_close,
            )
        }
    }

/**
 * D19: the swipe box around one download row. The swipe runs the action
 * and the row snaps back — it never dismisses the row itself, so a swipe
 * can never silently delete a download. The background names the action
 * while the finger is down: jade pause/play one way, danger × the other.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableDownloadRow(
    swipeActions: SwipeActions,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> swipeActions.startToEnd?.invoke()
                SwipeToDismissBoxValue.EndToStart -> swipeActions.endToStart?.invoke()
                SwipeToDismissBoxValue.Settled -> Unit
            }
            // The swipe is a shortcut, not a removal: always snap back.
            false
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            if (direction != SwipeToDismissBoxValue.Settled) {
                val toEnd = direction == SwipeToDismissBoxValue.StartToEnd
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RaddTokens.Shape.Card)
                        .background(
                            if (toEnd) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .padding(horizontal = RaddTokens.Space.Lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (toEnd) Arrangement.Start else Arrangement.End,
                ) {
                    val iconRes = if (toEnd) swipeActions.startIconRes else swipeActions.endIconRes
                    iconRes?.let {
                        Icon(
                            painter = painterResource(it),
                            contentDescription = null,
                            tint = if (toEnd) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(RaddTokens.Icon.Lg) // 20dp family glyph,
                        )
                    }
                }
            }
        },
        enableDismissFromStartToEnd = swipeActions.startToEnd != null,
        enableDismissFromEndToStart = swipeActions.endToStart != null,
    ) { content() }
}

/** Storage sizes read exactly like download sizes (3856 one format). */
private fun formatGib(bytes: Long): String = formatMiB(bytes)

/**
 * The one count + size on Downloads: "3 downloads · 2.1 GB".
 * Both = one copy, counted once. The size is bytes actually on
 * this phone (downloaded so far), never the promised final total
 * of a download still running — the StorageCard's phone-space
 * line must not disagree with it. Pure.
 */
internal fun downloadsSummaryLabel(rows: List<DownloadRow>): String? {
    if (rows.isEmpty()) return null
    val saved = downloadsSavedBytes(rows)
    val items = if (rows.size == 1) "1 item" else "${rows.size} items"
    return if (saved > 0L) "$items \u2022 ${formatMiB(saved)}" else items
}
// One size formatter for every surface (QualityOption.formatBytes):
// a second copy here is how the same bytes read two sizes.
internal fun formatMiB(bytes: Long): String =
    com.raddstream.app.player.QualityOption.formatBytes(bytes)

/** b3729: a removal waiting on the viewer's confirm. */
internal data class PendingDownloadRemoval(
    val title: String,
    val actionLabel: String,
    val onConfirm: () -> Unit,
)

/** Confirm-dialog title from the row's own action word. Pure. */
internal fun downloadRemoveConfirmTitle(actionLabel: String): String =
    if (actionLabel.equals("Delete", ignoreCase = true)) "Delete download?" else "Cancel download?"

/** Confirm-dialog body: names the title and the consequence. Pure. */
internal fun downloadRemoveConfirmBody(actionLabel: String, title: String): String {
    val name = title.trim().ifBlank { "This download" }
    return if (actionLabel.equals("Delete", ignoreCase = true)) {
        "$name will be removed from this phone."
    } else {
        "$name will stop and be removed from Downloads."
    }
}

/**
 * Queued download label (28 Dec 2026): never bare "Waiting" —
 * the row says why: Wi-Fi deferred, next in line, or its queue
 * number. Unknown position still names the slot wait. Pure.
 */
internal fun downloadWaitingLabel(queuePosition: Int?, isDeferred: Boolean): String = when {
    // Reason AND queue position together (5059): Wi-Fi deferral
    // must not hide where the title stands in line.
    isDeferred && queuePosition == 1 -> "Waiting for Wi-Fi · next"
    isDeferred && queuePosition != null && queuePosition > 1 ->
        "Waiting for Wi-Fi · number $queuePosition"
    isDeferred -> "Waiting for Wi-Fi"
    queuePosition == 1 -> "Waiting · next"
    queuePosition != null && queuePosition > 1 -> "Waiting · number $queuePosition"
    else -> "Waiting · slot busy"
}
