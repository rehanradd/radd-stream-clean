package com.raddstream.app.viewmodel

import android.util.Log
import com.raddstream.app.data.entitledNow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.Telemetry
import com.raddstream.app.data.VipPendingSubmission
import com.raddstream.app.network.friendlyNetworkError
import com.raddstream.app.network.models.AccountEntitlement
import com.raddstream.app.network.models.ManualPaymentItem
import com.raddstream.app.network.models.ManualPaymentRequest
import com.raddstream.app.network.models.PanelControl
import com.raddstream.app.network.models.VipRemoteAds
import com.raddstream.app.network.models.VipRemoteConfig
import com.raddstream.app.network.models.VipRemotePayments
import com.raddstream.app.network.models.VipRemotePricing
import com.raddstream.app.player.RewardedAdProvider
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.sync.DeviceTrial
import com.raddstream.app.sync.ManualPaymentFiled
import com.raddstream.app.sync.ManualPaymentsRead
import com.raddstream.app.sync.PaymentFiled
import com.raddstream.app.sync.Refusal
import com.raddstream.app.sync.SyncAccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The two plans the remote config prices. [days] is what a confirmed payment buys. */
enum class VipPlan(
    val storageName: String,
    /** The name the server's own price table sells this plan under (`payments.PLAN_DEFAULTS`). */
    val wireName: String,
    val label: String,
    val period: String,
    val days: Int,
) {
    MONTHLY("MONTHLY", "vip_monthly", "Monthly Premium", "30 days", 30),
    YEARLY("YEARLY", "vip_yearly", "Yearly Premium", "365 days", 365);

    companion object {
        /**
         * A plan name read back from storage or from the wire. Both forms have to work:
         * drafts written before this screen could talk to a server hold `MONTHLY`, and the
         * ledger's own rows hold `vip_monthly`. Unknown names answer [MONTHLY] because that is
         * what an unreadable plan costs, never because guessing a plan is acceptable.
         */
        fun fromStorage(name: String?): VipPlan {
            val key = name?.trim()?.uppercase(Locale.ROOT)
            return entries.firstOrNull {
                it.storageName == key || it.wireName == name?.trim()?.lowercase(Locale.ROOT)
            } ?: MONTHLY
        }

        /** Null for a name this build does not sell; the caller must not guess a plan. */
        fun fromWire(name: String?): VipPlan? = entries.firstOrNull { it.wireName == name }
    }
}

/**
 * The three payment channels the operator's guide names, in the order the server accepts
 * them (`payments.METHODS`). Each has its own reference shape on the server, which is why
 * the channel is part of a submission and not just a label beside one.
 */
enum class VipMethod(val wireName: String, val label: String) {
    JAZZCASH("jazzcash", "JazzCash"),
    EASYPAISA("easypaisa", "EasyPaisa"),
    RAAST("raast", "Raast");

    companion object {
        /** Null for a name this build does not sell: the caller must not guess a channel. */
        fun fromWire(name: String?): VipMethod? =
            entries.firstOrNull { it.wireName == name?.trim()?.lowercase(Locale.ROOT) }
    }
}

/**
 * The arithmetic and wording of the rewarded-ad pass. Pure functions with an explicit
 * clock, so the countdown can be unit-tested without waiting four hours.
 */
object RewardedVipPass {
    const val DEFAULT_HOURS = ServerSettingsRepository.DEFAULT_REWARDED_VIP_HOURS

    fun remainingMs(expiresAt: Long, now: Long = com.raddstream.app.data.TrustedClock.nowMs()): Long =
        (expiresAt - now).coerceAtLeast(0L)

    fun isActive(expiresAt: Long, now: Long = com.raddstream.app.data.TrustedClock.nowMs()): Boolean =
        remainingMs(expiresAt, now) > 0L

    /** `3h 59m 58s`, or `59m 58s` under an hour. Rounds up so it never shows 0s early. */
    fun formatRemaining(remainingMs: Long): String {
        val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "${hours}h ${minutes}m ${seconds}s" else "${minutes}m ${seconds}s"
    }

    /**
     * Whether this viewer may be shown a sponsor slot at all, from the two facts that can
     * silence one. Both promises are already on screen in words — the paid card says VIP is
     * what removes sponsor cards, the rewarded card says four hours ad-free — so honouring
     * either is keeping a sentence the app printed, and deciding it in two places is how one
     * of them drifts. A server capability — a higher rung behind the operator's quality gate,
     * a download marked VIP — is NOT decided here: only `vip` from the ledger can buy that,
     * and this function has no say over it.
     */
    fun isAdFree(
        serverVip: Boolean,
        rewardedExpiresAt: Long,
        now: Long = System.currentTimeMillis(),
    ): Boolean = serverVip || isActive(rewardedExpiresAt, now)
}

