package com.raddstream.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * 3941 flaw 1 (audio half): merge downloaded audio sidecars into the
 * local video's media source.
 *
 * The video file of a separate-audio HLS download carries no audio
 * track at all — the Hindi/English sound is the sidecar file beside
 * it. Wrapping the player's [MediaSourceFactory] means every load
 * path (first play, seek reload, decoder rebuild, retry) merges the
 * sidecar, not only the first setMediaItem call site. Subtitle
 * sidecars ride the MediaItem as SubtitleConfigurations instead
 * (PlaybackService), so the delegate already merges those.
 *
 * Sidecars are looked up by the item's URI: only a staged local
 * download has any, every stream load passes through untouched.
 * The audio source goes FIRST so its track group is the player's
 * first audio choice — it is the rendition the download chose; an
 * embedded track in the video file stays selectable in the sheet.
 */
@OptIn(UnstableApi::class)
class OfflineSidecarMediaSourceFactory(
    private val delegate: MediaSourceFactory,
    private val sidecarsForUri: (String) -> List<OfflineSidecar>,
    private val localDelegate: MediaSourceFactory? = null,
) : MediaSourceFactory {

    /**
     * URIs whose merged legs proved to hold the source unprepared
     * (local stall recovery): the video file alone must still
     * play, silent, rather than Loading forever beside a sidecar
     * the extractor cannot prepare.
     */
    private val droppedSidecarUris = HashSet<String>()

    fun dropSidecarsFor(uri: String?) {
        if (!uri.isNullOrBlank()) droppedSidecarUris += uri
    }

    fun sidecarsDroppedFor(uri: String?): Boolean =
        uri != null && uri in droppedSidecarUris

    /**
     * A rendered frame spends the drop: the next fresh play
     * of this file merges its sidecars again (and re-drops
     * them through bounded recovery if they stall it again),
     * instead of playing silent for the rest of the player
     * build's life because one start stalled.
     */
    fun restoreSidecarsFor(uri: String?) {
        if (!uri.isNullOrBlank()) droppedSidecarUris -= uri
    }

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri?.toString()
        // A downloaded copy is a local URI, so the local factory must
        // build its source — but it must NOT short-circuit the sidecar
        // merge below: the separate-audio download's sound lives only
        // in the sidecar, and returning early played it silent offline.
        val baseFactory =
            if (localDelegate != null && isLocalPlaybackUri(uri)) localDelegate else delegate
        val videoSource = baseFactory.createMediaSource(mediaItem)
        if (uri == null) return videoSource
        val audioSidecars = if (sidecarsDroppedFor(uri)) {
            emptyList()
        } else {
            sidecarsForUri(uri)
                .filter { it.kind == OfflineSidecarKind.AUDIO }
        }
        // Online split A/V: tag = separate audio stream URL minted
        // beside the video. Merge it like an offline sidecar.
        val onlineAudio = (mediaItem.localConfiguration?.tag as? String)
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (audioSidecars.isEmpty() && onlineAudio == null) return videoSource
        if (onlineAudio != null && audioSidecars.isEmpty()) {
            if (sidecarsDroppedFor(uri)) return videoSource
            val audioSource = delegate.createMediaSource(
                MediaItem.Builder().setUri(onlineAudio)
                    .setMediaId("online-separate-audio").build(),
            )
            return MergingMediaSource(true, audioSource, videoSource)
        }
        val audioSources = audioSidecars.map { sidecar ->
            baseFactory.createMediaSource(PlaybackMediaItemFactory.sidecarAudioItem(sidecar))
        }
        // adjustPeriodTimeOffsets=true: sidecar and video start at the
        // same timeline origin (same manifest), so no offset shift.
        return MergingMediaSource(
            true,
            *(audioSources + videoSource).toTypedArray(),
        )
    }

    override fun getSupportedTypes(): IntArray =
        delegate.supportedTypes + C.CONTENT_TYPE_OTHER

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory {
        delegate.setDrmSessionManagerProvider(provider)
        localDelegate?.setDrmSessionManagerProvider(provider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory {
        delegate.setLoadErrorHandlingPolicy(policy)
        localDelegate?.setLoadErrorHandlingPolicy(policy)
        return this
    }
}
