package com.raddstream.app.viewmodel

import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.LiveTvChannelsResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane 9 (23 Dec 2026): the Live TV wire guard. A 200 answer that says
 * success:false, sends a null channel list, or sends rows none of
 * which can play must never overwrite the last good list; blank/null
 * rows drop, category case agrees between chip and row, and missing
 * wire categories derive from the channels.
 */
class LiveTvWireGuardTest {

    private fun parse(json: String): LiveTvChannelsResponse =
        buildRaddGson().fromJson(json, LiveTvChannelsResponse::class.java)

    @Test
    fun successFalseIsNotUsable() {
        val response = parse(
            """{"success":false,"channels":[],"categories":[]}""",
        )
        assertNull(liveTvUsableResponse(response))
    }

    @Test
    fun nullChannelListIsNotUsable() {
        val response = parse(
            """{"success":true,"channels":null,"categories":[]}""",
        )
        assertNull(liveTvUsableResponse(response))
    }

    @Test
    fun rowsSentButNonePlayableIsNotUsable() {
        val response = parse(
            """{"success":true,"channels":[
              {"id":1,"name":"  ","category":"news","country":"PK",
               "language":"ur","logo_url":"","stream_id":"s1"},
              null,
              {"id":2,"name":"No Handle","category":"news","country":"PK",
               "language":"ur","logo_url":"","stream_id":""}
            ],"categories":["news"]}""",
        )
        assertNull(liveTvUsableResponse(response))
    }

    @Test
    fun genuinelyEmptyRegistryStaysUsable() {
        val usable = liveTvUsableResponse(
            parse("""{"success":true,"channels":[],"categories":[]}"""),
        )
        assertNotNull(usable)
        assertTrue(usable!!.channels.isEmpty())
    }

    @Test
    fun blankRowsDropAndCategoryCaseAgrees() {
        val usable = liveTvUsableResponse(
            parse(
                """{"success":true,"channels":[
                  {"id":1,"name":" Geo News ","category":"News","country":" PK ",
                   "language":" ur ","logo_url":" ","stream_id":" s1 "},
                  {"id":2,"name":"","category":"news","country":"PK",
                   "language":"ur","logo_url":"","stream_id":"s2"}
                ],"categories":["News","news"," "]}""",
            ),
        )
        assertNotNull(usable)
        assertEquals(1, usable!!.channels.size)
        assertEquals("Geo News", usable.channels.first().name)
        assertEquals("s1", usable.channels.first().streamId)
        assertEquals("news", usable.channels.first().category)
        assertEquals(listOf("news"), usable.categories)
        // The chip value now exact-matches the row, so the category
        // filter cannot paint an empty grid for a filed channel.
        val state = LiveTvViewModel.UiState(
            channels = usable.channels,
            categories = usable.categories,
            selectedCategory = usable.categories.first(),
        )
        assertEquals(1, state.visibleChannels.size)
    }

    @Test
    fun missingWireCategoriesDeriveFromChannels() {
        val usable = liveTvUsableResponse(
            parse(
                """{"success":true,"channels":[
                  {"id":1,"name":"A","category":"sports","country":"PK",
                   "language":"ur","logo_url":"","stream_id":"s1"},
                  {"id":2,"name":"B","category":"News","country":"PK",
                   "language":"ur","logo_url":"","stream_id":"s2"}
                ],"categories":[]}""",
            ),
        )
        assertEquals(listOf("sports", "news"), usable!!.categories)
    }
}
