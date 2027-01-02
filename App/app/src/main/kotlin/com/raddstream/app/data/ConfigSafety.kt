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
        IGNORE_QUARANTINED,
    }

    private val shaRe = Regex("^[0-9a-f]{64}$")
    private val emailRe = Regex("^[^@\\s]{1,64}@[^@\\s]{1,64}\\.[^@\\s]{2,}$")
    private fun httpsOrEmpty(u: String) =
        u.isEmpty() || (u.startsWith("https://") && u.length <= 500)

    /**
     * Schema/version/bounds gate. Any failure = whole staged config
     * ignored, last-good stays active. Codec pack enabled without a
     * real https URL + sha256 + size + version is invalid, never
     * half-applied.
     */
    fun validate(tokens: AppDesignTokens): Boolean =
        tokens.configSchemaVersion in 0..SUPPORTED_SCHEMA &&
            tokens.configVersion >= 0 &&
            tokens.configRolloutPct in 0..100 &&
            tokens.codecPackRolloutPct in 0..100 &&
            tokens.fontScalePct in 50..200 &&
            tokens.spacingScalePct in 50..200 &&
            (tokens.configApplyRule.isEmpty() ||
                tokens.configApplyRule == "next_cold_start") &&
            // Signed config only: Ed25519 base64 (88 chars) over
            // the canonical config string; unsigned/invalid bodies
            // never stage or apply (last-good stands).
            tokens.configSignature.matches(
                Regex("^[A-Za-z0-9+/]{86}==$")) &&
            httpsOrEmpty(tokens.headerLogoUrl) &&
            httpsOrEmpty(tokens.privacyUrl) &&
            httpsOrEmpty(tokens.termsUrl) &&
            httpsOrEmpty(tokens.supportUrl) &&
            (tokens.supportEmail.isEmpty() ||
                emailRe.matches(tokens.supportEmail)) &&
            tokens.appName.length <= 40 && tokens.tagline.length <= 120 &&
            tokens.aboutText.length <= 2000 &&
            tokens.privacyText.length <= 5000 &&
            tokens.termsText.length <= 5000 &&
            (!tokens.codecPackEnabled ||
                (tokens.codecPackVersionName.isNotBlank() &&
                    ((tokens.codecPackUrl.startsWith("https://") &&
                        shaRe.matches(tokens.codecPackSha256) &&
                        tokens.codecPackSignature.isNotBlank() &&
                        (tokens.codecPackSizeBytes > 0 ||
                            tokens.codecPackSizeMb > 0)) ||
                        CodecPack.parsePacks(tokens.codecPacks)
                            .isNotEmpty()))) &&
            CodecPack.parsePacks(tokens.codecPacks).all { pack ->
                pack.url.startsWith("https://") &&
                    shaRe.matches(pack.sha256) && pack.sizeBytes > 0 &&
                    pack.signature.isNotBlank()
            }

    // Pinned Ed25519 public key (raw 32B hex), same key as the
    // codec pack (CodecPackWorker.PINNED_PUBLIC_KEY_B64 DER).
    private const val PINNED_PUBKEY_HEX =
        "dcc02d7c17fe35cb0ba9dbaf62cfae4170971f299863346ff66d9458df286e31"

    private fun hexBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) {
            hex.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }

    private fun base64Bytes(raw: String): ByteArray? {
        val alphabet =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val clean = raw.trim().trimEnd('=')
        if (clean.isEmpty() || clean.any { it !in alphabet }) return null
        val out = java.io.ByteArrayOutputStream()
        var acc = 0; var bits = 0
        for (ch in clean) {
            acc = (acc shl 6) or alphabet.indexOf(ch); bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc shr bits) and 0xff)
            }
        }
        return out.toByteArray()
    }

    /**
     * Signed remote config: backend signs
     * "radd-config:v1:<block_version>:<signature_sha256>" with the
     * pinned Ed25519 key. Unsigned, malformed, or wrong-key bodies
     * are refused whole — last-good config stands, premium never
     * relaxes on an unsigned word.
     */
    fun configSignatureValid(
        blockVersion: Int?, signatureSha256: String?,
        configSignature: String?,
    ): Boolean {
        val sha = signatureSha256?.trim()?.lowercase().orEmpty()
        if (!shaRe.matches(sha)) return false
        val sig = configSignature?.trim()
            ?.takeIf { it.isNotEmpty() }?.let(::base64Bytes)
            ?: return false
        if (sig.size != 64) return false
        val message = "radd-config:v1:${blockVersion ?: 0}:$sha"
        return Ed25519Verify.verify(
            hexBytes(PINNED_PUBKEY_HEX),
            message.toByteArray(Charsets.UTF_8), sig,
        )
    }

    // v2 signed-body subset, exact mirror of backend
    // api/config_signing.py SIGNED_BODY_KEYS/_SAFETY_CORE_KEYS.
    private val signedBodyKeys = listOf(
        "branding", "codec", "control", "premium", "premium_for_all",
        "premium_included", "premium_locks", "premium_enabled",
        "premium_locks_enabled", "premium_trial_enabled",
        "premium_trial_days", "premium_free_episodes",
        "premium_free_quality_cap", "premium_free_download_limit",
        "premium_free_mylist_limit", "premium_free_livetv_limit",
        "premium_price_text", "premium_model", "feature_flags",
        "maintenance_mode", "force_update", "min_version_code",
        "apk_update_url", "apk_update_version_code",
        "apk_update_sha256", "free_quality_cap",
        "free_quality_cap_setting", "config_version",
    )
    private val safetyCoreKeys = listOf(
        "schema_version", "block_version", "rollout_pct",
        "test_devices_first", "test_device_hashes", "kill_switch",
        "apply_rule",
    )

    /** Canonical JSON mirror of backend canonical_json: sorted
     *  keys, tight separators, int-valued numbers as ints. */
    private fun canonicalJson(
        el: com.google.gson.JsonElement, depth: Int = 0,
    ): String {
        // Pre-signature recompute on an untrusted body: bound nesting
        // and number magnitude so a hostile body cannot stack-overflow
        // or exponent-bomb (1e1000000) the phone before refusal.
        require(depth <= 32) { "config nesting too deep" }
        return when {
        el.isJsonNull -> "null"
        el.isJsonObject -> el.asJsonObject.entrySet()
            .sortedBy { it.key }
            .joinToString(",", "{", "}") {
                canonicalString(it.key) + ":" +
                    canonicalJson(it.value, depth + 1)
            }
        el.isJsonArray -> el.asJsonArray
            .joinToString(",", "[", "]") { canonicalJson(it, depth + 1) }
        el.isJsonPrimitive && el.asJsonPrimitive.isBoolean ->
            el.asJsonPrimitive.asBoolean.toString()
        el.isJsonPrimitive && el.asJsonPrimitive.isNumber -> {
            val raw = el.asJsonPrimitive.asNumber.toString()
            require(raw.length <= 32) { "config number too large" }
            val bd = runCatching { java.math.BigDecimal(raw) }
                .getOrNull()
            when {
                bd == null -> raw
                bd.stripTrailingZeros().scale() <= 0 ->
                    bd.toBigInteger().toString()
                else -> bd.stripTrailingZeros().toPlainString()
            }
        }
        else -> canonicalString(el.asString)
        }
    }

    private fun canonicalString(v: String): String = buildString {
        append('"')
        for (ch in v) when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch < ' ') {
                append("\\u%04x".format(ch.code))
            } else append(ch)
        }
        append('"')
    }

    // v3 = v2 keys + money/control blocks that were outside v2
    // (payments/ads/vip/packet/gateway/...): a hostile body
    // source could swap the payment receiving number beside a
    // valid v2 block. Exact mirror of backend
    // SIGNED_BODY_KEYS_V3; slim-variant keys (sections/items/
    // host_debug/updated_at) deliberately excluded.
    private val signedBodyKeysV3 = signedBodyKeys + listOf(
        "payments", "ads", "vip", "packet", "gateway", "theme",
        "helper", "probe", "engagement", "app_tuning", "ranking",
        "detail", "disclaimer", "currency", "clean_ads_only",
        "hero_autoplay", "home_section_order", "region_order",
        "min_version", "settings_unavailable",
        "premium_download_counting_mode",
        "premium_effective_locks_enabled",
        "premium_lock_list_enabled",
    )

    /** Recomputed v2 body sha from the raw wire object, or null. */
    fun configBodySha256(rawJson: String?): String? =
        configBodySha256(rawJson, signedBodyKeys)

    fun configBodySha256V3(rawJson: String?): String? =
        configBodySha256(rawJson, signedBodyKeysV3)

    // v4 = v3 keys + support/push/maintenance_message/
    // apk_update_size_bytes + conditional design/ui/features/
    // rules/broadcasts/hidden_work_ids (served only when
    // non-default; absent stays absent). Exact mirror of
    // backend SIGNED_BODY_KEYS_V4 (backend-admin-1400 +
    // admin-catalog-safe-1432 fold-in before enforcement).
    private val signedBodyKeysV4 = signedBodyKeysV3 + listOf(
        "support", "push", "maintenance_message",
        "apk_update_size_bytes", "design", "ui", "features",
        "rules", "broadcasts", "hidden_work_ids",
    )

    fun configBodySha256V4(rawJson: String?): String? =
        configBodySha256(rawJson, signedBodyKeysV4)

    private fun configBodySha256(
        rawJson: String?, keys: List<String>,
    ): String? {
        val root = runCatching {
            com.google.gson.JsonParser.parseString(rawJson.orEmpty())
        }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return null
        val subset = com.google.gson.JsonObject()
        for (k in keys) {
            root.get(k)?.let { subset.add(k, it) }
        }
        root.getAsJsonObject("config_safety")?.let { safety ->
            val core = com.google.gson.JsonObject()
            for (k in safetyCoreKeys) {
                safety.get(k)?.let { core.add(k, it) }
            }
            subset.add("config_safety", core)
        }
        return runCatching { sha256Hex(canonicalJson(subset)) }
            .getOrNull()
    }

    /**
     * v2 body binding: body_sha256/body_signature are REQUIRED.
     * They must recompute from the raw body and verify under the
     * pinned key; a copied safety block beside a tampered
     * premium/control body refuses whole. Absent fields refuse
     * too: the old-backend v1 fallback let an attacker strip
     * body_* and downgrade to the sha-string-only v1 check.
     * Backend has served v2 since config v83; no live old
     * backend remains to fall back to.
     */
    fun configBodyValid(
        rawJson: String?, blockVersion: Int?,
        bodySha256: String?, bodySignature: String?,
        bodySha256V3: String? = null,
        bodySignatureV3: String? = null,
        bodySha256V4: String? = null,
        bodySignatureV4: String? = null,
    ): Boolean {
        val sha = bodySha256?.trim()?.lowercase().orEmpty()
        val sigRaw = bodySignature?.trim().orEmpty()
        if (sha.isEmpty() || sigRaw.isEmpty()) return false
        if (!shaRe.matches(sha)) return false
        if (configBodySha256(rawJson) != sha) return false
        val sig = base64Bytes(sigRaw) ?: return false
        if (sig.size != 64) return false
        val message = "radd-config:v2:${blockVersion ?: 0}:$sha"
        if (!Ed25519Verify.verify(
                hexBytes(PINNED_PUBKEY_HEX),
                message.toByteArray(Charsets.UTF_8), sig,
            )) return false
        // v3 REQUIRED like v2 (backend serves it on every config
        // door since c49ba4b): absent-or-invalid refuses whole,
        // so stripping v3 cannot downgrade to v2-only and swap
        // payments/ads beside a valid v2 block.
        val sha3 = bodySha256V3?.trim()?.lowercase().orEmpty()
        val sig3Raw = bodySignatureV3?.trim().orEmpty()
        if (sha3.isEmpty() || sig3Raw.isEmpty()) return false
        if (!shaRe.matches(sha3)) return false
        if (configBodySha256V3(rawJson) != sha3) return false
        val sig3 = base64Bytes(sig3Raw) ?: return false
        if (sig3.size != 64) return false
        val message3 = "radd-config:v3:${blockVersion ?: 0}:$sha3"
        if (!Ed25519Verify.verify(
                hexBytes(PINNED_PUBKEY_HEX),
                message3.toByteArray(Charsets.UTF_8), sig3,
            )) return false
        // v4 REQUIRED like v3 (backend serves it on every config
        // door since backend-admin-1400): absent-or-invalid
        // refuses whole, so stripping v4 cannot downgrade to
        // v3-only and swap support/push/maintenance/apk-size or
        // conditional design/ui/features/rules/broadcasts/
        // hidden_work_ids beside a valid v3 block.
        val sha4 = bodySha256V4?.trim()?.lowercase().orEmpty()
        val sig4Raw = bodySignatureV4?.trim().orEmpty()
        if (sha4.isEmpty() || sig4Raw.isEmpty()) return false
        if (!shaRe.matches(sha4)) return false
        if (configBodySha256V4(rawJson) != sha4) return false
        val sig4 = base64Bytes(sig4Raw) ?: return false
        if (sig4.size != 64) return false
        val message4 = "radd-config:v4:${blockVersion ?: 0}:$sha4"
        return Ed25519Verify.verify(
            hexBytes(PINNED_PUBKEY_HEX),
            message4.toByteArray(Charsets.UTF_8), sig4,
        )
    }

    /**
     * Home packet manifest signature: backend signs
     * "radd-packet:v1:home:<epoch>:<version>:<sha256>:<expires>"
     * with the pinned Ed25519 key. Any mismatch refuses the whole
     * packet; last good / live API stands.
     */
    fun packetSignatureValid(
        epoch: Long, version: Long, sha256: String,
        expiresAt: Long, signature: String?,
    ): Boolean {
        val sha = sha256.trim().lowercase()
        if (!shaRe.matches(sha) || epoch < 1 || version < 1 ||
            expiresAt <= 0
        ) return false
        val sig = signature?.trim()
            ?.takeIf { it.isNotEmpty() }?.let(::base64Bytes)
            ?: return false
        if (sig.size != 64) return false
        val message = "radd-packet:v1:home:$epoch:$version:$sha:$expiresAt"
        return Ed25519Verify.verify(
            hexBytes(PINNED_PUBKEY_HEX),
            message.toByteArray(Charsets.UTF_8), sig,
        )
    }

    /** Packet rollout bucket, domain-separated from config/codec. */
    fun packetRolloutBucket(installKey: String): Int {
        if (installKey.isBlank()) return 99
        return (sha256Hex("radd-packet-rollout:v1:" + installKey.trim())
            .substring(0, 8).toLong(16) % 100).toInt()
    }

    /** Gateway discovery signature over the published node list. */
    fun gatewaySignatureValid(
        version: String?, primary: String?,
        backups: List<String>, signature: String?,
    ): Boolean {
        val sig = signature?.trim()
            ?.takeIf { it.isNotEmpty() }?.let(::base64Bytes)
            ?: return false
        if (sig.size != 64) return false
        val message = "radd-gateway:v1:${version.orEmpty()}:" +
            listOfNotNull(primary).plus(backups).joinToString("|")
        return Ed25519Verify.verify(
            hexBytes(PINNED_PUBKEY_HEX),
            message.toByteArray(Charsets.UTF_8), sig,
        )
    }

    fun sha256Hex(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * Stable 0..99 bucket, same rule as panel/backend:
     * sha256("radd-rollout:v1:" + installKey) first 8 hex % 100.
     * Blank key = bucket 99, so only a 100% rollout reaches it.
     */
    fun rolloutBucket(installKey: String): Int {
        if (installKey.isBlank()) return 99
        return (sha256Hex("radd-rollout:v1:" + installKey.trim())
            .substring(0, 8).toLong(16) % 100).toInt()
    }

    /** Test-device match: panel sends hashes, never raw ids. */
    fun testDeviceHash(installKey: String): String =
        sha256Hex("radd-test-device:v1:" + installKey.trim())
            .substring(0, 16)

    fun isTestDevice(installKey: String, hashes: List<String>): Boolean =
        installKey.isNotBlank() && testDeviceHash(installKey) in hashes

    /**
     * Canonical design fingerprint: sha256 of the encoded tokens
     * with map/set order erased (encode() walks maps in insertion
     * order, so the same design re-polled could encode differently
     * and look like a new design every time) and gate-only meta
     * neutralised (version/rollout/test/kill/signature/apply-rule
     * and codec rollout say WHO gets it, not WHAT it is). Two
     * bodies with one fingerprint are one design: staging,
     * stable/boot counting and crash quarantine all key on this,
     * never on configVersion alone — a republish that kept the
     * version but changed the design used to inherit the old
     * design's stable mark and could never roll back.
     */
    fun designFingerprint(tokens: AppDesignTokens): String {
        // copy() drops body-var premium plan fields; carry them or
        // a plan-only panel change fingerprints equal and never stages.
        val canonical = tokens.copy(
            hiddenSections = tokens.hiddenSections.toSortedSet(),
            configVersion = 0, configRolloutPct = 100,
            configTestDevice = false, configKillSwitch = false,
            configSignature = "", configApplyRule = "",
            codecPackRolloutPct = 100,
        ).also {
            it.premiumTrialDays = tokens.premiumTrialDays
            it.premiumFreeEpisodeLimit = tokens.premiumFreeEpisodeLimit
            it.premiumFreeQualityCap = tokens.premiumFreeQualityCap
            it.premiumFreeDownloadLimit = tokens.premiumFreeDownloadLimit
            it.premiumFreeMyListLimit = tokens.premiumFreeMyListLimit
            it.premiumFreeLiveTvLimit = tokens.premiumFreeLiveTvLimit
            it.premiumPriceText = tokens.premiumPriceText
            it.premiumTrialEnabled = tokens.premiumTrialEnabled
        }.encode().split(";").sorted().joinToString(";")
        return sha256Hex(canonical)
    }

    fun decide(
        tokens: AppDesignTokens,
        installKey: String = "",
        crashesOnVersion: Int = 0,
        quarantinedFingerprint: String = "",
    ): Decision = when {
        tokens.configKillSwitch -> Decision.KILL_SWITCH_REVERT
        tokens.configSchemaVersion > SUPPORTED_SCHEMA ->
            Decision.IGNORE_NEWER_SCHEMA
        !validate(tokens) -> Decision.IGNORE_INVALID
        // Crash-loop rollback quarantines the exact design that
        // looped on THIS device. Without it the next cold-start
        // poll (etag is memory-only, so a full body) re-staged the
        // same design, re-promoted it, and the loop repeated
        // forever. Only a real design change lifts quarantine;
        // version/rollout/kill toggles do not (see fingerprint).
        quarantinedFingerprint.isNotBlank() &&
            designFingerprint(tokens) == quarantinedFingerprint ->
            Decision.IGNORE_QUARANTINED
        crashesOnVersion >= CRASH_LOOP_LIMIT ->
            Decision.ROLLBACK_CRASH_LOOP
        !tokens.configTestDevice &&
            rolloutBucket(installKey) >= tokens.configRolloutPct ->
            Decision.IGNORE_ROLLOUT
        else -> Decision.APPLY_NEXT_COLD_START
    }

    /**
     * Staged-pending truth after a fresh decision. Only an
     * APPLY_NEXT_COLD_START body whose design differs from active
     * keeps a pending copy. Every other decision — kill, invalid,
     * newer schema, rollout-out, crash rollback, or a body that
     * reverted to the active design — clears pending: before, a
     * retracted / rollout-reduced design stayed staged and still
     * promoted at next cold start. A later valid poll re-stages.
     */
    fun keepPending(decision: Decision, stagedEqualsActive: Boolean): Boolean =
        decision == Decision.APPLY_NEXT_COLD_START && !stagedEqualsActive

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

    /** One downloadable codec pack for one ABI (Lane1 per-ABI). */
    data class Pack(
        val abi: String,
        val url: String,
        val sizeBytes: Long,
        val sha256: String,
        val signature: String = "",
    )

    val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")

    /** Parse AppDesignTokens.codecPacks lines; bad lines dropped. */
    fun parsePacks(raw: String): List<Pack> =
        raw.lineSequence().mapNotNull { line ->
            val f = line.split("|")
            if (f.size < 4) return@mapNotNull null
            val abi = f[0].trim()
            val size = f[2].trim().toLongOrNull() ?: 0L
            val sig = f.getOrElse(4) { "" }.trim()
            if (abi !in KNOWN_ABIS || size <= 0L || sig.isBlank()) {
                return@mapNotNull null
            }
            Pack(abi, f[1].trim(), size, f[3].trim().lowercase(), sig)
        }.toList()

    /**
     * Pick this phone pack: first supported ABI with a complete
     * per-ABI pack wins. Legacy single pack is the fallback only
     * when no per-ABI packs exist, and never when its URL names a
     * different known ABI (wrong .so files must not download).
     */
    fun selectPack(
        tokens: AppDesignTokens,
        supportedAbis: List<String>,
    ): Pack? {
        val packs = parsePacks(tokens.codecPacks)
        for (abi in supportedAbis) {
            packs.firstOrNull { it.abi == abi }?.let { return it }
        }
        if (packs.isNotEmpty()) return null
        if (tokens.codecPackUrl.isBlank() ||
            tokens.codecPackSignature.isBlank() ||
            !tokens.codecPackSha256.matches(Regex("^[0-9a-f]{64}$"))
        ) return null
        val named = KNOWN_ABIS.firstOrNull {
            tokens.codecPackUrl.contains(it) }
        if (named != null && named !in supportedAbis) return null
        val size = when {
            tokens.codecPackSizeBytes > 0 -> tokens.codecPackSizeBytes
            tokens.codecPackSizeMb > 0 ->
                tokens.codecPackSizeMb.toLong() * 1024 * 1024
            else -> 0L
        }
        return Pack(named ?: supportedAbis.firstOrNull() ?: "",
            tokens.codecPackUrl, size, tokens.codecPackSha256,
            tokens.codecPackSignature)
    }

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
        supportedAbis: List<String> = KNOWN_ABIS,
    ): Action {
        if (bundledAvailable) return Action.NONE
        // Never download an unverifiable or wrong-ABI pack: panel
        // must give https URL + sha256 + version for this phone ABI.
        val pack = selectPack(tokens, supportedAbis)
        if (!tokens.codecPackEnabled || pack == null ||
            pack.signature.isBlank() ||
            tokens.codecPackVersion <= 0 ||
            !pack.url.startsWith("https://")
        ) {
            return Action.NONE
        }
        val present = local.installedVersion > 0
        val expectedBytes = pack.sizeBytes
        val action = when {
            !present -> Action.REQUEST_DOWNLOAD
            !local.sha256Ok || !local.signatureOk -> Action.REPAIR
            // An older verified pack legitimately has a different size
            // than the new pack: that is an update, not corruption.
            local.installedVersion < tokens.codecPackVersion ->
                Action.UPDATE
            expectedBytes > 0L && local.sizeBytes != expectedBytes ->
                Action.REPAIR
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
        expectedSha256.isNotBlank() &&
            expectedSha256.equals(actualSha256, ignoreCase = true) &&
            expectedSizeBytes > 0 && expectedSizeBytes == actualSizeBytes &&
            signaturePresent && signatureValid

    /** Resume offset: keep partial file, ask server for the rest. */
    fun resumeOffset(partialBytes: Long, totalBytes: Long): Long =
        if (partialBytes in 1 until totalBytes) partialBytes else 0L
}
