package com.raddstream.app.viewmodel

import android.content.Context
import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.cache.CacheCoordinator
import com.raddstream.app.data.cache.CacheOrigin
import com.raddstream.app.data.cache.CachePriority
import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.KeepTtlHolder
import com.raddstream.app.data.cache.KeepsBudgetStatus
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.cache.OfflineCacheEngine
import com.raddstream.app.data.downloads.DOWNLOAD_STALL_AFTER_MS
import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadPauseKind
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DeviceDownloadsRepository
import com.raddstream.app.data.downloads.DeviceResumeOutcome
import com.raddstream.app.data.downloads.DownloadMetadataSnapshot
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DownloadService
import com.raddstream.app.data.downloads.DownloadSpeed
import com.raddstream.app.data.downloads.SmartDownloadsRunner
import com.raddstream.app.data.downloads.isUnknownQualityLabel
import com.raddstream.app.data.downloads.normalizeSavedQualityLabel
import com.raddstream.app.data.downloads.actualMintedDownloadBand
import com.raddstream.app.data.downloads.relabelPrintLabel
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.data.local.WatchHistoryEntity
import com.raddstream.app.network.models.Post
import com.raddstream.app.player.DownloadAdTriggers
import com.raddstream.app.repository.CacheRepository
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.KeepOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class KeepState { QUEUED, DOWNLOADING, PAUSED, READY, EXPIRING, NO_SPACE, FAILED, GATED, EXPIRED }

/** Keep states whose row offers Continue/Retry; every other state must not resume. */
internal fun keepRetryAllowed(state: KeepState): Boolean =
    state == KeepState.PAUSED || state == KeepState.FAILED || state == KeepState.NO_SPACE

/**
 * Frame-audit D3/D5 (29 Nov 2026): the title a download row (and the
 * completion notice) may show. Some stored rows carry the quality label
 * ("Standard quality", "720p HD") as their title — a quality is not a
 * name — so the row read as a title and the notice announced "Download
 * complete: Standard quality." A title that IS the print label, a bare
 * quality word, or the blank-title fallback ("Video") is not a title at
 * all: the row shows "Untitled download" and the notice omits the name
 * instead of announcing a quality as a title. A real title passes
 * through untouched.
 */
internal fun displayDownloadTitle(title: String, printLabel: String): String {
    val clean = title.trim()
    if (clean.isEmpty()) return "Untitled download"
    if (clean.equals("Video", ignoreCase = true)) return "Untitled download"
    if (clean.equals(printLabel.trim(), ignoreCase = true)) return "Untitled download"
    // An old row can carry the old words in its title while its label
    // already reads in today's words (or the other way round) — the
    // same label in either wording is still not a title.
    if (normalizeSavedQualityLabel(clean)
            .equals(normalizeSavedQualityLabel(printLabel.trim()), ignoreCase = true)
    ) return "Untitled download"
    if (QUALITY_ONLY_TITLE.matches(clean)) return "Untitled download"
    return clean
}

/** A whole title that is only a quality word ("720p HD", "Standard quality", "4K", "Data saver"). */
internal val QUALITY_ONLY_TITLE: Regex = Regex(
    "^(?:\\d{3,4}p(?:\\s+(?:HD|HDR|SDR|UHD|FHD))?|(?:HD|SD|FHD|UHD|4K|8K)|" +
        "(?:Standard|High|Medium|Low|Best|Original|Normal)(?:\\s+(?:quality|bitrate))?|" +
        "Data saver|Save data|quality)$",
    RegexOption.IGNORE_CASE,
)

/**
 * 7 Dec 2026 (build 2817): a preview is silent by contract — the player
 * seeding bytes ahead of the playhead must never produce a Downloads row
 * for bytes nobody asked for. The engine's own comments say so in three
 * places, but nothing enforced it, so the Auto tap's preview keep showed
 * up as a phantom "Standard" row after a force-stop and relaunch. A
 * promoted keep is USER_REQUESTED, never AUTO_PREVIEW, so it still shows.
 * Extracted so the rule is unit-testable (see DownloadsRulesTest).
 */
internal fun shouldShowKeepRow(task: CacheTaskEntity): Boolean =
    task.priorityEnum != CachePriority.AUTO_PREVIEW

/**
 * One offline keep as the Downloads screen should render it, projected from the cache engine's
 * task rows. Bytes progress is real; the expiry is the engine's retention window applied, never a
 * locally invented timer. These files are playable **only inside this app**.
 */
data class KeptItem(
    val id: String,
    val title: String,
    val printLabel: String,
    val bytesDownloaded: Long,
    val bytesTotal: Long,
    val state: KeepState,
    val expiresAtMillis: Long?,
    /**
     * The opaque redirector handle this keep plays through — the same handle a stream route
     * takes, and the only address the player may be handed. Null when the engine never got one
     * (a task created before the keep was resolved, or one the server refused to name), which
     * is why [playable] checks it rather than trusting the state alone.
     */
    val streamHandle: String? = null,
    /**
     * The engine's opaque task key, so a tap can ask for this keep's own bytes without the screen
     * ever holding a URL or a host. No provenance and no locator — an identity inside this app.
     */
    val sourceKey: String = "",
    /**
     * Live transfer rate in bytes/second (0 while calculating or stalled, never a guess) — the
     * same rolling rate the device rows carry, so the keep row can show speed and ETA too.
     */
    val bytesPerSec: Long = 0L,
    /**
     * The catalog post id this keep belongs to (0 = unknown). The auto-delete sweep matches on
     * it, never on the title — two works sharing a title must never cross-delete each other.
     */
    val postId: Int = 0,
    /** Persisted season/episode/work identity for S:E display + player scope. */
    val scope: DownloadScope = DownloadScope(),
    /**
     * Why this keep failed, in viewer words (null when there is nothing specific to say). The
     * engine stores stable tokens; this is the mapped sentence, never the raw token.
     */
    val failureReason: String? = null,
    /**
     * D12: the engine's attempt counter for this task (0 = never recorded) —
     * the row names its attempt when it fails, so a retry is a counted try.
     */
    val attempt: Int = 0,
    /**
     * D11: true when this keep has been downloading with no byte movement
     * for longer than [DOWNLOAD_STALL_AFTER_MS] — the row says "Stalled",
     * not "calculating…". Computed in [toKeptItem] from the per-task
     * last-movement marks; false for every non-downloading state.
     */
    val stalled: Boolean = false,
    /**
     * D10: the catalog poster's URL when this keep's post is already in the
     * app's cache — the row paints real art instead of the initials tile.
     * Null when the post was never cached (the common case for a keep made
     * from a bare handle): the tile stands in, never a fetched poster.
     */
    val posterUrl: String? = null,
    /** Tapped band this keep was enqueued at (3831 row merge identity). */
    val band: String? = null,
    /** 3849: enqueue wall time for FIFO queue position. */
    val enqueuedAt: Long = 0L,
    /** 3872: host from persisted recipe plan; null = unknown. */
    val hostName: String? = null,
    /** 3902: total is approximate until completion stamps actual bytes. */
    val totalApprox: Boolean = false,
    /**
     * F4: display metadata for the row's tag line, from the catalog
     * post already cached for title/poster (see [toKeptItem]) —
     * work truth only (year/genre/rating/cast), never this copy's
     * audio/subtitle tracks, which the keep row does not store.
     * Null when no post was cached: the row paints nothing extra,
     * never an invented year or rating.
     */
    val metadata: DownloadMetadataSnapshot? = null,
) {
    val progress: Float
        get() = if (bytesTotal > 0) {
            (bytesDownloaded.toFloat() / bytesTotal.toFloat())
                .coerceIn(0f, if (state == KeepState.READY || state == KeepState.EXPIRING) 1f else 0.99f)
        } else 0f

    /** Seconds until this keep finishes at the live rate, or null while calculating. */
    val etaSeconds: Long?
        get() = if (bytesPerSec > 0) {
            // 1-21: the total decides — a playlist-sized or unknown total
            // hides the ETA instead of reading "almost done" from the
            // first tick.
            DownloadSpeed.etaSeconds(bytesTotal.takeIf { it > 0 }, bytesDownloaded, bytesPerSec)
        } else {
            null
        }

    /**
     * Robo run 9: a keep whose engine task has a blank title and a "Rank #1"
     * print label (displayLabel's fallback when a rendition carries no quality
     * words) renders "Rank #1" twice on one card — once as the title (the
     * title-to-print-label fallback in toKeptItem) and once as the print
     * label — and two such keeps speak identically. The row paints the label
     * only when it says something the title does not already say.
     *
     * The title compared against is the one the row PAINTS (the caller
     * passes the display title): frame-audit D3 (29 Nov 2026) replaces a
     * title that is only the print label with "Untitled download", so
     * against the stored title the label would hide and the rank would
     * appear nowhere — against the painted title it is new information
     * and paints once.
     */
    internal fun shownPrintLabel(displayTitle: String = title): String? =
        normalizeSavedQualityLabel(printLabel).takeIf {
            it.isNotBlank() && it != displayTitle &&
                it != normalizeSavedQualityLabel(displayTitle) && !isUnknownQualityLabel(it)
        }

    /**
     * The row's spoken print label. The title rides along so two keeps that
     * share a rank label ("Rank #1") never speak identically — the painted
     * text stays the short label, the spoken line names the title too (the
     * run-6 printSpokenLabel pattern). Same display-title rule as
     * [shownPrintLabel]: the spoken title is the painted one, and a label
     * the row does not paint is not spoken either.
     */
    internal fun printLabelDescription(displayTitle: String = title): String =
        shownPrintLabel(displayTitle)?.let { "$displayTitle — $it" } ?: displayTitle

    /** Whole-file percent for the downloading line; null when the size was never learned. */
    val percent: Int?
        get() = if (bytesTotal > 0) {
            (progress * 100).toInt()
                .coerceIn(0, if (state == KeepState.READY || state == KeepState.EXPIRING) 100 else 99)
        } else null

    // A row may be tapped to play only under the same proof its
    // Downloaded badge needs (see keptItemIsDownloaded): finished
    // state, an address to play through, and a proven size. An
    // expiring keep is included deliberately: it is still here,
    // and the screen already says out loud how long it will be.
    val playable: Boolean
        get() = keptItemIsDownloaded(this)

    fun remainingMillis(now: Long): Long? = expiresAtMillis?.let { (it - now).coerceAtLeast(0) }
}

