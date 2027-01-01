package com.raddstream.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.pressScale
import com.raddstream.app.viewmodel.QualitySheetRow
import com.raddstream.app.viewmodel.copyAudioSubtitleLine

/**
 * Lane A (24 Dec 2026): the download quality selector card.
 *
 * Small-mobile first: one compact card per quality copy — quality,
 * honest size (only when the server named one, never invented), and
 * THIS copy's language tracks (audio + subtitles, from
 * [copyAudioSubtitleLine], never another copy's). The recommended
 * copy wears the jade "★ Best" badge, jade border and jade download
 * pad; every other card stays quiet. A tap SELECTS the copy only —
 * the sheet footer Start Download begins it, so a stray tap never
 * starts a download by mistake. Type is the
 * app Inter scale via MaterialTheme typography; jade is
 * colorScheme.primary (#2BC79A), never a literal.
 *
 * The header carries the poster once (40×60dp, 2/3) so the sheet
 * says what is being saved without repeating art on every card.
 */
data class DownloadQualityCardModel(
    val qualityTitle: String,
    /** "≈ 1.4 GB" / "Full size 1.4 GB" / "Size shown while saving"; null only on a dead row. */
    val sizeText: String?,
    /** "~9 min at your speed" from a measured speed only; null = unknown, never invented. */
    val timeText: String? = null,
    /** "Audio: Hindi, English" actual inside audio; unknown reads "Audio: Original". */
    val tracksText: String?,
    /** "RECOMMENDED" / "DATA SAVER" / "Premium" on a locked one. */
    val badgeText: String?,
    val isRecommended: Boolean,
    val isLocked: Boolean,
    val isDead: Boolean,
    /** One spoken sentence for the whole card. */
    val spokenText: String,
)

/** Pure: download time from a measured speed only. Null when size or speed is unknown. */
fun downloadTimeText(sizeBytes: Long?, measuredBytesPerSec: Long): String? {
    val size = sizeBytes?.takeIf { it >= 1_000_000 } ?: return null
    if (measuredBytesPerSec <= 0L) return null
    val seconds = (size + measuredBytesPerSec - 1) / measuredBytesPerSec
    return when {
        seconds < 60 -> "~1 min at your speed"
        seconds < 3600 -> "~${(seconds + 30) / 60} min at your speed"
        else -> "~${seconds / 3600} h ${(seconds % 3600) / 60} min at your speed"
    }
}

/** Pure row → card words. Same copy, same facts as Play/Detail. */
fun downloadQualityCardModel(
    row: QualitySheetRow,
    measuredBytesPerSec: Long = 0L,
): DownloadQualityCardModel {
    // Honest size slot on every live row: measured size, else the
    // plain unknown — never blank, never invented (24 Dec spec).
    val size = when {
        row.isDead -> null
        else -> row.sizeLine?.takeIf { it.isNotBlank() }?.let {
            // sizeLine carries its truth already: estimate "≈ …",
            // whole-copy "Copy size …". Only a bare point gains ≈;
            // prefixing blindly read "≈ ≈ 665 MB".
            if (it.startsWith("≈") || it.startsWith("Copy size") ||
                it.startsWith("Full size")
            ) it else "≈ $it"
        } ?: "Size unknown"
    }
    // Per-band size only: a whole-copy size timed a 480p pick as
    // if it saved every quality in the copy.
    val time = if (row.isDead) null else downloadTimeText(
        row.option?.honestPerBandSizeBytes, measuredBytesPerSec,
    )
    val tracks = row.option?.let { copyAudioSubtitleLine(it) }
        ?: row.downloadNote?.takeIf { it.isNotBlank() }
    val badge = when {
        row.isRecommended && !row.isDead -> "RECOMMENDED"
        row.isLocked -> "Premium"
        !row.isDead && (row.band.contains("480") || row.band.contains("360")) -> "DATA SAVER"
        else -> null
    }
    val spoken = listOfNotNull(
        "Download ${row.title}",
        "recommended".takeIf { row.isRecommended && !row.isDead },
        size,
        time,
        tracks,
        "premium only".takeIf { row.isLocked },
        "no working link".takeIf { row.isDead },
    ).joinToString(", ")
    return DownloadQualityCardModel(
        qualityTitle = row.title,
        sizeText = size,
        timeText = time,
        tracksText = tracks,
        badgeText = badge,
        isRecommended = row.isRecommended,
        isLocked = row.isLocked,
        isDead = row.isDead,
        spokenText = spoken,
    )
}

/**
 * Sheet header for DOWNLOAD mode: poster + title + the select-then-
 * Start promise, in place of a bare "Quality" heading. Poster falls back
 * to the branded tile with the title when art is missing.
 */
