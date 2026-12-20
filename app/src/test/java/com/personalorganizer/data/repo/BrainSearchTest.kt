package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.net.LinkTitleFetcher
import com.personalorganizer.data.photos.PhotoStore
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.feature.brain.BrainItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BrainSearchTest {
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

    @Before
    fun setUp() {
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
    }

    @Test
    fun ignoresAccentsAndCase() = runTest {
        val day = LocalDate.of(2026, 12, 19)
        notes.save(null, day, "Plano de Ação", "Corpo qualquer", emptyList())
        links.save(
            id = null,
            day = day,
            url = "https://cozinha.example.com/receita",
            title = "Receita de pão de fermentação natural",
            description = "Fazer no sábado",
            tags = emptyList(),
        )

        val acaoResults = search.search("acao")
        assertTrue(acaoResults.any { it is BrainItem.NoteItem && it.note.title == "Plano de Ação" })

        val paoResults = search.search("PÃO")
        assertEquals(1, paoResults.size)
        assertTrue(paoResults.single() is BrainItem.LinkItem)
    }

    @Test
    fun searchesTags() = runTest {
        val day = LocalDate.of(2026, 12, 19)
        notes.save(null, day, "Nota sem palavra", "Texto", listOf("cerâmica"))
        val taskId = tasks.save(null, "Comprar argila", null, important = false, tags = listOf("cerâmica"))
        tasks.complete(taskId)

        val results = search.search("ceramica")
        assertEquals(2, results.size)
    }

    @Test
    fun searchesUrl() = runTest {
        val day = LocalDate.of(2026, 12, 19)
        links.save(
            id = null,
            day = day,
            url = "https://www.youtube.com/watch?v=fingerstyle123",
            title = "Aula de violão",
            description = "Ver minuto 12",
            tags = emptyList(),
        )

        val results = search.search("youtube")
        assertEquals(1, results.size)
        assertTrue(results.single() is BrainItem.LinkItem)
    }

    @Test
    fun emptyQuery_returnsEmpty() = runTest {
        notes.save(null, LocalDate.of(2026, 12, 19), "Algo", "Corpo", emptyList())
        assertTrue(search.search("").isEmpty())
        assertTrue(search.search("   ").isEmpty())
    }

    @Test
    fun findsListItems_andDebtPerson() = runTest {
        val listsRepo = ListRepository(db, logicalDay)
        val remindersRepo = BrainReminderRepository(db, logicalDay)
        val watchRepo = WatchRepository(db, tags, logicalDay)
        val debtsRepo = DebtRepository(db, logicalDay)
        val fullSearch = BrainSearch {
            defaultBrainSearchSources(notes, links, tasks) +
                brainBSearchSources(remindersRepo, listsRepo, watchRepo, debtsRepo) { LocalDate.of(2026, 12, 19) }
        }

        val listId = listsRepo.saveList(null, "Mercado", null, null, pinned = false)
        listsRepo.addItem(listId, "Detergente")
        debtsRepo.save(null, DebtDirection.OWED_TO_ME, "Rennan", 5000L, "Almoço", LocalDate.of(2026, 12, 19))
        watchRepo.save(null, "Duna", WatchKind.BOOK, null, emptyList())

        val listResults = fullSearch.search("detergente")
        val listItem = listResults.single { it is BrainItem.ListItem && it.name == "Mercado" }
        assertEquals(LIST_SEARCH_DAY, listItem.day)
        assertTrue(listItem.day != LocalDate.MIN)

        val debtResults = fullSearch.search("rennan")
        assertTrue(debtResults.any { it is BrainItem.DebtItem && it.debt.person == "Rennan" })

        val watchResults = fullSearch.search("duna")
        assertTrue(watchResults.any { it is BrainItem.WatchItem && it.item.title == "Duna" })
    }
}
