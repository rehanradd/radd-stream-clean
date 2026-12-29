package com.raddstream.app.player

import com.raddstream.app.player.audio.GainSplit
import com.raddstream.app.player.audio.splitTotalGain
import kotlin.math.roundToInt

/*
 * ─────────────────────────────────────────────────────────────────────────────
 *  THE WIRING LAYER — player state in, policy inputs out
 * ─────────────────────────────────────────────────────────────────────────────
 * The four policy classes next to this file (AudioBoost, AudioTrackMatcher,
 * AdaptiveQualitySwitcher, BingePreloader) are deliberately Android-free, and the
 * player around them is deliberately not. This file is the seam: it holds no rule of its
 * own beyond the two stated on the objects below (the audio-language reduction, the subtitle
 * `Off` row), only the reduction from what Media3 reports to what a rule consumes, plus
 * the small amount of state a rule needs but refuses to own (the fire-once set, the
 * staged ladder, "which rung are we actually playing").
 *
 * Everything here is plain Kotlin, so the seam itself is JVM-unit-testable:
 * PlayerPolicyBridgeTest exercises these reductions without a device.
 *
 * The rule that governs all of it: a value leaves this file only when the player can
 * really act on it. Where the platform caps a request, the cap is applied here and the
 * UI is given the honest sentence, never the aspiration.
 */

/**
 * One track reduced to what a language decision needs. Mirrors
 * [AudioCandidate] but is owned by the seam, because the player's own row type carries
 * a Media3 `TrackGroup` and a seam that needs a device to test is a seam nobody trusts.
 *
 * Audio in the name, language in the fields: a text track offers exactly the same three
 * facts (an address, a declared tag, a human label), so the subtitle preference reuses
 * these rows instead of growing a second row type that happens to have the same shape.
 */
data class AudioTrackRow(
    val id: String,
    val language: String? = null,
    val label: String? = null,
    val selected: Boolean = false,
    val supported: Boolean = true,
)

/**
 * The audio-language preference applied to real track lists: [pickPreferred] for
 * "what should be playing", [nextInCycle] for "what the cycle button does next".
 * Both delegate every judgement to [AudioTrackMatcher]; this object only converts.
 */
/**
 * B3634 truth rule, 3714 lag fix: a SUPPORTED intent the viewer just
 * picked stays checked while Media3's report catches up — adopting the
 * stale report flipped the highlight back to the old track for a beat
 * after every tap. An intent Media3 cannot honour (unsupported row,
 * stale id from a previous file) still yields to the reported truth,
 * and no selected row means Off/none — never re-adopt a default over
 * an Off pick. Custom overlay subtitles: Media3 cannot report them.
 */
fun reconcileSelectedTrackId(intentId: String?, rows: List<AudioTrackRow>, customOverlayLoaded: Boolean = false): String? =
    when {
        // A loaded overlay owns the check only while the intent
        // actually names that overlay (bundle/custom id, never a
        // native row id or null): a stale custom flag must not
        // check a native row Media3 did not select, nor hide the
        // native track that is really playing.
        customOverlayLoaded && intentId != null &&
            rows.none { it.id == intentId } -> intentId
        // 3856 truth: Media3's actual selection wins over intent.
        // Keeping intent checked Hindi while another language played.
        rows.any { it.selected } -> rows.firstOrNull { it.selected }?.id
        intentId != null && rows.any { it.id == intentId && it.supported } -> intentId
        else -> null
    }

/** One row per label, keeping selected, else supported — an unsupported
 *  Hindi first row must not hide a playable Hindi row behind dedup. */
fun <T> dedupeTrackRows(rows: List<T>, label: (T) -> String, selected: (T) -> Boolean, supported: (T) -> Boolean): List<T> =
    rows.groupBy { label(it).lowercase() }.values.map { group ->
        group.firstOrNull(selected) ?: group.firstOrNull(supported) ?: group.first()
    }

/**
 * Dedupe identity for a track row: every dimension that makes two
 * tracks a different choice keeps them separate — declared tag,
 * raw muxer label, exact channel count, exact role flags (plus a
 * commentary word in the raw label), and codec family. Only rows
 * identical on ALL of them collapse (true duplicates). Same-tag
 * Hindi/English dubs, 5.1 vs 7.1 vs stereo, commentary vs main,
 * and "Hindi Dubbed" vs "Hindi Original" are different rows and
 * must never merge into one checked row.
 */
fun trackDedupeKey(option: TrackUiOption): String {
    val raw = option.rawLabel?.trim()?.lowercase()
        ?.replace(Regex("\\s+"), " ").orEmpty()
    val tag = AudioTrackMatcher.canonicalLanguageCode(option.language)
        ?: option.language?.trim()?.lowercase().orEmpty()
    val channels = when {
        option.channelCount > 0 -> option.channelCount.toString() + "ch"
        raw.contains("7.1") -> "8ch"
        raw.contains("5.1") -> "6ch"
        raw.contains("stereo") -> "2ch"
        raw.contains("mono") -> "1ch"
        else -> ""
    }
    val role = option.roleFlags.toString() +
        if (raw.contains("commentary")) "+commentary" else ""
    val codec = option.codecs?.substringBefore('.')?.lowercase().orEmpty()
    return listOf(
        tag, raw, channels, role, codec,
        // Untagged + unlabeled rows are told apart by their
        // numbered display label (Sound 1 vs Sound 2).
        if (tag.isEmpty() && raw.isEmpty()) option.label.lowercase() else "",
    ).joinToString("|")
}

