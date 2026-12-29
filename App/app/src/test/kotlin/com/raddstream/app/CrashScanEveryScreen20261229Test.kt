package com.raddstream.app

import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.ui.navigation.Screen
import com.raddstream.app.ui.screens.detailSeasonMetaLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every-screen crash scan 29 Dec 2026: bad server/panel data refuses, never crashes. */
class CrashScanEveryScreen20261229Test {

    @Test
    fun browseRouteEncodesReservedCharacters() {
        assertEquals("browse/all?sort=", Screen.Browse.createRoute(""))
        assertEquals("browse/all?sort=", Screen.Browse.createRoute(null))
        val route = Screen.Browse.createRoute("a/b?c", "x#y")
        assertTrue(route, route.startsWith("browse/a%2Fb%3Fc?sort=x%23y"))
    }

    @Test
    fun headerSanitizeDropsIllegalNamesAndValues() {
        val out = HttpHeaders.sanitize(
            mapOf(
                "Referer" to "https://example.com/",
                "Bad Name" to "x",
                "X-Test" to "a\r\nInjected: 1",
                "X-Ok" to "fine",
            ),
        )
        assertEquals(setOf("Referer", "X-Ok"), out.keys)
    }

    @Test
    fun gsonScalarAdaptersSkipObjectAndArrayShapes() {
        val parsed = buildRaddGson().fromJson(
            """{"year":{"value":2026},"big":[1,2]}""",
            CrashScanHolder::class.java,
        )
        assertEquals(null, parsed.year)
        assertEquals(null, parsed.big)
    }

    @Test
    fun remoteConfigExplicitNullsSanitizeToDefaults() {
        val parsed = buildRaddGson().fromJson(
            """{"currency":null,"sections":null,"broadcasts":[null],
               "hidden_work_ids":null,"feature_flags":null,"items":null}""",
            VipRemoteConfig::class.java,
        ).sanitized()
        assertEquals("PKR", parsed.currency)
        assertTrue(parsed.sections.isEmpty())
        assertTrue(parsed.broadcasts.isEmpty())
        assertTrue(parsed.hiddenWorkIds.isEmpty())
        assertTrue(parsed.items.isEmpty())
    }

    @Test
    fun seasonLabelNeverMaterializesHugeRange() {
        assertEquals("2 seasons here", detailSeasonMetaLabel(listOf(1, 2_000_000_000)))
        assertEquals("3 seasons", detailSeasonMetaLabel(listOf(1, 2, 3)))
    }
}

private data class CrashScanHolder(val year: Int? = null, val big: Long? = null)
