package com.raddstream.app.repository

import com.raddstream.app.network.models.DownloadPrepareResponse
import com.raddstream.app.network.models.VerifiedDownloadQuality
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit P0-3 (27 Dec 2026): a top-level play-only verdict naming
 * copy 1 must never ride sibling copy 2 and grey its download.
 * Owned fixture only (example.invalid handles, no catalog link).
 */
class PrepareSameCopy20261227Test {

    @Test
    fun `top level verdict rides only its own copy among siblings`() {
        val named = VerifiedDownloadQuality(quality = "720p", copyId = 1L, streamId = "example.invalid/1")
        val sibling = VerifiedDownloadQuality(quality = "480p", copyId = 2L, streamId = "example.invalid/2")
        val anonymous = VerifiedDownloadQuality(quality = "360p", streamId = "example.invalid/3")
        val response = DownloadPrepareResponse(
            ok = true, copyId = 1L, canDownload = false,
            qualities = listOf(named, sibling, anonymous),
        )
        assertTrue(prepareTopLevelIsSameCopy(named, response))
        assertFalse(prepareTopLevelIsSameCopy(sibling, response))
        assertFalse(prepareTopLevelIsSameCopy(anonymous, response))
    }

    @Test
    fun `sole quality and link id match keep top level truth`() {
        val sole = VerifiedDownloadQuality(quality = "720p", streamId = "example.invalid/sole")
        val soleResponse = DownloadPrepareResponse(
            ok = true, copyId = 9L, canDownload = true, qualities = listOf(sole),
        )
        assertTrue(prepareTopLevelIsSameCopy(sole, soleResponse))
        val byLink = VerifiedDownloadQuality(quality = "720p", linkId = 9L)
        val other = VerifiedDownloadQuality(quality = "480p", linkId = 10L)
        val linkResponse = DownloadPrepareResponse(
            ok = true, copyId = 9L, qualities = listOf(byLink, other),
        )
        assertTrue(prepareTopLevelIsSameCopy(byLink, linkResponse))
        assertFalse(prepareTopLevelIsSameCopy(other, linkResponse))
    }
}
