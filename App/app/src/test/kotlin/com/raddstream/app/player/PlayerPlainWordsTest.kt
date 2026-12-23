package com.raddstream.app.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Dev-cleanup (Nov 2026): the player's failure and status copy is fixed plain
 * words — no raw exception text, no rank numbers, no internal vocabulary.
 * These strings are the contract: if the wording changes, change the test
 * with it, deliberately.
 *
 * The context is a deferred getter, not a field initializer: the two older
 * Robolectric tests in this repo (PlayerMockupTest, PlayerReviewFixesTest)
 * do the same — an ApplicationProvider call at class-instantiation time runs
 * before the sandbox is ready. E1's sentence is not here: it is a ViewModel
 * literal (PLAYER_SERVICE_UNAVAILABLE_MESSAGE), pinned by
 * PlayerViewModelErrorMessageTest, because the ChromeCopy ratchet requires
 * every player_* resource to be painted from PlayerScreen.kt.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerPlainWordsTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `pip refusal is one fixed line with no exception slot`() {
        val value = context.getString(R.string.player_pip_refused)
        assertEquals("Picture-in-picture isn't available right now.", value)
        assertFalse(value.contains("%1\$s"))
    }

    @Test
    fun `embed failures are fixed sentences with no raw text slot`() {
        assertEquals(
            "Couldn't open. Try another version.",
            context.getString(R.string.embed_load_failed_unknown),
        )
        assertEquals(
            "Can't open here. Try another version.",
            context.getString(R.string.embed_blocked_scheme),
        )
        assertFalse(context.getString(R.string.embed_load_failed_unknown).contains("%1\$s"))
        assertFalse(context.getString(R.string.embed_blocked_scheme).contains("%1\$s"))
    }

    @Test
    fun `the sheet and rows speak versions, not sources or candidates`() {
        assertEquals("Switch version", context.getString(R.string.player_prints_title))
        assertEquals("Retry this version", context.getString(R.string.player_retry_row))
    }

    @Test
    fun `the raw-error and give-up card strings are gone`() {
        // No-card player: all-fail is the inline Retry + Change quality
        // row only, so the give-up/offline card vocabulary stays deleted.
        val resources = context.resources
        listOf(
            "player_tag_expiring", "embed_load_failed",
            "player_start_giveup_message", "player_giveup_expired",
            "player_giveup_download_only", "player_giveup_no_candidate",
            "player_giveup_timeout", "player_giveup_gate_refused",
            "player_giveup_rate_limited", "player_giveup_stalled",
            "player_offline_title", "player_offline_body",
        ).forEach { name ->
            assertEquals(name, 0, resources.getIdentifier(name, "string", context.packageName))
        }
    }
}
