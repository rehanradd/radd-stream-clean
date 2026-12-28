package com.raddstream.app.diagnostics

/**
 * In-app host debug testing report (27 Dec 2026, host truth 28 Dec).
 *
 * Read-only over already-redacted [DiagnosticsEvent]s. It never mints,
 * fetches, opens a catalog link, or shows a URL/token. Exactly the 23
 * known hosts always have a row (proven 18 + testing 5): a request
 * DOMAIN stamped on an event never creates a row, it is counted in the
 * header as other-domain evidence. A race-start `hosts=a,b,c` listing
 * is "candidate seen", never "tested" — tested means a host-stamped
 * mint/play/download attempt. Geo is never guessed (D2, 28 Dec):
 * only 451 or an explicit block marker on the failing event claims
 * geo; respCountry/clientCountry echoes alone never do, and
 * country=none is unknown. Parsing reads the FULL redacted detail
 * (D1): the 160-char cut is display-only, so status/geo/IP facts at
 * the end of a long detail still classify. A zero-of-total download
 * never proves a player fault (D3) and the LATEST play outcome
 * decides, so a recovered play clears an older failure.
 */
object HostDebugTesting {
    const val UNKNOWN = "not known yet"

    /** D9 waiting-reason enum the debug row accepts verbatim. */
    val WAITING_REASONS = setOf(
        "waiting_wifi", "wifi_deferred", "slot_busy", "queue_full",
        "concurrency_limit", "waiting_network", "paused", "preparing",
        "resolving", "retry_backoff", "storage", "panel_disabled",
    )

    /** Proven 18 first, then testing 5. Row status reads this split. */
    val KNOWN_HOSTS = listOf(
        "vixsrc", "cineverse", "vstream", "vidara", "vidout", "vidrift",
        "vsembed", "gd_mirror", "earnvids", "insertunit", "streamhg",
        "ultramod", "mxdrop", "filesunny", "todayfiles", "videst",
        "vidraft", "vidrock_dl",
        "hubcloud", "vidbolt", "gd_metadata", "hubcloud_dl", "hubcloud_ist",
    )
    val PROVEN_HOSTS = KNOWN_HOSTS.take(18)
    val TESTING_HOSTS = KNOWN_HOSTS.drop(18)

    data class Row(
        val host: String,
        val status: String,
        val session: String,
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
        val httpStatus: String,
        val country: String,
        val clientCountry: String,
        val clientIp: String,
        val serverIp: String,
        val geo: String,
        val reason: String,
        val nextFallback: String,
        /** Request header NAMES on the latest failure (timeout
         *  truth), comma-joined; names only, never values. */
        val requestHeaderNames: String = UNKNOWN,
        val downloadBytes: String,
        val headerNames: String,
        val waitingReason: String,
        val queuePosition: String,
        val fault: String,
        val events: Int,
        val lastEventMs: Long,
    )

    private val urlLike = Regex("""https?://\S+""")
    private val tokenLike = Regex("""(?i)\b(token|key|auth|secret|password|signature)=\S+""")

    /** Full redacted text for PARSING (D1: never length-cut). */
    private fun redact(text: String?): String =
        (text ?: "").replace(urlLike, "[url]").replace(tokenLike, "$1=[redacted]")
            .replace(Regex("""\s+"""), " ").trim()

    /** Display text only: redacted, then cut for the row. */
    private fun clean(text: String?): String = redact(text).take(160)

    private fun textOf(e: DiagnosticsEvent): String =
        redact(listOfNotNull(e.summary, e.detail, e.quality, e.error, e.outcome).joinToString(" "))

    /** Hosts named by a race-start listing (`hosts=a,b,c`), if any. */
    private fun listedHosts(e: DiagnosticsEvent): List<String> {
        val m = Regex("""hosts=([A-Za-z0-9_,\-]+)""").find(textOf(e)) ?: return emptyList()
        return m.groupValues[1].split(',').map { it.trim().lowercase() }
            .filter { it in KNOWN_HOSTS }
    }

