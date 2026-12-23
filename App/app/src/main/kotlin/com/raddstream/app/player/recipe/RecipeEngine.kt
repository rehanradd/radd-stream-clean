package com.raddstream.app.player.recipe

import com.raddstream.app.brand.Brand
import com.raddstream.app.http.HttpHeaders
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
import java.util.concurrent.TimeUnit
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
)

/** One response the engine saw. Bodies are capped (see [MAX_BODY_BYTES]). */
data class RecipeHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: String,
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
) : RecipeTransport {

    override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
        val builder = Request.Builder().url(request.url)
        // One UA truth: mint and Media3 playback send the same Brand UA
        // unless the recipe explicitly names its own. The old transport
        // silently sent OkHttp's default UA while playback sent Brand's —
        // a needless variable on Referer/UA-bound hosts (Bandaa).
        builder.header("User-Agent", Brand.userAgent)
        for ((name, value) in HttpHeaders.sanitize(request.headers)) {
            builder.header(name, value)
        }
        val body = when {
            request.jsonBody != null -> request.jsonBody.toRequestBody(
                "application/json; charset=utf-8".toMediaType(),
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
            else -> builder.get()
        }
        val call = client.newCall(builder.build())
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
                            is SocketTimeoutException -> RecipeTimeoutException(e)
                            else -> RecipeNetworkException(e)
                        },
                    )
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use { res ->
                            RecipeHttpResponse(
                                status = res.code,
                                headers = res.headers.toMultimap(),
                                body = readCapped(res).toString(Charsets.UTF_8),
                            )
                        }
                        if (cont.isActive) cont.resume(result)
                    } catch (e: CancellationException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: SocketTimeoutException) {
                        if (cont.isActive) cont.resumeWithException(RecipeTimeoutException(e))
                    } catch (e: IOException) {
                        if (cont.isActive) cont.resumeWithException(RecipeNetworkException(e))
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(RecipeNetworkException(IOException(e)))
                    }
                }
            })
        }
    }

    /** Stream-read only [MAX_BODY_BYTES]; a probe of a media file must not download it whole. */
    private fun readCapped(response: Response): ByteArray {
        val stream = response.body?.byteStream() ?: return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var remaining = MAX_BODY_BYTES
        while (remaining > 0) {
            val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    companion object {
        /** A bridge page is HTML; a body past this is a file, not a page. */
        const val MAX_BODY_BYTES: Int = 2 * 1024 * 1024

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

/** Thrown by a transport when the request times out. */
class RecipeTimeoutException(cause: Throwable) : IOException(cause)

/** Thrown by a transport on a DNS/TLS/connection failure. */
class RecipeNetworkException(cause: Throwable) : IOException(cause)

/** One step's captured output, for later `extract` steps to read. */
private data class StepOutput(
    val body: String,
    val headers: Map<String, List<String>>,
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
internal fun mintBandFor(recipe: WireRecipe, wanted: String?): String? {
    fun clean(raw: String?): String? =
        raw?.trim()?.lowercase()?.takeIf { it.matches(Regex("""\d{3,4}p""")) }
    fun categoryOf(raw: String?): String? =
        com.raddstream.app.data.QualityCategory.labelOf(raw)
    val wantedClean = clean(wanted)
    if (wantedClean != null) {
        val map = recipe.bandMap.orEmpty()
        for (key in listOf(wantedClean, wantedClean.removeSuffix("p"))) {
            clean(map[key] ?: map.entries.firstOrNull {
                it.key.trim().lowercase() == key
            }?.value)?.let { return it }
        }
        val option = recipe.qualityOptions.orEmpty().firstOrNull { opt ->
            clean(opt.band) == wantedClean ||
                clean(opt.qualityCategory) == wantedClean ||
                categoryOf(opt.exactBand) == wantedClean ||
                categoryOf(opt.mintBand) == wantedClean ||
                com.raddstream.app.data.QualityCategory.labelForHeight(
                    opt.exactHeight ?: opt.height ?: 0,
                ) == wantedClean
        }
        if (option != null) {
            clean(option.mintBand)?.let { return it }
            clean(option.exactBand)?.let { return it }
            (option.exactHeight ?: option.height)?.takeIf { it > 0 }
                ?.let { return "${it}p" }
            clean(option.band)?.let { return it }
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
    return clean(recipe.band) ?: recipe.band?.takeIf { it.isNotBlank() } ?: wantedClean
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
     * Execute [recipe] once. Returns [RecipeOutcome.Minted] with the fresh
     * file URL, or [RecipeOutcome.Failed] with the class/step/status for
     * the report. Never throws for a recipe failure — only a coroutine
     * cancellation escapes.
     */
    suspend fun mint(recipe: WireRecipe, transport: RecipeTransport, band: String? = null): RecipeOutcome {
        recipe.validate()?.let { reason ->
            return RecipeOutcome.Failed(
                RecipeFailure(
                    errorClass = RecipeErrorClass.INVALID_RECIPE,
                    failedStep = 0,
                    detail = reason,
                ),
            )
        }
        if (!flags.extendedStepsEnabled && WireRecipe.usesExtendedSteps(recipe)) {
            return RecipeOutcome.Failed(
                RecipeFailure(
                    errorClass = RecipeErrorClass.INVALID_RECIPE,
                    failedStep = 0,
                    detail = "extended recipe steps disabled (kill switch)",
                ),
            )
        }
        val outputs = HashMap<String, StepOutput>()
        // 3884: ${band} seed — a tiered recipe (cineverse t=${band})
        // mints the rung band, not its hardcoded top band. Only a
        // band the copy lists in quality_options is honoured.
        // Category != tier file name: user picks 480p category, host
        // tier file is 540p (Poison cineverse t=480p 404, t=540p 302
        // proven 18Dec). Seed exact height label, never category.
        val seedBand = mintBandFor(recipe, band)
        if (!seedBand.isNullOrBlank()) {
            outputs["band"] = StepOutput(seedBand, emptyMap())
        }
        // 3864: allowlist only — a secret header never leaves the
        // phone even if validation was bypassed by a stale payload.
        val headers = HttpHeaders.sanitize(sanitizeRecipeHeaders(recipe.headers))
        for ((index, step) in recipe.steps.withIndex()) {
            val stepNo = index + 1
            when (step.type?.trim()?.lowercase()) {
                "get", "post" -> {
                    val url = substitute(step.url.orEmpty(), outputs) ?: return RecipeOutcome.Failed(
                        RecipeFailure(
                            errorClass = RecipeErrorClass.EXTRACT_FAILED,
                            failedStep = stepNo,
                            detail = "unbound variable in url",
                        ),
                    )
                    if (!isHttpUrl(url) || url.length > WireRecipe.MAX_URL_CHARS) {
                        return RecipeOutcome.Failed(
                            RecipeFailure(
                                errorClass = RecipeErrorClass.INVALID_RECIPE,
                                failedStep = stepNo,
                                detail = "bound url is not http(s) or too long",
                            ),
                        )
                    }
                    val fields = step.fields?.mapValues { (_, v) ->
                        substitute(v, outputs)
                    }
                    if (fields?.values?.any { it == null } == true) {
                        return RecipeOutcome.Failed(
                            RecipeFailure(
                                errorClass = RecipeErrorClass.EXTRACT_FAILED,
                                failedStep = stepNo,
                                detail = "unbound variable in fields",
                            ),
                        )
                    }
                    val method = if (step.type.equals("post", ignoreCase = true)) {
                        "POST"
                    } else {
                        (step.method ?: "GET").uppercase()
                    }
                    // 3864 JSON POST (Filepress): substitute, then
                    // parse + re-serialise. A substituted value with a
                    // quote/backslash/control char makes the template
                    // unparseable and the step fails — it can never
                    // inject extra JSON keys. Secret keys were already
                    // refused at validation; re-checked on the parsed
                    // object so a substituted key cannot smuggle one.
                    var jsonBody: String? = null
                    if (method == "POST" &&
                        step.contentType?.trim()?.lowercase() == "json"
                    ) {
                        val substituted = substitute(step.body.orEmpty(), outputs)
                            ?: return RecipeOutcome.Failed(
                                RecipeFailure(
                                    errorClass = RecipeErrorClass.EXTRACT_FAILED,
                                    failedStep = stepNo,
                                    detail = "unbound variable in json body",
                                ),
                            )
                        jsonBody = canonicalJsonBody(substituted)
                            ?: return RecipeOutcome.Failed(
                                RecipeFailure(
                                    errorClass = RecipeErrorClass.INVALID_RECIPE,
                                    failedStep = stepNo,
                                    detail = "json body is not a safe json object",
                                ),
                            )
                    }
                    val followRedirects = step.followRedirects ?: true
                    when (val captured = runStepHttp(
                        url = url,
                        method = method,
                        fields = if (jsonBody != null) null else fields?.mapValues { it.value!! },
                        jsonBody = jsonBody,
                        headers = headers + HttpHeaders.sanitize(sanitizeRecipeHeaders(step.headers)),
                        followRedirects = followRedirects,
                        expectStatus = step.expectStatus,
                        stepNo = stepNo,
                        transport = transport,
                    )) {
                        is StepResult.Failed -> return RecipeOutcome.Failed(captured.failure)
                        is StepResult.Captured -> outputs[step.out!!] =
                            StepOutput(captured.response.body, captured.response.headers)
                    }
                }
                "extract" -> {
                    val from = step.from!!
                    val source = resolveSource(from, outputs) ?: return RecipeOutcome.Failed(
                        RecipeFailure(
                            errorClass = RecipeErrorClass.EXTRACT_FAILED,
                            failedStep = stepNo,
                            detail = "unknown extract source",
                        ),
                    )
                    val regex = try {
                        Regex(step.pattern!!)
                    } catch (_: Exception) {
                        return RecipeOutcome.Failed(
                            RecipeFailure(
                                errorClass = RecipeErrorClass.INVALID_RECIPE,
                                failedStep = stepNo,
                                detail = "bad regex",
                            ),
                        )
                    }
                    val match = regex.find(source) ?: return RecipeOutcome.Failed(
                        RecipeFailure(
                            errorClass = RecipeErrorClass.EXTRACT_FAILED,
                            failedStep = stepNo,
                            detail = "pattern found nothing",
                        ),
                    )
                    val value = if (match.groupValues.size > 1) match.groupValues[1] else match.value
                    outputs[step.out!!] = StepOutput(unescapeExtracted(value), emptyMap())
                }
                "decode" -> {
                    // 3864 (V-Cloud): the file URL rides base64'd in
                    // a `link=` param / page value. Strict, capped,
                    // allowlisted encodings only — never eval, never
                    // a general transform language.
                    val source = resolveSource(step.from!!, outputs)
                        ?: return RecipeOutcome.Failed(
                            RecipeFailure(
                                errorClass = RecipeErrorClass.EXTRACT_FAILED,
                                failedStep = stepNo,
                                detail = "unknown decode source",
                            ),
                        )
                    val encoding = step.encoding?.trim()?.lowercase().orEmpty()
                    val decoded = if (encoding == "packer") {
                        unpackPackedPage(source)
                    } else {
                        decodeStepValue(encoding, source)
                    } ?: return RecipeOutcome.Failed(
                        RecipeFailure(
                            errorClass = RecipeErrorClass.EXTRACT_FAILED,
                            failedStep = stepNo,
                            detail = "decode failed or over cap",
                        ),
                    )
                    outputs[step.out!!] = StepOutput(decoded, emptyMap())
                }
                "delay" -> {
                    delay(step.ms ?: 0L)
                }
                else -> {
                    return RecipeOutcome.Failed(
                        RecipeFailure(
                            errorClass = RecipeErrorClass.INVALID_RECIPE,
                            failedStep = stepNo,
                            detail = "unknown step type",
                        ),
                    )
                }
            }
        }
        val fileUrl = outputs["file_url"]?.body?.trim()
        if (fileUrl.isNullOrBlank() || !isHttpUrl(fileUrl)) {
            return RecipeOutcome.Failed(
                RecipeFailure(
                    errorClass = RecipeErrorClass.EXTRACT_FAILED,
                    failedStep = recipe.steps.size,
                    detail = "no file_url bound",
                ),
            )
        }
        return RecipeOutcome.Minted(
            MintedRecipe(
                recipe = recipe,
                fileUrl = fileUrl,
                // Final media headers are output_headers ONLY. Recipe-
                // level and step headers are mint-scoped: merging them
                // here leaked a step/recipe token header to the player
                // and the downloader.
                headers = HttpHeaders.sanitize(sanitizeRecipeHeaders(recipe.outputHeaders))
                    .filterKeys { it.trim().lowercase() != "content-type" },
                mintedAtMs = clock(),
            ),
        )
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
     * One HTTP step, with manual redirect following. Returns the captured
     * response for the engine to stash, or the failure to report.
     */
    private suspend fun runStepHttp(
        url: String,
        method: String,
        fields: Map<String, String>?,
        jsonBody: String? = null,
        headers: Map<String, String>,
        followRedirects: Boolean,
        expectStatus: List<Int>?,
        stepNo: Int,
        transport: RecipeTransport,
    ): StepResult {
        var currentUrl = url
        var hops = 0
        while (true) {
            val response = try {
                transport.fetch(
                    RecipeHttpRequest(
                        url = currentUrl,
                        method = method,
                        headers = headers,
                        formFields = fields,
                        // Redirect hops of a POST re-send the same
                        // body (Filepress answers 200; a 307 hop
                        // keeps semantics, a 302 hop is the host's).
                        jsonBody = jsonBody,
                    ),
                )
            } catch (e: RecipeTimeoutException) {
                return StepResult.Failed(
                    RecipeFailure(
                        errorClass = RecipeErrorClass.TIMEOUT,
                        failedStep = stepNo,
                        detail = e.message,
                    ),
                )
            } catch (e: RecipeNetworkException) {
                return StepResult.Failed(
                    RecipeFailure(
                        errorClass = RecipeErrorClass.NETWORK,
                        failedStep = stepNo,
                        detail = e.message,
                    ),
                )
            } catch (e: IOException) {
                return StepResult.Failed(
                    RecipeFailure(
                        errorClass = RecipeErrorClass.NETWORK,
                        failedStep = stepNo,
                        detail = e.message,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Bad URL/header shape from the wire (OkHttp throws
                // IllegalArgumentException): fail this copy only so the
                // next ranked copy is tried, never crash the title.
                // Class name only — a message could carry a token URL.
                return StepResult.Failed(
                    RecipeFailure(
                        errorClass = RecipeErrorClass.INVALID_RECIPE,
                        failedStep = stepNo,
                        detail = e.javaClass.simpleName,
                    ),
                )
            }
            val status = response.status
            if (followRedirects && status in REDIRECT_STATUSES && hops < MAX_REDIRECTS) {
                val location = response.header("Location")?.trim()
                if (!location.isNullOrBlank()) {
                    val resolved = resolveUrl(currentUrl, location)
                    if (!isHttpUrl(resolved) ||
                        resolved.length > WireRecipe.MAX_URL_CHARS
                    ) {
                        return StepResult.Failed(
                            RecipeFailure(
                                errorClass = RecipeErrorClass.INVALID_RECIPE,
                                failedStep = stepNo,
                                detail = "redirect target is not http(s)",
                            ),
                        )
                    }
                    currentUrl = resolved
                    hops++
                    continue
                }
            }
            val expected = expectStatus
            if (expected != null) {
                if (status !in expected) {
                    return StepResult.Failed(
                        RecipeFailure(
                            errorClass = RecipeErrorClass.HTTP_STATUS,
                            failedStep = stepNo,
                            httpStatus = status,
                        ),
                    )
                }
            } else if (status !in 200..299 && !(status in REDIRECT_STATUSES && !followRedirects)) {
                return StepResult.Failed(
                    RecipeFailure(
                        errorClass = RecipeErrorClass.HTTP_STATUS,
                        failedStep = stepNo,
                        httpStatus = status,
                    ),
                )
            }
            return StepResult.Captured(response)
        }
    }

    /** Replace `${name}` from step outputs; null when a variable is unbound. */
    private fun substitute(
        template: String,
        outputs: Map<String, StepOutput>,
    ): String? {
        var missing = false
        val out = VAR_PATTERN.replace(template) { match ->
            val name = match.groupValues[1]
            val value = outputs[name]?.body
            if (value == null) {
                missing = true
                ""
            } else {
                value
            }
        }
        return if (missing) null else out
    }

    /** Read an extract source (`<var>.body` / `<var>.headers.<Name>`). */
    private fun resolveSource(from: String, outputs: Map<String, StepOutput>): String? {
        val parts = from.split('.')
        if (parts.size < 2) return null
        val output = outputs[parts[0]] ?: return null
        return when (parts[1]) {
            "body" -> output.body
            "headers" -> {
                if (parts.size < 3) return null
                val name = parts.drop(2).joinToString(".")
                if (WireRecipe.isSecretHeaderName(name)) return null
                for ((key, values) in output.headers) {
                    if (key.equals(name, ignoreCase = true)) return values.firstOrNull()
                }
                null
            }
            else -> null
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
        data class Captured(val response: RecipeHttpResponse) : StepResult
        data class Failed(val failure: RecipeFailure) : StepResult
    }

    companion object {
        val VAR_PATTERN: Regex = Regex("\\$\\{([A-Za-z0-9_]+)\\}")
        val REDIRECT_STATUSES: Set<Int> = setOf(301, 302, 303, 307, 308)
        const val MAX_REDIRECTS: Int = 5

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
            val decoded = when (encoding) {
                "base64", "base64url" -> decodeBase64Strict(input, urlSafe = encoding == "base64url")
                "url" -> decodePercentStrict(input)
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
        internal fun unpackPackedPage(html: String): String? {
            if (html.isEmpty() || html.length > WireRecipe.MAX_PACKER_INPUT_CHARS) {
                return null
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
