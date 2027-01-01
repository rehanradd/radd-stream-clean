package com.raddstream.app.data.cache

import android.net.Uri
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.player.BingePreloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

/** Supplies the current playback position as an absolute byte offset. The player owns this. */
fun interface PlayheadProvider {
    fun currentByte(): Long
}

/**
 * The one seam [CacheCoordinator] uses to move bytes. [AheadFetcher] is the production
 * implementation; tests inject a fake that returns chosen [FetchOutcome]s so the coordinator's
 * state machine, ledger handoff and re-resolve path can be driven without OkHttp or a disk.
 */
fun interface AheadExecutor {
    suspend fun run(task: CacheTaskEntity, mode: FetchMode, playhead: PlayheadProvider): FetchOutcome

    /** First-seed window cap (mobile small seed); default ignores it. */
    suspend fun run(
        task: CacheTaskEntity,
        mode: FetchMode,
        seedWindowBytes: Long?,
        playhead: PlayheadProvider,
    ): FetchOutcome = run(task, mode, playhead)
}

/** A capped first seed never exceeds the Wi-Fi first-seed window. */
internal fun firstSeedWindowBytes(capBytes: Long?): Long =
    minOf(capBytes ?: AheadFetcher.FIRST_SEED_AHEAD_BYTES,
        AheadFetcher.FIRST_SEED_AHEAD_BYTES).coerceAtLeast(64L * 1024)

/** HLS first-seed segment cap from the same byte cap: mobile small
 *  seed takes 2-4 segments, Wi-Fi keeps the full ahead count. */
internal fun firstSeedHlsSegments(capBytes: Long?, aheadSegments: Int): Int =
    when {
        capBytes == null -> aheadSegments
        capBytes <= 512L * 1024 -> minOf(2, aheadSegments)
        capBytes <= 1024L * 1024 -> minOf(4, aheadSegments)
        else -> aheadSegments
    }

/**
 * The intro duration bound for one HLS pass, or null when the pass is not
 * duration-capped. Only a first seed (the next-episode intro preload and
 * the detail-open seed share this mode) is capped, at the approved
 * up-to-2-minutes [BingePreloader.INTRO_MAX_MS]; a normal ahead window
 * while watching and a full download keep their existing bounds.
 */
internal fun hlsWindowMaxDurationMs(mode: FetchMode): Long? =
    if (mode == FetchMode.AUTO_PREVIEW_FIRST_SEED) BingePreloader.INTRO_MAX_MS else null

/**
 * How many HLS segments from [startIndex] a duration-capped window may
 * fetch: at most [maxSegments] segments (the existing count cap) AND a
 * cumulative EXTINF duration of at most [maxDurationMs] — segment count
 * alone is not a duration bound (20 segments of 10 s is 200 s, past the
 * 2-minute intro cap). Short segments never raise the count cap; this
 * only ever shrinks the window.
 *
 * The first segment is always allowed: it is atomic (a partial segment
 * cannot be seeded) and is what makes the next episode open instantly,
 * so one segment longer than the cap is fetched alone rather than
 * seeding nothing. An unknown duration (missing/unparsable EXTINF, read
 * as 0) likewise ends the window after that segment instead of letting
 * unmeasured segments accumulate past the cap.
 */
internal fun durationCappedHlsSegmentCount(
    segmentDurationsSeconds: List<Double>,
    startIndex: Int,
    maxSegments: Int,
    maxDurationMs: Long,
): Int {
    if (maxSegments <= 0 || maxDurationMs <= 0L) return 0
    if (startIndex !in segmentDurationsSeconds.indices) return 0
    val limit = minOf(
        segmentDurationsSeconds.size - startIndex,
        maxSegments,
    )
    var count = 0
    var totalMs = 0.0
    while (count < limit) {
        val durationSeconds = segmentDurationsSeconds[startIndex + count]
        if (count > 0) {
            // Unknown duration cannot be proven inside the cap: stop.
            if (!(durationSeconds > 0.0)) break
            // Sub-millisecond tolerance for EXTINF decimal summation.
            if (totalMs + durationSeconds * 1000.0 > maxDurationMs + 0.5) break
        }
        count++
        if (durationSeconds > 0.0) totalMs += durationSeconds * 1000.0
        // An unknown first duration leaves the total unmeasured, so the
        // window is that one atomic segment and nothing after it.
        if (!(durationSeconds > 0.0)) break
    }
    return count
}

