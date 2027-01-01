package com.raddstream.app.data.cache

import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.http.applyPerItemHeaders
import com.raddstream.app.http.harvestFrom
import com.raddstream.app.player.recipe.RecipePlanCodec
import com.raddstream.app.player.recipe.RecipeReporter
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.mintFailureDiagnosticLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.raddstream.app.data.downloads.HlsFilePlaylist
import com.raddstream.app.data.downloads.clampFrozenEstimate
import com.raddstream.app.data.downloads.manifestTotalBytes
import com.raddstream.app.data.downloads.actualMintedDownloadBand
import com.raddstream.app.data.downloads.relabelPrintLabel
import com.raddstream.app.data.downloads.resolveSaverBand
import com.raddstream.app.data.downloads.saverBandFromBandMap
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** A freshly (re)resolved source for one resource, produced by the app's resolver layer. */
data class ResolvedSource(
    val releaseId: Long,
    val linkKind: String,
    val url: String,
    val resourceId: String?,
    val sizeBytes: Long?,
)

/** Phase C HLS keep resolution: variant, intentional master-for-renditions,
 * media playlist itself, or refuse. Null variant must never mean master. */
internal sealed class HlsVariantResolution {
    data class Variant(val url: String, val estimate: Long?) : HlsVariantResolution()
    data class MasterForRenditions(val estimate: Long?) : HlsVariantResolution()
    data class MediaPlaylist(val estimate: Long?) : HlsVariantResolution()
    data object Refuse : HlsVariantResolution()
}

/** Injected by the wiring layer so the cache never depends on `CatalogRepository` directly. */
fun interface SourceResolver {
    suspend fun reResolve(sourceKey: String, releaseId: Long): ResolvedSource?
}

/**
 * Orchestrates cache tasks: it is the single owner of the scheduler tick, the running-job set,
 * the state transitions, and the player handoff. Everything policy-heavy (which ranges, whether
 * space is available, whether a file should die) already lives in the pure classes and is
 * unit-tested; this class only sequences them against Room, OkHttp and coroutines.
 *
 * The two player-facing entry points are the whole boundary contract:
 *  - [onPlayheadAdvanced] — Media3 reports progress; we run ONE bounded auto-preview pass.
 *  - [keepNow] — the user tapped "keep this"; we adopt existing bytes and drive a full download.
 */
