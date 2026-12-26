package com.personalorganizer.data.db

import android.app.Application
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.backup.BACKUP_DB_VERSION
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
// Sem o App real: ele abre o organizer.db em segundo plano e disputaria o arquivo que o teste monta.
@Config(application = Application::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val opened = mutableListOf<AppDatabase>()

    @After
    fun tearDown() {
        opened.forEach { it.close() }
    }

    @Test
    fun migratesVersion1KeepingEveryRow() {
        var before = emptyMap<String, List<List<Any?>>>()
        createDatabaseAtVersion(context.getDatabasePath(MIGRATED), 1) { db ->
            VERSION_1_ROWS.forEach(db::execSQL)
            before = VERSION_1_TABLES.associateWith { db.rawQuery(selectAll(it), null).rows() }
        }
        assertEquals(17, before.size)
        before.forEach { (table, rows) -> assertTrue(rows.isNotEmpty(), "sem linhas em $table") }

        val db = open(MIGRATED)

        assertEquals(BACKUP_DB_VERSION, db.version)
        VERSION_1_TABLES.forEach { table ->
            assertContentEquals(table, before.getValue(table), db.query(selectAll(table)).rows())
        }
        assertEquals(emptyList(), db.query("PRAGMA foreign_key_check").rows())
    }

    /** O construtor usado pelo app precisa registrar a migração, senão quem atualiza não abre o banco. */
    @Test
    fun appBuilderMigratesAVersion1Database() {
        createDatabaseAtVersion(context.getDatabasePath("organizer.db"), 1) { db -> VERSION_1_ROWS.forEach(db::execSQL) }

        val db = AppDatabase.build(context).also { opened += it }.openHelper.writableDatabase

        assertEquals(BACKUP_DB_VERSION, db.version)
        assertEquals(listOf(listOf<Any?>("Água 💧")), db.query("SELECT name FROM categories WHERE id = 7").rows())
    }

    @Test
    fun migratedSchemaMatchesAFreshInstall() {
        createDatabaseAtVersion(context.getDatabasePath(MIGRATED), 1)

        val migrated = open(MIGRATED).schema()
        val fresh = open("fresh.db").schema()

        assertTrue(fresh.any { it.contains("workout_sets") })
        assertEquals(fresh, migrated)
    }

    @Test
    fun newTablesStartEmptyAndAcceptRows() {
        createDatabaseAtVersion(context.getDatabasePath(MIGRATED), 1)
        val db = open(MIGRATED)
        NEW_TABLES.forEach { assertEquals(0, db.count(it), it) }

        db.execSQL(
            "INSERT INTO exercises (id, catalogKey, name, muscle, type, equipment, loadStepGrams, note, " +
                "defaultRestSeconds, mediaKind, mediaValue, archivedAt, createdAt) VALUES (1, 'supino_reto', " +
                "'Supino reto', 'CHEST', 'LOAD_REPS', 'BARBELL', 2500, NULL, 90, NULL, NULL, NULL, 1)",
        )
        db.execSQL("INSERT INTO workouts (id, name, sortOrder, createdAt) VALUES (1, 'Treino A', 0, 1)")
        db.execSQL(
            "INSERT INTO workout_items (id, workoutId, exerciseId, position, sets, warmupSets, targetRepsMin, " +
                "targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES (1, 1, 1, 0, 3, 1, 8, 12, NULL, 90, 0)",
        )
        db.execSQL(
            "INSERT INTO workout_sessions (id, workoutId, name, epochDay, startedAt, endedAt, lastActivityAt) " +
                "VALUES (1, 1, 'Treino A', 20000, 1, NULL, 1)",
        )
        db.execSQL(
            "INSERT INTO workout_session_exercises (id, sessionId, exerciseId, position, name, muscle, type, " +
                "targetRepsMin, targetRepsMax, targetSeconds, restSeconds, supersetWithNext) " +
                "VALUES (1, 1, 1, 0, 'Supino reto', 'CHEST', 'LOAD_REPS', 8, 12, NULL, 90, 0)",
        )
        db.execSQL(
            "INSERT INTO workout_sets (id, sessionExerciseId, position, warmup, loadGrams, reps, seconds, " +
                "distanceMeters, stopwatchStartedAt, confirmedAt) VALUES (1, 1, 0, 0, 40000, 10, NULL, NULL, NULL, 2)",
        )
        db.execSQL("INSERT INTO body_measurements (id, epochDay, metric, value) VALUES (1, 20000, 'WEIGHT', 80000)")
        db.execSQL("INSERT INTO progress_photos (id, epochDay, fileName, createdAt) VALUES (1, 20000, 'foto.jpg', 1)")
        NEW_TABLES.forEach { assertEquals(1, db.count(it), it) }

        db.execSQL("DELETE FROM workouts WHERE id = 1")

        assertEquals(listOf(listOf<Any?>(null)), db.query("SELECT workoutId FROM workout_sessions").rows())
        assertEquals(0, db.count("workout_items"))
        listOf("exercises", "workout_sessions", "workout_session_exercises", "workout_sets").forEach {
            assertEquals(1, db.count(it), it)
        }
        assertFailsWith<SQLiteConstraintException> { db.execSQL("DELETE FROM exercises WHERE id = 1") }
        assertEquals(1, db.count("exercises"))
    }

    private fun open(name: String): SupportSQLiteDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
            .also { opened += it }
            .openHelper.writableDatabase

    private fun selectAll(table: String) = "SELECT * FROM `$table` ORDER BY rowid"

    private fun assertContentEquals(table: String, expected: List<List<Any?>>, actual: List<List<Any?>>) =
        assertEquals(expected, actual, "linhas diferentes em $table")

    private fun SupportSQLiteDatabase.count(table: String): Int =
        query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getInt(0) }

    private fun SupportSQLiteDatabase.schema(): List<String> =
        query(
            "SELECT type, name, sql FROM sqlite_master WHERE name NOT IN ('room_master_table', 'android_metadata') " +
                "AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\' ORDER BY type, name",
        ).rows().map { row -> row.joinToString(" | ").replace(Regex("\\s+"), " ") }

    private fun Cursor.rows(): List<List<Any?>> = use {
        buildList {
            while (moveToNext()) {
                add(
                    List(columnCount) { column ->
                        when (getType(column)) {
                            Cursor.FIELD_TYPE_NULL -> null
                            Cursor.FIELD_TYPE_INTEGER -> getLong(column)
                            Cursor.FIELD_TYPE_FLOAT -> getDouble(column)
                            Cursor.FIELD_TYPE_BLOB -> getBlob(column).toList()
                            else -> getString(column)
                        }
                    },
                )
            }
        }
    }

    private companion object {
        const val MIGRATED = "migrated.db"

        val NEW_TABLES = listOf(
            "exercises",
            "workouts",
            "workout_items",
            "workout_sessions",
            "workout_session_exercises",
            "workout_sets",
            "body_measurements",
            "progress_photos",
        )

        val VERSION_1_TABLES = listOf(
            "categories", "entries", "days", "streak_records", "notes", "note_photos", "links", "tasks", "tags",
            "item_tags", "reminders", "reminder_logs", "important_dates", "lists", "list_items", "watch_items", "debts",
        )

        val VERSION_1_ROWS = listOf(
            "INSERT INTO categories VALUES (7, 'agua', 'Água 💧', '💧', 1, 'Quanto você bebeu?', 'NUMBER', " +
                "'{}', '{\"t\":\"daily\"}', 0, 20000, '[]')",
            "INSERT INTO categories VALUES (9, NULL, 'Meditação', '🧘', 2, 'Meditou?', 'YES_NO', '{}', '{}', 1, " +
                "20001, '[[1,2]]')",
            "INSERT INTO entries VALUES (20001, 7, '3', 0, '{}', 1700000000000)",
            "INSERT INTO entries VALUES (20002, 9, NULL, 1, '{}', 1700000000001)",
            "INSERT INTO days VALUES (20001, 1700000000000, 0)",
            "INSERT INTO streak_records VALUES ('geral', 42)",
            "INSERT INTO notes VALUES (3, 20001, 'Ideia ✨', 'Coração, pão e ação 🚀' || char(10) || 'linha 2', 1, 2)",
            "INSERT INTO note_photos VALUES (4, 3, 'foto-1.jpg', 10, 20, 0)",
            "INSERT INTO links VALUES (5, 20001, 'https://exemplo.com.br/ação', 'Título 📎', 'descrição', 'UNREAD', 1, 2)",
            "INSERT INTO tasks VALUES (6, 'Pagar a conta de água', NULL, 1, 1, 20002, 1700000000002)",
            "INSERT INTO tags VALUES (8, 'Família 👨‍👩‍👧', 'familia')",
            "INSERT INTO item_tags VALUES (8, 'NOTE', 3)",
            "INSERT INTO reminders VALUES (10, 'Vacinação', 'Levar o cartão 💉', 'MONTHLY', 20000, 540, 20030, 1)",
            "INSERT INTO reminder_logs VALUES (11, 10, 20000, 'DONE', 20001, 1700000000003)",
            "INSERT INTO important_dates VALUES (12, 'Aniversário da vovó 🎂', 3, 15, NULL, 'não esquecer', '[0,7]')",
            "INSERT INTO lists VALUES (13, 'Feira 🥕', NULL, NULL, 1, 0, 1)",
            "INSERT INTO list_items VALUES (14, 13, 'Maçã e limão', 0, 0)",
            "INSERT INTO watch_items VALUES (15, 'O Auto da Compadecida', 'MOVIE', 'DONE', 'ótimo 😂', 5, 20000, 20001)",
            "INSERT INTO debts VALUES (16, 'THEY_OWE_ME', 'João', 'joao', 12345, 'almoço 🍽️', 20001, NULL)",
        )
    }
}
