package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ListRepositoryTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var repo: ListRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 20, 12, 0).atZone(sp).toInstant(), sp)
        repo = ListRepository(db, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun checkedItemsGoLast() = runBlocking {
        val listId = repo.saveList(null, "Mercado", "🛒", null, pinned = false)
        repo.addItem(listId, "Arroz")
        repo.addItem(listId, "Feijão")
        repo.addItem(listId, "Café")
        val initial = repo.observeItems(listId).first()
        repo.setChecked(initial[0].id, true)

        val updated = repo.observeItems(listId).first()
        assertEquals(listOf("Feijão", "Café", "Arroz"), updated.map { it.text })
        assertFalse(updated[0].checked)
        assertFalse(updated[1].checked)
        assertTrue(updated[2].checked)
    }

    @Test
    fun uncheckAll_resetsList() = runBlocking {
        val listId = repo.saveList(null, "Mala", "🧳", null, pinned = false)
        repo.addItem(listId, "Passaporte")
        repo.addItem(listId, "Carregador")
        repo.observeItems(listId).first().forEach { repo.setChecked(it.id, true) }

        repo.uncheckAll(listId)

        val items = repo.observeItems(listId).first()
        assertTrue(items.all { !it.checked })
    }

    @Test
    fun counts_checkedAndTotal() = runBlocking {
        val listId = repo.saveList(null, "Compras", null, null, pinned = false)
        repo.addItem(listId, "A")
        repo.addItem(listId, "B")
        repo.addItem(listId, "C")
        val items = repo.observeItems(listId).first()
        repo.setChecked(items[0].id, true)

        val overview = repo.observeLists().first().single()
        assertEquals(1 to 3, overview.second)
    }

    @Test
    fun pinnedFirst() = runBlocking {
        repo.saveList(null, "Normal", null, null, pinned = false)
        repo.saveList(null, "Fixada", null, null, pinned = true)

        val lists = repo.observeLists().first()
        assertEquals(listOf("Fixada", "Normal"), lists.map { it.first.name })
    }

    @Test
    fun blankItem_ignored() = runBlocking {
        val listId = repo.saveList(null, "Teste", null, null, pinned = false)
        repo.addItem(listId, "   ")
        assertTrue(repo.observeItems(listId).first().isEmpty())
    }

    @Test
    fun deleteList_cascadesItems() = runBlocking {
        val listId = repo.saveList(null, "Apagar", null, null, pinned = false)
        repo.addItem(listId, "Item 1")
        repo.deleteList(listId)

        assertTrue(repo.observeLists().first().isEmpty())
        assertTrue(repo.observeItems(listId).first().isEmpty())
    }
}
