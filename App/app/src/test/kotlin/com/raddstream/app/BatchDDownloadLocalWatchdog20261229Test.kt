package com.raddstream.app

import com.raddstream.app.data.downloads.DeviceDownloadEntity
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadMetadataSnapshot
import com.raddstream.app.data.downloads.DownloadMetadataSnapshotCodec
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.downloadDescriptorProtocol
import com.raddstream.app.data.downloads.downloadProtocolVerdict
import com.raddstream.app.data.downloads.findDuplicateDownload
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.FailoverDecision
import com.raddstream.app.player.FailoverStateMachine
import com.raddstream.app.player.MidPlayStallWatchdog
import com.raddstream.app.player.PlaybackFailurePolicy
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.player.PrintInfo
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.viewmodel.downloadPlanForPlayingCopy
import com.raddstream.app.viewmodel.downloadSnapshotLanguages
import com.raddstream.app.viewmodel.localScopeForDownloadRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Batch D: download duplicate/substitution axes, one DASH/unknown
// preflight, download-current pin + snapshot, local row identity,
// watchdog/failover consumption and seek-chain rules.
class BatchDDownloadLocalWatchdog20261229Test {

    private fun row(
        copyId: Long? = 11L,
        recipeId: String? = "r11",
        audio: String? = "Hindi",
        subtitle: String? = "Urdu",
        hlsFile: Boolean = false,
    ) = DeviceDownloadEntity(
        id = "row1",
        handle = "h1",
        url = "https://example.invalid/file.mp4",
        title = "Show",
        printLabel = "720p",
        mimeType = "video/mp4",
        fileName = "Show 720p.mp4",
        state = DeviceDownloadState.READY,
        band = "720p",
        hlsFile = hlsFile,
        season = 1,
        episode = 2,
        postId = 42,
        copyId = copyId,
        recipeId = recipeId,
        selectedAudioLanguage = audio,
        selectedSubtitleLanguage = subtitle,
        metadataJson = DownloadMetadataSnapshotCodec.encode(
            DownloadMetadataSnapshot(
                audioLanguages = listOf("Hindi"),
                subtitleLanguages = listOf("Urdu"),
                qualityBand = "720p",
            ),
        ),
    )

    private fun duplicate(
        entry: DeviceDownloadEntity = row(),
        copyId: Long? = 11L,
        recipeId: String? = "r11",
        audio: String? = "hi",
        subtitle: String? = "ur",
        protocol: String? = "progressive",
    ) = findDuplicateDownload(
        entries = listOf(entry),
        handle = "h1",
        title = "Show",
        fileName = "Show 720p.mp4",
        backupHandles = emptyList(),
        scope = DownloadScope(season = 1, episode = 2, postId = 42),
        band = "720p",
        copyId = copyId,
        recipeId = recipeId,
        selectedAudioLanguage = audio,
        selectedSubtitleLanguage = subtitle,
        protocol = protocol,
        metadata = DownloadMetadataSnapshot(
            audioLanguages = listOf("Hindi"),
            subtitleLanguages = listOf("Urdu"),
            qualityBand = "720p",
        ),
    )

    @Test
    fun duplicateAxesGateMerge() {
        assertEquals("row1", duplicate()?.id)
        assertNull(duplicate(copyId = 12L, recipeId = "r12"))
        assertNull(duplicate(copyId = null, recipeId = "other"))
        assertNull(duplicate(audio = "English"))
        assertNull(duplicate(subtitle = "English"))
        assertNull(duplicate(protocol = "hls"))
        assertNull(duplicate(entry = row(hlsFile = true)))
        // Unknown axes keep the old proof for old rows.
        assertEquals(
            "row1",
            duplicate(
                entry = row(copyId = null, recipeId = null, audio = null, subtitle = null),
                copyId = null,
                recipeId = null,
                audio = null,
                subtitle = null,
                protocol = null,
            )?.id,
        )
    }

    @Test
    fun oneDashUnknownPreflightVerdict() {
        fun recipe(id: String, protocol: String?) =
            WireRecipe(recipeId = id, protocol = protocol)
        // Unknown label, proven recipes name the saver.
        assertEquals(
            "hls",
            downloadProtocolVerdict(
                null,
                RecipePlan(recipes = listOf(recipe("h", "hls"))),
            ).saverProtocol,
        )
        // Label shape with no eligible recipe of that shape routes
        // to the proven saver; unknown recipes keep the label.
        assertEquals(
            "progressive",
            downloadProtocolVerdict(
                "hls",
                RecipePlan(recipes = listOf(recipe("p", "progressive"))),
            ).saverProtocol,
        )
        assertEquals(
            "hls",
            downloadProtocolVerdict(
                "hls",
                RecipePlan(
                    recipes = listOf(
                        recipe("p", "progressive"),
                        recipe("u", null),
                    ),
                ),
            ).saverProtocol,
        )
        assertTrue(
            downloadProtocolVerdict(
                "dash",
                RecipePlan(recipes = listOf(recipe("u", null))),
            ).refused,
        )
        // Descriptor MIME/kind is the same shape truth.
        assertEquals(
            "dash",
            downloadDescriptorProtocol(
                StreamResponse(
                    success = true,
                    streamHandle = "h",
                    kind = "direct",
                    mimeType = "application/dash+xml",
                ),
            ),
        )
        assertNull(
            downloadDescriptorProtocol(
                StreamResponse(
                    success = true,
                    streamHandle = "h",
                    kind = "direct",
                    mimeType = null,
                ),
            ),
        )
    }

