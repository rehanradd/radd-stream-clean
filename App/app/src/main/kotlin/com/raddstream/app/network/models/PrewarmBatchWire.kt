package com.raddstream.app.network.models

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

/**
 * POST /api/v2/prewarm/batch (24 Dec 2026): ONE call asks the
 * server for the best+2 ranked recipes of every visible /
 * surrounding title on Home, Search and Detail More-Like, in
 * tap-probability order, instead of one POST /api/v2/play per
 * title (live measure: 12 titles 203,163 raw / 8,948 gzip warm
 * ~60 ms batch vs 278,252 raw / ~475 ms twelve plays vs 587,819
 * old server-chosen prewarm). Recipes ride the same 58-key
 * universal frame as /play, so [WireRecipe] parses them as-is.
 *
 * Caps are shrink-only client-side: the server enforces
 * Wi-Fi 24 items / 384 KiB and mobile 12 / 160 KiB; the client
 * may ask for less (Data Saver), never more. The answer carries
 * an ETag + ttl_seconds (120): re-asking the same ranked set
 * inside the TTL answers 304 with zero body bytes, and the
 * shelf entries' expiry extends. An old server without the
 * route answers 404 — the caller then falls back to the old
 * per-title /play warm path, unchanged.
 */
data class PrewarmBatchRequest(
    @SerializedName("network_type")
    val networkType: String,
    val quality: String? = null,
    @SerializedName("max_items")
    val maxItems: Int,
    @SerializedName("max_bytes")
    val maxBytes: Int,
    val items: List<PrewarmBatchRequestItem>,
)

data class PrewarmBatchRequestItem(
    @SerializedName("title_id")
    val titleId: Long,
    val priority: Double,
    val probability: Double,
)

data class PrewarmBatchResponse(
    val ok: Boolean = false,
    val success: Boolean = false,
    val items: List<PrewarmBatchItem> = emptyList(),
    @SerializedName("item_count")
    val itemCount: Int? = null,
    val requested: Int? = null,
    val truncated: Boolean? = null,
    @SerializedName("ttl_seconds")
    val ttlSeconds: Long? = null,
    @SerializedName("server_time")
    val serverTime: Long? = null,
    val bytes: Long? = null,
    // Expiry/counts/envelope the backend sends beside ttl:
    // absent stays unknown; counts shape is server-owned, so
    // it rides as JsonElement values, never a parse crash.
    @SerializedName("expires_at")
    val expiresAt: Long? = null,
    @SerializedName("recipe_count")
    val recipeCount: Int? = null,
    @SerializedName("returned_count")
    val returnedCount: Int? = null,
    @SerializedName("total_recipes")
    val totalRecipes: Int? = null,
    val counts: Map<String, JsonElement> = emptyMap(),
    val reason: String? = null,
    val code: String? = null,
    @SerializedName(value = "retry_after", alternate = ["retry_after_seconds"])
    val retryAfter: Long? = null,
    @SerializedName("request_id")
    val requestId: String? = null,
) {
    // Server expiry wins; else server_time + ttl; else unknown.
    fun effectiveExpiresAt(): Long? =
        expiresAt?.takeIf { it > 0 }
            ?: serverTime?.takeIf { it > 0 }?.let { start ->
                ttlSeconds?.takeIf { it > 0 }?.let { start + it }
            }
}

data class PrewarmBatchItem(
    @SerializedName("title_id")
    val titleId: Long? = null,
    /** The unit the recipes mint: first unit of the title
     *  (movie unit, or S1E1). Same id space as a v2 print's
     *  releaseId — the shelf is only used when they match. */
    @SerializedName("unit_id")
    val unitId: Long? = null,
    val priority: Double? = null,
    val probability: Double? = null,
    val recipes: List<WireRecipe> = emptyList(),
    @SerializedName("recommended_recipe_id")
    val recommendedRecipeId: String? = null,
    @SerializedName("has_more_recipes")
    val hasMoreRecipes: Boolean? = null,
    @SerializedName("total_recipes")
    val totalRecipes: Int? = null,
    /** Every recipe conditional/unproven: labelled by the
     *  server, never shelved or minted as proven here. */
    @SerializedName("sole_conditional")
    val soleConditional: Boolean? = null,
    @SerializedName("serving_status")
    val servingStatus: String? = null,
    @SerializedName("expires_at")
    val expiresAt: Long? = null,
    @SerializedName("recipe_count")
    val recipeCount: Int? = null,
    val band: String? = null,
    val reason: String? = null,
    val code: String? = null,
)
