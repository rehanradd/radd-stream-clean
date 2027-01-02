package com.raddstream.app.player

/**
 * Player defaults (plan §5 step 10, P36): the two decisions the player must make
 * from the viewer's Settings switches, as pure functions so a JVM test can prove
 * them without a player, a service, or a DataStore.
 */

/**
 * Whether the END that just happened shows the autoplay-next countdown
 * card. Only a [NextEpisodeAction.NextBundleRequest] ever does, and only
 * while the autoplay-next switch is on: an in-file seek is the service's
 * own work, a calibration prompt is a question, and anything else is the
 * file ending. With the switch off, the episode ends straight on the
 * Next Episode button instead — no countdown ambush, no "Are you still
 * watching?". PL-8 (player polish): the countdown is a heads-up, not a
 * fuse — it never advances on its own, at zero it yields to the
 * EndedButtons, and the next episode starts only on an explicit tap.
 * This function still decides whether the countdown card appears at all.
 */
fun shouldAutoAdvance(autoplayNext: Boolean, action: NextEpisodeAction): Boolean =
    autoplayNext && action is NextEpisodeAction.NextBundleRequest

/** Seconds of warning before the countdown yields to the end buttons: long enough to read and cancel, short enough not to stall a binge. */
const val AUTOPLAY_COUNTDOWN_SECONDS = 10

/**
 * Session 153 — the HTTP timeouts on the player's own data source.
 *
 * Screenshot pass 3 (30 Nov 2026): the budgets above are the measured
 * resolve ceiling, not the plan's 6–12 s. A cold /api/v1/stream resolve
 * took 47.16 s live (One Piece S1E1, release 3545588 — Google usercontent
 * URL; the file itself is fine, Range 200 in 2.63 s), and the same call
 * minutes later took 0.01 s — a resolved_cache hit, so the old "a repeat
 * press costs the same again" (Session 153) is stale. The 25 s read
 * timeout fired while the 302 was still being minted, the 20 s watchdog
 * failed the attempt over, and the 30 s card gave up — all three below
 * the measured ceiling, so a playable link read as "Nothing playable".
 * The budgets are raised to the ceiling: read 60 s, watchdog 50 s,
 * give-up 60 s. The trade-off is real — a truly dead link now waits up
 * to 50 s before failover and 60 s before the give-up card — but the
 * alternative fails links that play. A 404 still fails over at once
 * (RedirectorLoadErrorPolicy: terminal), and the watchdog still bounds
 * a hung socket; only a slow-but-playing resolve gets the extra room.
 * Connect stays short: a host that will not connect at all is not worth
 * the start budget.
 */
const val MEDIA_CONNECT_TIMEOUT_MS: Int = 15_000
const val MEDIA_READ_TIMEOUT_MS: Int = 60_000

/**
 * One autoplay-next countdown, as pure state: the seconds left, and the tick
 * that moves it. [tick] returns null at zero — the moment the countdown
 * yields to the end buttons (PL-8: it never advances on its own) — so the
 * caller never has to compare against a magic number, and a JVM test can
 * run the whole countdown without a clock. A cancelled countdown is
 * simply dropped, never ticked.
 */
data class AutoplayCountdown(val secondsLeft: Int) {
    fun tick(): AutoplayCountdown? =
        if (secondsLeft > 1) copy(secondsLeft = secondsLeft - 1) else null

    companion object {
        fun start(): AutoplayCountdown = AutoplayCountdown(AUTOPLAY_COUNTDOWN_SECONDS)
    }
}

/** The rung playback starts on when the viewer never picked a default quality and no
 * device/network-aware default was computed for this ladder: the slow-network arm of
 * the auto default ([AutoDefaultQuality.SLOW_NETWORK_DEFAULT_BAND]), kept as the
 * fallback so a title still starts light when the device or the link is unknown. */
const val DEFAULT_START_BAND = "480p"

/**
 * Which path chose the start rung, so the next Revyl-style report can name
 * it instead of guessing from the rung alone. One log line per play start
 * carries this (PlayerViewModel.armQualityChoices and
 * PlaybackService.autoStartBundle log it); it is never logged per frame.
 */
