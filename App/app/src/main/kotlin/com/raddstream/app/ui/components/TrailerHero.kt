package com.raddstream.app.ui.components

import android.annotation.SuppressLint
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.raddstream.app.images.ImageSurface
import java.net.URI

/**
 * Lane 4 (23 Dec 2026): Detail trailer hero rendering.
 *
 * Panel truth: global `detail{trailer_enabled,trailer_autoplay,
 * trailer_muted,hero_mode}` (see AppDesignTokens) + per-title
 * `trailer_url`. Only a recognised HTTPS embed (YouTube / Vimeo) is
 * ever loaded in the WebView; anything else, a load error, or a
 * WebView that cannot be created falls back to the poster/backdrop
 * the caller supplies — the hero never crashes and never goes blank.
 */
object TrailerEmbed {
    private val youtubeIdRe = Regex("^[A-Za-z0-9_-]{6,20}$")
    private val vimeoIdRe = Regex("^[0-9]{5,15}$")

    fun youtubeId(raw: String?): String? {
        val url = raw?.trim().orEmpty()
        if (url.isEmpty()) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() != "https") return null
        val host = uri.host?.lowercase() ?: return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        val candidate = when {
            host == "youtu.be" -> segments.firstOrNull()
            host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") -> {
                if (segments.firstOrNull() in setOf("embed", "shorts", "live", "v")) {
                    segments.getOrNull(1)
                } else {
                    uri.rawQuery.orEmpty().split('&')
                        .firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                }
            }
            else -> null
        }
        return candidate?.takeIf { youtubeIdRe.matches(it) }
    }

    fun vimeoId(raw: String?): String? {
        val url = raw?.trim().orEmpty()
        if (url.isEmpty()) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() != "https") return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "vimeo.com" && !host.endsWith(".vimeo.com")) return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        val candidate = if (segments.firstOrNull() == "video") {
            segments.getOrNull(1)
        } else {
            segments.firstOrNull()
        }
        return candidate?.takeIf { vimeoIdRe.matches(it) }
    }

    /** Embed URL honouring panel autoplay/muted, or null = use poster fallback. */
    fun embedUrl(raw: String?, autoplay: Boolean, muted: Boolean): String? {
        youtubeId(raw)?.let { id ->
            return "https://www.youtube-nocookie.com/embed/$id" +
                "?autoplay=${if (autoplay) 1 else 0}&mute=${if (muted) 1 else 0}" +
                "&playsinline=1&rel=0&modestbranding=1&controls=1"
        }
        vimeoId(raw)?.let { id ->
            return "https://player.vimeo.com/video/$id" +
                "?autoplay=${if (autoplay) 1 else 0}&muted=${if (muted) 1 else 0}" +
                "&playsinline=1&title=0&byline=0"
        }
        return null
    }

    /** Navigation allowlist for the trailer WebView: embed hosts only. */
    fun hostAllowed(raw: String?): Boolean {
        val uri = runCatching { URI(raw?.trim().orEmpty()) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") ||
            host == "youtu.be" || host == "vimeo.com" || host.endsWith(".vimeo.com") ||
            host.endsWith(".googlevideo.com") || host.endsWith(".ytimg.com") ||
            host.endsWith(".ggpht.com") || host.endsWith(".vimeocdn.com")
    }
}

/**
 * Trailer surface for the Detail hero. [autoplay] off = poster first
 * with a play disc (tap starts, with sound unless [muted]); autoplay
 * on = muted-by-config embed starts at once. Any failure paints
 * [fallback] (the backdrop/poster hero) instead.
 *
 * [onFallbackChanged] reports the moment [fallback] takes over (and
 * when it stops), so the caller can hide anything that would repeat
 * what the fallback already shows — the Detail hero's title overlay
 * over its poster-header fallback painted and spoke the title and
 * meta twice. A load failure reports at once, in the same state
 * change that swaps in the fallback, so no frame shows both.
 */
@Composable
fun TrailerHeroSurface(
    trailerUrl: String?,
    posterUrl: String?,
    title: String,
    autoplay: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier,
    onFallbackChanged: (Boolean) -> Unit = {},
    fallback: @Composable () -> Unit,
) {
    val embed = remember(trailerUrl, autoplay, muted) {
        TrailerEmbed.embedUrl(trailerUrl, autoplay, muted)
    }
    var started by remember(trailerUrl, autoplay) { mutableStateOf(autoplay) }
    var failed by remember(trailerUrl) { mutableStateOf(false) }
    val fallbackShown = embed == null || failed
    // Covers the no-embed entry and a trailer change resetting the
    // failure; the load-failure path below reports immediately.
    LaunchedEffect(fallbackShown) { onFallbackChanged(fallbackShown) }
    if (fallbackShown) {
        fallback()
        return
    }
    Box(modifier = modifier.testTag("detail-trailer-hero")) {
        if (!started) {
            CatalogImage(
                url = posterUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                surface = ImageSurface.Hero,
                fallbackLabel = null,
                fallbackTone = FallbackTone.Hero,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { started = true }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Play trailer for $title"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "▶",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "Trailer",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 64.dp, end = 16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        } else {
            TrailerWebView(
                embedUrl = embed,
                autoplay = autoplay,
                onFailed = {
                    if (!failed) {
                        failed = true
                        // Same change as the fallback swap: the
                        // caller's overlay hides before the next
                        // frame, never over the fallback header.
                        onFallbackChanged(true)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TrailerWebView(
    embedUrl: String,
    autoplay: Boolean,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var webView by remember(embedUrl) { mutableStateOf<WebView?>(null) }
    DisposableEffect(embedUrl) {
        onDispose {
            runCatching {
                webView?.stopLoading()
                webView?.loadUrl("about:blank")
                webView?.destroy()
            }
            webView = null
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            runCatching {
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportMultipleWindows(false)
                        // Autoplay is a panel decision; a tap-to-play
                        // trailer already had its user gesture.
                        mediaPlaybackRequiresUserGesture = false
                        loadsImagesAutomatically = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            request?.deny()
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val url = request?.url?.toString()
                            return !(url == "about:blank" || TrailerEmbed.hostAllowed(url))
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) onFailed()
                        }
                    }
                    loadUrl(embedUrl)
                }
            }.getOrElse {
                onFailed()
                WebView(ctx)
            }.also { webView = it }
        },
        update = { view ->
            if (view.url.isNullOrBlank() && !autoplay) {
                runCatching { view.loadUrl(embedUrl) }
            }
        },
    )
}