/**
 * The transaction reference a viewer copies out of a JazzCash / EasyPaisa / Raast
 * confirmation SMS. Validation is deliberately about SHAPE only — the app cannot know
 * whether a reference was actually paid, and pretending otherwise would be the same lie
 * as activating an account client-side.
 */
object VipTid {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 24

    /** Spaces and dashes people paste from an SMS are noise; the letters are canonical. */
    fun normalize(raw: String): String =
        raw.filter { it.isLetterOrDigit() }.uppercase(Locale.ROOT)

    fun validationError(value: String): String? = when {
        value.isEmpty() ->
            "Enter the payment number from your SMS."
        value.length < MIN_LENGTH ->
            "A payment number is at least $MIN_LENGTH letters and numbers."
        value.length > MAX_LENGTH ->
            "A payment number is at most $MAX_LENGTH letters and numbers."
        else -> null
    }

    fun isValid(value: String): Boolean = validationError(value) == null
}

data class VipUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val currency: String = "PKR",
    val monthlyPkr: Int = VipViewModel.NO_PRICE_PUBLISHED,
    val yearlyPkr: Int = VipViewModel.NO_PRICE_PUBLISHED,
    val jazzCashTillId: String = "",
    val jazzCashMobileAccount: String = "",
    val easyPaisaMobile: String = "",
    val raastInstantId: String = "",
    /** Manual payments master switch from config; false hides the section. */
    val paymentsEnabled: Boolean = true,
    /** Admin plan lengths (payments.plans, else control payment_*_days). */
    val monthlyDays: Int = 30,
    val yearlyDays: Int = 365,
    val claimExpiryDays: Int = 7,
    val paymentInstructions: String = "",
    /** Receiving account name from admin config; blank = not shown. */
    val paymentAccountName: String = "",
    val rewardedVipHours: Int = 4,
    val jazzCashEnabled: Boolean = true,
    val easyPaisaEnabled: Boolean = true,
    val raastEnabled: Boolean = true,
    val selectedPlan: VipPlan = VipPlan.MONTHLY,
    val selectedMethod: VipMethod? = null,
    val transactionId: String = "",
    val tidError: String? = null,
    /** Number the payment was sent FROM (manual checking needs it). */
    val senderNumber: String = "",
    val senderNumberError: String? = null,
    val senderName: String = "",
    /** Optional "yyyy-MM-dd HH:mm" the payment was made; blank = now. */
    val paidAtText: String = "",
    val paidAtError: String? = null,
    /** Picked screenshot label/size; the base64 itself stays in the VM. */
    val screenshotName: String? = null,
    val screenshotBytes: Int = 0,
    val screenshotError: String? = null,
    /** This account's manual payments from the server, newest as sent. */
    val myPayments: List<ManualPaymentItem> = emptyList(),
    val myPaymentsLoading: Boolean = false,
    val myPaymentsError: String? = null,
    val pending: VipPendingSubmission? = null,
    val statusMessage: String? = null,
    val rewardedVipExpiresAt: Long = 0L,
    /** The Monetag rewarded zone id the server published, blank when it published none. */
    val rewardedZoneId: String = "",
    /** True only while a real rewarded network is bound; false until an SDK is wired. */
    val rewardedProviderAvailable: Boolean = false,
    /** Whether this device holds a sync key. */
    val signedIn: Boolean = false,
    /** The server's own answer, or null while it has never been read on this device. */
    val entitlement: AccountEntitlement? = null,
    /** Trial seconds left; null = never granted, <=0 = ran out. */
    val trialSecondsLeft: Double? = null,
    /** A submission is in flight, so the button cannot be pressed into a second claim. */
    val isSubmitting: Boolean = false,
    /** Whether a VIP cancellation request is pending local confirmation from the server. */
    val isCancelPending: Boolean = false,
    /** A cancellation is in flight, so the button cannot be pressed into a second request. */
    val isCancelling: Boolean = false,
    /** Message from the last cancellation attempt. */
    val cancelMessage: String? = null,
) {
    fun priceFor(plan: VipPlan): Int =
        if (plan == VipPlan.MONTHLY) monthlyPkr else yearlyPkr

    /** Admin-set length this plan buys; never the enum's shipped days. */
    fun daysFor(plan: VipPlan): Int =
        if (plan == VipPlan.MONTHLY) monthlyDays else yearlyDays
    fun periodFor(plan: VipPlan): String = "${daysFor(plan)} days"

    /** A payment destination must exist (and be enabled) before a reference can mean anything. */
    val hasPaymentHandle: Boolean
        get() = paymentsEnabled && offeredMethods.isNotEmpty()

    /**
     * Submit is live only for a loaded screen that has somewhere to pay
     * AND a published price for the selected plan. A handle with no price
     * ("Not available yet") must not accept a TID: the claim would be
     * filed against a plan the server never priced (lane-10 audit,
     * 23 Dec 2026).
     */
    val canSubmit: Boolean
        get() = !isLoading && loadError == null && hasPaymentHandle &&
            priceFor(selectedPlan) > 0 && !isSubmitting

    fun methodEnabled(method: VipMethod): Boolean = paymentsEnabled && when (method) {
        VipMethod.JAZZCASH -> jazzCashEnabled
        VipMethod.EASYPAISA -> easyPaisaEnabled
        VipMethod.RAAST -> raastEnabled
    }

    /** The handle for one channel, blank when unpublished or disabled. */
    fun handleFor(method: VipMethod): String {
        if (!methodEnabled(method)) return ""
        return when (method) {
            VipMethod.JAZZCASH -> listOf(jazzCashTillId, jazzCashMobileAccount)
                .firstOrNull { it.isNotBlank() }.orEmpty()
            VipMethod.EASYPAISA -> easyPaisaMobile
            VipMethod.RAAST -> raastInstantId
        }
    }

    /** The channels this server can actually be paid through, in the guide's order. */
    val offeredMethods: List<VipMethod>
        get() = VipMethod.entries.filter { handleFor(it).isNotBlank() }

    /** Server-side membership only. A rewarded device pass is deliberately not VIP here. */
    val isVip: Boolean get() = entitlement.entitledNow()

    val isTrial: Boolean get() = (trialSecondsLeft ?: 0.0) > 0.0
    val trialDaysLeft: Int? get() = trialSecondsLeft?.takeIf { it > 0.0 }
        ?.let { DeviceTrial.daysRemaining(it) }
    /** Paid Premium ran out (a vipUntil in the past). */
    val paidExpired: Boolean get() =
        (entitlement?.vipUntil ?: 0.0) > 0.0 &&
            (entitlement?.vipUntil ?: 0.0) * 1000.0 <= com.raddstream.app.data.TrustedClock.nowMs()

    /** Free trial ran out; null trialSecondsLeft = never granted. */
    val trialEnded: Boolean get() =
        trialSecondsLeft != null && trialSecondsLeft <= 0.0

    /** Had Premium/trial, now ended. Cached vip=true past vipUntil counts. */
    val isExpired: Boolean get() = !isVip && (paidExpired || trialEnded)

    /** The zone the server published, if any. */
    val hasRewardedZone: Boolean get() = rewardedZoneId.isNotBlank()

    /**
     * The rewarded offer may be shown only when BOTH halves exist: a network that can
     * actually show an ad, and a zone the operator published for it. Either half missing
     * means the tap would have nothing behind it, so the section stays hidden (APP-03).
     */
    val rewardedAvailable: Boolean get() = rewardedProviderAvailable && hasRewardedZone

    /** True if the VIP pass has been cancelled either on the server or pending locally. */
    val isCancelled: Boolean
        get() = (entitlement?.vipCancelledAt != null && (entitlement.vipCancelledAt ?: 0.0) > 0.0) || isCancelPending

    /** True only when the server has acknowledged the cancellation. */
    val serverCancelled: Boolean
        get() = entitlement?.vipCancelledAt != null && (entitlement.vipCancelledAt ?: 0.0) > 0.0

    /** When [AccountEntitlement.vipUntil] is in the future; otherwise no date is shown. */
    val vipUntilMillis: Long
        get() {
            val until = entitlement?.vipUntil ?: return 0L
            return if (until > 0.0) (until * 1000.0).toLong() else 0L
        }
}