/** Display suffix keeping 5.1/stereo/commentary distinct in the row label. */
fun trackLabelSuffix(option: TrackUiOption): String {
    val parts = mutableListOf<String>()
    val raw = option.rawLabel.orEmpty()
    when {
        option.channelCount >= 6 || raw.contains("5.1") -> parts.add("5.1")
        option.channelCount == 2 || raw.contains("stereo", ignoreCase = true) -> parts.add("Stereo")
    }
    if (option.roleFlags and 8 != 0 || raw.contains("commentary", ignoreCase = true)) {
        parts.add("Commentary")
    }
    return if (parts.isEmpty()) "" else " (" + parts.joinToString(", ") + ")"
}

/**
 * MovieBox subtitle logic (owner clips 24 Dec): the language sheet puts
 * English first and highlighted, then the viewer's own languages, so a
 * Chinese/Korean drama viewer finds English subtitles in one glance
 * instead of hunting the muxer's row order. Order: English, Urdu,
 * Hindi, Punjabi, then every other known language A-Z, unknown last.
 * Stable within a rank; selection/checkmark logic is untouched.
 */
fun <T> orderSubtitleRows(rows: List<T>, language: (T) -> String?, label: (T) -> String): List<T> {
    val rank = mapOf("eng" to 0, "urd" to 1, "hin" to 2, "pan" to 3)
    return rows.sortedWith(
        compareBy<T> { row ->
            val code = AudioTrackMatcher.canonicalLanguageCode(language(row))
                ?: AudioTrackMatcher.canonicalLanguageCode(label(row))
            rank[code] ?: if (code == null) 99 else 10
        }.thenBy { label(it).lowercase() },
    )
}

object AudioTrackPolicy {

    fun candidates(rows: List<AudioTrackRow>): List<AudioCandidate> =
        rows.map { AudioCandidate(it.id, it.language, it.label, it.selected, it.supported) }

    /** The id to select, or null meaning "leave the player's own choice alone". */
    fun pickPreferred(rows: List<AudioTrackRow>, preferred: String?, fallback: String? = null): String? =
        // Owner order Hindi > Urdu (region fallback) > English.
        AudioTrackMatcher.match(
            candidates(rows), preferred, fallback,
            secondFallback = englishSecondFallback(preferred),
        )

    /**
     * B2 (player-universality): the BCP-47 tag for Media3's track
     * selector for this preference, or null when there is no standing
     * preference to hand over — the selector then keeps its own pick.
     */
    /** 3856: desired track id regardless of selected flags (see matcher). */
    fun pickPreferredForced(rows: List<AudioTrackRow>, preferred: String?, fallback: String? = null): String? =
        AudioTrackMatcher.matchForced(
            candidates(rows), preferred, fallback,
            secondFallback = englishSecondFallback(preferred),
        )

    // Lane4: Hindi > Urdu > English and Urdu > Hindi > English.
    private fun englishSecondFallback(preferred: String?): String? =
        if (AudioTrackMatcher.canonicalLanguageCode(preferred) in setOf("hin", "urd")) "English" else null

    fun preferredAudioLanguageTag(preference: String?): String? =
        AudioTrackMatcher.preferredAudioLanguageTag(preference)

    /**
     * The ordered BCP-47 list for Media3's selector: the standing
     * preference first, its Hindi/Urdu pair second, so a rebuilt
     * item on an Urdu-only file starts in Urdu instead of waiting
     * for the tracks report to correct a wrong first pick. English
     * stays out of the selector list — it is the matcher's last
     * resort after a report, not a standing preference.
     */
    fun preferredAudioLanguageTags(preference: String?, fallback: String?): List<String> =
        listOfNotNull(
            AudioTrackMatcher.preferredAudioLanguageTag(preference),
            AudioTrackMatcher.preferredAudioLanguageTag(fallback),
        ).distinct()

    /** The id to select when the user cycles, or null when cycling is not worth offering. */
    fun nextInCycle(rows: List<AudioTrackRow>, currentId: String?): String? =
        AudioTrackMatcher.cycle(candidates(rows), currentId)

    /** True when a cycle control would actually change the sound. */
    fun canCycle(rows: List<AudioTrackRow>): Boolean =
        rows.count { it.supported } >= 2

    /** The English name for a language tag, when this catalog knows it; null otherwise. */
    fun nameFor(tag: String?): String? = AudioTrackMatcher.displayName(tag)
}

/**
 * The three things the subtitle-language preference can honestly ask of the text tracks.
 *
 * Three, not two, because "Off" is a wish rather than an absence: the Settings row means
 * "no subtitles", which is an action with a visible result, while "nothing matched" means
 * the app has no business touching what the player already chose. Collapsing those two into
 * a nullable id would make one of them a lie.
 */
sealed interface SubtitleTrackDecision {
    /** Select this text track id — the preference found its track. */
    data class Select(val id: String) : SubtitleTrackDecision

    /** Disable text: the viewer asked for no subtitles. */
    data object TurnOff : SubtitleTrackDecision

    /** Change nothing — nothing matched, or the match is already playing. */
    data object LeaveAlone : SubtitleTrackDecision
}

