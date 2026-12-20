package com.personalorganizer.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.personalorganizer.domain.model.AnswerType

@Entity(
    tableName = "categories",
    indices = [Index(value = ["catalogKey"], unique = true)],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogKey: String?,
    val name: String,
    val emoji: String,
    val colorIndex: Int,
    val prompt: String,
    val type: AnswerType,
    val configJson: String,
    val frequencyJson: String,
    val sortOrder: Int,
    val createdEpochDay: Long,
    val archivedRangesJson: String,
)

@Entity(
    tableName = "entries",
    primaryKeys = ["epochDay", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["categoryId"])],
)
data class EntryEntity(
    val epochDay: Long,
    val categoryId: Long,
    val valueJson: String?,
    val skipped: Boolean,
    val ruleJson: String,
    val updatedAt: Long,
)

@Entity(tableName = "days")
data class DayEntity(
    @PrimaryKey val epochDay: Long,
    val checkInCompletedAt: Long?,
    val paused: Boolean,
)

@Entity(tableName = "streak_records")
data class StreakRecordEntity(
    @PrimaryKey val key: String,
    val best: Int,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val title: String?,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "note_photos",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["noteId"])],
)
data class NotePhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val fileName: String,
    val width: Int,
    val height: Int,
    val sortOrder: Int,
)

enum class LinkStatus { TO_READ, READ }

@Entity(tableName = "links")
data class LinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val url: String,
    val title: String?,
    val description: String,
    val status: LinkStatus,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String?,
    val important: Boolean,
    val createdAt: Long,
    val completedEpochDay: Long?,
    val completedAt: Long?,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["nameKey"], unique = true)],
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val nameKey: String,
)

enum class TaggedType { NOTE, LINK, TASK, WATCH }

@Entity(
    tableName = "item_tags",
    primaryKeys = ["tagId", "itemType", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["itemType", "itemId"])],
)
data class ItemTagEntity(
    val tagId: Long,
    val itemType: TaggedType,
    val itemId: Long,
)
