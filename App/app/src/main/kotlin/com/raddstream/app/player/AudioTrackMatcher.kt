package com.raddstream.app.player

/*
 * ─────────────────────────────────────────────────────────────────────────────
 *  DUAL AUDIO — deciding which sound the user actually asked for
 * ─────────────────────────────────────────────────────────────────────────────
 * Half of this catalog is dual audio: the same file carries a Hindi track and an
 * English track (anime carries Japanese and a dub). Media3 picks a track with its own
 * locale heuristics, which is wrong here in a specific, boring way — it reads the
 * device locale, not what the user set for this app, and it happily plays English on a
 * Hindi-first user whose phone is set to English.
 *
 * This file is the decision. It is deliberately plain Kotlin: NO android.* and NO
 * androidx.media3 import, because a rule nobody can run on a JVM is a rule nobody can
 * trust. The player layer maps its own `Tracks` into [AudioCandidate] rows, calls
 * [AudioTrackMatcher.match], and maps the returned id back into a
 * `TrackSelectionOverride`. Everything that is hard — BCP-47 sloppiness, tracks whose
 * only clue is a human label, the difference between "no preference matched" and
 * "preference already satisfied" — lives here where a unit test can reach it.
 */

/**
 * One audio track, reduced to what a language decision needs.
 *
 * [id] is opaque on purpose: it is whatever the caller can turn back into a selection
 * (Media3's `g<group>-t<index>` in the player), so this policy never has to know how a
 * track is addressed. [selected] is the player's own answer, not a guess — idempotence
 * depends on it. [supported] is kept because recommending a track the renderer cannot
 * decode would be a promise the caller cannot keep.
 */
data class AudioCandidate(
    val id: String,
    val language: String? = null,
    val label: String? = null,
    val selected: Boolean = false,
    val supported: Boolean = true,
)

/**
 * Pure audio-track policy: given what the stream offers and what the user prefers, say
 * which track to select — or say nothing.
 *
 * No side effects, no I/O, no Android: the whole class is safe to call from a JVM test
 * and from any thread.
 */
object AudioTrackMatcher {

    /**
     * Collapses any spelling of a language — a BCP-47 primary subtag, its ISO-639-1 or
     * ISO-639-2 form, a 639-2/B variant, or the English name a lazy muxer typed into the
     * atom — to one canonical 3-letter code. Region and variant subtags are dropped;
     * unknown text comes back lowercased so a caller can still compare it honestly.
     *
     * WHY THIS EXISTS: "hi" and "hin" are the same language written by two different
     * standards (ISO-639-1 and ISO-639-2/T), and which one a stream uses depends on who
     * muxed it, not on what it contains. MP4 `©lan` atoms ship 3-letter, HLS `CODECS`/
     * manifest `LANGUAGE=` attributes ship either, and Media3 hands the string through
     * untouched. Comparing the two literally would make a Hindi-first user's preference
     * silently miss every Hindi track that the packager happened to call "hi" — exactly
     * the bug this feature is here to fix. Only the languages this catalog actually
     * carries are tabled; guessing at the rest would invent mappings nobody can audit.
     */
    fun canonicalLanguageCode(tag: String?): String? {
        val primary = tag?.trim()?.lowercase()
            ?.substringBefore('-')
            ?.substringBefore('_')
            ?.takeWhile { it in 'a'..'z' }
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return TWO_TO_THREE[primary] ?: VARIANT_TO_CANONICAL[primary]
            ?: NAME_TO_CODE[primary] ?: primary
    }

