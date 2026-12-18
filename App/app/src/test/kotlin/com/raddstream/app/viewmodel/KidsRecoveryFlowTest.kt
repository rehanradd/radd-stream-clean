package com.raddstream.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raddstream.app.data.ServerSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Kids Lock — Forgot PIN recovery, end to end over the real repository
 * and ViewModel on a test DataStore (shared across tests in the
 * process, so every test sets its own PIN/account/mode first and
 * cleans up after itself).
 *
 * Pinned here: the account code verifies against a salted-hash
 * verifier only; every failure is the one generic outcome; PIN and
 * recovery guesses share a persisted lockout a fresh ViewModel (the
 * process-death shape) cannot reset; a verified code forces a new PIN
 * entered twice and changes nothing else (Kids Mode stays on, the old
 * PIN dies, the authorization is single-use); cancel returns locked;
 * signing in after setup / switching account re-mints the verifier,
 * signing out keeps it, and removing the lock removes it.
 */
@RunWith(RobolectricTestRunner::class)
class KidsRecoveryFlowTest {

    private val accountCode = "Ab3dEf6hIjKlMnOp"
    private val otherCode = "Zy9xWv8uTs7rQpOn"

    private fun repository(): ServerSettingsRepository =
        ServerSettingsRepository(ApplicationProvider.getApplicationContext<Context>())

    @Before
    fun cleanSlate() = runBlocking {
        val repo = repository()
        repo.clearKidsLockPin()
        repo.saveSyncKey(null)
        repo.setKidsModeActive(false)
    }

    @After
    fun cleanUp() = runBlocking {
        val repo = repository()
        repo.clearKidsLockPin()
        repo.saveSyncKey(null)
        repo.setKidsModeActive(false)
    }

    /** Signed in, PIN set, Kids Mode on — the forgotten-PIN morning. */
    private suspend fun lockedWithAccount(): Pair<ServerSettingsRepository, KidsLockViewModel> {
        val repo = repository()
        repo.saveSyncKey(accountCode)
        val vm = KidsLockViewModel(repo)
        assertEquals(KidsPinOutcome.Success, vm.setupPin("1234", "1234"))
        assertEquals(KidsPinOutcome.Success, vm.enterKidsMode("1234"))
        assertTrue(repo.kidsRecoverySet.first())
        return repo to vm
    }

    @Test
    fun `verified code forces new pin twice and kids mode stays on`() = runBlocking {
        val (repo, vm) = lockedWithAccount()

        assertEquals(KidsPinOutcome.Success, vm.verifyRecoveryCode(accountCode))
        assertTrue(vm.recoveryAuthorized())
        // Twice, and they must agree — a mismatch keeps the window open.
        assertEquals(KidsPinOutcome.Mismatch, vm.resetPinAfterRecovery("9876", "9875"))
        assertTrue(vm.recoveryAuthorized())
        assertEquals(KidsPinOutcome.Success, vm.resetPinAfterRecovery("9876", "9876"))

        // Nothing else moved: still in Kids Mode, authorization consumed.
        assertTrue(repo.kidsModeActive.first())
        assertFalse(vm.recoveryAuthorized())
        assertEquals(
            KidsPinOutcome.WrongRecoveryCode,
            vm.resetPinAfterRecovery("5555", "5555"),
        )
        // Old PIN is dead, new PIN is the way out.
        assertEquals(KidsPinOutcome.WrongPin, vm.exitKidsMode("1234"))
        assertEquals(KidsPinOutcome.Success, vm.exitKidsMode("9876"))
        assertFalse(repo.kidsModeActive.first())
    }

    @Test
    fun `cancel returns locked and the pin is unchanged`() = runBlocking {
        val (repo, vm) = lockedWithAccount()

        assertEquals(KidsPinOutcome.Success, vm.verifyRecoveryCode(accountCode))
        vm.cancelRecovery()

        assertFalse(vm.recoveryAuthorized())
        assertEquals(
            KidsPinOutcome.WrongRecoveryCode,
            vm.resetPinAfterRecovery("9876", "9876"),
        )
        assertTrue(repo.kidsModeActive.first())
        assertEquals(KidsPinOutcome.Success, vm.exitKidsMode("1234"))
    }

