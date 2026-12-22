package com.raddstream.app.player

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Offline playback: a downloaded separate-audio copy is a local URI,
 * so it is built by the local factory — and its audio sidecar must
 * still merge. The local factory used to return early, before the
 * sidecar lookup, so the downloaded video played silent offline even
 * though the Hindi audio file was on the device.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineSidecarLocalFactoryTest {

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

    private val audioSidecar = OfflineSidecar(
        uri = "file:///data/Movie.audio.hi.m4a",
        fileName = "Movie.audio.hi.m4a",
        kind = OfflineSidecarKind.AUDIO,
        language = "hin",
        format = "m4a",
    )

    @Test
    fun `local download merges audio sidecar through local factory`() {
        val network = RecordingFactory()
        val local = RecordingFactory()
        val factory = OfflineSidecarMediaSourceFactory(
            delegate = network,
            sidecarsForUri = { listOf(audioSidecar) },
            localDelegate = local,
        )

        val source = factory.createMediaSource(
            MediaItem.Builder().setUri("file:///data/Movie.mp4").build(),
        )

        assertTrue(source is MergingMediaSource)
        assertEquals(
            listOf("file:///data/Movie.mp4", "file:///data/Movie.audio.hi.m4a"),
            local.requestedUris,
        )
        assertTrue(network.requestedUris.isEmpty())
    }

    @Test
    fun `local file without sidecars passes through local factory only`() {
        val network = RecordingFactory()
        val local = RecordingFactory()
        val factory = OfflineSidecarMediaSourceFactory(
            delegate = network,
            sidecarsForUri = { emptyList() },
            localDelegate = local,
        )

        factory.createMediaSource(
            MediaItem.Builder().setUri("content://media/external/video/media/42").build(),
        )

        assertEquals(listOf("content://media/external/video/media/42"), local.requestedUris)
        assertTrue(network.requestedUris.isEmpty())
    }
}
