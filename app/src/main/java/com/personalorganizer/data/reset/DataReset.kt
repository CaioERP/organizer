package com.personalorganizer.data.reset

import android.util.Log
import androidx.room.withTransaction
import com.personalorganizer.core.reminders.ReminderScheduling
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/** O que "recomeçar do zero" apaga. */
enum class ResetMode {
    /** Registros e fotos. Mantém categorias (hábitos), nome, horários e tema. */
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
    private val photoStoreDir: File,
    private val settings: SettingsRepository,
    private val logicalDay: LogicalDay,
    private val reminders: ReminderScheduling,
    private val refreshWidgets: suspend () -> Unit,
) : DataResetter {

    /**
     * Apaga os dados conforme [mode]. Uma vez iniciado, não é cancelável: um cancelamento no meio deixaria os
     * dados pela metade. Quem chama deve ter feito a cópia de segurança antes.
     */
    override suspend fun reset(mode: ResetMode) {
        withContext(NonCancellable + Dispatchers.IO) {
            // Cancela os alarmes dos lembretes antes de apagá-los (depois não há mais ids para cancelar).
            db.brainReminders().getAll().forEach { reminders.cancelBrainReminder(it.id) }

            when (mode) {
                ResetMode.RECORDS -> clearRecords()
                ResetMode.EVERYTHING -> db.clearAllTables()
            }
            clearPhotos()

            when (mode) {
                ResetMode.RECORDS -> settings.restartDays(logicalDay.today())
                ResetMode.EVERYTHING -> settings.clearAllExceptUpdateCheck()
            }

            reminders.rescheduleAll()
            try {
                refreshWidgets()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Os widgets se atualizam sozinhos na próxima virada do dia; não desfaz o reset.
                Log.e(TAG, "Falha ao atualizar os widgets depois de apagar os dados", e)
            }
        }
    }

    /** Apaga todas as tabelas menos `categories`, numa única transação. */
    private suspend fun clearRecords() {
        db.withTransaction {
            val database = db.openHelper.writableDatabase
            // As chaves estrangeiras só são conferidas no commit, quando todas as linhas filhas já saíram.
            database.execSQL("PRAGMA defer_foreign_keys = ON")
            for (table in recordTables(database)) {
                database.execSQL("DELETE FROM `$table`")
            }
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

    private fun clearPhotos() {
        photoStoreDir.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    private companion object {
        const val TAG = "DataReset"
        val KEPT_TABLES = setOf("categories", "android_metadata", "room_master_table")
    }
}
