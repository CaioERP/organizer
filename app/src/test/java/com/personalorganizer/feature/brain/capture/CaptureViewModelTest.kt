package com.personalorganizer.feature.brain.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.testing.TestContainerRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureViewModelTest {
    @get:Rule val app = TestContainerRule()

    private val store = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun viewModel(): CaptureViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = with(app.container) {
                CaptureViewModel(tasks, lists, watchItems, debts, tags) as T
            }
        }
        return ViewModelProvider(store, factory)[CaptureViewModel::class.java]
    }

    @Test
    fun knownPeople_includesPaidDebtsOnce() = runBlocking {
        val debts = app.container.debts
        val day = LocalDate.of(2026, 12, 19)
        debts.save(null, DebtDirection.OWED_TO_ME, "Ana", 1_000, null, day)
        debts.markPaid(debts.save(null, DebtDirection.I_OWE, "Bia", 2_000, null, day))
        debts.markPaid(debts.save(null, DebtDirection.OWED_TO_ME, "Ana", 3_000, null, day))

        val data = withTimeout(5_000) { viewModel().data.first { it.loaded && it.debts.size == 3 } }

        assertEquals(listOf("Ana", "Bia"), data.knownPeople)
    }

    @Test
    fun saveTask_persistsEveryField() = runBlocking {
        viewModel().saveTask(null, "Comprar café", "Moído", important = true, tags = listOf("casa"))

        val saved = withTimeout(5_000) { app.container.tasks.observePending().first { it.isNotEmpty() } }.single()

        assertEquals("Comprar café", saved.title)
        assertEquals("Moído", saved.note)
        assertTrue(saved.important)
        assertEquals(listOf("casa"), saved.tags)
    }

    @Test
    fun deleteTask_removesTheTask() = runBlocking {
        val tasks = app.container.tasks
        val id = tasks.save(null, "Comprar pão", null, false, emptyList())

        viewModel().deleteTask(id)

        withTimeout(5_000) { tasks.observePending().first { it.isEmpty() } }
        Unit
    }

    @Test
    fun watchItem_isSavedReadWithItsTagsAndDeleted() = runBlocking {
        val watch = app.container.watchItems
        val vm = viewModel()

        vm.saveWatchItem(null, "Duna", WatchKind.BOOK, "Volume 1", listOf("ficção"))
        val saved = withTimeout(5_000) { watch.observe(null, null).first { it.isNotEmpty() } }.single()

        assertEquals("Duna", saved.title)
        assertEquals(WatchKind.BOOK, saved.kind)
        assertEquals("Volume 1", saved.note)
        assertEquals(listOf("ficção"), vm.watchTags(saved.id))

        vm.deleteWatchItem(saved.id)

        withTimeout(5_000) { watch.observe(null, null).first { it.isEmpty() } }
        Unit
    }

    @Test
    fun debt_isSavedAndDeleted() = runBlocking {
        val debts = app.container.debts
        val vm = viewModel()
        val day = LocalDate.of(2026, 12, 19)

        vm.saveDebt(null, DebtDirection.I_OWE, "Bia", 2_000, "Almoço", day)
        val saved = withTimeout(5_000) { debts.observeOpen().first { it.isNotEmpty() } }.single()

        assertEquals(DebtDirection.I_OWE, saved.direction)
        assertEquals("Bia", saved.person)
        assertEquals(2_000, saved.amountCents)
        assertEquals("Almoço", saved.description)
        assertEquals(day.toEpochDay(), saved.epochDay)

        vm.deleteDebt(saved.id)

        withTimeout(5_000) { debts.observeOpen().first { it.isEmpty() } }
        Unit
    }

    @Test
    fun saveTask_survivesClearingTheScreen() = runBlocking {
        viewModel().saveTask(null, "Comprar pão", null, false, emptyList())
        store.clear()

        val saved = withTimeout(5_000) { app.container.tasks.observePending().first { it.isNotEmpty() } }

        assertEquals(listOf("Comprar pão"), saved.map { it.title })
    }

    @Test
    fun createList_reportsTheNewId() = runBlocking {
        val reported = CompletableDeferred<Long>()

        viewModel().createList("Mercado", null, false) { reported.complete(it) }

        val id = withTimeout(5_000) { reported.await() }
        assertEquals("Mercado", app.container.lists.getList(id)?.name)
    }
}
