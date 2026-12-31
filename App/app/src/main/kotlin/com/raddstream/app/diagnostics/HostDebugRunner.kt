package com.raddstream.app.diagnostics

import com.raddstream.app.brand.Brand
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
) {
    private val cfg = config.sanitized()

    suspend fun run(
        totalTitles: Int = cfg.titleCount,
        onLine: (String) -> Unit,
    ): String {
        // Per-run runner so leg observer + header variant are debug-only.
        val legLines = ArrayList<String>()
        val runner = RecipeRunner(
            probeObserver = { line -> synchronized(legLines) { legLines += line } },
            headerVariant = cfg.headerVariant,
        )
        val log = StringBuilder()
        fun emit(line: String) { log.appendLine(line); onLine(line) }
        val started = System.currentTimeMillis()
        emit("RADD HOST DEBUG REPORT")
        emit("app=${Brand.versionName} code=${Brand.versionCode} commit=${Brand.buildCommit}")
        emit("startedMs=$started targetTitles=${totalTitles.coerceIn(1, 200)}")
        emit("config " + cfg.summary())
        emit(deviceLine)
        // EVERY-host coverage (owner order 31 Dec 2026): backend
        // host_debug.hosts is the universe (every enabled registry
        // host). Random titles alone can miss a host, so phase 1
        // iterates expected hosts explicitly: scan shuffled real
        // titles until each expected host is found in a plan and
        // tested once (stream+download), or the scan cap is hit.
        // Phase 2 keeps random-title depth. Report ends with
        // HOSTS_EXPECTED / SEEN / TESTED / MISSED, never silent.
        val expected = cfg.expectedHosts.filter {
            cfg.hostFilter.isEmpty() || it in cfg.hostFilter
        }
        if (expected.isEmpty()) {
            emit("HOSTS_EXPECTED=UNKNOWN reason=backend_host_debug_hosts_empty")
        } else {
            emit("HOSTS_EXPECTED=${expected.size} hosts=$expected")
        }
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
                val page = catalog.browseWorksV2(limit = 50, cursor = cursor)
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
        val perHost = LinkedHashMap<String, IntArray>() // pass, fail
        val seenHosts = LinkedHashSet<String>()
        val testedHosts = LinkedHashSet<String>()
        val planCache = HashMap<Long, RecipePlan?>()
        val planDiag = HashMap<Long, String>()
        var tested = 0
        var scanned = 0
        var planCalls = 0
        val recipeRelease = HashMap<String, Long>()
        val hostTestCount = HashMap<String, Int>()

        suspend fun testHost(
            host: String, title: String, workId: Long,
            plan: RecipePlan, recipe: WireRecipe, t0: Long,
        ) {
            tested++
            testedHosts += host.lowercase()
            hostTestCount[host.lowercase()] = (hostTestCount[host.lowercase()] ?: 0) + 1
            emit(hostLine(host, title, workId,
                recipeRelease[RecipePlan.recipeIdentityKey(recipe)]
                    ?: plan.releaseId ?: workId, recipe, plan))
            val single = plan.copy(recipes = listOf(recipe))
            synchronized(legLines) { legLines.clear() }
            val stream = runner.mintForPlay(
                single, perRecipeTimeoutMs = cfg.timeoutMs,
            )
            emit(mintLine("STREAM", host, stream, System.currentTimeMillis() - t0))
            if (cfg.probeDepth != "mint") {
                synchronized(legLines) { legLines.toList() }
                    .forEach { emit("STREAM $it") }
            }
            if (cfg.probeDepth == "deep" &&
                stream is RecipeRunner.MintAttempt.Minted
            ) {
                if (cfg.playProbe) emit(playProbeLine(host, stream.minted))
                if (cfg.downloadBytes > 0) {
                    emit(downloadBytesLine(host, stream.minted))
                }
            }
            synchronized(legLines) { legLines.clear() }
            val download = runner.mintForDownload(
                single, recipe.protocol,
                perRecipeTimeoutMs = cfg.timeoutMs,
            )
            emit(mintLine("DOWNLOAD", host, download, System.currentTimeMillis() - t0))
            if (cfg.probeDepth != "mint") {
                synchronized(legLines) { legLines.toList() }
                    .forEach { emit("DOWNLOAD $it") }
            }
            if (cfg.probeDepth == "deep" && cfg.downloadBytes > 0 &&
                download is RecipeRunner.MintAttempt.Minted
            ) {
                emit(downloadBytesLine(host, download.minted))
            }
            val counts = perHost.getOrPut(host.lowercase()) { intArrayOf(0, 0) }
            if (stream is RecipeRunner.MintAttempt.Minted) counts[0]++ else counts[1]++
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
        suspend fun fetchReleaseDeep(releaseId: Int): RecipePlan? {
            var merged: RecipePlan? = null
            val seenKeys = LinkedHashSet<String>()
            val excludeIds = LinkedHashSet<String>()
            val bands = LinkedHashSet<String?>()
            bands += null
            var bandIndex = 0
            while (bandIndex < bands.size) {
                val band = bands.elementAt(bandIndex++)
                var waves = 0
                while (waves < MAX_WAVES_PER_BAND) {
                    waves++
                    planCalls++
                    val result = runCatching {
                        catalog.playV2(
                            releaseId, legacyReleaseId = false,
                            quality = band,
                            excludeRecipeIds = excludeIds.toList(),
                            batchLimit = WAVE_BATCH_LIMIT,
                        )
                    }.getOrNull() ?: break
                    result.tiers.forEach { tier ->
                        tier.band?.takeIf { it.isNotBlank() }?.let { bands += it }
                    }
                    val next = result.recipePlan() ?: break
                    val fresh = next.recipes.filter {
                        RecipePlan.recipeIdentityKey(it) !in seenKeys
                    }
                    if (fresh.isEmpty()) break
                    fresh.forEach {
                        seenKeys += RecipePlan.recipeIdentityKey(it)
                        it.recipeId?.takeIf { id -> id.isNotBlank() }
                            ?.let { id -> excludeIds += id }
                        recipeRelease[RecipePlan.recipeIdentityKey(it)] =
                            releaseId.toLong()
                    }
                    merged = merged?.mergedWith(next.copy(recipes = fresh))
                        ?: next.copy(recipes = fresh)
                    val hosts = merged.recipes
                        .map { (it.host ?: "unknown").lowercase() }.toSet()
                    if (expected.isNotEmpty() && hosts.containsAll(expected)) {
                        return merged
                    }
                    if (next.hasMoreRecipes == false) break
                    val total = next.totalRecipes
                    if (total != null && total > 0 && seenKeys.size >= total) break
                }
            }
            return merged?.takeIf { it.recipes.isNotEmpty() }
        }

        suspend fun planFor(workId: Long): RecipePlan? {
            if (planCache.containsKey(workId)) return planCache[workId]
            scanned++
            val detail = runCatching { catalog.getWorkDetailV2(workId) }.getOrNull()
            // Spread releases: distinct season/episode/resolution
            // first (series first-8 are same-host episodes), cap 24.
            val releases = detail?.releases.orEmpty()
                .filter { it.id > 0 }.distinctBy { it.id }
            val spread = releases.distinctBy {
                Triple(it.season, it.episode, it.resolution)
            } + releases
            val releaseIds = spread.map { it.id }.distinct()
                .take(MAX_RELEASES_PER_TITLE)
            var plan: RecipePlan? = null
            var tried = 0
            for (releaseId in releaseIds) {
                tried++
                val next = fetchReleaseDeep(releaseId)
                if (next != null) {
                    plan = plan?.mergedWith(next) ?: next
                    val hosts = plan.recipes
                        .map { (it.host ?: "unknown").lowercase() }.toSet()
                    if (expected.isNotEmpty() && hosts.containsAll(expected)) break
                }
            }
            plan = plan?.takeIf { it.recipes.isNotEmpty() }
            planDiag[workId] = "detail=${detail != null} releases=${releases.size} " +
                "playTried=$tried planCalls=$planCalls recipes=${plan?.recipes?.size ?: 0} " +
                "hosts=${plan?.recipes?.map { (it.host ?: "unknown").lowercase() }?.distinct().orEmpty()}"
            planCache[workId] = plan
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
            for (host in expected) {
                if (host in testedHosts) continue
                for (seed in seedsByHost[host].orEmpty()) {
                    if (host in testedHosts) break
                    val plan = when {
                        seed.releaseId > 0 && seed.releaseId <= Int.MAX_VALUE ->
                            fetchReleaseDeep(seed.releaseId.toInt())
                        seed.workId > 0 -> planFor(seed.workId)
                        else -> null
                    }
                    plan?.recipes?.forEach {
                        seenHosts += (it.host ?: "unknown").lowercase()
                    }
                    val recipe = plan?.recipes?.firstOrNull {
                        (it.host ?: "").lowercase() == host
                    }
                    if (plan == null || recipe == null) {
                        emit("HOST_SEED host=$host work=${seed.workId} " +
                            "release=${seed.releaseId} result=no_recipe_for_host")
                        continue
                    }
                    emit("HOST_COVERAGE host=$host title=${seed.title.take(60)} " +
                        "work=${seed.workId} source=seed")
                    testHost(host, seed.title.ifBlank { "seed" },
                        seed.workId, plan, recipe, System.currentTimeMillis())
                }
            }
            var poolIndex = 0
            while (!testedHosts.containsAll(expected) && scanned < MAX_SCAN_TITLES) {
                if (poolIndex >= pool.size) {
                    if (browseExhausted) break
                    val before = posts.size
                    refillPool(posts.size + 500)
                    if (posts.size == before) break
                    pool = posts.entries
                        .filter { it.key !in planCache }
                        .shuffled(Random(started + pages))
                    poolIndex = 0
                    emit("titlesPoolRefill=${pool.size} browsePages=$pages scanned=$scanned")
                    continue
                }
                val (workId, post) = pool[poolIndex++]
                if (planCache.containsKey(workId)) continue
                val plan = planFor(workId) ?: continue
                val byHost = plan.recipes.groupBy { (it.host ?: "unknown").lowercase() }
                for (host in expected) {
                    if (host in testedHosts) continue
                    val recipe = byHost[host]?.firstOrNull() ?: continue
                    emit("HOST_COVERAGE host=$host title=${post.title.take(60)} work=$workId")
                    testHost(host, post.title, workId, plan, recipe,
                        System.currentTimeMillis())
                }
            }
            emit(
                "HOST_COVERAGE_DONE tested=${expected.count { it in testedHosts }}" +
                    "/${expected.size} scannedTitles=$scanned planCalls=$planCalls " +
                    "browsePages=$pages browseExhausted=$browseExhausted",
            )
        }
        // Phase 2: random-title depth (all hosts in each plan).
        for ((workId, post) in pool.take(totalTitles.coerceIn(1, 200))) {
            val title = post.title
            val t0 = System.currentTimeMillis()
            val plan = planFor(workId)
            if (plan == null) {
                emit("TITLE id=$workId name=${title.take(60)} plan=NONE " +
                    "${planDiag[workId].orEmpty()} ms=${System.currentTimeMillis() - t0}")
                continue
            }
            val byHost = plan.recipes.groupBy { it.host ?: "unknown" }
                .filterKeys {
                    cfg.hostFilter.isEmpty() || it.lowercase() in cfg.hostFilter
                }
            for ((host, recipes) in byHost) {
                // Depth cap: one winner host must not eat the run
                // (90c46dd: 38/38 streamhg). Max 3 tests per host.
                if ((hostTestCount[host.lowercase()] ?: 0) >= MAX_TESTS_PER_HOST) continue
                testHost(host, title, workId, plan, recipes.first(), t0)
            }
        }
        val missed = expected.filter { it !in testedHosts }
        emit("SUMMARY testedHostTitles=$tested scannedTitles=$scanned elapsedMs=${System.currentTimeMillis() - started}")
        emit("HOSTS_EXPECTED=${expected.size} hosts=$expected")
        emit("HOSTS_SEEN=${seenHosts.size} hosts=${seenHosts.sorted()}")
        emit("HOSTS_TESTED=${testedHosts.size} hosts=${testedHosts.sorted()}")
        emit("HOSTS_MISSED=${missed.size} hosts=$missed")
        missed.forEach {
            emit("HOST $it MISSED reason=no_recipe_in_deep_scan " +
                "scannedTitles=$scanned planCalls=$planCalls browseExhausted=$browseExhausted")
        }
        val extra = testedHosts.filter { expected.isNotEmpty() && it !in expected }
        if (extra.isNotEmpty()) emit("HOSTS_EXTRA=${extra.size} hosts=$extra")
        perHost.forEach { (host, c) -> emit("HOST $host streamPass=${c[0]} streamFail=${c[1]}") }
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
    ): String = when (attempt) {
        is RecipeRunner.MintAttempt.Minted -> {
            val m = attempt.minted
            val uri = runCatching { URI(m.fileUrl) }.getOrNull()
            val ext = uri?.path?.substringAfterLast('.', "")?.take(8)
            "$kind $host PASS ms=$elapsedMs band=${m.band} protocol=${m.recipe.protocol} " +
                "fileHost=${uri?.host} ext=$ext range=${m.rangeSupported} " +
                "totalBytes=${m.probeTotalBytes} audioBind=${m.audioUrl != null} " +
                "subtitleBind=${m.subtitleUrl != null} headerNames=${m.headers.keys.sorted()} " +
                "cookieNames=${cookieNames(m.headers)} ttlSec=${m.effectiveTtlSeconds()}"
        }
        is RecipeRunner.MintAttempt.AllFailed -> {
            val f = attempt.failures.firstOrNull()?.failure
            "$kind $host FAIL ms=$elapsedMs class=${failureClass(f)} " +
                "error=${f?.errorClass} step=${f?.failedStep} http=${f?.httpStatus} " +
                "mintedOk=${f?.mintedOk} headerNames=${f?.headerNames} " +
                "failures=${attempt.failures.size}"
        }
    }

    private fun cookieNames(headers: Map<String, String>): List<String> =
        headers.entries.firstOrNull { it.key.equals("Cookie", true) }
            ?.value?.split(';')?.map { it.substringBefore('=').trim() }
            ?.filter { it.isNotEmpty() }.orEmpty()


    /** Extractor play probe: tracks/codecs/duration without UI.
     *  First-frame/beacon need real player; this proves container
     *  opens + track shape on this device/network. */
    private suspend fun playProbeLine(
        host: String,
        minted: com.raddstream.app.player.recipe.MintedRecipe,
    ): String = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val result = withTimeoutOrNull(cfg.timeoutMs) {
            runCatching {
                val extractor = android.media.MediaExtractor()
                try {
                    extractor.setDataSource(minted.fileUrl, minted.headers)
                    val tracks = (0 until extractor.trackCount).map { i ->
                        val format = extractor.getTrackFormat(i)
                        format.getString(android.media.MediaFormat.KEY_MIME) ?: "?"
                    }
                    "tracks=${tracks.size} codecs=$tracks"
                } finally {
                    extractor.release()
                }
            }.getOrElse { "FAIL ${it.javaClass.simpleName}" }
        } ?: "FAIL timeout"
        "PLAYPROBE $host ms=${System.currentTimeMillis() - t0} $result"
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
        try {
            while (hops < 6) {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = cfg.timeoutMs.toInt()
                conn.readTimeout = cfg.timeoutMs.toInt()
                minted.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                conn.setRequestProperty(
                    "Range", "bytes=0-" + (cfg.downloadBytes - 1),
                )
                status = conn.responseCode
                if (status in 300..399) {
                    val location = conn.getHeaderField("Location") ?: break
                    url = URL(URL(url), location).toString()
                    hops++
                    conn.disconnect()
                    continue
                }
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
            error = e.javaClass.simpleName
        }
        "DLBYTES $host ms=${System.currentTimeMillis() - t0} status=$status " +
            "hops=$hops bytes=$bytes error=$error"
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
        const val MAX_SCAN_TITLES = 2000
        const val MAX_RELEASES_PER_TITLE = 24
        const val MAX_WAVES_PER_BAND = 10
        const val WAVE_BATCH_LIMIT = 6
        const val MAX_TESTS_PER_HOST = 3
    }

}
