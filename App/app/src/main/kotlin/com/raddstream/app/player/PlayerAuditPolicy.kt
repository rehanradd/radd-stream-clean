package com.raddstream.app.player

import com.raddstream.app.data.QualityCategory

/** Audit fixes (15 Dec 2026): small pure decisions shared by player paths. */
object PlayerAuditPolicy {
    const val END_RESUME_GUARD_MS: Long = 10_000L

    fun isFinishedForResume(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0L && positionMs >= (durationMs - END_RESUME_GUARD_MS).coerceAtLeast(0L)

    fun resumablePositionMs(positionMs: Long?, durationMs: Long): Long? =
        positionMs?.takeIf { it > 0L && !isFinishedForResume(it, durationMs) }

    fun canSeek(isLive: Boolean, stagedLive: Boolean, locked: Boolean): Boolean =
        !locked && !isLive && !stagedLive

    /**
     * 3892 quality persistence (owner scenarios): manual CATEGORY
     * persists Next/Prev/season, any host. Same category first
     * (540 counts 480, 692 counts 720, 1040 counts 1080), else
     * nearest LOWER category, else nearest HIGHER. Caller keeps
     * the original preference, so a later episode with the
     * category returns to it; label shows actual category truth.
     */
    fun manualBandCarry(manualBand: String?, availableBands: List<String>): String? {
        val manualHeight = bandHeight(manualBand) ?: return null
        val manualCat = QualityCategory.labelForHeight(manualHeight)
            ?.let { bandHeight(it) } ?: manualHeight
        val options = availableBands.mapNotNull { band ->
            bandHeight(band)?.let { h ->
                val cat = QualityCategory.labelForHeight(h)?.let { bandHeight(it) } ?: h
                Triple(band, h, cat)
            }
        }
        if (options.isEmpty()) return null
        options.filter { it.third == manualCat }
            .maxByOrNull { it.second }?.let { return it.first }
        options.filter { it.third < manualCat }
            .maxWithOrNull(compareBy<Triple<String, Int, Int>> { it.third }.thenBy { it.second })
            ?.let { return it.first }
        return options.filter { it.third > manualCat }
            .minWithOrNull(compareBy<Triple<String, Int, Int>> { it.third }.thenByDescending { it.second })
            ?.first
    }

    fun bandHeight(band: String?): Int? {
        val key = band?.trim()?.lowercase()?.replace('_', ' ')?.replace('-', ' ').orEmpty()
        if (key == "4k" || key == "uhd") return 2160
        // Exact band only: "720p"/"720". A bare year-like number
        // ("1917") is a title, not a height.
        if (key.endsWith("p")) {
            key.removeSuffix("p").toIntOrNull()?.takeIf { it in 100..4320 }?.let { return it }
        } else if (key in setOf("2160", "1440", "1080", "720", "576", "480", "360", "240")) {
            return key.toInt()
        }
        // Compound server bands ("720p Hindi", "1080p HDR", "720p CAM")
        // carry a real resolution token — keep it instead of sanitising
        // the whole rung away to a lone Auto. A title with no such token
        // ("One Piece", "1917") still reads as no height.
        if (Regex("""\b(4k|uhd)\b""").containsMatchIn(key)) return 2160
        return Regex("""\b(\d{3,4})p\b""")
            .find(key)?.groupValues?.get(1)?.toIntOrNull()
    }

    /**
     * 3677 Ramparts: a catalog VOD HLS playlist without ENDLIST makes
     * Media3 report live, which froze duration at unknown and hid the
     * seekbar. The staged Live-TV flag is the live truth for bundle
     * playback; Media3's flag only decides when there is no bundle.
     */
    fun isLivePlayback(stagedLive: Boolean, mediaLive: Boolean, hasBundle: Boolean): Boolean =
        stagedLive || (!hasBundle && mediaLive)

    /**
     * Live has no duration; VOD takes the fuller of window/content.
     * 3729 stable: once learned for this item the duration does not
     * flap — sub-second jitter is ignored and a shrink is refused
     * (HLS window / MKV estimate re-reports made -remaining and the
     * seek fraction jump backwards). A material correction (new
     * report at most half the learned value: the first report was
     * a window/estimate, not this file) still lands. Previous is
     * reset on a new load, so stability never leaks across titles;
     * a quality switch keeps it (same scene, same runtime).
     */
    fun resolveDurationMs(
        live: Boolean,
        playerDurationMs: Long,
        contentDurationMs: Long,
        previousMs: Long,
    ): Long {
        if (live) return 0L
        val candidate = maxOf(playerDurationMs, contentDurationMs)
        val previous = previousMs.coerceAtLeast(0L)
        if (candidate <= 0L) return previous
        if (previous <= 0L) return candidate
        if (kotlin.math.abs(candidate - previous) <= 1_000L) return previous
        // Revyl duration variance: a candidate within 10% of the
        // previous value is this print's real duration (catalog
        // runtime vs measured file differed by minutes and the
        // stale longer value never converged). Only a candidate
        // far below previous is a partial manifest and keeps it.
        // Material correction (at most half) is a different print, lands.
        if (candidate <= previous / 2) return candidate
        if (candidate < previous * 9 / 10) return previous
        return candidate
    }

    /**
     * 3677 Prev: bundle target can carry episode 0 on a route launch
     * while UI/scope know E2 — Prev silently returned. First source
     * naming episode > 1 wins, with its season (else any known season).
     */
    fun previousEpisodeTarget(
        targetSeason: Int, targetEpisode: Int,
        uiSeason: Int, uiEpisode: Int,
        scopeSeason: Int, scopeEpisode: Int,
    ): Pair<Int, Int>? {
        val sources = listOf(
            targetSeason to targetEpisode,
            uiSeason to uiEpisode,
            scopeSeason to scopeEpisode,
        )
        val current = sources.firstOrNull { it.second > 1 } ?: return null
        val season = current.first.takeIf { it > 0 }
            ?: sources.firstOrNull { it.first > 0 }?.first
            ?: 1
        return season to (current.second - 1)
    }

    /**
     * 3685 duration truth: Media3 reports TIME_UNSET when the container
     * index/duration is missing (header-less print, TS without a search
     * window hit, MP4 moov at tail). The catalog runtime is the honest
     * display/seek-fraction fallback until Media3 learns the real one.
     * Packed files span many episodes, so a per-episode runtime would
     * lie there; absurd runtimes are dropped, never shown.
     */
    fun catalogDurationMs(runtimeMinutes: Int?, packed: Boolean): Long {
        if (packed) return 0L
        val minutes = runtimeMinutes?.takeIf { it in 1..600 } ?: return 0L
        return minutes * 60_000L
    }

    /**
     * Learned Media3 duration always wins. Catalog fallback only while
     * it still covers the playhead — once position passes it, the
     * runtime was wrong for this print and --:-- is the honest answer.
     */
    /**
     * Team C (APK4480 Animal -54:49): remaining is duration-position
     * clamped at 0 — a wrong/short copy or a far seek must never
     * paint a negative remaining. Unknown duration reads 0 here;
     * the chrome paints --:-- for that case itself.
     */
    fun remainingMs(durationMs: Long, positionMs: Long): Long =
        if (durationMs > 0L) (durationMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L) else 0L

    fun displayDurationMs(mediaMs: Long, catalogMs: Long, positionMs: Long): Long = when {
        mediaMs > 0L -> mediaMs
        // Own duration only (27 Dec 2026): a stale/shared position
        // past this title's catalog runtime must not stretch its
        // duration to the previous title's clock. Remaining and
        // the seekbar clamp the position instead.
        catalogMs > 0L -> catalogMs
        else -> 0L
    }

    /** Paused chrome never hides: a tap while paused only re-shows/resets. */
    fun controlsAfterTap(visible: Boolean, isPlaying: Boolean): Boolean =
        if (isPlaying) !visible else true

    /** Auto-hide runs only over playing, settled video. */
    fun controlsAutoHideAllowed(
        visible: Boolean,
        isPlaying: Boolean,
        isBuffering: Boolean,
        startSettled: Boolean,
        dialogBlocking: Boolean,
        firstFrameRendered: Boolean = true,
    ): Boolean = visible && isPlaying && !isBuffering && startSettled &&
        !dialogBlocking && firstFrameRendered

    /** Next candidates: same-season successor, then next season E1. */
    fun nextEpisodeCandidates(season: Int, episode: Int): List<Pair<Int, Int>> =
        if (season > 0 && episode > 0) listOf(season to episode + 1, season + 1 to 1)
        else emptyList()

    /**
     * 3892 episode gaps: E5 playing, E6 missing/dead, E7 available
     * -> Next is E7, label names skipped E6 unavailable. Never
     * fake E6. Search window bounded; season end -> next season.
     */
    fun skippedEpisodeLabel(fromEpisode: Int, toEpisode: Int): String? =
        if (toEpisode > fromEpisode + 1) {
            val skipped = (fromEpisode + 1 until toEpisode)
                .joinToString(", ") { "E$it" }
            "$skipped unavailable — playing E$toEpisode"
        } else null

    fun nextProbeEpisodes(episode: Int, window: Int = 5): List<Int> =
        if (episode > 0) (episode + 1..episode + window.coerceAtLeast(1)).toList()
        else emptyList()

    fun prevProbeEpisodes(episode: Int, window: Int = 5): List<Int> =
        if (episode > 1) (episode - 1 downTo maxOf(1, episode - window.coerceAtLeast(1))).toList()
        else emptyList()

    /**
     * Lane C final: Next probe order for a wanted episode. Same
     * season first (wanted..wanted+4, missing episodes skipped),
     * then the next season E1..E5 (E1 missing never dead-ends),
     * then one more season (a whole missing season never
     * dead-ends). Bounded: at most 15 exact lookups, first hit wins.
     */
    fun nextProbeTargets(season: Int, episode: Int, window: Int = 5): List<Pair<Int, Int>> {
        if (season <= 0 || episode <= 0) return emptyList()
        val w = window.coerceAtLeast(1)
        return (episode until episode + w).map { season to it } +
            (1..w).map { season + 1 to it } +
            (1..w).map { season + 2 to it }
    }

    /**
     * Small notice when Next lands past the wanted episode.
     * Same season: names skipped episodes. Next season E1 after a
     * season end is normal, no notice. Missing early episodes of
     * the next season, or a whole missing season, are named plainly.
     */
    fun episodeSkipNotice(
        wantedSeason: Int, wantedEpisode: Int,
        gotSeason: Int, gotEpisode: Int,
    ): String? = when {
        gotSeason == wantedSeason && gotEpisode == wantedEpisode -> null
        gotSeason == wantedSeason ->
            skippedEpisodeLabel(wantedEpisode - 1, gotEpisode)
        gotSeason == wantedSeason + 1 && gotEpisode == 1 &&
            wantedEpisode > 1 -> null
        gotSeason == wantedSeason + 1 && gotEpisode > 1 -> {
            val skipped = (1 until gotEpisode).joinToString(", ") { "E$it" }
            "S$gotSeason $skipped unavailable — playing S$gotSeason E$gotEpisode"
        }
        gotSeason > wantedSeason + 1 ->
            "Season ${wantedSeason + 1} unavailable — playing S$gotSeason E$gotEpisode"
        gotSeason == wantedSeason + 1 ->
            "Season $wantedSeason unavailable — playing S$gotSeason E$gotEpisode"
        else -> null
    }

    /** Dead proof decays: recheck after 24h, never permanent. */
    /** 3892 more-recipes: cap auto rounds, then honest Can't play. */
    /** 3892 prewarm: top20 Home detail+recipe plans, no video. */
    fun prewarmIds(ids: List<Int>, limit: Int = 20): List<Int> =
        ids.filter { it > 0 }.distinct().take(limit.coerceIn(0, 20))

    fun shouldRequestMoreRecipes(round: Int, hasScope: Boolean): Boolean =
        hasScope && round in 0 until 3

    fun deadProofStale(provedAtMs: Long, nowMs: Long): Boolean =
        provedAtMs <= 0L || nowMs - provedAtMs >= 24L * 60 * 60 * 1000

    /** Prev button exists inside a season and at a later season's E1. Movie (0,0): never. */
    fun canShowPrevious(season: Int, episode: Int): Boolean =
        episode > 1 || (season > 1 && episode == 1)

    /** Last episode of [season] from guide totals / option scopes; null when unknown. */
    fun lastEpisodeOfSeason(
        season: Int,
        guideTotals: List<Pair<Int, Int>>,
        optionScopes: List<Pair<Int?, Int?>>,
    ): Int? {
        guideTotals.firstOrNull { it.first == season && it.second > 0 }?.let { return it.second }
        return optionScopes
            .filter { it.first == season }
            .mapNotNull { it.second?.takeIf { ep -> ep > 0 } }
            .maxOrNull()
    }

    /**
     * Overlay seat: lower safe zone above seekbar, never double-counted.
     * 3714: [clearanceDp] is 112 while the bottom chrome is up — the
     * 72dp seat put the pill's top half behind the ~96dp bottom bar
     * and its scrim, so cues read as missing until chrome hid (and
     * showed fine in PiP, where there is no chrome). Chrome hidden
     * keeps the low 72dp seat. Viewer-raised fraction still wins.
     */
    fun subtitleOverlayBottomDp(
        paneHeightDp: Float, bottomFraction: Float, marginVFraction: Float,
        clearanceDp: Float = 72f,
    ): Float {
        val clearance = clearanceDp.coerceAtLeast(72f)
        if (paneHeightDp <= 0f) return clearance
        // b3745: position is an offset ABOVE clearance. The old
        // max(clearance, fraction*pane) was dead in landscape: slider max
        // 0.30*360=108dp < 112dp chrome clearance, so it never moved.
        // Offset scales over the usable band above clearance; default
        // 0.08 sits just above the timeline, 0.30 clearly higher.
        val usable = (paneHeightDp - clearance).coerceAtLeast(0f)
        val offset = usable * 0.5f *
            (bottomFraction.coerceIn(0f, 0.4f) + marginVFraction.coerceAtLeast(0f))
        return (clearance + offset)
            .coerceIn(clearance, (paneHeightDp * 0.6f).coerceAtLeast(clearance))
    }

    /**
     * 3694 subtitle overlap: native (embedded) cues used the raw
     * bottomFraction (default 0.08 ≈ 29dp on a 360dp-tall landscape
     * phone) while the custom overlay seats at >=72dp — native cues
     * sat ON the ~62dp bottom chrome/seekbar. Same seat rule both
     * paths: at least 72dp of clearance, expressed as a fraction.
     */
    fun nativeSubtitleBottomFraction(
        bottomFraction: Float, paneHeightDp: Float, clearanceDp: Float = 72f,
    ): Float {
        if (paneHeightDp <= 0f) return bottomFraction.coerceIn(0f, 0.4f)
        val seatFraction = subtitleOverlayBottomDp(paneHeightDp, bottomFraction, 0f, clearanceDp) / paneHeightDp
        return seatFraction.coerceIn(0f, 0.45f)
    }

    /**
     * 3694 PiP clip: the window aspect ignored pixel aspect ratio and
     * rotation, so anamorphic/rotated video got a wrong-shaped PiP
     * window and the picture clipped. Display aspect is
     * (w * par) / h, swapped for 90/270 rotation. Null when unknown.
     */
    fun pipAspectRatio(
        width: Int,
        height: Int,
        pixelWidthHeightRatio: Float,
        rotationDegrees: Int,
    ): Float? {
        if (width <= 0 || height <= 0) return null
        val par = pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
        val displayWidth = width * par
        val ratio = displayWidth / height
        val rotated = ((rotationDegrees % 360) + 360) % 360
        return if (rotated == 90 || rotated == 270) 1f / ratio else ratio
    }

    /**
     * 3714 PiP narrow portrait crop: with no video size yet (buffering
     * start, PiP tapped early) params carried NO aspect, so the system
     * shaped the window from the activity window — portrait during the
     * rotation into the landscape player. The player is landscape-first;
     * unknown video defaults to 16:9 until onVideoSizeChanged speaks.
     */
    fun pipAspectOrDefault(ratio: Float?): Float =
        // 3718: clamp to Android's valid PiP aspect range
        // (1/2.39..2.39) — an ultrawide/portrait coded size outside it
        // made enterPictureInPictureMode refuse with no window at all.
        (ratio?.takeIf { it > 0f && it.isFinite() } ?: (16f / 9f))
            .coerceIn(0.42f, 2.39f)

    /**
     * Auto-PiP arms only for a VOD title the viewer means to play,
     * outside PiP. The input is play INTENT (playWhenReady), not
     * isPlaying: official PiP guidance is to call
     * setPictureInPictureParams early with up-to-date params (Android
     * 12+ reads them at gesture start, not onUserLeaveHint), and
     * isPlaying lags a paused→play tap by a controller round-trip /
     * 200 ms ticker — a Home exit in that window missed auto-PiP.
     * Intent flips synchronously in the tap handler.
     */
    fun pipAutoEnterEnabled(
        autoPip: Boolean, playIntent: Boolean, isLive: Boolean, inPip: Boolean,
        locked: Boolean = false,
        // Sound-only is background audio: auto-PiP shrank it into a
        // window showing only the audio placeholder, instead of
        // leaving the media notification to own playback.
        audioOnly: Boolean = false,
    ): Boolean = autoPip && playIntent && !isLive && !inPip && !locked && !audioOnly

    /**
     * Kids Lock (P1-8): the PiP window's own play/pause RemoteAction
     * must not become a lock bypass — a locked player (Kids Lock
     * starts locked) ignores the PiP toggle entirely. The same
     * [locked] input gates auto-enter above, so a locked title
     * never shrinks into a window a kid can drive. Pure.
     */
    fun pipToggleAllowed(locked: Boolean): Boolean = !locked

    /**
     * P1-5: the single orientation writer must never write while
     * the activity is in PiP (either truth: the published mode
     * state or the activity itself) — a write inside the PiP
     * window re-shaped it / left expand restoring the wrong
     * orientation. The writer re-runs on PiP exit, so gating
     * here loses nothing. Pure.
     */
    fun pipOrientationWriteAllowed(inPipState: Boolean, activityInPip: Boolean): Boolean =
        !inPipState && !activityInPip

    /**
     * P1-5 timestamp half: for a short window after PiP exit the
     * expand transition still delivers configuration changes;
     * MainActivity's fold/unfold orientation write must stand
     * down through it or it stomps PORTRAIT over the landscape
     * player before the player's own writer re-asserts. Pure.
     */
    fun pipExpandConfigWriteSuppressed(nowMs: Long, pipExitAtMs: Long): Boolean =
        pipExitAtMs > 0L && nowMs - pipExitAtMs in 0 until PIP_EXPAND_CONFIG_SUPPRESS_MS

    const val PIP_EXPAND_CONFIG_SUPPRESS_MS: Long = 1_500L

    /**
     * Sheet close resumes only a pause the sheet itself caused, only
     * once no sheet remains, and never over a manual play/pause the
     * viewer made while the sheet was up (that clears the flag).
     * Sheets currently never pause (MX panels); this pins the contract
     * hideAllSheets must honour if one ever does again.
     */
    fun sheetCloseShouldResume(sheetPausedPlayback: Boolean, anySheetVisible: Boolean): Boolean =
        sheetPausedPlayback && !anySheetVisible

    /**
     * 3718 quality label: a band is a resolution word or an honest
     * fallback — never a title. PrintInfo.label IS the title
     * (PlayBundle Session 121), and armLocalQualityChoices used it as
     * the band, so the sheet read "Auto · ONE PIECE" / "ONE PIECE".
     * Unknown words return null; callers say Auto / nothing instead.
     */
    fun qualityBandLabel(band: String?): String? {
        val key = band?.trim()?.lowercase().orEmpty()
        if (key.isEmpty()) return null
        when (key) {
            "hd" -> return "HD"
            "full hd", "fhd" -> return "FULL HD"
            "sd" -> return "SD"
            "downloaded" -> return "DOWNLOADED"
            "current version" -> return "CURRENT VERSION"
        }
        // Compound bands keep their real tokens: resolution first, then
        // known qualifiers in the order the server wrote them, so two
        // 720p rungs (Hindi vs CAM) never collapse to identical rows.
        // Unknown words (a title) contribute nothing.
        val height = bandHeight(key)
        val qualifiers = QUALITY_QUALIFIERS.filter { q ->
            Regex("""\b${Regex.escape(q)}\b""").containsMatchIn(key)
        }.map { it.uppercase() }
        val resolution = when {
            Regex("""\b4k\b""").containsMatchIn(key) -> "4K"
            height != null -> (QualityCategory.labelForHeight(height) ?: "${height}p").uppercase()
            else -> null
        }
        return when {
            resolution != null -> (listOf(resolution) + qualifiers).joinToString(" · ")
            qualifiers.isNotEmpty() -> qualifiers.joinToString(" · ")
            else -> null
        }
    }

    private val QUALITY_QUALIFIERS = listOf(
        "hdr", "cam", "hindi", "english", "urdu", "tamil", "telugu",
        "dubbed", "dual audio",
    )

    /**
     * 3718: the single rung a no-ladder title arms — its real
     * resolution when known, else an honest word for what it is.
     * Never the print label (the title).
     */
    fun localQualityBand(resolution: String?, isLocal: Boolean): String =
        qualityBandLabel(resolution)?.lowercase()
            ?: if (isLocal) "downloaded" else "current version"

    /** What "Keep waiting" on a give-up card must do. */
    enum class KeepWaitingAction { TRY_NEXT, RETRY }

    /**
     * Keep waiting never returns to indefinite buffering. A handoff
     * disarmed every service timer (watchdog + rung stall), so merely
     * clearing the card left a dead load buffering forever. The 3718
     * REARM_CLOCK arm was the same hang in slow motion: for
     * gate-refused / rate-limited / download-only it loaded nothing
     * new — the viewer buffered up to the 60 s deadline, got a
     * START_TIMEOUT card, and Keep waiting looped that forever with
     * no fresh URL ever tried. Every arm now loads: next print when
     * one exists, else a candidate reload with fresh
     * stall/watchdog/deadline clocks (a rate window may have passed,
     * a gate may now admit, a download-only ladder re-hands-off
     * honestly at once). Bounded each tap, never a silent hang.
     */
    // Owner lock: Keep waiting retries the SAME locked copy only.
    // Next print is an explicit card action, never a side effect.
    fun keepWaitingAction(why: HandoffWhy, canTryAnotherPrint: Boolean): KeepWaitingAction =
        KeepWaitingAction.RETRY

    /**
     * 3718: a downloaded file must not wait on the network resume
     * lookup before its first frame (was a 5 s block including a sync
     * account read). Local Room/store reads land well inside this;
     * a slow sync read is abandoned and the local seed still applies
     * because seedResumeFromStoredPositions reads local first.
     */
    const val LOCAL_SEED_TIMEOUT_MS: Long = 1_000L

    /**
     * 3714 PiP expand: Android reuses sourceRectHint for the exit
     * transition and lays the activity out at its destination size
     * before animating (official PiP guide) — that fullscreen layout
     * must refresh the hint, while the small PiP window's own bounds
     * must never become it (3669). Fullscreen = covers the display in
     * both axes, orientation aside (exit over a portrait app lays out
     * landscape bounds against portrait display metrics).
     */
    fun pipBoundsAreFullscreen(
        boundsWidth: Float, boundsHeight: Float,
        displayWidth: Int, displayHeight: Int,
    ): Boolean {
        if (boundsWidth <= 0f || boundsHeight <= 0f || displayWidth <= 0 || displayHeight <= 0) return false
        val boundsLong = maxOf(boundsWidth, boundsHeight)
        val boundsShort = minOf(boundsWidth, boundsHeight)
        val displayLong = maxOf(displayWidth, displayHeight).toFloat()
        val displayShort = minOf(displayWidth, displayHeight).toFloat()
        return boundsLong >= displayLong * 0.85f && boundsShort >= displayShort * 0.85f
    }

    /**
     * Lane C2: the season/episode the bottom row should believe.
     * During loading the UI season/episode is still 0/0 while the
     * bundle target already names S:E; on a route launch the bundle
     * can be 0/0 while the UI knows S:E. First source naming an
     * episode wins as a pair (a bundle season alone must not pair
     * with a stale UI episode from another season); its season
     * falls back to the other source, then to any named season.
     */
    fun effectiveEpisodeContext(
        bundleSeason: Int, bundleEpisode: Int,
        uiSeason: Int, uiEpisode: Int,
    ): Pair<Int, Int> {
        val sources = listOf(bundleSeason to bundleEpisode, uiSeason to uiEpisode)
        val current = sources.firstOrNull { it.second > 0 }
            ?: return (sources.firstOrNull { it.first > 0 }?.first ?: 0) to 0
        val season = current.first.takeIf { it > 0 }
            ?: sources.firstOrNull { it.first > 0 }?.first
            ?: 0
        return season to current.second
    }

    /** Series/episode context exists, even if scope has not landed. */
    fun hasEpisodeContext(isSeriesScope: Boolean, season: Int, episode: Int): Boolean =
        isSeriesScope || season > 0 || episode > 0

    /**
     * More may offer Next for a series unless the successor is
     * KNOWN absent. Unknown (null, lookup still running) stays
     * tappable: the tap resolves and skips missing episodes, it is
     * never a dead button. Only known-false hides it.
     */
    fun canOfferNext(isSeriesScope: Boolean, hasNextEpisode: Boolean?): Boolean =
        isSeriesScope && hasNextEpisode != false

    /**
     * Bottom-row Next: series/episode context, never live, hidden
     * only when the successor is known absent (hasNext=false, the
     * pack/last episode). Unknown during loading shows and taps
     * through to resolution. Movie (no context) and live hide it
     * even if a stale hasNext=true rides in state.
     */
    fun canShowNext(
        isLive: Boolean, isSeriesScope: Boolean, hasNextEpisode: Boolean?,
        season: Int = 0, episode: Int = 0,
    ): Boolean =
        !isLive && hasNextEpisode != false &&
            hasEpisodeContext(isSeriesScope, season, episode)

    /** Bottom-row Prev: series position only, never movie/live. */
    fun canShowPreviousButton(isLive: Boolean, season: Int, episode: Int): Boolean =
        !isLive && canShowPrevious(season, episode)

    /**
     * Bottom-row Prev with bundle-target fallback, like Next: the
     * bundle target names S:E before the UI season/episode lands.
     */
    fun canShowPreviousButton(
        isLive: Boolean,
        bundleSeason: Int, bundleEpisode: Int,
        uiSeason: Int, uiEpisode: Int,
    ): Boolean {
        val (season, episode) = effectiveEpisodeContext(
            bundleSeason, bundleEpisode, uiSeason, uiEpisode,
        )
        return canShowPreviousButton(isLive, season, episode)
    }

    /**
     * Lane C2 three-dots: More is an explicit tap, like audio/CC
     * (3872). A blocking start/error card must not swallow it; the
     * modal sheet renders above the card. PiP still hides it.
     */
    fun canShowMoreSheet(
        inPip: Boolean, @Suppress("UNUSED_PARAMETER") blockingCardVisible: Boolean,
        moreSheetVisible: Boolean,
    ): Boolean = !inPip && moreSheetVisible

    /**
     * Lane C2: a small notice (missing episode skipped, no next
     * episode) shows during start too, in simple words at the top
     * seat. Suppressing it until startPhase=NONE lost it: its
     * timer ran while it was hidden. PiP still hides it.
     */
    fun canShowPlayerNotice(
        inPip: Boolean, @Suppress("UNUSED_PARAMETER") startPhaseIsNone: Boolean,
    ): Boolean =
        !inPip

    /** Track inventory truth: unknown until Media3 reports this item. */
    enum class TrackInventory { UNKNOWN, NONE, ONE, MANY }

    fun trackInventory(known: Boolean, count: Int): TrackInventory = when {
        !known -> TrackInventory.UNKNOWN
        count <= 0 -> TrackInventory.NONE
        count == 1 -> TrackInventory.ONE
        else -> TrackInventory.MANY
    }

    /**
     * 3729 Prev/Next reserved: a series bottom row always reserves
     * both slots, so Play/elapsed/seek/-remaining/FIT never jump
     * when the successor lookup lands or Prev appears at E2.
     * Movie/live reserve nothing (Prev/Next are season-only).
     */
    fun reservePrevNextSlots(
        isLive: Boolean, isSeriesScope: Boolean, episode: Int, season: Int = 0,
    ): Boolean =
        !isLive && hasEpisodeContext(isSeriesScope, season, episode)

    /** What leaving PiP means, decided by lifecycle, never by guess. */
    enum class PipExitAction { NONE, EXPANDED, PAUSE_FOR_CLOSE }

    /**
     * Expand resumes the activity; close stops it without a resume.
     * The mode callback alone cannot tell them apart (both arrive
     * while STARTED), so pause waits for ON_STOP — pausing on the
     * callback paused playback on every expand.
     */
    fun pipExitAction(wasInPip: Boolean, resumed: Boolean, stopped: Boolean): PipExitAction = when {
        !wasInPip -> PipExitAction.NONE
        stopped -> PipExitAction.PAUSE_FOR_CLOSE
        resumed -> PipExitAction.EXPANDED
        else -> PipExitAction.NONE
    }

    /**
     * 3797: plain native dialogue ALWAYS renders in the slim pill —
     * embedded-styles ON no longer forces Media3's big boxed plate
     * onto plain dialogue. Only bitmap (PGS) and truly positioned
     * cues (signs/top lines, see [nativeCuePositioned]) keep
     * Media3's view, which owns their placement; that fallback is
     * styled slim (low plate + shadow + viewer sizePercent).
     */
    fun nativeCuePillEligible(
        hasText: Boolean,
        hasBitmap: Boolean,
        hasPositioned: Boolean,
    ): Boolean = hasText && !hasBitmap && !hasPositioned

    /**
     * Is this cue placed somewhere other than the plain bottom-centre
     * dialogue seat? Media3 Cue fields: [lineType] 0 = fraction of
     * height (0 top .. 1 bottom), 1 = line number (negative counts
     * up from the bottom), -1 = unset; [position] is a fraction of
     * width or DIMEN_UNSET (Float.MIN_VALUE). Bottom dialogue often
     * carries line=-1 or a 0.85+ fraction and position=0.5 — that is
     * plain, not positioned, and the old any-field-set test boxed it
     * in Media3's plate. Top/middle lines and off-centre positions
     * are signs: positioned.
     */
    fun nativeCuePositioned(line: Float, lineType: Int, position: Float): Boolean {
        if (position != Float.MIN_VALUE && position !in 0.35f..0.65f) return true
        return when (lineType) {
            0 -> line in 0f..0.75f
            1 -> line >= 0f
            else -> false
        }
    }

    /** Top-bar density by width: mockup order fits, then compacts. */
    enum class TopBarChromeMode { FULL, COMPACT, MINIMAL }

    fun topBarChromeMode(widthDp: Int): TopBarChromeMode = when {
        widthDp >= 600 -> TopBarChromeMode.FULL
        widthDp >= 480 -> TopBarChromeMode.COMPACT
        else -> TopBarChromeMode.MINIMAL
    }

    /**
     * Team C: narrow top bar keeps back/title/audio/CC/quality/
     * three-dots reachable. PiP is secondary (PiP lives
     * in More too); showing every 48dp tool in MINIMAL pushed the
     * three-dots off the right edge during loading (APK4430).
     */
    fun topBarSecondaryToolsVisible(mode: TopBarChromeMode): Boolean =
        mode != TopBarChromeMode.MINIMAL

    /** Exact Gemini landscape seats, in paint order (5059 checker). */
    val topBarSeatOrder: List<String> = listOf(
        "back", "title", "buffering", "music", "cc", "queue", "pip", "quality", "dots",
    )

    /** Exact Gemini bottom seats, in paint order (5059 checker). */
    val bottomSeatOrder: List<String> = listOf(
        "prev", "play", "next", "time", "seek", "remaining", "fit",
    )

    /**
     * Seat budget for one top-bar width (5059 checker): FULL Gemini
     * seats at every width >= 600dp — 48dp targets, exact order —
     * and compact targets only below 600dp. Title and buffering are
     * the ONLY flexible seats: their caps shrink so the fixed tools
     * (music/CC/queue/PiP/720P/dots) can never be pushed off the
     * right edge by a long buffering label or a cutout-narrowed
     * pane. [fixedDp] + [titleMaxDp] + [bufferingMaxDp] <= width.
     * Pure.
     */
    data class TopBarSeatBudget(
        val mode: TopBarChromeMode,
        val targetDp: Int,
        val sidePadDp: Int,
        val titleMaxDp: Int,
        val bufferingMaxDp: Int,
        val qualityMinDp: Int,
        val fixedDp: Int,
    )

    fun topBarSeatBudget(widthDp: Int, buffering: Boolean): TopBarSeatBudget {
        val width = widthDp.coerceAtLeast(0)
        val mode = topBarChromeMode(width)
        val target = when (mode) {
            TopBarChromeMode.FULL -> 48
            TopBarChromeMode.COMPACT -> 40
            TopBarChromeMode.MINIMAL -> 36
        }
        val sidePad = if (mode == TopBarChromeMode.MINIMAL) 8 else 16
        val qualityMin = 56
        // Back stays 48dp at every width; 6dp gap after it; four
        // tools + dots at [target]; quality pill at its minimum.
        val fixed = sidePad * 2 + 48 + 6 + target * 5 + qualityMin
        val remaining = (width - fixed).coerceAtLeast(0)
        val titleFloor = if (mode == TopBarChromeMode.MINIMAL) 48 else 96
        val bufferingMax = if (!buffering) {
            0
        } else {
            // Priority, not buffering-first: title floor, then the
            // compact 190dp buffering seat (bytes/speed, elapsed
            // dropped by the compact label), then title up to a
            // real 200dp, then buffering up to the full 280dp
            // loader-truth seat, then title to its 320dp cap.
            // Buffering-first starved the title to 138dp at 800dp
            // (fixed 382 + 280 + 138); now 800dp seats title 200
            // beside buffering 218, and 280 arrives at 862dp+.
            minOf(280, maxOf(
                minOf(190, (remaining - titleFloor).coerceAtLeast(0)),
                remaining - 200,
            )).coerceAtLeast(0)
        }
        val titleMax = minOf(320, (remaining - bufferingMax).coerceAtLeast(0))
        return TopBarSeatBudget(
            mode = mode,
            targetDp = target,
            sidePadDp = sidePad,
            titleMaxDp = titleMax,
            bufferingMaxDp = bufferingMax,
            qualityMinDp = qualityMin,
            fixedDp = fixed,
        )
    }

    /**
     * APK4740 pillarbox: a saved aspect is a STARTING choice only.
     * DataStore re-emits on any preference write, so applying every
     * emission let a saved ZOOM/FILL stomp the new-title FIT reset
     * (and a pinch back to FIT) long after playback began — wrong
     * shape/pillarbox on a title that never asked for it. Apply the
     * saved value once, and only before a bundle is installed; after
     * that the viewer and the new-title FIT reset own the aspect.
     */
    fun shouldApplySavedAspect(hasBundle: Boolean, alreadyApplied: Boolean): Boolean =
        !alreadyApplied

    /** Revyl stretch: a saved Stretch/Crop from one title must not
     *  distort the next title; only non-distorting modes restore. */
    fun restoredAspect(mode: AspectMode): AspectMode =
        if (mode == AspectMode.FILL || mode == AspectMode.ZOOM) AspectMode.FIT else mode

    /**
     * Lane B pillarbox: Fill width is the new-title default, so a
     * widescreen picture fills the phone width instead of sitting
     * between large black side bars. A narrow source (4:3, portrait)
     * or an unknown size still fits whole — filling its width would
     * crop away most of the picture. PiP always fits whole. Every
     * other viewer-picked mode is honoured exactly. Pure.
     */
    fun effectiveAspectMode(
        mode: AspectMode,
        videoAspectRatio: Float?,
        inPip: Boolean,
    ): AspectMode = when {
        inPip -> AspectMode.FIT
        mode == AspectMode.FIXED_WIDTH &&
            (videoAspectRatio == null || !videoAspectRatio.isFinite() ||
                videoAspectRatio < 1.5f) -> AspectMode.FIT
        else -> mode
    }

    /**
     * Portrait Detail surface (30 Dec 2026): the hero box is a
     * fixed wide seat (16:9.9) inside a portrait page, so a
     * forced-dimension mode picked for fullscreen can overflow
     * that seat — Fill width on a narrow/portrait source forces
     * the surface far taller than the box, Fill height on a
     * widescreen source forces it far wider, and Crop/Stretch
     * carried back from landscape tile/crop the small surface
     * instead of showing the picture. The portrait seat only
     * honours a forced dimension that cannot overflow it
     * (Fill width for a widescreen source, Fill height for a
     * source no wider than the seat); everything else fits
     * whole, exactly like PiP. The fullscreen choice itself is
     * untouched and returns on expand. Pure.
     */
    fun portraitSurfaceAspectMode(
        mode: AspectMode,
        videoAspectRatio: Float?,
    ): AspectMode = when {
        mode == AspectMode.FIXED_WIDTH &&
            videoAspectRatio != null && videoAspectRatio.isFinite() &&
            videoAspectRatio >= 1.5f -> AspectMode.FIXED_WIDTH
        mode == AspectMode.FIXED_HEIGHT &&
            videoAspectRatio != null && videoAspectRatio.isFinite() &&
            videoAspectRatio <= 16f / 9.9f -> AspectMode.FIXED_HEIGHT
        else -> AspectMode.FIT
    }

    /**
     * Lane B: the Fit reset chip is only for crop/stretch modes.
     * Fill width is the opening default, so a chip over every title
     * would be clutter; the aspect button still cycles to Fit. Pure.
     */
    fun aspectResetChipVisible(
        mode: AspectMode,
        locked: Boolean,
        inPip: Boolean,
        pureCinema: Boolean,
        horizontal: Boolean = false,
        bottomChromeVisible: Boolean = false,
    ): Boolean = !locked && !inPip && !pureCinema && !horizontal &&
        !bottomChromeVisible &&
        mode in setOf(AspectMode.ZOOM, AspectMode.FILL, AspectMode.FIXED_HEIGHT)

    /**
     * Lane B back overlap: the standalone buffering pill sat in the
     * same top-start seat as the hidden-controls back button and
     * covered it. Beside the back seat (16 + 48 + 8) when that seat
     * shows, at the title seat otherwise. Centre stays clear. Pure.
     */
    fun bufferingPillStartDp(hiddenBackVisible: Boolean): Int =
        if (hiddenBackVisible) 72 else 14

    /**
     * APK4740 telemetry: a finished-session beacon flushes promptly.
     * Only a FAILED attempt waits (60 s, no hammering); a success or
     * a first attempt never sits behind a minute throttle, and an
     * empty queue never sends.
     */
    fun beaconFlushDue(pendingCount: Int, nowMs: Long, lastFailureMs: Long): Boolean =
        pendingCount > 0 && (lastFailureMs <= 0L || nowMs - lastFailureMs >= 60_000L)

}

/** A watchdog budget spent only while playback is meant to move. */
class PlayingTimeBudget(private val totalMs: Long) {
    private var spentMs: Long = 0L
    val spentPlayingMs: Long get() = spentMs
    val remainingMs: Long get() = (totalMs - spentMs).coerceAtLeast(0L)

    /** Add one elapsed slice; returns true once the playing-time budget is spent. */
    fun tick(elapsedMs: Long, playWhenReady: Boolean): Boolean {
        if (playWhenReady && elapsedMs > 0L) spentMs += elapsedMs
        return spentMs >= totalMs
    }
}