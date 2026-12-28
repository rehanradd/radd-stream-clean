package com.raddstream.app.diagnostics

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Owned/licensed network probe for the debug script (28 Dec 2026).
 *
 * Rehan order: in-app script must show mint/segment/headers/geo
 * truth instead of guessing. This is the safe form: a fixed
 * allowlist of Radd-owned endpoints only — the owned timing
 * fixture playlist + its first segment (Range bytes) and the Radd
 * server version echo (client country/IP headers). No user URL,
 * no catalog title, no recipe/mint call, no catalog link fetching,
 * no cookie/auth header sent or shown. Output is header NAMES,
 * status, content type, byte counts, country and masked IP only.
 * Debug source set only; release build never contains this file.
 *
 * Commands (via DiagnosticsScriptRunner):
 *   probe owned    fixture playlist + first segment Range check
 *   probe server   server version echo: status/country/masked IP
 *   probe all      both, one line each step
 */
object DebugNetworkProbe {
    const val FIXTURE_HOST = "owned-fixture"
    const val SERVER_HOST = "radd-server"
    const val FIXTURE_PLAYLIST =
        "https://code-radd.ccwu.cc/download/timing-fixture/index.m3u8"
    const val SERVER_VERSION = "https://code-radd.ccwu.cc/api/v2/version"
    private const val FIXTURE_PREFIX =
        "https://code-radd.ccwu.cc/download/timing-fixture/"
    private const val MAX_PLAYLIST_BYTES = 64 * 1024
    private const val MAX_BODY_BYTES = 16 * 1024
    private const val SEGMENT_RANGE_BYTES = 1024
    private const val TIMEOUT_MS = 8_000

    /** One HTTP answer, facts only — never a URL or header value
     *  beyond country/masked-IP/content-type/range shape. */
    data class Answer(
        val status: Int?,
        val contentType: String?,
        val bytesRead: Int,
        val requestHeaderNames: List<String>,
        val responseHeaderNames: List<String>,
        val clientCountry: String?,
        val clientIpMasked: String?,
        val contentRange: String?,
        val bodyText: String?,
        val failureClass: String?,
        val elapsedMs: Long,
    )

    /** Injectable fetch so tests use synthetic owned answers. */
    fun interface Fetcher {
        fun fetch(url: String, headers: Map<String, String>, maxBytes: Int): Answer
    }

