package com.raddstream.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.followedPeopleDataStore by preferencesDataStore(
    name = "followed_people",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Heart/follow for a person, kept on this phone only. There is no
 * account follow backend, so nothing here claims a server follow or
 * notifications — it is the viewer's own saved-people list, the same
 * honest shape as the local series follow.
 */
@Singleton
class FollowedPeopleStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val key = stringSetPreferencesKey("followed_people_names")

    fun isFollowed(name: String): Flow<Boolean> =
        context.followedPeopleDataStore.safeData().map { name.trim().lowercase() in it[key].orEmpty() }

    suspend fun toggle(name: String): Boolean {
        val k = name.trim().lowercase()
        if (k.isEmpty()) return false
        var now = false
        context.followedPeopleDataStore.edit { prefs ->
            val cur = prefs[key].orEmpty().toMutableSet()
            now = if (k in cur) { cur.remove(k); false } else { cur.add(k); true }
            prefs[key] = cur
        }
        return now
    }
}
