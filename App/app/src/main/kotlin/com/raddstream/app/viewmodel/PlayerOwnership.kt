package com.raddstream.app.viewmodel

import java.util.concurrent.atomic.AtomicInteger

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

    /** A fresh identity for one PlayerViewModel; never 0 ("no owner"). */
    fun newOwnerId(): Int = nextId.incrementAndGet()

    fun claim(ownerId: Int) {
        if (ownerId != 0) activeId.set(ownerId)
    }

    fun isActive(ownerId: Int): Boolean = ownerId != 0 && activeId.get() == ownerId

    fun release(ownerId: Int) {
        activeId.compareAndSet(ownerId, 0)
    }
}
