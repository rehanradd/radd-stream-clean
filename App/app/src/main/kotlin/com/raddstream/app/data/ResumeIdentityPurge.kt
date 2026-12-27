package com.raddstream.app.data

import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.WatchHistoryDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One-time purge decision, pure seam for tests: clear + mark only
 * when the purge has not run yet. A clear that throws never marks,
 * so the next read retries instead of trusting poisoned clocks.
 */
internal suspend fun runResumeIdentityPurgeOnce(
    alreadyDone: Boolean,
    clear: suspend () -> Unit,
    markDone: suspend () -> Unit,
): Boolean {
    if (alreadyDone) return false
    clear()
    markDone()
    return true
}

/**
 * Resume clocks banked up to Build 4994 may belong to a different
 * title: opening title B while title A sat in the singleton
 * service banked A's clock under B, and B then resumed/paused at
 * A's position forever. The v1 purge (Build 4988) cleared older
 * rows, but shared clocks still painted on 4994 — rows banked
 * since v1, before the same-work drift-accept hardening, cannot
 * be told from real ones. First launch of this build drops every
 * stored resume clock once more (v2) — history rows, art and
 * downloads stay; only positions reset.
 */
@Singleton
class ResumeIdentityPurge @Inject constructor(
    private val settingsRepository: ServerSettingsRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val syncedProgressDao: SyncedProgressDao,
    private val localResumeRepository: LocalResumeRepository,
) {
    private val mutex = Mutex()
    @Volatile private var doneInProcess: Boolean = false

    /** Idempotent; safe to await before every resume read. */
    suspend fun ensure() {
        if (doneInProcess) return
        mutex.withLock {
            if (doneInProcess) return
            runCatching {
                runResumeIdentityPurgeOnce(
                    alreadyDone = settingsRepository.resumeIdentityPurgeDone.first(),
                    clear = {
                        watchHistoryDao.clearAllPositions()
                        syncedProgressDao.clear()
                        localResumeRepository.clearAllPositions()
                    },
                    markDone = { settingsRepository.setResumeIdentityPurgeDone() },
                )
            }.onSuccess { doneInProcess = true }
            // On failure doneInProcess stays false: next read retries.
        }
    }
}