/**
 * F4: the Kept row's display snapshot from a catalog post already in
 * cache. Work-level fields only — audio/subtitle lists stay empty
 * because a post's languages describe the work, not the saved copy,
 * and painting them as this copy's tracks would be invented truth.
 * No cached post (or nothing real on it) = null, row unchanged.
 */
internal fun keptDownloadMetadata(post: Post?): DownloadMetadataSnapshot? =
    post?.let {
        DownloadMetadataSnapshot(
            year = it.year,
            genre = it.genres?.split(",")?.firstOrNull()?.trim(),
            rating = it.imdbRating,
            typeLabel = it.contentType,
            originalLanguage = it.originalLanguage ?: it.language,
            castNames = it.castNames?.split(",")?.map { name -> name.trim() }.orEmpty(),
        ).sanitized()
    }

/**
 * What a tapped keep should do: play the bytes already on this device, play through the
 * redirector handle, or explain that neither is possible yet.
 */
sealed class KeepRoute {
    data class Local(val uri: String) : KeepRoute()
    data class Stream(val handle: String) : KeepRoute()
    object NothingPlayable : KeepRoute()
}

object KeepPlayback {
    /**
     * Local bytes win whenever the engine could serve them: a complete keep needs no network, no
     * resolver round-trip, and no live upstream, and the loopback server answers `Range` so seeking
     * stays cheap. [streamHandle] is the fallback for a keep whose file the engine cannot name —
     * a task written before the resolver ever saw it, or one whose bytes were swept since.
     */
    fun route(
        localUri: String?,
        streamHandle: String?,
        playable: Boolean,
        complete: Boolean = false,
    ): KeepRoute = when {
        !localUri.isNullOrBlank() -> KeepRoute.Local(localUri)
        // A complete download is a local file, never an online stream.
        // If the engine cannot name its bytes, say so honestly instead
        // of looking online for a title already downloaded 100%.
        complete -> KeepRoute.NothingPlayable
        playable && !streamHandle.isNullOrBlank() -> KeepRoute.Stream(streamHandle)
        else -> KeepRoute.NothingPlayable
    }
}

data class StorageInfo(val freeBytes: Long, val totalBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedFraction: Float get() = if (totalBytes > 0) usedBytes.toFloat() / totalBytes.toFloat() else 0f
    val lowSpace: Boolean get() = freeBytes < LOW_SPACE_BYTES

    companion object {
        const val LOW_SPACE_BYTES = 500_000_000L // warn under ~500 MB free
    }
}

data class DownloadsUiState(
    /** Public files in `Movies/RaddStream/`, owned by Android's DownloadManager. */
    val deviceDownloads: List<DeviceDownload> = emptyList(),
    /** In-app keeps from the cache engine — private storage, expiry-bound. */
    val items: List<KeptItem> = emptyList(),
    val storage: StorageInfo? = null,
    /**
     * C-5: where the user-keeps budget stands. The storage card warns once keeps reach
     * 75% of the 8 GB budget, so a viewer learns the least-watched saved video is removed
     * first when full — before it happens, not after.
     */
    val keepsBudget: KeepsBudgetStatus? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val statusMessage: String? = null,
    /**
     * Data Saver mode (Dec 2026): the ids deferred to Wi-Fi — a download
     * the viewer asked for on mobile data while Wi-Fi-only is on. The row
     * says "Waiting for Wi-Fi" and offers "Download now" (tap-to-override).
     */
    val deferredDownloadIds: Set<String> = emptySet(),
    /** Lane3: Smart Downloads switch, shown on the Downloads page itself (Netflix pattern). */
    val smartDownloadsEnabled: Boolean = false,
    /** The notice names a sweep deletion that can still be undone (re-downloaded). */
    val canUndoSweep: Boolean = false,
    /** Lane 5: the notice names a manual delete/cancel that Undo re-queues. */
    val canUndoRemove: Boolean = false,
    /** D13: true while a pull-to-refresh re-read is in flight — the spinner. */
    val isRefreshing: Boolean = false,
    /**
     * D13: a tick that changes on every refresh, so the pull-to-refresh
     * re-read always reaches the screen even when the lists themselves are
     * unchanged — a StateFlow does not re-emit an equal list.
     */
    val refreshTick: Long = 0L,
) {
    val hasAnything: Boolean get() = deviceDownloads.isNotEmpty() || items.isNotEmpty()

    /**
     * ONE list, one word: every download on this screen, whatever system
     * owns the copy. Files first — they are the foreground downloads the
     * viewer is watching — then the in-app keeps. Each row still carries
     * its own actions and its own one state word; the split the viewer
     * used to see ("Saved to this device" vs "In-app keeps") was two
     * systems' names, not two things the viewer asked for.
     */
    val allDownloads: List<DownloadRow>
        get() = mergeDownloadRows(deviceDownloads, items)
}

// Badge and playable truth, one predicate per copy kind. READY
// alone is a claim, not proof: a row stamped READY with no URI
// (the file was never named, or its name was cleared) or no
// proven size (zero total and zero downloaded bytes) is a ghost
// -- painting it Downloaded with a Play tap promises a local
// copy that cannot play. Downloaded therefore requires all
// three: finished state, a non-blank address, and a size proof
// (declared total or downloaded bytes; either stamps a real
// file, and old rows may carry only one of them). Pure.
internal fun deviceDownloadIsDownloaded(download: DeviceDownload): Boolean =
    download.state == DeviceDownloadState.READY &&
        !download.localUri.isNullOrBlank() &&
        (download.bytesTotal > 0L || download.bytesDownloaded > 0L)

// The keep half of the same truth: READY or EXPIRING (expiring
// bytes are still on the device), an address to play through
// (the stream handle, or the engine source key its local bytes
// resolve by), and a proven size.
internal fun keptItemIsDownloaded(item: KeptItem): Boolean =
    (item.state == KeepState.READY || item.state == KeepState.EXPIRING) &&
        (!item.streamHandle.isNullOrBlank() || item.sourceKey.isNotBlank()) &&
        (item.bytesTotal > 0L || item.bytesDownloaded > 0L)

/**
 * Lane3 Netflix-pattern sections, Lane B truth (24 Dec): active rows
 * first ("Downloading"), then "Paused", then failed rows under
 * "Needs attention" (never "Downloading"), finished rows last
 * ("Downloaded"). Order inside each section unchanged (season FIFO
 * stays). A merged row is downloaded when either half is
 * downloaded under the badge proof above — an EXPIRING keep is
 * still downloaded and playable. Pure.
 */
internal fun downloadRowIsDownloaded(row: DownloadRow): Boolean = when (row) {
    is DownloadRow.Device -> deviceDownloadIsDownloaded(row.download)
    is DownloadRow.Keep -> keptItemIsDownloaded(row.item)
    // Either half downloaded = the title is downloaded: one
    // finished copy plays offline even if the other half failed.
    is DownloadRow.Both ->
        deviceDownloadIsDownloaded(row.download) || keptItemIsDownloaded(row.item)
}

/**
 * Saved-bytes truth for the header summary and the free-up-space
 * line: bytes actually on this phone, a merged Both row counted
 * once at its larger half, never double-counted. Pure.
 */
internal fun downloadsSavedBytes(rows: List<DownloadRow>): Long =
    rows.sumOf { row ->
        when (row) {
            is DownloadRow.Device -> row.download.bytesDownloaded
            is DownloadRow.Keep -> row.item.bytesDownloaded
            is DownloadRow.Both -> maxOf(
                row.download.bytesDownloaded, row.item.bytesDownloaded,
            )
        }.coerceAtLeast(0L)
    }

/** Header count truth: downloaded rows only, never every row. Pure. */
internal fun downloadedRowCount(rows: List<DownloadRow>): Int =
    rows.count { downloadRowIsDownloaded(it) }

internal enum class DownloadRowSection(val label: String) {
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    NEEDS_ATTENTION("Needs attention"),
    DOWNLOADED("Downloaded"),
}

internal fun downloadRowSection(row: DownloadRow): DownloadRowSection {
    if (downloadRowIsDownloaded(row)) return DownloadRowSection.DOWNLOADED
    val device = when (row) {
        is DownloadRow.Device -> row.download
        is DownloadRow.Both -> row.download
        is DownloadRow.Keep -> null
    }
    val keep = when (row) {
        is DownloadRow.Keep -> row.item
        is DownloadRow.Both -> row.item
        is DownloadRow.Device -> null
    }
    // A finished-state row that fails the badge proof (no URI or
    // no size) is not paused and not downloaded: it needs
    // attention, the same as a failed row, instead of hiding in
    // Paused under a state word that claims it is done.
    val ghostReady = (device != null &&
        device.state == DeviceDownloadState.READY &&
        !deviceDownloadIsDownloaded(device)) ||
        (keep != null &&
            (keep.state == KeepState.READY || keep.state == KeepState.EXPIRING) &&
            !keptItemIsDownloaded(keep))
    val failed = ghostReady || device?.state in setOf(
        DeviceDownloadState.FAILED, DeviceDownloadState.PARTIAL,
    ) || keep?.state in setOf(
        KeepState.FAILED, KeepState.NO_SPACE, KeepState.GATED, KeepState.EXPIRED,
    )
    if (failed) return DownloadRowSection.NEEDS_ATTENTION
    val active = device?.state in setOf(
        DeviceDownloadState.QUEUED, DeviceDownloadState.DOWNLOADING,
    ) || (device?.state == DeviceDownloadState.PAUSED &&
        device.pauseKind == DeviceDownloadPauseKind.PREPARING) ||
        keep?.state in setOf(KeepState.QUEUED, KeepState.DOWNLOADING)
    return if (active) DownloadRowSection.DOWNLOADING else DownloadRowSection.PAUSED
}

