package com.raddstream.app.player

import com.google.gson.annotations.SerializedName
import java.net.URLEncoder
import com.raddstream.app.network.models.CoverageType
import com.raddstream.app.network.models.LinkAssessment
import com.raddstream.app.network.models.LinkClassification
import com.raddstream.app.network.models.Playability
import com.raddstream.app.network.models.SourceDetail
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.RecipePlan

/**
 * Client-side model of the backend **PlayBundle** contract
 * (`Fast_Fetch/API_V2.md` §5 — "an ordered, self-describing failover plan").
 *
 * The same shapes are produced by the v2 `POST /api/v2/play` endpoint and, for the current
 * v1 server, synthesized from the links the catalog already holds with
 * [PlaybackBundle.Companion.forStreamHandle] / [PlaybackBundle.Companion.forCandidates].
 * URL fields are plain strings so this file stays JVM-unit-testable; conversion to `MediaItem`
 * happens in `PlaybackMediaItemFactory.kt`.
 *
 * WHAT A URL FIELD ON THESE TYPES MEANS NOW: it is OUR OWN
 * `<server>/api/v1/stream?id=<handle>` redirector, and nothing else. The upstream address is
 * not on any type in this file, so no player, download, share or external hand-off can be
 * pointed at it — `ApiProvider.kt`'s same-origin guard is the second lock.
 *
 * Gson note (mirrors the Models.kt caveats in App/AGENTS.md §6): fields are nullable/defaulted
 * so a *partial* server payload never crashes the player. Unknown enum wire values decode to
 * `UNKNOWN` (API_V2 §10.5 requires clients to tolerate new enum values).
 */

/** Descriptor of the *print* (release) this rendition comes from — `cat_releases` slice. */
data class PrintInfo(
    @SerializedName("label") val label: String? = null,
    @SerializedName("resolution") val resolution: String? = null,
    @SerializedName("source_tag") val sourceTag: String? = null,
    @SerializedName("codec") val codec: String? = null,
    @SerializedName("hdr") val hdr: List<String> = emptyList(),
    @SerializedName("edition") val edition: String? = null,
    @SerializedName("quality_score") val qualityScore: Int = 0,
    @SerializedName("size_bytes") val sizeBytes: Long = 0L,
    /**
     * Same-copy size truth for THIS print's copy (23 Dec 2026):
     * the copy's own size and whether it is exact
     * (`copy_exact_not_per_band`) or an estimate. Player Keep and
     * preview carry it to the keep row, so an exact copy paints
     * exact at once instead of estimate until transport proves
     * it. Null = never named; nothing is borrowed from a twin.
     */
    @SerializedName("copy_size_bytes", alternate = ["copySizeBytes"])
    val copySizeBytes: Long? = null,
    @SerializedName("size_truth", alternate = ["sizeTruth"])
    val sizeTruth: String? = null,
    @SerializedName("watermarked") val watermarked: Boolean = false,
    @SerializedName("official_print") val officialPrint: Boolean = false,
    /** Audio codecs named by the print (e.g. ["dts","eac3"]) — used for device-capability hints. */
    @SerializedName("audio_codecs") val audioCodecs: List<String> = emptyList(),
) {
    /**
     * Short human label for the top-bar "playing" chip: the quality rung and how it was captured.
     * Session 121 (P-7): when nothing about the quality is known this returns "" — it used to
     * fall back to the print's `label`, which is the TITLE, so the player printed
     * "Quality: Ali Baba aur 40 Bhoot". A title is not a quality; saying nothing is.
     */
    fun summary(): String {
        val parts = listOfNotNull(
            resolution?.takeIf { it.isNotBlank() && it != "unknown" },
            sourceTag?.takeIf { it.isNotBlank() && it != "unknown" }?.replace('_', ' '),
            codec?.takeIf { it.isNotBlank() && it != "unknown" }?.uppercase(),
        )
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else ""
    }

    /**
     * Bitrate language in the viewer's words — the Netflix-style half of the label. Derived
     * from the descriptor fields the backend already ranks on (resolution, capture source,
     * whether the print is an official distribution copy), never from who hosts anything.
     * Null when the print names no resolution, because guessing a quality is worse than
     * saying nothing.
     */
    fun bitrateClass(): String? {
        val rung = resolution?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "unknown" }
            ?: return null
        val tag = sourceTag?.trim()?.lowercase().orEmpty()
        val camCopy = !officialPrint || watermarked || tag in CAM_TAGS
        return when (rung) {
            "2160p", "4k", "uhd" -> if (camCopy) "Normal quality" else "High quality"
            "1080p", "full hd" -> if (camCopy) "Normal quality" else "High quality"
            "720p", "hd" -> "Normal quality"
            "480p", "sd", "unknown_resolution" -> "Save data"
            else -> "Normal quality"
        }
    }

    /** Quality rung + bitrate class, e.g. "1080p · High bitrate". */
    fun qualityLine(): String =
        listOfNotNull(
            resolution?.takeIf { it.isNotBlank() && it != "unknown" },
            bitrateClass(),
        ).joinToString(" · ")

    private companion object {
        val CAM_TAGS = setOf("cam", "telesync", "telecine", "hdtc", "ppv")
    }
}

