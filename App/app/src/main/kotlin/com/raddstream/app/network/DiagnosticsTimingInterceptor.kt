package com.raddstream.app.network

import com.raddstream.app.BuildConfig
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.diagnostics.httpReasonNextFallback
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.cancellation.CancellationException

/**
 * Every-door debug capture (27 Dec 2026). One shared factory; [door]
 * names which system made the request (api/mint/media/download/
 * subtitle/cache/mega/image/probe) so the Timeline can tell a mint
 * step from a player segment from a download pull — before this the
 * player's own media client carried no interceptor at all, so every
 * manifest/segment request was invisible.
 *
 * Debug only: factory returns null in release. Facts recorded are
 * header NAMES + presence flags + safe response values (type, length,
 * range, cache) — never a header value that can be a credential, never
 * a URL query, never a body. Segment/image successes coalesce
 * (first + every 25th, suppressed count stated) so a film cannot evict
 * the tap/mint rows; every error records.
 */
/**
 * Debug-only request tag carrying the RECIPE host name (insertunit,
 * vixsrc) so mint/media/download events stamp host truth, not the
 * request domain. Set at request build; read only by the debug
 * interceptor. Release interceptor is null, tag is inert.
 */
class DiagnosticsHostTag(val host: String)

fun diagnosticsTimingInterceptor(door: String = "api"): Interceptor? {
    if (!BuildConfig.DEBUG) return null
    return Interceptor { chain ->
        val request = chain.request()
        val startedNs = System.nanoTime()
        try {
            val response = chain.proceed(request)
            val durationMs = (System.nanoTime() - startedNs) / 1_000_000
            val emptyBody = if (door == "api") isEmptyApiBody(response) else false
            val rawOutcome = classifyApiCall(response.code, null, durationMs, emptyBody)
            // Media/download truth: 404 segment is an error, not
            // no-data; a slow segment success is info (duration is
            // in the row), not a Problems warning flood.
            val outcome = when {
                door != "api" && response.code >= 400 -> ApiOutcome.SERVER_ERROR
                door != "api" && rawOutcome == ApiOutcome.SLOW -> ApiOutcome.OK
                else -> rawOutcome
            }
            val kind = diagnosticsRequestKind(request, response)
            val suppressed = diagnosticsCoalesce(door, kind, request, response.code)
            if (suppressed >= 0) {
                DiagnosticsBus.recordApi(
                    method = request.method,
                    url = request.url.toString(),
                    status = response.code,
                    durationMs = durationMs,
                    dateHeader = response.header("Date"),
                    outcome = outcome,
                    cause = if (door != "api" && response.code >= 400) {
                        "http " + response.code
                    } else if (door != "api") {
                        null
                    } else {
                        apiFailureCause(null, response.code, durationMs, emptyBody)
                    },
                    emptyBody = emptyBody,
                    detail = diagnosticsHttpDetail(
                        door, kind, request, response, suppressed,
                        serverIp = runCatching {
                            chain.connection()?.route()?.socketAddress?.address?.hostAddress
                        }.getOrNull(),
                    ) + httpReasonNextFallback(response.code, null)
                        .let { " reason=${it.first} nextFallback=${it.second}" },
                    door = door,
                    recipeHost = request.tag(DiagnosticsHostTag::class.java)?.host,
                )
            }
            response
        } catch (failure: Exception) {
            if (failure is CancellationException) {
                // Segment/image cancels happen on every seek/scroll.
                // A mint deadline timeout also lands here (the
                // race cancels the call): keep the request header
                // NAMES + identity presence on the row, or the
                // timeout loses exactly the proof debug needs.
                // Names/flags only; cookie=yes only when a Cookie
                // header really went out, never invented.
                if (diagnosticsRequestKind(request, null) !in setOf("segment", "image")) DiagnosticsBus.recordAction(
                    com.raddstream.app.diagnostics.DiagnosticsType.APP,
                    "[$door] request cancelled",
                    "door=$door kind=${diagnosticsRequestKind(request, null)}" +
                        " method=${request.method}" +
                        " reqHeaders=${request.headers.names().map { it.lowercase() }.distinct().sorted().joinToString(",").ifBlank { "none" }}" +
                        " referer=${if (request.header("Referer") != null) "yes" else "no"}" +
                        " origin=${if (request.header("Origin") != null) "yes" else "no"}" +
                        " cookie=${if (request.header("Cookie") != null) "yes" else "no"}" +
                        " reason=cancelled-or-timeout nextFallback=next-copy/host-or-none",
                    host = request.tag(DiagnosticsHostTag::class.java)?.host,
                )
                throw failure
            }
            val durationMs = (System.nanoTime() - startedNs) / 1_000_000
            val outcome = classifyApiCall(null, failure, durationMs)
            DiagnosticsBus.recordApi(
                method = request.method,
                url = request.url.toString(),
                status = null,
                durationMs = durationMs,
                failure = failure::class.java.simpleName,
                outcome = outcome,
                cause = apiFailureCause(failure, null, durationMs),
                detail = diagnosticsHttpDetail(
                    door, diagnosticsRequestKind(request, null), request, null, 0,
                ) + " causeClass=${failure.cause?.let { it::class.java.simpleName } ?: "none"}" +
                    httpReasonNextFallback(null, failure::class.java.simpleName)
                        .let { " reason=${it.first} nextFallback=${it.second}" },
                door = door,
                recipeHost = request.tag(DiagnosticsHostTag::class.java)?.host,
            )
            throw failure
        }
    }
}

