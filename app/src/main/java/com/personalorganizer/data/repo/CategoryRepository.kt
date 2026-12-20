package com.personalorganizer.data.repo

import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.catalog.Catalog
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.CategoryEntity
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.DayRange
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.appJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import java.time.LocalDate

data class CategoryDraft(
    val name: String,
    val emoji: String,
    val colorIndex: Int,
    val prompt: String,
    val config: CategoryConfig,
    val frequency: Frequency,
)

class TypeChangeNotAllowed : IllegalArgumentException("Category type cannot be changed after creation")

class CategoryRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
) {
    private val dao get() = db.categories()

    fun observeAll(): Flow<List<Category>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeForDay(day: LocalDate): Flow<List<Category>> =
        observeAll().map { list -> list.filter { it.appliesOn(day) } }

    suspend fun get(id: Long): Category? = dao.getById(id)?.toDomain()

    suspend fun activateFromCatalog(keys: Collection<String>) {
        val keySet = keys.toSet()
        val templates = Catalog.all.filter { it.key in keySet }
        if (templates.isEmpty()) return

        var nextOrder = (dao.getAll().maxOfOrNull { it.sortOrder } ?: -1) + 1
        val today = logicalDay.today()

        for (template in templates) {
            val existing = dao.getByKey(template.key)
            if (existing == null) {
                dao.insert(
                    CategoryEntity(
                        catalogKey = template.key,
                        name = template.name,
                        emoji = template.emoji,
                        colorIndex = template.colorIndex,
                        prompt = template.prompt,
                        type = template.config.type,
                        configJson = appJson.encodeToString<CategoryConfig>(template.config),
                        frequencyJson = appJson.encodeToString<Frequency>(template.frequency),
                        sortOrder = nextOrder++,
                        createdEpochDay = today.toEpochDay(),
                        archivedRangesJson = appJson.encodeToString(emptyList<DayRange>()),
                    ),
                )
            } else {
                val domain = existing.toDomain()
                if (domain.isArchived) {
                    unarchive(domain.id)
                }
            }
        }
    }

    suspend fun create(draft: CategoryDraft): Long {
        val nextOrder = (dao.getAll().maxOfOrNull { it.sortOrder } ?: -1) + 1
        val today = logicalDay.today()
        return dao.insert(
            CategoryEntity(
                catalogKey = null,
                name = draft.name.trim(),
                emoji = draft.emoji,
                colorIndex = draft.colorIndex,
                prompt = draft.prompt.trim(),
                type = draft.config.type,
                configJson = appJson.encodeToString<CategoryConfig>(draft.config),
                frequencyJson = appJson.encodeToString<Frequency>(draft.frequency),
                sortOrder = nextOrder,
                createdEpochDay = today.toEpochDay(),
                archivedRangesJson = appJson.encodeToString(emptyList<DayRange>()),
            ),
        )
    }

    suspend fun update(id: Long, draft: CategoryDraft) {
        val existing = dao.getById(id) ?: return
        if (draft.config.type != existing.type) {
            throw TypeChangeNotAllowed()
        }
        dao.update(
            existing.copy(
                name = draft.name.trim(),
                emoji = draft.emoji,
                colorIndex = draft.colorIndex,
                prompt = draft.prompt.trim(),
                configJson = appJson.encodeToString<CategoryConfig>(draft.config),
                frequencyJson = appJson.encodeToString<Frequency>(draft.frequency),
            ),
        )
    }

    suspend fun archive(id: Long) {
        val existing = dao.getById(id) ?: return
        val ranges = decodeRanges(existing.archivedRangesJson)
        if (ranges.isNotEmpty() && ranges.last().end == null) return
        val updatedRanges = ranges + DayRange(start = logicalDay.today(), end = null)
        dao.update(
            existing.copy(archivedRangesJson = appJson.encodeToString(updatedRanges)),
        )
    }

    suspend fun unarchive(id: Long) {
        val existing = dao.getById(id) ?: return
        val ranges = decodeRanges(existing.archivedRangesJson)
        if (ranges.isEmpty() || ranges.last().end != null) return
        val today = logicalDay.today()
        val last = ranges.last()
        val updatedRanges = if (!last.start.isBefore(today)) {
            ranges.dropLast(1)
        } else {
            ranges.dropLast(1) + last.copy(end = today.minusDays(1))
        }
        dao.update(
            existing.copy(archivedRangesJson = appJson.encodeToString(updatedRanges)),
        )
    }

    suspend fun reorder(idsInOrder: List<Long>) {
        val all = dao.getAll()
        val byId = all.associateBy { it.id }
        val ordered = mutableListOf<CategoryEntity>()
        val seen = mutableSetOf<Long>()
        for (id in idsInOrder) {
            val entity = byId[id] ?: continue
            if (seen.add(id)) ordered.add(entity)
        }
        for (entity in all) {
            if (seen.add(entity.id)) ordered.add(entity)
        }
        val updated = ordered.mapIndexed { index, entity -> entity.copy(sortOrder = index) }
        if (updated.isNotEmpty()) {
            dao.update(*updated.toTypedArray())
        }
    }

    internal fun CategoryEntity.toDomain(): Category = Category(
        id = id,
        catalogKey = catalogKey,
        name = name,
        emoji = emoji,
        colorIndex = colorIndex,
        prompt = prompt,
        config = appJson.decodeFromString<CategoryConfig>(configJson),
        frequency = appJson.decodeFromString<Frequency>(frequencyJson),
        sortOrder = sortOrder,
        createdDay = LocalDate.ofEpochDay(createdEpochDay),
        archivedRanges = decodeRanges(archivedRangesJson),
    )

    private fun decodeRanges(json: String): List<DayRange> =
        if (json.isBlank()) emptyList() else appJson.decodeFromString(json)
}
