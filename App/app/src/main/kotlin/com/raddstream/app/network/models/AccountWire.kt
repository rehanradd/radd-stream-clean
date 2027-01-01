package com.raddstream.app.network.models

import com.google.gson.annotations.SerializedName
import com.raddstream.app.data.PlaybackBeacon

/*
 * ─────────────────────────────────────────────────────────────────────────────
 *  SYNC-ACCOUNT WIRE MODELS — the OPTIONAL cross-device surface.
 * ─────────────────────────────────────────────────────────────────────────────
 * Contract owner is `Fast_Fetch/accounts_api.py`; every shape below is a field-for-field
 * map of what that edge actually serialises, verified against it rather than against a
 * design note:
 *
 *   POST api/v2/account                     -> account{created, created_at, sync_key?}
 *   POST api/v2/account/anonymous           -> account{created, reissued, first_seen_at,
 *                                                      trial_expires_at,
 *                                                      trial_seconds_remaining, vip_until, sync_key?}
 *   POST api/v2/account/profile-link        -> profile{linked, name, phone, bonus_granted, vip_until}
 *   GET  api/v2/account                     -> account{created_at, last_seen_at}
 *   POST api/v2/account/revoke              -> {revoked}
 *   GET  api/v2/account/favorites?limit=n   -> {favorites[], count}
 *   POST api/v2/account/favorites           -> {favorite}
 *   POST api/v2/account/favorites/remove    -> {removed}
 *   GET  api/v2/account/progress?limit=n    -> {progress[], count}
 *   POST api/v2/account/progress            -> {progress}
 *   POST api/v2/account/progress/remove     -> {removed}
 *   POST api/v2/account/payment             -> payment{payment_id, status, plan, amount_pkr, method, submitted_at}
 *   GET  api/v2/account/entitlement         -> entitlement{vip, vip_until, pending}
 *   POST api/v2/account/downloads/claim     -> claim{claim_id, allowed, mode, used, limit}
 *   (Coins/share removed 23 Dec 2026 by owner decision: no coin
 *   wire models are decoded; a served coins key is ignored.)
 *
 * THREE THINGS THESE MODELS ENFORCE, because the server cannot enforce them for us:
 *
 *  1. A work is named by `work_ref` and by nothing else. That handle is minted by the
 *     server and reaches this app only inside a catalog payload; a raw title, a row id
 *     or a `work_key` sent here is refused with a 400 by `_target()`. So every request
 *     body below takes a ref, and nothing in this app can build a ref itself.
 *  2. `sync_key` exists on exactly two responses: the one that mints an account, and the trial
 *     route's reissue when the account a known device pointed at has been revoked or pruned. The
 *     server cannot hand it back a second time for the same account (it stores only a hash), so a
 *     model that looked like it could be refreshed would be a lie.
 *  3. Provenance (App/AGENTS.md, root AGENTS.md): no type here carries a site, hoster or
 *     upstream address, and `code`/`detail` from a refusal are never rendered. A refusal
 *     is answered to the viewer in our own words — the server's `detail` string is not a
 *     user-facing message and is not echoed into the UI or a log.
 *
 * Numbers: the ledger stores SQLite REAL columns, so every timestamp and second count is
 * a `Double` here (`added_at`, `client_updated_at`, `position_seconds`). Modelling them as
 * `Long` would truncate a resume point to a whole second for no reason.
 */

/** Body of POST api/v2/account. An empty object creates; a known key imports it. */
data class AccountCreateRequest(
    @SerializedName("sync_key") val syncKey: String? = null,
)

/** The creation answer. `sync_key` is non-null exactly once, when `created` is true. */
data class AccountCreated(
    val created: Boolean = false,
    @SerializedName("created_at") val createdAt: Double? = null,
    @SerializedName("last_seen_at") val lastSeenAt: Double? = null,
    @SerializedName("sync_key") val syncKey: String? = null,
)

data class AccountCreateResponse(
    val account: AccountCreated? = null,
)

/**
 * Body of POST api/v2/account/anonymous. `device_id` and nothing else, by the server's design:
 * `accounts_api.py:494` says a client that could set its own trial length would be a client that
 * sets its own price, and the same route ignores a body `account_id` rather than refusing it so as
 * not to advertise which field is interesting. There is therefore no field here to add later.
 */
