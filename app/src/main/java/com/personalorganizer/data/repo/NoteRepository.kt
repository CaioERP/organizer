package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.NoteEntity
import com.personalorganizer.data.db.NotePhotoEntity
import com.personalorganizer.data.db.TaggedType
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.photos.StoredPhoto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

data class Note(
    val id: Long,
    val day: LocalDate,
    val title: String?,
    val body: String,
    val photos: List<StoredPhoto>,
    val tags: List<String>,
    val createdAt: Long,
)

open class NoteRepository(
    private val db: AppDatabase,
    private val photos: PhotoStore,
    private val tags: TagRepository,
    private val logicalDay: LogicalDay,
) {
    fun observeByDay(day: LocalDate): Flow<List<Note>> = combine(
        db.notes().observeByDay(day.toEpochDay()),
        db.notes().observeAllPhotos(),
        tags.observeTagsByItem(TaggedType.NOTE),
    ) { entities, allPhotos, tagsById ->
        assembleNotes(entities, allPhotos, tagsById)
    }

    fun observeAll(): Flow<List<Note>> = combine(
        db.notes().observeAll(),
        db.notes().observeAllPhotos(),
        tags.observeTagsByItem(TaggedType.NOTE),
    ) { entities, allPhotos, tagsById ->
        assembleNotes(entities, allPhotos, tagsById)
    }

    suspend fun getAll(): List<Note> {
        val entities = db.notes().getAll()
        val allPhotos = db.notes().getAllPhotos()
        val tagsById = tags.tagsByItem(TaggedType.NOTE)
        return assembleNotes(entities, allPhotos, tagsById)
    }

    suspend fun get(id: Long): Note? {
        val entity = db.notes().get(id) ?: return null
        val photoEntities = db.notes().photosFor(id)
        val noteTags = tags.tagsFor(TaggedType.NOTE, id)
        return toNote(entity, photoEntities, noteTags)
    }

    suspend fun save(
        id: Long?,
        day: LocalDate,
        title: String?,
        body: String,
        tags: List<String>,
    ): Long {
        val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        val cleanBody = body.trim()
        val now = logicalDay.nowMillis()
        val savedId = db.withTransaction {
            val dao = db.notes()
            val noteId = if (id == null) {
                dao.insert(
                    NoteEntity(
                        epochDay = day.toEpochDay(),
                        title = cleanTitle,
                        body = cleanBody,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            } else {
                val existing = dao.get(id)
                if (existing != null) {
                    dao.update(
                        existing.copy(
                            epochDay = day.toEpochDay(),
                            title = cleanTitle,
                            body = cleanBody,
                            updatedAt = now,
                        ),
                    )
                    id
                } else {
                    dao.insert(
                        NoteEntity(
                            epochDay = day.toEpochDay(),
                            title = cleanTitle,
                            body = cleanBody,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
            this.tags.setTags(TaggedType.NOTE, noteId, tags)
            noteId
        }
        return savedId
    }

    open suspend fun addPhoto(noteId: Long, photo: StoredPhoto) {
        val existing = db.notes().photosFor(noteId)
        val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        db.notes().insertPhoto(
            NotePhotoEntity(
                noteId = noteId,
                fileName = photo.fileName,
                width = photo.width,
                height = photo.height,
                sortOrder = nextOrder,
            ),
        )
    }

    suspend fun removePhoto(noteId: Long, fileName: String) {
        db.notes().deletePhotoByFileName(noteId, fileName)
        photos.delete(fileName)
    }

    suspend fun delete(id: Long) {
        val photoFiles = db.notes().photosFor(id).map { it.fileName }
        db.withTransaction {
            val entity = db.notes().get(id)
            if (entity != null) {
                db.notes().delete(entity)
            }
            tags.removeAllFor(TaggedType.NOTE, id)
        }
        photoFiles.forEach { fileName ->
            photos.delete(fileName)
        }
    }

    private fun assembleNotes(
        entities: List<NoteEntity>,
        allPhotos: List<NotePhotoEntity>,
        tagsById: Map<Long, List<String>>,
    ): List<Note> {
        val photosByNote = allPhotos.groupBy { it.noteId }
        return entities.map { entity ->
            toNote(
                entity = entity,
                photoEntities = photosByNote[entity.id].orEmpty(),
                noteTags = tagsById[entity.id].orEmpty(),
            )
        }
    }

    private fun toNote(
        entity: NoteEntity,
        photoEntities: List<NotePhotoEntity>,
        noteTags: List<String>,
    ): Note = Note(
        id = entity.id,
        day = LocalDate.ofEpochDay(entity.epochDay),
        title = entity.title,
        body = entity.body,
        photos = photoEntities.map { StoredPhoto(it.fileName, it.width, it.height) },
        tags = noteTags,
        createdAt = entity.createdAt,
    )
}
