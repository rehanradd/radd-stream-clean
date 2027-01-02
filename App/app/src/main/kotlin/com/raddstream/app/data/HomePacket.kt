package com.raddstream.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.models.PacketRemoteConfig
import com.raddstream.app.network.models.PanelSection
import com.raddstream.app.network.models.Post
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URI
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody

/**
 * Home packet (2 Jan 2027): signed public browsing cache.
 *
 * The packet is never authority. It carries slim public home cards
 * only — no links, recipes, headers, tokens, user data, hidden or
 * private titles — and Play/Download/Premium still ask the server
 * fresh. A tampered, replayed, oversized or malformed packet is
 * rejected whole and the last good packet (or live API) stands.
 * Packet files live apart from My List/downloads/history/account,
 * so deleting them can lose nothing the viewer owns.
 */
data class HomePacketManifest(
    val enabled: Boolean,
    val syncEnabled: Boolean,
    val kill: Boolean,
    val rolloutPct: Int,
    val ttlHours: Int,
    val epoch: Long,
    val keyId: String,
    val pubkeyHex: String,
    val version: Long,
    val packetUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val cards: Int,
    val sections: Int,
    val generatedAt: Long,
    val expiresAt: Long,
    val signature: String,
)

data class StoredHomePacket(
    val sections: List<PanelSection>,
    val epoch: Long,
    val version: Long,
    val sha256: String,
    val generatedAt: Long,
    val expiresAt: Long,
    val appliedAtMs: Long,
    val server: String,
    val generation: String?,
    val ttlHours: Int,
) {
    fun freshUntilMs(): Long {
        val generatedMs = generatedAt * 1000L
        val ttlMs = ttlHours.coerceIn(1, 24) * 60L * 60L * 1000L
        return minOf(generatedMs + ttlMs, expiresAt * 1000L)
    }

    fun isFresh(nowMs: Long): Boolean = nowMs < freshUntilMs()
}

internal data class HomePacketMeta(
    val slot: String = "a",
    val epoch: Long = 0,
    val version: Long = 0,
    val sha256: String = "",
    val sizeBytes: Long = 0,
    val generatedAt: Long = 0,
    val expiresAt: Long = 0,
    val appliedAtMs: Long = 0,
    val server: String = "",
    val generation: String? = null,
    val ttlHours: Int = 6,
    val eligible: Boolean = false,
)

object HomePacketParser {
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MAX_PACKET_BYTES = 2 * 1024 * 1024
    const val MAX_SECTIONS = 30
    const val MAX_CARDS_PER_SECTION = 60
    const val MAX_CARDS = 1000
    const val KEY_ID = "codec-pack-ed25519-v1"
    const val PINNED_PUBKEY_HEX =
        "dcc02d7c17fe35cb0ba9dbaf62cfae4170971f299863346ff66d9458df286e31"

    private val imageHosts = setOf(
        "image.tmdb.org", "images.metahub.space", "image.metahub.space",
        "m.media-amazon.com", "images-na.ssl-images-amazon.com",
        "upload.wikimedia.org", "i.ytimg.com",
    )
    private val manifestKeys = setOf(
        "ok", "success", "schema", "kind", "packet_enabled",
        "sync_enabled", "kill", "rollout_pct", "ttl_hours", "epoch",
        "config_epoch", "key_id", "pubkey_hex", "version",
        "packet_url", "sha256", "size_bytes", "counts",
        "generated_at", "expires_at", "signature",
    )
    private val cardKeys = setOf(
        "id", "title", "content_type", "year", "poster_url",
        "backdrop_url", "logo_url", "rating", "genres", "language",
        "languages", "original_language", "industry", "country",
        "quality_max", "hindi_dubbed", "subtitled",
        "english_subtitled", "is_premium", "seasons_count",
        "free_episodes", "is_animated",
    )
    private val sectionKeyRe = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")
    private val shaRe = Regex("^[0-9a-f]{64}$")

