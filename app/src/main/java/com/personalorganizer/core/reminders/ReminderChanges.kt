package com.personalorganizer.core.reminders

import com.personalorganizer.data.repo.BrainReminderRepository
import com.personalorganizer.domain.reminders.Repeat
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

/** A mudança [id] foi gravada, mas os alarmes não foram reagendados. Quem repetir deve usar esse id. */
class RescheduleFailed(val id: Long, cause: Throwable) : Exception(cause)

/**
 * O único lugar que conclui, pula, apaga ou salva um lembrete, mantendo alarmes e notificação em dia.
 * Nenhuma mudança é cancelável no meio. Todas reagendam mesmo que a gravação falhe, para o alarme não se perder.
 */
class ReminderChanges(
    private val repo: BrainReminderRepository,
    private val scheduling: ReminderScheduling,
    private val clearNotification: (Long) -> Unit,
) {
    suspend fun done(id: Long, dueEpochDay: Long?) {
        change {
            scheduling.cancelBrainReminder(id)
            repo.markDone(id, dueEpochDay)
            clearNotification(id)
            id
        }
    }

    suspend fun skip(id: Long, dueEpochDay: Long?) {
        change {
            scheduling.cancelBrainReminder(id)
            repo.skip(id, dueEpochDay)
            clearNotification(id)
            id
        }
    }

    suspend fun delete(id: Long) {
        change {
            scheduling.cancelBrainReminder(id)
            repo.deleteReminder(id)
            clearNotification(id)
            id
        }
    }

    /** A notificação só sai se o próximo vencimento ou o horário mudaram. */
    suspend fun save(
        id: Long?,
        title: String,
        note: String?,
        repeat: Repeat,
        anchor: LocalDate,
        time: LocalTime?,
    ): Long = change {
        // O alarme não é cancelado: o reagendamento já o troca.
        val before = id?.let { repo.getReminder(it) }
        val savedId = repo.saveReminder(id, title, note, repeat, anchor, time)
        if (before != null) {
            val after = repo.getReminder(savedId)
            if (after?.nextDueEpochDay != before.nextDueEpochDay || after?.minuteOfDay != before.minuteOfDay) {
                clearNotification(savedId)
            }
        }
        savedId
    }

    /** Antes de apagar os dados: cancela alarmes e tira notificações de todos. Não grava nem reagenda. */
    suspend fun forgetAll() {
        withContext(NonCancellable) {
            repo.getAllReminders().forEach {
                scheduling.cancelBrainReminder(it.id)
                clearNotification(it.id)
            }
        }
    }

    /** Roda [write], que devolve o id do lembrete mudado, e reagenda. A falha da gravação tem precedência. */
    private suspend fun change(write: suspend () -> Long): Long = withContext(NonCancellable) {
        val id = try {
            write()
        } catch (failure: Throwable) {
            try {
                scheduling.rescheduleAll()
            } catch (other: Throwable) {
                failure.addSuppressed(other)
            }
            throw failure
        }
        try {
            scheduling.rescheduleAll()
        } catch (failure: Throwable) {
            throw RescheduleFailed(id, failure)
        }
        id
    }
}
