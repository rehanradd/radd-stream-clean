package com.raddstream.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.listKey
import com.raddstream.app.ui.components.AdPlacements
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.components.PanelAdCard
import com.raddstream.app.ui.components.PosterCard
import com.raddstream.app.ui.components.PosterRailSkeleton
import com.raddstream.app.ui.components.ShimmerBox
import com.raddstream.app.ui.components.castPhotoUrl
import com.raddstream.app.ui.components.channelMonogram
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.ActorUiState
import com.raddstream.app.viewmodel.ActorViewModel
import com.raddstream.app.viewmodel.PersonState

/**
 * One actor: their photo + bio (TMDb, via `GET /api/v1/person`) and
 * their movies & TV on this server (the existing posts search, by the
 * canonical TMDb name). Site metadata stays primary — the name that
 * opened this screen is the catalog's own scraped cast string, and
 * TMDb only ever supplies the photo and the bio. A name TMDb never
 * heard of shows an initials circle, never a wrong photo, and the
 * works grid still loads by the raw name; Search stays the fallback
 * behind "See all in Search".
 *
 * The name comes from the nav argument, read by the ViewModel — there
 * is no `name` parameter here on purpose, so the screen can never
 * disagree with the ViewModel about who it is showing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActorScreen(
    onBackClick: () -> Unit,
    onPostClick: (Post) -> Unit,
    onOpenSearch: (String) -> Unit,
    onPersonClick: (String) -> Unit = {},
    /** 3694 Kids hard wall: graph-known mode, OR-ed into state below. */
    kidsMode: Boolean = false,
    viewModel: ActorViewModel = hiltViewModel(),
) {
    val rawState by viewModel.uiState.collectAsState()
    val state = if (kidsMode && !rawState.kidsMode) rawState.copy(kidsMode = true) else rawState
    ActorContent(
        state = state,
        onBackClick = onBackClick,
        onPostClick = onPostClick,
        onOpenSearch = onOpenSearch,
        onPersonClick = onPersonClick,
        onToggleFollow = { viewModel.toggleFollow() },
        onRetryWorks = { viewModel.retry() },
    )
}

/**
 * Compact header shows once the hero has scrolled away. The scroll
 * offset is in pixels, the hero height in dp — comparing them raw
 * (offset > 320) fired at ~107dp on a 3x-density phone, painting the
 * compact bar (second Back) over the still-visible hero. Pure.
 */
internal fun actorCompactHeaderVisible(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffsetPx: Int,
    heroHeightPx: Float,
): Boolean =
    firstVisibleItemIndex > 0 ||
        firstVisibleItemScrollOffsetPx > heroHeightPx

