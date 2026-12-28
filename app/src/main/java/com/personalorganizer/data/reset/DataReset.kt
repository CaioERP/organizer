package com.personalorganizer.data.reset

import android.util.Log
import androidx.room.withTransaction
import com.personalorganizer.core.reminders.ReminderChanges
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.backup.PendingRestore
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.MediaDirs
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/** O que "recomeçar do zero" apaga. */
enum class ResetMode {
    /**
     * Registros, inclusive treinos feitos, medidas e fotos. Mantém categorias (hábitos), exercícios, treinos
     * montados, nome, horários e tema.
     */
    RECORDS,

    /** Tudo: volta à configuração inicial, como num app recém-instalado. */
    EVERYTHING,
}

/** A cópia de segurança antes de apagar falhou: nada foi apagado. */
class ResetBackupFailedException : Exception("Safety backup failed")

/** Abstração do reset, para o `UpdateViewModel` ser testável com fakes. */
fun interface DataResetter {
    suspend fun reset(mode: ResetMode)
}

class DataReset(
    private val db: AppDatabase,
    private val filesDir: File,
    private val databaseFile: File,
    private val settings: SettingsRepository,
    private val logicalDay: LogicalDay,
    private val reminders: ReminderScheduling,
    private val reminderChanges: ReminderChanges,
    private val refreshWidgets: suspend () -> Unit,
    /** Encerra o treino em andamento (timer e notificação) antes de ele ser apagado. */
    private val endWorkout: suspend () -> Unit = {},
) : DataResetter {

    /**
     * Apaga os dados conforme [mode]. Uma vez iniciado, não é cancelável: um cancelamento no meio deixaria os
     * dados pela metade. Quem chama deve ter feito a cópia de segurança antes.
     *
     * Uma restauração preparada é descartada primeiro, para o próximo início não trazer os dados de volta. Se o
     * descarte falhar, lança sem apagar nada.
     */
    override suspend fun reset(mode: ResetMode) {
        withContext(NonCancellable + Dispatchers.IO) {
            PendingRestore.discard(filesDir, databaseFile)

            // Uma falha ao encerrar o treino não impede o reset.
            attempt("encerrar o treino", endWorkout)

            // Cancela alarmes e tira notificações antes de apagar os lembretes (depois não há mais ids).
            reminderChanges.forgetAll()

            when (mode) {
                ResetMode.RECORDS -> clearRecords()
                ResetMode.EVERYTHING -> db.clearAllTables()
            }
            clearFiles(mode)

            when (mode) {
                ResetMode.RECORDS -> settings.restartDays(logicalDay.today())
                ResetMode.EVERYTHING -> settings.clearAllExceptUpdateCheck()
            }

            // O aviso de uma restauração que falhou diz que os dados foram mantidos: não vale depois de apagar tudo.
            if (mode == ResetMode.EVERYTHING) {
                attempt("tirar o aviso da restauração") { PendingRestore.acknowledgeFailure(filesDir) }
            }

            reminders.rescheduleAll()
            // Os widgets se atualizam sozinhos na próxima virada do dia; não desfaz o reset.
            attempt("atualizar os widgets", refreshWidgets)
        }
    }

    private suspend fun attempt(what: String, step: suspend () -> Unit) {
        try {
            step()
        } catch (e: Throwable) {
            // Inclusive CancellationException (o estouro de um withTimeout do passo): o reset é NonCancellable.
            Log.e(TAG, "Falha ao $what durante o reset", e)
        }
    }

    /** Apaga os registros numa única transação: tudo menos [KEPT_TABLES] e os exercícios próprios já excluídos. */
    private suspend fun clearRecords() {
        db.withTransaction {
            val database = db.openHelper.writableDatabase
            // As chaves estrangeiras só são conferidas no commit, quando todas as linhas filhas já saíram.
            database.execSQL("PRAGMA defer_foreign_keys = ON")
            for (table in recordTables(database)) {
                database.execSQL("DELETE FROM `$table`")
            }
            // Exercício próprio excluído só continuava aqui por causa do histórico. O pronto escondido fica.
            database.execSQL("DELETE FROM exercises WHERE archivedAt IS NOT NULL AND catalogKey IS NULL")
        }
    }

    /** Lista as tabelas do banco em vez de fixá-las, para uma tabela nova não escapar do reset. */
    private fun recordTables(database: androidx.sqlite.db.SupportSQLiteDatabase): List<String> {
        val tables = mutableListOf<String>()
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                if (name !in KEPT_TABLES) tables += name
            }
        }
        return tables
    }

    /** Depois do commit: em [ResetMode.RECORDS], só ficam as mídias que algum exercício ainda cita. */
    private fun clearFiles(mode: ResetMode) {
        val keptMedia = if (mode == ResetMode.RECORDS) exerciseMediaNames() else emptySet()
        for (dir in MediaDirs.ALL) {
            val kept = if (dir == MediaDirs.EXERCISE_MEDIA) keptMedia else emptySet()
            File(filesDir, dir).listFiles()?.forEach { file ->
                if (file.isFile && file.name !in kept) file.delete()
            }
        }
    }

    // Em LINK, mediaValue é uma URL, não um arquivo.
    private fun exerciseMediaNames(): Set<String> = db.query(
        "SELECT mediaValue FROM exercises WHERE mediaKind IN ('PHOTO', 'VIDEO') AND mediaValue IS NOT NULL",
        null,
    ).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    private companion object {
        const val TAG = "DataReset"
        val KEPT_TABLES = setOf(
            "categories", "exercises", "workouts", "workout_items", "android_metadata", "room_master_table",
        )
    }
}
