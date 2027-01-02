package com.raddstream.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.VipPendingSubmission
import com.raddstream.app.network.models.ManualPaymentItem
import com.raddstream.app.ui.layout.ResponsiveLayout
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddInk950
import com.raddstream.app.ui.theme.RaddSignalGold
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.viewmodel.RewardedVipPass
import com.raddstream.app.viewmodel.VipPlan
import com.raddstream.app.viewmodel.VipMethod
import com.raddstream.app.viewmodel.VipUiState
import com.raddstream.app.viewmodel.VipViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The VIP upgrade flow, priced and routed entirely by the connected server.
 *
 * The screen has three honest states and never blurs them: prices/handles not loaded yet,
 * loaded (payment instructions plus the reference form), and a claim waiting on the operator.
 * Nothing here flips a premium flag locally — the reference is POSTed to the server's payment
 * ledger, which files it as `pending` at the price that server holds, and VIP arrives only when
 * a human approves that row and this device reads the entitlement back. A reference the server
 * could not be reached is the one case kept on the device, and it says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VipUpgradeScreen(
    onBackClick: () -> Unit,
    viewModel: VipViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showCancelConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        val message = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showRaddSnackbar(message)
        viewModel.clearStatus()
    }

    if (showCancelConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCancelConfirmDialog = false },
            title = { Text("Cancel Premium?") },
            text = {
                Text(
                    "No partial refund. Premium keeps working until the last date, " +
                        "and we will not send reminder messages."
                )
            },
            confirmButton = {
                Button(
                    shape = RaddTokens.Shape.Pill,
                    onClick = {
                        showCancelConfirmDialog = false
                        viewModel.cancelVipPass()
                    }
                ) {
                    Text("Confirm Cancel")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirmDialog = false }) {
                    Text("Keep Premium")
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { RaddSnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Premium") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(painterResource(R.drawable.ic_action_arrow_left), contentDescription = "Back")
                    }
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                // Phone gutter shipped; tablet centres a readable column.
                .padding(horizontal = maxOf(RaddTokens.Space.Gutter, ResponsiveLayout.readableSidePaddingDp(LocalConfiguration.current.screenWidthDp).dp), vertical = RaddTokens.Space.Md),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            val premiumGateOn = LocalAppDesign.current.premiumEnabled && !LocalAppDesign.current.premiumForAll
            if (!premiumGateOn) {
                // Gate OFF = everything free. Say so first, in jade,
                // with the guest note and a restore door. No prices,
                // no payment form, no tax words while free.
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().testTag("premium-free-state"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Premium is free now",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Everything is unlocked. No payment is needed.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!state.signedIn) {
                            Text(
                                "You are using " + Brand.name + " as a guest. " +
                                    "Free Premium still works on this phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("premium-guest-note"),
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::loadConfig,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .testTag("premium-restore-door"),
                        ) {
                            Text("I already have Premium")
                        }
                    }
                }
            } else if (!state.isVip) {
                VipHero()
            }
            if (premiumGateOn) PremiumPlanCard(state = state)
            if (premiumGateOn) EntitlementCard(
                state = state,
                onCancelClick = { showCancelConfirmDialog = true },
                onResumeClick = viewModel::resumePass,
            )
            // APP-03: the rewarded offer exists only when an ad can actually play behind
            // it — a bound rewarded network AND a zone the operator published — or when a
            // pass granted earlier is still live (its countdown stays visible). With no
            // network bound there is no entry point at all: no tap may grant a pass
            // without an ad.
            if (premiumGateOn && (state.rewardedAvailable || RewardedVipPass.isActive(state.rewardedVipExpiresAt))) {
                RewardedVipSection(
                    hours = state.rewardedVipHours,
                    expiresAt = state.rewardedVipExpiresAt,
                    onActivatePass = viewModel::requestRewardedPass,
                )
            }
            if (premiumGateOn && !state.isVip) when {
                state.isLoading -> LoadingCard()
                state.loadError != null -> LoadErrorCard(
                    message = state.loadError.orEmpty(),
                    onRetry = viewModel::loadConfig,
                )
                // Audit #8/#47: no payment account, no purchase flow. The
                // screen says so honestly instead of showing a form that
                // leads nowhere — no prices to pick, no accounts to copy,
                // no transaction ID to submit. The loading and error states
                // above are the only other branches, so this never fires
                // while the config is still being read.
                !state.hasPaymentHandle -> ComingSoonCard()
                else -> {
                    // Manual payment, in order: plan, payment way, exact
                    // amount + account to copy, pay there, then submit
                    // TID + sender number + screenshot for checking.
                    PricingSection(state = state, onSelect = viewModel::selectPlan)
                    MethodSection(state = state, onSelect = viewModel::selectMethod)
                    PaymentSection(
                        state = state,
                        onCopy = { label, value ->
                            runCatching { clipboard.setText(AnnotatedString(value)) }
                            scope.launch { snackbarHostState.showRaddSnackbar("$label copied") }
                        },
                    )
                    val pending = state.pending
                    if (pending != null) {
                        PendingCard(
                            pending = pending,
                            currency = state.currency,
                            onCancel = viewModel::cancelPending,
                        )
                    }
                    VerificationSection(state = state, viewModel = viewModel)
                    Text(
                        "Payment numbers are given by ${Brand.name}. " +
                            "This app never sees your money: it sends the payment details " +
                            "and screenshot you add here, for verification. Premium turns on " +
                            "only after we confirm the payment.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // My payments stays visible after approval too (when the
            // form above hides), so pending -> approved is seeable.
            if (premiumGateOn && state.signedIn &&
                (state.myPayments.isNotEmpty() || state.myPaymentsLoading || state.myPaymentsError != null)
            ) {
                MyPaymentsSection(state = state, onRefresh = viewModel::loadMyPayments)
            }
        }
    }
}

