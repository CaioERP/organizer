package com.personalorganizer.feature.brain.links

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.net.LinkTitleFetcher
import com.personalorganizer.data.repo.LinkRepository
import com.personalorganizer.data.repo.TagRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LinkEditorViewModelTest {
    private val sp = ZoneId.of("America/Sao_Paulo")
    private lateinit var db: AppDatabase
    private lateinit var tags: TagRepository
    private lateinit var logicalDay: LogicalDay
    private lateinit var bgScope: CoroutineScope

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tags = TagRepository(db)
        val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
        logicalDay = LogicalDay(clock) { sp }
        bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        bgScope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun save_returnsImmediately_whenFetcherSlow() = runBlocking {
        val slowFetcher = object : LinkTitleFetcher {
            override suspend fun fetch(url: String): String? {
                delay(10_000)
                return "Título lento"
            }
        }
        val links = LinkRepository(db, tags, slowFetcher, bgScope, logicalDay)
        val vm = LinkEditorViewModel(
            linkId = null,
            prefillText = "https://example.com/lento",
            initialEpochDay = null,
            links = links,
            tags = tags,
            logicalDay = logicalDay,
        )
        vm.setDescription("Ler depois")

        val start = System.currentTimeMillis()
        val savedId = CompletableDeferred<Long>()
        vm.save { savedId.complete(it) }
        val id = withTimeout(2_000) { savedId.await() }
        val elapsed = System.currentTimeMillis() - start

        assertTrue(elapsed < 2_000, "Expected immediate save, took ${elapsed}ms")
        val stored = assertNotNull(links.get(id))
        assertNull(stored.title)
    }

    @Test
    fun fetchedTitle_appliedAfterSave() = runBlocking {
        val gate = CompletableDeferred<String>()
        val fetcher = object : LinkTitleFetcher {
            override suspend fun fetch(url: String): String? = gate.await()
        }
        val links = LinkRepository(db, tags, fetcher, bgScope, logicalDay)
        val vm = LinkEditorViewModel(
            linkId = null,
            prefillText = "https://example.com/artigo",
            initialEpochDay = null,
            links = links,
            tags = tags,
            logicalDay = logicalDay,
        )

        val savedId = CompletableDeferred<Long>()
        vm.save { savedId.complete(it) }
        val id = withTimeout(5_000) { savedId.await() }

        gate.complete("Artigo buscado")
        val updated = withTimeout(5_000) {
            links.observeAll().first { list -> list.any { it.id == id && it.title == "Artigo buscado" } }
        }
        assertEquals("Artigo buscado", updated.first { it.id == id }.title)
    }

    @Test
    fun fetchedTitle_notAppliedIfUserTypedTitle() = runBlocking {
        var fetchCalled = false
        val fetcher = object : LinkTitleFetcher {
            override suspend fun fetch(url: String): String {
                fetchCalled = true
                return "Título da internet"
            }
        }
        val links = LinkRepository(db, tags, fetcher, bgScope, logicalDay)
        val vm = LinkEditorViewModel(
            linkId = null,
            prefillText = "https://example.com/manual",
            initialEpochDay = null,
            links = links,
            tags = tags,
            logicalDay = logicalDay,
        )
        vm.setTitle("Meu título")

        val savedId = CompletableDeferred<Long>()
        vm.save { savedId.complete(it) }
        val id = withTimeout(5_000) { savedId.await() }

        delay(100)
        assertFalse(fetchCalled)
        assertEquals("Meu título", assertNotNull(links.get(id)).title)
    }

    @Test
    fun prefill_withoutUrl_goesToDescription() = runBlocking {
        val fetcher = object : LinkTitleFetcher {
            override suspend fun fetch(url: String): String? = null
        }
        val links = LinkRepository(db, tags, fetcher, bgScope, logicalDay)
        val vm = LinkEditorViewModel(
            linkId = null,
            prefillText = "Receita que a Ana indicou",
            initialEpochDay = null,
            links = links,
            tags = tags,
            logicalDay = logicalDay,
        )

        assertEquals("", vm.state.value.url)
        assertEquals("Receita que a Ana indicou", vm.state.value.description)
        assertFalse(vm.state.value.canSave)
    }
}
