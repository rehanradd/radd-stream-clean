package com.raddstream.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.network.isCrashReportPath
import java.io.File
import kotlinx.coroutines.CancellationException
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
 * Crash-capture polish (31 Dec 2026): anonymous wire headers, decline
 * watermark for native exits, previous-process trail cut at a marker
 * in position 0, flush draining past one capped batch, and
 * cancellation never swallowed as a transient send failure.
 */
@RunWith(RobolectricTestRunner::class)
class CrashPolish20261231Test {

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
    fun crashReportPathMatchesOnlyTheAnonymousRoute() {
        assertTrue(isCrashReportPath("/api/v2/crash-report"))
        assertTrue(isCrashReportPath("/prefix/api/v2/crash-report"))
        assertFalse(isCrashReportPath("/api/v2/crash-reports"))
        assertFalse(isCrashReportPath("/api/v2/browse"))
        assertFalse(isCrashReportPath("/api/v2/host-debug/report"))
    }

    @Test
    fun previousProcessTrailEmptyWhenMarkerIsFirstLine() {
        val lines = listOf(
            "10:05:00 launch: process-start build=3996",
            "10:05:01 screen home",
        )
        assertEquals(
            emptyList<String>(),
            CrashReportUploader.trimToPreviousProcess(lines),
        )
    }

    @Test
    fun declineClearQueueLeavesNativeWatermark() {
        val before = System.currentTimeMillis()
        CrashReportUploader.clearQueue(context)
        val watermark = CrashReportUploader.readNativeWatermark(context)
        assertTrue(watermark >= before)
        assertTrue(watermark <= System.currentTimeMillis())
    }

    @Test
    fun flushDrainsPastOneCappedBatch() = runBlocking {
        val settings = ServerSettingsRepository(context)
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        try {
            // 12 distinct fingerprints written directly (the recorder
            // prunes its own files to 10; native exits push the real
            // queue past one 10-group batch the same way).
            val dir = File(context.filesDir, "crashes").apply { mkdirs() }
            repeat(12) { index ->
                File(dir, "crash-20261231-0000%02d-000.txt".format(index))
                    .writeText(
                        // Post-grant crash times: pre-grant reports
                        // expire by design (resurrection fix), so a
                        // 2023 fixture time would never upload.
                        "time=${System.currentTimeMillis() + index}\nkind=jvm\n" +
                            "thread=main\nscreen=home\nbreadcrumbs:\n---\n" +
                            "java.lang.RuntimeException: boom $index\n" +
                            "\tat com.raddstream.app.Foo$index.bar(Foo.kt:1)\n",
                    )
            }
            var sent = 0
            CrashReportUploader.flushWith(context) {
                sent++
                CrashReportUploader.CrashSendResult(200, receiptOk = true)
            }
            assertEquals(12, sent)
            assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
        } finally {
            settings.saveAnalyticsConsent(false)
            Telemetry.refresh(settings)
        }
    }

    @Test
    fun flushRethrowsCancellation() = runBlocking {
        val settings = ServerSettingsRepository(context)
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        try {
            CrashRecorder.writeCrashReport(
                context, Thread("main"), RuntimeException("boom"),
            )
            var cancelled = false
            try {
                CrashReportUploader.flushWith(context) {
                    throw CancellationException("scope gone")
                }
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
            // Nothing was marked sent: the report stays queued.
            assertEquals(1, CrashReportUploader.pendingReports(context).size)
        } finally {
            settings.saveAnalyticsConsent(false)
            Telemetry.refresh(settings)
        }
    }
}