internal fun sectionedDownloadRows(rows: List<DownloadRow>): List<DownloadRow> =
    rows.sortedBy { downloadRowSection(it).ordinal }

/**
 * 3831 audit: same title saved Keep + Save rendered as two unlabelled
 * duplicate rows. Merge only on exact identity — same handle, same
 * scope (season/episode/post/work), same band — or an unambiguous
 * scope+band pairing when handles differ/blank. Ambiguous never
 * merges. Merged row keeps device position; unmatched keeps follow.
 */

/**
 * Same-ledger duplicate copies: two device rows (or two keeps) for
 * the SAME copy — same id, or same handle + scope + band — listed
 * twice and double-counted in the header summary, while the
 * cross-ledger merge below only ever paired device with keep.
 * Dedupe on exact identity only: a different band (quality) or a
 * different handle (host/language copy) is a distinct copy the
 * viewer may need and always stays. The survivor is the most
 * useful row (downloaded first, then most bytes saved), at the
 * first duplicate's position. Pure.
 */
internal fun dedupeDeviceDownloads(rows: List<DeviceDownload>): List<DeviceDownload> {
    fun key(row: DeviceDownload): String? {
        val handle = row.handle.trim()
        val scope = row.scope.normalized()
        val band = row.band?.trim()?.lowercase().orEmpty()
        return when {
            row.id.isNotBlank() && rows.count { it.id == row.id } > 1 ->
                "id:${row.id}"
            handle.isNotEmpty() && (scope.postId > 0 || scope.workId > 0L ||
                scope.workRef != null || scope.season > 0 || scope.episode > 0) ->
                "copy:$handle|${scope.postId}|${scope.workId}|${scope.workRef}" +
                    "|${scope.season}|${scope.episode}|$band"
            row.copyId != null && band.isNotEmpty() ->
                "copyId:${row.copyId}|$band|${scope.season}|${scope.episode}"
            else -> null
        }
    }
    fun better(a: DeviceDownload, b: DeviceDownload): Boolean =
        compareValuesBy(a, b,
            { if (deviceDownloadIsDownloaded(it)) 1 else 0 },
            { it.bytesDownloaded }) > 0
    val out = mutableListOf<DeviceDownload>()
    val at = HashMap<String, Int>()
    for (row in rows) {
        val k = key(row)
        if (k == null) { out += row; continue }
        val i = at[k]
        if (i == null) { at[k] = out.size; out += row }
        else if (better(row, out[i])) out[i] = row
    }
    return out
}

internal fun dedupeKeptItems(rows: List<KeptItem>): List<KeptItem> {
    fun key(row: KeptItem): String? {
        val handle = row.streamHandle?.trim().orEmpty()
        val scope = row.scope.normalized()
        val band = row.band?.trim()?.lowercase().orEmpty()
        return when {
            row.id.isNotBlank() && rows.count { it.id == row.id } > 1 ->
                "id:${row.id}"
            handle.isNotEmpty() && (scope.postId > 0 || scope.workId > 0L ||
                scope.workRef != null || scope.season > 0 || scope.episode > 0) ->
                "copy:$handle|${scope.postId}|${scope.workId}|${scope.workRef}" +
                    "|${scope.season}|${scope.episode}|$band"
            else -> null
        }
    }
    fun better(a: KeptItem, b: KeptItem): Boolean =
        compareValuesBy(a, b,
            { if (keptItemIsDownloaded(it)) 1 else 0 },
            { it.bytesDownloaded }) > 0
    val out = mutableListOf<KeptItem>()
    val at = HashMap<String, Int>()
    for (row in rows) {
        val k = key(row)
        if (k == null) { out += row; continue }
        val i = at[k]
        if (i == null) { at[k] = out.size; out += row }
        else if (better(row, out[i])) out[i] = row
    }
    return out
}

internal fun mergeDownloadRows(
    deviceDownloads: List<DeviceDownload>,
    items: List<KeptItem>,
): List<DownloadRow> {
    val devices = dedupeDeviceDownloads(deviceDownloads)
    val keeps = dedupeKeptItems(items)
    fun scopeKnown(scope: DownloadScope): Boolean {
        val n = scope.normalized()
        return n.postId > 0 || n.workId > 0L || n.workRef != null
    }
    fun matches(device: DeviceDownload, keep: KeptItem): Boolean {
        // 3856: a paused Keep enqueued before bands were stored (band
        // null) orphaned beside its Save row. Unknown band on either
        // side is compatible; the 1:1 ambiguity guard below still
        // refuses a guess between two candidates.
        val bandKnown = { b: String? -> !b.isNullOrBlank() && !isUnknownQualityLabel(b) }
        if (bandKnown(device.band) && bandKnown(keep.band) &&
            !sameBand(device.band, keep.band)
        ) return false
        val a = device.scope.normalized(); val b = keep.scope.normalized()
        if (a.season != b.season || a.episode != b.episode) return false
        val sameWork = (a.postId > 0 && a.postId == b.postId) ||
            (a.workId > 0L && a.workId == b.workId) ||
            (a.workRef != null && a.workRef == b.workRef)
        if (!sameWork) return false
        val handle = device.handle.trim()
        val keepHandle = keep.streamHandle?.trim().orEmpty()
        if (handle.isNotEmpty() && keepHandle.isNotEmpty()) return handle == keepHandle
        return scopeKnown(device.scope)
    }
    fun exactHandle(device: DeviceDownload, keep: KeptItem): Boolean =
        device.handle.isNotBlank() &&
            device.handle.trim() == keep.streamHandle?.trim()
    // Exact-handle merges first: a fallback pairing must never
    // steal the keep another device exact-matches, and an exact
    // candidate wins over a fallback candidate for the same
    // device. Ambiguous exact (two keeps or two devices) never
    // merges. Fallback then pairs unambiguous 1:1 as before.
    val assigned = HashMap<Int, KeptItem>()
    val usedKeeps = mutableSetOf<String>()
    devices.forEachIndexed { index, device ->
        val exact = keeps.filter {
            it.id !in usedKeeps && matches(device, it) &&
                exactHandle(device, it)
        }
        if (exact.size == 1 &&
            devices.count {
                matches(it, exact.single()) && exactHandle(it, exact.single())
            } == 1
        ) {
            assigned[index] = exact.single()
            usedKeeps += exact.single().id
        }
    }
    devices.forEachIndexed { index, device ->
        if (index in assigned) return@forEachIndexed
        val candidates = keeps.filter {
            it.id !in usedKeeps && matches(device, it)
        }
        val keep = candidates.singleOrNull()?.takeIf { candidate ->
            devices.withIndex().count { (i, other) ->
                i !in assigned && matches(other, candidate)
            } == 1
        }
        if (keep != null) {
            assigned[index] = keep
            usedKeeps += keep.id
        }
    }
    val rows = ArrayList<DownloadRow>()
    devices.forEachIndexed { index, device ->
        val keep = assigned[index]
        rows += if (keep != null) DownloadRow.Both(device, keep)
        else DownloadRow.Device(device)
    }
    rows += keeps.filter { it.id !in usedKeeps }.map { DownloadRow.Keep(it) }
    return orderActiveSeasonRows(rows)
}

/**
 * 3834: an active season queue reads E1->E2->E3. Both ledgers paint
 * newest first, so a season batch showed E3,E2,E1 and looked reversed
 * even though the pump is FIFO. Only rows of one work+season that are
 * still moving/queued reorder, in the slots they already occupy —
 * finished rows and other titles never move. Pure.
 */
internal fun orderActiveSeasonRows(rows: List<DownloadRow>): List<DownloadRow> {
    fun keyOf(row: DownloadRow): List<Any?>? {
        val (scope, active) = when (row) {
            is DownloadRow.Device -> row.download.scope to
                (row.download.state != DeviceDownloadState.READY)
            is DownloadRow.Both -> row.download.scope to
                (row.download.state != DeviceDownloadState.READY ||
                    row.item.state != KeepState.READY)
            is DownloadRow.Keep -> row.item.scope to
                (row.item.state != KeepState.READY)
        }
        val n = scope.normalized()
        if (!active || n.episode <= 0) return null
        if (n.postId <= 0 && n.workId <= 0L && n.workRef == null) return null
        return listOf(n.postId, n.workId, n.workRef, n.season)
    }
    fun episodeOf(row: DownloadRow): Int = when (row) {
        is DownloadRow.Device -> row.download.scope.normalized().episode
        is DownloadRow.Both -> row.download.scope.normalized().episode
        is DownloadRow.Keep -> row.item.scope.normalized().episode
    }
    val out = rows.toMutableList()
    rows.indices.groupBy { keyOf(rows[it]) }.forEach { (key, slots) ->
        if (key == null || slots.size < 2) return@forEach
        val sorted = slots.map { rows[it] }.sortedBy { episodeOf(it) }
        slots.forEachIndexed { i, slot -> out[slot] = sorted[i] }
    }
    return out
}

/** 3834: queue places by enqueue time (FIFO), not display order. Pure. */
internal fun queuedDevicePositions(rows: List<DownloadRow>): Map<String, Int> =
    queuedDownloadPositions(rows)

/** 3849: queued keeps name FIFO place like device rows. Pure. */
internal fun queuedKeepPositions(rows: List<DownloadRow>): Map<String, Int> =
    queuedDownloadPositions(rows)

/**
 * 3872 single FIFO queue position: Keep and Save rows share ONE
 * numbering by enqueue time (was two #1s, one per system). A merged
 * Both row counts once, at its earliest enqueue stamp. Pure.
 */
