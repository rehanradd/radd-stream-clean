package com.raddstream.app.data.cache

import android.content.Context
import android.os.StatFs
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.player.GATE_REFUSED_HTTP_STATUS
import com.raddstream.app.player.PlaybackErrorClass
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** What one HLS keep's Media3 download is doing, in our own words. */
enum class HlsKeepDownloadState {
    NOT_STARTED, QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED,
}

/** Terminal outcome of driving one HLS keep to completion (or giving up on it). */
sealed interface HlsKeepDriveOutcome {
    data class Completed(val bytesDownloaded: Long) : HlsKeepDriveOutcome
    /** Transient failure — the coordinator retries with backoff. */
    data class Failed(val reason: String) : HlsKeepDriveOutcome
    /** The manifest URL rotted — the coordinator re-resolves and resumes. */
    data object SourceDead : HlsKeepDriveOutcome
    /** Our own redirector refused the rung (quality gate 402) — not retryable. */
    data object Gated : HlsKeepDriveOutcome
    /**
     * The manager called this COMPLETED, but the keep has no playable bytes
     * or manifest (1-20) — the partial keep was removed; do not retry.
     */
    data object CompletionGateFailed : HlsKeepDriveOutcome
}

/**
 * The evidence a Media3 download is a keep the player can actually open.
 * (1-20) A download the manager calls COMPLETED with no bytes, no manifest
 * URL, or fewer bytes than the manifest declared is not a keep — it is a
 * playlist pointer that never landed, and marking it READY is the "1 KB"
 * row that plays nothing. Pure, so a unit test pins it.
 */
data class HlsKeepCompletionEvidence(
    val isComplete: Boolean,
    val bytesDownloaded: Long,
    val contentLength: Long,
    val manifestUrl: String?,
) {
    /**
     * True when the keep holds real media and an address the player can
     * open: complete, with bytes, and with a manifest URL. A manifest is
     * text and never reaches [KeepIdentity.PLAYLIST_SIZE_CEILING_BYTES];
     * a keep at or below that holds no media, only the playlist.
     *
     * APK4673 lane E: [contentLength] is Media3's ESTIMATED total for
     * HLS (segment durations x declared rate), not an exact byte count.
     * VBR segments legitimately land below a peak-rate estimate, so
     * bytes < contentLength on a COMPLETED download is an estimate
     * mismatch, never a husk — the old clause deleted finished keeps
     * (gatedCompleted remove()) and the row re-downloaded to 99% again.
     * Estimate never gates, and never deletes, a completed keep.
     */
    val isPlayable: Boolean
        get() = isComplete &&
            bytesDownloaded > KeepIdentity.PLAYLIST_SIZE_CEILING_BYTES &&
            !manifestUrl.isNullOrBlank()
}

/** What one drive poll does about the buffering yield. Pure. */
enum class HlsKeepYieldAction { NONE, PAUSE_FOR_YIELD, RESUME_AFTER_YIELD }

/**
 * Buffering yield for a Media3 keep: while the player stalls, the
 * keep pauses under its OWN stop reason (never the user's), and
 * only a yield-paused keep resumes when the stall ends — a user
 * pause taken during the yield is never undone here.
 */
@OptIn(UnstableApi::class)
fun hlsKeepYieldAction(
    yielding: Boolean,
    stopReason: Int,
    yieldPausedByUs: Boolean,
): HlsKeepYieldAction = when {
    yielding && stopReason == Download.STOP_REASON_NONE ->
        HlsKeepYieldAction.PAUSE_FOR_YIELD
    !yielding && yieldPausedByUs &&
        stopReason == HlsKeepDownloader.STOP_REASON_BUFFERING_YIELD ->
        HlsKeepYieldAction.RESUME_AFTER_YIELD
    else -> HlsKeepYieldAction.NONE
}

