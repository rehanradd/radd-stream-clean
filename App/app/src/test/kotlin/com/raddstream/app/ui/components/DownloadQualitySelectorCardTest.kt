package com.raddstream.app.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.theme.RaddStreamTheme
import com.raddstream.app.viewmodel.QualitySheetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Lane A (24 Dec 2026): download quality selector card — quality,
 * honest size, this copy's language tracks, RECOMMENDED on the
 * recommended copy only, poster header, one tap on the whole card.
 */
@RunWith(RobolectricTestRunner::class)
class DownloadQualitySelectorCardTest {

    @get:Rule
    val compose = createComposeRule()

    private fun row(
        title: String = "720p",
        sizeLine: String? = "1.4 GB",
        recommended: Boolean = true,
        locked: Boolean = false,
        dead: Boolean = false,
        audio: List<String> = listOf("Hindi", "English"),
        subtitles: List<String> = listOf("English"),
    ) = QualitySheetRow(
        band = title,
        title = title,
        sizeLine = sizeLine,
        dataPerHour = null,
        bestFor = null,
        copiesNote = null,
        isAuto = false,
        isRecommended = recommended,
        isLocked = locked,
        isDead = dead,
        isHls = false,
        isProviderPage = false,
        downloadNote = null,
        option = QualityOption(
            band = title,
            title = title,
            streamId = if (dead) "" else "h-$title",
            playUrl = null,
            sizeBytes = null,
            backupHandles = emptyList(),
            playsHere = true,
            resumable = true,
            copies = 1,
            audioLanguages = audio,
            subtitleLanguages = subtitles,
            isProviderPage = false,
        ),
    )

    @Test
    fun `model carries quality size tracks and best badge`() {
        val model = downloadQualityCardModel(row())
        assertEquals("720p", model.qualityTitle)
        assertEquals("≈ 1.4 GB", model.sizeText)
        assertEquals("Audio: Hindi, English", model.tracksText)
        assertEquals("RECOMMENDED", model.badgeText)
        assertTrue(model.spokenText.contains("recommended"))
    }

    @Test
    fun `unknown size says shown while saving and audio reads not named yet never None`() {
        val model = downloadQualityCardModel(
            row(sizeLine = null, recommended = false, audio = emptyList(), subtitles = emptyList()),
        )
        assertEquals("Size shown while saving", model.sizeText)
        assertNull(model.timeText)
        // Video-first 31 Dec: unknown inside audio is not named yet,
        // never None and never a bare Eng Sub / Dual word.
        assertEquals("Audio: not named yet", model.tracksText)
        assertNull(model.badgeText)
    }

    @Test
    fun `data saver badge and measured time only`() {
        val saver = downloadQualityCardModel(row(title = "480p", recommended = false))
        assertEquals("DATA SAVER", saver.badgeText)
        // No measured speed passed: no time is invented.
        assertNull(downloadQualityCardModel(row()).timeText)
    }

    @Test
    fun `locked card badges Premium and dead card says no working link`() {
        assertEquals("Premium", downloadQualityCardModel(row(recommended = false, locked = true)).badgeText)
        val dead = downloadQualityCardModel(row(recommended = false, dead = true))
        assertTrue(dead.spokenText.contains("no working link"))
    }

    @Test
    fun `card shows facts and one tap on the card fires once`() {
        var taps = 0
        compose.setContent {
            RaddStreamTheme {
                DownloadQualitySelectorCard(row = row(), onClick = { taps++ })
            }
        }
        compose.onNodeWithText("720p").assertIsDisplayed()
        compose.onNodeWithText("RECOMMENDED").assertIsDisplayed()
        compose.onNodeWithText("≈ 1.4 GB · Audio: Hindi, English")
            .assertIsDisplayed()
        compose.onNodeWithContentDescription(
            "Download 720p, recommended, ≈ 1.4 GB, Audio: Hindi, English",
        ).performClick()
        assertEquals(1, taps)
    }

    @Test
    fun `dead card tap answers in place and never selects`() {
        var taps = 0
        compose.setContent {
            RaddStreamTheme {
                DownloadQualitySelectorCard(
                    row = row(recommended = false, dead = true),
                    onClick = { taps++ },
                )
            }
        }
        compose.onNodeWithText("No working link").assertIsDisplayed()
        compose.onNodeWithContentDescription(
            "Download 720p, Audio: Hindi, English, no working link",
        ).performClick()
        // Same-frame answer, and the dead copy was not selected.
        compose.onNodeWithText("No working link — choose another quality")
            .assertIsDisplayed()
        assertEquals(0, taps)
    }

    @Test
    fun `header shows poster title and select then start promise`() {
        compose.setContent {
            RaddStreamTheme {
                DownloadQualitySelectorHeader(posterUrl = null, title = "Jawan")
            }
        }
        compose.onNodeWithText("Jawan").assertIsDisplayed()
        compose.onNodeWithText("Choose quality · then tap Start Download").assertIsDisplayed()
    }
}
