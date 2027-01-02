package com.raddstream.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.ui.theme.LocalAdViewer
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.viewmodel.PremiumLockSheetState
import com.raddstream.app.viewmodel.premiumLockRules

/**
 * Premium lock badge + sheet (owner 22:46-22:52 PKT).
 *
 * Master switch OFF (shipped default) renders nothing anywhere:
 * badges and sheets disappear and everything is free. ON: a small
 * lock pill at the poster's own badge scale (MovieBox mobile
 * sizes, never a website banner), and a bottom sheet on a locked
 * tap with the free options first, then the existing Premium
 * route for buy/restore. The server decides entitlement; this UI
 * only paints the panel rules it was served.
 */

/** Panel lock rules from the design tokens' saved comma lists. */
fun AppDesignTokens.premiumRules(): PremiumLockPolicy.Rules = premiumLockRules()

/** Viewer premium truth for lock paint: premium or trial unlocks. */
@Composable
fun premiumViewerIsVip(): Boolean {
    val viewer = LocalAdViewer.current
    // Unknown (store has not answered yet) reads premium for ADS —
    // never show a card to a viewer who may have paid — but for a
    // premium LOCK that same default is fail-open: a cold-start
    // deep link / first tap would unlock before entitlement loads.
    // Locks fail closed until the viewer is known; trial counts as
    // entitled everywhere a lock is painted.
    return viewer.known && (viewer.isPremium || viewer.isTrial)
}

/** True when this title wears a lock badge for this viewer. */
@Composable
fun premiumTitleLocked(titleId: Int): Boolean {
    val design = LocalAppDesign.current
    if (!design.premiumEnabled || titleId <= 0) return false
    return PremiumLockPolicy.titleLocked(
        masterEnabled = true,
        isVip = premiumViewerIsVip(),
        premiumForAll = design.premiumForAll,
        rules = design.premiumRules(),
        titleId = titleId,
    )
}

/**
 * Small dark-glass lock pill, same scale as the language pill.
 * Clickable badges keep the small pill visual inside a 48dp touch
 * target; a plain badge (poster corner, whole card is the tap)
 * stays exactly pill-sized.
 */
@Composable
fun PremiumLockBadge(
    modifier: Modifier = Modifier,
    label: String = "Premium",
    onClick: (() -> Unit)? = null,
) {
    if (onClick != null) {
        Box(
            modifier = modifier
                .heightIn(min = RaddTokens.Touch.MinTarget)
                .widthIn(min = RaddTokens.Touch.MinTarget)
                .clickable(role = Role.Button) { onClick() }
                .semantics { contentDescription = "$label locked" },
            contentAlignment = Alignment.Center,
        ) {
            // The Box above is the one spoken, clickable node.
            PremiumLockPill(label = label, spoken = false)
        }
        return
    }
    PremiumLockPill(label = label, modifier = modifier)
}

@Composable
private fun PremiumLockPill(label: String, modifier: Modifier = Modifier, spoken: Boolean = true) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
            .then(
                if (spoken) {
                    Modifier.semantics { contentDescription = "$label locked" }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_action_lock),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = label,
            color = Color.White,
            fontSize = brandSp(11),
            lineHeight = brandSp(12),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/**
 * Locked-tap sheet: free options named first, then Get Premium /
 * I already have Premium (both open the existing Premium route,
 * where buy and restore live), then Not now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumLockSheet(
    state: PremiumLockSheetState,
    onDismiss: () -> Unit,
    onOpenPremium: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        ),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RaddTokens.Space.Gutter)
                .padding(bottom = RaddTokens.Space.Xl),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.spacedBy(RaddTokens.Space.Sm),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_action_lock),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(RaddTokens.Icon.Lg),
                )
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(RaddTokens.Space.Sm))
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.freeOptions.isNotEmpty()) {
                Spacer(Modifier.height(RaddTokens.Space.Md))
                // One clean line: quality bands grouped under one
                // label ("Free quality: 720p, 480p"), never
                // "720p quality, 480p quality"; other free options
                // drop their own trailing "free" under "Free now:".
                val qualityBands = state.freeOptions
                    .filter { it.endsWith(" quality") }
                    .map { it.removeSuffix(" quality") }
                val otherFree = state.freeOptions
                    .filterNot { it.endsWith(" quality") }
                    .map { it.removeSuffix(" free") }
                Text(
                    text = listOfNotNull(
                        otherFree.takeIf { it.isNotEmpty() }
                            ?.joinToString(", ", prefix = "Free now: "),
                        qualityBands.takeIf { it.isNotEmpty() }
                            ?.joinToString(", ", prefix = "Free quality: "),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(RaddTokens.Space.Lg))
            if (state.showBuy) {
                Button(
                    onClick = {
                        onDismiss()
                        onOpenPremium()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("Get Premium")
                }
            }
            if (state.showRestore) {
                Spacer(Modifier.height(RaddTokens.Space.Sm))
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenPremium()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("I already have Premium")
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text("Not now")
            }
        }
    }
}
