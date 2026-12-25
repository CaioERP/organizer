package com.personalorganizer.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.backup.MutableClock
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.media.MediaQuotaException
import com.personalorganizer.data.media.StagedMedia
import com.personalorganizer.data.media.WorkoutMediaStore
import com.personalorganizer.domain.workout.BodyMetric.ARM
import com.personalorganizer.domain.workout.BodyMetric.WAIST
import com.personalorganizer.domain.workout.BodyMetric.WEIGHT
import com.personalorganizer.domain.workout.ExerciseMediaKind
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
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BodyRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val clock = MutableClock(Instant.parse("2026-12-24T12:00:00Z"))
    private val day = LocalDate.of(2026, 12, 20)
    private lateinit var db: AppDatabase
    private lateinit var media: WorkoutMediaStore
    private lateinit var repo: BodyRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        media = WorkoutMediaStore(temp.newFolder("files"), temp.newFolder("cache"), maxTotalBytes = 100)
        repo = BodyRepository(db, media, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observe_isOldestFirstAndOnlyThatMetric() = runBlocking {
        repo.saveDay(day, mapOf(WEIGHT to 82_000, WAIST to 910))
        repo.saveDay(day.minusDays(10), mapOf(WEIGHT to 84_000))

        assertEquals(
            listOf(Measurement(day.minusDays(10), WEIGHT, 84_000), Measurement(day, WEIGHT, 82_000)),
            repo.observe(WEIGHT).first(),
        )
    }

    @Test
    fun saveDay_sameDayTwice_replaces() = runBlocking {
        repo.saveDay(day, mapOf(WEIGHT to 82_000))
        repo.saveDay(day, mapOf(WEIGHT to 81_500))

        assertEquals(listOf(Measurement(day, WEIGHT, 81_500)), repo.observe(WEIGHT).first())
    }

    @Test
    fun saveDay_nullDeletes_absentKeeps() = runBlocking {
        repo.saveDay(day, mapOf(WEIGHT to 82_000, WAIST to 910, ARM to 350))

        repo.saveDay(day, mapOf(WEIGHT to null, ARM to 355))

        assertEquals(mapOf(WAIST to 910, ARM to 355), repo.ofDay(day))
    }

    @Test
    fun delete_removesOnlyThatDayAndMetric() = runBlocking {
        repo.saveDay(day, mapOf(WEIGHT to 82_000, WAIST to 910))
        repo.saveDay(day.minusDays(1), mapOf(WEIGHT to 83_000))

        repo.delete(day, WEIGHT)

        assertEquals(mapOf(WAIST to 910), repo.ofDay(day))
        assertEquals(mapOf(WEIGHT to 83_000), repo.ofDay(day.minusDays(1)))
    }

    @Test
    fun latest_isByDayNotInsertion() = runBlocking {
        repo.saveDay(day, mapOf(WEIGHT to 82_000))
        repo.saveDay(day.minusDays(10), mapOf(WEIGHT to 84_000, WAIST to 930))

        assertEquals(
            mapOf(
                WEIGHT to Measurement(day, WEIGHT, 82_000),
                WAIST to Measurement(day.minusDays(10), WAIST, 930),
            ),
            repo.observeLatest().first(),
        )
    }

    @Test
    fun latestBefore_ignoresSameDay() = runBlocking {
        repo.saveDay(day.minusDays(20), mapOf(WEIGHT to 85_000, WAIST to 930))
        repo.saveDay(day.minusDays(10), mapOf(WEIGHT to 84_000))
        repo.saveDay(day, mapOf(WEIGHT to 82_000, ARM to 350))
        repo.saveDay(day.plusDays(1), mapOf(WEIGHT to 81_000))

        assertEquals(mapOf(WEIGHT to 84_000, WAIST to 930), repo.latestBefore(day))
    }

    @Test
    fun photos_order() = runBlocking {
        repo.addPhoto(day, photo())
        clock.now = clock.now.plusSeconds(60)
        repo.addPhoto(day.minusDays(5), photo())
        clock.now = clock.now.plusSeconds(60)
        repo.addPhoto(day, photo())

        val photos = repo.observePhotos().first()

        assertEquals(listOf(day, day, day.minusDays(5)), photos.map { it.day })
        assertEquals(listOf(3L, 1L, 2L), photos.map { it.id })
        assertTrue(photos.all { media.progressFile(it.fileName).isFile })
    }

    @Test
    fun movePhoto_changesOnlyTheDay() = runBlocking {
        repo.addPhoto(day, photo())
        val before = repo.observePhotos().first().single()

        repo.movePhoto(before.id, day.minusDays(3))

        assertEquals(listOf(before.copy(day = day.minusDays(3))), repo.observePhotos().first())
    }

    @Test
    fun deletePhoto_removesRowAndFile() = runBlocking {
        repo.addPhoto(day, photo())
        val saved = repo.observePhotos().first().single()

        repo.deletePhoto(saved.id)

        assertEquals(emptyList(), repo.observePhotos().first())
        assertEquals(0L, media.usedBytes())
    }

    @Test
    fun deletePhoto_missingFile_stillRemovesRow() = runBlocking {
        repo.addPhoto(day, photo())
        val saved = repo.observePhotos().first().single()
        assertTrue(media.progressFile(saved.fileName).delete())

        repo.deletePhoto(saved.id)

        assertEquals(emptyList(), repo.observePhotos().first())
    }

    @Test
    fun addPhoto_overQuota_addsNothing() = runBlocking {
        assertFailsWith<MediaQuotaException> { repo.addPhoto(day, photo(size = 101)) }

        assertEquals(emptyList(), repo.observePhotos().first())
        assertEquals(0L, media.usedBytes())
    }

    @Test
    fun addPhoto_video_isRefused() = runBlocking {
        assertFailsWith<IllegalArgumentException> {
            repo.addPhoto(day, photo().copy(kind = ExerciseMediaKind.VIDEO))
        }

        assertEquals(emptyList(), repo.observePhotos().first())
    }

    /** A varredura apaga o que esta consulta não devolve: ela precisa trazer tudo o que é arquivo, e só isso. */
    @Test
    fun citedMediaFiles_listsBothFoldersAndNoLinks() = runBlocking {
        db.openHelper.writableDatabase.apply {
            fun exercise(kind: String?, value: String?, archivedAt: Long?) = execSQL(
                "INSERT INTO exercises (name, muscle, type, loadStepGrams, defaultRestSeconds, mediaKind, " +
                    "mediaValue, archivedAt, createdAt) VALUES ('x', 'CHEST', 'LOAD_REPS', 2500, 90, ?, ?, ?, 0)",
                arrayOf<Any?>(kind, value, archivedAt),
            )
            exercise("PHOTO", "a.jpg", null)
            exercise("VIDEO", "b.mp4", 1L)
            exercise("LINK", "https://exemplo.test/v", null)
            exercise(null, null, null)
        }
        repo.addPhoto(day, photo())
        val photoName = repo.observePhotos().first().single().fileName

        assertEquals(setOf("a.jpg", "b.mp4", photoName), db.body().citedMediaFiles().toSet())
    }

    private fun photo(size: Int = 10): StagedMedia {
        val file = temp.newFile("draft_${System.nanoTime()}.jpg").apply { writeBytes(ByteArray(size)) }
        return StagedMedia(file.absolutePath, ExerciseMediaKind.PHOTO, File(file.path).length())
    }
}
