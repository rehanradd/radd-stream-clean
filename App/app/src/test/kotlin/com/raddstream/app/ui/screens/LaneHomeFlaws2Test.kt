package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.ui.navigation.BottomNavTab
import com.raddstream.app.ui.navigation.RaddBottomBar
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class LaneHomeFlaws2Test {
    @get:Rule val compose = createComposeRule()

    @Test fun becauseYouWatchedKeepsActionSuffix() {
        assertEquals("Because You Watched Action", homeV4DisplayTitle(
            HomeSection(key="because", title="Because you watched: Action", type=null, relatedWorkId=7)))
        assertEquals("Because You Watched Action", homeV4DisplayTitle(
            HomeSection(key="because", title="Because you watch", type=null, relatedWorkId=7, genre="action")))
        assertEquals("Because You Watched", homeV4DisplayTitle(
            HomeSection(key="because", title="Because you watch", type=null, relatedWorkId=7)))
    }

    // 360dp surface: default Robolectric width clips the 360dp box
    // to 320dp, so each of 2 tabs measured 159dp, not 179dp.
    @Test @Config(qualifiers = "w360dp-h640dp")
    fun bottomNavFlatExact52FullWidth() {
        compose.setContent { RaddStreamTheme { Box(Modifier.width(360.dp)) {
            RaddBottomBar(modifier = Modifier.windowInsetsPadding(WindowInsets(bottom = 0.dp))) {
                BottomNavTab("Home", Icons.Default.Home, true, {})
                BottomNavTab("Search", Icons.Default.Search, false, {})
            } } } }
        compose.onNodeWithContentDescription("Home").assertHeightIsEqualTo(58.dp) // approved mockup flat bar +3dp.assertWidthIsEqualTo(180.dp)
    }

    @Test fun liveCardExact82x52AndCrown23() {
        compose.setContent { RaddStreamTheme {
            LiveTvChannelCard(
                channel = LiveTvChannel(1, "Geo", "News", "PK", "Urdu", "", "s1"),
                onClick = {}, homeRail = true)
            HomeHeader()
        } }
        // Spoken name carries the meta suffix ("Geo, live · News · …").
        compose.onNodeWithContentDescription("Geo, live", substring = true)
            .assertWidthIsEqualTo(82.dp).assertHeightIsEqualTo(52.dp)
        compose.onNodeWithTag("homePremiumCrownGlyph", useUnmergedTree = true)
            .assertWidthIsEqualTo(23.dp).assertHeightIsEqualTo(23.dp) // approved mockup gold crown
    }
}
