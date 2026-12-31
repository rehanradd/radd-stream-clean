package com.raddstream.app.data.downloads

import com.raddstream.app.viewmodel.DetailDownloadProgress
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.activeDownloadForTitle
import com.raddstream.app.viewmodel.downloadMorphDescriptionFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Team5 lane12 Detail/downloads polish (31 Dec 2026): exact-target
 * premium play/download gate, quality-sheet target, Downloaded /
 * active-pill episode truth, cancel-notification plan, honest ETA,
 * minimal-pill spoken state. No redesign — existing pill/sheet.
 */
class Team5DetailPolish20261231Test {

    // --- Play gate / quality sheet: exact target -------------------

    private fun target(
        rules: PremiumLockPolicy.Rules,
        season: Int?,
        episode: Int?,
    ) = PremiumLockPolicy.targetLocked(
        masterEnabled = true, isVip = false, premiumForAll = false,
        rules = rules, titleId = 42, season = season, episode = episode,
    )

    @Test
    fun freeEpisodeElsewhereNeverUnlocksLockedNextEpisode() {
        val rules = PremiumLockPolicy.Rules(
            lockedTitleIds = setOf(42),
            freeEpisodes = setOf("42:1:1"),
            freeSeasons = setOf("42:2"),
        )
        // Next episode S1E3 is locked even though S1E1 / S2 are free.
        assertTrue(target(rules, 1, 3))
        // The free targets themselves play/download.
        assertFalse(target(rules, 1, 1))
        assertFalse(target(rules, 2, 5))
        // Movie / whole-work tap keeps the title rule.
        assertTrue(target(rules, null, null))
    }

    @Test
    fun lockedSeasonOrEpisodeOfFreeTitleStillGates() {
        val rules = PremiumLockPolicy.Rules(
            lockedSeasons = setOf("42:1"),
            lockedEpisodes = setOf("42:2:3"),
            freeEpisodes = setOf("42:1:2"),
        )
        assertTrue(target(rules, 1, 1))
        assertFalse(target(rules, 1, 2))
        assertTrue(target(rules, 2, 3))
        assertFalse(target(rules, 2, 4))
        assertFalse(target(rules, null, null))
        // Batch: any locked episode locks the batch; all-free passes.
        assertTrue(
            PremiumLockPolicy.batchLocked(
                true, false, false, rules, 42, listOf(2 to 4, 2 to 3),
            ),
        )
        assertFalse(
            PremiumLockPolicy.batchLocked(
                true, false, false, rules, 42, listOf(2 to 4, 2 to 5),
            ),
        )
    }

    // --- Downloaded / active pill episode truth --------------------

    private fun row(
        id: String,
        state: DeviceDownloadState,
        scope: DownloadScope,
        title: String = "Show",
        uri: String? = null,
        coverageJson: String? = null,
    ) = DeviceDownload(
        id = id, title = title, printLabel = "720p", state = state,
        bytesDownloaded = 10L, bytesTotal = 100L, localUri = uri,
        handle = "tok-$id", mimeType = "video/mp4", fileName = "$id.mp4",
        scope = scope, coverageJson = coverageJson,
    )

    @Test
    fun otherEpisodeRowNeverOwnsThePillInAnyState() {
        val nextScope = DownloadScope(season = 1, episode = 2, postId = 42)
        for (state in listOf(
            DeviceDownloadState.DOWNLOADING, DeviceDownloadState.QUEUED,
            DeviceDownloadState.PAUSED, DeviceDownloadState.FAILED,
            DeviceDownloadState.PARTIAL,
        )) {
            val other = row("e5", state, DownloadScope(season = 1, episode = 5, postId = 42))
            assertNull(
                "$state E5 must not own the E2 pill",
                activeDownloadForTitle(
                    listOf(other), handles = setOf("tok-e5"),
                    scope = nextScope, title = "Show",
                ),
            )
        }
        // The next episode's own row still answers.
        val own = row(
            "e2", DeviceDownloadState.DOWNLOADING,
            DownloadScope(season = 1, episode = 2, postId = 42),
        )
        assertEquals(
            "e2",
            activeDownloadForTitle(
                listOf(own), handles = setOf("tok-e2"),
                scope = nextScope, title = "Show",
            )?.id,
        )
    }

