package com.raddstream.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
 * Crash-reporting completeness (30 Dec 2026): fingerprint dedupe so a
 * crash loop is one grouped upload, never spam; crash-time build /
 * device / screen stamps; sanitizer holes (userinfo URLs, scheme-less
 * signed URLs, JSON secrets, JWTs, IPs); consent gate + decline
 * deletes the queue; a permanent-4xx poison report cannot block the
 * queue behind it.
 */
@RunWith(RobolectricTestRunner::class)
class CrashCompleteness20261230Test {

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
    fun sanitizeStripsUserinfoSchemelessJsonJwtAndIp() {
        val clean = CrashRecorder.sanitizeBreadcrumb(
            "play https://user:pass@cdn.example.com:8443/a/b?sig=abc " +
                "mirror cdn2.example.com/x/y?auth=zzz " +
                "{\"token\":\"shortsecret\",\"screen\":\"player\"} " +
                "jwt=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.signaturepart " +
                "lan 192.168.1.20:8080 version_code=3996 screen=player band=1080p",
        )
        assertFalse(clean.contains("user:pass"))
        assertFalse(clean.contains("sig=abc"))
        assertFalse(clean.contains("auth=zzz"))
        assertFalse(clean.contains("shortsecret"))
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(clean.contains("192.168.1.20"))
        assertTrue(clean.contains("cdn.example.com"))
        assertTrue(clean.contains("version_code=3996"))
        assertTrue(clean.contains("screen=player"))
        assertTrue(clean.contains("band=1080p"))
    }

    @Test
    fun fingerprintGroupsSameBugAcrossLineAndMessageDrift() {
        val a = CrashReportUploader.fingerprintFor(
            "jvm",
            "java.lang.IllegalStateException: row 42 missing\n" +
                "\tat com.raddstream.app.Foo.bar(Foo.kt:10)\n" +
                "\tat com.raddstream.app.Main.onCreate(Main.kt:5)",
        )
        val b = CrashReportUploader.fingerprintFor(
            "jvm",
            "java.lang.IllegalStateException: row 99 missing\n" +
                "\tat com.raddstream.app.Foo.bar(Foo.kt:77)\n" +
                "\tat com.raddstream.app.Main.onCreate(Main.kt:5)",
        )
        val other = CrashReportUploader.fingerprintFor(
            "jvm",
            "java.lang.NullPointerException: row 42 missing\n" +
                "\tat com.raddstream.app.Foo.bar(Foo.kt:10)",
        )
        assertEquals(a, b)
        assertFalse(a == other)
        // Native descriptions: addresses/numbers are volatile, signal is not.
        val n1 = CrashReportUploader.fingerprintFor(
            "native", "signal 11 (SIGSEGV) at 0xdeadbeef pid 123",
        )
        val n2 = CrashReportUploader.fingerprintFor(
            "native", "signal 11 (SIGSEGV) at 0x1234abcd pid 987",
        )
        assertEquals(n1, n2)
    }

    @Test
    fun wireKeepsCrashTimeBuildDeviceAndSanitizesThread() {
        val wire = CrashReportUploader.wireFromCrashFile(
            "time=123\nkind=jvm\nthread=main token=supersecret\n" +
                "screen=player/{arg}\nversion_name=9.9\nversion_code=3996\n" +
                "android_sdk=33\ndevice_class=low\nbreadcrumbs:\n" +
                "  10:00:00 screen player/{arg}\n---\n" +
                "java.lang.RuntimeException: boom https://h.example.com/a?sig=x",
        )
        assertEquals(3996, wire.versionCode)
        assertEquals("9.9", wire.appVersion)
        assertEquals(33, wire.androidSdk)
        assertEquals("low", wire.deviceClass)
        assertFalse(wire.thread.contains("supersecret"))
        assertFalse(wire.stack.contains("sig=x"))
    }

