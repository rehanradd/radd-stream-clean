package com.raddstream.app.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.data.local.AdCadenceDao
import com.raddstream.app.data.local.AdCadenceEntity
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.DynamicServerDiscovery
import com.raddstream.app.network.RaddStreamApi
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.player.AdCadenceGovernor
import com.raddstream.app.player.AdInventory
import com.raddstream.app.player.AdSwitch
import com.raddstream.app.player.AdSurface
import com.raddstream.app.player.FixedAdWallClock
import com.raddstream.app.repository.CatalogRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FIX 9 (Home network calls): the watcher publishes the remote-config
 * body it fetches, so Home reads the watcher's body instead of fetching
 * `/remote-config` a second time per open.
 *
 * These pin the publish rule: a successful poll publishes the body; an
 * unsuccessful poll and a degraded body (settings unavailable) publish
 * nothing and leave the last good body in place; a later good poll
 * replaces the body. Same fixture shape as
 * [RemoteConfigWatcherDiscoveryTest] — a plain Application (no
 * RaddStreamApplication), so the real watcher never starts in this JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RemoteConfigWatcherLastConfigTest {

    private class FakeDao : AdCadenceDao {
        override suspend fun all(): List<AdCadenceEntity> = emptyList()
        override suspend fun put(row: AdCadenceEntity) = Unit
        override suspend fun clear() = Unit
    }

    private class FakeSwitch : AdSwitch {
        override suspend fun adsEnabled(): Boolean = false
    }

    private class FakeInventory : AdInventory {
        override fun canFill(surface: AdSurface): Boolean = false
    }

    /** A provider whose API answers `getRemoteConfig` with the current body. */
    private class ConfigProvider(
        settings: ServerSettingsRepository,
        var config: VipRemoteConfig,
    ) : ApiProvider(settings) {
        override suspend fun current(): RaddStreamApi = Proxy.newProxyInstance(
            RaddStreamApi::class.java.classLoader,
            arrayOf(RaddStreamApi::class.java),
        ) { _, method, _ ->
            if (method.name == "getRemoteConfig") retrofit2.Response.success(config) else throw UnsupportedOperationException(method.name)
        } as RaddStreamApi
    }

    /** Answers queued responses; records every If-None-Match seen. */
    private class EtagProvider(
        settings: ServerSettingsRepository,
        val responses: ArrayDeque<retrofit2.Response<VipRemoteConfig>>,
    ) : ApiProvider(settings) {
        val seenEtags = mutableListOf<String?>()
        override suspend fun current(): RaddStreamApi = Proxy.newProxyInstance(
            RaddStreamApi::class.java.classLoader,
            arrayOf(RaddStreamApi::class.java),
        ) { _, method, args ->
            if (method.name == "getRemoteConfig") {
                seenEtags += args?.getOrNull(1) as String?
                if (responses.size > 1) responses.removeFirst()
                else responses.first()
            } else throw UnsupportedOperationException(method.name)
        } as RaddStreamApi
    }

    private fun okWithEtag(
        config: VipRemoteConfig, etag: String,
    ): retrofit2.Response<VipRemoteConfig> = retrofit2.Response.success(
        config, okhttp3.Headers.headersOf("ETag", etag))

    /** A real 304 as Retrofit's OkHttpCall builds it (error body, code 304). */
    private fun notModified(): retrofit2.Response<VipRemoteConfig> {
        val raw = okhttp3.Response.Builder()
            .request(okhttp3.Request.Builder()
                .url("https://example.invalid/api/v1/app/remote-config")
                .build())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(304).message("Not Modified").build()
        val ctor = retrofit2.Response::class.java.getDeclaredConstructor(
            okhttp3.Response::class.java, Any::class.java,
            okhttp3.ResponseBody::class.java)
        ctor.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return ctor.newInstance(raw, null, null)
            as retrofit2.Response<VipRemoteConfig>
    }

    private class EtagFixture(
        responses: ArrayDeque<retrofit2.Response<VipRemoteConfig>>,
    ) {
        val settings = ServerSettingsRepository(
            ApplicationProvider.getApplicationContext<Context>())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val provider = EtagProvider(settings, responses)
        val watcher = RemoteConfigWatcher(
            CatalogRepository(provider, settings), settings,
            AdCadenceGovernor(FakeDao(), FixedAdWallClock(),
                FakeInventory(), FakeSwitch()),
            DynamicServerDiscovery(settings, ApiProvider(settings)), scope)
        fun close() = scope.cancel()
    }

    /** One settings instance shared by every collaborator, as production does. */
    private class Fixture(
        config: VipRemoteConfig,
    ) {
        val settings = ServerSettingsRepository(ApplicationProvider.getApplicationContext<Context>())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val provider = ConfigProvider(settings, config)
        val repository = CatalogRepository(provider, settings)
        val discovery = DynamicServerDiscovery(settings, ApiProvider(settings))
        val governor = AdCadenceGovernor(FakeDao(), FixedAdWallClock(), FakeInventory(), FakeSwitch())
        val watcher = RemoteConfigWatcher(repository, settings, governor, discovery, scope)

        fun close() = scope.cancel()
    }

    @Test
    fun `a successful poll publishes the body`() = runBlocking {
        val config = VipRemoteConfig(success = true, updatedAt = 123L)
        val fixture = Fixture(config)
        try {
            assertNull(fixture.watcher.lastConfig.value)
            fixture.watcher.refreshNow()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) delay(25)
            }
            assertEquals(config, fixture.watcher.lastConfig.value)
            assertEquals(config, fixture.watcher.lastConfig.first())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `an unsuccessful poll publishes nothing`() = runBlocking {
        val fixture = Fixture(VipRemoteConfig(success = false))
        try {
            fixture.watcher.refreshNow()
            // The poll completes synchronously on the Unconfined scope:
            // the stub answers without suspending and success=false
            // returns before any publish. If it published, the value
            // would already be set.
            delay(500)
            assertNull(fixture.watcher.lastConfig.value)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `a degraded body publishes nothing`() = runBlocking {
        val fixture = Fixture(VipRemoteConfig(success = true, settingsUnavailable = true))
        try {
            fixture.watcher.refreshNow()
            delay(500)
            assertNull(fixture.watcher.lastConfig.value)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `a later good poll replaces the body`() = runBlocking {
        val first = VipRemoteConfig(success = true, updatedAt = 1L)
        val second = VipRemoteConfig(success = true, updatedAt = 2L)
        val fixture = Fixture(first)
        try {
            fixture.watcher.refreshNow()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) delay(25)
            }
            assertEquals(first, fixture.watcher.lastConfig.value)
            // The same watcher, fed a new body, publishes the new one.
            // Retry refreshNow: the first poll may still be finishing
            // its flag saves, and refreshNow coalesces while a refresh
            // is in flight — a single call then would be swallowed.
            fixture.provider.config = second
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value != second) {
                    fixture.watcher.refreshNow()
                    delay(100)
                }
            }
            assertEquals(second, fixture.watcher.lastConfig.value)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `etag is never sent to a different server`() = runBlocking {
        val first = VipRemoteConfig(success = true, updatedAt = 1L)
        val second = VipRemoteConfig(success = true, updatedAt = 2L)
        val fixture = EtagFixture(ArrayDeque(listOf(
            okWithEtag(first, "\"v1\""),
            okWithEtag(second, "\"v1\""),
        )))
        try {
            fixture.settings.saveServerUrl("https://a.example.invalid")
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) {
                    fixture.watcher.refreshNow(); delay(50)
                }
            }
            // Same server: the fingerprint rides the next poll.
            withTimeout(10_000) {
                while (fixture.provider.seenEtags.size < 2) {
                    fixture.watcher.refreshNow(); delay(50)
                }
            }
            assertEquals("\"v1\"", fixture.provider.seenEtags[1])
            // Server switch: old server's etag must not be sent,
            // even though the new server mints the same value.
            fixture.settings.saveServerUrl("https://b.example.invalid")
            withTimeout(10_000) {
                while (fixture.provider.seenEtags.lastOrNull() != null ||
                    fixture.provider.seenEtags.size < 3
                ) {
                    fixture.watcher.refreshNow(); delay(50)
                }
            }
            assertNull(fixture.provider.seenEtags.last())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `a 304 keeps the last good body`() = runBlocking {
        val config = VipRemoteConfig(success = true, updatedAt = 3L)
        val fixture = EtagFixture(ArrayDeque(listOf(
            okWithEtag(config, "\"v9\""),
            notModified(),
        )))
        try {
            fixture.settings.saveServerUrl("https://a.example.invalid")
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) {
                    fixture.watcher.refreshNow(); delay(50)
                }
            }
            withTimeout(10_000) {
                while (fixture.provider.seenEtags.size < 2) {
                    fixture.watcher.refreshNow(); delay(50)
                }
            }
            assertEquals("\"v9\"", fixture.provider.seenEtags[1])
            assertEquals(config, fixture.watcher.lastConfig.value)
        } finally {
            fixture.close()
        }
    }

    /** Repository counting generation purges, optionally failing. */
    private class CountingRepository(
        provider: ApiProvider,
        settings: ServerSettingsRepository,
        var failuresLeft: Int = 0,
        catalogFtsDao: com.raddstream.app.data.local.CatalogFtsDao? = null,
        httpCache: okhttp3.Cache? = null,
        apiResponseCacheDao:
            com.raddstream.app.data.local.ApiResponseCacheDao? = null,
    ) : CatalogRepository(
        provider, settings, catalogFtsDao, apiResponseCacheDao, httpCache,
    ) {
        var purgeCount = 0
        override suspend fun purgeForGenerationChange(): String {
            purgeCount++
            if (failuresLeft > 0) {
                failuresLeft--
                throw IllegalStateException("purge boom")
            }
            return super.purgeForGenerationChange()
        }
    }

    private class GenFixture(
        config: VipRemoteConfig,
        failuresLeft: Int = 0,
        httpCache: okhttp3.Cache? = null,
    ) {
        val settings = ServerSettingsRepository(
            ApplicationProvider.getApplicationContext<Context>())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val provider = ConfigProvider(settings, config)
        val repository = CountingRepository(
            provider, settings, failuresLeft, httpCache = httpCache)
        val watcher = RemoteConfigWatcher(
            repository, settings,
            AdCadenceGovernor(FakeDao(), FixedAdWallClock(),
                FakeInventory(), FakeSwitch()),
            DynamicServerDiscovery(settings, ApiProvider(settings)), scope)

        suspend fun resetGeneration() {
            settings.saveServerUrl("https://a.example.invalid")
            settings.clearHostIsolationGenerationState()
            CacheGeneration.current = null
            CacheGeneration.purging.set(false)
            com.raddstream.app.player.recipe.PrewarmBatchShelf.clear()
            com.raddstream.app.data.probe.ProbePlaybackGate
                .isPlaybackActive = false
        }

        fun close() {
            scope.cancel()
            CacheGeneration.current = null
            CacheGeneration.purging.set(false)
            com.raddstream.app.data.probe.ProbePlaybackGate
                .isPlaybackActive = false
        }
    }

    private fun genConfig(gen: String?, updatedAt: Long = 1L) =
        VipRemoteConfig(success = true, updatedAt = updatedAt,
            hostIsolationGeneration = gen)

    @Test
    fun `generation flip purges once same gen and degraded do not`() = runBlocking {
        val fixture = GenFixture(genConfig("gen-a"))
        try {
            fixture.resetGeneration()
            // Seed a pre-flip shelf entry: physical purge must clear it.
            CacheGeneration.current = "gen-old"
            com.raddstream.app.player.recipe.PrewarmBatchShelf.put(
                1L,
                com.raddstream.app.player.recipe.PrewarmBatchShelf.Entry(
                    unitId = 11L,
                    recipes = listOf(
                        com.raddstream.app.network.models.WireRecipe(
                            recipeId = "r1", rank = 1)),
                    recommendedRecipeId = "r1", hasMoreRecipes = false,
                    totalRecipes = 1, serverTimeSeconds = null,
                    expiresAtMs = System.currentTimeMillis() + 100_000L,
                ),
                System.currentTimeMillis(),
            )
            CacheGeneration.current = null
            fixture.watcher.refreshNow()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) delay(25)
            }
            // First sight purges; applied committed, pending gone.
            assertEquals(1, fixture.repository.purgeCount)
            assertEquals(0, com.raddstream.app.player.recipe
                .PrewarmBatchShelf.entryCount())
            val (applied, pending) =
                fixture.settings.hostIsolationGenerationState()
            assertEquals(
                CacheGeneration.stamp("https://a.example.invalid", "gen-a"),
                applied)
            assertNull(pending)
            assertFalse(CacheGeneration.purging.get())
            // Last-good row survives the flip (re-stored after purge).
            // Publish precedes the store, so wait for the row.
            withTimeout(10_000) {
                while (fixture.repository.lastGoodRemoteConfig()
                    ?.config?.hostIsolationGeneration != "gen-a") delay(25)
            }
            // Same generation: no second purge.
            repeat(3) { fixture.watcher.refreshNow(); delay(150) }
            assertEquals(1, fixture.repository.purgeCount)
            // Degraded body with a different generation: ignored.
            fixture.provider.config = VipRemoteConfig(
                success = true, settingsUnavailable = true,
                hostIsolationGeneration = "gen-z")
            fixture.watcher.refreshNow(); delay(500)
            assertEquals(1, fixture.repository.purgeCount)
            assertEquals("gen-a",
                fixture.watcher.lastConfig.value?.hostIsolationGeneration)
            // Restore flip A -> B -> A purges each time (equality).
            fixture.provider.config = genConfig("gen-b", 2L)
            withTimeout(10_000) {
                while (fixture.repository.purgeCount < 2) {
                    fixture.watcher.refreshNow(); delay(100)
                }
            }
            fixture.provider.config = genConfig("gen-a", 3L)
            withTimeout(10_000) {
                while (fixture.repository.purgeCount < 3) {
                    fixture.watcher.refreshNow(); delay(100)
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `generation flip while busy purges but config still stages`() = runBlocking {
        val fixture = GenFixture(genConfig("gen-a"))
        try {
            fixture.resetGeneration()
            fixture.watcher.refreshNow()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) delay(25)
            }
            assertEquals(1, fixture.repository.purgeCount)
            com.raddstream.app.data.probe.ProbePlaybackGate
                .isPlaybackActive = true
            fixture.provider.config = genConfig("gen-b", 2L)
            withTimeout(10_000) {
                while (fixture.repository.purgeCount < 2) {
                    // Retry: refreshNow coalesces while the first
                    // poll is still applying its flag saves.
                    fixture.watcher.refreshNow(); delay(100)
                }
            }
            delay(300)
            // Purged urgently; design/flags body still staged.
            assertEquals("gen-a",
                fixture.watcher.lastConfig.value?.hostIsolationGeneration)
            com.raddstream.app.data.probe.ProbePlaybackGate
                .isPlaybackActive = false
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value
                    ?.hostIsolationGeneration != "gen-b") {
                    fixture.watcher.refreshNow(); delay(100)
                }
            }
            // Staged apply does not purge a second time.
            assertEquals(2, fixture.repository.purgeCount)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `kill mid purge pending marker re purges on cold start`() = runBlocking {
        val fixture = GenFixture(genConfig("gen-b", 2L))
        try {
            fixture.resetGeneration()
            // Kill window: pending written, applied still old,
            // last-good already carries the new generation.
            fixture.settings.setHostIsolationGenerationApplied(
                CacheGeneration.stamp("https://a.example.invalid", "gen-a"))
            fixture.settings.setHostIsolationPurgePending(
                CacheGeneration.stamp("https://a.example.invalid", "gen-b"))
            fixture.repository.storeLastGoodRemoteConfig(
                genConfig("gen-b", 2L), "\"etag-b\"")
            CacheGeneration.current = null
            CacheGeneration.purging.set(false)
            fixture.watcher.start()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null) delay(25)
            }
            withTimeout(10_000) {
                while (fixture.settings.hostIsolationGenerationState()
                    .second != null || CacheGeneration.purging.get()) delay(25)
            }
            assertTrue(fixture.repository.purgeCount >= 1)
            val (applied, pending) =
                fixture.settings.hostIsolationGenerationState()
            assertEquals(
                CacheGeneration.stamp("https://a.example.invalid", "gen-b"),
                applied)
            assertNull(pending)
            assertFalse(CacheGeneration.purging.get())
            // Last-good still published and re-stored after purge.
            assertEquals("gen-b",
                fixture.watcher.lastConfig.value?.hostIsolationGeneration)
            assertEquals("gen-b", fixture.repository
                .lastGoodRemoteConfig()?.config?.hostIsolationGeneration)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `purge failure keeps pending poll succeeds retry commits`() = runBlocking {
        val fixture = GenFixture(genConfig("gen-a"), failuresLeft = 1)
        try {
            fixture.resetGeneration()
            fixture.watcher.refreshNow()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null ||
                    fixture.settings.hostIsolationGenerationState()
                        .second == null) delay(25)
            }
            // Poll succeeded despite purge failure; pending remains,
            // unkeyed caches stay gated.
            assertEquals(1, fixture.repository.purgeCount)
            assertTrue(CacheGeneration.purging.get())
            assertNull(fixture.settings
                .hostIsolationGenerationState().first)
            // Next poll retries and commits.
            withTimeout(10_000) {
                while (fixture.settings.hostIsolationGenerationState()
                    .second != null || CacheGeneration.purging.get()) {
                    fixture.watcher.refreshNow(); delay(100)
                }
            }
            assertEquals(2, fixture.repository.purgeCount)
            assertFalse(CacheGeneration.purging.get())
            assertEquals(
                CacheGeneration.stamp("https://a.example.invalid", "gen-a"),
                fixture.settings.hostIsolationGenerationState().first)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `server switch purges generation set resets state clears fts`() = runBlocking {
        val settings = ServerSettingsRepository(
            ApplicationProvider.getApplicationContext<Context>())
        settings.saveServerUrl("https://a.example.invalid")
        settings.setHostIsolationGenerationApplied(
            CacheGeneration.stamp("https://a.example.invalid", "gen-a"))
        CacheGeneration.current = "gen-a"
        CacheGeneration.purging.set(false)
        var ftsCleared = false
        val ftsDao = Proxy.newProxyInstance(
            com.raddstream.app.data.local.CatalogFtsDao::class.java.classLoader,
            arrayOf(com.raddstream.app.data.local.CatalogFtsDao::class.java),
        ) { _, method, _ ->
            if (method.name == "clear") { ftsCleared = true; Unit }
            else throw UnsupportedOperationException(method.name)
        } as com.raddstream.app.data.local.CatalogFtsDao
        val httpCache = okhttp3.Cache(
            java.io.File(ApplicationProvider
                .getApplicationContext<Context>().cacheDir,
                "genpurge-test-http"), 1024L * 1024L)
        val provider = object : ApiProvider(settings) {
            override fun forServer(serverUrl: String): RaddStreamApi =
                Proxy.newProxyInstance(
                    RaddStreamApi::class.java.classLoader,
                    arrayOf(RaddStreamApi::class.java),
                ) { _, method, _ ->
                    if (method.name == "getStats") {
                        com.raddstream.app.network.models.StatsResponse(posts = 1)
                    } else throw UnsupportedOperationException(method.name)
                } as RaddStreamApi
        }
        val repository = CountingRepository(
            provider, settings, catalogFtsDao = ftsDao, httpCache = httpCache)
        // Seed shelf: switch purge must clear plan/shelf/mint set too.
        com.raddstream.app.player.recipe.PrewarmBatchShelf.put(
            1L,
            com.raddstream.app.player.recipe.PrewarmBatchShelf.Entry(
                unitId = 11L,
                recipes = listOf(
                    com.raddstream.app.network.models.WireRecipe(
                        recipeId = "r1", rank = 1)),
                recommendedRecipeId = "r1", hasMoreRecipes = false,
                totalRecipes = 1, serverTimeSeconds = null,
                expiresAtMs = System.currentTimeMillis() + 100_000L,
            ),
            System.currentTimeMillis(),
        )
        try {
            repository.testAndSaveServer("https://b.example.invalid")
            assertEquals(1, repository.purgeCount)
            assertEquals(0, com.raddstream.app.player.recipe
                .PrewarmBatchShelf.entryCount())
            assertTrue(ftsCleared)
            val (applied, pending) = settings.hostIsolationGenerationState()
            assertNull(applied)
            assertNull(pending)
            assertNull(CacheGeneration.current)
            assertFalse(CacheGeneration.purging.get())
        } finally {
            runCatching { httpCache.close() }
            CacheGeneration.current = null
            CacheGeneration.purging.set(false)
            settings.saveServerUrl("https://a.example.invalid")
        }
    }

    @Test
    fun `real sub purge failure keeps pending poll succeeds retry commits`() = runBlocking {
        // No purge override failure: the real OkHttp evict fails
        // because the cache "directory" is a regular file, so
        // DiskLruCache initialize throws IOException on evictAll.
        val blocker = java.io.File(
            ApplicationProvider.getApplicationContext<Context>().cacheDir,
            "genp0-http-blocker")
        blocker.deleteRecursively()
        blocker.writeText("not a directory")
        val httpCache = okhttp3.Cache(blocker, 1024L * 1024L)
        val fixture = GenFixture(genConfig("gen-a"), httpCache = httpCache)
        try {
            fixture.resetGeneration()
            fixture.watcher.refreshNow()
            withTimeout(10_000) {
                while (fixture.watcher.lastConfig.value == null ||
                    fixture.settings.hostIsolationGenerationState()
                        .second == null) delay(25)
            }
            // Poll succeeded; the escaped sub-purge failure kept
            // pending + purging, applied never committed.
            assertEquals(1, fixture.repository.purgeCount)
            assertTrue(CacheGeneration.purging.get())
            assertNull(fixture.settings
                .hostIsolationGenerationState().first)
            assertEquals(
                CacheGeneration.stamp("https://a.example.invalid", "gen-a"),
                fixture.settings.hostIsolationGenerationState().second)
            // Fix the fake: removing the blocker lets evict create
            // the directory. Next poll retries and commits.
            blocker.delete()
            withTimeout(10_000) {
                while (fixture.settings.hostIsolationGenerationState()
                    .second != null || CacheGeneration.purging.get()) {
                    fixture.watcher.refreshNow(); delay(100)
                }
            }
            assertEquals(2, fixture.repository.purgeCount)
            assertFalse(CacheGeneration.purging.get())
            assertEquals(
                CacheGeneration.stamp("https://a.example.invalid", "gen-a"),
                fixture.settings.hostIsolationGenerationState().first)
        } finally {
            fixture.close()
            runCatching { httpCache.close() }
            blocker.deleteRecursively()
        }
    }

    @Test
    fun `purge runs all fallible steps then throws first failure`() = runBlocking {
        val settings = ServerSettingsRepository(
            ApplicationProvider.getApplicationContext<Context>())
        val throwingDao = Proxy.newProxyInstance(
            com.raddstream.app.data.local.ApiResponseCacheDao::class.java
                .classLoader,
            arrayOf(
                com.raddstream.app.data.local.ApiResponseCacheDao::class.java),
        ) { _, method, _ ->
            if (method.name == "clear") {
                throw IllegalStateException("room clear boom")
            } else throw UnsupportedOperationException(method.name)
        } as com.raddstream.app.data.local.ApiResponseCacheDao
        val httpDir = java.io.File(
            ApplicationProvider.getApplicationContext<Context>().cacheDir,
            "genp0-runall-http")
        httpDir.deleteRecursively()
        val httpCache = okhttp3.Cache(httpDir, 1024L * 1024L)
        val repository = CountingRepository(
            ConfigProvider(settings, genConfig("gen-a")), settings,
            httpCache = httpCache, apiResponseCacheDao = throwingDao)
        CacheGeneration.current = "gen-a"
        CacheGeneration.purging.set(false)
        settings.saveHomeCacheJson("{}")
        com.raddstream.app.player.recipe.PrewarmBatchShelf.put(
            1L,
            com.raddstream.app.player.recipe.PrewarmBatchShelf.Entry(
                unitId = 11L,
                recipes = listOf(
                    com.raddstream.app.network.models.WireRecipe(
                        recipeId = "r1", rank = 1)),
                recommendedRecipeId = "r1", hasMoreRecipes = false,
                totalRecipes = 1, serverTimeSeconds = null,
                expiresAtMs = System.currentTimeMillis() + 100_000L,
            ),
            System.currentTimeMillis(),
        )
        try {
            val failure = runCatching {
                repository.purgeForGenerationChange()
            }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            assertEquals(1, repository.purgeCount)
            // Later layers still ran in the same attempt: shelf
            // cleared and Home JSON deleted after the Room failure.
            assertEquals(0, com.raddstream.app.player.recipe
                .PrewarmBatchShelf.entryCount())
            assertNull(settings.homeCacheJson.first())
        } finally {
            runCatching { httpCache.close() }
            httpDir.deleteRecursively()
            CacheGeneration.current = null
            CacheGeneration.purging.set(false)
        }
    }

    @Test
    fun `server switch purge failure keeps state next observe commits`() = runBlocking {
        val settings = ServerSettingsRepository(
            ApplicationProvider.getApplicationContext<Context>())
        settings.saveServerUrl("https://a.example.invalid")
        settings.setHostIsolationGenerationApplied(
            CacheGeneration.stamp("https://a.example.invalid", "gen-a"))
        CacheGeneration.current = "gen-a"
        CacheGeneration.purging.set(false)
        // One provider: stats for the switch, gen-b config for
        // the watcher's next observe on the new server.
        val provider = object : ApiProvider(settings) {
            override suspend fun current(): RaddStreamApi =
                Proxy.newProxyInstance(
                    RaddStreamApi::class.java.classLoader,
                    arrayOf(RaddStreamApi::class.java),
                ) { _, method, _ ->
                    if (method.name == "getRemoteConfig") {
                        retrofit2.Response.success(genConfig("gen-b", 2L))
                    } else throw UnsupportedOperationException(method.name)
                } as RaddStreamApi
            override fun forServer(serverUrl: String): RaddStreamApi =
                Proxy.newProxyInstance(
                    RaddStreamApi::class.java.classLoader,
                    arrayOf(RaddStreamApi::class.java),
                ) { _, method, _ ->
                    if (method.name == "getStats") {
                        com.raddstream.app.network.models.StatsResponse(posts = 1)
                    } else throw UnsupportedOperationException(method.name)
                } as RaddStreamApi
        }
        val repository = CountingRepository(provider, settings, failuresLeft = 1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val watcher = RemoteConfigWatcher(
            repository, settings,
            AdCadenceGovernor(FakeDao(), FixedAdWallClock(),
                FakeInventory(), FakeSwitch()),
            DynamicServerDiscovery(settings, ApiProvider(settings)), scope)
        try {
            // Stats still returned; generation state NOT cleared,
            // current NOT reset, purging stays on.
            val stats = repository.testAndSaveServer("https://b.example.invalid")
            assertEquals(1, stats.posts)
            assertEquals(1, repository.purgeCount)
            assertEquals(
                CacheGeneration.stamp("https://a.example.invalid", "gen-a"),
                settings.hostIsolationGenerationState().first)
            assertEquals("gen-a", CacheGeneration.current)
            assertTrue(CacheGeneration.purging.get())
            assertEquals("https://b.example.invalid/",
                settings.serverUrl.first())
            // Next observe on the new server sees the mismatch,
            // purges (failure budget spent) and commits.
            withTimeout(10_000) {
                while (settings.hostIsolationGenerationState().first !=
                    CacheGeneration.stamp(
                        "https://b.example.invalid/", "gen-b") ||
                    CacheGeneration.purging.get()) {
                    watcher.refreshNow(); delay(100)
                }
            }
            assertEquals(2, repository.purgeCount)
            assertNull(settings.hostIsolationGenerationState().second)
            assertFalse(CacheGeneration.purging.get())
        } finally {
            scope.cancel()
            CacheGeneration.current = null
            CacheGeneration.purging.set(false)
            settings.saveServerUrl("https://a.example.invalid")
        }
    }
}
