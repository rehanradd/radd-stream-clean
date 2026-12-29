package com.raddstream.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

/**
 * Crash safety: every preferences read goes through here. The
 * corruption handler already resets a torn file, but a plain
 * IOException (disk full, unreadable file) still throws into
 * whoever collects the flow and can crash the screen that only
 * wanted a setting. An unreadable store reads as empty
 * preferences (every caller already has a default); any other
 * failure still throws so real bugs stay visible.
 */
fun DataStore<Preferences>.safeData(): Flow<Preferences> =
    data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }
