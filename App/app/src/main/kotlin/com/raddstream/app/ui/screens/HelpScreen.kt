package com.raddstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.components.RaddDialogTitle
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.HelpViewModel

/**
 * One short Help screen: four rows, each of which goes somewhere.
 *
 * Stitch sub-screens mockup (Nov 2026): "Frequently asked questions",
 * "Report a problem", "Contact us", "About" — each a card with
 * an icon and a chevron, no bottom nav. The answers to the questions are the
 * four short sections this screen always carried (Watch, Download, VIP,
 * Need more help?), so tapping the first row opens them in place
 * instead of inventing new words. A problem report goes through the same
 * contact sink the Detail screen's broken-stream report uses; Contact opens
 * the contact card in Settings, as this screen's own note always said; About
 * shows the same About text and version Settings shows.
 *
 * Most sentences are facts the app already proves elsewhere — the direct
 * downloads — so they never have to be re-checked. The two that depend on
 * the server — the free quality cap and the VIP prices — are read from it
 * when the screen opens, so they stay true when the operator flips the
 * gate or republishes prices. (Settings review, Nov 2026, D1/D8: the old
 * KDoc declared the cap and the prices static, which is exactly what let
 * them rot — the free 720p cap was still printed after the gate went OFF.)
 * The one thing it cannot answer itself is a person's own problem, so the
 * last section sends them to the contact card in Settings rather than
 * inventing an address.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onBackClick: () -> Unit,
    onContactClick: () -> Unit = {},
    viewModel: HelpViewModel = hiltViewModel(),
) {
    val reportState by viewModel.reportState.collectAsState()
    val helpState by viewModel.uiState.collectAsState()
    var faqExpanded by rememberSaveable { mutableStateOf(false) }
    var showReportDialog by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Help") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
                    }
                },
            )
        },
    ) { contentPadding ->
        HelpContent(
            faqExpanded = faqExpanded,
            onFaqToggle = { faqExpanded = !faqExpanded },
            onReportClick = { showReportDialog = true },
            onContactClick = onContactClick,
            onAboutClick = { showAboutDialog = true },
            reportMessage = reportState.message,
            reportMessageIsError = reportState.messageIsError,
            gateOn = helpState.gateOn,
            monthlyPkr = helpState.monthlyPkr,
            yearlyPkr = helpState.yearlyPkr,
            adminFaq = helpState.faq,
            whatsappUrl = helpState.whatsappUrl,
            telegramUrl = helpState.telegramUrl,
            supportSlaText = helpState.supportSlaText,
            modifier = Modifier.padding(contentPadding),
        )
    }

    if (showReportDialog) {
        var reportSubmitted by rememberSaveable { mutableStateOf(false) }
        var sawSubmitting by rememberSaveable { mutableStateOf(false) }
        // Context: keep the sheet up while sending; close when it settles
        // so success/failure below is the answer, not the tap. The latch
        // stops closing in the tap→isSubmitting gap.
        LaunchedEffect(reportState.isSubmitting, reportSubmitted) {
            if (reportState.isSubmitting) sawSubmitting = true
            else if (reportSubmitted && sawSubmitting) {
                showReportDialog = false
                reportSubmitted = false
                sawSubmitting = false
            }
        }
        ReportBrokenStreamDialog(
            isSubmitting = reportState.isSubmitting,
            onSubmit = { note ->
                reportSubmitted = true
                viewModel.submitReport(note)
            },
            onDismiss = { showReportDialog = false },
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = {
                RaddDialogTitle(
                    Brand.copy("settings_about_heading", "About ${Brand.name}"),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
                    Text(
                        Brand.copy(
                            "settings_about_body",
                            "Movies, shows and live TV, all in one place.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        aboutVersionLine(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAboutDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Close")
                }
            },
        )
    }
}

/**
 * The four rows without their ViewModel, so a test can drive them with plain
 * callbacks: FAQ expands in place, the rest report back to the caller.
 * [gateOn] is the operator's quality gate — gate ON caps free viewers at
 * 720p, gate OFF plays everything up to 4K free. [monthlyPkr]/[yearlyPkr]
 * are the panel's published VIP prices (0 = not published, and the FAQ
 * drops the numbers rather than printing a zero). Defaults are the cold
 * build that has not heard from the panel yet: gate OFF, no prices.
 */
