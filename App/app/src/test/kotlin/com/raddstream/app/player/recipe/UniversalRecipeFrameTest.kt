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

    private fun fixture(): Map<String, com.google.gson.JsonObject> {
        val text = javaClass.getResourceAsStream(
            "/universal-recipe-frame-20261224.json")!!
            .bufferedReader().readText()
        val root = JsonParser.parseString(text).asJsonObject
        return root.entrySet().associate { it.key to it.value.asJsonObject }
    }

    @Test
    fun `every serving host sample parses with one identical shape`() {
        val byHost = fixture()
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
