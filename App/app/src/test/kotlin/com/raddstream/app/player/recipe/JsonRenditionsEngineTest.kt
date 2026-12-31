package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.JsonRenditionsSpec
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Golden cases for json_renditions (31 Dec 2026): real NASA / IA /
 *  PeerTube JSON shapes, redacted hosts. Mirror of the backend
 *  tests/test_json_renditions.py cases — parity is the point. */
class JsonRenditionsEngineTest {

    private fun recipe(spec: JsonRenditionsSpec) = WireRecipe(
        recipeId = "r-jr", recipeVersion = 1, provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L, mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(
                type = "get", url = "https://api.example.org/manifest",
                out = "api",
            ),
            WireRecipeStep(
                type = "json_renditions", from = "api.body",
                out = "file_url", jsonRenditions = spec,
            ),
        ),
    )

    private class FakeTransport(private val body: String) :
        RecipeTransport {
        override suspend fun fetch(
            request: RecipeHttpRequest,
        ): RecipeHttpResponse = RecipeHttpResponse(200, emptyMap(), body)
    }

    private fun mint(spec: JsonRenditionsSpec, body: String, band: String) =
        runBlocking {
            RecipeEngine(clock = { 1_000_000L })
                .mint(recipe(spec), FakeTransport(body), band = band)
        }

    @Test
    fun `nasa space id encoded preview excluded subtitle sidecar`() {
        // Real manifest hrefs are plain http:// (31 Dec 2026
        // device FAIL: release cleartext policy blocked the
        // probe, checker had followed the redirect). The pick
        // must upgrade to https, subtitle sidecar included.
        val base = "http://images-assets.nasa.gov/video/" +
            "Artemis I Launches (Official NASA Recap)/" +
            "Artemis I Launches (Official NASA Recap)"
        val body = """{"collection":{"items":[
            {"href":"$base~orig.mp4"},{"href":"$base~large.mp4"},
            {"href":"$base~preview.mp4"},{"href":"$base.vtt"}]}}"""
        val spec = JsonRenditionsSpec(
            itemsPaths = listOf("collection.items"), urlField = "href",
            extensions = listOf("mp4"),
            tokenPattern = "~([A-Za-z0-9]+)\\.[A-Za-z0-9]+$",
            tokenRank = listOf("orig", "large", "medium", "small", "mobile"),
            excludeTokens = listOf("preview"), encodeUrl = true,
            preferBand = "\${band}",
            bandTokenCap = mapOf("720p" to "large", "1080p" to "orig"),
            subtitleExtensions = listOf("vtt", "srt"),
            allowedHosts = listOf("images-assets.nasa.gov"),
        )
        val minted = (mint(spec, body, "720p")
            as RecipeOutcome.Minted).minted
        assertTrue(minted.fileUrl.contains("~large.mp4"))
        assertTrue(" " !in minted.fileUrl)
        assertTrue(minted.fileUrl.contains("Artemis%20I%20Launches"))
        assertTrue(minted.fileUrl.startsWith("https://"))
        assertTrue(minted.subtitleUrl?.endsWith(".vtt") == true)
        assertTrue(minted.subtitleUrl?.startsWith("https://") == true)
    }

    @Test
    fun `ia duck 240p hires trap loses to 480p`() {
        val body = """{"files":[
            {"name":"DuckandC1951_edit.mp4","format":"HiRes MPEG4",
             "size":"172000000","height":"240"},
            {"name":"DuckandC1951.ia.mp4","format":"h.264 IA",
             "size":"53299301","height":"480"},
            {"name":"DuckandC1951_trailer.mp4","format":"h.264",
             "size":"9000000","height":"720"}]}"""
        val spec = JsonRenditionsSpec(
            itemsPaths = listOf("files"),
            urlTemplate = "https://archive.org/download/DuckandC1951/{name}",
            nameField = "name", heightField = listOf("height"),
            sizeField = listOf("size"), formatField = "format",
            extensions = listOf("mp4"),
            formatRank = mapOf("h.264" to 50, "h.264 ia" to 49),
            excludePatterns = listOf(
                "(?i)(^|[_\\-.])(trailer|sample|preview)([_\\-.]|$)"),
            deprioritizePatterns = listOf("(?i)_edit\\."),
            preferBand = "\${band}",
            allowedHosts = listOf("archive.org"),
        )
        val minted = (mint(spec, body, "720p")
            as RecipeOutcome.Minted).minted
        assertTrue(minted.fileUrl.endsWith("/DuckandC1951.ia.mp4"))
    }

    @Test
    fun `ia dead empty files honest miss`() {
        val spec = JsonRenditionsSpec(
            itemsPaths = listOf("files"), urlField = "fileUrl",
            extensions = listOf("mp4"), preferBand = "\${band}",
        )
        val outcome = mint(spec, """{"files":[]}""", "720p")
        assertTrue(outcome is RecipeOutcome.Failed)
    }

    @Test
    fun `peertube 1080 label 804 exact band picks label`() {
        fun f(label: String, h: Int) =
            """{"fileUrl":"https://video.example.org/$label.mp4",
               "resolution":{"id":$h,"label":"$label"},"size":${1000 + h}}"""
        val body = """{"streamingPlaylists":[],"files":[
            ${f("1080p", 804)},${f("720p", 536)},${f("240p", 180)}]}"""
        val spec = JsonRenditionsSpec(
            itemsPaths = listOf("streamingPlaylists.0.files", "files"),
            urlField = "fileUrl",
            heightField = listOf("height", "resolution.id"),
            labelField = "resolution.label", sizeField = listOf("size"),
            extensions = listOf("mp4"), preferBand = "\${band}",
            allowedHosts = listOf("video.example.org"),
        )
        val top = (mint(spec, body, "1080p")
            as RecipeOutcome.Minted).minted
        assertEquals("https://video.example.org/1080p.mp4", top.fileUrl)
        val mid = (mint(spec, body, "720p")
            as RecipeOutcome.Minted).minted
        assertEquals("https://video.example.org/720p.mp4", mid.fileUrl)
    }
}
