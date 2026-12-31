package com.raddstream.app.ui.screens

import com.raddstream.app.diagnostics.DiagnosticsBus

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.BuildConfig
import com.raddstream.app.player.recipe.DebugForceFail
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.RegionChoices
import com.raddstream.app.data.RemoteFeatures
import com.raddstream.app.data.downloads.DOWNLOADS_FOR_YOU_CAP_OPTIONS_GB
import com.raddstream.app.network.models.DEFAULT_DISCLAIMER_EMAIL
import com.raddstream.app.player.AudioBoost
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.AudioBoostUi
import com.raddstream.app.player.QualityOption
import com.raddstream.app.share.LanShareStatus
import com.raddstream.app.ui.components.AuroraBackground
import com.raddstream.app.ui.components.KidsForgotPinDialog
import com.raddstream.app.ui.components.PinPadDialog
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.RaddTextSelection
import com.raddstream.app.ui.components.RaddDialogTitle
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.theme.RaddChipBorderSoft
import com.raddstream.app.ui.theme.RaddCoral400
import com.raddstream.app.ui.theme.RaddTextFamily
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.AccountCardCopy
import com.raddstream.app.viewmodel.AccountUiState
import com.raddstream.app.viewmodel.ImageQuality
import com.raddstream.app.viewmodel.KeepTtl
import com.raddstream.app.viewmodel.KidsLockViewModel
import com.raddstream.app.viewmodel.KidsPinOutcome
import com.raddstream.app.viewmodel.MembershipCardCopy
import com.raddstream.app.viewmodel.SettingsUiState
import com.raddstream.app.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The subtitle chips, in the order the row shows them. Readable by the region test, which
 * pins that a card can only ever seed a word this row can actually display.
 * F23 (Batch B): Kannada joins the list, matching the audio list — the subtitle row had
 * every other South Indian language but this one. */
internal val subtitleOptions = listOf("Off", "English", "Hindi", "Urdu", "Tamil", "Telugu", "Kannada")

/**
 * Robo run 5: the M3 default disabled button text (onSurface at 38%) reads
 * 2.98:1 on the dark fill — under the 4.5:1 floor. The two buttons that can
 * sit disabled on this screen ("Save" with no catalog typed,
 * "Sign in" with no code typed) brighten their disabled text to onSurface at
 * this alpha, which clears 4.5:1 against the disabled fill (≈5.7:1, pinned
 * by DisabledButtonContrastTest) while the washed-out fill still reads as
 * disabled. Internal so that test can read the same value the buttons use.
 */
internal const val DisabledButtonContentAlpha = 0.65f

/**
 * Settings review (Gemini 5.5/10, 2026-11-16): the screen's text roles.
 * Round 2 (ST4) splits the old single 12sp Medium rung in two: group
 * titles — the section headings — are 16sp SemiBold (M3 titleMedium
 * 16/24); sub-section and in-card row titles — card titles,
 * [PreferenceRowTitle] — are 14sp Medium (M3 titleSmall 14/20).
 * Helpers stay 12sp Regular at 16sp line-height (the M3
 * bodySmall/labelSmall 12/16 pair). All three go through brandSp so
 * typography.scale still reaches them. A4-F7: 13sp/18sp → 12sp/16sp —
 * 13 and 18 are off the M3 scale (Type.kt).
 * Internal so the round-2 test can pin the scale directly.
 * P2-10 (26 Nov 2026): the helper colour is the scheme's onSurfaceVariant,
 * not a fixed paint — the old fixed #A3ABA8 measured 1.75:1 on the light
 * card fill and was unreadable in light mode. onSurfaceVariant is 8.62:1
 * dark / 5.79:1 light on surfaceContainer (P1-14 flat cards; was 6.54:1 /
 * 5.09:1 on the retired surfaceContainerHighest card fill).
 */
internal val settingsGroupTitleStyle = TextStyle(
    fontFamily = RaddTextFamily,
    fontWeight = FontWeight.Bold,
    fontSize = brandSp(14),
    lineHeight = brandSp(20),
)

/** In-card row titles and card titles — 14sp Medium, M3 titleSmall 14/20. */
internal val settingsRowTitleStyle = TextStyle(
    fontFamily = RaddTextFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = brandSp(15),
    lineHeight = brandSp(19),
)

@Composable
internal fun settingsHelperStyle(): TextStyle = TextStyle(
    fontFamily = RaddTextFamily,
    fontWeight = FontWeight.Normal,
    fontSize = brandSp(12),
    lineHeight = brandSp(16),
    // P2-10: scheme role, not a fixed paint — see the comment above.
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * ST2 (round 2): the entrance stagger between groups — each group fades +
 * slides in [SettingsGroupStaggerMs] after the previous one. Named, not an
 * inline literal, so the round-3 test can pin the value directly.
 * Internal for the same reason as the type styles above.
 */
internal const val SettingsGroupStaggerMs = 0L

/**
 * ST5: the search match — a card matches when the query is blank (everything
 * shows) or when every word of the query appears in the card's title or
 * keywords, case-insensitively. One function so the group headers and the
 * cards read the same answer, and the no-results state trusts it too.
 */
internal fun settingsQueryMatches(query: String, titleAndKeywords: List<String>): Boolean =
    settingsQueryMatches(query, titleAndKeywords.firstOrNull().orEmpty(), *titleAndKeywords.drop(1).toTypedArray())

internal fun settingsQueryMatches(query: String, title: String, vararg keywords: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    val haystack = (listOf(title) + keywords).joinToString(" ").lowercase()
    // Any run of whitespace separates words: a double space (or a tab
    // from a paste) must not turn into an empty word that matches nothing.
    return q.split(Regex("\\s+")).all { it in haystack }
}

/**
 * Audit (23 Dec 2026): the search keywords for every card, as data the
 * tests can read. The first entry is the card title the matcher takes;
 * the rest are its keywords. Every painted title/label must be findable
 * by its own words — before this, searching the exact painted words
 * "Wi-Fi sharing", "Contact us", "More settings", "Privacy",
 * "Auto PiP" or "Auto-play next episode" returned No results, because
 * the keyword lists never contained those words.
 */
internal val settingsSearchContentPreferenceKeywords = listOf("what you watch", "region", "watch", "change")
internal val settingsSearchLanguagesKeywords = listOf(
    "languages", "audio", "subtitles", "subtitle", "language",
    // Painted/default language names + CC: searching "Hindi"/"English CC"
    // returned No results though this row shows exactly those defaults.
    "hindi", "english", "urdu", "cc", "captions", "sound",
)
internal val settingsSearchDisplayKeywords = listOf(
    "screen", "playback display", "display", "poster quality", "battery saver", "mobile data",
    "save data", "downloads kept", "dynamic colour", "wallpaper", "posters on mobile data",
    "keep short previews", "data used", "thumbnails",
)
internal val settingsSearchAudioKeywords = listOf("sound", "audio", "sound level", "volume boost", "boost", "sound", "loud")
internal val settingsSearchPlayerKeywords = listOf(
    "video", "player", "autoplay", "auto-play next episode", "auto-play home previews",
    "small window", "pip", "quality", "subtitle size",
    // Painted row labels (1573/1667): exact words must find the card.
    "page auto scroll", "auto scroll", "scroll", "subtitle black background", "black background",
)
internal val settingsSearchKidsLockKeywords = listOf("kids lock", "family", "pin", "child", "mode")
internal val settingsSearchWatchHistoryKeywords = listOf("watch history", "watched", "history")
internal val settingsSearchOfflineKeywords = listOf(
    "saved videos", "offline", "downloads", "download only on wi-fi", "wifi", "delete watched downloads",
    "auto next episode", "budget", "open downloads", "storage", "most auto downloads",
    "view downloads", "auto episodes at night only", "night",
)
internal val settingsSearchShareKeywords = listOf(
    "wi-fi sharing", "share downloads on wi-fi", "share", "sharing", "network", "lan", "devices", "wifi",
)
internal val settingsSearchVipKeywords = listOf("premium", "vip", "membership", "upgrade", "prices")
internal val settingsSearchAccountKeywords = listOf(
    "account", "sign in", "create account", "sign out", "sync", "code", "label",
    "sign up", "recovery code", "account details", "account code",
    "phone", "pin", "dashboard", "profile", "guest",
)
internal val settingsSearchHelpKeywords = listOf("help", "read")
internal val settingsSearchContactKeywords = listOf(
    "contact us", "contact", "email", "write", "report", "problem", "payment", "takedown",
)
internal val settingsSearchDisclaimerKeywords = listOf("disclaimer", "read", "legal")
internal val settingsSearchPrivacyKeywords = listOf(
    "privacy", "anonymous", "usage totals", "analytics", "share counts", "plays", "crashes", "count plays",
)
internal val settingsSearchProbeKeywords = listOf(
    "playback checks", "help fix broken videos", "links", "working", "broken videos", "help keep playback smooth", "probe", "checks",
    "delete small file", "small file",
)
internal val settingsSearchAboutKeywords = listOf(
    "about", "version", "build", "made for watching",
    "more video types", "remove", "repair",
)
internal val settingsSearchDiagnosticsKeywords = listOf("diagnostics", "internal test")

/**
 * The About card also carries the internal Diagnostics row, so its
 * painted words find the card in Settings search — but only while
 * that row is shown (HostDebugGate via showDiagnostics). Gate off:
 * searching those words finds nothing, same as the row and route.
 */
internal fun settingsShowAbout(query: String, showDiagnostics: Boolean): Boolean =
    settingsQueryMatches(query, settingsSearchAboutKeywords) ||
        (showDiagnostics && settingsQueryMatches(query, settingsSearchDiagnosticsKeywords))

internal val settingsSearchAdvancedKeywords = listOf(
    "more settings", "advanced", "catalog", "server", "address", "connected",
    "change", "save", "connection", "internet",
)

/**
 * 3902 settings-text truth: a switch subtitle states what the CURRENT
 * toggle position does, never the other position's behaviour. Data
 * Saver caps Auto's start at 480p on mobile data; a manual quality
 * pick is honoured either way, so the line says so.
 */
internal fun dataSaverSubtitle(on: Boolean): String =
    if (on) "On: Auto starts in low quality on mobile data. Your quality pick stays."
    else "Off: Auto may start in higher quality on mobile data."

internal fun autoplayNextSubtitle(on: Boolean): String =
    if (on) "On: next episode starts by itself."
    else "Off: ends on Next Episode button."

internal fun autoplayPreviewsSubtitle(on: Boolean): String =
    if (on) "On: Home page scrolls by itself."
    else "Off: page stays until you swipe."

/** 3960: subtitle must match the switch — static "Off:" under an ON switch contradicted it. */
internal fun wifiOnlyDownloadsSubtitle(on: Boolean): String =
    if (on) "On: downloads wait for Wi-Fi."
    else "Off: mobile data allowed too."

/** Lane C: subtitle must match the schedule switch. */
internal fun smartScheduleSubtitle(on: Boolean): String =
    if (on) "On: auto episodes save 11 pm-7 am."
    else "Off: auto episodes save any time."

/**
 * What the label field paints: the viewer's edit once they have typed
 * (including deleting it back to empty — the old empty-means-stored rule
 * made the last character undeletable), the stored label before that.
 */

internal fun accountLabelFieldValue(account: AccountUiState): String =
    if (account.labelInputTouched) account.labelInput else account.accountLabel

/**
 * Settings round 2 (2027): every action the settings rows take, as one
 * holder — ~50 callbacks is unreadable as individual parameters, and a
 * holder lets [SettingsContent] render from plain state with no ViewModel.
 * Every field defaults to a no-op so a test can build only the actions it
 * drives. The wrapper binds each field to the same ViewModel method the
 * screen called inline — the split changes no behaviour.
 */
internal data class SettingsActions(
    val onSetImageQuality: (ImageQuality) -> Unit = {},
    val onSetDownloadOnMobileData: (Boolean) -> Unit = {},
    val onSetDataSaver: (Boolean) -> Unit = {},
    val onSetKeepTtl: (KeepTtl) -> Unit = {},
    val onSetAudioBoost: (Float) -> Unit = {},
    // ST-8 (Dec 2026): the drag preview — moves the painted level only,
    // so a drag writes the store once, on release, instead of every tick.
    val onSetAudioBoostPreview: (Float) -> Unit = {},
    val onSetAutoplayNext: (Boolean) -> Unit = {},
    val onSetAutoplayPreviews: (Boolean) -> Unit = {},
    val onSetAutoPip: (Boolean) -> Unit = {},
    val onSetDefaultQuality: (String) -> Unit = {},
    val onSetSubtitleSize: (Int) -> Unit = {},
    // ST-8 (Dec 2026): the drag preview, same shape as the audio one.
    val onSetSubtitleSizePreview: (Int) -> Unit = {},
    val onSetSubtitleBackground: (Boolean) -> Unit = {},
    val onSetWifiOnlyDownloads: (Boolean) -> Unit = {},
    val onSetAutoDeleteWatched: (Boolean) -> Unit = {},
    val onSetSmartDownloadsEnabled: (Boolean) -> Unit = {},
    val onSetSmartDownloadScheduleEnabled: (Boolean) -> Unit = {},
    val onSetDownloadsForYouCapGb: (Int) -> Unit = {},
    val onSetLanShareEnabled: (Boolean) -> Unit = {},
    val onSetAnalyticsConsent: (Boolean) -> Unit = {},
    val onSetProbeEnabled: (Boolean) -> Unit = {},
    val onDeleteHelperPack: () -> Unit = {},
    val onOpenContactForm: () -> Unit = {},
    val onCloseContactForm: () -> Unit = {},
    val onOpenDisclaimer: () -> Unit = {},
    val onCloseDisclaimer: () -> Unit = {},
    val onRevealServerField: () -> Unit = {},
    val onHideServerField: () -> Unit = {},
    val onServerUrlChanged: (String) -> Unit = {},
    val onTestAndSaveServer: () -> Unit = {},
    val onOpenLinkForm: () -> Unit = {},
    val onCloseLinkForm: () -> Unit = {},
    val onQuickSignIn: () -> Unit = {},
    val onCreateAccount: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onQuickInputChanged: (String) -> Unit = {},
    val onAccountLabelChanged: (String) -> Unit = {},
    val onSaveAccountLabel: () -> Unit = {},
    val onLinkNameChanged: (String) -> Unit = {},
    val onLinkPhoneChanged: (String) -> Unit = {},
    val onLinkPinChanged: (String) -> Unit = {},
    val onLinkProfile: () -> Unit = {},
    val onHideRevealedKey: () -> Unit = {},
    val onClearStatus: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
)

/**
 * Settings round 2 (2027): the screen is split — [SettingsScreen] binds the ViewModels and
 * [SettingsContent] renders from plain state, so Paparazzi can shoot the whole screen from
 * a fake [SettingsUiState] and Robolectric can drive the search / error branches without
 * Hilt. The split changes no behaviour: every callback the content takes is the same
 * ViewModel method the screen called inline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    /**
     * The operator's board. Two cards on this screen offer a feature it can switch off, and an
     * "Open Downloads" button that enqueues nothing is worse than no button at all.
     */
    features: RemoteFeatures = RemoteFeatures(),
    onOpenDownloads: () -> Unit = {},
    onOpenVipUpgrade: () -> Unit = {},
    onOpenRegionChoice: () -> Unit = {},
    /** Session 123: the account screens — dashboard, profile. */
    onOpenDashboard: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenLanguages: () -> Unit = {},
    onOpenWatchHistory: () -> Unit = {},
    /** Debug-only diagnostics screen entry (APP-13); same DEBUG-only reachability. */
    onOpenDiagnostics: () -> Unit = {},
    /** True only when the diagnostics implementation is enabled (review B-2). */
    showDiagnostics: Boolean = false,
    /**
     * Settings review (Nov 2026, D2): Help's Contact row lands here with
     * the contact card already in view — the viewer asked for the contact
     * card, not for the top of Settings. False for every other entry.
     */
    scrollToContact: Boolean = false,
    /**
     * ST-5 (Dec 2026): Profile's Kids Lock row lands here with the Kids
     * Lock card already in view — the same deep-link shape as
     * [scrollToContact], for the card, not the top of Settings.
     */
    scrollToKidsLock: Boolean = false,
    viewModel: SettingsViewModel = hiltViewModel(),
    /** MX #7: the PIN + mode controller. The card below is its screen. */
    kidsLockViewModel: KidsLockViewModel = hiltViewModel(),
    /**
     * P0-1: Settings is a push destination from the Profile hub now, not
     * a tab. The hub passes a back action; null keeps the old tab look
     * (previews, tests that render the screen standalone).
     */
    onBackClick: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsState()
    // ST5: the search query lives in the wrapper so tests can drive SettingsContent
    // with a fixed query; the content itself never owns it.
    var searchQuery by remember { mutableStateOf("") } // 3963: stale no-match query must not blank return

    // D2: the account code is shown once — leaving Settings hides it, so
    // a code is never left on screen after the viewer walks away. The
    // effect runs on dispose, which is also what retires a trial-minted
    // code's one-shot (see hideRevealedKey).
    val activity = LocalContext.current.let { context ->
        var current: android.content.Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) break
            current = current.baseContext
        }
        current as? Activity
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    val settingsFocusManager = LocalFocusManager.current
    DisposableEffect(Unit) {
        onDispose {
            // 3843: IME must not linger over Profile after Settings search.
            settingsFocusManager.clearFocus(force = true)
            keyboardController?.hide()
            // Rotation recreates the activity but the viewer never left:
            // hiding (and retiring the trial one-shot) then would destroy
            // a code they were still reading. Leaving for real still hides.
            if (activity?.isChangingConfigurations != true) {
                viewModel.hideRevealedKey()
            }
        }
    }
    SettingsContent(
        state = state,
        features = features,
        actions = SettingsActions(
            onSetImageQuality = viewModel::setImageQuality,
            onSetDownloadOnMobileData = viewModel::setDownloadOnMobileData,
            onSetDataSaver = { DiagnosticsBus.recordScreenAction("settings", "data-saver", "on=$it"); viewModel.setDataSaver(it) },
            onSetKeepTtl = viewModel::setKeepTtl,
            onSetAudioBoost = viewModel::setAudioBoost,
            onSetAudioBoostPreview = viewModel::previewAudioBoost,
            onSetAutoplayNext = { DiagnosticsBus.recordScreenAction("settings", "autoplay-next", "on=$it"); viewModel.setAutoplayNext(it) },
            onSetAutoplayPreviews = viewModel::setAutoplayPreviews,
            onSetAutoPip = viewModel::setAutoPip,
            onSetDefaultQuality = { DiagnosticsBus.recordScreenAction("settings", "default-quality", "value=$it"); viewModel.setDefaultQuality(it) },
            onSetSubtitleSize = viewModel::setSubtitleSize,
            onSetSubtitleSizePreview = viewModel::previewSubtitleSize,
            onSetSubtitleBackground = viewModel::setSubtitleBackground,
            onSetWifiOnlyDownloads = { DiagnosticsBus.recordScreenAction("settings", "wifi-only-downloads", "on=$it"); viewModel.setWifiOnlyDownloads(it) },
            onSetAutoDeleteWatched = viewModel::setAutoDeleteWatched,
            onSetSmartDownloadsEnabled = viewModel::setSmartDownloadsEnabled,
            onSetSmartDownloadScheduleEnabled =
                viewModel::setSmartDownloadScheduleEnabled,
            onSetDownloadsForYouCapGb = viewModel::setDownloadsForYouCapGb,
            onSetLanShareEnabled = viewModel::setLanShareEnabled,
            onSetAnalyticsConsent = viewModel::setAnalyticsConsent,
            onSetProbeEnabled = viewModel::setProbeEnabled,
            onDeleteHelperPack = viewModel::deleteHelperPack,
            onOpenContactForm = viewModel::openContactForm,
            onCloseContactForm = viewModel::closeContactForm,
            onOpenDisclaimer = viewModel::openDisclaimer,
            onCloseDisclaimer = viewModel::closeDisclaimer,
            onRevealServerField = viewModel::revealServerField,
            onHideServerField = viewModel::hideServerField,
            onServerUrlChanged = viewModel::onServerUrlChanged,
            onTestAndSaveServer = viewModel::testAndSaveServer,
            onOpenLinkForm = viewModel::openLinkForm,
            onCloseLinkForm = viewModel::closeLinkForm,
            onQuickSignIn = viewModel::quickSignIn,
            onCreateAccount = viewModel::createAccount,
            onSignOut = { DiagnosticsBus.recordScreenAction("settings", "sign-out"); viewModel.signOut() },
            onQuickInputChanged = viewModel::onQuickInputChanged,
            onAccountLabelChanged = viewModel::onAccountLabelChanged,
            onSaveAccountLabel = viewModel::saveAccountLabel,
            onLinkNameChanged = viewModel::onLinkNameChanged,
            onLinkPhoneChanged = viewModel::onLinkPhoneChanged,
            onLinkPinChanged = viewModel::onLinkPinChanged,
            onLinkProfile = viewModel::linkProfile,
            onHideRevealedKey = viewModel::hideRevealedKey,
            onClearStatus = viewModel::clearStatus,
            onRetryLoad = viewModel::retryLoadPrefs,
        ),
        searchQuery = searchQuery,
        onSearchQueryChange = { if (it.isNotBlank()) DiagnosticsBus.recordScreenAction("settings", "search", "queryLen=${it.length}"); searchQuery = it },
        kidsLockCard = { KidsLockCard(viewModel = kidsLockViewModel) },
        profileLinkDialog = {
            ProfileLinkDialog(account = state.account, viewModel = viewModel, serverUrl = state.effectiveServerUrl)
        },
        onOpenDownloads = { DiagnosticsBus.recordScreenAction("settings", "downloads-tap"); onOpenDownloads() },
        onOpenVipUpgrade = { DiagnosticsBus.recordScreenAction("settings", "vip-tap"); onOpenVipUpgrade() },
        onOpenRegionChoice = { DiagnosticsBus.recordScreenAction("settings", "region-tap"); onOpenRegionChoice() },
        onOpenDashboard = onOpenDashboard,
        onOpenProfile = onOpenProfile,
        onOpenHelp = { DiagnosticsBus.recordScreenAction("settings", "help-tap"); onOpenHelp() },
        onOpenLanguages = { DiagnosticsBus.recordScreenAction("settings", "languages-tap"); onOpenLanguages() },
        onOpenWatchHistory = { DiagnosticsBus.recordScreenAction("settings", "history-tap"); onOpenWatchHistory() },
        onOpenDiagnostics = { DiagnosticsBus.recordScreenAction("settings", "diagnostics-tap"); onOpenDiagnostics() },
        showDiagnostics = showDiagnostics,
        scrollToContact = scrollToContact,
        scrollToKidsLock = scrollToKidsLock,
        onBackClick = onBackClick,
    )
}

