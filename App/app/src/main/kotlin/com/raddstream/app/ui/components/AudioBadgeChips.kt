package com.raddstream.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.data.UserRegion
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.cardLanguageEffective
import com.raddstream.app.ui.theme.RaddTokens

/**
 * The audio fact a browser needs before tapping: is this the Hindi or Urdu dub, or the
 * original? On a catalog this mixed the answer decides whether the title is watchable at
 * all, so it goes on the tile instead of being discovered on the detail screen.
 *
 * Every badge here is a claim the served row actually supports — see [TileAudioBadges] for
 * the rule and for the cases the tile deliberately stays quiet about.
 */
enum class TileAudioBadge(val label: String, val a11y: String) {
    HINDI_DUBBED("Hindi", "Hindi dub"),
    URDU_DUBBED("Urdu", "Urdu dub"),
    PUNJABI_DUBBED("Punjabi", "Punjabi dub"),
    HINDI("Hindi", "Hindi audio"),
    URDU("Urdu", "Urdu audio"),
    PUNJABI("Punjabi", "Punjabi audio");

    /** Whether this badge already names [language]. */
    fun namesLanguage(language: String): Boolean {
        val lang = TileAudioBadges.normalizeLanguage(language) ?: return false
        return when (this) {
            HINDI_DUBBED, HINDI -> lang == "hindi"
            URDU_DUBBED, URDU -> lang == "urdu"
            PUNJABI_DUBBED, PUNJABI -> lang == "punjabi"
        }
    }
}

/**
 * Whose ears the poster badge answers for: the viewer's region
 * plus their explicit Settings/Languages audio pick when one is
 * stored. Provided once by NavGraph from the settings store, so
 * Home, Search, hero and Detail-similar posters all name the
 * same language for the same row. The default is the shipped
 * Desi region with no explicit pick (previews, tests, and any
 * surface composed outside the graph).
 */
data class CardAudioPreference(
    val regionId: String = UserRegion.DEFAULT,
    val explicitAudioLanguage: String? = null,
) {
    companion object {
        val DEFAULT = CardAudioPreference()
    }
}

/** The badge preference in force for every poster under the graph. */
val LocalCardAudioPreference = compositionLocalOf { CardAudioPreference.DEFAULT }

/**
 * The tile-level rules, kept out of the composable so they can be argued with in a JVM test.
 *
 * Three sources of truth, all already on the row:
 *  - `language` — the work's audio languages. Two or more is the same test
 *    `release_descriptor._detect_audio` uses for a dual-audio print.
 *  - `industry` — which language this work was MADE in. A dub badge is only raised when a
 *    listed audio language is not that industry's own, so Bollywood-in-Hindi stays plain
 *    while an Anime or K-drama carrying Hindi is called dubbed. The ledger's own
 *    `South Indian (Hindi Dubbed)` industry maps to the southern originals, which is
 *    exactly how it reads: the Hindi track is the dub, the Telugu one is not.
 *  - `subtitled` — the server's per-work existence test over its prints.
 *
 * What is NOT guessed: an unknown or absent industry means we cannot know what was
 * original, so no dub chip appears rather than a coin flip; and a null `subtitled` (a
 * server that predates the key) earns no badge.
 */
object TileAudioBadges {

    /** One premium pill on a tile: Dub/Sub truth, never a raw language list. */
    const val MAX_ON_TILE = 1

    internal val HINDI = setOf("hindi")
    internal val URDU = setOf("urdu")
    private val DESI = listOf("hindi", "urdu", "punjabi")

    /** Languages a work of this industry was originally produced in. */
    private val originalsOf: List<Pair<List<String>, Set<String>>> = listOf(
        listOf("bollywood", "hindi movie", "hindi series") to setOf("hindi"),
        listOf("south indian", "dubbed") to setOf("tamil", "telugu", "malayalam", "kannada"),
        listOf("tollywood", "telugu") to setOf("telugu"),
        listOf("kollywood", "tamil") to setOf("tamil"),
        listOf("mollywood", "malayalam") to setOf("malayalam"),
        listOf("sandalwood", "kannada") to setOf("kannada"),
        listOf("pollywood", "punjabi") to setOf("punjabi"),
        listOf("bengali") to setOf("bengali"),
        listOf("marathi") to setOf("marathi"),
        listOf("gujarati") to setOf("gujarati"),
        listOf("hollywood", "wwe", "american") to setOf("english"),
        listOf("k-drama", "korean") to setOf("korean"),
        listOf("c-drama", "chinese", "mandarin") to setOf("chinese"),
        listOf("anime", "japanese") to setOf("japanese"),
        listOf("pakistan") to setOf("urdu", "punjabi"),
    )

