package com.raddstream.app.viewmodel

import com.raddstream.app.data.RegionChoices
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.network.models.Resolution
import java.io.IOException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

/**
 * Audit #1 — the audio word the detail load sends with `?warm=1`: the
 * region card's own promise, or null when the region has no stance (an
 * East Asian viewer wants the original track — naming another language
 * would demote the track they asked for). A null is omitted from the
 * query, never sent as an empty value; an unknown region falls back to
 * the default card, never to a guess.
 */
internal fun detailWarmAudio(region: String): String? =
    RegionChoices.byId(region).audioLanguage

/**
 * Language poster: the tapped card's audio outranks the region
 * word for THIS Detail session — a Tamil poster warms/opens as
 * Tamil even for a Desi viewer. Canonical display spelling
 * ("Tamil"), matching the region words the server already
 * reads; an unreadable card word falls back to the region.
 * Session-only: nothing here writes the stored preference.
 */
internal fun detailWarmAudio(region: String, openAudio: String?): String? =
    com.raddstream.app.network.models.WireText.languageDisplayName(openAudio)
        ?: detailWarmAudio(region)

/**
 * Gap A2 — pre-resolve the top link on detail open, so pressing Play does not
 * pay the `playV2` round trip first.
 *
 * The detail screen already calls `playV2` at Play-press time with a
 * ceiling ([DetailViewModel.playPrint], [PLAY_V2_TIMEOUT_MS]); this file
 * holds the two pure decisions that move that call earlier, so both paths
 * can be pinned by a test without a repository:
 *
 *  - [bestPrintOf]: the same "best" the screen's own Play button offers
 *    (highest `rankKey` across every print of the title), so the
 *    pre-resolve warms the link Play would actually press. It is
 *    deliberately VIP-blind — the raw best, whatever the caller may play —
 *    so [bestPlayablePrintOf] is the one Play paths call: the best print
 *    the caller may actually play, never a VIP-only tier for a free viewer.
 *  - [isPreresolveFresh]: a pre-resolved bundle is reused only for the
 *    print it was resolved for, and only inside [PRERESOLVE_FRESH_MS].
 *    The window is short on purpose — the bundle itself carries a session
 *    expiry the player still enforces at load time, so this is only the
 *    "don't re-call for the same tap" guard, never a second TTL.
 */
internal const val PRERESOLVE_FRESH_MS: Long = 120_000L

/**
 * Episode resolve identity token (5059 checker): only the LATEST
 * episode tap may crown. Every tap — including one queued while an
 * earlier resolve is still minting/loading — bumps the token and
 * names the latest target. A resolve that finishes for any other
 * episode is stale: dropped at the crown door (nav/staging), never
 * played briefly before the queued episode fires. Rapid
 * E1 -> E3 -> E4 lands E4 only. Pure.
 */
internal class EpisodeResolveGate {
    var latestToken: Long = 0L
        private set
    var latestTarget: Pair<Int, Int>? = null
        private set

    /** One episode tap (immediate or queued) supersedes all earlier resolves. */
    fun tap(season: Int, episode: Int): Long {
        latestTarget = season to episode
        return ++latestToken
    }

    /** Token a resolve starting now carries to its crown door. */
    fun capture(): Long = latestToken

    /**
     * True when a resolve carrying [token] for ([season], [episode])
     * must not crown: a later tap named a different episode. The
     * same episode re-tapped is the same identity, never stale.
     * An unnamed resolve (null scope) started before the latest
     * episode tap is superseded by that tap.
     */
    /** Resolve ended with nothing queued: next tap starts a fresh identity. */
    fun clear() {
        latestTarget = null
    }

    fun isStale(token: Long, season: Int?, episode: Int?): Boolean {
        val latest = latestTarget
        // Same identity as the latest tap (incl. its season pack):
        // never stale, however many re-taps bumped the token.
        if (latest != null && when {
                episode == null && season != null -> season == latest.first
                season == null && episode != null -> episode == latest.second
                season != null && episode != null ->
                    (season to episode) == latest
                else -> false
            }
        ) return false
        // A resolve carrying an older token was superseded by a
        // later tap — stale even after that tap crowned and cleared.
        if (token < latestToken) return true
        if (latest == null) return false
        // Door opened after the latest tap for a different episode
        // while that tap is still the live intent.
        return when {
            episode == null && season != null -> season != latest.first
            season == null && episode != null -> episode != latest.second
            season == null || episode == null -> false
            else -> (season to episode) != latest
        }
    }
}

internal fun releaseIdUsesLegacyNamespace(workId: Long, guideUnitId: Int?): Boolean =
    workId < 0 || guideUnitId != null

internal fun inlineResumeProgressValid(positionMs: Long, durationMs: Long): Boolean =
    // End/shared clock guard (27 Dec 2026): a position at/near the
    // end (or past it) is a finished/shared clock, never this
    // title's resume — banking it made fullscreen land at end and
    // auto-advance episode. 10s tail = credits/end, restart own.
    // Unknown duration (preview probe silent) still banks: dropping
    // it reset fullscreen to 0:00 (30 Dec 2026). Known duration keeps
    // the end guard above.
    positionMs > 0L && (durationMs <= 0L || positionMs < durationMs - 10_000L)

/** Completed Detail bundle dedupe window, aligned with the
 *  repository recipe-plan cache: sequential asks for the same
 *  print/prefer/universe/quality category inside 45 s are one
 *  logical answer, never a second wire call. */
internal const val DETAIL_BUNDLE_CACHE_MS: Long = 45_000L

/**
 * Canonical identity of one Detail playV2 ask. Every input that can
 * change the server answer is in the key; equivalent quality
 * spellings (480p_or_lower / 540p / 480p) collapse to one category.
 * The old release|raw-quality key both split equivalent asks and
 * could join asks with different prefer/universe.
 */
internal fun detailBundleKey(
    releaseId: Int,
    prefer: String?,
    legacyReleaseId: Boolean,
    quality: String?,
    // Host-isolation generation: a flip orphans the cached
    // bundle and any in-flight join by key.
    generation: String? = null,
): String = listOf(
    releaseId.toString(),
    prefer?.trim()?.takeIf { it.isNotEmpty() }?.lowercase() ?: "quality",
    if (legacyReleaseId) "legacy" else "cat",
    com.raddstream.app.data.QualityCategory.canonicalBandKey(quality),
    generation?.trim().orEmpty(),
).joinToString("|")

internal fun detailBundleCacheFresh(storedAtMs: Long, nowMs: Long): Boolean =
    nowMs >= storedAtMs && nowMs - storedAtMs <= DETAIL_BUNDLE_CACHE_MS

