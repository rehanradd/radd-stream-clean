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
 * Resume clocks banked before identity-gated banking (Build 4987)
 * may belong to a different title: opening title B while title A
 * sat in the singleton service banked A's clock under B, and B
 * then resumed/paused at A's position forever. No read-side rule
 * can tell a poisoned 26:10 from a real one, so the first launch
 * of the fixed build drops every stored resume clock once —
 * history rows, art and downloads stay; only positions reset.
 * Positions banked after the purge are identity-proved.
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
