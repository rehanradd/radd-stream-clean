package com.raddstream.app.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.ui.components.CenteredMockupDialog

/**
 * The first-run question Tracking A asks before it counts anything.
 *
 * Session 123 (D-1): it used to arrive as a 10-line paragraph in a dialog
 * over a black void — the first impression of the product was a terms page.
 * It is now the mockup's centred card: one promise line, two answers, and
 * the skip below them. What it promises is the same as ever: totals only
 * (how many plays, how often playback fails) plus anonymous crash
 * reports (error stack only, gated on this same answer),
 * never a name, a number, a location, a title, or a search, and no
 * per-person record anywhere. Both answers are real choices: "Allow"
 * turns the counters on, "Don't allow" leaves the app exactly as it was —
 * nothing is counted, nothing is sent, and nothing about the app changes.
 * The choice can be changed later in Settings. B5: there is also a visible
 * "Skip" — first open must reach the catalog in one tap, not wait
 * on a question. Skipping answers nothing and counts nothing. Frame-audit
 * O1 (29 Nov 2026): a skip is recorded with its time, so the sheet does
 * NOT ask again on the next launch or warm start — at most once more,
 * three days later. Dismissing the dialog is the same skip.
 *
 * The operator has not written analytics wording yet, the way he has not
 * written the disclaimer text either — this is this app's own plain-English
 * draft.
 */
@Composable
internal fun AnalyticsConsentDialog(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onSkip: () -> Unit = {},
) {
    // One exit only, whichever tap wins (same latch as Disclaimer and
    // Region Done): Allow and Don't allow stay on screen until the
    // saved answer lands, so a double Allow, Allow-then-Don't allow,
    // or Don't allow-then-Allow used to race two saves and the last
    // one to land won, not the first tap. Tap-then-Back (Back and
    // tapping outside are the Skip exit) could also save a skip on
    // top of an answer, and Skip-then-tap could answer after
    // skipping. The first tap leaves; every later tap is ignored.
    var exitFired by remember { mutableStateOf(false) }
    fun leaveOnce(action: () -> Unit) {
        if (exitFired) return
        exitFired = true
        action()
    }
    CenteredMockupDialog(
        onDismissRequest = { leaveOnce(onSkip) },
        icon = ImageVector.vectorResource(R.drawable.ic_action_bar_chart),
        // The name comes from Brand, never a literal — the drift test
        // scans raw file text, comments included, so even a quoted
        // brand name in a comment trips it. The short name is the
        // sentence-case one.
        title = Brand.copy(
            "analytics_consent_title",
            "Help improve {name}",
            "name" to Brand.shortName,
        ),
        primaryLabel = "Allow",
        onPrimary = { leaveOnce(onAccept) },
        secondaryLabel = "Don't allow",
        onSecondary = { leaveOnce(onDecline) },
        belowActions = {
            // B5: the visible Skip — one tap reaches the catalog.
            // One word, same as Region: Don't allow is the lasting
            // answer, Skip only puts the question off.
            // Frame-audit O1: the skip is recorded with its time, so the
            // question waits at least three days before asking once more
            // — never on the next launch. A skip is not an answer:
            // nothing is counted.
            TextButton(
                onClick = { leaveOnce(onSkip) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Skip")
            }
        },
    ) {
        Text(
            "We count plays and problems and send crash reports to fix broken videos and crashes. No name, no account. We count which video and quality played, so bad videos get fixed.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
