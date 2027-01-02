package com.raddstream.app.data.downloads

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.raddstream.app.data.CrashRecorder
import com.raddstream.app.data.QualityCategory
import com.raddstream.app.data.cache.CacheCoordinator
import com.raddstream.app.data.cache.KeepIdentity
import com.raddstream.app.data.cache.MegaProxyHolder
import com.raddstream.app.data.cache.MegaStartError
import com.raddstream.app.data.cache.RetryPolicy
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.downloadRedirectUrl
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.withVipPass
import com.raddstream.app.network.stripBearerParams
import com.raddstream.app.player.AudioTrackMatcher
import com.raddstream.app.player.OfflineSidecarKind
import com.raddstream.app.player.classifyOfflineSidecar
import com.raddstream.app.player.PastedText
import com.raddstream.app.player.classifyPastedText
import com.raddstream.app.player.directVideoMime
import com.raddstream.app.player.directVideoTitle
import com.raddstream.app.player.ladderProtocolFor
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipePlanCodec
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.viewmodel.deviceFailureReasonFor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The six states a public download can be in. PARTIAL is a download that
 * ended with some segments done and some missing after all retries (R3):
 * the bytes and the segment journal are kept, the file is NEVER marked
 * READY, and a Resume retries only the missing segments.
 */
enum class DeviceDownloadState { QUEUED, DOWNLOADING, PAUSED, READY, FAILED, PARTIAL }

/**
 * What one [DeviceDownloadsRepository.autoResumeInterrupted] pass did.
 * Android 15 refuses a dataSync foreground-service start from a
 * BOOT_COMPLETED receiver (and any background start can be refused),
 * so "rows recovered to QUEUED" and "service actually started" are
 * different facts: a caller that cannot tell them apart silently
 * drops the resume. [waitingForForeground] is that gap — the rows
 * stay QUEUED in the persisted ledger (the durable resume flag) and
 * the caller owes the viewer a tap-to-resume notification; the next
 * app foreground also retries through the same pass.
 */
data class AutoResumeOutcome(
    val nextQueuedId: String? = null,
    val nextQueuedTitle: String? = null,
    val queuedCount: Int = 0,
    val serviceStarted: Boolean = false,
    val ledgerFailed: Boolean = false,
) {
    val waitingForForeground: Boolean
        get() = nextQueuedId != null && !serviceStarted
}

/**
 * Stable failure kinds for device downloads (Phase 4, Downloads #5). The
 * kind is what the row's viewer sentence is mapped from; the stored
 * free-text `error` is a diagnostic only and is never displayed. One
 * spelling, in one place, so a typo cannot silently unmap a failure.
 */
object DeviceDownloadErrorKind {
    const val LINK_EXPIRED = "link_expired"
    const val HOST_REFUSED = "host_refused"
    const val RATE_LIMITED = "rate_limited"
    const val TRANSFER_FAILED = "transfer_failed"
    const val INCOMPLETE_FILE = "incomplete_file"
    const val SAVE_FAILED = "save_failed"
    /** Lane 5: READY row whose saved file is gone from the device. */
    const val FILE_MISSING = "file_missing"
    /**
     * HLS-to-file (9 Dec 2026): the playlist is live, not finished — only a VOD playlist
     * can be saved as a file, so the transfer refuses before any segment moves.
     */
    const val NOT_VOD = "not_vod"
    /**
     * 3714: the tap never got as far as enqueue — the resolve/verify
     * step before any row existed failed, timed out, or was refused.
     * The preparing row (see [DeviceDownloadPauseKind.PREPARING]) is
     * marked FAILED with this kind so Downloads shows a retryable row
     * instead of "Nothing downloaded yet". A retry re-resolves the
     * stored handle, exactly like [LINK_EXPIRED].
     */
    const val PREPARE_FAILED = "prepare_failed"
}

/**
 * Screenshot pass 2 (30 Nov 2026): why a download sits PAUSED. A row that
 * stopped at 1% with no reason reads as broken — the viewer cannot tell a
 * tap from a death. `user` is a tap on Pause (in-app button, swipe, or the
 * notification action); `stopped` is the job dying on its own (the service
 * destroyed, the app killed, the coroutine cancelled for any other reason).
 * One spelling, in one place, like [DeviceDownloadErrorKind]. Old persisted
 * rows carry null and the row keeps the generic line — an unknown cause is
 * never invented.
 */
object DeviceDownloadPauseKind {
    const val USER = "user"
    const val STOPPED = "stopped"
    /**
     * 3714: not paused at all — the row was written at tap time, before
     * the resolve/verify step that decides which download system owns
     * the copy, so Downloads shows the attempt from the first second.
     * It sits in PAUSED only because the service pump must never pick
     * it up (its URL is not verified yet); the enqueue adopts the same
     * row in place, and any failure marks it FAILED. A preparing row
     * found at process start means preparation died with the process:
     * [recoverInterruptedEntries] fails it for a visible retry.
     */
    const val PREPARING = "preparing"
}

/**
 * D11: a download whose byte count has not moved for longer than this
 * reads as stalled, not "calculating…" — on both the device rows (tracked
 * in [DeviceDownloadsRepository.markProgress]) and the keep rows (tracked
 * in the ViewModel's per-task marks). Thirty seconds: long enough that a
 * slow start or a single slow chunk never trips it.
 */
internal const val DOWNLOAD_STALL_AFTER_MS = 30_000L

/**
 * Lane 3 (7 Dec 2026): how many runner-ups [switchToResumableBackup]
 * may resolve while looking for a resumable copy. Ten: the first
 * resumable 720p runner-up for Toy Story 5 (print 4730) sits at backup
 * index 5, the second (4731) at 6 — both inside the bound — while an
 * unbounded walk of a 39-copy rung would stall a resume for minutes.
 * The walk still stops at the first resumable winner.
 */
internal const val MAX_SWITCH_BACKUP_TRIES = 10

/** One public download as the Downloads screen and the service both see it. */
data class DeviceDownload(
    val id: String,
    val title: String,
    val printLabel: String,
    val state: DeviceDownloadState,
    val bytesDownloaded: Long,
    val bytesTotal: Long,
    val localUri: String?,
    /**
     * The opaque handle this download was enqueued by — the same
     * stream id a detail print or quality rung keeps by. The detail
     * screen matches episode rows against it so a row can say it is
     * already on the device; the id above is a UUID and names nothing
     * outside this store.
     */
    val handle: String = "",
    val mimeType: String,
    val fileName: String,
    /**
     * App-design audit #12: the rolling speed (bytes/second) and the ETA
     * derived from it — 0 / null while calculating, never a guessed number.
     * Live only: a persisted row reloads with no samples, so it reads as
     * calculating until the next progress tick.
     */
    val bytesPerSec: Long = 0L,
    val etaSeconds: Long? = null,
    /**
     * Why this download failed, in viewer words — the stored
     * [DeviceDownloadEntity.error] (the completion gate's specific reason,
     * or the exception that stopped the transfer). Null when the download
     * never failed, or when there is nothing specific to say.
     *
     * Phase 4 (Downloads #5): the stored string is a diagnostic only — it
     * can hold raw backend words ("HTTP 404", byte counts, content types)
     * and must never be painted. What the row paints comes from
     * [errorKind] through [deviceFailureReasonFor] instead; see [toUi].
     */
    val failureReason: String? = null,
    /**
     * The stable failure kind behind [failureReason] — `link_expired`,
     * `host_refused`, `rate_limited`, `transfer_failed`, `incomplete_file`,
     * `save_failed`, or null when the failure was never classified. Old
     * persisted rows carry null and fall back to the generic status line.
     */
    val errorKind: String? = null,
    /**
     * D12: how many times this download has been (re)started — the row
     * names its attempt when it fails. 0 when the count was never recorded
     * (an old persisted row); the row normalizes it to at least 1.
     */
    val attempts: Int = 0,
    /**
     * D11: true while this download is DOWNLOADING and its byte count has
     * not moved for longer than [DOWNLOAD_STALL_AFTER_MS] — the row says
     * "Stalled", not "calculating…". Computed in [toUi] from the
     * last-movement marks; false for every other state.
     */
    val stalled: Boolean = false,
    /**
     * D10: the catalog poster's URL for this file — the server's own poster
     * for the title, carried at enqueue time by the caller that knew it
     * (the Detail screen's post, or Smart Downloads' fetched detail).
     * Null when the enqueue site knew no poster (an old persisted row, or
     * a download started before this field existed): the row paints the
     * initials tile, never a fetched or invented poster.
     */
    val posterUrl: String? = null,
    /**
     * Screenshot pass 2 (30 Nov 2026): why this download is PAUSED — see
     * [DeviceDownloadPauseKind]. Null when it is not paused, or when the
     * pause predates the field (an old persisted row): the row keeps the
     * generic line rather than inventing a cause.
     */
    val pauseKind: String? = null,
    /**
     * Defect C (8 Dec 2026): the quality band this download was enqueued
     * for ("720p", "1080p", ...), carried from the persisted row — see
     * [DeviceDownloadEntity.band]. Null for a row enqueued before the
     * field existed: its band is unknown, so a resume refuses any
     * substitution for it.
     */
    val band: String? = null,
    /**
     * Smart downloader (8 Dec 2026): how many bytes of this row came from
     * the cache prefix the viewer already watched, instead of the network.
     * 0 when nothing was reused. The row paints "Reused X MB from what
     * you watched" from this.
     */
    val reusedBytes: Long = 0L,
    /** When this row was enqueued (epoch ms); 0 = old row, unknown. */
    val enqueuedAt: Long = 0L,
    /** Persisted work/episode identity for S:E display and player scope. */
    val scope: DownloadScope = DownloadScope(),
    /**
     * 3864: host this copy comes from (recipe host label), for the
     * Downloads row — per-host play/download verdict needs it visible.
     * Null = unknown, never guessed from a URL.
     */
    val hostName: String? = null,
    /** 3902: [bytesTotal] is an approximate frozen total — paint ≈. */
    val totalApprox: Boolean = false,
    /** 3902: separate audio/subtitle files saved with this download. */
    val sidecarLabels: List<String> = emptyList(),
    /** 3941 flaw 1: sidecar URIs, paired with [sidecarLabels] by
     *  index — staged to the player on local play. */
    val sidecarUris: List<String> = emptyList(),
    /** Phase C exact copy identity; null = old/unknown row. */
    val copyId: Long? = null,
    val recipeId: String? = null,
    val exactTotalBytes: Long? = null,
    /** Rename to proven container failed; file name/MIME may lie. */
    val renameWarning: String? = null,
    val metadata: DownloadMetadataSnapshot? = null,
    /** Packed-file coverage JSON for local play; null = single/unknown. */
    val coverageJson: String? = null,
    /**
     * Monotonic-% floor (31 Dec 2026): the highest percent this
     * download has already shown. An HLS total estimate can grow
     * mid-download (earnvids device proof: 98% -> 75% -> climb
     * again) while bytes only grow — the painted percent must
     * never go backwards. Set by the repository's high-water
     * mark in toUi; 0 = no floor (fresh/restarted row).
     */
    val percentFloor: Int = 0,
) {
    val progress: Float
        get() = if (bytesTotal > 0) {
            // Phase C: never paint 100% before READY proof.
            maxOf(
                bytesDownloaded.toFloat() / bytesTotal.toFloat(),
                percentFloor / 100f,
            ).coerceIn(0f, if (state == DeviceDownloadState.READY) 1f else 0.99f)
        } else {
            0f
        }

    val percent: Int?
        get() = if (bytesTotal > 0) {
            (progress * 100).toInt()
                .coerceIn(0, if (state == DeviceDownloadState.READY) 100 else 99)
        } else null

    val playing: Boolean get() = state == DeviceDownloadState.READY && !localUri.isNullOrBlank()
    /**
     * D19: a queued row is not downloading yet — offering it Pause is a
     * contradiction. Only a row actually moving can be paused.
     */
    val canPause: Boolean
        // 3926: QUEUED includes Starting/minting — pause must work
        // there too (requestPause already honours QUEUED), not only
        // once bytes move. Bandaa sat in Starting with no pause tap.
        get() = state == DeviceDownloadState.DOWNLOADING ||
            state == DeviceDownloadState.QUEUED ||
            // Preparing is a live tap pipeline: Pause must be visible
            // and work there too, not a dead row until enqueue lands.
            (state == DeviceDownloadState.PAUSED &&
                pauseKind == DeviceDownloadPauseKind.PREPARING)
    val canResume: Boolean
        get() = (state == DeviceDownloadState.PAUSED &&
            pauseKind != DeviceDownloadPauseKind.PREPARING) ||
            state == DeviceDownloadState.FAILED ||
            state == DeviceDownloadState.PARTIAL

    /**
     * Robo run 9: the same shape as the keeps — a print label identical to
     * the title would paint twice on one card, and two files sharing one
     * quality label would speak identically. The row paints the label only
     * when it says something the title does not already say.
     *
     * The title compared against is the one the row PAINTS (the caller
     * passes the display title): frame-audit D3 (29 Nov 2026) replaces a
     * title that is only the print label with "Untitled download", so
     * against the stored title the label would hide and the rank would
     * appear nowhere — against the painted title it is new information
     * and paints once.
     *
     * Audit 3-16 (Dec 2026): the unknown-quality fallback ("Standard
     * quality", displayLabel's answer when a print names no quality at
     * all) also hides — it is the absence of a quality dressed as one,
     * and old rows wear it as a vague "Standard" pill. The stored label
     * stays in the DB; only the paint drops it. A real label ("1080p ·
     * High bitrate", "Rank #1") still paints.
     */
    internal fun shownPrintLabel(displayTitle: String = title): String? =
        normalizeSavedQualityLabel(printLabel).takeIf {
            it.isNotBlank() && it != displayTitle &&
                it != normalizeSavedQualityLabel(displayTitle) && !isUnknownQualityLabel(it)
        }

    /**
     * The row's spoken print label. The title rides along so two files that
     * share a quality label never speak identically — the painted text stays
     * the short label, the spoken line names the title too (the run-6
     * printSpokenLabel pattern). Same display-title rule as
     * [shownPrintLabel]: the spoken title is the painted one, and a label
     * the row does not paint is not spoken either.
     */
    internal fun printLabelDescription(displayTitle: String = title): String =
        shownPrintLabel(displayTitle)?.let { "$displayTitle — $it" } ?: displayTitle
}

/**
 * Audit 3-16 (Dec 2026): the displayLabel() fallback — a print that names
 * no quality at all is labelled "Standard quality", and old download rows
 * stored that fallback as their print label. It is not a quality claim,
 * so the row paints (and speaks) nothing for it. Shared by the device
 * rows and the keep rows, which carry the same stored fallback.
 */
internal const val UNKNOWN_QUALITY_LABEL: String = "Standard quality"

internal fun isUnknownQualityLabel(label: String): Boolean =
    label.trim().equals(UNKNOWN_QUALITY_LABEL, ignoreCase = true)

/**
 * Simple words (23 Dec 2026): rows saved before the wording change still
 * carry "High bitrate" / "Standard bitrate" / a composite "Standard
 * quality" / the 480p band's "Data saver" in the stored label, and they
 * painted those words until the row happened to refresh. Paint and read
 * paths run the stored label through here so an old row reads in today's
 * words at once — "High quality" / "Normal quality" / "Save data" — with
 * no refresh and no stored-row rewrite (the stored label still feeds
 * copy matching as saved). The Data Saver switch itself keeps its name:
 * only a saved quality label passes through here, never that setting.
 *
 * A bare "Standard quality" is the unknown-quality fallback above, not a
 * quality claim, so it stays as-is here and [isUnknownQualityLabel]
 * keeps hiding it; only a composite label ("720p · Standard quality")
 * becomes "720p · Normal quality". A real title that merely contains
 * these words is never passed through here — callers pass quality
 * labels only.
 */
internal fun normalizeSavedQualityLabel(label: String): String {
    if (isUnknownQualityLabel(label)) return label
    return label
        .replace(Regex("(?i)\\bHigh bitrate\\b"), "High quality")
        .replace(Regex("(?i)\\bStandard bitrate\\b"), "Normal quality")
        .replace(Regex("(?i)\\bStandard quality\\b"), "Normal quality")
        .replace(Regex("(?i)\\bData saver\\b"), "Save data")
}

/** What one enqueue attempt did, so the caller can say something true to the viewer. */
sealed interface DeviceDownloadResult {
    /**
     * [alreadyExisting] is true when the tap found this download already
     * in the ledger (queued, moving, paused/resumed, or READY) instead of
     * creating a second row — callers must not announce a fresh start, and
     * a READY row must read as already downloaded, never "Downloading…".
     */
    data class Enqueued(
        val download: DeviceDownload,
        val alreadyExisting: Boolean = false,
    ) : DeviceDownloadResult
    data object NeedsPermission : DeviceDownloadResult
    data class Refused(val message: String) : DeviceDownloadResult
}

/**
 * DL-7 (7 Dec 2026): what one Resume/Retry tap did, so the caller can say
 * something true to the viewer. A tap that starts nothing must not stay
 * silent — the old Unit return left an exhausted retry and a failed
 * re-resolve with no visible answer at all, and the row sat unchanged.
 * (Offline is answered before the call, by the caller's own connectivity
 * check — the probe has no active network under Robolectric, so the repo
 * must never gate on it.)
 */
sealed interface DeviceResumeOutcome {
    /** The row re-queued and the service started (or will start) it. */
    data object Started : DeviceResumeOutcome
    /** The row is gone, or in a state Resume cannot move — nothing started. */
    data object NotResumable : DeviceResumeOutcome
    /** Free download limit full: reviving a FAILED row must fit again. */
    data object PremiumLimit : DeviceResumeOutcome
    /** The row already used all six tries — there is no seventh. */
    data object Exhausted : DeviceResumeOutcome
    /** The fresh resolve failed — the row stays exactly as it was. */
    data object ResolveFailed : DeviceResumeOutcome
    /** Free revive could not claim a server slot offline — nothing started. */
    data object Offline : DeviceResumeOutcome
}

/**
 * DL-1 (7 Dec 2026): the device-file fit check — the mirror of Detail's
 * freeSpaceVerdictFor for the repository, so every enqueue site gets the
 * check, not only the Detail screen that already checks the prepare size
 * (Smart Downloads never asked). The rule is the same: the file plus a
 * 500 MB floor must fit in the external volume's free space; when the
 * server named no size, only the floor is checked. A storage read that
 * fails assumes room — the download's own failure is the honest answer
 * then, not a false "not enough space". Pure, so a unit test pins it.
 */
internal sealed interface DeviceFileSpaceVerdict {
    data object Ok : DeviceFileSpaceVerdict
    data class NotEnough(val neededBytes: Long, val freeBytes: Long) : DeviceFileSpaceVerdict
}

/** The floor Detail's check uses (DOWNLOAD_SPACE_FLOOR_BYTES) — one rule, two doors. */
internal const val DEVICE_DOWNLOAD_SPACE_FLOOR_BYTES: Long = 500L * 1024L * 1024L

/** Real progress in one drive: this many new bytes resets the failure cap. */
internal const val ATTEMPT_PROGRESS_RESET_BYTES: Long = 16L * 1024L * 1024L

/**
 * The `&quality=` word for a download URL: the picked BAND, never
 * the display label. "720p HD" / "1080p Full HD" / "4K Ultra HD"
 * are paint words; a band-vocabulary parser misses them and the
 * download can fail at 0 bytes after a prepare 200. Band first,
 * label category only when no band was named, else no quality.
 */
internal fun downloadQualityParam(band: String?, printLabel: String?): String? {
    val wire = QualityCategory.wireQualityOrNull(band)
    // Exact tier stays exact (540p is not the 480p tier); word
    // bands (HD/FHD/4K) name their category height instead.
    if (wire != null) {
        return if (Regex("""\d{3,4}p""").matches(wire.trim().lowercase())) {
            wire.trim().lowercase()
        } else {
            QualityCategory.labelOf(wire) ?: wire
        }
    }
    return QualityCategory.labelOf(printLabel)
}

/**
 * 3956 attempt-6 fix: the cap bounds CONSECUTIVE failures without
 * progress, not total drives. A drive that downloaded real bytes
 * (>= [ATTEMPT_PROGRESS_RESET_BYTES] past where the attempt started)
 * before a network failure proves the copy works — its failure is
 * the first consecutive one, never the sixth that bricks the row
 * until remove-and-retry. Pure.
 */
internal fun attemptsAfterFailure(
    attempts: Int,
    bytesAtLastAttempt: Long,
    downloaded: Long,
): Int = if (downloaded - bytesAtLastAttempt >= ATTEMPT_PROGRESS_RESET_BYTES) {
    1
} else {
    attempts.coerceAtLeast(1)
}

/**
 * 3956: only resuming a FAILED/PARTIAL row burns an attempt. A user
 * pause/resume is not a failure — pause/resume taps used to walk a
 * healthy download to "Attempt 6 of 6" and then refuse it. Pure.
 */
// Pause/resume generation guard, pure half: a drive captures the
// generation when it starts; pause, resume and remove transitions
// bump it, so a dying drive's late marks are refused. Null is the
// legacy unguarded caller.
internal fun generationAllowsWrite(current: Long, captured: Long?): Boolean =
    captured == null || captured == current

/**
 * The one stale write a pause still needs: the pause handler bumps
 * the generation first, then stamps PAUSED with the ledger's
 * throttled byte count (up to a notify interval behind the file),
 * and only the cancelled drive knows the exact count it wrote.
 * Refusing its stamp left the ledger shorter than the file, so the
 * resume exact-length gate restarted a single-connection download
 * from zero. While the row still reads PAUSED (never a preparing
 * row, whose pipeline owns it) the pre-pause drive's stamp lands;
 * once a resume re-queues the row, the same stale stamp is refused
 * and cannot touch the new drive. Pure.
 */
internal fun pauseStampAllowsWrite(
    current: Long,
    captured: Long?,
    state: DeviceDownloadState?,
    pauseKind: String?,
): Boolean =
    generationAllowsWrite(current, captured) ||
        (captured != null && captured < current &&
            state == DeviceDownloadState.PAUSED &&
            pauseKind != DeviceDownloadPauseKind.PREPARING)

internal fun attemptsForResume(state: DeviceDownloadState, attempts: Int): Int =
    if (state == DeviceDownloadState.FAILED || state == DeviceDownloadState.PARTIAL) {
        RetryPolicy.nextAttempt(attempts)
    } else {
        attempts.coerceAtLeast(1)
    }

internal fun deviceFileFreeSpaceVerdict(
    freeBytes: Long,
    sizeBytes: Long?,
    sizeExact: Boolean = true,
    alreadyDownloadedBytes: Long = 0L,
): DeviceFileSpaceVerdict {
    val size = sizeBytes?.takeIf { it > 0 }
    // 3956 false-refusal fix: an APPROXIMATE size (prepare/ladder
    // estimate) can name a different print — Eetha's estimate said
    // 8.1 GB for a 1.9 GB file and the check refused a download that
    // fit. An unproven size never hard-refuses beyond the floor: the
    // transfer starts, and a real ENOSPC fails honestly with bytes
    // kept for resume. A proven exact size still refuses up front.
    if (!sizeExact) {
        return if (freeBytes >= DEVICE_DOWNLOAD_SPACE_FLOOR_BYTES) {
            DeviceFileSpaceVerdict.Ok
        } else {
            DeviceFileSpaceVerdict.NotEnough(DEVICE_DOWNLOAD_SPACE_FLOOR_BYTES, freeBytes)
        }
    }
    // APK4643: bytes already on disk are not needed again. The
    // probe verdict used the FULL total + 500MB floor even at
    // 99% (486MB free on Limrun), refusing a finish that needed
    // only the small remainder. Remaining + floor is the rule;
    // a nearly-done download may finish inside the floor when
    // the remainder itself fits with a small margin — wasting
    // gigabytes already saved helps nobody.
    val remaining = ((size ?: 0L) - alreadyDownloadedBytes.coerceAtLeast(0L))
        .coerceAtLeast(0L)
    val required = remaining + DEVICE_DOWNLOAD_SPACE_FLOOR_BYTES
    if (freeBytes >= required) return DeviceFileSpaceVerdict.Ok
    // APK4673: a remainder that itself fits may finish — the old
    // +64MB margin refused a 10MB remainder with 50MB free and the
    // row sat at 99% forever. Real ENOSPC still fails honestly.
    if (alreadyDownloadedBytes > 0L && remaining > 0L &&
        freeBytes >= remaining
    ) {
        return DeviceFileSpaceVerdict.Ok
    }
    if (alreadyDownloadedBytes > 0L && remaining == 0L) {
        return DeviceFileSpaceVerdict.Ok
    }
    return DeviceFileSpaceVerdict.NotEnough(
        if (size != null) remaining else DEVICE_DOWNLOAD_SPACE_FLOOR_BYTES,
        freeBytes,
    )
}


/**
 * APK4643 lane C: bytes are all here, completion proof (sync,
 * container/extractor probe, atomic rename) is running. The row
 * says Finishing instead of sitting at a capped 99% that reads
 * stuck. Pure.
 */
internal fun isFinishingDownload(
    state: DeviceDownloadState,
    bytesDownloaded: Long,
    bytesTotal: Long,
): Boolean = state == DeviceDownloadState.DOWNLOADING &&
    bytesTotal > 0L && bytesDownloaded >= bytesTotal

/**
 * The persisted half of one public download. For a catalog row [url] is always
 * our own redirector — the server's resolve answer is used only to verify the
 * handle and name the container, never to learn an upstream location. The one
 * documented exception is a direct row ([isDirectDownloadRow]): the address the
 * viewer pasted themselves for their own file, kept only in this private
 * ledger so the download can resume — never logged, shown, notified, beaconed
 * or synced. The service owns the bytes; this class owns the durable state and
 * the observable list both screens read.
 */
data class DeviceDownloadEntity(
    val id: String = "",
    val handle: String = "",
    val url: String = "",
    val title: String = "",
    val printLabel: String = "",
    val mimeType: String = "video/mp4",
    val fileName: String = "",
    val bytesDownloaded: Long = 0L,
    val bytesTotal: Long = 0L,
    val state: DeviceDownloadState = DeviceDownloadState.QUEUED,
    val localUri: String? = null,
    val enqueuedAt: Long = 0L,
    val error: String? = null,
    /**
     * Phase 4 (Downloads #5): the stable failure kind behind [error] —
     * see [DeviceDownload.errorKind]. Gson tolerates the missing field on
     * old persisted rows (null). The stored [error] string stays as the
     * diagnostic; it stops being displayed.
     */
    val errorKind: String? = null,
    /**
     * D12: how many times this download has been (re)started — 1 on the
     * first enqueue, +1 on every resume. Old persisted rows carry no
     * field and read 0 (never recorded), never 1. The row names its
     * attempt when it fails, so a retry is a counted try.
     */
    val attempts: Int = 0,
    /**
     * D10: the catalog poster's URL, carried at enqueue time by the
     * caller that knew it — the Detail screen's post, or Smart
     * Downloads' fetched detail. Gson tolerates the missing field on
     * old persisted rows (null): those rows keep the initials tile.
     * Never fetched here and never invented: null means "no poster
     * known", and the row paints the tile.
     */
    val posterUrl: String? = null,
    /**
     * Screenshot pass 2 (30 Nov 2026): why this row is PAUSED — see
     * [DeviceDownloadPauseKind]. Gson tolerates the missing field on old
     * persisted rows (null): those rows keep the generic pause line.
     */
    val pauseKind: String? = null,
    /**
     * Smart downloader (8 Dec 2026): how many bytes of this row came from
     * the cache prefix the viewer already watched, instead of the network.
     * 0 for every old row and every download that started from zero. Gson
     * tolerates the missing field on old persisted rows (0). Cleared by
     * [resetResume]: a restart from zero discards the reused bytes.
     */
    val reusedBytes: Long = 0L,
    /**
     * The rung's other copies for this quality (3 Dec 2026, Doraemon):
     * the same-band runner-ups the quality sheet promises ("N more
     * copies if this one fails"). A retry after a transport stall fails
     * over to the next handle here instead of re-trying the same stalled
     * copy six times. Gson tolerates the missing field on old persisted
     * rows (empty): those rows have nowhere to fail over to and keep the
     * old re-resolve-the-same-handle behaviour.
     */
    val backupHandles: List<String> = emptyList(),
    /**
     * Defect C (8 Dec 2026): the quality band this row was enqueued for
     * ("720p", "1080p", ...). The enqueue-time check
     * [StreamResponse.substitutionAcceptableFor] needs it, and the row
     * is the only place that survives a restart — before this field the
     * band was a parameter of [DeviceDownloadsRepository.enqueue] that
     * died at the call site, so a resume after a restart could not tell
     * a same-quality substitution from a quality change and refused
     * both. Gson tolerates the missing field on old persisted rows
     * (null): those rows keep the strict rule — any substitution is
     * refused — because the band they were enqueued for is unknown.
     */
    val band: String? = null,
    /**
     * HLS-to-file (9 Dec 2026): true when this row is a segmented playlist being saved
     * as a real file by [HlsFileDownloader], not a single file. The service drives it
     * down a different transfer path, and a resume re-resolves the playlist instead of
     * Range-continuing a file. Gson tolerates the missing field on old persisted rows
     * (false): every row enqueued before this field existed is a single file.
     */
    val hlsFile: Boolean = false,
    /**
     * HLS-to-file (9 Dec 2026): the per-stream headers for this download's playlist,
     * segment and key fetches — fed from `PlaybackInfo.httpHeaders` at enqueue time
     * (the fix #1 seam: the same source #1 wires into playback). Empty when the tap
     * never played the rung, or until #1 lands — then the fetches send User-Agent
     * only, exactly like the single-connection path today. Gson tolerates the missing
     * field on old persisted rows (empty). Never logged, never shown.
     */
    val httpHeaders: Map<String, String> = emptyMap(),
    // Persisted download identity (15 Dec 2026). Gson tolerates missing
    // fields on old rows: unknown scope stays unknown, never guessed.
    val season: Int = 0,
    val episode: Int = 0,
    val postId: Int = 0,
    val workId: Long = 0L,
    val workRef: String? = null,
    val workType: String? = null,
    val localOnly: Boolean = false,
    /** Recipe-first HLS file: persisted plan JSON, never a minted URL. */
    val recipePlanJson: String? = null,
    /** 3864: recipe host label for the row; null on old rows. */
    val hostName: String? = null,
    /**
     * 3902: [bytesTotal] is proven exact (transport/descriptor size or
     * byte-range manifest total), so progress ticks must never move
     * it. False = the frozen approximate total, painted with ≈; it
     * also never moves on a tick (see [frozenDownloadTotal]). Gson
     * tolerates the missing field on old rows (false).
     */
    val totalFrozen: Boolean = false,
    /** 3902: [bytesTotal] is approximate — the row paints ≈ before it. */
    val totalApprox: Boolean = false,
    /** 3902: separate audio/subtitle sidecar files (names + URIs). */
    val sidecarFileNames: List<String> = emptyList(),
    val sidecarUris: List<String> = emptyList(),
    /**
     * 3956: bytes on disk when the current attempt started. A drive
     * that moved real bytes before failing is not one of six
     * consecutive failures — see [attemptsAfterFailure]. Gson
     * tolerates the missing field on old rows (0).
     */
    val bytesAtLastAttempt: Long = 0L,
    /** Phase C: winning exact copy/recipe at first mint. Gson old rows null. */
    val copyId: Long? = null,
    val recipeId: String? = null,
    /** Proven exact total only; estimates never land here. */
    val exactTotalBytes: Long? = null,
    val renameWarning: String? = null,
    /** Wave-2 exclusion: recipes/copies that already failed this
     * download with no real progress. Resume mints the NEXT copy
     * instead of pinning the failed one to attempt 6. Gson old
     * rows decode null; every read goes through orEmpty(). */
    val failedRecipeIds: List<String> = emptyList(),
    val failedCopyIds: List<Long> = emptyList(),
    /** Display metadata JSON; corrupt/old decodes null, row survives. */
    val metadataJson: String? = null,
    // Validator identity of the representation the saved bytes
    // came from, persisted with the row so a resume after process
    // death can send If-Range and refuse a changed file instead
    // of splicing it. Gson tolerates the missing fields on old
    // rows (null): those rows keep the copy and total guards.
    // Cleared whenever the bytes restart or the copy changes.
    val httpEtag: String? = null,
    val httpLastModified: String? = null,
    // Viewer-selected track languages at download tap, persisted
    // so HLS sidecar choice survives process death and resume.
    // Null on old rows: manifest DEFAULT choice, as before.
    val selectedAudioLanguage: String? = null,
    val selectedSubtitleLanguage: String? = null,
    /** Packed coverage JSON; Gson old rows decode null. */
    val coverageJson: String? = null,
    // Server download counting: the claim this row was enqueued
    // under (claim_id + idempotency + scope JSON), stamped from
    // PremiumDownloadGate's ledger. Gson old rows decode null.
    val serverClaimId: String? = null,
    val serverClaimIdempotencyKey: String? = null,
    val serverClaimScopeJson: String? = null,
) {
    fun httpValidator(): HttpValidator? =
        httpValidatorFromHeaders(httpEtag, httpLastModified)

    fun downloadScope(): DownloadScope = DownloadScope(
        season = season,
        episode = episode,
        postId = postId,
        workId = workId,
        workRef = workRef,
        workType = workType,
        localOnly = localOnly,
    ).normalized()
}

