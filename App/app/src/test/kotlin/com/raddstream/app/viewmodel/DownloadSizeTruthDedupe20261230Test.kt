package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.network.models.VerifiedDownloadQuality
import com.raddstream.app.player.LadderForScope
import com.raddstream.app.player.QualityOption
import com.raddstream.app.ui.components.downloadQualityCardModel
import com.raddstream.app.ui.screens.formatMiB
import com.raddstream.app.ui.screens.sidecarLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 30 Dec 2026: shown download size vs the file that lands, and
 * duplicate copies. Prepare size truth was dropped on the floor
 * (estimate/whole-copy folded into sizeBytes as exact per-band),
 * the card/sheet prefixed a second ≈, formatters disagreed at
 * rounding boundaries, and same-ledger duplicate rows listed and
 * counted twice.
 */
class DownloadSizeTruthDedupe20261230Test {

    @Test
    fun `whole copy size is never priced as the picked band`() {
        val option = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "480p", streamId = "tok480",
                    sizeBytes = 3_000_000_000L,
                    copySizeBytes = 3_000_000_000L,
                    sizeTruth = "copy_exact_not_per_band",
                    sizeIsPerBand = false, sizeScope = "copy",
                ),
            ),
        ).single()
        assertEquals("Copy size 3.0 GB", option.sizeLine)
        assertNull(option.honestPerBandSizeBytes)
        // Ready button names the same truth, not a bare 3.0 GB 480p.
        assertEquals(
            "Download · 480p · Copy size 3.0 GB",
            readyDownloadLabel(
                listOf(
                    VerifiedDownloadQuality(
                        quality = "480p", streamId = "tok480",
                        sizeBytes = 3_000_000_000L,
                        copySizeBytes = 3_000_000_000L,
                        sizeTruth = "copy_exact_not_per_band",
                        sizeIsPerBand = false,
                    ),
                ),
                null, premiumAccess = true, freeQualityCap = "2160p",
            ),
        )
    }

    @Test
    fun `not per band wire flags alone keep copy truth`() {
        val option = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "tok720",
                    sizeBytes = 2_000_000_000L, sizeIsPerBand = false,
                ),
            ),
        ).single()
        assertEquals("Copy size 2.0 GB", option.sizeLine)
        assertNull(option.honestPerBandSizeBytes)
    }

    @Test
    fun `estimate stays approx with its range on every surface`() {
        val option = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "tok720",
                    sizeEstimateBytes = 665_000_000L,
                    sizeTruth = "estimate_band_guide_x_duration",
                    sizeEstimateLowBytes = 400_000_000L,
                    sizeEstimateHighBytes = 900_000_000L,
                ),
            ),
        ).single()
        assertTrue(option.sizeLine!!.startsWith("≈ 665 MB"))
        assertEquals(665_000_000L, option.honestPerBandSizeBytes)
        val row = sheetRowsFor(
            LadderForScope(listOf(option), "720p", emptyList()),
            QualitySheetMode.DOWNLOAD, premiumAccess = true,
            freeQualityCap = "2160p",
        ).first { !it.isAuto && !it.isDead }
        // No second ≈ on the card or the sheet line; the estimate
        // itself is named once, approx, on both.
        assertTrue(downloadQualityCardModel(row).sizeText!!.contains("≈ 665 MB"))
        assertFalse(downloadQualityCardModel(row).sizeText!!.contains("≈ ≈"))
        assertFalse(row.detailLine.contains("≈ ≈"))
        assertTrue(downloadIdentityLine(option).contains("≈ 665 MB"))
    }

    @Test
    fun `exact per band size stays plain and timed`() {
        val option = verifiedDownloadOptions(
            listOf(
                VerifiedDownloadQuality(
                    quality = "720p", streamId = "tok720",
                    sizeBytes = 665_000_000L, sizeTruth = "exact",
                    sizeIsPerBand = true,
                ),
            ),
        ).single()
        assertEquals("665 MB", option.sizeLine)
        assertEquals(665_000_000L, option.honestPerBandSizeBytes)
    }

    @Test
    fun `one formatter at rounding boundaries`() {
        // Was "1000 MB" here and "1.0 GB" for the same total there.
        assertEquals("1.0 GB", QualityOption.formatBytes(999_600_000L))
        assertEquals("1.0 GB", formatMiB(999_600_000L))
        assertEquals("1.0 GB", formatDownloadSize(999_600_000L))
        assertEquals("1 MB", QualityOption.formatBytes(999_600L))
        assertEquals("999 MB", QualityOption.formatBytes(999_400_000L))
        assertEquals("500 B", formatDownloadSize(500L))
        assertEquals("1.5 TB", QualityOption.formatBytes(1_500_000_000_000L))
    }

    @Test
    fun `sidecar line says saved once`() {
        assertEquals(
            "Sound saved with this download in the app",
            sidecarLine(listOf("T.audio.hi.m4a")),
        )
        assertEquals(
            "Extra files saved separately in the app",
            sidecarLine(listOf("T.nfo")),
        )
    }

    private fun device(
        id: String, handle: String = "h1", band: String? = "720p",
        state: DeviceDownloadState = DeviceDownloadState.DOWNLOADING,
        bytes: Long = 10L, uri: String? = null,
    ) = DeviceDownload(
        id = id, title = "Film", printLabel = band ?: "720p", state = state,
        bytesDownloaded = bytes, bytesTotal = 100L, localUri = uri,
        mimeType = "video/mp4", fileName = "f.mp4", handle = handle,
        band = band, scope = DownloadScope(postId = 42),
    )

    @Test
    fun `same copy listed once distinct quality and host stay`() {
        val rows = mergeDownloadRows(
            listOf(
                device("d1", bytes = 10L),
                // Same handle+scope+band: duplicate copy, more bytes wins.
                device("d2", bytes = 60L),
                // Distinct quality and distinct host copies stay.
                device("d3", band = "480p"),
                device("d4", handle = "h-other-host"),
            ),
            emptyList(),
        )
        assertEquals(3, rows.size)
        val survivor = (rows[0] as DownloadRow.Device).download
        assertEquals("d2", survivor.id)
        assertEquals(60L, survivor.bytesDownloaded)
    }

    @Test
    fun `downloaded duplicate beats a downloading twin`() {
        val rows = mergeDownloadRows(
            listOf(
                device("d1", bytes = 90L),
                device(
                    "d2", state = DeviceDownloadState.READY,
                    bytes = 100L, uri = "content://f",
                ),
            ),
            listOf(
                KeptItem(
                    id = "k1", title = "Film", printLabel = "720p",
                    bytesDownloaded = 10L, bytesTotal = 100L,
                    state = KeepState.DOWNLOADING, expiresAtMillis = null,
                    streamHandle = "h-keep", scope = DownloadScope(postId = 42),
                    band = "720p",
                ),
                KeptItem(
                    id = "k2", title = "Film", printLabel = "720p",
                    bytesDownloaded = 80L, bytesTotal = 100L,
                    state = KeepState.DOWNLOADING, expiresAtMillis = null,
                    streamHandle = "h-keep", scope = DownloadScope(postId = 42),
                    band = "720p",
                ),
            ),
        )
        // One device copy + one keep copy; the keep is a different
        // handle, so it is not swallowed by the device row either
        // (ambiguous pairing never merges).
        assertEquals(2, rows.size)
        assertTrue(rows.any {
            it is DownloadRow.Device && it.download.id == "d2"
        })
        assertTrue(rows.any { it is DownloadRow.Keep && it.item.id == "k2" })
    }
}
