package com.raddstream.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddContinueCard
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.ResumeTile

/**
 * Continue speech, pure so the form is assertable without a layout.
 * The poster and the painted title name the work, so the spoken
 * line is the same easy shape as the Home hero and rail card:
 * title once, then where viewing stopped in plain words —
 * "Season 1, Episode 9, 36 minutes left". The painted short forms
 * ("S1 E9", "36 min left", "2 h left") are expanded, never
 * invented: [progressLabel] is the tile's own true remaining-time
 * label, and a missing label speaks no time at all. No rating
 * (the row paints one; Detail carries it), no percent, no inside
 * words. Blank or repeated parts drop out; a blank title still
 * speaks one plain word so the card is never silent.
 */
internal fun continueSpokenLabel(
    title: String,
    season: Int,
    episode: Int,
    progressLabel: String?,
): String {
    val parts = mutableListOf(title.trim().ifBlank { "Untitled" })
    if (season > 0 && episode > 0) {
        parts += "Season $season"
        parts += "Episode $episode"
    }
    plainTimeLeft(progressLabel)?.let { parts += it }
    return parts.distinctBy { it.lowercase() }.joinToString(", ")
}

/** Painted "36 min left" / "1 h 40 m left" said in full words. */
private fun plainTimeLeft(progressLabel: String?): String? {
    val label = progressLabel?.trim().orEmpty()
    if (label.isEmpty()) return null
    fun unit(value: String, one: String, many: String) =
        "$value ${if (value == "1") one else many}"
    Regex("""(\d+) min left""").matchEntire(label)?.let { match ->
        return "${unit(match.groupValues[1], "minute", "minutes")} left"
    }
    Regex("""(\d+) h (\d+) m left""").matchEntire(label)?.let { match ->
        return "${unit(match.groupValues[1], "hour", "hours")} " +
            "${unit(match.groupValues[2], "minute", "minutes")} left"
    }
    Regex("""(\d+) h left""").matchEntire(label)?.let { match ->
        return "${unit(match.groupValues[1], "hour", "hours")} left"
    }
    // Already plain ("Less than a minute left") — say it as painted.
    return label
}

/**
 * Mockup (Nov 2026): one Continue Watching row — full width, thumb, title,
 * remaining label, green progress bar, and the 48dp remove ×. Tapping the
 * row resumes the title; the × removes the scope (Undo on the snackbar,
 * same as before).
 *
 * Audit Q13 (Dec 2026): moved out of HomeScreen so the Dashboard renders
 * the same resume rows Home does — one row, one implementation. The remove
 * is optional: Home passes its handler; the Dashboard passes none, so no ×
 * renders there and removal stays on Home (the Dashboard owns no removal
 * flow — a button that did nothing would be a lie).
 */
