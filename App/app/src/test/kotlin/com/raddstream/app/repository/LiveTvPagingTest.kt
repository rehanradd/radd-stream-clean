package com.raddstream.app.repository

import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.LiveTvChannelsResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Live paging loop: full list, no silent truncation, no endless loop. */
class LiveTvPagingTest {

    private fun channel(id: Int) = LiveTvChannel(
        id = id, name = "Ch $id", category = "News", country = "PK",
        language = "Urdu", logoUrl = "", streamId = "s$id",
    )

    @Test
    fun `walks every page and dedupes shifted ids`() = runTest {
        val offsets = mutableListOf<Int>()
        val result = fetchAllLiveTvPages { offset ->
            offsets += offset
            when (offset) {
                0 -> LiveTvChannelsResponse(
                    channels = listOf(channel(1), channel(2)),
                    categories = listOf("News"), total = 3,
                    hasMore = true, nextOffset = 2,
                )
                else -> LiveTvChannelsResponse(
                    // id 2 repeats: registry edit shifted the window.
                    channels = listOf(channel(2), channel(3)),
                    categories = listOf("News"), total = 3,
                    hasMore = false, nextOffset = null,
                )
            }
        }
        assertEquals(listOf(0, 2), offsets)
        assertEquals(listOf(1, 2, 3), result.channels.map { it.id })
        assertEquals(3, result.total)
        assertEquals(listOf("News"), result.categories)
    }

    @Test
    fun `old server single page stops at once`() = runTest {
        var calls = 0
        val result = fetchAllLiveTvPages {
            calls++
            LiveTvChannelsResponse(channels = listOf(channel(1)))
        }
        assertEquals(1, calls)
        assertEquals(1, result.channels.size)
    }

    @Test
    fun `lying has_more with stuck offset cannot loop`() = runTest {
        var calls = 0
        val result = fetchAllLiveTvPages {
            calls++
            LiveTvChannelsResponse(
                channels = listOf(channel(1)), hasMore = true, nextOffset = 0,
            )
        }
        assertEquals(1, calls)
        assertEquals(1, result.channels.size)
    }
}
