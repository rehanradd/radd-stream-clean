package com.raddstream.app.diagnostics

import com.raddstream.app.brand.Brand
import com.raddstream.app.network.models.ReleaseDetail
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipeErrorClass
import com.raddstream.app.player.recipe.RecipeFailure
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.repository.CatalogRepository
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Host Debug raw runner (owner order 31 Dec 2026): per host, random
 * real titles, mint stream + download in-app through the SAME
 * RecipeRunner play/download use, log everything classifiable.
 * No signed URLs, no header/cookie values, names only.
 * Hosts/domains come from backend recipe data only.
 */
class HostDebugRunner(
    private val catalog: CatalogRepository,
    private val config: HostDebugConfig = HostDebugConfig(),
    private val deviceLine: String = "device=unknown",
    /** Egress truth stamped on every FAIL line (wifi/cellular/
     *  vpn/ethernet + metered): a 403 from phone egress and a
     *  403 from datacenter egress are different roots. */
    private val egress: String = "unknown",
) {
    private val cfg = config.sanitized()

    suspend fun run(
        totalTitles: Int = cfg.titleCount,
        onLine: (String) -> Unit,
    ): String {
        // Per-run runner so leg observer + header variant are debug-only.
        val legLines = ArrayList<String>()
        // Own mint-storm gate per debug run: stream and
        // download proof must each really mint (cleared between
        // them below), never cache-hit the other leg or a prior
        // header-variant run, and never join a live play mint.
        val debugGate =
            com.raddstream.app.player.recipe.MintSingleFlight()
        val runner = RecipeRunner(
            probeObserver = { line -> synchronized(legLines) { legLines += line } },
            headerVariant = cfg.headerVariant,
            mintGate = debugGate,
        )
        val log = StringBuilder()
        fun emit(line: String) { log.appendLine(line); onLine(line) }
        val started = System.currentTimeMillis()
        emit("RADD HOST DEBUG REPORT")
        emit("app=${Brand.versionName} code=${Brand.versionCode} commit=${Brand.buildCommit}")
        emit("startedMs=$started targetTitles=${totalTitles.coerceIn(1, 200)}")
        emit("config " + cfg.summary())
        emit(deviceLine)
        // Partitioned budget (31 Dec 2026): reserved
        // seed/coverage/phase-2 plan-call partitions + time
        // partition, replacing the one shared MAX_PLAN_CALLS
        // that let seed/coverage spend zero phase-2 (1537 run).
        val budget = HostDebugBudget(
            seedBudget = cfg.seedPlanBudget,
            coverageBudget = cfg.coveragePlanBudget,
            phase2Budget = cfg.phase2PlanBudget,
            scanTitleCap = cfg.scanTitleCap,
            maxRuntimeMs = cfg.maxRuntimeMs,
            startedMs = started,
        )
        emit(
            "BUDGET seed=${cfg.seedPlanBudget} " +
                "coverage=${cfg.coveragePlanBudget} " +
                "phase2=${cfg.phase2PlanBudget} " +
                "scanTitleCap=${cfg.scanTitleCap} " +
                "maxRuntimeMs=${cfg.maxRuntimeMs}",
        )
        // EVERY-host coverage (owner order 31 Dec 2026): backend
        // host_debug.hosts is the universe (every enabled registry
        // host). Random titles alone can miss a host, so phase 1
        // iterates expected hosts explicitly: scan shuffled real
        // titles until each expected host is found in a plan and
        // tested once (stream+download), or the scan cap is hit.
        // Phase 2 keeps random-title depth. Report ends with
        // HOSTS_EXPECTED / SEEN / TESTED / MISSED, never silent.
        // Universe = enabled registry hosts + backend-served
        // debug/blocked hosts (same capture logic; a blocked
        // host absent from BOTH lists is invisible here and
        // must never read as covered).
        val universe = (cfg.expectedHosts + cfg.debugHosts).distinct()
        val expectedAll = universe.filter {
            cfg.hostFilter.isEmpty() || it in cfg.hostFilter
        }
        // Not-applicable hosts (alias/no-template, backend
        // host_seed_status) can never serve a seed: they leave
        // the coverage universe so hunt/coverage never burn
        // budget hunting them, and report NOT_APPLICABLE with
        // reason instead of MISSED.
        val notApplicable = cfg.notApplicableReasons()
            .filterKeys { it in expectedAll }
        val expected = expectedAll.filter { it !in notApplicable }
        if (expectedAll.isEmpty()) {
            emit("HOSTS_EXPECTED=UNKNOWN reason=backend_host_debug_hosts_empty")
        } else {
            emit("HOSTS_EXPECTED=${expectedAll.size} hosts=$expectedAll")
        }
        notApplicable.toSortedMap().forEach { (host, reason) ->
            emit("HOST_NOT_APPLICABLE host=$host reason=$reason")
        }
        if (notApplicable.isNotEmpty()) {
            emit(
                "HOSTS_NOT_APPLICABLE=${notApplicable.size} " +
                    "hosts=${notApplicable.keys.sorted()}",
            )
        }
        // Debug-door truth up front (token value never logged):
        // debug-only seeds need the door; knob off = honest
        // seed_token_unavailable skips, not no_recipe_for_host.
        cfg.seedStatus.sortedBy { it.host }.forEach { row ->
            emit(
                "HOST_SEED_STATUS host=${row.host} " +
                    "status=${row.status} reason=${row.reason} " +
                    "seeds=${row.seedCount} debugOnly=${row.debugOnly}",
            )
        }
        emit(
            "SEED_DOOR enabled=${cfg.seedDoorEnabled} " +
                "tokenPresent=${cfg.seedToken != null} " +
                "path=${cfg.seedRecipePath} " +
                "debugOnlyHosts=${cfg.debugOnlyHosts().sorted()}",
        )
        // Random real titles: shuffle browse pages, dedupe. Pool is
        // larger than targetTitles so coverage can hunt rare hosts.
        // Browse rows are WORKS: Post.id is the negative-work-id
        // sentinel (-workId, WireBrowseItem.toPost) and Post.workId
        // is the positive work id. playV2() takes a RELEASE (print)
        // id, never a work/post id — passing the negative sentinel
        // made every plan NONE (Limrun 0510e8c: scanned 300,
        // tested 0/23). Keep the whole Post so planFor can walk
        // work -> detail releases -> playV2(releaseId), exactly
        // like Detail/MintWarmStarter.
        // Plan-fetch errors were swallowed (getOrNull): a
        // play/prepare/detail HTTP failure read as generic
        // no_recipe_for_host with no code. Capture class+http
        // per fetch kind, capped lines, count in summary.
        val planFetchErrors = LinkedHashMap<String, Int>()
        var planFetchErrorLines = 0
        fun notePlanFetchError(kind: String, e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val http = (e as? retrofit2.HttpException)?.code() ?: 0
            val key = "$kind:${e.javaClass.simpleName}:http=$http"
            planFetchErrors[key] = (planFetchErrors[key] ?: 0) + 1
            if (planFetchErrorLines < MAX_PLAN_FETCH_ERROR_LINES) {
                planFetchErrorLines++
                emit("PLAN_FETCH_FAIL kind=$kind " +
                    "error=${e.javaClass.simpleName} http=$http " +
                    "egress=$egress")
            }
        }
        val posts = LinkedHashMap<Long, com.raddstream.app.network.models.Post>()
        var cursor: String? = null
        var pages = 0
        var browseExhausted = false
        // Coverage2 (Limrun 90c46dd): 400-title pool + 300 scan cap
        // found only streamhg. Pool is refillable: phase 1 keeps
        // paging browse (cursor) until every expected host is tested
        // or browse/scan bounds are truly exhausted.
        suspend fun refillPool(target: Int) {
            while (posts.size < target && pages < MAX_BROWSE_PAGES && !browseExhausted) {
                val page = try {
                    catalog.browseWorksV2(limit = 50, cursor = cursor)
                } catch (e: Exception) {
                    // Browse failure must not kill the run (and
                    // its summary/coverage) with it.
                    notePlanFetchError("browse", e)
                    browseExhausted = true
                    break
                }
                if (page == null) { browseExhausted = true; break }
                page.posts.forEach { post ->
                    val workId = post.workId?.takeIf { it > 0 }
                        ?: post.id.toLong().takeIf { it > 0 }
                        ?: (-post.id).toLong().takeIf { post.id < 0 }
                    if (workId != null) posts[workId] = post
                }
                pages++
                cursor = page.nextCursor
                if (cursor == null) browseExhausted = true
            }
        }
        refillPool(maxOf(totalTitles * 4, 1000))
        var pool = posts.entries.shuffled(Random(started))
        emit("titlesPool=${pool.size} browsePages=$pages targetTitles=${totalTitles.coerceIn(1, 200)}")
        // streamPass, streamFail, downloadPass, downloadFail,
        // retryPass (a FAIL that passed on the one retry).
        val perHost = LinkedHashMap<String, IntArray>()
        val seenHosts = LinkedHashSet<String>()
        val testedHosts = LinkedHashSet<String>()
        // Hunt plans exclude tested hosts; depth plans must not, or
        // phase 2 could never test a host a second time.
        // Cache key carries the seed target host: a targeted
        // seed plan stops as soon as its host is in hand, so it
        // is a PARTIAL plan and must never be served as the
        // full coverage plan for the same work (and vice versa
        // a full coverage plan may serve a seed fallback).
        val planCache = HashMap<Triple<Long, Boolean, String>, RecipePlan?>()
        val planDiag = HashMap<Triple<Long, Boolean, String>, String>()
        val scannedWorks = HashSet<Long>()
        val coverageScannedWorks = HashSet<Long>()
        var tested = 0
        var scanned = 0
        var coverageScanned = 0
        var coverageStopReason = "browse_exhausted"
        val seedSkippedHosts = LinkedHashMap<String, String>()
        // Seed truth per host for the missed line: how many of
        // its seeds served no recipe for it, and whether it had
        // seeds at all. Without this the missed reason blamed
        // the coverage cap even when every seed honestly
        // returned no_recipe_for_host (1537: 6 missed all had
        // 3/3 seed no_recipe, report said budget only).
        val seedNoRecipeHosts = LinkedHashMap<String, Int>()
        val seedDoorFailHosts = LinkedHashMap<String, Int>()
        val seedlessHosts = LinkedHashSet<String>()
        val recipeRelease = HashMap<String, Long>()
        val hostTestCount = HashMap<String, Int>()
        val testedWorkHosts = HashSet<Pair<Long, String>>()
        // Deep-walk stop truth (Limrun 1f26676: 18751 plan calls,
        // 81 min): one title never carries ALL expected hosts, so
        // containsAll(expected) never stopped the walk. Stop as
        // soon as every still-UNTESTED expected host is in hand;
        // tested hosts in hand add nothing to coverage.
        fun huntDone(
            hosts: Set<String>,
            targetHost: String? = null,
        ): Boolean =
            // Targeted seed stop: a seed fetch stops when the
            // SEED host is in hand, not when every untested
            // expected host is (that made failing alias seeds
            // deep-walk hunting hosts they were never for).
            if (targetHost != null) {
                targetHost.lowercase() in hosts
            } else {
                expected.isNotEmpty() && hosts.containsAll(
                    expected.filter { it !in testedHosts }.toSet(),
                )
            }

        suspend fun testHost(
            host: String, title: String, workId: Long,
            plan: RecipePlan, recipe: WireRecipe, t0: Long,
        ) {
            tested++
            testedHosts += host.lowercase()
            hostTestCount[host.lowercase()] = (hostTestCount[host.lowercase()] ?: 0) + 1
            testedWorkHosts += workId to host.lowercase()
            emit(hostLine(host, title, workId,
                recipeRelease[RecipePlan.recipeIdentityKey(recipe)]
                    ?: plan.releaseId ?: workId, recipe, plan))
            val single = plan.copy(recipes = listOf(recipe))
            val counts = perHost.getOrPut(host.lowercase()) {
                intArrayOf(0, 0, 0, 0, 0)
            }
            // One mint leg with exact capture: per-leg timing
            // (not cumulative from title start), exception guard
            // (a mint throw must never kill the run/summary),
            // leg lines, and ONE retry on FAIL with its result
            // logged (transient vs persistent root truth).
            suspend fun mintLeg(
                kind: String,
                mint: suspend () -> RecipeRunner.MintAttempt,
            ): RecipeRunner.MintAttempt? {
                var attempt: RecipeRunner.MintAttempt? = null
                for (tryNo in 1..2) {
                    synchronized(legLines) { legLines.clear() }
                    debugGate.clear()
                    val legT0 = System.currentTimeMillis()
                    attempt = try {
                        mint()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) {
                            throw e
                        }
                        emit("$kind $host FAIL try=$tryNo " +
                            "ms=${System.currentTimeMillis() - legT0} " +
                            "class=exception " +
                            "error=${e.javaClass.simpleName} " +
                            "http=${(e as? retrofit2.HttpException)?.code() ?: 0} " +
                            "egress=$egress")
                        null
                    }
                    if (attempt != null) {
                        emit(mintLine(kind, host, attempt,
                            System.currentTimeMillis() - legT0,
                            recipe, tryNo))
                    }
                    if (cfg.probeDepth != "mint") {
                        synchronized(legLines) { legLines.toList() }
                            .forEach { emit("$kind try=$tryNo $it") }
                    }
                    if (attempt is RecipeRunner.MintAttempt.Minted) {
                        if (tryNo == 2) counts[4]++
                        break
                    }
                    if (tryNo == 1) {
                        emit("$kind $host RETRY reason=first_try_failed")
                    }
                }
                return attempt
            }
            val stream = mintLeg("STREAM") {
                runner.mintForPlay(
                    single, perRecipeTimeoutMs = cfg.timeoutMs,
                )
            }
            if (stream is RecipeRunner.MintAttempt.Minted) {
                counts[0]++
            } else {
                counts[1]++
            }
            if (cfg.probeDepth == "deep" &&
                stream is RecipeRunner.MintAttempt.Minted
            ) {
                if (cfg.playProbe) {
                    emit(try {
                        playProbeLine(host, stream.minted)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "PLAYPROBE $host FAIL exception=" +
                            e.javaClass.simpleName + " egress=$egress"
                    })
                }
                if (cfg.downloadBytes > 0) {
                    emit(try {
                        downloadBytesLine(host, stream.minted)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "DLBYTES $host FAIL exception=" +
                            e.javaClass.simpleName + " egress=$egress"
                    })
                }
            }
            val download = mintLeg("DOWNLOAD") {
                runner.mintForDownload(
                    single, recipe.protocol,
                    perRecipeTimeoutMs = cfg.timeoutMs,
                )
            }
            if (download is RecipeRunner.MintAttempt.Minted) {
                counts[2]++
            } else {
                counts[3]++
            }
            if (cfg.probeDepth == "deep" && cfg.downloadBytes > 0 &&
                download is RecipeRunner.MintAttempt.Minted
            ) {
                emit(try {
                    downloadBytesLine(host, download.minted)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "DLBYTES $host FAIL exception=" +
                        e.javaClass.simpleName + " egress=$egress"
                })
            }
        }

        // Fetch (cached) plan for one title; record every host seen.
        // Coverage2 root cause (Limrun 90c46dd, tested 38 host-titles
        // but only streamhg seen, 22 missed): planFor asked ONE
        // first ranked batch (batchLimit=null -> server best+2) for
        // at most 8 releases, top band only. Ranked batches are
        // winner-dominated (streamhg), so other hosts hide in wave
        // 2+ (exclude_recipe_ids), other quality bands (tiers), and
        // releases past the first 8. Deep fetch therefore walks
        // waves + bands per release until every expected host is in
        // hand or has_more/total/fresh-id truth says no more.
        suspend fun fetchReleaseDeep(
            releaseId: Int,
            allowPrepare: Boolean = true,
            hunt: Boolean = true,
            phase: HostDebugPhase = HostDebugPhase.COVERAGE,
            targetHost: String? = null,
            unit: HostDebugUnitCap? = null,
        ): RecipePlan? {
            var merged: RecipePlan? = null
            val seenKeys = LinkedHashSet<String>()
            val excludeIds = LinkedHashSet<String>()
            fun hostsInHand(): Set<String> = merged?.recipes.orEmpty()
                .map { (it.host ?: "unknown").lowercase() }.toSet()
            // Merge one recipe per host: a winner host's extra copies
            // must not crowd the merged plan (90c46dd merge/selection:
            // every batch was streamhg copies). Seen truth records
            // every host served, even dropped duplicates.
            fun absorb(recipes: List<WireRecipe>, base: RecipePlan?) {
                recipes.forEach {
                    seenHosts += (it.host ?: "unknown").lowercase()
                    it.recipeId?.takeIf { id -> id.isNotBlank() }
                        ?.let { id -> excludeIds += id }
                }
                val fresh = hostDebugFreshPerHost(recipes, seenKeys, hostsInHand())
                fresh.forEach {
                    seenKeys += RecipePlan.recipeIdentityKey(it)
                    recipeRelease[RecipePlan.recipeIdentityKey(it)] =
                        releaseId.toLong()
                }
                if (fresh.isNotEmpty()) {
                    val next = (base ?: RecipePlan(
                        recipes = fresh, releaseId = releaseId.toLong(),
                    )).copy(recipes = fresh)
                    merged = merged?.mergedWith(next) ?: next
                }
            }
            // Download-prepare fetch, shared by the targeted-first
            // and after-waves paths below. Spends one budget unit
            // exactly like a play wave; failure = no recipes,
            // named in the report, never a crash.
            suspend fun fetchPrepareRecipes(): List<WireRecipe> {
                if (budget.pastDeadline(
                        phase, System.currentTimeMillis(),
                    ) || !budget.trySpend(phase, unit)
                ) {
                    return emptyList()
                }
                val prepare = runCatching {
                    catalog.prepareDownload(releaseId, legacyReleaseId = false)
                }.onFailure { notePlanFetchError("prepare", it) }
                    .getOrNull() ?: return emptyList()
                return prepare.recipes +
                    prepare.qualities.flatMap { it.recipes }
            }
            // F3: a targeted seed fetch must not let play waves
            // spend the whole unit/phase budget before prepare
            // runs — a download-only seed host (hubcloud_dl class)
            // then never gets its prepare call on this release.
            // Fetch prepare FIRST for a target, but hold the
            // recipes aside and absorb them only after the waves,
            // so a play recipe for the same host still wins the
            // one-per-host merge and prepare only fills hosts the
            // play plan never served. Cost: one prepare call per
            // targeted release even when play would have found
            // the target alone (bounded by the per-host seed cap).
            val prepareFirst =
                hostDebugPrepareFirst(targetHost, hunt, allowPrepare)
            val heldPrepare = if (prepareFirst) {
                fetchPrepareRecipes()
            } else {
                emptyList()
            }
            val bands = LinkedHashSet<String?>()
            bands += null
            var bandIndex = 0
            while (bandIndex < bands.size && (hunt || bandIndex == 0)) {
                val band = bands.elementAt(bandIndex++)
                var waves = 0
                while (waves < (if (hunt) MAX_WAVES_PER_BAND else 1)) {
                    // Deadline + this phase's partition only:
                    // seed/coverage spend can never touch the
                    // phase-2 reserve (HostDebugBudget).
                    if (budget.pastDeadline(
                            phase, System.currentTimeMillis(),
                        ) || !budget.trySpend(phase, unit)
                    ) {
                        // Budget/deadline stop: held prepare recipes
                        // were already paid for — absorb before
                        // returning or a download-only target found
                        // by prepare is thrown away.
                        if (heldPrepare.isNotEmpty()) {
                            absorb(heldPrepare, null)
                        }
                        return merged?.takeIf { it.recipes.isNotEmpty() }
                    }
                    waves++
                    val result = runCatching {
                        catalog.playV2(
                            releaseId, legacyReleaseId = false,
                            quality = band,
                            excludeRecipeIds = excludeIds.toList(),
                            batchLimit = WAVE_BATCH_LIMIT,
                            // exclude_hosts existed on the wire but was
                            // never sent: exclude tested + in-hand hosts
                            // so /play must rank an untested host first
                            // instead of the same winner every title.
                            // Targeted seed fetch excludes every OTHER
                            // expected host too, so the seed host ranks
                            // first (and the call is wave-2, where the
                            // conditional tail may serve) instead of
                            // burning seed waves on other hosts.
                            // If backend ignores it, wave walk below
                            // still reaches deeper copies; diag hosts=
                            // in the report proves which lever worked.
                            excludeHosts = hostDebugExcludeHosts(
                                if (hunt) testedHosts else hostTestCount
                                    .filterValues { it >= MAX_TESTS_PER_HOST }
                                    .keys,
                                hostsInHand(), expected,
                                targetHost = targetHost,
                            ),
                        )
                    }.onFailure { notePlanFetchError("play", it) }
                        .getOrNull() ?: break
                    result.tiers.forEach { tier ->
                        tier.band?.takeIf { it.isNotBlank() }?.let { bands += it }
                    }
                    val next = result.recipePlan() ?: break
                    val freshKeys = next.recipes.filter {
                        RecipePlan.recipeIdentityKey(it) !in seenKeys
                    }
                    if (freshKeys.isEmpty()) break
                    absorb(next.recipes, next)
                    if (huntDone(hostsInHand(), targetHost)) {
                        if (heldPrepare.isNotEmpty()) {
                            absorb(heldPrepare, null)
                        }
                        return merged
                    }
                    if (next.hasMoreRecipes == false) break
                    val total = next.totalRecipes
                    if (total != null && total > 0 && excludeIds.size >= total) break
                }
            }
            // Download-prepare: download-only hosts (hubcloud_dl,
            // vidrock_dl, gd_*) never appear in a play plan; their
            // recipes ride prepare qualities. Without this they are
            // missed by construction, however deep the play scan.
            // Targeted fetches already paid for prepare up front
            // (heldPrepare); absorb it now that play recipes had
            // first claim on the one-per-host merge. Untargeted
            // coverage prepares here, after the waves, only while
            // hosts are still missing.
            if (heldPrepare.isNotEmpty()) {
                absorb(heldPrepare, null)
            } else if (!prepareFirst && hunt && allowPrepare &&
                !huntDone(hostsInHand(), targetHost)
            ) {
                absorb(fetchPrepareRecipes(), null)
            }
            return merged?.takeIf { it.recipes.isNotEmpty() }
        }

        suspend fun planFor(
            workId: Long,
            hunt: Boolean = true,
            phase: HostDebugPhase = HostDebugPhase.COVERAGE,
            targetHost: String? = null,
            unit: HostDebugUnitCap? = null,
        ): RecipePlan? {
            val cacheKey = Triple(workId, hunt, targetHost?.lowercase() ?: "")
            if (planCache.containsKey(cacheKey)) return planCache[cacheKey]
            // A full coverage plan already fetched for this work
            // serves a targeted seed fallback for free; a partial
            // targeted plan never serves coverage (key differs).
            if (targetHost != null) {
                val fullKey = Triple(workId, true, "")
                if (planCache.containsKey(fullKey)) {
                    return planCache[fullKey]
                }
            }
            if (scannedWorks.add(workId)) scanned++
            if (phase == HostDebugPhase.COVERAGE &&
                coverageScannedWorks.add(workId)
            ) {
                coverageScanned++
            }
            val detail = runCatching { catalog.getWorkDetailV2(workId) }
                .onFailure { notePlanFetchError("detail", it) }
                .getOrNull()
            // Spread releases: distinct season/episode/resolution
            // first (series first-8 are same-host episodes), cap 24.
            val releases = detail?.releases.orEmpty()
                .filter { it.id > 0 }.distinctBy { it.id }
            val releaseIds = hostDebugSpreadReleaseIds(
                releases,
                if (hunt) MAX_RELEASES_PER_TITLE else MAX_DEPTH_RELEASES,
            )
            var plan: RecipePlan? = null
            var tried = 0
            var noNewHostPrints = 0
            for (releaseId in releaseIds) {
                if (budget.pastDeadline(phase, System.currentTimeMillis()) ||
                    !budget.canSpend(phase) ||
                    unit?.exhausted == true
                ) {
                    break
                }
                tried++
                val before = plan?.recipes.orEmpty()
                    .map { (it.host ?: "unknown").lowercase() }.toSet()
                // Prepare on every print (F3): the old first-3-
                // prints cap missed a download-only recipe living
                // on print 4+ by construction. Cost is bounded by
                // the caller's unit cap (per-title coverage cap /
                // per-host seed cap) and huntDone breaks above;
                // tradeoff is more prepare calls per title.
                val next = fetchReleaseDeep(
                    releaseId,
                    allowPrepare = true,
                    hunt = hunt,
                    phase = phase,
                    targetHost = targetHost,
                    unit = unit,
                )
                if (next != null) {
                    plan = plan?.mergedWith(next) ?: next
                }
                val hosts = plan?.recipes.orEmpty()
                    .map { (it.host ?: "unknown").lowercase() }.toSet()
                if (huntDone(hosts, targetHost)) break
                // Bound the hunt: 24 prints x deep waves per title is
                // unbounded time when a title only ever serves hosts
                // already in hand.
                if (hosts == before && hosts.isNotEmpty()) {
                    if (++noNewHostPrints >=
                        (if (hunt) MAX_NO_NEW_HOST_PRINTS else 1)
                    ) break
                } else {
                    noNewHostPrints = 0
                }
            }
            plan = plan?.takeIf { it.recipes.isNotEmpty() }
            planDiag[cacheKey] = "detail=${detail != null} releases=${releases.size} " +
                "playTried=$tried planCalls=${budget.totalCalls} recipes=${plan?.recipes?.size ?: 0} " +
                "hosts=${plan?.recipes?.map { (it.host ?: "unknown").lowercase() }?.distinct().orEmpty()}"
            planCache[cacheKey] = plan
            plan?.recipes?.forEach { seenHosts += (it.host ?: "unknown").lowercase() }
            return plan
        }

        // Phase 1: explicit every-host coverage. Backend
        // host-title seeds first (deterministic), then deep scan
        // with browse refill until all expected tested or bounds hit.
        if (expected.isNotEmpty()) {
            val seedsByHost = cfg.hostTitles.groupBy { it.host }
            if (seedsByHost.isNotEmpty()) {
                emit("HOST_SEEDS hosts=${seedsByHost.keys.sorted()} " +
                    "seeds=${cfg.hostTitles.size}")
            }
            val perHostSeedCap = HostDebugBudget.perHostSeedCap(
                cfg.seedPlanBudget,
                seedsByHost.keys.count { it in expected },
            )
            for (host in expected) {
                if (host in testedHosts) continue
                val hostSeeds = seedsByHost[host].orEmpty()
                if (hostSeeds.isEmpty()) {
                    seedlessHosts += host
                    continue
                }
                // Debug-only host (conditional/demoted) with the
                // seed door closed: normal plans cannot serve it
                // by design, so skip honestly without burning
                // seed budget or claiming no_recipe_for_host.
                val seedRoute = hostDebugSeedRoute(host, cfg)
                if (seedRoute == HostDebugSeedRoute.TOKEN_UNAVAILABLE) {
                    seedSkippedHosts[host] = "seed_token_unavailable"
                    emit(
                        "HOST_SEED_SKIPPED host=$host " +
                            "reason=seed_token_unavailable debugOnly=true " +
                            "seedDoorEnabled=${cfg.seedDoorEnabled} " +
                            "seedTokenPresent=${cfg.seedToken != null}",
                    )
                    continue
                }
                // Seed partition/time exhausted: skip this host's
                // seeds honestly and move on — coverage still
                // gets its full reserved budget, run never aborts.
                val seedStop = hostDebugSeedStopReason(
                    timeCap = budget.pastDeadline(
                        HostDebugPhase.SEED, System.currentTimeMillis(),
                    ),
                    budgetExhausted = !budget.canSpend(HostDebugPhase.SEED),
                )
                if (seedStop != null) {
                    seedSkippedHosts[host] = seedStop
                    emit("HOST_SEED_SKIPPED host=$host reason=$seedStop " +
                        "seedCalls=${budget.seedCalls}")
                    continue
                }
                // Per-host cap across all this host's seeds plus
                // the wrong-print fallback, incl. fallback calls.
                val seedUnit = HostDebugUnitCap(perHostSeedCap)
                for (seed in hostSeeds) {
                    if (host in testedHosts) break
                    if (seedUnit.exhausted) {
                        seedSkippedHosts[host] = "seed_per_host_cap"
                        emit("HOST_SEED_SKIPPED host=$host " +
                            "reason=seed_per_host_cap " +
                            "seedCalls=${budget.seedCalls} " +
                            "perHostSeedCap=$perHostSeedCap")
                        break
                    }
                    // Debug-only seed: fetch the exact-host
                    // recipe from the backend debug door with
                    // the signed seed token, then mint-test it
                    // through the same testHost path as every
                    // other host. One seed-budget call per seed.
                    if (seedRoute == HostDebugSeedRoute.DEBUG_DOOR) {
                        if (budget.pastDeadline(
                                HostDebugPhase.SEED,
                                System.currentTimeMillis(),
                            )
                        ) {
                            seedSkippedHosts[host] = "seed_time_cap"
                            emit(
                                "HOST_SEED_SKIPPED host=$host " +
                                    "reason=seed_time_cap " +
                                    "seedCalls=${budget.seedCalls}",
                            )
                            break
                        }
                        if (!budget.trySpend(
                                HostDebugPhase.SEED, seedUnit,
                            )
                        ) {
                            seedSkippedHosts[host] =
                                "seed_budget_exhausted"
                            emit(
                                "HOST_SEED_SKIPPED host=$host " +
                                    "reason=seed_budget_exhausted " +
                                    "seedCalls=${budget.seedCalls}",
                            )
                            break
                        }
                        val door = catalog.hostDebugSeedRecipe(
                            cfg.seedRecipePath!!, host,
                            seed.releaseId, cfg.seedToken!!,
                        )
                        val doorRecipe = door.recipe?.takeIf {
                            (it.host ?: "").lowercase() == host
                        }
                        if (doorRecipe == null) {
                            seedDoorFailHosts[host] =
                                (seedDoorFailHosts[host] ?: 0) + 1
                            emit(
                                "HOST_SEED host=$host " +
                                    "work=${seed.workId} " +
                                    "release=${seed.releaseId} " +
                                    "result=debug_door_failed " +
                                    "http=${door.httpCode} " +
                                    "reason=${door.reason ?: "no_recipe"}",
                            )
                            continue
                        }
                        seenHosts += host
                        emit(
                            "HOST_COVERAGE host=$host " +
                                "title=${seed.title.take(60)} " +
                                "work=${seed.workId} source=debug_door",
                        )
                        testHost(
                            host, seed.title.ifBlank { "seed" },
                            seed.workId,
                            RecipePlan(
                                recipes = listOf(doorRecipe),
                                releaseId = seed.releaseId,
                            ),
                            doorRecipe, System.currentTimeMillis(),
                        )
                        continue
                    }
                    var plan = when {
                        seed.releaseId > 0 && seed.releaseId <= Int.MAX_VALUE ->
                            fetchReleaseDeep(
                                seed.releaseId.toInt(),
                                phase = HostDebugPhase.SEED,
                                targetHost = host,
                                unit = seedUnit,
                            )
                        seed.workId > 0 -> planFor(
                            seed.workId,
                            phase = HostDebugPhase.SEED,
                            targetHost = host,
                            unit = seedUnit,
                        )
                        else -> null
                    }
                    var recipe = plan?.recipes?.firstOrNull {
                        (it.host ?: "").lowercase() == host
                    }
                    // Wrong-print seed: the seeded release may not
                    // carry the host while another print of the same
                    // work does. Try the work's prints before
                    // declaring no_recipe (1f26676: 45 seed misses).
                    if (recipe == null && seed.releaseId > 0 &&
                        seed.workId > 0 &&
                        budget.canSpend(HostDebugPhase.SEED) &&
                        !budget.pastDeadline(
                            HostDebugPhase.SEED,
                            System.currentTimeMillis(),
                        ) && !seedUnit.exhausted
                    ) {
                        val workPlan = planFor(
                            seed.workId,
                            phase = HostDebugPhase.SEED,
                            targetHost = host,
                            unit = seedUnit,
                        )
                        val workRecipe = workPlan?.recipes?.firstOrNull {
                            (it.host ?: "").lowercase() == host
                        }
                        if (workRecipe != null) {
                            emit("HOST_SEED_FALLBACK host=$host " +
                                "work=${seed.workId} " +
                                "seedRelease=${seed.releaseId} " +
                                "result=work_plan_recipe")
                            plan = workPlan
                            recipe = workRecipe
                        }
                    }
                    plan?.recipes?.forEach {
                        seenHosts += (it.host ?: "unknown").lowercase()
                    }
                    if (plan == null || recipe == null) {
                        // planHosts proves in one line whether the
                        // backend served nothing, other hosts, or a
                        // different label for this host family.
                        val planHosts = plan?.recipes.orEmpty()
                            .map { (it.host ?: "unknown").lowercase() }
                            .distinct().sorted()
                        seedNoRecipeHosts[host] =
                            (seedNoRecipeHosts[host] ?: 0) + 1
                        emit("HOST_SEED host=$host work=${seed.workId} " +
                            "release=${seed.releaseId} " +
                            "result=no_recipe_for_host planHosts=$planHosts")
                        continue
                    }
                    emit("HOST_COVERAGE host=$host title=${seed.title.take(60)} " +
                        "work=${seed.workId} source=seed")
                    testHost(host, seed.title.ifBlank { "seed" },
                        seed.workId, plan, recipe, System.currentTimeMillis())
                }
            }
            // Seed phase over: unused seed calls roll into
            // coverage; the phase-2 reserve stays untouched.
            budget.closeSeed()
            var poolIndex = 0
            while (!testedHosts.containsAll(expected) &&
                coverageScanned < cfg.scanTitleCap &&
                budget.canSpend(HostDebugPhase.COVERAGE) &&
                !budget.pastDeadline(
                    HostDebugPhase.COVERAGE, System.currentTimeMillis(),
                )) {
                if (poolIndex >= pool.size) {
                    if (browseExhausted) break
                    val before = posts.size
                    refillPool(posts.size + 500)
                    if (posts.size == before) break
                    pool = posts.entries
                        .filter { it.key !in scannedWorks }
                        .shuffled(Random(started + pages))
                    poolIndex = 0
                    emit("titlesPoolRefill=${pool.size} browsePages=$pages scanned=$scanned")
                    continue
                }
                val (workId, post) = pool[poolIndex++]
                if (Triple(workId, true, "") in planCache) continue
                // Breadth over depth: one coverage title may
                // spend at most the per-title cap, so a single
                // deep title cannot eat the coverage partition.
                val plan = planFor(
                    workId,
                    phase = HostDebugPhase.COVERAGE,
                    unit = HostDebugUnitCap(
                        HostDebugBudget.PER_COVERAGE_TITLE_CAP,
                    ),
                ) ?: continue
                val byHost = plan.recipes.groupBy { (it.host ?: "unknown").lowercase() }
                for (host in expected) {
                    if (host in testedHosts) continue
                    val recipe = byHost[host]?.firstOrNull() ?: continue
                    emit("HOST_COVERAGE host=$host title=${post.title.take(60)} work=$workId")
                    testHost(host, post.title, workId, plan, recipe,
                        System.currentTimeMillis())
                }
            }
            coverageStopReason = hostDebugCoverageStopReason(
                allTested = testedHosts.containsAll(expected),
                timeCap = budget.pastDeadline(
                    HostDebugPhase.COVERAGE, System.currentTimeMillis(),
                ),
                budgetExhausted = !budget.canSpend(HostDebugPhase.COVERAGE),
                scanCap = coverageScanned >= cfg.scanTitleCap,
                browseExhausted = browseExhausted,
            )
            emit(
                "HOST_COVERAGE_DONE tested=${expected.count { it in testedHosts }}" +
                    "/${expected.size} scannedTitles=$scanned " +
                    "coverageScannedTitles=$coverageScanned " +
                    "planCalls=${budget.totalCalls} " +
                    "seedCalls=${budget.seedCalls} " +
                    "coverageCalls=${budget.coverageCalls} " +
                    "browsePages=$pages browseExhausted=$browseExhausted " +
                    "notApplicable=${notApplicable.size} " +
                    "stopReason=$coverageStopReason",
            )
        }
        // Coverage over (or never opened: no expected hosts):
        // unused coverage rolls into phase-2 only now, so
        // phase-2 always starts with at least its reserve.
        budget.closeCoverage()
        // Phase 2: random-title depth (all hosts in each plan).
        // Walk past the first targetTitles pool rows (90c46dd phase 2
        // re-read the same first 100 phase 1 had scanned) until that
        // many titles actually contributed a test, or pool ends.
        var phase2Titles = 0
        var phase2NoneShown = 0
        for ((workId, post) in pool) {
            if (phase2Titles >= totalTitles.coerceIn(1, 200)) break
            // Only phase-2's OWN budget/time can stop phase-2
            // now; seed/coverage spend cannot zero it. A cached
            // plan costs no calls, so budget exhaustion alone
            // does not stop cached titles — the time cap does.
            // Only a depth (hunt=false) cache entry is free for
            // phase-2; a coverage hunt plan is a different key
            // and planFor(hunt=false) would spend to refetch.
            val phase2Cached = Triple(workId, false, "") in planCache
            val phase2Stop = hostDebugPhase2StopReason(
                timeCap = budget.pastDeadline(
                    HostDebugPhase.PHASE2, System.currentTimeMillis(),
                ),
                budgetExhausted = !budget.canSpend(HostDebugPhase.PHASE2) &&
                    !phase2Cached,
            )
            if (phase2Stop != null) {
                emit("PHASE2_STOP reason=$phase2Stop " +
                    "planCalls=${budget.totalCalls} " +
                    "phase2Calls=${budget.phase2Calls} " +
                    "phase2Titles=$phase2Titles")
                break
            }
            val title = post.title
            val t0 = System.currentTimeMillis()
            val plan = planFor(
                workId, hunt = false, phase = HostDebugPhase.PHASE2,
            )
            if (plan == null) {
                if (phase2NoneShown < totalTitles.coerceIn(1, 200)) {
                    phase2NoneShown++
                    emit("TITLE id=$workId name=${title.take(60)} plan=NONE " +
                        "${planDiag[Triple(workId, false, "")].orEmpty()} ms=${System.currentTimeMillis() - t0}")
                }
                continue
            }
            val byHost = plan.recipes.groupBy { it.host ?: "unknown" }
                .filterKeys {
                    cfg.hostFilter.isEmpty() || it.lowercase() in cfg.hostFilter
                }
            var contributed = false
            for ((host, recipes) in byHost) {
                // Depth cap: one winner host must not eat the run
                // (90c46dd: 38/38 streamhg). Max 3 tests per host.
                if ((hostTestCount[host.lowercase()] ?: 0) >= MAX_TESTS_PER_HOST) continue
                if ((workId to host.lowercase()) in testedWorkHosts) continue
                testHost(host, title, workId, plan, recipes.first(), t0)
                contributed = true
            }
            if (contributed) phase2Titles++
        }
        val missed = expected.filter { it !in testedHosts }
        emit(
            "SUMMARY testedHostTitles=$tested scannedTitles=$scanned " +
                "planCalls=${budget.totalCalls} " +
                "seedCalls=${budget.seedCalls} " +
                "coverageCalls=${budget.coverageCalls} " +
                "phase2Calls=${budget.phase2Calls} " +
                "elapsedMs=${System.currentTimeMillis() - started}",
        )
        if (expectedAll.isEmpty()) {
            emit("HOSTS_EXPECTED=UNKNOWN reason=backend_host_debug_hosts_empty")
            emit("HOSTS_MISSED=UNKNOWN reason=no_expected_universe")
        } else {
            emit("HOSTS_EXPECTED=${expectedAll.size} hosts=$expectedAll")
        }
        if (notApplicable.isNotEmpty()) {
            emit(
                "HOSTS_NOT_APPLICABLE=${notApplicable.size} " +
                    "hosts=${notApplicable.keys.sorted()}",
            )
            notApplicable.toSortedMap().forEach { (host, reason) ->
                emit("HOST $host NOT_APPLICABLE reason=$reason")
            }
        }
        emit("HOSTS_SEEN=${seenHosts.size} hosts=${seenHosts.sorted()}")
        emit("HOSTS_TESTED=${testedHosts.size} hosts=${testedHosts.sorted()}")
        if (expectedAll.isNotEmpty()) {
            emit("HOSTS_MISSED=${missed.size} hosts=$missed")
        }
        missed.forEach { host ->
            // Seed truth first, coverage stop always named too:
            // a host whose seeds all returned no_recipe must not
            // read as a budget miss, and a budget miss must not
            // hide that its seeds never served it either.
            val seedSkip = seedSkippedHosts[host]
            val seedNoRecipe = seedNoRecipeHosts[host] ?: 0
            val reason = hostDebugMissedReason(
                seedSkip = seedSkip,
                seedNoRecipeCount = seedNoRecipe,
                hasSeeds = host !in seedlessHosts,
                coverageStopReason = coverageStopReason,
                seedDoorFailCount = seedDoorFailHosts[host] ?: 0,
            )
            emit(
                "HOST $host MISSED reason=" + reason +
                    (if (reason != coverageStopReason) {
                        " coverageStopReason=$coverageStopReason"
                    } else {
                        ""
                    }) +
                    (if (seedNoRecipe > 0) {
                        " seedNoRecipeSeeds=$seedNoRecipe"
                    } else {
                        ""
                    }) +
                    " scannedTitles=$scanned " +
                    "coverageScannedTitles=$coverageScanned " +
                    "planCalls=${budget.totalCalls} " +
                    "seedCalls=${budget.seedCalls} " +
                    "coverageCalls=${budget.coverageCalls} " +
                    "browseExhausted=$browseExhausted",
            )
        }
        val extra = testedHosts.filter {
            expectedAll.isNotEmpty() && it !in expectedAll
        }
        if (extra.isNotEmpty()) emit("HOSTS_EXTRA=${extra.size} hosts=$extra")
        if (planFetchErrors.isNotEmpty()) {
            emit("PLAN_FETCH_ERRORS total=${planFetchErrors.values.sum()} " +
                "byKind=$planFetchErrors")
        }
        perHost.forEach { (host, c) ->
            emit("HOST $host streamPass=${c[0]} streamFail=${c[1]} " +
                "downloadPass=${c[2]} downloadFail=${c[3]} " +
                "retryPass=${c[4]}")
        }
        return log.toString()
    }

    private fun hostLine(
        host: String, title: String, workId: Long, releaseId: Long,
        recipe: WireRecipe, plan: RecipePlan,
    ): String {
        val steps = recipe.steps.joinToString(",") { s ->
            "${s.step}:${s.type ?: "?"}${s.out?.let { "->$it" } ?: ""}"
        }
        val decoders = recipe.steps.mapNotNull { it.encoding }
            .distinct().joinToString(",")
        return "HOST $host title=${title.take(60)} work=$workId release=$releaseId " +
            "recipeVersion=${recipe.recipeVersion} rank=${recipe.rank} band=${recipe.band} " +
            "protocol=${recipe.protocol} planProtocol=${plan.protocol} " +
            "canDownload=${recipe.canDownloadWire} canDownloadProven=${recipe.canDownloadProven} " +
            "steps=[$steps] decoders=[$decoders] " +
            "headerNames=${recipe.headers.keys.sorted()} outputHeaderNames=${recipe.outputHeaders.keys.sorted()} " +
            "audioLangs=${recipe.audioLanguages} subtitleLangs=${recipe.subtitleLanguages}"
    }

    private fun mintLine(
        kind: String, host: String,
        attempt: RecipeRunner.MintAttempt, elapsedMs: Long,
        recipe: WireRecipe? = null, tryNo: Int = 1,
    ): String = when (attempt) {
        is RecipeRunner.MintAttempt.Minted -> {
            val m = attempt.minted
            val uri = runCatching { URI(m.fileUrl) }.getOrNull()
            val ext = uri?.path?.substringAfterLast('.', "")?.take(8)
            "$kind $host PASS try=$tryNo ms=$elapsedMs band=${m.band} protocol=${m.recipe.protocol} " +
                "fileHost=${uri?.host} ext=$ext range=${m.rangeSupported} " +
                "totalBytes=${m.probeTotalBytes} audioBind=${m.audioUrl != null} " +
                "subtitleBind=${m.subtitleUrl != null} headerNames=${m.headers.keys.sorted()} " +
                "cookieNames=${cookieNames(m.headers)} ttlSec=${m.effectiveTtlSeconds()} " +
                "egress=$egress"
        }
        is RecipeRunner.MintAttempt.AllFailed -> {
            // EVERY failure, not just the first: exact step
            // (number+type+out+decoder encoding), http code,
            // header names actually sent, cookie-header sent
            // truth, egress. detail free-text stays out by
            // design (can carry a URL); class is derived.
            val parts = attempt.failures.mapIndexed { i, af ->
                val f = af.failure
                val step = recipe?.steps?.firstOrNull {
                    it.step == f.failedStep
                } ?: recipe?.steps?.getOrNull(f.failedStep - 1)
                "failure[$i] class=${failureClass(f)} " +
                    "error=${f.errorClass} step=${f.failedStep} " +
                    "stepType=${step?.type} stepOut=${step?.out} " +
                    "encoding=${step?.encoding} http=${f.httpStatus} " +
                    "mintedOk=${f.mintedOk} " +
                    "headerNames=${f.headerNames} " +
                    "cookieHeaderSent=" +
                    f.headerNames.any { it.equals("Cookie", true) }
            }
            "$kind $host FAIL try=$tryNo ms=$elapsedMs " +
                "failures=${attempt.failures.size} egress=$egress " +
                parts.joinToString(" | ")
        }
    }

    private fun cookieNames(headers: Map<String, String>): List<String> =
        headers.entries.firstOrNull { it.key.equals("Cookie", true) }
            ?.value?.split(';')?.map { it.substringBefore('=').trim() }
            ?.filter { it.isNotEmpty() }.orEmpty()


    /** Extractor play probe: tracks/codecs without UI.
     *  First-frame/beacon need real player; this proves container
     *  opens + track shape on this device/network.
     *  HLS root cause (Limrun 1f26676): MediaExtractor cannot parse
     *  an .m3u8 playlist, so every protocol=hls host failed
     *  IOException despite mint PASS + segment legs 200, while
     *  every progressive host passed. For HLS, resolve master ->
     *  video variant -> first segment (or fMP4 init) with the
     *  minted headers and probe THAT; headers were never the gap. */
    private suspend fun playProbeLine(
        host: String,
        minted: com.raddstream.app.player.recipe.MintedRecipe,
    ): String = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val result = withTimeoutOrNull(cfg.timeoutMs) {
            var stage = "extractor"
            var via = "direct"
            runCatching {
                var targetUrl = minted.fileUrl
                val isHls = minted.recipe.protocol
                    ?.contains("hls", ignoreCase = true) == true ||
                    minted.fileUrl.substringBefore('?')
                        .endsWith(".m3u8", ignoreCase = true)
                if (isHls) {
                    stage = "playlist"
                    var levels = 0
                    while (levels < 3) {
                        levels++
                        val fetched = fetchPlaylistText(
                            targetUrl, minted.headers,
                        )
                        val playlist = fetched.first
                        if (playlist == null) {
                            return@runCatching "FAIL playlist_fetch " +
                                "http=${fetched.second} " +
                                "stage=playlist via=$via egress=$egress"
                        }
                        val target = hostDebugHlsProbeTarget(
                            playlist, targetUrl,
                        )
                        if (target == null) {
                            return@runCatching "FAIL empty_playlist stage=playlist via=$via"
                        }
                        targetUrl = target.url
                        via = target.kind
                        if (!target.isVariant) {
                            if (target.encrypted) {
                                return@runCatching "SKIP encrypted_hls_segment via=$via"
                            }
                            break
                        }
                    }
                    stage = "extractor"
                }
                val extractor = android.media.MediaExtractor()
                try {
                    extractor.setDataSource(
                        targetUrl,
                        // Blank markers must not reach the wire
                        // as empty Referer/Cookie headers.
                        com.raddstream.app.http.HttpHeaders
                            .sanitize(minted.headers),
                    )
                    val tracks = (0 until extractor.trackCount).map { i ->
                        val format = extractor.getTrackFormat(i)
                        format.getString(android.media.MediaFormat.KEY_MIME) ?: "?"
                    }
                    "tracks=${tracks.size} codecs=$tracks via=$via"
                } finally {
                    extractor.release()
                }
            }.getOrElse {
                // Decode/container root: exception class +
                // sanitized message (URLs stripped), never raw.
                "FAIL ${it.javaClass.simpleName} stage=$stage via=$via " +
                    "egress=$egress msg=" +
                    HostDebugUploader.sanitize(
                        it.message.orEmpty(),
                    ).replace(Regex("\\s+"), "_").take(120)
            }
        } ?: "FAIL timeout"
        "PLAYPROBE $host ms=${System.currentTimeMillis() - t0} $result"
    }

    /** Playlist GET with minted headers, manual redirects (headers
     *  re-applied per hop, same as DLBYTES), capped body. Null on
     *  any non-2xx/network failure; URL never logged. */
    /** (body, httpStatus): status 0 = network failure. */
    /** Manual-fetch wire headers for one hop: sanitised, and
     *  Cookie/Authorization gated to the start host exactly
     *  like the player (raw replay leaked them cross-host on
     *  every redirect hop and sent forbidden Host/Range). */
    private fun hopHeaders(
        startUrl: String,
        hopUrl: String,
        headers: Map<String, String>,
    ): Map<String, String> = com.raddstream.app.http.HttpHeaders
        .sanitize(
            com.raddstream.app.http.HttpHeaders.forTarget(
                headers, startUrl, hopUrl,
            ),
        )

    private fun fetchPlaylistText(
        startUrl: String,
        headers: Map<String, String>,
    ): Pair<String?, Int> {
        var url = startUrl
        var hops = 0
        try {
        while (hops < 6) {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = cfg.timeoutMs.toInt()
            conn.readTimeout = cfg.timeoutMs.toInt()
            hopHeaders(startUrl, url, headers)
                .forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if ("user-agent" in com.raddstream.app.http.HttpHeaders
                    .removedNames(headers)
            ) {
                conn.setRequestProperty("User-Agent", "")
            }
            val status = conn.responseCode
            if (status in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null to status
                url = URL(URL(url), location).toString()
                hops++
                continue
            }
            if (status !in 200..299) {
                conn.disconnect()
                return null to status
            }
            val body = conn.inputStream.use { stream ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                while (out.size() < MAX_PLAYLIST_BYTES) {
                    val read = stream.read(
                        buffer, 0,
                        minOf(buffer.size, MAX_PLAYLIST_BYTES - out.size()),
                    )
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
            conn.disconnect()
            return body to status
        }
        } catch (e: Exception) {
            return null to 0
        }
        return null to 0
    }

    /** Download bytes probe: Range GET, redirect hops logged by
     *  host/status only, capped bytes read, no URL in report. */
    private suspend fun downloadBytesLine(
        host: String,
        minted: com.raddstream.app.player.recipe.MintedRecipe,
    ): String = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        var url = minted.fileUrl
        var hops = 0
        var status = 0
        var bytes = 0
        var error = ""
        var contentType = ""
        var contentRange = ""
        var finalHost = ""
        try {
            while (hops < 6) {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = cfg.timeoutMs.toInt()
                conn.readTimeout = cfg.timeoutMs.toInt()
                hopHeaders(minted.fileUrl, url, minted.headers)
                    .forEach { (k, v) ->
                        conn.setRequestProperty(k, v)
                    }
                if ("user-agent" in com.raddstream.app.http
                        .HttpHeaders.removedNames(minted.headers)
                ) {
                    conn.setRequestProperty("User-Agent", "")
                }
                conn.setRequestProperty(
                    "Range", "bytes=0-" + (cfg.downloadBytes - 1),
                )
                status = conn.responseCode
                finalHost = runCatching { URL(url).host }
                    .getOrNull().orEmpty()
                if (status in 300..399) {
                    val location = conn.getHeaderField("Location") ?: break
                    url = URL(URL(url), location).toString()
                    hops++
                    conn.disconnect()
                    continue
                }
                contentType = conn.getHeaderField("Content-Type")
                    ?.substringBefore(';')?.trim().orEmpty()
                contentRange = conn.getHeaderField("Content-Range")
                    ?.substringBefore('/')?.trim().orEmpty()
                val stream = if (status in 200..299) conn.inputStream
                    else conn.errorStream
                if (stream != null) {
                    val buffer = ByteArray(8192)
                    while (bytes < cfg.downloadBytes) {
                        val read = stream.read(
                            buffer, 0,
                            minOf(buffer.size, cfg.downloadBytes - bytes),
                        )
                        if (read <= 0) break
                        bytes += read
                    }
                    stream.close()
                }
                conn.disconnect()
                break
            }
        } catch (e: Exception) {
            error = e.javaClass.simpleName + ":" +
                HostDebugUploader.sanitize(e.message.orEmpty())
                    .replace(Regex("\\s+"), "_").take(80)
        }
        "DLBYTES $host ms=${System.currentTimeMillis() - t0} status=$status " +
            "hops=$hops bytes=$bytes rangeHonored=${status == 206} " +
            "contentType=$contentType contentRange=$contentRange " +
            "finalHost=$finalHost egress=$egress error=$error"
    }

    /** Raw failure class: geo/header/cookie/extract/decode/TLS/etc. */
    fun failureClass(f: RecipeFailure?): String {
        if (f == null) return "unknown"
        val detail = f.detail.orEmpty().lowercase()
        return when {
            f.httpStatus == 451 || "geo" in detail || "region" in detail -> "geo"
            "ssl" in detail || "tls" in detail || "certificate" in detail -> "tls"
            "cookie" in detail -> "cookie"
            f.errorClass == RecipeErrorClass.EXTRACT_FAILED -> "extract"
            "decode" in detail || "packer" in detail || "envelope" in detail -> "decode"
            f.httpStatus == 403 || f.httpStatus == 401 -> "header-or-geo-403"
            f.mintedOk && f.httpStatus in 400..499 -> "segment-or-range"
            f.errorClass == RecipeErrorClass.TIMEOUT -> "timeout"
            f.errorClass == RecipeErrorClass.NETWORK -> "network"
            f.errorClass == RecipeErrorClass.INVALID_RECIPE -> "invalid-recipe"
            else -> f.errorClass.wire
        }
    }
    companion object {
        const val MAX_BROWSE_PAGES = 60
        const val MAX_RELEASES_PER_TITLE = 24
        const val MAX_WAVES_PER_BAND = 10
        const val WAVE_BATCH_LIMIT = 6
        const val MAX_TESTS_PER_HOST = 3
        // No shared MAX_PLAN_CALLS / MAX_SCAN_TITLES any more:
        // partitioned budgets + scan cap live in HostDebugBudget
        // / HostDebugConfig (backend-configurable, clamped).
        const val MAX_NO_NEW_HOST_PRINTS = 4
        const val MAX_DEPTH_RELEASES = 3
        const val MAX_PLAYLIST_BYTES = 1_048_576
        const val MAX_PLAN_FETCH_ERROR_LINES = 40
    }
}