/**
 * The subtitle-language preference applied to real text tracks.
 *
 * It owns NO string matching. [AudioTrackMatcher] already knows that a preference spelled
 * "Hindi" belongs to a track tagged "hi" and that a label saying "[IN]" counts while
 * "Surrounded" does not — none of that is specific to audio, and a second table for
 * subtitles would be a second thing free to disagree with the first. What is specific to
 * subtitles is the `Off` row, so that is the only judgement made here.
 */
object SubtitleTrackPolicy {

    /**
     * What to do with the text tracks for [preferred], as the viewer spelled it (a BCP-47
     * tag or a name typed into the chip row).
     *
     * Null, blank and the literal `Off` all mean turn text off. The storage contract maps
     * the chip's "Off" to null before it is written, so the literal check is not rescuing a
     * leaked value — it is this function refusing to assume which caller spelled off which way.
     */
    fun decide(rows: List<AudioTrackRow>, preferred: String?): SubtitleTrackDecision {
        // "Player default" is an explicit viewer choice to keep the
        // player's own pick — it is not a language to match (matching
        // it found nothing and then turned a known-language selected
        // track off), and it is not Off.
        if (preferred?.trim().equals(PLAYER_DEFAULT, ignoreCase = true)) {
            return SubtitleTrackDecision.LeaveAlone
        }
        val wanted = preferred?.trim()?.takeIf { it.isNotEmpty() && !it.equals(OFF, ignoreCase = true) }
            ?: return SubtitleTrackDecision.TurnOff
        // 3582: English text track reported supported=false while
        // Media3 default-selected ak-twi; manual English pick rendered.
        // Text support flag must not veto the preferred language.
        // Prefer supported rows; unsupported text only as fallback
        // (3582 manual pick rendered despite flag). Never let an
        // unsupported first row hide a supported same-language row.
        // Supported first, unsupported fallback; all marked usable
        // for text (3582). Sorting, not filtering, keeps selected-
        // track and label fallbacks below working on every row.
        val usable = rows.sortedByDescending { it.supported }.map { it.copy(supported = true) }
        // Flow-never-stop subtitle chain: Hindi<->Urdu, then
        // English. English preference keeps 3677 rule (no Hindi
        // clutter when English missing). Explicit Off handled above.
        // APK4643: canonical codes are 3-letter (hin/urd); the old
        // hi/ur match never fired, so an Urdu/Hindi preference with
        // no Urdu/Hindi track never reached English subtitles.
        val chain = chainCodes(wanted).map { code ->
            if (code == AudioTrackMatcher.canonicalLanguageCode(wanted)) wanted
            else AudioTrackMatcher.displayName(code) ?: code
        }.ifEmpty { listOf(wanted) }
        // Chain stops at the first language PRESENT, selected or
        // not: match() returns null for an already-selected track,
        // and falling through would crown English over the Hindi
        // track already playing (CI51557086158).
        val picked = chain.firstNotNullOfOrNull { lang ->
            val present = AudioTrackMatcher.match(
                AudioTrackPolicy.candidates(
                    usable.map { it.copy(selected = false) },
                ),
                lang,
            ) ?: return@firstNotNullOfOrNull null
            AudioTrackMatcher.match(AudioTrackPolicy.candidates(usable), lang)
                ?: usable.firstOrNull { it.id == present }?.id
                ?: present
        }
            // Batch8 (3621 Ramparts): match() returns null when the
            // preferred track is already selected — but selected is
            // not rendering when the text renderer was disabled by an
            // earlier Off/overlay pick. Select it explicitly so the
            // caller re-enables the renderer.
            ?: usable.firstOrNull { row ->
                row.selected && (
                    AudioTrackMatcher.canonicalLanguageCode(row.language.orEmpty()) ==
                        AudioTrackMatcher.canonicalLanguageCode(wanted) ||
                        row.label?.trim().equals(wanted, ignoreCase = true)
                    )
            }?.id
            ?: usable.firstOrNull {
                !it.selected && it.label?.trim().equals(wanted, ignoreCase = true)
            }?.id
            ?: return if (usable.any { row ->
                    // 3677 truth: default English must not leave a
                    // Media3-default Hindi track rendering (and checked)
                    // when no English track exists. A selected track in
                    // a KNOWN different language turns off; an untagged
                    // selected track may be the wanted one, so it stays.
                    row.selected &&
                        AudioTrackMatcher.displayName(row.language) != null &&
                        AudioTrackMatcher.canonicalLanguageCode(row.language) !=
                        AudioTrackMatcher.canonicalLanguageCode(wanted)
                }
            ) {
                SubtitleTrackDecision.TurnOff
            } else {
                SubtitleTrackDecision.LeaveAlone
            }
        return SubtitleTrackDecision.Select(picked)
    }

