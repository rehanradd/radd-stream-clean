package com.raddstream.app.viewmodel

import com.raddstream.app.data.CrashRecorder

import android.content.Context

import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.cache.NetworkClass
import com.raddstream.app.data.probe.ProbeEnvironment
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.player.PipModeState
import com.raddstream.app.player.PlaybackCache
import com.raddstream.app.player.recipe.GiantsPreloadPolicy
import com.raddstream.app.player.recipe.MintWarmSource
import com.raddstream.app.player.recipe.MintWarmStore
import com.raddstream.app.player.recipe.mintWarmScopeKey
import com.raddstream.app.player.recipe.PrewarmBatchShelf
import com.raddstream.app.player.recipe.prewarmBatchAsks
import com.raddstream.app.player.recipe.prewarmBatchCaps
import com.raddstream.app.player.recipe.prewarmBatchRequestKey
import com.raddstream.app.player.recipe.prewarmBatchTtlMs
import com.raddstream.app.player.recipe.PrewarmGateInput
import com.raddstream.app.player.recipe.PrewarmLevel
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.WeightedPermitGate
import com.raddstream.app.player.recipe.predictivePrewarmGate
import com.raddstream.app.player.recipe.prewarmMintBudget
import com.raddstream.app.player.recipe.prewarmProbeSeedBytes
import com.raddstream.app.player.recipe.prewarmQueueAdmitCount
import com.raddstream.app.player.recipe.prewarmDetailBudget
import com.raddstream.app.player.recipe.prewarmQueuePlan
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.sync.SyncAccountRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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
    @ApplicationContext private val appContext: Context,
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
            val panel = settingsRepository.panelControl.first()
            panel.prewarmNextEnabled &&
                panel.premiumAllowed("prewarm_next", isPremium = false)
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

    // Predictive queue (24 Dec follow-up): one bounded queue
    // per surface. A new submission (scroll / query / similar
    // rail) supersedes the old: queued titles that left the
    // visible+neighbour set never start, in-flight races for
    // them are cancelled, races still visible keep running.
    // Playback/download cancel every queue (except the print
    // Play is joining) — speculation never steals bandwidth.
    private val queueScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("mint-warm"))
    private val queueJobs = ConcurrentHashMap<MintWarmSource, Job>()
    private val queueEntries = ConcurrentHashMap<
        MintWarmSource, MutableMap<String, MintWarmStore.Entry>>()
    private val warmedAtMs = ConcurrentHashMap<String, Long>()
    // One global title-race budget across Home/Search/Similar/
    // Press (APK4922: per-surface semaphores allowed 9 concurrent
    // title races). 6 permits: Wi-Fi title takes 2 (3 concurrent),
    // mobile title takes 3 (2 concurrent) — Wi-Fi wider, mobile
    // narrower, total never unbounded.
    private val globalPermits = WeightedPermitGate(6)
    private val inFlightKeys: MutableSet<String> =
        ConcurrentHashMap.newKeySet()

    private suspend fun <T> withGlobalPermits(
        weight: Int,
        block: suspend () -> T,
    ): T {
        // All-or-none grant: waiter holds zero permits until its
        // full weight fits (one-by-one acquire deadlocked press
        // warms permanently, 26 Dec 2026 audit).
        globalPermits.acquire(weight)
        try {
            return block()
        } finally {
            withContext(NonCancellable) { globalPermits.release(weight) }
        }
    }

    private fun queueKeyOf(post: Post): String =
        post.workId?.takeIf { it > 0 }?.let { "w$it" }
            ?: "p${post.id}"

    /**
     * Queue [posts] in caller order (visible first, neighbours
     * next): batch-shelf recipes once, then detail for
     * [totalTitles] and mint races for the first [mintTitles],
     * bounded by the queue plan's concurrency + probe budget
     * for this network (Wi-Fi 12/3, mobile 6/2 small seed,
     * Data Saver 2/2). Titles warmed inside 60 s are skipped,
     * so scrolling back and forth spends nothing twice.
     */
    fun queueWarmPosts(
        posts: List<Post>,
        source: MintWarmSource,
        totalTitles: Int,
        mintTitles: Int,
        initialDelayMs: Long = 0L,
        batchPosts: List<Post> = posts,
        onDone: ((warmed: Int, mintWarmed: Int) -> Unit)? = null,
    ): Job {
        val deduped = posts.distinctBy { queueKeyOf(it) }
            .take(totalTitles.coerceAtLeast(0))
        val keepKeys = deduped.map { queueKeyOf(it) }.toSet()
        queueJobs.remove(source)?.cancel()
        queueEntries[source]?.let { tracked ->
            val iter = tracked.entries.iterator()
            while (iter.hasNext()) {
                val (key, entry) = iter.next()
                if (key !in keepKeys) {
                    if (!entry.adopted &&
                        !entry.deferred.isCompleted) {
                        entry.deferred.cancel()
                    }
                    iter.remove()
                }
            }
        }
        val job = queueScope.launch {
            if (initialDelayMs > 0) delay(initialDelayMs)
            val level = gate()
            if (level == PrewarmLevel.NONE || deduped.isEmpty()) {
                onDone?.invoke(0, 0)
                return@launch
            }
            val dataSaver = runCatching {
                settingsRepository.dataSaver.first()
            }.getOrDefault(true)
            val panelCount = runCatching {
                settingsRepository.panelControl.first().prewarmCount
            }.getOrNull()
            val plan = prewarmQueuePlan(
                onWifi(), connectivityProbe.isMetered(), dataSaver,
                level, panelCount,
            )
            val admitMint = prewarmQueueAdmitCount(plan, mintTitles)
            // Detail JSON cap by network too: a scroll queue
            // asking 12 on Data Saver mobile details 6, mints 2.
            val detailCap = maxOf(
                admitMint,
                prewarmDetailBudget(
                    onWifi(), level,
                    dataSaver = dataSaver,
                    metered = connectivityProbe.isMetered(),
                ),
            )
            val queuePosts = deduped.take(detailCap)
            // One batch recipe call for visible+surrounding,
            // then races start from the shelf.
            if (admitMint > 0) prefetchBatch(batchPosts)
            val warmed = AtomicInteger(0)
            val mintWarmed = AtomicInteger(0)
            val permitWeight = if (plan.concurrency >= 3) 2 else 3
            coroutineScope {
                queuePosts.mapIndexed { index, post ->
                    async {
                        withGlobalPermits(permitWeight) {
                            if (!isActive) return@withGlobalPermits
                            val key = queueKeyOf(post)
                            // Atomic cross-surface reservation: two
                            // surfaces never warm one title twice.
                            if (!inFlightKeys.add(key)) {
                                return@withGlobalPermits
                            }
                            try {
                            val nowMs = System.currentTimeMillis()
                            val last = warmedAtMs[key]
                            if (last != null && nowMs >= last &&
                                nowMs - last < QUEUE_WARM_TTL_MS
                            ) return@withGlobalPermits
                            val mintAllowed = index < admitMint
                            val entry = warmPost(
                                post, null, source,
                                intent = false,
                                mintAllowed = mintAllowed,
                                queued = true,
                            )
                            warmed.incrementAndGet()
                            if (entry != null) {
                                mintWarmed.incrementAndGet()
                                warmedAtMs[key] =
                                    System.currentTimeMillis()
                                queueEntries.getOrPut(source) {
                                    ConcurrentHashMap()
                                }[key] = entry
                                try {
                                    entry.deferred.await()
                                } catch (cancelled: CancellationException) {
                                    // Entry cancelled (offscreen /
                                    // playback) is not this queue
                                    // cancelling: only rethrow when
                                    // our own job is cancelled, or
                                    // one offscreen race would kill
                                    // every sibling in the scope.
                                    if (!isActive) throw cancelled
                                } catch (_: Exception) {
                                    // Failed warm is silence.
                                }
                            } else {
                                // Failed/detail-only warm cools down
                                // too: re-queues never re-spend at
                                // once on the same title.
                                warmedAtMs[key] =
                                    System.currentTimeMillis()
                            }
                            } finally {
                                inFlightKeys.remove(key)
                            }
                        }
                    }
                }.awaitAll()
            }
            android.util.Log.i(
                "PrewarmQueue",
                "source=" + source + " titles=" + queuePosts.size +
                    " warmed=" + warmed.get() +
                    " mintWarmed=" + mintWarmed.get() +
                    " concurrency=" + plan.concurrency +
                    " probeBudgetBytes=" + plan.probeBudgetBytes +
                    " seedBudgetBytes=" + plan.seedBudgetBytes,
            )
            onDone?.invoke(warmed.get(), mintWarmed.get())
        }
        queueJobs[source] = job
        return job
    }

    /** Cancel one surface queue and its in-flight races. */
    fun cancelQueue(source: MintWarmSource) {
        queueJobs.remove(source)?.cancel()
        queueEntries.remove(source)?.values?.forEach { entry ->
            if (!entry.adopted && !entry.deferred.isCompleted) {
                entry.deferred.cancel()
            }
        }
    }

    /** Playback/download start: every queue stops; only the
     *  print Play is joining keeps its race. */
    fun cancelAllQueues(exceptReleaseId: Int? = null) {
        queueJobs.values.forEach { it.cancel() }
        queueJobs.clear()
        for ((source, tracked) in queueEntries) {
            val iter = tracked.entries.iterator()
            while (iter.hasNext()) {
                val (_, entry) = iter.next()
                if (entry.releaseId != exceptReleaseId) {
                    if (!entry.deferred.isCompleted) {
                        entry.deferred.cancel()
                    }
                    iter.remove()
                }
            }
            if (tracked.isEmpty()) queueEntries.remove(source)
        }
    }

    /**
     * Batch recipe prefetch (24 Dec 2026): ONE
     * POST /api/v2/prewarm/batch for the ranked visible +
     * surrounding [posts] (Home rails, Search results, Detail
     * More-Like), priority/probability by rank, shelved in
     * [PrewarmBatchShelf] under the server TTL. The mint pass
     * that follows races from the shelf — no per-title /play
     * round trip — and titles past the mint budget stay
     * recipe-ready for a press/Detail warm inside the TTL.
     * Same ranked set re-asked inside the TTL revalidates by
     * ETag (304, zero bytes). A 404 parks the batch path and
     * the old per-title warm carries on. Gate first: busy
     * playback/download, panel-off, Battery Saver, kids and
     * offline spend nothing — speculation never steals.
     * Returns how many titles are shelf-fresh after the call.
     */
    suspend fun prefetchBatch(posts: List<Post>): Int {
        // Host-isolation generation at batch start: a batch
        // landing after a flip stores nothing, ETag included.
        val generationAtStart = CacheGeneration.current
        return try {
            if (posts.isEmpty()) return 0
            if (gate() != PrewarmLevel.DETAIL_AND_MINT) return 0
            val nowMs = System.currentTimeMillis()
            if (PrewarmBatchShelf.unavailable(nowMs)) return 0
            val titleIds = posts.mapNotNull { post ->
                post.workId?.takeIf { it > 0 }
                    ?: post.id.toLong().takeIf { it > 0 }
            }
            val dataSaver = runCatching {
                settingsRepository.dataSaver.first()
            }.getOrDefault(true)
            val caps = prewarmBatchCaps(
                onWifi(), connectivityProbe.isMetered(), dataSaver,
            )
            val asks = prewarmBatchAsks(titleIds, caps)
            if (asks.isEmpty()) return 0
            val band = startBand()
            val key = prewarmBatchRequestKey(asks, caps, band)
            val etag = PrewarmBatchShelf.etagFor(key, nowMs)
            catalogRepository.warmConnectionIfNeeded()
            val outcome = withTimeoutOrNull(6_000L) {
                catalogRepository.prewarmBatch(
                    com.raddstream.app.network.models.PrewarmBatchRequest(
                        networkType = caps.networkType,
                        quality = band,
                        maxItems = caps.maxItems,
                        maxBytes = caps.maxBytes,
                        items = asks.map { ask ->
                            com.raddstream.app.network.models
                                .PrewarmBatchRequestItem(
                                    titleId = ask.titleId,
                                    priority = ask.priority,
                                    probability = ask.probability,
                                )
                        },
                    ),
                    etag,
                )
            } ?: return 0
            when {
                outcome.endpointMissing -> {
                    if (generationAtStart == CacheGeneration.current) {
                        PrewarmBatchShelf.markUnavailable(nowMs)
                    }
                    0
                }
                outcome.notModified ->
                    if (generationAtStart != CacheGeneration.current) 0
                    else {
                        // 304 extends by the TTL the server
                        // granted this set, never a hardcoded
                        // default past that lifetime.
                        PrewarmBatchShelf.refreshEtag(key, nowMs)
                        PrewarmBatchShelf.refresh(
                            asks.map { it.titleId }, nowMs,
                        )
                    }
                else -> {
                    if (generationAtStart != CacheGeneration.current) return 0
                    val body = outcome.response ?: return 0
                    val ttlMs = prewarmBatchTtlMs(body.ttlSeconds)
                    var stored = 0
                    for (item in body.items) {
                        val titleId = item.titleId ?: continue
                        val unitId = item.unitId ?: continue
                        // Sole-conditional = every copy unproven:
                        // labelled by the server, never shelved or
                        // minted as proven here.
                        if (item.soleConditional == true) continue
                        if (item.recipes.isEmpty()) continue
                        PrewarmBatchShelf.put(
                            titleId,
                            PrewarmBatchShelf.Entry(
                                unitId = unitId,
                                recipes = item.recipes.take(3),
                                recommendedRecipeId =
                                    item.recommendedRecipeId,
                                hasMoreRecipes = item.hasMoreRecipes,
                                totalRecipes = item.totalRecipes,
                                serverTimeSeconds = body.serverTime,
                                expiresAtMs = nowMs + ttlMs,
                                generation = generationAtStart,
                                grantedTtlMs = ttlMs,
                                storedAtMs = nowMs,
                            ),
                            nowMs,
                        )
                        stored++
                    }
                    PrewarmBatchShelf.putEtag(
                        key, outcome.etag, nowMs, ttlMs, generationAtStart)
                    android.util.Log.i(
                        "PrewarmBatch",
                        "asked=" + asks.size + " stored=" + stored +
                            " net=" + caps.networkType +
                            " bytes=" + (body.bytes ?: -1L),
                    )
                    stored
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            0
        }
    }

    /** The band a warm race starts at: the viewer's set
     *  default when exact, else the phone Auto start band. */
    private suspend fun startBand(): String {
        val defaultSet = runCatching {
            settingsRepository.defaultQualitySet.first()
        }.getOrDefault(false)
        return if (defaultSet) {
            runCatching { settingsRepository.defaultQuality.first() }.getOrNull()
                ?.takeIf {
                    it.isNotBlank() &&
                        it != com.raddstream.app.player.LadderForScope.AUTO
                }
        } else {
            null
        } ?: com.raddstream.app.player.AutoDefaultQuality.PHONE_DEFAULT_BAND
    }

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
        mintAllowed: Boolean = true,
        queued: Boolean = false,
    ): MintWarmStore.Entry? {
        // Press/focus/hover (queued=false) must take the SAME
        // global title budget as the queues: before this, a focus
        // sweep launched unbounded best+2 races beside the capped
        // Home/Search queues (mint storm). Queue callers already
        // hold permits + the in-flight key, so they pass queued.
        if (queued) return warmPostInner(post, detail, source, intent, mintAllowed)
        val key = queueKeyOf(post)
        if (!inFlightKeys.add(key)) return null
        try {
            val weight = if (onWifi()) 2 else 3
            return withGlobalPermits(weight) {
                val entry = warmPostInner(post, detail, source, intent, mintAllowed)
                if (entry != null) {
                    queueEntries.getOrPut(source) { ConcurrentHashMap() }[key] = entry
                    warmedAtMs[key] = System.currentTimeMillis()
                    try {
                        entry.deferred.await()
                    } catch (cancelled: CancellationException) {
                        if (!currentCoroutineContext().isActive) throw cancelled
                    } catch (_: Exception) {
                        // Failed warm is silence; permit frees below.
                    }
                }
                entry
            }
        } finally {
            inFlightKeys.remove(key)
        }
    }

    private suspend fun warmPostInner(
        post: Post,
        detail: PostDetail?,
        source: MintWarmSource,
        intent: Boolean,
        mintAllowed: Boolean,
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
            if (!mintAllowed ||
                level != PrewarmLevel.DETAIL_AND_MINT
            ) return null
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
            .getOrDefault("720p")
        val ent = syncAccountRepository.entitlement.value
        val premium = VipQualityGate.premiumAccess(
            gateEnabled,
            qualityVipAccess(
                VipQualityGate.viewerEntitled(
                    vip = ent?.vip == true,
                    vipUntilSec = ent?.vipUntil ?: 0.0,
                    trialStoredSeconds = runCatching {
                        settingsRepository.trialSecondsRemaining.first()
                    }.getOrDefault(0.0),
                    trialRecordedAtMs = runCatching {
                        settingsRepository.trialRecordedAtMs.first()
                    }.getOrDefault(0L),
                    nowMs = System.currentTimeMillis(),
                ),
                syncAccountRepository.hasLiveVipPass(),
            ),
        )
        val best = bestPlayablePrintOf(layout, premium, freeCap) ?: return null
        val print = playStartPrint(layout, best, premium, freeCap) ?: return null
        // Already fresh on the shelf: joining costs nothing, and a
        // second race for the same print would only re-spend hosts.
        val scopeKey = mintWarmScopeKey(
            post.workId, post.id, print.season, print.episodeFrom)
        MintWarmStore.peek(
            print.releaseId,
            adopt = source == MintWarmSource.DETAIL ||
                source == MintWarmSource.PRESS,
            scopeKey = scopeKey,
        )?.let { return it }
        val defaultSet = runCatching {
            settingsRepository.defaultQualitySet.first()
        }.getOrDefault(false)
        val defaultBand = if (defaultSet) runCatching {
            settingsRepository.defaultQuality.first()
        }.getOrNull() else null
        val band = startBand()
        // Batch shelf first (24 Dec): Home/Search/Detail already
        // asked best+2 for this title in one batch call, so the
        // race starts with zero recipe fetch — but ONLY when the
        // shelved unit IS Detail's chosen print (same copy truth;
        // a series shelf holds S1E1, a resume print is another
        // unit and must fall through). Shelf miss/expired/other
        // unit = the old per-title /play warm, unchanged.
        val titleId = post.workId?.takeIf { it > 0 }
            ?: post.id.toLong().takeIf { it > 0 }
        val shelfPlan = titleId?.let {
            PrewarmBatchShelf.get(it, System.currentTimeMillis())
        }?.takeIf { it.unitId == print.releaseId.toLong() }
            ?.toPlan(band)
        val rawPlan = shelfPlan ?: run {
            val result = withTimeoutOrNull(8_000L) {
                catalogRepository.playV2(
                    print.releaseId,
                    legacyReleaseId = (post.workId ?: 0L) <= 0L || print.guideUnitId != null,
                    quality = band,
                )
            } ?: return null
            result.recipePlan() ?: return null
        }
        // Stamp the print's proven audio languages when the
        // plan names none, so warm identity and the winner
        // language check have truth to judge against.
        val plan = if (rawPlan.audioLanguages.isEmpty() &&
            print.languages.isNotEmpty()
        ) {
            rawPlan.copy(audioLanguages = print.languages)
        } else {
            rawPlan
        }
        // Re-check after the bundle call: playback/download may
        // have started, or Data Saver/network may have flipped.
        if (gate(intent) != PrewarmLevel.DETAIL_AND_MINT) return null
        val entry = MintWarmStore.startOrJoin(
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
            // Saved Auto is Auto: race, never exact-band narrow.
            autoRace = !(defaultSet && !defaultBand.isNullOrBlank() &&
                defaultBand != com.raddstream.app.player.LadderForScope.AUTO),
            // Data Saver mobile caps Auto at 480 category (600)
            // like Detail; otherwise the Giants start-band cap
            // (720 premium / 720 free cap, else 600).
            autoMaxHeight = if (connectivityProbe.isMetered() &&
                runCatching { settingsRepository.dataSaver.first() }
                    .getOrDefault(true)) 600
                else GiantsPreloadPolicy.startBandCapHeight(premium, freeCap),
            scopeKey = scopeKey,
        ) ?: return null
        // Probe head bytes into the player cache the moment
        // the winner crowns, so Play/Download opens with the
        // head span already on disk. Safe-flagged progressive
        // bytes only; failure is silent.
        queueScope.launch {
            runCatching {
                val attempt = entry.deferred.await()
                val minted = (attempt as?
                    RecipeRunner.MintAttempt.Minted)?.minted
                if (minted != null && minted.probeHeadCacheSafe) {
                    PlaybackCache.writeHeadBytes(
                        appContext, minted.fileUrl,
                        minted.probeHeadBytes, minted.probeTotalBytes,
                    )
                }
            }
        }
        return entry
    }

    companion object {
        /** Scroll re-submit inside this window spends nothing. */
        const val QUEUE_WARM_TTL_MS: Long = 60_000L
    }
}
