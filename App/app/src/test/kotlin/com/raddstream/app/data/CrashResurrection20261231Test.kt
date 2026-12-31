package com.raddstream.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Crash-consent resurrection (device proof 31 Dec 2026 ~15:45 PKT):
 * fresh install, Count plays OFF by default (never answered), crash
 * queued, two relaunches uploaded nothing — then toggling ON uploaded
 * the pre-consent crash (backend 27->28). Explicit decline already
 * purged correctly. The fix is two halves, both pinned here:
 * unanswered purges the queue like decline (Telemetry.refresh), and
 * uploads are eligible only at/after the persisted grant stamp
 * (CrashReportUploader.pendingReports), which also covers toggling
 * ON before the launch refresh had a chance to purge.
 */
@RunWith(RobolectricTestRunner::class)
class CrashResurrection20261231Test {

    private lateinit var context: Context
    private lateinit var settings: ServerSettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        settings = ServerSettingsRepository(context)
        CrashRecorder.uninstall()
        CrashReportUploader.clearQueue(context)
        Telemetry.init(context)
    }

    @After
    fun tearDown() = runBlocking {
        CrashRecorder.uninstall()
        // Leave the shared store/snapshot declined, like the other
        // crash suites, so no later class inherits a yes.
        settings.saveAnalyticsConsent(false)
        Telemetry.refresh(settings)
        CrashReportUploader.clearQueue(context)
    }

    private fun writeCrashFile(name: String, crashTimeMs: Long, marker: String) {
        val dir = File(context.filesDir, "crashes").apply { mkdirs() }
        File(dir, name).writeText(
            "time=$crashTimeMs\nkind=jvm\nthread=main\nscreen=home\n" +
                "breadcrumbs:\n---\n" +
                "java.lang.RuntimeException: $marker\n" +
                "\tat com.raddstream.app.Foo.bar(Foo.kt:1)\n",
        )
    }

    @Test
    fun eligibilityNeedsProvablePostGrantCrashTime() {
        assertFalse(CrashReportUploader.isConsentEligible(1_000L, 0L))
        assertFalse(CrashReportUploader.isConsentEligible(0L, 1_000L))
        assertFalse(CrashReportUploader.isConsentEligible(999L, 1_000L))
        assertTrue(CrashReportUploader.isConsentEligible(1_000L, 1_000L))
        assertTrue(CrashReportUploader.isConsentEligible(1_001L, 1_000L))
    }

    @Test
    fun unansweredPurgesQueueAndLaterGrantUploadsNothing() = runBlocking {
        settings.clearAnalyticsConsent()
        assertNull(settings.analyticsConsent.first())
        // Crash recorded while default-OFF, then relaunch refresh.
        CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("pre-consent boom"),
        )
        assertEquals(1, CrashRecorder.listReports(context).size)
        Telemetry.refresh(settings)
        assertFalse(Telemetry.consentAccepted)
        assertEquals(0L, Telemetry.consentGrantedAtMs)
        assertTrue(CrashRecorder.listReports(context).isEmpty())
        // Toggling ON afterwards must not resurrect it.
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        var calls = 0
        CrashReportUploader.flushWith(context) {
            calls++
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertEquals(0, calls)
        assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
    }

    @Test
    fun grantBeforeRefreshStillExpiresPreGrantCrash() = runBlocking {
        // The race half: crash queued while unanswered, toggle ON
        // lands before any not-granted refresh purged the queue.
        // The stamp written with the answer expires it at flush.
        settings.clearAnalyticsConsent()
        val crashTimeMs = System.currentTimeMillis() - 60_000L
        writeCrashFile(
            "crash-20261231-154500-000.txt", crashTimeMs, "pre-consent boom",
        )
        settings.saveAnalyticsConsent(true, nowMs = crashTimeMs + 30_000L)
        Telemetry.refresh(settings)
        assertTrue(Telemetry.consentAccepted)
        var calls = 0
        CrashReportUploader.flushWith(context) {
            calls++
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertEquals(0, calls)
        // Expired means purged, not just skipped this once.
        assertTrue(CrashRecorder.listReports(context).isEmpty())
        assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
    }

    @Test
    fun postGrantCrashStillUploadsAndPreGrantTwinExpires() = runBlocking {
        settings.clearAnalyticsConsent()
        val grantMs = System.currentTimeMillis()
        settings.saveAnalyticsConsent(true, nowMs = grantMs)
        Telemetry.refresh(settings)
        writeCrashFile(
            "crash-20261231-154501-000.txt", grantMs - 1_000L, "old boom",
        )
        CrashRecorder.writeCrashReport(
            context, Thread("main"), IllegalStateException("post-grant boom"),
        )
        val sent = mutableListOf<Long>()
        CrashReportUploader.flushWith(context) { wire ->
            sent += wire.crashTimeMs
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertEquals(1, sent.size)
        assertTrue(sent.single() >= grantMs)
        assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
    }

    @Test
    fun regrantAfterDeclineDoesNotResurrectQueuedCrash() = runBlocking {
        settings.clearAnalyticsConsent()
        settings.saveAnalyticsConsent(
            true, nowMs = System.currentTimeMillis() - 60_000L,
        )
        Telemetry.refresh(settings)
        CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("consented boom"),
        )
        // Decline purges (already device-proven); re-grant sends none.
        settings.saveAnalyticsConsent(false)
        Telemetry.refresh(settings)
        assertNull(settings.analyticsConsentGrantedAt.first())
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        var calls = 0
        CrashReportUploader.flushWith(context) {
            calls++
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertEquals(0, calls)
    }

    @Test
    fun grantStampMovesOnlyOnTransitionIntoAccepted() = runBlocking {
        settings.clearAnalyticsConsent()
        assertEquals(0L, settings.ensureAnalyticsConsentGrantedAt(nowMs = 500L))
        settings.saveAnalyticsConsent(true, nowMs = 1_000L)
        assertEquals(1_000L, settings.analyticsConsentGrantedAt.first())
        // Re-saving ON keeps the original boundary, so crashes under
        // the existing yes stay eligible.
        settings.saveAnalyticsConsent(true, nowMs = 2_000L)
        assertEquals(1_000L, settings.analyticsConsentGrantedAt.first())
        assertEquals(1_000L, settings.ensureAnalyticsConsentGrantedAt(nowMs = 2_500L))
        settings.saveAnalyticsConsent(false)
        assertNull(settings.analyticsConsentGrantedAt.first())
        settings.saveAnalyticsConsent(true, nowMs = 3_000L)
        assertEquals(3_000L, settings.analyticsConsentGrantedAt.first())
    }
}
