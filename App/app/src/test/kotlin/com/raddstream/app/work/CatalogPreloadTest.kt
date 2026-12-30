package com.raddstream.app.work

import androidx.work.NetworkType
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.NEW_RELEASES_SECTION_KEY
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Feel-instant S8: the preload contract, pinned without a device — the
 * overnight window is the safety case (a constraint silently dropped is
 * either a warm that burns mobile data or one that never runs), and the
 * rail filter is the scope (a worker must never fetch a rail it cannot
 * serve). Robolectric, not plain JUnit4: WorkManager's
 * Constraints.Builder.build() ANDs requiresDeviceIdle with
 * Build.VERSION.SDK_INT >= 23, and under compileSdk 36 the plain-JUnit
 * android.jar stub reports SDK_INT = 0, so the idle flag is silently
 * dropped and the "warm must wait for idle" assert fails even though the
 * function calls setRequiresDeviceIdle(true). Robolectric provides a real
 * SDK_INT (targetSdk 35), so the flag survives build().
 */
@RunWith(RobolectricTestRunner::class)
class CatalogPreloadTest {

    @Test
    fun `constraints are the overnight window`() {
        val constraints = catalogPreloadConstraints()
        assertEquals(NetworkType.UNMETERED, constraints.requiredNetworkType)
        assertTrue("warm must wait for charging", constraints.requiresCharging())
        assertFalse("warm must not wait for idle", constraints.requiresDeviceIdle())
        assertTrue("warm must wait for battery", constraints.requiresBatteryNotLow())
        assertTrue("warm must wait for storage", constraints.requiresStorageNotLow())
    }

    @Test
    fun `warmable sections are Home's own rails`() {
        val sections = warmableSections()
        assertEquals(9, sections.size) // + Pakistani rail 3834
        assertTrue(sections.all { !it.panelManaged && it.relatedWorkId == null })
        assertTrue(sections.any { it.key == NEW_RELEASES_SECTION_KEY })
    }

    @Test
    fun `panel-managed and related rails never warm`() {
        val sections = warmableSections(
            listOf(
                HomeSection(key = "a", title = "A", type = null),
                HomeSection(key = "p", title = "P", type = null, panelManaged = true),
                HomeSection(key = "r", title = "R", type = null, relatedWorkId = 42),
            ),
        )
        assertEquals(listOf("a"), sections.map { it.key })
    }

    @Test
    fun `warm request is daily in the overnight window`() {
        val request = CatalogWarmWorker.request()
        // WorkSpec.intervalDuration is a long in milliseconds, not a
        // Duration — comparing a Duration to it compiles (Object overload)
        // and fails at runtime.
        assertEquals(TimeUnit.DAYS.toMillis(1), request.workSpec.intervalDuration)
        assertEquals(NetworkType.UNMETERED, request.workSpec.constraints.requiredNetworkType)
    }

    @Test
    fun `legacy paging is skipped when the verified door served`() {
        // Swapped/NoOp: FTS already holds the full verified catalog, so
        // the 250-page legacy walk buys nothing — on any network.
        for (metered in listOf(false, true)) {
            assertEquals(
                LegacySyncBudget(0, 0),
                legacySyncBudget(CatalogIndexSyncOutcome.NoOp, metered),
            )
            assertEquals(
                LegacySyncBudget(0, 0),
                legacySyncBudget(
                    CatalogIndexSyncOutcome.Swapped("gen", 5_000),
                    metered,
                ),
            )
        }
    }

    @Test
    fun `legacy paging fallback is capped on metered data`() {
        val keptOld = CatalogIndexSyncOutcome.KeptOld("manifest")
        // Metered: 25 pages seed instant search, no poster warming;
        // the overnight unmetered run banks the full 5,000 + posters.
        assertEquals(
            LegacySyncBudget(SYNC_MAX_TITLES_METERED, 0),
            legacySyncBudget(keptOld, metered = true),
        )
        assertEquals(25, SYNC_MAX_TITLES_METERED / SYNC_PAGE_LIMIT)
        assertEquals(
            LegacySyncBudget(SYNC_MAX_TITLES_PER_RUN, SYNC_POSTER_WARM_MAX),
            legacySyncBudget(keptOld, metered = false),
        )
    }

    @Test
    fun `sync request is daily in the overnight window`() {
        val request = CatalogIndexSyncWorker.request()
        assertEquals(TimeUnit.DAYS.toMillis(1), request.workSpec.intervalDuration)
        assertEquals(NetworkType.UNMETERED, request.workSpec.constraints.requiredNetworkType)
    }
}
