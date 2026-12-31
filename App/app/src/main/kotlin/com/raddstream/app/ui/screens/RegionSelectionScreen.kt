package com.raddstream.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raddstream.app.ui.theme.RaddFlagCn
import com.raddstream.app.ui.theme.RaddFlagIn
import com.raddstream.app.ui.theme.RaddFlagKr
import com.raddstream.app.ui.theme.RaddFlagPk
import com.raddstream.app.ui.theme.RaddFlagUk
import com.raddstream.app.ui.theme.RaddFlagUs
import com.raddstream.app.ui.theme.brandSp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.data.RegionChoice
import com.raddstream.app.data.RegionChoices
import com.raddstream.app.ui.components.AuroraBackground
import com.raddstream.app.ui.components.rememberReduceMotion
import com.raddstream.app.ui.components.shinyJadeBackground
import com.raddstream.app.ui.theme.RaddMotion
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.RegionUiState
import com.raddstream.app.viewmodel.RegionViewModel

/**
 * The first-run choice: what this viewer came to watch, in three cards.
 *
 * One question, three answers, no brochure. Each card is a name and one short
 * line about what it holds — nothing else. The promise on the card and the
 * record in storage cannot drift apart, because both come from
 * [com.raddstream.app.data.RegionChoices]: the screen never invents its own words.
 *
 * Stitch sub-screens mockup (Nov 2026): a top bar with a back arrow and the
 * title "Content preference", one card per region with the choice in force
 * wearing a jade check and a jade left edge, and a full-width jade "Done"
 * button. The mockup's card names (Pakistan / India / International) are
 * Stitch's invention — the real choices are Desi, East Asian and
 * International with their real taglines, and the checks follow the stored
 * region, never a hard-coded pick. This screen serves two entrances
 * (first-run setup and Settings), so the back arrow leaves the way the
 * screen was entered leaves: pop when Settings is behind it, Home when it
 * is the whole stack — the same rule [onContinue] already carries.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegionSelectionScreen(
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RegionViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    // 3963: system back = arrow back (save default first-run), never bypass.
    BackHandler { viewModel.onBack(onContinue) }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                title = { Text("What you watch") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.onBack(onContinue) }) {
                        Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
                    }
                },
            )
        },
    ) { contentPadding ->
        Box {
            AuroraBackground()
            RegionContent(
            state = state,
            onSelect = { viewModel.select(it) },
            onDone = { viewModel.saveAndContinue(onContinue) },
            onSkip = { viewModel.skip(onContinue) },
            modifier = modifier.padding(contentPadding),
            )
        }
    }
}

/**
 * The screen without its ViewModel, so a test can drive it with a plain
 * [RegionUiState]: the three cards, the Done button and Skip.
 */