    @Test
    fun downloadCurrentPinAndSnapshotLanguages() {
        val staged = RecipePlan(
            recipes = listOf(WireRecipe(recipeId = "staged")),
            mintedRecipeId = "staged",
        )
        val bundle = RecipePlan(
            recipes = listOf(WireRecipe(recipeId = "bundle")),
            mintedRecipeId = "bundle",
        )
        // Redirector primary/backup: handle copy pins, plan does not.
        assertNull(
            downloadPlanForPlayingCopy(
                "https://example.invalid/api/v1/stream?id=backup",
                staged,
                bundle,
            ),
        )
        // Minted/direct address: staged plan for this handle wins.
        assertSame(
            staged,
            downloadPlanForPlayingCopy(
                "https://cdn.example.invalid/file.mp4",
                staged,
                bundle,
            ),
        )
        assertEquals(
            listOf("Hindi", "English"),
            downloadSnapshotLanguages(
                "Hindi",
                listOf("hi", "English"),
                listOf("en"),
            ),
        )
    }

    @Test
    fun localRowScopeIsFileTruth() {
        val scope = localScopeForDownloadRow(
            DownloadScope(
                season = 2,
                episode = 3,
                postId = 42,
                workType = "series",
            ),
            PlayerSessionStore.SyncScope(
                workRef = "work-ref",
                season = 1,
                episode = 1,
                postId = 7,
            ),
        )
        // Staged target wins season/episode (pack row opens the
        // asked episode); row identity still wins postId.
        assertEquals(1, scope?.season)
        assertEquals(1, scope?.episode)
        assertEquals(42, scope?.postId)
        assertEquals("work-ref", scope?.workRef)
        assertTrue(scope?.localOnly == true)
    }

    private fun rung(
        rank: Int,
        handle: String,
        resolution: String? = "720p",
        backups: List<String> = emptyList(),
    ) = PlaybackRendition(
        rank = rank,
        releaseId = 7,
        print = PrintInfo(label = "Title", resolution = resolution),
        playback = PlaybackInfo(
            playUrl = "https://example.invalid/api/v1/stream?id=$handle",
            streamId = handle,
            kind = "direct",
            playabilityWire = Playability.STREAM.wire,
            backupStreamIds = backups,
        ),
    )

    @Test
    fun backupInvalidAndValidConsumedOnce() {
        val machine = FailoverStateMachine(
            listOf(
                rung(
                    1,
                    "h-a",
                    backups = listOf("", "h-a", "b-1", "b-1", "b-2"),
                ),
                rung(2, "h-b", resolution = "480p"),
            ),
            PlaybackFailurePolicy(retrySame = 0, maxRanks = 3, backoffMs = 1),
        )
        assertEquals(0, machine.selectInitial())
        val first = machine.onFailure("dead", beforeFirstFrame = true)
            as FailoverDecision.AdvanceBackup
        assertEquals("b-1", first.streamId)
        val second = machine.onFailure("dead", beforeFirstFrame = true)
            as FailoverDecision.AdvanceBackup
        assertEquals("b-2", second.streamId)
        val third = machine.onFailure("dead", beforeFirstFrame = true)
        assertTrue(third is FailoverDecision.Advance)
    }

    @Test
    fun advanceNeverClimbsToHigherBand() {
        val machine = FailoverStateMachine(
            listOf(
                rung(1, "h-720", resolution = "720p"),
                rung(2, "h-1080", resolution = "1080p"),
                rung(3, "h-480", resolution = "480p"),
            ),
            PlaybackFailurePolicy(retrySame = 0, maxRanks = 3, backoffMs = 1),
        )
        assertEquals(0, machine.selectInitial())
        val decision = machine.onFailure("dead", beforeFirstFrame = true)
            as FailoverDecision.Advance
        assertEquals(2, decision.index)
    }

    @Test
    fun seekLandingAndRewindDoNotClearStallChain() {
        val watchdog = MidPlayStallWatchdog()
        watchdog.noteProgress(60_000L, 0L)
        assertTrue(watchdog.noteWatchdogFailover())
        assertTrue(watchdog.noteWatchdogFailover())
        // Seek landing restarts the clock, not the chain.
        watchdog.noteSeek(20_000L)
        watchdog.noteProgress(300_000L, 20_500L)
        assertEquals(2, watchdog.consecutiveFailoverCount())
        assertFalse(watchdog.isStalled(32_499L))
        // Forward playback past the landing is recovery.
        watchdog.noteProgress(301_000L, 21_500L)
        assertEquals(0, watchdog.consecutiveFailoverCount())
        // A rewind alone is not recovery either.
        assertTrue(watchdog.noteWatchdogFailover())
        watchdog.noteProgress(10_000L, 30_000L)
        assertEquals(1, watchdog.consecutiveFailoverCount())
    }
}
