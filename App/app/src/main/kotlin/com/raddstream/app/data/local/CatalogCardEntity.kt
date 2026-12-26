package com.raddstream.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction

/** Room v20: local search index cards from server catalog-index door. No play links. */
@Entity(tableName = "catalog_cards")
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

    @Query("SELECT value FROM catalog_index_meta WHERE key = :key")
    suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(meta: CatalogIndexMetaEntity)

    @Transaction
    suspend fun applySnapshot(cards: List<CatalogCardEntity>, generation: String) {
        clear()
        upsertAll(cards)
        putMeta(CatalogIndexMetaEntity("generation", generation))
    }

    @Transaction
    suspend fun applyDelta(
        upserts: List<CatalogCardEntity>,
        deletes: List<Long>,
        generation: String,
    ) {
        if (deletes.isNotEmpty()) deleteByIds(deletes)
        if (upserts.isNotEmpty()) upsertAll(upserts)
        putMeta(CatalogIndexMetaEntity("generation", generation))
    }
}
