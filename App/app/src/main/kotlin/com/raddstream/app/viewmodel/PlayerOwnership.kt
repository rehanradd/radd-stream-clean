package com.raddstream.app.viewmodel

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One shared player (the PlaybackService ExoPlayer behind every
 * MediaController), so exactly one [PlayerViewModel] may drive it at
 * a time.
 *
 * Stacked Detail entries each keep their own PlayerViewModel in their
 * back-stack entry, and every one of those ViewModels stays alive
 * while it sits under the top screen: its 200 ms ticker, sleep timer,
 * store/settings collectors and controller listener all kept running
 * against the one shared player, fighting the title actually on
 * screen (sleep pause, autoplay-next, stall recovery, track picks,
 * binge prefetch, resume writes).
 *
 * The rule: the most recently claimed ViewModel is the owner; every
 * other live PlayerViewModel is a bystander whose shared-player side
 * effects are skipped until it claims again. A ViewModel claims when
 * it is created for a play, when its screen becomes the top screen
 * again (returning to a stacked Detail / the standalone player), and
 * when a play starts through it. Releasing only clears ownership if
 * the releaser still holds it, so a stacked entry being cleared can
 * never silence the title on screen.
 */
internal object PlayerOwnership {
    private val nextId = AtomicInteger(0)
    private val activeId = AtomicInteger(0)

    /**
     * Which ViewModel loaded the media the shared player currently
     * holds — a different fact from [activeId]. Returning to a
     * stacked Detail re-claims control ownership, but the shared
     * player's surface still shows the title the stacked entry
     * above it loaded; binding that surface under the returned
     * Detail painted the other title's video (with this title's
     * chrome) until Play was pressed again. Only a load starting
     * through a ViewModel ([claimMedia]) makes it the media owner,
     * so a Detail shows its player surface only while it is.
     */
    private val _mediaOwnerId = MutableStateFlow(0)
    val mediaOwnerId: StateFlow<Int> = _mediaOwnerId.asStateFlow()

    /** A fresh identity for one PlayerViewModel; never 0 ("no owner"). */
    fun newOwnerId(): Int = nextId.incrementAndGet()

    fun claim(ownerId: Int) {
        if (ownerId != 0) activeId.set(ownerId)
    }

    fun isActive(ownerId: Int): Boolean = ownerId != 0 && activeId.get() == ownerId

    /** A load is starting through [ownerId]: the shared media is its title from here. */
    fun claimMedia(ownerId: Int) {
        if (ownerId != 0) _mediaOwnerId.value = ownerId
    }

    fun isMediaOwner(ownerId: Int): Boolean = ownerId != 0 && _mediaOwnerId.value == ownerId

    fun release(ownerId: Int) {
        activeId.compareAndSet(ownerId, 0)
        // A cleared media owner no longer holds the surface: the
        // next Detail back must not bind its (stopped) frame.
        _mediaOwnerId.compareAndSet(ownerId, 0)
    }
}