    fun parseManifest(bytes: ByteArray): HomePacketManifest? {
        if (bytes.isEmpty() || bytes.size > MAX_MANIFEST_BYTES) return null
        val root = parseObject(bytes) ?: return null
        if (!keysWithin(root, manifestKeys)) return null
        if (int(root, "schema") != 1L || string(root, "kind", 20) != "home") {
            return null
        }
        val counts = root.get("counts")?.takeIf { it.isJsonObject }
            ?.asJsonObject ?: return null
        if (!keysWithin(counts, setOf("cards", "sections"))) return null
        val manifest = HomePacketManifest(
            enabled = bool(root, "packet_enabled") ?: return null,
            syncEnabled = bool(root, "sync_enabled") ?: return null,
            kill = bool(root, "kill") ?: return null,
            rolloutPct = int(root, "rollout_pct")?.toInt() ?: return null,
            ttlHours = int(root, "ttl_hours")?.toInt() ?: return null,
            epoch = int(root, "epoch") ?: return null,
            keyId = string(root, "key_id", 80) ?: return null,
            pubkeyHex = string(root, "pubkey_hex", 64) ?: return null,
            version = int(root, "version") ?: return null,
            packetUrl = string(root, "packet_url", 200) ?: return null,
            sha256 = string(root, "sha256", 64)?.lowercase() ?: return null,
            sizeBytes = int(root, "size_bytes") ?: return null,
            cards = int(counts, "cards")?.toInt() ?: return null,
            sections = int(counts, "sections")?.toInt() ?: return null,
            generatedAt = int(root, "generated_at") ?: return null,
            expiresAt = int(root, "expires_at") ?: return null,
            signature = string(root, "signature", 200) ?: return null,
        )
        val expectedUrl = "/api/v2/packet/home/v${manifest.version}.json"
        val expectedV1 = "/api/v1/packet/home/v${manifest.version}.json"
        if (manifest.epoch !in 1..1_000_000 ||
            manifest.version !in 1..1_000_000_000 ||
            manifest.rolloutPct !in setOf(0, 1, 10, 50, 100) ||
            manifest.ttlHours !in setOf(1, 3, 6, 12, 24) ||
            manifest.keyId != KEY_ID ||
            manifest.pubkeyHex.lowercase() != PINNED_PUBKEY_HEX ||
            (manifest.packetUrl != expectedUrl &&
                manifest.packetUrl != expectedV1) ||
            !shaRe.matches(manifest.sha256) ||
            manifest.sizeBytes !in 1..MAX_PACKET_BYTES.toLong() ||
            manifest.cards !in 1..MAX_CARDS ||
            manifest.sections !in 1..MAX_SECTIONS ||
            manifest.generatedAt <= 0 ||
            manifest.expiresAt <= manifest.generatedAt ||
            manifest.expiresAt - manifest.generatedAt > 7L * 24 * 3600
        ) return null
        return manifest
    }

    fun parsePacket(bytes: ByteArray): List<PanelSection>? {
        if (bytes.isEmpty() || bytes.size > MAX_PACKET_BYTES) return null
        val root = parseObject(bytes) ?: return null
        if (!keysWithin(root, setOf("counts", "kind", "schema", "sections"))) {
            return null
        }
        if (int(root, "schema") != 1L || string(root, "kind", 20) != "home") {
            return null
        }
        val counts = root.get("counts")?.takeIf { it.isJsonObject }
            ?.asJsonObject ?: return null
        if (!keysWithin(counts, setOf("cards", "sections"))) return null
        val declaredCards = int(counts, "cards") ?: return null
        val declaredSections = int(counts, "sections") ?: return null
        val rawSections = root.get("sections")?.takeIf { it.isJsonArray }
            ?.asJsonArray ?: return null
        if (rawSections.size() !in 1..MAX_SECTIONS ||
            declaredSections != rawSections.size().toLong()
        ) return null

        var totalCards = 0
        val seenKeys = mutableSetOf<String>()
        val sections = ArrayList<PanelSection>(rawSections.size())
        for (rawSection in rawSections) {
            val section = rawSection.takeIf { it.isJsonObject }
                ?.asJsonObject ?: return null
            if (!keysWithin(section, setOf("key", "title", "items"))) {
                return null
            }
            val key = string(section, "key", 64) ?: return null
            val title = string(section, "title", 120)
                ?.takeIf { it.isNotBlank() } ?: return null
            if (!sectionKeyRe.matches(key) || !seenKeys.add(key)) return null
            val rawItems = section.get("items")?.takeIf { it.isJsonArray }
                ?.asJsonArray ?: return null
            if (rawItems.size() > MAX_CARDS_PER_SECTION) return null
            totalCards += rawItems.size()
            if (totalCards > MAX_CARDS) return null
            val items = ArrayList<Post>(rawItems.size())
            for (rawItem in rawItems) {
                items += parseCard(rawItem) ?: return null
            }
            sections += PanelSection(key = key, title = title, items = items)
        }
        if (declaredCards != totalCards.toLong() || totalCards == 0) return null
        return sections
    }

