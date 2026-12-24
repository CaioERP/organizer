package com.personalorganizer.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Treino: cria as tabelas novas sem tocar nas que já existem. O SQL é o `createSql` do schema exportado
 * (`app/schemas/.../2.json`), copiado literalmente.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `exercises` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `catalogKey` TEXT, `name` TEXT NOT NULL, `muscle` TEXT NOT NULL, `type` TEXT NOT NULL, `equipment` TEXT, `loadStepGrams` INTEGER NOT NULL, `note` TEXT, `defaultRestSeconds` INTEGER NOT NULL, `mediaKind` TEXT, `mediaValue` TEXT, `archivedAt` INTEGER, `createdAt` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_exercises_catalogKey` ON `exercises` (`catalogKey`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `workouts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `workout_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `workoutId` INTEGER NOT NULL, `exerciseId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `sets` INTEGER NOT NULL, `warmupSets` INTEGER NOT NULL, `targetRepsMin` INTEGER, `targetRepsMax` INTEGER, `targetSeconds` INTEGER, `restSeconds` INTEGER NOT NULL, `supersetWithNext` INTEGER NOT NULL, FOREIGN KEY(`workoutId`) REFERENCES `workouts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_items_workoutId` ON `workout_items` (`workoutId`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_items_exerciseId` ON `workout_items` (`exerciseId`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `workout_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `workoutId` INTEGER, `name` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `lastActivityAt` INTEGER NOT NULL, FOREIGN KEY(`workoutId`) REFERENCES `workouts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_workoutId` ON `workout_sessions` (`workoutId`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_epochDay` ON `workout_sessions` (`epochDay`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_endedAt` ON `workout_sessions` (`endedAt`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `workout_session_exercises` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `exerciseId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `name` TEXT NOT NULL, `muscle` TEXT NOT NULL, `type` TEXT NOT NULL, `targetRepsMin` INTEGER, `targetRepsMax` INTEGER, `targetSeconds` INTEGER, `restSeconds` INTEGER NOT NULL, `supersetWithNext` INTEGER NOT NULL, FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_exercises_sessionId` ON `workout_session_exercises` (`sessionId`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_exercises_exerciseId` ON `workout_session_exercises` (`exerciseId`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `workout_sets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionExerciseId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `warmup` INTEGER NOT NULL, `loadGrams` INTEGER, `reps` INTEGER, `seconds` INTEGER, `distanceMeters` INTEGER, `stopwatchStartedAt` INTEGER, `confirmedAt` INTEGER, FOREIGN KEY(`sessionExerciseId`) REFERENCES `workout_session_exercises`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sets_sessionExerciseId` ON `workout_sets` (`sessionExerciseId`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `body_measurements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `epochDay` INTEGER NOT NULL, `metric` TEXT NOT NULL, `value` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_body_measurements_epochDay_metric` ON `body_measurements` (`epochDay`, `metric`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `progress_photos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `epochDay` INTEGER NOT NULL, `fileName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_progress_photos_epochDay` ON `progress_photos` (`epochDay`)",
        )
    }
}

val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
