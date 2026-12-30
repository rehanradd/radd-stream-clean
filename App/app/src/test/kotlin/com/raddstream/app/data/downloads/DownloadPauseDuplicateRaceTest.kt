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
import com.raddstream.app.sync.SyncAccountRepository
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Two download races, pinned together because both lose the
 * viewer's bytes or duplicate their row:
 *
 * 1. Pause a single-connection download, then resume: the pause
 *    handler bumps the drive generation and stamps PAUSED with the
 *    ledger's throttled byte count, and the cancelled drive's exact
 *    stamp used to be refused as stale — the ledger stayed shorter
 *    than the file, so the resume exact-length gate restarted from
 *    zero. The exact stamp now lands while the row reads PAUSED
 *    (see pauseStampAllowsWrite) and is still refused after a
 *    resume re-queues the row.
 * 2. Two concurrent enqueues of the same file both passed the
 *    pre-resolve duplicate check and both adopted a row, because
 *    the adoption lock never rechecked. It rechecks now, on both
 *    the progressive and HLS doors, like the direct door already
 *    did.
 */
@RunWith(RobolectricTestRunner::class)
class DownloadPauseDuplicateRaceTest {

    /**
     * Resolve answers held at a gate: with [gateAt] = 2 the first
     * resolve waits until the second enqueue has also reached its
     * resolve — proof both passed the duplicate check before
     * either could adopt. gateAt = 1 answers at once.
     */
    private class GatedApiProvider(
        settingsRepository: ServerSettingsRepository,
        var metaFor: (String) -> StreamResponse,
        var gateAt: Int = 1,
    ) : ApiProvider(settingsRepository) {
        private val entered = AtomicInteger(0)
        private val waiters = mutableListOf<Pair<String, Continuation<Any?>>>()

        override suspend fun current(): RaddStreamApi {
            @Suppress("UNCHECKED_CAST")
            return Proxy.newProxyInstance(
                javaClass.classLoader,
                arrayOf(RaddStreamApi::class.java),
            ) { _, method, args ->
                val continuation = args!!.last() as Continuation<Any?>
                when (method.name) {
                    "resolveStream" -> {
                        val handle = args[0] as String
                        val release = synchronized(waiters) {
                            if (entered.incrementAndGet() >= gateAt) {
                                val held = waiters.toList()
                                waiters.clear()
                                held + (handle to continuation)
                            } else {
                                waiters += handle to continuation
                                emptyList()
                            }
                        }
                        release.forEach { (heldHandle, held) ->
                            held.resume(metaFor(heldHandle))
                        }
                    }
                    else -> continuation.resumeWithException(
                        UnsupportedOperationException(
                            "unused in this test: ${method.name}",
                        ),
                    )
                }
                COROUTINE_SUSPENDED
            } as RaddStreamApi
        }

        override suspend fun currentBaseUrl(): String = "https://catalog.example"
    }

    private lateinit var db: AppDatabase
    private lateinit var provider: GatedApiProvider
    private lateinit var repo: DeviceDownloadsRepository
    private lateinit var app: Application

    private fun fileMeta(handle: String) = StreamResponse(
        success = true,
        streamHandle = handle,
        kind = "url",
        mimeType = "video/x-matroska",
        fileSizeBytes = 890_890_071L,
        resumable = true,
    )

    private fun hlsMeta(handle: String) = StreamResponse(
        success = true,
        streamHandle = handle,
        kind = "playlist",
        mimeType = "application/vnd.apple.mpegurl",
        fileSizeBytes = 12_000L,
        resumable = true,
    )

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
        provider = GatedApiProvider(settings, metaFor = { fileMeta(it) })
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

    private fun seedQueued(handle: String = "primary"): String = runBlocking {
        val result = repo.enqueue(handle, "Echoes of Silence", "720p", band = "720p")
        assertTrue(result is DeviceDownloadResult.Enqueued)
        (result as DeviceDownloadResult.Enqueued).download.id
    }

    @Test
    fun `pause stamp rule allows the dying drive only while paused`() {
        // Current generation and legacy unguarded callers always land.
        assertTrue(
            pauseStampAllowsWrite(
                3L, 3L, DeviceDownloadState.DOWNLOADING, null,
            ),
        )
        assertTrue(
            pauseStampAllowsWrite(3L, null, DeviceDownloadState.QUEUED, null),
        )
        // The pre-pause drive's exact stamp lands while PAUSED...
        assertTrue(
            pauseStampAllowsWrite(
                3L, 2L, DeviceDownloadState.PAUSED,
                DeviceDownloadPauseKind.USER,
            ),
        )
        // ...but never into a preparing row, and never once a resume
        // has handed the row to a new drive.
        assertFalse(
            pauseStampAllowsWrite(
                3L, 2L, DeviceDownloadState.PAUSED,
                DeviceDownloadPauseKind.PREPARING,
            ),
        )
        assertFalse(
            pauseStampAllowsWrite(3L, 2L, DeviceDownloadState.QUEUED, null),
        )
        assertFalse(
            pauseStampAllowsWrite(
                3L, 2L, DeviceDownloadState.DOWNLOADING, null,
            ),
        )
        assertFalse(pauseStampAllowsWrite(3L, 2L, null, null))
    }