/** F3 prepare ordering: only a targeted seed hunt fetches
 *  prepare before the play waves (held aside, absorbed after),
 *  so wave spend cannot starve the one call that can serve a
 *  download-only seed host. Untargeted coverage keeps prepare
 *  after the waves; depth (hunt=false) never prepares. */
internal fun hostDebugPrepareFirst(
    targetHost: String?,
    hunt: Boolean,
    allowPrepare: Boolean,
): Boolean = hunt && allowPrepare && targetHost != null

/** Hosts to exclude server-side on the next /play hunt call: every
 *  expected host already tested or already in hand for this title,
 *  so ranking must surface an untested host. Empty expected list
 *  (old backend) excludes only in-hand hosts.
 *
 *  Targeted seed fetch ([targetHost] set): exclude every OTHER
 *  expected host, so the seed host ranks first instead of seed
 *  waves burning on other untested hosts the seed was never for.
 *  The target itself is never excluded. Backend filters recipes
 *  by host and treats any exclusion as wave-2, where conditional
 *  hosts may serve — a conditional seed host can therefore be
 *  served in the first seed batch. If a backend ignores
 *  exclude_hosts, the wave walk still reaches deeper copies. */
internal fun hostDebugExcludeHosts(
    testedHosts: Set<String>,
    hostsInHand: Set<String>,
    expected: List<String>,
    targetHost: String? = null,
): List<String> {
    val target = targetHost?.lowercase()
    val exclude = (testedHosts + hostsInHand)
        .map { it.lowercase() }.toSet()
    val base = if (expected.isEmpty()) exclude
    else exclude.intersect(expected.toSet())
    val withTarget = if (target == null) base
    else base + expected.map { it.lowercase() }.toSet()
    return (withTarget - setOfNotNull(target)).sorted()
}

