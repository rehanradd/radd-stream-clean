package com.raddstream.app.data

import com.raddstream.app.sync.DeviceTrial

/**
 * The one viewer answer every panel ad card asks: may this viewer be
 * shown an ad, and under which panel switch?
 *
 * Resolved once at the app root (MainActivity) from the cached server
 * entitlement, the device-trial countdown, and the rewarded ad-free
 * pass, then provided through `LocalAdViewer`. Screens thread it
 * explicitly into every card and list-item gate; there is no default
 * viewer anywhere, so a new caller cannot silently sit on "free".
 *
 * [Unknown] is the fail-closed state before the store has answered
 * (and when it cannot answer): treated as premium, ads hidden, even
 * if the panel shows ads to premium — a viewer who may have paid
 * never sees a card because a read was slow.
 *
 * Trial split: a trial account is VIP on the server
 * (`vip_until = now + 3d`), so [isPremium] is VIP *and not*
 * trial-active, and [isTrial] comes from the trial countdown alone.
 * Without the split, `show_to_trial` could never govern a trial
 * viewer because the premium branch would always win first.
 *
 * [adFreeRewarded] is a separate promise from premium: the rewarded
 * pass bought ad-free hours, so it hides cards outright and the
 * panel's show-to-premium/trial switches do not override it.
 */
data class AdViewerState(
    val isPremium: Boolean,
    val isTrial: Boolean,
    val adFreeRewarded: Boolean = false,
    val known: Boolean = true,
    /** Next instant this answer can change on its own (trial or
     *  rewarded expiry); 0 = stable until a stored fact changes. */
    val nextChangeAtMs: Long = 0L,
) {
    companion object {
        val Unknown = AdViewerState(isPremium = true, isTrial = false, known = false)
        val Free = AdViewerState(isPremium = false, isTrial = false)
        val Premium = AdViewerState(isPremium = true, isTrial = false)
        val Trial = AdViewerState(isPremium = false, isTrial = true)

        fun resolve(
            serverVip: Boolean,
            trialSecondsLeft: Double,
            rewardedExpiresAtMs: Long,
            nowMs: Long,
        ): AdViewerState {
            val trial = trialSecondsLeft.isFinite() && trialSecondsLeft > 0.0
            val rewarded = rewardedExpiresAtMs > nowMs
            val changes = mutableListOf<Long>()
            if (trial) changes += nowMs + (trialSecondsLeft * 1000.0).toLong()
            if (rewarded) changes += rewardedExpiresAtMs
            return AdViewerState(
                isPremium = serverVip && !trial,
                isTrial = trial,
                adFreeRewarded = rewarded,
                known = true,
                nextChangeAtMs = changes.minOrNull() ?: 0L,
            )
        }
    }
}

/** The stored facts the root collects; [stateAt] is the pure read. */
data class AdViewerFacts(
    val serverVip: Boolean,
    val trialStoredSeconds: Double,
    val trialRecordedAtMs: Long,
    val rewardedExpiresAtMs: Long,
) {
    fun stateAt(nowMs: Long): AdViewerState = AdViewerState.resolve(
        serverVip = serverVip,
        trialSecondsLeft = if (trialRecordedAtMs > 0L) {
            DeviceTrial.secondsRemaining(trialStoredSeconds, trialRecordedAtMs, nowMs)
        } else {
            0.0
        },
        rewardedExpiresAtMs = rewardedExpiresAtMs,
        nowMs = nowMs,
    )
}
