package com.raddstream.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.AdViewerFacts
import com.raddstream.app.data.AdViewerState
import com.raddstream.app.data.RemoteConfigWatcher
import com.raddstream.app.data.RemoteFeatures
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.network.models.PanelTheme
import com.raddstream.app.player.DataSaver
import com.raddstream.app.player.PipModeState
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.ui.components.CardAudioPreference
import com.raddstream.app.ui.navigation.DeepLink
import com.raddstream.app.ui.navigation.DeepLinks
import com.raddstream.app.ui.navigation.LocalVideoOpen
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.navigation.RaddStreamNavGraph
import com.raddstream.app.ui.screens.MaintenanceScreen
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.parseAccentHex
import com.raddstream.app.ui.theme.resolveThemeDark
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Single-activity host.
 * Routes an install that has never been asked what it watches to the
 * region screen, and everyone else straight to the catalog — the server
 * is never a gate on the way in (popup cleanup, 26 Nov 2026): a dead or
 * slow default lands on Home, where the catalog load retries and the
 * offline ErrorState offers Retry and "Change server address".
 *
 * This activity also owns the app-wide theme, which is why the wallpaper-colour
 * preference is read *here*: it is the only place where the answer can reach
 * [RaddStreamTheme] before any screen paints.
 *
 * And it is the one door a video file handed over by another app comes through — cold start and
 * warm start alike. Which intent that counts as, and what the file gets called, is
 * [LocalVideoOpen]'s rule, not this activity's; what lives here is the reading of the Intent and
 * the holding of the request until there is a back stack to put it on.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    companion object {
        const val TEST_CRASH_EXTRA = "radd_test_crash"
    }

    @Inject
    lateinit var serverSettingsRepository: ServerSettingsRepository

    @Inject
    lateinit var remoteConfigWatcher: RemoteConfigWatcher

    @Inject
    lateinit var connectivityProbe: ConnectivityProbe

    @Inject
    lateinit var favoritesRepository: com.raddstream.app.repository.FavoritesRepository

    @Inject
    lateinit var premiumDownloadGate:
        com.raddstream.app.data.downloads.PremiumDownloadGate

    /**
     * A file another app asked us to play, waiting for the graph that can route it. It is
     * composition state on the activity, not a local in [setContent], because the cold-start
     * intent lands before the nav graph exists: the server address is read asynchronously, so
     * the first frame this activity paints is often the spinner, and an open kept only in the
     * composition would be gone by the time there is a back stack to push onto.
     */
    private var pendingLocalOpen by mutableStateOf<LocalVideoOpen?>(null)

    /** Makes two opens of one file two requests; see [LocalVideoOpen.from]. */
    private var localOpenNonce = 0L

    /**
     * NAV-5: a `radd://` link this app was opened with, parsed by [DeepLinks.parse]
     * and waiting for the graph that can route it — mirroring [pendingLocalOpen].
     * A link that parses to nothing waits separately as the raw URI, for the
     * catch-all dead-link destination: a link that leads nowhere says so,
     * instead of silently opening Home.
     */
    private var pendingDeepLink by mutableStateOf<DeepLink?>(null)
    private var pendingUnknownDeepLink by mutableStateOf<String?>(null)

    /**
     * Free launch: a panel change lands live. The watcher already polls
     * /remote-config every 5 minutes, but a flip made while the app sits
     * in the background would wait for the next tick — coming back to the
     * foreground re-checks now, so the paywall surfaces appear or vanish
     * on return. refreshNow() coalesces (one in-flight fetch at a time),
     * and a failed or degraded fetch keeps the last good config, so a
     * resume never flashes the wrong state.
     */
    /** P1-5: when PiP last exited; expand config writes stand down briefly. */
    private var pipExitAtMs: Long = 0L
    private var wasInPip: Boolean = false

    /** Only PiP callback: publish mode; PlayerScreen restores chrome on expand. */
    @android.annotation.TargetApi(26)
    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipModeState.onModeChanged(isInPictureInPictureMode)
        // P1-5 timestamp: stamp a real PiP exit (expand or close)
        // so onConfigurationChanged cannot stomp orientation
        // during the expand transition that follows it.
        if (wasInPip && !isInPictureInPictureMode) {
            pipExitAtMs = android.os.SystemClock.elapsedRealtime()
        }
        wasInPip = isInPictureInPictureMode
        // User closed PiP (not expanded): lifecycle is below
        // RESUMED. Disarm auto-enter so the backgrounding task
        // does not instantly re-enter PiP (3647 close loop).
        if (!isInPictureInPictureMode &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED).not() &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        ) {
            runCatching {
                setPictureInPictureParams(
                    android.app.PictureInPictureParams.Builder()
                        .setAutoEnterEnabled(false).build(),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 3677 PiP expand restore: re-sync from activity truth in case
        // the mode callback was missed while paused.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            PipModeState.onModeChanged(isInPictureInPictureMode)
        }
        remoteConfigWatcher.refreshNow()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // PiP expand fail root: PiP window config change wrote
        // PORTRAIT over the landscape player before its re-assert.
        // Never write orientation while in PiP / expanding from it.
        val inPip = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            isInPictureInPictureMode
        // Fold/unfold: re-evaluate phone vs large, never fight player landscape.
        // P1-5: also stand down through the PiP-expand transition
        // window — the guard above was already false by then, and
        // this write landed PORTRAIT over the landscape player.
        if (!inPip && !PipModeState.inPip.value &&
            !PlayerAuditPolicy.pipExpandConfigWriteSuppressed(
                android.os.SystemClock.elapsedRealtime(), pipExitAtMs,
            ) &&
            requestedOrientation != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE &&
            requestedOrientation != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE &&
            requestedOrientation != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE) {
            requestedOrientation = if (newConfig.smallestScreenWidthDp >= 600) {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        maybeTestCrash(intent)
        takeLocalVideoFrom(intent)
        takeDeepLinkFrom(intent)
        enableEdgeToEdge()
        // Phone: portrait app, landscape player only. Tablet/foldable
        // (smallest width >= 600dp): free rotation, responsive screens.
        requestedOrientation = if (resources.configuration.smallestScreenWidthDp >= 600) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        // Feel-instant S7 — Startup diet: the first frame is the starter's
        // pistol for the deferred half of `Application.onCreate` (cache
        // engine, LAN share, membership read, download resume — see
        // `RaddStreamApplication.startDeferredComponents`). `doOnPreDraw`
        // fires once, before the first frame is drawn, and waits for the
        // decor view to attach first, so this cannot miss on a cold start;
        // posting from it runs the starts after that frame's traversal, so
        // none of their work can delay the paint itself. A process that
        // never draws a frame still starts them via the Application's own
        // fallback timer, and the exactly-once guard makes a double trigger
        // a no-op either way.
        window.decorView.doOnPreDraw {
            window.decorView.post {
                (application as? RaddStreamApplication)?.startDeferredComponents()
            }
        }
        setContent {
            // Collected as composition state, not snapshotted once: flipping the Settings switch
            // must recompose the theme live, and a `first()` here would freeze whatever the store
            // said at cold start and make the toggle look broken until the process restarted.
            //
            // `collectAsState` rather than `collectAsStateWithLifecycle` because this project never
            // declares lifecycle-runtime-compose (only lifecycle-viewmodel-compose, whose POM lists
            // runtime-compose under <dependencyManagement>, which does not put it on the classpath).
            // Every screen here uses collectAsState; matching them beats relying on an artifact that
            // is not in the version catalog.
            //
            // The seed is Brand.schemeDynamicColorDefault, i.e. exactly what RaddStreamTheme would
            // have painted before this collection existed — a slow store changes nothing on frame 1.
            val brandSeed = Brand.schemeDynamicColorDefault
            val dynamicColorPreference: Flow<Boolean> = remember(serverSettingsRepository) {
                serverSettingsRepository.dynamicColorEnabled
                    // A DataStore read that throws (corrupt file, disk failure) must not kill the
                    // activity mid-setContent. Handled the same way as the try/catch around
                    // the region read below: hold the brand default, let the app open.
                    // What is NOT protected: the exception is swallowed here, so a store that keeps
                    // failing means this toggle can never take effect for the life of the process,
                    // and nothing on screen will ever say so out loud.
                    .catch { emit(brandSeed) }
            }
            val dynamicColorRequested by dynamicColorPreference.collectAsState(initial = brandSeed)

            // The operator's maintenance switch, mirrored into DataStore by RemoteConfigWatcher.
            // Seeded `false` so a cold start paints the app it always painted; the flag can only
            // ever take the user out of the catalog, never hold them at a spinner while it loads.
            val maintenancePreference: Flow<Boolean> = remember(serverSettingsRepository) {
                serverSettingsRepository.maintenanceMode.catch { emit(false) }
            }
            val underMaintenance by maintenancePreference.collectAsState(initial = false)

            // The operator's feature board, as one snapshot for the same reason it is written as
            // one DataStore edit: a tab bar that hides Search while the Settings card still offers
            // Downloads has answered two different server replies. Seeded all-on, so a cold start
            // paints the app every deployment has always shipped, and a store that cannot answer
            // takes features away from nobody.
            val featuresPreference: Flow<RemoteFeatures> = remember(serverSettingsRepository) {
                serverSettingsRepository.remoteFeatures.catch { emit(RemoteFeatures()) }
            }
            val operatorFeatures by featuresPreference.collectAsState(initial = RemoteFeatures())

            // The operator's theme, mirrored into DataStore by RemoteConfigWatcher.
            // Seeded with the app's own defaults (dark, brand accent, hero on) so a
            // cold start paints the app it always painted; a store that cannot
            // answer takes no theme away from anybody.
            val themePreference: Flow<PanelTheme> = remember(serverSettingsRepository) {
                serverSettingsRepository.themeSettings.catch { emit(PanelTheme()) }
            }
            val operatorTheme by themePreference.collectAsState(initial = PanelTheme())

            // App Design puppet tokens, mirrored like the theme.
            val panelControlPreference = remember(serverSettingsRepository) {
                serverSettingsRepository.panelControl
                    .catch { emit(com.raddstream.app.data.PanelControlState()) }
            }
            val panelControlState by panelControlPreference.collectAsState(
                initial = com.raddstream.app.data.PanelControlState())

            // The one ad viewer state for every panel ad card: cached
            // server VIP + device-trial countdown + rewarded ad-free
            // pass, resolved here at the root so no screen invents its
            // own (drift-prone) copy. Until the store answers — or if
            // it cannot — the viewer is Unknown and ads hide. A trial
            // account is VIP server-side, so AdViewerState splits
            // premium (VIP and not trial-active) from trial.
            val adViewerFactsPreference: Flow<AdViewerFacts?> =
                remember(serverSettingsRepository) {
                    combine(
                        serverSettingsRepository.storedEntitlement,
                        serverSettingsRepository.trialSecondsRemaining,
                        serverSettingsRepository.trialRecordedAtMs,
                        serverSettingsRepository.rewardedVipExpiresAt,
                    ) { entitlement, trialSeconds, trialRecordedAt, rewardedExpiresAt ->
                        AdViewerFacts(
                            serverVip = entitlement?.vip == true,
                            vipUntilSeconds = entitlement?.vipUntil ?: 0.0,
                            trialStoredSeconds = trialSeconds,
                            trialRecordedAtMs = trialRecordedAt,
                            rewardedExpiresAtMs = rewardedExpiresAt,
                        )
                    }.map<AdViewerFacts, AdViewerFacts?> { it }
                        .catch { emit(null) }
                }
            val adViewerFacts by adViewerFactsPreference.collectAsState(initial = null)
            var adViewerClockMs by remember { mutableStateOf(com.raddstream.app.data.TrustedClock.nowMs()) }
            val adViewer = adViewerFacts?.stateAt(adViewerClockMs)
                ?: AdViewerState.Unknown
            // Trial/rewarded expiry while the app stays open flips the
            // answer at the expiry instant, not on the next store write.
            LaunchedEffect(adViewer.nextChangeAtMs) {
                val next = adViewer.nextChangeAtMs
                if (next > 0L) {
                    val waitMs = next - com.raddstream.app.data.TrustedClock.nowMs()
                    if (waitMs > 0L) delay(waitMs + 250L)
                    adViewerClockMs = com.raddstream.app.data.TrustedClock.nowMs()
                }
            }

            // Codec checker every start: missing/old/corrupt pack ->
            // background setup; present+ok or bundled -> no request.
            // Never blocks the app; other formats play normally.
            // Scope B: the whole check — panel-config write,
            // PackageManager install-time read, marker/library
            // reads — runs on the codec IO dispatcher, not on the
            // main thread this effect composes on. Identical
            // config/markers are cached or left unwritten there.
            LaunchedEffect(panelControlState.design.codecPackVersion,
                panelControlState.design.codecPackEnabled,
                panelControlState.design.codecPackUrl,
                panelControlState.design.codecPackSha256,
                panelControlState.design.codecPacks) {
                com.raddstream.app.work.CodecPackWorker
                    .checkAndEnqueueIfNeededOn(
                        this@MainActivity, panelControlState.design)
            }

            // The viewer's own autoplay-previews switch (plan §5 step 10): it gates the
            // Home hero alongside the operator's theme flag — either one off stops the
            // carousel. Seeded on, matching the hero's own default.
            val autoplayPreviewsPreference: Flow<Boolean> = remember(serverSettingsRepository) {
                serverSettingsRepository.autoplayPreviews.catch { emit(true) }
            }
            val autoplayPreviews by autoplayPreviewsPreference.collectAsState(initial = true)
            val premiumLimitNotice by favoritesRepository.premiumLimitNotice.collectAsState()
            val downloadPremiumLimitNotice by
                premiumDownloadGate.premiumLimitNotice.collectAsState()

            // Data Saver mode (Dec 2026): the hero's autoplay is also gated
            // by Data Saver — on mobile data with Data Saver on, the hero
            // stays still (a moving hero is a video the viewer never asked
            // for, burning the data they are trying to save). The network
            // is read live at composition time, so a Wi-Fi join or a
            // Data Saver toggle re-evaluates the gate on the next frame.
            val dataSaverPreference: Flow<Boolean> = remember(serverSettingsRepository) {
                serverSettingsRepository.dataSaver.catch { emit(true) }
            }
            val dataSaver by dataSaverPreference.collectAsState(initial = true)
            // Perf (31 Dec 2026): the network class used to be read
            // inline here — a Settings read plus ConnectivityManager
            // binder calls on EVERY root recomposition (any of the
            // flows above emitting re-ran it), yet a network change
            // alone triggered no recomposition, so the "live" read
            // was neither cheap nor live. Observe it instead: one
            // callback registration, distinct emissions only, and a
            // Wi-Fi join/leave now flips the hero gate by itself.
            // Seeded with the same one-shot read, so frame 1 is
            // unchanged.
            val networkClassFlow = remember(connectivityProbe) {
                connectivityProbe.observe()
            }
            val initialNetworkClass = remember(connectivityProbe) {
                ConnectivityProbe.current(this@MainActivity)
            }
            val networkClass by networkClassFlow.collectAsState(
                initial = initialNetworkClass,
            )
            // Hero auto-slide is poster paging, not a video preview:
            // Data Saver / mobile data must not freeze it (owner
            // 1 Jan 2027). Page-auto-scroll + theme hero_autoplay
            // are the only gates; touch/scroll pause lives in Home.
            val autoplayPreviewsEffective = autoplayPreviews

            // MX #7 — Kids Lock: whether Kids Mode is on. UNKNOWN (null)
            // until DataStore answers: seeding false painted the adult
            // app for the first frames of every cold start with Kids
            // Mode on — rails, hero and bar unfiltered until the flow
            // landed. The graph is held on the branded loading screen
            // while unknown (below); a store that cannot answer emits
            // false, so a torn file still opens the app, just adult.
            val kidsModePreference: Flow<Boolean> = remember(serverSettingsRepository) {
                serverSettingsRepository.kidsModeActive.catch { emit(false) }
            }
            val kidsModeActive by kidsModePreference.collectAsState(initial = null)

            // Poster-badge ears (24 Dec 2026): region + the explicit
            // Settings/Languages audio pick, combined so a poster
            // never paints a half-old pair. Seeded Desi/no-pick —
            // the shipped default — until DataStore answers; a torn
            // store keeps that default instead of killing launch.
            val cardAudioPreferenceFlow: Flow<CardAudioPreference> =
                remember(serverSettingsRepository) {
                    combine(
                        serverSettingsRepository.userRegion,
                        serverSettingsRepository.preferredAudioLanguage,
                    ) { region, explicit ->
                        CardAudioPreference(
                            regionId = region,
                            explicitAudioLanguage = explicit,
                        )
                    }.catch {
                        emit(CardAudioPreference(regionId = UserRegion.DEFAULT))
                    }
                }
            val cardAudioPreference by cardAudioPreferenceFlow.collectAsState(
                initial = CardAudioPreference.DEFAULT,
            )

            // Fresh start (25 Dec 2026): no disclaimer, watch-choice or
            // analytics stop before Home. Those live in Settings
            // (Disclaimer / What you watch / usage totals rows).

            // F26 (Batch B): the status-bar and navigation-bar icons follow
            // the app theme, not the system default. enableEdgeToEdge()
            // leaves both bars transparent, so a dark app on a light system
            // bar — or the reverse after a theme flip in Settings — left
            // the clock and battery unreadable against the app behind them.
            // Recomputed on every recomposition, so a theme change flips
            // the icons with the paint, not on the next cold start.
            val darkTheme = resolveThemeDark(operatorTheme.mode, isSystemInDarkTheme())
            SideEffect {
                val controller = WindowInsetsControllerCompat(window, window.decorView)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }

            RaddStreamTheme(
                darkTheme = darkTheme,
                dynamicColor = effectiveDynamicColor(dynamicColorRequested, operatorTheme.dynamicColor),
                accent = parseAccentHex(operatorTheme.accent),
                design = panelControlState.design,
                adViewer = adViewer,
            ) {
                // Splash, then Home directly. Maintenance can still swap
                // this to Setup as its escape door (below).
                var startDestination by remember { mutableStateOf<String?>(Screen.Home.route) }
                var splashMinimumDone by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(350); splashMinimumDone = true }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    var changingServer by remember { mutableStateOf(false) }
                    LaunchedEffect(underMaintenance) {
                        // Leave the escape behind as soon as the notice clears, so a server that
                        // goes back into maintenance cannot be outrun by a stale flag here.
                        if (!underMaintenance) changingServer = false
                    }
                    val destination = startDestination
                    when {
                        // The notice outranks routing — but it must not outrank the address field.
                        // The inventory (M-MON-06) asks for navigation blocked "except Settings",
                        // and this is the screen that changes which server the app talks to, so a
                        // wrongly flagged deployment stays survivable instead of becoming a brick.
                        underMaintenance && !changingServer -> MaintenanceScreen(
                            onChangeServer = {
                                startDestination = Screen.Setup.route
                                changingServer = true
                            },
                            // Retry re-reads /remote-config now; when the operator has
                            // lifted the switch the same maintenanceMode flow flips false
                            // and this branch clears by itself — no navigation needed.
                            onRetry = { remoteConfigWatcher.refreshNow() },
                        )
                        // Session 120: the wait before the first route used to be
                        // a bare spinner on black, which on a slow first install
                        // reads as a dead app. Branded loading screen instead:
                        // the mark, the name, the spinner.
                        destination == null || kidsModeActive == null ->
                            BrandedLoadingScreen(
                                name = Brand.name,
                                tagline = Brand.tagline,
                                loadingText = stringResource(R.string.app_loading),
                            )
                        // Perf: once Kids Mode is known the graph composes
                        // under the opaque splash for the rest of its
                        // minimum, so Home loads during the splash instead
                        // of after it. Same splash, same minimum, no
                        // visual change: the overlay covers the graph,
                        // consumes touches, and the graph is out of the
                        // semantics tree until the splash lifts. Kids
                        // unknown still gates composition entirely, so an
                        // adult graph never builds under a kids splash.
                        else -> Box(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.fillMaxSize().then(
                                    if (!splashMinimumDone) {
                                        Modifier.clearAndSetSemantics { }
                                    } else {
                                        Modifier
                                    },
                                ),
                            ) {
                                RaddStreamNavGraph(
                                    startDestination = destination,
                                    features = operatorFeatures,
                                    theme = operatorTheme,
                                    design = panelControlState.design,
                                    autoplayPreviews = autoplayPreviewsEffective,
                                    premiumLimitNotice = premiumLimitNotice,
                                    downloadPremiumLimitNotice =
                                        downloadPremiumLimitNotice,
                                    cardAudioPreference = cardAudioPreference,
                                    kidsMode = kidsModeActive == true,
                                    openRequest = pendingLocalOpen,
                                    onOpenConsumed = { pendingLocalOpen = null },
                                    deepLinkRequest = pendingDeepLink,
                                    onDeepLinkConsumed = { pendingDeepLink = null },
                                    unknownDeepLink = pendingUnknownDeepLink,
                                    onUnknownDeepLinkConsumed = { pendingUnknownDeepLink = null },
                                )
                            }
                            if (!splashMinimumDone) {
                                Box(
                                    Modifier.fillMaxSize().pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent().changes
                                                    .forEach { it.consume() }
                                            }
                                        }
                                    },
                                ) {
                                    BrandedLoadingScreen(
                                        name = Brand.name,
                                        tagline = Brand.tagline,
                                        loadingText = stringResource(R.string.app_loading),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        PipModeState.onModeChanged(false)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The activity is declared `launchMode=singleTop`, so a second file opened from a file
        // manager while the app is alive arrives here instead of starting another activity — and
        // without this the second file a viewer opens would silently stay the first one on screen.
        setIntent(intent)
        maybeTestCrash(intent)
        takeLocalVideoFrom(intent)
        takeDeepLinkFrom(intent)
    }

    // Crash-report E2E proof trigger: hidden intent extra, no UI.
    // Honest limit: MainActivity is exported, so ANY app can send
    // this extra — it is not adb-only. Two bounds keep that from
    // becoming a crash loop / DoS: at most 3 fires per versionCode
    // (count committed synchronously before the throw, so the
    // recents-restore redelivery of the same intent cannot loop
    // forever), and the consent gate still applies to the upload.
    // Remove the trigger once crash E2E is proven on device.
    private fun maybeTestCrash(source: Intent?) {
        // Debug builds only: a release extra any app can send is
        // a crash/DoS door, however bounded.
        if (!com.raddstream.app.BuildConfig.DEBUG) return
        if (source?.getBooleanExtra(TEST_CRASH_EXTRA, false) != true) return
        val prefs = getSharedPreferences("crash-trigger", MODE_PRIVATE)
        val key = "fires-" + BuildConfig.VERSION_CODE
        val fires = prefs.getInt(key, 0)
        if (fires >= 3) return
        prefs.edit().putInt(key, fires + 1).commit()
        com.raddstream.app.data.CrashRecorder.breadcrumb("test-crash: triggered via intent")
        throw IllegalStateException("Radd test crash (E2E proof)")
    }

    /**
     * NAV-5: one `radd://` Intent in, one parsed link out. Only VIEW intents on
     * our own scheme are links; anything else is another app's business (a file
     * open, a share) and [takeLocalVideoFrom] owns it. A URI [DeepLinks.parse]
     * cannot read is not dropped — it waits as the raw string for the dead-link
     * destination.
     */
    private fun takeDeepLinkFrom(source: Intent?) {
        val data = source?.data ?: return
        if (source.action != Intent.ACTION_VIEW) return
        val scheme = data.scheme?.lowercase()
        if (scheme != Brand.deepLinkScheme.lowercase() && scheme != "https") return
        val uri = data.toString()
        when (val parsed = DeepLinks.parse(uri)) {
            null -> pendingUnknownDeepLink = uri
            else -> pendingDeepLink = parsed
        }
    }

    /**
     * One Intent in, one route out. Nothing is decided here: [LocalVideoOpen] owns which intent
     * becomes a play request, which scheme may be played at all, and what the file is called, so
     * the manifest's advertised filter and this activity's behaviour are the same rule rather
     * than two that have to be kept in step by hand.
     */
    private fun takeLocalVideoFrom(source: Intent?) {
        val data = source?.data ?: return
        // Validate before any copy (Luna audit 2026-12-26, verified):
        // scheme/mime rule first, so a non-video intent never stages bytes.
        val mime = source.type ?: resolvedType(data)
        LocalVideoOpen.from(
            scheme = data.scheme, address = data.toString(), mimeType = mime,
            lastPathSegment = data.lastPathSegment, nonce = 0L,
        ) ?: return
        val nonce = ++localOpenNonce
        // Copy off the main thread: a large file or slow provider froze
        // startup/ANR before. Unique name per open (same basename from
        // two folders overwrote), stale staged files pruned, latest
        // open wins if a second file arrives mid-copy.
        Thread {
            val playable = runCatching {
                val raw = (data.lastPathSegment ?: "local-video.mp4").substringAfterLast("/")
                val safe = raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "local-video.mp4" }
                val dir = java.io.File(cacheDir, "local-open").apply { mkdirs() }
                // One staged file only, pruned BEFORE copying:
                // keeping 3 near-disk-sized copies filled storage.
                dir.listFiles()?.forEach { runCatching { it.delete() } }
                val out = java.io.File(dir, "$nonce-$safe")
                // Crash scan: never stage a file that fills storage.
                // Keep a 256 MB reserve; past it, fall back to the
                // original URI instead of copying.
                val reserve = 256L * 1024 * 1024
                (contentResolver.openInputStream(data) ?: data.path?.let { java.io.File(it).inputStream() })
                    ?.use { inp ->
                        out.outputStream().use { sink ->
                            val buf = ByteArray(64 * 1024)
                            var copied = 0L
                            // Absolute cap too: a hostile/huge
                            // provider stream must not stage
                            // unbounded bytes; past cap play the
                            // original URI instead.
                            val cap = minOf(
                                dir.usableSpace - reserve,
                                4L * 1024 * 1024 * 1024,
                            )
                            while (true) {
                                val n = inp.read(buf)
                                if (n < 0) break
                                copied += n
                                if (copied > cap) {
                                    out.delete()
                                    error("not enough space to stage local video")
                                }
                                sink.write(buf, 0, n)
                            }
                        }
                    } ?: error("no stream")
                dir.listFiles()?.filter { it != out }
                    ?.forEach { runCatching { it.delete() } }
                Uri.fromFile(out)
            }.getOrDefault(data)
            runOnUiThread {
                if (nonce != localOpenNonce) return@runOnUiThread
                pendingLocalOpen = LocalVideoOpen.from(
                    scheme = playable.scheme, address = playable.toString(), mimeType = mime,
                    lastPathSegment = data.lastPathSegment, nonce = nonce,
                )
            }
        }.apply { isDaemon = true; name = "local-video-stage" }.start()
    }

    /**
     * The provider's own idea of what a `content://` row holds, for the sender that declared no
     * type. A provider this app may not read throws, and an unreadable file is a file we do not
     * play — it is not a reason for another app's Intent to crash this activity before it has
     * painted a frame.
     */
    private fun resolvedType(data: Uri): String? = try {
        contentResolver.getType(data)
    } catch (_: Exception) {
        null
    }
}

/**
 * The switch asks; [Brand.dynamicColorAllowed] decides.
 *
 * Effective colour = `storedEnabled && brandAllows`, and the AND is the whole point: with
 * `features.dynamic_color=false` in brand.properties the identity is pinned, so a viewer who
 * flips "Dynamic colour from wallpaper" gets nothing back. That is not a bug to fix here —
 * Theme.kt's policy block says the wallpaper must not get to repaint `primary`, and a user
 * preference that outranked the brand file would be the same violation from the other side.
 *
 * What this does NOT protect: [Brand.schemeDynamicColorDefault] stays the theme's own default, so
 * a re-skin shipping `features.dynamic_color=true` makes this same toggle live without any code
 * change. Android 12+ is still enforced inside RaddStreamTheme; pre-S devices get the brand scheme
 * no matter what both flags say.
 *
 * The panel's theme permission ANDs in as well: the operator can switch dynamic colour off for
 * every phone at once, and a viewer who turned it on still gets the brand scheme until the
 * operator allows it again.
 */
private fun effectiveDynamicColor(storedEnabled: Boolean, panelAllowed: Boolean): Boolean =
    storedEnabled && Brand.dynamicColorAllowed && panelAllowed

/**
 * Branded loading / splash (Lane A, 25 Dec 2026): logo, name and
 * tagline in one centred column with fixed gaps, status/nav insets
 * and side padding — at large font the old padding-only stack let
 * name/tagline wrap into each other and under the status bar.
 * One line for the name, two for the tagline, both centred; the
 * spinner keeps its own gap. Minimum text, jade glass gradient.
 */
@androidx.compose.runtime.Composable
internal fun BrandedLoadingScreen(
    name: String,
    tagline: String,
    loadingText: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 32.dp)
            .testTag("brandedLoading"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // APK4886: splash showed waves+play, no R. Same R mark as
        // the header: jade italic R in a rounded outline box.
        Box(
            modifier = Modifier.size(88.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                .border(com.raddstream.app.ui.theme.RaddTokens.Border.Emphasis, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .testTag("splashLogo"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "R",
                color = MaterialTheme.colorScheme.primary,
                fontSize = com.raddstream.app.ui.theme.brandSp(56),
                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("splashName"),
        )
        if (tagline.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = tagline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("splashTagline"),
            )
        }
        Spacer(Modifier.height(28.dp))
        CircularProgressIndicator(
            modifier = Modifier.size(RaddTokens.Spinner.Page),
            strokeWidth = RaddTokens.Spinner.StrokeLarge,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = loadingText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
