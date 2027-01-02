package com.raddstream.app.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock

/**
 * TrustedClock — the one "now" every entitlement/expiry decision reads.
 *
 * Why: trial countdown, `vip_until`, rewarded pass and offline-download
 * re-judge all compared against the phone wall clock. Setting the phone
 * clock back froze trial/premium expiry forever while offline (elapsed
 * clamped at 0, `vip_until > now` stayed true), so downloaded Premium
 * files played free indefinitely. The server still gated online play,
 * but every local/offline door trusted a clock the viewer controls.
 *
 * The trusted instant is the MAX of three facts, so it can never move
 * backwards within or across sessions:
 *  1. the wall clock (honest phones: this is simply correct time),
 *  2. a persisted high-water mark — the latest instant this install has
 *     ever trusted; a rollback after any later sighting changes nothing,
 *  3. a monotonic projection: anchor instant + `elapsedRealtime` delta.
 *     `elapsedRealtime` cannot be set by the viewer and keeps counting
 *     through sleep, so same-boot rollback is defeated even before the
 *     high-water mark is written.
 *
 * Server contact re-anchors: the API client's `Date` response header
 * (our server, over TLS) is observed via [observeServerMs], which also
 * resets the offline-grace budget below. A phone whose clock was wrong
 * at first launch is corrected by the first API answer, not trusted.
 *
 * Offline grace: a cached entitlement is only trusted for
 * [OFFLINE_GRACE_MS] of accumulated device-on time since last server
 * contact. This bounds the one case no local clock can solve — rollback
 * + reboot + stay offline, where powered-off time is unmeasurable:
 * using the app consumes the budget (monotonic deltas accumulate across
 * boots), and past the budget premium/trial reads fail closed until the
 * next server answer. Files are never deleted; reconnecting restores.
 *
 * Honest limits: a modified APK / rooted phone can patch any local
 * check, and downloaded files are plain files copyable outside the app.
 * This closes the stock-app clock trick; server gates remain authority
 * for online play/download, exactly as before.
 */
object TrustedClock {

    /** 30 days of accumulated device-on time without server contact. */
    const val OFFLINE_GRACE_MS: Long = 30L * 24 * 3600 * 1000

    private const val PREFS = "radd_trusted_clock"
    private const val KEY_HIGH_WATER = "high_water_ms"
    private const val KEY_ANCHOR_WALL = "anchor_wall_ms"
    private const val KEY_ANCHOR_ELAPSED = "anchor_elapsed_ms"
    private const val KEY_LAST_CONTACT = "last_server_contact_ms"
    private const val KEY_ON_MS_SINCE_CONTACT = "on_ms_since_contact"
    private const val KEY_LAST_ELAPSED_SEEN = "last_elapsed_seen_ms"

    /** Persist at most this often on the hot path; rollback commits now. */
    private const val PERSIST_EVERY_MS: Long = 60_000L

    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var highWaterMs: Long = 0L
    @Volatile private var anchorWallMs: Long = 0L
    @Volatile private var anchorElapsedMs: Long = -1L
    @Volatile private var lastContactMs: Long = 0L
    @Volatile private var onMsSinceContact: Long = 0L
    @Volatile private var lastElapsedSeenMs: Long = -1L
    @Volatile private var lastPersistElapsedMs: Long = -1L

    /** Pure core, unit-testable without Android. */
    fun trustedNow(
        wallMs: Long,
        elapsedMs: Long,
        anchorWallMs: Long,
        anchorElapsedMs: Long,
        highWaterMs: Long,
    ): Long {
        var now = maxOf(wallMs, highWaterMs)
        if (anchorWallMs > 0L && anchorElapsedMs >= 0L && elapsedMs >= anchorElapsedMs) {
            // Same boot as the anchor: monotonic projection. A reboot
            // restarts elapsedRealtime near 0, so elapsed < anchor means
            // the projection frame is dead and only high-water speaks.
            now = maxOf(now, anchorWallMs + (elapsedMs - anchorElapsedMs))
        }
        return now
    }

