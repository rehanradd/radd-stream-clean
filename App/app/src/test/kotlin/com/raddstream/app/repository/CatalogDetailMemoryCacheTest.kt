package com.raddstream.app.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.RaddStreamApi
import com.raddstream.app.network.buildRaddGson
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.network.models.PostDetailResponse
import com.raddstream.app.network.models.PostsResponse
import com.raddstream.app.network.models.WireWorkDetailResponse
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.HttpException
import retrofit2.Response

/**
 * App-speed (Nov 2026): the repository's parsed-detail memory cache,
 * driven through the REAL `CatalogRepository` with a fake transport —
 * the same proxy pattern as [V2DetailRepositoryTest], plus a call
 * counter on each detail route so a repeat open can prove it cost zero
 * API calls. The fake answers `currentBaseUrl()` with a fixed URL, the
 * way the real provider does once its in-memory URL is populated after
 * the first call — the cache key names the server, so the key must be
 * stable across the calls in one test.
 */
@RunWith(RobolectricTestRunner::class)
class CatalogDetailMemoryCacheTest {

    private fun http(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "x".toResponseBody("text/plain".toMediaType())))

    private fun loadResponse(name: String): WireWorkDetailResponse {
        val json = javaClass.classLoader!!.getResourceAsStream("v2detail/$name")!!
            .bufferedReader().readText()
        return buildRaddGson().fromJson(json, WireWorkDetailResponse::class.java)
    }

    private class FakeApiProvider(
        settingsRepository: ServerSettingsRepository,
        private val workDetail: WireWorkDetailResponse? = null,
        private val postDetail: PostDetail? = null,
        private val postDetailSuccess: Boolean = true,
        private val postDetailError: Throwable? = null,
    ) : ApiProvider(settingsRepository) {
        val workDetailCalls = AtomicInteger(0)
        val postDetailCalls = AtomicInteger(0)
        @Volatile var lastPostDetailWarm: String? = null
        @Volatile var lastPostDetailAudio: String? = null

        /** Instant gaps: hold v1 detail answers until [releasePostDetail]. */
        var holdPostDetail = false
        private val heldPostDetail = mutableListOf<Continuation<Any?>>()

        fun releasePostDetail() {
            val held = synchronized(heldPostDetail) {
                val copy = heldPostDetail.toList()
                heldPostDetail.clear()
                copy
            }
            held.forEach {
                it.resume(PostDetailResponse(success = postDetailSuccess, data = postDetail))
            }
        }

        override suspend fun currentBaseUrl(): String = "https://raddstream.duckdns.org"

        override suspend fun current(): RaddStreamApi {
            @Suppress("UNCHECKED_CAST")
            return Proxy.newProxyInstance(
                javaClass.classLoader,
                arrayOf(RaddStreamApi::class.java),
            ) { _, method, args ->
                val continuation = args!!.last() as Continuation<Any?>
                when (method.name) {
                    "getWorkDetail" -> {
                        workDetailCalls.incrementAndGet()
                        continuation.resume(workDetail!!)
                    }
                    "getPostDetail" -> {
                        postDetailCalls.incrementAndGet()
                        lastPostDetailWarm = args[1] as String?
                        lastPostDetailAudio = args[2] as String?
                        if (postDetailError != null) {
                            continuation.resumeWithException(postDetailError)
                        } else if (holdPostDetail) {
                            synchronized(heldPostDetail) { heldPostDetail += continuation }
                        } else {
                            continuation.resume(
                                PostDetailResponse(success = postDetailSuccess, data = postDetail),
                            )
                        }
                    }
                    "getPosts" -> continuation.resume(PostsResponse(results = emptyList()))
                    else -> continuation.resumeWithException(
                        UnsupportedOperationException("unused in this test: ${method.name}"),
                    )
                }
                COROUTINE_SUSPENDED
            } as RaddStreamApi
        }
    }

    private fun repositoryFor(
        workDetail: WireWorkDetailResponse? = null,
        postDetail: PostDetail? = null,
        postDetailSuccess: Boolean = true,
        postDetailError: Throwable? = null,
    ): Pair<CatalogRepository, FakeApiProvider> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = ServerSettingsRepository(context)
        runBlocking { settings.saveServerUrl("https://raddstream.duckdns.org") }
        val provider = FakeApiProvider(settings, workDetail, postDetail, postDetailSuccess, postDetailError)
        return CatalogRepository(provider, settings) to provider
    }

    @Test
    fun `a repeat v2 detail open costs zero API calls`() = runBlocking {
        val (repository, provider) = repositoryFor(
            workDetail = loadResponse("work-7681-scarpetta.json"),
        )
        val first = repository.getWorkDetailV2(7681)
        assertNotNull(first)
        assertEquals("Scarpetta", first!!.title)
        assertEquals(82, first.releases.size)

        val second = repository.getWorkDetailV2(7681)
        assertNotNull(second)
        assertEquals("Scarpetta", second!!.title)
        assertEquals(1, provider.workDetailCalls.get())
    }

    @Test
    fun `a repeat v1 detail open costs zero API calls`() = runBlocking {
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        assertEquals("Jawan", repository.getPostDetail(42)!!.title)
        assertEquals("Jawan", repository.getPostDetail(42)!!.title)
        assertEquals(1, provider.postDetailCalls.get())
    }

    @Test
    fun `a warm call with no cache fetches and populates the cache`() = runBlocking {
        // The warm call's job is the server-side pre-resolve of the auto
        // tier. With nothing cached it fetches (warm=1) and stores its
        // answer, so the player-side re-read right after the open costs
        // nothing; a repeat warm open serves the cache (pinned below).
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        assertEquals("Jawan", repository.getPostDetail(42, warm = true)!!.title)
        assertEquals(1, provider.postDetailCalls.get())

        assertEquals("Jawan", repository.getPostDetail(42)!!.title)
        assertEquals(1, provider.postDetailCalls.get())
    }

    @Test
    fun `a failed detail is not cached`() = runBlocking {
        // A failure must never poison a later open: the first call answers
        // no detail and the second re-asks the network instead of
        // re-answering the failure.
        val (repository, provider) = repositoryFor(postDetail = null, postDetailSuccess = false)
        assertNull(repository.getPostDetail(42))
        assertNull(repository.getPostDetail(42))
        assertEquals(2, provider.postDetailCalls.get())
    }

    @Test
    fun `an HTTP refusal throws instead of reading as a missing title`() = runBlocking {
        // DT-8 (Dec 2026): a 503 under sweep load used to collapse to
        // null, and Detail told the viewer "This title is not available
        // on the connected server" about a title that is on the server
        // (Swapped (2026)). A refusal throws now, so the Detail load
        // can retry a 429/5xx and fail a 404 fast into plain words —
        // while a `success: false` body still answers null (above).
        val (repository, _) = repositoryFor(postDetailError = http(503))
        try {
            repository.getPostDetail(42)
            fail("a 503 refusal must throw, not answer null")
        } catch (ex: HttpException) {
            assertEquals(503, ex.code())
        }
        val (notFound, _) = repositoryFor(postDetailError = http(404))
        try {
            notFound.getPostDetail(42)
            fail("a 404 refusal must throw, not answer null")
        } catch (ex: HttpException) {
            assertEquals(404, ex.code())
        }
    }

    @Test
    fun `the same title in another audio is a separate cache entry`() = runBlocking {
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        assertEquals("Jawan", repository.getPostDetail(42, audio = "Hindi")!!.title)
        assertEquals("Jawan", repository.getPostDetail(42, audio = "English")!!.title)
        assertEquals(2, provider.postDetailCalls.get())

        // And the Hindi answer is still cached — a repeat costs nothing.
        assertEquals("Jawan", repository.getPostDetail(42, audio = "Hindi")!!.title)
        assertEquals(2, provider.postDetailCalls.get())
    }

    @Test
    fun `a repeat warm v1 open serves the cache with no second call`() = runBlocking {
        // Instant gaps: the finger-down prefetch already ran warm=1, so
        // Detail's warm load must serve its cached answer instead of
        // firing the duplicate request the old warm-bypass fired.
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        assertEquals("Jawan", repository.getPostDetail(42, warm = true, audio = "Hindi")!!.title)
        assertEquals("Jawan", repository.getPostDetail(42, warm = true, audio = "Hindi")!!.title)
        delay(150)
        assertEquals(1, provider.postDetailCalls.get())
        assertEquals("1", provider.lastPostDetailWarm)
        assertEquals("Hindi", provider.lastPostDetailAudio)
    }

    @Test
    fun `a warm open over a non-warm cache serves at once and warms in background`() = runBlocking {
        // The similar-rail prefetch caches non-warm; Detail's warm open
        // serves that copy immediately but still owes the server its
        // warm=1 pre-resolve — in the background, exactly once.
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        assertEquals("Jawan", repository.getPostDetail(42, audio = "Hindi")!!.title)
        assertEquals(1, provider.postDetailCalls.get())
        assertNull(provider.lastPostDetailWarm)

        assertEquals("Jawan", repository.getPostDetail(42, warm = true, audio = "Hindi")!!.title)
        val deadline = System.currentTimeMillis() + 2_000
        while (provider.postDetailCalls.get() < 2 && System.currentTimeMillis() < deadline) delay(20)
        assertEquals(2, provider.postDetailCalls.get())
        assertEquals("1", provider.lastPostDetailWarm)

        // And the background warm is not repeated on the next open.
        assertEquals("Jawan", repository.getPostDetail(42, warm = true, audio = "Hindi")!!.title)
        delay(150)
        assertEquals(2, provider.postDetailCalls.get())
    }

    @Test
    fun `press prefetch and detail warm load coalesce into one v1 call`() = runBlocking {
        // Instant gaps: press (warm, region audio), click backstop and
        // Detail's warm load are the same ask — one request, joined.
        // A stray-whitespace spelling of the same audio is the same ask.
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        provider.holdPostDetail = true
        val press = async {
            repository.prefetchDetailFor(
                Post(id = 42, title = "Jawan"),
                audio = "Hindi",
                warm = true,
            )
        }
        val detailLoad = async { repository.getPostDetail(42, warm = true, audio = " Hindi ") }
        delay(300)
        assertEquals(1, provider.postDetailCalls.get())
        assertEquals("1", provider.lastPostDetailWarm)
        assertEquals("Hindi", provider.lastPostDetailAudio)
        provider.releasePostDetail()
        press.await()
        assertEquals("Jawan", detailLoad.await()!!.title)
        assertEquals(1, provider.postDetailCalls.get())
    }

    @Test
    fun `different audio and warm variants do not coalesce`() = runBlocking {
        // The coalesce key is the full ask: another audio, or the
        // non-warm variant (which must not swallow a warm caller's
        // server pre-resolve), is a separate request.
        val detail = PostDetail(id = 42, title = "Jawan", cleanTitle = "Jawan", year = 2023)
        val (repository, provider) = repositoryFor(postDetail = detail)
        provider.holdPostDetail = true
        val hindiWarm = async { repository.getPostDetail(42, warm = true, audio = "Hindi") }
        val englishWarm = async { repository.getPostDetail(42, warm = true, audio = "English") }
        val hindiPlain = async { repository.getPostDetail(42, warm = false, audio = "Hindi") }
        repeat(200) { if (provider.postDetailCalls.get() < 3) delay(100) }
        assertEquals(3, provider.postDetailCalls.get())
        provider.releasePostDetail()
        assertEquals("Jawan", hindiWarm.await()!!.title)
        assertEquals("Jawan", englishWarm.await()!!.title)
        assertEquals("Jawan", hindiPlain.await()!!.title)
    }

    @Test
    fun `a cached read is measured in microseconds not a network round trip`() = runBlocking {
        val (repository, _) = repositoryFor(
            workDetail = loadResponse("work-7681-scarpetta.json"),
        )
        assertNotNull(repository.getWorkDetailV2(7681))

        val startNs = System.nanoTime()
        val cached = repository.getWorkDetailV2(7681)
        val cachedNs = System.nanoTime() - startNs
        assertNotNull(cached)
        // The cache answer is a synchronized map lookup: microseconds on
        // any runner. The bound is deliberately generous (50 ms) so a slow
        // CI runner cannot flake it — the point is the order of magnitude,
        // not the exact number. The measured value is printed for the
        // record.
        println("cached v2 detail read: ${cachedNs}ns (${cachedNs / 1_000}us)")
        assertTrue("cached read took ${cachedNs}ns, expected under 50ms", cachedNs < 50_000_000L)
    }
}
