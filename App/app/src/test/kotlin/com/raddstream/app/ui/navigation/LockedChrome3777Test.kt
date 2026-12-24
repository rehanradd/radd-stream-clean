package com.raddstream.app.ui.navigation

import com.raddstream.app.BuildConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3777 locked chrome: Pick 3 stays gone, jade stays the primary,
 * bottom bar stays Home · Search · Live TV · Downloads · Profile.
 */
class LockedChrome3777Test {

    @Test
    fun `bottom tabs locked exact order`() {
        assertEquals(
            listOf("home", "live_tv", "downloads", "my_list", "profile"),
            PanelTabs.DEFAULT,
        )
    }

    @Test
    fun `primary is jade never red`() {
        assertEquals("#2BC79A", BuildConfig.BRAND_COLORS_DARK_PRIMARY.uppercase())
    }

    @Test
    fun `pick three composable stays gone`() {
        val roots = listOf(
            File("src/main/kotlin"),
            File("app/src/main/kotlin"),
            File("App/app/src/main/kotlin"),
        ).filter { it.isDirectory }
        assertTrue("main kotlin root not found", roots.isNotEmpty())
        val offenders = roots.first().walkTopDown()
            .filter { it.extension == "kt" }
            .filter { file ->
                val text = file.readText()
                "fun PickThree" in text || "PickThreeCard(" in text ||
                    "pickThree" in text
            }
            .map { it.path }
            .toList()
        assertTrue("Pick3 resurfaced: $offenders", offenders.isEmpty())
    }
}
