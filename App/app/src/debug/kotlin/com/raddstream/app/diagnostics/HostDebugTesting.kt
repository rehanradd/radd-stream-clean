package com.raddstream.app.diagnostics

/**
 * In-app host debug testing report (27 Dec 2026).
 *
 * Read-only over already-redacted [DiagnosticsEvent]s. It never mints,
 * fetches, opens a catalog link, or shows a URL/token. Fields the app did
 * not record say "not known yet" instead of inventing a value. "Run" in the
 * debug screen means rebuild this report from the live event snapshot for
 * all hosts or one selected host; real Play/Download taps feed the events.
 */
object HostDebugTesting {
    const val UNKNOWN = "not known yet"

    /** Proven 18 + testing 5, so every host has a row before any event. */
    val KNOWN_HOSTS = listOf(
        "vixsrc", "cineverse", "vstream", "vidara", "vidout", "vidrift",
        "vsembed", "gd_mirror", "earnvids", "insertunit", "streamhg",
        "ultramod", "mxdrop", "filesunny", "todayfiles", "videst",
        "vidraft", "vidrock_dl",
        "hubcloud", "vidbolt", "gd_metadata", "hubcloud_dl", "hubcloud_ist",
    )

    data class Row(
        val host: String,
        val title: String,
        val mintState: String,
        val mintTime: String,
        val streamType: String,
        val bytes: String,
        val speed: String,
        val buffered: String,
        val playerState: String,
        val icon: String,
        val seekbar: String,
        val errorCode: String,
        val geo: String,
        val downloadBytes: String,
        val fault: String,
        val events: Int,
        val lastEventMs: Long,
    )

    private val urlLike = Regex("""https?://\S+""")
    private val tokenLike = Regex("""(?i)\b(token|key|auth|secret|password|signature)=\S+""")

    private fun clean(text: String?): String =
        (text ?: "").replace(urlLike, "[url]").replace(tokenLike, "$1=[redacted]")
            .replace(Regex("""\s+"""), " ").trim().take(160)

    private fun textOf(e: DiagnosticsEvent): String =
        clean(listOfNotNull(e.summary, e.detail, e.quality, e.error, e.outcome).joinToString(" "))

    private fun hostsOf(e: DiagnosticsEvent): List<String> {
        e.host?.takeIf { it.isNotBlank() }?.let { return listOf(clean(it).lowercase()) }
        val m = Regex("""hosts?=([A-Za-z0-9_,\-]+)""").find(textOf(e)) ?: return emptyList()
        return m.groupValues[1].split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }

    private fun find(events: List<DiagnosticsEvent>, regex: Regex): String? =
        events.asReversed().firstNotNullOfOrNull { regex.find(textOf(it))?.groupValues?.getOrNull(1) }
            ?.takeIf { it.isNotBlank() }?.let { clean(it) }

    private fun latest(events: List<DiagnosticsEvent>, type: DiagnosticsType): DiagnosticsEvent? =
        events.lastOrNull { it.type == type }

    fun build(events: List<DiagnosticsEvent>, selectedHost: String? = null): List<Row> {
        val byHost = linkedMapOf<String, MutableList<DiagnosticsEvent>>()
        KNOWN_HOSTS.forEach { byHost[it] = mutableListOf() }
        for (e in events) {
            for (h in hostsOf(e)) byHost.getOrPut(h) { mutableListOf() }.add(e)
        }
        // Playback/download events often carry no host (opaque handle).
        // Keep them visible under their own row instead of guessing a host.
        val unattributed = events.filter {
            hostsOf(it).isEmpty() &&
                (it.type == DiagnosticsType.PLAYBACK || it.type == DiagnosticsType.DOWNLOAD)
        }
        if (unattributed.isNotEmpty()) byHost["unknown host"] = unattributed.toMutableList()

        val hosts = if (selectedHost == null) byHost.keys.toList()
            else listOf(selectedHost.lowercase())
        return hosts.map { host -> row(host, byHost[host].orEmpty()) }
    }

