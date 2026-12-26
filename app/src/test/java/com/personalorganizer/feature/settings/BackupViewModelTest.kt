package com.personalorganizer.feature.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.data.backup.BackupEnv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BackupViewModelTest {
    private lateinit var env: BackupEnv

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        env = BackupEnv(ApplicationProvider.getApplicationContext<Context>())
    }

    @After
    fun tearDown() {
        runBlocking { env.shutdown() }
        Dispatchers.resetMain()
    }

    private fun viewModel() = BackupViewModel(env.service(), env.prefs, io = Dispatchers.IO)

    @Test
    fun refreshRecalculatesFolderAccess() = runBlocking {
        env.prefs.setFolder("content://tree/backups")
        val vm = viewModel()
        withTimeout(10_000) { vm.state.first { it.prefs.treeUri != null && it.folderAccess } }

        env.folder.access = false // o usuário revogou a pasta fora do app
        vm.refresh()

        val state = withTimeout(10_000) { vm.state.first { !it.folderAccess } }
        assertEquals(false, state.folderAccess)
    }

    @Test
    fun pickingAFolderWithAutoOnWritesRightAwayEvenIfBackedUpRecently() = runBlocking {
        env.prefs.setAutoEnabled(true)
        env.prefs.recordAutoSuccess(env.clock.millis() - 60_000L) // há 1 minuto: o intervalo de 7 dias diria "não"
        val vm = viewModel()

        vm.onFolderPicked("content://tree/nova", enableAuto = false)

        withTimeout(10_000) { while (env.folder.files.isEmpty()) delay(20) }
        assertTrue(env.folder.files.isNotEmpty())
    }

    @Test
    fun confirmRestoreWithoutStagingReportsAFailure() = runBlocking {
        val vm = viewModel()
        withTimeout(10_000) { vm.state.first { true } }

        vm.confirmRestore()

        val state = withTimeout(10_000) { vm.state.first { it.message != null } }
        assertEquals(BackupMessage.ReadFailed, state.message)
        assertEquals(false, state.restartRequested)
    }

    @Test
    fun exportOverTheLimitSaysWhy() = runBlocking {
        val vm = BackupViewModel(env.service(maxTotalBytes = 10), env.prefs, io = Dispatchers.IO)
        val out = ByteArrayOutputStream()

        vm.export { out }

        val state = withTimeout(10_000) { vm.state.first { it.message != null } }
        assertEquals(BackupMessage.TooLarge, state.message)
        assertEquals(0, out.size())
    }

    /** Abrir o destino já o criaria vazio, ou truncaria o backup antigo que o usuário escolheu substituir. */
    @Test
    fun aRefusedExportNeverOpensTheDestination() = runBlocking {
        val vm = BackupViewModel(env.service(maxTotalBytes = 10), env.prefs, io = Dispatchers.IO)
        var opened = false

        vm.export {
            opened = true
            ByteArrayOutputStream()
        }

        withTimeout(10_000) { vm.state.first { it.message == BackupMessage.TooLarge } }
        assertFalse(opened)
    }

    @Test
    fun exportWritesTheWholeZipToTheDestinationAndClosesIt() = runBlocking {
        var closed = false
        val out = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
            }
        }
        val vm = viewModel()

        vm.export { out }

        withTimeout(10_000) { vm.state.first { it.message == BackupMessage.ExportDone } }
        assertTrue(closed)
        val names = ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertTrue("manifest.json" in names && "organizer.db" in names, names.toString())
    }

    @Test
    fun aFailedRestoreIsShownUntilDismissed() = runBlocking {
        File(env.context.filesDir, "restore_failed").writeBytes(ByteArray(0))
        val vm = viewModel()
        withTimeout(10_000) { vm.state.first { it.restoreFailed } }

        vm.dismissRestoreFailure()

        withTimeout(10_000) { vm.state.first { !it.restoreFailed } }
        assertFalse(File(env.context.filesDir, "restore_failed").exists())
    }

    @Test
    fun exportWithoutADestinationFails() = runBlocking {
        val vm = viewModel()

        vm.export { null }

        val state = withTimeout(10_000) { vm.state.first { it.message != null } }
        assertEquals(BackupMessage.ExportFailed, state.message)
    }

    @Test
    fun stageRestoreMapsNoSpaceAndReadFailedMessages() = runBlocking {
        val vm = viewModel()
        val noSpace = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException(
                "sem espaço",
                android.system.ErrnoException("write", android.system.OsConstants.ENOSPC),
            )
        }
        vm.stageRestore { noSpace }
        assertEquals(BackupMessage.NoSpace, withTimeout(10_000) { vm.state.first { it.message != null } }.message)

        val readError = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("erro de leitura")
        }
        vm.stageRestore { readError }
        assertEquals(BackupMessage.ReadFailed, withTimeout(10_000) { vm.state.first { it.message == BackupMessage.ReadFailed } }.message)
    }

    @Test
    fun confirmRestore_writeFailure_closesPromptAndKeepsCurrentDataIntact() = runBlocking {
        env.prefs.setAutoEnabled(true)
        val zipBytes = ByteArrayOutputStream().also { env.service().exportTo(it) }.toByteArray()
        val vm = viewModel()
        vm.stageRestore { ByteArrayInputStream(zipBytes) }
        withTimeout(10_000) { vm.state.first { it.prompt != null } }

        // Torna READY uma pasta existente para simular falha de escrita ao confirmar.
        File(env.context.filesDir, "restore_pending/READY").mkdirs()

        vm.confirmRestore()

        val state = withTimeout(10_000) { vm.state.first { it.prompt == null && it.message != null } }
        assertEquals(BackupMessage.ReadFailed, state.message)
        assertFalse(state.restartRequested)
        assertTrue(env.prefs.state.first().autoEnabled)
    }

    @Test
    fun confirmRestore_noSpaceFailure_closesPromptAndReportsNoSpace() = runBlocking {
        env.prefs.setAutoEnabled(true)
        val real = env.service()
        val failingConfirmService = object : com.personalorganizer.data.backup.BackupService(
            context = env.context,
            db = env.db,
            prefs = env.prefs,
            appVersion = "1.0",
            clock = env.clock,
            folder = env.folder,
            io = Dispatchers.IO,
        ) {
            override suspend fun confirmStagedRestore(): Boolean {
                throw java.io.IOException(
                    "sem espaço",
                    android.system.ErrnoException("write", android.system.OsConstants.ENOSPC),
                )
            }
        }
        val zipBytes = ByteArrayOutputStream().also { real.exportTo(it) }.toByteArray()
        val vm = BackupViewModel(failingConfirmService, env.prefs, io = Dispatchers.IO)
        vm.stageRestore { ByteArrayInputStream(zipBytes) }
        withTimeout(10_000) { vm.state.first { it.prompt != null } }

        vm.confirmRestore()

        val state = withTimeout(10_000) { vm.state.first { it.prompt == null && it.message != null } }
        assertEquals(BackupMessage.NoSpace, state.message)
        assertFalse(state.restartRequested)
        assertTrue(env.prefs.state.first().autoEnabled)
    }
}