enum class StartBandSource(val label: String) {
    /** The viewer tapped a rung — a decision, and it outranks everything. */
    TAPPED_RUNG("tapped rung"),

    /** The standing default band from Settings. */
    SETTINGS_DEFAULT("Settings default"),

    /** The device/network-aware auto default: phone 720p, tablet 1080p, slow link 480p. */
    AUTO_DEFAULT("auto default"),

    /** The server's staged start band — the winner's print, not a viewer choice. */
    STAGED_BAND("staged band"),

    /** The 480p start, when the viewer never picked a default at all. */
    FALLBACK_480P("480p fallback"),

    /** Last resort: the cheapest rung on the ladder — start light, climb on evidence. */
    CHEAPEST_RUNG("cheapest rung"),
}

/** The rung playback starts on, whether Auto may still move it, and which path chose it. */
data class StartBandDecision(
    val band: String,
    val auto: Boolean,
    val source: StartBandSource,
)

/**
 * The rung on [rungBands] nearest to [targetBand]: the exact category
 * when this ladder carries it, else the rung whose height is closest
 * to the target's (a tie goes to the lower rung — start light). Null
 * when the target names no known height or the ladder has no rung
 * with a known height: an unrecognised band is never guessed at.
 * This is the remembered-quality fallback: a viewer who chose 1080p
 * on a title that only offers 720p/480p starts at 720p, not back on
 * Auto as if they had never chosen.
 */
fun nearestBandOnLadder(targetBand: String, rungBands: List<String>): String? {
    rungBands.firstOrNull {
        com.raddstream.app.data.QualityCategory.sameCategory(it, targetBand)
    }?.let { return it }
    val targetHeight = bandHeight(targetBand).takeIf { it > 0 } ?: return null
    return rungBands
        .map { it to bandHeight(it) }
        .filter { it.second > 0 }
        .minWithOrNull(
            compareBy<Pair<String, Int>> { kotlin.math.abs(it.second - targetHeight) }
                .thenBy { it.second },
        )?.first
}

/**
 * The Auto start band for this device: the screen/network default
 * ([AutoDefaultQuality.autoDefaultBand] — phone/tablet 720p, slow
 * link 480p) capped by the RAM tier's Auto ceiling
 * ([DeviceTier.defaults]: LOW 480p, MID/HIGH 720p). A low-RAM phone
 * therefore starts Auto at 480p even on a fast link instead of
 * decoding 720p it cannot comfortably hold; the cap only ever lowers
 * the base band, never raises it, and a base band with no known
 * height passes through unchanged. The result still goes through
 * [AutoDefaultQuality.clampToLadder] at the call site, so a ladder
 * with no rung at the capped height fits by the existing clamp rule.
 */
fun ramTierAutoDefaultBand(baseBand: String, tier: RamTier): String {
    val ceiling = DeviceTier.defaults(tier).autoQualityCeiling
    val height = bandHeight(baseBand)
    return if (height > ceiling) "${ceiling}p" else baseBand
}

/**
 * Whether a native audio/subtitle switch the viewer just tapped has
 * actually landed, judged only by what Media3 reports selected —
 * never by the optimistic checkmark. An Off pick (null
 * [requestedId]) is confirmed when nothing native is selected and no
 * overlay subtitle is loaded. A track pick is confirmed when the
 * requested row itself is selected; if the requested row is no
 * longer listed at all (the file/episode changed under the confirm
 * window) the same language actually playing also confirms, because
 * the viewer's language choice is what carries across files. While
 * the requested row is still listed, a different row of the same
 * language playing is NOT a confirmation — that is the switch having
 * failed onto the previous track.
 *
 * [samePlaybackIdentity] is false when the episode/title/file changed
 * under the confirm window. Row ids are positional seats
 * ("g<group>-t<index>"), so the same seat exists in the next file
 * holding a different track: across an identity change a seat match
 * proves nothing and a listed seat must not block the language
 * check — only the chosen language actually playing confirms.
 */
