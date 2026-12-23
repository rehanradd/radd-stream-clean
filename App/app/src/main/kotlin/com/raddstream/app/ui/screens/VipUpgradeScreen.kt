package com.raddstream.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.raddstream.app.ui.components.RaddSnackbarHost
import com.raddstream.app.ui.components.showRaddSnackbar
import com.raddstream.app.ui.theme.RaddCurrent500
import com.raddstream.app.ui.theme.RaddInk950
import com.raddstream.app.ui.theme.RaddSignalGold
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
                    "No partial refunds. Premium stays active until the expiry date, " +
                        "and no renewal reminders will be sent."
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
                .verticalScroll(rememberScrollState())
                .padding(RaddTokens.Space.Lg),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Lg),
        ) {
            VipHero()
            EntitlementCard(
                state = state,
                onCancelClick = { showCancelConfirmDialog = true },
                onResumeClick = viewModel::resumePass,
            )
            // APP-03: the rewarded offer exists only when an ad can actually play behind
            // it — a bound rewarded network AND a zone the operator published — or when a
            // pass granted earlier is still live (its countdown stays visible). With no
            // network bound there is no entry point at all: no tap may grant a pass
            // without an ad.
            if (state.rewardedAvailable || RewardedVipPass.isActive(state.rewardedVipExpiresAt)) {
                RewardedVipSection(
                    expiresAt = state.rewardedVipExpiresAt,
                    onActivatePass = viewModel::requestRewardedPass,
                )
            }
            when {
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
                    PricingSection(state = state, onSelect = viewModel::selectPlan)
                    PaymentSection(
                        state = state,
                        onCopy = { label, value ->
                            clipboard.setText(AnnotatedString(value))
                            scope.launch { snackbarHostState.showRaddSnackbar("$label copied") }
                        },
                    )
                    MethodSection(state = state, onSelect = viewModel::selectMethod)
                    val pending = state.pending
                    if (pending != null) {
                        PendingCard(
                            pending = pending,
                            currency = state.currency,
                            onCancel = viewModel::cancelPending,
                        )
                    } else {
                        VerificationSection(state = state, viewModel = viewModel)
                    }
                    Text(
                        "Payment details are published by ${Brand.name}. " +
                            "This app never sees your transfer: it sends only the reference you type " +
                            "here, for verification.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
    val earned = state.entitlement ?: return
    val until = state.vipUntilMillis
    if (!earned.vip && !earned.pending) return

    val planName = "Premium"

    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
        Surface(
            color = if (earned.vip) {
                RaddSignalGold.copy(alpha = RaddTokens.Alpha.TintMedium)
            } else {
                MaterialTheme.colorScheme.surface
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(RaddTokens.Space.Lg),
                verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(if (earned.vip) R.drawable.ic_action_check else R.drawable.ic_action_info),
                        contentDescription = null,
                        tint = if (earned.vip) RaddSignalGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Text(
                        if (earned.vip) planName else "Awaiting confirmation",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                if (earned.vip) {
                    if (until > 0L) {
                        Text(
                            validThroughLabel(until),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        "Prepaid — no auto-renew",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // Post-cancel state badge / notice
                    if (state.serverCancelled) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = RaddTokens.Alpha.NoticeSoft),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                cancelledUntilLabel(until),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Xs),
                            )
                        }
                    } else if (state.isCancelPending) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = RaddTokens.Alpha.NoticeStrong),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    "Cancellation pending",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Xs),
                                )
                            }
                            TextButton(onClick = onResumeClick) {
                                Text("Resume Pass")
                            }
                        }
                    }
                } else {
                    Text(
                        "A payment was filed and no decision has been recorded yet. " +
                            "Premium turns on here by itself once your payment is confirmed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // [Cancel Premium] outlined button below the card
        if (earned.vip && !state.isCancelled) {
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
    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10)) {
        SectionLabel("I paid through")
        Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)) {
            offered.forEach { method ->
                val selected = state.selectedMethod == method
                Surface(
                    color = if (selected) {
                        RaddSignalGold.copy(alpha = RaddTokens.Alpha.TintStrong)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = if (selected) RaddTokens.Border.Emphasis else RaddTokens.Border.Hairline,
                        color = if (selected) RaddSignalGold else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.clickable { onSelect(method) },
                ) {
                    Text(
                        method.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        // E-T6: the chip was ~40dp tall (label line + 10dp + 10dp).
                        // 14dp of vertical padding takes it to >= 48dp.
                        modifier = Modifier.padding(horizontal = RaddTokens.Space.Step14, vertical = RaddTokens.Space.Step14),
                    )
                }
            }
        }
    }
}

