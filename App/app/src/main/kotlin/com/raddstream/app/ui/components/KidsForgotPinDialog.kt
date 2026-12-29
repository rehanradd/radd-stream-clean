package com.raddstream.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.raddstream.app.viewmodel.KidsLock
import com.raddstream.app.viewmodel.KidsLockViewModel
import com.raddstream.app.viewmodel.KidsPinOutcome
import com.raddstream.app.ui.theme.RaddTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Kids Lock — Forgot PIN: account-code recovery, shared by every PIN
 * gate (Settings lock, Home exit, player unlock, Settings card).
 *
 * Step 1 asks for the account code. The field is always masked (no
 * show toggle, no hint, no preview), the typed code is cleared on
 * submit/cancel, and it is handed only to
 * [KidsLockViewModel.verifyRecoveryCode], which checks it against a
 * salted-hash verifier — never displayed, never logged. Every failure
 * shows the one generic [KidsLock.RECOVERY_GENERIC_ERROR]; the shared
 * PIN/recovery throttle locks the door after five wrong guesses.
 *
 * Step 2 forces a new PIN, entered twice on the pad. Success calls
 * [onPinReset] and nothing else changes — Kids Mode, the Settings
 * lock and the player lock all stay exactly as they were, so the
 * caller returns to its locked gate for the new PIN. Cancel at any
 * step drops the recovery authorization ([KidsLockViewModel.cancelRecovery])
 * and calls [onDismiss]: backing out always returns locked. There is
 * no clear-data path here or anywhere else in the flow.
 */
@Composable
fun KidsForgotPinDialog(
    viewModel: KidsLockViewModel,
    onPinReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var step by remember { mutableStateOf(KidsRecoveryStep.CODE) }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun cancel() {
        viewModel.cancelRecovery()
        firstPin = null
        error = null
        onDismiss()
    }

    when (step) {
        KidsRecoveryStep.CODE -> {
            var code by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            // Same countdown contract as the PIN pad: read the lockout
            // once, tick locally, re-enable at zero — the ViewModel
            // still refuses inside the real (persisted) lockout.
            var remainingSeconds by remember {
                mutableStateOf((viewModel.lockoutRemainingMs() / 1_000).toInt())
            }
            LaunchedEffect(remainingSeconds) {
                if (remainingSeconds > 0) {
                    delay(1_000L)
                    remainingSeconds -= 1
                }
            }
            val lockedOut = remainingSeconds > 0
            Dialog(onDismissRequest = { code = ""; cancel() }) {
                Surface(
                    // Tablet cap (23 Dec 2026): 420dp house precedent.
                    modifier = Modifier.widthIn(max = RaddTokens.Component.DialogMaxWidth).fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = RaddTokens.Elevation.Dialog,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            "Forgot PIN?",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            "Enter your account code to set a new PIN. " +
                                "Kids Mode stays on.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.take(512) },
                            label = { Text("Account code") },
                            singleLine = true,
                            enabled = !busy && !lockedOut,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrect = false,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        error?.let { message ->
                            Text(
                                message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (lockedOut) {
                            Text(
                                "Too many wrong tries — try again in $remainingSeconds seconds.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Button(
                            onClick = {
                                if (busy || lockedOut) return@Button
                                busy = true
                                val entered = code
                                code = ""
                                scope.launch {
                                    when (viewModel.verifyRecoveryCode(entered)) {
                                        KidsPinOutcome.Success -> {
                                            error = null
                                            step = KidsRecoveryStep.NEW_FIRST
                                        }
                                        KidsPinOutcome.LockedOut -> {
                                            error = null
                                            remainingSeconds =
                                                (viewModel.lockoutRemainingMs() / 1_000).toInt()
                                                    .coerceAtLeast(1)
                                        }
                                        else -> error = KidsLock.RECOVERY_GENERIC_ERROR
                                    }
                                    busy = false
                                }
                            },
                            enabled = !busy && !lockedOut && code.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Verify code")
                        }
                        TextButton(onClick = { code = ""; cancel() }) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
        KidsRecoveryStep.NEW_FIRST, KidsRecoveryStep.NEW_CONFIRM -> {
            PinPadDialog(
                title = "Set a new PIN",
                subtitle = if (step == KidsRecoveryStep.NEW_FIRST) {
                    "Choose a new 4-digit PIN."
                } else {
                    "Enter the new PIN again."
                },
                error = error,
                lockedOutSeconds = (viewModel.lockoutRemainingMs() / 1_000).toInt(),
                onPinComplete = { pin ->
                    scope.launch {
                        if (step == KidsRecoveryStep.NEW_FIRST) {
                            firstPin = pin
                            error = null
                            step = KidsRecoveryStep.NEW_CONFIRM
                        } else {
                            when (viewModel.resetPinAfterRecovery(firstPin ?: "", pin)) {
                                KidsPinOutcome.Success -> {
                                    firstPin = null
                                    error = null
                                    onPinReset()
                                }
                                KidsPinOutcome.Mismatch -> {
                                    error = "PINs don't match — retry."
                                    firstPin = null
                                    step = KidsRecoveryStep.NEW_FIRST
                                }
                                KidsPinOutcome.InvalidFormat -> {
                                    error = "Enter four digits."
                                    firstPin = null
                                    step = KidsRecoveryStep.NEW_FIRST
                                }
                                // Authorization expired or was dropped:
                                // back to the code step with the same
                                // generic failure, never a hint.
                                else -> {
                                    error = KidsLock.RECOVERY_GENERIC_ERROR
                                    firstPin = null
                                    step = KidsRecoveryStep.CODE
                                }
                            }
                        }
                    }
                },
                onDismiss = { cancel() },
            )
        }
    }
}

private enum class KidsRecoveryStep { CODE, NEW_FIRST, NEW_CONFIRM }
