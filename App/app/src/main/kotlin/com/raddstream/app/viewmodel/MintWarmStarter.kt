package com.raddstream.app.viewmodel

import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.probe.ProbeEnvironment
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.player.PipModeState
import com.raddstream.app.player.recipe.GiantsPreloadPolicy
import com.raddstream.app.player.recipe.MintWarmSource
import com.raddstream.app.player.recipe.MintWarmStore
import com.raddstream.app.player.recipe.PrewarmGateInput
import com.raddstream.app.player.recipe.PrewarmLevel
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.predictivePrewarmGate
import com.raddstream.app.player.recipe.prewarmMintBudget
import com.raddstream.app.player.recipe.prewarmProbeSeedBytes
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.sync.SyncAccountRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Predictive prewarm starter (24 Dec 2026): the ONE detail+mint
 * warm path every surface shares — Home visible/next rows, Search
 * top results, poster press/focus/hover/long-press, Detail
 * More-Like. Extracted from Home's mintWarmTopTitle so no surface
 * re-implements print/band/cap choice: same print Detail's Play
 * picks (best playable, VIP-aware, stepped to a free print), same
 * starting band, best+2 race in [MintWarmStore] for Detail/Play
 * to join. Inside the title the runner races best+2 in parallel
 * and probes only the first 8 KiB Range — no video bytes beyond
 * the probe seed, on Wi-Fi or allowed mobile alike.
 *
 * Gate (panel/Data Saver/metered/Battery Saver/busy/kids) is
 * [predictivePrewarmGate]; it is re-checked after the bundle call
 * because the network or playback may have changed on the wire.
 * Silent on any failure — the tap then races exactly as before.
 * No host words ever reach UI from here.
 */
