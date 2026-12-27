package com.raddstream.app.data.downloads

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.local.AppDatabase
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.RaddStreamApi
import com.raddstream.app.network.models.StreamResponse
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.sync.SyncAccountRepository
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowStatFs
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED

/**
 * F1 direct door (27 Dec 2026): a pasted owned direct video address
 * downloads as itself — no catalog handle, no server resolve, no
 * redirector rewrite on resume. Before this door the player sent its
 * in-memory `direct-<uuid>` key to the catalog resolve and every
 * paste refused. These tests pin the classify gate, the stable
 * dedupe handle, the row's fields, the privacy rule (the address
 * never becomes title/file name/handle) and every resume guard.
 */
@RunWith(RobolectricTestRunner::class)
class DirectDownloadDoorTest {

    private class FakeApiProvider(
        settingsRepository: ServerSettingsRepository,
    ) : ApiProvider(settingsRepository) {
        val resolveCalls = mutableListOf<String>()
        var baseUrlCalls = 0

        override suspend fun current(): RaddStreamApi {
            @Suppress("UNCHECKED_CAST")
            return Proxy.newProxyInstance(
                javaClass.classLoader,
                arrayOf(RaddStreamApi::class.java),
            ) { _, method, args ->
                val continuation = args!!.last() as Continuation<Any?>
                when (method.name) {
                    "resolveStream" -> {
                        resolveCalls += args[0] as String
                        continuation.resume(StreamResponse(success = false))
                    }
                    else -> continuation.resumeWithException(
                        UnsupportedOperationException("unused in this test: ${method.name}"),
                    )
                }
                COROUTINE_SUSPENDED
            } as RaddStreamApi
        }

        override suspend fun currentBaseUrl(): String {
            baseUrlCalls++
            return "https://catalog.example"
        }
    }

