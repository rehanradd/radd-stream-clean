package com.raddstream.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Lane B (30 Dec 2026 loop): a crash report is written atomically
 * (pending file + fsync + rename), so a process/power death
 * mid-write can never leave a truncated crash-*.txt that the
 * uploader would send once and mark sent. A leftover pending
 * file is never listed as a report.
 */
@RunWith(RobolectricTestRunner::class)
class CrashAtomicWrite20261230Test {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CrashRecorder.uninstall()
        CrashRecorder.clearReports(context)
    }

    @After
    fun tearDown() {
        CrashRecorder.uninstall()
        CrashRecorder.clearReports(context)
    }

    @Test
    fun crashReportLandsWholeAndLeavesNoPendingFile() {
        val file = CrashRecorder.writeCrashReport(
            context, Thread("main"), IllegalStateException("boom-lane-b"),
        )
        assertTrue(file != null && file.isFile)
        val text = file!!.readText()
        assertTrue(text.contains("kind=jvm"))
        assertTrue(text.contains("---"))
        assertTrue(text.contains("boom-lane-b"))
        val dir = File(context.filesDir, "crashes")
        assertFalse(
            "no pending tmp may survive a completed write",
            dir.listFiles()?.any { it.name.endsWith(".tmp") } == true,
        )
        assertEquals(listOf(file.name), CrashRecorder.listReports(context).map { it.name })
    }

    @Test
    fun leftoverPendingFileIsNeverListedAsReport() {
        val dir = File(context.filesDir, "crashes").apply { mkdirs() }
        // Truncated write from a process that died mid-report.
        File(dir, "pending-crash-20261230-120000-000.txt.tmp")
            .writeText("time=1\nkind=jvm\nthread=main\n")
        File(dir, "crash-20261230-120001-000.txt.tmp")
            .writeText("time=1\n")
        assertTrue(CrashRecorder.listReports(context).isEmpty())
        // The next completed report prunes the stale pending file.
        CrashRecorder.writeCrashReport(
            context, Thread("main"), RuntimeException("after-pending"),
        )
        assertFalse(File(dir, "pending-crash-20261230-120000-000.txt.tmp").exists())
        assertEquals(1, CrashRecorder.listReports(context).size)
    }
}