data class DeviceTrialRequest(
    @SerializedName("device_id") val deviceId: String,
)

/**
 * The trial answer. `created` and `reissued` are the two bits that say whether this response is
 * the last moment the plaintext key exists, and `trial_seconds_remaining` is the server's own
 * countdown — the app displays that number and never computes one from a local clock.
 *
 * `trial_expires_at` is carried because the ledger publishes it, and is deliberately unread here:
 * turning it into "days left" would be a subtraction against a wall clock the viewer controls.
 */
data class DeviceTrialGrant(
    val created: Boolean = false,
    val reissued: Boolean = false,
    @SerializedName("first_seen_at") val firstSeenAt: Double = 0.0,
    @SerializedName("trial_expires_at") val trialExpiresAt: Double = 0.0,
    @SerializedName("trial_seconds_remaining") val trialSecondsRemaining: Double? = null,
    @SerializedName("vip_until") val vipUntil: Double = 0.0,
    @SerializedName("sync_key") val syncKey: String? = null,
)

data class DeviceTrialResponse(
    val account: DeviceTrialGrant? = null,
)

/**
 * Body of POST api/v2/account/profile-link — the three values the server stores, and the phone is
 * data, not a credential.
 *
 * There is no `account_id` field, and adding one would change nothing: the route takes the account
 * from the bearer sync key and ignores that field on purpose. There is no `sync_key` field either,
 * because this call is authenticated with it.
 */
data class ProfileLinkRequest(
    @SerializedName("name") val name: String,
    @SerializedName("phone") val phone: String,
    @SerializedName("pin") val pin: String,
)

/**
 * The linked profile, returned to the caller that already proved it holds the key. No hash, no
 * salt, no iteration count: `accounts_api.py:291` refuses to publish them because a wire-tap on
 * this plain-HTTP host could then try PINs offline. `bonus_granted` is the one-day extension, and
 * it is false on every call after the first — the ledger grants it once per account via
 * `linked_at`, which is also why replaying this request is safe.
 */
data class LinkedProfile(
    val linked: Boolean = false,
    @SerializedName("name") val name: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("bonus_granted") val bonusGranted: Boolean = false,
    @SerializedName("vip_until") val vipUntil: Double = 0.0,
)

data class ProfileLinkResponse(
    val profile: LinkedProfile? = null,
)

/** GET api/v2/account — the read-back that proves a stored key still works. */
data class AccountInfo(
    @SerializedName("created_at") val createdAt: Double? = null,
    @SerializedName("last_seen_at") val lastSeenAt: Double? = null,
)

data class AccountInfoResponse(
    val account: AccountInfo? = null,
)

data class RevokedResponse(
    val revoked: Boolean = false,
)

data class RemovedResponse(
    val removed: Boolean = false,
)

/** One saved favorite. There is no title here — the server stores handles, not metadata. */
data class FavoriteEntry(
    @SerializedName("work_ref") val workRef: String? = null,
    @SerializedName("season_number") val seasonNumber: Int = 0,
    @SerializedName("episode_number") val episodeNumber: Int = 0,
    @SerializedName("added_at") val addedAt: Double = 0.0,
)

data class FavoritesResponse(
    val favorites: List<FavoriteEntry> = emptyList(),
    val count: Int = 0,
)

data class FavoriteWriteResponse(
    val favorite: FavoriteEntry? = null,
)

/** Body of both favorite writes. The whole-work scope is season 0, episode 0. */
data class FavoriteRequest(
    @SerializedName("work_ref") val workRef: String,
    @SerializedName("season_number") val seasonNumber: Int = 0,
    @SerializedName("episode_number") val episodeNumber: Int = 0,
)

/** One resume point. `clientUpdatedAt` is the clock this app chose, and the merge key. */
data class ProgressEntry(
    @SerializedName("work_ref") val workRef: String? = null,
    @SerializedName("season_number") val seasonNumber: Int = 0,
    @SerializedName("episode_number") val episodeNumber: Int = 0,
    @SerializedName("position_seconds") val positionSeconds: Double = 0.0,
    @SerializedName("duration_seconds") val durationSeconds: Double = 0.0,
    @SerializedName("client_updated_at") val clientUpdatedAt: Double = 0.0,
    @SerializedName("updated_at") val updatedAt: Double? = null,
)

data class ProgressResponse(
    val progress: List<ProgressEntry> = emptyList(),
    val count: Int = 0,
)