@HiltViewModel
class VipViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val settingsRepository: ServerSettingsRepository,
    private val syncAccountRepository: SyncAccountRepository,
    private val rewardedAdProvider: RewardedAdProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VipUiState())
    val uiState = _uiState.asStateFlow()

    /** Compressed screenshot base64, kept out of UI state (it is ~MBs). */
    private var screenshotBase64: String? = null

    /**
     * Crash guard (v96 Premium): every collector below runs in
     * viewModelScope, where an uncaught throw kills the whole app
     * from a screen that only wanted a stored fact (a torn
     * DataStore type, a keystore/store read failure). A failed
     * observer must leave the last painted state standing and log
     * its class only, never crash Premium. Cancellation is not a
     * failure and still propagates.
     */
    private fun logGuarded(where: String, ex: Throwable) {
        // Cancellation is control flow; a VM error is not ours to
        // swallow. Everything else (including linkage/verify
        // Errors from a release-only class) must not kill Premium.
        if (ex is CancellationException || ex is VirtualMachineError) throw ex
        Log.w("RaddConfig", "premium $where guarded: " +
            ex.javaClass.simpleName)
    }

    init {
        _uiState.update { it.copy(rewardedProviderAvailable = rewardedAdProvider.isAvailable) }
        observePending()
        observeRewardedVip()
        observeAccount()
        observeTrial()
        observePendingCancel()
        loadConfig()
    }

    private fun observePendingCancel() {
        viewModelScope.launch {
            syncAccountRepository.vipPendingCancel
                .distinctUntilChanged()
                .catch { logGuarded("pending-cancel", it) }
                .collect { pending ->
                    try {
                        _uiState.update { it.copy(isCancelPending = pending) }
                    } catch (ex: Throwable) {
                        logGuarded("pending-cancel", ex)
                    }
                }
        }
    }

    private fun observeTrial() {
        viewModelScope.launch {
            settingsRepository.trialRecordedAtMs
                .distinctUntilChanged()
                .catch { logGuarded("trial", it) }
                .collect { recordedAtMs ->
                    // .catch above only guards upstream: the
                    // trialSecondsRemaining.first() below runs in
                    // this lambda, so it needs its own guard
                    // (v97 guard missed exactly this shape).
                    try {
                        val seconds = if (recordedAtMs <= 0L) null else DeviceTrial.secondsRemaining(
                            storedSecondsRemaining = settingsRepository.trialSecondsRemaining.first(),
                            storedAtMs = recordedAtMs,
                            nowMs = com.raddstream.app.data.TrustedClock.nowMs(),
                        )
                        _uiState.update { it.copy(trialSecondsLeft = seconds) }
                    } catch (ex: Throwable) {
                        logGuarded("trial", ex)
                    }
                }
        }
    }

    private fun observePending() {
        viewModelScope.launch {
            settingsRepository.vipPendingSubmission
                .distinctUntilChanged()
                .catch { logGuarded("pending-draft", it) }
                .collect { pending ->
                    try {
                        _uiState.update { it.copy(pending = pending) }
                    } catch (ex: Throwable) {
                        logGuarded("pending-draft", ex)
                    }
                }
        }
    }

    private fun observeRewardedVip() {
        viewModelScope.launch {
            settingsRepository.rewardedVipExpiresAt
                .distinctUntilChanged()
                .catch { logGuarded("rewarded", it) }
                .collect { expiresAt ->
                    try {
                        _uiState.update { it.copy(rewardedVipExpiresAt = expiresAt) }
                    } catch (ex: Throwable) {
                        logGuarded("rewarded", ex)
                    }
                }
        }
    }

    /**
     * The account this app talks to, and what that account is entitled to. Both are pushed,
     * not polled here: [SyncAccountRepository] refreshes at launch and on its own interval,
     * so opening this screen only has to ask for a fresh read once, not own a timer.
     */
    private fun observeAccount() {
        viewModelScope.launch {
            syncAccountRepository.signedIn
                // DataStore emits on ANY preference write (the
                // entitlement mirror save included), so without
                // distinct this re-ran loadMyPayments ->
                // refreshEntitlement -> saveEntitlement -> emit
                // in a loop for as long as Premium stayed open.
                .distinctUntilChanged()
                .catch { logGuarded("signed-in", it) }
                .collect { signed ->
                    try {
                        _uiState.update { it.copy(signedIn = signed) }
                        if (signed) loadMyPayments()
                    } catch (ex: Throwable) {
                        logGuarded("signed-in", ex)
                    }
                }
        }
        viewModelScope.launch {
            // entitlement is a StateFlow: already distinct, and
            // distinctUntilChanged on it is a compile error.
            syncAccountRepository.entitlement
                .catch { logGuarded("entitlement", it) }
                .collect { earned ->
                    try {
                        _uiState.update { it.copy(entitlement = earned) }
                    } catch (ex: Throwable) {
                        logGuarded("entitlement", ex)
                    }
                }
        }
        viewModelScope.launch {
            try {
                syncAccountRepository.refreshEntitlement()
            } catch (ex: Throwable) {
                logGuarded("entitlement-refresh", ex)
            }
        }
    }

    /**
     * The rewarded-ad completion handler. Private on purpose: the ONLY caller is
     * [requestRewardedPass]'s completion callback, which runs after the network reports a
     * completed view. No screen, button or other path may call this — a tap that grants a
     * pass without an ad is the APP-03 defect, and a private function cannot be tapped.
     * The pass is stored on this device only; no server entitlement is implied, and the
     * card says so. Watching again while a pass is live extends it rather than restarting
     * the four hours.
     */
    private fun grantRewardedVip(hours: Int = RewardedVipPass.DEFAULT_HOURS) {
        val safeHours = hours.coerceIn(1, ServerSettingsRepository.MAX_REWARDED_VIP_HOURS)
        viewModelScope.launch {
            try {
            settingsRepository.grantRewardedVip(safeHours)
            // Tracking A: the ad was watched and the pass granted — one
            // rewarded completion, counted. The server grants no coins on
            // this (that needs a network postback, which Monetag has not
            // confirmed for native Android); it only counts the completion.
            Telemetry.recordRewardedCompletion()
            _uiState.update {
                it.copy(statusMessage = "$safeHours-hour Premium pass activated on this device.")
            }
            } catch (ex: Throwable) {
                logGuarded("rewarded-grant", ex)
            }
        }
    }

    /**
     * The ONLY entry point to a rewarded pass. The tap shows an ad first through the bound
     * [RewardedAdProvider]; the grant happens only in that provider's completion callback.
     * With no network bound ([NoRewardedAdProvider][com.raddstream.app.player.NoRewardedAdProvider])
     * the offer is never rendered, so this is unreachable from the UI — the guard below is
     * defence in depth for any future caller, and it answers in words rather than granting.
     * A close, a failure or no fill grants nothing: the message says the ad did not finish.
     */
    fun requestRewardedPass() {
        val state = _uiState.value
        if (!state.rewardedAvailable) {
            _uiState.update { it.copy(statusMessage = "Free Premium is not available right now.") }
            return
        }
        rewardedAdProvider.showRewarded(
            zoneId = state.rewardedZoneId,
            onRewarded = { grantRewardedVip() },
            onUnavailable = {
                _uiState.update {
                    it.copy(statusMessage = "The ad did not finish, so Free Premium did not start.")
                }
            },
        )
    }

    /** The state the screen renders, evaluated against the current wall clock. */
    fun isRewardedVipActive(now: Long = com.raddstream.app.data.TrustedClock.nowMs()): Boolean =
        RewardedVipPass.isActive(_uiState.value.rewardedVipExpiresAt, now)

    /** Fetches live prices and handles. A failure keeps the quoted defaults and offers retry. */
    fun loadConfig() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            try {
                val config = catalogRepository.getRemoteConfig()
                if (!config.success) {
                    _uiState.update {
                        it.copy(isLoading = false, loadError = "Payment details are unavailable right now.")
                    }
                    return@launch
                }
                // A degraded body is a shape guarantee, not the operator's
                // decision: its prices and payment handles are shipped
                // defaults. Showing them would quote a price the operator did
                // not set — keep the quoted defaults and say so instead.
                if (config.settingsUnavailable) {
                    _uiState.update {
                        it.copy(isLoading = false, loadError = "Payment details are unavailable right now.")
                    }
                    return@launch
                }
                _uiState.update { current -> current.withConfig(config) }
                prefillStoredDraft()
                loadMyPayments()
            } catch (cancelled: CancellationException) {
                // Never paint a load error for a cancelled load:
                // CancellationException is an Exception, so the
                // generic catch below used to turn scope/call
                // cancellation into "Could not load payment
                // details." on a screen that was still showing.
                throw cancelled
            } catch (ex: Throwable) {
                if (ex is VirtualMachineError) throw ex
                Log.w("RaddConfig", "premium config load failed: " +
                    ex.javaClass.simpleName + " " +
                    (ex.message?.take(80) ?: ""))
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = friendlyNetworkError(ex, "Could not load payment details."),
                    )
                }
            }
        }
    }

    /**
     * An old TID-only draft kept on this device cannot be filed to the
     * manual endpoint by itself: that contract also needs the sender
     * number and the payment screenshot, which a draft never held.
     * So the draft only pre-fills plan/method/TID; the viewer adds
     * the rest and submits. Nothing is auto-sent and nothing is
     * reported as filed.
     */
    private fun prefillStoredDraft() {
        val current = _uiState.value
        val draft = current.pending ?: return
        if (current.transactionId.isNotBlank()) return
        val method = VipMethod.fromWire(draft.method)
        val plan = VipPlan.fromWire(draft.plan)
        _uiState.update {
            it.copy(
                transactionId = draft.transactionId,
                selectedPlan = plan ?: it.selectedPlan,
                selectedMethod = method?.takeIf { m -> it.handleFor(m).isNotBlank() }
                    ?: it.selectedMethod,
            )
        }
    }

    /** GET /api/v2/payments/manual/mine into state; approved rows refresh entitlement in the repository. */
    fun loadMyPayments() {
        if (!_uiState.value.signedIn || _uiState.value.myPaymentsLoading) return
        _uiState.update { it.copy(myPaymentsLoading = true, myPaymentsError = null) }
        viewModelScope.launch {
            try {
                when (val read = syncAccountRepository.myManualPayments()) {
                    is ManualPaymentsRead.Loaded -> _uiState.update {
                        it.copy(myPayments = read.rows, myPaymentsLoading = false, myPaymentsError = null)
                    }
                    is ManualPaymentsRead.Refused -> _uiState.update {
                        it.copy(myPaymentsLoading = false, myPaymentsError = read.message)
                    }
                }
            } catch (ex: Throwable) {
                // currentKey()/store reads sit outside the repository's
                // own try; a throw here must read as a payments error,
                // not crash the Premium page (v96).
                logGuarded("my-payments", ex)
                _uiState.update {
                    it.copy(
                        myPaymentsLoading = false,
                        myPaymentsError = "Your payments could not be loaded. Tap Refresh.",
                    )
                }
            }
            // Approval may have landed since the last entitlement read.
            try {
                syncAccountRepository.refreshEntitlement(force = true)
            } catch (ex: Throwable) {
                logGuarded("entitlement-refresh", ex)
            }
        }
    }

    fun selectPlan(plan: VipPlan) {
        _uiState.update { it.copy(selectedPlan = plan) }
    }

    fun selectMethod(method: VipMethod) {
        _uiState.update { it.copy(selectedMethod = method, tidError = null) }
    }

    fun onTransactionIdChanged(value: String) {
        _uiState.update { it.copy(transactionId = value, tidError = null) }
    }

    fun onSenderNumberChanged(value: String) {
        _uiState.update { it.copy(senderNumber = value, senderNumberError = null) }
    }

    fun onSenderNameChanged(value: String) {
        _uiState.update { it.copy(senderName = value) }
    }

    fun onPaidAtChanged(value: String) {
        _uiState.update { it.copy(paidAtText = value, paidAtError = null) }
    }

    /** Screenshot already compressed to <=2MB JPEG by the picker helper. */
    fun onScreenshotPicked(displayName: String, base64: String, jpegBytes: Int) {
        screenshotBase64 = base64
        _uiState.update {
            it.copy(screenshotName = displayName, screenshotBytes = jpegBytes, screenshotError = null)
        }
    }

    fun onScreenshotError(message: String) {
        screenshotBase64 = null
        _uiState.update {
            it.copy(screenshotName = null, screenshotBytes = 0, screenshotError = message)
        }
    }

    fun clearScreenshot() {
        screenshotBase64 = null
        _uiState.update { it.copy(screenshotName = null, screenshotBytes = 0, screenshotError = null) }
    }

    /**
     * File the manual payment: POST /api/v2/payments/manual/submit
     * with plan, method, TID, the exact quoted amount, sender
     * number/name, paid time and the screenshot. The row comes back
     * `pending`; Premium is never unlocked here — it turns on only
     * after approval, when entitlement is re-read from the server.
     * A failure keeps every field so the viewer can fix and resend;
     * no local draft of the screenshot is kept.
     */
    fun submitTransaction() {
        val current = _uiState.value
        val tid = VipTid.normalize(current.transactionId)
        val tidError = VipTid.validationError(tid)
        val sender = current.senderNumber.filter { it.isDigit() || it == '+' }
        val senderError = when {
            sender.isBlank() -> "Enter the number you sent the money from."
            sender.count { it.isDigit() } !in 10..15 ->
                "That sender number does not look right. Enter the full mobile number."
            else -> null
        }
        val paidAt = parsePaidAt(current.paidAtText)
        val paidAtError = if (paidAt == null) {
            "Write the paid date like 2027-01-02 14:30, or leave it empty."
        } else null
        val shotError = if (screenshotBase64.isNullOrBlank()) {
            "Add the payment screenshot. We need it to verify the payment."
        } else null
        if (tidError != null || senderError != null || paidAtError != null || shotError != null) {
            _uiState.update {
                it.copy(
                    tidError = tidError,
                    senderNumberError = senderError,
                    paidAtError = paidAtError,
                    screenshotError = shotError,
                )
            }
            return
        }
        if (!current.canSubmit) return
        val method = current.selectedMethod?.takeIf { current.handleFor(it).isNotBlank() }
            ?: current.offeredMethods.firstOrNull()
        if (method == null) {
            _uiState.update { it.copy(statusMessage = "Payment options are not available right now. Please try again later.") }
            return
        }
        if (!current.signedIn) {
            _uiState.update {
                it.copy(
                    statusMessage = "Sign in on the Settings tab first, then send the payment. " +
                        "Premium is added to your account, not to this phone. " +
                        "Your details stay filled here.",
                )
            }
            return
        }
        val plan = current.selectedPlan
        val request = ManualPaymentRequest(
            plan = plan.wireName,
            method = method.wireName,
            tid = tid,
            amountPkr = current.priceFor(plan),
            senderNumber = sender,
            senderName = current.senderName.trim(),
            paidAt = paidAt!!,
            screenshotBase64 = screenshotBase64.orEmpty(),
        )
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
            val filed = syncAccountRepository.submitManualPayment(request)
            when (filed) {
                is ManualPaymentFiled.Accepted -> {
                    settingsRepository.clearVipPendingSubmission()
                    screenshotBase64 = null
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            transactionId = "",
                            tidError = null,
                            paidAtText = "",
                            paidAtError = null,
                            screenshotName = null,
                            screenshotBytes = 0,
                            screenshotError = null,
                            statusMessage = "Payment submitted. It is pending verification — " +
                                "Premium turns on by itself once we confirm it. " +
                                "See \"My payments\" below.",
                        )
                    }
                    loadMyPayments()
                }
                is ManualPaymentFiled.Refused -> _uiState.update {
                    it.copy(isSubmitting = false, statusMessage = filed.message)
                }
            }
            } catch (ex: Throwable) {
                logGuarded("submit", ex)
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        statusMessage = "That payment could not be sent. " +
                            "Check your connection and send it again.",
                    )
                }
            }
        }
    }

    /** Blank = now; "yyyy-MM-dd HH:mm" local time; null = unreadable/future. ISO-8601 out. */
    private fun parsePaidAt(raw: String): String? {
        val text = raw.trim()
        val millis = if (text.isEmpty()) {
            System.currentTimeMillis()
        } else {
            val parsed = runCatching {
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    .apply { isLenient = false }
                    .parse(text)?.time
            }.getOrNull() ?: return null
            if (parsed > System.currentTimeMillis() + 24L * 60L * 60L * 1000L) return null
            parsed
        }
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date(millis))
    }

    fun cancelPending() {
        viewModelScope.launch {
            try {
                settingsRepository.clearVipPendingSubmission()
                _uiState.update {
                    it.copy(statusMessage = "Payment request removed from this phone.")
                }
            } catch (ex: Throwable) {
                logGuarded("cancel-pending", ex)
            }
        }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    /**
     * Cancel the VIP pass self-serve.
     * Persists pending cancel in DataStore, then requests POST /api/v2/account/cancel.
     * Access remains active until vipUntil expires without auto-renew.
     */
    fun cancelVipPass(reason: String? = null) {
        val state = _uiState.value
        if (!state.isVip || state.isCancelling) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCancelling = true, cancelMessage = null) }
            try {
                val resp = syncAccountRepository.cancelVipPass(reason)
                if (resp != null) {
                    _uiState.update {
                        it.copy(
                            statusMessage = "Premium pass cancelled. It keeps working until the last date.",
                            cancelMessage = "Cancelled — it keeps working until the last date.",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            statusMessage = "Cancellation pending — it will finish when you are online.",
                            cancelMessage = "Cancellation pending",
                        )
                    }
                }
            } catch (ex: Throwable) {
                logGuarded("cancel-pass", ex)
                _uiState.update {
                    it.copy(
                        statusMessage = "Cancellation pending — it will finish when you are online.",
                        cancelMessage = "Cancellation pending",
                    )
                }
            } finally {
                _uiState.update { it.copy(isCancelling = false) }
            }
        }
    }

    /**
     * Resume VIP pass while cancellation is still pending local confirmation from the server.
     * Clears the pending-cancel in DataStore.
     */
    fun resumePass() {
        if (!_uiState.value.isCancelPending) return
        viewModelScope.launch {
            try {
                syncAccountRepository.clearPendingCancel()
                _uiState.update {
                    it.copy(
                        statusMessage = "Cancelling stopped. Premium keeps working.",
                        cancelMessage = null,
                    )
                }
            } catch (ex: Throwable) {
                logGuarded("resume-pass", ex)
            }
        }
    }

    /** Re-run the remote-config fetch after a transient failure. */
    fun retry() = loadConfig()

    companion object {
        /**
         * This client ships no price. It used to carry PKR 200 monthly and PKR 1,500 yearly as a
         * fallback for a server that published neither, which quietly made the app the authority on
         * what a membership costs — and the server had already moved on (the monthly plan is
         * PKR 250 today). A number that can only be wrong in silence is not a fallback, so the
         * absence is now what the state holds, and `amountLabel` says so out loud.
         */
        const val NO_PRICE_PUBLISHED = 0
    }
}

