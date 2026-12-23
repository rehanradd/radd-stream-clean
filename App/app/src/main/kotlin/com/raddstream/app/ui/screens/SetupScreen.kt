package com.raddstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.viewmodel.SetupUiState
import com.raddstream.app.ui.components.AuroraBackground
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.SetupViewModel

/**
 * First-run server connection. [onConnected] receives whether the viewer still has to answer
 * the region question — a fresh install goes through Region on its FIRST launch, and the caller
 * owns the routing.
 */
@Composable
fun SetupScreen(
    onConnected: (askRegion: Boolean) -> Unit,
    viewModel: SetupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    // UI-fix P0-4: the shipped catalog is probed once on arrival, with the
    // progress visible — a first-run user never meets a dead screen that
    // only asks for an address they do not have.
    LaunchedEffect(Unit) {
        if (!state.isConnected) viewModel.retryDefault()
    }

    SetupScreenContent(
        state = state,
        onServerUrlChanged = viewModel::onServerUrlChanged,
        onTestConnection = viewModel::testConnection,
        onRetryDefault = viewModel::retryDefault,
        onRevealUrlField = viewModel::revealUrlField,
        onConnected = onConnected,
        onContinue = { viewModel.continuePressed(onConnected) },
        onContinueOffline = { viewModel.continueOffline(onConnected) },
    )
}

/** First-open words: panel first-setup, then panel welcome, then built-in. */
internal data class OnboardingWords(
    val title: String,
    val text: String,
    val button: String,
)

/**
 * Panel promise, painted: the admin panel stores welcome/onboarding
 * title, text and button, and the app brand-cleans them at decode
 * (PanelKnobs) — this is where they reach the screen. Blank panel
 * words keep the simple built-ins, so a fresh install with no config
 * yet (or a cleared panel field) never shows an empty first screen.
 * Lengths are already capped at decode (80/500/40).
 */
internal fun onboardingWords(
    design: AppDesignTokens,
    brandName: String,
): OnboardingWords = OnboardingWords(
    title = design.onboardingTitle.ifBlank { design.welcomeTitle }
        .ifBlank { "Welcome to $brandName" },
    text = design.onboardingText.ifBlank { design.welcomeText }
        .ifBlank { "Watch movies, shows and live TV." },
    button = design.onboardingButton.ifBlank { "Continue" },
)

/**
 * Flow mockup (Nov 2026): the first-run screen itself — a jade play mark in a
 * rounded tile, the welcome title, the tagline, the address field and
 * the jade Connect. Extracted from [SetupScreen] so the layout is testable
 * without the ViewModel: the screen keeps the state collection and the
 * arrival probe, and this renders only the content. The wiring is untouched:
 * the address field still opens only when the viewer asks for their own
 * catalog, and the shipped catalog is still probed without ever printing it.
 */
@Composable
internal fun SetupScreenContent(
    state: SetupUiState,
    onServerUrlChanged: (String) -> Unit,
    onTestConnection: () -> Unit,
    onRetryDefault: () -> Unit,
    onRevealUrlField: () -> Unit,
    onConnected: (askRegion: Boolean) -> Unit,
    onContinue: () -> Unit,
    onContinueOffline: () -> Unit = { onConnected(false) },
    modifier: Modifier = Modifier,
) {
    val words = onboardingWords(LocalAppDesign.current, Brand.name)
    Box(modifier = modifier.fillMaxSize()) {
        AuroraBackground()
    Column(
        modifier = Modifier
            .fillMaxSize()
            // Short screens / large fonts: the column scrolls instead of
            // pushing Connect and the offline exit off the bottom.
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // 2027 welcome hero: layered jade rings around the play tile —
        // cinema glow without a poster, a gradient, or a second colour.
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.07f)),
            )
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            )
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_play_filled),
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = words.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = words.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                R.drawable.ic_action_film to "Movies",
                R.drawable.ic_action_tv to "Shows",
                R.drawable.ic_tab_live_tv to "Live TV",
            ).forEach { (icon, label) ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        // The address is never printed on first sight: Connect tests the
        // shipped catalog without displaying it, and the field below opens
        // only when the viewer explicitly asks for their own catalog.
        if (state.showUrlField) {
            OutlinedTextField(
                value = state.serverUrl,
                onValueChange = onServerUrlChanged,
                label = { Text("Address") },
                placeholder = { Text("https://example.com") },
                singleLine = true,
                enabled = !state.isChecking,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
            )
        }

        state.message?.let { message ->
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                color = if (state.messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(14.dp))
        // One Connect, not a Connect plus a Test: Connect already tests —
        // the shipped catalog when the field is hidden, the typed address
        // when it is open — so a second button would test the same thing
        // under a different name.
        OutlinedButton(
            onClick = if (state.showUrlField) onTestConnection else onRetryDefault,
            enabled = !state.isChecking && (!state.showUrlField || state.serverUrl.isNotBlank()),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.isChecking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(RaddTokens.Spinner.Inline),
                    strokeWidth = RaddTokens.Spinner.StrokeInline,
                )
            } else {
                Text("Connect")
            }
        }

        Spacer(Modifier.height(12.dp))
        Button(
            shape = RaddTokens.Shape.Pill,
            onClick = onContinue,
            enabled = state.isConnected && !state.isChecking,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text(words.button, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }

        // UI-fix P0-4: never strand the user. If the shipped catalog does not
        // answer, Home still opens — saved titles and the retry there — with
        // no address to type and no dead end.
        if (!state.isConnected) {
            Spacer(Modifier.height(8.dp))
            // Offline means saved titles only: no region question now —
            // the launch gate still asks on a later launch if unanswered.
            TextButton(onClick = onContinueOffline) {
                Text("Continue without internet — saved videos only")
            }
        }

    }
    }
}