data class ProgressWriteResponse(
    val progress: ProgressEntry? = null,
    /** False when the server kept what it already had: our stamp was not newer. */
    val applied: Boolean? = null,
)

/** Body of both progress writes. Position and duration are seconds, not milliseconds. */
data class ProgressRequest(
    @SerializedName("work_ref") val workRef: String,
    @SerializedName("season_number") val seasonNumber: Int = 0,
    @SerializedName("episode_number") val episodeNumber: Int = 0,
    @SerializedName("position_seconds") val positionSeconds: Double = 0.0,
    @SerializedName("duration_seconds") val durationSeconds: Double = 0.0,
    @SerializedName("client_updated_at") val clientUpdatedAt: Double = 0.0,
    /**
     * Tracking A: the anonymous totals this install counted since the last
     * report (playback attempts, buffer failures, errors, crashes, rewarded
     * completions — the server's `CLIENT_FIELDS` vocabulary
     * and nothing else). Null means "nothing to report": Gson omits nulls,
     * so a viewer who declined totals sends a body byte-identical to the one
     * before this field existed, and the server folds a present block into
     * its per-day counters. Never a title, a query, or an identifier.
     */
    @SerializedName("usage") val usage: Map<String, Int>? = null,
    /**
     * The playback beacon: one finished session per entry, at most 20 — the
     * server's per-submission cap. Same ride, same law as [usage]: null
     * means "nothing to report", Gson omits it, and a viewer who declined
     * analytics sends a body byte-identical to the one before this field
     * existed. The server resolves each entry's opaque handle to a host
     * from its own ledger and stores only per-(host × network) counters.
     */
    @SerializedName("playback_beacon") val playbackBeacon: List<PlaybackBeacon>? = null,
)

/** Body of POST api/v2/playback/beacon: beacons only, nothing else. */
/**
 * Body of POST api/v2/crash-report (29 Dec 2026): anonymous crash
 * facts only. No account, install/device id, title, query or URL.
 */
data class CrashReportWire(
    @SerializedName("kind") val kind: String,
    @SerializedName("crash_time_ms") val crashTimeMs: Long,
    @SerializedName("app_version") val appVersion: String,
    @SerializedName("version_code") val versionCode: Int,
    @SerializedName("android_sdk") val androidSdk: Int,
    @SerializedName("device_class") val deviceClass: String,
    @SerializedName("thread") val thread: String,
    @SerializedName("stack") val stack: String,
    @SerializedName("breadcrumbs") val breadcrumbs: List<String>,
)

/**
 * Receipt of POST api/v2/crash-report (backend live 31 Dec 2026):
 * {"ok":true,"id":"YYYYMMDD-<16hex>","fingerprint":"<16hex>",
 * "duplicate":false}; duplicate=true on an idempotent retry of a
 * report the server already stored. The uploader marks a report
 * sent ONLY when ok==true parses from the body — a bare 2xx (e.g.
 * a captive-portal/proxy page) must never eat the queue entry.
 */
data class CrashReportReceipt(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("id") val id: String? = null,
    @SerializedName("fingerprint") val fingerprint: String? = null,
    @SerializedName("duplicate") val duplicate: Boolean = false,
)

/**
 * Body of POST api/v2/host-debug/report — INTERNAL testing only.
 * User taps Run, then Upload (or consents auto-upload on debug page).
 * Report text is pre-sanitized in-app: header/cookie NAMES only, file
 * host+extension only, never signed URLs, tokens, or cookie values.
 * Backend stores by run_id for operator polling from Frankfurt;
 * no SSH into phone, no remote code execution.
 */
data class HostDebugReportWire(
    @SerializedName("run_id") val runId: String,
    @SerializedName("started_at_ms") val startedAtMs: Long,
    @SerializedName("app_version") val appVersion: String,
    @SerializedName("version_code") val versionCode: Int,
    @SerializedName("android_sdk") val androidSdk: Int,
    @SerializedName("device") val device: String,
    @SerializedName("network") val network: String,
    @SerializedName("config_summary") val configSummary: String,
    @SerializedName("report") val report: String,
    @SerializedName("truncated") val truncated: Boolean,
)

data class HostDebugReportResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("run_id") val runId: String? = null,
    @SerializedName("stored_bytes") val storedBytes: Int = 0,
)

