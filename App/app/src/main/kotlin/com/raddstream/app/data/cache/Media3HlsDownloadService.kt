package com.raddstream.app.data.cache

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.media3.exoplayer.scheduler.Scheduler
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import com.raddstream.app.R

/**
 * The foreground service behind Media3 HLS keeps (R3).
 *
 * Media3's [DownloadService] is the standard shell around a
 * [DownloadManager]: it keeps HLS keeps downloading while the app is
 * backgrounded, shows one progress notification, and owns the manager's
 * lifecycle for the process. It is instantiated by the system (no-arg
 * constructor), so it reads the manager from the process singleton
 * ([MediaDownloadCache]) — the Media3-endorsed pattern — rather than Hilt.
 *
 * [getScheduler] returns null on purpose: downloads resume when the app
 * next runs, because [CacheCoordinator] re-drives every unfinished keep on
 * its own tick. No JobScheduler restart is scheduled, so the service never
 * wakes the app on its own.
 */
@OptIn(UnstableApi::class)
class Media3HlsDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    DOWNLOAD_NOTIFICATION_CHANNEL_ID,
    R.string.media_download_channel_name,
    // 1.3.1's constructor takes the channel description resource too.
    R.string.media_download_channel_description,
) {

    override fun getDownloadManager(): DownloadManager =
        MediaDownloadCache.get(this).downloadManager

    override fun getScheduler(): Scheduler? = null

    // Android 15 dataSync foreground-service timeout: pause the
    // manager (segment bytes stay in the cache as the resume
    // proof) and stop cleanly. The next keep drive resumes the
    // manager and clears any per-keep stop reason it owns, so a
    // timeout is a pause, never a lost keep.
    override fun onTimeout(startId: Int, fgsType: Int) {
        try {
            runCatching { MediaDownloadCache.get(this).downloadManager.pauseDownloads() }
        } finally {
            stopSelf()
        }
    }

    override fun getForegroundNotification(
        downloads: List<Download>,
        @Requirements.RequirementFlags notMetRequirements: Int,
    ): Notification {
        val helper = DownloadNotificationHelper(this, DOWNLOAD_NOTIFICATION_CHANNEL_ID)
        val openApp = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent = openApp?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return helper.buildProgressNotification(
            this,
            android.R.drawable.stat_sys_download,
            contentIntent,
            /* message = */ null,
            downloads,
            notMetRequirements,
        ).apply {
            // Same lock-screen rule as device downloads (D6): progress
            // is public, not a hidden-content stub.
            visibility = Notification.VISIBILITY_PUBLIC
        }
    }

    companion object {
        // 7107, never 7103: that id is the device downloads'
        // failed notice, and clearing it after a removal must not
        // take this service's foreground notice with it.
        private const val FOREGROUND_NOTIFICATION_ID = 7107
        const val DOWNLOAD_NOTIFICATION_CHANNEL_ID = "radd_media_downloads"
    }
}
