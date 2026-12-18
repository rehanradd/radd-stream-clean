package com.raddstream.app.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * PiP mode as snapshot-observable state. MainActivity's
 * onPictureInPictureModeChanged is the ONLY writer (expand/enter
 * callback); PlayerScreen collects it instead of polling
 * Activity.isInPictureInPictureMode, which is not snapshot state and
 * left chrome frozen after expanding PiP.
 */
object PipModeState {
    private val _inPip = MutableStateFlow(false)
    val inPip: StateFlow<Boolean> = _inPip.asStateFlow()

    fun onModeChanged(inPip: Boolean) {
        _inPip.value = inPip
    }
}