/**
 * GET api/v2/host-debug/recipe — INTERNAL debug-door seed recipe
 * for one exact (host, release). Auth is the signed short-lived
 * seed token from host_debug config (operator knob gated), never
 * an operator secret in the APK. debug_only truth rides along:
 * a minted debug recipe is diagnostics evidence, never host
 * proof and never user serving.
 */
data class HostDebugSeedRecipeResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("debug_only") val debugOnly: Boolean = false,
    val auth: String? = null,
    val host: String? = null,
    @SerializedName("work_id") val workId: Long? = null,
    @SerializedName("release_id") val releaseId: Long? = null,
    val title: String? = null,
    val recipe: WireRecipe? = null,
    val recipes: List<WireRecipe> = emptyList(),
    val error: String? = null,
    val reason: String? = null,
)

/** Repository result: HTTP truth + recipe or honest reason. */
data class HostDebugSeedRecipeResult(
    val httpCode: Int,
    val recipe: WireRecipe?,
    val reason: String?,
)

/** Error-body reason/error code only (never body text in logs). */
fun hostDebugSeedErrorReason(json: String?): String? {
    if (json.isNullOrBlank()) return null
    val reason = Regex("\"reason\"\\s*:\\s*\"([a-z0-9_]{1,60})\"")
        .find(json)?.groupValues?.get(1)
    if (reason != null) return reason
    return Regex("\"error\"\\s*:\\s*\"([a-z0-9_]{1,60})\"")
        .find(json)?.groupValues?.get(1)
}

data class PlaybackBeaconBatch(
    @SerializedName("playback_beacon")
    val playbackBeacon: List<PlaybackBeacon>,
)

/**
 * Body of POST api/v2/account/payment — the whole claim a viewer can make.
 *
 * There is no amount field and there must never be one: the server prices the plan
 * itself (`payments.submit_payment` looks the amount up and answers 400 to any body
 * that carries one), so a client cannot negotiate its own membership. `tid` is the
 * transaction reference from the confirmation SMS, sent as one alphanumeric token
 * because the server matches it against the method's shape with no whitespace.
 */
data class PaymentRequest(
    @SerializedName("plan") val plan: String,
    @SerializedName("method") val method: String,
    @SerializedName("tid") val tid: String,
)

/**
 * The receipt a filed claim comes back as. `status` is `pending` — the operator's
 * queue, not a verdict — and the TID is deliberately absent: the response carries
 * every other field of the request and not the one thing a shoulder-surfing screen
 * could read.
 */
data class PaymentReceipt(
    @SerializedName("payment_id") val paymentId: Int = 0,
    val status: String? = null,
    val plan: String? = null,
    @SerializedName("amount_pkr") val amountPkr: Int = 0,
    val method: String? = null,
    @SerializedName("submitted_at") val submittedAt: Double = 0.0,
)

data class PaymentSubmitResponse(
    val payment: PaymentReceipt? = null,
)

/**
 * Body of POST /api/v2/payments/manual/submit (manual JazzCash /
 * Easypaisa / Raast checking). Unlike the old TID-only claim, this
 * contract carries the exact amount the screen quoted, who sent it,
 * when, and the payment screenshot as base64 JPEG (compressed on the
 * phone to at most 2 MB before encoding). The server still decides:
 * a filed row is `pending` until a human approves it, and nothing in
 * this body can unlock Premium by itself.
 */
data class ManualPaymentRequest(
    @SerializedName("plan") val plan: String,
    @SerializedName("method") val method: String,
    @SerializedName("tid") val tid: String,
    @SerializedName("amount_pkr") val amountPkr: Int,
    @SerializedName("sender_number") val senderNumber: String,
    @SerializedName("sender_name") val senderName: String,
    /** ISO-8601 with offset, e.g. 2027-01-02T01:30:00+05:00. */
    @SerializedName("paid_at") val paidAt: String,
    @SerializedName("screenshot_base64") val screenshotBase64: String,
)

/**
 * One manual-payment row as GET /api/v2/payments/manual/mine returns
 * it. Field spellings are read tolerantly (id/payment_id,
 * created_at/submitted_at, note/reason/rejection_reason) because the
 * backend lane is landing in parallel; unknown extra keys are ignored
 * by Gson. `status` is one of pending / approved / rejected /
 * refunded / expired — anything else is shown as-is, never guessed.
 * Date fields stay strings: the server may send ISO text or epoch
 * seconds, and the screen formats either without inventing a date.
 */