fun trackSwitchConfirmed(
    requestedId: String?,
    requestedLanguage: String?,
    actualId: String?,
    actualLanguage: String?,
    requestedStillListed: Boolean,
    customOverlayLoaded: Boolean,
    samePlaybackIdentity: Boolean = true,
): Boolean = when {
    requestedId == null -> actualId == null && !customOverlayLoaded
    !samePlaybackIdentity -> requestedLanguage != null && actualLanguage != null &&
        AudioTrackMatcher.canonicalLanguageCode(requestedLanguage) ==
        AudioTrackMatcher.canonicalLanguageCode(actualLanguage)
    actualId == requestedId -> true
    requestedStillListed -> false
    else -> requestedLanguage != null && actualLanguage != null &&
        AudioTrackMatcher.canonicalLanguageCode(requestedLanguage) ==
        AudioTrackMatcher.canonicalLanguageCode(actualLanguage)
}

/**
 * Whether a failed track switch may still be reverted: only while
 * the failed pick is still the pick in force (its language is the
 * manual language, or — for an untagged pick that set no language —
 * its row is still the checked row). A newer pick, a Detail
 * dropdown change, or any other intent change supersedes the failed
 * switch, and reverting then would clobber the newer choice. An
 * episode/title/file change ([samePlaybackIdentity] false) also
 * supersedes it: the snapshot's row is a positional seat in the old
 * file, so "reverting" would select whatever track sits in that
 * seat in the new file and erase the viewer's language choice just
 * because one episode does not carry it.
 */
fun trackSwitchStillCurrent(
    currentSelectedId: String?,
    currentManualLanguage: String?,
    requestedId: String?,
    requestedLanguage: String?,
    samePlaybackIdentity: Boolean = true,
): Boolean = if (!samePlaybackIdentity) {
    false
} else if (requestedLanguage != null) {
    currentManualLanguage != null &&
        AudioTrackMatcher.canonicalLanguageCode(currentManualLanguage) ==
        AudioTrackMatcher.canonicalLanguageCode(requestedLanguage)
} else {
    currentSelectedId == requestedId
}

/**
 * The rung playback starts on, and whether Auto may still move it.
 *
 * Precedence, in order: (1) a rung the viewer tapped — a decision outranks
 * everything, including the Settings default and the auto default; (2) the
 * standing default band from Settings, but only when this staging is Auto
 * (the viewer tapped Play, not a rung) or the staged band is not a viewer
 * choice at all — a Settings default is a viewer choice, and the server's
 * staged band is not; (3) the auto default ([autoDefaultBand] — phone
 * 720p, tablet 1080p, slow link 480p), whenever Auto owns the start: the
 * server's staged start band is the server's best rung, not a viewer
 * choice, so the auto default outranks it — this is what stops an Auto
 * play from starting at 1080p on a phone; (4) the staged band, when no
 * auto default was supplied and the staged band is on this ladder; (5)
 * the 480p start, but only when the viewer never picked a default at all
 * and no auto default was supplied — most viewers start on SD, so
 * playback starts light unless the viewer said otherwise. The 480p start
 * is a first rung, not a decision: Auto stays on, so the switcher may
 * climb from 480p once the network proves it can feed a higher rung;
 * (6) the cheapest rung on the ladder — never the server's best-first
 * order, which would start at the top rung the policy exists to avoid.
 * A remembered/default band that is not on this ladder falls to the
 * NEAREST rung on it ([nearestBandOnLadder]) — the viewer's standing
 * choice is honoured as closely as this title allows instead of being
 * dropped back to Auto — and "auto" (or blank) means no default at all — which is
 * why [defaultBandSet] exists: a viewer who picked "Auto" in Settings
 * chose Auto, and must not be silently moved to 480p. Applying a fixed
 * default turns Auto off for this title: a fixed band is a decision, and
 * the director never moves a decision. The 480p start is not a decision
 * — it only names the first rung, so Auto stays on and the director arms
 * on it and climbs from there; the viewer can still switch up, or pick
 * a fixed rung, from the quality sheet.
 *
 * G5 (9 Dec 2026): the staged band is a viewer choice ONLY when the
 * staging says so ([stagedExplicit] — a Detail rung tap, or an in-player
 * rung tap). A Play-button staging carries the winner's print band with
 * `stagedAuto` false and `stagedExplicit` false, and an autoplay-next
 * successor does the same: neither is a tap, so the auto default
 * outranks the staged band there and Auto stays on. A tapped rung that
 * the quality gate filtered off this ladder no longer exists here, so
 * the start falls through to the auto default / 480p / cheapest rung
 * with Auto back on — the tap cannot be honoured on a rung that is
 * gone, and starting light is the honest fallback.
 */
