package com.raddstream.app.player
import com.raddstream.app.network.models.CoverageType

/**
 * Episode offsets — client side of the durable `cat_offsets` ledger
 * (`Fast_Fetch/catalog_v2.py` DDL lines 304-314 and `record_offset()`).
 *
 * Semantics preserved here:
 *  - keyed by **stable identity** `(work_key, season_number, episode_number, release_label)`
 *    (the projection rewrites `cat_release_episodes` on every rebuild; offsets must survive it),
 *  - latest write wins, repeated confirmations accumulate (`confirmed_by` server-side),
 *  - an offset of `null` means "season pack, nobody has calibrated it yet" →
 *    `coverage.needs_offset_calibration` UI path from API_V2.md §2.3.
 *
 * Persistence note: this store is in-process memory only. Surviving app restarts requires the
 * data agent's DataStore/Room — exact request in `HANDOFF_appplayer.md`. Server reporting goes
 * through [OffsetReporter]; the real `POST /api/v2/episodes/{id}/offset` call (API_V2 §8) is
 * owned by the network agent, so the default reporter *buffers honestly* instead of faking.
 */

data class OffsetKey(
    val workKey: String,
    val seasonNumber: Int = 0,
    val episodeNumber: Int,
    /** Empty string = applies to any print label (matches cat_offsets default). */
    val releaseLabel: String = "",
)

/** Payload mirroring `catalog_v2.record_offset()` arguments. */
data class OffsetReport(
    @com.google.gson.annotations.SerializedName("work_key")
    val workKey: String,
    @com.google.gson.annotations.SerializedName("season_number")
    val seasonNumber: Int,
    @com.google.gson.annotations.SerializedName("episode_number")
    val episodeNumber: Int,
    @com.google.gson.annotations.SerializedName("release_label")
    val releaseLabel: String,
    @com.google.gson.annotations.SerializedName("offset_seconds")
    val offsetSeconds: Int,
    @com.google.gson.annotations.SerializedName("chapter_title")
    val chapterTitle: String? = null,
)

interface OffsetReporter {
    /** Fire-and-forget; implementations must not throw into the playback thread. */
    fun report(report: OffsetReport)
}

/**
 * Honest placeholder until the Retrofit call exists: keeps everything it would have sent so
 * the UI can show "queued, not yet uploaded", and a future network impl can drain [pending].
 */
class DeferredOffsetReporter : OffsetReporter {
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<OffsetReport>()

    override fun report(report: OffsetReport) {
        queue.add(report)
    }

    /** Snapshot of unsent reports (oldest first). */
    fun pending(): List<OffsetReport> = ArrayList(queue)

    fun drain(): List<OffsetReport> {
        val out = ArrayList<OffsetReport>()
        while (true) {
            val head = queue.poll() ?: break
            out.add(head)
        }
        return out
    }
}

/** In-memory learned-offset store, latest-write-wins per stable key (mirrors cat_offsets). */
class LearnedOffsetStore {

    private data class Entry(val report: OffsetReport, val seq: Long)

    private val offsets = java.util.concurrent.ConcurrentHashMap<OffsetKey, Entry>()
    private val clock = java.util.concurrent.atomic.AtomicLong(0)

    /**
     * Persistence hook (app wires SharedPreferences): called
     * with the bounded report list after every learn/restore.
     * Must never throw into playback; the store guards it.
     */
    @Volatile var saver: ((List<OffsetReport>) -> Unit)? = null

    fun learn(report: OffsetReport, reporter: OffsetReporter) {
        if (!valid(report)) return
        offsets[normalizeKey(report)] = Entry(report, clock.incrementAndGet())
        persist()
        reporter.report(report) // may buffer/queue; must never throw here
    }

    /** Restore persisted reports; corrupt/oversized rows drop. */
    fun restore(reports: List<OffsetReport>) {
        reports.filter { valid(it) }.takeLast(MAX_ENTRIES).forEach {
            offsets[normalizeKey(it)] = Entry(it, clock.incrementAndGet())
        }
    }

    private fun valid(r: OffsetReport): Boolean =
        r.workKey.isNotBlank() && r.episodeNumber > 0 &&
            r.seasonNumber >= 0 && r.offsetSeconds in 0..MAX_OFFSET_SECONDS

    private fun persist() {
        val save = saver ?: return
        runCatching {
            save(offsets.values.sortedBy { it.seq }
                .takeLast(MAX_ENTRIES).map { it.report })
        }
    }

    companion object {
        const val MAX_ENTRIES = 200
        const val MAX_OFFSET_SECONDS = 24 * 60 * 60
    }

    /** Exact print-label row first, then the release-agnostic row; newest write wins. */
    fun lookup(workKey: String?, season: Int, episode: Int, releaseLabel: String?): Int? {
        if (workKey.isNullOrBlank() || episode <= 0) return null
        val label = releaseLabel.orEmpty()
        val exact = offsets[OffsetKey(workKey, season, episode, label)]
        val generic = offsets[OffsetKey(workKey, season, episode, "")]
        val best = when {
            exact == null -> generic
            generic == null -> exact
            exact.seq >= generic.seq -> exact
            else -> generic
        }
        return best?.report?.offsetSeconds
    }