    /**
     * APK4647: the subtitle chain as canonical codes, exact first.
     * One chain for native rows AND bundle/external rows: Detail
     * listed an Urdu external subtitle while the player crowned
     * native English, because the native decide() fell through
     * Urdu->Hindi->English and the bundle loader then saw a native
     * Select and never loaded the exact Urdu file. Rank, not
     * source, decides: exact Urdu anywhere beats Hindi/English
     * fallback anywhere; native wins a tie (no overlay fetch).
     */
    fun chainCodes(preferred: String?): List<String> {
        val wanted = preferred?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(OFF, ignoreCase = true) &&
                !it.equals(PLAYER_DEFAULT, ignoreCase = true)
        } ?: return emptyList()
        return when (AudioTrackMatcher.canonicalLanguageCode(wanted)) {
            "hin" -> listOf("hin", "urd", "eng")
            "urd" -> listOf("urd", "hin", "eng")
            else -> listOfNotNull(AudioTrackMatcher.canonicalLanguageCode(wanted))
        }
    }

    /** Chain position of one row (0 = exact preference), null = not in chain. */
    fun rowChainRank(row: AudioTrackRow, preferred: String?): Int? {
        val chain = chainCodes(preferred)
        if (chain.isEmpty()) return null
        val code = AudioTrackMatcher.canonicalLanguageCode(row.language)
            ?.takeIf { AudioTrackMatcher.displayName(it) != null }
            ?: AudioTrackMatcher.languageCodeFromLabel(row.label)
            ?: AudioTrackMatcher.canonicalLanguageCode(row.language)
        return chain.indexOf(code).takeIf { it >= 0 }
    }

    /** Best (lowest) chain rank across rows, null when none is in chain. */
    fun bestChainRank(rows: List<AudioTrackRow>, preferred: String?): Int? =
        rows.mapNotNull { rowChainRank(it, preferred) }.minOrNull()

    /**
     * True when a bundle/external row must win over the native rows:
     * strictly better chain rank (Urdu bundle over English native
     * fallback for an Urdu preference). A tie keeps native.
     */
    fun bundleBeatsNative(
        nativeRows: List<AudioTrackRow>,
        bundleRows: List<AudioTrackRow>,
        preferred: String?,
    ): Boolean {
        val bundle = bestChainRank(bundleRows, preferred) ?: return false
        val native = bestChainRank(nativeRows, preferred) ?: return true
        return bundle < native
    }

    /**
     * APK4647 Off state: the text renderer flag disagrees with the
     * pick being installed (disabled + a track, or enabled + Off).
     * The same-track / override-already shortcut in the player must
     * never skip the parameters write in that state — an installed
     * Urdu override under a disabled renderer read as Off checked
     * with no captions, and the shortcut kept it that way.
     */
    fun textRendererMismatch(textDisabled: Boolean, selectingTrack: Boolean): Boolean =
        textDisabled == selectingTrack

    /** The chip-row spelling of "no subtitles", matched case-insensitively above. */
    private const val OFF = "Off"

    /** The chip-row spelling of "keep the player's own pick". */
    private const val PLAYER_DEFAULT = "Player default"
}

/**
 * [BingePreloader] plus the fire-once set its contract makes the CALLER own.
 *
 * The policy is stateless on purpose, and the player's progress tick is delivered
 * hundreds of times per episode, so somebody has to remember that this episode already
 * asked for its successor. That somebody is this class: [tick] returns a
 * [BingePreloadDecision.PrefetchNextHead] at most once per handle, for the whole life of
 * the planner. A new episode means a new bundle, which means [reset].
 *
 * It does not execute anything — the caller decides what "prefetch" can honestly mean on
 * the engine boundary it has.
 */
class BingePrefetchPlanner(
    private val preloader: BingePreloader = BingePreloader(),
) {

    /** Handles whose preload SUCCEEDED — only success is fire-once (b3745). */
    private val succeeded = LinkedHashSet<String>()

    /** Handles attempted at the 50% mark and failed; retry due at 85%. */
    private val failedEarly = LinkedHashSet<String>()

    /** Handles with an attempt in flight (no duplicate concurrent pulls). */
    private val inFlight = LinkedHashSet<String>()

    /** Deferred seeds (thin buffer / Wi-Fi wait): retry time per handle. */
    private val deferredUntilMs = LinkedHashMap<String, Long>()

    /** Handles this planner already completed; exposed for diagnostics only. */
    fun alreadyRequested(): Set<String> = succeeded.toSet()

    fun tick(
        positionMs: Long,
        durationMs: Long,
        isSeries: Boolean,
        nextEpisodeHandle: String?,
        isPlaying: Boolean = true,
        isReady: Boolean = true,
        bufferedAheadMs: Long = BingePreloader.MIN_BUFFER_AHEAD_MS,
        nowMs: Long = 0L,
        preloadIntroBytes: Long = BingePreloader.DEFAULT_HEAD_BYTES,
    ): BingePreloadDecision {
        val handle = nextEpisodeHandle?.trim()?.takeIf { it.isNotEmpty() }
        if (handle != null && (handle in succeeded || handle in inFlight)) {
            return BingePreloadDecision.Idle(BingeSkipReason.ALREADY_REQUESTED)
        }
        // Lane 8: a deferred seed retries after its cooldown, never on
        // the next 200 ms progress tick (that re-probed in a loop).
        if (handle != null && nowMs < (deferredUntilMs[handle] ?: 0L)) {
            return BingePreloadDecision.Idle(BingeSkipReason.CURRENT_NOT_READY)
        }
        // b3745: first attempt at 50%, failed attempt retries at 85%.
        val threshold = if (handle != null && handle in failedEarly) {
            BingePreloader.THRESHOLD_PERCENT
        } else {
            EARLY_THRESHOLD_PERCENT
        }
        val decision = BingePreloader(targetHeadBytes = preloadIntroBytes, thresholdPercent = threshold).decide(
            BingePreloadState(
                positionMs, durationMs, isSeries, nextEpisodeHandle,
                isPlaying, isReady, bufferedAheadMs,
            ),
            succeeded,
        )
        if (decision is BingePreloadDecision.PrefetchNextHead) inFlight.add(decision.handle)
        return decision
    }

    /** Preload landed: fire-once from here. */
    fun markSuccess(handle: String) {
        inFlight.remove(handle)
        failedEarly.remove(handle)
        deferredUntilMs.remove(handle)
        succeeded.add(handle)
    }

    /**
     * Seed deferred (current buffer went thin / bytes must wait):
     * retry after [cooldownMs]. Lane 8: release also clears any
     * premature success mark, or the retry could never fire.
     */
    fun release(handle: String, nowMs: Long = 0L, cooldownMs: Long = DEFER_COOLDOWN_MS) {
        inFlight.remove(handle)
        succeeded.remove(handle)
        if (nowMs > 0L && cooldownMs > 0L) {
            deferredUntilMs[handle] = nowMs + cooldownMs
        } else {
            deferredUntilMs.remove(handle)
        }
    }

    /** Preload failed: an early (50%) failure retries at 85%; a late one is done. */
    fun markFailure(handle: String, positionMs: Long, durationMs: Long) {
        inFlight.remove(handle)
        deferredUntilMs.remove(handle)
        val late = durationMs > 0 && positionMs * 100L >= durationMs * BingePreloader.THRESHOLD_PERCENT
        if (late) succeeded.add(handle) else failedEarly.add(handle)
    }

    /** b3745 reconnect: a failed early attempt may retry at once, not wait for 85%. */
    fun onReconnect() {
        failedEarly.clear()
    }

    fun reset() {
        succeeded.clear()
        failedEarly.clear()
        inFlight.clear()
        deferredUntilMs.clear()
    }

    companion object {
        const val EARLY_THRESHOLD_PERCENT = 50
        /** Deferred-seed retry wait: long enough to stop tick churn. */
        const val DEFER_COOLDOWN_MS = 10_000L
    }
}

