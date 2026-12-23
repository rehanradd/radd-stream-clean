package com.raddstream.app.data.downloads

import com.raddstream.app.network.models.Post
import com.raddstream.app.viewmodel.ResumeTile
import com.raddstream.app.viewmodel.continueWatchingOfflineFirst
import com.raddstream.app.viewmodel.isResumableTile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane C (24 Dec 2026): schedule window, storage guard, Wi-Fi gate,
 * resume gate, quality memory and offline-first Continue Watching —
 * pinned pure, no repository, network or disk.
 */
class SmartDownloadPolicyTest {

    private val floor = 500_000_000L
    private val plenty = 5_000_000_000L

    // ── Schedule ──────────────────────────────────────────────────────

    @Test
    fun scheduleOffMeansAnyHour() {
        val schedule = DownloadSchedule(enabled = false)
        for (hour in 0..23) assertTrue(schedule.isOpenAt(hour))
    }

    @Test
    fun nightWindowWrapsMidnight() {
        val night = DownloadSchedule(enabled = true, startHour = 23, endHour = 7)
        assertTrue(night.isOpenAt(23))
        assertTrue(night.isOpenAt(0))
        assertTrue(night.isOpenAt(6))
        assertFalse(night.isOpenAt(7))
        assertFalse(night.isOpenAt(12))
        assertFalse(night.isOpenAt(22))
    }

    @Test
    fun dayWindowAndSameHourWindow() {
        val day = DownloadSchedule(enabled = true, startHour = 9, endHour = 17)
        assertTrue(day.isOpenAt(9))
        assertTrue(day.isOpenAt(16))
        assertFalse(day.isOpenAt(17))
        assertFalse(day.isOpenAt(8))
        val allDay = DownloadSchedule(enabled = true, startHour = 5, endHour = 5)
        for (hour in 0..23) assertTrue(allDay.isOpenAt(hour))
    }

    @Test
    fun scheduleHoursAreNormalised() {
        val wrapped = DownloadSchedule(enabled = true, startHour = 25, endHour = 31)
        assertTrue(wrapped.isOpenAt(1))
        assertTrue(wrapped.isOpenAt(6))
        assertFalse(wrapped.isOpenAt(7))
        assertTrue(DownloadSchedule(true, 23, 7).isOpenAt(24))
        assertTrue(DownloadSchedule(true, 23, 7).isOpenAt(-1))
    }

    // ── Storage guard ─────────────────────────────────────────────────

    @Test
    fun storageGuardKeepsFloorAfterCandidateLands() {
        assertTrue(storageGuardAllows(plenty, 1_000_000_000L, floor))
        // Exactly floor left after the file: allowed, the floor is a
        // limit, not a fence with a byte of margin.
        assertTrue(storageGuardAllows(floor + 100L, 100L, floor))
        assertFalse(storageGuardAllows(floor + 99L, 100L, floor))
        assertFalse(storageGuardAllows(floor - 1L, null, floor))
    }

    @Test
    fun storageGuardUnknownSizeAdmittedOnFloorAlone() {
        assertTrue(storageGuardAllows(floor, null, floor))
        assertTrue(storageGuardAllows(floor, 0L, floor))
        assertTrue(storageGuardAllows(floor, -5L, floor))
    }

    @Test
    fun storageGuardHugeSizeNeverWrapsIntoFits() {
        assertFalse(storageGuardAllows(plenty, Long.MAX_VALUE, floor))
    }

    // ── Gate order ────────────────────────────────────────────────────

    private fun decide(
        enabled: Boolean = true,
        hasNetwork: Boolean = true,
        onWifi: Boolean = true,
        schedule: DownloadSchedule = DownloadSchedule(),
        hour: Int = 12,
        freeBytes: Long = plenty,
        candidateSizeBytes: Long? = null,
    ): SmartGate = SmartDownloadPolicy.decide(
        enabled, hasNetwork, onWifi, schedule, hour,
        freeBytes, candidateSizeBytes, floor,
    )

    @Test
    fun gateOrderSwitchNetworkWifiScheduleStorage() {
        assertEquals(SmartGate.OFF, decide(enabled = false))
        assertEquals(SmartGate.WAIT_OFFLINE, decide(hasNetwork = false, onWifi = false))
        assertEquals(SmartGate.WAIT_WIFI, decide(onWifi = false))
        assertEquals(
            SmartGate.WAIT_SCHEDULE,
            decide(schedule = DownloadSchedule(true, 23, 7), hour = 12),
        )
        assertEquals(SmartGate.WAIT_STORAGE, decide(freeBytes = floor - 1))
        assertEquals(SmartGate.ALLOW, decide())
        assertEquals(
            SmartGate.ALLOW,
            decide(schedule = DownloadSchedule(true, 23, 7), hour = 2),
        )
    }

