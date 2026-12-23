package com.raddstream.app.player.recipe

import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import org.junit.Assert.assertEquals
import org.junit.Test

/** Server mint_band/band_map/exact_band: 480 category -> 540 mint. */
class MintBand20261218Test {

    @Test
    fun bandMapWinsForCategory() {
        val recipe = WireRecipe(
            recipeId = "gd", band = "720p",
            bandMap = mapOf("480p" to "540p", "720p" to "720p"),
            mintBand = "720p",
        )
        assertEquals("540p", mintBandFor(recipe, "480p"))
        assertEquals("720p", mintBandFor(recipe, "720p"))
    }

    @Test
    fun optionMintAndExactBandBeatCategory() {
        val byMint = WireRecipe(
            recipeId = "gd", band = "1080p",
            qualityOptions = listOf(
                WireQualityOption(
                    band = "540p", qualityCategory = "480p",
                    exactHeight = 540, mintBand = "540p",
                ),
            ),
        )
        assertEquals("540p", mintBandFor(byMint, "480p"))
        val byExact = WireRecipe(
            recipeId = "gd", band = "1080p",
            qualityOptions = listOf(
                WireQualityOption(
                    band = "480p", qualityCategory = "480p",
                    exactBand = "540p",
                ),
            ),
        )
        assertEquals("540p", mintBandFor(byExact, "480p"))
    }

    @Test
    fun recipeMintBandUsedWithoutWantedAndWireDecodes() {
        val json = """
            {"recipe_id":"gd","recipe_version":1,"band":"480p",
             "proven_at":1,"recipe_ttl_seconds":3600,"mint_ttl_seconds":600,
             "steps":[{"step":1,"type":"get","url":"https://example.invalid/?t=${'$'}{band}","out":"page"}],
             "mint_band":"540p","exact_band":"540p",
             "band_map":{"480p":"540p"},
             "quality_options":[{"band":"540p","quality_category":"480p",
               "exact_height":540,"mint_band":"540p","exact_band":"540p"}]}
        """.trimIndent()
        val recipe = buildRaddGson().fromJson(json, WireRecipe::class.java)
        assertEquals("540p", recipe.mintBand)
        assertEquals("540p", recipe.bandMap?.get("480p"))
        assertEquals("540p", mintBandFor(recipe, "480p"))
        assertEquals("540p", mintBandFor(recipe, null))
        // Persisted download plan keeps the fields (Gson round-trip).
        val plan = RecipePlan(listOf(recipe), band = "480p")
        val decoded = RecipePlanCodec.decode(RecipePlanCodec.encode(plan))
        assertEquals("540p", decoded?.recipes?.first()?.mintBand)
    }

    @Test
    fun noBandTruthSeedsWantedRung() {
        // Dhurandhar todayfiles/filesunny: no band/options/map.
        val recipe = WireRecipe(recipeId = "todayfiles")
        assertEquals("720p", mintBandFor(recipe, "720p"))
    }

    @Test
    fun unsafeMintBandNeverSeeded() {
        val recipe = WireRecipe(
            recipeId = "gd", band = "720p",
            mintBand = "540p&x=1", bandMap = mapOf("480p" to "../../etc"),
        )
        assertEquals("720p", mintBandFor(recipe, "480p"))
    }
}