    /**
     * Which track to select, or null meaning "leave the player's own default alone".
     *
     * WHY NULL IS A REAL ANSWER: two different situations both end with no candidate —
     * the stream has nothing in the user's language, and the user's language is already
     * playing. In both, forcing a selection would make the app worse than doing nothing:
     * the first would pick a track that is not what anybody asked for, the second would
     * rewrite a working override and re-initialise the audio renderer mid-playback. The
     * caller treats null as "no change", which is the honest reading of both.
     *
     * Precedence is the ladder a human would climb: an exact tag match on the preferred
     * language wins; then a track whose label merely says the name ("Hindi", "[EN]",
     * "Multi Audio (Japanese)"), because plenty of packs carry no language atom at all;
     * then the same two steps for the fallback language; then nothing.
     */
    fun match(
        tracks: List<AudioCandidate>,
        preferred: String?,
        fallback: String? = null,
        secondFallback: String? = null,
    ): String? {
        if (tracks.isEmpty()) return null
        // Lane4 audio proof: "Player default"/"Off" is the viewer's whole
        // instruction. It must not fall through to a region fallback (or
        // hunt a label that happens to say "off") and override that pick.
        val preferredText = preferred?.trim()
        if (preferredText.equals(PLAYER_DEFAULT, ignoreCase = true) ||
            preferredText.equals(OFF, ignoreCase = true)
        ) return null
        val requests = listOfNotNull(languageRequestFor(preferred), languageRequestFor(fallback), languageRequestFor(secondFallback))
            .distinctBy { it.code ?: it.name }
        for (request in requests) {
            when (val pick = pickFor(tracks, request)) {
                is Pick.One -> return pick.id
                // The preference is already playing: stopping here is the point, not a
                // failure, so a lower-ranked fallback must not steal the choice.
                Pick.Satisfied -> return null
                Pick.None -> Unit
            }
        }
        return null
    }

    /**
     * Next supported track after the current one, wrapping; null when cycling is not
     * worth offering (fewer than two playable tracks — swapping to the same sound is a
     * no-op the user reads as a broken button).
     *
     * [currentId] comes from the caller's UI state because after a manual pick the player
     * may not have reported the change back yet; without it the gesture would step on the
     * track already chosen. With neither a hint nor a flag, the player's own default is
     * its first track, which is the same assumption Media3 makes.
     */
    /**
     * 3856: like [match] but always names the desired track, even when
     * it is already flagged selected. The caller compares against the
     * ACTUAL selected id (Media3 report), not UI intent: intent said
     * Hindi while Korean/Japanese actually played, and the old
     * intent-equality early-return never installed the override.
     * Null only when no track carries the preferred/fallback language
     * — Hindi is default only if a Hindi track exists.
     */
    fun matchForced(
        tracks: List<AudioCandidate>,
        preferred: String?,
        fallback: String? = null,
        secondFallback: String? = null,
    ): String? = match(
        tracks.map { it.copy(selected = false) }, preferred, fallback, secondFallback,
    )

    fun cycle(tracks: List<AudioCandidate>, currentId: String? = null): String? {
        val pool = tracks.filter { it.supported }
        if (pool.size < 2) return null
        val byId = pool.indexOfFirst { it.id == currentId }
        val byFlag = pool.indexOfFirst { it.selected }
        val index = when {
            byId >= 0 -> byId
            byFlag >= 0 -> byFlag
            else -> 0
        }
        return pool[(index + 1) % pool.size].id
    }

    /** The English name for one language, when this catalog knows it; null otherwise. */
    fun displayName(tag: String?): String? = canonicalLanguageCode(tag)?.let { CODE_TO_NAME[it] }

