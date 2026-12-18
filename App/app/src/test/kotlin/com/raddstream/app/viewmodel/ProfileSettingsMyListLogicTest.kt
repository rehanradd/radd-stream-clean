package com.raddstream.app.viewmodel

import com.raddstream.app.data.cache.CacheTaskEntity
import com.raddstream.app.data.cache.CacheTaskState
import com.raddstream.app.data.local.FavoritePost
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.screens.accountLabelFieldValue
import com.raddstream.app.ui.screens.formatAccountDay
import com.raddstream.app.ui.screens.settingsQueryMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Profile/settings/MyList logic lane (13 Dec 2026): the pure halves of
 * the sign-out, persistence and undo fixes, pinned without a device.
 */
class ProfileSettingsMyListLogicTest {

    @Test
    fun `sign-out clears account facts and keeps device-local state`() {
        val before = AccountOverviewUiState(
            isLoading = true,
            signedIn = true,
            loadError = "stale",
            isVip = true,
            vipUntil = 123.0,
            createdAt = 100.0,
            lastSeenAt = 200.0,
            accountLabel = "Mum's phone",
            paywallVisible = false,
            myList = listOf(Post(id = 7, title = "Kept")),
            downloadsCount = 3,
            historyCount = 4,
            watchedMs = 5_000L,
        )
        val after = before.signedOutState()
        assertFalse(after.signedIn)
        assertFalse(after.isLoading)
        assertNull(after.loadError)
        assertFalse(after.isVip)
        assertEquals(0.0, after.vipUntil, 0.0)
        assertNull(after.createdAt)
        assertNull(after.lastSeenAt)
        // The regression: defaults used to zero these and resurrect the
        // VIP row (paywallVisible default true) while the gate was OFF.
        assertFalse(after.paywallVisible)
        assertEquals(listOf(7), after.myList.map { it.id })
        assertEquals(3, after.downloadsCount)
        assertEquals(4, after.historyCount)
        assertEquals(5_000L, after.watchedMs)
    }

    @Test
    fun `label field can be deleted back to empty`() {
        val stored = AccountUiState(accountLabel = "Mum's phone")
        assertEquals("Mum's phone", accountLabelFieldValue(stored))
        val cleared = stored.copy(labelInput = "", labelInputTouched = true)
        assertEquals("", accountLabelFieldValue(cleared))
        val editing = stored.copy(labelInput = "Dad", labelInputTouched = true)
        assertEquals("Dad", accountLabelFieldValue(editing))
    }

    @Test
    fun `effective server url is the saved one, not the draft`() {
        val fake = SettingsUiState(serverUrl = "https://example.com")
        assertEquals("https://example.com", fake.effectiveServerUrl)
        val editing = fake.copy(
            serverUrl = "https://typed-but-unsaved.example.com",
            savedServerUrl = "https://example.com",
        )
        assertEquals("https://example.com", editing.effectiveServerUrl)
    }

    @Test
    fun `settings search tolerates repeated whitespace`() {
        assertTrue(settingsQueryMatches("data  saver", "Playback", "data saver"))
        assertTrue(settingsQueryMatches("data\tsaver", "Playback", "data saver"))
        assertFalse(settingsQueryMatches("data saver", "Playback", "image quality"))
    }

    @Test
    fun `account dates reject non-finite values`() {
        assertEquals("", formatAccountDay(Double.NaN))
        assertEquals("", formatAccountDay(Double.POSITIVE_INFINITY))
        assertEquals("", formatAccountDay(0.0))
        assertTrue(formatAccountDay(1_700_000_000.0).isNotEmpty())
    }

    @Test
    fun `undo stack tracks notice ids and duplicate rows`() {
        val stack = MyListUndoStack()
        fun removed(id: Int, noticeId: Long) = RemovedFavorite(
            row = FavoritePost(id = id, title = "Dune", cleanTitle = "Dune", addedAt = 1L),
            title = "Dune",
            noticeId = noticeId,
        )
        stack.push(removed(1, noticeId = 10L))
        stack.push(removed(2, noticeId = 11L))
        // Same title, different notice: the snackbar key must differ.
        assertEquals(11L, stack.topNoticeId)
        assertTrue(stack.contains(1))
        assertTrue(stack.contains(2))
        assertFalse(stack.contains(3))
        stack.pop()
        assertEquals(10L, stack.topNoticeId)
    }

    @Test
    fun `downloaded badge ids never wrap past Int range`() {
        fun task(releaseId: Long) = CacheTaskEntity(
            sourceKey = "k$releaseId",
            releaseId = releaseId,
            linkKind = "stream",
            currentUrl = "https://example.com/x",
            state = CacheTaskState.COMPLETED.name,
        )
        val ids = downloadedPostIdsFor(
            listOf(task(42L), task(Int.MAX_VALUE.toLong() + 42L), task(0L), task(-5L)),
        )
        assertEquals(setOf(42), ids)
    }

    @Test
    fun `my list sort ties are deterministic`() {
        fun fav(id: Int, title: String, addedAt: Long) =
            FavoritePost(id = id, title = title, cleanTitle = title, addedAt = addedAt)
        val rows = listOf(fav(1, "Dune", 100L), fav(2, "Dune", 100L), fav(3, "Alien", 100L))
        assertEquals(listOf(3, 2, 1), sortMyList(rows, ListSort.RECENT, emptySet()).map { it.id })
        assertEquals(listOf(3, 2, 1), sortMyList(rows, ListSort.TITLE, emptySet()).map { it.id })
    }

    @Test
    fun `starter shelf dedupes the same work`() {
        fun post(id: Int, workRef: String?) = Post(
            id = id,
            title = "T$id",
            posterUrl = "https://example.com/$id.jpg",
            workRef = workRef,
        )
        val shelf = starterShelf(
            listOf(post(1, "w1"), post(2, "w1"), post(3, "w3"), post(4, "w4")),
        )
        assertEquals(listOf(1, 3, 4), shelf.map { it.id })
    }
}
