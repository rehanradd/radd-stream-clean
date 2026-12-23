package com.raddstream.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Rail View-all speech, plain once (23 Dec 2026). Robo run 6 made
 * every rail button speak its section ("View all Movies") so the
 * buttons read apart, but the rail heading is the stop just
 * before the button, so the title was heard twice in a row
 * ("Movies, View all Movies"). Now the heading speaks once and
 * the button says only "View all"; rails read apart by that
 * order, each heading naming its own View all. Where another
 * stop sits between heading and button, the minimal distinct
 * form stays. The painted text stays "View all ›" and silent,
 * so the name is heard exactly once (the SwitchRow pattern).
 */
@RunWith(RobolectricTestRunner::class)
class SeeAllButtonTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun twoRailsSpeakHeadingOnceThenPlainViewAll() {
        compose.setContent {
            RaddStreamTheme {
                Column {
                    SectionHeader(
                        title = "Movies",
                        action = {
                            SeeAllButton(
                                onClick = {},
                                contentDescription = railViewAllSpokenLabel(
                                    "Movies",
                                    headingImmediatelyBefore = true,
                                ),
                            )
                        },
                    )
                    SectionHeader(
                        title = "Series",
                        action = {
                            SeeAllButton(
                                onClick = {},
                                contentDescription = railViewAllSpokenLabel(
                                    "Series",
                                    headingImmediatelyBefore = true,
                                ),
                            )
                        },
                    )
                }
            }
        }
        // Each heading is heard once, naming its own rail.
        compose.onNode(hasText("Movies")).assertExists()
        compose.onNode(hasText("Series")).assertExists()
        // Each button then says only the plain words: no title
        // repeat, and no painted chevron in speech.
        compose.onAllNodes(hasContentDescription("View all")).assertCountEquals(2)
        compose.onAllNodes(hasContentDescription("View all Movies")).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("View all Series")).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("View all ›")).assertCountEquals(0)
        // Both buttons are still clickable.
        compose.onAllNodes(hasClickAction()).assertCountEquals(2)
    }

    @Test
    fun buttonAwayFromHeadingKeepsMinimalDistinctName() {
        compose.setContent {
            RaddStreamTheme {
                SeeAllButton(
                    onClick = {},
                    contentDescription = railViewAllSpokenLabel(
                        "For you",
                        headingImmediatelyBefore = false,
                    ),
                )
            }
        }
        compose.onNode(hasContentDescription("View all For you")).assertExists()
        compose.onAllNodes(hasContentDescription("View all")).assertCountEquals(0)
    }

    @Test
    fun defaultButtonSpeaksItsPaintedWordsWithoutChevron() {
        compose.setContent {
            RaddStreamTheme {
                SeeAllButton(onClick = {})
            }
        }
        compose.onNode(hasContentDescription("View all")).assertExists()
        compose.onAllNodes(hasContentDescription("View all ›")).assertCountEquals(0)
    }
}