    /** Call once from Application.onCreate, before entitlement reads. */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        highWaterMs = store.getLong(KEY_HIGH_WATER, 0L)
        anchorWallMs = store.getLong(KEY_ANCHOR_WALL, 0L)
        anchorElapsedMs = store.getLong(KEY_ANCHOR_ELAPSED, -1L)
        lastContactMs = store.getLong(KEY_LAST_CONTACT, 0L)
        onMsSinceContact = store.getLong(KEY_ON_MS_SINCE_CONTACT, 0L)
        lastElapsedSeenMs = store.getLong(KEY_LAST_ELAPSED_SEEN, -1L)
        // First sighting this process: fold in monotonic time and, if
        // the boot frame changed (reboot), re-anchor at trusted now so
        // same-boot projection works from here.
        val elapsed = SystemClock.elapsedRealtime()
        accumulateOnTime(elapsed)
        if (anchorElapsedMs < 0L || elapsed < anchorElapsedMs) {
            anchorWallMs = trustedNow(
                System.currentTimeMillis(), elapsed,
                anchorWallMs, anchorElapsedMs, highWaterMs,
            )
            anchorElapsedMs = elapsed
        }
        persist(commit = true)
    }

    /** The trusted instant. Never moves backwards. */
    @Synchronized
    fun nowMs(): Long {
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        accumulateOnTime(elapsed)
        val now = trustedNow(wall, elapsed, anchorWallMs, anchorElapsedMs, highWaterMs)
        val rolledBack = wall < now - PERSIST_EVERY_MS
        if (now > highWaterMs) highWaterMs = now
        if (anchorElapsedMs < 0L || elapsed < anchorElapsedMs) {
            anchorWallMs = now
            anchorElapsedMs = elapsed
        }
        if (rolledBack ||
            lastPersistElapsedMs < 0L ||
            elapsed - lastPersistElapsedMs >= PERSIST_EVERY_MS
        ) {
            persist(commit = rolledBack)
            lastPersistElapsedMs = elapsed
        }
        return now
    }

    /**
     * A server instant (API `Date` header, network responses only).
     * Server truth wins both ways: a rolled-back phone is pulled
     * forward, a forward-poisoned high-water mark is corrected down.
     * Resets the offline-grace budget.
     */
    @Synchronized
    fun observeServerMs(serverMs: Long) {
        if (serverMs <= 0L) return
        // Bounded back-step: a hostile/chosen server Date far in
        // the past must not revive an expired entitlement or reset
        // the offline grace. Forward-poison correction within 48h
        // still lands; a larger back-step is replay/hostile.
        if (highWaterMs > 0L && serverMs < highWaterMs - 48L * 60L * 60L * 1000L) return
        // Server time is authority in BOTH directions: it pulls a
        // rolled-back phone forward and un-poisons a high-water mark
        // set by a clock that was set too far forward. Callers must
        // only pass network (never cached) response dates, so a stale
        // replay cannot drag trusted time backwards.
        val elapsed = SystemClock.elapsedRealtime()
        anchorWallMs = serverMs
        anchorElapsedMs = elapsed
        highWaterMs = serverMs
        lastContactMs = serverMs
        onMsSinceContact = 0L
        lastElapsedSeenMs = elapsed
        persist(commit = true)
        lastPersistElapsedMs = elapsed
    }

    /**
     * May a cached entitlement still be trusted offline? True until
     * [OFFLINE_GRACE_MS] of device-on time passes with no server
     * contact. No contact ever recorded (fresh install / upgrade)
     * stays fresh — the first API answer starts the budget, and a
     * never-online install holds no server entitlement to abuse.
     */
    @Synchronized
    fun entitlementFresh(): Boolean {
        if (lastContactMs <= 0L) return true
        accumulateOnTime(SystemClock.elapsedRealtime())
        return onMsSinceContact <= OFFLINE_GRACE_MS
    }

    /** Fold monotonic device-on time into the grace budget. */
    private fun accumulateOnTime(elapsed: Long) {
        val last = lastElapsedSeenMs
        if (last >= 0L && elapsed > last) {
            onMsSinceContact += elapsed - last
        }
        // Reboot (elapsed restarted) or first sighting: powered-off
        // time is unmeasurable and not charged; the budget only ever
        // grows while the device is on and the app process lives.
        lastElapsedSeenMs = elapsed
    }

    private fun persist(commit: Boolean) {
        val store = prefs ?: return
        val editor = store.edit()
            .putLong(KEY_HIGH_WATER, highWaterMs)
            .putLong(KEY_ANCHOR_WALL, anchorWallMs)
            .putLong(KEY_ANCHOR_ELAPSED, anchorElapsedMs)
            .putLong(KEY_LAST_CONTACT, lastContactMs)
            .putLong(KEY_ON_MS_SINCE_CONTACT, onMsSinceContact)
            .putLong(KEY_LAST_ELAPSED_SEEN, lastElapsedSeenMs)
        if (commit) editor.commit() else editor.apply()
    }
}
