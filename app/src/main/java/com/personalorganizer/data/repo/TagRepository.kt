package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.ItemTagEntity
import com.personalorganizer.data.db.TagEntity
import com.personalorganizer.data.db.TaggedType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class TagRepository(private val db: AppDatabase) {
    fun observeAll(): Flow<List<TagEntity>> = db.tags().observeAll()

    fun observeTagsByItem(type: TaggedType): Flow<Map<Long, List<String>>> = combine(
        db.tags().observeAll(),
        db.tags().observeItemTagsForType(type),
    ) { allTags, links ->
        val byId = allTags.associateBy { it.id }
        val grouped = LinkedHashMap<Long, MutableList<TagEntity>>()
        for (link in links) {
            val tag = byId[link.tagId] ?: continue
            grouped.getOrPut(link.itemId) { mutableListOf() }.add(tag)
        }
        grouped.mapValues { (_, tags) ->
            tags.sortedBy { it.nameKey }.map { it.name }
        }
    }

    suspend fun tagsByItem(type: TaggedType): Map<Long, List<String>> {
        val byId = db.tags().getAll().associateBy { it.id }
        val links = db.tags().getItemTagsForType(type)
        val grouped = LinkedHashMap<Long, MutableList<TagEntity>>()
        for (link in links) {
            val tag = byId[link.tagId] ?: continue
            grouped.getOrPut(link.itemId) { mutableListOf() }.add(tag)
        }
        return grouped.mapValues { (_, tags) ->
            tags.sortedBy { it.nameKey }.map { it.name }
        }
    }

    suspend fun tagsFor(type: TaggedType, itemId: Long): List<String> =
        db.tags().tagsForItem(type, itemId)

    suspend fun setTags(type: TaggedType, itemId: Long, names: List<String>) {
        val unique = LinkedHashMap<String, String>()
        for (raw in names) {
            val trimmed = raw.trim()
            val key = normalizeKey(trimmed)
            if (key.isNotEmpty() && key !in unique) {
                unique[key] = trimmed
            }
        }
        db.withTransaction {
            val dao = db.tags()
            dao.deleteItemTagsFor(type, itemId)
            for ((key, display) in unique) {
                val existing = dao.getByKey(key)
                val tagId = existing?.id ?: dao.insert(TagEntity(name = display, nameKey = key))
                dao.insertItemTag(ItemTagEntity(tagId = tagId, itemType = type, itemId = itemId))
            }
            dao.deleteOrphanTags()
        }
    }

    suspend fun removeAllFor(type: TaggedType, itemId: Long) {
        db.withTransaction {
            val dao = db.tags()
            dao.deleteItemTagsFor(type, itemId)
            dao.deleteOrphanTags()
        }
    }
}
