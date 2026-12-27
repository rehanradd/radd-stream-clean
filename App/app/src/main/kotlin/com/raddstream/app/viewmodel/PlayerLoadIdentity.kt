package com.raddstream.app.viewmodel

/**
 * Lane P identity rules (28 Dec 2026, Build 5085 checker batch).
 * Pure so synthetic tests pin every door without a catalog copy:
 * a seek, a load and a fullscreen intent each belong to ONE
 * work/episode/resolve generation — a stale one never paints,
 * seeks or expands on the next title/episode.
 */

/** Work/episode identity for a banked pre-frame seek. */
internal data class PreFrameSeekIdentity(
    val workKey: String?,
    val title: String?,
    val season: Int,
    val episode: Int,
    /** Load-intent generation the seek was tapped on. */
    val loadToken: Long,
)

/**
 * A banked seek survives bundle install only for the SAME work
 * and episode. Same S/E on another work, same title on another
 * work, and unknown identity on either side are all a mismatch:
 * unknown proves nothing, so the seek dies instead of jumping
 * an unrelated title. A quality-switch/retry bundle for the
 * same work+episode keeps it (copy/handle may change).
 */
internal fun preFrameSeekMatchesBundle(
    banked: PreFrameSeekIdentity,
    bundleWorkKey: String?,
    bundleTitle: String?,
    bundleSeason: Int,
    bundleEpisode: Int,
): Boolean {
    val bankedWork = banked.workKey?.takeIf { it.isNotBlank() }
    val nextWork = bundleWorkKey?.takeIf { it.isNotBlank() }
    if (bankedWork != null || nextWork != null) {
        if (bankedWork == null || bankedWork != nextWork) return false
    } else {
        // No work key either side: title is the only identity,
        // and it must be present and equal on both sides.
        val bankedTitle = banked.title?.takeIf { it.isNotBlank() } ?: return false
        if (bankedTitle != bundleTitle?.takeIf { it.isNotBlank() }) return false
    }
    // Episode identity must agree exactly; a movie (0/0) seek
    // never lands on an episode and vice versa.
    return banked.season == bundleSeason && banked.episode == bundleEpisode
}

/**
 * At READY the banked seek applies only while its load
 * generation is still the latest intent, or after bundle
 * install re-bound it to the installed bundle's generation.
 * A newer title/episode tap supersedes it.
 */
internal fun preFrameSeekGenerationCurrent(
    bankedLoadToken: Long,
    latestLoadToken: Long,
): Boolean = bankedLoadToken > 0L && bankedLoadToken == latestLoadToken

/** Latest-wins load token: only the newest start may begin. */
internal fun loadTokenIsLatest(capturedToken: Long, latestToken: Long): Boolean =
    capturedToken > 0L && capturedToken == latestToken

/**
 * Own-start seed known BEFORE any await in startStreamHandle:
 * an explicit override wins (0 = start over), else this
 * scope's already-known resume, else 0. Never the previous
 * title's clock.
 */
internal fun streamHandleOwnStartSeedMs(
    startOverrideMs: Long?,
    knownResumeMs: Long?,
): Long = (startOverrideMs ?: knownResumeMs ?: 0L).coerceAtLeast(0L)

/**
 * Retry/dismiss bank: the position a retry must resume from,
 * judged BEFORE firstFrameRendered clears (after the clear the
 * display clock freezes at own-start and the live place is
 * lost). A banked seek intent wins, then the switch position.
 */
internal fun retryBankPositionMs(
    seekIntentMs: Long?,
    switchPositionMs: Long,
): Long = (seekIntentMs ?: switchPositionMs).coerceAtLeast(0L)

/** Fullscreen intent bound to one resolve identity. */
internal data class FullscreenIntent(
    val postKey: Int,
    val season: Int?,
    val episode: Int?,
    /** Resolve generation: each new Play/fullscreen tap bumps it. */
    val generation: Long,
)

/**
 * The intent expands only when the resolve that lands is the
 * one it was tapped for: same post, same selected episode,
 * same generation. A failure, a different episode landing, or
 * a newer tap all leave it dead (caller clears it).
 */
internal fun fullscreenIntentMatchesResolve(
    intent: FullscreenIntent?,
    postKey: Int,
    season: Int?,
    episode: Int?,
    generation: Long,
): Boolean = intent != null &&
    intent.postKey == postKey &&
    intent.season == season &&
    intent.episode == episode &&
    intent.generation == generation

/**
 * Resolve-failure clear: a play resolve that ends without a
 * player start (starting/pending both fall, nothing started)
 * kills the intent so the NEXT play never expands by surprise.
 */
internal fun fullscreenIntentClearsOnResolveEnd(
    intent: FullscreenIntent?,
    wasResolving: Boolean,
    isResolving: Boolean,
    playerStarted: Boolean,
): Boolean = intent != null && wasResolving && !isResolving && !playerStarted