    /** Recipe host aliases seen on device -> canonical row host. */
    private val HOST_ALIASES = mapOf(
        "vidrock" to "vidrock_dl", "gd" to "gd_mirror",
        "gdmirror" to "gd_mirror", "earn" to "earnvids",
        "insert" to "insertunit", "stream" to "streamhg",
        "ultra" to "ultramod", "mx" to "mxdrop",
        "today" to "todayfiles", "file" to "filesunny",
    )

    fun canonicalHost(raw: String?): String? {
        val h = raw?.trim()?.lowercase()?.replace('-', '_')
            ?.takeIf { it.isNotBlank() } ?: return null
        return HOST_ALIASES[h] ?: h
    }

    private fun stampedHost(e: DiagnosticsEvent): String? =
        canonicalHost(e.host)
            // Detail fallback: host=<name> recorded in text when the
            // structured field was not stamped (timeout paths).
            ?: Regex("""(?i)\bhost=([a-z][a-z0-9_]*)\b""")
                .find(textOf(e))?.groupValues?.get(1)
                ?.let { canonicalHost(it) }
                ?.takeIf { it in KNOWN_HOSTS }

    private fun find(events: List<DiagnosticsEvent>, regex: Regex): String? =
        events.asReversed().firstNotNullOfOrNull { regex.find(textOf(it))?.groupValues?.getOrNull(1) }
            ?.takeIf { it.isNotBlank() }?.let { clean(it) }

    private fun latest(events: List<DiagnosticsEvent>, type: DiagnosticsType): DiagnosticsEvent? =
        events.lastOrNull { it.type == type }

