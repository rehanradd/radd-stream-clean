package com.raddstream.app.diagnostics

import java.security.MessageDigest

/**
 * Powerful redacted debug compare (27 Dec 2026).
 *
 * Read-only over already-redacted [DiagnosticsEvent]s. It never mints,
 * fetches, or shows a URL/token/header value. Call sites may record safe
 * key=value facts in summary/detail, for example:
 * `door=player method=GET urlType=segment referer=yes ua=yes token=yes
 *  expiry=120s status=403 redirects=2 range=yes contentType=video/mp2t
 *  bytes=1234 codec=h264 container=ts tracks=2 seekbar=0:00/54:00
 *  icon=loading fullscreen=yes linkHash=abc123`
 * Only presence/type/code/count facts are reported. Any URL or secret-shaped
 * value is stripped again here. `linkHash` must already be a short hash,
 * never a link; it only proves same/different copy between doors.
 */
object PowerfulDebugDiagnostics {
    const val UNKNOWN = "not known yet"
    private val urlLike = Regex("""https?://\S+""")
    private val secretLike = Regex("""(?i)\b(token|key|auth|secret|password|signature|cookie)=[^\s|]+""")
    private val kv = Regex("""(?i)\b([a-z][a-z0-9_]*)=([^\s|]+)""")

    data class Door(
        val name: String, val method: String, val urlType: String,
        val referer: String, val userAgent: String, val token: String,
        val expiry: String, val status: String, val redirects: String,
        val range: String, val contentType: String, val bytes: String,
        val codec: String, val container: String, val tracks: String,
        val seekbar: String, val icon: String, val fullscreen: String,
        val linkHash: String, val events: Int,
        val country: String, val clientCountry: String, val clientIp: String,
        val serverIp: String, val reason: String, val nextFallback: String,
    )

    data class Compare(
        val host: String, val title: String, val mint: Door,
        val player: Door, val download: Door, val sameLink: String,
        val fault: String,
    )

    private fun clean(s: String?): String = (s ?: "")
        .replace(urlLike, "[url]").replace(secretLike, "$1=[redacted]")
        .replace(Regex("""\s+"""), " ").trim().take(160)

    private fun fields(e: DiagnosticsEvent): Map<String, String> {
        val text = listOfNotNull(e.summary, e.detail, e.quality, e.error, e.outcome).joinToString(" ")
        return kv.findAll(text).associate { it.groupValues[1].lowercase() to clean(it.groupValues[2]) }
    }

    private fun doorName(e: DiagnosticsEvent): String? {
        val f = fields(e)
        f["door"]?.lowercase()?.takeIf { it in setOf("mint", "player", "download") }?.let { return it }
        return when (e.type) {
            DiagnosticsType.RESOLVER -> "mint"
            DiagnosticsType.PLAYBACK -> "player"
            DiagnosticsType.DOWNLOAD -> "download"
            else -> null
        }
    }

    private fun last(events: List<DiagnosticsEvent>, vararg keys: String): String {
        for (e in events.asReversed()) {
            val f = fields(e)
            for (k in keys) f[k.lowercase()]?.takeIf { it.isNotBlank() }?.let { return clean(it) }
        }
        return UNKNOWN
    }

    private fun presence(events: List<DiagnosticsEvent>, vararg keys: String): String {
        val v = last(events, *keys).lowercase()
        return when (v) {
            "yes", "true", "present", "1" -> "yes"
            "no", "false", "absent", "0" -> "no"
            UNKNOWN -> UNKNOWN
            else -> "yes" // a recorded non-empty fact, value itself never shown
        }
    }

    private fun door(name: String, events: List<DiagnosticsEvent>): Door {
        val status = last(events, "status", "http", "code").takeIf { it.matches(Regex("""\d{3}""")) }
            ?: events.asReversed().firstNotNullOfOrNull {
                Regex("""(?i)\bhttp[=: ]+(\d{3})\b""").find(clean(it.summary + " " + (it.error ?: "")))?.groupValues?.get(1)
            } ?: UNKNOWN
        val bytes = last(events, "bytes", "downloaded", "received", "contentlength", "content_length")
        return Door(
            name = name,
            method = last(events, "method").uppercase().takeIf { it in setOf("GET", "HEAD", "POST", "RANGE") } ?: UNKNOWN,
            urlType = last(events, "urltype", "url_type", "stream", "protocol", "type").lowercase()
                .takeIf { it in setOf("manifest", "segment", "progressive", "hls", "dash", "mp4", "mkv", "api", "page") } ?: UNKNOWN,
            referer = presence(events, "referer", "referrer"),
            userAgent = presence(events, "ua", "useragent", "user_agent"),
            token = presence(events, "tokenpresent", "token_present", "token"),
            expiry = last(events, "expiry", "expiresin", "ttl"),
            status = status,
            redirects = last(events, "redirects", "redirect"),
            range = presence(events, "range", "acceptranges", "accept_ranges"),
            contentType = last(events, "contenttype", "content_type", "mime").lowercase()
                .takeIf { it.matches(Regex("""[a-z]+/[a-z0-9.+\-]+""")) } ?: UNKNOWN,
            bytes = bytes,
            codec = last(events, "codec", "videocodec", "video_codec").lowercase()
                .takeIf { it.matches(Regex("""[a-z0-9_.\-]{2,24}""")) } ?: UNKNOWN,
            container = last(events, "container").lowercase()
                .takeIf { it in setOf("mp4", "mkv", "webm", "mov", "ts", "m2ts", "avi", "hls", "dash") } ?: UNKNOWN,
            tracks = last(events, "tracks", "audiotracks", "subtitles"),
            seekbar = last(events, "seekbar", "position"),
            icon = last(events, "icon").lowercase().takeIf { it in setOf("play", "pause", "loading", "error") } ?: UNKNOWN,
            fullscreen = presence(events, "fullscreen", "landscape"),
            linkHash = last(events, "linkhash", "link_hash", "copyhash").lowercase()
                .takeIf { it.matches(Regex("""[a-f0-9]{6,64}""")) } ?: UNKNOWN,
            events = events.size,
            country = last(events, "respcountry", "country").uppercase()
                .takeIf { it.matches(Regex("[A-Z]{2}")) } ?: UNKNOWN,
            clientCountry = last(events, "clientcountry").uppercase()
                .takeIf { it.matches(Regex("[A-Z]{2}")) } ?: "not sent by server",
            clientIp = HostDebugTesting.maskIp(
                last(events, "clientip").takeIf { it != UNKNOWN && it != "none" }
                    ?: "not sent by server"
            ),
            serverIp = last(events, "serverip").takeIf { it != "none" } ?: UNKNOWN,
            reason = HostDebugTesting.reasonOf(events).first,
            nextFallback = HostDebugTesting.reasonOf(events).second,
        )
    }

