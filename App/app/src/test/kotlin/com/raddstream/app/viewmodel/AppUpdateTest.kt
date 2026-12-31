package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.VipRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The dialog's whole decision. A published, http(s) APK link is an update notice;
 * anything else is silence. When the operator published a version code, the
 * notice compares it: a code at or below this build means this build already
 * has it. When the operator set a minimum above this build, the notice is
 * required, not optional.
 */
class AppUpdateTest {

    private val url = "http://92.4.95.252/downloads/app.apk"

    @Test
    fun `a published http link becomes the notice`() {
        val update = AppUpdate.from(
            VipRemoteConfig(apkUpdateUrl = " http://92.4.95.252/downloads/app.apk ", updatedAt = 1729920000L),
        )

        assertEquals("http://92.4.95.252/downloads/app.apk", update?.url)
        assertEquals(1729920000L, update?.publishedAt)
        assertEquals(false, update?.required)
    }

    @Test
    fun `a published size rides the notice to the dialog`() {
        val update = AppUpdate.from(
            VipRemoteConfig(apkUpdateUrl = url, apkUpdateSizeBytes = 24228798L),
        )

        assertEquals(24228798L, update?.sizeBytes)
    }

    @Test
    fun `a published code newer than this build becomes the notice`() {
        val update = AppUpdate.from(
            VipRemoteConfig(apkUpdateUrl = url, apkUpdateVersionCode = 214),
            currentVersionCode = 213,
        )

        assertEquals(url, update?.url)
        assertEquals(false, update?.required)
    }

    @Test
    fun `a published code at or below this build means silence`() {
        assertNull(
            AppUpdate.from(
                VipRemoteConfig(apkUpdateUrl = url, apkUpdateVersionCode = 213),
                currentVersionCode = 213,
            ),
        )
        assertNull(
            AppUpdate.from(
                VipRemoteConfig(apkUpdateUrl = url, apkUpdateVersionCode = 200),
                currentVersionCode = 213,
            ),
        )
    }

    @Test
    fun `a build below the operator minimum is a required notice`() {
        val update = AppUpdate.from(
            VipRemoteConfig(
                apkUpdateUrl = url,
                apkUpdateVersionCode = 214,
                minVersionCode = 214,
            ),
            currentVersionCode = 213,
        )

        assertEquals(url, update?.url)
        assertEquals(true, update?.required)
    }

    @Test
    fun `a build at or above the minimum is optional`() {
        val update = AppUpdate.from(
            VipRemoteConfig(
                apkUpdateUrl = url,
                apkUpdateVersionCode = 215,
                minVersionCode = 214,
            ),
            currentVersionCode = 214,
        )

        assertEquals(url, update?.url)
        assertEquals(false, update?.required)
    }

    @Test
    fun `a minimum without a download link is silence, not a dead end`() {
        assertNull(
            AppUpdate.from(
                VipRemoteConfig(minVersionCode = 999),
                currentVersionCode = 213,
            ),
        )
    }

    @Test
    fun `an empty or absent link means no notice`() {
        assertNull(AppUpdate.from(null))
        assertNull(AppUpdate.from(VipRemoteConfig()))
        assertNull(AppUpdate.from(VipRemoteConfig(apkUpdateUrl = "   ")))
    }

    @Test
    fun `a 32-bit-only phone is offered the armeabi-v7a split, not arm64`() {
        val v7a = listOf("armeabi-v7a", "armeabi")
        for ((published, expected) in listOf(
            "https://code-radd.ccwu.cc/download" to
                "https://code-radd.ccwu.cc/download/radd-stream-latest-armeabi-v7a.apk",
            "https://code-radd.ccwu.cc/download/radd-stream.apk" to
                "https://code-radd.ccwu.cc/download/radd-stream-latest-armeabi-v7a.apk",
            "https://code-radd.ccwu.cc/download/radd-stream-058e940-arm64.apk" to
                "https://code-radd.ccwu.cc/download/radd-stream-058e940-armeabi-v7a.apk",
        )) {
            val update = AppUpdate.from(
                VipRemoteConfig(apkUpdateUrl = published, apkUpdateSizeBytes = 23503863L),
                supportedAbis = v7a,
            )
            assertEquals(expected, update?.url)
            // Panel size is the arm64 file's; never show it for v7a.
            assertEquals(0L, update?.sizeBytes)
        }
    }

    @Test
    fun `an arm64 phone keeps the generic link and its size`() {
        val update = AppUpdate.from(
            VipRemoteConfig(
                apkUpdateUrl = "https://code-radd.ccwu.cc/download/radd-stream.apk",
                apkUpdateSizeBytes = 23503863L,
            ),
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("https://code-radd.ccwu.cc/download/radd-stream.apk", update?.url)
        assertEquals(23503863L, update?.sizeBytes)
    }

    @Test
    fun `an unknown update URL shape is never guessed at`() {
        val update = AppUpdate.from(
            VipRemoteConfig(apkUpdateUrl = url, apkUpdateSizeBytes = 24228798L),
            supportedAbis = listOf("armeabi-v7a"),
        )
        assertEquals(url, update?.url)
        assertEquals(24228798L, update?.sizeBytes)
    }

    @Test
    fun `a scheme that is not http is never offered to ACTION_VIEW`() {
        assertNull(AppUpdate.from(VipRemoteConfig(apkUpdateUrl = "javascript:alert(1)")))
        assertNull(AppUpdate.from(VipRemoteConfig(apkUpdateUrl = "file:///sdcard/app.apk")))
        assertNull(AppUpdate.from(VipRemoteConfig(apkUpdateUrl = "ftp://example.com/app.apk")))
    }
}
