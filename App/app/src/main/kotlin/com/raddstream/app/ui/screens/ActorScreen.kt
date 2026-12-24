package com.raddstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
        onRetryWorks = { viewModel.retry() },
    )
}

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
) {
    val displayName = state.canonicalName?.takeIf { it.isNotBlank() }
        ?: state.rawName
    val design = LocalAppDesign.current
    val adViewer = com.raddstream.app.ui.theme.LocalAdViewer.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(displayName) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        // Lane3 Artist: house Feather arrow-left, same glyph
                        // family as every other back button (was Material filled).
                        Icon(
                            painter = painterResource(R.drawable.ic_action_arrow_left),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                // Header: the photo (or the initials circle — never a
                // wrong photo), the name, and the birth line. The birth
                // line prints only what TMDb actually sent: a bare date
                // and place joined by " · ", and nothing at all when both
                // are missing — never a "null" and never an invented date.
                // MovieBox person-page ratio (24 Dec frame audit): photo
                // left at ~27% screen width, name/info right, bio below.
                // The old centred 120dp circle + centred name read as a
                // web profile; left-aligned hierarchy is the app feel.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ActorPhoto(
                        name = displayName,
                        photoUrl = state.person?.photoUrl,
                        // AC-3 (sweep, 7 Dec 2026): while the TMDb lookup
                        // is still in flight the header paints a skeleton
                        // circle, not the initials — the initials read as
                        // "no photo" until the load lands, and a slow
                        // lookup used to swap them for the photo mid-read.
                        // The initials only ever mean "no photo" now:
                        // NotFound / Unavailable, never Loading.
                        loading = state.personState == PersonState.Loading,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val birthLine = listOfNotNull(
                        state.person?.birthday?.takeIf { it.isNotBlank() },
                        state.person?.placeOfBirth?.takeIf { it.isNotBlank() },
                        state.person?.deathday?.takeIf { it.isNotBlank() }
                            ?.let { "Died $it" },
                    ).joinToString(" · ").takeIf { it.isNotEmpty() }
                    state.person?.knownForDepartment?.takeIf { it.isNotBlank() }?.let { dept ->
                        Text(
                            text = dept,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (birthLine != null) {
                        Text(
                            text = birthLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    }
                }
            }

            item {
                // Bio: the same expandable pattern as Detail's synopsis
                // (4 lines + "Read more", shown only when the text is
                // actually cut). A lookup that found no person, or a
                // person with no bio, says so in one line instead of
                // leaving a gap; an outage says the details are
                // unavailable — the works below still load either way.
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

            // Owner (23 Dec 2026): the person page is a real screen a
            // viewer chooses to open, so it carries ONE panel ad slot —
            // after the biography, before the titles, never over the
            // photo/name and never a pop-up. Panel-ready and fail-closed:
            // master + person placement + inventory must all be on, and
            // premium viewers see nothing unless the panel says so.
            if (design.adPlacementVisible(AdPlacements.PERSON, adViewer)) {
                item(key = "person-ad") {
                    PanelAdCard(placement = AdPlacements.PERSON, viewer = adViewer)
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
                    text = stringResource(R.string.actor_works_title),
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
                // Three cells: the grid below is three-across.
                item { PosterRailSkeleton(cells = 3) }
            } else if (state.worksError) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                // Three-across poster grid, the same PosterCard the search
                // grid uses. Chunked into triples because a LazyVerticalGrid
                // cannot live inside this LazyColumn; a triple is one row.
                items(state.visibleWorks.chunked(3), key = { row -> row.joinToString("-") { it.listKey } }) { triple ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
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
                        repeat(3 - triple.size) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            if (state.visibleWorks.isNotEmpty()) item {
                TextButton(
                    onClick = {
                        onOpenSearch(state.canonicalName ?: state.rawName)
                    },
                    // Detail review (Nov 2026, P1): the 48dp
                    // touch-target floor.
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(stringResource(R.string.actor_see_all))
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
    }
}

/**
 * The actor's photo: 96dp, circular. [CatalogImage] only ever runs
 * with a real URL — a null photo means no TMDb match (or no profile
 * photo), and that renders the initials circle instead. The initials
 * reuse [channelMonogram]: first letters of the first two words
 * ("Shah Rukh Khan" → "SR"). The "?" branch is defensive only —
 * `parseCastNames` already drops names with no letter in them.
 *
 * AC-3: while [loading] is true the circle is a skeleton, not the
 * initials — the lookup has not answered yet, so nothing about a photo
 * is known, and the initials would claim otherwise.
 */
@Composable
private fun ActorPhoto(name: String, photoUrl: String?, loading: Boolean = false) {
    // Same normalisation + failure fallback as the cast row: a blank or
    // relative URL is initials, a dead URL becomes initials, and the
    // crop anchors top-centre so the face survives the circle.
    val url = castPhotoUrl(photoUrl)
    var photoFailed by remember(name, url) { mutableStateOf(false) }
    if (loading) {
        ShimmerBox(
            modifier = Modifier.size(CardGeometry.ACTOR_PHOTO_DIAMETER_DP.dp).clip(CircleShape),
            shape = CircleShape,
        )
    } else if (url != null && !photoFailed) {
        CatalogImage(
            url = url,
            contentDescription = name,
            fallbackLabel = null,
            alignment = Alignment.TopCenter,
            onLoadFailed = { photoFailed = true },
                loadingDeadlineMs = 8_000,
            modifier = Modifier
                .size(CardGeometry.ACTOR_PHOTO_DIAMETER_DP.dp)
                .clip(CircleShape)
                .border(
                    width = RaddTokens.Border.Emphasis,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    shape = CircleShape,
                ),
        )
    } else {
        // 3496: the no-photo placeholder wears the cast row's own
        // dress — gradient disc + primary ring — so a person Wikipedia
        // holds no photo for (Noriaki Sugiyama) still reads as a
        // designed portrait slot, not a blank grey circle.
        Box(
            modifier = Modifier
                .size(CardGeometry.ACTOR_PHOTO_DIAMETER_DP.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ),
                )
                .border(
                    width = RaddTokens.Border.Emphasis,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    shape = CircleShape,
                )
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = channelMonogram(name) ?: "?",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