internal fun queuedDownloadPositions(rows: List<DownloadRow>): Map<String, Int> {
    data class Queued(val ids: List<String>, val enqueuedAt: Long, val season: Int, val episode: Int)
    val queued = rows.mapNotNull { row ->
        when (row) {
            is DownloadRow.Device -> row.download
                .takeIf { it.state == DeviceDownloadState.QUEUED }
                ?.let { Queued(listOf(it.id), it.enqueuedAt, it.scope.normalized().season, it.scope.normalized().episode) }
            is DownloadRow.Keep -> row.item
                .takeIf { it.state == KeepState.QUEUED }
                ?.let { Queued(listOf(it.id), it.enqueuedAt, it.scope.normalized().season, it.scope.normalized().episode) }
            is DownloadRow.Both -> {
                val deviceQueued = row.download.state == DeviceDownloadState.QUEUED
                val keepQueued = row.item.state == KeepState.QUEUED
                if (!deviceQueued && !keepQueued) null else Queued(
                    listOf(row.download.id, row.item.id),
                    listOf(row.download.enqueuedAt, row.item.enqueuedAt)
                        .filter { it > 0L }.minOrNull() ?: 0L,
                    row.download.scope.normalized().season,
                    row.download.scope.normalized().episode,
                )
            }
        }
    }
    val out = HashMap<String, Int>()
    queued.sortedWith(compareBy({ it.enqueuedAt }, { it.season }, { it.episode }))
        .forEachIndexed { index, q -> q.ids.forEach { out[it] = index + 1 } }
    return out
}

internal val DownloadRow.deviceOrNull: DeviceDownload?
    get() = when (this) {
        is DownloadRow.Device -> download
        is DownloadRow.Both -> download
        is DownloadRow.Keep -> null
    }

/** One row of the single Downloads list — the system that owns the copy is its detail, not its kind. */
sealed interface DownloadRow {
    data class Device(val download: DeviceDownload) : DownloadRow
    data class Keep(val item: KeptItem) : DownloadRow
    /** Same copy saved both ways: both badges/actions, removal per side. */
    data class Both(val download: DeviceDownload, val item: KeptItem) : DownloadRow
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cacheRepository: CacheRepository,
    private val catalogRepository: CatalogRepository,
    private val keepTtl: KeepTtlHolder,
    private val deviceDownloads: DeviceDownloadsRepository,
    private val cacheEngine: OfflineCacheEngine,
    private val watchHistoryDao: WatchHistoryDao,
    private val settingsRepository: ServerSettingsRepository,
    private val smartDownloads: SmartDownloadsRunner,
    /** Download ad triggers; null in hand-built tests. Fire-and-forget only. */
    private val downloadAdTriggers: DownloadAdTriggers? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState = _uiState.asStateFlow()

    private var autoDeleteWatched: Boolean = false

    /** The auto-delete sweep runs once per ViewModel lifetime, not on every list emission. */
    private var sweepDone = false

    /** The Smart Downloads catch-up pass runs once per ViewModel lifetime, like the sweep. */
    private var smartPassDone = false

    /** Keeps the last sweep deleted, so Undo can re-queue them (fresh download, bytes are gone). */
    private var lastSwept: List<KeptItem> = emptyList()

    /** Lane 5: last manually removed keep, for delete-Undo (device rows snapshot in the repo). */
    private var lastRemovedKeep: KeptItem? = null

    /**
     * D15: ids of rows already finished when this ViewModel first saw
     * them — they complete silently; only a row that finishes WHILE the
     * screen is open announces itself.
     */
    private val knownReadyIds = mutableSetOf<String>()
    private var seededReady = false
    /**
     * DL-3 (7 Dec 2026): the two lists arrive on separate flows, and the
     * first noteReady call used to seed from whichever list had arrived
     * — so a row that was already finished before Downloads opened (a
     * completed file from an earlier session) announced "Download
     * complete." the moment the other list landed. The seed waits until
     * BOTH flows have emitted at least once; until then noteReady says
     * nothing at all.
     */
    private var seenTasksEmission = false
    private var tasksJob: kotlinx.coroutines.Job? = null
    private var seenDeviceEmission = false
    /**
     * DL-6 (7 Dec 2026): rows the viewer already removed, waiting for
     * their flow to confirm the deletion (id → removal time). The row
     * leaves the list the moment the tap lands; the flow's next emission
     * prunes the id once the row is really gone. A removal the engine
     * never confirms stops hiding after the window, so a failed delete
     * cannot hide a row forever — the row comes back instead.
     */
    private val pendingRemovedKeepIds = mutableMapOf<String, Long>()
    private val pendingRemovedDeviceIds = mutableMapOf<String, Long>()
    private val _completionEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /**
     * D15: one event per row that finishes while the screen is open — the
     * screen ticks the haptic once per event.
     */
    val completionEvents: SharedFlow<String> = _completionEvents.asSharedFlow()

    /** 3902: storage-header refresh throttle (progress ticks are ~250ms). */
    private var lastStorageReadMs = 0L
    private var lastStorageBytes = -1L

    /**
     * 3902: the storage header moves WITH download progress — it used
     * to read once at init/refresh, so free space never changed while
     * gigabytes landed. Re-read StatFs at most once a second and only
     * when the downloaded byte sum actually moved (or first read).
     */
    private var storageRefreshJob: kotlinx.coroutines.Job? = null

    private fun refreshStorageNow() {
        lastStorageReadMs = System.currentTimeMillis()
        lastStorageBytes = _uiState.value.deviceDownloads.sumOf { it.bytesDownloaded } +
            _uiState.value.items.sumOf { it.bytesDownloaded }
        val storage = readStorage()
        if (storage != null && storage != _uiState.value.storage) {
            _uiState.update { it.copy(storage = storage) }
        }
    }

    private fun maybeRefreshStorage() {
        val now = System.currentTimeMillis()
        val bytes = _uiState.value.deviceDownloads.sumOf { it.bytesDownloaded } +
            _uiState.value.items.sumOf { it.bytesDownloaded }
        if (!shouldRefreshStorage(lastStorageReadMs, now, lastStorageBytes, bytes)) {
            // 3956: a throttled change (e.g. a delete landing <1s after
            // the last read, with nothing left downloading to emit
            // again) was dropped forever — storage stayed stale.
            // Schedule the trailing read instead of losing it.
            if (bytes != lastStorageBytes && storageRefreshJob?.isActive != true) {
                storageRefreshJob = viewModelScope.launch {
                    kotlinx.coroutines.delay(1_100L)
                    refreshStorageNow()
                }
            }
            return
        }
        refreshStorageNow()
    }

    /**
     * 3956: after a delete the file unlink is async — re-read now and
     * once more after it lands, bypassing the progress throttle.
     */
    private fun refreshStorageAfterDelete() {
        refreshStorageNow()
        storageRefreshJob?.cancel()
        storageRefreshJob = viewModelScope.launch {
            // 3960: deleting a multi-GB partial can take longer than
            // one 1.5s trailing read to unlink — the meter stayed
            // stale until manual refresh. Re-read on a short ladder.
            for (delayMs in STORAGE_DELETE_REREAD_DELAYS_MS) {
                kotlinx.coroutines.delay(delayMs)
                refreshStorageNow()
            }
        }
    }

    /** D11: per-task (bytes, last-movement time) for keeps — the stall clock. */
    private val keepProgressMarks = mutableMapOf<Long, Pair<Long, Long>>()

    /** D13: the last task rows seen, so a pull-to-refresh can re-project without waiting for the engine to emit. */
    private var lastTasks: List<CacheTaskEntity> = emptyList()

    private fun collectTasks() {
        tasksJob?.cancel()
        tasksJob = viewModelScope.launch {
            // 1-23: corrupt Room DB degrades to loadError + Retry re-collects.
            // No trailing empty-list emission after the error: it
            // ran the collect below, which cleared loadError in the same
            // breath — the error erased itself, the Retry button never
            // showed, and refresh() never re-collected. The flow simply
            // ends; the error stays until a retry succeeds (collect
            // clears it) or fails again (this catch re-sets it).
            // seenTasksEmission marks the tasks side answered-with-error
            // so the device-downloads collector cannot flip isLoading
            // back on and hide the error behind the skeleton.
            cacheRepository.tasksFlow()
                .catch {
                    seenTasksEmission = true
                    _uiState.update { s -> s.copy(loadError = "Downloads did not load. Try again.", isLoading = false) }
                }
                .collect { rows ->
                    lastTasks = rows
                    seenTasksEmission = true
                    val items = rows.mapNotNull(::toKeptItem)
                        .filterNot { isPendingRemoved(pendingRemovedKeepIds, it.id) }
                    prunePendingRemoved(pendingRemovedKeepIds, rows.map { it.id.toString() }.toSet())
                    _uiState.update { it.copy(items = items, isLoading = !seenDeviceEmission, loadError = null) }
                    maybeRefreshStorage()
                    noteReady()
                    sweepWatched(items)
                }
        }
    }

