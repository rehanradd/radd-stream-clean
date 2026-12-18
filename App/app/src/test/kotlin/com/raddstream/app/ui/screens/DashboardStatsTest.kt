package com.raddstream.app.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3677: no duplicate/fake dashboard stats. Saved/Downloaded live once,
 * on the Library doors; the position-sum "Watched hours" stat is gone.
 */
class DashboardStatsTest {
    @Test
    fun `dashboard has no duplicate stats row`() {
        var dir: File? = File("").absoluteFile
        var text: String? = null
        while (dir != null && text == null) {
            val f = File(
                dir,
                "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DashboardScreen.kt",
            )
            if (f.isFile) text = f.readText()
            dir = dir.parentFile
        }
        val dashboard = text ?: error("missing DashboardScreen.kt")
        assertFalse(dashboard.contains("dashboard-stats"))
        assertFalse(dashboard.contains("formatWatchedHours"))
        assertTrue(dashboard.contains("LibraryDoorRow"))
    }
}
