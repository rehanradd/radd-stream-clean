package com.raddstream.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction

/** Room v20: local search index cards from server catalog-index door. No play links. */
@Entity(tableName = "catalog_cards", indices = [Index(value = ["popularity"])])
data class CatalogCardEntity(
    @PrimaryKey val workId: Long,
    val title: String,
    val year: Int?,
    val type: String?,
    val posterUrl: String?,
    val popularity: Int,
)

@Entity(tableName = "catalog_index_meta")
data class CatalogIndexMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Dao
interface CatalogCardDao {
    @Query("SELECT COUNT(*) FROM catalog_cards")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(cards: List<CatalogCardEntity>)

    @Query("DELETE FROM catalog_cards WHERE workId IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM catalog_cards")
    suspend fun clear()

    @Query("SELECT * FROM catalog_cards ORDER BY workId")
    suspend fun allOrdered(): List<CatalogCardEntity>

    @Query("SELECT posterUrl FROM catalog_cards WHERE posterUrl IS NOT NULL ORDER BY popularity DESC LIMIT :limit")
    suspend fun topPosterUrls(limit: Int): List<String>

    @Query("SELECT value FROM catalog_index_meta WHERE key = :key")
    suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(meta: CatalogIndexMetaEntity)

    /** Verified swap: chunked writes + meta in one transaction; readers see old until commit. */
    @Transaction
    suspend fun applySnapshotVerified(
        cards: List<CatalogCardEntity>,
        generation: String,
        count: Int,
        nowMs: Long,
    ) {
        clear()
        cards.chunked(500).forEach { upsertAll(it) }
        putIndexMeta(generation, count, nowMs)
    }

    /** Delta apply re-verifies count+generation inside the transaction; mismatch rolls back. */
    @Transaction
    suspend fun applyDeltaVerified(
        upserts: List<CatalogCardEntity>,
        deletes: List<Long>,
        generation: String,
        count: Int,
        nowMs: Long,
    ) {
        deletes.chunked(400).forEach { deleteByIds(it) }
        upserts.chunked(500).forEach { upsertAll(it) }
        val all = allOrdered()
        check(all.size == count) { "index count mismatch" }
        check(CatalogIndexChecksum.generationOf(all) == generation) { "index checksum mismatch" }
        putIndexMeta(generation, count, nowMs)
    }

    suspend fun putIndexMeta(generation: String, count: Int, nowMs: Long) {
        putMeta(CatalogIndexMetaEntity("generation", generation))
        putMeta(CatalogIndexMetaEntity("count", count.toString()))
        putMeta(CatalogIndexMetaEntity("schema", "1"))
        putMeta(CatalogIndexMetaEntity("synced_at", nowMs.toString()))
    }
}