enum class FetchMode {
    AUTO_PREVIEW_AHEAD,
    FULL_DOWNLOAD,
    /**
     * Pre-resolve better (2026-11-13): a detail-open first seed. Same
     * shape as [AUTO_PREVIEW_AHEAD] — fill the window ahead of the playhead
     * and park — but the window is [AheadFetcher.FIRST_SEED_AHEAD_BYTES],
     * not the full ahead window. The player extends it to the full window
     * on Play by re-driving in [AUTO_PREVIEW_AHEAD] once the playhead moves.
     */
    AUTO_PREVIEW_FIRST_SEED,
}

/** Terminal-ish outcome of one [AheadFetcher.run] pass. The coordinator drives the next step. */
enum class FetchOutcome {
    WINDOW_FILLED,     // filled the requested ahead window (auto-preview) — caller may re-invoke
    COMPLETED,         // full file verified on disk
    STORAGE_SUSPENDED, // refused by [StorageGate]; task parked until space frees
    NEEDS_RERESOLVE,   // ephemeral source died — bytes are persisted, re-resolve then resume
    NO_RANGE_FALLBACK, // server ignored Range — caller should switch to sequential full download
    RETRY_LATER,       // transient IO/HTTP error — retry with backoff
    ALREADY_COMPLETE,  // nothing to do
    GATED,             // our redirector refused this rung (402) — not this copy, not retryable
    FAILED,            // terminal failure the pass already recorded — do not retry, do not re-resolve
}

/**
 * The ahead-of-playback progressive fetcher. While Media3 plays, this downloads forward from the
 * playhead into the private cache file, recording every completed range in the [IntervalLedger]
 * and persisting it. It is written as a *bounded single pass* so it cooperates with the
 * scheduler (concurrency cap, priority pre-emption, pausing) and never spins unattended.
 *
 * Guarantees encoded here:
 *  - fetch only the gaps the ledger reports → a resumed or handed-off download never re-fetches
 *    a byte it already holds (the zero-waste contract).
 *  - an ephemeral source dying (403/410/404) keeps every committed byte and asks to re-resolve.
 *  - no range support degrades to a distinct outcome rather than corrupting the file by seeking.
 *  - throughput is chunked so playback buffering is not starved; work is capped per pass.
 */