data class ManualPaymentItem(
    val id: Long = 0L,
    @SerializedName("payment_id") val paymentId: Long = 0L,
    val plan: String? = null,
    val method: String? = null,
    val tid: String? = null,
    @SerializedName("amount_pkr") val amountPkr: Int = 0,
    @SerializedName("sender_number") val senderNumber: String? = null,
    @SerializedName("sender_name") val senderName: String? = null,
    @SerializedName("paid_at") val paidAt: String? = null,
    val status: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("submitted_at") val submittedAt: String? = null,
    @SerializedName("reviewed_at") val reviewedAt: String? = null,
    val note: String? = null,
    val reason: String? = null,
    @SerializedName("rejection_reason") val rejectionReason: String? = null,
) {
    val rowId: Long get() = if (id > 0L) id else paymentId
    val statusWire: String get() = status?.trim()?.lowercase().orEmpty()
    val displayNote: String?
        get() = listOf(rejectionReason, reason, note)
            .firstOrNull { !it.isNullOrBlank() }?.trim()
    val submittedWire: String?
        get() = listOf(createdAt, submittedAt, paidAt)
            .firstOrNull { !it.isNullOrBlank() }?.trim()
}

/**
 * POST /api/v2/payments/manual/submit answer. The row may arrive
 * nested under `payment` or flat at the top level; [resolved]
 * accepts either and returns null when neither carries a row, so a
 * body we cannot read is never reported as a filed payment.
 */
data class ManualPaymentSubmitResponse(
    val success: Boolean? = null,
    val payment: ManualPaymentItem? = null,
    val id: Long = 0L,
    @SerializedName("payment_id") val paymentId: Long = 0L,
    val status: String? = null,
    val plan: String? = null,
    val method: String? = null,
    @SerializedName("amount_pkr") val amountPkr: Int = 0,
) {
    fun resolved(): ManualPaymentItem? {
        payment?.let { if (it.rowId > 0L || !it.status.isNullOrBlank()) return it }
        if (id > 0L || paymentId > 0L || !status.isNullOrBlank()) {
            return ManualPaymentItem(
                id = id, paymentId = paymentId, status = status,
                plan = plan, method = method, amountPkr = amountPkr,
            )
        }
        return null
    }
}

/** GET /api/v2/payments/manual/mine answer: list under payments/items/data. */
data class ManualPaymentsResponse(
    val success: Boolean? = null,
    val payments: List<ManualPaymentItem>? = null,
    val items: List<ManualPaymentItem>? = null,
    val data: List<ManualPaymentItem>? = null,
) {
    @Suppress("UNCHECKED_CAST")
    fun resolved(): List<ManualPaymentItem> =
        listOf(payments, items, data)
            .firstOrNull { it != null }
            ?.let { (it as List<ManualPaymentItem?>).filterNotNull() }
            ?: emptyList()
}

/**
 * GET api/v2/account/entitlement — "am I VIP yet?".
 *
 * `vip` is `vip_until > now` on the SERVER's clock, `vip_until` is its expiry in epoch
 * seconds, and `pending` means a claim exists that nobody has closed. Both can be true
 * at once after a late renewal, so a screen that shows one must not hide the other.
 * Nothing here is derived from a rewarded pass: a device-local pass is not a server
 * entitlement and cannot become one by being stored.
 *
 * Named apart from `CatalogV2`'s `Entitlement` on purpose: that one is a catalog row's licence
 * for one work (free or paid, ownership, price), this one is the account's membership over
 * every work. Two different questions under one name would be worse than two names.
 */
data class AccountEntitlement(
    val vip: Boolean = false,
    @SerializedName("vip_until") val vipUntil: Double = 0.0,
    val pending: Boolean = false,
    @SerializedName("vip_cancelled_at") val vipCancelledAt: Double? = null,
)

data class EntitlementResponse(
    val entitlement: AccountEntitlement? = null,
)

/** Body of POST api/v2/account/cancel. Reason is optional. */
data class AccountCancelRequest(
    val reason: String? = null,
)

/** The cancel response from POST api/v2/account/cancel. */
data class AccountCancelResponse(
    val cancelled: Boolean = false,
    @SerializedName("vip_until") val vipUntil: Double = 0.0,
    @SerializedName("cancelled_at") val cancelledAt: Double = 0.0,
)

