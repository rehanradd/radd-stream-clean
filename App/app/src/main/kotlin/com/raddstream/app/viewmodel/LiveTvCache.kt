package com.raddstream.app.viewmodel

import com.google.gson.annotations.SerializedName
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.LiveTvChannel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * App-design audit (2026-11-12, issue #13): the Live TV tab must show
 * something when the server is down — the last good channel list, saved
 * as plain JSON in SharedPreferences. Pure encode/decode, so the cache
 * round-trips in a unit test; the ViewModel only decides when to read it.
 *
 * Live TV review (Nov 2026, D5): the saved list carries its saved-at
 * timestamp, so the cached notice can say how old the list is instead of
 * warning without informing. Caches written before the timestamp existed
 * decode with [DecodedCache.savedAtMillis] null and read as "saved
 * earlier" — never a guessed date.
 */
object LiveTvCache {

    private val gson = buildRaddGson()

    private data class CachedList(
        val channels: List<LiveTvChannel> = emptyList(),
        val categories: List<String> = emptyList(),
        @SerializedName("saved_at")
        val savedAtMillis: Long? = null,
    )

    /**
     * The decoded cache: the channels, the categories, and when the list
     * was saved (epoch millis), or null for a cache written before the
     * timestamp was stored.
     */
    data class DecodedCache(
        val channels: List<LiveTvChannel>,
        val categories: List<String>,
        val savedAtMillis: Long?,
    )

    fun encode(
        channels: List<LiveTvChannel>,
        categories: List<String>,
        savedAtMillis: Long = System.currentTimeMillis(),
    ): String =
        // Snapshot copies: the encode runs off Main while the live
        // state keeps publishing; Gson must never read a list
        // another publish could still be holding.
        gson.toJson(CachedList(channels.toList(), categories.toList(), savedAtMillis))

    fun decode(json: String?): DecodedCache? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val cached = gson.fromJson(json, CachedList::class.java)
                ?: return null
            // Crash scan 29 Dec: Gson writes nulls past Kotlin
            // non-null types — a corrupt cache with null lists or
            // null rows decoded "fine" and NPE'd in the grid.
            val channels = (cached.channels as List<LiveTvChannel?>?)
                ?.filterNotNull().orEmpty()
            val categories = (cached.categories as List<String?>?)
                ?.filterNotNull().orEmpty()
            if (channels.isEmpty()) {
                null
            } else {
                // Copy out of Gson's mutable lists: what the grid
                // publishes is an immutable snapshot.
                DecodedCache(
                    channels.toList(),
                    categories.toList(),
                    cached.savedAtMillis,
                )
            }
        }.getOrNull()
    }

    /**
     * Perf (Scope A): the cached list is ~759 channels — Gson over
     * it used to run synchronously on Main in the ViewModel's init
     * (decode) and on the refresh landing (encode). The pure codec
     * above stays synchronous for tests; production callers go
     * through these wrappers so the work lands on [Dispatchers.IO]
     * (it pairs with the SharedPreferences read/write) and only
     * the finished result crosses back to Main. The dispatcher is
     * a parameter so a test can prove the work is queued there.
     */
    suspend fun encodeOffMain(
        channels: List<LiveTvChannel>,
        categories: List<String>,
        savedAtMillis: Long = System.currentTimeMillis(),
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): String = withContext(dispatcher) { encode(channels, categories, savedAtMillis) }

    suspend fun decodeOffMain(
        json: String?,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): DecodedCache? = withContext(dispatcher) { decode(json) }
}
