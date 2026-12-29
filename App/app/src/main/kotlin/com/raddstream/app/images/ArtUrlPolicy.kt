package com.raddstream.app.images

import java.net.URI

/**
 * Phase 7 (M4): which image URLs the app may fetch directly.
 *
 * The catalog's art already travels through the server: `redact.public_art_value`
 * wraps any non-public-CDN poster/backdrop into `/api/v1/art?id=<signed>&k=…`, so
 * a catalog row never hands Coil a scraper's upstream address in the first place.
 * This policy is the client-side second lock on the same door — the one place art
 * loads ([CatalogImage]) refuses any URL that is not our own server, a public
 * image CDN, or a neutral upload host, and paints the fallback card instead.
 *
 * Fail OPEN while the configured server host is still loading (`serverHost == null`):
 * the server already vets catalog art, so the loading window only skips this
 * defense-in-depth check — it never invents an address, and a null host is a
 * loading state, not a reason to blank every poster on first launch.
 *
 * A relative URL is never allowed: the server always sends absolute art URLs on
 * real requests, so a relative one is a row the server did not vet.
 */
object ArtUrlPolicy {

    /**
     * The public image CDNs the server's art proxy passes through untouched
     * (`redact.PUBLIC_IMAGE_HOSTS`) — mirrors, not inventions; a host leaves
     * this list only when the server's list does.
     */
    val PUBLIC_IMAGE_HOSTS: Set<String> = setOf(
        "image.tmdb.org",
        "image.themoviedb.org",
        "www.themoviedb.org",
        "m.media-amazon.com",
        "assets-in.bmscdn.com",
        "i.ytimg.com",
        "encrypted-tbn0.gstatic.com",
        "occ-0-5264-3647.1.nflxso.net",
        "resizing.flixster.com",
        // Cast photos from the server's keyless Wikipedia person
        // fallback (/api/v1/person). Missing here, Coil refused every
        // Wikimedia face and the cast row / actor page fell back to
        // initials even when the endpoint returned a photo (3496:
        // Junko Takeuchi). Mirrors redact.PUBLIC_IMAGE_HOSTS.
        "upload.wikimedia.org",
        // Lane4: Wikipedia pageimage thumbs live on thumb.wikimedia.org
        // (the API-picked size); upload.* alone refused every filled
        // cast photo and the row fell back to initials.
        "thumb.wikimedia.org",
        // Lane4: TVmaze keyless cast fill person photos.
        "static.tvmaze.com",
        "s4.anilist.co",
        // APK4503 live Home proof: Kota Factory poster is served from
        // images.ottplay.com; refusing it blanked a real poster tile.
        "images.ottplay.com",
    )

    /** Neutral upload hosts the catalog legitimately points art at. */
    val NEUTRAL_UPLOAD_HOSTS: Set<String> = setOf(
        "i.imgur.com",
        "iili.io",
        "imgurworld.top",
        "catimages.org",
        "i.imageflix.cam",
    )

    private const val GOOGLE_USER_CONTENT_SUFFIX = ".googleusercontent.com"

    /**
     * The public image proxy poster loads route through
     * ([PosterUrlPolicy.wsrvFor]): a free resize proxy, not a catalog
     * source. It is NOT in [PUBLIC_IMAGE_HOSTS] — that list mirrors the
     * server's `redact.PUBLIC_IMAGE_HOSTS`, and the server never sees a
     * wsrv.nl URL (it only ever serves TMDB URLs or its own `/api/v1/art`
     * handles). The proxy only ever fetches the public CDN or neutral
     * upload URL the app would otherwise fetch directly, so it learns
     * nothing new — and the app never builds a wsrv URL from a signed art
     * handle or a scraper upstream address. A lookalike host
     * (wsrv.nl.evil.com) is still refused: this is an exact-host match,
     * like the rest.
     */
    val IMAGE_PROXY_HOSTS: Set<String> = setOf("wsrv.nl")

    /**
     * Bundled Home seed art (Nov 2026): the poster/backdrop files shipped
     * inside the APK for the first-open Home (`bundled_home.json` +
     * `bundled_posters/` in assets). The prefix is pinned to that one
     * directory on purpose — a `file:` URL anywhere else is still refused
     * below, so a row can never smuggle a local path past this policy.
     * `..` segments are refused too: an asset URI is an address the app
     * itself authored, and a traversal in one is not an address at all.
     */
    const val BUNDLED_ASSET_PREFIX = "file:///android_asset/bundled_posters/"

