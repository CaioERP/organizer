package com.personalorganizer.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateInstallerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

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

    private class FakeApkDownloader(
        var handler: suspend (url: String, token: String?, target: File, onProgress: (Float) -> Unit) -> Unit,
    ) : ApkDownloader {
        var lastUrl: String? = null
        var lastToken: String? = null

        override suspend fun download(
            url: String,
            token: String?,
            target: File,
            onProgress: (Float) -> Unit,
        ) {
            lastUrl = url
            lastToken = token
            handler(url, token, target, onProgress)
        }
    }

    private class FakeApkVerifier(var valid: Boolean = true) : ApkVerifier {
        var calls = 0
        override fun verify(apkFile: File): Boolean {
            calls++
            return valid
        }
    }

    private class FakeSessionInstaller : ApkSessionInstaller {
        var installedFile: File? = null
        var calls = 0
        override fun install(apkFile: File) {
            calls++
            installedFile = apkFile
        }
    }

    private fun sampleRelease() = ReleaseInfo(
        version = "1.2.0",
        notes = "Correções",
        apkUrl = "https://github.com/owner/repo/releases/download/v1.2.0/app.apk",
        apkApiUrl = "https://api.github.com/repos/owner/repo/releases/assets/99",
        sizeBytes = 1024L,
    )

    @Test
    fun failedDownload_deletesPartialFile() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3))
            throw IOException("Network dropped")
        }
        val verifier = FakeApkVerifier(true)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<IOException> {
            installer.downloadAndInstall(sampleRelease()) {}
        }
        assertFalse(File(cacheDir, "update.apk").exists())
        assertEquals(0, verifier.calls)
        assertEquals(0, sessionInstaller.calls)
    }

    @Test
    fun usesApiUrlWhenTokenPresent() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        tokens.set("secret-token")
        val downloader = FakeApkDownloader { _, _, target, onProgress ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
            onProgress(1f)
        }
        val verifier = FakeApkVerifier(true)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        installer.downloadAndInstall(sampleRelease()) {}

        assertEquals(sampleRelease().apkApiUrl, downloader.lastUrl)
        assertEquals("secret-token", downloader.lastToken)
        assertEquals(1, verifier.calls)
        assertEquals(1, sessionInstaller.calls)
    }

    @Test
    fun usesPublicUrlWhenTokenAbsent() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val verifier = FakeApkVerifier(true)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        installer.downloadAndInstall(sampleRelease()) {}

        assertEquals(sampleRelease().apkUrl, downloader.lastUrl)
        assertEquals(null, downloader.lastToken)
        assertEquals(1, sessionInstaller.calls)
    }

    @Test
    fun verificationFailure_deletesFileAndDoesNotInstall() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val verifier = FakeApkVerifier(valid = false)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<ApkVerificationException> {
            installer.downloadAndInstall(sampleRelease()) {}
        }
        assertFalse(File(cacheDir, "update.apk").exists())
        assertEquals(1, verifier.calls)
        assertEquals(0, sessionInstaller.calls)
    }

    @Test
    fun copyStreamWithLimit_reportsProgressAndWritesBytes() {
        val target = File(tempFolder.newFolder("dl"), "update.apk")
        val data = ByteArray(1000) { it.toByte() }
        val progresses = mutableListOf<Float>()

        copyStreamWithLimit(
            input = ByteArrayInputStream(data),
            target = target,
            totalBytes = data.size.toLong(),
            maxBytes = 2000L,
            bufferSize = 250,
            onProgress = { progresses.add(it) },
        )

        assertTrue(target.exists())
        assertEquals(1000, target.readBytes().size)
        assertTrue(progresses.isNotEmpty())
        assertEquals(1f, progresses.last())
    }

    @Test
    fun copyStreamWithLimit_exceedingMaxBytes_deletesPartialAndThrows() {
        val target = File(tempFolder.newFolder("dl2"), "update.apk")
        val data = ByteArray(500) { 1 }

        assertFailsWith<IOException> {
            copyStreamWithLimit(
                input = ByteArrayInputStream(data),
                target = target,
                totalBytes = -1L,
                maxBytes = 300L,
                bufferSize = 100,
                onProgress = {},
            )
        }
        assertFalse(target.exists())
    }

    @Test
    fun copyStreamWithLimit_streamError_deletesPartialAndThrows() {
        val target = File(tempFolder.newFolder("dl3"), "update.apk")
        val failingStream = object : InputStream() {
            var count = 0
            override fun read(): Int {
                count++
                if (count > 5) throw IOException("Broken pipe")
                return 42
            }
        }

        assertFailsWith<IOException> {
            copyStreamWithLimit(
                input = failingStream,
                target = target,
                totalBytes = 100L,
                maxBytes = 1000L,
                bufferSize = 4,
                onProgress = {},
            )
        }
        assertFalse(target.exists())
    }

    @Test
    fun signaturesMatch_requiresNonEmptyAndCommonSigner() {
        val certA = byteArrayOf(1, 2, 3)
        val certB = byteArrayOf(4, 5, 6)
        assertFalse(signaturesMatch(emptyList(), listOf(certA)))
        assertFalse(signaturesMatch(listOf(certA), emptyList()))
        assertFalse(signaturesMatch(listOf(certA), listOf(certB)))
        assertTrue(signaturesMatch(listOf(certA), listOf(certB, byteArrayOf(1, 2, 3))))
    }

    @Test
    fun cancellationException_isRethrownAndDeletesPartial() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(9, 9))
            throw CancellationException("Cancelled")
        }
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = FakeApkVerifier(true),
            sessionInstaller = FakeSessionInstaller(),
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<CancellationException> {
            installer.downloadAndInstall(sampleRelease()) {}
        }
        assertFalse(File(cacheDir, "update.apk").exists())
    }
}
