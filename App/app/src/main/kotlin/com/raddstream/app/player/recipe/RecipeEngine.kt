package com.raddstream.app.player.recipe

import com.raddstream.app.brand.Brand
import com.raddstream.app.http.CookieSessionStore
import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.network.models.WireRecipe
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Hybrid recipe engine (spec `hybrid-recipe-wire-spec-20261210.md` §1).
 *
 * Generic only: fetch a URL, follow redirects, extract a pattern, send
 * headers, wait. It knows no host names, no per-site logic, no secrets.
 * Step URLs and extracted values are never logged — a bridge URL can
 * carry a token, and the minted file URL is never written anywhere.
 *
 * The transport is injected so unit tests run the whole engine against a
 * fake that answers canned responses, with no network and no Android.
 */

/** One request the engine makes. */
data class RecipeHttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    /** Form fields for a POST (already ${var}-substituted by the engine). */
    val formFields: Map<String, String>? = null,
    /**
     * 3864: JSON body for a POST (already substituted, parsed and
     * re-serialised by the engine — see [RecipeEngine]). Mutually
     * exclusive with [formFields]; sent as application/json.
     */
    val jsonBody: String? = null,
    /** Raw body for unknown/text/xml content types (play-first). */
    val rawBody: String? = null,
    val rawContentType: String? = null,
    /** Cap for this response body; null = the bridge-page cap.
     *  Probes pass a small cap: a Range probe that the CDN answers
     *  200 (Range ignored) must not read 2 MiB before it can crown
     *  the winner (Stranger Things S1E1: mint+probe burned the
     *  whole per-recipe budget on slow networks, download retries
     *  eventually won, streaming gave up). */
    val maxBodyBytes: Int? = null,
    /** Lane B: probe verdict early exit. A progressive-media
     *  verdict needs only head bytes; reading the whole 64 KiB
     *  Range body before crowning taxed slow links ~1 s, then
     *  the player re-fetched the same bytes. When set, a
     *  non-manifest body stops at this many bytes; a manifest
     *  (#EXTM3U / <MPD) still reads to [maxBodyBytes] because
     *  its variant/audio/subtitle legs live in the body. */
    val earlyExitBytes: Int? = null,
    /** Debug host truth: recipe host name for diagnostics stamping
     *  only; never sent on the wire, never logged as a URL. */
    val diagnosticsHost: String? = null,
)

/** One response the engine saw. Bodies are capped (see [MAX_BODY_BYTES]). */
data class RecipeHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: String,
    /** Exact response bytes before UTF-8 decoding. Binary media
     *  head bytes are only safe for the player cache in this
     *  form — the decoded [body] corrupts them. Empty in fakes
     *  that only model text. */
    val bodyBytes: ByteArray = ByteArray(0),
) {
    /** Case-insensitive single header value, or null. */
    fun header(name: String): String? {
        for ((key, values) in headers) {
            if (key.equals(name, ignoreCase = true)) return values.firstOrNull()
        }
        return null
    }
}

/** The one thing the engine needs from the network. */
interface RecipeTransport {
    suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse
}

/**
 * The real transport: OkHttp with redirects OFF — the engine follows
 * them itself (up to [MAX_REDIRECTS]) only when the step asks, so a
 * `follow_redirects: false` step sees the 3xx response itself for
 * extraction instead of the redirect target.
 */
