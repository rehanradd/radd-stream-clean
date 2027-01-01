package com.raddstream.app.player

import com.raddstream.app.data.PlaybackBeacon
import com.raddstream.app.data.PlaybackBeaconErrors
import com.raddstream.app.data.PlaybackBeaconNetworks
import com.raddstream.app.data.PlaybackBeaconOutcomes
import java.util.UUID

/**
 * One playback session's measurements, accumulated from the player's own
 * callbacks and finished into a [PlaybackBeacon] when the load ends.
 *
 * The sources are the ones the player already has, nothing new invented:
 * Media3's load statistics (bytes + wall time per finished/cancelled media
 * load — the same samples the auto-quality director eats), the playback
 * state machine (first frame, buffering, end), and the player error. No
 * per-segment tracking exists to wire: the player cannot supply it, so the
 * beacon does not ask for it.
 *
 * Outcome is decided at finish, from what the load did:
 * - an error (or a start timeout) was recorded → "failed";
 * - a first frame landed and nothing failed → "played" — including a load
 *   superseded by a rung change after it played, which delivered video and
 *   was not abandoned by the viewer;
 * - replaced before any frame, with no error → "abandoned".
 *
 * A stall is buffering *after* the first frame: the initial buffering
 * before anything renders is the start, not a stall, and is never counted.
 * A kept copy played from disk has no host to rank, so the service never
 * starts a session for one — this class does not need to know that.
 *
 * Threading: every call comes from the player's main-thread callbacks and
 * the service's own scope, which is the only writer. [start] finalises the
 * previous session first and returns it, so a failover hop or a rung change
 * never silently drops the load it replaces.
 */
class PlaybackBeaconRecorder(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val newSid: () -> String = { UUID.randomUUID().toString() },
) {
    private data class Session(
        val sid: String,
        val streamId: String,
        val band: String,
        val brBps: Long,
        val net: String,
        var firstLoadMs: Long? = null,
        var bytesTotal: Long = 0,
        var loadMsTotal: Long = 0,
        var stalls: Int = 0,
        var rebufferMs: Long = 0,
        var bufferingSinceMs: Long? = null,
        var firstFrameSeen: Boolean = false,
        var startedAtMs: Long = 0L,
        var firstFrameMs: Long? = null,
        var errorCode: String? = null,
        var httpStatus: Int = 0,
        var earlySent: Boolean = false,
    )

    private var current: Session? = null

    /**
     * Begin measuring a load, finalising the previous one first. Returns the
     * previous session's beacon, if it had one — the caller records it.
     */
    fun start(streamId: String, band: String, brBps: Long, net: String): PlaybackBeacon? {
        val finished = finishCurrent()
        current = Session(
            sid = newSid(),
            streamId = streamId,
            band = band,
            brBps = brBps,
            net = net,
            startedAtMs = nowMs(),
        )
        return finished
    }

    /** One finished or cancelled media load: bytes moved in wall time. */
    fun noteLoadSample(bytesLoaded: Long, loadDurationMs: Long) {
        val session = current ?: return
        if (bytesLoaded < 0 || loadDurationMs < 0) return
        if (session.firstLoadMs == null) session.firstLoadMs = loadDurationMs
        session.bytesTotal += bytesLoaded
        session.loadMsTotal += loadDurationMs
    }

    /** The first frame landed: the start is over, and stalls count from here.
     *  First-frame time is measured once, from this load's start. */
    fun noteFirstFrame() {
        val session = current ?: return
        if (session.firstFrameSeen) return
        session.firstFrameSeen = true
        session.firstFrameMs = (nowMs() - session.startedAtMs)
            .coerceAtLeast(0L)
    }

    /** Buffering began. Only counts when a frame has already landed. */
    fun noteBufferingStarted() {
        val session = current ?: return
        if (!session.firstFrameSeen) return
        if (session.bufferingSinceMs == null) session.bufferingSinceMs = nowMs()
    }

    /** Buffering ended: close the stall, if one was open. */
    fun noteBufferingEnded() {
        val session = current ?: return
        val since = session.bufferingSinceMs ?: return
        session.bufferingSinceMs = null
        session.rebufferMs += (nowMs() - since).coerceAtLeast(0L)
        session.stalls += 1
    }

    /** A player error killed or hurt this load. The first error wins. */
    fun noteError(code: String, httpStatus: Int = 0) {
        val session = current ?: return
        // Closed class + status only: raw message/URL never rides.
        val closed = code.takeIf {
            it in setOf(
                PlaybackBeaconErrors.NETWORK, PlaybackBeaconErrors.TIMEOUT,
                PlaybackBeaconErrors.HTTP_STATUS, PlaybackBeaconErrors.PARSE,
                PlaybackBeaconErrors.DECODE, PlaybackBeaconErrors.DRM,
                PlaybackBeaconErrors.UNKNOWN,
            )
        } ?: PlaybackBeaconErrors.UNKNOWN
        if (session.errorCode == null) {
            session.errorCode = closed
            session.httpStatus = httpStatus.takeIf { it in 100..599 } ?: 0
        }
    }

    /**
     * Early played proof: a first frame landed, no error, and the
     * caller verified the playhead really advanced. Returns the
     * snapshot beacon once per session (same sid as the final), or
     * null when not proven / already sent. Without this the only
     * "played" signal was finishCurrent() at load end, so a copy
     * watched for an hour taught ranking nothing until it ended —
     * and nothing at all if the process died first.
     */
    fun earlyPlayedBeacon(): PlaybackBeacon? {
        val session = current ?: return null
        if (!session.firstFrameSeen || session.errorCode != null) return null
        if (session.earlySent) return null
        session.earlySent = true
        return snapshot(session, PlaybackBeaconOutcomes.PLAYED, early = true)
    }

    /** Retract a noted error: it belonged to a leg that was dropped
     *  (native subtitle sidecar), not to the copy being ranked. */
    fun clearError() {
        current?.let { it.errorCode = null; it.httpStatus = 0 }
    }

    /** A start timeout: the load hung with no first frame. Counts as a failure. */
    fun noteWatchdogTimeout() {
        noteError(PlaybackBeaconErrors.TIMEOUT)
    }

    /** Finish the current session now, with the outcome it earned. */
    fun finishCurrent(): PlaybackBeacon? {
        val session = current ?: return null
        current = null
        // A stall still open at finish counts: the session ended mid-buffer.
        session.bufferingSinceMs?.let { since ->
            session.bufferingSinceMs = null
            session.rebufferMs += (nowMs() - since).coerceAtLeast(0L)
            session.stalls += 1
        }
        val outcome = when {
            session.errorCode != null -> PlaybackBeaconOutcomes.FAILED
            session.firstFrameSeen -> PlaybackBeaconOutcomes.PLAYED
            else -> PlaybackBeaconOutcomes.ABANDONED
        }
        // Clean play already proven by the early beacon: a second
        // identical "played" would double-count the sid on a server
        // that does not dedupe. A final still rides when something
        // happened after the proof (error, stall, rebuffer) — that
        // is new truth about how the copy ended.
        if (session.earlySent && outcome == PlaybackBeaconOutcomes.PLAYED &&
            session.stalls == 0 && session.rebufferMs == 0L
        ) return null
        return snapshot(session, outcome, early = false)
    }

    private fun snapshot(session: Session, outcome: String, early: Boolean) =
        PlaybackBeacon(
            sid = session.sid,
            streamId = session.streamId,
            band = session.band,
            brBps = session.brBps,
            bytesTotal = session.bytesTotal,
            loadMsTotal = session.loadMsTotal,
            ttfbMs = session.firstLoadMs ?: 0L,
            stalls = session.stalls,
            rebufferMs = session.rebufferMs,
            outcome = outcome,
            error = session.errorCode,
            net = session.net,
            httpStatus = session.httpStatus,
            firstFrameMs = session.firstFrameMs,
            early = early,
        )
}

