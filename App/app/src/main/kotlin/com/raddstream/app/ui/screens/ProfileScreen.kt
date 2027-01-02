package com.raddstream.app.ui.screens

import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.viewmodel.HomeFilter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.viewmodel.AccountOverviewUiState
import com.raddstream.app.viewmodel.AccountViewModel
import com.raddstream.app.ui.components.ErrorState
import com.raddstream.app.ui.components.ProfileSkeleton
import com.raddstream.app.ui.theme.PressHaptics
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp

/**
 * APK4761 Profile large font: above 1.3x the narrow quick-tile
 * label ("Downloads" in a ~104dp tile) ellipsised/clipped at
 * font 2.0. Nominal size backs off only above 1.3x (1.0/1.3
 * goldens unchanged) so the painted size stays readable and the
 * word fits its tile; spoken label unchanged. Pure.
 */
internal fun profileTileLabelSp(fontScale: Float): Float {
    val scale = fontScale.coerceIn(1f, 2f)
    return 13f / (1f + maxOf(0f, scale - 1.3f) * 0.9f)
}

/** APK4761: text lines grow one extra line above 1.3x instead of
 *  ellipsising — the hub scrolls, cards/rows grow, nothing clips. */
internal fun profileLargeFontMaxLines(fontScale: Float, base: Int = 2): Int =
    if (fontScale > 1.3f) base + 1 else base

/**
 * The profile: what this account is, on the catalog's own record. Session
 * 123: the app had no profile screen — the account existed only as an account
 * code in Settings and a trial countdown. This screen shows the membership
 * and the dates the catalog recorded, and nothing the catalog did not say:
 * no name, no phone, no invented identity. (The streak and coin balance
 * lived here until coins and daily check-in were removed 2026-11-17.)
 * Signing out drops the code on this device and tells the catalog to revoke
 * it, so the account cannot be reopened from a copy of the code.
 *
 * P0-1 (audit B-1/C-1): Profile is the hub tab ("You") — avatar + account,
 * VIP, Downloads, My List, Watch history, Settings, Help, Kids Lock,
 * Browse Titles. Settings is a
 * push destination from here, not a tab. The old account screen is the
 * hub's account section (same membership line, same dates, same sign-out),
 * with the hub rows below it — the Dashboard stays a push destination
 * behind "Open dashboard".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBackClick: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenVipUpgrade: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenMyList: () -> Unit = {},
    onOpenWatchHistory: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenKidsLock: () -> Unit = {},
    onOpenBrowseTitles: () -> Unit = {},
    onOpenScriptRunner: () -> Unit = {},
    showScriptRunner: Boolean = false,
    /**
     * True when this screen is showing as a bottom tab: a tab root has no
     * back arrow. Pushed from Settings or Dashboard it keeps the arrow.
     */
    isTab: Boolean = false,
    /**
     * Kids mode: the Downloads and VIP rows leave the hub — a kid's
     * downloads are unfiltered, and Premium is commerce.
     */
    kidsMode: Boolean = false,
    onHeaderSearch: () -> Unit = {},
    onHeaderTab: (HomeFilter) -> Unit = {},
    onHeaderLive: () -> Unit = {},
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    ProfileContent(
        state = state,
        onBackClick = { DiagnosticsBus.recordScreenAction("profile", "back-tap"); onBackClick() },
        onOpenDashboard = { DiagnosticsBus.recordScreenAction("profile", "dashboard-tap"); onOpenDashboard() },
        onOpenVipUpgrade = { DiagnosticsBus.recordScreenAction("profile", "vip-tap"); onOpenVipUpgrade() },
        onOpenDownloads = { DiagnosticsBus.recordScreenAction("profile", "downloads-tap"); onOpenDownloads() },
        onOpenMyList = { DiagnosticsBus.recordScreenAction("profile", "my-list-tap"); onOpenMyList() },
        onOpenWatchHistory = { DiagnosticsBus.recordScreenAction("profile", "history-tap"); onOpenWatchHistory() },
        onOpenSettings = { DiagnosticsBus.recordScreenAction("profile", "settings-tap"); onOpenSettings() },
        onOpenHelp = { DiagnosticsBus.recordScreenAction("profile", "help-tap"); onOpenHelp() },
        onOpenKidsLock = { DiagnosticsBus.recordScreenAction("profile", "kids-lock-tap"); onOpenKidsLock() },
        onOpenBrowseTitles = { DiagnosticsBus.recordScreenAction("profile", "browse-tap"); onOpenBrowseTitles() },
        onOpenScriptRunner = { DiagnosticsBus.recordScreenAction("profile", "script-runner-tap"); onOpenScriptRunner() },
        showScriptRunner = showScriptRunner,
        isTab = isTab,
        kidsMode = kidsMode,
        onSignOut = { DiagnosticsBus.recordScreenAction("profile", "sign-out"); viewModel.signOut() },
        onRetryLoad = { DiagnosticsBus.recordScreenAction("profile", "retry-load"); viewModel.refresh() },
        onHeaderSearch = onHeaderSearch,
        onHeaderTab = onHeaderTab,
        onHeaderLive = onHeaderLive,
    )
}