class CacheCoordinator(
    private val scope: CoroutineScope,
    private val taskDao: CacheTaskDao,
    private val manifestDao: ByteRangeManifestDao,
    private val fileDao: CacheFileDao,
    private val aheadFetcher: AheadExecutor,
    private val rangeFetcher: RangeByteFetcher,
    private val hlsBuffer: HlsAheadBuffer,
    private val storage: StorageGate,
    private val resolver: SourceResolver,
    private val clock: UptimeClock,
    private val policy: SchedulerPolicy,
    private val networkProvider: @JvmSuppressWildcards () -> NetworkClass,
    /**
     * R3: the Media3 bridge for user-requested HLS keeps. Null in tests and
     * anywhere the bridge is unavailable — then HLS keeps drive through
     * [HlsAheadBuffer] exactly as before.
     */
    private val hlsKeepDownloader: HlsKeepDownloader? = null,
    /** Lane3: panel max_parallel_downloads as a live flow; null in tests (policy value stands). */
    private val panelParallelLimit: kotlinx.coroutines.flow.Flow<Int>? = null,
    /**
     * Failure reporter for a USER-requested HLS keep mint; null in
     * tests. Preview mints never report (speculative work must not
     * move ranking); a keep the viewer asked for reports exactly
     * like Play/Download, or a never-downloadable copy keeps rank.
     */
    private val downloadReporterProvider: (suspend () -> RecipeReporter?)? = null,
) {
    @Volatile private var parallelLimit: Int =
        com.raddstream.app.data.downloads.DownloadConcurrency.resolve(policy.maxConcurrent)


    private val jobs = ConcurrentHashMap<Long, Job>()

    /** Priority of each running job, for the one-active-user-download gate. */
    private val jobPriorities = ConcurrentHashMap<Long, CachePriority>()

    /** 5059: gate claim token per task — an old drive ending late
     *  must never free a resumed drive's re-claimed slot. */
    private val gateClaimTokens = ConcurrentHashMap<Long, Long>()

    private fun claimGate(taskId: Long): Boolean {
        val token = com.raddstream.app.data.downloads.SharedDownloadGate
            .tryClaimToken("keep", taskId.toString(), parallelLimit) ?: return false
        gateClaimTokens[taskId] = token
        return true
    }

    /** Terminal release (pause/cancel/preempt): free the slot now. */
    private fun releaseGate(taskId: Long, reason: String) {
        gateClaimTokens.remove(taskId)
        jobPriorities.remove(taskId)
        com.raddstream.app.data.downloads.SharedDownloadGate
            .release("keep", taskId.toString(), reason = reason)
    }

    /** Rolling live rate per task, sampled by [tick] from committed bytes. */
    private val rateTracker = TransferRateTracker()

    /** Live bytes/second for one task, or 0 while calculating or stalled. */
    fun liveRateBytesPerSec(taskId: Long): Long = rateTracker.bytesPerSec(taskId)

    /** Latest absolute playhead byte per task, fed by Media3 progress callbacks. */
    private val playheadBytes = ConcurrentHashMap<Long, Long>()



    /**
     * Pre-resolve better (2026-11-13) — source keys whose NEXT fill is a
     * detail-open first seed, capped at [AheadFetcher.FIRST_SEED_AHEAD_BYTES]
     * instead of the full ahead window. The set is the only place the small
     * window lives: the task row carries no window column (no Room schema
     * change), and the fetcher reads the mode, not this set. A key is
     * consumed once its first fill reaches the small window; a key left
     * behind by a refused or abandoned seed is harmless — it only ever
     * makes a later re-seed of the same source take the small window first,
     * which is what a first seed is.
     */
    // Source key -> first-seed byte cap (mobile small seed); the
    // Wi-Fi window value means uncapped-by-mobile.
    private val firstSeedWindows = ConcurrentHashMap<String, Long>()

    /**
     * Pre-resolve better (2026-11-13): mark [sourceKey]'s next fill as a
     * detail-open first seed. Called by the repository inside the enqueue,
     * before the drive the enqueue starts, so the first pass already sees it.
     */
    fun setFirstSeedWindow(sourceKey: String, capBytes: Long? = null) {
        firstSeedWindows[sourceKey] =
            firstSeedWindowBytes(capBytes)
    }

    /**
     * Resume seed point (14 Dec 2026): playhead bytes primed by
     * source key before the task row exists, so a preview seeded
     * for a resume fills ahead of the resume point on its FIRST
     * pass instead of from byte 0. Consumed by the drive; a live
     * playhead report always outranks the prime.
     */
    private val primedPlayheadBytes = ConcurrentHashMap<String, Long>()

    fun primePlayheadByte(sourceKey: String, byte: Long) {
        if (byte > 0L) primedPlayheadBytes[sourceKey] = byte
    }

    /** Previous-boot retry stamps are normalised once per process (see [tick]). */
    private val staleRetryStampsChecked =
        java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * One scheduling tick: decide who runs given priorities, cap,
     * network, and budget. Returns true when anything is
     * schedulable or running, so the runner can back its cadence
     * off while idle instead of querying Room + connectivity
     * every 3 s for the whole process lifetime.
     */
    suspend fun tick(): Boolean {
        val now = clock.nowElapsedRealtime()
        // Reboot durability: a backoff stamp persisted before a reboot is
        // in the previous boot's elapsedRealtime frame and can sit days
        // ahead of this boot's clock, holding a resumable download out
        // long past its 30-minute backoff. Clear only those provably
        // stale stamps (never the deliberate PARKED park — user pause,
        // gated, exhausted — which Resume alone clears), once per
        // process: a reboot kills the process, so no new stale stamp can
        // appear while this one lives. setNextRetryAt keeps lastError,
        // so the row still says why it last failed.
        if (staleRetryStampsChecked.compareAndSet(false, true)) {
            try {
                taskDao.listByStates(
                    listOf(
                        CacheTaskState.QUEUED.name, CacheTaskState.LOADING.name,
                        CacheTaskState.PAUSED.name, CacheTaskState.FAILED.name,
                    )
                ).filter {
                    RetryPolicy.isStalePreviousBootRetryStamp(
                        it.nextRetryAtElapsedRealtime, now, PARKED_NEXT_RETRY_AT,
                    )
                }.forEach { taskDao.setNextRetryAt(it.id, 0L) }
            } catch (e: Exception) {
                staleRetryStampsChecked.set(false)
                throw e
            }
        }
        val schedulable = taskDao.listSchedulable(now)
        // Sample every running task's committed bytes: the Downloads list
        // and the player chip read the rolling rate from these samples, and
        // a stalled task keeps sampling the same count, so its rate falls
        // to 0 instead of freezing on an old speed.
        schedulable.forEach {
            if (jobs[it.id]?.isActive == true && it.stateEnum == CacheTaskState.LOADING) {
                rateTracker.sample(it.id, it.downloadedBytes, now)
            }
        }
        val tasks = schedulable.map {
            SchedulableTask(
                taskId = it.id,
                priority = it.priorityEnum,
                estimatedRemainingBytes = remainingBytes(it),
                enqueueElapsedRealtime = it.enqueueElapsedRealtime,
                isRunning = jobs[it.id]?.isActive == true && it.stateEnum == CacheTaskState.LOADING,
            )
        }
        val decision = SchedulerPolicySelector.select(tasks, networkProvider(), policy.copy(maxConcurrent = parallelLimit))

        // Pre-empt: cancel the running jobs the scheduler wants to pause (bytes stay on disk).
        decision.preemptTaskIds.forEach { id ->
            jobs[id]?.cancel()
            jobs.remove(id)
            safeTransition(id, CacheTaskState.LOADING, CacheTaskState.PAUSED)
            // Release after the PAUSED stamp: the wake tick must
            // never re-pick this row as schedulable.
            releaseGate(id, "preempt")
        }
        // Start / resume the chosen tasks.
        val priorityById = schedulable.associate { it.id to it.priorityEnum }
        decision.startTaskIds.forEach { id ->
            launchTask(id, priorityById[id] ?: CachePriority.USER_REQUESTED)
        }
        return schedulable.isNotEmpty() || jobs.values.any { it.isActive }
    }

    /** 3864: launch check+register must be atomic (see launchTask). */
    private val launchLock = Any()

    init {
        // Lane3 shared gate: a device download finishing frees a
        // title slot for queued keeps too, not only its own queue.
        com.raddstream.app.data.downloads.SharedDownloadGate.setWake("keep") {
            scope.launch { runCatching { tick() } }
        }
        if (panelParallelLimit != null) {
            scope.launch {
                panelParallelLimit.collect { value ->
                    val next = com.raddstream.app.data.downloads.DownloadConcurrency.resolve(value)
                    if (next != parallelLimit) {
                        parallelLimit = next
                        com.raddstream.app.data.downloads.SharedDownloadGate.setLimit(next)
                        com.raddstream.app.data.downloads.SharedDownloadGate.wakeAll()
                        // A raised limit starts queued keeps now, not on the next tick.
                        runCatching { tick() }
                    }
                }
            }
        }
    }

    /**
     * 3856: direct launches (keep tap, resume, playhead) used to bypass
     * the scheduler cap entirely — three season episodes ran at once.
     * One user-requested download active at a time; a blocked start
     * stays QUEUED (its FIFO position label tells the truth) and the
     * finishing job's tick starts the next in enqueue order. Preview
     * work never blocks a user download. Returns false when queued.
     */
    private fun launchTask(taskId: Long, priority: CachePriority): Boolean {
        // 3864: the old check read jobPriorities AND jobs[id]?.isActive
        // while registration wrote priority, launched, then wrote jobs
        // — two season episodes launched from parallel coroutines both
        // passed the gate before either job was visible, so keeps ran
        // in parallel despite the cap. Check + register now hold
        // launchLock. A user download also pre-empts running
        // auto-preview (the scheduler tick already did; direct launch
        // bypassed it, so preview+keep transferred together).
        synchronized(launchLock) {
            if (jobs[taskId]?.isActive == true) {
                // A preview promoted to a keep must claim a shared
                // slot like any download. Gate full: stop the preview
                // drive (bytes stay) and queue the keep honestly.
                if (priority == CachePriority.USER_REQUESTED && !claimGate(taskId)) {
                    jobs[taskId]?.cancel()
                    return false
                }
                return true
            }
            if (priority == CachePriority.USER_REQUESTED) {
                // Lane3: up to parallelLimit user downloads at once
                // (default 2); the rest stay QUEUED in FIFO order.
                val activeUser = jobPriorities.count { (id, p) ->
                    id != taskId && p == CachePriority.USER_REQUESTED &&
                        jobs[id]?.isActive == true
                }
                if (activeUser >= parallelLimit) {
                    return false
                }
                // Shared gate: keep + device titles together stay at
                // the panel limit (default 2 total, not 2 each).
                if (!claimGate(taskId)) {
                    return false
                }
                jobPriorities.entries
                    .filter { (id, p) ->
                        id != taskId && p == CachePriority.AUTO_PREVIEW &&
                            jobs[id]?.isActive == true
                    }
                    .map { it.key }
                    .forEach { previewId -> jobs[previewId]?.cancel() }
            }
            jobPriorities[taskId] = priority
            val job = scope.launch { driveToCompletionOrSuspend(taskId) }
            jobs[taskId] = job
            job.invokeOnCompletion {
                // Identity: a pause/cancel already removed this job
                // (and freed its slot); a resumed drive registered a
                // newer job whose priority/claim this old ending
                // must not touch. Complete/fail land here directly.
                val wasRegistered = jobs.remove(taskId, job)
                val wasUser = wasRegistered &&
                    jobPriorities.remove(taskId) == CachePriority.USER_REQUESTED
                // Free the shared slot by token; wakes both queues.
                // Only the registered drive owns the stored token —
                // an old ending after pause+resume must not remove
                // the new drive's token from the map.
                if (wasRegistered) gateClaimTokens.remove(taskId)?.let { token ->
                    com.raddstream.app.data.downloads.SharedDownloadGate
                        .releaseToken("keep", taskId.toString(), token, reason = "drive-end")
                }
                // Next FIFO user download starts at once, not on the
                // next periodic tick. Preview completion triggers
                // nothing (a parked preview must not restart itself
                // through a tick).
                if (wasUser) scope.launch { runCatching { tick() } }
            }
            return true
        }
    }

    /** Drive one task until it completes, suspends on storage, or is cancelled. */
    private suspend fun driveToCompletionOrSuspend(taskId: Long) {
        val entity = taskDao.getById(taskId) ?: return
        safeTransition(taskId, entity.stateEnum, CacheTaskState.LOADING)
        taskDao.setParkReason(taskId, null)
        var task = taskDao.getById(taskId) ?: return
        var reResolveBudget = MAX_RERESOLVES
        var mode = fetchModeFor(task)

        while (true) {
            if (!isActiveJob(taskId)) return
            // Re-read the row before every pass. A pass can move a hundred megabytes, and a Keep
            // tapped inside one changes both what this job is supposed to do (fill the window ahead
            // of the playhead versus fetch the whole file) and what retention origin the committed
            // file must carry. Neither may come from what was true when the job launched.
            task = taskDao.getById(taskId) ?: return
            // A preview promoted to a keep mid-pass now holds the one
            // user slot — the gate must see it as user work.
            if (task.priorityEnum == CachePriority.USER_REQUESTED) {
                jobPriorities[taskId] = CachePriority.USER_REQUESTED
                // Promoted mid-pass without a claim (preview route):
                // claim now, or queue until a shared slot frees.
                if (!claimGate(taskId)) {
                    safeTransition(taskId, CacheTaskState.LOADING, CacheTaskState.QUEUED)
                    return
                }
            }
            mode = fetchModeFor(task)
            val outcome = if (task.linkKind == KIND_HLS) {
                runHlsPass(task, mode)
            } else {
                val headByte = playheadBytes[taskId]
                    ?: primedPlayheadBytes[task.sourceKey]
                    ?: task.verifiedPrefixBytes
                aheadFetcher.run(
                    task, mode, firstSeedWindows[task.sourceKey],
                ) { headByte }
            }
            when (outcome) {
                FetchOutcome.COMPLETED -> {
                    consumeFirstSeedWindow(task.sourceKey)
                    rateTracker.forget(taskId)
                    safeTransition(taskId, CacheTaskState.LOADING, CacheTaskState.COMPLETED)
                    return
                }
                FetchOutcome.ALREADY_COMPLETE -> {
                    consumeFirstSeedWindow(task.sourceKey)
                    rateTracker.forget(taskId)
                    safeTransition(taskId, CacheTaskState.LOADING, CacheTaskState.COMPLETED)
                    return
                }
                FetchOutcome.WINDOW_FILLED -> {
                    // Pre-resolve better (2026-11-13): a first-seed fill
                    // that reached its small window has spent its cap — the
                    // next drive (the playhead advancing on Play) takes the
                    // full ahead window. A normal preview pass has no cap
                    // to consume; the remove is a no-op for it.
                    consumeFirstSeedWindow(task.sourceKey)
                    if (mode == FetchMode.FULL_DOWNLOAD) {
                        // more gaps remain; keep looping but bound by cancellation checks
                        continue
                    }
                    // The same promotion the re-read above would pick up next turn, checked here so
                    // a just-kept title is not parked at the preview window until the next tick.
                    if (taskDao.getById(taskId)?.priorityEnum == CachePriority.USER_REQUESTED) continue
                    // auto-preview caught up to the window; park until the playhead advances
                    safeTransition(taskId, CacheTaskState.LOADING, CacheTaskState.PAUSED)
                    return
                }
                FetchOutcome.STORAGE_SUSPENDED -> {
                    safeTransition(taskId, CacheTaskState.LOADING, CacheTaskState.PAUSED)
                    taskDao.setParkReason(taskId, ERR_NO_SPACE)
                    // Parked until the viewer frees room and taps Retry: without
                    // the far-future stamp the 3-second tick would re-drive this
                    // keep forever, paying a re-resolve for a disk that is still full.
                    taskDao.setNextRetryAt(taskId, PARKED_NEXT_RETRY_AT)
                    return
                }
                FetchOutcome.NO_RANGE_FALLBACK -> {
                    // server won't do ranges: do a single sequential full fetch from 0
                    sequentialFallback(task)
                    return
                }
                FetchOutcome.NEEDS_RERESOLVE -> {
                    if (reResolveBudget-- <= 0) {
                        recordRetry(taskId, task.attempt, "ephemeral_dead")
                        return
                    }
                    val re = resolver.reResolve(task.sourceKey, task.releaseId) ?: run {
                        recordRetry(taskId, task.attempt, "no_fresh_url")
                        return
                    }
                    taskDao.reResolveWithNewUrl(task.id, re.url)
                    task = taskDao.getById(taskId) ?: return
                    safeTransition(taskId, CacheTaskState.PAUSED, CacheTaskState.LOADING)
                    continue
                }
                FetchOutcome.RETRY_LATER -> {
                    recordRetry(taskId, task.attempt, "transient")
                    return
                }
                FetchOutcome.GATED -> {
                    // Salaar (2026-11-12): our redirector refused this rung
                    // (the quality gate's 402). Not transient, not an engine
                    // failure — a preview of a rung that cannot play is
                    // dropped silently, a keep parks with the reason.
                    handleGated(task)
                    return
                }
                FetchOutcome.FAILED -> {
                    // The pass already marked the task FAILED with its
                    // reason (the 1-20 completion gate): nothing to retry,
                    // nothing to re-resolve.
                    return
                }
            }
        }
    }

    /**
     * A task whose rung the server refused. An auto-preview is dropped outright
     * (row, manifest, bytes and file rows — the mirror of [cancelTask] without
     * the job cancel, since this runs inside the drive job itself), so no FAILED
     * chip ever names it; a user-requested keep parks with the reason instead,
     * so a VIP upgrade can resume it and the list can say why it waits.
     */
    private suspend fun handleGated(task: CacheTaskEntity) {
        playheadBytes.remove(task.id)
        if (task.priorityEnum == CachePriority.AUTO_PREVIEW) {
            consumeFirstSeedWindow(task.sourceKey)
            manifestDao.deleteForTask(task.id)
            runCatching { storage.deleteOnDisk(task.sourceKey) }
            fileDao.listByTask(task.id).forEach { fileDao.deleteById(it.fileId) }
            taskDao.deleteById(task.id)
        } else {
            safeTransition(task.id, task.stateEnum, CacheTaskState.PAUSED)
            taskDao.setParkReason(task.id, ERR_GATED)
            // Parked until the viewer upgrades or taps Resume: without the
            // far-future stamp the 3-second tick would re-drive this keep
            // forever, paying a re-resolve for a rung the server will refuse again.
            taskDao.setNextRetryAt(task.id, PARKED_NEXT_RETRY_AT)
        }
    }

    /**
     * What one pass is for. A user-requested row fetches the whole file; an opportunistic preview
     * fills only the window ahead of the playhead and then parks. The single owner of that choice
     * is the row's priority, read fresh — never remembered from the last read.
     *
     * Pre-resolve better (2026-11-13): a preview whose source is marked as a first seed fills
     * only the small first-seed window on its first pass; once that fill reaches the window the
     * mark is consumed and later passes take the full ahead window like any other preview.
     */
    private fun fetchModeFor(task: CacheTaskEntity): FetchMode =
        if (task.priorityEnum == CachePriority.USER_REQUESTED) FetchMode.FULL_DOWNLOAD
        else if (firstSeedWindows.containsKey(task.sourceKey)) FetchMode.AUTO_PREVIEW_FIRST_SEED
        else FetchMode.AUTO_PREVIEW_AHEAD

    /** Drop a first-seed mark once its window is filled, the file is done, or the seed is gone. */
    private fun consumeFirstSeedWindow(sourceKey: String) {
        firstSeedWindows.remove(sourceKey)
    }

    /**
     * One HLS pass. A preview fills the window ahead of the playhead and parks; a full
     * download fetches the whole playlist in one pass, from segment 0. The old code always
     * started at the playhead and always took 20 segments, so a keep that was never played
     * re-covered segments 0..20 forever and never reached segment 21.
     *
     * R3: a user-requested full download goes through Media3's DownloadManager
     * ([HlsKeepDownloader]) instead — durable, per-segment resumable, and
     * playable offline from the shared cache. Previews stay on [HlsAheadBuffer]:
     * the ahead window is a partial playlist, not a download.
     */
    private suspend fun runHlsPass(task: CacheTaskEntity, mode: FetchMode): FetchOutcome {
        // Recipe keep: phone-mint fresh on every drive/resume. Persisted
        // currentUrl is recipe:// placeholder, never fetched, never proxy.
        val recipePlan = RecipePlanCodec.decode(task.recipePlanJson)
        var manifestUrl = task.currentUrl
        var manifestHeaders: Map<String, String> = emptyMap()
        // Saver band fallback from the minted recipe's band_map
        // KEY (picked category), never its value (mint tier).
        var mintedSaverBand: String? = null
        if (recipePlan != null) {
            // Download keep mints like a download, not like Play:
            // HLS protocol only, pinned to the exact copy/recipe the
            // tap chose (mintedRecipeId), wave copies only after it.
            // Preview plans carry no pin and race as before.
            val pinnedRecipe = recipePlan.mintedRecipeId
                ?.takeIf { it.isNotBlank() }
            val pinnedCopy = recipePlan.recipes
                .firstOrNull { it.recipeId == pinnedRecipe }?.copyId
            val reporter = if (mode == FetchMode.FULL_DOWNLOAD) {
                runCatching { downloadReporterProvider?.invoke() }.getOrNull()
            } else null
            when (val attempt = RecipeRunner(reporter = reporter).mintForDownload(
                recipePlan, "hls",
                pinnedRecipeId = pinnedRecipe,
                pinnedCopyId = pinnedCopy,
            )) {
                is RecipeRunner.MintAttempt.Minted -> {
                    manifestUrl = attempt.minted.fileUrl
                    manifestHeaders = attempt.minted.headers
                    // Band-map key first; else the band this
                    // mint actually asked for. A recipe with no
                    // proven band_map (vidrock_dl) left the saver
                    // band null and the master refused forever.
                    mintedSaverBand = saverBandFromBandMap(attempt.minted.recipe)
                        ?: attempt.minted.band
                    UrlHeaderRegistry.shared.register(manifestUrl, manifestHeaders)
                    // Lane B: label truth — a step-down winner relabels
                    // the keep row to the band really saving, never
                    // the pointer band it was enqueued under.
                    if (mode == FetchMode.FULL_DOWNLOAD) {
                        val actualBand = actualMintedDownloadBand(
                            attempt.minted.recipe, task.band ?: recipePlan.band,
                        )
                        if (actualBand != null && actualBand != task.band) {
                            runCatching {
                                taskDao.update(
                                    task.copy(
                                        band = actualBand,
                                        printLabel = relabelPrintLabel(task.printLabel, actualBand),
                                    ),
                                )
                            }
                        }
                    }
                }
                is RecipeRunner.MintAttempt.AllFailed -> {
                    // Mode + class line only: a keep/preview mint
                    // failure was a silent RETRY_LATER, unclassifiable
                    // from logcat (which mode, which failure class).
                    runCatching {
                        android.util.Log.w(
                            "RaddDownload",
                            "keep mint failed mode=" + mode + " " +
                                mintFailureDiagnosticLine(
                                    attempt.failures.map { it.failure }),
                        )
                    }
                    return FetchOutcome.RETRY_LATER
                }
            }
        } else if (task.currentUrl.startsWith("recipe://")) {
            return FetchOutcome.RETRY_LATER
        }
        if (mode == FetchMode.FULL_DOWNLOAD && hlsKeepDownloader != null) {
            // Storage gate, same shape as the progressive path's suspension:
            // a keep that cannot fit must park, not start a download the
            // disk cannot hold. (Media3 bytes bypass the file-DAO ceiling
            // accounting, so free disk — not the ceiling — is the bound here.)
            if (task.totalSizeBytes > 0 && storage.osFreeBytes() < task.totalSizeBytes) {
                return FetchOutcome.STORAGE_SUSPENDED
            }
            // Quality match: enqueue ONLY the tapped band's variant
            // playlist, never the master (Media3 would fetch every
            // variant: 480+720+1080 = ~3x bytes/time, the 39KB/s Keep).
            // Separate-audio/subtitle masters keep master (renditions
            // included offline; variant-only would drop them).
            // Null task+plan band must not refuse forever:
            // variantForBand(text, null) is null by design, so
            // fall back to the minted band_map key category.
            val saverBand = resolveSaverBand(task.band, recipePlan?.band, mintedSaverBand)
            return when (val resolution = resolveVariantAndEstimate(
                manifestUrl, manifestHeaders, saverBand,
            )) {
                is HlsVariantResolution.Variant -> {
                    UrlHeaderRegistry.shared.register(resolution.url, manifestHeaders)
                    driveMedia3Hls(task, resolution.url, manifestHeaders, recipePlan != null, resolution.estimate)
                }
                is HlsVariantResolution.MasterForRenditions ->
                    driveMedia3Hls(task, manifestUrl, manifestHeaders, recipePlan != null, resolution.estimate)
                is HlsVariantResolution.MediaPlaylist ->
                    driveMedia3Hls(task, manifestUrl, manifestHeaders, recipePlan != null, resolution.estimate)
                HlsVariantResolution.Refuse -> FetchOutcome.RETRY_LATER
            }
        }
        val workDir = File(storage.openForWrite(task.sourceKey, task.totalSizeBytes.takeIf { it > 0 }).parentFile, task.sourceKey)
        val result = hlsBuffer.run(
            manifestUrl = manifestUrl,
            workDir = workDir,
            startSegmentIndex = if (mode == FetchMode.FULL_DOWNLOAD) 0 else task.playOffsetSeconds.toInt(), // segment index tracked by player
            aheadSegments = when {
                mode == FetchMode.FULL_DOWNLOAD -> Int.MAX_VALUE
                mode == FetchMode.AUTO_PREVIEW_FIRST_SEED ->
                    firstSeedHlsSegments(
                        firstSeedWindows[task.sourceKey], AHEAD_SEGMENTS)
                else -> AHEAD_SEGMENTS
            },
            headers = manifestHeaders,
            // A first seed is an intro preload (next episode / detail
            // open): cap it by cumulative segment duration too, so 20
            // long segments cannot preload past the 2-minute bound.
            // Normal ahead and full-download passes stay uncapped here.
            maxWindowDurationMs = hlsWindowMaxDurationMs(mode),
        )
        return when {
            result.gated -> FetchOutcome.GATED
            result.sourceDead -> FetchOutcome.NEEDS_RERESOLVE
            result.error != null -> FetchOutcome.RETRY_LATER
            result.isComplete -> FetchOutcome.COMPLETED
            else -> FetchOutcome.WINDOW_FILLED
        }
    }

    /**
     * Drive one user-requested HLS keep through Media3's DownloadManager.
     * Progress lands on the task row as it arrives, so the Downloads list
     * shows a real percent instead of 0-until-done; the final record stamps
     * the total the playlist actually held. Outcomes map onto the existing
     * fetch outcomes, so the retry / re-resolve / gate machinery above does
     * not learn a second vocabulary.
     */
    private suspend fun driveMedia3Hls(
        task: CacheTaskEntity,
        manifestUrl: String = task.currentUrl,
        headers: Map<String, String> = emptyMap(),
        isRecipe: Boolean = false,
        manifestEstimate: Long? = null,
    ): FetchOutcome {
        val downloader = hlsKeepDownloader ?: return FetchOutcome.RETRY_LATER
        // 3856: total/%/ETA from the first paint. Denominator freezes:
        // server-declared size, else manifest segment total / declared
        // rate, else Media3 segment percent — clamped ±5% once frozen
        // so the painted total cannot walk tick to tick.
        var frozenTotal = task.totalSizeBytes
            .takeIf { it > 0 && !KeepIdentity.isPlaylistSized(it) }
            ?: manifestEstimate?.takeIf { it > 0 }
        if (frozenTotal != null) {
            taskDao.recordProgress(
                task.id, task.downloadedBytes, task.downloadedBytes,
                frozenTotal, "", task.currentUrl,
            )
        }
        return when (val outcome = downloader.drive(task, manifestUrl, headers) { downloaded, total, percent ->
            val candidate = when {
                // APK4673 lane E tail label: Media3 segment percent at
                // 99.5+ means the last segments/renditions are landing;
                // the frozen estimate denominator pinned the row at 99%
                // for that whole tail. Stamp downloaded==total so the
                // row reads Finishing (actual bytes) until COMPLETED
                // stamps the exact final size. If percent falls back
                // (another rendition starts) the estimate returns.
                percent >= 99.5f && downloaded > 0 -> downloaded
                total > downloaded && !KeepIdentity.isPlaylistSized(total) -> total
                percent > 0.5f && percent < 99.5f && downloaded > 0 ->
                    (downloaded * 100.0 / percent).toLong()
                else -> frozenTotal
            }
            val clamped = if (percent >= 99.5f && downloaded > 0) {
                downloaded
            } else {
                clampFrozenEstimate(frozenTotal, candidate, downloaded)
            }
            if (clamped != null && (frozenTotal == null || downloaded > frozenTotal!!)) {
                frozenTotal = clamped
            }
            taskDao.recordProgress(
                task.id, downloaded, downloaded, clamped ?: 0L, "", task.currentUrl,
            )
        }) {
            is HlsKeepDriveOutcome.Completed -> {
                taskDao.recordProgress(
                    task.id,
                    outcome.bytesDownloaded,
                    outcome.bytesDownloaded,
                    // 3 Dec 2026 (inventory 1-20): a playlist-sized stored
                    // total is the manifest's size, not the title's — the
                    // drive stamps the real total (the bytes that actually
                    // landed) instead of keeping "1 KB" on a 1.2 GB keep.
                    // 3902: completion stamps ACTUAL stored bytes —
                    // the exact final size, never a frozen estimate or
                    // a server size the stored bytes disagree with.
                    outcome.bytesDownloaded,
                    "",
                    task.currentUrl,
                )
                FetchOutcome.COMPLETED
            }
            is HlsKeepDriveOutcome.Failed -> FetchOutcome.RETRY_LATER
            HlsKeepDriveOutcome.SourceDead ->
                // Recipe: next drive re-mints on phone; never server re-resolve.
                if (isRecipe) FetchOutcome.RETRY_LATER else FetchOutcome.NEEDS_RERESOLVE
            HlsKeepDriveOutcome.Gated -> FetchOutcome.GATED
            HlsKeepDriveOutcome.CompletionGateFailed -> {
                // 1-20: the keep is proven unplayable — fail it outright.
                // A retry would only re-download the same husk.
                failKeep(task.id, ERR_COMPLETION_GATE)
                FetchOutcome.FAILED
            }
        }
    }

    /**
     * Variant for the tapped quality category plus manifest estimate.
     * Master with no category variant = Refuse, never keep master.
     */
    private suspend fun resolveVariantAndEstimate(
        manifestUrl: String, headers: Map<String, String>, band: String?,
    ): HlsVariantResolution = withContext(Dispatchers.IO) {
        runCatching {
            val text = fetchPlaylistText(manifestUrl, headers)
                ?: run {
                    android.util.Log.w("RaddDownload", "keep variant refuse: playlist fetch failed band=" + band)
                    return@runCatching HlsVariantResolution.Refuse
                }
            if (!HlsFilePlaylist.isMaster(text)) {
                return@runCatching HlsVariantResolution.MediaPlaylist(manifestTotalBytes(text))
            }
            // All variants above the pick (streamhg 1080-only master,
            // 480/720 pick) must not refuse forever as "transient":
            // save the lowest variant; actualMintedDownloadBand /
            // row relabel already names the real band, never the pick.
            val variant = HlsFilePlaylist.saverVariantForBand(text, band)?.also {
                if (HlsFilePlaylist.variantForBand(text, band) == null) {
                    android.util.Log.w(
                        "RaddDownload",
                        "keep variant step-up band=" + band + " lowest=" + it.bandHeight + "p",
                    )
                }
            } ?: return@runCatching HlsVariantResolution.Refuse
            if (variant.audioGroup != null || variant.subtitlesGroup != null) {
                val variantText = fetchPlaylistText(
                    java.net.URI(manifestUrl).resolve(variant.uri).toString(), headers,
                )
                return@runCatching HlsVariantResolution.MasterForRenditions(
                    variantText?.let {
                        manifestTotalBytes(it, variant.bandwidth, variant.averageBandwidth)
                    },
                )
            }
            val variantUrl = java.net.URI(manifestUrl).resolve(variant.uri).toString()
            val variantText = fetchPlaylistText(variantUrl, headers)
            val estimate = variantText?.let {
                manifestTotalBytes(it, variant.bandwidth, variant.averageBandwidth)
            }
            HlsVariantResolution.Variant(variantUrl, estimate)
        }.getOrDefault(HlsVariantResolution.Refuse)
    }

    private fun fetchPlaylistText(url: String, headers: Map<String, String>): String? =
        // Header lane (24 Dec 2026): was HttpURLConnection — no Brand
        // UA default, no session cookies, cross-protocol redirects
        // refused, raw unsanitised headers. The player's own OkHttp
        // identity client presents the same request the player will.
        runCatching {
            // Header audit (31 Dec vidrock_dl): the seed/mint
            // identity registered for this URL must ride the
            // playlist fetch too — explicit headers win, the
            // registry fills what a plan-less keep never carried.
            // Before, this fetch sent Brand UA alone while the
            // player/probe sent the full mint identity.
            val merged = com.raddstream.app.http.HttpHeaders.merge(
                com.raddstream.app.http.UrlHeaderRegistry.shared.resolve(url),
                headers,
            )
            val corrected = if (merged.isEmpty()) {
                emptyMap()
            } else {
                com.raddstream.app.http.HttpHeaders.correctedMediaHeaders(merged, url)
            }
            fun headersFor(targetUrl: String): Map<String, String> =
                if (corrected.isEmpty()) {
                    emptyMap()
                } else {
                    com.raddstream.app.http.HttpHeaders.forTarget(
                        corrected,
                        url,
                        targetUrl,
                        registeredExact = com.raddstream.app.http.UrlHeaderRegistry.shared.isExactRegistered(targetUrl),
                    )
                }

            fun executeFetch(targetUrl: String, targetHeaders: Map<String, String>): String? {
                val request = okhttp3.Request.Builder().url(targetUrl)
                    .applyPerItemHeaders(targetHeaders, targetUrl)
                    .build()
                val startedMs = System.currentTimeMillis()
                return com.raddstream.app.http.MediaHttpDataSource.directClient()
                    .newCall(request).execute().use { response ->
                        com.raddstream.app.http.CookieSessionStore.shared.harvestFrom(targetUrl, response)
                        com.raddstream.app.diagnostics.DiagnosticsBus.recordRawHttp(
                            door = "cache-coordinator", method = "GET",
                            status = response.code,
                            durationMs = System.currentTimeMillis() - startedMs,
                            requestHeaderNames = targetHeaders.keys,
                            responseHeaderNames = response.headers.names(),
                        )
                        if (response.code !in 200..299) {
                            // Status + host + header NAMES only: a
                            // swallowed 409 (recipe_mint_required)
                            // read as "internet stopped" for a day.
                            android.util.Log.w(
                                "RaddDownload",
                                "keep playlist fetch http=" + response.code +
                                    " host=" + (runCatching {
                                        java.net.URI(targetUrl).host
                                    }.getOrNull() ?: "?") +
                                    " headers=" + targetHeaders.keys.sorted(),
                            )
                            return@use null
                        }
                        com.raddstream.app.http.LegHostRegistry.shared.noteLivePlaylist(
                            response.request.url.toString(),
                        )
                        response.body?.string()
                    }
            }

            val knownSwap = com.raddstream.app.http.LegHostRegistry.shared.knownSwapFor(url)
            if (knownSwap != null) {
                try {
                    return@runCatching executeFetch(knownSwap, headersFor(knownSwap))
                } catch (e: java.io.IOException) {
                    if (!com.raddstream.app.http.LegHostFallback.isDnsOrConnectFailure(e)) throw e
                    return@runCatching executeFetch(url, headersFor(url)).also {
                        com.raddstream.app.http.LegHostRegistry.shared.forgetSwap(url)
                    }
                }
            }

            try {
                executeFetch(url, headersFor(url))
            } catch (e: java.io.IOException) {
                val fallback = if (com.raddstream.app.http.LegHostFallback.isDnsOrConnectFailure(e)) {
                    com.raddstream.app.http.LegHostRegistry.shared.fallbackFor(url)
                } else {
                    null
                } ?: throw e
                executeFetch(fallback, headersFor(fallback)).also {
                    com.raddstream.app.http.LegHostRegistry.shared.noteSwap(url, fallback)
                }
            }
        }.getOrNull()

    /** Progressive fallback when the host ignores Range: fetch the whole file sequentially. */
    private suspend fun sequentialFallback(task: CacheTaskEntity) {
        // Reuse the range fetcher with an open-ended, offset-0 request. The committed prefix is
        // then simply the file length; we adopt nothing already held mid-file (there is nothing,
        // since the server does not support ranges).
        val file = storage.openForWrite(task.sourceKey, task.totalSizeBytes.takeIf { it > 0 })
        val raf = java.io.RandomAccessFile(file, "rw")
        val result = try {
            rangeFetcher.fetch(task.currentUrl, raf, 0, null, task.totalSizeBytes.takeIf { it > 0 })
        } finally {
            runCatching { raf.close() }
        }
        when (result) {
            is RangeFetchResult.Success -> {
                val ledger = IntervalLedger().apply { add(0, result.bytesWritten) }
                val now = clock.nowElapsedRealtime()
                manifestDao.commit(ByteRangeManifestEntity.fromLedger(task.id, ledger, now))
                taskDao.recordProgress(task.id, result.bytesWritten, result.bytesWritten, result.totalSize ?: 0, "", task.currentUrl)
                fileDao.upsert(
                    CacheFileEntity(
                        fileId = task.sourceKey, sourceKey = task.sourceKey, taskId = task.id,
                        path = file.absolutePath, sizeBytes = result.bytesWritten, origin = liveOrigin(task),
                        state = CacheTaskState.COMPLETED.name, isTemporary = false, isComplete = true,
                        createdElapsedRealtime = now, lastAccessElapsedRealtime = now,
                    )
                )
                safeTransition(task.id, CacheTaskState.LOADING, CacheTaskState.COMPLETED)
            }
            is RangeFetchResult.GateRefused -> handleGated(task)
            else -> recordRetry(task.id, task.attempt, "sequential_failed")
        }
    }

    /**
     * The retention origin a committed file is stamped with, read at the moment the file is
     * committed rather than from the [CacheTaskEntity] this pass was handed. A sequential fetch is
     * one open-ended request that can run for the whole file, and a Keep tapped partway through it
     * promotes the row; a commit that replays the stale origin would quietly un-pin the copy the
     * viewer just asked to keep, and [TtlPolicy] would age out bytes the list still calls kept.
     */
    private suspend fun liveOrigin(task: CacheTaskEntity): String =
        taskDao.getById(task.id)?.origin ?: task.origin

    // ── Player-facing boundary ─────────────────────────────────────────────────

    /**
     * Media3 progress callback. Stores the current absolute playhead byte and runs ONE bounded
     * auto-preview pass for this resource (no-op if a pass is already running or the file is
     * complete). [playheadByte] is the byte offset the player is at, derived by the wiring layer
     * from [CoverageMapping].
     *
     * The byte is recorded BEFORE the permission check: where the viewer has watched to is a fact
     * the next scheduler tick needs even when this tick may not move bytes. A roaming phone that
     * later joins Wi-Fi must resume from the playhead the viewer actually reached, not from the one
     * it last downloaded to.
     */
    suspend fun onPlayheadAdvanced(sourceKey: String, playheadByte: Long) {
        val task = taskDao.getBySourceKey(sourceKey) ?: return
        playheadBytes[task.id] = playheadByte
        if (task.stateEnum == CacheTaskState.COMPLETED) return
        if (task.stateEnum == CacheTaskState.LOADING) return // a pass is already running
        startIfAllowed(task)
    }

    /**
     * Whether the player may ask for opportunistic ahead-of-playback bytes at all right now.
     *
     * This is the seed-time question, and it is the same rule [onPlayheadAdvanced] applies at
     * start time rather than a paraphrase of it: [SchedulerPolicySelector] owns both halves. It is
     * exposed because the answer decides whether a task row is worth creating — a QUEUED preview
     * that the scheduler will never start is not an invisible no-op, it is a row the Downloads
     * screen would show for a file that was never going to move.
     */
    fun mayPreview(requestedBytes: Long): Boolean = SchedulerPolicySelector.mayStartAutoPreview(
        networkProvider(),
        policy,
        requestedBytes.coerceAtLeast(0L),
    )

    /**
     * The zero-waste handoff. Promotes the auto-preview task to user-requested so it continues
     * to 100% from its existing bytes, and returns a [LocalPlaybackHandle] the player can open
     * immediately (the file already on disk is playable up to its verified prefix).
     */
    suspend fun keepNow(sourceKey: String): LocalPlaybackHandle? {
        val task = taskDao.getBySourceKey(sourceKey) ?: return null
        taskDao.promoteToUserKeep(task.id)
        // Pre-resolve better (2026-11-13): a promoted row fetches the whole
        // file from here on, so a first-seed mark on it is meaningless —
        // drop it rather than letting a later re-read mistake it for a cap.
        consumeFirstSeedWindow(sourceKey)
        // Both rows, not just the task. TtlPolicy rule 1 and EvictionCandidate.isProtected read the
        // FILE's origin, so a promoted task whose file row still says AUTO_PREVIEW is a keep the
        // Downloads screen calls permanent while the sweeper is timing its delete and the low-storage
        // pass has it in the eviction list. The tap has to move the bytes' status too or it pins
        // nothing but a label.
        fileDao.promoteOriginForTask(task.id)
        val prefix = manifestDao.contiguousPrefix(task.id)
        val handle = LocalPlaybackHandle(
            sourceKey = sourceKey,
            taskId = task.id,
            file = storage.openForWrite(sourceKey, task.totalSizeBytes.takeIf { it > 0 }),
            verifiedPrefixProvider = { manifestDao.contiguousPrefix(task.id) },
            initialVerifiedPrefixBytes = prefix,
        )
        // ensure it keeps driving to full now that the user committed to it
        if (!launchTask(task.id, CachePriority.USER_REQUESTED)) {
            safeTransition(task.id, task.stateEnum, CacheTaskState.QUEUED)
        }
        return handle
    }

    /**
     * Smart downloader (8 Dec 2026): pin a task's bytes for a download
     * without driving the cache task to full. Same promotion as [keepNow]
     * (task + file origin -> USER_KEEP, so TtlPolicy rule 1 and
     * EvictionCandidate.isProtected refuse the bytes) but deliberately
     * does NOT call launchTask — the cache engine must not also download
     * the whole file into the private cache; that would waste the data
     * this feature exists to save. The pin survives until the download
     * succeeds (when the caller deletes the task) or the viewer cancels
     * the keep, so a failed download's retry still reuses the bytes.
     */
    suspend fun pinForDownload(sourceKey: String) {
        val task = taskDao.getBySourceKey(sourceKey) ?: return
        taskDao.promoteToUserKeep(task.id)
        fileDao.promoteOriginForTask(task.id)
    }

    /**
     * Smart downloader: drop the private cache copy once its bytes live in
     * the public download (success path only — the caller checks the
     * download actually reused bytes). No-op when the task is already gone.
     */
    suspend fun cancelTaskForSourceKey(sourceKey: String) {
        val task = taskDao.getBySourceKey(sourceKey) ?: return
        cancelTask(task.id)
    }

    /**
     * The Downloads-screen enqueue entry point: start (or resume) driving an EXISTING task without
     * changing its retention origin. A keep tapped from the detail screen is already enqueued by
     * [com.raddstream.app.repository.CacheRepository] with user priority and an auto-preview
     * origin, so it downloads eagerly yet still ages out through [TtlPolicy] — this method only
     * makes the engine move it. No-op when a pass is already running, and no-op for an
     * opportunistic preview the scheduler would not start on this network anyway.
     *
     * An explicit start clears any park: a gated, full-disk, exhausted or user-paused keep the
     * viewer resumes must not carry its far-future stamp into the new drive, or the next
     * scheduler pre-emption would strand it parked forever.
     */
    suspend fun startTask(sourceKey: String) {
        val task = taskDao.getBySourceKey(sourceKey) ?: return
        if (task.stateEnum == CacheTaskState.COMPLETED) return
        taskDao.clearRetryGate(task.id)
        startIfAllowed(task)
    }

    /**
     * Pause a keep the viewer stopped: halt its job, keep its bytes and ledger, and park it with
     * the far-future stamp so the 3-second tick does not restart it behind the viewer's back.
     * Only an explicit Resume ([startTask]) moves it again. A pause is not a cancel — nothing is
     * deleted, and the bytes resume from where they stopped.
     */
    suspend fun pauseTask(taskId: Long) {
        jobs[taskId]?.cancel()
        jobs.remove(taskId)
        val task = taskDao.getById(taskId) ?: run {
            releaseGate(taskId, "pause")
            return
        }
        // Only an in-flight or waiting keep can be paused: a FAILED keep
        // keeps its failure (and its Retry), a finished one stays finished.
        if (task.stateEnum != CacheTaskState.QUEUED &&
            task.stateEnum != CacheTaskState.LOADING &&
            task.stateEnum != CacheTaskState.PAUSED
        ) {
            releaseGate(taskId, "pause")
            return
        }
        safeTransition(taskId, task.stateEnum, CacheTaskState.PAUSED)
        taskDao.setParkReason(taskId, ERR_USER_PAUSED)
        taskDao.setNextRetryAt(taskId, PARKED_NEXT_RETRY_AT)
        // Slot frees now (not at job wind-down), after the park
        // stamp so the wake tick cannot restart this row.
        releaseGate(taskId, "pause")
    }

    /**
     * Start one already-loaded row if the policy allows it, which is the whole reason this exists as
     * one function instead of two callers: [com.raddstream.app.repository.CacheRepository] starts a
     * row from BOTH the tap path and the watch path, and the tick starts rows by itself, so
     * opportunistic bytes would move on a mobile or roaming network through whichever entry point
     * forgot to ask. A user-requested row is never gated — the viewer asked for it, and [tick]
     * starts those on any network too.
     */
    private suspend fun startIfAllowed(task: CacheTaskEntity) {
        if (task.priorityEnum == CachePriority.AUTO_PREVIEW &&
            !SchedulerPolicySelector.mayStartAutoPreview(networkProvider(), policy, remainingBytes(task))
        ) {
            return
        }
        if (!launchTask(task.id, task.priorityEnum)) {
            safeTransition(task.id, task.stateEnum, CacheTaskState.QUEUED)
        }
    }

    /**
     * Pre-resolve better (2026-11-13) — cancel a preview seed the viewer
     * abandoned: stop its job, drop its held bytes and ledger, and remove
     * the row, exactly like [cancelTask] — but ONLY when the row is still
     * an opportunistic auto-preview. The distinction is the row's priority,
     * read fresh: a row the viewer promoted to a keep
     * ([CachePriority.USER_REQUESTED], whether tapped on the detail screen
     * or in the player) is never touched, and neither is a row that is
     * already gone. A preview that never started downloading has no bytes
     * to drop; removing its row is still the right answer, so no QUEUED
     * seed lingers for a title the viewer left.
     */
    suspend fun cancelPreview(sourceKey: String) {
        val task = taskDao.getBySourceKey(sourceKey) ?: return
        if (task.priorityEnum != CachePriority.AUTO_PREVIEW) return
        consumeFirstSeedWindow(sourceKey)
        cancelTask(task.id)
    }

    /**
     * Cancel a keep the user aborted: stop its job, drop its held bytes and ledger, and remove the
     * row so it disappears from the list. Safe to call on a completed or already-gone task.
     * A Media3 HLS keep's download goes with it — otherwise its segments would sit in the
     * shared cache forever with no task row owning them.
     */
    suspend fun cancelTask(taskId: Long) {
        // Batch E join-before-delete: cancel and JOIN the drive
        // before any file or row goes. Deleting first let the
        // winding-down drive recreate its partial file or
        // re-save progress over the deleted row. A drive that
        // registered after the cancel began is cancelled and
        // joined too. The current coroutine never joins itself.
        val self = currentCoroutineContext()[Job]
        // P2 bounded join: a drive stuck past budget must not
        // hang cancel forever; delete proceeds after the budget.
        val cancelDeadline = System.currentTimeMillis() + 5_000L
        while (true) {
            val drive = jobs[taskId] ?: break
            if (drive == self || !drive.isActive) {
                jobs.remove(taskId, drive)
                break
            }
            val remaining = cancelDeadline - System.currentTimeMillis()
            if (remaining <= 0L) break
            drive.cancel()
            withTimeoutOrNull(remaining) { drive.join() } ?: break
            jobs.remove(taskId, drive)
        }
        playheadBytes.remove(taskId)
        rateTracker.forget(taskId)
        val task = taskDao.getById(taskId)
        if (task != null) {
            hlsKeepDownloader?.remove(task.sourceKey)
            manifestDao.deleteForTask(taskId)
            runCatching { storage.deleteOnDisk(task.sourceKey) }
            fileDao.listByTask(taskId).forEach { fileDao.deleteById(it.fileId) }
            taskDao.deleteById(taskId)
        }
        // Release after the row is gone: the wake tick must never
        // re-pick the cancelled title.
        releaseGate(taskId, "cancel")
    }

    // ── internals ──────────────────────────────────────────────────────────────

    private suspend fun safeTransition(id: Long, from: CacheTaskState, to: CacheTaskState) {
        if (from == to) return
        val current = taskDao.getById(id)?.stateEnum ?: return
        if (!CacheTaskStateMachine.canTransition(current, to)) return
        taskDao.transition(id, current.name, to.name)
    }

    private suspend fun recordRetry(id: Long, attempt: Int, reason: String) {
        val next = RetryPolicy.nextAttempt(attempt)
        if (RetryPolicy.isExhausted(next)) {
            val cur = taskDao.getById(id)?.stateEnum ?: return
            if (CacheTaskStateMachine.canTransition(cur, CacheTaskState.FAILED)) {
                taskDao.transition(id, cur.name, CacheTaskState.FAILED.name)
            }
            // Exhausted: parked until the viewer taps Retry. The old 0 stamp
            // left the row schedulable, so the 3-second tick re-drove a dead
            // source forever — about 20 wasted resolves a minute per keep.
            taskDao.recordRetryState(id, CacheTaskState.FAILED.name, next, PARKED_NEXT_RETRY_AT, reason)
        } else {
            val delay = RetryPolicy.nextRetryDelayMs(next, id)
            val cur = taskDao.getById(id)?.stateEnum ?: return
            val parked = CacheTaskStateMachine.canTransition(cur, CacheTaskState.PAUSED)
            val target = if (parked) CacheTaskState.PAUSED else CacheTaskState.FAILED
            taskDao.recordRetryState(id, target.name, next, clock.nowElapsedRealtime() + delay, reason)
        }
    }

    /**
     * Fail a task outright, with no retry: the keep is proven bad (the 1-20
     * completion gate found no playable bytes), so re-driving it would only
     * re-download the same husk. Mirrors the exhausted branch of
     * [recordRetry]: LOADING → FAILED with the reason stamped and the
     * far-future retry gate, so the 3-second tick leaves it alone until the
     * viewer taps Retry.
     */
    private suspend fun failKeep(taskId: Long, reason: String) {
        val cur = taskDao.getById(taskId)?.stateEnum ?: return
        if (CacheTaskStateMachine.canTransition(cur, CacheTaskState.FAILED)) {
            taskDao.transition(taskId, cur.name, CacheTaskState.FAILED.name)
        }
        val attempt = taskDao.getById(taskId)?.attempt ?: 0
        taskDao.recordRetryState(taskId, CacheTaskState.FAILED.name, attempt, PARKED_NEXT_RETRY_AT, reason)
    }

    private fun isActiveJob(id: Long): Boolean = jobs[id]?.isActive == true

    private suspend fun remainingBytes(task: CacheTaskEntity): Long {
        val committed = manifestDao.committedBytes(task.id)
        return if (task.totalSizeBytes > 0) (task.totalSizeBytes - committed).coerceAtLeast(0)
        else DEFAULT_UNKNOWN_REMAINING
    }

    companion object {
        const val KIND_HLS = "hls_manifest"
        const val AHEAD_SEGMENTS = 20
        const val MAX_RERESOLVES = 2
        const val DEFAULT_UNKNOWN_REMAINING = 64L * 1024 * 1024

        /** Stable park-reason token for a keep the device had no room for. Never UI text. */
        const val ERR_NO_SPACE = "no_space"

        /** Stable park-reason token for a rung the server refused (quality gate 402). Never UI text. */
        const val ERR_GATED = "gated"

        /** Stable failure token for a keep the completion gate proved unplayable (1-20). Never UI text. */
        const val ERR_COMPLETION_GATE = "hls_completion_gate"

        /** Stable park-reason token for a keep the viewer paused. Never UI text. */
        const val ERR_USER_PAUSED = "user_paused"

        /**
         * The `nextRetryAtElapsedRealtime` stamp for a keep parked until a human (or a status
         * change) re-drives it — gated rung, exhausted retries, full disk, user pause. It is
         * far beyond any real uptime, so `listSchedulable` holds the row out; an explicit
         * Resume clears it. Halved from Long.MAX_VALUE so no future `now + delay` arithmetic
         * on it can overflow.
         */
        const val PARKED_NEXT_RETRY_AT = Long.MAX_VALUE / 2
    }
}

/** A resolved "bytes already owned" playback handoff for the player. */
data class LocalPlaybackHandle(
    val sourceKey: String,
    val taskId: Long,
    val file: File,
    val verifiedPrefixProvider: suspend () -> Long,
    val initialVerifiedPrefixBytes: Long,
)
