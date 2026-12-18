package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 18 Dec packer lane: decode encoding "packer" unpacks a
 * Dean-Edwards p/a/c/k/e/d embed page (StreamHG/EarnVids + old
 * packer families) as pure data — never JS eval, strict caps.
 * Fixtures verified against the old resolver unpacker semantics.
 */
class PackerUnpack20261218Test {

    private fun page(payload: String, radix: Int, count: Int, keys: String) =
        "<script>eval(function(p,a,c,k,e,d){while(c--)if(k[c])" +
            "p=p.replace(new RegExp('\\\\b'+c.toString(a)+'\\\\b','g'),k[c]);" +
            "return p}('$payload',$radix,$count,'$keys'.split('|'),0,{}))</script>"

    @Test
    fun `packer page unpacks to hls config`() {
        val html = page(
            "0={1:\"2://3.4/5.6?t=7\"}", 10, 8,
            "file|hls2|https|cdn|example|master|m3u8|abc123",
        )
        assertEquals(
            "file={hls2:\"https://cdn.example/master.m3u8?t=abc123\"}",
            RecipeEngine.unpackPackedPage(html),
        )
    }

    @Test
    fun `empty key slot never erases literal zero`() {
        // pkembed shape: k[0] empty, literal 0 in payload survives.
        val html = page("0 1 2", 10, 3, "|https|file")
        assertEquals("0 https file", RecipeEngine.unpackPackedPage(html))
    }

    @Test
    fun `radix 62 token and escaped quote`() {
        val keys = (List(61) { "" } + listOf("file", "hls2")).joinToString("|")
        // index 61 -> "Z", index 62 -> "10"; payload holds \' escape.
        val html = page("Z=\\'10\\'", 62, 63, keys)
        assertEquals("file='hls2'", RecipeEngine.unpackPackedPage(html))
    }

    @Test
    fun `no packer signature returns null`() {
        assertNull(RecipeEngine.unpackPackedPage("<html>plain</html>"))
        assertNull(RecipeEngine.unpackPackedPage(""))
        // eval head but no .split('|') tail: not a packer, refuse.
        assertNull(
            RecipeEngine.unpackPackedPage(
                "eval(function(p,a,c,k,e,d){}('0',10,1,'file'))",
            ),
        )
    }

    @Test
    fun `caps refuse abuse`() {
        // count over cap
        assertNull(RecipeEngine.unpackPackedPage(page("0", 10, 5000, "file")))
        // radix out of range
        assertNull(RecipeEngine.unpackPackedPage(page("0", 99, 1, "file")))
        // payload over cap
        val big = "0".repeat(WireRecipe.MAX_PACKER_PAYLOAD_CHARS + 1)
        assertNull(RecipeEngine.unpackPackedPage(page(big, 10, 1, "file")))
        // work budget: count x payload too large
        val payload = "0 ".repeat(40_000)
        val keys = List(2_000) { "k$it" }.joinToString("|")
        assertNull(RecipeEngine.unpackPackedPage(page(payload, 62, 2_000, keys)))
    }

    @Test
    fun `recipe mints through packer decode step`() = runBlocking {
        val html = page(
            "0={1:\"2://3.4/5.6?t=7\"}", 10, 8,
            "file|hls2|https|cdn|example|master|m3u8|abc123",
        )
        val transport = object : RecipeTransport {
            override suspend fun fetch(request: RecipeHttpRequest) =
                RecipeHttpResponse(200, emptyMap(), html)
        }
        val recipe = WireRecipe(
            recipeId = "r-packer", recipeVersion = 1,
            provenAt = 1_000_000L, recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(
                    type = "get", url = "https://embed.example.invalid/e/abc",
                    out = "page",
                ),
                WireRecipeStep(
                    type = "decode", from = "page.body",
                    encoding = "packer", out = "config",
                ),
                WireRecipeStep(
                    type = "extract", from = "config.body",
                    pattern = """hls2\s*:\s*"(https://[^"]+\.m3u8[^"]*)"""",
                    out = "file_url",
                ),
            ),
        )
        assertNull(recipe.validate())
        val outcome = RecipeEngine(clock = { 1L }).mint(recipe, transport)
        assertTrue(outcome is RecipeOutcome.Minted)
        assertEquals(
            "https://cdn.example/master.m3u8?t=abc123",
            (outcome as RecipeOutcome.Minted).minted.fileUrl,
        )
    }

    @Test
    fun `unknown encoding still invalid`() {
        val recipe = WireRecipe(
            recipeId = "r-x", recipeVersion = 1, provenAt = 1L,
            recipeTtlSeconds = 60L, mintTtlSeconds = 60L,
            steps = listOf(
                WireRecipeStep(type = "get", url = "https://e.invalid/", out = "page"),
                WireRecipeStep(
                    type = "decode", from = "page.body",
                    encoding = "eval", out = "config",
                ),
            ),
        )
        assertTrue(recipe.validate()!!.contains("encoding not allowed"))
    }
}