class AheadFetcher(
    private val fetcher: RangeByteFetcher,
    private val taskDao: CacheTaskDao,
    private val manifestDao: ByteRangeManifestDao,
    private val fileDao: CacheFileDao,
    private val storage: StorageGate,
    private val clock: UptimeClock,
    private val aheadBytes: Long = DEFAULT_AHEAD_BYTES,
    private val maxBytesPerPass: Long = DEFAULT_MAX_BYTES_PER_PASS,
    private val chunkBytes: Int = DEFAULT_CHUNK_BYTES,
) : AheadExecutor {

    override suspend fun run(
        task: CacheTaskEntity,
        mode: FetchMode,
        playhead: PlayheadProvider,
    ): FetchOutcome = run(task, mode, null, playhead)

    override suspend fun run(
        task: CacheTaskEntity,
        mode: FetchMode,
        seedWindowBytes: Long?,
        playhead: PlayheadProvider,
    ): FetchOutcome {
        val ledger = IntervalLedger(manifestDao.getForTask(task.id).map { it.toInterval() })
        var totalSize = task.totalSizeBytes
        var downloaded = ledger.coveredBytes()
        var currentUrl = task.currentUrl
        // Robo re-test (2026-11-14): every 1 MiB chunk re-pressed our
        // redirector, so one 40 MiB preview pass spent ~40 of the 30/min
        // play budget and the real Play press 429'd. Follow the redirect
        // once per pass and fetch the rest of the window from the address
        // the 302 named — the same shape Media3 uses for playback and
        // HlsAheadBuffer uses for segments. The learned address lives only
        // in this pass: it is never persisted, so the row keeps our
        // redirector address (re-resolve and identity keep working), and a
        // rotted target still falls back to NEEDS_RERESOLVE below.
        var fetchUrl = currentUrl
        // G1 (9 Dec 2026): the task's per-URL headers, registered against
        // its redirector URL when the task was seeded — resolved once per
        // pass and carried on every chunk, including the chunks fetched
        // from the learned (redirected) address, whose URL the registry
        // could never have named. Empty when the server sent none: the
        // pass fetches exactly as before.
        val headers = UrlHeaderRegistry.shared.resolve(currentUrl)

        // Where do we stop this pass?
        //
        // Pre-resolve better (2026-11-13): the window is per mode, not per
        // fetcher. A detail-open first seed fills only the small window —
        // 8 MiB is the container header plus roughly the first half-minute
        // of a 480p–720p stream, far more than the first frame needs, and
        // 8 chunks instead of 40 is a fifth of the stream GETs that tripped
        // the server's 429 bucket — while a normal preview still takes the
        // full 40 MiB ahead window and a keep takes the whole file.
        val windowBytes: Long = when (mode) {
            FetchMode.FULL_DOWNLOAD -> aheadBytes
            FetchMode.AUTO_PREVIEW_AHEAD -> aheadBytes
            FetchMode.AUTO_PREVIEW_FIRST_SEED ->
                firstSeedWindowBytes(seedWindowBytes)
        }
        val headByte = playhead.currentByte().coerceAtLeast(0L)
        val windowEnd: Long = when (mode) {
            FetchMode.FULL_DOWNLOAD -> if (totalSize > 0) totalSize else Long.MAX_VALUE
            FetchMode.AUTO_PREVIEW_AHEAD, FetchMode.AUTO_PREVIEW_FIRST_SEED -> {
                val target = headByte + windowBytes
                if (totalSize > 0) minOf(target, totalSize) else target
            }
        }

        // Resume seed point (14 Dec 2026): a preview fills ahead of
        // the playhead/resume byte, not every gap from byte 0 — the
        // old [0, windowEnd) plan spent the whole pass backfilling
        // the part already watched, so the resume window itself was
        // never seeded. The container header still comes first when
        // missing (the player needs it to open at any position).
        // A full download keeps the whole-file plan from 0.
        val planRanges = when {
            windowEnd == Long.MAX_VALUE && mode == FetchMode.FULL_DOWNLOAD -> {
                // unknown size: extend the contiguous prefix forward by this mode's window.
                val start = ledger.verifiedPrefix()
                listOf(ByteInterval(start, start + windowBytes))
            }
            windowEnd == Long.MAX_VALUE -> {
                // Unknown total, preview: the window ahead of the head.
                ledger.missingWithin(headByte, headByte + windowBytes)
            }
            mode == FetchMode.FULL_DOWNLOAD -> ledger.missingWithin(0, windowEnd)
            headByte <= 0L -> ledger.missingWithin(0, windowEnd)
            else -> ledger.missingWithin(0, minOf(headByte, HEADER_SEED_BYTES)) +
                ledger.missingWithin(headByte, windowEnd)
        }

        if (totalSize > 0 && ledger.isComplete(totalSize)) {
            finalize(task, ledger, downloaded, totalSize, currentUrl)
            return FetchOutcome.ALREADY_COMPLETE
        }
        if (planRanges.isEmpty()) {
            return FetchOutcome.WINDOW_FILLED
        }

        val tempFile = storage.openForWrite(task.sourceKey, totalSize.takeIf { it > 0 })
        val raf = RandomAccessFile(tempFile, "rw")
        var fetchedThisPass = 0L
        // Perf lane D: per-pass storage headroom + persist cadence.
        // Every 1 MiB piece used to pay the full storage gate
        // (workspace sum + StatFs + live-file candidate list, three
        // Room queries) and two Room writes (manifest commit + task
        // progress, which also re-emits observeAllActive collectors)
        // — at 10 MB/s that is ~10 gate passes and ~20 writes a
        // second competing with the transfer. Headroom proven by
        // one full gate pass is spent locally (bounded, with a
        // reserve for other writers); the ledger persist rides a
        // 4 MiB / 1 s cadence and every exit path below still
        // persists unconditionally, so a kill loses at most one
        // cadence of claimed ranges and resume re-fetches that
        // tail — the manifest never claims bytes not yet written.
        val spaceHeadroom = SpaceHeadroom()
        var lastPersistFetchedBytes = 0L
        var lastPersistAtMs = clock.nowElapsedRealtime()
        try {
            for (range in planRanges) {
                coroutineContext.ensureActive()
                var cursor = range.start
                while (cursor < range.end) {
                    coroutineContext.ensureActive()
                    // Buffering yield: seed/keep chunks wait out a
                    // player stall before opening the next request
                    // (bounded per episode, PlaybackYield).
                    com.raddstream.app.data.downloads.PlaybackBufferingGate.awaitYield()
                    val pieceEnd = minOf(cursor + chunkBytes, range.end)

                    // Gate every write: never be the reason the phone fills up.
                    if (!ensureSpace(cursor, pieceEnd, task, spaceHeadroom)) {
                        persist(task, ledger, downloaded, totalSize, currentUrl)
                        return FetchOutcome.STORAGE_SUSPENDED
                    }

                    val result = fetcher.fetch(fetchUrl, raf, cursor, pieceEnd, totalSize.takeIf { it > 0 }, gateUrl = currentUrl, headers = headers)
                    when (result) {
                        is RangeFetchResult.Success -> {
                            // Adopt the address that served these bytes for the
                            // rest of this pass, so only the first chunk of a
                            // pass ever presses the redirector.
                            result.finalUrl?.takeIf { it.isNotBlank() && it != fetchUrl }?.let { fetchUrl = it }
                            if (result.totalSize != null && result.totalSize > 0 && totalSize <= 0) {
                                totalSize = result.totalSize
                            }
                            val wrote = result.bytesWritten
                            if (wrote <= 0) {
                                // Empty read on a non-empty gap: persist what we have and retry.
                                persist(task, ledger, downloaded, totalSize, currentUrl)
                                return FetchOutcome.RETRY_LATER
                            }
                            ledger.add(cursor, cursor + wrote)
                            downloaded += wrote
                            fetchedThisPass += wrote
                            cursor += wrote
                            val persistNowMs = clock.nowElapsedRealtime()
                            if (fetchedThisPass - lastPersistFetchedBytes >=
                                PERSIST_EVERY_BYTES ||
                                persistNowMs - lastPersistAtMs >= PERSIST_EVERY_MS
                            ) {
                                lastPersistFetchedBytes = fetchedThisPass
                                lastPersistAtMs = persistNowMs
                                persistIncremental(
                                    task.id, ledger, downloaded, totalSize, currentUrl,
                                )
                            }
                            if (!result.rangeHonored && cursor < pieceEnd) {
                                // streamed-from-0 fallback signalled mid-write
                                persist(task, ledger, downloaded, totalSize, currentUrl)
                                return FetchOutcome.NO_RANGE_FALLBACK
                            }
                            if (fetchedThisPass >= maxBytesPerPass) {
                                // A pass that fills the LAST gap at its byte cap is done, and "done"
                                // means committed: reporting COMPLETED without finalize() left the
                                // bytes in the .part, no cache_files row, and a Keep the UI called
                                // "Saved" that could never play offline.
                                val completeNow =
                                    mode == FetchMode.FULL_DOWNLOAD && totalSize > 0 && ledger.isComplete(totalSize)
                                if (completeNow) {
                                    finalize(task, ledger, downloaded, totalSize, currentUrl)
                                    return FetchOutcome.COMPLETED
                                }
                                persist(task, ledger, downloaded, totalSize, currentUrl)
                                return FetchOutcome.WINDOW_FILLED
                            }
                        }
                        is RangeFetchResult.SourceDead -> {
                            persist(task, ledger, downloaded, totalSize, currentUrl)
                            return FetchOutcome.NEEDS_RERESOLVE
                        }
                        is RangeFetchResult.GateRefused -> {
                            persist(task, ledger, downloaded, totalSize, currentUrl)
                            return FetchOutcome.GATED
                        }
                        is RangeFetchResult.NoRangeSupport -> {
                            persist(task, ledger, downloaded, totalSize, currentUrl)
                            return FetchOutcome.NO_RANGE_FALLBACK
                        }
                        is RangeFetchResult.HttpError -> {
                            persist(task, ledger, downloaded, totalSize, currentUrl)
                            return FetchOutcome.RETRY_LATER
                        }
                        is RangeFetchResult.IoError -> {
                            persist(task, ledger, downloaded, totalSize, currentUrl)
                            return FetchOutcome.RETRY_LATER
                        }
                        RangeFetchResult.Cancelled -> {
                            persist(task, ledger, downloaded, totalSize, currentUrl)
                            return FetchOutcome.RETRY_LATER
                        }
                    }
                }
            }
        } finally {
            try {
                raf.close()
            } catch (_: Throwable) {
                /* best-effort close */
            }
        }

        // The loop ran out of planned ranges. If that completed the file, this is the common
        // finish: any keep smaller than the per-pass cap lands here, and it must commit through
        // finalize() like every other COMPLETED answer.
        if (totalSize > 0 && ledger.isComplete(totalSize)) {
            finalize(task, ledger, downloaded, totalSize, currentUrl)
            return FetchOutcome.COMPLETED
        }
        persist(task, ledger, downloaded, totalSize, currentUrl)
        return FetchOutcome.WINDOW_FILLED
    }

    /** Bytes one full gate pass proved safe to write, spent down locally. */
    private class SpaceHeadroom {
        var safeBytes: Long = 0L
    }

    /**
     * Ask the pure planner whether we may add the piece; true to
     * proceed. A piece covered by [headroom] skips the gate: the
     * headroom was proven by the last full pass (ceiling, OS floor
     * and keeps budget all had at least that much room, minus a
     * reserve for other writers) and is decremented per piece, so
     * the gate still re-runs long before any limit is approached.
     * Eviction and refusal paths never mint headroom.
     */
    private suspend fun ensureSpace(
        start: Long,
        end: Long,
        task: CacheTaskEntity,
        headroom: SpaceHeadroom,
    ): Boolean {
        val need = (end - start)
        if (headroom.safeBytes >= need) {
            headroom.safeBytes -= need
            return true
        }
        headroom.safeBytes = 0L
        val usedBytes = storage.workspaceUsedBytes()
        val freeBytes = storage.osFreeBytes()
        val limits = storage.limits()
        val candidates = storage.currentCandidates(clock.nowElapsedRealtime())
        val decision = EvictionPlanner.admit(
            requestedBytes = need,
            currentUsedBytes = usedBytes,
            osFreeBytes = freeBytes,
            limits = limits,
            candidates = candidates,
            nowElapsedRealtime = clock.nowElapsedRealtime(),
            // A promoted keep's task already carries USER_KEEP, so the write-time gate
            // enforces the keeps budget (C-5) exactly like the up-front gate does.
            incomingOrigin = task.originEnum,
        )
        return when (decision) {
            is AdmitDecision.Admit -> {
                // Admit means every deficit was zero; the tightest
                // remaining room bounds what later pieces may spend
                // without re-asking. The reserve absorbs other
                // writers (device downloads, player cache) between
                // gate passes, and the cap bounds staleness.
                var room = minOf(
                    limits.hardCeilingBytes - usedBytes,
                    freeBytes - limits.lowStorageFloorBytes,
                )
                if (task.originEnum == CacheOrigin.USER_KEEP) {
                    room = minOf(
                        room,
                        limits.keepsBudgetBytes -
                            EvictionPlanner.keepsUsedBytes(candidates),
                    )
                }
                headroom.safeBytes = (room - need - HEADROOM_RESERVE_BYTES)
                    .coerceIn(0L, HEADROOM_MAX_BYTES)
                true
            }
            is AdmitDecision.EvictThenAdmit -> {
                // Run the (already-pure, already-safe) eviction plan inline. The planner never
                // lists protected files (user-kept / running-task), and we re-filter defensively.
                decision.plan.deletions.filterNot { it.isProtected }.forEach { del ->
                    storage.deleteOnDisk(del.fileId)
                    fileDao.deleteById(del.fileId)
                }
                // C-5: keeps evicted under the keeps budget ARE user-kept by design — the
                // planner chose them LRU, so they bypass the protected filter above. A keep
                // a running task holds is still never touched, and the task row goes with
                // the bytes so Downloads never shows a saved video with nothing on disk.
                decision.plan.keepsEvictions.filterNot { it.referencedByRunningTask }.forEach { del ->
                    storage.deleteOnDisk(del.fileId)
                    fileDao.deleteById(del.fileId)
                    taskDao.getBySourceKey(del.fileId)?.let { kept -> taskDao.deleteById(kept.id) }
                }
                val recheck = EvictionPlanner.admit(
                    requestedBytes = need,
                    currentUsedBytes = storage.workspaceUsedBytes(),
                    osFreeBytes = storage.osFreeBytes(),
                    limits = storage.limits(),
                    candidates = storage.currentCandidates(clock.nowElapsedRealtime()),
                    nowElapsedRealtime = clock.nowElapsedRealtime(),
                    incomingOrigin = task.originEnum,
                )
                recheck is AdmitDecision.Admit || recheck is AdmitDecision.EvictThenAdmit
            }
            else -> false
        }
    }

    private suspend fun persistIncremental(
        taskId: Long,
        ledger: IntervalLedger,
        downloaded: Long,
        total: Long,
        url: String,
    ) {
        val now = clock.nowElapsedRealtime()
        manifestDao.commit(ByteRangeManifestEntity.fromLedger(taskId, ledger, now))
        val token = ResumeToken(
            identityDigest = urlDigest(url),
            totalSizeBytes = total,
            revision = now,
            ledger = ledger,
        ).encode()
        taskDao.recordProgress(
            id = taskId,
            downloadedBytes = downloaded,
            verifiedPrefixBytes = ledger.verifiedPrefix(),
            totalSizeBytes = total,
            resumeToken = token,
            currentUrl = url,
        )
    }

    private suspend fun persist(task: CacheTaskEntity, ledger: IntervalLedger, downloaded: Long, total: Long, url: String) {
        persistIncremental(task.id, ledger, downloaded, total, url)
    }

    /**
     * Rename the `.part` to its committed name and register it in `cache_files`. The ONE seam
     * that makes a keep playable offline: every path that returns COMPLETED must come through
     * here first, or the Downloads list advertises bytes the player cannot open.
     */
    private suspend fun finalize(task: CacheTaskEntity, ledger: IntervalLedger, downloaded: Long, total: Long, url: String) {
        persist(task, ledger, downloaded, total, url)
        val temp = (storage as? AndroidStorageGate)?.tempFile(task.sourceKey)
        val committed = (storage as? AndroidStorageGate)?.committedFile(task.sourceKey)
        if (temp != null && committed != null && temp.exists() && !committed.exists()) {
            withContext(Dispatchers.IO) { temp.renameTo(committed) }
            fileDao.upsert(
                CacheFileEntity(
                    fileId = task.sourceKey,
                    sourceKey = task.sourceKey,
                    taskId = task.id,
                    path = committed.absolutePath,
                    sizeBytes = total.coerceAtLeast(committed.length()),
                    // The live row, not the one this pass was handed: a pass can run for the whole
                    // file, and a Keep tapped inside it promotes the task. Committing the stale
                    // origin would re-stamp a pinned keep as an aging preview the moment its bytes
                    // land — the exact un-pin CacheCoordinator.keepNow exists to prevent.
                    origin = taskDao.getById(task.id)?.origin ?: task.origin,
                    state = CacheTaskState.COMPLETED.name,
                    isTemporary = false,
                    isComplete = true,
                    createdElapsedRealtime = clock.nowElapsedRealtime(),
                    lastAccessElapsedRealtime = clock.nowElapsedRealtime(),
                )
            )
        }
    }

    /** A lightweight digest of a transient URL — never an identity, only a token freshness tag. */
    private fun urlDigest(url: String): String = url.hashCode().toString(16)

    companion object {
        const val DEFAULT_AHEAD_BYTES = 40L * 1024 * 1024       // ~40 MiB ahead of the playhead
        /**
         * Pre-resolve better (2026-11-13): a detail-open first seed's window.
         * 8 MiB — the container header plus roughly the first half-minute of
         * a 480p–720p stream, far more than the first frame needs, and 8
         * stream GETs instead of 40. The player's own ahead window stays
         * [DEFAULT_AHEAD_BYTES]: this constant is honoured only for
         * [FetchMode.AUTO_PREVIEW_FIRST_SEED], never for a normal preview.
         */
        const val FIRST_SEED_AHEAD_BYTES = 8L * 1024 * 1024    // ~8 MiB first fill for a detail-open seed
        /** Header bytes a resume seed still fetches from 0 (container index). */
        const val HEADER_SEED_BYTES = 2L * 1024 * 1024
        const val DEFAULT_MAX_BYTES_PER_PASS = 256L * 1024 * 1024
        const val DEFAULT_CHUNK_BYTES = 1024 * 1024              // 1 MiB pieces bound per-chunk stall

        /** Ledger persist cadence inside a pass (exits always persist). */
        private const val PERSIST_EVERY_BYTES = 4L * 1024 * 1024
        private const val PERSIST_EVERY_MS = 1_000L

        /** Proven room kept unspent for other writers between gate passes. */
        private const val HEADROOM_RESERVE_BYTES = 64L * 1024 * 1024

        /** Most proven room one gate pass may mint (staleness bound). */
        private const val HEADROOM_MAX_BYTES = 32L * 1024 * 1024
    }
}

/** Convenience for callers that just want a local Media3-openable URI of a committed file. */
fun CacheFileEntity.toLocalUri(): Uri = Uri.fromFile(java.io.File(path))