    @Test
    fun `every recovery failure is the same generic outcome`() = runBlocking {
        val (_, vm) = lockedWithAccount()
        // Wrong code, malformed code, empty code: one outcome, one error.
        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode(otherCode))
        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode("short"))
        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode(""))
        assertEquals(
            "Couldn't verify that code. Try again.",
            KidsLock.RECOVERY_GENERIC_ERROR,
        )
    }

    @Test
    fun `no account means the same generic failure, never a hint`() = runBlocking {
        val repo = repository()
        val vm = KidsLockViewModel(repo)
        assertEquals(KidsPinOutcome.Success, vm.setupPin("1234", "1234"))
        assertFalse(repo.kidsRecoverySet.first())

        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode(accountCode))
        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode("short"))
        assertFalse(vm.recoveryAuthorized())
    }

    @Test
    fun `five wrong guesses lock both doors and a fresh viewmodel stays locked`() = runBlocking {
        val (repo, vm) = lockedWithAccount()

        repeat(5) {
            assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode(otherCode))
        }
        // Even the right code and the right PIN are refused now.
        assertEquals(KidsPinOutcome.LockedOut, vm.verifyRecoveryCode(accountCode))
        assertEquals(KidsPinOutcome.LockedOut, vm.verifyPin("1234"))
        assertTrue(vm.lockoutRemainingMs() > 0L)

        // Process death does not reset the throttle: a brand-new
        // ViewModel over the same store is still locked out.
        val relaunched = KidsLockViewModel(repo)
        assertEquals(KidsPinOutcome.LockedOut, relaunched.verifyRecoveryCode(accountCode))
        assertEquals(KidsPinOutcome.LockedOut, relaunched.verifyPin("1234"))
        assertTrue(repo.kidsModeActive.first())
    }

    @Test
    fun `signing in after setup mints recovery and switching account re-mints it`() = runBlocking {
        val repo = repository()
        val vm = KidsLockViewModel(repo)
        assertEquals(KidsPinOutcome.Success, vm.setupPin("1234", "1234"))
        assertFalse(repo.kidsRecoverySet.first())

        // Account arrives after the PIN: recovery becomes ready.
        repo.saveSyncKey(accountCode)
        assertTrue(repo.kidsRecoverySet.first())
        assertEquals(KidsPinOutcome.Success, vm.verifyRecoveryCode(accountCode))
        vm.cancelRecovery()

        // Account switch: the old code dies, the new code is the proof.
        repo.saveSyncKey(otherCode)
        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode(accountCode))
        assertEquals(KidsPinOutcome.Success, vm.verifyRecoveryCode(otherCode))
        vm.cancelRecovery()

        // Signing out keeps the verifier — Settings is PIN-locked in
        // Kids Mode, so recovery cannot depend on being signed in.
        repo.saveSyncKey(null)
        assertTrue(repo.kidsRecoverySet.first())
        assertEquals(KidsPinOutcome.Success, vm.verifyRecoveryCode(otherCode))
        vm.cancelRecovery()
    }

    @Test
    fun `removing the lock removes the recovery verifier`() = runBlocking {
        val (repo, vm) = lockedWithAccount()
        assertEquals(KidsPinOutcome.Success, vm.exitKidsMode("1234"))
        assertEquals(KidsPinOutcome.Success, vm.removeKidsLock("1234"))

        assertFalse(repo.kidsLockPinSet.first())
        assertFalse(repo.kidsRecoverySet.first())
        assertEquals(KidsPinOutcome.WrongRecoveryCode, vm.verifyRecoveryCode(accountCode))
    }
}
