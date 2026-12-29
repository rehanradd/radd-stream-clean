package com.raddstream.app

import com.raddstream.app.data.HelperHostApi
import com.raddstream.app.data.ScriptLang
import com.raddstream.app.data.ScriptPackage
import com.raddstream.app.data.ScriptSafety
import com.raddstream.app.data.WhitelistScriptRunner
import com.raddstream.app.data.cache.HlsKeepDownloader
import com.raddstream.app.data.cache.MegaCrypto
import com.raddstream.app.data.cache.MegaDecryptProxy
import com.raddstream.app.data.downloads.HLS_FILE_DISK_RESERVE_BYTES
import com.raddstream.app.data.downloads.HLS_FILE_TOTAL_MAX_BYTES
import com.raddstream.app.data.downloads.hlsDiskAllowsAppend
import com.raddstream.app.data.downloads.hlsSegmentWindowFor
import com.raddstream.app.network.DynamicServerDiscovery
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Remaining-risk caps: HLS unknown segments/disk, gateway, Mega, ScriptEngine. */
class RemainingRisks20261229Test {

    @Test
    fun hlsWindow_unknownSegmentsStartNarrow_observedSmallWidens() {
        assertEquals(2, hlsSegmentWindowFor(0L, 6))
        assertEquals(6, hlsSegmentWindowFor(2L * 1024 * 1024, 6))
        assertEquals(3, hlsSegmentWindowFor(6L * 1024 * 1024, 6))
        assertEquals(2, hlsSegmentWindowFor(12L * 1024 * 1024, 6))
        assertEquals(1, hlsSegmentWindowFor(64L * 1024 * 1024, 6))
        assertEquals(1, hlsSegmentWindowFor(0L, 1))
    }

    @Test
    fun hlsDisk_reserveAndTotalCapRefuse() {
        assertTrue(hlsDiskAllowsAppend(0L, 1024L, null))
        assertTrue(
            hlsDiskAllowsAppend(0L, 1024L, HLS_FILE_DISK_RESERVE_BYTES + 1024L),
        )
        assertFalse(
            hlsDiskAllowsAppend(0L, 1024L, HLS_FILE_DISK_RESERVE_BYTES),
        )
        assertFalse(hlsDiskAllowsAppend(HLS_FILE_TOTAL_MAX_BYTES, 1L, null))
        assertFalse(hlsDiskAllowsAppend(-1L, 1L, null))
    }

    @Test
    fun keepCacheCap_totalAndReserve() {
        assertFalse(HlsKeepDownloader.hlsKeepOverCap(1024L, null))
        assertTrue(
            HlsKeepDownloader.hlsKeepOverCap(
                HlsKeepDownloader.MAX_KEEP_BYTES + 1L, null,
            ),
        )
        assertTrue(HlsKeepDownloader.hlsKeepOverCap(0L, 1024L))
        assertFalse(
            HlsKeepDownloader.hlsKeepOverCap(
                0L, HlsKeepDownloader.KEEP_DISK_RESERVE_BYTES,
            ),
        )
    }

    @Test
    fun gatewayBodyCapAndCandidateCap() {
        val small = """{"primary":"https://a.example.org","backups":[],"v":"2.0.0"}"""
        assertEquals(
            small,
            DynamicServerDiscovery.readCappedText(
                ByteArrayInputStream(small.toByteArray()),
            ),
        )
        val huge = ByteArray(DynamicServerDiscovery.MAX_GATEWAY_BODY_BYTES + 10) { 'x'.code.toByte() }
        assertNull(
            DynamicServerDiscovery.readCappedText(ByteArrayInputStream(huge)),
        )
        val many = buildString {
            append("""{"primary":"https://a.example.org","backups":[""")
            repeat(50) { append(""""https://b$it.example.org",""") }
            append("""],"v":"2.0.0"}""")
        }
        val (_, backups) = DynamicServerDiscovery.parseJsonNodes(many)
        assertEquals(DynamicServerDiscovery.MAX_GATEWAY_CANDIDATES, backups.size)
    }

    @Test
    fun megaWindowAndReadCaps() {
        val merged = MegaCrypto.unmergeKey(ByteArray(32) { (it * 3 + 1).toByte() })
        var fetchedWindow = -1L
        val proxy = MegaDecryptProxy(
            gUrl = "https://gfs.example.invalid/file",
            key = merged,
            size = 8L * 1024 * 1024,
            fetcher = MegaDecryptProxy.MegaCiphertextFetcher { start, end ->
                fetchedWindow = end - start + 1
                ByteArray((end - start + 1).toInt())
            },
            windowBytes = 512L * 1024 * 1024,
        )
        try {
            proxy.readPlain(0L, 16)
            assertEquals(MegaDecryptProxy.MAX_WINDOW_BYTES, fetchedWindow)
            try {
                proxy.readPlain(0L, MegaDecryptProxy.MAX_READ_PLAIN_BYTES + 1)
                fail("oversize readPlain must refuse")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        } finally {
            proxy.close()
        }
    }

    private fun pkg(source: String) = ScriptPackage(
        name = "sample", lang = ScriptLang.PYTHON, version = 2,
        source = source, sha256 = WhitelistScriptRunner.sha256Hex(source),
        mode = "published", masterEnabled = true, schedule = "manual",
    )

    private val host = object : HelperHostApi {
        override fun call(api: String, args: List<Any?>): Any? =
            mapOf("ok" to true)
    }

    @Test
    fun scriptDeepNestingRefusedNotStackOverflow() {
        val source = "x = " + "not ".repeat(500) + "true\n" +
            "helper.report_result(x)\n"
        val out = WhitelistScriptRunner.run(pkg(source), true, false, 0, 1000, host)
        assertFalse(out.ran)
    }

    @Test
    fun scriptConcatDoublingRefusedNotOom() {
        val source = buildString {
            append("a = '").append("x".repeat(4000)).append("'\n")
            append("b = a + a\n")
            append("c = b + b\n")
            append("d = c + c\n")
            append("helper.report_result(d)\n")
        }
        val out = WhitelistScriptRunner.run(pkg(source), true, false, 0, 1000, host)
        assertFalse(out.ran)
    }

    @Test
    fun scriptValidateCaps() {
        assertEquals(
            ScriptSafety.Reject.TOO_BIG,
            ScriptSafety.validate("x".repeat(ScriptSafety.MAX_SCRIPT_BYTES + 1)),
        )
        assertEquals(
            ScriptSafety.Reject.TOO_MANY_ACTIONS,
            ScriptSafety.validate("x", actionCount = -1),
        )
        assertEquals(
            ScriptSafety.Reject.TOO_MANY_ACTIONS,
            ScriptSafety.validate(
                "x", apisUsed = List(ScriptSafety.MAX_ACTIONS + 1) { "showToast" },
            ),
        )
        // Overflow-safe daily cap.
        assertTrue(ScriptSafety.helperDailyCap(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE) > 0)
    }
}
