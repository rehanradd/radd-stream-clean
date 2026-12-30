package com.raddstream.app.data.downloads

import com.raddstream.app.data.CrashRecorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens for system boot completion and package update events to
 * automatically resume any public downloads that were interrupted
 * by a shutdown.
 *
 * The resume itself runs in [BootDownloadResumeWorker] (expedited
 * WorkManager, already a dependency), NOT inline here:
 * DownloadService is a dataSync foreground service, Android 12+
 * refuses foreground-service starts from the background, and
 * Android 15 (targetSdk 35) specifically forbids a BOOT_COMPLETED
 * receiver launching a dataSync service. The old inline resume hit
 * ForegroundServiceStartNotAllowedException, swallowed it, and
 * interrupted downloads silently never resumed after a reboot.
 * The worker recovers the rows to QUEUED in the persisted ledger,
 * starts the service where the platform allows, and otherwise
 * posts a tap-to-resume notification (a notification tap may start
 * the service); the next app foreground retries the same pass.
 *
 * Keeps are deliberately NOT resumed here: a keep transfer resumes
 * only when the app opens and the cache engine runner starts
 * ticking. The old comment claimed keeps too; that was the promise,
 * not the behaviour.
 *
 * If WorkManager itself cannot take the work, the receiver falls
 * back to the direct off-main-thread resume
 * ([resumeDownloadsOffMainThread]) rather than dropping the resume:
 * on platforms that allow the start it still resumes, and where
 * the start is refused that path posts the same tap-to-resume
 * notification.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repoProvider: Provider<DeviceDownloadsRepository>

    // The download service's own scope shape, mirrored: the fallback
    // resume is process-lifetime work on the IO dispatcher, not
    // broadcast work.
    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("boot-receiver"))

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        if (BootDownloadResumeWorker.enqueue(context)) return
        // WorkManager unavailable: never silently drop the resume.
        // goAsync keeps the process alive for the fallback resume:
        // without it the broadcast returns and the process is
        // killable before the IO coroutine runs. Guarded — a
        // receiver that cannot go async still resumes, it just
        // cannot promise the process stays up for it.
        val pending = runCatching { goAsync() }.getOrNull()
        resumeDownloadsOffMainThread(repoProvider, pending, receiverScope)
    }
}

/**
 * The direct boot resume, off the calling thread — now only the
 * fallback for when WorkManager cannot take the work (the worker is
 * the normal path; see [BootReceiver]). `onReceive` runs on the
 * main thread, and the ledger parse (SharedPreferences read + Gson
 * parse of the whole download ledger) must never run there. Two
 * things keep it off: the repo is injected as a [Provider], so
 * construction itself is deferred until [Provider.get] runs on the
 * IO scope, and the resume itself runs in that scope, held alive
 * by the `goAsync` result until it finishes. A second boot event
 * while one resume is in flight cannot start a duplicate download:
 * `autoResumeInterrupted` only re-queues rows (a second run finds
 * nothing left DOWNLOADING), and the service it starts dedupes by
 * its in-memory queue before anything pumps.
 *
 * A refused service start is surfaced, not swallowed: rows left
 * QUEUED with no service get the tap-to-resume notification.
 *
 * Internal (not private) so the unit test pins the dispatch
 * directly: the first receiver-level test could not observe the
 * resume through the Hilt-managed field at all (Android CI run
 * 48213995604: the provider's `get()` was never called within 5 s
 * of `onReceive`), so the dispatch is pinned here and the receiver
 * only delegates.
 */
internal fun resumeDownloadsOffMainThread(
    repoProvider: Provider<DeviceDownloadsRepository>,
    pendingResult: BroadcastReceiver.PendingResult?,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("boot-receiver")),
) {
    scope.launch {
        try {
            val repo = repoProvider.get()
            val outcome = repo.autoResumeInterrupted()
            if (outcome.waitingForForeground) {
                outcome.nextQueuedId?.let { nextId ->
                    DownloadService.notifyResumeWaiting(
                        repo.context, nextId, outcome.queuedCount,
                    )
                }
            }
        } finally {
            runCatching { pendingResult?.finish() }
        }
    }
}