/**
 * One rung of the server's ladder, in the shape Auto needs: the band name the switcher
 * reasons about, the opaque handle of ours that plays it, and that rung's own silent
 * runner-ups (handles only, never addresses).
 */
data class LadderRung(
    val band: String,
    val streamId: String,
    val backupHandles: List<String> = emptyList(),
    /** The server's own quality-only caption for this rung ("Full HD · X264"); null = show the band. */
    val label: String? = null,
    /**
     * 2-button detail (Nov 2026): the measured size of this rung's file,
     * for the in-player quality sheet. Null when the server never named
     * one — the sheet omits the size rather than inventing it.
     */
    val sizeBytes: Long? = null,
    /**
     * 2-button detail (Nov 2026): whether this rung is an HLS playlist
     * stream (plays in this app only) or a direct file (plays in any
     * app). Null when the copy was never probed — the sheet claims
     * neither rather than guessing.
     */
    val isHls: Boolean? = null,
    /**
     * G1 (9 Dec 2026): the per-URL request headers the server served for
     * this rung's winning copy — the player sends them verbatim. Empty
     * when the server sent none, which keeps the old behaviour exactly.
     */
    val headers: Map<String, String> = emptyMap(),
    /** 3849: host label for this rung's copy, when known. Display only. */
    val hostName: String? = null,
    /**
     * 3941 flaw 4: server subtitle file-truth for this rung's copy
     * (`manifest_proven` / `manifest_proven_none` / null=unknown).
     * The CC sheet reads the playing rung's value; unknown never
     * reads as "no subtitles".
     */
    val subtitleTruth: String? = null,
    /**
     * Resolved protocol truth for this rung (`hls` | `dash` |
     * `progressive`), preserved from the ladder/bundle. [isHls]
     * alone cannot name DASH — a DASH rung staged with only
     * `isHls=true` (both manifests are INSTANT_STREAM) reached
     * the bundle as HLS, and with `isHls=false` as progressive.
     * Null = shape never proven; [isHls] is then the only word.
     */
    val protocol: String? = null,
    /** MIME riding beside [protocol] (`application/dash+xml`
     * for DASH); null when neither wire nor protocol names one. */
    val mimeType: String? = null,
    /** Expiry of this rung copy, epoch seconds, when the
     *  bundle or mint named one. Carried rung to rendition so
     *  a quality switch never resurrects an expired copy as
     *  durable. Null = expiry unknown, not proven durable. */
    val expiresAtEpochSeconds: Long? = null,
) {
    val usable: Boolean get() = band.isNotBlank() && streamId.isNotBlank()

    fun isExpired(nowEpochMillis: Long): Boolean =
        expiresAtEpochSeconds != null &&
            nowEpochMillis / 1000L >= expiresAtEpochSeconds

    /** The protocol every downstream door must believe: the
     * preserved word/MIME first, legacy [isHls] last. Pure. */
    val resolvedProtocol: String?
        get() = ladderProtocolFor(protocol, mimeType)
            // isHls=true proves HLS. isHls=false only proves
            // not-HLS (DASH, progressive or unknown) and null
            // proves nothing: neither may be relabelled
            // progressive. Unknown stays unknown.
            ?: if (isHls == true) "hls" else null

    /** MIME for [resolvedProtocol], canonical for manifests. */
    val resolvedMimeType: String?
        get() = ladderMimeFor(resolvedProtocol, mimeType)
}

/**
 * 3777: the band a failover handle actually landed on — the rung whose
 * own handle or backup list contains [handle]. Null when the handle is
 * not part of this ladder (a next-print outside the staged rungs).
 */
internal fun ladderBandForHandle(rungs: List<LadderRung>, handle: String?): String? {
    val wanted = handle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return rungs.firstOrNull { rung ->
        rung.streamId == wanted || wanted in rung.backupHandles
    }?.band
}

