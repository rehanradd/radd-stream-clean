package com.raddstream.app.data.downloads

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.raddstream.app.data.CrashRecorder
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What one boot-resume worker run does next. Pure, so a test pins it. */
internal enum class BootResumeDecision { DONE, NOTIFY_WAITING, RETRY }

/**
 * The worker's verdict on one resume pass:
 * - rows QUEUED but the service start was refused (Android 15
 *   BOOT_COMPLETED / background start): notify tap-to-resume, do NOT
 *   retry — a retry is another background start and is refused the
 *   same way, burning expedited quota for nothing;
 * - ledger read failed (or the pass threw): bounded retry, the
 *   failure may be transient storage pressure right after boot;
 * - service started, or nothing queued: done.
 */
internal fun bootResumeDecision(
    outcome: AutoResumeOutcome?,
    runAttemptCount: Int,
): BootResumeDecision = when {
    outcome == null || outcome.ledgerFailed ->
        if (runAttemptCount < BootDownloadResumeWorker.MAX_ATTEMPTS) {
            BootResumeDecision.RETRY
        } else {
            BootResumeDecision.DONE
        }
    outcome.waitingForForeground -> BootResumeDecision.NOTIFY_WAITING
    else -> BootResumeDecision.DONE
}

/**
 * Boot / package-replace / background-Wi-Fi download resume, through
 * the WorkManager that is already a dependency (CacheSweepWorker and
 * friends) — no new dependency, no second download engine.
 *
 * Why this exists: DownloadService is a dataSync foreground service.
 * Android 12+ refuses foreground-service starts from the background,
 * and Android 15 (targetSdk 35 here) specifically forbids a
 * BOOT_COMPLETED receiver launching a dataSync service —
 * ForegroundServiceStartNotAllowedException. BootReceiver used to
 * call the resume directly and that refusal was swallowed, so
 * interrupted downloads silently never resumed after a reboot.
 *
 * What the worker can and cannot promise: it recovers interrupted
 * rows to QUEUED in the persisted ledger (the durable resume flag)
 * and attempts the service start, which succeeds wherever the
 * platform allows it (older Android, MY_PACKAGE_REPLACED, app
 * visible). Where the platform still refuses, it posts the
 * tap-to-resume notification — a notification tap may start the
 * service — and the next app foreground retries the same pass.
 * Nothing is silently dropped and nothing crashes.
 *
 * Expedited with RUN_AS_NON_EXPEDITED_WORK_REQUEST fallback: resume
 * is user-started work the viewer is waiting on, but an exhausted
 * expedited quota must degrade to ordinary work, never drop it.
 */
@HiltWorker
class BootDownloadResumeWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repoProvider: Provider<DeviceDownloadsRepository>,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val outcome = try {
            withContext(Dispatchers.IO) { repoProvider.get().autoResumeInterrupted() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            CrashRecorder.recordCaught("boot-resume-worker", error)
            null
        }
        return when (bootResumeDecision(outcome, runAttemptCount)) {
            BootResumeDecision.RETRY -> Result.retry()
            BootResumeDecision.NOTIFY_WAITING -> {
                // outcome is non-null here by construction of the
                // decision; the let keeps that honest without !!.
                outcome?.nextQueuedId?.let { nextId ->
                    DownloadService.notifyResumeWaiting(
                        applicationContext, nextId, outcome.queuedCount,
                    )
                }
                Result.success()
            }
            BootResumeDecision.DONE -> {
                // Nothing queued (e.g. the viewer cancelled it) or
                // the service started: the tap-to-resume notice is
                // a lie either way and must not keep offering a
                // resume for a removed download. A ledger failure
                // keeps it — the rows may still be waiting.
                if (outcome != null && !outcome.ledgerFailed) {
                    DownloadService.cancelResumeWaiting(applicationContext)
                }
                Result.success()
            }
        }
    }

    /**
     * Expedited work runs as a foreground service on Android < 12,
     * and WorkManager crashes that path without foreground info.
     * Same downloads channel/look as the service's own notice.
     */
    override suspend fun getForegroundInfo(): ForegroundInfo = ForegroundInfo(
        DownloadService.RESUME_WORKER_NOTIFICATION_ID,
        DownloadService.resumeWorkerNotification(applicationContext),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        },
    )

    companion object {
        const val UNIQUE_NAME = "boot-download-resume"

        /** Bounded: a ledger that keeps failing is not fixed by looping. */
        internal const val MAX_ATTEMPTS = 3

        /**
         * Expedited, any-network only. No charging/idle/battery/
         * storage constraints: expedited work forbids most of them,
         * and a download the viewer already started must not wait
         * for a charger. Network CONNECTED matches the transfer
         * itself — with no network there is nothing to resume yet,
         * and WorkManager runs this the moment one arrives (which
         * is also the Wi-Fi-arrival wake, through the same door).
         */
        fun request(): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<BootDownloadResumeWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

        /**
         * Queue the resume. KEEP: a second boot/Wi-Fi/refused-start
         * signal while one resume is pending or running is the same
         * resume — the pending run reads the whole ledger, so
         * nothing is lost by absorbing the duplicate, and the
         * worker's own refused start cannot re-enqueue itself.
         * Returns false instead of throwing when WorkManager itself
         * is unavailable, so BootReceiver can fall back to the
         * direct off-main-thread resume rather than drop it.
         */
        fun enqueue(context: Context): Boolean = runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request())
            true
        }.onFailure {
            CrashRecorder.recordCaught("boot-resume-enqueue", it)
        }.getOrDefault(false)
    }
}