    @Test
    fun `paused single download keeps the exact byte count for resume`() {
        val id = seedQueued()
        val total = 890_890_071L
        val throttled = 400_000_000L
        val exact = 400_262_144L
        // The drive captures its generation and moves bytes; the
        // ledger only learns the throttled count.
        val driveGeneration = repo.driveGeneration(id)
        repo.markRunning(id, throttled, total, generation = driveGeneration)
        // ACTION_PAUSE order: bump first, stamp PAUSED from the
        // throttled ledger, then the cancelled drive stamps exact.
        repo.bumpDriveGeneration(id)
        repo.markPaused(id, throttled, DeviceDownloadPauseKind.USER)
        repo.markPaused(id, exact, generation = driveGeneration)

        val paused = repo.entity(id)!!
        assertEquals(DeviceDownloadState.PAUSED, paused.state)
        assertEquals(DeviceDownloadPauseKind.USER, paused.pauseKind)
        assertEquals(exact, paused.bytesDownloaded)
        // The resume gate now sees ledger == file length and keeps
        // the bytes; the throttled count would have restarted at 0.
        assertFalse(
            DownloadService.resumeNeedsRestart(
                paused.bytesDownloaded, total,
                totalFrozen = true, exactTotalBytes = total,
                onDisk = exact,
            ),
        )
        assertTrue(
            DownloadService.resumeNeedsRestart(
                throttled, total,
                totalFrozen = true, exactTotalBytes = total,
                onDisk = exact,
            ),
        )
    }

    @Test
    fun `stale pause stamp is refused once the row resumed`() = runBlocking {
        val id = seedQueued()
        val exact = 400_262_144L
        val driveGeneration = repo.driveGeneration(id)
        repo.markPaused(id, exact, DeviceDownloadPauseKind.USER)

        assertEquals(DeviceResumeOutcome.Started, repo.requestResume(id))
        assertEquals(DeviceDownloadState.QUEUED, repo.entity(id)!!.state)

        // The pre-pause drive finally dies and stamps late: the
        // resumed row must not be re-paused or re-counted by it.
        repo.markPaused(id, exact + 999_999L, generation = driveGeneration)
        val after = repo.entity(id)!!
        assertEquals(DeviceDownloadState.QUEUED, after.state)
        assertEquals(exact, after.bytesDownloaded)
    }

    @Test
    fun `concurrent progressive enqueues land on one row`() = runBlocking {
        provider.gateAt = 2
        val (first, second) = withTimeout(30_000) {
            val a = async(Dispatchers.IO) {
                repo.enqueue("primary", "Echoes of Silence", "720p", band = "720p")
            }
            val b = async(Dispatchers.IO) {
                repo.enqueue("primary", "Echoes of Silence", "720p", band = "720p")
            }
            a.await() to b.await()
        }
        assertTrue(first is DeviceDownloadResult.Enqueued)
        assertTrue(second is DeviceDownloadResult.Enqueued)
        val results = listOf(
            first as DeviceDownloadResult.Enqueued,
            second as DeviceDownloadResult.Enqueued,
        )
        assertEquals(1, repo.downloads.value.size)
        assertEquals(results[0].download.id, results[1].download.id)
        assertEquals(1, results.count { it.alreadyExisting })
    }

    @Test
    fun `concurrent hls enqueues land on one row`() = runBlocking {
        provider.metaFor = { hlsMeta(it) }
        provider.gateAt = 2
        val (first, second) = withTimeout(30_000) {
            val a = async(Dispatchers.IO) {
                repo.enqueueHlsFile(
                    "primary", "Echoes of Silence", "720p", band = "720p",
                )
            }
            val b = async(Dispatchers.IO) {
                repo.enqueueHlsFile(
                    "primary", "Echoes of Silence", "720p", band = "720p",
                )
            }
            a.await() to b.await()
        }
        assertTrue(first is DeviceDownloadResult.Enqueued)
        assertTrue(second is DeviceDownloadResult.Enqueued)
        val results = listOf(
            first as DeviceDownloadResult.Enqueued,
            second as DeviceDownloadResult.Enqueued,
        )
        assertEquals(1, repo.downloads.value.size)
        assertEquals(results[0].download.id, results[1].download.id)
        assertEquals(1, results.count { it.alreadyExisting })
        assertTrue(repo.entity(results[0].download.id)!!.hlsFile)
    }
}