    private fun parseCard(raw: JsonElement): Post? {
        val card = raw.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        if (!keysWithin(card, cardKeys)) return null
        val id = int(card, "id") ?: return null
        val title = string(card, "title", 200)
            ?.takeIf {
                it.isNotBlank() && it.none { ch ->
                    ch.isISOControl() || ch in '\u202A'..'\u202E' ||
                        ch in '\u2066'..'\u2069'
                }
            } ?: return null
        if (id !in 1..Int.MAX_VALUE.toLong()) return null
        val contentTypeOpt = optionalString(card, "content_type", 20)
        if (!contentTypeOpt.valid) return null
        val contentType = contentTypeOpt.value
        if (contentType != null && contentType !in setOf(
                "movie", "series", "complete_season", "ongoing_season",
            )
        ) return null
        val yearOpt = optionalInt(card, "year")
        if (!yearOpt.valid) return null
        val year = yearOpt.value
        if (year != null && year !in 1800..2200) return null
        val ratingOpt = optionalDouble(card, "rating")
        if (!ratingOpt.valid) return null
        val rating = ratingOpt.value
        if (rating != null && (rating < 0.0 || rating > 10.0)) return null
        val posterOpt = optionalImage(card, "poster_url")
        if (!posterOpt.valid) return null
        val poster = posterOpt.value
        val backdropOpt = optionalImage(card, "backdrop_url")
        if (!backdropOpt.valid) return null
        val backdrop = backdropOpt.value
        val logoOpt = optionalImage(card, "logo_url")
        if (!logoOpt.valid) return null
        val logoUnused = logoOpt.value
        val genresOpt = optionalStringList(card, "genres", 12, 60)
        if (!genresOpt.valid) return null
        val genres = genresOpt.value
        val languagesOpt = optionalStringList(card, "languages", 20, 60)
        if (!languagesOpt.valid) return null
        val languages = languagesOpt.value
        val languageOpt = optionalString(card, "language", 120)
        if (!languageOpt.valid) return null
        val language = languageOpt.value
        val originalOpt = optionalString(card, "original_language", 60)
        if (!originalOpt.valid) return null
        val original = originalOpt.value
        val industryOpt = optionalString(card, "industry", 60)
        if (!industryOpt.valid) return null
        val industry = industryOpt.value
        val countryOpt = optionalString(card, "country", 60)
        if (!countryOpt.valid) return null
        val country = countryOpt.value
        val qualityOpt = optionalString(card, "quality_max", 12)
        if (!qualityOpt.valid) return null
        val quality = qualityOpt.value
        if (quality != null && quality !in setOf(
                "240p", "360p", "480p", "720p", "1080p", "1440p",
                "2160p", "4K", "HD", "FHD", "UHD",
            )
        ) return null
        val hindiOpt = optionalFlag(card, "hindi_dubbed")
        if (!hindiOpt.valid) return null
        val hindi = hindiOpt.value
        val subtitledOpt = optionalFlag(card, "subtitled")
        if (!subtitledOpt.valid) return null
        val subtitled = subtitledOpt.value
        val englishSubOpt = optionalFlag(card, "english_subtitled")
        if (!englishSubOpt.valid) return null
        val englishSub = englishSubOpt.value
        val premiumOpt = optionalFlag(card, "is_premium")
        if (!premiumOpt.valid) return null
        val premium = premiumOpt.value
        val animatedOpt = optionalFlag(card, "is_animated")
        if (!animatedOpt.valid) return null
        val animated = animatedOpt.value
        val seasonsOpt = optionalInt(card, "seasons_count")
        if (!seasonsOpt.valid) return null
        val seasons = seasonsOpt.value
        val freeEpisodesOpt = optionalInt(card, "free_episodes")
        if (!freeEpisodesOpt.valid) return null
        val freeEpisodes = freeEpisodesOpt.value
        if ((seasons != null && seasons !in 0..100) ||
            (freeEpisodes != null && freeEpisodes !in 0..100)
        ) return null
        return Post(
            id = id.toInt(),
            title = title,
            year = year?.toInt(),
            contentType = contentType,
            isAnimated = animated,
            qualityMax = quality,
            posterUrl = poster,
            backdropUrls = backdrop,
            imdbRating = rating?.let {
                if (it == it.toLong().toDouble()) it.toLong().toString()
                else it.toString()
            },
            genres = genres?.joinToString(", "),
            industry = industry,
            country = country,
            language = language,
            languages = languages,
            originalLanguage = original,
            subtitled = subtitled,
            englishSubtitled = englishSub,
            hindiDubbed = hindi,
            // Same bridge slim remote-config sections use: packet id
            // is the catalog title id, Detail re-checks server-side.
            workRef = "sample-${id.toInt()}",
            seasonsCount = seasons?.toInt(),
            isPremiumAccess = premium,
            freeEpisodesAccess = freeEpisodes?.toInt(),
            access = if (premium == true) "premium" else null,
        )
        // Logo is display-only packet data; Post has no logo field
        // today, so it is validated above and not faked into
        // another field.
    }

