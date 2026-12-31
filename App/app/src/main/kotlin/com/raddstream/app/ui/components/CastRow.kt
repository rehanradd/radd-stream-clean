package com.raddstream.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastRow(
    cast: List<String>,
    photos: Map<String, String?>,
    onActorClick: (String) -> Unit,
    /** 3902: character name per actor, when the catalog stored one. */
    characters: Map<String, String?> = emptyMap(),
    /** 3902: section word — "Cast" or "Director". */
    title: String = "Cast",
    /** MovieBox More-details sheet data; null keeps the plain row. */
    moreDetailsTitle: String? = null,
    moreDetailsPosterUrl: String? = null,
    moreDetailsMeta: String? = null,
    moreDetailsSynopsis: String? = null,
    /** Mockup Detail: heading only, no More-details button. */
    showMoreDetailsAction: Boolean = true,
    /** Search row: smaller head + tighter rhythm; Detail keeps the roomier row. */
    compact: Boolean = false,
    /**
     * APK4761: false when the caller already sits inside the page
     * gutter (Search) — the row's own gutter on top inset the person
     * cards 24dp while result rows sat at 12dp. Detail (full-bleed)
     * keeps the inset.
     */
    edgeInset: Boolean = true,
) {
    val people = distinctCastNames(cast)
    var showMoreDetails by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) RaddTokens.Space.Sm else RaddTokens.Space.Md)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = if (edgeInset) RaddTokens.Space.Gutter else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                // Lane4: Detail fonts smaller — section heads titleMedium,
                // the artwork/title stay the loud part of the page.
                style = if (compact) {
                    MaterialTheme.typography.titleMedium.copy(
                        fontSize = brandSp(14), lineHeight = brandSp(20),
                    )
                } else {
                    MaterialTheme.typography.titleMedium
                },
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (showMoreDetailsAction && !moreDetailsTitle.isNullOrBlank()) {
                TextButton(
                    onClick = { showMoreDetails = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("More details \u203a") }
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
            contentPadding = PaddingValues(horizontal = if (edgeInset) RaddTokens.Space.Gutter else 0.dp), // Lane6 symmetric gutter, last face clears edge
        ) {
            // 3834 Lane C: scraped cast lists repeat names — duplicate
            // LazyRow keys crash, and the same face twice is noise.
            // Main actor first: the catalog lists cast in billing
            // order and distinctCastNames preserves it; index 0 is
            // the lead and renders larger/bolder (see CastPerson).
            items(
                people.withIndex().toList(),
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
    if (showMoreDetails && !moreDetailsTitle.isNullOrBlank()) {
        ModalBottomSheet(
            onDismissRequest = { showMoreDetails = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
            dragHandle = null,
        ) {
            MoreDetailsCastSheet(
                title = moreDetailsTitle,
                posterUrl = moreDetailsPosterUrl,
                meta = moreDetailsMeta,
                synopsis = moreDetailsSynopsis,
                people = people,
                photos = photos,
                characters = characters,
                onClose = { showMoreDetails = false },
                onActorClick = { actor ->
                    showMoreDetails = false
                    onActorClick(actor)
                },
            )
        }
    }
}

/**
 * MovieBox More-details sheet (24 Dec frames): small poster + title +
 * meta, Info synopsis, then Starring (honest deduped count) as a
 * 4-column photo grid — photo 3:4 radius 4, name 11sp, character
 * 10sp grey. The compact Detail row stays owner-settled; this sheet
 * is the full cast door. No ads, no duplicate person.
 */
@Composable
private fun MoreDetailsCastSheet(
    title: String,
    posterUrl: String?,
    meta: String?,
    synopsis: String?,
    people: List<String>,
    photos: Map<String, String?>,
    characters: Map<String, String?>,
    onClose: () -> Unit,
    onActorClick: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.72f),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "More details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_close),
                        contentDescription = "Close more details",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogImage(
                    url = posterUrl,
                    contentDescription = title,
                    fallbackLabel = title,
                    surface = ImageSurface.Thumb, // Team5: 54x80dp tile, not Rail 342x513
                    modifier = Modifier.width(54.dp).height(80.dp).clip(RoundedCornerShape(4.dp)),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = brandSp(16)),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    meta?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = brandSp(11)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        synopsis?.takeIf { it.isNotBlank() }?.let { info ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Info",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = brandSp(16)),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        info,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = brandSp(14),
                            lineHeight = brandSp(20),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Text(
                "Starring (${people.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = brandSp(16)),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        itemsIndexed(people.chunked(4), key = { i, row -> "$i|" + row.joinToString("|") { it.lowercase() } }) { _, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { actor ->
                    CastGridPerson(
                        actor = actor,
                        photoUrl = castPhotoUrl(photos[actor]),
                        character = characters[actor],
                        onClick = { onActorClick(actor) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CastGridPerson(
    actor: String,
    photoUrl: String?,
    character: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick, role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(
                    actor,
                    character?.trim()?.takeIf { it.isNotEmpty() },
                ).joinToString(", ")
            },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CastPhoto(
            actor = actor,
            photoUrl = photoUrl,
            isLead = false,
            modifier = Modifier.fillMaxWidth().aspectRatio(CardGeometry.PERSON_PHOTO_ASPECT),
        )
        Text(
            actor,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = brandSp(11)),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            minLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        character?.trim()?.takeIf { it.isNotEmpty() }?.let { role ->
            Text(
                role,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = brandSp(11)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
    Column(
        modifier = Modifier
            .width(CardGeometry.CAST_CARD_WIDTH_DP.dp)
            .heightIn(min = 112.dp) // token-exempt: mockup cast circle tile
            .clip(RaddTokens.Shape.Group)
            .clickable(onClick = onClick, role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(actor, character?.trim()?.takeIf { it.isNotEmpty() }).joinToString(", ")
            }
            .padding(vertical = RaddTokens.Space.Xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
    ) {
        CastPhoto(
            actor = actor,
            photoUrl = photoUrl,
            isLead = isLead,
            modifier = Modifier
                .width((CardGeometry.CAST_PHOTO_DIAMETER_DP + if (isLead) CardGeometry.CAST_LEAD_BONUS_DP else 0).dp)
                .height((CardGeometry.CAST_PHOTO_DIAMETER_DP + if (isLead) CardGeometry.CAST_LEAD_BONUS_DP else 0).dp),
        )
        Text(
            text = actor,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = brandSp(11),
                fontWeight = if (isLead) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            minLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
        Box(modifier = Modifier.heightIn(min = 16.dp), contentAlignment = Alignment.Center) {
            character?.trim()?.takeIf { it.isNotEmpty() }?.let { role ->
                Text(
                    text = role,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = brandSp(11)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Shared cast photo: real face top-crop, initials while loading and
 * on failure, never a wrong photo or branded fallback card.
 */
@Composable
private fun CastPhoto(actor: String, photoUrl: String?, isLead: Boolean, modifier: Modifier = Modifier) {
    var photoFailed by remember(actor, photoUrl) { mutableStateOf(false) }
    if (photoUrl != null && !photoFailed) {
        CatalogImage(
            url = photoUrl,
            contentDescription = null,
            surface = ImageSurface.Thumb,
            fallbackLabel = null,
            alignment = Alignment.TopCenter,
            onLoadFailed = { photoFailed = true },
            loadingContent = { CastInitials(actor, isLead, Modifier.fillMaxSize()) },
            errorContent = { CastInitials(actor, isLead, Modifier.fillMaxSize()) },
            loadingDeadlineMs = 8_000,
            modifier = modifier
                .clip(CircleShape)
                .border(
                    width = RaddTokens.Border.Hairline,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    shape = CircleShape,
                ),
        )
    } else {
        CastInitials(actor, isLead, modifier)
    }
}

/** The initials circle: no-photo state and photo loading slot alike. */
@Composable
private fun CastInitials(actor: String, isLead: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = RaddTokens.Border.Hairline,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                shape = CircleShape,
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