    private lateinit var db: AppDatabase
    private lateinit var provider: FakeApiProvider
    private lateinit var repo: DeviceDownloadsRepository
    private lateinit var app: Application

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        app = ApplicationProvider.getApplicationContext()
        val externalDir = app.getExternalFilesDir(null)?.apply { mkdirs() }
        if (externalDir != null) {
            val bs = ShadowStatFs.BLOCK_SIZE
            val blocks = (4L * 1024 * 1024 * 1024 / bs).toInt()
            ShadowStatFs.registerStats(externalDir.absolutePath, blocks, blocks, blocks)
        }
        val settings = ServerSettingsRepository(context)
        provider = FakeApiProvider(settings)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val syncRepo = SyncAccountRepository(
            provider,
            settings,
            db.favoriteDao(),
            db.unavailableWorkDao(),
            db.syncedProgressDao(),
            CoroutineScope(Dispatchers.Unconfined),
        )
        repo = DeviceDownloadsRepository(context, provider, syncRepo)
    }

    @After
    fun tearDown() {
        db.close()
        while (shadowOf(app).nextStartedService != null) {
            // Drain service-start intents.
        }
    }

    private fun enqueueOk(url: String, title: String): DeviceDownloadResult.Enqueued =
        runBlocking {
            val result = repo.enqueueDirectUrl(url, title)
            assertTrue("expected Enqueued, got $result", result is DeviceDownloadResult.Enqueued)
            result as DeviceDownloadResult.Enqueued
        }

    @Test
    fun `mp4 paste enqueues a local-only direct row with no server ask`() {
        val url = "https://owned.example/movies/hero.mp4?token=secret-token"
        val result = enqueueOk(url, "hero.mp4")
        assertFalse(result.alreadyExisting)
        val row = repo.entity(result.download.id)!!
        assertEquals(directDownloadHandle(url), row.handle)
        assertEquals(url, row.url)
        assertEquals("hero.mp4", row.title)
        assertEquals("Video", row.printLabel)
        assertEquals("video/mp4", row.mimeType)
        assertFalse(row.hlsFile)
        assertEquals(0L, row.bytesTotal)
        assertEquals(DeviceDownloadState.QUEUED, row.state)
        assertEquals(1, row.attempts)
        assertTrue(row.localOnly)
        assertNull(row.copyId)
        assertNull(row.recipeId)
        assertNull(row.band)
        assertNull(row.posterUrl)
        assertNull(row.recipePlanJson)
        assertNull(row.metadataJson)
        assertTrue(row.backupHandles.isEmpty())
        assertTrue(row.httpHeaders.isEmpty())
        assertTrue(row.fileName.endsWith(".mp4"))
        // Privacy: the address and its query token reach no title,
        // file name or handle.
        assertFalse(row.title.contains("secret-token"))
        assertFalse(row.fileName.contains("secret-token"))
        assertFalse(row.handle.contains("owned.example"))
        assertTrue(isDirectDownloadRow(row))
        // The door never asks the server anything.
        assertTrue(provider.resolveCalls.isEmpty())
        assertEquals(0, provider.baseUrlCalls)
    }

    @Test
    fun `m3u8 paste enqueues an hls direct row`() {
        val url = "https://owned.example/stream/index.m3u8"
        val result = enqueueOk(url, "index.m3u8")
        val row = repo.entity(result.download.id)!!
        assertTrue(row.hlsFile)
        assertEquals("application/vnd.apple.mpegurl", row.mimeType)
        assertEquals(0L, row.bytesTotal)
        assertTrue(row.localOnly)
        assertNull(row.copyId)
        assertNull(row.recipeId)
        assertTrue(provider.resolveCalls.isEmpty())
        assertEquals(0, provider.baseUrlCalls)
    }

    @Test
    fun `classify gate refuses youtube page other-scheme and plain text`() = runBlocking {
        val refused = listOf(
            "https://www.youtube.com/watch?v=abc",
            "https://youtu.be/abc",
            "https://owned.example/watch/movie/123",
            "ftp://owned.example/movies/hero.mp4",
            "Avengers Endgame",
            "",
        )
        for (text in refused) {
            val result = repo.enqueueDirectUrl(text, "Video")
            assertTrue("expected Refused for '$text', got $result",
                result is DeviceDownloadResult.Refused)
        }
        assertTrue(repo.downloads.value.isEmpty())
        assertTrue(provider.resolveCalls.isEmpty())
    }

    @Test
    fun `stable handle dedupes a second tap onto the same row`() {
        val url = "https://owned.example/movies/hero.mp4"
        val first = enqueueOk(url, "hero.mp4")
        // Second tap, even with an address-shaped title, is the same row.
        val second = enqueueOk(url, url)
        assertTrue(second.alreadyExisting)
        assertEquals(first.download.id, second.download.id)
        assertEquals(1, repo.downloads.value.size)
        // Pure handle truth: same address same handle, other address
        // other handle, hash shape only.
        assertEquals(directDownloadHandle(url), directDownloadHandle(url))
        assertFalse(
            directDownloadHandle(url) ==
                directDownloadHandle("https://owned.example/movies/other.mp4"),
        )
        assertTrue(directDownloadHandle(url).matches(Regex("direct-[0-9a-f]{32}")))
    }

    @Test
    fun `display title never carries the address or its query`() {
        val url = "https://owned.example/movies/hero.mp4?token=secret-token"
        assertEquals("hero.mp4", directDownloadDisplayTitle(url, url))
        assertEquals("hero.mp4", directDownloadDisplayTitle(url, ""))
        assertEquals("hero.mp4", directDownloadDisplayTitle(url, "hero.mp4?token=x"))
        assertEquals("My Movie", directDownloadDisplayTitle(url, "My Movie"))
    }

    @Test
    fun `direct row predicate never matches a catalog row`() {
        val url = "https://owned.example/movies/hero.mp4"
        val direct = DeviceDownloadEntity(
            handle = directDownloadHandle(url), url = url, localOnly = true,
        )
        assertTrue(isDirectDownloadRow(direct))
        // Catalog redirector row, even with a direct- player key.
        assertFalse(isDirectDownloadRow(direct.copy(
            handle = "direct-123e4567-e89b-12d3-a456-426614174000",
            url = "https://catalog.example/api/v1/download?handle=x",
            localOnly = false,
        )))
        // Recipe placeholder is never a direct row.
        assertFalse(isDirectDownloadRow(direct.copy(url = "recipe://abc")))
        // Hash handle without the local-only scope is not enough.
        assertFalse(isDirectDownloadRow(direct.copy(localOnly = false)))
    }

    @Test
    fun `paused direct row resumes its own address keeping its bytes`() = runBlocking {
        val url = "https://owned.example/movies/hero.mp4"
        val id = enqueueOk(url, "hero.mp4").download.id
        repo.markPaused(id, 12_345L, DeviceDownloadPauseKind.USER)
        assertEquals(DeviceResumeOutcome.Started, repo.requestResume(id))
        val row = repo.entity(id)!!
        assertEquals(DeviceDownloadState.QUEUED, row.state)
        assertEquals(12_345L, row.bytesDownloaded)
        assertEquals(url, row.url)
        assertTrue(provider.resolveCalls.isEmpty())
        assertEquals(0, provider.baseUrlCalls)
    }

    @Test
    fun `failed direct row retries without resolve whatever the failure kind`() = runBlocking {
        val url = "https://owned.example/stream/index.m3u8"
        val id = enqueueOk(url, "index.m3u8").download.id
        for (kind in listOf(
            DeviceDownloadErrorKind.LINK_EXPIRED,
            DeviceDownloadErrorKind.TRANSFER_FAILED,
            DeviceDownloadErrorKind.PREPARE_FAILED,
        )) {
            repo.markFailed(id, 999L, 0L, errorKind = kind)
            assertEquals(DeviceDownloadState.FAILED, repo.entity(id)!!.state)
            assertEquals(DeviceResumeOutcome.Started, repo.requestResume(id))
            val row = repo.entity(id)!!
            assertEquals(DeviceDownloadState.QUEUED, row.state)
            assertEquals(url, row.url)
            assertEquals(999L, row.bytesDownloaded)
        }
        assertTrue(provider.resolveCalls.isEmpty())
        assertEquals(0, provider.baseUrlCalls)
    }

    @Test
    fun `remint and failover guards never touch a direct row`() = runBlocking {
        val url = "https://owned.example/movies/hero.mp4"
        val id = enqueueOk(url, "hero.mp4").download.id
        repo.markPaused(id, 50_000L, DeviceDownloadPauseKind.USER)
        assertFalse(repo.reMintSameHandle(id))
        assertFalse(repo.switchIfCurrentNotResumable(id))
        assertFalse(repo.switchToResumableBackup(id))
        val row = repo.entity(id)!!
        assertEquals(url, row.url)
        assertEquals(50_000L, row.bytesDownloaded)
        assertTrue(provider.resolveCalls.isEmpty())
        // Cross-protocol conversion must never rewrite it either.
        assertNull(convertedDownloadEntity(
            row.copy(state = DeviceDownloadState.QUEUED, bytesDownloaded = 0L),
            RecipePlan.CrossProtocolFallback("hls", 0L, sizeApprox = false, sizeExact = false),
        ))
    }

    @Test
    fun `source pins keep the direct door free of catalog machinery`() {
        val repoSource = File(
            "src/main/kotlin/com/raddstream/app/data/downloads/DeviceDownloadsRepository.kt",
        ).readText()
        val door = repoSource.substringAfter("suspend fun enqueueDirectUrl")
            .substringBefore("private suspend fun enqueueProgressive")
        assertFalse(door.contains("resolveStream"))
        assertFalse(door.contains("downloadRedirectUrl"))
        assertFalse(door.contains("currentBaseUrl"))
        assertFalse(door.contains("MegaProxyHolder"))
        assertTrue(door.contains("classifyPastedText"))
        assertTrue(door.contains("localOnly = true"))
        val resume = repoSource.substringAfter("suspend fun requestResume")
            .substringBefore("private suspend fun freshDownloadUrl")
        assertTrue(resume.contains("isDirectDownloadRow(current)"))

        val search = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/SearchScreen.kt",
        ).readText()
        assertTrue(search.contains("onDownloadDirectUrl"))
        assertTrue(search.contains("Text(\"Download\""))
        val row = search.substringAfter("private fun DirectVideoRow")
            .substringBefore("/**\n * 26 Dec 2026 duplicate removal")
        assertFalse(row.contains("text = url"))

        // 27 Dec 2026: one shared door pair serves Search and the
        // Downloads paste entry; kids refusal + private enqueue pin
        // to the shared door, and both screens wire to it.
        val nav = File(
            "src/main/kotlin/com/raddstream/app/ui/navigation/NavGraph.kt",
        ).readText()
        val navDoor = nav.substringAfter("val downloadDirectUrl")
            .substringBefore("val playDirectUrl")
        assertTrue(navDoor.contains("if (kidsMode) return@downloadDirect"))
        assertTrue(navDoor.contains("enqueueDirectUrl(url, title)"))
        assertTrue(navDoor.contains("Downloading — see Downloads"))
        assertTrue(nav.contains("onDownloadDirectUrl = downloadDirectUrl"))
        assertTrue(nav.contains("onPlayDirectUrl = playDirectUrl"))

        val downloads = File(
            "src/main/kotlin/com/raddstream/app/ui/screens/DownloadsScreen.kt",
        ).readText()
        assertTrue(downloads.contains("downloadsPasteLinkField"))
        assertTrue(downloads.contains("if (!kidsMode)"))

        val player = File(
            "src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt",
        ).readText()
        val playerDoor = player.substringAfter("fun downloadCurrentCopy()")
            .substringBefore("private fun currentRecipePlan()")
        assertTrue(playerDoor.contains("if (plan == null) store.peekDirectUrl(handle)"))
        assertTrue(playerDoor.contains("enqueueDirectUrl"))
    }
}