/**
 * Pre-resolve better (2026-11-13) — the byte seed's linger: how long the
 * viewer must stay on the detail before the heavy pre-buffer starts.
 *
 * The `playV2` pre-resolve itself stays immediate (one cheap call, and it
 * is what makes Play instant), but the seed that follows it pulls up to a
 * whole ahead-window in 1 MiB chunks — 36–54 stream GETs over 60–85 s in
 * the two BrowserStack sessions, enough to trip the server's 429 bucket.
 * A viewer who opens a title by accident (a carousel swipe, a mistap)
 * leaves within a second or two; 3 s is past that flinch and still well
 * before a genuinely interested viewer taps Play (the S6 Play tap came
 * ~30 s after the detail opened, and the seed only needs ~12–16 s for its
 * 8 MiB first window). A seed that never starts costs nothing; a seed
 * that starts 3 s late still leaves Play fast, because Play reuses the
 * bundle instantly and the player extends the window from the seeded
 * prefix. The wait runs in `viewModelScope`, so leaving the detail
 * cancels it outright — the re-check below is the second line of defence
 * for a network change or a superseded bundle during the wait.
 */
internal const val PREVIEW_SEED_LINGER_MS: Long = 1_000L

/**
 * Pre-resolve better (2026-11-13) — the re-check after the linger: seed
 * only when this detail's own bundle is still the current one AND the
 * device is still online. Owner 24 Dec: mobile seeds too (capped
 * small by the caller), so the gate is online, not Wi-Fi. A detail
 * re-load clears the cached bundle, so a stale id means a newer load
 * superseded this seed. Pure so a test can pin it without a ViewModel.
 */
internal fun shouldSeedAfterLinger(
    cachedReleaseId: Int?,
    cachedAtMs: Long?,
    releaseId: Int,
    online: Boolean,
    nowMs: Long,
    cachedGeneration: String? = null,
    currentGeneration: String? = null,
): Boolean = online && isPreresolveFresh(
    cachedReleaseId, cachedAtMs, releaseId, nowMs,
    cachedGeneration = cachedGeneration,
    currentGeneration = currentGeneration,
)

internal fun bestPrintOf(layout: ReleaseLayout?): RankedPrint? {
    val all = layout?.let {
        it.workPrints +
            it.seasons.flatMap { season -> season.episodes.flatMap { e -> e.prints } } +
            it.seasons.flatMap { season -> season.packedPrints }
    }.orEmpty()
    return all.maxByOrNull { print -> print.rankKey }
}

/**
 * Salaar (2026-11-13) — the best print the caller may actually play.
 * [bestPrintOf] is the raw best, and on Salaar that is the 2160p 4K print
 * (release 1318138, score 755) — a print the server's preresolve refuses
 * for a free caller (`premium_quality_requires_vip`, zero tiers), so Auto
 * pointing at it is a quality the free viewer can never play. A free
 * caller gets the highest non-VIP print instead (Salaar: the 720p print,
 * release 1318132, score 530, which preresolves playable with a 720p
 * tier); a VIP caller keeps the raw best. Same preference shape as
 * [stepDownPrint] — a playable copy first, any allowed print second —
 * and null when no allowed print remains, so the caller shows the VIP
 * lock instead of pressing a tier it cannot play.
 */
internal fun bestPlayablePrintOf(
    layout: ReleaseLayout?,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? {
    val all = layout?.let {
        it.workPrints +
            it.seasons.flatMap { season -> season.episodes.flatMap { e -> e.prints } } +
            it.seasons.flatMap { season -> season.packedPrints }
    }.orEmpty()
    val allowed = if (premiumAccess) all else all.filter {
        !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap)
    }
    // 31 Dec 2026: playable-first for EVERY caller. Premium used to
    // return the raw best print even when its links were all dead/
    // unusable while a lower print could play (playPrint then said
    // "Nothing playable on this print yet"). A print with a provider
    // page or a keepable link outranks a bare print; the bare-print
    // fallback stays last so playPrint can still ask the server
    // bundle by releaseId, exactly as Download prepare does.
    return allowed.filter { it.playableHere }.maxByOrNull { it.rankKey }
        ?: allowed.filter { print ->
            print.opensProviderPage || print.links.any { it.keepable }
        }.maxByOrNull { it.rankKey }
        ?: allowed.maxByOrNull { it.rankKey }
}

/**
 * Multimovies UI/UX top-10 #6 (Dec 2026) — the remembered server, in this
 * app's terms. Multimovies remembers the server chip that worked
 * (`mm_preferred_server_v1`) and auto-uses it next visit; this app has no
 * hostname on a link ("no hostname lookup exists in this app" —
 * [RankedLink]), so the remembered unit is the PRINT that actually played:
 * the copy (release + stream handle) the last successful Play started.
 * [RememberedPrint] is the stored form; [preferredPrintOf] is the pure
 * decision — the remembered print, but only when it is still in this
 * title's layout AND can actually play right now. A remembered print that
 * went premium-locked, dead, or off the layout returns null, so the caller
 * falls back to [bestPlayablePrintOf] instead of pressing a copy that
 * cannot start. The stream handle is carried for the record, not matched
 * on: a print's links are re-ranked every load, so the release is the
 * stable identity and any of its playable links may serve it.
 */
data class RememberedPrint(
    val releaseId: Int,
    val streamId: String,
    val band: String,
)

