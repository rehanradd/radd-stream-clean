package com.raddstream.app.ui.navigation

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.animation.ExitTransition
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.RemoteFeatures
import com.raddstream.app.data.downloads.DeviceDownloadResult
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.network.models.PanelTheme
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.openAudioEffective
import com.raddstream.app.network.models.openSeasonEffective
import com.raddstream.app.player.DeviceDownloadsEntryPoint
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.ui.components.CardAudioPreference
import com.raddstream.app.ui.components.KidsForgotPinDialog
import com.raddstream.app.ui.components.LocalCardAudioPreference
import com.raddstream.app.ui.components.LocalPosterPressPrefetch
import com.raddstream.app.ui.components.PinPadDialog
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.theme.RaddMockupBottomBar
import com.raddstream.app.ui.theme.RaddMockupBottomBarHairline
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.KidsLockViewModel
import com.raddstream.app.viewmodel.KidsPinOutcome
import com.raddstream.app.viewmodel.PlayerViewModel
import com.raddstream.app.viewmodel.PosterPrefetchViewModel
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.raddstream.app.ui.screens.ActorScreen
import com.raddstream.app.ui.screens.BrowseScreen
import com.raddstream.app.ui.screens.CollectionScreen
import com.raddstream.app.ui.screens.NetworkScreen
import com.raddstream.app.ui.screens.RankingScreen
import com.raddstream.app.ui.screens.DashboardScreen
import com.raddstream.app.ui.screens.DeadLinkScreen
import com.raddstream.app.ui.screens.HostDebugScreen
import com.raddstream.app.ui.screens.DetailScreen
import com.raddstream.app.ui.screens.DownloadsScreen
import com.raddstream.app.ui.screens.EmbedWebViewScreen
import com.raddstream.app.ui.screens.HelpScreen
import com.raddstream.app.ui.screens.HomeScreen
import com.raddstream.app.ui.screens.LanguagesScreen
import com.raddstream.app.ui.screens.LiveTvScreen
import com.raddstream.app.ui.screens.LocalFilesScreen
import com.raddstream.app.ui.screens.MyListScreen
import com.raddstream.app.ui.screens.PlayerScreen
import com.raddstream.app.ui.screens.ProfileScreen
import com.raddstream.app.ui.screens.RegionSelectionScreen
import com.raddstream.app.ui.screens.SearchScreen
import com.raddstream.app.ui.screens.SeasonScreen
import com.raddstream.app.ui.screens.SettingsScreen
import com.raddstream.app.ui.screens.SetupScreen
import com.raddstream.app.ui.screens.VipUpgradeScreen
import com.raddstream.app.ui.screens.WatchHistoryScreen
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.theme.RaddTokens

private data class BottomNavItem(
    val label: String,
    /** The destination's route, used to tell whether the tab is selected. */
    val route: String,
    val icon: ImageVector,
    /**
     * H3 (2027 Home fix): the FILLED variant, painted when the tab is
     * selected — icon-fill-on-select, the M3 Expressive pattern (the nav
     * keeps its 64×32 spring pill AND the icon fills; the video
     * adjudication). Defaults to the outline icon for callers that pass
     * only one glyph.
     */
    val selectedIcon: ImageVector = icon,
    /**
     * The address the tab navigates to. Usually the same as [route] — but a
     * destination with an optional argument (Search's `query`) must be
     * navigated to by its plain address, never by the template string:
     * navigating to "search?query={query}" would search for the literal
     * text "{query}".
     */
    val navigateRoute: String = route,
    /** Search is icon-only in the floating bar (label still spoken). */
    val showLabel: Boolean = true,
    /** Movies/Series share the Browse route pattern; this tells them apart. */
    val browseType: String? = null,
    /** Panel icon URL; bad/empty = built-in icon above. */
    val iconUrl: String = "",
    val iconShow: Boolean = true,
)

/** Test tag on a bottom-nav tab's indicator pill, so the a11y test can measure it directly. */
internal const val BottomNavIndicatorTag = "bottomNavIndicator"
internal const val BottomNavTopIndicatorTag = "bottomNavTopIndicator"

/** Test tag on a bottom-nav tab's label, so the large-font test can measure it directly. */
internal const val BottomNavLabelTag = "bottomNavLabel"

/**
 * P0-3 (audit B-5/C-5): the lateral destinations — a switch between two
 * of these is a tab switch and fades through, never slides. (Search's
 * entry is its route pattern with the optional arguments; the NavHost
 * reports the pattern as the destination's route.)
 */
private val tabRoutes: Set<String> = setOf(
    Screen.Home.route,
    Screen.Search.route,
    Screen.LiveTv.route,
    Screen.Downloads.route,
    Screen.MyList.route,
    Screen.Profile.route,
)

/**
 * Launch fix (13 Dec 2026): bottom-bar visibility by route alone —
 * every tab root shows the bar (even one whose tab was just filtered
 * out of it, so the viewer can always leave), every pushed screen
 * (Detail, player, Browse, Settings…) hides it. Pure, so the
 * tab/detail/player-return consistency is pinned without navigation.
 */
internal fun bottomBarVisibleForRoute(route: String?): Boolean =
    route in tabRoutes || route == Screen.Detail.route

/**
 * Limrun 3472: with the keyboard up, the bottom bar stayed painted and
 * a strip of keyboard showed under/over it (Search's imePadding lifted
 * content by the full IME height while NavHost also padded by the bar
 * height — the double count left the strip). The bar hides while the
 * IME is visible; NavHost's bottom padding follows the same flag, so
 * Search's imePadding alone lifts content clear of the keyboard.
 * Pure, so the rule is pinned without a keyboard.
 */
internal fun bottomBarVisible(
    route: String?,
    imeVisible: Boolean,
    onboardingOverlayVisible: Boolean = false,
    landscape: Boolean = false,
): Boolean =
    // Owner: labels/nav always visible; Search results keep the bar
    // even with the keyboard up. APK4757: landscape Detail/Live is
    // the fullscreen player surface — bottom nav hides there (the
    // player routes already hide it in every orientation), centre
    // stays clear. Portrait Detail keeps the mockup bar.
    bottomBarVisibleForRoute(route) &&
        // APK4886: keyboard covered the bar on Search (painted
        // behind the IME, tabs unreachable, results cut). Hide
        // the bar while the keyboard is up on every route.
        !imeVisible &&
        !onboardingOverlayVisible &&
        !(landscape && (route == Screen.Detail.route ||
            route == Screen.LiveTv.route))

/**
 * Kids Lock route gate: the destinations a kid may stand on. Home /
 * Search / Browse list through the kids filter, Detail refuses a
 * non-kid title itself, DetailSeason shares that Detail's state,
 * Actor's filmography is kids-filtered, Settings opens only behind
 * the PIN, and Player is reached only from a vetted Detail/Season
 * (the stream deep-link entry is gated separately below, since a
 * shared handle carries no genre to vet). Everything else — Live TV,
 * My List, Downloads, local files, the provider-page embed, Watch
 * History, Profile/Dashboard/VIP, Setup and the debug harnesses —
 * is an unfiltered adult surface and pops back to Home. Pure, so
 * the allowlist is unit-pinned; a new route is denied until listed.
 */
internal fun kidsRouteAllowed(route: String?): Boolean = route in setOf(
    Screen.Home.route,
    Screen.Search.route,
    Screen.Browse.route,
    Screen.Detail.route,
    Screen.DetailSeason.route,
    Screen.Actor.route,
    Screen.Settings.route,
    Screen.Player.route,
    Screen.Region.route,
    Screen.DeadLink.route,
    Screen.Help.route,
    Screen.Languages.route,
)

/**
 * 3960: player Back skipped Detail to Search — a second pop landed
 * after the first (BackHandler + top-bar / predictive back race).
 * Only pop while the player is still the current destination. Pure.
 */
internal fun shouldPopPlayerBack(currentRoute: String?): Boolean =
    currentRoute == Screen.Player.route || currentRoute == Screen.PlayerLocal.route

/** Previous routes that may legitimately hand a kid to the player. */
internal fun kidsPlayerEntryAllowed(previousRoute: String?): Boolean =
    previousRoute == Screen.Detail.route || previousRoute == Screen.DetailSeason.route

/**
 * The two adult doors the Kids Home header shows (Downloads, Profile).
 * Both routes are denied by [kidsRouteAllowed], so navigating straight
 * to them in kids mode was popped back to Home by the route gate — the
 * taps looked dead. In kids mode a tap must raise the existing exit-PIN
 * gate first and only proceed once the PIN has turned kids mode off;
 * outside kids mode the tap opens the door directly, as before. Pure,
 * so the routing is unit-pinned.
 */
internal enum class KidsHeaderDoor(val route: String) {
    Downloads(Screen.Downloads.route),
    Profile(Screen.Profile.route),
}

/** What a Home header door tap does: PIN gate first, or open directly. */
internal sealed interface KidsHeaderTap {
    data class PinGate(val door: KidsHeaderDoor) : KidsHeaderTap
    data class Open(val door: KidsHeaderDoor) : KidsHeaderTap
}

internal fun kidsHeaderTap(kidsMode: Boolean, door: KidsHeaderDoor): KidsHeaderTap =
    if (kidsMode) KidsHeaderTap.PinGate(door) else KidsHeaderTap.Open(door)

/**
 * The door waiting behind the exit-PIN gate may open only once kids
 * mode is actually off (correct PIN). While kids mode is still on —
 * wrong PIN, or the gate still up — nothing proceeds; cancelling the
 * gate clears the pending door, so a later plain exit opens nothing.
 */
internal fun kidsPendingDoor(pending: KidsHeaderDoor?, kidsMode: Boolean): KidsHeaderDoor? =
    if (kidsMode) null else pending

/** P0-3: the player destinations — fade-through, never slide. */
private val playerRoutes: Set<String> = setOf(
    Screen.Player.route,
    Screen.PlayerLocal.route,
)

/** P0-3: tab-switch fade-through, incoming leg, ms (M3 fade-through is ~90 out / ~210 in). */
internal const val TabFadeInMs = 160

/** P0-3: tab-switch fade-through, outgoing leg, ms. */
internal const val TabFadeOutMs = 90

/** P0-3: player fade-through, ms, both legs. */
internal const val PlayerFadeMs = 160

/**
 * Lane A ghost fix (25 Dec 2026): transitions are SEQUENTIAL, never
 * overlapping crossfades. The old legs stopped at 25% alpha and ran
 * together, so the old screen ghosted through the new one. Now the
 * leaving screen fades fully out first; the entering screen starts
 * only after that (delay = exit), over the opaque window surface.
 * Detail is instant both ways — its shared poster carries the
 * motion, and a fading Detail ghosted its text over Home.
 */
internal const val NavExitMs = 90
internal const val NavEnterDelayMs = NavExitMs
internal fun navEnterDelayMs(exitMs: Int): Int = exitMs.coerceAtLeast(0)

/**
 * P0-3: push container-transform settle scale — the entering screen grows
 * from 96% while fading in (and shrinks back to it on pop), so the poster
 * shared-element morph carries the motion instead of a slide.
 */
private const val PushSettleScale = 0.96f

/**
 * APP-09 (mobile-tester run 4, 00:26 PKT 24 Nov): the bottom-nav label
 * shrinks to fit its slot instead of truncating — "Settings" read
 * "Settin..." at 1.3x font scale on a small phone, because four tabs share
 * the width and labelMedium at 1.3x needs more than a quarter of it. The
 * label backs off in 15% steps until it fits, never below this floor; the
 * ellipsis stays as the last resort for a slot narrower than the floor can
 * fit. The floor is a readable 10sp EFFECTIVE (via brandSp, the only
 * sanctioned way to write an sp size — see BrandDriftTest), and the spoken
 * label (the tab's contentDescription) is never truncated.
 *
 * Lane2b golden decision (23 Dec 2026): the old floor was a flat
 * brandSp(8) nominal while this comment promised 10sp. Raising the flat
 * floor to 10 would not help: at 1.3x font scale the label already starts
 * pre-shrunk at labelSmall/1.3 (8.46sp nominal, 11sp effective), below a
 * flat 10 floor, so the shrink guard could never fire and "Downloads"
 * would ellipsize — the exact APP-09 flaw. The floor therefore divides by
 * the same capped fontScale as the label itself: nominal 10sp at 1.0x,
 * 7.69sp at 1.3x, always 10sp effective. UI Lane C restores that
 * promised floor (it had drifted to 9sp) and raises the start size
 * to 13sp effective; the shrink steps keep "Downloads" whole.
 */
internal fun bottomNavLabelMinFontSize(fontScale: Float): TextUnit =
    // UI Lane C readable floor: 10sp effective, never below. The
    // label starts at 13sp effective (below) and backs off in 15%
    // steps (13 -> 11.05 -> 10 floor), which still fits the full
    // "Downloads" in a 64dp slot (320dp / 5 tabs); the old 12sp
    // start / 9sp floor read too small at normal font.
    brandSp(10) / fontScale.coerceIn(1f, 1.6f)

/**
 * The bottom bar's container (density, Nov 2026). M3 1.3.0's
 * NavigationBar floors its Row at minHeight 80dp (NavigationBarHeight,
 * verified against the M3 source), so the 64dp Expressive bar cannot be
 * built on it — a 64dp tab inside it would sit in an 80dp Row and the
 * bar would not shrink at all. This container is the same shape minus
 * the floor: a Surface over a Row that sizes to its content (the 64dp
 * tabs) plus the system nav-bars inset. The inset arrives as a Modifier,
 * not a WindowInsets value: `WindowInsets.navigationBars` as a default
 * value is reported "Unresolved reference" by kotlinc in this module
 * even though the symbol exists in the API reference (and M3 uses it as
 * NavigationBar's own default), so the default modifier is
 * navigationBarsPadding() — the same inset, applied the way the rest of
 * this codebase already does it — and tests inject a fake inset by
 * passing windowInsetsPadding(WindowInsets(...)) instead. The 8dp item
 * spacing is M3's own NavigationBarItemHorizontalPadding. The tabs keep
 * their full 64dp even with a 48dp inset (Robo run 6 lesson: never force
 * the bar to an exact total height). Internal so BottomNavTouchTargetTest
 * builds the real bar instead of a copy of it.
 */
@Composable
internal fun RaddBottomBar(
    modifier: Modifier = Modifier.navigationBarsPadding(),
    content: @Composable RowScope.() -> Unit,
) {
    // Mockup: flat bar pinned to bottom edge, exact 52dp content
    // height (NavTabHeight), full width, square corners, no float,
    // no shadow/border pill. System nav inset adds below content.
    Surface(
        color = RaddMockupBottomBar,
        shape = RectangleShape,
        shadowElevation = RaddTokens.Elevation.None,
        modifier = Modifier.fillMaxWidth().then(modifier),
    ) {
        // Flat 52dp exact at normal font: NavTabHeight is the
        // minimum, so large font grows the bar instead of clipping.
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = RaddTokens.Touch.NavTabHeight),
        ) {
            Row(
                modifier = Modifier
                    // Tablet/foldable: tabs centre in a capped row
                    // instead of spreading to the screen edges;
                    // phone width is below the cap, unchanged.
                    .align(Alignment.Center)
                    .widthIn(max = ResponsiveLayout.WIDE_ROW_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .heightIn(min = RaddTokens.Touch.NavTabHeight)
                    .padding(bottom = RaddTokens.Space.Xs)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
            // Mockup top hairline, overlaid so bar stays exactly 52dp
            // at normal font.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(0.5.dp) // token-exempt: Home v4 mockup hairline
                    .background(RaddMockupBottomBarHairline),
            )
        }
    }
}