/**
 * [AdaptiveQualitySwitcher] plus the two pieces of context it deliberately does not hold:
 * which rungs exist, and which rung the player is actually on right now.
 *
 * Two callers share one instance through [PlayerSessionStore.autoQuality]: the service
 * feeds samples and asks for a rung, the ViewModel only reads [currentBand] and
 * [estimateBps] to display. Hence the volatile fields — a UI read must never be allowed
 * to disagree with the service that is switching.
 */
class AutoQualityDirector(
    private val switcher: AdaptiveQualitySwitcher = AdaptiveQualitySwitcher(),
) {

    private var rungs: List<LadderRung> = emptyList()

    @Volatile
    private var auto: Boolean = false

    /** The phone's thermal state, set by the service's PowerManager listener (API 29+). */
    @Volatile
    var thermalStatus: ThermalStatus = ThermalStatus.NONE

    @Volatile
    private var band: String? = null

    /**
     * Owner decision 15 Dec 2026: Auto chooses ONCE at start, then
     * locks the same quality + same link for the whole video. A
     * network drop never auto-switches a separate print (MP4/MKV/
     * direct); only a manual quality pick moves. Inside one HLS
     * manifest the locked band is pinned as a track override on every
     * tracks report (PlayerViewModel.applyManualVideoConstraint), so
     * Media3 ABR cannot ramp either. Product paths call [lock] right after
     * the start choice; configure() re-arms for the next title/pick.
     */
    @Volatile
    private var locked: Boolean = false

    val isLocked: Boolean get() = locked

    fun lock() { locked = true }

    /**
     * The stall step-down's one-way ceiling for this session: once repeated
     * stalls dropped the rung, Auto never climbs back above the rung it
     * dropped to — not while this title plays. Null until a stall step-down
     * fires; a new title or a manual quality change clears it.
     */
    private var sessionCeiling: String? = null

    /** Counts the buffering stalls that arm the step-down; reset per title. */
    private val stallTracker = StallStepDown()

    /**
     * When the last accepted real load sample arrived, in elapsed-realtime
     * milliseconds, passed in by the caller like the stall tracker's clock.
     * A fallback estimate is only fed while this is older than the quiet
     * window, so a real sample always takes precedence over the meter estimate.
     */
    private var lastRealSampleAtMs: Long = 0L

    /** The rung the director believes is playing, for the top-bar "Auto" label. */
    val currentBand: String? get() = band

    /** Smoothed throughput in bits/sec; 0 until a sample was accepted. */
    val estimateBps: Long get() = switcher.estimateBps

    /** Accepted samples in the switcher's ring — 0 means the estimate is not yet real. */
    val sampleCount: Int get() = switcher.acceptedSampleCount

    /**
     * Arm the director for one playback. [rungs] are the bands offered in the CURRENT
     * scope (server order), [startBand] the rung playback begins on, [auto] false when the
     * user picked a band by hand — a manual choice outranks any estimate, so the director
     * then reports [currentBand] and never proposes a move.
     *
     * Auto default (8 Dec 2026): when Auto is on, the director arms on the requested
     * start band — the device/network-aware default the ViewModel computed (phone
     * 720p, tablet 1080p, slow link 480p) — not the cheapest rung. Session 126
     * start-low armed on the cheapest rung so the first frame arrived fast; the
     * auto default supersedes it, and the step-up still climbs from evidence. A
     * start band missing from this ladder still falls back to the cheapest rung.
     */
    fun configure(rungs: List<LadderRung>, startBand: String?, auto: Boolean) {
        locked = false
        switcher.reset()
        stallTracker.reset()
        sessionCeiling = null
        lastRealSampleAtMs = 0L
        this.rungs = rungs.filter { it.usable }.distinctBy { it.band }
        this.auto = auto
        this.band = if (auto) {
            startBand?.takeIf { rungFor(it) != null }
                ?: this.rungs.minByOrNull { AdaptiveQualitySwitcher.nominalBitrateFor(it.band) }?.band
                ?: this.rungs.firstOrNull()?.band
        } else {
            startBand?.takeIf { rungFor(it) != null } ?: this.rungs.firstOrNull()?.band
        }
    }

    /** Movement gate: Auto on, movable ladder, and not locked after start. */
    fun isEnabled(): Boolean = auto && !locked && rungs.size >= 2

    /**
     * G5 (9 Dec 2026): whether Auto owns the choice, independent of rung
     * count. A single-rung ladder can never move, so [isEnabled] is false
     * there — but the start still belongs to Auto, and the service's start
     * swap (PlaybackService.autoStartBundle) must still run on it: a
     * one-rung staged ladder (a gated 720p) must not leave the bundle
     * playing its server-best 1080p rendition unmodified. A manual choice
     * is false here, so a tapped rung never takes the swap path.
     */
    fun isAuto(): Boolean = auto

    /** Feed one measured transfer. Returns false when the sample was refused or unused. */
    fun push(bytes: Long, elapsedMs: Long, nowMs: Long): Boolean {
        if (!isEnabled()) return false
        val accepted = switcher.push(bytes, elapsedMs)
        if (accepted) lastRealSampleAtMs = nowMs
        return accepted
    }

    /**
     * Feed the bandwidth meter's estimate as a FALLBACK sample (A4): a
     * fully-buffered progressive file loads nothing, so no load sample
     * arrives and the director's picture freezes. The estimate is only
     * accepted when no real load sample arrived within [quietForMs] — a
     * real sample always takes precedence, because [push] refreshes the
     * clock on every accepted transfer. A fallback sample is still a
     * sample in the switcher's ring, so the existing thresholds govern
     * any move: a healthy estimate holds the rung, and only an estimate
     * below the current rung's needs, sustained for the switcher's full
     * confirmation window, steps it down. Returns false when refused.
     */
    fun pushFallbackEstimate(bps: Long, nowMs: Long, quietForMs: Long): Boolean {
        if (!isEnabled()) return false
        if (bps <= 0L) return false
        if (nowMs - lastRealSampleAtMs < quietForMs) return false
        return switcher.pushEstimate(bps)
    }

    /** Buffering began mid-playback; ignored while Auto is off or no stall is being counted. */
    fun noteBufferingStarted(nowMs: Long) {
        if (isEnabled()) stallTracker.noteBufferingStarted(nowMs)
    }

    /** Buffering ended mid-playback; a long-enough stall counts toward the step-down. */
    fun noteBufferingEnded(nowMs: Long) {
        if (isEnabled()) stallTracker.noteBufferingEnded(nowMs)
    }

    /**
     * The rung a stall step-down wants now, or null when no step is due. A step is
     * due once the tracker counted enough stalls inside its window ([StallStepDown]):
     * the answer is one rung below the rung now playing, and taking it installs the
     * session ceiling at that rung — Auto never climbs back above it this title.
     * Null at the bottom of the ladder (nothing below to step to) and while Auto is
     * off; a manual band never moves on a stall.
     */
    fun stallStepDownTarget(): String? {
        if (!isEnabled()) return null
        if (!stallTracker.consumePendingStepDown()) return null
        val lower = lowerRungThan(band) ?: return null
        sessionCeiling = lower.band
        return lower.band
    }

    /**
     * Which rung Auto wants now, updating [currentBand] to the answer. Null when nothing
     * is armed. Calling this repeatedly is safe: the switcher's hysteresis keeps returning
     * the current rung inside the dead zone, which is what stops oscillation. The thermal
     * cap (Session 126) is applied after the pick, and only to a CLIMB: a hot phone never
     * climbs to a rung it cannot sustain, but the cap never forces a step down on its own
     * — a downgrade is the switcher's decision, on measured throughput, so playback is
     * never yanked down the moment the phone gets warm. The stall ceiling is applied
     * the same way, and to every pick, not just climbs: once repeated stalls dropped
     * the rung, the pick is capped at the rung it dropped to, so the switcher's
     * climb cannot undo the step-down in the same session.
     */
    fun targetBand(): String? {
        if (!isEnabled()) return band
        val next = switcher.pickBand(rungs.map { it.band }, band, true) ?: return band
        val current = band
        val capped = if (current == null ||
            AdaptiveQualitySwitcher.nominalBitrateFor(next) > AdaptiveQualitySwitcher.nominalBitrateFor(current)
        ) {
            ThermalCap.apply(next, ThermalCap.maxBandFor(thermalStatus))
        } else {
            next
        }
        band = ThermalCap.apply(capped, sessionCeiling)
        return band
    }

    /**
     * Correct the director to the truth from outside: the rung actually playing after a
     * switch that was refused, or after a failover moved playback by itself. Does not
     * discard the throughput history — the network picture is still valid, only the rung
     * assumption was wrong.
     */
    fun markPlaying(playingBand: String?) {
        band = playingBand?.takeIf { rungFor(it) != null } ?: band
    }

    fun rungFor(band: String?): LadderRung? =
        if (band == null) null else rungs.firstOrNull { it.band.equals(band, ignoreCase = true) }

    /** 3856: proven rung bands for refused-band fallback. */
    fun rungBands(): List<String> = rungs.map { it.band }

    /**
     * Salaar (2026-11-12): the best rung strictly below [band] — the step-down
     * target when the rung now playing is refused (the quality gate's 402). The
     * rungs arrive in server order, but the pick is by nominal bitrate, so an
     * unordered ladder still steps down to the highest rung cheaper than the
     * current one, never sideways and never up. Null when nothing below exists
     * (or the band is unknown), so the caller falls back to the failover plan.
     */
    fun lowerRungThan(band: String?): LadderRung? {
        // 3856: by height, so 540p sits between 720p and 480p. Lane10
        // made nominal bitrate read real heights, so any band with a
        // real height (1440p/360p/240p/2k...) is known here too: the
        // old fixed word list treated 1440p as 720p (stepping past
        // 1080p) and 360p as 720p (stepping UP to 480p on a refusal).
        // Only a truly unknown word = 720p nominal; null = none.
        val effective = if (band != null && BandFallbackPolicy.heightOf(band) == null) "720p" else band
        val lower = BandFallbackPolicy.nextLowerBand(effective, rungBands(), emptySet())
            ?: return null
        return rungFor(lower)
    }

    /** The handle of ours that plays [band]; null when that rung is not in this scope. */
    fun handleFor(band: String?): String? = rungFor(band)?.streamId

    /** Forget the throughput picture; call when a new media item starts. */
    fun reset() {
        switcher.reset()
        stallTracker.reset()
        sessionCeiling = null
    }
}

