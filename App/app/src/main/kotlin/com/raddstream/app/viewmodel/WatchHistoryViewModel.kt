package com.raddstream.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.data.local.WatchHistoryMerge
import com.raddstream.app.repository.FavoritesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Watch history, from the same source the Continue watching rail reads — local rows this
 * device wrote while playing, folded with a newer synced position for the same scope —
 * minus the rail's one filter: this screen lists everything, newest first, including a
 * title watched to the end. The refusal filter is the same one the rail applies
 * ([AdultPolicy.listableRows]), so a title the server stopped serving does not reappear
 * here after leaving Home.
 */
@HiltViewModel
class WatchHistoryViewModel @Inject constructor(
    private val watchHistoryDao: WatchHistoryDao,
    private val syncedProgressDao: SyncedProgressDao,
    private val favoritesRepository: FavoritesRepository,
) : ViewModel() {

    // Lane 8 (23 Dec 2026): null = not loaded yet. The old emptyList()
    // initial value painted "Nothing watched yet" on every entry
    // until Room emitted — an empty state claiming a fact the screen
    // did not know yet. Empty is only true after the first emission.
    private val _rows = MutableStateFlow<List<HistoryRow>?>(null)
    val rows = _rows.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                watchHistoryDao.observeRecent(WatchHistoryMerge.HISTORY_LIMIT * 2),
                syncedProgressDao.observeRecent(WatchHistoryMerge.HISTORY_LIMIT * 2),
                favoritesRepository.observeRefusedIds(),
            ) { local, synced, refused ->
                // A history row is a cached surface like any other: it names a work this
                // device watched, and the ledger may have refused an answer about it since.
                // `flagOf` is a constant null because `watch_history` keeps no adult column —
                // the table is written by playback, and no payload ever told us a flag. Null is
                // "not told", which [AdultPolicy] reads as no evidence either way, so the refusal
                // is what removes a row here and a 200 later puts it back.
                AdultPolicy.listableRows(
                    rows = WatchHistoryMerge.mergeAll(local, synced),
                    flagOf = { null },
                    refusedOf = { it.postId in refused },
                )
            }
                // 1-23: a corrupt Room DB throws on the first query — a
                // torn file must empty the list, never crash the launch.
                .catch { emit(emptyList()) }
                .collect { merged ->
                    _rows.value = merged.map { WatchHistoryRow.of(it) }
                }
        }
        // Lane 8 (23 Dec 2026): one bounded revalidation pass per
        // visit, over the RAW ids (before the refusal filter) so a
        // title that became proven again also returns. Before this,
        // only saved rows were ever probed (My List), so a watched
        // title the server stopped serving leaked in History forever.
        // A failed pass changes nothing on screen; next visit retries.
        viewModelScope.launch {
            try {
                // Synced rows carry no post id and only fold onto a
                // local row, so the local ids are the whole set.
                val ids = watchHistoryDao
                    .observeRecent(WatchHistoryMerge.HISTORY_LIMIT * 2)
                    .first()
                    .map { it.postId }
                    .distinct()
                favoritesRepository.revalidatePostIds(ids)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The ledger keeps what it held — same rule as My List.
            }
        }
    }

    /**
     * Empty the whole record, local and synced together. The merge only ever
     * folds a synced row onto a local row this device already knows, so
     * clearing the local table alone would empty the list — the synced clear
     * keeps the two stores from disagreeing about what was forgotten.
     */
    fun clearAll() {
        viewModelScope.launch {
            watchHistoryDao.clear()
            syncedProgressDao.clear()
        }
    }

    private val _removed = MutableStateFlow<WatchHistoryEntity?>(null)
    /** Last removed row, for the Undo snackbar. */
    val removed = _removed.asStateFlow()

    /** Forget exactly one scope, local and synced together. */
    fun removeRow(row: HistoryRow) {
        viewModelScope.launch {
            _removed.value = watchHistoryDao.findScope(
                row.workRef, row.seasonNumber, row.episodeNumber,
            )
            watchHistoryDao.remove(row.workRef, row.seasonNumber, row.episodeNumber)
            syncedProgressDao.remove(row.workRef, row.seasonNumber, row.episodeNumber)
        }
    }

    /** Undo the last remove: the exact saved row goes back. */
    fun undoRemove() {
        val entity = _removed.value ?: return
        _removed.value = null
        viewModelScope.launch { watchHistoryDao.insertIfAbsent(entity) }
    }

    fun clearRemoved() { _removed.value = null }
}