    /**
     * D4 (player universality): the BCP-47 tag Media3 wants for the preferred text
     * language, from the same stored spelling the subtitle policy reads — a display
     * name ("English"), a 2- or 3-letter tag ("en", "hin"), or a tagged form
     * ("hi-IN"). A known catalog language comes back in its 2-letter form, which is
     * what Media3 compares track tags against; a well-formed 2/3-letter code for a
     * language outside the catalog table passes through untouched, because it is
     * already a valid primary subtag.
     *
     * Null means "no language to prefer", and it covers the three non-language
     * spellings the store can hold: never-set (null/blank), the literal "Off", and
     * the literal "Player default" — the last two are viewer choices, and neither
     * may leak into the controller as a language tag ("Off" would canonicalise to
     * "off", a 3-letter string that matches nothing). An unknown name ("Klingon")
     * is also null rather than a guessed tag, and "und" is a missing value, not a
     * language. The caller writes the null through as well, so a preference that
     * moves to Off clears a tag an earlier preference wrote.
     */
    fun preferredTextLanguageTag(preferred: String?): String? {
        val text = preferred?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (text.equals("Off", ignoreCase = true)) return null
        if (text.equals("Player default", ignoreCase = true)) return null
        val code = canonicalLanguageCode(text) ?: return null
        if (code == "off" || code == "und") return null
        if (CODE_TO_NAME.containsKey(code)) return THREE_TO_TWO[code] ?: code
        if (code.length in 2..3 && code.all { it in 'a'..'z' }) return code
        return null
    }

    /**
     * B2 (player-universality): the BCP-47 tag to hand Media3's track
     * selector as its standing audio-language preference, or null when
     * there is nothing worth handing over.
     *
     * The value goes through the same mapping the matcher itself uses
     * ([canonicalLanguageCode]), so a preference spelled "Hindi", "hi"
     * or "hin" all resolve to the same tag the match would have picked
     * — and a code the table does not know ("swa") passes through
     * untouched, because Media3 normalises 639-2 to 639-1 itself. The
     * stored words that are not a language at all return null, so the
     * selector preference is cleared instead of set to a word no track
     * could ever match: the explicit "Player default" pick (the stored
     * spelling of "leave it to the player"), "Off", and the muxer's
     * "und" (no language recorded).
     */
    fun preferredAudioLanguageTag(preference: String?): String? {
        val text = preference?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (text.equals(PLAYER_DEFAULT, ignoreCase = true) || text.equals(OFF, ignoreCase = true)) return null
        val canonical = canonicalLanguageCode(text) ?: return null
        if (canonical == UNDETERMINED) return null
        // A language this catalog knows: its BCP-47 (2-letter) form.
        THREE_TO_TWO[canonical]?.let { return it }
        // A bare code the table does not know: pass it through — a word
        // longer than a code is not a language and stays null.
        return canonical.takeIf { it.length in 2..3 }
    }

    /**
     * A language tag a screen may PRINT, trimmed — null when there is nothing
     * worth printing. A muxer that never recorded a language writes "und"
     * (Media3's undetermined code), and the catalog writes "Unknown" / "N/A"
     * where a language was never recorded; both are missing values, not
     * languages, so the track sheet shows the bare track label ("Audio 1",
     * "Subtitles") instead of "und" or "Unknown". Anything else passes
     * through untouched — a language this catalog does not know by name is
     * still a real language. Display only: matching still reads the raw tag.
     */
    fun displayableLanguageTag(tag: String?): String? {
        val text = tag?.trim().orEmpty()
        if (text.isEmpty()) return null
        val lower = text.lowercase()
        if (lower == "unknown" || lower == "n/a" || lower == "und") return null
        return text
    }

    /**
     * Video-audit #17 (27 Nov 2026): a muxer-generated track id is not a
     * name. HLS packagers label their audio renditions `audio_0`,
     * `audio_1` (and subtitles `sub_0`, `track_2`) — the stream's internal
     * id, which Media3 hands through as the format label. Printing it is
     * raw backend data leaking into the UI ("Audio: audio_0" on the Madani
     * pause line). A label that is only a kind word plus a number is
     * missing, not a name, so callers fall through to the language or the
     * numbered fallback instead.
     */
    fun isRawTrackId(label: String?): Boolean {
        val text = label?.trim().orEmpty()
        if (text.isEmpty()) return false
        return RAW_TRACK_ID.matches(text)
    }

