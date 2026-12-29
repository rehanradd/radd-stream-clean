package com.raddstream.app

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.raddstream.app.data.safeData
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanFix20261229Test {
    @Test fun unreadableDataStoreReadsEmptyNotCrash() = runBlocking {
        val store = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("disk") }
            override suspend fun updateData(
                transform: suspend (t: Preferences) -> Preferences,
            ): Preferences = transform(emptyPreferences())
        }
        assertEquals(emptyPreferences(), store.safeData().first())
    }

    @Test fun scanGuardsStayPinned() {
        fun src(path: String) = File("src/main/kotlin/com/raddstream/app/$path").readText()
        assertTrue(src("data/downloads/DownloadService.kt").contains("download-fgs-timeout"))
        assertTrue(src("network/PanelKnobs.kt").contains("Regex.escape(Brand.name"))
        assertTrue(src("work/ProbeWorker.kt").contains("CancellationException) throw error"))
        assertTrue(src("data/ServerSettingsRepository.kt").contains("dataStore.safeData()"))
    }
}