/**
 * Beacon band truth: a known band spelling normalises to the
 * closed beacon vocabulary; anything else (blank, Auto, Standard,
 * unknown-quality copy) is "unspecified", never a reason to drop
 * the session. Unknown-quality copies are exactly the ones whose
 * play/fail outcome ranking most needs to learn.
 */
fun beaconBandFor(rawBand: String?): String {
    val key = rawBand?.trim()?.lowercase().orEmpty()
    return when {
        key in setOf("sd", "hd", "fhd", "full hd", "4k", "uhd", "unspecified") -> key
        key == "fullhd" -> "fhd"
        Regex("""^(\d{3,4})p$""").matches(key) -> key
        Regex("""^(\d{3,4})$""").matches(key) -> key + "p"
        else -> "unspecified"
    }
}

/** Nominal bitrate for a beacon band; unknown band claims none. */
fun beaconBitrateFor(rawBand: String?): Long {
    val band = beaconBandFor(rawBand)
    return if (band == "unspecified") 0L
        else AdaptiveQualitySwitcher.nominalBitrateFor(band)
}

/**
 * Log-safe beacon line: outcome/band/error/http/timing only.
 * Session id and stream handle stay out of logcat.
 */
fun PlaybackBeacon.diagnosticSummary(): String =
    "outcome=" + outcome + " band=" + band +
        " error=" + (error ?: "none") + " http=" + httpStatus +
        " firstFrameMs=" + (firstFrameMs ?: -1L) +
        " stalls=" + stalls + " rebufferMs=" + rebufferMs +
        " bytes=" + bytesTotal + " loadMs=" + loadMsTotal +
        " net=" + net

/** The beacon's network class for a probe answer. Metered roaming is cellular. */
fun beaconNetFor(networkClass: com.raddstream.app.data.cache.NetworkClass): String = when (networkClass) {
    com.raddstream.app.data.cache.NetworkClass.WIFI -> PlaybackBeaconNetworks.WIFI
    com.raddstream.app.data.cache.NetworkClass.MOBILE,
    com.raddstream.app.data.cache.NetworkClass.METERED_ROAMING -> PlaybackBeaconNetworks.MOBILE
    com.raddstream.app.data.cache.NetworkClass.NONE -> PlaybackBeaconNetworks.NONE
}
