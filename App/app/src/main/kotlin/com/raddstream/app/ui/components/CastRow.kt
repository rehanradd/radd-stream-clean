package com.raddstream.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp

/**
 * The cast row: one tappable person per actor, main actors first in
 * billing order, directors in the same row after the cast. A horizontal
 * [LazyRow] of circular photos (64dp face in a compact 72dp tile, Coil
 * via [CatalogImage]) with only a tiny one-line name hint below — the
 * face is the identity, the full name and biography live on the person
 * page. Tap opens the
 * Actor screen. A photo that is missing — no TMDb match, or no profile
 * photo — shows an initials circle, never a wrong photo: [photos] maps
 * a name to its TMDb photo URL, and a name absent from the map, or
 * mapped to null, is initials. Horizontal scroll replaces the old
 * "and N more" toggle: a row scrolls, so no expand state is needed.
 *
 * Launch polish (13 Dec 2026): the avatar grew 48→64dp (faces were
 * unreadable thumbnails), the crop anchors to the top of the portrait
 * (a centre crop cut foreheads — faces live in the top half of a
 * profile photo), a URL that fails to load falls back to the initials
 * circle instead of the branded poster card, and [castPhotoUrl]
 * normalises the shapes the wire actually sends (blank, a bare TMDb
 * profile path, protocol-relative, http) before Coil ever sees them —
 * each of those used to paint the fallback card and read as "cast
 * photos don't load".
 *
 * Extracted from DetailScreen (where it was the private `CastSection`
 * of `FilterChip`s) so Paparazzi can render it directly.
 */
@Composable
fun CastRow(
    cast: List<String>,
    photos: Map<String, String?>,
    onActorClick: (String) -> Unit,
    /** 3902: character name per actor, when the catalog stored one. */
    characters: Map<String, String?> = emptyMap(),
    /** 3902: section word — "Cast" or "Director". */
    title: String = "Cast",
) {
    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
        Text(
            text = title,
            // Lane4: Detail fonts smaller — section heads titleMedium,
            // the artwork/title stay the loud part of the page.
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            contentPadding = PaddingValues(start = 2.dp, end = 16.dp),
        ) {
            // 3834 Lane C: scraped cast lists repeat names — duplicate
            // LazyRow keys crash, and the same face twice is noise.
            // Main actor first: the catalog lists cast in billing
            // order and distinctCastNames preserves it; index 0 is
            // the lead and renders larger/bolder (see CastPerson).
            items(
                distinctCastNames(cast).withIndex().toList(),
                key = { it.value.lowercase() },
            ) { (index, actor) ->
                CastPerson(
                    actor = actor,
                    isLead = index == 0,
                    photoUrl = castPhotoUrl(photos[actor]),
                    character = characters[actor],
                    onClick = { onActorClick(actor) },
                )
            }
        }
    }
}

/**
 * One cast photo URL as Coil may fetch it, or null for "no photo"
 * (initials). The person endpoint sends an absolute
 * `https://image.tmdb.org/t/p/w185/…` URL, but the shapes around it
 * drift: a blank string, TMDb's bare profile path (`/abc.jpg` — what
 * `profile_path` is before the server prefixes it), a protocol-relative
 * URL, or plain http on the image CDN. A blank or relative value used
 * to reach [CatalogImage] as a non-null URL, fail the art policy, and
 * paint the branded fallback card in the circle. Normalising here —
 * one pure function, unit-tested — means every unusable shape becomes
 * honest initials and every usable shape becomes a fetchable URL.
 * A path that is not a bare filename (it carries a directory) is not
 * guessed at: it reads as no photo.
 */
internal fun castPhotoUrl(raw: String?): String? {
    val url = raw?.trim().orEmpty()
    if (url.isEmpty()) return null
    return when {
        url.startsWith("https://") -> url
        // http only upgrades on the known image CDN; other http
        // hosts are unusable shapes, never a guess.
        url.startsWith("http://image.tmdb.org/") -> "https://" + url.removePrefix("http://")
        url.startsWith("//") -> "https:$url"
        // A TMDb image path with its size segment (/t/p/w185/x.jpg).
        url.startsWith("/t/p/") -> "https://image.tmdb.org$url"
        // A bare TMDb profile path: one filename, no directories.
        url.startsWith("/") && url.count { it == '/' } == 1 ->
            "https://image.tmdb.org/t/p/w185$url"
        else -> null
    }
}