    @Test
    fun crashFileStampsKindScreenBuildSdkDevice() {
        CrashRecorder.noteScreen("player/{arg}")
        val file = CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("boom"),
        )!!
        val text = CrashRecorder.readReport(file)!!
        assertTrue(text.contains("kind=jvm"))
        assertTrue(text.contains("screen=player/{arg}"))
        assertTrue(text.contains("version_code="))
        assertTrue(text.contains("android_sdk="))
        assertTrue(text.contains("device_class="))
    }

    @Test
    fun previousProcessTrailCutsAtLaunchMarker() {
        val lines = listOf(
            "10:00:00 launch: process-start build=3996",
            "10:00:01 screen player/{arg}",
            "10:00:02 playback seek",
            "10:05:00 launch: process-start build=3996",
            "10:05:01 screen home",
        )
        assertEquals(lines.subList(0, 3), CrashReportUploader.trimToPreviousProcess(lines))
    }

    @Test
    fun permanentHttpClassification() {
        assertTrue(CrashReportUploader.isPermanentHttp(400))
        assertTrue(CrashReportUploader.isPermanentHttp(413))
        // Route missing/gated = backend flaw, keep queued, never drop.
        assertFalse(CrashReportUploader.isPermanentHttp(401))
        assertFalse(CrashReportUploader.isPermanentHttp(403))
        assertFalse(CrashReportUploader.isPermanentHttp(404))
        assertFalse(CrashReportUploader.isPermanentHttp(405))
        assertFalse(CrashReportUploader.isPermanentHttp(408))
        assertFalse(CrashReportUploader.isPermanentHttp(429))
        assertFalse(CrashReportUploader.isPermanentHttp(500))
        assertFalse(CrashReportUploader.isPermanentHttp(-1))
    }

    @Test
    fun sentFingerprintSuppressesSameVersionButNotNewBuild() {
        // Fixed clock through the existing nowMs seams: the suppress
        // window must not depend on the wall clock (an NTP step
        // backwards between record and pending made the age negative
        // and the suppression silently not apply).
        val sentMs = 1_700_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        CrashRecorder.writeCrashReport(context, Thread("main"), RuntimeException("boom"))
        val pending = CrashReportUploader.pendingReports(context, nowMs = sentMs)
        assertEquals(1, pending.size)
        // Sent under an older build: a new build re-reports (regression check).
        CrashReportUploader.recordFingerprintSent(
            context, pending[0].fingerprint, pending[0].wire.versionCode - 1,
            nowMs = sentMs,
        )
        assertEquals(
            1,
            CrashReportUploader.pendingReports(context, nowMs = sentMs).size,
        )
        // Sent under this build inside the window: suppressed, queue drained.
        CrashReportUploader.recordFingerprintSent(
            context, pending[0].fingerprint, pending[0].wire.versionCode,
            nowMs = sentMs,
        )
        assertTrue(
            CrashReportUploader.pendingReports(context, nowMs = sentMs + 6 * dayMs)
                .isEmpty(),
        )
        assertTrue(
            CrashReportUploader.pendingReports(context, nowMs = sentMs + 6 * dayMs)
                .isEmpty(),
        )
    }

    @Test
    fun sentFingerprintWindowExpiryReReports() {
        val sentMs = 1_700_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        CrashRecorder.writeCrashReport(context, Thread("main"), RuntimeException("boom"))
        val pending = CrashReportUploader.pendingReports(context, nowMs = sentMs)
        assertEquals(1, pending.size)
        CrashReportUploader.recordFingerprintSent(
            context, pending[0].fingerprint, pending[0].wire.versionCode,
            nowMs = sentMs,
        )
        // Past the 7-day suppress window the same build re-reports, so
        // a still-crashing bug resurfaces instead of staying muted.
        assertEquals(
            1,
            CrashReportUploader.pendingReports(context, nowMs = sentMs + 8 * dayMs)
                .size,
        )
    }

    @Test
    fun flushGroupsDuplicatesAndDrainsQueueOn2xx() = runBlocking {
        val settings = ServerSettingsRepository(context)
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        try {
            repeat(2) {
                CrashRecorder.writeCrashReport(
                    context, Thread("main"), RuntimeException("same boom"),
                )
            }
            CrashRecorder.writeCrashReport(
                context, Thread("main"), IllegalStateException("other boom"),
            )
            val sent = mutableListOf<com.raddstream.app.network.models.CrashReportWire>()
            CrashReportUploader.flushWith(context) { wire ->
                sent += wire
                CrashReportUploader.CrashSendResult(200, receiptOk = true)
            }
            assertEquals(2, sent.size)
            assertTrue(
                sent.any {
                    it.breadcrumbs.first().contains("occurrences=2") &&
                        it.breadcrumbs.first().contains("fingerprint=")
                },
            )
            assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
        } finally {
            settings.saveAnalyticsConsent(false)
            Telemetry.refresh(settings)
        }
    }

    @Test
    fun poisonReportDoesNotBlockQueueBehindIt() = runBlocking {
        val settings = ServerSettingsRepository(context)
        settings.saveAnalyticsConsent(true)
        Telemetry.refresh(settings)
        try {
            CrashRecorder.writeCrashReport(
                context, Thread("main"), RuntimeException("poison"),
            )
            CrashRecorder.writeCrashReport(
                context, Thread("main"), IllegalStateException("good"),
            )
            val attempted = mutableListOf<String>()
            CrashReportUploader.flushWith(context) { wire ->
                attempted += wire.stack
                if (wire.stack.contains("poison")) {
                    CrashReportUploader.CrashSendResult(400)
                } else {
                    CrashReportUploader.CrashSendResult(200, receiptOk = true)
                }
            }
            assertEquals(2, attempted.size)
            assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
        } finally {
            settings.saveAnalyticsConsent(false)
            Telemetry.refresh(settings)
        }
    }

    @Test
    fun consentGateBlocksFlushAndDeclineDeletesQueue() = runBlocking {
        val settings = ServerSettingsRepository(context)
        settings.saveAnalyticsConsent(false)
        Telemetry.refresh(settings)
        CrashRecorder.writeCrashReport(context, Thread("main"), RuntimeException("boom"))
        var calls = 0
        CrashReportUploader.flushWith(context) {
            calls++
            CrashReportUploader.CrashSendResult(200, receiptOk = true)
        }
        assertEquals(0, calls)
        // Explicit decline deletes the queue instead of holding it for upload.
        Telemetry.refresh(settings)
        assertTrue(CrashRecorder.listReports(context).isEmpty())
        assertTrue(CrashReportUploader.pendingReports(context).isEmpty())
    }
}