/**
 * GET /api/v2/account/vip-pass — the capability a URL can carry (Session 123).
 *
 * The player and the download engine follow the redirector's 302 outside this
 * process, so an `Authorization` header cannot ride along: the pass is the
 * only way an entitled account reaches the bypass it paid for. It carries
 * one expiry instant and no user id, price or payment detail, so a leaked
 * pass reveals nothing about a person — and because there is no revocation
 * list the window stays short (6h, capped at the membership end), so the app
 * re-asks when it refreshes its entitlement. The app never mints, extends or
 * guesses a pass; it only reads what this answer says.
 */
data class VipPassResponse(
    val pass: String? = null,
    @SerializedName("expires_at") val expiresAt: Double = 0.0,
    @SerializedName("membership_until") val membershipUntil: Double = 0.0,
)

/** The ad cadence `GET /api/v2/account/overview` publishes: last slot times and the poster cursor. */
data class AccountCadenceState(
    @SerializedName("last_preroll_at") val lastPrerollAt: Double = 0.0,
    @SerializedName("last_app_open_at") val lastAppOpenAt: Double = 0.0,
    @SerializedName("native_poster_cursor") val nativePosterCursor: Int = 0,
)

/**
 * The RFC 9457 refusal body (API_V2.md §16.4). Read for `code`, `status` and
 * `retryAfter` only: `detail` is server prose about a handle, never a sentence a
 * viewer is shown, so it is deliberately not exposed past the classifier.
 */
data class AccountProblem(
    val status: Int = 0,
    val code: String? = null,
    val detail: String? = null,
    @SerializedName("retry_after") val retryAfter: Int = 0,
)

/**
 * Server download counting (Jan 2027): POST api/v2/account/downloads/claim.
 *
 * The free-download limit used to live only on this phone, so deleting
 * the app / using a second phone reset it. Now a Free download claims
 * one counted slot from the server BEFORE it is enqueued. The claim
 * names the download by our own opaque handle plus its catalog scope
 * (work/season/episode/band/copy) — never a title, never an upstream
 * address, and a pasted direct link is never claimed at all (it is
 * counted locally only; its address must not leave the phone).
 *
 * `idempotency_key` is minted once per download identity and persisted
 * on the phone before the first call, so a retry / resume / undo of
 * the same download re-presents the same key and the server dedupes
 * it instead of counting one download twice.
 *
 * Rollout is shadow-first: while the server answers `mode: "shadow"`
 * the claim is recorded server-side but a would-be denial must NOT
 * block the download ([DownloadClaimVerdict.SHADOW_PROCEED]). Only an
 * enforcing denial blocks, and it answers with the Premium sheet.
 * Field aliases are read tolerantly (flat or nested under `claim` /
 * `download_claim`) so a server wording change cannot crash or
 * silently un-gate the door; an answer that names neither allow nor
 * deny is unavailable, never guessed as allowed.
 */
data class DownloadClaimScopeWire(
    @SerializedName("post_id") val postId: Int? = null,
    @SerializedName("work_id") val workId: Long? = null,
    @SerializedName("work_ref") val workRef: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val band: String? = null,
    @SerializedName("copy_id") val copyId: Long? = null,
)

/**
 * One claimed scope in the backend's own claim shape
 * (`_dl_parse_items` reads items[]/title_id/season_number/
 * episode_number/quality only). The flat post_id/work_id/season/
 * episode/band fields below are NOT read by the claim door: a
 * claim without items[] was refused 400 invalid_download_claim,
 * and that deny-shaped error (can_download=false, mode named
 * download_counting_mode) was misread as an enforcing limit
 * denial — "Free downloads are full" at 0 downloads, in shadow.
 */
data class DownloadClaimItemWire(
    @SerializedName("title_id") val titleId: Long,
    @SerializedName("season_number") val seasonNumber: Int? = null,
    @SerializedName("episode_number") val episodeNumber: Int? = null,
    val quality: String? = null,
)

