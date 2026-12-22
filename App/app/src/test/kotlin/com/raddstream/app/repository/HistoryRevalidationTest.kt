package com.raddstream.app.repository

import com.raddstream.app.viewmodel.AdultPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane 8 (23 Dec 2026): history revalidation selection — the proven
 * leak was that only saved rows were ever probed, so a watched title
 * the server stopped serving stayed in History forever. The pass must
 * ask about history ids, bounded, TTL-gated, sentinel-safe.
 */
class HistoryRevalidationTest {

    private val now = 10_000_000_000L

    @Test
    fun neverCheckedHistoryIdsAreDue() {
        assertEquals(
            listOf(3, 1, 2),
            historyIdsDueForRevalidation(listOf(3, 1, 2, 1), checkedAtOf = { null }, nowMs = now),
        )
    }

    @Test
    fun recentlyCheckedIdsAreNotReprobed() {
        val due = historyIdsDueForRevalidation(
            listOf(1, 2),
            checkedAtOf = { id -> if (id == 1) now - 60_000L else now - AdultPolicy.REVALIDATE_AFTER_MS },
            nowMs = now,
        )
        assertEquals(listOf(2), due)
    }

    @Test
    fun workSentinelAndZeroIdsAreNeverProbedAsPostIds() {
        assertEquals(
            listOf(5),
            historyIdsDueForRevalidation(listOf(0, -7, 5), checkedAtOf = { null }, nowMs = now),
        )
    }

    @Test
    fun passIsBounded() {
        val due = historyIdsDueForRevalidation(
            (1..100).toList(),
            checkedAtOf = { null },
            nowMs = now,
        )
        assertEquals(AdultPolicy.MAX_REVALIDATION_CHECKS_PER_PASS, due.size)
        assertTrue(due.all { it > 0 })
    }
}
