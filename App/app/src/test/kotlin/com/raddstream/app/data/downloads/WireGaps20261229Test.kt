package com.raddstream.app.data.downloads

import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.viewmodel.ResumeSeed
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wire gaps: selected tracks, latest-event resume, convert-before-delete. */
class WireGaps20261229Test {

    private fun source(path: String) = File("src/main/kotlin/com/raddstream/app/$path").readText()

    @Test
    fun `selected track languages persist on entity and survive conversion`() {
        val entity = DeviceDownloadEntity(
            id = "row-1", handle = "handle-1", title = "Title",
            selectedAudioLanguage = "hi", selectedSubtitleLanguage = "en",
        )
        val converted = convertedDownloadEntity(
            entity,
            RecipePlan.CrossProtocolFallback(protocol = "hls", sizeBytes = 10L, sizeApprox = false, sizeExact = true),
        )
        assertEquals("hi", converted?.selectedAudioLanguage)
        assertEquals("en", converted?.selectedSubtitleLanguage)
    }

    @Test
    fun `detail entry and service pass selections to hls downloader`() {
        val detail = source("viewmodel/DetailViewModel.kt")
        assertTrue(detail.contains("selectedAudioLanguage = effectiveDetailAudioPick()"))
        assertTrue(detail.contains("selectedSubtitleLanguage = selectedSubtitlePick()"))
        val service = source("data/downloads/DownloadService.kt")
        assertTrue(service.contains("selectedAudioLanguage = entry.selectedAudioLanguage"))
        assertTrue(service.contains("selectedSubtitleLanguage = entry.selectedSubtitleLanguage"))
        val repo = source("data/downloads/DeviceDownloadsRepository.kt")
        assertTrue(repo.contains("selectedAudioLanguage = selectedAudioLanguage?.trim()"))
    }

    @Test
    fun `player resume consumes latest event not max position`() {
        // Later rewind (smaller position, newer write) wins.
        assertEquals(
            120_000L,
            ResumeSeed.latestEventSeed(
                existing = ResumeSeed.ResumeEvent(600_000L, 1_000L),
                synced = ResumeSeed.ResumeEvent(120_000L, 2_000L),
                local = null,
            ),
        )
        val vm = source("viewmodel/PlayerViewModel.kt")
        assertTrue(vm.contains("syncAccountRepository.resumeEvent("))
        assertTrue(vm.contains("ResumeSeed.latestEvent("))
        assertTrue(vm.contains("localResumeRepository.eventFor("))
        val sync = source("sync/SyncAccountRepository.kt")
        assertTrue(sync.contains("clientUpdatedAt * 1000.0"))
    }

    @Test
    fun `hls mint fallback converts before deleting partial`() {
        val service = source("data/downloads/DownloadService.kt")
        // HLS mint-failure site specifically: the first
        // cross-protocol fallback in the file is the
        // progressive site, which deletes nothing.
        val body = service
            .substringAfter("crossProtocolDownloadFallback(\"hls\"")
            .substringBefore("val mintKind")
        val convertAt = body.indexOf("convertProtocolForFallback")
        val deleteAt = body.indexOf("deleteOutput")
        assertTrue(convertAt >= 0 && deleteAt > convertAt)
    }
}