internal fun preferredPrintOf(
    layout: ReleaseLayout?,
    remembered: RememberedPrint?,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? {
    if (remembered == null) return null
    val all = layout?.let {
        it.workPrints +
            it.seasons.flatMap { season -> season.episodes.flatMap { e -> e.prints } } +
            it.seasons.flatMap { season -> season.packedPrints }
    }.orEmpty()
    val print = all.firstOrNull { it.releaseId == remembered.releaseId } ?: return null
    if (!print.playableHere) return null
    if (!premiumAccess && VipQualityGate.isPremiumResolution(print.resolution, freeQualityCap)) return null
    return print
}


/**
 * Inline/preresolve scope truth (24 Dec 2026): the warm copy must be
 * the SAME scope Play/Download use — picked season primary episode
 * for a series, work prints for a movie — never the best print of
 * another season. A locked chip audio restricts to prints carrying
 * that language when any scoped print does; unknown-language prints
 * stay eligible only when no scoped print names the language.
 */
internal fun scopedDetailPrints(
    layout: ReleaseLayout?,
    scope: Pair<Int, Int>?,
    audioLanguage: String?,
): List<RankedPrint> {
    if (layout == null) return emptyList()
    val scoped = if (layout.isSeriesLike && scope != null) {
        val season = layout.seasons.firstOrNull { it.number == scope.first }
        val episode = season?.episodes?.firstOrNull { it.numberWithinSeason == scope.second }
        (episode?.prints.orEmpty() + season?.packedPrints.orEmpty())
            .distinctBy { it.releaseId }
    } else if (layout.isSeriesLike) {
        emptyList()
    } else {
        layout.workPrints
    }
    val audio = com.raddstream.app.network.models.WireText.normalizeLanguage(audioLanguage)
        ?: return scoped
    // Hindi/Urdu pair: the player hears the pair language when
    // the pick itself is absent, so a pair-only print is a true
    // match for warm/inline too — excluding it left no warm (or
    // an unknown copy) while fullscreen played the pair track.
    val wire = com.raddstream.app.network.models.WireText
    val wanted = setOfNotNull(audio, wire.audioFallbackLanguage(audio))
    val matching = scoped.filter { print ->
        wire.normalizedLanguages(print.languages).any { it in wanted }
    }
    if (matching.isNotEmpty()) return matching
    // No print names the picked audio: only unknown-language prints
    // stay eligible (the track inside may still be the pick, and the
    // inline/player preferred-audio selection decides). A print known
    // to carry a different language must never warm/play silently
    // while the dropdown names the pick — that was the silent
    // language fallback flaw. No eligible print = no warm, honest.
    return scoped.filter { print ->
        com.raddstream.app.network.models.WireText.normalizedLanguages(print.languages).isEmpty()
    }
}

internal fun bestScopedPlayablePrintOf(
    layout: ReleaseLayout?,
    scope: Pair<Int, Int>?,
    audioLanguage: String?,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? {
    val scoped = scopedDetailPrints(layout, scope, audioLanguage)
    val allowed = if (premiumAccess) scoped else scoped.filter {
        !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap)
    }
    return allowed.filter { it.playableHere }.maxByOrNull { it.rankKey }
        ?: allowed.maxByOrNull { it.rankKey }
}

internal fun isPreresolveFresh(
    cachedReleaseId: Int?,
    cachedAtMs: Long?,
    releaseId: Int,
    nowMs: Long,
    // Host-isolation generation stamp: a pre-flip bundle is
    // never fresh, even inside the 120 s window.
    cachedGeneration: String? = null,
    currentGeneration: String? = null,
): Boolean {
    val atMs = cachedAtMs ?: return false
    if (cachedGeneration != currentGeneration) return false
    if (cachedReleaseId != releaseId) return false
    if (nowMs < atMs) return false
    return nowMs - atMs <= PRERESOLVE_FRESH_MS
}

/** Detail mint race: a minted URL is reused only briefly (host TTLs are short). */
internal const val PREWARM_MINT_FRESH_MS: Long = 90_000L
internal const val PREWARM_MINT_MAX_RECIPES: Int = 3

/** Identity of one Detail-open mint race: same print, band,
 *  best+2 recipes and host-isolation generation. */
internal fun prewarmMintKey(
    releaseId: Int,
    band: String?,
    recipeIds: List<String?>,
    generation: String? = null,
    scopeKey: String? = null,
    audioKey: String? = null,
    subtitleKey: String? = null,
    protocolCopyKey: String? = null,
): String =
    (listOf(releaseId.toString(), band.orEmpty().lowercase(),
        generation?.trim().orEmpty(), scopeKey?.trim().orEmpty(),
        audioKey?.trim()?.lowercase().orEmpty(),
        subtitleKey?.trim()?.lowercase().orEmpty(),
        protocolCopyKey?.trim()?.lowercase().orEmpty()) +
        recipeIds.take(PREWARM_MINT_MAX_RECIPES).map { it.orEmpty() })
        .joinToString("|")

internal fun isPrewarmMintFresh(mintedAtMs: Long?, nowMs: Long): Boolean {
    val atMs = mintedAtMs ?: return false
    return nowMs >= atMs && nowMs - atMs <= PREWARM_MINT_FRESH_MS
}

/**
 * Play may reuse the Detail-open mint only when it actually minted and
 * is inside both the 90 s cap and the recipe's own mint TTL. An
 * all-failed best+2 prewarm must never block Play: the fresh race
 * still tries every recipe past the best+2 (plans hold up to 12).
 */
internal fun shouldReusePrewarmMint(
    minted: Boolean,
    mintedAtMs: Long?,
    nowMs: Long,
    mintTtlSeconds: Long?,
): Boolean {
    if (!minted || !isPrewarmMintFresh(mintedAtMs, nowMs)) return false
    // Unknown TTL stays bounded by the 90 s fresh cap above;
    // a named TTL is capped so a huge value cannot overflow.
    val ttlSeconds = mintTtlSeconds?.takeIf { it > 0 }
        ?.coerceAtMost(86_400L) ?: return true
    return nowMs - mintedAtMs!! <= ttlSeconds * 1000L
}

/**
 * S-11 (8 Dec 2026) — pre-resolve ALL ladder rungs, not just the best print.
 *
 * The detail-open pre-resolve covers only the best print, so any other rung
 * tap re-pays `playV2` (up to 2 s) plus buffering — and the player itself
 * stays cold until Player opens. The rung pass is the same `playV2` the top
 * link already pays, run once per distinct resolution band and VIP-gated
 * the same way ([bestPrintOfBand] never names a locked tier for a free
 * viewer), so a rung Play reuses its bundle instead of calling again.
 *
 *  - [PRERESOLVE_MAX_EXTRA_PRINTS]: at most four prints besides the top
 *    one — a title rarely carries more bands than that, and each extra is
 *    a server round trip spent in the background.
 *  - [PRERESOLVE_REFRESH_AFTER_MS] / [PRERESOLVE_MAX_REFRESHES]: the 120 s
 *    window is refreshed while the page is open — a bundle older than 90 s
 *    is re-resolved, at most twice (~5 min of cover). A viewer who stays
 *    longer pays one fresh call at Play time, exactly as today.
 *  - [PRERESOLVE_MAX_WARM_HANDLES]: the `resolveStream` handle warms are
 *    capped too — the rung taps themselves navigate on ladder handles, not
 *    on print bundles, so warming the handles is what makes the player's
 *    redirector 302 from the banked answer instead of live-resolving.
 */
internal const val PRERESOLVE_MAX_EXTRA_PRINTS: Int = 4
internal const val PRERESOLVE_REFRESH_AFTER_MS: Long = 90_000L
internal const val PRERESOLVE_MAX_REFRESHES: Int = 2
internal const val PRERESOLVE_MAX_WARM_HANDLES: Int = 8
/** S-11 — the ceiling on one `resolveStream` handle warm, same as the Live TV warm. */
internal const val PRERESOLVE_HANDLE_WARM_TIMEOUT_MS: Long = 30_000L

/**
 * S-11 — the other prints worth a `playV2` while the viewer reads the
 * page: one best playable print per distinct resolution band ([bestPrintOfBand]
 * already VIP-gates each), never the top print itself, best-first, capped.
 * A band with no print (or no free one for a free caller) contributes
 * nothing — the caller falls back, never strands the button.
 */
internal fun rungPrintsToPreresolve(
    layout: ReleaseLayout?,
    premiumAccess: Boolean,
    freeQualityCap: String,
    excludeReleaseId: Int?,
    max: Int = PRERESOLVE_MAX_EXTRA_PRINTS,
): List<RankedPrint> {
    val all = layout?.let {
        it.workPrints +
            it.seasons.flatMap { season -> season.episodes.flatMap { e -> e.prints } } +
            it.seasons.flatMap { season -> season.packedPrints }
    }.orEmpty()
    return all.map { it.resolution }
        .filter { it != Resolution.UNKNOWN }
        .distinct()
        .mapNotNull { band -> bestPrintOfBand(layout, band, premiumAccess, freeQualityCap) }
        .filter { it.releaseId != excludeReleaseId }
        .distinctBy { it.releaseId }
        .sortedWith(compareBy<RankedPrint> { when(it.resolution.name){"R720"->0;"R480"->1;"R1080"->2;else->3} }.thenByDescending{it.rankKey})
        .take(max)
}

/**
 * S-11 — the next episode's own print, for a series: the episode the viewer
 * will play next, resolved the same way its tile would ([episodePlayPrint]
 * stepped down through [playStartPrint], so a locked episode print never
 * warms for a free viewer). Null when the title is not a series, the next
 * episode is unknown, or it has nothing playable — the caller then warms
 * nothing instead of pressing another episode's print.
 */
internal fun nextEpisodePrintToPreresolve(
    layout: ReleaseLayout?,
    nextEpisode: Pair<Int, Int>?,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? {
    val (season, episode) = nextEpisode ?: return null
    val print = episodePlayPrint(layout, season, episode) ?: return null
    val start = playStartPrint(layout, print, premiumAccess, freeQualityCap) ?: return null
    return start.takeIf { it.links.any { link -> link.playableHere } }
}

/**
 * S-11 — the ladder handles a rung tap actually navigates on: every
 * playable, VIP-allowed rung of this scope's ladder, provider pages and
 * blank handles excluded, capped. The print bundles cover the Play-button
 * path; these handles cover the quality-sheet path, whose player load
 * follows the redirector — a warmed handle 302s from the banked answer.
 */
internal fun rungWarmHandles(
    ladder: LadderForScope,
    premiumAccess: Boolean,
    freeQualityCap: String,
    max: Int = PRERESOLVE_MAX_WARM_HANDLES,
): List<String> =
    ladder.options
        .filter {
            it.playsHere &&
                !it.isProviderPage &&
                it.streamId.isNotBlank() &&
                VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap) &&
                // The label is the fallback for a rung with no canonical
                // band — and a bare "1080p" title IS a premium hint, so the
                // check must not run for a premium viewer, or their own
                // 1080p rung would be excluded from its own warm. Same
                // shape as [autoOptionFor]: premium keeps the rung, free
                // loses it to the label.
                (premiumAccess || !VipQualityGate.isPremiumLabel(it.title, freeQualityCap))
        }
        .sortedWith(compareBy { when(it.band.lowercase()){"720p"->0;"480p"->1;"1080p"->2;else->3} })
        .flatMap { listOf(it.streamId) + it.backupHandles.take(2) }
        .distinct()
        .take(max)

/**
 * S-11 — the refresh rule: a bundle older than [PRERESOLVE_REFRESH_AFTER_MS]
 * is re-resolved while the page is open; a missing bundle (never landed)
 * counts as stale, so the refresh also retries a failed first pass. A
 * bundle from the future (clock skew) is never stale.
 */
internal fun shouldRefreshPreresolve(cachedAtMs: Long?, nowMs: Long): Boolean {
    val atMs = cachedAtMs ?: return true
    if (nowMs < atMs) return false
    return nowMs - atMs > PRERESOLVE_REFRESH_AFTER_MS
}

/**
 * Salaar (2026-11-12) — step down from a premium print the server would not
 * bundle. The mint refuses a gated print for a free caller, and the print's
 * own link 402s at press time, so pressing it anyway burns the player's
 * whole watchdog budget on copies that cannot play. The step-down is the
 * best print the caller may actually play (highest `rankKey` among the
 * prints the quality cap allows, never the failed print itself), preferring
 * one with a playable copy — a free print with nothing playable is still a
 * better answer than a gated one, but only when nothing better exists.
 * Null when the caller already has premium access (their empty bundle is a
 * transient or dead print, not a gate) or when no allowed print remains.
 */
internal fun stepDownPrint(
    layout: ReleaseLayout?,
    failedPrint: RankedPrint,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? {
    if (premiumAccess) return null
    val all = layout?.let {
        it.workPrints +
            it.seasons.flatMap { season -> season.episodes.flatMap { e -> e.prints } } +
            it.seasons.flatMap { season -> season.packedPrints }
    }.orEmpty()
    val allowed = all.filter {
        it.releaseId != failedPrint.releaseId &&
            !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap)
    }
    return allowed.filter { it.playableHere }.maxByOrNull { it.rankKey }
        ?: allowed.maxByOrNull { it.rankKey }
}

/**
 * The print resolution a band string names, or null for Auto / unknown.
 * Bands are the raw resolutions the ladder carries (`2160p`, `1080p`,
 * `720p`, `480p`); the `4k`/`uhd` shorthand the switch may carry maps to
 * 2160p. Anything else is not a band the viewer can pick.
 */
/**
 * 3956: a print resolution matches a picked band by CATEGORY, not exact
 * enum — R480_OR_LOWER prints are the 480p category the chip offered,
 * and exact `== R480` filtering skipped them, so a 480p pick prepared
 * no (or the wrong) print and Download found nothing to save.
 */
internal fun resolutionMatchesBand(resolution: Resolution, wanted: Resolution): Boolean =
    resolution == wanted ||
        (wanted == Resolution.R480 && resolution == Resolution.R480_OR_LOWER) ||
        (wanted == Resolution.R480_OR_LOWER && resolution == Resolution.R480)

internal fun resolutionForBand(band: String?): Resolution? {
    val key = band?.trim()?.lowercase().orEmpty()
    if (key.isEmpty() || key == LadderForScope.AUTO) return null
    if (key == "4k" || key == "uhd") return Resolution.R2160
    return Resolution.fromWire(key).takeIf { it != Resolution.UNKNOWN }
}

/**
 * The best print of one band — the band-scoped twin of
 * [bestPlayablePrintOf]. VIP-aware the same way: a premium caller keeps
 * the band's raw best; a free caller gets the band's best free print,
 * never a locked tier. Null when the title has no print of that band
 * (or no free one for a free caller) — the caller falls back, never
 * strands the button.
 */
internal fun bestPrintOfBand(
    layout: ReleaseLayout?,
    wanted: Resolution,
    premiumAccess: Boolean,
    freeQualityCap: String,
    keepableOnly: Boolean = false,
): RankedPrint? {
    val all = layout?.let {
        it.workPrints +
            it.seasons.flatMap { season -> season.episodes.flatMap { e -> e.prints } } +
            it.seasons.flatMap { season -> season.packedPrints }
    }.orEmpty().filter { resolutionMatchesBand(it.resolution, wanted) }
    // Keepable is a preference, not an exclusion: a band whose
    // prints carry no keepable flag yet still prepares (server
    // verifies), it just ranks behind a keepable print.
    val band = if (keepableOnly && all.any { it.links.any { l -> l.keepable } }) {
        all.filter { it.links.any { l -> l.keepable } }
    } else all
    if (band.isEmpty()) return null
    if (premiumAccess) return band.maxByOrNull { it.rankKey }
    val allowed = band.filter {
        !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap)
    }
    return allowed.filter { it.playableHere }.maxByOrNull { it.rankKey }
        ?: allowed.maxByOrNull { it.rankKey }
}

