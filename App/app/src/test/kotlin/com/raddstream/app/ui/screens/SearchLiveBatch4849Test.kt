package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search+Live batch after APK4849: no false tab, header stays inline. */
class SearchLiveBatch4849Test {
    private fun src(name: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, "App/app/src/main/kotlin/com/raddstream/app/ui/screens/$name").readText()
    }

    @Test fun noFalseSelectedTabOffHome() {
        assertTrue(src("HomeScreen.kt").contains("selected: HomeFilter?"))
        assertTrue(src("SearchScreen.kt").contains("HomeFilterRow(selected = null"))
        assertTrue(src("LiveTvScreen.kt").contains("selected = null,"))
    }

    @Test fun liveHeaderStaysWhileInlinePlaying() {
        val live = src("LiveTvScreen.kt")
        assertFalse(live.contains("if (inlineChannel == null) Column("))
        assertFalse(live.contains("statusBarsPadding().testTag(\"liveTv_inlinePlayer\")"))
    }

    @Test fun liveSliderHonestNoFakeTrending() {
        val live = src("LiveTvScreen.kt")
        assertFalse(live.contains("Trending Live"))
        assertTrue(live.contains("No invented popularity"))
    }

    @Test fun searchRowNoBlackBadgeNoBlankCast() {
        val search = src("SearchScreen.kt")
        assertFalse(search.contains("background(Color.Black.copy(alpha = 0.82f))"))
        assertFalse(search.contains("meta.ifBlank"))
    }
}
