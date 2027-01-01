package com.raddstream.app.ui.components

import com.raddstream.app.images.ImageSurface

import com.raddstream.app.network.models.displayRatingOrNull
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddContinueCard
import com.raddstream.app.ui.theme.RaddMockupResumeText
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.ResumeTile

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
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .pressPrefetch(tile.post)
            .padding(horizontal = horizontalPadding, vertical = RaddTokens.Space.Xs),
        shape = RaddTokens.Shape.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(RaddTokens.Space.Sm),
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
                    text = UserWords.detailTitle(
                        displayTitle = tile.post.displayTitleWire,
                        cleanTitle = tile.post.cleanTitle,
                        title = tile.post.title,
                        year = tile.post.year,
                        contentType = tile.post.contentType,
                        languages = emptyList(),
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // Spacious pass (Dec 2026): the rating and the resume
                // label are ONE bodySmall line — "★ 8.6 · 20 min left" —
                // instead of two stacked lines saying the same thing in
                // the same style. Either half may be absent (an unrated
                // title, a row with no resume label); the line paints
                // only the halves that exist, and nothing when neither
                // does — the E2 rule that an unrated row paints no 0.0.
                val metaLine = listOfNotNull(
                    tile.post.displayRatingOrNull?.let { rating -> "★ $rating" },
                    tile.resumeLabel,
                ).joinToString(" · ")
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                (tile.progressFraction ?: 0f).let { fraction ->
                    // Round 6 (motion): the bar glides to its value on a
                    // spring — animateFloatAsState starts at the target on
                    // first composition, so a golden still shows the
                    // settled fraction. The semantics keep the true value.
                    val animatedFraction by animateFloatAsState(
                        targetValue = fraction.coerceIn(0f, 1f),
                        animationSpec = if (rememberReduceMotion()) snap() else RaddMotion.defaultSpatial(),
                        label = "continueWatchingProgress",
                    )
                    LinearProgressIndicator(
                        progress = { animatedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RaddTokens.ProgressBar.Card)
                            .clip(RoundedCornerShape(50))
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    fraction,
                                    0f..1f,
                                )
                                contentDescription = tile.resumeLabel
                                    ?: "Continue watching progress"
                            },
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
                        contentDescription = "Remove ${tile.post.displayTitle} from Continue Watching",
                    )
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
 * Screens sprint (23 Dec 2026): a lone tile is fillMaxWidth inside
 * the 10dp gutters at any width — the old 340dp cap left dead space
 * on the right of wider phones (393dp golden). Pure, dp in/out.
 */
internal fun continueCardWidthDp(screenWidthDp: Float, tileCount: Int): Float = when {
    tileCount <= 1 -> (screenWidthDp - 20f).coerceAtLeast(140f)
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
    /** Home v4 exact mockup backdrop card; Dashboard keeps the row. */
    homeV4Style: Boolean = false,
) {
    if (homeV4Style) {
        HomeV4ContinueCard(tile, onClick, onRemove, modifier, cardWidth)
        return
    }
    Surface(
        onClick = onClick,
        modifier = modifier.width(cardWidth).heightIn(min = 62.dp).pressPrefetch(tile.post), // 3797: 50dp read tiny, bar clipped-feeling
        shape = RaddTokens.Shape.Card, // Lane9: 16dp, concentric-ish with thumb 8 + 6dp inset
        // OpenCode best-pick: jade-tinted charcoal container #141A17.
        color = RaddContinueCard,
    ) {
        Box {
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
                    text = UserWords.detailTitle(
                        displayTitle = tile.post.displayTitleWire,
                        cleanTitle = tile.post.cleanTitle,
                        title = tile.post.title,
                        year = tile.post.year,
                        contentType = tile.post.contentType,
                        languages = emptyList(),
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                tile.resumeLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                tile.progressFraction?.let { fraction ->
                    // 3797: bar always paints when fraction is known
                    // (3791 hid it under 1% — read as absent on device);
                    // minimum paint 3% so barely-started still shows,
                    // semantics below keep the true fraction.
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0.03f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(RaddTokens.ProgressBar.Standard).clip(RoundedCornerShape(50))
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                                contentDescription = tile.resumeLabel ?: "Continue watching progress"
                            },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                        drawStopIndicator = {},
                    )
                }
            }
        }
        if (onRemove != null) {
            // 3777: 48dp touch centred on the corner glyph INSIDE the card —
            // the old +12/-8 offset clipped in the LazyRow and overlapped
            // the next card's tap area.
            IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).align(Alignment.TopEnd)) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_close),
                    contentDescription = "Remove ${tile.post.displayTitle} from Continue Watching",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        }
    }
}

