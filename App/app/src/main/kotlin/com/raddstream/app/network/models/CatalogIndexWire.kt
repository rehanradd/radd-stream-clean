package com.raddstream.app.network.models

import com.google.gson.annotations.SerializedName

data class CatalogIndexManifest(
    val ok: Boolean = false,
    val schema: Int = 0,
    val generation: String? = null,
    val count: Int = 0,
    @SerializedName("page_size") val pageSize: Int = 0,
)

data class CatalogIndexItem(
    @SerializedName("work_id") val workId: Long = 0,
    val title: String? = null,
    val year: Int? = null,
    val type: String? = null,
    @SerializedName("poster_url") val posterUrl: String? = null,
    val popularity: Int = 0,
)

data class CatalogIndexSnapshot(
    val ok: Boolean = false,
    val generation: String? = null,
    val count: Int = 0,
    val items: List<CatalogIndexItem> = emptyList(),
    @SerializedName("next_cursor") val nextCursor: Long? = null,
    @SerializedName("has_more") val hasMore: Boolean = false,
)

data class CatalogIndexDelta(
    val ok: Boolean = false,
    val from: String? = null,
    val to: String? = null,
    val count: Int = 0,
    val upserts: List<CatalogIndexItem> = emptyList(),
    val deletes: List<Long> = emptyList(),
)
