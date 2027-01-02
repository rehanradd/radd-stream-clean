package com.raddstream.app.http

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import com.raddstream.app.network.diagnosticsTimingInterceptor

/**
 * Lane B (24 Dec 2026, APK4423): the player's HTTP stack is OkHttp — the
 * same transport the mint, the probe and the downloader already use.
 *
 * Before this the player alone rode HttpURLConnection
 * (DefaultHttpDataSource) while every path that PROVED a copy (mint
 * steps, Range probe, segmented/HLS download) rode OkHttp. Same copy
 * downloaded and played from disk, Live HLS played, yet streaming sat
 * black at every band: the one unproven stack was the one on screen.
 * Redirects (incl. cross-protocol), per-request headers across a 302,
 * Range shaping and TLS now behave identically on every path, so a
 * probe PASS means the player presents the same request.
 *
 * One shared client: connection pool and dispatcher are process-wide,
 * per-host cap raised above OkHttp's default 5 so video + separate
 * audio + subtitle + ABR variant requests to one host never queue
 * behind each other before the first frame. Timeouts keep the old
 * media budgets (15 s connect, 60 s between bytes — a cold resolve
 * measured 47 s). No HTTP cache: CacheDataSource layers own caching,
 * and a second cache could serve a stale manifest.
 */
@OptIn(UnstableApi::class)
object MediaHttpDataSource {

    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 60_000

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .writeTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .cookieJar(SessionCookieJar.shared)
            // Batch E: a redirect hop is a new leg; strip the
            // origin Cookie/Authorization cross-host or on an
            // https-to-http downgrade unless exact-registered.
            .addNetworkInterceptor(SensitiveRedirectGuard())
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            // Every-door debug capture: player manifest/segment/
            // progressive requests were invisible before this.
            .apply { diagnosticsTimingInterceptor("media")?.let { addInterceptor(it) } }
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 64
                    maxRequestsPerHost = 16
                },
            )
            // Lane B speed: OkHttp's default pool keeps only 5 idle
            // connections, so video+audio+subtitle+ABR+preload and
            // the mint race (recipeClient shares this pool) evicted
            // each other's warm TLS connections and re-handshook on
            // seek / variant switch / next episode. 12 idle covers
            // the parallel legs one host actually carries.
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .build()
    }

    /** The shared client itself, for direct playlist/text fetches that
     *  must present the player's exact identity (jar, redirects, UA). */
    fun directClient(): OkHttpClient = client

    /**
     * Lane B first-frame: the recipe mint/probe client, derived
     * from the player's client so both share ONE connection pool
     * and dispatcher. The probe's DNS+TCP+TLS connection to the
     * winning CDN is then the player's first connection instead
     * of being thrown away and re-handshaken after the crown
     * (300-900 ms on mobile). Only redirect handling and the
     * mint timeouts differ: the engine follows redirects itself
     * so a `follow_redirects: false` step sees the 3xx.
     */
    private val recipeClient: OkHttpClient by lazy {
        client.newBuilder()
            // Mint steps are their own door, not player media.
            .apply {
                interceptors().clear()
                diagnosticsTimingInterceptor("mint")?.let { addInterceptor(it) }
            }
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun recipeClient(): OkHttpClient = recipeClient

    /** A fresh factory over the shared client, brand UA as the default. */
    fun factory(userAgent: String): HttpDataSource.Factory =
        OkHttpDataSource.Factory(client).setUserAgent(userAgent)
}
