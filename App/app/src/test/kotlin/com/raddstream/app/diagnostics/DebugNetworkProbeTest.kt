package com.raddstream.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owned-fixture probe tests: synthetic answers, no real network. */
class DebugNetworkProbeTest {
    private fun answer(
        status: Int?, body: String? = null, country: String? = null,
        range: String? = null, failure: String? = null,
    ) = DebugNetworkProbe.Answer(
        status = status, contentType = "application/vnd.apple.mpegurl",
        bytesRead = body?.length ?: 1024,
        requestHeaderNames = listOf("accept", "origin", "referer", "user-agent"),
        responseHeaderNames = listOf("content-type", "x-radd-client-country"),
        clientCountry = country, clientIpMasked = "203.0.113.0/24",
        contentRange = range, bodyText = body, failureClass = failure,
        elapsedMs = 12,
    )

    @Test fun ownedProbePlaylistSegmentRangeAndAttribution() {
        val seen = mutableListOf<String>()
        val fetcher = DebugNetworkProbe.Fetcher { url, headers, _ ->
            seen += url
            if (url.endsWith("index.m3u8")) {
                answer(200, "#EXTM3U\n#EXTINF:4.0,\nseg000.ts\n", country = "PK")
            } else {
                assertEquals("bytes=0-1023", headers["Range"])
                answer(206, range = "bytes 0-1023/732448", country = "PK")
            }
        }
        val lines = DebugNetworkProbe.run("owned", fetcher)
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("host=owned-fixture step=playlist verdict=PASS status=200"))
        assertTrue(lines[0].contains("country=PK"))
        assertTrue(lines[0].contains("reqHeaders=accept,origin,referer,user-agent"))
        assertTrue(lines[0].contains("cookie=no auth=no"))
        assertTrue(lines[1].contains("step=segment-range verdict=PASS status=206"))
        assertTrue(lines[1].contains("range=bytes 0-1023/732448"))
        assertTrue(seen.all { it.startsWith("https://code-radd.ccwu.cc/download/timing-fixture/") })
        assertFalse(lines.joinToString().contains("https://"))
    }

    @Test fun serverProbeCountryMaskedIpAndGeoReason() {
        val fetcher = DebugNetworkProbe.Fetcher { _, _, _ ->
            answer(403, country = "US")
        }
        val lines = DebugNetworkProbe.run("server", fetcher)
        assertEquals(1, lines.size)
        assertTrue(lines[0].contains("host=radd-server step=version-echo verdict=FAIL status=403"))
        assertTrue(lines[0].contains("country=US"))
        assertTrue(lines[0].contains("clientIp=203.0.113.0/24"))
        assertTrue(lines[0].contains("reason=geo_likely_country_US"))
    }

    @Test fun bare403NeverGuessedGeoAndFailureClassShown() {
        val bare = DebugNetworkProbe.run("server", DebugNetworkProbe.Fetcher { _, _, _ -> answer(403) })
        assertTrue(bare[0].contains("reason=forbidden_not_separated"))
        assertTrue(bare[0].contains("country=not_sent_by_server"))
        val down = DebugNetworkProbe.run("server", DebugNetworkProbe.Fetcher { _, _, _ ->
            answer(null, failure = "SocketTimeoutException")
        })
        assertTrue(down[0].contains("status=none"))
        assertTrue(down[0].contains("reason=timeout_SocketTimeoutException"))
        // Header names + next fallback survive the timeout row.
        assertTrue(down[0].contains("reqHeaders=accept,origin,referer,user-agent"))
        assertTrue(down[0].contains("nextFallback=retry-or-next-host"))
        assertTrue(down[0].contains("cookie=no"))
    }

    @Test fun segmentEscapeRefused() {
        assertEquals(null, DebugNetworkProbe.firstSegmentUrl("#EXTM3U\nhttps://example.invalid/x.ts\n"))
        assertEquals(null, DebugNetworkProbe.firstSegmentUrl("#EXTM3U\n../x.ts\n"))
        assertEquals(null, DebugNetworkProbe.firstSegmentUrl("#EXTM3U\nx.ts?token=abc\n"))
        assertEquals(
            "https://code-radd.ccwu.cc/download/timing-fixture/seg1.m4s",
            DebugNetworkProbe.firstSegmentUrl("#EXTM3U\nseg1.m4s\n"),
        )
    }

    @Test fun scriptProbeWhitelistOnlyNoUserUrl() {
        // Probe allowlist kept even with debug limits removed: a
        // user/catalog URL probe is an invalid line — reported as
        // unknown, never executed.
        val events = emptyList<DiagnosticsEvent>()
        val userUrl = DiagnosticsScriptRunner.run("probe https://example.invalid", events)
        assertTrue(userUrl.ran)
        assertTrue(userUrl.output.contains("unknown command: probe https://example.invalid"))
        val catalog = DiagnosticsScriptRunner.run("probe catalog", events)
        assertTrue(catalog.output.contains("unknown command: probe catalog"))
        val bare = DiagnosticsScriptRunner.run("probe", events)
        assertTrue(bare.output.contains("unknown command: probe"))
        val fetch = DiagnosticsScriptRunner.run("fetch owned", events)
        assertTrue(fetch.output.contains("unknown command: fetch owned"))
        val help = DiagnosticsScriptRunner.run("help", events)
        assertTrue(help.output.contains("probe owned|server|all"))
    }
}
