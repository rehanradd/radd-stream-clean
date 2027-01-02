package com.raddstream.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.CrashRecorder
import com.raddstream.app.data.CrashReportUploader
import com.raddstream.app.data.CrashReporting
import com.raddstream.app.data.DeviceIdentity
import com.raddstream.app.data.PlaybackBeacons
import com.raddstream.app.data.RemoteConfigWatcher
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.Telemetry
import com.raddstream.app.data.cache.CacheEngineRunner
import com.raddstream.app.data.cache.CacheSweepWorker
import com.raddstream.app.data.cache.KeepTtlHolder
import com.raddstream.app.data.downloads.DownloadService
import com.raddstream.app.data.follow.FollowSeriesWorker
import com.raddstream.app.data.probe.ProbeCoordinator
import com.raddstream.app.work.CatalogIndexSyncWorker
import com.raddstream.app.work.CatalogWarmWorker
import com.raddstream.app.work.ProbeWorker
import com.raddstream.app.data.downloads.DeviceDownloadsRepository
import com.raddstream.app.diagnostics.Diagnostics
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.images.ImageSizingHolder
import com.raddstream.app.player.AppForegroundState
import com.raddstream.app.share.LanShareRunner
import com.raddstream.app.sync.SyncAccountRepository
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Application class — Hilt entry point.
 * Referenced in AndroidManifest.xml as android:name=".RaddStreamApplication"
 */