    private val countryOriginals = mapOf(
        "japan" to setOf("japanese"), "jp" to setOf("japanese"),
        "south korea" to setOf("korean"), "korea" to setOf("korean"), "kr" to setOf("korean"),
        "spain" to setOf("spanish"), "es" to setOf("spanish"),
        "united states" to setOf("english"), "usa" to setOf("english"), "us" to setOf("english"),
        "united kingdom" to setOf("english"), "uk" to setOf("english"), "gb" to setOf("english"),
        "china" to setOf("chinese"), "cn" to setOf("chinese"),
        "turkey" to setOf("turkish"), "türkiye" to setOf("turkish"), "tr" to setOf("turkish"),
        "thailand" to setOf("thai"), "th" to setOf("thai"),
        "france" to setOf("french"), "fr" to setOf("french"),
        "germany" to setOf("german"), "de" to setOf("german"),
        "italy" to setOf("italian"), "it" to setOf("italian"),
        "portugal" to setOf("portuguese"), "brazil" to setOf("portuguese"),
        "russia" to setOf("russian"), "ru" to setOf("russian"),
        "iran" to setOf("persian"), "ir" to setOf("persian"),
        "indonesia" to setOf("indonesian"), "id" to setOf("indonesian"),
        "malaysia" to setOf("malay"), "my" to setOf("malay"),
        "philippines" to setOf("filipino", "tagalog"), "ph" to setOf("filipino", "tagalog"),
        "pakistan" to setOf("urdu", "punjabi"), "pk" to setOf("urdu", "punjabi"),
    )

    fun normalizeLanguage(raw: String?): String? = WireText.normalizeLanguage(raw)

    fun audioLanguages(post: Post): List<String> {
        // Both wire shapes: the joined `language` string and the
        // `languages` list (v2, and v1 when sent). One shape alone
        // must still badge from the tracks actually carried.
        val langs = WireText.normalizedLanguages(
            WireText.listOf(post.language) + post.languages.orEmpty(),
        )
        // Badge = actual audio only (APK4922 Tantara: Search said
        // Hindi from hindi_dubbed=1/title words while Detail's
        // proven episode audio was Korean). A catalog claim or
        // title words never invent a track; Hindi badges only
        // when Hindi is in the carried audio list.
        if (langs.isNotEmpty()) return langs
        // No audio list: the server's chosen card/open language,
        // else the original language by name. One language only,
        // so a second track is never invented.
        return listOfNotNull(
            normalizeLanguage(post.cardLanguageEffective)
                ?: normalizeLanguage(post.originalLanguage),
        )
    }

    /** Original language truth: explicit server field first, then industry, then country. */
    fun originalLanguages(post: Post): Set<String> {
        normalizeLanguage(post.originalLanguage)?.let { return setOf(it) }
        val industry = post.industry?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (industry != null) {
            originalsOf.firstOrNull { (needles, _) -> needles.any { industry.contains(it) } }
                ?.let { return it.second }
        }
        val country = post.country?.trim()?.lowercase()?.substringBefore(',')?.trim()
        return country?.let { countryOriginals[it] } ?: emptySet()
    }

    private fun desiBadge(language: String, dubbed: Boolean): TileAudioBadge = when (language) {
        "hindi" -> if (dubbed) TileAudioBadge.HINDI_DUBBED else TileAudioBadge.HINDI
        "urdu" -> if (dubbed) TileAudioBadge.URDU_DUBBED else TileAudioBadge.URDU
        else -> if (dubbed) TileAudioBadge.PUNJABI_DUBBED else TileAudioBadge.PUNJABI
    }

    /** Ordered preference for [post] under [preference] (explicit pick, then region). */
    fun preferredLanguages(
        post: Post,
        preference: CardAudioPreference = CardAudioPreference.DEFAULT,
    ): List<String> = WireText.orderedCardAudioLanguages(
        regionId = preference.regionId,
        explicitAudioLanguage = preference.explicitAudioLanguage,
        originalLanguages = originalLanguages(post),
    )

    /**
     * The one audio language this card promises [preference]'s
     * viewer, canonical, or null when the row proves none of
     * card/preferred/original. This is also the audio a tap
     * should open with when the server sent no open_audio.
     */
    fun chosenLanguage(
        post: Post,
        preference: CardAudioPreference = CardAudioPreference.DEFAULT,
    ): String? = WireText.chooseCardAudioLanguage(
        audioLanguages = audioLanguages(post),
        originalLanguages = originalLanguages(post),
        preferredLanguages = preferredLanguages(post, preference),
        cardLanguage = post.cardLanguageEffective,
    )

