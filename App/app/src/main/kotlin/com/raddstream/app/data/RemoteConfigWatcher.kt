package com.raddstream.app.data

import android.util.Log

import com.raddstream.app.data.probe.ProbeConfig
import com.raddstream.app.data.probe.ProbeEnvironment
import com.raddstream.app.data.probe.ProbePlaybackGate
import com.raddstream.app.di.CacheScope
import com.raddstream.app.network.DynamicServerDiscovery
import com.raddstream.app.network.PanelKnobs
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.player.AdCadenceGovernor
import com.raddstream.app.repository.CatalogRepository
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The one owner that turns the operator's remote-config body into persisted app switches.
 *
 * Before this existed [com.raddstream.app.network.models.VipRemoteConfig.maintenanceMode] was
 * decoded and then dropped: only the VIP screen ever asked for the body, so a catalog under
 * maintenance stayed fully reachable until someone happened to open that screen. The watcher
 * polls the public endpoint on the app's own clock and writes the answer through
 * [ServerSettingsRepository], which is what every screen observes.
 *
 * Failure policy: a failed or malformed poll leaves the last good answer in place. That is
 * deliberate — a server being restarted is exactly when it cannot serve `/remote-config`
 * either, and flipping the app out of maintenance on a network error would defeat the
 * switch. Only a successful, fully decoded body overwrites stored flags.
 */