/**
 * Verified-only downloads (Dec 2026) — the print POST
 * /api/v2/download/prepare verifies: the print the Download button would
 * save. A movie's is the same print Play pre-resolves (best playable,
 * VIP-aware); a series' is the next episode's own best keepable print, so
 * the verdict covers the episode the button saves — falling back to the
 * whole-work best print when the next episode has no print of its own
 * (a season-pack print, which the episode ladder never carries). The
 * fallback never names another episode's print: a verdict for E1 must
 * not gate E2's button. Null when nothing can be verified: the button
 * falls back to its legacy rules instead of preparing a print the viewer
 * cannot save. [band] is the viewer's picked band (6 Dec 2026): a pick
 * verifies that band's print instead of the top print; Auto / null keeps
 * the best print.
 */
internal fun downloadPreparePrint(
    layout: ReleaseLayout?,
    nextEpisode: Pair<Int, Int>?,
    premiumAccess: Boolean,
    freeQualityCap: String,
    band: String? = null,
): RankedPrint? {
    // 6 Dec 2026 (Revyl re-test + emulator run 5): the viewer picked a
    // band in the browse sheet and Download still saved the top print —
    // the prepare was computed once at load for the best print and never
    // followed the selection, so a 720p pick queued the 4K copy with no
    // picker. Verify the print the button would save AT the picked band;
    // no print of that band (or no free one) falls back to the unbanded
    // best print, never a stranded button.
    if (layout?.isSeriesLike == true && nextEpisode != null) {
        // Episode scope never crosses: only the next episode's own prints
        // may verify as the next episode. No whole-work, packed, or other
        // episode print is labelled as this episode; the season fallback
        // probes other episodes explicitly under their own identity.
        val episodePrints = layout.seasons
            .firstOrNull { it.number == nextEpisode.first }
            ?.episodes?.firstOrNull { it.numberWithinSeason == nextEpisode.second }
            ?.prints.orEmpty()
        val wanted = resolutionForBand(band)
        // Exact band first inside this episode; keepable is a preference
        // (server verifies), never cross to another episode/work print.
        val scoped = if (wanted == null) episodePrints else episodePrints.filter { resolutionMatchesBand(it.resolution, wanted) }
        return bestEpisodePrintForDownload(scoped, premiumAccess, freeQualityCap)
            ?: scoped.filter { premiumAccess || !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap) }
                .maxByOrNull { it.rankKey }
            ?: bestEpisodePrintForDownload(episodePrints, premiumAccess, freeQualityCap)
    }
    resolutionForBand(band)?.let { wanted ->
        // Movie: exact picked band first; no such print falls back to
        // best playable (prepare probe only, download enforces exact).
        bestPrintOfBand(layout, wanted, premiumAccess, freeQualityCap, keepableOnly = true)?.let { return it }
    }
    val best = bestPlayablePrintOf(layout, premiumAccess, freeQualityCap) ?: return null
    return playStartPrint(layout, best, premiumAccess, freeQualityCap)
}