    init {
        viewModelScope.launch {
            settingsRepository.autoDeleteWatched.collect { autoDeleteWatched = it }
        }
        viewModelScope.launch {
            settingsRepository.smartDownloadsEnabled.collect { enabled ->
                _uiState.update { it.copy(smartDownloadsEnabled = enabled) }
                if (enabled) runSmartDownloadsPass()
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(storage = readStorage()) }
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Lane 5: prove READY files still exist on open, so a
            // file deleted outside the app never paints "Downloaded"
            // with a dead Play tap (refresh re-checks too).
            runCatching { deviceDownloads.reconcileReadyFiles() }
        }
        viewModelScope.launch {
            // C-5: the keeps-budget warning lives on the storage card — read it once here
            // (and again on every pull-to-refresh) so the screen warns before the budget
            // is hit, not after a keep is refused. A gate failure degrades to no warning,
            // never to a broken screen.
            runCatching { cacheRepository.keepsBudgetStatus() }.onSuccess { status ->
                _uiState.update { it.copy(keepsBudget = status) }
            }
        }
        collectTasks()
        viewModelScope.launch {
            deviceDownloads.downloads.collect { rows ->
                seenDeviceEmission = true
                val visible = rows.filterNot { isPendingRemoved(pendingRemovedDeviceIds, it.id) }
                prunePendingRemoved(pendingRemovedDeviceIds, rows.map { it.id }.toSet())
                _uiState.update { it.copy(deviceDownloads = visible, isLoading = !seenTasksEmission) }
                maybeRefreshStorage()
                noteReady()
            }
        }
        // Data Saver mode (Dec 2026): the deferred-to-Wi-Fi set, so a
        // waiting row can say "Waiting for Wi-Fi" and offer "Download now".
        viewModelScope.launch {
            settingsRepository.deferredDownloads.collect { ids ->
                _uiState.update { it.copy(deferredDownloadIds = ids) }
            }
        }
    }

