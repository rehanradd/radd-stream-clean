package com.raddstream.app.data.cache

import com.raddstream.app.data.downloads.CachedRange
import com.raddstream.app.data.downloads.SegmentJournal
import com.raddstream.app.data.downloads.reuseJournal
import com.raddstream.app.player.recipe.RecipePlanCodec
import java.io.File

/**
 * Smart downloader (8 Dec 2026): the adoption decision — does this download
 * reuse bytes the viewer already watched?
 *
 * The player writes to the cache engine during playback (auto-preview
 * tasks keyed by the redirector handle through [KeepIdentity.sourceKeyFor]),
 * while the downloader never touched it. This class answers, for one
 * download handle + print label, whether the download may adopt the
 * verified cache prefix and fetch only the rest.
 *
 * Pure decision over the three Room DAOs, so a unit test pins it with
 * in-memory fakes (see SmartDownloadAdoptionTest). The caller owns the
 * side effects: pinning the task ([CacheCoordinator.pinForDownload]),
 * copying the prefix, and deleting the cache task on success.
 */
sealed interface ReuseDecision {
    /** Copy cached ranges from [cacheFile]; journal fetches only missing chunks. */
    data class Reuse(
        val cacheFile: File,
        val prefixBytes: Long,
        val totalBytes: Long,
        val ranges: List<CachedRange> = emptyList(),
        val journal: SegmentJournal? = null,
        val copyId: Long? = null,
    ) : ReuseDecision

    /** No cache task, no verified prefix, or HLS — full download from 0. */
    data object NoReuse : ReuseDecision

    /** A different quality was watched (e.g. watched 480p, downloading 1080p). */
    data class QualityMismatch(val watchedPrintLabel: String) : ReuseDecision
}

class SmartDownloadAdoption(
    private val taskDao: CacheTaskDao,
    private val manifestDao: ByteRangeManifestDao,
    private val fileDao: CacheFileDao,
) {

    /**
     * Decide for one download [handle] (the opaque redirector handle the
     * download was enqueued by) and the requested [printLabel] (quality
     * rung, e.g. "1080p"). Rules, in order:
     *
     * 1. Blank handle → [ReuseDecision.NoReuse].
     * 2. No cache task for the handle → [ReuseDecision.NoReuse].
     * 3. HLS task → [ReuseDecision.NoReuse] (downloads refuse HLS anyway).
     * 4. The task's print label is non-blank and differs from the requested
     *    one → [ReuseDecision.QualityMismatch]. Different qualities are
     *    different handles, so this is normally unreachable — defense in
     *    depth, and the source of the honest UI message.
     * 5. Verified prefix (`contiguousPrefix`) <= 0 → [ReuseDecision.NoReuse].
     * 6. No cache file on disk, or shorter than the prefix → [ReuseDecision.NoReuse].
     * 7. Otherwise [ReuseDecision.Reuse] with the file, the prefix, and the
     *    task's total. Only the contiguous prefix [0, prefix) is ever
     *    copied — never the pre-allocated zero tail.
     */
    suspend fun decide(
        handle: String,
        printLabel: String,
        downloadCopyId: Long? = null,
        downloadExactTotal: Long? = null,
    ): ReuseDecision {
        if (handle.isBlank()) return ReuseDecision.NoReuse
        val sourceKey = KeepIdentity.sourceKeyFor(handle)
        val task = taskDao.getBySourceKey(sourceKey) ?: return ReuseDecision.NoReuse
        if (task.linkKind == CacheCoordinator.KIND_HLS) return ReuseDecision.NoReuse
        val watchedLabel = task.printLabel.trim()
        // 3849: Keep label "720p" vs Save "720p · High" is same copy —
        // compare band height when both name one, exact text otherwise.
        fun height(label: String): Int? =
            Regex("(\\d{3,4})\\s*p", RegexOption.IGNORE_CASE).find(label)?.groupValues?.get(1)?.toIntOrNull()
        val wh = height(watchedLabel); val rh = height(printLabel)
        if (watchedLabel.isNotEmpty() && watchedLabel != printLabel.trim() &&
            !(wh != null && wh == rh)
        ) {
            return ReuseDecision.QualityMismatch(watchedLabel)
        }
        // Completed Keep may have no manifest prefix rows; its verified
        // downloadedBytes is the prefix (file length checked below).
        val prefix = maxOf(
            manifestDao.contiguousPrefix(task.id),
            if (task.stateEnum == CacheTaskState.COMPLETED) task.downloadedBytes else 0L,
        )
        if (prefix <= 0L) return ReuseDecision.NoReuse
        // Phase C: watched reuse only same exact copy + exact size.
        // Handle/label alone is not identity proof.
        val watchedCopyId = RecipePlanCodec.decode(task.recipePlanJson)
            ?.remintRecipe()?.copyId
        if (downloadCopyId != null || downloadExactTotal != null) {
            if (watchedCopyId == null || watchedCopyId != downloadCopyId) {
                return ReuseDecision.NoReuse
            }
            if (downloadExactTotal == null || downloadExactTotal <= 0L ||
                task.totalSizeBytes != downloadExactTotal
            ) {
                return ReuseDecision.NoReuse
            }
        }
        val file = fileDao.getBySourceKey(sourceKey)
            .mapNotNull { it.path.takeIf { path -> path.isNotBlank() }?.let { path -> File(path) } }
            .firstOrNull { it.exists() && it.length() >= prefix }
            ?: return ReuseDecision.NoReuse
        val ranges = runCatching { manifestDao.getForTask(task.id) }.getOrDefault(emptyList())
            .map { CachedRange(it.start, it.end) }
            .filter { it.endExclusive > it.start }
            .ifEmpty { listOf(CachedRange(0L, prefix)) }
        val journal = if (downloadCopyId != null && downloadExactTotal != null) {
            reuseJournal(
                watchedCopyId?.toString(), downloadCopyId.toString(),
                task.totalSizeBytes, downloadExactTotal, ranges,
            )
        } else null
        return ReuseDecision.Reuse(
            file, prefix, task.totalSizeBytes, ranges, journal, watchedCopyId,
        )
    }
}
