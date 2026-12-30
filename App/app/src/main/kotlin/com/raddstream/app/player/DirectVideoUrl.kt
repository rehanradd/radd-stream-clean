package com.raddstream.app.player

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * What text pasted into the search bar is — the answer to "is this a link to
 * play, or a title to search for", as a pure rule with no network, no store,
 * no clock. Only a direct video file over http(s) is playable here: a
 * YouTube address names a page whose file this player cannot open, and any
 * other http(s) address names a page this app never renders and never
 * opens. A title, a fragment, or anything without a scheme is the catalog
 * search's job.
 */
sealed interface PastedText {
    /** A direct video file the player can open at once: .mp4 or .m3u8 over http(s). */
    data class DirectVideo(val url: String, val title: String, val isHls: Boolean) : PastedText

    /** A YouTube address, which this player cannot open: no direct file behind it. */
    data object YouTube : PastedText

    /**
     * An http(s) address that is not a video file: a page. The app never
     * renders it and never opens it — the search screen says so plainly
     * and points back at the catalog.
     */
    data class PageLink(val url: String) : PastedText

    /** Anything else: a title, a fragment — the catalog search owns it. */
    data object NotAUrl : PastedText
}

fun classifyPastedText(raw: String): PastedText {
    if (raw.length > 8192) return PastedText.NotAUrl
    val text = raw.trim()
    if (text.isBlank()) return PastedText.NotAUrl
    val uri = try {
        URI(text)
    } catch (_: Exception) {
        return PastedText.NotAUrl
    }
    val scheme = uri.scheme?.lowercase() ?: return PastedText.NotAUrl
    if (scheme != "http" && scheme != "https") return PastedText.NotAUrl
    val host = uri.host?.lowercase() ?: return PastedText.NotAUrl
    if (host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")) {
        return PastedText.YouTube
    }
    val path = uri.path?.lowercase() ?: return PastedText.NotAUrl
    val isHls = path.endsWith(".m3u8") ||
        path.endsWith("/master.txt") || path.endsWith("/playlist.txt")
    val directSuffixes = listOf(
        ".mp4", ".m4v", ".mkv", ".webm", ".mov", ".avi", ".ts",
        ".m2ts", ".mts", ".mpg", ".mpeg", ".3gp", ".flv", ".wmv",
        ".ogv", ".mpd",
    )
    if (!isHls && directSuffixes.none { path.endsWith(it) }) {
        return PastedText.PageLink(url = text)
    }
    return PastedText.DirectVideo(url = text, title = directVideoTitle(text), isHls = isHls)
}

/** The file name at the end of the address, decoded; "Video link" when there is none. */
fun directVideoTitle(url: String): String {
    val segment = try {
        URI(url).path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    } ?: return "Video"
    val decoded = try {
        URLDecoder.decode(segment, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        segment
    }
    return decoded.takeIf { it.isNotBlank() } ?: "Video"
}

/** True when the address names an HLS playlist rather than a single file.
 * Recipe-minted masters often hide as master.txt/playlist.txt (VIDOUT):
 * that exact basename is a playlist, never a progressive file. */
fun directVideoIsHls(url: String): Boolean = try {
    val path = URI(url).path?.lowercase().orEmpty()
    path.endsWith(".m3u8") || path.endsWith("/master.txt") || path.endsWith("/playlist.txt")
} catch (_: Exception) {
    false
}

/** True when the address names a DASH manifest (`.mpd` path —
 * a query token naming mpd on a file address proves nothing). */
fun directVideoIsDash(url: String): Boolean = try {
    URI(url).path?.lowercase().orEmpty().endsWith(".mpd")
} catch (_: Exception) {
    false
}

/** Protocol truth for a minted/direct URL: server word first, URL second.
 * Aliases match the recipe wire ("manifest"/"m3u8" = HLS, "mkv" =
 * progressive) — an alias read as unknown fell to the URL guess and a
 * minted master on an extensionless address was declared progressive.
 * A `.mpd` address with no declared word is DASH, never the
 * progressive fallback: the MPD met the file reader (play) and
 * the file saver (download) as if it were an MP4. */
fun directVideoProtocol(url: String, declared: String?): String =
    when (declared?.trim()?.lowercase()?.substringBefore(';')?.trim()) {
        "hls", "m3u8", "manifest", "apple_hls",
        "application/vnd.apple.mpegurl", "application/x-mpegurl" -> "hls"
        "dash", "mpd", "mpeg_dash", "dash_manifest",
        "application/dash+xml", "application/mpd" -> "dash"
        "progressive", "file", "direct", "mp4", "m4v", "mkv", "webm", "mov",
        "avi", "ts", "m2ts", "mts", "mpg", "mpeg", "3gp", "flv", "wmv", "ogv",
        "video/mp4", "video/x-matroska", "video/webm", "video/quicktime",
        "video/x-msvideo", "video/mp2t", "video/mpeg", "video/3gpp",
        "video/x-flv", "video/x-ms-wmv", "video/ogg" -> "progressive"
        else -> when {
            directVideoIsHls(url) -> "hls"
            directVideoIsDash(url) -> "dash"
            // Batch B: extensionless and undeclared stays
            // unknown, never guessed HLS or progressive.
            else -> {
                val path = try {
                    URI(url).path?.lowercase().orEmpty()
                } catch (_: Exception) {
                    ""
                }
                if (listOf(
                        ".mp4", ".m4v", ".mkv", ".webm", ".mov",
                        ".avi", ".ts", ".m2ts", ".mts", ".mpg", ".mpeg",
                        ".3gp", ".flv", ".wmv", ".ogv",
                    ).any { path.endsWith(it) }
                ) {
                    "progressive"
                } else {
                    "unknown"
                }
            }
        }
    }

/**
 * The mime truth for a minted/direct URL: manifest mime for playlists,
 * the container's own mime for progressive files. A minted MKV was
 * declared "video/mp4" — the player sniffs bytes so it played, but
 * download/cast classification believed the label. Extensionless
 * progressive keeps mp4 as the least-wrong label (sniffing decides).
 */
fun directVideoMime(url: String, declaredProtocol: String? = null): String =
    when (directVideoProtocol(url, declaredProtocol)) {
        "hls" -> "application/vnd.apple.mpegurl"
        "dash" -> "application/dash+xml"
        // Unknown shape claims no container MIME; sniffing decides.
        "unknown" -> "application/octet-stream"
        else -> {
            val path = try {
                URI(url).path?.lowercase().orEmpty()
            } catch (_: Exception) {
                ""
            }
            when {
                path.endsWith(".mkv") -> "video/x-matroska"
                path.endsWith(".webm") -> "video/webm"
                path.endsWith(".mov") -> "video/quicktime"
                path.endsWith(".ts") || path.endsWith(".m2ts") ||
                    path.endsWith(".mts") -> "video/mp2t"
                path.endsWith(".avi") -> "video/x-msvideo"
                path.endsWith(".mpg") || path.endsWith(".mpeg") -> "video/mpeg"
                path.endsWith(".3gp") -> "video/3gpp"
                path.endsWith(".flv") -> "video/x-flv"
                path.endsWith(".wmv") -> "video/x-ms-wmv"
                path.endsWith(".ogv") -> "video/ogg"
                else -> "video/mp4"
            }
        }
    }
