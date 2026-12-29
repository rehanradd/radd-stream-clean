package com.raddstream.app

import com.raddstream.app.images.ArtUrlPolicy
import com.raddstream.app.resolve.MiniJson
import com.raddstream.app.viewmodel.LiveTvCache
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Crash scan 29 Dec 2026: bad server/cache data must refuse, never crash. */
class CrashScanSafety20261229Test {

    @Test
    fun `malformed percent in proxy poster url refuses instead of throwing`() {
        assertFalse(
            ArtUrlPolicy.isAllowed(
                "https://wsrv.nl/?url=%zz%2",
                "raddstream.duckdns.org",
            ),
        )
    }

    @Test
    fun `deeply nested json is bad json not stack overflow`() {
        assertNull(MiniJson.parse("[".repeat(5000)))
        assertNull(MiniJson.parse("{\"a\":".repeat(5000)))
    }

    @Test
    fun `huge json input refuses`() {
        assertNull(MiniJson.parse("[" + "1,".repeat(1_100_000) + "1]"))
    }

    @Test
    fun `corrupt live tv cache with null rows refuses`() {
        assertNull(LiveTvCache.decode("""{"channels":null,"categories":null}"""))
        assertNull(LiveTvCache.decode("""{"channels":[null],"categories":[null]}"""))
    }
}
