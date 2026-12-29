package com.raddstream.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

// 1-22 (Dec 2026): same guard as the settings store — a torn resume
// file resets to "no resume" instead of throwing. This store is only
// read when a local file opens (never at launch), but a hard kill at
// player exit can tear it the same way, and a throw here would kill the
// playback that just opened. No migration, no schema change.
private val Context.localResumeDataStore by preferencesDataStore(
    name = "local_resume_positions",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** How many local files keep a resume position before the oldest ones are pruned. */
const val MAX_LOCAL_RESUMES = 100

/**
 * A kept copy plays through a loopback proxy whose port is ephemeral —
 * keying resume by the full URL lost the position every process restart.
 * Loopback URLs normalise to their path (the file name); every other
 * URI keys as itself.
 */
fun normalizeLocalResumeUri(uri: String): String {
    val parsed = runCatching { java.net.URI(uri) }.getOrNull() ?: return uri
    val host = parsed.host?.lowercase().orEmpty()
    val loopback = host == "localhost" || host == "::1" ||
        host.matches(Regex("""127\.\d{1,3}\.\d{1,3}\.\d{1,3}"""))
    return if (loopback && !parsed.path.isNullOrBlank()) "loopback:${parsed.path}" else uri
}

/** A local file's resume is keyed by the URI's hash, never by the URI itself. */
fun localResumeKey(uri: String): String = "local_resume_" + sha256Hex(normalizeLocalResumeUri(uri))

/**
 * Same URI, different work/episode identity must not inherit a resume.
 * A scoped identity is hashed with the URI; unscoped keeps the legacy key.
 */
fun scopedLocalResumeKey(uri: String, identity: String?): String =
    if (identity.isNullOrBlank()) localResumeKey(uri) else localResumeKey("$uri|$identity")

/** Lowercase hex SHA-256, the same digest shape the rest of the app hashes with. */
fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    // A byte is signed: mask before formatting, or 0xAB prints as "ffffffab".
    return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}

/** A stored resume position: `"<positionMs>|<updatedAtMs>"`. */
fun formatLocalResume(positionMs: Long, updatedAtMs: Long): String = "$positionMs|$updatedAtMs"

/** The stored position, or null when the value is missing or malformed. */
fun parseLocalResume(value: String?): Long? {
    val position = value?.substringBefore('|')?.toLongOrNull() ?: return null
    return position.takeIf { it > 0 }
}

/** The stored write time, or null when the value is missing or malformed. */
fun parseLocalResumeUpdatedAt(value: String?): Long? =
    value?.substringAfter('|', "")?.toLongOrNull()

/**
 * One stored local resume as a latest-event pair: the position and
 * when it was written. Resume choice between this device and the
 * sync account must compare write times, not positions -- a later
 * rewind writes a smaller position and still wins.
 */
data class LocalResumeEvent(val positionMs: Long, val updatedAtMs: Long)

/**
 * The stored event, or null when either half is missing or
 * malformed. Position 0 IS an event: a restart or finish
 * tombstone that must overrule an older further position in
 * latest-event choice. parseLocalResume still returns null
 * for it, so position-only readers seed nothing.
 */
fun parseLocalResumeEvent(value: String?): LocalResumeEvent? {
    val position = value?.substringBefore('|')?.toLongOrNull()
        ?.takeIf { it >= 0L } ?: return null
    val updatedAt = parseLocalResumeUpdatedAt(value)?.takeIf { it > 0L } ?: return null
    return LocalResumeEvent(position, updatedAt)
}

/**
 * May a write stamped [incomingUpdatedAtMs] replace the stored
 * value? Only when it is at least as new: an out-of-order write
 * (a slow save from an earlier pause landing after a newer one)
 * must not move the resume back to a stale event. A stored value
 * with no readable write time proves nothing and always yields.
 * Pure.
 */
fun localResumeWriteWins(storedValue: String?, incomingUpdatedAtMs: Long): Boolean {
    val storedUpdatedAt = parseLocalResumeUpdatedAt(storedValue) ?: return true
    return incomingUpdatedAtMs >= storedUpdatedAt
}