    /**
     * PL-15 (7 Dec 2026): a release-group's site tag is not a name
     * either. Muxers stamp the track title with the site that packed
     * the file — "MoviezGuru.vip", "FilmyZilla.win" — a single word
     * with a dot-suffix and no spaces, which no human label looks
     * like (real names carry spaces, or are one word with no dot).
     * Callers fall through to the language or the numbered fallback
     * instead of printing the tag. Conservative by design: the suffix
     * must be 2–4 lowercase alphanumerics, so "v2.0", "Pt. 1" and
     * "Hindi" all survive.
     */
    fun isSiteTagLabel(label: String?): Boolean {
        val text = label?.trim().orEmpty()
        if (text.isEmpty() || ' ' in text) return false
        return SITE_TAG_LABEL.matches(text)
    }

    /**
     * The name a screen may print for one audio track: the real language
     * ("Urdu") when the track declares one, else its own label when that
     * label is a human word — never a raw track id, never a placeholder.
     * Null means the track has nothing worth printing, and the caller
     * omits the field instead of inventing a name.
     */
    fun displayAudioName(language: String?, label: String?): String? =
        // Alone, a declared tag wins over label decoration. The
        // shared-tag case (every dub stamped "en", labels Hindi /
        // English) is resolved with list context in TrackMapper
        // and in match tiers below.
        displayName(language)
            ?: label?.trim()?.takeIf { it.isNotEmpty() && !isRawTrackId(it) && !isSiteTagLabel(it) }

    /** Effective language code: conflicting unambiguous label wins over tag. */
    fun effectiveLanguageCode(language: String?, label: String?): String? {
        val labelCode = languageCodeFromLabel(label)
        val tagCode = canonicalLanguageCode(language)
        return if (labelCode != null && tagCode != null && labelCode != tagCode) labelCode else tagCode ?: labelCode
    }

    /**
     * Lane4 audio proof: the one language a human label unambiguously
     * names, as a canonical code — "[EN]" -> eng, "Multi Audio
     * (Japanese)" -> jpn, "Audio - Hindi" -> hin. Null when the label
     * names none, or names two ("Hin/Eng" is a dual-audio claim, not
     * proof of which sound this single track carries), so a manual
     * pick of a label-only track persists only honest language truth
     * and the stored preference cannot revert the pick on re-report.
     */
    fun languageCodeFromLabel(label: String?): String? {
        val text = label?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = text.lowercase()
        // Negated label names what the track is NOT.
        if (lower.startsWith("non-") || lower.startsWith("non ") ||
            lower.startsWith("no ") || lower.startsWith("without ")
        ) return null
        val found = LinkedHashSet<String>()
        for ((code, name) in CODE_TO_NAME) {
            if (matchesToken(text, name)) found.add(code)
        }
        for (token in Regex("[a-z]+").findAll(lower).map { it.value }) {
            val code = TWO_TO_THREE[token] ?: VARIANT_TO_CANONICAL[token]
                ?: token.takeIf { CODE_TO_NAME.containsKey(it) }
            if (code != null) found.add(code)
        }
        return found.singleOrNull()
    }

    private val RAW_TRACK_ID = Regex("""(?i)^(audio|sub|subtitle|track|video|a|v|s)[_-]?\d+$""")
    private val SITE_TAG_LABEL = Regex("""^[^\s.]+\.[a-z0-9]{2,4}$""")

    // ── internals ────────────────────────────────────────────────────────────────

    private sealed interface Pick {
        data object None : Pick
        data object Satisfied : Pick
        data class One(val id: String) : Pick
    }

    /** A resolved preference: a canonical code when one is known, plus the text to hunt for. */
    private data class LanguageRequest(val code: String?, val name: String)

    private fun languageRequestFor(raw: String?): LanguageRequest? {
        val text = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (text == "player default" || text == "off" || text == "und" ||
            text == "unknown" || text == "n/a"
        ) return null
        // Any-language: a bare 2-3 letter code outside the table
        // still tag-matches a track carrying that same code; only
        // a word longer than a code needs the name table.
        val code = canonicalLanguageCode(text)?.takeIf {
            CODE_TO_NAME.containsKey(it) || it.length in 2..3
        }
        return LanguageRequest(code = code, name = code?.let { CODE_TO_NAME[it] } ?: text)
    }

