package com.raddstream.app.ui.screens

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * 3856/3872: the search field's own text state — the field is the ONLY
 * writer while the viewer types.
 *
 * Root cause of the fast-typing collapse (Signal→Si, Bandaa→Ba,
 * Criminal→C, repeated builds): every keystroke synchronously
 * round-tripped through the ViewModel StateFlow (`onValueChange` →
 * `onQueryChanged` → whole-screen recomposition + local/server search
 * scheduling), and structural changes around a focused field mid-burst
 * (back button inserting, trailing actions swapping) stranded it at a
 * 1–2 char prefix. 3872: the field now holds a real [TextFieldState]
 * (Material3 1.5 state overload) — there is no value/onValueChange
 * round-trip in the input path at all; the IME writes the state
 * directly and text leaves one-way through a debounced snapshotFlow
 * (query only, never the text). A lagging echo can never reseed it.
 *
 * Rules pinned here, pure so a unit test can drive fast typing with
 * lagging results interleaved:
 * - user edits always win, in order, whatever lands meanwhile;
 * - an external set applies ONLY with a new explicit id (recent tap,
 *   suggestion tap, voice, clear, preset) — a lagging query echo carrying
 *   the current id is ignored, even if it is a shorter prefix;
 * - notification is one-way and deduplicated: [pendingNotification]
 *   yields each typed text once, [flush] forces it on submit/clear.
 */
internal class SearchFieldController(
    initialText: String,
    initialExternalId: Long,
) {
    /** THE single truth — handed straight to the Material3 TextField. */
    val state: TextFieldState = TextFieldState(
        initialText = initialText,
        initialSelection = TextRange(initialText.length),
    )

    /** The field's current text (read-only view for callers/tests). */
    val text: String get() = value.text

    // 3872 device/test proof: M3 state-overload field did not take
    // performTextInput/IME edits in this Compose version, so the
    // field binds to this local TextFieldValue (field-owned, no VM
    // round-trip) and mirrors into TextFieldState for selection.
    var value: TextFieldValue by mutableStateOf(
        TextFieldValue(initialText, selection = TextRange(initialText.length)))
        private set

    private var clearedAwaitingExternal: Boolean = false
    private var editedAfterClear: Boolean = false

    fun onUserEdit(next: TextFieldValue) {
        if (clearedAwaitingExternal && next.text.isNotEmpty()) editedAfterClear = true
        // 3884: no TextFieldState mirror write per keystroke — the
        // extra edit + recomposition dropped letters under fast
        // physical typing (Grey->Gre). Field value is the only truth.
        value = next
    }

    /** The last text handed outward; the field never re-reads it. */
    var lastSent: String = initialText
        private set

    /** Id of the last explicit external set applied (or the seed's id). */
    var appliedExternalId: Long = initialExternalId
        private set

    /** A user edit (physical or on-screen — same path). Never notifies. */
    fun onUserEdit(next: String) =
        onUserEdit(TextFieldValue(next, selection = TextRange(next.length)))

    /**
     * An explicit external set. Returns true when it applied. Same-id
     * calls are lagging echoes of the viewer's own typing (or of the
     * seed) and are ignored by construction.
     */
    fun applyExternal(externalId: Long, text: String): Boolean {
        if (externalId == appliedExternalId) return false
        appliedExternalId = externalId
        // APK4510: clear, then type at once — the lagging blank epoch
        // used to wipe the new text. Keep it; debounce still sends it
        // (lastSent stays blank from clearLocal).
        if (text.isEmpty() && clearedAwaitingExternal && editedAfterClear) {
            clearedAwaitingExternal = false
            editedAfterClear = false
            return false
        }
        clearedAwaitingExternal = false
        editedAfterClear = false
        value = TextFieldValue(text, selection = TextRange(text.length))
        lastSent = text
        return true
    }

    /** The clear ×: local first, so the field empties this frame. */
    fun clearLocal() {
        value = TextFieldValue("")
        lastSent = ""
        clearedAwaitingExternal = true
        editedAfterClear = false
    }

    /**
     * The typed text still owed to the ViewModel, or null when it already
     * has it. Marks it sent — each text is notified exactly once.
     */
    fun pendingNotification(): String? {
        val current = text
        if (current == lastSent) return null
        lastSent = current
        return current
    }

    /** Submit: whatever is in the field is the query, notified at once. */
    fun flush(): String? = pendingNotification()
}