/** Free vs Premium, from admin remote config (defaults shipped). */
@Composable
private fun PremiumPlanCard(state: VipUiState) {
    val design = LocalAppDesign.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("premium-plan-card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Free vs Premium", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            val trialDaysLeft = state.trialDaysLeft ?: 0
            if ((state.isTrial && !state.isVip && trialDaysLeft > 0) ||
                (design.premiumTrialEnabled && design.premiumTrialDays > 0 && !state.isVip && !state.isExpired)
            ) {
                Text(
                    if (state.isTrial && !state.isVip && trialDaysLeft > 0) {
                        "Your free trial is on — $trialDaysLeft " +
                            if (trialDaysLeft == 1) "day left." else "days left."
                    } else {
                        "New users get Premium free for ${design.premiumTrialDays} " +
                            if (design.premiumTrialDays == 1) "day." else "days."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                "Free: first ${design.premiumFreeEpisodeLimit} episodes, " +
                    "up to ${design.premiumFreeQualityCap}, " +
                    "${design.premiumFreeDownloadLimit} downloads, " +
                    "My List ${design.premiumFreeMyListLimit}, " +
                    "first ${design.premiumFreeLiveTvLimit} Live TV channels.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Premium: every episode, best quality, unlimited downloads, " +
                    "unlimited My List and all Live TV channels.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!(design.premiumPriceText as String?).isNullOrBlank()) {
                Text(design.premiumPriceText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = RaddSignalGold)
            }
        }
    }
}

/**
 * What the server itself says about this account.
 *
 * Three sentences and no fourth: VIP confirmed with its expiry, a claim on file that nobody
 * has closed yet, or — when this device holds no account to attach a claim to — the one line
 * that explains why submitting here is not enough. An entitlement the app has never read is
 * not reported as "not VIP": the card simply does not raise a claim about a question nobody
 * asked. A rewarded pass is deliberately absent from this card; it lives on the device and the
 * operator's ledger has never heard of it.
 */
@Composable
private fun EntitlementCard(
    state: VipUiState,
    onCancelClick: () -> Unit,
    onResumeClick: () -> Unit,
) {
    val earned = state.entitlement
    val until = state.vipUntilMillis
    if (!state.isVip && earned?.pending != true && !state.isExpired) return

    val planName = when {
        state.isTrial && state.isVip -> "Free trial"
        // Paid expiry wins: an old trial record must not relabel
        // a paid Premium that ran out as "Trial ended".
        state.isExpired -> if (state.paidExpired) "Premium expired" else "Trial ended"
        else -> "Premium"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = if (state.isVip) {
                RaddSignalGold.copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surface
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(if (state.isVip) R.drawable.ic_action_check else R.drawable.ic_action_info),
                        contentDescription = null,
                        tint = if (state.isVip) RaddSignalGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.isVip || state.isExpired) planName else "Verifying your payment",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                if (state.isExpired) {
                    Text(
                        if (state.paidExpired) {
                            "Ended " + validThroughLabel(until).removePrefix("Valid Through ") +
                                ". Renew to unlock everything again."
                        } else {
                            "Your free trial has ended. " +
                                "Get Premium to unlock everything again."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                } else if (state.isVip) {
                    if (state.isTrial) {
                        val days = state.trialDaysLeft ?: 0
                        Text(
                            if (days == 1) "1 day left" else "$days days left",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    if (until > 0L) {
                        Text(
                            validThroughLabel(until),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    if (!state.isTrial) Text(
                        "Paid once — no auto payment",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // Post-cancel state badge / notice
                    if (state.serverCancelled && until > 0L) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                cancelledUntilLabel(until),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else if (state.isCancelPending) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    "Cancelling…",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            TextButton(onClick = onResumeClick) {
                                Text("Keep Premium")
                            }
                        }
                    }
                } else {
                    Text(
                        "We have received your payment and are verifying it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // [Cancel Premium] outlined button below the card
        if (state.isVip && !state.isTrial && !state.isCancelled) {
            OutlinedButton(
                onClick = onCancelClick,
                enabled = !state.isCancelling,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancel Premium")
            }
        }
    }
}

/**
 * Which channel the payment was actually sent through. The server validates a reference
 * against the channel it came from, so this is not cosmetics: an EasyPaisa reference filed as
 * JazzCash is refused, and only the viewer knows which app they opened.
 */
@Composable
internal fun MethodSection(state: VipUiState, onSelect: (VipMethod) -> Unit) {
    val offered = state.offeredMethods
    if (offered.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Choose payment method")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            offered.forEach { method ->
                val selected = state.selectedMethod == method
                Surface(
                    color = if (selected) {
                        RaddSignalGold.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = if (selected) RaddTokens.Border.Emphasis else RaddTokens.Border.Hairline,
                        color = if (selected) RaddSignalGold else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(method) },
                ) {
                    Text(
                        method.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        // E-T6: the chip was ~40dp tall (label line + 10dp + 10dp).
                        // 14dp of vertical padding takes it to >= 48dp.
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VipHero() {
    Surface(
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_action_star_filled), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Go Premium",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                "Pick a plan and payment method, send the exact amount to the account " +
                    "shown, then submit the payment number, sender number and screenshot " +
                    "for verification. JazzCash, EasyPaisa and Raast are all accepted.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The 4-hour VIP pass: a live countdown when one is stored, otherwise the offer.
 *
 * APP-03: this section renders only when a rewarded ad can actually play first
 * ([VipUiState.rewardedAvailable] — a bound network AND a published zone) or when a pass
 * granted earlier is still live. The button below says "Watch Ad" and means it: the tap
 * shows the ad, and the pass is granted only when the network reports a completed view.
 * The free tap is gone — Session 123 (VIP-4) had already renamed the button to say no ad
 * played, which was honest about the bug but left the gate giving itself away; no ad
 * network is bound yet, so until one is, this section does not render at all.
 *
 * The countdown is driven by a one-second ticker with a wall-clock deadline, so it
 * cannot drift while the screen sleeps and it shows the truth after a process death.
 * The pass is device-local; the paid plans below are the only thing the operator can
 * verify server-side.
 */
@Composable
private fun RewardedVipSection(hours: Int, expiresAt: Long, onActivatePass: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(expiresAt) {
        if (expiresAt <= 0L) return@LaunchedEffect
        while (expiresAt > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
        now = System.currentTimeMillis()
    }
    val remaining = RewardedVipPass.remainingMs(expiresAt, now)
    val active = remaining > 0L

    Surface(
        color = RaddSignalGold.copy(alpha = 0.10f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(RaddTokens.Border.Hairline, RaddSignalGold.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_player_play_filled), contentDescription = null, tint = RaddSignalGold)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (active) "Premium active" else "Try Premium for $hours hours",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (active) {
                Text(
                    "Ends in ${RewardedVipPass.formatRemaining(remaining)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = RaddSignalGold,
                )
                Text(
                    "This free Premium is saved on this phone. A paid plan below keeps " +
                        "Premium after it ends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Watch a short ad to get Premium on this phone, " +
                        "with no ads and downloads included.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onActivatePass, modifier = Modifier.fillMaxWidth(), shape = RaddTokens.Shape.Pill) {
                    Icon(
                        painterResource(R.drawable.ic_player_play_filled),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Watch ad · $hours hours Premium")
                }
            }
        }
    }
}

@Composable
internal fun PricingSection(state: VipUiState, onSelect: (VipPlan) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Choose your plan")
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            // IntrinsicSize.Min is the equal-height pattern:
            // Max asks every selectable card subtree for its
            // maximum intrinsic height on first paint of the
            // loaded form; Min bounds the row the same way
            // (tallest card wins) without that query.
            modifier = Modifier.height(IntrinsicSize.Min),
        ) {
            PlanCard(
                period = state.periodFor(VipPlan.MONTHLY),
                plan = VipPlan.MONTHLY,
                price = state.priceFor(VipPlan.MONTHLY),
                currency = state.currency,
                selected = state.selectedPlan == VipPlan.MONTHLY,
                badge = null,
                onSelect = onSelect,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            PlanCard(
                period = state.periodFor(VipPlan.YEARLY),
                plan = VipPlan.YEARLY,
                price = state.priceFor(VipPlan.YEARLY),
                currency = state.currency,
                selected = state.selectedPlan == VipPlan.YEARLY,
                badge = yearlyBadge(state),
                onSelect = onSelect,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun PlanCard(
    period: String,
    plan: VipPlan,
    price: Int,
    currency: String,
    selected: Boolean,
    badge: String?,
    onSelect: (VipPlan) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (selected) {
        RaddSignalGold.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(
        color = container,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (selected) RaddTokens.Border.Emphasis else RaddTokens.Border.Hairline,
            color = if (selected) RaddSignalGold else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(plan) },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                plan.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                amountLabel(currency, price),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) RaddSignalGold else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                period,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (price <= 0) "Not available" else "One payment",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (badge != null) {
                Surface(
                    color = RaddSignalGold,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = RaddInk950,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ComingSoonCard() {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel("Premium plans")
            Text(
                "Online payment is not available right now. Please check back soon.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PaymentSection(state: VipUiState, onCopy: (label: String, value: String) -> Unit) {
    val amount = amountLabel(state.currency, state.priceFor(state.selectedPlan))
    val method = state.selectedMethod?.takeIf { state.handleFor(it).isNotBlank() }
        ?: state.offeredMethods.firstOrNull()
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("manual-payment-account"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel(
                if (method == null) "Send $amount"
                else "Send exactly $amount by ${method.label}",
            )
            if (method == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_action_info),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Payment options are not available right now. " +
                            "Please try again later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                // Only the chosen way's account: paying a different
                // account than the method you submit is how a real
                // payment gets refused.
                when (method) {
                    VipMethod.JAZZCASH -> {
                        if (state.jazzCashTillId.isNotBlank()) PaymentHandleRow(
                            label = "JazzCash Till ID",
                            value = state.jazzCashTillId,
                            onCopy = onCopy,
                        )
                        if (state.jazzCashMobileAccount.isNotBlank()) PaymentHandleRow(
                            label = "JazzCash mobile account",
                            value = state.jazzCashMobileAccount,
                            onCopy = onCopy,
                        )
                    }
                    VipMethod.EASYPAISA -> PaymentHandleRow(
                        label = "EasyPaisa mobile number",
                        value = state.easyPaisaMobile,
                        onCopy = onCopy,
                    )
                    VipMethod.RAAST -> PaymentHandleRow(
                        label = "Raast ID",
                        value = state.raastInstantId,
                        onCopy = onCopy,
                    )
                }
                if (state.paymentAccountName.isNotBlank()) Text(
                    "Account name: ${state.paymentAccountName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "1. Copy the number above.\n" +
                        "2. Open ${method.label} and send exactly $amount to it. " +
                        "Check the name shown there before you confirm.\n" +
                        "3. Come back here and submit the payment number (TID), " +
                        "the number you sent from, and the payment screenshot below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    state.paymentInstructions.ifBlank {
                        "Claims expire after ${state.claimExpiryDays} days if not verified."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun PaymentHandleRow(
    label: String,
    value: String,
    onCopy: (label: String, value: String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                value.ifBlank { "Not available" },
                // Mono only for the number itself; "Not available" is words.
                style = if (value.isBlank()) MaterialTheme.typography.bodyLarge
                else MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                fontWeight = if (value.isBlank()) FontWeight.Normal else FontWeight.SemiBold,
                color = if (value.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        // Audit #47: a row with no account shows no copy icon at all — a
        // greyed-out icon next to "Not ready yet" reads as a broken
        // button, and copying an empty value would paste nothing.
        if (value.isNotBlank()) {
            IconButton(onClick = { onCopy(label, value) }) {
                Icon(
                    painterResource(R.drawable.ic_action_copy),
                    contentDescription = "Copy $label",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun VerificationSection(state: VipUiState, viewModel: VipViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    val screenshotPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        picking = true
        scope.launch {
            // A picker read failure must read as a plain error,
            // never crash Premium (v96 crash guard).
            val (picked, error) = try {
                compressManualScreenshot(context.contentResolver, uri)
            } catch (ex: Exception) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                null to "That screenshot could not be read. Pick it again."
            }
            picking = false
            if (picked != null) {
                viewModel.onScreenshotPicked(picked.displayName, picked.base64, picked.jpegBytes)
            } else {
                viewModel.onScreenshotError(
                    error ?: "That screenshot could not be read. Pick it again.",
                )
            }
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.testTag("manual-payment-form"),
    ) {
        SectionLabel("Confirm your payment")
        Text(
            "After you send the money, enter the payment number (TID) from the SMS, " +
                "the number you sent from, and add the payment screenshot.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.transactionId,
            onValueChange = viewModel::onTransactionIdChanged,
            label = { Text("Payment number (TID) from SMS") },
            placeholder = { Text("e.g. 8123498172") },
            singleLine = true,
            isError = state.tidError != null,
            supportingText = if (state.tidError != null) { { Text(state.tidError.orEmpty()) } } else null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth().testTag("manual-payment-tid"),
        )
        OutlinedTextField(
            value = state.senderNumber,
            onValueChange = viewModel::onSenderNumberChanged,
            label = { Text("Number you sent from") },
            placeholder = { Text("e.g. 03001234567") },
            singleLine = true,
            isError = state.senderNumberError != null,
            supportingText = if (state.senderNumberError != null) { { Text(state.senderNumberError.orEmpty()) } } else null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth().testTag("manual-payment-sender"),
        )
        OutlinedTextField(
            value = state.senderName,
            onValueChange = viewModel::onSenderNameChanged,
            label = { Text("Sender name (optional)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.paidAtText,
            onValueChange = viewModel::onPaidAtChanged,
            label = { Text("Paid date and time (optional)") },
            placeholder = { Text("2027-01-02 14:30 — empty means now") },
            singleLine = true,
            isError = state.paidAtError != null,
            supportingText = if (state.paidAtError != null) { { Text(state.paidAtError.orEmpty()) } } else null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { screenshotPicker.launch("image/*") },
            enabled = !picking && !state.isSubmitting,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("manual-payment-screenshot"),
        ) {
            Text(
                when {
                    picking -> "Preparing screenshot…"
                    state.screenshotName != null -> "Change screenshot"
                    else -> "Add payment screenshot"
                },
            )
        }
        if (state.screenshotName != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "${state.screenshotName} · ${screenshotSizeLabel(state.screenshotBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = viewModel::clearScreenshot) { Text("Remove") }
            }
        }
        if (state.screenshotError != null) {
            Text(
                state.screenshotError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            shape = RaddTokens.Shape.Pill,
            onClick = viewModel::submitTransaction,
            enabled = state.canSubmit && !picking && state.selectedMethod != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("manual-payment-submit"),
        ) {
            if (state.isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(RaddTokens.Spinner.Inline),
                    strokeWidth = RaddTokens.Spinner.StrokeInline,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text("Submitting…")
            } else {
                Text("Submit payment")
            }
        }
        Text(
            if (!state.signedIn) {
                "Sign in on the Settings tab first, then send. Premium is added " +
                    "to your account, not to this phone — nothing is sent while signed out."
            } else {
                "After sending, your payment shows as Pending below. Premium turns on " +
                    "once we confirm it — this app does not turn it on by itself."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun screenshotSizeLabel(bytes: Int): String = when {
    bytes <= 0 -> ""
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

/**
 * "My payments": every manual payment this account filed, with the
 * server's status in plain words. Refresh re-reads the list (and,
 * through the repository/ViewModel, entitlement after an approval).
 * Nothing here unlocks anything locally.
 */
@Composable
private fun MyPaymentsSection(state: VipUiState, onRefresh: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.testTag("manual-my-payments"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SectionLabel("My payments")
            TextButton(onClick = onRefresh, enabled = !state.myPaymentsLoading) {
                Text(if (state.myPaymentsLoading) "Checking…" else "Refresh")
            }
        }
        if (state.myPaymentsLoading && state.myPayments.isEmpty()) {
            Text(
                "Loading your payments…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.myPaymentsError != null) {
            Text(
                state.myPaymentsError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        state.myPayments.forEach { row ->
            ManualPaymentRow(row = row, currency = state.currency)
        }
    }
}

@Composable
private fun ManualPaymentRow(row: ManualPaymentItem, currency: String) {
    val (statusLabel, statusText) = when (row.statusWire) {
        "pending" -> "Pending" to "We are verifying this payment. Premium turns on once it is confirmed."
        "approved" -> "Approved" to "Payment confirmed. Premium is on for this account."
        "rejected" -> "Rejected" to "This payment was not accepted. Check the details and send again if you paid."
        "refunded" -> "Refunded" to "This payment was sent back to you."
        "expired" -> "Expired" to "This payment request is too old and was closed. Send a new one if you still want Premium."
        "" -> "Status unavailable" to "We could not load the latest status. Tap Refresh."
        else -> row.statusWire.replaceFirstChar { it.uppercase() } to
            "Tap Refresh for the latest status."
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(RaddTokens.Border.Hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    statusLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = when (row.statusWire) {
                        "approved" -> MaterialTheme.colorScheme.primary
                        "rejected", "expired" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                if (row.amountPkr > 0) Text(
                    amountLabel(currency, row.amountPkr),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(statusText, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val detail = listOfNotNull(
                VipPlan.fromWire(row.plan)?.label ?: row.plan?.takeIf { it.isNotBlank() },
                VipMethod.fromWire(row.method)?.label ?: row.method?.takeIf { it.isNotBlank() },
                row.tid?.takeIf { it.isNotBlank() }?.let { "TID $it" },
                row.submittedWire?.let { manualDateLabel(it) },
            ).joinToString(" · ")
            if (detail.isNotBlank()) Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (row.displayNote != null) Text(
                row.displayNote.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** ISO text stays readable; epoch seconds/millis become a local date; junk is dropped. */
private fun manualDateLabel(raw: String): String? {
    val text = raw.trim()
    val epoch = text.toDoubleOrNull()
    if (epoch != null && epoch > 0.0) {
        val millis = if (epoch > 1e12) epoch.toLong() else (epoch * 1000.0).toLong()
        return submittedLabel(millis)
    }
    // 2027-01-02T14:30:00+05:00 -> 2027-01-02 14:30
    val match = Regex("""^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})""").find(text)
    return if (match != null) "${match.groupValues[1]} ${match.groupValues[2]}" else null
}

@Composable
private fun PendingCard(
    pending: VipPendingSubmission,
    currency: String,
    onCancel: () -> Unit,
) {
    // ST-9 (Dec 2026): "Remove request" asks first — low stakes (the
    // reference is local-only, never sent), but a tap should still mean
    // it. Same confirm shape as the Cancel Premium dialog above.
    var showRemoveConfirm by remember { mutableStateOf(false) }
    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text("Remove this request?") },
            text = {
                Text(
                    "This payment number is saved on this phone only and was never " +
                        "sent to us. Removing it deletes it here — " +
                        "it does not cancel money you already sent.",
                )
            },
            confirmButton = {
                Button(
                    shape = RaddTokens.Shape.Pill,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        showRemoveConfirm = false
                        onCancel()
                    },
                ) {
                    Text("Yes, remove it")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemoveConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Keep it")
                }
            },
        )
    }
    val plan = VipPlan.fromStorage(pending.plan)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_action_info),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Not sent yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                "${plan.label} · ${amountLabel(currency, pending.amountPkr)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                listOfNotNull(
                    "Payment number ${pending.transactionId}",
                    VipMethod.fromWire(pending.method)?.label,
                ).joinToString(" · "),
                // A sentence, not a number — plain type (mono is numbers/time only).
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (pending.submittedAt > 0L) {
                Text(
                    "Entered ${submittedLabel(pending.submittedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "This payment number was saved on this phone only and was never sent. " +
                    "It is filled in the form above — add the sender number and screenshot, " +
                    "then submit it for verification. Removing it does not cancel money you have already sent.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { showRemoveConfirm = true }) { Text("Remove request") }
        }
    }
}

@Composable
private fun LoadErrorCard(message: String, onRetry: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Payment details could not be loaded",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onRetry) {
                Icon(painterResource(R.drawable.ic_action_refresh), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Try again")
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(RaddTokens.Spinner.Standard),
            strokeWidth = RaddTokens.Spinner.StrokeInline,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            "Loading plans and payment accounts…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

/** Formatted currency amount like "$currency N,NNN", or the words for a server that has not priced the plan; never an invented figure. */
private fun amountLabel(currency: String, amount: Int): String =
    if (amount <= 0) "Not available" else
        "$currency " + String.format(Locale.US, "%,d", amount)

/** The yearly card's savings, shown only when the server's two prices actually differ. */
private fun yearlyBadge(state: VipUiState): String? {
    // A missing price is not a cheap one: subtracting an unpublished zero from a published figure
    // would print a saving the server never offered.
    if (state.monthlyPkr <= 0 || state.yearlyPkr <= 0) return null
    val saving = state.monthlyPkr * 12 - state.yearlyPkr
    return if (saving > 0) "Save ${amountLabel(state.currency, saving)}" else null
}

private fun submittedLabel(epochMs: Long): String =
    SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(epochMs))

/** The server's expiry, printed in the viewer's own calendar. It is a deadline, not a countdown. */
private fun expiryLabel(epochMs: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(epochMs))

/** "Valid Through DD MMM YYYY" from vip_until */
private fun validThroughLabel(epochMs: Long): String =
    "Valid Through " + SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(epochMs))

private fun cancelledUntilLabel(epochMs: Long): String =
    "Cancelled — access remains active until " + SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(epochMs))