@Composable
private fun VipHero() {
    Surface(
        color = RaddSignalGold.copy(alpha = RaddTokens.Alpha.TintSoft),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(RaddTokens.Space.Step20),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_action_star_filled), contentDescription = null, tint = RaddSignalGold)
                Spacer(Modifier.width(RaddTokens.Space.Step10))
                Text(
                    "Go Premium",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                "Pick a plan, send the amount to one of the accounts below, then submit " +
                    "the transaction ID from your confirmation. JazzCash, EasyPaisa and Raast " +
                    "are all accepted.",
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
private fun RewardedVipSection(expiresAt: Long, onActivatePass: () -> Unit) {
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
        color = RaddSignalGold.copy(alpha = RaddTokens.Alpha.TintFaint),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(RaddTokens.Border.Hairline, RaddSignalGold.copy(alpha = RaddTokens.Alpha.Soft)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(RaddTokens.Space.Step18),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_player_play_filled), contentDescription = null, tint = RaddSignalGold)
                Spacer(Modifier.width(RaddTokens.Space.Step10))
                Text(
                    if (active) "Premium active" else "Try Premium for 4 hours",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (active) {
                Text(
                    "Expires in ${RewardedVipPass.formatRemaining(remaining)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = RaddSignalGold,
                )
                Text(
                    "This rewarded pass is stored on this device. A paid plan below keeps " +
                        "Premium after it lapses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Watch a short ad to activate a four-hour Premium on this device — " +
                        "ad-free playback and direct downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onActivatePass, modifier = Modifier.fillMaxWidth(), shape = RaddTokens.Shape.Pill) {
                    Icon(
                        painterResource(R.drawable.ic_player_play_filled),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Text("Watch ad · 4 hours Premium")
                }
            }
        }
    }
}

