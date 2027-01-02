package com.raddstream.app.data.downloads

import com.raddstream.app.data.CrashRecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.raddstream.app.MainActivity
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.DataUsageTracker
import com.raddstream.app.data.DeviceIdentity
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.cache.CacheCoordinator
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.KeepIdentity
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.cache.ReuseDecision
import com.raddstream.app.data.cache.SmartDownloadAdoption
import com.raddstream.app.di.CacheScope
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.DiagnosticsSeverity
import com.raddstream.app.diagnostics.DiagnosticsType
import com.raddstream.app.http.CookieSessionStore
import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.http.LegHostFallback
import com.raddstream.app.http.LegHostRegistry
import com.raddstream.app.http.SensitiveRedirectGuard
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.http.applyPerItemHeaders
import com.raddstream.app.http.harvestFrom
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.diagnosticsTimingInterceptor
import com.raddstream.app.player.recipe.RecipePlanCodec
import com.raddstream.app.player.recipe.RecipeReporter
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.diagnosticSummary
import com.raddstream.app.player.recipe.mintFailureDiagnosticLine
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Phase 4 (Downloads #5): a non-2xx answer from our own download endpoint,
 * typed so the failure kind rides with the failure instead of a bare
 * `IOException("HTTP ${code}")` whose message would end up painted on the
 * Downloads row. The message stays as the stored diagnostic; the screen
 * never sees it.
 */
internal class DownloadHttpException(
    val code: Int,
    /** `Content-Range` of the refused answer, when it carried one (416 proof). */
    val contentRange: String? = null,
) : IOException("HTTP $code")

/** True when an HTTP code is worth one more try: 429, or any 5xx. */
internal fun isTransientHttpCode(code: Int): Boolean = code == 429 || code in 500..599

/**
 * Row band is the picked quality truth at drive time. A sheet row
 * expanded from a proven tier inside a higher-band copy (240p tier
 * in a 1080p copy) inherits the parent plan, whose band still names
 * the parent tier; minting that exact band failed at 0% after a
 * prepare 200 and reported the failure under the wrong quality.
 * Stamp the row's own band onto the plan for every mint/remint so
 * already-queued rows heal too. Blank/unknown row band keeps plan.
 */
internal fun downloadPlanForRowBand(
    plan: com.raddstream.app.player.recipe.RecipePlan,
    rowBand: String?,
): com.raddstream.app.player.recipe.RecipePlan {
    // Null plan band is deliberate (claimed/seed label, auto):
    // stamping the row label would exact-lock a guessed tier.
    if (plan.band == null) return plan
    val band = rowBand?.trim()?.takeIf {
        it.isNotEmpty() && it.lowercase() !in setOf("unknown", "unspecified", "auto", "standard")
    } ?: return plan
    return if (plan.band == band) plan else plan.copy(band = band)
}

/** P2 bounded join: cancel/pause never wait forever on a drive
 *  stuck in a socket read. Generation is bumped first, so a drive
 *  that outlives the budget cannot write marks after it. */
internal const val DRIVE_JOIN_TIMEOUT_MS = 5_000L

/** Remaining join budget, pure: never negative. */
internal fun joinBudgetRemainingMs(deadlineMs: Long, nowMs: Long): Long =
    (deadlineMs - nowMs).coerceAtLeast(0L)

// The single connection proved the validator changed under saved
// bytes. Caught separately so the drive restarts from zero on the
// new representation instead of failing or splicing.
internal class DownloadValidatorChangedException :
    IOException("Validator changed under saved bytes.")

// Which rows an FGS timeout must pause-mark: every active drive
// plus everything still queued behind it, each once. Pure.
internal fun fgsTimeoutPauseIds(active: Collection<String>, queued: Collection<String>): List<String> =
    (active + queued).filter { it.isNotBlank() }.distinct()

/**
 * The one download client (single, segmented and HLS-file pulls
 * all share it). Redirect hops are new legs the header resolver
 * never sees, so the same [SensitiveRedirectGuard] the player
 * client carries strips origin Cookie/Authorization cross-host
 * or on an https-to-http downgrade unless exact-registered.
 */
internal fun downloadOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .cookieJar(com.raddstream.app.http.SessionCookieJar.shared)
    .addNetworkInterceptor(SensitiveRedirectGuard())
    // HLS window (6) + segmented workers (up to 8) share this
    // client: OkHttp's default per-host cap (5) was below both,
    // so fetches queued head-of-line behind the dispatcher.
    .dispatcher(Dispatcher().apply {
        maxRequests = DownloadService.DOWNLOAD_MAX_REQUESTS
        maxRequestsPerHost = DownloadService.DOWNLOAD_MAX_REQUESTS_PER_HOST
    })
    // Lane B speed: the dispatcher caps above allow 16 per host,
    // but OkHttp's default pool kept only 5 idle connections, so
    // segment workers (up to 8) + the HLS window (6) finishing a
    // 4 MiB chunk / segment evicted each other's warm TLS
    // connections and the next chunk paid a fresh DNS+TCP+TLS
    // handshake to the same host. 16 idle keeps every worker's
    // connection reusable across chunk handoffs.
    .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
    .retryOnConnectionFailure(true)
    .followRedirects(true)
    .followSslRedirects(true)
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    // Chunk 2 (2026-11-29, D-GAP-3): the download pull is a network
    // call like any other — the same debug-only timing interceptor
    // as the catalog client. Null (release) adds nothing.
    .apply { diagnosticsTimingInterceptor("download")?.let { addInterceptor(it) } }
    .build()

/**
 * Progressive download identity: the headers persisted on the entry
 * (minted with this exact URL, surviving process death) win; the
 * in-memory registry is only the fallback for rows persisted before
 * headers were stored. Registry-only reads lost Referer/Cookie after
 * a restart and the resumed file request 403'd.
 */
internal fun progressiveDownloadHeaders(
    persisted: Map<String, String>,
    registryHeaders: Map<String, String>,
    targetUrl: String? = null,
): Map<String, String> {
    // Persisted wins per-name; registry fills gaps a partial
    // persisted map would otherwise shadow. Non-empty maps normalize
    // Referrer -> Referer and Origin/Sec-Fetch-* just like Play.
    val merged = HttpHeaders.merge(registryHeaders, persisted)
    if (merged.isEmpty() || targetUrl.isNullOrBlank()) return merged
    return HttpHeaders.correctedMediaHeaders(merged, targetUrl)
}

/**
 * 7 Dec 2026 (flaky failed-load retry): the single connection's first
 * request, retried on a transient failure. The download's first request
 * used to get no retry at all — one dropped connection failed the whole
 * download at 0 bytes (the build-2829 device proof: second tap, row
 * Queued at 0% then FAILED). The retry covers only the initial execute,
 * before any byte is read, so a resume's offset is never at risk; a
 * terminal code (404/410/403/…) fails at once, exactly as before, and a
 * pause still cancels (the delay is cancellable, and a cancelled call
 * surfaces as CancellationException). Returns the (call, response) of
 * the successful attempt: the call stays the caller's to track through
 * the body read, and the response stays open for the caller to consume.
 * A failed attempt's call is handed to [onFailedAttempt] first, so the
 * caller can untrack it before the next try.
 */
internal suspend fun executeFirstFetchWithRetry(
    newCall: () -> Call,
    maxAttempts: Int = MAX_SEGMENT_RETRIES,
    backoffMs: (attempt: Int) -> Long = { attempt -> SegmentedDownloader.defaultBackoffMs(attempt, null) },
    onFailedAttempt: ((Call) -> Unit)? = null,
): Pair<Call, Response> {
    var attempt = 0
    while (true) {
        coroutineContext.ensureActive()
        val call = newCall()
        try {
            val response = call.executeCancellable()
            if (response.isSuccessful) return call to response
            val code = response.code
            val contentRange = response.header("Content-Range")
            response.close()
            throw DownloadHttpException(code, contentRange)
        } catch (ce: CancellationException) {
            onFailedAttempt?.invoke(call)
            throw ce
        } catch (e: DownloadHttpException) {
            onFailedAttempt?.invoke(call)
            if (!isTransientHttpCode(e.code) || ++attempt > maxAttempts) throw e
        } catch (io: IOException) {
            onFailedAttempt?.invoke(call)
            if (++attempt > maxAttempts) throw io
        }
        delay(backoffMs(attempt))
    }
}

/**
 * The one writer of public downloads. A foreground service is used instead of
 * `DownloadManager` because the platform's public API has no pause/resume (only remove),
 * while the requirement is an honest pause that keeps its bytes.
 *
 * Every request goes to our own `/api/v1/download?id=<handle>` endpoint; OkHttp follows the
 * 302, so the upstream location never reaches this process. Bytes land in
 * `Movies/RaddStream/` — through MediaStore on Android 10+, through the public directory on
 * older devices. The notification carries real progress and Pause / Resume / Cancel.
 */
@AndroidEntryPoint
class DownloadService : Service() {

    @Inject lateinit var repo: DeviceDownloadsRepository

    // Monotonic-% mark for the shared multi-title notification:
    // (active id set, percent shown, summed bytes then). A growing
    // HLS total must not drag the shared percent backwards either.
    private var aggregatePercentMark: Triple<Set<String>, Int, Long>? = null

    @Inject lateinit var connectivityProbe: ConnectivityProbe

    /** Smart downloader (8 Dec 2026): pins watched bytes and drops the adopted cache task. */
    @Inject lateinit var cacheCoordinator: CacheCoordinator

    /** Smart downloader (8 Dec 2026): decides whether a download reuses watched bytes. */
    @Inject lateinit var adoption: SmartDownloadAdoption

    // Data Saver mode (Dec 2026): the app-wide usage tracker (counts
    // downloaded bytes) and the settings store (the deferred-to-Wi-Fi set).
    @Inject lateinit var dataUsageTracker: DataUsageTracker

    @Inject lateinit var serverSettingsRepository: ServerSettingsRepository

    /** Recipe failure reports for user-requested download mints. */
    @Inject lateinit var apiProvider: ApiProvider

    /** App-lifetime scope: a report must outlive this service. */
    @Inject @CacheScope lateinit var appScope: CoroutineScope

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("download-service"))
    private val queue = ArrayDeque<String>()
    /**
     * 3864 FIFO concurrency-1: pump() is called from several IO
     * launches at once (one per start intent) and the old
     * check-activeId-then-claim was not atomic — the ledger read in
     * nextStartableQueued() left a wide window where two pumps both
     * saw activeId==null and started two downloads in parallel.
     * The claim (check + ledger pick + activeId set) now runs under
     * this lock; queue mutations take it too.
     */
    private val pumpLock = Any()
    @Volatile private var lastQueuedDebugId: String? = null
    @Volatile private var lastWaitingDebug: String? = null
    // Lane3: up to parallelLimit titles at once (panel, default 2).
    // activeIds is the claim set (a claimed row is still QUEUED in the
    // ledger until its drive marks it running, so the pump must exclude
    // claimed ids when picking the next); activeJobs cancels per title.
    private val activeIds = mutableSetOf<String>()
    private val activeJobs = mutableMapOf<String, Job>()
    @Volatile private var parallelLimit: Int = DownloadConcurrency.DEFAULT_PARALLEL
    @Volatile private var panelPartsMax: Int = 8
    @Volatile private var panelChunkMb: Int = 4
    private var foreground = false

    // Data Saver mode (Dec 2026): the ids deferred to Wi-Fi, mirrored in
    // memory so the synchronous queue pump can check them without a
    // DataStore read on the hot path. Replaced atomically; never mutated.
    @Volatile private var deferredIds: Set<String> = emptySet()

    /**
     * The in-flight OkHttp calls per download (3 Dec 2026, Doraemon):
     * the single connection plus every parallel segment call. A pause
     * cancels them all, so `job.cancel()` actually aborts a blocked
     * socket read instead of letting buffered data drain for seconds
     * after the tap. A set per id because the segmented path runs
     * several calls at once; a ConcurrentHashMap because the pause
     * handler (main thread) and the fetchers (IO) touch it together.
     */
    private val activeCalls = ConcurrentHashMap<String, MutableSet<Call>>()

    private fun trackCall(id: String, call: Call, active: Boolean) {
        if (active) {
            activeCalls.computeIfAbsent(id) {
                ConcurrentHashMap.newKeySet()
            }.add(call)
        } else {
            activeCalls[id]?.remove(call)
        }
    }

    private fun cancelActiveCalls(id: String) {
        activeCalls.remove(id)?.forEach { runCatching { it.cancel() } }
    }

    private val client = downloadOkHttpClient()

    private val notifications by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        // Data Saver mode (Dec 2026): keep the deferred-to-Wi-Fi set in
        // memory so pump() can check it synchronously. A Wi-Fi arrival
        // wakes the queue through the Application trigger (see
        // RaddStreamApplication), which re-starts this service.
        scope.launch {
            serverSettingsRepository.deferredDownloads.collect { deferredIds = it }
        }
        // Lane3 shared gate: a keep finishing frees a title slot for
        // this queue too (and the reverse below), not only its own.
        SharedDownloadGate.setWake("device") { scope.launch { pump() } }
        // Lane3: the panel knobs actually drive this service now —
        // max_parallel_downloads (default 2) and download_parts_max
        // were stored but never consumed. A raised limit pumps at once.
        scope.launch {
            serverSettingsRepository.panelControl.collect { panel ->
                val next = DownloadConcurrency.resolve(panel.maxParallelDownloads)
                panelPartsMax = panel.downloadPartsMax
                panelChunkMb = panel.downloadChunkMb.coerceIn(1, 16)
                if (next != parallelLimit) {
                    parallelLimit = next
                    SharedDownloadGate.setLimit(next)
                    SharedDownloadGate.wakeAll()
                    pump()
                }
            }
        }
        ensureDownloadChannel(this)
    }

    /**
     * G9 / A-17 (9 Dec 2026): every ledger touch in this entry point runs
     * on the service's IO scope, never on the main thread that delivers
     * the intent. `onStartCommand` runs on the main thread, and the
     * ledger parse (SharedPreferences read + Gson parse of the whole
     * download ledger) was the only main-thread I/O the download path
     * had left — the download itself was already `Dispatchers.IO`. What
     * stays on the main thread is in-memory only: the queue add/remove
     * (which is also the duplicate guard — a second start for the same
     * id sees it in the queue synchronously and is dropped) and, for a
     * cancel, the call/job cancel that stops bytes at once. Everything
     * that reads or writes the ledger — `ensureForeground` (it reads
     * the entry to build the notification), `pump`, the pause stamp,
     * the cancel cleanup, the redelivered-intent resume — runs in
     * `scope`, in the same order it ran synchronously before.
     *
     * Ordering the pause keeps: the USER stamp lands before the job is
     * cancelled, so the cancelled job's own catch re-marks with the
     * exact byte count while preserving USER (see `downloadSingle`'s
     * catch) — cancelling first and stamping after would let the catch
     * stamp STOPPED with the exact count and the handler then
     * overwrite it with the throttled snapshot, losing the resume
     * offset. That is why the call cancel moves into the launch too,
     * after the stamp, instead of staying on the main thread.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(EXTRA_ID).orEmpty()
        // Every action was started as a foreground service, so
        // the foreground claim lands synchronously here, before
        // any async ledger work, for start, pause, resume-all,
        // restart, cancel and the system redelivery alike. The
        // claim itself reads no ledger; the title refresh rides
        // the IO scope inside ensureForeground.
        ensureForeground(
            id,
            if (intent?.action == ACTION_CANCEL) "Cancelling download" else "Preparing",
        )
        when (intent?.action) {
            ACTION_START -> if (id.isNotBlank()) {
                scope.launch {
                    ensureForeground(id)
                    // The notification's Resume action lands here too, on a
                    // PAUSED/FAILED/PARTIAL row: queueing it as-is did
                    // nothing, because pump() only starts QUEUED rows and
                    // download() refuses every other state — Resume from
                    // the notification was a dead tap. A stopped row goes
                    // through the repository resume (re-resolve, attempt
                    // cap, failover); it re-queues and re-starts the
                    // service itself. A queued row pumps as before.
                    when (startDecisionFor(repo.entity(id)?.state)) {
                        DownloadStartDecision.RESUME -> {
                            repo.requestResume(id)
                            // Exhausted / resolve-failed: nothing queued,
                            // so the foreground service must not linger.
                            finishIfIdle()
                        }
                        DownloadStartDecision.QUEUE -> {
                            synchronized(pumpLock) { if (id !in activeIds && !queue.contains(id)) queue.addLast(id) }
                            pump()
                        }
                        DownloadStartDecision.IGNORE -> finishIfIdle()
                    }
                }
            }

            // Data Saver mode (Dec 2026): tap-to-override — the viewer
            // chose to spend mobile data on this download now. Clear the
            // deferral in-memory FIRST, so pump() sees it at once (a
            // DataStore-only clear would race the pump and the tap would
            // look dead), then persist the clear and start it.
            ACTION_START_NOW -> if (id.isNotBlank()) {
                deferredIds = deferredIds - id
                scope.launch {
                    serverSettingsRepository.clearDownloadDeferral(id)
                    ensureForeground(id)
                    when (startDecisionFor(repo.entity(id)?.state)) {
                        DownloadStartDecision.RESUME -> {
                            repo.requestResume(id)
                            // Exhausted / resolve-failed: nothing queued,
                            // so the foreground service must not linger.
                            finishIfIdle()
                        }
                        DownloadStartDecision.QUEUE -> {
                            synchronized(pumpLock) { if (id !in activeIds && !queue.contains(id)) queue.addLast(id) }
                            pump()
                        }
                        DownloadStartDecision.IGNORE -> finishIfIdle()
                    }
                }
            }

            ACTION_PAUSE_ALL -> {
                ensureForeground(id)
                scope.launch {
                    // Stamp every queued/moving row PAUSED first, so a
                    // cancelled job pumping cannot start the next title.
                    val targets = DownloadConcurrency.pauseAllIds(
                        repo.downloads.value.map { it.id to it.state },
                    )
                    synchronized(pumpLock) { queue.clear() }
                    targets.forEach { tid ->
                        repo.entity(tid)?.let {
                            repo.markPaused(tid, it.bytesDownloaded, DeviceDownloadPauseKind.USER)
                        }
                    }
                    // P2: bump generation before cancel so the
                    // dying drive's late marks are refused, then
                    // bounded-join before releasing any slot.
                    targets.forEach { tid -> repo.bumpDriveGeneration(tid) }
                    val pauseAllDeadline =
                        System.currentTimeMillis() + DRIVE_JOIN_TIMEOUT_MS
                    targets.forEach { tid ->
                        cancelActiveCalls(tid)
                        val drive = synchronized(pumpLock) { activeJobs[tid] }
                        drive?.cancel()
                        val remaining = joinBudgetRemainingMs(
                            pauseAllDeadline, System.currentTimeMillis(),
                        )
                        if (drive != null && remaining > 0L) {
                            withTimeoutOrNull(remaining) { drive.join() }
                        }
                        releaseGateSlot(tid, "pause-all")
                    }
                    // Lane9c: Pause-all used to end with the foreground
                    // notification removed and no way back except opening
                    // Downloads. Post the paused summary (separate id, so
                    // finishIfIdle removing the foreground notice cannot
                    // take it) with one Resume-all tap.
                    notifyPausedSummary()
                    finishIfIdle()
                }
            }

            // Lane9c: Resume all from the paused-summary notification.
            // Sequential requestResume per paused title: each re-queues
            // and re-starts the service itself, and pump() still caps
            // parallel titles, so resuming ten never starts ten at once.
            // The summary is cancelled first; if any title stays paused
            // (resolve failed), a fresh summary is posted for the rest
            // so the viewer is never stranded without a Resume tap.
            ACTION_RESUME_ALL -> {
                ensureForeground(id)
                scope.launch {
                    notifications.cancel(PAUSED_NOTIFICATION_ID)
                    val targets = DownloadConcurrency.resumeAllIds(
                        repo.downloads.value.map { Triple(it.id, it.state, it.pauseKind) },
                    )
                    targets.forEach { tid -> repo.requestResume(tid) }
                    notifyPausedSummary()
                    finishIfIdle()
                }
            }

            ACTION_PAUSE -> if (id.isNotBlank()) {
                // Started as a foreground service (background
                // startService was swallowed): claim foreground at
                // once, before the async pause work.
                ensureForeground(id)
                synchronized(pumpLock) { queue.remove(id) }
                // P2 pause generation: refuse the old drive's late
                // marks from this moment, exactly like cancel.
                repo.bumpDriveGeneration(id)
                scope.launch {
                    val current = repo.entity(id)
                    if (current != null) {
                        // Screenshot pass 2 (30 Nov 2026): this is the user's
                        // own Pause tap (notification action) — the cause is
                        // USER. The cancelled job's catch re-marks the row a
                        // moment later and preserves it (see markPaused).
                        repo.markPaused(id, current.bytesDownloaded, DeviceDownloadPauseKind.USER)
                        notifyPaused(current)
                    }
                    // 3 Dec 2026: cancelling the job alone does NOT abort a
                    // blocked socket read — the fetchers block in OkHttp, not
                    // in a suspend point. Cancel the in-flight calls first so
                    // the read throws at once, then cancel the job.
                    cancelActiveCalls(id)
                    val drive = synchronized(pumpLock) { activeJobs[id] }
                    drive?.cancel()
                    if (drive != null) {
                        withTimeoutOrNull(DRIVE_JOIN_TIMEOUT_MS) {
                            drive.join()
                        }
                    }
                    releaseGateSlot(id, "pause")
                    finishIfIdle()
                }
            }

            // 3834: stalled-row Retry. Cancel the stuck transfer, then
            // requeue the SAME row (bytes kept) in one sequential launch
            // — separate pause+start intents raced and could re-pause it.
            ACTION_RESTART -> if (id.isNotBlank()) {
                synchronized(pumpLock) { queue.remove(id) }
                repo.bumpDriveGeneration(id)
                cancelActiveCalls(id)
                val drive = synchronized(pumpLock) { activeJobs[id] }
                drive?.cancel()
                scope.launch {
                    val current = repo.entity(id) ?: return@launch
                    if (current.state == DeviceDownloadState.DOWNLOADING ||
                        current.state == DeviceDownloadState.QUEUED
                    ) {
                        repo.markPaused(
                            id, current.bytesDownloaded,
                            DeviceDownloadPauseKind.STOPPED,
                        )
                        // Join the cancelled drive while the row
                        // still reads PAUSED, so its exact byte
                        // stamp lands (pauseStampAllowsWrite)
                        // before the resume re-queues the row and
                        // the stale stamp is refused — without
                        // this the ledger stayed shorter than the
                        // file and the restart began from zero.
                        if (drive != null) {
                            withTimeoutOrNull(DRIVE_JOIN_TIMEOUT_MS) {
                                drive.join()
                            }
                        }
                        // A Pause tap during the join wins: the
                        // row now carries the user's pause, and
                        // this restart must not undo it.
                        val afterJoin = repo.entity(id)
                        if (afterJoin == null ||
                            afterJoin.pauseKind != DeviceDownloadPauseKind.USER
                        ) {
                            repo.requestResume(id)
                        }
                    }
                    finishIfIdle()
                }
            }

            ACTION_CANCEL -> if (id.isNotBlank()) {
                ensureForeground(id, "Cancelling download")
                synchronized(pumpLock) { queue.remove(id) }
                // Batch E: refuse the dying drive's late marks at
                // once, then cancel calls and job. Cancelling the
                // job alone does NOT abort a blocked socket read;
                // the fetchers block in OkHttp, not in a suspend
                // point, so the in-flight calls cancel first.
                repo.bumpDriveGeneration(id)
                cancelActiveCalls(id)
                synchronized(pumpLock) { activeJobs[id] }?.cancel()
                scope.launch {
                    // Join before delete: the drive must be fully
                    // stopped before its files and row go, or its
                    // wind-down recreates the partial file or
                    // re-saves the row after the delete (orphan /
                    // resurrect). A drive that registered after
                    // the cancel intent is cancelled and joined
                    // too; the loop ends when no drive owns the id.
                    val cancelDeadline =
                        System.currentTimeMillis() + DRIVE_JOIN_TIMEOUT_MS
                    while (true) {
                        val drive = synchronized(pumpLock) { activeJobs[id] }
                            ?: break
                        if (!drive.isActive) break
                        val remaining = joinBudgetRemainingMs(
                            cancelDeadline, System.currentTimeMillis(),
                        )
                        if (remaining <= 0L) break
                        cancelActiveCalls(id)
                        drive.cancel()
                        // Bounded (P2): generation already bumped,
                        // so a drive past budget writes nothing;
                        // delete proceeds instead of hanging.
                        withTimeoutOrNull(remaining) { drive.join() }
                            ?: break
                    }
                    repo.entity(id)?.let { repo.deleteOutput(it) }
                    deleteSegmentTemp(id)
                    repo.removeEntry(id)
                    // Release after the row is gone: the wake pump
                    // must never re-pick the cancelled title.
                    releaseGateSlot(id, "cancel")
                    // Data Saver mode (Dec 2026): a cancelled download stops
                    // being deferred — a stale id would wake the service for
                    // nothing on the next Wi-Fi arrival.
                    serverSettingsRepository.clearDownloadDeferral(id)
                    // Cancel is terminal for this row: the paused
                    // summary / resume-waiting / failed notices must
                    // stop naming it, and a still-moving title takes
                    // the shared foreground notice back at once
                    // instead of the cancelled title lingering until
                    // its next progress tick.
                    refreshNotificationsAfterRemove(
                        this@DownloadService, repo.downloads.value,
                        serviceOwnsForeground = true,
                    )
                    synchronized(pumpLock) { activeIds.firstOrNull { it != id } }
                        ?.let { otherId ->
                            repo.entity(otherId)?.let { other ->
                                notifyProgress(
                                    otherId, other,
                                    other.bytesDownloaded, other.bytesTotal,
                                )
                            }
                        }
                    finishIfIdle()
                }
            }

            null -> {
                // A restart by the system with redelivered state: recover unfinished tasks and pump.
                // This is a fresh service instance — no live drive
                // owns any DOWNLOADING row, so orphaned rows the
                // dead instance left must re-queue even when the
                // process (and its consumed startup set) survived.
                scope.launch {
                    repo.autoResumeInterrupted(recoverOrphanedDownloading = true)
                    repo.nextQueued()?.let { next -> synchronized(pumpLock) { queue.addLast(next.id) } }
                    pump()
                }
            }

            else -> finishIfIdle()
        }
        return START_REDELIVER_INTENT
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // Android 15 dataSync foreground-service timeout: the system
    // is about to stop this service, so pause-mark every active
    // and queued row first (bytes and journals stay as the resume
    // proof), cancel the drives, post the paused summary with
    // its Resume tap, and stop cleanly instead of being killed
    // mid-write with rows still reading DOWNLOADING.
    override fun onTimeout(startId: Int, fgsType: Int) {
      // Crash safety: timeout runs on the main thread and touches
      // the ledger; any failure here must still pause-mark what it
      // can, post the Resume summary and stop, never crash.
      try {
        val targets = synchronized(pumpLock) {
            fgsTimeoutPauseIds(activeIds.toList(), queue.toList())
        }
        targets.forEach { tid ->
            repo.entity(tid)?.let { entry ->
                if (entry.state == DeviceDownloadState.DOWNLOADING ||
                    entry.state == DeviceDownloadState.QUEUED
                ) {
                    repo.markPaused(
                        tid, entry.bytesDownloaded,
                        DeviceDownloadPauseKind.STOPPED,
                    )
                }
            }
        }
        targets.forEach { tid ->
            repo.bumpDriveGeneration(tid)
            cancelActiveCalls(tid)
            synchronized(pumpLock) { activeJobs[tid] }?.cancel()
            releaseGateSlot(tid, "pause")
        }
        synchronized(pumpLock) { queue.clear() }
        runCatching { notifyPausedSummary() }
      } catch (error: Exception) {
        CrashRecorder.recordCaught("download-fgs-timeout", error)
      } finally {
        if (foreground) {
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            foreground = false
        }
        stopSelf()
      }
    }

    override fun onDestroy() {
        // 5059: every terminal path frees its gate slot — destroy
        // included, or the process-wide gate leaks slots forever.
        synchronized(pumpLock) {
            activeJobs.clear()
            activeIds.clear()
            queue.clear()
        }
        SharedDownloadGate.releaseAll("device", reason = "destroy")
        // Lane 2144: a progress notice detached by notifyPaused
        // (STOP_FOREGROUND_DETACH) outlives this service unless it
        // is cancelled here. Only the progress notice (7101) goes:
        // the paused summary (7104) and its Resume action must
        // survive destroy-after-pause.
        // 2215: clear the flag BEFORE cancelling, so an async
        // repaint that has not passed its foreground check yet
        // cannot repaint after the cancel below.
        foreground = false
        destroyCancelledNotificationIds().forEach { noticeId ->
            runCatching { notifications.cancel(noticeId) }
        }
        scope.cancel()
        super.onDestroy()
    }

    /**
     * 5059 terminal gate release (pause / pause-all / cancel): free
     * the slot NOW, not whenever the cancelled job winds down — a
     * job stuck in a non-cancellable mint held its slot and every
     * later download sat Waiting with no bytes. The old job's
     * finally releases by token, so it cannot steal a re-claim.
     */
    private fun releaseGateSlot(id: String, reason: String) {
        synchronized(pumpLock) {
            activeJobs.remove(id)
            activeIds.remove(id)
            queue.remove(id)
        }
        SharedDownloadGate.release("device", id, reason = reason)
    }

    /**
     * Data Saver mode (Dec 2026): a download deferred to Wi-Fi waits while
     * the phone is not on Wi-Fi. On Wi-Fi it starts like any other — the
     * deferral only holds it back on mobile data. A tap-to-override clears
     * the deferral, so it starts at once.
     */
    private fun isDeferredToWifi(id: String): Boolean =
        deferredIds.contains(id) && connectivityProbe.current() != NetworkClass.WIFI

    /**
     * The next QUEUED row that may start now. On Wi-Fi a deferred download
     * is startable; on mobile data it is skipped, so a queue of only
     * deferred downloads goes idle instead of looping pump → finishIfIdle.
     */
    private fun nextStartableQueued(excluded: Set<String> = emptySet()): DeviceDownloadEntity? =
        if (connectivityProbe.current() == NetworkClass.WIFI) {
            repo.nextQueuedExcluding(excluded)
        } else {
            repo.nextQueuedExcluding(deferredIds + excluded)
        }

    /**
     * Data Saver mode (Dec 2026): whether this download must wait for
     * Wi-Fi. Wi-Fi-only on + not on Wi-Fi + nothing downloaded yet (a NEW
     * download). A resume (bytes already on disk) is never deferred.
     * Fails closed (defers) when the stored switch cannot be read.
     */
    private suspend fun shouldDeferToWifi(entry: DeviceDownloadEntity): Boolean {
        // Lane C: same rule, one pure gate — a resume with bytes on
        // disk never defers; a fresh start waits for Wi-Fi while
        // Wi-Fi-only is on. Storage is guarded at admission, so the
        // floor here is zero and only the network decides.
        val wifiOnly = runCatching {
            serverSettingsRepository.wifiOnlyDownloads.first()
        }.getOrDefault(true)
        val network = connectivityProbe.current()
        return SmartDownloadPolicy.resumeGate(
            wifiOnly = wifiOnly,
            hasNetwork = network != NetworkClass.NONE,
            onWifi = network == NetworkClass.WIFI,
            freeBytes = Long.MAX_VALUE,
            remainingBytes = null,
            floorBytes = 0L,
            alreadyDownloadedBytes = entry.bytesDownloaded,
        ) != SmartGate.ALLOW
    }

    /**
     * Per-title segmented parts: panel budget shared by the titles
     * actually downloading right now (speed-max 24 Dec 2026 — a lone
     * title gets the full budget and can ramp to 8 connections; the
     * old limit-based split capped it at 4 forever).
     */
    private fun partsBudget(): Int {
        val active = synchronized(pumpLock) { activeIds.size }
        return DownloadConcurrency.partsPerActiveTitle(panelPartsMax, active, parallelLimit)
    }

    private fun pump() {
        // Lane3: fill every free slot (default 2 titles), FIFO by
        // ledger enqueue order. Claim + pick stay atomic under
        // pumpLock (3864); claimed ids are excluded from the next
        // pick because their ledger rows still read QUEUED.
        while (true) {
            val next: String
            var claimToken = 0L
            synchronized(pumpLock) {
                if (DownloadConcurrency.freeSlots(parallelLimit, activeIds.size) <= 0) {
                    val waiting = "reason=slot-full active=${activeIds.size} limit=$parallelLimit"
                    if (lastWaitingDebug != waiting) {
                        lastWaitingDebug = waiting
                        DiagnosticsBus.recordAction(
                            DiagnosticsType.DOWNLOAD, "download waiting", waiting,
                        )
                    }
                    return
                }
                next = nextStartableQueued(activeIds.toSet())?.id ?: run {
                    val network = connectivityProbe.current()
                    val waiting = "reason=" + when {
                        network == NetworkClass.NONE -> "no-network"
                        deferredIds.isNotEmpty() -> "wifi-deferred"
                        else -> "waiting"
                    } + " network=$network deferred=${deferredIds.size} active=${activeIds.size}"
                    if (lastWaitingDebug != waiting) {
                        lastWaitingDebug = waiting
                        DiagnosticsBus.recordAction(
                            DiagnosticsType.DOWNLOAD, "download waiting", waiting,
                        )
                    }
                    finishIfIdleLocked()
                    return
                }
                // Shared gate: device + keep titles together stay at
                // the panel limit (default 2). Full = stay QUEUED; the
                // finishing title wakes this pump through the gate.
                val token = SharedDownloadGate.tryClaimToken("device", next, parallelLimit)
                if (token == null) {
                    // Debug timeline: queued reason + gate count,
                    // once per waiting title (pump repeats often).
                    if (lastQueuedDebugId != next) {
                        lastQueuedDebugId = next
                        DiagnosticsBus.recordAction(
                            DiagnosticsType.DOWNLOAD, "download waiting",
                            "reason=gate-full active=${SharedDownloadGate.activeCount()} limit=$parallelLimit",
                        )
                    }
                    return
                }
                claimToken = token
                queue.remove(next)
                activeIds += next
            }
            val launched = scope.launch {
                try {
                    download(next)
                } finally {
                    // Complete / fail / cancel / pause all land here:
                    // release THIS drive's token only. A pause/cancel
                    // already freed the slot (and a resume may have
                    // re-claimed it under a fresh token) — the token
                    // check stops this old drive stealing that claim
                    // or removing the new drive's active registration.
                    val releasedClaim = SharedDownloadGate.releaseToken(
                        "device", next, claimToken, reason = "drive-end",
                    )
                    synchronized(pumpLock) {
                        if (releasedClaim || activeJobs[next] == coroutineContext[Job]) {
                            activeJobs.remove(next)
                            activeIds.remove(next)
                        }
                    }
                    pump()
                }
            }
            synchronized(pumpLock) {
                // A pause/cancel may have dropped the claim before this
                // assignment; only register while THIS token still
                // owns the slot.
                if (next in activeIds &&
                    SharedDownloadGate.claimToken("device", next) == claimToken
                ) {
                    activeJobs[next] = launched
                } else {
                    launched.cancel()
                }
            }
        }
    }

    /**
     * Runner for a user-requested download mint, with the same
     * fire-and-forget failure reporter Play uses. Before this both
     * download doors built a bare RecipeRunner(): every download
     * mint/probe failure was invisible to server ranking, so a copy
     * that could never download kept its rank. Reporter wiring
     * failure (no server configured) must never break the download
     * itself — fall back to a bare runner, exactly as before.
     */
    private suspend fun recipeRunner(): RecipeRunner {
        val appContext = applicationContext
        val reporter = runCatching {
            RecipeReporter(
                api = apiProvider.current(),
                scope = appScope,
                deviceId = DeviceIdentity.recipeReportDeviceId(appContext),
                appVersion = Brand.versionCode.toString(),
                deviceToken = { DeviceIdentity.recipeReportToken(appContext) },
            )
        }.getOrNull()
        return RecipeRunner(reporter = reporter)
    }

    private suspend fun download(
        id: String,
        // 3941 flaw 2: one cross-protocol conversion per drive — the
        // converted drive passes false so hls<->progressive can
        // never ping-pong when both mints are dead.
        allowCrossProtocol: Boolean = true,
    ): Unit = withContext(Dispatchers.IO) {
        val first = repo.entity(id) ?: return@withContext
        if (first.state != DeviceDownloadState.QUEUED) return@withContext
        // Generation captured once for this drive: every mark and
        // journal save below carries it, so a pause followed by a
        // resume hands the row to the new drive and this drive's
        // late writes are refused instead of contradicting it.
        val generation = repo.driveGeneration(id)
        // Header identity bound to this download id, not merely
        // to its URL: the persisted row headers are this copy's.
        if (!first.url.startsWith("recipe://")) {
            UrlHeaderRegistry.shared.registerForDownload(id, first.url, first.httpHeaders)
        }
        // Host stamp (28 Dec 2026): a started download is a tested
        // attempt on the row's host in the host-test report.
        DiagnosticsBus.recordAction(
            DiagnosticsType.DOWNLOAD, "download start",
            "bytes=${first.bytesDownloaded} total=${first.bytesTotal}",
            title = first.title,
            host = first.hostName,
        )

        // Smart downloader (8 Dec 2026): adopt bytes the viewer already
        // watched before any network fetch — a fresh download reuses the
        // cache prefix and only Range-fetches the rest. Only when nothing
        // is already on disk and no segment journal owns this id: a
        // journal's ranges describe bytes the segmented path already owns,
        // and adopting under it would orphan the seeded file.
        if (first.bytesDownloaded == 0L && repo.loadSegmentJournal(id) == null) {
            adoptWatchedBytes(id, first)
        }
        // Re-read: the adoption above re-pointed the entry at the public
        // file with the prefix as its byte count, and the flow below
        // resumes from that (the segmented branch stays shut because the
        // count is no longer zero).
        var entry = repo.entity(id) ?: first
        if (entry.bytesDownloaded > 0L) {
            DiagnosticsBus.recordAction(
                DiagnosticsType.DOWNLOAD, "action download-resume",
                "resumeOffset=${entry.bytesDownloaded} bytesTotal=${entry.bytesTotal} " +
                    "copySame=${entry.copyId != null || entry.recipeId != null} " +
                    "copyKnown=${entry.copyId != null} recipeKnown=${entry.recipeId != null}",
                title = entry.title,
            )
        }

        // Data Saver mode (Dec 2026): Wi-Fi preference — a NEW download the
        // viewer asked for on mobile data while Wi-Fi-only is on does not
        // start; it waits in the deferred set until Wi-Fi arrives (or the
        // viewer taps "Download now"). The check lives here, at the moment
        // bytes would actually begin, so a network flip between the tap
        // and the start is honoured either way. A resume is never
        // deferred: bytes already on disk are not re-fetched, and the
        // 7 Dec 2026 resume rule says the gate is for new downloads.
        if (shouldDeferToWifi(entry)) {
            DiagnosticsBus.recordAction(
                DiagnosticsType.DOWNLOAD, "download waiting",
                "reason=wifi-only network=${connectivityProbe.current()} " +
                    "metered=${connectivityProbe.isMetered()} bytes=${entry.bytesDownloaded}",
                title = entry.title,
            )
            // Update the in-memory mirror at once — the DataStore
            // collector confirms it a moment later, but pump() must see
            // the deferral NOW or it re-picks this entry and loops.
            deferredIds = deferredIds + id
            serverSettingsRepository.deferDownload(id)
            return@withContext
        }

        // HLS-to-file (9 Dec 2026): a segmented playlist the viewer chose to "Save as
        // file" — the HLS-file transfer owns this row from here, never the segmented
        // or single path below (both assume one byte-range file, and neither can read
        // a playlist). The adoption above is a no-op for it (HLS never adopts watched
        // bytes) and the Wi-Fi deferral above already ran, so a new HLS-file download
        // on mobile data waits for Wi-Fi exactly like any other device file.
        if (entry.hlsFile) {
            downloadHlsFile(id, entry, allowCrossProtocol = allowCrossProtocol)
            return@withContext
        }
        // Recipe progressive: phone-mint fresh every drive/resume.
        // Wave-2: copies that already failed this download are
        // excluded; same-copy pin only stands for an untried copy.
        val recipePlan = RecipePlanCodec.decode(entry.recipePlanJson)?.let { raw ->
            downloadPlanForRowBand(
                downloadPlanExcludingFailed(
                    raw, entry.failedRecipeIds, entry.failedCopyIds,
                ) ?: raw,
                entry.band,
            )
        }
        if (recipePlan != null) {
            when (val attempt = recipeRunner().mintForDownload(
                recipePlan, "progressive",
                pinnedRecipeId = entry.recipeId, pinnedCopyId = entry.copyId,
            )) {
                is RecipeRunner.MintAttempt.Minted -> {
                    applyProgressiveMint(id, entry, attempt, recipePlan.band)
                }
                is RecipeRunner.MintAttempt.AllFailed -> {
                    // 3941 flaw 2: progressive mint dead at zero bytes
                    // but the plan carries the same band/language copy
                    // as HLS — convert the row and drive that instead
                    // of failing a download that could still land.
                    // Bytes > 0 (incl. adopted watched prefix) keep
                    // the honest failure: never swap a partial file.
                    val fallback = if (allowCrossProtocol) {
                        recipePlan.crossProtocolDownloadFallback(
                            "progressive", entry.bytesDownloaded,
                        )
                    } else null
                    if (fallback != null &&
                        repo.convertProtocolForFallback(id, fallback)
                    ) {
                        val fresh = repo.entity(id)
                        if (fresh != null) {
                            downloadHlsFile(id, fresh, allowCrossProtocol = false)
                            return@withContext
                        }
                    }
                    val mintKind = com.raddstream.app.player.recipe
                        .downloadErrorKindForMintFailures(
                            attempt.failures.map { it.failure })
                    runCatching {
                        Log.w(
                            "RaddDownload",
                            "mint failed kind=" + mintKind + " " +
                                mintFailureDiagnosticLine(
                                    attempt.failures.map { it.failure }),
                        )
                    }
                    repo.markFailed(id, entry.bytesDownloaded, entry.bytesTotal,
                        "Couldn't prepare this download. Please try again. (" +
                            attempt.failures.joinToString(";") {
                                it.failure.diagnosticSummary()
                            } + ")",
                        errorKind = mintKind, generation = generation)
                    return@withContext
                }
            }
        } else if (entry.url.startsWith("recipe://")) {
            repo.markFailed(id, entry.bytesDownloaded, entry.bytesTotal,
                "This download expired. Try again from the title page.",
                errorKind = DeviceDownloadErrorKind.PREPARE_FAILED,
                generation = generation)
            return@withContext
        }

        // Recipe mint updated the ledger URL/headers; the local
        // snapshot still names recipe:// — refresh or the segmented
        // probe fetches the placeholder and never segments.
        entry = repo.entity(id) ?: entry
        // R3: a file big enough to split goes segmented —
        // parallel Range segments with a per-segment resume journal. A host
        // that will not do Range falls back to the single connection below.
        // A single-connection resume offset (bytes already in the public
        // file, no journal) stays single: segmenting would throw the
        // head-start away and re-download from zero into a temp file.
        //
        // Resume rule (7 Dec 2026, build 2815 regression): a journal is
        // resume proof. A download that was already segmented resumes
        // segmented from the journal's own plan, whatever the network gate
        // says now — re-evaluating the gate on resume threw 837 MB away
        // when the network class flipped between the pause and the resume,
        // because the single path then found no bytes in the (never-created)
        // public file and restarted from zero. The gate is for NEW
        // downloads, not for abandoning bytes already on disk.
        val storedJournal = repo.loadSegmentJournal(id)
        val journal = storedJournal
            ?.takeIf {
                it.matchesCopy(entry.copyId, entry.bytesTotal) && it.segments.isNotEmpty()
            }
        // The segmented attempt, when one runs, reports whether the upstream
        // supports Range. A fallback on a resume is the 2817 defect: the copy
        // ignores Range, so the single connection would restart from zero.
        // Try a resumable runner-up first; only when none exists does the
        // download restart, honestly, from zero (see downloadSingle).
        var fellBack = false
        if (journal != null) {
            when (downloadSegmented(id, entry, partsBudget(), allowCrossProtocol, generation = generation)) {
                SegmentedOutcome.FallbackToSingle -> fellBack = true
                else -> return@withContext
            }
        } else {
            // A journal for a different total describes bytes of a file that
            // no longer exists — drop it so it can never seed a resume.
            if (storedJournal != null) repo.clearSegmentJournal(id, generation = generation)
            // Segmented after probe: recipe rows enqueue with an
            // approximate/unknown total (totalFrozen=false), which
            // used to bar segmentation forever and leave one slow
            // connection. Probe first (1 byte), adopt the proven
            // total, then plan ranges against truth. A frozen exact
            // total that disagrees with the probe is the honest
            // mismatch failure, exactly as the engine judged it.
            if (entry.bytesDownloaded == 0L) {
                val probe = try {
                    OkHttpSegmentFetcher(
                        client,
                        callTracker = { call, active -> trackCall(id, call, active) },
                        headers = progressiveDownloadHeaders(
                            entry.httpHeaders,
                            UrlHeaderRegistry.shared.resolveForDownload(id, entry.url),
                            entry.url,
                        ),
                        downloadId = id,
                    ).probe(entry.url, entry.httpValidator())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
                if (probe != null) {
                    // Persist the validator this copy answered
                    // with, bound to this row, before bytes move:
                    // the segmented journal and any later resume
                    // then prove they continue the same file.
                    repo.recordValidator(id, probe.validator, generation)
                    entry = repo.entity(id) ?: entry
                    when (segmentedProbeDecision(
                        probe.rangeSupported, probe.totalBytes,
                        entry.bytesTotal, entry.totalFrozen, entry.bytesDownloaded,
                    )) {
                        SegmentedProbeDecision.SEGMENTED -> {
                            // 3956: the proven total may be far larger
                            // than the descriptor the enqueue space
                            // check judged. Refuse honestly before
                            // preallocating, never ENOSPC mid-merge.
                            val room = repo.spaceVerdictForProvenTotal(
                                probe.totalBytes, entry.bytesDownloaded,
                            )
                            if (room is DeviceFileSpaceVerdict.NotEnough) {
                                DiagnosticsBus.recordAction(
                                    DiagnosticsType.DOWNLOAD, "download waiting",
                                    "reason=storage neededBytes=${room.neededBytes} freeBytes=${room.freeBytes}",
                                    title = entry.title,
                                )
                                repo.markFailed(
                                    id, 0L, probe.totalBytes,
                                    "Not enough space. This needs ${formatBytes(room.neededBytes)}, " +
                                        "you have ${formatBytes(room.freeBytes)} free.",
                                    errorKind = DeviceDownloadErrorKind.SAVE_FAILED,
                                    generation = generation,
                                )
                                repo.entity(id)?.let { notifyFailed(it, 0L, probe.totalBytes) }
                                return@withContext
                            }
                            repo.adoptProvenTotal(id, probe.totalBytes)
                            val fresh = (repo.entity(id) ?: entry)
                                .copy(bytesTotal = probe.totalBytes, totalFrozen = true, totalApprox = false)
                            entry = fresh
                            // Speed-max: start at the full parts budget
                            // (8 for a lone title) instead of ramping
                            // 4 -> 6 -> 8 over ~4 s; a host that
                            // refuses parallel Range falls back to
                            // single, and a 429 halves workers at
                            // once. segmentCountFor still gates tiny
                            // files to one connection.
                            val segments = if (
                                segmentCountFor(
                                    ConnectivityProbe.current(this@DownloadService),
                                    connectivityProbe.isMetered(),
                                    probe.totalBytes,
                                ) <= 1
                            ) {
                                1
                            } else {
                                partsBudget()
                            }
                            // Lane B speed: hand the probe just taken
                            // to the engine; it used to probe the same
                            // URL again serially before the first byte.
                            when (downloadSegmented(id, fresh, segments, allowCrossProtocol, generation = generation, preProbed = probe)) {
                                SegmentedOutcome.FallbackToSingle -> fellBack = true
                                else -> return@withContext
                            }
                        }
                        SegmentedProbeDecision.TOTAL_MISMATCH -> {
                            when (downloadSegmented(id, entry, partsBudget(), allowCrossProtocol, generation = generation)) {
                                SegmentedOutcome.FallbackToSingle -> fellBack = true
                                else -> return@withContext
                            }
                        }
                        SegmentedProbeDecision.SINGLE -> Unit
                    }
                }
            }
        }
        if (fellBack) {
            val current = repo.entity(id) ?: entry
            if (current.bytesDownloaded > 0 && current.backupHandles.isNotEmpty() &&
                repo.switchToResumableBackup(id)
            ) {
                // The entry now names a resumable copy at zero bytes; run the
                // download again on it. Bounded: each switch consumes a backup.
                download(id)
                return@withContext
            }
            seedSingleFromJournal(id, current)
        }
        if (!fellBack) {
            // Lane 3 (7 Dec 2026): the resume the fallback never sees. A
            // resume with bytes and no journal runs no segmented attempt,
            // so fellBack stays false and the switch above never fires —
            // the row restarts from zero on a copy that ignores Range
            // (the 2820 device proof: 623 MB → 40 MB, 1.1 GB → 23 MB).
            // Resolve the current copy once; a proven non-resumable one
            // yields to a resumable runner-up, and the download re-runs
            // on it. A resumable current copy falls through to the
            // single path, which Range-continues from the same bytes.
            val current = repo.entity(id) ?: entry
            if (shouldAttemptResumeSwitch(fellBack, current.bytesDownloaded, current.backupHandles) &&
                repo.switchIfCurrentNotResumable(id)
            ) {
                download(id)
                return@withContext
            }
        }
        // Re-read: a seed above re-pointed the entry at the public file with
        // the prefix as its byte count, and downloadSingle resumes from that.
        downloadSingle(id, repo.entity(id) ?: entry, allowCrossProtocol = allowCrossProtocol, generation = generation)
    }

    /**
     * HLS-to-file (9 Dec 2026): save a segmented playlist as a real public file. The
     * transfer ([HlsFileDownloader]) fetches the playlist through our own download
     * redirector, follows it to the highest-bandwidth variant, decrypts AES-128 in
     * transit, and concatenates the segments into Movies/RaddStream. Progress is
     * segment-based (the playlist names no size): the service reports a running
     * estimate — bytes-so-far × total segments ÷ segments done — so the Detail lane,
     * the Downloads row and the notification all show real progress, never a stuck 0%.
     *
     * Resume is by playlist signature + segment index + file length: the checkpoint is
     * saved after every segment, so a pause, kill, or reboot continues from the next
     * un-fetched segment. A playlist that changed underneath (new signature) restarts
     * from zero — once, via [allowRestart] — never by appending foreign bytes.
     */
    /**
     * Apply a winning progressive mint to the row: copy-lock restart
     * when the winner is a different copy than the saved bytes,
     * then persist URL/headers/size truth. Returns the fresh row
     * with [DeviceDownloadEntity.bytesDownloaded] naming the bytes
     * that survive the mint (0 after a copy-lock restart, the
     * caller's authoritative count otherwise), or null when the
     * row is gone. Shared by the drive-start mint in [download]
     * and the in-drive re-mint after a 403/404/410.
     */
    private fun applyProgressiveMint(
        id: String,
        entry: DeviceDownloadEntity,
        attempt: RecipeRunner.MintAttempt.Minted,
        planBand: String?,
    ): DeviceDownloadEntity? {
        val winner = attempt.minted.recipe
        // APK4673: size truth per picked band — copy/top-band
        // size is never this band's exact gate.
        val mintSize = mintDownloadSize(
            winner, entry.band ?: planBand,
        )
        var restarted = false
        if (resumeMustRestartForCopy(
                entry.copyId, winner.copyId, entry.bytesDownloaded,
                entry.exactTotalBytes,
                mintSize?.takeIf { it.exact }?.bytes,
                entry.recipeId, winner.recipeId,
            )
        ) {
            // Different copy + bytes: restart 0, never append.
            repo.entity(id)?.let { repo.deleteOutput(it) }
            clearSegmentState(id)
            repo.resetResume(id, clearCopyIdentity = true)
            restarted = true
        }
        repo.updateRecipeMint(
            id, attempt.minted.fileUrl, attempt.minted.headers, winner.host,
            copyId = winner.copyId, recipeId = winner.recipeId,
            sizeBytes = mintSize?.bytes,
            sizeExact = mintSize?.exact == true,
            mintedBand = actualMintedDownloadBand(
                winner, entry.band ?: planBand,
            ),
        )
        com.raddstream.app.http.UrlHeaderRegistry.shared.registerForDownload(
            id, attempt.minted.fileUrl, attempt.minted.headers,
        )
        return repo.entity(id)?.copy(
            bytesDownloaded = if (restarted) 0L else entry.bytesDownloaded,
        )
    }

    /**
     * In-drive re-mint for a progressive drive whose signed URL
     * died (403/404/410, or a mid-body drop): mint a FRESH URL for
     * the same pinned copy/recipe — recipe rows re-mint on the
     * phone, server rows re-resolve the same handle — so the
     * caller Range-resumes from the checkpoint bytes instead of
     * retrying the dead URL or failing the row. Works at zero
     * bytes for recipe rows (a dead first fetch re-mints too);
     * the server re-resolve still needs bytes worth keeping.
     * Null when no fresh URL could be minted.
     */
    private suspend fun remintProgressiveInDrive(
        id: String,
        entry: DeviceDownloadEntity,
        downloaded: Long,
        total: Long,
    ): DeviceDownloadEntity? {
        // The ledger must name the checkpoint bytes before the
        // copy-lock / same-file proofs judge them.
        if (downloaded > 0L) repo.markProgress(id, downloaded, total)
        val current = repo.entity(id) ?: return null
        if (current.state == DeviceDownloadState.PAUSED ||
            current.state == DeviceDownloadState.READY
        ) return null
        val plan = RecipePlanCodec.decode(current.recipePlanJson)?.let { raw ->
            downloadPlanForRowBand(
                downloadPlanExcludingFailed(
                    raw, current.failedRecipeIds, current.failedCopyIds,
                ) ?: raw,
                current.band,
            )
        } ?: return if (downloaded > 0L && repo.reMintSameHandle(id)) {
            repo.entity(id)?.copy(bytesDownloaded = downloaded)
        } else {
            null
        }
        val attempt = recipeRunner().mintForDownload(
            plan, "progressive",
            pinnedRecipeId = current.recipeId, pinnedCopyId = current.copyId,
        )
        val minted = attempt as? RecipeRunner.MintAttempt.Minted ?: return null
        return applyProgressiveMint(
            id, current.copy(bytesDownloaded = downloaded), minted, plan.band,
        )
    }

    /**
     * Stall/403/expired-link transfer fallback: a drive that
     * failed early (low bytes) on host-refused/transfer-stall —
     * or on a dead link (404/410) whose in-drive re-mint already
     * failed or was exhausted — switches to the same
     * band/language copy in the other protocol instead of dying
     * on the stalled/dead host. One conversion per drive (allow
     * flag). Returns true when the fallback drive ran.
     */
    private suspend fun tryTransferFallback(
        id: String,
        currentProtocol: String,
        bytesDownloaded: Long,
        errorKind: String?,
        allowCrossProtocol: Boolean,
    ): Boolean {
        if (!shouldCrossProtocolFallback(errorKind, bytesDownloaded, allowCrossProtocol)) {
            return false
        }
        val current = repo.entity(id) ?: return false
        if (current.state == DeviceDownloadState.PAUSED ||
            current.state == DeviceDownloadState.READY
        ) return false
        val rawPlan = RecipePlanCodec.decode(current.recipePlanJson) ?: return false
        // The failed shape's copy is excluded from the other shape
        // too when it is the same copy; a different copy may land.
        val plan = downloadPlanForRowBand(
            downloadPlanExcludingFailed(
                rawPlan,
                current.failedRecipeIds.orEmpty() + listOfNotNull(current.recipeId),
                current.failedCopyIds.orEmpty() + listOfNotNull(current.copyId),
            ) ?: rawPlan,
            current.band,
        )
        val fallback = plan.crossProtocolDownloadFallback(
            currentProtocol, bytesDownloaded,
        ) ?: return false
        // Convert BEFORE discarding anything: a refused conversion
        // (direct row, state moved, bytes over the ceiling in the
        // ledger) must leave the checkpoint bytes exactly as they
        // were for the honest failure / Resume that follows.
        if (!repo.convertProtocolForFallback(id, fallback)) return false
        // Conversion landed: discard the low-byte partial of the
        // dead shape (the captured row still names its files).
        repo.deleteOutput(current)
        deleteSegmentTemp(id)
        val fresh = repo.entity(id) ?: return false
        if (fallback.toHlsFile) {
            downloadHlsFile(id, fresh, allowCrossProtocol = false)
        } else {
            download(id, allowCrossProtocol = false)
        }
        return true
    }

    private suspend fun downloadHlsFile(
        id: String,
        entry: DeviceDownloadEntity,
        allowRestart: Boolean = true,
        // 3941 flaw 2: see download() — one conversion per drive.
        allowCrossProtocol: Boolean = true,
        // 3956: bounded in-drive transient retries (fresh mint +
        // checkpoint resume) before the row fails and burns an attempt.
        driveRetriesUsed: Int = 0,
        generation: Long? = null,
    ): Unit = withContext(Dispatchers.IO) {
        val gen = generation ?: repo.driveGeneration(id)
        var downloaded = entry.bytesDownloaded.coerceAtLeast(0L)
        var target: OutputTarget? = null
        var output: OutputStream? = null
        // 3902: the checkpoint's video byte count is the resume
        // authority — the ledger row may include sidecar bytes.
        downloaded = repo.loadHlsFileCheckpoint(id)?.downloadedBytes ?: downloaded
        var written = downloaded
        var lastRecorded = downloaded
        val sidecarOutputs = ArrayList<SidecarOutput>()
        // Local HLS package mode is the default shape now: segment
        // files + local playlists in hls-pkg-<id>, never one merged
        // file. The one exception is a legacy merged partial whose
        // checkpoint bytes are already on disk as a merged file —
        // it finishes merged (no bytes thrown away) and is
        // wrap-repaired into a package at completion.
        val packageDir = File(
            appPrivateFile("package").parentFile,
            hlsPackageDirName(id),
        )
        val packageSink = FileHlsPackageSink(packageDir)
        var packageMode = true
        try {
            target = prepareOutput(entry)
            val onDisk = outputLength(target)
            val legacyMergedPartial = downloaded > 0 &&
                !isHlsPackageUri(entry.localUri) &&
                onDisk == downloaded
            packageMode = !legacyMergedPartial
            if (packageMode) {
                if (downloaded == 0L) {
                    // Fresh package drive: a stale package or merged
                    // partial from an earlier copy must not leak
                    // segment files into this copy's playlist.
                    packageDir.deleteRecursively()
                    if (!isHlsPackageUri(entry.localUri)) {
                        repo.deleteOutput(entry.copy(sidecarUris = emptyList()))
                        // prepareOutput may have created an empty
                        // .part for a row with no stored URI yet.
                        target.uri.path?.let { path ->
                            partSiblingPaths(path).forEach { sibling ->
                                runCatching { File(sibling).delete() }
                            }
                        }
                    }
                }
                packageDir.mkdirs()
                target = OutputTarget(
                    Uri.fromFile(File(packageDir, HLS_PACKAGE_MASTER)), false,
                )
                repo.setOutputUri(id, target.uri.toString())
                repo.updateHlsFileContainer(id, entry.fileName, HLS_PACKAGE_MIME)
            } else {
                repo.setOutputUri(id, target.uri.toString())
            }
            // A resume is only safe when the stored offset is the destination's EXACT
            // length — the same rule as the single path, without its total-based half
            // (an HLS-file total is an estimate, so "downloaded >= total" proves
            // nothing here). A mismatch restarts from zero, honestly.
            // Package resumes are judged by the downloader against
            // the segment files the checkpoint names.
            if (!packageMode && downloaded > 0 && onDisk >= 0 && onDisk != downloaded) {
                repo.resetResume(id)
                downloaded = 0L
                written = 0L
                lastRecorded = 0L
            }
            // Preflight before append: the destination opens lazily
            // on the first appended segment, AFTER the mint and the
            // downloader's playlist preflight (live/empty/rendition
            // refusals, checkpoint identity). A refused drive never
            // opens — let alone truncates — the partial a resume
            // checkpoint names. Append mode is decided by the
            // checkpoint offset judged above, not by later writes.
            val resumeAppend = downloaded > 0
            val sinkTarget = target
            val sink = object : HlsFileSink {
                override fun length(): Long = written
                override fun append(bytes: ByteArray) {
                    check(!packageMode) { "package mode writes segment files" }
                    val out = output ?: openOutput(sinkTarget.uri, resumeAppend)
                        .also { output = it }
                    out.write(bytes)
                    written += bytes.size
                }
            }
            // Recipe-first: phone-mint fresh at start/resume; persisted
            // url is recipe:// placeholder. No server redirector/proxy.
            var playlistUrl = entry.url
            var playlistHeaders = entry.httpHeaders
            // Variant choice must follow the mint, not the stale
            // pre-mint row snapshot: a step-down winner stamps
            // the row with its proven band, and the downloader
            // picking by entry.band would fetch a taller variant
            // than the label/size claim (or refuse a master when
            // the row band is null but the mint proved a tier).
            var downloadBand = entry.band
            // Saver band fallback from the minted recipe's
            // band_map KEY (picked category), never its value.
            var mintedSaverBand: String? = null
            // Lane 6: identity the checkpoint bytes must belong to;
            // the mint winner replaces the row's name when it lands.
            var checkpointIdentity = hlsCheckpointIdentity(
                entry.copyId, entry.recipeId, entry.handle,
            )
            val recipePlan = RecipePlanCodec.decode(entry.recipePlanJson)?.let { raw ->
                downloadPlanForRowBand(
                    downloadPlanExcludingFailed(
                        raw, entry.failedRecipeIds, entry.failedCopyIds,
                    ) ?: raw,
                    entry.band,
                )
            }
            if (recipePlan != null) {
                when (val attempt = recipeRunner().mintForDownload(
                    recipePlan, "hls",
                    pinnedRecipeId = entry.recipeId, pinnedCopyId = entry.copyId,
                )) {
                    is RecipeRunner.MintAttempt.Minted -> {
                        val winner = attempt.minted.recipe
                        // APK4673: size truth per picked band — copy/top-band
                        // size is never this band's exact gate.
                        val mintSize = mintDownloadSize(
                            winner, entry.band ?: recipePlan.band,
                        )
                        if (resumeMustRestartForCopy(
                                entry.copyId, winner.copyId, written,
                                entry.exactTotalBytes,
                                mintSize?.takeIf { it.exact }?.bytes,
                                entry.recipeId, winner.recipeId,
                            )
                        ) {
                            closeQuietly(output); output = null
                            sidecarOutputs.forEach { closeQuietly(it.stream) }
                            repo.entity(id)?.let { repo.deleteOutput(it) }
                            repo.resetResume(id, clearCopyIdentity = true)
                            val fresh = repo.entity(id) ?: return@withContext
                            downloadHlsFile(
                                id, fresh, allowRestart = false,
                                allowCrossProtocol = allowCrossProtocol,
                            )
                            return@withContext
                        }
                        playlistUrl = attempt.minted.fileUrl
                        playlistHeaders = attempt.minted.headers
                        // Band-map key first; else minted band
                        // (no proven band_map = saver band null
                        // = master refused forever, vidrock_dl).
                        mintedSaverBand = saverBandFromBandMap(winner)
                            ?: attempt.minted.band
                        checkpointIdentity = hlsCheckpointIdentity(
                            winner.copyId, winner.recipeId, entry.handle,
                        )
                        val mintedBand = actualMintedDownloadBand(
                            winner, entry.band ?: recipePlan.band,
                        )
                        downloadBand = mintedBand ?: entry.band
                        repo.updateRecipeMint(
                            id, playlistUrl, playlistHeaders, winner.host,
                            copyId = winner.copyId, recipeId = winner.recipeId,
                            sizeBytes = mintSize?.bytes,
                            sizeExact = mintSize?.exact == true,
                            mintedBand = mintedBand,
                        )
                        // Id-bind the mint like the progressive
                        // path: the unbound registry is
                        // last-writer-wins when two HLS downloads
                        // mint the same playlist URL.
                        UrlHeaderRegistry.shared.registerForDownload(
                            id, playlistUrl, playlistHeaders,
                        )
                    }
                    is RecipeRunner.MintAttempt.AllFailed -> {
                        // 3941 flaw 2: HLS mint dead at zero bytes but
                        // the plan carries the same band/language copy
                        // as a progressive file — convert and drive
                        // that. Written/checkpoint bytes > 0 keep the
                        // honest failure below.
                        val fallback = if (allowCrossProtocol) {
                            recipePlan.crossProtocolDownloadFallback("hls", written)
                        } else null
                        if (fallback != null) {
                            // Convert BEFORE discarding anything, as
                            // tryTransferFallback does: a refused
                            // conversion must leave the HLS partial
                            // and checkpoint for honest failure/Resume.
                            val beforeConvert = repo.entity(id)
                            if (repo.convertProtocolForFallback(id, fallback)) {
                                closeQuietly(output)
                                output = null
                                beforeConvert?.let { repo.deleteOutput(it) }
                                download(id, allowCrossProtocol = false)
                                return@withContext
                            }
                        }
                        val mintKind = com.raddstream.app.player.recipe
                            .downloadErrorKindForMintFailures(
                                attempt.failures.map { it.failure })
                        runCatching {
                            Log.w(
                                "RaddDownload",
                                "mint failed kind=" + mintKind + " " +
                                    mintFailureDiagnosticLine(
                                        attempt.failures.map { it.failure }),
                            )
                        }
                        repo.markFailed(
                            id, written, 0L,
                            "Couldn't prepare this download. Please try again. (" +
                                attempt.failures.joinToString(";") {
                                    it.failure.diagnosticSummary()
                                } + ")",
                            errorKind = mintKind,
                        )
                        repo.entity(id)?.let { notifyFailed(it, written, 0L) }
                        return@withContext
                    }
                }
            } else if (entry.url.startsWith("recipe://")) {
                repo.markFailed(
                    id, written, 0L,
                    "This download expired. Try again from the title page.",
                    errorKind = DeviceDownloadErrorKind.PREPARE_FAILED,
                )
                repo.entity(id)?.let { notifyFailed(it, written, 0L) }
                return@withContext
            }
            // Lane 6 copy-lock: the structural playlist signature
            // alone cannot prove checkpoint bytes are this copy's
            // (same-shape copies share it). A checkpoint stamped
            // for another identity — or a legacy unstamped one
            // under a drive now naming a copy/recipe — restarts
            // from zero once instead of splicing segment tails.
            val storedCheckpoint = repo.loadHlsFileCheckpoint(id)
            if (!hlsCheckpointMayResume(storedCheckpoint, checkpointIdentity)) {
                closeQuietly(output); output = null
                sidecarOutputs.forEach { closeQuietly(it.stream) }
                repo.entity(id)?.let { repo.deleteOutput(it) }
                repo.resetResume(id, clearCopyIdentity = true)
                val fresh = repo.entity(id) ?: return@withContext
                downloadHlsFile(
                    id, fresh, allowRestart = false,
                    allowCrossProtocol = allowCrossProtocol,
                )
                return@withContext
            }
            // Id-bind the row identity too (direct rows and
            // recursive drives that bypass download()): every
            // leg below resolves through this id only.
            UrlHeaderRegistry.shared.registerForDownload(
                id, playlistUrl, playlistHeaders,
            )
            val downloader = HlsFileDownloader(
                OkHttpHlsFileFetcher(id),
                // Per-leg identity, own download only: the
                // id-bound map first, gated playlist identity
                // second, never the shared registry's same-host
                // guess. Cross-host segment/key legs keep
                // Referer/UA/Origin and drop Cookie/Authorization.
                HlsFileHeadersProvider { url ->
                    com.raddstream.app.http.MediaHeaderResolver
                        .resolveForDownload(
                            url, playlistUrl, playlistHeaders,
                            registered = UrlHeaderRegistry.shared
                                .resolveForDownload(id, url),
                        )
                },
                segmentWindow = DownloadConcurrency.hlsWindowPerTitle(parallelLimit),
                availableBytes = {
                    runCatching {
                        StatFs((getExternalFilesDir(null) ?: filesDir).absolutePath)
                            .availableBytes
                    }.getOrNull()
                },
            )
            // 3956 speed: progress fires per 64 KB chunk from up to 6
            // fetchers, under the downloader's progress lock. Doing a
            // prefs write + ledger emit + notification IPC on every
            // chunk stalls every fetcher behind that lock. Checkpoint
            // only when a segment actually appended (its index/bytes
            // changed); paint at most every NOTIFY_INTERVAL_MS, like
            // the single/segmented paths already do.
            var lastProgressPaintMs = 0L
            var lastDebugProgressMs = 0L
            var lastCheckpointIndex = -1
            var lastCheckpointBytes = -1L
            val outcome = downloader.download(
                playlistUrl = playlistUrl,
                sink = sink,
                resume = storedCheckpoint,
                // Null row+plan band must not refuse forever:
                // variantForBand(text, null) is null by design,
                // so fall back to the minted band_map key.
                band = resolveSaverBand(downloadBand, recipePlan?.band, mintedSaverBand),
                initialEstimatedTotalBytes = entry.bytesTotal.takeIf { it > written },
                sidecarStem = entry.fileName.substringBeforeLast('.', entry.fileName),
                selectedAudioLanguage = entry.selectedAudioLanguage,
                selectedSubtitleLanguage = entry.selectedSubtitleLanguage,
                packageSink = if (packageMode) packageSink else null,
                sidecarProvider = if (packageMode) null else HlsSidecarSinkProvider { fileName, mimeType ->
                    // A retry redoes sidecars from zero: drop the
                    // previous attempt's files first, never duplicate.
                    if (sidecarOutputs.isEmpty()) {
                        repo.entity(id)?.let { current ->
                            if (current.sidecarUris.isNotEmpty()) {
                                repo.deleteOutput(current.copy(localUri = null))
                                repo.updateSidecars(id, emptyList(), emptyList())
                            }
                        }
                    }
                    val sidecarTarget = prepareSidecarOutput(fileName, mimeType)
                    val stream = openOutput(sidecarTarget.uri, append = false)
                    sidecarOutputs += SidecarOutput(sidecarTarget, stream, fileName, mimeType)
                    repo.updateSidecars(
                        id,
                        sidecarOutputs.map { it.fileName },
                        sidecarOutputs.map { it.target.uri.toString() },
                    )
                    var sidecarWritten = 0L
                    object : HlsFileSink {
                        override fun length(): Long = sidecarWritten
                        override fun append(bytes: ByteArray) {
                            stream.write(bytes)
                            sidecarWritten += bytes.size
                        }
                    }
                },
                onProgress = { progress ->
                    written = progress.videoBytesDownloaded
                    if (progress.nextSegmentIndex != lastCheckpointIndex ||
                        progress.videoBytesDownloaded != lastCheckpointBytes
                    ) {
                        lastCheckpointIndex = progress.nextSegmentIndex
                        lastCheckpointBytes = progress.videoBytesDownloaded
                        repo.saveHlsFileCheckpoint(
                            id,
                            HlsFileCheckpoint(
                                progress.signature,
                                progress.nextSegmentIndex,
                                progress.videoBytesDownloaded,
                                checkpointIdentity,
                            ),
                        )
                    }
                    val delta = progress.bytesDownloaded - lastRecorded
                    if (delta > 0L) {
                        dataUsageTracker.recordDownloaded(delta)
                        lastRecorded = progress.bytesDownloaded
                    }
                    val nowMs = SystemClock.elapsedRealtime()
                    val segmentAppended = progress.inFlightBytes == 0L
                    if (segmentAppended || nowMs - lastProgressPaintMs >= NOTIFY_INTERVAL_MS) {
                        lastProgressPaintMs = nowMs
                        val total = progress.estimatedTotalBytes ?: 0L
                        // Ledger/notification claim durable bytes
                        // only: in-flight window bytes are re-fetched
                        // on pause, so counting them regressed the
                        // row on Resume (71 MB -> 61 MB).
                        val durable = (progress.bytesDownloaded -
                            progress.inFlightBytes).coerceAtLeast(0L)
                        repo.markProgress(
                            id, durable, total,
                            totalExact = progress.totalExact,
                        )
                        notifyProgress(id, entry, durable, total)
                        if (nowMs - lastDebugProgressMs >= 5_000L) {
                            lastDebugProgressMs = nowMs
                            DiagnosticsBus.recordAction(
                                DiagnosticsType.DOWNLOAD, "download bytes",
                                "kind=hls bytes=$durable total=$total " +
                                    "inFlight=${progress.inFlightBytes} " +
                                    "segment=${progress.nextSegmentIndex}",
                                title = entry.title,
                                host = entry.hostName,
                            )
                        }
                    }
                },
            )
            when (outcome) {
                is HlsFileOutcome.Complete -> {
                    // APK4643: all bytes here — row reads Finishing
                    // through sync/probe/rename, never stuck 99%.
                    repo.markProgress(
                        id, outcome.bytesDownloaded, outcome.bytesDownloaded,
                        totalExact = true,
                    )
                    notifyProgress(id, entry, outcome.bytesDownloaded, outcome.bytesDownloaded)
                    if (packageMode) {
                        // Package completion proof replaces the
                        // merged-file container/extractor gates:
                        // master + media playlists parse, every
                        // referenced segment/init/key file exists
                        // non-empty, nothing references the network.
                        // Segment bytes were sniffed before writing.
                        val problems = packageSink.validate()
                        val packageTotal = packageSink.totalBytes()
                        if (problems.isNotEmpty() ||
                            packageTotal < outcome.bytesDownloaded
                        ) {
                            markPartialKeepBytes(
                                id, written, written,
                                "Saved download could not be checked. Tap Continue to try again.",
                                DeviceDownloadErrorKind.INCOMPLETE_FILE,
                            )
                            return@withContext
                        }
                        // Renditions live in the master playlist;
                        // no merged sidecar files to stage.
                        repo.updateSidecars(id, emptyList(), emptyList())
                        repo.updateHlsFileContainer(
                            id, entry.fileName, HLS_PACKAGE_MIME,
                        )
                        // Actual package bytes (segments + inits +
                        // keys + playlists): exact final size.
                        repo.markReady(
                            id, packageTotal, packageTotal,
                            target.uri.toString(),
                        )
                        repo.clearHlsFileCheckpoint(id)
                        dataUsageTracker.flush()
                        serverSettingsRepository.clearDownloadDeferral(id)
                        notifyCompleted(entry)
                        return@withContext
                    }
                    // Lane 5: durable before the playable gates and
                    // the READY stamp judge these bytes.
                    syncOutput(output)
                    output?.close()
                    output = null
                    sidecarOutputs.forEach {
                        runCatching { syncOutput(it.stream) }
                        closeQuietly(it.stream)
                    }
                    val proven = provenContainer(readHeadBytes(target.uri))
                    if (proven == null) {
                        markPartialKeepBytes(
                            id, written, written,
                            "Saved file could not be checked. Tap Continue to try again.",
                            DeviceDownloadErrorKind.INCOMPLETE_FILE,
                        )
                        return@withContext
                    }
                    if (savedLengthMismatch(outputLength(target), written)) {
                        markPartialKeepBytes(
                            id, written, written,
                            "Saved file is ${outputLength(target)} of $written bytes. Saved part is safe; tap Continue to try again.",
                            DeviceDownloadErrorKind.SAVE_FAILED,
                        )
                        return@withContext
                    }
                    if (!extractorProvesPlayable(target.uri)) {
                        markPartialKeepBytes(
                            id, written, written,
                            "Saved file could not be checked. Tap Continue to try again.",
                            DeviceDownloadErrorKind.INCOMPLETE_FILE,
                        )
                        return@withContext
                    }
                    val renamed = renameToProvenContainer(id, entry, target)
                    if (renamed == null) {
                        markPartialKeepBytes(
                            id, written, written,
                            repo.entity(id)?.renameWarning
                                ?: "Download could not be saved the right way. Saved part is safe; tap Continue to try again.",
                            DeviceDownloadErrorKind.SAVE_FAILED,
                        )
                        return@withContext
                    }
                    val (finalUri, finalMime) = renamed
                    // F3: publish sidecar .part files beside the
                    // proven video. Best-effort (lane C): a
                    // subtitle file that cannot publish never
                    // blocks a proven video from READY.
                    val publishedSidecars = sidecarOutputs.map { sidecar ->
                        runCatching { publishSidecar(sidecar.target) }
                            .getOrDefault(sidecar.target.uri)
                    }
                    sidecarOutputs.forEachIndexed { index, sidecar ->
                        runCatching {
                            finalizeOutput(publishedSidecars[index], sidecar.mimeType)
                        }
                    }
                    if (!finalizeOutput(finalUri, finalMime)) {
                        markPartialKeepBytes(
                            id, written, written,
                            "The download could not be saved. Saved part is safe; tap Continue to try again.",
                            DeviceDownloadErrorKind.SAVE_FAILED,
                        )
                        return@withContext
                    }
                    repo.updateSidecars(
                        id,
                        outcome.sidecars.map { it.fileName },
                        publishedSidecars.map { it.toString() },
                    )
                    // Legacy merged partial finished merged: wrap
                    // it into a local HLS package now (byte-range
                    // playlist over the same bytes, no re-download)
                    // so READY always names a package. A wrap that
                    // cannot prove shape/duration keeps the merged
                    // READY exactly as before; migration retries.
                    val wrapped = if (finalUri.scheme == "file") {
                        repo.wrapLegacyMergedIntoPackage(
                            repo.entity(id) ?: entry,
                            File(requireNotNull(finalUri.path)),
                            outcome.sidecars.mapIndexedNotNull { index, sidecar ->
                                publishedSidecars.getOrNull(index)
                                    ?.takeIf { it.scheme == "file" }
                                    ?.path?.let { sidecar.fileName to File(it) }
                            },
                            DownloadMetadataSnapshotCodec.decode(entry.metadataJson)
                                ?.runtimeMinutes?.takeIf { it > 0 }
                                ?.times(60.0),
                        )
                    } else {
                        null
                    }
                    if (wrapped != null) {
                        repo.updateSidecars(id, emptyList(), emptyList())
                        repo.updateHlsFileContainer(
                            id, entry.fileName, HLS_PACKAGE_MIME,
                        )
                        repo.markReady(id, wrapped.second, wrapped.second, wrapped.first)
                    } else {
                        // Actual saved bytes (video + sidecars): exact final size.
                        repo.markReady(
                            id, outcome.bytesDownloaded, outcome.bytesDownloaded,
                            finalUri.toString(),
                        )
                    }
                    repo.clearHlsFileCheckpoint(id)
                    dataUsageTracker.flush()
                    serverSettingsRepository.clearDownloadDeferral(id)
                    notifyCompleted(entry)
                }
                HlsFileOutcome.StaleResume -> {
                    if (allowRestart) {
                        // The playlist changed underneath: restart once from zero. The
                        // fresh run opens the destination in "w" mode, truncating it.
                        repo.resetResume(id)
                        val fresh = repo.entity(id) ?: return@withContext
                        downloadHlsFile(id, fresh, allowRestart = false)
                    } else {
                        repo.markFailed(
                            id, written, 0L,
                            "This video changed while saving it. Try again.",
                            errorKind = DeviceDownloadErrorKind.TRANSFER_FAILED,
                        )
                        repo.entity(id)?.let { notifyFailed(it, written, 0L) }
                    }
                }
                is HlsFileOutcome.Refused -> {
                    closeQuietly(output); output = null
                    sidecarOutputs.forEach { closeQuietly(it.stream) }
                    if (hlsRefusedKeepsPartial(written)) {
                        // Refused on a resume (playlist turned live /
                        // empty / unsaveable under a checkpoint): the
                        // partial bytes and checkpoint are the
                        // viewer's download — keep both exactly as
                        // they are and paint PARTIAL, never delete
                        // the file and zero the row under them.
                        markPartialKeepBytes(
                            id, written, entry.bytesTotal,
                            outcome.reason, outcome.errorKind,
                        )
                    } else {
                        // Refused before any segment moved: nothing on disk is a download —
                        // drop the pending destination so no dangling row stays in
                        // Movies/RaddStream, and leave a clean FAILED row at 0 bytes.
                        repo.entity(id)?.let { repo.deleteOutput(it) }
                        repo.resetResume(id)
                        repo.markFailed(id, 0L, 0L, outcome.reason, errorKind = outcome.errorKind)
                        repo.entity(id)?.let { notifyFailed(it, 0L, 0L) }
                    }
                }
                is HlsFileOutcome.Failed -> {
                    val savedBytes0 = written
                    closeQuietly(output); output = null
                    sidecarOutputs.forEach { closeQuietly(it.stream) }
                    val currentRow = repo.entity(id)
                    // Dead link (404/410 playlist/segment): re-mint
                    // in-drive from the checkpoint FIRST — a fresh
                    // playlist URL resumes at the next segment and
                    // keeps every saved byte. Only a recipe row can
                    // mint fresh; without a plan this would retry
                    // the same dead URL, so it never runs. Bounded
                    // by the same in-drive retry budget; once spent,
                    // the cross-protocol switch below gets its turn.
                    if (currentRow != null &&
                        currentRow.state != DeviceDownloadState.PAUSED &&
                        shouldRemintDriveInPlace(
                            outcome.errorKind, driveRetriesUsed,
                            canRemint = recipePlan != null,
                        )
                    ) {
                        delay(SegmentedDownloader.defaultBackoffMs(driveRetriesUsed + 1, null))
                        downloadHlsFile(
                            id, currentRow,
                            allowRestart = allowRestart,
                            allowCrossProtocol = allowCrossProtocol,
                            driveRetriesUsed = driveRetriesUsed + 1,
                        )
                        return@withContext
                    }
                    // Stall/403 — or a dead link whose re-mint is
                    // spent/impossible — at low bytes: switch shape
                    // (same band/language) instead of failing here.
                    if (tryTransferFallback(
                            id, "hls", savedBytes0, outcome.errorKind, allowCrossProtocol,
                        )
                    ) {
                        return@withContext
                    }
                    // 3956: transient failure (dropped connection,
                    // 429) retries in-drive with a fresh mint from
                    // the checkpoint instead of failing the row at
                    // attempt N of 6. A 403 only retries when the
                    // retry actually re-mints (recipe plan); a
                    // direct playlist URL is never re-pressed.
                    if (currentRow != null &&
                        currentRow.state != DeviceDownloadState.PAUSED &&
                        shouldRetryDriveInPlace(outcome.errorKind, driveRetriesUsed) &&
                        (outcome.errorKind != DeviceDownloadErrorKind.HOST_REFUSED ||
                            recipePlan != null)
                    ) {
                        delay(driveRetryBackoffMs(outcome.errorKind, driveRetriesUsed))
                        downloadHlsFile(
                            id, currentRow,
                            allowRestart = allowRestart,
                            allowCrossProtocol = allowCrossProtocol,
                            driveRetriesUsed = driveRetriesUsed + 1,
                        )
                        return@withContext
                    }
                    // The checkpoint is the resume proof: the bytes and the journal stay
                    // exactly where they are, so a Resume continues from the next segment.
                    val savedBytes = savedBytes0
                    runCatching {
                        Log.w(
                            "RaddDownload",
                            "hls file failed kind=" + outcome.errorKind +
                                " bytes=" + savedBytes,
                        )
                    }
                    repo.markFailed(id, savedBytes, 0L, outcome.reason, errorKind = outcome.errorKind)
                    repo.entity(id)?.let { notifyFailed(it, savedBytes, 0L) }
                }
            }
        } catch (cancelled: CancellationException) {
            closeQuietly(output)
            // The coroutine owns the exact byte count it wrote, so its pause offset is
            // the only authoritative one — the same rule as the single path.
            if (repo.entity(id) != null) {
                repo.markPaused(id, maxOf(written, lastRecorded))
            }
            throw cancelled
        } catch (failure: Throwable) {
            closeQuietly(output)
            val now = repo.entity(id)
            if (now != null && now.state != DeviceDownloadState.PAUSED) {
                runCatching {
                    Log.w(
                        "RaddDownload",
                        "hls file transfer failed " +
                            downloadFailureDiagnosticLine(failure) +
                            " bytes=" + written,
                    )
                }
                val reason = failure.message?.takeIf { it.isNotBlank() }
                    ?: "Download stopped before it finished."
                repo.markFailed(
                    id, written, 0L, reason,
                    errorKind = downloadFailureKind(failure),
                )
                notifyFailed(now, written, 0L, reason)
            }
        } finally {
            closeQuietly(output)
            sidecarOutputs.forEach { closeQuietly(it.stream) }
            // Rolling per-segment checkpoint saves are apply()
            // (30 Dec 2026); every drive end — pause, complete,
            // fail, partial — flushes the stored checkpoint
            // durably here, exactly once. Cleared on complete:
            // the flush is then a no-op.
            repo.flushHlsFileCheckpoint(id)
        }
    }

    /** One open sidecar destination (separate audio/subtitles). */
    private data class SidecarOutput(
        val target: OutputTarget,
        val stream: OutputStream,
        val fileName: String,
        val mimeType: String,
    )

    /**
     * 3902: a public sidecar file in Download/RaddStream (audio and
     * subtitle files do not belong in the Video collection). Same
     * stem as the video, so players/users can pair them.
     */
    private fun prepareSidecarOutput(fileName: String, mimeType: String): OutputTarget {
        // F3: sidecars are .part until the video's completion
        // rename publishes them beside it (best-effort).
        val file = appPrivateFile(partFileName(finalFileName(fileName)))
        file.parentFile?.mkdirs()
        if (!file.exists()) file.createNewFile()
        return OutputTarget(Uri.fromFile(file), false)
    }

    /**
     * F3: rename one finished sidecar `.part` to its final name,
     * unique-ified like the video rename. Best-effort: failure
     * keeps the `.part` URI — a subtitle/audio file that cannot
     * publish never blocks a proven video from READY.
     */
    private fun publishSidecar(target: OutputTarget): Uri {
        if (target.isMediaStore) return target.uri
        val part = File(requireNotNull(target.uri.path))
        if (!part.name.endsWith(PART_SUFFIX)) return target.uri
        val renamed = renameHlsFileOutput(
            target, finalFileName(part.name), "application/octet-stream",
        ) ?: return target.uri
        syncParentDirBestEffort(File(requireNotNull(renamed.first.path)))
        return renamed.first
    }

    /**
     * The OkHttp half of the HLS-file transfer: every playlist, segment, init and key
     * fetch goes through the service's client (which follows our redirector's 302), with
     * the per-stream headers on each request and the call tracked, so a pause cancels a
     * blocked read at once instead of draining it. Bodies are read capped — a playlist
     * over 4 MB or a segment over 64 MB throws [HlsFileLimitException] instead of
     * growing unbounded in memory.
     */
    private inner class OkHttpHlsFileFetcher(private val downloadId: String) : HlsFileFetcher {

        private fun swappedHeaders(
            originalUrl: String,
            swapUrl: String,
            headers: Map<String, String>,
        ): Map<String, String> = HttpHeaders.forTarget(
            headers,
            originalUrl,
            swapUrl,
            registeredExact = UrlHeaderRegistry.shared.isExactRegistered(swapUrl),
        )

        private suspend fun <T> executeWithLegFallback(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
            onResponse: suspend (Response, String) -> T,
        ): T = withContext(Dispatchers.IO) {
            suspend fun attempt(targetUrl: String, targetHeaders: Map<String, String>): T {
                val call = client.newCall(buildHlsFileRequest(targetUrl, targetHeaders, range))
                    .also { trackCall(downloadId, it, true) }
                return try {
                    val response = call.executeCancellable()
                    try {
                        CookieSessionStore.shared.harvestFrom(targetUrl, response)
                        val finalUrl = response.request.url.toString()
                        onResponse(response, finalUrl)
                    } finally {
                        response.close()
                    }
                } finally {
                    trackCall(downloadId, call, false)
                }
            }

            val knownSwap = LegHostRegistry.shared.knownSwapFor(url)
            if (knownSwap != null) {
                try {
                    return@withContext attempt(knownSwap, swappedHeaders(url, knownSwap, headers))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (lim: HlsFileLimitException) {
                    throw lim
                } catch (e: Exception) {
                    if (!LegHostFallback.isDnsOrConnectFailure(e)) throw e
                    return@withContext attempt(url, headers).also {
                        LegHostRegistry.shared.forgetSwap(url)
                    }
                }
            }

            try {
                attempt(url, headers)
            } catch (ce: CancellationException) {
                throw ce
            } catch (lim: HlsFileLimitException) {
                throw lim
            } catch (e: Exception) {
                val fallback = if (LegHostFallback.isDnsOrConnectFailure(e)) {
                    LegHostRegistry.shared.fallbackFor(url)
                } else {
                    null
                } ?: throw e
                try {
                    attempt(fallback, swappedHeaders(url, fallback, headers)).also {
                        LegHostRegistry.shared.noteSwap(url, fallback)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (retryError: Exception) {
                    e.addSuppressed(retryError)
                    throw e
                }
            }
        }

        override suspend fun fetchText(url: String, headers: Map<String, String>): HlsFileTextFetch =
            executeWithLegFallback(url, headers, null) { response, finalUrl ->
                val code = response.code
                if (!response.isSuccessful) {
                    return@executeWithLegFallback HlsFileTextFetch("", finalUrl, code)
                }
                LegHostRegistry.shared.noteLivePlaylist(finalUrl)
                val body = response.body
                    ?: return@executeWithLegFallback HlsFileTextFetch("", finalUrl, code)
                val bytes = readCapped(body.byteStream(), HLS_FILE_PLAYLIST_MAX_BYTES)
                HlsFileTextFetch(bytes.toString(Charsets.UTF_8), finalUrl, code)
            }

        override suspend fun fetchBytesStreaming(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
            onChunk: (ByteArray, Int) -> Unit,
        ): HlsFileStreamResult =
            executeWithLegFallback(url, headers, range) { response, _ ->
                val code = response.code
                val contentRange = response.header("Content-Range")
                if (!response.isSuccessful) {
                    return@executeWithLegFallback HlsFileStreamResult(code, contentRange)
                }
                val body = response.body
                    ?: return@executeWithLegFallback HlsFileStreamResult(code, contentRange)
                // Stream in 64 KB chunks: progress moves during
                // the segment, never only at whole-segment RAM
                // landing. Cap enforced as bytes arrive.
                val buffer = ByteArray(CHUNK_BYTES)
                var total = 0L
                body.byteStream().use { input ->
                    while (true) {
                        coroutineContext.ensureActive()
                        // Buffering yield between segment chunks.
                        PlaybackBufferingGate.awaitYield()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > HLS_FILE_SEGMENT_MAX_BYTES) {
                            throw HlsFileLimitException(
                                "Response over the ${formatBytes(HLS_FILE_SEGMENT_MAX_BYTES)} cap.",
                            )
                        }
                        onChunk(buffer, read)
                    }
                }
                HlsFileStreamResult(code, contentRange)
            }

        override suspend fun fetchBytes(
            url: String,
            headers: Map<String, String>,
            range: LongRange?,
        ): HlsFileBytesFetch =
            executeWithLegFallback(url, headers, range) { response, _ ->
                val code = response.code
                val contentRange = response.header("Content-Range")
                if (!response.isSuccessful) {
                    return@executeWithLegFallback HlsFileBytesFetch(ByteArray(0), code, contentRange)
                }
                val body = response.body
                    ?: return@executeWithLegFallback HlsFileBytesFetch(ByteArray(0), code, contentRange)
                HlsFileBytesFetch(
                    readCapped(body.byteStream(), HLS_FILE_SEGMENT_MAX_BYTES),
                    code, contentRange,
                )
            }
    }

    private fun buildHlsFileRequest(url: String, headers: Map<String, String>, range: LongRange?): Request {
        // Header lane (24 Dec 2026): sanitised identity + Brand UA
        // default + jar cookies, same as every other media path.
        // Raw header replay let a stale Host/Range ride and sent no
        // session cookie on segment/key legs.
        val builder = Request.Builder()
            .url(url)
            .applyPerItemHeaders(headers, url)
        if (range != null) builder.header("Range", "bytes=${range.first}-${range.last}")
        return builder.build()
    }

    /** Read a body capped at [cap] bytes; over the cap throws instead of growing memory. */
    private fun readCapped(input: InputStream, cap: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(CHUNK_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > cap) throw HlsFileLimitException("Response over the ${formatBytes(cap)} cap.")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Rename a finished destination to its real container (`.mp4` →
     * `.ts`): the MediaStore row's display name + MIME type, or the
     * plain file. Returns (uri, actualName), or null when the rename
     * did not land. 3956 OT-8: when the proven-name
     * destination already exists (an earlier download of the same
     * title), renameTo fails and the file kept its provisional .mp4
     * name over TS bytes — local playback classifies by extension,
     * so the completed download was unplayable. Land on a unique
     * proven-extension name instead of leaving a lying name.
     */
    private fun renameHlsFileOutput(
        target: OutputTarget,
        newName: String,
        newMime: String,
    ): Pair<Uri, String>? {
        if (target.isMediaStore) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, newName)
                put(MediaStore.Video.Media.MIME_TYPE, newMime)
            }
            val updated = runCatching { contentResolver.update(target.uri, values, null, null) }.getOrDefault(-1)
            return if (updated > 0) target.uri to newName else null
        }
        val oldFile = File(requireNotNull(target.uri.path))
        if (oldFile.name == newName) return target.uri to newName
        val stem = newName.substringBeforeLast('.', newName)
        val ext = newName.substringAfterLast('.', "")
        for (attempt in 1..99) {
            val candidateName = if (attempt == 1) {
                newName
            } else {
                "$stem ($attempt).$ext"
            }
            val candidate = File(oldFile.parentFile, candidateName)
            if (candidate.exists()) continue
            if (oldFile.renameTo(candidate)) {
                return Uri.fromFile(candidate) to candidateName
            }
        }
        return null
    }

    /**
     * Phase C: rename to PROVEN container. Null = rename did not
     * land; caller marks PARTIAL and surfaces warning, bytes kept.
     * Never READY under a lying name/MIME silently.
     */
    private fun renameToProvenContainer(
        id: String,
        entry: DeviceDownloadEntity,
        target: OutputTarget,
    ): Pair<Uri, String>? {
        val proven = provenContainer(readHeadBytes(target.uri)) ?: run {
            repo.recordRenameWarning(
                id, "Saved file couldn't be checked; its name may be wrong.",
            )
            return null
        }
        val (extension, mime) = proven
        // F3: the desired final name strips any .part first — a
        // proven .part renames to final even when extension and
        // MIME already match. Only a target already carrying the
        // final name (MediaStore, or the kill-window final) stands.
        val newName = fileNameWithExtension(finalFileName(entry.fileName), extension)
        val targetName = if (target.isMediaStore) {
            entry.fileName
        } else {
            File(requireNotNull(target.uri.path)).name
        }
        if (targetName == newName && entry.mimeType == mime) {
            repo.recordRenameWarning(id, null)
            return target.uri to mime
        }
        val lengthBefore = outputLength(target)
        val renamed = renameHlsFileOutput(target, newName, mime)
        // The rename must land the same bytes the gates judged:
        // a length change is a failed save, never READY. The
        // bytes stay where the rename left them for Continue.
        val lengthAfter = renamed?.let {
            outputLength(OutputTarget(it.first, target.isMediaStore))
        } ?: -1L
        val lengthOk = lengthBefore < 0L || lengthAfter == lengthBefore
        return if (renamed != null && lengthOk) {
            if (!target.isMediaStore) {
                syncParentDirBestEffort(File(requireNotNull(renamed.first.path)))
            }
            repo.updateHlsFileContainer(id, renamed.second, mime)
            repo.recordRenameWarning(id, null)
            renamed.first to mime
        } else {
            repo.recordRenameWarning(
                id,
                "Download could not be saved the right way. " +
                    "Tap Continue to try saving again.",
            )
            null
        }
    }

    /** Phase C completion proof: extractor duration + video track. */
    private fun extractorProvesPlayable(uri: Uri): Boolean {
        val extension = provenContainer(readHeadBytes(uri))?.first
        // AVI/FLV: Android extractor generally cannot parse; sniff-only.
        if (extension == "avi" || extension == "flv") return true
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(this, uri, emptyMap())
            val mimes = ArrayList<String?>()
            val durations = ArrayList<Long?>()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                mimes += runCatching { format.getString(MediaFormat.KEY_MIME) }.getOrNull()
                durations += runCatching {
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION)
                    } else null
                }.getOrNull()
            }
            // TS may carry no duration; video track + head/length gates stand.
            if (extension == "ts") {
                mimes.any { it?.startsWith("video/") == true }
            } else {
                extractorVerdict(mimes, durations)
            }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun markPartialKeepBytes(
        id: String, downloaded: Long, total: Long, reason: String, kind: String,
        generation: Long? = null,
    ) {
        repo.markPartial(
            id, downloaded, total, reason, errorKind = kind, generation = generation,
        )
        repo.entity(id)?.let { notifyPartial(it, downloaded, total) }
    }

    /**
     * FallbackToSingle with a journal that already holds bytes: the temp
     * file is the download's resume proof, and throwing it away re-downloads
     * from zero (the 2815 resume regression). Seed the single connection
     * from the journal's contiguous prefix instead — copy the proven prefix
     * into the public output, point the entry at it, and let downloadSingle
     * Range-resume from the prefix end (its resume gate passes because the
     * public file's real length is now exactly the prefix). A zero prefix
     * means nothing is provably on disk, so the single connection starts
     * from zero exactly as before.
     *
     * The seed is best-effort and never fails the download: a copy that
     * cannot be proven drops the half-written destination and the segment
     * state and starts from zero, and a pause mid-copy keeps the journal
     * and the temp file so the next resume seeds again.
     */
    private suspend fun seedSingleFromJournal(id: String, entry: DeviceDownloadEntity) {
        val journal = repo.loadSegmentJournal(id)?.takeIf { it.matchesCopy(entry.copyId, entry.bytesTotal) }
        val tempFile = segmentTempFile(id)
        val prefix = journal?.contiguousPrefixBytes() ?: 0L
        if (prefix <= 0L || !tempFile.exists() || tempFile.length() < prefix) {
            clearSegmentState(id)
            return
        }
        var target: OutputTarget? = null
        var seeded = false
        try {
            target = prepareOutput(entry)
            // F3: a completed final (kill-window) is judged by
            // the completion gates, never truncated by a seed.
            if (!target.isMediaStore &&
                !File(requireNotNull(target.uri.path)).name.endsWith(PART_SUFFIX)
            ) return
            openOutput(target.uri, false).use { out ->
                tempFile.inputStream().use { input ->
                    val buffer = ByteArray(CHUNK_BYTES)
                    var remaining = prefix
                    while (remaining > 0) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                    if (remaining > 0) throw IOException(
                        "temp file ended at ${prefix - remaining} of $prefix bytes",
                    )
                }
                // Lane 5: the prefix is claimed as resume offset
                // below — it must survive power loss, not just close.
                syncOutput(out)
            }
            seeded = true
            repo.setOutputUri(id, target.uri.toString())
            repo.markProgress(id, prefix, entry.bytesTotal)
            repo.clearSegmentJournal(id)
            deleteSegmentTemp(id)
        } catch (failure: Throwable) {
            // The half-written destination is unproven — drop it so the
            // single path starts from a clean zero instead of a file that
            // is part prefix, part nothing. A copy that already landed is
            // never deleted: the entry already points at it.
            if (!seeded) {
                target?.let { t ->
                    runCatching {
                        if (t.isMediaStore) contentResolver.delete(t.uri, null, null)
                        else File(requireNotNull(t.uri.path)).delete()
                    }
                }
            }
            if (failure is CancellationException) throw failure
            clearSegmentState(id)
        }
    }

    /**
     * Smart downloader (8 Dec 2026): adopt the watched prefix for a fresh
     * download. Best-effort and never fails the download: a decision that
     * cannot be proven, a pin that cannot land, or a copy that cannot be
     * proven all fall through to the normal download from zero. The pin
     * stays on a failed copy so a retry still reuses the bytes.
     */
    private suspend fun adoptWatchedBytes(id: String, entry: DeviceDownloadEntity) {
        val decision = runCatching {
            adoption.decide(
                entry.handle, entry.printLabel,
                downloadCopyId = entry.copyId,
                downloadExactTotal = entry.exactTotalBytes
                    ?: entry.bytesTotal.takeIf { entry.totalFrozen && it > 0L },
            )
        }.getOrNull() ?: return
        val reuse = decision as? ReuseDecision.Reuse ?: return
        runCatching { cacheCoordinator.pinForDownload(KeepIdentity.sourceKeyFor(entry.handle)) }
        if (reuse.journal != null) {
            seedCacheRanges(id, entry, reuse)
        } else {
            seedCachePrefix(id, entry, reuse)
        }
    }

    /**
     * Smart downloader: copy the verified cache prefix [0, prefix) into the
     * public destination and point the entry at it, so the single connection
     * Range-resumes from the prefix end. Mirrors [seedSingleFromJournal]:
     * the copy is best-effort — a copy that cannot be proven drops the
     * half-written destination and the download starts from zero — and a
     * pause mid-copy keeps the pin so the next run adopts again. Only the
     * contiguous prefix is ever copied, never the pre-allocated zero tail.
     */
    private suspend fun seedCachePrefix(id: String, entry: DeviceDownloadEntity, reuse: ReuseDecision.Reuse) {
        val prefix = reuse.prefixBytes
        if (prefix <= 0L || !reuse.cacheFile.exists() || reuse.cacheFile.length() < prefix) return
        var target: OutputTarget? = null
        var seeded = false
        try {
            target = prepareOutput(entry)
            // F3: a completed final (kill-window) is judged by
            // the completion gates, never truncated by a seed.
            if (!target.isMediaStore &&
                !File(requireNotNull(target.uri.path)).name.endsWith(PART_SUFFIX)
            ) return
            openOutput(target.uri, false).use { out ->
                reuse.cacheFile.inputStream().use { input ->
                    copyPrefixBytes(input, out, prefix)
                }
                syncOutput(out)
            }
            seeded = true
            repo.setOutputUri(id, target.uri.toString())
            repo.markReused(id, prefix)
            repo.markProgress(id, prefix, entry.bytesTotal)
        } catch (failure: Throwable) {
            // The half-written destination is unproven — drop it so the
            // single path starts from a clean zero instead of a file that
            // is part prefix, part nothing. A copy that already landed is
            // never deleted: the entry already points at it.
            if (!seeded) {
                target?.let { t ->
                    runCatching {
                        if (t.isMediaStore) contentResolver.delete(t.uri, null, null)
                        else File(requireNotNull(t.uri.path)).delete()
                    }
                }
            }
            if (failure is CancellationException) throw failure
            // Any other failure: the download proceeds from zero below; the
            // pin stays so a retry still reuses the bytes.
        }
    }

    /** Watched missing-parts: copy cached ranges into segment temp,
     * save journal; segmented engine fetches only missing chunks. */
    private suspend fun seedCacheRanges(
        id: String, entry: DeviceDownloadEntity, reuse: ReuseDecision.Reuse,
    ) {
        val journal = reuse.journal ?: return
        if (!reuse.cacheFile.exists()) return
        try {
            val tempFile = segmentTempFile(id)
            tempFile.parentFile?.mkdirs()
            java.io.RandomAccessFile(tempFile, "rw").use { temp ->
                temp.setLength(journal.totalBytes)
                java.io.RandomAccessFile(reuse.cacheFile, "r").use { cache ->
                    val buffer = ByteArray(CHUNK_BYTES)
                    for (range in reuse.ranges) {
                        var pos = range.start
                        val end = minOf(range.endExclusive, journal.totalBytes)
                        if (pos < 0 || end <= pos || end > cache.length()) continue
                        cache.seek(pos); temp.seek(pos)
                        while (pos < end) {
                            coroutineContext.ensureActive()
                            val read = cache.read(
                                buffer, 0,
                                minOf(buffer.size.toLong(), end - pos).toInt(),
                            )
                            if (read < 0) break
                            temp.write(buffer, 0, read)
                            pos += read
                        }
                    }
                }
                // Seeded ranges durable before the journal claims them.
                temp.fd.sync()
            }
            // Journal claims these ranges done — bytes first, then
            // the identity-bearing journal commit.
            syncFileDurable(tempFile)
            repo.saveSegmentJournal(id, journal, durable = true)
            repo.markReused(id, journal.bytesDownloaded())
            repo.adoptProvenTotal(id, journal.totalBytes)
            repo.markProgress(id, journal.bytesDownloaded(), journal.totalBytes)
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            clearSegmentState(id)
        }
    }

    /**
     * R3: segmented parallel download into a pre-allocated temp file, merged
     * into the MediaStore destination only when every segment is done. The
     * MediaStore entry is created at merge time, never upfront — a PARTIAL
     * download must not leave a pending row in Movies/RaddStream. Returns the
     * outcome so the caller knows whether to fall back to a single connection.
     */
    private suspend fun downloadSegmented(
        id: String,
        entry: DeviceDownloadEntity,
        segmentCount: Int,
        allowCrossProtocol: Boolean = true,
        // Bounded in-drive re-mints after a dead link (404/410):
        // fresh URL, same journal checkpoint, never the dead URL.
        driveRetriesUsed: Int = 0,
        generation: Long? = null,
        // Probe of THIS entry.url taken moments ago by the caller
        // (fresh segmented start only). Re-mint recursion passes
        // none: a fresh URL must prove itself again.
        preProbed: RangeProbe? = null,
    ): SegmentedOutcome {
        val gen = generation ?: repo.driveGeneration(id)
        val total = entry.bytesTotal
        val tempFile = segmentTempFile(id)
        tempFile.parentFile?.mkdirs()
        // Validator identity coherence: journal and row must name
        // the same representation. A journal with no validator
        // inherits the row's id-bound validator; a conflict
        // between them means the saved ranges cannot be trusted
        // under this row, so they restart instead of splicing.
        val storedJournal = repo.loadSegmentJournal(id)
            ?.takeIf { it.matchesCopy(entry.copyId, total) }
            ?.withCopy(entry.copyId)
        val journalValidatorConflict = storedJournal != null &&
            storedJournal.bytesDownloaded() > 0L &&
            httpValidatorsConflict(storedJournal.validator, entry.httpValidator())
        if (journalValidatorConflict) {
            deleteSegmentTemp(id)
            repo.clearSegmentJournal(id, durable = true, generation = gen)
            repo.resetResume(id)
        }
        var latestJournal = storedJournal
            ?.takeUnless { journalValidatorConflict }
            ?.let { journal ->
                if (journal.validator == null && entry.httpValidator() != null) {
                    journal.copy(validator = entry.httpValidator())
                } else {
                    journal
                }
            }
            ?: SegmentJournal.fresh(
                total, planChunks(total, panelChunkMb * 1024L * 1024L), entry.copyId,
                if (journalValidatorConflict) null else entry.httpValidator(),
            ).also {
                // Identity durable BEFORE the first byte lands: a kill
                // must never leave bytes owned by an unknown copy.
                repo.saveSegmentJournal(id, it, durable = true, generation = gen)
            }
        // 3956 merge-rename kill window: journal complete but temp
        // already renamed into the destination. The engine would
        // re-create a zero-filled temp and "complete" over the good
        // file — go straight to the merge gates instead.
        if (latestJournal.isComplete() &&
            (!tempFile.exists() || tempFile.length() != total)
        ) {
            mergeSegmented(id, entry, tempFile, total, entry.mimeType, gen)
            return SegmentedOutcome.Complete(latestJournal, entry.mimeType)
        }
        var downloaded = latestJournal.bytesDownloaded()
        var lastPersist = 0L
        var lastDebugProgressMs = 0L
        // Data Saver mode (Dec 2026): count only the bytes this run
        // actually fetches. lastRecorded starts at the journal's
        // already-downloaded bytes, so a resume never counts old bytes twice.
        var lastRecorded = latestJournal.bytesDownloaded()
        repo.markRunning(id, downloaded, total, generation = gen)
        notifyProgress(id, entry, downloaded, total)
        val engine = SegmentedDownloader(
            // G1: the per-URL headers registered for this download's URL
            // ride the probe and every segment request. The tracker is
            // passed by name: a trailing lambda here would bind to the
            // last constructor parameter (headers), not to the tracker.
            OkHttpSegmentFetcher(
                client,
                callTracker = { call, active -> trackCall(id, call, active) },
                headers = progressiveDownloadHeaders(
                    entry.httpHeaders,
                    UrlHeaderRegistry.shared.resolveForDownload(id, entry.url),
                    entry.url,
                ),
                downloadId = id,
            ),
            maxWorkers = partsBudget(),
        )
        val outcome = try {
            engine.download(entry.url, tempFile, latestJournal, workers = segmentCount, preProbed = preProbed) { done, snapshot ->
                downloaded = done
                val delta = done - lastRecorded
                if (delta > 0L) {
                    dataUsageTracker.recordDownloaded(delta)
                    lastRecorded = done
                }
                latestJournal = snapshot
                val now = SystemClock.elapsedRealtime()
                if (now - lastPersist >= NOTIFY_INTERVAL_MS) {
                    lastPersist = now
                    repo.saveSegmentJournal(
                        id, snapshot.withCopy(entry.copyId), generation = gen,
                    )
                    repo.recordValidator(id, snapshot.validator, gen)
                    repo.markProgress(id, done, total, generation = gen)
                    notifyProgress(id, entry, done, total)
                }
                if (now - lastDebugProgressMs >= 5_000L) {
                    lastDebugProgressMs = now
                    DiagnosticsBus.recordAction(
                        DiagnosticsType.DOWNLOAD, "download bytes",
                        "kind=progressive bytes=$done total=$total",
                        title = entry.title,
                        host = entry.hostName,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            // Pause keeps everything: the temp file and the journal are the
            // resume proof. The repo's byte count is display-only; the journal
            // is what the next run trusts.
            repo.saveSegmentJournal(
                id, latestJournal.withCopy(entry.copyId),
                durable = true, generation = gen,
            )
            repo.entity(id)?.let { repo.markPaused(id, downloaded, generation = gen) }
            throw cancelled
        }
        return when (outcome) {
            is SegmentedOutcome.Complete -> {
                // Complete journal durable before the merge rename:
                // the kill-window recovery reads exactly this proof.
                repo.saveSegmentJournal(
                    id, outcome.journal.withCopy(entry.copyId),
                    durable = true, generation = gen,
                )
                repo.recordValidator(id, outcome.journal.validator, gen)
                mergeSegmented(id, entry, tempFile, total, outcome.contentType, gen)
                dataUsageTracker.flush()
                serverSettingsRepository.clearDownloadDeferral(id)
                outcome
            }
            is SegmentedOutcome.Partial -> {
                if (tryTransferFallback(
                        id, "progressive", outcome.journal.bytesDownloaded(),
                        DeviceDownloadErrorKind.TRANSFER_FAILED, allowCrossProtocol,
                    )
                ) {
                    return outcome
                }
                repo.saveSegmentJournal(
                    id, outcome.journal.withCopy(entry.copyId),
                    durable = true, generation = gen,
                )
                repo.recordValidator(id, outcome.journal.validator, gen)
                val reason = "${outcome.missingSegments.size} of " +
                    "${outcome.journal.segments.size} parts did not finish."
                repo.markPartial(
                    id, outcome.journal.bytesDownloaded(), total, reason,
                    generation = gen,
                )
                repo.entity(id)?.let { notifyPartial(it, outcome.journal.bytesDownloaded(), total) }
                outcome
            }
            is SegmentedOutcome.Failed -> {
                val journalBytes = outcome.journal.bytesDownloaded()
                // Dead link (404/410 probe/segment) with bytes the
                // disposition keeps: re-mint in-drive from the
                // journal checkpoint first — fresh URL, same
                // ranges, no same-URL retry and no discarded
                // segments. A proven different copy
                // (keepsBytes=false) never re-mints over its
                // journal; it falls through to cross-protocol /
                // the honest discard below. Bounded retries.
                if (outcome.keepsBytes &&
                    shouldRemintDriveInPlace(
                        outcome.kind, driveRetriesUsed, canRemint = true,
                    )
                ) {
                    repo.saveSegmentJournal(
                        id, outcome.journal.withCopy(entry.copyId),
                        durable = true, generation = gen,
                    )
                    repo.recordValidator(id, outcome.journal.validator, gen)
                    val fresh = remintProgressiveInDrive(id, entry, journalBytes, total)
                    if (fresh != null) {
                        return if (fresh.bytesTotal > 0L) {
                            downloadSegmented(
                                id, fresh, segmentCount, allowCrossProtocol,
                                driveRetriesUsed = driveRetriesUsed + 1,
                                generation = gen,
                            )
                        } else {
                            // Fresh mint names no size to segment
                            // against: the single connection owns
                            // it (Range-resume / clean-EOF proof).
                            downloadSingle(
                                id, fresh,
                                allowCrossProtocol = allowCrossProtocol,
                                reMintTried = true,
                                driveRetriesUsed = driveRetriesUsed + 1,
                                generation = gen,
                            )
                            outcome
                        }
                    }
                }
                if (tryTransferFallback(
                        id, "progressive", journalBytes,
                        outcome.kind, allowCrossProtocol,
                    )
                ) {
                    return outcome
                }
                if (outcome.keepsBytes) {
                    // Keep-as-partial disposition (incl. ENOSPC,
                    // whose SAVE_FAILED kind is preserved): temp +
                    // journal stay exactly where they are and the
                    // row paints PARTIAL, so Continue resumes the
                    // missing ranges instead of re-downloading.
                    repo.saveSegmentJournal(
                        id, outcome.journal.withCopy(entry.copyId),
                        durable = true, generation = gen,
                    )
                    repo.recordValidator(id, outcome.journal.validator, gen)
                    repo.markPartial(
                        id, journalBytes, total, outcome.reason,
                        errorKind = outcome.kind, generation = gen,
                    )
                    repo.entity(id)?.let { notifyPartial(it, journalBytes, total) }
                } else {
                    // Proven different copy or changed validator:
                    // the saved parts are discarded, so the row
                    // must not keep painting them as saved bytes
                    // or keep the old validator for the retry.
                    clearSegmentState(id)
                    repo.resetResume(id)
                    repo.markFailed(
                        id, 0L, total, outcome.reason,
                        errorKind = outcome.kind, generation = gen,
                    )
                    repo.entity(id)?.let { notifyFailed(it, 0L, total) }
                }
                outcome
            }
            SegmentedOutcome.FallbackToSingle -> {
                // The seed in download() reads the journal — save the
                // engine's latest snapshot so the prefix it computes is
                // current, not up to one persist interval stale.
                repo.saveSegmentJournal(
                    id, latestJournal.withCopy(entry.copyId),
                    durable = true, generation = gen,
                )
                repo.recordValidator(id, latestJournal.validator, gen)
                outcome
            }
        }
    }

    /**
     * Merge a fully-segmented temp file into the public destination, through
     * the same completion gate as the single connection: a partial or
     * wrong-type file is NEVER marked READY. A merge interrupted by a pause
     * keeps the temp file and the (complete) journal, so a Resume re-merges
     * instead of re-downloading.
     */
    private suspend fun mergeSegmented(
        id: String,
        entry: DeviceDownloadEntity,
        tempFile: File,
        total: Long,
        contentType: String,
        generation: Long? = null,
    ) {
        val defect = completionDefect(total, total, contentType, entry.fileName)
        if (defect != null) {
            markPartialKeepBytes(
                id, total, total, "$defect Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.INCOMPLETE_FILE, generation,
            )
            return
        }
        val target = prepareOutput(entry)
        repo.setOutputUri(id, target.uri.toString())
        // APK4643: merge/probe phase reads Finishing, not stuck 99%.
        repo.markProgress(id, total, total, totalExact = true, generation = generation)
        notifyProgress(id, entry, total, total)
        try {
            // 3956 space: copying temp → output needs 2× the file
            // size free at merge time (a real ENOSPC the enqueue
            // check never promised). Both live in app-private
            // storage, so rename the temp into place when the
            // filesystem allows; copy only as the fallback. The
            // length/sniff gates below judge the result either way.
            // Atomic finish: temp bytes durable BEFORE the rename
            // that publishes them; a sync failure keeps the bytes
            // partial (catch below), never READY over page cache.
            if (tempFile.exists()) syncFileDurable(tempFile)
            val renamedIntoPlace = if (!target.isMediaStore) {
                val dest = File(requireNotNull(target.uri.path))
                dest.parentFile?.mkdirs()
                when {
                    // Kill window: a previous merge already renamed
                    // the temp here and died before markReady. The
                    // destination IS the merged file; gates below
                    // judge it. Never delete it for a missing temp.
                    !tempFile.exists() && dest.exists() && dest.length() == total -> true
                    else -> {
                        // rename(2) replaces atomically; deleting the
                        // destination first would open a kill window
                        // with neither file present.
                        tempFile.renameTo(dest) && dest.length() == total
                    }
                }
            } else {
                false
            }
            if (renamedIntoPlace && !target.isMediaStore) {
                syncParentDirBestEffort(File(requireNotNull(target.uri.path)))
            }
            if (!renamedIntoPlace) {
                // A failed rename may have moved nothing; if the
                // temp is gone but the destination is short, the
                // length gate below fails the save honestly.
                openOutput(target.uri, false).use { out ->
                    tempFile.inputStream().use { input ->
                        val buffer = ByteArray(CHUNK_BYTES)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                        }
                    }
                    syncOutput(out)
                }
            }
        } catch (cancelled: CancellationException) {
            repo.markPaused(id, total, generation = generation)
            throw cancelled
        } catch (failure: Throwable) {
            markPartialKeepBytes(
                id, total, total,
                (failure.message?.takeIf { it.isNotBlank() }
                    ?: "The download could not be saved.") + " Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.SAVE_FAILED, generation,
            )
            return
        }
        // 3 Dec 2026 (inventory 1-18): the merged file must be the whole
        // file — a stale temp file can carry the right byte count on paper
        // while the copy lands short. A measurable mismatch is a failed
        // save, never READY; an unmeasurable length is trusted (see
        // savedLengthMismatch).
        val savedLength = outputLength(target)
        if (savedLengthMismatch(savedLength, total)) {
            markPartialKeepBytes(
                id, total, total,
                "Saved file is $savedLength of $total bytes. Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.SAVE_FAILED, generation,
            )
            return
        }
        // 3 Dec 2026 (inventory 1-18): the bytes must be a video container
        // — a stale/corrupt temp file can pass the byte-count gate and
        // still be unparseable by ExoPlayer on local Play. Never READY on
        // a mismatch; the output is deleted so a resume starts clean.
        if (!containerHeadLooksLikeVideo(readHeadBytes(target.uri)) ||
            !extractorProvesPlayable(target.uri)
        ) {
            markPartialKeepBytes(
                id, total, total,
                "Saved file could not be checked. Tap Continue to try again.",
                DeviceDownloadErrorKind.INCOMPLETE_FILE, generation,
            )
            return
        }
        val renamed = renameToProvenContainer(id, entry, target)
        if (renamed == null) {
            markPartialKeepBytes(
                id, total, total,
                repo.entity(id)?.renameWarning
                    ?: "Download could not be saved the right way. Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.SAVE_FAILED, generation,
            )
            return
        }
        val (finalUri, finalMime) = renamed
        if (!finalizeOutput(finalUri, finalMime)) {
            markPartialKeepBytes(
                id, total, total,
                "The download could not be saved. Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.SAVE_FAILED, generation,
            )
            return
        }
        repo.markReady(id, total, total, finalUri.toString(), generation = generation)
        tempFile.delete()
        repo.clearSegmentJournal(id, durable = true, generation = generation)
        notifyCompleted(entry)
    }

    /**
     * Best-effort fsync of a file's parent directory so the rename
     * itself survives power loss. Some filesystems refuse it; the
     * length/container gates and the merge kill-window recovery
     * still judge the result, so a refusal never fails the save.
     */
    private fun syncParentDirBestEffort(file: File) {
        val dir = file.parentFile ?: return
        runCatching {
            val fd = Os.open(dir.absolutePath, OsConstants.O_RDONLY, 0)
            try {
                Os.fsync(fd)
            } finally {
                Os.close(fd)
            }
        }
    }

    /** The app-private temp file one segmented download assembles into. */
    private fun segmentTempFile(id: String): File =
        File(File(cacheDir, SEGMENT_DIR), "$id.tmp")

    /** Drop a segmented download's temp file and journal (finished, failed hard, or removed). */
    private fun clearSegmentState(id: String) {
        deleteSegmentTemp(id)
        repo.clearSegmentJournal(id)
    }

    private fun deleteSegmentTemp(id: String) {
        runCatching { segmentTempFile(id).delete() }
    }

    /**
     * Offline finish for bytes already proven complete — an exact
     * (frozen / exact-total) length match, or a 416 whose
     * Content-Range names exactly the saved length. Container +
     * extractor + rename + finalize gates run first; any failure
     * keeps the bytes as PARTIAL, never READY. An approximate
     * total is never proof and never reaches here.
     */
    private suspend fun finishCompleteOnDisk(
        id: String,
        entry: DeviceDownloadEntity,
        target: OutputTarget,
        downloaded: Long,
        provenTotal: Long,
        generation: Long? = null,
    ) {
        repo.markProgress(
            id, downloaded, downloaded, totalExact = true, generation = generation,
        )
        notifyProgress(id, entry, downloaded, downloaded)
        val gateFailure = singlePathGateFailure(
            downloaded, provenTotal, entry.mimeType, entry.fileName,
            readHeadBytes(target.uri), outputLength(target),
            streamEndedCleanly = true,
        )
        if (gateFailure != null) {
            markPartialKeepBytes(
                id, downloaded, provenTotal,
                gateFailure.message + " Saved part is safe; tap Continue to try again.",
                gateFailure.kind, generation,
            )
            return
        }
        if (!extractorProvesPlayable(target.uri)) {
            markPartialKeepBytes(
                id, downloaded, provenTotal,
                "Saved file could not be checked. Tap Continue to try again.",
                DeviceDownloadErrorKind.INCOMPLETE_FILE, generation,
            )
            return
        }
        val renamed = renameToProvenContainer(id, entry, target)
        if (renamed == null) {
            markPartialKeepBytes(
                id, downloaded, provenTotal,
                repo.entity(id)?.renameWarning
                    ?: "Download could not be saved the right way. Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.SAVE_FAILED, generation,
            )
            return
        }
        val (finalUri, finalMime) = renamed
        if (!finalizeOutput(finalUri, finalMime)) {
            markPartialKeepBytes(
                id, downloaded, provenTotal,
                "The download could not be saved. Saved part is safe; tap Continue to try again.",
                DeviceDownloadErrorKind.SAVE_FAILED, generation,
            )
            return
        }
        repo.markReady(id, downloaded, provenTotal, finalUri.toString(), generation = generation)
        dataUsageTracker.flush()
        serverSettingsRepository.clearDownloadDeferral(id)
        notifyCompleted(entry)
    }

    private suspend fun downloadSingle(
        id: String,
        entry: DeviceDownloadEntity,
        allowCrossProtocol: Boolean = true,
        // 9 Dec 2026 (re-mint, G2): true once this invocation already spent
        // its one mid-transfer re-mint — a re-minted fetch that fails again
        // fails honestly instead of re-resolving in a loop.
        reMintTried: Boolean = false,
        // 3956: bounded in-drive transient retries (Range-resume from
        // the saved offset) before the row fails and burns an attempt.
        driveRetriesUsed: Int = 0,
        generation: Long? = null,
    ): Unit = withContext(Dispatchers.IO) {
        val gen = generation ?: repo.driveGeneration(id)
        var downloaded = entry.bytesDownloaded.coerceAtLeast(0L)
        var total = entry.bytesTotal
        var target: OutputTarget? = null
        var output: OutputStream? = null
        var contentType = ""
        var transportTotal = 0L
        // 3 Dec 2026: the in-flight call, kept so the failure catch can
        // tell a pause (the call was cancelled) from a failure.
        var fetchCall: Call? = null
        try {
            target = prepareOutput(entry)
            repo.setOutputUri(id, target.uri.toString())

            // A resume is only safe when the stored offset is the destination's EXACT length.
            // A kill mid-write can leave the file ahead of the last persisted figure (append
            // would then duplicate the difference inside the video) or behind it (a gap). The
            // same rule as a provider's append refusal: the only correct restart is a fresh
            // request from zero. An unmeasurable length is trusted and proceeds — unless the
            // offset is already at the total (3 Dec 2026, inventory 1-17): then there is no
            // remainder left to fetch, and sending an empty Range ("bytes=<total>-") earns a
            // 416, so the only correct restart is from zero.
            // APK4503 paused-at-99 root: bytes already complete on disk
            // restarted from zero (or sat PAUSED) instead of finishing.
            // Offline finish ONLY on an exact/frozen total (or the
            // exact-total field) matching the saved length exactly.
            // An approximate total proves nothing in either
            // direction: total > downloaded is a partial that must
            // Range-fetch the remainder, and total <= downloaded
            // still Range-fetches — the clean EOF / 416 Content-Range
            // answer is the completion proof, never the estimate
            // rewritten to the saved length (that marked any approx
            // partial READY at whatever byte it stopped).
            val provenTotal = provenExactTotal(
                total, entry.totalFrozen, entry.exactTotalBytes,
            )
            if (provenTotal != null &&
                completeDownloadOnDisk(
                    downloaded, total, outputLength(target),
                    entry.totalFrozen, entry.exactTotalBytes,
                )
            ) {
                finishCompleteOnDisk(id, entry, target, downloaded, provenTotal, gen)
                return@withContext
            }
            if (downloaded > 0 && resumeNeedsRestart(
                    downloaded, total, entry.totalFrozen,
                    entry.exactTotalBytes, outputLength(target),
                )
            ) {
                repo.resetResume(id)
                downloaded = 0L
            }

            val builder = Request.Builder()
                .url(entry.url)
                .apply {
                    entry.hostName?.takeIf { it.isNotBlank() }?.let {
                        tag(
                            com.raddstream.app.network.DiagnosticsHostTag::class.java,
                            com.raddstream.app.network.DiagnosticsHostTag(it),
                        )
                    }
                }
                .header("User-Agent", Brand.userAgent)
                // G1 (9 Dec 2026): the per-URL headers the server served
                // for this link, registered at enqueue time against this
                // exact URL — sent with the file request (OkHttp carries
                // them across the redirector's 302). After the brand UA,
                // so a per-item User-Agent wins for this request only; the
                // resume Range below is set after, owned by the downloader.
                .applyPerItemHeaders(
                    progressiveDownloadHeaders(
                        entry.httpHeaders,
                        UrlHeaderRegistry.shared.resolveForDownload(id, entry.url),
                        entry.url,
                    ),
                    entry.url,
                )
            if (downloaded > 0) builder.header("Range", "bytes=$downloaded-")
            // Validator identity: a resume sends If-Range with the
            // validator the saved bytes came from. The server
            // answers 206 only when the file is unchanged, and a
            // full 200 when it moved, which the branch below
            // restarts from zero instead of appending a new tail
            // onto the old head. Owned by the downloader, set
            // after per-item headers so they cannot override it.
            val storedValidator = entry.httpValidator()
            if (downloaded > 0) {
                storedValidator?.ifRangeValue()?.let { builder.header("If-Range", it) }
            }
            // 3 Dec 2026: the call is tracked for the whole fetch — the
            // pause handler cancels it, so a blocked read aborts at once
            // instead of draining buffered data after the tap. 7 Dec 2026
            // (flaky failed-load retry): the first request retries a
            // transient failure (see executeFirstFetchWithRetry) — one
            // dropped connection used to fail the whole download at
            // 0 bytes. The winning call stays tracked through the body,
            // exactly as before; a failed attempt is untracked first.
            val (call, firstResponse) = executeFirstFetchWithRetry(
                newCall = {
                    client.newCall(builder.build()).also {
                        fetchCall = it
                        trackCall(id, it, true)
                    }
                },
                onFailedAttempt = { failed -> trackCall(id, failed, false) },
            )
            try {
                // The helper only returns a successful response, so the
                // old isSuccessful guard here is gone, not moved.
                firstResponse.use { answer ->
                    // G1: harvest any session cookie the file host set, so
                    // a later request to the same host (a segment fetch, a
                    // resume) can present it.
                    CookieSessionStore.shared.harvestFrom(entry.url, answer)
                    val body = answer.body ?: throw IOException("empty body")
                    contentType = answer.header("Content-Type").orEmpty()
                    val freshValidator = httpValidatorFromHeaders(
                        answer.header("ETag"),
                        answer.header("Last-Modified"),
                    )
                    // A 206 naming a different validator is the
                    // tail of a changed file: refuse it before
                    // any byte is appended. The catch restarts
                    // from zero on the new representation.
                    if (downloaded > 0 && answer.code == 206 &&
                        httpValidatorsConflict(storedValidator, freshValidator)
                    ) {
                        throw DownloadValidatorChangedException()
                    }
                    // A 206 must carry exactly the bytes asked for: a
                    // Content-Range starting anywhere else appended at
                    // the stored offset duplicates or gaps the file
                    // (the segmented path already refuses this; the
                    // single path trusted the code alone). Fail as a
                    // dropped transfer and keep the saved bytes — a
                    // retry may get an honest range.
                    if (answer.code == 206 &&
                        resumeContentRangeStart(answer.header("Content-Range")) != downloaded
                    ) {
                        throw IOException("Content-Range does not start at the resume offset.")
                    }
                    if (downloaded > 0 && answer.code != 206) {
                        // 7 Dec 2026 (build 2817): the server ignored the
                        // Range header, so this resume restarts from zero.
                        // Zero the stored progress at once — the row must
                        // never keep showing the bytes it is about to lose.
                        // A full answer to an If-Range resume is the
                        // same restart, for a changed file.
                        downloaded = 0L
                        repo.resetResume(id)
                    }
                    // Record this representation's validator bound
                    // to the row: at zero bytes it is adopted, on
                    // a proven resume it only complements the
                    // stored value. Never laundered over bytes.
                    repo.recordValidator(id, freshValidator, gen)
                    transportTotal = totalBytes(answer.header("Content-Range"), body.contentLength(), downloaded)
                    // 3902: only a proven exact descriptor total can
                    // mismatch — an approximate total differing from
                    // transport is expected, not a different file.
                    // 3956: at zero bytes the mismatch is a wrong
                    // server label; adopt the proven transport total
                    // (below) instead of failing and burning an
                    // attempt. Bytes on disk keep the failure.
                    if (entry.totalFrozen &&
                        transportMismatchFailsDrive(entry.bytesTotal, transportTotal, downloaded)
                    ) {
                        // The file the server is sending is not the one the descriptor
                        // described — never download a different file under the pressed
                        // entry's name. The segmented path makes the same call at its
                        // probe ("The file changed on the server..."). Fail as
                        // link_expired so the retry re-resolves and restarts from zero.
                        repo.markFailed(id, downloaded, entry.bytesTotal, "This video changed; the saved parts no longer match. Start it again.", errorKind = DeviceDownloadErrorKind.LINK_EXPIRED, generation = gen)
                        repo.entity(id)?.let { repo.deleteOutput(it) }
                        repo.resetResume(id)
                        repo.entity(id)?.let { notifyFailed(it, downloaded, entry.bytesTotal) }
                        return@withContext
                    }
                    // 3 Dec 2026 (inventory 1-2): the descriptor's total wins — a
                    // fetched file's Content-Range must never override it (the 3 Dec
                    // re-test: a 25.59 GB BluRay's Content-Range produced a 27.5 GB
                    // total for a ~997 MB file). The transport total is only the
                    // fallback when the resolve named no size.
                    total = effectiveDownloadTotal(
                        entry.bytesTotal, transportTotal,
                        descriptorExact = entry.totalFrozen,
                    )
                    if (entry.totalFrozen && downloaded == 0L &&
                        transportTotalMismatch(entry.bytesTotal, transportTotal)
                    ) {
                        // 3956 zero-byte label correction (above):
                        // proven transport total replaces the wrong
                        // descriptor total in ledger and gate alike.
                        repo.adoptProvenTotal(id, transportTotal)
                        total = transportTotal
                    }
                    // Some providers refuse append mode. A Range response starts at the old
                    // offset, so the only correct restart is a fresh request from zero.
                    val stream = try {
                        openOutput(target.uri, downloaded > 0)
                    } catch (refusal: IOException) {
                        if (downloaded == 0L) throw refusal
                        repo.resetResume(id)
                        val fresh = repo.entity(id) ?: return@withContext
                        downloadSingle(id, fresh, allowCrossProtocol = allowCrossProtocol, generation = gen)
                        return@withContext
                    }
                    output = stream
                    repo.markRunning(id, downloaded, total, generation = gen)
                    notifyProgress(id, entry, downloaded, total)

                    body.byteStream().use { input ->
                        val buffer = ByteArray(CHUNK_BYTES)
                        var lastNotify = 0L
                        // Perf lane D: fsync used to run on every
                        // 250 ms tick on the read thread — four
                        // flash flushes a second stalling the socket
                        // read, whatever the speed. Sync now rides
                        // bytes-or-time (4 MiB, the segmented
                        // journal's cadence, or 1 s on a slow link),
                        // and the ledger claim never passes the
                        // synced byte count, so the power-loss
                        // invariant is unchanged: after power loss
                        // the exact-length resume gate re-fetches
                        // the unsynced tail instead of restarting
                        // from zero. The notification still paints
                        // real downloaded bytes every tick. A
                        // non-file stream (MediaStore) has no fd to
                        // sync; its claim behaves as before.
                        var syncedBytes = downloaded
                        var lastSyncMs = SystemClock.elapsedRealtime()
                        // Usage counts batch to the tick instead of
                        // a StateFlow update per 256 KB chunk.
                        var unrecordedUsageBytes = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            // Buffering yield: single-connection
                            // downloads hold their next chunk while
                            // the player stalls (PlaybackYield).
                            PlaybackBufferingGate.awaitYield()
                            val read = input.read(buffer)
                            if (read < 0) break
                            stream.write(buffer, 0, read)
                            downloaded += read
                            // Data Saver mode (Dec 2026): count only newly
                            // fetched bytes. On a resume `downloaded`
                            // starts at the already-saved offset and `read`
                            // is only the new bytes, so a resume never
                            // counts old bytes twice.
                            unrecordedUsageBytes += read.toLong()
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastNotify >= NOTIFY_INTERVAL_MS) {
                                lastNotify = now
                                if (unrecordedUsageBytes > 0L) {
                                    dataUsageTracker.recordDownloaded(
                                        unrecordedUsageBytes,
                                    )
                                    unrecordedUsageBytes = 0L
                                }
                                val fileStream = stream as? FileOutputStream
                                if (fileStream == null) {
                                    syncedBytes = downloaded
                                } else if (
                                    downloaded - syncedBytes >= SYNC_EVERY_BYTES ||
                                    now - lastSyncMs >= SYNC_EVERY_MS
                                ) {
                                    fileStream.fd.sync()
                                    syncedBytes = downloaded
                                    lastSyncMs = now
                                }
                                repo.markProgress(id, syncedBytes, total, generation = gen)
                                notifyProgress(id, entry, downloaded, total)
                            }
                        }
                        if (unrecordedUsageBytes > 0L) {
                            dataUsageTracker.recordDownloaded(unrecordedUsageBytes)
                        }
                    }
                }
            } finally {
                trackCall(id, call, false)
            }
            // APK4673: clean EOF — stamp Finishing with ACTUAL
            // bytes before sync/probe/rename (single path never
            // did; last throttled tick sat at 99%). Estimate or
            // unknown transport total never gates completion.
            total = singleCompletionTotal(
                downloaded, total, transportTotal,
                descriptorExact = entry.totalFrozen,
            )
            if (downloaded > 0L && downloaded >= total) {
                repo.markProgress(id, downloaded, downloaded, totalExact = true, generation = gen)
                notifyProgress(id, entry, downloaded, downloaded)
            }
            // Lane 5: durable before the completion gate + READY.
            syncOutput(output)
            output?.close()
            output = null
            // Audit critical 9: never mark a partial or empty file READY — the post-write gate
            // (see singlePathGateFailure) judges what actually arrived, in order: byte-count /
            // content-type, then the container sniff, then the saved length the segmented merge
            // already checked (1-18 / 1-20). Any failure deletes the output so a resume starts
            // clean. 9 Dec 2026 (unknown-size completion, G6): reaching here means the read
            // loop ended on a clean EOF — a dropped connection or truncated body throws into
            // the catch below instead — so a total-less transfer proves completeness here
            // (clean end + playable type + video container + saved length == bytes written)
            // and may land READY with its final size set to the actual bytes.
            val gateFailure = singlePathGateFailure(
                downloaded, total, contentType, entry.fileName,
                readHeadBytes(target.uri), outputLength(target),
                streamEndedCleanly = true,
            )
            if (gateFailure != null) {
                markPartialKeepBytes(
                    id, downloaded, total,
                    gateFailure.message + " Saved part is safe; tap Continue to try again.",
                    gateFailure.kind, gen,
                )
                return@withContext
            }
            if (!extractorProvesPlayable(target.uri)) {
                markPartialKeepBytes(
                    id, downloaded, total,
                    "Saved file could not be checked. Tap Continue to try again.",
                    DeviceDownloadErrorKind.INCOMPLETE_FILE, gen,
                )
                return@withContext
            }
            val renamed = renameToProvenContainer(id, entry, target)
            if (renamed == null) {
                markPartialKeepBytes(
                    id, downloaded, total,
                    repo.entity(id)?.renameWarning
                        ?: "Download could not be saved the right way. Saved part is safe; tap Continue to try again.",
                    DeviceDownloadErrorKind.SAVE_FAILED, gen,
                )
                return@withContext
            }
            val (finalUri, finalMime) = renamed
            if (!finalizeOutput(finalUri, finalMime)) {
                markPartialKeepBytes(
                    id, downloaded, total,
                    "The download could not be saved. Saved part is safe; tap Continue to try again.",
                    DeviceDownloadErrorKind.SAVE_FAILED, gen,
                )
                return@withContext
            }
            repo.markReady(id, downloaded, total, finalUri.toString(), generation = gen)
            // Smart downloader: the watched bytes now live in the public
            // download, so the private cache copy must not duplicate the
            // storage. Failure/cancel keeps the pin (and the task) so a
            // retry still reuses the bytes.
            if (entry.reusedBytes > 0) {
                runCatching {
                    cacheCoordinator.cancelTaskForSourceKey(KeepIdentity.sourceKeyFor(entry.handle))
                }
            }
            dataUsageTracker.flush()
            serverSettingsRepository.clearDownloadDeferral(id)
            notifyCompleted(entry)
        } catch (cancelled: CancellationException) {
            closeQuietly(output)
            // The coroutine owns the exact byte count it wrote, so its pause offset is the only
            // authoritative one. The service's pause handler already stamped PAUSED with a value
            // from the throttled snapshot (up to NOTIFY_INTERVAL_MS + one chunk behind this
            // local); overwriting it here is what keeps a resumed Range request aligned with the
            // file's real end. A resumed download opens in append mode, so an offset SHORTER
            // than the file duplicates the gap between the two inside the video — which is why
            // this write must not be skipped just because the state already reads PAUSED.
            // A deleted row (cancel) is gone from the store, so it is not resurrected here.
            if (repo.entity(id) != null) {
                repo.markPaused(id, downloaded, generation = gen)
            }
            throw cancelled
        } catch (changed: DownloadValidatorChangedException) {
            // Proven changed file under saved bytes: discard the
            // old head and restart from zero on the new
            // representation, same drive and generation. The
            // reset also clears the old validator, so the fresh
            // fetch records the new one at zero bytes.
            closeQuietly(output)
            output = null
            if (!repo.isCurrentGeneration(id, gen)) return@withContext
            repo.resetResume(id)
            val fresh = repo.entity(id) ?: return@withContext
            if (fresh.state == DeviceDownloadState.PAUSED) return@withContext
            downloadSingle(
                id, fresh.copy(bytesDownloaded = 0L),
                allowCrossProtocol = allowCrossProtocol,
                reMintTried = reMintTried,
                driveRetriesUsed = driveRetriesUsed,
                generation = gen,
            )
        } catch (failure: Throwable) {
            closeQuietly(output)
            val now = repo.entity(id)
            // 3 Dec 2026: a call cancelled on pause throws a bare
            // "Canceled" IOException out of the blocked read. The call
            // itself says it was cancelled, so this is a pause, not a
            // failure — no dependence on whether the job's cancellation
            // has landed yet. The row keeps the pause the viewer asked
            // for (and the exact byte count, for a clean Range resume).
            if (now != null && fetchCall?.isCanceled() == true) {
                repo.markPaused(id, downloaded, generation = gen)
                return@withContext
            }
            if (now != null && now.state != DeviceDownloadState.PAUSED) {
                closeQuietly(output); output = null
                val failureKind = downloadFailureKind(failure)
                // Range proof: a 416 whose Content-Range names
                // exactly the saved length proves the approx-total
                // partial was in fact complete — finish offline
                // through the same gates. Any other 416 falls
                // through to the re-mint below, never a same-URL
                // retry loop at EOF.
                val proofTarget = target
                if (proofTarget != null && failure is DownloadHttpException &&
                    rangeNotSatisfiableProvesComplete(
                        failure.code, failure.contentRange,
                        downloaded, outputLength(proofTarget),
                    )
                ) {
                    finishCompleteOnDisk(
                        id, entry, proofTarget, downloaded, downloaded, gen,
                    )
                    return@withContext
                }
                // Dead link (404/410) first: re-mint in-drive from
                // the checkpoint (fresh URL, Range-resume, bytes
                // kept; recipe rows mint at zero bytes too) before
                // any cross-protocol switch discards low bytes.
                // One re-mint per invocation.
                var reMintAttempted = reMintTried
                if (failureKind == DeviceDownloadErrorKind.LINK_EXPIRED &&
                    !reMintAttempted && isReMintableFailure(failure)
                ) {
                    reMintAttempted = true
                    val fresh = remintProgressiveInDrive(
                        id, entry, downloaded, total,
                    )
                    if (fresh != null) {
                        downloadSingle(
                            id, fresh,
                            allowCrossProtocol = allowCrossProtocol,
                            reMintTried = true,
                            driveRetriesUsed = driveRetriesUsed,
                            generation = gen,
                        )
                        return@withContext
                    }
                }
                // Stall/403 at low bytes — or a dead link whose
                // re-mint failed/was spent: same band/language copy
                // in the other protocol beats dying on this host.
                if (tryTransferFallback(
                        id, "progressive", downloaded,
                        failureKind, allowCrossProtocol,
                    )
                ) {
                    return@withContext
                }
                // 9 Dec 2026 (re-mint, G2): the transfer outlived its
                // signed URL (403, a non-proof 416, a mid-body drop)
                // — mint a FRESH URL for the same pinned copy/handle
                // once and Range-resume from the checkpoint instead
                // of retrying the dead URL or restarting from zero.
                // A fresh URL that still answers non-206 to the
                // Range restarts from zero there, as last resort.
                if (!reMintAttempted && isReMintableFailure(failure)) {
                    val fresh = remintProgressiveInDrive(
                        id, entry, downloaded, total,
                    )
                    if (fresh != null) {
                        downloadSingle(
                            id, fresh,
                            allowCrossProtocol = allowCrossProtocol,
                            reMintTried = true,
                            driveRetriesUsed = driveRetriesUsed,
                            generation = gen,
                        )
                        return@withContext
                    }
                }
                // 3956: a transient mid-transfer drop (the classic
                // attempt-burner) retries in-drive from the saved
                // offset. Same-URL retry is for transient drops /
                // 429 / 5xx only — a 403/404/410/416 answer is
                // never re-pressed on the URL that just refused.
                // The row's byte count must name the exact file
                // length first, or the resume gate restarts from
                // zero — markProgress stamps the authoritative
                // count before the recursive drive.
                if (failure is IOException &&
                    sameUrlRetryAllowed(failure) &&
                    shouldRetryDriveInPlace(failureKind, driveRetriesUsed)
                ) {
                    repo.markProgress(id, downloaded, total, generation = gen)
                    delay(driveRetryBackoffMs(failureKind, driveRetriesUsed))
                    val fresh = repo.entity(id)
                    if (fresh != null && fresh.state != DeviceDownloadState.PAUSED) {
                        downloadSingle(
                            id, fresh.copy(bytesDownloaded = downloaded),
                            allowCrossProtocol = allowCrossProtocol,
                            reMintTried = reMintTried,
                            driveRetriesUsed = driveRetriesUsed + 1,
                            generation = gen,
                        )
                        return@withContext
                    }
                }
                // The real exception, not the default sentence: a disk-full
                // failure and a network failure must not store the same words.
                // The message stays the stored diagnostic; the row paints the
                // mapped sentence for the kind, never this string.
                val reason = failure.message?.takeIf { it.isNotBlank() }
                    ?: "Download stopped before it finished."
                repo.markFailed(
                    id, downloaded, total, reason,
                    errorKind = downloadFailureKind(failure), generation = gen,
                )
                notifyFailed(now, downloaded, total, reason)
            }
        }
    }

    private data class OutputTarget(val uri: Uri, val isMediaStore: Boolean)

    private fun prepareOutput(entry: DeviceDownloadEntity): OutputTarget {
        // In-app only (18 Dec 2026): new downloads land in app-private
        // storage, never Movies/Downloads. An existing URI (including
        // a pre-change public file) is reused so resume never restarts.
        // F3 (27 Dec 2026): app-private file targets write
        // `<fileName>.part`; the final name appears only at the
        // completion rename after sync/sniff/probe/length gates,
        // immediately before READY. MediaStore (content) rows keep
        // IS_PENDING atomicity and are reused untouched, as are
        // legacy files outside the app-private downloads dir.
        val existing = entry.localUri
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?.takeIf { it.scheme == "content" || it.scheme == "file" }
        if (existing != null && existing.scheme == "content") {
            return OutputTarget(existing, true)
        }
        val finalFile = appPrivateFile(finalFileName(entry.fileName))
        val partFile = File(finalFile.parentFile, partFileName(finalFile.name))
        val localFile = existing?.path?.let { File(it) }
        if (localFile != null &&
            localFile.parentFile?.absolutePath != finalFile.parentFile?.absolutePath
        ) {
            return OutputTarget(existing, false)
        }
        // Same dir, older container name: a `.part` there is this
        // row's resume bytes; a final name there is adopted below.
        if (localFile != null && localFile.exists() &&
            localFile.name != finalFile.name && localFile.name != partFile.name &&
            localFile.name.endsWith(PART_SUFFIX)
        ) {
            return OutputTarget(Uri.fromFile(localFile), false)
        }
        finalFile.parentFile?.mkdirs()
        // Same dir, older final name, no .part yet: those bytes are
        // this row's legacy partial under its old container name.
        if (localFile != null && localFile.exists() &&
            localFile.name != finalFile.name && localFile.name != partFile.name &&
            !partFile.exists() && !finalFile.exists() &&
            entry.state != DeviceDownloadState.READY
        ) {
            if (localFile.renameTo(partFile)) {
                syncParentDirBestEffort(partFile)
                return OutputTarget(Uri.fromFile(partFile), false)
            }
            return OutputTarget(Uri.fromFile(localFile), false)
        }
        val decision = partTargetDecision(
            isReady = entry.state == DeviceDownloadState.READY,
            localName = localFile?.name,
            partLength = if (partFile.exists()) partFile.length() else -1L,
            finalLength = if (finalFile.exists()) finalFile.length() else -1L,
            ledgerBytes = entry.bytesDownloaded,
        )
        return when (decision) {
            PartTargetDecision.USE_PART,
            PartTargetDecision.CREATE_PART -> {
                if (!partFile.exists()) partFile.createNewFile()
                OutputTarget(Uri.fromFile(partFile), false)
            }
            PartTargetDecision.ADOPT_FINAL_TO_PART -> {
                // Legacy final-name partial becomes the .part; a
                // stale shorter .part it replaces was judged the
                // loser by the decision above. Rename failure keeps
                // writing the final file rather than losing bytes —
                // the completion gates still judge before READY.
                if (partFile.exists()) partFile.delete()
                if (finalFile.renameTo(partFile)) {
                    syncParentDirBestEffort(partFile)
                    OutputTarget(Uri.fromFile(partFile), false)
                } else {
                    OutputTarget(Uri.fromFile(finalFile), false)
                }
            }
            PartTargetDecision.USE_FINAL_COMPLETED,
            PartTargetDecision.USE_EXISTING_FINAL ->
                OutputTarget(Uri.fromFile(finalFile), false)
        }
    }

    /** The destination's current byte length, or -1 when the provider will not say. */
    private fun outputLength(target: OutputTarget): Long = when {
        !target.isMediaStore -> runCatching { File(requireNotNull(target.uri.path)).length() }.getOrDefault(-1L)
        else -> runCatching {
            contentResolver.openAssetFileDescriptor(target.uri, "r")?.use { afd ->
                if (afd.length >= 0) afd.length else -1L
            } ?: -1L
        }.getOrDefault(-1L)
    }

    /**
     * Lane 5 fsync/atomic: flush + fd.sync() before any claim that
     * bytes are saved (READY stamp, seeded prefix, merged file).
     * Both output kinds are [FileOutputStream]s — the app-private
     * file directly, MediaStore via ParcelFileDescriptor's
     * AutoCloseOutputStream — so the fd is always reachable. A sync
     * failure throws: the caller's gate then keeps the row PARTIAL
     * with bytes kept instead of stamping READY over cache-only
     * bytes that power loss would zero.
     */
    private fun syncOutput(out: OutputStream?) {
        out ?: return
        out.flush()
        (out as? FileOutputStream)?.fd?.sync()
    }

    private fun openOutput(uri: Uri, append: Boolean): OutputStream {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
            val mode = if (append) "wa" else "w"
            return contentResolver.openOutputStream(uri, mode)
                ?: throw IOException("could not open the download destination")
        }
        val file = File(requireNotNull(uri.path))
        return FileOutputStream(file, append)
    }

    /**
     * Clear IS_PENDING (or scan the file) so the download is visible in the
     * Local library. Returns true when the entry was made visible. 3 Dec
     * 2026 (inventory 1-18): this used to swallow the update in runCatching
     * and return Unit, so a silent finalize failure left the row pending
     * and invisible while the download was marked READY; a failed update
     * (no row matched, or the update threw) is now a failed save. The
     * pre-Q scan path has no success signal, so it stays best-effort and
     * returns true.
     */
    private fun finalizeOutput(uri: Uri, mime: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            val updated = runCatching { contentResolver.update(uri, values, null, null) }.getOrDefault(-1)
            return updated > 0
        }
        // App-private file: playable in-app offline, never scanned
        // into the public library.
        return true
    }

    /**
     * The first bytes of a saved destination, for the container sniff
     * ([containerHeadLooksLikeVideo]) — empty when the file is unreadable,
     * which the sniff treats as "not a video container". A few KB only,
     * never the whole file.
     */
    private fun readHeadBytes(uri: Uri, maxBytes: Int = CONTAINER_HEAD_BYTES): ByteArray =
        runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                val head = ByteArray(maxBytes)
                var read = 0
                while (read < maxBytes) {
                    val n = input.read(head, read, maxBytes - read)
                    if (n < 0) break
                    read += n
                }
                head.copyOf(read)
            } ?: ByteArray(0)
        }.getOrDefault(ByteArray(0))

    private fun appPrivateFile(fileName: String): File = File(
        File(getExternalFilesDir(null) ?: filesDir, "downloads"),
        fileName.substringAfterLast('/').substringAfterLast('\\'),
    )

    private fun totalBytes(contentRange: String?, contentLength: Long, already: Long): Long {
        contentRange?.substringAfterLast('/')?.trim()?.toLongOrNull()?.takeIf { it > 0 }
            ?.let { return it }
        if (contentLength > 0) return already + contentLength
        return 0L
    }

    private fun closeQuietly(output: OutputStream?) {
        runCatching { output?.close() }
    }

    // ── notification ────────────────────────────────────────────────────────────

    private fun ensureForeground(id: String, claimText: String = "Preparing") {
        if (foreground) return
        // Synchronous claim with a generic notice: no ledger read
        // on the caller's thread, so onStartCommand can claim
        // foreground at once for every action. The row's real
        // title and progress replace it from the IO scope below,
        // and the pump's progress notice overwrites it again.
        // Crash safety: Android can refuse the foreground claim
        // (background-start limits, type permission). Refusal must
        // stop the service, never crash the app or leave a started
        // service that misses its foreground deadline.
        val claimed = runCatching {
            ServiceCompat.startForeground(
            this, NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Downloads")
                .setContentText(claimText)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
            )
        }
        if (claimed.isFailure) {
            claimed.exceptionOrNull()?.let {
                CrashRecorder.recordCaught("download-foreground", it)
            }
            foreground = false
            stopSelf()
            return
        }
        foreground = true
        if (id.isNotBlank()) {
            scope.launch {
                val entry = repo.entity(id) ?: return@launch
                if (!foreground) return@launch
                if (!foregroundRepaintAllowed(entry.state)) return@launch
                // Lane 2144 race: cancel/remove/pause/terminal can
                // land between the fetch above and this notify, and
                // the stale snapshot then repaints a notice for a
                // download that no longer exists (notifyProgress
                // already re-reads for exactly this). Re-read right
                // before notify and paint only the fresh row.
                val fresh = repo.entity(id) ?: return@launch
                if (!foreground) return@launch
                if (!foregroundRepaintAllowed(fresh.state)) return@launch
                notifications.notify(
                    NOTIFICATION_ID,
                    buildNotification(
                        fresh, fresh.state,
                        fresh.bytesDownloaded, fresh.bytesTotal,
                    ),
                )
            }
        }
    }

    private fun notifyProgress(
        id: String,
        entry: DeviceDownloadEntity,
        downloaded: Long,
        total: Long,
    ) {
        // A removed/cancelled row never repaints the notice from a
        // stale snapshot the dying drive still holds.
        val current = repo.entity(id) ?: return
        if (!foreground || current.state == DeviceDownloadState.PAUSED) return
        val active = synchronized(pumpLock) { activeIds.toList() }
        if (active.size > 1) {
            // One shared notification for parallel titles: combined
            // percent when every total is known, count-only otherwise.
            val rows = active.mapNotNull { repo.entity(it) }
            if (rows.isNotEmpty() && rows.all {
                    it.bytesTotal > 0L && it.bytesDownloaded >= it.bytesTotal
                }
            ) {
                notifications.notify(
                    NOTIFICATION_ID,
                    NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.stat_sys_download)
                        .setContentTitle("Finishing ${rows.size} titles…")
                        .setContentText("Saving — almost done")
                        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                        .setProgress(0, 0, true)
                        .setOngoing(true)
                        .setOnlyAlertOnce(true)
                        .setContentIntent(openAppIntent())
                        .build(),
                )
                return
            }
            val rawAggregate = DownloadConcurrency.aggregatePercent(
                rows.map { it.bytesDownloaded to it.bytesTotal },
            )
            val percent = rawAggregate?.let { raw ->
                val ids = rows.map { it.id }.toSet()
                val summedBytes = rows.sumOf { it.bytesDownloaded }
                val prev = aggregatePercentMark
                    ?.takeIf { it.first == ids }
                    ?.let { it.second to it.third }
                val mark = monotonicPercentFloor(
                    prev, raw, summedBytes, DeviceDownloadState.DOWNLOADING,
                )
                aggregatePercentMark = Triple(ids, mark.first, mark.second)
                maxOf(raw, mark.first)
            }
            val (speed, eta) = DownloadConcurrency.aggregateSpeedEta(
                rows.map { it.bytesDownloaded to it.bytesTotal },
                rows.map { repo.liveRate(it.id)?.first ?: 0L },
            )
            val speedText = if (speed > 0L) {
                " · " + DownloadSpeed.formatSpeed(speed) +
                    (DownloadSpeed.formatEta(eta)?.let { " · " + it.removePrefix("about ") } ?: "")
            } else {
                ""
            }
            notifications.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Downloading ${active.size} titles")
                    .setContentText(
                        if (percent != null) "$percent%$speedText"
                        else rows.joinToString(", ") { it.title } + speedText,
                    )
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setProgress(100, percent ?: 0, percent == null)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openAppIntent())
                    .addAction(0, "Pause all", serviceIntent(ACTION_PAUSE_ALL, ""))
                    .build(),
            )
            return
        }
        notifications.notify(
            NOTIFICATION_ID,
            buildNotification(current, DeviceDownloadState.DOWNLOADING, downloaded, total),
        )
    }

    private fun notifyPaused(entry: DeviceDownloadEntity) {
        if (repo.entity(entry.id) == null) return
        // Lane3: pausing one of two parallel titles must not detach
        // the foreground service the other title still needs.
        val othersActive = synchronized(pumpLock) { activeIds.any { it != entry.id } }
        if (foreground && !othersActive) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            foreground = false
        }
        if (othersActive) {
            // Summary lives on its own id, so it can stay truthful
            // beside the shared progress notice without overwriting it.
            notifyPausedSummary()
            return
        }
        // Lane9c: one paused title or many, the same summary with a
        // Resume / Resume-all tap — never a lone notice that hides the
        // other paused titles behind it.
        if (!notifyPausedSummary()) {
            notifications.notify(
                NOTIFICATION_ID,
                buildNotification(entry, DeviceDownloadState.PAUSED, entry.bytesDownloaded, entry.bytesTotal),
            )
        }
    }

    /**
     * Lane9c: post (or clear) the paused-summary notification from the
     * ledger's current paused rows. Returns true when a summary was
     * posted. Separate notification id: finishIfIdle removes the
     * foreground notice, and the summary must survive it. Dismissible,
     * public on the lock screen like the progress notice, one
     * Resume-all action.
     */
    private fun notifyPausedSummary(): Boolean {
        val paused = repo.downloads.value.filter {
            it.state == DeviceDownloadState.PAUSED &&
                it.pauseKind != DeviceDownloadPauseKind.PREPARING
        }
        val title = DownloadConcurrency.pausedSummaryTitle(paused.size)
        if (title == null) {
            notifications.cancel(PAUSED_NOTIFICATION_ID)
            return false
        }
        val saved = paused.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
        notifications.notify(
            PAUSED_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(
                    DownloadConcurrency.pausedSummaryText(
                        paused.map { it.title },
                        formatBytes(saved),
                    ),
                )
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(openAppIntent())
                .addAction(
                    0,
                    DownloadConcurrency.resumeAllActionLabel(paused.size),
                    serviceIntent(ACTION_RESUME_ALL, ""),
                )
                .build(),
        )
        return true
    }

    private fun notifyPartial(entry: DeviceDownloadEntity, downloaded: Long, total: Long) {
        if (repo.entity(entry.id) == null) return
        notifications.notify(
            terminalNotificationId(entry.id),
            buildNotification(entry, DeviceDownloadState.PARTIAL, downloaded, total),
        )
    }

    private fun notifyFailed(
        entry: DeviceDownloadEntity,
        downloaded: Long,
        total: Long,
        reason: String? = null,
    ) {
        if (repo.entity(entry.id) == null) return
        // APP-13: the failed download joins the diagnostics timeline with
        // its title, print label (quality language), bytes, and the failure
        // reason — never the raw exception, never the URL. The reason is
        // passed explicitly because one call site notifies with the
        // pre-failure entity snapshot, whose stored error is stale.
        DiagnosticsBus.recordDownload(
            severity = DiagnosticsSeverity.ERROR,
            summary = "Download stopped: ${entry.title}",
            title = entry.title,
            quality = entry.printLabel.takeIf { it.isNotBlank() },
            detail = "$downloaded of $total bytes",
            error = reason ?: entry.error,
            host = entry.hostName,
        )
        notifications.notify(
            terminalNotificationId(entry.id),
            buildNotification(entry, DeviceDownloadState.FAILED, downloaded, total),
        )
    }

    private fun terminalNotificationId(id: String): Int {
        val othersActive = synchronized(pumpLock) { activeIds.any { it != id } }
        return if (DownloadConcurrency.terminalUsesSeparateNotification(othersActive)) {
            FAILED_NOTIFICATION_ID
        } else {
            NOTIFICATION_ID
        }
    }

    private fun notifyCompleted(entry: DeviceDownloadEntity) {
        if (repo.entity(entry.id) == null) return
        // APP-13: the completed download joins the timeline (INFO — the
        // Problems tab never shows it, the Timeline does).
        DiagnosticsBus.recordDownload(
            severity = DiagnosticsSeverity.INFO,
            summary = "Download complete: ${entry.title}",
            title = entry.title,
            host = entry.hostName,
        )
        notifications.notify(COMPLETE_NOTIFICATION_ID, completedNotification(entry.title))
    }

    private fun buildNotification(
        entry: DeviceDownloadEntity,
        state: DeviceDownloadState,
        downloaded: Long,
        total: Long,
    ): Notification {
        // 3902: one denominator — the ledger's CURRENT frozen total
        // (the caller's entry snapshot can predate it), never a raw
        // progress tick's estimate. Row and notification agree.
        val ledger = repo.entity(entry.id) ?: entry
        val frozenTotal = ledger.bytesTotal.takeIf { it > 0 } ?: total
        // Monotonic % (31 Dec 2026): same high-water floor as the
        // Downloads row — a growing HLS total never drags the
        // notification percent backwards (earnvids 98% -> 75%).
        val percent = if (frozenTotal > 0) {
            repo.displayPercent(entry.id, downloaded, frozenTotal, state)
        } else {
            0
        }
        val text = when (state) {
            DeviceDownloadState.QUEUED -> "Waiting"
            // Phase 4 (Downloads #6): the same percent + bytes + speed +
            // ETA as the row — never percent alone.
            DeviceDownloadState.DOWNLOADING -> {
                val (rate, eta) = repo.liveRate(entry.id) ?: (0L to null)
                downloadNotificationText(downloaded, frozenTotal, rate, eta, ledger.totalApprox, percent)
            }
            DeviceDownloadState.PAUSED -> "Paused — ${formatBytes(downloaded)} saved"
            DeviceDownloadState.READY -> savedNotificationText(ledger.localUri)
            DeviceDownloadState.FAILED -> "Stopped — open Downloads to continue"
            DeviceDownloadState.PARTIAL -> "Half saved — tap Retry to finish"
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(entry.title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            // D6: a download's notification is public on the lock screen —
            // progress + Pause/Cancel actions, not a hidden "content
            // hidden" stub. (No MediaSession chip: the notification carries
            // no media session, so there is nothing more to surface.)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent())
            .setOngoing(state == DeviceDownloadState.DOWNLOADING ||
                state == DeviceDownloadState.QUEUED)
        if (state == DeviceDownloadState.DOWNLOADING && frozenTotal > 0 &&
            downloaded >= frozenTotal
        ) {
            // Finalization has no honest percent: indeterminate.
            builder.setProgress(0, 0, true)
        } else if (state == DeviceDownloadState.DOWNLOADING && frozenTotal > 0) {
            builder.setProgress(100, percent, false)
        } else if (state == DeviceDownloadState.DOWNLOADING) {
            builder.setProgress(0, 0, true)
        }
        when (state) {
            DeviceDownloadState.DOWNLOADING, DeviceDownloadState.QUEUED ->
                builder.addAction(0, "Pause", serviceIntent(ACTION_PAUSE, entry.id))
            DeviceDownloadState.PAUSED, DeviceDownloadState.FAILED, DeviceDownloadState.PARTIAL ->
                builder.addAction(0, "Continue", resumeIntent(entry.id))
            else -> Unit
        }
        builder.addAction(0, "Cancel", serviceIntent(ACTION_CANCEL, entry.id))
        return builder.build()
    }

    private fun completedNotification(title: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(completedNotificationText())
            .setAutoCancel(true)
            // D6: the completion notice is public on the lock screen too.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent())
            .build()

    // Perf lane D: progress paints every 250 ms per title (D8),
    // and every paint rebuilt three PendingIntents — each a
    // binder call into system_server — for intents that never
    // change. Cache them per action+id (the open-app intent is
    // constant); the paint rate and look are unchanged. The map
    // dies with the service and is capped so a long session with
    // many titles cannot grow it without bound; clearing only
    // drops our references, posted notifications keep theirs.
    private val pendingIntentCache = ConcurrentHashMap<String, PendingIntent>()

    private fun cachedPendingIntent(
        key: String,
        create: () -> PendingIntent,
    ): PendingIntent {
        pendingIntentCache[key]?.let { return it }
        if (pendingIntentCache.size > 64) pendingIntentCache.clear()
        return pendingIntentCache.computeIfAbsent(key) { create() }
    }

    private fun serviceIntent(action: String, id: String): PendingIntent =
        cachedPendingIntent("$action|$id") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    this,
                    (action + id).hashCode(),
                    Intent(this, DownloadService::class.java)
                        .setAction(action).putExtra(EXTRA_ID, id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else PendingIntent.getService(
                this,
                (action + id).hashCode(),
                Intent(this, DownloadService::class.java)
                    .setAction(action).putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

    private fun resumeIntent(id: String): PendingIntent =
        serviceIntent(ACTION_START, id)

    private fun openAppIntent(): PendingIntent =
        cachedPendingIntent("open-app") {
            val launch = packageManager.getLaunchIntentForPackage(packageName)
                ?: Intent(this, MainActivity::class.java)
            launch.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            PendingIntent.getActivity(
                this,
                0,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

    private fun finishIfIdle() {
        synchronized(pumpLock) {
            if (activeIds.isNotEmpty()) return
        }
        val pending = nextStartableQueued()
        if (pending != null) {
            synchronized(pumpLock) { if (!queue.contains(pending.id)) queue.addLast(pending.id) }
            pump()
            return
        }
        if (foreground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foreground = false
        }
        stopSelf()
    }

    /** finishIfIdle for a caller already holding pumpLock (pump's empty pick). */
    private fun finishIfIdleLocked() {
        if (activeIds.isNotEmpty()) return
        // No startable row and nothing active: the service is done.
        // stopSelf/foreground release run outside the lock via a launch
        // so a start intent racing this cannot be stopped under it.
        scope.launch { finishIfIdle() }
    }

    companion object {
        private const val CHANNEL_ID = "radd_downloads"

        /** "450 MB", "1.0 GB" — the one formatter the rows use. */
        internal fun formatBytes(bytes: Long): String =
            com.raddstream.app.player.QualityOption.formatBytes(bytes)

        /**
         * DL-1 (7 Dec 2026): whether a failure is a full disk (ENOSPC) —
         * the write threw "No space left on device", or an ErrnoException
         * carrying errno 28 is somewhere in the cause chain (MediaStore
         * wraps the errno this way). A disk-full write and a network drop
         * must never store the same kind: the first is a save failure, the
         * second a transfer failure, and the row paints a different
         * sentence for each. Pure, so a unit test pins it.
         */
        internal fun isNoSpaceLeftOnDevice(failure: Throwable): Boolean {
            var current: Throwable? = failure
            while (current != null) {
                val errno = current as? android.system.ErrnoException
                if (errno != null && errno.errno == android.system.OsConstants.ENOSPC) return true
                if (current.message?.contains("no space left on device", ignoreCase = true) == true) return true
                current = current.cause
            }
            return false
        }

        /**
         * Phase 4 (Downloads #5): a download failure → its stable kind.
         * A 404/410 means the banked link is dead (retry must re-resolve);
         * 403 is a refusal, not a retry; 429 is honoured, never hammered;
         * anything else is a dropped transfer. DL-1 (7 Dec 2026): a full
         * disk is checked FIRST — a mid-write ENOSPC is a failed save
         * ("Could not save the file on this device. Check storage and
         * retry."), never a transfer failure, whatever else the exception
         * carries. Pure, so a unit test pins it.
         */
        internal fun downloadFailureKind(failure: Throwable): String = when {
            isNoSpaceLeftOnDevice(failure) -> DeviceDownloadErrorKind.SAVE_FAILED
            failure is DownloadHttpException -> when (failure.code) {
                404, 410 -> DeviceDownloadErrorKind.LINK_EXPIRED
                403 -> DeviceDownloadErrorKind.HOST_REFUSED
                429 -> DeviceDownloadErrorKind.RATE_LIMITED
                else -> DeviceDownloadErrorKind.TRANSFER_FAILED
            }
            else -> DeviceDownloadErrorKind.TRANSFER_FAILED
        }

        /**
         * Log-safe transfer-failure line: closed kind + HTTP status
         * (own code or cause-chain refusal) + exception simple name
         * only. Message stays out — it can carry a signed address.
         * A stopped download must classify from logcat alone:
         * refused vs rate-limited vs expired vs save vs transfer.
         */
        internal fun downloadFailureDiagnosticLine(failure: Throwable): String {
            val http = (failure as? DownloadHttpException)?.code
                ?: com.raddstream.app.player.PlaybackErrorClass.httpStatusOf(failure)
            return "kind=" + downloadFailureKind(failure) +
                " http=" + http +
                " cause=" + (failure.javaClass.simpleName ?: "unknown")
        }


        /**
         * 9 Dec 2026 (re-mint, G2): may this failure be an expired mint
         * worth one re-resolve of the same handle? A 403/404/410 from the
         * first fetch is the signed URL dying (a host answers an expired
         * presigned URL with 403; the redirector answers a dead handle
         * with 404/410), and a mid-body [IOException] is the open
         * connection dying under a transfer that outlived its mint. A 429
         * is NOT re-mintable — the bucket is full, re-pressing is the
         * hammering the rate limit exists to stop — and neither is a
         * 5xx the first fetch already retried three times, nor a
         * non-IO failure (save errors, bugs). Pure, so a unit test pins it.
         */
        internal fun isReMintableFailure(failure: Throwable): Boolean = when (failure) {
            // 416 joins when it is not completion proof (the catch
            // checks the Content-Range proof first): the Range the
            // dead URL refused may land on a fresh mint.
            // 409 joins (31 Dec 2026): play re-mints same recipe on
            // pre-frame 409; download re-pressed the same URL and
            // never re-minted. Conflict = fresh mint, not same URL.
            is DownloadHttpException -> failure.code == 403 || failure.code == 404 ||
                failure.code == 409 || failure.code == 410 || failure.code == 416
            // A full disk is an IOException too, but no re-resolve can fix
            // it — the save would fail again on the same bytes.
            is IOException -> !isNoSpaceLeftOnDevice(failure)
            else -> false
        }

        /**
         * May the SAME url be re-pressed after this failure? Only
         * transient shapes: a dropped connection, 429, 5xx. A
         * 403/404/410 answer is the URL refusing/dying — retrying
         * it unchanged can only refuse again, so those re-mint or
         * switch protocol instead. A non-proof 416 likewise never
         * loops at EOF. Pure, so a unit test pins it.
         */
        internal fun sameUrlRetryAllowed(failure: Throwable): Boolean = when (failure) {
            is DownloadHttpException -> failure.code != 403 && failure.code != 404 &&
                failure.code != 409 && failure.code != 410 && failure.code != 416
            is IOException -> !isNoSpaceLeftOnDevice(failure)
            else -> false
        }

        /**
         * Dead-link (404/410 → LINK_EXPIRED) in-drive recovery:
         * re-mint a fresh URL and resume from the checkpoint,
         * bounded by the in-drive retry budget, only when a fresh
         * mint is actually possible ([canRemint] — a recipe plan
         * for HLS; progressive/segmented attempt the mint and
         * fall through on failure). Pure.
         */
        internal fun shouldRemintDriveInPlace(
            errorKind: String?,
            driveRetriesUsed: Int,
            canRemint: Boolean,
            maxDriveRetries: Int = MAX_DRIVE_RETRIES,
        ): Boolean = canRemint &&
            driveRetriesUsed < maxDriveRetries &&
            errorKind == DeviceDownloadErrorKind.LINK_EXPIRED

        /**
         * Cross-protocol switch verdict: the stall/refusal rule
         * ([shouldTransferFallback]) plus a dead link at low
         * bytes — after its in-drive re-mint failed or was spent,
         * the same band/language copy in the other protocol beats
         * a FAILED row. Past the low-byte ceiling the checkpoint
         * bytes are worth keeping, so no switch. Pure.
         */
        internal fun shouldCrossProtocolFallback(
            errorKind: String?,
            bytesDownloaded: Long,
            allowCrossProtocol: Boolean,
        ): Boolean = shouldTransferFallback(
            errorKind, bytesDownloaded, allowCrossProtocol,
        ) || (allowCrossProtocol &&
            errorKind == DeviceDownloadErrorKind.LINK_EXPIRED &&
            bytesDownloaded in 0..TRANSFER_FALLBACK_MAX_BYTES)

        /**
         * A refused HLS drive keeps its partial whenever bytes
         * already landed (a resume checkpoint): refusal is a
         * verdict on the playlist, never a licence to delete the
         * viewer's saved segments. Zero bytes keeps the clean
         * FAILED-at-0 row. Pure.
         */
        internal fun hlsRefusedKeepsPartial(writtenBytes: Long): Boolean =
            writtenBytes > 0L

        /**
         * Phase 4 (Downloads #6): the foreground notification carries the
         * same percent + bytes + speed + ETA as the row — "Downloading 45% ·
         * 450 MB / 1.0 GB · 12.0 MB/s · about 1 min left" — never percent
         * alone. Pure, so a unit test pins it without a service.
         */
        internal fun downloadNotificationText(
            downloaded: Long,
            total: Long,
            bytesPerSec: Long,
            etaSeconds: Long?,
            totalApprox: Boolean = false,
            percentOverride: Int? = null,
        ): String {
            if (downloaded <= 0L && total <= 0L) return "Downloading — starting…"
            // APK4673: finalization stage named, never stuck 99%.
            if (total > 0L && downloaded >= total) {
                return "Finishing… · ${formatBytes(total)} saved"
            }
            val percent = if (total > 0) {
                // Downloading text only: cap at 99 until READY proof.
                // percentOverride carries the monotonic floor.
                "${(percentOverride ?: ((downloaded * 100) / total).toInt()).coerceIn(0, 99)}% · "
            } else {
                ""
            }
            val bytes = if (total > 0) {
                "${formatBytes(downloaded)} / ${if (totalApprox) "≈ " else ""}${formatBytes(total)}"
            } else {
                formatBytes(downloaded)
            }
            val speed = if (bytesPerSec > 0) {
                DownloadSpeed.formatSpeed(bytesPerSec) +
                    (DownloadSpeed.formatEta(etaSeconds)?.let { " · $it" } ?: "")
            } else {
                "checking…"
            }
            return "Downloading $percent$bytes · $speed"
        }

        /**
         * Smart downloader (8 Dec 2026): copy exactly [prefixBytes] from
         * [input] to [out] — the verified prefix [0, prefix), never more.
         * Cancellable: a pause mid-copy aborts at the next chunk. Pure
         * I/O, so a unit test pins it with byte-array streams (see
         * SmartDownloadCopyTest). An input that ends early throws: a
         * short copy must never pose as a proven prefix.
         */
        internal suspend fun copyPrefixBytes(input: InputStream, out: OutputStream, prefixBytes: Long) {
            val buffer = ByteArray(CHUNK_BYTES)
            var remaining = prefixBytes
            while (remaining > 0) {
                coroutineContext.ensureActive()
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) {
                    throw IOException("cache file ended at ${prefixBytes - remaining} of $prefixBytes bytes")
                }
                out.write(buffer, 0, read)
                remaining -= read
            }
        }

        private const val NOTIFICATION_ID = 7101
        private const val COMPLETE_NOTIFICATION_ID = 7102
        private const val FAILED_NOTIFICATION_ID = 7103
        /** Lane9c: paused summary; survives foreground-notice removal. */
        private const val PAUSED_NOTIFICATION_ID = 7104
        private const val EXTRA_ID = "download_id"
        private const val ACTION_START = "com.raddstream.app.downloads.START"
        /** Data Saver mode (Dec 2026): tap-to-override — start a deferred download now. */
        private const val ACTION_START_NOW = "com.raddstream.app.downloads.START_NOW"
        private const val ACTION_PAUSE = "com.raddstream.app.downloads.PAUSE"
        private const val ACTION_PAUSE_ALL = "com.raddstream.app.downloads.PAUSE_ALL"
        private const val ACTION_RESUME_ALL = "com.raddstream.app.downloads.RESUME_ALL"
        private const val ACTION_CANCEL = "com.raddstream.app.downloads.CANCEL"
        private const val ACTION_RESTART = "com.raddstream.app.downloads.RESTART"
        private const val SUBDIR = "RaddStream"
        /** Dispatcher caps: per-host must cover HLS window + segment workers. */
        internal const val DOWNLOAD_MAX_REQUESTS = 24
        internal const val DOWNLOAD_MAX_REQUESTS_PER_HOST = 16

        /**
         * Notification path truth: new downloads are app-private
         * (in-app Downloads), never Movies/. A legacy public
         * content:// file says only what is proven. Pure.
         */
        internal fun savedNotificationText(localUri: String?): String =
            if (localUri?.startsWith("content://") == true) {
                "Saved on this phone"
            } else {
                "Saved in RaddStream Downloads"
            }

        internal fun completedNotificationText(): String =
            "Download complete · Saved in RaddStream Downloads"
        private const val SEGMENT_DIR = "segmented"
        // Speed-max: 256 KB stream buffer (was 64 KB) — a quarter
        // of the read/write syscalls on the single and HLS paths.
        private const val CHUNK_BYTES = 256 * 1024

        /**
         * How many head bytes the container sniff reads — 4 KB covers
         * every magic below plus the EBML DocType ("matroska"/"webm")
         * that tells .mkv from .webm.
         */
        private const val CONTAINER_HEAD_BYTES = 4096
        // D8: the progress tick is 250 ms, not 750 — the row and the
        // notification track a moving download instead of jumping in
        // three-quarter-second steps.
        private const val NOTIFY_INTERVAL_MS = 250L

        // Single-connection fsync cadence: bytes-or-time, matching
        // the segmented journal's 4 MiB sync bound.
        private const val SYNC_EVERY_BYTES = 4L * 1024L * 1024L
        private const val SYNC_EVERY_MS = 1_000L

        /** Video filename extensions a generic-binary download may carry. */
        private val VIDEO_FILE_EXTENSIONS = setOf("mkv", "mp4", "webm", "avi", "mov", "ts", "flv")

        /**
         * 3 Dec 2026 (inventory 1-17): a completed download is playable media when the
         * transport reports a video MIME type, or when it says the generic binary type
         * (application/octet-stream — what real file hosts serve for .mkv) AND the
         * filename names a video file. The filename check is what keeps a .zip served
         * as octet-stream out (inventory 1-16): a .zip is never a playable download.
         * Parameters on the Content-Type ("; charset=…") are ignored; an empty type
         * proves nothing and is refused. Pure, so a unit test pins it.
         */
        internal fun isPlayableContentType(contentType: String, fileName: String): Boolean {
            if (contentType.startsWith("video/", ignoreCase = true)) return true
            val base = contentType.substringBefore(';').trim()
            if (!base.equals("application/octet-stream", ignoreCase = true)) return false
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return ext in VIDEO_FILE_EXTENSIONS
        }

        /** What an ACTION_START intent does with a row in [state]. Pure, so a test pins it. */
        internal fun startDecisionFor(state: DeviceDownloadState?): DownloadStartDecision = when (state) {
            DeviceDownloadState.QUEUED -> DownloadStartDecision.QUEUE
            DeviceDownloadState.PAUSED,
            DeviceDownloadState.FAILED,
            DeviceDownloadState.PARTIAL -> DownloadStartDecision.RESUME
            DeviceDownloadState.DOWNLOADING, DeviceDownloadState.READY, null -> DownloadStartDecision.IGNORE
        }

        /**
         * The first byte a `Content-Range: bytes <start>-<end>/<total>`
         * header names, or null when it names none. Pure, so a test pins it.
         */
        internal fun resumeContentRangeStart(header: String?): Long? =
            header?.trim()
                ?.removePrefix("bytes")?.trim()
                ?.substringBefore('-')?.trim()
                ?.toLongOrNull()?.takeIf { it >= 0 }

        /**
         * 3 Dec 2026 (inventory 1-17): whether a resume must restart from zero
         * instead of sending a Range. A stored offset that is not the
         * destination's exact length is a mismatch (append would duplicate or
         * gap the bytes); an offset already at or past the total has no
         * remainder left to fetch, so sending "bytes=<total>-" earns a 416 —
         * restart from zero whether the destination verifies or not. An
         * unmeasurable length (-1) is still trusted for a partial download.
         * Pure, so a unit test pins it.
         */
        /**
         * The total that may prove completion offline: the frozen
         * (exact) painted total, else the exact-total field. An
         * approximate total is never proof, in either direction.
         * Pure.
         */
        internal fun provenExactTotal(
            total: Long,
            totalFrozen: Boolean,
            exactTotalBytes: Long?,
        ): Long? = when {
            totalFrozen && total > 0L -> total
            exactTotalBytes != null && exactTotalBytes > 0L -> exactTotalBytes
            else -> null
        }

        /**
         * Complete bytes on disk against a PROVEN exact [total]:
         * finish offline, never Range at EOF. Exact equality
         * only — bytes past the proven total are a different/
         * corrupt file, not a complete one.
         */
        internal fun completeDownloadOnDisk(downloaded: Long, total: Long, onDisk: Long): Boolean =
            total > 0L && downloaded == total && onDisk == total

        /**
         * Offline-finish verdict for a ledger row: only an
         * exact/frozen total matching the saved length finishes
         * without a fetch. An approx partial (total above OR
         * below the saved bytes) must Range-fetch/resume and let
         * clean EOF / a 416 Content-Range prove completion —
         * never READY on the estimate. Pure.
         */
        internal fun completeDownloadOnDisk(
            downloaded: Long,
            total: Long,
            onDisk: Long,
            totalFrozen: Boolean,
            exactTotalBytes: Long?,
        ): Boolean = provenExactTotal(total, totalFrozen, exactTotalBytes)
            ?.let { completeDownloadOnDisk(downloaded, it, onDisk) }
            ?: false

        /** The total a 416 `Content-Range: bytes STAR/<total>` names, or null. Pure. */
        internal fun rangeNotSatisfiableTotal(header: String?): Long? =
            header?.trim()
                ?.removePrefix("bytes")?.trim()
                ?.takeIf { it.startsWith("*/") }
                ?.substringAfter('/')?.trim()
                ?.toLongOrNull()?.takeIf { it > 0L }

        /**
         * Range proof of completion: the server refused
         * `Range: bytes=<downloaded>-` with 416 and named a total
         * exactly equal to the saved length on disk. That — not
         * an approximate descriptor total — proves an approx
         * partial was complete. Pure.
         */
        internal fun rangeNotSatisfiableProvesComplete(
            code: Int,
            contentRange: String?,
            downloaded: Long,
            onDisk: Long,
        ): Boolean = code == 416 &&
            downloaded > 0L &&
            onDisk == downloaded &&
            rangeNotSatisfiableTotal(contentRange) == downloaded

        internal fun resumeNeedsRestart(downloaded: Long, total: Long, onDisk: Long): Boolean =
            when {
                downloaded <= 0L -> false
                downloaded >= total && total > 0 -> true
                onDisk >= 0 && onDisk != downloaded -> true
                else -> false
            }

        /**
         * Resume-restart verdict with total truth: only a proven
         * exact total at/past the saved offset restarts from
         * zero (no remainder / extra bytes). An approximate
         * total at/past the offset proves nothing — the resume
         * Range-fetches and clean EOF / 416 decides. A length
         * mismatch on disk always restarts. Pure.
         */
        internal fun resumeNeedsRestart(
            downloaded: Long,
            total: Long,
            totalFrozen: Boolean,
            exactTotalBytes: Long?,
            onDisk: Long,
        ): Boolean = when {
            downloaded <= 0L -> false
            onDisk >= 0 && onDisk != downloaded -> true
            else -> provenExactTotal(total, totalFrozen, exactTotalBytes)
                ?.let { downloaded >= it } ?: false
        }

        /**
         * Lane 3 (7 Dec 2026): whether a resume may try the resumable
         * switch. Only the resume the segmented fallback never sees: no
         * fallback ran (a resume with bytes and no journal runs no
         * segmented attempt, so `fellBack` stays false), bytes are
         * already on disk, and runner-ups exist to switch to. A fresh
         * download (zero bytes) has nothing to rescue, and a row with no
         * backups has nowhere to go. Pure, so a unit test pins it.
         */
        internal fun shouldAttemptResumeSwitch(
            fellBack: Boolean,
            bytesDownloaded: Long,
            backupHandles: List<String>,
        ): Boolean =
            !fellBack && bytesDownloaded > 0L && backupHandles.isNotEmpty()

        /**
         * Null when the transfer provably completed as video; otherwise the failure reason.
         *
         * 9 Dec 2026 (unknown-size completion, G6): a host that never
         * reports a size can still prove a complete download — when the
         * transfer's read loop reached a clean end of stream. The loop
         * only exits on EOF (`read < 0`); a dropped connection or a
         * truncated body throws into the catch instead, so reaching
         * this gate after the loop IS the completeness proof, together
         * with the playable content type and the container sniff the
         * gate already runs. [streamEndedCleanly] is false for every
         * caller that cannot prove a clean EOF (the segmented merge
         * always knows its total), so the old refusal is unchanged
         * there. Pure, so a unit test pins it.
         */
        internal fun completionDefect(
            downloaded: Long,
            total: Long,
            contentType: String,
            fileName: String = "",
            streamEndedCleanly: Boolean = false,
        ): String? =
            when {
                downloaded <= 0L -> "Downloaded nothing."
                total <= 0L && !streamEndedCleanly -> "The size wasn't reported, so this download can't be checked."
                downloaded < total -> "Incomplete: $downloaded of $total bytes."
                !isPlayableContentType(contentType, fileName) ->
                    "Unexpected content type: ${contentType.ifBlank { "none" }}."
                else -> null
            }

        /**
         * 3 Dec 2026 (inventory 1-18): whether the first bytes of a saved
         * file are a video container. The completion gate used to trust byte
         * counts and the Content-Type header only, so a stale/corrupt temp
         * file resumed from a persisted journal was marked READY and
         * ExoPlayer failed to parse it on local Play ("Playback failed.
         * Retry, or try another version."). The check accepts ANY known
         * video container and is never keyed off the filename extension:
         * the filename is mime-derived (an octet-stream .mkv is saved as
         * ".mp4" — see the 1-17 note in [isPlayableContentType]), so an
         * extension-keyed check would reject the very file 1-17 fixed.
         * Pure, so a unit test pins it.
         */
        /**
         * 3902: the proven container (extension, MIME) from the file's
         * own head bytes — never the enqueue-time guess. An octet-stream
         * .mkv saved as ".mp4" renames to .mkv; TS segments land .ts;
         * fMP4 lands .mp4. Null = no known video container. Pure.
         */
        internal fun provenContainer(head: ByteArray): Pair<String, String>? {
            if (containerHeadLooksLikeTs(head)) return "ts" to "video/mp2t"
            if (head.size >= 4 &&
                head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
                head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
            ) {
                val text = head.toString(Charsets.ISO_8859_1).lowercase()
                return if ("webm" in text && "matroska" !in text) {
                    "webm" to "video/webm"
                } else {
                    "mkv" to "video/x-matroska"
                }
            }
            if (head.size >= 12 &&
                head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() &&
                head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()
            ) {
                val brand = head.copyOfRange(8, 12).toString(Charsets.ISO_8859_1)
                return if (brand.startsWith("qt")) "mov" to "video/quicktime"
                else "mp4" to "video/mp4"
            }
            if (head.size >= 8 &&
                head[4] == 'w'.code.toByte() && head[5] == 'i'.code.toByte() &&
                head[6] == 'd'.code.toByte() && head[7] == 'e'.code.toByte()
            ) return "mov" to "video/quicktime"
            if (head.size >= 12 &&
                head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
                head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte() &&
                head[8] == 'A'.code.toByte() && head[9] == 'V'.code.toByte() &&
                head[10] == 'I'.code.toByte() && head[11] == ' '.code.toByte()
            ) return "avi" to "video/x-msvideo"
            if (head.size >= 3 &&
                head[0] == 'F'.code.toByte() && head[1] == 'L'.code.toByte() &&
                head[2] == 'V'.code.toByte()
            ) return "flv" to "video/x-flv"
            // ASF header GUID (WMV/WMA): 30 26 B2 75 8E 66 CF 11.
            if (head.size >= 8 &&
                head[0] == 0x30.toByte() && head[1] == 0x26.toByte() &&
                head[2] == 0xB2.toByte() && head[3] == 0x75.toByte()
            ) return "wmv" to "video/x-ms-wmv"
            if (head.size >= 4 &&
                head[0] == 'O'.code.toByte() && head[1] == 'g'.code.toByte() &&
                head[2] == 'g'.code.toByte() && head[3] == 'S'.code.toByte()
            ) return "ogv" to "video/ogg"
            // MPEG program stream pack header 00 00 01 BA.
            if (head.size >= 4 &&
                head[0] == 0.toByte() && head[1] == 0.toByte() &&
                head[2] == 1.toByte() && head[3] == 0xBA.toByte()
            ) return "mpg" to "video/mpeg"
            return null
        }

        /** 3902: file name with its extension replaced by the proven one. Pure. */
        internal fun fileNameWithExtension(fileName: String, extension: String): String {
            val stem = fileName.substringBeforeLast('.', fileName).ifBlank { "video" }
            return "$stem.$extension"
        }

        internal fun containerHeadLooksLikeVideo(head: ByteArray): Boolean {
            if (provenContainer(head) != null) return true
            // EBML: Matroska (.mkv) and WebM — the 1A 45 DF A3 magic.
            if (head.size >= 4 &&
                head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
                head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
            ) return true
            // ISO base media file format: .mp4 / .mov — "ftyp" (or the
            // "wide" box some .mov files start with) at offset 4, after a
            // 4-byte box size.
            if (head.size >= 8 &&
                head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() &&
                head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()
            ) return true
            if (head.size >= 8 &&
                head[4] == 'w'.code.toByte() && head[5] == 'i'.code.toByte() &&
                head[6] == 'd'.code.toByte() && head[7] == 'e'.code.toByte()
            ) return true
            // AVI: "RIFF" + 4-byte size + "AVI ".
            if (head.size >= 12 &&
                head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
                head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte() &&
                head[8] == 'A'.code.toByte() && head[9] == 'V'.code.toByte() &&
                head[10] == 'I'.code.toByte() && head[11] == ' '.code.toByte()
            ) return true
            return false
        }

        /**
         * HLS-to-file (9 Dec 2026): whether the first bytes of a saved file are an MPEG-TS
         * stream — the 0x47 sync byte at the start of every 188-byte packet. A head too
         * short to prove the second packet trusts the first sync byte alone. Pure, so a
         * unit test pins it.
         */
        internal fun containerHeadLooksLikeTs(head: ByteArray): Boolean {
            if (head.isEmpty() || head[0] != 0x47.toByte()) return false
            if (head.size < 189) return true
            return head[188] == 0x47.toByte()
        }

        /**
         * 3 Dec 2026 (inventory 1-18): whether a saved file's measured
         * length disagrees with the expected total. An unmeasurable length
         * (-1) is trusted — the same rule the resume path already uses —
         * so only a known mismatch fails the save. Pure, so a unit test
         * pins it.
         */
        /** Phase C pure extractor verdict. */
        internal fun extractorVerdict(
            trackMimes: List<String?>,
            durationsUs: List<Long?>,
        ): Boolean =
            // APK4673: a video track is the proof. Duration is
            // legitimately 0/unknown in fragmented MP4 (mvhd=0,
            // no mehd) and some MKV — requiring it failed a
            // complete save at 99% and Continue re-probed the
            // same bytes forever. Length + container gates ran
            // before this; durationsUs stays for callers/tests.
            trackMimes.any { it?.startsWith("video/") == true }

        internal fun savedLengthMismatch(savedLength: Long, total: Long): Boolean =
            savedLength >= 0 && savedLength != total

        /**
         * 3 Dec 2026 (inventory 1-20): the single path's post-write gate, as one pure decision —
         * the same sequence [downloadSingle] runs after the write loop, so a unit test pins the
         * order: the byte-count/content-type defect first, then the container sniff, then the
         * saved-length check the segmented merge already had (1-18). A measurable mismatch
         * between the file on disk and the total is a failed save, never READY — the byte
         * counter can claim the total while the file lands short. Null means the file may be
         * finalised and marked READY. (finalizeOutput stays in the service: it is a MediaStore
         * write, not a decision.)
         */
        internal data class SinglePathGateFailure(val message: String, val kind: String)

        internal fun singlePathGateFailure(
            downloaded: Long,
            total: Long,
            contentType: String,
            fileName: String,
            headBytes: ByteArray,
            savedLength: Long,
            streamEndedCleanly: Boolean = false,
        ): SinglePathGateFailure? {
            completionDefect(downloaded, total, contentType, fileName, streamEndedCleanly)?.let {
                return SinglePathGateFailure(it, DeviceDownloadErrorKind.INCOMPLETE_FILE)
            }
            if (!containerHeadLooksLikeVideo(headBytes)) {
                return SinglePathGateFailure("Saved file is not a playable video.", DeviceDownloadErrorKind.INCOMPLETE_FILE)
            }
            // 9 Dec 2026 (unknown-size completion, G6): with no declared
            // total the file on disk must match the bytes the transfer
            // actually wrote — there is no total to match against, and
            // comparing against 0 would fail every unknown-size save.
            val expectedLength = if (total > 0) total else downloaded
            if (savedLengthMismatch(savedLength, expectedLength)) {
                return SinglePathGateFailure("Saved file is $savedLength of $expectedLength bytes.", DeviceDownloadErrorKind.SAVE_FAILED)
            }
            return null
        }

        /**
         * APK4673: total the single-path completion gate judges.
         * Clean EOF is completion proof: transport-proven total
         * when the body named one and delivered it, else the
         * actual bytes (chunked/unknown length, or a descriptor
         * estimate the real file never reaches). A descriptor
         * number alone never gates READY at 99%. Pure.
         */
        internal fun singleCompletionTotal(
            downloaded: Long,
            total: Long,
            transportTotal: Long,
        ): Long = singleCompletionTotal(
            downloaded, total, transportTotal, descriptorExact = true,
        )

        /**
         * As above, with descriptor truth: an APPROXIMATE
         * descriptor total below the transport's promised total
         * must not shrink the gate — a clean EOF short of the
         * transport promise is incomplete however low the
         * estimate was. An exact descriptor still wins over a
         * lying transport total (inventory 1-2). Pure.
         */
        internal fun singleCompletionTotal(
            downloaded: Long,
            total: Long,
            transportTotal: Long,
            descriptorExact: Boolean,
        ): Long = when {
            downloaded <= 0L -> total
            transportTotal > 0L && downloaded == transportTotal -> downloaded
            transportTotal <= 0L -> downloaded
            descriptorExact -> total
            else -> maxOf(total, transportTotal)
        }

        /**
         * The total a download reports and proves coverage against: the
         * descriptor's `file_size_bytes` when the resolve named one, the
         * transport's total otherwise. A fetched file's Content-Range must
         * never override the descriptor — the 3 Dec re-test showed a 25.59 GB
         * BluRay's Content-Range producing a 27.5 GB total for a ~997 MB file.
         */
        internal fun effectiveDownloadTotal(
            descriptorTotal: Long,
            transportTotal: Long,
            descriptorExact: Boolean = true,
        ): Long = when {
            // 3902: an approximate descriptor total never overrides
            // the transport's proven total (completion gate + exact
            // freeze read this); exact descriptor still wins.
            descriptorExact && descriptorTotal > 0 -> descriptorTotal
            transportTotal > 0 -> transportTotal
            else -> descriptorTotal
        }

        /**
         * True when the fetched file provably differs from the descriptor's
         * file: both totals known and unequal. The segmented path makes the
         * same call at its probe.
         */
        internal fun transportTotalMismatch(descriptorTotal: Long, transportTotal: Long): Boolean =
            descriptorTotal > 0 && transportTotal > 0 && transportTotal != descriptorTotal

        /**
         * 3956: a transport total that contradicts the descriptor at
         * ZERO bytes on disk is a wrong server label — adopt the
         * proven total and continue. With bytes already saved, the
         * mismatch still fails as link_expired: those bytes may
         * belong to a different file. Pure.
         */
        internal fun transportMismatchFailsDrive(
            descriptorTotal: Long,
            transportTotal: Long,
            downloaded: Long,
        ): Boolean = transportTotalMismatch(descriptorTotal, transportTotal) &&
            downloaded > 0L

        /**
         * 3956 attempt-6: one drive retries a transient mid-transfer
         * failure in place (Range-resume from the saved offset, fresh
         * HLS mint from the checkpoint) instead of failing the row
         * and burning a user attempt. Bounded, transient kinds only,
         * never on a user pause. Pure.
         */
        internal fun shouldRetryDriveInPlace(
            errorKind: String?,
            driveRetriesUsed: Int,
            maxDriveRetries: Int = MAX_DRIVE_RETRIES,
        ): Boolean {
            // 1531: a rate limit is a minute-scale wait, not a
            // dead copy — it earns more in-drive retries than a
            // transient drop, each after a real cooldown below.
            val cap = if (errorKind == DeviceDownloadErrorKind.RATE_LIMITED) {
                maxOf(maxDriveRetries, MAX_RATE_LIMIT_DRIVE_RETRIES)
            } else {
                maxDriveRetries
            }
            return driveRetriesUsed < cap &&
                (errorKind == DeviceDownloadErrorKind.TRANSFER_FAILED ||
                    errorKind == DeviceDownloadErrorKind.RATE_LIMITED ||
                    errorKind == DeviceDownloadErrorKind.HOST_REFUSED)
        }

        /**
         * 1531: wait before an in-drive retry. Rate-limited drives
         * wait out a real cooldown (8s, 16s, 30s) instead of the
         * 1s/2s transient shape that re-pressed a throttling host
         * and failed the download (videst Walking Tall). Pure.
         */
        internal fun driveRetryBackoffMs(
            errorKind: String?,
            driveRetriesUsed: Int,
        ): Long = if (errorKind == DeviceDownloadErrorKind.RATE_LIMITED) {
            hlsRateLimitBackoffMs(driveRetriesUsed + 2)
        } else {
            SegmentedDownloader.defaultBackoffMs(driveRetriesUsed + 1, null)
        }

        internal const val MAX_DRIVE_RETRIES: Int = 2
        internal const val MAX_RATE_LIMIT_DRIVE_RETRIES: Int = 4

        /**
         * Crash safety: starting a foreground service from the
         * background is refused on Android 12+ with an exception.
         * Every door reports false instead of crashing; the ledger
         * row stays queued and the next foreground open retries.
         */
        private fun startSafely(context: Context, intent: Intent): Boolean =
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { CrashRecorder.recordCaught("download-start", it) }
                .isSuccess

        fun start(context: Context, id: String): Boolean {
            DiagnosticsBus.recordAction(DiagnosticsType.DOWNLOAD, "action download-start")
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_ID, id)
            val started = startSafely(context, intent)
            if (!started) {
                // Android 15: a dataSync foreground service may not
                // start from BOOT_COMPLETED, and a background Wi-Fi
                // wake is refused the same way. The row stays QUEUED
                // in the persisted ledger; hand the resume to the
                // expedited boot worker instead of dropping it here.
                // Unique-work KEEP makes this loop-safe: when the
                // worker itself is the caller, its own unfinished
                // unique work absorbs this enqueue, and the worker
                // posts the tap-to-resume notification. A started
                // service also clears any stale waiting notice.
                BootDownloadResumeWorker.enqueue(context)
            } else {
                cancelResumeWaiting(context)
            }
            return started
        }

        /** Tap-to-resume notice; separate id so it survives the foreground notice. */
        internal const val RESUME_WAITING_NOTIFICATION_ID = 7105

        /** Expedited-work foreground notice on Android < 12 (WorkManager owns it). */
        internal const val RESUME_WORKER_NOTIFICATION_ID = 7106

        /** The one downloads channel, created by whoever notifies first. */
        internal fun ensureDownloadChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Video downloads",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progress for downloads in the app."
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            runCatching { manager.createNotificationChannel(channel) }
        }

        /** Pure, so a unit test pins the singular/plural wording. */
        internal fun resumeWaitingText(queuedCount: Int): String =
            if (queuedCount <= 1) {
                "Tap to resume your download"
            } else {
                "Tap to resume $queuedCount downloads"
            }

        private fun resumeWaitingIntent(context: Context, id: String): PendingIntent {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_ID, id)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    context, (ACTION_START + id).hashCode(), intent, flags,
                )
            } else {
                PendingIntent.getService(
                    context, (ACTION_START + id).hashCode(), intent, flags,
                )
            }
        }

        /**
         * The platform refused the background start (Android 15 boot
         * / background Wi-Fi wake): say so where the viewer can act.
         * Tapping the notice (or its Resume action) is a user action
         * on a notification, which IS allowed to start the service,
         * and ACTION_START pumps every QUEUED row behind [nextId].
         * Same channel/icon/look as every other download notice.
         * Returns false when notifications are off — the QUEUED
         * ledger rows still resume on the next app foreground.
         */
        fun notifyResumeWaiting(context: Context, nextId: String, queuedCount: Int): Boolean {
            if (nextId.isBlank()) return false
            return runCatching {
                ensureDownloadChannel(context)
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager ?: return false
                if (!manager.areNotificationsEnabled()) return false
                val tap = resumeWaitingIntent(context, nextId)
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Downloads waiting")
                    .setContentText(resumeWaitingText(queuedCount))
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(tap)
                    .addAction(0, "Resume", tap)
                    .build()
                manager.notify(RESUME_WAITING_NOTIFICATION_ID, notification)
                true
            }.onFailure {
                CrashRecorder.recordCaught("download-resume-waiting", it)
            }.getOrDefault(false)
        }

        /** A start that landed makes the waiting notice a lie — clear it. */
        fun cancelResumeWaiting(context: Context) {
            runCatching {
                (context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager)?.cancel(RESUME_WAITING_NOTIFICATION_ID)
            }
        }

        /**
         * The notice WorkManager shows while expedited resume work
         * runs as a foreground service on Android < 12; without
         * `getForegroundInfo()` that path crashes. Same channel/look.
         */
        internal fun resumeWorkerNotification(context: Context): Notification {
            ensureDownloadChannel(context)
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Downloads")
                .setContentText("Resuming downloads")
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build()
        }

        /** Data Saver mode (Dec 2026): tap-to-override — start a deferred download now. */
        fun startNow(context: Context, id: String): Boolean {
            DiagnosticsBus.recordAction(
                DiagnosticsType.DOWNLOAD, "action download-resume-now",
                "reason=wifi-override",
            )
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_START_NOW)
                .putExtra(EXTRA_ID, id)
            return startSafely(context, intent)
        }

        fun pause(context: Context, id: String): Boolean {
            DiagnosticsBus.recordAction(DiagnosticsType.DOWNLOAD, "action download-pause")
            // Direct foreground start: plain startService from the
            // background is refused by Android and the old
            // runCatching swallowed it — Pause looked dead. The row
            // is already stamped PAUSED by the repository; this
            // intent only has to reach the job/calls to stop bytes.
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_PAUSE)
                .putExtra(EXTRA_ID, id)
            return startSafely(context, intent)
        }

        fun pauseAll(context: Context): Boolean {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_PAUSE_ALL)
            return startSafely(context, intent)
        }

        /** Lane9c: resume every paused title (summary notification). */
        fun resumeAll(context: Context): Boolean {
            DiagnosticsBus.recordAction(DiagnosticsType.DOWNLOAD, "action download-resume-all")
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_RESUME_ALL)
            return startSafely(context, intent)
        }

        /** 3834: restart a stalled transfer in place, bytes kept. */
        fun restart(context: Context, id: String): Boolean {
            DiagnosticsBus.recordAction(DiagnosticsType.DOWNLOAD, "action download-restart")
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_RESTART)
                .putExtra(EXTRA_ID, id)
            return startSafely(context, intent)
        }

        /**
         * Lane 2144: may the async ensureForeground repaint paint
         * the progress notice for a row in [state]? Only a queued
         * or moving row may. A removed row (null), a paused row,
         * and every terminal row (READY / FAILED / PARTIAL) must
         * never repaint — cancel/remove landing between the fetch
         * and the notify used to resurrect its notice. Pure, so a
         * test pins the race decision.
         */
        internal fun foregroundRepaintAllowed(
            state: DeviceDownloadState?,
        ): Boolean =
            state == DeviceDownloadState.QUEUED ||
                state == DeviceDownloadState.DOWNLOADING

        /**
         * Lane 2144: notices onDestroy cancels. Only the progress
         * notice (7101): it can be detached from the foreground
         * service by notifyPaused and would otherwise outlive the
         * service. The paused summary (7104) is deliberately not
         * here — destroy-after-pause keeps it and its Resume tap.
         */
        internal fun destroyCancelledNotificationIds(): List<Int> =
            listOf(NOTIFICATION_ID)

        /**
         * Which download notices a removal must clear, judged from
         * the rows that REMAIN. Pure, so a test pins it: the shared
         * foreground / resume-waiting notices live only while a
         * queued or moving row remains, the failed notice only
         * while a failed/partial row remains, and the paused
         * summary only while a truly paused (never PREPARING) row
         * remains — otherwise it is reposted for the survivors.
         */
        internal data class RemovedDownloadNotificationPlan(
            val cancelForeground: Boolean,
            val cancelPausedSummary: Boolean,
            val cancelResumeWaiting: Boolean,
            val cancelFailed: Boolean,
            val cancelComplete: Boolean,
            val pausedSummaryCount: Int,
        )

        internal fun removedDownloadNotificationPlan(
            remaining: List<DeviceDownload>,
        ): RemovedDownloadNotificationPlan {
            val pausedCount = remaining.count {
                it.state == DeviceDownloadState.PAUSED &&
                    it.pauseKind != DeviceDownloadPauseKind.PREPARING
            }
            // The shared foreground notice names a MOVING title.
            // A queued survivor (Wi-Fi deferred, waiting for a slot)
            // paints no progress tick, so keeping the notice for it
            // left the removed title "downloading" indefinitely;
            // the tap-to-resume notice owns the queued truth and a
            // survivor reposts progress the moment it moves.
            val anyMoving = remaining.any {
                it.state == DeviceDownloadState.DOWNLOADING
            }
            return RemovedDownloadNotificationPlan(
                cancelForeground = !anyMoving,
                cancelPausedSummary = pausedCount == 0,
                cancelResumeWaiting = remaining.none {
                    it.state == DeviceDownloadState.QUEUED
                },
                cancelFailed = remaining.none {
                    it.state == DeviceDownloadState.FAILED ||
                        it.state == DeviceDownloadState.PARTIAL
                },
                // "Download complete" names a landed file: with no
                // READY row left it must not keep announcing a file
                // the viewer just deleted.
                cancelComplete = remaining.none {
                    it.state == DeviceDownloadState.READY
                },
                pausedSummaryCount = pausedCount,
            )
        }

        /**
         * A removed row leaves every notice at once. The direct
         * delete path (paused/preparing/failed/partial/ready) never
         * started this service, so nothing else cleared the paused
         * summary, the detached foreground notice, the failed
         * notice or the tap-to-resume notice — they kept offering
         * Resume for a download the viewer had cancelled.
         * [serviceOwnsForeground] is true only from this service's
         * own cancel path, where finishIfIdle owns removing the
         * foreground notice and another title may still need it.
         */
        fun refreshNotificationsAfterRemove(
            context: Context,
            remaining: List<DeviceDownload>,
            serviceOwnsForeground: Boolean = false,
        ) {
            runCatching {
                ensureDownloadChannel(context)
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager ?: return
                val plan = removedDownloadNotificationPlan(remaining)
                if (plan.cancelForeground && !serviceOwnsForeground) {
                    manager.cancel(NOTIFICATION_ID)
                }
                if (plan.cancelResumeWaiting) {
                    manager.cancel(RESUME_WAITING_NOTIFICATION_ID)
                }
                if (plan.cancelFailed) {
                    manager.cancel(FAILED_NOTIFICATION_ID)
                }
                if (plan.cancelComplete) {
                    manager.cancel(COMPLETE_NOTIFICATION_ID)
                }
                val paused = remaining.filter {
                    it.state == DeviceDownloadState.PAUSED &&
                        it.pauseKind != DeviceDownloadPauseKind.PREPARING
                }
                val title = DownloadConcurrency.pausedSummaryTitle(paused.size)
                if (title == null) {
                    manager.cancel(PAUSED_NOTIFICATION_ID)
                } else {
                    val saved = paused.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
                    val launch = context.packageManager
                        .getLaunchIntentForPackage(context.packageName)
                        ?: Intent(context, MainActivity::class.java)
                    launch.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    )
                    val resumeAll = Intent(context, DownloadService::class.java)
                        .setAction(ACTION_RESUME_ALL)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                    manager.notify(
                        PAUSED_NOTIFICATION_ID,
                        NotificationCompat.Builder(context, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.stat_sys_download)
                            .setContentTitle(title)
                            .setContentText(
                                DownloadConcurrency.pausedSummaryText(
                                    paused.map { it.title },
                                    formatBytes(saved),
                                ),
                            )
                            .setOnlyAlertOnce(true)
                            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                            .setContentIntent(
                                PendingIntent.getActivity(context, 0, launch, flags),
                            )
                            .addAction(
                                0,
                                DownloadConcurrency.resumeAllActionLabel(paused.size),
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    PendingIntent.getForegroundService(
                                        context,
                                        ACTION_RESUME_ALL.hashCode(),
                                        resumeAll,
                                        flags,
                                    )
                                } else {
                                    PendingIntent.getService(
                                        context,
                                        ACTION_RESUME_ALL.hashCode(),
                                        resumeAll,
                                        flags,
                                    )
                                },
                            )
                            .build(),
                    )
                }
            }.onFailure {
                CrashRecorder.recordCaught("download-remove-notify", it)
            }
        }

        fun cancel(context: Context, id: String): Boolean {
            DiagnosticsBus.recordAction(DiagnosticsType.DOWNLOAD, "action download-cancel")
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_ID, id)
            return startSafely(context, intent)
        }
    }
}

/** What an ACTION_START intent does with a download row. */
internal enum class DownloadStartDecision { QUEUE, RESUME, IGNORE }