@Singleton
class RemoteConfigWatcher @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val settings: ServerSettingsRepository,
    private val adCadence: AdCadenceGovernor,
    private val discovery: DynamicServerDiscovery,
    @CacheScope private val scope: CoroutineScope,
) {

    private val started = AtomicBoolean(false)

    /** Coalesces tap-spam on a manual refresh: one in-flight re-read at a time. */
    private val refreshing = AtomicBoolean(false)

    /** Serializes loop tick vs manual refresh vs pending apply.
     *  Before, a manual apply could land a newer body and the loop
     *  then applied the older staged pending over it; two fetches
     *  could also apply out of order and regress the etag. */
    private val applyMutex = Mutex()

    /**
     * FIX 9 (Home network calls): the last good remote-config body this
     * watcher fetched, or null before the first successful poll. Home
     * reads this instead of fetching `/remote-config` a second time per
     * open — the watcher already polls it every 5 minutes, so a Home
     * that fetched it too paid the same body twice. A failed or degraded
     * poll leaves the last good body in place, exactly like the flag
     * saves below; StateFlow only emits when the body actually changes,
     * so a quiet poll costs observers nothing.
     */
    /** Play/download gate; field-injected so tests keep the old ctor. */
    @Inject lateinit var environment: ProbeEnvironment

    /** ETag of the last applied body; memory-only: a cold start has no
     *  lastConfig sections to keep, so it must fetch the full body. */
    @Volatile private var etag: String? = null

    /** Server that minted [etag]. An ETag is one server's
     *  fingerprint: after a manual/discovery server switch the old
     *  value must never ride If-None-Match to the new server — a
     *  coincidentally equal fingerprint (same default config)
     *  would 304 the new server's body away and keep the old
     *  server's config live. */
    @Volatile private var etagServer: String? = null

    /** Slim wire the etag belongs to; slim=1/3 bodies differ. */
    @Volatile private var etagSlim: Int = 3

    /** Fetched while playing/downloading: applied once idle, no re-fetch. */
    @Volatile private var pending: VipRemoteConfig? = null

    /** Server [pending] was fetched from; a switch drops it. */
    @Volatile private var pendingServer: String? = null

    /** Raw wire body of [pending] for last-good re-verification. */
    @Volatile private var pendingRaw: String? = null

    private suspend fun currentServer(): String =
        runCatching { settings.serverUrl.first() }.getOrNull()
            ?.trim()?.trimEnd('/').orEmpty()

    private fun busy(): Boolean =
        ProbePlaybackGate.isPlaybackActive ||
            (::environment.isInitialized && environment.isDownloadActive())

    private val _lastConfig = MutableStateFlow<VipRemoteConfig?>(null)
    val lastConfig: StateFlow<VipRemoteConfig?> = _lastConfig.asStateFlow()

    /** Idempotent: the Application calls this once, before any screen composes. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            // Cold start: staged panel design applies now, once.
            runCatching { settings.promotePendingDesign() }
            // Batch 0.1: last-good paint. Publish the persisted
            // config body (and restore its ETag) before any network
            // poll, so Home panel feed / broadcasts / update notice
            // paint at once and the cold config generation (Lane A
            // ~1.7s) revalidates async behind first paint — a 304
            // then keeps this exact body. Flags/design already
            // persist from that body, so publish-only, no re-apply.
            // Host-isolation generation cold reconcile (27 Dec
            // 2026): a pending purge marker (kill mid-purge) gates
            // unkeyed caches from the first read, and a last-good
            // generation that was never applied re-runs the purge
            // here — even if the server then answers 304 forever.
            val coldServer = currentServer()
            val coldState = runCatching {
                settings.hostIsolationGenerationState()
            }.getOrNull()
            val coldPending = coldState?.second
            if (coldPending != null) {
                CacheGeneration.current =
                    CacheGeneration.generationOfStamp(coldPending)
                CacheGeneration.purging.set(true)
            } else if (coldState?.first != null &&
                CacheGeneration.serverOfStamp(coldState.first) == coldServer
            ) {
                CacheGeneration.current =
                    CacheGeneration.generationOfStamp(coldState.first)
            }
            runCatching { catalogRepository.lastGoodRemoteConfig() }
                .getOrNull()?.takeIf { lastGood ->
                    // A stored body from before signing (or tampered
                    // on disk) never republishes: v1 signature AND
                    // v2/v3/v4 body binding recomputed from the raw
                    // wire body. No raw body stored = refuse.
                    ConfigSafety.configSignatureValid(
                        lastGood.config.configSafety?.blockVersion,
                        lastGood.config.configSafety?.signatureSha256,
                        lastGood.config.configSafety?.configSignature,
                    ) && ConfigSafety.configBodyValid(
                        lastGood.rawJson,
                        lastGood.config.configSafety?.blockVersion,
                        lastGood.config.configSafety?.bodySha256,
                        lastGood.config.configSafety?.bodySignature,
                        lastGood.config.configSafety?.bodySha256V3,
                        lastGood.config.configSafety?.bodySignatureV3,
                        lastGood.config.configSafety?.bodySha256V4,
                        lastGood.config.configSafety?.bodySignatureV4,
                    )
                }?.let { lastGood ->
                    if (_lastConfig.value == null) {
                        // Present-but-empty is a real generation
                        // (backend "" = no isolation); only absent
                        // (null, old server) is unknown.
                        val gen = lastGood.config.hostIsolationGeneration
                            ?.trim()
                        val applied = coldState?.first
                        when {
                            coldPending != null -> {
                                // Purge for the pending stamp (its
                                // server/generation are authoritative),
                                // then re-store last-good: the purge
                                // deleted its Room row.
                                val pendingServer =
                                    CacheGeneration.serverOfStamp(coldPending)
                                        ?: coldServer
                                val pendingGen =
                                    CacheGeneration.generationOfStamp(coldPending)
                                if (pendingGen != null) {
                                    observeGeneration(
                                        pendingServer,
                                        lastGood.config.copy(
                                            hostIsolationGeneration = pendingGen),
                                    )
                                }
                                runCatching {
                                    catalogRepository.storeLastGoodRemoteConfig(
                                        lastGood.config, lastGood.etag,
                                        lastGood.rawJson)
                                }
                            }
                            gen != null &&
                                applied != CacheGeneration.stamp(coldServer, gen) -> {
                                observeGeneration(coldServer, lastGood.config)
                                runCatching {
                                    catalogRepository.storeLastGoodRemoteConfig(
                                        lastGood.config, lastGood.etag,
                                        lastGood.rawJson)
                                }
                            }
                            gen != null -> CacheGeneration.current = gen
                            else -> Unit // old server: first real poll purges
                        }
                        _lastConfig.value = lastGood.config.sanitized()
                        etag = lastGood.etag
                        etagServer = coldServer
                        etagSlim = if (lastGood.config.sections.isEmpty()) {
                            1
                        } else 3
                    }
                }
            // Survived 30s on the active config = stable; clears the
            // crash-loop counter so rollback only fires on real loops.
            launch {
                delay(30_000)
                runCatching { settings.markDesignStable() }
            }
            // One-time default migration (2026-11-29, duckdns -> .cc): an
            // install that still carries the old default moves to the
            // faster primary when it probes healthy — before the first
            // poll, so the first poll already goes to .cc. Once per
            // process (this method is idempotent) and once per install in
            // effect (after it writes, the saved host is .cc). It never
            // throws into this loop, never runs on a timer, and never
            // touches a viewer-chosen server — see
            // DynamicServerDiscovery.migrateSavedServerToPrimary. It runs
            // here, at process start before any screen composes and before
            // the deferred download-resume / playback start, so it never
            // fires mid-playback or mid-download.
            runCatching { discovery.applyGatewayCatalogOnLaunch() }
            var failures = 0
            while (isActive) {
                // Staged body from a busy poll applies as soon as idle.
                // A failed staged apply drops the body AND its etag:
                // keeping either would 304 the new config away, while
                // retrying the same body forever would never fetch a
                // fixed one. Backoff below paces the re-delivery.
                var stagedFailed = false
                applyMutex.withLock {
                    // Server switched while staged: the staged body
                    // is the old server's config — drop it and let
                    // this tick fetch the new server in full.
                    if (pending != null &&
                        pendingServer != currentServer()
                    ) {
                        pending = null; pendingServer = null
                        pendingRaw = null
                    }
                    pending?.takeIf { !busy() }?.let { staged ->
                        val stagedServer = pendingServer
                        val stagedRaw = pendingRaw
                        pending = null; pendingServer = null
                        pendingRaw = null
                        try {
                            applyConfig(staged, rawJson = stagedRaw)
                        } catch (cancelled: CancellationException) {
                            pending = staged
                            pendingServer = stagedServer
                            pendingRaw = stagedRaw
                            throw cancelled
                        } catch (_: Exception) {
                            etag = null; etagServer = null
                            stagedFailed = true
                        }
                    }
                }
                // Staged + still busy: zero-network recheck in 30 s.
                // Fetching here would poll every 30 s through the whole
                // play/download the staging exists to protect; the tick
                // that applies the staged body fetches fresh right after.
                val ok = when {
                    pending != null -> true
                    stagedFailed -> false
                    else -> refreshOnce()
                }
                failures = if (ok) 0 else failures + 1
                // Panel config_poll_s (clamped 60-3600); shipped 5 min.
                // Failure backoff x2 cap 30 min + jitter: a dead server
                // must not cost a radio wake every poll from every phone
                // at the same second. Pending apply rechecks in 30 s
                // with zero network.
                val pollS = _lastConfig.value?.control?.configPollSeconds
                    ?.coerceIn(60, 3600) ?: (REFRESH_INTERVAL_MS / 1000).toInt()
                val baseS = if (pending != null) 30
                    else minOf(pollS shl minOf(failures, 3), 1800)
                delay(baseS * 1_000L + (0..baseS * 100).random())
            }
        }
    }

    /**
     * One immediate re-read of `/remote-config`, outside the five-minute loop — the
     * maintenance screen's Retry button. A tap while a refresh is already running is a
     * no-op rather than a second network call; the loop's own tick is not guarded by
     * this flag, so a manual refresh racing the tick can still double-fetch once —
     * harmless, both writes derive from the same endpoint and land the same values.
     * A failed or malformed poll leaves the last good answer in place, exactly like
     * the loop's: a server being restarted cannot serve `/remote-config` either, and
     * flipping the app out of maintenance on a network error would defeat the switch.
     */
    fun refreshNow() {
        if (!refreshing.compareAndSet(false, true)) return
        scope.launch {
            try {
                refreshOnce()
            } finally {
                refreshing.set(false)
            }
        }
    }

    /** True on 200-applied/staged or 304; false on failure (backoff). */
    private suspend fun refreshOnce(): Boolean =
        applyMutex.withLock { refreshOnceLocked() }

    private suspend fun refreshOnceLocked(
        retryWithoutEtag: Boolean = true,
    ): Boolean {
        val server = currentServer()
        val slim = catalogRepository.preferredRemoteConfigSlim()
        val result = try {
            catalogRepository.getRemoteConfigConditional(
                if (_lastConfig.value != null &&
                    etagServer == server && etagSlim == slim
                ) etag else null,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The configured server did not answer. This is the one place the
            // deadman switch is allowed to run: a failure of the poll we
            // already make, on the background scope the loop already owns —
            // never on launch, never on a timer of its own. The switch
            // enforces its own 30-minute cooldown and its own persistence
            // rule (HTTPS may overwrite the saved primary; plain HTTP stays
            // session-only), and it never throws into this loop. A failed
            // poll still leaves the last good answer in place.
            runCatching { discovery.discoverAndPersistWorkingServer() }
            return false
        }
        if (result.notModified) {
            // 304 with no last-good body in memory keeps nothing:
            // trusting it would leave lastConfig empty until the
            // config changes again. Drop the etag and re-ask once
            // in full, same tick.
            if (_lastConfig.value == null && retryWithoutEtag) {
                etag = null; etagServer = null
                return refreshOnceLocked(retryWithoutEtag = false)
            }
            // A failed generation purge retries even on 304: the
            // last-good body carries the new generation, and
            // without this the pending marker would wait forever
            // behind 304s while unkeyed caches stay gated.
            if (CacheGeneration.purging.get()) {
                _lastConfig.value?.let { observeGeneration(server, it) }
            }
            return true // 304: last good stands, 0 body bytes
        }
        val config = result.config ?: return false
        if (!config.success) return false
        // A degraded body is a shape guarantee, not the operator's decision:
        // the settings row could not be read, so every switch, price and cap
        // in it is a shipped default. Saving any of it would overwrite the
        // operator's real values with defaults — the fail-open the server's
        // own docstring warns about. Keep the last good config instead.
        if (config.settingsUnavailable) return false
        // Signed config, fail closed: an unsigned/wrong-key body,
        // or any body served over a cleartext fallback session,
        // never applies — last-good (or shipped premium-on
        // defaults) stands. Backend signs with the pinned key.
        if (!server.startsWith("https://") || !result.bodyValid ||
            !ConfigSafety.configSignatureValid(
                config.configSafety?.blockVersion,
                config.configSafety?.signatureSha256,
                config.configSafety?.configSignature,
            )
        ) {
            return false
        }
        // Host-isolation generation: observe BEFORE busy-staging.
        // The purge is urgent even while playing/downloading
        // (currently-playing copy is untouched by it); the rest
        // of the config still stages behind busy exactly as
        // today. Generation is deliberately NOT added to
        // `urgent` — that would apply design/flags mid-play.
        // Invariant: no purge may run after the last-good store
        // of the same body (purge clears that Room row), so
        // observe runs here, before any applyConfig store.
        observeGeneration(server, config)
        // Never apply mid-play/download: stage, loop applies when idle.
        // Safety switches are the exception — maintenance / config
        // kill apply at once even while busy (design still stages
        // for next cold start inside savePanelControl); staging a
        // kill switch behind a long download defeated it.
        // The etag commits only with a staged or applied body:
        // committing before a failed apply would make the next poll a
        // 304 and silently lose the new config until it changes again.
        val urgent = config.maintenanceMode ||
            config.configSafety?.killSwitch == true
        if (busy() && !urgent) {
            pending = config; pendingServer = server
            pendingRaw = result.rawJson
            etag = result.etag; etagServer = server
            etagSlim = result.slim; return true
        }
        try {
            applyConfig(config, result.etag, result.rawJson)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Older staged pending must not apply over this newer
            // (failed) body before the re-delivery lands.
            pending = null; pendingServer = null; pendingRaw = null
            return false // old etag stands: next poll re-delivers
        }
        // This body supersedes any older staged pending: the loop
        // must never apply that stale body over this newer one.
        pending = null; pendingServer = null; pendingRaw = null
        etag = result.etag; etagServer = server
        etagSlim = result.slim
        return true
    }

    /**
     * Two-phase host-isolation generation observe (27 Dec 2026).
     * Equality compare: any change purges, including a restore
     * A -> B -> A and isolate/restore through the backend's
     * empty-string no-isolation value. First sight (applied =
     * null) purges once — an upgraded install carries
     * pre-isolation copies. Absent (null) generation = unknown:
     * never purge, never overwrite.
     *
     * Kill windows: before pending write, last-good is still the
     * old generation and the next poll re-delivers; between
     * pending and applied, cold start re-runs the idempotent
     * purge; after applied, purge already finished. A purge
     * failure never fails the config poll: pending stays,
     * [CacheGeneration.purging] stays true (unkeyed reads bypass
     * cache — speed cost, never correctness), retry next poll /
     * 304 / cold start. Sub-purge failures propagate to here
     * (P0): Room clear, Home JSON delete and OkHttp evict run
     * all, then the first failure throws out of
     * purgeForGenerationChange — nothing inside the purge
     * swallows its own failure any more.
     */
    private suspend fun observeGeneration(
        server: String,
        config: VipRemoteConfig,
    ) {
        val gen = config.hostIsolationGeneration?.trim() ?: return
        val stamp = CacheGeneration.stamp(server, gen)
        val state = try {
            settings.hostIsolationGenerationState()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Cannot prove applied: flip logically and gate
            // unkeyed caches until a later observe succeeds.
            CacheGeneration.current = gen
            CacheGeneration.purging.set(true)
            return
        }
        val (applied, pending) = state
        if (applied == stamp && pending == null) {
            CacheGeneration.current = gen
            CacheGeneration.purging.set(false)
            return
        }
        CacheGeneration.current = gen // 1. logical flip first
        CacheGeneration.purging.set(true)
        try {
            settings.setHostIsolationPurgePending(stamp) // 2. durable intent
            val counts = catalogRepository.purgeForGenerationChange() // 3.
            settings.setHostIsolationGenerationApplied(stamp) // 4. commit
            CacheGeneration.purging.set(false)
            // Hash only: never the raw generation, never a host.
            runCatching {
                Log.i("RaddGenPurge",
                    "purged gen=" + gen.hashCode().toString(16) + " " + counts)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            runCatching {
                Log.w("RaddGenPurge",
                    "purge failed gen=" + gen.hashCode().toString(16) +
                        " " + ex::class.java.simpleName)
            }
            // purging stays true; pending (if written) retries.
        }
    }

    private suspend fun applyConfig(
        rawConfig: VipRemoteConfig,
        etagToStore: String? = etag,
        rawJson: String? = null,
    ) {
        // FIX 9: publish the body for Home (and any other reader) — the
        // watcher is the one owner that fetches it, so a screen that needs
        // the panel feed or the update notice reads this instead of
        // paying a second `/remote-config` call for the same body.
        val config = rawConfig.sanitized()
        _lastConfig.value = config
        // Invariant (generation purge): observeGeneration already
        // purged before this store in both the direct and staged
        // paths; never move a purge after this last-good store.
        // Batch 0.1: persist last-good + ETag for next cold paint.
        // Best-effort: a store failure never fails the apply.
        runCatching {
            catalogRepository.storeLastGoodRemoteConfig(
                config, etagToStore, rawJson)
        }
        // Cast removed 28 Dec 2026: a panel `chromecast` key is wire
        // noise now — Gson ignores it, nothing mirrors it.
        val flags = config.featureFlags
        settings.saveRemoteFlags(
            maintenanceMode = config.maintenanceMode,
            downloadsEnabled = flags.downloads && PanelKnobs.downloadsEnabled(config.control),
            sharingEnabled = flags.sharing,
            searchEnabled = flags.search,
            pureCinemaEnabled = flags.pureCinema,
            // Premium master OFF (default) = no quality lock either.
            qualityGateEnabled = !config.premiumForAll && (flags.qualityGate || config.premiumEnabled || config.control.premiumLocksEnabled == 1),
            adsEnabled = config.ads.enabled,
        )
        // The theme rides the same successful body: a failed poll leaves the
        // last good theme in place, exactly like the switches above.
        settings.saveTheme(config.theme)
        // Panel control plane: app_tuning + control defaults, same rule.
        settings.savePanelControl(
            PanelControlPolicy.resolve(
                config.appTuning, config.control,
                config.regionOrder.ifEmpty { config.forceUpdate.regionOrder },
                config.homeSectionOrder,
                config.rules,
                codec = config.codec,
                branding = config.branding,
                safety = config.configSafety,
                installKey = runCatching { settings.installKey() }
                    .getOrDefault(""),
                detail = config.detail,
                ads = config.ads,
                premiumForAll = config.premiumForAll,
                premiumEnabled = config.premiumEnabled || config.control.premiumLocksEnabled == 1,
                premiumLocks = config.premiumLocks,
                premiumTrialDays = config.premiumTrialDays,
                premiumFreeEpisodes = config.premiumFreeEpisodes,
                premiumFreeQualityCap = config.premiumFreeQualityCap,
                premiumFreeDownloadLimit = config.premiumFreeDownloadLimit,
                premiumFreeMyListLimit = config.premiumFreeMyListLimit,
                premiumFreeLiveTvLimit = config.premiumFreeLiveTvLimit,
                premiumPriceText = config.premiumPriceText,
                premiumTrialEnabled = config.premiumTrialEnabled,
                ranking = config.ranking,
            ),
        )
        // Panel beacon kill switch rides the same config apply;
        // OFF purges the pending queue at this moment. Ranking
        // beacons ride ranking_beacon_enabled (backend default 1),
        // not future_tracking alone (live 0 starved ranking);
        // viewer consent still gates in PlaybackBeacons.
        PlaybackBeacons.setPanelTracking(
            PanelKnobs.beaconPanelAllowed(config.control, config.ranking.beaconEnabled),
        )
        // Helper pack: master OFF/kill/no pack or user OFF deletes
        // any installed pack (zero access); ON installs only a newer
        // verified pin. IO off the poll thread; failure keeps last
        // good pack and never breaks the config poll.
        runCatching {
            val manifest = HelperPack.manifestFrom(config.helper)
            val userOn = settings.probeUserEnabled.first()
            val installKey =
                runCatching { settings.installKey() }.getOrDefault("")
            val owner = ConfigSafety.isTestDevice(
                installKey,
                config.configSafety?.testDeviceHashes ?: emptyList(),
            )
            // Host-isolation identity: only a phone whose install
            // key the operator registered in cfg_test_device_ids
            // (hash confirmed above) may send X-Device-Id, so the
            // backend can isolate THIS phone and never real
            // users. Persisted for cold start; deregistration in
            // the panel clears it on the next poll. A config with
            // no safety block fails safe to not-registered.
            runCatching { settings.setTestDeviceRegistered(owner) }
            Telemetry.applyTestDevice(owner, installKey)
            withContext(Dispatchers.IO) {
                HelperPackSync.sync(
                    settings.helperPackStore(), manifest, userOn, owner,
                    appVersion = com.raddstream.app.BuildConfig.VERSION_CODE,
                )
            }
        }
        // P1-1: the operator tab list is gone — the tab set is locked in
        // code (PanelTabs) and no `tabs` value rides this body any more.
        // A body that still carries one is ignored at decode time.
        // The disclaimer rides the same body, under the same rule as the
        // theme: a failed poll leaves the last good text in place, and a
        // body that carries no disclaimer (an older deployment, or the
        // operator retracting it) stores empty. Empty is stored as the
        // panel value, and the dialog resolves the shipped default from it
        // at read time — so a cleared panel field falls back to the default
        // text instead of leaving the app with no disclaimer at all.
        settings.saveDisclaimer(config.disclaimer)
        // The free quality cap rides the same body, under the same rule: a
        // failed poll leaves the last good cap in place, and a body that
        // carries no cap (an older deployment) stores the shipped "480p".
        settings.saveFreeQualityCap(config.premiumFreeQualityCap?.takeIf { it.isNotBlank() } ?: config.control.premiumFreeQualityCap?.takeIf { it.isNotBlank() } ?: config.freeQualityCap)
        // The prober block rides the same body, under the same rule — but
        // only when the body actually carried one. An older deployment
        // that never publishes `probe` must leave the stored config
        // alone: saving shipped defaults over it would silently re-enable
        // a prober the operator turned off, or reset a batch size they set.
        // A malformed block reads as the shipped defaults at resolve time
        // (see ProbeConfig.resolve), never as a crash.
        config.probe?.let { settings.saveProbeConfig(ProbeConfig.resolve(it)) }
        // The caps travel with the switch, and only a body that carries them overrides what this
        // build already enforces — a partial body leaves the shipped 25/12/4 windows in force
        // rather than resetting them to something the operator never asked for.
        //
        // Two bodies can name a cap: the `ads` block this app has always read, and the server's own
        // `engagement.cadence`, which is what `engagement.ad_grant()` enforces server-side. Both
        // are handed over so the policy has one merge point for them rather than every call site
        // picking a favourite.
        //
        // The whole cadence block is guarded because it is the only part of a poll that writes to
        // Room: a locked or half-migrated database must cost the viewer an ad window, not the app.
        // An uncaught throw here would kill the process on the next five-minute tick.
        try {
            adCadence.publishLimits(config.ads, config.engagement)
            com.raddstream.app.player.AdsConfigHolder
                .publish(config.ads)
            if (!config.ads.enabled || config.ads.killSwitch) {
                // The operator turned the surfaces off, so every window they were enforcing goes
                // with them. Idempotent: a deployment that has never enabled ads costs one DELETE
                // per poll.
                adCadence.clearForDisabledSwitch()
            } else {
                adCadence.refresh()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The governor keeps enforcing whatever it already had loaded. Refusing to update the
            // windows is the conservative direction: it cannot invent an impression.
        }
    }

    companion object {
        /** Five minutes: fast enough to notice an operator switch, cheap enough to ignore. */
        const val REFRESH_INTERVAL_MS = 5L * 60_000L
    }
}