    fun all(): List<OffsetReport> = offsets.values.map { it.report }

    private fun normalizeKey(r: OffsetReport) =
        OffsetKey(r.workKey, r.seasonNumber, r.episodeNumber, r.releaseLabel)
}

/** Outcome of "where does the requested episode actually start inside this file?" */
sealed class StartResolution {
    /** Absolute start position inside the media, milliseconds. */
    data class At(val positionMs: Long, val fromLearnedOffset: Boolean, val chapterTitle: String?) : StartResolution()

    /** Whole film / single episode file: start at 0 (or resume point handled separately). */
    object FromZero : StartResolution()

    /** Packed file with no known offset for this episode → calibration UI required. */
    data class NeedsCalibration(val packWarning: String?) : StartResolution()
}

object EpisodeOffsets {

    /**
     * Pack start composition: the episode initial offset inside
     * the pack file plus the episode-relative resume position.
     * Resume rows are episode-relative, so seeding a pack at
     * the resume alone lands in an earlier episode, and seeding
     * at the offset alone loses the resume. Negative inputs
     * clamp to zero. Pure.
     */
    fun packResumeStartMs(
        packOffsetMs: Long,
        episodeRelativeResumeMs: Long?,
    ): Long = packOffsetMs.coerceAtLeast(0L) +
        (episodeRelativeResumeMs ?: 0L).coerceAtLeast(0L)

    /**
     * Resolution order (API_V2 §2.3 + §5): locally-learned offset > server-provided
     * `coverage.offset_seconds`/episode chapter row > unknown.
     */
    fun resolveStart(
        rendition: PlaybackRendition,
        target: PlayTarget,
        learned: LearnedOffsetStore,
        episodeRelativeResumeMs: Long? = null,
    ): StartResolution {
        val coverage = rendition.coverage
        return when (coverage.type()) {
            CoverageType.SINGLE_EPISODE, CoverageType.WHOLE_WORK, CoverageType.PARTS,
            CoverageType.UNKNOWN,
            -> StartResolution.FromZero

            CoverageType.SEASON_PACK, CoverageType.EPISODE_RANGE -> {
                val episode = if (target.episode > 0) target.episode else coverage.ordinal
                val label = rendition.print.label.orEmpty()
                val learnedOffset = learned.lookup(
                    workKey = target.workKey,
                    season = coverage.season,
                    episode = episode,
                    releaseLabel = label,
                )
                when {
                    learnedOffset != null ->
                        StartResolution.At(
                            packResumeStartMs(
                                learnedOffset * 1000L,
                                episodeRelativeResumeMs,
                            ), true, null)
                    coverage.serverOffsetFor(episode) != null ->
                        StartResolution.At(
                            packResumeStartMs(
                                coverage.serverOffsetFor(episode)!! * 1000L,
                                episodeRelativeResumeMs,
                            ), false, null)
                    coverage.needsOffsetCalibration || episode > 0 ->
                        StartResolution.NeedsCalibration(coverage.packWarning)
                    else -> StartResolution.FromZero
                }
            }
        }
    }

    /**
     * Initial-play start for a resolved pack offset, or null to
     * keep the caller's start unchanged. [resolution] must come
     * from [resolveStart] with the same [resumeMs] passed as its
     * episode-relative resume (null when [overrideMs] is set).
     *
     * - An explicit positive override is an absolute scene
     *   position (quality switch, seek): never composed.
     * - Override 0 is start-over for THIS episode, so it lands
     *   on the episode offset, not pack position zero.
     * - A resume already at or past the offset is kept as-is:
     *   a position banked while playing the pack file is
     *   file-absolute, and composing it again would double-add
     *   the offset on every reopen. (An episode-relative resume
     *   longer than the offset is indistinguishable from that
     *   case and keeps today's start; it never moves backwards.)
     * - FromZero / NeedsCalibration invent nothing: null.
     */
    fun initialStartMs(
        resolution: StartResolution,
        resumeMs: Long?,
        overrideMs: Long?,
    ): Long? {
        if (overrideMs != null && overrideMs > 0L) return null
        val at = resolution as? StartResolution.At ?: return null
        val resume = (resumeMs ?: 0L).coerceAtLeast(0L)
        val offsetMs = (at.positionMs - resume).coerceAtLeast(0L)
        if (overrideMs == null && resume > 0L && offsetMs > 0L &&
            resume >= offsetMs
        ) {
            return resume
        }
        return at.positionMs.coerceAtLeast(0L)
    }

    /** Build the report the backend persists into `cat_offsets` via record_offset(). */
    fun buildReport(
        target: PlayTarget,
        rendition: PlaybackRendition,
        episodeNumber: Int,
        offsetMs: Long,
        chapterTitle: String?,
    ): OffsetReport? {
        val workKey = target.workKey ?: return null
        return OffsetReport(
            workKey = workKey,
            seasonNumber = rendition.coverage.season,
            episodeNumber = episodeNumber,
            releaseLabel = rendition.print.label.orEmpty(),
            offsetSeconds = (offsetMs / 1000L).toInt().coerceAtLeast(0),
            chapterTitle = chapterTitle,
        )
    }
}
