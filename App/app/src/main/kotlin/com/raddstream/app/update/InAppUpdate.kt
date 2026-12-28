package com.raddstream.app.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Owner 28 Dec 2026: Play Store app-update removed. This is a direct
 * APK app; the one update path is the operator download page in the
 * system browser. The server update notice (required/soft, size,
 * dialog) is unchanged — only the Play Core flow is gone.
 */
object InAppUpdate {

    fun startUpdate(
        context: Context,
        downloadUrl: String,
        onDownloadOpened: () -> Unit,
    ) {
        openDownload(context, downloadUrl, onDownloadOpened)
    }

    private fun openDownload(context: Context, url: String, onDownloadOpened: () -> Unit) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            onDownloadOpened()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No browser is available to open this download.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            // Malformed URL: leave the dialog up so the viewer still
            // sees that an update exists.
        }
    }
}