@Composable
internal fun ContinueWatchingRow(
    tile: ResumeTile,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    // Home's rail sits in a lazy list with no outer padding, so the row
    // carries its own gutter; the Dashboard's column already pads 16dp,
    // so it passes 0.dp and the row lines up with the cards.
    horizontalPadding: Dp = RaddTokens.Space.Gutter,
) {
    val paintedTitle = UserWords.detailTitle(
        displayTitle = tile.post.displayTitleWire,
        cleanTitle = tile.post.cleanTitle,
        title = tile.post.title,
        year = tile.post.year,
        contentType = tile.post.contentType,
        languages = emptyList(),
    )
    // Plain once (23 Dec 2026): one spoken line for the whole row —
    // title, season/episode, time left in full words. The painted
    // title, the rating/resume meta line and the progress bar are
    // silent below, so nothing repeats and no percent is heard;
    // the tap says only "Resume", like the hero's plain "Open".
    val spoken = continueSpokenLabel(
        title = paintedTitle,
        season = tile.season,
        episode = tile.episode,
        progressLabel = tile.progressLabel,
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pressPrefetch(tile.post)
            .padding(horizontal = horizontalPadding, vertical = RaddTokens.Space.Xs),
        shape = RaddTokens.Shape.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = spoken }
                .clickable(onClickLabel = "Resume", role = Role.Button, onClick = onClick),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(RaddTokens.Space.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumbModifier = Modifier
                .width(CardGeometry.CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP.dp)
                .aspectRatio(CardGeometry.POSTER_ASPECT)
                .clip(RaddTokens.Shape.Poster) // Lane9 tier rule: 72dp poster, 16dp radius
            ContinueThumb(tile.post, thumbModifier)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = RaddTokens.Space.Md),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
            ) {
                Text(
                    text = paintedTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    // Painted words are silent: the row's one spoken
                    // line already said the title once.
                    modifier = Modifier.clearAndSetSemantics { },
                )
                // Spacious pass (Dec 2026): the rating and the resume
                // label are ONE bodySmall line — "★ 8.6 · 20 min left" —
                // instead of two stacked lines saying the same thing in
                // the same style. Either half may be absent (an unrated
                // title, a row with no resume label); the line paints
                // only the halves that exist, and nothing when neither
                // does — the E2 rule that an unrated row paints no 0.0.
                val metaLine = listOfNotNull(
                    UserWords.displayRating(tile.post.imdbRating)?.let { rating -> "★ $rating" },
                    tile.resumeLabel,
                ).joinToString(" · ")
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Paint only: rating stays a painted fact here
                        // (Detail speaks it), time left is already in
                        // the row's one spoken line.
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                (tile.progressFraction ?: 0f).let { fraction ->
                    // Round 6 (motion): the bar glides to its value on a
                    // spring — animateFloatAsState starts at the target on
                    // first composition, so a golden still shows the
                    // settled fraction. The bar paints only: time left
                    // is spoken once in the row's line, no percent.
                    val animatedFraction by animateFloatAsState(
                        targetValue = fraction.coerceIn(0f, 1f),
                        animationSpec = if (rememberReduceMotion()) snap() else RaddMotion.defaultSpatial(),
                        label = "continueWatchingProgress",
                    )
                    LinearProgressIndicator(
                        progress = { animatedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp) // token-exempt: progress-bar thickness, not spacing
                            .clip(RoundedCornerShape(50))
                            .clearAndSetSemantics { },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                        // Batch8: M3's stop dot sits at the track end
                        // whatever the fraction — it read as "full".
                        drawStopIndicator = {},
                    )
                }
            }
            // Audit #12: the remove is an explicit 48dp button in the
            // row's top-end corner — the same size and corner as the
            // broadcast dismiss and the trial-note dismiss — not
            // vertically centred, where it read as a third, different
            // placement.
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(48.dp).align(Alignment.Top),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_close),
                        // Plain action only: the row already said the
                        // title once, the × must not say it again.
                        contentDescription = "Remove",
                    )
                }
            }
        }
        }
    }
}

/**
 * b3753 exact-copy Continue card: 164x50dp, two cards + third peek at
 * 360dp, 32x40 thumb, 13sp one-line title, muted meta, jade progress
 * under the meta (inside the card, never clipped below it), small X.
 */
/**
 * 3797 Lane D: one tile fills the row (no dead peek slot), two fill
 * halves, three or more show 2 + peek so scroll is discoverable.
 * Pure, dp in/out.
 */
internal fun continueCardWidthDp(screenWidthDp: Float, tileCount: Int): Float = when {
    tileCount <= 1 -> (screenWidthDp - 20f).coerceIn(140f, 340f)
    tileCount == 2 -> ((screenWidthDp - 25f) / 2f).coerceIn(140f, 240f)
    else -> ((screenWidthDp - 25f) / 2.25f).coerceIn(140f, 164f)
}

