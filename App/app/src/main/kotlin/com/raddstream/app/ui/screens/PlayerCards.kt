package com.raddstream.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.raddstream.app.R
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.nextSeasonNotice
import com.raddstream.app.player.AUTOPLAY_COUNTDOWN_SECONDS
import com.raddstream.app.player.PlayerGlass
import com.raddstream.app.player.PostPlayPreview
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddPlayerStage
import com.raddstream.app.ui.theme.PlayerChromeTheme
import com.raddstream.app.ui.theme.RaddHudPillIdle
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.RaddWhisperOnInk
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.paint
import com.raddstream.app.viewmodel.formatTime


@Composable
internal fun EndedButtons(
    chrome: PlayerChromeTheme,
    showNextEpisode: Boolean,
    onPlayAgain: () -> Unit,
    onNextEpisode: () -> Unit,
    // PL-12: the "Up next" preview — the next episode's title, number and still,
    // so the end card shows what is coming instead of only a bare button.
    nextEpisodeTitle: String? = null,
    // Season-search: where playback just ended, so the card can
    // say "Next season" plainly when Next crosses the boundary.
    currentSeason: Int = 0,
    nextEpisodeSeason: Int? = null,
    nextEpisodeEpisode: Int? = null,
    nextEpisodePosterUrl: String? = null,
    // REA #1: the "More to watch" tiles — the server's related titles for
    // the title that just ended. Empty until the ended load returns.
    previews: List<PostPlayPreview> = emptyList(),
    onPreviewClick: (PostPlayPreview) -> Unit = {},
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Landscape + previews overflowed the pane (Play again clipped): scroll, same look.
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            Surface(
                color = chrome.card,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.clickableNoRipple(onPlayAgain),
            ) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painter = painterResource(R.drawable.ic_player_replay_10), contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.player_play_again), color = Color.White, fontSize = brandSp(14))
                }
            }
            // Only when autoplay-next is off and a numbered successor exists: the
            // episode ends on this button instead of advancing on its own (plan §5
            // step 10). Same card, same tap — a choice, not an ambush.
            if (showNextEpisode) {
                if (nextEpisodeTitle != null || nextEpisodePosterUrl != null) {
                    val number = listOfNotNull(
                        nextEpisodeSeason?.let { "S$it" },
                        nextEpisodeEpisode?.let { "E$it" },
                    ).joinToString(" ")
                    Surface(
                        color = chrome.card,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.clickableNoRipple(onNextEpisode),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (nextEpisodePosterUrl != null) {
                                CatalogImage(
                                    url = nextEpisodePosterUrl,
                                    contentDescription = null,
                                    // Lane9: the asset IS the 2:3 poster —
                                    // whole 44x66dp poster, never the old
                                    // 56x32dp middle slice of it.
                                    surface = ImageSurface.Thumb,
                                    slotAspect = CardGeometry.POSTER_ASPECT,
                                    fitWideArt = true,
                                    modifier = Modifier
                                        .width(CardGeometry.PLAYER_UP_NEXT_POSTER_WIDTH_DP.dp)
                                        .aspectRatio(CardGeometry.POSTER_ASPECT)
                                        .clip(RaddTokens.Shape.Thumb),
                                )
                                Spacer(Modifier.width(RaddTokens.Space.Md))
                            }
                            Column {
                                // Flow-never-stop, said plainly: the
                                // next episode starts a new season.
                                val seasonNotice = nextSeasonNotice(
                                    currentSeason, nextEpisodeSeason, nextEpisodeEpisode,
                                )
                                Text(
                                    seasonNotice
                                        ?: stringResource(R.string.player_up_next),
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = brandSp(12),
                                )
                                Text(
                                    text = listOfNotNull(
                                        number.ifBlank { null },
                                        nextEpisodeTitle,
                                    ).joinToString(" · "),
                                    color = Color.White,
                                    fontSize = brandSp(14),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Surface(
                    color = chrome.card,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.clickableNoRipple(onNextEpisode),
                ) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_player_skip_next), contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (nextSeasonNotice(
                                    currentSeason, nextEpisodeSeason, nextEpisodeEpisode,
                                ) != null
                            ) {
                                stringResource(R.string.player_next_season)
                            } else {
                                stringResource(R.string.player_next_episode)
                            },
                            color = Color.White,
                            fontSize = brandSp(14),
                        )
                    }
                }
            }
            // REA #1: "More to watch" — the related titles for this title.
            // Only when the ended load returned some; a failed fetch leaves
            // the row out entirely, never a placeholder.
            PostPlayPreviewRow(previews = previews, onPreviewClick = onPreviewClick)
        }
    }
}