fun resolveStartBandDetailed(
    stagedStartBand: String?,
    stagedAuto: Boolean,
    defaultBand: String,
    rungBands: List<String>,
    defaultBandSet: Boolean = true,
    autoDefaultBand: String? = null,
    stagedExplicit: Boolean = true,
): StartBandDecision {
    // Remembered quality: exact rung when this ladder has it, else
    // the nearest rung — never dropped back to Auto (see
    // [nearestBandOnLadder]). An unrecognised band still resolves to
    // null there and is ignored.
    val default = defaultBand.trim().takeIf {
        it.isNotBlank() && !it.equals(LadderForScope.AUTO, ignoreCase = true)
    }?.let { nearestBandOnLadder(it, rungBands) }
    val autoDefault = autoDefaultBand?.trim()?.takeIf { it.isNotBlank() && rungBands.any { r -> com.raddstream.app.data.QualityCategory.sameCategory(r, it) } }
    val explicitTap = if (!stagedAuto && stagedExplicit) {
        stagedStartBand?.takeIf { rungBands.any { r -> com.raddstream.app.data.QualityCategory.sameCategory(r, it) } }
    } else {
        null
    }
    val decision = when {
        explicitTap != null -> StartBandDecision(explicitTap, false, StartBandSource.TAPPED_RUNG)
        default != null -> StartBandDecision(rungBands.first { com.raddstream.app.data.QualityCategory.sameCategory(it, default) }, false, StartBandSource.SETTINGS_DEFAULT)
        autoDefault != null -> StartBandDecision(rungBands.first { com.raddstream.app.data.QualityCategory.sameCategory(it, autoDefault) }, true, StartBandSource.AUTO_DEFAULT)
        stagedStartBand != null && rungBands.any { com.raddstream.app.data.QualityCategory.sameCategory(it, stagedStartBand) } ->
            StartBandDecision(rungBands.first { com.raddstream.app.data.QualityCategory.sameCategory(it, stagedStartBand) }, true, StartBandSource.STAGED_BAND)
        !defaultBandSet && rungBands.any { com.raddstream.app.data.QualityCategory.sameCategory(it, DEFAULT_START_BAND) } ->
            StartBandDecision(rungBands.first { com.raddstream.app.data.QualityCategory.sameCategory(it, DEFAULT_START_BAND) }, true, StartBandSource.FALLBACK_480P)
        rungBands.isNotEmpty() -> {
            val cheapest = rungBands.minByOrNull { AdaptiveQualitySwitcher.nominalBitrateFor(it) }
                ?: rungBands.first()
            StartBandDecision(cheapest, true, StartBandSource.CHEAPEST_RUNG)
        }
        else -> StartBandDecision(
            stagedStartBand ?: defaultBand,
            stagedAuto,
            if (stagedStartBand != null) StartBandSource.STAGED_BAND else StartBandSource.SETTINGS_DEFAULT,
        )
    }
    // Fallback lane: Auto ceiling 720 on EVERY resolver path (arm,
    // paint, seed, next). A staged server winner or a caller-supplied
    // auto default above 720 beside a playable <=720 rung was the
    // AUTO-1080 black shape returning through the single resolver.
    // Manual tap / Settings default (auto=false) stay exact; a sole
    // above-ceiling ladder keeps its honest band.
    if (!decision.auto) return decision
    val ceiling = LadderForScope.AUTO_FIRST_FRAME_CEILING
    if (bandHeight(decision.band) <= ceiling) return decision
    val bestAllowed = rungBands
        .filter { bandHeight(it) in 1..ceiling }
        .maxByOrNull { bandHeight(it) }
    return if (bestAllowed != null) decision.copy(band = bestAllowed) else decision
}

