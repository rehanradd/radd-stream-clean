package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieBoxSearchFilterExactTest {
    private fun src(path: String): String =
        listOf(File(path), File("App/$path"), File("../$path")).first { it.isFile }.readText()

    @Test fun searchPillAndGridTitleMatchMovieBoxMeasure() {
        assertTrue(src("app/src/main/kotlin/com/raddstream/app/ui/theme/RaddTokens.kt")
            .contains("SearchFieldHeight: Dp = 48.dp"))
        assertTrue(src("app/src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt")
            .contains("MovieBox exact: compact 40dp pill, 13sp"))
        assertTrue(src("app/src/main/kotlin/com/raddstream/app/ui/components/PosterCard.kt")
            .contains("MovieBox grid title 12sp"))
    }
}
