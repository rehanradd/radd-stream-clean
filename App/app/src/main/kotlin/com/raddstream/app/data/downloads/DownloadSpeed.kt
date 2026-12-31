package com.raddstream.app.data.downloads

import com.raddstream.app.data.cache.KeepIdentity
import java.util.Locale

/**
 * App-design audit (2026-11-12, issue #12): a download that feels alive
 * shows % + MB + speed + ETA. The estimate is pure — a rolling average
 * over the last few progress samples — so the Downloads row and the
 * notification can never disagree about it, and so it is unit-testable
 * without a network.
 *
 * Samples are (bytes downloaded, monotonic clock ms), oldest first.
 * Fewer than two samples, or no forward movement, means "calculating":
 * speed 0 and no ETA, never a guessed number.
 */
object DownloadSpeed {

    /** Rolling speed in bytes/second over [samples], or 0 while calculating. */
    fun estimateBytesPerSec(samples: List<Pair<Long, Long>>): Long {
        // Drop out-of-order / restarted samples: bytes and clock
        // must both move forward for a sample to mean anything.
        val clean = ArrayList<Pair<Long, Long>>()
        for (sample in samples) {
            val prev = clean.lastOrNull()
            when {
                prev == null -> clean += sample
                // 3956: bytes went backwards (an HLS segment retry
                // drops its in-flight count, a restart zeroes the
                // row). The old code dropped every later sample until
                // bytes passed the stale high anchor, so speed/ETA
                // read 0/calculating long after real movement
                // resumed. A backwards step is a new baseline.
                sample.first < prev.first && sample.second > prev.second -> {
                    clean.clear()
                    clean += sample
                }
                sample.second > prev.second -> clean += sample
            }
        }
        if (clean.size < 2) return 0L
        val samples = clean
        // 3843: last 15 s window (segment ticks are bursty); keep at
        // least the two newest samples so a slow host still rates.
        val last = samples.last()
        val window = samples.filter { last.second - it.second <= 15_000L }
            .takeIf { it.size >= 2 } ?: samples.takeLast(2)
        // 3849 estimate swung: segment bursts made first->last rate jump
        // tick to tick. Median per-interval rate is stable under bursts.
        val rates = window.zipWithNext { a, b ->
            val db = b.first - a.first; val dm = b.second - a.second
            if (db > 0 && dm >= 250L) db * 1000L / dm else null
        }.filterNotNull().sorted()
        if (rates.isNotEmpty()) {
            val median = rates[rates.size / 2]
            // Sanity: idle ticks carry no rate, so a jump after a
            // long stall read as a huge speed. The whole-window
            // average includes the idle time; the honest rate is
            // never above it (burst median still wins when lower).
            val spanMs = last.second - window.first().second
            val moved = last.first - window.first().first
            if (spanMs >= 1_000L && moved > 0L) {
                val overall = moved * 1000L / spanMs
                if (overall > 0L) return minOf(median, overall)
            }
            return median
        }
        val first = window.first()
        val bytes = last.first - first.first
        val millis = last.second - first.second
        if (bytes <= 0L || millis < 1_000L) return 0L
        return bytes * 1000L / millis
    }

    /** Seconds until [remainingBytes] at [bytesPerSec], or null while calculating. */
    fun etaSeconds(remainingBytes: Long, bytesPerSec: Long): Long? {
        if (remainingBytes <= 0L) return 0L
        if (bytesPerSec <= 0L) return null
        // Ceil: bytes still remain, so ETA is never 0/"almost done"
        // while a whole second (or more) of transfer is left, and
        // 61 s of work never reads as 60.
        val eta = (remainingBytes + bytesPerSec - 1L) / bytesPerSec
        // Sanity: past a week the number is noise, not a plan —
        // hide ETA (speed still shows) instead of "about 900 hr".
        return eta.takeIf { it <= 7L * 24 * 3600 }
    }

    /**
     * Seconds until a download finishes, from its TOTAL — null when the
     * total is unknown or playlist-sized. (3 Dec 2026, inventory 1-21: a
     * playlist-sized total makes the remaining bytes zero from the first
     * tick, so the row read "almost done" at 755 KB. A total that cannot
     * be a title hides the ETA instead of lying about it.) A total of zero
     * or less is unknown, never a finished download. [formatEta] itself
     * is unchanged.
     */
    fun etaSeconds(totalBytes: Long?, downloadedBytes: Long, bytesPerSec: Long): Long? {
        if (totalBytes == null || totalBytes <= 0L || KeepIdentity.isPlaylistSized(totalBytes)) return null
        // Estimate == downloaded before completion is not "almost done".
        if (totalBytes <= downloadedBytes) return null
        return etaSeconds(totalBytes - downloadedBytes, bytesPerSec)
    }

    /** "1.2 MB/s", "850 KB/s", "0 B/s" — the unit the viewer already reads. */
    fun formatSpeed(bytesPerSec: Long): String = when {
        bytesPerSec <= 0L -> "0 B/s"
        bytesPerSec >= 1_000_000L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / 1_000_000.0)
        bytesPerSec >= 1_000L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1_000.0)
        else -> "$bytesPerSec B/s"
    }

    /** "about 4 min left", "about 30 sec left", or null while calculating. */
    fun formatEta(etaSeconds: Long?): String? = when {
        etaSeconds == null -> null
        etaSeconds <= 0L -> "almost done"
        etaSeconds < 60L -> "about $etaSeconds sec left"
        etaSeconds < 3600L -> "about ${(etaSeconds + 59L) / 60L} min left"
        else -> {
            // Ceil to the minute, then say h+m: ceiling straight
            // to the hour read 2 hr 17 min as "3 hr left" on the
            // Downloads row (which strips "about").
            val totalMinutes = (etaSeconds + 59L) / 60L
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            if (minutes == 0L) "about $hours hr left"
            else "about $hours hr $minutes min left"
        }
    }
}