/** Missed-host reason truth, seed facts before coverage cap:
 *  seed skip (budget/time/per-host cap) > every seed served no
 *  recipe for this host > host had no seeds configured >
 *  coverage stop reason. The coverage stop is still named on
 *  the missed line whenever it is not the reason itself. */
internal fun hostDebugMissedReason(
    seedSkip: String?,
    seedNoRecipeCount: Int,
    hasSeeds: Boolean,
    coverageStopReason: String,
    seedDoorFailCount: Int = 0,
): String = when {
    seedSkip != null -> seedSkip
    seedDoorFailCount > 0 -> "seed_debug_door_failed"
    seedNoRecipeCount > 0 -> "seed_no_recipe_for_host"
    !hasSeeds -> "no_seeds_configured"
    else -> coverageStopReason
}

/** Fresh recipes worth merging for coverage: not seen by identity,
 *  and first recipe per host only — a winner host's extra copies
 *  must not crowd the merged plan or the report. */
internal fun hostDebugFreshPerHost(
    recipes: List<WireRecipe>,
    seenKeys: Set<String>,
    hostsInHand: Set<String>,
): List<WireRecipe> {
    val hosts = hostsInHand.map { it.lowercase() }.toMutableSet()
    val keys = seenKeys.toMutableSet()
    return recipes.filter { recipe ->
        val host = (recipe.host ?: "unknown").lowercase()
        val key = RecipePlan.recipeIdentityKey(recipe)
        if (host in hosts || key in keys) false
        else { hosts += host; keys += key; true }
    }
}