class OkHttpRecipeTransport(
    private val client: OkHttpClient = defaultClient(),
    private val cookieSession: com.raddstream.app.http.CookieSessionStore =
        com.raddstream.app.http.CookieSessionStore.shared,
) : RecipeTransport {

    override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
        val builder = Request.Builder().url(request.url)
        request.diagnosticsHost?.takeIf { it.isNotBlank() }?.let {
            builder.tag(
                com.raddstream.app.network.DiagnosticsHostTag::class.java,
                com.raddstream.app.network.DiagnosticsHostTag(it),
            )
        }
        // One UA truth: mint and Media3 playback send the same Brand UA
        // unless the recipe explicitly names its own. The old transport
        // silently sent OkHttp's default UA while playback sent Brand's —
        // a needless variable on Referer/UA-bound hosts (Bandaa).
        val removedHeaders = HttpHeaders.removedNames(request.headers)
        // A removed User-Agent stays removed: empty stops
        // Bridge refilling OkHttp's UA, the guard strips it.
        // Before, Brand UA rode anyway and the mint presented
        // an identity the backend had proved wrong.
        if ("user-agent" in removedHeaders) {
            builder.header("User-Agent", "")
        } else {
            builder.header("User-Agent", Brand.userAgent)
        }
        val cleanHeaders = HttpHeaders.sanitize(request.headers)
        for ((name, value) in cleanHeaders) {
            builder.header(name, value)
        }
        // Internal markers (guard-consumed, never on the wire):
        // explicit Cookie wins over the jar, removed Cookie
        // suppresses the jar Bridge would refill from.
        for ((name, value) in com.raddstream.app.http
            .wireMarkerHeaders(request.headers)) {
            builder.header(name, value)
        }
        // Team B 24 Dec cookie carry: a bridge that sets a session
        // cookie expects it on the next mint step, the probe and
        // the media file. Recipe headers may never carry Cookie
        // (secret allowlist), so the device session is the carry:
        // inject for this host, harvest every response below.
        // Player/downloader already inject from the same store.
        if (!HttpHeaders.hasCookie(cleanHeaders) &&
            "cookie" !in removedHeaders &&
            !HttpHeaders.isLoopbackUrl(request.url)
        ) {
            cookieSession.cookiesFor(request.url)?.let {
                builder.header("Cookie", it)
            }
        }
        val body = when {
            request.jsonBody != null -> request.jsonBody.toRequestBody(
                "application/json; charset=utf-8".toMediaType(),
            )
            request.rawBody != null -> request.rawBody.toRequestBody(
                (request.rawContentType ?: "text/plain; charset=utf-8").toMediaType(),
            )
            else -> request.formFields?.let { fields ->
                FormBody.Builder().apply {
                    for ((k, v) in fields) add(k, v)
                }.build()
            }
        }
        when (request.method.uppercase()) {
            "HEAD" -> builder.head()
            "POST" -> builder.post(body ?: FormBody.Builder().build())
            "PUT" -> builder.put(body ?: FormBody.Builder().build())
            "PATCH" -> builder.patch(body ?: FormBody.Builder().build())
            "DELETE" -> if (body != null) builder.delete(body) else builder.delete()
            "OPTIONS" -> builder.method("OPTIONS", body)
            else -> builder.get()
        }
        val built = builder.build()
        // Header NAMES on the wire request, for timeout truth:
        // names only, and Cookie appears only when the session
        // jar really supplied one above — never invented.
        val sentHeaderNames = built.headers.names().toList()
        val call = client.newCall(built)
        // Async enqueue, never blocking execute(): Detail/Player mint from
        // viewModelScope (Main). A blocking execute froze the UI for the
        // whole mint and could ANR/crash Play (Poison). Cancellation now
        // cancels the socket too.
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    cont.resumeWithException(
                        when (e) {
                            is SocketTimeoutException ->
                                RecipeTimeoutException(e, sentHeaderNames)
                            else -> RecipeNetworkException(e, sentHeaderNames)
                        },
                    )
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use { res ->
                            runCatching {
                                val setCookie = res.headers("Set-Cookie")
                                if (setCookie.isNotEmpty()) {
                                    cookieSession.storeFromSetCookie(
                                        request.url, setCookie,
                                    )
                                }
                            }
                            val rawBytes = readCapped(
                                res, request.maxBodyBytes, request.earlyExitBytes,
                            )
                            RecipeHttpResponse(
                                status = res.code,
                                headers = res.headers.toMultimap(),
                                body = rawBytes.toString(Charsets.UTF_8),
                                bodyBytes = rawBytes,
                            )
                        }
                        if (cont.isActive) cont.resume(result)
                    } catch (e: CancellationException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: SocketTimeoutException) {
                        if (cont.isActive) cont.resumeWithException(
                            RecipeTimeoutException(e, sentHeaderNames))
                    } catch (e: IOException) {
                        if (cont.isActive) cont.resumeWithException(
                            RecipeNetworkException(e, sentHeaderNames))
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(
                            RecipeNetworkException(IOException(e), sentHeaderNames))
                    }
                }
            })
        }
    }

    /** Stream-read only the cap; a probe of a media file must
     *  not download it whole, and a progressive probe verdict
     *  stops at head bytes (see [RecipeHttpRequest.earlyExitBytes]). */
    private fun readCapped(
        response: Response,
        maxBodyBytes: Int? = null,
        earlyExitBytes: Int? = null,
    ): ByteArray {
        val stream = response.body?.byteStream() ?: return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        val maxCap = (maxBodyBytes ?: MAX_BODY_BYTES).coerceAtLeast(1)
        var cap = maxCap
        while (out.size() < cap) {
            val read = stream.read(buffer, 0, minOf(buffer.size, cap - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
            if (earlyExitBytes != null && cap == maxCap && out.size() >= 64) {
                cap = probeReadCapBytes(out.toByteArray(), maxCap, earlyExitBytes)
            }
        }
        return out.toByteArray()
    }

    companion object {
        /** A bridge page is HTML; a body past this is a file, not a page. */
        const val MAX_BODY_BYTES: Int = 2 * 1024 * 1024

        /** Lane B: ONE shared client on the player's pool +
         *  dispatcher (see MediaHttpDataSource.recipeClient) —
         *  a fresh client per runner threw away every probe
         *  connection and paid DNS+TCP+TLS again at prepare. */
        fun defaultClient(): OkHttpClient =
            com.raddstream.app.http.MediaHttpDataSource.recipeClient()
    }
}

/**
 * Lane B probe read cap: manifest bodies read to [maxBodyBytes]
 * (their legs live in the body); every other probe body stops
 * at [earlyExitBytes] head bytes — the verdict (media / HTML /
 * empty) is already known there. No early exit asked = full cap.
 */
internal fun probeReadCapBytes(
    prefix: ByteArray,
    maxBodyBytes: Int,
    earlyExitBytes: Int?,
): Int {
    val early = earlyExitBytes?.takeIf { it > 0 } ?: return maxBodyBytes
    val head = prefix.take(64).toByteArray()
        .toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    val manifest = head.startsWith("#EXTM3U") ||
        head.contains("<MPD", ignoreCase = true)
    return if (manifest) maxBodyBytes else minOf(early, maxBodyBytes)
}

/**
 * Thrown by a transport when the request times out.
 * [headerNames] are the request header names actually sent
 * (names only) so debug can prove Referer/Origin/Cookie
 * presence on the timed-out request.
 */
class RecipeTimeoutException(
    cause: Throwable,
    val headerNames: List<String> = emptyList(),
) : IOException(cause)

/** Thrown by a transport on a DNS/TLS/connection failure. */
class RecipeNetworkException(
    cause: Throwable,
    val headerNames: List<String> = emptyList(),
) : IOException(cause)

/** One step's captured output, for later `extract` steps to read. */
private data class StepOutput(
    val body: String,
    val headers: Map<String, List<String>>,
    val status: Int = 0,
    val url: String? = null,
)

/**
 * Exact `${band}` seed for one mint. Server truth first:
 * band_map[category], then the matching quality option's
 * mint_band/exact_band/exact height, then the recipe's own
 * mint_band/exact_band. The user category (480p) is NEVER seeded
 * when an exact tier (540p) is proven — gd 404s on the category.
 * Only a plain `NNNp` label is ever seeded (no URL injection).
 * Pure, so a unit test pins the 480 -> 540 mapping.
 */
/**
 * Selected-band clamp (v90 quality drift): a mint asked for one
 * category must never seed the next category up. The seed search
 * below falls through to the recipe top mint/exact/bandSeed/band
 * when no proven tier or band_map answers, so a free/manual 720p
 * pick on a 1080p-top copy seeded 1080p, minted.band labelled the
 * load 1080p, staging locked that winner, and the free ABR cap
 * then excluded the sole 1080p variant -- black stall, watchdog
 * re-minting the same drifted band. Same-category exact tiers
 * still seed (540p for 480p, 768/800p for 720p, 1040p for
 * 1080p); above-category truth seeds the wanted category and
 * fails honestly / falls to the next copy instead of silently
 * changing the selected quality. Unbanded mints keep the top
 * seed, and a sole above-ceiling Auto candidate races at its
 * truth band, so neither is touched here.
 */
internal fun mintBandFor(recipe: WireRecipe, wanted: String?): String? {
    val seed = mintBandSeed(recipe, wanted) ?: return null
    val wantedHeight = com.raddstream.app.data.QualityCategory.heightOf(wanted)
        ?: return seed
    val seedHeight = com.raddstream.app.data.QualityCategory.heightOf(seed)
        ?: return seed
    val ceiling = when {
        wantedHeight <= 600 -> 600
        wantedHeight <= 900 -> 900
        wantedHeight <= 1260 -> 1260
        wantedHeight <= 1800 -> 1800
        else -> 4320
    }
    return if (seedHeight > ceiling) {
        com.raddstream.app.data.QualityCategory.labelOf(wanted) ?: wanted
    } else {
        seed
    }
}

private fun mintBandSeed(recipe: WireRecipe, wanted: String?): String? {
    fun clean(raw: String?): String? {
        val text = raw?.trim()?.lowercase().orEmpty()
        if (text.isEmpty()) return null
        when (text) {
            "sd" -> return "480p"
            "hd" -> return "720p"
            "fhd", "fullhd", "full hd", "full-hd" -> return "1080p"
            "4k", "uhd", "ultra hd", "ultra-hd" -> return "2160p"
            "qhd", "2k" -> return "1440p"
        }
        if (text.matches(Regex("""\d{3,4}"""))) return "${text}p"
        // "720p", "720p hindi", "hd 720p" — whole-string shapes only,
        // so "540p&x=1" / "../../etc" can never seed into a URL.
        val m = Regex("""^(?:hd |fhd |sd )?(\d{3,4})p(?: [a-z ]+)?$""").matchEntire(text)
            ?: return null
        return "${m.groupValues[1]}p"
    }
    fun categoryOf(raw: String?): String? =
        com.raddstream.app.data.QualityCategory.labelOf(raw)
    val wantedClean = clean(wanted)
    // APK4414: a seed above the wanted category (720 label, 1080
    // truth) must not win while a lower proven tier exists — that
    // re-minted the black 1080 file on every quality tap. Sole
    // above-band truth still seeds (honest label downstream).
    fun categoryCeiling(height: Int): Int = when {
        height <= 600 -> 600
        height <= 900 -> 900
        height <= 1260 -> 1260
        height <= 1800 -> 1800
        else -> 4320
    }
    // Vidara exact-band (31 Dec 2026): a proven tier's truth height
    // is exact-first, never max() — band/mint 1080p with
    // exact_band 720p is a 720 tier, and treating it as 1080 hid
    // the lower proven tier from seedAboveWanted below. Same order
    // as coversBand truthCategory; the seed RETURN order further
    // down stays mint-first (the token the host expects in the URL).
    fun provenTierHeights(): List<Int> =
        recipe.qualityOptions.orEmpty()
            .filter { it.seedOnly != true && it.qualityTruth != "seed_unproven" }
            .mapNotNull { opt ->
                (opt.exactHeight ?: opt.height)?.takeIf { it > 0 }
                    ?: clean(opt.exactBand)?.removeSuffix("p")?.toIntOrNull()
                    ?: clean(opt.mintBand)?.removeSuffix("p")?.toIntOrNull()
                    ?: clean(opt.band)?.removeSuffix("p")?.toIntOrNull()
            } + recipe.bandMap.orEmpty().values.mapNotNull {
                clean(it)?.removeSuffix("p")?.toIntOrNull()
            }
    fun seedAboveWanted(seed: String?): Boolean {
        val wantedHeight = wantedClean?.removeSuffix("p")?.toIntOrNull()
            ?: return false
        val seedHeight = clean(seed)?.removeSuffix("p")?.toIntOrNull()
            ?: return false
        return seedHeight > categoryCeiling(wantedHeight) &&
            provenTierHeights().any { it <= categoryCeiling(wantedHeight) }
    }
    if (wantedClean != null) {
        val map = recipe.bandMap.orEmpty()
        for (key in listOf(wantedClean, wantedClean.removeSuffix("p"))) {
            clean(map[key] ?: map.entries.firstOrNull {
                it.key.trim().lowercase() == key
            }?.value)?.takeIf { !seedAboveWanted(it) }?.let { return it }
        }
        // Category-equivalent band_map key (540p tier for a 480p
        // want, no quality_options): without this the recipe top
        // mintBand 1080 seeded manual 480 black.
        map.entries.firstOrNull {
            categoryOf(it.key) == categoryOf(wantedClean)
        }?.value?.let { clean(it) }
            ?.takeIf { !seedAboveWanted(it) }?.let { return it }
        fun optionTruthHeight(
            opt: com.raddstream.app.network.models.WireQualityOption,
        ): Int? = (opt.exactHeight ?: opt.height)?.takeIf { it > 0 }
            ?: clean(opt.exactBand)?.removeSuffix("p")?.toIntOrNull()
            ?: clean(opt.mintBand)?.removeSuffix("p")?.toIntOrNull()
            ?: clean(opt.band)?.removeSuffix("p")?.toIntOrNull()
        val matching = recipe.qualityOptions.orEmpty().filter { opt ->
            clean(opt.band) == wantedClean ||
                clean(opt.qualityCategory) == wantedClean ||
                categoryOf(opt.exactBand) == wantedClean ||
                categoryOf(opt.mintBand) == wantedClean ||
                com.raddstream.app.data.QualityCategory.labelForHeight(
                    opt.exactHeight ?: opt.height ?: 0,
                ) == wantedClean
        }
        // Truth-category match first; a label-only match whose
        // truth is above wanted yields to the nearest lower tier.
        val option = matching.firstOrNull { opt ->
            com.raddstream.app.data.QualityCategory.labelForHeight(
                optionTruthHeight(opt) ?: 0,
            ) == categoryOf(wantedClean)
        } ?: matching.firstOrNull { opt ->
            !seedAboveWanted(optionTruthHeight(opt)?.let { "${it}p" })
        }
        if (option != null) {
            clean(option.mintBand)?.takeIf { !seedAboveWanted(it) }
                ?.let { return it }
            clean(option.exactBand)?.takeIf { !seedAboveWanted(it) }
                ?.let { return it }
            (option.exactHeight ?: option.height)?.takeIf { it > 0 }
                ?.takeIf { !seedAboveWanted("${it}p") }
                ?.let { return "${it}p" }
            clean(option.band)?.takeIf { !seedAboveWanted(it) }
                ?.let { return it }
        }
    }
    // Nearest proven tier beats the recipe top band: manual 480p
    // on a 1080/720/540 copy (Stranger vstream, old server seed
    // 1080p, no band_map) seeded t=1080p under a 480p label and
    // black-screened on the 5 MB moov; t=480p 404s on that host.
    // The proven 540p tier is the honest mint. Seed-only options
    // are guesses, not proof, and keep the wanted-rung rule below.
    if (wantedClean != null) {
        val wantedHeight = wantedClean.removeSuffix("p").toIntOrNull()
        val options = recipe.qualityOptions.orEmpty()
        val proven = options.filter {
            it.seedOnly != true && it.qualityTruth != "seed_unproven"
        }
        if (wantedHeight != null && proven.isNotEmpty()) {
            fun optionHeight(
                opt: com.raddstream.app.network.models.WireQualityOption,
            ): Int? =
                (opt.exactHeight ?: opt.height)?.takeIf { it > 0 }
                    ?: clean(opt.exactBand)?.removeSuffix("p")?.toIntOrNull()
                    ?: clean(opt.mintBand)?.removeSuffix("p")?.toIntOrNull()
                    ?: clean(opt.band)?.removeSuffix("p")?.toIntOrNull()
            val ranked = proven.mapNotNull { opt ->
                optionHeight(opt)?.let { opt to it }
            }
            // Chor manual720 (2 Jan 2027): HLS/DASH master, proven
            // tiers straddle the pick ([1080,480] for 720) and the
            // wanted variant is only claimed (seed option). Nearest
            // proven seeded 480 exact: a host token for a tier the
            // master may not carry (stall / download-prepare mint
            // fail), and minted band 480 relabelled the manual pin
            // so the selector floor/ceiling (601..900) never saw
            // the 720 variant. A manifest adapts inside itself:
            // seed the wanted category and let track selection /
            // the saver judge the real variant list. Progressive
            // keeps the honest nearest file tier; no claimed
            // wanted variant keeps 480 (proven-absent stands).
            val manifest = WireRecipe.normalizeProtocol(recipe.protocol)
                ?: WireRecipe.normalizeProtocol(recipe.container)
            val claimedWanted = options.any { opt ->
                categoryOf(opt.band ?: opt.qualityCategory) ==
                    categoryOf(wantedClean)
            } || recipe.bandMap.orEmpty().keys.any {
                categoryOf(it) == categoryOf(wantedClean)
            }
            if ((manifest == "hls" || manifest == "dash") && claimedWanted &&
                ranked.any { it.second > categoryCeiling(wantedHeight) } &&
                ranked.none {
                    categoryOf("${it.second}p") == categoryOf(wantedClean)
                }
            ) return wantedClean
            // Highest tier at/below the wanted category, else the
            // lowest above it: manual 720 on a 1080/540 copy mints
            // 540 (plays, honest minted band) not the black 1080.
            val pick = ranked.filter { it.second <= categoryCeiling(wantedHeight) }
                .maxByOrNull { it.second }
                ?: ranked.minByOrNull { it.second }
            if (pick != null) {
                clean(pick.first.mintBand)?.takeIf { !seedAboveWanted(it) }
                    ?.let { return it }
                clean(pick.first.exactBand)?.takeIf { !seedAboveWanted(it) }
                    ?.let { return it }
                return "${pick.second}p"
            }
        }
    }
    if (wantedClean != null) {
        val wantedHeight = wantedClean.removeSuffix("p").toIntOrNull()
        val mapSeeds = recipe.bandMap.orEmpty().values
            .mapNotNull { clean(it) }
            .mapNotNull { seed ->
                seed.removeSuffix("p").toIntOrNull()?.let { seed to it }
            }
        if (wantedHeight != null && mapSeeds.isNotEmpty()) {
            val pick = mapSeeds.filter { it.second <= categoryCeiling(wantedHeight) }
                .maxByOrNull { it.second }
                ?: mapSeeds.minByOrNull { it.second }
            pick?.let { return it.first }
        }
    }
    clean(recipe.mintBand)?.let { return it }
    clean(recipe.exactBand)?.let { return it }
    // No server exact truth: old behaviour (recipe top band),
    // never the bare user category when options prove a tier.
    if (wantedClean != null) {
        recipe.qualityOptions.orEmpty()
            .firstOrNull { clean(it.band) == wantedClean }
            ?.let { opt ->
                (opt.exactHeight ?: opt.height)?.takeIf { it > 0 }
                    ?.let { return "${it}p" }
            }
    }
    // Dhurandhar 23Dec: gd-family copy (todayfiles/filesunny) can
    // arrive with NO band/quality_options/band_map (no rendition
    // rows yet) while its steps need \. Returning null made
    // mint fail "unbound variable" at step 2 for rank 1+2. Seed the
    // wanted rung itself; host 404s honestly if that tier is absent
    // and silent fallback moves to the next copy.
    // Lane10b root cause: a seed band (seed_unproven / all-seed
    // options) is only a starting guess. Returning it here made
    // every band-seed retry re-mint the same 720p tier, so the
    // 540p/1080p retry never actually asked the host. The wanted
    // retry tier wins over a seed band; proven truth above wins.
    val seedOnly = recipe.bandTruth == "seed_unproven" ||
        recipe.bandTruth == "registry_claimed_unproven" ||
        (recipe.qualityOptions.orEmpty().isNotEmpty() &&
            recipe.qualityOptions.orEmpty().all {
                it.seedOnly == true || it.qualityTruth == "seed_unproven"
            })
    if (wantedClean != null && seedOnly) return wantedClean
    // band_seed is the always-present server seed (mint_band is
    // download-only in census); it beats the top-band label.
    return clean(recipe.bandSeed) ?: clean(recipe.band) ?: wantedClean
}

/**
 * Runs one recipe to a minted `file_url`.
 *
 * @param clock epoch millis, injected so tests pin the mint clock.
 */
class RecipeEngine(
    private val clock: () -> Long = System::currentTimeMillis,
    /** 3864 kill switch (local half): see [RecipeFeatureFlags]. */
    private val flags: RecipeFeatureFlags = RecipeFeatureFlags.DEFAULT,
) {

    /**
     * Execute [recipe] play-first. Incomplete info never kills a
     * copy by itself: missing id/version/ttl, unknown optional
     * steps/fields/formats, unbound safe template vars and missing
     * headers all get defaults/drops/skips (see [WireRecipe.fatalReason]).
     * Secret headers/keys are never sent and unknown ops never
     * execute. Only a copy that truly cannot bind a stream URL
     * fails, so the runner's silent fallback moves to the next copy.
     * Never throws for a recipe failure — only cancellation escapes.
     */
    suspend fun mint(
        recipe: WireRecipe,
        transport: RecipeTransport,
        band: String? = null,
        exactBand: Boolean = false,
        // Optional-provider groups already probe-exhausted by the
        // caller (videst chain): their steps never run, so the
        // next untried provider binds instead of the dead one
        // re-binding on every re-mint. Empty = first mint.
        skipOptionalGroups: Set<Int> = emptySet(),
    ): RecipeOutcome {
        var first = mintOnce(recipe, transport, band,
            skipOptionalGroups = skipOptionalGroups)
        if (first is RecipeOutcome.Minted) return first
        var failure = (first as RecipeOutcome.Failed).failure
        // Step-2 extract transient (todayfiles/gd 31 Dec 2026):
        // served todayfiles steps are mint GET (follow=false) ->
        // extract Location; a 200 countdown/error body has no
        // Location, so step 2 dies extract_failed. Served gd
        // steps are api GET -> extract slug; a 200 error/rate
        // body has no fileslug, same signature. Warm gd minted
        // in the same session, so an early bridge extract miss
        // is transient shape, not a dead copy: one bounded
        // re-walk (countdown seconds when the body names them,
        // capped; else a short pause) before any alt-tier walk.
        // Generic only: step position/out/detail shape, no host
        // name, no domain, no path is read here.
        val countdownSeconds = countdownWaitSeconds(failure.detail)
        val earlyBridgeExtractMiss =
            failure.errorClass == RecipeErrorClass.EXTRACT_FAILED &&
                failure.failedStep in 1..3 &&
                failure.stepOut !in FILE_URL_ALIASES &&
                failure.detail == "pattern found nothing"
        if (countdownSeconds != null || earlyBridgeExtractMiss) {
            val waitMs = countdownSeconds
                ?.let { it.coerceIn(0, 10) * 1_000L } ?: 800L
            if (waitMs > 0) delay(waitMs)
            val retry = mintOnce(recipe, transport, band,
                skipOptionalGroups = skipOptionalGroups)
            if (retry is RecipeOutcome.Minted) return retry
            first = retry
            failure = (retry as RecipeOutcome.Failed).failure
        }
        // No-rendition seed retry (todayfiles/filesunny/streamhg/
        // earnvids/vsembed shape, any host): the recipe arrived with
        // no band truth, we seeded the wanted rung, and that tier
        // 403/404'd or yielded no file. The copy may only carry a
        // different tier — try other safe band seeds before giving
        // up on this copy. Proven band truth is never overridden,
        // and 429 (rate limit) skips the copy at once.
        // Lane10: a server seed option (seed_only) is NOT proven
        // truth, so stream-only copies reach this retry; gd-family
        // tiers are 540/720/1080, so 540p must be in the seed list
        // (it was cut by take(3) before). Tier-absent can also be
        // a plain 400/422, not only 403/404/410.
        // Exact band (manual pick / Auto race candidate / re-mint)
        // with PROVEN band truth: never seed-retry another tier
        // and serve it under this band's label. This copy fails
        // honestly; fallback moves on. A seed-only copy is the
        // opposite case: the band was a guess (tiers body is
        // fetched, never parsed), so a 403/404 on the guess may
        // retry other tiers at/below the wanted height, relabelled
        // honestly by forcedSeedBand. Gating that retry on
        // exactBand alone killed it on every real caller (Auto
        // race, default, re-mint all pass exactBand=true).
        // Tiers extract_failed earns an alt-tier walk even on
        // proven band truth (todayfiles/gd download step-2
        // extract): the tier shape failed, not the band label.
        // Exact-band alts below stay at/below wanted.
        val tiersExtractRetry = tiersExtractAltTierRetry(
            failure, hasTiersStep(recipe), failure.stepOut,
        )
        if (exactBand && hasProvenBandTruth(recipe) &&
            !tiersExtractRetry
        ) return first
        // 409 joins the tier-absent set (31 Dec 2026, todayfiles/
        // gd_mirror play-409 + download step-2 fail): a wrong-tier
        // or stale-session mint answers 409 Conflict, and excluding
        // it made the seed retry terminal on exactly the copies it
        // exists for. Bounded by the alt list + tiers-step guard.
        // Proven band truth still returns above (409 is HTTP, not
        // the tiers extract_failed 934b6db retries on proven).
        val retryable = (failure.errorClass == RecipeErrorClass.HTTP_STATUS &&
            failure.httpStatus in setOf(400, 403, 404, 409, 410, 422)) ||
            failure.errorClass == RecipeErrorClass.EXTRACT_FAILED
        if (!retryable || !referencesBandVar(recipe) ||
            (hasProvenBandTruth(recipe) && !tiersExtractRetry)
        ) {
            return first
        }
        // Tiers gone: no band seed revives a dead tiers step, so
        // do not re-walk the whole bridge once per alt tier.
        // (Only fires where the tiers output is actually read —
        // gd shape; an unread tiers step's failure is skipped
        // upstream and never reaches this gate.)
        // HTTP refusal on the tiers step itself (404/409/...):
        // no alt seed revives it. EXTRACT_FAILED on tiers is
        // excluded on purpose: 934b6db tiersExtractRetry earns
        // that alt-tier walk, and broadening this guard to every
        // failure class would silently kill it.
        if (failure.errorClass == RecipeErrorClass.HTTP_STATUS &&
            failedStepIsTiers(recipe, failure)) {
            return first
        }
        val primary = mintBandFor(recipe, band) ?: "720p"
        val wantedH = com.raddstream.app.data.QualityCategory.heightOf(band)
            ?: primary.removeSuffix("p").toIntOrNull() ?: 720
        // At/below the wanted CATEGORY first (nearest first);
        // above-category only as a last resort on unbanded
        // mints, never under an exact-band label. Category, not
        // the bare wanted height: 540p IS the 480p category tier
        // (mintBandFor maps a proven 480p want to the 540p tier),
        // so an exact 480p seed retry that filtered it<=480
        // never asked the one tier this family carries and died
        // extract_failed step 2. 720p/1080p wants gain no new
        // alt: their ceilings (900/1260) admit no listed tier
        // above the want.
        val ceilingH = when {
            wantedH <= 600 -> 600
            wantedH <= 900 -> 900
            wantedH <= 1260 -> 1260
            wantedH <= 1800 -> 1800
            else -> 4320
        }
        val alts = listOf(720, 540, 480, 1080, 360)
            .filter { "${it}p" != primary }
            .filter { !exactBand || it <= ceilingH }
            .sortedWith(compareBy({ it > ceilingH },
                { kotlin.math.abs(it - wantedH) }, { -it }))
            .map { "${it}p" }
        for (alt in alts.take(4)) {
            // Force the alt seed: mintBandFor falls back to the
            // recipe's own band, and a stream-only seed recipe
            // carries band="720p", so passing alt as the wanted
            // band re-asked 720p on every retry and the 540p/1080p
            // tiers were never tried (CI241 Lane10 x2).
            val outcome = mintOnce(recipe, transport, alt, forcedSeedBand = alt,
                skipOptionalGroups = skipOptionalGroups)
            if (outcome is RecipeOutcome.Minted) return outcome
        }
        return first
    }

    /**
     * Countdown seconds named by a bridge body or by our own
     * failure detail ("countdown wait N"), capped at 30. The
     * tiers/mint answer of this recipe shape carries a
     * countdown field; a mint asked before it elapses answers
     * 200 with no Location. Generic field names only.
     */
    private fun countdownWaitSeconds(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val detail = Regex("""countdown wait (\d{1,3})""")
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (detail != null) return detail.coerceAtMost(30)
        return Regex(
            """"(?:countdown|wait|retry_after|retryAfter)"\s*:\s*(\d{1,3})""",
        ).find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?.coerceAtMost(30)
    }

    /** Recipe walks a tiers step / binds a tier from one. */
    private fun hasTiersStep(recipe: WireRecipe): Boolean =
        recipe.steps.orEmpty().filterNotNull().any { step ->
            step.out?.trim()?.lowercase() in setOf("tiers", "tier") ||
                step.from?.trim()?.lowercase()
                    ?.substringBefore('.') == "tiers"
        }

    private fun referencesBandVar(recipe: WireRecipe): Boolean {
        val names = setOf("band", "quality", "height", "resolution", "tier", "quality_height")
        return recipe.steps.orEmpty().filterNotNull().any { step ->
            listOfNotNull(step.url, step.body, step.value).any { template ->
                VAR_PATTERN.findAll(template).any { m ->
                    (m.groupValues[1].ifEmpty { m.groupValues[3] }) in names
                }
            } || step.fields.orEmpty().values.any { template ->
                template != null && VAR_PATTERN.findAll(template).any { m ->
                    (m.groupValues[1].ifEmpty { m.groupValues[3] }) in names
                }
            }
        }
    }

    /** True when [failure] died on the step binding `out="tiers"`.
     *  failedStep indexes the dispatch-expanded step list mintOnce
     *  ran, so expand the same way before looking it up. */
    private fun failedStepIsTiers(
        recipe: WireRecipe,
        failure: RecipeFailure,
    ): Boolean {
        if (failure.failedStep < 1) return false
        val steps = expandDispatch(recipe.normalized().steps)
        return steps.getOrNull(failure.failedStep - 1)
            ?.out?.trim() == "tiers"
    }

    /**
     * Proven band truth only. Lane10 root cause: the server now
     * sends a seed quality_option (seed_only=true, exact_height=
     * null, quality_truth="seed_unproven") for every no-rendition
     * stream-only copy, and band_truth="seed_unproven" on the
     * recipe. Counting that option as proven disabled the band-
     * seed retry, so a filesunny/todayfiles copy carrying only a
     * 540p tier died on the 720p seed. A seed/claimed band never
     * blocks retry; a manifest-proven option still does.
     */
    private fun hasProvenBandTruth(recipe: WireRecipe): Boolean {
        if (recipe.bandTruth == "seed_unproven" ||
            recipe.bandTruth == "registry_claimed_unproven"
        ) return false
        val options = recipe.qualityOptions.orEmpty()
        if (options.isNotEmpty()) {
            // All-seed options: band_map/mint_band riding along are
            // the same seed, not proof. Any proven option wins.
            return options.any { option ->
                option.seedOnly != true &&
                    option.qualityTruth != "seed_unproven"
            }
        }
        return !recipe.bandMap.isNullOrEmpty() ||
            !recipe.mintBand.isNullOrBlank() ||
            !recipe.exactBand.isNullOrBlank()
    }

    private suspend fun mintOnce(
        rawRecipe: WireRecipe,
        transport: RecipeTransport,
        band: String?,
        forcedSeedBand: String? = null,
        skipOptionalGroups: Set<Int> = emptySet(),
    ): RecipeOutcome {
        // Gson can hand back null lists/maps/elements despite
        // Kotlin types; deep-normalise once (incl. quality-option
        // tracks and null header values) so no reader meets null.
        var recipe = rawRecipe.normalized()
        recipe.fatalReason()?.let { reason ->
            return RecipeOutcome.Failed(
                RecipeFailure(RecipeErrorClass.INVALID_RECIPE, 0, detail = reason),
            )
        }
        // Dispatch with nested child steps expands inline (depth
        // capped, platform/code bound as scoped vars); a bare
        // dispatch stays an op the loop fails honestly per-copy.
        val expanded = expandDispatch(recipe.steps)
        if (expanded.size > MAX_EXPANDED_STEPS) {
            return RecipeOutcome.Failed(
                RecipeFailure(
                    RecipeErrorClass.INVALID_RECIPE, 0,
                    detail = "too many steps after dispatch expand",
                ),
            )
        }
        recipe = recipe.copy(steps = expanded)
        if (!flags.extendedStepsEnabled && WireRecipe.usesExtendedSteps(recipe)) {
            return RecipeOutcome.Failed(
                RecipeFailure(
                    RecipeErrorClass.INVALID_RECIPE, 0,
                    detail = "extended recipe steps disabled (kill switch)",
                ),
            )
        }
        // Linked: bind order is step order; selectFileUrl prefers
        // the first fetched playlist (master) over a later variant.
        val outputs = LinkedHashMap<String, StepOutput>()
        seedOutputs(recipe, band, outputs, forcedSeedBand)
        // Keep empty-value removal markers in the base identity:
        // sanitize() alone dropped them and every default below
        // refilled the removed header (31 Dec vidbolt).
        val headers = HttpHeaders.withRemovals(
            sanitizeRecipeHeaders(recipe.headers),
        )
        val needed = neededOutputs(recipe)
        // Optional-provider groups (videst expanded triples): a
        // group is the run of optional steps ending in the
        // optional step that binds a file_url alias
        // (get api<N> -> decode plain<N> -> extract file_url).
        // Grouping by that terminator needs no wire field and no
        // api<N> name shape. An optional run a non-optional step
        // interrupts before any file_url bind is not a provider
        // group and is never skipped or counted.
        val stepOptionalGroup = arrayOfNulls<Int>(recipe.steps.size)
        var optionalGroupCount = 0
        run {
            val pending = ArrayList<Int>()
            for ((i, step) in recipe.steps.withIndex()) {
                if (step.optional != true) {
                    pending.clear()
                    continue
                }
                pending += i
                if (step.out?.trim() in FILE_URL_ALIASES) {
                    for (j in pending) stepOptionalGroup[j] = optionalGroupCount
                    optionalGroupCount++
                    pending.clear()
                }
            }
        }
        val hasOptionalFileUrlChain = optionalGroupCount >= 2
        var lastOut: String? = null
        var lastUrl: String? = null
        var delayBudgetMs = 0L
        // Provenance of the currently bound file_url: which
        // optional group bound it (null = non-optional/seed/none).
        // Updated on every non-blank alias bind, so the last
        // binder wins exactly as outputs["file_url"] does; the
        // empty bind of a failed optional step never claims it.
        var currentStepGroup: Int? = null
        var boundOptionalGroup: Int? = null

        fun bind(out: String, value: String, hdrs: Map<String, List<String>> = emptyMap(),
                 status: Int = 0, url: String? = null) {
            val output = StepOutput(value, hdrs, status, url)
            outputs[out] = output
            if (out in FILE_URL_ALIASES) {
                outputs["file_url"] = output
                if (value.isNotBlank()) boundOptionalGroup = currentStepGroup
            }
            lastOut = out
        }
        fun isNeeded(out: String): Boolean =
            out in needed || out in FILE_URL_ALIASES

        for ((index, step) in recipe.steps.withIndex()) {
            val stepNo = index + 1
            val type = canonicalStepType(step)
            val stepGroup = stepOptionalGroup[index]
            currentStepGroup = stepGroup
            // Probe-exhausted provider (its bound URL already
            // 403/410'd at the runner probe): skip its whole
            // triple so an untried provider binds. Checked before
            // the first-bind skip below; without this the same
            // first provider re-binds on every re-mint and
            // providers 2/3 are never tried.
            if (stepGroup != null && stepGroup in skipOptionalGroups) {
                continue
            }
            // Multi-provider optional fallback chain (e.g. videst
            // expanded get/decode/extract triples): first provider
            // that binds a valid file_url wins; skip remaining
            // optional providers so they neither burn budget nor
            // overwrite a working URL with a dead fallback URL.
            // "Wins" is provisional: the runner probe validates it
            // and excludes this group on 403/410 (see above).
            if (hasOptionalFileUrlChain && step.optional == true &&
                outputs["file_url"]?.body?.trim()?.startsWith("http", true) == true
            ) {
                continue
            }
            val out = step.out?.trim()?.takeIf { it.isNotEmpty() }
                ?: when (type) {
                    "extract", "decode", "set", "json_renditions" ->
                        if (index == recipe.steps.lastIndex) "file_url" else "step$stepNo"
                    "get", "post" -> if (index == 0) "page" else "step$stepNo"
                    else -> "step$stepNo"
                }
            var failure: RecipeFailure? = null
            when (type) {
                "noop" -> Unit
                "delay" -> {
                    val ms = (step.ms ?: 0L).coerceIn(0L, MAX_STEP_DELAY_MS)
                    val allowed = minOf(ms, (MAX_TOTAL_DELAY_BUDGET_MS - delayBudgetMs)
                        .coerceAtLeast(0L))
                    if (allowed > 0) delay(allowed)
                    delayBudgetMs += allowed
                }
                "set" -> {
                    // Backend template spelling is value
                    // (todayfiles 31 Dec 2026: value dropped by
                    // the wire reader + backend frame, mint died
                    // invalid_recipe step=5, play fell to the
                    // legacy door and 409d). Read every spelling.
                    val template = step.value ?: step.body ?: step.url
                        ?: step.fields.orEmpty().values.firstOrNull()
                    val value = template?.let { substitute(it, outputs) }
                    if (!value.isNullOrBlank()) {
                        bind(out, unescapeExtracted(value.trim()))
                    }
                    // Empty/unbound set step: skip, never kill the
                    // mint. Another provider/step may still bind
                    // file_url; if none does, the mint fails
                    // honestly as no-file_url-bound below.
                }
                "nonce" -> {
                    val count = (step.bytes ?: 16).coerceIn(8, 64)
                    val raw = ByteArray(count)
                    java.security.SecureRandom().nextBytes(raw)
                    val value = when (WireRecipe.normalizeEncoding(step.encoding)) {
                        "hex" -> raw.joinToString("") { "%02x".format(it) }
                        "base64" -> encodeBase64(raw, urlSafe = false)
                        else -> encodeBase64(raw, urlSafe = true)
                    }
                    bind(out, value)
                }
                "get", "post", "dispatch" -> {
                    if (type == "dispatch") {
                        // Bind platform/code for the url template;
                        // a bare dispatch (no child recipe, no url)
                        // fails this copy by name so silent fallback
                        // moves on — no host route is ever guessed.
                        step.platform?.let { template ->
                            substitute(template, outputs)?.let {
                                outputs["platform"] = StepOutput(it, emptyMap())
                            }
                        }
                        step.code?.let { template ->
                            substitute(template, outputs)?.let {
                                outputs["code"] = StepOutput(it, emptyMap())
                            }
                        }
                        if (step.url.isNullOrBlank()) {
                            failure = RecipeFailure(
                                RecipeErrorClass.INVALID_RECIPE, stepNo,
                                detail = "dispatch without child recipe",
                            )
                        }
                    }
                    val rawUrl = step.url.orEmpty()
                    val substituted = substituteUrl(rawUrl, outputs)
                    val url = substituted?.let { normalizeUrl(it, lastUrl ?: headerValue(headers, "referer")) }
                    if (failure != null) {
                        // Bare dispatch already named above.
                    } else if (url == null || !isHttpUrl(url) || url.length > WireRecipe.MAX_URL_CHARS) {
                        failure = RecipeFailure(
                            RecipeErrorClass.EXTRACT_FAILED, stepNo,
                            detail = "unbound or invalid step url",
                        )
                    } else if (out !in FILE_URL_ALIASES &&
                        outputs["file_url"]?.body == url &&
                        recipe.steps.drop(index + 1).none { later ->
                            later.from?.trim()?.split('.')?.firstOrNull() == out ||
                                listOfNotNull(later.url, later.body).any { it.contains("\${$out}") }
                        }) {
                        // Lane B (Stranger Things S1E1 download, attempt 6):
                        // the recipe already bound file_url and this step
                        // only re-GETs that same media URL as a probe
                        // (out="probe", no Range). On a slow phone that
                        // 2 MiB capped read timed out / reset and killed
                        // the mint, burning download attempts, even though
                        // the copy was ready. RecipeRunner.probeMinted
                        // already does the real 64 KiB Range probe, so
                        // this duplicate probe is skipped, never fetched.
                        lastUrl = url
                    } else if (out in FILE_URL_ALIASES && isMediaUrl(url) &&
                        !rawUrl.contains("\${") && !rawUrl.contains("{{")) {
                        // Minimal stream-only recipe: a literal media
                        // URL bound straight to file_url plays as-is;
                        // fetching its body would only waste/probe it.
                        bind(out, url, url = url)
                        lastUrl = url
                    } else {
                        val method = normalizedMethod(step, type)
                        // Drop forbidden/unbound fields, keep the rest:
                        // one bad field never kills the copy, and a
                        // secret field is never sent.
                        val fields = LinkedHashMap<String, String>()
                        for ((k, v) in step.fields.orEmpty()) {
                            if (k.trim().lowercase() in WireRecipe.FORBIDDEN_BODY_KEYS) continue
                            if (WireRecipe.isSecretHeaderName(k)) continue
                            val value = v?.let { substitute(it, outputs) } ?: continue
                            if (value.length > MAX_FIELD_VALUE_CHARS) continue
                            fields[k] = value
                            if (fields.size >= MAX_FIELDS) break
                        }
                        var jsonBody: String? = null
                        var rawBody: String? = null
                        var rawContentType: String? = null
                        val contentKind = WireRecipe.normalizeContentType(step.contentType)
                        if (method in BODY_METHODS && !step.body.isNullOrBlank()) {
                            val bodyText = substituteOrEmpty(step.body, outputs)
                            when (contentKind) {
                                "json" -> jsonBody = canonicalJsonBody(bodyText)
                                    ?: stripSecretJsonKeys(bodyText)
                                "raw" -> {
                                    rawBody = bodyText
                                    rawContentType = step.contentType?.trim()
                                        ?.takeIf { it.contains('/') }
                                        ?: "text/plain; charset=utf-8"
                                }
                                "form" -> Unit // fields carry the form
                                else -> {
                                    // Unknown format: JSON if it parses
                                    // as a safe object, else raw text.
                                    jsonBody = canonicalJsonBody(bodyText)
                                        ?: stripSecretJsonKeys(bodyText)
                                    if (jsonBody == null) {
                                        rawBody = bodyText
                                        rawContentType = "text/plain; charset=utf-8"
                                    }
                                }
                            }
                            if (jsonBody == null && rawBody == null &&
                                contentKind == "json") {
                                failure = RecipeFailure(
                                    RecipeErrorClass.INVALID_RECIPE, stepNo,
                                    detail = "json body is not a safe json object",
                                )
                            }
                        }
                        // Step-token placeholders (X-VB-Token: ${'$'}{vb})
                        // bind from prior extracts into a transient
                        // map only — never back into the step, so no
                        // live token persists or reaches final media.
                        // Unbound/blank/over-cap fails this step
                        // (names only in detail); the literal
                        // placeholder is never sent and the token
                        // header is never silently dropped.
                        val boundStepHeaders = if (failure == null) {
                            bindStepTokenHeaders(
                                step.headers,
                                outputs.mapValues { it.value.body },
                            )
                        } else {
                            emptyMap()
                        }
                        if (failure == null && boundStepHeaders == null) {
                            failure = RecipeFailure(
                                RecipeErrorClass.EXTRACT_FAILED, stepNo,
                                detail = "unresolved_header " +
                                    step.headers.keys
                                        .filter {
                                            WireRecipe.isSecretHeaderName(it)
                                        }
                                        .joinToString(","),
                            )
                        }
                        if (failure == null) {
                            // Merge, not `+`: a step header with an
                            // empty value removes the base header
                            // (probe step identity), it does not
                            // vanish and leave the base in place.
                            val stepHeaders = defaultStepHeaders(
                                base = HttpHeaders.merge(
                                    headers,
                                    sanitizeRecipeHeaders(
                                        boundStepHeaders.orEmpty(),
                                        stepScoped = true,
                                    ),
                                ),
                                url = url, method = method, lastUrl = lastUrl,
                            )
                            // Pure probe fetch (24 Dec vixsrc/first
                            // frame): a terminal GET named probe*, or
                            // a terminal GET of a media URL, whose
                            // output no later step reads. It only
                            // proves the stream answers, so it reads
                            // a small Range slice (8 KiB: enough for
                            // the #EXTM3U head) with a matching body
                            // cap even when the CDN ignores Range -
                            // never the old 2 MiB capped download
                            // that delayed first frame / burned the
                            // mint budget on slow phones. A fetch a
                            // later extract reads stays a full read.
                            val laterUsesOut = recipe.steps
                                .drop(index + 1).any { later ->
                                    later.from?.trim()?.split('.')
                                        ?.firstOrNull() == out ||
                                        (listOfNotNull(later.url, later.body) +
                                            later.fields.orEmpty().values
                                                .filterNotNull()).any {
                                            it.contains("\${$out}") ||
                                                it.contains("{{$out}}")
                                        }
                                }
                            val outLower = out.lowercase()
                            val probeNamed = outLower == "probe" ||
                                outLower.startsWith("probe_") ||
                                outLower.startsWith("probe-") ||
                                outLower.endsWith("_probe") ||
                                outLower.endsWith("-probe")
                            val probeFetch = method == "GET" &&
                                out !in FILE_URL_ALIASES &&
                                !laterUsesOut &&
                                (probeNamed || isMediaUrl(url))
                            // Census 24 Dec: a Range master fetch
                            // poisons the variant (403) on
                            // earnvids/streamhg/gd_mirror. A
                            // manifest probe step reads capped
                            // plain GET; progressive keeps Range.
                            val probePath = url.substringBefore("?")
                                .substringBefore("#").lowercase()
                            val mediaFilePath = listOf(
                                ".mp4", ".mkv", ".webm", ".mov",
                                ".ts", ".avi", ".m4v",
                            ).any { probePath.endsWith(it) }
                            val manifestProbe = !mediaFilePath && (
                                WireRecipe.normalizeProtocol(recipe.protocol)
                                    in setOf("hls", "dash") ||
                                    probePath.endsWith(".m3u8") ||
                                    probePath.endsWith(".mpd"))
                            val addedRange = probeFetch && !manifestProbe &&
                                headerValue(stepHeaders, "range") == null
                            val fetchHeaders = if (addedRange) {
                                stepHeaders + ("Range" to
                                    "bytes=0-${PROBE_STEP_MAX_BODY_BYTES - 1}")
                            } else {
                                stepHeaders
                            }
                            val fetchCap = if (probeFetch) {
                                PROBE_STEP_MAX_BODY_BYTES
                            } else {
                                null
                            }
                            suspend fun fetchStep(
                                hdrs: Map<String, String>,
                            ): StepResult = runStepHttp(
                                url = url,
                                method = method,
                                fields = if (jsonBody != null || rawBody != null) null
                                    else fields.takeIf { it.isNotEmpty() },
                                jsonBody = jsonBody,
                                rawBody = rawBody,
                                rawContentType = rawContentType,
                                headers = hdrs,
                                followRedirects = step.followRedirects ?: true,
                                expectStatus = step.expectStatus,
                                stepNo = stepNo,
                                transport = transport,
                                allowErrorBody = out !in FILE_URL_ALIASES,
                                maxBodyBytes = fetchCap,
                                diagnosticsHost = recipe.host,
                            )
                            // Lane5: honour server retries hint (clamped
                            // 0..3) for transient step failures only.
                            var captured = fetchStep(fetchHeaders)
                            var retryAttempt = 0
                            val maxRetries = (step.retries ?: 0).coerceIn(0, 3)
                            while (captured is StepResult.Failed &&
                                retryAttempt < maxRetries &&
                                isTransientStepFailure(captured.failure)) {
                                retryAttempt++
                                delay(300L * retryAttempt)
                                captured = fetchStep(fetchHeaders)
                            }
                            // A host that refuses Range on a playlist
                            // (416) still gets one capped plain GET:
                            // the cap, not Range, bounds the read.
                            if (addedRange && captured is StepResult.Failed &&
                                captured.failure.httpStatus == 416
                            ) {
                                captured = fetchStep(stepHeaders)
                            }
                            when (captured) {
                                is StepResult.Failed -> failure = captured.failure
                                is StepResult.Captured -> {
                                    bind(out, captured.response.body,
                                        captured.response.headers,
                                        captured.response.status, captured.finalUrl)
                                    lastUrl = captured.finalUrl
                                }
                            }
                        }
                    }
                }
                "extract" -> {
                    val source = resolveSource(step.from, outputs, lastOut)
                    // Countdown truth rides the source step's
                    // body even when the extract reads its
                    // headers (Location absent on a 200
                    // countdown answer): name the wait in the
                    // detail slug so mint() can re-walk once.
                    val countdown = countdownWaitSeconds(
                        outputs[step.from?.trim()
                            ?.substringBefore('.')]?.body ?: source,
                    )
                    if (source == null) {
                        failure = RecipeFailure(
                            RecipeErrorClass.EXTRACT_FAILED, stepNo,
                            detail = countdown
                                ?.let { "countdown wait $it" }
                                ?: "unknown extract source",
                        )
                    } else {
                        val value = extractValue(
                            step.pattern, source, out,
                            step.matchIndex ?: 0,
                        )
                        if (value.isNullOrBlank() &&
                            forcedSeedBand != null && out == "tier"
                        ) {
                            // Alt-tier retry: the forced seed is
                            // already bound as tier; a tiers body
                            // with no extractable first tier must
                            // not kill the retry it exists for.
                            bind(out, forcedSeedBand, url = lastUrl)
                        } else if (value.isNullOrBlank()) {
                            failure = sourceStatusFailure(
                                step.from, outputs, lastOut, stepNo,
                            ) ?: RecipeFailure(
                                RecipeErrorClass.EXTRACT_FAILED, stepNo,
                                detail = countdown
                                    ?.let { "countdown wait $it" }
                                    ?: "pattern found nothing",
                            )
                        } else {
                            var cleaned = unescapeExtracted(value.trim())
                            if (out in FILE_URL_ALIASES) {
                                cleaned = normalizeUrl(cleaned, lastUrl) ?: cleaned
                            }
                            // gd shape: extract tier from the tiers
                            // body binds the FIRST listed tier. On a
                            // seed retry the forced alt seed must
                            // survive that extract, else every retry
                            // re-mints t=<first-tier> identically.
                            if (!(forcedSeedBand != null && out == "tier")) {
                                bind(out, cleaned, url = lastUrl)
                            }
                        }
                    }
                }
                "json_renditions" -> {
                    val source = resolveSource(step.from, outputs, lastOut)
                    val spec = step.jsonRenditions
                    val picked = if (source == null || spec == null) null
                    else jsonRenditionsPick(
                        body = source, spec = spec,
                        band = spec.preferBand?.let {
                            substitute(it, outputs)
                        }.orEmpty(),
                        baseUrl = outputs[
                            step.from?.trim()?.split('.')?.firstOrNull()
                        ]?.url ?: lastUrl,
                        substituteVar = { substitute(it, outputs) },
                    )
                    if (picked == null) {
                        failure = sourceStatusFailure(
                            step.from, outputs, lastOut, stepNo,
                        ) ?: RecipeFailure(
                            RecipeErrorClass.EXTRACT_FAILED, stepNo,
                            detail = "json_renditions found nothing",
                        )
                    } else {
                        bind(out, picked.first, url = lastUrl)
                        spec?.outRenditions?.trim()
                            ?.takeIf { it.isNotEmpty() }?.let { name ->
                                bind(name, picked.second.joinToString(
                                    ",", "[", "]",
                                ) { r ->
                                    "{\"label\":" +
                                        (r.label?.let { "\"$it\"" }
                                            ?: "null") +
                                        ",\"exact_height\":" +
                                        (r.exactHeight?.toString()
                                            ?: "null") +
                                        ",\"claimed_height\":" +
                                        (r.claimedHeight?.toString()
                                            ?: "null") +
                                        ",\"size_bytes\":" +
                                        (r.sizeBytes?.toString()
                                            ?: "null") + "}"
                                })
                            }
                        spec?.outSubtitles?.trim()
                            ?.takeIf { it.isNotEmpty() }?.let { name ->
                                bind(name, picked.third.joinToString(
                                    ",", "[", "]",
                                ) { "\"$it\"" })
                            }
                        picked.third.firstOrNull()?.let { sub ->
                            if ("subtitle_url" !in outputs) {
                                bind("subtitle_url", sub, url = lastUrl)
                            }
                        }
                        // Re-bind file_url last so lastOut/file_url
                        // provenance stays the pick, not a sidecar.
                        bind(out, picked.first, url = lastUrl)
                    }
                }
                "decode" -> {
                    val source = resolveSource(step.from, outputs, lastOut)
                    val decoded = source?.let { decodeAny(step, it) }
                    if (decoded.isNullOrBlank()) {
                        failure = sourceStatusFailure(
                            step.from, outputs, lastOut, stepNo,
                        ) ?: RecipeFailure(
                            RecipeErrorClass.EXTRACT_FAILED, stepNo,
                            detail = "decode failed or over cap",
                        )
                    } else {
                        var cleaned = unescapeExtracted(decoded.trim())
                        if (out in FILE_URL_ALIASES) {
                            cleaned = normalizeUrl(cleaned, lastUrl) ?: cleaned
                        }
                        bind(out, cleaned, url = lastUrl)
                    }
                }
                else -> {
                    // Unknown op: never executed. Skipped when its
                    // output is unneeded; fails only this copy when
                    // the stream depends on it.
                    failure = RecipeFailure(
                        RecipeErrorClass.INVALID_RECIPE, stepNo,
                        detail = "unknown step type",
                    )
                }
            }
            if (failure != null) {
                if (step.optional == true) {
                    // Checker optional probe: a miss is "not
                    // present", never a failed recipe. Bind empty
                    // so later templates read absence, not a crash.
                    if (out !in outputs) bind(out, "")
                } else if (isNeeded(out)) {
                    return RecipeOutcome.Failed(
                        failure.copy(stepType = type, stepOut = out),
                    )
                }
                // Optional/unneeded step failed: skip, keep minting.
            }
        }
        val fileUrl = selectFileUrl(outputs, lastUrl)
        if (fileUrl == null) {
            return RecipeOutcome.Failed(
                RecipeFailure(
                    RecipeErrorClass.EXTRACT_FAILED, recipe.steps.size,
                    detail = "no file_url bound",
                    stepType = "extract", stepOut = "file_url",
                ),
            )
        }
        // Final media headers: output_headers win, plus the recipe's
        // IDENTITY headers (User-Agent / Referer / Origin / Accept /
        // Accept-Language) where output named none, plus a Referer
        // default (origin of the last bridge page) — hotlink gates are
        // the commonest incomplete-info failure. Lane B (24 Dec 2026,
        // APK4423 streaming black, download PASS): the backend sends
        // no output_headers, so output-only meant the player presented
        // the brand UA while mint steps and the downloader (which reads
        // recipe.headers directly) presented the recipe browser UA the
        // mint was bound to — same copy, two identities, media refused
        // for the player only. Identity headers are not secrets; step
        // headers and x-* extras still never leak here.
        val outputHeaders = LinkedHashMap(
            HttpHeaders.withRemovals(
                sanitizeRecipeHeaders(recipe.outputHeaders),
            ).filterKeys { it.trim().lowercase() != "content-type" },
        )
        // Empty output value = backend removal: identity refill,
        // Referer/Origin defaults and the Sec-Fetch transform
        // must all honour it, and the marker rides to
        // player/download so their correction cannot refill it.
        // Recipe-level removal is identity too: headers=
        // {Referer:""} with a silent output_headers refilled
        // Referer/Origin/Sec-Fetch from lastUrl/fileUrl below.
        // Carry every recipe removal marker the output did not
        // name (a named output value/marker still wins).
        for ((name, value) in headers) {
            if (value.isBlank() &&
                headerValue(outputHeaders, name) == null &&
                outputHeaders.keys.none { it.equals(name, true) }
            ) {
                outputHeaders[name] = ""
            }
        }
        val removedOutput = HttpHeaders.removedNames(outputHeaders)
        for ((name, value) in headers) {
            if (value.isNotBlank() &&
                name.trim().lowercase() in IDENTITY_HEADER_NAMES &&
                name.trim().lowercase() !in removedOutput &&
                headerValue(outputHeaders, name) == null
            ) {
                outputHeaders[name] = value
            }
        }
        if ("referer" !in removedOutput &&
            headerValue(outputHeaders, "referer") == null
        ) {
            val referer = headerValue(headers, "referer")
                ?: lastUrl?.let { originOf(it)?.plus("/") }
                ?: originOf(fileUrl)?.plus("/")
            if (referer != null) outputHeaders["Referer"] = referer
        }
        // Origin default (28 Dec 2026): browser media fetches carry
        // Origin beside Referer; mint bound with one and media sent
        // without the other read as a different client (403).
        if ("origin" !in removedOutput && "referer" !in removedOutput &&
            headerValue(outputHeaders, "origin") == null
        ) {
            val origin = headerValue(outputHeaders, "referer")
                ?.let { originOf(it) } ?: originOf(fileUrl)
            if (origin != null) outputHeaders["Origin"] = origin
        }
        // Team B Sec-Fetch minted carry: recipe identity named
        // Sec-Fetch (bridge navigation shape); media gate may
        // expect it, but verbatim iframe/document values are the
        // wrong fetch. Carry the browser media shape instead —
        // unless output_headers named Sec-Fetch explicitly.
        val recipeSecFetch = headers.entries.any { (name, value) ->
            value.isNotBlank() &&
                name.trim().lowercase().startsWith("sec-fetch-")
        }
        val outputSecFetch = outputHeaders.keys.any {
            it.trim().lowercase().startsWith("sec-fetch-")
        } || removedOutput.any { it.startsWith("sec-fetch-") }
        if (recipeSecFetch && !outputSecFetch) {
            outputHeaders["Sec-Fetch-Dest"] = "video"
            outputHeaders["Sec-Fetch-Mode"] = "no-cors"
            outputHeaders["Sec-Fetch-Site"] = HttpHeaders.secFetchSite(
                headerValue(outputHeaders, "referer"), fileUrl,
            )
        }
        // Header lane: register minted URL+identity at mint time
        // (after Sec-Fetch media transform, so registry identity
        // equals player identity). RecipeRunner applies the
        // corrected Referer/Origin map before the first
        // probe/media fetch and re-registers it there.
        UrlHeaderRegistry.shared.register(fileUrl, outputHeaders)
        // Split A/V auto-catch: audio_url/subtitle_url binds were
        // dropped here, so a video-only file_url played silent
        // and extracted subtitles never reached the player.
        val audioUrl = selectSidecarUrl(outputs, lastUrl, AUDIO_URL_ALIASES)
            ?.takeIf { it != fileUrl }
        val subtitleUrl = selectSidecarUrl(outputs, lastUrl, SUBTITLE_URL_ALIASES)
            ?.takeIf { it != fileUrl }
        audioUrl?.let { UrlHeaderRegistry.shared.register(it, outputHeaders) }
        subtitleUrl?.let { UrlHeaderRegistry.shared.register(it, outputHeaders) }
        return RecipeOutcome.Minted(
            MintedRecipe(
                recipe = recipe,
                fileUrl = fileUrl,
                headers = outputHeaders,
                mintedAtMs = clock(),
                mintedAtElapsedMs = System.nanoTime() / 1_000_000L,
                boundOptionalGroup = boundOptionalGroup,
                optionalGroupCount = optionalGroupCount,
                audioUrl = audioUrl,
                subtitleUrl = subtitleUrl,
                // Honest minted band: the seed actually asked of
                // the host labels the mint, above OR below the
                // wanted category. Seed-below used to keep the
                // wanted label (a 540p file minted for a 720p pick
                // labelled 720p), so pill/player/staging all
                // claimed a quality that was not playing. Same
                // category seeds (540 for 480) label as that
                // category, which is the pick's own name.
                band = forcedSeedBand ?: run {
                    val seed = mintBandFor(recipe, band)
                    com.raddstream.app.data.QualityCategory.labelOf(seed)
                        ?: band ?: recipe.band
                },
            ),
        )
    }

    /** Extract/decode over a captured error-status body is an
     *  HTTP refusal (vixsrc 403), never extract_failed. */
    private fun sourceStatusFailure(
        from: String?,
        outputs: Map<String, StepOutput>,
        lastOut: String?,
        stepNo: Int,
    ): RecipeFailure? {
        val name = from?.trim()?.split('.')?.firstOrNull()
            ?.takeIf { it.isNotEmpty() } ?: lastOut ?: return null
        val status = outputs[name]?.status ?: return null
        if (status !in 400..599) return null
        return RecipeFailure(
            RecipeErrorClass.HTTP_STATUS, stepNo, httpStatus = status,
            detail = "source body was HTTP $status",
        )
    }

    /**
     * Flatten dispatch steps that carry nested child steps.
     * Platform/code bind as dispatch-scoped vars (set steps), child
     * templates are renamed onto them, depth capped at 2 like the
     * server checker. A dispatch without child steps is left for
     * the loop (url template fetch, or honest per-copy failure).
     */
    private fun expandDispatch(
        steps: List<com.raddstream.app.network.models.WireRecipeStep>,
        depth: Int = 0,
    ): List<com.raddstream.app.network.models.WireRecipeStep> {
        if (depth > 2) return steps
        val out = ArrayList<com.raddstream.app.network.models.WireRecipeStep>()
        var counter = 0
        for (step in steps) {
            val children = step.childSteps.orEmpty().filterNotNull()
            if (WireRecipe.normalizeStepType(step.type) != "dispatch" ||
                children.isEmpty()
            ) {
                out += step
                continue
            }
            val scope = "__dispatch${depth}_$counter"
            counter++
            fun rename(template: String?): String? = template
                ?.replace("\${platform}", "\${${scope}_platform}")
                ?.replace("\${code}", "\${${scope}_code}")
                ?.replace("{{platform}}", "\${${scope}_platform}")
                ?.replace("{{code}}", "\${${scope}_code}")
            step.platform?.let {
                out += step.copy(
                    type = "set", url = null, body = it, value = null,
                    out = "${scope}_platform", childSteps = null,
                )
            }
            step.code?.let {
                out += step.copy(
                    type = "set", url = null, body = it, value = null,
                    out = "${scope}_code", childSteps = null,
                )
            }
            val renamed = children.map { child ->
                child.copy(
                    url = rename(child.url),
                    body = rename(child.body),
                    value = rename(child.value),
                    platform = rename(child.platform),
                    code = rename(child.code),
                    fields = child.fields?.mapValues { rename(it.value) ?: it.value },
                )
            }
            out += expandDispatch(renamed, depth + 1)
        }
        return out
    }

    /** Base64 without padding, manual (java.util.Base64 is API 26+). */
    private fun encodeBase64(raw: ByteArray, urlSafe: Boolean): String {
        val alphabet = if (urlSafe) {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        } else {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        }
        val sb = StringBuilder()
        var i = 0
        while (i < raw.size) {
            val b0 = raw[i].toInt() and 0xff
            val b1 = if (i + 1 < raw.size) raw[i + 1].toInt() and 0xff else 0
            val b2 = if (i + 2 < raw.size) raw[i + 2].toInt() and 0xff else 0
            sb.append(alphabet[b0 shr 2])
            sb.append(alphabet[((b0 and 3) shl 4) or (b1 shr 4)])
            if (i + 1 < raw.size) {
                sb.append(alphabet[((b1 and 15) shl 2) or (b2 shr 6)])
            }
            if (i + 2 < raw.size) sb.append(alphabet[b2 and 63])
            i += 3
        }
        return sb.toString()
    }

    /**
     * AES-GCM decode shapes, app/checker/mobile-prover parity:
     *  - aes_gcm_b64url_iv12 (vidrock): input b64url(iv12 ||
     *    ciphertext+tag), key is key_hex bytes.
     *  - aes_gcm_v2_sha256_keymat (videst): input is the JSON
     *    envelope {"d": b64url(iv12 || ciphertext+tag), "n": nonce,
     *    "v": 2} and the key is SHA-256("$n|$keymat"). A bare
     *    b64url body with SHA-256(keymat) stays as a tag-verified
     *    fallback for older templates. GCM tag verification means a
     *    wrong key or framing fails the copy — a guessed URL is
     *    never minted.
     */
    private fun decodeAesGcm(
        kind: String,
        step: com.raddstream.app.network.models.WireRecipeStep,
        source: String,
    ): String? {
        val input = source.trim().trim('"', '\'')
        if (input.isEmpty() ||
            input.length > WireRecipe.MAX_AES_DECODE_INPUT_CHARS
        ) {
            return null
        }
        val key: ByteArray
        val packedText: String
        when (kind) {
            "aes_gcm_b64url_iv12" -> {
                val hex = step.keyHex?.trim().orEmpty()
                if (hex.length !in setOf(32, 48, 64) ||
                    hex.any { it.digitToIntOrNull(16) == null }
                ) return null
                key = ByteArray(hex.length / 2) { i ->
                    hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
                packedText = input
            }
            else -> {
                val keymat = step.keymat?.takeIf { it.isNotBlank() }
                    ?: return null
                val envelope = parseAesGcmV2Envelope(input)
                if (envelope != null) {
                    val (nonce, data) = envelope
                    key = java.security.MessageDigest.getInstance("SHA-256")
                        .digest("$nonce|$keymat".toByteArray(Charsets.UTF_8))
                    packedText = data
                } else {
                    // Envelope-shaped but invalid (wrong v, missing
                    // d/n) must fail honestly, never fall through to
                    // a raw decode of the JSON text.
                    if (input.startsWith("{")) return null
                    key = java.security.MessageDigest.getInstance("SHA-256")
                        .digest(keymat.toByteArray(Charsets.UTF_8))
                    packedText = input
                }
            }
        }
        val packed = decodeBase64Bytes(packedText.trim().trim('"', '\''))
            ?: return null
        if (packed.size <= 12 + 16) return null
        return try {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key, "AES"),
                javax.crypto.spec.GCMParameterSpec(128, packed.copyOfRange(0, 12)),
            )
            val plain = cipher.doFinal(packed.copyOfRange(12, packed.size))
            String(plain, Charsets.UTF_8)
                .takeIf { it.isNotBlank() && '\uFFFD' !in it }
        } catch (_: Exception) {
            null
        }
    }

    /** Videst v2 envelope {"d":..,"n":..,"v":2} -> (n, d), else null. */
    private fun parseAesGcmV2Envelope(input: String): Pair<String, String>? {
        if (!input.startsWith("{")) return null
        return try {
            val obj = com.google.gson.JsonParser.parseString(input)
                .takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val v = obj.get("v")?.takeIf { it.isJsonPrimitive }
                ?.asJsonPrimitive
            val versionOk = v != null && v.isNumber && v.asInt == 2
            if (!versionOk) return null
            val d = obj.get("d")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString?.trim().orEmpty()
            val n = obj.get("n")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString.orEmpty()
            if (d.isEmpty() ||
                d.length > WireRecipe.MAX_AES_DECODE_INPUT_CHARS ||
                n.isEmpty() || n.length > 512
            ) return null
            n to d
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBase64Bytes(
        input: String,
        urlSafe: Boolean = true,
    ): ByteArray? {
        // urlSafe=false is the STANDARD alphabet (+/): seal_v2 `b`
        // is standard base64 and must never go through the b64url
        // alphabet, which would silently reject/corrupt + and /.
        val alphabet = if (urlSafe) {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        } else {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        }
        val clean = input.trimEnd('=')
        if (clean.isEmpty() || clean.any { it !in alphabet }) return null
        if (clean.length % 4 == 1) return null
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            buffer = (buffer shl 6) or alphabet.indexOf(ch)
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xff)
            }
        }
        return out.toByteArray()
    }

    /** Canonical op, with shape inference for missing/unknown types. */
    private fun canonicalStepType(step: com.raddstream.app.network.models.WireRecipeStep): String? {
        WireRecipe.normalizeStepType(step.type)?.let { return it }
        return when {
            !step.platform.isNullOrBlank() && !step.code.isNullOrBlank() ->
                "dispatch"
            step.bytes != null && !step.encoding.isNullOrBlank() -> "nonce"
            !step.value.isNullOrBlank() -> "set"
            !step.url.isNullOrBlank() -> {
                val method = step.method?.trim()?.uppercase()
                if (method in BODY_METHODS || !step.fields.isNullOrEmpty() ||
                    !step.body.isNullOrBlank()) "post" else "get"
            }
            !step.pattern.isNullOrBlank() && !step.from.isNullOrBlank() -> "extract"
            !step.encoding.isNullOrBlank() && !step.from.isNullOrBlank() -> "decode"
            step.ms != null -> "delay"
            else -> null
        }
    }

    private fun normalizedMethod(
        step: com.raddstream.app.network.models.WireRecipeStep,
        type: String,
    ): String {
        val raw = step.method?.trim()?.uppercase()
        if (raw in KNOWN_METHODS) return raw!!
        return if (type == "post") "POST" else "GET"
    }

    /** Outputs some later step (or the stream itself) depends on. */
    private fun neededOutputs(recipe: WireRecipe): Set<String> {
        val needed = HashSet<String>()
        needed += FILE_URL_ALIASES
        // Team C 24 Dec: an unknown/noop/delay step's output is
        // never needed, and a var referenced only BY such a step
        // does not make its producer needed — otherwise one
        // optional future op failed the whole recipe (no-alias
        // shape marked every step needed).
        val knownTypes = setOf(
            "get", "post", "extract", "decode", "set", "dispatch", "nonce",
            "json_renditions",
        )
        for (step in recipe.steps) {
            if (canonicalStepType(step) !in knownTypes) continue
            for (template in listOfNotNull(
                step.url, step.body, step.value, step.platform, step.code,
            ) + step.fields.orEmpty().values.filterNotNull()) {
                for (m in VAR_PATTERN.findAll(template)) {
                    needed += m.groupValues[1].ifEmpty { m.groupValues[3] }
                }
            }
            step.from?.trim()?.split('.')?.firstOrNull()
                ?.takeIf { it.isNotEmpty() }?.let { needed += it }
        }
        // The final step's output feeds the stream scan, and when
        // no step binds file_url directly every fetch output is a
        // scan source — their failures are real copy failures
        // (http_status), not optional-step skips.
        val bindsFileUrl = recipe.steps.any {
            it.out?.trim() in FILE_URL_ALIASES
        }
        // Lane B: when file_url is already bound, a trailing probe
        // step is optional - its failure must not kill the mint.
        if (!bindsFileUrl) {
            // Scan sources are known fetch/extract/decode/set
            // outputs only — unknown-op outputs are not scan
            // sources and their failure is a skip, not a copy fail.
            for (step in recipe.steps) {
                if (canonicalStepType(step) !in knownTypes) continue
                step.out?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { needed += it }
            }
        }
        return needed
    }

    /**
     * Safe template seeds for unbound vars. Identity vars (token,
     * id, episode, hash, signature) are NEVER guessed — a wrong
     * guess mints the wrong content. Band/quality/language/format/
     * referer/origin/host/ua/time are safe defaults: if the host
     * rejects the seed, fallback/seed-retry moves on.
     */
    private fun seedOutputs(
        recipe: WireRecipe,
        band: String?,
        outputs: HashMap<String, StepOutput>,
        forcedSeedBand: String? = null,
    ) {
        val seedBand = forcedSeedBand ?: mintBandFor(recipe, band) ?: "720p"
        val height = seedBand.removeSuffix("p").toIntOrNull() ?: 720
        val width = when (height) {
            2160 -> 3840; 1440 -> 2560; 1080 -> 1920; 720 -> 1280
            540 -> 960; 480 -> 854; 360 -> 640; 240 -> 426; 144 -> 256
            else -> height * 16 / 9
        }
        val protocol = WireRecipe.normalizeProtocol(recipe.protocol)
        val containerWord = (recipe.qualityOptions.orEmpty().filterNotNull()
            .firstOrNull()?.container ?: recipe.container ?: recipe.format)
            ?.trim()?.lowercase()?.substringBefore(';')?.trim()?.removePrefix(".")
        // Container aliases seed the same extension (27 Dec
        // 2026): matroska/video-x-matroska seeded mp4 before.
        val container = when (containerWord) {
            "matroska", "video/x-matroska", "video/matroska" -> "mkv"
            "video/mp4", "m4v" -> "mp4"
            "quicktime", "video/quicktime" -> "mov"
            "m2ts", "mpegts", "video/mp2t" -> "ts"
            "video/webm" -> "webm"
            "video/x-msvideo" -> "avi"
            else -> containerWord
        }?.takeIf { it in KNOWN_CONTAINERS }
        val ext = when (protocol) {
            "hls" -> "m3u8"; "dash" -> "mpd"
            else -> container ?: "mp4"
        }
        val firstUrl = recipe.steps.firstNotNullOfOrNull { step ->
            step.url?.takeIf { it.startsWith("http", true) }
        }
        val referer = headerValue(recipe.headers, "referer")
            ?: headerValue(recipe.outputHeaders, "referer")
            ?: firstUrl?.let { originOf(it)?.plus("/") }
        val origin = headerValue(recipe.headers, "origin")
            ?: referer?.let { originOf(it) }
            ?: firstUrl?.let { originOf(it) }
        val host = firstUrl?.let { runCatching { java.net.URI(it).host }.getOrNull() }
            ?: recipe.host?.trim()?.takeIf { it.contains('.') && !it.contains(' ') }
        val audioLang = recipe.audioLanguages.firstOrNull()
            ?: recipe.audioTracks.firstNotNullOfOrNull { it.language }
            ?: "en"
        val subtitleLang = recipe.subtitleLanguages.firstOrNull()
            ?: recipe.subtitleTracks.firstNotNullOfOrNull { it.language }
            ?: "en"
        val nowMs = clock()
        val seeds = LinkedHashMap<String, String>()
        seeds["band"] = seedBand
        seeds["quality"] = seedBand
        seeds["resolution"] = seedBand
        seeds["tier"] = seedBand
        seeds["quality_label"] = seedBand
        seeds["height"] = height.toString()
        seeds["quality_height"] = height.toString()
        seeds["band_num"] = height.toString()
        seeds["width"] = width.toString()
        seeds["protocol"] = protocol ?: "progressive"
        seeds["format"] = ext
        seeds["container"] = ext
        seeds["ext"] = ext
        seeds["type"] = protocol ?: ext
        seeds["language"] = audioLang
        seeds["lang"] = audioLang
        seeds["audio_language"] = audioLang
        seeds["subtitle_language"] = subtitleLang
        seeds["locale"] = "en-US"
        seeds["accept_language"] = "en-US,en;q=0.9"
        seeds["user_agent"] = Brand.userAgent
        seeds["ua"] = Brand.userAgent
        seeds["timestamp"] = (nowMs / 1000L).toString()
        seeds["ts"] = (nowMs / 1000L).toString()
        seeds["time"] = (nowMs / 1000L).toString()
        seeds["now"] = (nowMs / 1000L).toString()
        seeds["timestamp_ms"] = nowMs.toString()
        seeds["random"] = (nowMs % 1_000_000_000L).toString()
        seeds["rand"] = seeds.getValue("random")
        seeds["nonce"] = seeds.getValue("random")
        seeds["attempt"] = "1"
        referer?.let { seeds["referer"] = it; seeds["referrer"] = it }
        origin?.let { seeds["origin"] = it }
        host?.let { seeds["host"] = it; seeds["domain"] = it }
        recipe.copyId?.let { seeds["copy_id"] = it.toString() }
        recipe.linkId?.let { seeds["link_id"] = it.toString() }
        recipe.recipeId?.takeIf { it.isNotBlank() }?.let { seeds["recipe_id"] = it }
        recipe.recipeVersion?.let { seeds["version"] = it.toString() }
        for ((name, value) in seeds) outputs[name] = StepOutput(value, emptyMap())
    }

    private fun headerValue(headers: Map<String, String>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, true) }
            ?.value?.trim()?.takeIf { it.isNotEmpty() }

    private fun originOf(url: String): String? =
        HttpHeaders.originOfUrl(url)

    /** Referer/Origin/Accept defaults; provided headers always win. */
    private fun defaultStepHeaders(
        base: Map<String, String>,
        url: String,
        method: String,
        lastUrl: String?,
    ): Map<String, String> {
        val removed = HttpHeaders.removedNames(base)
        val out = LinkedHashMap(HttpHeaders.sanitize(base))
        val refererRemoved = "referer" in removed || "referrer" in removed
        if (!refererRemoved && headerValue(out, "referer") == null) {
            val referer = lastUrl ?: originOf(url)?.plus("/")
            if (referer != null) out["Referer"] = referer
        }
        // Origin: body methods always; a GET fetch/API step
        // (Accept json, /api/ path, or Sec-Fetch-Mode cors)
        // carries the Referer origin beside Referer, exactly
        // like the browser fetch that minted it. A plain page
        // navigation GET gets no invented Origin, and a backend
        // removal marker suppresses both.
        val accept = headerValue(out, "accept").orEmpty().lowercase()
        val fetchMode = headerValue(out, "sec-fetch-mode")
            ?.lowercase()
        val apiFetch = method in BODY_METHODS ||
            "json" in accept || fetchMode == "cors" ||
            runCatching { java.net.URI(url).path }
                .getOrNull().orEmpty().contains("/api/")
        if (apiFetch && "origin" !in removed &&
            !refererRemoved && headerValue(out, "origin") == null
        ) {
            val origin = headerValue(out, "referer")
                ?.let { originOf(it) } ?: originOf(url)
            origin?.let { out["Origin"] = it }
        }
        if ("accept" !in removed && headerValue(out, "accept") == null) {
            out["Accept"] = "*/*"
        }
        if ("accept-language" !in removed &&
            headerValue(out, "accept-language") == null
        ) {
            out["Accept-Language"] = "en-US,en;q=0.9"
        }
        // Markers ride to the transport: dropping them here
        // let Brand UA / session Cookie refill a removed
        // User-Agent/Cookie on the wire.
        for ((name, value) in base) {
            if (value.isBlank() &&
                name.trim().lowercase() in removed &&
                out.keys.none { it.equals(name.trim(), true) }
            ) {
                out[name.trim()] = ""
            }
        }
        return out
    }

    /** Extract with generic fallbacks: bad/missing pattern still
     *  finds a media URL in the source instead of killing the
     *  copy — but only for a file_url alias. A bridge extract
     *  (slug/code/tier/...) whose pattern misses must fail as
     *  itself; scavenging a media URL into it binds a wrong
     *  identity and the walk dies later mislabelled. */
    private fun extractValue(
        pattern: String?,
        source: String,
        out: String? = null,
        matchIndex: Int = 0,
    ): String? {
        val wanted = matchIndex.coerceIn(0, 15)
        val cleanPattern = pattern?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPattern != null && cleanPattern.length <= MAX_PATTERN_CHARS) {
            val regex = runCatching { Regex(cleanPattern) }.getOrNull()
            if (regex != null) {
                // Candidate chains bind match_index 0,1,2... of
                // the same pattern; a missing nth match is a
                // miss for that optional group, never a silent
                // re-bind of candidate 0.
                val match = runCatching {
                    regex.findAll(source).drop(wanted).firstOrNull()
                }.getOrNull()
                if (match != null) {
                    val group = match.groupValues.drop(1)
                        .firstOrNull { it.isNotBlank() } ?: match.value
                    if (group.isNotBlank()) return group
                } else if (wanted > 0) {
                    return null
                }
            }
        }
        // Patch-key extract (seal_v2 patch list): a miss is a miss.
        // Scavenging a generic media URL from the patch list could
        // bind a poster/trailer/other patch value as the stream, so
        // fail this copy instead of guessing. The suffix-blind
        // pattern above is what lets a disguised .js/.jpg/.html
        // HLS URL bind; protocol, not suffix, decides the reader.
        if (cleanPattern != null &&
            ("m3u8_url" in cleanPattern || "video_url" in cleanPattern)
        ) return null
        if (out != null && out !in FILE_URL_ALIASES) return null
        // Pattern missing/bad/found nothing: a media URL sitting in
        // the page is the stream in the overwhelmingly common shape.
        GENERIC_MEDIA_URL.findAll(source).drop(wanted)
            .firstOrNull()?.value?.let { return it }
        if (wanted > 0) return null
        GENERIC_PROTOCOL_RELATIVE_MEDIA.find(source)?.value?.let { return it }
        // Relative media path as the whole source (spaces allowed;
        // normalisation encodes them and resolves the host).
        val trimmed = source.trim().trim('"', '\'', '<', '>')
        if (trimmed.length in 1..2048 && !trimmed.contains('\n') &&
            !trimmed.contains('<') &&
            MEDIA_SUFFIXES.any { suffix ->
                trimmed.substringBefore('?').lowercase().endsWith(suffix)
            }) return trimmed
        return null
    }

    /** Decode with alias + auto-detect; unknown never executes code. */
    private fun decodeAny(
        step: com.raddstream.app.network.models.WireRecipeStep,
        source: String,
    ): String? {
        val kind = WireRecipe.normalizeEncoding(step.encoding)
        if (kind == "aes_gcm_b64url_iv12" ||
            kind == "aes_gcm_v2_sha256_keymat"
        ) return decodeAesGcm(kind, step, source)
        if (kind == "aes_gcm") {
            // Plain label: key material names the shape. key_hex
            // wins only when valid; otherwise keymat = v2 envelope.
            // Neither = fail this copy, never guess a key.
            val hex = step.keyHex?.trim().orEmpty()
            val resolved = when {
                hex.length in setOf(32, 48, 64) &&
                    hex.all { it.digitToIntOrNull(16) != null } ->
                    "aes_gcm_b64url_iv12"
                !step.keymat.isNullOrBlank() ->
                    "aes_gcm_v2_sha256_keymat"
                else -> return null
            }
            return decodeAesGcm(resolved, step, source)
        }
        if (kind == "fillu_v1") return decodeFilluV1(source)
        if (kind == "seal_v2_sha256_xor") {
            return decodeSealV2Sha256Xor(step, source)
        }
        if (kind != null) {
            return when (kind) {
                "none" -> source.trim().takeIf { it.isNotEmpty() }
                "reverse" -> source.trim().reversed()
                    .takeIf { it.length <= WireRecipe.MAX_DECODE_OUTPUT_CHARS }
                "rot13" -> source.map { ch ->
                    when (ch) {
                        in 'a'..'z' -> 'a' + (ch - 'a' + 13) % 26
                        in 'A'..'Z' -> 'A' + (ch - 'A' + 13) % 26
                        else -> ch
                    }
                }.joinToString("")
                "hex" -> decodeHex(source)
                "html" -> decodeHtmlEntities(source)
                else -> if (kind == "packer") unpackPackedPage(source)
                    else decodeStepValue(kind, source)
            }
        }
        // Unknown encoding label: try the safe generic decodings and
        // keep the first that yields an http(s) URL.
        val trimmed = source.trim()
        for (candidate in listOf(
            decodeStepValue("url", trimmed),
            decodeStepValue("base64", trimmed),
            decodeStepValue("base64url", trimmed),
            decodeHex(trimmed),
            decodeHtmlEntities(trimmed),
        )) {
            val value = candidate?.trim().orEmpty()
            if (value.startsWith("http://", true) ||
                value.startsWith("https://", true) ||
                value.startsWith("//")) return value
        }
        return null
    }


    /**
     * Fillu/Vidly v1 payload parity with checker fillu_v1:
     * b64url(nonce12 || xor-stream), FNV-seeded xorshift.
     *
     * The payload rarely rides alone: the sources API wraps it
     * in JSON and the embed page carries it inside 45 KB of
     * HTML (31 Dec 2026 host-results JSON), so requiring the
     * whole body to start with v1. failed every real shape
     * while the bare-payload unit fixture passed. Find v1.
     * candidates in the source (bounded scan, first 8), decode
     * each, and keep the first plausible plaintext (a stream
     * URL / JSON sources shape); a decoy v1. in page text must
     * not win over the real payload. Input/output caps match
     * the AES envelope caps: a multi-source plaintext
     * legitimately exceeds the old 8K decode cap.
     */
    private fun decodeFilluV1(source: String): String? {
        if (source.length > WireRecipe.MAX_PACKER_INPUT_CHARS) return null
        val unescaped = source
            .replace("\\/", "/")
            .replace("\\u002e", ".")
            .replace("\\u002E", ".")
        val candidates = FILLU_V1_PAYLOAD.findAll(unescaped)
            .take(8)
            .map { it.value }
            .toList()
        var firstDecoded: String? = null
        for (payload in candidates) {
            if (payload.length >
                WireRecipe.MAX_AES_DECODE_INPUT_CHARS
            ) continue
            val decoded = decodeFilluV1Payload(payload) ?: continue
            if (firstDecoded == null) firstDecoded = decoded
            val lower = decoded.lowercase()
            if ("http://" in lower || "https://" in lower ||
                ".m3u8" in lower || ".mp4" in lower ||
                lower.trimStart().startsWith("{") ||
                lower.trimStart().startsWith("[")
            ) return decoded
        }
        return firstDecoded
    }

    private fun decodeFilluV1Payload(payload: String): String? {
        val raw = decodeBase64Bytes(payload.substring(3)) ?: return null
        if (raw.size <= 12) return null
        val nonce = raw.copyOfRange(0, 12)
        val data = raw.copyOfRange(12, raw.size)
        val tg = "vY7#qL2!mZ9@wK4$"
        val state = IntArray(4)
        for (n in 0 until 4) {
            var seed = (0x811c9dc5L xor (0x9e3779b9L * n)).toInt()
            for (ch in tg) seed = (seed xor ch.code) * 0x1000193
            for (b in nonce) seed = (seed xor (b.toInt() and 0xff)) * 0x1000193
            state[n] = seed
        }
        var n = state[0]; var s1 = state[1]; var l = state[2]; var a = state[3]
        var r = 0
        for (t in data.indices) {
            if ((3 and t) == 0) {
                var e = n + s1
                n = s1 xor (s1 ushr 9)
                s1 = l + (l shl 3)
                a += 1; e += a
                l = ((l shl 21) or (l ushr 11)) + e
                r = e
            }
            data[t] = (data[t].toInt() xor ((r ushr ((3 and t) * 8)) and 255)).toByte()
        }
        val decoded = String(data, Charsets.UTF_8)
        if (decoded.length >
            WireRecipe.MAX_AES_DECODE_INPUT_CHARS
        ) return null
        return decoded.takeIf {
            it.isNotBlank() && it.none { c -> c.code == 0xFFFD }
        }
    }

    /**
     * seal_v2_sha256_xor: sealed patch-list envelope, NOT AES-GCM
     * (no IV, no tag, no Cipher). Input is the bare envelope
     * {"v":2,"s":16hex,"c":64hex,"m":bound,"b":std-base64} or a
     * page carrying it under a `k` key (window.__PA_PLAY__.k /
     * {"k":{...}}), so the decode step can read page.body directly
     * with no fragile envelope-extract step. keymat rides the wire
     * (rotatable server-side, never hard-coded here). Nonce n is
     * the first in [0,m) with SHA-256(UTF8(s + decimal(n))) ==
     * hex(c) — no separator; key is SHA-256(UTF8("$s:$n:$keymat"));
     * plaintext is ciphertext XOR SHA-256(key || BE32(j))
     * keystream blocks. `b` is STANDARD base64 (+/=), lenient
     * padding repair only. `m` is hard-capped
     * ([WireRecipe.MAX_SEAL_V2_NONCE_BOUND]): a hostile envelope
     * cannot turn the nonce search into an unbounded hang. There
     * is no auth tag, so a wrong keymat yields garbage — caught
     * fail-closed: the plaintext must strict-UTF-8-decode to a
     * JSON patch list (non-empty array of arrays) or the copy
     * fails; a guessed URL is never minted.
     */
    private fun decodeSealV2Sha256Xor(
        step: com.raddstream.app.network.models.WireRecipeStep,
        source: String,
    ): String? {
        val keymat = step.keymat?.takeIf { it.isNotBlank() } ?: return null
        if (source.isEmpty() ||
            source.length > WireRecipe.MAX_PACKER_INPUT_CHARS
        ) return null
        val env = sealV2Envelope(source) ?: return null
        fun str(key: String): String? = env.get(key)
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
            ?.asString
        fun int(key: String): Int? {
            val prim = env.get(key)
                ?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
                ?: return null
            if (!prim.isNumber) return null
            val value = prim.asDouble
            if (value % 1.0 != 0.0 || value < Int.MIN_VALUE ||
                value > Int.MAX_VALUE
            ) return null
            return value.toInt()
        }
        if (int("v") != 2) return null
        // s is hashed verbatim (case preserved); c compares as bytes.
        val s = str("s") ?: return null
        val c = str("c") ?: return null
        val b = str("b")?.trim().orEmpty()
        // m absent = the observed bound; present must be integral.
        val m = if (env.has("m")) {
            int("m") ?: return null
        } else {
            WireRecipe.MAX_SEAL_V2_NONCE_BOUND
        }
        if (!s.matches(SEAL_V2_SALT) || !c.matches(SEAL_V2_TARGET)) {
            return null
        }
        if (m !in 1..WireRecipe.MAX_SEAL_V2_NONCE_BOUND) return null
        if (b.isEmpty() || b.length > WireRecipe.MAX_DECODE_INPUT_CHARS ||
            b.takeLastWhile { it == '=' }.length > 2 ||
            '=' in b.trimEnd('=')
        ) return null
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val target = ByteArray(32) { i ->
            c.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val salt = s.toByteArray(Charsets.UTF_8)
        val probe = ByteArray(salt.size + 6)
        salt.copyInto(probe)
        var nonce = -1
        for (n in 0 until m) {
            var len = salt.size
            if (n == 0) {
                probe[len++] = '0'.code.toByte()
            } else {
                var div = 1
                while (n / div >= 10) div *= 10
                while (div > 0) {
                    probe[len++] = ('0'.code + (n / div) % 10).toByte()
                    div /= 10
                }
            }
            md.update(probe, 0, len)
            if (md.digest().contentEquals(target)) {
                nonce = n
                break
            }
        }
        if (nonce < 0) return null
        val key = md.digest("$s:$nonce:$keymat".toByteArray(Charsets.UTF_8))
        val ct = decodeBase64Bytes(b, urlSafe = false) ?: return null
        if (ct.isEmpty() || ct.size > WireRecipe.MAX_DECODE_OUTPUT_CHARS) {
            return null
        }
        val pt = ByteArray(ct.size)
        var off = 0
        while (off < ct.size) {
            val j = off / 32
            md.update(key)
            md.update(
                byteArrayOf(
                    (j ushr 24).toByte(), (j ushr 16).toByte(),
                    (j ushr 8).toByte(), j.toByte(),
                ),
            )
            val ks = md.digest()
            val take = minOf(32, ct.size - off)
            for (t in 0 until take) {
                pt[off + t] = (ct[off + t].toInt() xor ks[t].toInt()).toByte()
            }
            off += take
        }
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(
                    java.nio.charset.CodingErrorAction.REPORT,
                )
                .onUnmappableCharacter(
                    java.nio.charset.CodingErrorAction.REPORT,
                )
                .decode(java.nio.ByteBuffer.wrap(pt)).toString()
        } catch (_: Exception) {
            return null
        }
        if (text.length > WireRecipe.MAX_DECODE_OUTPUT_CHARS) return null
        if (text.any {
                (it.code < 0x20 && it != '\n' && it != '\t' && it != '\r') ||
                    it.code == 0x7f || it.code == 0xFFFD
            }
        ) return null
        val patches = try {
            com.google.gson.JsonParser.parseString(text)
                .takeIf { it.isJsonArray }?.asJsonArray
        } catch (_: Exception) {
            null
        } ?: return null
        if (patches.size() == 0 || patches.any { !it.isJsonArray }) {
            return null
        }
        return text
    }

    /** Bare seal envelope, or the first `k`-keyed envelope object
     *  in a page. The first envelope-shaped candidate wins and is
     *  then validated strictly by the caller — a bad one fails the
     *  copy instead of scanning on for a luckier guess. */
    private fun sealV2Envelope(
        source: String,
    ): com.google.gson.JsonObject? {
        fun parse(text: String): com.google.gson.JsonObject? {
            if (text.length > WireRecipe.MAX_DECODE_INPUT_CHARS) return null
            return try {
                com.google.gson.JsonParser.parseString(text)
                    .takeIf { it.isJsonObject }?.asJsonObject
            } catch (_: Exception) {
                null
            }
        }
        fun isEnvelope(obj: com.google.gson.JsonObject?): Boolean =
            obj != null && obj.has("v") && obj.has("s") &&
                obj.has("c") && obj.has("b")
        val trimmed = source.trim()
        if (trimmed.startsWith("{")) {
            parse(trimmed)?.let { if (isEnvelope(it)) return it }
            // {"k":{...}} wrapper: fall through to the k scan.
        }
        var examined = 0
        for (match in SEAL_V2_K_ENVELOPE.findAll(source)) {
            if (++examined > 64) return null
            val obj = parse(match.groupValues[1]) ?: continue
            if (isEnvelope(obj)) return obj
        }
        return null
    }

    private fun decodeHex(source: String): String? {
        val text = source.trim().removePrefix("0x").filter { !it.isWhitespace() }
        if (text.isEmpty() || text.length % 2 != 0 ||
            text.length > WireRecipe.MAX_DECODE_INPUT_CHARS) return null
        if (text.any { it.digitToIntOrNull(16) == null }) return null
        val bytes = ByteArray(text.length / 2) { i ->
            text.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val decoded = String(bytes, Charsets.UTF_8)
        return decoded.takeIf { '\uFFFD' !in it }
    }

    private fun decodeHtmlEntities(source: String): String? {
        if (source.length > WireRecipe.MAX_DECODE_OUTPUT_CHARS) return null
        var out = source
            .replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&apos;", "'")
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("\\/", "/")
        out = Regex("""&#(\d{1,5});""").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.takeIf { it in 32..126 }
                ?.toChar()?.toString() ?: m.value
        }
        return out.takeIf { it.isNotBlank() }
    }

    /** JSON body with secret keys stripped (never sent), else null. */
    private fun stripSecretJsonKeys(substituted: String): String? {
        if (substituted.length > WireRecipe.MAX_JSON_BODY_CHARS) return null
        val element = runCatching {
            com.google.gson.JsonParser.parseString(substituted)
        }.getOrNull() ?: return null
        if (!element.isJsonObject) return null
        fun strip(el: com.google.gson.JsonElement, depth: Int) {
            if (depth > 4) return
            when {
                el.isJsonObject -> {
                    val obj = el.asJsonObject
                    val bad = obj.keySet().filter {
                        it.lowercase() in WireRecipe.FORBIDDEN_BODY_KEYS
                    }
                    bad.forEach { obj.remove(it) }
                    obj.entrySet().forEach { strip(it.value, depth + 1) }
                }
                el.isJsonArray -> el.asJsonArray.forEach { strip(it, depth + 1) }
                else -> Unit
            }
        }
        strip(element, 0)
        return element.toString()
            .takeIf { it.length <= WireRecipe.MAX_JSON_BODY_CHARS }
    }

    /** Final stream URL: file_url, aliases, any media-URL output,
     *  or a media URL inside a captured page. Unknown quality/size/
     *  tracks never block this — only a stream link is needed. */
    private fun selectFileUrl(outputs: Map<String, StepOutput>, lastUrl: String?): String? {
        var aliasBound = false
        for (alias in FILE_URL_ALIASES) {
            val raw = outputs[alias]?.body?.trim().orEmpty()
            if (raw.isEmpty()) continue
            aliasBound = true
            val normalized = normalizeUrl(unescapeExtracted(raw), lastUrl)
            if (normalized != null && isHttpUrl(normalized)) return normalized
        }
        // An explicitly bound but malformed stream URL fails this
        // copy; scanning pages must not resurrect a different URL
        // out of it (javascript://…/v.mp4 is not a stream).
        if (aliasBound) return null
        // Fetched-playlist mint (24 Dec team G, vixsrc app 0/30):
        // the template extracts playlist_url+token+expires and its
        // final probe GET fetches "<playlist>?token=..&expires=.."
        // (200, HLS master, segment 206), but no step binds a
        // file_url alias and the playlist path has no .m3u8 suffix,
        // so mint failed "no file_url bound" on every proven unit
        // while the checker (which plays the probe URL directly)
        // marked them proven. A fetched output whose body IS a
        // playlist, or whose final URL is a media file, is the
        // minted stream: return its final URL (token query and
        // redirects intact). First in step order wins: master
        // before any variant probe, so audio groups and the
        // quality ladder survive. A refusal status never mints.
        for ((name, output) in outputs.entries) {
            if (name in SEED_NAMES) continue
            val fetched = output.url?.trim().orEmpty()
            if (!isHttpUrl(fetched)) continue
            if (output.status !in 200..206) continue
            val isPlaylist = output.body.trimStart()
                .startsWith("#EXTM3U")
            if (!isPlaylist && !isMediaUrl(fetched)) continue
            val normalized = normalizeUrl(fetched, lastUrl)
            if (normalized != null && isHttpUrl(normalized)) {
                return normalized
            }
        }
        // Any other output that IS a media URL (last bound wins by
        // map order is not guaranteed, so prefer media extensions).
        val mediaOutputs = outputs.entries
            .filter { it.key !in SEED_NAMES }
            .mapNotNull { (_, output) ->
                val raw = unescapeExtracted(output.body.trim())
                val normalized = normalizeUrl(raw, lastUrl)
                normalized?.takeIf { isHttpUrl(it) && isMediaUrl(it) }
            }
        mediaOutputs.lastOrNull()?.let { return it }
        for ((name, output) in outputs.entries.reversed()) {
            if (name in SEED_NAMES) continue
            // A JSON patch-list output (seal_v2 plain) is
            // structured data: its stream URL must bind via the
            // patch-key extract, never by scavenging the first
            // media URL in the list (poster/trailer/other patch
            // values would mint as the stream).
            if (output.body.trimStart().startsWith("[[")) continue
            val found = GENERIC_MEDIA_URL.find(output.body)?.value
                ?: GENERIC_PROTOCOL_RELATIVE_MEDIA.find(output.body)?.value
                ?: continue
            val normalized = normalizeUrl(unescapeExtracted(found), lastUrl)
            if (normalized != null && isHttpUrl(normalized)) return normalized
        }
        return null
    }

    /** First http(s) URL bound under a sidecar alias, normalised
     *  against the last bridge page like file_url. */
    private fun selectSidecarUrl(
        outputs: Map<String, StepOutput>, lastUrl: String?, aliases: Set<String>,
    ): String? {
        for (alias in aliases) {
            val raw = outputs[alias]?.body?.trim().orEmpty()
            if (raw.isEmpty()) continue
            val normalized = normalizeUrl(unescapeExtracted(raw), lastUrl)
            if (normalized != null && isHttpUrl(normalized)) return normalized
        }
        return null
    }

    private fun isMediaUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return MEDIA_SUFFIXES.any { path.endsWith(it) }
    }

    /**
     * Normalise a step/stream URL: protocol-relative, relative to
     * the last page/referer, escaped slashes/entities, and spaces
     * in the path (encoded). A space in the HOST stays invalid.
     */
    private fun normalizeUrl(raw: String, base: String?): String? {
        var url = unescapeExtracted(raw.trim().trim('"', '\'', '<', '>', '`'))
        if (url.isEmpty()) return null
        if (url.startsWith("//")) url = "https:$url"
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            val resolved = base?.let { resolveUrl(it, url) } ?: return null
            url = resolved
            if (url.startsWith("//")) url = "https:$url"
        }
        // Encode spaces only after the authority.
        val authorityEnd = url.indexOf('/', url.indexOf("://") + 3)
        if (authorityEnd >= 0) {
            url = url.substring(0, authorityEnd) +
                url.substring(authorityEnd).replace(" ", "%20")
        }
        // Extract-minted cleartext (31 Dec 2026): normalizeUrl is the
        // choke point for file/audio/subtitle selection, extract/decode
        // binds, step fetch URLs and redirect Locations, so the generic
        // http->https upgrade for named hosts lives here once, not per
        // step type (json_renditions-only fix 2eae4aaf left every other
        // shape minting http:// into the release cleartext block).
        return com.raddstream.app.network.models.WireText
            .upgradeCleartextUrl(url)
    }

    /** Hosts embed URLs escaped (JSON slash, HTML amp, unicode escapes); a minted
     * URL with escapes 404s in the player. Unescape extract output only. */
    private fun unescapeExtracted(v: String): String {
        var out = v.replace("\\/", "/").replace("&amp;", "&")
        out = Regex("\\\\u([0-9a-fA-F]{4})").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        return out
    }

    /**
     * One HTTP step, manual redirects (loop-safe, up to
     * [MAX_REDIRECTS]). Play-first status handling: any 2xx is
     * captured even if expect_status named another code; an
     * expected error code is captured; an unexpected 4xx/5xx whose
     * body still carries a usable page/link is captured for the
     * extract step (403/404/429 with no usable body fail this copy
     * at once so fallback/seed-retry moves on).
     */
    private fun isTransientStepFailure(f: RecipeFailure): Boolean =
        f.errorClass == RecipeErrorClass.NETWORK ||
            f.errorClass == RecipeErrorClass.TIMEOUT ||
            (f.errorClass == RecipeErrorClass.HTTP_STATUS &&
                // 403 only reaches here when step retries hint set.
                (f.httpStatus == 403 || f.httpStatus == 409 ||
                    f.httpStatus == 429 || f.httpStatus in 500..599))

    private suspend fun runStepHttp(
        url: String,
        method: String,
        fields: Map<String, String>?,
        jsonBody: String? = null,
        rawBody: String? = null,
        rawContentType: String? = null,
        headers: Map<String, String>,
        followRedirects: Boolean,
        expectStatus: List<Int>?,
        stepNo: Int,
        transport: RecipeTransport,
        allowErrorBody: Boolean = true,
        maxBodyBytes: Int? = null,
        diagnosticsHost: String? = null,
    ): StepResult {
        var currentUrl = url
        // Mutable per-hop base: a cross-origin redirect must not
        // carry this step's token/Origin identity to the new host.
        var hopBase = headers
        var currentMethod = method
        var currentFields = fields
        var currentJsonBody = jsonBody
        var currentRawBody = rawBody
        var hops = 0
        val visited = HashSet<String>()
        while (true) {
            if (!visited.add(currentUrl)) {
                return StepResult.Failed(
                    RecipeFailure(
                        RecipeErrorClass.HTTP_STATUS, stepNo,
                        detail = "redirect loop",
                    ),
                )
            }
            // Header lane (24 Dec 2026): session cookies ride every
            // step and every redirect hop, per hop host — a bridge
            // that sets a session cookie then gates the next step (or
            // the media) on it minted fine and played never. Learned
            // cookies live only in the in-memory session jar, never
            // in minted headers (those persist to disk for downloads).
            val hopHeaders = if (
                hopBase.keys.none { it.equals("Cookie", ignoreCase = true) }
            ) {
                CookieSessionStore.shared.cookiesFor(currentUrl)
                    ?.let { hopBase + ("Cookie" to it) } ?: hopBase
            } else {
                hopBase
            }
            val response = try {
                transport.fetch(
                    RecipeHttpRequest(
                        url = currentUrl,
                        method = currentMethod,
                        headers = hopHeaders,
                        formFields = currentFields,
                        jsonBody = currentJsonBody,
                        rawBody = currentRawBody,
                        rawContentType = rawContentType,
                        maxBodyBytes = maxBodyBytes,
                        diagnosticsHost = diagnosticsHost,
                    ),
                )
            } catch (e: RecipeTimeoutException) {
                return StepResult.Failed(
                    RecipeFailure(
                        RecipeErrorClass.TIMEOUT, stepNo,
                        detail = e.message,
                        // Names actually sent; a synthetic transport
                        // that names none falls back to this hop's
                        // header names (+ the transport's UA).
                        headerNames = e.headerNames.ifEmpty {
                            hopHeaders.filterValues { it.isNotBlank() }.keys.toList() + "User-Agent"
                        },
                    ),
                )
            } catch (e: RecipeNetworkException) {
                return StepResult.Failed(
                    RecipeFailure(
                        RecipeErrorClass.NETWORK, stepNo,
                        detail = e.message,
                        headerNames = e.headerNames.ifEmpty {
                            hopHeaders.filterValues { it.isNotBlank() }.keys.toList() + "User-Agent"
                        },
                    ),
                )
            } catch (e: IOException) {
                return StepResult.Failed(
                    RecipeFailure(RecipeErrorClass.NETWORK, stepNo, detail = e.message),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Bad URL/header shape: fail this copy only, never
                // crash the title. Class name only (no token URLs).
                return StepResult.Failed(
                    RecipeFailure(
                        RecipeErrorClass.INVALID_RECIPE, stepNo,
                        detail = e.javaClass.simpleName,
                    ),
                )
            }
            // Harvest Set-Cookie from EVERY hop, redirects included.
            runCatching {
                val setCookie = response.headers.entries
                    .firstOrNull { "set-cookie".equals(it.key, ignoreCase = true) }
                    ?.value.orEmpty()
                if (setCookie.isNotEmpty()) {
                    CookieSessionStore.shared.storeFromSetCookie(currentUrl, setCookie)
                }
            }
            val status = response.status
            if (followRedirects && status in REDIRECT_STATUSES && hops < MAX_REDIRECTS) {
                val location = response.header("Location")?.trim()
                if (!location.isNullOrBlank()) {
                    val resolved = normalizeUrl(location, currentUrl)
                    if (resolved == null || !isHttpUrl(resolved) ||
                        resolved.length > WireRecipe.MAX_URL_CHARS
                    ) {
                        return StepResult.Failed(
                            RecipeFailure(
                                RecipeErrorClass.INVALID_RECIPE, stepNo,
                                detail = "redirect target is not http(s)",
                            ),
                        )
                    }
                    // Browser/OkHttp redirect shape: 303 always, and
                    // 301/302 after POST, become GET with no body.
                    // Re-sending the POST body to the landed page is
                    // a shape gated bridges refuse.
                    if (status == 303 ||
                        ((status == 301 || status == 302) &&
                            currentMethod.equals("POST", ignoreCase = true))
                    ) {
                        currentMethod = "GET"
                        currentFields = null
                        currentJsonBody = null
                        currentRawBody = null
                    }
                    // Cross-origin hop (scheme/host/port change,
                    // https->http downgrade included): strip
                    // secret-named headers (the bound step token)
                    // and Origin, and reduce Referer to the prior
                    // origin. Same-origin hops keep full identity;
                    // the cookie jar already re-scopes per hop host.
                    if (originOf(resolved) != originOf(currentUrl)) {
                        hopBase = hopBase.filterKeys { name ->
                            !WireRecipe.isSecretHeaderName(name) &&
                                !name.equals("Origin", ignoreCase = true)
                        }.mapValues { (name, value) ->
                            // A blank Referer is the removal
                            // marker: reducing it to the prior
                            // origin re-invented the header on
                            // the cross-origin hop.
                            if (name.equals("Referer", ignoreCase = true) &&
                                value.isNotBlank()
                            ) {
                                originOf(currentUrl)?.plus("/") ?: value
                            } else {
                                value
                            }
                        }
                    }
                    currentUrl = resolved
                    hops++
                    continue
                }
            }
            val expected = expectStatus.orEmpty()
            // Team B vixsrc: a 401/403/429 refusal page contains
            // https links, was captured as usable, extract then
            // failed as extract_failed — beacon/report blamed the
            // recipe shape, not the HTTP refusal. Refusal statuses
            // capture only a real playlist body (or expect_status),
            // except a 401/403 page carrying a DIRECT media link
            // (.mp4/.mkv/.m3u8/.webm/.mov): that link is the mint,
            // a generic help link is not. 429 stays strict: rate
            // limit skips the copy at once.
            val usableErrorBody = allowErrorBody && status in 400..599 &&
                response.body.length > 80 &&
                if (status == 429) {
                    response.body.contains("#EXTM3U")
                } else if (status in setOf(401, 403)) {
                    response.body.contains("#EXTM3U") ||
                        GENERIC_MEDIA_URL.containsMatchIn(response.body)
                } else {
                    response.body.contains("http://") ||
                        response.body.contains("https://") ||
                        response.body.contains("#EXTM3U")
                }
            val captured = status in 200..299 ||
                status in expected ||
                (status in REDIRECT_STATUSES && !followRedirects) ||
                usableErrorBody
            if (!captured) {
                return StepResult.Failed(
                    RecipeFailure(
                        RecipeErrorClass.HTTP_STATUS, stepNo,
                        httpStatus = status,
                        // Identity truth (names only): was Referer/
                        // Origin/Cookie present on the refused step?
                        // Timeout/network already carry this; an
                        // HTTP refusal (409 step 2) carried none, so
                        // diagnostics could not tell identity loss
                        // from a dead copy.
                        headerNames = hopHeaders
                            .filterValues { it.isNotBlank() }
                            .keys.toList() + "User-Agent",
                    ),
                )
            }
            return StepResult.Captured(response, currentUrl)
        }
    }

    /**
     * Replace `${name}`, `${name:-default}`, `${name|default}` and
     * `{{name}}` forms from outputs/seeds; null when a var is
     * unbound with no default. A bare `$name` substitutes only
     * when that name is actually bound.
     */
    private fun substitute(
        template: String,
        outputs: Map<String, StepOutput>,
    ): String? {
        var missing = false
        var out = VAR_PATTERN.replace(template) { match ->
            val name = match.groupValues[1].ifEmpty { match.groupValues[3] }
            val fallback = match.groupValues[2].ifEmpty { match.groupValues[4] }
            val value = outputs[name]?.body
            when {
                value != null -> value
                fallback.isNotEmpty() -> fallback
                else -> { missing = true; "" }
            }
        }
        if (missing) return null
        out = BARE_VAR_PATTERN.replace(out) { match ->
            outputs[match.groupValues[1]]?.body ?: match.value
        }
        return out
    }

    /** Substitute with unbound vars as empty (JSON body templates). */
    private fun substituteOrEmpty(
        template: String,
        outputs: Map<String, StepOutput>,
    ): String {
        var out = VAR_PATTERN.replace(template) { match ->
            val name = match.groupValues[1].ifEmpty { match.groupValues[3] }
            val fallback = match.groupValues[2].ifEmpty { match.groupValues[4] }
            outputs[name]?.body ?: fallback
        }
        out = BARE_VAR_PATTERN.replace(out) { match ->
            outputs[match.groupValues[1]]?.body ?: match.value
        }
        return out
    }

    /**
     * URL substitution: unbound vars in the QUERY are dropped with
     * their parameter (optional params must not kill a copy);
     * unbound vars in the path still fail the step.
     */
    private fun substituteUrl(
        template: String,
        outputs: Map<String, StepOutput>,
    ): String? {
        substitute(template, outputs)?.let { return it }
        val qIndex = template.indexOf('?')
        if (qIndex < 0) return null
        val head = substitute(template.substring(0, qIndex), outputs) ?: return null
        val kept = template.substring(qIndex + 1).split('&').filter { param ->
            substitute(param, outputs) != null
        }.mapNotNull { substitute(it, outputs) }
        return if (kept.isEmpty()) head else head + "?" + kept.joinToString("&")
    }

    // ---- json_renditions op (31 Dec 2026, unified NASA/IA/PeerTube) ----
    // Mirror of checker jr_pick: same filter/rank/band rules, every
    // field name/rank/pattern is backend template data. Exact height
    // only from height_field; label/token heights stay claimed.
    private data class JrRow(
        val url: String, val name: String, val ext: String,
        val token: String?, val label: String?,
        val exactHeight: Int?, val claimedHeight: Int?,
        val width: Int?, val sizeBytes: Long?, val format: String?,
        val deprio: Int,
    )

    private fun jrGet(el: com.google.gson.JsonElement?,
                      path: String?): com.google.gson.JsonElement? {
        var cur = el ?: return null
        for (part in path.orEmpty().split('.')) {
            if (part.isEmpty()) continue
            cur = when {
                cur.isJsonObject -> cur.asJsonObject.get(part) ?: return null
                cur.isJsonArray && part.toIntOrNull() != null -> {
                    val i = part.toInt()
                    if (i in 0 until cur.asJsonArray.size())
                        cur.asJsonArray.get(i) else return null
                }
                else -> return null
            }
        }
        return cur
    }

    private fun jrNum(el: com.google.gson.JsonElement?): Long? {
        if (el == null || !el.isJsonPrimitive) return null
        val p = el.asJsonPrimitive
        return when {
            p.isNumber -> runCatching { p.asLong }.getOrNull()
            p.isString && p.asString.trim().matches(Regex("\\d{1,15}")) ->
                p.asString.trim().toLongOrNull()
            else -> null
        }
    }

    private fun jrFirstNum(item: com.google.gson.JsonElement,
                           paths: List<String?>?): Long? {
        for (path in paths.orEmpty()) {
            jrNum(jrGet(item, path))?.let { return it }
        }
        return null
    }

    private fun jrEncodeUrl(url: String): String {
        // Percent-encode spaces/control/non-ASCII after the authority;
        // existing %XX preserved (never double-encoded).
        val authEnd = url.indexOf('/', url.indexOf("://") + 3)
        if (authEnd < 0) return url
        val head = url.substring(0, authEnd)
        val tail = url.substring(authEnd)
        val sb = StringBuilder(head)
        for (ch in tail) {
            if (ch.code in 33..126 && ch != '"' && ch != '<' &&
                ch != '>' && ch != '\\' && ch != '^' && ch != '`' &&
                ch != '{' && ch != '|' && ch != '}'
            ) sb.append(ch)
            else for (b in ch.toString().toByteArray(Charsets.UTF_8))
                sb.append("%%%02X".format(b.toInt() and 0xff))
        }
        return sb.toString()
    }

    /** Returns (pickUrl, rows, subtitleUrls) or null on honest miss. */
    private fun jsonRenditionsPick(
        body: String,
        spec: com.raddstream.app.network.models.JsonRenditionsSpec,
        band: String,
        baseUrl: String?,
        substituteVar: (String) -> String?,
    ): Triple<String, List<JrRow>, List<String>>? {
        val root = runCatching {
            com.google.gson.JsonParser.parseString(body)
        }.getOrNull() ?: return null
        var items: com.google.gson.JsonArray? = null
        for (path in spec.itemsPaths.orEmpty()) {
            val got = if (path.isNullOrEmpty()) root else jrGet(root, path)
            if (got != null && got.isJsonArray && got.asJsonArray.size() > 0) {
                items = got.asJsonArray
                break
            }
        }
        val arr = items ?: return null  // honest miss (dead IA id)
        if (arr.size() > 1024) return null
        val exts = spec.extensions.orEmpty().filterNotNull()
            .map { it.lowercase().removePrefix(".") }
        if (exts.isEmpty()) return null
        val subExts = spec.subtitleExtensions.orEmpty().filterNotNull()
            .map { it.lowercase().removePrefix(".") }
        val tokenRank = spec.tokenRank.orEmpty().filterNotNull()
            .map { it.lowercase() }
        val excludeTokens = spec.excludeTokens.orEmpty().filterNotNull()
            .map { it.lowercase() }.toSet()
        val fmtRank = spec.formatRank.orEmpty()
            .mapKeys { it.key.lowercase() }
        fun compileAll(patterns: List<String?>?): List<Regex> =
            patterns.orEmpty().filterNotNull().mapNotNull {
                runCatching { Regex(it, RegexOption.IGNORE_CASE) }
                    .getOrNull()
            }
        val excl = compileAll(spec.excludePatterns)
        val deprio = compileAll(spec.deprioritizePatterns)
        val tokRe = spec.tokenPattern?.let {
            runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull()
        }
        val hRe = spec.heightPattern?.let {
            runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull()
        }
        val allowed = spec.allowedHosts.orEmpty().filterNotNull()
            .mapNotNull { substituteVar(it)?.lowercase() }.toSet()
        val rows = ArrayList<JrRow>()
        val subtitles = ArrayList<String>()
        fun extOf(name: String): String =
            Regex("\\.([A-Za-z0-9]{2,8})(?:[?#].*)?$").find(name)
                ?.groupValues?.get(1)?.lowercase().orEmpty()
        for (rawItem in arr) {
            val item = when {
                rawItem.isJsonObject -> rawItem
                rawItem.isJsonPrimitive && rawItem.asJsonPrimitive.isString ->
                    com.google.gson.JsonObject().apply {
                        addProperty("_url", rawItem.asString)
                    }
                else -> continue
            }
            var name = jrGet(item, spec.nameField)
                ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            var rawUrl = ""
            if (!spec.urlTemplate.isNullOrBlank()) {
                if (name.isEmpty()) continue
                val quoted = java.net.URLEncoder.encode(name, "UTF-8")
                    .replace("+", "%20")
                rawUrl = substituteVar(
                    spec.urlTemplate.replace("{name}", quoted)) ?: continue
            } else {
                rawUrl = (jrGet(item, spec.urlField)
                    ?: jrGet(item, "_url"))
                    ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (name.isEmpty()) name = rawUrl.substringBefore('?')
                    .substringAfterLast('/')
            }
            if (rawUrl.isBlank()) continue
            var url = if (rawUrl.startsWith("http://", true) ||
                rawUrl.startsWith("https://", true) ||
                rawUrl.startsWith("//")
            ) rawUrl else baseUrl?.let { resolveUrl(it, rawUrl) } ?: continue
            if (url.startsWith("//")) url = "https:$url"
            // Plain-http rendition hrefs (31 Dec 2026 NASA device
            // FAIL: manifest hrefs are http://, checker followed
            // the http->https redirect and proved the host, but a
            // release build's network-security config blocks
            // cleartext to every media host, so the probe died
            // class=network http=0 mintedOk=true before any byte).
            // Upgrade the scheme like the protocol-relative case
            // above; an http-only rendition is already unfetchable
            // in release, and the checker mirrors this so its
            // probe judges the exact URL the app will fetch.
            url = com.raddstream.app.network.models.WireText
                .upgradeCleartextUrl(url)
            if (spec.encodeUrl == true) url = jrEncodeUrl(url)
            val ext = extOf(name).ifEmpty { extOf(url) }
            if (ext in subExts) {
                subtitles += url
                continue
            }
            if (ext !in exts) continue
            val hay = "$name $url"
            if (excl.any { it.containsMatchIn(hay) }) continue
            val token = tokRe?.let {
                it.find(name)?.groupValues?.getOrNull(1)
                    ?: it.find(url)?.groupValues?.getOrNull(1)
            }?.lowercase()
            if (token != null && token in excludeTokens) continue
            val exactH = jrFirstNum(item, spec.heightField)?.toInt()
            if (exactH != null && exactH <= 0) continue  // audio-only
            val label = jrGet(item, spec.labelField)
                ?.takeIf { it.isJsonPrimitive }?.asString
                ?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            val claimedH = label?.let {
                Regex("(\\d{3,4})p").matchEntire(it)
                    ?.groupValues?.get(1)?.toIntOrNull()
            } ?: hRe?.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
            rows += JrRow(
                url = url, name = name, ext = ext, token = token,
                label = label, exactHeight = exactH,
                claimedHeight = claimedH,
                width = jrFirstNum(item, spec.widthField)?.toInt(),
                sizeBytes = jrFirstNum(item, spec.sizeField),
                format = jrGet(item, spec.formatField)
                    ?.takeIf { it.isJsonPrimitive }?.asString,
                deprio = if (deprio.any { it.containsMatchIn(hay) }) 1 else 0,
            )
        }
        if (rows.isEmpty()) return null
        if (rows.size > (spec.maxRenditions ?: 64).coerceIn(1, 64)) {
            return null
        }
        val sorted = rows.sortedWith(compareBy(
            { it.deprio },
            { exts.indexOf(it.ext) },
            { -(it.exactHeight ?: 0) },
            { (it.token?.let { t -> tokenRank.indexOf(t) } ?: -1)
                .let { i -> if (i < 0) tokenRank.size else i } },
            { -(fmtRank[it.format?.lowercase()] ?: 0) },
            { -(it.sizeBytes ?: 0L) },
            { it.name },
        ))
        val bandClean = band.trim().lowercase()
        val bandH = Regex("(\\d{3,4})p").matchEntire(bandClean)
            ?.groupValues?.get(1)?.toIntOrNull()
        var pick: JrRow? = null
        if (bandH != null) {
            // 1. Label category exact (1080p label, 804 exact separate).
            pick = sorted.firstOrNull { it.label == bandClean }
            // 2. Claimed token cap (NASA 720p -> large, else below).
            val capTok = spec.bandTokenCap?.get(bandClean)?.lowercase()
            if (pick == null && capTok != null) {
                pick = sorted.firstOrNull { it.token == capTok }
                if (pick == null && capTok in tokenRank) {
                    val ci = tokenRank.indexOf(capTok)
                    pick = sorted.firstOrNull { r ->
                        val t = r.token
                        t != null && t in tokenRank &&
                            tokenRank.indexOf(t) > ci
                    } ?: sorted.first()
                }
            }
            // 3. Exact height nearest at-or-below, else lowest above.
            if (pick == null && sorted.any { it.exactHeight != null }) {
                val withH = sorted.filter { it.exactHeight != null }
                val under = withH.filter { it.exactHeight!! <= bandH }
                val target = if (under.isNotEmpty())
                    under.maxOf { it.exactHeight!! }
                else withH.minOf { it.exactHeight!! }
                pick = withH.first { it.exactHeight == target }
            }
            // 4. Claimed height, never relabelled exact.
            if (pick == null && sorted.any { it.claimedHeight != null }) {
                val withH = sorted.filter { it.claimedHeight != null }
                val under = withH.filter { it.claimedHeight!! <= bandH }
                val target = if (under.isNotEmpty())
                    under.maxOf { it.claimedHeight!! }
                else withH.minOf { it.claimedHeight!! }
                pick = withH.first { it.claimedHeight == target }
            }
        }
        val chosen = pick ?: sorted.first()
        if (!isHttpUrl(chosen.url)) return null
        val host = runCatching { java.net.URI(chosen.url).host }
            .getOrNull()?.lowercase()
        if (allowed.isNotEmpty() && host !in allowed) return null
        return Triple(chosen.url, sorted, subtitles)
    }

    /**
     * Read an extract source: `<var>`, `<var>.body`,
     * `<var>.headers.<Name>`, `<var>.header.<Name>`,
     * `<var>.status`, `<var>.url`; missing source = last output.
     * Secret response headers are never pickable.
     */
    private fun resolveSource(
        from: String?,
        outputs: Map<String, StepOutput>,
        lastOut: String?,
    ): String? {
        val clean = from?.trim().orEmpty()
        if (clean.isEmpty()) {
            return lastOut?.let { outputs[it]?.body }
                ?: outputs.entries.lastOrNull { it.key !in SEED_NAMES }?.value?.body
        }
        val parts = clean.split('.')
        val output = outputs[parts[0]] ?: return null
        if (parts.size < 2) return output.body
        return when (parts[1].lowercase()) {
            "body", "text", "content", "value" -> output.body
            "status", "code" -> output.status.takeIf { it > 0 }?.toString()
            "url", "final_url", "location_url" -> output.url
            "headers", "header" -> {
                if (parts.size < 3) return null
                val name = parts.drop(2).joinToString("-")
                if (WireRecipe.isSecretHeaderName(name)) return null
                for ((key, values) in output.headers) {
                    if (key.equals(name, ignoreCase = true)) {
                        return values.firstOrNull()
                    }
                }
                null
            }
            else -> output.body
        }
    }

    /**
     * A bound step / redirect / minted file URL is safe only when it
     * really parses as http(s) with a host — a bare prefix check let
     * `https://exa mple/v.mp4` or `https://` mint, and that bad URL
     * then reached the player/downloader. Parse with OkHttp, the
     * same parser the transport and downloader use: unparseable
     * fails this copy only, the next ranked copy is tried.
     */
    private fun isHttpUrl(url: String): Boolean {
        if (url.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return false
        // Empty authority (https:///v.mp4): OkHttp collapses the extra
        // slash and reads v.mp4 as the host — a malformed minted URL
        // must fail this copy, never reach player or download.
        val authorityStart = url.indexOf("://")
        if (authorityStart < 0) return false
        val firstAuthorityChar = url.getOrNull(authorityStart + 3)
        if (firstAuthorityChar == null || firstAuthorityChar in "/?#") return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        return (parsed.scheme == "http" || parsed.scheme == "https") &&
            parsed.host.isNotBlank()
    }

    /** Resolve a redirect Location against the request URL. */
    private fun resolveUrl(base: String, location: String): String {
        if (location.startsWith("http://") || location.startsWith("https://")) return location
        return try {
            java.net.URL(java.net.URL(base), location).toString()
        } catch (_: Exception) {
            location
        }
    }

    /**
     * 3864: parse a substituted JSON body template and re-serialise
     * it canonically. Null (step fails invalid) when it is not a
     * JSON object, is over cap, or names a secret key at any depth.
     * Internal-visible via companion for unit tests.
     */
    private fun canonicalJsonBody(substituted: String): String? =
        canonicalRecipeJsonBody(substituted)

    /** 3864 decode step, capped + strict. See companion. */
    private fun decodeStepValue(encoding: String, source: String): String? =
        decodeRecipeValue(encoding, source)

    /** The outcome of one HTTP step: capture it, or report the failure. */
    private sealed interface StepResult {
        data class Captured(
            val response: RecipeHttpResponse,
            val finalUrl: String,
        ) : StepResult
        data class Failed(val failure: RecipeFailure) : StepResult
    }

    companion object {
        val VAR_PATTERN: Regex =
            Regex("""\$\{([A-Za-z0-9_]+)(?:(?::-|\|)([^}]*))?\}|\{\{([A-Za-z0-9_]+)(?:(?::-|\|)([^}]*))?\}\}""")
        val BARE_VAR_PATTERN: Regex = Regex("""\$([A-Za-z][A-Za-z0-9_]*)""")
        val REDIRECT_STATUSES: Set<Int> = setOf(301, 302, 303, 307, 308)
        const val MAX_REDIRECTS: Int = 10
        const val MAX_STEP_DELAY_MS: Long = 3_000L
        const val MAX_TOTAL_DELAY_BUDGET_MS: Long = 10_000L
        const val MAX_FIELDS: Int = 32
        const val MAX_FIELD_VALUE_CHARS: Int = 8_192
        const val MAX_PATTERN_CHARS: Int = 2_048
        /** Recipe identity headers that ride to the final media request
         *  when output_headers named none (Lane B, 24 Dec 2026). */
        // Client hints ride media (same browser identity);
        // Sec-Fetch-*/Upgrade are navigation-shaped (document/
        // iframe) and stay on mint steps, never the media file.
        val IDENTITY_HEADER_NAMES: Set<String> = setOf(
            "user-agent", "referer", "origin", "accept", "accept-language",
            "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform",
        )
        const val MAX_EXPANDED_STEPS: Int = 64
        /** Pure probe step read cap / Range slice (see mint loop). */
        const val PROBE_STEP_MAX_BODY_BYTES: Int = 8192
        val BODY_METHODS: Set<String> = setOf("POST", "PUT", "PATCH", "DELETE")
        val KNOWN_METHODS: Set<String> =
            setOf("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        val KNOWN_CONTAINERS: Set<String> =
            setOf("mp4", "m4v", "mkv", "webm", "mov", "ts", "m2ts", "mts", "avi",
                "mpg", "mpeg", "3gp", "flv", "wmv", "ogv", "m3u8", "mpd")
        val MEDIA_SUFFIXES: List<String> = listOf(
            ".m3u8", ".mpd", ".mp4", ".m4v", ".mkv", ".webm", ".mov", ".ts",
            ".m2ts", ".mts", ".avi", ".mpg", ".mpeg", ".3gp", ".flv", ".wmv",
            ".ogv",
        )
        val FILE_URL_ALIASES: Set<String> = setOf(
            "file_url", "fileUrl", "stream_url", "video_url", "final_url",
            "play_url", "media_url", "hls_url", "url", "link", "src",
            "stream", "video", "hls", "file",
        )
        val AUDIO_URL_ALIASES: Set<String> = setOf(
            "audio_url", "audioUrl", "audio_stream", "audio_link", "audio_src",
        )
        val SUBTITLE_URL_ALIASES: Set<String> = setOf(
            "subtitle_url", "subtitleUrl", "sub_url", "caption_url",
            "captions_url", "srt_url", "vtt_url",
        )
        val SEED_NAMES: Set<String> = setOf(
            "band", "quality", "resolution", "tier", "quality_label",
            "height", "quality_height", "band_num", "width", "protocol",
            "format", "container", "ext", "type", "language", "lang",
            "audio_language", "subtitle_language", "locale",
            "accept_language", "user_agent", "ua", "timestamp", "ts",
            "time", "now", "timestamp_ms", "random", "rand", "nonce",
            "attempt", "referer", "referrer", "origin", "host", "domain",
            "copy_id", "link_id", "recipe_id", "version",
        )
        /** seal_v2_sha256_xor envelope shapes: 16-hex salt,
         *  64-hex nonce target, flat `k`-keyed envelope object
         *  (fields are hex/base64, so no braces inside `b`). */
        val SEAL_V2_SALT: Regex = Regex("[0-9a-fA-F]{16}")
        val SEAL_V2_TARGET: Regex = Regex("[0-9a-fA-F]{64}")
        val SEAL_V2_K_ENVELOPE: Regex = Regex(
            """(?:"k"|'k'|\bk)\s*[:=]\s*(\{[^{}]*\})""",
        )
        /** fillu_v1 payload token inside a JSON/page body. */
        val FILLU_V1_PAYLOAD: Regex = Regex(
            """v1\.[A-Za-z0-9_-]{16,}={0,2}""",
        )
        val GENERIC_MEDIA_URL: Regex = Regex(
            """https?://[^\s"'<>\\]+?\.(?:m3u8|mpd|mp4|m4v|mkv|webm|mov|ts|m2ts|mts|avi|mpg|mpeg|3gp|flv|wmv|ogv)(?:\?[^\s"'<>\\]*)?""",
            RegexOption.IGNORE_CASE,
        )
        val GENERIC_PROTOCOL_RELATIVE_MEDIA: Regex = Regex(
            """(?<![A-Za-z0-9:])//[^\s"'<>\\]+?\.(?:m3u8|mpd|mp4|m4v|mkv|webm|mov|ts|m2ts|mts|avi|mpg|mpeg|3gp|flv|wmv|ogv)(?:\?[^\s"'<>\\]*)?""",
            RegexOption.IGNORE_CASE,
        )

        /**
         * 3864: canonical JSON POST body, or null when unsafe.
         * Object only (Filepress shape), secret keys refused at any
         * depth, size capped before and after re-serialisation.
         */
        internal fun canonicalRecipeJsonBody(substituted: String): String? {
            if (substituted.length > WireRecipe.MAX_JSON_BODY_CHARS) return null
            val element = try {
                com.google.gson.JsonParser.parseString(substituted)
            } catch (_: Exception) {
                return null
            }
            if (!element.isJsonObject) return null
            fun secretKey(el: com.google.gson.JsonElement, depth: Int): Boolean {
                if (depth > 4) return true
                return when {
                    el.isJsonObject -> el.asJsonObject.entrySet().any { (k, v) ->
                        k.lowercase() in WireRecipe.FORBIDDEN_BODY_KEYS ||
                            secretKey(v, depth + 1)
                    }
                    el.isJsonArray -> el.asJsonArray.any { secretKey(it, depth + 1) }
                    else -> false
                }
            }
            if (secretKey(element, 0)) return null
            val canonical = element.toString()
            return canonical.takeIf { it.length <= WireRecipe.MAX_JSON_BODY_CHARS }
        }

        /**
         * 3864: strict capped decode for the decode step.
         * base64/base64url: alphabet-checked, padding repaired,
         * UTF-8 output with no control chars. url: percent-decoding
         * only (`+` stays `+`). Null on any violation — a decode
         * that half-works must never mint a guessed URL.
         * Pure Kotlin: java.util.Base64 needs API 26, minSdk is 23.
         */
        internal fun decodeRecipeValue(encoding: String, source: String): String? {
            val input = source.trim()
            if (input.isEmpty() || input.length > WireRecipe.MAX_DECODE_INPUT_CHARS) {
                return null
            }
            val kind = WireRecipe.normalizeEncoding(encoding) ?: return null
            val decoded = when (kind) {
                "base64", "base64url" ->
                    decodeBase64Strict(input, urlSafe = kind == "base64url")
                "url" -> decodePercentStrict(input)
                "none" -> input
                "reverse" -> input.reversed()
                else -> null
            } ?: return null
            if (decoded.length > WireRecipe.MAX_DECODE_OUTPUT_CHARS) return null
            if (decoded.any { it.code < 0x20 || it.code == 0x7f }) return null
            return decoded
        }

        /**
         * 18 Dec packer lane: Dean-Edwards p/a/c/k/e/d unpack,
         * ported cleanly from the old resolver logic
         * (host_resolvers.unpack_packed_js / find_packed_config).
         * Pure whole-word substitution, highest index first, empty
         * keys skipped — the packer's own loop, with NO JS eval:
         * the page script is parsed as data, never executed.
         * Strict caps on input/payload/keys/count/output and a
         * count x payload work budget; any violation returns null
         * and the step fails honestly. Unlocks StreamHG/EarnVids
         * and the old packer families (pkembed, vibuxer,
         * streamwish, vidhide, lplaygo, vkspeed, iqsmart,
         * theneozen, mxdrop) with one generic step.
         */
        internal fun unpackPackedPage(html: String): String? =
            unpackPackedPage(html, multiBlock = true)

        private fun unpackPackedPage(html: String, multiBlock: Boolean): String? {
            if (html.isEmpty() || html.length > WireRecipe.MAX_PACKER_INPUT_CHARS) {
                return null
            }
            // Multi-block: decoy/ad first block must not kill copy.
            // Try each head, first unpack carrying media wins.
            val heads = PACKER_HEAD.findAll(html).take(8).toList()
            if (multiBlock && heads.size > 1) {
                var fallback: String? = null
                for (head in heads) {
                    val unpacked = unpackPackedPage(
                        html.substring(head.range.first), multiBlock = false,
                    )
                        ?: continue
                    if (fallback == null) fallback = unpacked
                    if (unpacked.contains("m3u8") || unpacked.contains("wurl") ||
                        unpacked.contains("file:") || unpacked.contains(".mp4")
                    ) {
                        return unpacked
                    }
                }
                return fallback
            }
            // Locate eval(function(p,a,c,k,e,d){...}('payload',radix,
            // count,'k1|k2'.split('|')...)) by manual scan — a regex
            // over a 2 MB page can backtrack; this cannot.
            val head = PACKER_HEAD.find(html) ?: return null
            var i = html.indexOf("}('", head.range.last)
            if (i < 0) {
                // Body may end `} ('` with spaces; fall back to scan.
                i = html.indexOf("('", head.range.last)
                if (i < 0) return null
                i += 1
            } else {
                i += 2
            }
            // i is at the payload's opening quote.
            val payloadRaw = readJsSingleQuoted(html, i) ?: return null
            var j = i + payloadRaw.consumed
            fun skipWsAnd(comma: Boolean): Boolean {
                while (j < html.length && html[j].isWhitespace()) j++
                if (comma) {
                    if (j >= html.length || html[j] != ',') return false
                    j++
                    while (j < html.length && html[j].isWhitespace()) j++
                }
                return true
            }
            fun readInt(): Int? {
                val start = j
                while (j < html.length && html[j].isDigit()) j++
                if (j == start || j - start > 7) return null
                return html.substring(start, j).toIntOrNull()
            }
            if (!skipWsAnd(comma = true)) return null
            val radix = readInt() ?: return null
            if (!skipWsAnd(comma = true)) return null
            val count = readInt() ?: return null
            if (!skipWsAnd(comma = true)) return null
            if (j >= html.length || html[j] != '\'') return null
            val keysRaw = readJsSingleQuoted(html, j) ?: return null
            j += keysRaw.consumed
            // Must be followed by .split('|') — the packer signature.
            if (!html.startsWith(".split('|')", j) &&
                !html.startsWith(".split(\"|\")", j)
            ) {
                return null
            }
            if (radix !in 2..62) return null
            if (count !in 1..WireRecipe.MAX_PACKER_COUNT) return null
            val payload = payloadRaw.value
            if (payload.length > WireRecipe.MAX_PACKER_PAYLOAD_CHARS) return null
            if (keysRaw.value.length > WireRecipe.MAX_PACKER_KEYS_CHARS) return null
            if (count.toLong() * payload.length > WireRecipe.MAX_PACKER_WORK) {
                return null
            }
            val keys = keysRaw.value.split('|')
            var out = payload
            val limit = minOf(count, keys.size)
            for (index in limit - 1 downTo 0) {
                val key = keys[index]
                if (key.isEmpty()) continue
                if (key.length > 512) return null
                val token = packerToken(index, radix)
                out = Regex("\\b${Regex.escape(token)}\\b")
                    .replace(out) { key }
                if (out.length > WireRecipe.MAX_PACKER_OUTPUT_CHARS) return null
            }
            if (out.isEmpty()) return null
            if (out.any { it.code == 0x7f }) return null
            return out
        }

        private class JsString(val value: String, val consumed: Int)

        /**
         * Read a JS single-quoted literal at [start] (the opening
         * quote). Only `\'` and `\\` escapes are unescaped, exactly
         * like the old resolver; any other backslash stays literal.
         * Null when unterminated or over the payload cap.
         */
        private fun readJsSingleQuoted(html: String, start: Int): JsString? {
            if (start >= html.length || html[start] != '\'') return null
            val sb = StringBuilder()
            var i = start + 1
            while (i < html.length) {
                val ch = html[i]
                when {
                    ch == '\\' && i + 1 < html.length &&
                        (html[i + 1] == '\\' || html[i + 1] == '\'') -> {
                        sb.append(html[i + 1])
                        i += 2
                    }
                    ch == '\'' -> return JsString(sb.toString(), i - start + 1)
                    ch == '\n' || ch == '\r' -> return null
                    else -> {
                        sb.append(ch)
                        i++
                    }
                }
                if (sb.length > WireRecipe.MAX_PACKER_PAYLOAD_CHARS) return null
            }
            return null
        }

        /** The packer's `i.toString(radix)` over the base-62 alphabet. */
        private fun packerToken(value: Int, radix: Int): String {
            if (value == 0) return "0"
            var v = value
            val sb = StringBuilder()
            while (v > 0) {
                sb.append(PACKER_ALPHABET[v % radix])
                v /= radix
            }
            return sb.reverse().toString()
        }

        private val PACKER_HEAD: Regex =
            Regex("""eval\(\s*function\s*\(\s*p\s*,\s*a\s*,\s*c\s*,\s*k\s*,\s*e\s*,\s*d\s*\)""")
        private const val PACKER_ALPHABET: String =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"

        private fun decodeBase64Strict(input: String, urlSafe: Boolean): String? {
            // A V-Cloud link value may itself be percent-encoded.
            val text = if ('%' in input) decodePercentStrict(input) ?: return null else input
            val alphabet = if (urlSafe) {
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
            } else {
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            }
            val clean = text.trimEnd('=')
            if (clean.isEmpty() || clean.any { it !in alphabet }) return null
            if (clean.length % 4 == 1) return null
            val out = java.io.ByteArrayOutputStream()
            var buffer = 0
            var bits = 0
            for (ch in clean) {
                buffer = (buffer shl 6) or alphabet.indexOf(ch)
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    out.write((buffer shr bits) and 0xff)
                }
            }
            val bytes = out.toByteArray()
            val decoded = try {
                String(bytes, Charsets.UTF_8)
            } catch (_: Exception) {
                return null
            }
            // Reject lossy UTF-8 (replacement char from bad bytes).
            if ('\uFFFD' in decoded) return null
            return decoded
        }

        private fun decodePercentStrict(input: String): String? {
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < input.length) {
                val ch = input[i]
                if (ch == '%') {
                    if (i + 2 >= input.length) return null
                    val hex = input.substring(i + 1, i + 3)
                    val byte = hex.toIntOrNull(16) ?: return null
                    out.write(byte)
                    i += 3
                } else {
                    // '+' is literal: in a link= value it is base64
                    // alphabet, not a form space.
                    out.write(ch.toString().toByteArray(Charsets.UTF_8))
                    i++
                }
            }
            val decoded = String(out.toByteArray(), Charsets.UTF_8)
            return decoded.takeIf { '\uFFFD' !in it }
        }
    }
}
