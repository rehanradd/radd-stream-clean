package com.raddstream.app.viewmodel

import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import java.security.MessageDigest

/**
 * MX idea #7 — Kids Lock: the pure rules. No Android imports, no
 * DataStore, no network — every decision here is testable on the JVM.
 *
 * What "kids mode" means in this app, and what it does not. The public
 * port never carries `is_18_plus` ([AdultPolicy] documents the
 * measurement), so the server already hides flagged rows from every
 * fresh catalog read — that is layer 0, and it holds in kids mode
 * exactly as in adult mode. What this file adds is the client half:
 *
 * Layer 1 — hard, never negotiable: [AdultPolicy.mayList]. A row the
 * app positively knows is flagged, or the server refused, never lists
 * in kids mode — even if its genres look friendly. This is the
 * guarantee, and it is what closes the cached-row hole (a title watched
 * before it was flagged resurfacing in Continue Watching, or in the
 * local FTS echo) that kids mode would otherwise reopen.
 *
 * Layer 2 — heuristic, documented as one: a STRONG genre signal. The
 * wire carries no maturity rating and no `kid_safe` projection, so the
 * genres a row carries are the only signal the client has. A post is
 * kid-appropriate only with a strong kids genre (Family / Kids /
 * Children / Cartoon / Educational — Animation+Family qualifies via
 * Family) AND no deny genre. Weak genres alone never pass: Animation
 * (anime spans the whole maturity range), Comedy, Adventure, Fantasy,
 * Musical, Documentary and Sport all carry adult titles, so an
 * R-rated comedy / adult cartoon no longer slips in on one weak tag.
 * A deny genre (Romance, Horror, Thriller, Crime, War,
 * Erotic/Adult) vetoes even a strong tag. Action / Drama / Sci-Fi /
 * Mystery do NOT veto (3669: Kids Home was empty — real family
 * titles are routinely tagged Family+Adventure+Drama/Action, and
 * vetoing those left no rail at all; the strong tag is the signal,
 * those four are shapes a kids title legitimately takes). No genre at
 * all is NOT kid-appropriate: fail closed.
 *
 * Honest limit, stated here and on the setup screen: the genre rule
 * shapes browsing; it is not a maturity rating. The follow-up that
 * actually fixes it is a server-side maturity signal, not a longer
 * client list.
 *
 * The PIN is a 4-digit parent code. It is stored only as a salted
 * SHA-256 hash (see [hashPin]) — never plaintext, never in a log.
 * Recovery proves ownership with the account code instead: only a
 * separate salted, domain-separated hash of that code is kept as the
 * verifier (see [hashRecoveryCode]) — the code itself is never stored
 * for recovery, displayed, or logged. A verified code only authorizes
 * setting a new PIN (twice); it never unlocks or exits Kids Mode by
 * itself, and cancelling returns to the locked gate. There is no
 * clear-data reset path and no question a child can answer.
 */
object KidsLock {

    /** The PIN is exactly four digits — the same shape as Netflix's Profile Lock. */
    const val PIN_LENGTH = 4

    /** Failed PIN attempts before the pad locks out. */
    const val MAX_FAILED_ATTEMPTS = 5

    /** How long the pad stays locked after [MAX_FAILED_ATTEMPTS] failures. */
    const val LOCKOUT_MS = 30_000L

    /**
     * Strong kids genres — the only tags that can pass layer 2.
     * Lowercase, compared after trimming + lowercasing + collapsing
     * separators in the wire value. Weak tags (animation, comedy,
     * adventure, fantasy, musical, documentary, sport) are absent on
     * purpose: alone they prove nothing about maturity.
     */
    val KIDS_STRONG_GENRES: Set<String> = setOf(
        "family", "kids", "children", "cartoon", "educational",
    )

    /** Back-compat name: the pass set is the strong set, nothing wider. */
    val KIDS_GENRES: Set<String> = KIDS_STRONG_GENRES