    private fun parseObject(bytes: ByteArray): JsonObject? =
        runCatching {
            JsonParser.parseString(bytes.toString(Charsets.UTF_8))
                .takeIf { it.isJsonObject }?.asJsonObject
        }.getOrNull()

    private fun keysWithin(obj: JsonObject, allowed: Set<String>): Boolean =
        obj.keySet().all { it in allowed }

    private fun string(obj: JsonObject, key: String, max: Int): String? {
        val el = obj.get(key) ?: return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) return null
        return el.asString.takeIf { it.length <= max }
    }

    private data class Opt<T>(val valid: Boolean, val value: T? = null)

    private fun optionalString(
        obj: JsonObject, key: String, max: Int,
    ): Opt<String> {
        val el = obj.get(key) ?: return Opt(true)
        if (el.isJsonNull) return Opt(true)
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) {
            return Opt(false)
        }
        val value = el.asString
        return if (value.length <= max) Opt(true, value) else Opt(false)
    }

    private fun int(obj: JsonObject, key: String): Long? {
        val el = obj.get(key) ?: return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) return null
        val text = el.asJsonPrimitive.toString()
        if (!text.matches(Regex("-?[0-9]+"))) return null
        return text.toLongOrNull()
    }

    private fun optionalInt(obj: JsonObject, key: String): Opt<Long> {
        val el = obj.get(key) ?: return Opt(true)
        if (el.isJsonNull) return Opt(true)
        val value = int(obj, key) ?: return Opt(false)
        return Opt(true, value)
    }

    private fun optionalDouble(obj: JsonObject, key: String): Opt<Double> {
        val el = obj.get(key) ?: return Opt(true)
        if (el.isJsonNull) return Opt(true)
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
            return Opt(false)
        }
        val value = runCatching { el.asDouble }.getOrNull()
            ?: return Opt(false)
        return if (value.isFinite()) Opt(true, value) else Opt(false)
    }

    private fun bool(obj: JsonObject, key: String): Boolean? {
        val el = obj.get(key) ?: return null
        if (!el.isJsonPrimitive) return null
        val prim = el.asJsonPrimitive
        return when {
            prim.isBoolean -> prim.asBoolean
            prim.isNumber && prim.toString() == "1" -> true
            prim.isNumber && prim.toString() == "0" -> false
            else -> null
        }
    }

    private fun optionalFlag(obj: JsonObject, key: String): Opt<Boolean> {
        val el = obj.get(key) ?: return Opt(true)
        if (el.isJsonNull) return Opt(true)
        val value = bool(obj, key) ?: return Opt(false)
        return Opt(true, value)
    }

    private fun optionalStringList(
        obj: JsonObject, key: String, maxItems: Int, maxLen: Int,
    ): Opt<List<String>> {
        val el = obj.get(key) ?: return Opt(true)
        if (el.isJsonNull) return Opt(true)
        val array: JsonArray = el.takeIf { it.isJsonArray }?.asJsonArray
            ?: return Opt(false)
        if (array.size() > maxItems) return Opt(false)
        val out = ArrayList<String>(array.size())
        for (item in array) {
            if (!item.isJsonPrimitive || !item.asJsonPrimitive.isString) {
                return Opt(false)
            }
            val value = item.asString
            if (value.length > maxLen) return Opt(false)
            out += value
        }
        return Opt(true, out)
    }

    private fun optionalImage(obj: JsonObject, key: String): Opt<String> {
        val opt = optionalString(obj, key, 500)
        if (!opt.valid) return opt
        val value = opt.value
        if (value.isNullOrBlank()) return opt
        val uri = runCatching { URI(value) }.getOrNull()
            ?: return Opt(false)
        if (uri.scheme != "https" || uri.host?.lowercase() !in imageHosts ||
            uri.userInfo != null || uri.port !in setOf(-1, 443)
        ) return Opt(false)
        return opt
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}