/** Print spread: distinct season/episode/resolution first (a series'
 *  first prints are same-host episodes), then the rest, capped. */
internal fun hostDebugSpreadReleaseIds(
    releases: List<ReleaseDetail>,
    cap: Int,
): List<Int> {
    val usable = releases.filter { it.id > 0 }.distinctBy { it.id }
    val spread = usable.distinctBy {
        Triple(it.season, it.episode, it.resolution)
    } + usable
    return spread.map { it.id }.distinct().take(cap)
}

/** One HLS probe step: a variant playlist to fetch next, or the
 *  media segment/init to hand to MediaExtractor. */
internal data class HostDebugHlsTarget(
    val url: String,
    val isVariant: Boolean,
    /** hls-variant | hls-segment | hls-init */
    val kind: String,
    val encrypted: Boolean = false,
)

/**
 * Generic HLS probe target (no host/domain knowledge): master
 * playlist -> best video variant (RESOLUTION + video CODECS first,
 * BANDWIDTH tiebreak, so an audio-only variant is never probed as
 * if it were the video); media playlist -> #EXT-X-MAP init when
 * present (fMP4 segment alone has no moov/track table), else the
 * first segment. Relative URIs resolve against [baseUrl].
 * Encrypted media playlists are flagged: MediaExtractor cannot
 * decode them, so the probe must SKIP, not FAIL the host.
 */