@Composable
internal fun PricingSection(state: VipUiState, onSelect: (VipPlan) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10)) {
        SectionLabel("Choose your plan")
        Row(horizontalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md)) {
            PlanCard(
                plan = VipPlan.MONTHLY,
                price = state.priceFor(VipPlan.MONTHLY),
                currency = state.currency,
                selected = state.selectedPlan == VipPlan.MONTHLY,
                badge = null,
                onSelect = onSelect,
                modifier = Modifier.weight(1f),
            )
            PlanCard(
                plan = VipPlan.YEARLY,
                price = state.priceFor(VipPlan.YEARLY),
                currency = state.currency,
                selected = state.selectedPlan == VipPlan.YEARLY,
                badge = yearlyBadge(state),
                onSelect = onSelect,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PlanCard(
    plan: VipPlan,
    price: Int,
    currency: String,
    selected: Boolean,
    badge: String?,
    onSelect: (VipPlan) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (selected) {
        RaddSignalGold.copy(alpha = RaddTokens.Alpha.TintStrong)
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
        modifier = modifier.clickable { onSelect(plan) },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = RaddTokens.Space.Step14, vertical = RaddTokens.Space.Lg),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Xxs),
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
                plan.period,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (price <= 0) "Not available yet" else "Total incl. taxes",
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
                        modifier = Modifier.padding(horizontal = RaddTokens.Space.Sm, vertical = RaddTokens.Space.Step3),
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
            modifier = Modifier.padding(RaddTokens.Space.Lg),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            SectionLabel("Premium is coming soon")
            Text(
                "There's no way to pay yet — payment options haven't been added. Check back later.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PaymentSection(state: VipUiState, onCopy: (label: String, value: String) -> Unit) {
    val amount = amountLabel(state.currency, state.priceFor(state.selectedPlan))
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(RaddTokens.Space.Lg),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Md),
        ) {
            SectionLabel("Send $amount to one of these accounts")
            if (!state.hasPaymentHandle) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_action_info),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Text(
                        "The operator has not published payment accounts yet, so there is " +
                            "nowhere to send a payment. Try again later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PaymentHandleRow(
                label = "JazzCash Merchant Till ID",
                value = state.jazzCashTillId,
                onCopy = onCopy,
            )
            PaymentHandleRow(
                label = "JazzCash Mobile Account",
                value = state.jazzCashMobileAccount,
                onCopy = onCopy,
            )
            PaymentHandleRow(
                label = "EasyPaisa Account",
                value = state.easyPaisaMobile,
                onCopy = onCopy,
            )
            PaymentHandleRow(
                label = "Raast Instant ID",
                value = state.raastInstantId,
                onCopy = onCopy,
            )
            Text(
                "Tap the copy icon, then paste the account into your banking app before " +
                    "sending. Check the name shown there before you confirm.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
                value.ifBlank { "Not configured yet" },
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                fontWeight = if (value.isBlank()) FontWeight.Normal else FontWeight.SemiBold,
                color = if (value.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        // Audit #47: a row with no account shows no copy icon at all — a
        // greyed-out icon next to "Not configured yet" reads as a broken
        // button, and copying an empty value would paste nothing.
        if (value.isNotBlank()) {
            IconButton(onClick = { onCopy(label, value) }) {
                Icon(
                    painterResource(R.drawable.ic_action_copy),
                    contentDescription = "Copy $label",
                    tint = RaddSignalGold,
                )
            }
        }
    }
}

@Composable
private fun VerificationSection(state: VipUiState, viewModel: VipViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10)) {
        SectionLabel("Confirm your payment")
        Text(
            "After the transfer, copy the transaction ID (TID) from the confirmation SMS and " +
                "enter it below.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.transactionId,
            onValueChange = viewModel::onTransactionIdChanged,
            label = { Text("Transaction ID (TID)") },
            placeholder = { Text("e.g. 8123498172") },
            singleLine = true,
            isError = state.tidError != null,
            supportingText = if (state.tidError != null) {
                { Text(state.tidError) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            shape = RaddTokens.Shape.Pill,
            onClick = viewModel::submitTransaction,
            enabled = state.canSubmit && state.transactionId.isNotBlank() &&
                state.selectedMethod != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(RaddTokens.Spinner.Inline),
                    strokeWidth = RaddTokens.Spinner.StrokeInline,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(RaddTokens.Space.Sm))
                Text("Sending…")
            } else {
                Text("Submit for verification")
            }
        }
        Text(
            if (!state.signedIn) {
                "This device is not signed in to an account, so a reference sent now is kept " +
                    "here and filed the moment you sign in on the Settings tab. The operator " +
                    "attaches a payment to an account, not to a phone."
            } else {
                "Your reference is being checked. Premium turns on once the " +
                    "operator confirms the payment — nothing is activated by this app."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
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
                    "This reference is held on this device only and was never " +
                        "sent to the operator. Removing it deletes it here — " +
                        "it does not cancel a transfer you already made.",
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
            modifier = Modifier.padding(RaddTokens.Space.Lg),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_action_info),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(RaddTokens.Space.Sm))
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
                    "Reference ${pending.transactionId}",
                    VipMethod.fromWire(pending.method)?.label,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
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
                "This reference couldn't be sent yet, so it is held on this device and " +
                    "sent again the next time this screen loads with a connection. Removing it " +
                    "does not cancel a transfer you have already made.",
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
            modifier = Modifier.padding(RaddTokens.Space.Lg),
            verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Step10),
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
                Spacer(Modifier.width(RaddTokens.Space.Sm))
                Text("Try again")
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = RaddTokens.Space.Xxl),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(RaddTokens.Spinner.Standard),
            strokeWidth = RaddTokens.Spinner.StrokeInline,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(RaddTokens.Space.Md))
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
    if (amount <= 0) "Not available yet" else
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