/**
 * Verified-only downloads (Dec 2026): the best print of ONE episode the
 * caller may actually save — the episode-scoped twin of
 * [bestPlayablePrintOf]. Only prints with a keepable link count (a page
 * is never a file to verify), and a locked print never wins for a free
 * viewer when a free print of the same episode can play; a premium caller
 * keeps the episode's raw best. Null when the episode has no print the
 * caller may take at all.
 */
internal fun bestEpisodePrintForDownload(
    prints: List<RankedPrint>,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? {
    val keepable = prints.filter { print -> print.links.any { it.keepable } }
    if (premiumAccess) return keepable.maxByOrNull { it.rankKey }
    val allowed = keepable.filter {
        !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap)
    }
    return allowed.filter { it.playableHere }.maxByOrNull { it.rankKey }
        ?: allowed.maxByOrNull { it.rankKey }
}

/**
 * Salaar (2026-11-12) — the print Play actually starts on. A locked print is never
 * the answer when a free print can play: the hero's Watch Now and the print rows
 * step down to the best allowed print first, and only show the VIP lock when no
 * allowed print remains. The old shape showed the lock for a locked best print
 * even while a 720p copy of the same title sat playable — Salaar's detail said
 * "4K and 1080p are part of VIP" for a film with a free 720p print. Null means
 * "locked, and nothing free to fall back to".
 */
internal fun playStartPrint(
    layout: ReleaseLayout?,
    print: RankedPrint,
    premiumAccess: Boolean,
    freeQualityCap: String,
): RankedPrint? =
    if (VipQualityGate.allowsResolution(print.resolution, premiumAccess)) print
    else stepDownPrint(layout, print, premiumAccess, freeQualityCap)

/**
 * Salaar (2026-11-12) — the rung the quality card actually starts on. Same rule as
 * [playStartPrint], for a tapped ladder rung: a locked rung steps down to the best
 * allowed rung that plays here (the ladder is best-first, so the first allowed
 * playable rung is the best free picture), and only when no rung survives does the
 * tap become the VIP lock. A provider page is never a step-down target — a hop
 * must never land on a page — and the failed rung itself is excluded.
 */
internal fun stepDownRung(
    ladder: LadderForScope,
    failed: QualityOption,
    premiumAccess: Boolean,
    freeQualityCap: String,
): QualityOption? {
    if (premiumAccess) return null
    return ladder.options.firstOrNull {
        it.band != failed.band &&
            !it.isProviderPage &&
            it.playsHere &&
            it.streamId.isNotBlank() &&
            VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap) &&
            !VipQualityGate.isPremiumLabel(it.title, freeQualityCap)
    }
}

/**
 * Salaar (2026-11-13) — the rung Auto actually starts at for this viewer.
 * [LadderForScope.autoOption] is the server's pointer, VIP-blind: on
 * Salaar it is the 2160p rung, which the server refuses to bundle for a
 * free caller — so a free Auto must never resolve to it. A premium caller
 * keeps the server pointer. A free caller gets that rung only when it
 * survives the gate, else the best free rung that plays here (the ladder
 * is best-first), else the first allowed rung. Same rule as
 * [VipQualityGate.gate] — band and label both checked — applied at the
 * selection point, so a rung the gate would have removed can never be the
 * Auto answer even if it reaches this function ungated.
 */