@HiltAndroidApp
class RaddStreamApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject
    // Lane E: Provider — deferred-startup only, so its graph is
    // not constructed during Application injection/first frame.
    lateinit var cacheEngineRunnerProvider: Provider<CacheEngineRunner>

    @Inject
    // Lane E: Provider — deferred-startup only, so its graph is
    // not constructed during Application injection/first frame.
    lateinit var lanShareRunnerProvider: Provider<LanShareRunner>

    @Inject
    lateinit var keepTtlHolder: KeepTtlHolder

    @Inject
    lateinit var imageSizingHolder: ImageSizingHolder

    @Inject
    // Lane E: Provider — deferred-startup only, so its graph is
    // not constructed during Application injection/first frame.
    lateinit var syncAccountRepositoryProvider: Provider<SyncAccountRepository>

    @Inject
    lateinit var settingsRepository: ServerSettingsRepository

    @Inject
    lateinit var apiProvider: com.raddstream.app.network.ApiProvider

    @Inject
    lateinit var remoteConfigWatcher: RemoteConfigWatcher

    @Inject
    // Lane E: Provider — deferred-startup only, so its graph is
    // not constructed during Application injection/first frame.
    lateinit var deviceDownloadsRepositoryProvider: Provider<DeviceDownloadsRepository>

    @Inject
    // Lane E: Provider — deferred-startup only, so its graph is
    // not constructed during Application injection/first frame.
    lateinit var probeCoordinatorProvider: Provider<ProbeCoordinator>

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    /**
     * Feel-instant S9 — Coil tuning: the Hilt-provided singleton image
     * loader ([com.raddstream.app.di.ImageLoaderModule]). Coil's singleton
     * is whatever this factory returns, so [newImageLoader] is what makes
     * every `SubcomposeAsyncImage` and the S2 prefetch's
     * `context.imageLoader` actually use the tuned caches instead of
     * Coil's defaults — a `@Provides @Singleton` alone would have left a
     * second, untuned loader serving every poster. Hilt injects this field
     * in `onCreate` before `super.onCreate()` returns, and Coil only asks
     * for the loader lazily on the first image load, so the field is set
     * long before the factory is ever called.
     */
    @Inject
    lateinit var imageLoader: ImageLoader

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    /**
     * Feel-instant S7 — Startup diet: the scope the fallback timer below
     * runs on. Deliberately separate from the ad-hoc scope `Telemetry.refresh`
     * uses: the fallback is process-lifetime work, not one launch's refresh.
     */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CrashRecorder.coroutineExceptionHandler("application"))

    /**
     * Feel-instant S7 — Startup diet: the half of `onCreate` that may wait
     * until after the first frame. The lambdas read the injected fields at
     * call time, not at construction time, so building this list here is
     * safe even though the fields are `lateinit` until Hilt injects them
     * (injection happens before `onCreate` runs).
     *
     * What waits, and why it may:
     * - `cacheEngineRunner`: publishes the offline engine and pumps the
     *   scheduler; its first tick, first sweep and playhead collection all
     *   run on its own scope, so nothing here blocks the frame — but the
     *   work itself competes for CPU and disk while the frame composes.
     * - `lanShareRunner`: binds the LAN socket once the opt-in reads on;
     *   the bind and the catalog refresh happen right after it starts.
     *   It reads its preference, never the UI, so this is the only place
     *   the share server is ever constructed — and a fresh install never
     *   exposes a share, because the opt-in is off until the viewer turns
     *   it on.
     * - `startEntitlementWatch` + `ensureDeviceTrialAtLaunch`: the
     *   membership read — a network round-trip on a signed-in device, and
     *   a trial mint on a fresh one. Nothing on the first frame reads the
     *   membership, so it can wait for the frame.
     * - `autoResumeInterruptedOn`: reads the download ledger from disk,
     *   expires stale preparing rows, recovers interrupted rows,
     *   persists once and may start the download service. Deferred
     *   past the first frame AND dispatched to IO (Scope B): the
     *   repository no longer loads the ledger during injection, and
     *   this step no longer does that I/O on the main thread that
     *   posted it.
     *
     * What stays on the critical path, and why: `Brand.load` + `CrashReporting`
     * (the frame cannot paint without the brand, and a crash before the
     * handler installs is a crash nobody counts); `Telemetry` (already
     * backgrounded — its refresh reads DataStore on a background scope);
     * `keepTtlHolder` + `imageSizingHolder` (the first frame reads the
     * values they seed — the TTL the sweep obeys, the poster size every
     * `AsyncImage` asks for); `remoteConfigWatcher` (maintenance mode must
     * cover the whole app from the first paint, and its first refresh is a
     * background network call, not main-thread work); the WorkManager
     * enqueues (cheap registrations, no work runs inline).
     */
    private val deferredStartup = DeferredStartup(
        listOf(
            { cacheEngineRunnerProvider.get().start() },
            { lanShareRunnerProvider.get().start() },
            { syncAccountRepositoryProvider.get().startEntitlementWatch() },
            {
                syncAccountRepositoryProvider.get().ensureDeviceTrialAtLaunch(
                    deviceIdProvider = { DeviceIdentity.trialDeviceId(this) },
                    deviceTokenProvider = { DeviceIdentity.deviceToken(this) },
                )
            },
            {
                // Scope B: ledger load/expire/recover/persist on IO,
                // never on the main thread that posted the deferred
                // steps (or the Default fallback thread).
                applicationScope.launch {
                    deviceDownloadsRepositoryProvider.get().autoResumeInterruptedOn()
                }
            },
            // Device prober, foreground slice (design §5): the app is open
            // and in use, so this is where most of the work happens — one
            // small batch per session, yielding to playback and downloads.
            // A launch scope, not a blocking step: the slice is a network
            // round-trip on a background thread, and a slow server must
            // never hold up the frame. Failures are silent; the worker
            // below and the next launch cover them.
            {
                applicationScope.launch {
                    runCatching { probeCoordinatorProvider.get().runSessionSlice() }
                }
            },
            {
                // Learned pack offsets persist across restarts:
                // bounded JSON in prefs, corrupt data drops, never
                // blocks first frame or playback.
                // Perf (31 Dec 2026): deferred steps run on the
                // main thread (posted after the first frame), and
                // this one is prefs + Gson parsing — dispatch it
                // like the download-resume and probe steps above,
                // so it cannot jank the first Home scroll. The
                // store tolerates a late restore (lookup misses
                // until it lands, exactly as a cold start did
                // before this step existed).
                applicationScope.launch {
                    runCatching {
                        val prefs = getSharedPreferences(
                            "learned_offsets", Context.MODE_PRIVATE,
                        )
                        val gson = com.google.gson.Gson()
                        val type = object :
                            com.google.gson.reflect.TypeToken<
                                List<com.raddstream.app.player.OffsetReport>>(
                            ) {}.type
                        val store = com.raddstream.app.player
                            .PlayerSessionStore.Instance.learnedOffsets
                        val saved: List<
                            com.raddstream.app.player.OffsetReport>? =
                            prefs.getString("reports", null)?.let {
                                runCatching {
                                    gson.fromJson<List<
                                        com.raddstream.app.player.OffsetReport>>(
                                        it, type,
                                    )
                                }.getOrNull()
                            }
                        if (!saved.isNullOrEmpty()) store.restore(saved)
                        store.saver = { reports ->
                            runCatching {
                                prefs.edit().putString(
                                    "reports", gson.toJson(reports),
                                ).apply()
                            }
                        }
                    }
                }
            },
        ),
    )

    /**
     * Feel-instant S7: starts the deferred half of `onCreate` — see
     * [deferredStartup]. Called by `MainActivity` once its first frame is
     * drawn, and by the fallback timer at the end of [onCreate] when no
     * frame ever arrives. Exactly-once either way: the second call is a
     * no-op, so the two triggers can race freely.
     */
    fun startDeferredComponents() {
        deferredStartup.start()
    }

    // The manifest removes WorkManager's default initializer, so this is the
    // only factory that can build a worker — and the only one that can build
    // a @HiltWorker at all.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // TrustedClock first: entitlement/expiry reads must never
        // trust a rolled-back wall clock (clock-rollback residual).
        com.raddstream.app.data.TrustedClock.init(this)
        // Codec pack (Lane1): System.load installed pack .so files
        // before anything can probe NextLib FfmpegLibrary, whose
        // isAvailable answer is cached for the process. No pack
        // installed (panel OFF / bundled build) = fast no-op.
        runCatching {
            com.raddstream.app.work.CodecPackWorker.ensureLoaded(this)
        }
        // 1-23 hardening: the first breadcrumb — the trail starts here, so
        // a crash during Hilt injection still says the process launched.
        // The recorder is not installed yet at this line, so this lands in
        // the in-memory ring only; the file starts with the install below.
        CrashRecorder.breadcrumb("launch: onCreate")
        // Owner 28 Dec 2026: debug diagnostics/script runner removed.
        // DiagnosticsBus default is the problem-only ring (31 Dec
        // 2026): capture on, screen off, in every build.
        // Swap in the runtime brand snapshot before any screen composes. Until this runs,
        // every Brand getter falls back to its compiled BuildConfig constant, so this call
        // can only make the brand *more* current, never blank it.
        // Perf: directory listing + diagnostics off first-frame path.
        applicationScope.launch(Dispatchers.IO) {
            val crashReports = CrashRecorder.listReports(this@RaddStreamApplication)
            DiagnosticsBus.recordAction(
                com.raddstream.app.diagnostics.DiagnosticsType.APP,
                "action app-start",
                "debug=${BuildConfig.DEBUG} build=${BuildConfig.VERSION_CODE} " +
                    "version=${BuildConfig.VERSION_NAME} " +
                    "previousCrash=${crashReports.isNotEmpty()} " +
                    "previousCrashCount=${crashReports.size}",
            )
        }
        Brand.load(this)
        // Crashlytics first, Telemetry second: CrashReporting installs
        // Firebase's uncaught-exception handler, and Telemetry's handler
        // (below) captures it as its `previous` and chains to it — a crash
        // is counted locally AND reported to Crashlytics. See CrashReporting.
        CrashReporting.install(this)
        // Tracking A: the counters exist from the first lines of the process,
        // and the crash handler with them — a crash before this point is a
        // crash before the app did anything worth counting. The snapshot
        // refresh reads the viewer's answers from DataStore on a background
        // scope, so a slow store never holds up the first frame; a store
        // that throws simply leaves the snapshot at "not consented".
        Telemetry.init(this)
        Telemetry.installCrashHandler()
        // 1-23 hardening: the on-device crash + breadcrumb recorder — the
        // file Telemetry's last-crash.txt and Crashlytics cannot leave
        // behind. Installed last, so it is outermost: it writes its file
        // first, then chains to Telemetry → Crashlytics → the default
        // killer. See CrashRecorder.
        CrashRecorder.install(this)
        CrashRecorder.breadcrumb("launch: crash handlers installed")
        // Every-screen breadcrumb: activity resume/pause plus
        // orientation, so any crash trail names the last screen.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: android.app.Activity) {
                CrashRecorder.breadcrumb(
                    "screen-resume " + activity.javaClass.simpleName +
                        " orientation=" + activity.resources.configuration.orientation,
                )
            }
            override fun onActivityPaused(activity: android.app.Activity) {
                CrashRecorder.breadcrumb("screen-pause " + activity.javaClass.simpleName)
            }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) = Unit
            // Foreground truth for the player service's freeze
            // gate: started includes picture-in-picture (paused,
            // not stopped, surface on screen) and excludes
            // background/screen-off (stopped). See
            // AppForegroundState.
            override fun onActivityStarted(a: android.app.Activity) =
                AppForegroundState.onActivityStarted()
            override fun onActivityStopped(a: android.app.Activity) =
                AppForegroundState.onActivityStopped()
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) = Unit
            override fun onActivityDestroyed(a: android.app.Activity) = Unit
        })
        PlaybackBeacons.init(this)
        // Skipped in a unit-test JVM, like the remote-config watcher
        // below: Robolectric recreates this Application per test, so
        // the launch refresh+flush below raced every test that touches
        // the crash queue — a leftover declined consent made the
        // background refresh clearQueue() under
        // CrashCompleteness20261230Test (deleting the crash file /
        // fingerprint ledger mid-assertion), and a leftover accepted
        // consent made the background flush send for real and mark
        // reports sent. Cold first CI attempts landed it mid-test,
        // warm reruns landed it before the test body: the same code
        // failed then passed. Tests drive refresh/flush explicitly
        // through their seams; a phone never has Robolectric classes.
        if (!isUnitTest()) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("application")).launch {
                runCatching { Telemetry.refresh(settingsRepository) }
                // Automatic crash reports: queue from previous process
                // (JVM files + native exit) flushes after consent refresh;
                // offline failure keeps the queue for next launch.
                runCatching { CrashReportUploader.flush(this@RaddStreamApplication, apiProvider) }
                runCatching {
                    val panel = settingsRepository.panelControl.first()
                    PlaybackBeacons.setPanelTracking(
                        panel.futureGateEnabled("ranking_beacon_enabled") ||
                            panel.futureGateEnabled("future_tracking_enabled"),
                    )
                }
            }
            // Consent accepted later (Settings toggle) flushes the queue in
            // the same session instead of waiting for the next launch.
            // Refresh first: flush gates on the refreshed snapshot, and the
            // DataStore emission can beat the Settings refresh.
            // Once per process: collect() never ends, so a repeated
            // onCreate (Robolectric recreates the Application per test)
            // stacked a new collector every time — one consent flip then
            // fired 33 refresh+flush pairs (CI 52625169968), each decline
            // refresh clearing the queue/breadcrumb ring under later tests.
            if (consentFlushWatcherStarted.compareAndSet(false, true)) {
                CoroutineScope(
                    SupervisorJob() + Dispatchers.IO +
                        CrashRecorder.coroutineExceptionHandler("application"),
                ).launch {
                    runCatching {
                        settingsRepository.analyticsConsent
                            .distinctUntilChanged()
                            .collect { consent ->
                                if (consent == true) {
                                    runCatching { Telemetry.refresh(settingsRepository) }
                                    runCatching {
                                        CrashReportUploader.flush(
                                            this@RaddStreamApplication, apiProvider,
                                        )
                                    }
                                }
                            }
                    }
                }
            }
        }
        // Seed the retention window before anything can read it: the sweep's first pass is seconds
        // away, and until this collector's first emission the answer is the 3-hour default rather
        // than the viewer's saved choice. Started here — not lazily by the sweep — because a
        // preference a background component must obey is collected once, at the top, exactly like
        // the LAN share opt-in below.
        keepTtlHolder.start()
        // Seed the image-sizing decision before the first poster composes. The Settings "Image
        // quality" row and the mobile-data switch both write DataStore that nothing else reads; this
        // holder is that reader, so the collectors here are the wire between those two controls and
        // every AsyncImage. Until the first emission the holder answers its own AUTO / Wi-Fi default
        // (640px, nothing blocked), so a cold install renders exactly what it did before this existed.
        imageSizingHolder.start()
        // Feel-instant S7: the deferred half of this method — cache engine,
        // LAN share, membership read, download resume — no longer starts
        // here. `MainActivity` starts it once its first frame is drawn (see
        // `startDeferredComponents`); the fallback timer at the end of this
        // method covers a process that never draws a frame.
        // The operator's switches are process state, not a screen's private fetch: this is the
        // only reader of `/remote-config` that runs before any UI, and it is what makes
        // maintenance mode cover the whole app instead of only a screen someone opened.
        // Skipped in a unit-test JVM: most test classes use this real Application,
        // and the watcher would then poll the LIVE server and fetch the REAL
        // gateway in the test process — its deadman switch persists the
        // published primary into the same DataStore the watcher-discovery
        // fixtures assert on, so a foreign-server test reads ccwu.cc instead
        // of its saved address (a race: green on two identical-code tips,
        // red on the third). Robolectric is test-only, never in an APK.
        if (!isUnitTest()) remoteConfigWatcher.start()
        // Feel-instant S7: the download resume moved with the rest of the
        // deferred half — see `startDeferredComponents`. It used to run here,
        // reading the download ledger from disk on the calling thread.
        // The closed-app sweep: the same TTL auto-delete + low-storage eviction
        // the in-process runner runs every 5 minutes, once a day while the app
        // is closed. KEEP means a reinstall of this line never duplicates the
        // work; a failure never retries, the next day or the next launch
        // covers it.
        // Perf: six WorkManager enqueues (DB registrations) off main
        // before first frame; KEEP + next-launch re-enqueue self-heals.
        val app = this
        applicationScope.launch {
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            CacheSweepWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<CacheSweepWorker>(1, TimeUnit.DAYS).build(),
        )
        // E2 slice 2: the daily new-episode check for followed series.
        // UPDATE: no duplicates, and a changed request replaces the old spec;
        // a failure never retries, the next day covers it. Battery-not-low
        // is the only constraint — Wi-Fi is deliberately not required.
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            FollowSeriesWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            FollowSeriesWorker.request(),
        )
        // Feel-instant S8: the overnight catalog warm + index sync — the
        // client-side twin of the server's 21:00 top-100 pre-warm. UPDATE
        // means a reinstall of these lines never duplicates the work; a
        // failure never retries, the next day covers it. Both run in the
        // overnight window (Wi-Fi + charging + idle, never on a low
        // battery), ≤ 1/day.
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            CatalogWarmWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            CatalogWarmWorker.request(),
        )
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            CatalogIndexSyncWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            CatalogIndexSyncWorker.request(),
        )
        // Launch index sync on any network: first install gets the
        // full local search index without waiting for overnight.
        WorkManager.getInstance(app).enqueueUniqueWork(
            CatalogIndexSyncWorker.LAUNCH_UNIQUE_NAME,
            androidx.work.ExistingWorkPolicy.KEEP,
            CatalogIndexSyncWorker.launchRequest(),
        )
        // Device prober, background slice (design §5): every 6 hours with
        // any internet — no Wi-Fi-only and no charging constraint, by
        // owner order. UPDATE means a reinstall of this line never
        // duplicates the work; a failure never retries, the next run or
        // the next launch covers it.
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            ProbeWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            ProbeWorker.request(),
        )
        }
        // Feel-instant S7 fallback: a process that never draws a frame —
        // started for `PlaybackService`, a worker, or an activity that dies
        // before its first paint — still gets the deferred half, a few
        // seconds in. Five seconds is long enough that any device drawing
        // its first frame in the normal window wins this race, and short
        // enough that a service-only process is never left without its
        // cache engine, LAN socket, or membership read for long. A player
        // that starts before the engine is published is safe either way:
        // every `CacheEngineHolder.engine` reader null-checks it and plays
        // without the cache affordance until the engine lands.
        applicationScope.launch {
            delay(DEFERRED_STARTUP_FALLBACK_DELAY_MILLIS)
            startDeferredComponents()
        }
        // Data Saver mode (Dec 2026): the Wi-Fi trigger for deferred
        // downloads. A download the viewer asked for on mobile data while
        // Wi-Fi-only is on waits in the deferred set; when Wi-Fi arrives,
        // this wakes the download service for each waiting id, and the
        // service's pump starts them (it only ever starts QUEUED rows, so
        // a stale id — completed or cancelled — is a harmless no-op).
        // Skipped in a unit-test JVM: Robolectric tests use this real
        // Application, and a live NetworkCallback would register against a
        // shadow ConnectivityManager for no benefit.
        if (!isUnitTest()) registerDeferredDownloadWifiTrigger()
    }

    /**
     * Data Saver mode (Dec 2026): watch for Wi-Fi and wake any download
     * deferred to it. `onAvailable` fires on a binder thread, so the
     * DataStore read and the service starts run on the application scope.
     * A Wi-Fi flap re-fires, but the service dedupes by id (an id already
     * queued or active is not added twice), so a flap is a no-op.
     */
    private fun registerDeferredDownloadWifiTrigger() {
        val connectivityManager =
            getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val wifiRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        connectivityManager.registerNetworkCallback(
            wifiRequest,
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    applicationScope.launch {
                        val deferred = runCatching {
                            settingsRepository.deferredDownloads.first()
                        }.getOrDefault(emptySet())
                        deferred.forEach { id ->
                            runCatching { DownloadService.start(this@RaddStreamApplication, id) }
                        }
                    }
                }
            },
        )
        // Crash queue retry on connectivity return: launch + consent-accept
        // were the only flush triggers, so opening offline then going online
        // held reports until the next launch. Consent still gates inside
        // flush(); the in-flight guard stops a network flap stacking
        // queued flushes (each retries with backoff) behind the mutex.
        val internetRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager.registerNetworkCallback(
            internetRequest,
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!crashFlushOnNetworkInFlight.compareAndSet(false, true)) return
                    applicationScope.launch {
                        try {
                            runCatching {
                                CrashReportUploader.flush(
                                    this@RaddStreamApplication, apiProvider,
                                )
                            }
                        } finally {
                            crashFlushOnNetworkInFlight.set(false)
                        }
                    }
                }
            },
        )
    }

    companion object {
        /**
         * Feel-instant S7: the fallback window — see the timer at the end of
         * [onCreate]. Long enough for a slow device's first frame to win the
         * race, short enough for a service-only process to come up promptly.
         */
        private const val DEFERRED_STARTUP_FALLBACK_DELAY_MILLIS = 5_000L

        /** The consent-accept crash-flush collector: one per process. */
        private val consentFlushWatcherStarted = AtomicBoolean(false)

        /** One network-return crash flush at a time (flap guard). */
        private val crashFlushOnNetworkInFlight = AtomicBoolean(false)

        /**
         * True when this process is a Robolectric unit test. The runner's
         * classes are test-only — never in an APK — so their presence is a
         * reliable signal with zero production impact. Pinned by
         * RaddStreamApplicationTest.
         */
        internal fun isUnitTest(): Boolean =
            runCatching { Class.forName("org.robolectric.RobolectricTestRunner"); true }
                .getOrDefault(false)
    }
}