fun resolveStartBand(
    stagedStartBand: String?,
    stagedAuto: Boolean,
    defaultBand: String,
    rungBands: List<String>,
    defaultBandSet: Boolean = true,
    autoDefaultBand: String? = null,
    stagedExplicit: Boolean = true,
): Pair<String, Boolean> {
    val decision = resolveStartBandDetailed(
        stagedStartBand = stagedStartBand,
        stagedAuto = stagedAuto,
        defaultBand = defaultBand,
        rungBands = rungBands,
        defaultBandSet = defaultBandSet,
        autoDefaultBand = autoDefaultBand,
        stagedExplicit = stagedExplicit,
    )
    return decision.band to decision.auto
}

/**
 * b3745 single start-band resolver: Detail staging, next-episode open and
 * the player UI all call THIS (resolve + Data Saver cap), and the staged
 * plan carries the resolved band. Previously Detail staged the winner
 * band, the service played it, and the player UI resolved a different
 * Auto band — UI/cache/active print diverged.
 */
data class ResolvedStart(val band: String, val auto: Boolean, val capped: Boolean)

fun resolveStagedStart(
    stagedStartBand: String?,
    stagedAuto: Boolean,
    stagedExplicit: Boolean,
    defaultBand: String,
    defaultBandSet: Boolean,
    autoDefaultBand: String?,
    rungBands: List<String>,
    dataSaver: Boolean,
    onWifi: Boolean,
): ResolvedStart {
    val decision = resolveStartBandDetailed(
        stagedStartBand = stagedStartBand,
        stagedAuto = stagedAuto,
        defaultBand = defaultBand,
        rungBands = rungBands,
        defaultBandSet = defaultBandSet,
        autoDefaultBand = autoDefaultBand,
        stagedExplicit = stagedExplicit,
    )
    // 3902: only an Auto-owned start is capped. A tapped rung
    // (stagedExplicit) and a standing Settings default (decision.auto
    // false) are both manual quality choices and are honoured exactly
    // on mobile data; Data Saver caps Auto's pick, not the viewer's.
    val capped = DataSaver.capAutoBand(
        decision.band, rungBands, dataSaver, onWifi,
        manual = stagedExplicit || !decision.auto,
    )
    return ResolvedStart(capped, decision.auto, capped != decision.band)
}

/**
 * A1 (9 Dec 2026, player-universality): the video height a manual band pins
 * inside the manifest. A rung names a *source*; the master behind it still
 * carries several variants, and Media3 drops between them on bandwidth —
 * so picking "1080p" must also cap the variant height at 1080, or a slow
 * link silently plays 480p under a 1080p label. The ladder's own vocabulary
 * (2160p / 1080p / 720p / 480p / sd, see [AdaptiveQuality]) is the table;
 * any other "<n>p" band parses to its number, and anything unrecognised
 * returns null — an unknown band pins nothing rather than guessing a size.
 */
fun maxVideoHeightForBand(band: String?): Int? {
    // Word bands are picks too: "4K"/"UHD"/"FHD"/"HD" used to parse
    // to null here, so a manual 4K pick installed NO pin and Media3
    // ABR could drop to 480p under a 4K label. One category table
    // (QualityCategory.heightOf) names every band spelling; an
    // unknown band still pins nothing rather than guessing.
    val height = com.raddstream.app.data.QualityCategory.heightOf(band)
        ?: return null
    return height.takeIf { it in 144..4320 }
}

/**
 * A1: the max video size a manual band pins — (maxWidth, maxHeight) for
 * [androidx.media3.common.TrackSelectionParameters.Builder.setMaxVideoSize].
 * The width is unconstrained: the "p" in a band names the height, and a
 * wider-than-16:9 variant at that height is still that band. Null when
 * the band is unknown, or when Auto owns the choice — null is "no pin".
 */
fun maxVideoSizeForBand(band: String?): Pair<Int, Int>? =
    maxVideoHeightForBand(band)?.let { Int.MAX_VALUE to it }