/**
 * The bridge between [CacheCoordinator] and Media3's [DownloadManager] for
 * HLS keeps (R3 — the MochiTV model).
 *
 * One Media3 download per keep, id = the keep's [CacheTaskEntity.sourceKey]:
 * the manager fetches the playlist + segments, retries each segment with
 * backoff, persists its own resume state in its database (the aria2
 * control-file lesson, built in), and reassembles the segments — a completed
 * download plays offline through the shared cache ([MediaDownloadCache]).
 *
 * What this deliberately does NOT replace: the auto-preview HLS path
 * ([HlsAheadBuffer]) still drives playhead-ahead buffering, and progressive
 * files still go through [AheadFetcher]. Only a user-requested FULL_DOWNLOAD
 * HLS keep goes through here — the row the viewer tapped "keep" on.
 *
 * Pause is a stop reason, not a delete: [pause] sets
 * [STOP_REASON_USER_PAUSED] on the download (bytes stay in the cache) and
 * [drive] clears it on resume, so a paused keep resumes from its segments.
 * Cancel removes the download — and with it, its cached bytes.
 */
@OptIn(UnstableApi::class)
class HlsKeepDownloader(private val context: Context) {

    private val appContext: Context = context.applicationContext

    /** Last failure exception per download id, for classifying 402/404/410. */
    private val lastErrors = ConcurrentHashMap<String, Exception?>()

    private val manager: DownloadManager
        get() = MediaDownloadCache.get(appContext).downloadManager

    init {
        // One listener per process (this class is a Hilt @Singleton): it only
        // records the failure exception, so the drive loop can tell a gated
        // rung from a rotted URL from a transient network failure.
        runCatching {
            manager.addListener(object : DownloadManager.Listener {
                override fun onDownloadChanged(
                    downloadManager: DownloadManager,
                    download: Download,
                    finalException: Exception?,
                ) {
                    if (finalException != null) {
                        lastErrors[download.request.id] = finalException
                    }
                }
            })
        }
    }

    /**
     * Enqueue (or resume) the HLS keep for [sourceKey] from [manifestUrl].
     *
     * G1 (9 Dec 2026): [headers] are the per-URL headers the server
     * served for this link — registered against the manifest URL so the
     * download manager's header-aware factory (see
     * [MediaDownloadCache]) sends them with the manifest and its
     * segments. Empty keeps the old behaviour exactly.
     */
    fun enqueue(
        sourceKey: String,
        manifestUrl: String,
        headers: Map<String, String> = emptyMap(),
    ): Boolean {
        // A foreground-service timeout pauses the whole manager;
        // a fresh enqueue or resume drive is the viewer asking
        // for bytes again, so unpause the manager. Per-keep user
        // pause is a stop reason and is untouched by this.
        runCatching { manager.resumeDownloads() }
        UrlHeaderRegistry.shared.registerForDownload(sourceKey, manifestUrl, headers)
        val request = DownloadRequest.Builder(sourceKey, android.net.Uri.parse(manifestUrl))
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        return try {
            DownloadService.sendAddDownload(
                appContext,
                Media3HlsDownloadService::class.java,
                request,
                /* foreground = */ true,
            )
            true
        } catch (_: Exception) {
            // The foreground service could not start (background limits) —
            // queue it in the manager directly; it runs while the app lives.
            runCatching { manager.addDownload(request); true }.getOrDefault(false)
        }
    }

    /** Current state of one keep's Media3 download, or NOT_STARTED when there is none. */
    fun stateFor(sourceKey: String): HlsKeepDownloadState {
        val download = manager.downloadIndex.getDownload(sourceKey) ?: return HlsKeepDownloadState.NOT_STARTED
        return mapHlsKeepState(download.state, download.stopReason)
    }

    /** True when the Media3 download for [sourceKey] is complete — playable offline. */
    fun isComplete(sourceKey: String): Boolean =
        manager.downloadIndex.getDownload(sourceKey)?.state == Download.STATE_COMPLETED

    /** Bytes downloaded so far for one keep, or 0 when there is no download. */
    fun bytesDownloaded(sourceKey: String): Long =
        manager.downloadIndex.getDownload(sourceKey)?.bytesDownloaded ?: 0L

    /**
     * The manifest URL the manager actually fetched for [sourceKey] — the
     * address the player must open for the cache to hit. The task row's
     * `currentUrl` may have been re-resolved since the download was
     * enqueued; the request URI is the one the cache keyed on.
     */
    fun manifestUrlFor(sourceKey: String): String? =
        manager.downloadIndex.getDownload(sourceKey)?.request?.uri?.toString()

