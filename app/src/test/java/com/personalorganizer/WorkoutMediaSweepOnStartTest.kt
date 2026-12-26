package com.personalorganizer

import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.db.ProgressPhotoEntity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A abertura do app varre as sobras de mídia, em segundo plano e com o que o banco cita. */
@RunWith(RobolectricTestRunner::class)
class WorkoutMediaSweepOnStartTest {
    @Test
    fun onCreate_sweepsUncitedMedia() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<App>()
        val cited = File(app.filesDir, "progress_photos/cited.jpg")
        val orphan = File(app.filesDir, "exercise_media/orphan.mp4")
        // A linha vem antes do arquivo: a varredura da abertura automática do Robolectric pode estar rodando.
        app.container.db.body().insertPhoto(ProgressPhotoEntity(epochDay = 0, fileName = cited.name, createdAt = 0))
        listOf(cited, orphan).forEach { it.parentFile!!.mkdirs(); it.writeText("x") }

        app.killProcess()
        app.onCreate()

        val deadline = System.currentTimeMillis() + 5_000
        while (orphan.exists() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertFalse(orphan.exists())
        assertTrue(cited.exists())
    }
}