/**
 * A1: the (width, height) cap a quality choice installs, or null for "no
 * cap". A manual pick pins its band; Auto — and a band with no known
 * height — pins nothing, so Media3 adapts freely inside the manifest.
 * Pure so a JVM test can prove both halves without a player: a manual
 * 1080p pick writes the cap, re-selecting Auto clears it.
 */
fun manualVideoConstraint(auto: Boolean, band: String?): Pair<Int, Int>? =
    if (auto) null else maxVideoSizeForBand(band)

/**
 * Quality-lock constraint for a (re-)arm or a quality pick: a manual
 * band caps at its exact height; a locked Auto band caps at its
 * category ceiling. Auto must never clear the cap here — re-arm fires
 * on settings/entitlement collects mid-video, and clearing let Media3
 * ABR ramp inside the manifest until (unless) another tracks report
 * re-pinned it. The exact in-category variant override, when tracks
 * are known, still replaces this cap in applyManualVideoConstraint.
 * Top category (2160p) has no ceiling: null, the override pins it.
 */
fun lockedVideoConstraint(auto: Boolean, band: String?): Pair<Int, Int>? =
    // One ABR owner: the same category ceiling abrConstraint and
    // the free cap install (720p -> 900). The exact-height cap
    // this used to write on every re-arm excluded the selected
    // category's own 768/800 variant and fought the exact
    // in-manifest override the tracks report had pinned, so
    // re-arm collects flapped selection to a lower/no variant
    // (black) until the next report. The ceiling is still the
    // selected category's top: it never admits the next
    // category (1080p) under a 720p pick.
    (categoryCeilingHeightForBand(band) ?: maxVideoHeightForBand(band))
        ?.let { Int.MAX_VALUE to it }

/**
 * Auto-quality-lock (owner rule): Auto chooses ONCE at start, then the
 * same quality stays for the whole video — manual change only, no
 * start-low/ramp-up. The director lock already stops separate-print
 * switching; this names the band that must ALSO be pinned inside one
 * HLS manifest, where Media3 ABR otherwise adapts freely under an Auto
 * label. Precedence: a hand pick, then a refused-band step-down, then
 * the locked Auto band. An unlocked or non-Auto director pins nothing.
 */
fun lockedAutoPinBand(
    manualBand: String?,
    refusedBand: String?,
    qualityAuto: Boolean,
    directorAuto: Boolean,
    directorLocked: Boolean,
    directorBand: String?,
): String? = manualBand ?: refusedBand
    ?: directorBand?.takeIf { qualityAuto && directorAuto && directorLocked }

/**
 * Top height of [band]'s quality category (480p -> 600, 720p -> 900):
 * the cap for a locked Auto band whose manifest holds no variant in the
 * category. Capping at the exact label height would exclude the very
 * 540/692 variants the category exists for; capping at the ceiling
 * still stops ABR climbing into the next category. Null for the top
 * category / unknown band: nothing above to climb into, pin nothing.
 */
fun categoryCeilingHeightForBand(band: String?): Int? {
    val height = maxVideoHeightForBand(band) ?: return null
    return when (com.raddstream.app.data.QualityCategory.labelForHeight(height)) {
        "144p" -> 180
        "240p" -> 300
        "360p" -> 420
        "480p" -> 600
        "720p" -> 900
        "1080p" -> 1260
        "1440p" -> 1800
        else -> null
    }
}

/**
 * A1: the live-variant label for the Quality sheet — "1080p · 5.8 Mbps",
 * "720p" when the manifest names no bitrate, or null when the player has
 * reported neither height nor bitrate yet. The sheet shows what is
 * actually playing, not just which rung was picked.
 */
