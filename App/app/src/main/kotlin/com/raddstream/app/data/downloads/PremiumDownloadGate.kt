package com.raddstream.app.data.downloads

import android.content.Context
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.data.DeviceIdentity
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.TrustedClock
import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskDao
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.di.CacheScope
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.bearerHeader
import com.raddstream.app.network.models.DownloadClaimBlock
import com.raddstream.app.network.models.DownloadClaimItemWire
import com.raddstream.app.network.models.DownloadClaimRequest
import com.raddstream.app.network.models.DownloadClaimResponse
import com.raddstream.app.network.models.DownloadClaimScopeWire
import com.raddstream.app.network.models.DownloadClaimVerdict
import com.raddstream.app.network.models.DownloadStateRequest
import com.raddstream.app.network.models.downloadClaimVerdict
import com.raddstream.app.sync.DeviceTrial
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.premiumLockRules
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.HttpException

/**
 * The one free-download limit gate, at the enqueue doors themselves.
 *
 * Before this, the limit was only a UI check reading the device-file
 * ledger: HLS keeps (cache engine) were never counted, Smart
 * Downloads re-ran past the limit because its HLS enqueues added no
 * device row, a double-tap raced the stale UI count, and undo/retry
 * re-downloaded with no check at all. Every door that can create or
 * revive a counted download now reserves a slot here first:
 * device enqueue / HLS-file / direct-url / preparing row / undo /
 * FAILED retry, and cache keep / keepAuto / FAILED resume.
 *
 * Counted = one identity per download the viewer holds or is
 * fetching, across BOTH ledgers, deduplicated by handle: device
 * rows not FAILED, plus keep tasks the viewer asked for
 * (USER_REQUESTED priority — silent previews never count) not
 * FAILED/EXPIRED/DELETED. A FAILED row holds no slot; reviving it
 * is a new download and must fit again. Reservations cover the gap
 * between the check and the row landing, so two taps in the same
 * frame cannot both take the last slot; a reservation for a handle
 * already counted (duplicate tap, preparing row adopting, pause/
 * resume of a counted row) always passes and takes no second slot.
 *
 * Server counting (Jan 2027): a Free enqueue first claims one
 * counted slot from POST /api/v2/account/downloads/claim
 * ([claimBeforeEnqueue]) — the local count alone reset on reinstall
 * / second phone. Shadow answers proceed, an enforcing denial
 * enqueues nothing and raises the Premium sheet, and a Free claim
 * that cannot reach the server blocks honestly instead of silently
 * downloading uncounted. Premium/trial/master-off/premium-for-all
 * never reserve and never claim: the same
 * [PremiumLockPolicy.locksVisible] truth the UI paints with, read
 * from the stored panel design + stored entitlement + device trial
 * exactly as the app root resolves the viewer. Admin values ride
 * the design tokens (free download limit default 3), so panel
 * changes apply without an app update.
 */
