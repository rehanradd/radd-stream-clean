package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MX #7 — Kids Lock: the pure rules, on the JVM.
 *
 * Two layers, and the tests pin both plus their interaction: a flagged
 * row never lists even when its genres look friendly (layer 1 outranks
 * layer 2), and a friendly-looking row with no known genre does not list
 * either (fail closed). The PIN half pins the format, the salted hash
 * round-trip, and the attempt throttle boundary.
 */
class KidsLockTest {

    private fun post(genres: String? = null) = Post(
        id = 1,
        title = "Title",
        genres = genres,
    )

    // ── PIN format ───────────────────────────────────────────────────────

    @Test
    fun pinFormat_acceptsExactlyFourDigits() {
        assertTrue(KidsLock.isValidPinFormat("1234"))
        assertTrue(KidsLock.isValidPinFormat("0000"))
    }

    @Test
    fun pinFormat_rejectsAnythingElse() {
        assertFalse(KidsLock.isValidPinFormat(""))
        assertFalse(KidsLock.isValidPinFormat("123"))
        assertFalse(KidsLock.isValidPinFormat("12345"))
        assertFalse(KidsLock.isValidPinFormat("12a4"))
        assertFalse(KidsLock.isValidPinFormat(" 123"))
        assertFalse(KidsLock.isValidPinFormat("123 "))
    }

    // ── PIN hash / verify ────────────────────────────────────────────────

    @Test
    fun pinHash_roundTripsForTheRightPin() {
        val salt = "test-salt"
        val hash = KidsLock.hashPin("1234", salt)
        assertTrue(KidsLock.verifyPin("1234", salt, hash))
    }

    @Test
    fun pinHash_wrongPinFails() {
        val hash = KidsLock.hashPin("1234", "test-salt")
        assertFalse(KidsLock.verifyPin("4321", "test-salt", hash))
    }

    @Test
    fun pinHash_saltChangesTheHash() {
        val a = KidsLock.hashPin("1234", "salt-a")
        val b = KidsLock.hashPin("1234", "salt-b")
        assertTrue(a != b)
        assertFalse(KidsLock.verifyPin("1234", "salt-b", a))
    }

    @Test
    fun pinHash_isNotThePinInPlaintext() {
        val hash = KidsLock.hashPin("1234", "test-salt")
        assertFalse(hash.contains("1234"))
    }

    @Test
    fun pinVerify_falseWithNoStoredPin() {
        assertFalse(KidsLock.verifyPin("1234", null, null))
        assertFalse(KidsLock.verifyPin("1234", "salt", null))
        assertFalse(KidsLock.verifyPin("1234", null, "hash"))
    }

    @Test
    fun pinVerify_malformedPinNeverVerifies() {
        val hash = KidsLock.hashPin("1234", "salt")
        assertFalse(KidsLock.verifyPin("123", "salt", hash))
        assertFalse(KidsLock.verifyPin("12a4", "salt", hash))
    }

    // ── Recovery code: salted-hash verifier ──────────────────────────────

    private val recoveryCode = "Ab3dEf6hIjKlMnOp"

    @Test
    fun recoveryHash_roundTripsForTheRightCode() {
        val hash = KidsLock.hashRecoveryCode(recoveryCode, "test-salt")
        assertTrue(KidsLock.verifyRecoveryCode(recoveryCode, "test-salt", hash))
        // Paste whitespace is trimmed; case is not folded.
        assertTrue(KidsLock.verifyRecoveryCode("  $recoveryCode  ", "test-salt", hash))
        assertFalse(KidsLock.verifyRecoveryCode(recoveryCode.lowercase(), "test-salt", hash))
    }

