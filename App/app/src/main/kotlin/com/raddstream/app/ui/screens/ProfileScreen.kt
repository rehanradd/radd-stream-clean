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
        // Limrun 3472: Sign out was the last row of the scrolling hub
        // column — below the fold on a phone, half-clipped by the
        // bottom nav at rest. It is a sticky bar now: always fully
        // visible above the nav (NavHost pads tab content by the bar
        // height; a pushed Profile pads by the system nav inset), and
        // Scaffold reserves its height in contentPadding so the hub
        // rows scroll clear of it.
        bottomBar = {
            // Kids: no PIN-less sign-out door.
            if (state.signedIn && !kidsMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .then(if (isTab) Modifier else Modifier.navigationBarsPadding())
                        .padding(
                            // Aligns with the hub column below at
                            // every width (phone gutter 12 shipped).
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
                    // ST-2: the tap only opens the confirm dialog.
                    // Outlined, not solid jade: a destructive exit,
                    // never the primary action. 48dp tap target.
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
            TopAppBar(
                // b3718: opaque bar + one-line title + height floor —
                // at large font scales the fixed-height bar's title
                // overflowed over the "Premium member" card below.
                modifier = Modifier.heightIn(min = RaddTokens.Component.ProfileTopBarMinHeight),
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        "Your profile",
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    // P0-1: a tab root has no back arrow; a pushed Profile
                    // (from Settings or Dashboard) keeps it.
                    if (!isTab) {
                        IconButton(onClick = onBackClick) {
                            Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
                        }
                    }
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    // Phone gutter 12 (shipped); foldable/tablet centre
                    // a readable hub column (ResponsiveLayout).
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
                    // BottomClearance + Scaffold's reserved bottom-bar
                    // height: Browse Titles scrolls fully clear of the
                    // pinned Sign out at font 2.0, never half-cut under it.
                    bottom = RaddTokens.Space.BottomClearance,
                ),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            // Rerate 10 (Nov 2026): the profile had no empty/failure renders —
            // loading was a bare text line, a failed load a bare error line
            // at the bottom, and the signed-out state a bare line too. The
            // three states now use the app's shared renders, in the same
            // shape as Live TV (Audit #13): the error owns the screen only
            // when there is nothing to show — a signed-in profile keeps its
            // card and the failure stays a stale-data notice at the bottom
            // (the ViewModel's copy already says "showing what was last
            // read"). All three renders are fillScreen = false: this Column
            // scrolls, and a fillMaxSize state inside it would size to the
            // whole scroll height — the hub rows below stay reachable.
            when {
                state.isLoading && !state.signedIn -> {
                    // UI2027: a skeleton in the profile's own shape, not a
                    // lone spinner — the wait reads as content on its way.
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
                    // Guest, clean: one inset card, big avatar, two short lines.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RaddTokens.Shape.Card)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(RaddTokens.Space.Md),
                        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(RaddTokens.Component.ProfileAvatarSize)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_user),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(RaddTokens.Component.ProfileAvatarGlyphSize),
                            )
                        }
                        Text(
                            "Guest · ${Brand.name} free for everyone",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = profileLargeFontMaxLines(profileFontScale),
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        Text(
                            "All qualities and downloads included. Sign in in Settings to sync.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            shape = RaddTokens.Shape.Pill,
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth().heightIn(min = RaddTokens.Component.ProfileGuestActionMinHeight),
                        ) {
                            Text(
                                "Open Settings",
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                else -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RaddTokens.Shape.Card,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(RaddTokens.Space.Md),
                        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // P0-1: the hub's avatar — the account has no
                            // name or photo, so the mark is a person glyph
                            // on the primary container, never an invented
                            // initial or picture.
                            Box(
                                modifier = Modifier
                                    .size(RaddTokens.Component.ProfileAvatarSize)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_user),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(RaddTokens.Component.ProfileAvatarGlyphSize),
                                )
                            }
                            Spacer(Modifier.width(RaddTokens.Space.Lg))
                            // Weighted so a long label wraps inside the
                            // card instead of pushing past its edge.
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Micro),
                            ) {
                                Text(
                                    // Free launch: gate OFF means every viewer is
                                    // premium, so the line says Premium, not Free.
                                    if (!state.paywallVisible) "Free for everyone"
                                    else if (state.isVip) "Premium" else "Free account",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    // 1.3x font: "Premium member" (gate
                                    // off) ellipsised in the weighted
                                    // column beside the avatar. Wrap to
                                    // two lines instead — the card grows
                                    // and the hub scrolls; sign-out
                                    // stays in the Scaffold bottomBar.
                                    maxLines = profileLargeFontMaxLines(profileFontScale),
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                                // ST-4 (Dec 2026): the label finally has a
                                // reader. The Settings field promises it is
                                // "shown on this device only… tell your own
                                // account apart" — this is where it shows.
                                if (state.accountLabel.isNotBlank()) {
                                    Text(
                                        state.accountLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        // Lane C: account section was
                                        // truncated -- label cut at 2
                                        // lines and the recorded dates
                                        // never showed at all.
                                        maxLines = profileLargeFontMaxLines(profileFontScale, base = 3),
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    )
                                }
                                // Lane C: show the account truth the
                                // state already carries (member since /
                                // premium until), only when recorded.
                                profileAccountDetailLines(
                                    createdAt = state.createdAt,
                                    vipUntil = state.vipUntil,
                                    isVip = state.isVip,
                                ).forEach { line ->
                                    Text(
                                        line,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = profileLargeFontMaxLines(profileFontScale),
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
            // MovieBox lesson (24 Dec clips): the three doors a viewer
            // uses daily are big tappable tiles, not buried list rows.
            // Same destinations as the old hub rows — those rows are gone,
            // no duplicate doors.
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
            // P0-1: the hub rows — every secondary destination lives one
            // push deep from here, never in the tab bar. VIP hides while
            // the quality gate is OFF (nothing to sell — same rule as
            // Settings' VIP card); Downloads and VIP hide in kids mode.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RaddTokens.Shape.Card)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), RaddTokens.Shape.Card)
                    .padding(RaddTokens.Space.Xs),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
            ) {
                // Audit Q18 (Dec 2026): the Dashboard door is always
                // there — its stats and Continue Watching are local
                // data, so a guest gets the same door as a signed-in
                // viewer (the Dashboard itself already renders for
                // guests). Sign-out stays signed-in-only below.
                if (!kidsMode) ProfileHubRow(
                    label = "Dashboard",
                    iconRes = R.drawable.ic_action_dashboard,
                    onClick = onOpenDashboard,
                )
                // Screens sprint: Premium once — a Premium member's
                // card already says it, so the row is only the
                // upgrade door for a free viewer while the paywall
                // is visible.
                if (state.paywallVisible && !state.isVip && !kidsMode) {
                    ProfileHubRow(
                        label = "Premium",
                        iconRes = R.drawable.ic_action_award,
                        onClick = onOpenVipUpgrade,
                    )
                }
                // Audit Q12 (Dec 2026): the saved list gets a door on the
                // hub, not only inside Dashboard — same row pattern as
                // Downloads / Watch history, with the live count from the
                // same AccountOverviewUiState the Dashboard's Library door
                // reads. A count of 0 reads as an empty list, not a broken
                // one — the door is always there.
                ProfileHubRow(
                    label = "Settings",
                    iconRes = R.drawable.ic_tab_settings,
                    onClick = onOpenSettings,
                    subtitle = state.settingsSummary,
                )
                if (showScriptRunner && !kidsMode) ProfileHubRow(
                    label = "Script runner",
                    iconRes = R.drawable.ic_action_info,
                    onClick = onOpenScriptRunner,
                    subtitle = "Run safe check commands",
                )
                ProfileHubRow(
                    label = "Help",
                    iconRes = R.drawable.ic_action_info,
                    onClick = onOpenHelp,
                )
                ProfileHubRow(
                    label = "Kids Lock",
                    iconRes = R.drawable.ic_action_lock,
                    onClick = onOpenKidsLock,
                    status = if (kidsMode) "ON" else null,
                )
                // 3791: version visible on Profile too — About showed
                // only the tagline to the tester; never hunt for build.
                Text(
                    aboutVersionLine(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = profileLargeFontMaxLines(profileFontScale),
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = RaddTokens.Space.Md, end = RaddTokens.Space.Md,
                        top = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Xs,
                    ),
                )
            }
            // Lane6: panel Profile ad placement, fail-closed, never
            // in kids mode.
            // Design lane: no ad card breaking the grouped MovieBox layout.
            // Sign out lives in the Scaffold bottomBar above (Limrun
            // 3472) — never the clipped last row of this column.
            // Signed in with a failed refresh: the card above already shows
            // the last good values, so the failure stays a one-line
            // stale-data notice — never a second full error state (the
            // !signedIn error branch owns that shape above).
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

/** One hub row: a leading house icon, a label, an optional live count, and a chevron — 56 dp min, full-width tap. The count (when present) reads bodyMedium onSurfaceVariant, the Dashboard LibraryDoorRow pattern. UI2027: the shared press feedback (scale + haptic) on the same source the row's clickable owns, so a tap reads as a tap. */
@Composable
private fun ProfileQuickTile(
    label: String,
    iconRes: Int,
    count: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .clip(RaddTokens.Shape.Card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RaddTokens.Shape.Card)
            .clickable(interactionSource = source, role = Role.Button, onClick = onClick)
            .pressScale(source)
            .semantics { contentDescription = label }
            // APK4740 large font: horizontal padding + min height so
            // "Downloads" never clips the tile edge and the three
            // tiles stay one height with/without a count.
            .fillMaxHeight()
            .heightIn(min = 68.dp) // token-exempt: MovieBox Me quick-tile min height, grows at large font
            .padding(horizontal = RaddTokens.Space.Xs, vertical = RaddTokens.Space.Sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(RaddTokens.Icon.Lg),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = brandSp(profileTileLabelSp(
                    androidx.compose.ui.platform.LocalDensity.current.fontScale,
                )),
                lineHeight = brandSp(profileTileLabelSp(
                    androidx.compose.ui.platform.LocalDensity.current.fontScale,
                ) + 5f),
            ),
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (count != null) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // Reserve the count line so all three tiles align.
            Spacer(Modifier.height(RaddTokens.Space.Lg))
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
    subtitle: String? = null,
) {
    val pressSource = remember { MutableInteractionSource() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // A floor, not a fixed height: at large font scales the
            // label needs the extra room instead of clipping.
            .heightIn(min = RaddTokens.Component.ProfileHubRowMinHeight)
            .clip(RaddTokens.Shape.Card) // Lane9 concentric: Group 24 - 8dp inset = 16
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
            // APK4740 large font: vertical padding so a 2+2 line
            // label/subtitle never touches the next row / clips.
            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(RaddTokens.Component.ProfileHubTileSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(RaddTokens.Component.ProfileHubIconSize),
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
            Text(status, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(RaddTokens.Component.ProfileHubChevronSize),
        )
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