/**
 * The one sentence each filing attempt deserves, decided apart from the ViewModel so it can
 * be tested without a network, a Hilt graph or a device.
 *
 * [keepDraft] is the whole difference between a failure that loses a reference and one that
 * does not: an unreachable server keeps what the viewer typed, everything else does not,
 * because a draft that survives a refusal invites a resubmit of a claim the operator already
 * has in front of them.
 */
object VipSubmission {
    data class Outcome(
        val message: String,
        val keepDraft: Boolean,
        val clearField: Boolean,
        val tidError: String? = null,
    )

    fun outcome(filed: PaymentFiled): Outcome = when (filed) {
        is PaymentFiled.Accepted -> Outcome(
            message = "Payment sent. We check the payment, then Premium turns on " +
                "by itself — no reinstall and nothing to send again.",
            keepDraft = false,
            clearField = true,
        )
        is PaymentFiled.Refused -> when (filed.reason) {
            Refusal.OFFLINE, Refusal.NO_SERVER -> Outcome(
                message = "Could not connect, so the payment number is saved on this phone and " +
                    "will be sent again when you are online.",
                keepDraft = true,
                clearField = true,
            )
            Refusal.REJECTED, Refusal.WEAK_KEY -> Outcome(
                message = "That payment number was not accepted for the payment way you chose. " +
                    "Check the payment number in your SMS and send it again.",
                keepDraft = false,
                clearField = false,
                tidError = "That payment number does not look right for this payment way.",
            )
            Refusal.THROTTLED -> Outcome(
                message = "A payment number was already sent for this account a moment ago. Wait a few " +
                    "minutes before sending another.",
                keepDraft = false,
                clearField = true,
            )
            Refusal.SIGNED_OUT -> Outcome(
                message = "Sign in on the Settings tab first: we add a payment to " +
                    "your account, and this phone has no account to add it to. The payment number is " +
                    "kept here and sent once you are signed in.",
                keepDraft = true,
                clearField = true,
            )
        }
    }
}

