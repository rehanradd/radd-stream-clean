package com.raddstream.app.player

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Offline downloaded play stuck Loading 0:00 --:-- (Revyl,
 * build d6d3a339): the merged HLS file must parse with the same
 * extractor flags the HLS reader used online, its proven
 * container MIME must reach Media3, merged sidecar legs must be
 * droppable, and start recovery must be bounded two stages.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineLocalPlay20261229Test {

    @Test
    fun `progressive ts and fmp4 use hls segment extractor flags`() {
        assertEquals(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
            playerTsExtractorFlags,
        )
        assertEquals(
            FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS,
            playerFragmentedMp4ExtractorFlags,
        )
        assertEquals(
            Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS,
            playerMp4ExtractorFlags,
        )
        // Both doors build extractors: network factory and the
        // scheme-aware local factory answer a TS file address.
        assertTrue(buildPlayerExtractorsFactory().createExtractors().isNotEmpty())
        assertTrue(
            buildSchemeAwarePlayerExtractorsFactory().createExtractors(
                android.net.Uri.parse("file:///data/Title.ts"),
                emptyMap(),
            ).isNotEmpty(),
        )
    }

    @Test
    fun `local proven container mime reaches media item network stays undeclared`() {
        val local = PlaybackRendition(
            playback = PlaybackInfo(
                playUrl = "content://media/external/video/media/42",
                streamId = "local",
                protocol = "progressive",
                mimeType = "video/mp2t",
            ),
        )
        val item = PlaybackMediaItemFactory.build(local, PlayTarget(kind = "local"), "Title")
        assertEquals("video/mp2t", item.localConfiguration?.mimeType)

        // Manifest residue on a local file never declares.
        assertNull(
            PlaybackMediaItemFactory.localMimeType(
                PlaybackInfo(
                    playUrl = "file:///data/Title.ts",
                    mimeType = "application/x-mpegURL",
                ),
            ),
        )
        // Network progressive: sniff order unchanged, no declaration.
        assertNull(
            PlaybackMediaItemFactory.localMimeType(
                PlaybackInfo(
                    playUrl = "https://example.invalid/api/v1/stream?id=h1",
                    mimeType = "video/mp4",
                ),
            ),
        )
    }

    @Test
    fun `audio sidecar item declares proven mime`() {
        val sidecar = OfflineSidecar(
            uri = "content://media/external/audio/media/7",
            fileName = "Title.audio.hi.m4a",
            kind = OfflineSidecarKind.AUDIO,
            language = "hin",
            format = "m4a",
        )
        assertEquals(
            "audio/mp4",
            PlaybackMediaItemFactory.sidecarAudioItem(sidecar)
                .localConfiguration?.mimeType,
        )
        assertEquals("video/mp2t", PlaybackMediaItemFactory.sidecarAudioMimeType("ts"))
        assertNull(PlaybackMediaItemFactory.sidecarAudioMimeType("bin"))
    }

    @Test
    fun `local byte flow never extends start while recovery remains`() {
        // Extractor scanning a merged file transfers plenty of
        // local bytes with nothing buffered and no frame: the
        // old progressing extension delayed each recovery
        // stage by ~60 s. Stage 0/1 local: no extension.
        for (stage in listOf(0, 1)) {
            assertEquals(
                0L,
                StartDeadline.localWatchdogExtensionMs(
                    isLocal = true, recoveryStage = stage,
                    bufferedMs = 0L, extensionsUsed = 0,
                    bytesTransferredInWindow = 8_000_000L,
                ),
            )
            assertEquals(
                0L,
                StartDeadline.localRungExtensionMs(
                    isLocal = true, recoveryStage = stage,
                    bufferedMs = 0L,
                    bytesTransferredInWindow = 8_000_000L,
                    extensionsUsed = 0,
                ),
            )
            // Buffered media alone also never extends a local
            // start that still has a recovery stage to try.
            assertEquals(
                0L,
                StartDeadline.localWatchdogExtensionMs(
                    isLocal = true, recoveryStage = stage,
                    bufferedMs = 30_000L, extensionsUsed = 0,
                ),
            )
        }
        // Stages spent: a genuinely slow local prepare keeps
        // the ordinary bounded progressing extension.
        assertEquals(
            StartDeadline.START_WATCHDOG_MS,
            StartDeadline.localWatchdogExtensionMs(
                isLocal = true, recoveryStage = 2,
                bufferedMs = 0L, extensionsUsed = 0,
                bytesTransferredInWindow = 8_000_000L,
            ),
        )
        assertEquals(
            StartDeadline.PER_RUNG_STALL_MS,
            StartDeadline.localRungExtensionMs(
                isLocal = true, recoveryStage = 2,
                bufferedMs = 0L,
                bytesTransferredInWindow = 8_000_000L,
                extensionsUsed = 0,
            ),
        )
        // Silent local after stages spent: no extension.
        assertEquals(
            0L,
            StartDeadline.localWatchdogExtensionMs(
                isLocal = true, recoveryStage = 2,
                bufferedMs = 0L, extensionsUsed = 0,
                bytesTransferredInWindow = 0L,
            ),
        )
        // Network arrival keeps its extension at any stage.
        assertEquals(
            StartDeadline.START_WATCHDOG_MS,
            StartDeadline.localWatchdogExtensionMs(
                isLocal = false, recoveryStage = 0,
                bufferedMs = 0L, extensionsUsed = 0,
                bytesTransferredInWindow = 8_000_000L,
            ),
        )
    }

    @Test
    fun `local start recovery is bounded two stages`() {
        assertEquals(1, localStartRecoveryNextStage(0))
        assertEquals(2, localStartRecoveryNextStage(1))
        assertNull(localStartRecoveryNextStage(2))
        assertNull(localStartRecoveryNextStage(3))
    }

    private class RecordingFactory : MediaSourceFactory {
        val requestedUris = mutableListOf<String>()

        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            requestedUris += mediaItem.localConfiguration?.uri?.toString().orEmpty()
            return Proxy.newProxyInstance(
                javaClass.classLoader,
                arrayOf(MediaSource::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "hashCode" -> System.identityHashCode(this)
                    "equals" -> false
                    "toString" -> "fake-media-source"
                    else -> null
                }
            } as MediaSource
        }

        override fun getSupportedTypes(): IntArray = intArrayOf()

        override fun setDrmSessionManagerProvider(
            provider: DrmSessionManagerProvider,
        ): MediaSource.Factory = this

        override fun setLoadErrorHandlingPolicy(
            policy: LoadErrorHandlingPolicy,
        ): MediaSource.Factory = this
    }

    @Test
    fun `dropped sidecars leave video file alone`() {
        val local = RecordingFactory()
        val sidecar = OfflineSidecar(
            uri = "file:///data/Title.audio.hi.m4a",
            fileName = "Title.audio.hi.m4a",
            kind = OfflineSidecarKind.AUDIO,
            language = "hin",
            format = "m4a",
        )
        val factory = OfflineSidecarMediaSourceFactory(
            delegate = RecordingFactory(),
            sidecarsForUri = { listOf(sidecar) },
            localDelegate = local,
        )
        val item = MediaItem.Builder().setUri("file:///data/Title.ts").build()
        assertTrue(factory.createMediaSource(item) is MergingMediaSource)

        factory.dropSidecarsFor("file:///data/Title.ts")
        local.requestedUris.clear()
        val alone = factory.createMediaSource(item)
        assertTrue(alone !is MergingMediaSource)
        assertEquals(listOf("file:///data/Title.ts"), local.requestedUris)

        // A rendered frame spends the drop: the next fresh
        // play merges the sidecar again instead of staying
        // silent for the player build's whole life.
        factory.restoreSidecarsFor("file:///data/Title.ts")
        assertTrue(factory.createMediaSource(item) is MergingMediaSource)
    }
}
