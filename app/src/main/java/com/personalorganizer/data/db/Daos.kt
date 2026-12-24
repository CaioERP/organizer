package com.personalorganizer.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE catalogKey = :key")
    suspend fun getByKey(key: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(e: CategoryEntity): Long

    @Update
    suspend fun update(vararg e: CategoryEntity)

    @Delete
    suspend fun delete(e: CategoryEntity)
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE epochDay = :epochDay")
    fun observeDay(epochDay: Long): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries WHERE epochDay = :epochDay")
    suspend fun getDay(epochDay: Long): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE epochDay = :epochDay AND categoryId = :categoryId")
    suspend fun get(epochDay: Long, categoryId: Long): EntryEntity?

    @Query("SELECT * FROM entries WHERE categoryId = :categoryId ORDER BY epochDay ASC")
    suspend fun getForCategory(categoryId: Long): List<EntryEntity>

    @Query("SELECT * FROM entries")
    fun observeAll(): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries")
    suspend fun getAll(): List<EntryEntity>

    @Upsert
    suspend fun upsert(e: EntryEntity)

    @Query("DELETE FROM entries WHERE epochDay = :epochDay AND categoryId = :categoryId")
    suspend fun delete(epochDay: Long, categoryId: Long)
}

@Dao
interface DayDao {
    @Query("SELECT * FROM days WHERE epochDay = :epochDay")
    fun observe(epochDay: Long): Flow<DayEntity?>

    @Query("SELECT * FROM days WHERE epochDay = :epochDay")
    suspend fun get(epochDay: Long): DayEntity?

    @Query("SELECT * FROM days")
    suspend fun getAll(): List<DayEntity>

    @Query("SELECT * FROM days")
    fun observeAll(): Flow<List<DayEntity>>

    @Upsert
    suspend fun upsert(e: DayEntity)
}

@Dao
interface StreakRecordDao {
    @Query("SELECT * FROM streak_records WHERE `key` = :key")
    suspend fun get(key: String): StreakRecordEntity?

    @Upsert
    suspend fun upsert(e: StreakRecordEntity)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE epochDay = :epochDay ORDER BY createdAt DESC, id DESC")
    fun observeByDay(epochDay: Long): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY epochDay DESC, createdAt DESC, id DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY epochDay DESC, createdAt DESC, id DESC")
    suspend fun getAll(): List<NoteEntity>

    @Query("SELECT COUNT(*) FROM notes WHERE epochDay = :epochDay")
    suspend fun countByDay(epochDay: Long): Int

    @Query("SELECT COUNT(*) FROM notes WHERE epochDay = :epochDay")
    fun observeCountByDay(epochDay: Long): Flow<Int>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: Long): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Delete
    suspend fun delete(note: NoteEntity)

    @Query("SELECT * FROM note_photos WHERE noteId = :noteId ORDER BY sortOrder ASC, id ASC")
    suspend fun photosFor(noteId: Long): List<NotePhotoEntity>

    @Query("SELECT * FROM note_photos ORDER BY sortOrder ASC, id ASC")
    fun observeAllPhotos(): Flow<List<NotePhotoEntity>>

    @Query("SELECT * FROM note_photos ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllPhotos(): List<NotePhotoEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPhoto(photo: NotePhotoEntity): Long

    @Delete
    suspend fun deletePhoto(photo: NotePhotoEntity)

    @Query("DELETE FROM note_photos WHERE noteId = :noteId AND fileName = :fileName")
    suspend fun deletePhotoByFileName(noteId: Long, fileName: String)
}

@Dao
interface LinkDao {
    @Query("SELECT * FROM links WHERE epochDay = :epochDay ORDER BY createdAt DESC, id DESC")
    fun observeByDay(epochDay: Long): Flow<List<LinkEntity>>

    @Query("SELECT * FROM links ORDER BY epochDay DESC, createdAt DESC, id DESC")
    fun observeAll(): Flow<List<LinkEntity>>

    @Query("SELECT * FROM links ORDER BY epochDay DESC, createdAt DESC, id DESC")
    suspend fun getAll(): List<LinkEntity>

