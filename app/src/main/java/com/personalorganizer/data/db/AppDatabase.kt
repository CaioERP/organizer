package com.personalorganizer.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        CategoryEntity::class,
        EntryEntity::class,
        DayEntity::class,
        StreakRecordEntity::class,
        NoteEntity::class,
        NotePhotoEntity::class,
        LinkEntity::class,
        TaskEntity::class,
        TagEntity::class,
        ItemTagEntity::class,
        ReminderEntity::class,
        ReminderLogEntity::class,
        ImportantDateEntity::class,
        ListEntity::class,
        ListItemEntity::class,
        WatchItemEntity::class,
        DebtEntity::class,
        ExerciseEntity::class,
        WorkoutEntity::class,
        WorkoutItemEntity::class,
        WorkoutSessionEntity::class,
        WorkoutSessionExerciseEntity::class,
        WorkoutSetEntity::class,
        BodyMeasurementEntity::class,
        ProgressPhotoEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categories(): CategoryDao
    abstract fun entries(): EntryDao
    abstract fun days(): DayDao
    abstract fun streakRecords(): StreakRecordDao
    abstract fun notes(): NoteDao
    abstract fun links(): LinkDao
    abstract fun tasks(): TaskDao
    abstract fun tags(): TagDao
    abstract fun brainReminders(): ReminderDao
    abstract fun importantDates(): ImportantDateDao
    abstract fun lists(): ListDao
    abstract fun watchItems(): WatchDao
    abstract fun debts(): DebtDao
    abstract fun exercises(): ExerciseDao
    abstract fun workouts(): WorkoutDao
    abstract fun sessions(): SessionDao
    abstract fun history(): HistoryDao
    abstract fun body(): BodyDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "organizer.db",
            )
                .setJournalMode(JournalMode.TRUNCATE)
                .addMigrations(*ALL_MIGRATIONS)
                .build()
    }
}
