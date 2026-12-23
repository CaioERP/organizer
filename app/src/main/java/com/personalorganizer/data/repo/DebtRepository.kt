package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.domain.debts.DebtDirection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import kotlin.math.abs

data class PersonBalance(
    val person: String,
    val netCents: Long,
)

data class DebtSummary(
    val toReceiveCents: Long,
    val toPayCents: Long,
    val byPerson: List<PersonBalance>,
)

/** Itens em aberto de uma pessoa, com o saldo (positivo = ela te deve). */
data class PersonDebts(
    val personKey: String,
    val person: String,
    val netCents: Long,
    val items: List<DebtEntity>,
)

private fun DebtEntity.signedCents(): Long = when (direction) {
    DebtDirection.OWED_TO_ME -> amountCents
    DebtDirection.I_OWE -> -amountCents
}

class DebtRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
) {
    private val dao = db.debts()

    fun observeOpen(): Flow<List<DebtEntity>> = dao.observeOpen()

    fun observePaid(): Flow<List<DebtEntity>> = dao.observePaid()

    fun observeSummary(): Flow<DebtSummary> =
        dao.observeOpen().map { open ->
            val grouped = open.groupBy { it.personKey }
            val byPerson = grouped.mapNotNull { (_, items) ->
                val net = items.sumOf { item ->
                    when (item.direction) {
                        DebtDirection.OWED_TO_ME -> item.amountCents
                        DebtDirection.I_OWE -> -item.amountCents
                    }
                }
                if (net == 0L) return@mapNotNull null
                val latestName = items.maxWithOrNull(
                    compareBy<DebtEntity> { it.epochDay }.thenBy { it.id },
                )?.person ?: items.first().person
                PersonBalance(person = latestName, netCents = net)
            }.sortedByDescending { abs(it.netCents) }

            DebtSummary(
                toReceiveCents = byPerson.filter { it.netCents > 0 }.sumOf { it.netCents },
                toPayCents = byPerson.filter { it.netCents < 0 }.sumOf { -it.netCents },
                byPerson = byPerson,
            )
        }

    /** Itens em aberto agrupados por pessoa; quem tem saldo zero mas itens em aberto continua na lista. */
    fun observeByPerson(): Flow<List<PersonDebts>> =
        dao.observeOpen().map { open ->
            open.groupBy { it.personKey }.map { (key, items) ->
                val latest = items.maxWithOrNull(compareBy<DebtEntity> { it.epochDay }.thenBy { it.id })
                PersonDebts(
                    personKey = key,
                    person = latest?.person ?: items.first().person,
                    netCents = items.sumOf { it.signedCents() },
                    items = items.sortedWith(compareByDescending<DebtEntity> { it.epochDay }.thenByDescending { it.id }),
                )
            }.sortedByDescending { abs(it.netCents) }
        }

    fun observeOn(day: LocalDate): Flow<List<DebtEntity>> = dao.observeOn(day.toEpochDay())

    suspend fun getAll(): List<DebtEntity> = dao.getAll()

    suspend fun get(id: Long): DebtEntity? = dao.get(id)

    suspend fun save(
        id: Long?,
        direction: DebtDirection,
        person: String,
        amountCents: Long,
        description: String?,
        day: LocalDate,
    ): Long {
        val trimmedPerson = person.trim()
        val personKey = normalizeKey(trimmedPerson)
        require(personKey.isNotEmpty()) { "Pessoa obrigatória" }
        require(amountCents > 0L) { "Valor deve ser positivo" }
        val trimmedDesc = description?.trim()?.takeIf { it.isNotEmpty() }
        val existing = id?.let { dao.get(it) }
        return if (existing == null) {
            dao.insert(
                DebtEntity(
                    direction = direction,
                    person = trimmedPerson,
                    personKey = personKey,
                    amountCents = amountCents,
                    description = trimmedDesc,
                    epochDay = day.toEpochDay(),
                    paidEpochDay = null,
                ),
            )
        } else {
            dao.update(
                existing.copy(
                    direction = direction,
                    person = trimmedPerson,
                    personKey = personKey,
                    amountCents = amountCents,
                    description = trimmedDesc,
                    epochDay = day.toEpochDay(),
                ),
            )
            existing.id
        }
    }

    suspend fun markPaid(id: Long) {
        val existing = dao.get(id) ?: return
        dao.update(existing.copy(paidEpochDay = logicalDay.today().toEpochDay()))
    }

    /** Quita todos os itens em aberto da pessoa e devolve os ids, para o Desfazer. */
    suspend fun settleAll(personKey: String): List<Long> = db.withTransaction {
        val today = logicalDay.today().toEpochDay()
        val open = dao.getAll().filter { it.personKey == personKey && it.paidEpochDay == null }
        open.forEach { dao.update(it.copy(paidEpochDay = today)) }
        open.map { it.id }
    }

    suspend fun reopenAll(ids: List<Long>) {
        db.withTransaction {
            ids.forEach { id ->
                dao.get(id)?.let { dao.update(it.copy(paidEpochDay = null)) }
            }
        }
    }

    suspend fun reopen(id: Long) {
        val existing = dao.get(id) ?: return
        dao.update(existing.copy(paidEpochDay = null))
    }

    suspend fun delete(id: Long) {
        dao.get(id)?.let { dao.delete(it) }
    }
}
