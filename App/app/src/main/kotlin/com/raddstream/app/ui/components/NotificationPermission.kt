package com.raddstream.app.ui.components

import android.content.Context

/**
 * b3729: the download notification permission is asked ONCE, ever.
 * Before, every download tap re-launched the system dialog while the
 * permission stayed denied — the viewer who said no was asked again
 * on the next title, and the next. A denial is an answer: downloads
 * still run, only the progress card stays silent, and Settings (the
 * system one) remains the place to change it.
 */
internal object NotificationPermissionAsk {
    private const val PREFS = "radd_notification_permission"
    private const val KEY_ASKED = "asked_once"

    fun hasAsked(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ASKED, false)

    fun markAsked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ASKED, true).apply()
    }
}

/** Pure decision: ask only when a grant is missing AND we never asked. */
internal fun shouldAskNotificationPermission(
    needsGrant: Boolean,
    alreadyAsked: Boolean,
): Boolean = needsGrant && !alreadyAsked