    @Test
    fun recoveryHash_wrongMalformedAndMissingVerifierAllFailTheSame() {
        val hash = KidsLock.hashRecoveryCode(recoveryCode, "test-salt")
        assertFalse(KidsLock.verifyRecoveryCode("Zy9xWv8uTs7rQpOn", "test-salt", hash))
        assertFalse(KidsLock.verifyRecoveryCode("short", "test-salt", hash))
        assertFalse(KidsLock.verifyRecoveryCode("has space in it ok", "test-salt", hash))
        assertFalse(KidsLock.verifyRecoveryCode("", "test-salt", hash))
        // No verifier (no account / never minted) is the same false.
        assertFalse(KidsLock.verifyRecoveryCode(recoveryCode, null, null))
        assertFalse(KidsLock.verifyRecoveryCode(recoveryCode, "test-salt", null))
        assertFalse(KidsLock.verifyRecoveryCode(recoveryCode, null, hash))
    }

    @Test
    fun recoveryHash_saltedAndDomainSeparatedFromPin() {
        val a = KidsLock.hashRecoveryCode(recoveryCode, "salt-a")
        val b = KidsLock.hashRecoveryCode(recoveryCode, "salt-b")
        assertTrue(a != b)
        assertFalse(KidsLock.verifyRecoveryCode(recoveryCode, "salt-b", a))
        // A PIN hash is never a recovery verifier, and vice versa.
        assertTrue(KidsLock.hashPin(recoveryCode, "salt-a") != a)
        assertFalse(a.contains(recoveryCode))
    }

    @Test
    fun recoveryCode_shapeMatchesAccountCodeGrammar() {
        assertEquals(recoveryCode, KidsLock.normalizeRecoveryCode(" $recoveryCode "))
        assertEquals(null, KidsLock.normalizeRecoveryCode("123456789012345"))
        assertEquals(null, KidsLock.normalizeRecoveryCode("Ab3d Ef6hIjKlMnOp"))
        assertEquals(null, KidsLock.normalizeRecoveryCode("Ab3dEf6hIjKlMnO\""))
    }

    // ── Layer 2: the genre allowlist ─────────────────────────────────────

    @Test
    fun genreRule_strongSignalOnly() {
        // Strong tags pass.
        for (g in listOf("Family", "Kids", "Children", "Cartoon", "Educational")) {
            assertTrue(g, KidsLock.isKidAppropriateGenres(listOf(g)))
        }
        assertTrue(KidsLock.isKidAppropriateGenres(listOf("Animation", "Family")))
        // Weak tags alone never pass — adult titles carry all of these.
        for (g in listOf("Animation", "Comedy", "Adventure", "Fantasy", "Musical", "Documentary", "Sport")) {
            assertFalse(g, KidsLock.isKidAppropriateGenres(listOf(g)))
        }
        assertFalse(KidsLock.isKidAppropriateGenres(listOf("Animation", "Comedy", "Adventure")))
    }

    @Test
    fun genreRule_denyVetoesStrongSignal() {
        for (g in listOf("Romance", "Horror", "Thriller", "Crime", "War", "Erotic", "Adult")) {
            assertFalse(g, KidsLock.isKidAppropriateGenres(listOf("Family", g)))
            assertFalse(g, KidsLock.isKidAppropriateGenres(listOf(g)))
        }
        // 3669: Action/Drama/Sci-Fi/Mystery beside a strong tag are
        // shapes real family titles take — vetoing them emptied Home.
        for (g in listOf("Action", "Sci-Fi", "Science Fiction", "Mystery", "Drama")) {
            assertTrue(g, KidsLock.isKidAppropriateGenres(listOf("Family", g)))
            assertFalse(g, KidsLock.isKidAppropriateGenres(listOf(g)))
        }
    }

    @Test
    fun genreRule_compoundGenresSplit() {
        // 3669: TMDb-style compounds are neither exact strong nor deny.
        assertTrue(KidsLock.isKidAppropriateGenres(listOf("Kids & Family")))
        assertTrue(KidsLock.isKidAppropriateGenres(listOf("Animation", "Children & Family")))
        assertTrue(KidsLock.isKidAppropriate(post("Animation, Kids & Family")))
        assertFalse(KidsLock.isKidAppropriateGenres(listOf("Kids & Family", "Horror")))
        assertFalse(KidsLock.isKidAppropriateGenres(listOf("Animation", "Drama", "Romance")))
    }