@Composable
internal fun RegionContent(
    state: RegionUiState,
    onSelect: (String) -> Unit,
    onDone: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Session 154 (R-1): the stagger rides the motion token (250ms) and
    // reduced-motion users get the fade only, never the rise — the
    // HomeScreen rails pattern.
    val reduceMotion = rememberReduceMotion()
    // Panel mirror: big-cards OFF = compact cards, same choices.
    val bigCards = com.raddstream.app.ui.theme.LocalAppDesign.current
        .featureShown("onboarding_cards")

    // Owner 24 Dec: the three choices ARE the screen. Big full-height
    // poster cards fill everything between the question and Done/Skip;
    // no scroll, no small website rows.
    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = com.raddstream.app.ui.layout.ResponsiveLayout.readableSidePaddingDp(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp).dp, vertical = 8.dp), // phone 12; wide windows centre the cards
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Pick one. We will show more like this on Home.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.choices.forEachIndexed { index, choice ->
            AnimatedVisibility(
                visible = true,
                modifier = if (bigCards) Modifier.weight(1f)
                    else Modifier.height(120.dp),
                enter = fadeIn(
                    tween(
                        durationMillis = RaddMotion.DurationDefault,
                        delayMillis = index * 90,
                    ),
                ) + if (reduceMotion) {
                    EnterTransition.None
                } else {
                    slideInVertically(
                        tween(
                            durationMillis = RaddMotion.DurationDefault,
                            delayMillis = index * 90,
                            easing = RaddMotion.EmphasizedDecelerate,
                        ),
                    ) { it / 3 }
                },
            ) {
                RegionChoiceCard(
                    choice = choice,
                    selected = choice.id == state.selectedId,
                    onSelect = { onSelect(choice.id) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onSkip,
                enabled = !state.isSaving,
                modifier = Modifier.weight(0.35f).height(52.dp),
            ) {
                Text("Skip")
            }
            Button(
                onClick = onDone,
                enabled = !state.isSaving,
                modifier = Modifier.weight(0.65f).height(52.dp),
                shape = RaddTokens.Shape.Pill,
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RaddTokens.Spinner.Primary),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = RaddTokens.Spinner.StrokeInline,
                    )
                } else {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (state.saveFailed) {
            Text(
                text = "Couldn't save your choice — please try again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/**
 * One big poster card (owner 24 Dec): generated poster-collage art fills
 * the card, flag-colour stripes + country codes sit top-start, famous
 * titles and the Hindi/Urdu dub promise ride glass chips over a dark
 * gradient, and the selected card wears a jade edge + check. Whole card
 * is the radio tap target.
 */
@Composable
internal fun RegionChoiceCard(
    choice: RegionChoice,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val jade = MaterialTheme.colorScheme.primary
    val borderColor by animateColorAsState(
        if (selected) jade else Color.White.copy(alpha = 0.22f),
        label = "regionCardBorder",
    )
    val art = when (choice.id) {
        "east_asian" -> R.drawable.region_bg_east_asian
        "international" -> R.drawable.region_bg_international
        else -> R.drawable.region_bg_desi
    }
    val flags = when (choice.id) {
        "east_asian" -> listOf("KR" to RaddFlagKr, "CN" to RaddFlagCn, "JP" to Color.White)
        "international" -> listOf("US" to RaddFlagUs, "UK" to RaddFlagUk, "WORLD" to jade)
        else -> listOf("PK" to RaddFlagPk, "IN" to RaddFlagIn)
    }
    val languageChip = when (choice.id) {
        "east_asian" -> "Korean · Chinese · Anime · Eng Sub"
        "international" -> "Hollywood · English · World"
        else -> "Hindi Dubbed · Urdu Dubbed"
    }
    val titleChip = when (choice.id) {
        "east_asian" -> "Squid Game · Naruto · One Piece"
        "international" -> "John Wick · Dune · Money Heist"
        else -> "Pushpa · Jawan · Animal"
    }

    Surface(
        modifier = modifier
            .clip(RaddTokens.Shape.ChoiceCard)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .testTag("regionChoice_${choice.id}"),
        shape = RaddTokens.Shape.ChoiceCard,
        color = Color.Black,
        border = BorderStroke(
            if (selected) RaddTokens.Border.Emphasis else RaddTokens.Border.Hairline,
            borderColor,
        ),
        tonalElevation = if (selected) RaddTokens.Elevation.Selected else RaddTokens.Elevation.None,
    ) {
        Box(Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(art),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.18f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
                ),
            )
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                flags.forEach { (code, stripe) ->
                    Row(
                        modifier = Modifier
                            .clip(RaddTokens.Shape.Pill)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            Modifier.size(width = 14.dp, height = 9.dp)
                                .clip(RaddTokens.Shape.Micro)
                                .background(stripe),
                        )
                        Text(code, color = Color.White, fontSize = brandSp(11), fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (selected) jade else Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = choice.title,
                    color = Color.White,
                    fontSize = brandSp(27),
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = choice.tagline,
                    color = Color.White.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = languageChip,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = brandSp(11),
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.shinyJadeBackground(RaddTokens.Shape.Pill)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
                Text(
                    text = titleChip,
                    color = Color.White,
                    fontSize = brandSp(11),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RaddTokens.Shape.Pill)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
        }
    }
}