/**
 * The stateless Actor page, so Paparazzi can render it with fake state
 * (the Profile pattern). `name` in the state is the display name: the
 * canonical TMDb name once the lookup lands, else the raw scraped name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActorContent(
    state: ActorUiState,
    onBackClick: () -> Unit,
    onPostClick: (Post) -> Unit,
    onOpenSearch: (String) -> Unit,
    onRetryWorks: () -> Unit,
    onPersonClick: (String) -> Unit = {},
    onToggleFollow: () -> Unit = {},
) {
    val displayName = state.canonicalName?.takeIf { it.isNotBlank() }
        ?: state.rawName
    val design = LocalAppDesign.current
    val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
    var showAllWorks by remember { mutableStateOf(false) }
    val shownWorks = if (showAllWorks) state.visibleWorks else state.visibleWorks.take(12)
    val listState = rememberLazyListState()
    // Phone 16 / 3-across shipped; wider windows centre a readable
    // column and add poster columns instead of giant posters.
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val sidePadding = maxOf(
        16.dp,
        ResponsiveLayout.readableSidePaddingDp(screenWidthDp).dp,
    )
    val posterColumns = ResponsiveLayout.actorPosterColumns(screenWidthDp)
    // MovieBox actor page: hero collapses into a compact bar
    // (back + small avatar + name) once the portrait scrolls away.
    val heroHeightPx = with(LocalDensity.current) {
        CardGeometry.ACTOR_HERO_HEIGHT_DP.dp.toPx()
    }
    val showCompactHeader by remember(heroHeightPx) {
        derivedStateOf {
            actorCompactHeaderVisible(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                heroHeightPx,
            )
        }
    }
    Scaffold { padding ->
      Box(Modifier.padding(padding).fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                ActorHero(
                    name = displayName,
                    photoUrl = state.person?.photoUrl,
                    department = state.person?.knownForDepartment,
                    birthLine = listOfNotNull(
                        state.person?.birthday?.takeIf { it.isNotBlank() },
                        state.person?.placeOfBirth?.takeIf { it.isNotBlank() },
                        state.person?.deathday?.takeIf { it.isNotBlank() }?.let { "Died $it" },
                    ).joinToString(" · ").takeIf { it.isNotEmpty() },
                    loading = state.personState == PersonState.Loading,
                    followed = state.followed,
                    onToggleFollow = onToggleFollow,
                    onBackClick = onBackClick,
                )
            }

            item {
                // Bio: the same expandable pattern as Detail's synopsis
                // (4 lines + "Read more", shown only when the text is
                // actually cut). A lookup that found no person, or a
                // person with no bio, says so in one line instead of
                // leaving a gap; an outage says the details are
                // unavailable — the works below still load either way.
                Column(
                    modifier = Modifier.fillMaxWidth().offset(y = (-16).dp).background(MaterialTheme.colorScheme.background, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).padding(horizontal = sidePadding, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                Text("Info", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val bio = state.person?.biography
                when {
                    state.personState == PersonState.Loading -> {
                        // AC-3, same rule as the photo: while the lookup
                        // is in flight the bio is a skeleton, not the
                        // "No biography available." line — the lookup has
                        // not answered yet, so claiming there is no bio
                        // would be the same premature negative as the
                        // initials circle was for the photo.
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShimmerBox(modifier = Modifier.fillMaxWidth().height(RaddTokens.Skeleton.LineSmall))
                            ShimmerBox(modifier = Modifier.fillMaxWidth(0.7f).height(RaddTokens.Skeleton.LineSmall))
                        }
                    }
                    state.personState == PersonState.Found &&
                        !bio.isNullOrBlank() -> {
                        ExpandableBio(text = bio)
                    }
                    state.personState == PersonState.Unavailable -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.actor_details_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = onRetryWorks,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(0.dp),
                            ) { Text("Retry") }
                        }
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.actor_no_biography),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                }
            }

            // Owner (23 Dec 2026): the person page is a real screen a
            // viewer chooses to open, so it carries ONE panel ad slot —
            // after the biography, before the titles, never over the
            // photo/name and never a pop-up. Panel-ready and fail-closed:
            // master + person placement + inventory must all be on, and
            // premium viewers see nothing unless the panel says so.
            if (design.adPlacementVisible(AdPlacements.PERSON, adViewer)) {
                item(key = "person-ad") {
                    Box(Modifier.padding(horizontal = sidePadding)) { PanelAdCard(placement = AdPlacements.PERSON, viewer = adViewer) }
                }
            }

            // AC-1 (sweep, 7 Dec 2026): the "Known for" list is gone.
            // It was bare non-tappable text directly above a grid of
            // tappable posters of the same titles — a viewer tapping a
            // "Known for" title got nothing, and the section duplicated
            // the works grid below it (same titles, no posters, no taps).
            // Deleting it loses nothing: the grid is the list, with
            // posters and taps.
            item {
                Text(
                    text = if (state.visibleWorks.isEmpty()) stringResource(R.string.actor_works_title) else "Filmography (${state.visibleWorks.size})",
                    modifier = Modifier.padding(horizontal = sidePadding),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (state.worksLoading && state.visibleWorks.isEmpty()) {
                // AC-2 (sweep, 7 Dec 2026): the works grid loads as a
                // skeleton, like every other catalog screen — the bare
                // progress bar was the one loading state in the app that
                // did not mirror the layout it was about to paint.
                // Same cell count as the grid below.
                item { Box(Modifier.padding(horizontal = sidePadding)) { PosterRailSkeleton(cells = posterColumns) } }
            } else if (state.worksError) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = sidePadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.actor_works_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = onRetryWorks,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text("Retry")
                        }
                    }
                }
            } else if (state.visibleWorks.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.actor_works_empty),
                        modifier = Modifier.padding(horizontal = sidePadding),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                // Poster grid (3-across on phone, more on wider
                // windows), the same PosterCard the search grid uses.
                // Chunked because a LazyVerticalGrid cannot live
                // inside this LazyColumn; one chunk is one row.
                items(shownWorks.distinctBy { it.listKey }.chunked(posterColumns), key = { row -> row.joinToString("-") { it.listKey } }) { triple ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = sidePadding),
                    ) {
                        triple.forEach { post ->
                            Column(modifier = Modifier.weight(1f)) {
                                PosterCard(
                                    post = post,
                                    onClick = { onPostClick(post) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                // 3902: credit + year + type under the
                                // poster — role from the person endpoint
                                // ("Actor · Aditya"), never invented.
                                val caption = listOfNotNull(
                                    state.workRoles[post.id]?.takeIf { it.isNotBlank() },
                                    post.year?.toString(),
                                    post.typeLabel,
                                ).joinToString(" · ")
                                if (caption.isNotEmpty()) {
                                    Text(
                                        text = caption,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                        repeat(posterColumns - triple.size) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            if (state.visibleWorks.size > 12) item {
                TextButton(
                    onClick = { showAllWorks = !showAllWorks },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = sidePadding).heightIn(min = 48.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)),
                ) { Text(if (showAllWorks) "Show Less" else "Show More") }
            }
            if (state.visibleWorks.isNotEmpty()) item {
                TextButton(
                    onClick = {
                        onOpenSearch(state.canonicalName ?: state.rawName)
                    },
                    // Detail review (Nov 2026, P1): the 48dp
                    // touch-target floor.
                    modifier = Modifier.padding(horizontal = sidePadding).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(stringResource(R.string.actor_see_all))
                }
            }

            val related = state.person?.related.orEmpty()
                .filter { it.name.isNotBlank() }
                .distinctBy { it.name.lowercase() }
            if (related.isNotEmpty()) {
                item {
                    Text(
                        text = "Related Celebrities",
                        modifier = Modifier.padding(horizontal = sidePadding),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = sidePadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(related.distinctBy { it.name.lowercase() }, key = { it.name.lowercase() }) { person ->
                            Column(
                                modifier = Modifier.size(width = 84.dp, height = 132.dp)
                                    .clickable { onPersonClick(person.name) },
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                val url = castPhotoUrl(person.photoUrl)
                                if (url != null) {
                                    CatalogImage(
                                        url = url, contentDescription = person.name,
                                        fallbackLabel = null, alignment = Alignment.TopCenter,
                                        surface = com.raddstream.app.images.ImageSurface.Thumb, // Team5: 84dp tile
                                        modifier = Modifier.size(width = 84.dp, height = 84.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                    )
                                } else {
                                    Box(
                                        Modifier.size(width = 84.dp, height = 84.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(channelMonogram(person.name) ?: "?",
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(person.name, style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                if (person.sharedWorks > 0) Text(
                                    if (person.sharedWorks == 1) "1 title together"
                                    else "${person.sharedWorks} titles together",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            item {
                // TMDb attribution — mandatory on any screen showing
                // TMDb data, worded exactly as TMDb requires it.
                Text(
                    text = stringResource(R.string.actor_tmdb_attribution),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }
        }
        AnimatedVisibility(
            visible = showCompactHeader,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = onBackClick, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_arrow_left),
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val avatarUrl = castPhotoUrl(state.person?.photoUrl)
                if (avatarUrl != null) {
                    CatalogImage(
                        url = avatarUrl,
                        contentDescription = null,
                        fallbackLabel = null,
                        alignment = Alignment.TopCenter,
                        surface = com.raddstream.app.images.ImageSurface.Thumb, // Team5: 32dp avatar
                        modifier = Modifier.size(32.dp).clip(CircleShape),
                    )
                } else {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            channelMonogram(displayName) ?: "?",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
      }
    }
}

/**
 * MovieBox person hero (24 Dec frames): full-bleed portrait, back over
 * art, name + role bottom-left, then the Info card overlaps the hero.
 * No photo still means initials, never a wrong face.
 */
