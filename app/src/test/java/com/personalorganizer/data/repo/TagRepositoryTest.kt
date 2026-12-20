package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.TaggedType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class TagRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TagRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TagRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun normalizeKey_removesAccents() {
        assertEquals("acao", normalizeKey("Ação"))
        assertEquals("pao de fermentacao", normalizeKey("  PÃO de Fermentação  "))
    }

    @Test
    fun setTags_reusesExistingIgnoringCaseAndAccent() = runTest {
        repo.setTags(TaggedType.NOTE, 1L, listOf("Viagem", "Ação"))
        repo.setTags(TaggedType.LINK, 2L, listOf("viagem", "acao"))

        val allTags = repo.observeAll().first()
        assertEquals(2, allTags.size)
        assertEquals(listOf("acao", "viagem"), allTags.map { it.nameKey }.sorted())
        assertEquals(listOf("Ação", "Viagem"), repo.tagsFor(TaggedType.LINK, 2L))
    }

    @Test
    fun setTags_replacesOldLinks() = runTest {
        repo.setTags(TaggedType.NOTE, 1L, listOf("trabalho", "urgente"))
        repo.setTags(TaggedType.NOTE, 1L, listOf("pessoal"))

        assertEquals(listOf("pessoal"), repo.tagsFor(TaggedType.NOTE, 1L))
        assertEquals(listOf("pessoal"), repo.observeAll().first().map { it.name })
    }

    @Test
    fun orphanTagDeleted() = runTest {
        repo.setTags(TaggedType.NOTE, 1L, listOf("família", "viagem"))
        repo.setTags(TaggedType.LINK, 2L, listOf("viagem"))

        repo.removeAllFor(TaggedType.NOTE, 1L)

        assertTrue(repo.tagsFor(TaggedType.NOTE, 1L).isEmpty())
        assertEquals(listOf("viagem"), repo.observeAll().first().map { it.nameKey })

        repo.removeAllFor(TaggedType.LINK, 2L)
        assertTrue(repo.observeAll().first().isEmpty())
    }
}
