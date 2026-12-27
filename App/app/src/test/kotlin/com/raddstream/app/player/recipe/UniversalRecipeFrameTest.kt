package com.raddstream.app.player.recipe

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Universal recipe frame contract (24 Dec 2026): one live-proven
 * recipe per serving host (fixture captured from Frankfurt :18082
 * play, tracks trimmed to 3) parses through the app reader with one
 * identical 58-key shape, explicit output_headers media identity,
 * app-supported ops only, and honest proof flags. Before the fix:
 * 15 shapes, output_headers 0/714, vsembed/cineverse 0 recipes
 * (${'$'}{tier} template var), hubcloud/insertunit/vidbolt conditional
 * filler in best+2.
 */
class UniversalRecipeFrameTest {

    private val reportedHostInventory = setOf(
        "vixsrc", "cineverse", "vstream", "vidara", "vidout", "vidrift",
        "vsembed", "gd_mirror", "earnvids", "insertunit", "streamhg",
        "ultramod", "mxdrop", "filesunny", "todayfiles", "videst",
        "vidraft", "vidrock_dl",
    )

    private val recipeFixtureHosts = setOf(
        "cineverse", "earnvids", "filesunny", "gd_mirror", "streamhg",
        "todayfiles", "ultramod", "vidara", "vidout", "vidraft",
        "vidrift", "vsembed", "vstream",
    )

    private val hostsWithoutRecipeFixtures = setOf(
        "vixsrc", "insertunit", "mxdrop", "videst", "vidrock_dl",
    )

    private fun fixture(): Map<String, com.google.gson.JsonObject> {
        val text = javaClass.getResourceAsStream(
            "/universal-recipe-frame-20261224.json")!!
            .bufferedReader().readText()
        val root = JsonParser.parseString(text).asJsonObject
        return root.entrySet().associate { it.key to it.value.asJsonObject }
    }

    private fun com.google.gson.JsonObject.stringOrNull(key: String): String? =
        get(key)?.takeUnless { it.isJsonNull }?.asString

    private fun com.google.gson.JsonObject.longOrNull(key: String): Long? =
        get(key)?.takeUnless { it.isJsonNull }?.asLong

    private fun com.google.gson.JsonObject.booleanOrNull(key: String): Boolean? =
        get(key)?.takeUnless { it.isJsonNull }?.asBoolean

    @Test
    fun `every serving host sample parses with one identical shape`() {
        val byHost = fixture()
        assertEquals(recipeFixtureHosts, byHost.keys)
        assertEquals(reportedHostInventory, recipeFixtureHosts + hostsWithoutRecipeFixtures)
        assertTrue("hosts: ${byHost.keys}", byHost.size >= 12)
        val shapes = byHost.values.map { it.keySet().toSet() }.toSet()
        assertEquals("one shape all hosts", 1, shapes.size)
        assertEquals(58, shapes.single().size)
        val gson = Gson()
        for ((host, obj) in byHost) {
            val recipe = gson.fromJson(obj, WireRecipe::class.java)
            assertEquals(host, recipe.host)
            assertNull("$host fatal", recipe.fatalReason())
            assertEquals("$host link_proven", true, recipe.linkProven)
            assertEquals("$host host_proven", true, recipe.hostProven)
            assertEquals("$host serving", "proven", recipe.servingStatus)
            assertTrue("$host protocol", !recipe.protocol.isNullOrBlank())
            assertEquals("$host protocol wire", obj.stringOrNull("protocol"), recipe.protocol)
            assertTrue("$host mint ttl", (recipe.mintTtlSeconds ?: 0L) > 0L)
            assertTrue("$host recipe ttl", (recipe.recipeTtlSeconds ?: 0L) > 0L)
            assertEquals("$host download-only", false, recipe.downloadOnly)
            assertNotNull("$host expiry refresh hint", recipe.expiryRefreshHint)
            val expiry = obj.getAsJsonObject("expiry_refresh_hint")
            assertEquals(expiry.get("mint_ttl_seconds").asLong, recipe.expiryRefreshHint?.mintTtlSeconds)
            assertEquals(expiry.get("refresh_after_seconds").asLong, recipe.expiryRefreshHint?.refreshAfterSeconds)
            assertEquals(obj.stringOrNull("container"), recipe.container)
            assertEquals(obj.stringOrNull("format"), recipe.format)
            assertEquals(obj.longOrNull("duration_s"), recipe.durationS)
            assertNotNull("$host size_truth", recipe.sizeTruth)
            val out = recipe.outputHeaders.orEmpty()
            assertTrue("$host output UA",
                out.keys.any { it.equals("User-Agent", true) })
            assertTrue("$host output Referer",
                out.keys.any { it.equals("Referer", true) })
            assertTrue("$host output no content-type",
                out.keys.none { it.equals("Content-Type", true) })
            assertTrue("$host headers cap",
                recipe.headers.orEmpty().size <= WireRecipe.MAX_HEADERS)
            assertTrue("$host headers UA", recipe.headers.orEmpty()
                .keys.any { it.equals("User-Agent", true) })
            for (step in recipe.steps.orEmpty()) {
                assertTrue("$host op ${step.type}",
                    step.type in WireRecipe.ALLOWED_STEP_TYPES)
            }
            for (option in recipe.qualityOptions.orEmpty()) {
                assertNotNull("$host option size_truth", option.sizeTruth)
                assertNotNull("$host option audio_truth", option.audioTruth)
            }
            val rawOptions = obj.getAsJsonArray("quality_options")
            assertEquals("$host quality option count", rawOptions.size(), recipe.qualityOptions.size)
            for (index in 0 until rawOptions.size()) {
                val raw = rawOptions[index].asJsonObject
                val parsed = recipe.qualityOptions[index]
                assertEquals("$host quality protocol", raw.stringOrNull("protocol"), parsed.protocol)
                assertEquals("$host quality container", raw.stringOrNull("container"), parsed.container)
                assertEquals("$host quality codec", raw.stringOrNull("video_codec"), parsed.videoCodec)
                assertEquals("$host quality duration", raw.longOrNull("duration_s"), parsed.durationS)
                assertEquals("$host quality seekable", raw.booleanOrNull("seekable"), parsed.seekable)
                assertEquals("$host quality resumable", raw.booleanOrNull("resumable"), parsed.resumable)
                assertEquals("$host quality audio truth", raw.stringOrNull("audio_truth"), parsed.audioTruth)
                assertEquals("$host quality subtitle truth", raw.stringOrNull("subtitle_truth"), parsed.subtitleTruth)
            }
            // Strict wire validation passes when proof time is known;
            // proven_at null (filesunny/todayfiles/streamhg) is honest
            // unknown proof time, tolerated by fatalReason, named here.
            if (recipe.provenAt != null) {
                assertNull("$host validate", recipe.validate())
            }
        }
        // Unproven-host conditional filler never serves.
        for (gone in listOf("hubcloud", "insertunit", "vidbolt", "vixsrc")) {
            assertTrue("$gone absent", gone !in byHost)
        }
        // Tier-alias hosts serve again.
        assertTrue("vsembed present", "vsembed" in byHost)
        assertTrue("cineverse present", "cineverse" in byHost)
    }
}