    fun compare(events: List<DiagnosticsEvent>, host: String? = null): Compare {
        val scoped = if (host == null) events else events.filter {
            it.host.equals(host, true) || clean(it.summary).contains("host=$host", true)
        }
        val mint = door("mint", scoped.filter { doorName(it) == "mint" })
        val player = door("player", scoped.filter { doorName(it) == "player" })
        val download = door("download", scoped.filter { doorName(it) == "download" })
        val hashes = listOf(mint.linkHash, player.linkHash, download.linkHash).filter { it != UNKNOWN }
        val sameLink = when {
            hashes.size < 2 -> UNKNOWN
            hashes.distinct().size == 1 -> "yes"
            else -> "no"
        }
        // D3: latest play outcome decides (a recovered play clears
        // an older error); status alone is only the fallback when
        // no outcome row exists. Zero download bytes never prove a
        // player fault, whatever the download status says.
        val latestOutcome = scoped.asReversed().firstOrNull { e ->
            if (doorName(e) != "player") return@firstOrNull false
            val t = (e.summary + " " + (e.detail ?: "")).lowercase()
            e.severity == DiagnosticsSeverity.ERROR ||
                (e.severity == DiagnosticsSeverity.INFO &&
                    ("started" in t || "playing" in t || "first-frame" in t))
        }
        val playerFailed = when {
            latestOutcome != null ->
                latestOutcome.severity == DiagnosticsSeverity.ERROR
            else -> player.status.startsWith("4") || player.status.startsWith("5")
        }
        val downloadBytes = download.bytes.filter { it.isDigit() }.toLongOrNull() ?: 0L
        val downloadOk = downloadBytes > 0
        val mintFailed = scoped.any { doorName(it) == "mint" && it.severity == DiagnosticsSeverity.ERROR }
        val fault = when {
            scoped.isEmpty() -> "not tested yet"
            downloadOk && playerFailed && player.referer == "no" && download.referer == "yes" ->
                "app player header fault: download sent Referer, player did not"
            downloadOk && playerFailed && sameLink == "yes" ->
                "app player/understanding: same link bytes proved, play failed"
            downloadOk && playerFailed ->
                "app player/understanding likely: download bytes proved, play failed; same-link not proved"
            mintFailed && !downloadOk -> "recipe/host mint: ${mint.reason}"
            playerFailed && download.status == player.status && player.status != UNKNOWN ->
                "host/geo/token likely: player and download same HTTP ${player.status}"
            playerFailed -> "not known yet: play failed, download not proved"
            else -> "none seen yet"
        }
        return Compare(
            host = clean(host ?: scoped.asReversed().firstNotNullOfOrNull { it.host }).ifBlank { UNKNOWN },
            title = clean(scoped.asReversed().firstNotNullOfOrNull { it.title }).ifBlank { UNKNOWN },
            mint = mint, player = player, download = download,
            sameLink = sameLink, fault = fault,
        )
    }

    private fun doorLine(d: Door): String =
        "${d.name}: method=${d.method} urlType=${d.urlType} referer=${d.referer} ua=${d.userAgent}" +
            " token=${d.token} expiry=${d.expiry} status=${d.status} redirects=${d.redirects}" +
            " range=${d.range} contentType=${d.contentType} bytes=${d.bytes} codec=${d.codec}" +
            " container=${d.container} tracks=${d.tracks} seekbar=${d.seekbar} icon=${d.icon}" +
            " fullscreen=${d.fullscreen} linkHash=${d.linkHash} events=${d.events}" +
            " country=${d.country} clientCountry=${d.clientCountry} clientIp=${d.clientIp}" +
            " serverIp=${d.serverIp} reason=${d.reason} nextFallback=${d.nextFallback}"

    /** Clean copyable report. No URL, token, cookie, or header value. */
    fun report(c: Compare): String = cleanReport(
        listOf(
            "Radd Stream powerful debug compare",
            "host=${c.host} title=${c.title} sameLink=${c.sameLink}",
            doorLine(c.mint), doorLine(c.player), doorLine(c.download),
            "fault=${c.fault}",
        ).joinToString("\n")
    )

    private fun cleanReport(text: String): String =
        text.replace(urlLike, "[url]").replace(secretLike, "$1=[redacted]").trimEnd()

    /** Short hash for same-link compare; never store the link itself. */
    fun linkHash(link: String): String =
        MessageDigest.getInstance("SHA-256").digest(link.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(16)
}
