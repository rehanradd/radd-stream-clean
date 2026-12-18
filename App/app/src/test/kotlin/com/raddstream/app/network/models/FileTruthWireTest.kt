package com.raddstream.app.network.models

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 18 Dec file truth: server sends EVERYTHING known about the file —
 * full audio/subtitle track objects, quality, size, protocol — and the
 * app decodes all of it. Empty tracks + manifest_proven_none is a fact;
 * unknown means unprobed, never "no tracks". */
class FileTruthWireTest {
    private val gson = Gson()

    @Test
    fun `recipe quality option carries full tracks and file facts`() {
        val recipe = gson.fromJson(
            """
            {"recipe_id":"r_1","recipe_version":1,"protocol":"hls",
             "audio_tracks":[{"language":"hi","name":"Hindi","default":true,"source":"embedded"}],
             "subtitle_tracks":[],"audio_languages":["hi"],"subtitle_languages":[],
             "audio_truth":"manifest_proven","subtitle_truth":"manifest_proven_none",
             "quality_options":[{"band":"540p","quality_category":"480p","exact_height":540,
               "width":960,"bitrate_bps":797088,"container":"hls","protocol":"hls",
               "size_estimate_bytes":663575760,
               "audio_tracks":[{"language":"hi","default":true}],
               "subtitle_tracks":[],"subtitle_truth":"manifest_proven_none","tracks_known":true}]}
            """.trimIndent(),
            WireRecipe::class.java,
        )
        assertEquals("hi", recipe.audioTracks.single().language)
        assertEquals("manifest_proven_none", recipe.subtitleTruth)
        val qo = recipe.qualityOptions.single()
        assertEquals("480p", qo.qualityCategory)
        assertEquals(540, qo.exactHeight)
        assertEquals("hls", qo.protocol)
        assertEquals(663575760L, qo.sizeEstimateBytes)
        assertTrue(qo.audioTracks.single().default == true)
    }

    @Test
    fun `ladder tier carries full tracks and truth flags`() {
        val tier = gson.fromJson(
            """
            {"band":"1080p","audio_tracks":[{"language":"ko","name":"Korean"}],
             "subtitle_tracks":[{"language":"en","external_url":"https://x/en.vtt","external_format":"vtt","source":"external"}],
             "audio_truth":"manifest_proven","subtitle_truth":"manifest_proven","exact_height":1080,"container":"hls"}
            """.trimIndent(),
            LadderTier::class.java,
        )
        assertEquals("ko", tier.audioTracks.single().language)
        assertEquals("vtt", tier.subtitleTracks.single().externalFormat)
        assertEquals("manifest_proven", tier.subtitleTruth)
    }
}