    /** True when [url] names a bundled seed image inside this APK. */
    fun isBundledAsset(url: String?): Boolean {
        val clean = url?.trim() ?: return false
        return clean.startsWith(BUNDLED_ASSET_PREFIX) && ".." !in clean
    }

    /** The asset path inside the APK for a bundled seed image, or null. */
    fun bundledAssetPath(url: String?): String? =
        url?.trim()?.takeIf { isBundledAsset(it) }
            ?.removePrefix("file:///android_asset/")

    /**
     * A root-relative art handle (`/api/v1/art?id=…`, minted when the
     * server had no base URL to absolutize with) resolved against the
     * configured server. Anything else passes through untouched: an
     * absolute URL is already an address, and a relative non-art path is
     * still refused by [isAllowed] rather than guessed into a fetch.
     */
    /** Relative art handle still waiting for the configured server URL. */
    fun isRelativeArtWaiting(url: String?, serverUrl: String?): Boolean =
        url?.trim()?.startsWith("/api/v1/art") == true && serverUrl.isNullOrBlank()

    fun resolveArtUrl(url: String?, serverUrl: String?): String? {
        val clean = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (!clean.startsWith("/api/v1/art")) return clean
        val base = serverUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return clean
        return base + clean
    }

    /**
     * True when Coil may fetch [url]: our server, a public CDN, or a neutral
     * upload host. [ourHosts] is every host this app owns (the shipped
     * default, the primary, the fallback): art handles are minted with the
     * server's public base, which is not always the host this install is
     * configured with — refusing our own other host blanked Recently
     * added / Pick 3 posters while TMDB-backed Movies loaded (3472).
     */
    fun isAllowed(url: String?, serverHost: String?, ourHosts: Collection<String> = emptyList()): Boolean =
        isAllowed(url, serverHost, ourHosts, depth = 0)

    private fun isAllowed(
        url: String?,
        serverHost: String?,
        ourHosts: Collection<String>,
        depth: Int,
    ): Boolean {
        // Crash scan 29 Dec: a crafted proxy URL nesting itself must
        // refuse, never recurse until the stack dies in composition.
        if (depth > 4) return false
        if (url.isNullOrBlank()) return false
        // Bundled art is not a fetch at all: the bytes are already on the
        // device, inside this APK, so no host is ever contacted and the
        // scheme/host checks below do not apply to it.
        if (isBundledAsset(url)) return true
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (serverHost != null && host == serverHost.lowercase().trimEnd('.')) return true
        if (ourHosts.any { it.trim().lowercase().trimEnd('.') == host }) return true
        if (host in PUBLIC_IMAGE_HOSTS) return true
        if (host in IMAGE_PROXY_HOSTS) {
            // Malformed % escape in a scraped poster URL threw
            // IllegalArgumentException out of image composition.
            val inner = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("url=") }
                ?.removePrefix("url=")
                ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                ?.let { if (it.startsWith("http")) it else "https://$it" }
            return inner != null && isAllowed(inner, serverHost, ourHosts, depth + 1)
        }
        if (host in NEUTRAL_UPLOAD_HOSTS) return true
        if (host == "googleusercontent.com" || host.endsWith(GOOGLE_USER_CONTENT_SUFFIX)) return true
        return false
    }

    /** Live logos: https public host only, never LAN/localhost/private IP. */
    fun isAllowedLogo(url: String?): Boolean {
        val uri = runCatching { URI(url?.trim()) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() != "https") return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan")) return false
        val parts = host.split('.').map { it.toIntOrNull() }
        if (parts.size == 4 && parts.all { it != null }) {
            val a = parts[0]!!; val b = parts[1]!!
            if (a == 10 || a == 127 || a == 0 || (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) || (a == 169 && b == 254)) return false
        }
        return '.' in host
    }

    /** The host of a configured server URL (`https://raddstream.duckdns.org` → that host), or null. */
    fun hostOf(serverUrl: String?): String? {
        if (serverUrl.isNullOrBlank()) return null
        return runCatching { URI(serverUrl.trim()).host?.lowercase()?.trimEnd('.') }.getOrNull()
    }
}