    private fun pickFor(tracks: List<AudioCandidate>, request: LanguageRequest): Pick {
        // Tier 1: exact declared tag (label agrees or is silent).
        // Tier 2: shared tag with conflicting label language —
        // every dub stamped "en", labels Hindi/English: label is
        // the sound. Tier 3: label-only tracks.
        val tagCounts = tracks.groupingBy { canonicalLanguageCode(it.language) }.eachCount()
        fun sharedTag(t: AudioCandidate): Boolean =
            (tagCounts[canonicalLanguageCode(t.language)] ?: 0) > 1
        val byTag = if (request.code == null) emptyList() else tracks.filter {
            canonicalLanguageCode(it.language) == request.code &&
                !(sharedTag(it) && languageCodeFromLabel(it.label) != null &&
                    languageCodeFromLabel(it.label) != request.code)
        }
        decide(byTag)?.let { return it }
        val bySharedLabel = if (request.code == null) emptyList() else tracks.filter {
            sharedTag(it) && languageCodeFromLabel(it.label) == request.code &&
                canonicalLanguageCode(it.language) != request.code
        }
        decide(bySharedLabel)?.let { return it }
        val byLabel = tracks.filter {
            canonicalLanguageCode(it.language) == null && mentionsLanguage(it.label, request)
        }
        decide(byLabel)?.let { return it }

        return Pick.None
    }

    /**
     * Turns a ranked candidate list into a decision. Already-selected wins over
     * available: a matching track that plays is the request being fulfilled, and there is
     * nothing left for the policy to do about it.
     */
    private fun decide(matches: List<AudioCandidate>): Pick? {
        if (matches.isEmpty()) return null
        // Lane4: a selected-but-unsupported track is silence, not proof
        // the preference is playing; a supported same-language row wins.
        if (matches.any { it.selected && it.supported }) return Pick.Satisfied
        val usable = matches.firstOrNull { it.supported } ?: return null
        return Pick.One(usable.id)
    }

    /** True when the atom names a language this catalog is known to carry. */
    private fun declaresLanguage(tag: String?): Boolean {
        val code = canonicalLanguageCode(tag) ?: return false
        return CODE_TO_NAME.containsKey(code)
    }

    /**
     * Human-label fallback: packagers write "Hindi", " Hindi Dubbed", "[EN]" and
     * "(Hin/Eng)" interchangeably, so a known language is matched by its name and by the
     * code as a standalone token.
     *
     * An unknown preference string is matched by token only, never by substring: "und" as
     * free text must not light up "Surrounded by reverb". The code test can still fire on a
     * label where an abbreviation is a real coincidence, which is precisely why a declared
     * language atom always outranks it.
     */
    private fun mentionsLanguage(label: String?, request: LanguageRequest): Boolean {
        val text = label?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val code = request.code
        if (code == null) return matchesToken(text, request.name)
        // Lane4: "Non-English"/"No Hindi" names the language it is NOT.
        val lower = text.lowercase()
        val nameLower = request.name.lowercase()
        if (lower.contains("non-$nameLower") || lower.contains("non $nameLower") ||
            lower.contains("no $nameLower") || lower.contains("no-$nameLower") ||
            lower.contains("without $nameLower") || lower.contains("$nameLower-free") ||
            lower.contains("$nameLower free")
        ) return false
        // Lane10: word-boundary name match — "Englishman" is not an
        // English track claim.
        if (matchesToken(text, request.name)) return true
        val short = TWO_TO_THREE.entries.firstOrNull { it.value == code }?.key
        return listOf(code, short).filterNotNull().any { matchesToken(text, it) }
    }