@Composable
internal fun HelpContent(
    faqExpanded: Boolean,
    onFaqToggle: () -> Unit,
    onReportClick: () -> Unit,
    onContactClick: () -> Unit,
    onAboutClick: () -> Unit,
    reportMessage: String?,
    reportMessageIsError: Boolean,
    gateOn: Boolean = false,
    monthlyPkr: Int = 0,
    yearlyPkr: Int = 0,
    adminFaq: List<Pair<String, String>> = emptyList(),
    whatsappUrl: String = "",
    telegramUrl: String = "",
    supportSlaText: String = "",
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // Phone gutter shipped; tablet centres a readable column.
            .padding(
                start = maxOf(RaddTokens.Space.Gutter, ResponsiveLayout.readableSidePaddingDp(LocalConfiguration.current.screenWidthDp).dp),
                end = maxOf(RaddTokens.Space.Gutter, ResponsiveLayout.readableSidePaddingDp(LocalConfiguration.current.screenWidthDp).dp),
                top = RaddTokens.Space.Gutter,
                bottom = RaddTokens.Space.Gutter,
            ),
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
    ) {
        // Feedback first: with FAQ expanded the old bottom slot was below
        // the fold, so a sent/failed report looked like nothing happened.
        reportMessage?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (reportMessageIsError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        HelpRow(
            icon = ImageVector.vectorResource(R.drawable.ic_action_help_outline),
            label = "Common questions",
            onClick = onFaqToggle,
            expanded = faqExpanded,
            testTag = "help_row_faq",
        ) {
            // The answers are the four sections this screen always
            // carried — shown in place, under the row that asked for them.
            // Settings review (Nov 2026, D1/D8): Watch and VIP are the two
            // answers that depend on the server, so they are built from the
            // state the ViewModel read at open — never hardcoded.
            val watchBody = if (gateOn) {
                "Tap a movie or show, then Play. Free plays up to the free quality limit; higher quality needs Premium. " +
                    "It starts again where you stopped. Find it in Continue watching on Home."
            } else {
                "Tap a movie or show, then Play. Every quality and every download is free right now — no Premium needed. " +
                    "It starts again where you stopped. Find it in Continue watching on Home."
            }
            val vipBody = buildString {
                val priceParts = listOfNotNull(
                    monthlyPkr.takeIf { it > 0 }?.let { "PKR ${"%,d".format(it)} a month" },
                    yearlyPkr.takeIf { it > 0 }?.let { "PKR ${"%,d".format(it)} a year" },
                )
                if (priceParts.isNotEmpty()) {
                    append("Premium is ${priceParts.joinToString(" or ")}. Pay by JazzCash, EasyPaisa or Raast. ")
                } else {
                    append("Premium is paid every month or every year. Pay by JazzCash, EasyPaisa or Raast. ")
                }
                append("Open Premium to see prices and how to pay.")
            }
            HelpSection(
                title = "Watch",
                body = watchBody,
            )
            HelpSection(
                title = "Download",
                body = "Tap Download to save it on this phone. " +
                    "Watch it later without internet.",
            )
            if (gateOn) {
                HelpSection(
                    title = "Premium",
                    body = vipBody,
                )
            }
            HelpSection(
                title = "Need more help?",
                // Settings review (Nov 2026, D2): the in-app contact form
                // is gone — Settings' Contact card opens the email dialog —
                // so the directions name the real path, not a removed door.
                body = "Tap Write to us in Settings. Your email app will open. " +
                    "To ask us to remove a movie or show, write to us the same way." +
                    if (supportSlaText.isNotBlank()) " $supportSlaText" else "",
            )
            // Admin FAQ editor (support.faq): operator rows after the
            // built-in sections; empty list paints nothing new.
            adminFaq.forEach { (q, a) -> HelpSection(title = q, body = a) }
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
            if (whatsappUrl.isNotBlank()) Text(
                "WhatsApp support",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.heightIn(min = 48.dp).clickable(
                    role = Role.Button, onClickLabel = "Open WhatsApp support",
                ) { runCatching { uriHandler.openUri(whatsappUrl) } },
            )
            if (telegramUrl.isNotBlank()) Text(
                "Telegram support",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.heightIn(min = 48.dp).clickable(
                    role = Role.Button, onClickLabel = "Open Telegram support",
                ) { runCatching { uriHandler.openUri(telegramUrl) } },
            )
        }
        // Topic tiles: the three doors as one tile row (same
        // callbacks/tags), FAQ above stays a row because it
        // expands its answers in place.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            HelpTopicTile(
                icon = ImageVector.vectorResource(R.drawable.ic_action_error_outline),
                label = "Report a problem",
                onClick = onReportClick,
                testTag = "help_row_report",
                modifier = Modifier.weight(1f),
            )
            HelpTopicTile(
                icon = ImageVector.vectorResource(R.drawable.ic_action_contact_support),
                label = "Contact us",
                onClick = onContactClick,
                testTag = "help_row_contact",
                modifier = Modifier.weight(1f),
            )
            HelpTopicTile(
                icon = ImageVector.vectorResource(R.drawable.ic_action_info),
                label = Brand.copy("settings_about_heading", "About ${Brand.name}"),
                onClick = onAboutClick,
                testTag = "help_row_about",
                modifier = Modifier.weight(1f),
            )
        }

    }
}

