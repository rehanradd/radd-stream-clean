package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ultra lane: Search/Filter/Downloads/Settings/Live large-font bounds. */
class UltraSfdslResponsiveTest {
    private fun source(name: String): String {
        val path = "com/raddstream/app/ui/screens/$name"
        return listOf(
            File("app/src/main/kotlin/$path"),
            File("App/app/src/main/kotlin/$path"),
            File("src/main/kotlin/$path"),
        ).first { it.exists() }.readText()
    }

    @Test
    fun narrowLargeFontTextIsBounded() {
        assertTrue(source("BrowseScreen.kt").contains("Text(sort.label"))
        assertTrue(source("BrowseScreen.kt").contains("overflow = TextOverflow.Ellipsis"))
        assertTrue(source("SearchScreen.kt").contains("Text(\"Save this filter\", maxLines = 2"))
        assertTrue(source("DownloadsScreen.kt").contains("\"Ready offline\""))
        assertTrue(source("DownloadsScreen.kt").contains("modifier = Modifier.weight(1f)"))
        assertTrue(source("SettingsScreen.kt").contains("Text(\"Change PIN\""))
        assertTrue(source("LiveTvScreen.kt").contains("modifier = Modifier.heightIn(min = 48.dp)"))
    }
}