@Composable
fun DownloadQualitySelectorHeader(
    posterUrl: String?,
    title: String?,
    modifier: Modifier = Modifier,
    metaLine: String? = null,
    languageLine: String? = null,
    qualitySizeLine: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CatalogImage(
            url = posterUrl,
            contentDescription = null,
            modifier = Modifier
                .size(width = 50.dp, height = 75.dp) // token-exempt: exact 2/3 download card poster
                .clip(RaddTokens.Shape.Poster),
            surface = com.raddstream.app.images.ImageSurface.Thumb, // Team5: 50x75dp tile
            alignment = Alignment.TopCenter,
            // No fallback label: the title sits beside the poster,
            // painting it again inside the tile would duplicate it.
            fallbackLabel = null,
        )
        Spacer(Modifier.width(RaddTokens.Space.Md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title?.takeIf { it.isNotBlank() } ?: "Download",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // Exact movie card meta: year/genre/runtime, then this
            // copy's language/subtitles, then quality/size in jade.
            // Unknown lines stay absent, never invented.
            listOfNotNull(
                metaLine?.takeIf { it.isNotBlank() },
                languageLine?.takeIf { it.isNotBlank() },
            ).forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            qualitySizeLine?.takeIf { it.isNotBlank() }?.let { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (metaLine.isNullOrBlank() &&
                languageLine.isNullOrBlank() &&
                qualitySizeLine.isNullOrBlank()
            ) {
                Text(
                    text = "Choose quality \u00b7 then tap Start Download",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * One quality copy as a compact card. [onClick] fires for the whole
 * card (locked cards answer with the caller's upsell). A dead card
 * never selects, but its tap still answers in place — the facts
 * line names the way out — instead of a silent grey row.
 * [progress] is the caller's own download-progress
 * block for this rung, painted under the facts line when present.
 */
@Composable
fun DownloadQualitySelectorCard(
    row: QualitySheetRow,
    onClick: () -> Unit,
    /** Select-only truth: the picked copy wears jade border + fill. */
    isSelected: Boolean = false,
    modifier: Modifier = Modifier,
    progress: (@Composable () -> Unit)? = null,
    /** Real measured download speed; 0 = unknown, so no time is shown. */
    measuredBytesPerSec: Long = 0L,
) {
    val model = downloadQualityCardModel(row, measuredBytesPerSec)
    val pressSource = remember { MutableInteractionSource() }
    var deadTapped by remember(row.band, row.title) { mutableStateOf(false) }
    val selectedFill = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.primary,
        0.14f,
    )
    Surface(
        onClick = { if (model.isDead) deadTapped = true else onClick() },
        interactionSource = pressSource,
        shape = RaddTokens.Shape.Group,
        color = if (isSelected || model.isRecommended) {
            selectedFill
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (isSelected || model.isRecommended) {
            BorderStroke(RaddTokens.Border.Selected, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
        modifier = modifier
            .fillMaxWidth()
            .pressScale(pressSource, pressedScale = 0.98f)
            .alpha(if (model.isDead) 0.55f else 1f)
            .semantics {
                contentDescription = model.spokenText
                this.selected = isSelected
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = RaddTokens.Component.DetailQualityCardMinHeight)
                .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = model.qualityTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    model.badgeText?.let { badge ->
                        Spacer(Modifier.width(RaddTokens.Space.Sm))
                        Surface(
                            shape = RaddTokens.Shape.Pill,
                            color = if (isSelected || model.isRecommended) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                color = if (isSelected || model.isRecommended) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(
                                    horizontal = RaddTokens.Space.Sm,
                                    vertical = RaddTokens.Space.Micro,
                                ),
                            )
                        }
                    }
                }
                val facts = if (model.isDead) {
                    if (deadTapped) {
                        "No working link — choose another quality"
                    } else {
                        "No working link"
                    }
                } else {
                    listOfNotNull(model.sizeText, model.timeText, model.tracksText)
                        .joinToString(" · ")
                }
                if (facts.isNotBlank()) {
                    Spacer(Modifier.height(RaddTokens.Space.Micro))
                    Text(
                        text = facts,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        // Size/time/tracks facts wrap in full.
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                progress?.invoke()
            }
            // Jade download pad: filled on the Best card, quiet ring
            // elsewhere. Paint only — the card itself is the button.
            Surface(
                shape = CircleShape,
                color = if (model.isRecommended && !model.isDead) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surface
                },
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        painter = painterResource(
                            if (model.isLocked) R.drawable.ic_action_lock
                            else R.drawable.ic_action_download,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(RaddTokens.Icon.Lg),
                        tint = if (model.isRecommended && !model.isDead) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        }
    }
}
