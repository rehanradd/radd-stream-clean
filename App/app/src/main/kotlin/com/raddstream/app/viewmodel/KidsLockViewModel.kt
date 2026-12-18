package com.raddstream.app.viewmodel

import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.ServerSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * MX idea #7 — Kids Lock: the one place that owns the PIN.
 *
 * Settings, the Home banner and the player all ask this ViewModel —
 * never the repository directly — so the attempt throttle lives in
 * exactly one place and a wrong PIN in one screen counts against the
 * pad everywhere. The flows are the repository's own (collected with
 * `collectAsState` by the screens, the way MainActivity collects every
 * other settings flow); the functions are suspending so a screen calls
 * them from its own coroutine scope and a test calls them from
 * `runTest` with no dispatcher to fake.
 *
 * The throttle is shared by PIN guesses and recovery-code guesses and
 * persisted in the repository: five wrong guesses lock both doors for
 * 30 seconds ([KidsLock.LOCKOUT_MS]), and a process death or reboot
 * does not reset it. [lockoutRemainingMs] is the live answer for the
 * pad's "try again in …" line; every guess re-reads the persisted
 * throttle before it is judged, so the mirror below can lag the store
 * without ever opening the pad early.
 *
 * Forgot PIN: [verifyRecoveryCode] checks the account code against
 * its salted-hash verifier (the code is never displayed or logged and
 * every failure — wrong, malformed, no account, no verifier — is the
 * one generic [KidsPinOutcome.WrongRecoveryCode]). A verified code
 * only authorizes [resetPinAfterRecovery] for
 * [KidsLock.RECOVERY_AUTHORIZATION_MS], in memory only, single use:
 * the new PIN is set twice, Kids Mode stays exactly as it was, and
 * the caller returns to the locked gate to enter the new PIN.
 * [cancelRecovery] (or any successful PIN action) drops the
 * authorization, so backing out always returns locked.
 */
