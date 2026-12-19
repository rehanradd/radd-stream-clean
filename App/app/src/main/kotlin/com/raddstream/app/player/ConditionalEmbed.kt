package com.raddstream.app.player

object ConditionalEmbed {
    val hosts: Set<String> = setOf(
        "vidbolt", "hubcloud", "gd_mirror", "videst", "vidlast", "vidups",
        "insertunit", "fillu", "byse", "streamhg", "earnvids", "cinera",
        "vidlinko", "vidrock_dl"
    )

    fun headers(): Map<String, String> {
        return mapOf(
            "Referer" to "https://m1.multimovies.bar/",
            "Sec-Fetch-Dest" to "iframe",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "cross-site"
        )
    }

    fun isStream(url: String): Boolean {
        return url.contains(".m3u8") || url.contains(".mp4")
    }

    fun isConditional(host: String): Boolean {
        return host in hosts
    }
}
