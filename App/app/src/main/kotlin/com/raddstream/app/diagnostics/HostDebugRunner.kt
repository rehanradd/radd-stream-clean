package com.raddstream.app.diagnostics

import com.raddstream.app.brand.Brand
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipeErrorClass
import com.raddstream.app.player.recipe.RecipeFailure
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.repository.CatalogRepository
import java.net.URI
import kotlin.random.Random

/**
 * Host Debug raw runner (owner order 31 Dec 2026): per host, random
 * real titles, mint stream + download in-app through the SAME
 * RecipeRunner play/download use, log everything classifiable.
 * No signed URLs, no header/cookie values, names only.
 * Hosts/domains come from backend recipe data only.
 */
class HostDebugRunner(
    private val catalog: CatalogRepository,
    private val runner: RecipeRunner = RecipeRunner(),
) {
    suspend fun run(
        totalTitles: Int = 100,
        onLine: (String) -> Unit,
    ): String {
        val log = StringBuilder()
        fun emit(line: String) { log.appendLine(line); onLine(line) }
        val started = System.currentTimeMillis()
        emit("RADD HOST DEBUG REPORT")
        emit("app=${Brand.versionName} code=${Brand.versionCode} commit=${Brand.buildCommit}")
        emit("startedMs=$started targetTitles=${totalTitles.coerceIn(1, 200)}")
        // Random real titles: shuffle browse pages, dedupe.
        val posts = LinkedHashMap<Int, String>()
        var cursor: String? = null
        var pages = 0
        while (posts.size < totalTitles * 2 && pages < 8) {
            val page = catalog.browseWorksV2(limit = 50, cursor = cursor) ?: break
            page.posts.forEach { posts[it.id] = it.title }
            cursor = page.nextCursor ?: break
            pages++
        }
        val titles = posts.entries.shuffled(Random(started)).take(totalTitles)
        emit("titlesPicked=${titles.size} browsePages=$pages")
        val perHost = LinkedHashMap<String, IntArray>() // pass, fail
        var tested = 0
        for ((postId, title) in titles) {
            // Legacy release id = post id door Detail also uses.
            val releaseIds = listOf(postId)
            for (releaseId in releaseIds.take(2)) {
                val t0 = System.currentTimeMillis()
                val result = runCatching { catalog.playV2(releaseId) }.getOrNull()
                val plan = result?.recipePlan()
                if (plan == null || plan.recipes.isEmpty()) {
                    emit("TITLE id=$postId release=$releaseId name=${title.take(60)} plan=NONE ms=${System.currentTimeMillis() - t0}")
                    continue
                }
                // One recipe per host in this plan, isolated mint.
                val byHost = plan.recipes.groupBy { it.host ?: "unknown" }
                for ((host, recipes) in byHost) {
                    tested++
                    val recipe = recipes.first()
                    emit(hostLine(host, title, postId, releaseId, recipe, plan))
                    val single = plan.copy(recipes = listOf(recipe))
                    val stream = runner.mintForPlay(single)
                    emit(mintLine("STREAM", host, stream, System.currentTimeMillis() - t0))
                    val download = runner.mintForDownload(single, recipe.protocol)
                    emit(mintLine("DOWNLOAD", host, download, System.currentTimeMillis() - t0))
                    val counts = perHost.getOrPut(host) { intArrayOf(0, 0) }
                    if (stream is RecipeRunner.MintAttempt.Minted) counts[0]++ else counts[1]++
                }
            }
        }
        emit("SUMMARY testedHostTitles=$tested elapsedMs=${System.currentTimeMillis() - started}")
        perHost.forEach { (host, c) -> emit("HOST $host streamPass=${c[0]} streamFail=${c[1]}") }
        return log.toString()
    }

    private fun hostLine(
        host: String, title: String, postId: Int, releaseId: Int,
        recipe: WireRecipe, plan: RecipePlan,
    ): String {
        val steps = recipe.steps.joinToString(",") { s ->
            "${s.step}:${s.type ?: "?"}${s.out?.let { "->$it" } ?: ""}"
        }
        val decoders = recipe.steps.mapNotNull { it.encoding }
            .distinct().joinToString(",")
        return "HOST $host title=${title.take(60)} post=$postId release=$releaseId " +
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
}
