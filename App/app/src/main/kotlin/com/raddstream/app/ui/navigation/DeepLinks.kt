package com.raddstream.app.ui.navigation

import com.raddstream.app.brand.Brand

/**
 * The deep links this app opens and shares, in one place — so a URI built
 * for sharing, a URI the manifest accepts, and a URI the NavGraph matches
 * can never drift apart.
 *
 * The scheme is the brand's (`Brand.deepLinkScheme`, `radd` today); the
 * manifest accepts any path under it, and the NavGraph matches the same
 * patterns below. A stream link carries the server's OPAQUE HANDLE, never
 * an address — the same rule as [Screen.Player]: the handle resolves
 * against our own redirector at playback time.
 *
 * [parse] is the contract check: it answers what a URI means, so a test can
 * pin the shapes the NavGraph implements. [MainActivity] calls it for
 * every incoming `radd://` VIEW intent, and the graph routes what it returns —
 * or the dead-link destination when it returns nothing. A stream link is
 * routed by the graph's deep-link effect (premium Live TV gate first),
 * never by a navDeepLink pattern on the player destination.
 */
sealed interface DeepLink {
    data class Detail(val postId: Int) : DeepLink
    data class Stream(val streamId: String, val title: String) : DeepLink
    data class Browse(val type: String?) : DeepLink
}

object DeepLinks {

    /** The link a share sends: the title's own page inside this app. */
    fun detailUri(postId: Int): String = Brand.deepLinkUri("detail/$postId")

    /**
     * The link a share actually sends (14 Dec 2026): https on the shipped
     * server base, not the bare custom scheme — chat apps linkify https
     * and a recipient without the app lands on a real host instead of a
     * dead `radd://` string. [parse] accepts this shape back, and the
     * manifest claims the same host/paths, so an installed app opens it.
     */
    fun shareDetailUri(postId: Int): String = "${shareBase()}/detail/$postId"

    /** Share form of [streamUri]: same handle/title, https base. */
    fun shareStreamUri(streamId: String, title: String): String =
        "${shareBase()}/stream/${encodeRouteArg(streamId)}/${encodeRouteArg(title)}"

    // Host root only: defaultServerUrl carries a catalog path prefix
    // (/sample) but the manifest claims /detail|stream|browse at root,
    // so a share built on the full base never matched an intent filter
    // (Luna audit 2026-12-26, verified). Legacy prefixed links still
    // parse below so already-shared URLs keep opening.
    private fun shareBase(): String {
        val base = Brand.defaultServerUrl.trim().trimEnd('/')
            .takeIf { it.startsWith("https://") }
            ?: Brand.gatewayDiscoveryUrl.trim().trimEnd('/')
        val hostEnd = base.indexOf('/', "https://".length)
        return if (hostEnd < 0) base else base.substring(0, hostEnd)
    }

    private fun legacySharePrefix(): String =
        Brand.defaultServerUrl.trim().trimEnd('/') + "/"

    /** The link that opens the player for one stream handle. */
    fun streamUri(streamId: String, title: String): String =
        Brand.deepLinkUri("stream/${encodeRouteArg(streamId)}/${encodeRouteArg(title)}")

    fun browseUri(type: String?): String = Brand.deepLinkUri("browse/${type ?: "all"}")

    /** True only for an https URI on our own share host. */
    fun isOurShareUri(uri: String): Boolean =
        uri.startsWith("${shareBase()}/") ||
            uri.startsWith(legacySharePrefix())

    fun parse(uri: String): DeepLink? {
        val prefix = "${Brand.deepLinkScheme}://"
        val sharePrefix = "${shareBase()}/"
        val legacyPrefix = legacySharePrefix()
        val path = when {
            uri.startsWith(prefix) -> uri.removePrefix(prefix)
            legacyPrefix != sharePrefix && uri.startsWith(legacyPrefix) ->
                uri.removePrefix(legacyPrefix)
            // Only our own share host: a foreign https link is not ours
            // to route, however detail-shaped its path looks.
            uri.startsWith(sharePrefix) -> uri.removePrefix(sharePrefix)
            else -> return null
        }
        // Exact shapes only: extra segments, non-positive ids, and
        // unbounded handle/title/type are spoof surface, not links
        // this app ever shares (share*Uri above emits exactly these).
        // Chat apps/browsers append ?utm=... / #fragment to shared
        // links; without stripping, detail/123?utm=x failed toIntOrNull
        // and a good share landed on the dead-link screen.
        val cleanPath = path.substringBefore('?').substringBefore('#')
        val segments = cleanPath.trimStart('/').trimEnd('/')
            .split("/").map { decodeRouteArg(it) }
        return when (segments.firstOrNull()) {
            "detail" -> if (segments.size == 2) {
                segments[1].toIntOrNull()?.takeIf { it > 0 }
                    ?.let { DeepLink.Detail(it) }
            } else null
            "stream" -> if (segments.size == 3 &&
                segments[1].isNotBlank() && segments[1].length <= 200 &&
                segments[1].none { it.isISOControl() } &&
                segments[2].isNotBlank() && segments[2].length <= 200 &&
                segments[2].none { it.isISOControl() }
            ) {
                DeepLink.Stream(segments[1], segments[2])
            } else {
                null
            }
            "browse" -> when {
                segments.size == 1 -> DeepLink.Browse(null)
                segments.size == 2 -> segments[1]
                    .takeIf {
                        it.isNotBlank() && it.length <= 40 &&
                            it.all { ch ->
                                ch.isLetterOrDigit() || ch == '_' ||
                                    ch == '-' || ch == ' '
                            }
                    }
                    ?.let { DeepLink.Browse(it) }
                else -> null
            }
            else -> null
        }
    }
}
