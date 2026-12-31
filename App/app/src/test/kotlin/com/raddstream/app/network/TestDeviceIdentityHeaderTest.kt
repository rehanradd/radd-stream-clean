package com.raddstream.app.network

import com.raddstream.app.data.ConfigSafety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Host-isolation test-device identity (1 Jan 2027): only a
 * phone whose install key the operator registered in panel
 * cfg_test_device_ids sends X-Device-Id. Real users send
 * nothing and panel isolation can never reach them.
 */
class TestDeviceIdentityHeaderTest {
    private val installKey = "11111111-2222-3333-4444-555555555555"

    @Test
    fun `registered test phone sends id on catalog play and download paths`() {
        for (path in listOf(
            "/api/v1/posts", "/api/v2/browse", "/api/v2/search",
            "/api/v1/stream", "/api/v2/download/prepare",
        )) {
            assertEquals(installKey, testDeviceHeaderValue(installKey, path))
        }
    }

    @Test
    fun `real user sends no test device header`() {
        assertNull(testDeviceHeaderValue(null, "/api/v1/posts"))
        assertNull(testDeviceHeaderValue("", "/api/v1/posts"))
        assertNull(testDeviceHeaderValue("   ", "/api/v2/download/prepare"))
    }

    @Test
    fun `crash report stays anonymous even on a test phone`() {
        assertNull(testDeviceHeaderValue(installKey, "/api/v2/crash-report"))
        assertNull(testDeviceHeaderValue(installKey, "/api/v2/crash-report/"))
    }

    @Test
    fun `config safety hash matches backend test device hash`() {
        // sha256("radd-test-device:v1:" + installKey) first 16 hex,
        // the exact form backend sends in test_device_hashes and
        // accepts in cfg_test_device_ids.
        assertEquals("c1f5f7a2256ad766", ConfigSafety.testDeviceHash(installKey))
        assertTrue(
            ConfigSafety.isTestDevice(
                installKey, listOf("c1f5f7a2256ad766"),
            ),
        )
        assertFalse(
            ConfigSafety.isTestDevice(installKey, listOf("0000000000000000")),
        )
        assertFalse(ConfigSafety.isTestDevice("", listOf("c1f5f7a2256ad766")))
        assertFalse(ConfigSafety.isTestDevice(installKey, emptyList()))
    }
}