/**
 * One row: an icon tile, a label and a chevron. [expanded] is null for a row
 * that navigates; the FAQ row passes its open state and the chevron points
 * down while its answers are showing. [content], when given, renders under
 * the row inside the same card.
 */
@Composable
private fun HelpRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    expanded: Boolean? = null,
    content: @Composable (() -> Unit)? = null,
) {
    Surface(
        // Designer Help: standalone row card, Card family (16dp exact).
        shape = RaddTokens.Shape.Card,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = RaddTokens.Component.ProfileHubRowMinHeight)
                    // Same Card owner as the Surface above: ripple clip
                    // and card corner can never drift apart.
                    .clip(RaddTokens.Shape.Card)
                    .clickable(role = Role.Button, onClickLabel = label) { onClick() }
                    .semantics {
                        if (expanded != null) stateDescription =
                            if (expanded) "Expanded" else "Collapsed"
                    }
                    .testTag(testTag)
                    .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(RaddTokens.Component.ProfileHubTileSize)
                        // Icon tile: Input family, the 12dp tier (exact).
                        .clip(RaddTokens.Shape.Input)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(RaddTokens.Component.ProfileHubIconSize),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = RaddTokens.Space.Md),
                )
                Icon(
                    painter = painterResource(if (expanded == true) R.drawable.ic_action_keyboard_arrow_down
                    else R.drawable.ic_action_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(RaddTokens.Icon.Lg),
                )
            }
            if (expanded == true && content != null) {
                HorizontalDivider(
                    thickness = RaddTokens.Divider.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = RaddTokens.Space.Lg),
                )
                Column(
                    modifier = Modifier.padding(RaddTokens.Space.Lg),
                    verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step20),
                ) {
                    content()
                }
            }
        }
    }
}

/** One help topic tile: icon tile + label, whole tile tappable. */
@Composable
private fun HelpTopicTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RaddTokens.Shape.Card,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .heightIn(min = 88.dp) // token-exempt: topic tile, grows at large font
            .clip(RaddTokens.Shape.Card)
            .clickable(role = Role.Button, onClickLabel = label) { onClick() }
            .testTag(testTag)
            .semantics { contentDescription = label },
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = RaddTokens.Space.Sm,
                vertical = RaddTokens.Space.Md,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            Box(
                modifier = Modifier
                    .size(RaddTokens.Component.ProfileHubTileSize)
                    .clip(RaddTokens.Shape.Input)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(RaddTokens.Component.ProfileHubIconSize),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

/** One headed paragraph: a title, then the plain answer under it. */
@Composable
private fun HelpSection(
    title: String,
    body: String,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
