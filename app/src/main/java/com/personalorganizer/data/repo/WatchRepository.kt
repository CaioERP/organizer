package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.TaggedType
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class WatchRepository(
    private val db: AppDatabase,
    private val tags: TagRepository,
    private val logicalDay: LogicalDay,
) {
    private val dao = db.watchItems()

    fun observe(status: WatchStatus?, kind: WatchKind?): Flow<List<WatchItemEntity>> =
        dao.observeAll().map { list ->
            list.filter { item ->
                (status == null || item.status == status) &&
                    (kind == null || item.kind == kind)
            }
        }

    fun observeFinishedOn(day: LocalDate): Flow<List<WatchItemEntity>> =
        dao.observeFinishedOn(day.toEpochDay())

    suspend fun getAll(): List<WatchItemEntity> = dao.getAll()

    suspend fun get(id: Long): WatchItemEntity? = dao.get(id)

    suspend fun tagsFor(id: Long): List<String> = db.tags().tagsForItem(TaggedType.WATCH, id)

    suspend fun allItemTags(): Map<Long, List<String>> {
        val tagNamesById = db.tags().getAll().associate { it.id to it.name }
        return db.tags().getItemTagsForType(TaggedType.WATCH)
            .groupBy { it.itemId }
            .mapValues { (_, links) -> links.mapNotNull { tagNamesById[it.tagId] } }
    }

    suspend fun save(
        id: Long?,
        title: String,
        kind: WatchKind,
        note: String?,
        tags: List<String>,
    ): Long = db.withTransaction {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Título obrigatório" }
        val trimmedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val existing = id?.let { dao.get(it) }
        val savedId = if (existing == null) {
            dao.insert(
                WatchItemEntity(
                    title = trimmedTitle,
                    kind = kind,
                    status = WatchStatus.WANT,
                    note = trimmedNote,
                    rating = null,
                    addedEpochDay = logicalDay.today().toEpochDay(),
                    finishedEpochDay = null,
                ),
            )
        } else {
            dao.update(
                existing.copy(
                    title = trimmedTitle,
                    kind = kind,
                    note = trimmedNote,
                ),
            )
            existing.id
        }
        this.tags.setTags(TaggedType.WATCH, savedId, tags)
        savedId
    }

    suspend fun setStatus(id: Long, status: WatchStatus) {
        val existing = dao.get(id) ?: return
        val updated = when (status) {
            WatchStatus.DONE -> existing.copy(
                status = WatchStatus.DONE,
                finishedEpochDay = existing.finishedEpochDay ?: logicalDay.today().toEpochDay(),
            )
            WatchStatus.WANT, WatchStatus.IN_PROGRESS -> existing.copy(
                status = status,
                finishedEpochDay = null,
                rating = null,
            )
        }
        dao.update(updated)
    }

    suspend fun setRating(id: Long, rating: Int?) {
        val existing = dao.get(id) ?: return
        check(existing.status == WatchStatus.DONE) { "Avaliação só permitida quando concluído" }
        if (rating != null) {
            require(rating in 1..5) { "Avaliação deve ser entre 1 e 5" }
        }
        dao.update(existing.copy(rating = rating))
    }

    suspend fun delete(id: Long) {
        db.withTransaction {
            val existing = dao.get(id) ?: return@withTransaction
            tags.setTags(TaggedType.WATCH, id, emptyList())
            dao.delete(existing)
        }
    }
}
