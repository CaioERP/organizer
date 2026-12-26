package com.personalorganizer.feature.days

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.ui.icons.OrganizerIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
class DaySummarySourceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sp = ZoneId.of("America/Sao_Paulo")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 19, 12, 0).atZone(sp).toInstant(), sp)
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(), "summary_test.preferences_pb") },
        )
        container = AppContainer(
            context = context,
            clock = clock,
            zone = { sp },
            db = db,
            dataStore = dataStore,
            appScope = scope,
        )
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
    }

    @Test
    fun summary_workoutsComeFirstWithinThree() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        container.notes.save(id = null, day = day, title = "Nota do dia", body = "Texto", tags = emptyList())
        container.links.save(id = null, day = day, url = "https://example.com", title = "Link salvo", description = "", tags = emptyList())
        val taskId = container.tasks.save(id = null, title = "Tarefa feita", note = null, important = false, tags = emptyList())
        container.tasks.complete(taskId)
        container.debts.save(null, DebtDirection.OWED_TO_ME, "Ana", 1000L, null, day)

        val start = LocalDateTime.of(2026, 12, 19, 18, 0).atZone(sp).toInstant().toEpochMilli()
        db.sessions().insertSession(
            WorkoutSessionEntity(
                workoutId = null,
                name = "Treino A",
                epochDay = day.toEpochDay(),
                startedAt = start,
                endedAt = start + 3_000_000L,
                lastActivityAt = start,
            ),
        )
        db.sessions().insertSession(
            WorkoutSessionEntity(
                workoutId = null,
                name = "Treino avulso",
                epochDay = day.toEpochDay(),
                startedAt = start + 3_600_000L,
                endedAt = start + 4_800_000L,
                lastActivityAt = start + 3_600_000L,
            ),
        )

        val summary = daySummaryFlow(container, day).first()!!
        assertEquals(
            listOf(
                DaySummaryItem("Treino A", OrganizerIcons.Dumbbell),
                DaySummaryItem("Treino avulso", OrganizerIcons.Dumbbell),
                DaySummaryItem("Nota do dia", OrganizerIcons.Note),
            ),
            summary.items,
        )
    }

    @Test
    fun summary_usesDistinctIconsForNoteLinkTaskDebt() = runBlocking {
        val day = LocalDate.of(2026, 12, 19)
        container.links.save(id = null, day = day, url = "https://example.com", title = "Artigo", description = "", tags = emptyList())
        val taskId = container.tasks.save(id = null, title = "Tarefa", note = null, important = false, tags = emptyList())
        container.tasks.complete(taskId)
        container.debts.save(null, DebtDirection.OWED_TO_ME, "Ana", 1000L, null, day)

        val summary = daySummaryFlow(container, day).first()!!
        assertEquals(
            listOf(
                DaySummaryItem("Artigo", OrganizerIcons.Link),
                DaySummaryItem("Tarefa", OrganizerIcons.Task),
                DaySummaryItem("Ana: R$ 10,00", OrganizerIcons.Debt),
            ),
            summary.items,
        )
    }
}