    /**
     * D13: a real refresh, not a spinner that lies — re-read storage,
     * re-project the last task rows (with fresh stall marks and rates),
     * and bump [DownloadsUiState.refreshTick] so the re-read reaches the
     * screen even when the lists are unchanged. No repo change: the engine
     * owns its rows; this screen only re-reads what it already holds.
     */
    fun refresh() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("downloads", "refresh")
        if (_uiState.value.loadError != null) collectTasks()
        viewModelScope.launch {
            // loadError is NOT cleared here: it stays on screen until
            // the re-collect above succeeds (collect clears it) or
            // fails again (catch re-sets it) — clearing it up front
            // flashed the empty state and hid a still-broken load.
            _uiState.update { it.copy(isRefreshing = true, storage = readStorage()) }
            // Lane 5 offline truth: a READY file deleted outside the
            // app must stop painting "Downloaded" with a dead tap.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { deviceDownloads.reconcileReadyFiles() }
            }
            runCatching { cacheRepository.keepsBudgetStatus() }.onSuccess { status ->
                _uiState.update { it.copy(keepsBudget = status) }
            }
            reprojectKeeps()
            _uiState.update {
                it.copy(isRefreshing = false, refreshTick = System.currentTimeMillis())
            }
            noteReady()
        }
    }

    /**
     * DL-6: re-project the last task rows (the same projection the flow
     * collect runs), honouring rows the viewer already removed. Used by
     * pull-to-refresh and by the cancel-failure path, where the row must
     * come back at once instead of waiting for the engine's next emission.
     */
    private fun reprojectKeeps() {
        val items = lastTasks.mapNotNull(::toKeptItem)
            .filterNot { isPendingRemoved(pendingRemovedKeepIds, it.id) }
        prunePendingRemoved(pendingRemovedKeepIds, lastTasks.map { it.id.toString() }.toSet())
        _uiState.update { it.copy(items = items) }
    }

    /**
     * DL-6: true while a removed row is still hidden, waiting for its flow
     * to confirm the deletion. An entry older than the window stops hiding
     * — the removal never landed, so the row comes back on the next
     * emission instead of staying hidden forever.
     */
    private fun isPendingRemoved(pending: MutableMap<String, Long>, id: String): Boolean {
        val addedAt = pending[id] ?: return false
        if (System.currentTimeMillis() - addedAt > PENDING_REMOVAL_WINDOW_MS) {
            pending.remove(id)
            return false
        }
        return true
    }

    /** DL-6: drop pending ids the fresh emission no longer carries — the deletion landed. */
    private fun prunePendingRemoved(pending: MutableMap<String, Long>, liveIds: Set<String>) {
        pending.keys.retainAll(liveIds)
    }

    /**
     * D15: announce a row that finishes while this screen is open. The
     * first sighting seeds the known set silently — a row that was already
     * finished when Downloads opened is not news. A finished row that
     * leaves the list is pruned, so re-adding it later announces again.
     * Each new finish emits one [completionEvents] event (the screen's
     * haptic tick) and names the title in the status line, which the live
     * region reads aloud.
     */
    private fun noteReady() {
        // DL-3: no seed, no announcement, until both lists have arrived —
        // seeding on one list alone announced rows that were already
        // finished before this screen opened ("Download complete." over a
        // list in which nothing finished while the screen was open).
        if (!seenTasksEmission || !seenDeviceEmission) return
        val state = _uiState.value
        // Announce only proven downloads (badge truth): a READY
        // ghost with no URI or size is not a completion.
        val readyNow = state.items
            .filter { keptItemIsDownloaded(it) }
            .map { "keep-${it.id}" } +
            state.deviceDownloads
                .filter { deviceDownloadIsDownloaded(it) }
                .map { "device-${it.id}" }
        if (!seededReady) {
            knownReadyIds.addAll(readyNow)
            seededReady = true
            return
        }
        val newly = readyNow.filterNot { it in knownReadyIds }
        knownReadyIds.retainAll(readyNow.toSet())
        knownReadyIds.addAll(newly)
        if (newly.isEmpty()) return
        viewModelScope.launch {
            newly.forEach { id ->
                _completionEvents.emit(id)
                // Frame-audit D5: the notice names the title — but only a
                // real one. A row whose stored title is just its quality
                // label announces a plain "Download complete." instead of
                // "Download complete: Standard quality."
                val item = state.items.firstOrNull { "keep-${it.id}" == id }
                val download = state.deviceDownloads.firstOrNull { "device-${it.id}" == id }
                val rawTitle = item?.title ?: download?.title
                val printLabel = item?.printLabel ?: download?.printLabel ?: ""
                val title = rawTitle?.let { displayDownloadTitle(it, printLabel) }
                _uiState.update {
                    it.copy(
                        statusMessage = if (title != null && title != "Untitled download") {
                            "Download complete: $title."
                        } else {
                            "Download complete."
                        },
                    )
                }
            }
        }
    }

    /**
     * D11: the keep-side stall clock — true only while the engine says
     * LOADING and the byte count has not moved for longer than
     * [DOWNLOAD_STALL_AFTER_MS]. A task that is not loading clears its
     * mark, so a paused row never reads as stalled.
     */
    private fun isKeepStalled(task: CacheTaskEntity): Boolean {
        if (task.stateEnum != CacheTaskState.LOADING) {
            keepProgressMarks.remove(task.id)
            return false
        }
        val now = System.currentTimeMillis()
        val prev = keepProgressMarks[task.id]
        if (prev == null || prev.first != task.downloadedBytes) {
            keepProgressMarks[task.id] = task.downloadedBytes to now
            return false
        }
        return now - prev.second > DOWNLOAD_STALL_AFTER_MS
    }

    /**
     * "Free up space", from the storage card: re-read storage and say, in
     * one honest line, how much space this screen's downloads hold and how
     * to free it. There is no bulk-delete behind the button — a finished
     * title is removed with its own ×, never silently in bulk — so the
     * button explains instead of deleting.
     */
    fun freeUpSpace() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("downloads", "free-space")
        viewModelScope.launch {
            val downloadsBytes = downloadsSavedBytes(_uiState.value.allDownloads)
            _uiState.update { it.copy(storage = readStorage(), statusMessage = freeUpSpaceMessage(downloadsBytes)) }
        }
    }

    fun clearStatus() {
        lastSwept = emptyList()
        lastRemovedKeep = null
        _uiState.update { it.copy(statusMessage = null, canUndoSweep = false, canUndoRemove = false) }
    }

    /**
     * Real, cheap, and always meaningful: how much space is left on the app's primary storage.
     * Used for the storage warning + the "playable only in this app" explanation.
     */
    private fun readStorage(): StorageInfo? = try {
        val stat = StatFs(context.filesDir.absolutePath)
        StorageInfo(freeBytes = stat.availableBytes, totalBytes = stat.totalBytes)
    } catch (_: Exception) {
        null
    }

    // --- engine actions ---

    fun cancel(item: KeptItem) {
        val taskId = item.id.toLongOrNull()
        if (taskId == null) {
            // Lane 5 silent dead tap: say so instead of idling.
            _uiState.update { s -> s.copy(statusMessage = "Could not cancel that download.") }
            return
        }
        lastRemovedKeep = item
        // DL-6: the tap registers at once — the row leaves the list now,
        // with a notice naming it, instead of waiting on the engine's
        // delete to reach the list (the device showed ~20–30 s of nothing).
        // A cancel that fails puts the row back at once (see below).
        acknowledgeRemoval(item.id, item.title, item.printLabel, isKeep = true)
        viewModelScope.launch {
            runCatching { cacheRepository.cancel(taskId) }
                .onFailure {
                    pendingRemovedKeepIds.remove(item.id)
                    lastRemovedKeep = null
                    reprojectKeeps()
                    _uiState.update { s -> s.copy(statusMessage = "Could not cancel that download.", canUndoRemove = false) }
                }
        }
    }

    /**
     * DL-6: hide the row now and name the removal in the notice, so the
     * viewer can tell the tap registered. The pending entry keeps the row
     * hidden until the flow confirms it is gone (or the window expires).
     */
    private fun acknowledgeRemoval(id: String, title: String, printLabel: String, isKeep: Boolean) {
        val pending = if (isKeep) pendingRemovedKeepIds else pendingRemovedDeviceIds
        pending[id] = System.currentTimeMillis()
        val message = removedDownloadMessage(title, printLabel)
        // Lane 5 delete-undo: manual delete/cancel offers Undo like
        // the sweep always did — confirm dialog first, Undo after.
        // A device row is undoable only when the repo snapshot can
        // re-fetch its copy; a keep needs its stream handle.
        val undoable = if (isKeep) {
            lastRemovedKeep?.streamHandle?.isNotBlank() == true
        } else {
            deviceDownloads.canUndoRemove()
        }
        _uiState.update { s ->
            if (isKeep) {
                s.copy(items = s.items.filterNot { it.id == id }, statusMessage = message, canUndoRemove = undoable, canUndoSweep = false)
            } else {
                s.copy(deviceDownloads = s.deviceDownloads.filterNot { it.id == id }, statusMessage = message, canUndoRemove = undoable, canUndoSweep = false)
            }
        }
        refreshStorageAfterDelete()
    }

    /**
     * Delete finished movies on their own, to free the space. Only a fully
     * downloaded keep (READY/EXPIRING) whose post id is in the watched set is
     * touched — a download still in flight is never deleted, and a series
     * keep never matches, because the watched set holds movie rows only.
     * Series episodes are deleted at the player instead, when the episode
     * ends (`PlayerViewModel.maybeAutoDeleteWatchedEpisode`): there the
     * identity is the episode's own cache key, so one watched episode can
     * never delete the rest of the season. The notice names what went, and
     * offers Undo — so the deletion is never silent and never final.
     *
     * Matched by post id, never by title: two works sharing a title (a
     * remake, a same-name series) must never cross-delete each other, and a
     * keep whose post id was never plumbed (0, legacy rows) is never swept.
     * Runs once per ViewModel lifetime: the old every-emission sweep could
     * delete a finished movie the moment Downloads opened, before the viewer
     * could replay it.
     */
    private fun sweepWatched(items: List<KeptItem>) {
        if (sweepDone || !autoDeleteWatched) return
        sweepDone = true
        viewModelScope.launch {
            val watched = runCatching { watchedPostIds(watchHistoryDao.findMovieRows()) }.getOrNull()
                ?: return@launch
            if (watched.isEmpty()) return@launch
            val finished = items.filter {
                (it.state == KeepState.READY || it.state == KeepState.EXPIRING) &&
                    it.postId > 0 && it.postId in watched
            }
            if (finished.isEmpty()) return@launch
            lastSwept = finished
            finished.forEach { item ->
                item.id.toLongOrNull()?.let { runCatching { cacheRepository.cancel(it) } }
            }
            _uiState.update { s ->
                s.copy(
                    statusMessage = if (finished.size == 1) {
                        "Deleted ${finished.first().title} — you finished watching it."
                    } else {
                        "Deleted ${finished.size} finished downloads."
                    },
                    canUndoSweep = true,
                )
            }
        }
    }

    /**
     * Smart Downloads (plan E2): the catch-up pass — once per ViewModel
     * lifetime, when the switch is on, fetch the next unwatched episode
     * of each followed series. One honest line when it starts something
     * or when a gate stops it; silent when there is nothing to download,
     * like the warm path. A pass that never ran (the switch is off) says
     * nothing at all.
     */
    /** Lane3: the Downloads-page Smart Downloads switch (same store Settings uses). */
    fun setSmartDownloadsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(smartDownloadsEnabled = enabled) }
        if (enabled) smartPassDone = false
        viewModelScope.launch {
            runCatching { settingsRepository.saveSmartDownloadsEnabled(enabled) }
        }
    }

    private fun runSmartDownloadsPass() {
        if (smartPassDone) return
        smartPassDone = true
        viewModelScope.launch {
            val result = runCatching { smartDownloads.runCatchUp() }.getOrNull() ?: return@launch
            val message = when {
                result.enqueuedTitles.size == 1 ->
                    "Auto next episode started saving ${result.enqueuedTitles.first()}."
                result.enqueuedTitles.size > 1 ->
                    "Auto next episode started saving ${result.enqueuedTitles.size} episodes."
                result.skippedNoWifi ->
                    "Auto next episode needs Wi-Fi — the next episode will save when you're back on Wi-Fi."
                result.skippedLowSpace ->
                    "Auto next episode paused — not enough free space on this phone."
                // REA #5: the budget stopped at least one episode — the
                // pass still fetched what fit, so this line only shows
                // when nothing was enqueued at all.
                result.skippedOverCap ->
                    "Downloads For You is full. Delete a downloaded episode or raise the limit in Settings."
                else -> null
            } ?: return@launch
            _uiState.update { it.copy(statusMessage = message) }
        }
    }

    /**
     * Undo the last auto-delete sweep: re-queue each deleted keep from its
     * stored handle, so it downloads again from scratch — the bytes are
     * gone, and no Undo can pretend otherwise. A keep whose handle is gone
     * cannot come back, so it is skipped and the notice says what happened.
     */
    fun undoSweep() {
        val swept = lastSwept
        lastSwept = emptyList()
        _uiState.update { it.copy(statusMessage = null, canUndoSweep = false) }
        if (swept.isEmpty()) return
        viewModelScope.launch {
            var restored = 0
            swept.forEach { item ->
                val handle = item.streamHandle?.takeIf { it.isNotBlank() } ?: return@forEach
                val ok = runCatching {
                    cacheRepository.keep(
                        handle = handle,
                        title = item.title,
                        sizeBytes = item.bytesTotal.takeIf { it > 0 },
                        resumable = true,
                        printLabel = item.printLabel,
                        postId = item.postId,
                        scope = item.scope,
                    )
                }.getOrNull()
                if (ok is KeepOutcome.Enqueued ||
                    ok is KeepOutcome.AlreadyKept
                ) {
                    restored++
                }
            }
            _uiState.update { s ->
                s.copy(
                    statusMessage = if (restored == swept.size) {
                        if (restored == 1) "Downloading ${swept.first().title} again." else "Downloading ${restored} titles again."
                    } else if (restored > 0) {
                        "Downloading $restored of ${swept.size} titles again — the rest could not be started again."
                    } else {
                        "Could not start those downloads again."
                    },
                )
            }
        }
    }

    fun retry(item: KeptItem) {
        // One truth with the row: only PAUSED (Continue) and
        // FAILED/NO_SPACE (Retry) resume. A stale tap on any other
        // state must say so instead of silently doing nothing
        // (READY/EXPIRING), restarting an expired keep, or clearing
        // a Premium gate the row never offered to clear.
        if (!keepRetryAllowed(item.state)) {
            _uiState.update { s ->
                s.copy(statusMessage = when (item.state) {
                    KeepState.READY, KeepState.EXPIRING -> "That download is already saved."
                    KeepState.DOWNLOADING, KeepState.QUEUED -> "That download is already on its way."
                    KeepState.GATED -> "That download needs Premium."
                    KeepState.EXPIRED -> "That download has expired. Remove it and download it again."
                    else -> "Could not continue that download."
                })
            }
            return
        }
        val taskId = item.id.toLongOrNull()
        if (taskId == null) {
            _uiState.update { s -> s.copy(statusMessage = "Could not continue that download.") }
            return
        }
        viewModelScope.launch {
            // DL-7: a Retry with no connection must say so at once — the
            // engine's resolve would only fail the same way, silently,
            // and the row would sit unchanged (the device showed exactly
            // that: no visible state, no message).
            if (ConnectivityProbe.current(context) == NetworkClass.NONE) {
                _uiState.update { s ->
                    s.copy(statusMessage = "No internet — check Wi-Fi or mobile data and try again.")
                }
                return@launch
            }
            runCatching { cacheRepository.resume(taskId) }
                .onSuccess { started ->
                    if (!started) {
                        _uiState.update { s -> s.copy(statusMessage =
                            com.raddstream.app.data.downloads
                                .PremiumDownloadGate.LIMIT_MESSAGE) }
                    }
                }
                .onFailure { _uiState.update { s -> s.copy(statusMessage = "Could not continue that download.") } }
        }
    }

    /** Pause a keep: its bytes stay on disk and the engine leaves it alone until Resume. */
    fun pause(item: KeptItem) {
        val taskId = item.id.toLongOrNull()
        if (taskId == null) {
            _uiState.update { s -> s.copy(statusMessage = "Could not pause that download.") }
            return
        }
        viewModelScope.launch {
            runCatching { cacheRepository.pause(taskId) }
                .onFailure { _uiState.update { s -> s.copy(statusMessage = "Could not pause that download.") } }
        }
    }

    /**
     * Pause every moving/queued download. One background pass, not one
     * durable disk commit per row on the main thread: device rows go
     * through the repository's single-commit batch (each row keeps its
     * own pause rule, preparing rows included), and keeps pause in the
     * same pass instead of one main-thread launch each.
     */
    fun pauseAll() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("downloads", "pause-all")
        val state = _uiState.value
        val deviceIds = state.deviceDownloads.filter { it.canPause }.map { it.id }
        val keepIds = state.items
            .filter { it.state == KeepState.DOWNLOADING || it.state == KeepState.QUEUED }
            .map { it.id.toLongOrNull() }
        if (deviceIds.isEmpty() && keepIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            deviceDownloads.requestPauseAll(deviceIds)
            var failed = keepIds.any { it == null }
            keepIds.filterNotNull().forEach { taskId ->
                runCatching { cacheRepository.pause(taskId) }
                    .onFailure { failed = true }
            }
            if (failed) {
                _uiState.update { s -> s.copy(statusMessage = "Could not pause that download.") }
            }
        }
    }

    // --- public download service actions ---

    fun pauseDownload(item: DeviceDownload) {
        if (!item.canPause) {
            // Lane 5 silent dead tap: the row moved under the finger.
            _uiState.update { s ->
                s.copy(statusMessage = "That download is not running, so there is nothing to pause.")
            }
            return
        }
        deviceDownloads.requestPause(item.id)
    }

    fun resumeDownload(item: DeviceDownload) {
        // Stale tap on a row that offers no Continue/Retry: name the
        // real state. The repository answer for these rows used to
        // read "remove it and download it again" even for a READY
        // file or a download already moving.
        if (!item.canResume) {
            _uiState.update { s ->
                s.copy(statusMessage = when {
                    item.state == DeviceDownloadState.READY -> "That download is already saved."
                    item.pauseKind == DeviceDownloadPauseKind.PREPARING ->
                        "That download is still being prepared."
                    else -> "That download is already on its way."
                })
            }
            return
        }
        // DL-7: a Retry that starts nothing must say why — the old call
        // returned Unit, so an exhausted row (Attempt 6 of 6) and an
        // offline row both sat unchanged with no visible answer at all.
        viewModelScope.launch {
            if (ConnectivityProbe.current(context) == NetworkClass.NONE) {
                _uiState.update { s ->
                    s.copy(statusMessage = "No internet — check Wi-Fi or mobile data and try again.")
                }
                return@launch
            }
            when (deviceDownloads.requestResume(item.id, manualRetry = true)) {
                DeviceResumeOutcome.Exhausted ->
                    _uiState.update { s ->
                        s.copy(statusMessage = "No tries left — remove this download and try again.")
                    }
                DeviceResumeOutcome.ResolveFailed ->
                    _uiState.update { s ->
                        s.copy(statusMessage = "Couldn't connect just now — try again.")
                    }
                DeviceResumeOutcome.Started -> {
                    // A resumed download actually started again:
                    // download-started ask beside it, never awaited.
                    downloadAdTriggers?.let { triggers ->
                        viewModelScope.launch {
                            runCatching { triggers.onDownloadStarted() }
                        }
                    }
                }
                // Lane 5 silent dead tap: READY/gone rows answered
                // with nothing at all.
                DeviceResumeOutcome.PremiumLimit ->
                    _uiState.update { s ->
                        s.copy(statusMessage =
                            com.raddstream.app.data.downloads
                                .PremiumDownloadGate.LIMIT_MESSAGE)
                    }
                DeviceResumeOutcome.Offline ->
                    _uiState.update { s ->
                        s.copy(statusMessage =
                            com.raddstream.app.data.downloads
                                .PremiumDownloadGate.OFFLINE_MESSAGE)
                    }
                DeviceResumeOutcome.NotResumable ->
                    _uiState.update { s ->
                        s.copy(statusMessage = "That download cannot be resumed. Remove it and download it again.")
                    }
            }
        }
    }

    /**
     * Data Saver mode (Dec 2026): tap-to-override for a download deferred
     * to Wi-Fi. The service clears the deferral itself (ACTION_START_NOW)
     * so the in-memory mirror updates before the pump reads it — a
     * ViewModel-side clear would race the pump and the tap would look
     * dead. On mobile data this is the viewer's explicit choice to spend
     * data now, so no Wi-Fi check here.
     */
    fun downloadNow(item: DeviceDownload) {
        if (ConnectivityProbe.current(context) == NetworkClass.NONE) {
            _uiState.update { s ->
                s.copy(statusMessage = "No internet — check Wi-Fi or mobile data and try again.")
            }
            return
        }
        if (!DownloadService.startNow(context, item.id)) {
            _uiState.update { s ->
                s.copy(statusMessage = "Could not start that download just now — tap Download now again.")
            }
        }
    }

    /** 3834: a stalled moving row gets a real Retry — restart the
     *  transfer (bytes kept) instead of only naming the stall. */
    fun restartDownload(item: DeviceDownload) {
        // Retry on a stalled row only: a stale tap after the transfer
        // recovered must not restart a healthy download, and an
        // offline tap must say so like Continue/Retry do instead of
        // claiming "Restarting" and then failing silently.
        if (item.state != DeviceDownloadState.DOWNLOADING || !item.stalled) {
            _uiState.update { s ->
                s.copy(statusMessage = if (item.state == DeviceDownloadState.DOWNLOADING) {
                    "That download is already moving."
                } else {
                    "That download is not running, so there is nothing to restart."
                })
            }
            return
        }
        if (ConnectivityProbe.current(context) == NetworkClass.NONE) {
            _uiState.update { s ->
                s.copy(statusMessage = "No internet — check Wi-Fi or mobile data and try again.")
            }
            return
        }
        val restarted = DownloadService.restart(context, item.id)
        _uiState.update { s ->
            s.copy(
                statusMessage = if (restarted) {
                    "Restarting that download — saved bytes are kept."
                } else {
                    "Could not restart that download just now — tap Retry again."
                },
            )
        }
    }

    /** b3729 Preparing cap: fail preparing rows past the timeout. */
    fun expireStalePreparing() {
        // Scope B: the expiry can load/persist the whole ledger;
        // that I/O belongs on IO, not the main thread that opened
        // Downloads or ticked the slow timer. The batched expiry
        // emits through the downloads flow when it lands.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { deviceDownloads.expireStalePreparing() }
        }
    }

    fun removeDownload(item: DeviceDownload) {
        // DL-6: the tap registers at once — the row leaves the list now,
        // with a notice naming it. A device row that is still writing is
        // removed by the service; the pending entry keeps the row hidden
        // until the service confirms it is gone.
        // Device flaw (29 Dec 2026): snapshot/load/deleteOutput/persist
        // ran synchronously on the main thread, so the confirm dialog
        // could not even paint its dismissal — Delete read unresponsive
        // and rows accumulated. Hide first, delete on IO.
        acknowledgeRemoval(item.id, item.title, item.printLabel, isKeep = false)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Snapshot for Undo before any delete path runs.
            deviceDownloads.snapshotRemoved(item.id)
            if (deviceDownloads.canUndoRemove()) {
                _uiState.update { it.copy(canUndoRemove = true) }
            }
            deviceDownloads.requestRemove(item.id)
        }
    }

    /**
     * Lane 5 delete-undo: re-queue the last manually removed
     * download — device row from the repo snapshot (same copy), or
     * keep from its stream handle. Bytes are gone either way; Undo
     * downloads again and says so, never pretends otherwise.
     */
    fun undoRemove() {
        val keep = lastRemovedKeep
        lastRemovedKeep = null
        _uiState.update { it.copy(statusMessage = null, canUndoRemove = false) }
        val keepHandle = keep?.streamHandle?.takeIf { it.isNotBlank() }
        if (keep != null && keepHandle != null) {
            viewModelScope.launch {
                val ok = runCatching {
                    cacheRepository.keep(
                        handle = keepHandle,
                        title = keep.title,
                        sizeBytes = keep.bytesTotal.takeIf { it > 0 },
                        resumable = true,
                        printLabel = keep.printLabel,
                        postId = keep.postId,
                        scope = keep.scope,
                    )
                }.getOrNull()
                _uiState.update { s ->
                    s.copy(
                        statusMessage = if (ok is KeepOutcome.Enqueued || ok is KeepOutcome.AlreadyKept) {
                            "Downloading ${keep.title} again."
                        } else {
                            "Could not start that download again."
                        },
                    )
                }
            }
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val title = runCatching { deviceDownloads.undoRemove() }.getOrNull()
            _uiState.update { s ->
                s.copy(
                    statusMessage = if (title != null) {
                        "Downloading $title again."
                    } else {
                        "Could not start that download again."
                    },
                )
            }
        }
    }

    /**
     * Project one engine task onto a list row. Every field is honest: the state comes straight from
     * the state machine, a pause is only labelled "no space" when the engine parked it for that
     * reason, and a finished ephemeral keep gets the retention window's own expiry stamp.
     *
     * Returns null for a row that must never render: DELETED is already filtered by the query,
     * and EXPIRED is never written by any code (the sweeper retires expired tasks straight to
     * DELETED), so a row in either state is a stale read, not a list entry.
     */
    private fun toKeptItem(task: CacheTaskEntity): KeptItem? {
        // A preview the viewer never asked for must never render a row
        // (see shouldShowKeepRow above).
        if (!shouldShowKeepRow(task)) return null
        val now = System.currentTimeMillis()
        val expiresAt = expiryFor(task)
        val state = when (task.stateEnum) {
            CacheTaskState.QUEUED -> KeepState.QUEUED
            CacheTaskState.LOADING -> KeepState.DOWNLOADING
            CacheTaskState.PAUSED ->
                when (task.lastError) {
                    CacheCoordinator.ERR_NO_SPACE -> KeepState.NO_SPACE
                    CacheCoordinator.ERR_GATED -> KeepState.GATED
                    else -> KeepState.PAUSED
                }
            CacheTaskState.COMPLETED ->
                if (expiresAt != null && expiresAt - now <= EXPIRING_SOON_MILLIS) KeepState.EXPIRING else KeepState.READY
            CacheTaskState.FAILED -> KeepState.FAILED
            // Frame-audit D4 (29 Nov 2026): an EXPIRED keep is TTL-aged
            // and pending deletion — but the file is STILL ON THE DEVICE
            // (CacheStateMachine NEEDS_FILE includes EXPIRED), so dropping
            // the row made the list disagree with the storage meter (rows
            // vanished while storage still read 2.9 GB). The row stays
            // visible as EXPIRED, not playable, with Delete. Only DELETED
            // — the file actually gone — drops the row.
            CacheTaskState.EXPIRED -> KeepState.EXPIRED
            CacheTaskState.DELETED -> return null
        }
        // 3849 orphan keep: enrich title/poster/quality from scope post
        // + band when the task row itself carries none.
        val cached = task.downloadScope().postId.takeIf { it > 0 }
            ?.let { catalogRepository.cachedPost(it) }
        // F4: same already-cached post the poster fallback reads —
        // in-memory only, never a fetch for metadata.
        val cachedForMeta = cached ?: task.releaseId.toInt().takeIf { it > 0 }
            ?.let { catalogRepository.cachedPost(it) }
        // Lane B: paint the band the pinned/minted recipe really
        // saves, not the pointer band an old row was enqueued under.
        val keepPlan = com.raddstream.app.player.recipe.RecipePlanCodec
            .decode(task.recipePlanJson)
        val keepWinner = keepPlan?.let { plan ->
            plan.recipes.firstOrNull { it.recipeId != null && it.recipeId == plan.mintedRecipeId }
        }
        val actualBand = keepWinner?.let {
            actualMintedDownloadBand(it, task.band ?: keepPlan.band ?: task.printLabel)
        }
        return KeptItem(
            id = task.id.toString(),
            // A title is a title: the print label is a quality, not a name,
            // and "Saved file" is a status, not a name either. Old rows whose
            // title was never stored fall back to the print label, then to
            // an honest untitled.
            title = task.title.ifBlank { cached?.let { it.cleanTitle ?: it.title }?.takeIf { it.isNotBlank() } ?: normalizeSavedQualityLabel(task.printLabel).ifBlank { "Untitled download" } },
            // Read path: old saved rows read in today's simple words;
            // the stored task row is untouched.
            printLabel = normalizeSavedQualityLabel(relabelPrintLabel(task.printLabel.ifBlank { task.band.orEmpty() }, actualBand)),
            bytesDownloaded = task.downloadedBytes,
            bytesTotal = task.totalSizeBytes,
            state = state,
            expiresAtMillis = expiresAt,
            streamHandle = task.resourceId?.takeIf { it.isNotBlank() },
            sourceKey = task.sourceKey,
            bytesPerSec = cacheRepository.liveRateBytesPerSec(task.id),
            // The task row's releaseId carries the catalog post id for a
            // keep (0 = unknown, never auto-deleted); see CacheSeeds.
            postId = task.downloadScope().postId,
            scope = task.downloadScope(),
            failureReason = if (state == KeepState.FAILED) failureReasonFor(task.lastError) else null,
            attempt = task.attempt,
            stalled = isKeepStalled(task),
            // D10: real art only when the post is already cached — the
            // in-memory lookup never fetches, so an uncached post stays
            // on the initials tile instead of inventing a poster.
            posterUrl = cachedForMeta?.posterUrl?.takeIf { it.isNotBlank() },
            band = actualBand ?: task.band,
            enqueuedAt = task.createdAtWallClock,
            hostName = keepPlan?.hostName(),
            totalApprox = state != KeepState.READY && state != KeepState.EXPIRING &&
                task.totalSizeBytes > 0L &&
                task.linkKind == CacheCoordinator.KIND_HLS,
            metadata = keptDownloadMetadata(cachedForMeta),
        )
    }

    /**
     * Resolve a tap. The engine answers from the file manifest, so a keep the sweep already
     * truncated — or one that never finished landing — has no local address and falls back to the
     * handle rather than opening a player on bytes that are not there.
     */
    suspend fun playRoute(item: KeptItem): KeepRoute {
        if (runCatching { cacheRepository.localPlayLocked(item.id) }
                .getOrDefault(false)
        ) {
            _uiState.update { it.copy(statusMessage =
                "This download is part of Premium now. " +
                "It stays saved on this phone.") }
            return KeepRoute.NothingPlayable
        }
        val complete = item.state == KeepState.READY || item.state == KeepState.EXPIRING
        val local = if (complete) {
            runCatching { cacheEngine.playableUriForSourceKey(item.sourceKey) }.getOrNull()
        } else {
            null
        }
        return KeepPlayback.route(local, item.streamHandle, item.playable, complete = complete)
    }

    private var warmJob: Job? = null
    private var lastWarmedHandle: String? = null

    /**
     * Batch C — warm a keep's stream handle in the background, on tap.
     *
     * Only the redirector path (`KeepRoute.Stream`) warms: a keep with
     * local bytes plays them with no network at all, and a local tap never
     * reaches this. Same shape and guard as
     * [LiveTvViewModel.warmChannel] — a metadata-only
     * `GET /api/v1/stream?redirect=0` that makes the server live-resolve
     * and bank the answer, so the player's redirector 302s from cache
     * instead of paying the resolve inside "Finding your video". It runs
     * in parallel with the navigation, never gates it, and a warm that
     * fails is silent.
     */
    fun warmStreamHandle(handle: String) {
        if (!shouldWarmHandle(handle, lastWarmedHandle)) return
        warmJob?.cancel()
        warmJob = viewModelScope.launch {
            val warmed = runCatching {
                withTimeout(30_000) { catalogRepository.resolveStream(handle) }
            }.isSuccess
            if (warmed) lastWarmedHandle = handle
        }
    }

    /** The row said Play and nothing behind it is playable any more — say so instead of idling. */
    /** Offline expiry lock: true = show Premium, do not play. */
    fun localPlayLocked(download: DeviceDownload): Boolean {
        val locked = deviceDownloads.localPlayLocked(download.id)
        if (locked) {
            _uiState.update { it.copy(statusMessage =
                "This download is part of Premium now. " +
                "It stays saved on this phone.") }
        }
        return locked
    }

    fun reportUnplayable() {
        _uiState.update { it.copy(statusMessage = "That download is no longer on this phone. Refresh, then try again.") }
    }

    /** The retention window's own expiry for a finished ephemeral keep; null for a permanent one. */
    private fun expiryFor(task: CacheTaskEntity): Long? {
        if (task.originEnum == CacheOrigin.USER_KEEP) return null
        if (task.stateEnum != CacheTaskState.COMPLETED) return null
        // Read live from [KeepTtlHolder] — the same source the sweep deletes against — so this row
        // cannot promise a minute the engine has no intention of honouring. A settings change lands
        // on the next task emission; nothing here owns a timer of its own.
        return task.createdAtWallClock + keepTtl.ttlHours().millis
    }

    companion object {
        const val EXPIRING_SOON_MILLIS = 60 * 60_000L // last hour before auto-delete reads "Expiring"
        /** DL-6: a removed row stays hidden this long without a confirming emission. */
        const val PENDING_REMOVAL_WINDOW_MS = 30_000L
    }
}