@Singleton
class MintWarmStarter @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val settingsRepository: ServerSettingsRepository,
    private val syncAccountRepository: SyncAccountRepository,
    private val connectivityProbe: ConnectivityProbe,
    private val probeEnvironment: ProbeEnvironment,
) {

    /** Current gate snapshot; [intent] = press/focus on this title. */
    suspend fun gate(intent: Boolean = false): PrewarmLevel {
        val mobileAllowed = runCatching {
            settingsRepository.mobileDataAllowed.first()
        }.getOrDefault(false)
        val dataSaver = runCatching {
            settingsRepository.dataSaver.first()
        }.getOrDefault(false)
        val panelEnabled = runCatching {
            settingsRepository.panelControl.first().prewarmNextEnabled
        }.getOrDefault(true)
        val kids = runCatching {
            settingsRepository.kidsModeActive.first()
        }.getOrDefault(false)
        val network = connectivityProbe.current()
        return predictivePrewarmGate(
            PrewarmGateInput(
                panelEnabled = panelEnabled,
                dataSaver = dataSaver,
                onWifi = network == NetworkClass.WIFI,
                metered = connectivityProbe.isMetered(),
                mobileAllowed = mobileAllowed,
                batterySaver = runCatching {
                    probeEnvironment.isBatterySaverOn()
                }.getOrDefault(false),
                playbackBusy = PipModeState.inPip.value ||
                    com.raddstream.app.data.probe.ProbePlaybackGate
                        .isPlaybackActive,
                downloadBusy = runCatching {
                    probeEnvironment.isDownloadActive()
                }.getOrDefault(false),
                kidsMode = kids,
                intent = intent,
                offline = network == NetworkClass.NONE,
            ),
        )
    }

    fun onWifi(): Boolean = connectivityProbe.current() == NetworkClass.WIFI

    /** Mint titles allowed in one pass right now (0 when gated).
     *  Mobile/Data Saver shrink the count, never zero it. */
    suspend fun mintBudget(intent: Boolean = false): Int =
        prewarmMintBudget(
            onWifi(), gate(intent),
            dataSaver = runCatching {
                settingsRepository.dataSaver.first()
            }.getOrDefault(true),
            metered = connectivityProbe.isMetered(),
        )

    /**
     * Warm [post]: detail (unless [detail] already fetched) at
     * DETAIL_ONLY, plus the best+2 mint race at DETAIL_AND_MINT.
     * Returns the registered race, or null when gated/failed.
     */
    suspend fun warmPost(
        post: Post,
        detail: PostDetail? = null,
        source: MintWarmSource,
        intent: Boolean = false,
    ): MintWarmStore.Entry? {
        return try {
            val level = gate(intent)
            if (level == PrewarmLevel.NONE) return null
            val region = runCatching { settingsRepository.userRegion.first() }
                .getOrDefault(UserRegion.DEFAULT)
            // Connection seed: once per process, DNS/TCP/pool warm
            // on the shared client before the detail call, so the
            // first prefetch never pays a cold connection.
            catalogRepository.warmConnectionIfNeeded()
            val resolvedDetail = detail ?: catalogRepository.prefetchDetailFor(
                post,
                audio = detailWarmAudio(region),
                warm = true,
            ) ?: return null
            if (level != PrewarmLevel.DETAIL_AND_MINT) return null
            mintFromDetail(post, resolvedDetail, region, source, intent)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun mintFromDetail(
        post: Post,
        detail: PostDetail,
        region: String,
        source: MintWarmSource,
        intent: Boolean,
    ): MintWarmStore.Entry? {
        val layout = ReleaseLayoutBuilder.build(
            detail.contentType,
            detail.releases,
            detail.backdropList.ifEmpty {
                listOfNotNull(detail.posterUrl?.takeIf(String::isNotBlank))
            },
            detail.seasonArtwork,
            region = region,
            episodeGuide = detail.episodeGuide,
        )
        val gateEnabled = runCatching {
            settingsRepository.qualityGateEnabled.first()
        }.getOrDefault(true)
        val freeCap = runCatching { settingsRepository.freeQualityCap.first() }
            .getOrDefault("480p")
        val premium = VipQualityGate.premiumAccess(
            gateEnabled,
            qualityVipAccess(
                syncAccountRepository.entitlement.value?.vip == true,
                syncAccountRepository.hasLiveVipPass(),
            ),
        )
        val best = bestPlayablePrintOf(layout, premium, freeCap) ?: return null
        val print = playStartPrint(layout, best, premium, freeCap) ?: return null
        // Already fresh on the shelf: joining costs nothing, and a
        // second race for the same print would only re-spend hosts.
        MintWarmStore.peek(print.releaseId)?.let { return it }
        val defaultSet = runCatching {
            settingsRepository.defaultQualitySet.first()
        }.getOrDefault(false)
        val band = if (defaultSet) {
            runCatching { settingsRepository.defaultQuality.first() }.getOrNull()
                ?.takeIf {
                    it.isNotBlank() &&
                        it != com.raddstream.app.player.LadderForScope.AUTO
                }
        } else {
            null
        } ?: com.raddstream.app.player.AutoDefaultQuality.PHONE_DEFAULT_BAND
        val result = withTimeoutOrNull(8_000L) {
            catalogRepository.playV2(
                print.releaseId,
                legacyReleaseId = (post.workId ?: 0L) <= 0L,
                quality = band,
            )
        } ?: return null
        val plan = result.recipePlan() ?: return null
        // Re-check after the bundle call: playback/download may
        // have started, or Data Saver/network may have flipped.
        if (gate(intent) != PrewarmLevel.DETAIL_AND_MINT) return null
        return MintWarmStore.startOrJoin(
            releaseId = print.releaseId,
            plan = plan,
            source = source,
            runner = RecipeRunner(
                probeSeedBytesCap = prewarmProbeSeedBytes(
                    onWifi = onWifi(),
                    metered = connectivityProbe.isMetered(),
                    dataSaver = runCatching {
                        settingsRepository.dataSaver.first()
                    }.getOrDefault(true),
                ),
            ),
            // A standing Settings default stays exact; otherwise
            // the all-band Auto race, capped like Detail (720p
            // ceiling, free cap honoured) so a warm never crowns
            // a band Play would refuse.
            autoRace = !defaultSet,
            // Data Saver mobile caps Auto at 480 category (600)
            // like Detail; otherwise the Giants start-band cap
            // (720 premium / 720 free cap, else 600).
            autoMaxHeight = if (connectivityProbe.isMetered() &&
                runCatching { settingsRepository.dataSaver.first() }
                    .getOrDefault(true)) 600
                else GiantsPreloadPolicy.startBandCapHeight(premium, freeCap),
        )
    }
}