internal fun autoOptionFor(
    ladder: LadderForScope,
    premiumAccess: Boolean,
    freeQualityCap: String,
): QualityOption? {
    if (premiumAccess) return ladder.autoOption
    val allowed = ladder.options.filter {
        VipQualityGate.allowsBand(it.band, premiumAccess, freeQualityCap) &&
            !VipQualityGate.isPremiumLabel(it.title, freeQualityCap)
    }
    val chosen = allowed.firstOrNull { it.band == ladder.autoBand }
        ?: allowed.firstOrNull { it.playsHere }
        ?: allowed.firstOrNull() ?: return null
    // Free cap may allow 1080, but Auto first-frame still caps at
    // 720 when a playable <=720/unknown rung exists (APK4414).
    if (com.raddstream.app.player.bandHeight(chosen.band) >
        LadderForScope.AUTO_FIRST_FRAME_CEILING
    ) {
        allowed.filter {
            it.playsHere && com.raddstream.app.player.bandHeight(it.band) in
                1..LadderForScope.AUTO_FIRST_FRAME_CEILING
        }.maxByOrNull { com.raddstream.app.player.bandHeight(it.band) }
            ?.let { return it }
        allowed.firstOrNull {
            it.playsHere && com.raddstream.app.player.bandHeight(it.band) == 0
        }?.let { return it }
    }
    return chosen
}

/**
 * Session 153 — the VIP the quality gate may trust.
 *
 * The entitlement flag alone is not enough: the stream endpoint serves a
 * gated band only to a caller carrying a live VIP capability (the signed
 * pass), and the Sauce Labs device test proved a trial account can hold
 * `vip=true` while its presses are still refused (402 on every gated
 * handle, while the same handle with a fresh pass 302s). The gate lifts
 * only when the account is VIP AND a live pass is in hand; anything else
 * is a free viewer for quality purposes, so Auto resolves to the best free
 * print (720p on Salaar) and the ladder, the card, the player and the
 * preresolve all agree — they all read `premiumAccess`, which is built
 * from this. A VIP whose pass has not landed yet sees the free ladder
 * until the pass arrives; the entitlement refresh re-publishes then, so
 * the gate lifts without reopening the screen.
 */
internal fun qualityVipAccess(serverVip: Boolean, hasLiveVipPass: Boolean): Boolean =
    serverVip && hasLiveVipPass

/**
 * Session 153 — is this rung the ladder's Auto pick.
 *
 * The same pointer the card reads ([LadderForScope.effectiveAutoBand]),
 * not the server's raw `autoBand`: the gate nulls `autoBand` on a gated
 * ladder, so comparing against it would record `auto = false` for an Auto
 * play staged from a gated ladder, and the player would never step down
 * from it. The effective band survives the gate, so a gated Auto play is
 * still recognised as Auto.
 */
internal fun isAutoRung(ladder: LadderForScope, option: QualityOption): Boolean =
    ladder.effectiveAutoBand != null && option.band == ladder.effectiveAutoBand

/**
 * Session 153 — the rung of one band, for staging a step-down plan.
 * The winner's print is known by its resolution band, not by a link, so
 * the Play-button path stages the rungs of the winner's band this way.
 */
internal fun rungForBand(ladder: LadderForScope, band: String): QualityOption? =
    ladder.options.firstOrNull { it.band == band }

/**
 * Gap A2 follow-up — the scope warm: the handle the quality card's Auto rung
 * would press for one season/episode scope, or null when the scope has
 * nothing playable here. The detail-open warm covers only the title's best
 * print and the server warms only the first scope, so an episode the viewer
 * is looking at would otherwise pay its 5-11 s live resolve inside the
 * player. Warming this handle (a metadata ask on our own redirector) makes
 * the server live-resolve AND bank the answer, so the Play press 302s from
 * cache. A download-only rung is never warmed — its handle is not a stream.
 *
 * Salaar (2026-11-13): the warm resolves Auto through [autoOptionFor], so
 * a free viewer warms the best free rung, never a gated one — warming a
 * rung the viewer may not play would spend the server's answer on nothing.
 */
internal fun scopeWarmHandle(
    ladder: LadderForScope,
    premiumAccess: Boolean,
    freeQualityCap: String,
): String? {
    val auto = autoOptionFor(ladder, premiumAccess, freeQualityCap) ?: return null
    if (!auto.playsHere) return null
    return auto.streamId.takeIf { it.isNotBlank() }
}

/** The same warm with no VIP question asked: the server pointer, as before. */
internal fun scopeWarmHandle(ladder: LadderForScope): String? =
    scopeWarmHandle(ladder, premiumAccess = true, freeQualityCap = "720p")

/**
 * Batch C — the warm's own guard: a blank handle warms nothing, and a
 * handle warmed successfully once is not warmed again (the banked answer
 * lives for hours; re-asking on every tap would spend the server's
 * resolve budget for nothing). A warm that FAILED marks nothing, so the
 * caller retries the link it still needs. Pure so a test can pin it
 * without a ViewModel; the same rule the ViewModel's play path applies
 * inline when it warms a scope's handle.
 */
internal fun shouldWarmHandle(handle: String, lastWarmedHandle: String?): Boolean =
    handle.isNotBlank() && handle != lastWarmedHandle

/**
 * Gap A2 follow-up — the fallback's runner-ups: the other playable copies
 * of the same print, for the play path that never got a server bundle.
 * The v2 bundle stages its own runner-ups and the ladder stages its rung's,
 * but the client-side fallback (`playLink`) launched a bare
 * single-rendition bundle, so the 20 s watchdog could only retry the same
 * slow address and then give up. Same print, same quality, different copy —
 * exactly what a silent hop within the rung is for. Provider pages are
 * never backups (a hop must never land on a page), dead links are never
 * backups, and the list is capped so one print cannot stage the whole
 * ladder.
 */
internal fun siblingBackupHandles(
    print: RankedPrint,
    link: RankedLink,
    max: Int = 5,
): List<String> =
    print.links
        .filter { it.playableHere && !it.isProviderPage && it.streamId != link.streamId }
        .map { it.streamId }
        .filter { it.isNotBlank() }
        .distinct()
        .take(max)