    /** The completion evidence for one keep's Media3 download — blank (unplayable) when there is none. */
    fun completionEvidence(sourceKey: String): HlsKeepCompletionEvidence =
        evidenceFor(manager.downloadIndex.getDownload(sourceKey))

    /** Stop one keep's download, keeping its bytes for a later resume. */
    fun pause(sourceKey: String) {
        runCatching {
            DownloadService.sendSetStopReason(
                appContext,
                Media3HlsDownloadService::class.java,
                sourceKey,
                STOP_REASON_USER_PAUSED,
                /* foreground = */ true,
            )
        }
    }

    /** Remove one keep's download and its cached bytes. */
    fun remove(sourceKey: String) {
        lastErrors.remove(sourceKey)
        UrlHeaderRegistry.shared.removeDownload(sourceKey)
        runCatching {
            DownloadService.sendRemoveDownload(
                appContext,
                Media3HlsDownloadService::class.java,
                sourceKey,
                /* foreground = */ true,
            )
        }.onFailure {
            runCatching { manager.removeDownload(sourceKey) }
        }
    }

    /**
     * Drive one HLS keep until it completes or fails, polling the manager.
     * Progress reports (downloaded, total) to [onProgress] for the task row.
     * Cancellation stops the Media3 download (bytes kept) and rethrows, so
     * the coordinator's pause/pre-empt keeps its meaning.
     */
    suspend fun drive(
        task: CacheTaskEntity,
        manifestUrl: String = task.currentUrl,
        headers: Map<String, String> = emptyMap(),
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, percentDownloaded: Float) -> Unit,
    ): HlsKeepDriveOutcome {
        val id = task.sourceKey
        // Identity binding on every drive, not only enqueue: a
        // resumed keep whose stop reason is cleared below must
        // fetch with this keep's headers, never a shared URL
        // entry another copy registered last.
        if (headers.isNotEmpty()) {
            UrlHeaderRegistry.shared.registerForDownload(id, manifestUrl, headers)
        }
        runCatching { manager.resumeDownloads() }
        val existing = manager.downloadIndex.getDownload(id)
        when {
            existing == null -> {
                // Absent from the index — never added, or removed entirely
                // (Media3 has no STATE_REMOVED; a removed download is gone).
                // G1: the keep's headers were registered against
                // task.currentUrl when the task was seeded (see
                // CacheRepository.enqueue), so the download manager's
                // header-aware factory finds them without a re-register here.
                if (!enqueue(id, manifestUrl, headers)) {
                    return HlsKeepDriveOutcome.Failed("hls_enqueue_failed")
                }
            }
            existing.state == Download.STATE_FAILED -> {
                // Re-adding the same id resumes from the segments already in
                // the cache — a failed download is not a lost download.
                // Recipe resume passes a freshly minted URI here.
                if (!enqueue(id, manifestUrl, headers)) {
                    return HlsKeepDriveOutcome.Failed("hls_enqueue_failed")
                }
            }
            existing.stopReason != Download.STOP_REASON_NONE &&
                existing.request.uri.toString() != manifestUrl -> {
                // Paused recipe keep: old minted URI may be expired/IP-bound.
                // Re-add same id with fresh phone-minted URI + headers.
                if (!enqueue(id, manifestUrl, headers)) {
                    return HlsKeepDriveOutcome.Failed("hls_enqueue_failed")
                }
            }
            existing.stopReason != Download.STOP_REASON_NONE -> {
                runCatching {
                    DownloadService.sendSetStopReason(
                        appContext,
                        Media3HlsDownloadService::class.java,
                        id,
                        Download.STOP_REASON_NONE,
                        /* foreground = */ true,
                    )
                }
            }
            existing.state == Download.STATE_COMPLETED -> {
                return gatedCompleted(id, existing)
            }
        }
        var notStartedPolls = 0
        // APK4673 lane E no-progress watchdog: this poll loop used to wait
        // forever. A segment fetch hanging on a rotted/expired minted URL
        // (or a starved executor) left Media3 DOWNLOADING at 99% with no
        // byte movement and no exit — the coordinator never got an
        // outcome, so it never re-minted. Research (Media3 downloading
        // guide + OkHttp timeouts): read timeout bounds one read, not a
        // whole download; a 90-120 s no-progress watchdog is the exit.
        // On expiry we pause (bytes kept, executor freed) and return
        // SourceDead: recipe keeps re-mint fresh on the next drive,
        // plain keeps re-resolve — resume reuses cached segments.
        var lastProgressBytes = -1L
        var lastProgressAtMs = System.currentTimeMillis()
        var pausedPolls = 0
        var pollsSinceFreeCheck = FREE_CHECK_EVERY_POLLS
        var yieldPausedByUs = false
        try {
            while (true) {
                coroutineContext.ensureActive()
                val download = manager.downloadIndex.getDownload(id)
                // Buffering yield: pause this keep under its own
                // stop reason while the player stalls, resume only
                // that pause when the stall ends (PlaybackYield).
                if (download != null) {
                    when (hlsKeepYieldAction(
                        yielding = com.raddstream.app.data.downloads
                            .PlaybackBufferingGate.isYielding(),
                        stopReason = download.stopReason,
                        yieldPausedByUs = yieldPausedByUs,
                    )) {
                        HlsKeepYieldAction.PAUSE_FOR_YIELD -> {
                            yieldPausedByUs = true
                            runCatching {
                                DownloadService.sendSetStopReason(
                                    appContext,
                                    Media3HlsDownloadService::class.java,
                                    id,
                                    STOP_REASON_BUFFERING_YIELD,
                                    /* foreground = */ true,
                                )
                            }
                        }
                        HlsKeepYieldAction.RESUME_AFTER_YIELD -> {
                            yieldPausedByUs = false
                            runCatching {
                                DownloadService.sendSetStopReason(
                                    appContext,
                                    Media3HlsDownloadService::class.java,
                                    id,
                                    Download.STOP_REASON_NONE,
                                    /* foreground = */ true,
                                )
                            }
                        }
                        HlsKeepYieldAction.NONE -> Unit
                    }
                }
                val state = download?.let { mapHlsKeepState(it.state, it.stopReason) }
                    ?: HlsKeepDownloadState.NOT_STARTED
                when (state) {
                    HlsKeepDownloadState.COMPLETED -> {
                        return gatedCompleted(id, download!!)
                    }
                    HlsKeepDownloadState.FAILED -> {
                        return classifyFailure(id, download!!)
                    }
                    HlsKeepDownloadState.NOT_STARTED -> {
                        if (++notStartedPolls > MAX_NOT_STARTED_POLLS) {
                            return HlsKeepDriveOutcome.Failed("hls_enqueue_failed")
                        }
                    }
                    else -> {
                        val nowMs = System.currentTimeMillis()
                        if (download!!.bytesDownloaded != lastProgressBytes) {
                            lastProgressBytes = download.bytesDownloaded
                            lastProgressAtMs = nowMs
                        }
                        if (state == HlsKeepDownloadState.PAUSED && yieldPausedByUs) {
                            // Our own yield pause: not stuck, and the
                            // no-progress watchdog clock restarts so a
                            // long stall cannot kill the keep.
                            pausedPolls = 0
                            lastProgressAtMs = nowMs
                        } else if (state == HlsKeepDownloadState.PAUSED) {
                            // Paused outside our cancellation path: do not
                            // spin forever; hand back for a fresh drive.
                            if (++pausedPolls > MAX_PAUSED_POLLS) {
                                return HlsKeepDriveOutcome.Failed("hls_paused_stuck")
                            }
                        } else {
                            pausedPolls = 0
                        }
                        if (hlsKeepWatchdogExpired(
                                state, lastProgressAtMs, nowMs,
                            )
                        ) {
                            pause(id)
                            return HlsKeepDriveOutcome.SourceDead
                        }
                        // Keep-cache cap: the shared cache evictor is
                        // NoOp (a keep must never be evicted), so an
                        // unknown-total HLS stream could fill the
                        // phone. Poll-time cap pauses it instead.
                        // Perf lane D: the byte cap judges every
                        // poll; the StatFs free-space probe rides
                        // every FREE_CHECK_EVERY_POLLS-th poll
                        // instead of a syscall a second. Overshoot
                        // past the 128 MiB reserve is bounded by a
                        // few seconds of segments, and a write
                        // failure still pauses the keep honestly.
                        val freeBytes = if (
                            ++pollsSinceFreeCheck >= FREE_CHECK_EVERY_POLLS
                        ) {
                            pollsSinceFreeCheck = 0
                            runCatching {
                                StatFs(appContext.filesDir.absolutePath)
                                    .availableBytes
                            }.getOrNull()
                        } else {
                            null
                        }
                        if (hlsKeepOverCap(download!!.bytesDownloaded, freeBytes)) {
                            pause(id)
                            return HlsKeepDriveOutcome.Failed("hls_storage_full")
                        }
                        onProgress(
                            download!!.bytesDownloaded,
                            download.contentLength.coerceAtLeast(0L),
                            // Media3's segment-based percent: the
                            // manifest total estimate's evidence when
                            // contentLength is unknown (HLS usual case).
                            download.percentDownloaded,
                        )
                    }
                }
                delay(POLL_INTERVAL_MS)
            }
        } catch (cancelled: CancellationException) {
            // A pause or pre-empt stops the download but keeps its bytes —
            // the next drive clears the stop reason and resumes from them.
            pause(id)
            throw cancelled
        }
    }

    /**
     * The 1-20 completion gate, at the moment Media3 reports COMPLETED: a
     * download with no playable bytes or no manifest is a playlist pointer,
     * not a keep. Remove the husk so it never reads READY, and fail
     * outright — a retry would only re-download the same husk.
     */
    private fun gatedCompleted(id: String, download: Download): HlsKeepDriveOutcome {
        val evidence = evidenceFor(download)
        if (!evidence.isPlayable) {
            remove(id)
            return HlsKeepDriveOutcome.CompletionGateFailed
        }
        // Perf lane D: a completed keep's stale failure exception
        // (with its stack) was retained for the process lifetime;
        // only remove() ever cleared it.
        lastErrors.remove(id)
        return HlsKeepDriveOutcome.Completed(download.bytesDownloaded)
    }

    private fun evidenceFor(download: Download?): HlsKeepCompletionEvidence =
        HlsKeepCompletionEvidence(
            isComplete = download?.state == Download.STATE_COMPLETED,
            bytesDownloaded = download?.bytesDownloaded ?: 0L,
            contentLength = download?.contentLength ?: -1L,
            manifestUrl = download?.request?.uri?.toString(),
        )

    /**
     * Classify a failed download from the exception the listener recorded.
     * A 402 with no bytes yet is OUR gate refusing the manifest (the
     * manifest is the first fetch — a segment 402 arrives after bytes
     * exist); 404/410/403 is a rotted URL; anything else is transient.
     */
    private fun classifyFailure(id: String, download: Download): HlsKeepDriveOutcome {
        // Cause-chain walk, not a top-level cast: the download
        // manager wraps the HTTP refusal, and the old cast lost
        // 403/404/410/gate truth into generic hls_failed retries.
        // Consume the recorded exception: a later drive must
        // classify its own failure, never this stale one, and the
        // map must not retain stacks for finished keeps.
        val code = PlaybackErrorClass.httpStatusOf(lastErrors.remove(id))
        val outcome = hlsKeepFailureOutcome(code, download.bytesDownloaded)
        // Log-safe: outcome class + http + bytes only, never the
        // manifest address, source key or exception message.
        runCatching {
            Log.w(
                "RaddDownload",
                "hls keep failed outcome=" + outcome.javaClass.simpleName +
                    " http=" + code + " bytes=" + download.bytesDownloaded,
            )
        }
        return outcome
    }

    companion object {
        /** Stop reason for a user-paused keep — any non-zero app reason pauses the download. */
        const val STOP_REASON_USER_PAUSED = 1

        /** Stop reason for a buffering-yield pause; only the drive that set it clears it. */
        const val STOP_REASON_BUFFERING_YIELD = 2

        private const val POLL_INTERVAL_MS = 1_000L

        /** Free-space StatFs probe cadence, in drive polls. */
        private const val FREE_CHECK_EVERY_POLLS = 5

        /** How long the drive waits for the manager to register a new download (~30 s). */
        private const val MAX_NOT_STARTED_POLLS = 30

        /** Paused-without-cancel escape (~30 s of polls). */
        private const val MAX_PAUSED_POLLS = 30

        /**
         * No byte movement for this long while DOWNLOADING = stuck:
         * pause + re-mint/re-resolve. 100 s sits inside the researched
         * 90-120 s band and above the 60 s read timeout, so one slow
         * segment read never trips it. QUEUED never trips it — waiting
         * behind another keep is honest queueing, not a hang.
         */
        const val NO_PROGRESS_WATCHDOG_MS = 100_000L

        /** One keep hard cap, aligned with the per-file storage cap. */
        const val MAX_KEEP_BYTES: Long = 10L * 1024L * 1024L * 1024L

        /** Free-space reserve a keep may never eat into. */
        const val KEEP_DISK_RESERVE_BYTES: Long = 128L * 1024L * 1024L

        /** Pure cap verdict: over total cap, or free space under reserve. */
        internal fun hlsKeepOverCap(bytesDownloaded: Long, freeBytes: Long?): Boolean =
            bytesDownloaded > MAX_KEEP_BYTES ||
                (freeBytes != null && freeBytes < KEEP_DISK_RESERVE_BYTES)

        /** Pure watchdog verdict, unit-tested without a DownloadManager. */
        internal fun hlsKeepWatchdogExpired(
            state: HlsKeepDownloadState,
            lastProgressAtMs: Long,
            nowMs: Long,
        ): Boolean = state == HlsKeepDownloadState.DOWNLOADING &&
            nowMs - lastProgressAtMs >= NO_PROGRESS_WATCHDOG_MS

        /**
         * Pure Media3-state mapping, kept testable without a [DownloadManager]:
         * a stopped download reads PAUSED (not DOWNLOADING), and anything
         * that is not in flight reads NOT_STARTED so the drive re-adds it.
         */
        internal fun mapHlsKeepState(state: Int, stopReason: Int): HlsKeepDownloadState = when (state) {
            Download.STATE_COMPLETED -> HlsKeepDownloadState.COMPLETED
            Download.STATE_FAILED -> HlsKeepDownloadState.FAILED
            Download.STATE_QUEUED, Download.STATE_RESTARTING -> HlsKeepDownloadState.QUEUED
            Download.STATE_DOWNLOADING ->
                if (stopReason != Download.STOP_REASON_NONE) HlsKeepDownloadState.PAUSED
                else HlsKeepDownloadState.DOWNLOADING
            // STOPPED, REMOVING, and anything else: no download is in
            // flight. (Media3 1.3.1 has no STATE_REMOVED — a removed
            // download is simply absent from the index, and the caller
            // reads NOT_STARTED for it through the null path.)
            else -> HlsKeepDownloadState.NOT_STARTED
        }
    }
}

/**
 * Pure HLS-keep failure classification from the HTTP status that
 * actually arrived (0 = none): gate refusal before bytes is Gated,
 * 403/404/410 is a rotted manifest (SourceDead, re-resolve), 429 and
 * 5xx keep their own reason spelling so the log/panel can tell a
 * rate limit or server error from a generic transient failure.
 * Every Failed still maps to retry-later in the coordinator.
 */
internal fun hlsKeepFailureOutcome(httpStatus: Int, bytesDownloaded: Long): HlsKeepDriveOutcome =
    when {
        httpStatus == GATE_REFUSED_HTTP_STATUS && bytesDownloaded == 0L ->
            HlsKeepDriveOutcome.Gated
        httpStatus == 404 || httpStatus == 410 || httpStatus == 403 ->
            HlsKeepDriveOutcome.SourceDead
        httpStatus == 429 -> HlsKeepDriveOutcome.Failed("hls_rate_limited")
        httpStatus in 500..599 -> HlsKeepDriveOutcome.Failed("hls_http_5xx")
        else -> HlsKeepDriveOutcome.Failed("hls_failed")
    }
