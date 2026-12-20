package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.TaggedType
import com.personalorganizer.data.db.TaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

data class TaskItem(
    val id: Long,
    val title: String,
    val note: String?,
    val important: Boolean,
    val completedDay: LocalDate?,
    val tags: List<String>,
    val completedAt: Long? = null,
    val createdAt: Long = 0L,
)

class TaskRepository(
    private val db: AppDatabase,
    private val tags: TagRepository,
    private val logicalDay: LogicalDay,
) {
    fun observePending(): Flow<List<TaskItem>> = combine(
        db.tasks().observeAll(),
        tags.observeTagsByItem(TaggedType.TASK),
    ) { entities, tagsById ->
        entities
            .filter { it.completedEpochDay == null }
            .sortedWith(
                compareByDescending<TaskEntity> { it.important }
                    .thenBy { it.createdAt }
                    .thenBy { it.id },
            )
            .map { toTaskItem(it, tagsById[it.id].orEmpty()) }
    }

    fun observeCompleted(): Flow<List<TaskItem>> = combine(
        db.tasks().observeAll(),
        tags.observeTagsByItem(TaggedType.TASK),
    ) { entities, tagsById ->
        entities
            .filter { it.completedEpochDay != null }
            .sortedWith(
                compareByDescending<TaskEntity> { it.completedEpochDay ?: Long.MIN_VALUE }
                    .thenByDescending { it.completedAt ?: Long.MIN_VALUE }
                    .thenByDescending { it.id },
            )
            .map { toTaskItem(it, tagsById[it.id].orEmpty()) }
    }

    fun observeCompletedOn(day: LocalDate): Flow<List<TaskItem>> = combine(
        db.tasks().observeCompletedOn(day.toEpochDay()),
        tags.observeTagsByItem(TaggedType.TASK),
    ) { entities, tagsById ->
        entities.map { toTaskItem(it, tagsById[it.id].orEmpty()) }
    }

    suspend fun getAll(): List<TaskItem> {
        val entities = db.tasks().getAll()
        val tagsById = tags.tagsByItem(TaggedType.TASK)
        return entities.map { toTaskItem(it, tagsById[it.id].orEmpty()) }
    }

    suspend fun save(
        id: Long?,
        title: String,
        note: String?,
        important: Boolean,
        tags: List<String>,
    ): Long {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Informe um título para a tarefa" }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val now = logicalDay.nowMillis()

        return db.withTransaction {
            val dao = db.tasks()
            val taskId = if (id == null) {
                dao.insert(
                    TaskEntity(
                        title = cleanTitle,
                        note = cleanNote,
                        important = important,
                        createdAt = now,
                        completedEpochDay = null,
                        completedAt = null,
                    ),
                )
            } else {
                val existing = dao.get(id)
                if (existing != null) {
                    dao.update(
                        existing.copy(
                            title = cleanTitle,
                            note = cleanNote,
                            important = important,
                        ),
                    )
                    id
                } else {
                    dao.insert(
                        TaskEntity(
                            title = cleanTitle,
                            note = cleanNote,
                            important = important,
                            createdAt = now,
                            completedEpochDay = null,
                            completedAt = null,
                        ),
                    )
                }
            }
            this.tags.setTags(TaggedType.TASK, taskId, tags)
            taskId
        }
    }

    suspend fun complete(id: Long) {
        val existing = db.tasks().get(id) ?: return
        val todayEpoch = logicalDay.today().toEpochDay()
        val now = logicalDay.nowMillis()
        db.tasks().update(
            existing.copy(
                completedEpochDay = todayEpoch,
                completedAt = now,
            ),
        )
    }

    suspend fun reopen(id: Long) {
        val existing = db.tasks().get(id) ?: return
        db.tasks().update(
            existing.copy(
                completedEpochDay = null,
                completedAt = null,
            ),
        )
    }

    suspend fun delete(id: Long) {
        db.withTransaction {
            val existing = db.tasks().get(id)
            if (existing != null) {
                db.tasks().delete(existing)
            }
            tags.removeAllFor(TaggedType.TASK, id)
        }
    }

    private fun toTaskItem(entity: TaskEntity, taskTags: List<String>): TaskItem = TaskItem(
        id = entity.id,
        title = entity.title,
        note = entity.note,
        important = entity.important,
        completedDay = entity.completedEpochDay?.let(LocalDate::ofEpochDay),
        tags = taskTags,
        completedAt = entity.completedAt,
        createdAt = entity.createdAt,
    )
}
