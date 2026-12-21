package com.raddstream.app.network.models

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * POST /api/v2/download/prepare wire shapes (Dec 2026, verified-only
 * downloads; App/AGENTS.md §13.7): one JSON deserialization test per new
 * data class. The fixture is the contract shape: `ok`, `release_id`, and
 * `qualities` — only the verified qualities, best-first, each with its
 * server filename, opaque handle, and measured size (null when the
 * server never measured one). An empty list on HTTP 200 with `ok` true
 * is "nothing verified", not an error.
 */
class DownloadPrepareWireTest {

    private val gson = Gson()

    private val responseJson = """
        {
          "ok": true,
          "release_id": 123,
          "qualities": [
            {"quality": "720p", "filename": "Daredevil Born Again S02 720p.mkv",
             "stream_id": "tok720", "size_bytes": 294036824, "copy_size_bytes": 294036824, "size_truth": "copy_exact_not_per_band", "size_is_per_band": false, "size_scope": "copy"},
            {"quality": "480p", "filename": "Daredevil Born Again S02 480p.mkv",
             "stream_id": "tok480", "size_bytes": null}
          ]
        }
        """.trimIndent()

    @Test
    fun `decodes the contract prepare response in server order`() {
        val response = gson.fromJson(responseJson, DownloadPrepareResponse::class.java)

        assertTrue(response.ok)
        assertEquals(123, response.releaseId)
        assertEquals(2, response.qualities.size)
        val best = response.qualities[0]
        assertEquals("720p", best.quality)
        assertEquals("Daredevil Born Again S02 720p.mkv", best.filename)
        assertEquals("tok720", best.streamId)
        assertEquals(294036824L, best.sizeBytes)
        assertEquals(294036824L, best.copySizeBytes)
        assertEquals("copy_exact_not_per_band", best.sizeTruth)
        assertEquals(false, best.sizeIsPerBand)
        assertEquals("copy", best.sizeScope)
        val second = response.qualities[1]
        assertEquals("480p", second.quality)
        assertEquals("tok480", second.streamId)
        assertNull(second.sizeBytes)
    }

    @Test
    fun `an empty qualities list decodes as nothing verified, not an error`() {
        val response = gson.fromJson(
            """{"ok": true, "release_id": 123, "qualities": []}""".trimIndent(),
            DownloadPrepareResponse::class.java,
        )

        assertTrue(response.ok)
        assertEquals(123, response.releaseId)
        assertTrue(response.qualities.isEmpty())
    }

    @Test
    fun `a missing qualities key decodes to an empty list`() {
        val response = gson.fromJson(
            """{"ok": true, "release_id": 123}""".trimIndent(),
            DownloadPrepareResponse::class.java,
        )

        assertTrue(response.ok)
        assertTrue(response.qualities.isEmpty())
    }

    @Test
    fun `a failed prepare decodes with ok false`() {
        val response = gson.fromJson(
            """{"ok": false, "release_id": 123, "qualities": []}""".trimIndent(),
            DownloadPrepareResponse::class.java,
        )

        assertFalse(response.ok)
        assertTrue(response.qualities.isEmpty())
    }

    @Test
    fun `recipe prepare decodes phone mint fields`() {
        val recipe = """
          {"recipe_id":"r1","recipe_version":1,"rank":1,"host":"vidout","band":"720p",
           "protocol":"hls","proven_at":1,"recipe_ttl_seconds":604800,"mint_ttl_seconds":600,
           "headers":{"Referer":"https://example.invalid/"},"steps":[]}
        """.trimIndent()
        val response = gson.fromJson(
            """
            {"ok":true,"release_id":1,"protocol":"hls","mint_mode":"recipe",
             "recommended_recipe_id":"r1","server_time":123,"report_endpoint":"/api/v2/recipe/report",
             "recipes":[$recipe],
             "qualities":[{"quality":"720p","band":"720p","filename":"Bandaa.mp4","stream_id":"1",
               "copy_id":1,"link_id":1,"recipe_id":"r1","recipes":[$recipe],"size_bytes":null,
               "protocol":"hls","download_mode":"hls_tapped_band_segment_merge","download_url":null,
               "http_headers":{"Referer":"https://example.invalid/"},"resumable":true,
               "accepts_ranges":true,"same_copy_play_download":true,"mint_mode":"recipe"}]}
            """.trimIndent(),
            DownloadPrepareResponse::class.java,
        )
        assertEquals("hls", response.protocol)
        assertEquals("recipe", response.mintMode)
        assertEquals("r1", response.recommendedRecipeId)
        assertEquals(123L, response.serverTime)
        assertEquals("hls", response.recipes.single().protocol)
        val q = response.qualities.single()
        assertEquals("hls", q.protocol)
        assertEquals(1L, q.copyId)
        assertEquals("r1", q.recipeId)
        assertEquals("hls", q.recipes.single().protocol)
        assertTrue(q.resumable == true)
        assertTrue(q.sameCopyPlayDownload == true)
    }

    @Test
    fun `the request names the release and its id universe`() {
        // Salaar (2026-11-12): the same universe flag /api/v2/play
        // carries — a v1 detail's legacy id must not be read as a cat id.
        val legacy = gson.toJson(DownloadPrepareRequest(releaseId = 123, legacyReleaseId = true))
        assertTrue(legacy.contains("\"release_id\":123"))
        assertTrue(legacy.contains("\"legacy_release_id\":true"))
        val cat = gson.toJson(DownloadPrepareRequest(releaseId = 123, legacyReleaseId = false))
        assertTrue(cat.contains("\"legacy_release_id\":false"))
    }
}
