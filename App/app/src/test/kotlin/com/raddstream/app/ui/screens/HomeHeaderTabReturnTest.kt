package com.raddstream.app.ui.screens

import com.raddstream.app.viewmodel.HomeFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Header language tab tapped from another screen (Search/My List/Live
 * TV/...): NavGraph writes the choice to the home_filter prefs and
 * returns to the retained Home, whose rememberSaveable chip restored
 * the old filter and ignored the tap. Home now re-reads the pref on
 * entry via [homeFilterNameOnReturn].
 */
class HomeHeaderTabReturnTest {

    @Test
    fun storedHeaderChoiceWinsOverRetainedChip() {
        assertEquals(
            HomeFilter.Urdu.name,
            homeFilterNameOnReturn(HomeFilter.All.name, HomeFilter.Urdu.name),
        )
        assertEquals(
            HomeFilter.All.name,
            homeFilterNameOnReturn(HomeFilter.HindiDubbed.name, HomeFilter.All.name),
        )
    }

    @Test
    fun missingOrInvalidStoredChoiceKeepsRetainedChip() {
        assertEquals(
            HomeFilter.Punjabi.name,
            homeFilterNameOnReturn(HomeFilter.Punjabi.name, null),
        )
        assertEquals(
            HomeFilter.Punjabi.name,
            homeFilterNameOnReturn(HomeFilter.Punjabi.name, "not_a_filter"),
        )
    }
}
