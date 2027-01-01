package com.raddstream.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken

/**
 * One finished playback session, as the phone reports it — the beacon the
 * host-ranking work reads.
 *
 * The five fields the ranking needs, and nothing else: the session id (a
 * random UUID, never an install id), the opaque play handle (resolved to a
 * host server-side from its own ledger, then discarded), the rung it played
 * at, what the player measured while it played, how it ended, and the coarse
 * network class. No title, no query, no position, no device.
 *
 * Two deliberate absences. There is no per-segment list: the beacon is one
 * summary per session, batched onto the next progress write, never one POST
 * per segment. And there is no `mtp` field: the server derives measured
 * throughput from `bytes` over `loadMs` — the components, not a ratio —
 * because a mean of ratios is not the ratio of sums. `br` is the rung's
 * nominal bitrate (the player's own table), validated server-side and not
 * stored today; the band already names the rung, and the ranking slice adds
 * a column when it needs measured-vs-nominal.
 *
 * `ttfbMs` is the first media load's wall time — the closest Media3 1.3.1
 * exposes to time-to-first-byte through AnalyticsListener. The true TTFB
 * (headers received) is not observable there, so the field is named for
 * what it measures and the server buckets it rather than trusting it to
 * the millisecond. Zero means no media load happened (abandoned before the
 * player moved a byte), which is the absence of a measurement, not a fast
 * load — the server keeps it out of the fast bucket.
 */
data class PlaybackBeacon(
    /** Random per-session id. Never an install id, never stored server-side. */
    @SerializedName("sid") val sid: String,
    /** The opaque play handle. Resolved server-side, never stored. */
    @SerializedName("stream_id") val streamId: String,
    /** The rung it played at: "480p", "1080p", … */
    @SerializedName("band") val band: String,
    /** The rung's nominal bitrate in bps, from the player's own table. */
    @SerializedName("br") val brBps: Long,
    /** Total media bytes the player loaded in this session. */
    @SerializedName("bytes") val bytesTotal: Long,
    /** Total wall time of those loads, in milliseconds. */
    @SerializedName("load_ms") val loadMsTotal: Long,
    /** First media load's wall time in milliseconds; 0 when none happened. */
    @SerializedName("ttfb_ms") val ttfbMs: Long,
    /** Rebuffer stalls after the first frame. */
    @SerializedName("stalls") val stalls: Int,
    /** Total milliseconds spent rebuffering after the first frame. */
    @SerializedName("rebuffer_ms") val rebufferMs: Long,
    /** "played" | "failed" | "abandoned" — see [PlaybackBeaconOutcomes]. */
    @SerializedName("outcome") val outcome: String,
    /** Closed error class when it failed, else null. See [PlaybackBeaconErrors]. */
    @SerializedName("error") val error: String?,
    /** "wifi" | "mobile" | "none" — the coarse transport, never a carrier. */
    @SerializedName("net") val net: String,
    /** HTTP status beside the error class (403 vs 404 vs 429 rank
     *  differently); 0 = none arrived / old stored beacon. */
    @SerializedName("http_status") val httpStatus: Int = 0,
    /** Tap/load-start to first rendered frame, ms. Null = no frame
     *  landed (failed/abandoned) or an old stored beacon: the server
     *  treats a "played" claim without it as a mint claim, never a
     *  play, so it cannot move ranking. */
    @SerializedName("first_frame_ms") val firstFrameMs: Long? = null,
    /** True for the early "this copy really played" snapshot sent
     *  seconds after the first frame (same sid as the final beacon
     *  for the session, when one follows). Ranking must count a
     *  sid once: the early beacon proves the play promptly so the
     *  next viewer ranks this copy high; a later final beacon with
     *  the same sid only adds how it ended (stalls/error). */
    @SerializedName("early") val early: Boolean = false,
) {
    /**
     * The store's form: Gson, not the framework's `org.json` — the framework
     * classes are stubs on the JVM, so a unit test that round-trips a beacon
     * would throw before it asserted anything. Gson is a real dependency
     * here, and the same object the sync layer sends.
     */
    fun toJsonString(): String = BEACON_GSON.toJson(this)

    companion object {
        private val BEACON_GSON = Gson()

        /**
         * A stored entry that no longer decodes — or decodes to a shape
         * missing a required field — is null, never trusted. Gson builds
         * with unsafe allocation, so a `{}` decodes "successfully" to an
         * object whose non-null fields are null at runtime; the validity
         * check below is what catches that, and its null dereference is
         * caught by the same `runCatching`.
         */
        fun fromJsonString(raw: String): PlaybackBeacon? = runCatching {
            BEACON_GSON.fromJson(raw, PlaybackBeacon::class.java)?.takeIf(::isValid)
        }.getOrNull()

        fun listToJsonString(beacons: List<PlaybackBeacon>): String =
            BEACON_GSON.toJson(beacons)

        fun listFromJsonString(raw: String): List<PlaybackBeacon> = runCatching {
            val type = object : TypeToken<List<PlaybackBeacon>>() {}.type
            BEACON_GSON.fromJson<List<PlaybackBeacon>>(raw, type)
                ?.filter(::isValid) ?: emptyList()
        }.getOrDefault(emptyList())

        private fun isValid(beacon: PlaybackBeacon): Boolean {
            // Fallback lane: anonymous link/band/class+status only.
            // Closed vocabularies, an opaque handle (never a URL),
            // a plain band label, sane numbers — anything else is a
            // poisoned/legacy row and is dropped, never sent.
            if (beacon.sid.isBlank() || beacon.sid.length > 64) return false
            if (beacon.streamId.isBlank() || beacon.streamId.length > 128) return false
            if (beacon.streamId.contains("://") ||
                beacon.streamId.any { it.isWhitespace() }
            ) return false
            if (!beacon.band.matches(Regex("(?i)(sd|hd|fhd|full hd|4k|uhd|unspecified|[0-9]{3,4}p)"))) {
                return false
            }
            if (beacon.outcome !in setOf(
                    PlaybackBeaconOutcomes.PLAYED,
                    PlaybackBeaconOutcomes.FAILED,
                    PlaybackBeaconOutcomes.ABANDONED,
                )
            ) return false
            if (beacon.error != null && beacon.error !in setOf(
                    PlaybackBeaconErrors.NETWORK, PlaybackBeaconErrors.TIMEOUT,
                    PlaybackBeaconErrors.HTTP_STATUS, PlaybackBeaconErrors.PARSE,
                    PlaybackBeaconErrors.DECODE, PlaybackBeaconErrors.DRM,
                    PlaybackBeaconErrors.UNKNOWN,
                )
            ) return false
            if (beacon.net !in setOf(
                    PlaybackBeaconNetworks.WIFI,
                    PlaybackBeaconNetworks.MOBILE,
                    PlaybackBeaconNetworks.NONE,
                )
            ) return false
            if (beacon.httpStatus != 0 && beacon.httpStatus !in 100..599) return false
            if (beacon.firstFrameMs != null &&
                beacon.firstFrameMs !in 0..300_000L) return false
            return beacon.brBps >= 0 && beacon.bytesTotal >= 0 &&
                beacon.loadMsTotal >= 0 && beacon.ttfbMs >= 0 &&
                beacon.stalls >= 0 && beacon.rebufferMs >= 0
        }
    }
}