@Composable
private fun CastPerson(actor: String, photoUrl: String?, character: String? = null, isLead: Boolean = false, onClick: () -> Unit) {
    // A photo that definitively fails (dead CDN file, gated host) swaps
    // to initials for this composition — the branded poster fallback
    // inside the face circle read as a broken image, not a person.
    var photoFailed by remember(actor, photoUrl) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .width(CardGeometry.CAST_CARD_WIDTH_DP.dp)
            .heightIn(min = 148.dp) // token-exempt: cast tile geometry
            .clip(RaddTokens.Shape.Group)
            .clickable(onClick = onClick, role = Role.Button)
            // The whole item is one button named for the actor; the
            // photo and the name underneath are not separate nodes.
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(actor, character?.trim()?.takeIf { it.isNotEmpty() }).joinToString(", ")
            }
            .padding(vertical = RaddTokens.Space.Xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
    ) {
        if (photoUrl != null && !photoFailed) {
            // A real URL only — a null photo never reaches CatalogImage
            // (it would paint the branded fallback card, which reads as
            // "this person has artwork" rather than "no photo"). The
            // content description is null because the merged parent
            // semantics already names the actor. Top-centre crop: the
            // face is in the top half of a profile portrait.
            CatalogImage(
                url = photoUrl,
                contentDescription = null,
                surface = ImageSurface.Thumb,
                fallbackLabel = null,
                alignment = Alignment.TopCenter,
                onLoadFailed = { photoFailed = true },
                // 3669 flicker: initials -> branded card -> photo.
                // The loading/error slot IS the initials circle, so a
                // face crossfades in over its own placeholder.
                loadingContent = { CastInitials(actor, isLead) },
                errorContent = { CastInitials(actor, isLead) },
                loadingDeadlineMs = 8_000,
                modifier = Modifier
                    // MovieBox benchmark: photo-first cast tile (3:4
                    // portrait, poster radius), face fills the tile
                    // instead of a small circle in empty space.
                    .width((CardGeometry.CAST_PHOTO_DIAMETER_DP + if (isLead) CardGeometry.CAST_LEAD_BONUS_DP else 0).dp)
                    .height(((CardGeometry.CAST_PHOTO_DIAMETER_DP + if (isLead) CardGeometry.CAST_LEAD_BONUS_DP else 0) * 4 / 3).dp)
                    .clip(RaddTokens.Shape.Poster)
                    .border(
                        width = RaddTokens.Border.Hairline,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        shape = RaddTokens.Shape.Poster,
                    ),
            )
        } else {
            // Audit Q10 (Dec 2026): a person's initials in the circle read as
            // a person; the brand mark read as a missing image. Data carries
            // no cast photos, so this branch is the common case, not the edge.
            // channelMonogram is the shared derivation (ActorScreen uses the
            // same one for its 120dp circle); "?" only when the name has no
            // letter or digit at all. The name below the circle already says
            // who it is, so the initials carry no semantics of their own.
            CastInitials(actor, isLead)
        }
        Text(
            text = actor,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = brandSp(10),
                fontWeight = if (isLead) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2, // LaneA: full name, never cut mid-name
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
        Box(modifier = Modifier.height(16.dp), contentAlignment = Alignment.Center) {
        character?.trim()?.takeIf { it.isNotEmpty() }?.let { role ->
            Text(
                text = role,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = brandSp(10)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        }
    }
}

/** The initials circle: no-photo state and photo loading slot alike. */
@Composable
private fun CastInitials(actor: String, isLead: Boolean = false) {
    Box(
        modifier = Modifier
            .width((CardGeometry.CAST_PHOTO_DIAMETER_DP + if (isLead) CardGeometry.CAST_LEAD_BONUS_DP else 0).dp)
            .height(((CardGeometry.CAST_PHOTO_DIAMETER_DP + if (isLead) CardGeometry.CAST_LEAD_BONUS_DP else 0) * 4 / 3).dp)
            .clip(RaddTokens.Shape.Poster)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = RaddTokens.Border.Hairline,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                shape = RaddTokens.Shape.Poster,
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = channelMonogram(actor) ?: "?",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Cast names once each, first spelling wins, blanks dropped. Pure. */
internal fun distinctCastNames(cast: List<String>): List<String> {
    val seen = mutableSetOf<String>()
    return cast.map { it.trim() }.filter { it.isNotEmpty() && seen.add(it.lowercase()) }
}

/**
 * One row, main actors first, directors after them in the SAME row
 * (owner, 23 Dec 2026 — no separate Director row). A person credited
 * as both keeps their cast place and gains the director word on their
 * role line instead of appearing twice. Pure.
 */
internal fun mergeCastAndDirectors(
    cast: List<String>,
    characters: Map<String, String?>,
    directors: List<String>,
    directorLabel: String,
): Pair<List<String>, Map<String, String?>> {
    val names = distinctCastNames(cast)
    val roles = LinkedHashMap<String, String?>()
    names.forEach { roles[it] = characters[it]?.trim()?.takeIf { r -> r.isNotEmpty() } }
    val byLower = names.associateBy { it.lowercase() }
    val ordered = names.toMutableList()
    distinctCastNames(directors).forEach { director ->
        val existing = byLower[director.lowercase()]
        if (existing == null) {
            ordered += director
            roles[director] = directorLabel
        } else {
            roles[existing] = listOfNotNull(roles[existing], directorLabel)
                .distinct().joinToString(" · ")
        }
    }
    return ordered to roles
}

/**
 * Photo truth merge: a credited photo from the detail wire wins, but a
 * null/blank credited photo must never erase a photo the person lookup
 * already resolved. The old `resolved + credited` map merge did exactly
 * that, so faces the server knew stayed initials. Pure.
 */
internal fun mergeCastPhotos(
    resolved: Map<String, String?>,
    credited: Map<String, String?>,
): Map<String, String?> {
    val merged = LinkedHashMap(resolved)
    // Team C: resolved keys come from the person lookup, credited
    // keys from the detail wire — a case/space mismatch ("ranbir
    // kapoor" vs "Ranbir Kapoor") left the credited photo orphaned
    // under a key the row never reads, so a known face stayed
    // initials. Match case-insensitively; the credited spelling
    // (the rows own name) wins as the key.
    credited.forEach { (name, photo) ->
        val existingKey = merged.keys.firstOrNull { it.trim().equals(name.trim(), ignoreCase = true) }
        val existing = existingKey?.let { merged[it] }
        if (!photo.isNullOrBlank() || existing.isNullOrBlank()) {
            if (existingKey != null && existingKey != name) merged.remove(existingKey)
            merged[name] = photo
        }
    }
    return merged
}