fun playingVideoVariantLabel(height: Int?, bitrate: Int?): String? {
    val parts = listOfNotNull(
        height?.takeIf { it > 0 }?.let { "${it}p" },
        bitrate?.takeIf { it > 0 }?.let {
            "%.1f Mbps".format(java.util.Locale.US, it / 1_000_000f)
        },
    )
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

/**
 * One ABR owner (30 Dec 2026): the single constraint every writer
 * installs — manual band, refused-band step-down, locked Auto band,
 * and the software-decoder cap, resolved in ONE pure function.
 * Before this the VM pin, the service's refused-band pin and the
 * quality-pick write each computed their own cap, so a cap added
 * to one (SW 720p) silently missed the others and Media3 ABR
 * climbed back through the gap. The director itself never moves a
 * rung after the start lock (AutoQualityDirector.isEnabled is
 * false once locked); this constraint, re-asserted on every tracks
 * report, is the whole adaptive policy. [band] is the band whose
 * in-manifest variant may be pinned exactly; [maxHeight] is the
 * ceiling when no exact variant exists (category ceiling for a
 * locked Auto band, exact height for a hand pick, SW cap over
 * both). Null band + a height is the SW-only ceiling.
 */
data class AbrConstraint(
    val band: String?,
    val maxHeight: Int?,
    val minHeight: Int? = null,
)

/** Bottom height of [band]'s category (720p -> 601): manual pin floor. */
fun categoryFloorHeightForBand(band: String?): Int? {
    val height = maxVideoHeightForBand(band) ?: return null
    return when (com.raddstream.app.data.QualityCategory.labelForHeight(height)) {
        "144p" -> 1
        "240p" -> 181
        "360p" -> 301
        "480p" -> 421
        "720p" -> 601
        "1080p" -> 901
        "1440p" -> 1261
        "2160p" -> 1801
        else -> null
    }
}

fun abrConstraint(
    manualBand: String?,
    refusedBand: String?,
    qualityAuto: Boolean,
    directorAuto: Boolean,
    directorLocked: Boolean,
    directorBand: String?,
    decoderMode: DecoderMode,
    qualityMode: QualityMode = QualityMode.EXACT,
): AbrConstraint {
    // Smooth (2 Jan 2027): a hand pick is a cap, not a pin. Band
    // null = no exact in-manifest override and no floor, so ABR
    // starts low/fast and climbs to the cap category, never
    // above it; a stall may sit below the cap under an honest
    // selected/playing label. Exact keeps the pin below; Auto
    // (no manual band) is unchanged in both modes.
    if (qualityMode == QualityMode.SMOOTH && manualBand != null) {
        // Refused-band walk already proved this copy's cap variant
        // bad and pinned lower in the service; honour that lower
        // ceiling here or the tracks-report re-apply clears the
        // service pin and ABR re-climbs to the refused variant
        // (stall loop). Selected cap/label stay; a fresh pick or
        // new bundle clears the refused ceiling.
        val cap = listOfNotNull(
            categoryCeilingHeightForBand(manualBand),
            categoryCeilingHeightForBand(refusedBand),
        ).minOrNull()
            ?: maxVideoHeightForBand(manualBand)
        return AbrConstraint(
            band = null,
            maxHeight = DecoderMode.cappedHeight(decoderMode, cap),
            minHeight = null,
        )
    }
    val band = lockedAutoPinBand(
        manualBand = manualBand,
        refusedBand = refusedBand,
        qualityAuto = qualityAuto,
        directorAuto = directorAuto,
        directorLocked = directorLocked,
        directorBand = directorBand,
    )
    val autoLockedOnly = manualBand == null && refusedBand == null && band != null
    // Perf team5 (2 Jan 2027): cap at the category ceiling, not the
    // exact label height -- a 720p pick whose only 720-category
    // variant is 768 was capped at 720, excluding it, and ABR
    // silently played 480/360 under the 720 label. Free/SW ceilings
    // still apply on top in applyVideoSizeConstraint.
    val bandCeiling = categoryCeilingHeightForBand(band)
        ?: maxVideoHeightForBand(band)
    return AbrConstraint(
        band = band,
        maxHeight = DecoderMode.cappedHeight(decoderMode, bandCeiling),
        // Manual/locked band is exact category: floor stops ABR
        // dropping below pick when exact variant override absent.
        // SW cap above pick: no floor (capped picture is honest).
        minHeight = categoryFloorHeightForBand(band)?.takeIf {
            bandCeiling == null || it <= (DecoderMode.cappedHeight(decoderMode, bandCeiling) ?: Int.MAX_VALUE)
        },
    )
}
