package com.raddstream.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.data.RegionChoice
import com.raddstream.app.data.RegionChoices
import com.raddstream.app.ui.components.AuroraBackground
import com.raddstream.app.ui.components.rememberReduceMotion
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
                title = { Text("Content preference") },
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

    // Done/Skip are pinned below the scrolling cards: with the taller
    // illustrated cards they fell below the fold on short screens, and
    // the primary action must never need a scroll to find.
    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Lg),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10),
        ) {
        // 2027 onboarding: one clear question, one honest line about
        // changing it later — no brochure, no flags, no stereotypes.
        Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs)) {
            Text(
                text = "What do you love watching?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Pick one to shape your Home. You can change it anytime in Settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(RaddTokens.Space.Micro))
        state.choices.forEachIndexed { index, choice ->
            AnimatedVisibility(
                visible = true,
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
                )
            }
        }

        }
        Button(
            onClick = onDone,
            enabled = !state.isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(RaddTokens.Spinner.Primary),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = RaddTokens.Spinner.StrokeInline,
                )
            } else {
                Text("Done")
            }
        }
        // Session 121 (P-24): the question is a convenience, never a door — a viewer
        // who does not want to choose skips straight to the default (Desi).
        TextButton(
            onClick = onSkip,
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Skip")
        }
        if (state.saveFailed) {
            // A message that appears under the thumb the viewer just used is invisible to a screen
            // reader unless it is announced, so this text node is a polite live region.
            Text(
                text = "Couldn't save your choice — please try again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        // Audit #39: ONE Skip. There used to be a second "Skip for now" below
        // this one; both did the same thing (save Desi, continue), so the
        // second is deleted, not hidden.
        Spacer(Modifier.height(RaddTokens.Space.Lg))
    }
}

/**
 * One selectable card: a name, one line about what it holds, and nothing
 * else. The whole surface is the tap target, and it carries a radio-button
 * role with a real selected state: a screen reader has to say which of the
 * three is the answer, not read the check mark as a separate picture.
 *
 * The selected card wears the brand jade — a left edge bar and the check
 * badge, both animated in — so the answer reads at a glance instead of
 * needing a second look.
 */
@Composable
internal fun RegionChoiceCard(
    choice: RegionChoice,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val jade = MaterialTheme.colorScheme.primary
    // Session 154 (R-1): the check badge rides the motion tokens and
    // reduced-motion users get a 30ms alpha crossfade, never a scale.
    val reduceMotion = rememberReduceMotion()
    val borderColor by animateColorAsState(
        if (selected) jade else MaterialTheme.colorScheme.outlineVariant,
        label = "regionCardBorder",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .heightIn(min = 80.dp)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .testTag("regionChoice_${choice.id}"),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = RaddTokens.Alpha.TintMedium) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (selected) RaddTokens.Border.Emphasis else RaddTokens.Border.Hairline,
            borderColor,
        ),
        tonalElevation = if (selected) RaddTokens.Elevation.Selected else RaddTokens.Elevation.None,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Illustrated tile: the region's own house line-art
            // (clapperboard / lantern / globe) on a charcoal tile.
            // Jade when selected, quiet outline when not — the picture
            // says what the card holds before the words are read.
            Box(
                modifier = Modifier
                    .padding(start = RaddTokens.Space.Lg)
                    .size(46.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (selected) jade.copy(alpha = RaddTokens.Alpha.TintStrong)
                        else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        when (choice.title) {
                            "East Asian" -> R.drawable.ic_region_east_asian
                            "International" -> R.drawable.ic_region_international
                            else -> R.drawable.ic_region_desi
                        },
                    ),
                    contentDescription = null,
                    tint = if (selected) jade else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = RaddTokens.Space.Step14, vertical = RaddTokens.Space.Step10),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xs),
            ) {
                Text(
                    text = choice.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = choice.tagline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val hint = listOfNotNull(
                    choice.audioLanguage?.let { "$it audio" },
                    choice.subtitleLanguage?.let { "$it subtitles" },
                ).joinToString(" · ")
                if (hint.isNotEmpty()) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) jade else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Selected wears the jade check; unselected keeps an empty
            // radio ring so the choice reads as one-of-three at a glance
            // and the layout never shifts when the pick moves.
            Box(
                modifier = Modifier
                    .padding(end = RaddTokens.Space.Lg)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (selected) jade else MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