    private fun matchesToken(text: String, token: String): Boolean =
        Regex("""\b""" + Regex.escape(token) + """\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)

    // ── language tables ──────────────────────────────────────────────────────

    /**
     * The catalog's language set, ISO-639-1 to ISO-639-2/T. Indian dubs are the reason
     * this table is not just "en/ja/es" — South Indian releases arrive as "ta"/"te" as
     * often as "tam"/"tel".
     */
    private val TWO_TO_THREE = mapOf(
        "hi" to "hin", "en" to "eng", "ja" to "jpn", "ta" to "tam", "te" to "tel",
        "ml" to "mal", "kn" to "kan", "bn" to "ben", "pa" to "pan", "mr" to "mar",
        "gu" to "guj", "ur" to "urd", "es" to "spa", "fr" to "fra", "ko" to "kor",
        "zh" to "zho",
        // B1 (9 Dec 2026): the catalog's other dubs — Russian/Ukrainian first
        // (insertunit's 9-track case), then Portuguese, German, Arabic, Turkish.
        "ru" to "rus", "uk" to "ukr", "pt" to "por", "de" to "deu", "ar" to "ara",
        "tr" to "tur",
        // Lane10: catalog South-Asian + common dub codes that fell
        // through as unknown (subtitle matcher shares this table).
        "or" to "ori", "as" to "asm", "ne" to "nep", "si" to "sin",
        "ps" to "pus", "fa" to "fas", "id" to "ind", "vi" to "vie",
        "th" to "tha", "it" to "ita", "fil" to "fil",
        // Any-language (25 Dec 2026): aligned with WireText so a
        // dropdown pick by name tag-matches the inside track.
        "tl" to "tgl", "ms" to "msa", "km" to "khm", "sd" to "snd",
        "nl" to "nld", "pl" to "pol", "sv" to "swe", "da" to "dan",
        "nb" to "nor", "nn" to "nor", "no" to "nor", "fi" to "fin",
        "cs" to "ces", "hu" to "hun", "ro" to "ron", "el" to "ell",
        "iw" to "heb", "he" to "heb", "my" to "mya", "lo" to "lao",
        "mn" to "mon", "kk" to "kaz", "uz" to "uzb", "az" to "aze",
        "ka" to "kat", "hy" to "hye", "am" to "amh", "sw" to "swa",
        "ku" to "kur", "dv" to "div", "ca" to "cat", "hr" to "hrv",
        "sr" to "srp", "bg" to "bul", "sk" to "slk", "sl" to "slv",
        "lt" to "lit", "lv" to "lav", "et" to "est", "sq" to "sqi",
        "mk" to "mkd", "bs" to "bos", "is" to "isl", "ga" to "gle",
        "cy" to "cym", "eu" to "eus", "gl" to "glg", "af" to "afr",
        "zu" to "zul", "xh" to "xho", "ha" to "hau", "yo" to "yor",
        "ig" to "ibo", "so" to "som", "bo" to "bod", "tg" to "tgk",
        "tk" to "tuk", "ky" to "kir", "tt" to "tat", "be" to "bel",
        "lb" to "ltz", "mt" to "mlt", "la" to "lat", "sa" to "san",
        "jv" to "jav", "su" to "sun", "mg" to "mlg", "mi" to "mri",
        "sm" to "smo", "to" to "ton", "fj" to "fij", "ht" to "hat",
        "yi" to "yid", "eo" to "epo",
    )

    /** 639-2/B and retired forms still emitted by old muxers. */
    private val VARIANT_TO_CANONICAL = mapOf(
        "jap" to "jpn", "fre" to "fra", "chi" to "zho",
        "dut" to "nld", "ger" to "deu", "cze" to "ces", "rum" to "ron",
        "gre" to "ell", "bur" to "mya", "geo" to "kat", "arm" to "hye",
        "alb" to "sqi", "mac" to "mkd", "ice" to "isl", "wel" to "cym",
        "baq" to "eus", "per" to "fas", "may" to "msa", "slo" to "slk",
        "tib" to "bod", "mao" to "mri", "ory" to "ori",
    )

    /** The reverse of [TWO_TO_THREE]: a canonical code back to its BCP-47 form. */
    private val THREE_TO_TWO = TWO_TO_THREE.entries.associate { it.value to it.key }

    /** Stored spellings that are not a language ([preferredAudioLanguageTag]). */
    private const val PLAYER_DEFAULT = "Player default"
    private const val OFF = "Off"
    private const val UNDETERMINED = "und"

    /** Display names double as the label-matching vocabulary. */
    private val CODE_TO_NAME = mapOf(
        "hin" to "Hindi", "eng" to "English", "jpn" to "Japanese", "tam" to "Tamil",
        "tel" to "Telugu", "mal" to "Malayalam", "kan" to "Kannada", "ben" to "Bengali",
        "pan" to "Punjabi", "mar" to "Marathi", "guj" to "Gujarati", "urd" to "Urdu",
        "spa" to "Spanish", "fra" to "French", "kor" to "Korean", "zho" to "Chinese",
        // B1 (9 Dec 2026): matches the TWO_TO_THREE additions above.
        "rus" to "Russian", "ukr" to "Ukrainian", "por" to "Portuguese",
        "deu" to "German", "ara" to "Arabic", "tur" to "Turkish",
        "ori" to "Odia", "asm" to "Assamese", "nep" to "Nepali",
        "sin" to "Sinhala", "pus" to "Pashto", "fas" to "Persian",
        "ind" to "Indonesian", "vie" to "Vietnamese", "tha" to "Thai",
        "ita" to "Italian", "fil" to "Filipino",
        "tgl" to "Tagalog", "msa" to "Malay", "khm" to "Khmer",
        "snd" to "Sindhi", "yue" to "Cantonese",
        "nld" to "Dutch", "pol" to "Polish", "swe" to "Swedish",
        "dan" to "Danish", "nor" to "Norwegian", "fin" to "Finnish",
        "ces" to "Czech", "hun" to "Hungarian", "ron" to "Romanian",
        "ell" to "Greek", "heb" to "Hebrew", "mya" to "Burmese",
        "lao" to "Lao", "mon" to "Mongolian", "kaz" to "Kazakh",
        "uzb" to "Uzbek", "aze" to "Azerbaijani", "kat" to "Georgian",
        "hye" to "Armenian", "amh" to "Amharic", "swa" to "Swahili",
        "kur" to "Kurdish", "div" to "Dhivehi", "cat" to "Catalan",
        "hrv" to "Croatian", "srp" to "Serbian", "bul" to "Bulgarian",
        "slk" to "Slovak", "slv" to "Slovenian", "lit" to "Lithuanian",
        "lav" to "Latvian", "est" to "Estonian", "sqi" to "Albanian",
        "mkd" to "Macedonian", "bos" to "Bosnian", "isl" to "Icelandic",
        "gle" to "Irish", "cym" to "Welsh", "eus" to "Basque",
        "glg" to "Galician", "afr" to "Afrikaans", "zul" to "Zulu",
        "xho" to "Xhosa", "hau" to "Hausa", "yor" to "Yoruba",
        "ibo" to "Igbo", "som" to "Somali", "bod" to "Tibetan",
        "prs" to "Dari", "tgk" to "Tajik", "tuk" to "Turkmen",
        "kir" to "Kyrgyz", "tat" to "Tatar", "bel" to "Belarusian",
        "ltz" to "Luxembourgish", "mlt" to "Maltese", "lat" to "Latin",
        "san" to "Sanskrit", "jav" to "Javanese", "sun" to "Sundanese",
        "mlg" to "Malagasy", "mri" to "Maori", "smo" to "Samoan",
        "ton" to "Tongan", "fij" to "Fijian", "haw" to "Hawaiian",
        "hat" to "Haitian", "yid" to "Yiddish", "epo" to "Esperanto",
    )

    private val NAME_TO_CODE = CODE_TO_NAME.entries.associate { it.value.lowercase() to it.key }
}