/**
 * A resume key belongs to a local file when it addresses the device, not
 * the server — including a kept copy's loopback proxy URL, which the
 * content/file-only test silently excluded from local resume entirely.
 */
fun isLocalResumeUri(key: String): Boolean =
    key.startsWith("content://") || key.startsWith("file://") ||
        normalizeLocalResumeUri(key).startsWith("loopback:")

/**
 * Which stored entries to drop so only the [keep] newest (by write time)
 * survive. Entries with no readable write time count as the oldest. Pure, so
 * the pruning rule is pinned by a JVM test.
 */
fun localResumeKeysToPrune(entries: Map<String, String>, keep: Int = MAX_LOCAL_RESUMES): Set<String> {
    if (entries.size <= keep) return emptySet()
    return entries.entries
        .sortedBy { parseLocalResumeUpdatedAt(it.value) ?: 0L }
        .take(entries.size - keep)
        .map { it.key }
        .toSet()
}

/**
 * Where a local file stopped playing, so a video opened from the phone
 * resumes after the app restarts. The player's in-memory map dies with the
 * process, and a local file has no work ref for Room or the sync account to
 * hang a position on — so local URIs get their own small DataStore, one
 * string per file, keyed by the URI's hash.
 *
 * The write rule mirrors [PlayerViewModel.rememberResume] exactly: only a
 * real middle counts (past 5 s, before the end); a finished or barely-started
 * file clears its entry instead of storing a useless 0.
 */
@Singleton
class LocalResumeRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore: DataStore<Preferences> = context.localResumeDataStore

    suspend fun positionFor(uri: String, identity: String? = null): Long? {
        val preferences = dataStore.safeData().first()
        return parseLocalResume(preferences[stringPreferencesKey(scopedLocalResumeKey(uri, identity))])
    }

    /** The stored event with its write time, for latest-event resume choice. */
    suspend fun eventFor(uri: String, identity: String? = null): LocalResumeEvent? {
        val preferences = dataStore.safeData().first()
        return parseLocalResumeEvent(
            preferences[stringPreferencesKey(scopedLocalResumeKey(uri, identity))],
        )
    }

    suspend fun savePosition(
        uri: String,
        positionMs: Long,
        durationMs: Long,
        identity: String? = null,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (durationMs <= 0) return
        dataStore.edit { preferences ->
            val key = stringPreferencesKey(scopedLocalResumeKey(uri, identity))
            // Latest event wins: a stale write (stamped before the
            // stored event) neither replaces it nor clears it.
            if (!localResumeWriteWins(preferences[key], updatedAtMs)) {
                return@edit
            }
            // End guard: within the last 10s is finished, not a
            // resume point. Finished and barely-started write a
            // position-0 tombstone instead of deleting: deletion
            // let an older synced or history position resurrect
            // in latest-event choice.
            val storedPosition = if (positionMs > 0 &&
                positionMs < durationMs - 10_000L
            ) positionMs else 0L
            preferences[key] = formatLocalResume(storedPosition, updatedAtMs)
            // asMap() keys are Key<*>: name them before pruning, which is keyed by name.
            val stored = preferences.asMap()
                .filterKeys { it.name.startsWith("local_resume_") }
                .entries
                .associate { it.key.name to (it.value as? String).orEmpty() }
            for (stale in localResumeKeysToPrune(stored)) {
                preferences.remove(stringPreferencesKey(stale))
            }
        }
    }

    suspend fun removePosition(
        uri: String,
        identity: String? = null,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        dataStore.edit { preferences ->
            val key = stringPreferencesKey(scopedLocalResumeKey(uri, identity))
            // Restart tombstone, latest-event guarded like any
            // write: a stale remove must not erase a newer
            // position, and the tombstone must beat older rows.
            if (localResumeWriteWins(preferences[key], updatedAtMs)) {
                preferences[key] = formatLocalResume(0L, updatedAtMs)
            }
        }
    }

    /** One-time identity purge: drop every stored local resume clock. */
    suspend fun clearAllPositions() {
        dataStore.edit { preferences ->
            preferences.asMap().keys
                .filter { it.name.startsWith("local_resume_") }
                .forEach { preferences.remove(stringPreferencesKey(it.name)) }
        }
    }
}