/**
 * One Pause-all pass over the ledger, computed in a single sweep so the
 * caller persists it with ONE durable commit. [updated] is the whole
 * ledger after the pass; [servicePauseIds] are the queued/moving rows
 * whose service job must also be told to stop; [preparingIds] are the
 * still-preparing rows stamped USER so their tap pipeline refuses
 * adoption (no service job exists for them yet). Rows not named, and
 * named rows in any other state, pass through untouched — exactly the
 * per-row [DeviceDownloadsRepository.requestPause] rules, batched.
 * [changed] is false when nothing moved, so a double tap writes nothing.
 */
internal data class PauseAllBatch(
    val updated: List<DeviceDownloadEntity>,
    val servicePauseIds: List<String>,
    val preparingIds: List<String>,
    val changed: Boolean,
)

internal fun pauseAllBatch(
    rows: List<DeviceDownloadEntity>,
    ids: Collection<String>,
): PauseAllBatch {
    val wanted = ids.toSet()
    val servicePauseIds = mutableListOf<String>()
    val preparingIds = mutableListOf<String>()
    val updated = rows.map { row ->
        when {
            row.id !in wanted -> row
            row.state == DeviceDownloadState.PAUSED &&
                row.pauseKind == DeviceDownloadPauseKind.PREPARING -> {
                preparingIds += row.id
                row.copy(
                    state = DeviceDownloadState.PAUSED,
                    pauseKind = DeviceDownloadPauseKind.USER,
                )
            }
            row.state == DeviceDownloadState.QUEUED ||
                row.state == DeviceDownloadState.DOWNLOADING -> {
                servicePauseIds += row.id
                row.copy(
                    state = DeviceDownloadState.PAUSED,
                    pauseKind = DeviceDownloadPauseKind.USER,
                )
            }
            else -> row
        }
    }
    return PauseAllBatch(
        updated = updated,
        servicePauseIds = servicePauseIds,
        preparingIds = preparingIds,
        changed = servicePauseIds.isNotEmpty() || preparingIds.isNotEmpty(),
    )
}

/**
 * Public, user-visible downloads written to `Movies/RaddStream/` by [DownloadService].
 * Kept separate from the in-app cache engine: these bytes survive the app and play in
 * any video player.
 *
 * The repository is also the service's durable memory. Progress is held in memory and
 * flushed at a human pace (about once a second) so a long download does not rewrite
 * SharedPreferences for every network chunk, while a pause, failure or completion is
 * always persisted before the UI hears about it.
 */