@HiltViewModel
class KidsLockViewModel @Inject constructor(
    private val settingsRepository: ServerSettingsRepository,
) : androidx.lifecycle.ViewModel() {

    /** True once a PIN exists — the setup flow's "already set up" answer. */
    val pinSet: Flow<Boolean> = settingsRepository.kidsLockPinSet

    /** Whether Kids Mode is on right now. */
    val modeActive: Flow<Boolean> = settingsRepository.kidsModeActive

    /** True when account-code recovery is ready (a verifier exists). */
    val recoverySet: Flow<Boolean> = settingsRepository.kidsRecoverySet

    private var failedAttempts = 0
    private var lastFailedAtMs: Long? = null

    /** Epoch ms until which a verified recovery code may set a new PIN. */
    private var recoveryAuthorizedUntilMs: Long? = null

    init {
        // Backfill/refresh the recovery verifier for installs that set
        // a PIN (or signed in) before recovery existed, and load the
        // persisted throttle so the pad's countdown is right on the
        // first frame. Best-effort: a store that cannot answer leaves
        // recovery generic-failing and the pad judged per guess below.
        viewModelScope.launch {
            runCatching { settingsRepository.refreshKidsRecoveryVerifier() }
            runCatching { syncThrottleFromStore() }
        }
    }

    /** Milliseconds left on a lockout, or 0 when the pad is open. */
    fun lockoutRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        KidsLock.lockoutRemainingMs(failedAttempts, lastFailedAtMs, nowMs)

    private suspend fun syncThrottleFromStore() {
        val (attempts, lastFailed) = settingsRepository.kidsAuthThrottle()
        failedAttempts = attempts
        lastFailedAtMs = lastFailed
    }

    private suspend fun noteFailure(nowMs: Long) {
        val (attempts, lastFailed) = settingsRepository.recordKidsAuthFailure(nowMs)
        failedAttempts = attempts
        lastFailedAtMs = lastFailed
    }

    private suspend fun noteSuccess() {
        failedAttempts = 0
        lastFailedAtMs = null
        settingsRepository.clearKidsAuthFailures()
    }

    /** True (after re-reading the store) while guesses must be refused. */
    private suspend fun lockedOut(nowMs: Long): Boolean {
        syncThrottleFromStore()
        return KidsLock.isPinLockedOut(failedAttempts, lastFailedAtMs, nowMs)
    }

    /**
     * One guess against the stored PIN, with the throttle in front of
     * it. A success clears the attempt count; a failure counts, and the
     * fifth failure locks the pad for [KidsLock.LOCKOUT_MS].
     */
    suspend fun verifyPin(pin: String): KidsPinOutcome {
        val now = System.currentTimeMillis()
        if (lockedOut(now)) return KidsPinOutcome.LockedOut
        if (!KidsLock.isValidPinFormat(pin)) return KidsPinOutcome.InvalidFormat
        return if (settingsRepository.verifyKidsPin(pin)) {
            recoveryAuthorizedUntilMs = null
            noteSuccess()
            KidsPinOutcome.Success
        } else {
            noteFailure(now)
            KidsPinOutcome.WrongPin
        }
    }

    /**
     * One guess at the account/recovery code, under the same throttle
     * as the PIN. Success does not unlock anything: it only opens the
     * short in-memory window in which [resetPinAfterRecovery] may set
     * a new PIN. Every failure is the same generic outcome and counts
     * toward the lockout — malformed and no-verifier included, so the
     * gate is never an oracle for whether an account exists.
     */
    suspend fun verifyRecoveryCode(code: String): KidsPinOutcome {
        val now = System.currentTimeMillis()
        if (lockedOut(now)) return KidsPinOutcome.LockedOut
        return if (settingsRepository.verifyKidsRecoveryCode(code)) {
            recoveryAuthorizedUntilMs = now + KidsLock.RECOVERY_AUTHORIZATION_MS
            noteSuccess()
            KidsPinOutcome.Success
        } else {
            recoveryAuthorizedUntilMs = null
            noteFailure(now)
            KidsPinOutcome.WrongRecoveryCode
        }
    }

    /** True while a verified recovery code may still set a new PIN. */
    fun recoveryAuthorized(nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = recoveryAuthorizedUntilMs ?: return false
        return nowMs < until
    }

    /** Backing out of recovery: the authorization dies, the gate stays locked. */
    fun cancelRecovery() {
        recoveryAuthorizedUntilMs = null
    }

    /**
     * Set the new PIN after a verified recovery code — twice, exactly
     * like setup. Without a live authorization this is the generic
     * recovery failure, never a hint about which step was skipped.
     * A mismatch keeps the window open for another try; success
     * consumes it. Kids Mode is untouched either way: the parent
     * returns to the locked gate and enters the new PIN there.
     */
    suspend fun resetPinAfterRecovery(pin: String, confirm: String): KidsPinOutcome {
        if (!recoveryAuthorized()) {
            recoveryAuthorizedUntilMs = null
            return KidsPinOutcome.WrongRecoveryCode
        }
        if (!KidsLock.isValidPinFormat(pin) || !KidsLock.isValidPinFormat(confirm)) {
            return KidsPinOutcome.InvalidFormat
        }
        if (pin != confirm) return KidsPinOutcome.Mismatch
        settingsRepository.saveKidsLockPin(pin)
        recoveryAuthorizedUntilMs = null
        noteSuccess()
        return KidsPinOutcome.Success
    }

    /**
     * Set the first PIN (or replace one after [changePin] proved the
     * old one). Both entries must be four digits and must agree.
     */
    suspend fun setupPin(pin: String, confirm: String): KidsPinOutcome {
        if (!KidsLock.isValidPinFormat(pin) || !KidsLock.isValidPinFormat(confirm)) {
            return KidsPinOutcome.InvalidFormat
        }
        if (pin != confirm) return KidsPinOutcome.Mismatch
        settingsRepository.saveKidsLockPin(pin)
        recoveryAuthorizedUntilMs = null
        noteSuccess()
        return KidsPinOutcome.Success
    }

    /** Enter Kids Mode: the PIN, then the mode flips on. */
    suspend fun enterKidsMode(pin: String): KidsPinOutcome {
        return when (val checked = verifyPin(pin)) {
            KidsPinOutcome.Success -> {
                settingsRepository.setKidsModeActive(true)
                KidsPinOutcome.Success
            }
            else -> checked
        }
    }

    /** Exit Kids Mode: the PIN, then the mode flips off. */
    suspend fun exitKidsMode(pin: String): KidsPinOutcome {
        return when (val checked = verifyPin(pin)) {
            KidsPinOutcome.Success -> {
                settingsRepository.setKidsModeActive(false)
                KidsPinOutcome.Success
            }
            else -> checked
        }
    }

    /** Change the PIN: prove the old one, then set the new one twice. */
    suspend fun changePin(current: String, next: String, confirm: String): KidsPinOutcome {
        return when (val checked = verifyPin(current)) {
            KidsPinOutcome.Success -> setupPin(next, confirm)
            else -> checked
        }
    }

    /** Remove Kids Lock entirely: the PIN, then PIN + mode are gone. */
    suspend fun removeKidsLock(pin: String): KidsPinOutcome {
        return when (val checked = verifyPin(pin)) {
            KidsPinOutcome.Success -> {
                settingsRepository.clearKidsLockPin()
                recoveryAuthorizedUntilMs = null
                KidsPinOutcome.Success
            }
            else -> checked
        }
    }
}

/** What one PIN interaction decided. The screens render each one. */
sealed interface KidsPinOutcome {
    /** The PIN was right (and the mode, if one was asked for, flipped). */
    data object Success : KidsPinOutcome

    /** The PIN was wrong. */
    data object WrongPin : KidsPinOutcome

    /**
     * The recovery code could not be verified. Deliberately generic:
     * wrong code, malformed code, no account and no verifier all land
     * here, and the UI shows [KidsLock.RECOVERY_GENERIC_ERROR] for each.
     */
    data object WrongRecoveryCode : KidsPinOutcome

    /** Not four digits — never sent to the store. */
    data object InvalidFormat : KidsPinOutcome

    /** Setup's two entries disagreed. */
    data object Mismatch : KidsPinOutcome

    /** Five wrong guesses: the pad refuses for [KidsLock.LOCKOUT_MS]. */
    data object LockedOut : KidsPinOutcome
}
