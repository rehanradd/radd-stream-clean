package com.raddstream.app.player

import com.raddstream.app.data.AdViewerFacts
import com.raddstream.app.data.ServerSettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Panel + viewer facts for the download triggers, read at ask time.
 *
 * [placementAllowed] is the full panel answer (master switch, that
 * placement, configured inventory, premium/trial/rewarded hiding,
 * unknown viewer hides) — the same
 * [com.raddstream.app.data.AppDesignTokens.adPlacementVisible] rule
 * the ad cards render by, so a trigger can never arm a placement the
 * panel left off. [adFree] is stricter on purpose: a VIP or rewarded
 * ad-free viewer is skipped even if the panel shows cards to premium.
 * Both fail closed: a store that cannot answer is not permission.
 */
interface DownloadAdPolicy {
    suspend fun placementAllowed(placement: String): Boolean
    suspend fun adFree(): Boolean
}

/** Production policy: one bounded read of the mirrored panel/viewer facts. */
@Singleton
class DataStoreDownloadAdPolicy @Inject constructor(
    private val settings: ServerSettingsRepository,
) : DownloadAdPolicy {

    private data class Facts(val allowed: Map<String, Boolean>, val adFree: Boolean)

    private suspend fun facts(): Facts? = try {
        withTimeoutOrNull(READ_TIMEOUT_MS) {
            combine(
                settings.designTokens,
                settings.storedEntitlement,
                settings.trialSecondsRemaining,
                settings.trialRecordedAtMs,
                settings.rewardedVipExpiresAt,
            ) { design, entitlement, trialSeconds, trialRecordedAt, rewardedExpiresAt ->
                val viewer = AdViewerFacts(
                    serverVip = entitlement?.vip == true,
                    vipUntilSeconds = entitlement?.vipUntil ?: 0.0,
                    trialStoredSeconds = trialSeconds,
                    trialRecordedAtMs = trialRecordedAt,
                    rewardedExpiresAtMs = rewardedExpiresAt,
                ).stateAt(com.raddstream.app.data.TrustedClock.nowMs())
                Facts(
                    allowed = DOWNLOAD_PLACEMENTS.associateWith {
                        design.adPlacementVisible(it, viewer)
                    },
                    // VIP (trial included: it is VIP server-side) and
                    // the rewarded ad-free pass never see a download ad.
                    adFree = viewer.isPremium || viewer.isTrial || viewer.adFreeRewarded,
                )
            }.first()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    override suspend fun placementAllowed(placement: String): Boolean =
        facts()?.allowed?.get(placement) == true

    override suspend fun adFree(): Boolean = facts()?.adFree ?: true

    private companion object {
        const val READ_TIMEOUT_MS = 1_500L
        val DOWNLOAD_PLACEMENTS = listOf(
            AdSurface.DOWNLOAD_CLICK.placement,
            AdSurface.DOWNLOAD_STARTED.placement,
            AdSurface.REWARDED_DOWNLOAD.placement,
            AdSurface.NEXT_EPISODE.placement,
            AdSurface.PLAYER_PAUSE.placement,
        )
    }
}

/**
 * Download ad triggers (owner 22:52 PKT): download-click,
 * download-started and rewarded-download, panel OFF by default.
 *
 * Every ask is fire-and-forget from the download path: the caller
 * launches it beside the download, never awaits it before bytes move,
 * so no trigger can delay a first frame or a download start. The
 * governor owns caps/frequency (shared 25-minute download window plus
 * daily/hourly/session ceilings) and records an impression only when
 * the provider can actually fill — with [NoAdProvider] bound, every
 * ask ends [AdDecision.None] and nothing is claimed or shown.
 */
@Singleton
class DownloadAdTriggers @Inject constructor(
    private val governor: AdCadenceGovernor,
    private val provider: AdProvider,
    private val rewarded: RewardedAdProvider,
    private val policy: DownloadAdPolicy,
) {

    /**
     * Natural break: viewer moved to the next episode. Fire-and-
     * forget beside the transition — never delays the next
     * episode, no mid-roll, no pre-roll. No interstitial SDK is
     * bound today, so this answers None and nothing shows.
     */
    suspend fun onNextEpisode(): AdDecision = offer(AdSurface.NEXT_EPISODE)

    /**
     * Natural break: viewer manually paused. Same contract as
     * [onNextEpisode]; resume is never gated on this ask.
     */
    suspend fun onPlayerPause(): AdDecision = offer(AdSurface.PLAYER_PAUSE)

    /** The viewer tapped Download (Detail primary / episode / season). */
    suspend fun onDownloadClick(): AdDecision = offer(AdSurface.DOWNLOAD_CLICK)

    /** A download actually enqueued/started — never on a refusal or an already-downloaded row. */
    suspend fun onDownloadStarted(): AdDecision = offer(AdSurface.DOWNLOAD_STARTED)

    /**
     * Optional rewarded-download gate, fail-open by construction.
     *
     * Always returns true (proceed): panel off, placement off, VIP,
     * capped, provider absent/unavailable or a show that fails all
     * leave the download untouched, and the download path never
     * awaits this call. Only when the panel arms rewarded_download,
     * a rewarded provider is available with a configured unit, and
     * the governor serves does a rewarded ad get shown — beside the
     * already-starting download, never in front of it.
     */
    suspend fun rewardedDownloadGate(): Boolean {
        try {
            // Panel/VIP first: OFF means the provider is never asked.
            if (!policy.placementAllowed(AdSurface.REWARDED_DOWNLOAD.placement)) {
                return true
            }
            val adFree = policy.adFree()
            if (adFree) return true
            val unitId = provider.config.unitId(AdFormat.REWARDED)
            if (!rewarded.isAvailable || unitId.isBlank() ||
                !provider.canFill(AdSurface.REWARDED_DOWNLOAD.placement, AdFormat.REWARDED)
            ) {
                return true
            }
            if (offer(AdSurface.REWARDED_DOWNLOAD, knownAdFree = adFree) is AdDecision.Serve) {
                rewarded.showRewarded(
                    zoneId = unitId,
                    onRewarded = {},
                    onUnavailable = {},
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Fail open: a broken ad path never blocks a download.
        }
        return true
    }

    private suspend fun offer(
        surface: AdSurface,
        knownAdFree: Boolean? = null,
    ): AdDecision = try {
        if (knownAdFree == null && !policy.placementAllowed(surface.placement)) {
            AdDecision.None
        } else {
            // Governor re-checks master switch, caps/frequency, VIP
            // ad-free and provider fill before recording anything.
            governor.offer(surface, adFree = knownAdFree ?: policy.adFree())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        AdDecision.None
    }
}