/**
 * Density (Nov 2026): the bar is M3 Expressive's 64dp and the pill is
 * the spec 56×32dp — the pill is visual only, the tab is the touch
 * target at 64dp. (History: Robo runs 4–6 measured 32dp. Run 6 proved
 * the measured node is the tab, not the pill: forcing the bar to exactly
 * 80dp total crushed the tabs to 32dp on a 3-button-nav device, because
 * M3 applies the nav-bars inset inside the bar — see RaddBottomBar.
 * The bar no longer uses NavigationBarItem at all: this tab owns its own
 * clickable — the full 64dp bar height — and its own indicator pill.
 * Never fillMaxHeight() on a tab — that expands the bar to fill the
 * screen (run 4). The label keeps M3's labelMedium, shrinking in 15%
 * steps (APP-09) when it would otherwise ellipsize at large font scales.
 * A Robo re-run on a 3-button-nav device is the verification owed for the 64dp/56×32
 * change.)
 * Internal so BottomNavTouchTargetTest can pin the pill size directly.
 */
@Composable
internal fun RowScope.BottomNavTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    // H3: the filled variant, painted when selected (defaults to the
    // outline icon so existing callers keep compiling).
    selectedIcon: ImageVector = icon,
    /** Search paints icon-only; its label stays the spoken name. */
    showLabel: Boolean = true,
    iconUrl: String = "",
    iconShow: Boolean = true,
    iconSizeDp: Int = 17,
) {
    val tabFontScale = LocalDensity.current.fontScale
    Box(
        modifier = Modifier
            .weight(1f)
            // Density (Nov 2026): the 64dp tab height is the app's own
            // token — M3 Expressive's ContainerHeight. The bar sizes to
            // this content plus the system nav-bars inset (RaddBottomBar),
            // so the inset never crushes the tabs (Robo run 6).
            // b3718: exactly 64dp (locked bar design). The label
            // clipping at large font scales is fixed inside the tab
            // below (tight paddings + fontScale-normalised lineHeight),
            // never by growing the bar.
            .heightIn(min = RaddTokens.Touch.NavTabHeight)
            // Exact 52dp mockup at normal font (CI d13694c4): tab
            // content measured 58dp = 52dp icon+label plus the
            // Column's own vertical inset (2dp top + 2dp bottom
            // padding + 2dp gap, removed below). The system nav
            // inset already rides below the bar in RaddBottomBar;
            // the tab must not add a second vertical inset inside
            // the 52dp. Cap normal font at NavTabHeight as the
            // guard so font padding can never re-grow the flat
            // bar; large font uncaps and grows instead of clipping.
            .heightIn(
                max = if (tabFontScale <= 1f) {
                    RaddTokens.Touch.NavTabHeight
                } else {
                    Dp.Infinity
                },
            )
            .clickable(onClick = onClick, role = Role.Tab)
            // The tab itself carries the spoken name (the SwitchRow pattern):
            // the painted icon and label are silent, so the name is heard
            // exactly once. No mergeDescendants — the pill stays its own
            // node so the test can measure it.
            .semantics { contentDescription = label; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(28.dp) // token-exempt: mockup top indicator
                    .height(2.5.dp) // token-exempt: mockup top indicator
                    .background(
                        MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(1.5.dp), // token-exempt: mockup indicator radius
                    )
                    .testTag(BottomNavTopIndicatorTag),
            ) {
                // Same indicator under its older tag, so both nav
                // test suites measure the one 28x2.5dp top bar.
                Box(
                    Modifier
                        .width(28.dp) // token-exempt: mockup top indicator
                        .height(2.5.dp) // token-exempt: mockup top indicator
                        .testTag(BottomNavIndicatorTag),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // No vertical padding/gap: 2+2 padding + 2 gap was
                // the 6dp that made the tab 58dp inside the exact
                // 52dp flat bar at normal font (CI d13694c4). The
                // label's own font padding is the visual inset;
                // horizontal Micro stays for the label fit guard.
                .padding(horizontal = RaddTokens.Space.Micro),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(iconSizeDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (iconShow) {
                    if (iconUrl.isNotBlank()) {
                        // Team5 lightness: sized request (icon dp x4
                        // covers xxxhdpi) + stable cache keys — the bare
                        // URL model fetched/decoded the remote icon at
                        // whatever size the server sent, every cold tab.
                        val navIconContext = LocalContext.current
                        val navIconPx = (iconSizeDp * 4).coerceAtLeast(48)
                        val navIconRequest = remember(iconUrl, navIconPx) {
                            coil3.request.ImageRequest.Builder(navIconContext)
                                .data(iconUrl)
                                .size(navIconPx, navIconPx)
                                .memoryCacheKey("$iconUrl@$navIconPx")
                                .placeholderMemoryCacheKey("$iconUrl@$navIconPx")
                                .diskCacheKey(iconUrl)
                                .build()
                        }
                        coil3.compose.SubcomposeAsyncImage(
                            model = navIconRequest,
                            contentDescription = null,
                            modifier = Modifier.size(iconSizeDp.dp),
                            error = {
                                Icon(
                                    if (selected) selectedIcon else icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(iconSizeDp.dp),
                                )
                            },
                        )
                    } else {
                        Icon(
                            if (selected) selectedIcon else icon,
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .size(iconSizeDp.dp)
                        )
                    }
                }
            }
            // APP-09: shrink-to-fit. The label starts at labelMedium and
            // backs off in 15% steps while it overflows its slot, so a
            // large font scale shrinks the label instead of truncating it
            // ("Settings" -> "Settin..." at 1.3x on a small phone, run 4).
            // The state is keyed on the font scale as well as the label,
            // so shrinking back down restores the design size instead of
            // keeping a stale shrink. PosterCard's word-boundary trim is
            // the house pattern for onTextLayout fixes: a guarded state
            // change that can only move one way, so it can never loop —
            // here the guard is the floor, and the ellipsis stays as the
            // last resort below it.
            val fontScale = LocalDensity.current.fontScale
            val labelStyle = MaterialTheme.typography.labelSmall.copy(
                // Trim font padding to the 15sp line box: untrimmed,
                // padding past the line box made tab content 58dp and
                // heightIn(min = NavTabHeight) grew the flat bar past
                // the exact 52dp mockup at normal font. Trimmed, normal
                // font is exactly 52dp and large font still grows via
                // heightIn(min) instead of clipping.
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ) // 5 tabs: smaller label so Downloads fits at large font
            var labelFontSize by remember(label, fontScale) {
                // 5 tabs at large font: start pre-shrunk (the onTextLayout
                // steps alone settle too late for a snapshot / first frame,
                // and "Downloads" truncated at 1.3x). Normal scale unchanged.
                // UI Lane C: 13sp effective start (was 12), floor
                // 10sp effective via bottomNavLabelMinFontSize.
                mutableStateOf(brandSp(13) / fontScale.coerceIn(1f, 1.6f))
            }
            if (showLabel) Text(
                label,
                style = labelStyle,
                fontSize = labelFontSize,
                // b3718: lineHeight normalised like fontSize above —
                // the style's 16sp lineHeight scaled with fontScale
                // and pushed the label out of the fixed tab
                // ("Profile" clipped). Effective line box is 15dp
                // for the 13sp label (UI Lane C; 14dp was the 12sp
                // label's box and clipped glyph tops/bottoms).
                lineHeight = brandSp(15) / fontScale.coerceIn(1f, 1.6f),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                // The ellipsis is the signal: the didOverflowWidth guard
                // never fired — the golden from record 45344429076 still
                // read "Settin..." with it in place. isLineEllipsized(0)
                // is true exactly when the single line shows the ellipsis,
                // and it is the house pattern (PosterCard's word-boundary
                // trim, DetailScreen's hasVisualOverflow). The guard is the
                // floor, and the ellipsis stays as the last resort below it.
                onTextLayout = { result ->
                    val labelMinFontSize = bottomNavLabelMinFontSize(fontScale)
                    if (result.lineCount > 0 && result.isLineEllipsized(0) &&
                        labelFontSize > labelMinFontSize
                    ) {
                        // TextUnit has operator compareTo but does not
                        // implement Comparable<TextUnit>, so the generic
                        // coerceAtLeast does not resolve on it — floor
                        // with the comparison instead (CI 45308364603).
                        val shrunk = labelFontSize * 0.85f
                        labelFontSize = if (shrunk < labelMinFontSize) {
                            labelMinFontSize
                        } else {
                            shrunk
                        }
                    }
                },
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                // The tag MUST sit before clearAndSetSemantics: the clear
                // wipes every semantics set after it in the chain, so a tag
                // after it is never on the node at all (LiveTvScreen's
                // liveTv_channelMeta, same trap, CI 44236763707/44238820887).
                // Before the clear, the tag survives and the text stays
                // paint-only, which is what the touch-target test queries.
                modifier = Modifier.testTag(BottomNavLabelTag).clearAndSetSemantics { },
            )
        }
    }
}

/**
 * The whole navigable app.
 *
 * [features] is the operator's board, read once by the activity and handed down: the switches
 * have to be obeyed by the tab bar and by the screens' own entry points together, or a hidden
 * tab beside a still-live "Open Downloads" card is a feature that is half removed. The routes
 * themselves stay registered even for a switched-off feature — a back stack that already holds
 * that screen must not name a destination the graph cannot resolve, and a kept file stays
 * playable no matter what the board says about making new ones.
 *
 * [openRequest] is a video file another app asked us to play, already judged by
 * [LocalVideoOpen]; [onOpenConsumed] reports that it has been put on the back stack. The graph
 * does not decide anything about the file — it routes what the activity handed over, on the same
 * `player_local` route a finished download uses.
 *
 * NAV-5: [deepLinkRequest] is a `radd://` link [DeepLinks.parse] read, routed the same way;
 * [unknownDeepLink] is one it could not read, routed to the dead-link destination instead of
 * silently opening Home.
 */

/**
 * Phase 7 (M1): open a row from any list. A v2 row has no v1 post id — its `id`
 * is the negative work-id sentinel — so it opens by work id; a v1 row opens by
 * post id, exactly as before. The sentinel itself must never be navigated to:
 * the detail screen reads it as "no post".
 *
 * Home fix (Nov 2026): direct play — the rail tile's play button opens
 * Detail with [autoplay], so the tap starts the title instead of landing
 * on the two buttons. Detail fires its primary action once when the layout
 * has loaded; an explicit play tap is the only route that sets it — the
 * hero's Watch Now and the shuffle still land on the two buttons.
 */
private fun NavHostController.navigateToPost(
    post: Post,
    autoplay: Boolean = false,
    posterPrefetch: PosterPrefetchViewModel? = null,
) {
    // Audit 2026-12-13: start the detail fetch in the tap instant, so
    // it runs during the navigation animation; the detail load joins
    // the in-flight call through the repository coalescing. Instant
    // gaps: a PosterCard press already started it on finger-down —
    // this click-time call is the backstop for non-poster entries and
    // coalesces into the same in-flight call, never a second request.
    posterPrefetch?.prefetch(post)
    // Season-search: a season card opens Detail AS that season;
    // a family card forces nothing and Detail's rail decides.
    val openSeason = post.openSeasonEffective ?: 0
    // Language poster: the tapped card's audio rides the route,
    // so a Tamil poster opens Detail as Tamil even for a Desi
    // viewer. Empty on an ordinary card (viewer preference).
    val openAudio = post.openAudioEffective.orEmpty()
    // workId 0 is no work: route by post, never fetch work 0.
    val route = if ((post.workId ?: 0L) > 0L) {
        Screen.Detail.createRouteForWork(
            (post.workId ?: 0L), autoplay = autoplay, openSeason = openSeason, openAudio = openAudio,
        )
    } else {
        Screen.Detail.createRoute(
            post.id, autoplay = autoplay, openSeason = openSeason, openAudio = openAudio,
        )
    }
    // Session 157 (S4): one tap, one detail. A double-tap on a poster must
    // not stack two identical detail entries — the second entry's ViewModel
    // loads the same title again while the first is still loading, and Back
    // then lands on the same detail instead of the list. Same rule as the
    // player route (Session 114): a different title is a different route,
    // so related titles still open.
    // Speed audit P0-1 (Dec 2026): the same rule now covers every tap
    // navigate in this file — Browse/Search/Settings/Live TV and every
    // other push destination all carry launchSingleTop, so a double-tap
    // on any row is a no-op at the controller level instead of a second
    // copy on the stack. The two onboarding navigates (Setup/Region) are
    // the only exception: their popUpTo(inclusive) already leaves the
    // source off the stack, so there is nothing to stack.
    val current = currentBackStackEntry
    navigate(route) {
        launchSingleTop = shouldSingleTopDetail(
            currentRoute = current?.destination?.route,
            current = current.detailRouteIdentity(),
            target = DetailRouteIdentity(
                postId = if ((post.workId ?: 0L) > 0L) 0 else post.id,
                workId = post.workId?.takeIf { it > 0L } ?: -1L,
                autoplay = autoplay,
                openSeason = openSeason,
                openAudio = openAudio,
            ),
        )
    }
}

/**
 * The full identity a Detail entry was opened with — every argument
 * the route carries. There is no episode/quality/copy argument on
 * the route: [openSeason] is the series intent and [openAudio] the
 * language-copy intent a card promised, so those two plus the
 * work/post id and the autoplay (play) intent are the whole
 * identity. A work route carries postId 0 and a post route workId
 * -1; normalising both sentinels means a work entry and a post
 * entry for (unknowably) the same title never compare equal — the
 * fresh push is the safe answer when identity cannot be proven.
 */
internal data class DetailRouteIdentity(
    val postId: Int,
    val workId: Long,
    val autoplay: Boolean = false,
    val openSeason: Int = 0,
    val openAudio: String = "",
) {
    fun normalized(): DetailRouteIdentity = copy(
        postId = if (workId > 0L) 0 else postId,
        workId = if (workId > 0L) workId else -1L,
        openSeason = openSeason.coerceAtLeast(0),
        openAudio = openAudio.trim().lowercase(),
    )
}

/**
 * A stored/preview post id as a Detail route: a negative id is the
 * v2 work sentinel (-workId, see Post.workId), never a v1 post id —
 * the post-play preview tiles carry the related row's raw id, so
 * routing it as a post opened Detail on "no post". Watch History
 * already branches this way; every stored-id door reads this.
 */
internal fun detailRouteForStoredPostId(postId: Int): String =
    if (postId < 0) Screen.Detail.createRouteForWork(-postId.toLong())
    else Screen.Detail.createRoute(postId)

/** The [DetailRouteIdentity] [detailRouteForStoredPostId] names. */
internal fun detailIdentityForStoredPostId(postId: Int): DetailRouteIdentity =
    if (postId < 0) DetailRouteIdentity(postId = 0, workId = -postId.toLong())
    else DetailRouteIdentity(postId = postId, workId = -1L)

/** The identity [this] entry was opened with, or null off-stack. */
private fun androidx.navigation.NavBackStackEntry?.detailRouteIdentity(): DetailRouteIdentity? =
    this?.let { entry ->
        DetailRouteIdentity(
            postId = entry.arguments?.getInt(Screen.Detail.ARG_POST_ID) ?: 0,
            workId = entry.arguments?.getLong(Screen.Detail.ARG_WORK_ID) ?: -1L,
            autoplay = entry.arguments?.getBoolean(Screen.Detail.ARG_AUTOPLAY) ?: false,
            openSeason = entry.arguments?.getInt(Screen.Detail.ARG_OPEN_SEASON) ?: 0,
            openAudio = entry.arguments?.getString(Screen.Detail.ARG_OPEN_AUDIO).orEmpty(),
        )
    }

/**
 * APK4503 More Like root, completed: launchSingleTop compares
 * destination, not arguments, so Detail -> Detail reused the same
 * entry whenever the title matched — a Season 2 card, a Tamil
 * poster or a play (autoplay) tap on the title already open was
 * swallowed and the viewer stayed on the wrong season/copy with
 * no play. Reuse the existing Detail ONLY on a full identity
 * match (work/post, season, autoplay, audio copy); anything else
 * pushes a fresh Detail, so Back returns to the previous one.
 * Off Detail there is nothing to reuse, so singleTop stays the
 * double-tap guard it always was.
 */
internal fun shouldSingleTopDetail(
    currentRoute: String?,
    current: DetailRouteIdentity?,
    target: DetailRouteIdentity,
): Boolean {
    if (currentRoute != Screen.Detail.route) return true
    return current != null && current.normalized() == target.normalized()
}

/**
 * The same rule for the season sub-page: its route carries
 * post/work + season, so a chip jump to another season from the
 * season page must push that season, never reuse the entry
 * showing the old one. From Detail itself the destination
 * differs and singleTop is only the double-tap guard.
 */
internal fun shouldSingleTopDetailSeason(
    currentRoute: String?,
    currentPostId: Int,
    currentWorkId: Long,
    currentSeason: Int,
    targetPostId: Int,
    targetWorkId: Long,
    targetSeason: Int,
): Boolean {
    if (currentRoute != Screen.DetailSeason.route) return true
    val current = DetailRouteIdentity(currentPostId, currentWorkId, openSeason = currentSeason)
    val target = DetailRouteIdentity(targetPostId, targetWorkId, openSeason = targetSeason)
    return current.normalized() == target.normalized()
}

/** APK4510: Home is the popUpTo anchor; restoring it resurrects its segment. */
internal fun tabRestoreState(routePattern: String): Boolean = routePattern != Screen.Home.route

/** APK4740: one Back press on Home exited the app at once (twice in
 *  the Limrun run). Home root now warns once; a second press inside
 *  the window exits. Pure. */
internal enum class HomeBackAction { Warn, Exit, Pop }

internal const val HomeBackExitWindowMs = 2_000L

/**
 * APK4761 back-home: system Back on Detail / Search / Live TV /
 * Profile returns straight to the Home root — never one pop into a
 * stacked tab segment, never an exit. Downloads is absent on
 * purpose: pushed from Detail its Back returns to that title.
 * Player/Season/Settings keep their own pop. Pure.
 */
// APK4809: Detail is NOT here — Detail Back pops the stack, so
// Search -> Detail -> Back returns to Search with query/scroll kept.
internal fun backReturnsHome(route: String?): Boolean = route in setOf(
    Screen.Search.route,
    Screen.LiveTv.route,
    Screen.Profile.route,
)

/** Revyl Detail back: pop to the surface that opened Detail
 * (Search query/scroll kept); Home only when nothing to pop
 * (deep link). The old door always went Home, losing Search. */
internal enum class DetailBackAction { Pop, Home }
internal fun detailBackAction(hasPrevious: Boolean): DetailBackAction =
    if (hasPrevious) DetailBackAction.Pop else DetailBackAction.Home

/** Revyl Home tap stale Profile: after the tab-root navigate,
 * if the live destination is still not the target, pop to it;
 * if it is absent from the stack, push fresh above the graph
 * start — never leave the stale tab visible, never inclusive-
 * pop the anchor (that exited the app). Pure. */
internal enum class TabRootFallback { Done, PopToTarget, PushFresh }
internal fun tabRootFallback(currentRoute: String?, targetRoute: String, targetInStack: Boolean): TabRootFallback = when {
    currentRoute == targetRoute -> TabRootFallback.Done
    targetInStack -> TabRootFallback.PopToTarget
    else -> TabRootFallback.PushFresh
}

internal fun homeBackAction(
    nowMs: Long,
    lastWarnMs: Long,
    hasPrevious: Boolean = false,
): HomeBackAction = when {
    // Home over an earlier tab/detail segment: Back returns there,
    // it never warns/exits over a stack the viewer can walk back.
    hasPrevious -> HomeBackAction.Pop
    lastWarnMs > 0L && nowMs - lastWarnMs in 0..HomeBackExitWindowMs ->
        HomeBackAction.Exit
    else -> HomeBackAction.Warn
}

/** Panel open-screen target -> (route pattern, plain navigate address). */
/** Plain navigate address for a tab root: a template with
 *  `{arg}` placeholders collapses to its plain path. Pure. */
internal fun tabRootNavigateRoute(navigateRoute: String): String =
    if ('{' in navigateRoute) navigateRoute.substringBefore('?')
    else navigateRoute

internal fun panelOpenScreenRoutes(target: String): Pair<String, String>? = when (target) {
    "home" -> Screen.Home.route to Screen.Home.route
    "search" -> Screen.Search.route to Screen.Search.PLAIN_ROUTE
    "live_tv" -> Screen.LiveTv.route to Screen.LiveTv.PLAIN_ROUTE
    "downloads" -> Screen.Downloads.route to Screen.Downloads.route
    "profile" -> Screen.Profile.route to Screen.Profile.route
    else -> null
}

/**
 * APK4510 nav ghost/resume: ONE tab-root door for bottom bar, panel
 * open-screen and plain tab doors (Profile/Live/Downloads/Search).
 * restoreState brings back the tab's saved segment — pushed children
 * included — so a tab tap could land on a ghost Detail/Dashboard
 * above the tab, and plain pushes of tab routes poisoned that
 * segment. Restore (query/scroll resume), then pop to the tab root;
 * if the root is absent, land fresh above Home instead of stacking
 * a duplicate tab over the ghost. Already on the root = no-op, so
 * resume state is never reset by re-tapping/re-applying.
 */
private fun NavHostController.navigateToTabRoot(
    routePattern: String,
    navigateRoute: String = routePattern,
) {
    if (currentDestination?.route == routePattern) return
    // A route TEMPLATE is never a navigate address: navigating to
    // "search?query={query}&..." searched for the literal text
    // "{query}" (device flaw 29 Dec 2026, header search doors).
    // Any caller that forgets the plain address lands on the
    // plain tab instead of a literal-placeholder search.
    val plainNavigateRoute = tabRootNavigateRoute(navigateRoute)
    navigate(plainNavigateRoute) {
        popUpTo(Screen.Home.route) { saveState = true }
        launchSingleTop = true
        restoreState = tabRestoreState(routePattern)
    }
    // Revyl stale-tab: a restored segment can leave the old tab
    // (Profile) on top after the navigate above. Verify the
    // LIVE destination and force the target: pop to it when it
    // is in the stack, else push fresh. Never inclusive-pop
    // the anchor (APK4740: that emptied the stack and exited).
    when (tabRootFallback(
        currentDestination?.route, routePattern,
        targetInStack = runCatching {
            getBackStackEntry(routePattern); true
        }.getOrDefault(false),
    )) {
        TabRootFallback.Done -> Unit
        TabRootFallback.PopToTarget -> popBackStack(routePattern, false)
        TabRootFallback.PushFresh -> navigate(plainNavigateRoute) {
            launchSingleTop = true
            restoreState = false
        }
    }
    if (currentDestination?.route != routePattern) {
        popBackStack(routePattern, false)
    }
}

private fun headerTab(
    navController: NavHostController,
    context: android.content.Context,
    filter: com.raddstream.app.viewmodel.HomeFilter,
) {
    context.getSharedPreferences("home_filter", android.content.Context.MODE_PRIVATE)
        .edit().putString("language_filter", filter.name).apply()
    navController.navigateToTabRoot(Screen.Home.route)
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
fun RaddStreamNavGraph(
    navController: NavHostController = rememberNavController(),
    startDestination: String,
    features: RemoteFeatures = RemoteFeatures(),
    /** The operator's theme, for the hero knobs Home reads from it. */
    theme: PanelTheme = PanelTheme(),
    design: com.raddstream.app.data.AppDesignTokens =
        com.raddstream.app.data.AppDesignTokens(),
    /** The viewer's own autoplay-previews switch (plan §5 step 10): either it or the operator's hero flag being off stops the carousel. */
    autoplayPreviews: Boolean = true,
    premiumLimitNotice: Long = 0L,
    downloadPremiumLimitNotice: Long = 0L,
    openRequest: LocalVideoOpen? = null,
    onOpenConsumed: () -> Unit = {},
    deepLinkRequest: DeepLink? = null,
    onDeepLinkConsumed: () -> Unit = {},
    unknownDeepLink: String? = null,
    onUnknownDeepLinkConsumed: () -> Unit = {},
    /** MX #7 — Kids Lock: when on, the bottom bar shrinks to Home / Search /
     *  Settings, My List and Live TV leave the bar (their rows are
     *  unfiltered), Settings opens only behind the PIN, and the Home banner
     *  offers the PIN-guarded exit. Off, every route below is exactly the
     *  app it was — the flag changes nothing. */
    kidsMode: Boolean = false,
    onboardingOverlayVisible: Boolean = false,
    /** Region + explicit audio pick the poster badges answer for. */
    cardAudioPreference: CardAudioPreference = CardAudioPreference.DEFAULT,
    kidsLockViewModel: KidsLockViewModel = hiltViewModel(),
    posterPrefetchViewModel: PosterPrefetchViewModel = hiltViewModel(),
) {
    var premiumLimitSheet by remember { mutableStateOf(false) }
    // Stale-sheet guard: a notice from before this composition
    // (rotation / re-entry) must not replay the sheet.
    val initialPremiumNotice = remember { premiumLimitNotice }
    LaunchedEffect(premiumLimitNotice) {
        if (premiumLimitNotice > 0L &&
            premiumLimitNotice != initialPremiumNotice) premiumLimitSheet = true
    }
    if (premiumLimitSheet) {
        com.raddstream.app.ui.components.PremiumLockSheet(
            state = com.raddstream.app.viewmodel.PremiumLockSheetState(
                title = "Premium",
                message = "Free My List holds ${design.premiumFreeMyListLimit} titles. " +
                    "Premium removes the limit.",
                // No green free line: it only repeated the limit
                // the message just named (and "free now" reads
                // wrong when the list is full).
                freeOptions = emptyList(),
            ),
            onDismiss = { premiumLimitSheet = false },
            onOpenPremium = {
                navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true }
            },
        )
    }
    // Server/local download-limit denial: same Premium sheet,
    // download wording. Stale-notice guard mirrors My List above.
    var downloadPremiumSheet by remember { mutableStateOf(false) }
    val initialDownloadNotice = remember { downloadPremiumLimitNotice }
    LaunchedEffect(downloadPremiumLimitNotice) {
        if (downloadPremiumLimitNotice > 0L &&
            downloadPremiumLimitNotice != initialDownloadNotice
        ) downloadPremiumSheet = true
    }
    if (downloadPremiumSheet) {
        com.raddstream.app.ui.components.PremiumLockSheet(
            state = com.raddstream.app.viewmodel.PremiumLockSheetState(
                title = "Premium",
                message = "Free downloads are full. Delete a download " +
                    "or get Premium for unlimited downloads.",
                // No green free line: the downloads are full, so
                // "Free now: N free downloads" contradicted it.
                freeOptions = emptyList(),
            ),
            onDismiss = { downloadPremiumSheet = false },
            onOpenPremium = {
                navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true }
            },
        )
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    var lastBackPopAtMs by remember { mutableStateOf(0L) }
    val safePopBackStack: () -> Unit = {
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastBackPopAtMs >= 350L) {
            lastBackPopAtMs = nowMs
            navController.popBackStack()
        }
    }

    // APK4740 Home exit: Back on the Home root warns first, exits
    // only on a second press inside the window. Every other route
    // keeps the system back (pop) untouched.
    val homeBackContext = LocalContext.current
    val context = homeBackContext
    var homeBackWarnedAtMs by remember { mutableStateOf(0L) }
    // Leaving Home clears the warning: warn, visit another tab,
    // return inside the window and press Back must warn again,
    // never exit on a stale warning.
    LaunchedEffect(currentRoute) {
        if (currentRoute != Screen.Home.route) homeBackWarnedAtMs = 0L
    }
    BackHandler(enabled = currentRoute == Screen.Home.route) {
        val nowMs = System.currentTimeMillis()
        when (
            homeBackAction(
                nowMs,
                homeBackWarnedAtMs,
                hasPrevious = navController.previousBackStackEntry != null,
            )
        ) {
            HomeBackAction.Pop -> {
                homeBackWarnedAtMs = 0L
                navController.popBackStack()
            }
            HomeBackAction.Exit -> (homeBackContext as? Activity)?.finish()
            HomeBackAction.Warn -> {
                homeBackWarnedAtMs = nowMs
                Toast.makeText(
                    homeBackContext,
                    "Press back again to exit",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    // APK4761 back-home: the four named routes go Home on Back.
    // Search with the keyboard up keeps system Back for the IME
    // first (hide keyboard), the next press returns Home.
    val backImeVisible = WindowInsets.isImeVisible
    BackHandler(
        enabled = backReturnsHome(currentRoute) &&
            !(currentRoute == Screen.Search.route && backImeVisible),
    ) {
        homeBackWarnedAtMs = 0L
        // Tab-root door: pops the segment above Home with its state
        // saved, lands Home single-top, and its fallback push can
        // never empty the stack (bottom Home tap never exits).
        navController.navigateToTabRoot(Screen.Home.route)
    }

    // APP-13: record navigation for the debug-only diagnostics timeline.
    // The record call itself no-ops in release; the listener costs one
    // add/remove per NavGraph lifetime either way.
    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            DiagnosticsBus.recordNavigation(destination.route)
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    // MX #7 — Kids Lock: the session-scoped adult unlock. Settings is the
    // one door that stays reachable in kids mode, and it opens only after
    // this flips true — once per kids session, never persisted, and it
    // resets the moment kids mode turns off, so handing the phone back
    // never hands the Settings open with it.
    var adultUnlocked by remember { mutableStateOf(false) }
    LaunchedEffect(kidsMode) {
        if (!kidsMode) adultUnlocked = false
    }
    // Unlock is Settings-scoped only: leaving Settings relocks,
    // and it never restores adult bottom tabs in Kids.
    LaunchedEffect(currentRoute) {
        if (currentRoute != Screen.Settings.route) adultUnlocked = false
    }
    // Entering kids mode pops everything above Home: Downloads (now a
    // tab) and Settings cannot linger on the stack for a kid to reach
    // with Back.
    LaunchedEffect(kidsMode) {
        if (kidsMode) navController.popBackStack(Screen.Home.route, false)
    }
    // Kids route gate: entering kids mode pops to Home (above), but a
    // later navigate — a header door, a restored back stack, a deep
    // link — could still land on an adult subroute. Any disallowed
    // destination in kids mode pops straight back to Home.
    LaunchedEffect(kidsMode, currentRoute) {
        if (kidsMode && currentRoute != null && !kidsRouteAllowed(currentRoute)) {
            navController.popBackStack(Screen.Home.route, false)
        }
    }
    // The exit-PIN dialog, raised by the Home banner. Null means no dialog.
    var exitPinRequested by remember { mutableStateOf(false) }
    // The header door (Downloads/Profile) waiting behind that same gate:
    // set by a kids-mode header tap, cleared on cancel or plain banner
    // exit, and opened below only once the PIN has turned kids mode off
    // (navigating earlier would be popped back by the route gate above).
    var pendingKidsDoor by remember { mutableStateOf<KidsHeaderDoor?>(null) }
    LaunchedEffect(kidsMode, pendingKidsDoor) {
        val door = kidsPendingDoor(pendingKidsDoor, kidsMode)
        if (door != null) {
            pendingKidsDoor = null
            navController.navigateToTabRoot(door.route)
        }
    }

    // Panel safe-rule outcomes, actually handled (23 Dec 2026):
    // toast shows once per distinct text, open_screen opens that tab
    // once per distinct value. Kids lock and feature gates still win.
    val panelContext = LocalContext.current
    // F1: scope for the pasted-link Download tap (Search row).
    val directDownloadScope = rememberCoroutineScope()
    // One pasted-link door pair for Search (Downloads paste field
    // removed 2 Jan 2027): the address is staged/enqueued privately
    // — never a route, never a log line, never shown back. Kids
    // Lock refuses.
    val downloadDirectUrl: (String, String) -> Unit = downloadDirect@{ url, title ->
        if (kidsMode) return@downloadDirect
        val appContext = context.applicationContext
        directDownloadScope.launch {
            val outcome = runCatching {
                EntryPointAccessors.fromApplication(
                    appContext,
                    DeviceDownloadsEntryPoint::class.java,
                ).deviceDownloadsRepository()
                    .enqueueDirectUrl(url, title)
            }.getOrNull()
            val message = when (outcome) {
                is DeviceDownloadResult.Enqueued ->
                    if (outcome.download.state == DeviceDownloadState.READY) {
                        "Already saved — plays without internet"
                    } else {
                        "Downloading — see Downloads"
                    }
                is DeviceDownloadResult.NeedsPermission ->
                    "Allow phone space to save this download."
                is DeviceDownloadResult.Refused -> outcome.message
                null -> "Couldn't start this download — try again."
            }
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }
    val playDirectUrl: (String, String) -> Unit = playDirect@{ url, title ->
        if (kidsMode) return@playDirect
        val key = PlayerSessionStore.Instance.stageDirectUrl(url)
        navController.navigate(Screen.Player.createRoute(key, title)) {
            // A double-tap on Play must not stack two identical
            // players (Session 114).
            launchSingleTop = true
        }
    }
    var shownToast by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(design.toastText, kidsMode) {
        val text = design.toastText.trim()
        if (!kidsMode && text.isNotEmpty() && text != shownToast) {
            shownToast = text
            Toast.makeText(panelContext, text, Toast.LENGTH_SHORT).show()
        }
    }
    var handledOpenScreen by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(design.openScreen, kidsMode) {
        val target = design.openScreen.trim()
        if (kidsMode || target.isEmpty() || target == handledOpenScreen) {
            return@LaunchedEffect
        }
        handledOpenScreen = target
        if (!design.tabShown(target) || !design.featureShown(target)) {
            return@LaunchedEffect
        }
        // APK4510: compare the route PATTERN (Search plain "search"
        // never equals "search?query=…", so re-applying reset the
        // resumed query) and land on the tab root, ghost-free.
        val (routePattern, navigateRoute) = panelOpenScreenRoutes(target)
            ?: return@LaunchedEffect
        navController.navigateToTabRoot(routePattern, navigateRoute)
    }
    // Feature gates beyond tabs: a gated route entered by deep link,
    // header door or restored stack returns Home instead of rendering.
    LaunchedEffect(currentRoute, design) {
        val gated = when (currentRoute) {
            Screen.Search.route -> !design.featureShown("search") || !design.tabShown("search")
            Screen.LiveTv.route -> !design.featureShown("live_tv") || !design.tabShown("live_tv")
            Screen.Downloads.route -> !design.featureShown("download") || !design.tabShown("downloads")
            Screen.Profile.route -> !design.tabShown("profile")
            Screen.MyList.route -> !design.featureShown("my_list")
            else -> false
        }
        if (gated) {
            // Retain Home: inclusive pop recreated the Home
            // entry/ViewModel and forced a full rail + image
            // reload. Tab-root door pops above the anchor and
            // keeps its state (ghost-safe, see APK4510).
            navController.navigateToTabRoot(Screen.Home.route)
        }
    }

    // Exactly once per request: the nonce is what makes the same file tapped twice a second
    // request, and clearing it here is what stops a later recomposition from pushing a duplicate
    // copy of the player onto the stack. Single-top for the same reason — a viewer who opens the
    // file that is already playing should stay on it, not stack a second one behind the first.
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        // Kids Lock: a local file is unvetted — never open it in kids mode.
        if (!kidsMode) {
            navController.navigate(request.route) { launchSingleTop = true }
        }
        onOpenConsumed()
    }

    // Premium gate for stream deep links: a radd://stream handle may
    // be a Live TV channel past the free limit, and the player route
    // alone cannot tell a channel from a movie. When locks are
    // visible the link waits for the channel list: a locked channel
    // lands on Live TV (its sheet explains), anything else — a free
    // channel, a movie handle not in the list — plays as before.
    // Entitled (premium or trial) / master OFF / premium-for-all
    // never wait. The player destination carries no navDeepLink
    // pattern any more, so this effect is the only stream-link door.
    val liveTvGateViewModel: com.raddstream.app.viewmodel.LiveTvViewModel =
        hiltViewModel()
    val liveTvGateState by liveTvGateViewModel.uiState.collectAsState()
    val premiumGateIsVip =
        com.raddstream.app.ui.components.premiumViewerIsVip()
    var pendingStreamLink by remember { mutableStateOf<DeepLink.Stream?>(null) }
    LaunchedEffect(
        pendingStreamLink, liveTvGateState.channels,
        liveTvGateState.isLoading, premiumGateIsVip, kidsMode,
        design.premiumEnabled, design.premiumForAll,
        design.premiumFreeLiveTvLimit,
    ) {
        val pending = pendingStreamLink ?: return@LaunchedEffect
        if (kidsMode) {
            pendingStreamLink = null
            return@LaunchedEffect
        }
        val locksVisible = com.raddstream.app.viewmodel.PremiumLockPolicy
            .locksVisible(design.premiumEnabled, premiumGateIsVip, design.premiumForAll)
        if (!locksVisible) {
            pendingStreamLink = null
            navController.navigate(
                Screen.Player.createRoute(pending.streamId, pending.title),
            ) { launchSingleTop = true }
            return@LaunchedEffect
        }
        if (liveTvGateState.channels.isNotEmpty()) {
            val channelIndex = liveTvGateState.channels
                .distinctBy { "${it.id}|${it.streamId}" }
                .indexOfFirst { it.streamId == pending.streamId }
            pendingStreamLink = null
            if (channelIndex >= 0 &&
                com.raddstream.app.viewmodel.PremiumLockPolicy.liveChannelLocked(
                    design.premiumEnabled, premiumGateIsVip,
                    design.premiumForAll, channelIndex,
                    design.premiumFreeLiveTvLimit)
            ) {
                navController.navigate(
                    Screen.LiveTv.createRoute(pending.streamId),
                ) { launchSingleTop = true }
            } else if (channelIndex >= 0) {
                navController.navigate(
                    Screen.Player.createRoute(pending.streamId, pending.title),
                ) { launchSingleTop = true }
            } else {
                // Not a proven free channel: a bare stream handle
                // carries no title/episode/quality proof, so under
                // visible locks it never opens the player direct
                // (locked title/episode/quality deep-link bypass).
                navController.navigate(
                    Screen.LiveTv.createRoute(pending.streamId),
                ) { launchSingleTop = true }
            }
        } else if (!liveTvGateState.isLoading) {
            // Channel list unavailable: cannot prove this handle is a
            // free channel, so fail closed onto Live TV (which loads
            // its own list and judges there) instead of the player.
            pendingStreamLink = null
            navController.navigate(
                Screen.LiveTv.createRoute(pending.streamId),
            ) { launchSingleTop = true }
        }
    }
    // A channel list that never answers must not strand the link:
    // after a bounded wait, fail closed onto Live TV the same way.
    LaunchedEffect(pendingStreamLink) {
        val pending = pendingStreamLink ?: return@LaunchedEffect
        delay(10_000L)
        if (pendingStreamLink == pending) {
            pendingStreamLink = null
            if (!kidsMode) {
                navController.navigate(
                    Screen.LiveTv.createRoute(pending.streamId),
                ) { launchSingleTop = true }
            }
        }
    }

    // NAV-5: a parsed deep link routes exactly once, the same way.
    // Detail and Browse have no navDeepLink pattern, and the player
    // pattern was removed for the premium gate above, so this effect
    // is the only way in for every parsed link.
    LaunchedEffect(deepLinkRequest) {
        val request = deepLinkRequest ?: return@LaunchedEffect
        when (request) {
            // A detail link arriving over an open Detail reuses it
            // only on a full identity match; a different title (or
            // the same title opened as another season/copy, or
            // with autoplay) pushes fresh instead of being
            // swallowed by singleTop.
            is DeepLink.Detail -> navController.navigate(Screen.Detail.createRoute(request.postId)) {
                launchSingleTop = shouldSingleTopDetail(
                    currentRoute = navController.currentBackStackEntry?.destination?.route,
                    current = navController.currentBackStackEntry.detailRouteIdentity(),
                    target = DetailRouteIdentity(postId = request.postId, workId = -1L),
                )
            }
            // Kids Lock: a shared stream handle carries no genre to
            // vet, so it never opens the player in kids mode. Detail
            // and Browse deep links still land — both self-filter.
            is DeepLink.Stream -> if (!kidsMode) {
                // Judged by the premium gate above before any player
                // navigation; ensureLoaded only fires for a stream
                // link, never on ordinary graph composition.
                liveTvGateViewModel.ensureLoaded()
                pendingStreamLink = request
            }
            is DeepLink.Browse -> navController.navigate(Screen.Browse.createRoute(request.type)) {
                launchSingleTop = true
            }
        }
        onDeepLinkConsumed()
    }

    // NAV-5: a link that parsed to nothing still goes somewhere — the dead-link
    // destination, which says so with a way home, instead of silently opening
    // Home as if nothing happened.
    LaunchedEffect(unknownDeepLink) {
        if (unknownDeepLink == null) return@LaunchedEffect
        navController.navigate(Screen.DeadLink.route) { launchSingleTop = true }
        onUnknownDeepLinkConsumed()
    }

    // P0-1/P0-2/P1-1: the tab set is locked in code — Home · Search ·
    // Live TV · Downloads · Profile (PanelTabs.resolve; Live TV
    // restored to the bar, owner order 23 Dec 2026). There is no
    // operator list any more: the panel's `tabs` key is gone from the
    // app, so nothing can reorder the set or resurrect a removed tab.
    // The routes
    // stay registered even for a tab the operator hid — a back stack
    // that already holds that screen must not name a destination the
    // graph cannot resolve.
    // The tabs wear the brand's own icons (res/drawable/ic_tab_*.xml,
    // the stroke set from the brand pack — the `?attr/colorControlNormal`
    // tint the pack files carried was stripped on copy-in, because this app
    // has no such attr; the NavigationBarItem tint is the only tint). The
    // vectors are stroke-black; Icon's tint recolours them to the bar's
    // selected/unselected colours, exactly as the Material icons did.
    // Launch fix (13 Dec 2026): Downloads and Profile fill on select
    // too (ic_action_download_filled already existed; the user filled
    // glyph is new) — Home/Search filled while the other two stayed
    // outline, so the selected state read differently per tab.
    // Floating pill bar (owner order 13 Dec 2026, tabs locked
    // 23 Dec 2026): Home · Search · Live TV · Downloads · Profile.
    // Movies/Series/My List stay reachable from Home chips/rails.
    // Context (kids): Home + Search only — Search/Browse results are
    // kids-filtered, Downloads/Profile are unfiltered adult surfaces.
    // Bottom bar itself (jade, Home·Search·Live TV·Downloads·Profile)
    // for adults; a parent unlock restores every tab.
    // Screens batch: bottom-bar order is locked in code. Panel may
    // label/icon tabs, never reorder or resurrect a removed tab.
    // Kids lock still wins over the panel; Home can never be hidden.
    // Admin tab order/labels (Team4): default tabOrder is exactly the
    // shipped order, so nothing moves until the owner reorders in the
    // panel; unknown ids drop, missing shipped tabs append (never lost).
    val orderedTabs = (design.tabOrder.filter { it in PanelTabs.DEFAULT } +
        PanelTabs.DEFAULT.filter { it !in design.tabOrder }).distinct()
    val bottomNavItems = orderedTabs
        .filter { it == "home" || design.tabShown(it) }
        .filter { it != "search" || features.search }
        .filter { it == "home" || design.featureShown(if (it == "downloads") "download" else it) }
        .filter { it != "profile" || design.featureShown("profile") }
        .filter { !kidsMode || it == "home" }
        .map { id ->
        val iconSpec = design.icon("tab_" + id)
        val libIcon = when (iconSpec.icon) {
            "search" -> R.drawable.ic_tab_search
            "live_tv", "tv" -> R.drawable.ic_tab_live_tv
            "download" -> R.drawable.ic_action_download
            "user" -> R.drawable.ic_action_user
            "film", "play" -> R.drawable.ic_action_film
            "star", "award" -> R.drawable.ic_action_star
            "heart" -> R.drawable.ic_action_favorite_border
            "bell" -> R.drawable.ic_action_notifications
            "settings" -> R.drawable.ic_action_sliders
            "grid" -> R.drawable.ic_action_grid
            "globe" -> R.drawable.ic_action_globe
            "history" -> R.drawable.ic_action_history
            else -> null
        }
        when (id) {
            "search" -> BottomNavItem(design.tabLabel("search", "Search"), Screen.Search.route, ImageVector.vectorResource(libIcon ?: R.drawable.ic_tab_search), selectedIcon = ImageVector.vectorResource(R.drawable.ic_tab_search_filled), navigateRoute = Screen.Search.PLAIN_ROUTE, iconUrl = iconSpec.url, iconShow = design.tabIconsShow && iconSpec.show, showLabel = design.tabLabelsShow)
            "live_tv" -> BottomNavItem(design.tabLabel("live_tv", "Live TV"), Screen.LiveTv.route, ImageVector.vectorResource(libIcon ?: R.drawable.ic_tab_live_tv), selectedIcon = ImageVector.vectorResource(R.drawable.ic_tab_live_tv_filled), navigateRoute = Screen.LiveTv.PLAIN_ROUTE, iconUrl = iconSpec.url, iconShow = design.tabIconsShow && iconSpec.show, showLabel = design.tabLabelsShow)
            "downloads" -> BottomNavItem(design.tabLabel("downloads", "Downloads"), Screen.Downloads.route, ImageVector.vectorResource(libIcon ?: R.drawable.ic_action_download), selectedIcon = ImageVector.vectorResource(R.drawable.ic_action_download_filled), iconUrl = iconSpec.url, iconShow = design.tabIconsShow && iconSpec.show, showLabel = design.tabLabelsShow)
            "my_list" -> BottomNavItem(design.tabLabel("my_list", "My List"), Screen.MyList.route, ImageVector.vectorResource(libIcon ?: R.drawable.ic_tab_my_list), selectedIcon = ImageVector.vectorResource(R.drawable.ic_action_favorite_filled), iconUrl = iconSpec.url, iconShow = design.tabIconsShow && iconSpec.show, showLabel = design.tabLabelsShow)
            "profile" -> BottomNavItem(design.tabLabel("profile", "Profile"), Screen.Profile.route, ImageVector.vectorResource(libIcon ?: R.drawable.ic_action_user), selectedIcon = ImageVector.vectorResource(R.drawable.ic_action_user_filled), iconUrl = iconSpec.url, iconShow = design.tabIconsShow && iconSpec.show, showLabel = design.tabLabelsShow)
            else -> BottomNavItem(design.tabLabel("home", "Home"), Screen.Home.route, ImageVector.vectorResource(libIcon ?: R.drawable.ic_tab_home), selectedIcon = ImageVector.vectorResource(R.drawable.ic_tab_home_filled), iconUrl = iconSpec.url, iconShow = design.tabIconsShow && iconSpec.show, showLabel = design.tabLabelsShow)
        }
    }
    val currentBrowseType = navBackStackEntry?.arguments?.getString(Screen.Browse.ARG_TYPE)

    // Launch fix (13 Dec 2026): the bar shows on every TAB route, not
    // only on routes whose tab is currently in the bar. If Search is
    // switched off (or Downloads leaves in kids mode) while the viewer
    // is standing on it, the old rule hid the whole bar and stranded
    // them with no tab to leave by. Detail/player still hide it
    // (immersive), and returning restores the same selected tab.
    val imeVisible = WindowInsets.isImeVisible
    // Invisible-tab guard: panel bottomBarShow cannot strand the
    // viewer on a tab route with no bar to leave by.
    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current
        .orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val showBottomBar = bottomBarVisible(
        currentRoute, imeVisible, onboardingOverlayVisible,
        landscape = isLandscape,
    )

    // Revyl 3413: a tab switch dismisses the keyboard and clears
    // focus first. A field left focused on the tab being left (the
    // Search field above all) brought the IME back over the bottom
    // nav on return, and taps on the bar landed on the keyboard
    // window instead of the tabs.
    var homeScrollToTopTick by rememberSaveable { mutableIntStateOf(0) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    // Density (Nov 2026): the bar is RaddBottomBar now, not
                    // M3's NavigationBar — NavigationBar floors its Row at
                    // minHeight 80dp, so the 64dp bar could not be built on
                    // it. The container sizes to its content plus the
                    // system nav-bars inset (Robo run 6: forcing the bar
                    // to exactly 80dp total crushed the tabs to 32dp on a
                    // 3-button-nav device, because M3 applies the nav-bars
                    // inset inside the bar). No height is forced here and
                    // the tabs keep their full 64dp.
                    // Never fillMaxHeight() on a tab — that expands the bar
                    // to fill the screen (run 4).
                    RaddBottomBar {
                    bottomNavItems.forEach { item ->
                        val selected = currentRoute == item.route &&
                            (item.browseType == null || item.browseType == currentBrowseType)
                        BottomNavTab(
                            label = item.label,
                            icon = item.icon,
                            selectedIcon = item.selectedIcon,
                            selected = selected,
                            showLabel = item.showLabel,
                            iconUrl = item.iconUrl,
                            iconShow = item.iconShow,
                            iconSizeDp = if (design.iconSizeDp != 24) {
                                design.iconSizeDp.coerceIn(18, 36)
                            } else {
                                RaddTokens.Touch.NavIconSize.value.toInt()
                            },
                            onClick = {
                                // Samsung RTL retest (Issue 8): a tab tap
                                // must never be gated on the composition-time
                                // route snapshot — after failed playback
                                // cycles (rapid push/pop sequences through
                                // the player, with the main thread busy on
                                // resolve retries) the snapshot can lag the
                                // back stack, and a stale read turns every
                                // tap on that tab into a silent no-op until
                                // something else recomposes the bar. Read
                                // the controller's live destination at tap
                                // time instead; launchSingleTop keeps a
                                // same-tab tap a harmless no-op at the
                                // controller level.
                                val liveEntry = navController.currentBackStackEntry
                                val alreadyThere = liveEntry?.destination?.route == item.route &&
                                    (item.browseType == null ||
                                        item.browseType == liveEntry.arguments?.getString(Screen.Browse.ARG_TYPE))
                                if (alreadyThere) {
                                    // Re-tapping the current tab scrolls
                                    // it to the top instead of doing
                                    // nothing (Home owns the feed list).
                                    if (item.route == Screen.Home.route) homeScrollToTopTick++
                                } else {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    navController.navigateToTabRoot(item.route, item.navigateRoute)
                                }
                            },
                        )
                    }
                }
                }
            }
        },
    ) { innerPadding ->
        // P0-3 (audit B-5/C-5): no slide anywhere. Tab switches fade
        // through (180 ms in / 90 ms out, no direction — tabs are
        // lateral); pushes use the container transform (fade + settle
        // scale, the poster morphing through the shared-element keys);
        // the player fades through. Reduced-motion users get a pure
        // 30 ms alpha crossfade, never movement.
        val reduceMotion = rememberReduceMotion()
        // Round 6 motion infra: the shared-transition scope lives here —
        // every poster→hero sharedElement() in the graph animates inside
        // this layout. The scope is captured once and handed to the four
        // destinations that use shared elements (Home, Search, My List,
        // Detail); the settled render is unchanged, so no golden moves.
        // The NavHost body keeps its indentation — only this wrap is new.
        // Instant gaps: finger-down poster prefetch for every destination
        // in the graph, provided once here (PosterCard reads it on
        // press-down). navigateToPost's click-time prefetch stays as the
        // backstop for non-poster entries (hero, search rows); the
        // repository coalesces the two into one detail call.
        val posterPressPrefetch = remember(posterPrefetchViewModel) {
            { post: Post -> posterPrefetchViewModel.prefetch(post) }
        }
        CompositionLocalProvider(
            LocalPosterPressPrefetch provides posterPressPrefetch,
            LocalCardAudioPreference provides cardAudioPreference,
        ) {
        SharedTransitionLayout {
            val sharedTransitionScope = this
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp),
            enterTransition = {
                if (targetState.destination.route == Screen.Detail.route || targetState.destination.route == Screen.Settings.route) {
                    // Instant opaque Detail; shared poster morphs.
                    EnterTransition.None
                } else if (reduceMotion) {
                    fadeIn(
                        animationSpec = tween(
                            RaddMotion.FadeWhenReduced,
                            delayMillis = navEnterDelayMs(RaddMotion.FadeWhenReduced),
                        ),
                    )
                } else if (targetState.destination.route in tabRoutes) {
                    fadeIn(
                        animationSpec = tween(
                            TabFadeInMs,
                            delayMillis = navEnterDelayMs(TabFadeOutMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    )
                } else if (targetState.destination.route in playerRoutes) {
                    fadeIn(
                        animationSpec = tween(
                            PlayerFadeMs,
                            delayMillis = navEnterDelayMs(NavExitMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    )
                } else {
                    fadeIn(
                        animationSpec = tween(
                            RaddMotion.DurationDefault,
                            delayMillis = navEnterDelayMs(NavExitMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    ) + scaleIn(
                        initialScale = PushSettleScale,
                        animationSpec = tween(
                            RaddMotion.DurationDefault,
                            delayMillis = navEnterDelayMs(NavExitMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    )
                }
            },
            exitTransition = {
                if (targetState.destination.route == Screen.Detail.route) {
                    ExitTransition.None
                } else if (reduceMotion) {
                    fadeOut(animationSpec = tween(RaddMotion.FadeWhenReduced))
                } else if (initialState.destination.route in tabRoutes) {
                    // Fully out (to 0), never a 25% ghost.
                    fadeOut(animationSpec = tween(TabFadeOutMs))
                } else if (initialState.destination.route in playerRoutes) {
                    fadeOut(
                        animationSpec = tween(
                            NavExitMs,
                            easing = RaddMotion.EmphasizedAccelerate,
                        ),
                    )
                } else {
                    fadeOut(
                        animationSpec = tween(
                            NavExitMs,
                            easing = RaddMotion.EmphasizedAccelerate,
                        ),
                    )
                }
            },
            popEnterTransition = {
                if (initialState.destination.route == Screen.Detail.route) {
                    EnterTransition.None
                } else if (reduceMotion) {
                    fadeIn(
                        animationSpec = tween(
                            RaddMotion.FadeWhenReduced,
                            delayMillis = navEnterDelayMs(RaddMotion.FadeWhenReduced),
                        ),
                    )
                } else if (targetState.destination.route in tabRoutes) {
                    fadeIn(
                        animationSpec = tween(
                            TabFadeInMs,
                            delayMillis = navEnterDelayMs(TabFadeOutMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    )
                } else if (targetState.destination.route in playerRoutes) {
                    fadeIn(
                        animationSpec = tween(
                            PlayerFadeMs,
                            delayMillis = navEnterDelayMs(NavExitMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    )
                } else {
                    fadeIn(
                        animationSpec = tween(
                            RaddMotion.DurationDefault,
                            delayMillis = navEnterDelayMs(NavExitMs),
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    )
                }
            },
            popExitTransition = {
                if (initialState.destination.route == Screen.Detail.route ||
                    initialState.destination.route in playerRoutes
                ) {
                    // Instant cut: fading Detail/player ghosted text
                    // and pillarbox bars over the screen beneath.
                    ExitTransition.None
                } else if (reduceMotion) {
                    fadeOut(animationSpec = tween(RaddMotion.FadeWhenReduced))
                } else if (initialState.destination.route in tabRoutes) {
                    fadeOut(animationSpec = tween(TabFadeOutMs))
                } else if (initialState.destination.route == Screen.LiveTv.route) {
                    fadeOut(
                        animationSpec = tween(
                            NavExitMs,
                            easing = RaddMotion.EmphasizedAccelerate,
                        ),
                    )
                } else {
                    fadeOut(
                        animationSpec = tween(
                            NavExitMs,
                            easing = RaddMotion.EmphasizedAccelerate,
                        ),
                    ) + scaleOut(
                        targetScale = PushSettleScale,
                        animationSpec = tween(
                            NavExitMs,
                            easing = RaddMotion.EmphasizedAccelerate,
                        ),
                    )
                }
            },
        ) {
            composable(Screen.Setup.route) {
                SetupScreen(
                    onConnected = { _ ->
                        // Fresh start (25 Dec 2026): connecting lands on Home
                        // directly. Watch choice lives in Settings only.
                        // Setup leaves the stack, so Back does not bounce into it.
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Setup.route) { inclusive = true }
                        }
                    },
                )
            }

            composable(Screen.Region.route) {
                RegionSelectionScreen(
                    onContinue = {
                        // Two entrances, one button. Opened from Settings the
                        // viewer came from a screen that is still behind this
                        // one, so popping just this screen returns them to it
                        // — popping back to Home destroyed the Settings entry
                        // and left the viewer with no way back to the row they
                        // just used (Session 114: the row "disappeared"
                        // because its screen did). On a first install the
                        // region screen IS the whole stack, so there is
                        // nothing to pop and Home is pushed instead, with
                        // this screen leaving for good.
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Region.route) { inclusive = true }
                            }
                        }
                    },
                )
            }

            composable(Screen.Home.route) {
                HomeScreen(
                    // P1-2: the header glyph deep-links into a focused
                    // search field — keyboard up, field focused on entry.
                    // The tab tap keeps the plain route (unfocused).
                    onSearchClick = { navController.navigate(Screen.Search.createRoute(focusOnEntry = true)) { launchSingleTop = true } },
                    // Audit #17: the search bar's submit carries the typed query
                    // into Search, so the viewer never retypes it there.
                    onSearchQuery = { query ->
                        navController.navigate(Screen.Search.createRoute(query)) { launchSingleTop = true }
                    },
                    onPostClick = { post -> navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel) },
                    // 2-button detail (Nov 2026): the hero's Watch Now
                    // opens the title on its two buttons — autoplay on
                    // detail open is OFF, so the viewer presses Play.
                    onWatchNowClick = { post ->
                        navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel)
                    },
                    // Home fix (Nov 2026): direct play — the rail tile's
                    // play button opens Detail with autoplay, so the tap
                    // starts the title instead of landing on the two buttons.
                    onPlayClick = { post ->
                        navController.navigateToPost(post, autoplay = false, posterPrefetch = posterPrefetchViewModel)
                    },
                    // REA #4: the "Play Something" shuffle — the Home row
                    // header's pick, opened on its two buttons.
                    onPlaySomethingClick = { post ->
                        navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel)
                    },
                    onBrowseType = { type, sort -> navController.navigate(Screen.Browse.createRoute(type, sort)) { launchSingleTop = true } },
                    // A facet chip on Home lands on Search with the filter
                    // already applied — the same tab, not a pushed copy.
                    onFacetSelected = { genre, industry, language, network ->
                        // A pure network tap opens the Network page first;
                        // a mixed facet still lands on Search filtered.
                        if (!network.isNullOrBlank() && genre.isNullOrBlank() && industry.isNullOrBlank() && language.isNullOrBlank()) {
                            navController.navigate(Screen.Network.createRoute(network)) { launchSingleTop = true }
                        } else {
                            navController.navigate(Screen.Search.createRoute(genre = genre, industry = industry, language = language, network = network)) { launchSingleTop = true }
                        }
                    },
                    onSetupServerClick = { navController.navigate(Screen.Setup.route) { launchSingleTop = true } },
                    // P0-2/P0-4: the Live TV rail opens Live TV and the header
                    // avatar opens the Profile hub (was: rail no-op, avatar → Settings).
                    onLiveTvClick = { navController.navigateToTabRoot(Screen.LiveTv.route, Screen.LiveTv.PLAIN_ROUTE) },
                    // Rail tap plays the channel at once (Kids: rail is
                    // hidden and this door stays shut regardless).
                    onPlayLiveChannel = { streamId, title ->
                        if (!kidsMode) {
                            // Always through the Live TV route, inline
                            // ON or OFF: LiveTvScreen.openChannel is
                            // the one premium-lock judge (free-channel
                            // limit), and it alone decides inline vs
                            // direct player after the lock check. The
                            // old inline-OFF branch jumped straight to
                            // the player and bypassed the limit.
                            navController.navigate(Screen.LiveTv.createRoute(streamId)) { launchSingleTop = true }
                        }
                    },
                    onDownloadsClick = {
                        // Kids header door: PIN gate first (the route gate
                        // would pop a direct navigate straight back Home,
                        // which read as a dead tap); the pending door
                        // opens once the PIN turns kids mode off.
                        when (val tap = kidsHeaderTap(kidsMode, KidsHeaderDoor.Downloads)) {
                            is KidsHeaderTap.PinGate -> {
                                pendingKidsDoor = tap.door
                                exitPinRequested = true
                            }
                            // 3694: Downloads tab root, never a push (above).
                            is KidsHeaderTap.Open ->
                                navController.navigateToTabRoot(Screen.Downloads.route)
                        }
                    },
                    onRankingClick = { navController.navigate(Screen.Ranking.route) { launchSingleTop = true } },
                    onCollectionsClick = { navController.navigate(Screen.Collection.route) { launchSingleTop = true } },
                    // NV-1 (Dec 2026): the Home My List strip's "See all".
                    onMyListClick = { navController.navigate(Screen.MyList.route) { launchSingleTop = true } },
                    onProfileClick = {
                        // Kids header door: same PIN gate as Downloads.
                        when (val tap = kidsHeaderTap(kidsMode, KidsHeaderDoor.Profile)) {
                            is KidsHeaderTap.PinGate -> {
                                pendingKidsDoor = tap.door
                                exitPinRequested = true
                            }
                            is KidsHeaderTap.Open ->
                                navController.navigateToTabRoot(Screen.Profile.route)
                        }
                    },
                    onPremiumClick = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    // S4(c): the fatal error's "Open Settings" action.
                    onOpenSettingsClick = { navController.navigate(Screen.Settings.PLAIN_ROUTE) { launchSingleTop = true } },
                    heroMax = theme.heroMax,
                    heroAutoplay = theme.heroAutoplay && autoplayPreviews,
                    heroIntervalMs = theme.heroIntervalS * 1_000L,
                    // MX #7 — Kids Lock: the banner's Exit raises the PIN
                    // dialog below; the mode itself rides the ViewModels.
                    kidsMode = kidsMode,
                    scrollToTopTick = homeScrollToTopTick,
                    // Plain banner exit opens no door afterwards.
                    onExitKidsMode = { pendingKidsDoor = null; exitPinRequested = true },
                    // Round 6 motion infra: the shared-transition scopes —
                    // Home's posters animate into Detail's hero on this key.
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                )
            }

            composable(
                route = Screen.Browse.route,
                arguments = listOf(
                    navArgument(Screen.Browse.ARG_TYPE) {
                        type = NavType.StringType
                        defaultValue = "all"
                    },
                    // H10: the sort the rail was ordered by — "" means no
                    // sort, the old behaviour; "trending" is the one sort
                    // Browse reproduces.
                    navArgument(Screen.Browse.ARG_SORT) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
                deepLinks = listOf(
                    androidx.navigation.navDeepLink { uriPattern = Brand.deepLinkUri("browse/{type}") },
                ),
            ) {
                BrowseScreen(
                    onBackClick = safePopBackStack,
                    onFilterClick = { navController.navigate(Screen.Search.createRoute(focusOnEntry = false)) { launchSingleTop = true } },
                    onPostClick = { post -> navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel) },
                )
            }

            composable(route = Screen.Ranking.route) {
                RankingScreen(
                    onBackClick = safePopBackStack,
                    onBrowseType = { type, sort -> navController.navigate(Screen.Browse.createRoute(type, sort)) { launchSingleTop = true } },
                )
            }

            composable(route = Screen.Collection.route) {
                CollectionScreen(
                    onBackClick = safePopBackStack,
                    onBrowseType = { type, sort -> navController.navigate(Screen.Browse.createRoute(type, sort)) { launchSingleTop = true } },
                    onMyListClick = { navController.navigate(Screen.MyList.route) { launchSingleTop = true } },
                )
            }

            composable(
                route = Screen.Network.route,
                arguments = listOf(
                    navArgument(Screen.Network.ARG_NAME) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { backStackEntry ->
                // Navigation percent-decoded the name once already;
                // Network.decode passes it through (see Screen.kt).
                val networkName = Screen.Network.decode(
                    backStackEntry.arguments?.getString(Screen.Network.ARG_NAME).orEmpty(),
                )
                NetworkScreen(
                    networkName = networkName,
                    onBackClick = safePopBackStack,
                    onOpenNetworkTitles = { network ->
                        navController.navigate(Screen.Search.createRoute(network = network)) { launchSingleTop = true }
                    },
                    onRankingClick = { navController.navigate(Screen.Ranking.route) { launchSingleTop = true } },
                    onCollectionsClick = { navController.navigate(Screen.Collection.route) { launchSingleTop = true } },
                )
            }

            composable(
                route = Screen.Search.route,
                arguments = listOf(
                    // An actor tap lands here with the name already filled
                    // in; the plain tab navigates with no argument, so the
                    // default keeps every existing search link working.
                    navArgument(Screen.Search.ARG_QUERY) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    // A facet chip on Home lands here with the filter
                    // already applied; the plain tab navigates with no
                    // argument, so the default keeps it unfiltered.
                    navArgument(Screen.Search.ARG_GENRE) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument(Screen.Search.ARG_INDUSTRY) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    // UI-fix P1-H5: a language chip on Home lands here with
                    // the language already applied.
                    navArgument(Screen.Search.ARG_LANGUAGE) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument(Screen.Search.ARG_NETWORK) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    // P1-2: the Home header glyph lands here with the field
                    // focused; the plain tab navigates with no argument, so
                    // the default keeps it unfocused.
                    navArgument(Screen.Search.ARG_FOCUS) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { backStackEntry ->
                SearchScreen(
                    initialQuery = backStackEntry.arguments?.getString(Screen.Search.ARG_QUERY)?.takeIf { it.isNotBlank() },
                    initialGenre = backStackEntry.arguments?.getString(Screen.Search.ARG_GENRE)?.takeIf { it.isNotBlank() },
                    initialIndustry = backStackEntry.arguments?.getString(Screen.Search.ARG_INDUSTRY)?.takeIf { it.isNotBlank() },
                    initialLanguage = backStackEntry.arguments?.getString(Screen.Search.ARG_LANGUAGE)?.takeIf { it.isNotBlank() },
                    initialNetwork = backStackEntry.arguments?.getString(Screen.Search.ARG_NETWORK)?.takeIf { it.isNotBlank() },
                    focusOnEntry = backStackEntry.arguments?.getString(Screen.Search.ARG_FOCUS) == Screen.Search.FOCUS_ON_ENTRY,
                    kidsMode = kidsMode,
                    onPostClick = { post -> navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel) },
                    onBrowse = { type -> navController.navigate(Screen.Browse.createRoute(type)) { launchSingleTop = true } },
                    onPersonClick = { actor ->
                        if (!kidsMode) navController.navigate(Screen.Actor.createRoute(actor)) { launchSingleTop = true }
                    },
                    // Audit Search #3: the error state offers "Open Settings".
                    onOpenSettings = { navController.navigate(Screen.Settings.PLAIN_ROUTE) { launchSingleTop = true } },
                    onOpenLiveTv = { if (!kidsMode) navController.navigateToTabRoot(Screen.LiveTv.route, Screen.LiveTv.PLAIN_ROUTE) },
                    onPremiumClick = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    onHeaderTab = { f -> headerTab(navController, context, f) },
                    onOpenDownloads = { navController.navigateToTabRoot(Screen.Downloads.route) },
                    onOpenProfile = { navController.navigateToTabRoot(Screen.Profile.route) },
                    onPlayLiveChannel = { streamId, title ->
                        if (!kidsMode) {
                            // Same door as Home: the Live TV route
                            // judges the premium free-channel limit
                            // first, then plays inline or in the
                            // player per the panel switch. Direct-to-
                            // player here bypassed that limit.
                            navController.navigate(Screen.LiveTv.createRoute(streamId)) { launchSingleTop = true }
                        }
                    },
                    // Round 6 motion infra: the shared-transition scopes —
                    // Search's posters animate into Detail's hero on this key.
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    onDownloadDirectUrl = downloadDirectUrl,
                    onPlayDirectUrl = playDirectUrl,
                )
            }

            // Score/ShortDrama dead routes removed: no fake future pages.
            composable(Screen.MyList.route) {
                MyListScreen(
                    // Lane 8 (23 Dec 2026): My List is NOT a bottom-nav
                    // tab (bar = Home/Search/Live/Downloads/Profile) and
                    // its route is not in tabRoutes, so the bar is hidden
                    // here. Passing null left no visible way back — wire
                    // the same pop every other pushed screen gets.
                    onBackClick = safePopBackStack,
                    onPostClick = { post -> navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel) },
                    // Round 6 motion infra: the shared-transition scopes —
                    // My List's posters animate into Detail's hero on this key.
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    onOpenWatchHistory = { navController.navigate(Screen.WatchHistory.route) { launchSingleTop = true } },
                    onHeaderSearch = { navController.navigateToTabRoot(Screen.Search.route, Screen.Search.PLAIN_ROUTE) },
                    onHeaderTab = { f -> headerTab(navController, context, f) },
                    onHeaderLive = { navController.navigateToTabRoot(Screen.LiveTv.route, Screen.LiveTv.PLAIN_ROUTE) },
                    onPremiumClick = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    // L4 (round 2): the brief's "Browse" goes to Home, not
                    // Search — Home is the catalog's front door, and the
                    // empty state's way out should land on it. Same
                    // pop-up block as the bottom-nav Home tab (NAV-4): no
                    // second Home stacked over the list.
                    onBrowseClick = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Batch6: never restore Home (see tab block).
                            restoreState = false
                        }
                    },
                )
            }

            composable(
                route = Screen.LiveTv.route,
                arguments = listOf(
                    navArgument(Screen.LiveTv.ARG_CHANNEL) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { backStackEntry ->
                LiveTvScreen(
                    // Navigation percent-decoded the channel once
                    // already; decodeChannel passes it through.
                    initialStreamId = backStackEntry.arguments
                        ?.getString(Screen.LiveTv.ARG_CHANNEL)
                        ?.let { Screen.LiveTv.decodeChannel(it) },
                    // Live TV is a bottom-bar tab again (23 Dec 2026);
                    // back arrow still returns when entered from Home.
                    onBackClick = if (backStackEntry.arguments?.getString(Screen.LiveTv.ARG_CHANNEL) != null) ({ navController.navigateToTabRoot(Screen.Home.route) }) else null,
                    onPremiumClick = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    onHeaderTab = { f -> headerTab(navController, context, f) },
                    onPlayChannel = { streamId, title ->
                        // The same player route a movie uses, addressed by
                        // the server's opaque stream handle — the player
                        // itself is untouched by Live TV.
                        navController.navigate(Screen.Player.createRoute(streamId, title)) { launchSingleTop = true }
                    },
                )
            }

            composable(
                route = Screen.Settings.route,
                arguments = listOf(
                    // Settings review (Nov 2026, D2): Help's Contact row
                    // lands here with scrollTo=contact, so the contact card
                    // is already in view. The plain tab navigates with no
                    // argument, so the default keeps it at the top.
                    navArgument(Screen.Settings.ARG_SCROLL_TO) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { backStackEntry ->
                // MX #7 — Kids Lock: Settings in kids mode opens only behind
                // the PIN, and the gate renders over an EMPTY screen — the
                // Settings content itself never composes behind the dialog,
                // so nothing (account, downloads, VIP) leaks through the dim.
                if (kidsMode && !adultUnlocked) {
                    KidsPinGateDialog(
                        title = "Enter PIN",
                        subtitle = "Settings is locked in Kids Mode.",
                        viewModel = kidsLockViewModel,
                        verify = { pin -> kidsLockViewModel.verifyPin(pin) },
                        onSuccess = { adultUnlocked = true },
                        onDismiss = safePopBackStack,
                    )
                } else {
                    SettingsScreen(
                    features = features,
                    // P0-1: Settings is a push destination from the Profile
                    // hub now, not a tab — it needs a way back.
                    onBackClick = safePopBackStack,
                    onOpenDownloads = {
                        // 3694: Downloads is a tab — open it as the tab
                        // root, never pushed on Detail/Season/Settings
                        // (a pushed Downloads poisoned tab restore).
                        navController.navigateToTabRoot(Screen.Downloads.route)
                    },
                    onOpenVipUpgrade = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    onOpenRegionChoice = { navController.navigate(Screen.Region.route) { launchSingleTop = true } },
                    onOpenDashboard = { navController.navigate(Screen.Dashboard.route) { launchSingleTop = true } },
                    onOpenProfile = { navController.navigateToTabRoot(Screen.Profile.route) },
                    onOpenHelp = { navController.navigate(Screen.Help.route) { launchSingleTop = true } },
                    onOpenLanguages = { navController.navigate(Screen.Languages.route) { launchSingleTop = true } },
                    onOpenWatchHistory = { navController.navigate(Screen.WatchHistory.route) { launchSingleTop = true } },
                    onOpenDiagnostics = {
                        navController.navigate(Screen.HostDebug.route) { launchSingleTop = true }
                    },
                    showDiagnostics = com.raddstream.app.diagnostics.HostDebugGate.ENABLED,
                    scrollToContact = backStackEntry.arguments?.getString(Screen.Settings.ARG_SCROLL_TO) == Screen.Settings.SCROLL_TO_CONTACT,
                    scrollToKidsLock = backStackEntry.arguments?.getString(Screen.Settings.ARG_SCROLL_TO) == Screen.Settings.SCROLL_TO_KIDS_LOCK,
                    )
                }
            }

            composable(Screen.HostDebug.route) {
                // Internal only: disabled gate = route renders nothing.
                if (com.raddstream.app.diagnostics.HostDebugGate.ENABLED) {
                    HostDebugScreen(onBackClick = safePopBackStack)
                }
            }

            // Sample field-test harness deleted 30 Dec 2026 (zero-sample
            // rule): no Resolve/Press routes in any build.
            // Owner 28 Dec 2026: diagnostics destination removed with
            // the debug script runner; no destination registered.

            composable(Screen.Help.route) {
                HelpScreen(
                    onBackClick = safePopBackStack,
                    // Settings review (Nov 2026, D2): the Contact row sends
                    // the viewer to the contact card in Settings with it
                    // already in view — not to the top of the screen.
                    onContactClick = {
                        // Pop any Settings already in the stack (and Help
                        // above it) inclusively, then push a fresh one:
                        // launchSingleTop alone would keep the old entry's
                        // absent scrollTo arg and never scroll to Contact,
                        // while a plain push stacks a second Settings.
                        // With no Settings in the stack (Help via Profile)
                        // the pop is a no-op and the fresh entry still
                        // lands; launchSingleTop stops a double-tap
                        // stacking a copy on top (speed audit P0-1).
                        navController.navigate(Screen.Settings.createRoute(Screen.Settings.SCROLL_TO_CONTACT)) {
                            launchSingleTop = true
                            popUpTo(Screen.Settings.route) { inclusive = true }
                        }
                    },
                )
            }

            composable(Screen.Languages.route) {
                LanguagesScreen(onBackClick = safePopBackStack)
            }

            composable(Screen.WatchHistory.route) {
                WatchHistoryScreen(
                    onBackClick = safePopBackStack,
                    // A negative postId is the v2 work sentinel (-workId)
                    // stored when the detail had no v1 post id.
                    onPostClick = { postId ->
                        val route = if (postId < 0) {
                            Screen.Detail.createRouteForWork(-postId.toLong())
                        } else {
                            Screen.Detail.createRoute(postId)
                        }
                        // Full-identity singleTop, as everywhere a
                        // Detail opens: reuse only the exact entry
                        // this tap names.
                        navController.navigate(route) {
                            launchSingleTop = shouldSingleTopDetail(
                                currentRoute = navController.currentBackStackEntry?.destination?.route,
                                current = navController.currentBackStackEntry.detailRouteIdentity(),
                                target = if (postId < 0) {
                                    DetailRouteIdentity(postId = 0, workId = -postId.toLong())
                                } else {
                                    DetailRouteIdentity(postId = postId, workId = -1L)
                                },
                            )
                        }
                    },
                )
            }

            composable(Screen.VipUpgrade.route) {
                VipUpgradeScreen(
                    onBackClick = safePopBackStack,
                )
            }

            // Session 123: the account screens — the dashboard that answers
            // "where do I stand?" and the profile. The dashboard is a push
            // destination (Settings, Profile and VIP link here); the profile
            // is the hub tab since P0-1, so it shows no back arrow when it
            // is reached as a tab and keeps it when pushed from Settings
            // or Dashboard.
            composable(Screen.Dashboard.route) {
                DashboardScreen(
                    onBackClick = safePopBackStack,
                    onOpenProfile = { navController.navigateToTabRoot(Screen.Profile.route) },
                    onOpenVipUpgrade = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    // Screenshot pass 2, issue 10 (30 Nov 2026): the
                    // Dashboard's My List section needs out to the full
                    // list, into a saved title, and — when the list is
                    // empty — to the catalog. Browse goes to Home, the
                    // same pop-up block My List's own empty state uses.
                    onOpenMyList = { navController.navigate(Screen.MyList.route) { launchSingleTop = true } },
                    onPostClick = { post -> navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel) },
                    onBrowseClick = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Batch6: never restore Home (see tab block).
                            restoreState = false
                        }
                    },
                    // Screenshot pass 3, issue 10 (30 Nov 2026): the
                    // Library section's doors. Downloads is a tab — the
                    // same pop-up block as a bottom-bar tap, so the tab
                    // is selected and no second Downloads stacks.
                    // Watch History is a push, as everywhere else.
                    onOpenDownloads = {
                        navController.navigateToTabRoot(Screen.Downloads.route)
                    },
                    onOpenWatchHistory = { navController.navigate(Screen.WatchHistory.route) { launchSingleTop = true } },
                )
            }

            composable(Screen.Profile.route) {
                // P0-1: a tab tap pops to Home first, so a Profile reached
                // as a tab has Home underneath it; pushed from Settings or
                // Dashboard it has that screen underneath. The hub shows
                // no back arrow as a tab root.
                val isTab = navController.previousBackStackEntry?.destination?.route == Screen.Home.route
                ProfileScreen(
                    onHeaderSearch = { navController.navigateToTabRoot(Screen.Search.route, Screen.Search.PLAIN_ROUTE) },
                    onHeaderTab = { f -> headerTab(navController, context, f) },
                    onHeaderLive = { navController.navigateToTabRoot(Screen.LiveTv.route, Screen.LiveTv.PLAIN_ROUTE) },
                    // APK4761: Profile back (arrow + system) = Home.
                    onBackClick = { navController.navigateToTabRoot(Screen.Home.route) },
                    onOpenDashboard = { navController.navigate(Screen.Dashboard.route) { launchSingleTop = true } },
                    onOpenVipUpgrade = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    onOpenDownloads = {
                        // The hub's Downloads row switches to the Downloads
                        // tab — the same block as a bottom-bar tap, so the
                        // tab is selected and no second Downloads stacks.
                        navController.navigateToTabRoot(Screen.Downloads.route)
                    },
                    // Audit Q12 (Dec 2026): the hub's My List row opens the
                    // full list — the same destination the Dashboard's My
                    // List door already navigates to.
                    onOpenMyList = { navController.navigate(Screen.MyList.route) { launchSingleTop = true } },
                    onOpenWatchHistory = { navController.navigate(Screen.WatchHistory.route) { launchSingleTop = true } },
                    onOpenSettings = { navController.navigate(Screen.Settings.PLAIN_ROUTE) { launchSingleTop = true } },
                    onOpenHelp = { navController.navigate(Screen.Help.route) { launchSingleTop = true } },
                    // Kids Lock lives in Settings (its card is in the
                    // Playback group); the hub row opens Settings, where
                    // the PIN flow already is — and lands on the card
                    // itself (ST-5), not the top of the screen.
                    onOpenKidsLock = { navController.navigate(Screen.Settings.createRoute(Screen.Settings.SCROLL_TO_KIDS_LOCK)) { launchSingleTop = true } },
                    // Audit Q13 (Dec 2026): the hub's Browse Titles row
                    // switches to the Home tab — the same block as the
                    // Downloads row, so the tab is selected and no second
                    // Home stacks.
                    onOpenBrowseTitles = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Batch6: never restore Home (see tab block).
                            restoreState = false
                        }
                    },
                    onOpenScriptRunner = {
                        if (DiagnosticsBus.isEnabled()) {
                            Unit
                        }
                    },
                    showScriptRunner = false,
                    isTab = isTab,
                    kidsMode = kidsMode,
                )
            }

            composable(Screen.Downloads.route) {
                DownloadsScreen(
                    onHeaderSearch = { navController.navigateToTabRoot(Screen.Search.route, Screen.Search.PLAIN_ROUTE) },
                    onHeaderTab = { f -> headerTab(navController, context, f) },
                    onHeaderLive = { navController.navigateToTabRoot(Screen.LiveTv.route, Screen.LiveTv.PLAIN_ROUTE) },
                    onBackClick = safePopBackStack,
                    // 3834: tab root (Home underneath) shows no back
                    // arrow; a pushed Downloads still does.
                    showBack = navController.previousBackStackEntry
                        ?.destination?.route != Screen.Home.route,
                    onPlay = { item ->
                        item.streamHandle?.let {
                            navController.navigate(Screen.Player.createRoute(it, item.title)) {
                                launchSingleTop = true
                            }
                        }
                    },
                    onPlayLocal = { uri, title ->
                        navController.navigate(Screen.PlayerLocal.createRoute(uri, title)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenLocalFiles = { navController.navigate(Screen.LocalFiles.route) { launchSingleTop = true } },
                    // Phase 4 (Downloads #4/#14): a gated keep offers the
                    // VIP upgrade; the empty state's action goes to Search.
                    onOpenVipUpgrade = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    onBrowseClick = { navController.navigateToTabRoot(Screen.Search.route, Screen.Search.PLAIN_ROUTE) },
                )
            }

            composable(Screen.LocalFiles.route) {
                LocalFilesScreen(
                    onBackClick = safePopBackStack,
                    onPlayLocal = { uri, title ->
                        navController.navigate(Screen.PlayerLocal.createRoute(uri, title)) {
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(
                route = Screen.Detail.route,
                arguments = listOf(
                    navArgument(Screen.Detail.ARG_POST_ID) { type = NavType.IntType },
                    // Phase 7 (M1): the v2 work id — a default of -1 keeps every
                    // existing detail link (deep links included) working.
                    navArgument(Screen.Detail.ARG_WORK_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    // Session 121 (P-26): the hero's Watch Now opens the title and starts
                    // it — an optional flag, so every existing detail link still works.
                    navArgument(Screen.Detail.ARG_AUTOPLAY) {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    // Season-search: 0 keeps every existing detail
                    // link (deep links included) opening as before.
                    navArgument(Screen.Detail.ARG_OPEN_SEASON) {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    // Language poster: "" keeps every existing detail
                    // link opening with the viewer's own preference.
                    navArgument(Screen.Detail.ARG_OPEN_AUDIO) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
                deepLinks = listOf(
                    androidx.navigation.navDeepLink { uriPattern = Brand.deepLinkUri("detail/{postId}") },
                ),
            ) { backStackEntry ->
                // Deferred player: browsing this Detail creates NO
                // PlayerViewModel. Every Detail entry used to create
                // a live one (controller bind, 200 ms ticker, sleep
                // timer, ~25 collectors), and stacked Details fought
                // over the one shared player. The ViewModel is
                // created only when a Play event asks for it;
                // rememberSaveable keeps that across return/process
                // death once playback has started here.
                var playerRequested by rememberSaveable { mutableStateOf(false) }
                val detailPlayerViewModel = if (playerRequested) {
                    hiltViewModel<PlayerViewModel>(backStackEntry)
                } else {
                    null
                }
                // Stable slot identity for Detail: inserting the
                // deferred ViewModel above on first Play must not
                // shift Detail's position-based saveable keys and
                // reset its held Play event / started flags
                // (filesunny be1440b first-tap no-start).
                androidx.compose.runtime.key(backStackEntry.id) {
                DetailScreen(
                    // Home fix (Nov 2026): direct play — the rail tile's
                    // play button opens Detail with autoplay, so the tap
                    // starts the title once the layout has loaded. Every
                    // other route leaves it false (the hero's Watch Now
                    // and the shuffle land on the two buttons).
                    autoplay = backStackEntry.arguments?.getBoolean(Screen.Detail.ARG_AUTOPLAY) ?: false,
                    // Revyl: Detail back pops to its opener
                    // (Search kept); Home only for a deep link
                    // with nothing beneath. System Back already
                    // popped — arrow and system now agree.
                    onBackClick = {
                        when (detailBackAction(
                            navController.previousBackStackEntry != null,
                        )) {
                            DetailBackAction.Pop ->
                                if (!navController.popBackStack()) {
                                    navController.navigateToTabRoot(Screen.Home.route)
                                }
                            DetailBackAction.Home ->
                                navController.navigateToTabRoot(Screen.Home.route)
                        }
                    },
                    onPlayStream = { streamId, title, audio ->
                        navController.navigate(
                            Screen.Player.createRoute(streamId, title, audio.orEmpty()),
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenProviderPage = { streamId, title ->
                        navController.navigate(Screen.Embed.createRoute(streamId, title)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenDownloads = {
                        // 3843: from Detail/Season, Downloads is pushed so
                        // Back returns to this title; bottom-tab entry
                        // still opens the tab root.
                        navController.navigate(Screen.Downloads.route) {
                            launchSingleTop = true
                        }
                    },
                    // 2-button detail (Nov 2026): play a file already on
                    // this device ("✓ Downloaded" on the Download button).
                    onPlayLocal = { uri, title, startMs ->
                        navController.navigate(Screen.PlayerLocal.createRoute(uri, title, startMs)) {
                            launchSingleTop = true
                        }
                    },
                    // Detail redesign (Nov 2026): a season row opens the
                    // season's own sub-page. The work id rides along for
                    // a v2 row, exactly as on this route.
                    onOpenSeason = { season ->
                        val postId = backStackEntry.arguments?.getInt(Screen.Detail.ARG_POST_ID) ?: 0
                        val workId = backStackEntry.arguments?.getLong(Screen.Detail.ARG_WORK_ID) ?: -1L
                        val route = if (workId != -1L) {
                            Screen.DetailSeason.createRouteForWork(workId, season)
                        } else {
                            Screen.DetailSeason.createRoute(postId, season, workId)
                        }
                        navController.navigate(route) {
                            launchSingleTop = shouldSingleTopDetailSeason(
                                currentRoute = navController.currentBackStackEntry?.destination?.route,
                                currentPostId = navController.currentBackStackEntry?.arguments
                                    ?.getInt(Screen.DetailSeason.ARG_POST_ID) ?: 0,
                                currentWorkId = navController.currentBackStackEntry?.arguments
                                    ?.getLong(Screen.DetailSeason.ARG_WORK_ID) ?: -1L,
                                currentSeason = navController.currentBackStackEntry?.arguments
                                    ?.getInt(Screen.DetailSeason.ARG_SEASON) ?: 0,
                                targetPostId = postId,
                                targetWorkId = workId,
                                targetSeason = season,
                            )
                        }
                    },
                    onActorClick = { actor ->
                        navController.navigate(Screen.Actor.createRoute(actor)) { launchSingleTop = true }
                    },
                    onGenreClick = { genre ->
                        navController.navigate(Screen.Search.createRoute(genre = genre)) { launchSingleTop = true }
                    },
                    onPostClick = { similar -> navController.navigateToPost(similar, posterPrefetch = posterPrefetchViewModel) },
                    // Inline/expanded player post-play tile: the same
                    // stored-id door as the fullscreen player (a v2
                    // tile's negative id routes by work id). It was
                    // unwired here, so the tile tap did nothing.
                    onPlayerOpenPost = { postId ->
                        navController.navigate(detailRouteForStoredPostId(postId)) {
                            launchSingleTop = shouldSingleTopDetail(
                                currentRoute = navController.currentBackStackEntry?.destination?.route,
                                current = navController.currentBackStackEntry.detailRouteIdentity(),
                                target = detailIdentityForStoredPostId(postId),
                            )
                        }
                    },
                    onOpenLanguages = { navController.navigate(Screen.Languages.route) { launchSingleTop = true } },
                    onOpenVipUpgrade = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    // Round 6 motion infra: the shared-transition scopes —
                    // the hero carries the same poster key as its source.
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = this,
                    playerViewModel = detailPlayerViewModel,
                    onPlayerViewModelNeeded = { playerRequested = true },
                )
                }
            }

            /**
             * P2 cast (Nov 2026): one actor's page — photo + bio (TMDb)
             * and their movies & TV on this server. The ViewModel reads
             * the name from the nav argument itself, so the screen takes
             * no name parameter. Search stays the fallback behind the
             * screen's own "See all in Search" button.
             */
            composable(
                route = Screen.Actor.route,
                arguments = listOf(
                    navArgument(Screen.Actor.ARG_NAME) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) {
                ActorScreen(
                    kidsMode = kidsMode,
                    onBackClick = safePopBackStack,
                    onPostClick = { post -> navController.navigateToPost(post, posterPrefetch = posterPrefetchViewModel) },
                    onOpenSearch = { query ->
                        navController.navigate(Screen.Search.createRoute(query)) { launchSingleTop = true }
                    },
                    onPersonClick = { actor ->
                        navController.navigate(Screen.Actor.createRoute(actor)) { launchSingleTop = true }
                    },
                )
            }

            /**
             * Detail redesign (Nov 2026): one season's episodes, as plain
             * numbered tiles. The page shares Detail's ViewModel through
             * the parent back-stack entry — same layout, same progress,
             * same Kids Lock filtering, no refetch. A season the layout
             * does not carry reads as "not available" on the page itself.
             */
            composable(
                route = Screen.DetailSeason.route,
                arguments = listOf(
                    navArgument(Screen.DetailSeason.ARG_POST_ID) { type = NavType.IntType },
                    navArgument(Screen.DetailSeason.ARG_SEASON) { type = NavType.IntType },
                    navArgument(Screen.DetailSeason.ARG_WORK_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                ),
            ) { backStackEntry ->
                val parentEntry = remember(backStackEntry) {
                    navController.getBackStackEntry(Screen.Detail.route)
                }
                val seasonNumber = backStackEntry.arguments?.getInt(Screen.DetailSeason.ARG_SEASON) ?: 1
                SeasonScreen(
                    seasonNumber = seasonNumber,
                    onBackClick = safePopBackStack,
                    onOpenVipUpgrade = { navController.navigate(Screen.VipUpgrade.route) { launchSingleTop = true } },
                    onPlayStream = { streamId, title, audio ->
                        navController.navigate(
                            Screen.Player.createRoute(streamId, title, audio.orEmpty()),
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenProviderPage = { streamId, title ->
                        navController.navigate(Screen.Embed.createRoute(streamId, title)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenDownloads = {
                        // 3843: from Detail/Season, Downloads is pushed so
                        // Back returns to this title; bottom-tab entry
                        // still opens the tab root.
                        navController.navigate(Screen.Downloads.route) {
                            launchSingleTop = true
                        }
                    },
                    // 2-button detail (Nov 2026): play a file already on
                    // this device ("✓ Downloaded" on the Download button).
                    onPlayLocal = { uri, title, startMs ->
                        navController.navigate(Screen.PlayerLocal.createRoute(uri, title, startMs)) {
                            launchSingleTop = true
                        }
                    },
                    // 2-button detail (Nov 2026): jump to another season
                    // of this title, from its chips. The post/work ids
                    // ride this entry's own arguments.
                    onOpenSeason = { season ->
                        val postId = backStackEntry.arguments?.getInt(Screen.DetailSeason.ARG_POST_ID) ?: 0
                        val workId = backStackEntry.arguments?.getLong(Screen.DetailSeason.ARG_WORK_ID) ?: -1L
                        val route = if (workId != -1L) {
                            Screen.DetailSeason.createRouteForWork(workId, season)
                        } else {
                            Screen.DetailSeason.createRoute(postId, season, workId)
                        }
                        // Another season pushes fresh; only the
                        // season already showing is single-top.
                        navController.navigate(route) {
                            launchSingleTop = shouldSingleTopDetailSeason(
                                currentRoute = navController.currentBackStackEntry?.destination?.route,
                                currentPostId = navController.currentBackStackEntry?.arguments
                                    ?.getInt(Screen.DetailSeason.ARG_POST_ID) ?: 0,
                                currentWorkId = navController.currentBackStackEntry?.arguments
                                    ?.getLong(Screen.DetailSeason.ARG_WORK_ID) ?: -1L,
                                currentSeason = navController.currentBackStackEntry?.arguments
                                    ?.getInt(Screen.DetailSeason.ARG_SEASON) ?: 0,
                                targetPostId = postId,
                                targetWorkId = workId,
                                targetSeason = season,
                            )
                        }
                    },
                    viewModel = hiltViewModel(parentEntry),
                )
            }

            composable(
                route = Screen.Player.route,
                arguments = listOf(
                    navArgument(Screen.Player.ARG_STREAM_ID) { type = NavType.StringType },
                    navArgument(Screen.Player.ARG_TITLE) { type = NavType.StringType },
                    navArgument(Screen.Player.ARG_AUDIO) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
                // No navDeepLink pattern here on purpose: a stream
                // link must pass the premium Live TV gate in the
                // deepLinkRequest effect above, and a pattern on this
                // destination let Navigation open the player directly,
                // bypassing that judge (and the kids gate had to
                // re-check for the same reason).
            ) { backStackEntry ->
                // Navigation percent-decoded these path arguments
                // once already; decodeStreamId/decodeTitle pass them
                // through (a second decode mangled '+' and "%20").
                val streamId = Screen.Player.decodeStreamId(
                    backStackEntry.arguments?.getString(Screen.Player.ARG_STREAM_ID) ?: "",
                )
                val title = Screen.Player.decodeTitle(
                    backStackEntry.arguments?.getString(Screen.Player.ARG_TITLE) ?: "",
                )
                val detailAudio = backStackEntry.arguments
                    ?.getString(Screen.Player.ARG_AUDIO).orEmpty()
                // Kids Lock: the player destination also matches the
                // radd://stream deep link directly, bypassing the
                // deepLinkRequest gate above. In kids mode only a
                // vetted Detail/Season may hand over to the player;
                // any other entry (deep link, restored stack) pops
                // home without composing the player at all.
                val previousRoute = navController.previousBackStackEntry?.destination?.route
                if (kidsMode && !kidsPlayerEntryAllowed(previousRoute)) {
                    LaunchedEffect(Unit) {
                        navController.popBackStack(Screen.Home.route, false)
                    }
                    return@composable
                }

                PlayerScreen(
                    streamId = streamId,
                    title = title,
                    detailAudioLanguage = detailAudio.takeIf { it.isNotBlank() },
                    onBackClick = {
                        if (shouldPopPlayerBack(navController.currentDestination?.route)) {
                            navController.popBackStack()
                        }
                    },
                    onPlayNextEpisode = { _, nextPostId, season, episode ->
                        if (nextPostId != null && nextPostId > 0) {
                            // The entry under the player is the top
                            // once it pops: reuse it only if it is
                            // exactly this Detail, else push fresh.
                            navController.navigate(Screen.Detail.createRoute(nextPostId)) {
                                launchSingleTop = shouldSingleTopDetail(
                                    currentRoute = navController.previousBackStackEntry?.destination?.route,
                                    current = navController.previousBackStackEntry.detailRouteIdentity(),
                                    target = DetailRouteIdentity(postId = nextPostId, workId = -1L),
                                )
                                popUpTo(Screen.Player.route) { inclusive = true }
                            }
                        }
                    },
                    // REA #1: a post-play preview tile was tapped — open that
                    // title's Detail, leaving the player behind exactly as
                    // the next-episode advance does.
                    onOpenPost = { postId ->
                        // A v2 related row's id is the negative work
                        // sentinel — route by work id, never as a post.
                        navController.navigate(detailRouteForStoredPostId(postId)) {
                            launchSingleTop = shouldSingleTopDetail(
                                currentRoute = navController.previousBackStackEntry?.destination?.route,
                                current = navController.previousBackStackEntry.detailRouteIdentity(),
                                target = detailIdentityForStoredPostId(postId),
                            )
                            popUpTo(Screen.Player.route) { inclusive = true }
                        }
                    },
                    // REA #4: the give-up card's "Play Something" — the
                    // shuffle's pick, opened on its two buttons and leaving
                    // the dead player behind, exactly as a post-play tile
                    // does. Back from that Detail never drops the viewer
                    // back into the failed player.
                    onPlaySomethingClick = { post ->
                        // Team C: seed cached poster/title/Play like
                        // every other post entry — this path skipped
                        // prefetch and Detail opened skeleton-blank.
                        posterPrefetchViewModel.prefetch(post)
                        // The pick's own season/audio ride the
                        // route, exactly as navigateToPost carries
                        // them — a season/language card must not
                        // land on the plain family Detail.
                        val openSeason = post.openSeasonEffective ?: 0
                        val openAudio = post.openAudioEffective.orEmpty()
                        val route = if ((post.workId ?: 0L) > 0L) {
                            Screen.Detail.createRouteForWork(
                                (post.workId ?: 0L), openSeason = openSeason, openAudio = openAudio,
                            )
                        } else {
                            Screen.Detail.createRoute(
                                post.id, openSeason = openSeason, openAudio = openAudio,
                            )
                        }
                        navController.navigate(route) {
                            launchSingleTop = shouldSingleTopDetail(
                                currentRoute = navController.previousBackStackEntry?.destination?.route,
                                current = navController.previousBackStackEntry.detailRouteIdentity(),
                                target = DetailRouteIdentity(
                                    postId = if ((post.workId ?: 0L) > 0L) 0 else post.id,
                                    workId = post.workId?.takeIf { it > 0L } ?: -1L,
                                    openSeason = openSeason,
                                    openAudio = openAudio,
                                ),
                            )
                            popUpTo(Screen.Player.route) { inclusive = true }
                        }
                    },
                    // SC §3: an actor tapped on the pause strip opens their page,
                    // the same route the detail screen's cast row takes.
                    onActorClick = { actor ->
                        navController.navigate(Screen.Actor.createRoute(actor)) {
                            launchSingleTop = true
                        }
                    },
                    // NAV-4: the expired-link card's way home. It must clear
                    // the dead player (and the detail under it) instead of
                    // stacking a second Home over them: without the pop-up,
                    // Back from that Home dropped the viewer straight back
                    // into the failed player, which reads as Home not
                    // working at all. Same block as the bottom-nav Home tab.
                    onHomeClick = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Batch6: never restore Home (see tab block).
                            restoreState = false
                        }
                    },
                )
            }

            /**
             * The provider's own page, for a link the server says is a page and not a file. The
             * route carries the OPAQUE HANDLE only — see [Screen.Embed] for why an address never
             * belongs in a back stack, and `EmbedWebViewScreen` for what this screen does not do.
             */
            composable(
                route = Screen.Embed.route,
                arguments = listOf(
                    navArgument(Screen.Embed.ARG_STREAM_ID) { type = NavType.StringType },
                    navArgument(Screen.Embed.ARG_TITLE) { type = NavType.StringType },
                ),
            ) {
                EmbedWebViewScreen(onBack = safePopBackStack)
            }

            composable(
                route = Screen.PlayerLocal.route,
                arguments = listOf(
                    navArgument(Screen.PlayerLocal.ARG_URI) { type = NavType.StringType },
                    navArgument(Screen.PlayerLocal.ARG_TITLE) { type = NavType.StringType },
                    navArgument(Screen.PlayerLocal.ARG_START_MS) {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                ),
            ) { backStackEntry ->
                val localUri = Screen.PlayerLocal.decode(
                    backStackEntry.arguments?.getString(Screen.PlayerLocal.ARG_URI).orEmpty(),
                )
                val title = Screen.PlayerLocal.decode(
                    backStackEntry.arguments?.getString(Screen.PlayerLocal.ARG_TITLE).orEmpty(),
                )
                // Reverse reuse (8 Dec 2026): the position a Play tap must resume from.
                val startMs = backStackEntry.arguments?.getLong(Screen.PlayerLocal.ARG_START_MS) ?: 0L
                PlayerScreen(
                    streamId = "",
                    title = title,
                    localUri = localUri,
                    startMs = startMs,
                    onBackClick = {
                        if (shouldPopPlayerBack(navController.currentDestination?.route)) {
                            navController.popBackStack()
                        }
                    },
                )
            }

            // NAV-5: the catch-all for a deep link that parsed to nothing.
            composable(route = Screen.DeadLink.route) {
                DeadLinkScreen(
                    // Same as the player card's way home (NAV-4): clear the
                    // dead-link screen instead of stacking a second Home
                    // over it, or Back from Home returns to the dead link.
                    onHomeClick = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Batch6: never restore Home (see tab block).
                            restoreState = false
                        }
                    },
                )
            }
        }
        }
        }

        // MX #7 — Kids Lock: the exit PIN, raised by the Home banner or
        // a kids header door (Downloads/Profile). It sits above the
        // NavHost, so it opens wherever the banner is, and dismissing it
        // leaves kids mode exactly where it was.
        if (exitPinRequested) {
            KidsPinGateDialog(
                title = "Enter PIN",
                subtitle = "Kids Mode is on — enter the PIN to exit.",
                viewModel = kidsLockViewModel,
                verify = { pin -> kidsLockViewModel.exitKidsMode(pin) },
                // Success: kids mode flips off and any pending header
                // door opens from the effect above. Cancel: the door
                // is forgotten and kids mode stays exactly as it was.
                onSuccess = { exitPinRequested = false },
                onDismiss = { exitPinRequested = false; pendingKidsDoor = null },
            )
        }
    }
}

/**
 * MX #7 — Kids Lock: one PIN gate for both doors that need it — opening
 * Settings in kids mode and exiting kids mode from the Home banner. The
 * dialog owns the error line and the lockout countdown (from the VM's
 * remaining milliseconds); the caller only supplies the check ([verify])
 * and what a right PIN unlocks ([onSuccess]). A wrong PIN leaves the
 * dialog open with its message; the throttle lives in the ViewModel, so
 * five wrong tries lock the pad for 30 seconds.
 */
@Composable
private fun KidsPinGateDialog(
    title: String,
    subtitle: String,
    viewModel: KidsLockViewModel,
    verify: suspend (String) -> KidsPinOutcome,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    var forgotPin by remember { mutableStateOf(false) }
    var pinWasReset by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (forgotPin) {
        // Forgot PIN: account-code recovery. Cancel and a finished
        // reset both return HERE, to the locked pad — recovery never
        // unlocks Settings or exits Kids Mode by itself.
        KidsForgotPinDialog(
            viewModel = viewModel,
            onPinReset = {
                forgotPin = false
                pinWasReset = true
                error = null
            },
            onDismiss = { forgotPin = false },
        )
        return
    }
    PinPadDialog(
        title = title,
        subtitle = if (pinWasReset) "PIN changed — enter the new PIN." else subtitle,
        error = error,
        lockedOutSeconds = (viewModel.lockoutRemainingMs() / 1_000).toInt(),
        onPinComplete = { pin ->
            scope.launch {
                when (verify(pin)) {
                    KidsPinOutcome.Success -> onSuccess()
                    KidsPinOutcome.WrongPin -> error = "Wrong PIN — try again"
                    KidsPinOutcome.WrongRecoveryCode -> error = "Wrong PIN — try again"
                    KidsPinOutcome.InvalidFormat -> error = "Enter all 4 digits"
                    KidsPinOutcome.Mismatch -> error = "Wrong PIN — try again"
                    // LockedOut clears the error — the dialog's own
                    // countdown line (from lockedOutSeconds above) says it.
                    KidsPinOutcome.LockedOut -> error = null
                }
            }
        },
        onDismiss = onDismiss,
        onForgotPin = { forgotPin = true; error = null },
    )
}