/**
 * The ids of finished works, from watch-history rows — the same
 * end-guard as the Continue Watching rail, matched by identity instead of by title
 * string. My List's "Unwatched first" sort uses this: two works sharing
 * a clean title (a remake, a same-name series) must never cross-mark
 * each other, and a series counts as watched when any episode of it is
 * finished, because every episode row carries the series' own post id.
 * Rows that cannot be routed to a work (`postId <= 0`) are not finished
 * works and drop out here. The Downloads auto-delete sweep uses this too:
 * a finished movie's keep is deleted by post id, never by title.
 */
fun watchedPostIds(rows: List<WatchHistoryEntity>): Set<Int> =
    rows.filter { it.durationMs > 0 && it.positionMs >= it.durationMs - WatchHistoryEntity.END_GUARD_MS }
        .map { it.postId }
        .filter { it > 0 }
        .toSet()

/**
 * The engine's stable failure token, in viewer words. A token with no
 * mapping renders nothing — the generic line stands alone rather than
 * leaking an internal token onto the screen.
 */
internal fun failureReasonFor(lastError: String?): String? = when (lastError) {
    "ephemeral_dead" -> "This copy stopped. Try another copy."
    "no_fresh_url" -> "This download expired. Try again from the title page."
    "transient" -> "Internet stopped the download."
    "sequential_failed" -> "The download could not be completed."
    else -> null
}

