package com.raddstream.app.player

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.raddstream.app.data.cache.HlsKeepDriveOutcome
import com.raddstream.app.data.cache.hlsKeepFailureOutcome
import com.raddstream.app.data.downloads.DownloadHttpException
import com.raddstream.app.data.downloads.DownloadService
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Diagnostic classification batch (27 Dec 2026): wrapped HTTP
 * refusals must classify by the status that actually arrived, on
 * every surface, with log lines that carry class/http only.
 * Owned/example fixtures only.
 */
@RunWith(RobolectricTestRunner::class)
class DiagnosticClassification20261227Test {

    private fun httpRefusal(status: Int): HttpDataSource.InvalidResponseCodeException =
        HttpDataSource.InvalidResponseCodeException(
            status, null, null, emptyMap(),
            DataSpec(Uri.parse("https://example.invalid/file")),
            ByteArray(0),
        )

    @Test
    fun httpStatusWalksWrappedCausesAndSelf() {
        assertEquals(403, PlaybackErrorClass.httpStatusOf(httpRefusal(403)))
        assertEquals(
            404,
            PlaybackErrorClass.httpStatusOf(
                IOException("wrap", IOException("wrap2", httpRefusal(404))),
            ),
        )
        assertEquals(0, PlaybackErrorClass.httpStatusOf(IOException("plain")))
        assertEquals(0, PlaybackErrorClass.httpStatusOf(null as Throwable?))
    }

    @Test
    fun hlsKeepOutcomeNamesGateDeadRateLimitAndServerError() {
        assertEquals(
            HlsKeepDriveOutcome.Gated,
            hlsKeepFailureOutcome(GATE_REFUSED_HTTP_STATUS, 0L),
        )
        assertEquals(HlsKeepDriveOutcome.SourceDead, hlsKeepFailureOutcome(403, 10L))
        assertEquals(HlsKeepDriveOutcome.SourceDead, hlsKeepFailureOutcome(410, 0L))
        assertEquals(
            HlsKeepDriveOutcome.Failed("hls_rate_limited"),
            hlsKeepFailureOutcome(429, 0L),
        )
        assertEquals(
            HlsKeepDriveOutcome.Failed("hls_http_5xx"),
            hlsKeepFailureOutcome(503, 0L),
        )
        assertEquals(
            HlsKeepDriveOutcome.Failed("hls_failed"),
            hlsKeepFailureOutcome(0, 0L),
        )
    }

    @Test
    fun downloadDiagnosticLineIsKindHttpCauseOnly() {
        val refused = DownloadService.downloadFailureDiagnosticLine(
            DownloadHttpException(403),
        )
        assertEquals("kind=host_refused http=403 cause=DownloadHttpException", refused)
        val wrapped = DownloadService.downloadFailureDiagnosticLine(
            IOException("https://secret.invalid/file", httpRefusal(429)),
        )
        assertEquals("kind=transfer_failed http=429 cause=IOException", wrapped)
        assertFalse(wrapped.contains("secret"))
    }
}