internal fun diagnosticsRequestKind(request: Request, response: Response?): String {
    val ext = request.url.pathSegments.lastOrNull()
        ?.substringAfterLast('.', "")?.lowercase().orEmpty()
    val type = response?.header("Content-Type")?.lowercase().orEmpty()
    return when {
        ext in setOf("m3u8", "mpd") || "mpegurl" in type || "dash+xml" in type -> "manifest"
        ext in setOf("ts", "m4s", "m4a", "aac", "cmfv", "cmfa") || type.startsWith("video/") && ext.isNotEmpty() && ext !in setOf("mp4", "mkv", "webm") -> "segment"
        ext in setOf("mp4", "mkv", "webm", "mov", "avi") -> "progressive"
        ext in setOf("vtt", "srt", "ass", "ssa", "ttml") -> "subtitle"
        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "avif") || type.startsWith("image/") -> "image"
        "json" in type -> "json"
        "html" in type -> "html"
        "audio/" in type -> "audio"
        else -> "other"
    }
}

private val coalesceCounts = mutableMapOf<String, Long>()

/** -1 = coalesced away (counted); >=0 = record, value = suppressed since last row. */
internal fun diagnosticsCoalesce(door: String, kind: String, request: Request, status: Int): Long {
    val coalesce = status in 200..299 &&
        ((door in setOf("media", "download", "cache", "mega") && kind == "segment") ||
            (door == "image" && kind == "image"))
    if (!coalesce) return 0L
    val key = "$door|$kind|${request.url.host}|$status"
    synchronized(coalesceCounts) {
        val count = (coalesceCounts[key] ?: 0L) + 1L
        coalesceCounts[key] = count
        return if (count == 1L || count % 25L == 0L) {
            if (count == 1L) 0L else 24L
        } else {
            -1L
        }
    }
}

internal fun diagnosticsHttpDetail(
    door: String,
    kind: String,
    request: Request,
    response: Response?,
    suppressed: Long,
    serverIp: String? = null,
): String {
    val reqNames = request.headers.names().map { it.lowercase() }.sorted()
    val dupes = request.headers.names().groupingBy { it.lowercase() }.eachCount()
        .filter { it.value > 1 }.keys.sorted()
    fun has(name: String) = if (request.header(name) != null) "yes" else "no"
    val parts = mutableListOf(
        "door=$door", "kind=$kind",
        "reqHeaders=${reqNames.joinToString(",").ifBlank { "none" }}",
        "referer=${has("Referer")}", "origin=${has("Origin")}",
        "ua=${has("User-Agent")}", "cookie=${has("Cookie")}",
        "auth=${has("Authorization")}",
        "range=${request.header("Range")?.take(40) ?: "none"}",
        "reqBodyBytes=${runCatching { request.body?.contentLength() }.getOrNull() ?: -1}",
        "reqBodyType=${request.body?.contentType()?.toString()?.take(40) ?: "none"}",
    )
    if (dupes.isNotEmpty()) parts += "dupReqHeaders=${dupes.joinToString(",")}"
    if (suppressed > 0) parts += "coalescedSuppressed=$suppressed"
    if (response != null) {
        var redirects = 0
        var prior = response.priorResponse
        while (prior != null) { redirects++; prior = prior.priorResponse }
        val ttfb = if (response.sentRequestAtMillis > 0 && response.receivedResponseAtMillis >= response.sentRequestAtMillis) {
            response.receivedResponseAtMillis - response.sentRequestAtMillis
        } else {
            -1L
        }
        // Geo truth (28 Dec 2026): status as its own field, response
        // country + server-echoed client country/IP when sent (never
        // guessed), server IP when the connection is visible.
        fun countryHeader(vararg names: String): String =
            names.firstNotNullOfOrNull { response.header(it) }
                ?.trim()?.uppercase()
                ?.takeIf { it.matches(Regex("[A-Z]{2}")) } ?: "none"
        parts += listOf(
            "status=${response.code}",
            "respCountry=" + countryHeader("CF-IPCountry", "X-Country", "X-Geo-Country"),
            "clientCountry=" + countryHeader("X-Radd-Client-Country"),
            "clientIp=${response.header("X-Radd-Client-IP")?.trim()?.take(45) ?: "none"}",
            "serverIp=${serverIp ?: "none"}",
            "protocol=${response.protocol}",
            "redirects=$redirects",
            "finalHostChanged=${response.request.url.host != request.url.host}",
            "ttfbMs=$ttfb",
            "respType=${response.header("Content-Type")?.take(60) ?: "none"}",
            "respLen=${response.body?.contentLength() ?: -1}",
            "contentRange=${response.header("Content-Range")?.take(60) ?: "none"}",
            "acceptRanges=${response.header("Accept-Ranges")?.take(20) ?: "none"}",
            "cacheControl=${response.header("Cache-Control")?.take(60) ?: "none"}",
            "expires=${if (response.header("Expires") != null) "yes" else "no"}",
            "location=${if (response.header("Location") != null) "yes" else "no"}",
            "setCookieCount=${response.headers("Set-Cookie").size}",
            "etag=${if (response.header("ETag") != null) "yes" else "no"}",
            "server=${response.header("Server")?.take(40) ?: "none"}",
            "age=${response.header("Age")?.take(20) ?: "none"}",
            "cacheHit=${response.cacheResponse != null}",
            "networkHit=${response.networkResponse != null}",
            "tls=${response.handshake?.tlsVersion ?: "none"}",
            "respHeaders=${response.headers.names().map { it.lowercase() }.distinct().sorted().joinToString(",").ifBlank { "none" }}",
        )
    }
    return parts.joinToString(" ")
}