@Composable
internal fun ContinueWatchingCard(
    tile: ResumeTile,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 164.dp,
) {
    val paintedTitle = UserWords.detailTitle(
        displayTitle = tile.post.displayTitleWire,
        cleanTitle = tile.post.cleanTitle,
        title = tile.post.title,
        year = tile.post.year,
        contentType = tile.post.contentType,
        languages = emptyList(),
    )
    // Plain once (23 Dec 2026), same line as the row above: title,
    // season/episode, time left in full words; painted title,
    // resume line and progress bar silent below; tap is "Resume".
    val spoken = continueSpokenLabel(
        title = paintedTitle,
        season = tile.season,
        episode = tile.episode,
        progressLabel = tile.progressLabel,
    )
    Surface(
        modifier = modifier.width(cardWidth).heightIn(min = 62.dp).pressPrefetch(tile.post), // 3797: 50dp read tiny, bar clipped-feeling
        shape = RaddTokens.Shape.Card, // Lane9: 16dp, concentric-ish with thumb 8 + 6dp inset
        // OpenCode best-pick: jade-tinted charcoal container #141A17.
        color = RaddContinueCard,
    ) {
        Box {
        Box(
            modifier = Modifier
                .semantics { contentDescription = spoken }
                .clickable(onClickLabel = "Resume", role = Role.Button, onClick = onClick),
        ) {
        Row(
            Modifier.padding(start = 6.dp, end = 24.dp, top = 4.dp, bottom = 4.dp), // Lane9: 4dp grid, was 5
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Lane9: whole 2:3 poster (36x54dp). The old 40x50dp slot
            // (0.8 ratio) cropped the poster's top and bottom off.
            val thumbModifier = Modifier.width(36.dp).aspectRatio(CardGeometry.POSTER_ASPECT).clip(RaddTokens.Shape.Thumb)
            ContinueThumb(tile.post, thumbModifier)
            Column(
                Modifier.weight(1f).padding(start = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = paintedTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Painted words are silent: the card's one spoken
                    // line already said the title once.
                    modifier = Modifier.clearAndSetSemantics { },
                )
                tile.resumeLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Paint only: time left is already in the
                        // card's one spoken line, in full words.
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                tile.progressFraction?.let { fraction ->
                    // 3797: bar always paints when fraction is known
                    // (3791 hid it under 1% — read as absent on device);
                    // minimum paint 3% so barely-started still shows.
                    // The bar paints only: time left is spoken once
                    // in the card's line, no percent.
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0.03f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                            .clearAndSetSemantics { },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                        drawStopIndicator = {},
                    )
                }
            }
        }
        }
        if (onRemove != null) {
            // 3777: 48dp touch centred on the corner glyph INSIDE the card —
            // the old +12/-8 offset clipped in the LazyRow and overlapped
            // the next card's tap area.
            IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).align(Alignment.TopEnd).offset(x = 8.dp, y = (-12).dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_close),
                    // Plain action only: the card already said the
                    // title once, the × must not say it again.
                    contentDescription = "Remove",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        }
    }
}

/**
 * Lane5 (Home poster): the resume thumb walks the same candidate chain
 * PosterCard walks — poster, backdrops, hero art. Before, only the first
 * candidate was ever tried, so one dead/white-logo poster stranded the
 * thumb on the branded placeholder while a good backdrop sat unused.
 * A failed or placeholder-plate candidate advances; the last candidate
 * keeps CatalogImage's full retry budget and its branded fallback.
 */
@Composable
private fun ContinueThumb(post: com.raddstream.app.network.models.Post, modifier: Modifier) {
    val candidates = posterCandidateUrls(post)
    var index by remember(post.id, post.workId, candidates) { mutableStateOf(0) }
    var placeholderArt by remember(post.id, post.workId, candidates) { mutableStateOf(false) }
    val url = candidates.getOrNull(index.coerceAtMost(candidates.lastIndex.coerceAtLeast(0)))
    if (url == null || placeholderArt) {
        ImageFallbackCard(label = null, modifier = modifier)
    } else {
        CatalogImage(
            url = url,
            contentDescription = null,
            fallbackLabel = null, // title beside thumb; shared mark-only placeholder
            slotAspect = CardGeometry.POSTER_ASPECT,
            fitWideArt = false, // 3769: crop-fill, no letterbox
            modifier = modifier,
            maxAutoRetries = if (index < candidates.lastIndex) 1 else MAX_IMAGE_AUTO_RETRIES,
            delayedRetryEnabled = index >= candidates.lastIndex,
            loadingDeadlineMs = if (index < candidates.lastIndex) 4_000 else IMAGE_LOADING_DEADLINE_MS,
            onBitmap = { bitmap ->
                placeholderArt = bitmap?.let {
                    isWhiteLogoArt(it) || isPlaceholderHeroArt(it)
                } ?: false
                if (placeholderArt && index < candidates.lastIndex) {
                    placeholderArt = false; index++
                }
            },
            onLoadFailed = { if (index < candidates.lastIndex) index++ },
        )
    }
}