/** The outcomes a session may end in. "played" means a first frame landed. */
object PlaybackBeaconOutcomes {
    const val PLAYED = "played"
    const val FAILED = "failed"
    const val ABANDONED = "abandoned"
}

/** The closed error classes a beacon may carry. Network/timeout/http_status
 *  are the host-owned refusals; parse/decode/drm never blame the host. */
object PlaybackBeaconErrors {
    const val NETWORK = "network"
    const val TIMEOUT = "timeout"
    const val HTTP_STATUS = "http_status"
    const val PARSE = "parse"
    const val DECODE = "decode"
    const val DRM = "drm"
    const val UNKNOWN = "unknown"
}

/** The network classes a beacon may name. */
object PlaybackBeaconNetworks {
    const val WIFI = "wifi"
    const val MOBILE = "mobile"
    const val NONE = "none"
}

/**
 * The phone-side half of the beacon: finished sessions wait here for the
 * next progress write, exactly like the usage counters ride it.
 *
 * A queue, not a counter: one entry per session, capped at [MAX_PENDING] —
 * the server caps a submission at 20, so a longer queue would only ever
 * shed its oldest entries on arrival. Recording is gated on the viewer's
 * analytics consent, the same gate the counters use: a declined or
 * unanswered consent records nothing, so a later "yes" never flushes
 * sessions from before the answer.
 *
 * Storage is SharedPreferences, not DataStore, for the same reason the
 * counters use it: the player calls [record] from threads that cannot
 * suspend, and the write is a synchronous commit. The values are one small
 * JSON array, never identifiers beyond the random session id, so the
 * simpler store costs nothing in privacy. [acknowledge] removes exactly the
 * sessions a report carried, so a session recorded between the snapshot and
 * the acknowledgement survives instead of being eaten.
 */
class PlaybackBeaconQueue(
    private val store: PlaybackBeaconStore,
    private val gate: () -> Boolean,
) {
    companion object {
        const val MAX_PENDING = 20
    }

    @Synchronized
    fun record(beacon: PlaybackBeacon) {
        if (!gate()) return
        store.enqueue(beacon)
    }

    /** Consent/panel OFF erases everything queued, atomically vs record. */
    @Synchronized
    fun clear() {
        val pending = store.snapshot()
        if (pending.isNotEmpty()) store.acknowledge(pending)
    }

    fun takePending(): List<PlaybackBeacon> = store.snapshot()

    fun acknowledge(sent: List<PlaybackBeacon>) {
        if (sent.isNotEmpty()) store.acknowledge(sent)
    }
}

