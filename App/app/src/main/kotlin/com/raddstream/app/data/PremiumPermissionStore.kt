package com.raddstream.app.data

/**
 * Signed premium_permission token (backend premium_locks): minted
 * on play/download-prepare answers for a premium viewer on locked
 * content, bound to title/unit/season/episode/quality/action/
 * device/session, TTL 900s. The app stores it in memory only and
 * presents it as ?premium_permission= on our own stream/download/
 * resolve doors — the doors whose requests carry no Authorization
 * header (player/download engine follow the 302).
 *
 * Presenting a misbound token REFUSES even a premium viewer
 * (backend verify_permission), so presentation is exact-match
 * only: same action, payload quality present and equal to the
 * URL quality band, prem=1, unexpired. Auto quality (payload
 * quality null) is never presented — the VIP pass carries that
 * entitlement and a null-quality token would mismatch the copy
 * band server-side. The payload is decoded, never trusted: the
 * server verifies the HMAC; a forged payload only refuses itself.
 */
object PremiumPermissionStore {
    data class Binding(
        val token: String,
        val action: String,
        val quality: String?,
        val expiresAtMs: Long,
    )

    private val bindings = mutableListOf<Binding>()

    @Synchronized
    fun store(token: String?, nowMs: Long = System.currentTimeMillis()) {
        val clean = token?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val binding = decode(clean, nowMs) ?: return
        bindings.removeAll { it.token == clean || it.expiresAtMs <= nowMs }
        bindings += binding
        while (bindings.size > 8) bindings.removeAt(0)
    }

    @Synchronized
    fun clear() = bindings.clear()

    /** Token to present for [url], or null to present nothing. */
    @Synchronized
    fun tokenFor(
        url: String,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        if (url.contains("premium_permission=")) return null
        val action = when {
            url.contains("/api/v1/stream") -> "play"
            url.contains("/api/v2/resolve/") -> "play"
            url.contains("/api/v1/download") -> "download"
            else -> return null
        }
        val urlQuality = url.substringAfter("quality=", "")
            .substringBefore("&").trim()
            .let { normalizeQuality(it) } ?: return null
        bindings.removeAll { it.expiresAtMs <= nowMs }
        return bindings.lastOrNull {
            it.action == action && it.quality == urlQuality
        }?.token
    }

    internal fun decode(token: String, nowMs: Long): Binding? {
        val parts = token.split(".")
        if (parts.size != 3 || parts[0] != "v1") return null
        val payload = runCatching {
            val raw = java.util.Base64.getUrlDecoder().decode(
                parts[1] + "=".repeat((4 - parts[1].length % 4) % 4),
            )
            com.google.gson.JsonParser.parseString(
                String(raw, Charsets.UTF_8),
            ).asJsonObject
        }.getOrNull() ?: return null
        if (payload.get("prem")?.takeIf { it.isJsonPrimitive }
                ?.asInt != 1
        ) return null
        val action = payload.get("action")?.takeIf {
            it.isJsonPrimitive && it.asJsonPrimitive.isString
        }?.asString?.trim()?.lowercase()
            ?.takeIf { it == "play" || it == "download" } ?: return null
        val quality = payload.get("quality")?.takeIf {
            it.isJsonPrimitive && it.asJsonPrimitive.isString
        }?.asString?.let { normalizeQuality(it) }
        val expSec = payload.get("exp")?.takeIf { it.isJsonPrimitive }
            ?.let { runCatching { it.asLong }.getOrNull() } ?: 0L
        // 30s skew: never present a token about to expire.
        val expiresAtMs = expSec * 1000L - 30_000L
        if (expiresAtMs <= nowMs) return null
        return Binding(token, action, quality, expiresAtMs)
    }

    internal fun normalizeQuality(raw: String): String? {
        val digits = raw.trim().lowercase().removeSuffix("p")
        val height = digits.toIntOrNull()?.takeIf { it in 100..4320 }
            ?: return null
        return "${height}p"
    }
}
