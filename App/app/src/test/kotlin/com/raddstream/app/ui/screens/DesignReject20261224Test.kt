package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner reject 23:47 PKT 24 Dec: new design worse than old, duplicates,
 * season broken, Play unclear, padding website-like. Measured table:
 * workspace/design-measure-20261224.md (MovieBox APK dimens + frames).
 * Source pins only; device proof is Limrun retest, owed.
 */
class DesignReject20261224Test {
    private fun src(path: String): String {
        val candidates = listOf(File(path), File("App/$path"), File("../$path"), File("../../$path"))
        return candidates.first { it.isFile }.readText()
    }

    private val detail get() = src("app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")

    @Test fun labelledPlayIsPrimaryAndDownloadQuiet() {
        val d = detail
        assertTrue(d.contains("PrimaryPlayPillTag"))
        assertTrue(d.contains("playDisplayLabel.ifBlank { \"Play Now\" }"))
        assertTrue(d.contains(".shinyJadeBackground(RaddTokens.Shape.Pill, enabled = playEnabled)"))
        assertTrue(!d.contains(".shinyJadeBackground(RaddTokens.Shape.Pill, enabled = downloadEnabled)"))
    }

    @Test fun seasonBlockTogetherBeforeStoryline() {
        val d = detail
        val dropdowns = d.indexOf("detail-dropdowns")
        val episodes = d.indexOf("detail-episodes")
        val storyline = d.indexOf("detailStorylineItemKey")
        val starring = d.indexOf("detail-starring")
        assertTrue(dropdowns in 0 until episodes)
        assertTrue(episodes < storyline && storyline < starring)
        assertTrue(!d.contains("detail-cast"))
    }

    @Test fun mobileSpacingRhythm() {
        assertTrue(detail.contains("verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm), // owner reject"))
        val search = src("app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt")
        assertTrue(!search.contains("verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Lg)"))
    }
}