    private fun row(host: String, events: List<DiagnosticsEvent>): Row {
        val resolver = events.filter { it.type == DiagnosticsType.RESOLVER }
        val playback = events.filter { it.type == DiagnosticsType.PLAYBACK }
        val download = events.filter { it.type == DiagnosticsType.DOWNLOAD }
        val allText = events.joinToString(" ") { textOf(it) }.lowercase()

        val mintState = when {
            resolver.isEmpty() -> UNKNOWN
            resolver.any { it.severity == DiagnosticsSeverity.ERROR } &&
                resolver.none { textOf(it).contains("winner", true) } -> "failed"
            resolver.any {
                val t = textOf(it).lowercase()
                "winner" in t || "minted" in t || "mint ok" in t
            } -> "yes"
            resolver.any { "start" in textOf(it).lowercase() } -> "started, result not known yet"
            else -> "seen, result not known yet"
        }
        val mintMs = resolver.lastOrNull { it.durationMs != null }?.durationMs
            ?: find(events, Regex("""(?i)mint(?:ed)?\D{0,12}(\d+)\s*ms"""))?.toLongOrNull()
        val streamType = find(events, Regex("""(?i)(?:protocol|stream|type|container)[=: ]+(hls|dash|mp4|mkv|webm|mov|ts|progressive|m3u8|mpd)"""))
            ?: when {
                "hls" in allText || "m3u8" in allText -> "hls"
                "dash" in allText || "mpd" in allText -> "dash"
                "mp4" in allText -> "mp4"
                "mkv" in allText || "matroska" in allText -> "mkv"
                else -> UNKNOWN
            }
        val downloadBytes = find(download, Regex("""(\d[\d,]*)\s+of\s+(\d[\d,]*)\s+bytes"""))
            ?.let { done ->
                val total = find(download, Regex("""\d[\d,]*\s+of\s+(\d[\d,]*)\s+bytes"""))
                if (total != null) "$done of $total bytes" else "$done bytes"
            }
            ?: find(download, Regex("""(?i)(?:bytes|downloaded)[=: ]+(\d[\d,]*)"""))?.let { "$it bytes" }
            ?: UNKNOWN
        val bytes = find(events, Regex("""(?i)(?:bytes|loaded|received)[=: ]+(\d[\d,.]*\s*(?:B|KB|MB|GB)?)"""))
            ?: downloadBytes
        val speed = find(events, Regex("""(?i)(\d[\d,.]*\s*(?:B|KB|MB|GB)/s)""")) ?: UNKNOWN
        val buffered = find(events, Regex("""(?i)buffered[=: ]+\+?(\d+(?:\.\d+)?\s*(?:s|ms|%))"""))
            ?: find(events, Regex("""\+(\d+)s\b"""))?.let { "+${it}s" }
            ?: UNKNOWN
        val lastPlay = latest(events, DiagnosticsType.PLAYBACK)
        val playerState = when {
            lastPlay == null -> UNKNOWN
            lastPlay.severity == DiagnosticsSeverity.ERROR -> "error: " + clean(lastPlay.error ?: lastPlay.summary)
            "failover" in textOf(lastPlay).lowercase() -> "failover: " + clean(lastPlay.summary)
            else -> clean(lastPlay.summary)
        }
        val icon = find(events, Regex("""(?i)icon[=: ]+(play|pause|loading|error)""")) ?: UNKNOWN
        val seekbar = find(events, Regex("""(?i)(?:seekbar|position)[=: ]+(\d+:\d{2}(?::\d{2})?\s*/\s*\d+:\d{2}(?::\d{2})?)"""))
            ?: find(events, Regex("""\b(\d+:\d{2}(?::\d{2})?\s*/\s*\d+:\d{2}(?::\d{2})?)\b"""))
            ?: UNKNOWN
        val errorCode = find(events, Regex("""(?i)(?:http|error code|code)[=: ]+(\d{3})"""))
            ?: events.lastOrNull { it.severity == DiagnosticsSeverity.ERROR }
                ?.let { clean(it.outcome ?: it.error) }?.takeIf { it.isNotEmpty() }
            ?: UNKNOWN
        val geo = when {
            "geo" in allText && ("block" in allText || "403" in allText) -> "geo block seen"
            else -> find(events, Regex("""(?i)(?:geo|country|region)[=: ]+([A-Za-z][A-Za-z _\-]{1,30})""")) ?: UNKNOWN
        }
        val downloadOk = downloadBytes != UNKNOWN &&
            (downloadBytes.filter { it.isDigit() }.toLongOrNull() ?: 0L) > 0L
        val playFailed = playback.any { it.severity == DiagnosticsSeverity.ERROR }
        val playOk = playback.any {
            it.severity == DiagnosticsSeverity.INFO &&
                ("started" in textOf(it).lowercase() || "playing" in textOf(it).lowercase())
        }
        val fault = when {
            events.isEmpty() -> "not tested yet"
            geo == "geo block seen" -> "geo"
            downloadOk && playFailed -> "app player/understanding (download bytes proved link)"
            mintState == "failed" -> "recipe/host mint"
            playFailed && !downloadOk -> "not known yet: play failed, download bytes not proved"
            playOk && downloadOk -> "none seen yet"
            playOk -> "none seen yet for play; download not proved"
            else -> "not known yet"
        }
        return Row(
            host = host,
            title = events.asReversed().firstNotNullOfOrNull { it.title?.takeIf { t -> t.isNotBlank() } }
                ?.let { clean(it) } ?: UNKNOWN,
            mintState = mintState,
            mintTime = mintMs?.let { "${it}ms" } ?: UNKNOWN,
            streamType = streamType,
            bytes = bytes,
            speed = speed,
            buffered = buffered,
            playerState = playerState,
            icon = icon,
            seekbar = seekbar,
            errorCode = errorCode,
            geo = geo,
            downloadBytes = downloadBytes,
            fault = fault,
            events = events.size,
            lastEventMs = events.maxOfOrNull { it.timestampMs } ?: 0L,
        )
    }

    /** Plain copyable report. No URLs, tokens, or catalog links. */
    fun report(rows: List<Row>): String {
        val out = StringBuilder("Radd Stream host debug test\n")
        out.appendLine("hosts=${rows.size} tested=${rows.count { it.events > 0 }}")
        for (r in rows) {
            out.appendLine(
                "${r.host} | title=${r.title} | mint=${r.mintState} | mintTime=${r.mintTime}" +
                    " | stream=${r.streamType} | bytes=${r.bytes} | speed=${r.speed}" +
                    " | buffered=${r.buffered} | player=${r.playerState} | icon=${r.icon}" +
                    " | seekbar=${r.seekbar} | error=${r.errorCode} | geo=${r.geo}" +
                    " | download=${r.downloadBytes} | fault=${r.fault} | events=${r.events}"
            )
        }
        return cleanReport(out.toString())
    }

    private fun cleanReport(text: String): String =
        text.replace(urlLike, "[url]").replace(tokenLike, "$1=[redacted]").trimEnd()
}