/**
 * The profile's body, split from the screen so tests can render it with a
 * fake state (the Home pattern: HomeScreen + HomeContent). Gate OFF means
 * every viewer is premium, so the membership line says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileContent(
    state: AccountOverviewUiState,
    onBackClick: () -> Unit,
    onOpenDashboard: () -> Unit,
    onSignOut: () -> Unit,
    onOpenVipUpgrade: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenMyList: () -> Unit = {},
    onOpenWatchHistory: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenKidsLock: () -> Unit = {},
    onOpenBrowseTitles: () -> Unit = {},
    onOpenScriptRunner: () -> Unit = {},
    showScriptRunner: Boolean = false,
    isTab: Boolean = false,
    kidsMode: Boolean = false,
    /**
     * Retry for a failed profile load — the ViewModel's [AccountViewModel.refresh],
     * which re-reads the entitlement + account info and clears the error on success.
     * Wired by [ProfileScreen]; tests pass their own flag.
     */
    onRetryLoad: () -> Unit = {},
    onHeaderSearch: () -> Unit = {},
    onHeaderTab: (HomeFilter) -> Unit = {},
    onHeaderLive: () -> Unit = {},
) {
    // ST-2 (Dec 2026): sign-out asks first here too — the code was
    // shown once and is unrecoverable, so an accidental tap must not
    // strand the account. Same shape as Settings' confirm.
    // Leaving Profile never leaves a keyboard/focus behind (inherited
    // from Search/Settings fields).
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // 3849: hide on ENTRY too — Search tab state is saved, its dispose
    // may not fire, and the IME lingered over Profile.
    LaunchedEffect(Unit) {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }
    DisposableEffect(Unit) {
        onDispose {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }
    var showSignOutConfirm by rememberSaveable { mutableStateOf(false) }
    val profileFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    // Lane5: a refresh that lands signed-out (or Kids turning on) while
    // the confirm is open must not strand a sign-out dialog over a
    // guest/kids profile — the bottom bar already hides in both states.
    LaunchedEffect(state.signedIn, kidsMode) {
        if (!state.signedIn || kidsMode) showSignOutConfirm = false
    }
    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out?") },
            text = {
                Text(
                    "Saved list & files stay here. " +
                        "Save your account code first — " +
                        "it was shown only once; without it you can't sign back in.",
                )
            },
            confirmButton = {
                Button(
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    },
                ) {
                    Text("Yes, sign out", maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSignOutConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Stay signed in", maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (state.signedIn && !kidsMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .then(if (isTab) Modifier else Modifier.navigationBarsPadding())
                        .padding(
                            start = maxOf(
                                RaddTokens.Space.Gutter,
                                ResponsiveLayout.readableSidePaddingDp(
                                    LocalConfiguration.current.screenWidthDp,
                                ).dp,
                            ),
                            end = maxOf(
                                RaddTokens.Space.Gutter,
                                ResponsiveLayout.readableSidePaddingDp(
                                    LocalConfiguration.current.screenWidthDp,
                                ).dp,
                            ),
                            top = RaddTokens.Space.Sm,
                            bottom = RaddTokens.Space.Lg,
                        ),
                ) {
                    OutlinedButton(
                        shape = RaddTokens.Shape.Pill,
                        onClick = { showSignOutConfirm = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Sign out", maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = RaddTokens.Space.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isTab) {
                        IconButton(onClick = onBackClick, modifier = Modifier.size(48.dp)) {
                            Icon(
                                painterResource(R.drawable.ic_action_arrow_left),
                                contentDescription = "Back",
                                modifier = Modifier.size(RaddTokens.Icon.Lg),
                            )
                        }
                    }
                    Text(
                        "Your profile",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (isTab) RaddTokens.Space.Md else 0.dp),
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)),
                )
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = maxOf(
                        RaddTokens.Space.Gutter,
                        ResponsiveLayout.readableSidePaddingDp(
                            LocalConfiguration.current.screenWidthDp,
                        ).dp,
                    ),
                    end = maxOf(
                        RaddTokens.Space.Gutter,
                        ResponsiveLayout.readableSidePaddingDp(
                            LocalConfiguration.current.screenWidthDp,
                        ).dp,
                    ),
                    top = RaddTokens.Space.Md,
                    bottom = RaddTokens.Space.BottomClearance,
                ),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            when {
                state.isLoading && !state.signedIn -> {
                    ProfileSkeleton(modifier = Modifier.fillMaxWidth())
                }
                state.loadError != null && !state.signedIn -> {
                    ErrorState(
                        title = "Couldn't load profile",
                        message = state.loadError ?: "Couldn't load profile.",
                        onRetry = onRetryLoad,
                        secondaryLabel = "Open Settings",
                        onSecondary = onOpenSettings,
                        secondaryHint = "Can't connect. Check your internet.",
                        fillScreen = false,
                    )
                }
                !state.signedIn -> {
                    ProfileIdentityHeroCard(
                        title = "Guest account",
                        badgeLabel = if (!state.paywallVisible) "OPEN ACCESS" else "GUEST",
                        subtitle = if (!state.paywallVisible) "All qualities & downloads ready. Sync from Settings." else "Free plan. Premium unlocks everything. Sync from Settings.",
                        actionLabel = "Sign in",
                        onAction = onOpenSettings,
                        fontScale = profileFontScale,
                    )
                }
                else -> {
                    val accountTitle = when {
                        state.accountLabel.isNotBlank() -> state.accountLabel
                        !state.paywallVisible -> "Free for everyone"
                        state.isVip -> "Premium"
                        else -> "Free account"
                    }
                    val accountBadge = when {
                        !state.paywallVisible -> "ALL INCLUDED"
                        state.isVip -> "PREMIUM"
                        else -> "SYNCED"
                    }
                    val detailLines = profileAccountDetailLines(
                        createdAt = state.createdAt,
                        vipUntil = state.vipUntil,
                        isVip = state.isVip,
                    )
                    val subtitleText = if (detailLines.isNotEmpty()) {
                        detailLines.joinToString(" · ")
                    } else {
                        "Your list & preferences sync to this account."
                    }
                    ProfileIdentityHeroCard(
                        title = accountTitle,
                        badgeLabel = accountBadge,
                        subtitle = subtitleText,
                        actionLabel = null,
                        onAction = null,
                        fontScale = profileFontScale,
                    )
                }
            }

            if (!kidsMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                ) {
                    ProfileQuickTile("Downloads", R.drawable.ic_action_download, null, onOpenDownloads, Modifier.weight(1f))
                    ProfileQuickTile(
                        "My List", R.drawable.ic_tab_my_list,
                        if (state.isLoading) null else state.myList.size,
                        onOpenMyList, Modifier.weight(1f),
                    )
                    ProfileQuickTile("History", R.drawable.ic_action_history, null, onOpenWatchHistory, Modifier.weight(1f))
                }
            }

            if (!kidsMode) {
                val adDesign = com.raddstream.app.ui.theme
                    .LocalAppDesign.current
                val adViewer = com.raddstream.app.ui.theme
                    .LocalAdViewer.current
                if (adDesign.adPlacementVisible(
                        com.raddstream.app.ui.components.AdPlacements
                            .PROFILE, adViewer)
                ) {
                    com.raddstream.app.ui.components.PanelAdCard(
                        com.raddstream.app.ui.components.AdPlacements
                            .PROFILE, adViewer)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs)) {
                ProfileSectionEyebrow("LIBRARY & PREFERENCES")
                ProfileGroupedCard {
                    var hasRow = false
                    if (!kidsMode) {
                        ProfileHubRow(
                            label = "Dashboard",
                            subtitle = "Continue watching & stats",
                            iconRes = R.drawable.ic_action_dashboard,
                            onClick = onOpenDashboard,
                            showDivider = false,
                        )
                        hasRow = true
                    }
                    if (state.paywallVisible && !state.isVip && !kidsMode) {
                        ProfileHubRow(
                            label = "Premium",
                            iconRes = R.drawable.ic_action_award,
                            onClick = onOpenVipUpgrade,
                            status = "UPGRADE",
                            showDivider = hasRow,
                        )
                        hasRow = true
                    }
                    ProfileHubRow(
                        label = "Settings",
                        iconRes = R.drawable.ic_tab_settings,
                        onClick = onOpenSettings,
                        subtitle = state.settingsSummary,
                        showDivider = hasRow,
                    )
                    hasRow = true
                    if (showScriptRunner && !kidsMode) {
                        ProfileHubRow(
                            label = "Script runner",
                            iconRes = R.drawable.ic_action_info,
                            onClick = onOpenScriptRunner,
                            subtitle = "Run safe check commands",
                            showDivider = true,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs)) {
                ProfileSectionEyebrow("SAFETY & SUPPORT")
                ProfileGroupedCard {
                    ProfileHubRow(
                        label = "Kids Lock",
                        subtitle = if (kidsMode) "Family titles active" else "PIN-protect Settings & mature titles",
                        iconRes = R.drawable.ic_action_lock,
                        onClick = onOpenKidsLock,
                        status = if (kidsMode) "ON" else "OFF",
                        statusHighlighted = kidsMode,
                        showDivider = false,
                    )
                    ProfileHubRow(
                        label = "Help",
                        subtitle = "Playback, downloads & FAQs",
                        iconRes = R.drawable.ic_action_info,
                        onClick = onOpenHelp,
                        showDivider = true,
                    )
                }
            }

            Text(
                aboutVersionLine(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = profileLargeFontMaxLines(profileFontScale),
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = RaddTokens.Space.Xs, bottom = RaddTokens.Space.Sm),
            )

            if (state.signedIn) {
                state.loadError?.let { error ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onRetryLoad,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Retry") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentityHeroCard(
    title: String,
    badgeLabel: String,
    subtitle: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    fontScale: Float,
) {
    val primary = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.surfaceContainer
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.14f),
                        base,
                        base,
                    ),
                ),
            )
            .border(
                RaddTokens.Border.Hairline,
                primary.copy(alpha = 0.28f),
                RaddTokens.Shape.Card,
            )
            .padding(horizontal = RaddTokens.Space.Md, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.14f))
                    .border(1.5.dp, primary.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_user),
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = profileLargeFontMaxLines(fontScale),
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RaddTokens.Shape.Pill)
                            .background(primary.copy(alpha = 0.16f))
                            .border(RaddTokens.Border.Hairline, primary.copy(alpha = 0.35f), RaddTokens.Shape.Pill)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = brandSp(10),
                                letterSpacing = brandSp(0.5),
                            ),
                            fontWeight = FontWeight.Bold,
                            color = primary,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = profileLargeFontMaxLines(fontScale),
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            if (actionLabel != null && onAction != null) {
                val actionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RaddTokens.Shape.Pill)
                        .clickable(
                            interactionSource = actionSource,
                            role = Role.Button,
                            onClick = onAction,
                        )
                        .pressScale(actionSource),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RaddTokens.Shape.Pill)
                            .background(primary)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                        )
                    }
                }
                PressHaptics(actionSource)
            }
        }
    }
}

