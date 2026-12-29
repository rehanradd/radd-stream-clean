package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.LiveTvChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** App-design audit (2026-11-12, issue #13): the last good list survives a down server. */
class LiveTvCacheTest {

    private fun channel(id: Int, name: String) = LiveTvChannel(
        id = id,
        name = name,
        category = "news",
        country = "PK",
        language = "en",
        logoUrl = "",
        streamId = "stream-$id",
    )

    @Test
    fun roundTripsChannelsAndCategories() {
        val channels = listOf(channel(36, "ABC News"), channel(37, "Bloomberg TV"))
        val json = LiveTvCache.encode(channels, listOf("news"))
        val decoded = LiveTvCache.decode(json)
        assertEquals(channels, decoded?.channels)
        assertEquals(listOf("news"), decoded?.categories)
    }

    @Test
    fun roundTripsTheSavedAtTimestamp() {
        // Live TV review D5: the notice says how old the saved list is,
        // so the timestamp has to survive the round-trip.
        val savedAt = 1_793_000_000_000L
        val json = LiveTvCache.encode(
            listOf(channel(36, "ABC News")),
            listOf("news"),
            savedAtMillis = savedAt,
        )
        assertEquals(savedAt, LiveTvCache.decode(json)?.savedAtMillis)
    }

    @Test
    fun aCacheWrittenBeforeTheTimestampReadsAsUnknownAge() {
        // Old caches carry no saved_at — the notice falls back to the
        // wording it always had, never a guessed date.
        val legacy = """{"channels":[{"id":36,"name":"ABC News","category":"news","country":"PK","language":"en","logo_url":"","stream_id":"stream-36"}],"categories":["news"]}"""
        val decoded = LiveTvCache.decode(legacy)
        assertEquals(1, decoded?.channels?.size)
        assertNull(decoded?.savedAtMillis)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun offMainCodecQueuesGsonOnTheSuppliedDispatcher() = runTest {
        // Scope A: encode/decode must not run on the caller's
        // (Main) thread. An Unconfined caller runs eagerly until
        // the first suspension, so an inline codec would complete
        // at once; the wrappers must queue on the dispatcher.
        val dispatcher = StandardTestDispatcher(testScheduler)
        val channels = listOf(channel(36, "ABC News"))
        val encoded = async(Dispatchers.Unconfined) {
            LiveTvCache.encodeOffMain(channels, listOf("news"), dispatcher = dispatcher)
        }
        assertFalse(encoded.isCompleted)
        advanceUntilIdle()
        val decoded = async(Dispatchers.Unconfined) {
            LiveTvCache.decodeOffMain(encoded.await(), dispatcher)
        }
        assertFalse(decoded.isCompleted)
        advanceUntilIdle()
        assertEquals(channels, decoded.await()?.channels)
    }

    @Test
    fun blankOrBrokenJsonDecodesToNothing() {
        assertNull(LiveTvCache.decode(null))
        assertNull(LiveTvCache.decode(""))
        assertNull(LiveTvCache.decode("not json"))
        assertNull(LiveTvCache.decode(LiveTvCache.encode(emptyList(), emptyList())))
    }
}
