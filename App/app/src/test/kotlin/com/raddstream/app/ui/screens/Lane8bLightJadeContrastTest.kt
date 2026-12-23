package com.raddstream.app.ui.screens

import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddCurrent700
import com.raddstream.app.ui.theme.RaddEmerald
import com.raddstream.app.ui.theme.RaddHealthDeadLight
import com.raddstream.app.ui.theme.RaddHealthExpiredLight
import com.raddstream.app.ui.theme.RaddHealthOk
import com.raddstream.app.ui.theme.RaddHealthOkLight
import com.raddstream.app.ui.theme.RaddPaperContainer
import com.raddstream.app.ui.theme.RaddPaperContainerHigh
import com.raddstream.app.ui.theme.RaddPaperDay
import com.raddstream.app.ui.theme.RaddTideLight
import com.raddstream.app.ui.theme.RaddWarningLight
import com.raddstream.app.ui.theme.contrastRatio
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane8b light-surface jade audit, pinned.
 *
 * Measured truth (WCAG relative luminance): bright jade #2BC79A is
 * 9.74:1 on black but only 2.02:1 on the Daybreak background;
 * emerald #1BD483 is 1.82:1 and health-ok #4FE3A3 is 1.53:1 there.
 * Small text/dots in those brights on light surfaces fail both the
 * 4.5:1 text bar and the 3:1 graphics bar. The fix routes light
 * surfaces to scheme primary (current700 #0A6E52) and the deepened
 * Lane8b light tokens; dark surfaces keep the brights. This test
 * pins both halves so neither can silently regress.
 */
class Lane8bLightJadeContrastTest {

    private val lightTiers = listOf(
        "background" to RaddPaperDay,
        "surfaceContainer" to RaddPaperContainer,
        "surfaceContainerHigh" to RaddPaperContainerHigh,
    )

    @Test
    fun brightJadeFailsOnLightSoItMustStayOnDark() {
        for ((name, tier) in lightTiers) {
            assertTrue(
                "jade on light $name unexpectedly passes 3:1 -- re-audit Lane8b",
                contrastRatio(RaddCurrent500, tier) < 3f,
            )
            assertTrue(
                "emerald on light $name unexpectedly passes 3:1 -- re-audit Lane8b",
                contrastRatio(RaddEmerald, tier) < 3f,
            )
            assertTrue(
                "health-ok on light $name unexpectedly passes 3:1 -- re-audit Lane8b",
                contrastRatio(RaddHealthOk, tier) < 3f,
            )
        }
    }

    @Test
    fun lightPrimaryAndLightTokensPassAaOnEveryLightTier() {
        val paints = listOf(
            "light primary" to RaddCurrent700,
            "health ok light" to RaddHealthOkLight,
            "health dead light" to RaddHealthDeadLight,
            "health expired light" to RaddHealthExpiredLight,
            "tide light" to RaddTideLight,
            "warning light" to RaddWarningLight,
        )
        for ((paintName, paint) in paints) {
            for ((tierName, tier) in lightTiers) {
                val ratio = contrastRatio(paint, tier)
                assertTrue(
                    "$paintName on light $tierName is $ratio:1, under AA 4.5:1",
                    ratio >= 4.5f,
                )
            }
        }
    }
}
