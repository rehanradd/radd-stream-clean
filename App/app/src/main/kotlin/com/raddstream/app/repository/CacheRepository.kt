package com.raddstream.app.repository

import com.raddstream.app.data.cache.AdmitDecision
import com.raddstream.app.data.cache.CacheCoordinator
import com.raddstream.app.data.cache.CacheOrigin
import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskDao
import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.data.cache.EvictionPlanner
import com.raddstream.app.data.cache.KeepSourceFactory
import com.raddstream.app.data.cache.KeepsBudgetStatus
import com.raddstream.app.data.cache.StorageGate
import com.raddstream.app.data.cache.UptimeClock
import com.raddstream.app.data.downloads.ClaimOutcome
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.PremiumDownloadGate
import com.raddstream.app.data.downloads.downloadProtocolVerdict
import com.raddstream.app.data.cache.KeepIdentity
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipePlanCodec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * The one thing a caller asked to keep, and the honest verdict of the storage gate on it.
 *
 * The rule this type exists to enforce: a refusal is NEVER silently dropped. When the device
 * cannot absorb the file the caller gets [NoSpace] back and must say so out loud; a keep that
 * started gets [Enqueued]; tapping the same handle twice is [AlreadyKept], not a second download.
 */
sealed class KeepOutcome {
    /** A task row was inserted and the engine is driving it. */
    data class Enqueued(val taskId: Long) : KeepOutcome()

    /** This handle is already kept (or already downloading); nothing new started. */
    data class AlreadyKept(val taskId: Long) : KeepOutcome()

    /** The storage gate refused: free space is needed before a keep can start. */
    data class NoSpace(val requiredBytes: Long, val availableBytes: Long) : KeepOutcome()

    /** The handle could not be turned into one of our own redirector sources. */
    object Unavailable : KeepOutcome()

    /** Free download limit full: this keep would be one download too many. */
    object PremiumLimit : KeepOutcome()

    /** Free server claim unreachable offline: nothing enqueued. */
    object Offline : KeepOutcome()
}

/**
 * The facade ViewModels talk to for offline keeps. It owns the enqueue decision — free-space
 * admission through [StorageGate]/[EvictionPlanner] and the retention origin that the existing
 * [com.raddstream.app.data.cache.TtlPolicy] ages out — and delegates every byte and every state
 * transition to [CacheCoordinator]. It invents no policy of its own.
 *
 * WHAT A KEEP IS HERE: priority [CachePriority.USER_REQUESTED] (an explicit ask downloads eagerly
 * and is never pre-empted by opportunistic preview work) with origin [CacheOrigin.AUTO_PREVIEW],
 * so it still ages out through the injected retention window after it finishes — exactly what the
 * owner asked for ("auto-delete after the configured window"), and deliberately NOT
 * [com.raddstream.app.data.cache.CacheCoordinator.keepNow], which would make it permanent.
 *
 * NO PROVENANCE LEAKS THROUGH: a keep is keyed by our own opaque handle. The only address ever
 * stored is [CacheTaskEntity.currentUrl], and the factory that produced it
 * ([KeepSourceFactory]) only ever builds our redirector. No site, hoster, or upstream URL is
 * accepted, stored, or returned here.
 */
