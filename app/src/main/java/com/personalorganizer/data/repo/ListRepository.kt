package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.ListEntity
import com.personalorganizer.data.db.ListItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class ListRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
) {
    private val dao = db.lists()

    fun observeLists(): Flow<List<Pair<ListEntity, Pair<Int, Int>>>> =
        combine(dao.observeAllLists(), dao.observeAllItems()) { lists, allItems ->
            val byList = allItems.groupBy { it.listId }
            lists.map { list ->
                val items = byList[list.id].orEmpty()
                val checked = items.count { it.checked }
                list to (checked to items.size)
            }
        }

    fun observeList(listId: Long): Flow<ListEntity?> = dao.observeList(listId)

    fun observeItems(listId: Long): Flow<List<ListItemEntity>> = dao.observeItems(listId)

    suspend fun getList(id: Long): ListEntity? = dao.getList(id)

    suspend fun getAllLists(): List<ListEntity> = dao.getAllLists()

    suspend fun getAllItems(): List<ListItemEntity> = dao.getAllItems()

    suspend fun saveList(
        id: Long?,
        name: String,
        emoji: String?,
        colorIndex: Int?,
        pinned: Boolean,
    ): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Nome obrigatório" }
        val cleanEmoji = emoji?.trim()?.takeIf { it.isNotEmpty() }
        val existing = id?.let { dao.getList(it) }
        return if (existing == null) {
            val nextOrder = dao.maxListSortOrder() + 1
            dao.insertList(
                ListEntity(
                    name = trimmed,
                    emoji = cleanEmoji,
                    colorIndex = colorIndex,
                    pinned = pinned,
                    sortOrder = nextOrder,
                    createdAt = logicalDay.nowMillis(),
                ),
            )
        } else {
            dao.updateList(
                existing.copy(
                    name = trimmed,
                    emoji = cleanEmoji,
                    colorIndex = colorIndex,
                    pinned = pinned,
                ),
            )
            existing.id
        }
    }

    suspend fun addItem(listId: Long, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val nextOrder = dao.maxItemSortOrder(listId) + 1
        dao.insertItem(
            ListItemEntity(
                listId = listId,
                text = trimmed,
                checked = false,
                sortOrder = nextOrder,
            ),
        )
    }

    suspend fun setChecked(itemId: Long, checked: Boolean) {
        val item = dao.getItem(itemId) ?: return
        dao.updateItem(item.copy(checked = checked))
    }

    suspend fun renameItem(itemId: Long, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val item = dao.getItem(itemId) ?: return
        dao.updateItem(item.copy(text = trimmed))
    }

    suspend fun deleteItem(itemId: Long) {
        val item = dao.getItem(itemId) ?: return
        dao.deleteItem(item)
    }

    suspend fun uncheckAll(listId: Long) {
        dao.uncheckAll(listId)
    }

    suspend fun deleteList(id: Long) {
        dao.getList(id)?.let { dao.deleteList(it) }
    }

    suspend fun reorderItems(listId: Long, ids: List<Long>) {
        db.withTransaction {
            val existing = dao.getItems(listId).associateBy { it.id }
            ids.forEachIndexed { index, itemId ->
                val item = existing[itemId] ?: return@forEachIndexed
                if (item.sortOrder != index) {
                    dao.updateItem(item.copy(sortOrder = index))
                }
            }
        }
    }
}