    @Query("SELECT COUNT(*) FROM links WHERE epochDay = :epochDay")
    suspend fun countByDay(epochDay: Long): Int

    @Query("SELECT COUNT(*) FROM links WHERE epochDay = :epochDay")
    fun observeCountByDay(epochDay: Long): Flow<Int>

    @Query("SELECT * FROM links WHERE id = :id")
    suspend fun get(id: Long): LinkEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(link: LinkEntity): Long

    @Update
    suspend fun update(link: LinkEntity)

    @Delete
    suspend fun delete(link: LinkEntity)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE completedEpochDay = :epochDay ORDER BY completedAt DESC, id DESC")
    fun observeCompletedOn(epochDay: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY nameKey ASC")
    fun observeAll(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY nameKey ASC")
    suspend fun getAll(): List<TagEntity>

    @Query("SELECT * FROM tags WHERE nameKey = :nameKey")
    suspend fun getByKey(nameKey: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemTag(itemTag: ItemTagEntity)

    @Query("DELETE FROM item_tags WHERE itemType = :type AND itemId = :itemId")
    suspend fun deleteItemTagsFor(type: TaggedType, itemId: Long)

    @Query(
        "SELECT t.name FROM tags t INNER JOIN item_tags it ON t.id = it.tagId " +
            "WHERE it.itemType = :type AND it.itemId = :itemId ORDER BY t.nameKey ASC",
    )
    suspend fun tagsForItem(type: TaggedType, itemId: Long): List<String>

    @Query("SELECT * FROM item_tags WHERE itemType = :type")
    fun observeItemTagsForType(type: TaggedType): Flow<List<ItemTagEntity>>

    @Query("SELECT * FROM item_tags WHERE itemType = :type")
    suspend fun getItemTagsForType(type: TaggedType): List<ItemTagEntity>

    @Query("DELETE FROM tags WHERE id NOT IN (SELECT DISTINCT tagId FROM item_tags)")
    suspend fun deleteOrphanTags()
}

data class ReminderLogWithTitle(
    val id: Long,
    val reminderId: Long,
    val dueEpochDay: Long,
    val action: ReminderAction,
    val actionEpochDay: Long,
    val at: Long,
    val title: String,
)

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY nextDueEpochDay IS NULL ASC, nextDueEpochDay ASC, minuteOfDay ASC, id ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY id ASC")
    suspend fun getAll(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE nextDueEpochDay IS NOT NULL AND nextDueEpochDay <= :todayEpochDay ORDER BY nextDueEpochDay ASC, minuteOfDay ASC, id ASC")
    fun observeDueOrOverdue(todayEpochDay: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): ReminderEntity?

    @Query("SELECT COUNT(*) FROM reminders WHERE nextDueEpochDay IS NOT NULL AND minuteOfDay IS NULL")
    suspend fun countActiveUntimed(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Delete
    suspend fun delete(reminder: ReminderEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLog(log: ReminderLogEntity): Long

    @Query(
        "SELECT l.id, l.reminderId, l.dueEpochDay, l.action, l.actionEpochDay, l.at, r.title " +
            "FROM reminder_logs l INNER JOIN reminders r ON l.reminderId = r.id " +
            "WHERE l.actionEpochDay = :epochDay ORDER BY l.at DESC, l.id DESC",
    )
    suspend fun logsWithTitleOn(epochDay: Long): List<ReminderLogWithTitle>

    @Query(
        "SELECT l.id, l.reminderId, l.dueEpochDay, l.action, l.actionEpochDay, l.at, r.title " +
            "FROM reminder_logs l INNER JOIN reminders r ON l.reminderId = r.id " +
            "WHERE l.actionEpochDay = :epochDay ORDER BY l.at DESC, l.id DESC",
    )
    fun observeLogsWithTitleOn(epochDay: Long): Flow<List<ReminderLogWithTitle>>
}

@Dao
interface ImportantDateDao {
    @Query("SELECT * FROM important_dates ORDER BY month ASC, day ASC, id ASC")
    fun observeAll(): Flow<List<ImportantDateEntity>>

    @Query("SELECT * FROM important_dates ORDER BY month ASC, day ASC, id ASC")
    suspend fun getAll(): List<ImportantDateEntity>

    @Query("SELECT * FROM important_dates WHERE id = :id")
    suspend fun get(id: Long): ImportantDateEntity?

    @Query("SELECT COUNT(*) FROM important_dates")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(date: ImportantDateEntity): Long

    @Update
    suspend fun update(date: ImportantDateEntity)

    @Delete
    suspend fun delete(date: ImportantDateEntity)
}

@Dao
interface ListDao {
    @Query("SELECT * FROM lists ORDER BY pinned DESC, sortOrder ASC, id ASC")
    fun observeAllLists(): Flow<List<ListEntity>>

    @Query("SELECT * FROM lists ORDER BY pinned DESC, sortOrder ASC, id ASC")
    suspend fun getAllLists(): List<ListEntity>

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun getList(id: Long): ListEntity?

    @Query("SELECT * FROM lists WHERE id = :id")
    fun observeList(id: Long): Flow<ListEntity?>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM lists")
    suspend fun maxListSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertList(list: ListEntity): Long

    @Update
    suspend fun updateList(list: ListEntity)

    @Delete
    suspend fun deleteList(list: ListEntity)

    @Query("SELECT * FROM list_items ORDER BY checked ASC, sortOrder ASC, id ASC")
    fun observeAllItems(): Flow<List<ListItemEntity>>

    @Query("SELECT * FROM list_items ORDER BY checked ASC, sortOrder ASC, id ASC")
    suspend fun getAllItems(): List<ListItemEntity>

    @Query("SELECT * FROM list_items WHERE listId = :listId ORDER BY checked ASC, sortOrder ASC, id ASC")
    fun observeItems(listId: Long): Flow<List<ListItemEntity>>

    @Query("SELECT * FROM list_items WHERE listId = :listId ORDER BY checked ASC, sortOrder ASC, id ASC")
    suspend fun getItems(listId: Long): List<ListItemEntity>

    @Query("SELECT * FROM list_items WHERE id = :id")
    suspend fun getItem(id: Long): ListItemEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM list_items WHERE listId = :listId")
    suspend fun maxItemSortOrder(listId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: ListItemEntity): Long

    @Update
    suspend fun updateItem(item: ListItemEntity)

    @Delete
    suspend fun deleteItem(item: ListItemEntity)

    @Query("UPDATE list_items SET checked = 0 WHERE listId = :listId")
    suspend fun uncheckAll(listId: Long)
}

@Dao
interface WatchDao {
    @Query("SELECT * FROM watch_items ORDER BY addedEpochDay DESC, id DESC")
    fun observeAll(): Flow<List<WatchItemEntity>>

    @Query("SELECT * FROM watch_items ORDER BY addedEpochDay DESC, id DESC")
    suspend fun getAll(): List<WatchItemEntity>

    @Query("SELECT * FROM watch_items WHERE finishedEpochDay = :epochDay ORDER BY id DESC")
    fun observeFinishedOn(epochDay: Long): Flow<List<WatchItemEntity>>

    @Query("SELECT * FROM watch_items WHERE id = :id")
    suspend fun get(id: Long): WatchItemEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: WatchItemEntity): Long

    @Update
    suspend fun update(item: WatchItemEntity)

    @Delete
    suspend fun delete(item: WatchItemEntity)
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts WHERE paidEpochDay IS NULL ORDER BY epochDay DESC, id DESC")
    fun observeOpen(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts WHERE paidEpochDay IS NOT NULL ORDER BY paidEpochDay DESC, id DESC")
    fun observePaid(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts WHERE epochDay = :epochDay OR paidEpochDay = :epochDay ORDER BY id DESC")
    fun observeOn(epochDay: Long): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY epochDay DESC, id DESC")
    suspend fun getAll(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun get(id: Long): DebtEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(debt: DebtEntity): Long

    @Update
    suspend fun update(debt: DebtEntity)

    @Delete
    suspend fun delete(debt: DebtEntity)
}
