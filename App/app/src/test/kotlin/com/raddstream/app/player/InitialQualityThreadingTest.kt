package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Lane 2: Auto locks once at the resolved start band (480p default).
 * A handle swap onto that rung must replace &quality=, never keep the
 * old rung's band or drop to the server default.
 */
class InitialQualityThreadingTest {

    @Test
    fun `auto start swap replaces stale quality with locked band`() {
        assertEquals(
            "https://our.box/api/v1/stream?id=zz&vip=ABC&quality=480p",
            streamUrlForHandle(
                "https://our.box/api/v1/stream?id=aa&quality=1080p&vip=ABC",
                "zz", qualityBand = "480p", replaceQuality = true,
            ),
        )
    }

    @Test
    fun `swap adds quality when initial url had none`() {
        assertEquals(
            "https://our.box/api/v1/stream?id=zz&quality=480p",
            streamUrlForHandle(
                "https://our.box/api/v1/stream?id=aa",
                "zz", qualityBand = "480p", replaceQuality = true,
            ),
        )
    }

    @Test
    fun `unknown band strips stale quality only`() {
        assertEquals(
            "https://our.box/api/v1/stream?id=zz",
            streamUrlForHandle(
                "https://our.box/api/v1/stream?id=aa&quality=1080p",
                "zz", replaceQuality = true,
            ),
        )
    }

    @Test
    fun `same band failover hop keeps quality untouched`() {
        assertEquals(
            "https://our.box/api/v1/stream?id=zz&quality=480p",
            streamUrlForHandle(
                "https://our.box/api/v1/stream?id=aa&quality=480p", "zz",
            ),
        )
    }
}