/**
 * A/B packet files. Apply writes the inactive slot + meta, then
 * flips the pointer by rename; a kill anywhere before the flip
 * leaves the previous packet serving. Only this directory is ever
 * touched — user data lives elsewhere and cannot be lost here.
 */
internal class HomePacketStore(private val dir: File) {
    private val gson = Gson()

    // Perf lane D: read() used to re-read, re-hash (sha256) and
    // re-parse the whole packet (up to 2 MiB, 1000 cards) on
    // every call — and preferSlimConfig() runs twice per
    // remote-config poll (watcher + conditional fetch), so an
    // idle app paid that parse every poll for a freshness bit.
    // The verified packet is cached keyed by slot + sha + size +
    // file mtime: any on-disk change misses the cache and goes
    // through the full hash+parse verification again, so the
    // integrity guarantee is identical; only repeats are cheap.
    @Volatile
    private var cachedPacket: Pair<String, StoredHomePacket>? = null

    fun read(): StoredHomePacket? {
        // Active slot only: falling back to the older slot after
        // corruption would break monotonic/replay protection.
        val active = pointer() ?: return null
        return readSlot(active)
    }

    fun meta(): HomePacketMeta? {
        val active = pointer() ?: return null
        return readMeta(active)
    }

    /** Highest epoch/version for one server, kept across kill. */
    fun highWater(server: String): Pair<Long, Long>? {
        val active = meta()?.takeIf { it.server == server }
        val saved = runCatching {
            val parts = File(dir, "high-water").readText().trim()
                .split("|")
            if (parts.size != 3 || parts[0] != server) null
            else parts[1].toLong() to parts[2].toLong()
        }.getOrNull()
        return listOfNotNull(
            active?.let { it.epoch to it.version }, saved,
        ).maxWithOrNull(compareBy({ it.first }, { it.second }))
    }

