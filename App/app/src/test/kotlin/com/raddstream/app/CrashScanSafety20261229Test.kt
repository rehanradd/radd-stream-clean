package com.raddstream.app

import com.raddstream.app.images.ArtUrlPolicy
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
    fun `corrupt live tv cache with null rows refuses`() {
        assertNull(LiveTvCache.decode("""{"channels":null,"categories":null}"""))
        assertNull(LiveTvCache.decode("""{"channels":[null],"categories":[null]}"""))
    }
}
