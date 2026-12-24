package com.raddstream.app.network.models

import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException

/*
 * Helpers for the three v1 columns that are TEXT but hold a LIST.
 *
 * The truth they have to survive (verified against the live ledger, 2026-10-22):
 *  - `posts.genres`        → "Action, Adventure, Drama, Fantasy"        (CSV)
 *  - `posts.language`      → "Hindi + English + Japanese"               (not JSON either)
 *  - `posts.backdrop_urls` → '["https://a.jpg", "https://b.jpg"]'       (a JSON array
 *                            stored as a string), and sometimes one bare URL.
 * Gson cannot decode any of these into `List<String>` because the wire type is a String,
 * so [listOf] is the only sanctioned way to read them. It never throws: a malformed
 * "JSON array" falls back to CSV splitting, and a null stays an empty list.
 */
object WireText {

    /** Splits a CSV / " / "-joined / JSON-array-string column into trimmed, non-blank items. */
    fun listOf(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        if (text.startsWith("[")) {
            val parsed = try {
                val element = JsonParser.parseString(text)
                if (element.isJsonArray) {
                    element.asJsonArray.mapNotNull { item ->
                        if (item.isJsonNull) null else item.asString.trim().takeIf { it.isNotEmpty() }
                    }
                } else null
            } catch (e: JsonSyntaxException) {
                null
            } catch (e: IllegalStateException) {
                null
            }
            if (parsed != null) return parsed
        }
        // Strip stray brackets/quotes so a half-written JSON array still reads as items.
        val cleaned = text.trim('[', ']', '(', ')').replace("\"", " ")
        return splitOnAny(cleaned, ",", " / ", "+", ";", "|")
    }