@Composable
private fun ProfileSectionEyebrow(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = brandSp(11),
            letterSpacing = brandSp(0.9),
        ),
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
    )
}

@Composable
private fun ProfileGroupedCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                RaddTokens.Border.Hairline,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f),
                RaddTokens.Shape.Card,
            )
            .padding(vertical = RaddTokens.Space.Xs),
        content = content,
    )
}

@Composable
private fun ProfileQuickTile(
    label: String,
    iconRes: Int,
    count: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.26f), RaddTokens.Shape.Card)
            .clickable(interactionSource = source, role = Role.Button, onClick = onClick)
            .pressScale(source)
            .semantics { contentDescription = label }
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .padding(horizontal = RaddTokens.Space.Xs, vertical = RaddTokens.Space.Sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = brandSp(profileTileLabelSp(
                        androidx.compose.ui.platform.LocalDensity.current.fontScale,
                    )),
                    lineHeight = brandSp(profileTileLabelSp(
                        androidx.compose.ui.platform.LocalDensity.current.fontScale,
                    ) + 4f),
                ),
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (count != null && count > 0) {
                Box(
                    modifier = Modifier
                        .clip(RaddTokens.Shape.Pill)
                        .background(primary.copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
    PressHaptics(source)
}

@Composable
private fun ProfileHubRow(
    label: String,
    iconRes: Int,
    onClick: () -> Unit,
    count: Int? = null,
    status: String? = null,
    statusHighlighted: Boolean = true,
    subtitle: String? = null,
    showDivider: Boolean = false,
) {
    val pressSource = remember { MutableInteractionSource() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f),
                thickness = RaddTokens.Divider.Hairline,
                modifier = Modifier.padding(start = 58.dp, end = RaddTokens.Space.Md),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = listOfNotNull(label, subtitle?.takeIf { it.isNotBlank() }, status, count?.toString()).joinToString(", ")
                }
                .clickable(interactionSource = pressSource) {
                    keyboardController?.hide()
                    focusManager.clearFocus(force = true)
                    onClick()
                }
                .pressScale(pressSource)
                .padding(horizontal = RaddTokens.Space.Md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RaddTokens.Shape.Input)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(RaddTokens.Space.Md))
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = brandSp(15),
                        lineHeight = brandSp(19),
                    ),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = profileLargeFontMaxLines(
                        androidx.compose.ui.platform.LocalDensity.current.fontScale,
                    ),
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                subtitle?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = profileLargeFontMaxLines(
                            androidx.compose.ui.platform.LocalDensity.current.fontScale,
                        ),
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            if (status != null) {
                val badgeBg = if (statusHighlighted) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val badgeFg = if (statusHighlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Box(
                    modifier = Modifier
                        .clip(RaddTokens.Shape.Pill)
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        status,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                    )
                }
                Spacer(Modifier.width(RaddTokens.Space.Sm))
            }
            if (count != null) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(RaddTokens.Space.Sm))
            }
            Icon(
                painter = painterResource(R.drawable.ic_action_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
    PressHaptics(pressSource)
}

/** An epoch-seconds date as "d MMM yyyy" — the account dates on the profile. */
internal fun formatAccountDay(epochSeconds: Double): String {
    // NaN/Infinity from a malformed payload must not paint as 1970.
    if (!epochSeconds.isFinite() || epochSeconds <= 0.0) return ""
    // Lane5: a far-future epoch is a malformed payload / clock skew,
    // not an account date — paint nothing rather than a future day.
    // One day of slack covers timezone/clock differences.
    if (epochSeconds > System.currentTimeMillis() / 1_000.0 + 86_400.0) return ""
    return SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        .format(Date((epochSeconds * 1_000).toLong()))
}

/** Lane C: account detail lines from recorded state only -- a
 * missing/invalid date paints nothing, never an invented date.
 * Premium-until is a future date, so it must not reuse
 * [formatAccountDay] (which rightly rejects future account dates). */
internal fun profileAccountDetailLines(
    createdAt: Double?,
    vipUntil: Double,
    isVip: Boolean,
): List<String> {
    val lines = mutableListOf<String>()
    createdAt?.let { formatAccountDay(it) }
        ?.takeIf { it.isNotBlank() }
        ?.let { lines += "Member since $it" }
    if (isVip) {
        formatPremiumUntilDay(vipUntil)
            .takeIf { it.isNotBlank() }
            ?.let { lines += "Premium until $it" }
    }
    return lines
}

internal fun formatPremiumUntilDay(epochSeconds: Double): String {
    if (!epochSeconds.isFinite() || epochSeconds <= 0.0) return ""
    return SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        .format(Date((epochSeconds * 1_000).toLong()))
}