/** Body of POST api/v2/account/downloads/claim. */
data class DownloadClaimRequest(
    @SerializedName("idempotency_key") val idempotencyKey: String,
    /** Our own opaque stream handle — the download's identity. */
    val handle: String,
    @SerializedName("stream_id") val streamId: String,
    val scope: DownloadClaimScopeWire,
    @SerializedName("post_id") val postId: Int? = null,
    @SerializedName("work_id") val workId: Long? = null,
    @SerializedName("work_ref") val workRef: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val band: String? = null,
    @SerializedName("copy_id") val copyId: Long? = null,
    /** This phone's counted downloads + the admin limit, for shadow comparison. */
    @SerializedName("local_count") val localCount: Int? = null,
    @SerializedName("free_limit") val freeLimit: Int? = null,
    /** F1 probe: local gate already refused; record verdict only. */
    val probe: Boolean? = null,
    /** Backend claim shape; without it the door cannot name a scope. */
    val items: List<DownloadClaimItemWire>? = null,
)

/** Body of POST api/v2/download/state claim lifecycle (F2). */
data class DownloadStateRequest(
    @SerializedName("claim_id") val claimId: String,
    /** confirmed|downloading|paused|completed|failed|deleted */
    val status: String,
)

/** The claim block, flat on the claim answer or nested in prepare. */
data class DownloadClaimBlock(
    @SerializedName(value = "claim_id", alternate = ["id"])
    val claimId: String? = null,
    val allowed: Boolean? = null,
    val granted: Boolean? = null,
    val claimed: Boolean? = null,
    val accepted: Boolean? = null,
    @SerializedName("can_download") val canDownload: Boolean? = null,
    @SerializedName("would_deny") val wouldDeny: Boolean? = null,
    val decision: String? = null,
    val status: String? = null,
    /** "shadow" while counting rolls out; "enforce" once it gates.
     * Deny payloads name it download_counting_mode, not mode. */
    @SerializedName(
        value = "mode",
        alternate = ["download_counting_mode", "counting_mode"],
    )
    val mode: String? = null,
    val enforcement: String? = null,
    val shadow: Boolean? = null,
    @SerializedName(value = "used", alternate = ["count", "claimed_count"])
    val used: Int? = null,
    @SerializedName(value = "limit", alternate = ["free_limit"])
    val limit: Int? = null,
    @SerializedName("idempotency_key") val idempotencyKey: String? = null,
    val code: String? = null,
    val reason: String? = null,
    val scope: DownloadClaimScopeWire? = null,
) {
    val isShadow: Boolean
        get() = shadow == true ||
            mode?.trim()?.lowercase() == "shadow" ||
            enforcement?.trim()?.lowercase() == "shadow"

    /** F5 kill switch: counting off is an explicit allow. */
    val isOff: Boolean
        get() = mode?.trim()?.lowercase() == "off" ||
            enforcement?.trim()?.lowercase() == "off" ||
            status?.trim()?.lowercase() == "not_counted"

    val explicitlyAllowed: Boolean
        get() = allowed == true || granted == true || claimed == true ||
            accepted == true || canDownload == true ||
            decision?.trim()?.lowercase() in
                setOf("allow", "allowed", "granted", "claimed", "accepted", "ok") ||
            status?.trim()?.lowercase() in
                setOf("granted", "claimed", "accepted", "allowed", "active")

    val explicitlyDenied: Boolean
        get() = allowed == false || granted == false || claimed == false ||
            accepted == false || canDownload == false || wouldDeny == true ||
            decision?.trim()?.lowercase() in
                setOf("deny", "denied", "refused", "limit_reached", "premium_required") ||
            status?.trim()?.lowercase() in
                setOf("denied", "refused", "limit_reached") ||
            code?.trim()?.lowercase()?.let {
                it.contains("download_limit") || it.contains("premium_required") ||
                    it == "limit_reached"
            } == true
}