    /** Splits on several separators at once, then trims and drops blanks and dups. */
    fun splitOnAny(text: String?, vararg separators: String): List<String> {
        val source = text?.trim().orEmpty()
        if (source.isEmpty()) return emptyList()
        // Qualified on purpose: inside this object an unqualified `listOf` is THIS member
        // function, so the short form would call itself forever on any non-JSON value.
        var parts: List<String> = kotlin.collections.listOf(source)
        for (separator in separators) {
            parts = parts.flatMap { it.split(separator) }
        }
        return parts.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    /** True when a v1 URL string is worth handing to any client at all. */
    fun isHttpUrl(raw: String?): Boolean {
        val value = raw?.trim()?.lowercase().orEmpty()
        return value.startsWith("http://") || value.startsWith("https://")
    }

    /**
     * True when a wire value means "nothing was recorded" — blank, "Unknown"
     * or "N/A", case-insensitive. The catalog serves these literally on
     * ~60–100k works (language 62,654 / country 102,877 / industry 103,608
     * rows, Nov 2026), and the app must never paint them: a missing value
     * renders as nothing, never as the word "Unknown".
     */
    fun isPlaceholder(value: String?): Boolean {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return true
        val lower = text.lowercase()
        return lower == "unknown" || lower == "n/a"
    }

    /** The inverse of [isPlaceholder]: a value a screen may show the user. */
    fun isKnownValue(value: String?): Boolean = !isPlaceholder(value)

    /**
     * A language name a screen may show: the same placeholder rule as
     * [isKnownValue] — "Unknown" and "N/A" languages are dropped at render.
     * "Multi" is dropped too: the server writes it on multi-audio works
     * (One Piece post 1459 carries language "Multi"), and it is a
     * multi-audio marker, not a language — it painted as "Series · Multi ·
     * 1 season" on the detail meta line. A multi-audio print still says so
     * through its dual-audio badge, never through a language word.
     * (The hero's [com.raddstream.app.ui.components.isKnownLanguage] is the
     * same rule; it delegates here so the two can never drift apart.)
     *
     * 3714: "Dual" is the same marker with two tracks (Avengers:
     * Endgame carries language "Dual"). Treating it as the work's
     * original language marked its English audio "English (dubbed)"
     * on Detail — a count is not a language, exactly like "Multi".
     */
    fun isKnownLanguage(value: String): Boolean {
        val text = value.trim()
        if (text.isEmpty()) return false
        if (text.lowercase() in setOf("multi", "dual", "dual audio", "dual-audio")) return false
        return isKnownValue(value)
    }

    /** A genre name a screen may show: the same placeholder rule. */
    fun isKnownGenre(value: String): Boolean = isKnownValue(value)

    /**
     * A print label a screen may show. Besides the generic placeholders,
     * the server's own fallback label "Unknown print" (catalog_api.py:1043 —
     * a print with no describable parts) is a placeholder too: the episode
     * title falls back to "Episode N", and the quality pill is hidden — the
     * print carries no quality label at all, so there is no "Print" fallback.
     */
    fun isKnownPrintLabel(value: String?): Boolean {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return false
        val lower = text.lowercase()
        return lower != "unknown" && lower != "n/a" && lower != "unknown print"
    }

    /**
     * Canonical language name, or null for placeholders. Server track
     * variants ("english-(net)", "hindi-(org)", "telugu-(site.com)")
     * are one language, never three. One helper for card, Detail and
     * quality selector, so Dub/Sub truth cannot drift between them.
     */
    fun normalizeLanguage(raw: String?): String? {
        var text = raw?.trim()?.lowercase()?.replace('_', '-') ?: return null
        text = text.substringBefore("-(").substringBefore(" (").trim()
        text = text.removeSuffix(" dubbed").removeSuffix(" dub").trim()
        if (text.isEmpty() || text in NON_LANGUAGES) return null
        LANGUAGE_ALIASES[text]?.let { return it }
        val head = text.substringBefore('-').trim()
        if (head != text) {
            LANGUAGE_ALIASES[head]?.let { return it }
            if (head in KNOWN_LANGUAGES) return head
        }
        return text.takeIf { it in KNOWN_LANGUAGES }
    }

    fun normalizedLanguages(values: Iterable<String?>): List<String> =
        values.mapNotNull(::normalizeLanguage).distinct()

    /** Display name for a canonical language ("hindi" -> "Hindi"). */
    fun languageDisplayName(canonical: String?): String? =
        normalizeLanguage(canonical)?.replaceFirstChar { it.uppercase() }

    /**
     * Ordered audio preference for a poster badge (24 Dec 2026,
     * owner correction: "Dual" confuses — the poster names ONE
     * language, the one this viewer will actually hear first).
     * An explicit Settings/Languages pick leads when it names a
     * real language; an explicit "Player default" is a no-stance
     * pick, so only the original may lead. Otherwise the region
     * order: Desi Hindi -> Urdu -> Punjabi, International
     * English, East Asian original first then Chinese -> Korean
     * -> Japanese. The original-language fallback itself is
     * applied by [chooseCardAudioLanguage] after this list.
     */
    fun orderedCardAudioLanguages(
        regionId: String?,
        explicitAudioLanguage: String?,
        originalLanguages: Iterable<String?> = emptyList(),
    ): List<String> {
        val originals = normalizedLanguages(originalLanguages)
        val explicitRaw = explicitAudioLanguage?.trim().orEmpty()
        if (explicitRaw.equals("player default", ignoreCase = true)) return originals
        val explicit = normalizeLanguage(explicitRaw)
        val regionOrder = when (regionId?.trim()?.lowercase()) {
            "international" -> listOf("english")
            "east_asian" -> originals + listOf("chinese", "korean", "japanese")
            else -> listOf("hindi", "urdu", "punjabi")
        }
        return (listOfNotNull(explicit) + regionOrder).distinct()
    }

    /**
     * The one audio language a card promises, canonical, or null
     * when the row proves none of preferred/original. A server
     * [cardLanguage] (separate Hindi/Tamil/English poster for one
     * title) leads, but only when the known audio list actually
     * carries it — a card word the tracks contradict is never
     * painted; with no audio list known the server's card word
     * is the assertion it sent. Then the ordered preference,
     * then the original. Never a count word.
     */
    fun chooseCardAudioLanguage(
        audioLanguages: Iterable<String?>,
        originalLanguages: Iterable<String?> = emptyList(),
        preferredLanguages: Iterable<String?> = listOf("hindi", "urdu", "punjabi"),
        cardLanguage: String? = null,
    ): String? {
        val audio = normalizedLanguages(audioLanguages)
        val card = normalizeLanguage(cardLanguage)
        if (card != null && (audio.isEmpty() || card in audio)) return card
        val preferred = normalizedLanguages(preferredLanguages)
        preferred.firstOrNull { it in audio }?.let { return it }
        return normalizedLanguages(originalLanguages).firstOrNull { it in audio }
    }

    /**
     * Card badge words, owner correction 24 Dec: never "Dual".
     * The badge names the chosen audio language actually present
     * (preferred/region first, else original — see
     * [chooseCardAudioLanguage]): "Hindi", "Urdu", "Punjabi",
     * "English", "Tamil", "Chinese". A non-preferred original
     * with proven English subtitles keeps the subtitle fact:
     * "Korean Eng Sub", "Thai Eng Sub" (subtitles are English,
     * never a Korean-subtitle meaning). No chosen language but
     * proven English subtitles = "Eng Sub"; nothing proven =
     * no badge. A non-English subtitle never earns Eng Sub.
     */
    fun cardBadgeLabel(
        audioLanguages: Iterable<String?>,
        englishSubtitled: Boolean?,
        originalLanguages: Iterable<String?> = emptyList(),
        preferredLanguages: Iterable<String?> = listOf("hindi", "urdu", "punjabi"),
        cardLanguage: String? = null,
    ): String? {
        val engSub = englishSubtitled == true
        val chosen = chooseCardAudioLanguage(
            audioLanguages, originalLanguages, preferredLanguages, cardLanguage,
        ) ?: run {
            // No preferred/original proof, but English subtitles
            // are proven and the audio is known: name that audio
            // ("Chinese Eng Sub", "Thai Eng Sub") instead of a
            // bare Eng Sub. English audio itself reads Eng Sub.
            // No subtitles proven = no badge, never a guess.
            if (!engSub) return null
            val first = normalizedLanguages(audioLanguages).firstOrNull()
                ?: return "Eng Sub"
            if (first == "english") return "Eng Sub"
            return languageDisplayName(first)?.plus(" Eng Sub") ?: "Eng Sub"
        }
        val name = languageDisplayName(chosen) ?: return if (engSub) "Eng Sub" else null
        val preferred = normalizedLanguages(preferredLanguages)
        val card = normalizeLanguage(cardLanguage)
        val plain = chosen in setOf("hindi", "urdu", "punjabi", "english") ||
            chosen in preferred || chosen == card
        return if (engSub && !plain) "$name Eng Sub" else name
    }

    /** Detail words: "Hindi dubbed", "Dual audio · Hindi", "Subtitles only". */
    fun detailDubSubLabel(
        audioLanguages: Iterable<String?>,
        subtitled: Boolean?,
        originalLanguages: Iterable<String?> = emptyList(),
    ): String? {
        val audio = normalizedLanguages(audioLanguages)
        val originals = normalizedLanguages(originalLanguages).toSet()
        val desi = listOf("hindi", "urdu", "punjabi").firstOrNull { it in audio }
        val name = desi?.replaceFirstChar { it.uppercase() }
        val base = when {
            desi != null && audio.size >= 2 -> "Dual audio · $name"
            desi != null && originals.isNotEmpty() && desi !in originals -> "$name dubbed"
            // Plain desi audio needs no lead: the Audio line says it.
            desi != null -> return null
            // Chinese/Korean/Thai audio + English subtitles is NOT
            // "subtitles only" — the Audio/Subtitles lines say it plain:
            // "Audio: Chinese · Subtitles: English" (owner 24 Dec).
            subtitled == true && audio.isNotEmpty() -> return null
            subtitled == true -> "Subtitles available"
            else -> return null
        }
        return base
    }

    /** Back-compat name: the card label. */
    fun dubSubLabel(
        audioLanguages: Iterable<String?>,
        subtitled: Boolean?,
        originalLanguages: Iterable<String?> = emptyList(),
    ): String? = cardBadgeLabel(audioLanguages, subtitled, originalLanguages)

    private val LANGUAGE_ALIASES = mapOf(
        "hi" to "hindi", "hin" to "hindi", "ur" to "urdu", "urd" to "urdu",
        "pa" to "punjabi", "pan" to "punjabi", "en" to "english", "eng" to "english",
        "ta" to "tamil", "tam" to "tamil", "te" to "telugu", "tel" to "telugu",
        "ml" to "malayalam", "mal" to "malayalam", "kn" to "kannada", "kan" to "kannada",
        "bn" to "bengali", "ben" to "bengali", "mr" to "marathi", "mar" to "marathi",
        "gu" to "gujarati", "guj" to "gujarati", "ko" to "korean", "kor" to "korean",
        "ja" to "japanese", "jpn" to "japanese", "zh" to "chinese", "chi" to "chinese",
        "zho" to "chinese", "mandarin" to "chinese", "putonghua" to "chinese",
        "es" to "spanish", "spa" to "spanish", "tr" to "turkish", "th" to "thai",
        "fr" to "french", "de" to "german", "it" to "italian", "pt" to "portuguese",
        "ru" to "russian", "fa" to "persian", "id" to "indonesian", "ms" to "malay",
        "fil" to "filipino", "tl" to "tagalog",
    )

    private val KNOWN_LANGUAGES = setOf(
        "hindi", "urdu", "punjabi", "english", "tamil", "telugu", "malayalam",
        "kannada", "bengali", "marathi", "gujarati", "korean", "japanese",
        "chinese", "cantonese", "spanish", "turkish", "thai", "french",
        "german", "italian", "portuguese", "russian", "persian", "indonesian",
        "malay", "filipino", "tagalog", "arabic", "khmer",
    )

    private val NON_LANGUAGES = setOf(
        "multi", "unknown", "n/a", "na", "dual audio", "dual", "original",
        "none", "other", "undetermined", "und",
    )
}
