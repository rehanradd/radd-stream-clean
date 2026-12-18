package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3856 regression: fast physical typing collapsed Signal→Si / Bandaa→Ba /
 * Criminal→C. Simulates a keystroke burst with lagging ViewModel echoes
 * and results landing between keys: the field must keep every character,
 * notify each text once one-way, and only adopt explicit external sets.
 */
class SearchFastTyping3856Test {

    private fun type(controller: SearchFieldController, word: String, externalId: Long) {
        val notified = mutableListOf<String>()
        var typed = ""
        for (ch in word) {
            typed += ch
            // Physical and on-screen typing take this same path.
            controller.onUserEdit(typed)
            // Lagging echo of an earlier prefix + results landing, same
            // epoch: must never reseed/collapse the field.
            assertFalse(controller.applyExternal(externalId, typed.dropLast(1)))
            assertEquals(typed, controller.text)
            controller.pendingNotification()?.let(notified::add)
        }
        assertEquals(word, controller.text)
        assertEquals(word.length, controller.value.selection.start)
        // One-way notification: every prefix exactly once, in order.
        assertEquals(word.indices.map { word.substring(0, it + 1) }, notified)
        assertNull(controller.pendingNotification())
    }

    @Test
    fun fastTypingSurvivesLaggingEchoes() {
        type(SearchFieldController("", 0L), "Signal", 0L)
        type(SearchFieldController("", 7L), "Bandaa", 7L)
        type(SearchFieldController("", 3L), "Criminal", 3L)
        type(SearchFieldController("", 0L), "Poison", 0L)
        type(SearchFieldController("", 0L), "Dragon", 0L)
    }

    @Test
    fun explicitExternalSetsApplyAndTypingResumes() {
        val controller = SearchFieldController("", 0L)
        type(controller, "Signal", 0L)
        // Recent tap: new epoch, applies even to a shorter text.
        assertTrue(controller.applyExternal(1L, "Band"))
        assertEquals("Band", controller.text)
        assertNull(controller.pendingNotification())
        // Typing after the external set is field-owned again; a lagging
        // echo of the recent (same epoch) cannot collapse it.
        controller.onUserEdit("Bandaa")
        assertFalse(controller.applyExternal(1L, "Band"))
        assertEquals("Bandaa", controller.text)
        assertEquals("Bandaa", controller.flush())
        // Clear ×, then explicit clear epoch: both empty, no renotify.
        controller.clearLocal()
        assertEquals("", controller.text)
        assertTrue(controller.applyExternal(2L, ""))
        assertNull(controller.pendingNotification())
    }
}