    @Test
    fun sameTitleDifferentWorkNeverAnswersByTitleAlone() {
        val twin = row(
            "twin", DeviceDownloadState.READY,
            DownloadScope(postId = 99), title = "Movie",
            uri = "content://downloads/twin",
        )
        assertNull(
            activeDownloadForTitle(
                listOf(twin), handles = emptySet(),
                scope = DownloadScope(postId = 42), title = "Movie",
            ),
        )
        // A packed episode file never answers a movie scope.
        val pack = row(
            "pack", DeviceDownloadState.READY,
            DownloadScope(postId = 42), title = "Movie",
            uri = "content://downloads/pack",
            // Real pack stamp (was "{}" shorthand): a whole_work
            // movie stamp must answer, a season pack must not.
            coverageJson = "{\"type\":\"season_pack\",\"season\":1," +
                "\"first_episode\":1,\"last_episode\":8,\"episodes\":[]}",
        )
        assertNull(
            activeDownloadForTitle(
                listOf(pack), handles = setOf("tok-pack"),
                scope = DownloadScope(postId = 42), title = "Movie",
            ),
        )
    }

    // --- Cancel notification ---------------------------------------

    @Test
    fun removingLastReadyRowClearsCompleteNotice() {
        val plan = DownloadService.removedDownloadNotificationPlan(emptyList())
        assertTrue(plan.cancelComplete)
        val ready = row(
            "r", DeviceDownloadState.READY, DownloadScope(postId = 42),
            uri = "content://downloads/r",
        )
        assertFalse(
            DownloadService.removedDownloadNotificationPlan(listOf(ready))
                .cancelComplete,
        )
    }

    @Test
    fun queuedSurvivorDoesNotKeepRemovedTitlesForegroundNotice() {
        val queued = row("q", DeviceDownloadState.QUEUED, DownloadScope(postId = 42))
        val plan = DownloadService.removedDownloadNotificationPlan(listOf(queued))
        assertTrue(plan.cancelForeground)
        // The queued truth survives on the tap-to-resume notice.
        assertFalse(plan.cancelResumeWaiting)
        val moving = row(
            "m", DeviceDownloadState.DOWNLOADING, DownloadScope(postId = 42),
        )
        assertFalse(
            DownloadService.removedDownloadNotificationPlan(listOf(moving))
                .cancelForeground,
        )
    }

    // --- ETA --------------------------------------------------------

    @Test
    fun etaCeilsAndNeverReadsAlmostDoneWhileBytesRemain() {
        assertEquals(1L, DownloadSpeed.etaSeconds(1L, 1_000_000L))
        assertEquals(61L, DownloadSpeed.etaSeconds(6_050_000L, 100_000L))
        assertEquals(0L, DownloadSpeed.etaSeconds(0L, 100_000L))
    }

    @Test
    fun aggregateEtaHidesWhenEstimateExhaustedOrPlaylistSized() {
        // Downloaded already past the estimate, pre-READY: not
        // "almost done" for the shared notification.
        assertEquals(
            10_000_000L to null,
            DownloadConcurrency.aggregateSpeedEta(
                listOf(1_000_000_000L to 1_000_000_000L, 0L to 500_000_000L),
                listOf(6_000_000L, 4_000_000L),
            ),
        )
        assertEquals(
            5_000_000L to null,
            DownloadConcurrency.aggregateSpeedEta(
                listOf(500L to 1_157L), listOf(5_000_000L),
            ),
        )
        // Honest aggregate still computes.
        assertEquals(
            10_000_000L to 100L,
            DownloadConcurrency.aggregateSpeedEta(
                listOf(500_000_000L to 1_000_000_000L, 0L to 500_000_000L),
                listOf(6_000_000L, 4_000_000L),
            ),
        )
    }

    // --- Minimal pill spoken state ---------------------------------

    @Test
    fun queuedPillSpeaksPreparingLikeItPaints() {
        val queued = DetailDownloadProgress(
            id = "d1", handle = "tok", label = "720p",
            state = DeviceDownloadState.QUEUED,
            progress = null, percent = null,
            bytesDownloaded = 0L, bytesTotal = 0L,
            failureReason = null, stalled = false,
        )
        val spoken = downloadMorphDescriptionFor(queued)
        assertTrue(spoken.startsWith("Preparing download"))
        assertTrue(spoken.contains("Tap to pause"))
    }
}