@Composable
private fun ActorHero(
    name: String,
    photoUrl: String?,
    department: String?,
    birthLine: String?,
    loading: Boolean,
    followed: Boolean = false,
    onToggleFollow: () -> Unit = {},
    onBackClick: () -> Unit,
) {
    val url = castPhotoUrl(photoUrl)
    var photoFailed by remember(name, url) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(CardGeometry.ACTOR_HERO_HEIGHT_DP.dp)) {
        when {
            loading -> ShimmerBox(Modifier.fillMaxSize())
            url != null && !photoFailed -> CatalogImage(
                url = url,
                contentDescription = name,
                fallbackLabel = null,
                alignment = Alignment.TopCenter,
                surface = com.raddstream.app.images.ImageSurface.Hero, // Team5: full-width hero, was Rail 342
                onLoadFailed = { photoFailed = true },
                loadingDeadlineMs = 8_000,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Box(
                Modifier.fillMaxSize().background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceVariant))),
                contentAlignment = Alignment.Center,
            ) {
                Text(channelMonogram(name) ?: "?", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, MaterialTheme.colorScheme.background))))
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.align(Alignment.TopStart).padding(16.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape),
        ) {
            Icon(painter = painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back", tint = Color.White)
        }
        IconButton(
            onClick = onToggleFollow,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape),
        ) {
            Icon(
                painter = painterResource(
                    if (followed) R.drawable.ic_action_favorite_filled
                    else R.drawable.ic_action_favorite_border),
                contentDescription = if (followed) "Following" else "Follow",
                tint = if (followed) MaterialTheme.colorScheme.primary else Color.White,
            )
        }
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
            department?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.82f)) }
            birthLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.82f)) }
        }
    }
}

/**
 * The bio, expandable exactly like Detail's synopsis: 4 lines, then
 * "Read more" — and the button appears exactly when the text is
 * actually cut (the layout result is the truth; a short bio that fits
 * shows no button at all). A private copy, not a shared component:
 * Detail's `ExpandableSynopsis` is private to DetailScreen, and this
 * screen's copy keeps the two pages independent.
 */
@Composable
private fun ExpandableBio(text: String) {
    var expanded by remember { mutableStateOf(false) }
    var hasOverflow by remember { mutableStateOf(false) }
    Column {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> hasOverflow = result.hasVisualOverflow },
        )
        if (expanded || hasOverflow) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(if (expanded) "Show less" else "Read more")
            }
        }
    }
}
