package com.personalorganizer.feature.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.backup.BackupTooLargeException
import com.personalorganizer.data.backup.SafetyBackup
import com.personalorganizer.data.reset.DataResetter
import com.personalorganizer.data.reset.ResetMode
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.update.ApkDownloader
import com.personalorganizer.update.ApkSessionInstaller
import com.personalorganizer.update.ApkVerifier
import com.personalorganizer.update.CheckResult
import com.personalorganizer.update.ReleaseApi
import com.personalorganizer.update.ReleaseInfo
import com.personalorganizer.update.TokenCipher
import com.personalorganizer.update.TokenStore
import com.personalorganizer.update.UpdateInstaller
import com.personalorganizer.update.UpdateRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val createdVms = mutableListOf<UpdateViewModel>()

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class PassthroughCipher : TokenCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
    }

    private val releaseJson = """
        {
          "tag_name": "v1.2.0",
          "draft": false,
          "prerelease": false,
          "body": "- Novidade 1",
          "assets": [
            {
              "name": "app.apk",
              "browser_download_url": "https://example.com/app.apk",
              "url": "https://api.github.com/repos/o/r/releases/assets/1",
              "size": 1024
            }
          ]
        }
    """.trimIndent()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        createdVms.forEach { it.viewModelScope.cancel() }
        createdVms.clear()
        Dispatchers.resetMain()
    }

    private suspend fun createSetup(
        canInstall: () -> Boolean = { true },
        verifyResult: Boolean = true,
        safetyBackup: SafetyBackup = SafetyBackup { true },
        dataReset: DataResetter = DataResetter { },
        onInstall: () -> Unit = {},
        downloadHandler: suspend (File, (Float) -> Unit) -> Unit = { target, onProgress ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3))
            onProgress(0.5f)
            onProgress(1f)
        },
    ): Triple<UpdateViewModel, UpdateRepository, MutableList<Boolean>> {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val repo = UpdateRepository(
            api = object : ReleaseApi {
                override suspend fun latest(repo: String, token: String?) = 200 to releaseJson
            },
            tokens = tokens,
            settings = settings,
            clock = Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC),
            currentVersion = "1.0.0",
            repo = "owner/repo",
        )
        assertIs<CheckResult.Available>(repo.checkNow())

        val settingsOpened = mutableListOf<Boolean>()
        val installer = UpdateInstaller(
            downloader = object : ApkDownloader {
                override suspend fun download(url: String, token: String?, target: File, onProgress: (Float) -> Unit) {
                    downloadHandler(target, onProgress)
                }
            },
            tokens = tokens,
            verifier = object : ApkVerifier {
                override fun verify(apkFile: File) = verifyResult
            },
            sessionInstaller = object : ApkSessionInstaller {
                override fun install(apkFile: File) {
                    onInstall()
                }
            },
            updatesDir = tempFolder.newFolder("updates"),
            canInstallCheck = canInstall,
            openSettingsAction = { settingsOpened.add(true) },
        )
        val vm = UpdateViewModel(
            repo = repo,
            installer = installer,
            failureMessage = "Não foi possível baixar a atualização. Tente de novo.",
            verificationFailureMessage = "A atualização baixada não é deste app ou não tem a mesma assinatura. Instalação cancelada.",
            backupFailureMessage = BACKUP_FAILURE,
            backupTooLargeMessage = BACKUP_TOO_LARGE,
            resetFailureMessage = RESET_FAILURE,
            safetyBackup = safetyBackup,
            dataReset = dataReset,
        ).also { createdVms.add(it) }
        return Triple(vm, repo, settingsOpened)
    }

    @Test
    fun withoutPermission_goesToNeedsPermission_andResumesOnReturn(): Unit = runBlocking {
        var allowed = false
        val (vm, _, settingsOpened) = createSetup(canInstall = { allowed })

        vm.start()
        assertIs<UpdateState.NeedsPermission>(vm.state.value)

        vm.requestInstallPermission()
        assertEquals(1, settingsOpened.size)

        allowed = true
        vm.onResume()
        withTimeout(5_000) {
            vm.state.first { it is UpdateState.Idle }
        }
        assertIs<UpdateState.Idle>(vm.state.value)
    }

    @Test
    fun downloadProgressExposed(): Unit = runBlocking {
        val observedProgress = mutableListOf<Float>()
        lateinit var vmRef: UpdateViewModel
        val (vm, _, _) = createSetup(
            downloadHandler = { target, onProgress ->
                target.parentFile?.mkdirs()
                target.writeBytes(byteArrayOf(1, 2))
                onProgress(0.25f)
                observedProgress.add((vmRef.state.value as UpdateState.Downloading).progress)
                onProgress(0.75f)
                observedProgress.add((vmRef.state.value as UpdateState.Downloading).progress)
            },
        )
        vmRef = vm

        vm.start()
        withTimeout(5_000) {
            vm.state.first { it is UpdateState.Idle }
        }
        assertEquals(listOf(0.25f, 0.75f), observedProgress)
        assertIs<UpdateState.Idle>(vm.state.value)
    }

    @Test
    fun failure_showsMessage() = runTest {
        val (vm, _, _) = createSetup(
            downloadHandler = { _, _ -> throw IOException("Offline") },
        )

        vm.start()
        val failed = assertIs<UpdateState.Failed>(vm.state.value)
        assertEquals("Não foi possível baixar a atualização. Tente de novo.", failed.message)
    }

    @Test
    fun verificationFailure_showsDistinctMessage(): Unit = runBlocking {
        val (vm, _, _) = createSetup(verifyResult = false)

        vm.start()
        val failed = withTimeout(5_000) {
            vm.state.first { it is UpdateState.Failed }
        } as UpdateState.Failed
        assertEquals(
            "A atualização baixada não é deste app ou não tem a mesma assinatura. Instalação cancelada.",
            failed.message,
        )
    }

    @Test
    fun withReset_runsBackupThenResetBetweenVerifyAndInstall(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            safetyBackup = SafetyBackup {
                events += "backup"
                true
            },
            dataReset = DataResetter { mode -> events += "reset:$mode" },
            onInstall = { events += "install" },
        )

        vm.start(reset = ResetMode.EVERYTHING)
        withTimeout(5_000) { vm.state.first { it is UpdateState.Idle } }

        assertEquals(listOf("backup", "reset:EVERYTHING", "install"), events)
    }

    @Test
    fun withReset_whenBackupFails_doesNotResetNorInstall(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            safetyBackup = SafetyBackup { false },
            dataReset = DataResetter { events += "reset" },
            onInstall = { events += "install" },
        )

        vm.start(reset = ResetMode.RECORDS)
        val failed = withTimeout(5_000) { vm.state.first { it is UpdateState.Failed } } as UpdateState.Failed

        assertEquals(BACKUP_FAILURE, failed.message)
        assertEquals(emptyList(), events)
    }

    @Test
    fun withReset_whenBackupIsTooLarge_showsTheReason(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            safetyBackup = SafetyBackup { throw BackupTooLargeException(10) },
            dataReset = DataResetter { events += "reset" },
            onInstall = { events += "install" },
        )

        vm.start(reset = ResetMode.RECORDS)
        val failed = withTimeout(5_000) { vm.state.first { it is UpdateState.Failed } } as UpdateState.Failed

        assertEquals(BACKUP_TOO_LARGE, failed.message)
        assertEquals(emptyList(), events)
    }

    @Test
    fun withReset_whenDataResetFails_doesNotReportDownloadFailure(): Unit = runBlocking {
        val (vm, _, _) = createSetup(
            dataReset = DataResetter { throw IOException("discard failed") },
        )

        vm.start(reset = ResetMode.RECORDS)
        val failed = withTimeout(5_000) { vm.state.first { it is UpdateState.Failed } } as UpdateState.Failed

        assertEquals(RESET_FAILURE, failed.message)
    }

    @Test
    fun withReset_whenVerificationFails_doesNotBackUpNorReset(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            verifyResult = false,
            safetyBackup = SafetyBackup {
                events += "backup"
                true
            },
            dataReset = DataResetter { events += "reset" },
            onInstall = { events += "install" },
        )

        vm.start(reset = ResetMode.RECORDS)
        withTimeout(5_000) { vm.state.first { it is UpdateState.Failed } }

        assertEquals(emptyList(), events)
    }

    @Test
    fun withReset_whenDownloadFails_doesNotBackUpNorReset(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            downloadHandler = { _, _ -> throw IOException("Offline") },
            safetyBackup = SafetyBackup {
                events += "backup"
                true
            },
            dataReset = DataResetter { events += "reset" },
        )

        vm.start(reset = ResetMode.EVERYTHING)
        val failed = withTimeout(5_000) { vm.state.first { it is UpdateState.Failed } } as UpdateState.Failed

        assertEquals("Não foi possível baixar a atualização. Tente de novo.", failed.message)
        assertEquals(emptyList(), events)
    }

    @Test
    fun withoutReset_neitherBackupNorResetRun(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            safetyBackup = SafetyBackup {
                events += "backup"
                true
            },
            dataReset = DataResetter { events += "reset" },
            onInstall = { events += "install" },
        )

        vm.start()
        withTimeout(5_000) { vm.state.first { it is UpdateState.Idle } }

        assertEquals(listOf("install"), events)
    }

    @Test
    fun resetChoice_survivesTheInstallPermissionDetour(): Unit = runBlocking {
        var allowed = false
        val events = mutableListOf<String>()
        val (vm, _, _) = createSetup(
            canInstall = { allowed },
            dataReset = DataResetter { mode -> events += "reset:$mode" },
        )

        vm.start(reset = ResetMode.RECORDS)
        assertIs<UpdateState.NeedsPermission>(vm.state.value)

        vm.requestInstallPermission()
        allowed = true
        vm.onResume()
        withTimeout(5_000) { vm.state.first { it is UpdateState.Idle } }

        assertEquals(listOf("reset:RECORDS"), events)
    }

    @Test
    fun withReset_isPreparingWhileBackingUp_andIdleAfterInstall(): Unit = runBlocking {
        lateinit var vmRef: UpdateViewModel
        var duringBackup: UpdateState? = null
        val (vm, _, _) = createSetup(
            safetyBackup = SafetyBackup {
                duringBackup = vmRef.state.value
                true
            },
        )
        vmRef = vm

        vm.start(reset = ResetMode.RECORDS)
        withTimeout(5_000) { vm.state.first { it is UpdateState.Idle } }

        assertIs<UpdateState.Preparing>(duringBackup)
    }

    @Test
    fun cancelDownload_isIgnoredWhilePreparing_andInstallStillHappens(): Unit = runBlocking {
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        val resetStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val (vm, _, _) = createSetup(
            dataReset = DataResetter {
                events += "reset-start"
                resetStarted.complete(Unit)
                gate.await()
                events += "reset-end"
            },
            onInstall = { events += "install" },
        )

        vm.start(reset = ResetMode.EVERYTHING)
        withTimeout(5_000) { resetStarted.await() }
        vm.cancelDownload()
        assertIs<UpdateState.Preparing>(vm.state.value)

        gate.complete(Unit)
        withTimeout(5_000) { vm.state.first { it is UpdateState.Idle } }

        assertEquals(listOf("reset-start", "reset-end", "install"), events.toList())
    }

    @Test
    fun scopeCancelledDuringReset_stillInstalls_soDataIsNeverWipedWithoutInstall(): Unit = runBlocking {
        val installed = CompletableDeferred<Unit>()
        val resetStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val (vm, _, _) = createSetup(
            dataReset = DataResetter {
                resetStarted.complete(Unit)
                gate.await()
            },
            onInstall = { installed.complete(Unit) },
        )

        vm.start(reset = ResetMode.EVERYTHING)
        withTimeout(5_000) { resetStarted.await() }
        vm.viewModelScope.cancel()
        gate.complete(Unit)

        withTimeout(5_000) { installed.await() }
    }

    @Test
    fun updateSettingsViewModel_mapsRateLimit429AndTokenActions() = runTest {
        val settings = SettingsRepository(InMemoryPreferencesDataStore())
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        var response: Pair<Int, String?> = 429 to null
        val repo = UpdateRepository(
            api = object : ReleaseApi {
                override suspend fun latest(repo: String, token: String?) = response
            },
            tokens = tokens,
            settings = settings,
            clock = Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC),
            currentVersion = "1.0.0",
            repo = "owner/repo",
        )
        val settingsVm = UpdateSettingsViewModel(repo, tokens)
        try {
            settingsVm.checkNow()
            assertEquals(CheckStatus.RateLimited, settingsVm.state.value.status)

            response = 401 to null
            settingsVm.checkNow()
            assertEquals(CheckStatus.Unauthorized, settingsVm.state.value.status)

            response = 404 to null
            settingsVm.checkNow()
            assertEquals(CheckStatus.NotFound, settingsVm.state.value.status)

            settingsVm.saveToken("ghp_test_token")
            assertTrue(settingsVm.state.value.hasToken)
            assertEquals("ghp_test_token", tokens.get())

            settingsVm.clearToken()
            assertEquals(false, settingsVm.state.value.hasToken)
            assertEquals(null, tokens.get())
        } finally {
            settingsVm.viewModelScope.cancel()
        }
    }

    private companion object {
        const val BACKUP_FAILURE = "Não deu para fazer a cópia de segurança. Nada foi apagado."
        const val BACKUP_TOO_LARGE = "O backup ficou grande demais."
        const val RESET_FAILURE = "Não deu para apagar os dados. Tente de novo."
    }
}
