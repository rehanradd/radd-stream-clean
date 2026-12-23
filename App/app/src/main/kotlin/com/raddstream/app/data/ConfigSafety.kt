package com.raddstream.app.data

/**
 * Config safety (23 Dec 2026): panel design/branding/codec config
 * applies only at next cold start, never mid-playback, mid-download
 * or mid-session. Invalid or newer-schema config is ignored, the
 * last-good copy is kept as backup, crash-loop rolls back, rollout %
 * and test-device gate who gets it, kill switch reverts at once.
 * Maintenance/kill switches stay immediate (safety, not design).
 */
object ConfigSafety {
    const val SUPPORTED_SCHEMA = 1
    const val CRASH_LOOP_LIMIT = 3

    enum class Decision {
        APPLY_NEXT_COLD_START, IGNORE_INVALID, IGNORE_NEWER_SCHEMA,
        IGNORE_ROLLOUT, KILL_SWITCH_REVERT, ROLLBACK_CRASH_LOOP,
    }

    fun validate(tokens: AppDesignTokens): Boolean =
        tokens.configSchemaVersion in 0..SUPPORTED_SCHEMA &&
            tokens.configVersion >= 0 &&
            tokens.configRolloutPct in 0..100 &&
            tokens.fontScalePct in 50..200 &&
            tokens.spacingScalePct in 50..200 &&
            (tokens.codecPackUrl.isEmpty() ||
                tokens.codecPackUrl.startsWith("https://")) &&
            (tokens.supportUrl.isEmpty() ||
                tokens.supportUrl.startsWith("https://"))

    /** Stable 0..99 bucket from a non-personal install key. */
    fun rolloutBucket(installKey: String): Int {
        if (installKey.isBlank()) return 0
        var h = 0
        for (c in installKey) h = (h * 31 + c.code) and 0x7fffffff
        return h % 100
    }

    fun decide(
        tokens: AppDesignTokens,
        installKey: String = "",
        crashesOnVersion: Int = 0,
    ): Decision = when {
        tokens.configKillSwitch -> Decision.KILL_SWITCH_REVERT
        tokens.configSchemaVersion > SUPPORTED_SCHEMA ->
            Decision.IGNORE_NEWER_SCHEMA
        !validate(tokens) -> Decision.IGNORE_INVALID
        crashesOnVersion >= CRASH_LOOP_LIMIT ->
            Decision.ROLLBACK_CRASH_LOOP
        !tokens.configTestDevice &&
            rolloutBucket(installKey) >= tokens.configRolloutPct ->
            Decision.IGNORE_ROLLOUT
        else -> Decision.APPLY_NEXT_COLD_START
    }

    /** Never apply design config while anything is in flight. */
    fun canApplyNow(
        coldStart: Boolean, playbackActive: Boolean,
        downloadActive: Boolean, sessionActive: Boolean,
    ): Boolean = coldStart && !playbackActive &&
        !downloadActive && !sessionActive
}

/** Codec pack checker: every start + before unsupported playback. */
object CodecPack {
    const val RETRY_GAP_MS = 6L * 60 * 60 * 1000 // 6h sensible gap
    const val SETUP_TEXT =
        "Setting up extra video support in the background. " +
            "You can keep using the app."
    const val WAITING_TEXT =
        "This format needs extra video support, which is still " +
            "setting up. Other videos will play normally."

    enum class Action { NONE, REQUEST_DOWNLOAD, UPDATE, REPAIR, WAIT_RETRY }

    data class LocalState(
        val installedVersion: Int = 0,
        val sizeBytes: Long = 0,
        val sha256Ok: Boolean = false,
        val signatureOk: Boolean = false,
        val lastAttemptMs: Long = 0,
    )

    /**
     * Missing -> request, present+verified -> none, old -> update,
     * corrupt (bad size/hash/signature) -> repair. Retry gap stops
     * hammering; a fresh unsupported-playback check may bypass gap
     * only when nothing was ever attempted.
     */
    fun check(
        tokens: AppDesignTokens,
        local: LocalState,
        nowMs: Long,
        bundledAvailable: Boolean = false,
    ): Action {
        if (bundledAvailable) return Action.NONE
        // Never download an unverifiable pack: panel must give
        // https URL + sha256 + version (+ exact size when known).
        if (!tokens.codecPackEnabled || tokens.codecPackUrl.isBlank() ||
            tokens.codecPackVersion <= 0 ||
            !tokens.codecPackSha256.matches(Regex("^[0-9a-f]{64}$"))
        ) {
            return Action.NONE
        }
        val present = local.installedVersion > 0
        val expectedBytes = when {
            tokens.codecPackSizeBytes > 0 -> tokens.codecPackSizeBytes
            tokens.codecPackSizeMb > 0 ->
                tokens.codecPackSizeMb.toLong() * 1024 * 1024
            else -> 0L
        }
        val verified = present && local.sha256Ok && local.signatureOk &&
            (expectedBytes <= 0L || local.sizeBytes == expectedBytes)
        val action = when {
            !present -> Action.REQUEST_DOWNLOAD
            !verified -> Action.REPAIR
            local.installedVersion < tokens.codecPackVersion ->
                Action.UPDATE
            else -> Action.NONE
        }
        if (action == Action.NONE) return action
        val sinceAttempt = nowMs - local.lastAttemptMs
        return if (local.lastAttemptMs > 0 && sinceAttempt < RETRY_GAP_MS) {
            Action.WAIT_RETRY
        } else action
    }

    /** Rollout: stable local bucket, same rule family as config. */
    fun inRollout(tokens: AppDesignTokens, installKey: String): Boolean =
        tokens.codecPackRolloutPct >= 100 ||
            ConfigSafety.rolloutBucket(installKey) <
                tokens.codecPackRolloutPct

    fun verify(
        expectedSha256: String, actualSha256: String,
        expectedSizeBytes: Long, actualSizeBytes: Long,
        signaturePresent: Boolean, signatureValid: Boolean,
    ): Boolean =
        (expectedSha256.isBlank() ||
            expectedSha256.equals(actualSha256, ignoreCase = true)) &&
            (expectedSizeBytes <= 0 || expectedSizeBytes == actualSizeBytes) &&
            (!signaturePresent || signatureValid)

    /** Resume offset: keep partial file, ask server for the rest. */
    fun resumeOffset(partialBytes: Long, totalBytes: Long): Long =
        if (partialBytes in 1 until totalBytes) partialBytes else 0L
}
