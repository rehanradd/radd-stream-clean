package com.raddstream.app.network.models

import com.google.gson.annotations.SerializedName

/**
 * One live TV channel, as `GET /api/v1/live-tv/channels` serves it.
 *
 * The upstream HLS URL never leaves the server: [streamId] is the signed
 * handle the player presses at `/api/v1/stream?id=…`, exactly like a movie
 * handle. No raw URL and no host name is ever shown or stored on the device.
 */
data class LiveTvChannel(
    val id: Int,
    val name: String,
    val category: String,
    val country: String,
    val language: String,
    @SerializedName("logo_url")
    val logoUrl: String,
    @SerializedName("stream_id")
    val streamId: String,
    /**
     * Per-channel request headers (Referer/User-Agent) for a
     * referrer-gated broadcaster (ARY/Geo, 2026-12-16): the server
     * sends `http_headers` only when the channel needs them, and a
     * 302 cannot inject headers itself, so the player must carry
     * them on the follow-up request. Nullable because Gson leaves
     * an absent field null despite the default — old servers and
     * old on-device caches send no key at all.
     */
    @SerializedName("http_headers")
    val httpHeaders: Map<String, String>? = emptyMap(),
)

data class LiveTvChannelsResponse(
    val success: Boolean = true,
    val channels: List<LiveTvChannel> = emptyList(),
    val categories: List<String> = emptyList(),
    /** Paging truth (26 Dec 2026): absent on old servers = one page. */
    val total: Int? = null,
    @SerializedName("has_more")
    val hasMore: Boolean = false,
    @SerializedName("next_offset")
    val nextOffset: Int? = null,
)
