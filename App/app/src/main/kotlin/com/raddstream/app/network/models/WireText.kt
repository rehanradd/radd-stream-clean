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
     * Upgrade a plain-http URL to https for a NAMED host (31 Dec 2026
     * extract-minted cleartext class: json_renditions NASA fix 2eae4aaf
     * covered one step type, but extract/decode/set/scavenged binds,
     * sidecars, step URLs, redirect downgrades and HLS inner URLs could
     * still mint http://; the release network-security config blocks
     * cleartext to every media host, so probe/player/download died
     * class=network http=0 while the checker followed the http->https
     * redirect and proved the host). An http-only named host is already
     * unfetchable in release, so upgrading cannot regress release.
     * Loopback, private/link-local, .local and IP-literal hosts stay
     * http: local proxies, LAN/dev servers and the plain-http fallback
     * backend are legitimate cleartext and a bare IP rarely has a TLS
     * certificate. Explicit :80 is dropped; other ports are kept.
     * No host is named here — the rule is scheme+host shape only.
     * Pure, so unit tests pin it without a network call.
     */
    fun upgradeCleartextUrl(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true)) return url
        val rest = url.substring(7)
        val authority = rest.substringBefore('/').substringBefore('?')
            .substringBefore('#')
        if (authority.isEmpty()) return url
        val hostPort = authority.substringAfterLast('@')
        // Bracketed IPv6 literal: no TLS-by-default, stay http.
        if (hostPort.startsWith("[")) return url
        val host = hostPort.substringBefore(':').lowercase()
        if (host.isEmpty() || host == "localhost" ||
            host.endsWith(".local") || isIpLiteral(host)
        ) return url
        val tail = rest.substring(authority.length)
        val upgradedAuthority = if (hostPort.endsWith(":80")) {
            authority.removeSuffix(":80")
        } else authority
        return "https://" + upgradedAuthority + tail
    }

    /** IPv4 dotted-quad or bracketed/colon IPv6 literal host. Pure. */
    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        return parts.size == 4 && parts.all { part ->
            part.isNotEmpty() && part.all { it.isDigit() } &&
                (part.toIntOrNull() ?: 256) in 0..255
        }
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
        text = text.removeSuffix(" dubbed").removeSuffix(" dub")
            .removeSuffix(" audio").removeSuffix(" language").trim()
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

    /**
     * Hindi/Urdu pair fallback, canonical: the one spoken language
     * tagged two ways (see LanguageDefaults.fallbackFor). Copy
     * matching (warm scope, download card) uses the same pair the
     * player uses, so an Urdu pick on a Hindi-only copy behaves
     * the same everywhere instead of playing in the player but
     * reading no-match on Detail/Download. Null for every other
     * language: no other silent substitution is honest.
     */
    fun audioFallbackLanguage(canonical: String?): String? =
        when (normalizeLanguage(canonical)) {
            "hindi" -> "urdu"
            "urdu" -> "hindi"
            else -> null
        }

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
     * Card badge words (owner 25 Dec 02:00-02:02 PKT): audio is
     * never None and never blank. The badge names the audio
     * actually available — a Hindi/Urdu/Punjabi dub when carried,
     * else the original language by name from metadata (Chinese,
     * Japanese, Thai, English, Russian, Italian, German, …),
     * else any carried audio, else "Original" when metadata is
     * unknown. "Eng Sub" is subtitle truth only and never
     * replaces the audio: proven English subtitles ride beside a
     * non-desi audio ("Korean Eng Sub", "Original Eng Sub");
     * English audio itself reads "English". A non-English
     * subtitle never earns Eng Sub.
     */
    fun cardBadgeLabel(
        audioLanguages: Iterable<String?>,
        englishSubtitled: Boolean?,
        originalLanguages: Iterable<String?> = emptyList(),
        preferredLanguages: Iterable<String?> = listOf("hindi", "urdu", "punjabi"),
        cardLanguage: String? = null,
    ): String {
        val engSub = englishSubtitled == true
        val audio = normalizedLanguages(audioLanguages)
        val chosen = chooseCardAudioLanguage(
            audioLanguages, originalLanguages, preferredLanguages, cardLanguage,
        ) ?: normalizedLanguages(originalLanguages).firstOrNull()
            ?: audio.firstOrNull()
        val name = chosen?.let { languageDisplayName(it) } ?: "Original"
        val card = normalizeLanguage(cardLanguage)
        val plain = chosen in setOf("hindi", "urdu", "punjabi", "english") ||
            (chosen != null && chosen == card)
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
    ): String = cardBadgeLabel(audioLanguages, subtitled, originalLanguages)

    // Any-language truth (25 Dec 2026): the dropdown/card/download
    // must name the audio actually inside the copy, whatever it is.
    // The old 33-name table normalised Arabic ("ar"/"ara"), Ukrainian,
    // Vietnamese, Dutch, Polish and most other real tracks to null,
    // so those copies read unknown/Original and could never be
    // picked. Codes are ISO 639-1 + 639-2/T (+ common 639-2/B).
    private val LANGUAGE_ALIASES = mapOf(
        "hi" to "hindi", "hin" to "hindi", "ur" to "urdu", "urd" to "urdu",
        "pa" to "punjabi", "pan" to "punjabi", "en" to "english", "eng" to "english",
        "ta" to "tamil", "tam" to "tamil", "te" to "telugu", "tel" to "telugu",
        "ml" to "malayalam", "mal" to "malayalam", "kn" to "kannada", "kan" to "kannada",
        "bn" to "bengali", "ben" to "bengali", "mr" to "marathi", "mar" to "marathi",
        "gu" to "gujarati", "guj" to "gujarati", "ko" to "korean", "kor" to "korean",
        "ja" to "japanese", "jpn" to "japanese", "zh" to "chinese", "chi" to "chinese",
        "zho" to "chinese", "mandarin" to "chinese", "putonghua" to "chinese",
        "yue" to "cantonese",
        "es" to "spanish", "spa" to "spanish", "castilian" to "spanish",
        "tr" to "turkish", "tur" to "turkish", "th" to "thai", "tha" to "thai",
        "fr" to "french", "fra" to "french", "fre" to "french",
        "de" to "german", "deu" to "german", "ger" to "german",
        "it" to "italian", "ita" to "italian",
        "pt" to "portuguese", "por" to "portuguese",
        "brazilian portuguese" to "portuguese",
        "ru" to "russian", "rus" to "russian",
        "fa" to "persian", "fas" to "persian", "per" to "persian", "farsi" to "persian",
        "id" to "indonesian", "ind" to "indonesian", "in" to "indonesian",
        "ms" to "malay", "msa" to "malay", "may" to "malay",
        "fil" to "filipino", "tl" to "tagalog", "tgl" to "tagalog",
        "ar" to "arabic", "ara" to "arabic",
        "uk" to "ukrainian", "ukr" to "ukrainian",
        "vi" to "vietnamese", "vie" to "vietnamese",
        "ps" to "pashto", "pus" to "pashto",
        "ne" to "nepali", "nep" to "nepali",
        "si" to "sinhala", "sin" to "sinhala",
        "as" to "assamese", "asm" to "assamese",
        "or" to "odia", "ori" to "odia", "ory" to "odia", "oriya" to "odia",
        "sd" to "sindhi", "snd" to "sindhi",
        "km" to "khmer", "khm" to "khmer", "cambodian" to "khmer",
        "nl" to "dutch", "nld" to "dutch", "dut" to "dutch", "flemish" to "dutch",
        "pl" to "polish", "pol" to "polish",
        "sv" to "swedish", "swe" to "swedish",
        "da" to "danish", "dan" to "danish",
        "no" to "norwegian", "nor" to "norwegian",
        "nb" to "norwegian", "nn" to "norwegian",
        "fi" to "finnish", "fin" to "finnish",
        "cs" to "czech", "ces" to "czech", "cze" to "czech",
        "hu" to "hungarian", "hun" to "hungarian",
        "ro" to "romanian", "ron" to "romanian", "rum" to "romanian",
        "el" to "greek", "ell" to "greek", "gre" to "greek",
        "he" to "hebrew", "heb" to "hebrew", "iw" to "hebrew",
        "my" to "burmese", "mya" to "burmese", "bur" to "burmese",
        "lo" to "lao", "lao" to "lao",
        "mn" to "mongolian", "mon" to "mongolian",
        "kk" to "kazakh", "kaz" to "kazakh",
        "uz" to "uzbek", "uzb" to "uzbek",
        "az" to "azerbaijani", "aze" to "azerbaijani",
        "ka" to "georgian", "kat" to "georgian", "geo" to "georgian",
        "hy" to "armenian", "hye" to "armenian", "arm" to "armenian",
        "am" to "amharic", "amh" to "amharic",
        "sw" to "swahili", "swa" to "swahili",
        "ku" to "kurdish", "kur" to "kurdish",
        "dv" to "dhivehi", "div" to "dhivehi",
        "ca" to "catalan", "cat" to "catalan",
        "hr" to "croatian", "hrv" to "croatian",
        "sr" to "serbian", "srp" to "serbian",
        "bg" to "bulgarian", "bul" to "bulgarian",
        "sk" to "slovak", "slk" to "slovak", "slo" to "slovak",
        "sl" to "slovenian", "slv" to "slovenian",
        "lt" to "lithuanian", "lit" to "lithuanian",
        "lv" to "latvian", "lav" to "latvian",
        "et" to "estonian", "est" to "estonian",
        "sq" to "albanian", "sqi" to "albanian", "alb" to "albanian",
        "mk" to "macedonian", "mkd" to "macedonian", "mac" to "macedonian",
        "bs" to "bosnian", "bos" to "bosnian",
        "is" to "icelandic", "isl" to "icelandic", "ice" to "icelandic",
        "ga" to "irish", "gle" to "irish",
        "cy" to "welsh", "cym" to "welsh", "wel" to "welsh",
        "eu" to "basque", "eus" to "basque", "baq" to "basque",
        "gl" to "galician", "glg" to "galician",
        "af" to "afrikaans", "afr" to "afrikaans",
        "zu" to "zulu", "zul" to "zulu",
        "xh" to "xhosa", "xho" to "xhosa",
        "ha" to "hausa", "hau" to "hausa",
        "yo" to "yoruba", "yor" to "yoruba",
        "ig" to "igbo", "ibo" to "igbo",
        "so" to "somali", "som" to "somali",
        "bo" to "tibetan", "bod" to "tibetan", "tib" to "tibetan",
        "prs" to "dari",
        "tg" to "tajik", "tgk" to "tajik",
        "tk" to "turkmen", "tuk" to "turkmen",
        "ky" to "kyrgyz", "kir" to "kyrgyz",
        "tt" to "tatar", "tat" to "tatar",
        "be" to "belarusian", "bel" to "belarusian",
        "lb" to "luxembourgish", "ltz" to "luxembourgish",
        "mt" to "maltese", "mlt" to "maltese",
        "la" to "latin", "lat" to "latin",
        "sa" to "sanskrit", "san" to "sanskrit",
        "jv" to "javanese", "jav" to "javanese",
        "su" to "sundanese", "sun" to "sundanese",
        "mg" to "malagasy", "mlg" to "malagasy",
        "mi" to "maori", "mri" to "maori", "mao" to "maori",
        "sm" to "samoan", "smo" to "samoan",
        "to" to "tongan", "ton" to "tongan",
        "fj" to "fijian", "fij" to "fijian",
        "haw" to "hawaiian",
        "ht" to "haitian", "hat" to "haitian",
        "yi" to "yiddish", "yid" to "yiddish",
        "eo" to "esperanto", "epo" to "esperanto",
    )

    private val KNOWN_LANGUAGES = setOf(
        "hindi", "urdu", "punjabi", "english", "tamil", "telugu", "malayalam",
        "kannada", "bengali", "marathi", "gujarati", "korean", "japanese",
        "chinese", "cantonese", "spanish", "turkish", "thai", "french",
        "german", "italian", "portuguese", "russian", "persian", "indonesian",
        "malay", "filipino", "tagalog", "arabic", "khmer",
        "ukrainian", "vietnamese", "pashto", "nepali", "sinhala", "assamese",
        "odia", "sindhi", "dutch", "polish", "swedish", "danish", "norwegian",
        "finnish", "czech", "hungarian", "romanian", "greek", "hebrew",
        "burmese", "lao", "mongolian", "kazakh", "uzbek", "azerbaijani",
        "georgian", "armenian", "amharic", "swahili", "kurdish", "dhivehi",
        "catalan", "croatian", "serbian", "bulgarian", "slovak", "slovenian",
        "lithuanian", "latvian", "estonian", "albanian", "macedonian",
        "bosnian", "icelandic", "irish", "welsh", "basque", "galician",
        "afrikaans", "zulu", "xhosa", "hausa", "yoruba", "igbo", "somali",
        "tibetan", "dari", "tajik", "turkmen", "kyrgyz", "tatar",
        "belarusian", "luxembourgish", "maltese", "latin", "sanskrit",
        "javanese", "sundanese", "malagasy", "maori", "samoan", "tongan",
        "fijian", "hawaiian", "haitian", "yiddish", "esperanto",
    )

    private val NON_LANGUAGES = setOf(
        "multi", "unknown", "n/a", "na", "dual audio", "dual", "original",
        "none", "other", "undetermined", "und",
    )
}