/**
 * REA #1: the "More to watch" row shared by both end cards — up to three
 * small poster tiles for the server's related titles, each opening that
 * title's Detail. Renders nothing when the ended load returned nothing:
 * a failed fetch is an empty row, never a placeholder tile.
 */
@Composable
private fun PostPlayPreviewRow(
    previews: List<PostPlayPreview>,
    onPreviewClick: (PostPlayPreview) -> Unit,
) {
    if (previews.isEmpty()) return
    Column {
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.player_more_to_watch),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = brandSp(12),
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            previews.forEach { preview ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickableNoRipple { onPreviewClick(preview) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CatalogImage(
                        url = preview.posterUrl,
                        contentDescription = null,
                        modifier = Modifier
                            // Lane9: cap the preview — weight(1f) uncapped
                            // grew huge posters in landscape.
                            .widthIn(max = CardGeometry.POST_PLAY_PREVIEW_MAX_WIDTH_DP.dp)
                            .fillMaxWidth()
                            .aspectRatio(CardGeometry.POSTER_ASPECT)
                            .clip(RaddTokens.Shape.Poster),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        preview.title,
                        color = Color.White,
                        fontSize = brandSp(12),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    preview.subtitle?.let { subtitle ->
                        Text(
                            subtitle,
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = brandSp(11),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// PL-4: a locked player keeps a small time chip visible — position and
// remaining, without unlocking. Frosted glass on a capable device, solid on a
// low-RAM one (BM rule 9).
@Composable
internal fun LockedTimeChip(positionMs: Long, durationMs: Long, lowRam: Boolean, modifier: Modifier = Modifier) {
    val spec = PlayerGlass.spec(lowRam)
    // GlassSpec carries alphas, not ready-made modifiers: the tint is a dark
    // chip at tintAlpha (opaque when solid). Cinema (Nov 2026): the 1dp white
    // edge at borderAlpha is gone — the solid tint is the chip, no outline.
    Box(
        modifier
            .background(Color.Black.copy(alpha = spec.tintAlpha), RaddTokens.Shape.Thumb)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = stringResource(
                R.string.player_time_of,
                positionMs.formatTime(),
                durationMs.formatTime(),
            ),
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * The player's loading indicator (Session 123, D-36): a real indeterminate
 * progress ring, not the brand mark. The three-wave mark is the logo — a
 * viewer cannot tell whether it is a spinner or a picture — so the wait
 * shows the ring the platform owns, in the action colour, with the reason
 * underneath when the caller has one. The mark stays for brand moments (the
 * splash, the start card's corner) and never stands in for progress.
 */

/**
 * F29 (Batch B): the live mark — a dot and the word Live, in place of the
 * scrubber + time row a live stream does not have. It says what the stream
 * is; it promises no position, because a live window has none to show.
 * Hate-audit H16: the Stitch mockup showed a seek bar + elapsed time on
 * live — copying it would reintroduce the Discover Pakistan 2:00:12 bug
 * (073e454e). A live elapsed counter is meaningless (elapsed since what?)
 * and a bar implies a rewind that does not exist, so the mark stays.
 *
 * Review fix (16 Nov): this is now the SINGLE live mark in the whole
 * chrome — the top-bar pill and the "Live Broadcast" subtitle are gone, so
 * this pill carries the fact alone. A jade dot + white LIVE on an 80%
 * black pill, inside the bottom scrim's opaque zone. While paused the dot
 * mutes to grey and the word reads PAUSED, so a frozen live picture never
 * reads as live.
 */
@Composable
internal fun LiveMark(paused: Boolean = false, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RaddTokens.Shape.Pill)
            // Cinema (Nov 2026): no outline — the solid 80% black fill is the pill.
            .background(Color.Black.copy(alpha = 0.80f), RaddTokens.Shape.Pill)
            .padding(horizontal = 10.dp, vertical = RaddTokens.Space.Xs)
            .heightIn(min = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                // Review fix (16 Nov): the paused dot is the palette's muted
                // grey, not a raw hex — the brand palette owns every paint.
                .background(if (paused) RaddWhisperOnInk else RaddCurrent500, CircleShape),
        )
        Text(
            text = if (paused) stringResource(R.string.player_paused).uppercase()
            else stringResource(R.string.player_live).uppercase(),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.08.em,
            maxLines = 1,
        )
    }
}

@Composable
internal fun PlayerLoadingIndicator(
    label: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(RaddTokens.Spinner.Page),
            // The ring is jade: the finding card's spinner (Stitch popups
            // mockup), and jade is the only accent anywhere in the player.
            color = RaddCurrent500,
            strokeWidth = RaddTokens.Spinner.StrokeLarge,
        )
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}