    val realFetcher = Fetcher { url, headers, maxBytes ->
        val started = System.nanoTime()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                requestMethod = "GET"
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val status = conn.responseCode
            val stream: InputStream? =
                if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { it.readNBytesCompat(maxBytes) } ?: ByteArray(0)
            Answer(
                status = status,
                contentType = conn.contentType?.substringBefore(';')?.trim(),
                bytesRead = body.size,
                requestHeaderNames = headers.keys.map { it.lowercase() }.sorted(),
                responseHeaderNames = conn.headerFields.keys
                    .filterNotNull().map { it.lowercase() }.distinct().sorted(),
                clientCountry = conn.getHeaderField("X-Radd-Client-Country")
                    ?.takeIf { it.matches(Regex("[A-Z]{2}|T1|unknown")) },
                clientIpMasked = conn.getHeaderField("X-Radd-Client-IP")
                    ?.let { HostDebugTesting.maskIp(it) },
                contentRange = conn.getHeaderField("Content-Range")
                    ?.takeIf { it.matches(Regex("bytes \\d+-\\d+/\\d+")) },
                bodyText = body.toString(Charsets.UTF_8),
                failureClass = null,
                elapsedMs = (System.nanoTime() - started) / 1_000_000,
            )
        } catch (t: Throwable) {
            Answer(
                status = null, contentType = null, bytesRead = 0,
                requestHeaderNames = headers.keys.map { it.lowercase() }.sorted(),
                responseHeaderNames = emptyList(), clientCountry = null,
                clientIpMasked = null, contentRange = null, bodyText = null,
                failureClass = t::class.java.simpleName,
                elapsedMs = (System.nanoTime() - started) / 1_000_000,
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun InputStream.readNBytesCompat(max: Int): ByteArray {
        val buf = ByteArray(max)
        var total = 0
        while (total < max) {
            val n = read(buf, total, max - total)
            if (n <= 0) break
            total += n
        }
        return buf.copyOf(total)
    }

    private val baseHeaders = mapOf(
        "User-Agent" to "RaddStream-DebugProbe",
        "Referer" to "https://code-radd.ccwu.cc/",
        "Origin" to "https://code-radd.ccwu.cc",
        "Accept" to "*/*",
    )

    private fun line(host: String, step: String, a: Answer): String {
        val verdict = when {
            a.failureClass != null -> "FAIL"
            a.status != null && a.status in 200..299 -> "PASS"
            else -> "FAIL"
        }
        val isTimeout = a.failureClass
            ?.contains("Timeout", ignoreCase = true) == true
        val reason = when {
            isTimeout -> "timeout_${a.failureClass}"
            a.failureClass != null -> "network_${a.failureClass}"
            a.status == 451 -> "geo_or_legal_block"
            a.status == 403 && a.clientCountry != null &&
                a.clientCountry != "unknown" -> "geo_likely_country_${a.clientCountry}"
            a.status == 403 -> "forbidden_not_separated"
            a.status != null && a.status in 200..299 -> "ok"
            else -> "http_${a.status ?: "none"}"
        }
        val nextFallback = when {
            verdict == "PASS" -> "none"
            isTimeout -> "retry-or-next-host"
            a.failureClass != null -> "retry-or-next-host"
            a.status == 429 -> "wait-or-next-host"
            else -> "next-host"
        }
        return "probe host=$host step=$step verdict=$verdict" +
            " status=${a.status ?: "none"} type=${a.contentType ?: "unknown"}" +
            " bytes=${a.bytesRead} elapsedMs=${a.elapsedMs}" +
            " reqHeaders=${a.requestHeaderNames.joinToString(",").ifBlank { "none" }}" +
            " respHeaders=${a.responseHeaderNames.joinToString(",").ifBlank { "none" }}" +
            " country=${a.clientCountry ?: "not_sent_by_server"}" +
            " clientIp=${a.clientIpMasked ?: "not_sent_by_server"}" +
            " range=${a.contentRange ?: "none"}" +
            // Header names above stay on timeout rows too (the
            // Answer carries them from the failed request);
            // cookie/auth are never sent by this probe.
            " cookie=no auth=no reason=$reason nextFallback=$nextFallback"
    }

    private fun record(host: String, step: String, a: Answer, text: String) {
        // Host attribution: stamped host name on every probe row, so
        // hosts/host <name>/timeline show exactly which owned door
        // was tested. No URL, no header value beyond the line.
        DiagnosticsBus.recordAction(
            DiagnosticsType.API,
            "[probe] $step status=${a.status ?: "none"}",
            "door=probe kind=owned step=$step " + text.substringAfter("verdict="),
            severity = if (a.failureClass != null ||
                (a.status != null && a.status >= 400)
            ) {
                DiagnosticsSeverity.ERROR
            } else {
                DiagnosticsSeverity.INFO
            },
            host = host,
        )
    }

    /** First segment name from an owned playlist, same-folder only. */
    fun firstSegmentUrl(playlistText: String?): String? {
        val name = playlistText?.lines()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?: return null
        // Bare file name only: no scheme, no path escape, no query.
        if (!name.matches(Regex("[A-Za-z0-9._-]+\\.(ts|m4s|mp4|aac)"))) return null
        return FIXTURE_PREFIX + name
    }

    fun run(
        target: String,
        fetcher: Fetcher = realFetcher,
        shouldContinue: () -> Boolean = { true },
    ): List<String> {
        val lines = mutableListOf<String>()
        if (target == "owned" || target == "all") {
            if (!shouldContinue()) return lines
            val playlist = fetcher.fetch(FIXTURE_PLAYLIST, baseHeaders, MAX_PLAYLIST_BYTES)
            val pLine = line(FIXTURE_HOST, "playlist", playlist)
            lines += pLine; record(FIXTURE_HOST, "playlist", playlist, pLine)
            val segmentUrl = firstSegmentUrl(playlist.bodyText)
            if (segmentUrl == null) {
                lines += "probe host=$FIXTURE_HOST step=segment verdict=UNKNOWN" +
                    " reason=playlist_no_owned_segment"
            } else if (shouldContinue()) {
                val seg = fetcher.fetch(
                    segmentUrl,
                    baseHeaders + ("Range" to "bytes=0-${SEGMENT_RANGE_BYTES - 1}"),
                    SEGMENT_RANGE_BYTES,
                )
                val sLine = line(FIXTURE_HOST, "segment-range", seg)
                lines += sLine; record(FIXTURE_HOST, "segment-range", seg, sLine)
            }
        }
        if (target == "server" || target == "all") {
            if (!shouldContinue()) return lines
            val version = fetcher.fetch(SERVER_VERSION, baseHeaders, MAX_BODY_BYTES)
            val vLine = line(SERVER_HOST, "version-echo", version)
            lines += vLine; record(SERVER_HOST, "version-echo", version, vLine)
        }
        return lines
    }
}