/**
 * Appetize FAILED 2 (2026-11-12) — the detail-load retry policy.
 *
 * The device test showed detail pages failing on FIRST load ("Failed to
 * load details. Check connection.") and loading fully on a manual Retry,
 * every time. The failure class is transient by construction: the server
 * chain for a v2 detail is slow cold (the family work-ref lookup alone was
 * a 4.8 s full-table scan, the bridge another 4.7-6.4 s), so a first call
 * can trip over a deadline, a reset socket, or a 429/503 under load — and
 * the second call, warm, sails through. The load therefore retries itself,
 * with the same backoff a thumb-tap would have cost, instead of making
 * the viewer tap Retry.
 *
 * The policy is deliberately narrow, and it is pure so a test can pin it:
 *
 *  - [isTransientDetailError]: only transport failures (`IOException`,
 *    including timeouts), a catalog client that is not ready yet
 *    (`IllegalStateException` — no server URL on the first call, which
 *    heals on re-call), and retryable HTTP statuses (429, 5xx) retry. A
 *    parse/mapping error, a 400/403/404, or a bad address is deterministic
 *    — retrying it would fail identically and burn the server's budget.
 *    Cancellation is never transient: a cancelled load aborts at once.
 *  - [detailLoadBackoffMs]: 600 ms after the first failure, 1.5 s after the
 *    second — short enough to feel instant, long enough for the server's
 *    per-minute bucket to breathe.
 *  - A null detail retries once ([DETAIL_LOAD_NULL_RETRIES]): the v2 path
 *    swallows HTTP/IO failures into null inside the repository, and the
 *    v1 path answers null when the server sends no detail
 *    (`success` false) or the call could not be asked at all — so a
 *    null is the only shape those failures take there. A title that
 *    genuinely is not on the server answers null twice and stays
 *    "not available". A 429/503 on the v1 path throws instead (DT-8,
 *    Dec 2026) and retries through [isTransientDetailError].
 */
// Session 156 (2026-11-13): four attempts, not three — the Sauce Labs S3
// re-test showed a first tap dying with no request reaching the server and
// the retry window closing before the connection recovered. The fourth
// attempt costs one more 1.5 s backoff, and only when all three before it
// failed; a server that is genuinely down still answers with an error,
// just 1.5 s later.
internal const val DETAIL_LOAD_MAX_ATTEMPTS: Int = 4
/**
 * Session 153: a null after a swallowed timeout deserves two more chances,
 * not one — the first tap on a cold connection can die before any byte
 * leaves the device, and a single retry is not enough to cover a cold
 * pool plus a slow first call. The v2 path swallows HTTP/IO failures into
 * null inside the repository, and the v1 path answers null when the server
 * sends no detail or the call could not be asked — so a null is the only
 * shape those failures take there. A title that genuinely is not on the
 * server answers null three times and stays "not available". A 429/503 on
 * the v1 path throws instead (DT-8, Dec 2026) and retries through
 * isTransientDetailError, not through this null budget.
 */
internal const val DETAIL_LOAD_NULL_RETRIES: Int = 2

/**
 * App-speed (Nov 2026): how many similar titles get their detail warmed
 * into the memory cache when the Similar rail lands. Two: the viewer taps
 * the first row first, and each warm is a full 441 KB detail fetch — more
 * would spend bandwidth on titles nobody opens. Gated on the metered rule
 * in [DetailViewModel.loadSimilarTitles]; a title already cached costs no
 * fetch at all.
 */
internal const val SIMILAR_DETAIL_PREFETCH_MAX: Int = 2

internal fun detailLoadBackoffMs(attempt: Int): Long =
    when (attempt) {
        1 -> 600L
        else -> 1_500L
    }

internal fun isTransientDetailError(ex: Exception): Boolean {
    // Cancellation aborts the load at once — it must never be retried.
    // This guard matters because CancellationException extends
    // IllegalStateException, which the branch below treats as transient.
    if (ex is CancellationException) return false
    // Parent fixup (Session 156): java.util.concurrent.CancellationException
    // is a sibling, not a subclass, of the coroutines one — it extends
    // IllegalStateException too, so without this line it would fall through
    // to the transient branch and a cancelled load would retry instead of
    // aborting. Both cancellation signals abort at once.
    if (ex is java.util.concurrent.CancellationException) return false
    if (ex is IOException) return true
    // Session 156 (2026-11-13): the provider throws IllegalStateException
    // when the catalog client has no server URL yet — a first-call-only
    // failure that heals on re-call. S3 showed a first tap dying with no
    // request on the wire and the "Failed to load details" screen; that
    // error must retry like any other first-call failure, never fail the
    // tap outright.
    if (ex is IllegalStateException) return true
    if (ex is HttpException) return ex.code() == 429 || ex.code() >= 500
    return false
}

/**
 * Appetize FAILED 1 (2026-11-12) — the `playV2` ceilings.
 *
 * Both were 2 s, set when the bundle call was assumed to answer in
 * milliseconds. Measured from the server (2026-11-12, 1-vCPU box), the call
 * alone costs 0.25-0.37 s of CPU in the per-request version-vector read
 * plus the bundle reads, so under load 2 s times out a call that would
 * have answered — and the fallback is a cold single link, strictly worse
 * than the ranked bundle with its runner-ups. The expected case is still
 * well under a second; the ceilings are a margin, not a wait. Both are
 * far under the player's 20 s watchdog (which only starts at playback),
 * and neither call resolves a link — the resolve is paid by the server
 * warm and inside the player — so a longer ceiling cannot stall playback,
 * it only lets the bundle arrive.
 */
internal const val PRERESOLVE_TIMEOUT_MS: Long = 10_000L
// Audit 2026-12-13: aligned with the pre-resolve ceiling — Play joins
// the in-flight pre-resolve, so a shorter press ceiling only discarded
// a call that was about to answer.
internal const val PLAY_V2_TIMEOUT_MS: Long = PRERESOLVE_TIMEOUT_MS

/**
 * Hybrid recipe engine (10 Dec 2026): the ceiling on the play-time mint
 * walk (up to 3 recipes × 2 attempts, each step up to a 30 s call
 * timeout). Past it the mint is abandoned and Play falls through to the
 * candidate path — a dead recipe must never hold the Play button longer
 * than a slow network already would.
 */
internal const val RECIPE_MINT_TIMEOUT_MS: Long = 20_000L

/**
 * Verified-only downloads (Dec 2026): the client safety ceiling on the
 * exact-band prepare call. 12 s: the server hunts one band for 6 s
 * after building its slots, and live exact answers measured 8-12 s —
 * the old 9 s ceiling abandoned verified episode copies mid-answer
 * and read "No download" falsely. Past 12 s the call is abandoned
 * and treated as zero qualities — a disabled "No download
 * available" the delayed re-prepare can still overturn, never a
 * button that waits forever. The season fallback probes run in
 * parallel inside the same ceiling, so five probes cost one wait.
 */
internal const val DOWNLOAD_PREPARE_TIMEOUT_MS: Long = 12_000L

/**
 * Season-scope prepare (Dec 2026): how many further episodes the
 * season fallback probes after the next episode fails to verify.
 * Four extra probes plus the next episode is five prepare calls at
 * most, in parallel inside the same ceiling — cheap by construction, and
 * enough to cover a whole short season (Peaky Blinders: 6 episodes
 * a season). A long season (CID) proves itself on its first
 * episodes; a season whose first five episodes all fail to verify
 * still answers None honestly rather than probing hundreds of
 * releases. The fallback never re-probes the next episode, and it
 * never re-fetches the layout — the episode prints are already on
 * the page.
 */