internal fun hostDebugHlsProbeTarget(
    playlist: String,
    baseUrl: String,
): HostDebugHlsTarget? {
    fun resolve(uri: String): String? =
        runCatching { URL(URL(baseUrl), uri.trim()).toString() }.getOrNull()
    val lines = playlist.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() }.toList()
    // Master playlist: #EXT-X-STREAM-INF:<attrs> then variant URI.
    var best: Pair<Int, Long>? = null
    var bestUrl: String? = null
    for (i in lines.indices) {
        val line = lines[i]
        if (!line.startsWith("#EXT-X-STREAM-INF")) continue
        val uri = lines.getOrNull(i + 1)
            ?.takeIf { !it.startsWith("#") } ?: continue
        val attrs = line.substringAfter(':', "").uppercase()
        var score = 0
        if ("RESOLUTION=" in attrs) score += 2
        if (listOf("AVC", "HEV", "HVC", "VP9", "AV1", "MP4V")
                .any { it in attrs }
        ) score += 2
        val bandwidth = Regex("BANDWIDTH=(\\d+)").find(attrs)
            ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val key = score to bandwidth
        if (best == null || key.first > best!!.first ||
            (key.first == best!!.first && key.second > best!!.second)
        ) {
            best = key
            bestUrl = resolve(uri)
        }
    }
    if (bestUrl != null) {
        return HostDebugHlsTarget(bestUrl, true, "hls-variant")
    }
    val encrypted = lines.any {
        it.startsWith("#EXT-X-KEY") &&
            !it.uppercase().contains("METHOD=NONE")
    }
    val mapUri = lines.firstOrNull { it.startsWith("#EXT-X-MAP") }
        ?.let { Regex("URI=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
    if (mapUri != null) {
        return resolve(mapUri)?.let {
            HostDebugHlsTarget(it, false, "hls-init", encrypted)
        }
    }
    val segment = lines.firstOrNull { !it.startsWith("#") }
        ?: return null
    return resolve(segment)?.let {
        HostDebugHlsTarget(it, false, "hls-segment", encrypted)
    }
}