/**
 * The screen itself, from plain state — no ViewModel, no Hilt. Every action the rows
 * take arrives as [SettingsActions]; the Kids Lock card and the profile-link dialog
 * arrive as slots (both need a real ViewModel in the app, and a fake one in tests).
 * The search query is owned by the caller so tests can fix it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    features: RemoteFeatures,
    actions: SettingsActions,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    kidsLockCard: @Composable () -> Unit,
    profileLinkDialog: @Composable () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenVipUpgrade: () -> Unit,
    onOpenRegionChoice: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenLanguages: () -> Unit,
    onOpenWatchHistory: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    showDiagnostics: Boolean,
    scrollToContact: Boolean,
    /** ST-5 (Dec 2026): land on the Kids Lock card, not the top. */
    scrollToKidsLock: Boolean = false,
    /** P0-1: the back action when pushed (Profile hub); null renders no back arrow. */
    onBackClick: (() -> Unit)? = null,
) {
    // Audit #51: the server switcher lives behind Advanced — closed until
    // the viewer asks for it, so a casual tap can never disconnect the app.
    var showAdvanced by remember { mutableStateOf(false) }
    // UI-fix P1-T1: the Account card's key machinery lives behind these
    // two doors — guests see Sign in / Create account only, signed-in
    // viewers see Sign out, and the rest waits behind a tap.
    var showSignInForm by remember { mutableStateOf(false) }
    var recoveryCodeShown by remember { mutableStateOf(false) }
    var showAccountDetails by remember { mutableStateOf(false) }
    // The About card's theme name — and, in debug builds, the
    // Resolve/Press/Diagnostics harness — sit behind a tap on the
    // version line (Limrun 3472). The painted line itself carries
    // version name + build number.
    // Not rememberSaveable: revealed build details must not survive
    // leaving/process death and reappear without the seven taps.
    var showBuildDetails by remember { mutableStateOf(false) }
    var aboutVersionTaps by remember { mutableIntStateOf(0) }
    // D2: the contact card's and the column's top edges in window
    // coordinates, in pixels — recorded on layout so the deep link can
    // scroll to the card. The offset is derived from the two window
    // bounds (boundsInWindow, the same call the player uses for its own
    // bounds), not from a position-in-parent helper.
    var contactCardTopInWindow by remember { mutableStateOf<Float?>(null) }
    var columnTopInWindow by remember { mutableStateOf<Float?>(null) }
    // ST-5 (Dec 2026): the Kids Lock card's window position, same shape
    // as the contact card's — the deep link needs a target to scroll to.
    var kidsLockCardTopInWindow by remember { mutableStateOf<Float?>(null) }
    var deepLinkScrolled by remember(scrollToContact, scrollToKidsLock) { mutableStateOf(false) }
    // 3669 Kids Lock row wrong route: the one-shot bounds scroll below
    // latched before async group heights settled and landed on
    // Account. The requester re-asks after layout settles.
    val kidsLockBringIntoView = remember { BringIntoViewRequester() }
    // ST-2 (Dec 2026): sign-out asks first — the code was shown once and
    // is unrecoverable, so an accidental tap must not strand the account.
    var showSignOutConfirm by rememberSaveable { mutableStateOf(false) }
    // Slider drags own their value locally: onValueChangeFinished has no
    // value argument, and reading state.prefs there could persist the
    // previous tick (preview not yet recomposed) — the thumb then jumped
    // back. Local value = what the finger released, persisted exactly.
    var audioSliderValue by remember(state.prefs.audioBoost) {
        mutableStateOf(state.prefs.audioBoost)
    }
    var subtitleSliderValue by remember(state.prefs.subtitleSizePercent) {
        mutableStateOf(state.prefs.subtitleSizePercent.toFloat())
    }
    // The column's own scroll state, hoisted so the deep-link effect above
    // the Scaffold can drive it.
    val scrollState = rememberScrollState()

    // A status line this screen used to print inside the About card as a button that did
    // nothing. It is a transient answer to an action, so it lives where every other screen
    // in this app puts one: a snack bar, shown once, then cleared back through the ViewModel
    // so rotating the device does not re-announce a tap from ten minutes ago.
    val snackbarHostState = remember { SnackbarHostState() }
    // ST-7 (Dec 2026): the scope the contact dialog's mail failure
    // uses to say so — a snackbar, not silence.
    val snackbarScope = rememberCoroutineScope()
    LaunchedEffect(state.statusMessage) {
        val message = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showRaddSnackbar(message)
        actions.onClearStatus()
    }
    // D2 + ST-5: the deep link from Help's Contact row or Profile's Kids
    // Lock row. The bounds are known only after layout, so the scroll
    // waits for them — and it runs once per entry, because the screen is
    // recreated on each navigation. The target is whichever card the
    // caller asked for; Kids Lock wins when both are set (they never are).
    LaunchedEffect(scrollToContact, scrollToKidsLock, contactCardTopInWindow, kidsLockCardTopInWindow, columnTopInWindow) {
        if ((!scrollToContact && !scrollToKidsLock) || deepLinkScrolled) return@LaunchedEffect
        val cardTop = (if (scrollToKidsLock) kidsLockCardTopInWindow else contactCardTopInWindow)
            ?: return@LaunchedEffect
        val columnTop = columnTopInWindow ?: return@LaunchedEffect
        // The card's offset inside the column's content is its window
        // offset from the column's top plus however far the column has
        // already scrolled; scrolling there puts the card at the top of
        // the viewport. The second layout pass reports the card already
        // at the top, which recomputes the same target — the once-flag
        // is what stops the effect from re-running on its own echo.
        val target = (cardTop - columnTop + scrollState.value).roundToInt().coerceAtLeast(0)
        scrollState.scrollTo(target)
        deepLinkScrolled = true
    }
    LaunchedEffect(scrollToKidsLock) {
        if (!scrollToKidsLock) return@LaunchedEffect
        for (waitMs in listOf(80L, 350L, 900L)) {
            delay(waitMs)
            runCatching { kidsLockBringIntoView.bringIntoView() }
        }
    }
    // ST2: the entrance stagger reads the system reduce-motion setting once —
    // under reduced motion the groups appear with no movement at all.
    val reduceMotion = rememberReduceMotion()
    // Round 6: the theme's motionScheme — the expressive spatial spec for
    // section expand/collapse and the effects spec for the error entrance.
    // Every AnimatedVisibility below reads these tokens, never a local spring.
    val motionScheme = MaterialTheme.motionScheme
    // ST5: the search field clears focus on the Search IME action.
    val focusManager = LocalFocusManager.current
    // ST5: which cards the query keeps — one val per card, so the group headers and
    // the cards read the same answer and a group hides when every card in it does.
    // The debug card is DEBUG-only and never filtered.
    val showContentPreference = settingsQueryMatches(searchQuery, settingsSearchContentPreferenceKeywords)
    val showLanguages = settingsQueryMatches(searchQuery, settingsSearchLanguagesKeywords)
    val showPlaybackDisplay = settingsQueryMatches(searchQuery, settingsSearchDisplayKeywords)
    // P1-15 (audit B-18): the 0–200% audio boost lives in its own Audio
    // card now, not inside Playback & display — so it gets its own filter
    // flag, and "audio level" leaves the card above.
    val showAudio = settingsQueryMatches(searchQuery, settingsSearchAudioKeywords)
    val showPlayer = settingsQueryMatches(searchQuery, settingsSearchPlayerKeywords)
    // Deep link wins over a leftover search query: searching
    // "about" then tapping Profile Kids Lock hid this card and
    // landed on Account (3647).
    val showKidsLock = scrollToKidsLock ||
        settingsQueryMatches(searchQuery, settingsSearchKidsLockKeywords)
    val showWatchHistory = settingsQueryMatches(searchQuery, settingsSearchWatchHistoryKeywords)
    val showOffline = settingsQueryMatches(searchQuery, settingsSearchOfflineKeywords)
    // 23 Dec: Wi-Fi/LAN share does not return — no share card is
    // rendered, whatever the panel/default sharing flag says.
    val showVip = settingsQueryMatches(searchQuery, settingsSearchVipKeywords)
    val showAccount = settingsQueryMatches(searchQuery, settingsSearchAccountKeywords)
    val showHelp = settingsQueryMatches(searchQuery, settingsSearchHelpKeywords)
    val showContact = scrollToContact || settingsQueryMatches(searchQuery, settingsSearchContactKeywords)
    val showDisclaimer = settingsQueryMatches(searchQuery, settingsSearchDisclaimerKeywords)
    val showAnalytics = settingsQueryMatches(searchQuery, settingsSearchPrivacyKeywords)
    val showProbe = settingsQueryMatches(searchQuery, settingsSearchProbeKeywords)
    val showAbout = settingsShowAbout(searchQuery, showDiagnostics)
    // Brand cleanup: catalog/server control is diagnostics, behind the version tap only.
    // Developer/server rows hidden from user view (25 Dec design lane).
    val showAdvancedCard = false
    val showPlaybackGroup = showContentPreference || showLanguages || showPlaybackDisplay || showAudio || showPlayer || showKidsLock || showWatchHistory
    val showDownloadsGroup = showOffline && features.downloads
    val showAboutGroup = showHelp || showContact || showDisclaimer || showAnalytics || showProbe || showAbout || showAdvancedCard
    val showAccountGroup = (showVip && state.paywallVisible) || showAccount
    val anyCardVisible = showPlaybackGroup || showDownloadsGroup || showAboutGroup || showAccountGroup

    // ST-2 (Dec 2026): the sign-out confirm. The code was shown once,
    // when the account was created, and is not stored anywhere it can be
    // shown again — the dialog says so before the tap can strand it.
    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { RaddDialogTitle("Sign out?") },
            text = {
                Text(
                    "Saved list & files stay here. " +
                        "Save your account code first — " +
                        "shown once; without it you can't sign back in.",
                )
            },
            confirmButton = {
                Button(
                    shape = RaddTokens.Shape.Pill,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        showSignOutConfirm = false
                        actions.onSignOut()
                    },
                ) {
                    Text("Yes, sign out")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSignOutConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Stay signed in")
                }
            },
        )
    }

    RaddTextSelection {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
        // CL-7: the screen's title says "Settings" and so does its nav tab —
        // the title is paint, not a second announcement. The same treatment
        // applies to any other screen whose TopAppBar title exactly matches its
        // nav-tab label; Settings was the one Robo flagged.
        // Review fix: the screen title is 24sp SemiBold (headlineSmall), not
        // the 22sp default — the hierarchy's top rung.
        topBar = {
            TopAppBar(
                // b3729 large font: opaque bar + height floor + one-line
                // title (the Profile pattern) — the transparent bar let
                // scrolled cards paint through/over the title at 1.3x+.
                modifier = Modifier.heightIn(min = 64.dp),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        com.raddstream.app.ui.theme.LocalAppDesign.current
                            .settingsTitle.ifBlank { "Settings" },
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                },
                navigationIcon = {
                    // P0-1: Settings is a push destination from the Profile
                    // hub now, not a tab — a pushed Settings needs a way
                    // back. Null keeps the old tab look for previews and
                    // tests that render the content standalone.
                    onBackClick?.let { back ->
                        IconButton(onClick = back) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_arrow_left),
                                contentDescription = "Back",
                            )
                        }
                    }
                },
            )
        },
    ) { contentPadding ->
        // ST6: the error overlay lives in this Box, over the dimmed column — the J1
        // pattern: the settings stay visible behind the scrim, never a blank screen,
        // and the scrim eats taps so nothing behind the card can be tapped by mistake.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            AuroraBackground()
            // Settings review (Nov 2026, D3): the top fade is gone. It was
            // drawn on the scrolling column itself, so it scrolled away with
            // the content it was meant to veil — at rest it put a veil over
            // the top of the first heading, and while scrolling it did
            // nothing at all. The column's 24dp top air is what keeps the
            // sections off the app bar now.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // 3685: edge-to-edge + no imePadding = keyboard
                    // covered account fields/buttons/nav.
                    .imePadding()
                    .verticalScroll(scrollState)
                    // Phone gutter 12 (shipped); foldable/tablet centre
                    // a readable settings column (ResponsiveLayout) so
                    // label/value rows stay in one glance.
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
                        bottom = 96.dp, // token-exempt: last card/Kids Lock clear nav+gesture
                    )
                    .onGloballyPositioned { columnTopInWindow = it.boundsInWindow().top }
                    .alpha(if (state.loadError != null) 0.38f else 1f),
                // Launch polish (13 Dec 2026): groups breathe — 20dp
                // between surfaces, so each group reads as one card.
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
            ) {
            // ST5: the search field — a pill with a search icon and a clear
            // button. It filters the ~15 cards below by title + keywords;
            // empty groups hide, and a query that matches nothing gets a
            // no-results state with a Clear search. The placeholder is the
            // TalkBack label — a TextField announces its placeholder as its name.
            TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        "Search settings",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_search),
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_close),
                                contentDescription = "Clear search",
                            )
                        }
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                shape = RaddTokens.Shape.Pill,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                ),
                textStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )

            SettingsGroup(index = 0, visible = showAccountGroup) {
                SettingsGroupHeader(
                    text = "Account",
                    iconRes = R.drawable.ic_action_user,
                )
                if (showVip) {
                    // ── Premium ─────────────────────────────────────────
                    // Free launch: the whole card (prices, payment instructions,
                    // upgrade button) hides while the quality gate is OFF — every
                    // viewer is premium then, and there is nothing to sell.
                    if (state.paywallVisible) {
                        SettingsCard(title = "Premium", iconRes = R.drawable.ic_action_award) {
                        // The plan summary: what this install actually has (VIP with its
                        // date, a payment waiting, the free VIP days, or free) plus the
                        // operator's published prices when the server sent any. The
                        // summary lives in [MembershipCardCopy] so a test can pin it:
                        // a trial in progress must never read as "Free plan" here while
                        // the Account card says the free days are running (Session 114).
                        Text(
                            MembershipCardCopy.summary(
                                planIsVip = state.planIsVip,
                                planVipUntilMillis = state.planVipUntilMillis,
                                planPaymentPending = state.planPaymentPending,
                                trialDays = state.account.trialDays,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        if (state.planMonthlyPkr > 0 || state.planYearlyPkr > 0) {
                            Text(
                                buildString {
                                    if (state.planMonthlyPkr > 0) {
                                        append("Rs ${"%,d".format(state.planMonthlyPkr)} a month")
                                    }
                                    if (state.planYearlyPkr > 0) {
                                        if (isNotEmpty()) append(" · ")
                                        append("Rs ${"%,d".format(state.planYearlyPkr)} a year")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "Pay with JazzCash, EasyPaisa or Raast, " +
                                "then send the payment number from your SMS.",
                            style = settingsHelperStyle(),
                        )
                        Button(onClick = onOpenVipUpgrade, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RaddTokens.Shape.Pill,
                        ) {
                            Text(if (state.planIsVip) "View membership" else "Go Premium")
                        }
                        }
                    }
                }
                if (showAccount) {
                    // ── The optional sync account ──────────────────────────────
                    SettingsCard(title = "Account", showTitle = false) {
                        val account = state.account
                        // 2027 account hero: avatar tile + state in one row.
                        // Replaces group header + intro line + card title
                        // all saying "Account"/guest in one viewport.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_user),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (account.signedIn) "Signed in" else "Without account",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    if (account.signedIn) {
                                        "Signed in — your list saves to your account."
                                    } else {
                                        "Works without account."
                                    },
                                    style = settingsHelperStyle(),
                                )
                            }
                        }

                        // 23 Dec: no Dashboard/Profile tiles here — the
                        // Profile hub (where Settings is pushed from)
                        // already owns both doors; repeating them in
                        // the Account card was duplicate navigation.

                        // ── the free days this install was granted ───────────────────────
                        account.trialSecondsLeft?.let { secondsLeft ->
                            val daysLeft = account.trialDays ?: 0
                            Text(
                                if (daysLeft > 0) AccountCardCopy.trialActive(daysLeft) else AccountCardCopy.TRIAL_ENDED,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                            if (daysLeft > 0) {
                                Text(
                                    AccountCardCopy.TRIAL_HONESTY,
                                    style = settingsHelperStyle(),
                                )
                            }
                        }


                        // UI-fix P1-T1: progressive disclosure. A guest sees "Sign in"
                        // and "Sign up" only — the key field, the label and the
                        // long warnings wait behind the Sign in tap. A signed-in viewer
                        // sees Sync / Sign out, and the key hint, label and phone+PIN
                        // link wait behind "Account details".
                        if (!account.signedIn) {
                            if (!showSignInForm) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        shape = RaddTokens.Shape.Pill,
                                        onClick = { showSignInForm = true },
                                        enabled = !account.isBusy,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),

                                    ) {
                                        Text("Sign in")
                                    }
                                    OutlinedButton(
                                        onClick = actions.onCreateAccount,
                                        enabled = !account.isBusy,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),

                                    ) {
                                        // P2 (Nov 2026): "Create account" wrapped to two
                                        // lines ("Create / account") in this half-width
                                        // button — "Sign up" is the same door
                                        // (onCreateAccount), one line at any font scale.
                                        Text("Sign up")
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = account.quickInput,
                                    onValueChange = actions.onQuickInputChanged,
                                    label = { Text("Recovery code") },
                                    // Limrun 3472: label + placeholder both
                                    // paint inside the empty field and
                                    // overlap. The hint is supporting text
                                    // under the field, never inside it.
                                    supportingText = {
                                        Text("16-character account code")
                                    },
                                    singleLine = true,
                                    // Masked by default: the code is the
                                    // whole account, never plain on screen.
                                    visualTransformation = if (recoveryCodeShown) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    trailingIcon = {
                                        IconButton(onClick = { recoveryCodeShown = !recoveryCodeShown }) {
                                            Icon(
                                                painterResource(R.drawable.ic_action_visibility),
                                                contentDescription = if (recoveryCodeShown) "Hide recovery code" else "Show recovery code",
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                // The sentence this card used to print — "anyone who knows it can derive the
                                // same key" — described a feature that is now deleted, so it is replaced by
                                // the two facts that are true of what is left: a number cannot open an
                                // account, and the code is the whole account.
                                Text(
                                    "Enter the code shown once at sign-up. A phone number is not a code. " +
                                        "An account is only as strong as its code — keep it safe.",
                                    style = settingsHelperStyle(),
                                )
                                AccountLabelField(
                                    value = account.labelInput,
                                    onValueChange = actions.onAccountLabelChanged,
                                    onSave = null,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        shape = RaddTokens.Shape.Pill,
                                        onClick = actions.onQuickSignIn,
                                        enabled = !account.isBusy && account.quickInput.isNotBlank(),
                                        // Robo run 5: the disabled text on this button read
                                        // 2.98:1 — see DisabledButtonContentAlpha.
                                        colors = ButtonDefaults.buttonColors(
                                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(
                                                alpha = DisabledButtonContentAlpha,
                                            ),
                                        ),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),

                                    ) {
                                        BusyLabel(account.isBusy, "Sign in")
                                    }
                                    OutlinedButton(
                                        onClick = actions.onCreateAccount,
                                        enabled = !account.isBusy,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),

                                    ) {
                                        // P2 (Nov 2026): see the guest row above —
                                        // "Sign up" is the same door, one line.
                                        Text("Sign up")
                                    }
                                }
                                TextButton(
                                    onClick = { showSignInForm = false },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Cancel") 
                                }
                            }
                        } else {
                            // A5: no "Sync now" — syncing happens on its own, on
                            // sign-in and when this card opens, so the button was
                            // a tap the viewer should never have had to find.
                            // ST-2 (Dec 2026): the tap only opens the
                            // confirm — the dialog above does the signing out.
                            Button(
                                shape = RaddTokens.Shape.Pill,
                                onClick = { showSignOutConfirm = true },
                                enabled = !account.isBusy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),

                            ) {
                                Text("Sign out")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RaddTokens.Shape.Card) // Lane9: 16dp row family, was 14dp literal
                                    .clickable(role = Role.Button) {
                                        showAccountDetails = !showAccountDetails
                                    }
                                    .padding(vertical = RaddTokens.Space.Sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                            ) {
                                SettingsIconTile(R.drawable.ic_action_sliders)
                                Text(
                                    if (showAccountDetails) "Hide account details" else "Account details",
                                    style = settingsRowTitleStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    painter = painterResource(
                                        if (showAccountDetails) {
                                            R.drawable.ic_action_keyboard_arrow_up
                                        } else {
                                            R.drawable.ic_action_keyboard_arrow_down
                                        },
                                    ),
                                    contentDescription = if (showAccountDetails) "Keyboard arrow up" else "Keyboard arrow down",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            // Round 6: the account details expand/collapse
                            // with AnimatedVisibility — fade + vertical expand
                            // on the expressive specs. Under reduced motion
                            // it is instant.
                            AnimatedVisibility(
                                visible = showAccountDetails,
                                enter = fadeIn(
                                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                                ) + expandVertically(
                                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
                                ),
                                exit = fadeOut(
                                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                                ) + shrinkVertically(
                                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
                                ),
                            ) {
                              // 3685: AnimatedVisibility stacks direct
                              // children (overlap/clip) — one Column.
                              Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
                            ) {
                                if (account.revealedKey == null && account.keyHint.isNotEmpty()) {
                                    Text(
                                        "Code hint: ${account.keyHint}. Full code shown once — can't be shown again.",
                                        style = settingsHelperStyle(),
                                    )
                                }
                                AccountLabelField(
                                    value = accountLabelFieldValue(account),
                                    onValueChange = actions.onAccountLabelChanged,
                                    onSave = actions.onSaveAccountLabel,
                                )
                                // ── the phone + PIN profile link ─────────────────────────
                                //
                                // Offered only to a device that holds a key: the route writes onto the account the
                                // bearer names, so with no credential there is nothing to link and the honest thing
                                // is to hide the form rather than let it fail.
                                Spacer(Modifier.height(RaddTokens.Space.Sm))
                                Text(
                                    AccountCardCopy.LINK_TITLE,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    AccountCardCopy.LINK_BONUS,
                                    style = settingsHelperStyle(),
                                )
                                Text(
                                    AccountCardCopy.LINK_PIN_MEANING,
                                    style = settingsHelperStyle(),
                                )
                                OutlinedButton(
                                    // The label already promised Close;
                                    // the tap now actually closes (and
                                    // wipes the typed PIN with it).
                                    onClick = if (account.showLinkForm) {
                                        actions.onCloseLinkForm
                                    } else {
                                        actions.onOpenLinkForm
                                    },
                                    enabled = !account.isLinking,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),

                                ) {
                                    Text(if (account.showLinkForm) "Close" else AccountCardCopy.LINK_BUTTON)
                                }
                                if (account.showLinkForm) {
                                    profileLinkDialog()
                                }
                              }
                            }
                        }

                        account.message?.let { msg ->
                            Text(
                                msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (account.messageIsError) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    // Audit 3-18 (Dec 2026): the revealed account code is its
                    // own card now, not a section inside the Account mega-card.
                    // The Account card held the nav row, the free-days text,
                    // sign in/out, the code field + warning, and the details —
                    // the whole screen, with Playback and the rest below the
                    // fold. The code card only exists while a key is revealed.
                    state.account.revealedKey?.let { key ->
                        var codeShown by remember(key) { mutableStateOf(false) }
                        // 3714: a shown code re-masks itself — Show is
                        // for reading/copying now, not leaving the full
                        // credential on screen for the next screenshot.
                        LaunchedEffect(codeShown) {
                            if (codeShown) {
                                delay(30_000)
                                codeShown = false
                            }
                        }
                        SettingsCard(title = "Account code", iconRes = R.drawable.ic_action_lock) {
                            // Context: masked = every group hidden (3714:
                            // not even the last four — the card is the
                            // first thing on screen after minting); Copy
                            // sits below, never trailing inside the field
                            // where it obscured/clipped the code itself.
                            OutlinedTextField(
                                value = if (codeShown) key.chunked(4).joinToString("  ")
                                    else maskedAccountCode(key),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Account code") },
                                textStyle = MaterialTheme.typography.bodySmall,
                                singleLine = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            // Honest, and it must stay honest: the warning names the transport the
                            // catalog in use actually speaks — plain HTTP in the clear, or TLS for
                            // the shipped default — instead of implying a protection the transport
                            // does not provide.
                            // Audit Q7 (Dec 2026): the warning is the most important text on
                            // the screen and was the hardest to read — 11sp in the dim error
                            // red. Brighter coral (RaddCoral400, 7.8:1) and one size up, so it
                            // reads at a glance. Coral here is warning text, not a destructive
                            // action (that stays Danger).
                            Text(
                                SettingsViewModel.revealWarning(state.effectiveServerUrl),
                                style = MaterialTheme.typography.bodySmall,
                                color = RaddCoral400,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val clipboard = LocalClipboardManager.current
                                // D2: copying ends the reveal (see above).
                                TextButton(
                                    onClick = {
                                        runCatching { clipboard.setText(AnnotatedString(key)) }
                                        actions.onHideRevealedKey()
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Copy") }
                                TextButton(
                                    onClick = { codeShown = !codeShown },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text(if (codeShown) "Hide" else "Show") }
                                TextButton(
                                    onClick = actions.onHideRevealedKey,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Done") }
                            }
                        }
                    }
                }
            }

            SettingsGroup(index = 1, visible = showPlaybackGroup) {
                SettingsGroupHeader(
                    text = "Video",
                    iconRes = R.drawable.ic_action_sliders,
                )
                if (showContentPreference) {
                    // The region row lives in its own card under Watching, not
                    // buried in Playback & Display: it is the one row the viewer needs
                    // after every region change, and it must be findable without
                    // scrolling past a dozen cards (Session 114).
                    // F5b (Batch A): the old title "Watching region" named a setting the
                    // card does not hold — the card picks the viewer's content
                    // preference (which region's catalog defaults apply), not a region
                    // to watch. The title now says what the card is.
                    // Mockup: the card carries its globe icon at the top-right, and
                    // the change link reads as a jade link with an arrow.
                    // 2027: one compact nav row — value + chevron right.
                    SettingsNavRow(
                        title = "What you watch",
                        subtitle = RegionChoices.byId(state.userRegion).preferenceLine(),
                        iconRes = R.drawable.ic_action_globe,
                        actionLabel = "Change",
                        onClick = onOpenRegionChoice,
                        value = RegionChoices.byId(state.userRegion).title,
                    )
                }
                if (showLanguages) {
                    // ── Languages ──────────────────────────────────────────────
                    // The ONE place that shows the languages in force. The Region
                    // card picks them, the player sheet changes them mid-title, and
                    // the Languages screen changes them here — all three write the
                    // same keys, and this card shows the effective values, so a
                    // viewer never has to guess which one won.
                    // Mockup: the card carries its translate icon at the top-right.
                    SettingsNavRow(
                        title = "Languages",
                        subtitle = "Sound: ${state.prefs.audioLanguage} · " +
                            "Subtitles: ${state.prefs.subtitleLang}.",
                        iconRes = R.drawable.ic_player_subtitles,
                        actionLabel = "Change languages",
                        onClick = onOpenLanguages,
                    )
                }
                if (showPlaybackDisplay) {
                    SettingsCard(title = "Screen", iconRes = R.drawable.ic_action_sun) {
                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        PreferenceRowTitle("Poster quality")
                        ChipRow(ImageQuality.entries.toList().map { it.label }, ImageQuality.entries.indexOf(state.prefs.imageQuality)) { idx ->
                            actions.onSetImageQuality(ImageQuality.entries.toList()[idx])
                        }
                        // UI audit (Nov 2026, Settings #2): the row never said what
                        // "Battery saver" does. It caps posters at 240px
                        // (UserPreferences.posterMaxWidthPx) against 640px High /
                        // 400px Medium — smaller posters, less data and battery.
                        Text(
                            "Save battery: small posters.",
                            style = settingsHelperStyle(),
                        )

                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        // Review fix: the title above this toggle repeated its own
                        // label ("Poster loading on mobile data" over "Load poster
                        // images over mobile data") — the toggle stands alone now,
                        // with a one-line helper in plain words.
                        SwitchRow(
                            checked = state.prefs.downloadOnMobileData,
                            onCheckedChange = actions.onSetDownloadOnMobileData,
                            label = "Posters on mobile data",
                            subtitle = "Small posters only.",
                            iconRes = R.drawable.ic_action_film,
                        )
                        // A keep is gated by the Wi-Fi-only switch in the Offline card above,
                        // not by this one — this switch only ever governed the thumbnails.

                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        // Review fix: same shape as the poster toggle — the "Data
                        // saver" title repeated the switch label, and the helper
                        // exposed server jargon ("the server is asked for its
                        // data-saving copy"). One line, plain words.
                        SwitchRow(
                            checked = state.prefs.dataSaver,
                            onCheckedChange = actions.onSetDataSaver,
                            label = "Save data",
                            subtitle = dataSaverSubtitle(state.prefs.dataSaver),
                            iconRes = R.drawable.ic_action_bar_chart,
                        )
                        // Data Saver mode (Dec 2026): the "Data used" readout
                        // — this session and all time, watched vs downloaded.
                        // A fresh install reads "0 B" everywhere, never blank.
                        Text(
                            "This session: ${QualityOption.formatBytes(state.dataUsage.sessionStreamedBytes)} watched · ${QualityOption.formatBytes(state.dataUsage.sessionDownloadedBytes)} downloaded",
                            style = settingsHelperStyle(),
                        )
                        Text(
                            "All time: ${QualityOption.formatBytes(state.dataUsage.totalStreamedBytes)} watched · ${QualityOption.formatBytes(state.dataUsage.totalDownloadedBytes)} downloaded",
                            style = settingsHelperStyle(),
                        )

                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        // Frame-audit O2 (29 Nov 2026): the old title
                        // read as if every download self-deletes in hours.
                        // The TTL only ever ages auto-fetched previews — a
                        // file the viewer explicitly kept is never
                        // auto-deleted (TtlPolicy) — so the title says
                        // previews, and the helper says what happens to
                        // each kind, plainly.
                        PreferenceRowTitle("Keep short previews")
                        ChipRow(KeepTtl.entries.map { it.label }, KeepTtl.entries.indexOf(state.prefs.keepTtl)) { idx ->
                            actions.onSetKeepTtl(KeepTtl.entries.toList()[idx])
                        }
                        // The retention is temp/cache-scoped (verified against
                        // TtlPolicy: the sweep only ever ages AUTO_PREVIEW bytes,
                        // and a file the viewer explicitly kept is never
                        // auto-deleted) — so the label says what it is, plainly.
                        Text(
                            "Previews delete by themselves.",
                            style = settingsHelperStyle(),
                        )

                    }
                }
                if (showAudio) {
                    // P1-15 (audit B-18): the 0–200% audio boost lives here
                    // now — its own Audio card, not a row inside Playback &
                    // display and not a slider in the player. The player only
                    // reads the stored level; this is the one place that
                    // writes it. Past 100% the gain is software boost, so the
                    // warning shows only while the level is above 100%.
                    SettingsCard(title = "Sound", iconRes = R.drawable.ic_player_volume_up) {
                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        // Mockup: the title and its percent share one row, the slider
                        // runs full-width below them. The percent stays neutral (M8):
                        // a readout is not a primary action, so it does not take jade.
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                PreferenceRowTitle("Sound level")
                                Text(
                                    audioLevelPercent(state.prefs.audioBoost),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            // Review fix: what the slider adjusts, in one line — the
                            // app's own playback volume, riding on the device volume.
                            Text(
                                "With phone volume.",
                                style = settingsHelperStyle(),
                            )
                            // Review fix: the thumb at 100% used to sit ~16dp from
                            // the screen edge, inside the back-gesture zone. The
                            // track is inset 12dp inside the 16dp card padding —
                            // 28dp from the viewport edge — and the touch area is
                            // 48dp tall.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                // ST-8 (Dec 2026): a drag moves the painted
                                // level only; the store is written once, when
                                // the thumb is released.
                                Slider(
                                    value = audioSliderValue.coerceIn(0f, AudioBoostUi.MAX_OFFERED_LEVEL),
                                    onValueChange = { value ->
                                        audioSliderValue = value
                                        actions.onSetAudioBoostPreview(value)
                                    },
                                    onValueChangeFinished = { actions.onSetAudioBoost(audioSliderValue) },
                                    valueRange = 0f..AudioBoostUi.MAX_OFFERED_LEVEL,
                                    steps = 39, // 5% stops, 100% is a stop
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        activeTickColor = MaterialTheme.colorScheme.onPrimary,
                                        inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                )
                            }
                        }
                        // Still worth saying: the boost rides on the viewer's own
                        // system volume, so the caption states what is applied, not
                        // what was asked — and the applied total is the requested
                        // level, the part above the player's ceiling coming from the
                        // enhancement processor.
                        Text(
                            AudioBoostUi.honestSummary(state.prefs.audioBoost, 1f),
                            style = settingsHelperStyle(),
                        )
                        if (state.prefs.audioBoost > 1f) {
                            Text(
                                "Too loud can hurt your ears.",
                                style = settingsHelperStyle(),
                            )
                        }

                        Text(
                            "Saved on this phone.",
                            style = settingsHelperStyle(),
                        )
                    }
                }
                if (showPlayer) {
                    // ── Player defaults ──────────────────────────────────────
                    // The switches the player itself obeys (plan §5 step 10, P36): autoplay-next
                    // gates the auto-advance, autoplay-previews gates the Home hero, default
                    // quality is the rung a new title starts on when Play was Auto, and subtitle
                    // size is the same number the player sheet's slider writes.
                    SettingsCard(title = "Player", iconRes = R.drawable.ic_player_play) {
                        SwitchRow(
                            checked = state.prefs.autoplayNext,
                            onCheckedChange = actions.onSetAutoplayNext,
                            label = "Auto-play next episode",
                            subtitle = autoplayNextSubtitle(state.prefs.autoplayNext),
                            iconRes = R.drawable.ic_player_skip_next,
                        )
                        SwitchRow(
                            checked = state.prefs.autoplayPreviews,
                            onCheckedChange = actions.onSetAutoplayPreviews,
                            label = "Page auto scroll",
                            subtitle = autoplayPreviewsSubtitle(state.prefs.autoplayPreviews),
                            iconRes = R.drawable.ic_player_play,
                        )
                        // P2-5 (B-23): auto-enter picture-in-picture, on by
                        // default for VOD. The system setting still wins at
                        // entry time, and live never auto-enters.
                        SwitchRow(
                            checked = state.prefs.autoPip,
                            onCheckedChange = actions.onSetAutoPip,
                            label = "Small window",
                            subtitle = "Video stays in a small window when you leave.",
                            iconRes = R.drawable.ic_player_pip,
                        )

                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        PreferenceRowTitle("Quality")
                        val qualityBands = listOf("auto", "480p", "720p", "1080p", "2160p")
                        val qualityLabels = listOf("Auto", "480p", "720p", "1080p", "4K")
                        ChipRow(qualityLabels, qualityBands.indexOf(state.prefs.defaultQuality).coerceAtLeast(0)) { idx ->
                            actions.onSetDefaultQuality(qualityBands[idx])
                        }
                        // UI audit (Nov 2026, Settings #3): "Auto lets the player
                        // pick" never said what Auto starts at on Wi-Fi. Player-side
                        // confirmation (PlayerPolicyBridge.configure, Start-low):
                        // Auto arms on the cheapest rung and climbs on measured
                        // throughput — so Auto starts low. A fixed choice keeps its
                        // band exactly.
                        Text(
                            "Auto fits your internet.",
                            style = settingsHelperStyle(),
                        )

                        Spacer(Modifier.height(RaddTokens.Space.Sm))
                        PreferenceRowTitle("Subtitle size")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "${state.prefs.subtitleSizePercent}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            // Parent fixup (Nov 2026): the same edge hazard the
                            // Audio slider had — the thumb at 100% sat ~16dp from
                            // the screen edge, inside the back-gesture zone. Same
                            // fix: the track is inset 12dp inside the 16dp card
                            // padding (28dp from the viewport edge) and the touch
                            // area is 48dp tall. The % label keeps its place at the
                            // row's start; only the slider moves.
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                // ST-8 (Dec 2026): same as the audio slider —
                                // preview while dragging, persist on release.
                                Slider(
                                    value = subtitleSliderValue,
                                    onValueChange = { value ->
                                        subtitleSliderValue = value
                                        actions.onSetSubtitleSizePreview(value.toInt())
                                    },
                                    onValueChangeFinished = {
                                        actions.onSetSubtitleSize(subtitleSliderValue.toInt())
                                    },
                                    valueRange = 50f..200f,
                                    steps = 29, // 5% stops
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        activeTickColor = MaterialTheme.colorScheme.onPrimary,
                                        inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                )
                            }
                        }
                        Text(
                            "Starts from next video.",
                            style = settingsHelperStyle(),
                        )
                        // APK4634: style beside size — black plate
                        // was player-sheet only, Settings showed
                        // size alone. Same store as the sheet.
                        SwitchRow(
                            checked = state.prefs.subtitleBackground,
                            onCheckedChange = actions.onSetSubtitleBackground,
                            label = "Subtitle black background",
                            subtitle = "Black plate behind subtitle text.",
                            iconRes = R.drawable.ic_player_subtitles,
                        )
                    }

                    // MX #7 — Kids Lock: the parent PIN + mode. Its card owns the
                    // whole flow (setup, enter, exit, change, remove); the pad is
                    // PinPadDialog, the decisions are KidsLockViewModel's.
                }
                if (showKidsLock) {
                    // ST-5 (Dec 2026): the deep-link target from Profile's
                    // Kids Lock row — the card reports its window position
                    // so the screen can scroll to it, the same shape as
                    // the contact card below.
                    Box(
                        modifier = Modifier
                            .bringIntoViewRequester(kidsLockBringIntoView)
                            .onGloballyPositioned {
                                kidsLockCardTopInWindow = it.boundsInWindow().top
                            },
                    ) {
                        kidsLockCard()
                    }
                }
                if (showWatchHistory) {
                    // ── Watch history ────────────────────────────────────────────────
                    // The history is this device's own record; Settings is where a viewer
                    // looks for a list that is not a catalog rail.
                    SettingsNavRow(
                        title = "Watch history",
                        subtitle = "All watched, newest first.",
                        iconRes = R.drawable.ic_action_history,
                        actionLabel = "Open history",
                        onClick = onOpenWatchHistory,
                    )
                }
            }

            SettingsGroup(index = 2, visible = showDownloadsGroup) {
                SettingsGroupHeader(
                    text = "Downloads",
                    iconRes = R.drawable.ic_action_download,
                )
                if (showOffline) {
                    // ── Downloads entry ────────────────────────────────────────
                    if (features.downloads) {
                        SettingsCard(title = "Saved videos", iconRes = R.drawable.ic_action_download) {
                            Text(
                                "Downloads and phone space.",
                                style = settingsHelperStyle(),
                            )
                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                            SwitchRow(
                                checked = state.prefs.wifiOnlyDownloads,
                                onCheckedChange = actions.onSetWifiOnlyDownloads,
                                label = "Download only on Wi-Fi",
                                subtitle = wifiOnlyDownloadsSubtitle(state.prefs.wifiOnlyDownloads),
                                iconRes = R.drawable.ic_action_download,
                            )
                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                            SwitchRow(
                                checked = state.prefs.autoDeleteWatched,
                                onCheckedChange = actions.onSetAutoDeleteWatched,
                                label = "Delete watched downloads",
                                subtitle = "Finished downloads delete themselves.",
                                iconRes = R.drawable.ic_action_history,
                            )
                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                            SwitchRow(
                                checked = state.prefs.smartDownloadsEnabled,
                                onCheckedChange = actions.onSetSmartDownloadsEnabled,
                                label = "Auto next episode",
                                subtitle = "Next episode saves on Wi-Fi.",
                                iconRes = R.drawable.ic_action_star,
                            )
                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                            SwitchRow(
                                checked = state.prefs.smartDownloadScheduleEnabled,
                                onCheckedChange =
                                    actions.onSetSmartDownloadScheduleEnabled,
                                label = "Auto episodes at night only",
                                subtitle = smartScheduleSubtitle(
                                    state.prefs.smartDownloadScheduleEnabled,
                                ),
                                iconRes = R.drawable.ic_action_history,
                            )
                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                            // REA #5 (Netflix, Nov 2026): the Downloads For You
                            // budget — how much space the automatic downloads may
                            // use. The runner counts only episodes still on the
                            // device, and an episode whose size the server never
                            // stated counts as nothing, never as a guess.
                            // UI audit (Nov 2026, Settings #4): the budget label was
                            // a grey 12sp caption while every other ChipRow title
                            // uses PreferenceRowTitle — the chips looked untitled.
                            PreferenceRowTitle("Most auto downloads")
                            ChipRow(
                                options = DOWNLOADS_FOR_YOU_CAP_OPTIONS_GB.map { "$it GB" },
                                selectedIndex = DOWNLOADS_FOR_YOU_CAP_OPTIONS_GB
                                    .indexOf(state.prefs.downloadsForYouCapGb)
                                    .takeIf { it >= 0 } ?: 1,
                                onSelect = { idx ->
                                    actions.onSetDownloadsForYouCapGb(DOWNLOADS_FOR_YOU_CAP_OPTIONS_GB[idx])
                                },
                            )
                            Text(
                                "Full? Delete an episode or allow more.",
                                style = settingsHelperStyle(),
                            )
                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                            SettingsNavRow(
                                title = "View downloads",
                                subtitle = null,
                                iconRes = R.drawable.ic_action_folder,
                                actionLabel = "View downloads",
                                onClick = onOpenDownloads,
                                divider = false,
                            )
                        }
                    }
                }
            }

            SettingsGroup(index = 3, visible = showAboutGroup) {
                SettingsGroupHeader(
                    text = "About",
                    iconRes = R.drawable.ic_action_info,
                )
                if (showHelp) {
                    // ── Help ───────────────────────────────────────────────────────
                    // Read help first, write to us second: most questions are answered on
                    // the Help screen, and the Contact form is for a person's own problem.
                    SettingsNavRow(
                        title = "Help",
                        subtitle = if (state.paywallVisible) {
                            "Watch, download & Premium help."
                        } else {
                            "Watch & download help."
                        },
                        iconRes = R.drawable.ic_action_help_outline,
                        actionLabel = "Open help",
                        onClick = onOpenHelp,
                    )
                }
                if (showContact) {
                    // ── Contact us ───────────────────────────────────────────────────
                    // D2: the deep-link target from Help's Contact row — the card
                    // reports its window position so the screen can scroll to it.
                    SettingsNavRow(
                        title = "Contact us",
                        subtitle = "Get help or report a problem.",
                        iconRes = R.drawable.ic_action_mail,
                        actionLabel = "Write to us",
                        onClick = actions.onOpenContactForm,
                        modifier = Modifier.onGloballyPositioned {
                            contactCardTopInWindow = it.boundsInWindow().top
                        },
                    )
                        state.contact.message?.let { msg ->
                            Text(
                                msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.contact.messageIsError) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        if (state.contact.showForm) {
                            ContactDialog(
                                email = state.disclaimer.effective().email,
                                onDismiss = actions.onCloseContactForm,
                                // ST-7 (Dec 2026): a phone with no mail app
                                // used to fail silently — the snackbar says so.
                                onEmailFailed = {
                                    snackbarScope.launch {
                                        snackbarHostState.showRaddSnackbar(
                                            "No email app — copy the address.",
                                        )
                                    }
                                },
                            )
                        }
                }
                if (showDisclaimer) {
                    // ── Disclaimer ───────────────────────────────────────────────────
                    // The card shows the effective disclaimer: the panel's text when
                    // the operator wrote one, else the shipped default — so there is
                    // always one to read, and "No disclaimer published yet" can no
                    // longer happen.
                    // Settings review (Nov 2026, D10): each of the three Info
                    // cards gets an icon that says what it is — the disclaimer is
                    // a document, the totals are analytics, About keeps the "i".
                    SettingsNavRow(
                        title = "Disclaimer",
                        subtitle = "Read the full disclaimer.",
                        iconRes = R.drawable.ic_action_info,
                        actionLabel = "Read disclaimer",
                        onClick = actions.onOpenDisclaimer,
                    )
                    run {
                        val disclaimer = state.disclaimer.effective()
                        if (state.showDisclaimer) {
                            DisclaimerDialog(
                                disclaimer = disclaimer,
                                confirmLabel = "Close",
                                onConfirm = actions.onCloseDisclaimer,
                                onDismissRequest = actions.onCloseDisclaimer,
                            )
                        }
                    }
                }
                if (showAnalytics) {
                    // ── Anonymous usage totals (Tracking A) ──────────────────────
                    // Totals only: how many plays, how often playback fails, how
                    // often the app crashes. No name, number, location, title, or
                    // search — and the switch is the same answer the first-run
                    // dialog asked, changeable here at any time.
                    SettingsCard(title = "Privacy", iconRes = R.drawable.ic_action_lock) {
                        Text(
                            "We count plays and problems, and send crash reports (error details only) so crashes get fixed. " +
                                "No name, no account. We count which video and quality played, so bad videos get fixed.",
                            style = settingsHelperStyle(),
                        )
                        SwitchRow(
                            checked = state.analyticsConsent == true,
                            onCheckedChange = actions.onSetAnalyticsConsent,
                            label = "Count plays",
                            iconRes = R.drawable.ic_action_bar_chart,
                        )
                    }
                }
                // ── Help keep links working (device prober, design §5) ────────
                // While the app is in use with internet on, the phone quietly
                // checks a few video links (a few kilobytes each) so broken
                // links get replaced. No personal information is sent. Off
                // stops the checks and the reports; the app works the same
                // without it. Default OFF: the user chooses (consent).
                // The operator can also stop the
                // whole fleet from the panel, with no app update.
                if (showProbe) {
                    SettingsCard(title = "Help fix broken videos", iconRes = R.drawable.ic_action_refresh) {
                        Text(
                            "This is OFF until you turn it on. " +
                                "When ON, your phone quietly checks a few " +
                                "videos on your internet so broken " +
                                "ones get fixed. No personal data. " +
                                "Works on Wi-Fi and mobile data. A small " +
                                "small file (under 256 KB) " +
                                "may download; turning this OFF " +
                                "deletes it. Turn it off anytime.",
                            style = settingsHelperStyle(),
                        )
                        if (state.helperRewardEnabled) {
                            Text(
                                "Reward: keep this ON and finish " +
                                    state.helperRewardTasks +
                                    " real checks in a day, get " +
                                    state.helperRewardHours +
                                    " hours Premium free. Only real checks count.",
                                style = settingsHelperStyle(),
                            )
                        }
                        if (state.probeEnabled) {
                            Text(
                                "This is ON now.",
                                style = settingsHelperStyle(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        SwitchRow(
                            checked = state.probeEnabled,
                            onCheckedChange = actions.onSetProbeEnabled,
                            label = "Help fix broken videos",
                            iconRes = R.drawable.ic_action_check,
                        )
                        if (state.helperPackVersion > 0) {
                            Text(
                                "Small file v" + state.helperPackVersion +
                                    " is on this phone (small file, " +
                                    "checks only).",
                                style = settingsHelperStyle(),
                            )
                            TextButton(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = actions.onDeleteHelperPack,
                            ) { Text("Delete small file") }
                        }
                    }
                }
                if (showAbout) {
                    // ── About / Disclaimer (accurate, no misleading claims) ─────
                    SettingsCard(
                        title = com.raddstream.app.ui.theme
                            .LocalAppDesign.current.aboutTitle.ifBlank {
                                Brand.copy("settings_about_heading", "About ${Brand.name}")
                            },
                        iconRes = R.drawable.ic_action_info,
                    ) {
                        val design = com.raddstream.app.ui.theme
                            .LocalAppDesign.current
                        val settingsContext = LocalContext.current
                        Text(
                            design.aboutText.ifBlank {
                                design.tagline.ifBlank {
                                    Brand.copy(
                                        "settings_about_body",
                                        "Movies, shows and live TV, all in one place.",
                                    )
                                }
                            },
                            style = settingsHelperStyle(),
                        )
                        if (design.contactText.isNotBlank()) Text(
                            design.contactTitle.ifBlank { "Contact" } +
                                ": " + design.contactText,
                            style = settingsHelperStyle())
                        if (design.supportText.isNotBlank()) Text(
                            design.supportTitle.ifBlank { "Support" } +
                                ": " + design.supportText,
                            style = settingsHelperStyle())
                        if (design.supportEmail.isNotBlank()) Text(
                            design.supportEmail,
                            style = settingsHelperStyle())
                        if (design.privacyText.isNotBlank()) Text(
                            design.privacyTitle.ifBlank { "Privacy" } +
                                ": " + design.privacyText,
                            style = settingsHelperStyle())
                        if (design.termsText.isNotBlank()) Text(
                            design.termsTitle.ifBlank { "Terms" } +
                                ": " + design.termsText,
                            style = settingsHelperStyle())
                        if (design.footerText.isNotBlank()) Text(
                            design.footerText,
                            style = settingsHelperStyle())
                        // Codec pack entry: status, delete, repair.
                        val codecBundled = com.raddstream.app.player
                            .FfmpegSupport.isSoftwareAudioAvailable
                        Text(
                            when {
                                codecBundled ->
                                    "More video types: ready"
                                design.codecPackEnabled ->
                                    design.codecSetupText.ifBlank {
                                        com.raddstream.app.data.CodecPack
                                            .SETUP_TEXT
                                    }
                                else -> "More video types: " +
                                    "normal videos ready"
                            },
                            style = settingsHelperStyle(),
                        )
                        Row {
                            // Scope B: deleting the pack (recursive
                            // library delete) and enqueueing setup
                            // (panel-config write) are file I/O, so
                            // they run on IO in the same order as
                            // before — delete first, then enqueue —
                            // and only the toast returns to Main.
                            TextButton(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = {
                                snackbarScope.launch(
                                    kotlinx.coroutines.Dispatchers.IO) {
                                    com.raddstream.app.work.CodecPackWorker
                                        .deletePack(settingsContext)
                                    kotlinx.coroutines.withContext(
                                        kotlinx.coroutines.Dispatchers.Main) {
                                        android.widget.Toast.makeText(
                                            settingsContext,
                                            "More video types removed",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            }) { Text("Remove") }
                            TextButton(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = {
                                snackbarScope.launch(
                                    kotlinx.coroutines.Dispatchers.IO) {
                                    com.raddstream.app.work.CodecPackWorker
                                        .deletePack(settingsContext)
                                    val started = com.raddstream.app.work
                                        .CodecPackWorker
                                        .enqueue(settingsContext, design)
                                    kotlinx.coroutines.withContext(
                                        kotlinx.coroutines.Dispatchers.Main) {
                                        android.widget.Toast.makeText(
                                            settingsContext,
                                            if (started) {
                                                design.codecSetupText.ifBlank {
                                                    com.raddstream.app.data
                                                        .CodecPack.SETUP_TEXT
                                                }
                                            } else {
                                                "More video types: " +
                                                    "normal videos ready"
                                            },
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            }) { Text("Repair") }
                        }
                        // Limrun 3472: the painted line carries version
                        // name AND build number — "Version 0.1.0" alone
                        // never said which build a viewer runs. The theme
                        // name still sits behind a tap on the line.
                        Text(
                            aboutVersionLine(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.heightIn(min = 48.dp).clickable(
                                role = Role.Button,
                                onClickLabel = if (showBuildDetails) "Hide details" else "More about this app",
                            ) {
                                // APK4510: shipped APK is a debug build, so
                                // one tap exposed debug/advanced doors to
                                // any viewer. Seven taps reveal, tap again
                                // hides; plain version line stays simple.
                                if (showBuildDetails) {
                                    showBuildDetails = false
                                    aboutVersionTaps = 0
                                } else {
                                    aboutVersionTaps++
                                    if (aboutVersionTapReveals(aboutVersionTaps)) {
                                        showBuildDetails = true
                                    }
                                }
                            },
                        )
                        // ST5: the brief's line, under the version — the screen's
                        // sign-off, not a setting.
                        Text(
                            "Made for watching.",
                            style = settingsHelperStyle(),
                        )
                        // Round 6: the build details expand/collapse with
                        // AnimatedVisibility — fade + vertical expand on the
                        // expressive specs, so the section grows instead of
                        // appearing. Under reduced motion it is instant.
                        AnimatedVisibility(
                            visible = showBuildDetails,
                            enter = fadeIn(
                                animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                            ) + expandVertically(
                                animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
                            ),
                            exit = fadeOut(
                                animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                            ) + shrinkVertically(
                                animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
                            ),
                        ) {
                            Column {
                                Text(
                                    aboutBuildDetailsLine(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                // Lane B (24 Dec 2026): last playback
                                // failure class, behind the version tap
                                // only — never host/recipe words for a
                                // normal user.
                                val lastStartError by PlayerSessionStore.Instance
                                    .lastStartError.collectAsState()
                                lastPlaybackDiagnosticLine(lastStartError)?.let { diagnostic ->
                                    Text(
                                        diagnostic,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                // 23 Dec: the debug doors were wired in
                                // NavGraph and passed here but never
                                // rendered. They live behind the version
                                // tap, debug builds only. The internal
                                // Diagnostics row is NOT here: it renders
                                // below, outside this harness.
                                if (showDebugHarness(BuildConfig.DEBUG, showBuildDetails)) {
                                    // Debug-only forced-fallback proof:
                                    // force-fail the best host copy so
                                    // Limrun sees silent fallback play.
                                    var forceFailBest by androidx.compose.runtime.remember {
                                        androidx.compose.runtime.mutableStateOf(
                                            DebugForceFail.forceFailBest)
                                    }
                                    SettingsNavRow(
                                        title = "Force fail best host",
                                        subtitle = if (forceFailBest) "On — fallback proof"
                                            else "Off",
                                        iconRes = R.drawable.ic_action_check,
                                        actionLabel = "Force fail best host",
                                        onClick = {
                                            forceFailBest =
                                                DebugForceFail.toggleForceFailBest()
                                        },
                                    )
                                }
                            }
                        }
                        // Internal only (31 Dec 2026): Host Debug row.
                        // showDiagnostics is HostDebugGate.ENABLED
                        // (NavGraph), so flipping the gate off removes
                        // this row and the route. It must render
                        // OUTSIDE showDebugHarness (always false) and
                        // outside the seven-tap build-details block,
                        // or the page is unreachable in release.
                        if (showDiagnostics) {
                            SettingsNavRow(
                                title = "Diagnostics",
                                subtitle = "Internal test",
                                iconRes = R.drawable.ic_action_info,
                                actionLabel = "Diagnostics",
                                onClick = onOpenDiagnostics,
                                divider = false,
                            )
                        }
                    }
                }
                if (showAdvancedCard) {
                    // ── Advanced ───────────────────────────────────────────────
                    // Audit #51: the catalog switcher lives behind Advanced, so a
                    // casual tap can never disconnect the app from its catalog.
                    SettingsNavRow(
                        title = if (showAdvanced) "Hide more settings" else "More settings",
                        subtitle = "Internet.",
                        iconRes = R.drawable.ic_action_sliders,
                        actionLabel = if (showAdvanced) "Hide more settings" else "More settings",
                        onClick = { showAdvanced = !showAdvanced },
                    )
                    // Round 6: the Advanced section expands/collapses with
                    // AnimatedVisibility — fade + vertical expand on the
                    // expressive specs, so the catalog card grows instead of
                    // appearing. Under reduced motion it is instant.
                    AnimatedVisibility(
                        visible = showAdvanced,
                        enter = fadeIn(
                            animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                        ) + expandVertically(
                            animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
                        ),
                        exit = fadeOut(
                            animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                        ) + shrinkVertically(
                            animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
                        ),
                    ) {
                                    // ── Connection ──────────────────────────────────────
                                    SettingsCard(title = "Internet", iconRes = R.drawable.ic_action_globe) {
                                        // The address is never printed here: a saved catalog reads as
                                        // "Connected", and the field opens only when the viewer asks
                                        // to change it. The save still tests the address before it
                                        // keeps it, and the test's message never includes the address
                                        // either.
                                        if (!state.showServerField) {
                                            Text(
                                                // 3892 honest: saved URL is not proof
                                                // server answers (default catalog
                                                // search failed while "Connected").
                                                text = when { state.effectiveServerUrl.isBlank() -> "Not connected yet."; state.serverConnected == true -> "Connected."; state.serverConnected == false -> "Saved. Cannot connect right now."; else -> "Saved. Checking…" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.height(RaddTokens.Space.Sm))
                                            OutlinedButton(onClick = actions.onRevealServerField, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            ) {
                                                Text("Change")
                                            }
                                        } else {
                                            OutlinedTextField(
                                                value = state.serverUrl,
                                                onValueChange = actions.onServerUrlChanged,
                                                label = { Text("Address") },
                                                supportingText = { Text("https://example.com") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            state.testMessage?.let { msg ->
                                                Text(
                                                    text = msg,
                                                    color = if (state.testIsError) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                            Button(
                                                shape = RaddTokens.Shape.Pill,
                                                onClick = actions.onTestAndSaveServer,
                                                enabled = !state.isTesting && state.serverUrl.isNotBlank(),
                                                // Robo run 5: the disabled text on this button read
                                                // 2.98:1 — see DisabledButtonContentAlpha.
                                                colors = ButtonDefaults.buttonColors(
                                                    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(
                                                        alpha = DisabledButtonContentAlpha,
                                                    ),
                                                ),
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),

                                            ) {
                                                if (state.isTesting) {
                                                    CircularProgressIndicator(Modifier.size(RaddTokens.Spinner.Inline), strokeWidth = RaddTokens.Spinner.StrokeInline, color = MaterialTheme.colorScheme.onPrimary)
                                                } else {
                                                    Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = "Check", modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Save")
                                                }
                                            }
                                            // Settings review (Nov 2026, D6): the
                                            // field is a door that closes — Cancel
                                            // returns to the calm summary line, and
                                            // a successful Save closes it too
                                            // (see hideServerField).
                                            TextButton(
                                                onClick = actions.onHideServerField,
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),

                                            ) {
                                                Text("Cancel")
                                            }
                                        }

                                        // No counts here: works/releases/links are the operator's numbers,
                                        // not something a viewer needs to see on their own Settings screen.
                                        // The save above still tests the address for its own message.
                                    }

                    }
                }
            }

            // ST5: a query that matches nothing says so, with a way back —
            // a dead end with no exit is worse than no search at all.
            // The card does NOT animate its size in: it is a filter
            // result, and the filter is instant. (Fixup 2 first blamed
            // the size spring for the test failure, but DIAG3 proved the
            // real cause — the hidden groups' wrappers kept layout height
            // and pushed this card below the fold. Fixup 3's early return
            // in SettingsGroup is the cure; the instant appearance stays
            // because a filter result should never spring in.)
            if (searchQuery.isNotBlank() && !anyCardVisible) {
                SettingsCard(title = "No results", animateSize = false) {
                    Text(
                        "No match for \"$searchQuery\".",
                        style = settingsHelperStyle(),
                    )
                    // No Clear button: the search field X already clears.
                }
            }
        }
            // ST6: the load-error overlay — the J1 pattern. The settings stay
            // visible behind the scrim (the column above is dimmed to 0.38),
            // the scrim eats taps, and the card names the failure + offers Retry.
            // The veil is invisible to TalkBack (clearAndSetSemantics) and the
            // card is its SIBLING, not its child — clearAndSetSemantics on a
            // parent hides the whole subtree, card included, so the card would
            // never be announced (and no test could find its text).
            // Round 6: the load-error overlay fades + scales in on the
            // expressive effects spec (the card starts at 0.96x and settles
            // to 1.0x) instead of appearing instantly. Under reduced motion
            // it is instant. In Paparazzi the error is present from the
            // first composition, so no enter animation runs and the golden
            // captures the settled state.
            AnimatedVisibility(
                visible = state.loadError != null,
                enter = fadeIn(
                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                ) + scaleIn(
                    initialScale = 0.96f,
                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                ),
                exit = fadeOut(
                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                ) + scaleOut(
                    targetScale = 0.96f,
                    animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
                ),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    // The veil only: full-screen scrim, eats taps, hidden
                    // from TalkBack. A sibling of the card, so the card's
                    // semantics survive.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                            .clickable(interactionSource = null, indication = null) { }
                            .clearAndSetSemantics { },
                    ) { }
                    Surface(
                        shape = RaddTokens.Shape.Card, // Lane9 grouped family
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_cloud_off),
                                contentDescription = "Cloud off",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                "Couldn't load settings",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                state.loadError ?: "",
                                style = settingsHelperStyle(),
                            )
                            Button(
                                shape = RaddTokens.Shape.Pill,
                                onClick = actions.onRetryLoad,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * P1-14 (B-39): one header per group — the M3 list-item leading icon + the
 * 16sp SemiBold group title. The 40dp pastel circle is gone: it read as
 * 2023, and the section's identity lives in the icon + title, once, not
 * on every card. The icon is a plain 24dp glyph in onSurfaceVariant —
 * no tint per group, no background disc.
 */
@Composable
private fun SettingsGroupHeader(
    text: String,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
) {
    // 2027 redesign: a quiet small-caps section label, not a second card
    // title. The word itself is unchanged (search/tests read it); the
    // tracking + jade tile carry the hierarchy. 34dp tile, one line.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Xs)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp) // token-exempt: header tile aligns with row tiles (34+12)
                .clip(RaddTokens.Shape.Thumb) // Lane9: 34dp header tile, Thumb tier
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(RaddTokens.Icon.Lg),
            )
        }
        Text(
            text,
            style = settingsGroupTitleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * ST1/ST2 (round 2): one group — its staggered entrance + its
 * AnimatedVisibility live here, so the body reads as five group calls.
 * The entrance is Home's rail pattern: in inspection mode the group
 * renders immediately, because Paparazzi never advances its frozen clock
 * — in a golden every group would otherwise stay invisible. On a phone
 * each group fades + slides in [SettingsGroupStaggerMs] after the previous
 * one; under reduced motion there is no stagger and no slide, only an
 * instant fade.
 *
 * P1-14 (B-39): the mega-card is gone. The group is ONE flat surface
 * (surfaceContainer, no border, no radius step) and the cards inside it
 * are transparent rows separated by dividers — the ramp used to read
 * background -> shell (surfaceContainerHigh + 1dp outlineVariant border)
 * -> card (surfaceContainerHighest), three tonal steps with double 16dp
 * insets. The [visible] flag is the search filter, and it is INSTANT
 * now: a filtered-out group is NOT emitted at all (see the early return
 * below), so it takes no layout space and leaves no column gap — the
 * old shape kept the group's AnimatedVisibility in the column with an
 * empty `if (visible)` inside it, and the wrapper kept layout height
 * (DIAG3: a no-match query left the no-results card at y=435..470,
 * clipped at the viewport edge, so the test read it as not displayed).
 * The AnimatedVisibility below is the entrance only (keyed on `entered`,
 * which never flips back), so the filter can never replay the entrance
 * slide on keystroke — and `entered` is remembered ABOVE the early
 * return, so hiding a group and showing it again does not replay its
 * entrance either.
 */
@Composable
private fun SettingsGroup(
    index: Int,
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inInspectionMode = LocalInspectionMode.current
    val reduceMotion = rememberReduceMotion()
    // Round 6: the entrance runs on the theme's motionScheme — the
    // expressive spatial spring (which overshoots and settles) for the
    // slide and the expressive effects spring for the fade. Same token
    // values RaddMotion carried, now read from the M3 contract itself.
    val motionScheme = MaterialTheme.motionScheme
    var entered by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (inInspectionMode || reduceMotion) return@LaunchedEffect
        delay(minOf(index, 4) * SettingsGroupStaggerMs)
        entered = true
    }
    // P1-14 fixup 3 (B-39): a filtered-out group is not emitted — no
    // AnimatedVisibility wrapper, no column gap, no layout height. The
    // early return sits AFTER the entrance state above, so `entered`
    // survives a hide/show cycle and the entrance never replays.
    if (!visible) return
    AnimatedVisibility(
        visible = entered,
        // Batch6: fade only — the slide overshot over the group/header
        // above and read as header overlap while scrolling.
        enter = fadeIn(
            animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
        ),
        exit = fadeOut(
            animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
        ) + if (reduceMotion) {
            ExitTransition.None
        } else {
            slideOutVertically(
                targetOffsetY = { it / 4 },
                animationSpec = motionScheme.defaultSpatialSpec(),
            )
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Lane9: Group 24dp — the same grouped-card family as
                // Profile/Search. The old 28dp literal (comment said
                // 20dp) made Settings the odd screen out.
                .clip(RaddTokens.Shape.Card)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 1f))
                .border(
                    RaddTokens.Border.Hairline,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    RaddTokens.Shape.Card,
                )
                .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xs),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            content()
        }
    }
}

/** 2027 redesign: the one icon tile every settings row/card leads with. */
@Composable
private fun SettingsIconTile(@DrawableRes iconRes: Int, size: androidx.compose.ui.unit.Dp = 34.dp) { // MovieBox: 34 tile + 12 gap = divider's 46dp start
    Box(
        modifier = Modifier
            .size(size)
            .clip(RaddTokens.Shape.Input) // Lane9 grouped family, was 12dp literal
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(21.dp) // family icon in 34 tile,
        )
    }
}

/**
 * 2027 redesign: one tappable destination as a compact 60dp icon-led row —
 * icon tile, title + one-line subtitle, current value and chevron on the
 * right. Replaces the stacked text block + full-width outline button shape
 * (Content preference, Languages, Help, ...). [actionLabel] is the spoken
 * action ("Change languages"); the painted title stays the setting's name.
 * No fixed height: heightIn(min) only, so large fonts grow the row.
 */
@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String?,
    @DrawableRes iconRes: Int,
    actionLabel: String,
    onClick: () -> Unit,
    value: String? = null,
    divider: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (divider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                thickness = RaddTokens.Divider.Hairline,
                modifier = Modifier.padding(start = 46.dp) // token-exempt: 34 icon tile + 12 gap,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RaddTokens.Shape.Card) // Lane9: 16dp row family, was 14dp literal
                .clickable(role = Role.Button, onClickLabel = actionLabel) { onClick() }
                .padding(vertical = RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            SettingsIconTile(iconRes)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = settingsRowTitleStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = settingsHelperStyle(),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // APK4757 large font: value rides under the title
                // instead of squeezing it into overlap/truncation.
                if (value != null &&
                    androidx.compose.ui.platform.LocalDensity.current
                        .fontScale > 1.15f
                ) {
                    Text(
                        value,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (value != null &&
                androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f
            ) {
                // Large font: the value wraps inside its own share
                // instead of squeezing the title to a stub.
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 112.dp), // value never squeezes title
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_action_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    // The Account hero carries its own heading, so its card paints none —
    // the old screen said "Account" three times in one viewport.
    showTitle: Boolean = true,
    // Kept for call-site compatibility; size animation is deliberately
    // NOT applied any more (see below).
    animateSize: Boolean = true,
    content: @Composable () -> Unit,
) {
    // 2027 redesign + 3685 overlap root fix: this card used to carry
    // animateContentSize (spatial spring, overshoot) AROUND content that
    // itself expands via AnimatedVisibility/expandVertically. Two nested
    // size animations meant the card's animated height lagged the real
    // content height, clipping it into a collapsed-height block where
    // labels/fields painted over each other (Settings > Account details).
    // One animation owner only: AnimatedVisibility animates the door,
    // the card always measures at full content height. No fixed heights.
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            thickness = RaddTokens.Divider.Hairline,
            modifier = Modifier.padding(start = if (iconRes != null) 46.dp else 0.dp) // token-exempt: 34 icon tile + 12 gap,
        )
        Column(
            modifier = Modifier.padding(top = RaddTokens.Space.Md, bottom = RaddTokens.Space.Md),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            if (showTitle) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
                ) {
                    if (iconRes != null) SettingsIconTile(iconRes)
                    Text(
                        title,
                        style = settingsRowTitleStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // Content keeps the full card width (chips/sliders/fields
            // need it on small phones); the icon tile + inset divider
            // carry the grouping, not a deep indent.
            Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                content()
            }
        }
    }
}

/**
 * MX #7 — Kids Lock: one step of the PIN flow the card is in. Setup is
 * two entries (first, confirm); change is three (current, new,
 * confirm); enter, exit and remove are one. The card holds the step +
 * the entries typed so far; the ViewModel decides each one.
 */
private enum class KidsLockStep {
    SETUP_FIRST, SETUP_CONFIRM, ENTER, EXIT, CHANGE_CURRENT, CHANGE_NEW, CHANGE_CONFIRM, REMOVE
}

/**
 * MX #7 — Kids Lock: the card in Settings.
 *
 * Three states, three button sets: no PIN yet → set one up; PIN set,
 * mode off → enter the mode, change the PIN, or remove the lock; mode
 * on → exit the mode or change the PIN. Every transition is PIN-gated
 * through [KidsLockViewModel] — the card never compares a PIN itself,
 * and the pad ([PinPadDialog]) is the only place digits are entered.
 * Forgot PIN recovers with the account code ([KidsForgotPinDialog]):
 * verified against a salted hash only, never displayed, and a reset
 * returns to the locked gate — no clear-data path exists.
 */
@Composable
private fun KidsLockCard(viewModel: KidsLockViewModel) {
    val pinSet by viewModel.pinSet.collectAsState(initial = false)
    val modeActive by viewModel.modeActive.collectAsState(initial = false)
    val recoverySet by viewModel.recoverySet.collectAsState(initial = false)
    var forgotPin by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<KidsLockStep?>(null) }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var currentPin by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    SettingsCard(title = "Kids Lock", iconRes = R.drawable.ic_action_lock) {
        Text(
            when {
                modeActive -> "Kids Mode ON. Family titles only."
                pinSet -> "Kids Lock set. Mode off."
                else -> "Family titles only. PIN locks Settings."
            },
            style = settingsHelperStyle(),
        )
        Text(
            when {
                !pinSet ->
                    "Forgot PIN later? Your account code resets it — save that code."
                recoverySet ->
                    "Forgot PIN? Reset it with your account code on the PIN screen."
                else ->
                    "Forgot PIN? Sign in with your account code first, so it can reset the PIN."
            },
            style = settingsHelperStyle(),
        )
        Spacer(Modifier.height(RaddTokens.Space.Sm))
        if (!pinSet) {
            OutlinedButton(
                onClick = { step = KidsLockStep.SETUP_FIRST; error = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Set up Kids Lock")
            }
        } else if (!modeActive) {
            // Spacious pass (Dec 2026): the three stacked full-width
            // buttons become ONE horizontal row of three compact outlined
            // buttons — Enter / Change PIN / Remove — equal weight, each
            // still min 48dp tall and one tap away. Nothing deleted.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                OutlinedButton(
                    onClick = { step = KidsLockStep.ENTER; error = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    // Compact row: 8dp side padding, so "Change PIN" fits
                    // its third of the row instead of clipping on the
                    // button's default 24dp padding.
                    contentPadding = PaddingValues(horizontal = RaddTokens.Space.Sm),
                ) {
                    Text("Enter", style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                OutlinedButton(
                    onClick = { step = KidsLockStep.CHANGE_CURRENT; error = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = RaddTokens.Space.Sm),
                ) {
                    Text("Change PIN", style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                OutlinedButton(
                    onClick = { step = KidsLockStep.REMOVE; error = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = RaddTokens.Space.Sm),
                ) {
                    Text("Remove", style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        } else {
            OutlinedButton(
                onClick = { step = KidsLockStep.EXIT; error = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Exit Kids Mode")
            }
            OutlinedButton(
                onClick = { step = KidsLockStep.CHANGE_CURRENT; error = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Change PIN")
            }
        }
    }

    if (forgotPin) {
        // Cancel and a finished reset both return to this card with
        // Kids Mode exactly as it was — recovery never unlocks.
        KidsForgotPinDialog(
            viewModel = viewModel,
            onPinReset = { forgotPin = false },
            onDismiss = { forgotPin = false },
        )
    }

    val activeStep = step
    if (activeStep != null) {
        val (title, subtitle) = when (activeStep) {
            KidsLockStep.SETUP_FIRST -> "Set up Kids Lock" to
                "Choose a 4-digit PIN."
            KidsLockStep.SETUP_CONFIRM -> "Confirm your PIN" to
                "Enter PIN again."
            KidsLockStep.ENTER -> "Enter Kids Mode" to
                "Enter PIN to turn on."
            KidsLockStep.EXIT -> "Exit Kids Mode" to
                "Enter PIN to turn off."
            KidsLockStep.CHANGE_CURRENT -> "Change PIN" to
                "Enter current PIN."
            KidsLockStep.CHANGE_NEW -> "Change PIN" to
                "Choose new PIN."
            KidsLockStep.CHANGE_CONFIRM -> "Change PIN" to
                "Enter new PIN again."
            KidsLockStep.REMOVE -> "Remove Kids Lock" to
                "Enter PIN to remove."
        }
        PinPadDialog(
            title = title,
            subtitle = subtitle,
            error = error,
            lockedOutSeconds = (viewModel.lockoutRemainingMs() / 1_000).toInt(),
            onPinComplete = { pin ->
                scope.launch {
                    when (activeStep) {
                        KidsLockStep.SETUP_FIRST -> {
                            firstPin = pin
                            step = KidsLockStep.SETUP_CONFIRM
                            error = null
                        }
                        KidsLockStep.SETUP_CONFIRM -> when (viewModel.setupPin(firstPin ?: "", pin)) {
                            KidsPinOutcome.Success -> {
                                step = null; firstPin = null; error = null
                            }
                            KidsPinOutcome.Mismatch -> {
                                error = "PINs don't match — retry."
                                step = KidsLockStep.SETUP_FIRST; firstPin = null
                            }
                            KidsPinOutcome.InvalidFormat -> {
                                error = "Enter four digits."
                                step = KidsLockStep.SETUP_FIRST; firstPin = null
                            }
                            else -> error = "Something went wrong — try again."
                        }
                        KidsLockStep.ENTER -> when (viewModel.enterKidsMode(pin)) {
                            KidsPinOutcome.Success -> { step = null; error = null }
                            KidsPinOutcome.WrongPin -> error = "Wrong PIN — try again."
                            KidsPinOutcome.LockedOut -> error = null
                            else -> error = "Enter four digits."
                        }
                        KidsLockStep.EXIT -> when (viewModel.exitKidsMode(pin)) {
                            KidsPinOutcome.Success -> { step = null; error = null }
                            KidsPinOutcome.WrongPin -> error = "Wrong PIN — try again."
                            KidsPinOutcome.LockedOut -> error = null
                            else -> error = "Enter four digits."
                        }
                        KidsLockStep.CHANGE_CURRENT -> when (viewModel.verifyPin(pin)) {
                            KidsPinOutcome.Success -> {
                                currentPin = pin
                                step = KidsLockStep.CHANGE_NEW
                                error = null
                            }
                            KidsPinOutcome.WrongPin -> error = "Wrong PIN — try again."
                            KidsPinOutcome.LockedOut -> error = null
                            else -> error = "Enter four digits."
                        }
                        KidsLockStep.CHANGE_NEW -> {
                            firstPin = pin
                            step = KidsLockStep.CHANGE_CONFIRM
                            error = null
                        }
                        KidsLockStep.CHANGE_CONFIRM -> when (
                            viewModel.changePin(currentPin ?: "", firstPin ?: "", pin)
                        ) {
                            KidsPinOutcome.Success -> {
                                step = null; firstPin = null; currentPin = null; error = null
                            }
                            KidsPinOutcome.Mismatch -> {
                                error = "PINs don't match — retry."
                                step = KidsLockStep.CHANGE_NEW; firstPin = null
                            }
                            KidsPinOutcome.WrongPin -> {
                                error = "Wrong PIN — try again."
                                step = KidsLockStep.CHANGE_CURRENT
                                currentPin = null; firstPin = null
                            }
                            KidsPinOutcome.InvalidFormat -> {
                                error = "Enter four digits."
                                step = KidsLockStep.CHANGE_NEW; firstPin = null
                            }
                            else -> error = "Something went wrong — try again."
                        }
                        KidsLockStep.REMOVE -> when (viewModel.removeKidsLock(pin)) {
                            KidsPinOutcome.Success -> { step = null; error = null }
                            KidsPinOutcome.WrongPin -> error = "Wrong PIN — try again."
                            KidsPinOutcome.LockedOut -> error = null
                            else -> error = "Enter four digits."
                        }
                    }
                }
            },
            onDismiss = {
                step = null; firstPin = null; currentPin = null; error = null
            },
            onForgotPin = if (pinSet) {
                {
                    step = null; firstPin = null; currentPin = null; error = null
                    forgotPin = true
                }
            } else {
                null
            },
        )
    }
}

/**
 * A button label that shows its own request. Kept to one helper so the account card's two
 * network-touching buttons spin the same indicator the server card already uses, and a tap
 * that is still in flight never looks like a tap that did nothing.
 */
@Composable
private fun BusyLabel(busy: Boolean, label: String) {
    if (busy) {
        CircularProgressIndicator(
            Modifier.size(RaddTokens.Spinner.Inline),
            strokeWidth = RaddTokens.Spinner.StrokeInline,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    } else {
        Text(label)
    }
}

/**
 * The optional label the viewer types about themselves, and the only place a phone number is
 * ever asked for in this app.
 *
 * It is one field and, when signed in, one button. There is no derivation behind it: the text
 * goes to `ServerSettingsRepository.saveAccountLabel` and to no endpoint, and no decision about
 * whether a request is allowed reads it. [onSave] is null in the sign-in block, where pressing
 * Sign in commits whatever was typed, and non-null once an account is open and the label can be
 * edited on its own.
 */
@Composable
internal fun AccountLabelField(
    value: String,
    onValueChange: (String) -> Unit,
    onSave: (() -> Unit)?,
) {
    // APK4809 Settings keyboard: focused field scrolls above keyboard.
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // Robo run 5: this field was flagged as having no label readable by
        // screen readers, even though it carries a label — the label is
        // paint-only here (the SwitchRow pattern) and the field itself
        // carries the spoken name, so it is heard exactly once.
        // Internal so the a11y test can pin the spoken name directly.
        label = { Text("Your name (optional)", modifier = Modifier.clearAndSetSemantics { }) },
        // Limrun 3472: no placeholder beside a label — the two overlap
        // inside the empty field. Hint rides as supporting text.
        supportingText = { Text("Only on this phone") },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .onFocusChanged { if (it.isFocused) scope.launch { bringIntoView.bringIntoView() } }
            .semantics { contentDescription = "Your name (optional)" },
    )
    Text(
        "Only to tell accounts apart. Never sent.",
        style = settingsHelperStyle(),
    )
    if (onSave != null) {
        var saved by remember(value) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { onSave(); saved = true },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Save name")
            }
            if (saved) {
                Text(
                    "Name saved",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("account-name-saved"),
                )
            }
        }
    }
}

@Composable
private fun PreferenceRowTitle(text: String) {
    // 2027: sub-setting labels sit one rung below card titles — same
    // words, quieter paint, so chips/sliders read as the control.
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(letterSpacing = brandSp(0.5)),
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = RaddTokens.Space.Xs),
    )
}

/**
 * The audio level as a bare percent ("82%") — the same number [AudioBoost.labelFor]
 * prints after "Volume ", so the two can never disagree. A non-finite level
 * collapses to the baseline through [AudioBoost.clampLevel], never NaN%.
 */
internal fun audioLevelPercent(level: Float): String =
    "${(AudioBoost.clampLevel(level) * 100f).roundToInt()}%"

/**
 * Limrun 3472: the one version line both About surfaces print —
 * version name AND build number (versionCode), so a screenshot says
 * exactly which build it came from. The theme name still lives
 * behind a tap on the line ([aboutBuildDetailsLine]).
 */
internal fun aboutVersionLine(): String =
    aboutVersionLine(Brand.versionName, Brand.versionCode)

/**
 * APK4625: Profile painted "Version 0.1.0" on build 4625 — the
 * build number hid behind seven taps, so a screenshot could not
 * name its build. The painted line carries version AND build;
 * commit/theme stay behind the tap ([aboutBuildDetailsLine]).
 */
internal fun aboutVersionLine(versionName: String, versionCode: Int): String {
    val plain = Regex("""^\d+(?:\.\d+){0,2}""").find(versionName.trim())?.value
        ?: versionName.trim().substringBefore('+').substringBefore('-')
    return if (versionCode > 0) "${Brand.name} \u2022 Version $plain \u2022 Build $versionCode"
    else "${Brand.name} \u2022 Version $plain"
}

/**
 * Limrun 3472: the remaining debug row (force-fail)
 * show only in a debug build AND after the version-line tap. The
 * shipped APK is a debug build, so DEBUG alone was
 * production-visible. Pure, so the gate is pinned without a
 * composition. (Resolve/Press sample harness deleted 30 Dec 2026.)
 */
internal fun showDebugHarness(debugBuild: Boolean, buildDetailsShown: Boolean): Boolean =
    // Developer rows never in user view, even after version taps.
    false

/** APK4510: build/debug details need seven version taps, never one. */
internal fun aboutVersionTapReveals(tapCount: Int): Boolean = tapCount >= 7

/**
 * The build details behind a tap on the version line: the painted
 * line plus the theme name.
 */
internal fun aboutBuildDetailsLine(): String = aboutBuildDetailsLine(
    Brand.versionName, Brand.versionCode, Brand.buildCommit, Brand.schemeName)

internal fun aboutBuildDetailsLine(
    versionName: String, versionCode: Int, buildCommit: String, schemeName: String,
): String {
    val commit = buildCommit.trim().takeIf { it.isNotEmpty() && it != "unknown" }
    return listOfNotNull(
        "Build $versionCode",
        "Version $versionName",
        commit?.let { "Commit $it" },
        schemeName.takeIf { it.isNotBlank() },
    ).joinToString(" \u2022 ")
}

/**
 * Lane B (24 Dec 2026): the version-tap playback diagnostic — closed
 * failure class (+ HTTP status) only, extracted from the start-error
 * summary. No URL, host, title or recipe word can ride this line.
 * Null when no start failure is recorded this session.
 */
internal fun lastPlaybackDiagnosticLine(startErrorSummary: String?): String? {
    val tokens = startErrorSummary?.trim()?.split(Regex("\\s+")).orEmpty()
    val errorClass = tokens.firstOrNull()?.takeIf {
        it in setOf("network", "timeout", "http_status", "parse", "decode", "drm", "unknown")
    } ?: return null
    val status = tokens.getOrNull(1)?.toIntOrNull()?.takeIf { it in 100..599 }
    return if (status != null) "Last play: $errorClass $status" else "Last play: $errorClass"
}

@Composable
internal fun SwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    // 2027 redesign: the one-line helper rides inside the row, under the
    // label, instead of a separate text block after it; an optional icon
    // tile leads. Both default off so existing callers/tests are unchanged.
    subtitle: String? = null,
    @DrawableRes iconRes: Int? = null,
) {
    val haptics = LocalHapticFeedback.current
    // Round 6: the toggle springs — the switch pops with a visible
    // overshoot (expressive spatial spring, damping < 1) when it flips,
    // then settles. The resting scale is 1.12x off, 1.20x on, so the on
    // state reads a touch larger. Under reduced motion there is no
    // spring and the scale stays 1.12x.
    val motionScheme = MaterialTheme.motionScheme
    val reduceMotion = rememberReduceMotion()
    val switchScale by animateFloatAsState(
        targetValue = if (reduceMotion) 1.12f else if (checked) 1.2f else 1.12f,
        animationSpec = if (reduceMotion) snap() else motionScheme.defaultSpatialSpec(),
        label = "switchSpring",
    )
    Row(
        // Robo run 4: the row-level merged name ("<label>, on/off") never
        // reached Robo — the Switch's own toggleable node is what a screen
        // reader hears, and it only announced its bare state ("On"). So the
        // Switch itself carries the label as its spoken name, and its
        // toggleable state is what announces on/off. The painted label is
        // paint-only, so the words are heard once, on the control itself.
        // Internal so the a11y test can pin the spoken name directly.
        //
        // Review fix: the row used to paint its own tinted inner box
        // (an 8% primary rounded fill when on) — a nested container
        // inside the card. Rows sit flat on the card surface now; the
        // Switch itself carries the state. The label is a control label:
        // 16sp Medium, onSurface.
        //
        // UI audit (Nov 2026, Settings #5): the label was hardcoded
        // onPrimaryContainer — the selected chip's label in the token's own role,
        // if the theme ever goes light. The onSurface role owns it now.
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp) // family row
            .padding(vertical = RaddTokens.Space.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        if (iconRes != null) SettingsIconTile(iconRes)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics { },
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = settingsHelperStyle(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = { next ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(next)
            },
            // ST2 (round 2): the M3 Expressive thumb — a check in the thumb
            // when on, and the whole switch scaled 1.12× ("big soft thumbs").
            // The old mockup kept the thumb plain; the check is the state,
            // readable without the track colour alone.
            thumbContent = if (checked) {
                {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_check),
                        contentDescription = "Check",
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else null,
            modifier = Modifier
                .semantics { contentDescription = label }
                .scale(switchScale),
        )
    }
}

/**
 * The Account card's doors to the Dashboard and Profile screens.
 * ST-3 (Dec 2026): the doors are always there now. They used to hide
 * while the quality gate was OFF, on the theory that the account screens
 * they open are hidden while every viewer is premium — but both screens
 * work fine for guests and stay reachable via the Profile tab, so in the
 * free launch Settings showed no account navigation at all. Only the VIP
 * card above stays gated; these doors are navigation, not a paywall.
 */
@Composable
internal fun AccountNavRow(
    onOpenDashboard: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    // 2027 redesign: Dashboard/Profile were bare jade text links. They are
    // now two equal tonal tiles — icon, label, chevron — one clear tap
    // each, same callbacks and same words.
    // b3729 large font: at 1.3x+ the two half-width tiles squeezed
    // "Dashboard" into truncation beside its chevron; the doors stack
    // full-width instead (sign-out below stays reachable by scroll).
    val doors = listOf(
        Triple("Dashboard", R.drawable.ic_action_dashboard, onOpenDashboard),
        Triple("Profile", R.drawable.ic_action_user, onOpenProfile),
    )
    val tile: @Composable (Triple<String, Int, () -> Unit>, Modifier) -> Unit =
        { (label, iconRes, onClick), modifier ->
            Row(
                modifier = modifier
                    .heightIn(min = 56.dp)
                    .clip(RaddTokens.Shape.Card) // Lane9: 16dp row family, was 14dp literal
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                    .clickable(role = Role.Button) { onClick() }
                    .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_action_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    if (settingsStackDoors(LocalDensity.current.fontScale)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            doors.forEach { door -> tile(door, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            doors.forEach { door -> tile(door, Modifier.weight(1f)) }
        }
    }
}

/** b3729: side-by-side doors stack once fonts grow past this. Pure. */
internal fun settingsStackDoors(fontScale: Float): Boolean = fontScale >= 1.3f

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    // Audit #46: a plain Row clipped the longest chip ("Battery saver") on a
    // narrow phone — and a chip label must never break mid-word. A FlowRow
    // wraps the group to a second line instead, each chip sizing to its
    // own words (the contact categories below already wrap for the same
    // reason).
    //
    // Review fix, two parts. (1) Visible height: the audit read the chips
    // as ~32dp tall with a 48dp touch target (Audit #54) — that reading
    // was wrong. M3 applies the caller's modifier to the chip's Surface
    // (SelectableChip), so the pre-existing heightIn(min = 48.dp) already
    // stretched the pill itself; the new golden measures the pill at
    // ~48dp (57px at 1.173 px/dp on PIXEL_5). The label keeps its 12dp
    // vertical padding as a floor: the content is 44dp (20sp text +
    // 24dp) inside the 48dp pill, so the pill stays tall even if the
    // heightIn is ever dropped. (2) Selected state: verified against
    // was a borderless dark-green fill (primaryContainer) while the
    // unselected chips carried bright 1dp outlines, so the unselected
    // state outweighed the selected one. Selected now gets a crisp
    // 1.5dp jade border + 16% jade tint fill with a white label;
    // unselected softens to #787878 / #B3B3B3. UI audit (Nov 2026,
    // Settings #1) raised the border #333333 → #6E6E6E → #787878: the
    // #333333 border was 1.38:1 vs the card, and #6E6E6E measured 2.94:1
    // on the round-2 primaryContainer fill — both under the M3 3:1 bar.
    // The token is Settings-only in practice (its one use is this border),
    // so raising it moves no other screen's chips.
    // Internal so the review test can pin the height and the selection.
    FlowRow(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { idx, label ->
            SettingsChip(
                label = label,
                selected = idx == selectedIndex,
                onClick = { onSelect(idx) },
            )
        }
    }
}

/**
 * Round 6: one chip — its press state lives here so each chip owns its
 * own interaction source (a remember inside the FlowRow loop would mix
 * states up when the options change). Pressed, the pill scales to 0.96x
 * on the expressive effects spring and springs back on release; at rest
 * it is exactly 1.0x, so no golden moves. Under reduced motion there is
 * no press scale at all.
 */
@Composable
private fun SettingsChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val motionScheme = MaterialTheme.motionScheme
    val reduceMotion = rememberReduceMotion()
    val chipScale by animateFloatAsState(
        targetValue = if (reduceMotion) 1f else if (pressed) 0.96f else 1f,
        animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "chipPress",
    )
    FilterChip(
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            // P2-10: scheme role, not a fixed paint — the old fixed #B3B3B3
            // measured 1.57:1 on the light card fill (unreadable in light).
            // onSurfaceVariant is 6.54:1 dark / 5.09:1 light on the card.
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = RaddChipBorderSoft,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            borderWidth = RaddTokens.Border.Hairline,
            selectedBorderWidth = RaddTokens.Border.Selected,
        ),
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, modifier = Modifier.padding(vertical = 6.dp)) },
        interactionSource = interactionSource,
        modifier = Modifier.heightIn(min = 48.dp).scale(chipScale),
    )
}

@Composable
/**
 * Renders the socket's real state as one short line. Reports what is actually bound, not what was
 * asked: a share that could not bind says so plainly, and a live share says how many kept files
 * another device on the same Wi-Fi can play. No address and no port — a viewer cannot act on
 * either, and printing them teaches nothing but the network's shape.
 */
private fun lanShareStatusLine(status: LanShareStatus): String = when (status) {
    LanShareStatus.Off -> "Off — nothing shared."
    LanShareStatus.Failed -> "Sharing couldn't start."
    is LanShareStatus.Listening ->
        "Sharing on — Wi-Fi devices can play " +
            "${status.servableCount} kept ${if (status.servableCount == 1) "file" else "files"}."
}

/**
 * The phone + PIN form. Three fields, four sentences, one button.
 *
 * The name field is not decoration: `accounts.link_profile_with_pin` refuses an empty display name
 * (`_check_profile_name`), so a form that collected only a number and a PIN would fail on a route
 * this app cannot change. Every warning below is the truth about the server in use — the transport
 * it speaks, a number that is not a secret, a day that is granted once — because the alternative
 * to saying it here is a viewer discovering it by being harvested.
 */
@Composable
internal fun ProfileLinkDialog(account: AccountUiState, viewModel: SettingsViewModel, serverUrl: String) {
    val focusManager = LocalFocusManager.current
    AlertDialog(
        onDismissRequest = viewModel::closeLinkForm,
        // D-2: one dialog title style everywhere — display family,
        // semibold, 20sp.
        title = { RaddDialogTitle(AccountCardCopy.LINK_TITLE) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = account.linkName,
                    onValueChange = viewModel::onLinkNameChanged,
                    label = { Text(AccountCardCopy.LINK_NAME_LABEL) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = account.linkPhone,
                    onValueChange = viewModel::onLinkPhoneChanged,
                    label = { Text(AccountCardCopy.LINK_PHONE_LABEL) },
                    placeholder = { Text("03XXXXXXXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = account.linkPin,
                    onValueChange = viewModel::onLinkPinChanged,
                    label = { Text(AccountCardCopy.LINK_PIN_LABEL) },
                    singleLine = true,
                    // Masked so the four digits are not readable over a shoulder on the way in. It
                    // says nothing about how they travel, which the sentence below is for.
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        autoCorrect = false,
                        imeAction = ImeAction.Done,
                    ),
                    // Done sends exactly when Send is enabled; an
                    // incomplete form just drops the keyboard so the
                    // missing field and Send are visible.
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!account.isLinking &&
                                account.linkName.isNotBlank() &&
                                account.linkPhone.isNotBlank() &&
                                account.linkPin.isNotEmpty()
                            ) {
                                viewModel.linkProfile()
                            } else {
                                focusManager.clearFocus()
                            }
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                // Audit Q7 (Dec 2026): same treatment as the reveal warning above —
                // brighter coral and one size up, so the transport warning reads too.
                Text(
                    AccountCardCopy.linkTransportWarning(serverUrl),
                    style = MaterialTheme.typography.bodySmall,
                    color = RaddCoral400,
                )
                Text(
                    AccountCardCopy.LINK_ONCE_PER_ACCOUNT,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    AccountCardCopy.LINK_WHICH_SERVER,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                account.linkMessage?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (account.linkMessageIsError) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                shape = RaddTokens.Shape.Pill,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = viewModel::linkProfile,
                enabled = !account.isLinking &&
                    account.linkName.isNotBlank() &&
                    account.linkPhone.isNotBlank() &&
                    account.linkPin.isNotEmpty(),
            ) {
                BusyLabel(account.isLinking, "Send")
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::closeLinkForm, enabled = !account.isLinking,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel")
            }
        },
    )
}

/**
 * The contact dialog, restyled to the Stitch mockup (2026-11-15):
 * centred, mail icon, "Contact us", the helper line, a jade pill with
 * the app's contact address + copy, dark "Close" + jade "Write email".
 *
 * The address is the disclaimer's email — the same address the
 * disclaimer names for takedowns, served by the panel (default
 * radddao1@gmail.com) — never hard-coded, and never the
 * support@raddstream.com the mockup invented. A blank panel email
 * falls back to the shipped default, the same fallback `effective()`
 * itself uses. "Write email" opens the mail app with that address,
 * the same mailto wiring the disclaimer dialog uses.
 *
 * This REPLACES the in-app contact form (five categories, subject,
 * body, POST /api/v1/contact): contact now goes by email to the same
 * address the disclaimer already names. The form state and its submit
 * path are gone (removal candidate 7, Dec 2026 — the form had no UI
 * left); only the dialog's own open/message state remains in
 * [ContactUiState], and the endpoint stays in the API — Help's report
 * and Detail's broken-stream report still POST to it.
 */
@Composable
internal fun ContactDialog(
    email: String,
    onDismiss: () -> Unit,
    /**
     * ST-7 (Dec 2026): runs when no mail app answers the mailto intent —
     * the caller says so (a snackbar), instead of the tap dying silently.
     */
    onEmailFailed: () -> Unit = {},
) {
    // A blank panel email is never shown as an empty pill: the shipped
    // default is the app's real contact address.
    val shownEmail = email.ifBlank { DEFAULT_DISCLAIMER_EMAIL }
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            // Tablet cap (23 Dec 2026): 420dp house precedent.
            modifier = Modifier.widthIn(max = RaddTokens.Component.DialogMaxWidth).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = RaddTokens.Elevation.Dialog,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Mail icon in a jade-tinted circle, as the mockup draws it.
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_mail),
                        contentDescription = "Mail",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    "Contact us",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Questions, or want a movie or show removed? Write to us.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                // The app's contact address, in a jade pill. The whole pill
                // copies it — the copy icon is the affordance, the row is the
                // target. The row carries the action's name; the painted
                // address stays readable, so each is heard once.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RaddTokens.Shape.Input) // Lane9 grouped family, was 12dp literal
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .clickable(
                            role = Role.Button,
                        ) { runCatching { clipboard.setText(AnnotatedString(shownEmail)) } }
                        .semantics { contentDescription = "Copy email address" }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "$shownEmail",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_action_copy),
                        contentDescription = "Copy",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        shape = RaddTokens.Shape.Pill,
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Close")
                    }
                    Button(
                        shape = RaddTokens.Shape.Pill,
                        onClick = {
                            // ST-7 (Dec 2026): the failure path used to be
                            // nothing at all — a phone with no mail app got
                            // no answer to the tap. The caller owns the message.
                            if (runCatching { uriHandler.openUri("mailto:$shownEmail") }.isFailure) {
                                onEmailFailed()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Write email")
                    }
                }
            }
        }
    }
}


/** Masked account code (3714): every group dotted, so the 16-character
 *  shape reads true and nothing leaks — Show reveals, Copy copies the
 *  full code without ever needing it on screen. */
internal fun maskedAccountCode(key: String): String {
    val clean = key.trim()
    if (clean.length <= 4) return "••••"
    return clean.chunked(4).joinToString("  ") { "••••" }
}
