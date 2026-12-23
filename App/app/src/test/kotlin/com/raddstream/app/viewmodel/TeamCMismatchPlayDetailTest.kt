package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.PlayerAuditPolicy
import com.raddstream.app.ui.components.castPhotoUrl
import com.raddstream.app.ui.components.mergeCastPhotos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Team C (24 Dec 2026, APK4480): Naruto detail played Shippuden S1E1,
 * Animal showed a western frame at -54:49 remaining, Wednesday signage
 * doubted, first Play tap sometimes needed a second tap +10s, Detail
 * title/Play missing ~6s with skeleton blank + cast initials.
 * Source truth pinned here: copy duration vs expected runtime decides
 * the race tier even when the server verdict label is absent/wrong,
 * a Play tap queues once until resume+layout answer, remaining never
 * goes negative, and a credited cast photo is never lost to a
 * case-mismatched resolved map (initials only when truly missing).
 */
class TeamCMismatchPlayDetailTest {

    private fun recipe(durationS: Long?, expectedS: Long?, verdict: String?) = WireRecipe(
        durationS = durationS,
        expectedRuntimeS = expectedS,
        durationVerdict = verdict,
    )

    @Test
    fun `Animal earnvids 3298s vs expected 12060s is wrong tier even with no verdict`() {
        assertEquals(2, recipe(3298, 12060, null).durationTier())
        assertEquals(2, recipe(3298, 12060, "unknown").durationTier())
        // A wrong server label never promotes a grossly wrong copy.
        assertEquals(2, recipe(3298, 12060, "correct").durationTier())
    }

    @Test
    fun `Naruto 1417s and Wednesday 3574s match expected and stay correct tier`() {
        assertEquals(0, recipe(1417, 1440, "correct").durationTier())
        assertEquals(0, recipe(3574, 3600, "correct").durationTier())
        assertEquals(0, recipe(12060, 12060, "correct").durationTier())
    }

    @Test
    fun `unknown duration stays unknown tier, never punished as wrong`() {
        assertEquals(1, recipe(null, 12060, null).durationTier())
        assertEquals(1, recipe(3298, null, null).durationTier())
        assertEquals(1, recipe(0, 12060, null).durationTier())
    }

    @Test
    fun `play tap with layout but resume unanswered queues, never fires S1E1 over resume`() {
        assertEquals(
            DetailPlayIntent.QUEUE_UNTIL_READY,
            detailPlayIntent(
                isLoading = false, hasLayout = true, playEnabled = true,
                kidsBlocked = false, hasError = false, resumeLoaded = false,
            ),
        )
        assertEquals(
            DetailPlayIntent.FIRE_NOW,
            detailPlayIntent(
                isLoading = false, hasLayout = true, playEnabled = true,
                kidsBlocked = false, hasError = false, resumeLoaded = true,
            ),
        )
    }

    @Test
    fun `play tap while still loading queues even if a stale layout exists`() {
        assertEquals(
            DetailPlayIntent.QUEUE_UNTIL_READY,
            detailPlayIntent(
                isLoading = true, hasLayout = true, playEnabled = false,
                kidsBlocked = false, hasError = false, resumeLoaded = false,
            ),
        )
    }

    @Test
    fun `remaining never negative and Animal remaining math is honest`() {
        // -54:49 on screen is 54:49 left; position past duration clamps to 0.
        assertEquals(54 * 60_000L + 49_000L, PlayerAuditPolicy.remainingMs(12060_000L, 12060_000L - (54 * 60_000L + 49_000L)))
        assertEquals(0L, PlayerAuditPolicy.remainingMs(3298_000L, 12060_000L))
        assertEquals(0L, PlayerAuditPolicy.remainingMs(0L, 5_000L))
        assertEquals(0L, PlayerAuditPolicy.remainingMs(-1L, -1L))
    }

    @Test
    fun `credited cast photo survives case-mismatched resolved map`() {
        val merged = mergeCastPhotos(
            resolved = mapOf("ranbir kapoor" to null),
            credited = mapOf("Ranbir Kapoor" to "https://upload.wikimedia.org/x/330px-Ranbir.jpg"),
        )
        assertEquals(
            "https://upload.wikimedia.org/x/330px-Ranbir.jpg",
            merged["Ranbir Kapoor"] ?: merged["ranbir kapoor"],
        )
        // Truly missing photo stays initials (null), never a guessed face.
        assertNull(castPhotoUrl(null))
        assertNull(castPhotoUrl("  "))
        assertEquals(
            "https://upload.wikimedia.org/x/330px-Ranbir.jpg",
            castPhotoUrl("https://upload.wikimedia.org/x/330px-Ranbir.jpg"),
        )
    }
}
