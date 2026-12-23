package com.personalorganizer.feature.brain

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.net.LinkTitleFetcher
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.data.repo.BrainSearch
import com.personalorganizer.data.repo.DebtRepository
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.common.UNDO_WINDOW_MS
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.NoteRepository
import com.personalorganizer.data.repo.TagRepository
import com.personalorganizer.data.repo.TaskRepository
import com.personalorganizer.data.repo.defaultBrainSearchSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BrainViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var bgScope: CoroutineScope
    private lateinit var logicalDay: LogicalDay
    private lateinit var tags: TagRepository
    private lateinit var notes: NoteRepository
    private lateinit var links: LinkRepository
    private lateinit var tasks: TaskRepository
    private lateinit var search: BrainSearch
    private lateinit var mainDispatcher: kotlinx.coroutines.test.TestDispatcher

    @Before
    fun setUp() {
        mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        logicalDay = LogicalDay(clock) { sp }
        tags = TagRepository(db)
        notes = NoteRepository(db, PhotoStore(File(tempFolder.root, "photos")), tags, logicalDay)
        val noOpFetcher = object : LinkTitleFetcher {
            override suspend fun fetch(url: String): String? = null
        }
        links = LinkRepository(db, tags, noOpFetcher, bgScope, logicalDay)
        tasks = TaskRepository(db, tags, logicalDay)
        val sources = defaultBrainSearchSources(notes, links, tasks)
        search = BrainSearch { sources }
    }

    @After
    fun tearDown() {
        bgScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun createVm(debts: DebtRepository? = null) = BrainViewModel(
        notes = notes,
        links = links,
        tasks = tasks,
        tags = tags,
        search = search,
        logicalDay = logicalDay,
        debts = debts,
    )

    @Test
    fun allFeed_groupsByDayDesc() = runBlocking {
        val dec17 = LocalDate.of(2026, 12, 17)
        val dec19 = LocalDate.of(2026, 12, 19)
        notes.save(null, dec17, "Antiga", "Corpo", emptyList())
        links.save(null, dec19, "https://example.com", "Recente", "Desc", emptyList())

        val vm = createVm()
        val state = withTimeout(5_000) { vm.state.first { it.feed.size == 2 } }

        assertEquals(listOf(dec19, dec17), state.feed.map { it.first })
    }

    @Test
    fun linksFilter_defaultsToToRead() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        links.save(null, day, "https://a.com", "Para ler", "Desc", emptyList())
        val readId = links.save(null, day, "https://b.com", "Já lido", "Desc", emptyList())
        links.setStatus(readId, LinkStatus.READ)

        val vm = createVm()
        vm.setFilter(BrainFilter.LINKS)

        val state = withTimeout(5_000) {
            vm.state.first { it.filter == BrainFilter.LINKS && it.feed.isNotEmpty() }
        }
        assertEquals(LinkFilter.TO_READ, state.linkFilter)
        val items = state.feed.flatMap { it.second }
        assertEquals(1, items.size)
        assertEquals("Para ler", (items.single() as BrainItem.LinkItem).link.title)
    }

    @Test
    fun query_overridesFilter() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        notes.save(null, day, "Receita secreta", "Bolo de cenoura", emptyList())
        links.save(null, day, "https://other.com", "Outro assunto", "Nada", emptyList())

        val vm = createVm()
        vm.setFilter(BrainFilter.LINKS)
        vm.setQuery("cenoura")

        val state = withTimeout(5_000) {
            vm.state.first {
                it.query == "cenoura" &&
                    it.feed.flatMap { g -> g.second }.any { item -> item is BrainItem.NoteItem }
            }
        }
        val items = state.feed.flatMap { it.second }
        assertEquals(1, items.size)
        assertEquals("Receita secreta", (items.single() as BrainItem.NoteItem).note.title)
    }

    @Test
    fun setFilter_clearsQuery() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        notes.save(null, day, "Nota qualquer", "Corpo", emptyList())

        val vm = createVm()
        vm.setQuery("cenoura")
        withTimeout(5_000) { vm.state.first { it.query == "cenoura" } }

        vm.setFilter(BrainFilter.NOTES)
        val state = withTimeout(5_000) {
            vm.state.first { it.filter == BrainFilter.NOTES && it.query.isEmpty() }
        }
        assertEquals("", state.query)
        assertEquals(1, state.feed.flatMap { it.second }.size)
    }

    private fun storedVm(store: ViewModelStore): BrainViewModel = ViewModelProvider(
        store,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = createVm() as T
        },
    )[BrainViewModel::class.java]

    @Test
    fun swipeThenLeaveScreen_stillCommitsOnClear() = runBlocking {
        val id = tasks.save(null, "Pagar aluguel", null, false, emptyList())
        val store = ViewModelStore()
        val vm = storedVm(store)

        vm.completeTaskWithUndo(id)
        val hidden = withTimeout(5_000) { vm.state.first { taskKey(id) in it.hiddenKeys } }
        assertEquals(setOf(taskKey(id)), hidden.hiddenKeys)
        assertEquals(emptyList(), tasks.observeCompleted().first().filter { it.id == id })

        // Sair da tela antes dos 5 s: o onCleared grava mesmo com o viewModelScope cancelado.
        store.clear()
        withTimeout(5_000) { tasks.observeCompleted().first { list -> list.any { it.id == id } } }
        Unit
    }

    @Test
    fun twoSwipesInARow_commitFirstNowAndUndoOnlyTheLast() = runBlocking {
        val a = tasks.save(null, "Primeira", null, false, emptyList())
        val b = tasks.save(null, "Segunda", null, false, emptyList())
        val store = ViewModelStore()
        val vm = storedVm(store)

        vm.completeTaskWithUndo(a)
        vm.completeTaskWithUndo(b)

        // A primeira é gravada na hora em que a segunda começa.
        withTimeout(5_000) { tasks.observeCompleted().first { list -> list.any { it.id == a } } }
        assertEquals(true, vm.undoPending())
        assertEquals(false, vm.undoPending())

        val state = withTimeout(5_000) { vm.state.first { it.hiddenKeys.isEmpty() } }
        assertEquals(emptyList(), state.completedTasks.filter { it.id == b })
        assertEquals(true, tasks.observePending().first().any { it.id == b })
        store.clear()
    }

    @Test
    fun settleAll_afterPendingSwipeDelete_commitsTheSwipeFirstAndUndoStaysConsistent() = runBlocking {
        val repo = DebtRepository(db, logicalDay)
        val day = LocalDate.of(2026, 12, 19)
        val first = repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 1_000L, "Almoço", day)
        val second = repo.save(null, DebtDirection.OWED_TO_ME, "Ana", 2_000L, "Cinema", day)
        val vm = createVm(repo)

        vm.deleteDebtWithUndo(first)
        val ids = vm.settleDebts("ana")

        // O gesto pendente é gravado antes do Quitar tudo, então o Desfazer do Quitar não o inclui.
        assertEquals(listOf(second), ids)
        assertEquals(null, repo.get(first))
        vm.reopenDebts(ids)

        // Passa o prazo do Desfazer: nada atrasado pode mexer nos acertos depois.
        mainDispatcher.scheduler.advanceTimeBy(UNDO_WINDOW_MS * 2)
        mainDispatcher.scheduler.runCurrent()

        assertNotNull(repo.get(second))
        assertEquals(null, repo.get(second)?.paidEpochDay)
    }
}
