package com.raddstream.app.work

import com.raddstream.app.data.local.CatalogCardDao
import com.raddstream.app.data.local.CatalogCardEntity
import com.raddstream.app.data.local.CatalogIndexChecksum
import com.raddstream.app.data.local.CatalogIndexMetaEntity
import com.raddstream.app.network.RaddStreamApi
import com.raddstream.app.network.models.CatalogIndexItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface CatalogIndexSyncOutcome {
    data object NoOp : CatalogIndexSyncOutcome
    data class Swapped(val generation: String, val count: Int) : CatalogIndexSyncOutcome
    data class KeptOld(val reason: String) : CatalogIndexSyncOutcome
}

private val syncMutex = Mutex()

/**
 * Verified catalog-index sync: manifest -> delta or snapshot -> checksum
 * verify -> one Room transaction swap. Any failure keeps the old index.
 */
suspend fun syncCatalogIndexDoor(
    api: RaddStreamApi,
    dao: CatalogCardDao,
    nowMs: Long = System.currentTimeMillis(),
): CatalogIndexSyncOutcome = syncMutex.withLock {
    try {
        repeat(2) { attempt ->
            val manifestResp = api.catalogIndexManifest()
            val manifest = manifestResp.body()
            if (!manifestResp.isSuccessful || manifest == null || !manifest.ok ||
                manifest.schema != 1 || manifest.generation.isNullOrBlank() ||
                manifest.count < 0 || manifest.count > 100_000 ||
                manifest.pageSize <= 0 || manifest.pageSize > 5_000
            ) return@withLock CatalogIndexSyncOutcome.KeptOld("manifest")
            val generation = manifest.generation
            val localGeneration = dao.meta("generation")
            if (localGeneration == generation && dao.count() == manifest.count) {
                dao.putMeta(CatalogIndexMetaEntity("synced_at", nowMs.toString()))
                return@withLock CatalogIndexSyncOutcome.NoOp
            }
            if (!localGeneration.isNullOrBlank()) {
                val deltaResp = api.catalogIndexDelta(localGeneration)
                if (deltaResp.code() == 410) {
                    // Unknown generation: fall through to snapshot below.
                } else {
                    val delta = deltaResp.body()
                    // Any delta refusal heals by snapshot below instead
                    // of freezing the index on KeptOld forever (broken
                    // delta door / one bad item = stale search for good).
                    val deltaUsable = deltaResp.isSuccessful && delta != null &&
                        delta.ok && delta.from == localGeneration &&
                        delta.to == generation &&
                        delta.count == manifest.count &&
                        delta.upserts.size <= manifest.count &&
                        delta.deletes.size <= manifest.count + 100_000
                    if (deltaUsable && delta != null) {
                        val upserts = delta.upserts.mapNotNull { it.toEntity() }
                        val upsertIds = upserts.map { it.workId }.toSet()
                        if (upserts.size == delta.upserts.size &&
                            upsertIds.size == upserts.size &&
                            delta.deletes.toSet().size == delta.deletes.size &&
                            upsertIds.intersect(delta.deletes.toSet()).isEmpty()
                        ) {
                            val applied = runCatching {
                                dao.applyDeltaVerified(
                                    upserts, delta.deletes, generation,
                                    manifest.count, nowMs)
                            }.isSuccess
                            if (applied) {
                                return@withLock CatalogIndexSyncOutcome
                                    .Swapped(generation, manifest.count)
                            }
                        }
                    }
                    // fall through to snapshot
                }
            }
            // Snapshot, generation pinned, verified before swap.
            val cards = ArrayList<CatalogCardEntity>(manifest.count)
            var cursor: Long? = null
            var pages = 0
            val maxPages = manifest.count / manifest.pageSize + 2
            while (true) {
                if (++pages > maxPages) return@withLock CatalogIndexSyncOutcome.KeptOld("pages")
                val resp = api.catalogIndexSnapshot(generation, cursor, manifest.pageSize)
                if (resp.code() == 409) {
                    if (attempt == 0) return@repeat
                    return@withLock CatalogIndexSyncOutcome.KeptOld("generation-changed")
                }
                val page = resp.body()
                if (!resp.isSuccessful || page == null || !page.ok ||
                    page.generation != generation || page.count != manifest.count ||
                    page.items.size > manifest.pageSize ||
                    cards.size + page.items.size > manifest.count
                ) return@withLock CatalogIndexSyncOutcome.KeptOld("snapshot")
                val entities = page.items.mapNotNull { it.toEntity() }
                if (entities.size != page.items.size) {
                    return@withLock CatalogIndexSyncOutcome.KeptOld("snapshot-item")
                }
                if (entities.zipWithNext().any { (a, b) -> b.workId <= a.workId } ||
                    (cards.isNotEmpty() && entities.isNotEmpty() &&
                        entities.first().workId <= cards.last().workId)
                ) return@withLock CatalogIndexSyncOutcome.KeptOld("order")
                cards += entities
                if (!page.hasMore) break
                val next = page.nextCursor
                if (next == null || entities.isEmpty() || next != entities.last().workId) {
                    return@withLock CatalogIndexSyncOutcome.KeptOld("cursor")
                }
                cursor = next
            }
            if (cards.size != manifest.count ||
                cards.map { it.workId }.toSet().size != cards.size ||
                CatalogIndexChecksum.generationOf(cards) != generation
            ) return@withLock CatalogIndexSyncOutcome.KeptOld("checksum")
            dao.applySnapshotVerified(cards, generation, manifest.count, nowMs)
            return@withLock CatalogIndexSyncOutcome.Swapped(generation, manifest.count)
        }
        CatalogIndexSyncOutcome.KeptOld("retry-exhausted")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        runCatching {
            dao.putMeta(CatalogIndexMetaEntity("last_error", e.javaClass.simpleName))
        }
        CatalogIndexSyncOutcome.KeptOld(e.javaClass.simpleName)
    }
}

private fun CatalogIndexItem.toEntity(): CatalogCardEntity? {
    val cleanTitle = title?.takeIf {
        it.isNotBlank() && it.length <= 300 &&
            it.none { ch -> ch.isISOControl() }
    } ?: return null
    if (workId <= 0) return null
    if (year != null && year !in 1800..2200) return null
    if (type != null && (type.length > 32 ||
            !type.all { it.isLetterOrDigit() || it == '_' || it == '-' })
    ) return null
    // Poster is prefetched later: https only, bounded, no userinfo.
    val poster = posterUrl?.takeIf { it.isNotBlank() }
    if (poster != null && (poster.length > 500 ||
            !poster.startsWith("https://") || poster.contains('@'))
    ) return null
    return CatalogCardEntity(
        workId, cleanTitle, year, type, poster,
        popularity.coerceIn(0, 1_000_000),
    )
}
