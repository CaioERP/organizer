package com.personalorganizer.feature.categories

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.domain.model.AnswerType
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CategoryEditorViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var repo: CategoryRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        repo = CategoryRepository(db, LogicalDay(clock) { sp })
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun newCategory_savesWithCreate() = runBlocking {
        val vm = CategoryEditorViewModel(id = null, repo = repo)
        vm.setName("Tocar violão")
        vm.setEmoji("🎸")
        vm.setType(AnswerType.YES_NO)

        val saved = CompletableDeferred<Unit>()
        vm.save { saved.complete(Unit) }
        withTimeout(5_000) { saved.await() }

        val all = repo.observeAll().first()
        assertEquals(1, all.size)
        assertEquals("Tocar violão", all.single().name)
        assertEquals("🎸", all.single().emoji)
        assertEquals("Tocar violão?", all.single().prompt)
    }

    @Test
    fun edit_typeSelectorLocked() = runBlocking {
        repo.activateFromCatalog(listOf("agua"))
        val agua = repo.observeAll().first().single()

        val vm = CategoryEditorViewModel(id = agua.id, repo = repo)
        withTimeout(5_000) {
            vm.state.first { it.name == "Água" }
        }
        assertTrue(vm.state.value.typeLocked)

        vm.setType(AnswerType.YES_NO)
        assertEquals(AnswerType.NUMBER, vm.state.value.type)
    }

    @Test
    fun invalidDraft_doesNotSave() = runBlocking {
        val vm = CategoryEditorViewModel(id = null, repo = repo)
        vm.setName("   ")
        var called = false
        vm.save { called = true }

        assertEquals(false, called)
        assertTrue(DraftError.NameRequired in vm.state.value.errors)
        assertTrue(repo.observeAll().first().isEmpty())
    }
}