    /** Header truth counts; never hosts>23, never tested>23. */
    fun header(events: List<DiagnosticsEvent>, rows: List<Row>): String {
        val otherDomain = events.count { e ->
            val h = stampedHost(e); h != null && h !in KNOWN_HOSTS
        }
        val unattributed = events.count { e ->
            stampedHost(e) == null && listedHosts(e).isEmpty() &&
                (e.type == DiagnosticsType.PLAYBACK || e.type == DiagnosticsType.DOWNLOAD)
        }
        // Distinct titles with a known-host stamp: the checker
        // cross-checks tested hosts against titles actually tried.
        val attemptedTitles = events
            .filter { stampedHost(it) in KNOWN_HOSTS }
            .mapNotNull { e -> e.title?.trim()?.takeIf { it.isNotBlank() }
                ?: Regex("""(?i)title=([^|]+)""").find(textOf(e))
                    ?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } }
            .distinct().size
        return "hosts=${KNOWN_HOSTS.size} proven=${PROVEN_HOSTS.size} testing=${TESTING_HOSTS.size}" +
            " testedThisSession=${rows.count { it.session == "tested" }}" +
            " candidateSeen=${rows.count { it.session == "candidate seen" }}" +
            " notTested=${rows.count { it.session == "not tested this session" }}" +
            " otherDomainEvents=$otherDomain unattributedEvents=$unattributed" +
            " attemptedTitles=$attemptedTitles"
    }

    fun build(events: List<DiagnosticsEvent>, selectedHost: String? = null): List<Row> {
        val byHost = linkedMapOf<String, MutableList<DiagnosticsEvent>>()
        KNOWN_HOSTS.forEach { byHost[it] = mutableListOf() }
        val candidateSeen = mutableSetOf<String>()
        for (e in events) {
            val stamped = stampedHost(e)
            if (stamped != null && stamped in KNOWN_HOSTS) {
                byHost.getValue(stamped).add(e)
            }
            // Listing alone never tests a host; it only marks candidacy.
            candidateSeen += listedHosts(e)
        }
        val hosts = if (selectedHost == null) KNOWN_HOSTS
            else listOf(selectedHost.trim().lowercase())
        return hosts.map { host ->
            row(host, byHost[host].orEmpty(), host in candidateSeen, events)
        }
    }

    /**
     * Exact failure reason + next fallback from class/step/http/
     * mintedOk/country facts already recorded. Geo never guessed.
     */
    fun reasonOf(events: List<DiagnosticsEvent>): Pair<String, String> {
        // Latest failure row: ERROR, or a WARNING resolver row
        // carrying class= (mint timeouts recorded as WARNING
        // before 28 Dec 2026 were invisible to this parser, so
        // the row read reason=none while the mint had timed out).
        val error = events.lastOrNull { e ->
            e.severity == DiagnosticsSeverity.ERROR ||
                (e.severity == DiagnosticsSeverity.WARNING &&
                    e.type == DiagnosticsType.RESOLVER &&
                    Regex("""(?i)class=[a-z_]+""").containsMatchIn(textOf(e)))
        } ?: return "none seen yet" to "none seen yet"
        val text = textOf(error)
        val http = find(listOf(error), Regex("""(?i)(?:http|status|code)[=: ]+(\d{3})"""))
            ?.toIntOrNull()
        val cls = find(listOf(error), Regex("""(?i)class=([a-z_]+)"""))?.lowercase()
        val step = find(listOf(error), Regex("""(?i)step=(\d+)"""))
        val mintedOk = find(listOf(error), Regex("""(?i)mintedOk=(true|false)"""))
        val timeoutMs = find(listOf(error), Regex("""(?i)timeout(?:Ms)?=(\d+)(?:ms)?"""))
        val reqHeaders = find(
            listOf(error),
            Regex("""(?i)reqHeaders=([a-z0-9_,\-]+)"""),
        )?.lowercase()
        // D2: geo evidence comes from the FAILING event only, and
        // only as 451 or an explicit block marker. respCountry is a
        // server echo and clientCountry is the phone's own country:
        // neither proves the host blocked by geography.
        val respCountry = find(listOf(error), Regex("""(?i)respCountry=([A-Za-z]{2})\b"""))
            ?.uppercase()
        val explicitBlock = Regex(
            """(?i)\b(geo|region|country)[_ \-]?(block|blocked|restricted|restriction)\b""" +
                """|(not available|unavailable|blocked) in your (country|region)""",
        ).containsMatchIn(text)
        return when {
            // Mint timeout: exact step/budget/header-names truth,
            // and the next step is the next copy/host — retrying
            // the same hanging copy is what the race already
            // moved past. Header names prove Referer/Origin/
            // Cookie presence; absent names stay absent.
            cls == "timeout" || "mint_timeout" in text.lowercase() ||
                "timed out" in text.lowercase() ->
                "mint timeout step=${step ?: UNKNOWN}" +
                    " http=${http ?: 0} mintedOk=${mintedOk ?: UNKNOWN}" +
                    (timeoutMs?.let { " timeoutMs=$it" } ?: "") +
                    " reqHeaders=${reqHeaders ?: UNKNOWN}" to
                    "next copy/host"
            http == 451 -> "geo/legal block (451)" to "next copy/host"
            http == 403 && explicitBlock ->
                "geo block likely (403, explicit block marker" +
                    (respCountry?.let { ", respCountry=$it" } ?: "") + ")" to "next copy/host"
            http == 403 ->
                "forbidden 403: geo/token/referer not separated yet" to "next copy/host"
            http == 401 -> "token/auth refused (401)" to "re-mint"
            http == 404 || http == 410 -> "gone (http $http)" to "next copy/host"
            http == 429 -> "rate-limit (429)" to "retry same copy"
            http != null && http >= 500 -> "host error (http $http)" to "retry same copy"
            cls == "extract_failed" || "extract" in text.lowercase() ->
                "extract_failed step=${step ?: UNKNOWN} http=${http ?: 0} mintedOk=${mintedOk ?: UNKNOWN}" to
                    "next copy/host"
            cls == "network" || "network" in text.lowercase() ->
                "network error" to "retry same copy"
            cls == "invalid_recipe" -> {
                val probeCode = find(listOf(error), Regex("""(?i)probeCode=([a-z0-9_]+)"""))
                (if (probeCode != null) "invalid_recipe (probeCode=$probeCode)" else "invalid_recipe") to
                    "next copy/host"
            }
            mintedOk == "true" && ("expir" in text.lowercase() || http == 403 || http == 410) ->
                "expired minted link (mintedOk=true)" to "re-mint"
            http != null -> "http $http class=${cls ?: UNKNOWN} step=${step ?: UNKNOWN}" to "next copy/host"
            else -> "class=${cls ?: UNKNOWN} step=${step ?: UNKNOWN} mintedOk=${mintedOk ?: UNKNOWN}" to
                "next copy/host"
        }
    }

    private fun row(
        host: String,
        events: List<DiagnosticsEvent>,
        candidateSeen: Boolean,
        allEvents: List<DiagnosticsEvent>,
    ): Row {
        val resolver = events.filter { it.type == DiagnosticsType.RESOLVER }
        val playback = events.filter { it.type == DiagnosticsType.PLAYBACK }
        val download = events.filter { it.type == DiagnosticsType.DOWNLOAD }
        val allText = events.joinToString(" ") { textOf(it) }.lowercase()

        val status = when (host) {
            in PROVEN_HOSTS -> "proven"
            in TESTING_HOSTS -> "testing"
            else -> "unknown host"
        }
        // Tested = host-stamped mint/play/download attempt event.
        val tested = events.any {
            it.type == DiagnosticsType.RESOLVER ||
                it.type == DiagnosticsType.PLAYBACK ||
                it.type == DiagnosticsType.DOWNLOAD
        }
        val session = when {
            tested -> "tested"
            candidateSeen -> "candidate seen"
            else -> "not tested this session"
        }
        val mintState = when {
            resolver.isEmpty() -> UNKNOWN
            resolver.any {
                it.severity == DiagnosticsSeverity.ERROR ||
                    Regex("""(?i)class=(timeout|network|extract_failed|http_status|invalid_recipe)""")
                        .containsMatchIn(textOf(it))
            } &&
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
        // Done/total come from the SAME latest event (D3): pairing a
        // fresh "0 of ..." with an older total invented proof.
        val pair = download.asReversed().firstNotNullOfOrNull { e ->
            Regex("""(\d[\d,]*)\s+of\s+(\d[\d,]*)\s+bytes""").find(textOf(e))
        }
        val downloadDoneBytes: Long? = pair?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
            ?: find(download, Regex("""(?i)(?:bytes|downloaded)[=: ]+(\d[\d,]*)"""))
                ?.replace(",", "")?.toLongOrNull()
        val downloadBytes = when {
            pair != null -> "${pair.groupValues[1]} of ${pair.groupValues[2]} bytes"
            downloadDoneBytes != null -> "$downloadDoneBytes bytes"
            else -> UNKNOWN
        }
        val bytes = find(events, Regex("""(?i)(?:bytes|loaded|received)[=: ]+(\d[\d,.]*\s*(?:B|KB|MB|GB)?)"""))
            ?: downloadBytes
        val speed = find(events, Regex("""(?i)(\d[\d,.]*\s*(?:B|KB|MB|GB)/s)""")) ?: UNKNOWN
        val buffered = find(events, Regex("""(?i)buffered[=: ]+(\+?\d+(?:\.\d+)?\s*(?:s|ms|%))"""))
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
        val httpStatus = find(events, Regex("""(?i)(?:status|http)[=: ]+(\d{3})""")) ?: UNKNOWN
        val errorCode = find(events, Regex("""(?i)(?:http|error code|code)[=: ]+(\d{3})"""))
            ?: events.lastOrNull { it.severity == DiagnosticsSeverity.ERROR }
                ?.let { clean(it.outcome ?: it.error) }?.takeIf { it.isNotEmpty() }
            ?: UNKNOWN
        // Country/IP: row facts first, then last server echo anywhere
        // this session (client identity is the phone, not the host).
        // Server-echo country only (D2): respCountry, else a plain
        // country= code. clientCountry stays its own field below;
        // country=none/unknown/null never matches the 2-letter code
        // shape, so it reads UNKNOWN instead of a fake country.
        val country = find(events, Regex("""(?i)respCountry=([A-Za-z]{2})\b"""))?.uppercase()
            ?: find(events, Regex("""(?i)(?<!client)(?<!resp)country=([A-Za-z]{2})\b"""))?.uppercase()
            ?: UNKNOWN
        val clientCountry = find(events, Regex("""(?i)clientCountry=([A-Za-z]{2})\b"""))?.uppercase()
            ?: find(allEvents, Regex("""(?i)clientCountry=([A-Za-z]{2})\b"""))?.uppercase()
            ?: "not sent by server"
        val clientIp = find(events, Regex("""(?i)clientIp=([0-9a-fA-F:.]+)"""))
            ?: find(allEvents, Regex("""(?i)clientIp=([0-9a-fA-F:.]+)"""))
            ?: "not sent by server"
        val serverIp = find(events, Regex("""(?i)serverIp=([0-9a-fA-F:.]+)""")) ?: UNKNOWN
        val (reason, nextFallback) = reasonOf(events)
        // Header names from the latest event that recorded them
        // (the timed-out request first): names only.
        val requestHeaderNames = find(
            events, Regex("""(?i)reqHeaders=([a-z0-9_,\-]+)"""),
        )?.lowercase() ?: UNKNOWN
        val geo = when {
            reason.startsWith("geo/legal") || reason.startsWith("geo block") -> reason
            reason.startsWith("forbidden 403") -> "not separated yet (403 alone)"
            else -> UNKNOWN
        }
        // D3: only real downloaded bytes > 0 prove the link; a
        // zero-of-total row proves nothing about the player.
        val downloadOk = (downloadDoneBytes ?: 0L) > 0L
        // D3: the LATEST play outcome decides. An older failure
        // cleared by a later started/playing/first-frame is history,
        // and a fresh failure after an older success is the truth.
        val latestOutcome = playback.asReversed().firstOrNull { e ->
            val t = textOf(e).lowercase()
            e.severity == DiagnosticsSeverity.ERROR ||
                (e.severity == DiagnosticsSeverity.INFO &&
                    ("started" in t || "playing" in t || "first-frame" in t))
        }
        val playFailed = latestOutcome?.severity == DiagnosticsSeverity.ERROR
        val playOk = latestOutcome != null && !playFailed
        val fault = when {
            !tested -> "not tested yet"
            geo.startsWith("geo") -> "geo: $reason"
            downloadOk && playFailed -> "app player/understanding (download bytes proved link)"
            mintState == "failed" -> "recipe/host mint: $reason"
            playFailed && !downloadOk ->
                "not known yet: latest play failed, download bytes not proved" +
                    (if (downloadDoneBytes == 0L) " (zero bytes downloaded)" else "") +
                    "; $reason"
            playOk && downloadOk -> "none seen yet"
            playOk -> "none seen yet for play; download not proved"
            else -> "not known yet"
        }
        // D9 (debug slice): waiting reason enum + queue number from
        // download events when the pump records them; a later
        // progress/complete row clears a stale waiting state.
        val waitingIdx = download.indexOfLast {
            Regex("""(?i)waitingReason[=: ]|waiting for wi-?fi|waiting[=: ]""")
                .containsMatchIn(textOf(it))
        }
        val progressIdx = download.indexOfLast { e ->
            val t = textOf(e).lowercase()
            "complete" in t || (Regex("""(\d[\d,]*)\s+of\s+\d[\d,]*\s+bytes""")
                .find(t)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull() ?: 0L) > 0L
        }
        val waitingEvent = download.getOrNull(waitingIdx)
            ?.takeIf { waitingIdx > progressIdx }
        val waitingReason = when {
            waitingEvent == null && download.isEmpty() -> UNKNOWN
            waitingEvent == null -> "not waiting"
            else -> {
                val raw = find(listOf(waitingEvent),
                    Regex("""(?i)waitingReason[=: ]+([a-z][a-z_\-]*)"""))?.lowercase()
                    ?.replace('-', '_')
                when {
                    raw != null && raw in WAITING_REASONS -> raw
                    raw != null -> "unknown ($raw)"
                    "wi-fi" in textOf(waitingEvent).lowercase() ||
                        "wifi" in textOf(waitingEvent).lowercase() -> "waiting_wifi"
                    else -> "unknown"
                }
            }
        }
        val queuePosition = waitingEvent?.let { e ->
            find(listOf(e), Regex("""(?i)(?:queuePosition|queue)[=: #]+(\d+)"""))
                ?: find(listOf(e), Regex("""(?i)number (\d+) in (?:the )?queue"""))
        } ?: UNKNOWN
        return Row(
            host = host,
            status = status,
            session = session,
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
            httpStatus = httpStatus,
            country = country,
            clientCountry = clientCountry,
            clientIp = clientIp,
            serverIp = serverIp,
            geo = geo,
            reason = reason,
            nextFallback = nextFallback,
            requestHeaderNames = requestHeaderNames,
            downloadBytes = downloadBytes,
            headerNames = find(events,
                Regex("""(?i)(?:headerNames|reqHeaders|headers)[=: ]+([a-z0-9_,\- ]+)"""))
                ?.trim() ?: UNKNOWN,
            waitingReason = waitingReason,
            queuePosition = queuePosition,
            fault = fault,
            events = events.size,
            lastEventMs = events.maxOfOrNull { it.timestampMs } ?: 0L,
        )
    }

    /** Export masks client IP to /24; debug row keeps it full. */
    fun maskIp(ip: String): String {
        val parts = ip.split('.')
        return if (parts.size == 4 && parts.all { it.toIntOrNull() != null }) {
            "${parts[0]}.${parts[1]}.${parts[2]}.0/24"
        } else {
            ip
        }
    }

    /** Plain copyable report. No URLs, tokens, or catalog links. */
    fun report(rows: List<Row>, events: List<DiagnosticsEvent> = emptyList()): String {
        val out = StringBuilder("Radd Stream host debug test\n")
        out.appendLine(header(events, rows))
        for (r in rows) {
            out.appendLine(
                "${r.host} | status=${r.status} | session=${r.session}" +
                    " | title=${r.title} | mint=${r.mintState} | mintTime=${r.mintTime}" +
                    " | stream=${r.streamType} | bytes=${r.bytes} | speed=${r.speed}" +
                    " | buffered=${r.buffered} | player=${r.playerState} | icon=${r.icon}" +
                    " | seekbar=${r.seekbar} | error=${r.errorCode} | httpStatus=${r.httpStatus}" +
                    " | country=${r.country} | clientCountry=${r.clientCountry}" +
                    " | clientIp=${maskIp(r.clientIp)} | serverIp=${r.serverIp}" +
                    " | geo=${r.geo} | reason=${r.reason} | nextFallback=${r.nextFallback}" +
                    " | reqHeaders=${r.requestHeaderNames} | headers=${r.headerNames}" +
                    " | download=${r.downloadBytes} | waiting=${r.waitingReason}" +
                    " | queue=${r.queuePosition} | fault=${r.fault} | events=${r.events}"
            )
        }
        return cleanReport(out.toString())
    }

    private fun cleanReport(text: String): String =
        text.replace(urlLike, "[url]").replace(tokenLike, "$1=[redacted]").trimEnd()
}