/** The concrete playable endpoint and its measured properties (`playback` block of §8.1). */
data class PlaybackInfo(
    /**
     * OUR OWN redirector — `/api/v1/stream?id=<handle>` on the server the app is connected to.
     * Nullable exactly as in the API_V2.md §8.1 annotated example: a rank can carry
     * `"play_url": null` when the link has no address of ours at all. Gson injects explicit
     * JSON nulls regardless of Kotlin nullability, so declaring this non-null would be a lie
     * that NPEs the first blank-check in failover.
     *
     * There is deliberately no field on this type that could hold an upstream URL: the server
     * stopped serving one, the model stopped declaring one, and an unknown JSON key is ignored.
     */
    @SerializedName("play_url") val playUrl: String? = null,
    /** The opaque handle [playUrl] resolves. The only identity a link has on the public edge. */
    @SerializedName("stream_id") val streamId: String? = null,
    /** Ours, in the viewer's words: "Fast direct" | "Standard". Never a hoster name. */
    @SerializedName("label") val label: String? = null,
    /** §8.3: true = this link breaks over cleartext. Never downgrade; skip if https impossible. */
    @SerializedName("requires_https") val requiresHttps: Boolean = false,
    @SerializedName("protocol") val protocol: String? = null, // hls | progressive | dash | html
    @SerializedName("container") val container: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
    @SerializedName("http_headers") val httpHeaders: Map<String, String> = emptyMap(),
    // Evidence-based flags, "null until probed" per §8.1 — null means unknown, not yes/no.
    @SerializedName("seekable") val seekable: Boolean? = null,
    @SerializedName("accepts_ranges") val acceptsRanges: Boolean? = null,
    @SerializedName("resumable") val resumable: Boolean = false,
    @SerializedName("cors_open") val corsOpen: Boolean = false,
    @SerializedName("expires_at") val expiresAt: Long? = null, // epoch seconds; null = durable
    @SerializedName("ephemeral") val ephemeral: Boolean = false,
    @SerializedName("score") val score: Int = 0,
    @SerializedName("kind") val kind: String? = null,
    @SerializedName("playability") val playabilityWire: String? = null,
    @SerializedName("drm") val drm: Map<String, String>? = null,
    /**
     * The runner-ups of OUR OWN rung, as handles only (`backup_handles` on the ladder).
     * They are never displayed: they exist so a 403 from one CDN becomes an instant,
     * silent hop at the same quality and the same position instead of an error dialog.
     */
    @SerializedName("backup_handles")
    val backupStreamIds: List<String> = emptyList(),
    /** 3849: host label for display (per-host verdicts), when the server sends one. */
    @SerializedName("host") val host: String? = null,
) {
    fun playabilityOrUnknown(): Playability = Playability.fromWire(playabilityWire)
    fun isHls(): Boolean =
        protocol?.lowercase() == "hls" || playUrl?.lowercase()?.contains(".m3u8") == true

    /**
     * The same question for the other manifest protocol. Mirrors [isHls] exactly — the server's
     * `protocol` word first, the address as corroboration second — because a rank can carry one
     * and not the other, and either alone is enough to know what reader the bytes need.
     */
    fun isDash(): Boolean =
        protocol?.lowercase() == "dash" || playUrl?.lowercase()?.contains(".mpd") == true

    /** URL rot guard: expires_at is epoch **seconds** in the wire contract. */
    fun isExpired(nowEpochMillis: Long): Boolean =
        expiresAt != null && nowEpochMillis / 1000L >= expiresAt!!
}

/**
 * G5 (9 Dec 2026): the ladder a bundle carries on its own — one rung per
 * distinct print resolution, best rank first — for a play with no staged
 * ladder (a deep link, or a bundle the detail screen never staged). The
 * director arms on this so Auto still owns the start instead of the
 * bundle's first rendition (the server's best, often 1080p) playing
 * unmodified. A rendition with no resolution band or no handle of ours
 * names no rung. Pure: no player, no network, JVM-testable.
 */
internal fun bundleLadderRungs(bundle: PlaybackBundle): List<LadderRung> =
    bundle.renditions.mapNotNull { rendition ->
        val band = rendition.print.resolution?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val streamId = rendition.playback.streamId?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        LadderRung(
            band = band,
            streamId = streamId,
            backupHandles = rendition.playback.backupStreamIds,
            label = rendition.playback.label,
            hostName = com.raddstream.app.player.recipe.RecipePlan.cleanHostName(rendition.playback.host),
            sizeBytes = rendition.print.sizeBytes.takeIf { it > 0L },
            // Same rendition, same copy: its print truth rides its rung.
            copySizeBytes = rendition.print.copySizeBytes,
            sizeTruth = rendition.print.sizeTruth,
            isHls = rendition.playback.isHls(),
        )
    }.distinctBy { it.band }

/**
 * The one staged rung that is this exact copy (23 Dec 2026): its
 * handle IS [handle], and its band is the band about to play when
 * the caller knows that band. Expanded in-manifest rungs share one
 * handle across bands, so a band miss stays unknown instead of
 * borrowing a twin band's size. No match stays unknown. Pure.
 */
internal fun sameHandleRung(
    rungs: List<LadderRung>,
    handle: String,
    band: String?,
): LadderRung? {
    val matches = rungs.filter { it.streamId == handle }
    val wanted = band?.trim()?.lowercase()
        ?.takeIf { it.isNotEmpty() && it != "unknown" && it != "unspecified" }
        ?: return matches.singleOrNull()
    return matches.firstOrNull {
        com.raddstream.app.player.recipe.RecipePlan.sameBandHeight(it.band, wanted)
    } ?: matches.singleOrNull()?.takeIf {
        // One rung, exact handle, band never named: still this copy.
        it.band.isBlank() || it.band == "unknown" || it.band == "unspecified"
    }
}

/**
 * Print for a saved copy playing from this device (23 Dec 2026):
 * its own known exact total (transport-proven exactTotalBytes, or
 * the completed file size) paints exact plain through the same
 * copy-exact truth every other print carries. No known exact
 * total stays unknown — never an estimate, never a twin copy's
 * or twin band's size. Pure.
 */
internal fun savedPrintInfo(exactTotalBytes: Long?): PrintInfo {
    val exact = exactTotalBytes?.takeIf { it > 0L }
    return PrintInfo(
        label = "Saved",
        sizeBytes = exact ?: 0L,
        copySizeBytes = exact,
        sizeTruth = exact?.let { "copy_exact_not_per_band" },
    )
}

/**
 * One persisted saved row, projected to the only facts a reopen
 * lookup may use (23 Dec 2026): its exact identities and its own
 * proven size. [completedSizeBytes] is set by the caller only for
 * a READY device row / COMPLETED keep row — a still-moving row's
 * denominator is an estimate and never lands here. Pure data.
 */
internal data class PersistedSavedCopy(
    val localUri: String? = null,
    val handle: String? = null,
    val sourceKey: String? = null,
    val exactTotalBytes: Long? = null,
    val completedSizeBytes: Long? = null,
)

