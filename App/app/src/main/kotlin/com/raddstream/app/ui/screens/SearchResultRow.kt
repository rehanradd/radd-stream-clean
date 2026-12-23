package com.raddstream.app.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.WireText
import com.raddstream.app.network.models.isUsableArtUrl
import com.raddstream.app.ui.components.isHeroPlaceholderArtUrl
import com.raddstream.app.ui.components.isPlaceholderHeroArt
import com.raddstream.app.ui.components.isWhiteLogoArt
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.ImageFallbackCard
import com.raddstream.app.ui.components.UserWords
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.posterSharedElement

/** Test tag on a search-result rich row, so a test can count result rows. */
internal const val SearchResultRowTag = "search-result-row"

/**
 * Design direction REFINED (Nov 2026): the rich row's second line — the
 * "more info" under year · type · ★ rating. Genres first (at most two),
 * then the first language, so a viewer comparing results sees what kind of
 * title it is and what it speaks without opening it. Blank when the row
 * carries neither. Pure, so a test can pin it without a composition.
 */
internal fun searchResultDetailLine(post: Post): String {
    val genres = post.genreList.take(2).joinToString(", ")
    // Launch fix (13 Dec 2026): "Unknown"/"N/A" is missing, not a
    // language — never paint it (the PosterCard meta-line rule).
    val language = WireText.listOf(post.language).firstOrNull { WireText.isKnownLanguage(it) }
    return listOfNotNull(
        genres.takeIf { it.isNotBlank() },
        language?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}

/**
 * A search result is a rich row, not a poster card: a big thumb on the
 * left and one small title on the right. Poster-first (23 Dec 2026)
 * took the painted year/rating/genre lines off the row; those facts
 * live in the row's spoken sentence and on Detail.
 *
 * The thumb reuses the shared image loading ([CatalogImage] with its
 * prefetch/cache, retry and branded fallback) — only the row layout is
 * new. The thumb carries the shared element to the Detail hero, the same
 * "poster-<workId>" key the poster card used to carry.
 */
@Composable
internal fun SearchResultRow(
    post: Post,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val title = UserWords.detailTitle(
        displayTitle = post.displayTitleWire,
        cleanTitle = post.cleanTitle,
        title = post.title,
        year = post.year,
        contentType = post.contentType,
        languages = WireText.listOf(post.language),
    )
    // Batch6: same candidate chain as PosterCard — a dead/logo
    // poster falls through to backdrop art instead of blank flicker.
    val posterCandidates = com.raddstream.app.ui.components.posterCandidateUrls(post)
    // b3718 blank posters: keyed on post.id alone, a recycled row for
    // an id-0 sentinel work inherited the previous title's exhausted
    // candidate index / placeholder flag and never retried its own
    // art. Identity + candidates, the PosterCard key.
    var posterIndex by remember(post.id, post.workId, posterCandidates) { mutableStateOf(0) }
    var placeholderArt by remember(post.id, post.workId, posterCandidates) { mutableStateOf(false) }
    val posterUrl = posterCandidates.getOrNull(posterIndex)
    // Poster-first (23 Dec 2026): the painted row is the big poster and
    // one small title — no year/rating/genre lines under it. Those facts
    // still speak: one sentence per row (the PosterCard rule), so a
    // screen reader hears everything the old meta lines painted.
    val spokenMeta = listOfNotNull(
        post.yearLabel,
        UserWords.displayRating(post.imdbRating)?.let { "rating $it out of 10" },
        post.typeLabel,
    ).joinToString(", ")
    val spokenDetail = searchResultDetailLine(post).replace(" · ", ", ")
    val a11y = listOf(title, spokenMeta, spokenDetail)
        .filter { it.isNotBlank() }
        .joinToString(", ")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SearchResultRowTag)
            .semantics { contentDescription = a11y }
            .clip(RaddTokens.Shape.Group)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(RaddTokens.Space.Md),
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Lg),
        // Lane2c: poster-first row is poster-tall with a title-only
        // column — centre the title beside the art instead of leaving
        // a tall empty card under it (searchResults golden).
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(CardGeometry.SEARCH_RESULT_ROW_THUMB_WIDTH_DP.dp)
                .aspectRatio(CardGeometry.POSTER_ASPECT)
                .clip(RaddTokens.Shape.Poster) // Lane9: poster name, same 16dp
                .posterSharedElement(
                    key = "poster-${post.workId ?: post.id}",
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                ),
        ) {
            if (posterUrl == null || placeholderArt) {
                // Video audit issue 32 (Nov 2026): no monogram here — the
                // same branded placeholder PosterCard paints (mark only,
                // never a two-letter box). The caption beside the thumb
                // already carries the title, and a monogram ("IO", "IC")
                // reads as content that is not there.
                ImageFallbackCard(
                    modifier = Modifier.fillMaxSize(),
                    label = null,
                )
            } else {
                CatalogImage(
                    url = posterUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    // A dead poster URL must not look like "no artwork
                    // exists" — the branded fallback says what failed.
                    // Video audit issue 32: no monogram on the error slot
                    // either — the branded placeholder, never a monogram.
                    // The caption beside the thumb already carries the
                    // title, so the fallback paints the mark only, never
                    // the title twice.
                    fallbackLabel = null,
                    slotAspect = CardGeometry.POSTER_ASPECT,
                    fitWideArt = true,
                    onBitmap = { bitmap ->
                        val bad = bitmap?.let { isWhiteLogoArt(it) || isPlaceholderHeroArt(it) } ?: false
                        if (bad && posterIndex < posterCandidates.lastIndex) posterIndex++
                        else if (bad) placeholderArt = true
                    },
                    // Fast advance like PosterCard: one retry + 4s
                    // deadline while a next candidate waits, full
                    // silent budget on the last. Never a reload icon.
                    maxAutoRetries = if (posterIndex < posterCandidates.lastIndex) 1
                        else com.raddstream.app.ui.components.MAX_IMAGE_AUTO_RETRIES,
                    delayedRetryEnabled = posterIndex >= posterCandidates.lastIndex,
                    loadingDeadlineMs = if (posterIndex < posterCandidates.lastIndex) 4_000
                        else com.raddstream.app.ui.components.IMAGE_LOADING_DEADLINE_MS,
                    onLoadFailed = { if (posterIndex < posterCandidates.lastIndex) posterIndex++ },
                )
            }
        }
        Column(
            // Paint only: the row's spoken sentence above already says
            // the title (with its meta), so the caption must not repeat
            // it as a second node.
            modifier = Modifier.weight(1f).clearAndSetSemantics { },
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
        ) {
            var displayTitle by remember(title) {
                mutableStateOf(UserWords.breakableTitle(title))
            }
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout ->
                    // Screenshot pass 3 (30 Nov 2026): the same
                    // visible-end trigger as PosterCard — the pass's
                    // search rows cut titles mid-word, and the ellipsized
                    // flag alone never fired for them. A last line whose
                    // visible end sits before the string's end is a cut.
                    val lastLine = layout.lineCount - 1
                    if (lastLine >= 0 &&
                        (
                            layout.isLineEllipsized(lastLine) ||
                                layout.getLineEnd(lastLine, visibleEnd = true) < displayTitle.length
                        )
                    ) {
                        val trimmed = UserWords.trimToWordBoundary(
                            displayTitle,
                            layout.getLineEnd(lastLine, visibleEnd = true),
                        )
                        if (trimmed != displayTitle) displayTitle = trimmed
                    }
                },
            )
            // Poster-first: no year/rating/genre lines under the title.
        }
    }
}