/**
 * Phase 4 (Downloads #5): the device side's stable failure kind, in viewer
 * words — the mirror of [failureReasonFor] for the keep side. Same shape:
 * an unknown or null kind renders nothing, so the generic status line
 * stands alone rather than leaking a raw code ("HTTP 404") or a wire
 * value ("Unexpected content type: text/html") onto the screen. Applied in
 * [DeviceDownloadsRepository.toUi]; the composable stays dumb and keeps
 * painting `failureReason` verbatim.
 */
internal fun deviceFailureReasonFor(errorKind: String?): String? = when (errorKind) {
    "link_expired" -> "This copy is no longer available. Try again from the title page."
    "host_refused" -> "This download could not start. Try another copy."
    "rate_limited" -> "Too many requests at once. Wait a minute, then retry."
    "transfer_failed" -> "Internet stopped. Tap Retry to continue where it stopped."
    "incomplete_file" -> "The download stopped before it finished."
    "save_failed" -> "Could not save on this phone. Check phone space and try again."
    "file_missing" -> "The saved file is missing on this phone. Tap Retry to download it again."
    // HLS-to-file (9 Dec 2026): the playlist is live, not finished — only a finished
    // video can be saved as a file. A retry re-checks the playlist; a stream that has
    // since finished saves then.
    "not_vod" -> "Live TV can't be saved as a download."
    // 3714: preparation never reached enqueue — retry re-resolves.
    "prepare_failed" -> "Couldn't prepare this download. Tap Retry."
    else -> null
}

/** The "Free up space" line: the real bytes this screen's downloads hold, and the honest way to free them. */
internal fun freeUpSpaceMessage(downloadsBytes: Long): String =
    if (downloadsBytes > 0) {
        "Downloads here use ${formatDownloadSize(downloadsBytes)}. Remove a finished title with its × to free space."
    } else {
        "Nothing downloaded here yet — there is nothing to free up."
    }

/**
 * DL-6: the removal notice — it names the title the row carried, so the
 * viewer can tell which download went. An untitled row says only that a
 * download went, never "Removed Untitled download."
 */
internal fun removedDownloadMessage(title: String, printLabel: String): String {
    val clean = displayDownloadTitle(title, printLabel)
    return if (clean == "Untitled download") "Download removed." else "Removed $clean."
}

/** Decimal size words: the one formatter every surface reads. */
internal fun formatDownloadSize(bytes: Long): String =
    com.raddstream.app.player.QualityOption.formatBytes(bytes)

/**
 * 3902 storage-header throttle: re-read when bytes moved and at
 * least a second passed (first read always). Pure.
 */
/** 3960: trailing storage re-reads after a delete (unlink lag). */
internal val STORAGE_DELETE_REREAD_DELAYS_MS = listOf(1_500L, 2_500L, 5_000L)

internal fun shouldRefreshStorage(
    lastReadMs: Long,
    nowMs: Long,
    lastBytes: Long,
    bytes: Long,
): Boolean = lastBytes < 0L || (bytes != lastBytes && nowMs - lastReadMs >= 1_000L)