/**
 * Reopen truth (23 Dec 2026): with nothing staged (process death,
 * history / deep-link local play), the exact saved copy is found
 * in the persisted store by exact identity only — its local URI,
 * its stream handle, or its keep source key. A twin copy or twin
 * band under another identity lends nothing, and no matching row
 * stays unknown honestly. The transport-proven exact total wins;
 * the READY completed size is the fallback. Two matched rows
 * naming different exact totals disagree, so the answer stays
 * unknown rather than picking one copy's size for another. Pure.
 */
internal fun persistedSavedExactTotal(
    copies: List<PersistedSavedCopy>,
    localUri: String? = null,
    handle: String? = null,
    sourceKey: String? = null,
): Long? {
    val wantUri = localUri?.trim()?.takeIf { it.isNotEmpty() }
    val wantHandle = handle?.trim()?.takeIf { it.isNotEmpty() }
    val wantKey = sourceKey?.trim()?.takeIf { it.isNotEmpty() }
    if (wantUri == null && wantHandle == null && wantKey == null) return null
    val matched = copies.filter { copy ->
        (wantUri != null && copy.localUri?.trim() == wantUri) ||
            (wantHandle != null && copy.handle?.trim() == wantHandle) ||
            (wantKey != null && copy.sourceKey?.trim() == wantKey)
    }
    if (matched.isEmpty()) return null
    val exacts = matched.mapNotNull { it.exactTotalBytes?.takeIf { total -> total > 0L } }
        .distinct()
    if (exacts.isNotEmpty()) return exacts.singleOrNull()
    val completed = matched.mapNotNull {
        it.completedSizeBytes?.takeIf { total -> total > 0L }
    }.distinct()
    return completed.singleOrNull()
}

/**
 * A persisted lookup that fails (a store read error on reopen)
 * stays unknown and never crashes or holds back play. Only
 * cancellation still propagates, as coroutine rules require.
 */
internal suspend fun persistedSavedExactTotalOrNull(
    lookup: suspend () -> Long?,
): Long? = try {
    lookup()?.takeIf { it > 0L }
} catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/**
 * The keep identity inside a loopback local-play address: the
 * proxy serves `http://127.0.0.1:<port>/<sourceKey>.part`, and
 * the source key is the keep row's unique-indexed identity, so a
 * reopened keep names its own row exactly. Anything else — a
 * device file, a twin name, a remote address — names no keep.
 * Pure.
 */
