package com.raddstream.app.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Owner 28 Dec 2026: Cast / TV casting removed from the app.
 *
 * This stub keeps the exact surface [PlaybackService] already calls,
 * with honest no-session answers: no CastPlayer is ever built, no
 * session is ever available, every transfer gate refuses NO_SESSION,
 * and the local ExoPlayer is always the session player. The Cast
 * SDKs (play-services-cast, media3-cast, mediarouter), the manifest
 * OPTIONS_PROVIDER entry and the route-picker button are gone.
 * [CastTransfer] pure rules stay: they carry no SDK and their tests
 * still pin the refusal/resume truth.
 */
class CastTransferManager(
    context: Context,
    localPlayer: Player,
    private val onSessionAvailable: () -> Unit,
    private val onSessionUnavailable: () -> Unit,
) {
    @Suppress("unused")
    private val appContext = context.applicationContext

    @Suppress("unused")
    private val local = localPlayer

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting.asStateFlow()

    private val _deviceName = MutableStateFlow<String?>(null)
    val deviceName: StateFlow<String?> = _deviceName.asStateFlow()

    /** No CastPlayer exists; the service uses its local player. */
    var castPlayer: Player? = null
        private set

    fun deviceName(): String? = null

    fun isSessionAvailable(): Boolean = false

    fun transferToCast(item: MediaItem, positionMs: Long, playWhenReady: Boolean) = Unit

    fun remotePositionMs(): Long = 0L

    fun rebuild(local: Player): Player? = null

    fun release() = Unit

    fun endSession() = Unit
}

/**
 * Owner 28 Dec 2026: Cast removed. Availability is honestly always
 * false, so every cast gate in the ViewModels stays closed and no
 * cast button is ever offered.
 */
class CastAvailabilityTracker(context: Context) {
    @Suppress("unused")
    private val appContext = context.applicationContext

    val initialised: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    val devicesAvailable: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
}