    @Test
    fun resumeGateIgnoresScheduleButHonoursWifiOnlyAndStorage() {
        assertEquals(
            SmartGate.ALLOW,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = true, hasNetwork = true, onWifi = true,
                freeBytes = plenty, remainingBytes = 100L, floorBytes = floor,
            ),
        )
        assertEquals(
            SmartGate.WAIT_WIFI,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = true, hasNetwork = true, onWifi = false,
                freeBytes = plenty, remainingBytes = 100L, floorBytes = floor,
            ),
        )
        // Wi-Fi-only off: mobile data resumes the viewer's own download.
        assertEquals(
            SmartGate.ALLOW,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = false, hasNetwork = true, onWifi = false,
                freeBytes = plenty, remainingBytes = 100L, floorBytes = floor,
            ),
        )
        assertEquals(
            SmartGate.WAIT_OFFLINE,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = false, hasNetwork = false, onWifi = false,
                freeBytes = plenty, remainingBytes = 100L, floorBytes = floor,
            ),
        )
        assertEquals(
            SmartGate.WAIT_STORAGE,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = false, hasNetwork = true, onWifi = true,
                freeBytes = floor + 50L, remainingBytes = 100L, floorBytes = floor,
            ),
        )
        // Bytes already on disk: a resume is never Wi-Fi-deferred,
        // even with Wi-Fi-only on and only mobile data up.
        assertEquals(
            SmartGate.ALLOW,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = true, hasNetwork = true, onWifi = false,
                freeBytes = plenty, remainingBytes = 100L, floorBytes = floor,
                alreadyDownloadedBytes = 1_000L,
            ),
        )
        // Bytes on disk never override offline or the storage floor:
        // only the Wi-Fi wait is waived for a resume.
        assertEquals(
            SmartGate.WAIT_OFFLINE,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = true, hasNetwork = false, onWifi = false,
                freeBytes = plenty, remainingBytes = 100L, floorBytes = floor,
                alreadyDownloadedBytes = 1_000L,
            ),
        )
        assertEquals(
            SmartGate.WAIT_STORAGE,
            SmartDownloadPolicy.resumeGate(
                wifiOnly = true, hasNetwork = true, onWifi = false,
                freeBytes = floor + 50L, remainingBytes = 100L, floorBytes = floor,
                alreadyDownloadedBytes = 1_000L,
            ),
        )
    }

    // ── Quality memory ────────────────────────────────────────────────

    @Test
    fun rememberedQualityBeatsPanelDefault() {
        assertEquals(
            "720p",
            SmartDownloadPolicy.rememberedQualityBand("720p", true, "480p"),
        )
    }

    @Test
    fun autoOrUnsetQualityFallsBackToPanel() {
        assertEquals(
            "480p",
            SmartDownloadPolicy.rememberedQualityBand("auto", true, "480p"),
        )
        assertEquals(
            "480p",
            SmartDownloadPolicy.rememberedQualityBand("720p", false, "480p"),
        )
        assertEquals(
            "480p",
            SmartDownloadPolicy.rememberedQualityBand(null, false, "480p"),
        )
    }

    @Test
    fun blankBandsAreIgnored() {
        assertNull(SmartDownloadPolicy.rememberedQualityBand("auto", true, ""))
        assertNull(SmartDownloadPolicy.rememberedQualityBand(null, false, null))
        assertEquals(
            "1080p",
            SmartDownloadPolicy.rememberedQualityBand(" 1080p ", true, "480p"),
        )
    }

    // ── Continue Watching: resumable + offline first ─────────────────

    private fun tile(postId: Int, season: Int, episode: Int, pos: Long, dur: Long) =
        ResumeTile(
            post = Post(id = postId, title = "Title $postId"),
            season = season,
            episode = episode,
            positionMs = pos,
            durationMs = dur,
            workRef = "work-$postId",
        )

    @Test
    fun resumableTileNeedsRealProgressAndRoomLeft() {
        assertTrue(isResumableTile(tile(1, 0, 0, 60_000L, 3_600_000L)))
        assertFalse(isResumableTile(tile(1, 0, 0, 500L, 3_600_000L)))
        assertFalse(isResumableTile(tile(1, 0, 0, 3_595_000L, 3_600_000L)))
        // Unknown duration: started is enough, nothing is invented.
        assertTrue(isResumableTile(tile(1, 0, 0, 60_000L, 0L)))
    }

    @Test
    fun offlineFirstOnlyWhenOfflineAndStableOtherwise() {
        val a = tile(1, 1, 1, 60_000L, 3_600_000L)
        val b = tile(2, 1, 2, 60_000L, 3_600_000L)
        val c = tile(3, 0, 0, 60_000L, 3_600_000L)
        val offlineKeys = setOf(Triple(2, 1, 2), Triple(3, 0, 0))
        assertEquals(
            listOf(b, c, a),
            continueWatchingOfflineFirst(listOf(a, b, c), offlineKeys, isOffline = true),
        )
        assertEquals(
            listOf(a, b, c),
            continueWatchingOfflineFirst(listOf(a, b, c), offlineKeys, isOffline = false),
        )
        assertEquals(
            listOf(a, b, c),
            continueWatchingOfflineFirst(listOf(a, b, c), emptySet(), isOffline = true),
        )
    }
}