internal fun keepSourceKeyFromLocalUri(uri: String?): String? {
    val clean = uri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val afterScheme = clean.substringAfter("://", "")
    val host = afterScheme.substringBefore('/').substringBefore(':').lowercase()
    if (host != "127.0.0.1" && host != "localhost") return null
    val name = afterScheme.substringAfter('/', "")
        .substringBefore('?').substringBefore('#')
    if (name.isEmpty() || '/' in name) return null
    val stem = name.removeSuffix(".part")
    if (stem == name) return null
    return stem.takeIf { it.length == 16 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
}

/**
 * Stamp a persisted exact total onto this print, exact plain,
 * only while the print carries no copy-exact truth of its own.
 * An estimate denominator is replaced by the proven total; an
 * already-exact print is never overwritten, and no exact total
 * leaves the print exactly as it was — unknown stays unknown.
 * Label and every other field are untouched: no paint change
 * beyond the size truth itself. Pure.
 */
internal fun PrintInfo.withPersistedSavedExact(exactTotalBytes: Long?): PrintInfo {
    val exact = exactTotalBytes?.takeIf { it > 0L } ?: return this
    if (sizeTruth == "copy_exact_not_per_band" && (copySizeBytes ?: 0L) > 0L) return this
    return copy(
        sizeBytes = exact,
        copySizeBytes = exact,
        sizeTruth = "copy_exact_not_per_band",
    )
}

/**
 * Stamp the minted recipe's own size truth onto this print
 * (23 Dec 2026): recipe play with no staged rung painted
 * unknown even when the server knew the exact copy size,
 * because [WireRecipe] had size fields but no
 * copySizeBytes/sizeTruth word to carry the truth.
 *
 * The recipe-level word wins; a quality option lends only
 * when its band IS the band about to play and exactly one
 * such option names a truth — a twin band lends nothing.
 * Exact (`copy_exact_not_per_band`) with a plausible copy
 * size stamps exact plain: the denominator IS the copy
 * size, so Keep paints it with no approx mark. A non-exact
 * truth word with a plausible size stamps that size as the
 * estimate denominator (approx paint, no copy-exact claim),
 * never downgrading an already-exact print of this copy.
 * Absent fields (old server answer), a missing truth word,
 * or a bogus/negative/implausible size lend nothing and
 * leave the print unchanged — honest unknown.
 *
 * [replacingCopy] is the minted-fallback swap: the print
 * still carries the previous copy's size, so when the new
 * copy names no valid truth its size is cleared to unknown
 * instead of borrowing the twin's. Pure.
 */
internal fun PrintInfo.withRecipeSizeTruth(
    recipe: WireRecipe?,
    band: String? = null,
    replacingCopy: Boolean = false,
): PrintInfo {
    val cleared = copy(sizeBytes = 0L, copySizeBytes = null, sizeTruth = null)
    if (recipe == null) return if (replacingCopy) cleared else this
    val wantedBand = band?.trim()?.lowercase()
        ?.takeIf { it.isNotEmpty() && it != "unknown" && it != "unspecified" }
    val optionTruth = wantedBand?.let { wanted ->
        recipe.qualityOptions.orEmpty().filterNotNull()
            .filter {
                (it.copySizeBytes != null || it.sizeTruth != null) &&
                    com.raddstream.app.player.recipe.RecipePlan
                        .sameBandHeight(it.band, wanted)
            }
            .singleOrNull()
            ?.let { it.copySizeBytes to it.sizeTruth }
    }
    val (copySize, truthWord) = when {
        recipe.copySizeBytes != null || recipe.sizeTruth != null ->
            recipe.copySizeBytes to recipe.sizeTruth
        optionTruth != null -> optionTruth
        else -> return if (replacingCopy) cleared else this
    }
    val truth = truthWord?.trim()?.takeIf { it.isNotEmpty() }
        ?: return if (replacingCopy) cleared else this
    // Plausible video size only (>= 1 MB, the Detail/Downloads
    // gate): negative, zero or tiny is bogus and lends nothing.
    val size = copySize?.takeIf { it >= 1_000_000L }
        ?: return if (replacingCopy) cleared else this
    return if (truth == "copy_exact_not_per_band") {
        copy(sizeBytes = size, copySizeBytes = size, sizeTruth = truth)
    } else if (!replacingCopy &&
        sizeTruth == "copy_exact_not_per_band" && (copySizeBytes ?: 0L) > 0L
    ) {
        // An estimate never downgrades this copy's exact truth.
        this
    } else {
        copy(sizeBytes = size, copySizeBytes = null, sizeTruth = truth)
    }
}

/**
 * Async keep fallback lookups per play are bounded (23 Dec 2026):
 * one unique-indexed keep-row read per distinct fallback handle,
 * never an unbounded walk over a staged ladder. The staged ladder
 * order is kept, so the rungs nearest the start are read first.
 */
internal const val MAX_ASYNC_KEEP_FALLBACK_LOOKUPS = 24

/**
 * Which fallback rungs earn an async keep-row lookup (23 Dec
 * 2026): a rung whose handle names exactly one rung in this
 * ladder — one handle/band pair — so its keep row's exact total
 * can only be that rung's copy. The start handle is excluded
 * (its lookup already rides beside play, unchanged), twin or
 * duplicate rungs sharing one handle across bands are ambiguous
 * and stay unknown, a blank handle names no keep, and a rung
 * already copy-exact needs no read and is never downgraded.
 * Distinct handles only, bounded by
 * [MAX_ASYNC_KEEP_FALLBACK_LOOKUPS]. Pure.
 */
internal fun asyncKeepFallbackRungs(
    rungs: List<LadderRung>,
    startHandle: String,
): List<LadderRung> {
    val start = startHandle.trim()
    if (start.isEmpty()) return emptyList()
    val handleCounts = rungs.groupingBy { it.streamId.trim() }.eachCount()
    return rungs.filter { rung ->
        val handle = rung.streamId.trim()
        handle.isNotEmpty() && handle != start && handleCounts[handle] == 1 &&
            !(rung.sizeTruth == "copy_exact_not_per_band" &&
                (rung.copySizeBytes ?: 0L) > 0L)
    }.distinctBy { it.streamId.trim() }
        .take(MAX_ASYNC_KEEP_FALLBACK_LOOKUPS)
}

/**
 * The one rendition an async keep answer for [rung] may stamp:
 * its handle IS the rung's handle and its band is the rung's
 * band. A rung whose band was never named matches on its exact
 * handle alone — [persistedKeepExactPatch] still requires that
 * handle to name exactly one rendition. Pure.
 */
internal fun asyncKeepFallbackMatches(
    rendition: PlaybackRendition,
    rung: LadderRung,
): Boolean {
    if (rendition.playback.streamId?.trim() != rung.streamId.trim()) return false
    val band = rung.band.trim().lowercase()
    if (band.isEmpty() || band == "unknown" || band == "unspecified") return true
    return rendition.print.resolution?.trim()?.lowercase() == band
}

/**
 * Where an async keep answer lands (23 Dec 2026): the index and
 * patched rendition, or null when nothing may change. Exactly
 * one rendition may claim the identity — when [exactHandle] is
 * named it must name exactly one rendition in the bundle as it
 * stands when the answer lands, so twin bands or duplicate
 * rungs sharing that handle stay unknown even if the ladder
 * changed under the lookup — and [matches] must name that same
 * single rendition. No exact total (no row, or a failed lookup
 * already folded to unknown) changes nothing, and an
 * already-exact print is never downgraded
 * ([withPersistedSavedExact] owns that guard). Pure.
 */
internal fun persistedKeepExactPatch(
    renditions: List<PlaybackRendition>,
    exactTotalBytes: Long?,
    exactHandle: String? = null,
    matches: (PlaybackRendition) -> Boolean,
): Pair<Int, PlaybackRendition>? {
    val exact = exactTotalBytes?.takeIf { it > 0L } ?: return null
    val handle = exactHandle?.trim()?.takeIf { it.isNotEmpty() }
    if (exactHandle != null && handle == null) return null
    if (handle != null &&
        renditions.count { it.playback.streamId?.trim() == handle } != 1
    ) return null
    val index = renditions.indices
        .filter { matches(renditions[it]) }
        .singleOrNull() ?: return null
    val current = renditions[index]
    val patched = current.print.withPersistedSavedExact(exact)
    if (patched == current.print) return null
    return index to current.copy(print = patched)
}

/**
 * The same redirector addressed by a different handle.
 *
 * A silent failover must not widen what the app is allowed to play, so this only
 * rewrites OUR OWN stream route (`/api/v1/stream?id=<handle>`) and refuses anything
 * else, returning null when the address is not ours to rewrite. The handle is
 * url-encoded on the way in: it is base64-ish noise from the server, and a `+` or
 * `=` in it must not become a query separator.
 */
internal fun streamUrlForHandle(
    playUrl: String?,
    handle: String,
    qualityBand: String? = null,
    replaceQuality: Boolean = false,
): String? {
    val url = playUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val candidate = handle.trim()
    if (candidate.isEmpty()) return null
    if (!url.contains(STREAM_ROUTE)) return null
    val encoded = URLEncoder.encode(candidate, "UTF-8")
    var rewritten = url.replaceFirst(Regex("([?&])id=[^&#]*"), "$1id=" + encoded)
    if (rewritten == url) return null
    if (replaceQuality) {
        // Auto-lock truth: a handle swap onto another rung must not keep
        // the old rung's &quality= (initial Auto 480p swap kept 1080p).
        // Strip any stale quality, then name the rung actually playing;
        // a null band strips only (caller does not know the band).
        rewritten = rewritten.replace(Regex("([?&])quality=[^&#]*&?")) { it.groupValues[1] }
            .replace("?&", "?").trimEnd('?', '&')
        val band = qualityBand?.trim()?.takeIf { it.isNotEmpty() }
        if (band != null) {
            val sep = if ("?" in rewritten) "&" else "?"
            rewritten += sep + "quality=" + URLEncoder.encode(band, "UTF-8")
        }
    }
    return rewritten.takeIf { it.contains(STREAM_ROUTE) && it.contains("id=$encoded") }
}


/**
 * 3926 offline P0: a downloaded/kept copy handed to the local player is
 * NOT always a progressive file. An HLS keep serves its manifest URL
 * (cache-backed, often extensionless/signed), and an HLS-to-file save
 * lands as .ts. Labelling every local copy "progressive" sent playlists
 * to the progressive extractor -> "Can't play this copy" in airplane
 * mode. Classify from the address itself; unknown stays progressive
 * with no mime so Media3 sniffs the container bytes. Pure.
 */
internal fun localPlaybackProtocolMime(uri: String): Pair<String, String?> {
    val clean = uri.trim().lowercase().substringBefore('#')
    val path = clean.substringBefore('?')
    // Lane 7 offline proof: a remote http(s) address here is a completed
    // HLS keep's manifest URL (device downloads are file/content and a
    // progressive keep serves over loopback). Signed/redirector manifests
    // often carry no .m3u8 extension; they are still playlists, served
    // from the download cache offline, never progressive files.
    val remoteManifest = (clean.startsWith("http://") || clean.startsWith("https://")) &&
        !isLocalPlaybackUri(clean)
    return when {
        path.endsWith(".m3u8") || ".m3u8?" in clean ->
            "hls" to "application/x-mpegURL"
        path.endsWith(".mpd") || ".mpd?" in clean ->
            "dash" to "application/dash+xml"
        path.endsWith(".ts") || path.endsWith(".m2ts") ->
            "progressive" to "video/mp2t"
        path.endsWith(".mkv") -> "progressive" to "video/x-matroska"
        path.endsWith(".webm") -> "progressive" to "video/webm"
        path.endsWith(".mov") -> "progressive" to "video/quicktime"
        path.endsWith(".avi") -> "progressive" to "video/x-msvideo"
        path.endsWith(".mp4") || path.endsWith(".m4v") ->
            "progressive" to "video/mp4"
        remoteManifest -> "hls" to "application/x-mpegURL"
        else -> "progressive" to null
    }
}

/** True when [uri] addresses bytes on this device (no network needed). Pure. */
internal fun isLocalPlaybackUri(uri: String?): Boolean {
    val clean = uri?.trim()?.lowercase().orEmpty()
    return clean.startsWith("content://") || clean.startsWith("file://") ||
        clean.startsWith("http://127.") || clean.startsWith("https://127.") ||
        clean.startsWith("http://localhost") || clean.startsWith("https://localhost")
}

private const val STREAM_ROUTE = "/api/v1/stream"

/**
 * Seek-proxy address (13 Dec 2026, build 3528 resume restart): the same
 * redirector with `seek=1` — server proxies bytes with guaranteed Range
 * instead of 302 to a possibly Range-ignoring host. Only OUR route is
 * rewritten; anything else returns null and plays direct as before.
 */
internal fun seekProxyUrl(playUrl: String?): String? {
    val url = playUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (!url.contains(STREAM_ROUTE)) return null
    if (url.contains("seek=1")) return url
    val sep = if (url.contains("?")) "&" else "?"
    return "$url${sep}seek=1"
}

data class AudioTrackInfo(
    @SerializedName("lang") val language: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("default") val isDefault: Boolean = false,
    @SerializedName("channels") val channels: String? = null,
    @SerializedName("codec") val codec: String? = null,
)

data class SubtitleTrackInfo(
    @SerializedName("lang") val language: String? = null,
    @SerializedName("kind") val kind: String? = "subtitles",
    @SerializedName("url") val url: String? = null,
    @SerializedName("format") val format: String? = null, // srt | vtt | ass | ssa | ttml
    @SerializedName("default") val isDefault: Boolean = false,
    @SerializedName("forced") val forced: Boolean = false,
)

data class TracksInfo(
    @SerializedName("audio") val audio: List<AudioTrackInfo> = emptyList(),
    @SerializedName("subtitles") val subtitles: List<SubtitleTrackInfo> = emptyList(),
)

/** One covered episode with its learned in-file start (`cat_release_episodes` row). */
data class EpisodeCoverage(
    // Defaulted so Gson can construct every PlayBundle class via its synthesized no-arg
    // constructor (all-defaulted params) and never fall back to Unsafe allocation, which
    // would leave non-nullable collection fields null on partial payloads.
    @SerializedName("number") val number: Int = 0,
    @SerializedName("offset_seconds") val offsetSeconds: Int? = null,
    @SerializedName("chapter_title") val chapterTitle: String? = null,
    // The catalog's own episode id (cat_episodes row), carried so a learned
    // pack offset can be POSTed back (Session 123) — null on older payloads.
    @SerializedName("episode_id") val episodeId: Int? = null,
)

/** Coverage block of a rendition: which episodes the file holds and where they start. */
data class Coverage(
    @SerializedName("type") val typeWire: String? = null,
    @SerializedName("season") val season: Int = 0,
    @SerializedName("ordinal") val ordinal: Int = 0,
    @SerializedName("offset_seconds") val offsetSeconds: Int? = null,
    @SerializedName("needs_offset_calibration") val needsOffsetCalibration: Boolean = false,
    @SerializedName("pack_warning") val packWarning: String? = null,
    @SerializedName("first_episode") val firstEpisode: Int = 0,
    @SerializedName("last_episode") val lastEpisode: Int = 0,
    @SerializedName("episodes") val episodes: List<EpisodeCoverage> = emptyList(),
) {
    fun type(): CoverageType = CoverageType.fromWire(typeWire)

    /** The file holds more than one episode → position = offset of the requested one. */
    fun isPacked(): Boolean =
        type() == CoverageType.SEASON_PACK || type() == CoverageType.EPISODE_RANGE

    /** Offset for a specific episode, from the server-provided chapter data only. */
    fun serverOffsetFor(episodeNumber: Int): Int? = when {
        type() == CoverageType.SINGLE_EPISODE || type() == CoverageType.WHOLE_WORK -> 0
        type() == CoverageType.EPISODE_RANGE || type() == CoverageType.SEASON_PACK ->
            episodes.firstOrNull { it.number == episodeNumber }?.offsetSeconds
                ?: offsetSeconds.takeIf { episodeNumber == ordinal }
        else -> offsetSeconds
    }
}

/** One ranked candidate inside the bundle (§5 `renditions[]`). */
data class PlaybackRendition(
    @SerializedName("rank") val rank: Int = 0,
    @SerializedName("release_id") val releaseId: Int = 0,
    @SerializedName("print") val print: PrintInfo = PrintInfo(),
    @SerializedName("playback") val playback: PlaybackInfo = PlaybackInfo(),
    @SerializedName("tracks") val tracks: TracksInfo = TracksInfo(),
    @SerializedName("coverage") val coverage: Coverage = Coverage(),
) {
    /**
     * Display label used everywhere the player must say *what settled* — quality and bitrate
     * language only ("1080p · High bitrate · Fast direct"), because that is all the viewer can
     * act on and all the server is willing to say. When the print names no quality at all the
     * label is "Standard quality": a rank number is never printed (dev-cleanup, Nov 2026).
     */
    /**
     * Lane9 (mockup, centre clear / no host card): the only label a
     * viewer may ever see — quality language, never the host/step.
     * Switch-source rows, media title fallbacks and download rows
     * use this; silent fallback stays silent.
     */
    fun viewerLabel(): String {
        val quality = print.qualityLine().ifBlank { print.summary() }
        return listOfNotNull(
            quality.takeIf { it.isNotBlank() },
            playback.label?.takeIf { it.isNotBlank() },
        ).distinct().joinToString(" · ").ifBlank { "Standard quality" }
    }

    fun displayLabel(): String {
        // Internal only (failover log / beacon / debug verdict):
        // 3849 host naming lives here, never on a viewer surface.
        val viewer = viewerLabel()
        val host = com.raddstream.app.player.recipe.RecipePlan.cleanHostName(playback.host)
            ?: return viewer
        if (viewer.split(" · ").contains(host)) return viewer
        return if (viewer == "Standard quality") host else "$viewer · $host"
    }
}

/**
 * Session 121 (P-7): does this label name a quality rung, or is it something else (a title,
 * a fallback) that must never be printed after "Quality:"? A label counts as quality language
 * when any of its words is a rung or a codec word; "Standard quality" and a film title have none.
 * Used to gate the start notice's "Quality:" line and the top-bar subtitle.
 */
internal fun looksLikeQualityLabel(label: String): Boolean {
    val qualityWords = setOf(
        "720p", "1080p", "2160p", "1440p", "480p", "360p", "144p", "240p",
        "4k", "uhd", "hd", "sd", "auto", "bitrate", "hls", "hevc", "avc", "hdr",
        "dolby", "saver",
    )
    return label.lowercase().split(Regex("[^a-z0-9]+")).any { it in qualityWords }
}

data class PlaybackDownloadOption(
    @SerializedName("release_id") val releaseId: Int = 0,
    /** Ours, again: the same redirector address, kept instead of streamed. */
    @SerializedName("play_url") val playUrl: String = "",
    @SerializedName("stream_id") val streamId: String? = null,
    @SerializedName("kind") val kindWire: String? = null,
    @SerializedName("resumable") val resumable: Boolean = false,
    @SerializedName("size_bytes") val sizeBytes: Long = 0L,
    @SerializedName("score") val score: Int = 0,
    @SerializedName("expires_at") val expiresAt: Long? = null,
)

/** §5 `failure_policy` — client-mandated failover parameters. */
data class PlaybackFailurePolicy(
    @SerializedName("retry_same") val retrySame: Int = 1,
    @SerializedName("then_next_rank") val thenNextRank: Boolean = true,
    // 13 Dec 2026 (Road of Naruto): 3 stopped the walk before every
    // quality had been tried (1080p -> 480p -> give-up with 720p
    // untried in some orders). Ten covers every band a ladder carries
    // (2160/1440/1080/720/480/sd) with room; the start watchdog and
    // give-up deadline still bound the total wait, and a fast 404
    // (negative-cached copy) costs almost nothing to walk past.
    @SerializedName("max_ranks") val maxRanks: Int = 10,
    @SerializedName("report_url") val reportUrl: String? = null,
    @SerializedName("backoff_ms") val backoffMs: Long = 800L,
    /**
     * 3 Dec 2026 (inventory 1-5): how many same-rung runner-ups one press may
     * walk before stepping down a rank. The ladder is long — one dead link
     * burned ~22 stream presses in ~8 s — so the walk is capped and the next
     * rank (or the honest give-up) follows. Server-sent someday; absent today,
     * so the default rules. Raised 3 -> 8 on 13 Dec 2026 (Road of Naruto):
     * a proven title must try its copies, not stop at the third; hop
     * backoff (doubling, capped) plus the 429 handoff still bound the
     * press rate, and dead copies answer fast.
     */
    @SerializedName("max_backups_per_rung") val maxBackupsPerRung: Int = 8,
)

data class SessionInfo(
    @SerializedName("id") val id: String? = null,
    @SerializedName("issued_at") val issuedAt: Long? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null, // seconds
    @SerializedName("strategy") val strategy: String? = "failover",
) {
    fun expiresAtEpochMillis(nowEpochMillis: Long): Long? =
        if (issuedAt == null || expiresIn == null) null
        else (issuedAt + expiresIn) * 1000L
}

data class PlayTarget(
    @SerializedName("kind") val kind: String? = "work", // work | release | episode
    @SerializedName("id") val id: Int = 0,
    @SerializedName("work_key") val workKey: String? = null,
    @SerializedName("work_type") val workType: String? = null,
    @SerializedName("season") val season: Int = 0,
    @SerializedName("episode") val episode: Int = 0,
    @SerializedName("episode_id") val episodeId: Int? = null,
    @SerializedName("part") val part: Int = 0,
)

/**
 * The whole failover plan handed to the player. Ordered candidate links = [renditions].
 */
data class PlaybackBundle(
    @SerializedName("session") val session: SessionInfo = SessionInfo(),
    @SerializedName("target") val target: PlayTarget = PlayTarget(),
    @SerializedName("renditions") val renditions: List<PlaybackRendition> = emptyList(),
    @SerializedName("download_options") val downloadOptions: List<PlaybackDownloadOption> = emptyList(),
    @SerializedName("failure_policy") val failurePolicy: PlaybackFailurePolicy = PlaybackFailurePolicy(),
    /**
     * Skip Intro / Skip Recap windows (MX #4) for the episode (or movie)
     * being played, in file coordinates, staged from the v2 play bundle.
     * Empty on every other path: no segments, no button.
     */
    @SerializedName("segments") val segments: List<MediaSegment> = emptyList(),
    /**
     * Hybrid recipe engine (10 Dec 2026): the ranked recipe plan this
     * bundle was minted from, when the rendition plays a recipe-minted
     * URL instead of one of our redirector handles. `@Transient` — it is
     * in-memory session state, never serialised, never persisted: the
     * minted URL dies with the session, and so does the plan. The
     * service reads it on a mid-play expiry to re-mint the SAME recipe
     * (and resume from the saved position) instead of re-pressing a URL
     * whose window already closed. Null on every non-recipe path.
     */
    @Transient val recipePlan: RecipePlan? = null,
) {
    /** Session-level expiry — never persist or replay a bundle beyond its lifetime (§5). */
    fun isStale(nowEpochMillis: Long): Boolean =
        session.expiresAtEpochMillis(nowEpochMillis)?.let { nowEpochMillis >= it } ?: false

    val isEmpty: Boolean get() = renditions.none { !it.playback.playUrl.isNullOrBlank() }

    companion object {

        /**
         * Bundle for the navigation path in `NavGraph.kt` (`player/{streamId}/{title}`): one
         * handle of ours, classified by the single server-shaped rule in [LinkClassification],
         * addressed by our own redirector. [backupHandles] come from the ladder the detail
         * screen already holds (staged through [PlayerSessionStore.stageFailover]), so the route
         * stays a single opaque handle while a silent same-quality hop is still possible.
         */
        fun forStreamHandle(
            streamId: String,
            playUrl: String,
            title: String,
            label: String? = null,
            kind: String? = null,
            mimeType: String? = null,
            resumable: Boolean = false,
            ephemeral: Boolean = false,
            backupHandles: List<String> = emptyList(),
            // G1 (9 Dec 2026): the per-URL headers the server served for
            // this handle — the player sends them verbatim. Empty when the
            // caller has none, which keeps the old behaviour exactly.
            headers: Map<String, String> = emptyMap(),
            // Same-copy size truth (23 Dec 2026): only from the staged
            // rung whose handle IS this handle (see sameHandleRung).
            // Null stays unknown; a twin copy lends nothing.
            sizeBytes: Long = 0L,
            copySizeBytes: Long? = null,
            sizeTruth: String? = null,
        ): PlaybackBundle {
            val classified = LinkClassification.classify(
                SourceDetail(
                    streamId = streamId,
                    playUrl = playUrl,
                    label = label,
                    kind = kind,
                    mimeType = mimeType,
                    isResumable = resumable,
                    isTemporary = ephemeral,
                ),
            )
            return PlaybackBundle(
                session = SessionInfo(id = "v1-$title".hashCode().toString(16)),
                target = PlayTarget(kind = "work", id = 0),
                renditions = listOf(
                    PlaybackRendition(
                        rank = 1,
                        print = PrintInfo(
                            label = title,
                            sizeBytes = sizeBytes,
                            copySizeBytes = copySizeBytes,
                            sizeTruth = sizeTruth,
                        ),
                        playback = PlaybackInfo(
                            playUrl = playUrl,
                            streamId = streamId,
                            label = label,
                            kind = classified.kind.wire,
                            playabilityWire = classified.playability.wire,
                            mimeType = mimeType,
                            resumable = resumable,
                            ephemeral = ephemeral,
                            protocol = classified.protocol.wire,
                            backupStreamIds = backupHandles.filter { it.isNotBlank() },
                            httpHeaders = headers,
                        ),
                    ),
                ),
            )
        }

        /**
         * Bundle for a ladder tap (`player/{streamId}/{title}` route)
         * when the detail screen staged the whole ladder: one rendition
         * per rung, in the order given (the caller puts the tapped rung
         * first), so the failover machine can walk the ladder rung by
         * rung when a rung stalls — instead of a single-rendition bundle
         * whose only hop targets are the tapped rung's own runner-ups.
         * A 2160p rung that stalls for ten seconds hands over to the
         * next rung (see [StartDeadline.PER_RUNG_STALL_MS]).
         *
         * Each rung is classified exactly like [forStreamHandle]
         * classifies one handle, and carries its own runner-ups, so a
         * 403 on one rung still hops silently inside that rung first.
         * The print names the rung's band (its measured size rides
         * along), so the player says which rung settled. An HLS rung
         * keeps its staged protocol — without it a playlist would meet
         * the progressive reader. Since 13 Dec 2026 this bundle is also
         * built for an explicit band tap (tapped rung first): the tap
         * pins the start, error failover still walks every rung.
         */
        fun forAutoLadder(
            title: String,
            rungs: List<LadderRung>,
            playUrlFor: (String) -> String,
        ): PlaybackBundle = forAutoLadder(title, rungs, emptyMap(), playUrlFor)

        /**
         * [forAutoLadder] with saved exact truth (23 Dec 2026): a
         * staged/persisted exact total, keyed by the saved copy's
         * exact handle identity, overrides that one rung's print
         * estimate/unknown with exact plain — but only when the
         * handle names exactly one rung (one handle/band pair) in
         * this ladder. Twin/duplicate rungs sharing the handle
         * across bands are ambiguous: the saved file's band is
         * not named by the handle, so they keep per-rung truth
         * and no rung borrows another rung's size. Other rungs
         * are untouched, no saved total changes nothing, and an
         * already copy-exact print is never downgraded
         * ([withPersistedSavedExact] owns that guard).
         */
        fun forAutoLadder(
            title: String,
            rungs: List<LadderRung>,
            savedExactTotalsByHandle: Map<String, Long?>,
            playUrlFor: (String) -> String,
        ): PlaybackBundle {
            val handleCounts = rungs.groupingBy { it.streamId }.eachCount()
            val renditions = rungs.mapIndexed { index, rung ->
                val playUrl = playUrlFor(rung.streamId)
                val classified = LinkClassification.classify(
                    SourceDetail(
                        streamId = rung.streamId,
                        playUrl = playUrl,
                        label = rung.label,
                        isResumable = false,
                        isTemporary = false,
                    ),
                )
                PlaybackRendition(
                    rank = index + 1,
                    print = PrintInfo(
                        label = title,
                        resolution = rung.band,
                        sizeBytes = rung.sizeBytes ?: 0L,
                        // Same rung, same copy: Detail's size truth
                        // for this handle rides into the player print,
                        // so Keep/preview paint it the Detail way.
                        copySizeBytes = rung.copySizeBytes,
                        sizeTruth = rung.sizeTruth,
                    ).let { print ->
                        // Saved exact for this handle only, and only
                        // when it names exactly one rung: exact
                        // plain on that rung, twins keep per-rung
                        // truth, already-exact never downgraded.
                        if (handleCounts[rung.streamId] == 1) {
                            print.withPersistedSavedExact(
                                savedExactTotalsByHandle[rung.streamId],
                            )
                        } else {
                            print
                        }
                    },
                    playback = PlaybackInfo(
                        playUrl = playUrl,
                        streamId = rung.streamId,
                        label = rung.label,
                        kind = classified.kind.wire,
                        playabilityWire = classified.playability.wire,
                        protocol = if (rung.isHls == true) "hls" else classified.protocol.wire,
                        backupStreamIds = rung.backupHandles.filter { it.isNotBlank() },
                        // G1: the rung's own per-URL headers ride the
                        // rendition — empty when the server sent none.
                        httpHeaders = rung.headers,
                        host = rung.hostName,
                    ),
                )
            }
            return PlaybackBundle(
                session = SessionInfo(id = "v1a-${title.hashCode().toString(16)}"),
                target = PlayTarget(kind = "work", id = 0),
                renditions = renditions,
            )
        }

        /**
         * Bundle from the *ordered* candidates the detail screen already holds, ranked the way
         * §3 of API_V2 demands: presentable here first, durable handles before ephemeral ones,
         * then the server's own link score, otherwise input order preserved.
         */
        fun forCandidates(
            title: String,
            candidates: List<StreamCandidate>,
        ): PlaybackBundle {
            val ranked = candidates
                .map { c ->
                    val classified = LinkClassification.classify(
                        SourceDetail(
                            streamId = c.streamId,
                            playUrl = c.playUrl,
                            label = c.label,
                            kind = c.kind,
                            playability = c.playability,
                            protocol = c.protocol,
                            mimeType = c.mimeType,
                            isResumable = c.resumable,
                            isTemporary = c.ephemeral,
                            status = c.status,
                            tier = c.tier,
                            rankScore = c.score,
                        ),
                    )
                    Triple(
                        c,
                        classified,
                        classified.playability.isDirectlyPlayable && c.playUrl.isNotBlank(),
                    )
                }
                .sortedWith(
                    compareByDescending<Triple<StreamCandidate, LinkAssessment, Boolean>> { it.third }
                        .thenByDescending { LinkClassification.rankScore(it.second) }
                        .thenBy { it.first.ephemeral },
                )
                .mapIndexed { index, (candidate, cls, _) ->
                    PlaybackRendition(
                        rank = index + 1,
                        releaseId = candidate.releaseId,
                        print = candidate.print.takeIf { it != PrintInfo() }
                            ?: PrintInfo(label = candidate.printLabel ?: title),
                        playback = PlaybackInfo(
                            playUrl = candidate.playUrl.takeIf { it.isNotBlank() },
                            streamId = candidate.streamId,
                            label = candidate.label,
                            kind = cls.kind.wire,
                            playabilityWire = cls.playability.wire,
                            mimeType = candidate.mimeType,
                            resumable = candidate.resumable,
                            ephemeral = candidate.ephemeral,
                            protocol = cls.protocol.wire,
                            score = candidate.score,
                            // G1: the candidate's own per-URL headers.
                            httpHeaders = candidate.headers,
                        ),
                        tracks = TracksInfo(subtitles = candidate.tracks),
                    )
                }
            return PlaybackBundle(
                session = SessionInfo(id = "v1b-${title.hashCode().toString(16)}"),
                target = PlayTarget(kind = "work"),
                renditions = ranked,
                failurePolicy = PlaybackFailurePolicy(),
            )
        }
    }
}

/**
 * One link as the detail screen holds it, trimmed to what the player needs and addressed by
 * OUR handle. Owned by the caller; it cannot carry an upstream URL because nothing in the app
 * has one to put here.
 */
data class StreamCandidate(
    val streamId: String,
    val playUrl: String,
    val releaseId: Int = 0,
    val printLabel: String? = null,
    val print: PrintInfo = PrintInfo(),
    /** Our server's own words: `direct | resolve | download | external`. */
    val label: String? = null,
    val kind: String? = null,
    val playability: String? = null,
    val protocol: String? = null,
    val mimeType: String? = null,
    val status: String? = null,
    val tier: Int? = null,
    val score: Int = 0,
    val resumable: Boolean = false,
    val ephemeral: Boolean = false,
    /** G1: the per-URL request headers the server served for this link. */
    val headers: Map<String, String> = emptyMap(),
    /** Subtitle tracks the server harvested for this link (Gap A3). */
    val tracks: List<SubtitleTrackInfo> = emptyList(),
)
