package com.raddstream.app.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source pins: bytes loader visible both players, Profile script entry. */
class LoaderScriptEntry20261227Test {
    private fun src(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "brand.properties").isFile) dir = dir.parentFile
        return File(dir, path).readText()
    }

    @Test fun `loader bytes visible horizontal and landscape`() {
        val chrome = src(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/PlayerChrome.kt",
        )
        assertTrue(chrome.contains("horizontal-loader-bytes"))
        assertTrue(chrome.contains("player-loader-bytes"))
        assertTrue(!chrome.contains("MINIMAL) 44.dp"))
    }

    @Test fun `profile script runner entry wired`() {
        val profile = src(
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/ProfileScreen.kt",
        )
        val nav = src(
            "App/app/src/main/kotlin/com/raddstream/app/ui/navigation/NavGraph.kt",
        )
        val diag = src(
            "App/app/src/debug/kotlin/com/raddstream/app/diagnostics/debug/DiagnosticsScreen.kt",
        )
        assertTrue(profile.contains("Script runner"))
        assertTrue(nav.contains("showScriptRunner = BuildConfig.DEBUG && DiagnosticsBus.isEnabled()"))
        assertTrue(diag.contains("diagnostics-script-run"))
        assertTrue(diag.contains("DiagnosticsScriptRunner.run"))
    }
}