    /**
     * The enum half of the pill: only the Desi dub words have
     * enum entries. Every other audio (English/Tamil/Korean/
     * Chinese/Original) paints through [labelForPost] alone
     * (the chip row prefers the label), so an empty list here
     * never means "no pill" — audio is never None or blank.
     */
    fun forPost(
        post: Post,
        preference: CardAudioPreference = CardAudioPreference.DEFAULT,
    ): List<TileAudioBadge> {
        val proven = audioLanguages(post)
        if (proven.isEmpty()) return emptyList()
        val chosen = WireText.chooseCardAudioLanguage(
            audioLanguages = proven,
            originalLanguages = originalLanguages(post),
            preferredLanguages = preferredLanguages(post, preference),
            cardLanguage = post.cardLanguageEffective?.takeIf { it in proven },
        )
        val originals = originalLanguages(post)
        val badge = when {
            chosen != null && chosen in DESI ->
                desiBadge(chosen, dubbed = originals.isNotEmpty() && chosen !in originals)
            else -> null
        }
        return listOfNotNull(badge).take(MAX_ON_TILE)
    }

    /**
     * Painted pill words (owner 25 Dec): audio always named —
     * dub Hindi/Urdu/Punjabi when available, else the original
     * language by name ("English", "Korean", "Chinese"), else
     * "Original" for unknown metadata, never None. Eng Sub is
     * proven-English-subtitle truth beside the audio only
     * ("Korean Eng Sub"), never in place of it. A separate
     * language poster names its own card language when carried.
     */
    fun labelForPost(
        post: Post,
        preference: CardAudioPreference = CardAudioPreference.DEFAULT,
    ): String = WireText.cardBadgeLabel(
        audioLanguages = audioLanguages(post),
        englishSubtitled = post.englishSubtitled, // Eng Sub only when English proven, never any-sub
        originalLanguages = originalLanguages(post),
        preferredLanguages = preferredLanguages(post, preference),
        cardLanguage = post.cardLanguageEffective,
    )

    /**
     * Proven audio only: language/languages are the audio
     * languages actually carried. Original language, card/open
     * language, industry/country inference, a Hindi-dubbed catalog
     * claim, and title words are NOT proven tracks; they never
     * paint a badge. Dual/multi/unknown name no single audio.
     */
    fun provenAudioLanguages(post: Post): List<String> =
        WireText.normalizedLanguages(
            WireText.listOf(post.language) + post.languages.orEmpty(),
        ).filter { it !in setOf("dual", "multi", "dual audio", "unknown", "original") }

    /** Empty proven audio = no pill, no blank space, never fake. */
    fun hasLanguageTruth(post: Post): Boolean =
        audioLanguages(post).isNotEmpty()

    /** Proven-audio badge words, else null (paint nothing). */
    fun labelOrNull(
        post: Post,
        preference: CardAudioPreference = CardAudioPreference.DEFAULT,
    ): String? {
        val proven = audioLanguages(post)
        if (proven.isEmpty()) return null
        return WireText.cardBadgeLabel(
            audioLanguages = proven,
            englishSubtitled = post.englishSubtitled,
            originalLanguages = originalLanguages(post),
            preferredLanguages = preferredLanguages(post, preference),
            cardLanguage = post.cardLanguageEffective?.takeIf { it in proven },
        )
    }

    fun a11yForPost(
        post: Post,
        preference: CardAudioPreference = CardAudioPreference.DEFAULT,
    ): String? {
        val label = labelOrNull(post, preference) ?: return null
        val badge = forPost(post, preference).firstOrNull()
        val base = badge?.a11y ?: when {
            label.endsWith(" Eng Sub") ->
                "${label.removeSuffix(" Eng Sub")} audio, English subtitles"
            else -> "$label audio"
        }
        return if (post.subtitled == true && !label.contains("Eng Sub")) {
            "$base, subtitles available"
        } else {
            base
        }
    }
}

/**
 * The one card pill: dark glass, jade hairline, white bold words.
 * Same family as the Season pill, so Season (bottom) and Dub/Sub
 * (top) read as one premium system on any poster. Paint-only on a
 * tile; the tile sentence already speaks the badge.
 */
@Composable
fun AudioBadgeChipRow(
    badges: List<TileAudioBadge>,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val text = label ?: badges.firstOrNull()?.label ?: return
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = text,
            color = Color.White,
            // 10sp: "Korean Eng Sub" / "Malayalam Eng Sub" must fit
            // a 112dp card whole, never truncated.
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = com.raddstream.app.ui.theme.brandSp(10),
                lineHeight = com.raddstream.app.ui.theme.brandSp(13),
            ),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RaddTokens.Shape.Chip) // badge radius 8, dark glass
                .background(Color.Black.copy(alpha = 0.68f))
                .border(
                    RaddTokens.Border.Hairline,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.50f),
                    RaddTokens.Shape.Chip,
                )
                .padding(horizontal = 6.dp, vertical = RaddTokens.Space.Micro)
                .clearAndSetSemantics { },
        )
    }
}