@Singleton
class DeviceDownloadsRepository @Inject constructor(
    @ApplicationContext val context: Context,
    private val apiProvider: ApiProvider,
    private val syncAccountRepository: SyncAccountRepository,
    private val premiumGate: PremiumDownloadGate,
) {
    private val gson: Gson = buildRaddGson()

    // Deferred startup (Scope B): even opening SharedPreferences is
    // deferred until first use. Construction happens during Hilt
    // injection on the main thread before the first frame; the first
    // use is normally the background startup pass
    // ([autoResumeInterruptedOn]), so the ledger file is neither
    // opened nor parsed on the cold-start path. A synchronous caller
    // that arrives first still gets the exact same store, just on
    // its own thread — identity and contents are unchanged.
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _downloads = MutableStateFlow<List<DeviceDownload>>(emptyList())
    val downloads: StateFlow<List<DeviceDownload>> = _downloads.asStateFlow()

    /**
     * Counted row identities for the free-download gate, refreshed
     * on every emit (the one ledger-change door). Volatile snapshot:
     * the gate reads it under its own lock, so no ledger lock is
     * ever taken inside the gate lock.
     */
    @Volatile
    private var countedKeysCache: Set<String> = emptySet()

    init {
        premiumGate.registerDeviceKeysProvider {
            // Before the startup pass emits, the cache is empty
            // while the ledger on disk is full: load it here so
            // a first-session download cannot undercount.
            if (memory == null) {
                countedKeysCache = load()
                    .filter { it.state != DeviceDownloadState.FAILED }
                    .map { PremiumDownloadGate.identityKey(it.handle) }
                    .toSet()
            }
            countedKeysCache
        }
        premiumGate.registerDeviceOrderedProvider {
            load()
                .filter {
                    it.state != DeviceDownloadState.FAILED && !it.localOnly
                }
                .map {
                    PremiumDownloadGate.identityKey(it.handle) to
                        it.enqueuedAt
                }
        }
    }

    /** Offline play lock for a landed row (expiry re-judge). */
    fun localPlayLocked(id: String): Boolean {
        val rows = load().filter {
            it.state != DeviceDownloadState.FAILED && !it.localOnly
        }.sortedBy { it.enqueuedAt }
        val row = rows.firstOrNull { it.id == id } ?: return false
        return premiumGate.localPlayLockedByKey(
            key = PremiumDownloadGate.identityKey(row.handle),
            fallbackRank = rows.indexOf(row),
            band = row.band ?: row.printLabel,
            titleId = row.postId,
            season = row.season.takeIf { it > 0 },
            episode = row.episode.takeIf { it > 0 },
        )
    }

    /** Same offline lock, addressed by the local file a play door resolved. */
    fun localPlayLockedByUri(localUri: String?): Boolean {
        val uri = localUri?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val row = load().firstOrNull { it.localUri == uri } ?: return false
        return localPlayLocked(row.id)
    }

    /** Repository premium lock (quality/episode/pack) for a door. */
    private fun premiumLocked(band: String?, scope: DownloadScope?): Boolean {
        val s = scope?.normalized()
        return premiumGate.downloadLocked(
            band = band,
            titleId = s?.identityPostId ?: 0,
            season = s?.season?.takeIf { it > 0 },
            episode = s?.episode?.takeIf { it > 0 },
        )
    }

    // Progress-tick cost guards (30 Dec 2026, see
    // DownloadProgressPerf): ONE shared ledger-flush throttle for
    // every download (a flush is a whole-ledger snapshot, so it
    // already carries all rows), and a per-row decode cache so a
    // tick never re-parses every row's plan/metadata JSON.
    private val progressFlushThrottle = ProgressFlushThrottle(PROGRESS_FLUSH_MS)
    private val rowDecodeCache = DownloadRowDecodeCache()

    // 1-23 ROOT CAUSE (Dec 2026), kept as a warning: these three maps
    // MUST stay above any code that can emit the ledger through
    // toUi(), which reads liveRates/lastBytesChange. Kotlin runs
    // property initializers in textual order; when the ledger load
    // lived in an init block below these maps' old position, a
    // NON-EMPTY ledger NPEd in toUi() during Hilt injection, before
    // any frame — the cold-start crash after a download-only cycle.
    // The load is now deferred (see [autoResumeInterruptedOn]), so
    // no emit can happen during construction at all; keeping the
    // maps here preserves that guarantee if a load ever moves back.

    // Perf lane D: markProgress runs on each parallel download's
    // own thread (default 2 titles) and toUi()/liveRate() read
    // these maps from emit/notification threads, so plain HashMaps
    // raced structurally (lost entries, resize corruption, a hang
    // on a bucket chain). ConcurrentHashMap for the maps; each
    // sample deque is additionally guarded by its own monitor in
    // markProgress.
    /** Rolling progress samples per download (bytes, monotonic ms), last five only. */
    private val speedSamples =
        java.util.concurrent.ConcurrentHashMap<String, ArrayDeque<Pair<Long, Long>>>()

    /** Live (speed, ETA) per download, derived from [speedSamples]. */
    private val liveRates =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long?>>()

    /** D11: last (bytes, wall-clock ms) at which each download's byte count actually moved. */
    private val lastBytesChange =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()

    // Drive generation per download id, in memory only: the race
    // it guards (a cancelled drive writing after a resume) cannot
    // survive process death, because the old drive dies with the
    // process. Guarded by this repository's monitor.
    private val driveGenerations = HashMap<String, Long>()

    // Monotonic-% high-water marks per download id:
    // (highest percent shown, bytes on disk when it was shown).
    // In-memory like speedSamples — it guards one live download's
    // painted percent against a growing HLS total estimate.
    private val percentFloors = HashMap<String, Pair<Int, Long>>()

    @Synchronized
    internal fun driveGeneration(id: String): Long = driveGenerations[id] ?: 0L

    // Called on every real resume transition (paused, failed or
    // partial back to queued) and on remove, so writes captured
    // by the previous drive are refused from that moment.
    @Synchronized
    internal fun bumpDriveGeneration(id: String): Long {
        val next = (driveGenerations[id] ?: 0L) + 1L
        driveGenerations[id] = next
        return next
    }

    @Synchronized
    internal fun isCurrentGeneration(id: String, captured: Long?): Boolean =
        generationAllowsWrite(driveGenerations[id] ?: 0L, captured)

    /**
     * 3714: preparing rows whose tap pipeline is alive in THIS
     * process. [recoverInterruptedEntries] must not fail those when
     * the service restarts mid-preparation; a preparing row NOT in
     * this set is one a dead process left behind.
     */
    private val preparingInFlight = mutableSetOf<String>()

    /** Set by load() when poisoned/legacy rows were cleaned; the startup pass must persist then. */
    private var lastLoadCleanedRows = false

    /**
     * Deferred startup (Scope B): ids that were DOWNLOADING or
     * PREPARING in the ledger as first read from disk in this
     * process — the only rows startup recovery may touch. Captured
     * by the first [load], whenever and on whichever thread it
     * happens, so a row created, adopted or started in THIS process
     * before the background startup pass runs is never mistaken for
     * a dead process's row: its id is not in this set, or its state
     * no longer matches the recovery rule. Null until first load;
     * cleared to empty by the startup pass once recovery is done.
     * Guarded by this repository's monitor (every writer is
     * @Synchronized).
     */
    private var startupRecoveryPendingIds: Set<String>? = null

    /** True once the startup pass has emitted the loaded ledger. */
    private var startupLedgerEmitted = false

    // Deferred startup (Scope B): construction deliberately does NO
    // ledger I/O. It used to load, recover and emit here, during
    // Hilt injection on the main thread before the first frame —
    // a SharedPreferences read plus a Gson parse of the whole
    // ledger on the cold-start path. The Application's deferred
    // startup now runs [autoResumeInterruptedOn] on a background
    // dispatcher after the first frame (BootReceiver and the
    // download service's restart path call [autoResumeInterrupted]
    // from their own background scopes), and that single pass does
    // load + stale-preparing expiry + interrupted recovery with
    // one persist and one emit. Until it lands, [downloads] reads
    // empty; any synchronous operation that arrives first loads
    // through [load] on its own thread and sees the exact same
    // rows, so no enqueue/resume/remove can act on a stale or
    // partial ledger — only the passive list waits for the pass.

    /**
     * Background startup pass: [autoResumeInterrupted] on
     * [dispatcher] (IO by default), so the ledger load, expiry,
     * recovery and persist never run on the caller's thread.
     * The dispatcher is a parameter so tests can drive the pass
     * synchronously (e.g. Unconfined) instead of racing real IO.
     */
    suspend fun autoResumeInterruptedOn(
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): AutoResumeOutcome =
        withContext(dispatcher) { autoResumeInterrupted() }

    /**
     * Resumes any downloads that are queued or were interrupted mid-flight.
     * Transitions interrupted tasks back to QUEUED and triggers DownloadService.
     *
     * One batched pass (Scope B): a single [load], stale-preparing
     * expiry and interrupted recovery applied to that one snapshot,
     * then at most one persist and one emit — previously expiry
     * re-loaded and durably persisted once per stale row, recovery
     * loaded and persisted again, and construction had already
     * loaded and persisted before either. Expiry still wins over
     * recovery for a stale preparing row (its message is the
     * expiry one), exactly as when expiry ran first.
     *
     * Callers must already be off the main thread (the Application
     * deferred step goes through [autoResumeInterruptedOn];
     * BootDownloadResumeWorker and DownloadService call this from
     * IO scopes).
     * A corrupt ledger must never crash the caller: a failure
     * starts from an empty ledger (the poisoned JSON is overwritten
     * by the next persist) and leaves a breadcrumb, as the old
     * init-block guard did.
     *
     * Returns what actually happened ([AutoResumeOutcome]): the
     * service start is REFUSED from the background on Android 12+
     * (and always for a dataSync service from BOOT_COMPLETED on
     * Android 15), and that refusal used to be swallowed here, so
     * a boot resume looked done while nothing ever downloaded.
     * The recovered QUEUED rows are persisted before the start is
     * attempted, so a refused start loses nothing — the caller
     * posts the tap-to-resume notification and the next app
     * foreground retries this same pass.
     */
    @Synchronized
    fun autoResumeInterrupted(
        recoverOrphanedDownloading: Boolean = false,
    ): AutoResumeOutcome {
        var loadedCount: Int? = null
        var outcome = AutoResumeOutcome()
        runCatching {
            // Legacy merged HLS files wrap into local packages
            // before the ledger emits, so Detail/Downloads local
            // play already names the package playlist.
            runCatching { migrateLegacyMergedHlsDownloads() }
            val loaded = load()
            val inFlight = synchronized(preparingInFlight) { preparingInFlight.toSet() }
            val (expired, expiredIds) =
                expireStalePreparingEntries(loaded, System.currentTimeMillis())
            if (expiredIds.isNotEmpty()) {
                synchronized(preparingInFlight) {
                    preparingInFlight.removeAll(expiredIds)
                }
            }
            // Team5 offline (31 Dec 2026): a system restart of
            // DownloadService in a LIVE process (START_REDELIVER,
            // null intent) also lands here, but the startup set
            // was already consumed, so a row the dead service
            // left DOWNLOADING was never re-queued — it painted
            // "Downloading" forever until the whole process died.
            // Only that caller may pass recoverOrphanedDownloading:
            // it is a fresh service instance, so no live drive can
            // own a DOWNLOADING row. Generation is bumped first
            // so the dead drive's late marks are refused.
            // PREPARING rows stay startup-only (their pipeline is
            // repository-scoped, not service-scoped).
            val (entries, recovered) = if (recoverOrphanedDownloading) {
                expired.filter {
                    it.state == DeviceDownloadState.DOWNLOADING
                }.forEach { bumpDriveGeneration(it.id) }
                recoverOrphanedDownloadingEntries(expired)
            } else {
                recoverInterruptedEntries(
                    expired,
                    inFlight,
                    onlyIds = startupRecoveryPendingIds.orEmpty(),
                )
            }
            startupRecoveryPendingIds = emptySet()
            // A clean ledger needs no re-serialize + prefs write;
            // only expired/recovered/cleaned rows are written back,
            // in the same single persist. Expiry keeps the durable
            // commit its per-row update() used to make; recovery
            // alone keeps the plain apply it always used.
            if (expiredIds.isNotEmpty() || recovered || lastLoadCleanedRows) {
                persist(entries, durable = expiredIds.isNotEmpty())
            } else {
                memory = entries
            }
            lastLoadCleanedRows = false
            // Always emit: this pass is normally the first load, so
            // an unchanged ledger still has to reach [downloads].
            emit(entries)
            if (!startupLedgerEmitted) {
                startupLedgerEmitted = true
                loadedCount = entries.size
            }
            val next = entries.firstOrNull { it.state == DeviceDownloadState.QUEUED }
            if (next != null) {
                // The start's own verdict, not assumed: false is the
                // Android 12+/15 background refusal, and the caller
                // (boot worker / fallback) must surface it instead
                // of this pass silently dropping the resume.
                val started = runCatching { DownloadService.start(context, next.id) }
                    .getOrDefault(false)
                outcome = AutoResumeOutcome(
                    nextQueuedId = next.id,
                    nextQueuedTitle = next.title,
                    queuedCount = entries.count {
                        it.state == DeviceDownloadState.QUEUED
                    },
                    serviceStarted = started,
                )
            }
        }.onFailure {
            // Caught + recover, never crash: even the breadcrumb
            // write is guarded, and the ledger starts empty in
            // memory so no later load() re-reads the poison.
            runCatching { CrashRecorder.recordCaught("downloads-init", it) }
            startupRecoveryPendingIds = emptySet()
            memory = emptyList()
            _downloads.value = emptyList()
            outcome = AutoResumeOutcome(ledgerFailed = true)
        }
        loadedCount?.let {
            runCatching { CrashRecorder.breadcrumb("downloads: ledger loaded, $it rows") }
        }
        return outcome
    }

    /** In-app downloads use app-private storage: no storage permission. */
    fun hasWriteAccess(): Boolean = true

    /**
     * DL-1: free bytes on the volume a device file lands on (the public
     * Movies dir lives on external storage; the app-specific dir is the
     * same volume, which is the same read Detail's check makes). A failed
     * read assumes room — Long.MAX_VALUE passes the fit check, so a
     * storage read that fails never refuses a download the disk could
     * have held.
     */
    private fun externalFreeBytes(): Long = runCatching {
        // Same base the service writes to (external files dir, else
        // internal files dir) — reading a different volume than the
        // destination is a false verdict either way.
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        StatFs(dir.path).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    /** Space verdict for a transport-proven total, for the service's probe path. */
    internal fun spaceVerdictForProvenTotal(
        totalBytes: Long,
        alreadyDownloadedBytes: Long = 0L,
    ): DeviceFileSpaceVerdict = deviceFileFreeSpaceVerdict(
        externalFreeBytes(), totalBytes, sizeExact = true,
        alreadyDownloadedBytes = alreadyDownloadedBytes,
    )

    /**
     * One tap, one row: an enqueue that names a download already in the
     * ledger returns/resumes THAT row in every state — including FAILED,
     * which used to fall through and create a duplicate row beside the
     * failed one. A resume that cannot start is a plain refusal, never an
     * "Enqueued" lie over a row that is still failed. A poster the first
     * enqueue did not know backfills the row, so its Downloads thumbnail
     * stops being the placeholder tile.
     */
    private suspend fun existingDownloadResult(
        existing: DeviceDownloadEntity,
        posterUrl: String?,
        scope: DownloadScope? = null,
    ): DeviceDownloadResult {
        val mergedScope = existing.downloadScope().backfilledWith(scope)
        if ((existing.posterUrl.isNullOrBlank() && !posterUrl.isNullOrBlank()) ||
            mergedScope != existing.downloadScope()
        ) {
            update(existing.id) {
                it.copy(
                    posterUrl = it.posterUrl?.takeIf { url -> url.isNotBlank() } ?: posterUrl,
                    season = mergedScope.season,
                    episode = mergedScope.episode,
                    postId = mergedScope.postId,
                    workId = mergedScope.workId,
                    workRef = mergedScope.workRef,
                    workType = mergedScope.workType,
                    localOnly = mergedScope.localOnly,
                )
            }
        }
        // 3714: a preparing row is a tap already in flight — a second
        // tap must not resume it (its URL is unverified) or duplicate
        // it; the in-flight pipeline adopts/fails this same row.
        if (existing.state == DeviceDownloadState.PAUSED &&
            existing.pauseKind == DeviceDownloadPauseKind.PREPARING
        ) {
            return DeviceDownloadResult.Enqueued(
                entity(existing.id)?.toUi() ?: existing.toUi(),
                alreadyExisting = true,
            )
        }
        return when (existing.state) {
            DeviceDownloadState.QUEUED -> {
                runCatching { DownloadService.start(context, existing.id) }
                DeviceDownloadResult.Enqueued(entity(existing.id)?.toUi() ?: existing.toUi(), alreadyExisting = true)
            }
            DeviceDownloadState.DOWNLOADING, DeviceDownloadState.READY ->
                DeviceDownloadResult.Enqueued(entity(existing.id)?.toUi() ?: existing.toUi(), alreadyExisting = true)
            DeviceDownloadState.PAUSED, DeviceDownloadState.PARTIAL, DeviceDownloadState.FAILED ->
                when (requestResume(existing.id, manualRetry = true)) {
                    DeviceResumeOutcome.Started ->
                        DeviceDownloadResult.Enqueued(entity(existing.id)?.toUi() ?: existing.toUi(), alreadyExisting = true)
                    DeviceResumeOutcome.Exhausted -> DeviceDownloadResult.Refused(
                        "No tries left for this download — remove it in Downloads and try again.",
                    )
                    DeviceResumeOutcome.PremiumLimit -> DeviceDownloadResult.Refused(
                        PremiumDownloadGate.LIMIT_MESSAGE,
                    )
                    DeviceResumeOutcome.Offline -> DeviceDownloadResult.Refused(
                        PremiumDownloadGate.OFFLINE_MESSAGE,
                    )
                    DeviceResumeOutcome.ResolveFailed, DeviceResumeOutcome.NotResumable ->
                        DeviceDownloadResult.Refused(
                            "Could not connect just now — try again.",
                        )
                }
        }
    }

    /** Stamp the gate's persisted claim onto a landed row. */
    private fun stampServerClaim(rowId: String, handle: String) {
        val claim = premiumGate.persistedClaim(handle) ?: return
        update(rowId) {
            it.copy(
                serverClaimId = claim.claimId ?: it.serverClaimId,
                serverClaimIdempotencyKey = claim.idempotencyKey,
                serverClaimScopeJson = claim.scopeJson(),
            )
        }
    }

    /**
     * 3714 (Ramparts S1E1: "Preparing download…" then Downloads stayed
     * empty): write the visible row at TAP time, before the resolve
     * that decides file-vs-HLS. Before this, no row existed until
     * [enqueue] succeeded, so a slow/failed resolve — or leaving
     * Detail, which cancelled the ViewModel-scoped pipeline — left
     * Downloads honestly empty and the error on a screen the viewer
     * had already left. The row is PAUSED/[DeviceDownloadPauseKind.PREPARING]
     * so the service pump never fetches its unverified (empty) URL;
     * [enqueue]/[enqueueHlsFile] adopt it in place via `preparingId`,
     * [markPreparingFailed] fails it, and the engine path removes it
     * once its own keep row exists. Returns the row id, or null when
     * a duplicate row already covers this tap (that row is the
     * visible one) or the handle is blank.
     */
    @Synchronized
    fun beginPreparingDownload(
        handle: String,
        title: String,
        printLabel: String,
        posterUrl: String? = null,
        backupHandles: List<String> = emptyList(),
        fileName: String? = null,
        band: String? = null,
        sizeBytes: Long? = null,
        scope: DownloadScope? = null,
        hostName: String? = null,
        copyId: Long? = null,
        recipeId: String? = null,
        recipePlan: RecipePlan? = null,
        protocol: String? = null,
        metadata: DownloadMetadataSnapshot? = null,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
        coverageJson: String? = null,
    ): String? {
        if (handle.isBlank()) return null
        // DASH gate at the tap door: a proven-DASH copy has no
        // saver, so no preparing row promises a download that
        // can never land (the enqueue door refuses it in words;
        // a mixed hls+dash plan still prepares, as hls).
        val protocolVerdict = downloadProtocolVerdict(protocol, recipePlan)
        if (protocolVerdict.refused) return null
        val entries = load()
        if (findDuplicateDownload(
                entries, handle, title, fileName, backupHandles, scope, band,
                copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
                recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
                selectedAudioLanguage = selectedAudioLanguage,
                selectedSubtitleLanguage = selectedSubtitleLanguage,
                protocol = protocolVerdict.saverProtocol ?: protocol,
                metadata = metadata,
            ) != null
        ) {
            return null
        }
        // Free limit at tap time: the preparing row is counted, so
        // a batch/double-tap cannot promise more rows than the
        // plan allows. Null = no row; the enqueue door then refuses
        // in words instead of starting past the limit.
        if (premiumLocked(band, scope)) return null
        if (!premiumGate.tryReserve(handle)) return null
        val cleanTitle = title.trim().ifBlank { "Video" }.let {
            if (it.equals(printLabel.trim(), ignoreCase = true)) "Video" else it
        }
        val cleanLabel = printLabel.trim()
        val entry = DeviceDownloadEntity(
            id = UUID.randomUUID().toString(),
            handle = handle,
            // Unverified until the resolve answers — never fetched.
            url = "",
            title = cleanTitle,
            printLabel = cleanLabel,
            mimeType = "video/mp4",
            fileName = fileName?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { verbatimFileName(it, entries) }
                ?: uniqueFileName(cleanTitle, cleanLabel, "mp4", entries),
            bytesTotal = sizeBytes?.takeIf { it > 0 } ?: 0L,
            state = DeviceDownloadState.PAUSED,
            enqueuedAt = System.currentTimeMillis(),
            attempts = 0,
            posterUrl = posterUrl?.takeIf { it.isNotBlank() },
            backupHandles = backupHandles.filter { it.isNotBlank() && it != handle },
            band = band?.trim()?.takeIf { it.isNotBlank() },
            pauseKind = DeviceDownloadPauseKind.PREPARING,
            season = scope?.normalized()?.season ?: 0,
            episode = scope?.normalized()?.episode ?: 0,
            postId = scope?.normalized()?.postId ?: 0,
            workId = scope?.normalized()?.workId ?: 0L,
            workRef = scope?.normalized()?.workRef,
            workType = scope?.normalized()?.workType,
            localOnly = scope?.normalized()?.localOnly ?: false,
            hostName = RecipePlan.cleanHostName(hostName),
            // Server-named size at tap time is the frozen denominator,
            // approximate (≈) until transport/manifest proof.
            totalFrozen = false,
            totalApprox = (sizeBytes ?: 0L) > 0L,
            // Same copy from the tap: identity + plan ride the
            // preparing row itself, so a failed prepare / process
            // death / retry never re-derives a different copy.
            copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
            recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
            recipePlanJson = RecipePlanCodec.encode(recipePlan),
            hlsFile = protocolVerdict.saverProtocol == "hls",
            httpHeaders = recipePlan?.recommendedRecipe()?.headers.orEmpty(),
            metadataJson = DownloadMetadataSnapshotCodec.encode(metadata),
            selectedAudioLanguage = selectedAudioLanguage?.trim()?.takeIf { it.isNotBlank() },
            selectedSubtitleLanguage = selectedSubtitleLanguage?.trim()?.takeIf { it.isNotBlank() },
            coverageJson = coverageJson?.trim()?.takeIf { it.isNotBlank() },
        )
        val updated = entries + entry
        persist(updated)
        emit(updated)
        synchronized(preparingInFlight) { preparingInFlight.add(entry.id) }
        // The preparing row counts itself now; give the slot back.
        premiumGate.release(handle)
        return entry.id
    }

    /**
     * 3714: preparation failed/refused — the preparing row becomes a
     * visible FAILED row the viewer can retry (the retry re-resolves
     * the stored handle), never an invisible nothing. Only a row
     * still preparing is touched: a row the enqueue already adopted
     * (QUEUED/DOWNLOADING/READY) or the viewer removed stands.
     */
    @Synchronized
    fun markPreparingFailed(id: String?, message: String) {
        if (id.isNullOrBlank()) return
        synchronized(preparingInFlight) { preparingInFlight.remove(id) }
        val current = load().firstOrNull { it.id == id } ?: return
        if (current.state != DeviceDownloadState.PAUSED ||
            current.pauseKind != DeviceDownloadPauseKind.PREPARING
        ) {
            return
        }
        update(id) {
            it.copy(
                state = DeviceDownloadState.FAILED,
                error = message,
                errorKind = DeviceDownloadErrorKind.PREPARE_FAILED,
                pauseKind = null,
            )
        }
    }

    /**
     * 3714: the preparing row's job is done by another system (the
     * HLS keep engine wrote its own row) or the viewer cancelled at
     * the HLS choice sheet — remove only a still-preparing row.
     */
    @Synchronized
    fun removePreparingDownload(id: String?) {
        if (id.isNullOrBlank()) return
        synchronized(preparingInFlight) { preparingInFlight.remove(id) }
        val current = load().firstOrNull { it.id == id } ?: return
        if (current.state != DeviceDownloadState.PAUSED ||
            current.pauseKind != DeviceDownloadPauseKind.PREPARING
        ) {
            return
        }
        removeEntry(id)
    }

    /**
     * b3729 Preparing cap: a preparing row older than
     * [PREPARING_TIMEOUT_MS] is failed honestly, even if this process
     * still lists it in flight — a hung/cancelled resolve pipeline
     * must never leave "Preparing download…" up forever. The failed
     * row keeps its handle, so Retry re-resolves it. Returns how many
     * rows expired. Called on Downloads open + a slow tick there, and
     * from [autoResumeInterrupted].
     */
    @Synchronized
    fun expireStalePreparing(nowMs: Long = System.currentTimeMillis()): Int {
        // Batched (Scope B): one load, one durable persist and one
        // emit for however many rows expired — previously each
        // stale row re-loaded the ledger and committed its own
        // full-ledger write through update(). Same rows, same
        // failure stamp, same durability.
        val (entries, staleIds) = expireStalePreparingEntries(load(), nowMs)
        if (staleIds.isEmpty()) return 0
        synchronized(preparingInFlight) { preparingInFlight.removeAll(staleIds) }
        persist(entries, durable = true)
        emit(entries)
        return staleIds.size
    }

    /**
     * D10: [posterUrl] is the catalog poster's URL when the caller already
     * knows it — the Detail screen's post, or Smart Downloads' fetched
     * detail. It is stored on the row as-is, never fetched or validated
     * here: a blank or unknown poster stays null and the row paints the
     * initials tile. Old callers pass nothing and old rows carry nothing.
     */
    suspend fun enqueue(
        handle: String,
        title: String,
        printLabel: String,
        posterUrl: String? = null,
        backupHandles: List<String> = emptyList(),
        // Verified-only downloads (Dec 2026): the prepare answer's own
        // filename for this copy — used verbatim (see [verbatimFileName]),
        // never rebuilt from the title + label. Null for every enqueue
        // that did not come from a prepare answer, which keeps the old
        // derived name.
        fileName: String? = null,
        // 7 Dec 2026 (flaky failed-load retry, Defect C): the picked
        // band ("720p") — a same-quality failover substitution is
        // acceptable against it. Null when the caller never named one:
        // the strict 1-2 rule stands. Defect C remainder (8 Dec 2026):
        // the band is now STORED on the row ([DeviceDownloadEntity.band]),
        // so a resume after a restart can judge a substitution too —
        // and season keeps and Smart Downloads name it (their plan's
        // best print's resolution), so their rows fail over the same way.
        band: String? = null,
        // Reuse-proven-play-link (Dec 2026): a descriptor the caller
        // already fetched for this handle — the detail keep's resolve,
        // or the player's own descriptor for the handle it is streaming
        // now. When given, the metadata ask below is skipped: one tap
        // costs one ask instead of two. Null for every caller that
        // never asked, which keeps the old ask. The pairing is the
        // caller's contract: the descriptor must name this handle (the
        // server mints fresh handles per resolve, so the descriptor
        // carries no field that names the asked handle, and a
        // mismatched descriptor would download the wrong file). The
        // substitution check below is the backstop for server-named
        // substitutions only.
        resolvedMeta: StreamResponse? = null,
        scope: DownloadScope? = null,
        // 3714: the tap-time preparing row to adopt in place (see
        // [beginPreparingDownload]). Null for callers that never
        // wrote one, which keeps the old create-a-row behaviour.
        preparingId: String? = null,
        recipePlan: RecipePlan? = null,
        protocol: String? = null,
        copyId: Long? = null,
        recipeId: String? = null,
        sizeBytes: Long? = null,
        metadata: DownloadMetadataSnapshot? = null,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
        coverageJson: String? = null,
    ): DeviceDownloadResult {
        if (premiumLocked(band, scope)) {
            return DeviceDownloadResult.Refused(
                "This quality or episode is part of Premium.")
        }
        // Server claim before enqueue: deny/offline enqueues
        // nothing (preparing row removed, sheet raised on deny).
        when (premiumGate.claimBeforeEnqueue(handle, band, scope, copyId)) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied -> {
                removePreparingDownload(preparingId)
                return DeviceDownloadResult.Refused(PremiumDownloadGate.LIMIT_MESSAGE)
            }
            ClaimOutcome.Offline -> {
                removePreparingDownload(preparingId)
                return DeviceDownloadResult.Refused(PremiumDownloadGate.OFFLINE_MESSAGE)
            }
        }
        try {
            val result = enqueueGated(handle, title, printLabel, posterUrl, backupHandles,
                fileName, band, resolvedMeta, scope, preparingId, recipePlan, protocol,
                copyId, recipeId, sizeBytes, metadata, selectedAudioLanguage,
                selectedSubtitleLanguage, coverageJson)
            if (result is DeviceDownloadResult.Enqueued) {
                stampServerClaim(result.download.id, handle)
            }
            return result
        } finally {
            premiumGate.release(handle)
        }
    }

        private suspend fun enqueueGated(
        handle: String,
        title: String,
        printLabel: String,
        posterUrl: String? = null,
        backupHandles: List<String> = emptyList(),
        // Verified-only downloads (Dec 2026): the prepare answer's own
        // filename for this copy — used verbatim (see [verbatimFileName]),
        // never rebuilt from the title + label. Null for every enqueue
        // that did not come from a prepare answer, which keeps the old
        // derived name.
        fileName: String? = null,
        // 7 Dec 2026 (flaky failed-load retry, Defect C): the picked
        // band ("720p") — a same-quality failover substitution is
        // acceptable against it. Null when the caller never named one:
        // the strict 1-2 rule stands. Defect C remainder (8 Dec 2026):
        // the band is now STORED on the row ([DeviceDownloadEntity.band]),
        // so a resume after a restart can judge a substitution too —
        // and season keeps and Smart Downloads name it (their plan's
        // best print's resolution), so their rows fail over the same way.
        band: String? = null,
        // Reuse-proven-play-link (Dec 2026): a descriptor the caller
        // already fetched for this handle — the detail keep's resolve,
        // or the player's own descriptor for the handle it is streaming
        // now. When given, the metadata ask below is skipped: one tap
        // costs one ask instead of two. Null for every caller that
        // never asked, which keeps the old ask. The pairing is the
        // caller's contract: the descriptor must name this handle (the
        // server mints fresh handles per resolve, so the descriptor
        // carries no field that names the asked handle, and a
        // mismatched descriptor would download the wrong file). The
        // substitution check below is the backstop for server-named
        // substitutions only.
        resolvedMeta: StreamResponse? = null,
        scope: DownloadScope? = null,
        // 3714: the tap-time preparing row to adopt in place (see
        // [beginPreparingDownload]). Null for callers that never
        // wrote one, which keeps the old create-a-row behaviour.
        preparingId: String? = null,
        recipePlan: RecipePlan? = null,
        protocol: String? = null,
        copyId: Long? = null,
        recipeId: String? = null,
        sizeBytes: Long? = null,
        metadata: DownloadMetadataSnapshot? = null,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
        coverageJson: String? = null,
    ): DeviceDownloadResult {
        // DASH gate, the main door (Detail single/batch, Player,
        // Smart all land here): proven DASH has no saver and is
        // refused before any row/byte; a mixed hls+dash plan
        // saves the hls copy through the HLS door below.
        // Batch D: the descriptor the caller already fetched is
        // shape truth too — a DASH/HLS copy proven only by its
        // MIME/kind must meet the same verdict as a labelled one,
        // at this door and every other.
        val effectiveProtocol = protocol
            ?: downloadDescriptorProtocol(resolvedMeta)
        val protocolVerdict = downloadProtocolVerdict(
            effectiveProtocol, recipePlan,
        )
        if (protocolVerdict.refused) {
            return DeviceDownloadResult.Refused(DASH_NOT_DOWNLOADABLE_MESSAGE)
        }
        // HLS belongs to Save-as-file transfer, same copy/band,
        // with or without a recipe plan: the progressive door
        // could only refuse the playlist MIME it was handed.
        if (protocolVerdict.saverProtocol == "hls") {
            return enqueueHlsFile(handle, title, printLabel, posterUrl, fileName, band,
                recipePlan?.remintRecipe()?.headers.orEmpty()
                    .ifEmpty { resolvedMeta?.headers.orEmpty() },
                resolvedMeta, scope, preparingId, recipePlan,
                copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
                recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
                sizeBytes = sizeBytes, metadata = metadata,
                selectedAudioLanguage = selectedAudioLanguage,
                selectedSubtitleLanguage = selectedSubtitleLanguage,
                protocol = effectiveProtocol,
                coverageJson = coverageJson)
        }
        return enqueueProgressive(handle, title, printLabel, posterUrl, backupHandles, fileName,
            band, resolvedMeta, scope, preparingId, recipePlan, protocol,
            copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
            recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
            sizeBytes = sizeBytes, metadata = metadata,
            selectedAudioLanguage = selectedAudioLanguage,
            selectedSubtitleLanguage = selectedSubtitleLanguage,
            coverageJson = coverageJson)
    }

    /**
     * F1 direct door (27 Dec 2026): a pasted direct video address the
     * viewer owns, downloaded as-is. This is a separate door from the
     * catalog [enqueue] on purpose: a pasted address has no catalog
     * handle to resolve, no band, no copy and no recipe — sending its
     * in-memory player key to the server resolve refused every paste.
     * Here the address itself is the row's [DeviceDownloadEntity.url]
     * (the documented exception on the entity), the row is local-only,
     * and nothing is asked of the server: no base URL, no resolve, no
     * substitution, no decrypt. The caller is never trusted — the
     * address is re-classified here, so a page/YouTube/other-scheme
     * link is refused in plain words whoever calls. The pasted address
     * never becomes the title, a log line, a notification or a sync
     * payload; it lives only in the private ledger so a paused or
     * failed direct row can resume the same file.
     */
    suspend fun enqueueDirectUrl(url: String, title: String): DeviceDownloadResult =
        withContext(Dispatchers.IO) {
        val handle = directDownloadHandle(url.trim())
        // Paste door: free-download limit enforced here in the
        // repository (not UI-only), counted with both ledgers.
        // No server claim: a pasted address must never leave the
        // phone, so this door is local-counted only.
        when (premiumGate.claimBeforeEnqueue(handle, serverClaim = false)) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied -> return@withContext DeviceDownloadResult.Refused(
                PremiumDownloadGate.LIMIT_MESSAGE)
            ClaimOutcome.Offline -> return@withContext DeviceDownloadResult.Refused(
                PremiumDownloadGate.OFFLINE_MESSAGE)
        }
        try {
            return@withContext enqueueDirectUrlGated(url, title)
        } finally {
            premiumGate.release(handle)
        }
    }

        private suspend fun enqueueDirectUrlGated(url: String, title: String): DeviceDownloadResult =
        withContext(Dispatchers.IO) {
            val pasted = classifyPastedText(url)
            if (pasted !is PastedText.DirectVideo) {
                return@withContext DeviceDownloadResult.Refused(
                    "This link cannot be downloaded. Paste a direct video link instead.",
                )
            }
            if (!hasWriteAccess()) return@withContext DeviceDownloadResult.NeedsPermission
            val handle = directDownloadHandle(pasted.url)
            val cleanTitle = directDownloadDisplayTitle(pasted.url, title)
            val scope = DownloadScope(localOnly = true)
            // One tap, one row: the stable handle makes a second tap
            // (Search, then the player door) land on the same row in
            // every state instead of downloading the file twice.
            findDuplicateDownload(
                load(), handle, cleanTitle, null, emptyList(), scope, null,
                protocol = if (pasted.isHls) "hls" else "progressive",
            )
                ?.let { existing ->
                    return@withContext existingDownloadResult(existing, null, scope)
                }
            // Same space floor as the HLS door: a pasted address names
            // no size, so only the floor is checked, never a guess.
            when (val room = deviceFileFreeSpaceVerdict(externalFreeBytes(), null)) {
                is DeviceFileSpaceVerdict.NotEnough -> return@withContext DeviceDownloadResult.Refused(
                    "Not enough space. This needs ${DownloadService.formatBytes(room.neededBytes)}, " +
                        "you have ${DownloadService.formatBytes(room.freeBytes)} free.",
                )
                is DeviceFileSpaceVerdict.Ok -> Unit
            }
            val entries = load()
            val stem = cleanTitle.let { name ->
                val lower = name.lowercase(Locale.ROOT)
                if (lower.endsWith(".mp4") || lower.endsWith(".m3u8")) {
                    name.substringBeforeLast('.', name).ifBlank { "Video" }
                } else {
                    name
                }
            }
            val entry = DeviceDownloadEntity(
                id = UUID.randomUUID().toString(),
                handle = handle,
                // The viewer's own pasted address, private ledger only.
                url = pasted.url,
                title = cleanTitle,
                // No invented quality: a paste proves no band.
                printLabel = "Video",
                mimeType = directVideoMime(pasted.url),
                // Provisional .mp4 for a playlist too — the service
                // renames to the proven container at completion.
                fileName = uniqueFileName(stem, "Video", "mp4", entries),
                // Unknown total: the service learns it, never guessed.
                bytesTotal = 0L,
                state = DeviceDownloadState.QUEUED,
                enqueuedAt = System.currentTimeMillis(),
                attempts = 1,
                backupHandles = emptyList(),
                band = null,
                hlsFile = pasted.isHls,
                httpHeaders = emptyMap(),
                localOnly = true,
                copyId = null,
                recipeId = null,
                metadataJson = null,
            )
            // Single-writer adopt, with the duplicate re-checked under
            // the lock: two taps racing (Search + player) must still
            // land on one row, never two downloads of one file.
            val racedDuplicate = synchronized(this@DeviceDownloadsRepository) {
                val current = load()
                val duplicate = findDuplicateDownload(
                    current, handle, cleanTitle, null, emptyList(), scope, null,
                    protocol = if (pasted.isHls) "hls" else "progressive",
                )
                if (duplicate == null) {
                    val fresh = current + entry
                    persist(fresh)
                    emit(fresh)
                }
                duplicate
            }
            if (racedDuplicate != null) {
                return@withContext existingDownloadResult(racedDuplicate, null, scope)
            }
            val started = DownloadService.start(context, entry.id)
            if (!started) {
                update(entry.id) {
                    if (it.state == DeviceDownloadState.PAUSED) it
                    else it.copy(
                        state = DeviceDownloadState.FAILED,
                        error = "The system refused to start the download.",
                    )
                }
                return@withContext DeviceDownloadResult.Refused(
                    "The system would not start the download. Try again from the app.",
                )
            }
            DeviceDownloadResult.Enqueued(entry.toUi())
        }

    private suspend fun enqueueProgressive(
        handle: String, title: String, printLabel: String, posterUrl: String? = null,
        backupHandles: List<String> = emptyList(), fileName: String? = null, band: String? = null,
        resolvedMeta: StreamResponse? = null, scope: DownloadScope? = null,
        preparingId: String? = null, recipePlan: RecipePlan? = null, protocol: String? = null,
        copyId: Long? = null, recipeId: String? = null, sizeBytes: Long? = null,
        metadata: DownloadMetadataSnapshot? = null,
        selectedAudioLanguage: String? = null, selectedSubtitleLanguage: String? = null,
        coverageJson: String? = null,
    ): DeviceDownloadResult = withContext(Dispatchers.IO) {
        if (handle.isBlank()) return@withContext DeviceDownloadResult.Refused(
            "This copy cannot be downloaded. Try another copy.",
        )
        if (!hasWriteAccess()) return@withContext DeviceDownloadResult.NeedsPermission

        val entries = load()
        val preparing = preparingId?.let { id -> entries.firstOrNull { it.id == id } }
        if (preparingId != null && (preparing == null ||
                preparing.state != DeviceDownloadState.PAUSED ||
                preparing.pauseKind != DeviceDownloadPauseKind.PREPARING)
        ) {
            // The viewer removed the preparing row while it prepared:
            // that removal is a cancel, never a row to resurrect.
            synchronized(preparingInFlight) { preparingInFlight.remove(preparingId) }
            return@withContext DeviceDownloadResult.Refused("Download cancelled.")
        }
        val otherEntries = if (preparing == null) entries else entries.filterNot { it.id == preparing.id }
        findDuplicateDownload(
            otherEntries, handle, title, fileName, backupHandles, scope, band,
            copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
            recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
            selectedAudioLanguage = selectedAudioLanguage,
            selectedSubtitleLanguage = selectedSubtitleLanguage,
            protocol = downloadProtocolVerdict(protocol, recipePlan)
                .saverProtocol ?: protocol ?: "progressive",
            metadata = metadata,
        )
            ?.let { existing ->
                if (preparing != null) removePreparingDownload(preparing.id)
                // F2: a second tap (player/Smart) carries the
                // minted pin + size + metadata the first row may
                // lack. Identity/size land only on a zero-byte,
                // not-ready row — bytes already on disk belong to
                // the row's own copy and resume same-identity
                // only. Metadata is display-only fill-null.
                if (existing.state != DeviceDownloadState.READY &&
                    existing.state != DeviceDownloadState.DOWNLOADING
                ) {
                    update(existing.id) { row ->
                        val zeroBytes = row.bytesDownloaded <= 0L
                        row.copy(
                            copyId = if (zeroBytes) copyId ?: row.copyId else row.copyId,
                            recipeId = if (zeroBytes) recipeId ?: row.recipeId else row.recipeId,
                            recipePlanJson = if (zeroBytes) {
                                RecipePlanCodec.encode(recipePlan) ?: row.recipePlanJson
                            } else row.recipePlanJson,
                            bytesTotal = row.bytesTotal.takeIf { it > 0L }
                                ?: sizeBytes?.takeIf { it > 0L } ?: 0L,
                            totalApprox = row.totalApprox || row.bytesTotal <= 0L &&
                                (sizeBytes ?: 0L) > 0L,
                            metadataJson = DownloadMetadataSnapshotCodec.encode(
                                DownloadMetadataSnapshotCodec.decode(row.metadataJson)
                                    ?.backfilledWith(metadata) ?: metadata,
                            ),
                            selectedAudioLanguage = selectedAudioLanguage?.trim()
                                ?.takeIf { it.isNotBlank() } ?: row.selectedAudioLanguage,
                            selectedSubtitleLanguage = selectedSubtitleLanguage?.trim()
                                ?.takeIf { it.isNotBlank() } ?: row.selectedSubtitleLanguage,
                            coverageJson = if (zeroBytes) {
                                coverageJson?.trim()?.takeIf { it.isNotBlank() }
                                    ?: row.coverageJson
                            } else row.coverageJson,
                        )
                    }
                }
                return@withContext existingDownloadResult(
                    entity(existing.id) ?: existing, posterUrl, scope,
                )
            }

        val baseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull()
            ?: return@withContext DeviceDownloadResult.Refused(
                "Connect to the internet before downloading.",
            )
        // Reuse-proven-play-link (Dec 2026): a descriptor the caller
        // already fetched for this handle stands in for the ask below —
        // one tap, one ask. A caller that never asked passes null and
        // the ask runs as before.
        val meta = resolvedMeta ?: if (recipePlan != null) {
            StreamResponse(success = true, streamHandle = handle, kind = "direct",
                mimeType = "video/mp4", resumable = true)
        } else runCatching { apiProvider.current().resolveStream(handle, "0") }.getOrNull()
        if (meta == null || !meta.success || meta.streamId == null) {
            return@withContext DeviceDownloadResult.Refused(
                "Couldn't check this download just now. Try another quality.",
            )
        }
        // 3 Dec 2026 (inventory 1-2): the descriptor may name a failover
        // substitution — `resolved_stream_id` is the winner's handle, a
        // different file than the one the viewer picked (the 3 Dec re-test:
        // a 720p press banked a 25.59 GB 1080p BluRay). Never fetch a
        // different file than the user picked: refuse before any byte moves.
        // Absent when the pressed copy served, so a plain descriptor passes.
        // 7 Dec 2026 (flaky failed-load retry, Defect C): the one
        // exception — a substitution to the SAME quality as the picked
        // band is the picked file under a fresh handle (the server mints
        // resolved handles per resolve), so it stands; anything else is
        // still refused. The download URL is built from the asked handle
        // either way — the server substitutes again at serve time.
        if (!meta.substitutionAcceptableFor(handle, band)) {
            return@withContext DeviceDownloadResult.Refused(
                "This quality is no longer available. Try another quality.",
            )
        }
        // Batch D: a descriptor proven DASH/HLS by MIME/kind is
        // not a progressive file, whatever file MIME rode along.
        if (downloadDescriptorProtocol(meta) in setOf("dash", "hls")) {
            return@withContext DeviceDownloadResult.Refused(
                DASH_NOT_DOWNLOADABLE_MESSAGE,
            )
        }
        val mime = videoMime(meta.mimeType, meta.kind)
            ?: return@withContext DeviceDownloadResult.Refused(
                "This copy cannot be saved as a download. Try another copy.",
            )
        // DL-1 (7 Dec 2026): the up-front fit check, on the resolve's own
        // size — Detail checks the prepare size first, but this is the
        // backstop for every caller that never asked (Smart Downloads) and
        // for a resolve whose size differs from the prepare's. A refusal
        // names the real numbers, in the same words Detail uses.
        when (val room = deviceFileFreeSpaceVerdict(externalFreeBytes(), meta.fileSizeBytes)) {
            is DeviceFileSpaceVerdict.NotEnough -> return@withContext DeviceDownloadResult.Refused(
                "Not enough space. This needs ${DownloadService.formatBytes(room.neededBytes)}, " +
                    "you have ${DownloadService.formatBytes(room.freeBytes)} free.",
            )
            is DeviceFileSpaceVerdict.Ok -> Unit
        }

        val cleanTitle = title.trim().ifBlank { "Video" }.let {
            // Frame-audit D3 (29 Nov 2026): never store the quality label
            // as the title — a row titled "Standard quality" is the D3/D5
            // bug. The display guard still covers older rows; this stops
            // new ones at the door.
            if (it.equals(printLabel.trim(), ignoreCase = true)) "Video" else it
        }
        val cleanLabel = printLabel.trim()
        // Client-side decrypt: this copy's bytes are ciphertext, and the
        // download endpoint answers the descriptor for it, not a 302. Start
        // the decrypting proxy and download clear bytes from its loopback
        // URL. A start failure is a plain refusal — never a download of
        // ciphertext. One proxy serves the whole process: starting a
        // DIFFERENT decrypting copy later stops this one, so a mega download
        // interrupted that way fails and can be resumed, not silently saved
        // as garbage.
        val downloadUrl = if (recipePlan != null) {
            "recipe://$handle"
        } else if (meta.decrypt?.lowercase() == "aes-ctr") {
            MegaProxyHolder.start(meta) ?: return@withContext DeviceDownloadResult.Refused(
                when (MegaProxyHolder.lastError) {
                    MegaStartError.Quota -> "This copy needs a few hours before it can download. Try another copy."
                    MegaStartError.Dead -> "This copy is no longer available. Try another copy."
                    MegaStartError.Network -> "MEGA did not answer right now. Check your internet and try again."
                    else -> "This copy could not be opened. Try another copy."
                },
            )
        } else {
            withVipPass(
                // 2026-11-12 rework: in-app downloads fetch through our own
                // `/api/v1/download` endpoint, not the play redirector and
                // never a browser — the server 302s to the file and the
                // download service follows it with Range resume.
                downloadRedirectUrl(baseUrl, handle, downloadQualityParam(band, printLabel)),
                // Session 123: the same VIP pass rides the download URL, so
                // a VIP download of a premium print saves instead of 402ing.
                syncAccountRepository.currentVipPass(),
            )
        }
        // The resolve answer's own per-URL headers ride this
        // download bound to its row id: persisted on the entry
        // below and registered for that id after adoption, never
        // as a bare URL entry another copy could overwrite.
        // Preparing identity: a substituted runner-up inherits
        // work fields only — the primary's copy/recipe/plan/
        // exact total/size/host/headers and snapshot tracks
        // are cleared below, never worn by a different file.
        val substituted = preparingSubstituted(
            preparing, handle,
            copyId ?: recipePlan?.remintRecipe()?.copyId,
            recipeId ?: recipePlan?.pinnedRecipeId(),
        )
        val entry = DeviceDownloadEntity(
            // 3714: adopt the preparing row — same id the viewer has
            // been looking at in Downloads since the tap.
            id = preparing?.id ?: UUID.randomUUID().toString(),
            handle = handle,
            url = downloadUrl,
            title = cleanTitle,
            printLabel = cleanLabel,
            mimeType = mime,
            fileName = fileName?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { verbatimFileName(it, otherEntries) }
                ?: uniqueFileName(cleanTitle, cleanLabel, extensionFor(mime), otherEntries),
            bytesTotal = meta.fileSizeBytes?.takeIf { it > 0L }
                ?: sizeBytes?.takeIf { it > 0L }
                ?: preparing?.takeUnless { substituted }
                    ?.bytesTotal?.takeIf { it > 0L } ?: 0L,
            state = DeviceDownloadState.QUEUED,
            enqueuedAt = preparing?.enqueuedAt ?: System.currentTimeMillis(),
            // D12: the first start is attempt 1 — every resume after it counts up from here.
            attempts = 1,
            // D10: the caller's poster, stored as-is — blank means unknown, never a tile URL.
            posterUrl = posterUrl?.takeIf { it.isNotBlank() } ?: preparing?.posterUrl,
            // 3 Dec 2026: the rung's other copies ride along, so a retry
            // after a transport stall can fail over to the next one.
            backupHandles = backupHandles.filter { it.isNotBlank() && it != handle },
            // Defect C (8 Dec 2026): the band rides along too — it is the
            // only thing that survives a restart and lets a resume tell a
            // same-quality substitution from a quality change.
            band = band?.trim()?.takeIf { it.isNotBlank() }
                ?: preparing?.takeUnless { substituted }?.band,
            season = scope?.normalized()?.season ?: preparing?.season ?: 0,
            episode = scope?.normalized()?.episode ?: preparing?.episode ?: 0,
            postId = scope?.normalized()?.postId ?: preparing?.postId ?: 0,
            workId = scope?.normalized()?.workId ?: preparing?.workId ?: 0L,
            workRef = scope?.normalized()?.workRef ?: preparing?.workRef,
            workType = scope?.normalized()?.workType ?: preparing?.workType,
            localOnly = scope?.normalized()?.localOnly ?: preparing?.localOnly ?: false,
            recipePlanJson = RecipePlanCodec.encode(recipePlan)
                ?: preparing?.takeUnless { substituted }?.recipePlanJson,
            // Identity coherence: the headers the resolve served
            // for this copy persist on the row itself, bound to
            // this download id, instead of living only in the
            // URL registry where another copy could overwrite
            // them and a restart would lose them. Recipe rows
            // keep the mint headers; the placeholder URL never
            // inherits the resolve headers of a different shape.
            httpHeaders = recipePlan?.remintRecipe()?.headers
                ?.takeIf { it.isNotEmpty() }
                ?: preparing?.takeUnless { substituted }
                    ?.httpHeaders?.takeIf { it.isNotEmpty() }
                ?: if (recipePlan == null) meta.headers else emptyMap(),
            hostName = recipePlan?.hostName()
                ?: preparing?.takeUnless { substituted }?.hostName,
            totalFrozen = (meta.fileSizeBytes ?: 0L) > 0L,
            totalApprox = (meta.fileSizeBytes ?: 0L) <= 0L &&
                ((sizeBytes ?: 0L) > 0L ||
                    (!substituted && (preparing?.bytesTotal ?: 0L) > 0L)),
            copyId = copyId
                ?: preparing?.takeUnless { substituted }?.copyId,
            recipeId = recipeId
                ?: preparing?.takeUnless { substituted }?.recipeId,
            exactTotalBytes = meta.fileSizeBytes?.takeIf { it > 0L }
                ?: preparing?.takeUnless { substituted }?.exactTotalBytes,
            metadataJson = DownloadMetadataSnapshotCodec.encode(
                if (substituted) {
                    // Work fields only, from either snapshot:
                    // audio/subtitle/band were the primary's.
                    DownloadMetadataSnapshotCodec
                        .decode(preparing?.metadataJson)?.workOnly()
                        ?.backfilledWith(metadata?.workOnly())
                        ?: metadata?.workOnly()
                } else {
                    DownloadMetadataSnapshotCodec
                        .decode(preparing?.metadataJson)
                        ?.backfilledWith(metadata) ?: metadata
                }
            ),
            selectedAudioLanguage = selectedAudioLanguage?.trim()?.takeIf { it.isNotBlank() }
                ?: preparing?.selectedAudioLanguage,
            selectedSubtitleLanguage = selectedSubtitleLanguage?.trim()?.takeIf { it.isNotBlank() }
                ?: preparing?.selectedSubtitleLanguage,
            // Substitution clears coverage unless same copy/recipe
            // (preparingSubstituted is false only then): a runner-up
            // file must not wear the primary pack's episodes.
            coverageJson = if (substituted) null else {
                coverageJson?.trim()?.takeIf { it.isNotBlank() }
                    ?: preparing?.coverageJson
            },
        )
        // Single-writer: recompute against the CURRENT ledger under
        // the lock — a pause that landed during the long resolve
        // must never be overwritten by this stale snapshot. The
        // duplicate check re-runs here too, with the same arguments
        // as the pre-resolve check: two concurrent enqueues both
        // pass that first check before either adopts, and without
        // this recheck both wrote a row for the same file (the
        // direct door already rechecks under its lock).
        val (adopted, racedDuplicate) = synchronized(this@DeviceDownloadsRepository) {
            val current = load()
            val currentRow = current.firstOrNull { it.id == entry.id }
            if (preparing != null && (currentRow == null ||
                    currentRow.state != DeviceDownloadState.PAUSED ||
                    currentRow.pauseKind != DeviceDownloadPauseKind.PREPARING)
            ) {
                // Paused/removed while resolving: never resurrect.
                false to null
            } else {
                val duplicate = findDuplicateDownload(
                    current.filterNot { it.id == entry.id },
                    handle, title, fileName, backupHandles, scope, band,
                    copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
                    recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
                    selectedAudioLanguage = selectedAudioLanguage,
                    selectedSubtitleLanguage = selectedSubtitleLanguage,
                    protocol = downloadProtocolVerdict(protocol, recipePlan)
                        .saverProtocol ?: protocol ?: "progressive",
                    metadata = metadata,
                )
                if (duplicate != null) {
                    false to duplicate
                } else {
                    val fresh = current.filterNot { it.id == entry.id } + entry
                    persist(fresh)
                    emit(fresh)
                    true to null
                }
            }
        }
        if (racedDuplicate != null) {
            // The other tap won the race: land on its row exactly
            // as the pre-resolve duplicate check would have.
            if (preparing != null) removePreparingDownload(preparing.id)
            return@withContext existingDownloadResult(
                racedDuplicate, posterUrl, scope,
            )
        }
        if (!adopted) {
            if (preparing != null) {
                synchronized(preparingInFlight) { preparingInFlight.remove(preparing.id) }
            }
            return@withContext DeviceDownloadResult.Refused("Download cancelled.")
        }
        if (preparing != null) {
            synchronized(preparingInFlight) { preparingInFlight.remove(preparing.id) }
        }
        if (!entry.url.startsWith("recipe://")) {
            UrlHeaderRegistry.shared.registerForDownload(entry.id, entry.url, entry.httpHeaders)
        }
        val started = DownloadService.start(context, entry.id)
        if (!started) {
            update(entry.id) {
                if (it.state == DeviceDownloadState.PAUSED) it
                else it.copy(state = DeviceDownloadState.FAILED, error = "The system refused to start the download.")
            }
            return@withContext DeviceDownloadResult.Refused(
                "The system would not start the download. Try again from the app.",
            )
        }
        DeviceDownloadResult.Enqueued(entry.toUi())
    }

    /**
     * HLS-to-file (9 Dec 2026): enqueue a segmented playlist as a real public file, on
     * the viewer's own "Save as file" choice — the ONLY way an HLS title becomes a device
     * file. The mime gate in [enqueue] still refuses playlists as files; this is the
     * explicit path around it, and it verifies the same things first: the handle
     * resolves, the substitution (if any) is acceptable for the picked band, and the
     * descriptor really is a playlist (not a file wearing an mpegurl mime — the 1-20
     * rule, read through [KeepIdentity.linkKindFor], the same rule the detail screen
     * routes on).
     *
     * The row starts with an unknown total (a playlist names no size — the service learns
     * it segment by segment) and a provisional `.mp4` name (the real container is only
     * known once the playlist is read: `.mp4` with an `#EXT-X-MAP` init segment, else
     * `.ts` — the service renames it at completion). The row carries no backup handles:
     * an HLS-file retry re-resolves the SAME handle, because a different copy is a
     * different playlist and the signature resume is only valid for this one.
     *
     * [headers] are the per-stream headers for the playlist, segment and key fetches —
     * fed from `PlaybackInfo.httpHeaders` by the caller (the fix #1 seam). A ciphertext
     * copy (`aes-ctr`) is refused: its bytes need the decrypting proxy, and a playlist
     * of ciphertext is not an HLS file.
     */
    suspend fun enqueueHlsFile(
        handle: String,
        title: String,
        printLabel: String,
        posterUrl: String? = null,
        fileName: String? = null,
        band: String? = null,
        headers: Map<String, String> = emptyMap(),
        resolvedMeta: StreamResponse? = null,
        scope: DownloadScope? = null,
        // 3714: adopt the tap-time preparing row, as in [enqueue].
        preparingId: String? = null,
        recipePlan: RecipePlan? = null,
        copyId: Long? = null,
        recipeId: String? = null,
        sizeBytes: Long? = null,
        metadata: DownloadMetadataSnapshot? = null,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
        protocol: String? = null,
        coverageJson: String? = null,
    ): DeviceDownloadResult {
        if (premiumLocked(band, scope)) {
            return DeviceDownloadResult.Refused(
                "This quality or episode is part of Premium.")
        }
        when (premiumGate.claimBeforeEnqueue(handle, band, scope, copyId)) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied -> {
                removePreparingDownload(preparingId)
                return DeviceDownloadResult.Refused(PremiumDownloadGate.LIMIT_MESSAGE)
            }
            ClaimOutcome.Offline -> {
                removePreparingDownload(preparingId)
                return DeviceDownloadResult.Refused(PremiumDownloadGate.OFFLINE_MESSAGE)
            }
        }
        try {
            val result = enqueueHlsFileGated(handle, title, printLabel, posterUrl, fileName,
                band, headers, resolvedMeta, scope, preparingId, recipePlan, copyId,
                recipeId, sizeBytes, metadata, selectedAudioLanguage,
                selectedSubtitleLanguage, protocol, coverageJson)
            if (result is DeviceDownloadResult.Enqueued) {
                stampServerClaim(result.download.id, handle)
            }
            return result
        } finally {
            premiumGate.release(handle)
        }
    }

        private suspend fun enqueueHlsFileGated(
        handle: String,
        title: String,
        printLabel: String,
        posterUrl: String? = null,
        fileName: String? = null,
        band: String? = null,
        headers: Map<String, String> = emptyMap(),
        resolvedMeta: StreamResponse? = null,
        scope: DownloadScope? = null,
        // 3714: adopt the tap-time preparing row, as in [enqueue].
        preparingId: String? = null,
        recipePlan: RecipePlan? = null,
        copyId: Long? = null,
        recipeId: String? = null,
        sizeBytes: Long? = null,
        metadata: DownloadMetadataSnapshot? = null,
        selectedAudioLanguage: String? = null,
        selectedSubtitleLanguage: String? = null,
        protocol: String? = null,
        coverageJson: String? = null,
    ): DeviceDownloadResult = withContext(Dispatchers.IO) {
        if (handle.isBlank()) return@withContext DeviceDownloadResult.Refused(
            "This copy cannot be downloaded. Try another copy.",
        )
        // DASH gate, HLS door: a direct caller handing this door
        // a proven-DASH copy/plan/descriptor is refused — the HLS
        // segment saver cannot save an MPD. Mixed hls+dash
        // proceeds and the mint waves exclude the dash recipes.
        // Batch D: same verdict as every other door, explicit
        // label and descriptor shape included.
        if (downloadProtocolVerdict(
                protocol ?: downloadDescriptorProtocol(resolvedMeta),
                recipePlan,
            ).refused
        ) {
            return@withContext DeviceDownloadResult.Refused(
                DASH_NOT_DOWNLOADABLE_MESSAGE,
            )
        }
        if (!hasWriteAccess()) return@withContext DeviceDownloadResult.NeedsPermission

        val entries = load()
        val preparing = preparingId?.let { id -> entries.firstOrNull { it.id == id } }
        if (preparingId != null && (preparing == null ||
                preparing.state != DeviceDownloadState.PAUSED ||
                preparing.pauseKind != DeviceDownloadPauseKind.PREPARING)
        ) {
            synchronized(preparingInFlight) { preparingInFlight.remove(preparingId) }
            return@withContext DeviceDownloadResult.Refused("Download cancelled.")
        }
        val otherEntries = if (preparing == null) entries else entries.filterNot { it.id == preparing.id }
        findDuplicateDownload(
            otherEntries, handle, title, fileName, emptyList(), scope, band,
            copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
            recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
            selectedAudioLanguage = selectedAudioLanguage,
            selectedSubtitleLanguage = selectedSubtitleLanguage,
            protocol = "hls",
            metadata = metadata,
        )
            ?.let { existing ->
                if (preparing != null) removePreparingDownload(preparing.id)
                val planJson = RecipePlanCodec.encode(recipePlan)
                if (planJson != null && existing.state != DeviceDownloadState.READY &&
                    existing.state != DeviceDownloadState.DOWNLOADING
                ) {
                    update(existing.id) {
                        it.copy(
                            url = "recipe://$handle",
                            hlsFile = true,
                            recipePlanJson = planJson,
                            band = band?.trim()?.takeIf { b -> b.isNotBlank() } ?: it.band,
                            httpHeaders = headers.ifEmpty {
                                recipePlan?.remintRecipe()?.headers.orEmpty()
                            },
                            // F2: a row already holding bytes keeps
                            // its own copy identity — resume is
                            // same-identity only, never re-pinned
                            // under its partial. Zero-byte rows
                            // take the minted pin.
                            copyId = if (it.bytesDownloaded > 0L) it.copyId
                                else copyId ?: recipePlan?.remintRecipe()?.copyId ?: it.copyId,
                            recipeId = if (it.bytesDownloaded > 0L) it.recipeId
                                else recipeId ?: recipePlan?.pinnedRecipeId() ?: it.recipeId,
                            metadataJson = DownloadMetadataSnapshotCodec.encode(
                                DownloadMetadataSnapshotCodec.decode(it.metadataJson)
                                    ?.backfilledWith(metadata) ?: metadata,
                            ),
                            selectedAudioLanguage = selectedAudioLanguage?.trim()
                                ?.takeIf { s -> s.isNotBlank() } ?: it.selectedAudioLanguage,
                            selectedSubtitleLanguage = selectedSubtitleLanguage?.trim()
                                ?.takeIf { s -> s.isNotBlank() } ?: it.selectedSubtitleLanguage,
                            bytesTotal = it.bytesTotal.takeIf { t -> t > 0L }
                                ?: sizeBytes?.takeIf { s -> s > 0L }
                                ?: preparing?.bytesTotal?.takeIf { t -> t > 0L } ?: 0L,
                            totalApprox = it.totalApprox || it.bytesTotal <= 0L &&
                                ((sizeBytes ?: 0L) > 0L ||
                                    (preparing?.bytesTotal ?: 0L) > 0L),
                            coverageJson = if (it.bytesDownloaded > 0L) {
                                it.coverageJson
                            } else {
                                coverageJson?.trim()
                                    ?.takeIf { c -> c.isNotBlank() }
                                    ?: it.coverageJson
                            },
                        )
                    }
                }
                return@withContext existingDownloadResult(
                    entity(existing.id) ?: existing, posterUrl, scope,
                )
            }

        val recipePlanJson = RecipePlanCodec.encode(recipePlan)
        if (recipePlan != null && recipePlanJson != null &&
            resolvedMeta != null
        ) {
            // A plan does not absolve a supplied descriptor: a
            // substitution or a proven-DASH descriptor refuses
            // here exactly as on the no-plan path below.
            if (!resolvedMeta.success || resolvedMeta.streamId == null ||
                !resolvedMeta.substitutionAcceptableFor(handle, band) ||
                downloadDescriptorProtocol(resolvedMeta) == "dash" ||
                resolvedMeta.decrypt?.lowercase() == "aes-ctr"
            ) {
                return@withContext DeviceDownloadResult.Refused(
                    DASH_NOT_DOWNLOADABLE_MESSAGE,
                )
            }
        }
        if (recipePlan == null || recipePlanJson == null) {
            val baseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull()
                ?: return@withContext DeviceDownloadResult.Refused(
                    "Connect to the internet before downloading.",
                )
            val meta = resolvedMeta
                ?: runCatching { apiProvider.current().resolveStream(handle, "0") }.getOrNull()
            if (meta == null || !meta.success || meta.streamId == null) {
                return@withContext DeviceDownloadResult.Refused(
                    "Couldn't check this download just now. Try another quality.",
                )
            }
            if (!meta.substitutionAcceptableFor(handle, band)) {
                return@withContext DeviceDownloadResult.Refused(
                    "This quality is no longer available. Try another quality.",
                )
            }
            if (meta.decrypt?.lowercase() == "aes-ctr") {
                return@withContext DeviceDownloadResult.Refused(
                    "This copy cannot be saved as a download. Try another copy.",
                )
            }
            if (KeepIdentity.linkKindFor(meta.mimeType, null, meta.kind, meta.fileSizeBytes) != CacheCoordinator.KIND_HLS) {
                return@withContext DeviceDownloadResult.Refused(
                    "This copy cannot be saved as a download. Try another copy.",
                )
            }
            // Legacy path continues below; baseUrl recomputed for URL build.
            @Suppress("UNUSED_EXPRESSION") baseUrl
        }
        // DL-1: the up-front fit check, on the floor only — a playlist names no size,
        // so only the 500 MB floor is checked, never a guessed total.
        when (val room = deviceFileFreeSpaceVerdict(externalFreeBytes(), null)) {
            is DeviceFileSpaceVerdict.NotEnough -> return@withContext DeviceDownloadResult.Refused(
                "Not enough space. This needs ${DownloadService.formatBytes(room.neededBytes)}, " +
                    "you have ${DownloadService.formatBytes(room.freeBytes)} free.",
            )
            is DeviceFileSpaceVerdict.Ok -> Unit
        }

        val cleanTitle = title.trim().ifBlank { "Video" }.let {
            if (it.equals(printLabel.trim(), ignoreCase = true)) "Video" else it
        }
        val cleanLabel = printLabel.trim()
        val downloadUrl = if (recipePlanJson != null) {
            "recipe://$handle"
        } else {
            val baseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull()
                ?: return@withContext DeviceDownloadResult.Refused(
                    "Connect to the internet before downloading.",
                )
            withVipPass(
                downloadRedirectUrl(baseUrl, handle, downloadQualityParam(band, printLabel)),
                syncAccountRepository.currentVipPass(),
            )
        }
        // Preparing identity, as in enqueueProgressive: a
        // substituted runner-up inherits work fields only.
        val substituted = preparingSubstituted(
            preparing, handle,
            copyId ?: recipePlan?.remintRecipe()?.copyId,
            recipeId ?: recipePlan?.pinnedRecipeId(),
        )
        val entry = DeviceDownloadEntity(
            id = preparing?.id ?: UUID.randomUUID().toString(),
            handle = handle,
            url = downloadUrl,
            title = cleanTitle,
            printLabel = cleanLabel,
            // Provisional: the real container is only known once the playlist is read.
            mimeType = "video/mp4",
            fileName = fileName?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { verbatimFileName(it, otherEntries) }
                ?: uniqueFileName(cleanTitle, cleanLabel, "mp4", otherEntries),
            // 3864: a server/preparing size is the frozen denominator
            // from the start (was discarded to 0, so the painted total
            // was a wandering estimate). No named size = 0, estimate
            // learns segment by segment inside the ±5% clamp.
            bytesTotal = sizeBytes?.takeIf { it > 0L }
                ?: preparing?.takeUnless { substituted }
                    ?.bytesTotal?.takeIf { it > 0 } ?: 0L,
            state = DeviceDownloadState.QUEUED,
            enqueuedAt = preparing?.enqueuedAt ?: System.currentTimeMillis(),
            attempts = 1,
            posterUrl = posterUrl?.takeIf { it.isNotBlank() } ?: preparing?.posterUrl,
            // No backup failover: a different copy is a different playlist, and the
            // signature resume is only valid for this handle's playlist.
            backupHandles = emptyList(),
            band = band?.trim()?.takeIf { it.isNotBlank() }
                ?: preparing?.takeUnless { substituted }?.band,
            hlsFile = true,
            httpHeaders = headers.ifEmpty {
                recipePlan?.remintRecipe()?.headers.orEmpty()
            },
            recipePlanJson = recipePlanJson
                ?: preparing?.takeUnless { substituted }?.recipePlanJson,
            season = scope?.normalized()?.season ?: preparing?.season ?: 0,
            episode = scope?.normalized()?.episode ?: preparing?.episode ?: 0,
            postId = scope?.normalized()?.postId ?: preparing?.postId ?: 0,
            workId = scope?.normalized()?.workId ?: preparing?.workId ?: 0L,
            workRef = scope?.normalized()?.workRef ?: preparing?.workRef,
            workType = scope?.normalized()?.workType ?: preparing?.workType,
            localOnly = scope?.normalized()?.localOnly ?: preparing?.localOnly ?: false,
            hostName = recipePlan?.hostName()
                ?: preparing?.takeUnless { substituted }?.hostName,
            totalFrozen = false,
            totalApprox = (sizeBytes ?: 0L) > 0L ||
                (!substituted && (preparing?.bytesTotal ?: 0L) > 0L),
            copyId = copyId ?: recipePlan?.remintRecipe()?.copyId
                ?: preparing?.takeUnless { substituted }?.copyId,
            recipeId = recipeId ?: recipePlan?.pinnedRecipeId()
                ?: preparing?.takeUnless { substituted }?.recipeId,
            exactTotalBytes =
                preparing?.takeUnless { substituted }?.exactTotalBytes,
            metadataJson = DownloadMetadataSnapshotCodec.encode(
                if (substituted) {
                    DownloadMetadataSnapshotCodec
                        .decode(preparing?.metadataJson)?.workOnly()
                        ?.backfilledWith(metadata?.workOnly())
                        ?: metadata?.workOnly()
                } else {
                    DownloadMetadataSnapshotCodec
                        .decode(preparing?.metadataJson)
                        ?.backfilledWith(metadata) ?: metadata
                }
            ),
            selectedAudioLanguage = selectedAudioLanguage?.trim()?.takeIf { it.isNotBlank() }
                ?: preparing?.selectedAudioLanguage,
            selectedSubtitleLanguage = selectedSubtitleLanguage?.trim()?.takeIf { it.isNotBlank() }
                ?: preparing?.selectedSubtitleLanguage,
            coverageJson = if (substituted) null else {
                coverageJson?.trim()?.takeIf { it.isNotBlank() }
                    ?: preparing?.coverageJson
            },
        )
        // Single-writer: recompute against the CURRENT ledger under
        // the lock — a pause that landed during the long resolve
        // must never be overwritten by this stale snapshot. The
        // duplicate check re-runs here too, with the same arguments
        // as the pre-resolve check: two concurrent enqueues both
        // pass that first check before either adopts, and without
        // this recheck both wrote a row for the same file (the
        // direct door already rechecks under its lock).
        val (adopted, racedDuplicate) = synchronized(this@DeviceDownloadsRepository) {
            val current = load()
            val currentRow = current.firstOrNull { it.id == entry.id }
            if (preparing != null && (currentRow == null ||
                    currentRow.state != DeviceDownloadState.PAUSED ||
                    currentRow.pauseKind != DeviceDownloadPauseKind.PREPARING)
            ) {
                // Paused/removed while resolving: never resurrect.
                false to null
            } else {
                val duplicate = findDuplicateDownload(
                    current.filterNot { it.id == entry.id },
                    handle, title, fileName, emptyList(), scope, band,
                    copyId = copyId ?: recipePlan?.remintRecipe()?.copyId,
                    recipeId = recipeId ?: recipePlan?.pinnedRecipeId(),
                    selectedAudioLanguage = selectedAudioLanguage,
                    selectedSubtitleLanguage = selectedSubtitleLanguage,
                    protocol = "hls",
                    metadata = metadata,
                )
                if (duplicate != null) {
                    false to duplicate
                } else {
                    val fresh = current.filterNot { it.id == entry.id } + entry
                    persist(fresh)
                    emit(fresh)
                    true to null
                }
            }
        }
        if (racedDuplicate != null) {
            // The other tap won the race: land on its row exactly
            // as the pre-resolve duplicate check would have.
            if (preparing != null) removePreparingDownload(preparing.id)
            return@withContext existingDownloadResult(
                racedDuplicate, posterUrl, scope,
            )
        }
        if (!adopted) {
            if (preparing != null) {
                synchronized(preparingInFlight) { preparingInFlight.remove(preparing.id) }
            }
            return@withContext DeviceDownloadResult.Refused("Download cancelled.")
        }
        if (preparing != null) {
            synchronized(preparingInFlight) { preparingInFlight.remove(preparing.id) }
        }
        val started = DownloadService.start(context, entry.id)
        if (!started) {
            update(entry.id) {
                if (it.state == DeviceDownloadState.PAUSED) it
                else it.copy(state = DeviceDownloadState.FAILED, error = "The system refused to start the download.")
            }
            return@withContext DeviceDownloadResult.Refused(
                "The system would not start the download. Try again from the app.",
            )
        }
        DeviceDownloadResult.Enqueued(entry.toUi())
    }

    @Synchronized
    fun requestPause(id: String) {
        val current = load().firstOrNull { it.id == id } ?: return
        // Preparing pause: stamp USER so the in-flight tap pipeline
        // refuses adoption (enqueue checks the kind) instead of
        // resurrecting a download the viewer just paused. No service
        // job exists yet, so no service intent is needed.
        // A pause is a decision the in-flight resume/preparing
        // pipelines must lose to: bump the generation at this door
        // too, not only when the service intent lands, so a resume
        // resolve already in flight cannot re-queue over it.
        bumpDriveGeneration(id)
        if (current.state == DeviceDownloadState.PAUSED &&
            current.pauseKind == DeviceDownloadPauseKind.PREPARING
        ) {
            synchronized(preparingInFlight) { preparingInFlight.remove(id) }
            update(id) {
                it.copy(state = DeviceDownloadState.PAUSED, pauseKind = DeviceDownloadPauseKind.USER)
            }
            return
        }
        if (current.state != DeviceDownloadState.QUEUED &&
            current.state != DeviceDownloadState.DOWNLOADING
        ) {
            return
        }
        // Screenshot pass 2 (30 Nov 2026): this is the in-app Pause tap
        // (button or swipe) — the cause is the user, not a death.
        update(id) { it.copy(state = DeviceDownloadState.PAUSED, pauseKind = DeviceDownloadPauseKind.USER) }
        DownloadService.pause(context, id)
    }

    /**
     * Pause-all for the named rows in ONE durable commit. The old path
     * called [requestPause] per row from the main thread, and each call
     * re-serialised the whole ledger and `commit()`ed it to disk — N
     * blocking disk writes for one tap. [DownloadService.pauseAll] does
     * not cover this: its handler only targets queued/moving rows, so a
     * still-preparing row (which offers Pause) would keep preparing.
     * Here every row keeps its exact [requestPause] rule (see
     * [pauseAllBatch]), the ledger is stamped once, and only then is
     * each moving row's service job told to stop, as before. Callers
     * run this off the main thread; the stamp still lands before any
     * Resume tap can exist, because a row only offers Resume once it
     * reads PAUSED.
     */
    @Synchronized
    fun requestPauseAll(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val batch = pauseAllBatch(load(), ids)
        if (!batch.changed) return
        if (batch.preparingIds.isNotEmpty()) {
            synchronized(preparingInFlight) {
                preparingInFlight.removeAll(batch.preparingIds.toSet())
            }
        }
        (batch.servicePauseIds + batch.preparingIds)
            .forEach { bumpDriveGeneration(it) }
        persist(batch.updated, durable = true)
        emit(batch.updated)
        batch.servicePauseIds.forEach { DownloadService.pause(context, it) }
    }

    /**
     * Phase 4 (Downloads #5 + APP-05 §3.1): a 404/410 retry must re-resolve
     * the handle first — re-GETting the same redirector URL can only 404
     * again unless the server's bank is refreshed. One user tap = at most
     * one `resolveStream` call; no automatic retry loop, no retry on
     * 429/403. 9 Dec 2026 (re-mint, G2): a re-resolved retry of the SAME
     * handle resumes from the stored byte offset when the fresh descriptor
     * names the same file (same byte count) — it restarts from zero only
     * when the fresh resolve names a different file, because resuming at
     * the old offset into a different file corrupts it.
     *
     * 3 Dec 2026 (Doraemon): a transport stall (`transfer_failed`) is
     * the COPY's failure, not the link's — re-trying the same URL burns
     * all six attempts on a stalled copy. The retry fails over to the
     * next stored copy for this quality instead, and re-resolves the
     * handle on every stall retry (not only on `link_expired`), so a
     * retry can pick a fresh copy. The six-attempt cap bounds the TOTAL
     * attempts across copies: a FAILED/PARTIAL row already at the cap
     * stays failed — there is no seventh try. A USER-PAUSED row may
     * always resume (a pause is not a failed attempt); its count is
     * still clamped, never stored past the cap.
     *
     * DL-7 (7 Dec 2026): the answer is an outcome, not silence — the
     * caller (Downloads screen) says what happened when nothing starts:
     * exhausted, or a resolve that failed. The old Unit return left both
     * with no visible answer and the row sitting unchanged. (Offline is
     * answered by the caller's own check before it calls here.)
     */
    suspend fun requestResume(
        id: String,
        manualRetry: Boolean = false,
    ): DeviceResumeOutcome {
        val row = load().firstOrNull { it.id == id }
            ?: return DeviceResumeOutcome.NotResumable
        // A counted row (PAUSED/PARTIAL/QUEUED/DOWNLOADING) already
        // holds its slot; a FAILED row holds none, so reviving it
        // is a new download and must fit the free limit again —
        // manual retry and automatic re-drive alike.
        if (premiumGate.downloadLocked(
                band = row.band, titleId = row.postId,
                season = row.season.takeIf { it > 0 },
                episode = row.episode.takeIf { it > 0 },
            )
        ) {
            return DeviceResumeOutcome.PremiumLimit
        }
        if (row.state != DeviceDownloadState.FAILED) {
            return requestResumeGated(id, manualRetry)
        }
        // Reviving a FAILED row is a new counted download: claim
        // again with the same persisted idempotency key (server
        // dedupes). A pasted direct row never claims server-side.
        when (premiumGate.claimBeforeEnqueue(
            handle = row.handle,
            band = row.band,
            downloadScope = row.downloadScope(),
            copyId = row.copyId,
            serverClaim = !isDirectDownloadRow(row),
            reclaim = true,
        )) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied -> return DeviceResumeOutcome.PremiumLimit
            ClaimOutcome.Offline -> return DeviceResumeOutcome.Offline
        }
        try {
            val outcome = requestResumeGated(id, manualRetry)
            if (outcome == DeviceResumeOutcome.Started) {
                stampServerClaim(id, row.handle)
            }
            return outcome
        } finally {
            premiumGate.release(row.handle)
        }
    }

        private suspend fun requestResumeGated(
        id: String,
        manualRetry: Boolean = false,
    ): DeviceResumeOutcome {
        val current = load().firstOrNull { it.id == id } ?: return DeviceResumeOutcome.NotResumable
        // A double-tap on Resume while the row is already queued/moving
        // has started nothing new, but it is not a failure either: the
        // download the viewer asked for is running.
        if (current.state == DeviceDownloadState.QUEUED ||
            current.state == DeviceDownloadState.DOWNLOADING
        ) {
            return DeviceResumeOutcome.Started
        }
        if (current.state != DeviceDownloadState.PAUSED &&
            current.state != DeviceDownloadState.FAILED &&
            current.state != DeviceDownloadState.PARTIAL
        ) {
            return DeviceResumeOutcome.NotResumable
        }
        val manualRearm = manualRetryRearmsExhausted(current, manualRetry)
        if ((current.state == DeviceDownloadState.FAILED ||
                current.state == DeviceDownloadState.PARTIAL) &&
            RetryPolicy.isExhausted(current.attempts) &&
            !hasUntriedDownloadWave(current) &&
            !manualRearm
        ) {
            return DeviceResumeOutcome.Exhausted
        }
        // 3714: still preparing — the tap's own pipeline owns this
        // row and will adopt/fail it; a Resume tap here starts
        // nothing new and must not queue the unverified URL.
        if (current.state == DeviceDownloadState.PAUSED &&
            current.pauseKind == DeviceDownloadPauseKind.PREPARING
        ) {
            return DeviceResumeOutcome.Started
        }
        if (isDirectDownloadRow(current)) {
            // F1: a pasted direct row resumes its own address as-is —
            // never a server resolve, redirector rewrite or recipe
            // placeholder for a handle the server never issued. The
            // stored offset and the attempt cap above stand unchanged.
            update(id) {
                if (it.state != DeviceDownloadState.PAUSED &&
                    it.state != DeviceDownloadState.FAILED &&
                    it.state != DeviceDownloadState.PARTIAL
                ) {
                    it
                } else {
                    bumpDriveGeneration(id)
                    it.copy(state = DeviceDownloadState.QUEUED, error = null, errorKind = null, pauseKind = null, attempts = if (manualRearm) 1 else attemptsForResume(it.state, it.attempts), bytesAtLastAttempt = maxOf(it.bytesAtLastAttempt, it.bytesDownloaded))
                }
            }
            if (entity(id)?.state != DeviceDownloadState.QUEUED) {
                return DeviceResumeOutcome.NotResumable
            }
            runCatching { DownloadService.start(context, id) }
            return DeviceResumeOutcome.Started
        }
        if (!current.recipePlanJson.isNullOrBlank()) {
            // Recipe row: service re-mints on phone. Never re-resolve via
            // server redirector (would overwrite placeholder/reset offset).
            // 3956: pause/resume burns no attempt (attemptsForResume).
            // Wave-2: a FAILED copy with no real progress is excluded
            // here too (rows failed before exclusion existed, incl.
            // attempt-6 rows) when another copy remains; the new copy
            // starts a fresh attempt count, bytes restart only when
            // its mint actually wins (service copy-lock).
            val wave = if (manualRearm) null else waveExclusionForResume(current)
            update(id) {
                if (it.state != DeviceDownloadState.PAUSED &&
                    it.state != DeviceDownloadState.FAILED &&
                    it.state != DeviceDownloadState.PARTIAL
                ) {
                    it
                } else {
                    bumpDriveGeneration(id)
                    it.copy(state = DeviceDownloadState.QUEUED, error = null, errorKind = null, pauseKind = null, attempts = if (wave != null || manualRearm) 1 else attemptsForResume(it.state, it.attempts), bytesAtLastAttempt = maxOf(it.bytesAtLastAttempt, it.bytesDownloaded), failedRecipeIds = if (manualRearm) emptyList() else wave?.first ?: it.failedRecipeIds.orEmpty(), failedCopyIds = if (manualRearm) emptyList() else wave?.second ?: it.failedCopyIds.orEmpty())
                }
            }
            if (entity(id)?.state != DeviceDownloadState.QUEUED) {
                return DeviceResumeOutcome.NotResumable
            }
            runCatching { DownloadService.start(context, id) }
            return DeviceResumeOutcome.Started
        }
        if (current.errorKind == DeviceDownloadErrorKind.LINK_EXPIRED ||
            current.errorKind == DeviceDownloadErrorKind.PREPARE_FAILED ||
            current.url.isBlank()
        ) {
            // 9 Dec 2026 (re-mint, G2): the same handle, re-resolved — when
            // the fresh descriptor names the same file, the stored bytes
            // are kept and the download Range-resumes from them instead of
            // restarting from zero. A different file still restarts.
            val started = reResolveAndRequeue(
                id, current.handle, current.backupHandles, current.band,
                keepOffsetWhenSameFile = true,
                resetAttempts = manualRearm,
            )
            return if (started) {
                DeviceResumeOutcome.Started
            } else {
                DeviceResumeOutcome.ResolveFailed
            }
        }
        if (current.errorKind == DeviceDownloadErrorKind.TRANSFER_FAILED) {
            val nextHandle = current.backupHandles.firstOrNull()
            val started = if (nextHandle != null) {
                reResolveAndRequeue(id, nextHandle, current.backupHandles.drop(1), current.band, resetAttempts = manualRearm)
            } else {
                reResolveAndRequeue(id, current.handle, current.backupHandles, current.band, resetAttempts = manualRearm)
            }
            return if (started) DeviceResumeOutcome.Started else DeviceResumeOutcome.ResolveFailed
        }
        // D12/3956: resuming a failed row counts as an attempt; a
        // user pause/resume does not (attemptsForResume).
        update(id) {
            if (it.state != DeviceDownloadState.PAUSED &&
                it.state != DeviceDownloadState.FAILED &&
                it.state != DeviceDownloadState.PARTIAL
            ) {
                it
            } else {
                bumpDriveGeneration(id)
                it.copy(state = DeviceDownloadState.QUEUED, error = null, errorKind = null, pauseKind = null, attempts = if (manualRearm) 1 else attemptsForResume(it.state, it.attempts), bytesAtLastAttempt = maxOf(it.bytesAtLastAttempt, it.bytesDownloaded))
            }
        }
        if (entity(id)?.state != DeviceDownloadState.QUEUED) {
            return DeviceResumeOutcome.NotResumable
        }
        runCatching { DownloadService.start(context, id) }
        return DeviceResumeOutcome.Started
    }

    /**
     * Build the download URL a fresh resolve names for [handle]: the
     * redirector address for the handle, or the decrypting-proxy URL for a
     * Mega AES-CTR copy (detected via the fresh resolve metadata, never by
     * sniffing the URL string). Null when no URL can be built — the base
     * URL is unknown, or the proxy could not start — so the caller leaves
     * the row exactly as it was.
     */
    private suspend fun freshDownloadUrl(handle: String, meta: StreamResponse, qualityLabel: String? = null): String? {
        if (meta.decrypt?.lowercase() == "aes-ctr") {
            // Mega AES-CTR entries take the proxy branch: their URL is a
            // loopback proxy URL, not the redirector.
            return MegaProxyHolder.start(meta)
        }
        val baseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull() ?: return null
        return withVipPass(
            // Same-copy quality carry: enqueue names the picked
            // band in &quality=, a re-resolve must name the same
            // band or the server may serve its default print.
            downloadRedirectUrl(baseUrl, handle, qualityLabel),
            syncAccountRepository.currentVipPass(),
        )
    }

    /**
     * 9 Dec 2026 (re-mint, G2): does the fresh descriptor name the SAME
     * file the row already holds bytes of? The proof is the byte count:
     * the fresh `fileSizeBytes` equals the row's stored `bytesTotal`
     * (both known), on the same handle the row was enqueued for, with a
     * substitution the band check already accepted. A different size is a
     * different file — resuming at the old offset into it would corrupt
     * it — so only an exact match keeps the offset. Size is the only
     * identity the client has (the server serves no hash); same handle +
     * same band + same size is the strongest same-file proof available.
     */
    private fun isSameFileAsRow(meta: StreamResponse, row: DeviceDownloadEntity): Boolean =
        resumeKeepsOffsetForResolve(
            askedHandle = row.handle,
            resolvedStreamId = meta.resolvedStreamId,
            failover = meta.failover,
            freshSizeBytes = meta.fileSizeBytes,
            rowTotalBytes = row.bytesTotal,
        )

    /**
     * Re-mint the row's own handle in place, for a download whose signed
     * URL expired mid-transfer: re-resolve the SAME handle and re-point
     * the row at the fresh URL — without touching the stored byte offset,
     * the state, or the attempt count — so the service's next Range
     * request continues from the bytes already on disk. The caller is the
     * service itself, already driving this id, so this never starts the
     * service and never re-queues: it only swaps the URL under a running
     * download. False when there is nothing worth saving (no bytes yet),
     * when the resolve fails, when the fresh descriptor substitutes a
     * different quality, or when it names a different file (different
     * size) — the caller then keeps the existing failure, which restarts
     * from zero on the next manual resume as before.
     */
    internal suspend fun reMintSameHandle(id: String): Boolean = withContext(Dispatchers.IO) {
        val current = load().firstOrNull { it.id == id } ?: return@withContext false
        if (!current.recipePlanJson.isNullOrBlank()) return@withContext false
        // F1: a direct row has no handle to re-mint — its address is
        // already the file; the service Range-resumes it as-is.
        if (isDirectDownloadRow(current)) return@withContext false
        if (current.bytesDownloaded <= 0L) return@withContext false
        val meta = runCatching { apiProvider.current().resolveStream(current.handle, "0") }.getOrNull()
        if (meta == null || !meta.success || meta.streamId == null) return@withContext false
        if (!meta.substitutionAcceptableFor(current.handle, current.band)) return@withContext false
        if (!isSameFileAsRow(meta, current)) return@withContext false
        val downloadUrl = freshDownloadUrl(current.handle, meta, downloadQualityParam(current.band, current.printLabel)) ?: return@withContext false
        val boundHeaders = meta.headers.ifEmpty { current.httpHeaders }
        update(id) {
            it.copy(
                url = downloadUrl,
                httpHeaders = boundHeaders,
                error = null,
                errorKind = null,
            )
        }
        UrlHeaderRegistry.shared.registerForDownload(id, downloadUrl, boundHeaders)
        true
    }

    /**
     * Re-resolve one handle and re-queue the row against the fresh URL,
     * restarting from zero. Shared by the expired-link retry (the same
     * handle) and the transport-stall failover (the next stored copy).
     * A failed resolve leaves the row FAILED exactly as it was — the row
     * already says so in viewer words. Do not start the service, do not
     * loop. Returns true only when the row re-queued against a fresh URL.
     *
     * Defect C (8 Dec 2026): the refusal below is the band check, not the
     * old strict one — a re-resolve that substitutes a DIFFERENT file is
     * refused, but one that substitutes a same-quality copy of the SAME
     * file (the server's own [StreamResponse.resolvedQuality] equals the
     * row's [DeviceDownloadEntity.band]) is the resume-switch the viewer
     * asked for: the link the row was enqueued for is dead, the same
     * quality still plays. [band] is the row's stored band; null (an old
     * row) keeps the strict rule, because the band it was enqueued for
     * is unknown.
     *
     * 9 Dec 2026 (re-mint, G2): [keepOffsetWhenSameFile] is true only on
     * the expired-link retry, for the SAME handle: when the fresh
     * descriptor names the same file (see [isSameFileAsRow]) the stored
     * byte offset is kept and the re-queued download Range-resumes from
     * it instead of restarting from zero. A different file, a backup
     * handle, or a transport stall still restarts from zero exactly as
     * before — the fresh resolve may name a different file there, and a
     * resume at the old offset into it would corrupt it.
     */
    private suspend fun reResolveAndRequeue(
        id: String,
        handle: String,
        remainingBackups: List<String>,
        band: String? = null,
        keepOffsetWhenSameFile: Boolean = false,
        resetAttempts: Boolean = false,
    ): Boolean {
        // Cancel/pause/remove during the resolve below must win:
        // each bumps the drive generation, and a removed row is
        // gone — re-checked after the await, before any delete,
        // re-queue or service start can resurrect it.
        val generationAtStart = driveGeneration(id)
        val current = load().firstOrNull { it.id == id }
        // F1 defense: a direct row never re-resolves (requestResume
        // already re-queues it above; no other caller may rewrite it).
        if (current != null && isDirectDownloadRow(current)) return false
        val meta = runCatching { apiProvider.current().resolveStream(handle, "0") }.getOrNull()
        if (meta == null || !meta.success || meta.streamId == null) {
            return false
        }
        // Defect C (8 Dec 2026): the same refusal as enqueue (inventory
        // 1-2), judged by the row's band — a same-quality substitution
        // re-queues, a different-quality one leaves the row FAILED
        // exactly as it was. The download URL is built from the asked
        // handle either way: the server substitutes again at serve time.
        if (!meta.substitutionAcceptableFor(handle, band)) {
            return false
        }
        // 3714: a prepare-failed row was never verified as a file —
        // its retry must not queue a playlist/page as a device file.
        // (An HLS-file row's playlist is exactly what it should get.)
        if (current?.hlsFile != true && videoMime(meta.mimeType, meta.kind) == null) {
            return false
        }
        val downloadUrl = freshDownloadUrl(handle, meta, downloadQualityParam(band ?: current?.band, current?.printLabel)) ?: return false
        val stillResumable = load().firstOrNull { it.id == id }
        if (stillResumable == null ||
            driveGeneration(id) != generationAtStart ||
            (stillResumable.state != DeviceDownloadState.PAUSED &&
                stillResumable.state != DeviceDownloadState.FAILED &&
                stillResumable.state != DeviceDownloadState.PARTIAL)
        ) {
            return false
        }
        // Restart from zero, unless this is the same-handle expiry retry
        // and the fresh resolve names the same file: then the offset is
        // kept and the download resumes from it. resetResume also clears
        // the segment journal, whose ranges describe bytes of a download
        // that no longer exists — skipped only when the file is provably
        // the same, so the journal's ranges still describe it.
        val keepOffset = keepOffsetWhenSameFile && current != null &&
            handle == current.handle && isSameFileAsRow(meta, current)
        if (!keepOffset) {
            // Lane 6 copy-lock: a restart on a (possibly) different
            // copy must not inherit the old copy's identity, headers,
            // host label, output file or sidecars. The old partial
            // is deleted, not left for the new drive to append to
            // or paint as its own; identity clears with the bytes.
            current?.let { deleteOutput(it) }
            resetResume(id, clearCopyIdentity = true)
        }
        // Fresh resolve headers are this copy's identity now;
        // keeping the old row headers on a restart would send
        // the previous copy's Referer or Cookie to the new file.
        val boundHeaders = meta.headers.ifEmpty {
            if (keepOffset) current?.httpHeaders.orEmpty() else emptyMap()
        }
        update(id) {
            if (it.state != DeviceDownloadState.PAUSED &&
                it.state != DeviceDownloadState.FAILED &&
                it.state != DeviceDownloadState.PARTIAL
            ) {
                it
            } else {
                bumpDriveGeneration(id)
                it.copy(
                url = downloadUrl,
                handle = handle,
                // A kept-offset same file keeps its validator; a
                // restart names a possibly different file, so the
                // old validator must not guard the new bytes.
                httpEtag = if (keepOffset) it.httpEtag else null,
                httpLastModified = if (keepOffset) it.httpLastModified else null,
                backupHandles = remainingBackups,
                state = DeviceDownloadState.QUEUED,
                // HLS-to-file (9 Dec 2026): the resolve's file_size_bytes is the PLAYLIST's
                // size (~1 KB), not the title's — applying it here would paint "1 KB" on
                // a gigabyte download and clamp progress to 100%. An HLS-file row keeps
                // an unknown total until the service re-parses the playlist. Lane 6:
                // only a kept-offset same file keeps its old total; a restart's
                // total is the new copy's, or unknown — never the old copy's.
                bytesTotal = if (it.hlsFile) {
                    if (keepOffset) it.bytesTotal.takeIf { total -> total > 0L } ?: 0L else 0L
                } else if (keepOffset) {
                    meta.fileSizeBytes?.takeIf { size -> size > 0 } ?: it.bytesTotal
                } else {
                    meta.fileSizeBytes?.takeIf { size -> size > 0 } ?: 0L
                },
                totalFrozen = !it.hlsFile && (meta.fileSizeBytes ?: 0L) > 0L,
                totalApprox = keepOffset && it.hlsFile && it.bytesTotal > 0L,
                copyId = if (keepOffset) it.copyId else null,
                recipeId = if (keepOffset) it.recipeId else null,
                exactTotalBytes = if (keepOffset) {
                    it.exactTotalBytes
                } else if (!it.hlsFile) {
                    meta.fileSizeBytes?.takeIf { size -> size > 0 }
                } else {
                    null
                },
                httpHeaders = boundHeaders,
                hostName = if (keepOffset) it.hostName else null,
                localUri = if (keepOffset) it.localUri else null,
                sidecarFileNames = if (keepOffset) it.sidecarFileNames else emptyList(),
                sidecarUris = if (keepOffset) it.sidecarUris else emptyList(),
                renameWarning = if (keepOffset) it.renameWarning else null,
                error = null,
                errorKind = null,
                pauseKind = null,
                // D12: a re-resolved retry is a fresh start — and a counted one.
                attempts = if (resetAttempts) 1 else RetryPolicy.nextAttempt(it.attempts),
                bytesAtLastAttempt = maxOf(
                    it.bytesAtLastAttempt,
                    current?.bytesDownloaded ?: 0L,
                    it.bytesDownloaded,
                ),
                )
            }
        }
        if (entity(id)?.state != DeviceDownloadState.QUEUED) return false
        UrlHeaderRegistry.shared.registerForDownload(id, downloadUrl, boundHeaders)
        runCatching { DownloadService.start(context, id) }
        return true
    }

    /**
     * Lane 3 (7 Dec 2026): the resume-time trigger for the switch below.
     * A resume with bytes and no journal never runs a segmented attempt,
     * so the fallback that used to call [switchToResumableBackup] never
     * fires — the row restarts from zero on a copy that ignores Range.
     * Resolve the CURRENT copy once: a copy that resolves resumable
     * stands (the single path will Range-continue from the same bytes),
     * and one that cannot be resolved at all is left alone — the single
     * path restarts honestly from zero instead of switching on a guess.
     * Only a copy PROVEN non-resumable yields to a resumable runner-up.
     * True when the row was switched; false when nothing changed.
     */
    internal suspend fun switchIfCurrentNotResumable(id: String): Boolean = withContext(Dispatchers.IO) {
        val entry = load().firstOrNull { it.id == id } ?: return@withContext false
        if (!entry.recipePlanJson.isNullOrBlank()) return@withContext false
        // F1: a direct row has no runner-up copy to switch to.
        if (isDirectDownloadRow(entry)) return@withContext false
        if (entry.backupHandles.isEmpty() || entry.bytesDownloaded <= 0L) return@withContext false
        val current = runCatching { apiProvider.current().resolveStream(entry.handle, "0") }.getOrNull()
        if (current == null || !current.success) return@withContext false
        if (current.resumable == true) return@withContext false
        switchToResumableBackup(id)
    }

    /**
     * 7 Dec 2026 (build 2817): a resume against a copy whose upstream
     * ignores Range restarts from zero — the probe says so, and the single
     * connection then gets a 200 to its own Range request. When the row
     * still has runner-ups, switch it to the first one whose descriptor
     * says resumable (the server's own Range measurement, proven to agree
     * with a live Range probe) and restart on that copy, from zero on the
     * new file but resumable thereafter. Unlike [reResolveAndRequeue] this
     * does NOT start the service: the caller is the service itself, already
     * driving this id, and it re-runs the download inline. The switch
     * consumes the winning backup, so repeated switches terminate.
     */
    internal suspend fun switchToResumableBackup(id: String): Boolean = withContext(Dispatchers.IO) {
        val entry = load().firstOrNull { it.id == id } ?: return@withContext false
        // Lane 6: a recipe row re-mints from its plan under the
        // pinned copy — switching its handle here would leave the
        // plan naming the old copy under the new handle. The
        // resume trigger already refuses recipe rows; the direct
        // fallback call must too.
        if (!entry.recipePlanJson.isNullOrBlank()) return@withContext false
        // F1: a direct row never fails over to a catalog copy.
        if (isDirectDownloadRow(entry)) return@withContext false
        if (entry.backupHandles.isEmpty()) return@withContext false
        val baseUrl = runCatching { apiProvider.currentBaseUrl() }.getOrNull() ?: return@withContext false
        for ((index, backup) in entry.backupHandles.take(MAX_SWITCH_BACKUP_TRIES).withIndex()) {
            val meta = runCatching { apiProvider.current().resolveStream(backup, "0") }.getOrNull()
            if (meta == null || !meta.success || meta.streamId == null) continue
            // Defect C (8 Dec 2026): the same band check as enqueue — a
            // backup whose resolve substitutes a same-quality copy is the
            // resume-switch the viewer asked for, so it stands; one that
            // substitutes a different quality is skipped, never switched
            // to. A row with no stored band (enqueued before the field
            // existed) keeps the strict rule: any substitution is refused.
            if (!meta.substitutionAcceptableFor(backup, entry.band)) continue
            if (meta.resumable != true) continue
            if (videoMime(meta.mimeType, meta.kind) == null) continue
            // A Mega ciphertext copy needs its own decrypting proxy, which
            // is per-process; a switch must not hijack it mid-download.
            if (meta.decrypt?.lowercase() == "aes-ctr") continue
            val downloadUrl = withVipPass(
                downloadRedirectUrl(baseUrl, backup, entry.band),
                syncAccountRepository.currentVipPass(),
            )
            // Restart from zero on the new copy: the fresh resolve may name
            // a different file, and resetResume clears the segment journal,
            // whose ranges describe bytes of a download that no longer exists.
            // The old copy rides along last — a download that completes beats none.
            // Lane 6 copy-lock: the old partial, identity, headers, host
            // label and sidecars die with the old copy — the new copy's
            // bytes must never be journaled/painted as the old copy's.
            deleteOutput(entry)
            resetResume(id, clearCopyIdentity = true)
            update(id) {
                it.copy(
                    url = downloadUrl,
                    handle = backup,
                    backupHandles = entry.backupHandles.drop(index + 1) + entry.handle,
                    state = DeviceDownloadState.QUEUED,
                    // A different copy is a different file: its proven
                    // size replaces the total; no proven size = unknown,
                    // never the old copy's total under a new file.
                    bytesTotal = meta.fileSizeBytes?.takeIf { size -> size > 0 } ?: 0L,
                    totalFrozen = (meta.fileSizeBytes ?: 0L) > 0L,
                    totalApprox = false,
                    copyId = null,
                    recipeId = null,
                    exactTotalBytes = meta.fileSizeBytes?.takeIf { size -> size > 0 },
                    httpHeaders = meta.headers,
                    hostName = null,
                    localUri = null,
                    sidecarFileNames = emptyList(),
                    sidecarUris = emptyList(),
                    renameWarning = null,
                    error = null,
                    errorKind = null,
                    httpEtag = null,
                    httpLastModified = null,
                    attempts = RetryPolicy.nextAttempt(it.attempts),
                    bytesAtLastAttempt = maxOf(
                        it.bytesAtLastAttempt, entry.bytesDownloaded, it.bytesDownloaded,
                    ),
                )
            }
            UrlHeaderRegistry.shared.registerForDownload(id, downloadUrl, meta.headers)
            return@withContext true
        }
        false
    }

    @Synchronized
    fun requestRemove(id: String) {
        val current = load().firstOrNull { it.id == id } ?: return
        // Lane 5: snapshot before any delete path runs, so Undo can
        // re-queue this exact copy (see undoRemove).
        lastRemovedEntity = current
        // A preparing row's tap pipeline loses its in-flight claim
        // at once (its adoption already refuses a gone row); a
        // cancel is never a pause, so nothing here stamps PAUSED.
        synchronized(preparingInFlight) { preparingInFlight.remove(id) }
        // PARTIAL is stopped, not writing: delete directly instead of
        // depending on the service starting to cancel a job that is not
        // running (a refused service start left the row undeletable).
        if (current.state == DeviceDownloadState.READY ||
            current.state == DeviceDownloadState.FAILED ||
            current.state == DeviceDownloadState.PAUSED ||
            current.state == DeviceDownloadState.PARTIAL
        ) {
            deleteOutput(current)
            removeEntry(id)
            // This path never started the service, so it must clear
            // the notices itself: the paused summary, detached
            // foreground notice, failed notice and tap-to-resume
            // notice otherwise keep offering Resume for the
            // cancelled download (Detail/Downloads already agree
            // the row is gone through the ledger flow).
            DownloadService.refreshNotificationsAfterRemove(
                context, downloads.value,
            )
        } else {
            // An active writer must close its stream before the file
            // is deleted, so the service joins then deletes. Refuse
            // the dying drive's late marks from this moment, and if
            // the system refuses the service start the row must not
            // stay undeletable behind a live-looking notice: fall
            // back to the direct delete, exactly like PARTIAL.
            bumpDriveGeneration(id)
            if (!DownloadService.cancel(context, id)) {
                deleteOutput(current)
                removeEntry(id)
                DownloadService.refreshNotificationsAfterRemove(
                    context, downloads.value,
                )
            }
        }
    }

    /**
     * Lane 5 delete-undo: the last row [requestRemove] took, kept in
     * memory so Undo can re-queue the SAME copy (handle + recipe plan
     * + pinned copyId) under a fresh id. A fresh id can never race
     * the old row's async service cancel/delete, which owns the old
     * id's temp file and journal. Bytes are gone — Undo re-downloads,
     * it never pretends the file survived.
     */
    @Volatile
    private var lastRemovedEntity: DeviceDownloadEntity? = null

    /** Snapshot a row about to be removed, before the row hides. */
    internal fun snapshotRemoved(id: String) {
        entity(id)?.let { lastRemovedEntity = it }
    }

    /** True when [undoRemove] has a removed row to re-queue. */
    internal fun canUndoRemove(): Boolean =
        lastRemovedEntity?.let { undoneDownloadEntity(it, "probe", 0L) != null } == true

    /**
     * Re-queue the last removed download as a fresh QUEUED row for
     * the same copy and start the service. Returns its title, or
     * null when there is nothing restorable (no handle and no recipe
     * plan — re-queueing that would be a dead row).
     */
    internal suspend fun undoRemove(): String? {
        val removed = lastRemovedEntity ?: return null
        // Undo is a new download: the quality/episode lock applies
        // like every other door, not only the free-count claim.
        if (premiumGate.downloadLocked(
                band = removed.band, titleId = removed.postId,
                season = removed.season.takeIf { it > 0 },
                episode = removed.episode.takeIf { it > 0 },
            )
        ) return null
        // Undo re-downloads from scratch: it is a new download and
        // must fit the free limit again (delete, fill the slots,
        // undo was a bypass) — server claim included, same
        // idempotency key. Snapshot stays, so Undo can succeed
        // after another download is deleted / back online.
        when (premiumGate.claimBeforeEnqueue(
            handle = removed.handle,
            band = removed.band,
            downloadScope = removed.downloadScope(),
            copyId = removed.copyId,
            serverClaim = !isDirectDownloadRow(removed),
            reclaim = true,
        )) {
            is ClaimOutcome.Proceed -> Unit
            ClaimOutcome.Denied, ClaimOutcome.Offline -> return null
        }
        try {
            val restored = undoneDownloadEntity(
                removed,
                java.util.UUID.randomUUID().toString(),
                System.currentTimeMillis(),
            ) ?: return null
            synchronized(this) {
                lastRemovedEntity = null
                val entries = load() + restored
                persist(entries, durable = true)
                emit(entries)
            }
            stampServerClaim(restored.id, removed.handle)
            runCatching { DownloadService.start(context, restored.id) }
            return restored.title
        } finally {
            premiumGate.release(removed.handle)
        }
    }

    /** One full READY reconcile at a time; see [reconcileReadyFiles]. */
    private val readyReconcileRunning = AtomicBoolean(false)

    /**
     * Lane 5 offline-play truth: a READY row whose file was deleted
     * outside the app (file manager, storage cleanup) used to keep
     * painting "Downloaded" with no Play and a dead card tap — and
     * no Retry, because READY cannot resume. Reconcile proves the
     * file still opens; a provably missing file becomes FAILED at
     * zero bytes with attempts reset (not the viewer's fault), so
     * Retry re-downloads the same copy. An unprovable URI (unknown
     * scheme, permission refusal) is trusted, never condemned.
     * Returns how many rows were corrected. Call off the main thread.
     * Detail (30 Dec 2026) reconciles on open too, not only the
     * Downloads tab — a deleted file must stop painting
     * "Downloaded" on the title page. Concurrent calls collapse
     * into the one already running; its corrections reach every
     * collector through the downloads flow either way.
     */
    internal fun reconcileReadyFiles(): Int {
        if (!readyReconcileRunning.compareAndSet(false, true)) return 0
        try {
            runCatching { migrateLegacyMergedHlsDownloads() }
            var corrected = 0
            for (entry in load().filter { it.state == DeviceDownloadState.READY }) {
                if (reconcileReadyEntry(entry)) corrected++
            }
            return corrected
        } finally {
            readyReconcileRunning.set(false)
        }
    }

    /**
     * One READY row's reconcile: true when its file is provably
     * gone and the row was corrected to FAILED (see
     * [reconcileReadyFiles] for the correction shape).
     */
    private fun reconcileReadyEntry(entry: DeviceDownloadEntity): Boolean {
        val exists = readyFileExists(entry.localUri)
            ?.let { it && packageFilesComplete(entry) }
        if (!readyFileMissing(entry.state, entry.localUri, exists)) return false
        clearSegmentJournal(entry.id)
        clearHlsFileCheckpoint(entry.id)
        update(entry.id) {
            if (it.state != DeviceDownloadState.READY) it else it.copy(
                state = DeviceDownloadState.FAILED,
                bytesDownloaded = 0L,
                reusedBytes = 0L,
                localUri = null,
                sidecarUris = emptyList(),
                attempts = 0,
                bytesAtLastAttempt = 0L,
                error = "The saved file is missing on this phone.",
                errorKind = DeviceDownloadErrorKind.FILE_MISSING,
                pauseKind = null,
            )
        }
        return true
    }

    /**
     * Local-play tap guard (30 Dec 2026): prove the one file a
     * "Downloaded" tap is about to play still exists, correcting
     * its row to FAILED when it is provably gone — the tap then
     * falls through to the online/download path instead of
     * opening a dead file. True only when provably missing; an
     * existing or unprovable URI, or no READY row naming it,
     * answers false and the local play proceeds as before.
     */
    internal fun reconcileReadyLocalUri(localUri: String): Boolean {
        val clean = localUri.trim().takeIf { it.isNotEmpty() } ?: return false
        val entry = load().firstOrNull {
            it.state == DeviceDownloadState.READY && it.localUri == clean
        } ?: return false
        return reconcileReadyEntry(entry)
    }

    /** True/false when provable, null when the URI cannot be judged. */
    private fun readyFileExists(localUri: String?): Boolean? {
        val raw = localUri?.takeIf { it.isNotBlank() } ?: return false
        val uri = runCatching { android.net.Uri.parse(raw) }.getOrNull() ?: return null
        return when (uri.scheme?.lowercase()) {
            // Team5 offline: existence alone is not offline truth —
            // a zero-length file (storage cleanup truncating in
            // place, a failed restore) painted "Ready offline"
            // and local Play died on an empty extractor. A
            // provable zero length is provably gone; an
            // unmeasurable length stays trusted.
            "file" -> uri.path?.let {
                val file = java.io.File(it)
                if (!file.exists()) false
                else readyFileLengthPresent(file.length())
            }
            "content" -> try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                    readyFileLengthPresent(fd.statSize)
                } ?: false
            } catch (_: java.io.FileNotFoundException) {
                false
            } catch (_: SecurityException) {
                null
            } catch (_: Exception) {
                null
            }
            else -> null
        }
    }

    internal fun entity(id: String): DeviceDownloadEntity? {
        val row = load().firstOrNull { it.id == id } ?: return null
        // VIP pass rides in memory only, never the persisted
        // ledger: re-add the live pass at service read time.
        val pass = syncAccountRepository.cachedVipPassSync()
        return if (pass != null && !row.localOnly) {
            row.copy(url = withVipPass(stripBearerParams(row.url), pass))
        } else row
    }

    /**
     * Probe-proven exact total (recipe progressive rows enqueue with
     * an approximate/unknown total, totalFrozen=false, which used to
     * bar the segmented path forever). Adopting the transport-proven
     * total freezes it so segmented ranges can plan against truth.
     * A frozen exact total is never overwritten by a probe.
     */
    @Synchronized
    internal fun adoptProvenTotal(id: String, total: Long): Boolean {
        if (total <= 0L) return false
        val current = load().firstOrNull { it.id == id } ?: return false
        // 3956: at zero bytes a frozen descriptor total the transport
        // contradicts is a wrong server label — adopt the proven
        // total before bytes move (no mid-download jump, no burned
        // attempt). With bytes on disk the frozen total is identity
        // proof and is never overwritten by a probe.
        if (current.totalFrozen && current.bytesTotal > 0L &&
            current.bytesDownloaded > 0L
        ) {
            return current.bytesTotal == total
        }
        update(id) {
            it.copy(
                bytesTotal = total, totalFrozen = true, totalApprox = false,
                exactTotalBytes = total,
            )
        }
        return true
    }

    /**
     * Sidecars for a local file URI, straight from the ledger — the
     * player resolves them by URI at load time instead of depending
     * on whichever screen happened to stage them first.
     */
    internal fun sidecarsForLocalUri(localUri: String?): Pair<List<String>, List<String>> {
        if (localUri.isNullOrBlank()) return emptyList<String>() to emptyList()
        val row = load().firstOrNull {
            it.state == DeviceDownloadState.READY && it.localUri == localUri
        } ?: return emptyList<String>() to emptyList()
        return row.sidecarFileNames.orEmpty() to row.sidecarUris.orEmpty()
    }

    /** Batch D: the ledger row a local URI belongs to, READY
     *  first, so local playback carries the row identity
     *  (band/copy/tracks/scope) instead of a bare file. */
    internal fun downloadForLocalUri(localUri: String?): DeviceDownload? {
        val clean = localUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val rows = load().filter { it.localUri == clean }
        return (rows.firstOrNull { it.state == DeviceDownloadState.READY }
            ?: rows.firstOrNull())?.toUi()
    }

    @Synchronized
    internal fun markRunning(
        id: String,
        downloaded: Long,
        total: Long,
        totalExact: Boolean = false,
        generation: Long? = null,
    ) {
        if (!isCurrentGeneration(id, generation)) return
        updateInMemory(id) {
            if (it.state == DeviceDownloadState.PAUSED ||
                it.state == DeviceDownloadState.FAILED ||
                it.state == DeviceDownloadState.READY
            ) {
                it
            } else {
                val exact = totalExact || !it.hlsFile
                val effective = durableDownloadedBytes(it.bytesDownloaded, downloaded)
                val newTotal = frozenDownloadTotal(
                    it.bytesTotal, total, effective, it.totalFrozen,
                    reportedExact = exact,
                )
                // Exact once the painted total IS the proven total;
                // an approximate total above a proven one stays ≈
                // (never shrinks) until completion stamps actual.
                val nowExact = newTotal > 0L &&
                    (it.totalFrozen && newTotal == it.bytesTotal ||
                        exact && newTotal == total)
                // 3926: overflow-adopted total freezes too (approx or
                // exact) — one denominator for the whole download.
                val overflowAdopted = it.bytesTotal > 0L &&
                    effective > it.bytesTotal && newTotal != it.bytesTotal
                it.copy(
                    state = DeviceDownloadState.DOWNLOADING,
                    bytesDownloaded = effective,
                    bytesTotal = newTotal,
                    totalFrozen = nowExact || overflowAdopted || it.totalFrozen,
                    totalApprox = newTotal > 0L && !nowExact,
                )
            }
        }
        entity(id)?.takeIf { it.state == DeviceDownloadState.DOWNLOADING }
            ?.let { reportClaim(it, "downloading") }
    }

    @Synchronized
    internal fun markProgress(
        id: String,
        downloaded: Long,
        total: Long,
        totalExact: Boolean = false,
        generation: Long? = null,
    ) {
        if (!isCurrentGeneration(id, generation)) return
        // One row lookup per tick, shared by every derivation below.
        val row = entity(id)
        // Monotonic ledger: a stale/in-flight recount never
        // regresses the row (see durableDownloadedBytes).
        val effectiveDownloaded = durableDownloadedBytes(
            row?.bytesDownloaded ?: 0L, downloaded,
        )
        // Rolling speed over the last five progress ticks (~250 ms apart):
        // the Downloads row and the notification read the same rate, and a
        // stalled transfer reads as "calculating" instead of a frozen ETA.
        // Computed before markRunning emits, so the row never lags a tick.
        val samples = speedSamples.computeIfAbsent(id) { ArrayDeque() }
        val speed = synchronized(samples) {
            samples.addLast(effectiveDownloaded to SystemClock.elapsedRealtime())
            val cutoff = SystemClock.elapsedRealtime() - 15_000L
            while (samples.size > 2 && samples.first().second < cutoff) {
                samples.removeFirst()
            }
            DownloadSpeed.estimateBytesPerSec(samples.toList())
        }
        // 3872: ETA denominator = frozen painted total, never raw tick.
        val frozenTotal = row?.let {
            frozenDownloadTotal(
                it.bytesTotal, total, effectiveDownloaded, it.totalFrozen,
                reportedExact = totalExact || !it.hlsFile,
            )
        } ?: total
        // APK4673: bytes complete = Finishing (sync/probe/rename),
        // never a live speed/ETA painting a stuck 99%.
        liveRates[id] = if (frozenTotal > 0L && effectiveDownloaded >= frozenTotal) {
            0L to null
        } else {
            speed to DownloadSpeed.etaSeconds(
                frozenTotal.takeIf { it > 0 }, effectiveDownloaded, speed,
            )
        }
        // D11: the stall clock — the last instant this download's byte count
        // actually moved. A tick that arrives with the same count does not
        // reset it; only real movement does.
        val nowMs = System.currentTimeMillis()
        val prev = lastBytesChange[id]
        if (prev == null || prev.first != effectiveDownloaded) {
            lastBytesChange[id] = effectiveDownloaded to nowMs
        }
        markRunning(id, effectiveDownloaded, total, totalExact, generation)
        // Shared flush throttle (30 Dec 2026): this used to be
        // per-download, so N moving downloads each re-serialized
        // and re-wrote the WHOLE ledger about once a second. One
        // flush is a whole-ledger snapshot carrying every row's
        // latest progress, so one per interval total keeps the
        // same ~1 s staleness bound for every row. Pause /
        // complete / fail never ride this throttle — they persist
        // durably through update() before the UI hears about them.
        if (progressFlushThrottle.tryAcquire(SystemClock.elapsedRealtime())) {
            persist(currentEntities())
        }
    }

    /** Drop a download's live rate when it stops moving, so a stale speed never shows. */
    @Synchronized
    private fun dropLiveRate(id: String) {
        speedSamples.remove(id)
        liveRates.remove(id)
        lastBytesChange.remove(id)
    }

    /**
     * Screenshot pass 2 (30 Nov 2026): a pause carries its cause. [pauseKind]
     * names it when the caller knows it (the ACTION_PAUSE handler passes
     * [DeviceDownloadPauseKind.USER]); null means the job died on its own —
     * a cancellation the user never tapped — except that a row the user
     * already paused keeps USER: the pause handler stamps USER and then
     * cancels the job, and the cancelled job's own catch runs this same
     * function a moment later. A catch that overwrote USER with STOPPED
     * would lie about a tap the viewer made.
     */
    @Synchronized
    internal fun markPaused(
        id: String,
        downloaded: Long,
        pauseKind: String? = null,
        generation: Long? = null,
    ) {
        // Pause-stamp exception (see pauseStampAllowsWrite): the
        // cancelled drive's exact byte count lands while the row
        // is PAUSED, even though the pause handler already bumped
        // its generation; every other stale stamp is refused.
        val row = entity(id)
        if (!pauseStampAllowsWrite(
                driveGenerations[id] ?: 0L, generation,
                row?.state, row?.pauseKind,
            )
        ) return
        dropLiveRate(id)
        update(id) {
            // A late cancellation catch must not un-finish or un-fail a row.
            if (it.state == DeviceDownloadState.READY || it.state == DeviceDownloadState.FAILED) it
            else it.copy(
                state = DeviceDownloadState.PAUSED,
                bytesDownloaded = durableDownloadedBytes(it.bytesDownloaded, downloaded),
                error = null,
                errorKind = null,
                pauseKind = pauseKind
                    ?: it.pauseKind?.takeIf { it == DeviceDownloadPauseKind.USER }
                    ?: DeviceDownloadPauseKind.STOPPED,
            )
        }
        entity(id)?.takeIf { it.state == DeviceDownloadState.PAUSED }
            ?.let { reportClaim(it, "paused") }
    }

    @Synchronized
    internal fun markFailed(
        id: String,
        downloaded: Long,
        total: Long,
        reason: String = "Download stopped before it finished.",
        errorKind: String? = null,
        generation: Long? = null,
    ) {
        if (!isCurrentGeneration(id, generation)) return
        dropLiveRate(id)
        update(id) {
            // 3 Dec 2026 (Doraemon): a failure racing a user pause must
            // not overwrite PAUSED with FAILED — the viewer asked for a
            // pause, and the row must stay paused. A pause is a decision,
            // not a state a racing socket error gets to undo; only a
            // resume (which re-queues the row first) may leave PAUSED.
            if (it.state == DeviceDownloadState.PAUSED) it
            else it.copy(
                state = DeviceDownloadState.FAILED,
                bytesDownloaded = durableDownloadedBytes(it.bytesDownloaded, downloaded),
                bytesTotal = frozenDownloadTotal(
                    it.bytesTotal, total, downloaded, it.totalFrozen,
                ),
                // 3956: real progress this drive resets the
                // consecutive-failure cap (attemptsAfterFailure).
                attempts = attemptsAfterFailure(
                    it.attempts, it.bytesAtLastAttempt, durableDownloadedBytes(it.bytesDownloaded, downloaded),
                ),
                bytesAtLastAttempt = maxOf(it.bytesAtLastAttempt, it.bytesDownloaded, downloaded),
                error = reason,
                errorKind = errorKind,
                // Wave-2: this copy failed with no real progress and
                // another copy exists — exclude it so Resume mints
                // the next copy, never this one to attempt 6.
                failedRecipeIds = failedWaveIds(it, errorKind, durableDownloadedBytes(it.bytesDownloaded, downloaded)).first,
                failedCopyIds = failedWaveIds(it, errorKind, durableDownloadedBytes(it.bytesDownloaded, downloaded)).second,
            )
        }
        entity(id)?.takeIf { it.state == DeviceDownloadState.FAILED }
            ?.let { reportClaim(it, "failed") }
    }

    /**
     * R3: a download that ended with some segments done and some missing.
     * The bytes and the segment journal stay exactly where they are — a
     * Resume retries only the missing segments — and the file is NEVER
     * marked READY. The reason names how many parts are missing, so the row
     * can say it instead of hiding it.
     */
    @Synchronized
    internal fun markPartial(
        id: String,
        downloaded: Long,
        total: Long,
        reason: String,
        errorKind: String? = null,
        generation: Long? = null,
    ) {
        if (!isCurrentGeneration(id, generation)) return
        dropLiveRate(id)
        update(id) {
            // Same race rule as markFailed: a user pause (or a landed
            // file) is never overwritten by a late partial verdict.
            if (it.state == DeviceDownloadState.PAUSED || it.state == DeviceDownloadState.READY) it
            else it.copy(
                state = DeviceDownloadState.PARTIAL,
                bytesDownloaded = durableDownloadedBytes(it.bytesDownloaded, downloaded),
                bytesTotal = frozenDownloadTotal(
                    it.bytesTotal, total, downloaded, it.totalFrozen,
                ),
                attempts = attemptsAfterFailure(
                    it.attempts, it.bytesAtLastAttempt, durableDownloadedBytes(it.bytesDownloaded, downloaded),
                ),
                bytesAtLastAttempt = maxOf(it.bytesAtLastAttempt, it.bytesDownloaded, downloaded),
                error = reason,
                errorKind = errorKind,
                failedRecipeIds = failedWaveIds(it, errorKind, durableDownloadedBytes(it.bytesDownloaded, downloaded)).first,
                failedCopyIds = failedWaveIds(it, errorKind, durableDownloadedBytes(it.bytesDownloaded, downloaded)).second,
            )
        }
    }

    /**
     * Persist a segment journal (R3) — the resume proof for one
     * download id. [durable] commits synchronously: identity-bearing
     * saves (fresh plan, seeded ranges, pause/partial/complete) must
     * survive a kill before any byte they claim is trusted; rolling
     * progress ticks stay async because a lost tick only re-fetches
     * the synced tail it had not yet claimed.
     */
    internal fun saveSegmentJournal(
        id: String,
        journal: SegmentJournal,
        durable: Boolean = false,
        generation: Long? = null,
    ) {
        // A stale drive must not overwrite the resumed drive's
        // journal, and a cancelled download's late save must not
        // resurrect a journal for a row that no longer exists.
        if (!isCurrentGeneration(id, generation)) return
        if (entity(id) == null) return
        val edit = prefs.edit().putString(KEY_SEGMENTS + id, journal.encode())
        // Honour [durable] (30 Dec 2026): the rolling tick fires
        // every 250 ms and commit() rewrites + fsyncs the WHOLE
        // prefs file (ledger + every journal) on the download
        // thread — that stall is the hang. A lost rolling tick is
        // safe: it only ever claims ranges already written, so
        // losing it claims LESS and resume re-fetches the tail,
        // never splices. Identity/pause/partial/complete/fail
        // saves pass durable=true and still commit immediately.
        if (durable) edit.commit() else edit.apply()
    }

    /** The stored segment journal for one download id, or null when absent or corrupt. */
    internal fun loadSegmentJournal(id: String): SegmentJournal? =
        SegmentJournal.decode(prefs.getString(KEY_SEGMENTS + id, null))

    /** Drop a segment journal — the download finished, failed hard, or was removed. */
    internal fun clearSegmentJournal(
        id: String,
        durable: Boolean = false,
        generation: Long? = null,
    ) {
        if (!isCurrentGeneration(id, generation)) return
        val edit = prefs.edit().remove(KEY_SEGMENTS + id)
        // Always commit (lane 5): a lost journal/checkpoint
        // apply() can splice or re-download after power loss.
        edit.commit()
    }

    // Persist the validator identity for this row under the
    // no-launder rule: adoption only at zero ledger bytes, or
    // complementing a known validator that does not conflict.
    // Returns true when the row now carries the merged value.
    @Synchronized
    internal fun recordValidator(
        id: String,
        fresh: HttpValidator?,
        generation: Long? = null,
    ): Boolean {
        if (fresh == null || fresh.isEmpty()) return false
        if (!isCurrentGeneration(id, generation)) return false
        val current = entity(id) ?: return false
        val merged = mergedHttpValidator(
            current.httpValidator(), fresh, current.bytesDownloaded,
        ) ?: return false
        if (merged == current.httpValidator()) return true
        update(id) {
            it.copy(httpEtag = merged.etag, httpLastModified = merged.lastModified)
        }
        return true
    }

    /**
     * HLS-to-file (9 Dec 2026): persist the playlist-signature resume proof for one
     * download id — the signature + next segment + bytes (see [HlsFileCheckpoint]).
     * The service saves it after every segment, so a pause, kill, or reboot resumes
     * from the next un-fetched segment, never from zero.
     */
    internal fun saveHlsFileCheckpoint(
        id: String,
        checkpoint: HlsFileCheckpoint,
        durable: Boolean = false,
    ) {
        // Same rule as the segment journal (30 Dec 2026): the
        // per-segment rolling save is apply() — commit() per
        // segment rewrote + fsynced the whole prefs file on the
        // download thread. The checkpoint only claims segments
        // already appended, so a lost rolling save resumes from
        // the older checkpoint and re-fetches, never splices
        // (resume also judges checkpoint bytes against the file /
        // segment files on disk). Drive end calls
        // [flushHlsFileCheckpoint] so pause/complete/fail still
        // land durably at once.
        val edit = prefs.edit().putString(KEY_HLS_FILE + id, checkpoint.encode())
        if (durable) edit.commit() else edit.apply()
    }

    /**
     * Make the stored HLS checkpoint durable NOW (drive end:
     * pause, complete, fail, partial). Re-commits the current
     * value so any rolling apply() still queued is flushed with
     * it; no checkpoint stored (cleared on complete) is a no-op.
     */
    internal fun flushHlsFileCheckpoint(id: String) {
        val raw = prefs.getString(KEY_HLS_FILE + id, null) ?: return
        prefs.edit().putString(KEY_HLS_FILE + id, raw).commit()
    }

    /** The stored HLS-file checkpoint for one download id, or null when absent or corrupt. */
    internal fun loadHlsFileCheckpoint(id: String): HlsFileCheckpoint? =
        HlsFileCheckpoint.decode(prefs.getString(KEY_HLS_FILE + id, null))

    /** Drop an HLS-file checkpoint — the download finished, failed hard, or was removed. */
    internal fun clearHlsFileCheckpoint(id: String) {
        prefs.edit().remove(KEY_HLS_FILE + id).commit()
    }

    /**
     * HLS-to-file (9 Dec 2026): rename a finished HLS-file row to its real container —
     * the enqueue-time name is provisional `.mp4` (the container is only known once the
     * playlist is read), and a playlist with no `#EXT-X-MAP` init segment lands as `.ts`.
     * The service renames the MediaStore row to match; this keeps the ledger honest.
     */
    @Synchronized
    internal fun updateRecipeMint(
        id: String, url: String, headers: Map<String, String>,
        hostName: String? = null,
        copyId: Long? = null,
        recipeId: String? = null,
        // APK4673: mint size with its truth. Exact only when the
        // server proved THIS band's size; an estimate is an approx
        // denominator, never an exact completion gate.
        sizeBytes: Long? = null,
        sizeExact: Boolean = false,
        // Lane B: band the winning mint will really save. A step-down
        // winner (1080p pick, 480p copy) relabels the row at mint
        // time, so Downloads never paints the pointer band.
        mintedBand: String? = null,
    ) {
        // Row host = host that actually minted (fallback/mirror wins
        // over the recommended preview), never stale sheet host.
        // Phase C: winning copy/recipe persisted at first mint; a
        // later different winner is handled by reset, never splice.
        update(id) {
            // A different winning copy or recipe is a different
            // representation: the old validator must never guard
            // its bytes, even at zero bytes where no restart ran.
            val identityChanged =
                (copyId != null && it.copyId != null && copyId != it.copyId) ||
                    (!recipeId.isNullOrBlank() && !it.recipeId.isNullOrBlank() &&
                        recipeId != it.recipeId)
            it.copy(
                url = url, httpHeaders = headers,
                httpEtag = if (identityChanged) null else it.httpEtag,
                httpLastModified = if (identityChanged) null else it.httpLastModified,
                hostName = RecipePlan.cleanHostName(hostName) ?: it.hostName,
                copyId = copyId ?: it.copyId,
                recipeId = recipeId?.takeIf { r -> r.isNotBlank() } ?: it.recipeId,
                exactTotalBytes = if (sizeExact) {
                    sizeBytes?.takeIf { t -> t > 0L } ?: it.exactTotalBytes
                } else {
                    it.exactTotalBytes
                },
                // An estimate only re-denominates a fresh row; over
                // saved bytes the frozen total stands (no jump), and
                // it never downgrades a proven exact total.
                bytesTotal = when {
                    (sizeBytes ?: 0L) <= 0L -> it.bytesTotal
                    sizeExact -> sizeBytes!!
                    it.bytesDownloaded == 0L && !it.totalFrozen -> sizeBytes!!
                    else -> it.bytesTotal
                },
                totalFrozen = when {
                    (sizeBytes ?: 0L) > 0L && sizeExact -> true
                    (sizeBytes ?: 0L) > 0L && it.bytesDownloaded == 0L &&
                        !it.totalFrozen -> false
                    else -> it.totalFrozen
                },
                totalApprox = when {
                    (sizeBytes ?: 0L) > 0L && sizeExact -> false
                    (sizeBytes ?: 0L) > 0L && it.bytesDownloaded == 0L &&
                        !it.totalFrozen -> true
                    else -> it.totalApprox
                },
                band = mintedBand?.trim()?.takeIf { b -> b.isNotEmpty() } ?: it.band,
                printLabel = relabelPrintLabel(it.printLabel, mintedBand),
            )
        }
    }

    internal fun recordRenameWarning(id: String, warning: String?) {
        update(id) { it.copy(renameWarning = warning) }
    }

    @Synchronized
    internal fun updateHlsFileContainer(id: String, fileName: String, mimeType: String) {
        update(id) { it.copy(fileName = fileName, mimeType = mimeType) }
    }

    /** 3902: record the separate audio/subtitle files saved with this row. */
    @Synchronized
    internal fun updateSidecars(id: String, fileNames: List<String>, uris: List<String>) {
        update(id) { it.copy(sidecarFileNames = fileNames, sidecarUris = uris) }
    }

    /**
     * 3941 flaw 2: convert a zero-byte row to the other protocol
     * (progressive <-> HLS-file) after its mint all-failed, so the
     * same scope/band/language copy in the other shape can drive.
     * Refuses (false) when bytes already moved or the row left
     * QUEUED — a partial file is never swapped for a different copy.
     * The old frozen total dies with the old copy; the fallback
     * copy's own size (approx/exact) replaces it.
     */
    @Synchronized
    internal fun convertProtocolForFallback(
        id: String,
        fallback: RecipePlan.CrossProtocolFallback,
    ): Boolean {
        val current = load().firstOrNull { it.id == id } ?: return false
        val converted = convertedDownloadEntity(current, fallback) ?: return false
        // Resume proofs describe the old copy's bytes; at zero bytes
        // they can only mislead the new drive.
        clearSegmentJournal(id)
        clearHlsFileCheckpoint(id)
        dropLiveRate(id)
        update(id) { converted }
        return true
    }

    @Synchronized
    internal fun markReady(
        id: String,
        downloaded: Long,
        total: Long,
        localUri: String,
        generation: Long? = null,
    ) {
        if (!isCurrentGeneration(id, generation)) return
        dropLiveRate(id)
        update(id) {
            it.copy(
                state = DeviceDownloadState.READY,
                bytesDownloaded = downloaded,
                // 9 Dec 2026 (unknown-size completion, G6): a download
                // that completed with no declared total lands with its
                // final size set to the actual bytes — the AirFlix shape —
                // so the row reads "450 MB · 100%" instead of "0 / 0".
                // A known total still wins, exactly as before.
                // 3902: completion stamps ACTUAL bytes — the exact
                // final size. A frozen approximate total above the
                // real file must not paint as the saved size.
                bytesTotal = if (downloaded > 0L) downloaded else total,
                exactTotalBytes = if (downloaded > 0L) downloaded else total.takeIf { it > 0L },
                renameWarning = null,
                totalFrozen = true,
                totalApprox = false,
                localUri = localUri,
                error = null,
                errorKind = null,
            )
        }
        reportClaim(entity(id), "completed")
    }

    /** Smart downloader: record how many bytes of this row came from watched cache bytes. */
    @Synchronized
    internal fun markReused(id: String, reusedBytes: Long) {
        update(id) { it.copy(reusedBytes = reusedBytes) }
    }

    @Synchronized
    internal fun setOutputUri(id: String, uri: String) {
        update(id) { it.copy(localUri = uri) }
    }

    /** Drops the resume offset when the destination cannot append; bytes restart from zero. */
    @Synchronized
    internal fun resetResume(id: String, clearCopyIdentity: Boolean = false) {
        // A restart from zero invalidates the segment journal too: its ranges
        // describe bytes of a download that no longer exists.
        clearSegmentJournal(id)
        // HLS-to-file (9 Dec 2026): a restart from zero invalidates the playlist-signature
        // checkpoint too — its segment index names bytes of a playlist that no longer exists.
        clearHlsFileCheckpoint(id)
        // Smart downloader: a restart from zero discards the reused bytes
        // as well — they are no longer in the file.
        dropLiveRate(id)
        // Restart bytes, not truth: the frozen total (exact or ≈)
        // stays painted — one denominator for the whole download.
        update(id) {
            if (clearCopyIdentity) {
                it.copy(
                    bytesDownloaded = 0L, reusedBytes = 0L,
                    copyId = null, recipeId = null, exactTotalBytes = null,
                    bytesTotal = 0L, totalFrozen = false, totalApprox = false,
                    renameWarning = null,
                    httpEtag = null, httpLastModified = null,
                )
            } else {
                // Bytes restart from zero either way: the old
                // validator names bytes that no longer exist and
                // must not be adopted over the fresh fetch.
                it.copy(
                    bytesDownloaded = 0L, reusedBytes = 0L,
                    httpEtag = null, httpLastModified = null,
                )
            }
        }
    }

    internal fun nextQueued(): DeviceDownloadEntity? = nextQueuedEntry(load())

    /**
     * Data Saver mode (Dec 2026): the next QUEUED row outside [excluded] —
     * the queue pump's way of skipping downloads deferred to Wi-Fi while
     * the phone is on mobile data, without looping on the deferred row.
     */
    internal fun nextQueuedExcluding(excluded: Set<String>): DeviceDownloadEntity? =
        nextQueuedEntry(load(), excluded)

    /**
     * F2: tell the server claim lifecycle (confirm/held/release)
     * so delete frees the server slot at once and a held file's
     * slot never TTL-expires. Pasted-direct rows were never
     * claimed; their address must not leave the phone.
     */
    private fun reportClaim(entity: DeviceDownloadEntity?, status: String) {
        if (entity == null || isDirectDownloadRow(entity)) return
        premiumGate.reportClaimLifecycle(
            entity.handle, entity.serverClaimId, status,
        )
    }

    @Synchronized
    internal fun removeEntry(id: String) {
        bumpDriveGeneration(id)
        UrlHeaderRegistry.shared.removeDownload(id)
        val removed = load().firstOrNull { it.id == id }
        val remaining = load().filterNot { it.id == id }
        dropLiveRate(id)
        clearSegmentJournal(id)
        clearHlsFileCheckpoint(id)
        persist(remaining)
        emit(remaining)
        reportClaim(removed, "deleted")
    }


    /**
     * True when a READY package row's playlists and every file
     * they reference are still on disk. Non-package rows are
     * judged by [readyFileExists] alone. Call off the main thread.
     */
    private fun packageFilesComplete(entry: DeviceDownloadEntity): Boolean {
        if (!isHlsPackageUri(entry.localUri)) return true
        val master = entry.localUri?.let {
            runCatching { Uri.parse(it).path }.getOrNull()
        }?.let { File(it) } ?: return false
        val dir = master.parentFile ?: return false
        return runCatching { FileHlsPackageSink(dir).validate().isEmpty() }
            .getOrDefault(false)
    }

    /**
     * Migration repair for legacy merged HLS downloads: every
     * READY hlsFile row still naming a merged .ts/.mp4 file is
     * wrapped into a local HLS package (byte-range playlist over
     * the same bytes, sidecars become renditions) and the ledger
     * repoints at the master playlist. No re-download, no byte
     * copy. A row whose shape/duration cannot be proven stays
     * merged and playable as before. Returns rows repaired.
     * Call off the main thread.
     */
    @Synchronized
    internal fun migrateLegacyMergedHlsDownloads(): Int {
        var repaired = 0
        for (entry in load()) {
            if (!isLegacyMergedHlsRow(
                    entry.hlsFile,
                    entry.state == DeviceDownloadState.READY,
                    entry.localUri,
                )
            ) {
                continue
            }
            val mediaPath = runCatching {
                Uri.parse(entry.localUri).takeIf { it.scheme == "file" }?.path
            }.getOrNull() ?: continue
            val sidecarFiles = entry.sidecarFileNames.zip(entry.sidecarUris)
                .mapNotNull { (name, raw) ->
                    runCatching { Uri.parse(raw) }.getOrNull()
                        ?.takeIf { it.scheme == "file" }?.path
                        ?.let { name to File(it) }
                        ?.takeIf { (fileName, file) ->
                            file.isFile &&
                                classifyOfflineSidecar(fileName, raw) != null
                        }
                }
            val wrapped = runCatching {
                wrapLegacyMergedIntoPackage(
                    entry,
                    File(mediaPath),
                    sidecarFiles,
                    DownloadMetadataSnapshotCodec.decode(entry.metadataJson)
                        ?.runtimeMinutes?.takeIf { it > 0 }?.times(60.0),
                )
            }.getOrNull() ?: continue
            // Sidecars that could not move into the package
            // (public content URIs) stay ledger sidecars and keep
            // merging at play time exactly as before.
            val movedNames = sidecarFiles.map { it.first }.toSet()
            val remaining = entry.sidecarFileNames.zip(entry.sidecarUris)
                .filter { it.first !in movedNames }
            update(entry.id) {
                if (it.state != DeviceDownloadState.READY ||
                    it.localUri != entry.localUri
                ) {
                    it
                } else {
                    it.copy(
                        localUri = wrapped.first,
                        mimeType = HLS_PACKAGE_MIME,
                        bytesDownloaded = wrapped.second,
                        bytesTotal = wrapped.second,
                        exactTotalBytes = wrapped.second,
                        sidecarFileNames = remaining.map { pair -> pair.first },
                        sidecarUris = remaining.map { pair -> pair.second },
                    )
                }
            }
            repaired++
        }
        return repaired
    }

    /**
     * Wrap one merged HLS file (plus its merged audio/subtitle
     * sidecar files) into a local package directory beside it:
     * media and sidecars move in by rename, playlists reference
     * them by byte range / single segment, and the package is
     * validated before the caller repoints the ledger. Null when
     * shape or duration cannot be proven, or any move fails —
     * moves roll back, the merged file stays exactly as it was.
     * Returns (master playlist URI, package total bytes).
     */
    internal fun wrapLegacyMergedIntoPackage(
        entity: DeviceDownloadEntity,
        mediaFile: File,
        sidecarFiles: List<Pair<String, File>>,
        declaredDurationSeconds: Double?,
    ): Pair<String, Long>? {
        val parent = mediaFile.parentFile ?: return null
        if (parent.name.startsWith(HLS_PACKAGE_DIR_PREFIX)) {
            val sink = FileHlsPackageSink(parent)
            return if (sink.validate().isEmpty()) {
                Uri.fromFile(File(parent, HLS_PACKAGE_MASTER)).toString() to
                    sink.totalBytes()
            } else {
                null
            }
        }
        val packageDir = File(parent, hlsPackageDirName(entity.id))
        // Crash-window recovery: a previous wrap moved the media
        // in but died before the ledger update. The package media
        // file is then the source, not the missing merged path.
        val recoveredMedia = listOf("media.ts", "media.mp4")
            .map { File(packageDir, it) }
            .firstOrNull { it.isFile && it.length() > 0L }
        val sourceMedia = when {
            mediaFile.isFile && mediaFile.length() > 0L -> mediaFile
            recoveredMedia != null -> recoveredMedia
            else -> return null
        }
        val head = readFileSample(sourceMedia, fromStart = true)
        val tail = readFileSample(sourceMedia, fromStart = false)
        val boxes = scanMp4BoxHeaders(sourceMedia)
        val plan = legacyMergedWrapPlan(
            mediaFileName = "media." +
                if (boxes.any { it.type == "moof" }) "mp4" else "ts",
            head = head,
            tail = tail,
            fileLength = sourceMedia.length(),
            declaredDurationSeconds = declaredDurationSeconds,
            boxes = boxes,
        ) ?: return null
        val mediaName = "media." + when (plan.kind) {
            LegacyMergedKind.TS -> "ts"
            LegacyMergedKind.FMP4 -> "mp4"
            LegacyMergedKind.UNKNOWN -> return null
        }
        // Re-plan under the proven name so entries name the file
        // that will actually sit in the package.
        val namedPlan = legacyMergedWrapPlan(
            mediaName, head, tail, sourceMedia.length(),
            declaredDurationSeconds, boxes,
        ) ?: return null
        // Classify per file, paired by construction: the list
        // classifier drops unclassifiable entries, which would
        // shift every later sidecar onto the wrong source file.
        val classified = sidecarFiles.map { (name, file) ->
            classifyOfflineSidecar(name, Uri.fromFile(file).toString())
        }
        val moves = ArrayList<Pair<File, File>>()
        fun rollback() {
            for ((src, dst) in moves.asReversed()) {
                if (dst.exists() && !src.exists()) {
                    runCatching { dst.renameTo(src) }
                }
            }
            // Crash-recovered files were already inside the
            // package: move them back to their ledger paths
            // before the package directory goes, never delete
            // the only copy of the download.
            if (sourceMedia.absolutePath.startsWith(packageDir.absolutePath) &&
                sourceMedia.exists() && !mediaFile.exists()
            ) {
                runCatching { sourceMedia.renameTo(mediaFile) }
            }
            for ((_, source) in sidecarFiles) {
                val moved = packageDir.listFiles()?.firstOrNull {
                    it.isFile && it.name != HLS_PACKAGE_MASTER &&
                        it.name != HLS_PACKAGE_VIDEO &&
                        !it.name.endsWith(".m3u8") &&
                        it.absolutePath != sourceMedia.absolutePath
                }
                if (!source.exists() && moved != null) {
                    runCatching { moved.renameTo(source) }
                }
            }
            runCatching { packageDir.deleteRecursively() }
        }
        packageDir.mkdirs()
        val mediaTarget = File(packageDir, mediaName)
        if (sourceMedia.absolutePath != mediaTarget.absolutePath) {
            if (mediaTarget.exists()) mediaTarget.delete()
            if (!sourceMedia.renameTo(mediaTarget)) {
                rollback()
                return null
            }
            moves += sourceMedia to mediaTarget
        }
        val renditionEntries = ArrayList<LocalHlsRenditionEntry>()
        val sink = FileHlsPackageSink(packageDir)
        val usedNames = HashSet<String>()
        for ((index, sidecarOrNull) in classified.withIndex()) {
            val sidecar = sidecarOrNull ?: continue
            val source = sidecarFiles.getOrNull(index)?.second ?: continue
            val ext = sidecar.format.ifBlank {
                source.extension.lowercase().ifBlank { "bin" }
            }
            val stem = if (sidecar.kind == OfflineSidecarKind.AUDIO) {
                "audio"
            } else {
                "sub-" + (sidecar.language ?: "und").lowercase()
            }
            var fileName = "$stem.$ext"
            var counter = 2
            while (fileName in usedNames) {
                fileName = "$stem$counter.$ext"
                counter++
            }
            usedNames += fileName
            val target = File(packageDir, fileName)
            val alreadyMoved = !source.exists() && target.isFile
            if (!alreadyMoved) {
                if (!source.isFile) continue
                if (target.exists()) target.delete()
                if (!source.renameTo(target)) continue
                moves += source to target
            }
            val playlistName = "$stem.m3u8"
            sink.writeFile(
                playlistName,
                buildLocalMediaPlaylist(
                    listOf(
                        LocalHlsSegmentEntry(
                            fileName = fileName,
                            durationSeconds = namedPlan.durationSeconds,
                        ),
                    ),
                    endList = true,
                ).toByteArray(Charsets.UTF_8),
            )
            renditionEntries += LocalHlsRenditionEntry(
                type = if (sidecar.kind == OfflineSidecarKind.AUDIO) {
                    "AUDIO"
                } else {
                    "SUBTITLES"
                },
                groupId = if (sidecar.kind == OfflineSidecarKind.AUDIO) {
                    "audio"
                } else {
                    "subs"
                },
                name = sidecar.label,
                language = sidecar.language,
                playlistFileName = playlistName,
                isDefault = renditionEntries.none {
                    it.type == if (sidecar.kind == OfflineSidecarKind.AUDIO) {
                        "AUDIO"
                    } else {
                        "SUBTITLES"
                    }
                },
            )
        }
        sink.writeFile(
            HLS_PACKAGE_VIDEO,
            buildLocalMediaPlaylist(namedPlan.entries, endList = true)
                .toByteArray(Charsets.UTF_8),
        )
        sink.writeFile(
            HLS_PACKAGE_MASTER,
            buildLocalMasterPlaylist(renditions = renditionEntries)
                .toByteArray(Charsets.UTF_8),
        )
        if (sink.validate().isNotEmpty()) {
            rollback()
            return null
        }
        return Uri.fromFile(File(packageDir, HLS_PACKAGE_MASTER)).toString() to
            sink.totalBytes()
    }

    /** Head or tail sample of a file, capped; empty on failure. */
    private fun readFileSample(file: File, fromStart: Boolean): ByteArray =
        runCatching {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                val count = minOf(length, 256L * 1024L).toInt()
                if (count <= 0) return@use ByteArray(0)
                if (!fromStart) raf.seek(length - count)
                val bytes = ByteArray(count)
                raf.readFully(bytes)
                bytes
            }
        }.getOrDefault(ByteArray(0))

    /**
     * Top-level MP4 box headers by seeking, so an init segment
     * larger than the head sample still proves its length. Stops
     * at the first media box; empty for non-MP4 files.
     */
    private fun scanMp4BoxHeaders(file: File): List<Mp4Box> = runCatching {
        val out = ArrayList<Mp4Box>()
        java.io.RandomAccessFile(file, "r").use { raf ->
            var offset = 0L
            while (offset + 8 <= raf.length() && out.size < 64) {
                raf.seek(offset)
                val header = ByteArray(16)
                val read = raf.read(header)
                if (read < 8) break
                val boxes = parseMp4Boxes(header.copyOf(read), offset)
                val box = boxes.firstOrNull() ?: break
                // A largesize box needs its 16-byte header; the
                // sample parse already handled it when present.
                if (box.size < 8L) break
                out += box
                if (box.type == "moof") break
                if (box.type == "styp" && out.any { it.type == "moov" }) break
                offset += box.size
            }
        }
        out
    }.getOrDefault(emptyList())

    internal fun deleteOutput(entity: DeviceDownloadEntity) {
        // 3902: sidecars go with the video — no orphan audio/subtitle
        // files left behind by a remove/retry cleanup.
        for (raw in listOfNotNull(entity.localUri) + entity.sidecarUris) {
            val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: continue
            when (uri.scheme?.lowercase(Locale.ROOT)) {
                "content" -> runCatching { context.contentResolver.delete(uri, null, null) }
                // F3: both siblings go — the .part partial and a
                // renamed-but-unstamped final — never an orphan.
                "file" -> uri.path?.let { path ->
                    if (isHlsPackageUri(raw)) {
                        // Local HLS package: the whole directory
                        // (playlists, segments, inits, keys,
                        // renditions) goes with the row.
                        File(path).parentFile
                            ?.takeIf { it.name.startsWith(HLS_PACKAGE_DIR_PREFIX) }
                            ?.let { dir -> runCatching { dir.deleteRecursively() } }
                    } else {
                        partSiblingPaths(path).forEach { sibling ->
                            runCatching { File(sibling).delete() }
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    private fun update(id: String, transform: (DeviceDownloadEntity) -> DeviceDownloadEntity) {
        val updated = load().map { if (it.id == id) transform(it) else it }
        // Lane 5: a state change (READY/PAUSED/FAILED/remove/queue)
        // is durable before the UI hears it — apply() could lose a
        // READY stamp to power-off and resurrect a DOWNLOADING row
        // over a finished file. Progress ticks keep apply().
        persist(updated, durable = true)
        emit(updated)
    }

    /**
     * Progress is held in memory and flushed at a human pace, so durability must not be a lie:
     * the memory snapshot itself has to advance, or every throttled `persist(currentEntities())`
     * rewrites the stale pre-download state and a resumed download restarts from zero bytes.
     * That made this the ONLY writer that keeps a running byte count durable — every state an
     * entity can carry (DOWNLOADING included) is therefore what the boot normalization and the
     * pause handler will actually find in the store.
     */
    @Synchronized
    private fun updateInMemory(id: String, transform: (DeviceDownloadEntity) -> DeviceDownloadEntity) {
        val updated = currentEntities().map { if (it.id == id) transform(it) else it }
        memory = updated
        emit(updated)
    }

    @Volatile
    private var memory: List<DeviceDownloadEntity>? = null

    @Synchronized
    private fun currentEntities(): List<DeviceDownloadEntity> {
        memory?.let { return it }
        return load().also { memory = it }
    }

    @Synchronized
    private fun persist(entriesIn: List<DeviceDownloadEntity>, durable: Boolean = false) {
        // Never persist a bearer credential in the ledger:
        // catalog rows store the bare redirector URL; the live
        // VIP pass is re-added in memory by entity(). Pasted
        // direct rows keep their own address (documented
        // exception: it IS the file address, private ledger).
        val entries = entriesIn.map { row ->
            if (row.localOnly) row
            else row.copy(url = stripBearerParams(row.url))
        }
        memory = entries
        val editor = prefs.edit().putString(KEY_ENTRIES, gson.toJson(entries))
        if (durable) editor.commit() else editor.apply()
    }

    @Synchronized
    private fun load(): List<DeviceDownloadEntity> {
        memory?.let { return it }
        // Poisoned prefs (wrong stored type) must not throw into
        // whichever caller loads first, before autoResume runs.
        val raw = runCatching { prefs.getString(KEY_ENTRIES, null) }
            .getOrElse {
                runCatching { CrashRecorder.recordCaught("downloads-init", it) }
                if (startupRecoveryPendingIds == null) {
                    startupRecoveryPendingIds = emptySet()
                }
                lastLoadCleanedRows = true
                memory = emptyList()
                return emptyList()
            }
        if (raw == null) {
            // No ledger yet: the first load still counts, so the
            // startup pass has nothing to recover and does not
            // re-read the store looking for rows this process
            // itself will write through persist().
            if (startupRecoveryPendingIds == null) {
                startupRecoveryPendingIds = emptySet()
            }
            return emptyList()
        }
        var parseFailed = false
        val entries = runCatching {
            gson.fromJson(raw, Array<DeviceDownloadEntity>::class.java)?.toList().orEmpty()
        }.getOrElse {
            parseFailed = true
            runCatching { CrashRecorder.recordCaught("downloads-init", it) }
            emptyList()
        }
        // 1-23 hardening: Gson returns null for an unknown `state` string
        // (an enum value from another build), and a null state crashes toUi()
        // — Kotlin's non-null check fires when the row is rebuilt for the UI.
        // Drop poisoned rows here, so one bad row can never crash a cold
        // start; the file itself survives in Movies/RaddStream and can be
        // re-downloaded. The next persist writes the clean list back, so
        // the poison does not survive a restart.
        val clean = dropNullStateRows(entries)
        // Parse failure counts as cleaned so autoResume persists
        // the empty ledger over the poison instead of re-reading
        // it every cold start.
        lastLoadCleanedRows = parseFailed || clean != entries
        if (startupRecoveryPendingIds == null) {
            // First read from disk in this process: remember which
            // rows a dead process left mid-flight, before any
            // in-process operation can create or start a row that
            // merely looks the same. See [startupRecoveryPendingIds].
            startupRecoveryPendingIds = clean
                .filter { entry ->
                    entry.state == DeviceDownloadState.DOWNLOADING ||
                        (entry.state == DeviceDownloadState.PAUSED &&
                            entry.pauseKind == DeviceDownloadPauseKind.PREPARING)
                }
                .map { it.id }
                .toSet()
        }
        memory = clean
        return clean
    }

    /**
     * 1-23 hardening: Gson writes null into a non-null enum field for an
     * unknown name (it allocates the entity without calling the constructor,
     * so no null check ever fires at parse time) — the comparison below is
     * the only thing standing between a poisoned row and a cold-start
     * crash, which is why it is here despite the type saying non-null.
     */
    @Suppress("SENSELESS_COMPARISON")
    private fun dropNullStateRows(entries: List<DeviceDownloadEntity>): List<DeviceDownloadEntity> =
        entries
            // Gson can also yield null elements and null non-null
            // fields (explicit JSON nulls): a null row/title/id
            // threw in toUi()/emit outside autoResume's catch.
            // Drop unidentifiable rows, repair the rest, keep
            // every good row — recover, never wipe or crash.
            .filter { it != null && it.state != null && it.id != null && it.id.isNotBlank() }
            .distinctBy { it.id }
            .map { entry ->
                val needsRepair = entry.handle == null || entry.url == null ||
                    entry.title == null || entry.printLabel == null ||
                    entry.mimeType == null || entry.fileName == null ||
                    entry.backupHandles == null ||
                    entry.backupHandles.any { it == null } ||
                    entry.httpHeaders == null ||
                    entry.httpHeaders.any { (k, v) -> k == null || v == null } ||
                    entry.sidecarFileNames == null ||
                    entry.sidecarFileNames.any { it == null } ||
                    entry.sidecarUris == null ||
                    entry.sidecarUris.any { it == null } ||
                    entry.failedRecipeIds == null ||
                    entry.failedRecipeIds.any { it == null } ||
                    entry.failedCopyIds == null ||
                    entry.failedCopyIds.any { it == null }
                if (!needsRepair) {
                    entry
                } else {
                    entry.copy(
                        handle = entry.handle.orEmpty(),
                        url = entry.url.orEmpty(),
                        title = entry.title.orEmpty(),
                        printLabel = entry.printLabel.orEmpty(),
                        mimeType = entry.mimeType ?: "video/mp4",
                        fileName = entry.fileName.orEmpty(),
                        backupHandles = entry.backupHandles.orEmpty()
                            .filter { it != null },
                        httpHeaders = entry.httpHeaders.orEmpty()
                            .filter { (k, v) -> k != null && v != null },
                        sidecarFileNames = entry.sidecarFileNames.orEmpty()
                            .filter { it != null },
                        sidecarUris = entry.sidecarUris.orEmpty()
                            .filter { it != null },
                        failedRecipeIds = entry.failedRecipeIds.orEmpty()
                            .filter { it != null },
                        failedCopyIds = entry.failedCopyIds.orEmpty()
                            .filter { it != null },
                    )
                }
            }

    /**
     * Monotonic-% floor for one row (31 Dec 2026): updates and
     * returns the high-water percent [toUi] paints, so the
     * Downloads row, Detail pill and banner never go backwards
     * when an HLS total estimate grows mid-download.
     */
    internal fun displayPercentFloor(
        id: String,
        downloaded: Long,
        total: Long,
        state: DeviceDownloadState,
    ): Int {
        val raw = rawDownloadPercent(downloaded, total, state) ?: return 0
        return synchronized(percentFloors) {
            val next = monotonicPercentFloor(percentFloors[id], raw, downloaded, state)
            if (next.first > 0) percentFloors[id] = next else percentFloors.remove(id)
            next.first
        }
    }

    /** The percent the notification paints: same floor as the rows. */
    internal fun displayPercent(
        id: String,
        downloaded: Long,
        total: Long,
        state: DeviceDownloadState,
    ): Int {
        val raw = rawDownloadPercent(downloaded, total, state) ?: return 0
        return maxOf(raw, displayPercentFloor(id, downloaded, total, state))
    }

    private fun emit(entries: List<DeviceDownloadEntity>) {
        countedKeysCache = entries
            .filter { it.state != DeviceDownloadState.FAILED }
            .map { PremiumDownloadGate.identityKey(it.handle) }
            .toSet()
        // The decode cache must not outgrow the ledger it serves.
        rowDecodeCache.retain(entries.map { it.id }.toSet())
        synchronized(percentFloors) {
            percentFloors.keys.retainAll(entries.map { it.id }.toSet())
        }
        _downloads.value = entries
            .sortedByDescending { it.enqueuedAt }
            .map { it.toUi() }
    }

    private fun DeviceDownloadEntity.toUi(): DeviceDownload {
        // Lane B: a row saved before mint-time relabel can still wear
        // the pointer band (1080p label, 480p file). The winning
        // recipe in the persisted plan proves the saved band; paint
        // that. No winner/no proof = stored label, untouched.
        // Cached per row (30 Dec 2026): a progress tick repaints
        // every row, and re-parsing every row's plan + metadata
        // JSON on each ~250 ms tick was the tick's biggest cost.
        // The cache answers until a decode input actually changes,
        // so the painted band/metadata are identical either way.
        val (actualBand, metadata) = rowDecodeCache.decode(
            id, recipePlanJson, recipeId, band, printLabel, metadataJson,
        ) {
            val winner = RecipePlanCodec.decode(recipePlanJson)?.let { plan ->
                plan.recipes.firstOrNull { it.recipeId != null && it.recipeId == recipeId }
            }
            winner?.let { actualMintedDownloadBand(it, band ?: printLabel) } to
                DownloadMetadataSnapshotCodec.decode(metadataJson)
        }
        return DeviceDownload(
        id = id,
        title = title.ifBlank { "Video" },
        // Read path: an old saved row reads in today's simple words
        // (see normalizeSavedQualityLabel); the stored row is untouched.
        printLabel = normalizeSavedQualityLabel(relabelPrintLabel(printLabel, actualBand)),
        state = state,
        bytesDownloaded = bytesDownloaded,
        bytesTotal = bytesTotal,
        percentFloor = displayPercentFloor(id, bytesDownloaded, bytesTotal, state),
        localUri = localUri,
        handle = handle,
        mimeType = mimeType,
        fileName = fileName,
        // Lane 5 size/ETA honesty: a stalled row kept painting its
        // last speed + ETA forever (no tick arrives to clear them).
        // Stalled means speed 0 and no ETA, like calculating.
        bytesPerSec = honestLiveRate(
            isStalledDownload(state, bytesDownloaded, lastBytesChange[id], System.currentTimeMillis(), bytesTotal),
            liveRates[id],
        ).first,
        etaSeconds = honestLiveRate(
            isStalledDownload(state, bytesDownloaded, lastBytesChange[id], System.currentTimeMillis(), bytesTotal),
            liveRates[id],
        ).second,
        // Phase 4 (Downloads #5): the failure reason is mapped from the
        // stable kind, never the stored string — the stored string can hold
        // raw backend words ("HTTP 404", byte counts, content types) and
        // must never reach the screen. A PARTIAL row keeps its stored
        // sentence when no kind maps: it is constructed ("3 of 4 parts did
        // not finish."), never an exception message, and it is the one thing
        // the viewer needs to decide on a retry.
        failureReason = when (state) {
            DeviceDownloadState.FAILED -> deviceFailureReasonFor(errorKind)
            DeviceDownloadState.PARTIAL -> deviceFailureReasonFor(errorKind) ?: error
            else -> null
        },
        errorKind = errorKind,
        attempts = attempts,
        // D11: stalled only while actually downloading — a paused row keeps
        // its last mark out of the picture (dropLiveRate cleared it), and a
        // row that never moved reads as starting, not stalled.
        stalled = isStalledDownload(
            state, bytesDownloaded, lastBytesChange[id], System.currentTimeMillis(),
            bytesTotal,
        ),
        // D10: the poster the enqueue site knew — null for old rows and
        // poster-less enqueues, which keep the initials tile.
        posterUrl = posterUrl,
        // Screenshot pass 2 (30 Nov 2026): why the row is paused — null
        // for old rows, which keep the generic pause line.
        pauseKind = pauseKind,
        enqueuedAt = enqueuedAt,
        // Defect C (8 Dec 2026): the band the row was enqueued for,
        // corrected to the minted band when the winner proves one.
        band = actualBand ?: band,
        // Smart downloader (8 Dec 2026): bytes reused from watched cache.
        reusedBytes = reusedBytes,
        scope = downloadScope(),
        hostName = hostName,
        totalApprox = totalApprox && state != DeviceDownloadState.READY,
        sidecarLabels = sidecarFileNames,
        sidecarUris = sidecarUris,
        copyId = copyId,
        recipeId = recipeId,
        exactTotalBytes = exactTotalBytes,
        renameWarning = renameWarning,
        metadata = metadata,
        coverageJson = coverageJson,
        )
    }

    /** Live (speed, ETA) per download, for the foreground notification. */
    internal fun liveRate(id: String): Pair<Long, Long?>? {
        val entry = entity(id) ?: return liveRates[id]
        val stalled = isStalledDownload(
            entry.state, entry.bytesDownloaded, lastBytesChange[id],
            System.currentTimeMillis(), entry.bytesTotal,
        )
        return if (stalled) 0L to null else liveRates[id]
    }

    private fun videoMime(declared: String?, kind: String?): String? {
        val mime = declared?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if ("mpegurl" in mime || "mp2t" in mime) return null
        if (mime.startsWith("video/")) {
            return when {
                "matroska" in mime -> "video/x-matroska"
                "webm" in mime -> "video/webm"
                "x-msvideo" in mime -> "video/x-msvideo"
                "quicktime" in mime -> "video/quicktime"
                mime == "video/mpeg" -> "video/mpeg"
                "3gpp" in mime -> "video/3gpp"
                "x-flv" in mime -> "video/x-flv"
                "x-ms-wmv" in mime || "x-ms-asf" in mime -> "video/x-ms-wmv"
                mime == "video/ogg" -> "video/ogg"
                else -> "video/mp4"
            }
        }
        if ("matroska" in mime) return "video/x-matroska"
        if (mime.isBlank() || mime == "application/octet-stream") {
            // A direct/resolve/download handle is a byte endpoint; "external" without a video
            // mime is a landing page, and saving HTML under a video name helps nobody.
            // 3 Dec 2026 (inventory 1-1): the stream descriptor speaks "url" — and a
            // banked row stores "file" — for the same byte endpoint, so both join
            // the set. Without them every octet-stream download tap refused with
            // "a web page or a segmented playlist" and never reached /api/v1/download.
            // The refusal still holds for anything outside this set, and the
            // completion gate still judges the actual Content-Type after redirects.
            return if (kind in setOf("direct", "resolve", "download", "url", "file")) "video/mp4" else null
        }
        return null
    }

    private fun extensionFor(mime: String): String = when (mime) {
        "video/x-matroska" -> "mkv"
        "video/webm" -> "webm"
        "video/x-msvideo" -> "avi"
        "video/quicktime" -> "mov"
        "video/mp2t" -> "ts"
        "video/mpeg" -> "mpg"
        "video/3gpp" -> "3gp"
        "video/x-flv" -> "flv"
        "video/x-ms-wmv" -> "wmv"
        "video/ogg" -> "ogv"
        else -> "mp4"
    }

    /**
     * Verified-only downloads (Dec 2026): a prepare answer's own filename,
     * used verbatim — the server already sanitized it, so the only
     * adjustments are the same ones the derived name gets: illegal
     * characters stripped (a no-op on a properly sanitized name), the stem
     * capped at [MAX_NAME_CHARS] with the extension kept, and a " (2)"
     * suffix when another entry already owns the name — a verbatim name
     * must never overwrite a different file.
     */
    private fun verbatimFileName(
        name: String,
        existing: List<DeviceDownloadEntity>,
    ): String {
        val sanitized = sanitize(name)
        val dot = sanitized.lastIndexOf('.')
        val stem = (if (dot > 0) sanitized.substring(0, dot) else sanitized)
            .take(MAX_NAME_CHARS)
        val ext = if (dot > 0) sanitized.substring(dot) else ""
        val used = existing.map { it.fileName }.toSet()
        var candidate = "$stem$ext"
        var suffix = 2
        while (candidate in used) {
            candidate = "$stem ($suffix)$ext"
            suffix++
        }
        return candidate
    }

    private fun uniqueFileName(
        title: String,
        printLabel: String,
        extension: String,
        existing: List<DeviceDownloadEntity>,
    ): String {
        val base = sanitize("$title${if (printLabel.isNotBlank()) " [$printLabel]" else ""}")
            .ifBlank { "video" }
            .take(MAX_NAME_CHARS)
        val used = existing.map { it.fileName }.toSet()
        var candidate = "$base.$extension"
        var suffix = 2
        while (candidate in used) {
            candidate = "$base ($suffix).$extension"
            suffix++
        }
        return candidate
    }

    private fun sanitize(value: String): String =
        value.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .trim()
            .trim('.')

    private companion object {
        const val PREFS_NAME = "radd_device_downloads"
        const val KEY_ENTRIES = "entries"
        const val KEY_SEGMENTS = "segments:"
        const val KEY_HLS_FILE = "hlsfile:"
        const val MAX_NAME_CHARS = 80
        const val PROGRESS_FLUSH_MS = 1_000L
    }
}

/** 3834: queue is FIFO by enqueue time (ledger order breaks ties),
 *  never display order — Downloads paints newest first, so E3 looked
 *  first while E1 was really next. Pure. */
internal fun nextQueuedEntry(
    entries: List<DeviceDownloadEntity>,
    excluded: Set<String> = emptySet(),
): DeviceDownloadEntity? = entries.withIndex()
    .filter { it.value.state == DeviceDownloadState.QUEUED && it.value.id !in excluded }
    .minWithOrNull(compareBy({ it.value.enqueuedAt }, { it.index }))?.value

/** b3729: hard cap for the tap-time Preparing state. The resolve
 *  ceilings (30 s primary + runner-ups) fit inside it; past it the
 *  pipeline is hung or dead and the row must say so. */
internal const val PREPARING_TIMEOUT_MS = 120_000L

/** Past this age the row admits it is taking longer than usual. */
internal const val PREPARING_SLOW_MS = 30_000L

/**
 * DASH protocol gate (downloadability, every enqueue door):
 * there is no DASH saver, so a copy proven DASH — by the caller's
 * protocol label, the plan label, or every recipe in the plan —
 * is refused at the door instead of minting an MPD no saver can
 * save. A mixed plan still saves: dash+hls saves as hls,
 * dash+progressive as progressive (the mint waves exclude the
 * dash recipes). Unknown protocol with no plan stays allowed:
 * the legacy descriptor/mime gates and the download probe body
 * verdict decide that copy. [saverProtocol] null + not refused
 * = unknown, the door's existing routing stands. Pure.
 */
internal data class DownloadProtocolVerdict(
    val saverProtocol: String?,
    val refused: Boolean,
    /** P2 single conditional verdict: a saver exists, but every
     *  eligible recipe is conditional/unproven (tier 2). Manual
     *  doors may offer it flagged as last resort; auto doors skip.
     *  False when a proven/unknown-truth saver exists or no recipe
     *  truth was served (unknown is not conditional). */
    val conditional: Boolean = false,
)

internal fun downloadProtocolVerdict(
    protocol: String?,
    recipePlan: RecipePlan?,
): DownloadProtocolVerdict {
    val explicit = WireRecipe.normalizeProtocol(protocol)
    val planProtocol = WireRecipe.normalizeProtocol(recipePlan?.protocol)
    val planRecipes = recipePlan?.recipes.orEmpty().filterNotNull()
    // Batch B: only download-eligible recipes can save or absolve
    // a shape. A plan whose recipes are all can_download=false
    // is play-only and refuses at every enqueue door (device
    // file, HLS file and keep all read this verdict).
    if (planRecipes.isNotEmpty() &&
        planRecipes.none { it.downloadEligible() }
    ) return DownloadProtocolVerdict(null, refused = true)
    val recipeProtocols = planRecipes
        .filter { it.downloadEligible() }
        .map { WireRecipe.normalizeProtocol(it.protocol) }
    // Every recipe proven DASH: no saver shape exists in this
    // plan, whatever label the caller carried.
    if (recipeProtocols.isNotEmpty() &&
        recipeProtocols.all { it == "dash" }
    ) return DownloadProtocolVerdict(null, refused = true)
    val mixedSaver = when {
        "hls" in recipeProtocols -> "hls"
        "progressive" in recipeProtocols -> "progressive"
        else -> null
    }
    // Batch D: one verdict for every door. A saver label with no
    // eligible recipe of that shape, while the other saver shape
    // is proven and no unknown recipe could still be the label
    // shape, routes to the proven saver instead of promising a
    // shape the mint waves can only reach by conversion. Unknown
    // recipes keep the label: unknown is not proven-wrong, and
    // the mint probe body verdict decides those copies.
    fun saverFor(label: String?): DownloadProtocolVerdict? = when (label) {
        "hls", "progressive" -> {
            val other = if (label == "hls") "progressive" else "hls"
            if (label !in recipeProtocols && other in recipeProtocols &&
                null !in recipeProtocols
            ) {
                DownloadProtocolVerdict(other, refused = false)
            } else {
                DownloadProtocolVerdict(label, refused = false)
            }
        }
        "dash" -> if (mixedSaver != null) {
            DownloadProtocolVerdict(mixedSaver, refused = false)
        } else {
            DownloadProtocolVerdict(null, refused = true)
        }
        else -> null
    }
    val eligible = planRecipes.filter { it.downloadEligible() }
    // Conditional flag: only a proven saver clears it. An
    // unknown-truth recipe beside a conditional one does not
    // cancel the flag -- the download may still crown the
    // conditional copy, and unknown alone is not conditional.
    val conditional = eligible.any { it.conditionalDownload } &&
        eligible.none { it.downloadProofTier() == 0 }
    val verdict = saverFor(explicit) ?: saverFor(planProtocol)
        ?: DownloadProtocolVerdict(mixedSaver, refused = false)
    return verdict.copy(conditional = conditional && !verdict.refused)
}

/** Descriptor shape for the download doors: MIME/kind words only,
 *  through the same ladder verdict every other door reads. A
 *  direct/resolve kind proves no shape and stays unknown. Pure. */
internal fun downloadDescriptorProtocol(meta: StreamResponse?): String? =
    meta?.let { ladderProtocolFor(null, it.mimeType, it.kind) }

/** Viewer words for the DASH gate refusal, one spelling. */
internal const val DASH_NOT_DOWNLOADABLE_MESSAGE =
    "This copy cannot be saved as a download. Try another copy."

/**
 * Preparing identity inheritance: true when the enqueue adopting
 * a preparing row lands a DIFFERENT copy than the tap pinned
 * (a substituted runner-up). Proven same copy wins over handle
 * spelling (effective handle vs verified stream id); a proven
 * different copy id is substitution whatever the handle says;
 * otherwise a different handle is a different copy. When true,
 * adoption inherits WORK fields only (scope/poster/title row)
 * and clears the primary's copy/recipe/plan/exact total, its
 * size/host/headers, and the snapshot's audio/subtitle/band —
 * the runner-up is a different file and must not wear them.
 * Pure.
 */
internal fun preparingSubstituted(
    preparing: DeviceDownloadEntity?,
    handle: String,
    copyId: Long?,
    recipeId: String?,
): Boolean {
    if (preparing == null) return false
    if (copyId != null && preparing.copyId != null) {
        return copyId != preparing.copyId
    }
    val recipe = recipeId?.takeIf { it.isNotBlank() }
    val preparingRecipe = preparing.recipeId?.takeIf { it.isNotBlank() }
    if (recipe != null && recipe == preparingRecipe) return false
    return handle != preparing.handle
}

/** Pure stale check: still preparing and older than the cap. A row
 *  with no enqueue time (old ledger) is never guessed stale. */
internal fun isStalePreparing(
    entry: DeviceDownloadEntity,
    nowMs: Long,
    timeoutMs: Long = PREPARING_TIMEOUT_MS,
): Boolean =
    entry.state == DeviceDownloadState.PAUSED &&
        entry.pauseKind == DeviceDownloadPauseKind.PREPARING &&
        entry.enqueuedAt > 0L &&
        nowMs - entry.enqueuedAt > timeoutMs

/**
 * Batched stale-preparing expiry (Scope B): every stale row in
 * [entries] failed in one transform, returning the new list and
 * the expired ids, so callers persist and emit once however many
 * rows expired. Pure; the stamp is exactly the one the per-row
 * expiry always wrote.
 */
internal fun expireStalePreparingEntries(
    entries: List<DeviceDownloadEntity>,
    nowMs: Long,
): Pair<List<DeviceDownloadEntity>, Set<String>> {
    val staleIds = entries
        .filter { isStalePreparing(it, nowMs) }
        .map { it.id }
        .toSet()
    if (staleIds.isEmpty()) return entries to staleIds
    val updated = entries.map { entry ->
        if (entry.id in staleIds) {
            entry.copy(
                state = DeviceDownloadState.FAILED,
                error = "Preparing took too long — retry.",
                errorKind = DeviceDownloadErrorKind.PREPARE_FAILED,
                pauseKind = null,
            )
        } else {
            entry
        }
    }
    return updated to staleIds
}

/**
 * Recovers interrupted transfers after a crash, kill, or device restart.
 * Any task in DOWNLOADING is moved to QUEUED so the service can continue it.
 *
 * [onlyIds] (Scope B deferred startup): when given, only those ids
 * are recovered — the rows that were already mid-flight when the
 * ledger was first read in this process. A row started in this
 * process before the background startup pass runs keeps its live
 * state. Null (the default) recovers every matching row, as
 * before.
 */
internal fun recoverInterruptedEntries(
    entries: List<DeviceDownloadEntity>,
    preparingInFlightIds: Set<String> = emptySet(),
    onlyIds: Set<String>? = null,
): Pair<List<DeviceDownloadEntity>, Boolean> {
    var changed = false
    val updated = entries.map {
        when {
            onlyIds != null && it.id !in onlyIds -> it
            it.state == DeviceDownloadState.DOWNLOADING -> {
                changed = true
                it.copy(state = DeviceDownloadState.QUEUED)
            }
            // 3714: a preparing row at process start means the tap's
            // pipeline died with the last process — fail it visibly
            // for a retry instead of leaving it "Preparing…" forever.
            it.state == DeviceDownloadState.PAUSED &&
                it.pauseKind == DeviceDownloadPauseKind.PREPARING &&
                it.id !in preparingInFlightIds -> {
                changed = true
                it.copy(
                    state = DeviceDownloadState.FAILED,
                    error = "Download stopped while getting ready.",
                    errorKind = DeviceDownloadErrorKind.PREPARE_FAILED,
                    pauseKind = null,
                )
            }
            else -> it
        }
    }
    return updated to changed
}

/**
 * Wave-2 download exclusion (pure): a copy that failed transfer /
 * host-refused / link-expired with less than real progress this
 * drive is excluded from the next mint when the plan still holds
 * another recipe. Real progress keeps the same copy (its checkpoint
 * / Range offset is worth more than a fresh copy), a save/space
 * failure is not the copy's fault, and the only copy is never
 * excluded — retrying it beats no download at all.
 */
internal fun failedWaveIds(
    entity: DeviceDownloadEntity,
    errorKind: String?,
    downloaded: Long,
): Pair<List<String>, List<Long>> {
    val recipes = entity.failedRecipeIds.orEmpty()
    val copies = entity.failedCopyIds.orEmpty()
    if (errorKind !in setOf(
            DeviceDownloadErrorKind.TRANSFER_FAILED,
            DeviceDownloadErrorKind.HOST_REFUSED,
            DeviceDownloadErrorKind.LINK_EXPIRED,
            // Prepare/rate-limit failures are copy failures too:
            // Retry re-minting the same pinned copy failed forever
            // while an untried copy sat in the plan.
            DeviceDownloadErrorKind.PREPARE_FAILED,
            DeviceDownloadErrorKind.RATE_LIMITED,
            // Incomplete / not-VOD bytes are this copy's fault:
            // Retry must wave to an untried copy, not re-mint the
            // same broken copy forever (progress guards above
            // still protect a large same-copy partial).
            DeviceDownloadErrorKind.INCOMPLETE_FILE,
            DeviceDownloadErrorKind.NOT_VOD,
        )
    ) return recipes to copies
    if (downloaded - entity.bytesAtLastAttempt >= ATTEMPT_PROGRESS_RESET_BYTES) {
        return recipes to copies
    }
    // A large partial is worth same-copy resume; wave-2 exclusion
    // (which restarts bytes on the next copy) only wins when the
    // copy failed early, or it has bricked the row at attempt 6.
    if (downloaded > TRANSFER_FALLBACK_MAX_BYTES &&
        !RetryPolicy.isExhausted(entity.attempts)
    ) return recipes to copies
    val plan = RecipePlanCodec.decode(entity.recipePlanJson) ?: return recipes to copies
    val failedRecipe = entity.recipeId?.takeIf { it.isNotBlank() }
        ?: plan.pinnedRecipeId()?.takeIf { it.isNotBlank() }
    val failedCopy = entity.copyId
        ?: plan.recipes.firstOrNull { it.recipeId == failedRecipe }?.copyId
    if (failedRecipe == null && failedCopy == null) return recipes to copies
    val nextRecipes = (recipes + listOfNotNull(failedRecipe)).distinct()
    val nextCopies = (copies + listOfNotNull(failedCopy)).distinct()
    val untried = plan.recipes.any { recipe ->
        recipe.recipeId !in nextRecipes &&
            (recipe.copyId == null || recipe.copyId !in nextCopies)
    }
    return if (untried) nextRecipes to nextCopies else recipes to copies
}

/** True when an exhausted row still has an untried wave copy. */
internal fun hasUntriedDownloadWave(entity: DeviceDownloadEntity): Boolean {
    val plan = RecipePlanCodec.decode(entity.recipePlanJson) ?: return false
    val (recipes, copies) = failedWaveIds(
        entity, entity.errorKind ?: DeviceDownloadErrorKind.TRANSFER_FAILED,
        entity.bytesDownloaded,
    )
    // The copy that just failed is tried even when failedWaveIds
    // withholds its exclusion — the only copy is never excluded, but
    // it is also not an untried wave. Counting it made a single-copy
    // row look wave-2-ready and resume past the attempt cap.
    val triedRecipe = entity.recipeId?.takeIf { it.isNotBlank() }
        ?: plan.pinnedRecipeId()?.takeIf { it.isNotBlank() }
    val triedCopy = entity.copyId
        ?: plan.recipes.firstOrNull { it.recipeId == triedRecipe }?.copyId
    val triedRecipes = (recipes + listOfNotNull(triedRecipe)).toSet()
    val triedCopies = (copies + listOfNotNull(triedCopy)).toSet()
    return plan.recipes.any { recipe ->
        recipe.recipeId !in triedRecipes &&
            (recipe.copyId == null || recipe.copyId !in triedCopies)
    }
}

/** Exclusion to stamp at Resume, or null when same-copy resume stands. */
internal fun waveExclusionForResume(
    entity: DeviceDownloadEntity,
): Pair<List<String>, List<Long>>? {
    if (entity.state != DeviceDownloadState.FAILED &&
        entity.state != DeviceDownloadState.PARTIAL
    ) return null
    val next = failedWaveIds(
        entity, entity.errorKind ?: DeviceDownloadErrorKind.TRANSFER_FAILED,
        entity.bytesDownloaded,
    )
    val changed = next.first != entity.failedRecipeIds.orEmpty() ||
        next.second != entity.failedCopyIds.orEmpty()
    // Already-excluded exhausted row: resume is the wave-2 try.
    val exhaustedWave = RetryPolicy.isExhausted(entity.attempts) &&
        hasUntriedDownloadWave(entity)
    return if (changed || exhaustedWave) next else null
}

/**
 * Ledger bytes never move backwards (27 Dec 2026): a stale pause
 * snapshot, an HLS in-flight recount, or a sidecar-less failure
 * tick reported fewer bytes than the row already proved, and the
 * row regressed (71 MB -> 61 MB on Resume). Explicit restart
 * doors (resetResume / convert / reconcile) zero the row
 * themselves; every progress/pause/fail/partial mark is monotonic.
 */
internal fun durableDownloadedBytes(previous: Long, reported: Long): Long =
    maxOf(previous.coerceAtLeast(0L), reported.coerceAtLeast(0L))

/** Raw bytes/total percent, capped at 99 until READY proof. Null = no total. */
internal fun rawDownloadPercent(
    downloaded: Long,
    total: Long,
    state: DeviceDownloadState,
): Int? = if (total > 0L) {
    ((downloaded.coerceAtLeast(0L) * 100L) / total).toInt()
        .coerceIn(0, if (state == DeviceDownloadState.READY) 100 else 99)
} else {
    null
}

/**
 * Monotonic-% high-water mark (31 Dec 2026): given the previous
 * (percent shown, bytes then) and the raw percent now, the mark
 * to keep. A growing HLS total estimate drops the raw percent
 * while bytes only grow (earnvids: 98% -> 75%) — the mark holds
 * the shown percent until the raw percent catches up. The mark
 * resets only when bytes themselves restart (downloaded falls
 * below the bytes the mark was set at: a conversion/retry from
 * zero) or the row lands (READY paints 100, no floor needed).
 * Pure.
 */
internal fun monotonicPercentFloor(
    previous: Pair<Int, Long>?,
    rawPercent: Int,
    downloaded: Long,
    state: DeviceDownloadState,
): Pair<Int, Long> {
    if (state == DeviceDownloadState.READY || downloaded <= 0L) return 0 to 0L
    if (previous == null || downloaded < previous.second) {
        return rawPercent.coerceIn(0, 99) to downloaded
    }
    return if (rawPercent >= previous.first) {
        rawPercent.coerceIn(0, 99) to downloaded
    } else {
        previous
    }
}

/**
 * Manual Retry after the automatic cap (27 Dec 2026): the viewer
 * explicitly asks again, so the same row/copy re-arms instead of
 * forcing remove-and-redownload (which loses bytes and copy identity).
 * Automatic resumes never re-arm. When an untried wave copy remains,
 * the wave path owns the retry and this stays false.
 */
internal fun manualRetryRearmsExhausted(
    entity: DeviceDownloadEntity,
    manualRetry: Boolean,
): Boolean =
    manualRetry &&
        (entity.state == DeviceDownloadState.FAILED ||
            entity.state == DeviceDownloadState.PARTIAL) &&
        RetryPolicy.isExhausted(entity.attempts) &&
        !hasUntriedDownloadWave(entity)

/** Plan with failed wave copies removed; null when none remain. */
internal fun downloadPlanExcludingFailed(
    plan: RecipePlan,
    failedRecipeIds: List<String>?,
    failedCopyIds: List<Long>?,
): RecipePlan? {
    val recipes = failedRecipeIds.orEmpty().toSet()
    val copies = failedCopyIds.orEmpty().toSet()
    if (recipes.isEmpty() && copies.isEmpty()) return plan
    val kept = plan.recipes.filter { recipe ->
        recipe.recipeId !in recipes &&
            (recipe.copyId == null || recipe.copyId !in copies)
    }
    if (kept.isEmpty()) return null
    return plan.copy(
        recipes = kept,
        recommendedRecipeId = plan.recommendedRecipeId
            ?.takeIf { it in kept.map { r -> r.recipeId } },
        mintedRecipeId = plan.mintedRecipeId
            ?.takeIf { it in kept.map { r -> r.recipeId } },
    )
}

/**
 * 3902 frozen total — ONE denominator per download, one source:
 * - No stored total yet: take the reported one (exact or ≈).
 * - A stored total NEVER moves on a progress tick and NEVER shrinks,
 *   whatever a host tick claims. The old ±5%-per-tick estimate walk
 *   compounded into a wandering total.
 * - Downloaded bytes passing the stored total prove it wrong: it
 *   grows to max(reported, downloaded) and re-freezes.
 * - A proven exact total at/above the stored approximate total
 *   replaces it (unknown → ≈ → exact frozen); an exact total below
 *   the shown ≈ total does not shrink it mid-download — completion
 *   stamps actual bytes.
 * Pure.
 */
internal fun frozenDownloadTotal(
    current: Long,
    reported: Long,
    downloaded: Long,
    frozen: Boolean,
    reportedExact: Boolean = false,
): Long {
    // APK4673 root: bytes-complete proof (exact reported total ==
    // bytes on disk) shrinks an over-quoted frozen estimate to the
    // actual size. The old rule kept the estimate, so the Finishing
    // stamp (actual/actual) was swallowed and the row pinned at
    // 99% through sync/probe/rename — estimate as completion gate.
    if (reportedExact && downloaded > 0L && reported == downloaded) {
        return reported
    }
    if (current <= 0L) return reported.coerceAtLeast(0L)
    // 3926: a FROZEN total never grows — the overflow branch re-adopted
    // the live estimate every tick, so the shown size grew all download.
    // Overflow adoption happens once, while unfrozen, then caller freezes.
    // 3956: overflow with NO reported estimate must not adopt the
    // downloaded count itself as the total (painted 100%, no ETA).
    if (downloaded > current && !frozen && reported > 0L) {
        return maxOf(reported, downloaded)
    }
    if (downloaded > current) return current
    if (!frozen && reportedExact && reported >= current) return reported
    return current
}

/**
 * 3941 flaw 2: the row after a cross-protocol conversion, or null
 * when conversion is not honest (bytes moved, row not QUEUED, or
 * the fallback is the protocol the row already is). Scope, band,
 * handle and plan ride unchanged — same copy, other shape. The
 * total becomes the fallback copy's own size: approx for HLS /
 * estimate-only, frozen exact only for a proven progressive size,
 * 0 (unknown) when the fallback proves no size. Pure.
 */
/**
 * Transfer-fallback ceiling: a stalled/refused transfer that has
 * moved at most this many bytes may switch to the same band/language
 * copy in the other protocol, discarding the few bytes. Past it the
 * bytes are worth keeping and the row fails/pauses honestly instead.
 */
internal const val TRANSFER_FALLBACK_MAX_BYTES: Long = 16L * 1024 * 1024

/** Pure transfer-fallback verdict: stall/refusal kinds only, low bytes only. */
internal fun shouldTransferFallback(
    errorKind: String?,
    bytesDownloaded: Long,
    allowCrossProtocol: Boolean,
): Boolean = allowCrossProtocol &&
    bytesDownloaded in 0..TRANSFER_FALLBACK_MAX_BYTES &&
    (errorKind == DeviceDownloadErrorKind.HOST_REFUSED ||
        errorKind == DeviceDownloadErrorKind.TRANSFER_FAILED)

/**
 * Lane 5 resume copy-lock: may a fresh resolve keep the stored byte
 * offset? Only when it names the SAME file the bytes came from. A
 * failover substitution is a different file even at the same band
 * and the same byte count — appending its tail to the old copy's
 * head splices two files, and the length/head gates can still pass
 * the splice as READY. Size equality alone was the old proof; the
 * substitution identity now vetoes it. Pure.
 */
internal fun resumeKeepsOffsetForResolve(
    askedHandle: String,
    resolvedStreamId: String?,
    failover: Boolean?,
    freshSizeBytes: Long?,
    rowTotalBytes: Long,
): Boolean {
    if (failover == true) return false
    val resolved = resolvedStreamId?.takeIf { it.isNotBlank() }
    if (resolved != null && resolved != askedHandle) return false
    val fresh = freshSizeBytes?.takeIf { it > 0L } ?: return false
    return rowTotalBytes > 0L && fresh == rowTotalBytes
}

/**
 * Team5 offline: a measured length proves presence only when it
 * holds bytes. Zero is a truncated shell, never a playable file;
 * a negative/unmeasurable length (-1 from statSize) is unprovable
 * and stays trusted (null), matching [readyFileMissing]. Pure.
 */
internal fun readyFileLengthPresent(length: Long): Boolean? = when {
    length > 0L -> true
    length == 0L -> false
    else -> null
}

/**
 * Team5 offline: re-queue every DOWNLOADING row when the caller
 * proves no live drive owns one (fresh DownloadService instance
 * after a system restart in a live process). Deliberately narrower
 * than [recoverInterruptedEntries]: PREPARING rows are untouched,
 * their pipeline lives in the repository, not the dead service.
 * Pure.
 */
internal fun recoverOrphanedDownloadingEntries(
    entries: List<DeviceDownloadEntity>,
): Pair<List<DeviceDownloadEntity>, Boolean> {
    var changed = false
    val updated = entries.map {
        if (it.state == DeviceDownloadState.DOWNLOADING) {
            changed = true
            it.copy(state = DeviceDownloadState.QUEUED)
        } else {
            it
        }
    }
    return updated to changed
}

/**
 * Lane 5: is this READY row's file provably gone? A blank URI is
 * gone (nothing to play); [exists] null means unprovable and is
 * trusted. Non-READY rows are never judged here. Pure.
 */
internal fun readyFileMissing(
    state: DeviceDownloadState,
    localUri: String?,
    exists: Boolean?,
): Boolean {
    if (state != DeviceDownloadState.READY) return false
    if (localUri.isNullOrBlank()) return true
    return exists == false
}

/** How a device download already covers a next-episode preload seed. */
internal enum class PreloadDownloadCover { NONE, IN_FLIGHT, READY }

/**
 * Next-episode preload vs downloads (30 Dec 2026): seeding the
 * head of an episode whose same handle is already downloaded
 * re-fetches ~8 MiB the phone already holds, and seeding while
 * that handle is downloading fetches the same bytes twice.
 * READY (with a local file to play) covers for good; QUEUED /
 * DOWNLOADING / still-preparing covers only until the download
 * lands or fails, so the caller defers and re-checks instead of
 * latching. A paused, failed or partial row covers nothing —
 * the seed is the only head that episode will get. Pure.
 */
internal fun preloadDownloadCover(
    rows: List<DeviceDownload>,
    handle: String,
): PreloadDownloadCover {
    val clean = handle.trim().takeIf { it.isNotEmpty() }
        ?: return PreloadDownloadCover.NONE
    var inFlight = false
    for (row in rows) {
        if (row.handle.trim() != clean) continue
        when (row.state) {
            DeviceDownloadState.READY ->
                if (!row.localUri.isNullOrBlank()) {
                    return PreloadDownloadCover.READY
                }
            DeviceDownloadState.QUEUED,
            DeviceDownloadState.DOWNLOADING -> inFlight = true
            DeviceDownloadState.PAUSED ->
                if (row.pauseKind == DeviceDownloadPauseKind.PREPARING) {
                    inFlight = true
                }
            DeviceDownloadState.FAILED,
            DeviceDownloadState.PARTIAL -> Unit
        }
    }
    return if (inFlight) {
        PreloadDownloadCover.IN_FLIGHT
    } else {
        PreloadDownloadCover.NONE
    }
}

/** Lane 5: the stall verdict, one definition for row + notification. Pure. */
internal fun isStalledDownload(
    state: DeviceDownloadState,
    bytesDownloaded: Long,
    lastMovement: Pair<Long, Long>?,
    nowMs: Long,
    bytesTotal: Long = 0L,
): Boolean =
    // APK4673: bytes complete is Finishing (sync/probe/rename can
    // take >30s on a multi-GB file), never Stalled/Stopped.
    !isFinishingDownload(state, bytesDownloaded, bytesTotal) &&
        state == DeviceDownloadState.DOWNLOADING &&
        lastMovement?.let { (movedBytes, movedAt) ->
            movedBytes == bytesDownloaded && nowMs - movedAt > DOWNLOAD_STALL_AFTER_MS
        } ?: false

/** Lane 5: a stalled download has no honest speed or ETA. Pure. */
internal fun honestLiveRate(
    stalled: Boolean,
    rate: Pair<Long, Long?>?,
): Pair<Long, Long?> = if (stalled) 0L to null else (rate ?: (0L to null))

/**
 * Lane 5 delete-undo: the fresh QUEUED row Undo re-queues for a
 * removed download — same copy identity (handle, recipe plan,
 * pinned copyId/recipeId, band, scope, exact total), zero bytes,
 * no file, attempts reset. Null when nothing can re-fetch it (no
 * handle and no recipe plan): a dead row is worse than no Undo.
 * Pure.
 */
internal fun undoneDownloadEntity(
    removed: DeviceDownloadEntity,
    newId: String,
    nowMs: Long,
): DeviceDownloadEntity? {
    if (removed.handle.isBlank() && removed.recipePlanJson.isNullOrBlank()) return null
    return removed.copy(
        id = newId,
        url = if (removed.recipePlanJson.isNullOrBlank()) removed.url
            else "recipe://" + removed.handle,
        bytesDownloaded = 0L,
        state = DeviceDownloadState.QUEUED,
        localUri = null,
        enqueuedAt = nowMs,
        error = null,
        errorKind = null,
        attempts = 0,
        pauseKind = null,
        reusedBytes = 0L,
        sidecarUris = emptyList(),
        bytesAtLastAttempt = 0L,
        renameWarning = null,
        httpEtag = null,
        httpLastModified = null,
    )
}

internal fun convertedDownloadEntity(
    entity: DeviceDownloadEntity,
    fallback: RecipePlan.CrossProtocolFallback,
): DeviceDownloadEntity? {
    // F1: a direct row is never rewritten into a recipe placeholder.
    if (isDirectDownloadRow(entity)) return null
    if (entity.bytesDownloaded > TRANSFER_FALLBACK_MAX_BYTES) return null
    // QUEUED, or DOWNLOADING inside its own zero-byte drive. A
    // PAUSED row is the viewer's decision — never converted under it.
    if (entity.state != DeviceDownloadState.QUEUED &&
        entity.state != DeviceDownloadState.DOWNLOADING
    ) return null
    if (entity.hlsFile == fallback.toHlsFile) return null
    return entity.copy(
        state = DeviceDownloadState.QUEUED,
        hlsFile = fallback.toHlsFile,
        // The minted URL (if any) belonged to the dead protocol; the
        // recipe placeholder makes the new drive mint fresh.
        url = "recipe://${entity.handle}",
        bytesDownloaded = 0L,
        bytesTotal = fallback.sizeBytes.coerceAtLeast(0L),
        totalFrozen = fallback.sizeExact && fallback.sizeBytes > 0L,
        totalApprox = fallback.sizeApprox && fallback.sizeBytes > 0L,
        reusedBytes = 0L,
        localUri = null,
        sidecarFileNames = emptyList(),
        sidecarUris = emptyList(),
        hostName = fallback.hostName ?: entity.hostName,
        copyId = null,
        recipeId = null,
        exactTotalBytes = fallback.sizeBytes.takeIf { fallback.sizeExact && it > 0L },
        renameWarning = null,
        error = null,
        errorKind = null,
        httpEtag = null,
        httpLastModified = null,
    )
}

/**
 * F1: the stable identity of a pasted direct address — the same
 * address always names the same row, so a second tap dedupes
 * instead of downloading twice. A hash, never the address itself:
 * the handle is shown in diagnostics-shaped places the address
 * must never reach. Pure.
 */
internal fun directDownloadHandle(url: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(url.trim().toByteArray(Charsets.UTF_8))
    return "direct-" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(32)
}

/**
 * F1: is this row a pasted direct download? The stable hash handle,
 * the local-only scope and an http(s) address together — stricter
 * than a bare `direct-` prefix, so a catalog row (redirector or
 * recipe placeholder, server-issued handle) can never be mistaken
 * for one and skipped past its resolve. Pure.
 */
internal fun isDirectDownloadRow(entity: DeviceDownloadEntity): Boolean {
    val handle = entity.handle
    if (!entity.localOnly || handle.length != 39 || !handle.startsWith("direct-")) {
        return false
    }
    if (!handle.substring(7).all { it in '0'..'9' || it in 'a'..'f' }) return false
    val url = entity.url.trim().lowercase(Locale.ROOT)
    return url.startsWith("http://") || url.startsWith("https://")
}

/**
 * F1: the row title for a pasted address — the caller's title only
 * when it cannot be the address itself; a blank or address-shaped
 * title falls back to the file name, query stripped. The pasted
 * address (and any token in its query) never becomes a title. Pure.
 */
internal fun directDownloadDisplayTitle(url: String, title: String): String {
    val clean = title.trim()
    if (clean.isBlank() || clean.contains("://") || clean.contains('?')) {
        return directVideoTitle(url)
    }
    return clean
}

/**
 * The ledger row a new enqueue would duplicate, if any — one row
 * per copy+band. Exact handle is the strong identity; beyond it,
 * only proofs that cannot name a different episode count: the
 * prepare filename under the same title (a fresh prepare mints a
 * fresh handle for the same file), or a runner-up overlap.
 * Title+quality alone is NEVER enough — every episode of a batch
 * shares both.
 *
 * 3864 (Signal season: only E1 row, E2/E3 missing): scope and
 * band now gate EVERY identity proof. A row for a different known
 * episode, or a different known band, is never a duplicate —
 * episodes of one season share title, often share a prepare
 * filename template and runner-up handles, and the old check
 * collapsed E2/E3 into E1's row. Unknown scope/band on either
 * side keeps the old proof (old rows carry neither). Pure.
 */
internal fun findDuplicateDownload(
    entries: List<DeviceDownloadEntity>,
    handle: String,
    title: String,
    fileName: String?,
    backupHandles: List<String>,
    scope: DownloadScope? = null,
    band: String? = null,
    // Batch D axes: known copy, selected tracks and saver shape
    // gate every proof below, exactly as scope and band do. A
    // different known copy/audio/subtitle/protocol is a different
    // download, never a merge into the row that happens to share
    // a handle, filename or runner-up. Unknown on either side
    // keeps the old proof (old rows carry none of these).
    copyId: Long? = null,
    recipeId: String? = null,
    selectedAudioLanguage: String? = null,
    selectedSubtitleLanguage: String? = null,
    protocol: String? = null,
    metadata: DownloadMetadataSnapshot? = null,
): DeviceDownloadEntity? {
    fun compatible(entry: DeviceDownloadEntity): Boolean {
        val incoming = scope?.normalized()
        if (incoming != null && incoming.episode > 0 && entry.episode > 0 &&
            (incoming.episode != entry.episode ||
                (incoming.season > 0 && entry.season > 0 &&
                    incoming.season != entry.season))
        ) return false
        val knownBand = { b: String? ->
            !b.isNullOrBlank() && !isUnknownQualityLabel(b)
        }
        if (knownBand(band) && knownBand(entry.band) &&
            !com.raddstream.app.viewmodel.sameBand(band, entry.band)
        ) return false
        // Batch D copy axis: a proven different copy (or recipe,
        // when no copy id proves sameness) never merges.
        if (copyId != null && entry.copyId != null &&
            copyId != entry.copyId
        ) return false
        val incomingRecipe = recipeId?.trim()?.takeIf { it.isNotEmpty() }
        val entryRecipe = entry.recipeId?.trim()?.takeIf { it.isNotEmpty() }
        if (copyId == null && incomingRecipe != null &&
            entryRecipe != null && incomingRecipe != entryRecipe
        ) return false
        // Batch D track axes: selected language wins; otherwise
        // the snapshot track lists are the copy truth. A selected
        // language the row provably does not carry, or disjoint
        // known track lists, is a different copy.
        fun languageCodes(values: List<String?>): Set<String> =
            values.mapNotNull { AudioTrackMatcher.canonicalLanguageCode(it) }
                .filter { it.isNotBlank() && it != "und" && it != "unknown" }
                .toSet()
        fun trackCompatible(
            incomingSelected: String?,
            entrySelected: String?,
            incomingTracks: List<String>,
            entryTracks: List<String>,
        ): Boolean {
            val inSel = languageCodes(listOf(incomingSelected))
            val rowSel = languageCodes(listOf(entrySelected))
            if (inSel.isNotEmpty() && rowSel.isNotEmpty()) {
                return inSel.any { it in rowSel }
            }
            val inTracks = languageCodes(incomingTracks)
            val rowTracks = languageCodes(entryTracks)
            if (inSel.isNotEmpty() && rowTracks.isNotEmpty()) {
                return inSel.any { it in rowTracks }
            }
            if (rowSel.isNotEmpty() && inTracks.isNotEmpty()) {
                return rowSel.any { it in inTracks }
            }
            return inTracks.isEmpty() || rowTracks.isEmpty() ||
                inTracks.any { it in rowTracks }
        }
        val entryMetadata = DownloadMetadataSnapshotCodec
            .decode(entry.metadataJson)
        if (!trackCompatible(
                selectedAudioLanguage, entry.selectedAudioLanguage,
                metadata?.audioLanguages.orEmpty(),
                entryMetadata?.audioLanguages.orEmpty(),
            )
        ) return false
        if (!trackCompatible(
                selectedSubtitleLanguage, entry.selectedSubtitleLanguage,
                metadata?.subtitleLanguages.orEmpty(),
                entryMetadata?.subtitleLanguages.orEmpty(),
            )
        ) return false
        // Batch D protocol axis: HLS-to-file and progressive are
        // different savers and different files. A preparing row
        // with no saver shape yet is unknown, not progressive.
        val incomingProtocol = WireRecipe.normalizeProtocol(protocol)
        val entryProtocol = when {
            entry.hlsFile -> "hls"
            entry.state == DeviceDownloadState.PAUSED &&
                entry.pauseKind == DeviceDownloadPauseKind.PREPARING ->
                RecipePlanCodec.decode(entry.recipePlanJson)
                    ?.let { downloadProtocolVerdict(null, it).saverProtocol }
            else -> ladderProtocolFor(null, entry.mimeType)
                ?: "progressive"
        }
        if (incomingProtocol != null && entryProtocol != null &&
            incomingProtocol != entryProtocol
        ) return false
        // 3872: same title+filename on a different known work is a
        // different download (remake / same-name episode), never merge.
        if (incoming != null) {
            if (incoming.postId > 0 && entry.postId > 0 &&
                incoming.postId != entry.postId) return false
            if (incoming.workId > 0L && entry.workId > 0L &&
                incoming.workId != entry.workId) return false
            if (incoming.workRef != null && entry.workRef != null &&
                incoming.workRef != entry.workRef) return false
        }
        return true
    }
    val candidates = entries.filter(::compatible)
    candidates.firstOrNull { it.handle.isNotBlank() && it.handle == handle }
        ?.let { return it }
    // Filename/backup proofs are weaker than exact handle: an episode
    // tap never merges into a known movie row (episode 0) on them.
    val weakCandidates = candidates.filter { entry ->
        val incoming = scope?.normalized()
        !(incoming != null && incoming.episode > 0 && entry.episode == 0 &&
            (entry.postId > 0 || entry.workId > 0L || entry.workRef != null))
    }
    val cleanFile = fileName?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanFile != null) {
        weakCandidates.firstOrNull {
            it.fileName.equals(cleanFile, ignoreCase = true) &&
                it.title.trim().equals(title.trim(), ignoreCase = true)
        }?.let { return it }
    }
    val backups = backupHandles.filter { it.isNotBlank() }.toSet()
    return weakCandidates.firstOrNull { entry ->
        (entry.handle.isNotBlank() && entry.handle in backups) ||
            handle in entry.backupHandles
    }
}