    fun apply(
        bytes: ByteArray,
        manifest: HomePacketManifest,
        server: String,
        generation: String?,
        nowMs: Long,
    ): StoredHomePacket? {
        val sections = HomePacketParser.parsePacket(bytes) ?: return null
        if (sections.size != manifest.sections ||
            sections.sumOf { it.items.size } != manifest.cards
        ) return null
        dir.mkdirs()
        val next = other(pointer() ?: "b")
        val slotFile = File(dir, "$next.json")
        val metaFile = File(dir, "$next.meta.json")
        val meta = HomePacketMeta(
            slot = next,
            epoch = manifest.epoch,
            version = manifest.version,
            sha256 = manifest.sha256,
            sizeBytes = manifest.sizeBytes,
            generatedAt = manifest.generatedAt,
            expiresAt = manifest.expiresAt,
            appliedAtMs = nowMs,
            server = server,
            generation = generation,
            ttlHours = manifest.ttlHours,
            eligible = true,
        )
        if (!writeAtomic(slotFile, bytes)) return null
        if (!writeAtomic(metaFile, gson.toJson(meta).toByteArray())) {
            return null
        }
        if (!writeAtomic(File(dir, "pointer"), next.toByteArray())) {
            return null
        }
        writeAtomic(
            File(dir, "high-water"),
            "${meta.server}|${meta.epoch}|${meta.version}".toByteArray(),
        )
        return StoredHomePacket(
            sections = sections,
            epoch = meta.epoch,
            version = meta.version,
            sha256 = meta.sha256,
            generatedAt = meta.generatedAt,
            expiresAt = meta.expiresAt,
            appliedAtMs = meta.appliedAtMs,
            server = meta.server,
            generation = meta.generation,
            ttlHours = meta.ttlHours,
        )
    }

    fun clear() {
        cachedPacket = null
        // Kill/disable deletes packet content but keeps the
        // high-water mark, so re-enable cannot replay an old
        // signed packet as if it were new.
        val active = meta()
        val high = active?.let { highWater(it.server) }
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        if (active != null && high != null) {
            dir.mkdirs()
            writeAtomic(
                File(dir, "high-water"),
                "${active.server}|${high.first}|${high.second}"
                    .toByteArray(),
            )
        }
    }

    fun lastAttemptMs(): Long =
        runCatching {
            File(dir, "last-attempt").readText().trim().toLong()
        }.getOrDefault(0L)

    fun markAttempt(nowMs: Long) {
        dir.mkdirs()
        writeAtomic(File(dir, "last-attempt"), nowMs.toString().toByteArray())
    }

    private fun pointer(): String? =
        runCatching { File(dir, "pointer").readText().trim() }
            .getOrNull()?.takeIf { it == "a" || it == "b" }

    private fun other(slot: String): String = if (slot == "a") "b" else "a"

    private fun readMeta(slot: String): HomePacketMeta? =
        runCatching {
            val file = File(dir, "$slot.meta.json")
            if (!file.isFile || file.length() > 16 * 1024) return null
            gson.fromJson(file.readText(), HomePacketMeta::class.java)
        }.getOrNull()?.takeIf {
            it.slot == slot && it.epoch >= 1 && it.version >= 1 &&
                it.sha256.matches(Regex("^[0-9a-f]{64}$"))
        }

    private fun readSlot(slot: String): StoredHomePacket? {
        val meta = readMeta(slot) ?: return null
        val file = File(dir, "$slot.json")
        if (!file.isFile || file.length() != meta.sizeBytes ||
            file.length() > HomePacketParser.MAX_PACKET_BYTES
        ) return null
        val cacheKey = "$slot|${meta.sha256}|${meta.sizeBytes}|" +
            "${file.lastModified()}|${meta.appliedAtMs}"
        cachedPacket?.takeIf { it.first == cacheKey }?.let { return it.second }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        if (HomePacketParser.sha256Hex(bytes) != meta.sha256) return null
        val sections = HomePacketParser.parsePacket(bytes) ?: return null
        val packet = StoredHomePacket(
            sections = sections,
            epoch = meta.epoch,
            version = meta.version,
            sha256 = meta.sha256,
            generatedAt = meta.generatedAt,
            expiresAt = meta.expiresAt,
            appliedAtMs = meta.appliedAtMs,
            server = meta.server,
            generation = meta.generation,
            ttlHours = meta.ttlHours,
        )
        cachedPacket = cacheKey to packet
        return packet
    }

    private fun writeAtomic(target: File, bytes: ByteArray): Boolean =
        runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.outputStream().use { out ->
                out.write(bytes)
                out.flush()
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            } else true
        }.getOrDefault(false)
}

enum class HomePacketEligibility { ELIGIBLE, DISABLED, ABSENT }