/** Answer of POST api/v2/account/downloads/claim (flat and/or nested). */
data class DownloadClaimResponse(
    val ok: Boolean? = null,
    @SerializedName(value = "claim_id", alternate = ["id"])
    val claimId: String? = null,
    val allowed: Boolean? = null,
    val granted: Boolean? = null,
    val claimed: Boolean? = null,
    val accepted: Boolean? = null,
    @SerializedName("can_download") val canDownload: Boolean? = null,
    @SerializedName("would_deny") val wouldDeny: Boolean? = null,
    val decision: String? = null,
    val status: String? = null,
    @SerializedName(
        value = "mode",
        alternate = ["download_counting_mode", "counting_mode"],
    )
    val mode: String? = null,
    val enforcement: String? = null,
    val shadow: Boolean? = null,
    @SerializedName(value = "used", alternate = ["count", "claimed_count"])
    val used: Int? = null,
    @SerializedName(value = "limit", alternate = ["free_limit"])
    val limit: Int? = null,
    @SerializedName("idempotency_key") val idempotencyKey: String? = null,
    val code: String? = null,
    val reason: String? = null,
    val scope: DownloadClaimScopeWire? = null,
    val claim: DownloadClaimBlock? = null,
    @SerializedName("download_claim") val downloadClaim: DownloadClaimBlock? = null,
) {
    /** One merged block: nested wins field-by-field, flat fills gaps. */
    fun claimBlock(): DownloadClaimBlock {
        val nested = downloadClaim ?: claim
        val flat = DownloadClaimBlock(
            claimId = claimId, allowed = allowed, granted = granted,
            claimed = claimed, accepted = accepted, canDownload = canDownload,
            wouldDeny = wouldDeny, decision = decision, status = status,
            mode = mode, enforcement = enforcement, shadow = shadow,
            used = used, limit = limit, idempotencyKey = idempotencyKey,
            code = code, reason = reason, scope = scope,
        )
        if (nested == null) return flat
        return DownloadClaimBlock(
            claimId = nested.claimId ?: flat.claimId,
            allowed = nested.allowed ?: flat.allowed,
            granted = nested.granted ?: flat.granted,
            claimed = nested.claimed ?: flat.claimed,
            accepted = nested.accepted ?: flat.accepted,
            canDownload = nested.canDownload ?: flat.canDownload,
            wouldDeny = nested.wouldDeny ?: flat.wouldDeny,
            decision = nested.decision ?: flat.decision,
            status = nested.status ?: flat.status,
            mode = nested.mode ?: flat.mode,
            enforcement = nested.enforcement ?: flat.enforcement,
            shadow = nested.shadow ?: flat.shadow,
            used = nested.used ?: flat.used,
            limit = nested.limit ?: flat.limit,
            idempotencyKey = nested.idempotencyKey ?: flat.idempotencyKey,
            code = nested.code ?: flat.code,
            reason = nested.reason ?: flat.reason,
            scope = nested.scope ?: flat.scope,
        )
    }
}

/** What one claim answer means for the enqueue door. Pure. */
enum class DownloadClaimVerdict {
    /** Enforcing allow: enqueue, persist the claim. */
    PROCEED,

    /** Shadow counting: recorded, never blocks — even a would-deny. */
    SHADOW_PROCEED,

    /** Enforcing denial: no enqueue, Premium sheet. */
    DENIED,

    /** No usable verdict (offline, 5xx, unnamed answer): block honestly. */
    UNAVAILABLE,
}

fun downloadClaimVerdict(
    block: DownloadClaimBlock?,
    ok: Boolean? = null,
    httpCode: Int? = null,
): DownloadClaimVerdict {
    if (block?.isOff == true) return DownloadClaimVerdict.PROCEED
    if (block?.isShadow == true) return DownloadClaimVerdict.SHADOW_PROCEED
    // Only a named limit/premium denial is "full". Every backend
    // error payload carries can_download=false, so a bare
    // explicitlyDenied read invalid_download_claim /
    // account_required (400/401, even in shadow before the mode
    // alias above) as an enforcing limit denial at 0 downloads.
    // Those are UNAVAILABLE (blocked, honest words), never full.
    val code = block?.code?.trim()?.lowercase()
    if (code != null && (code.contains("download_limit") ||
            code.contains("premium_locked") ||
            code.contains("premium_required") ||
            code == "limit_reached")
    ) {
        return DownloadClaimVerdict.DENIED
    }
    if (code == null && block?.explicitlyDenied == true) {
        return DownloadClaimVerdict.DENIED
    }
    if (block?.explicitlyAllowed == true) return DownloadClaimVerdict.PROCEED
    // A named claim on an ok answer is an allow even when the server
    // did not repeat the word; a bare ok with no claim names nothing.
    if (ok == true && !block?.claimId.isNullOrBlank()) {
        return DownloadClaimVerdict.PROCEED
    }
    // 402 is the one status that itself means "Premium required".
    if (httpCode == 402) return DownloadClaimVerdict.DENIED
    return DownloadClaimVerdict.UNAVAILABLE
}