internal const val SEASON_PREPARE_MAX_PROBES: Int = 4

/**
 * Season-scope prepare (Dec 2026): the best keepable print of ONE
 * episode the prepare may verify — the episode-scoped twin of the
 * next-episode path in [downloadPreparePrint]. The picked band wins
 * when the episode has a keepable print in it, else the episode's
 * best keepable print. Null when the episode has nothing the viewer
 * may take at all (no keepable print, or every print locked for a
 * free viewer) — such an episode is skipped, never probed.
 */
/**
 * 3831 audit: exact-band prepare print for ONE batch episode. No
 * fallback band and no packed/range print — preparing another
 * band's release for an exact-band batch is the wrong copy.
 */
internal fun batchEpisodePreparePrint(
    episode: EpisodeGroup,
    premiumAccess: Boolean,
    freeQualityCap: String,
    band: String,
): RankedPrint? {
    val wanted = resolutionForBand(band) ?: return null
    // Unknown-resolution prints may still carry the band (sample
    // recipe masters do); a different KNOWN band never prepares.
    val scoped = episode.prints.filter {
        (resolutionMatchesBand(it.resolution, wanted) || it.resolution == Resolution.UNKNOWN) && !it.isPacked
    }
    return bestEpisodePrintForDownload(scoped, premiumAccess, freeQualityCap)
}

internal fun seasonEpisodePreparePrint(
    episode: EpisodeGroup,
    premiumAccess: Boolean,
    freeQualityCap: String,
    band: String? = null,
): RankedPrint? {
    val wanted = resolutionForBand(band)
    val scoped = if (wanted == null) episode.prints else episode.prints.filter { resolutionMatchesBand(it.resolution, wanted) }
    // Season scope is keepable-strict: no keepable print = skip episode.
    return bestEpisodePrintForDownload(scoped, premiumAccess, freeQualityCap)
        ?: if (wanted == null) null else bestEpisodePrintForDownload(episode.prints, premiumAccess, freeQualityCap)
}

/**
 * Season-scope prepare (Dec 2026): the fallback probe list — the
 * season's episodes in order, each with the print the prepare would
 * verify, skipping the next episode (already tried), packed-only
 * episodes (their file is the season pack, not an episode file) and
 * episodes with no keepable print. Capped at [maxProbes] so a long
 * season never turns one prepare into hundreds of calls. Pure, so a
 * test can pin the order, the skips and the cap without a repository.
 * The caller passes the next episode's own season.
 */
internal fun seasonFallbackPrints(
    season: SeasonGroup,
    nextEpisode: Pair<Int, Int>,
    premiumAccess: Boolean,
    freeQualityCap: String,
    band: String? = null,
    maxProbes: Int = SEASON_PREPARE_MAX_PROBES,
): List<Pair<Pair<Int, Int>, RankedPrint>> =
    season.episodes.asSequence()
        .filter { it.numberWithinSeason != nextEpisode.second }
        .filter { !it.onlyPacked }
        .mapNotNull { episode ->
            seasonEpisodePreparePrint(episode, premiumAccess, freeQualityCap, band)
                ?.let { print -> (season.number to episode.numberWithinSeason) to print }
        }
        .take(maxProbes)
        .toList()

/**
 * Movie-scope prepare (13 Dec 2026, Road of Naruto): the fallback probe
 * list when a movie's first prepare print verifies nothing — every
 * other keepable whole-work print the caller may save, best first,
 * capped at [MOVIE_PREPARE_MAX_PROBES]. The season path already probed
 * other episodes; a movie probed ONE print, so a dead 1080p copy left
 * Download disabled ("No verified copy") while a verified 720p/480p
 * copy sat on the same page. Locked prints never probe for a free
 * caller. Pure, so a test pins order/skips/cap without a repository.
 */
internal const val MOVIE_PREPARE_MAX_PROBES: Int = 6

internal fun movieFallbackPrints(
    layout: ReleaseLayout?,
    excludeReleaseId: Int,
    premiumAccess: Boolean,
    freeQualityCap: String,
    maxProbes: Int = MOVIE_PREPARE_MAX_PROBES,
    band: String? = null,
): List<RankedPrint> {
    if (layout == null || layout.isSeriesLike) return emptyList()
    val wanted = resolutionForBand(band)
    return layout.workPrints.asSequence()
        .filter { it.releaseId != excludeReleaseId }
        .filter { wanted == null || resolutionMatchesBand(it.resolution, wanted) }
        .filter { print -> print.links.any { it.keepable } }
        .filter {
            premiumAccess ||
                !VipQualityGate.isPremiumResolution(it.resolution, freeQualityCap)
        }
        .distinctBy { it.releaseId }
        .sortedWith(compareBy<RankedPrint> { when(it.resolution.name){"R720"->0;"R480"->1;"R1080"->2;else->3} }.thenByDescending{it.rankKey})
        .take(maxProbes)
        .toList()
}

/**
 * The Detail dropdown's effective audio pick, pure: the first
 * candidate (explicit pick, card open audio, region warm word,
 * card language) the proven copies actually carry; else the
 * first proven audio (Hindi/Urdu/Punjabi dub first, then the
 * original by name); else the first readable candidate; else
 * the original-language metadata. Null only when nothing at all
 * is known — the dropdown then reads "Original" and the player
 * keeps its own track. Never a language the copy does not carry
 * when proof exists.
 */
internal fun effectiveAudioPick(
    candidates: List<String?>,
    provenLanguages: List<String>,
    originalLanguage: String?,
    explicitPick: String? = null,
): String? {
    val wire = com.raddstream.app.network.models.WireText
    val proven = wire.normalizedLanguages(provenLanguages)
        .filter { it !in setOf("dual", "multi", "dual audio") }
    val readable = candidates.mapNotNull { wire.normalizeLanguage(it) }
    if (proven.isNotEmpty()) {
        // Explicit viewer pick wins; else a Punjabi title plays
        // original Punjabi, never forced Hindi dub.
        wire.normalizeLanguage(explicitPick)?.takeIf { it in proven }?.let { return it }
        val originalEarly = wire.normalizeLanguage(originalLanguage)
        if (originalEarly == "punjabi" && "punjabi" in proven) return "punjabi"
        readable.firstOrNull { it in proven }?.let { return it }
        val dubRank = listOf("hindi", "urdu", "punjabi")
        val original = wire.normalizeLanguage(originalLanguage)
        return proven.sortedWith(
            compareBy(
                { dubRank.indexOf(it).takeIf { i -> i >= 0 } ?: dubRank.size },
                { if (it == original) 0 else 1 },
                { it },
            ),
        ).first()
    }
    return readable.firstOrNull() ?: wire.normalizeLanguage(originalLanguage)
}