@Singleton
class PremiumDownloadGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: ServerSettingsRepository,
    private val taskDao: CacheTaskDao,
    private val apiProvider: ApiProvider,
    @CacheScope private val scope: CoroutineScope,
) {
    /** Panel + viewer snapshot; defaults = master off = no gate. */
    @Volatile
    private var design: AppDesignTokens = AppDesignTokens()

    @Volatile
    private var isVip: Boolean = false

    /** Counted device-row identity keys, registered by the device ledger owner. */
    @Volatile
    private var deviceKeysProvider: () -> Set<String> = { emptySet() }

    /** Counted keep keys, kept fresh by the task collector below. */
    @Volatile
    private var keepKeysCache: Set<String> = emptySet()

    /** Counted keeps as (identity key, createdAt) for offline rank. */
    @Volatile
    private var keepOrderedCache: List<Pair<String, Long>> = emptyList()

    /** Counted device rows as (identity key, enqueuedAt), same rank. */
    @Volatile
    private var deviceOrderedProvider: () -> List<Pair<String, Long>> =
        { emptyList() }

    /** In-flight reservations by identity key, refcounted for nested doors. */
    private val reservations = HashMap<String, Int>()

    /** Identities whose server claim already passed in this tap pipeline. */
    private val claimedInFlight = HashSet<String>()

    /** Serializes server claims so a double-tap claims once. */
    private val claimMutex = Mutex()
    private val lifecycleMutex = Mutex()

    /** F1 probe dedupe: last probe time per identity. */
    private val lastProbeAtMs = HashMap<String, Long>()

    /** Guards the durable lifecycle outbox in claim prefs. */
    private val outboxLock = Any()

    /**
     * Premium-sheet notice for a denied download (same pattern as
     * the My List limit notice): the nav graph paints the existing
     * PremiumLockSheet when this moves. UI look unchanged.
     */
    private val _premiumLimitNotice = MutableStateFlow(0L)
    val premiumLimitNotice: StateFlow<Long> = _premiumLimitNotice.asStateFlow()

    init {
        scope.launch {
            combine(
                settingsRepository.panelControl,
                settingsRepository.storedEntitlement,
                settingsRepository.trialSecondsRemaining,
                settingsRepository.trialRecordedAtMs,
                // Ticker: expiry must flip while the app stays open
                // offline, not only on the next store write.
                kotlinx.coroutines.flow.flow {
                    while (true) {
                        emit(Unit)
                        kotlinx.coroutines.delay(60_000L)
                    }
                },
            ) { panel, entitlement, trialSeconds, trialRecordedAt, _ ->
                val nowMs = TrustedClock.nowMs()
                val trialLeft = if (trialRecordedAt > 0L) {
                    DeviceTrial.secondsRemaining(trialSeconds, trialRecordedAt, nowMs)
                } else {
                    0.0
                }
                val serverVip = entitlement?.vip == true &&
                    (entitlement.vipUntil <= 0.0 ||
                        entitlement.vipUntil > nowMs / 1000.0)
                // Cached entitlement past the offline grace (no server
                // contact for 30d of device-on time) entitles nothing
                // until refreshed — bounds rollback+reboot+offline.
                val fresh = TrustedClock.entitlementFresh()
                panel.design to (fresh &&
                    (serverVip || (trialLeft.isFinite() && trialLeft > 0.0)))
            }.collect { (newDesign, vip) ->
                design = newDesign
                isVip = vip
            }
        }
        scope.launch {
            runCatching {
                taskDao.observeAllActive().collect { tasks ->
                    keepKeysCache = tasks
                        .filter { task ->
                            task.priorityEnum == CachePriority.USER_REQUESTED &&
                                task.stateEnum != CacheTaskState.FAILED &&
                                task.stateEnum != CacheTaskState.EXPIRED &&
                                task.stateEnum != CacheTaskState.DELETED
                        }
                        .map { task ->
                            val key = task.resourceId?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { "h:$it" } ?: "keep:${task.id}"
                            key to task.createdAtWallClock
                        }
                        .also { keepOrderedCache = it }
                        .map { it.first }
                        .toSet()
                }
            }
        }
    }

    /** The device ledger registers its counted keys once (avoids a DI cycle). */
    fun registerDeviceKeysProvider(provider: () -> Set<String>) {
        deviceKeysProvider = provider
    }

    /** Ordered counted device rows, for the combined offline rank. */
    fun registerDeviceOrderedProvider(
        provider: () -> List<Pair<String, Long>>,
    ) {
        deviceOrderedProvider = provider
    }

    /**
     * One offline rank across BOTH ledgers, oldest first, one slot
     * per identity. Ranking each ledger alone granted the free
     * limit twice after expiry (first 3 device rows AND first 3
     * keeps all played free) while the download count itself is
     * both-ledgers. Null when the key is in neither ledger.
     */
    fun combinedOfflineRank(key: String): Int? {
        val device = runCatching { deviceOrderedProvider() }
            .getOrDefault(emptyList())
        val merged = (device + keepOrderedCache)
            .sortedBy { it.second }
            .distinctBy { it.first }
        val index = merged.indexOfFirst { it.first == key }
        return index.takeIf { it >= 0 }
    }

    /** True when the free plan's limits apply to this viewer at all. */
    fun limitsApply(): Boolean = PremiumLockPolicy.locksVisible(
        design.premiumEnabled, isVip, design.premiumForAll,
    )

    /** The admin free-download limit currently in force (default 3). */
    fun freeDownloadLimit(): Int = design.premiumFreeDownloadLimit

    /**
     * Pack lock from the same snapshot, for doors below the UI
     * (DetailViewModel keep/play of a packed print, pack-only season
     * sheet): a whole-season file is locked when any episode inside
     * it is locked — Season 1's free episodes never unlock the pack.
     */
    fun packLocked(titleId: Int, season: Int?, episodeFrom: Int?, episodeTo: Int?): Boolean =
        PremiumLockPolicy.packLocked(
            design.premiumEnabled, isVip, design.premiumForAll,
            design.premiumLockRules(), titleId, season, episodeFrom, episodeTo,
        )

    /**
     * Repository-level premium lock for one download/play target:
     * panel locked quality + exact free-cap height + title/season/
     * episode/pack rules, judged below the UI so player, paste,
     * batch, Smart, resume and deep-link doors cannot bypass a
     * lock the screen painted. Unknown band locks for free
     * viewers (never guessed free); a scope with no title id
     * (paste/direct) is judged on quality only by callers that
     * pass a band.
     */
    /** premium_access_* modes (Team4): download/offline/720/1080. */
    fun accessLocked(band: String?): Boolean {
        if (design.premiumForAll) return false
        if (!design.premiumAllowed("download", isVip)) return true
        val height = band?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        if (height >= 1080 &&
            !design.premiumAllowed("download_1080", isVip)) return true
        if (height >= 720 &&
            !design.premiumAllowed("download_720", isVip)) return true
        return false
    }

    fun downloadLocked(
        band: String?, titleId: Int = 0,
        season: Int? = null, episode: Int? = null,
        episodeFrom: Int? = null, episodeTo: Int? = null,
    ): Boolean {
        if (accessLocked(band)) return true
        if (!limitsApply()) return false
        val rules = design.premiumLockRules()
        if (band != null && PremiumLockPolicy.qualityLocked(
                design.premiumEnabled, isVip, design.premiumForAll,
                rules, band,
            )
        ) return true
        if (titleId <= 0) return false
        if (episodeFrom != null || episodeTo != null) {
            return packLocked(titleId, season, episodeFrom, episodeTo)
        }
        return PremiumLockPolicy.targetLocked(
            design.premiumEnabled, isVip, design.premiumForAll,
            rules, titleId, season, episode,
        )
    }

    /**
     * Offline playback after entitlement ends: a file downloaded
     * under Premium/trial is not permanent free playback. Locked
     * when its quality/episode locks, or its counted rank is past
     * the free download limit. Files are never deleted by this.
     */
    fun localPlayLocked(
        countedRank: Int, band: String?, titleId: Int = 0,
        season: Int? = null, episode: Int? = null,
    ): Boolean {
        if (!design.premiumForAll &&
            !design.premiumAllowed("offline", isVip)) return true
        if (!limitsApply()) return false
        if (downloadLocked(band, titleId, season, episode)) return true
        // Limit 0 = unlimited (backend/admin contract), never
        // "every rank is past a zero limit".
        return design.premiumFreeDownloadLimit > 0 &&
            countedRank >= design.premiumFreeDownloadLimit
    }

    /**
     * [localPlayLocked] judged by the combined both-ledger rank
     * of [key]; [fallbackRank] (the caller's own-ledger rank) is
     * used only when the key is unknown to the gate, so a cold
     * collector can never unlock a row the caller counted late.
     */
    fun localPlayLockedByKey(
        key: String, fallbackRank: Int, band: String?,
        titleId: Int = 0, season: Int? = null, episode: Int? = null,
    ): Boolean = localPlayLocked(
        countedRank = combinedOfflineRank(key) ?: fallbackRank,
        band = band, titleId = titleId,
        season = season, episode = episode,
    )

    /** Live-TV channel lock from the same snapshot. */
    fun liveChannelLocked(index: Int): Boolean =
        (!design.premiumForAll &&
            !design.premiumAllowed("live_tv", isVip)) ||
            index < 0 && limitsApply() ||
            PremiumLockPolicy.liveChannelLocked(
                design.premiumEnabled, isVip, design.premiumForAll,
                index, design.premiumFreeLiveTvLimit,
            )

    /** Every counted identity right now: both ledgers + live reservations. */
    fun countedKeys(): Set<String> {
        val device = runCatching { deviceKeysProvider() }.getOrDefault(emptySet())
        val reserved = synchronized(reservations) { reservations.keys.toSet() }
        return device + keepKeysCache + reserved
    }

    /** The honest free-download count for UI/Smart pre-checks. */
    fun countedCount(): Int = countedKeys().size

    /** Would [extra] new downloads fit under the free limit right now? */
    fun limitReached(extra: Int = 1): Boolean =
        PremiumLockPolicy.downloadLimitReached(
            design.premiumEnabled, isVip, design.premiumForAll,
            countedCount(), extra, design.premiumFreeDownloadLimit,
        )

    /**
     * Reserve one slot for [handle]. True = proceed (premium, master
     * off, already counted/reserved, or a free slot was taken);
     * false = free limit full, refuse in words. Pair every true
     * with [release] once the row exists (the row then counts
     * itself) or the attempt failed; releasing a key that never
     * reserved is a no-op, so doors may release blindly. Count and
     * claim happen under one lock, so two taps racing for the last
     * slot cannot both pass: the loser counts the winner's
     * reservation (or its landed row) before deciding.
     */
    fun tryReserve(handle: String): Boolean {
        if (!limitsApply()) return true
        val key = identityKey(handle)
        synchronized(reservations) {
            val counted = runCatching { deviceKeysProvider() }
                .getOrDefault(emptySet()) + keepKeysCache + reservations.keys
            if (key !in counted && PremiumLockPolicy.downloadLimitReached(
                    design.premiumEnabled, isVip, design.premiumForAll,
                    counted.size, 1, design.premiumFreeDownloadLimit,
                )
            ) {
                return false
            }
            reservations[key] = (reservations[key] ?: 0) + 1
            return true
        }
    }

    /** Give a reservation back (row landed and counts itself, or attempt failed). */
    fun release(handle: String) {
        val key = identityKey(handle)
        synchronized(reservations) {
            val left = (reservations[key] ?: 0) - 1
            if (left <= 0) {
                reservations.remove(key)
                claimedInFlight.remove(key)
            } else {
                reservations[key] = left
            }
        }
    }

    /**
     * Claim one server-counted slot before enqueue, on top of the
     * local reservation. Contract mirrors [tryReserve]/[release]:
     * [ClaimOutcome.Proceed] means the reservation is HELD and the
     * caller must [release] it once the row lands or the attempt
     * fails; Denied/Offline have already given the reservation back
     * and the caller must enqueue nothing.
     *
     * Order: local slot first (a locally-full Free plan denies with
     * the sheet and no network call), then the server claim with a
     * persisted idempotency key + scope. Premium/trial/master-off/
     * premium-for-all proceed unclaimed; [serverClaim] false is the
     * pasted-direct door, whose address must never leave the phone
     * (counted locally only). A download whose claim already passed
     * in this pipeline (nested doors) or is persisted with a claim
     * id (duplicate tap / counted row) proceeds without re-claiming;
     * a FAILED revive re-presents the same idempotency key so the
     * server dedupes instead of double-counting.
     */
    suspend fun claimBeforeEnqueue(
        handle: String,
        band: String? = null,
        downloadScope: DownloadScope? = null,
        copyId: Long? = null,
        serverClaim: Boolean = true,
        reclaim: Boolean = false,
    ): ClaimOutcome {
        if (!tryReserve(handle)) {
            // F1: locally full used to deny with no network call,
            // so shadow would_deny never recorded on one device.
            // Probe record-only (server audit row, no slot taken,
            // no start burned); the local denial stands either way.
            if (serverClaim) probeLocalFull(handle, band, downloadScope, copyId)
            _premiumLimitNotice.value = System.currentTimeMillis()
            return ClaimOutcome.Denied
        }
        if (!limitsApply() || !serverClaim) {
            return ClaimOutcome.Proceed(persistedClaim(handle))
        }
        val key = identityKey(handle)
        synchronized(reservations) {
            if (key in claimedInFlight) {
                return ClaimOutcome.Proceed(persistedClaim(handle))
            }
        }
        try {
            return claimMutex.withLock {
                synchronized(reservations) {
                    if (key in claimedInFlight) {
                        return@withLock ClaimOutcome.Proceed(persistedClaim(handle))
                    }
                }
                val existing = persistedClaim(handle)
                // Revive/undo passes reclaim: re-present the same
                // idempotency key so a server-released claim counts
                // again and a still-counted one dedupes.
                // A persisted claimId alone proves nothing after
                // delete/release — skip the server call only when
                // this handle is counted right now; otherwise
                // re-present so the slot counts again.
                if (!reclaim && !existing?.claimId.isNullOrBlank() &&
                    key in countedKeys()
                ) {
                    synchronized(reservations) { claimedInFlight.add(key) }
                    return@withLock ClaimOutcome.Proceed(existing)
                }
                // Persist idempotency + scope BEFORE the call: a
                // crash or lost answer retries with the same key.
                val pending = (existing ?: PersistedDownloadClaim(
                    claimId = null,
                    idempotencyKey = UUID.randomUUID().toString(),
                    handle = handle.trim(),
                    claimedAtMs = System.currentTimeMillis(),
                )).copy(
                    band = band?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.band,
                    postId = downloadScope?.identityPostId?.takeIf { it > 0 }
                        ?: existing?.postId ?: 0,
                    workId = downloadScope?.identityWorkId?.takeIf { it > 0L }
                        ?: existing?.workId ?: 0L,
                    workRef = downloadScope?.identityWorkRef ?: existing?.workRef,
                    season = downloadScope?.season?.takeIf { it > 0 }
                        ?: existing?.season ?: 0,
                    episode = downloadScope?.episode?.takeIf { it > 0 }
                        ?: existing?.episode ?: 0,
                    copyId = copyId ?: existing?.copyId,
                )
                persistClaim(pending)
                val verdict = requestServerClaim(pending)
                when (verdict.first) {
                    DownloadClaimVerdict.PROCEED,
                    DownloadClaimVerdict.SHADOW_PROCEED -> {
                        val landed = pending.copy(
                            claimId = verdict.second?.claimId
                                ?.trim()?.takeIf { it.isNotEmpty() }
                                ?: pending.claimId,
                            mode = verdict.second?.mode
                                ?: if (verdict.first ==
                                    DownloadClaimVerdict.SHADOW_PROCEED
                                ) "shadow" else pending.mode,
                            claimedAtMs = System.currentTimeMillis(),
                        )
                        persistClaim(landed)
                        // A revived claim (undo/retry after release)
                        // must report lifecycle again, even a repeat
                        // of the status that released it last time.
                        landed.claimId?.takeIf { it.isNotEmpty() }?.let {
                            claimPrefs().edit().remove("lc:$it").apply()
                        }
                        synchronized(reservations) { claimedInFlight.add(key) }
                        ClaimOutcome.Proceed(landed)
                    }
                    DownloadClaimVerdict.DENIED -> {
                        release(handle)
                        _premiumLimitNotice.value = System.currentTimeMillis()
                        ClaimOutcome.Denied
                    }
                    DownloadClaimVerdict.UNAVAILABLE -> {
                        release(handle)
                        ClaimOutcome.Offline
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            release(handle)
            throw cancelled
        }
    }

    /** One claim call; every failure shape maps to a verdict, never throws. */
    private suspend fun requestServerClaim(
        pending: PersistedDownloadClaim,
        probe: Boolean = false,
    ): Pair<DownloadClaimVerdict, DownloadClaimBlock?> {
        val scopeWire = DownloadClaimScopeWire(
            postId = pending.postId.takeIf { it > 0 },
            workId = pending.workId.takeIf { it > 0L },
            workRef = pending.workRef,
            season = pending.season.takeIf { it > 0 },
            episode = pending.episode.takeIf { it > 0 },
            band = pending.band,
            copyId = pending.copyId,
        )
        return try {
            val authorization = runCatching {
                bearerHeader(settingsRepository.syncKey.first())
            }.getOrNull()
            val deviceToken = runCatching {
                DeviceIdentity.deviceToken(context)
            }.getOrNull()?.takeIf { it.isNotBlank() }
            val answer = withTimeoutOrNull(CLAIM_TIMEOUT_MS) {
                apiProvider.current().claimDownload(
                    authorization = authorization,
                    deviceToken = deviceToken,
                    body = DownloadClaimRequest(
                        idempotencyKey = pending.idempotencyKey,
                        handle = pending.handle,
                        streamId = pending.handle,
                        scope = scopeWire,
                        postId = scopeWire.postId,
                        workId = scopeWire.workId,
                        workRef = scopeWire.workRef,
                        season = scopeWire.season,
                        episode = scopeWire.episode,
                        band = scopeWire.band,
                        copyId = scopeWire.copyId,
                        localCount = countedCount(),
                        freeLimit = freeDownloadLimit(),
                        probe = probe.takeIf { it },
                        // Backend claim shape (items[]/title_id):
                        // post_id is the catalog title id, work_id
                        // names the same title (prepare door reads
                        // work_id as title_id). No known title =
                        // no item; the verdict rules then keep a
                        // shadow answer proceeding, never "full".
                        items = (pending.postId.takeIf { it > 0 }
                            ?.toLong()
                            ?: pending.workId.takeIf { it > 0L })
                            ?.let { titleId ->
                                listOf(
                                    DownloadClaimItemWire(
                                        titleId = titleId,
                                        seasonNumber = pending.season
                                            .takeIf { it > 0 },
                                        episodeNumber = pending.episode
                                            .takeIf { it > 0 },
                                        quality = pending.band,
                                    ),
                                )
                            },
                    ),
                )
            } ?: return DownloadClaimVerdict.UNAVAILABLE to null
            val block = answer.claimBlock()
            downloadClaimVerdict(block, ok = answer.ok) to block
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: HttpException) {
            // An enforcing denial may ride an error status; read
            // its claim block instead of guessing from the status.
            val parsed = runCatching {
                val text = http.response()?.errorBody()?.string()
                    ?.trim()?.takeIf { it.isNotEmpty() && it.length <= 65_536 }
                text?.let {
                    com.google.gson.Gson()
                        .fromJson(it, DownloadClaimResponse::class.java)
                }
            }.getOrNull()
            val block = parsed?.claimBlock()
            downloadClaimVerdict(block, ok = parsed?.ok, httpCode = http.code()) to block
        } catch (_: IOException) {
            DownloadClaimVerdict.UNAVAILABLE to null
        } catch (_: Exception) {
            DownloadClaimVerdict.UNAVAILABLE to null
        }
    }

    /**
     * F1 record-only probe for a locally-full Free denial. Fresh
     * idempotency key, never persisted: the server stores an
     * audit row with would_deny and counts nothing, so a later
     * real claim after a delete is untouched. Fire-and-forget;
     * offline just loses the audit row, never blocks the sheet.
     */
    private fun probeLocalFull(
        handle: String,
        band: String?,
        downloadScope: DownloadScope?,
        copyId: Long?,
    ) {
        val key = identityKey(handle)
        val now = System.currentTimeMillis()
        synchronized(lastProbeAtMs) {
            if (now - (lastProbeAtMs[key] ?: 0L) < PROBE_DEDUPE_MS) return
            lastProbeAtMs[key] = now
        }
        val existing = persistedClaim(handle)
        val pending = PersistedDownloadClaim(
            claimId = null,
            idempotencyKey = UUID.randomUUID().toString(),
            handle = handle.trim(),
            band = band?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.band,
            postId = downloadScope?.identityPostId?.takeIf { it > 0 }
                ?: existing?.postId ?: 0,
            workId = downloadScope?.identityWorkId?.takeIf { it > 0L }
                ?: existing?.workId ?: 0L,
            workRef = downloadScope?.identityWorkRef ?: existing?.workRef,
            season = downloadScope?.season?.takeIf { it > 0 }
                ?: existing?.season ?: 0,
            episode = downloadScope?.episode?.takeIf { it > 0 }
                ?: existing?.episode ?: 0,
            copyId = copyId ?: existing?.copyId,
            claimedAtMs = now,
        )
        scope.launch { runCatching { requestServerClaim(pending, probe = true) } }
    }

    /**
     * F2 claim lifecycle: downloading/paused confirm the claim
     * active (reservation TTL no longer frees a held file's slot),
     * completed marks it held, failed/deleted release the server
     * slot at once. Durable outbox: queued in prefs first, flushed
     * in order, dropped only on a definitive answer (2xx/404/410);
     * offline keeps the queue for the next report/flush. Same
     * status for the same claim is sent once. Fire-and-forget:
     * local delete/complete never waits on the network.
     */
    fun reportClaimLifecycle(handle: String, claimId: String?, status: String) {
        val id = claimId?.trim()?.takeIf { it.isNotEmpty() }
            ?: persistedClaim(handle)?.claimId?.takeIf { it.isNotEmpty() }
            ?: return
        val prefs = claimPrefs()
        synchronized(outboxLock) {
            if (prefs.getString("lc:$id", null) == status) return
            val queue = runCatching {
                JSONArray(prefs.getString(LIFECYCLE_OUTBOX, "[]"))
            }.getOrDefault(JSONArray())
            val next = JSONArray()
            // A newer status for the same claim supersedes queued
            // older ones (deleted after completed needs one call).
            for (i in 0 until queue.length()) {
                val item = queue.optJSONObject(i) ?: continue
                if (item.optString("claim_id") != id) next.put(item)
            }
            next.put(JSONObject().put("claim_id", id).put("status", status))
            while (next.length() > MAX_LIFECYCLE_OUTBOX) next.remove(0)
            prefs.edit()
                .putString(LIFECYCLE_OUTBOX, next.toString())
                .putString("lc:$id", status)
                .apply()
        }
        scope.launch { flushLifecycleOutbox() }
    }

    /** Flush queued lifecycle reports in order; stop at first transient failure. */
    suspend fun flushLifecycleOutbox() {
        lifecycleMutex.withLock {
            while (true) {
                val head = synchronized(outboxLock) {
                    runCatching {
                        JSONArray(claimPrefs().getString(LIFECYCLE_OUTBOX, "[]"))
                            .optJSONObject(0)
                    }.getOrNull()
                } ?: return
                val claimId = head.optString("claim_id")
                val status = head.optString("status")
                if (claimId.isEmpty() || status.isEmpty()) {
                    dropLifecycleHead(claimId, status)
                    continue
                }
                val done = try {
                    val authorization = runCatching {
                        bearerHeader(settingsRepository.syncKey.first())
                    }.getOrNull()
                    val deviceToken = runCatching {
                        DeviceIdentity.deviceToken(context)
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                    withTimeoutOrNull(CLAIM_TIMEOUT_MS) {
                        apiProvider.current().reportDownloadState(
                            authorization = authorization,
                            deviceToken = deviceToken,
                            body = DownloadStateRequest(claimId, status),
                        )
                    } != null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (http: HttpException) {
                    // 404/410: claim gone/expired server-side, the
                    // slot is already free; anything else retries.
                    http.code() == 404 || http.code() == 410
                } catch (_: Exception) {
                    false
                }
                if (!done) return
                dropLifecycleHead(claimId, status)
            }
        }
    }

    private fun dropLifecycleHead(claimId: String, status: String) {
        synchronized(outboxLock) {
            val prefs = claimPrefs()
            val queue = runCatching {
                JSONArray(prefs.getString(LIFECYCLE_OUTBOX, "[]"))
            }.getOrDefault(JSONArray())
            // A newer status queued during the flush superseded
            // the head; dropping by claim_id alone ate the newest
            // report (e.g. deleted after completed).
            if (queue.length() > 0 &&
                queue.optJSONObject(0)?.optString("claim_id") == claimId &&
                queue.optJSONObject(0)?.optString("status") == status
            ) {
                queue.remove(0)
                prefs.edit().putString(LIFECYCLE_OUTBOX, queue.toString()).apply()
            }
        }
    }

    /** The persisted claim for [handle], if one was ever made. */
    fun persistedClaim(handle: String): PersistedDownloadClaim? =
        runCatching {
            val raw = claimPrefs().getString(identityKey(handle), null)
                ?: return null
            val json = JSONObject(raw)
            PersistedDownloadClaim(
                claimId = json.optString("claim_id").takeIf { it.isNotEmpty() },
                idempotencyKey = json.optString("idempotency_key"),
                handle = json.optString("handle", handle.trim()),
                band = json.optString("band").takeIf { it.isNotEmpty() },
                postId = json.optInt("post_id"),
                workId = json.optLong("work_id"),
                workRef = json.optString("work_ref").takeIf { it.isNotEmpty() },
                season = json.optInt("season"),
                episode = json.optInt("episode"),
                copyId = json.optLong("copy_id").takeIf { it > 0L },
                mode = json.optString("mode").takeIf { it.isNotEmpty() },
                claimedAtMs = json.optLong("claimed_at_ms"),
            ).takeIf { it.idempotencyKey.isNotEmpty() }
        }.getOrNull()

    private fun claimPrefs() =
        context.getSharedPreferences(CLAIM_PREFS, Context.MODE_PRIVATE)

    /** Persist claim_id + idempotency + scope for one identity. */
    private fun persistClaim(claim: PersistedDownloadClaim) {
        runCatching {
            val json = JSONObject()
                .put("claim_id", claim.claimId ?: "")
                .put("idempotency_key", claim.idempotencyKey)
                .put("handle", claim.handle)
                .put("band", claim.band ?: "")
                .put("post_id", claim.postId)
                .put("work_id", claim.workId)
                .put("work_ref", claim.workRef ?: "")
                .put("season", claim.season)
                .put("episode", claim.episode)
                .put("copy_id", claim.copyId ?: 0L)
                .put("mode", claim.mode ?: "")
                .put("claimed_at_ms", claim.claimedAtMs)
            val prefs = claimPrefs()
            val editor = prefs.edit()
                .putString(identityKey(claim.handle), json.toString())
            // Bound the ledger: oldest claims beyond the cap go.
            // Prune only claim rows, oldest first: the outbox and
            // lc: lifecycle keys share this prefs file and must
            // never be evicted as if they were claims.
            val claimKeys = prefs.all.keys.filter {
                it.startsWith("h:") && it != identityKey(claim.handle)
            }
            if (claimKeys.size >= MAX_PERSISTED_CLAIMS) {
                claimKeys
                    .sortedBy { k ->
                        runCatching {
                            JSONObject(prefs.getString(k, "") ?: "")
                                .optLong("claimed_at_ms")
                        }.getOrDefault(0L)
                    }
                    .take(claimKeys.size - MAX_PERSISTED_CLAIMS + 1)
                    .forEach { editor.remove(it) }
            }
            editor.apply()
        }
    }

    companion object {
        /** One identity spelling for both ledgers and reservations. */
        fun identityKey(handle: String): String =
            handle.trim().takeIf { it.isNotEmpty() }?.let { "h:$it" }
                ?: "h:blank"

        /** The refusal words every door shares. */
        const val LIMIT_MESSAGE =
            "Free downloads are full. Delete a download or get Premium for unlimited downloads."

        /** Free + server unreachable: blocked honestly, never uncounted. */
        const val OFFLINE_MESSAGE =
            "You're offline. Free downloads need a connection to check " +
                "your download limit — reconnect and try again."

        private const val CLAIM_PREFS = "premium_download_claims"
        private const val CLAIM_TIMEOUT_MS = 10_000L
        private const val MAX_PERSISTED_CLAIMS = 200
        private const val PROBE_DEDUPE_MS = 60_000L
        private const val LIFECYCLE_OUTBOX = "lifecycle_outbox"
        private const val MAX_LIFECYCLE_OUTBOX = 100
    }
}

/** What [PremiumDownloadGate.claimBeforeEnqueue] decided. */
sealed interface ClaimOutcome {
    /** Claim passed (or not needed); reservation held, caller releases. */
    data class Proceed(val claim: PersistedDownloadClaim?) : ClaimOutcome

    /** Free limit full (local or server-enforced): no enqueue, sheet raised. */
    data object Denied : ClaimOutcome

    /** Free claim could not reach the server: no enqueue, honest words. */
    data object Offline : ClaimOutcome
}

/**
 * One persisted server claim: claim_id + idempotency key + scope,
 * keyed by download identity in the gate's ledger and stamped onto
 * device rows, so retry/resume/undo re-present the same claim
 * instead of counting one download twice.
 */
data class PersistedDownloadClaim(
    val claimId: String?,
    val idempotencyKey: String,
    val handle: String,
    val band: String? = null,
    val postId: Int = 0,
    val workId: Long = 0L,
    val workRef: String? = null,
    val season: Int = 0,
    val episode: Int = 0,
    val copyId: Long? = null,
    val mode: String? = null,
    val claimedAtMs: Long = 0L,
) {
    /** Scope as one JSON string for row stamping. */
    fun scopeJson(): String = JSONObject()
        .put("post_id", postId)
        .put("work_id", workId)
        .put("work_ref", workRef ?: "")
        .put("season", season)
        .put("episode", episode)
        .put("band", band ?: "")
        .put("copy_id", copyId ?: 0L)
        .toString()
}
