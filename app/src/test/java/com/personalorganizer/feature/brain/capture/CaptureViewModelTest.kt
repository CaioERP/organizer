package com.personalorganizer.feature.brain.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.personalorganizer.domain.debts.DebtDirection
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
