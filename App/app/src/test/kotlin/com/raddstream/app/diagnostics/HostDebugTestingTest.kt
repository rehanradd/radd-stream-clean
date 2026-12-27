package com.raddstream.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostDebugTestingTest {
    private fun event(
        id: Long,
        type: DiagnosticsType,
        severity: DiagnosticsSeverity,
        summary: String,
        host: String? = null,
        title: String? = null,
        detail: String? = null,
        error: String? = null,
        durationMs: Long? = null,
    ) = DiagnosticsEvent(id, id * 1000, type, severity, summary, detail, null, title, null, host, error, durationMs)

    @Test
    fun everyKnownHostHasRowBeforeTesting() {
        val rows = HostDebugTesting.build(emptyList())
        assertEquals(23, rows.size)
        assertTrue(rows.all { it.fault == "not tested yet" && it.mintState == HostDebugTesting.UNKNOWN })
    }

    @Test
    fun downloadBytesPlusPlayFailIsAppPlayerFault() {
        val events = listOf(
            event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                "Auto band race winner: 720p protocol=hls icon=loading seekbar=0:00/54:00",
                host = "cineverse", title = "Owned Fixture", durationMs = 420),
            event(2, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
                "Playback failed http 403", host = "cineverse", title = "Owned Fixture", error = "http 403"),
            event(3, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.INFO,
                "Download progress 850 KB/s buffered=+18s", host = "cineverse",
                title = "Owned Fixture", detail = "590000000 of 900000000 bytes"),
        )
        val row = HostDebugTesting.build(events, "cineverse").single()
        assertEquals("yes", row.mintState)
        assertEquals("420ms", row.mintTime)
        assertEquals("hls", row.streamType)
        assertEquals("850 KB/s", row.speed)
        assertEquals("+18s", row.buffered)
        assertEquals("loading", row.icon)
        assertEquals("0:00/54:00", row.seekbar)
        assertEquals("403", row.errorCode)
        assertTrue(row.downloadBytes.contains("590000000"))
        assertTrue(row.fault.startsWith("app player"))
    }

    @Test
    fun domainEventsNeverCreateRowsAndListingIsNotTested() {
        val events = listOf(
            event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                "[mint] GET /x status=200", host = "cdn.example.invalid",
                detail = "door=mint kind=html"),
            event(2, DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                "Auto race start", detail = "hosts=vixsrc,insertunit"),
            event(3, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.INFO, "playing"),
        )
        val rows = HostDebugTesting.build(events)
        assertEquals(23, rows.size)
        val header = HostDebugTesting.header(events, rows)
        assertTrue(header.contains("hosts=23 proven=18 testing=5"))
        assertTrue(header.contains("testedThisSession=0"))
        assertTrue(header.contains("candidateSeen=2"))
        assertTrue(header.contains("otherDomainEvents=1"))
        assertTrue(header.contains("unattributedEvents=1"))
        val vixsrc = rows.first { it.host == "vixsrc" }
        assertEquals("proven", vixsrc.status)
        assertEquals("candidate seen", vixsrc.session)
    }

    @Test
    fun vixsrcZeroEventsProvenNotTested() {
        val row = HostDebugTesting.build(emptyList(), "vixsrc").single()
        assertEquals("proven", row.status)
        assertEquals("not tested this session", row.session)
        assertEquals("not sent by server", row.clientCountry)
    }

    @Test
    fun insertunitExtractFailReasonExactGeoNotClaimed() {
        val events = listOf(
            event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.ERROR,
                "Recipe failed: insertunit", host = "insertunit",
                detail = "class=extract_failed step=2 http=0 mintedOk=false"),
        )
        val row = HostDebugTesting.build(events, "insertunit").single()
        assertEquals("tested", row.session)
        assertTrue(row.reason.contains("extract_failed step=2"))
        assertFalse(row.reason.contains("geo"))
        assertEquals("next copy/host", row.nextFallback)
    }

    @Test
    fun geoClassificationNeverGuessed() {
        fun rowFor(detail: String) = HostDebugTesting.build(
            listOf(event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.ERROR,
                "Recipe failed", host = "insertunit", detail = detail)),
            "insertunit",
        ).single()
        assertTrue(rowFor("class=http_status http=451").reason.contains("geo/legal"))
        assertTrue(rowFor("class=http_status http=403 respCountry=PK")
            .reason.contains("geo block likely (403, country=PK)"))
        val bare = rowFor("class=http_status http=403")
        assertTrue(bare.reason.contains("not separated yet"))
        assertEquals("not separated yet (403 alone)", bare.geo)
    }

    @Test
    fun stampedPlayAndDownloadActionsCountTestedAndTitles() {
        // 28 Dec 2026: Detail/Player/Download rows now stamp host;
        // a stamped play action tests its host, a stamped download
        // tests a second, and attemptedTitles counts distinct
        // stamped titles (same title twice = one).
        val events = listOf(
            event(1, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.INFO,
                "action play-tap", host = "todayfiles", title = "Dalimb"),
            event(2, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.INFO,
                "player first-frame", host = "todayfiles", title = "Dalimb"),
            event(3, DiagnosticsType.DOWNLOAD, DiagnosticsSeverity.INFO,
                "download bytes", host = "mxdrop", title = "Grey",
                detail = "kind=progressive bytes=100 total=200"),
            event(4, DiagnosticsType.RESOLVER, DiagnosticsSeverity.INFO,
                "Auto race start", detail = "hosts=vixsrc,insertunit"),
            event(5, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.INFO,
                "player bytes", host = "cdn.example.invalid", title = "Other"),
        )
        val rows = HostDebugTesting.build(events)
        assertEquals("tested", rows.first { it.host == "todayfiles" }.session)
        assertEquals("tested", rows.first { it.host == "mxdrop" }.session)
        assertEquals("candidate seen", rows.first { it.host == "vixsrc" }.session)
        val header = HostDebugTesting.header(events, rows)
        assertTrue(header.contains("testedThisSession=2"))
        assertTrue(header.contains("attemptedTitles=2"))
        assertTrue(header.contains("otherDomainEvents=1"))
    }

    @Test
    fun reportMasksClientIpAndShowsReason() {
        val events = listOf(
            event(1, DiagnosticsType.RESOLVER, DiagnosticsSeverity.ERROR,
                "Recipe failed", host = "insertunit",
                detail = "class=http_status http=403 respCountry=PK " +
                    "clientCountry=PK clientIp=203.0.113.77 serverIp=198.51.100.9 status=403"),
        )
        val report = HostDebugTesting.report(
            HostDebugTesting.build(events, "insertunit"), events)
        assertTrue(report.contains("clientIp=203.0.113.0/24"))
        assertFalse(report.contains("203.0.113.77"))
        assertTrue(report.contains("country=PK"))
        assertTrue(report.contains("httpStatus=403"))
        assertTrue(report.contains("nextFallback=next copy/host"))
    }

    @Test
    fun reportHasNoUrlOrToken() {
        val events = listOf(
            event(1, DiagnosticsType.PLAYBACK, DiagnosticsSeverity.ERROR,
                "failed https://example.invalid/x?token=abc123", host = "vidout", error = "token=abc123"),
        )
        val report = HostDebugTesting.report(HostDebugTesting.build(events, "vidout"))
        assertFalse(report.contains("example.invalid"))
        assertFalse(report.contains("abc123"))
        assertTrue(report.contains("vidout"))
    }
}