@Singleton
class CacheRepository @Inject constructor(
    private val coordinator: CacheCoordinator,
    private val taskDao: CacheTaskDao,
    private val factory: KeepSourceFactory,
    private val storage: StorageGate,
    private val clock: UptimeClock,
    private val premiumGate: PremiumDownloadGate,
) {

    /** Every keep that has not been auto-deleted or cancelled, newest first — the list UI feeds on. */
    fun tasksFlow(): Flow<List<CacheTaskEntity>> = taskDao.observeAllActive()

    /** Offline keep play lock after entitlement ends. */
    suspend fun localPlayLocked(taskId: String): Boolean {
        val rows = list().filter {
            it.originEnum == CacheOrigin.USER_KEEP &&
                it.stateEnum != CacheTaskState.FAILED
        }.sortedBy { it.createdAtWallClock }
        val row = rows.firstOrNull { it.id == taskId.toLongOrNull() } ?: return false
        val key = row.resourceId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "h:$it" } ?: "keep:${row.id}"
        return premiumGate.localPlayLockedByKey(
            key = key, fallbackRank = rows.indexOf(row), band = row.band,
            titleId = row.postId,
            season = row.season.takeIf { it > 0 },
            episode = row.episode.takeIf { it > 0 },
        )
    }

    /** A one-shot snapshot of the same list, for callers that are not observing. */
    suspend fun list(): List<CacheTaskEntity> = taskDao.listAllActive()

    /**
     * Keep one opaque handle for offline playback. Seeds it through our redirector, asks the
     * storage gate whether the device can absorb it, and only then inserts a task and hands it to
     * the engine. A refusal returns [KeepOutcome.NoSpace] instead of quietly doing nothing.
     *
     * The row this creates is NOT yet permanent: like a preview it is inserted with an
     * `AUTO_PREVIEW` origin and only [CachePriority.USER_REQUESTED] priority, and it is
     * [com.raddstream.app.data.cache.CacheCoordinator.keepNow] that moves both the task and its file
     * row to `USER_KEEP` — the origin [TtlPolicy] rule 1 refuses to delete and
     * [com.raddstream.app.data.cache.EvictionCandidate] refuses to evict. That is why
     * [com.raddstream.app.data.cache.OfflineCacheEngine.adopt] calls the two in one sequence: a
     * caller that enqueued through this method and never pinned would download a file the sweeper
     * ages out on schedule while the Downloads list calls it kept.
     */
    suspend fun keep(
        handle: String,
        title: String,
        sizeBytes: Long?,
        resumable: Boolean,
        printLabel: String = "",
        /**
         * The catalog post id this keep belongs to (0 = unknown). It rides
         * the seed into the task row so the Downloads auto-delete sweep can
         * match a finished movie by identity instead of by title string —
         * two works sharing a title must never cross-delete each other.
         * Legacy rows and player-adopted keeps without one stay 0 and are
         * never auto-deleted: unknown means keep, never guess.
         */
        postId: Int = 0,
        scope: DownloadScope? = null,
        recipePlan: RecipePlan? = null,
        band: String? = null,
        protocol: String? = null,
    ): KeepOutcome = enqueue(
        handle = handle,
        title = title,
        sizeBytes = sizeBytes,
        resumable = resumable,
        printLabel = printLabel,
        priority = CachePriority.USER_REQUESTED,
        scope = scope,
        recipePlan = recipePlan,
        band = band,
        protocol = protocol,
        // An explicit ask may displace other work: that is what the viewer asked for, and the
        // eviction planner's own ranking decides what goes.
        mayEvictForAdmission = true,
        // The row is inserted AUTO_PREVIEW and promoted to USER_KEEP by keepNow right after
        // enqueue — so the admission check must already charge it against the keeps budget
        // (C-5), or a keep could be admitted that the budget would have refused.
        incomingOrigin = CacheOrigin.USER_KEEP,
        postId = postId,
    )

    /**
     * An automatic keep (Smart Downloads): the same priority as an
     * explicit keep — [CachePriority.USER_REQUESTED], so the scheduler
     * treats it as a real download and drives it eagerly — but it must
     * never evict something the viewer asked to keep in order to make
     * room for bytes nobody requested, so admission is `Admit` only and
     * an `EvictThenAdmit` answer is a refusal ([KeepOutcome.NoSpace]),
     * the `preview()` rule. A third combination, and the reason this is
     * a separate call rather than a flag on [keep]: the caller shows the
     * refusal out loud (Smart Downloads pauses on low space) instead of
     * the preview's invisibility.
     */
    suspend fun keepAuto(
        handle: String,
        title: String,
        sizeBytes: Long?,
        resumable: Boolean,
        printLabel: String = "",
        postId: Int = 0,
        scope: DownloadScope? = null,
        recipePlan: RecipePlan? = null,
        band: String? = null,
        protocol: String? = null,
    ): KeepOutcome {
        // Automatic keep refuses a conditional-only copy: an
        // unverified last resort is a manual choice, never bytes
        // fetched silently. Explicit keep() stays available.
        if (downloadProtocolVerdict(protocol, recipePlan).conditional) {
            return KeepOutcome.Unavailable
        }
        return enqueue(
        handle = handle,
        title = title,
        sizeBytes = sizeBytes,
        resumable = resumable,
        printLabel = printLabel,
        priority = CachePriority.USER_REQUESTED,
        mayEvictForAdmission = false,
        postId = postId,
        scope = scope,
        recipePlan = recipePlan,
        band = band,
        protocol = protocol,
        )
    }

    /**
     * The player is watching [handle], so the engine would like bytes ahead of the playhead.
     *
     * Same row, same identity, two deliberate differences from [keep], and both are the reason this
     * is a separate call rather than a flag on it:
     *  - priority [CachePriority.AUTO_PREVIEW], which is what makes the work pre-emptible by a real
     *    keep and what the scheduler's network + budget gate applies to at all;
     *  - admission only ever [AdmitDecision.Admit]. A preview must never delete something the viewer
     *    asked to keep in order to make room for bytes nobody requested, so an `EvictThenAdmit`
     *    answer is a refusal here and a green light for [keep]. The caller shows nothing either way:
     *    an opportunistic pass that did not start is invisible by design, and the alternative —
     *    telling a viewer their watch failed for storage reasons — would be a gate dressed as an
     *    error message.
     *
     * An existing row is never downgraded: a task already enqueued as an explicit keep stays an
     * explicit keep no matter who asks next.
     *
     * Pre-resolve better (2026-11-13): [firstSeed] marks a detail-open first
     * seed, whose first fill is capped at the small window. The mark is
     * registered inside the enqueue, before the drive the enqueue starts,
     * so the first pass cannot race ahead of it — and a refused enqueue
     * returns before any mark is set, so a seed that never happened caps
     * nothing later.
     */
    suspend fun preview(
        handle: String,
        title: String,
        sizeBytes: Long?,
        resumable: Boolean,
        printLabel: String = "",
        firstSeed: Boolean = false,
        seedBytesCap: Long? = null,
        // Resume seed point: byte playback starts near. Primed on
        // the coordinator BEFORE the enqueue drive, so the first
        // pass fills ahead of the resume point, not byte 0.
        startByte: Long = 0L,
    ): KeepOutcome {
        if (startByte > 0L) {
            coordinator.primePlayheadByte(
                com.raddstream.app.data.cache.KeepIdentity.sourceKeyFor(handle),
                startByte,
            )
        }
        return enqueue(
            handle = handle,
            title = title,
            sizeBytes = sizeBytes,
            resumable = resumable,
            printLabel = printLabel,
            priority = CachePriority.AUTO_PREVIEW,
            mayEvictForAdmission = false,
            firstSeed = firstSeed,
            seedBytesCap = seedBytesCap,
        )
    }

    private suspend fun enqueue(
        handle: String,
        title: String,
        sizeBytes: Long?,
        resumable: Boolean,
        printLabel: String,
        priority: CachePriority,
        mayEvictForAdmission: Boolean,
        firstSeed: Boolean = false,
        seedBytesCap: Long? = null,
        postId: Int = 0,
        /** Origin the write will carry — a USER_KEEP also competes for the keeps budget. */
        incomingOrigin: CacheOrigin = CacheOrigin.AUTO_PREVIEW,
        scope: DownloadScope? = null,
        recipePlan: RecipePlan? = null,
        band: String? = null,
        protocol: String? = null,
    ): KeepOutcome {
        // Free limit at the keep door: HLS keeps were never counted
        // by the old UI check, so Smart Downloads and HLS downloads
        // ran past the limit. Viewer-asked keeps reserve a slot;
        // silent previews (AUTO_PREVIEW) never count and never gate.
        // An already-counted handle passes (duplicate tap / counted
        // row re-arm); a FAILED or preview row reviving must fit.
        if (priority != CachePriority.USER_REQUESTED) {
            return enqueueGated(handle, title, sizeBytes, resumable, printLabel, priority, mayEvictForAdmission, firstSeed, seedBytesCap, postId, incomingOrigin, scope, recipePlan, band, protocol)
        }
        val s = scope?.normalized()
        if (premiumGate.downloadLocked(
                band = band, titleId = s?.identityPostId ?: postId,
                season = s?.season?.takeIf { it > 0 },
                episode = s?.episode?.takeIf { it > 0 },
            )
        ) return KeepOutcome.PremiumLimit
        // Server claim before enqueue (shadow proceeds, deny =
        // Premium sheet + no row, offline Free blocked honestly).
        when (premiumGate.claimBeforeEnqueue(
            handle = handle,
            band = band,
            downloadScope = s ?: DownloadScope(postId = postId),
            copyId = recipePlan?.remintRecipe()?.copyId,
        )) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied -> return KeepOutcome.PremiumLimit
            ClaimOutcome.Offline -> return KeepOutcome.Offline
        }
        try {
            return enqueueGated(handle, title, sizeBytes, resumable, printLabel, priority, mayEvictForAdmission, firstSeed, seedBytesCap, postId, incomingOrigin, scope, recipePlan, band, protocol)
        } finally {
            premiumGate.release(handle)
        }
    }

        private suspend fun enqueueGated(
        handle: String,
        title: String,
        sizeBytes: Long?,
        resumable: Boolean,
        printLabel: String,
        priority: CachePriority,
        mayEvictForAdmission: Boolean,
        firstSeed: Boolean = false,
        seedBytesCap: Long? = null,
        postId: Int = 0,
        /** Origin the write will carry — a USER_KEEP also competes for the keeps budget. */
        incomingOrigin: CacheOrigin = CacheOrigin.AUTO_PREVIEW,
        scope: DownloadScope? = null,
        recipePlan: RecipePlan? = null,
        band: String? = null,
        protocol: String? = null,
    ): KeepOutcome {
        // DASH gate, keep door: this engine saves HLS only and
        // there is no DASH saver, so a proven-DASH plan never
        // becomes a keep row (mixed hls+dash keeps as hls; the
        // download mint waves exclude the dash recipes).
        if (downloadProtocolVerdict(protocol, recipePlan).refused) {
            return KeepOutcome.Unavailable
        }
        // Batch B: unknown is not HLS. A recipe keep stamps
        // KIND_HLS and mints HLS only, so it needs proven HLS
        // (an eligible HLS recipe, or an HLS plan label with no
        // eligible recipe proving another shape). Progressive
        // and unknown plans belong to the device-file door.
        if (recipePlan != null &&
            WireRecipe.normalizeProtocol(protocol) != "hls" &&
            !recipePlanProvenHls(recipePlan)
        ) {
            return KeepOutcome.Unavailable
        }
        val downloadScope = (scope ?: DownloadScope(postId = postId)).normalized()
            .backfilledWith(DownloadScope(postId = postId))
        val recipePlanJson = RecipePlanCodec.encode(recipePlan)
        val seed = if (recipePlan != null && recipePlanJson != null) {
            // Recipe keep: no server resolve/redirector. Identity is the
            // copy handle; currentUrl is a non-fetchable placeholder and
            // the coordinator phone-mints from the persisted plan.
            val clean = handle.trim().takeIf { it.isNotEmpty() }
                ?: return KeepOutcome.Unavailable
            com.raddstream.app.data.cache.KeepSeed(
                sourceKey = KeepIdentity.sourceKeyFor(clean),
                handle = clean,
                redirectUrl = "recipe://$clean",
                linkKind = CacheCoordinator.KIND_HLS,
                releaseId = postId.toLong(),
                totalSizeBytes = sizeBytes?.takeIf { it > 0 && !KeepIdentity.isPlaylistSized(it) } ?: 0L,
                headers = recipePlan.recommendedRecipe()?.headers.orEmpty(),
            )
        } else {
            factory.seedForKeep(handle, sizeBytes, resumable, postId) ?: return KeepOutcome.Unavailable
        }
        // G1 (9 Dec 2026): the seed carries the per-URL headers the
        // server served for this link — register them against the
        // redirector URL before any fetch runs, so the keep manager, the
        // ahead buffer and the segment fetcher all send them. In-memory
        // only: a restart forgets them and the task fetches exactly as
        // before. Registered even when a row already exists (re-arm path
        // below), so a re-drive after the registry was cleared still
        // finds them.
        UrlHeaderRegistry.shared.register(seed.redirectUrl, seed.headers)

        val existing = taskDao.getBySourceKey(seed.sourceKey)
        if (existing != null && existing.stateEnum != CacheTaskState.DELETED) {
            val mergedScope = existing.downloadScope().backfilledWith(downloadScope)
            if (mergedScope != existing.downloadScope()) {
                taskDao.updateDownloadScope(
                    id = existing.id,
                    season = mergedScope.season,
                    episode = mergedScope.episode,
                    postId = mergedScope.postId,
                    workId = mergedScope.workId,
                    workRef = mergedScope.workRef,
                    workType = mergedScope.workType,
                    localOnly = mergedScope.localOnly,
                )
            }
            if (recipePlanJson != null) {
                taskDao.updateRecipePlan(
                    id = existing.id,
                    recipePlanJson = recipePlanJson,
                    band = band ?: recipePlan?.band,
                    linkKind = CacheCoordinator.KIND_HLS,
                    currentUrl = seed.redirectUrl,
                    resourceId = seed.handle,
                )
            }
            // Already kept, or still downloading: re-arm the engine, never start a second copy.
            if (firstSeed) coordinator.setFirstSeedWindow(seed.sourceKey, seedBytesCap)
            coordinator.startTask(seed.sourceKey)
            return KeepOutcome.AlreadyKept(existing.id)
        }

        val osFree = storage.osFreeBytes()
        when (val decision = admitGate(seed.totalSizeBytes, incomingOrigin)) {
            is AdmitDecision.Admit -> Unit
            // `availableBytes` is the device's genuine free space, never the rule that
            // refused: the caller's sentence is "needs X, Y free", and a per-file cap or
            // a ceiling headroom is not free space.
            is AdmitDecision.RejectPerFileCap ->
                return KeepOutcome.NoSpace(decision.requestedBytes, osFree)
            is AdmitDecision.RejectTooBigForCeiling ->
                return KeepOutcome.NoSpace(decision.requestedBytes, osFree)
            is AdmitDecision.RejectKeepsBudgetExceeded ->
                return KeepOutcome.NoSpace(seed.totalSizeBytes, osFree)
            is AdmitDecision.RejectNoEvictableHeadroom ->
                return KeepOutcome.NoSpace(seed.totalSizeBytes, osFree)
            is AdmitDecision.EvictThenAdmit ->
                if (!mayEvictForAdmission) return KeepOutcome.NoSpace(seed.totalSizeBytes, osFree)
        }

        val entity = CacheTaskEntity(
            sourceKey = seed.sourceKey,
            releaseId = seed.releaseId,
            linkKind = seed.linkKind,
            currentUrl = seed.redirectUrl,
            resourceId = seed.handle,
            title = title.trim(),
            printLabel = printLabel.trim(),
            origin = CacheOrigin.AUTO_PREVIEW.name,
            priority = priority.name,
            state = CacheTaskState.QUEUED.name,
            totalSizeBytes = seed.totalSizeBytes,
            enqueueElapsedRealtime = clock.nowElapsedRealtime(),
            createdAtWallClock = System.currentTimeMillis(),
            season = downloadScope.season,
            episode = downloadScope.episode,
            postId = downloadScope.postId,
            workId = downloadScope.workId,
            workRef = downloadScope.workRef,
            workType = downloadScope.workType,
            localOnly = downloadScope.localOnly,
            recipePlanJson = recipePlanJson,
            band = band ?: recipePlan?.band,
        )
        val insertedId = taskDao.insertIfAbsent(entity)
        val taskId = if (insertedId != -1L) insertedId
        else taskDao.getBySourceKey(seed.sourceKey)?.id ?: return KeepOutcome.Unavailable

        if (firstSeed) coordinator.setFirstSeedWindow(seed.sourceKey, seedBytesCap)
        coordinator.startTask(seed.sourceKey)
        return KeepOutcome.Enqueued(taskId)
    }

    /** Abandon a keep: the engine stops its job, drops its bytes, and removes it from the list. */
    suspend fun cancel(taskId: Long) = coordinator.cancelTask(taskId)

    /** Pause a keep the viewer stopped: bytes stay, the tick leaves it alone until Resume. */
    suspend fun pause(taskId: Long) = coordinator.pauseTask(taskId)

    /** Live transfer rate for one keep, or 0 while calculating or stalled. */
    fun liveRateBytesPerSec(taskId: Long): Long = coordinator.liveRateBytesPerSec(taskId)

    /**
     * Re-drive a keep the engine parked (paused after a storage
     * suspension or a retry backoff). False = nothing started: a
     * FAILED keep holds no free-download slot, so reviving it must
     * fit the limit again, exactly like a fresh download.
     */
    suspend fun resume(taskId: Long): Boolean {
        val task = taskDao.getById(taskId) ?: return false
        if (premiumGate.downloadLocked(
                band = task.band, titleId = task.postId,
                season = task.season.takeIf { it > 0 },
                episode = task.episode.takeIf { it > 0 },
            )
        ) return false
        if (task.stateEnum != CacheTaskState.FAILED) {
            coordinator.startTask(task.sourceKey)
            return true
        }
        val handle = task.resourceId?.takeIf { it.isNotBlank() } ?: task.sourceKey
        if (premiumGate.downloadLocked(
                band = task.band, titleId = task.postId,
                season = task.season.takeIf { it > 0 },
                episode = task.episode.takeIf { it > 0 },
            )
        ) return false
        // FAILED revive claims again with the same idempotency
        // key; deny/offline starts nothing (caller says why).
        when (premiumGate.claimBeforeEnqueue(
            handle = handle,
            band = task.band,
            downloadScope = task.downloadScope(),
            reclaim = true,
        )) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied, ClaimOutcome.Offline -> return false
        }
        try {
            coordinator.startTask(task.sourceKey)
            return true
        } finally {
            premiumGate.release(handle)
        }
    }

    /**
     * Run the pure [EvictionPlanner] admission against live device + workspace numbers. The engine's
     * own write-time gate re-checks every chunk; this is only the up-front "would a whole file ever
     * fit" question that lets us refuse a keep honestly BEFORE inserting a doomed row.
     */
    private suspend fun admitGate(requestedBytes: Long, incomingOrigin: CacheOrigin = CacheOrigin.AUTO_PREVIEW): AdmitDecision {
        val now = clock.nowElapsedRealtime()
        return EvictionPlanner.admit(
            requestedBytes = requestedBytes,
            currentUsedBytes = storage.workspaceUsedBytes(),
            osFreeBytes = storage.osFreeBytes(),
            limits = storage.limits(),
            candidates = storage.currentCandidates(now),
            nowElapsedRealtime = now,
            incomingOrigin = incomingOrigin,
        )
    }

    /** Where the user-keeps budget stands — the Downloads storage card warns from 75% full. */
    suspend fun keepsBudgetStatus(): KeepsBudgetStatus {
        val now = clock.nowElapsedRealtime()
        return EvictionPlanner.keepsBudgetStatus(storage.currentCandidates(now), storage.limits())
    }
}

// Batch B: proven-HLS verdict for the recipe keep door. Pure.
// An eligible HLS recipe proves it; an HLS plan label proves it
// only while no eligible recipe proves progressive or DASH.
// Unknown plan plus unknown recipes stays unknown, never HLS.
internal fun recipePlanProvenHls(plan: RecipePlan): Boolean {
    val eligible = plan.recipes.orEmpty().filterNotNull()
        .filter { it.downloadEligible() }
    if (eligible.any {
            WireRecipe.normalizeProtocol(it.protocol) == "hls"
        }
    ) return true
    if (WireRecipe.normalizeProtocol(plan.protocol) != "hls") {
        return false
    }
    return eligible.none {
        val shape = WireRecipe.normalizeProtocol(it.protocol)
        shape == "progressive" || shape == "dash"
    }
}