/**
 * Home v4 exact mockup Continue Watching card: 166x94dp backdrop,
 * centre play circle, title + resume label bottom-left, jade
 * progress bar, remove × top-right. Real backdrop replaces the
 * mockup placeholder gradient; missing backdrop falls back to
 * the poster, then the branded placeholder — never a blank card.
 */
@Composable
private fun HomeV4ContinueCard(
    tile: ResumeTile,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier,
    cardWidth: Dp,
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Surface(
        onClick = onClick,
        // Generous card height so title, resume label, and play button never collide.
        modifier = modifier.width(cardWidth)
            .height((continueCardHeightDp(fontScale) + 12).dp) // token-exempt: CW card clearance
            .pressPrefetch(tile.post),
        shape = RaddTokens.Shape.Card,
        color = RaddContinueCard,
    ) {
        Box {
            val art = tile.post.heroArtUrl ?: tile.post.posterUrl?.trim()?.takeIf { it.isNotBlank() }
            if (art != null) {
                CatalogImage(
                    url = art,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    // Team5 lightness: wide card = Still
                    // (342x192), not the portrait Rail default.
                    surface = ImageSurface.Still,
                    fallbackLabel = null,
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.12f),
                        0.45f to Color.Black.copy(alpha = 0.30f),
                        1f to Color.Black.copy(alpha = 0.88f),
                    ),
                ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 28.dp)
                    .size(30.dp) // token-exempt: CW play circle
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .border(
                        RaddTokens.Border.Hairline,
                        Color.White.copy(alpha = 0.28f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_play_filled),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp), // token-exempt: CW play glyph
                )
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp), // token-exempt: CW geometry
            ) {
                Text(
                    text = UserWords.detailTitle(
                        displayTitle = tile.post.displayTitleWire,
                        cleanTitle = tile.post.cleanTitle,
                        title = tile.post.title,
                        year = tile.post.year,
                        contentType = tile.post.contentType,
                        languages = emptyList(),
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = brandSp(12), lineHeight = brandSp(15)),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                tile.resumeLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = brandSp(11), lineHeight = brandSp(14)),
                        color = RaddMockupResumeText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                tile.progressFraction?.let { fraction ->
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0.03f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(RaddTokens.ProgressBar.Poster)
                            .clip(RoundedCornerShape(50))
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                                contentDescription = tile.resumeLabel ?: "Continue watching progress"
                            },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.28f),
                        drawStopIndicator = {},
                    )
                }
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(48.dp).align(Alignment.TopEnd)) {
                    Box(
                        modifier = Modifier
                            .size(26.dp) // token-exempt: visual backing inside 48dp target
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_close),
                            contentDescription = "Remove ${tile.post.displayTitle} from Continue Watching",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp), // token-exempt: CW remove glyph
                        )
                    }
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
            surface = ImageSurface.Thumb,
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

/** Home Continue card height by font scale. Pure, dp. */
internal fun continueCardHeightDp(fontScale: Float): Int = when {
    fontScale > 1.6f -> 124
    fontScale > 1.3f -> 110
    fontScale > 1.15f -> 102
    else -> 94
}
