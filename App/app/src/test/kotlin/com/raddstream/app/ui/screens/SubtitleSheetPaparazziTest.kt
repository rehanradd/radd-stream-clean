package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.raddstream.app.ui.theme.RaddPlayerSheet
import com.raddstream.app.ui.theme.RaddStreamTheme
import org.junit.Rule
import org.junit.Test

/**
 * MovieBox subtitle sheet golden (24 Dec): the pill rows had only a
 * source-text pin, no render proof. English selected (jade fill, dark
 * bold, check), Urdu/Hindi/Off unselected dark glass, one disabled
 * audio row dimmed — judged on the sheet surface colour.
 */
class SubtitleSheetPaparazziTest {

    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Composable
    private fun themed(content: @Composable () -> Unit) {
        RaddStreamTheme(darkTheme = true) {
            Surface(color = RaddPlayerSheet) { content() }
        }
    }

    @Test
    fun subtitlePillSheetRows() {
        paparazzi.snapshot {
            themed {
                Column(Modifier.padding(vertical = 12.dp)) {
                    SubtitlePillRow(label = "English", selected = true) {}
                    SubtitlePillRow(label = "Urdu", selected = false) {}
                    SubtitlePillRow(label = "Hindi", selected = false) {}
                    SubtitlePillRow(label = "Off", selected = false) {}
                    SubtitlePillRow(label = "Punjabi", selected = false, enabled = false) {}
                }
            }
        }
    }

    @Test
    fun subtitleSheetSectionOrderOffUnderSubtitles() {
        // APK4625 lane D: Off sat under the Sound rows with no
        // Subtitles header until the track rows. Golden order:
        // Sound / Hindi, Subtitles / Off (checked, actual none),
        // English (intent only, unchecked).
        paparazzi.snapshot {
            themed {
                Column(Modifier.padding(vertical = 12.dp)) {
                    SheetSection("Sound")
                    SubtitlePillRow(label = "Hindi", selected = true) {}
                    SheetSection("Subtitles")
                    SubtitlePillRow(label = "Off", selected = true) {}
                    SubtitlePillRow(label = "English", selected = false) {}
                }
            }
        }
    }
}