@Singleton
class HomePacketRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val apiProvider: ApiProvider,
    private val settings: ServerSettingsRepository,
) {
    private val store = HomePacketStore(
        File(context.filesDir, "home-packet"),
    )
    private val mutex = Mutex()

    private suspend fun currentServer(): String =
        runCatching { settings.serverUrl.first() }.getOrNull()
            ?.trim()?.trimEnd('/').orEmpty()

    /** Stored packet for this server/generation, or null. */
    suspend fun stored(): StoredHomePacket? = withContext(Dispatchers.IO) {
        val server = currentServer()
        store.read()?.takeIf {
            it.server == server &&
                it.generation == CacheGeneration.current &&
                !CacheGeneration.purging.get()
        }
    }

    /**
     * True when remote-config may use slim=1 (sections omitted)
     * because a fresh eligible packet already carries Home rails.
     * Any doubt = false = full slim=3 config, today's behaviour.
     */
    suspend fun preferSlimConfig(): Boolean = withContext(Dispatchers.IO) {
        val meta = store.meta() ?: return@withContext false
        if (!meta.eligible || meta.server != currentServer() ||
            meta.generation != CacheGeneration.current ||
            CacheGeneration.purging.get()
        ) return@withContext false
        // Perf: freshness from meta only (no 2MB read+SHA+parse).
        // Mirrors StoredHomePacket.freshUntilMs; paint still verifies.
        val freshUntilMs = minOf(
            meta.generatedAt * 1000L +
                meta.ttlHours.coerceIn(1, 24) * 60L * 60L * 1000L,
            meta.expiresAt * 1000L,
        )
        System.currentTimeMillis() < freshUntilMs
    }

    suspend fun eligibility(
        config: PacketRemoteConfig?,
    ): HomePacketEligibility {
        if (config == null) return HomePacketEligibility.ABSENT
        if (!config.enabled || config.kill || config.schema != 1 ||
            config.kind != "home" ||
            config.manifestUrl != "/api/v2/packet/home/manifest" ||
            config.keyId != HomePacketParser.KEY_ID ||
            config.pubkeyHex.lowercase() !=
            HomePacketParser.PINNED_PUBKEY_HEX ||
            config.epoch !in 1..1_000_000 ||
            config.rolloutPct !in setOf(0, 1, 10, 50, 100) ||
            config.ttlHours !in setOf(1, 3, 6, 12, 24)
        ) return HomePacketEligibility.DISABLED
        val bucket = ConfigSafety.packetRolloutBucket(
            runCatching { settings.installKey() }.getOrDefault(""),
        )
        return if (bucket < config.rolloutPct) {
            HomePacketEligibility.ELIGIBLE
        } else HomePacketEligibility.DISABLED
    }

    suspend fun clear() = mutex.withLock {
        withContext(Dispatchers.IO) { store.clear() }
    }

    private suspend fun clearLocked() =
        withContext(Dispatchers.IO) { store.clear() }

    /**
     * Stale paint bound: a packet may outlive expiry only inside a
     * 24 h grace (server silence / sync failure). Past that, live
     * rails + slim config are the truth again - never day-old cards
     * forever, and never an ABSENT packet block as a stale-paint door.
     */
    private fun paintable(packet: StoredHomePacket?): StoredHomePacket? {
        if (packet == null) return null
        val graceUntilMs = packet.expiresAt * 1000L + 24L * 60 * 60 * 1000
        return packet.takeIf {
            System.currentTimeMillis() <= graceUntilMs
        }
    }

    /**
     * Resolve packet sections for one remote-config body.
     * Returns the packet to paint, or null to use live config/API.
     * Kill/disabled/rollout-out clears the packet (kill-switch
     * level 2/3); a failed sync keeps the last good packet unless
     * the config epoch revoked it.
     */
    suspend fun resolve(
        config: PacketRemoteConfig?,
        force: Boolean = false,
    ): StoredHomePacket? = mutex.withLock {
        when (eligibility(config)) {
            HomePacketEligibility.ABSENT -> return@withLock paintable(stored())
            HomePacketEligibility.DISABLED -> {
                clearLocked()
                return@withLock null
            }
            HomePacketEligibility.ELIGIBLE -> Unit
        }
        val cfg = config ?: return@withLock paintable(stored())
        val existing = stored()
        val nowMs = System.currentTimeMillis()
        val revoked = existing != null && cfg.epoch > existing.epoch
        if (!cfg.syncEnabled) {
            return@withLock if (revoked) null else paintable(existing)
        }
        if (existing != null && !revoked && !force &&
            existing.epoch == cfg.epoch && existing.isFresh(nowMs)
        ) return@withLock existing
        val lastAttempt = withContext(Dispatchers.IO) {
            store.lastAttemptMs()
        }
        if (!force && nowMs - lastAttempt < ATTEMPT_THROTTLE_MS) {
            return@withLock if (revoked) null else paintable(existing)
        }
        withContext(Dispatchers.IO) { store.markAttempt(nowMs) }
        try {
            val manifestBytes = readCapped(
                apiProvider.current().getHomePacketManifest(),
                HomePacketParser.MAX_MANIFEST_BYTES,
            ) ?: return@withLock if (revoked) null else paintable(existing)
            val manifest = withContext(Dispatchers.Default) {
                HomePacketParser.parseManifest(manifestBytes)
            }
                ?: return@withLock if (revoked) null else paintable(existing)
            if (!manifest.enabled || manifest.kill) {
                clearLocked()
                return@withLock null
            }
            val nowSec = nowMs / 1000L
            val signatureValid = withContext(Dispatchers.Default) {
                ConfigSafety.packetSignatureValid(
                    manifest.epoch, manifest.version, manifest.sha256,
                    manifest.expiresAt, manifest.signature,
                )
            }
            if (manifest.epoch < cfg.epoch ||
                manifest.generatedAt > nowSec + CLOCK_SKEW_SEC ||
                manifest.expiresAt < nowSec - CLOCK_SKEW_SEC ||
                !signatureValid
            ) return@withLock if (revoked) null else paintable(existing)
            val high = withContext(Dispatchers.IO) {
                store.highWater(currentServer())
            }
            if (high != null &&
                (manifest.epoch < high.first ||
                    (manifest.epoch == high.first &&
                        manifest.version < high.second))
            ) return@withLock if (revoked) null else paintable(existing)
            if (existing != null && manifest.epoch == existing.epoch) {
                if (manifest.version < existing.version) {
                    return@withLock existing // replay/downgrade refused
                }
                if (manifest.version == existing.version) {
                    return@withLock if (manifest.sha256 == existing.sha256) {
                        existing
                    } else existing // same version, other bytes: refuse
                }
            }
            val packetBytes = readCapped(
                apiProvider.current().getHomePacket(manifest.version),
                HomePacketParser.MAX_PACKET_BYTES,
            ) ?: return@withLock if (revoked) null else paintable(existing)
            val packetSha = withContext(Dispatchers.Default) {
                HomePacketParser.sha256Hex(packetBytes)
            }
            if (packetBytes.size.toLong() != manifest.sizeBytes ||
                packetSha != manifest.sha256
            ) return@withLock if (revoked) null else paintable(existing)
            val applied = withContext(Dispatchers.IO) {
                store.apply(
                    packetBytes, manifest, currentServer(),
                    CacheGeneration.current, nowMs,
                )
            }
            applied ?: if (revoked) null else paintable(existing)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (revoked) null else paintable(existing)
        }
    }

    private suspend fun readCapped(
        response: retrofit2.Response<ResponseBody>,
        maxBytes: Int,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val body = response.body() ?: return@withContext null
        if (!response.isSuccessful) {
            runCatching { body.close() }
            return@withContext null
        }
        body.use { rb ->
            val declared = rb.contentLength()
            if (declared > maxBytes) return@withContext null
            val input = rb.byteStream()
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return@withContext null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    private companion object {
        const val ATTEMPT_THROTTLE_MS = 15L * 60L * 1000L
        const val CLOCK_SKEW_SEC = 3600L
    }
}