/**
 * Thermal states, mirroring `PowerManager`'s thermal-status values without importing
 * Android — the policy stays JVM-testable and the service translates the platform
 * constant into one of these. Only the two hot states cap the ladder: a warm phone
 * (LIGHT) is not a reason to drop quality, and the cap is a ceiling on climbs, never
 * a forced step down.
 */
enum class ThermalStatus { NONE, LIGHT, MODERATE, SEVERE, CRITICAL }

/**
 * Thermal-aware ABR cap (Session 126, research item 15 — low-end tuning). A phone that
 * is already throttling should not be asked to decode 2160p: the cap holds Auto at
 * 720p while MODERATE and 480p while SEVERE or CRITICAL, and lifts again when the phone
 * cools. The cap is applied in [AutoQualityDirector.targetBand] after the pick, so it
 * never disturbs the switcher's hysteresis — it only refuses a climb the phone cannot
 * sustain, and a manual band is untouched (the user asked for it).
 */
object ThermalCap {

    /** The highest band Auto may climb to at this status, or null when uncapped. */
    fun maxBandFor(status: ThermalStatus): String? = when (status) {
        ThermalStatus.SEVERE, ThermalStatus.CRITICAL -> "480p"
        ThermalStatus.MODERATE -> "720p"
        else -> null
    }

