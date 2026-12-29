package com.raddstream.app.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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

    /** Embed URL for a started trailer: a poster tap (or panel
     *  autoplay) must play at once, never load a paused embed that
     *  needs a second tap inside the WebView. */
    fun startedEmbedUrl(raw: String?, muted: Boolean): String? =
        embedUrl(raw, autoplay = true, muted = muted)

    /** Base URL for the wrapper page, so the embed gets a real
     *  referer/origin. Loading the YouTube embed URL directly in a
     *  WebView sends no referer and YouTube answers a black
     *  "Error 153 / player configuration error" page inside the
     *  frame — a main-frame load that "succeeded", so the old
     *  onReceivedError fallback never fired (APK4673 black hero). */
    fun embedBaseUrl(embedUrl: String): String =
        if (embedUrl.contains("player.vimeo.com")) "https://player.vimeo.com/"
        else "https://www.youtube-nocookie.com/"

    /**
     * Wrapper page for a started trailer. YouTube rides the IFrame
     * API so an unavailable / embed-disabled / age-gated video
     * reports onError to the bridge and the caller falls back to
     * poster art instead of painting YouTube's black error page.
     * onReady is the first moment the WebView may become visible.
     * The video id is already validated by [youtubeId]; it is
     * never raw page input. Vimeo keeps a plain iframe (its page
     * finish is the ready signal).
     */
    fun embedHtml(raw: String?, muted: Boolean): String? {
        youtubeId(raw)?.let { id ->
            val mute = if (muted) 1 else 0
            return """
                <!doctype html><html><head><meta name="viewport"
                content="width=device-width,initial-scale=1">
                <style>html,body{margin:0;padding:0;background:transparent;height:100%}
                #p{position:absolute;inset:0;width:100%;height:100%}</style></head>
                <body><div id="p"></div>
                <script src="https://www.youtube.com/iframe_api"></script>
                <script>
                function onYouTubeIframeAPIReady(){
                  new YT.Player('p',{videoId:'$id',
                    playerVars:{autoplay:1,mute:$mute,playsinline:1,rel:0,
                      modestbranding:1,controls:1,enablejsapi:1,
                      origin:'https://www.youtube-nocookie.com'},
                    events:{
                      onReady:function(e){RaddTrailer.onReady();e.target.playVideo();},
                      onError:function(e){RaddTrailer.onError(String(e.data));}
                    }});
                }
                </script></body></html>
            """.trimIndent()
        }
        val embed = startedEmbedUrl(raw, muted) ?: return null
        val src = embed.replace("&", "&amp;").replace("\"", "&quot;")
        return """
            <!doctype html><html><head><meta name="viewport"
            content="width=device-width,initial-scale=1">
            <style>html,body{margin:0;padding:0;background:transparent;height:100%}
            iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style></head>
            <body><iframe src="$src" referrerpolicy="strict-origin-when-cross-origin"
            allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe>
            </body></html>
        """.trimIndent()
    }

    /** YouTube/Vimeo error-page words: a second net under the
     *  IFrame onError bridge, for a directly loaded embed page. */
    fun pageTextIsEmbedError(text: String?): Boolean {
        val lower = text.orEmpty().lowercase()
        return listOf(
            "video unavailable", "this video is unavailable",
            "error 153", "player configuration error",
            "embedding is disabled", "watch this video on youtube",
            "sign in to confirm your age", "this video is private",
            "playback on other websites has been disabled",
        ).any { it in lower }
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
 */
@Composable
fun TrailerHeroSurface(
    trailerUrl: String?,
    posterUrl: String?,
    title: String,
    autoplay: Boolean,
    muted: Boolean,
    /** Mockup Detail: false = no centre disc / Trailer pill; poster tap starts. */
    showChrome: Boolean = true,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    val embed = remember(trailerUrl, muted) {
        TrailerEmbed.startedEmbedUrl(trailerUrl, muted)
    }
    var started by remember(trailerUrl, autoplay) { mutableStateOf(autoplay) }
    var failed by remember(trailerUrl) { mutableStateOf(false) }
    // APK4673: the WebView stays invisible over the poster until
    // the player itself reports ready — a black loading/error
    // frame is never the hero the viewer sees.
    var playerReady by remember(trailerUrl) { mutableStateOf(false) }
    if (embed == null || failed) {
        fallback()
        return
    }
    Box(modifier = modifier.testTag("detail-trailer-hero")) {
        if (!started) {
            CatalogImage(
                url = posterUrl,
                contentDescription = null,
                modifier = if (showChrome) Modifier.fillMaxSize() else Modifier.fillMaxSize()
                    .clickable { started = true }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Play trailer for $title"
                    },
                contentScale = ContentScale.Crop,
                surface = ImageSurface.Hero,
                fallbackLabel = null,
                fallbackTone = FallbackTone.Hero,
            )
            if (showChrome) Box(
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
            if (showChrome) Text(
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
            // Poster art under the (invisible-until-ready) player:
            // loading and embed errors read as the title's own art,
            // never a black rectangle.
            fallback()
            TrailerWebView(
                trailerUrl = trailerUrl,
                embedUrl = embed,
                muted = muted,
                onReady = { playerReady = true },
                onFailed = { failed = true },
                modifier = Modifier.fillMaxSize()
                    .alpha(if (playerReady) 1f else 0f),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TrailerWebView(
    trailerUrl: String?,
    embedUrl: String,
    muted: Boolean,
    onReady: () -> Unit,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var webView by remember(embedUrl) { mutableStateOf<android.view.View?>(null) }
    DisposableEffect(embedUrl) {
        onDispose {
            runCatching {
                (webView as? WebView)?.stopLoading()
                (webView as? WebView)?.removeJavascriptInterface("RaddTrailer")
                (webView as? WebView)?.loadUrl("about:blank")
                (webView as? WebView)?.destroy()
            }
            webView = null
        }
    }
    // Keyed on the embed: a mute/embed change must build a fresh
    // WebView, never leave the destroyed one on screen.
    key(embedUrl) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            runCatching {
                WebView(ctx).apply {
                    // Transparent until ready: the poster beneath is
                    // the loading picture, not a black void.
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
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
                    val main = Handler(Looper.getMainLooper())
                    var ready = false
                    fun markReady() {
                        if (!ready) {
                            ready = true
                            main.post { onReady() }
                        }
                    }
                    fun markFailed() {
                        main.post { onFailed() }
                    }
                    // No ready signal in time = the embed is stuck
                    // (blocked script, dead network, silent error):
                    // fall back to poster art instead of holding a
                    // black hero forever.
                    val self = this
                    main.postDelayed({ if (!ready && webView === self) markFailed() }, 12_000L)
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onReady() = markReady()

                            @JavascriptInterface
                            fun onError(code: String?) = markFailed()
                        },
                        "RaddTrailer",
                    )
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
                            if (request?.isForMainFrame == true) markFailed()
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?,
                        ): Boolean {
                            runCatching { view?.destroy() }
                            markFailed()
                            return true
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: WebResourceResponse?,
                        ) {
                            if (request?.isForMainFrame == true &&
                                (errorResponse?.statusCode ?: 0) >= 400
                            ) {
                                markFailed()
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            // Vimeo has no bridge in the wrapper: its
                            // page finish is the ready signal. YouTube
                            // waits for the IFrame API onReady, and a
                            // directly loaded error page is caught by
                            // its own words as a second net.
                            if (embedUrl.contains("player.vimeo.com")) {
                                markReady()
                                return
                            }
                            view?.evaluateJavascript(
                                "(function(){return document.body?document.body.innerText:''})()",
                            ) { value ->
                                if (TrailerEmbed.pageTextIsEmbedError(value)) {
                                    markFailed()
                                }
                            }
                        }
                    }
                    val html = TrailerEmbed.embedHtml(trailerUrl, muted)
                    if (html == null) {
                        markFailed()
                    } else {
                        loadDataWithBaseURL(
                            TrailerEmbed.embedBaseUrl(embedUrl),
                            html,
                            "text/html",
                            "utf-8",
                            null,
                        )
                    }
                }
            }.getOrElse {
                Handler(Looper.getMainLooper()).post { onFailed() }
                android.view.View(ctx)
            }.also { webView = it }
        },
    )
    }
}
