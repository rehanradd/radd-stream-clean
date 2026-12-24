package com.raddstream.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raddstream.app.data.AdViewerState
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.RaddTokens

/**
 * Lane 4 (23 Dec 2026): panel ad-card rendering.
 *
 * The 19 panel placements (`/admin/ads-premium`, served as
 * `ads{placements}` + flat `control.ad_place_*`). Every placement is
 * OFF by default and stays off until the panel master switch, that
 * placement, and a configured network inventory are all on — see
 * [com.raddstream.app.data.AppDesignTokens.adPlacementVisible].
 * Premium / premium-for-all viewers see no card unless the panel
 * explicitly shows ads to premium. The card is an honest labelled
 * slot; no fake brand creative is invented here.
 */
object AdPlacements {
    const val HOME_SLIDER_BELOW = "home_slider_below"
    const val HOME_RAILS = "home_rails"
    const val CONTINUE_WATCHING = "continue_watching"
    const val POSTER_GRID = "poster_grid"
    const val SEARCH_RESULTS = "search_results"
    const val BROWSE_GRID = "browse_grid"
    const val DETAIL = "detail"
    const val DETAIL_RELATED = "detail_related"
    const val PLAYER_PREROLL = "player_preroll"
    const val PLAYER_PAUSE = "player_pause"
    const val PLAYER_MIDROLL = "player_midroll"
    const val NEXT_EPISODE = "next_episode"
    const val DOWNLOADS = "downloads"
    const val LIVE_TV = "live_tv"
    const val MY_LIST = "my_list"
    const val PROFILE = "profile"
    const val PERSON = "person"
    const val APP_OPEN = "app_open"
    const val REWARDED_VIP = "rewarded_vip"
    // Download triggers (owner 22:52): panel OFF default, download
    // never waits for an ad. Click/started/rewarded are separate.
    const val DOWNLOAD_CLICK = "download_click"
    const val DOWNLOAD_STARTED = "download_started"
    const val REWARDED_DOWNLOAD = "rewarded_download"

    val ALL: List<String> = listOf(
        HOME_SLIDER_BELOW, HOME_RAILS, CONTINUE_WATCHING, POSTER_GRID,
        SEARCH_RESULTS, BROWSE_GRID, DETAIL, DETAIL_RELATED,
        PLAYER_PREROLL, PLAYER_PAUSE, NEXT_EPISODE,
        DOWNLOADS, LIVE_TV, MY_LIST, PROFILE, PERSON, APP_OPEN, REWARDED_VIP,
        DOWNLOAD_CLICK, DOWNLOAD_STARTED, REWARDED_DOWNLOAD,
    )

    /** Card placements rendered by [PanelAdCard]; player/app-open/
     *  rewarded surfaces are governed by the same policy but are not
     *  cards (preroll/pause/midroll/next-episode/app-open/rewarded). */
    val CARD_PLACEMENTS: Set<String> = setOf(
        HOME_SLIDER_BELOW, HOME_RAILS, CONTINUE_WATCHING, POSTER_GRID,
        SEARCH_RESULTS, BROWSE_GRID, DETAIL, DETAIL_RELATED,
        DOWNLOADS, LIVE_TV, MY_LIST, PROFILE, PERSON, DOWNLOAD_STARTED,
    )

    fun label(placement: String): String = when (placement) {
        HOME_SLIDER_BELOW -> "Home"
        HOME_RAILS -> "Home"
        CONTINUE_WATCHING -> "Continue watching"
        POSTER_GRID -> "Movies"
        SEARCH_RESULTS -> "Search"
        BROWSE_GRID -> "Browse"
        DETAIL -> "Movie page"
        DETAIL_RELATED -> "More like this"
        DOWNLOADS -> "Downloads"
        LIVE_TV -> "Live TV"
        MY_LIST -> "My List"
        PROFILE -> "Profile"
        PERSON -> "Person page"
        DOWNLOAD_STARTED -> "Downloads"
        else -> "Sponsored"
    }
}

/**
 * One panel ad card. Renders nothing at all when the placement is
 * off (the shipped default), so callers in spaced lists should also
 * gate the list item on `design.adPlacementVisible(placement, viewer)`
 * with the same [viewer] to avoid an empty gap. [viewer] has no
 * default on purpose: every caller threads the root viewer state
 * (`LocalAdViewer.current`) explicitly, so premium/trial/rewarded
 * hiding can never silently fall back to "free viewer" again.
 */
@Composable
fun PanelAdCard(
    placement: String,
    viewer: AdViewerState,
    modifier: Modifier = Modifier,
) {
    val design = LocalAppDesign.current
    if (placement !in AdPlacements.CARD_PLACEMENTS) return
    if (!design.adPlacementVisible(placement, viewer)) return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .testTag("panel-ad-$placement")
            .semantics { contentDescription = "Advertisement" },
        shape = RoundedCornerShape(design.cardRadiusDp.coerceIn(0, 40).dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text = "Ad",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Advertisement",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = AdPlacements.label(placement),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