    /** The lower of [band] and [cap] by nominal bitrate; [band] untouched when uncapped. */
    fun apply(band: String, cap: String?): String {
        if (cap == null) return band
        return if (AdaptiveQualitySwitcher.nominalBitrateFor(band) <= AdaptiveQualitySwitcher.nominalBitrateFor(cap)) {
            band
        } else {
            cap
        }
    }
}

/**
 * The 0..2 boost level translated into the two handles the platform actually
 * offers, plus the honest sentence about what they mean.
 *
 * `Player.setVolume` is documented 0..1, so a "200%" request cannot be met
 * by the player alone. MX idea #8 built the software gain stage the old
 * comment waited for ([EnhancementAudioProcessor], in the sink chain): the
 * part of the level at or below unity goes to the player, the excess above
 * unity goes to the processor as a 1..2× gain, and the product is exactly
 * the requested level. A viewer at 60% who asks for 150% gets 90% from the
 * player and the remaining 1.5× from the processor — the boost is
 * completely real now, including past the ceiling. [AudioBoost.plan] still
 * models the 0..2 range and its dB excess untouched; this object is where
 * that model meets the two sinks.
 *
 * AND THE CONTROL DOES NOT OFFER THE DEAD ZONE: a caption can explain a dead range, but a
 * thumb the viewer can drag to 170% while the sound cannot change is still a promise the build
 * breaks on every drag. [MAX_OFFERED_LEVEL] is the ceiling the sliders and setters use, so
 * what a viewer can ask for is exactly what this build can apply.
 */
object AudioBoostUi {

    /** True since MX #8: the enhancement processor applies the dB excess. */
    const val SOFTWARE_GAIN_AVAILABLE: Boolean = true

    /**
     * The highest level a control may offer. With the software gain stage
     * that is the full 0..2 model: 200%, the MX Player ceiling.
     */
    val MAX_OFFERED_LEVEL: Float =
        if (SOFTWARE_GAIN_AVAILABLE) AudioBoost.MAX else AudioBoost.BASELINE

    /** A raw request reduced to the offered range: the sanitiser every setter, label and store write uses. */
    fun offeredLevel(level: Float): Float =
        AudioBoost.clampLevel(level).coerceAtMost(MAX_OFFERED_LEVEL)

    /** The single value that is legal for `Player.setVolume`, always within 0..1. */
    fun effectivePlayerGain(level: Float, userVolume: Float): Float {
        // clampLevel already kills a non-finite level, and a non-finite volume falls back to
        // unity, so the product below is always finite and its clamp is the player's contract.
        val safeVolume = if (userVolume.isFinite()) userVolume.coerceIn(0f, 1f) else 1f
        return (AudioBoost.clampLevel(level) * safeVolume).coerceIn(0f, 1f)
    }

    /**
     * The split of one requested level into the player half and the
     * processor half (see [splitTotalGain]): the player half is what
     * [effectivePlayerGain] returns, the processor half is the excess.
     * The two multiply back to exactly the requested total.
     */
    fun splitGain(level: Float, userVolume: Float): GainSplit {
        // MX volume gesture reaches 200%; splitTotalGain caps total at 2x.
        val safeVolume = if (userVolume.isFinite()) userVolume.coerceIn(0f, 2f) else 1f
        return splitTotalGain(AudioBoost.clampLevel(level) * safeVolume)
    }

    /** Percent actually applied to the player, for the caption and the HUD. */
    fun appliedPercent(level: Float, userVolume: Float): Int =
        (effectivePlayerGain(level, userVolume) * 100f).roundToInt()

    /** Percent actually applied in total — player gain × software gain. */
    fun appliedTotalPercent(level: Float, userVolume: Float): Int {
        val split = splitGain(level, userVolume)
        return (split.playerGain * split.dspGain * 100f).roundToInt()
    }

    /** Requested percent, clamped exactly as the policy clamps it. */
    fun requestedPercent(level: Float): Int = (AudioBoost.clampLevel(level) * 100f).roundToInt()

    /**
     * User-facing caption. The applied total is the requested level now —
     * the software gain stage applies the excess the player cannot — so
     * the caption states the applied percent and nothing else.
     */
    fun honestSummary(level: Float, userVolume: Float): String =
        "Volume ${appliedTotalPercent(level, userVolume)}%"
}