/**
 * A payment destination as users may see it. Anything marked TEST
 * in the panel counts as unpublished, so users never see test
 * wording on the Premium screen. Every other admin-panel number
 * passes through unchanged, so payment keeps working with the
 * numbers set in the panel, exactly as entered there.
 *
 */
internal fun publishedPaymentHandle(raw: String): String {
    val value = raw.trim()
    if (value.isEmpty()) return ""
    if (value.contains("test", ignoreCase = true)) return ""
    // Clean zero placeholders (owner replaces at launch) are not a
    // payable destination: never paint, copy, or submit against them.
    val digits = value.filter { it.isDigit() }
    if (digits.isNotEmpty() && digits.toSet().size == 1 &&
        value.none { it.isLetter() }
    ) return ""
    return value
}

/**
 * Fold the wire body into state. A price of zero means the operator never set one, and nothing
 * here replaces it: the server prices the plan (`payments.submit_payment` looks the amount up and
 * refuses a body that carries one), so a number this screen invented would be a quote nobody
 * authorized. An unpublished price renders as the words "Not published by the server", not as a
 * figure.
 */
@Suppress("UNNECESSARY_SAFE_CALL")
private fun VipUiState.withConfig(config: VipRemoteConfig): VipUiState {
    // Gson can null any block; sanitized() normally runs first, but
    // Premium must paint the honest unavailable state, never NPE,
    // if an unsanitized body ever reaches here (v96 crash guard).
    val payments = config.payments?.sanitized() ?: VipRemotePayments()
    val vip = config.vip ?: VipRemotePricing()
    val control = config.control ?: PanelControl()
    val ads = config.ads ?: VipRemoteAds()
    val folded = copy(
        isLoading = false,
        loadError = null,
        currency = config.currency?.trim()?.ifBlank { "PKR" } ?: "PKR",
        monthlyPkr = vip.monthlyPkr.takeIf { it > 0 } ?: VipViewModel.NO_PRICE_PUBLISHED,
        yearlyPkr = vip.yearlyPkr.takeIf { it > 0 } ?: VipViewModel.NO_PRICE_PUBLISHED,
        jazzCashTillId = publishedPaymentHandle(payments.jazzcash.tillId),
        jazzCashMobileAccount = publishedPaymentHandle(payments.jazzcash.mobileAccount),
        easyPaisaMobile = publishedPaymentHandle(payments.easypaisa.mobileNumber),
        raastInstantId = publishedPaymentHandle(payments.raast.instantId),
        // Admin payment controls: payments{} block wins; control{}
        // payment_* keys are the truth while handles are placeholders
        // (plans/methods omitted then). Explicit off anywhere = off.
        paymentsEnabled = payments.enabled != false &&
            (control.paymentEnabled ?: 1) != 0,
        jazzCashEnabled = payments.jazzcash.enabled != false &&
            (control.paymentJazzcashEnabled ?: 1) != 0 &&
            (payments.methods.isEmpty() ||
                "jazzcash" in payments.methods),
        easyPaisaEnabled = payments.easypaisa.enabled != false &&
            (control.paymentEasypaisaEnabled ?: 1) != 0 &&
            (payments.methods.isEmpty() ||
                "easypaisa" in payments.methods),
        raastEnabled = payments.raast.enabled != false &&
            (control.paymentRaastEnabled ?: 1) != 0 &&
            (payments.methods.isEmpty() ||
                "raast" in payments.methods),
        monthlyDays = (payments.plans
            .firstOrNull { it.plan == "vip_monthly" }?.days
            ?: control.paymentMonthlyDays ?: 30).coerceIn(1, 3650),
        yearlyDays = (payments.plans
            .firstOrNull { it.plan == "vip_yearly" }?.days
            ?: control.paymentYearlyDays ?: 365).coerceIn(1, 3650),
        claimExpiryDays = (payments.claimExpiryDays
            ?: control.paymentClaimExpiryDays ?: 7).coerceIn(1, 90),
        paymentInstructions = payments.instructions.trim(),
        paymentAccountName = payments.accountName.trim()
            .ifBlank { control.paymentAccountName?.trim().orEmpty() },
        rewardedVipHours = (control.rewardedVipHours ?: 4)
            .coerceIn(1, 72),
        rewardedZoneId = ads.monetagRewardedZoneId?.trim().orEmpty(),
    )
    // A channel the viewer already picked stays picked; otherwise the first one the
    // operator actually published is chosen, so a submission never names a channel that
    // has no account behind it.
    val stillOffered = selectedMethod?.takeIf { folded.handleFor(it).isNotBlank() }
    return folded.copy(selectedMethod = stillOffered ?: folded.offeredMethods.firstOrNull())
}
