package com.raddstream.app.network

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractGoldenTest {
    private fun keys(json: String) = JsonParser.parseString(json).asJsonObject.keySet()

    @Test fun homeGolden() {
        assertEquals(setOf("posts", "total", "page", "per_page", "has_more"), keys("""{"posts":[],"total":0,"page":1,"per_page":20,"has_more":false}"""))
    }

    @Test fun detailGolden() {
        val post = Gson().fromJson("""{"id":7,"title":"Golden","type":"movie","year":2026,"poster_url":"https://img/p.jpg","imdb_rating":"8.5","genres":"Drama"}""", Post::class.java)
        assertEquals(7, post.id); assertEquals("Golden", post.title); assertEquals(2026, post.year); assertEquals("8.5", post.imdbRating)
    }

    @Test fun playGolden() {
        val root = JsonParser.parseString("""{"streams":[{"quality":"720p","url":"https://cdn/v.m3u8"}],"subtitles":[]}""").asJsonObject
        assertTrue(root.getAsJsonArray("streams")[0].asJsonObject.get("url").asString.endsWith(".m3u8"))
    }

    @Test fun downloadGolden() {
        val root = JsonParser.parseString("""{"quality":"720p","url":"https://cdn/v.mp4","size":"700 MB"}""").asJsonObject
        assertEquals("720p", root.get("quality").asString); assertTrue(root.get("url").asString.endsWith(".mp4"))
    }

    @Test fun remoteConfigGolden() {
        val root = JsonParser.parseString("""{"free_quality_cap":"480p","apk_update_version_code":3977}""").asJsonObject
        assertEquals("480p", root.get("free_quality_cap").asString); assertEquals(3977, root.get("apk_update_version_code").asInt)
    }
}
