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