/** Synchronous beacon storage: enqueue, read, remove-by-session. */
interface PlaybackBeaconStore {
    fun enqueue(beacon: PlaybackBeacon)
    fun snapshot(): List<PlaybackBeacon>
    fun acknowledge(sent: List<PlaybackBeacon>)
}

/**
 * The pending beacons, one JSON array in a private preferences file. Every
 * write is a synchronous `commit()`: the player records from threads that
 * cannot suspend, and a beacon is small enough that the disk write is not
 * a jank risk. A malformed entry on read is dropped, never allowed to wedge
 * the queue — a corrupt row costs one session, not the whole report.
 */
class SharedPreferencesPlaybackBeaconStore(context: Context) : PlaybackBeaconStore {
    private val prefs = context.getSharedPreferences(
        "radd_playback_beacons",
        Context.MODE_PRIVATE,
    )

    // APK4740: record now lands on a background thread while a
    // flush snapshots/acknowledges from another — every store
    // touch serialises on this lock, never on the main thread.
    @Synchronized
    override fun enqueue(beacon: PlaybackBeacon) {
        val kept = (snapshotLocked() + beacon)
            .takeLast(PlaybackBeaconQueue.MAX_PENDING)
        putAll(kept)
    }

    @Synchronized
    override fun snapshot(): List<PlaybackBeacon> = snapshotLocked()

    private fun snapshotLocked(): List<PlaybackBeacon> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return PlaybackBeacon.listFromJsonString(raw)
    }

    @Synchronized
    override fun acknowledge(sent: List<PlaybackBeacon>) {
        val sentIds = sent.map { it.sid }.toSet()
        putAll(snapshotLocked().filterNot { it.sid in sentIds })
    }

    private fun putAll(beacons: List<PlaybackBeacon>) {
        prefs.edit().putString(KEY, PlaybackBeacon.listToJsonString(beacons)).commit()
    }

    companion object {
        private const val KEY = "pending"
    }
}

/**
 * The process-wide holder for the beacon queue, mirroring [Telemetry]: one
 * volatile store, built once, read from the player service and the sync
 * repository. Nothing is recorded before [init] — and nothing is recorded
 * at all until the viewer said yes to analytics, because the queue's gate
 * reads [Telemetry.consentAccepted].
 */
object PlaybackBeacons {
    private var queue: PlaybackBeaconQueue? = null

    // Panel kill switch, fail-closed until persisted config loads.
    // Beacons need BOTH viewer consent AND the panel leg
    // (ranking_beacon_enabled == 1, or legacy future_tracking == 1;
    // see PanelKnobs.beaconPanelAllowed). Consent default unchanged.
    @Volatile private var panelTrackingEnabled = false

    fun gateOpen(): Boolean = gateOpen(Telemetry.consentAccepted, panelTrackingEnabled)

    internal fun gateOpen(consent: Boolean, panel: Boolean): Boolean = consent && panel

    fun setPanelTracking(enabled: Boolean) {
        panelTrackingEnabled = enabled
        if (!enabled) clearPending()
    }

    fun clearPending() {
        runCatching { queue?.clear() }
    }
    @Volatile private var appContext: Context? = null

    /**
     * APK4740 telemetry late + main-thread block: [record] used to
     * synchronous-commit SharedPreferences on the caller's thread
     * (the player service runs on Main) and then wait for the next
     * progress write — guests/local copies never reached one, so
     * beacons sat for a whole session. Recording now serialises on
     * one background thread (commit stays durable, off Main), then
     * pokes [flushTrigger] so the sync layer sends promptly,
     * signed in or not. Playback never waits on either step.
     */
    private val recordExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "radd-beacon-record").apply { isDaemon = true }
    }

    @Volatile
    var flushTrigger: (() -> Unit)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (queue == null) {
            queue = PlaybackBeaconQueue(
                SharedPreferencesPlaybackBeaconStore(context),
                gate = { gateOpen() },
            )
        }
    }

    fun record(beacon: PlaybackBeacon) {
        val q = queue ?: return
        recordExecutor.execute {
            runCatching { q.record(beacon) }
            runCatching { flushTrigger?.invoke() }
        }
    }

    /** The pending beacons to ride the next progress report, if any. */
    fun takePending(): List<PlaybackBeacon> = queue?.takePending() ?: emptyList()

    /** Forget exactly the beacons a beacon report carried, once it landed. */
    fun acknowledge(sent: List<PlaybackBeacon>) {
        queue?.acknowledge(sent)
    }

    /** Anonymous per-install token for the beacon header, or null.
     *  Random UUID in app-private storage; server stores its hash
     *  only. Never an account, never a hardware id. */
    suspend fun deviceToken(): String? =
        appContext?.let {
            runCatching { DeviceIdentity.deviceToken(it) }
                .getOrNull()?.takeIf { t -> t.isNotBlank() }
        }
}
