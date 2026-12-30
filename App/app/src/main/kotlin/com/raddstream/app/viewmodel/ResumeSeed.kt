package com.raddstream.app.viewmodel

/**
 * Where a newly launched playback starts when nobody typed a number in.
 *
 * Four things can answer that, and they are not equally trustworthy, so the order is stated
 * once here instead of being re-improvised at each play entry point:
 *
 *  1. an explicit start (a quality switch mid-scene, "Play again from", a pack offset) — the
 *     caller already holds it and nothing below may second-guess it;
 *  2. a position this process measured ([inProcessMs], the live `resumeByTarget` map) — the
 *     viewer is watching right now and a remembered row cannot be newer than that;
 *  3. a row the sync account pulled, which is another device's answer to "where did viewing
 *     stop", and the only answer a device that never opened this scope can have;
 *  4. a row THIS device wrote before its process died. [resumeByTarget] is in-memory, so a
 *     second viewing session found nothing to resume from even while the Continue watching
 *     rail was still showing the timestamp — the tile promised a place the tape never went.
 *
 * A null answer means "seed nothing", and the existing path starts at 0 exactly as it did.
 * The account row is asked before the local row because that order was already the documented
 * behaviour of this entry point; where both exist this device's own write is what the rail
 * fell back to, not a competing claim.
 */
object ResumeSeed {

    /**
     * Total cap for one seed lookup, purge + Room + sync included.
     * The sync reads were capped individually, but the purge/Room
     * reads before them were not — a hung first-launch purge held
     * the first Play tap for 139 s on device (filesunny proof,
     * 31 Dec 2026) while the call-site comment promised five
     * seconds. The seed is a nicety: past this cap Play starts
     * from the local seed already applied (or 0), never waits.
     */
    fun totalCapMs(syncTimeoutMs: Long): Long = maxOf(syncTimeoutMs, 5_000L)

    fun seedFor(
        explicitStartMs: Long?,
        inProcessMs: Long?,
        syncedMs: Long?,
        localHistoryMs: Long?,
    ): Long? = when {
        explicitStartMs != null -> null
        inProcessMs != null -> null
        else -> syncedMs ?: localHistoryMs
    }

    /**
     * Session 126 (audit bug d): the same handle re-opened after the viewer watched
     * further on another device must re-seed to the NEWER position — the old code
     * bailed out whenever a row already existed in `resumeByTarget`, so a position
     * that changed elsewhere was silently ignored. This answers the question the
     * bail-out used to answer with "nothing": given the position already seeded
     * ([existingMs]) and the freshest rows known ([syncedMs], [localHistoryMs]),
     * return the later position when it is strictly later than what is seeded, else
     * null. The seedFor rule is preserved — a remembered row never wins over a
     * position this process measured; this only decides between remembered rows.
     */
    fun newerSeed(existingMs: Long?, syncedMs: Long?, localHistoryMs: Long?): Long? {
        val freshest = listOfNotNull(syncedMs, localHistoryMs).maxOrNull() ?: return null
        return if (existingMs == null || freshest > existingMs) freshest else null
    }

    /**
     * Local-first seed ordering: the on-device row is applied BEFORE
     * any sync read, so a sync hang/timeout can never drop it (the old
     * single-timeout seed computed localMs, then awaited sync, and
     * cancellation discarded the local seed unwritten). Sync only
     * enriches afterwards via [enrichedSeed].
     */
    fun localFirstSeed(existingMs: Long?, localHistoryMs: Long?): Long? =
        if (existingMs == null) localHistoryMs
        else newerSeed(existingMs, null, localHistoryMs)

    /** Sync enrichment: a later synced row wins; timeout (null) or an older row changes nothing. */
    fun enrichedSeed(currentMs: Long?, syncedMs: Long?): Long? =
        newerSeed(currentMs, syncedMs, null)

    // Latest-event resume: position alone cannot say which row is
    // newest. A viewer who rewound on another device (or restarted
    // from the beginning) wrote a SMALLER position LATER, and the
    // max-position rule above silently overruled them with the
    // older, further position -- the tape jumped ahead of where
    // they deliberately left it. When rows carry their write time,
    // the latest event wins, whatever its position. The
    // position-only functions above stay for rows that carry no
    // timestamp; callers with timestamps must use these.

    /** One remembered resume write: where viewing stopped, and when that was written. */
    data class ResumeEvent(val positionMs: Long, val updatedAtMs: Long)

    /**
     * The latest of [events] by write time, or null when none is
     * usable. A negative position or a non-positive write time is
     * not an event. Position 0 IS an event (a deliberate restart):
     * it must be able to overrule an older further position. Ties
     * keep the first event named, so callers order ties by trust
     * (this device before the account).
     */
    fun latestEvent(vararg events: ResumeEvent?): ResumeEvent? =
        events.filterNotNull()
            .filter { it.positionMs >= 0L && it.updatedAtMs > 0L }
            .maxByOrNull { it.updatedAtMs }

    /**
     * Seed from the latest remembered event among [synced] and
     * [local], judged against the event already applied
     * ([existing], null when nothing is seeded yet). Returns the
     * position to seed -- which may be smaller than the existing
     * one, or 0 for a restart -- or null when the existing event
     * is already the latest and nothing should change. An event
     * with the same write time as the existing one changes
     * nothing: equal stamps cannot prove a newer intent, and
     * re-seeding on them would flap between devices. This never
     * overrules a position measured in this process; that guard
     * stays with the caller, as in [seedFor].
     */
    fun latestEventSeed(
        existing: ResumeEvent?,
        synced: ResumeEvent?,
        local: ResumeEvent?,
    ): Long? {
        // Local first: on a tie this device's own write is the
        // one the viewer can see, so it wins the tie-break.
        val latest = latestEvent(local, synced) ?: return null
        if (existing != null && latest.updatedAtMs <= existing.updatedAtMs) {
            return null
        }
        return latest.positionMs
    }
}
