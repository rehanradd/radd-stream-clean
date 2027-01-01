package com.raddstream.app.data.downloads

import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskDao
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.di.CacheScope
import com.raddstream.app.sync.DeviceTrial
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.premiumLockRules
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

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
 * Premium/trial/master-off/premium-for-all never reserve: the same
 * [PremiumLockPolicy.locksVisible] truth the UI paints with, read
 * from the stored panel design + stored entitlement + device trial
 * exactly as the app root resolves the viewer. Admin values ride
 * the design tokens (free download limit default 3), so panel
 * changes apply without an app update.
 */
@Singleton
class PremiumDownloadGate @Inject constructor(
    private val settingsRepository: ServerSettingsRepository,
    private val taskDao: CacheTaskDao,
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

    /** In-flight reservations by identity key, refcounted for nested doors. */
    private val reservations = HashMap<String, Int>()

    init {
        scope.launch {
            combine(
                settingsRepository.panelControl,
                settingsRepository.storedEntitlement,
                settingsRepository.trialSecondsRemaining,
                settingsRepository.trialRecordedAtMs,
            ) { panel, entitlement, trialSeconds, trialRecordedAt ->
                val nowMs = System.currentTimeMillis()
                val trialLeft = if (trialRecordedAt > 0L) {
                    DeviceTrial.secondsRemaining(trialSeconds, trialRecordedAt, nowMs)
                } else {
                    0.0
                }
                val serverVip = entitlement?.vip == true &&
                    (entitlement.vipUntil <= 0.0 ||
                        entitlement.vipUntil > nowMs / 1000.0)
                panel.design to (serverVip || (trialLeft.isFinite() && trialLeft > 0.0))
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
                            task.resourceId?.trim()?.takeIf { it.isNotEmpty() }
                                ?.let { "h:$it" } ?: "keep:${task.id}"
                        }
                        .toSet()
                }
            }
        }
    }

    /** The device ledger registers its counted keys once (avoids a DI cycle). */
    fun registerDeviceKeysProvider(provider: () -> Set<String>) {
        deviceKeysProvider = provider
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
    fun downloadLocked(
        band: String?, titleId: Int = 0,
        season: Int? = null, episode: Int? = null,
        episodeFrom: Int? = null, episodeTo: Int? = null,
    ): Boolean {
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
        if (!limitsApply()) return false
        if (downloadLocked(band, titleId, season, episode)) return true
        return countedRank >= design.premiumFreeDownloadLimit
    }

    /** Live-TV channel lock from the same snapshot. */
    fun liveChannelLocked(index: Int): Boolean =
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
            if (left <= 0) reservations.remove(key) else reservations[key] = left
        }
    }

    companion object {
        /** One identity spelling for both ledgers and reservations. */
        fun identityKey(handle: String): String =
            handle.trim().takeIf { it.isNotEmpty() }?.let { "h:$it" }
                ?: "h:blank:${System.nanoTime()}"

        /** The refusal words every door shares. */
        const val LIMIT_MESSAGE =
            "Free downloads are full. Delete a download or get Premium for unlimited downloads."
    }
}