    @Test
    fun genreRule_junkTokensAreNotSignal() {
        assertTrue(KidsLock.isKidAppropriateGenres(listOf("Cartoon", "Hindi Dub")))
        assertFalse(KidsLock.isKidAppropriateGenres(listOf("Hindi Dub")))
        assertFalse(KidsLock.isKidAppropriateGenres(listOf("NETFLIX")))
    }

    @Test
    fun genreRule_caseAndWhitespaceInsensitive() {
        assertTrue(KidsLock.isKidAppropriateGenres(listOf("  FAMILY  ")))
        assertTrue(KidsLock.isKidAppropriateGenres(listOf("Family", "sci_fi")))
    }

    @Test
    fun genreRule_emptyMeansNotAppropriate() {
        assertFalse(KidsLock.isKidAppropriateGenres(emptyList()))
    }

    // ── Both layers together ─────────────────────────────────────────────

    @Test
    fun kidAppropriate_allowsFriendlyPost() {
        assertTrue(KidsLock.isKidAppropriate(post("Animation, Family")))
        assertTrue(KidsLock.isKidAppropriate(post("Family")))
    }

    @Test
    fun kidAppropriate_rejectsUnclassifiedPost() {
        // Fail closed: no genre at all, and a genre outside the set.
        assertFalse(KidsLock.isKidAppropriate(post(null)))
        assertFalse(KidsLock.isKidAppropriate(post("")))
        assertFalse(KidsLock.isKidAppropriate(post("Action, Thriller")))
    }

    @Test
    fun kidAppropriate_flagOutranksFriendlyGenres() {
        // Layer 1 outranks layer 2: a flagged row never lists, even
        // when its genres look friendly — and a refused row neither.
        assertFalse(
            KidsLock.isKidAppropriate(
                is18Plus = true,
                refusedByServer = false,
                genres = listOf("Family"),
            ),
        )
        assertFalse(
            KidsLock.isKidAppropriate(
                is18Plus = null,
                refusedByServer = true,
                genres = listOf("Cartoon"),
            ),
        )
        assertTrue(
            KidsLock.isKidAppropriate(
                is18Plus = false,
                refusedByServer = false,
                genres = listOf("Animation", "Family"),
            ),
        )
    }

    @Test
    fun filterPosts_keepsOnlyKidAppropriate() {
        val rows = listOf(
            post("Animation, Family"),
            post("Horror"),
            post(null),
            post("Family, Comedy"),
        )
        val kept = KidsLock.filterPosts(rows, genresOf = { it.genreList })
        assertEquals(listOf(rows[0], rows[3]), kept)
    }

    // ── PIN-attempt throttle ─────────────────────────────────────────────

    @Test
    fun throttle_openBelowFiveFailures() {
        assertFalse(KidsLock.isPinLockedOut(0, null, 1_000L))
        assertFalse(KidsLock.isPinLockedOut(4, 1_000L, 2_000L))
    }

    @Test
    fun throttle_locksAtFiveWithinThirtySeconds() {
        assertTrue(KidsLock.isPinLockedOut(5, 1_000L, 1_000L + 29_999L))
        assertTrue(KidsLock.isPinLockedOut(6, 1_000L, 1_000L + 1_000L))
    }

    @Test
    fun throttle_opensAgainAfterThirtySeconds() {
        assertFalse(KidsLock.isPinLockedOut(5, 1_000L, 1_000L + 30_000L))
        assertFalse(KidsLock.isPinLockedOut(5, 1_000L, 1_000L + 60_000L))
    }

    @Test
    fun throttle_futureTimestampNeverLocks() {
        assertFalse(KidsLock.isPinLockedOut(5, 5_000L, 1_000L))
    }

    @Test
    fun throttle_remainingCountsDown() {
        assertEquals(30_000L, KidsLock.lockoutRemainingMs(5, 1_000L, 1_000L))
        assertEquals(20_000L, KidsLock.lockoutRemainingMs(5, 1_000L, 1_000L + 10_000L))
        assertEquals(0L, KidsLock.lockoutRemainingMs(4, 1_000L, 1_000L))
        assertEquals(0L, KidsLock.lockoutRemainingMs(5, 1_000L, 1_000L + 30_000L))
    }
}