    /** True for exactly four ASCII digits — nothing else is a PIN. */
    fun isValidPinFormat(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

    /**
     * The stored form of a PIN: SHA-256 of `salt:pin`, hex-encoded.
     * The salt is a random UUID minted at setup and stored beside the
     * hash; two installs with the same PIN store different hashes.
     */
    fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Whether [pin] is the PIN behind [hash] under [salt]. False when
     * no PIN was ever set (null hash or salt), and false for a malformed
     * PIN — a format check is not a guess worth hashing.
     */
    fun verifyPin(pin: String, salt: String?, hash: String?): Boolean {
        if (salt == null || hash == null) return false
        if (!isValidPinFormat(pin)) return false
        return constantTimeEquals(hashPin(pin, salt), hash)
    }

    /** How long a verified recovery code may set a new PIN. */
    const val RECOVERY_AUTHORIZATION_MS = 5 * 60_000L

    /**
     * The one generic recovery failure the UI may show. Wrong code,
     * malformed code, no account and no verifier all read exactly
     * this — the gate never says which one happened.
     */
    const val RECOVERY_GENERIC_ERROR = "Couldn't verify that code. Try again."

    /**
     * Shape of an account/recovery code worth hashing: the account
     * code grammar (16–256 chars, no whitespace/control/quote/backslash),
     * outer paste whitespace trimmed, case preserved — folding case
     * would name a different account. Null when malformed; callers
     * still count the attempt and answer with the generic error.
     */
    fun normalizeRecoveryCode(raw: String): String? {
        val code = raw.trim()
        if (code.length !in 16..256) return null
        if (code.any { it.code < 33 || it.code == 127 || it == '"' || it == '\\' }) return null
        return code
    }

    /**
     * The stored recovery verifier: SHA-256 of
     * `kids-recovery-v1:salt:code`, hex-encoded. Domain-separated from
     * [hashPin] so a PIN hash can never be replayed as a recovery
     * verifier or the other way round; the salt is random per mint.
     */
    fun hashRecoveryCode(code: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("kids-recovery-v1:$salt:$code".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Whether [rawCode] is the account code behind the verifier
     * ([salt], [hash]). False for a malformed code and false when no
     * verifier exists — the no-verifier path still hashes against a
     * dummy verifier so it costs the same work and answers the same
     * generic failure. The entered code is used only here, in memory.
     */
    fun verifyRecoveryCode(rawCode: String, salt: String?, hash: String?): Boolean {
        val code = normalizeRecoveryCode(rawCode)
        val candidate = hashRecoveryCode(code ?: rawCode.trim(), salt ?: DUMMY_RECOVERY_SALT)
        val expected = hash ?: DUMMY_RECOVERY_HASH
        val matches = constantTimeEquals(candidate, expected)
        return code != null && salt != null && hash != null && matches
    }

    private const val DUMMY_RECOVERY_SALT = "kids-recovery-dummy-salt"
    private val DUMMY_RECOVERY_HASH: String =
        hashRecoveryCode("kids-recovery-dummy-code-0000", DUMMY_RECOVERY_SALT)

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /** Deny genres: any one vetoes, even beside a strong kids tag. */
    val KIDS_DENY_GENRES: Set<String> = setOf(
        "romance", "horror", "thriller", "crime", "war", "erotic",
        "adult", "18+",
    )

    /** "Sci-Fi" / "sci_fi" / "SCI  FI" all read as the one genre. */
    private fun normalizeGenre(raw: String): String =
        raw.trim().lowercase().replace('-', ' ').replace('_', ' ')
            .replace(Regex("\\s+"), " ")

    /**
     * Compound wire genres split into their parts (3669): the catalog
     * carries TMDb-style compounds — "Kids & Family", "Children &
     * Family", "Action & Adventure", "Sci-Fi & Fantasy" — which exact
     * matching read as neither strong nor deny, so Kids Home stayed
     * empty despite genres and a compound deny could leak. Each part
     * is judged on its own.
     */
    private fun genreParts(genres: List<String>): List<String> =
        genres.flatMap { raw ->
            normalizeGenre(raw.replace('&', ',').replace('/', ','))
                .split(',').map { it.trim() }
                .flatMap { part ->
                    // "kids and family" / "action and adventure"
                    part.split(" and ").map { it.trim() }
                }
        }.filter { it.isNotEmpty() }

    /** Layer 2 on its own: strong signal present, no deny genre. */
    fun isKidAppropriateGenres(genres: List<String>): Boolean {
        val normalized = genreParts(genres)
        if (normalized.any { it in KIDS_DENY_GENRES }) return false
        if (normalized.any { it in KIDS_STRONG_GENRES }) return true
        // Animation+Family is already covered (Family is strong); the
        // pair is named here so the rule reads as specified and stays
        // true if the strong set is ever narrowed.
        return "animation" in normalized && "family" in normalized
    }

    /**
     * Both layers together. `is18Plus == null` is "never told", which
     * [AdultPolicy] reads as listable — the fresh rows kids mode shows
     * arrive pre-filtered by the server, and the flag is what the app
     * knows about cached rows.
     */
    fun isKidAppropriate(
        is18Plus: Boolean?,
        refusedByServer: Boolean,
        genres: List<String>,
    ): Boolean {
        if (!AdultPolicy.mayList(is18Plus, refusedByServer)) return false
        return isKidAppropriateGenres(genres)
    }

    /** A list row, whose flag the public port never carries. */
    fun isKidAppropriate(post: Post): Boolean =
        isKidAppropriate(
            is18Plus = null,
            refusedByServer = false,
            genres = post.genreList,
        )

    /** A detail row, same rule — the last line of defence for deep links. */
    fun isKidAppropriate(detail: PostDetail): Boolean =
        isKidAppropriate(
            is18Plus = null,
            refusedByServer = false,
            genres = detail.genreList,
        )

    /** The whole list rule, so every screen filters through one function. */
    fun <Row> filterPosts(
        rows: List<Row>,
        genresOf: (Row) -> List<String>,
        flagOf: (Row) -> Boolean? = { null },
        refusedOf: (Row) -> Boolean = { false },
    ): List<Row> = rows.filter { isKidAppropriate(flagOf(it), refusedOf(it), genresOf(it)) }

    // ── PIN-attempt throttle ─────────────────────────────────────────────

    /**
     * True while the pad must refuse guesses: [MAX_FAILED_ATTEMPTS]
     * failures with the latest one inside [LOCKOUT_MS]. Pure so a test
     * can pin the boundary without a clock: a lockout that expired is
     * over, and a future timestamp (a clock that moved backwards) never
     * locks.
     */
    fun isPinLockedOut(failedAttempts: Int, lastFailedAtMs: Long?, nowMs: Long): Boolean {
        if (failedAttempts < MAX_FAILED_ATTEMPTS) return false
        val last = lastFailedAtMs ?: return false
        val elapsed = nowMs - last
        return elapsed in 0..<LOCKOUT_MS
    }

    /** Milliseconds left on a lockout, or 0 when the pad is open. */
    fun lockoutRemainingMs(failedAttempts: Int, lastFailedAtMs: Long?, nowMs: Long): Long {
        if (!isPinLockedOut(failedAttempts, lastFailedAtMs, nowMs)) return 0L
        return LOCKOUT_MS - (nowMs - (lastFailedAtMs ?: nowMs))
    }
}
