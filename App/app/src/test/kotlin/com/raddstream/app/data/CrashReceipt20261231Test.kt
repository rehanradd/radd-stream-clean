package com.raddstream.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.CrashReportReceipt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Crash receipt truth (31 Dec 2026): a report is sent only when the
 * server body parses with ok==true. A bare 2xx (captive portal,
 * proxy page, empty/HTML body, ok=false) keeps the queue entry for
 * retry and never fingerprint-suppresses it; duplicate=true with
 * ok=true is landed (server already stored this exact crash).
 */
@RunWith(RobolectricTestRunner::class)
class CrashReceipt20261231Test {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CrashRecorder.uninstall()
        CrashReportUploader.clearQueue(context)
        Telemetry.init(context)
    }

    @After
    fun tearDown() {
        CrashRecorder.uninstall()
        CrashReportUploader.clearQueue(context)
    }

    @Test
    fun receiptBodyParsesExactBackendShape() {
        val gson = buildRaddGson()
        val fresh = gson.fromJson(
            """{"ok":true,"id":"20261231-0123456789abcdef",""" +
                """"fingerprint":"0123456789abcdef","duplicate":false}""",
            CrashReportReceipt::class.java,
        )
        assertTrue(fresh.ok)
        assertEquals("20261231-0123456789abcdef", fresh.id)
        assertEquals("0123456789abcdef", fresh.fingerprint)
        assertFalse(fresh.duplicate)
        val dup = gson.fromJson(
            """{"ok":true,"id":"20261231-0123456789abcdef",""" +
                """"fingerprint":"0123456789abcdef","duplicate":true}""",
            CrashReportReceipt::class.java,
        )
        assertTrue(dup.ok)
        assertTrue(dup.duplicate)
        val refused = gson.fromJson(
            """{"ok":false}""", CrashReportReceipt::class.java,
        )
        assertFalse(refused.ok)
    }

    @Test
    fun landedNeeds2xxAndReceiptOk() {
        val ok = CrashReportUploader.CrashSendResult(200, receiptOk = true)
        assertTrue(CrashReportUploader.isLanded(ok))
        // 200 HTML/empty/ok=false all arrive as receiptOk=false.
        assertFalse(
            CrashReportUploader.isLanded(
                CrashReportUploader.CrashSendResult(200, receiptOk = false),
            ),
        )
        assertFalse(
            CrashReportUploader.isLanded(
                CrashReportUploader.CrashSendResult(404, receiptOk = false),
            ),
        )
        assertFalse(
            CrashReportUploader.isLanded(
                CrashReportUploader.CrashSendResult(500, receiptOk = false),
            ),
        )
        assertFalse(
            CrashReportUploader.isLanded(
                CrashReportUploader.CrashSendResult(-1),
            ),
        )
    }

    private fun withConsent(block: suspend () -> Unit) = runBlocking {
        val settings = ServerSettingsRepository(context)
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        try {
            block()
        } finally {
            settings.saveAnalyticsConsent(false)
            Telemetry.refresh(settings)
        }
    }

    @Test
    fun okReceiptSendsAndDrainsQueue() = withConsent {
        CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("receipt boom"),
        )
        var calls = 0
        CrashReportUploader.flushWith(context) {
            calls++
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertEquals(1, calls)
        assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
    }

    @Test
    fun bare2xxWithoutReceiptKeepsQueueForRetry() = withConsent {
        CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("portal boom"),
        )
        var calls = 0
        CrashReportUploader.flushWith(context) {
            calls++
            // Captive-portal/proxy 200: no parsed ok==true receipt.
            CrashReportUploader.CrashSendResult(200, receiptOk = false)
        }
        assertEquals(3, calls)
        // Kept, not sent, not fingerprint-suppressed.
        assertEquals(1, CrashReportUploader.pendingReports(context).size)
        // A later real receipt still drains the same entry.
        CrashReportUploader.flushWith(context) {
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
    }

    @Test
    fun routeAndServerErrorsKeepQueue() = withConsent {
        CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("route boom"),
        )
        for (code in listOf(404, 429, 500)) {
            CrashReportUploader.flushWith(context) {
                CrashReportUploader.CrashSendResult(code)
            }
            assertEquals(
                "code $code must keep the queue",
                1, CrashReportUploader.pendingReports(context).size,
            )
        }
    }
}
