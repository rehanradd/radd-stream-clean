package com.raddstream.app.viewmodel

import com.raddstream.app.data.downloads.DeviceDownload
import com.raddstream.app.data.downloads.DeviceDownloadState
import com.raddstream.app.data.downloads.DownloadScope
import com.raddstream.app.data.downloads.DownloadedLocalQuery
import com.raddstream.app.data.downloads.DownloadedLocalResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 31 Dec 2026 device flaw (2a559a7, Morbius/Avengers; every run
 * since 0544): Detail pill reset to plain "Download" at
 * completion while Downloads said Ready offline. Wrong: a
 * synthetic local stand-in ref (`local-post:N`) vetoed the
 * landed row's identity match against the server workRef, and
 * the only handle tying a substituted landed row to Detail was
 * deleted with the completion banner. Right: stand-in refs
 * decode to the id they encode, and a READY row answers the
 * pill by decoded scope or by the session handle Detail kept.
 * Pure; no ViewModel/device.
 */
class DetailDownloadButtonCompletion20261231Test {

    private fun readyRow(
        handle: String = "substituted-handle",
        scope: DownloadScope,
        coverageJson: String? = null,
    ) = DeviceDownload(
        id = "1", title = "Morbius", printLabel = "480p",
        state = DeviceDownloadState.READY,
        bytesDownloaded = 357_000_000L, bytesTotal = 357_000_000L,
        localUri = "content://downloads/1", handle = handle,
        mimeType = "video/mp4", fileName = "morbius.mp4",
        band = "480p", scope = scope, coverageJson = coverageJson,
    )

    @Test fun standInRefDoesNotVetoServerRefLabelMatch() {
        // Row saved under the stand-in; Detail now carries the
        // server ref. Same postId — the label must say Downloaded.
        val row = readyRow(
            scope = DownloadScope(postId = 42, workRef = "local-post:42", localOnly = true),
        )
        val hit = DownloadedLocalResolver.resolveForDetail(
            listOf(row),
            DownloadedLocalQuery(
                postId = 42, workRef = "server-ref-42", title = "Morbius",
                handles = listOf("substituted-handle"),
            ),
        )
        assertEquals("1", hit?.id)
    }

    @Test fun standInRefAloneDecodesToPostId() {
        // Row identity is ONLY the stand-in (postId never stamped).
        val row = readyRow(scope = DownloadScope(workRef = "local-post:42", localOnly = true))
        val hit = DownloadedLocalResolver.resolveForDetail(
            listOf(row),
            DownloadedLocalQuery(postId = 42, workRef = "server-ref-42", title = "Morbius"),
        )
        assertEquals("1", hit?.id)
        // A different title's stand-in still never answers.
        assertNull(
            DownloadedLocalResolver.resolveForDetail(
                listOf(readyRow(scope = DownloadScope(workRef = "local-post:99", localOnly = true))),
                DownloadedLocalQuery(postId = 42, workRef = "server-ref-42", title = "Morbius"),
            ),
        )
    }

    @Test fun readyRowAnswersPillByDecodedScopeWithoutBannerHandle() {
        // Re-entry / after banner dismiss: no session handle, the
        // substituted handle is in neither layout nor prepare —
        // decoded scope alone must paint Downloaded.
        val active = activeDownloadForTitle(
            listOf(readyRow(scope = DownloadScope(workRef = "local-post:42", localOnly = true))),
            handles = emptySet(),
            scope = DownloadScope(postId = 42, workRef = "server-ref-42"),
            title = "Morbius",
        )
        assertEquals(DeviceDownloadState.READY, active?.state)
        assertEquals("Downloaded", active?.let(::downloadMorphTextFor))
        assertEquals("content://downloads/1", active?.localUri)
    }

    @Test fun readyRowAnswersPillBySessionHandleAfterBannerDismiss() {
        // The handle Detail kept for the session (banner gone,
        // scope unknown) still ties the landed row to the pill.
        val active = activeDownloadForTitle(
            listOf(readyRow(scope = DownloadScope())),
            handles = setOf("substituted-handle"),
            scope = DownloadScope(postId = 42, workRef = "server-ref-42"),
            title = "Morbius",
        )
        assertEquals(DeviceDownloadState.READY, active?.state)
        assertEquals("Downloaded", active?.let(::downloadMorphTextFor))
    }

    @Test fun otherTitleReadyRowStillNeverAnswers() {
        // Known different identity + no session handle: plain
        // Download is correct — never another title's file.
        assertNull(
            activeDownloadForTitle(
                listOf(
                    readyRow(
                        handle = "other-handle",
                        scope = DownloadScope(postId = 99, workRef = "server-ref-99"),
                    ),
                ),
                handles = emptySet(),
                scope = DownloadScope(postId = 42, workRef = "server-ref-42"),
                title = "Morbius",
            ),
        )
    }

    // Morbius code5366 (31 Dec 2026, after 7fbe726): pill plain
    // "Download" at/after completion, Downloads Ready offline.
    // A movie print's coverage is whole_work, which Detail stamps
    // as coverageJson; both READY guards then vetoed the row as a
    // "packed episode file". Whole work = one movie file: it must
    // answer the pill and the label; a real episode pack must not.
    private val wholeWorkJson =
        "{\"type\":\"whole_work\",\"season\":0,\"ordinal\":0," +
            "\"needs_offset_calibration\":true," +
            "\"first_episode\":0,\"last_episode\":0,\"episodes\":[]}"
    private val seasonPackJson =
        "{\"type\":\"season_pack\",\"season\":1,\"ordinal\":1," +
            "\"needs_offset_calibration\":true," +
            "\"first_episode\":1,\"last_episode\":8,\"episodes\":[]}"

    @Test fun wholeWorkMovieRowAnswersPillAndLabel() {
        val row = readyRow(
            scope = DownloadScope(postId = 42, workRef = "server-ref-42", workType = "movie"),
            coverageJson = wholeWorkJson,
        )
        val active = activeDownloadForTitle(
            listOf(row), handles = emptySet(),
            scope = DownloadScope(postId = 42, workRef = "server-ref-42"),
            title = "Morbius",
        )
        assertEquals(DeviceDownloadState.READY, active?.state)
        assertEquals("Downloaded", active?.let(::downloadMorphTextFor))
        assertEquals(
            "1",
            DownloadedLocalResolver.resolveForDetail(
                listOf(row),
                DownloadedLocalQuery(
                    postId = 42, workRef = "server-ref-42", title = "Morbius",
                ),
            )?.id,
        )
    }

    @Test fun seasonPackRowStillNeverAnswersMovieScope() {
        val row = readyRow(
            scope = DownloadScope(postId = 42, workRef = "server-ref-42"),
            coverageJson = seasonPackJson,
        )
        assertNull(
            activeDownloadForTitle(
                listOf(row), handles = emptySet(),
                scope = DownloadScope(postId = 42, workRef = "server-ref-42"),
                title = "Morbius",
            ),
        )
        assertNull(
            DownloadedLocalResolver.resolveForDetail(
                listOf(row),
                DownloadedLocalQuery(
                    postId = 42, workRef = "server-ref-42", title = "Morbius",
                ),
            ),
        )
    }
}
